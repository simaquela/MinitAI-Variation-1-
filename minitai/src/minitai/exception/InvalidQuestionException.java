package minitai.exception;

/**
 * Thrown when a question for "Ask MinitAI" is blank, too short
 * or too long to be answered.
 */
public class InvalidQuestionException extends Exception {

    public InvalidQuestionException(String reason) {
        super("InvalidQuestionException: " + reason);
    }
}
