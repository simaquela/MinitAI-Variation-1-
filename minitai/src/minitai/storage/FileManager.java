package minitai.storage;

import java.nio.charset.StandardCharsets;
import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.HexFormat;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;

import minitai.exception.WorkspaceSaveException;
import minitai.model.AIReview;
import minitai.model.ChatTurn;
import minitai.model.HumanReview;
import minitai.model.Review;
import minitai.model.ReviewCriteria;
import minitai.model.Submission;
import minitai.model.Department;
import minitai.model.Meeting;
import minitai.model.Message;
import minitai.model.Task;
import minitai.model.TaskComment;
import minitai.model.TaskEvent;
import minitai.model.UpcomingMeeting;
import minitai.model.User;

/**
 * Text-file persistence for MinitAI.
 * Records are pipe (|) delimited; newlines are escaped to \n and
 * literal pipes to / so multi-line transcripts never corrupt records.
 * All entities live in plain arrays with counter variables — no
 * collection framework classes from java.util are used anywhere.
 */
public class FileManager {

    public static final String USERS_FILE = "users.txt";
    private static final SecureRandom PASSWORD_RANDOM = new SecureRandom();
    private static final HexFormat PASSWORD_HEX = HexFormat.of();
    public static final String DEPARTMENTS_FILE = "departments.txt";
    static final String COMMIT_RECEIPTS_FILE = "meeting_commits.txt";
    public static final String MEETINGS_FILE = "meetings.txt";
    public static final String TASKS_FILE = "tasks.txt";
    public static final String MESSAGES_FILE = "messages.txt";
    public static final String HISTORY_FILE = "task_history.txt";
    public static final String CHAT_FILE = "assistant_chat.txt";
    public static final String UPCOMING_FILE = "upcoming_meetings.txt";
    private static final int MAX_UPCOMING = 200;
    public static final String SUBMISSIONS_FILE = "submissions.txt";
    public static final String REVIEWS_FILE = "reviews.txt";
    public static final String CRITERIA_FILE = "review_criteria.txt";
    private static final int MAX_SUBMISSIONS = 1000;
    private static final int MAX_REVIEWS = 2000;
    private static final int MAX_CRITERIA = 20;

    // ---- capacity-bounded arrays ----
    private static final int MAX_MESSAGES = 5000;
    private static final int MAX_EVENTS = 5000;
    private static final int MAX_CHAT = 4000;
    /** Lines of the assistant chat kept per person (older ones are dropped). */
    public static final int CHAT_KEEP_PER_USER = 40;
    private static final int MAX_USERS = 100;
    private static final int MAX_DEPARTMENTS = 20;
    private static final int MAX_MEETINGS = 500;
    private static final int MAX_TASKS = 2000;

    private User[] users = new User[MAX_USERS];
    private int userCount = 0;

    private Department[] departments = new Department[MAX_DEPARTMENTS];
    private int departmentCount = 0;

    private Meeting[] meetings = new Meeting[MAX_MEETINGS];
    private int meetingCount = 0;

    private Task[] tasks = new Task[MAX_TASKS];
    private int taskCount = 0;

    // channel messages and task comments of this workspace (messages.txt)
    private Message[] messages = new Message[MAX_MESSAGES];
    private int messageCount = 0;

    // task change history of this workspace (task_history.txt)
    private TaskEvent[] events = new TaskEvent[MAX_EVENTS];
    private int eventCount = 0;

    // private conversations with Lambtae, the in-app assistant (assistant_chat.txt)
    private ChatTurn[] chat = new ChatTurn[MAX_CHAT];
    private int chatCount = 0;

    // planned meetings that have not happened yet (upcoming_meetings.txt)
    private UpcomingMeeting[] upcoming = new UpcomingMeeting[MAX_UPCOMING];
    private int upcomingCount = 0;
    private int upcomingSeq = 0;

    // work handed in for tasks, their reviews, and each department's review criteria
    private Submission[] submissions = new Submission[MAX_SUBMISSIONS];
    private int submissionCount = 0;
    private int submissionSeq = 0;
    private Review[] reviews = new Review[MAX_REVIEWS];
    private int reviewCount = 0;
    private ReviewCriteria[] criteria = new ReviewCriteria[MAX_CRITERIA];
    private int criteriaCount = 0;

    private int meetingSeq = 0;
    private int taskSeq = 0;
    private int messageSeq = 0;

    // folder that holds the .txt files ("" = working directory) and the read-only flag
    private final String dataDir;
    private final boolean readOnly;
    // only the main folder keeps users.txt; team and personal folders hold workspace data only
    private final boolean holdsAccounts;
    private WorkspaceWrites activeWrites;
    private boolean needsRecovery;

    /** Main workspace: the .txt files in the working directory (also holds users.txt). */
    public FileManager() {
        this(true);
    }

    /** Main workspace with optional local demo accounts. */
    public FileManager(boolean seedDemoAccounts) {
        this("", false, true, seedDemoAccounts);
    }

    /**
     * @param dataDir  folder holding the .txt files ("" = working directory),
     *                 e.g. "demo" for the guest sample workspace
     * @param readOnly true = never write files (used for the guest demo data)
     */
    public FileManager(String dataDir, boolean readOnly) {
        this(dataDir, readOnly, dataDir == null || dataDir.isEmpty());
    }

    /**
     * @param holdsAccounts true only for the main folder: loads and seeds users.txt
     */
    public FileManager(String dataDir, boolean readOnly, boolean holdsAccounts) {
        this(dataDir, readOnly, holdsAccounts, holdsAccounts);
    }

    private FileManager(String dataDir, boolean readOnly, boolean holdsAccounts, boolean seedDemoAccounts) {
        this.dataDir = dataDir == null ? "" : dataDir;
        this.readOnly = readOnly;
        this.holdsAccounts = holdsAccounts;
        if (!readOnly) {
            needsRecovery = true;
            ensureReady();
        }
        loadAll();
        seedDefaults(seedDemoAccounts);
        if (readOnly) shiftDemoDatesToToday();
    }

    /**
     * The guest demo files hold fixed dates, which would all look overdue a
     * few weeks later. Shift every demo date (in memory only) so the newest
     * sample meeting is always 3 days before today - the sample board then
     * shows a realistic mix of overdue, due-today and upcoming tasks.
     */
    private void shiftDemoDatesToToday() {
        java.time.LocalDate newest = null;
        for (int i = 0; i < meetingCount; i++) {
            java.time.LocalDate d = Task.parseDate(meetings[i].getDate());
            if (d != null && (newest == null || d.isAfter(newest))) newest = d;
        }
        if (newest == null) return;
        int shift = (int) java.time.temporal.ChronoUnit.DAYS.between(newest, Task.today().minusDays(3));
        for (int i = 0; i < meetingCount; i++) {
            meetings[i].setDate(Task.addDays(meetings[i].getDate(), shift));
        }
        for (int i = 0; i < taskCount; i++) {
            if (!tasks[i].getDueDate().isEmpty()) tasks[i].setDueDate(Task.addDays(tasks[i].getDueDate(), shift));
            if (!tasks[i].getCompletedDate().isEmpty()) tasks[i].setCompletedDate(Task.addDays(tasks[i].getCompletedDate(), shift));
        }
        for (int i = 0; i < messageCount; i++) messages[i].shiftDays(shift);
        for (int i = 0; i < eventCount; i++) events[i].shiftDays(shift);
    }

    /** True for the read-only guest demo workspace. */
    public boolean isReadOnly() {
        return readOnly;
    }

    /** Builds the path of a data file inside dataDir. */
    private String path(String filename) {
        return dataDir.isEmpty() ? filename : dataDir + java.io.File.separator + filename;
    }

    // ---- escaping ----

    private static String escape(String s) {
        if (s == null) return "";
        return s.replace("|", "/").replace("\r\n", "\n").replace("\n", "\\n");
    }

    private static String unescape(String s) {
        if (s == null) return "";
        return s.replace("\\n", "\n");
    }

    // ---- loading ----

    private void loadAll() {
        if (holdsAccounts) loadUsers();
        loadDepartments();
        loadMeetings();
        loadTasks();
        loadMessages();
        loadHistory();
        loadChat();
        loadUpcoming();
        loadSubmissions();
        loadReviews();
        loadCriteria();
    }

    /** submissions.txt: id|taskId|username|attempt|submittedAt|status|forced|link|content */
    private void loadSubmissions() {
        String[] lines = readLines(SUBMISSIONS_FILE);
        for (int i = 0; i < lines.length && submissionCount < MAX_SUBMISSIONS; i++) {
            String[] p = lines[i].split("\\|", -1);
            if (p.length < 9) continue;
            int attempt;
            try {
                attempt = Integer.parseInt(p[3].trim());
            } catch (NumberFormatException e) {
                continue; // skip a corrupt line instead of crashing
            }
            submissions[submissionCount++] = new Submission(p[0].trim(), p[1].trim(), p[2].trim(), attempt,
                    p[4].trim(), unescape(p[8]), unescape(p[7]), p[5].trim(), "1".equals(p[6].trim()));
            submissionSeq = Math.max(submissionSeq, idNumber(p[0].trim()));
        }
    }

    /**
     * reviews.txt: kind|submissionId|reviewer|timestamp|passed|score|source|feedback|suggestions|checks
     * kind AI makes an AIReview, HUMAN a HumanReview (score/source/checks stay empty).
     */
    private void loadReviews() {
        String[] lines = readLines(REVIEWS_FILE);
        for (int i = 0; i < lines.length && reviewCount < MAX_REVIEWS; i++) {
            String[] p = lines[i].split("\\|", -1);
            if (p.length < 10) continue;
            boolean passed = "1".equals(p[4].trim());
            if ("AI".equals(p[0].trim())) {
                int score = 0;
                try {
                    score = Integer.parseInt(p[5].trim());
                } catch (NumberFormatException ignored) {
                    // an unreadable score counts as 0
                }
                reviews[reviewCount++] = new AIReview(p[1].trim(), unescape(p[2]), p[3].trim(), passed, score,
                        p[6].trim(), unescape(p[7]), unescape(p[8]), unescape(p[9]));
            } else {
                reviews[reviewCount++] = new HumanReview(p[1].trim(), unescape(p[2]), p[3].trim(), passed,
                        unescape(p[7]), unescape(p[8]));
            }
        }
    }

    /** review_criteria.txt: scope|source|updatedBy|updatedAt|references|criteria */
    private void loadCriteria() {
        String[] lines = readLines(CRITERIA_FILE);
        for (int i = 0; i < lines.length && criteriaCount < MAX_CRITERIA; i++) {
            String[] p = lines[i].split("\\|", -1);
            if (p.length < 6) continue;
            criteria[criteriaCount++] = new ReviewCriteria(unescape(p[0]), unescape(p[4]), unescape(p[5]),
                    p[1].trim(), p[2].trim(), p[3].trim());
        }
    }

    // ---- submissions and reviews ----

    public void saveSubmissions() {
        String[] lines = new String[submissionCount];
        for (int i = 0; i < submissionCount; i++) {
            Submission s = submissions[i];
            lines[i] = s.getId() + "|" + s.getTaskId() + "|" + s.getUsername() + "|" + s.getAttempt() + "|"
                    + s.getSubmittedAt() + "|" + s.getStatus() + "|" + (s.isForced() ? "1" : "0") + "|"
                    + escape(s.getLink()) + "|" + escape(s.getContent());
        }
        writeLines(SUBMISSIONS_FILE, lines, submissionCount);
    }

    public void saveReviews() {
        String[] lines = new String[reviewCount];
        for (int i = 0; i < reviewCount; i++) {
            Review r = reviews[i];
            String score = "";
            String source = "";
            String checks = "";
            if (r instanceof AIReview) {
                AIReview ai = (AIReview) r;
                score = String.valueOf(ai.getScore());
                source = ai.getSource();
                checks = ai.getChecks();
            }
            lines[i] = r.getKind() + "|" + r.getSubmissionId() + "|" + escape(r.getReviewer()) + "|"
                    + r.getTimestamp() + "|" + (r.isPassed() ? "1" : "0") + "|" + score + "|" + source + "|"
                    + escape(r.getFeedback()) + "|" + escape(r.getSuggestions()) + "|" + escape(checks);
        }
        writeLines(REVIEWS_FILE, lines, reviewCount);
    }

    public void saveCriteria() {
        String[] lines = new String[criteriaCount];
        for (int i = 0; i < criteriaCount; i++) {
            ReviewCriteria c = criteria[i];
            lines[i] = escape(c.getScope()) + "|" + c.getSource() + "|" + escape(c.getUpdatedBy()) + "|"
                    + c.getUpdatedAt() + "|" + escape(c.getReferences()) + "|" + escape(c.getCriteria());
        }
        writeLines(CRITERIA_FILE, lines, criteriaCount);
    }

    public String nextSubmissionId() {
        return "S-" + (submissionSeq + 1);
    }

    /** Adds a submission and saves the file; false when the workspace is full. */
    public boolean addSubmission(Submission s) {
        if (submissionCount >= MAX_SUBMISSIONS) return false;
        submissions[submissionCount++] = s;
        submissionSeq = Math.max(submissionSeq, idNumber(s.getId()));
        saveSubmissions();
        return true;
    }

    public Submission findSubmission(String id) {
        String key = id == null ? "" : id.trim();
        for (int i = 0; i < submissionCount; i++) {
            if (submissions[i].getId().equalsIgnoreCase(key)) return submissions[i];
        }
        return null;
    }

    /** Every submission of one task, oldest first. */
    public Submission[] getSubmissionsFor(String taskId) {
        String key = taskId == null ? "" : taskId.trim();
        int n = 0;
        for (int i = 0; i < submissionCount; i++) if (submissions[i].getTaskId().equalsIgnoreCase(key)) n++;
        Submission[] out = new Submission[n];
        int k = 0;
        for (int i = 0; i < submissionCount; i++) if (submissions[i].getTaskId().equalsIgnoreCase(key)) out[k++] = submissions[i];
        return out;
    }

    /** The newest submission of a task, or null. */
    public Submission latestSubmissionFor(String taskId) {
        String key = taskId == null ? "" : taskId.trim();
        for (int i = submissionCount - 1; i >= 0; i--) {
            if (submissions[i].getTaskId().equalsIgnoreCase(key)) return submissions[i];
        }
        return null;
    }

    /** Submissions waiting for a human reviewer, oldest first. */
    public Submission[] getWaitingSubmissions() {
        int n = 0;
        for (int i = 0; i < submissionCount; i++) if (submissions[i].isWaitingForHuman()) n++;
        Submission[] out = new Submission[n];
        int k = 0;
        for (int i = 0; i < submissionCount; i++) if (submissions[i].isWaitingForHuman()) out[k++] = submissions[i];
        return out;
    }

    /** Removes the submissions and reviews of a deleted task. */
    public void deleteSubmissionsFor(String taskId) {
        String key = taskId == null ? "" : taskId.trim();
        boolean changed = false;
        int i = 0;
        while (i < submissionCount) {
            if (submissions[i].getTaskId().equalsIgnoreCase(key)) {
                String sid = submissions[i].getId();
                int j = 0;
                while (j < reviewCount) {
                    if (reviews[j].getSubmissionId().equalsIgnoreCase(sid)) {
                        for (int m = j; m < reviewCount - 1; m++) reviews[m] = reviews[m + 1];
                        reviews[--reviewCount] = null;
                    } else {
                        j++;
                    }
                }
                for (int m = i; m < submissionCount - 1; m++) submissions[m] = submissions[m + 1];
                submissions[--submissionCount] = null;
                changed = true;
            } else {
                i++;
            }
        }
        if (changed) {
            saveSubmissions();
            saveReviews();
        }
    }

    /** Adds a review; when full, the oldest one is dropped (left shift). */
    public void addReview(Review r) {
        if (reviewCount >= MAX_REVIEWS) {
            for (int i = 0; i < reviewCount - 1; i++) reviews[i] = reviews[i + 1];
            reviewCount--;
        }
        reviews[reviewCount++] = r;
        saveReviews();
    }

    /** The reviews of one submission, oldest first (AI stage before the human stage). */
    public Review[] getReviewsFor(String submissionId) {
        String key = submissionId == null ? "" : submissionId.trim();
        int n = 0;
        for (int i = 0; i < reviewCount; i++) if (reviews[i].getSubmissionId().equalsIgnoreCase(key)) n++;
        Review[] out = new Review[n];
        int k = 0;
        for (int i = 0; i < reviewCount; i++) if (reviews[i].getSubmissionId().equalsIgnoreCase(key)) out[k++] = reviews[i];
        return out;
    }

    // ---- review criteria ----

    public ReviewCriteria findCriteria(String scope) {
        String key = scope == null || scope.trim().isEmpty() ? ReviewCriteria.ALL : scope.trim();
        for (int i = 0; i < criteriaCount; i++) {
            if (criteria[i].getScope().equalsIgnoreCase(key)) return criteria[i];
        }
        return null;
    }

    /** Criteria for a department, else the workspace-wide (ALL) criteria, else null. */
    public ReviewCriteria criteriaForDepartment(String department) {
        ReviewCriteria own = findCriteria(department);
        return own != null ? own : findCriteria(ReviewCriteria.ALL);
    }

    public ReviewCriteria[] getAllCriteria() {
        ReviewCriteria[] out = new ReviewCriteria[criteriaCount];
        for (int i = 0; i < criteriaCount; i++) out[i] = criteria[i];
        return out;
    }

    /** Saves new criteria or replaces the ones with the same scope; false when full. */
    public boolean putCriteria(ReviewCriteria c) {
        for (int i = 0; i < criteriaCount; i++) {
            if (criteria[i].getScope().equalsIgnoreCase(c.getScope())) {
                criteria[i] = c;
                saveCriteria();
                return true;
            }
        }
        if (criteriaCount >= MAX_CRITERIA) return false;
        criteria[criteriaCount++] = c;
        saveCriteria();
        return true;
    }

    /** Deletes the criteria of one scope; false when there were none. */
    public boolean removeCriteria(String scope) {
        for (int i = 0; i < criteriaCount; i++) {
            if (criteria[i].getScope().equalsIgnoreCase(scope == null ? "" : scope.trim())) {
                for (int j = i; j < criteriaCount - 1; j++) criteria[j] = criteria[j + 1];
                criteria[--criteriaCount] = null;
                saveCriteria();
                return true;
            }
        }
        return false;
    }

    /** upcoming_meetings.txt: id|title|date|time|link|participants|agenda|createdBy */
    private void loadUpcoming() {
        String[] lines = readLines(UPCOMING_FILE);
        for (int i = 0; i < lines.length && upcomingCount < MAX_UPCOMING; i++) {
            String[] p = lines[i].split("\\|", -1);
            if (p.length < 8) continue;
            upcoming[upcomingCount++] = new UpcomingMeeting(p[0].trim(), unescape(p[1]), p[2].trim(), p[3].trim(),
                    unescape(p[4]), unescape(p[5]), unescape(p[6]), p[7].trim());
            upcomingSeq = Math.max(upcomingSeq, idNumber(p[0].trim()));
        }
    }

    /** The number in an id such as "U-12" (0 when there is none). */
    private static int idNumber(String id) {
        try {
            return Integer.parseInt(id.substring(id.indexOf('-') + 1));
        } catch (RuntimeException e) {
            return 0;
        }
    }

    // ---- upcoming meetings ----

    public void saveUpcoming() {
        String[] lines = new String[upcomingCount];
        for (int i = 0; i < upcomingCount; i++) {
            UpcomingMeeting u = upcoming[i];
            lines[i] = u.getId() + "|" + escape(u.getTitle()) + "|" + u.getDate() + "|" + u.getTime() + "|"
                    + escape(u.getLink()) + "|" + escape(u.getParticipants()) + "|" + escape(u.getAgenda())
                    + "|" + u.getCreatedBy();
        }
        writeLines(UPCOMING_FILE, lines, upcomingCount);
    }

    public String nextUpcomingId() {
        return "U-" + (upcomingSeq + 1);
    }

    /** Adds a planned meeting; false when the list is full. */
    public boolean addUpcoming(UpcomingMeeting u) {
        if (upcomingCount >= MAX_UPCOMING) return false;
        upcoming[upcomingCount++] = u;
        upcomingSeq = Math.max(upcomingSeq, idNumber(u.getId()));
        saveUpcoming();
        return true;
    }

    /** Linear search by id (case-insensitive); null when absent. */
    public UpcomingMeeting findUpcoming(String id) {
        for (int i = 0; i < upcomingCount; i++) {
            if (upcoming[i].getId().equalsIgnoreCase(id == null ? "" : id.trim())) return upcoming[i];
        }
        return null;
    }

    /** Removes a planned meeting by id and shifts the rest left; false when absent. */
    public boolean removeUpcoming(String id) {
        for (int i = 0; i < upcomingCount; i++) {
            if (upcoming[i].getId().equalsIgnoreCase(id == null ? "" : id.trim())) {
                for (int j = i; j < upcomingCount - 1; j++) upcoming[j] = upcoming[j + 1];
                upcoming[--upcomingCount] = null;
                saveUpcoming();
                return true;
            }
        }
        return false;
    }

    /** Removes every plan with this title (the meeting took place and was saved); returns how many. */
    public int removeUpcomingByTitle(String title) {
        int removed = 0;
        for (int i = upcomingCount - 1; i >= 0; i--) {
            if (upcoming[i].getTitle().equalsIgnoreCase(title == null ? "" : title.trim())) {
                for (int j = i; j < upcomingCount - 1; j++) upcoming[j] = upcoming[j + 1];
                upcoming[--upcomingCount] = null;
                removed++;
            }
        }
        if (removed > 0) saveUpcoming();
        return removed;
    }

    /**
     * Planned meetings from today on, soonest first (selection sort over a copy).
     * Plans whose day has passed are left out but kept in the file until removed.
     */
    public UpcomingMeeting[] getUpcomingSorted() {
        UpcomingMeeting[] list = new UpcomingMeeting[upcomingCount];
        int n = 0;
        for (int i = 0; i < upcomingCount; i++) {
            if (!upcoming[i].isPast()) list[n++] = upcoming[i];
        }
        for (int i = 0; i < n - 1; i++) {
            int min = i;
            for (int j = i + 1; j < n; j++) {
                if (list[j].sortKey().compareTo(list[min].sortKey()) < 0) min = j;
            }
            UpcomingMeeting tmp = list[i];
            list[i] = list[min];
            list[min] = tmp;
        }
        UpcomingMeeting[] result = new UpcomingMeeting[n];
        for (int i = 0; i < n; i++) result[i] = list[i];
        return result;
    }

    /** assistant_chat.txt: username|role|timestamp|text|links|method */
    private void loadChat() {
        String[] lines = readLines(CHAT_FILE);
        for (int i = 0; i < lines.length && chatCount < MAX_CHAT; i++) {
            String[] p = lines[i].split("\\|", -1);
            if (p.length < 4) continue;
            chat[chatCount++] = new ChatTurn(p[0].trim(), p[1].trim(), p[2].trim(), unescape(p[3]),
                    p.length >= 5 ? p[4].trim() : "", p.length >= 6 ? p[5].trim() : "");
        }
    }

    /** task_history.txt: timestamp|taskId|username|action|detail */
    private void loadHistory() {
        String[] lines = readLines(HISTORY_FILE);
        for (int i = 0; i < lines.length && eventCount < MAX_EVENTS; i++) {
            String[] p = lines[i].split("\\|", -1);
            if (p.length < 4) continue;
            events[eventCount++] = new TaskEvent(p[0].trim(), p[1].trim(), p[2].trim(), p[3].trim(),
                    p.length >= 5 ? unescape(p[4]) : "");
        }
    }

    /**
     * messages.txt: kind|seq|threadId|authorUsername|authorName|timestamp|text
     * kind is CHANNEL (team channel, threadId "general") or TASK (threadId = task id).
     */
    private void loadMessages() {
        String[] lines = readLines(MESSAGES_FILE);
        for (int i = 0; i < lines.length && messageCount < MAX_MESSAGES; i++) {
            String[] p = lines[i].split("\\|", -1);
            if (p.length < 7) continue;
            int seq;
            try {
                seq = Integer.parseInt(p[1].trim());
            } catch (NumberFormatException e) {
                continue; // skip a corrupt line instead of crashing
            }
            messages[messageCount++] = Message.create(p[0].trim(), seq, unescape(p[2]), unescape(p[3]),
                    unescape(p[4]), unescape(p[5]), unescape(p[6]));
            if (seq > messageSeq) messageSeq = seq;
        }
    }

    /** Turns any text into a safe folder name (letters, digits, '_' and '-' only). */
    public static String safeFolderName(String s) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; s != null && i < s.length(); i++) {
            char c = s.charAt(i);
            sb.append(Character.isLetterOrDigit(c) || c == '_' || c == '-' ? c : '_');
        }
        return sb.length() == 0 ? "_" : sb.toString();
    }

    private void loadUsers() {
        String[] lines = readLines(USERS_FILE);
        for (int i = 0; i < lines.length; i++) {
            String[] parts = lines[i].split("\\|", -1);
            if (parts.length < 4 || userCount == MAX_USERS) continue;
            User user = User.create(parts[0], parts[1], parts[2], parts[3]);
            if (parts.length >= 6) {
                user.applyAccountSettings(parts[1], "pbkdf2".equals(parts[4]), parts[5]);
            }
            users[userCount++] = user;
        }
    }

    private void loadDepartments() {
        String[] lines = readLines(DEPARTMENTS_FILE);
        for (int i = 0; i < lines.length; i++) {
            String line = lines[i].trim();
            if (line.length() == 0) continue;
            String[] parts = line.split("\\|", -1);
            if (parts.length >= 2) {
                // routingKey|displayName — the display name is user-renameable.
                departments[departmentCount] = new Department(parts[0].trim(), unescape(parts[1].trim()));
            } else {
                // Legacy single-name line: treat it as both key and display name.
                String key = resolveRoutingKey(parts[0].trim());
                departments[departmentCount] = new Department(key, parts[0].trim());
            }
            departmentCount++;
        }
    }

    /**
     * Maps a stored name to a canonical routing key so legacy/renamed
     * departments still land in the right column after a restart.
     */
    private static String resolveRoutingKey(String storedName) {
        if (storedName == null) return "Operations";
        String s = storedName.trim().toLowerCase();
        for (int k = 0; k < Department.ROUTING_KEYS.length; k++) {
            if (Department.ROUTING_KEYS[k].toLowerCase().equals(s)) return Department.ROUTING_KEYS[k];
        }
        // fuzzy: a renamed department whose original key starts the same way
        if (s.startsWith("mar")) return "Marketing";
        if (s.startsWith("fin")) return "Finance";
        if (s.startsWith("eng")) return "Engineering";
        if (s.startsWith("ope")) return "Operations";
        return "Operations";
    }

    private void loadMeetings() {
        String[] lines = readLines(MEETINGS_FILE);
        for (int i = 0; i < lines.length; i++) {
            String[] parts = lines[i].split("\\|", -1);
            if (parts.length >= 6) {
                // The optional seventh column is the fixed department scope of the approved meeting.
                meetings[meetingCount] = new Meeting(parts[0], parts[1], parts[2],
                        unescape(parts[3]), unescape(parts[4]), unescape(parts[5]),
                        parts.length >= 7 ? parts[6] : "");
                meetingCount++;
                int seq = parseSeq(parts[0], 'M');
                if (seq > meetingSeq) meetingSeq = seq;
            } else if (parts.length >= 5) {
                // Legacy 5-field rows have no participant list.
                meetings[meetingCount] = new Meeting(parts[0], parts[1], parts[2],
                        unescape(parts[3]), unescape(parts[4]));
                meetingCount++;
                int seq = parseSeq(parts[0], 'M');
                if (seq > meetingSeq) meetingSeq = seq;
            }
        }
    }

    private void loadTasks() {
        String[] lines = readLines(TASKS_FILE);
        for (int i = 0; i < lines.length; i++) {
            String[] parts = lines[i].split("\\|", -1);
            if (parts.length >= 8) {
                int deadlineDays = 5;
                try { deadlineDays = Integer.parseInt(parts[6].trim()); } catch (NumberFormatException e) { /* default */ }
                // Column 9 (optional) is the user's working notes ("how to do it").
                String notes = parts.length >= 9 ? unescape(parts[8]) : "";
                tasks[taskCount] = Task.fromType(parts[7].trim(), parts[0], parts[1],
                        unescape(parts[2]), parts[3], parts[4], deadlineDays,
                        "COMPLETED".equalsIgnoreCase(parts[5].trim()) ? "COMPLETED" : "PENDING",
                        notes);
                // Columns 10-11 (optional): dueDate | completedDate. Older rows
                // without a date get meeting date + deadlineDays, so every task
                // ends up with a real calendar due date.
                String due = parts.length >= 10 ? parts[9].trim() : "";
                if (Task.parseDate(due) == null) {
                    Meeting m = findMeeting(parts[4]);
                    due = Task.addDays(m == null ? null : m.getDate(), deadlineDays);
                }
                tasks[taskCount].setDueDate(due);
                tasks[taskCount].setCompletedDate(parts.length >= 11 ? parts[10].trim() : "");
                // Column 12 (optional): assignee username ("" = unassigned).
                tasks[taskCount].setAssignee(parts.length >= 12 ? parts[11].trim() : "");
                taskCount++;
                int seq = parseSeq(parts[0], 'T');
                if (seq > taskSeq) taskSeq = seq;
            }
        }
    }

    private static int parseSeq(String id, char prefix) {
        // ids look like "M-3" / "T-104"
        if (id != null && id.length() > 2 && id.charAt(0) == prefix && id.charAt(1) == '-') {
            try {
                return Integer.parseInt(id.substring(2).trim());
            } catch (NumberFormatException e) {
                return 0;
            }
        }
        return 0;
    }

    private String[] readLines(String filename) {
        String[] temp = new String[5000];
        int count = 0;
        try {
            BufferedReader br = TextFiles.read(Path.of(path(filename)));
            try {
                String line;
                while ((line = br.readLine()) != null && count < temp.length) {
                    if (line.trim().length() > 0) {
                        temp[count] = line;
                        count++;
                    }
                }
            } finally {
                br.close();
            }
        } catch (NoSuchFileException ignored) {
            // New workspaces may not have created the file yet.
        } catch (IOException | IllegalArgumentException e) {
            throw new WorkspaceSaveException("Could not read " + filename + ". Check its encoding and access.", e);
        }
        String[] result = new String[count];
        for (int i = 0; i < count; i++) result[i] = temp[i];
        return result;
    }

    // ---- seeding ----

    private void seedDefaults(boolean seedDemoAccounts) {
        if (seedDemoAccounts && userCount == 0) {
            users[userCount++] = User.create("admin", "admin123", "Ahmad Fariz", "Meeting Host / Manager");
            users[userCount++] = User.create("lead", "lead123", "Nurul Aina", "Department Lead");
            users[userCount++] = User.create("staff", "staff123", "Siti Rahman", "Department Lead");
            for (int i = 0; i < userCount; i++) {
                User user = users[i];
                user.applyAccountSettings(protectedPassword(user.getPassword()), true, "");
            }
            saveUsers();
        }
        if (departmentCount == 0) {
            departments[departmentCount++] = new Department("Marketing");
            departments[departmentCount++] = new Department("Finance");
            departments[departmentCount++] = new Department("Engineering");
            departments[departmentCount++] = new Department("Operations");
            saveDepartments();
        }
    }

    // ---- saving ----

    private void writeLines(String filename, String[] lines, int count) {
        if (readOnly) return;
        if (activeWrites != null) {
            activeWrites.stage(filename, lines, count);
            return;
        }
        ensureReady();
        try {
            WorkspaceWrites.replaceText(Path.of(path(filename)).toAbsolutePath(), lines, count);
        } catch (IOException e) {
            throw new WorkspaceSaveException("Could not save " + filename + ". Check the workspace folder and retry.", e);
        }
    }

    private WorkspaceWrites newWrites() {
        return new WorkspaceWrites(Path.of(path(".")).toAbsolutePath().normalize());
    }

    /** If publication was interrupted, finish it before the workspace is used again. */
    public synchronized void ensureReady() {
        if (!needsRecovery) return;
        try {
            newWrites().recover();
            needsRecovery = false;
        } catch (IOException | IllegalArgumentException e) {
            throw new WorkspaceSaveException("Workspace recovery is pending. Check the workspace folder and retry.", e);
        }
    }

    /** Begins one meeting commit or human decision. WorkspaceService serializes the batch. */
    public SaveBatch beginSave() {
        ensureReady();
        if (activeWrites != null || readOnly) throw new IllegalStateException("Cannot start a workspace save.");
        activeWrites = newWrites();
        return new SaveBatch(activeWrites);
    }

    /** Rolls back in-memory changes if the operation fails before its commit marker. */
    public final class SaveBatch implements AutoCloseable {
        private final WorkspaceWrites writes;
        private boolean finished;

        private SaveBatch(WorkspaceWrites writes) {
            this.writes = writes;
        }

        public void commit() {
            try {
                writes.commit();
                finished = true;
            } catch (IOException e) {
                needsRecovery = writes.isCommitted();
                throw new WorkspaceSaveException(needsRecovery
                        ? "Save awaits recovery. Check the workspace folder and retry this operation."
                        : "Could not save the changes. Check the workspace folder and retry.", e);
            }
        }

        @Override
        public void close() {
            activeWrites = null;
            if (finished || needsRecovery) return;
            writes.discard();
            meetingCount = taskCount = messageCount = eventCount = upcomingCount = submissionCount = reviewCount = 0;
            meetingSeq = taskSeq = messageSeq = upcomingSeq = submissionSeq = 0;
            loadMeetings();
            loadTasks();
            loadMessages();
            loadHistory();
            loadUpcoming();
            loadSubmissions();
            loadReviews();
            rebuildDepartmentTasks();
        }
    }

    /** Returns an earlier receipt scoped to the same account and workspace. */
    public String[] meetingCommitReceipt(String username, String key) {
        for (String line : readLines(COMMIT_RECEIPTS_FILE)) {
            String[] receipt = line.split("[|]", -1);
            if (receipt.length == 4 && receipt[0].equals(username) && receipt[1].equals(key)) return receipt;
        }
        return null;
    }

    /** Saves the receipt in the same transaction as the meeting. */
    public void recordMeetingCommit(String username, String key, String fingerprint, String meetingId) {
        String[] existing = readLines(COMMIT_RECEIPTS_FILE);
        String[] updated = new String[existing.length + 1];
        System.arraycopy(existing, 0, updated, 0, existing.length);
        updated[existing.length] = username + "|" + key + "|" + fingerprint + "|" + meetingId;
        writeLines(COMMIT_RECEIPTS_FILE, updated, updated.length);
    }

    /** Checks the file store's bounds before any meeting writes. */
    public boolean hasRoomForMeeting(int newTasks) {
        return meetingCount < meetings.length && newTasks <= tasks.length - taskCount;
    }

    public synchronized void saveUsers() {
        if (readOnly) return;
        try {
            writeUsers(null, null, false, null);
        } catch (IOException e) {
            System.err.println("FileManager: failed writing " + USERS_FILE + ": " + e.getMessage());
        }
    }

    private void writeUsers(User changed, String credential, boolean hashed, String photo) throws IOException {
        Path target = Path.of(path(USERS_FILE)).toAbsolutePath();
        Files.createDirectories(target.getParent());
        Path temp = Files.createTempFile(target.getParent(), USERS_FILE, ".tmp");
        try {
            try (BufferedWriter writer = Files.newBufferedWriter(temp, StandardCharsets.UTF_8)) {
                for (int i = 0; i < userCount; i++) {
                    User user = users[i];
                    boolean updating = user == changed;
                    String password = updating ? credential : user.getPassword();
                    boolean passwordHashed = updating ? hashed : user.isPasswordHashed();
                    String profilePhoto = updating ? photo : user.getProfilePhoto();
                    writer.write(escape(user.getUsername()) + "|" + escape(password) + "|"
                            + escape(user.getFullName()) + "|" + escape(user.getRole()));
                    if (passwordHashed || !profilePhoto.isEmpty()) {
                        writer.write((passwordHashed ? "|pbkdf2|" : "||") + profilePhoto);
                    }
                    writer.newLine();
                }
            }
            Files.move(temp, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(temp);
        }
    }

    public void saveDepartments() {
        String[] lines = new String[departmentCount];
        for (int i = 0; i < departmentCount; i++) {
            lines[i] = escape(departments[i].getRoutingKey()) + "|" + escape(departments[i].getName());
        }
        writeLines(DEPARTMENTS_FILE, lines, departmentCount);
    }

    public void saveMeetings() {
        String[] lines = new String[meetingCount];
        for (int i = 0; i < meetingCount; i++) {
            Meeting m = meetings[i];
            lines[i] = escape(m.getMeetingId()) + "|" + escape(m.getTitle()) + "|" + escape(m.getDate())
                    + "|" + escape(m.getRawTranscript()) + "|" + escape(m.getFormalMinutes())
                    + "|" + escape(m.getParticipants()) + "|" + m.getDepartmentScope();
        }
        writeLines(MEETINGS_FILE, lines, meetingCount);
    }

    public void saveTasks() {
        // Re-serialize the live task arrays (source of truth after commits/toggles/deletes)
        String[] lines = new String[taskCount];
        for (int i = 0; i < taskCount; i++) {
            Task t = tasks[i];
            lines[i] = escape(t.getTaskId()) + "|" + escape(t.getTitle()) + "|" + escape(t.getDescription())
                    + "|" + escape(t.getDepartmentName()) + "|" + escape(t.getMeetingId())
                    + "|" + escape(t.getStatus()) + "|" + t.getDeadlineDays() + "|" + t.getTaskType()
                    + "|" + escape(t.getNotes()) + "|" + t.getDueDate() + "|" + t.getCompletedDate()
                    + "|" + escape(t.getAssignee());
        }
        writeLines(TASKS_FILE, lines, taskCount);
    }

    public void saveMessages() {
        String[] lines = new String[messageCount];
        for (int i = 0; i < messageCount; i++) {
            Message m = messages[i];
            lines[i] = m.getKind() + "|" + m.getSeq() + "|" + escape(m.getThreadId()) + "|"
                    + escape(m.getAuthorUsername()) + "|" + escape(m.getAuthorName()) + "|"
                    + escape(m.getTimestamp()) + "|" + escape(m.getText());
        }
        writeLines(MESSAGES_FILE, lines, messageCount);
    }

    public void saveHistory() {
        String[] lines = new String[eventCount];
        for (int i = 0; i < eventCount; i++) {
            TaskEvent e = events[i];
            lines[i] = escape(e.getTimestamp()) + "|" + escape(e.getTaskId()) + "|" + escape(e.getUsername())
                    + "|" + e.getAction() + "|" + escape(e.getDetail());
        }
        writeLines(HISTORY_FILE, lines, eventCount);
    }

    public void saveChat() {
        String[] lines = new String[chatCount];
        for (int i = 0; i < chatCount; i++) {
            ChatTurn c = chat[i];
            lines[i] = escape(c.getUsername()) + "|" + c.getRole() + "|" + escape(c.getTimestamp()) + "|"
                    + escape(c.getText()) + "|" + escape(c.getLinks()) + "|" + escape(c.getMethod());
        }
        writeLines(CHAT_FILE, lines, chatCount);
    }

    /**
     * Adds one chat line. A person keeps at most CHAT_KEEP_PER_USER lines: their
     * oldest line is removed first (left shift), and so is the oldest line of
     * the file when it is full.
     */
    public void addChatTurn(ChatTurn turn) {
        int mine = 0;
        for (int i = 0; i < chatCount; i++) {
            if (chat[i].belongsTo(turn.getUsername())) mine++;
        }
        if (mine >= CHAT_KEEP_PER_USER) {
            for (int i = 0; i < chatCount; i++) {
                if (chat[i].belongsTo(turn.getUsername())) {
                    removeChatAt(i);
                    break;
                }
            }
        }
        if (chatCount >= MAX_CHAT) removeChatAt(0);
        chat[chatCount++] = turn;
        saveChat();
    }

    private void removeChatAt(int index) {
        for (int i = index; i < chatCount - 1; i++) chat[i] = chat[i + 1];
        chat[--chatCount] = null;
    }

    /** The newest {@code limit} chat lines of one person, oldest first. */
    public ChatTurn[] getChatFor(String username, int limit) {
        int total = 0;
        for (int i = 0; i < chatCount; i++) {
            if (chat[i].belongsTo(username)) total++;
        }
        int skip = Math.max(0, total - limit);
        ChatTurn[] out = new ChatTurn[total - skip];
        int k = 0;
        int seen = 0;
        for (int i = 0; i < chatCount; i++) {
            if (!chat[i].belongsTo(username)) continue;
            if (seen++ >= skip) out[k++] = chat[i];
        }
        return out;
    }

    /** Deletes one person's whole conversation; returns how many lines went. */
    public int clearChatFor(String username) {
        int removed = 0;
        int i = 0;
        while (i < chatCount) {
            if (chat[i].belongsTo(username)) {
                removeChatAt(i);
                removed++;
            } else {
                i++;
            }
        }
        if (removed > 0) saveChat();
        return removed;
    }

    /** Appends one history line; when full, the oldest line is dropped (left shift). */
    public void addEvent(TaskEvent event) {
        if (eventCount >= MAX_EVENTS) {
            for (int i = 0; i < eventCount - 1; i++) events[i] = events[i + 1];
            eventCount--;
        }
        events[eventCount++] = event;
        saveHistory();
    }

    /** History of one task, oldest first. */
    public TaskEvent[] getHistoryFor(String taskId) {
        int count = 0;
        for (int i = 0; i < eventCount; i++) {
            if (events[i].getTaskId().equalsIgnoreCase(taskId)) count++;
        }
        TaskEvent[] result = new TaskEvent[count];
        int k = 0;
        for (int i = 0; i < eventCount; i++) {
            if (events[i].getTaskId().equalsIgnoreCase(taskId)) result[k++] = events[i];
        }
        return result;
    }

    public TaskEvent[] getEvents() { return events; }
    public int getEventCount() { return eventCount; }

    /** Moves a task to another department (display name); the caller checks capacity. */
    public Task moveTask(String taskId, String departmentName) throws minitai.exception.TaskNotFoundException {
        Task t = findTask(taskId);
        if (t == null) throw new minitai.exception.TaskNotFoundException(taskId);
        t.setDepartmentName(departmentName);
        saveTasks();
        rebuildDepartmentTasks();
        return t;
    }

    public void persistAll() {
        if (holdsAccounts) saveUsers();
        saveDepartments();
        saveMeetings();
        saveTasks();
        saveMessages();
        saveHistory();
    }

    // ---- messages (team channel + task comments) ----

    /** Next message number in this workspace. */
    public int nextMessageSeq() {
        return ++messageSeq;
    }

    /** Newest message number (0 when there are none). */
    public int getLatestMessageSeq() {
        return messageSeq;
    }

    /** Appends a message and saves messages.txt; false when the array is full. */
    public boolean addMessage(Message message) {
        if (messageCount >= MAX_MESSAGES) return false;
        messages[messageCount++] = message;
        saveMessages();
        return true;
    }

    /**
     * Channel posts newer than afterSeq, oldest first, at most limit of the
     * newest ones (a right-sized array).
     */
    public Message[] getChannelMessages(int afterSeq, int limit) {
        int count = 0;
        for (int i = 0; i < messageCount; i++) {
            if (!(messages[i] instanceof TaskComment) && messages[i].getSeq() > afterSeq) count++;
        }
        int skip = count > limit ? count - limit : 0;
        Message[] result = new Message[count - skip];
        int k = 0;
        int seen = 0;
        for (int i = 0; i < messageCount; i++) {
            if (messages[i] instanceof TaskComment || messages[i].getSeq() <= afterSeq) continue;
            if (seen++ < skip) continue;
            result[k++] = messages[i];
        }
        return result;
    }

    /** Comments under one task, oldest first. */
    public Message[] getCommentsForTask(String taskId) {
        int count = countCommentsFor(taskId);
        Message[] result = new Message[count];
        int k = 0;
        for (int i = 0; i < messageCount; i++) {
            if (messages[i] instanceof TaskComment && messages[i].getThreadId().equalsIgnoreCase(taskId)) {
                result[k++] = messages[i];
            }
        }
        return result;
    }

    /** How many comments a task has (shown on the task card). */
    public int countCommentsFor(String taskId) {
        if (taskId == null) return 0;
        int count = 0;
        for (int i = 0; i < messageCount; i++) {
            if (messages[i] instanceof TaskComment && messages[i].getThreadId().equalsIgnoreCase(taskId)) count++;
        }
        return count;
    }

    /** Channel posts after afterSeq written by someone else (unread for this user). */
    public int countUnreadChannel(int afterSeq, String username) {
        int count = 0;
        for (int i = 0; i < messageCount; i++) {
            Message m = messages[i];
            if (!(m instanceof TaskComment) && m.getSeq() > afterSeq
                    && !m.getAuthorUsername().equalsIgnoreCase(username)) count++;
        }
        return count;
    }

    /** Messages (channel or comments) after afterSeq that @mention this user. */
    public Message[] getMentions(int afterSeq, String username) {
        int count = 0;
        for (int i = 0; i < messageCount; i++) {
            if (messages[i].getSeq() > afterSeq && messages[i].mentions(username)
                    && !messages[i].getAuthorUsername().equalsIgnoreCase(username)) count++;
        }
        Message[] result = new Message[count];
        int k = 0;
        for (int i = 0; i < messageCount; i++) {
            if (messages[i].getSeq() > afterSeq && messages[i].mentions(username)
                    && !messages[i].getAuthorUsername().equalsIgnoreCase(username)) result[k++] = messages[i];
        }
        return result;
    }

    /** Removes the comments of a deleted task (left-shift), then saves. */
    public void deleteCommentsFor(String taskId) {
        int k = 0;
        for (int i = 0; i < messageCount; i++) {
            boolean drop = messages[i] instanceof TaskComment && messages[i].getThreadId().equalsIgnoreCase(taskId);
            if (!drop) messages[k++] = messages[i];
        }
        for (int i = k; i < messageCount; i++) messages[i] = null;
        if (k != messageCount) {
            messageCount = k;
            saveMessages();
        }
    }

    // ---- accessors (expose internal arrays directly for the server layer) ----

    public User[] getUsers() { return users; }
    public int getUserCount() { return userCount; }
    public Department[] getDepartments() { return departments; }
    public int getDepartmentCount() { return departmentCount; }
    public Meeting[] getMeetings() { return meetings; }
    public int getMeetingCount() { return meetingCount; }
    public Task[] getTasks() { return tasks; }
    public int getTaskCount() { return taskCount; }

    // ---- mutation helpers with manual array operations ----

    public synchronized User authenticate(String username, String password) {
        for (int i = 0; i < userCount; i++) {
            User user = users[i];
            if (user.getUsername().equals(username) && passwordMatches(user, password)) {
                if (!user.isPasswordHashed()) {
                    try {
                        updateAccount(user, password, null);
                    } catch (IOException e) {
                        System.err.println("FileManager: could not upgrade a legacy password.");
                    }
                }
                return user;
            }
        }
        return null;
    }

    private static boolean passwordMatches(User user, String password) {
        if (!user.isPasswordHashed()) return user.getPassword().equals(password);
        String[] parts = user.getPassword().split(":", -1);
        if (parts.length != 2 || parts[0].length() != 32 || parts[1].length() != 64) return false;
        try {
            byte[] salt = PASSWORD_HEX.parseHex(parts[0]);
            return MessageDigest.isEqual(PASSWORD_HEX.parseHex(parts[1]), derivePassword(password, salt));
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    private static byte[] derivePassword(String password, byte[] salt) {
        PBEKeySpec key = new PBEKeySpec(password.toCharArray(), salt, 600_000, 256);
        try {
            return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(key).getEncoded();
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("Password protection is unavailable.", e);
        } finally {
            key.clearPassword();
        }
    }

    private static String protectedPassword(String password) {
        byte[] salt = new byte[16];
        PASSWORD_RANDOM.nextBytes(salt);
        return PASSWORD_HEX.formatHex(salt) + ":" + PASSWORD_HEX.formatHex(derivePassword(password, salt));
    }

    public synchronized void updateAccount(User user, String newPassword, String newPhoto) throws IOException {
        boolean hashed = user.isPasswordHashed();
        String credential = user.getPassword();
        if (newPassword != null) {
            credential = protectedPassword(newPassword);
            hashed = true;
        }
        String photo = newPhoto == null ? user.getProfilePhoto() : newPhoto;
        writeUsers(user, credential, hashed, photo);
        user.applyAccountSettings(credential, hashed, photo);
    }

    public boolean usernameExists(String username) {
        for (int i = 0; i < userCount; i++) {
            if (users[i].getUsername().equalsIgnoreCase(username)) return true;
        }
        return false;
    }

    /**
     * Registers a new user and persists users.txt immediately.
     * Returns null when the username is taken or the store is full.
     */
    public synchronized User register(String username, String password, String fullName, String role) throws IOException {
        if (usernameExists(username)) return null;
        if (userCount >= MAX_USERS) return null;
        User user = User.create(username, password, fullName, role);
        user.applyAccountSettings(protectedPassword(password), true, "");
        users[userCount++] = user;
        try {
            writeUsers(null, null, false, null);
        } catch (IOException e) {
            users[--userCount] = null;
            throw e;
        }
        return user;
    }

    public boolean meetingTitleExists(String title) {
        for (int i = 0; i < meetingCount; i++) {
            if (meetings[i].getTitle().equalsIgnoreCase(title)) return true;
        }
        return false;
    }

    public String nextMeetingId() {
        meetingSeq++;
        return "M-" + meetingSeq;
    }

    public String nextTaskId() {
        taskSeq++;
        return "T-" + taskSeq;
    }

    public void addMeeting(Meeting meeting) {
        meetings[meetingCount] = meeting;
        meetingCount++;
        saveMeetings();
    }

    public void addTask(Task task) {
        tasks[taskCount] = task;
        taskCount++;
        saveTasks();
    }

    /** Case-insensitive linear search for a department by name; null when absent. */
    public Department findDepartment(String name) {
        for (int i = 0; i < departmentCount; i++) {
            if (departments[i].getName().equalsIgnoreCase(name)) return departments[i];
        }
        return null;
    }

    /** Finds a department by its stable routing key; null when absent. */
    public Department findDepartmentByKey(String routingKey) {
        if (routingKey == null) return null;
        for (int i = 0; i < departmentCount; i++) {
            if (departments[i].getRoutingKey().equalsIgnoreCase(routingKey.trim())) return departments[i];
        }
        return null;
    }

    /**
     * Resolves any user-supplied department reference (routing key OR current
     * display name) to the owning Department; null when unknown.
     */
    public Department resolveDepartment(String reference) {
        if (reference == null || reference.trim().isEmpty()) return null;
        Department byKey = findDepartmentByKey(reference);
        if (byKey != null) return byKey;
        return findDepartment(reference.trim());
    }

    /**
     * Renames a department's display name and syncs the new name onto every
     * stored task in that department (tasks.txt rewritten) so the board, task
     * cards, review dropdowns, minutes and department pages all agree.
     * Routing keys stay untouched, keeping AI classification intact.
     * Returns the updated Department; throws InvalidDepartmentNameException
     * for bad/duplicate names, DepartmentNotFoundException for a bad key.
     */
    public Department renameDepartment(String routingKey, String newName)
            throws minitai.exception.DepartmentNotFoundException,
                   minitai.exception.InvalidDepartmentNameException {
        Department dept = findDepartmentByKey(routingKey);
        if (dept == null) {
            throw new minitai.exception.DepartmentNotFoundException(
                    "No department with routing key '" + routingKey + "' exists in departments.txt.");
        }
        String clean = newName == null ? "" : newName.trim();
        if (clean.isEmpty()) {
            throw new minitai.exception.InvalidDepartmentNameException(
                    "Department name cannot be blank.");
        }
        if (clean.length() > 30) {
            throw new minitai.exception.InvalidDepartmentNameException(
                    "Department name must be 30 characters or fewer (got " + clean.length() + ").");
        }
        if (clean.contains("|")) {
            throw new minitai.exception.InvalidDepartmentNameException(
                    "Department name cannot contain the '|' character (used by the .txt storage format).");
        }
        for (int i = 0; i < departmentCount; i++) {
            if (departments[i] != dept
                    && departments[i].getName().equalsIgnoreCase(clean)
                    && !departments[i].getName().equalsIgnoreCase(dept.getName())) {
                throw new minitai.exception.InvalidDepartmentNameException(
                        "Another department is already named '" + clean + "'. Names must be unique.");
            }
        }

        String oldName = dept.getName();
        dept.setName(clean);
        // Sync the display name onto every stored task in this department.
        int changed = 0;
        for (int i = 0; i < taskCount; i++) {
            if (tasks[i].getDepartmentName() != null
                    && tasks[i].getDepartmentName().equalsIgnoreCase(oldName)) {
                tasks[i].setDepartmentName(clean);
                changed++;
            }
        }
        saveDepartments();
        if (changed > 0 || !clean.equalsIgnoreCase(oldName)) saveTasks();
        rebuildDepartmentTasks();
        return dept;
    }

    /**
     * Adds a department (management). Its name is also its routing key, which
     * never changes afterwards (renaming only changes the display name).
     * Same rules as renaming: 1-30 characters, no '|', unique name and key.
     */
    public Department addDepartment(String name) throws minitai.exception.InvalidDepartmentNameException {
        String clean = name == null ? "" : name.trim();
        if (clean.isEmpty()) {
            throw new minitai.exception.InvalidDepartmentNameException("Department name cannot be blank.");
        }
        if (clean.length() > 30) {
            throw new minitai.exception.InvalidDepartmentNameException(
                    "Department name must be 30 characters or fewer (got " + clean.length() + ").");
        }
        if (clean.contains("|") || clean.contains(";")) {
            throw new minitai.exception.InvalidDepartmentNameException(
                    "Department name cannot contain '|' or ';' (used by the .txt storage format).");
        }
        for (int i = 0; i < departmentCount; i++) {
            if (departments[i].getName().equalsIgnoreCase(clean) || departments[i].getRoutingKey().equalsIgnoreCase(clean)) {
                throw new minitai.exception.InvalidDepartmentNameException(
                        "A department called '" + clean + "' already exists. Names must be unique.");
            }
        }
        if (departmentCount >= departments.length) {
            throw new minitai.exception.InvalidDepartmentNameException(
                    "A company can have at most " + departments.length + " departments.");
        }
        Department dept = new Department(clean, clean);
        departments[departmentCount++] = dept;
        saveDepartments();
        return dept;
    }

    /**
     * Removes an empty department: it may hold no tasks (open or done), so no
     * task or report loses its department. At least one department stays.
     * Whether people still work in it is checked by the caller (TeamStore).
     */
    public Department removeDepartment(String routingKey)
            throws minitai.exception.DepartmentNotFoundException, minitai.exception.InvalidDepartmentNameException {
        int index = -1;
        for (int i = 0; i < departmentCount; i++) {
            if (departments[i].getRoutingKey().equalsIgnoreCase(routingKey == null ? "" : routingKey.trim())) index = i;
        }
        if (index < 0) {
            throw new minitai.exception.DepartmentNotFoundException(
                    "No department with routing key '" + routingKey + "' exists in departments.txt.");
        }
        Department dept = departments[index];
        if (departmentCount <= 1) {
            throw new minitai.exception.InvalidDepartmentNameException("A company needs at least one department.");
        }
        int used = 0;
        for (int i = 0; i < taskCount; i++) {
            if (tasks[i].getDepartmentName() != null && tasks[i].getDepartmentName().equalsIgnoreCase(dept.getName())) used++;
        }
        if (used > 0) {
            throw new minitai.exception.InvalidDepartmentNameException(dept.getName() + " still has " + used
                    + " task(s). Move them to another department (or delete them) first.");
        }
        for (int i = index; i < departmentCount - 1; i++) departments[i] = departments[i + 1];
        departments[--departmentCount] = null;
        saveDepartments();
        rebuildDepartmentTasks();
        return dept;
    }

    /** Linear search for a user by username (case-insensitive); null when absent. */
    public User findUser(String username) {
        if (username == null) return null;
        for (int i = 0; i < userCount; i++) {
            if (users[i].getUsername().equalsIgnoreCase(username.trim())) return users[i];
        }
        return null;
    }

    /** Linear search for a task by id; null when absent. */
    public Task findTask(String taskId) {
        if (taskId == null) return null;
        for (int i = 0; i < taskCount; i++) {
            if (tasks[i].getTaskId().equalsIgnoreCase(taskId.trim())) return tasks[i];
        }
        return null;
    }

    /** Linear search for a meeting by id; null when absent. */
    public Meeting findMeeting(String meetingId) {
        if (meetingId == null) return null;
        for (int i = 0; i < meetingCount; i++) {
            if (meetings[i].getMeetingId().equalsIgnoreCase(meetingId.trim())) return meetings[i];
        }
        return null;
    }

    /** Returns a right-sized array of the tasks created from one meeting. */
    public Task[] getTasksForMeeting(String meetingId) {
        int count = 0;
        for (int i = 0; i < taskCount; i++) {
            if (meetingId.equals(tasks[i].getMeetingId())) count++;
        }
        Task[] result = new Task[count];
        int n = 0;
        for (int i = 0; i < taskCount; i++) {
            if (meetingId.equals(tasks[i].getMeetingId())) result[n++] = tasks[i];
        }
        return result;
    }

    /**
     * Linear search over meetings: matches the keyword (case-insensitive)
     * against id, title, date, minutes and transcript, newest first.
     * A blank keyword returns every meeting.
     */
    public Meeting[] searchMeetings(String keyword) {
        String q = keyword == null ? "" : keyword.trim().toLowerCase();
        Meeting[] temp = new Meeting[meetingCount];
        int found = 0;
        for (int i = meetingCount - 1; i >= 0; i--) {
            Meeting m = meetings[i];
            if (matchesMeeting(m, q)) {
                temp[found++] = m;
            }
        }
        Meeting[] result = new Meeting[found];
        for (int i = 0; i < found; i++) result[i] = temp[i];
        return result;
    }

    /** Matches the supplied meeting view, which may omit restricted details. */
    public static boolean matchesMeeting(Meeting meeting, String lowerQuery) {
        return lowerQuery.isEmpty() || meeting.getMeetingId().toLowerCase().contains(lowerQuery)
                || meeting.getTitle().toLowerCase().contains(lowerQuery) || meeting.getDate().contains(lowerQuery)
                || meeting.getFormalMinutes().toLowerCase().contains(lowerQuery)
                || meeting.getRawTranscript().toLowerCase().contains(lowerQuery);
    }

    /** Flips a task between PENDING and COMPLETED and saves tasks.txt. */
    public Task toggleTask(String taskId) throws minitai.exception.TaskNotFoundException {
        Task task = findTask(taskId);
        if (task == null) throw new minitai.exception.TaskNotFoundException(taskId);
        task.markCompleted(!task.isCompleted()); // also records / clears the completed date
        saveTasks();
        return task;
    }

    /** Marks one pending task completed (follow-up from a later meeting) and saves tasks.txt. */
    public Task completeTask(String taskId) throws minitai.exception.TaskNotFoundException {
        Task task = findTask(taskId);
        if (task == null) throw new minitai.exception.TaskNotFoundException(taskId);
        if (!task.isCompleted()) {
            task.markCompleted(true);
            saveTasks();
        }
        return task;
    }

    /**
     * Pending tasks sorted most urgent first (fewest days left, then highest
     * priority score) with a selection sort over a plain array.
     */
    public Task[] getOpenTasksByDueDate() {
        Task[] open = new Task[taskCount];
        int n = 0;
        for (int i = 0; i < taskCount; i++) {
            if (!tasks[i].isCompleted()) open[n++] = tasks[i];
        }
        for (int i = 0; i < n - 1; i++) {
            int best = i;
            for (int j = i + 1; j < n; j++) {
                int dj = open[j].getDaysLeft();
                int db = open[best].getDaysLeft();
                if (dj < db || (dj == db && open[j].calculatePriorityScore() > open[best].calculatePriorityScore())) best = j;
            }
            Task tmp = open[i];
            open[i] = open[best];
            open[best] = tmp;
        }
        Task[] result = new Task[n];
        for (int i = 0; i < n; i++) result[i] = open[i];
        return result;
    }

    /** Deletes a task from the global array via left-shifting. */
    public void deleteTask(String taskId) throws minitai.exception.TaskNotFoundException {
        int found = -1;
        for (int i = 0; i < taskCount; i++) {
            if (tasks[i].getTaskId().equalsIgnoreCase(taskId)) { found = i; break; }
        }
        if (found == -1) throw new minitai.exception.TaskNotFoundException(taskId);
        for (int i = found; i < taskCount - 1; i++) {
            tasks[i] = tasks[i + 1];
        }
        tasks[taskCount - 1] = null;
        taskCount--;
        saveTasks();
    }

    /** Reloads task records into per-department arrays after any change. */
    public void rebuildDepartmentTasks() {
        for (int d = 0; d < departmentCount; d++) {
            departments[d].clearTasks();
        }
        for (int i = 0; i < taskCount; i++) {
            Task t = tasks[i];
            Department dept = findDepartment(t.getDepartmentName());
            if (dept == null) continue;
            dept.loadTask(t); // capacity was already checked when the task was committed
        }
    }
}
