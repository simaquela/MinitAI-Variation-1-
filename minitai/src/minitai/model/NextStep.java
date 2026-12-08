package minitai.model;

/**
 * One suggestion for "what to do next" on the dashboard, worked out in Java
 * (WorkspaceService.nextSteps) from the live workspace data. The GUI only
 * turns the kind into a sentence in the user's language and a link.
 *
 * Kinds:
 *   PLACE_MEMBERS  - management: people joined but have no department yet
 *   PICK_OWNERS    - a leader: open tasks without an owner (taskId = the most urgent one)
 *   REVIEW_WORK    - a leader: hand-ins wait for a decision
 *   INVITE_PEOPLE  - management: the company has only one member
 *   FIX_RETURNED   - an employee: work came back with feedback (taskId = that task)
 *   START_TASK     - an employee: a task is assigned to them and not handed in (taskId)
 *   WAIT_FOR_PLACE - an employee without a department: management has to place them
 *   FIRST_MEETING  - someone who may record: nothing recorded yet
 */
public class NextStep {

    public static final String PLACE_MEMBERS = "PLACE_MEMBERS";
    public static final String PICK_OWNERS = "PICK_OWNERS";
    public static final String REVIEW_WORK = "REVIEW_WORK";
    public static final String INVITE_PEOPLE = "INVITE_PEOPLE";
    public static final String FIX_RETURNED = "FIX_RETURNED";
    public static final String START_TASK = "START_TASK";
    public static final String WAIT_FOR_PLACE = "WAIT_FOR_PLACE";
    public static final String FIRST_MEETING = "FIRST_MEETING";

    private final String kind;
    private final int count;
    private final String taskId;
    private final String title;
    private final String names;

    /**
     * @param kind   one of the constants above
     * @param count  how many items the step covers (people, tasks, hand-ins)
     * @param taskId the task to open, "" when the step is not about one task
     * @param title  that task's title, ""
     * @param names  full names the step is about (comma separated), ""
     */
    public NextStep(String kind, int count, String taskId, String title, String names) {
        this.kind = kind;
        this.count = count;
        this.taskId = taskId == null ? "" : taskId;
        this.title = title == null ? "" : title;
        this.names = names == null ? "" : names;
    }

    public String getKind() { return kind; }
    public int getCount() { return count; }
    public String getTaskId() { return taskId; }
    public String getTitle() { return title; }
    public String getNames() { return names; }
}
