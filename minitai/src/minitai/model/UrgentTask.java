package minitai.model;

/**
 * High-urgency internal task detected in meeting speech
 * (e.g. "asap", "urgent", "sekarang").
 */
public class UrgentTask extends Task {

    public UrgentTask(String taskId, String title, String description, String departmentName,
                      String meetingId, int deadlineDays, String status) {
        super(taskId, title, description, departmentName, meetingId, deadlineDays, status);
    }

    public UrgentTask(String taskId, String title, String description, String departmentName,
                      String meetingId, int deadlineDays, String status, String notes) {
        super(taskId, title, description, departmentName, meetingId, deadlineDays, status, notes);
    }

    @Override
    public int calculatePriorityScore() {
        return 90 + urgencyBonus();
    }

    @Override
    public String getDeadlineWarning() {
        String common = commonDeadlineWarning();
        if (common != null) return common;
        return "CRITICAL ESCALATION: Action required " + dueText();
    }

    @Override
    public String getTaskType() {
        return "URGENT";
    }
}
