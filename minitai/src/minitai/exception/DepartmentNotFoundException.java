package minitai.exception;

/**
 * Thrown when an operation references a department that does not exist
 * in departments.txt (bad routing key or unknown display name).
 */
public class DepartmentNotFoundException extends Exception {

    public DepartmentNotFoundException(String message) {
        super(message);
    }
}
