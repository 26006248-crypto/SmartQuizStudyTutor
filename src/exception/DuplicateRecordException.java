package exception;

/** Exception for duplicate IDs/records. */
public class DuplicateRecordException extends Exception {
    private static final long serialVersionUID = 1L;
    public DuplicateRecordException(String message) {
        super(message);
    }
}
