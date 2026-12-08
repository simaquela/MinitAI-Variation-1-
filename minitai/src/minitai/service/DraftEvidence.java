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

    /** Words with which a speaker takes a task on: "Amir: Saya boleh buat poster". */
    private static final String[] COMMIT_WORDS = {
        "i will ", "i'll ", "i can ", "i'll take", "let me ", "leave it to me",
        "saya akan ", "saya boleh ", "saya buat ", "saya handle", "saya uruskan", "biar saya ",
        "我会", "我来", "我负责", "我可以"
    };

    /** Words with which someone hands a task to a person: "Amir, tolong prepare ...". */
    private static final String[] REQUEST_WORDS = {
        ", please ", " please ", ", can you ", " can you ", ", could you ", ", tolong ", " tolong ",
        ", boleh tak ", ", boleh ", " boleh tolong ", ", you handle", ", kamu ", ", awak ", "，请", ",请", " 请"
    };

    /**
     * True when the source line names this person as the owner. A speaker
     * label alone does not establish ownership: the person must take the task
     * on themselves ("Amir: I can do the poster") or be asked by name
     * ("Amir, tolong prepare the summary"), or the line says it plainly
     * ("Amir will ...", "assigned to Amir", "由Amir负责").
     */
    static boolean supportsOwner(TranscriptQuote source, String name) {
        if (source == null || name == null || name.isBlank()) return false;
        String text = source.getText().toLowerCase(Locale.ROOT).replace('：', ':');
        String person = name.trim().toLowerCase(Locale.ROOT);
        if (text.contains(person + " will ") || text.contains(person + " akan ")
                || text.contains("assigned to " + person) || text.contains("ditugaskan kepada " + person)
                || text.contains(person + "负责") || text.contains("由" + person + "负责")) {
            return true;
        }
        if (text.startsWith(person + ":")) {                       // the person speaks
            String said = " " + text.substring(person.length() + 1).trim() + " ";
            for (int i = 0; i < COMMIT_WORDS.length; i++) {
                boolean chinese = COMMIT_WORDS[i].charAt(0) > 127;      // no spaces between Chinese words
                if (said.contains(chinese ? COMMIT_WORDS[i] : " " + COMMIT_WORDS[i])) return true;
            }
        }
        for (int i = 0; i < REQUEST_WORDS.length; i++) {          // someone asks the person by name
            if (text.contains(person + REQUEST_WORDS[i])) return true;
        }
        return false;
    }
}
