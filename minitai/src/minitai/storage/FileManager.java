package minitai.storage;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

import minitai.model.ChatTurn;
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
    public static final String DEPARTMENTS_FILE = "departments.txt";
    public static final String MEETINGS_FILE = "meetings.txt";
    public static final String TASKS_FILE = "tasks.txt";
    public static final String MESSAGES_FILE = "messages.txt";
    public static final String HISTORY_FILE = "task_history.txt";
    public static final String CHAT_FILE = "assistant_chat.txt";
    public static final String UPCOMING_FILE = "upcoming_meetings.txt";
    private static final int MAX_UPCOMING = 200;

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

    private int meetingSeq = 0;
    private int taskSeq = 0;
    private int messageSeq = 0;

    // folder that holds the .txt files ("" = working directory) and the read-only flag
    private final String dataDir;
    private final boolean readOnly;
    // only the main folder keeps users.txt; team and personal folders hold workspace data only
    private final boolean holdsAccounts;

    /** Main workspace: the .txt files in the working directory (also holds users.txt). */
    public FileManager() {
        this("", false);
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
        this.dataDir = dataDir == null ? "" : dataDir;
        this.readOnly = readOnly;
        this.holdsAccounts = holdsAccounts;
        loadAll();
        seedDefaults();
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

    // An escaped field starts with \!; legacy rows used \n for line breaks.
    private static String escape(String s) {
        if (s == null) return "";
        if (s.indexOf('|') < 0 && s.indexOf('\\') < 0 && s.indexOf('\n') < 0 && s.indexOf('\r') < 0) return s;
        return "\\!" + s.replace("\\", "\\\\").replace("|", "\\p")
                .replace("\r", "\\r").replace("\n", "\\n");
    }

    private static String unescape(String s) {
        if (!s.startsWith("\\!")) return s.replace("\\n", "\n");
        StringBuilder decoded = new StringBuilder();
        for (int i = 2; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '\\' && i + 1 < s.length()) {
                char next = s.charAt(++i);
                switch (next) {
                    case '\\': decoded.append('\\'); break;
                    case 'p': decoded.append('|'); break;
                    case 'r': decoded.append('\r'); break;
                    case 'n': decoded.append('\n'); break;
                    default: decoded.append('\\').append(next);
                }
            } else {
                decoded.append(c);
            }
        }
        return decoded.toString();
    }

    /** Legacy scalar fields were read literally. Decode only new-format fields. */
    private static String unescapeScalar(String s) {
        return s.startsWith("\\!") ? unescape(s) : s;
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
            taskSeq = Math.max(taskSeq, parseSeq(p[1].trim(), 'T'));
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
            if (parts.length >= 4) {
                if (userCount == users.length) {
                    User[] larger = new User[users.length * 2];
                    System.arraycopy(users, 0, larger, 0, userCount);
                    users = larger;
                }
                users[userCount] = User.create(parts[0], unescapeScalar(parts[1]), unescapeScalar(parts[2]), parts[3]);
                userCount++;
            }
        }
    }

    private void loadDepartments() {
        String[] lines = readLines(DEPARTMENTS_FILE);
        for (int i = 0; i < lines.length; i++) {
            String line = lines[i].trim();
            if (line.length() == 0) continue;
            String[] parts = line.split("\\|", -1);
            if (departmentCount == departments.length) {
                Department[] larger = new Department[departments.length * 2];
                System.arraycopy(departments, 0, larger, 0, departmentCount);
                departments = larger;
            }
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
            if (parts.length < 5) continue;
            String participants = parts.length >= 6 ? unescape(parts[5]) : "";
            Meeting meeting = new Meeting(parts[0], unescapeScalar(parts[1]), parts[2],
                    unescape(parts[3]), unescape(parts[4]), participants);
            appendMeeting(meeting);
            meetingSeq = Math.max(meetingSeq, parseSeq(meeting.getMeetingId(), 'M'));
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
                Task task = Task.fromType(parts[7].trim(), parts[0], unescapeScalar(parts[1]),
                        unescape(parts[2]), unescapeScalar(parts[3]), parts[4], deadlineDays,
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
                task.setDueDate(due);
                task.setCompletedDate(parts.length >= 11 ? parts[10].trim() : "");
                // Column 12 (optional): assignee username ("" = unassigned).
                task.setAssignee(parts.length >= 12 ? parts[11].trim() : "");
                appendTask(task);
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
        return readTextFile(Path.of(path(filename)));
    }

    /** Reads all nonblank rows from a UTF-8 data file. */
    static String[] readTextFile(Path path) {
        String[] lines = new String[64];
        int count = 0;
        try (BufferedReader reader = Files.newBufferedReader(path, StandardCharsets.UTF_8)) {
            String line;
            while ((line = reader.readLine()) != null) {
                if (line.isBlank()) continue;
                if (count == lines.length) {
                    String[] larger = new String[lines.length * 2];
                    System.arraycopy(lines, 0, larger, 0, count);
                    lines = larger;
                }
                lines[count++] = line;
            }
        } catch (NoSuchFileException e) {
            // A new workspace starts with default data.
        } catch (IOException e) {
            throw new java.io.UncheckedIOException("Could not read " + path.getFileName(), e);
        }
        String[] result = new String[count];
        System.arraycopy(lines, 0, result, 0, count);
        return result;
    }

    // ---- seeding ----

    private void seedDefaults() {
        if (holdsAccounts && userCount == 0) {
            users[userCount++] = User.create("admin", PasswordHash.create("admin123"), "Ahmad Fariz", "Meeting Host / Manager");
            users[userCount++] = User.create("lead", PasswordHash.create("lead123"), "Nurul Aina", "Department Lead");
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
        writeTextFile(Path.of(path(filename)), lines, count);
    }

    /** Writes a complete UTF-8 snapshot before replacing the existing text file. */
    static void writeTextFile(Path destination, String[] lines, int count) {
        Path target = destination.toAbsolutePath();
        Path pending = null;
        try {
            Files.createDirectories(target.getParent());
            pending = Files.createTempFile(target.getParent(), ".minitai-", ".tmp");
            try (BufferedWriter writer = Files.newBufferedWriter(pending, StandardCharsets.UTF_8)) {
                for (int i = 0; i < count; i++) {
                    writer.write(lines[i]);
                    writer.newLine();
                }
            }
            try {
                Files.move(pending, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(pending, target, StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (IOException e) {
            throw new java.io.UncheckedIOException("Could not save " + target.getFileName(), e);
        } finally {
            if (pending != null) {
                try { Files.deleteIfExists(pending); } catch (IOException ignored) { }
            }
        }
    }

    public void saveUsers() {
        String[] lines = new String[userCount];
        for (int i = 0; i < userCount; i++) {
            User u = users[i];
            lines[i] = escape(u.getUsername()) + "|" + escape(u.getPassword()) + "|"
                    + escape(u.getFullName()) + "|" + escape(u.getRole());
        }
        writeLines(USERS_FILE, lines, userCount);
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
                    + "|" + escape(m.getParticipants());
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

    /** Signs a user in and upgrades a legacy password after successful verification. */
    public User authenticate(String username, String password) {
        for (int i = 0; i < userCount; i++) {
            User user = users[i];
            if (!user.getUsername().equalsIgnoreCase(username)) continue;
            String stored = user.getPassword();
            if (!PasswordHash.matches(stored, password)) return null;
            if (PasswordHash.isEncoded(stored)) return user;
            User upgraded = User.create(user.getUsername(), PasswordHash.create(password), user.getFullName(), user.getRole());
            users[i] = upgraded;
            try {
                saveUsers();
            } catch (java.io.UncheckedIOException failure) {
                users[i] = user;
                throw failure;
            }
            return upgraded;
        }
        return null;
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
    public User register(String username, String password, String fullName, String role) {
        if (usernameExists(username)) return null;
        if (userCount >= MAX_USERS) return null;
        User user = User.create(username, PasswordHash.create(password), fullName, role);
        users[userCount++] = user;
        try {
            saveUsers();
        } catch (java.io.UncheckedIOException failure) {
            users[--userCount] = null;
            throw failure;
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

    /** Saves a reviewed meeting and writes the task snapshot once for the whole batch. */
    public void saveReviewedMeeting(Meeting meeting, Task[] reviewed, Task[] closing, int closingCount) {
        int oldTaskCount = taskCount;
        String[] oldCompletedDates = new String[closingCount];
        for (int i = 0; i < closingCount; i++) {
            oldCompletedDates[i] = closing[i].getCompletedDate();
            closing[i].markCompleted(true);
        }
        for (Task task : reviewed) appendTask(task);
        appendMeeting(meeting);
        boolean meetingWritten = false;
        try {
            saveMeetings();
            meetingWritten = true;
            saveTasks();
        } catch (java.io.UncheckedIOException failure) {
            meetings[--meetingCount] = null;
            while (taskCount > oldTaskCount) tasks[--taskCount] = null;
            for (int i = 0; i < closingCount; i++) {
                closing[i].markCompleted(false);
                closing[i].setCompletedDate(oldCompletedDates[i]);
            }
            if (meetingWritten) {
                try { saveMeetings(); } catch (java.io.UncheckedIOException rollback) { failure.addSuppressed(rollback); }
            }
            throw failure;
        }
    }

    public void addMeeting(Meeting meeting) {
        appendMeeting(meeting);
        saveMeetings();
    }

    private void appendMeeting(Meeting meeting) {
        if (meetingCount == meetings.length) {
            Meeting[] larger = new Meeting[meetings.length * 2];
            System.arraycopy(meetings, 0, larger, 0, meetingCount);
            meetings = larger;
        }
        meetings[meetingCount++] = meeting;
    }

    public void addTask(Task task) {
        appendTask(task);
        saveTasks();
    }

    private void appendTask(Task task) {
        if (taskCount == tasks.length) {
            Task[] larger = new Task[tasks.length * 2];
            System.arraycopy(tasks, 0, larger, 0, taskCount);
            tasks = larger;
        }
        tasks[taskCount++] = task;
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
            if (q.isEmpty()
                    || m.getMeetingId().toLowerCase().contains(q)
                    || m.getTitle().toLowerCase().contains(q)
                    || m.getDate().contains(q)
                    || m.getFormalMinutes().toLowerCase().contains(q)
                    || m.getRawTranscript().toLowerCase().contains(q)) {
                temp[found++] = m;
            }
        }
        Meeting[] result = new Meeting[found];
        for (int i = 0; i < found; i++) result[i] = temp[i];
        return result;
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
