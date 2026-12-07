package minitai.service;

import minitai.exception.AIServiceException;
import minitai.model.Department;
import minitai.model.Task;
import minitai.model.User;
import minitai.model.Workspace;
import minitai.storage.FileManager;

/**
 * Helps when a department would hold more than 5 pending tasks. Instead of
 * only refusing the save, Java works out:
 *   - the projected load per department (CapacityCheck),
 *   - which open tasks of the full department could make room (lowest
 *     priority first), and
 *   - which departments still have free slots to take work.
 * ILMU AI (through AIHelper.ask) then words a short recommendation; when the
 * AI is unavailable the same facts are written as a plain Java message.
 */
public class CapacityAdvisor {

    public static final int MAX_CANDIDATES = 3;

    private final AIHelper aiHelper;

    public CapacityAdvisor(AIHelper aiHelper) {
        this.aiHelper = aiHelper;
    }

    /**
     * @param data          the workspace's data
     * @param incomingDepts department (display name or routing key) of each new task
     * @param closingIds    earlier tasks the meeting will close (they free a slot)
     */
    public static CapacityCheck check(User user, Workspace workspace, FileManager data, String[] incomingDepts, int incomingCount,
                                      String[] closingIds, int closingCount) {
        data.rebuildDepartmentTasks();
        int n = 0;
        for (int i = 0; i < data.getDepartmentCount(); i++) {
            if (workspace.canLeadDepartment(user, data.getDepartments()[i].getRoutingKey())) n++;
        }
        String[] names = new String[n];
        int[][] counts = new int[n][CapacityCheck.COLUMNS];
        int row = 0;
        for (int i = 0; i < data.getDepartmentCount(); i++) {
            Department dept = data.getDepartments()[i];
            if (!workspace.canLeadDepartment(user, dept.getRoutingKey())) continue;
            names[row] = dept.getName();
            counts[row++][CapacityCheck.PENDING] = dept.getPendingCount();
        }
        for (int i = 0; i < incomingCount; i++) {
            Department dept = data.resolveDepartment(incomingDepts[i]);
            if (dept == null) continue;
            for (int d = 0; d < n; d++) {
                if (names[d].equals(dept.getName())) counts[d][CapacityCheck.INCOMING]++;
            }
        }
        for (int i = 0; i < closingCount; i++) {
            Task t = data.findTask(closingIds[i]);
            if (t == null || t.isCompleted()) continue;
            for (int d = 0; d < n; d++) {
                if (names[d].equals(t.getDepartmentName())) counts[d][CapacityCheck.CLOSING]++;
            }
        }
        for (int d = 0; d < n; d++) {
            counts[d][CapacityCheck.PROJECTED] = counts[d][CapacityCheck.PENDING]
                    + counts[d][CapacityCheck.INCOMING] - counts[d][CapacityCheck.CLOSING];
        }
        return new CapacityCheck(names, counts);
    }

    /**
     * Open tasks of a department that could make room, lowest priority first
     * (ties: latest due date first). Selection by repeated minimum search.
     */
    public static Task[] makeRoomCandidates(FileManager data, String department) {
        Task[] open = new Task[data.getTaskCount()];
        int n = 0;
        for (int i = 0; i < data.getTaskCount(); i++) {
            Task t = data.getTasks()[i];
            if (!t.isCompleted() && t.getDepartmentName().equalsIgnoreCase(department)) open[n++] = t;
        }
        int take = Math.min(MAX_CANDIDATES, n);
        Task[] result = new Task[take];
        boolean[] used = new boolean[n];
        for (int k = 0; k < take; k++) {
            int best = -1;
            for (int i = 0; i < n; i++) {
                if (used[i]) continue;
                if (best < 0 || lowerPriority(open[i], open[best])) best = i;
            }
            used[best] = true;
            result[k] = open[best];
        }
        return result;
    }

    private static boolean lowerPriority(Task a, Task b) {
        int pa = a.calculatePriorityScore();
        int pb = b.calculatePriorityScore();
        if (pa != pb) return pa < pb;
        return a.getDaysLeft() > b.getDaysLeft();
    }

    /**
     * A short recommendation for one over-full department. Uses ILMU AI when
     * available; otherwise (AIServiceException) a Java-written message.
     *
     * @return {advice text, aiSource, fallback message or null}
     */
    public String[] advise(FileManager data, CapacityCheck check, String department,
                           String[] incomingTitles, int incomingCount) {
        int d = check.indexOf(department);
        Task[] candidates = makeRoomCandidates(data, department);
        StringBuilder facts = new StringBuilder();
        facts.append("Department: ").append(department).append(" (capacity ").append(Department.CAPACITY)
             .append(" pending tasks)\n");
        if (d >= 0) {
            facts.append("Pending now: ").append(check.get(d, CapacityCheck.PENDING))
                 .append(", new from this meeting: ").append(check.get(d, CapacityCheck.INCOMING))
                 .append(", closed by follow-ups: ").append(check.get(d, CapacityCheck.CLOSING))
                 .append(", projected: ").append(check.get(d, CapacityCheck.PROJECTED)).append('\n');
        }
        facts.append("New tasks:\n");
        for (int i = 0; i < incomingCount; i++) facts.append("- ").append(incomingTitles[i]).append('\n');
        facts.append("Lowest-priority open tasks in this department:\n");
        for (int i = 0; i < candidates.length; i++) {
            facts.append("- ").append(candidates[i].getTaskId()).append(' ').append(candidates[i].getTitle())
                 .append(" (priority ").append(candidates[i].calculatePriorityScore())
                 .append(", due ").append(candidates[i].getDueDate()).append(")\n");
        }
        facts.append("Departments with free slots:");
        boolean anyFree = false;
        for (int i = 0; i < check.size(); i++) {
            if (check.freeSlots(i) > 0 && !check.getName(i).equalsIgnoreCase(department)) {
                facts.append(' ').append(check.getName(i)).append(" (").append(check.freeSlots(i)).append(" free)");
                anyFree = true;
            }
        }
        if (!anyFree) facts.append(" none");

        String prompt = "You are MinitAI, a workload assistant for a Malaysian company. A department would hold "
                + "more pending tasks than its limit. Using ONLY the facts below, recommend in 2-3 short sentences "
                + "what the manager should do: finish or close an existing task, move a low-priority task or a new "
                + "task to a department with free slots, or postpone a new task to the next meeting. Name task ids. "
                + "Plain text, no markdown.\n\n" + facts;
        try {
            String reply = aiHelper.ask(prompt);
            if (reply != null && !reply.trim().isEmpty()) {
                return new String[] { reply.trim(), IlmuAiService.SOURCE_LIVE, null };
            }
            throw new AIServiceException("ILMU AI returned an empty recommendation.");
        } catch (AIServiceException e) {
            String fallback = "ILMU AI is unavailable (" + e.getMessage() + "). Showing MinitAI's own suggestion.";
            AIHelper.logFallback("Capacity advice", fallback);
            return new String[] { offlineAdvice(check, department, candidates), IlmuAiService.SOURCE_OFFLINE, fallback };
        }
    }

    /** The same facts as a plain recommendation, written in Java. */
    static String offlineAdvice(CapacityCheck check, String department, Task[] candidates) {
        int d = check.indexOf(department);
        int over = d < 0 ? 1 : check.get(d, CapacityCheck.PROJECTED) - Department.CAPACITY;
        StringBuilder sb = new StringBuilder();
        sb.append(department).append(" would have ").append(over).append(" task(s) more than its limit of ")
          .append(Department.CAPACITY).append(". ");
        String free = null;
        for (int i = 0; i < check.size(); i++) {
            if (check.freeSlots(i) > 0 && !check.getName(i).equalsIgnoreCase(department)) {
                free = check.getName(i);
                break;
            }
        }
        if (candidates.length > 0) {
            sb.append("Close or finish ").append(candidates[0].getTaskId()).append(" (\"")
              .append(candidates[0].getTitle()).append("\", lowest priority)");
            sb.append(free != null ? ", or move it to " + free + ". " : ". ");
        }
        if (free != null) sb.append("You can also give one of the new tasks to ").append(free).append(".");
        else sb.append("Every department is busy: postpone one new task to the next meeting.");
        return sb.toString();
    }
}
