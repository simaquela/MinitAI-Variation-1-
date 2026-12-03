package minitai.exception;

/**
 * Thrown when a new account cannot be registered: missing fields,
 * a short password, an invalid role, or a username that is already taken.
 */
public class InvalidRegistrationException extends Exception {

    public InvalidRegistrationException(String reason) {
        super(reason);
    }
}
