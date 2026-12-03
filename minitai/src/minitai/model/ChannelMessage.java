package minitai.model;

/** A post in the team's "general" channel, visible to every member. */
public class ChannelMessage extends Message {

    public static final String KIND = "CHANNEL";
    public static final String THREAD = "general";

    public ChannelMessage(int seq, String author, String authorName, String timestamp, String text) {
        super(seq, author, authorName, timestamp, text);
    }

    @Override
    public String getKind() { return KIND; }

    @Override
    public String getThreadId() { return THREAD; }

    @Override
    public String getThreadLabel() { return "[#" + THREAD + "]"; }
}
