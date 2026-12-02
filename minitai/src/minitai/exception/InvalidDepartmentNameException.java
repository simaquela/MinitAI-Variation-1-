package minitai.exception;

/**
 * Thrown when a department rename uses an invalid name: blank, too long,
 * contains the pipe delimiter used by the .txt persistence format, or
 * collides with another department's name (case-insensitive).
 */
public class InvalidDepartmentNameException extends Exception {

    public InvalidDepartmentNameException(String message) {
        super(message);
    }
}
