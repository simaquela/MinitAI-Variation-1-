package minitai.model;

/**
 * Abstract parent class for all MinitAI tasks.
 * Concrete subclasses (UrgentTask, ClientDeliverable, RoutineTask)
 * override the abstract methods with distinct business logic.
 */
public abstract class Task {

    protected String taskId;
    protected String title;
    protected String description;
    protected String departmentName;
    protected String meetingId;
    protected int deadlineDays;
    protected String status; // "PENDING" or "COMPLETED"
    // Human-editable working notes ("how the task should be done"). Separate
    // from description: the description says WHAT the task is, the notes say
    // HOW to execute it. Stored as the final tasks.txt column.
    protected String notes;

    protected Task(String taskId, String title, String description, String departmentName,
                   String meetingId, int deadlineDays, String status) {
        this(taskId, title, description, departmentName, meetingId, deadlineDays, status, "");
    }

    protected Task(String taskId, String title, String description, String departmentName,
                   String meetingId, int deadlineDays, String status, String notes) {
        this.taskId = taskId;
        this.title = title;
        this.description = description;
        this.departmentName = departmentName;
        this.meetingId = meetingId;
        this.deadlineDays = deadlineDays;
        this.status = status;
        this.notes = notes == null ? "" : notes;
    }

    public abstract int calculatePriorityScore();

    public abstract String getDeadlineWarning();

    public abstract String getTaskType();

    public String getTaskId() { return taskId; }
    public String getTitle() { return title; }
    public void setTitle(String title) { this.title = title; }
    public String getDescription() { return description; }
    public void setDescription(String description) { this.description = description; }
    public String getDepartmentName() { return departmentName; }
    public void setDepartmentName(String departmentName) { this.departmentName = departmentName; }
    public String getMeetingId() { return meetingId; }
    public void setMeetingId(String meetingId) { this.meetingId = meetingId; }
    public int getDeadlineDays() { return deadlineDays; }
    public void setDeadlineDays(int deadlineDays) { this.deadlineDays = deadlineDays; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
    public String getNotes() { return notes; }
    public void setNotes(String notes) { this.notes = notes == null ? "" : notes; }

    /** Factory used when reconstructing tasks from tasks.txt. */
    public static Task fromType(String taskType, String taskId, String title, String description,
                                String departmentName, String meetingId, int deadlineDays, String status) {
        return fromType(taskType, taskId, title, description, departmentName, meetingId,
                deadlineDays, status, "");
    }

    /** Factory with the optional working-notes column (9-field tasks.txt rows). */
    public static Task fromType(String taskType, String taskId, String title, String description,
                                String departmentName, String meetingId, int deadlineDays,
                                String status, String notes) {
        if ("URGENT".equals(taskType)) {
            return new UrgentTask(taskId, title, description, departmentName, meetingId, deadlineDays, status, notes);
        } else if ("CLIENT".equals(taskType)) {
            return new ClientDeliverable(taskId, title, description, departmentName, meetingId, deadlineDays, status, notes);
        }
        return new RoutineTask(taskId, title, description, departmentName, meetingId, deadlineDays, status, notes);
    }
}
