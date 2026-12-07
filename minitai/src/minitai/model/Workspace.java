package minitai.model;

import minitai.storage.FileManager;

/**
 * Abstract parent of the places a user can work in. Each workspace has its
 * own data folder (meetings, tasks, departments, messages), so a personal
 * workspace and every team are completely separate.
 * Subclasses (TeamWorkspace = a company, SampleWorkspace = the guest demo)
 * decide who may see, edit and manage the data, and which departments a
 * person may see or lead, so WorkspaceService checks permissions through
 * polymorphism instead of comparing strings.
 */
public abstract class Workspace {

    protected final String workspaceId;
    protected final FileManager data;

    protected Workspace(String workspaceId, FileManager data) {
        this.workspaceId = workspaceId;
        this.data = data;
    }

    public String getWorkspaceId() { return workspaceId; }
    public FileManager getData() { data.ensureReady(); return data; }

    /** TEAM or SAMPLE (sent to the GUI). */
    public abstract String getKind();

    /** Name shown in the workspace switcher. */
    public abstract String getName();

    /** May this user open the workspace at all? */
    public abstract boolean canView(User user);

    /** May this user change task status, comment and chat? */
    public abstract boolean canEdit(User user);

    /** May this user lead work here: record meetings, assign and review (management and supervisors)? */
    public abstract boolean canManage(User user);

    /** May this user run the company: members, departments, invite code (management only)? */
    public boolean canAdminister(User user) { return canManage(user); }

    /** May this user see the tasks of this department (routing key)? */
    public boolean canSeeDepartment(User user, String routingKey) { return canView(user); }

    /** May this user assign, review and change the tasks of this department? */
    public boolean canLeadDepartment(User user, String routingKey) { return canManage(user); }

    /** The routing key of the user's own department; "" when they see every department or have none. */
    public String departmentOf(User user) { return ""; }

    /** The user's role here, shown next to the workspace name. */
    public abstract String roleOf(User user);

    /** Whether the workspace has a team channel (only teams do). */
    public boolean hasChannel() { return false; }

    /** Prefix for report file names, so reports of different workspaces never overwrite each other. */
    public abstract String getReportPrefix();

    /** Explanation used when canManage() refuses an action. */
    public String manageRefusal(User user, String action) {
        return "You cannot " + action + " in " + getName() + ".";
    }
}
