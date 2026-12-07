package minitai.model;

/**
 * Abstract parent for every MinitAI account stored in users.txt.
 * Subclasses (MeetingHost, DepartmentLead) override the role-specific
 * methods, so the console menu and the REST API decide what each user may
 * do through polymorphism instead of comparing role strings everywhere.
 */
public abstract class User {

    protected String username;
    protected String password;
    protected String fullName;
    private boolean passwordHashed;
    private String profilePhoto = "";

    protected User(String username, String password, String fullName) {
        this.username = username;
        this.password = password;
        this.fullName = fullName;
    }

    /** Role name written to users.txt and shown in the GUI. */
    public abstract String getRole();

    /** Whether this user may create meetings (AI analysis + commit), delete tasks and rename departments. */
    public abstract boolean canManageMeetings();

    /** Whether this user may change task status (mark completed / pending). */
    public abstract boolean canEditTasks();

    /** Whether this user works on the read-only guest demo data instead of the real files. */
    public boolean isGuest() {
        return false;
    }

    /** Whether this user may create new teams (only a Meeting Host can). */
    public boolean canCreateTeams() {
        return false;
    }

    /** Greeting printed when the user logs in to the console menu. */
    public abstract String getWelcomeMessage();

    public String getUsername() { return username; }
    public String getPassword() { return password; }
    public String getFullName() { return fullName; }
    public boolean isPasswordHashed() { return passwordHashed; }
    public String getProfilePhoto() { return profilePhoto; }

    /** Applies the stored settings after an account record has been read or saved. */
    public void applyAccountSettings(String credential, boolean hashed, String photo) {
        password = credential;
        passwordHashed = hashed;
        profilePhoto = photo;
    }

    /**
     * Factory used when loading users.txt or registering:
     * any role starting with "Meeting Host" becomes a MeetingHost,
     * everything else becomes a DepartmentLead.
     */
    public static User create(String username, String password, String fullName, String role) {
        if (role != null && role.trim().toLowerCase().startsWith("meeting host")) {
            return new MeetingHost(username, password, fullName);
        }
        return new DepartmentLead(username, password, fullName);
    }
}
