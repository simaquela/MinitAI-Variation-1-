package minitai.exception;

/** A workspace operation could not be fully persisted or recovered. */
public class WorkspaceSaveException extends RuntimeException {
    public WorkspaceSaveException(String message, Throwable cause) {
        super(message, cause);
    }
}
