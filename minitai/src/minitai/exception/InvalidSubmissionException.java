package minitai.exception;

/**
 * Thrown when work submitted for a task is not acceptable: blank or too long,
 * the task is not the submitter's, the task is already approved, or a review
 * is given on a submission that is not waiting for one.
 */
public class InvalidSubmissionException extends Exception {

    public InvalidSubmissionException(String message) {
        super(message);
    }
}
