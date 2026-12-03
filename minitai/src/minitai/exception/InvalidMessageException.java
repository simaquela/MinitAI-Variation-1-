package minitai.exception;

/**
 * Thrown when a channel message or task comment is blank or longer than
 * Message.MAX_LENGTH characters, or is posted where chat is not available.
 */
public class InvalidMessageException extends Exception {

    public InvalidMessageException(String message) {
        super(message);
    }
}
