package minitai.model;

/**
 * Work handed in for a task (one line of submissions.txt in a workspace
 * folder). A task only becomes COMPLETED through a submission that passed
 * both stages of the review:
 *
 *   submit -> AI review --pass--> WAITING_REVIEW -> human review --approve--> APPROVED (task done)
 *                       \--revise--> AI_RETURNED                \--return--> RETURNED
 *
 * After AI_RETURNED or RETURNED the submitter hands in a new attempt (a new
 * Submission with attempt + 1). After AI_RETURNED the submitter may also send
 * the same work to a human anyway ("forced"), which the reviewer can see.
 */
public class Submission {

    public static final String AI_CHECKING = "AI_CHECKING";   // the AI review is running
    public static final String AI_RETURNED = "AI_RETURNED";
    public static final String WAITING_REVIEW = "WAITING_REVIEW";
    public static final String RETURNED = "RETURNED";
    public static final String APPROVED = "APPROVED";
    public static final String SUPERSEDED = "SUPERSEDED";

    public static final int MAX_CONTENT = 8000;
    public static final int MAX_LINK = 500;

    private final String id;            // S-1, S-2 ...
    private final String taskId;
    private final String username;      // who handed it in
    private final int attempt;          // 1, 2, 3 ... per task
    private final String submittedAt;   // yyyy-MM-dd HH:mm
    private final String content;       // the work itself or a description of it
    private final String link;          // optional link to a file / document
    private String status;
    private boolean forced;             // sent to a human although the AI asked for changes

    public Submission(String id, String taskId, String username, int attempt, String submittedAt,
                      String content, String link, String status, boolean forced) {
        this.id = id;
        this.taskId = taskId;
        this.username = username;
        this.attempt = attempt;
        this.submittedAt = submittedAt;
        this.content = content == null ? "" : content;
        this.link = link == null ? "" : link.trim();
        this.status = status;
        this.forced = forced;
    }

    public String getId() { return id; }
    public String getTaskId() { return taskId; }
    public String getUsername() { return username; }
    public int getAttempt() { return attempt; }
    public String getSubmittedAt() { return submittedAt; }
    public String getContent() { return content; }
    public String getLink() { return link; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
    public boolean isForced() { return forced; }
    public void setForced(boolean forced) { this.forced = forced; }

    /** Still in the review pipeline (not approved, not replaced by a newer attempt). */
    public boolean isOpen() {
        return AI_CHECKING.equals(status) || AI_RETURNED.equals(status) || WAITING_REVIEW.equals(status)
                || RETURNED.equals(status);
    }

    /** The submitter has to act next (revise, or send to a human anyway). */
    public boolean needsRevision() {
        return AI_RETURNED.equals(status) || RETURNED.equals(status);
    }

    /** A human reviewer has to act next. */
    public boolean isWaitingForHuman() {
        return WAITING_REVIEW.equals(status);
    }

    public boolean isApproved() {
        return APPROVED.equals(status);
    }
}
