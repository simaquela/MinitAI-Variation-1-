package minitai.model;

/**
 * Abstract parent of everything people write to each other in a workspace
 * (a line of messages.txt). Subclasses decide which thread the message
 * belongs to: ChannelMessage (the team channel) or TaskComment (one task).
 * Mentions ("@username") are found here in Java with String methods.
 */
public abstract class Message {

    public static final int MAX_LENGTH = 1000;

    protected final int seq;               // 1, 2, 3 … per workspace; also the read marker
    protected final String authorUsername;
    protected final String authorName;
    protected String timestamp;            // yyyy-MM-dd HH:mm
    protected final String text;

    protected Message(int seq, String authorUsername, String authorName, String timestamp, String text) {
        this.seq = seq;
        this.authorUsername = authorUsername;
        this.authorName = authorName;
        this.timestamp = timestamp;
        this.text = text;
    }

    /** CHANNEL or TASK: the first column of messages.txt. */
    public abstract String getKind();

    /** Which conversation the message belongs to: "general" or a task id. */
    public abstract String getThreadId();

    /** One line for the console, e.g. "[#general]" or "[T-4]". */
    public abstract String getThreadLabel();

    public int getSeq() { return seq; }
    public String getMessageId() { return "MSG-" + seq; }
    public String getAuthorUsername() { return authorUsername; }
    public String getAuthorName() { return authorName; }
    public String getTimestamp() { return timestamp; }
    public String getText() { return text; }

    /** Moves the date part by some days (used only to keep the guest sample data current). */
    public void shiftDays(int days) {
        if (timestamp.length() < 10) return;
        timestamp = Task.addDays(timestamp.substring(0, 10), days) + timestamp.substring(10);
    }

    /**
     * True when the text contains "@username" as a whole word
     * (case-insensitive), e.g. "@lead can you check?".
     */
    public boolean mentions(String username) {
        if (username == null || username.isEmpty()) return false;
        String lower = text.toLowerCase();
        String target = "@" + username.toLowerCase();
        int from = 0;
        while (true) {
            int at = lower.indexOf(target, from);
            if (at < 0) return false;
            int end = at + target.length();
            boolean wordEnd = end >= lower.length() || !isNameChar(lower.charAt(end));
            boolean wordStart = at == 0 || !isNameChar(lower.charAt(at - 1));
            if (wordEnd && wordStart) return true;
            from = at + 1;
        }
    }

    private static boolean isNameChar(char c) {
        return Character.isLetterOrDigit(c) || c == '_' || c == '.' || c == '-';
    }

    /** Factory used when loading messages.txt. */
    public static Message create(String kind, int seq, String threadId, String author,
                                 String authorName, String timestamp, String text) {
        if (TaskComment.KIND.equals(kind)) {
            return new TaskComment(seq, threadId, author, authorName, timestamp, text);
        }
        return new ChannelMessage(seq, author, authorName, timestamp, text);
    }
}
