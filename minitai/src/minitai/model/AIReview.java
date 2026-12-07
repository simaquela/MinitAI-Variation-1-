package minitai.model;

/**
 * The first, automatic review stage. ILMU AI (through AIHelper.ask) compares
 * the submission with the review criteria of the task's department, the task
 * itself and the meeting it came from, and gives a score from 0 to 100.
 * When the AI is offline, Java runs a simpler keyword check (source
 * OFFLINE_FALLBACK). Passing sends the work on to a human reviewer.
 */
public class AIReview extends Review {

    /** A submission needs at least this score to go on to a human reviewer. */
    public static final int PASS_SCORE = 70;

    private final int score;          // 0-100
    private final String source;      // ILMU_LIVE or OFFLINE_FALLBACK
    private final String checks;      // one line per criterion: "OK ..." or "MISSING ..."

    public AIReview(String submissionId, String reviewer, String timestamp, boolean passed, int score,
                    String source, String feedback, String suggestions, String checks) {
        super(submissionId, reviewer, timestamp, passed, feedback, suggestions);
        this.score = Math.max(0, Math.min(100, score));
        this.source = source == null ? "" : source;
        this.checks = checks == null ? "" : checks.trim();
    }

    @Override
    public String getKind() { return "AI"; }

    @Override
    public String getHeadline() {
        return "AI check: " + score + "/100, " + (passed ? "ready for a human reviewer" : "changes needed first");
    }

    @Override
    public String nextStatus() {
        return passed ? Submission.WAITING_REVIEW : Submission.AI_RETURNED;
    }

    public int getScore() { return score; }
    public String getSource() { return source; }
    public String getChecks() { return checks; }

    /** The criteria checks, one per line. */
    public String[] getCheckList() { return splitLines(checks); }
}
