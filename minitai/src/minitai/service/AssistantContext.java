package minitai.service;

import minitai.model.ChatTurn;
import minitai.model.Department;
import minitai.model.Meeting;
import minitai.model.Task;
import minitai.model.User;
import minitai.model.Workspace;
import minitai.storage.FileManager;

/**
 * A snapshot of everything Lambtae may know when answering one question: who
 * is asking, what they may do in this workspace, and copies of the tasks,
 * meetings, departments and people (parallel plain arrays).
 *
 * It is taken inside the WorkspaceService lock, so the slow AI call can run
 * outside the lock on data that does not change underneath it. Proposed
 * actions are checked against this snapshot; running one checks the live data
 * again.
 */
public class AssistantContext {

    // ---- who is asking, and where ----
    final String username;
    final String fullName;
    final String roleInWorkspace;
    final String workspaceName;
    final String workspaceKind;   // PERSONAL, TEAM or SAMPLE
    final boolean canEdit;        // toggle tasks, take tasks, comment, chat
    final boolean canManage;      // assign anyone, meetings, members
    final boolean hasChannel;
    final boolean guest;
    final String today;           // yyyy-MM-dd
    final String page;            // the page the person is on
    final String lang;            // en or ms

    // ---- tasks (one row per task) ----
    final int taskCount;
    final String[] taskId;
    final String[] taskTitle;
    final String[] taskDept;
    final String[] taskDue;
    final String[] taskAssignee;
    final String[] taskMeeting;
    final String[] taskType;
    final boolean[] taskOpen;
    final int[] taskDaysLeft;
    final int[] taskPriority;

    // ---- meetings ----
    final int meetingCount;
    final String[] meetingId;
    final String[] meetingTitle;
    final String[] meetingDate;

    // ---- departments ----
    final int departmentCount;
    final String[] departmentName;
    final int[] departmentOpen;

    // ---- people who can own a task here: {username, full name} ----
    final String[][] people;

    // ---- insights and context ----
    final InsightsReport insights;
    final String relatedRecords;  // matching meetings / tasks for the question
    final ChatTurn[] history;     // the newest lines of this person's chat

    AssistantContext(User user, Workspace ws, FileManager data, String[][] people, InsightsReport insights,
                     String relatedRecords, ChatTurn[] history, String page, String lang) {
        this.username = user.getUsername();
        this.fullName = user.getFullName();
        this.roleInWorkspace = ws.roleOf(user);
        this.workspaceName = ws.getName();
        this.workspaceKind = ws.getKind();
        this.canEdit = ws.canEdit(user);
        this.canManage = ws.canManage(user);
        this.hasChannel = ws.hasChannel();
        this.guest = user.isGuest();
        this.today = Task.today().toString();
        this.page = page == null ? "" : page.trim();
        // "zh" only changes the language of the AI answer; the offline router answers in English
        this.lang = "ms".equalsIgnoreCase(lang) ? "ms" : "zh".equalsIgnoreCase(lang) ? "zh" : "en";
        this.people = people;
        this.insights = insights;
        this.relatedRecords = relatedRecords == null ? "" : relatedRecords;
        this.history = history == null ? new ChatTurn[0] : history;

        // only the tasks of the departments this person may see
        Task[] visible = WorkspaceService.visibleTasks(user, ws, data.getTasks(), data.getTaskCount());
        taskCount = visible.length;
        taskId = new String[taskCount];
        taskTitle = new String[taskCount];
        taskDept = new String[taskCount];
        taskDue = new String[taskCount];
        taskAssignee = new String[taskCount];
        taskMeeting = new String[taskCount];
        taskType = new String[taskCount];
        taskOpen = new boolean[taskCount];
        taskDaysLeft = new int[taskCount];
        taskPriority = new int[taskCount];
        for (int i = 0; i < taskCount; i++) {
            Task t = visible[i];
            taskId[i] = t.getTaskId();
            taskTitle[i] = t.getTitle();
            taskDept[i] = t.getDepartmentName();
            taskDue[i] = t.getDueDate();
            taskAssignee[i] = t.getAssignee();
            taskMeeting[i] = t.getMeetingId();
            taskType[i] = t.getTaskType();
            taskOpen[i] = !t.isCompleted();
            taskDaysLeft[i] = t.getDaysLeft();
            taskPriority[i] = t.calculatePriorityScore();
        }

        meetingCount = data.getMeetingCount();
        meetingId = new String[meetingCount];
        meetingTitle = new String[meetingCount];
        meetingDate = new String[meetingCount];
        for (int i = 0; i < meetingCount; i++) {
            Meeting m = data.getMeetings()[i];
            meetingId[i] = m.getMeetingId();
            meetingTitle[i] = m.getTitle();
            meetingDate[i] = m.getDate();
        }

        data.rebuildDepartmentTasks();
        int visibleDepartments = 0;
        for (int i = 0; i < data.getDepartmentCount(); i++) {
            if (ws.canSeeDepartment(user, data.getDepartments()[i].getRoutingKey())) visibleDepartments++;
        }
        departmentCount = visibleDepartments;
        departmentName = new String[departmentCount];
        departmentOpen = new int[departmentCount];
        int index = 0;
        for (int i = 0; i < data.getDepartmentCount(); i++) {
            Department d = data.getDepartments()[i];
            if (!ws.canSeeDepartment(user, d.getRoutingKey())) continue;
            departmentName[index] = d.getName();
            departmentOpen[index++] = d.getPendingCount();
        }
    }

    // ---------------- look-ups (loops over the arrays) ----------------

    /** Row of a task id (case-insensitive), or -1. */
    int taskIndex(String id) {
        if (id == null) return -1;
        for (int i = 0; i < taskCount; i++) {
            if (taskId[i].equalsIgnoreCase(id.trim())) return i;
        }
        return -1;
    }

    /** Row of a meeting id, or -1. */
    int meetingIndex(String id) {
        if (id == null) return -1;
        for (int i = 0; i < meetingCount; i++) {
            if (meetingId[i].equalsIgnoreCase(id.trim())) return i;
        }
        return -1;
    }

    /** Row of a person (username or full name), or -1. */
    int personIndex(String who) {
        if (who == null || who.trim().isEmpty()) return -1;
        String w = who.trim();
        if (w.startsWith("@")) w = w.substring(1);
        for (int i = 0; i < people.length; i++) {
            if (people[i][0].equalsIgnoreCase(w) || people[i][1].equalsIgnoreCase(w)) return i;
        }
        return -1;
    }

    /** Row of a department by name (case-insensitive), or -1. */
    int departmentIndex(String name) {
        if (name == null) return -1;
        for (int i = 0; i < departmentCount; i++) {
            if (departmentName[i].equalsIgnoreCase(name.trim())) return i;
        }
        return -1;
    }

    /**
     * True when this person may open a done task again: anyone who edits a
     * personal workspace, only managers / supervisors in a team (Java checks
     * the department again when the action runs).
     */
    boolean canReopen() {
        return canEdit && (!isTeam() || canManage);
    }

    /** The last {@code limit} done task rows, newest first. */
    int[] doneRows(int limit) {
        int[] rows = new int[Math.max(0, Math.min(limit, taskCount))];
        int n = 0;
        for (int i = taskCount - 1; i >= 0 && n < rows.length; i--) {
            if (!taskOpen[i]) rows[n++] = i;
        }
        int[] out = new int[n];
        for (int i = 0; i < n; i++) out[i] = rows[i];
        return out;
    }

    /** Full name of a username here ("" for nobody). */
    String nameOf(String username) {
        int p = personIndex(username);
        return p < 0 ? (username == null ? "" : username) : people[p][1];
    }

    /** First name, for a friendly greeting. */
    String firstName() {
        int space = fullName.indexOf(' ');
        return space > 0 ? fullName.substring(0, space) : fullName;
    }

    /** True for a team (where tasks can have different owners). */
    boolean isTeam() {
        return !"PERSONAL".equals(workspaceKind);
    }

    /**
     * Open task rows that pass a filter, most urgent first (selection sort on
     * days left, then priority), at most {@code limit}.
     *
     * @param filter MINE, OVERDUE, WEEK (due in 0-7 days), UNASSIGNED or OPEN
     */
    int[] openRows(String filter, int limit) {
        int[] rows = new int[taskCount];
        int n = 0;
        for (int i = 0; i < taskCount; i++) {
            if (!taskOpen[i]) continue;
            boolean keep;
            if ("MINE".equals(filter)) keep = taskAssignee[i].equalsIgnoreCase(username);
            else if ("OVERDUE".equals(filter)) keep = taskDaysLeft[i] < 0;
            else if ("WEEK".equals(filter)) keep = taskDaysLeft[i] >= 0 && taskDaysLeft[i] <= 7;
            else if ("UNASSIGNED".equals(filter)) keep = taskAssignee[i].isEmpty();
            else keep = true;
            if (keep) rows[n++] = i;
        }
        // selection sort: fewest days left first, higher priority breaks ties
        for (int i = 0; i < n - 1; i++) {
            int best = i;
            for (int j = i + 1; j < n; j++) {
                int a = rows[j];
                int b = rows[best];
                if (taskDaysLeft[a] < taskDaysLeft[b]
                        || (taskDaysLeft[a] == taskDaysLeft[b] && taskPriority[a] > taskPriority[b])) best = j;
            }
            int tmp = rows[i];
            rows[i] = rows[best];
            rows[best] = tmp;
        }
        int size = Math.min(n, limit);
        int[] out = new int[size];
        for (int i = 0; i < size; i++) out[i] = rows[i];
        return out;
    }
}
