package minitai.service;

import minitai.model.Task;
import minitai.model.Workspace;

/**
 * The tasks a person owns in all of their teams, for the "Team tasks" tab of
 * My tasks. Two parallel arrays with one counter: tasks[i] lives in
 * workspaces[i], so the GUI can say which team each task belongs to.
 */
public class TeamTaskList {

    private static final int MAX = 500;
    private final Task[] tasks = new Task[MAX];
    private final Workspace[] workspaces = new Workspace[MAX];
    private int count = 0;

    /** Adds one task with its team; ignores overflow. */
    public void add(Task task, Workspace ws) {
        if (count >= MAX) return;
        tasks[count] = task;
        workspaces[count] = ws;
        count++;
    }

    public int getCount() { return count; }
    public Task getTask(int i) { return tasks[i]; }
    public Workspace getWorkspace(int i) { return workspaces[i]; }
}
