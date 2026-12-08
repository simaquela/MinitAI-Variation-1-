package minitai.model;

/**
 * One person's membership of a company (a line of team_members.txt):
 * their position (CompanyRole: management, department supervisor or
 * employee) and the department they work in (its routing key, e.g.
 * "Marketing"; empty for management or while nobody has placed them yet).
 * lastReadSeq remembers the newest channel message this member has seen,
 * so Java can count unread messages and @mentions.
 */
public class TeamMember {

    /** Older names of the roles, still accepted when reading the file. */
    public static final String MANAGER = CompanyRole.ADMIN;
    public static final String MEMBER = CompanyRole.EMPLOYEE;

    private final String username;
    private CompanyRole role;
    private String department;          // routing key of the department, "" = none
    private String jobTitle = "";       // free text shown next to the name ("Designer"); not a permission
    private final String joinedDate;
    private int lastReadSeq;

    public TeamMember(String username, String role, String joinedDate, int lastReadSeq) {
        this(username, role, "", joinedDate, lastReadSeq);
    }

    public TeamMember(String username, String role, String department, String joinedDate, int lastReadSeq) {
        this.username = username;
        this.role = CompanyRole.of(role);
        this.department = department == null ? "" : department.trim();
        this.joinedDate = joinedDate == null ? "" : joinedDate;
        this.lastReadSeq = lastReadSeq;
    }

    public String getUsername() { return username; }
    /** ADMIN, SUPERVISOR or EMPLOYEE. */
    public String getRole() { return role.getKey(); }
    public CompanyRole getCompanyRole() { return role; }
    public String getDepartment() { return department; }
    /** What the person does ("Accountant"), "" when not set. Positions (permissions) stay ADMIN/SUPERVISOR/EMPLOYEE. */
    public String getJobTitle() { return jobTitle; }
    public void setJobTitle(String title) { this.jobTitle = title == null ? "" : title.trim(); }
    public String getJoinedDate() { return joinedDate; }
    public int getLastReadSeq() { return lastReadSeq; }

    /** Company management (the only role that manages members and departments). */
    public boolean isManager() { return role.canAdminister(); }

    public void setRole(String role) { this.role = CompanyRole.of(role); }
    public void setDepartment(String department) { this.department = department == null ? "" : department.trim(); }

    /** True when this member works in (or, as management, oversees) the department. */
    public boolean coversDepartment(String routingKey) {
        if (role.seesAllDepartments()) return true;
        return !department.isEmpty() && department.equalsIgnoreCase(routingKey == null ? "" : routingKey.trim());
    }

    /** Only moves forward: reading an old page never marks newer messages unread again. */
    public void markRead(int seq) {
        if (seq > lastReadSeq) lastReadSeq = seq;
    }
}
