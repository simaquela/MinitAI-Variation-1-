package minitai.model;

/**
 * Abstract parent of the two review stages a submission goes through
 * (one line of reviews.txt). AIReview is the automatic first check by ILMU AI
 * (or by Java when the AI is offline); HumanReview is the decision of a
 * workspace manager. Both give a verdict, feedback and suggestions, but each
 * subclass words its own headline and decides what its verdict does to the
 * submission (polymorphism, see nextStatus()).
 */
public abstract class Review {

    public static final int MAX_TEXT = 3000;

    protected final String submissionId;
    protected final String reviewer;      // username, or "ILMU AI" / "MinitAI" for the AI stage
    protected final String timestamp;     // yyyy-MM-dd HH:mm
    protected final boolean passed;
    protected final String feedback;      // what is good / what is wrong
    protected final String suggestions;   // concrete changes, one per line

    protected Review(String submissionId, String reviewer, String timestamp, boolean passed,
                     String feedback, String suggestions) {
        this.submissionId = submissionId;
        this.reviewer = reviewer == null ? "" : reviewer;
        this.timestamp = timestamp == null ? "" : timestamp;
        this.passed = passed;
        this.feedback = feedback == null ? "" : feedback.trim();
        this.suggestions = suggestions == null ? "" : suggestions.trim();
    }

    /** AI or HUMAN: the first column of reviews.txt. */
    public abstract String getKind();

    /** Short headline such as "AI check: 82/100, ready for a reviewer". */
    public abstract String getHeadline();

    /** The submission status this verdict leads to. */
    public abstract String nextStatus();

    public String getSubmissionId() { return submissionId; }
    public String getReviewer() { return reviewer; }
    public String getTimestamp() { return timestamp; }
    public boolean isPassed() { return passed; }
    public String getFeedback() { return feedback; }
    public String getSuggestions() { return suggestions; }

    /** The suggestions as separate lines (blank lines and bullet marks removed). */
    public String[] getSuggestionList() {
        return splitLines(suggestions);
    }

    /** Splits text into trimmed, non-empty lines without "-", "*" or "1." in front. */
    public static String[] splitLines(String text) {
        if (text == null || text.trim().isEmpty()) return new String[0];
        String[] raw = text.split("\n");
        String[] tmp = new String[raw.length];
        int n = 0;
        for (int i = 0; i < raw.length; i++) {
            String s = stripBullet(raw[i]);
            if (!s.isEmpty()) tmp[n++] = s;
        }
        String[] out = new String[n];
        for (int i = 0; i < n; i++) out[i] = tmp[i];
        return out;
    }

    /** "- text", "* text", "1. text", "1) text" -> "text". */
    public static String stripBullet(String line) {
        String s = line == null ? "" : line.trim();
        while (s.startsWith("-") || s.startsWith("*") || s.startsWith("•")) s = s.substring(1).trim();
        int i = 0;
        while (i < s.length() && Character.isDigit(s.charAt(i))) i++;
        if (i > 0 && i < s.length() && (s.charAt(i) == '.' || s.charAt(i) == ')')) s = s.substring(i + 1).trim();
        return s;
    }
}
