package minitai.model;

/** A comment under one task, e.g. a manager asking for progress or a member's update. */
public class TaskComment extends Message {

    public static final String KIND = "TASK";

    private final String taskId;

    public TaskComment(int seq, String taskId, String author, String authorName, String timestamp, String text) {
        super(seq, author, authorName, timestamp, text);
        this.taskId = taskId;
    }

    public String getTaskId() { return taskId; }

    @Override
    public String getKind() { return KIND; }

    @Override
    public String getThreadId() { return taskId; }

    @Override
    public String getThreadLabel() { return "[" + taskId + "]"; }
}
