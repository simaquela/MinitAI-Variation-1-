package minitai.model;

/**
 * Department Lead: views the task board and meeting history, marks tasks
 * as completed / pending, and exports reports. Cannot create meetings or
 * delete tasks.
 */
public class DepartmentLead extends User {

    public static final String ROLE = "Department Lead";

    public DepartmentLead(String username, String password, String fullName) {
        super(username, password, fullName);
    }

    @Override
    public String getRole() {
        return ROLE;
    }

    @Override
    public boolean canManageMeetings() {
        return false;
    }

    @Override
    public boolean canEditTasks() {
        return true;
    }

    @Override
    public String getWelcomeMessage() {
        return "Welcome, " + fullName + ". As Department Lead you can track tasks, "
                + "update their status and export reports.";
    }
}
