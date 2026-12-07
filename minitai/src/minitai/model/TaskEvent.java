package minitai.model;

/**
 * One line of task_history.txt: who changed which task, when, and how.
 * Gives managers an audit trail (accountability) of every task change:
 * CREATED, ASSIGNED, COMPLETED, REOPENED, CLOSED (by a follow-up),
 * MOVED (to another department), EDITED (title / due date / notes) and DELETED.
 */
public class TaskEvent {

    public static final String CREATED = "CREATED";
    public static final String ASSIGNED = "ASSIGNED";
    public static final String COMPLETED = "COMPLETED";
    public static final String REOPENED = "REOPENED";
    public static final String CLOSED = "CLOSED";
    public static final String MOVED = "MOVED";
    public static final String DELETED = "DELETED";
    public static final String EDITED = "EDITED";
    public static final String SUBMITTED = "SUBMITTED";   // work handed in for review
    public static final String AI_REVIEWED = "AI_REVIEWED";
    public static final String REVIEWED = "REVIEWED";     // a manager approved or returned the work

    private String timestamp;         // yyyy-MM-dd HH:mm
    private final String taskId;
    private final String username;    // who did it
    private final String action;
    private final String detail;      // e.g. "to Engineering", "to lead"

    public TaskEvent(String timestamp, String taskId, String username, String action, String detail) {
        this.timestamp = timestamp == null ? "" : timestamp;
        this.taskId = taskId == null ? "" : taskId;
        this.username = username == null ? "" : username;
        this.action = action == null ? "" : action;
        this.detail = detail == null ? "" : detail;
    }

    public String getTimestamp() { return timestamp; }
    public String getTaskId() { return taskId; }
    public String getUsername() { return username; }
    public String getAction() { return action; }
    public String getDetail() { return detail; }

    /** Moves the date part by some days (only used to keep the guest sample data current). */
    public void shiftDays(int days) {
        if (timestamp.length() < 10) return;
        timestamp = Task.addDays(timestamp.substring(0, 10), days) + timestamp.substring(10);
    }

    /** One readable line, e.g. "2026-12-04 10:15  lead  COMPLETED". */
    public String describe() {
        return timestamp + "  " + username + "  " + action + (detail.isEmpty() ? "" : " " + detail);
    }
}
