package minitai.service;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import minitai.model.Task;
import minitai.model.TranscriptQuote;

/** Validates draft citations against the supplied transcript before showing them. */
final class DraftEvidence {
    private static final Pattern ISO_DATE = Pattern.compile("(?<![0-9])[0-9]{4}-[0-9]{2}-[0-9]{2}(?![0-9])");

    private DraftEvidence() { }

    /** Returns a verbatim excerpt only when it occurs on a single, unique source line. */
    static TranscriptQuote find(String[] lines, String candidate) {
        if (candidate == null || candidate.trim().isEmpty()) return null;
        String quote = candidate.trim();
        TranscriptQuote match = null;
        for (int i = 0; i < lines.length; i++) {
            int start = lines[i].indexOf(quote);
            if (start < 0) continue;
            if (match != null) return null;
            // Keep a useful excerpt from long paragraphs without claiming words were added.
            String line = lines[i].trim();
            if (line.length() > 420) {
                int limit = Math.min(quote.length(), 400);
                line = quote.substring(0, quote.offsetByCodePoints(0,
                        Math.min(limit, quote.codePointCount(0, quote.length()))));
            }
            match = new TranscriptQuote("", "", i + 1, "", line);
        }
        return match;
    }

    /** Accepts a literal calendar date when the excerpt has only one date. */
    static String explicitDate(TranscriptQuote source, String suggested) {
        if (source == null) return "";
        Matcher dates = ISO_DATE.matcher(source.getText());
        if (!dates.find()) return "";
        String date = dates.group();
        String lead = source.getText().substring(0, dates.start()).toLowerCase(Locale.ROOT);
        if (!lead.matches(".*(?:\\bby|\\bdue|\\bbefore|before|deadline|sebelum|selewat-lewatnya|截止|最迟|之前|截至)[^.;。；]{0,30}$")) return "";
        if (dates.find() || Task.parseDate(date) == null) return "";
        return (suggested == null || suggested.isEmpty() || date.equals(suggested)) ? date : "";
    }

    /** A speaker label alone does not establish ownership. */
    static boolean supportsOwner(TranscriptQuote source, String name) {
        if (source == null || name == null || name.isBlank()) return false;
        String text = source.getText().toLowerCase(Locale.ROOT).replace('：', ':');
        String person = name.trim().toLowerCase(Locale.ROOT);
        return text.contains(person + " will ") || text.contains(person + " akan ")
                || text.contains("assigned to " + person) || text.contains("ditugaskan kepada " + person)
                || text.contains(person + "负责") || text.contains("由" + person + "负责")
                || text.startsWith(person + ": i will ") || text.startsWith(person + ": saya akan ")
                || text.startsWith(person + ": 我会") || text.startsWith(person + ":我会");
    }
}
