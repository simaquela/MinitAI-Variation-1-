package minitai.exception;

/**
 * Thrown when a meeting id (e.g. "M-9") does not exist in the meetings array.
 */
public class MeetingNotFoundException extends Exception {

    public MeetingNotFoundException(String meetingId) {
        super("No meeting with id '" + meetingId + "' exists.");
    }
}
