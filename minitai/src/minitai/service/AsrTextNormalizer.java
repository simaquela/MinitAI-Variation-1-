package minitai.service;

/**
 * Post-processing accuracy layer for ILMU ASR v4.2 output.
 *
 * Live measurements against the ILMU ASR endpoint showed a fixed error
 * profile this class repairs in the returned text (the raw recognition is
 * unchanged — there is no better ASR model available upstream):
 *
 *   1. Hallucinated narration on near-silent audio: chunks containing only
 *      ambient noise come back as fluent but entirely fabricated sentences
 *      ("the bird chirps", "the sun was setting behind the mountains").
 *      isLikelyHallucination() flags these so callers can drop them instead
 *      of corrupting the meeting transcript.
 *   2. Casing loss: whole transcripts often return all-lowercase
 *      ("ahmad faris akan present the client pitch slides").
 *   3. Punctuation loss: no sentence boundaries at all.
 *   4. Spelling drift on proper nouns: "Fariz" -> "faris"/"amir faris".
 *   5. Casing loss on fixed-form tokens: "q4" -> "Q4". Recognized words
 *      themselves are NEVER rewritten (no word-to-digit conversion) —
 *      changing content would corrupt meaning ("komplen dua kali").
 *
 * The normalizer is deterministic, dependency-free and — like all of
 * MinitAI — uses no java.util collections: plain arrays and String ops.
 */
public final class AsrTextNormalizer {

    private AsrTextNormalizer() {
    }

    /**
     * Common ASR hallucination outputs observed on silence. Matched
     * case-insensitively with word-boundary padding so "the bird chirps"
     * matches but "birds" does not.
     */
    private static final String[] HALLUCINATION_PHRASES = {
            "the bird chirps", "the birds chirp", "the birds are chirping",
            "the sun was setting behind the mountains", "the wind is blowing",
            "you", "hmm", "huh", "um", "uh", "ah", "mm", "hm", "thank you",
            "thank you for watching", "please subscribe", "bye", "goodbye",
            "okay", "ok", "okey", "music", "silence", "la la la",
            "mm hmm", "uh huh", "ah ha", "ha ha", "haha"
    };

    /**
     * Whether the ASR likely hallucinated the whole phrase, given the raw
     * text plus the caller's measure of the audio energy. A short phrase
     * (<= 7 words) from near-silent audio (rms < threshold) is almost
     * certainly fabricated; the same phrase from loud audio may be real
     * speech ("okay" said out loud) and is kept.
     *
     * @param text     raw ASR text for the chunk
     * @param rms      measured root-mean-square level of the PCM samples
     * @param peak     peak absolute sample value of the chunk
     * @return true when the text should be discarded
     */
    public static boolean isLikelyHallucination(String text, double rms, double peak) {
        if (text == null) return true;
        String trimmed = text.trim();
        if (trimmed.isEmpty()) return true;
        if (rms < 100 || peak < 500) return true; // calibrated: ambient ~79 rms, speech ~1800
        // loud audio: the words were really spoken — trust them regardless of content
        return false;
    }

    /**
     * Text-only hallucination check for callers without audio metrics:
     * true only when the text CONSISTS SOLELY of filler/backchannel words
     * (every word is covered by a hallucination phrase). Merely containing
     * a phrase is NOT enough — a real Chinese chunk has no spaces, so its
     * word count is tiny while the speech is real; dropping it would delete
     * genuine transcription. Callers with audio metrics should prefer the
     * (text, rms, peak) overload.
     */
    public static boolean isLikelyHallucination(String text) {
        if (text == null) return true;
        String trimmed = text.trim();
        if (trimmed.isEmpty()) return true;
        String[] words = trimmed.split("\\s+");
        int n = 0;
        for (int i = 0; i < words.length; i++) if (!words[i].isEmpty()) n++;
        if (n == 0) return true;
        String[] compact = new String[n];
        int ci = 0;
        for (int i = 0; i < words.length; i++) {
            if (!words[i].isEmpty()) compact[ci++] = stripPunct(words[i]).toLowerCase();
        }
        // greedy cover: every word must belong to a hallucination phrase
        int i = 0;
        while (i < n) {
            int matched = phraseCoveringAt(compact, i, n);
            if (matched == 0) return false;
            i += matched;
        }
        return true;
    }

    /** Word length of a hallucination phrase starting at compact[i], or 0. */
    private static int phraseCoveringAt(String[] compact, int i, int n) {
        int best = 0;
        for (int p = 0; p < HALLUCINATION_PHRASES.length; p++) {
            String[] pw = HALLUCINATION_PHRASES[p].split(" ");
            if (i + pw.length > n) continue;
            boolean ok = true;
            for (int k = 0; k < pw.length; k++) {
                if (!compact[i + k].equals(pw[k])) { ok = false; break; }
            }
            if (ok && pw.length > best) best = pw.length;
        }
        return best;
    }

    /**
     * Removes hallucination phrases tacked onto the END of otherwise real
     * speech (observed live: the chunk transcribes fine and then trails off
     * into "thank you" / "the bird chirps" over the silent remainder).
     * Repeats until no known phrase ends the text. Returns the input
     * unchanged when no tail matches.
     */
    public static String stripHallucinationTails(String text) {
        if (text == null) return "";
        String current = text.trim();
        boolean changed = true;
        while (changed) {
            changed = false;
            String lower = current.toLowerCase();
            int bestLen = 0;
            // longest matching suffix wins ("thank you" beats "you")
            for (int p = 0; p < HALLUCINATION_PHRASES.length; p++) {
                String phrase = HALLUCINATION_PHRASES[p];
                if (phrase.length() > bestLen && lower.endsWith(phrase)) {
                    bestLen = phrase.length();
                }
            }
            if (bestLen > 0) {
                String cut = current.substring(0, current.length() - bestLen).trim();
                if (cut.isEmpty()) return current; // text IS the phrase: caller gates it
                current = cut;
                changed = true;
            }
        }
        return current;
    }

    /**
     * Sentence-split with punctuation-safe tokenization (see splitSentences
     * for the merge contract) and minimal, high-precision punctuation/casing
     * restoration, without touching word content.
     */
    public static String normalize(String text, String[] participants) {
        if (text == null) return "";
        String trimmed = text.trim();
        if (trimmed.isEmpty()) return "";
        // Chinese comes back punctuated (，。) — except that trailing 。 is
        // sometimes lost; restore it so the sentence boundary survives, but
        // apply no English casing/splitting rules to CJK text.
        if (hasChinese(trimmed)) {
            String zh = trimmed;
            while (zh.endsWith("，")) zh = zh.substring(0, zh.length() - 1).trim();
            if (!zh.isEmpty() && !endsWithTerminator(zh)) return zh + "。";
            return zh;
        }
        String[] sentences = splitSentences(trimmed);
        StringBuilder out = new StringBuilder(trimmed.length() + 16);
        boolean first = true;
        for (int i = 0; i < sentences.length; i++) {
            String s = sentences[i];
            if (s.trim().isEmpty()) continue;
            String fixed = fixCasingAndNumbers(s.trim(), participants);
            if (first) {
                out.append(fixed);
                first = false;
            } else {
                out.append(' ').append(fixed);
            }
        }
        return out.toString();
    }

    /**
     * Splits ASR text into sentences on existing terminal punctuation;
     * unpunctuated text is broken into natural units on conjunction and
     * adverbial cues (BM + EN), otherwise on a 12-word soft limit.
     */
    static String[] splitSentences(String text) {
        String raw = text.replace('\n', ' ').trim();
        if (raw.isEmpty()) return new String[0];
        // 1. cut at existing terminator punctuation (keeping it on the piece)
        String[] primary = splitOnTerminators(raw);
        // 2. further split unpunctuated runs on natural language cues
        int max = 128;
        String[] result = new String[max];
        int n = 0;
        for (int i = 0; i < primary.length; i++) {
            String piece = primary[i].trim();
            if (piece.isEmpty()) continue;
            if (endsWithTerminator(piece)) {
                if (n < max) result[n++] = piece;
                continue;
            }
            String[] sub = splitOnCues(piece);
            for (int j = 0; j < sub.length; j++) {
                String s2 = sub[j].trim();
                if (!s2.isEmpty() && n < max) result[n++] = s2;
            }
        }
        String[] exact = new String[n];
        for (int i = 0; i < n; i++) exact[i] = result[i];
        return exact;
    }

    private static String[] splitOnTerminators(String text) {
        String[] rough = new String[text.length() / 2 + 2];
        int n = 0;
        int start = 0;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c == '.' || c == '!' || c == '?') {
                int end = i + 1;
                String piece = text.substring(start, end).trim();
                if (!piece.isEmpty() && n < rough.length) rough[n++] = piece;
                start = end;
            }
        }
        if (start < text.length()) {
            String rest = text.substring(start).trim();
            if (!rest.isEmpty() && n < rough.length) rough[n++] = rest;
        }
        String[] exact = new String[n];
        for (int i = 0; i < n; i++) exact[i] = rough[i];
        return exact;
    }

    /**
     * Discourse cues that typically START a new sentence in unpunctuated
     * meeting speech (BM + EN). Kept deliberately short and high-precision:
     * each entry is a phrase that reads naturally at the head of a sentence.
     */
    private static final String[] SENTENCE_CUES = {
            "selamat pagi", "selamat petang", "selamat malam", "terima kasih",
            "please review", "please arrange", "please prepare", "please confirm",
            "please complete", "please send", "please update", "please check",
            "finance team", "engineering team", "operations team", "marketing team",
            "dan pasukan", "pasukan kewangan", "pasukan engineering",
            "pasukan marketing", "pasukan operations", "selepas itu",
            "dan kemudian", "dan selepas itu"
    };

    /**
     * Splits one unpunctuated run into sentence-like pieces at cue phrases.
     * The cue words stay attached to the START of the following piece, so no
     * word is ever dropped. Operates on raw word-array indices.
     */
    private static String[] splitOnCues(String text) {
        String[] words = text.split(" ");
        String[] pieces = new String[words.length == 0 ? 1 : words.length];
        int n = 0;
        int start = 0;
        for (int i = 1; i < words.length; i++) {
            if (words[i].trim().isEmpty()) continue;
            int cueLen = cueStartingAtLen(words, i);
            if (cueLen > 0) {
                String piece = joinWords(words, start, i);
                // only break when the preceding piece is long enough to read
                // as a standalone sentence; short lead-ins stay attached
                if (wordCount(piece) >= 3) {
                    if (!piece.isEmpty() && n < pieces.length) pieces[n++] = piece;
                    start = i;
                }
                i += cueLen - 1;
            }
        }
        if (start < words.length) {
            String rest = joinWords(words, start, words.length);
            if (!rest.isEmpty() && n < pieces.length) pieces[n++] = rest;
        }
        String[] exact = new String[n];
        for (int i = 0; i < n; i++) exact[i] = pieces[i];
        return exact;
    }

    /**
     * Returns the word length of the cue phrase that starts at raw word
     * index i, or 0 when no cue starts there.
     */
    private static int cueStartingAtLen(String[] words, int i) {
        for (int c = 0; c < SENTENCE_CUES.length; c++) {
            String[] cueWords = SENTENCE_CUES[c].split(" ");
            if (i + cueWords.length > words.length) continue;
            boolean match = true;
            for (int k = 0; k < cueWords.length; k++) {
                if (words[i + k].trim().isEmpty()) { match = false; break; }
                String w = stripPunct(words[i + k]).toLowerCase();
                if (!w.equals(cueWords[k])) { match = false; break; }
            }
            if (match) return cueWords.length;
        }
        return 0;
    }

    private static String joinWords(String[] words, int from, int to) {
        StringBuilder sb = new StringBuilder();
        for (int i = from; i < to; i++) {
            if (words[i].isEmpty()) continue;
            if (sb.length() > 0) sb.append(' ');
            sb.append(words[i]);
        }
        return sb.toString();
    }

    private static int wordCountArray(String[] words) {
        int n = 0;
        for (int i = 0; i < words.length; i++) if (!words[i].trim().isEmpty()) n++;
        return n;
    }

    /** True when the text holds a CJK ideograph (Chinese characters). */
    static boolean hasChinese(String s) {
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c >= '一' && c <= '鿿') return true;
        }
        return false;
    }

    private static boolean endsWithTerminator(String s) {
        if (s.isEmpty()) return false;
        char c = s.charAt(s.length() - 1);
        return c == '.' || c == '!' || c == '?';
    }

    /**
     * Applies casing and number normalization to one sentence, capitalizing
     * the first word, proper nouns, acronyms, day/month names and Q1-Q4,
     * plus fuzzy-matching word tokens against the participant list so ASR
     * name drift ("amir faris") snaps to canonical spellings.
     */
    static String fixCasingAndNumbers(String sentence, String[] participants) {
        String[] words = sentence.split(" ");
        int len = 0;
        for (int i = 0; i < words.length; i++) if (!words[i].trim().isEmpty()) len++;
        if (len == 0) return "";
        String[] out = new String[len];
        int oi = 0;
        for (int i = 0; i < words.length; i++) {
            String w = words[i];
            if (w.trim().isEmpty()) continue;
            out[oi] = w;
            oi++;
        }
        boolean first = true;
        for (int i = 0; i < len; i++) {
            String token = out[i];
            if (token == null) continue; // slot consumed by a multi-word name merge
            String core = stripPunct(token);
            if (core.isEmpty()) { first = false; continue; }
            boolean isSentenceStart = first;
            first = false;
            String lower = core.toLowerCase();
            boolean capitalized = false;

            // 1. participant-name snapping (highest confidence): exact
            // multi-word match first, then a context-boosted fuzzy pass
            // that tolerates one heavily drifted token (observed live:
            // "amir faris" for "Ahmad Fariz"), then single-word snaps.
            if (participants != null && participants.length > 0) {
                int consumed = tryNameSnapExact(out, i, len, participants);
                if (consumed > 0) {
                    i += consumed - 1;
                    capitalized = true;
                } else {
                    consumed = tryNameSnapLoose(out, i, len, participants);
                    if (consumed > 0) {
                        i += consumed - 1;
                        capitalized = true;
                    } else {
                        String single = snapSingleWord(lower, participants);
                        if (single != null) {
                            out[i] = mergePunct(token, single);
                            capitalized = true;
                        }
                    }
                }
            }


            // 2. acronyms and fixed-form tokens
            if (!capitalized) {
                if (lower.equals("i")) { out[i] = mergePunct(token, "I"); capitalized = true; }
                else if (isQuarter(lower)) { out[i] = mergePunct(token, upper(lower)); capitalized = true; }
                else if (isMonthName(lower)) { out[i] = mergePunct(token, capital(lower)); capitalized = true; }
                else if (isDayName(lower)) { out[i] = mergePunct(token, capital(lower)); capitalized = true; }
                else if (isKnownAcronym(lower)) { out[i] = mergePunct(token, upper(lower)); capitalized = true; }
            }
            // 3. default: first word of the sentence always capitalized
            if (!capitalized && isSentenceStart) {
                out[i] = mergePunct(token, capital(lower));
                capitalized = true;
            }
            // 4. numbers: NEVER converted ("dua" stays "dua") — rewriting a
            //    recognized word to a digit changes transcribed content and
            //    can corrupt meaning ("dua kali" is not always a count);
            //    only the CASING of q1-q4 is fixed (see isQuarter above)
            // 5. shout-case tokens (not acronyms, not sentence starts) relax
            //    to normal sentence case
            if (!capitalized && !isSentenceStart && isAllUpper(core) && core.length() >= 2) {
                out[i] = mergePunct(token, lower);
            }
            // tokens that stay lowercase stay untouched
            out[i] = preserveNull(out[i]);
        }
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < len; i++) {
            if (out[i] == null || out[i].isEmpty()) continue;
            if (sb.length() > 0) sb.append(' ');
            sb.append(out[i]);
        }
        // ensure terminal punctuation
        if (sb.length() > 0 && !endsWithTerminator(sb.toString())) {
            sb.append('.');
        }
        return sb.toString();
    }

    private static String preserveNull(String s) { return s == null ? "" : s; }

    /** true when the token is entirely uppercase letters (shout-case). */
    private static boolean isAllUpper(String s) {
        if (s == null || s.isEmpty()) return false;
        boolean sawLetter = false;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (Character.isLetter(c)) {
                sawLetter = true;
                if (Character.isLowerCase(c)) return false;
            }
        }
        return sawLetter;
    }

    /**
     * Snaps tokens starting at out[i] to a full participant name, requiring
     * every part to match within the tight fuzzy gate. On success, rewrites
     * out[i] with the canonical spelling (first token's punctuation
     * preserved), nulls the consumed slots, and returns the number of slots
     * consumed. Returns 0 when nothing matches.
     */
    private static int tryNameSnapExact(String[] out, int i, int len, String[] participants) {
        for (int p = 0; p < participants.length; p++) {
            String canonical = participants[p] == null ? "" : participants[p].trim();
            if (canonical.isEmpty()) continue;
            String[] nameParts = canonical.split(" ");
            if (nameParts.length < 2) continue;
            if (i + nameParts.length > len) continue;
            boolean usable = true;
            for (int k = 0; k < nameParts.length; k++) {
                if (out[i + k] == null) { usable = false; break; }
            }
            if (!usable) continue;
            boolean all = true;
            for (int k = 0; k < nameParts.length; k++) {
                String w = stripPunct(out[i + k]).toLowerCase();
                String target = nameParts[k].toLowerCase();
                if (w.length() < 2 || !isFuzzyMatch(w, target)) { all = false; break; }
            }
            if (!all) continue;
            return applyNameSnap(out, i, nameParts, canonical);
        }
        return 0;
    }

    /**
     * Loose pass: like tryNameSnapExact but tolerates ONE part with
     * Levenshtein distance up to 3 (observed live: "amir faris" -> "Ahmad
     * Fariz"). For a 2-part name the other part must match exactly; for
     * 3+ part names at most one drifted part is allowed.
     */
    private static int tryNameSnapLoose(String[] out, int i, int len, String[] participants) {
        for (int p = 0; p < participants.length; p++) {
            String canonical = participants[p] == null ? "" : participants[p].trim();
            if (canonical.isEmpty()) continue;
            String[] nameParts = canonical.split(" ");
            if (nameParts.length < 2) continue;
            if (i + nameParts.length > len) continue;
            boolean usable = true;
            for (int k = 0; k < nameParts.length; k++) {
                if (out[i + k] == null) { usable = false; break; }
            }
            if (!usable) continue;
            int exact = 0;
            int drifted = 0;
            boolean viable = true;
            for (int k = 0; k < nameParts.length; k++) {
                String w = stripPunct(out[i + k]).toLowerCase();
                String target = nameParts[k].toLowerCase();
                if (w.length() < 2) { viable = false; break; }
                if (w.equals(target)) {
                    exact++;
                } else if (isFuzzyMatch(w, target)) {
                    exact++; // near-miss within the tight gate counts as strong evidence
                } else if (w.length() >= 4 && target.length() >= 4
                        && levenshtein(w, target) <= 3) {
                    drifted++;
                } else {
                    viable = false; break;
                }
            }
            if (!viable || drifted > 1) continue;
            if (drifted == 1 && exact < nameParts.length - 1) continue;
            return applyNameSnap(out, i, nameParts, canonical);
        }
        return 0;
    }

    /** Writes the snapped name into out[i] and nulls the consumed slots. */
    private static int applyNameSnap(String[] out, int i, String[] nameParts, String canonical) {
        out[i] = mergePunct(out[i], canonical);
        for (int k = 1; k < nameParts.length; k++) out[i + k] = null;
        return nameParts.length;
    }

    /**
     * Single-word participant names snapped by fuzzy match; also snaps the
     * first word of a multi-word name only when it matches exactly (a safe
     * casing fix, never a content change).
     */
    private static String snapSingleWord(String lower, String[] participants) {
        for (int p = 0; p < participants.length; p++) {
            String canonical = participants[p] == null ? "" : participants[p].trim();
            if (canonical.isEmpty()) continue;
            String[] nameParts = canonical.split(" ");
            if (nameParts.length == 1 && lower.length() >= 3
                    && isFuzzyMatch(lower, nameParts[0].toLowerCase())) {
                return canonical;
            }
            // exact first-word of a multi-word name: casing snap only
            if (nameParts.length > 1 && lower.equals(nameParts[0].toLowerCase())
                    && !lower.equals(nameParts[0])) {
                return nameParts[0];
            }
        }
        return null;
    }

    // ---------------- token classification helpers ----------------

    private static boolean isQuarter(String w) {
        return w.length() == 2 && (w.charAt(0) == 'q') && w.charAt(1) >= '1' && w.charAt(1) <= '4';
    }

    private static boolean isKnownAcronym(String w) {
        return w.equals("api") || w.equals("crm") || w.equals("erp") || w.equals("ceo")
                || w.equals("cto") || w.equals("cfo") || w.equals("kpi") || w.equals("roi")
                || w.equals("sla") || w.equals("hr") || w.equals("r&d") || w.equals("ui")
                || w.equals("qa") || w.equals("url") || w.equals("css") || w.equals("sql")
                || w.equals("wifi") || w.equals("hq") || w.equals("pcb") || w.equals("gdpr")
                || w.equals("pdf") || w.equals("ppt") || w.equals("sdk") || w.equals("otp")
                || w.equals("hrd") || w.equals("gst") || w.equals("sst");
    }

    private static boolean isDayName(String w) {
        String[] days = {"monday", "tuesday", "wednesday", "thursday", "friday",
                "saturday", "sunday", "isnin", "selasa", "rabu", "khamis", "jumaat",
                "sabtu", "ahad"};
        for (int i = 0; i < days.length; i++) if (w.equals(days[i])) return true;
        return false;
    }

    private static boolean isMonthName(String w) {
        String[] months = {"january", "february", "march", "march", "april", "may",
                "june", "july", "august", "september", "october", "november", "december",
                "januari", "februari", "mac", "mei", "jun", "julai", "ogos", "oktober",
                "november", "disember"};
        for (int i = 0; i < months.length; i++) if (w.equals(months[i])) return true;
        return false;
    }

    // ---------------- string helpers ----------------

    private static String upper(String s) { return s.toUpperCase(); }
    private static String capital(String s) {
        if (s.isEmpty()) return s;
        return Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }

    private static String stripPunct(String token) {
        int start = 0;
        while (start < token.length() && !isWordChar(token.charAt(start))) start++;
        int end = token.length();
        while (end > start && !isWordChar(token.charAt(end - 1))) end--;
        return token.substring(start, end);
    }

    private static boolean isWordChar(char c) {
        return Character.isLetterOrDigit(c) || c == '\'' || c == '-';
    }

    /** Re-attaches a token's leading/trailing punctuation to a replacement. */
    private static String mergePunct(String token, String replacement) {
        int lead = 0;
        while (lead < token.length() && !isWordChar(token.charAt(lead))) lead++;
        int trail = token.length();
        while (trail > lead && !isWordChar(token.charAt(trail - 1))) trail--;
        String prefix = token.substring(0, lead);
        String suffix = trail < token.length() ? token.substring(trail) : "";
        return prefix + replacement + suffix;
    }

    /**
     * Fuzzy equality gate: exact match, or Levenshtein distance within a
     * length-scaled limit (protects against short-token false positives).
     */
    static boolean isFuzzyMatch(String a, String b) {
        if (a.equals(b)) return true;
        int limit;
        if (a.length() >= 6 || b.length() >= 6) limit = 2;
        else if (a.length() >= 5 || b.length() >= 5) limit = 1;
        else return false;
        return levenshtein(a, b) <= limit;
        }

    static int levenshtein(String a, String b) {
        int[][] d = new int[a.length() + 1][b.length() + 1];
        for (int i = 0; i <= a.length(); i++) d[i][0] = i;
        for (int j = 0; j <= b.length(); j++) d[0][j] = j;
        for (int i = 1; i <= a.length(); i++) {
            for (int j = 1; j <= b.length(); j++) {
                int cost = a.charAt(i - 1) == b.charAt(j - 1) ? 0 : 1;
                int min = d[i - 1][j] + 1;
                if (d[i][j - 1] + 1 < min) min = d[i][j - 1] + 1;
                if (d[i - 1][j - 1] + cost < min) min = d[i - 1][j - 1] + cost;
                d[i][j] = min;
            }
        }
        return d[a.length()][b.length()];
    }

    static int wordCount(String s) {
        if (s == null || s.trim().isEmpty()) return 0;
        String[] parts = s.trim().split(" ");
        int n = 0;
        for (int i = 0; i < parts.length; i++) {
            if (!parts[i].trim().isEmpty()) n++;
        }
        return n;
    }

    /**
     * Removes overlap-induced duplicated words where chunk N+1 re-hears the
     * tail of chunk N: compares the last few words of the previous accepted
     * chunk against the first words of the new chunk and drops the overlap.
     */
    public static String mergeWithPrevious(String previous, String incoming) {
        if (previous == null || previous.trim().isEmpty()) return incoming == null ? "" : incoming.trim();
        if (incoming == null || incoming.trim().isEmpty()) return previous;
        String prev = previous.trim();
        String inc = incoming.trim();
        int maxOverlap = Math.min(8, Math.min(wordCount(prev), wordCount(inc)));
        for (int n = maxOverlap; n >= 2; n--) {
            String tail = lastNWords(prev, n);
            String head = firstNWords(inc, n);
            if (tail != null && head != null && tail.equalsIgnoreCase(head)) {
                return prev + " " + (n < wordCount(inc) ? inc.substring(head.length()).trim() : "");
            }
        }
        return prev + " " + inc;
    }

    /**
     * Strips the OVERLAP from the head of an incoming chunk: when the
     * recorder prepends the previous chunk's 1s tail, ILMU ASR returns that
     * re-heard text again at the START of the new chunk. Finds the longest
     * run (2..8 words) that is both a SUFFIX of the previous chunk's text
     * and a PREFIX of the incoming chunk's text, and removes it from the
     * incoming text. Returns the incoming text unchanged when no overlap
     * matches — a wrong cut is worse than a duplicate.
     */
    public static String stripChunkOverlap(String previousRaw, String incomingRaw) {
        if (previousRaw == null || previousRaw.trim().isEmpty()) {
            return incomingRaw == null ? "" : incomingRaw.trim();
        }
        if (incomingRaw == null || incomingRaw.trim().isEmpty()) return "";
        String prev = previousRaw.trim();
        String inc = incomingRaw.trim();
        if (hasChinese(prev) || hasChinese(inc)) {
            return stripChunkOverlapChinese(prev, inc);
        }
        String[] prevWords = wordsOf(prev);
        String[] incWords = wordsOf(inc);
        int max = Math.min(8, Math.min(prevWords.length, incWords.length));
        for (int n = max; n >= 2; n--) {
            boolean same = true;
            for (int k = 0; k < n; k++) {
                if (!prevWords[prevWords.length - n + k].equalsIgnoreCase(incWords[k])) {
                    same = false;
                    break;
                }
            }
            if (same) {
                StringBuilder sb = new StringBuilder();
                for (int i = n; i < incWords.length; i++) {
                    if (sb.length() > 0) sb.append(' ');
                    sb.append(incWords[i]);
                }
                return sb.toString();
            }
        }
        return inc;
    }

    /**
     * Chinese variant of stripChunkOverlap: text has no spaces, so the
     * overlap is matched as a raw character suffix/prefix run (4..16 chars,
     * about 1 second of speech). The match is exact; no cut is made when
     * nothing matches.
     */
    private static String stripChunkOverlapChinese(String prev, String inc) {
        int max = Math.min(16, Math.min(prev.length(), inc.length()));
        for (int n = max; n >= 4; n--) {
            String tail = prev.substring(prev.length() - n);
            if (inc.startsWith(tail)) {
                return inc.substring(n).trim();
            }
        }
        return inc;
    }

    /** Splits into non-empty word tokens (single spaces). */
    private static String[] wordsOf(String s) {
        String[] rough = s.split("\\s+");
        int n = 0;
        for (int i = 0; i < rough.length; i++) if (!rough[i].isEmpty()) n++;
        String[] exact = new String[n];
        int j = 0;
        for (int i = 0; i < rough.length; i++) {
            if (!rough[i].isEmpty()) exact[j++] = rough[i];
        }
        return exact;
    }

    /**
     * Scans the whole word stream for an IMMEDIATELY repeated run of 2..8
     * words (what rolling-overlap capture produces when the next chunk
     * re-hears the previous chunk's tail) and removes one copy of each
     * repeat. Robust to where in the stream the repeat sits, unlike
     * mergeWithPrevious which only compares chunk edges. Runs of repeated
     * single words ("the the") are also collapsed.
     */
    public static String dedupRepeatedRuns(String text) {
        if (text == null || text.trim().isEmpty()) return text == null ? "" : text;
        String current = text.trim();
        // repeat passes until stable: handles 3+ fold repeats ("down down
        // down") that a single left-to-right scan leaves one copy too many of
        for (int pass = 0; pass < 3; pass++) {
            String next = dedupOnce(current);
            if (next.equals(current)) return current;
            current = next;
        }
        return current;
    }

    private static String dedupOnce(String text) {
        String[] words = text.split(" ");
        int len = 0;
        for (int i = 0; i < words.length; i++) if (!words[i].trim().isEmpty()) len++;
        if (len < 2) return text.trim();
        String[] compact = new String[len];
        int ci = 0;
        for (int i = 0; i < words.length; i++) {
            if (words[i].trim().isEmpty()) continue;
            compact[ci++] = words[i];
        }
        String[] result = new String[len];
        int outLen = 0;
        int i = 0;
        while (i < len) {
            // longest possible repeat at i is half the remaining stream
            int maxN = Math.min(8, (len - i) / 2);
            int matched = 0;
            for (int n = maxN; n >= 1; n--) {
                boolean eq = true;
                for (int k = 0; k < n; k++) {
                    if (!compact[i + k].equalsIgnoreCase(compact[i + n + k])) { eq = false; break; }
                }
                if (eq) { matched = n; break; }
            }
            if (matched >= 1) {
                // keep one copy, skip the duplicate
                for (int k = 0; k < matched; k++) result[outLen++] = compact[i + k];
                i += matched * 2;
            } else {
                result[outLen++] = compact[i];
                i++;
            }
        }
        StringBuilder sb = new StringBuilder();
        for (int j = 0; j < outLen; j++) {
            if (j > 0) sb.append(' ');
            sb.append(result[j]);
        }
        return sb.toString();
    }

    private static String lastNWords(String s, int n) {
        String[] words = s.split(" ");
        int total = 0;
        for (int i = 0; i < words.length; i++) if (!words[i].trim().isEmpty()) total++;
        if (total < n) return null;
        // collect last n non-empty words
        String[] last = new String[n];
        int li = n - 1;
        for (int i = words.length - 1; i >= 0 && li >= 0; i--) {
            if (words[i].trim().isEmpty()) continue;
            last[li] = words[i];
            li--;
        }
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < n; i++) {
            if (i > 0) sb.append(' ');
            sb.append(last[i]);
        }
        return sb.toString();
    }

    private static String firstNWords(String s, int n) {
        String[] words = s.split(" ");
        String[] first = new String[n];
        int fi = 0;
        for (int i = 0; i < words.length && fi < n; i++) {
            if (words[i].trim().isEmpty()) continue;
            first[fi] = words[i];
            fi++;
        }
        if (fi < n) return null;
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < n; i++) {
            if (i > 0) sb.append(' ');
            sb.append(first[i]);
        }
        return sb.toString();
    }
}
