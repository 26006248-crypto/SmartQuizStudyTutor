package model;

/** Thrown when a user tries an action their role is not allowed to do. */
public class PermissionDeniedException extends Exception {
    public PermissionDeniedException(String message) {
        super(message);
    }
}
