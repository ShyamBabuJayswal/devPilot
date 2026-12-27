package devPilot.backend.exceptions;

/** Somebody logs in with Google for the first time, but the email address already has a password account. */
public class EmailTakenException extends RuntimeException {
    /** The website knows this code and shows the matching message. */
    public static final String CODE = "email_taken";

    public EmailTakenException() {
        super(CODE);
    }
}
