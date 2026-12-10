package model;

/** Thrown when a login fails (wrong password, bad Google sign-in) or a request has no valid session. */
public class AuthenticationException extends Exception {
    public AuthenticationException(String message) { super(message); }
}
