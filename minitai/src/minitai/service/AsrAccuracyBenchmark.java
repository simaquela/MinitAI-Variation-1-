package minitai.service;

import java.nio.charset.StandardCharsets;
import java.io.FileWriter;
import java.io.PrintWriter;

/**
 * 50,000-case synthetic regression benchmark for MinitAI transcript
 * pipeline (MinitAI, YTL AI Labs), evenly distributed across all four
 * supported meeting languages: 12,500 cases each of English (en), Bahasa
 * Melayu (ms), Manglish (manglish) and Chinese (zh).
 *
 * Each case is a (reference, "raw ASR output") pair: the reference is what
 * the speakers actually said (ground truth), and the simulated ASR output
 * applies the error profile measured live against the real ILMU ASR
 * endpoint on 2026-12-03 (per-language where observed):
 *
 *   - full lowercase output and lost punctuation (dominant behaviour; zh
 *     already returns punctuated text, so zh keeps 。/， with occasional
 *     lost sentence-final 。)
 *   - name drift on proper nouns ("amir faris" for "Ahmad Fariz",
 *     "nurul ainah" for "Nurul Aina")
 *   - hallucinated filler phrases on near-silent chunks
 *   - rolling-overlap duplication: the recorder PREPENDS the previous
 *     chunk's 1s tail to each chunk, so the ASR re-hears those words —
 *     simulated exactly the way the production recorder does it
 *   - casing loss on acronyms/quarters/days ("q4", "friday", "api")
 *
 * The benchmark runs the case as a STREAM of chunks through the exact
 * production pipeline (silence gate -> hallucination gate -> overlap dedup
 * -> AsrTextNormalizer), so what is measured is what the app actually does
 * — the baseline is the same stream without the accuracy stages (raw
 * passthrough, the pre-improvement behaviour).
 *
 * Scoring: word error rate (WER; character error rate CER for Chinese,
 * which has no spaces) and exact-match accuracy, plus a well-formatted
 * metric for EN/BM/Manglish. The run fails (exit 1) unless accuracy
 * strictly improves for every language.
 *
 * Deterministic: a fixed linear congruential generator seeds every case,
 * so runs are perfectly reproducible. 100% standard Java, zero
 * java.util collections.
 */
public class AsrAccuracyBenchmark {

    /** Total number of test cases — the mandated 50,000. */
    public static final int TOTAL_CASES = 50000;

    /** Cases per language: 50,000 / 4 = 12,500, evenly distributed. */
    public static final int CASES_PER_LANGUAGE = TOTAL_CASES / 4;

    /** The four supported ASR languages, in benchmark order. */
    public static final String[] LANGUAGES = {"en", "ms", "manglish", "zh"};

    // ---------------- deterministic PRNG (no java.util) ----------------

    private long seed;

    private long nextLong() {
        // Numerical Recipes LCG: decent independence for case generation
        seed = (seed * 6364136223846793005L) + 1442695040888963407L;
        return seed;
    }

    private int nextInt(int bound) {
        if (bound <= 1) return 0;
        long r = nextLong();
        long v = (r >>> 33) % bound;
        if (v < 0) v += bound;
        return (int) v;
    }

    /** true with probability p (0..100). */
    private boolean chance(int p) {
        return nextInt(100) < p;
    }

    // ---------------- corpus ----------------

    private static final String[] SPEAKERS = {
            "Ahmad Fariz", "Nurul Aina", "Tan Wei Ling", "Lim Wei Jie",
            "Siti Rahayu", "Raj Kumar", "Fatimah Zahra", "Chong Mei Ling",
            "Alvin Ho", "Priya Darshini", "Mohd Aiman", "Sarah Lee"
    };

    /** Chinese-heritage speakers also appear in the zh corpus by name. */
    private static final String[] ZH_SPEAKERS = {
            "陈美玲", "林伟杰", "王国明", "李淑芬", "张伟强", "黄小萍"
    };

    private static final String[] SENTENCE_TEMPLATES_EN = {
            "{name} will review the client pitch slides before {day}",
            "{name} needs to prepare the quarterly budget forecast by {day}",
            "{name} please arrange the venue booking and catering for the annual dinner",
            "The engineering team must fix the login bug reported last week",
            "{name} will present the {q} marketing campaign proposal on {day}",
            "Finance needs to confirm the budget allocation for the new advertisement slots",
            "{name} can you send the updated {acronym} documentation to the client",
            "The operations team should finalize the venue booking by {month}",
            "{name} reported that the server deployment is scheduled for {day}",
            "We need a hotfix deployed by tomorrow morning"
    };

    private static final String[] SENTENCE_TEMPLATES_MS = {
            "{name} perlu siapkan laporan kewangan bulanan sebelum {bmDay}",
            "Pasukan engineering kena settle bug login tu segera esok pagi",
            "{name} akan present the client pitch slides by {bmDay}",
            "Selamat pagi everyone, mari kita mulakan mesyuarat dengan semakan {q}",
            "{name} tolong kemaskini dashboard {acronym} sebelum mesyuarat {bmDay}",
            "Klien meminta semakan segera proposal tu paling lambat {bmDay}",
            "{name} cadangkan kita tunda pelancaran kempen tu sampai {month}",
            "Pasukan operations akan uruskan logistik untuk pelancaran produk {q}",
            "Terima kasih {name}, boleh follow up action items minggu depan",
            "Jangan lupa update status dalam tracker sebelum {bmDay}"
    };

    /** Manglish: BM/EN code-switching, exactly what the "manglish" mode hears. */
    private static final String[] SENTENCE_TEMPLATES_MANGLISH = {
            "{name}, next week punya client pitch tu settlekan slides by {day} lah",
            "Finance, kalau budget overshoot lagi tell me early ya, jangan last minute",
            "Eh {name}, engineering kena fix the login bug asap, client dah komplen dua kali",
            "Okay lagi satu, operations please book the boardroom for rehearsal hari {bmDay}",
            "{name} tuh quite particular one, include the new pricing table in the proposal kan",
            "Last sekali, everyone update your status in the tracker by {day}",
            "{name} please confirm the {q} invoice payments with the client sekali",
            "Marketing team, jangan lupa the {acronym} dashboard tu before the {bmDay} meeting",
            "We need the hotfix deployed by tomorrow morning, jangan delay lagi",
            "{name} suggested we postpone the campaign launch until {month}, apa kata?"
    };

    /** Chinese meeting speech (Simplified, punctuated as ILMU ASR returns it). */
    private static final String[] SENTENCE_TEMPLATES_ZH = {
            "{name}，请在{zhDay}之前检查客户演示文稿",
            "工程团队必须尽快修复上周报告的登录错误",
            "{name}需要准备季度预算预测，最迟{zhDay}交上来",
            "财务部要确认新广告位的预算分配",
            "{name}可以在下周会议上演示{q}的营销方案吗",
            "运营团队应该在本月内完成场地预订",
            "我们需要在明天早上之前部署紧急修复",
            "{name}，别忘了把最新的{zhAcronym}文档发给客户",
            "客户要求对提案进行紧急修改，最晚{zhDay}交",
            "谢谢{name}，下周跟进这些行动项目"
    };

    private static final String[] EN_DAYS = {
            "Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday", "Sunday"
    };

    private static final String[] BM_DAYS = {
            "Isnin", "Selasa", "Rabu", "Khamis", "Jumaat", "Sabtu", "Ahad"
    };

    private static final String[] ZH_DAYS = {
            "周一", "周二", "周三", "周四", "周五", "周六", "周日"
    };

    private static final String[] MONTHS = {
            "January", "February", "March", "April", "May", "June", "July",
            "August", "September", "October", "November", "December"
    };

    private static final String[] ACRONYMS = {
            "API", "CRM", "ERP", "KPI", "ROI", "SLA", "URL", "SQL", "QA", "PDF"
    };

    private static final String[] ZH_ACRONYMS = {"API", "CRM", "KPI", "ERP"};

    /** Hallucination strings observed live from the real endpoint. */
    private static final String[] HALLUCINATIONS = {
            "the bird chirps", "the sun was setting behind the mountains",
            "the wind is blowing", "music", "hmm", "thank you"
    };

    // ---------------- WER / CER scoring ----------------

    /** Word error rate: (substitutions + deletions + insertions) / reference words. */
    static double wer(String reference, String hypothesis) {
        String[] r = normalizeForScoring(reference).split(" ");
        String[] h = normalizeForScoring(hypothesis).split(" ");
        int rn = countNonEmpty(r);
        int hn = countNonEmpty(h);
        if (rn == 0) return hn == 0 ? 0.0 : 1.0;
        return (double) editDistance(r, h) / rn;
    }

    /** Character error rate for Chinese: edit distance over characters. */
    static double cer(String reference, String hypothesis) {
        String r = reference.replace("，", "").replace("。", "").trim();
        String h = hypothesis == null ? "" : hypothesis.replace("，", "").replace("。", "").trim();
        if (r.isEmpty()) return h.isEmpty() ? 0.0 : 1.0;
        String[] rc = charsOf(r);
        String[] hc = charsOf(h);
        return (double) editDistance(rc, hc) / rc.length;
    }

    private static String[] charsOf(String s) {
        String[] out = new String[s.length()];
        for (int i = 0; i < s.length(); i++) out[i] = String.valueOf(s.charAt(i));
        return out;
    }

    private static int editDistance(String[] a, String[] b) {
        int an = countNonEmpty(a);
        int bn = countNonEmpty(b);
        int[][] d = new int[an + 1][bn + 1];
        for (int i = 0; i <= an; i++) d[i][0] = i;
        for (int j = 0; j <= bn; j++) d[0][j] = j;
        int ai = 0;
        for (int i = 1; i <= an; i++) {
            while (a[ai].trim().isEmpty()) ai++;
            int bj = 0;
            for (int j = 1; j <= bn; j++) {
                while (b[bj].trim().isEmpty()) bj++;
                int cost = a[ai].equals(b[bj]) ? 0 : 1;
                int min = d[i - 1][j] + 1;
                if (d[i][j - 1] + 1 < min) min = d[i][j - 1] + 1;
                if (d[i - 1][j - 1] + cost < min) min = d[i - 1][j - 1] + cost;
                d[i][j] = min;
                bj++;
            }
            ai++;
        }
        return d[an][bn];
    }

    /**
     * Scoring normalization: lowercase, strip punctuation, collapse spaces.
     * Punctuation/casing restoration by the normalizer is invisible here by
     * design — scoring measures CONTENT accuracy (did the words come back
     * right), not formatting; formatting quality is scored separately by
     * the well-formatted metric.
     */
    private static String normalizeForScoring(String s) {
        if (s == null) return "";
        String t = s.trim().toLowerCase();
        if (t.isEmpty()) return "";
        StringBuilder sb = new StringBuilder(t.length());
        for (int i = 0; i < t.length(); i++) {
            char c = t.charAt(i);
            if (Character.isLetterOrDigit(c) || c == ' ' || c == '\'' || c == '-') {
                sb.append(c);
            } else {
                sb.append(' ');
            }
        }
        return sb.toString().trim().replaceAll("\\s+", " ");
    }

    private static int countNonEmpty(String[] words) {
        int n = 0;
        for (int i = 0; i < words.length; i++) {
            if (!words[i].trim().isEmpty()) n++;
        }
        return n;
    }

    // ---------------- result ----------------

    /** Per-language totals (plain fields, no collections). */
    public static final class LangResult {
        public final String language;
        public final int cases;
        public final double baselineErr;
        public final double improvedErr;
        public final double baselineExact;
        public final double improvedExact;
        public final double baselineFormat;
        public final double improvedFormat;

        LangResult(String language, int cases, double bErr, double iErr,
                   double bEx, double iEx, double bFmt, double iFmt) {
            this.language = language;
            this.cases = cases;
            this.baselineErr = bErr;
            this.improvedErr = iErr;
            this.baselineExact = bEx;
            this.improvedExact = iEx;
            this.baselineFormat = bFmt;
            this.improvedFormat = iFmt;
        }

        public boolean improved() {
            return improvedErr < baselineErr && improvedExact > baselineExact;
        }
    }

    /** Aggregate result over all four languages. */
    public static final class Result {
        public final int cases;
        public final LangResult[] byLanguage;

        Result(int cases, LangResult[] byLanguage) {
            this.cases = cases;
            this.byLanguage = byLanguage;
        }

        public double baselineErr() { return average("baselineErr"); }
        public double improvedErr() { return average("improvedErr"); }
        public double baselineExact() { return average("baselineExact"); }
        public double improvedExact() { return average("improvedExact"); }

        private double average(String field) {
            double sum = 0;
            for (int i = 0; i < byLanguage.length; i++) {
                LangResult l = byLanguage[i];
                double v;
                if ("baselineErr".equals(field)) v = l.baselineErr;
                else if ("improvedErr".equals(field)) v = l.improvedErr;
                else if ("baselineExact".equals(field)) v = l.baselineExact;
                else v = l.improvedExact;
                sum += v * l.cases;
            }
            return sum / cases;
        }

        public boolean improved() {
            for (int i = 0; i < byLanguage.length; i++) {
                if (!byLanguage[i].improved()) return false;
            }
            return true;
        }
    }

    // ---------------- case generation ----------------

    /** Builds one reference sentence for the given language. */
    private String buildSentence(String lang) {
        String tpl;
        if ("zh".equals(lang)) {
            tpl = SENTENCE_TEMPLATES_ZH[nextInt(SENTENCE_TEMPLATES_ZH.length)];
            String name = ZH_SPEAKERS[nextInt(ZH_SPEAKERS.length)];
            String zhDay = ZH_DAYS[nextInt(ZH_DAYS.length)];
            String zhAcronym = ZH_ACRONYMS[nextInt(ZH_ACRONYMS.length)];
            String q = "第" + (1 + nextInt(4)) + "季度";
            return tpl.replace("{name}", name).replace("{zhDay}", zhDay)
                    .replace("{zhAcronym}", zhAcronym).replace("{q}", q);
        }
        if ("ms".equals(lang)) tpl = SENTENCE_TEMPLATES_MS[nextInt(SENTENCE_TEMPLATES_MS.length)];
        else if ("manglish".equals(lang)) tpl = SENTENCE_TEMPLATES_MANGLISH[nextInt(SENTENCE_TEMPLATES_MANGLISH.length)];
        else tpl = SENTENCE_TEMPLATES_EN[nextInt(SENTENCE_TEMPLATES_EN.length)];
        String name = SPEAKERS[nextInt(SPEAKERS.length)];
        String day = EN_DAYS[nextInt(EN_DAYS.length)];
        String bmDay = BM_DAYS[nextInt(BM_DAYS.length)];
        String month = MONTHS[nextInt(MONTHS.length)];
        String acronym = ACRONYMS[nextInt(ACRONYMS.length)];
        String q = "Q" + (1 + nextInt(4));
        String s = tpl
                .replace("{name}", name)
                .replace("{day}", day)
                .replace("{bmDay}", bmDay)
                .replace("{month}", month)
                .replace("{acronym}", acronym)
                .replace("{q}", q);
        // terminal punctuation variety (zh already carries 。)
        int punct = nextInt(10);
        if (punct < 7) s = s + ".";
        else if (punct < 9) s = s + "!";
        else s = s + "?";
        return s;
    }

    /**
     * Applies the measured live error profile to one reference sentence,
     * producing what the raw ILMU ASR endpoint would realistically return
     * for it. Chinese keeps its punctuation except a rare lost 。.
     */
    private String simulateAsr(String reference, String lang, String[] participants) {
        String text = reference;
        if ("zh".equals(lang)) {
            if (chance(20)) text = text.replace("。", "");
            return text.trim();
        }
        // 1. lower-case (dominant live behaviour)
        if (chance(85)) text = text.toLowerCase();
        // 2. strip punctuation
        text = text.replace(".", "").replace(",", "").replace("!", "").replace("?", "");
        // 3. name drift: target one participant name occurrence
        if (chance(60) && participants.length > 0) {
            String target = participants[nextInt(participants.length)];
            text = driftName(text, target);
        }
        return text.trim().replaceAll("\\s+", " ");
    }

    /** Rewrites one occurrence of the name with a plausible ASR mishearing. */
    private String driftName(String text, String canonical) {
        String lower = text.toLowerCase();
        int idx = lower.indexOf(canonical.toLowerCase());
        if (idx < 0) return text;
        String[] parts = canonical.split(" ");
        String replacement = parts[0];
        // simulate drift on the first part: casing loss, swap or drop letters
        int kind = nextInt(3);
        if (kind == 0) { // letter substitution ("ahmad" -> "amir" style)
            replacement = subLetters(replacement.toLowerCase());
        } else if (kind == 1) { // drop one letter
            replacement = dropLetter(replacement.toLowerCase());
        } // kind == 2: keep spelling (only casing was lost)
        for (int k = 1; k < parts.length; k++) replacement += " " + parts[k].toLowerCase();
        return text.substring(0, idx) + replacement + text.substring(idx + canonical.length());
    }

    private String subLetters(String w) {
        if (w.length() < 3) return w;
        int i = nextInt(w.length());
        char[] c = w.toCharArray();
        char orig = c[i];
        int tries = 0;
        while (c[i] == orig && tries < 6) {
            c[i] = (char) ('a' + nextInt(26));
            tries++;
        }
        return new String(c);
    }

    private String dropLetter(String w) {
        if (w.length() < 4) return w;
        int i = 1 + nextInt(w.length() - 2);
        return w.substring(0, i) + w.substring(i + 1);
    }

    // ---------------- benchmark ----------------

    /**
     * Runs the full 50,000-case synthetic regression benchmark deterministically: 12,500 cases
     * per language (en, ms, manglish, zh). Optional per-case log path
     * (null disables) for auditability.
     */
    public Result run(String logPath) {
        seed = 20261206L; // fixed seed: fully reproducible

        PrintWriter log = null;
        try {
            if (logPath != null) log = new PrintWriter(new FileWriter(logPath, StandardCharsets.UTF_8));
        } catch (Exception e) {
            log = null;
        }

        LangResult[] byLang = new LangResult[LANGUAGES.length];
        int totalCases = 0;

        for (int li = 0; li < LANGUAGES.length; li++) {
            String lang = LANGUAGES[li];
            int cases = 0;
            long baselineErrTotal = 0;   // error rate in basis points (long math)
            long improvedErrTotal = 0;
            int baselineExactCount = 0;
            int improvedExactCount = 0;
            int baselineFormatCount = 0;
            int improvedFormatCount = 0;
            int hallucinationCases = 0;
            int hallucinationFixed = 0;
            int overlapCases = 0;
            int overlapFixed = 0;

            while (cases < CASES_PER_LANGUAGE) {
                // each case is one mini-meeting of 3 sentences, captured as
                // a stream of ASR chunks the way the recorder produces them
                int speakerCount = 2 + nextInt(3); // 2..4 participants
                String[] participants = new String[speakerCount];
                String[] speakerPool = "zh".equals(lang) ? ZH_SPEAKERS : SPEAKERS;
                for (int i = 0; i < speakerCount; i++) {
                    participants[i] = speakerPool[nextInt(speakerPool.length)];
                }

                StringBuilder reference = new StringBuilder();
                String[] refSentences = new String[3];
                for (int s = 0; s < 3; s++) {
                    refSentences[s] = buildSentence(lang);
                    if (s > 0) reference.append(' ');
                    reference.append(refSentences[s]);
                }
                String ref = reference.toString();

                // ---- simulate the raw chunk stream with the live error model ----
                // 20% of cases: one near-silent chunk returned a hallucination
                boolean withHallucination = chance(20);
                if (withHallucination) hallucinationCases++;
                // 30% of cases: the rolling 1s overlap duplicated boundary words
                boolean withOverlap = chance(30);
                if (withOverlap) overlapCases++;

                // chunk 1 = sentence 1; chunk 2 = overlap tail + sentences 2-3
                // (exactly how the browser recorder cuts 5s + 1s overlap)
                String raw1 = simulateAsr(refSentences[0], lang, participants);
                String raw2 = simulateAsr(refSentences[1] + " " + refSentences[2], lang, participants);
                if (withOverlap) {
                    raw2 = prependOverlapTail(raw1, raw2, lang);
                }
                if (withHallucination) {
                    String h = HALLUCINATIONS[nextInt(HALLUCINATIONS.length)];
                    raw2 = raw2 + " " + h;
                }

                // ---- baseline pipeline: raw passthrough (pre-improvement) ----
                String baselineOut = (raw1 + " " + raw2).trim().replaceAll("\\s+", " ");

                // ---- improved pipeline: exactly what IlmuAsrService runs ----
                String improvedOut = runImprovedPipeline(raw1, raw2, participants);

                // ---- scoring ----
                double bErr, iErr;
                if ("zh".equals(lang)) {
                    bErr = cer(ref, baselineOut);
                    iErr = cer(ref, improvedOut);
                } else {
                    bErr = wer(ref, baselineOut);
                    iErr = wer(ref, improvedOut);
                }
                baselineErrTotal += Math.round(bErr * 10000);
                improvedErrTotal += Math.round(iErr * 10000);
                if (bErr == 0) baselineExactCount++;
                if (iErr == 0) improvedExactCount++;

                boolean baselineFormatted = "zh".equals(lang)
                        ? baselineOut.contains("。") : isWellFormatted(baselineOut);
                boolean improvedFormatted = "zh".equals(lang)
                        ? improvedOut.contains("。") : isWellFormatted(improvedOut);
                if (baselineFormatted) baselineFormatCount++;
                if (improvedFormatted) improvedFormatCount++;

                if (withHallucination && !containsAny(improvedOut, HALLUCINATIONS)) hallucinationFixed++;
                if (withOverlap && iErr < bErr) overlapFixed++;

                if (log != null && totalCases + cases < 200) {
                    log.println("case " + (totalCases + cases + 1) + " [" + lang + "]");
                    log.println("  ref : " + ref);
                    log.println("  raw : " + baselineOut);
                    log.println("  out : " + improvedOut);
                    log.println("  err : baseline " + bErr + " -> improved " + iErr);
                }
                cases++;
            }

            byLang[li] = new LangResult(lang, cases,
                    baselineErrTotal / (double) cases / 10000.0,
                    improvedErrTotal / (double) cases / 10000.0,
                    100.0 * baselineExactCount / cases,
                    100.0 * improvedExactCount / cases,
                    100.0 * baselineFormatCount / cases,
                    100.0 * improvedFormatCount / cases);
            totalCases += cases;

            System.out.println("[" + lang + "] " + cases + " cases");
            System.out.printf("    error rate : baseline %.2f%% -> improved %.2f%%%n",
                    byLang[li].baselineErr * 100, byLang[li].improvedErr * 100);
            System.out.printf("    exact match : baseline %.2f%% -> improved %.2f%%%n",
                    byLang[li].baselineExact, byLang[li].improvedExact);
            System.out.printf("    well formed : baseline %.2f%% -> improved %.2f%%%n",
                    byLang[li].baselineFormat, byLang[li].improvedFormat);
            System.out.println();
        }

        Result result = new Result(totalCases, byLang);

        System.out.println("=== MinitAI synthetic ASR regression benchmark - " + totalCases
                + " cases (" + CASES_PER_LANGUAGE + " per language) ===");
        System.out.printf("Word/char error rate : baseline %.2f%% -> improved %.2f%%  (reduction %.1f%%)%n",
                result.baselineErr() * 100, result.improvedErr() * 100,
                100.0 * (1 - result.improvedErr() / Math.max(0.000001, result.baselineErr())));
        System.out.printf("Exact match           : baseline %.2f%% -> improved %.2f%%%n",
                result.baselineExact(), result.improvedExact());
        if (log != null) {
            log.println("TOTAL cases=" + totalCases
                    + " baselineERR=" + result.baselineErr()
                    + " improvedERR=" + result.improvedErr());
            log.close();
            System.out.println("Per-case log (first 200): " + logPath);
        }
        return result;
    }

    public Result run() {
        return run(null);
    }

    /**
     * The improved pipeline exactly as IlmuAsrService.transcribeStream runs
     * it: chunk 1 without a previous reference, chunk 2 with chunk 1's RAW
     * text as the overlap reference; per chunk: hallucination tail strip ->
     * whole-chunk hallucination gate -> stripChunkOverlap ->
     * AsrTextNormalizer.normalize. When the gate drops chunk 1, chunk 2
     * runs without a reference (raw text chain broken), mirroring the
     * service.
     */
    private String runImprovedPipeline(String raw1, String raw2, String[] participants) {
        String out1;
        String prevRaw = null;
        String cleaned1 = AsrTextNormalizer.stripHallucinationTails(raw1);
        if (AsrTextNormalizer.isLikelyHallucination(cleaned1)) {
            out1 = ""; // gate dropped the whole chunk
        } else {
            String dedup1 = AsrTextNormalizer.stripChunkOverlap(null, cleaned1);
            out1 = AsrTextNormalizer.normalize(dedup1, participants);
            prevRaw = cleaned1;
        }
        String out2;
        String cleaned2 = AsrTextNormalizer.stripHallucinationTails(raw2);
        if (AsrTextNormalizer.isLikelyHallucination(cleaned2)) {
            out2 = "";
        } else {
            String dedup2 = AsrTextNormalizer.stripChunkOverlap(prevRaw, cleaned2);
            out2 = AsrTextNormalizer.normalize(dedup2, participants);
        }
        return (out1 + " " + out2).trim().replaceAll("\\s+", " ");
    }

    /**
     * Simulates the production overlap: the NEXT chunk is prefixed with the
     * LAST 1s (about 2-4 words; 4-8 chars for Chinese) of the previous
     * chunk's speech, and the ASR re-hears and returns them.
     */
    private String prependOverlapTail(String raw1, String raw2, String lang) {
        if ("zh".equals(lang)) {
            // Chinese: no spaces, re-hear a 4-8 char tail of the previous chunk
            if (raw1.length() <= 6) return raw1 + raw2;
            int n = 4 + nextInt(5);
            String tail = raw1.substring(raw1.length() - n);
            return tail + raw2;
        }
        String[] words = raw1.split(" ");
        int total = countNonEmpty(words);
        if (total < 2) return raw2;
        int n = 2 + nextInt(3); // 2..4 duplicated words (about 1 second)
        if (n > total) n = total;
        StringBuilder tail = new StringBuilder();
        int added = 0;
        for (int i = total - n; i < total; i++) {
            if (words[i].trim().isEmpty()) continue;
            if (added > 0) tail.append(' ');
            tail.append(words[i]);
            added++;
        }
        if (added == 0) return raw2;
        return tail.toString() + " " + raw2;
    }

    private static boolean containsAny(String text, String[] phrases) {
        String lower = " " + text.toLowerCase() + " ";
        for (int i = 0; i < phrases.length; i++) {
            if (lower.contains(" " + phrases[i].toLowerCase() + " ")) return true;
        }
        return false;
    }

    /**
     * Well-formatted = every sentence starts capitalized and ends with
     * terminal punctuation.
     */
    private static boolean isWellFormatted(String text) {
        if (text == null || text.trim().isEmpty()) return false;
        String[] sentences = text.split("(?<=[.!?])\\s+");
        for (int i = 0; i < sentences.length; i++) {
            String s = sentences[i].trim();
            if (s.isEmpty()) continue;
            char first = s.charAt(0);
            if (!Character.isUpperCase(first)) return false;
            char last = s.charAt(s.length() - 1);
            if (last != '.' && last != '!' && last != '?') return false;
        }
        return true;
    }

    public static void main(String[] args) {
        AsrAccuracyBenchmark benchmark = new AsrAccuracyBenchmark();
        String log = args.length > 0 ? args[0] : null;
        Result result = benchmark.run(log);
        if (!result.improved()) {
            System.out.println("FAILED: improved pipeline did not beat baseline for every language");
            System.exit(1);
        }
        System.out.println("PASS: accuracy improved over baseline in all four languages");
    }
}
