package model;

/** Thrown when a user, question, course or other record ID cannot be found. */
public class RecordNotFoundException extends Exception {
    public RecordNotFoundException(String message) {
        super(message);
    }
}
