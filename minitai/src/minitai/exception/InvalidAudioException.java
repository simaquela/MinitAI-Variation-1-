package minitai.exception;

/**
 * Thrown when audio submitted for ILMU ASR v4.2 transcription is missing,
 * empty, corrupted, or recorded in an unsupported language.
 */
public class InvalidAudioException extends Exception {

    public InvalidAudioException(String message) {
        super(message);
    }
}
