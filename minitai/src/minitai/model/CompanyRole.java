package minitai.model;

/**
 * A person's position inside a company (team), stored as the role column of
 * team_members.txt. The three subclasses decide, by overriding these methods,
 * what that person may see and do (polymorphism instead of string checks):
 *
 *   ManagementRole  (ADMIN)      - runs the whole company: every department,
 *                                  members, departments, meetings and reviews.
 *   SupervisorRole  (SUPERVISOR) - leads ONE department: records meetings and
 *                                  assigns, reviews and follows its tasks.
 *   EmployeeRole    (EMPLOYEE)   - works in ONE department: sees its tasks and
 *                                  hands in the work for their own tasks.
 */
public abstract class CompanyRole {

    public static final String ADMIN = "ADMIN";
    public static final String SUPERVISOR = "SUPERVISOR";
    public static final String EMPLOYEE = "EMPLOYEE";

    /** The value written to team_members.txt. */
    public abstract String getKey();

    /** Plain English name, used by the console menu. */
    public abstract String getTitle();

    /** May record meetings, assign and review work (in the departments it sees). */
    public abstract boolean canLead();

    /** May manage members, departments and the invite code of the company. */
    public abstract boolean canAdminister();

    /** Sees every department; false = only the member's own department. */
    public abstract boolean seesAllDepartments();

    /** Has to belong to a department to do anything. */
    public boolean needsDepartment() {
        return !seesAllDepartments();
    }

    /**
     * The role for a stored value. Older files used MANAGER and MEMBER:
     * a MANAGER becomes management, a MEMBER an employee.
     */
    public static CompanyRole of(String key) {
        String k = key == null ? "" : key.trim().toUpperCase();
        if (ADMIN.equals(k) || "MANAGER".equals(k)) return new ManagementRole();
        if (SUPERVISOR.equals(k)) return new SupervisorRole();
        return new EmployeeRole();
    }

    /** True for one of the three stored values (used to validate input). */
    public static boolean isValidKey(String key) {
        return ADMIN.equals(key) || SUPERVISOR.equals(key) || EMPLOYEE.equals(key);
    }
}
