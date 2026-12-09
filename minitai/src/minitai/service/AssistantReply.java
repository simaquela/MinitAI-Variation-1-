package minitai.service;

/**
 * What Lambtae answers: the text, up to two pages to open, up to three
 * actions the person may confirm with one click, and the record ids the answer
 * relies on. Plain arrays with int counters (no collections).
 *
 * An action is never run here: it is only proposed. Running it goes through
 * WorkspaceService.runAssistantAction, which checks the live data and the
 * person's permissions again.
 */
public class AssistantReply {

    public static final String METHOD_AI = "ai";
    public static final String METHOD_RULES = "rules";

    // what the message was, as the model read it; Java only lets a request change data
    public static final String INTENT_CHAT = "chat";
    public static final String INTENT_QUESTION = "question";
    public static final String INTENT_REQUEST = "request";

    // action types Lambtae may propose
    public static final String COMPLETE = "complete"; // mark an open task done
    public static final String ASSIGN = "assign";     // give a task an owner
    public static final String REMIND = "remind";     // @mention the owner in the team channel
    public static final String SHARE = "share";       // open the share dialog of a meeting
    public static final String RENAME = "rename";     // give a task a new title
    public static final String DUE = "due";           // give a task a new due date
    public static final String MOVE = "move";         // move a task to another department
    public static final String REOPEN = "reopen";     // open a done task again
    public static final String COMMENT = "comment";   // post a comment on a task, in the person's name
    public static final String PLAN = "plan";         // plan an upcoming meeting
    public static final String[] ACTION_TYPES = { COMPLETE, ASSIGN, REMIND, SHARE, RENAME, DUE, MOVE, REOPEN, COMMENT, PLAN };

    public static final int MAX_LINKS = 2;
    public static final int MAX_ACTIONS = 3;
    public static final int MAX_CITES = 6;

    private String text = "";
    private String method = METHOD_RULES;
    private String model = "";
    private String fallbackMessage = "";
    private String intent = "";

    private final String[] links = new String[MAX_LINKS];
    private int linkCount = 0;

    // one row per action: type, taskId, person (username), meetingId, plus display names
    private final String[] actionType = new String[MAX_ACTIONS];
    private final String[] actionTask = new String[MAX_ACTIONS];
    private final String[] actionTaskTitle = new String[MAX_ACTIONS];
    private final String[] actionPerson = new String[MAX_ACTIONS];
    private final String[] actionPersonName = new String[MAX_ACTIONS];
    private final String[] actionMeeting = new String[MAX_ACTIONS];
    private final String[] actionMeetingTitle = new String[MAX_ACTIONS];
    // the new value (title, date, department, comment or meeting title), what it replaces, and a meeting's date + time
    private final String[] actionValue = new String[MAX_ACTIONS];
    private final String[] actionBefore = new String[MAX_ACTIONS];
    private final String[] actionWhen = new String[MAX_ACTIONS];
    private int actionCount = 0;

    // exact transcript lines behind a meeting answer (copied from meetings.txt, never written by the AI)
    public static final int MAX_QUOTES = 4;
    private final minitai.model.TranscriptQuote[] quotes = new minitai.model.TranscriptQuote[MAX_QUOTES];
    private int quoteCount = 0;

    private final String[] cites = new String[MAX_CITES];
    private final String[] citeTitles = new String[MAX_CITES];
    private int citeCount = 0;

    public AssistantReply(String text, String method) {
        setText(text);
        this.method = METHOD_AI.equals(method) ? METHOD_AI : METHOD_RULES;
    }

    public String getText() { return text; }
    public void setText(String text) { this.text = text == null ? "" : text.trim(); }
    public String getMethod() { return method; }
    public String getModel() { return model; }
    public void setModel(String model) { this.model = model == null ? "" : model; }
    public String getFallbackMessage() { return fallbackMessage; }

    /** chat, question or request ("" for the keyword router); anything else counts as a question. */
    public String getIntent() { return intent; }
    public void setIntent(String value) {
        String v = value == null ? "" : value.trim().toLowerCase();
        intent = INTENT_CHAT.equals(v) || INTENT_REQUEST.equals(v) ? v : INTENT_QUESTION;
    }
    public void setFallbackMessage(String m) { this.fallbackMessage = m == null ? "" : m; }

    /** Adds a page id once (the caller checks it is a known page). */
    public void addLink(String page) {
        if (page == null || linkCount >= MAX_LINKS) return;
        for (int i = 0; i < linkCount; i++) {
            if (links[i].equals(page)) return;
        }
        links[linkCount++] = page;
    }

    public int getLinkCount() { return linkCount; }
    public String getLink(int i) { return links[i]; }

    /** The links joined with ',' for assistant_chat.txt. */
    public String linksText() {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < linkCount; i++) {
            if (i > 0) sb.append(',');
            sb.append(links[i]);
        }
        return sb.toString();
    }

    /** Adds an already-checked action that needs no new value. */
    public void addAction(String type, String taskId, String taskTitle, String person, String personName,
                          String meetingId, String meetingTitle) {
        addAction(type, taskId, taskTitle, person, personName, meetingId, meetingTitle, "", "", "");
    }

    /**
     * Adds an already-checked action; the same action twice is ignored.
     *
     * @param value  the new title, due date, department, comment text or meeting title ("" when none)
     * @param before what the value replaces, shown on the button ("" when nothing)
     * @param when   date and optional time of a planned meeting ("yyyy-MM-dd" or "yyyy-MM-dd HH:mm")
     */
    public void addAction(String type, String taskId, String taskTitle, String person, String personName,
                          String meetingId, String meetingTitle, String value, String before, String when) {
        if (actionCount >= MAX_ACTIONS) return;
        for (int i = 0; i < actionCount; i++) {
            if (actionType[i].equals(type) && actionTask[i].equals(nz(taskId))
                    && actionMeeting[i].equals(nz(meetingId)) && actionPerson[i].equals(nz(person))
                    && actionValue[i].equals(nz(value))) return;
        }
        actionValue[actionCount] = nz(value);
        actionBefore[actionCount] = nz(before);
        actionWhen[actionCount] = nz(when);
        actionType[actionCount] = type;
        actionTask[actionCount] = nz(taskId);
        actionTaskTitle[actionCount] = nz(taskTitle);
        actionPerson[actionCount] = nz(person);
        actionPersonName[actionCount] = nz(personName);
        actionMeeting[actionCount] = nz(meetingId);
        actionMeetingTitle[actionCount] = nz(meetingTitle);
        actionCount++;
    }

    public int getActionCount() { return actionCount; }
    public String getActionType(int i) { return actionType[i]; }
    public String getActionTask(int i) { return actionTask[i]; }
    public String getActionTaskTitle(int i) { return actionTaskTitle[i]; }
    public String getActionPerson(int i) { return actionPerson[i]; }
    public String getActionPersonName(int i) { return actionPersonName[i]; }
    public String getActionMeeting(int i) { return actionMeeting[i]; }
    public String getActionMeetingTitle(int i) { return actionMeetingTitle[i]; }
    public String getActionValue(int i) { return actionValue[i]; }
    public String getActionBefore(int i) { return actionBefore[i]; }
    public String getActionWhen(int i) { return actionWhen[i]; }

    /** Adds a record id the answer relies on (T-3, M-2) once. */
    public void addCite(String id, String title) {
        if (id == null || citeCount >= MAX_CITES) return;
        for (int i = 0; i < citeCount; i++) {
            if (cites[i].equalsIgnoreCase(id)) return;
        }
        cites[citeCount] = id;
        citeTitles[citeCount] = nz(title);
        citeCount++;
    }

    /** Adds one transcript line the answer is based on (at most MAX_QUOTES). */
    public void addQuote(minitai.model.TranscriptQuote q) {
        if (q != null && quoteCount < MAX_QUOTES) quotes[quoteCount++] = q;
    }

    public int getQuoteCount() { return quoteCount; }
    public minitai.model.TranscriptQuote getQuote(int i) { return quotes[i]; }

    public int getCiteCount() { return citeCount; }
    public String getCite(int i) { return cites[i]; }
    public String getCiteTitle(int i) { return citeTitles[i]; }

    /** True when the type is one Lambtae may propose. */
    public static boolean isKnownAction(String type) {
        for (int i = 0; i < ACTION_TYPES.length; i++) {
            if (ACTION_TYPES[i].equals(type)) return true;
        }
        return false;
    }

    private static String nz(String s) { return s == null ? "" : s.trim(); }
}
