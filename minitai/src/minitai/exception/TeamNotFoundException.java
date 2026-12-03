package minitai.exception;

/**
 * Thrown when a team id or an invite code does not match any team in
 * teams.txt (for example a mistyped invite code).
 */
public class TeamNotFoundException extends Exception {

    public TeamNotFoundException(String message) {
        super(message);
    }
}
