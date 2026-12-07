package minitai.model;

/**
 * One line of a saved meeting transcript, word for word, used as evidence
 * under an Ask MinitAI answer. Its reference "[M-7 #3]" means line 3 of
 * meeting M-7. The text is copied from meetings.txt, never written by the AI,
 * so the person can check what was really said.
 */
public class TranscriptQuote {

    private final String meetingId;
    private final String meetingTitle;
    private final int lineNo;        // 1-based line number in the transcript
    private final String speaker;    // "" when the line has no "Name:" label
    private final String text;       // the exact words
    private boolean cited;           // true when the answer refers to it

    public TranscriptQuote(String meetingId, String meetingTitle, int lineNo, String speaker, String text) {
        this.meetingId = meetingId;
        this.meetingTitle = meetingTitle == null ? "" : meetingTitle;
        this.lineNo = lineNo;
        this.speaker = speaker == null ? "" : speaker.trim();
        this.text = text == null ? "" : text.trim();
    }

    /** "M-7 #3", the reference used in answers. */
    public String getRef() { return meetingId + " #" + lineNo; }

    public String getMeetingId() { return meetingId; }
    public String getMeetingTitle() { return meetingTitle; }
    public int getLineNo() { return lineNo; }
    public String getSpeaker() { return speaker; }
    public String getText() { return text; }
    public boolean isCited() { return cited; }
    public void setCited(boolean cited) { this.cited = cited; }
}
