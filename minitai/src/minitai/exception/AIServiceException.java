package minitai.exception;

/**
 * Thrown by AIHelper when the ILMU AI service cannot be used:
 * the API key is missing from config.txt, the internet connection
 * fails, or the server returns an error / unreadable reply.
 * Callers catch it, show a clear fallback message and keep working.
 */
public class AIServiceException extends Exception {

    public AIServiceException(String message) {
        super(message);
    }
}
