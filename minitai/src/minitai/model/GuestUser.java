package minitai.model;

/**
 * Guest: a visitor who clicked "Login as guest". Sees the built-in sample
 * workspace (demo/*.txt: example meetings and tasks) and can browse,
 * search and export reports, but cannot change anything.
 * Not stored in users.txt — there is exactly one shared guest account.
 */
public class GuestUser extends User {

    public static final String ROLE = "Guest";
    public static final String USERNAME = "guest";

    public GuestUser() {
        super(USERNAME, "", "Guest Visitor");
    }

    @Override
    public String getRole() {
        return ROLE;
    }

    @Override
    public boolean canManageMeetings() {
        return false;
    }

    @Override
    public boolean canEditTasks() {
        return false;
    }

    @Override
    public boolean isGuest() {
        return true;
    }

    @Override
    public String getWelcomeMessage() {
        return "Welcome, guest. You are viewing built-in SAMPLE meetings and tasks (read-only). "
                + "Log in with a real account to create meetings.";
    }
}
