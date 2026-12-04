package minitai.exception;

/**
 * Thrown when an action proposed by Lambtae (the in-app assistant) can no
 * longer run: the task was finished or deleted in the meantime, the person is
 * no longer in the team, or the action type is unknown.
 */
public class InvalidActionException extends Exception {

    public InvalidActionException(String message) {
        super(message);
    }
}
