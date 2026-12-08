package model;

/** Exception for duplicate IDs/records. */
public class DuplicateRecordException extends Exception {
    public DuplicateRecordException(String message) {
        super(message);
    }
}
