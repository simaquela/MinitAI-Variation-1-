package minitai.model;

/**
 * A captured meeting: raw rojak transcript plus the AI-generated
 * formal minutes committed after human review. The attendee list is
 * stored alongside (semicolon-separated in meetings.txt) so the
 * history archive can show who was present.
 */
public class Meeting {

    private String meetingId;
    private String title;
    private String date;
    private String rawTranscript;
    private String formalMinutes;
    private final String departmentScope;
    private String participants; // ";"-separated attendee names ("" when none)

    public Meeting(String meetingId, String title, String date, String rawTranscript, String formalMinutes) {
        this(meetingId, title, date, rawTranscript, formalMinutes, "");
    }

    public Meeting(String meetingId, String title, String date, String rawTranscript,
                   String formalMinutes, String participants) {
        this(meetingId, title, date, rawTranscript, formalMinutes, participants, "");
    }

    /** Stores the departments approved at commit time, independently of later task moves. */
    public Meeting(String meetingId, String title, String date, String rawTranscript,
                   String formalMinutes, String participants, String departmentScope) {
        this.meetingId = meetingId;
        this.title = title;
        this.date = date;
        this.rawTranscript = rawTranscript;
        this.formalMinutes = formalMinutes;
        this.participants = participants == null ? "" : participants;
        this.departmentScope = departmentScope;
    }

    public String getMeetingId() { return meetingId; }
    public String getTitle() { return title; }
    public String getDate() { return date; }
    public void setDate(String date) { this.date = date; }
    public String getRawTranscript() { return rawTranscript; }
    public String getFormalMinutes() { return formalMinutes; }
    public String getDepartmentScope() { return departmentScope; }
    public String getParticipants() { return participants; }
    public void setFormalMinutes(String formalMinutes) { this.formalMinutes = formalMinutes; }
    public void setParticipants(String participants) { this.participants = participants == null ? "" : participants; }

    /** Splits the stored attendee string into individual names. */
    public String[] getParticipantList() {
        if (participants == null || participants.trim().isEmpty()) return new String[0];
        String[] parts = participants.split(";");
        int count = 0;
        for (int i = 0; i < parts.length; i++) {
            if (!parts[i].trim().isEmpty()) count++;
        }
        String[] result = new String[count];
        int idx = 0;
        for (int i = 0; i < parts.length; i++) {
            String name = parts[i].trim();
            if (!name.isEmpty()) result[idx++] = name;
        }
        return result;
    }
}
