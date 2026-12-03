package minitai.model;

/**
 * One person's membership of a team (a line of team_members.txt).
 * A MANAGER runs meetings, deletes tasks and manages members in that
 * team; a MEMBER updates tasks, comments and chats in the channel.
 * lastReadSeq remembers the newest channel message this member has seen,
 * so Java can count unread messages and @mentions.
 */
public class TeamMember {

    public static final String MANAGER = "MANAGER";
    public static final String MEMBER = "MEMBER";

    private final String username;
    private String role;
    private final String joinedDate;
    private int lastReadSeq;

    public TeamMember(String username, String role, String joinedDate, int lastReadSeq) {
        this.username = username;
        this.role = MANAGER.equals(role) ? MANAGER : MEMBER;
        this.joinedDate = joinedDate == null ? "" : joinedDate;
        this.lastReadSeq = lastReadSeq;
    }

    public String getUsername() { return username; }
    public String getRole() { return role; }
    public String getJoinedDate() { return joinedDate; }
    public int getLastReadSeq() { return lastReadSeq; }

    public boolean isManager() { return MANAGER.equals(role); }

    public void setRole(String role) { this.role = MANAGER.equals(role) ? MANAGER : MEMBER; }

    /** Only moves forward: reading an old page never marks newer messages unread again. */
    public void markRead(int seq) {
        if (seq > lastReadSeq) lastReadSeq = seq;
    }
}
