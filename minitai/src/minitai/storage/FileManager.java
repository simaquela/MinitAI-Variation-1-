package minitai.storage;

import java.io.BufferedReader;
import java.io.FileReader;
import java.io.FileWriter;
import java.io.PrintWriter;

import minitai.model.Department;
import minitai.model.Meeting;
import minitai.model.Task;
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

    // ---- capacity-bounded arrays ----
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

    private int meetingSeq = 0;
    private int taskSeq = 0;

    public FileManager() {
        loadAll();
        seedDefaults();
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
        loadUsers();
        loadDepartments();
        loadMeetings();
        loadTasks();
    }

    private void loadUsers() {
        String[] lines = readLines(USERS_FILE);
        for (int i = 0; i < lines.length; i++) {
            String[] parts = lines[i].split("\\|", -1);
            if (parts.length >= 4) {
                users[userCount] = new User(parts[0], parts[1], parts[2], parts[3]);
                userCount++;
            }
        }
    }

    private void loadDepartments() {
        String[] lines = readLines(DEPARTMENTS_FILE);
        for (int i = 0; i < lines.length; i++) {
            String name = lines[i].trim();
            if (name.length() > 0) {
                departments[departmentCount] = new Department(name);
                departmentCount++;
            }
        }
    }

    private void loadMeetings() {
        String[] lines = readLines(MEETINGS_FILE);
        for (int i = 0; i < lines.length; i++) {
            String[] parts = lines[i].split("\\|", -1);
            if (parts.length >= 5) {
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
                tasks[taskCount] = Task.fromType(parts[7].trim(), parts[0], parts[1],
                        unescape(parts[2]), parts[3], parts[4], deadlineDays,
                        "COMPLETED".equalsIgnoreCase(parts[5].trim()) ? "COMPLETED" : "PENDING");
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

    private static String[] readLines(String filename) {
        String[] temp = new String[5000];
        int count = 0;
        try {
            BufferedReader br = new BufferedReader(new FileReader(filename));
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
        } catch (Exception ignored) {
            // file missing — callers seed defaults
        }
        String[] result = new String[count];
        for (int i = 0; i < count; i++) result[i] = temp[i];
        return result;
    }

    // ---- seeding ----

    private void seedDefaults() {
        if (userCount == 0) {
            users[userCount++] = new User("admin", "admin123", "Ahmad Fariz", "Meeting Host");
            users[userCount++] = new User("lead", "lead123", "Nurul Aina", "Department Lead");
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

    private static void writeLines(String filename, String[] lines, int count) {
        try {
            PrintWriter pw = new PrintWriter(new FileWriter(filename));
            try {
                for (int i = 0; i < count; i++) {
                    pw.println(lines[i]);
                }
            } finally {
                pw.close();
            }
        } catch (Exception e) {
            System.err.println("FileManager: failed writing " + filename + ": " + e.getMessage());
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
            lines[i] = escape(departments[i].getName());
        }
        writeLines(DEPARTMENTS_FILE, lines, departmentCount);
    }

    public void saveMeetings() {
        String[] lines = new String[meetingCount];
        for (int i = 0; i < meetingCount; i++) {
            Meeting m = meetings[i];
            lines[i] = escape(m.getMeetingId()) + "|" + escape(m.getTitle()) + "|" + escape(m.getDate())
                    + "|" + escape(m.getRawTranscript()) + "|" + escape(m.getFormalMinutes());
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
                    + "|" + escape(t.getStatus()) + "|" + t.getDeadlineDays() + "|" + t.getTaskType();
        }
        writeLines(TASKS_FILE, lines, taskCount);
    }

    public void persistAll() {
        saveUsers();
        saveDepartments();
        saveMeetings();
        saveTasks();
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

    public User authenticate(String username, String password) {
        for (int i = 0; i < userCount; i++) {
            if (users[i].getUsername().equals(username) && users[i].getPassword().equals(password)) {
                return users[i];
            }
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
        User user = new User(username, password, fullName, role);
        users[userCount] = user;
        userCount++;
        saveUsers();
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

    /** Toggles a task status across all departments; throws when absent. */
    public Task toggleTask(String taskId) throws minitai.exception.TaskNotFoundException {
        Task toggled = null;
        for (int i = 0; i < taskCount; i++) {
            if (tasks[i].getTaskId().equals(taskId)) {
                if ("PENDING".equals(tasks[i].getStatus())) tasks[i].setStatus("COMPLETED");
                else tasks[i].setStatus("PENDING");
                toggled = tasks[i];
                break;
            }
        }
        if (toggled == null) throw new minitai.exception.TaskNotFoundException(taskId);
        saveTasks();
        return toggled;
    }

    /** Deletes a task from the global array via left-shifting. */
    public void deleteTask(String taskId) throws minitai.exception.TaskNotFoundException {
        int found = -1;
        for (int i = 0; i < taskCount; i++) {
            if (tasks[i].getTaskId().equals(taskId)) { found = i; break; }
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
            if (dept.getTaskCount() >= Department.CAPACITY) continue; // overflow guarded on commit
            try {
                dept.addTask(t);
            } catch (minitai.exception.DepartmentCapacityExceededException e) {
                // already guarded above
            }
        }
    }
}
