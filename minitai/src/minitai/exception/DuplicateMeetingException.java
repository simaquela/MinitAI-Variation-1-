package minitai.exception;

/**
 * Thrown when committing a meeting whose title already exists
 * (case-insensitive) in the stored meetings array.
 */
public class DuplicateMeetingException extends Exception {

    public DuplicateMeetingException(String title) {
        super("DuplicateMeetingException: A meeting titled '" + title + "' already exists in the system.");
    }
}
