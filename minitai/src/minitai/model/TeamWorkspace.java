package minitai.model;

import minitai.storage.FileManager;

/**
 * A company's shared workspace. Everyone sees the same meetings and channel;
 * what each person may do with the tasks comes from their CompanyRole and
 * department: management sees and runs everything, a department supervisor
 * leads one department, an employee works in one department.
 */
public class TeamWorkspace extends Workspace {

    private final Team team;

    public TeamWorkspace(Team team, FileManager data) {
        super(team.getTeamId(), data);
        this.team = team;
    }

    public Team getTeam() { return team; }

    private TeamMember memberOf(User user) {
        return user == null || user.isGuest() ? null : team.findMember(user.getUsername());
    }

    @Override
    public String getKind() { return "TEAM"; }

    @Override
    public String getName() { return team.getName(); }

    @Override
    public boolean canView(User user) { return memberOf(user) != null; }

    @Override
    public boolean canEdit(User user) { return memberOf(user) != null; }

    @Override
    public boolean canManage(User user) {
        TeamMember m = memberOf(user);
        return m != null && m.getCompanyRole().canLead()
                && (m.getCompanyRole().seesAllDepartments() || !m.getDepartment().isEmpty());
    }

    @Override
    public boolean canAdminister(User user) {
        TeamMember m = memberOf(user);
        return m != null && m.getCompanyRole().canAdminister();
    }

    @Override
    public boolean canSeeDepartment(User user, String routingKey) {
        TeamMember m = memberOf(user);
        return m != null && m.coversDepartment(routingKey);
    }

    @Override
    public boolean canLeadDepartment(User user, String routingKey) {
        TeamMember m = memberOf(user);
        return m != null && m.getCompanyRole().canLead() && m.coversDepartment(routingKey);
    }

    @Override
    public String departmentOf(User user) {
        TeamMember m = memberOf(user);
        return m == null || m.getCompanyRole().seesAllDepartments() ? "" : m.getDepartment();
    }

    /** ADMIN, SUPERVISOR or EMPLOYEE. */
    @Override
    public String roleOf(User user) {
        TeamMember m = memberOf(user);
        return m == null ? "" : m.getRole();
    }

    @Override
    public boolean hasChannel() { return true; }

    @Override
    public String getReportPrefix() {
        // the original team keeps the original report names
        return team.getDataDir().isEmpty() ? "" : "team_" + team.getTeamId() + "_";
    }

    @Override
    public String manageRefusal(User user, String action) {
        return "Only management or a department supervisor can " + action + " in " + team.getName() + ".";
    }
}
