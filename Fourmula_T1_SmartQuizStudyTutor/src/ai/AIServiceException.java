package ai;

/**
 * Thrown by AIHelper when the AI cannot answer: missing or invalid config.txt,
 * no internet connection, an HTTP error, or an unreadable reply.
 * Callers catch it, show a clear fallback message and keep the program running.
 */
public class AIServiceException extends Exception {
    public AIServiceException(String message) {
        super(message);
    }

    public AIServiceException(String message, Throwable cause) {
        super(message, cause);
    }
}
