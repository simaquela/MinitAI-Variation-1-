package minitai.model;

/**
 * Standard internal routine task with no urgency or client impact.
 */
public class RoutineTask extends Task {

    public RoutineTask(String taskId, String title, String description, String departmentName,
                       String meetingId, int deadlineDays, String status) {
        super(taskId, title, description, departmentName, meetingId, deadlineDays, status);
    }

    public RoutineTask(String taskId, String title, String description, String departmentName,
                       String meetingId, int deadlineDays, String status, String notes) {
        super(taskId, title, description, departmentName, meetingId, deadlineDays, status, notes);
    }

    @Override
    public int calculatePriorityScore() {
        return 40 + Math.max(0, 10 - deadlineDays);
    }

    @Override
    public String getDeadlineWarning() {
        return "STANDARD SCHEDULE: Complete within " + deadlineDays + " day(s)";
    }

    @Override
    public String getTaskType() {
        return "ROUTINE";
    }
}
