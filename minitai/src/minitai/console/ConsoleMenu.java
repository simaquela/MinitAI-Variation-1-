package minitai.console;

import java.io.BufferedReader;
import java.io.FileReader;
import java.io.IOException;
import java.time.LocalDate;
import java.util.Scanner;

import minitai.model.Department;
import minitai.model.Meeting;
import minitai.model.Report;
import minitai.model.Task;
import minitai.model.User;
import minitai.service.AIHelper;
import minitai.service.AnalyzeResult;
import minitai.service.IlmuAiService;
import minitai.service.WorkspaceService;
import minitai.storage.FileManager;

/**
 * Text menu for MinitAI that reads input with Scanner. It runs in the same
 * program as the web GUI and uses the same WorkspaceService, so every
 * business rule and file is shared. Menus differ by role:
 * Meeting Host / Manager sees the meeting and delete options,
 * Department Lead sees only tracking and report options.
 * Invalid input is caught and the menu is shown again (no crashes).
 */
public class ConsoleMenu {

    private static final String LINE = "------------------------------------------------------------";

    private final WorkspaceService workspace;
    private FileManager fileManager; // data of the logged-in user (sample data for guests)
    private final AIHelper aiHelper;
    private final Scanner scanner = new Scanner(System.in);

    public ConsoleMenu(WorkspaceService workspace, AIHelper aiHelper) {
        this.workspace = workspace;
        this.fileManager = workspace.getFileManager();
        this.aiHelper = aiHelper;
    }

    /** Main loop: login / register / quit. Returns when the console has no input. */
    public void run() {
        System.out.println();
        System.out.println("============================================================");
        System.out.println(" MinitAI Console - Meeting Minutes & AI Task Segregation");
        System.out.println(" (The web GUI keeps running while you use this menu.)");
        System.out.println("============================================================");
        if (!aiHelper.isConfigured()) {
            System.out.println("Note: no ILMU_API_KEY in config.txt - AI features will use the offline fallback.");
        }
        while (true) {
            System.out.println();
            System.out.println("MAIN MENU");
            System.out.println(" 1. Login");
            System.out.println(" 2. Register a new account");
            System.out.println(" 3. Login as guest (read-only sample data)");
            System.out.println(" 0. Quit MinitAI (also stops the web server)");
            Integer choice = readInt("Choose an option: ", 0, 3);
            if (choice == null) {
                System.out.println("No console input available - the web server keeps running.");
                return;
            }
            switch (choice) {
                case 1: login(); break;
                case 2: register(); break;
                case 3: openUserMenu(workspace.loginAsGuest()); break;
                default:
                    System.out.println("Goodbye. All data is already saved in the .txt files.");
                    System.exit(0);
            }
        }
    }

    // ---------------- accounts ----------------

    private void login() {
        String username = readLine("Username: ");
        String password = readLine("Password: ");
        if (username == null || password == null) return;
        try {
            User user = workspace.login(username, password);
            openUserMenu(user);
        } catch (Exception e) {
            printError(e);
        }
    }

    private void register() {
        String username = readLine("Choose a username (no spaces): ");
        String password = readLine("Choose a password (min. 6 characters): ");
        String fullName = readLine("Full name: ");
        System.out.println("Role: 1. Meeting Host / Manager   2. Department Lead");
        Integer role = readInt("Choose role: ", 1, 2);
        if (username == null || password == null || fullName == null || role == null) return;
        try {
            User user = workspace.register(username, password, fullName,
                    role == 1 ? "Meeting Host / Manager" : "Department Lead");
            System.out.println("Account created for " + user.getFullName() + " (" + user.getRole() + "). You can log in now.");
        } catch (Exception e) {
            printError(e);
        }
    }

    // ---------------- role menus ----------------

    /** Picks the user's data (real or sample, via polymorphic isGuest()) and shows their menu. */
    private void openUserMenu(User user) {
        System.out.println(user.getWelcomeMessage());
        fileManager = workspace.dataFor(user);
        userMenu(user);
        fileManager = workspace.getFileManager();
    }

    /** Shows the menu for the logged-in user until they log out. */
    private void userMenu(User user) {
        while (true) {
            System.out.println();
            System.out.println(user.getRole().toUpperCase() + " MENU - " + user.getFullName());
            System.out.println(" 1. View department task board");
            System.out.println(" 2. View meeting history");
            System.out.println(" 3. Search meetings");
            System.out.println(" 4. View a meeting's minutes and tasks");
            if (user.canEditTasks()) {
                System.out.println(" 5. Mark a task completed / pending");
            }
            System.out.println(" 6. Export a meeting report to file");
            System.out.println(" 7. Export the department summary report to file");
            if (user.canManageMeetings()) {
                System.out.println(" 8. New meeting: analyze a transcript with ILMU AI");
                System.out.println(" 9. Delete a task");
            }
            System.out.println("10. Today's focus: overdue and due-soon tasks");
            System.out.println("11. Ask MinitAI a question about past meetings");
            System.out.println(" 0. Logout");
            Integer choice = readInt("Choose an option: ", 0, 11);
            if (choice == null) return;
            try {
                switch (choice) {
                    case 1: showBoard(); break;
                    case 2: showHistory(fileManager.searchMeetings("")); break;
                    case 3: searchMeetings(); break;
                    case 4: showMeeting(); break;
                    case 5: toggleTask(user); break;
                    case 6: exportMeetingReport(user); break;
                    case 7: printReport(workspace.exportSummaryReport(user)); break;
                    case 8: newMeeting(user); break;   // a Department Lead gets UnauthorizedActionException
                    case 9: deleteTask(user); break;   // a Department Lead gets UnauthorizedActionException
                    case 10: showFocus(); break;
                    case 11: askQuestion(user); break;
                    default:
                        System.out.println("Logged out.");
                        return;
                }
            } catch (Exception e) {
                printError(e);
            }
        }
    }

    // ---------------- viewing ----------------

    /** Prints every department with its tasks (priority uses polymorphism). */
    private void showBoard() {
        fileManager.rebuildDepartmentTasks();
        Department[] departments = fileManager.getDepartments();
        for (int d = 0; d < fileManager.getDepartmentCount(); d++) {
            Department dept = departments[d];
            System.out.println(LINE);
            System.out.println(dept.getName() + "  [" + dept.getPendingCount() + "/" + Department.CAPACITY
                    + " pending" + (dept.isFull() ? " - FULL" : "") + "]");
            if (dept.getTaskCount() == 0) {
                System.out.println("   (no tasks)");
            }
            for (int i = 0; i < dept.getTaskCount(); i++) {
                printTask(dept.getTasks()[i]);
            }
        }
        System.out.println(LINE);
    }

    private static void printTask(Task t) {
        System.out.println(String.format("   %-6s %-9s %-10s P%-3d %s", t.getTaskId(), t.getTaskType(),
                t.getStatus(), t.calculatePriorityScore(), t.getTitle()));
        System.out.println("          " + t.getDeadlineWarning());
    }

    /** Overdue, due-today and due-this-week tasks, most urgent first (sorted in FileManager). */
    private void showFocus() {
        Task[] open = fileManager.getOpenTasksByDueDate();
        System.out.println(LINE);
        System.out.println("TODAY'S FOCUS - " + Task.today());
        System.out.println(LINE);
        String[] buckets = {"OVERDUE", "TODAY", "THIS_WEEK"};
        String[] labels = {"Overdue", "Due today", "Due in the next 7 days"};
        int shown = 0;
        for (int b = 0; b < buckets.length; b++) {
            int inBucket = 0;
            for (int i = 0; i < open.length; i++) {
                if (!buckets[b].equals(open[i].getDueBucket())) continue;
                if (inBucket == 0) System.out.println(labels[b] + ":");
                System.out.println(String.format("   %-6s %-12s due %s  %s", open[i].getTaskId(),
                        open[i].getDepartmentName(), open[i].getDueDate(), open[i].getTitle()));
                inBucket++;
                shown++;
            }
        }
        if (shown == 0) System.out.println("Nothing overdue or due this week. Well done!");
        System.out.println(LINE);
    }

    /** "Ask MinitAI": a question answered from the stored meetings and tasks. */
    private void askQuestion(User user) throws Exception {
        String question = readLine("Your question (e.g. 'Bila deadline invois Client ABC?'): ");
        if (question == null) return;
        System.out.println("Searching meetings and asking ILMU AI, please wait...");
        minitai.service.AskResult result = workspace.ask(user, question);
        if (result.getFallbackMessage() != null) System.out.println("*** " + result.getFallbackMessage());
        System.out.println(LINE);
        System.out.println(result.getAnswer());
        System.out.println(LINE);
        if (result.getSourceCount() > 0) {
            System.out.print("Sources:");
            for (int i = 0; i < result.getSourceCount(); i++) {
                System.out.print(" " + result.getSourceId(i) + (result.isSourceCited(i) ? "*" : ""));
            }
            System.out.println("   (* = cited in the answer)");
        }
    }

    private void showHistory(Meeting[] meetings) {
        if (meetings.length == 0) {
            System.out.println("No meetings found.");
            return;
        }
        for (int i = 0; i < meetings.length; i++) {
            Meeting m = meetings[i];
            System.out.println(String.format(" %-6s %-12s %s  (%d tasks)", m.getMeetingId(), m.getDate(),
                    m.getTitle(), fileManager.getTasksForMeeting(m.getMeetingId()).length));
        }
    }

    private void searchMeetings() {
        String keyword = readLine("Keyword (title, date, minutes or transcript): ");
        if (keyword == null) return;
        showHistory(fileManager.searchMeetings(keyword));
    }

    private void showMeeting() {
        String id = readLine("Meeting ID (e.g. M-1): ");
        if (id == null) return;
        Meeting m = fileManager.findMeeting(id);
        if (m == null) {
            printError(new minitai.exception.MeetingNotFoundException(id));
            return;
        }
        System.out.println(LINE);
        System.out.println(m.getMeetingId() + " | " + m.getTitle() + " | " + m.getDate());
        System.out.println(LINE);
        System.out.println(m.getFormalMinutes());
        System.out.println(LINE);
        Task[] tasks = fileManager.getTasksForMeeting(m.getMeetingId());
        for (int i = 0; i < tasks.length; i++) printTask(tasks[i]);
    }

    // ---------------- task actions ----------------

    private void toggleTask(User user) throws Exception {
        WorkspaceService.requireEditor(user);   // a Guest is rejected before any input
        String id = readLine("Task ID (e.g. T-3): ");
        if (id == null) return;
        Task t = workspace.toggleTask(user, id);
        System.out.println(t.getTaskId() + " is now " + t.getStatus() + ".");
    }

    private void deleteTask(User user) throws Exception {
        WorkspaceService.requireManager(user, "delete tasks");
        String id = readLine("Task ID to delete: ");
        if (id == null) return;
        String confirm = readLine("Type YES to delete " + id + ": ");
        if (!"YES".equals(confirm)) {
            System.out.println("Cancelled.");
            return;
        }
        workspace.deleteTask(user, id);
        System.out.println("Task " + id + " deleted.");
    }

    // ---------------- reports ----------------

    private void exportMeetingReport(User user) throws Exception {
        String id = readLine("Meeting ID (e.g. M-1): ");
        if (id == null) return;
        printReport(workspace.exportMeetingReport(user, id));
    }

    private static void printReport(Report report) {
        System.out.println(report.getContent());
        System.out.println("Report saved to " + report.getFilePath());
    }

    // ---------------- new meeting (AI feature) ----------------

    /** Collects a transcript, runs the AI analysis, lets the user review, then commits. */
    private void newMeeting(User user) throws Exception {
        WorkspaceService.requireManager(user, "create meetings"); // check the role before asking for input
        String title = readLine("Meeting title: ");
        if (title == null) return;
        String date = readLine("Date (YYYY-MM-DD, Enter for today): ");
        if (date == null) return;
        if (date.trim().isEmpty()) date = LocalDate.now().toString();
        String people = readLine("Participants, comma separated (Enter to skip): ");
        if (people == null) return;
        String[] participants = splitNames(people);

        System.out.println("Transcript source: 1. Type it here   2. Load a .txt file");
        Integer source = readInt("Choose: ", 1, 2);
        if (source == null) return;
        String transcript = source == 1 ? readMultiline() : readTranscriptFile();
        if (transcript == null) return;

        System.out.println("Analyzing with ILMU AI, please wait...");
        AnalyzeResult result = workspace.analyze(user, transcript, title, participants, "en");
        if (result.getFallbackMessage() != null) {
            System.out.println();
            System.out.println("*** " + result.getFallbackMessage());
        }
        System.out.println(LINE);
        System.out.println("FORMAL MINUTES (" + (IlmuAiService.SOURCE_LIVE.equals(result.getAiSource())
                ? "ILMU AI" : "offline fallback") + ")");
        System.out.println(LINE);
        System.out.println(result.getFormalMinutes());

        // Follow-up: earlier open tasks this meeting reports as finished.
        String[] closeIds = new String[result.getFollowUpCount()];
        int closeCount = 0;
        if (result.getFollowUpCount() > 0) {
            System.out.println(LINE);
            System.out.println("EARLIER TASKS REPORTED DONE IN THIS MEETING");
            for (int i = 0; i < result.getFollowUpCount(); i++) {
                Task earlier = fileManager.findTask(result.getFollowUpIds()[i]);
                System.out.println(String.format(" %d. %s %s", i + 1, result.getFollowUpIds()[i],
                        earlier == null ? "" : earlier.getTitle()));
                String ev = result.getFollowUpEvidence()[i];
                if (ev != null && !ev.isEmpty()) System.out.println("      \"" + ev + "\"");
            }
            String answer = readLine("Mark them completed on commit? Y = all, N = none, or numbers like 1,3: ");
            if (answer == null) return;
            answer = answer.trim().toUpperCase();
            for (int i = 0; i < result.getFollowUpCount(); i++) {
                boolean pick = "Y".equals(answer) || answer.isEmpty();
                String[] nums = answer.split("[,\\s]+");
                for (int k = 0; k < nums.length; k++) {
                    if (nums[k].equals(String.valueOf(i + 1))) pick = true;
                }
                if (pick) closeIds[closeCount++] = result.getFollowUpIds()[i];
            }
            System.out.println(closeCount + " earlier task(s) will be closed on commit.");
        }

        // copy the AI tasks into a review array that the user can edit
        Task[] drafts = new Task[result.getTaskCount()];
        int count = result.getTaskCount();
        for (int i = 0; i < count; i++) drafts[i] = result.getTasks()[i];

        while (true) {
            System.out.println(LINE);
            System.out.println("AI-RECOMMENDED TASKS (review before saving)");
            for (int i = 0; i < count; i++) {
                Task t = drafts[i];
                System.out.println(String.format(" %d. [%s | %s | %d days, due %s] %s", i + 1,
                        t.getDepartmentName(), t.getTaskType(), t.getDeadlineDays(),
                        Task.addDays(date, t.getDeadlineDays()), t.getTitle()));
            }
            System.out.println(" C. Commit   E. Edit a task   R. Remove a task   X. Cancel");
            String action = readLine("Choose: ");
            if (action == null) return;
            action = action.trim().toUpperCase();
            if ("C".equals(action)) {
                String participantLine = String.join(";", participants);
                Meeting saved = workspace.commitMeeting(user, title, date, transcript,
                        result.getFormalMinutes(), participantLine, drafts, count, closeIds, closeCount);
                System.out.println("Saved meeting " + saved.getMeetingId() + " with its tasks.");
                return;
            } else if ("E".equals(action) && count > 0) {
                Integer n = readInt("Task number: ", 1, count);
                if (n == null) return;
                drafts[n - 1] = editTask(drafts[n - 1]);
            } else if ("R".equals(action) && count > 0) {
                Integer n = readInt("Task number: ", 1, count);
                if (n == null) return;
                for (int i = n - 1; i < count - 1; i++) drafts[i] = drafts[i + 1]; // left shift
                drafts[count - 1] = null;
                count--;
            } else if ("X".equals(action)) {
                System.out.println("Cancelled - nothing was saved.");
                return;
            } else {
                System.out.println("Please choose C, E, R or X.");
            }
        }
    }

    /** Lets the user change a draft task's title, department, type and deadline. */
    private Task editTask(Task t) {
        String title = readLine("Title [" + t.getTitle() + "]: ");
        if (title == null) return t;
        System.out.println("Department: 1. Marketing  2. Finance  3. Engineering  4. Operations  (Enter = keep)");
        String dept = readLine("Department [" + t.getDepartmentName() + "]: ");
        System.out.println("Type: 1. URGENT  2. CLIENT  3. ROUTINE  (Enter = keep)");
        String type = readLine("Type [" + t.getTaskType() + "]: ");
        String days = readLine("Deadline in days [" + t.getDeadlineDays() + "]: ");

        String[] deptNames = Department.ROUTING_KEYS;
        String[] typeNames = {"URGENT", "CLIENT", "ROUTINE"};
        String newDept = t.getDepartmentName();
        String newType = t.getTaskType();
        int newDays = t.getDeadlineDays();
        try {
            if (dept != null && !dept.trim().isEmpty()) newDept = deptNames[Integer.parseInt(dept.trim()) - 1];
            if (type != null && !type.trim().isEmpty()) newType = typeNames[Integer.parseInt(type.trim()) - 1];
            if (days != null && !days.trim().isEmpty()) newDays = Math.max(1, Integer.parseInt(days.trim()));
        } catch (NumberFormatException | ArrayIndexOutOfBoundsException e) {
            System.out.println("Invalid number - unchanged fields kept.");
        }
        // a new type means a different subclass, so rebuild the task through the factory
        return Task.fromType(newType, t.getTaskId(), title.trim().isEmpty() ? t.getTitle() : title.trim(),
                t.getDescription(), newDept, null, newDays, "PENDING", t.getNotes());
    }

    // ---------------- input helpers ----------------

    /** Reads lines until a line containing only END. */
    private String readMultiline() {
        System.out.println("Type or paste the transcript. Finish with a line containing only END.");
        StringBuilder sb = new StringBuilder();
        while (true) {
            String line = readLine("");
            if (line == null) return null;
            if ("END".equals(line.trim())) break;
            sb.append(line).append('\n');
        }
        return sb.toString().trim();
    }

    /** Reads a transcript from a .txt file. */
    private String readTranscriptFile() {
        String path = readLine("Path to the .txt file: ");
        if (path == null) return null;
        StringBuilder sb = new StringBuilder();
        try (BufferedReader br = new BufferedReader(new FileReader(path.trim()))) {
            String line;
            while ((line = br.readLine()) != null) sb.append(line).append('\n');
        } catch (IOException e) {
            System.out.println("[FileNotFound] Cannot read '" + path.trim() + "'.");
            return null;
        }
        return sb.toString().trim();
    }

    private static String[] splitNames(String text) {
        String[] raw = text.split(",");
        String[] temp = new String[raw.length];
        int count = 0;
        for (int i = 0; i < raw.length; i++) {
            String name = raw[i].trim();
            if (!name.isEmpty() && !name.contains("|") && name.length() <= 60) temp[count++] = name;
        }
        String[] names = new String[count];
        for (int i = 0; i < count; i++) names[i] = temp[i];
        return names;
    }

    /** Prints a prompt and reads one line; null when the console has no more input. */
    private String readLine(String prompt) {
        System.out.print(prompt);
        if (!scanner.hasNextLine()) return null;
        return scanner.nextLine();
    }

    /** Reads a whole number in [min, max], asking again on invalid input. */
    private Integer readInt(String prompt, int min, int max) {
        while (true) {
            String text = readLine(prompt);
            if (text == null) return null;
            try {
                int value = Integer.parseInt(text.trim());
                if (value >= min && value <= max) return value;
                System.out.println("Please enter a number from " + min + " to " + max + ".");
            } catch (NumberFormatException e) {
                System.out.println("'" + text.trim() + "' is not a number. Please try again.");
            }
        }
    }

    /** Shows a caught exception by its class name and message. */
    private static void printError(Exception e) {
        System.out.println("[" + e.getClass().getSimpleName() + "] " + e.getMessage());
    }
}
