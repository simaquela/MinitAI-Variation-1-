package minitai.service;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.Base64;
import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.MemoryCacheImageInputStream;

import minitai.exception.DepartmentCapacityExceededException;
import minitai.exception.DuplicateMeetingException;
import minitai.exception.InvalidActionException;
import minitai.exception.InvalidCredentialsException;
import minitai.exception.InvalidMessageException;
import minitai.exception.InvalidQuestionException;
import minitai.exception.InvalidTeamException;
import minitai.exception.InvalidMeetingException;
import minitai.exception.InvalidRegistrationException;
import minitai.exception.InvalidSubmissionException;
import minitai.exception.SubmissionNotFoundException;
import minitai.exception.InvalidTranscriptException;
import minitai.exception.MeetingNotFoundException;
import minitai.exception.NoCompanyException;
import minitai.model.PersonalWorkspace;
import minitai.exception.TaskNotFoundException;
import minitai.exception.TeamNotFoundException;
import minitai.exception.UnauthorizedActionException;
import minitai.model.AIReview;
import minitai.model.ChannelMessage;
import minitai.model.CompanyRole;
import minitai.model.HumanReview;
import minitai.model.Review;
import minitai.model.ReviewCriteria;
import minitai.model.Submission;
import minitai.model.ChatTurn;
import minitai.model.Department;
import minitai.model.DepartmentLead;
import minitai.model.GuestUser;
import minitai.model.Meeting;
import minitai.model.MeetingHost;
import minitai.model.Message;
import minitai.model.NextStep;
import minitai.model.Report;
import minitai.model.SampleWorkspace;
import minitai.model.Task;
import minitai.model.TaskComment;
import minitai.model.TaskEvent;
import minitai.model.Team;
import minitai.model.TeamMember;
import minitai.model.TeamWorkspace;
import minitai.model.UpcomingMeeting;
import minitai.model.User;
import minitai.model.Workspace;
import minitai.storage.FileManager;
import minitai.storage.TeamStore;

/**
 * All MinitAI business rules in one place, shared by the web GUI
 * (AppServer REST API) and the Scanner console menu (ConsoleMenu):
 * login / registration, companies with departments and three positions
 * (management, department supervisor, employee), role permissions,
 * meeting analysis and commit, task status changes, deletion, report export,
 * and team communication (channel messages and task comments).
 *
 * Every data action names a Workspace. The Workspace subclass decides who
 * may view, edit or manage it (polymorphism); the workspace's own
 * FileManager holds its meetings, tasks, departments and messages.
 *
 * Methods that change data are synchronized because the console menu and
 * the HTTP server can run at the same time.
 */
public class WorkspaceService {
    private static final String PHOTO_PREFIX = "data:image/jpeg;base64,";
    private static final int MAX_PHOTO_LENGTH = 80_000;

    private final FileManager fileManager;      // main folder: users.txt + the Default team's data
    private final FileManager demoFileManager;  // read-only sample workspace (demo/*.txt) for guests
    private final TeamStore teams;              // teams.txt + team_members.txt
    private final SampleWorkspace sample;

    // opened workspaces (each loads its folder once), plain array + counter
    private static final int MAX_OPEN = 300;
    private final Workspace[] open = new Workspace[MAX_OPEN];
    private int openCount = 0;
    private final GuestUser guestUser = new GuestUser();
    private final IlmuAiService aiService;
    private final ReportGenerator reportGenerator;

    private final MeetingAssistant assistant;
    private final CapacityAdvisor capacityAdvisor;
    private final AssistantAgent assistantAgent;   // Lambtae, the in-app assistant
    private final MeetingPlanner planner;          // agenda drafts, weekly report, calendar
    private final SubmissionReviewer reviewer;     // AI review of submitted work + review criteria

    public WorkspaceService(FileManager fileManager, FileManager demoFileManager,
                            IlmuAiService aiService, ReportGenerator reportGenerator,
                            MeetingAssistant assistant, TeamStore teams, CapacityAdvisor capacityAdvisor,
                            AssistantAgent assistantAgent, MeetingPlanner planner,
                            SubmissionReviewer reviewer, boolean migrateDefaultTeam) {
        this.fileManager = fileManager;
        this.demoFileManager = demoFileManager;
        this.aiService = aiService;
        this.reportGenerator = reportGenerator;
        this.assistant = assistant;
        this.teams = teams;
        this.capacityAdvisor = capacityAdvisor;
        this.assistantAgent = assistantAgent;
        this.planner = planner;
        this.reviewer = reviewer;
        this.sample = new SampleWorkspace(demoFileManager);
        // first start after the upgrade: the shared data becomes "Default team"
        if (migrateDefaultTeam) teams.ensureDefaultTeam(fileManager.getUsers(), fileManager.getUserCount());
    }

    /**
     * "Ask MinitAI": answers a question from the user's own workspace (guests
     * ask about the sample data). Every role may ask - it only reads data.
     */
    public synchronized AskResult ask(User user, Workspace ws, String question)
            throws minitai.exception.InvalidQuestionException {
        return ask(user, ws, question, "en");
    }

    /** Ask MinitAI with the language of the person's screen ("en", "ms" or "zh"). */
    public synchronized AskResult ask(User user, Workspace ws, String question, String lang)
            throws minitai.exception.InvalidQuestionException {
        return assistant.ask(user, ws, ws.getData(), question, lang);
    }

    /** Pending tasks most urgent first, from one workspace. */
    public synchronized Task[] openTasksFor(Workspace ws) {
        return ws.getData().getOpenTasksByDueDate();
    }

    public FileManager getFileManager() { return fileManager; }

    // ---------------- workspaces ----------------

    /**
     * Opens the workspace a request names, after checking the user may see it.
     * Guests always get the sample workspace. "P-<username>" is the user's own
     * Personal workspace (only the owner may open it); a blank id means the
     * user's first company, or Personal when they are in none.
     *
     * @param workspaceId "P-<username>", a company id like "T-2", or blank
     */
    public synchronized Workspace workspaceFor(User user, String workspaceId)
            throws UnauthorizedActionException, TeamNotFoundException {
        if (user == null) throw new UnauthorizedActionException("Please log in first.");
        if (user.isGuest()) return sample;
        String id = workspaceId == null ? "" : workspaceId.trim();
        if (id.startsWith(PersonalWorkspace.PREFIX)) {
            if (!id.substring(PersonalWorkspace.PREFIX.length()).equalsIgnoreCase(user.getUsername())) {
                throw new UnauthorizedActionException("A personal workspace is visible only to its owner.");
            }
            return personalWorkspace(user);
        }
        if (id.isEmpty() || SampleWorkspace.ID.equals(id)) {
            return defaultWorkspaceFor(user);
        }
        Team team = teams.findTeam(id);
        if (team == null) throw new TeamNotFoundException("No team with id '" + id + "' exists.");
        Workspace ws = teamWorkspace(team);
        if (!ws.canView(user)) {
            throw new UnauthorizedActionException("You are not a member of " + team.getName() + ".");
        }
        return ws;
    }

    /** First company the user belongs to, otherwise their Personal workspace. */
    public synchronized Workspace defaultWorkspaceFor(User user) {
        if (user.isGuest()) return sample;
        Team[] mine = teams.teamsOf(user.getUsername());
        return mine.length > 0 ? teamWorkspace(mine[0]) : personalWorkspace(user);
    }

    /** Every workspace a user can switch to: their companies, then Personal (their own notebook). */
    public synchronized Workspace[] workspacesOf(User user) {
        if (user.isGuest()) return new Workspace[] { sample };
        Team[] mine = teams.teamsOf(user.getUsername());
        Workspace[] result = new Workspace[mine.length + 1];
        for (int i = 0; i < mine.length; i++) result[i] = teamWorkspace(mine[i]);
        result[mine.length] = personalWorkspace(user);
        return result;
    }

    /** True when the user belongs to at least one company. */
    public synchronized boolean hasCompany(User user) {
        return !user.isGuest() && teams.teamsOf(user.getUsername()).length > 0;
    }

    /** Finished tasks stay in the Team tasks tab for this many days. */
    private static final int RECENT_DONE_DAYS = 14;

    /**
     * Tasks this person owns in every company they belong to (
     * included): open ones, plus the ones they finished in the last two weeks.
     * Each task keeps its team so the GUI can label it and act in that team.
     */
    public synchronized TeamTaskList teamTasksOf(User user) {
        TeamTaskList list = new TeamTaskList();
        if (user.isGuest()) return list;
        Workspace[] all = workspacesOf(user);
        java.time.LocalDate since = Task.today().minusDays(RECENT_DONE_DAYS);
        for (int w = 0; w < all.length; w++) {
            if (!(all[w] instanceof TeamWorkspace)) continue;
            FileManager data = all[w].getData();
            for (int i = 0; i < data.getTaskCount(); i++) {
                Task t = data.getTasks()[i];
                if (!t.isAssignedTo(user.getUsername())) continue;
                if (t.isCompleted()) {
                    java.time.LocalDate done = Task.parseDate(t.getCompletedDate());
                    if (done == null || done.isBefore(since)) continue;
                }
                list.add(t, all[w]);
            }
        }
        return list;
    }

    /** Linear search in the opened workspaces. */
    private Workspace findOpen(String id) {
        for (int i = 0; i < openCount; i++) {
            if (open[i].getWorkspaceId().equalsIgnoreCase(id)) return open[i];
        }
        return null;
    }

    private void remember(Workspace ws) {
        if (openCount < MAX_OPEN) open[openCount++] = ws;
    }

    /** The user's own Personal workspace (folder personal/<username>/), opened once and kept. */
    private Workspace personalWorkspace(User user) {
        Workspace ws = findOpen(PersonalWorkspace.PREFIX + user.getUsername());
        if (ws != null) return ws;
        String dir = "personal/" + FileManager.safeFolderName(user.getUsername());
        ws = new PersonalWorkspace(user.getUsername(), new FileManager(dir, false, false));
        remember(ws);
        return ws;
    }

    private Workspace teamWorkspace(Team team) {
        Workspace ws = findOpen(team.getTeamId());
        if (ws != null) return ws;
        // the Default team keeps using the main folder's files (already loaded)
        FileManager data = team.getDataDir().isEmpty() ? fileManager : new FileManager(team.getDataDir(), false, false);
        ws = new TeamWorkspace(team, data);
        remember(ws);
        return ws;
    }

    /** Unread channel posts for this user in a workspace (0 outside teams). */
    public synchronized int unreadFor(User user, Workspace ws) {
        TeamMember m = memberRecord(user, ws);
        return m == null ? 0 : ws.getData().countUnreadChannel(m.getLastReadSeq(), user.getUsername());
    }

    /** New @mentions of this user in a workspace since they last read the channel. */
    public synchronized Message[] mentionsFor(User user, Workspace ws) {
        TeamMember m = memberRecord(user, ws);
        return m == null ? new Message[0] : ws.getData().getMentions(m.getLastReadSeq(), user.getUsername());
    }

    private static TeamMember memberRecord(User user, Workspace ws) {
        if (!(ws instanceof TeamWorkspace) || user.isGuest()) return null;
        return ((TeamWorkspace) ws).getTeam().findMember(user.getUsername());
    }

    // ---------------- teams ----------------

    /** Creates a team; the creator becomes its first manager (Meeting Host only). */
    public synchronized Workspace createTeam(User user, String name)
            throws UnauthorizedActionException, InvalidTeamException {
        if (!user.canCreateTeams()) {
            throw new UnauthorizedActionException("A " + user.getRole() + " cannot create teams. "
                    + "Ask a " + MeetingHost.ROLE + " for an invite code, then join their team.");
        }
        if (name == null || name.trim().isEmpty()) throw new InvalidTeamException("Team name is required.");
        if (name.trim().length() > 40) throw new InvalidTeamException("Team name must be at most 40 characters.");
        if (name.contains("|")) throw new InvalidTeamException("Team name cannot contain '|'.");
        for (int i = 0; i < teams.getTeamCount(); i++) {
            Team t = teams.getTeams()[i];
            if (t.isOwner(user.getUsername()) && t.getName().equalsIgnoreCase(name.trim())) {
                throw new InvalidTeamException("You already have a team called '" + name.trim() + "'.");
            }
        }
        Team team = teams.createTeam(name.trim(), user.getUsername());
        if (team == null) throw new InvalidTeamException("The team limit has been reached.");
        return teamWorkspace(team);
    }

    /**
     * Joins the company that uses this invite code as an employee without a
     * department; management then places them (setMemberRole).
     */
    public synchronized Workspace joinTeam(User user, String inviteCode)
            throws UnauthorizedActionException, TeamNotFoundException, InvalidTeamException {
        if (user.isGuest()) throw new UnauthorizedActionException("Guests cannot join teams. Log in first.");
        if (inviteCode == null || inviteCode.trim().isEmpty()) {
            throw new TeamNotFoundException("Enter the 6-character invite code from your manager.");
        }
        Team team = teams.findByInviteCode(inviteCode.trim());
        if (team == null) {
            throw new TeamNotFoundException("No team uses invite code '" + inviteCode.trim()
                    + "'. Check the code with your manager.");
        }
        if (team.findMember(user.getUsername()) != null) {
            throw new InvalidTeamException("You are already a member of " + team.getName() + ".");
        }
        // new members start with the channel "read", so old posts do not all show as unread
        Workspace ws = teamWorkspace(team);
        if (!team.addMember(new TeamMember(user.getUsername(), CompanyRole.EMPLOYEE, "", TeamStore.today(),
                ws.getData().getLatestMessageSeq()))) {
            throw new InvalidTeamException(team.getName() + " is full (" + Team.MAX_MEMBERS + " members).");
        }
        teams.save();
        postSystemNote(ws, user.getFullName() + " joined the company and is waiting for a department.");
        return ws;
    }

    /** The team behind a workspace, or an InvalidTeamException outside teams. */
    private static Team teamOf(Workspace ws) throws InvalidTeamException {
        if (!(ws instanceof TeamWorkspace)) throw new InvalidTeamException("This is not a team workspace.");
        return ((TeamWorkspace) ws).getTeam();
    }

    /** Old two-argument form: keeps the member's department. */
    public synchronized TeamMember setMemberRole(User user, Workspace ws, String username, String role)
            throws UnauthorizedActionException, InvalidTeamException {
        Team team = teamOf(ws);
        TeamMember target = team.findMember(username);
        return setMemberRole(user, ws, username, role, target == null ? "" : target.getDepartment());
    }

    /**
     * Places a member in the company (management only): their position
     * (ADMIN, SUPERVISOR or EMPLOYEE) and department. Supervisors and
     * employees need a department; management works across all of them.
     * The owner always stays in management.
     */
    public synchronized TeamMember setMemberRole(User user, Workspace ws, String username, String role,
                                                 String department)
            throws UnauthorizedActionException, InvalidTeamException {
        Team team = teamOf(ws);
        requireAdministrator(user, ws, "change positions and departments");
        TeamMember target = team.findMember(username);
        if (target == null) throw new InvalidTeamException("'" + username + "' is not in this company.");
        String key = role == null ? "" : role.trim().toUpperCase();
        if ("MANAGER".equals(key)) key = CompanyRole.ADMIN;   // older GUI value
        if ("MEMBER".equals(key)) key = CompanyRole.EMPLOYEE;
        if (!CompanyRole.isValidKey(key)) throw new InvalidTeamException("Unknown position '" + role + "'.");
        CompanyRole newRole = CompanyRole.of(key);
        if (!newRole.canAdminister() && team.isOwner(target.getUsername())) {
            throw new InvalidTeamException("The company owner always stays in management.");
        }
        String dept = "";
        if (newRole.needsDepartment()) {
            Department d = ws.getData().resolveDepartment(department);
            if (d == null) throw new InvalidTeamException("Choose a department for a " + newRole.getTitle().toLowerCase() + ".");
            dept = d.getRoutingKey();
        }
        String before = target.getRole() + "/" + target.getDepartment();
        target.setRole(newRole.getKey());
        target.setDepartment(dept);
        teams.save();
        if (!before.equals(target.getRole() + "/" + target.getDepartment())) {
            Department d = ws.getData().resolveDepartment(dept);
            postSystemNote(ws, fullNameOf(target.getUsername()) + " is now " + newRole.getTitle().toLowerCase()
                    + (d == null ? "" : " in " + d.getName()) + ".");
        }
        return target;
    }

    /**
     * Sets a member's job title ("Designer", "Accountant"): free text shown
     * next to their name. It grants nothing; permissions come from the
     * position. Management sets anyone's, a member sets their own.
     */
    public synchronized TeamMember setJobTitle(User user, Workspace ws, String username, String title)
            throws UnauthorizedActionException, InvalidTeamException {
        Team team = teamOf(ws);
        TeamMember target = team.findMember(username == null ? "" : username.trim());
        if (target == null) throw new InvalidTeamException("'" + username + "' is not in this company.");
        boolean self = target.getUsername().equalsIgnoreCase(user.getUsername());
        if (!self) requireAdministrator(user, ws, "change other people's job titles");
        String clean = title == null ? "" : title.trim();
        if (clean.length() > 40) throw new InvalidTeamException("A job title can be at most 40 characters.");
        if (clean.contains("|")) throw new InvalidTeamException("A job title cannot contain '|'.");
        target.setJobTitle(clean);
        teams.save();
        return target;
    }

    /** A member's job title in this workspace ("" outside companies or when not set). */
    public synchronized String jobTitleOf(Workspace ws, String username) {
        if (!(ws instanceof TeamWorkspace) || username == null) return "";
        TeamMember m = ((TeamWorkspace) ws).getTeam().findMember(username.trim());
        return m == null ? "" : m.getJobTitle();
    }

    /**
     * Removes a member. Managers may remove others; anyone may remove
     * themselves (leave). The owner cannot be removed or leave.
     */
    public synchronized void removeMember(User user, Workspace ws, String username)
            throws UnauthorizedActionException, InvalidTeamException {
        Team team = teamOf(ws);
        boolean self = username != null && username.equalsIgnoreCase(user.getUsername());
        if (!self) requireAdministrator(user, ws, "remove members");
        TeamMember target = team.findMember(username);
        if (target == null) throw new InvalidTeamException("'" + username + "' is not in this team.");
        if (team.isOwner(target.getUsername())) {
            throw new InvalidTeamException(self ? "The team owner cannot leave the team."
                    : "The team owner cannot be removed.");
        }
        team.removeMember(target.getUsername());
        teams.save();
        String name = fullNameOf(target.getUsername());
        int freed = releaseTasksOf(user, ws, target.getUsername(), name);
        postSystemNote(ws, (self ? name + " left the team." : name + " was removed from the team.")
                + (freed > 0 ? " " + freed + " open task(s) now need a new owner." : ""));
    }

    /** Unassigns the open tasks of someone who left; returns how many. */
    private int releaseTasksOf(User actor, Workspace ws, String username, String name) {
        FileManager data = ws.getData();
        int n = 0;
        for (int i = 0; i < data.getTaskCount(); i++) {
            Task t = data.getTasks()[i];
            if (!t.isCompleted() && t.isAssignedTo(username)) {
                t.setAssignee("");
                record(ws, t.getTaskId(), actor, TaskEvent.ASSIGNED, "unassigned (" + name + " left the team)");
                n++;
            }
        }
        if (n > 0) data.saveTasks();
        return n;
    }

    /** Gives the team a new invite code; the old one stops working (managers only). */
    public synchronized String resetInviteCode(User user, Workspace ws)
            throws UnauthorizedActionException, InvalidTeamException {
        Team team = teamOf(ws);
        requireAdministrator(user, ws, "change the invite code");
        team.setInviteCode(teams.newInviteCode());
        teams.save();
        return team.getInviteCode();
    }

    /** Display name of an account (the username when unknown). */
    public synchronized String fullNameOf(String username) {
        User u = fileManager.findUser(username);
        return u == null ? username : u.getFullName();
    }

    // ---------------- channel and task comments ----------------

    /** Rejects blank or too-long messages. */
    private static String validateMessage(String text) throws InvalidMessageException {
        if (text == null || text.trim().isEmpty()) throw new InvalidMessageException("Message cannot be blank.");
        if (text.trim().length() > Message.MAX_LENGTH) {
            throw new InvalidMessageException("Message must be at most " + Message.MAX_LENGTH + " characters.");
        }
        return text.trim();
    }

    private static String now() {
        return java.time.LocalDateTime.now().format(java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm"));
    }

    /** A note from MinitAI itself in the channel (joins, leaves, saved meetings). */
    private void postSystemNote(Workspace ws, String text) {
        if (!ws.hasChannel() || ws.getData().isReadOnly()) return;
        FileManager data = ws.getData();
        data.addMessage(new ChannelMessage(data.nextMessageSeq(), "minitai", "MinitAI", now(), text));
    }

    /** Posts to the company channel (any member; not in the sample). */
    public synchronized Message postChannelMessage(User user, Workspace ws, String text)
            throws UnauthorizedActionException, InvalidMessageException {
        if (!ws.hasChannel()) throw new InvalidMessageException("Only team workspaces have a channel.");
        requireEditor(user, ws);
        String clean = validateMessage(text);
        FileManager data = ws.getData();
        Message m = new ChannelMessage(data.nextMessageSeq(), user.getUsername(), user.getFullName(), now(), clean);
        if (!data.addMessage(m)) throw new InvalidMessageException("The channel is full.");
        markChannelRead(user, ws, m.getSeq());
        return m;
    }

    /** Channel posts after afterSeq (newest 200), and marks them read for this user. */
    public synchronized Message[] channel(User user, Workspace ws, int afterSeq) throws InvalidMessageException {
        if (!ws.hasChannel()) throw new InvalidMessageException("Only team workspaces have a channel.");
        Message[] list = ws.getData().getChannelMessages(afterSeq, 200);
        markChannelRead(user, ws, ws.getData().getLatestMessageSeq());
        return list;
    }

    private void markChannelRead(User user, Workspace ws, int seq) {
        TeamMember m = memberRecord(user, ws);
        if (m != null && seq > m.getLastReadSeq()) {
            m.markRead(seq);
            teams.save();
        }
    }

    /** Comments under a task (anyone who can see the workspace). */
    public synchronized Message[] taskComments(Workspace ws, String taskId) throws TaskNotFoundException {
        if (taskId == null || ws.getData().findTask(taskId) == null) {
            throw new TaskNotFoundException(taskId == null ? "(blank)" : taskId);
        }
        return ws.getData().getCommentsForTask(taskId.trim());
    }

    /** The comments of a task this person may see (other departments stay hidden). */
    public synchronized Message[] taskComments(User user, Workspace ws, String taskId) throws TaskNotFoundException {
        requireVisible(user, ws, ws.getData().findTask(taskId), taskId);
        return taskComments(ws, taskId);
    }

    /** Adds a comment under a task (anyone who can edit the workspace). */
    public synchronized Message addTaskComment(User user, Workspace ws, String taskId, String text)
            throws UnauthorizedActionException, InvalidMessageException, TaskNotFoundException {
        requireEditor(user, ws);
        Task task = requireVisible(user, ws, ws.getData().findTask(taskId), taskId);
        String clean = validateMessage(text);
        FileManager data = ws.getData();
        Message m = new TaskComment(data.nextMessageSeq(), task.getTaskId(), user.getUsername(),
                user.getFullName(), now(), clean);
        if (!data.addMessage(m)) throw new InvalidMessageException("Too many messages in this workspace.");
        return m;
    }

    /** "Login as guest": no password, read-only sample data. */
    public User loginAsGuest() {
        return guestUser;
    }

    public IlmuAiService getAiService() { return aiService; }

    // ---------------- accounts ----------------

    /** Checks the username/password against users.txt. */
    public synchronized User login(String username, String password) throws InvalidCredentialsException {
        if (username == null || password == null) throw new InvalidCredentialsException();
        User user = fileManager.authenticate(username.trim(), password);
        if (user == null) throw new InvalidCredentialsException();
        return user;
    }

    public synchronized void changePassword(String username, String currentPassword, String newPassword)
            throws InvalidCredentialsException, InvalidRegistrationException, IOException {
        User user = login(username, currentPassword);
        if (newPassword == null || newPassword.trim().length() < 6 || newPassword.length() > 128
                || newPassword.equals(currentPassword)) {
            throw new InvalidRegistrationException("Choose a different password with 6 to 128 characters.");
        }
        fileManager.updateAccount(user, newPassword, null);
    }

    public synchronized void changeProfilePhoto(String username, String currentPassword, String photo)
            throws InvalidCredentialsException, InvalidRegistrationException, IOException {
        User user = login(username, currentPassword);
        if (photo == null || (!photo.isEmpty() && !validProfilePhoto(photo))) {
            throw new InvalidRegistrationException("Choose a valid profile picture.");
        }
        fileManager.updateAccount(user, null, photo);
    }

    private static boolean validProfilePhoto(String photo) {
        if (!photo.startsWith(PHOTO_PREFIX) || photo.length() > MAX_PHOTO_LENGTH) return false;
        ImageReader reader = ImageIO.getImageReadersByFormatName("JPEG").next();
        try {
            byte[] bytes = Base64.getDecoder().decode(photo.substring(PHOTO_PREFIX.length()));
            try (MemoryCacheImageInputStream input = new MemoryCacheImageInputStream(new ByteArrayInputStream(bytes))) {
                reader.setInput(input, true, true);
                return reader.getWidth(0) == 256 && reader.getHeight(0) == 256 && reader.read(0) != null;
            }
        } catch (IOException | IllegalArgumentException e) {
            return false;
        } finally {
            reader.dispose();
        }
    }

    /** Validates and stores a new account in users.txt. */
    public synchronized User register(String username, String password, String fullName, String role)
            throws InvalidRegistrationException {
        if (username == null || username.trim().isEmpty() || password == null || password.trim().isEmpty()) {
            throw new InvalidRegistrationException("Username and password are required.");
        }
        if (password.trim().length() < 6) {
            throw new InvalidRegistrationException("Password must be at least 6 characters.");
        }
        // letters, digits, '.', '_' and '-' only: the same characters an @mention can use
        if (!username.trim().matches("[A-Za-z0-9._-]{3,30}")) {
            throw new InvalidRegistrationException("Username must be 3-30 letters, digits, '.', '_' or '-' (no spaces).");
        }
        if (fullName != null && (fullName.contains("|") || fullName.contains("<") || fullName.contains(">"))) {
            throw new InvalidRegistrationException("Full name cannot contain '|', '<' or '>'.");
        }
        if (role == null || !(MeetingHost.ROLE.equals(role.trim()) || DepartmentLead.ROLE.equals(role.trim()))) {
            throw new InvalidRegistrationException("Role must be '" + MeetingHost.ROLE + "' or '" + DepartmentLead.ROLE + "'.");
        }
        if (GuestUser.USERNAME.equalsIgnoreCase(username.trim())) {
            throw new InvalidRegistrationException("The username 'guest' is reserved for guest mode.");
        }
        String name = (fullName == null || fullName.trim().isEmpty()) ? username.trim() : fullName.trim();
        User user;
        try {
            user = fileManager.register(username.trim(), password, name, role.trim());
        } catch (IOException e) {
            throw new InvalidRegistrationException("Could not save the account. Check the data directory and retry.");
        }
        if (user == null) {
            throw new InvalidRegistrationException("Username '" + username.trim() + "' is already taken.");
        }
        return user;
    }

    /** Finds the logged-in user named in a request; every protected action needs one. */
    public synchronized User requireUser(String username) throws UnauthorizedActionException {
        if (username != null && GuestUser.USERNAME.equalsIgnoreCase(username.trim())) {
            return guestUser;
        }
        User user = fileManager.findUser(username);
        if (user == null) {
            throw new UnauthorizedActionException("Please log in first.");
        }
        return user;
    }

    /** Business rule: only people who can edit this workspace may change tasks, comment or chat. */
    public static void requireEditor(User user, Workspace ws) throws UnauthorizedActionException {
        if (!ws.canEdit(user)) {
            throw new UnauthorizedActionException(ws.manageRefusal(user, "change tasks"));
        }
    }

    /** Business rule: only company management may run the company itself (members, departments, invite code). */
    public static void requireAdministrator(User user, Workspace ws, String action) throws UnauthorizedActionException {
        if (!ws.canAdminister(user)) {
            throw new UnauthorizedActionException("Only company management can " + action + ".");
        }
    }

    // ---------------- departments and task visibility ----------------

    /** Routing key of the department a task belongs to (its name when the department is unknown). */
    public static String departmentKeyOf(Workspace ws, Task task) {
        Department d = ws.getData().resolveDepartment(task.getDepartmentName());
        return d == null ? task.getDepartmentName() : d.getRoutingKey();
    }

    /** May this person see the task? Management: all; supervisors and employees: their department. */
    public static boolean canSeeTask(User user, Workspace ws, Task task) {
        return task != null && ws.canSeeDepartment(user, departmentKeyOf(ws, task));
    }

    /** May this person assign, edit, delete and review the task (leaders of its department)? */
    public static boolean canLeadTask(User user, Workspace ws, Task task) {
        return task != null && ws.canLeadDepartment(user, departmentKeyOf(ws, task));
    }

    /** Only the tasks this person may see, in the same order. */
    public static Task[] visibleTasks(User user, Workspace ws, Task[] tasks, int count) {
        int n = 0;
        for (int i = 0; i < count; i++) if (canSeeTask(user, ws, tasks[i])) n++;
        Task[] out = new Task[n];
        int k = 0;
        for (int i = 0; i < count; i++) if (canSeeTask(user, ws, tasks[i])) out[k++] = tasks[i];
        return out;
    }

    /** Throws TaskNotFoundException for a task outside the person's departments (it stays invisible). */
    private static Task requireVisible(User user, Workspace ws, Task task, String taskId) throws TaskNotFoundException {
        if (task == null || !canSeeTask(user, ws, task)) throw new TaskNotFoundException(taskId == null ? "(blank)" : taskId);
        return task;
    }

    /** Leaders of the task's department only. */
    private static void requireTaskLeader(User user, Workspace ws, Task task, String action) throws UnauthorizedActionException {
        if (!canLeadTask(user, ws, task)) {
            throw new UnauthorizedActionException("Only management or the supervisor of " + task.getDepartmentName()
                    + " can " + action + ".");
        }
    }

    /** Business rule: the workspace decides who may lead work in it (polymorphic canManage). */
    public static void requireManager(User user, Workspace ws, String action) throws UnauthorizedActionException {
        if (!ws.canManage(user)) {
            throw new UnauthorizedActionException(ws.manageRefusal(user, action));
        }
    }

    // ---------------- meetings ----------------

    /** Rejects missing or too-short transcripts. */
    public static void validateTranscript(String transcript) throws InvalidTranscriptException {
        if (transcript == null || transcript.trim().isEmpty()) {
            throw new InvalidTranscriptException("Transcript cannot be blank.");
        }
        if (transcript.trim().length() < 15) {
            throw new InvalidTranscriptException("Transcript must be at least 15 characters. Got "
                    + transcript.trim().length() + ".");
        }
    }

    /**
     * Runs the AI feature (or the offline fallback) on a transcript.
     * Only a Meeting Host may create meetings.
     */
    public AnalyzeResult analyze(User user, Workspace ws, String transcript, String title, String[] participants,
                                 String minutesLanguage) throws UnauthorizedActionException, InvalidTranscriptException {
        requireManager(user, ws, "create meetings");
        validateTranscript(transcript);
        // Earlier open tasks go along so the AI can spot ones reported as finished.
        Task[] openTasks = openTasksFor(ws);
        int visible = 0;
        for (Task task : openTasks) if (canLeadTask(user, ws, task)) openTasks[visible++] = task;
        AnalyzeResult result = aiService.analyzeTranscript(transcript, title, participants, minutesLanguage,
                departmentMapping(ws), openTasks, visible);
        suggestOwners(ws, result);
        return result;
    }

    /** Resolves sourced owner hints to eligible workspace members. */
    private void suggestOwners(Workspace ws, AnalyzeResult result) {
        String[][] people = peopleOf(ws);
        for (int i = 0; i < result.getTaskCount(); i++) {
            Task draft = result.getTasks()[i];
            String hint = draft.getAssignee();
            draft.setAssignee("");
            minitai.model.TranscriptQuote source = result.getTaskSource(i);
            if (source == null) continue;
            String who = null;
            if (!hint.isEmpty()) {
                who = matchPerson(people, hint);     // the AI named the owner and the line backs it up
            } else {
                // the line itself: exactly one person takes it on or is asked by name
                // ("Farah: Amir, tolong ..." mentions two people but only Amir is asked)
                for (int p = 0; p < people.length; p++) {
                    String first = people[p][1].trim().split(" ")[0];
                    boolean named = DraftEvidence.supportsOwner(source, people[p][1])
                            || DraftEvidence.supportsOwner(source, people[p][0])
                            || (first.length() >= 3 && DraftEvidence.supportsOwner(source, first));
                    if (!named) continue;
                    if (who != null) { who = null; break; }   // two people: let the human choose
                    who = people[p][0];
                }
            }
            if (personIndex(people, who) < 0 || isUnplaced(ws, who)) continue;
            draft.setAssignee(who);
            // the task follows its owner into the department they work in (checked again on commit)
            String home = homeDepartmentOf(ws, who);
            if (!canOwn(ws, who, resolveLiveDepartment(ws, draft.getDepartmentName())) && !home.isEmpty()) {
                draft.setDepartmentName(departmentName(ws, home));
            }
        }
    }

    /** routingKey -> display name pairs, so AI output uses renamed department labels. */
    public synchronized String[][] departmentMapping(Workspace ws) {
        FileManager fileManager = ws.getData();
        int n = fileManager.getDepartmentCount();
        String[][] mapping = new String[n][];
        for (int i = 0; i < n; i++) {
            Department d = fileManager.getDepartments()[i];
            mapping[i] = new String[] { d.getRoutingKey(), d.getName() };
        }
        return mapping;
    }

    /** Maps a department reference (routing key or display name) to its live display name. */
    public synchronized String resolveLiveDepartment(Workspace ws, String reference) {
        FileManager fileManager = ws.getData();
        Department dept = reference == null ? null : fileManager.resolveDepartment(reference);
        if (dept != null) return dept.getName();
        // not one of this company's names: match it like an AI answer (custom departments included)
        Department byKey = fileManager.findDepartmentByKey(
                IlmuAiService.matchDepartment(reference, departmentMapping(ws)));
        return byKey != null ? byKey.getName() : IlmuAiService.normalizeDepartment(reference);
    }

    /**
     * Saves a reviewed meeting and its tasks after checking every business rule:
     * Meeting Host only, title/date/minutes/tasks present, unique title,
     * and at most Department.CAPACITY pending tasks per department.
     *
     * @param drafts     reviewed tasks (department may be a routing key or display name)
     * @param draftCount number of filled slots in drafts
     */
    public synchronized Meeting commitMeeting(User user, Workspace ws, String title, String date, String transcript,
                                              String formalMinutes, String participantsLine,
                                              Task[] drafts, int draftCount)
            throws UnauthorizedActionException, InvalidMeetingException,
                   DuplicateMeetingException, DepartmentCapacityExceededException {
        return commitMeeting(user, ws, title, date, transcript, formalMinutes, participantsLine,
                drafts, draftCount, new String[0], 0);
    }

    /**
     * Commit with follow-ups: completeIds are earlier PENDING tasks the host
     * confirmed as finished in this meeting. They are closed in the same
     * commit (which also frees department capacity for the new tasks) and
     * listed in a "Follow-up on earlier tasks" section of the minutes.
     * Each new task gets a real due date: its own dueDate if the reviewer set
     * one, otherwise meeting date + deadlineDays.
     */
    public synchronized Meeting commitMeeting(User user, Workspace ws, String title, String date, String transcript,
                                              String formalMinutes, String participantsLine,
                                              Task[] drafts, int draftCount,
                                              String[] completeIds, int completeCount)
            throws UnauthorizedActionException, InvalidMeetingException,
                   DuplicateMeetingException, DepartmentCapacityExceededException {
        return commitMeeting(user, ws, title, date, transcript, formalMinutes, participantsLine,
                drafts, draftCount, completeIds, completeCount, null, null);
    }

    /** A web caller supplies a key that identifies one approved draft across retries. */
    public synchronized Meeting commitMeeting(User user, Workspace ws, String title, String date, String transcript,
                                              String formalMinutes, String participantsLine,
                                              Task[] drafts, int draftCount, String[] completeIds, int completeCount,
                                              String requestKey, String fingerprint)
            throws UnauthorizedActionException, InvalidMeetingException,
                   DuplicateMeetingException, DepartmentCapacityExceededException {
        requireManager(user, ws, "commit meetings");
        FileManager fileManager = ws.getData();
        if (requestKey != null) {
            if (!requestKey.matches("[A-Za-z0-9_-]{16,80}")) {
                throw new InvalidMeetingException("Invalid save request identifier.");
            }
            String[] receipt = fileManager.meetingCommitReceipt(user.getUsername(), requestKey);
            if (receipt != null) {
                if (!receipt[2].equals(fingerprint)) {
                    throw new InvalidMeetingException("This draft was already saved. Open the saved meeting in History.");
                }
                Meeting saved = fileManager.findMeeting(receipt[3]);
                if (saved == null) throw new InvalidMeetingException("This draft was already saved.");
                return saved;
            }
        }
        if (Task.parseDate(date) == null) {
            throw new InvalidMeetingException("Meeting date must be a real date (yyyy-MM-dd).");
        }
        // Only real, still-open tasks can be closed by a follow-up.
        Task[] closing = new Task[completeCount];
        int closingCount = 0;
        for (int i = 0; i < completeCount; i++) {
            Task t = fileManager.findTask(completeIds[i]);
            if (t == null || t.isCompleted() || !canLeadTask(user, ws, t)) continue;
            boolean duplicate = false;
            for (int j = 0; j < closingCount; j++) {
                if (closing[j] == t) duplicate = true;
            }
            if (!duplicate) closing[closingCount++] = t;
        }
        if (title == null || title.trim().isEmpty() || date == null || date.trim().isEmpty()) {
            throw new InvalidMeetingException("Meeting title and date are required.");
        }
        if (title.contains("|")) {
            throw new InvalidMeetingException("Meeting title cannot contain the '|' character.");
        }
        if (formalMinutes == null || formalMinutes.trim().isEmpty()) {
            throw new InvalidMeetingException("Formal minutes are required before commit.");
        }
        int usable = 0;
        for (int i = 0; i < draftCount; i++) {
            if (drafts[i] != null && drafts[i].getTitle() != null && !drafts[i].getTitle().trim().isEmpty()) usable++;
        }
        if (usable == 0 && closingCount == 0) {
            throw new InvalidMeetingException("At least one reviewed task (or one confirmed follow-up) is required before commit.");
        }
        if (fileManager.meetingTitleExists(title.trim())) {
            throw new DuplicateMeetingException(title.trim());
        }
        // every owner must be a person of this workspace
        String[][] people = peopleOf(ws);
        for (int i = 0; i < draftCount; i++) {
            if (drafts[i] == null || drafts[i].getAssignee().isEmpty()) continue;
            if (personIndex(people, drafts[i].getAssignee()) < 0) {
                throw new InvalidMeetingException("'" + drafts[i].getAssignee() + "' is not a member of "
                        + ws.getName() + ", so the task \"" + drafts[i].getTitle() + "\" cannot be assigned to them.");
            }
        }

        // capacity pre-check: existing pending tasks + incoming tasks per department
        fileManager.rebuildDepartmentTasks();
        Department[] departments = fileManager.getDepartments();
        int[] incoming = new int[fileManager.getDepartmentCount()];
        boolean[] inScope = new boolean[incoming.length];
        // Follow-ups closed in this commit free their department's slots first.
        for (int i = 0; i < closingCount; i++) {
            for (int d = 0; d < fileManager.getDepartmentCount(); d++) {
                if (departments[d].getName().equals(closing[i].getDepartmentName())) {
                    incoming[d]--;
                    inScope[d] = true;
                }
            }
        }
        for (int i = 0; i < draftCount; i++) {
            if (drafts[i] == null || drafts[i].getTitle() == null || drafts[i].getTitle().trim().isEmpty()) continue;
            String live = resolveLiveDepartment(ws, drafts[i].getDepartmentName());
            // the task follows its owner into the department they work in
            String owner = drafts[i].getAssignee();
            if (!owner.isEmpty() && !canOwn(ws, owner, live) && !homeDepartmentOf(ws, owner).isEmpty()) {
                live = resolveLiveDepartment(ws, homeDepartmentOf(ws, owner));
            }
            drafts[i].setDepartmentName(live);
            if (!canLeadTask(user, ws, drafts[i])) {
                throw new UnauthorizedActionException("You lead " + departmentName(ws, ws.departmentOf(user))
                        + " only, so the task \"" + drafts[i].getTitle() + "\" (" + live + ") cannot be saved by you. "
                        + "Move it to your department or remove it; management can create it.");
            }
            if (!drafts[i].getAssignee().isEmpty() && !canOwn(ws, drafts[i].getAssignee(), live)) {
                throw new InvalidMeetingException(displayNameIn(ws, drafts[i].getAssignee())
                        + (isUnplaced(ws, drafts[i].getAssignee()) ? " has no department yet. Place them on the Company page first, "
                        : " does not work in " + live + ", ") + "so they cannot own \"" + drafts[i].getTitle() + "\".");
            }
            for (int d = 0; d < fileManager.getDepartmentCount(); d++) {
                if (departments[d].getName().equals(live)) {
                    incoming[d]++;
                    inScope[d] = true;
                    if (departments[d].getPendingCount() + incoming[d] > Department.CAPACITY) {
                        throw new DepartmentCapacityExceededException(live, Department.CAPACITY);
                    }
                }
            }
        }

        if (!fileManager.hasRoomForMeeting(usable)) {
            throw new InvalidMeetingException("The workspace has reached its meeting or task storage limit.");
        }

        // The minutes record which earlier tasks were reported done.
        String minutes = formalMinutes.trim();
        if (closingCount > 0) {
            StringBuilder follow = new StringBuilder(minutes);
            follow.append("\n\nFollow-up on earlier tasks (reported done in this meeting):");
            for (int i = 0; i < closingCount; i++) {
                follow.append("\n- ").append(closing[i].getTaskId()).append(" ").append(closing[i].getTitle())
                      .append(" (").append(closing[i].getDepartmentName()).append(")");
            }
            minutes = follow.toString();
        }

        StringBuilder scope = new StringBuilder();
        for (int i = 0; i < inScope.length; i++) {
            if (!inScope[i]) continue;
            if (scope.length() > 0) scope.append(';');
            scope.append(departments[i].getRoutingKey());
        }
        String meetingId = fileManager.nextMeetingId();
        Meeting meeting = new Meeting(meetingId, title.trim(), date.trim(),
                transcript == null ? "" : transcript, minutes,
                participantsLine == null ? "" : participantsLine, scope.toString());
        try (FileManager.SaveBatch batch = fileManager.beginSave()) {
            fileManager.addMeeting(meeting);
            // the planned meeting has now taken place
            fileManager.removeUpcomingByTitle(meeting.getTitle());

            for (int i = 0; i < closingCount; i++) {
                try {
                    fileManager.completeTask(closing[i].getTaskId());
                    record(ws, closing[i].getTaskId(), user, TaskEvent.CLOSED, "follow-up in " + meetingId);
                } catch (TaskNotFoundException e) {
                    // checked above; cannot happen inside this synchronized method
                }
            }

            for (int i = 0; i < draftCount; i++) {
                Task d = drafts[i];
                if (d == null || d.getTitle() == null || d.getTitle().trim().isEmpty()) continue;
                int days = d.getDeadlineDays() < 1 ? 5 : d.getDeadlineDays();
                // A due date picked on the review screen wins over "meeting date + days".
                String due = d.getDueDate();
                if (Task.parseDate(due) != null && !Task.parseDate(due).isBefore(Task.parseDate(date))) {
                    days = (int) java.time.temporal.ChronoUnit.DAYS.between(Task.parseDate(date), Task.parseDate(due));
                    if (days < 1) days = 1;
                } else {
                    due = Task.addDays(date, days);
                }
                Task saved = Task.fromType(d.getTaskType(), fileManager.nextTaskId(), d.getTitle().trim(),
                        d.getDescription() == null ? "" : d.getDescription(), d.getDepartmentName(),
                        meetingId, days, "PENDING", d.getNotes());
                saved.setDueDate(due);
                saved.setAssignee(d.getAssignee());
                fileManager.addTask(saved);
                record(ws, saved.getTaskId(), user, TaskEvent.CREATED, "from " + meetingId
                        + (saved.getAssignee().isEmpty() ? "" : ", owner " + displayNameIn(ws, saved.getAssignee())));
            }
            fileManager.rebuildDepartmentTasks();
            // the team channel announces the new meeting
            postSystemNote(ws, user.getFullName() + " saved the meeting \"" + meeting.getTitle() + "\" ("
                    + meeting.getMeetingId() + ") with " + fileManager.getTasksForMeeting(meetingId).length + " new task(s)"
                    + (closingCount > 0 ? " and closed " + closingCount + " earlier task(s)." : "."));
            if (requestKey != null) {
                fileManager.recordMeetingCommit(user.getUsername(), requestKey, fingerprint, meetingId);
            }
            batch.commit();
        }
        return meeting;
    }

    // ---------------- upcoming meetings ----------------

    /** Planned meetings of this workspace from today on, soonest first (anyone who can open it). */
    public synchronized UpcomingMeeting[] upcomingMeetings(Workspace ws) {
        return ws.getData().getUpcomingSorted();
    }

    /**
     * Plans a meeting (managers only). Title and a date from today on are
     * required; the time must be HH:mm and the link a https:// address.
     */
    public synchronized UpcomingMeeting planMeeting(User user, Workspace ws, String title, String date, String time,
                                                    String link, String participants, String agenda)
            throws UnauthorizedActionException, InvalidMeetingException {
        requireManager(user, ws, "plan meetings");
        String t = title == null ? "" : title.trim();
        if (t.isEmpty()) throw new InvalidMeetingException("Give the meeting a title.");
        if (t.length() > 120) throw new InvalidMeetingException("The meeting title is too long (120 characters at most).");
        if (Task.parseDate(date) == null) throw new InvalidMeetingException("Pick a real date (yyyy-MM-dd).");
        if (Task.parseDate(date).isBefore(Task.today())) {
            throw new InvalidMeetingException("That date has passed. Pick today or a later day.");
        }
        String tm = time == null ? "" : time.trim();
        if (!tm.isEmpty() && !tm.matches("([01][0-9]|2[0-3]):[0-5][0-9]")) {
            throw new InvalidMeetingException("The time must look like 14:30.");
        }
        String ln = link == null ? "" : link.trim();
        if (!ln.isEmpty() && !ln.toLowerCase().startsWith("https://")) {
            throw new InvalidMeetingException("The meeting link must start with https://.");
        }
        if (agenda != null && agenda.length() > 2000) {
            throw new InvalidMeetingException("The agenda is too long (2000 characters at most).");
        }
        FileManager data = ws.getData();
        UpcomingMeeting u = new UpcomingMeeting(data.nextUpcomingId(), t, date.trim(), tm, ln,
                participants, agenda, user.getUsername());
        if (!data.addUpcoming(u)) throw new InvalidMeetingException("The list of planned meetings is full.");
        postSystemNote(ws, user.getFullName() + " planned the meeting \"" + t + "\" on " + u.getDate()
                + (tm.isEmpty() ? "" : " at " + tm) + ".");
        return u;
    }

    /** Removes a planned meeting (managers only). */
    public synchronized void cancelPlannedMeeting(User user, Workspace ws, String id)
            throws UnauthorizedActionException, MeetingNotFoundException {
        requireManager(user, ws, "remove planned meetings");
        UpcomingMeeting u = ws.getData().findUpcoming(id);
        if (u == null || !ws.getData().removeUpcoming(id)) throw new MeetingNotFoundException(id == null ? "" : id);
        postSystemNote(ws, user.getFullName() + " removed the planned meeting \"" + u.getTitle() + "\".");
    }

    // ---------------- planning tools: agenda, weekly report, calendar ----------------

    /**
     * Drafts the agenda of a planned meeting (managers). The draft is only
     * returned; saveAgenda keeps it after the manager has checked it.
     *
     * @return { agenda, aiSource, fallback message or null }
     */
    public String[] draftAgenda(User user, Workspace ws, String planId, String lang)
            throws UnauthorizedActionException, MeetingNotFoundException {
        UpcomingMeeting plan;
        String[][] people;
        synchronized (this) {
            requireManager(user, ws, "draft agendas");
            plan = ws.getData().findUpcoming(planId);
            if (plan == null) throw new MeetingNotFoundException(planId == null ? "" : planId);
            people = peopleOf(ws);
        }
        // the AI call runs outside the lock, like the other AI features
        return planner.draftAgenda(user, ws, ws.getData(), plan, lang, people);
    }

    /** Saves the (edited) agenda on a planned meeting (managers). */
    public synchronized UpcomingMeeting saveAgenda(User user, Workspace ws, String planId, String agenda)
            throws UnauthorizedActionException, MeetingNotFoundException, InvalidMeetingException {
        requireManager(user, ws, "edit agendas");
        UpcomingMeeting plan = ws.getData().findUpcoming(planId);
        if (plan == null) throw new MeetingNotFoundException(planId == null ? "" : planId);
        if (agenda != null && agenda.length() > 2000) {
            throw new InvalidMeetingException("The agenda is too long (2000 characters at most).");
        }
        plan.setAgenda(agenda);
        ws.getData().saveUpcoming();
        return plan;
    }

    /**
     * The weekly progress report of a workspace, also saved to reports/
     * (anyone who can open the workspace; guests get the sample's report, not saved).
     *
     * @return { text, aiSource, fallback message or null, saved path or "" }
     */
    public String[] weeklyReport(User user, Workspace ws, String lang) throws IOException {
        String[][] people;
        synchronized (this) {
            people = peopleOf(ws);
        }
        String[] r = planner.weeklyReport(user, ws, ws.getData(), people, lang);
        String path = "";
        if (!user.isGuest()) {
            synchronized (this) {
                path = reportGenerator.writeTextReport(ws.getReportPrefix(), "weekly", r[0]).getFilePath();
            }
        }
        return new String[] { r[0], r[1], r[2], path };
    }

    /** The planned meetings and open-task due dates as an .ics calendar. */
    public synchronized String calendar(User user, Workspace ws, String tasks, String lang) {
        String scope = "mine".equals(tasks) || "none".equals(tasks) ? tasks : "all";
        // only management sees every department; others export their own due dates
        if ("all".equals(scope) && !ws.canAdminister(user) && ws instanceof TeamWorkspace) scope = "mine";
        return MeetingPlanner.calendar(ws.getData(), ws.getName(), user.getUsername(), scope, lang);
    }

    // ---------------- demo meeting history ----------------

    /**
     * "Load demo meetings": adds the preset meeting history from
     * demo/preset_meetings.txt + preset_tasks.txt to this workspace so the AI
     * features (Ask MinitAI, Lambtae, Insights, follow-ups) have data at once.
     * Managers only. Dates are relative to today. A meeting whose title already
     * exists is skipped (loading twice adds nothing), and an open task that
     * would push a department over its limit of pending tasks is skipped too.
     * Owners: slot 1 is the manager, slots 2 and 3 the next members of the team.
     *
     * @return { meetings added, tasks added, meetings already there, tasks skipped (department full) }
     * @throws InvalidMeetingException when the preset files cannot be read
     */
    public synchronized int[] loadDemoHistory(User user, Workspace ws)
            throws UnauthorizedActionException, InvalidMeetingException {
        requireAdministrator(user, ws, "load demo meetings");
        DemoHistoryLoader preset;
        try {
            preset = new DemoHistoryLoader();
        } catch (IOException e) {
            throw new InvalidMeetingException("The demo meetings could not be read: " + e.getMessage());
        }
        FileManager data = ws.getData();
        // owner slots: 1 = this manager, 2 and 3 = other people of the workspace (else the manager)
        String[] owners = { user.getUsername(), user.getUsername(), user.getUsername() };
        String[][] people = peopleOf(ws);
        int slot = 1;
        for (int i = 0; i < people.length && slot < owners.length; i++) {
            if (!people[i][0].equalsIgnoreCase(user.getUsername())) owners[slot++] = people[i][0];
        }

        int meetingsAdded = 0, tasksAdded = 0, existing = 0, full = 0;
        java.time.LocalDate today = Task.today();
        for (int m = 0; m < preset.getMeetingCount(); m++) {
            String[] row = preset.getMeeting(m);
            String key = row[0];
            String title = row[1];
            if (data.meetingTitleExists(title)) {
                existing++;
                continue;
            }
            String date = today.minusDays(DemoHistoryLoader.intOf(row[2])).toString();
            Meeting meeting = new Meeting(data.nextMeetingId(), title, date, row[4], row[5], row[3].replace(";", ", "));
            data.addMeeting(meeting);
            meetingsAdded++;
            int newTasks = 0;

            for (int t = 0; t < preset.getTaskCount(); t++) {
                String[] tr = preset.getTask(t);
                if (!key.equals(tr[0])) continue;
                String state = tr[6].toUpperCase();
                boolean done = "DONE".equals(state) || "LATE".equals(state);
                String dept = resolveLiveDepartment(ws, tr[3]);
                if (!done) {
                    data.rebuildDepartmentTasks();
                    Department d = data.resolveDepartment(dept);
                    if (d != null && d.getPendingCount() >= Department.CAPACITY) {
                        full++;
                        continue;
                    }
                }
                String due = today.plusDays(DemoHistoryLoader.intOf(tr[5])).toString();
                int days = (int) java.time.temporal.ChronoUnit.DAYS.between(Task.parseDate(date), Task.parseDate(due));
                if (days < 1) days = 1;
                Task task = Task.fromType(tr[4], data.nextTaskId(), tr[1], tr[2], dept, meeting.getMeetingId(),
                        days, "PENDING", tr[8]);
                task.setDueDate(due);
                String owner = "";
                if ("1".equals(tr[7]) || "2".equals(tr[7]) || "3".equals(tr[7])) owner = owners[Integer.parseInt(tr[7]) - 1];
                task.setAssignee(owner);
                if (done) {
                    // on time: the day before the due date; late: two days after it (never in the future)
                    java.time.LocalDate finished = Task.parseDate(due).plusDays("LATE".equals(state) ? 2 : -1);
                    if (finished.isAfter(today)) finished = today;
                    if (finished.isBefore(Task.parseDate(date))) finished = Task.parseDate(date);
                    task.setStatus("COMPLETED");
                    task.setCompletedDate(finished.toString());
                }
                data.addTask(task);
                newTasks++;
                tasksAdded++;
                record(ws, task.getTaskId(), user, TaskEvent.CREATED, "from " + meeting.getMeetingId() + " (demo)"
                        + (owner.isEmpty() ? "" : ", owner " + displayNameIn(ws, owner)));
                if (done) record(ws, task.getTaskId(), user, TaskEvent.COMPLETED, "demo history");
            }
            postSystemNote(ws, user.getFullName() + " loaded the demo meeting \"" + title + "\" ("
                    + meeting.getMeetingId() + ") with " + newTasks + " task(s).");
        }
        data.rebuildDepartmentTasks();
        return new int[] { meetingsAdded, tasksAdded, existing, full };
    }

    // ---------------- tasks ----------------

    /**
     * Marks a task COMPLETED, or re-opens it as PENDING. Re-opening is refused
     * when the department already has its maximum of pending tasks.
     */
    public synchronized Task toggleTask(User user, Workspace ws, String taskId)
            throws TaskNotFoundException, DepartmentCapacityExceededException, UnauthorizedActionException {
        requireEditor(user, ws);
        FileManager fileManager = ws.getData();
        Task task = fileManager.findTask(taskId);
        if (task == null) throw new TaskNotFoundException(taskId);
        requireVisible(user, ws, task, taskId);
        if (ws instanceof TeamWorkspace && !canLeadTask(user, ws, task)) {
            throw new UnauthorizedActionException(task.isCompleted()
                    ? "Only management or the supervisor of " + task.getDepartmentName() + " can re-open a task."
                    : "A task is done when its work is approved. Open the task and hand in your work for review.");
        }
        if ("COMPLETED".equals(task.getStatus())) {
            fileManager.rebuildDepartmentTasks();
            Department dept = fileManager.resolveDepartment(task.getDepartmentName());
            if (dept != null && dept.isFull()) {
                throw new DepartmentCapacityExceededException(dept.getName(), Department.CAPACITY);
            }
        }
        Task toggled = fileManager.toggleTask(task.getTaskId());
        fileManager.rebuildDepartmentTasks();
        record(ws, toggled.getTaskId(), user, toggled.isCompleted() ? TaskEvent.COMPLETED : TaskEvent.REOPENED, "");
        return toggled;
    }

    /** Deletes a task and its comments (workspace managers only). */
    public synchronized void deleteTask(User user, Workspace ws, String taskId)
            throws UnauthorizedActionException, TaskNotFoundException {
        requireManager(user, ws, "delete tasks");
        FileManager fileManager = ws.getData();
        Task gone = requireVisible(user, ws, fileManager.findTask(taskId), taskId);
        requireTaskLeader(user, ws, gone, "delete this task");
        fileManager.deleteTask(taskId == null ? "" : taskId.trim());
        fileManager.deleteCommentsFor(taskId == null ? "" : taskId.trim());
        fileManager.deleteSubmissionsFor(taskId == null ? "" : taskId.trim());
        fileManager.rebuildDepartmentTasks();
        record(ws, taskId.trim(), user, TaskEvent.DELETED, gone == null ? "" : "\"" + gone.getTitle() + "\"");
    }

    /** Renames a department's display name (Meeting Host only). */
    public synchronized Department renameDepartment(User user, Workspace ws, String routingKey, String newName)
            throws UnauthorizedActionException, minitai.exception.DepartmentNotFoundException,
                   minitai.exception.InvalidDepartmentNameException {
        requireAdministrator(user, ws, "rename departments");
        return ws.getData().renameDepartment(routingKey, newName);
    }

    /** Adds a department to the workspace (management; the owner in Personal). */
    public synchronized Department addDepartment(User user, Workspace ws, String name)
            throws UnauthorizedActionException, minitai.exception.InvalidDepartmentNameException {
        requireAdministrator(user, ws, "add departments");
        Department d = ws.getData().addDepartment(name);
        if (ws instanceof TeamWorkspace) postSystemNote(ws, "New department: " + d.getName() + ".");
        return d;
    }

    /**
     * Removes an empty department (management). Refused while people work in
     * it or it still holds tasks, so nobody and nothing loses its department.
     */
    public synchronized Department removeDepartment(User user, Workspace ws, String routingKey)
            throws UnauthorizedActionException, minitai.exception.DepartmentNotFoundException,
                   minitai.exception.InvalidDepartmentNameException {
        requireAdministrator(user, ws, "remove departments");
        Department d = ws.getData().findDepartmentByKey(routingKey);
        if (d == null) throw new minitai.exception.DepartmentNotFoundException(routingKey == null ? "" : routingKey);
        if (ws instanceof TeamWorkspace) {
            Team team = ((TeamWorkspace) ws).getTeam();
            int people = 0;
            for (int i = 0; i < team.getMemberCount(); i++) {
                TeamMember m = team.getMembers()[i];
                if (m.getCompanyRole().needsDepartment() && m.getDepartment().equalsIgnoreCase(d.getRoutingKey())) people++;
            }
            if (people > 0) {
                throw new minitai.exception.InvalidDepartmentNameException(people + " person(s) still work in "
                        + d.getName() + ". Place them in another department first.");
            }
        }
        Department removed = ws.getData().removeDepartment(d.getRoutingKey());
        if (ws instanceof TeamWorkspace) postSystemNote(ws, "Department removed: " + removed.getName() + ".");
        return removed;
    }

    // ---------------- work submissions and reviews ----------------

    /**
     * Hands in work for a task. The submitter must own the task (an unassigned
     * task is taken by the submitter). The work then goes through the AI review
     * stage at once: a score of AIReview.PASS_SCORE or more sends it on to a
     * human reviewer, a lower score returns it with feedback and suggestions.
     * A newer attempt replaces an older one that is still open.
     *
     * @return { Submission, AIReview, fallback message or null }
     */
    public Object[] submitWork(User user, Workspace ws, String taskId, String content, String link, String lang)
            throws UnauthorizedActionException, TaskNotFoundException, InvalidSubmissionException {
        Submission sub;
        Task task;
        ReviewCriteria criteria;
        synchronized (this) {
            requireEditor(user, ws);
            FileManager data = ws.getData();
            task = requireVisible(user, ws, data.findTask(taskId), taskId);
            if (task.isCompleted()) throw new InvalidSubmissionException("Task " + task.getTaskId() + " is already done.");
            if (!task.getAssignee().isEmpty() && !task.isAssignedTo(user.getUsername())) {
                throw new InvalidSubmissionException("Task " + task.getTaskId() + " belongs to "
                        + displayNameIn(ws, task.getAssignee()) + ". Only the owner of a task can hand in its work.");
            }
            String text = content == null ? "" : content.trim();
            String url = link == null ? "" : link.trim();
            if (text.isEmpty()) throw new InvalidSubmissionException("Describe the work you did before submitting.");
            if (text.length() > Submission.MAX_CONTENT) {
                throw new InvalidSubmissionException("The submission is too long (" + Submission.MAX_CONTENT + " characters at most).");
            }
            if (url.length() > Submission.MAX_LINK) throw new InvalidSubmissionException("The link is too long.");
            if (!url.isEmpty() && !url.startsWith("http://") && !url.startsWith("https://")) {
                throw new InvalidSubmissionException("The link must start with http:// or https://.");
            }
            Submission[] earlier = data.getSubmissionsFor(task.getTaskId());
            for (int i = 0; i < earlier.length; i++) {
                if (earlier[i].isOpen()) earlier[i].setStatus(Submission.SUPERSEDED);
            }
            if (task.getAssignee().isEmpty()) {
                task.setAssignee(user.getUsername());
                data.saveTasks();
                record(ws, task.getTaskId(), user, TaskEvent.ASSIGNED, "to " + displayNameIn(ws, user.getUsername()));
            }
            sub = new Submission(data.nextSubmissionId(), task.getTaskId(), user.getUsername(), earlier.length + 1,
                    now(), text, url, Submission.AI_CHECKING, false);
            if (!data.addSubmission(sub)) throw new InvalidSubmissionException("This workspace has no room for more submissions.");
            record(ws, task.getTaskId(), user, TaskEvent.SUBMITTED, sub.getId() + ", attempt " + sub.getAttempt());
            criteria = data.criteriaForDepartment(task.getDepartmentName());
        }
        // the AI call runs outside the lock, like the other AI features
        Object[] result = reviewer.review(ws.getData(), ws, user, task, sub, criteria, lang, now());
        AIReview review = (AIReview) result[0];
        synchronized (this) {
            FileManager data = ws.getData();
            data.addReview(review);
            boolean advisory = IlmuAiService.SOURCE_OFFLINE.equals(review.getSource());
            if (Submission.AI_CHECKING.equals(sub.getStatus())) {
                sub.setStatus(advisory ? Submission.WAITING_REVIEW : review.nextStatus());
            }
            data.saveSubmissions();
            record(ws, task.getTaskId(), user, TaskEvent.AI_REVIEWED, sub.getId() + ": " + review.getScore() + "/100, "
                    + (advisory ? "advisory check; sent to a human reviewer"
                        : review.isPassed() ? "sent to a reviewer" : "changes needed"));
        }
        return new Object[] { sub, review, result[1] };
    }

    /**
     * After the AI asked for changes, the submitter may still send the same work
     * to a human reviewer (the reviewer sees that the AI disagreed).
     */
    public synchronized Submission sendToReviewer(User user, Workspace ws, String submissionId)
            throws UnauthorizedActionException, SubmissionNotFoundException, InvalidSubmissionException {
        requireEditor(user, ws);
        Submission sub = ws.getData().findSubmission(submissionId);
        if (sub == null) throw new SubmissionNotFoundException(submissionId == null ? "(blank)" : submissionId);
        if (!sub.getUsername().equalsIgnoreCase(user.getUsername())) {
            throw new UnauthorizedActionException("Only the person who submitted the work can send it on.");
        }
        if (!Submission.AI_RETURNED.equals(sub.getStatus())) {
            throw new InvalidSubmissionException("Only work the AI returned can be sent to a reviewer this way.");
        }
        sub.setStatus(Submission.WAITING_REVIEW);
        sub.setForced(true);
        ws.getData().saveSubmissions();
        record(ws, sub.getTaskId(), user, TaskEvent.SUBMITTED, sub.getId() + " sent to a reviewer despite the AI check");
        return sub;
    }

    /**
     * The human review stage (workspace managers). Approving marks the task
     * COMPLETED; returning needs feedback so the submitter knows what to change.
     */
    public synchronized HumanReview reviewSubmission(User user, Workspace ws, String submissionId, boolean approve,
                                                     String feedback, String suggestions)
            throws UnauthorizedActionException, SubmissionNotFoundException, InvalidSubmissionException,
                   TaskNotFoundException {
        requireManager(user, ws, "review submitted work");
        FileManager data = ws.getData();
        Submission sub = data.findSubmission(submissionId);
        if (sub == null) throw new SubmissionNotFoundException(submissionId == null ? "(blank)" : submissionId);
        String fb = feedback == null ? "" : feedback.trim();
        String sg = suggestions == null ? "" : suggestions.trim();
        if (!approve && fb.isEmpty()) {
            throw new InvalidSubmissionException("Write feedback so the submitter knows what to change.");
        }
        if (fb.length() > Review.MAX_TEXT || sg.length() > Review.MAX_TEXT) {
            throw new InvalidSubmissionException("Feedback and suggestions can be at most " + Review.MAX_TEXT + " characters each.");
        }
        Task task = data.findTask(sub.getTaskId());
        if (task == null) throw new TaskNotFoundException(sub.getTaskId());
        requireTaskLeader(user, ws, task, "review work for this task");
        if (!sub.isWaitingForHuman()) {
            for (Review prior : data.getReviewsFor(sub.getId())) {
                if (prior instanceof HumanReview human && human.isPassed() == approve
                        && human.getReviewer().equals(user.getUsername())
                        && human.getFeedback().equals(fb) && human.getSuggestions().equals(sg)) {
                    return human;
                }
            }
            throw new InvalidSubmissionException("Submission " + sub.getId() + " is not waiting for a review.");
        }
        HumanReview review = new HumanReview(sub.getId(), user.getUsername(), now(), approve, fb, sg);
        try (FileManager.SaveBatch batch = data.beginSave()) {
            data.addReview(review);
            sub.setStatus(review.nextStatus());
            data.saveSubmissions();
            record(ws, task.getTaskId(), user, TaskEvent.REVIEWED, sub.getId() + (approve ? " approved" : " returned for changes"));
            if (approve && !task.isCompleted()) {
                data.toggleTask(task.getTaskId());
                data.rebuildDepartmentTasks();
                record(ws, task.getTaskId(), user, TaskEvent.COMPLETED, "work " + sub.getId() + " approved");
            }
            batch.commit();
        }
        return review;
    }

    /**
     * Work waiting for a human reviewer, oldest first: management sees every
     * department, a supervisor only the work of their own department.
     */
    public synchronized Submission[] reviewQueue(User user, Workspace ws) throws UnauthorizedActionException {
        requireManager(user, ws, "review submitted work");
        Submission[] all = ws.getData().getWaitingSubmissions();
        int n = 0;
        for (int i = 0; i < all.length; i++) if (canLeadTask(user, ws, ws.getData().findTask(all[i].getTaskId()))) n++;
        Submission[] out = new Submission[n];
        int k = 0;
        for (int i = 0; i < all.length; i++) if (canLeadTask(user, ws, ws.getData().findTask(all[i].getTaskId()))) out[k++] = all[i];
        return out;
    }

    /** Every attempt handed in for a task this person may see, oldest first. */
    public synchronized Submission[] submissionsFor(User user, Workspace ws, String taskId) throws TaskNotFoundException {
        requireVisible(user, ws, ws.getData().findTask(taskId), taskId);
        return ws.getData().getSubmissionsFor(taskId.trim());
    }

    public synchronized Submission findSubmission(Workspace ws, String submissionId) throws SubmissionNotFoundException {
        Submission sub = ws.getData().findSubmission(submissionId);
        if (sub == null) throw new SubmissionNotFoundException(submissionId == null ? "(blank)" : submissionId);
        return sub;
    }

    public synchronized Review[] reviewsOf(Workspace ws, String submissionId) {
        return ws.getData().getReviewsFor(submissionId);
    }

    /** The newest submission of a task, or null. */
    public synchronized Submission latestSubmission(Workspace ws, String taskId) {
        return ws.getData().latestSubmissionFor(taskId);
    }

    /**
     * Tasks the user can hand in work for: their own open tasks plus the
     * unassigned open ones of their department, most urgent first.
     */
    public synchronized Task[] submittableTasks(User user, Workspace ws) {
        Task[] all = ws.getData().getOpenTasksByDueDate();
        Task[] open = visibleTasks(user, ws, all, all.length);
        int n = 0;
        for (int i = 0; i < open.length; i++) {
            if (open[i].isAssignedTo(user.getUsername()) || open[i].getAssignee().isEmpty()) n++;
        }
        Task[] out = new Task[n];
        int k = 0;
        for (int i = 0; i < open.length; i++) {
            if (open[i].isAssignedTo(user.getUsername()) || open[i].getAssignee().isEmpty()) out[k++] = open[i];
        }
        return out;
    }

    // ---------------- review criteria ----------------

    /**
     * ALL or the name of an existing department, else InvalidSubmissionException.
     * Management may set any scope; a supervisor only their own department.
     */
    private String checkScope(User user, Workspace ws, String scope)
            throws InvalidSubmissionException, UnauthorizedActionException {
        String s = scope == null || scope.trim().isEmpty() ? ReviewCriteria.ALL : scope.trim();
        if (ReviewCriteria.ALL.equalsIgnoreCase(s)) {
            if (!ws.canAdminister(user)) throw new UnauthorizedActionException("Only management can set criteria for every department.");
            return ReviewCriteria.ALL;
        }
        Department d = ws.getData().resolveDepartment(s);
        if (d == null) throw new InvalidSubmissionException("There is no department called '" + s + "'.");
        if (!ws.canLeadDepartment(user, d.getRoutingKey())) {
            throw new UnauthorizedActionException("You can only set review criteria for your own department.");
        }
        return d.getName();
    }

    /** The saved criteria of the workspace (anyone who can open it). */
    public synchronized ReviewCriteria[] reviewCriteria(Workspace ws) {
        return ws.getData().getAllCriteria();
    }

    /**
     * Drafts review criteria from the manager's references and what MinitAI
     * knows about the company (managers). Only returned; saveReviewCriteria keeps it.
     *
     * @return { scope, criteria, aiSource, fallback message or null }
     */
    public String[] draftReviewCriteria(User user, Workspace ws, String scope, String references, String lang)
            throws UnauthorizedActionException, InvalidSubmissionException {
        String key;
        synchronized (this) {
            requireManager(user, ws, "set review criteria");
            key = checkScope(user, ws, scope);
            if (references != null && references.length() > ReviewCriteria.MAX_REFERENCES) {
                throw new InvalidSubmissionException("The references are too long (" + ReviewCriteria.MAX_REFERENCES
                        + " characters at most). Paste the most important rules.");
            }
        }
        String[] r = reviewer.inferCriteria(ws.getData(), ws, user, key, references, lang);
        return new String[] { key, r[0], r[1], r[2] };
    }

    /** Saves (or, with an empty checklist, removes) the criteria of one scope (managers). */
    public synchronized ReviewCriteria saveReviewCriteria(User user, Workspace ws, String scope, String references,
                                                          String criteria, String source)
            throws UnauthorizedActionException, InvalidSubmissionException {
        requireManager(user, ws, "set review criteria");
        String key = checkScope(user, ws, scope);
        String refs = references == null ? "" : references.trim();
        String list = criteria == null ? "" : criteria.trim();
        if (refs.length() > ReviewCriteria.MAX_REFERENCES) throw new InvalidSubmissionException("The references are too long.");
        if (list.length() > ReviewCriteria.MAX_CRITERIA) {
            throw new InvalidSubmissionException("The criteria are too long (" + ReviewCriteria.MAX_CRITERIA + " characters at most).");
        }
        if (list.isEmpty()) {
            ws.getData().removeCriteria(key);
            return null;
        }
        String src = IlmuAiService.SOURCE_LIVE.equals(source) || IlmuAiService.SOURCE_OFFLINE.equals(source) ? source : "MANUAL";
        ReviewCriteria c = new ReviewCriteria(key, refs, list, src, user.getUsername(), now());
        if (!ws.getData().putCriteria(c)) throw new InvalidSubmissionException("No room for more review criteria.");
        return c;
    }

    // ---------------- people, owners and task history ----------------

    /**
     * The people a task can be assigned to, as {username, fullName} pairs:
     * company members, or the sample team's
     * people (everyone named on a sample task or in the sample channel).
     */
    public synchronized String[][] peopleOf(Workspace ws) {
        if (ws instanceof TeamWorkspace) {
            Team team = ((TeamWorkspace) ws).getTeam();
            String[][] people = new String[team.getMemberCount()][];
            for (int i = 0; i < team.getMemberCount(); i++) {
                String u = team.getMembers()[i].getUsername();
                people[i] = new String[] { u, fullNameOf(u) };
            }
            return people;
        }
        if (ws instanceof PersonalWorkspace) { // only the owner works here
            String u = ((PersonalWorkspace) ws).getOwnerUsername();
            return new String[][] { { u, fullNameOf(u) } };
        }
        // sample team: collect usernames from tasks and channel authors (no duplicates)
        FileManager data = ws.getData();
        String[][] found = new String[50][];
        int n = 0;
        for (int i = 0; i < data.getTaskCount() && n < found.length; i++) {
            String u = data.getTasks()[i].getAssignee();
            if (!u.isEmpty() && personIndex(found, n, u) < 0) found[n++] = new String[] { u, displayNameIn(ws, u) };
        }
        Message[] posts = data.getChannelMessages(0, 5000);
        for (int i = 0; i < posts.length && n < found.length; i++) {
            String u = posts[i].getAuthorUsername();
            if (!"minitai".equals(u) && personIndex(found, n, u) < 0) found[n++] = new String[] { u, posts[i].getAuthorName() };
        }
        String[][] result = new String[n][];
        for (int i = 0; i < n; i++) result[i] = found[i];
        return result;
    }

    /**
     * May this person own a task of this department? In a company: people
     * who work in it, its supervisor, and management. The sample team has
     * no departments per person, so anyone there may.
     */
    public synchronized boolean canOwn(Workspace ws, String username, String departmentRef) {
        if (!(ws instanceof TeamWorkspace)) return true;
        TeamMember m = ((TeamWorkspace) ws).getTeam().findMember(username);
        Department d = ws.getData().resolveDepartment(departmentRef);
        return m != null && m.coversDepartment(d == null ? departmentRef : d.getRoutingKey());
    }

    /** The people who may own tasks of a department, as {username, fullName} pairs. */
    public synchronized String[][] peopleOfDepartment(Workspace ws, String departmentRef) {
        String[][] all = peopleOf(ws);
        int n = 0;
        for (int i = 0; i < all.length; i++) if (canOwn(ws, all[i][0], departmentRef)) n++;
        String[][] out = new String[n][];
        int k = 0;
        for (int i = 0; i < all.length; i++) if (canOwn(ws, all[i][0], departmentRef)) out[k++] = all[i];
        return out;
    }

    /** Display name of a department routing key ("" stays ""). */
    public synchronized String departmentName(Workspace ws, String routingKey) {
        Department d = ws.getData().resolveDepartment(routingKey);
        return d == null ? (routingKey == null ? "" : routingKey) : d.getName();
    }

    /** Full name of a username in a workspace: the account's name, else a channel author's name. */
    public synchronized String displayNameIn(Workspace ws, String username) {
        if (username == null || username.isEmpty()) return "";
        User u = fileManager.findUser(username);
        if (u != null) return u.getFullName();
        Message[] posts = ws.getData().getChannelMessages(0, 5000);
        for (int i = 0; i < posts.length; i++) {
            if (posts[i].getAuthorUsername().equalsIgnoreCase(username)) return posts[i].getAuthorName();
        }
        return username;
    }

    private static int personIndex(String[][] people, String username) {
        return personIndex(people, people.length, username);
    }

    private static int personIndex(String[][] people, int count, String username) {
        if (username == null) return -1;
        for (int i = 0; i < count; i++) {
            if (people[i][0].equalsIgnoreCase(username.trim())) return i;
        }
        return -1;
    }

    /**
     * Finds the person a piece of text refers to: "@username", the full name,
     * or the first name as a whole word (at least 3 letters). Null when nobody
     * matches or two people match the same first name.
     */
    public static String matchPerson(String[][] people, String text) {
        if (text == null || text.trim().isEmpty()) return null;
        String lower = " " + text.toLowerCase() + " ";
        for (int i = 0; i < people.length; i++) {
            if (lower.contains("@" + people[i][0].toLowerCase())) return people[i][0];
            if (people[i][0].equalsIgnoreCase(text.trim())) return people[i][0];
        }
        for (int i = 0; i < people.length; i++) {
            if (lower.contains(people[i][1].toLowerCase())) return people[i][0];
        }
        String match = null;
        for (int i = 0; i < people.length; i++) {
            String first = people[i][1].trim().split(" ")[0].toLowerCase();
            if (first.length() < 3) continue;
            if (containsWord(lower, first)) {
                if (match != null) return null; // two people share the name: let the human choose
                match = people[i][0];
            }
        }
        return match;
    }

    private static boolean containsWord(String text, String word) {
        int from = 0;
        while (true) {
            int at = text.indexOf(word, from);
            if (at < 0) return false;
            boolean start = at == 0 || !Character.isLetterOrDigit(text.charAt(at - 1));
            int end = at + word.length();
            boolean stop = end >= text.length() || !Character.isLetterOrDigit(text.charAt(end));
            if (start && stop) return true;
            from = at + 1;
        }
    }

    /** Writes one line to the workspace's task_history.txt. */
    private void record(Workspace ws, String taskId, User user, String action, String detail) {
        if (ws.getData().isReadOnly()) return;
        ws.getData().addEvent(new TaskEvent(now(), taskId, user.getUsername(), action, detail));
    }

    /** The change history of one task, oldest first. */
    public synchronized TaskEvent[] taskHistory(Workspace ws, String taskId) {
        return ws.getData().getHistoryFor(taskId == null ? "" : taskId.trim());
    }

    /** Open tasks assigned to this user, most urgent first. */
    public synchronized Task[] myOpenTasks(User user, Workspace ws) {
        Task[] open = ws.getData().getOpenTasksByDueDate();
        int n = 0;
        for (int i = 0; i < open.length; i++) {
            if (open[i].isAssignedTo(user.getUsername())) n++;
        }
        Task[] mine = new Task[n];
        int k = 0;
        for (int i = 0; i < open.length; i++) {
            if (open[i].isAssignedTo(user.getUsername())) mine[k++] = open[i];
        }
        return mine;
    }

    /**
     * The department a person works in (its routing key): "" for management,
     * outside companies and for a member nobody has placed yet.
     */
    public synchronized String homeDepartmentOf(Workspace ws, String username) {
        if (!(ws instanceof TeamWorkspace) || username == null) return "";
        TeamMember m = ((TeamWorkspace) ws).getTeam().findMember(username.trim());
        if (m == null || !m.getCompanyRole().needsDepartment()) return "";
        return m.getDepartment();
    }

    /** True for a supervisor or employee who has no department yet (they cannot own tasks). */
    public synchronized boolean isUnplaced(Workspace ws, String username) {
        if (!(ws instanceof TeamWorkspace) || username == null) return false;
        TeamMember m = ((TeamWorkspace) ws).getTeam().findMember(username.trim());
        return m != null && m.getCompanyRole().needsDepartment() && m.getDepartment().isEmpty();
    }

    /**
     * What this person should do next in this workspace, most important first
     * (at most 3). Counted from the live data with loops; the dashboard only
     * shows them. Guests get none.
     */
    public synchronized NextStep[] nextSteps(User user, Workspace ws) {
        NextStep[] steps = new NextStep[8];
        int n = 0;
        if (user == null || ws == null || ws.getData().isReadOnly()) return new NextStep[0];
        FileManager data = ws.getData();
        boolean team = ws instanceof TeamWorkspace;

        // management: people waiting for a department, or nobody invited yet
        if (team && ws.canAdminister(user)) {
            Team t = ((TeamWorkspace) ws).getTeam();
            int waiting = 0;
            StringBuilder names = new StringBuilder();
            for (int i = 0; i < t.getMemberCount(); i++) {
                TeamMember m = t.getMembers()[i];
                if (m.getCompanyRole().needsDepartment() && m.getDepartment().isEmpty()) {
                    if (waiting > 0) names.append(", ");
                    names.append(fullNameOf(m.getUsername()));
                    waiting++;
                }
            }
            if (waiting > 0) steps[n++] = new NextStep(NextStep.PLACE_MEMBERS, waiting, "", "", names.toString());
            if (t.getMemberCount() <= 1) steps[n++] = new NextStep(NextStep.INVITE_PEOPLE, 1, "", "", "");
        }

        // leaders: hand-ins to decide, then open tasks nobody owns (most urgent first)
        if (ws.canManage(user)) {
            if (team) {
                try {
                    int queue = reviewQueue(user, ws).length;
                    if (queue > 0) steps[n++] = new NextStep(NextStep.REVIEW_WORK, queue, "", "", "");
                } catch (UnauthorizedActionException e) {
                    // not a reviewer here: no review step
                }
            }
            Task[] open = data.getOpenTasksByDueDate();
            int free = 0;
            Task first = null;
            for (int i = 0; i < open.length; i++) {
                if (open[i].getAssignee().isEmpty() && canLeadTask(user, ws, open[i])) {
                    if (first == null) first = open[i];
                    free++;
                }
            }
            if (team && free > 0) steps[n++] = new NextStep(NextStep.PICK_OWNERS, free, first.getTaskId(), first.getTitle(), "");
            if (data.getMeetingCount() == 0) steps[n++] = new NextStep(NextStep.FIRST_MEETING, 0, "", "", "");
        } else if (team && isUnplaced(ws, user.getUsername())) {
            // employees: their own tasks are already listed under "Needs your action"
            steps[n++] = new NextStep(NextStep.WAIT_FOR_PLACE, 0, "", "", "");
        }
        int keep = n < 3 ? n : 3;
        NextStep[] out = new NextStep[keep];
        for (int i = 0; i < keep; i++) out[i] = steps[i];
        return out;
    }

    /**
     * Sets or clears a task's owner. Managers may assign anyone in the
     * workspace; a member may take an unassigned task for themselves or hand
     * back their own task.
     *
     * @param assignee a username of this workspace, or "" to unassign
     */
    public synchronized Task assignTask(User user, Workspace ws, String taskId, String assignee)
            throws UnauthorizedActionException, TaskNotFoundException, InvalidMeetingException {
        requireEditor(user, ws);
        Task task = requireVisible(user, ws, ws.getData().findTask(taskId), taskId);
        String target = assignee == null ? "" : assignee.trim();
        if (!target.isEmpty() && personIndex(peopleOf(ws), target) < 0) {
            throw new InvalidMeetingException("'" + target + "' is not a member of " + ws.getName() + ".");
        }
        if (!target.isEmpty() && !canOwn(ws, target, departmentKeyOf(ws, task))) {
            // The task follows its owner: an employee only sees their own department,
            // so the task moves to the department of the person it is given to.
            if (isUnplaced(ws, target)) {
                throw new InvalidMeetingException(displayNameIn(ws, target) + " has no department yet. "
                        + "Place them in a department on the Company page first.");
            }
            String home = homeDepartmentOf(ws, target);
            try {
                task = moveTask(user, ws, taskId, home);
            } catch (DepartmentCapacityExceededException e) {
                throw new InvalidMeetingException(e.getMessage() + " " + displayNameIn(ws, target)
                        + " works there, so the task cannot move to them now.");
            } catch (minitai.exception.DepartmentNotFoundException e) {
                throw new InvalidMeetingException(displayNameIn(ws, target) + " works in a department that no longer exists.");
            }
        }
        if (!canLeadTask(user, ws, task)) {
            boolean takeFree = task.getAssignee().isEmpty() && target.equalsIgnoreCase(user.getUsername());
            boolean giveBack = task.isAssignedTo(user.getUsername()) && target.isEmpty();
            if (!takeFree && !giveBack) {
                throw new UnauthorizedActionException("Members can only take an unassigned task for themselves "
                        + "or give back their own task. Ask a team manager to reassign it.");
            }
        }
        if (task.getAssignee().equalsIgnoreCase(target)) return task; // nothing changes
        task.setAssignee(target);
        ws.getData().saveTasks();
        record(ws, task.getTaskId(), user, TaskEvent.ASSIGNED, target.isEmpty() ? "unassigned" : "to " + displayNameIn(ws, target));
        return task;
    }

    /**
     * Corrects a saved task: title, due date and how-to notes (managers only).
     * Blank arguments keep the current value; the change is written to the
     * task history.
     */
    public synchronized Task updateTask(User user, Workspace ws, String taskId, String title, String dueDate,
                                        String notes)
            throws UnauthorizedActionException, TaskNotFoundException, InvalidMeetingException {
        requireManager(user, ws, "edit tasks");
        FileManager data = ws.getData();
        Task task = requireVisible(user, ws, data.findTask(taskId), taskId);
        requireTaskLeader(user, ws, task, "edit this task");
        StringBuilder changed = new StringBuilder();
        if (title != null && !title.trim().isEmpty() && !title.trim().equals(task.getTitle())) {
            if (title.contains("|")) throw new InvalidMeetingException("A task title cannot contain '|'.");
            if (title.trim().length() > 150) throw new InvalidMeetingException("A task title can be at most 150 characters.");
            task.setTitle(title.trim());
            changed.append("title");
        }
        if (dueDate != null && !dueDate.trim().isEmpty() && !dueDate.trim().equals(task.getDueDate())) {
            if (Task.parseDate(dueDate) == null) throw new InvalidMeetingException("The due date must be a real date (yyyy-MM-dd).");
            String old = task.getDueDate();
            task.setDueDate(dueDate.trim());
            if (changed.length() > 0) changed.append(", ");
            changed.append("due date ").append(old).append(" -> ").append(dueDate.trim());
        }
        if (notes != null && !notes.equals(task.getNotes())) {
            task.setNotes(notes);
            if (changed.length() > 0) changed.append(", ");
            changed.append("notes");
        }
        if (changed.length() == 0) return task;
        data.saveTasks();
        record(ws, task.getTaskId(), user, TaskEvent.EDITED, changed.toString());
        return task;
    }

    /** True when a meeting with this title (case-insensitive) is already saved in the workspace. */
    public synchronized boolean meetingTitleTaken(Workspace ws, String title) {
        return title != null && !title.trim().isEmpty() && ws.getData().meetingTitleExists(title.trim());
    }

    /**
     * Moves an existing task to another department (managers only). Refused
     * when the target department is already full of pending tasks.
     */
    public synchronized Task moveTask(User user, Workspace ws, String taskId, String department)
            throws UnauthorizedActionException, TaskNotFoundException, DepartmentCapacityExceededException,
                   minitai.exception.DepartmentNotFoundException {
        requireManager(user, ws, "move tasks");
        FileManager data = ws.getData();
        Task task = requireVisible(user, ws, data.findTask(taskId), taskId);
        requireTaskLeader(user, ws, task, "move this task");
        Department target = data.resolveDepartment(department);
        if (target == null) throw new minitai.exception.DepartmentNotFoundException(department == null ? "" : department);
        if (!ws.canLeadDepartment(user, target.getRoutingKey())) {
            throw new UnauthorizedActionException("Only management can move a task into " + target.getName() + ".");
        }
        if (target.getName().equals(task.getDepartmentName())) return task;
        data.rebuildDepartmentTasks();
        if (!task.isCompleted() && target.isFull()) {
            throw new DepartmentCapacityExceededException(target.getName(), Department.CAPACITY);
        }
        String from = task.getDepartmentName();
        Task moved = data.moveTask(task.getTaskId(), target.getName());
        record(ws, moved.getTaskId(), user, TaskEvent.MOVED, "from " + from + " to " + target.getName());
        return moved;
    }

    // ---------------- reports ----------------

    /** Shared meeting metadata remains visible; full text follows the task departments. */
    public static Meeting visibleMeeting(User user, Workspace ws, Meeting meeting) {
        if (user == null || ws == null || ws.canSeeDepartment(user, "")) return meeting;
        String[] scope = meeting.getDepartmentScope().split(";");
        boolean allowed = !meeting.getDepartmentScope().isEmpty();
        for (String department : scope) if (!ws.canSeeDepartment(user, department)) allowed = false;
        if (allowed) return meeting;
        return new Meeting(meeting.getMeetingId(), meeting.getTitle(), meeting.getDate(), "", "", "");
    }

    /** Searches only the meeting fields that the caller can read. */
    public synchronized Meeting[] searchMeetings(User user, Workspace ws, String keyword) {
        FileManager data = ws.getData();
        String query = keyword == null ? "" : keyword.trim().toLowerCase();
        Meeting[] results = new Meeting[data.getMeetingCount()];
        int count = 0;
        for (int i = data.getMeetingCount() - 1; i >= 0; i--) {
            Meeting view = visibleMeeting(user, ws, data.getMeetings()[i]);
            if (FileManager.matchesMeeting(view, query)) results[count++] = view;
        }
        Meeting[] matches = new Meeting[count];
        System.arraycopy(results, 0, matches, 0, count);
        return matches;
    }

    /** Saves reports/meeting_<id>.txt for one meeting. */
    public synchronized Report exportMeetingReport(User user, Workspace ws, String meetingId)
            throws MeetingNotFoundException, IOException {
        FileManager data = ws.getData();
        Meeting meeting = data.findMeeting(meetingId);
        if (meeting == null) throw new MeetingNotFoundException(meetingId);
        Task[] tasks = data.getTasksForMeeting(meetingId);
        return reportGenerator.writeMeetingReport(visibleMeeting(user, ws, meeting),
                visibleTasks(user, ws, tasks, tasks.length), user.getFullName(), ws.getName(),
                ws.getReportPrefix(), user.isGuest());
    }

    /** Saves reports/summary_<timestamp>.txt with statistics for every department. */
    public synchronized Report exportSummaryReport(User user, Workspace ws) throws IOException {
        FileManager data = ws.getData();
        data.rebuildDepartmentTasks();
        Department[] departments = new Department[data.getDepartmentCount()];
        int count = 0;
        for (int i = 0; i < data.getDepartmentCount(); i++) {
            Department department = data.getDepartments()[i];
            if (ws.canSeeDepartment(user, department.getRoutingKey())) departments[count++] = department;
        }
        Task[] tasks = visibleTasks(user, ws, data.getTasks(), data.getTaskCount());
        return reportGenerator.writeSummaryReport(departments, count, tasks, tasks.length, data.getMeetingCount(),
                user.getFullName(), ws.getName(), ws.getReportPrefix(), user.isGuest(), insights(user, ws).toText());
    }

    // ---------------- share, insights, capacity ----------------

    /** WhatsApp / e-mail ready follow-up text for one meeting (optionally one department). */
    public synchronized String shareText(User user, Workspace ws, String meetingId, String department, String lang)
            throws MeetingNotFoundException {
        FileManager data = ws.getData();
        Meeting meeting = data.findMeeting(meetingId);
        if (meeting == null) throw new MeetingNotFoundException(meetingId == null ? "(blank)" : meetingId);
        String dept = null;
        if (department != null && !department.trim().isEmpty()) {
            Department d = data.resolveDepartment(department);
            dept = d == null ? department.trim() : d.getName();
        }
        Task[] tasks = data.getTasksForMeeting(meetingId);
        return FollowUpMessageBuilder.build(visibleMeeting(user, ws, meeting), visibleTasks(user, ws, tasks, tasks.length),
                data.getDepartments(), data.getDepartmentCount(), dept, lang, peopleOf(ws));
    }

    /** Posts the follow-up text to the team channel. */
    public synchronized Message shareToChannel(User user, Workspace ws, String meetingId, String department,
                                               String lang)
            throws MeetingNotFoundException, UnauthorizedActionException, InvalidMessageException {
        String text = shareText(user, ws, meetingId, department, lang);
        if (text.length() > Message.MAX_LENGTH) text = text.substring(0, Message.MAX_LENGTH - 1) + "…";
        return postChannelMessage(user, ws, text);
    }

    /** Productivity numbers of the whole workspace (every department). */
    public synchronized InsightsReport insights(Workspace ws) {
        String[][] people = peopleOf(ws);
        return ProductivityAnalyzer.analyze(ws.getData(), people);
    }

    /**
     * Productivity numbers this person may see: management the whole company,
     * a supervisor or employee only their department and its people.
     */
    public synchronized InsightsReport insights(User user, Workspace ws) {
        FileManager data = ws.getData();
        if (ws.departmentOf(user).isEmpty() && ws.canSeeDepartment(user, "")) return insights(ws);
        Task[] tasks = visibleTasks(user, ws, data.getTasks(), data.getTaskCount());
        int n = 0;
        for (int d = 0; d < data.getDepartmentCount(); d++) {
            if (ws.canSeeDepartment(user, data.getDepartments()[d].getRoutingKey())) n++;
        }
        String[] names = new String[n];
        int k = 0;
        for (int d = 0; d < data.getDepartmentCount(); d++) {
            Department dep = data.getDepartments()[d];
            if (ws.canSeeDepartment(user, dep.getRoutingKey())) names[k++] = dep.getName();
        }
        String[][] people = peopleOfDepartment(ws, ws.departmentOf(user));
        return ProductivityAnalyzer.analyze(data, people, tasks, tasks.length, names);
    }

    /** Projected department load for a meeting on the review screen (managers only). */
    public synchronized CapacityCheck capacityCheck(User user, Workspace ws, String[] incomingDepts, int incomingCount,
                                                    String[] closingIds, int closingCount)
            throws UnauthorizedActionException {
        requireManager(user, ws, "check department capacity");
        return CapacityAdvisor.check(user, ws, ws.getData(), incomingDepts, incomingCount, closingIds, closingCount);
    }

    /** Tasks that could make room in a full department, lowest priority first. */
    public synchronized Task[] makeRoomCandidates(Workspace ws, String department) {
        Department d = ws.getData().resolveDepartment(department);
        return CapacityAdvisor.makeRoomCandidates(ws.getData(), d == null ? department : d.getName());
    }

    /**
     * AI-worded advice for one department that would go over capacity
     * (returns {advice, aiSource, fallbackMessage-or-null}).
     */
    public String[] capacityAdvice(User user, Workspace ws, String department, String[] incomingDepts,
                                   String[] incomingTitles, int incomingCount, String[] closingIds, int closingCount)
            throws UnauthorizedActionException {
        CapacityCheck check;
        String dept;
        synchronized (this) {
            check = capacityCheck(user, ws, incomingDepts, incomingDepts.length, closingIds, closingCount);
            Department d = ws.getData().resolveDepartment(department);
            if (d == null || !ws.canLeadDepartment(user, d.getRoutingKey())) {
                throw new UnauthorizedActionException("Choose a department you lead.");
            }
            dept = d.getName();
        }
        // the AI call runs outside the lock so other requests are not blocked
        return capacityAdvisor.advise(ws.getData(), check, dept, incomingTitles, incomingCount);
    }

    // =====================================================================
    //  Lambtae, the in-app assistant
    // =====================================================================

    /**
     * Answers one question with Lambtae. The workspace snapshot is taken inside
     * the lock; the AI call runs outside it. The person's question and the
     * answer are saved to their private chat (not for guests, whose sample data
     * is shared).
     */
    public AssistantReply askAssistant(User user, Workspace ws, String question, String page, String quote,
                                       String section, String lang) throws InvalidQuestionException {
        String q = AssistantAgent.validate(question);
        String hl = quote == null ? "" : quote.trim();
        AssistantReply reply;
        if (hl.isEmpty() && MeetingAssistant.isMeetingQuestion(q)) {
            // "what was said / decided in a meeting": answered from the transcripts with exact quotes
            reply = meetingReply(ask(user, ws, q, lang));
        } else {
            reply = workspaceReply(user, ws, q, hl, page, section, lang);
        }
        if (!user.isGuest() && !ws.getData().isReadOnly()) {
            synchronized (this) {
                String stamp = now();
                String asked = hl.isEmpty() ? q : "\"" + (hl.length() > 200 ? hl.substring(0, 200) + "..." : hl) + "\" " + q;
                ws.getData().addChatTurn(new ChatTurn(user.getUsername(), ChatTurn.USER, stamp, asked, "", ""));
                ws.getData().addChatTurn(new ChatTurn(user.getUsername(), ChatTurn.ASSISTANT, stamp, reply.getText(),
                        reply.linksText(), reply.getMethod()));
            }
        }
        return reply;
    }

    /**
     * Turns a meeting answer (MeetingAssistant) into a Lambtae reply: the
     * text, the meetings and tasks it cites, and the transcript lines it
     * quotes (the cited ones first).
     */
    private AssistantReply meetingReply(AskResult r) {
        boolean live = r.getFallbackMessage() == null;
        AssistantReply reply = new AssistantReply(r.getAnswer(), live ? AssistantReply.METHOD_AI : AssistantReply.METHOD_RULES);
        if (live) reply.setModel(assistantAgent.modelName());
        if (!live) reply.setFallbackMessage(r.getFallbackMessage());
        for (int i = 0; i < r.getSourceCount(); i++) {
            if (r.isSourceCited(i)) reply.addCite(r.getSourceId(i), r.getSourceTitle(i));
        }
        for (int pass = 0; pass < 2; pass++) {             // cited lines, then the other matches
            for (int i = 0; i < r.getQuoteCount(); i++) {
                if (r.getQuote(i).isCited() == (pass == 0)) reply.addQuote(r.getQuote(i));
            }
        }
        if (reply.getCiteCount() == 0) {
            for (int i = 0; i < r.getSourceCount() && i < 3; i++) reply.addCite(r.getSourceId(i), r.getSourceTitle(i));
        }
        return reply;
    }

    /** Lambtae's normal answer from a snapshot of the workspace (tasks, people, insights). */
    private AssistantReply workspaceReply(User user, Workspace ws, String q, String hl, String page, String section,
                                          String lang) {
        AssistantContext ctx;
        synchronized (this) {
            FileManager data = ws.getData();
            ChatTurn[] past = user.isGuest() ? new ChatTurn[0]
                    : data.getChatFor(user.getUsername(), AssistantAgent.MAX_CONTEXT);
            ctx = new AssistantContext(user, ws, data, peopleOf(ws), insights(user, ws),
                    MeetingAssistant.relatedRecords(user, ws, data, hl + " " + q, 2, 6), past, page, lang);
        }
        return assistantAgent.answer(ctx, q, hl, section);
    }

    /** The person's own chat with Lambtae in this workspace, oldest first (empty for guests). */
    public synchronized ChatTurn[] assistantHistory(User user, Workspace ws) {
        if (user.isGuest()) return new ChatTurn[0];
        return ws.getData().getChatFor(user.getUsername(), FileManager.CHAT_KEEP_PER_USER);
    }

    /** Deletes the person's chat with Lambtae in this workspace; returns how many lines went. */
    public synchronized int clearAssistant(User user, Workspace ws) {
        if (user.isGuest()) return 0;
        return ws.getData().clearChatFor(user.getUsername());
    }

    /** Runs an action that needs no new value (complete, assign, remind, reopen). */
    public synchronized Task runAssistantAction(User user, Workspace ws, String type, String taskId, String person,
                                                String lang)
            throws InvalidActionException, UnauthorizedActionException, TaskNotFoundException,
                   DepartmentCapacityExceededException, InvalidMeetingException, InvalidMessageException,
                   minitai.exception.DepartmentNotFoundException {
        return runAssistantAction(user, ws, type, taskId, person, "", "", lang);
    }

    /**
     * Runs an action Lambtae proposed, after the person confirmed it. Everything
     * is checked again on the live data with the normal permission rules (each
     * action calls the same method the GUI uses), so an old or edited proposal
     * can never do more than the person may do.
     *
     * @param type  complete, assign, remind, rename, due, move, reopen, comment or plan
     *              (share only opens a dialog in the GUI)
     * @param value the new title, due date, department, comment text or meeting title
     * @param when  date and optional time of a planned meeting ("yyyy-MM-dd HH:mm")
     * @return the task the action was about, or null for a planned meeting
     */
    public synchronized Task runAssistantAction(User user, Workspace ws, String type, String taskId, String person,
                                                String value, String when, String lang)
            throws InvalidActionException, UnauthorizedActionException, TaskNotFoundException,
                   DepartmentCapacityExceededException, InvalidMeetingException, InvalidMessageException,
                   minitai.exception.DepartmentNotFoundException {
        requireEditor(user, ws);
        String kind = type == null ? "" : type.trim().toLowerCase();
        String v = value == null ? "" : value.trim();
        if (AssistantReply.PLAN.equals(kind)) {
            String[] at = AssistantAgent.splitWhen(when, Task.today().toString());
            if (at == null) throw new InvalidActionException("Pick a real date, today or later, for the meeting.");
            planMeeting(user, ws, v, at[0], at[1], "", "", "");
            return null;
        }
        Task task = ws.getData().findTask(taskId);
        if (task == null) throw new TaskNotFoundException(taskId == null ? "(blank)" : taskId);
        if (AssistantReply.COMMENT.equals(kind)) {
            addTaskComment(user, ws, task.getTaskId(), v);
            return task;
        }
        if (AssistantReply.RENAME.equals(kind)) {
            if (v.isEmpty()) throw new InvalidActionException("The new title is empty.");
            return updateTask(user, ws, task.getTaskId(), v, null, null);
        }
        if (AssistantReply.DUE.equals(kind)) {
            if (Task.parseDate(v) == null) throw new InvalidMeetingException("The due date must be a real date (yyyy-MM-dd).");
            return updateTask(user, ws, task.getTaskId(), null, v, null);
        }
        if (AssistantReply.MOVE.equals(kind)) {
            return moveTask(user, ws, task.getTaskId(), v);
        }
        if (AssistantReply.REOPEN.equals(kind)) {
            if (!task.isCompleted()) throw new InvalidActionException(task.getTaskId() + " is already open.");
            return toggleTask(user, ws, task.getTaskId());
        }
        if (task.isCompleted()) {
            throw new InvalidActionException(task.getTaskId() + " is already done, so there is nothing to do.");
        }
        if (AssistantReply.COMPLETE.equals(kind)) {
            return toggleTask(user, ws, task.getTaskId());
        }
        if (AssistantReply.ASSIGN.equals(kind)) {
            String[][] people = peopleOf(ws);
            String target = AssistantAgent.NAME.equalsIgnoreCase(person) ? "" : person;
            int p = personIndex(people, target);
            if (p < 0) throw new InvalidActionException("'" + person + "' is not a member of " + ws.getName() + ".");
            return assignTask(user, ws, task.getTaskId(), people[p][0]);
        }
        if (AssistantReply.REMIND.equals(kind)) {
            if (!ws.hasChannel()) {
                throw new InvalidActionException("Reminders are posted in a team channel, and " + ws.getName() + " has none.");
            }
            String owner = task.getAssignee();
            if (owner.isEmpty()) throw new InvalidActionException(task.getTaskId() + " has no owner to remind yet.");
            if (owner.equalsIgnoreCase(user.getUsername())) {
                throw new InvalidActionException(task.getTaskId() + " is your own task.");
            }
            postChannelMessage(user, ws, AssistantAgent.reminderText(owner, user.getFullName(), task.getTaskId(),
                    task.getTitle(), task.getDueDate(), task.getDaysLeft(), lang));
            return task;
        }
        throw new InvalidActionException("Unknown action '" + type + "'. Lambtae cannot run that.");
    }
}
