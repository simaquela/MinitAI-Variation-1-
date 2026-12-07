package minitai.model;

/**
 * The second, final review stage: a workspace manager approves the work
 * (the task becomes COMPLETED) or returns it with feedback and suggestions.
 */
public class HumanReview extends Review {

    public HumanReview(String submissionId, String reviewer, String timestamp, boolean passed,
                       String feedback, String suggestions) {
        super(submissionId, reviewer, timestamp, passed, feedback, suggestions);
    }

    @Override
    public String getKind() { return "HUMAN"; }

    @Override
    public String getHeadline() {
        return passed ? "Approved by " + reviewer : "Returned by " + reviewer + " for changes";
    }

    @Override
    public String nextStatus() {
        return passed ? Submission.APPROVED : Submission.RETURNED;
    }
}
