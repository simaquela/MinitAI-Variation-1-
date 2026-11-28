package minitai.model;

/**
 * A captured meeting: raw rojak transcript plus the AI-generated
 * formal minutes committed after human review.
 */
public class Meeting {

    private String meetingId;
    private String title;
    private String date;
    private String rawTranscript;
    private String formalMinutes;

    public Meeting(String meetingId, String title, String date, String rawTranscript, String formalMinutes) {
        this.meetingId = meetingId;
        this.title = title;
        this.date = date;
        this.rawTranscript = rawTranscript;
        this.formalMinutes = formalMinutes;
    }

    public String getMeetingId() { return meetingId; }
    public String getTitle() { return title; }
    public String getDate() { return date; }
    public String getRawTranscript() { return rawTranscript; }
    public String getFormalMinutes() { return formalMinutes; }
    public void setFormalMinutes(String formalMinutes) { this.formalMinutes = formalMinutes; }
}
