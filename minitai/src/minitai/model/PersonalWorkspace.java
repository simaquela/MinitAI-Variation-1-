package minitai.model;

import minitai.storage.FileManager;

/**
 * A user's own private workspace (folder personal/<username>/). Only the
 * owner can see it, and the owner may do everything in it, whatever their
 * account role - it is their own notebook of meetings and tasks.
 */
public class PersonalWorkspace extends Workspace {

    public static final String PREFIX = "P-";

    private final String ownerUsername;

    public PersonalWorkspace(String ownerUsername, FileManager data) {
        super(PREFIX + ownerUsername, data);
        this.ownerUsername = ownerUsername;
    }

    public String getOwnerUsername() { return ownerUsername; }

    private boolean isOwner(User user) {
        return user != null && !user.isGuest() && user.getUsername().equalsIgnoreCase(ownerUsername);
    }

    @Override
    public String getKind() { return "PERSONAL"; }

    @Override
    public String getName() { return "Personal"; }

    @Override
    public boolean canView(User user) { return isOwner(user); }

    @Override
    public boolean canEdit(User user) { return isOwner(user); }

    @Override
    public boolean canManage(User user) { return isOwner(user); }

    @Override
    public String roleOf(User user) { return isOwner(user) ? "OWNER" : ""; }

    @Override
    public String getReportPrefix() { return "personal_" + FileManager.safeFolderName(ownerUsername) + "_"; }
}
