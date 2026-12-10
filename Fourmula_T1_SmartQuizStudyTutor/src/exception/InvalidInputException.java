package exception;

/** Exception for data that fails validation/business rules. */
public class InvalidInputException extends Exception {
    private static final long serialVersionUID = 1L;
    public InvalidInputException(String message) {
        super(message);
    }
}
