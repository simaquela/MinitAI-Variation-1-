package minitai.exception;

/**
 * Thrown when a submitted meeting transcript is null, blank,
 * or shorter than 15 characters.
 */
public class InvalidTranscriptException extends Exception {

    public InvalidTranscriptException(String reason) {
        super("InvalidTranscriptException: " + reason);
    }
}
