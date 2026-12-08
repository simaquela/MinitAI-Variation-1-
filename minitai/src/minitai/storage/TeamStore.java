package minitai.storage;

import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.io.BufferedReader;
import java.io.FileWriter;
import java.io.PrintWriter;
import java.security.SecureRandom;

import minitai.model.CompanyRole;
import minitai.model.Team;
import minitai.model.TeamMember;
import minitai.model.User;

/**
 * Text-file persistence for teams, kept in the main folder:
 *   teams.txt         teamId|name|inviteCode|ownerUsername|createdDate|dataDir
 *   team_members.txt  teamId|username|role|joinedDate|lastReadSeq|department|jobTitle
 *                     (role ADMIN, SUPERVISOR or EMPLOYEE; department = routing key or empty)
 * Teams live in a plain array with a counter; each Team keeps its members
 * in its own array. Each team's meetings, tasks and messages are stored in
 * its own folder (dataDir), handled by a separate FileManager.
 */
public class TeamStore {

    public static final String TEAMS_FILE = "teams.txt";
    public static final String MEMBERS_FILE = "team_members.txt";
    public static final String DEFAULT_TEAM_NAME = "Default team";

    private static final int MAX_TEAMS = 100;
    private static final String CODE_CHARS = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"; // no 0/O, 1/I
    private static final SecureRandom RANDOM = new SecureRandom();

    private final Team[] teams = new Team[MAX_TEAMS];
    private int teamCount = 0;
    private int teamSeq = 0;

    public TeamStore() {
        load();
    }

    // ---------------- loading / saving ----------------

    private void load() {
        String[] lines = readLines(TEAMS_FILE);
        for (int i = 0; i < lines.length && teamCount < MAX_TEAMS; i++) {
            String[] p = lines[i].split("\\|", -1);
            if (p.length < 6) continue;
            teams[teamCount++] = new Team(p[0].trim(), p[1], p[2].trim(), p[3].trim(), p[4].trim(), p[5].trim());
            int seq = parseSeq(p[0].trim());
            if (seq > teamSeq) teamSeq = seq;
        }
        String[] memberLines = readLines(MEMBERS_FILE);
        for (int i = 0; i < memberLines.length; i++) {
            String[] p = memberLines[i].split("\\|", -1);
            if (p.length < 4) continue;
            Team team = findTeam(p[0].trim());
            if (team == null) continue;
            int lastRead = 0;
            if (p.length >= 5) {
                try {
                    lastRead = Integer.parseInt(p[4].trim());
                } catch (NumberFormatException e) {
                    lastRead = 0;
                }
            }
            String dept = p.length >= 6 ? p[5].trim() : "";
            TeamMember member = new TeamMember(p[1].trim(), p[2].trim(), dept, p[3].trim(), lastRead);
            if (p.length >= 7) member.setJobTitle(p[6]); // optional 7th column: free-text job title
            team.addMember(member);
        }
    }

    /** Writes teams.txt and team_members.txt. */
    public void save() {
        String[] teamLines = new String[teamCount];
        int memberTotal = 0;
        for (int i = 0; i < teamCount; i++) {
            Team t = teams[i];
            teamLines[i] = t.getTeamId() + "|" + clean(t.getName()) + "|" + t.getInviteCode() + "|"
                    + t.getOwnerUsername() + "|" + t.getCreatedDate() + "|" + t.getDataDir();
            memberTotal += t.getMemberCount();
        }
        String[] memberLines = new String[memberTotal];
        int k = 0;
        for (int i = 0; i < teamCount; i++) {
            for (int j = 0; j < teams[i].getMemberCount(); j++) {
                TeamMember m = teams[i].getMembers()[j];
                memberLines[k++] = teams[i].getTeamId() + "|" + m.getUsername() + "|" + m.getRole() + "|"
                        + m.getJoinedDate() + "|" + m.getLastReadSeq() + "|" + m.getDepartment() + "|" + clean(m.getJobTitle());
            }
        }
        writeLines(TEAMS_FILE, teamLines, teamCount);
        writeLines(MEMBERS_FILE, memberLines, memberTotal);
    }

    /**
     * First start after the upgrade: the data that every account used to share
     * (the .txt files in the working directory) becomes "Default team".
     * Meeting Hosts become its management; the demo accounts get a place so
     * every role can be tried at once: "lead" supervises Marketing and
     * "staff" works in Marketing. Anyone else starts without a department.
     */
    public void ensureDefaultTeam(User[] users, int userCount) {
        if (teamCount > 0) return;
        String owner = "admin";
        for (int i = 0; i < userCount; i++) {
            if (users[i].canCreateTeams()) { owner = users[i].getUsername(); break; }
        }
        Team team = new Team("T-1", DEFAULT_TEAM_NAME, newInviteCode(), owner, today(), "");
        teamSeq = 1;
        for (int i = 0; i < userCount; i++) {
            String name = users[i].getUsername();
            String role = users[i].canCreateTeams() ? CompanyRole.ADMIN
                    : "lead".equalsIgnoreCase(name) ? CompanyRole.SUPERVISOR : CompanyRole.EMPLOYEE;
            String dept = "lead".equalsIgnoreCase(name) || "staff".equalsIgnoreCase(name) ? "Marketing" : "";
            team.addMember(new TeamMember(name, role, dept, today(), 0));
        }
        teams[teamCount++] = team;
        save();
    }

    // ---------------- queries ----------------

    public Team[] getTeams() { return teams; }
    public int getTeamCount() { return teamCount; }

    /** Linear search by team id; null when absent. */
    public Team findTeam(String teamId) {
        if (teamId == null) return null;
        for (int i = 0; i < teamCount; i++) {
            if (teams[i].getTeamId().equalsIgnoreCase(teamId.trim())) return teams[i];
        }
        return null;
    }

    /** Linear search by invite code (case-insensitive); null when no team uses it. */
    public Team findByInviteCode(String code) {
        if (code == null) return null;
        for (int i = 0; i < teamCount; i++) {
            if (teams[i].getInviteCode().equalsIgnoreCase(code.trim())) return teams[i];
        }
        return null;
    }

    /** The teams a user belongs to, in creation order (right-sized array). */
    public Team[] teamsOf(String username) {
        int count = 0;
        for (int i = 0; i < teamCount; i++) {
            if (teams[i].findMember(username) != null) count++;
        }
        Team[] result = new Team[count];
        int k = 0;
        for (int i = 0; i < teamCount; i++) {
            if (teams[i].findMember(username) != null) result[k++] = teams[i];
        }
        return result;
    }

    // ---------------- changes ----------------

    /** Creates a team with its own folder teams/T-n and the creator as manager; null when full. */
    public Team createTeam(String name, String ownerUsername) {
        if (teamCount >= MAX_TEAMS) return null;
        teamSeq++;
        String id = "T-" + teamSeq;
        Team team = new Team(id, name, newInviteCode(), ownerUsername, today(),
                "teams/" + id);
        team.addMember(new TeamMember(ownerUsername, TeamMember.MANAGER, today(), 0));
        teams[teamCount++] = team;
        save();
        return team;
    }

    /** A fresh 6-character invite code no other team uses. */
    public String newInviteCode() {
        while (true) {
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < 6; i++) sb.append(CODE_CHARS.charAt(RANDOM.nextInt(CODE_CHARS.length())));
            if (findByInviteCode(sb.toString()) == null) return sb.toString();
        }
    }

    // ---------------- helpers ----------------

    public static String today() {
        return java.time.LocalDate.now().toString();
    }

    private static String clean(String s) {
        return s == null ? "" : s.replace("|", "/").replace("\n", " ").replace("\r", " ");
    }

    private static int parseSeq(String id) {
        if (id != null && id.startsWith("T-")) {
            try {
                return Integer.parseInt(id.substring(2));
            } catch (NumberFormatException e) {
                return 0;
            }
        }
        return 0;
    }

    private static String[] readLines(String filename) {
        String[] temp = new String[5000];
        int count = 0;
        try (BufferedReader br = TextFiles.read(Path.of(filename))) {
            String line;
            while ((line = br.readLine()) != null && count < temp.length) {
                if (line.trim().length() > 0) temp[count++] = line;
            }
        } catch (Exception ignored) {
            // file missing on first start - ensureDefaultTeam() creates it
        }
        String[] result = new String[count];
        for (int i = 0; i < count; i++) result[i] = temp[i];
        return result;
    }

    private static void writeLines(String filename, String[] lines, int count) {
        try (PrintWriter pw = new PrintWriter(new FileWriter(filename, StandardCharsets.UTF_8))) {
            for (int i = 0; i < count; i++) pw.println(lines[i]);
        } catch (Exception e) {
            System.err.println("TeamStore: failed writing " + filename + ": " + e.getMessage());
        }
    }
}
