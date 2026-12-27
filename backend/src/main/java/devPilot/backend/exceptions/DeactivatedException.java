package devPilot.backend.exceptions;

public class DeactivatedException extends RuntimeException {
    /** The website knows this code and shows the matching message. */
    public static final String CODE = "account_deactivated";

    public DeactivatedException() {
        super(CODE);
    }
}
