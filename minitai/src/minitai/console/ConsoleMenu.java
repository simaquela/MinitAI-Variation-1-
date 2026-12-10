package minitai.console;

import minitai.storage.TextFiles;
import java.nio.file.Path;
import java.io.BufferedReader;
import java.io.IOException;
import java.time.LocalDate;
import java.util.Scanner;

import minitai.model.Department;
import minitai.model.Meeting;
import minitai.model.Message;
import minitai.model.Report;
import minitai.model.Task;
import minitai.model.TaskEvent;
import minitai.model.Team;
import minitai.model.TeamMember;
import minitai.model.TeamWorkspace;
import minitai.model.User;
import minitai.model.Workspace;
import minitai.service.AIHelper;
import minitai.service.AnalyzeResult;
import minitai.service.IlmuAiService;
import minitai.service.WorkspaceService;
import minitai.storage.FileManager;

/**
 * Text menu for MinitAI that reads input with Scanner. It runs in the same
 * program as the web GUI and uses the same WorkspaceService, so every
 * business rule and file is shared. The user works in one workspace at a
 * time (one of their companies) and can switch. Menus differ by role in that
 * workspace: a manager sees the meeting and delete options, a member sees
 * tracking, comments and the team channel, a guest only views.
 * Invalid input is caught and the menu is shown again (no crashes).
 */
public class ConsoleMenu {

    private static final String LINE = "------------------------------------------------------------";

    private final WorkspaceService workspace;
    private FileManager fileManager; // data of the current workspace (sample data for guests)
    private Workspace current;       // workspace the logged-in user is working in
    private final AIHelper aiHelper;
    private final Scanner scanner = new Scanner(System.in, java.nio.charset.StandardCharsets.UTF_8);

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

    /**
     * Opens the user's first company (the sample for guests) and shows the
     * menu. An account without a company can only join or create one first.
     */
    private void openUserMenu(User user) {
        System.out.println(user.getWelcomeMessage());
        Workspace first = workspace.defaultWorkspaceFor(user);
        while (first == null) {
            System.out.println("You are not in a company yet.");
            System.out.println(" J. Join a company with an invite code");
            if (user.canCreateTeams()) System.out.println(" C. Create a company (you become its management)");
            System.out.println(" 0. Logout");
            String answer = readLine("Choose: ");
            if (answer == null || answer.trim().equals("0")) return;
            try {
                if (answer.trim().equalsIgnoreCase("J")) {
                    first = workspace.joinTeam(user, readLine("Invite code: "));
                    System.out.println("You joined " + first.getName() + ". Management will place you in a department.");
                } else if (answer.trim().equalsIgnoreCase("C")) {
                    first = workspace.createTeam(user, readLine("Company name: "));
                    System.out.println("Created " + first.getName() + ". Invite code: "
                            + ((TeamWorkspace) first).getTeam().getInviteCode());
                }
            } catch (Exception e) {
                printError(e);
            }
        }
        useWorkspace(first);
        userMenu(user);
        current = null;
        fileManager = workspace.getFileManager();
    }

    private void useWorkspace(Workspace ws) {
        current = ws;
        fileManager = ws.getData();
    }

    /** Shows the menu for the logged-in user until they log out. */
    private void userMenu(User user) {
        while (true) {
            System.out.println();
            String role = current.roleOf(user);
            System.out.println(user.getRole().toUpperCase() + " MENU - " + user.getFullName());
            int unread = workspace.unreadFor(user, current);
            System.out.println("Workspace: " + current.getName() + (role.isEmpty() ? "" : " (" + role + ")")
                    + (unread > 0 ? " - " + unread + " unread channel message(s)" : ""));
            System.out.println(" 1. View department task board");
            System.out.println(" 2. View meeting history");
            System.out.println(" 3. Search meetings");
            System.out.println(" 4. View a meeting's minutes and tasks");
            if (current.canEdit(user)) {
                System.out.println(" 5. Mark a task completed / pending");
            }
            System.out.println(" 6. Export a meeting report to file");
            System.out.println(" 7. Export the department summary report to file");
            if (current.canManage(user)) {
                System.out.println(" 8. New meeting: analyze a transcript with ILMU AI");
                System.out.println(" 9. Delete a task");
            }
            System.out.println("10. Today's focus: overdue and due-soon tasks");
            System.out.println("11. Ask MinitAI a question about past meetings");
            System.out.println("12. Switch workspace / create or join a team");
            if (current.hasChannel()) {
                System.out.println("13. Team channel: read and post messages");
            }
            System.out.println("14. Task comments: read or add a comment");
            if (current.hasChannel()) {
                System.out.println("15. Team members" + (current.canManage(user) ? " and invite code" : ""));
            }
            System.out.println("16. My tasks" + (current.canEdit(user) ? " / assign a task to someone" : ""));
            System.out.println("17. Productivity insights (completion, on-time, overdue)");
            System.out.println("18. Share a meeting follow-up (WhatsApp / e-mail text)");
            if (current.canManage(user)) {
                System.out.println("19. Edit a saved task (title, due date, notes)");
            }
            System.out.println("20. Ask Lambtae, the assistant (answers + one-click actions)");
            if (current.canManage(user)) {
                System.out.println("21. Load demo meetings (sample history to try the AI features)");
            }
            System.out.println("22. Upcoming meetings" + (current.canManage(user) ? ": list, plan, draft an agenda or remove" : ""));
            System.out.println("23. Weekly progress report (saved to reports/)");
            System.out.println("24. Export the calendar (.ics) of planned meetings and due dates");
            if (current.canEdit(user)) {
                System.out.println("25. Submit work for a task (AI review, then a manager approves it)");
            }
            if (current.canManage(user)) {
                System.out.println("26. Review submitted work / set review criteria");
            }
            System.out.println(" 0. Logout");
            Integer choice = readInt("Choose an option: ", 0, 26);
            if (choice == null) return;
            try {
                switch (choice) {
                    case 1: showBoard(user); break;
                    case 2: showHistory(user, workspace.searchMeetings(user, current, "")); break;
                    case 3: searchMeetings(user); break;
                    case 4: showMeeting(user); break;
                    case 5: toggleTask(user); break;
                    case 6: exportMeetingReport(user); break;
                    case 7: printReport(workspace.exportSummaryReport(user, current)); break;
                    case 8: newMeeting(user); break;   // a Department Lead gets UnauthorizedActionException
                    case 9: deleteTask(user); break;   // a Department Lead gets UnauthorizedActionException
                    case 10: showFocus(user); break;
                    case 11: askQuestion(user); break;
                    case 12: switchWorkspace(user); break;
                    case 13: teamChannel(user); break;
                    case 14: taskComments(user); break;
                    case 15: teamMembers(user); break;
                    case 16: myTasks(user); break;
                    case 17: showInsights(user); break;
                    case 18: shareFollowUp(user); break;
                    case 19: editSavedTask(user); break;
                    case 20: chatWithAssistant(user); break;
                    case 21: loadDemoMeetings(user); break; // members get UnauthorizedActionException
                    case 22: upcomingMeetings(user); break;
                    case 23: weeklyReport(user); break;
                    case 24: exportCalendar(user); break;
                    case 25: submitWork(user); break;      // guests get UnauthorizedActionException
                    case 26: reviewWork(user); break;      // members get UnauthorizedActionException
                    default:
                        System.out.println("Logged out.");
                        return;
                }
            } catch (minitai.exception.NoCompanyException e) {
                // the company this menu was showing is gone: show why, then log out
                printError(e);
                System.out.println("Logged out.");
                return;
            } catch (Exception e) {
                printError(e);
            }
        }
    }

    // ---------------- viewing ----------------

    /** Prints the departments this caller can read, with polymorphic task priorities. */
    private void showBoard(User user) {
        fileManager.rebuildDepartmentTasks();
        Department[] departments = fileManager.getDepartments();
        for (int d = 0; d < fileManager.getDepartmentCount(); d++) {
            Department dept = departments[d];
            if (!current.canSeeDepartment(user, dept.getRoutingKey())) continue;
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
    private void showFocus(User user) {
        Task[] open = fileManager.getOpenTasksByDueDate();
        open = WorkspaceService.visibleTasks(user, current, open, open.length);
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
        minitai.service.AskResult result = workspace.ask(user, current, question);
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

    private void showHistory(User user, Meeting[] meetings) {
        if (meetings.length == 0) {
            System.out.println("No meetings found.");
            return;
        }
        for (int i = 0; i < meetings.length; i++) {
            Meeting m = meetings[i];
            System.out.println(String.format(" %-6s %-12s %s  (%d tasks)", m.getMeetingId(), m.getDate(),
                    m.getTitle(), visibleMeetingTasks(user, m).length));
        }
    }

    private Task[] visibleMeetingTasks(User user, Meeting meeting) {
        Task[] tasks = fileManager.getTasksForMeeting(meeting.getMeetingId());
        return WorkspaceService.visibleTasks(user, current, tasks, tasks.length);
    }

    private void searchMeetings(User user) {
        String keyword = readLine("Keyword (title, date, minutes or transcript): ");
        if (keyword == null) return;
        showHistory(user, workspace.searchMeetings(user, current, keyword));
    }

    private void showMeeting(User user) {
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
        System.out.println(WorkspaceService.visibleMeeting(user, current, m).getFormalMinutes());
        System.out.println(LINE);
        Task[] tasks = visibleMeetingTasks(user, m);
        for (int i = 0; i < tasks.length; i++) printTask(tasks[i]);
    }

    // ---------------- task actions ----------------

    private void toggleTask(User user) throws Exception {
        WorkspaceService.requireEditor(user, current);   // a Guest is rejected before any input
        String id = readLine("Task ID (e.g. T-3): ");
        if (id == null) return;
        Task t = workspace.toggleTask(user, current, id);
        System.out.println(t.getTaskId() + " is now " + t.getStatus() + ".");
    }

    private void deleteTask(User user) throws Exception {
        WorkspaceService.requireManager(user, current, "delete tasks");
        String id = readLine("Task ID to delete: ");
        if (id == null) return;
        String confirm = readLine("Type YES to delete " + id + ": ");
        if (!"YES".equals(confirm)) {
            System.out.println("Cancelled.");
            return;
        }
        workspace.deleteTask(user, current, id);
        System.out.println("Task " + id + " deleted.");
    }

    // ---------------- reports ----------------

    private void exportMeetingReport(User user) throws Exception {
        String id = readLine("Meeting ID (e.g. M-1): ");
        if (id == null) return;
        printReport(workspace.exportMeetingReport(user, current, id));
    }

    private static void printReport(Report report) {
        System.out.println(report.getContent());
        System.out.println("Report saved to " + report.getFilePath());
    }

    // ---------------- new meeting (AI feature) ----------------

    /** Collects a transcript, runs the AI analysis, lets the user review, then commits. */
    private void newMeeting(User user) throws Exception {
        WorkspaceService.requireManager(user, current, "create meetings"); // check the role before asking for input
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
        AnalyzeResult result = workspace.analyze(user, current, transcript, title, participants, "en");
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
                System.out.println(String.format(" %d. [%s | %s | %d days, due %s] %s%s", i + 1,
                        t.getDepartmentName(), t.getTaskType(), t.getDeadlineDays(),
                        Task.addDays(date, t.getDeadlineDays()), t.getTitle(),
                        t.getAssignee().isEmpty() ? "" : "  -> " + workspace.displayNameIn(current, t.getAssignee())));
            }
            System.out.println(" C. Commit   E. Edit a task   R. Remove a task   X. Cancel");
            String action = readLine("Choose: ");
            if (action == null) return;
            action = action.trim().toUpperCase();
            if ("C".equals(action)) {
                String participantLine = String.join(";", participants);
                Meeting saved;
                try {
                    saved = workspace.commitMeeting(user, current, title, date, transcript,
                            result.getFormalMinutes(), participantLine, drafts, count, closeIds, closeCount);
                } catch (minitai.exception.DepartmentCapacityExceededException e) {
                    // keep the reviewed tasks and explain how to make room
                    printError(e);
                    printCapacityAdvice(user, drafts, count, closeIds, closeCount);
                    continue;
                }
                System.out.println("Saved meeting " + saved.getMeetingId() + " with its tasks.");
                String share = readLine("Show a follow-up message to paste into WhatsApp? (Y/N): ");
                if (share != null && "Y".equalsIgnoreCase(share.trim())) {
                    System.out.println(LINE);
                    System.out.println(plainText(workspace.shareText(user, current, saved.getMeetingId(), null, "en")));
                    System.out.println(LINE);
                }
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

    // ---------------- workspaces and teams ----------------

    /** Lists the user's companies; switch, create a company or join one with an invite code. */
    private void switchWorkspace(User user) throws Exception {
        Workspace[] list = workspace.workspacesOf(user);
        System.out.println(LINE);
        System.out.println("YOUR COMPANIES");
        for (int i = 0; i < list.length; i++) {
            int unread = workspace.unreadFor(user, list[i]);
            String role = list[i].roleOf(user);
            String dept = workspace.departmentName(list[i], list[i].departmentOf(user));
            if (!dept.isEmpty()) role += " / " + dept;
            System.out.println(String.format(" %d. %-24s %-22s %s%s", i + 1, list[i].getName(), role,
                    list[i] == current ? "(current)" : "", unread > 0 ? "  " + unread + " unread" : ""));
        }
        System.out.println(LINE);
        if (user.isGuest()) {
            System.out.println("Guests only see the sample workspace. Log in to create or join teams.");
            return;
        }
        System.out.println("Type a number to switch, C to create a team, J to join a team, or Enter to go back.");
        String answer = readLine("Choose: ");
        if (answer == null || answer.trim().isEmpty()) return;
        answer = answer.trim().toUpperCase();
        if ("C".equals(answer)) {
            String name = readLine("Team name: ");
            if (name == null) return;
            Workspace ws = workspace.createTeam(user, name);  // a Department Lead gets UnauthorizedActionException
            useWorkspace(ws);
            System.out.println("Created " + ws.getName() + ". Invite code: "
                    + ((TeamWorkspace) ws).getTeam().getInviteCode() + " - share it with your team.");
        } else if ("J".equals(answer)) {
            String code = readLine("Invite code: ");
            if (code == null) return;
            Workspace ws = workspace.joinTeam(user, code);
            useWorkspace(ws);
            System.out.println("You joined " + ws.getName() + ".");
        } else {
            int n;
            try {
                n = Integer.parseInt(answer);
            } catch (NumberFormatException e) {
                System.out.println("Please type a number from the list, C or J.");
                return;
            }
            if (n < 1 || n > list.length) {
                System.out.println("Please choose 1 to " + list.length + ".");
                return;
            }
            useWorkspace(list[n - 1]);
            System.out.println("Now working in " + current.getName() + ".");
        }
    }

    /** Shows the newest channel posts (and new @mentions), then lets the user post. */
    private void teamChannel(User user) throws Exception {
        if (!current.hasChannel()) {
            System.out.println("Only team workspaces have a channel. Use option 12 to switch to a team.");
            return;
        }
        Message[] mentions = workspace.mentionsFor(user, current);
        Message[] list = workspace.channel(user, current, 0);
        System.out.println(LINE);
        System.out.println("#general - " + current.getName());
        System.out.println(LINE);
        int from = list.length > 15 ? list.length - 15 : 0; // the newest 15
        if (list.length == 0) System.out.println("(no messages yet)");
        for (int i = from; i < list.length; i++) printMessage(list[i]);
        if (mentions.length > 0) {
            System.out.println(LINE);
            System.out.println("You were mentioned " + mentions.length + " time(s) since your last visit:");
            for (int i = 0; i < mentions.length; i++) printMessage(mentions[i]);
        }
        System.out.println(LINE);
        if (!current.canEdit(user)) return;
        String text = readLine("Write a message (use @username to mention someone, Enter to go back): ");
        if (text == null || text.trim().isEmpty()) return;
        workspace.postChannelMessage(user, current, text);
        System.out.println("Posted to #general.");
    }

    /** Shows a task's comments and lets the user add one. */
    private void taskComments(User user) throws Exception {
        String id = readLine("Task ID (e.g. T-3): ");
        if (id == null) return;
        Message[] list = workspace.taskComments(current, id);
        System.out.println(LINE);
        TaskEvent[] history = workspace.taskHistory(current, id);
        if (history.length > 0) {
            System.out.println("HISTORY OF " + id.trim().toUpperCase());
            for (int i = 0; i < history.length; i++) System.out.println(" " + history[i].describe());
            System.out.println(LINE);
        }
        System.out.println("COMMENTS ON " + id.trim().toUpperCase());
        if (list.length == 0) System.out.println("(no comments yet)");
        for (int i = 0; i < list.length; i++) printMessage(list[i]);
        System.out.println(LINE);
        if (!current.canEdit(user)) return;
        String text = readLine("Add a comment (Enter to go back): ");
        if (text == null || text.trim().isEmpty()) return;
        workspace.addTaskComment(user, current, id, text);
        System.out.println("Comment added.");
    }

    /** Member list; managers can see the invite code, change roles and remove people; members can leave. */
    private void teamMembers(User user) throws Exception {
        if (!(current instanceof TeamWorkspace)) {
            System.out.println("Only teams have members. Use option 12 to switch to a team.");
            return;
        }
        Team team = ((TeamWorkspace) current).getTeam();
        System.out.println(LINE);
        System.out.println("MEMBERS OF " + team.getName() + " (" + team.getMemberCount() + ")");
        for (int i = 0; i < team.getMemberCount(); i++) {
            TeamMember m = team.getMembers()[i];
            String dept = workspace.departmentName(current, m.getDepartment());
            System.out.println(String.format(" %-12s %-20s %-22s %-12s%s", m.getUsername(), workspace.fullNameOf(m.getUsername()),
                    m.getCompanyRole().getTitle(), dept.isEmpty() && m.getCompanyRole().needsDepartment() ? "(no dept.)" : dept,
                    team.isOwner(m.getUsername()) ? " (owner)" : ""));
        }
        boolean manager = current.canAdminister(user);
        if (manager) System.out.println("Invite code: " + team.getInviteCode());
        System.out.println(LINE);
        System.out.println(manager ? "P = set position and department, R = remove a member, N = new invite code, L = leave, Enter = back"
                                   : "L = leave this team, Enter = back");
        String answer = readLine("Choose: ");
        if (answer == null || answer.trim().isEmpty()) return;
        answer = answer.trim().toUpperCase();
        if ("L".equals(answer)) {
            String confirm = readLine("Type YES to leave " + team.getName() + ": ");
            if (!"YES".equals(confirm)) return;
            workspace.removeMember(user, current, user.getUsername());
            // Personal always exists, so the check is "any company left?", not "any workspace left?"
            if (!workspace.hasCompany(user)) {
                System.out.println("You left the company. Log in again and use option 12 to join or create one.");
                throw new minitai.exception.NoCompanyException();
            }
            Workspace next = workspace.defaultWorkspaceFor(user);
            useWorkspace(next);
            System.out.println("You left the company. Now working in " + current.getName() + ".");
        } else if ("P".equals(answer) && manager) {
            String who = readLine("Username: ");
            if (who == null) return;
            System.out.println("Position: 1. Management   2. Department supervisor   3. Employee");
            Integer pos = readInt("Choose: ", 1, 3);
            if (pos == null) return;
            String role = pos == 1 ? minitai.model.CompanyRole.ADMIN
                    : pos == 2 ? minitai.model.CompanyRole.SUPERVISOR : minitai.model.CompanyRole.EMPLOYEE;
            String dept = "";
            if (pos != 1) {
                for (int d = 0; d < current.getData().getDepartmentCount(); d++) {
                    System.out.print("  " + current.getData().getDepartments()[d].getName());
                }
                System.out.println();
                dept = readLine("Department: ");
            }
            TeamMember changed = workspace.setMemberRole(user, current, who, role, dept);
            System.out.println(changed.getUsername() + " is now " + changed.getCompanyRole().getTitle().toLowerCase()
                    + (changed.getDepartment().isEmpty() ? "" : " in " + workspace.departmentName(current, changed.getDepartment())) + ".");
        } else if ("R".equals(answer) && manager) {
            String who = readLine("Username to remove: ");
            if (who == null) return;
            workspace.removeMember(user, current, who);
            System.out.println(who + " was removed.");
        } else if ("N".equals(answer) && manager) {
            System.out.println("New invite code: " + workspace.resetInviteCode(user, current));
        } else {
            System.out.println("Nothing changed.");
        }
    }

    // ---------------- owners, insights, share, capacity ----------------

    /** Open tasks assigned to the user; members can take or give back tasks, managers assign anyone. */
    private void myTasks(User user) throws Exception {
        Task[] mine = workspace.myOpenTasks(user, current);
        System.out.println(LINE);
        System.out.println("MY OPEN TASKS - " + current.getName());
        if (mine.length == 0) System.out.println("(nothing assigned to you)");
        for (int i = 0; i < mine.length; i++) {
            System.out.println(String.format(" %-6s %-12s due %s  %s", mine[i].getTaskId(),
                    mine[i].getDepartmentName(), mine[i].getDueDate(), mine[i].getTitle()));
        }
        System.out.println(LINE);
        if (!current.canEdit(user)) return;
        String id = readLine("Task ID to assign (Enter to go back): ");
        if (id == null || id.trim().isEmpty()) return;
        String[][] people = workspace.peopleOf(current);
        System.out.print("People:");
        for (int i = 0; i < people.length; i++) System.out.print("  " + people[i][0] + " (" + people[i][1] + ")");
        System.out.println();
        String who = readLine("Username to assign (blank = nobody): ");
        if (who == null) return;
        Task t = workspace.assignTask(user, current, id, who);
        System.out.println(t.getTaskId() + (t.getAssignee().isEmpty() ? " is now unassigned."
                : " is now assigned to " + workspace.displayNameIn(current, t.getAssignee()) + "."));
    }

    // ---------------- work submissions ----------------

    /** Prints one review stage (AI or human, polymorphic headline). */
    private void printReview(minitai.model.Review r) {
        System.out.println("   " + r.getHeadline() + "  [" + r.getTimestamp() + "]");
        if (!r.getFeedback().isEmpty()) System.out.println("   Feedback: " + r.getFeedback());
        if (r instanceof minitai.model.AIReview) {
            String[] checks = ((minitai.model.AIReview) r).getCheckList();
            for (int i = 0; i < checks.length; i++) System.out.println("     " + checks[i]);
        }
        String[] tips = r.getSuggestionList();
        for (int i = 0; i < tips.length; i++) System.out.println("   * " + tips[i]);
    }

    /** Hands in work for one of the user's tasks; the AI reviews it at once. */
    private void submitWork(User user) throws Exception {
        WorkspaceService.requireEditor(user, current);
        Task[] list = workspace.submittableTasks(user, current);
        System.out.println(LINE);
        System.out.println("TASKS YOU CAN SUBMIT WORK FOR - " + current.getName());
        if (list.length == 0) System.out.println("(no open tasks assigned to you or unassigned)");
        for (int i = 0; i < list.length; i++) {
            minitai.model.Submission last = workspace.latestSubmission(current, list[i].getTaskId());
            System.out.println(String.format(" %-6s %-12s %-15s %s", list[i].getTaskId(), list[i].getDepartmentName(),
                    last == null ? "not submitted" : last.getStatus(), list[i].getTitle()));
        }
        System.out.println(LINE);
        String id = readLine("Task ID (Enter to go back): ");
        if (id == null || id.trim().isEmpty()) return;
        minitai.model.Submission last = workspace.latestSubmission(current, id.trim());
        if (last != null && "AI_RETURNED".equals(last.getStatus())) {
            String send = readLine("The AI asked for changes on " + last.getId() + ". Send it to a reviewer anyway? (y/N): ");
            if (send != null && send.trim().equalsIgnoreCase("y")) {
                workspace.sendToReviewer(user, current, last.getId());
                System.out.println(last.getId() + " is now waiting for a reviewer.");
                return;
            }
        }
        System.out.println("Describe the work you did. End with a line containing only a dot (.)");
        StringBuilder sb = new StringBuilder();
        while (true) {
            String line = readLine("");
            if (line == null || line.trim().equals(".")) break;
            sb.append(line).append('\n');
        }
        String link = readLine("Link to the file or document (optional): ");
        System.out.println("ILMU AI is reviewing your work...");
        Object[] r = workspace.submitWork(user, current, id, sb.toString(), link, "en");
        minitai.model.Submission sub = (minitai.model.Submission) r[0];
        if (r[2] != null) System.out.println("Note: " + r[2]);
        System.out.println(sub.getId() + " (attempt " + sub.getAttempt() + ") -> " + sub.getStatus());
        printReview((minitai.model.Review) r[1]);
    }

    /** Managers: approve or return waiting work, or set the review criteria of a department. */
    private void reviewWork(User user) throws Exception {
        WorkspaceService.requireManager(user, current, "review submitted work");
        minitai.model.Submission[] queue = workspace.reviewQueue(user, current);
        System.out.println(LINE);
        System.out.println("WORK WAITING FOR REVIEW - " + current.getName());
        if (queue.length == 0) System.out.println("(nothing is waiting)");
        for (int i = 0; i < queue.length; i++) {
            System.out.println(String.format(" %-6s %-6s by %-14s attempt %d%s", queue[i].getId(), queue[i].getTaskId(),
                    workspace.displayNameIn(current, queue[i].getUsername()), queue[i].getAttempt(),
                    queue[i].isForced() ? "  (sent on despite the AI check)" : ""));
        }
        System.out.println(LINE);
        String id = readLine("Submission ID to review, C for review criteria (Enter to go back): ");
        if (id == null || id.trim().isEmpty()) return;
        if (id.trim().equalsIgnoreCase("c")) {
            reviewCriteria(user);
            return;
        }
        minitai.model.Submission sub = workspace.findSubmission(current, id);
        System.out.println("Work handed in by " + workspace.displayNameIn(current, sub.getUsername()) + ":");
        System.out.println(sub.getContent());
        if (!sub.getLink().isEmpty()) System.out.println("Link: " + sub.getLink());
        minitai.model.Review[] reviews = workspace.reviewsOf(current, sub.getId());
        for (int i = 0; i < reviews.length; i++) printReview(reviews[i]);
        String decision = readLine("A = approve (task becomes done), R = return for changes: ");
        if (decision == null || decision.trim().isEmpty()) return;
        boolean approve = decision.trim().equalsIgnoreCase("a");
        String feedback = readLine(approve ? "Feedback (optional): " : "Feedback (what is wrong): ");
        String suggestions = approve ? "" : readLine("Suggestions (separate with ;): ");
        workspace.reviewSubmission(user, current, sub.getId(), approve, feedback,
                suggestions == null ? "" : suggestions.replace(";", "\n"));
        System.out.println(sub.getId() + (approve ? " approved, the task is done." : " returned with your feedback."));
    }

    /** Managers: paste rules / references, let ILMU AI infer the criteria, then save them. */
    private void reviewCriteria(User user) throws Exception {
        String scope = readLine("Department (blank = every department): ");
        System.out.println("Paste your references and rules. End with a line containing only a dot (.)");
        StringBuilder refs = new StringBuilder();
        while (true) {
            String line = readLine("");
            if (line == null || line.trim().equals(".")) break;
            refs.append(line).append('\n');
        }
        String[] draft = workspace.draftReviewCriteria(user, current, scope, refs.toString(), "en");
        if (draft[3] != null) System.out.println("Note: " + draft[3]);
        System.out.println("Criteria for " + draft[0] + ":");
        System.out.println(draft[1]);
        String ok = readLine("Save these criteria? (y/N): ");
        if (ok == null || !ok.trim().equalsIgnoreCase("y")) return;
        workspace.saveReviewCriteria(user, current, draft[0], refs.toString(), draft[1], draft[2]);
        System.out.println("Saved. New submissions in " + draft[0] + " are reviewed against them.");
    }

    /** Corrects a saved task; Enter keeps a value (managers only, checked in Java). */
    private void editSavedTask(User user) throws Exception {
        WorkspaceService.requireManager(user, current, "edit tasks");
        String id = readLine("Task ID (e.g. T-3): ");
        if (id == null) return;
        Task t = fileManager.findTask(id);
        if (t == null) throw new minitai.exception.TaskNotFoundException(id);
        String title = readLine("Title [" + t.getTitle() + "]: ");
        if (title == null) return;
        String due = readLine("Due date yyyy-MM-dd [" + t.getDueDate() + "]: ");
        if (due == null) return;
        String notes = readLine("Notes [" + (t.getNotes().isEmpty() ? "none" : t.getNotes()) + "] (Enter = keep): ");
        if (notes == null) return;
        Task saved = workspace.updateTask(user, current, id, title, due, notes.trim().isEmpty() ? null : notes);
        System.out.println(saved.getTaskId() + " saved: " + saved.getTitle() + ", due " + saved.getDueDate() + ".");
    }

    /** Productivity table counted with 2D int arrays (ProductivityAnalyzer). */
    private void showInsights(User user) {
        System.out.println(LINE);
        System.out.println("PRODUCTIVITY INSIGHTS - " + current.getName());
        System.out.println(LINE);
        System.out.print(workspace.insights(user, current).toText());
        System.out.println(LINE);
    }

    /** Prints a WhatsApp / e-mail ready follow-up; in a team it can also go to the channel. */
    private void shareFollowUp(User user) throws Exception {
        String id = readLine("Meeting ID (e.g. M-1): ");
        if (id == null) return;
        String dept = readLine("Only one department? (name, or Enter for all): ");
        if (dept == null) return;
        String lang = readLine("Language: 1. English  2. Bahasa Melayu (Enter = English): ");
        if (lang == null) return;
        String code = "2".equals(lang.trim()) ? "ms" : "en";
        System.out.println(LINE);
        System.out.println(plainText(workspace.shareText(user, current, id, dept, code)));
        System.out.println(LINE);
        if (current.hasChannel() && current.canEdit(user)) {
            String post = readLine("Post it to the team channel too? (Y/N): ");
            if (post != null && "Y".equalsIgnoreCase(post.trim())) {
                workspace.shareToChannel(user, current, id, dept, code);
                System.out.println("Posted to #general.");
            }
        }
    }

    /** After DepartmentCapacityExceededException: projected load and advice for each full department. */
    private void printCapacityAdvice(User user, Task[] drafts, int count, String[] closeIds, int closeCount) {
        String[] depts = new String[count];
        String[] titles = new String[count];
        for (int i = 0; i < count; i++) {
            depts[i] = drafts[i].getDepartmentName();
            titles[i] = drafts[i].getTitle();
        }
        try {
            minitai.service.CapacityCheck check = workspace.capacityCheck(user, current, depts, count, closeIds, closeCount);
            for (int d = 0; d < check.size(); d++) {
                if (!check.isOver(d)) continue;
                String name = check.getName(d);
                int n = 0;
                for (int i = 0; i < count; i++) if (depts[i].equalsIgnoreCase(name)) n++;
                String[] mineTitles = new String[n];
                int k = 0;
                for (int i = 0; i < count; i++) if (depts[i].equalsIgnoreCase(name)) mineTitles[k++] = titles[i];
                System.out.println(name + ": " + check.get(d, minitai.service.CapacityCheck.PENDING) + " open + "
                        + check.get(d, minitai.service.CapacityCheck.INCOMING) + " new = "
                        + check.get(d, minitai.service.CapacityCheck.PROJECTED) + " (limit "
                        + minitai.model.Department.CAPACITY + ")");
                System.out.println("Asking ILMU AI for a suggestion...");
                String[] advice = workspace.capacityAdvice(user, current, name, depts, mineTitles, n, closeIds, closeCount);
                if (advice[2] != null) System.out.println("*** " + advice[2]);
                System.out.println("Suggestion: " + advice[0]);
            }
            System.out.println("Use E to move a new task to another department, R to remove one, "
                    + "or option 5 / 9 later to close an old task. Your review is kept.");
        } catch (Exception e) {
            printError(e);
        }
    }

    /**
     * Option 22: lists planned meetings, soonest first. Managers may plan a new
     * one ("p") or remove one by id; Java validates the date, time and link.
     */
    private void upcomingMeetings(User user) throws Exception {
        minitai.model.UpcomingMeeting[] list = workspace.upcomingMeetings(current);
        System.out.println(LINE);
        System.out.println("Upcoming meetings in " + current.getName() + ":");
        if (list.length == 0) System.out.println("  (none planned)");
        for (int i = 0; i < list.length; i++) {
            minitai.model.UpcomingMeeting u = list[i];
            int d = u.getDaysUntil();
            System.out.println("  " + u.getId() + "  " + u.getDate() + (u.getTime().isEmpty() ? "" : " " + u.getTime())
                    + "  " + u.getTitle() + "  (" + (d == 0 ? "today" : d == 1 ? "tomorrow" : "in " + d + " days") + ")"
                    + (u.getPlatform().isEmpty() ? "" : "  [" + u.getPlatform() + "]"));
            if (!u.getAgenda().isEmpty()) System.out.println("        Agenda: " + u.getAgenda().replace("\n", "; "));
        }
        if (!current.canManage(user)) return;
        String cmd = readLine("Type p to plan a meeting, a U-n to draft its agenda (a U-n), r U-n to remove it, or Enter to go back: ");
        if (cmd == null || cmd.trim().isEmpty()) return;
        String c = cmd.trim();
        if (c.toLowerCase().startsWith("a ")) {
            String id = c.substring(2).trim();
            System.out.println("Drafting the agenda...");
            String[] draft = workspace.draftAgenda(user, current, id, "en");
            if (draft[2] != null) System.out.println("*** " + draft[2]);
            System.out.println(LINE);
            System.out.println(draft[0]);
            System.out.println(LINE);
            String keep = readLine("Save this agenda on " + id.toUpperCase() + "? (Y/N): ");
            if (keep != null && keep.trim().equalsIgnoreCase("Y")) {
                workspace.saveAgenda(user, current, id, draft[0]);
                System.out.println("Agenda saved.");
            }
            return;
        }
        if (c.toLowerCase().startsWith("r ")) c = c.substring(2).trim();
        if (c.equalsIgnoreCase("p")) {
            String title = readLine("Title: ");
            String date = readLine("Date (yyyy-MM-dd): ");
            String time = readLine("Time (HH:mm, optional): ");
            String link = readLine("Meeting link (https://..., optional): ");
            String people = readLine("Participants (optional): ");
            String agenda = readLine("Agenda (optional): ");
            minitai.model.UpcomingMeeting u = workspace.planMeeting(user, current, title, date, time, link, people, agenda);
            System.out.println("Planned " + u.getId() + ": " + u.getTitle() + " on " + u.getDate() + ".");
        } else {
            workspace.cancelPlannedMeeting(user, current, c);
            System.out.println("Removed " + c.toUpperCase() + ".");
        }
    }

    /** Option 23: the last 7 days in one report (AI summary with an offline fallback), saved to reports/. */
    private void weeklyReport(User user) throws Exception {
        System.out.println("Writing the weekly report...");
        String[] r = workspace.weeklyReport(user, current, "en");
        if (r[2] != null) System.out.println("*** " + r[2]);
        System.out.println(LINE);
        System.out.println(r[0]);
        System.out.println(LINE);
        if (!r[3].isEmpty()) System.out.println("Saved to " + r[3]);
    }

    /** Option 24: writes reports/calendar_<workspace>.ics for Google / Outlook calendars. */
    private void exportCalendar(User user) throws Exception {
        String which = readLine("Include task due dates? (a = all open tasks, m = only mine, n = none): ");
        String tasks = which == null ? "all" : which.trim().equalsIgnoreCase("m") ? "mine"
                : which.trim().equalsIgnoreCase("n") ? "none" : "all";
        String ics = workspace.calendar(user, current, tasks, "en");
        java.io.File dir = new java.io.File("reports");
        if (!dir.exists()) dir.mkdirs();
        java.io.File file = new java.io.File(dir, "calendar_" + current.getWorkspaceId() + ".ics");
        try (java.io.Writer w = new java.io.OutputStreamWriter(new java.io.FileOutputStream(file),
                java.nio.charset.StandardCharsets.UTF_8)) {
            w.write(ics);
        }
        System.out.println("Saved " + file.getPath() + ". Import it in Google Calendar or Outlook.");
    }

    /** Option 21: adds the preset demo meeting history (managers only). */
    private void loadDemoMeetings(User user) throws Exception {
        int[] r = workspace.loadDemoHistory(user, current);
        System.out.println("Added " + r[0] + " demo meeting(s) and " + r[1] + " task(s) to " + current.getName() + ".");
        if (r[2] > 0) System.out.println(r[2] + " demo meeting(s) were already here and were skipped.");
        if (r[3] > 0) System.out.println(r[3] + " open task(s) were skipped because their department is full.");
    }

    /**
     * Chat with Lambtae, the in-app assistant. Each answer may come with
     * actions; the user picks one by number to run it (checked again in Java),
     * or types the next question. A blank line goes back to the menu.
     */
    private void chatWithAssistant(User user) {
        System.out.println(LINE);
        System.out.println("Lambtae, your MinitAI helper (" + current.getName() + ").");
        System.out.println("Ask about your tasks, deadlines, owners, the team or how MinitAI works.");
        System.out.println("Examples: \"What should I do today?\", \"What is overdue?\", \"Who has too much work?\"");
        System.out.println("Press Enter on an empty line to go back.");
        System.out.println(LINE);
        minitai.service.AssistantReply last = null;
        while (true) {
            String text = readLine(last != null && last.getActionCount() > 0
                    ? "You (question, or an action number): " : "You: ");
            if (text == null || text.trim().isEmpty()) return;
            String t = text.trim();
            if (last != null && t.matches("[1-9]") && Integer.parseInt(t) <= last.getActionCount()) {
                runAssistantAction(user, last, Integer.parseInt(t) - 1);
                last = null;
                continue;
            }
            try {
                System.out.println("Lambtae is thinking...");
                last = workspace.askAssistant(user, current, t, "console", "", "", "en");
                if (!last.getFallbackMessage().isEmpty()) System.out.println("*** " + last.getFallbackMessage());
                System.out.println("Lambtae: " + last.getText());
                for (int i = 0; i < last.getLinkCount(); i++) {
                    System.out.println("  (see the " + last.getLink(i) + " page in the web app)");
                }
                for (int i = 0; i < last.getActionCount(); i++) {
                    System.out.println("  [" + (i + 1) + "] " + describeAction(last, i));
                }
                System.out.println("  " + ("ai".equals(last.getMethod())
                        ? "AI answer from your workspace (" + last.getModel() + "). Check before you act."
                        : "Quick answer from your workspace data."));
            } catch (Exception e) {
                printError(e);
            }
        }
    }

    private static String describeAction(minitai.service.AssistantReply r, int i) {
        String type = r.getActionType(i);
        String task = r.getActionTask(i) + " \"" + r.getActionTaskTitle(i) + "\"";
        if ("complete".equals(type)) return "Mark " + task + " done";
        if ("assign".equals(type)) return "Give " + task + " to " + r.getActionPersonName(i);
        if ("remind".equals(type)) return "Remind " + r.getActionPersonName(i) + " about " + task + " in the team channel";
        if ("rename".equals(type)) return "Rename " + r.getActionTask(i) + " from \"" + r.getActionBefore(i)
                + "\" to \"" + r.getActionValue(i) + "\"";
        if ("due".equals(type)) return "Change the due date of " + task + " from " + r.getActionBefore(i)
                + " to " + r.getActionValue(i);
        if ("move".equals(type)) return "Move " + task + " from " + r.getActionBefore(i) + " to " + r.getActionValue(i);
        if ("reopen".equals(type)) return "Open " + task + " again";
        if ("comment".equals(type)) return "Comment on " + task + ": \"" + r.getActionValue(i) + "\"";
        if ("plan".equals(type)) return "Plan the meeting \"" + r.getActionValue(i) + "\" on " + r.getActionWhen(i);
        return "Show the follow-up message of " + r.getActionMeeting(i) + " \"" + r.getActionMeetingTitle(i) + "\"";
    }

    private void runAssistantAction(User user, minitai.service.AssistantReply r, int i) {
        String type = r.getActionType(i);
        String sure = readLine(describeAction(r, i) + "? (Y/N): ");
        if (sure == null || !"Y".equalsIgnoreCase(sure.trim())) {
            System.out.println("Nothing was changed.");
            return;
        }
        try {
            if ("share".equals(type)) {
                System.out.println(LINE);
                System.out.println(plainText(workspace.shareText(user, current, r.getActionMeeting(i), "", "en")));
                System.out.println(LINE);
                return;
            }
            Task t = workspace.runAssistantAction(user, current, type, r.getActionTask(i), r.getActionPerson(i),
                    r.getActionValue(i), r.getActionWhen(i), "en");
            if (t == null) {
                System.out.println("Done: " + describeAction(r, i) + ".");
                return;
            }
            System.out.println("Done: " + describeAction(r, i) + " (" + t.getTaskId() + " is now "
                    + t.getStatus() + (t.getAssignee().isEmpty() ? "" : ", owner " + t.getAssignee()) + ").");
        } catch (Exception e) {
            printError(e);
        }
    }

    /** The console may not show emoji: use plain marks instead. */
    private static String plainText(String text) {
        return text.replace("• ", "- ").replace("✅ ", "[done] ").replace(" ⚠️ ", " ! ");
    }

    private static void printMessage(Message m) {
        System.out.println(" " + m.getTimestamp() + "  " + m.getThreadLabel() + " " + m.getAuthorName() + ": " + m.getText());
    }

    /** Lets the user change a draft task's title, department, type and deadline. */
    private Task editTask(Task t) {
        String title = readLine("Title [" + t.getTitle() + "]: ");
        if (title == null) return t;
        // this company's departments (it may have added or removed some)
        Department[] depts = current.getData().getDepartments();
        int deptCount = current.getData().getDepartmentCount();
        String[] deptNames = new String[deptCount];
        StringBuilder menu = new StringBuilder("Department:");
        for (int d = 0; d < deptCount; d++) {
            deptNames[d] = depts[d].getName();
            menu.append("  ").append(d + 1).append(". ").append(deptNames[d]);
        }
        System.out.println(menu.append("  (Enter = keep)"));
        String dept = readLine("Department [" + t.getDepartmentName() + "]: ");
        System.out.println("Type: 1. URGENT  2. CLIENT  3. ROUTINE  (Enter = keep)");
        String type = readLine("Type [" + t.getTaskType() + "]: ");
        String days = readLine("Deadline in days [" + t.getDeadlineDays() + "]: ");
        String owner = null;
        if (current instanceof TeamWorkspace) {
            owner = readLine("Owner username [" + (t.getAssignee().isEmpty() ? "nobody" : t.getAssignee())
                    + "] (Enter = keep, - = nobody): ");
        }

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
        Task edited = Task.fromType(newType, t.getTaskId(), title.trim().isEmpty() ? t.getTitle() : title.trim(),
                t.getDescription(), newDept, null, newDays, "PENDING", t.getNotes());
        // the owner is checked against the team when the meeting is committed
        if (owner == null || owner.trim().isEmpty()) edited.setAssignee(t.getAssignee());
        else edited.setAssignee("-".equals(owner.trim()) ? "" : owner.trim());
        return edited;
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
        try (BufferedReader br = TextFiles.read(Path.of(path.trim()))) {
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
