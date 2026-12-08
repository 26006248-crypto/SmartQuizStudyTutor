package model;

/** Exception raised when a fixed-capacity array is full. */
public class StorageFullException extends Exception {
    public StorageFullException(String message) {
        super(message);
    }
}
