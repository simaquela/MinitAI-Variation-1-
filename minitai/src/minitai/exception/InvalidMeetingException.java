package minitai.exception;

/**
 * Thrown when a meeting is committed without a title, date,
 * formal minutes or at least one reviewed task.
 */
public class InvalidMeetingException extends Exception {

    public InvalidMeetingException(String reason) {
        super(reason);
    }
}
