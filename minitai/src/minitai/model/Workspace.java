package minitai.model;

import minitai.storage.FileManager;

/**
 * Abstract parent of the places a user can work in. Each workspace has its
 * own data folder (meetings, tasks, departments, messages), so a personal
 * workspace and every team are completely separate.
 * Subclasses (PersonalWorkspace, TeamWorkspace, SampleWorkspace) decide who
 * may see, edit and manage the data, so WorkspaceService checks permissions
 * through polymorphism instead of comparing strings.
 */
public abstract class Workspace {

    protected final String workspaceId;
    protected final FileManager data;

    protected Workspace(String workspaceId, FileManager data) {
        this.workspaceId = workspaceId;
        this.data = data;
    }

    public String getWorkspaceId() { return workspaceId; }
    public FileManager getData() { return data; }

    /** PERSONAL, TEAM or SAMPLE (sent to the GUI). */
    public abstract String getKind();

    /** Name shown in the workspace switcher. */
    public abstract String getName();

    /** May this user open the workspace at all? */
    public abstract boolean canView(User user);

    /** May this user change task status, comment and chat? */
    public abstract boolean canEdit(User user);

    /** May this user create meetings, delete tasks and rename departments? */
    public abstract boolean canManage(User user);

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
