package minitai.exception;

/** Thrown when a submission id (S-n) does not exist in the workspace. */
public class SubmissionNotFoundException extends Exception {

    public SubmissionNotFoundException(String submissionId) {
        super("Submission " + submissionId + " was not found.");
    }
}
