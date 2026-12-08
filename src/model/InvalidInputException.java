package model;

/** Exception for data that fails validation/business rules. */
public class InvalidInputException extends Exception {
    public InvalidInputException(String message) {
        super(message);
    }
}
