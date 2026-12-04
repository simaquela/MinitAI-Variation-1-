package minitai.model;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;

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
    // Real calendar dates (yyyy-MM-dd). dueDate = meeting date + deadlineDays,
    // fixed when the task is committed, so "due in 3 days" stays correct after
    // a restart. completedDate is "" while the task is pending.
    protected String dueDate = "";
    protected String completedDate = "";
    // Username of the person responsible ("" = unassigned). tasks.txt column 12.
    protected String assignee = "";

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

    // ---------------- real due dates ----------------

    public String getDueDate() { return dueDate; }
    public void setDueDate(String dueDate) { this.dueDate = dueDate == null ? "" : dueDate.trim(); }
    public String getCompletedDate() { return completedDate; }
    public void setCompletedDate(String completedDate) { this.completedDate = completedDate == null ? "" : completedDate.trim(); }

    public String getAssignee() { return assignee; }
    public void setAssignee(String assignee) { this.assignee = assignee == null ? "" : assignee.trim(); }
    public boolean isAssignedTo(String username) {
        return username != null && !assignee.isEmpty() && assignee.equalsIgnoreCase(username.trim());
    }

    public boolean isCompleted() { return "COMPLETED".equals(status); }

    /** Marks the task done today, or re-opens it (clears the completed date). */
    public void markCompleted(boolean done) {
        status = done ? "COMPLETED" : "PENDING";
        completedDate = done ? today().toString() : "";
    }

    /**
     * Days from today until the due date: 0 = due today, negative = overdue.
     * Tasks without a stored date fall back to the relative deadlineDays.
     */
    public int getDaysLeft() {
        LocalDate due = parseDate(dueDate);
        if (due == null) return deadlineDays;
        return (int) ChronoUnit.DAYS.between(today(), due);
    }

    public boolean isOverdue() { return !isCompleted() && getDaysLeft() < 0; }

    /** DONE, OVERDUE, TODAY, THIS_WEEK (1-7 days) or LATER — used by the board and "Today's focus". */
    public String getDueBucket() {
        if (isCompleted()) return "DONE";
        int d = getDaysLeft();
        if (d < 0) return "OVERDUE";
        if (d == 0) return "TODAY";
        if (d <= 7) return "THIS_WEEK";
        return "LATER";
    }

    /** Priority bonus 0-15: closer (or overdue) deadlines rank higher. Shared by every subclass. */
    protected int urgencyBonus() {
        int bonus = 10 - getDaysLeft();
        if (bonus < 0) bonus = 0;
        if (bonus > 15) bonus = 15;
        return bonus;
    }

    /** Common wording for completed / overdue tasks; null when the subclass should word it. */
    protected String commonDeadlineWarning() {
        if (isCompleted()) {
            return completedDate.isEmpty() ? "Completed" : "Completed on " + completedDate;
        }
        int d = getDaysLeft();
        if (d < 0) return "OVERDUE: was due " + dueDate + " (" + (-d) + " day(s) late)";
        if (d == 0) return "DUE TODAY" + (dueDate.isEmpty() ? "" : " (" + dueDate + ")");
        return null;
    }

    /** Text such as "in 3 day(s) (2026-12-06)". */
    protected String dueText() {
        int d = getDaysLeft();
        return "in " + d + " day(s)" + (dueDate.isEmpty() ? "" : " (" + dueDate + ")");
    }

    /** Today's date; one place so every class agrees on "now". */
    public static LocalDate today() { return LocalDate.now(); }

    /** Parses yyyy-MM-dd; null when blank or invalid (never throws). */
    public static LocalDate parseDate(String s) {
        if (s == null || s.trim().isEmpty()) return null;
        try {
            return LocalDate.parse(s.trim());
        } catch (Exception e) {
            return null;
        }
    }

    /** date + days as yyyy-MM-dd; falls back to today + days when date is invalid. */
    public static String addDays(String date, int days) {
        LocalDate base = parseDate(date);
        if (base == null) base = today();
        return base.plusDays(days).toString();
    }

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
