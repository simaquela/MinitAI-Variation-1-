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

    protected Task(String taskId, String title, String description, String departmentName,
                   String meetingId, int deadlineDays, String status) {
        this.taskId = taskId;
        this.title = title;
        this.description = description;
        this.departmentName = departmentName;
        this.meetingId = meetingId;
        this.deadlineDays = deadlineDays;
        this.status = status;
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

    /** Factory used when reconstructing tasks from tasks.txt. */
    public static Task fromType(String taskType, String taskId, String title, String description,
                                String departmentName, String meetingId, int deadlineDays, String status) {
        if ("URGENT".equals(taskType)) {
            return new UrgentTask(taskId, title, description, departmentName, meetingId, deadlineDays, status);
        } else if ("CLIENT".equals(taskType)) {
            return new ClientDeliverable(taskId, title, description, departmentName, meetingId, deadlineDays, status);
        }
        return new RoutineTask(taskId, title, description, departmentName, meetingId, deadlineDays, status);
    }
}
