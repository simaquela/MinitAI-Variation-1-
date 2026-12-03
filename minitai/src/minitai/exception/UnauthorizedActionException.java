package minitai.exception;

/**
 * Thrown when a user tries an action their role does not allow,
 * e.g. a Department Lead creating a meeting or deleting a task,
 * or when no logged-in user is supplied.
 */
public class UnauthorizedActionException extends Exception {

    public UnauthorizedActionException(String reason) {
        super(reason);
    }
}
