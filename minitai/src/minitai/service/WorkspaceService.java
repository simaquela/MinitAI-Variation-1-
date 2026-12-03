package minitai.service;

import java.io.IOException;

import minitai.exception.DepartmentCapacityExceededException;
import minitai.exception.DuplicateMeetingException;
import minitai.exception.InvalidCredentialsException;
import minitai.exception.InvalidMeetingException;
import minitai.exception.InvalidRegistrationException;
import minitai.exception.InvalidTranscriptException;
import minitai.exception.MeetingNotFoundException;
import minitai.exception.TaskNotFoundException;
import minitai.exception.UnauthorizedActionException;
import minitai.model.Department;
import minitai.model.DepartmentLead;
import minitai.model.GuestUser;
import minitai.model.Meeting;
import minitai.model.MeetingHost;
import minitai.model.Report;
import minitai.model.Task;
import minitai.model.User;
import minitai.storage.FileManager;

/**
 * All MinitAI business rules in one place, shared by the web GUI
 * (AppServer REST API) and the Scanner console menu (ConsoleMenu):
 * login / registration, role permissions, meeting analysis and commit,
 * task status changes, deletion, and report export.
 *
 * Methods that change data are synchronized because the console menu and
 * the HTTP server can run at the same time.
 */
public class WorkspaceService {

    private final FileManager fileManager;      // real workspace (users.txt, meetings.txt, tasks.txt …)
    private final FileManager demoFileManager;  // read-only sample workspace (demo/*.txt) for guests
    private final GuestUser guestUser = new GuestUser();
    private final IlmuAiService aiService;
    private final ReportGenerator reportGenerator;

    public WorkspaceService(FileManager fileManager, FileManager demoFileManager,
                            IlmuAiService aiService, ReportGenerator reportGenerator) {
        this.fileManager = fileManager;
        this.demoFileManager = demoFileManager;
        this.aiService = aiService;
        this.reportGenerator = reportGenerator;
    }

    public FileManager getFileManager() { return fileManager; }

    /** Guests see the read-only sample workspace; everyone else sees the real data (polymorphic isGuest()). */
    public FileManager dataFor(User user) {
        return user != null && user.isGuest() ? demoFileManager : fileManager;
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

    /** Validates and stores a new account in users.txt. */
    public synchronized User register(String username, String password, String fullName, String role)
            throws InvalidRegistrationException {
        if (username == null || username.trim().isEmpty() || password == null || password.trim().isEmpty()) {
            throw new InvalidRegistrationException("Username and password are required.");
        }
        if (password.trim().length() < 6) {
            throw new InvalidRegistrationException("Password must be at least 6 characters.");
        }
        if (username.contains("|") || username.contains(" ") || (fullName != null && fullName.contains("|"))) {
            throw new InvalidRegistrationException("Username cannot contain spaces or '|'; full name cannot contain '|'.");
        }
        if (role == null || !(MeetingHost.ROLE.equals(role.trim()) || DepartmentLead.ROLE.equals(role.trim()))) {
            throw new InvalidRegistrationException("Role must be '" + MeetingHost.ROLE + "' or '" + DepartmentLead.ROLE + "'.");
        }
        if (GuestUser.USERNAME.equalsIgnoreCase(username.trim())) {
            throw new InvalidRegistrationException("The username 'guest' is reserved for guest mode.");
        }
        String name = (fullName == null || fullName.trim().isEmpty()) ? username.trim() : fullName.trim();
        User user = fileManager.register(username.trim(), password, name, role.trim());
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

    /** Business rule: only roles that can manage meetings may continue (polymorphic check). */
    /** Business rule: only roles that can edit tasks (not a Guest) may change task status. */
    public static void requireEditor(User user) throws UnauthorizedActionException {
        if (!user.canEditTasks()) {
            throw new UnauthorizedActionException("A " + user.getRole() + " can only view the sample data. Log in to change tasks.");
        }
    }

    public static void requireManager(User user, String action) throws UnauthorizedActionException {
        if (!user.canManageMeetings()) {
            throw new UnauthorizedActionException("A " + user.getRole() + " cannot " + action
                    + ". Ask a " + MeetingHost.ROLE + ".");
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
    public AnalyzeResult analyze(User user, String transcript, String title, String[] participants,
                                 String minutesLanguage) throws UnauthorizedActionException, InvalidTranscriptException {
        requireManager(user, "create meetings");
        validateTranscript(transcript);
        return aiService.analyzeTranscript(transcript, title, participants, minutesLanguage, departmentMapping());
    }

    /** routingKey -> display name pairs, so AI output uses renamed department labels. */
    public synchronized String[][] departmentMapping() {
        int n = fileManager.getDepartmentCount();
        String[][] mapping = new String[n][];
        for (int i = 0; i < n; i++) {
            Department d = fileManager.getDepartments()[i];
            mapping[i] = new String[] { d.getRoutingKey(), d.getName() };
        }
        return mapping;
    }

    /** Maps a department reference (routing key or display name) to its live display name. */
    public synchronized String resolveLiveDepartment(String reference) {
        if (reference == null || reference.trim().isEmpty()) return "Operations";
        Department dept = fileManager.resolveDepartment(reference);
        if (dept != null) return dept.getName();
        Department byKey = fileManager.findDepartmentByKey(IlmuAiService.normalizeDepartment(reference));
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
    public synchronized Meeting commitMeeting(User user, String title, String date, String transcript,
                                              String formalMinutes, String participantsLine,
                                              Task[] drafts, int draftCount)
            throws UnauthorizedActionException, InvalidMeetingException,
                   DuplicateMeetingException, DepartmentCapacityExceededException {
        requireManager(user, "commit meetings");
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
        if (usable == 0) {
            throw new InvalidMeetingException("At least one reviewed task is required before commit.");
        }
        if (fileManager.meetingTitleExists(title.trim())) {
            throw new DuplicateMeetingException(title.trim());
        }

        // capacity pre-check: existing pending tasks + incoming tasks per department
        fileManager.rebuildDepartmentTasks();
        Department[] departments = fileManager.getDepartments();
        int[] incoming = new int[fileManager.getDepartmentCount()];
        for (int i = 0; i < draftCount; i++) {
            if (drafts[i] == null) continue;
            String live = resolveLiveDepartment(drafts[i].getDepartmentName());
            drafts[i].setDepartmentName(live);
            for (int d = 0; d < fileManager.getDepartmentCount(); d++) {
                if (departments[d].getName().equals(live)) {
                    incoming[d]++;
                    if (departments[d].getPendingCount() + incoming[d] > Department.CAPACITY) {
                        throw new DepartmentCapacityExceededException(live, Department.CAPACITY);
                    }
                }
            }
        }

        String meetingId = fileManager.nextMeetingId();
        Meeting meeting = new Meeting(meetingId, title.trim(), date.trim(),
                transcript == null ? "" : transcript, formalMinutes.trim(),
                participantsLine == null ? "" : participantsLine);
        fileManager.addMeeting(meeting);

        for (int i = 0; i < draftCount; i++) {
            Task d = drafts[i];
            if (d == null || d.getTitle() == null || d.getTitle().trim().isEmpty()) continue;
            int days = d.getDeadlineDays() < 1 ? 5 : d.getDeadlineDays();
            Task saved = Task.fromType(d.getTaskType(), fileManager.nextTaskId(), d.getTitle().trim(),
                    d.getDescription() == null ? "" : d.getDescription(), d.getDepartmentName(),
                    meetingId, days, "PENDING", d.getNotes());
            fileManager.addTask(saved);
        }
        fileManager.rebuildDepartmentTasks();
        return meeting;
    }

    // ---------------- tasks ----------------

    /**
     * Marks a task COMPLETED, or re-opens it as PENDING. Re-opening is refused
     * when the department already has its maximum of pending tasks.
     */
    public synchronized Task toggleTask(User user, String taskId)
            throws TaskNotFoundException, DepartmentCapacityExceededException, UnauthorizedActionException {
        requireEditor(user);
        Task task = fileManager.findTask(taskId);
        if (task == null) throw new TaskNotFoundException(taskId);
        if ("COMPLETED".equals(task.getStatus())) {
            fileManager.rebuildDepartmentTasks();
            Department dept = fileManager.resolveDepartment(task.getDepartmentName());
            if (dept != null && dept.isFull()) {
                throw new DepartmentCapacityExceededException(dept.getName(), Department.CAPACITY);
            }
        }
        Task toggled = fileManager.toggleTask(task.getTaskId());
        fileManager.rebuildDepartmentTasks();
        return toggled;
    }

    /** Deletes a task (Meeting Host only). */
    public synchronized void deleteTask(User user, String taskId)
            throws UnauthorizedActionException, TaskNotFoundException {
        requireManager(user, "delete tasks");
        fileManager.deleteTask(taskId == null ? "" : taskId.trim());
        fileManager.rebuildDepartmentTasks();
    }

    /** Renames a department's display name (Meeting Host only). */
    public synchronized Department renameDepartment(User user, String routingKey, String newName)
            throws UnauthorizedActionException, minitai.exception.DepartmentNotFoundException,
                   minitai.exception.InvalidDepartmentNameException {
        requireManager(user, "rename departments");
        return fileManager.renameDepartment(routingKey, newName);
    }

    // ---------------- reports ----------------

    /** Saves reports/meeting_<id>.txt for one meeting. */
    public synchronized Report exportMeetingReport(User user, String meetingId)
            throws MeetingNotFoundException, IOException {
        FileManager data = dataFor(user);
        Meeting meeting = data.findMeeting(meetingId);
        if (meeting == null) throw new MeetingNotFoundException(meetingId);
        return reportGenerator.writeMeetingReport(meeting,
                data.getTasksForMeeting(meeting.getMeetingId()), user.getFullName(), user.isGuest());
    }

    /** Saves reports/summary_<timestamp>.txt with statistics for every department. */
    public synchronized Report exportSummaryReport(User user) throws IOException {
        FileManager data = dataFor(user);
        data.rebuildDepartmentTasks();
        return reportGenerator.writeSummaryReport(data.getDepartments(), data.getDepartmentCount(),
                data.getTasks(), data.getTaskCount(), data.getMeetingCount(),
                user.getFullName(), user.isGuest());
    }
}
