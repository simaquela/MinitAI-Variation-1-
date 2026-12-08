package minitai.service;

import java.text.Normalizer;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Identifies explicit introductions in transcribed speech. */
public final class SpeakerNameDetector {
    private static final String GREETING = "(?:(?:hi|hello|hey|hai|helo|salam|assalamualaikum)"
            + "(?:\\s+everyone)?[\\s,，.!！]+|(?:你好|大家好)[\\s,，.!！]*)?";
    private static final String EXPLICIT = "my\\s+name\\s+is\\s+|nama\\s+saya\\s+|(?:我叫|我的名字是)\\s*";
    private static final String PRONOUN = "i(?:['’]m|m|\\s+am)\\s+|(?:saya|ini)\\s+|我是\\s*";
    private static final int CASE = Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE;
    private static final Pattern INTRO = Pattern.compile(
            "^" + GREETING + "(?:(" + EXPLICIT + ")|" + PRONOUN + ")", CASE);
    private static final Pattern END_OF_NAME = Pattern.compile(
            "[,，。！!？?;；:：.]|\\s+(?:and|dan|from|dari|here|speaking|"
            + "i|we|today|pleased|nice|hari\\s+ini|kami|kita|saya)\\b|(?:来自|今天|很高兴)", CASE);
    private static final Pattern NAME = Pattern.compile(
            "[\\p{L}\\p{M}]+(?:[’'-][\\p{L}\\p{M}]+)*(?: "
            + "[\\p{L}\\p{M}]+(?:[’'-][\\p{L}\\p{M}]+)*){0,4}");
    private static final Pattern HAN_NAME = Pattern.compile("\\p{IsHan}{2,6}");
    private static final Pattern NOT_NAME = Pattern.compile(
            "^(?:not|actually|probably|the|a|an|bukan|ialah|adalah)\\b|^(?:不是|什么|什麼)", CASE);

    /** "Amir: ..." or "Nurul Aina: ..." at the start of a transcript line (1 to 4 words, no digits). */
    private static final Pattern LABEL = Pattern.compile(
            "^\\s*\\[?((?:[\\p{L}\\p{M}][\\p{L}\\p{M}.'’-]*)(?: [\\p{L}\\p{M}][\\p{L}\\p{M}.'’-]*){0,3})\\]?\\s*[:：]");
    /** Section words that end in ':' but are not people. */
    private static final String[] NOT_SPEAKERS = {
        "agenda", "discussion", "action items", "actions", "minutes", "notes", "date", "time", "venue",
        "attendees", "participants", "summary", "decision", "decisions", "perbincangan", "tindakan",
        "tarikh", "masa", "nota", "议程", "讨论", "决定", "日期"
    };

    /**
     * The people who speak in a labelled transcript ("Amir: Saya boleh ..."),
     * in order of first appearance, at most max names. Used when nobody typed
     * the participant list, so the minutes still record who attended.
     */
    public static String[] labelledSpeakers(String transcript, int max) {
        String[] found = new String[max];
        int count = 0;
        if (transcript == null) return new String[0];
        String[] lines = transcript.split("\\R");
        for (int i = 0; i < lines.length && count < max; i++) {
            Matcher m = LABEL.matcher(lines[i]);
            if (!m.find()) continue;
            String name = m.group(1).trim();
            boolean skip = name.length() < 2;
            for (int k = 0; k < NOT_SPEAKERS.length && !skip; k++) {
                if (NOT_SPEAKERS[k].equalsIgnoreCase(name)) skip = true;
            }
            for (int k = 0; k < count && !skip; k++) {
                if (found[k].equalsIgnoreCase(name)) skip = true;
            }
            if (!skip) found[count++] = name;
        }
        String[] out = new String[count];
        for (int i = 0; i < count; i++) out[i] = found[i];
        return out;
    }

    private SpeakerNameDetector() {}

    /**
     * Returns the longest complete roster name at the start of an introduction.
     * A stronger cue such as "my name is" can introduce someone off the roster.
     * Ordinary mentions and uncertain introductions yield an empty label.
     */
    public static String detect(String text, String[] participants) {
        if (text == null || text.isBlank()) return "";
        String clean = Normalizer.normalize(text, Normalizer.Form.NFC).strip()
                .replaceAll("[\\p{Z}\\s]+", " ");
        Matcher intro = INTRO.matcher(clean);
        if (!intro.find()) return "";
        String remainder = clean.substring(intro.end());
        Matcher end = END_OF_NAME.matcher(remainder);
        String candidate = (end.find() ? remainder.substring(0, end.start()) : remainder).strip();
        String best = "";
        int bestLength = 0;
        for (String participant : participants) {
            if (participant == null) continue;
            String name = Normalizer.normalize(participant, Normalizer.Form.NFC).strip()
                    .replaceAll("[\\p{Z}\\s]+", " ");
            if (name.isEmpty() || name.length() <= bestLength || !startsWithName(candidate, name)) continue;
            best = participant;
            bestLength = name.length();
        }
        if (intro.group(1) == null) return best;
        // Prefer a complete new name to a shorter roster match within that name.
        if (candidate.length() == bestLength) return best;
        if (candidate.length() < 2 || candidate.length() > 60 || NOT_NAME.matcher(candidate).find()
                || !NAME.matcher(candidate).matches()
                || (candidate.codePoints().anyMatch(c -> Character.UnicodeScript.of(c) == Character.UnicodeScript.HAN)
                    && !HAN_NAME.matcher(candidate).matches())) return "";
        return titleCase(candidate);
    }

    private static boolean startsWithName(String text, String name) {
        if (!text.regionMatches(true, 0, name, 0, name.length())) return false;
        if (text.length() == name.length()) return true;
        int next = text.codePointAt(name.length());
        return !(Character.isLetterOrDigit(next) || Character.getType(next) == Character.NON_SPACING_MARK
                || next == '\'' || next == '’' || next == '-');
    }

    private static String titleCase(String name) {
        // Preserve existing spelling (e.g. McKay); ASR often returns all lowercase.
        if (!name.equals(name.toLowerCase(Locale.ROOT))) return name;
        StringBuilder result = new StringBuilder();
        boolean start = true;
        for (int i = 0; i < name.length();) {
            int c = name.codePointAt(i);
            result.appendCodePoint(start ? Character.toTitleCase(c) : c);
            start = c == ' ' || c == '-' || c == '\'' || c == '’';
            i += Character.charCount(c);
        }
        return result.toString();
    }
}
