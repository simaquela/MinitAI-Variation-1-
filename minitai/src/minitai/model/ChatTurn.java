package minitai.model;

/**
 * One line of a person's private conversation with Lambtae, the in-app
 * assistant (assistant_chat.txt in each workspace folder). Only the person who
 * wrote it ever sees it. Proposed actions are not stored: they are checked
 * again against the live data each time, so an old one is never run.
 */
public class ChatTurn {

    public static final String USER = "USER";
    public static final String ASSISTANT = "ASSISTANT";

    private final String username;   // whose conversation this is
    private final String role;       // USER or ASSISTANT
    private final String timestamp;  // yyyy-MM-dd HH:mm
    private final String text;
    private final String links;      // page ids separated by ',' (assistant only)
    private final String method;     // "ai" or "rules" (assistant only)

    public ChatTurn(String username, String role, String timestamp, String text, String links, String method) {
        this.username = username == null ? "" : username;
        this.role = ASSISTANT.equals(role) ? ASSISTANT : USER;
        this.timestamp = timestamp == null ? "" : timestamp;
        this.text = text == null ? "" : text;
        this.links = links == null ? "" : links;
        this.method = method == null ? "" : method;
    }

    public String getUsername() { return username; }
    public String getRole() { return role; }
    public String getTimestamp() { return timestamp; }
    public String getText() { return text; }
    public String getLinks() { return links; }
    public String getMethod() { return method; }
    public boolean isFromUser() { return USER.equals(role); }

    /** True when this line belongs to the given person (case-insensitive). */
    public boolean belongsTo(String user) {
        return user != null && username.equalsIgnoreCase(user.trim());
    }
}
