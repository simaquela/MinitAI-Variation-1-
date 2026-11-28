package minitai.exception;

/**
 * Thrown when toggling or deleting a taskId that does not exist
 * in any department's task array.
 */
public class TaskNotFoundException extends Exception {

    public TaskNotFoundException(String taskId) {
        super("TaskNotFoundException: No task with id '" + taskId + "' exists in any department.");
    }
}
