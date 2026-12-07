package minitai.model;

import java.time.LocalDate;

/**
 * A meeting that is planned but has not happened yet (upcoming_meetings.txt in
 * each workspace folder). A manager plans it with a date, a time, an optional
 * meeting link (Teams / Meet / Zoom) and an agenda. When it starts, the New
 * meeting page is filled from it; when a meeting with the same title is saved,
 * the plan is removed (WorkspaceService.commitMeeting).
 */
public class UpcomingMeeting {

    private final String id;           // U-1, U-2 ...
    private String title;
    private String date;               // yyyy-MM-dd
    private String time;               // HH:mm, or empty
    private String link;               // meeting link, or empty
    private String participants;       // names separated by ", "
    private String agenda;             // free text, may hold line breaks
    private final String createdBy;    // username of the manager who planned it

    public UpcomingMeeting(String id, String title, String date, String time, String link,
                           String participants, String agenda, String createdBy) {
        this.id = id;
        this.title = title == null ? "" : title.trim();
        this.date = date == null ? "" : date.trim();
        this.time = time == null ? "" : time.trim();
        this.link = link == null ? "" : link.trim();
        this.participants = participants == null ? "" : participants.trim();
        this.agenda = agenda == null ? "" : agenda.trim();
        this.createdBy = createdBy == null ? "" : createdBy.trim();
    }

    public String getId() { return id; }
    public String getTitle() { return title; }
    public String getDate() { return date; }
    public String getTime() { return time; }
    public String getLink() { return link; }
    public String getParticipants() { return participants; }
    public String getAgenda() { return agenda; }
    /** The planner keeps (and may edit) an agenda draft. */
    public void setAgenda(String agenda) { this.agenda = agenda == null ? "" : agenda.trim(); }
    public String getCreatedBy() { return createdBy; }

    /** Days from today until the meeting: 0 = today, negative = the date has passed. */
    public int getDaysUntil() {
        LocalDate d = Task.parseDate(date);
        if (d == null) return 0;
        return (int) java.time.temporal.ChronoUnit.DAYS.between(Task.today(), d);
    }

    /** True once the day of the meeting is over. */
    public boolean isPast() {
        return getDaysUntil() < 0;
    }

    /** Sort key "yyyy-MM-dd HH:mm" (a meeting without a time sorts first on its day). */
    public String sortKey() {
        return date + " " + (time.isEmpty() ? "00:00" : time);
    }

    /** Which app the link opens, for the label next to it ("" when unknown). */
    public String getPlatform() {
        String l = link.toLowerCase();
        if (l.contains("teams.microsoft") || l.contains("teams.live") || l.contains("teams.cloud.microsoft")) return "Microsoft Teams";
        if (l.contains("meet.google")) return "Google Meet";
        if (l.contains("zoom.us") || l.contains("zoom.com")) return "Zoom";
        return "";
    }
}
