package minitai.model;

/**
 * A team (a line of teams.txt): a shared workspace with its own meetings,
 * tasks, departments and channel, stored in its own data folder.
 * Members are kept in a plain array with a counter.
 */
public class Team {

    public static final int MAX_MEMBERS = 50;

    private final String teamId;
    private String name;
    private String inviteCode;
    private final String ownerUsername;
    private final String createdDate;
    private final String dataDir;     // "" = the original files in the working directory

    private final TeamMember[] members = new TeamMember[MAX_MEMBERS];
    private int memberCount = 0;

    public Team(String teamId, String name, String inviteCode, String ownerUsername,
                String createdDate, String dataDir) {
        this.teamId = teamId;
        this.name = name;
        this.inviteCode = inviteCode;
        this.ownerUsername = ownerUsername;
        this.createdDate = createdDate == null ? "" : createdDate;
        this.dataDir = dataDir == null ? "" : dataDir;
    }

    public String getTeamId() { return teamId; }
    public String getName() { return name; }
    public String getInviteCode() { return inviteCode; }
    public String getOwnerUsername() { return ownerUsername; }
    public String getCreatedDate() { return createdDate; }
    public String getDataDir() { return dataDir; }
    public TeamMember[] getMembers() { return members; }
    public int getMemberCount() { return memberCount; }

    public void setInviteCode(String inviteCode) { this.inviteCode = inviteCode; }

    public boolean isOwner(String username) {
        return username != null && ownerUsername.equalsIgnoreCase(username);
    }

    /** Linear search for a member; null when the user is not in this team. */
    public TeamMember findMember(String username) {
        if (username == null) return null;
        for (int i = 0; i < memberCount; i++) {
            if (members[i].getUsername().equalsIgnoreCase(username.trim())) return members[i];
        }
        return null;
    }

    /** Adds a member; false when the team is full or the user is already in it. */
    public boolean addMember(TeamMember member) {
        if (memberCount >= MAX_MEMBERS || findMember(member.getUsername()) != null) return false;
        members[memberCount++] = member;
        return true;
    }

    /** Removes a member by left-shifting the array; false when not found. */
    public boolean removeMember(String username) {
        int found = -1;
        for (int i = 0; i < memberCount; i++) {
            if (members[i].getUsername().equalsIgnoreCase(username)) { found = i; break; }
        }
        if (found == -1) return false;
        for (int i = found; i < memberCount - 1; i++) members[i] = members[i + 1];
        members[--memberCount] = null;
        return true;
    }

    /** Number of members with the MANAGER role. */
    public int getManagerCount() {
        int n = 0;
        for (int i = 0; i < memberCount; i++) {
            if (members[i].isManager()) n++;
        }
        return n;
    }
}
