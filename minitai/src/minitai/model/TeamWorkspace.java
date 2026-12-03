package minitai.model;

import minitai.storage.FileManager;

/**
 * A team's shared workspace. Members see the same meetings, tasks and
 * channel; only members with the MANAGER role run meetings, delete tasks
 * and manage the member list.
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
        return m != null && m.isManager();
    }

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
        return "Only a team manager can " + action + " in " + team.getName()
                + ". Ask a manager of this team, or use your Personal workspace.";
    }
}
