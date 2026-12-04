package minitai.model;

/**
 * Meeting Host / Manager: runs meetings, uses the AI analysis, commits
 * reviewed tasks, deletes tasks, and exports reports.
 */
public class MeetingHost extends User {

    public static final String ROLE = "Meeting Host / Manager";

    public MeetingHost(String username, String password, String fullName) {
        super(username, password, fullName);
    }

    @Override
    public String getRole() {
        return ROLE;
    }

    @Override
    public boolean canManageMeetings() {
        return true;
    }

    @Override
    public boolean canEditTasks() {
        return true;
    }

    @Override
    public boolean canCreateTeams() {
        return true;
    }

    @Override
    public String getWelcomeMessage() {
        return "Welcome, " + fullName + ". As Meeting Host you can create meetings with ILMU AI, "
                + "commit tasks, delete tasks and export reports.";
    }
}
