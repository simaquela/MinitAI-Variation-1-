package minitai.model;

import minitai.exception.DepartmentCapacityExceededException;
import minitai.exception.TaskNotFoundException;

/**
 * A company department holding a fixed-capacity plain array of tasks.
 * Capacity is deliberately small (5) so DepartmentCapacityExceededException
 * is easy to demonstrate during the hackathon demo.
 *
 * Each department has a stable ROUTING KEY (the canonical internal name the
 * AI classifier and capacity logic key on — "Marketing", "Finance", …) and a
 * renameable DISPLAY NAME the user sees everywhere in the GUI. Renaming only
 * changes the display name, so AI routing keeps working while the board,
 * minutes, task cards and dropdowns all show the user's chosen label.
 */
public class Department {

    public static final int CAPACITY = 5;
    /** Canonical routing keys in fixed column order. */
    public static final String[] ROUTING_KEYS = {"Marketing", "Finance", "Engineering", "Operations"};

    private final String routingKey;
    private String name;
    private Task[] tasks = new Task[CAPACITY];
    private int taskCount = 0;

    public Department(String routingKey, String name) {
        this.routingKey = routingKey;
        this.name = name;
    }

    /** Convenience constructor: display name equals the routing key. */
    public Department(String routingKey) {
        this(routingKey, routingKey);
    }

    public String getRoutingKey() { return routingKey; }
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }

    public Task[] getTasks() { return tasks; }

    public int getTaskCount() { return taskCount; }

    /** Manual array insertion with capacity guard. */
    public void addTask(Task task) throws DepartmentCapacityExceededException {
        if (taskCount >= tasks.length) {
            throw new DepartmentCapacityExceededException(name, tasks.length);
        }
        tasks[taskCount] = task;
        taskCount++;
    }

    /** Linear search + left-shift deletion. */
    public void removeTask(String taskId) throws TaskNotFoundException {
        int foundIndex = -1;
        for (int i = 0; i < taskCount; i++) {
            if (tasks[i].getTaskId().equals(taskId)) {
                foundIndex = i;
                break;
            }
        }
        if (foundIndex == -1) {
            throw new TaskNotFoundException(taskId);
        }
        for (int i = foundIndex; i < taskCount - 1; i++) {
            tasks[i] = tasks[i + 1];
        }
        tasks[taskCount - 1] = null;
        taskCount--;
    }

    /** Linear search toggle of PENDING / COMPLETED status. */
    public Task toggleTask(String taskId) throws TaskNotFoundException {
        for (int i = 0; i < taskCount; i++) {
            if (tasks[i].getTaskId().equals(taskId)) {
                Task t = tasks[i];
                if ("PENDING".equals(t.getStatus())) {
                    t.setStatus("COMPLETED");
                } else {
                    t.setStatus("PENDING");
                }
                return t;
            }
        }
        throw new TaskNotFoundException(taskId);
    }

    /** Linear search by taskId; returns null when absent. */
    public Task findTask(String taskId) {
        for (int i = 0; i < taskCount; i++) {
            if (tasks[i].getTaskId().equals(taskId)) {
                return tasks[i];
            }
        }
        return null;
    }

    /** Empties the department before tasks are re-segregated into it. */
    public void clearTasks() {
        for (int i = 0; i < tasks.length; i++) tasks[i] = null;
        taskCount = 0;
    }
}
