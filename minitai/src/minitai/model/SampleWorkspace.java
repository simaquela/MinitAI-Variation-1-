package minitai.model;

import minitai.storage.FileManager;

/**
 * The read-only sample workspace (demo/*.txt) shown to guests. Everyone may
 * look; nobody may change anything. It has a sample channel so guests can
 * see what team chat looks like.
 */
public class SampleWorkspace extends Workspace {

    public static final String ID = "SAMPLE";

    public SampleWorkspace(FileManager data) {
        super(ID, data);
    }

    @Override
    public String getKind() { return "SAMPLE"; }

    @Override
    public String getName() { return "Sample team"; }

    @Override
    public boolean canView(User user) { return true; }

    @Override
    public boolean canEdit(User user) { return false; }

    @Override
    public boolean canManage(User user) { return false; }

    @Override
    public String roleOf(User user) { return "VIEWER"; }

    @Override
    public boolean hasChannel() { return true; }

    @Override
    public String getReportPrefix() { return "sample_"; }

    @Override
    public String manageRefusal(User user, String action) {
        return "A " + user.getRole() + " can only view the sample data. Log in to " + action + ".";
    }
}
