package minitai.exception;

/**
 * Thrown for invalid team changes: a blank or too-long team name, joining a
 * team twice, removing the owner, or leaving a team without a manager.
 */
public class InvalidTeamException extends Exception {

    public InvalidTeamException(String message) {
        super(message);
    }
}
