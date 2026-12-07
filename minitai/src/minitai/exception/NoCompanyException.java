package minitai.exception;

/**
 * Thrown when a signed-in account does not belong to any company yet. The
 * GUI then shows only "join a company with an invite code" (or "create a
 * company" for a Meeting Host account).
 */
public class NoCompanyException extends UnauthorizedActionException {

    public NoCompanyException() {
        super("You are not in a company yet. Join one with the invite code from your management, "
                + "or create one if you run the company.");
    }
}
