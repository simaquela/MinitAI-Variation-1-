package minitai.model;

/**
 * External client-facing deliverable detected in meeting speech
 * (e.g. "client", "pitch", "customer", "deliverable").
 */
public class ClientDeliverable extends Task {

    public ClientDeliverable(String taskId, String title, String description, String departmentName,
                             String meetingId, int deadlineDays, String status) {
        super(taskId, title, description, departmentName, meetingId, deadlineDays, status);
    }

    public ClientDeliverable(String taskId, String title, String description, String departmentName,
                             String meetingId, int deadlineDays, String status, String notes) {
        super(taskId, title, description, departmentName, meetingId, deadlineDays, status, notes);
    }

    @Override
    public int calculatePriorityScore() {
        return 75 + Math.max(0, 10 - deadlineDays);
    }

    @Override
    public String getDeadlineWarning() {
        return "EXTERNAL DEADLINE: Client delivery due in " + deadlineDays + " day(s)";
    }

    @Override
    public String getTaskType() {
        return "CLIENT";
    }
}
