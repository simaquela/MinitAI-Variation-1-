package minitai.exception;

/**
 * Thrown when a login attempt uses an unknown username or a wrong password.
 */
public class InvalidCredentialsException extends Exception {

    public InvalidCredentialsException() {
        super("Invalid username or password.");
    }
}
