package minitai.service;

import java.time.LocalDate;

import minitai.exception.AIServiceException;
import minitai.model.Department;
import minitai.model.Meeting;
import minitai.model.Task;
import minitai.model.User;
import minitai.model.Workspace;
import minitai.model.UpcomingMeeting;
import minitai.storage.FileManager;

/**
 * Three planning tools around meetings, all computed from the workspace's own
 * data (plain arrays, no collections):
 *
 *   1. draftAgenda  - an agenda for a planned meeting: overdue work, what is due
 *                     around the meeting, and what the last meeting left open.
 *                     ILMU AI words it through AIHelper.ask(); lines that name a
 *                     task or meeting id that does not exist are dropped. Without
 *                     the AI, Java writes the same agenda itself.
 *   2. weeklyReport - the progress of the last 7 days (finished on time / late,
 *                     overdue, due next week, per department, meetings held),
 *                     with a short AI summary on top (or a Java summary offline).
 *   3. calendar     - an iCalendar (.ics) file with the planned meetings and the
 *                     due dates of open tasks, for Google / Outlook calendars.
 *
 * Every text is written in the person's interface language: "en", "ms" or "zh".
 */
public class MeetingPlanner {

    private final AIHelper aiHelper;

    public MeetingPlanner(AIHelper aiHelper) {
        this.aiHelper = aiHelper;
    }

    /** English, Malay or Chinese wording for the chosen language. */
    static String pick(String lang, String en, String ms, String zh) {
        return "ms".equals(lang) ? ms : "zh".equals(lang) ? zh : en;
    }

    private static String langName(String lang) {
        return pick(lang, "English", "Bahasa Melayu", "Simplified Chinese");
    }

    private static String ownerOf(Task t, String[][] people, String lang) {
        if (t.getAssignee().isEmpty()) return pick(lang, "no owner", "tiada pemilik", "未指定负责人");
        for (int i = 0; i < people.length; i++) {
            if (people[i][0].equalsIgnoreCase(t.getAssignee())) return people[i][1];
        }
        return t.getAssignee();
    }

    // =====================================================================
    //  1. Agenda for a planned meeting
    // =====================================================================

    /**
     * @param people {username, display name} pairs of the workspace
     * @return { agenda text, aiSource (ILMU_LIVE / OFFLINE_FALLBACK), fallback message or null }
     */
    public String[] draftAgenda(User user, Workspace workspace, FileManager data, UpcomingMeeting plan, String lang, String[][] people) {
        LocalDate meetingDay = Task.parseDate(plan.getDate());
        if (meetingDay == null) meetingDay = Task.today();

        // ---- facts, gathered with loops over the task array ----
        Task[] open = data.getOpenTasksByDueDate();
        open = WorkspaceService.visibleTasks(user, workspace, open, open.length);
        Task[] overdue = new Task[open.length];
        int overdueCount = 0;
        Task[] dueSoon = new Task[open.length];
        int dueSoonCount = 0;
        for (int i = 0; i < open.length; i++) {
            LocalDate due = Task.parseDate(open[i].getDueDate());
            if (open[i].isOverdue()) overdue[overdueCount++] = open[i];
            else if (due != null && !due.isAfter(meetingDay.plusDays(7))) dueSoon[dueSoonCount++] = open[i];
        }
        Meeting last = data.getMeetingCount() > 0 ? data.getMeetings()[data.getMeetingCount() - 1] : null;
        Task[] lastOpen = new Task[0];
        if (last != null) {
            last = WorkspaceService.visibleMeeting(user, workspace, last);
            Task[] fromLast = data.getTasksForMeeting(last.getMeetingId());
            fromLast = WorkspaceService.visibleTasks(user, workspace, fromLast, fromLast.length);
            int n = 0;
            for (int i = 0; i < fromLast.length; i++) if (!fromLast[i].isCompleted()) n++;
            lastOpen = new Task[n];
            n = 0;
            for (int i = 0; i < fromLast.length; i++) if (!fromLast[i].isCompleted()) lastOpen[n++] = fromLast[i];
        }
        data.rebuildDepartmentTasks();
        StringBuilder full = new StringBuilder();
        for (int d = 0; d < data.getDepartmentCount(); d++) {
            Department dep = data.getDepartments()[d];
            if (workspace.canSeeDepartment(user, dep.getRoutingKey()) && dep.isFull()) full.append(full.length() > 0 ? ", " : "").append(dep.getName());
        }

        StringBuilder facts = new StringBuilder();
        facts.append("PLANNED MEETING: \"").append(plan.getTitle()).append("\" on ").append(plan.getDate())
             .append(plan.getTime().isEmpty() ? "" : " " + plan.getTime())
             .append(plan.getParticipants().isEmpty() ? "" : ", participants " + plan.getParticipants()).append('\n');
        if (!plan.getAgenda().isEmpty()) facts.append("NOTES ALREADY WRITTEN BY THE PLANNER: ").append(plan.getAgenda()).append('\n');
        facts.append("OVERDUE TASKS:\n");
        appendTasks(facts, overdue, overdueCount, people, lang);
        facts.append("DUE WITHIN 7 DAYS OF THE MEETING:\n");
        appendTasks(facts, dueSoon, Math.min(dueSoonCount, 8), people, lang);
        if (last != null) {
            facts.append("LAST MEETING: [").append(last.getMeetingId()).append("] \"").append(last.getTitle())
                 .append("\" on ").append(last.getDate()).append(", still open from it:\n");
            appendTasks(facts, lastOpen, lastOpen.length, people, lang);
        }
        facts.append("DEPARTMENTS AT THEIR LIMIT OF ").append(Department.CAPACITY).append(" OPEN TASKS: ")
             .append(full.length() == 0 ? "none" : full).append('\n');

        String prompt = "You are MinitAI, a meeting assistant for a Malaysian company. Write the agenda for the planned "
                + "meeting below, in " + langName(lang) + ". Use ONLY the facts. 4 to 7 numbered items. Start with "
                + "follow-ups on overdue work, then what is due soon, then what the last meeting left open, then any "
                + "department at its limit, and end with any other business. Under an item, list each task as "
                + "[id] short title - owner, e.g. [T-4] Send the cost sheet - Ahmad. Keep each line short. Plain text, no markdown, "
                + "no bold, no introduction.\n\n" + facts;
        try {
            String reply = aiHelper.ask(prompt); // logged to ai_log.txt by AIHelper
            String checked = dropUnknownIds(reply, data);
            if (checked.trim().isEmpty()) throw new AIServiceException("ILMU AI returned an empty agenda.");
            return new String[] { checked.trim(), IlmuAiService.SOURCE_LIVE, null };
        } catch (AIServiceException e) {
            String message = "ILMU AI is unavailable (" + e.getMessage() + "). MinitAI drafted the agenda itself.";
            AIHelper.logFallback("Agenda draft", message);
            return new String[] { offlineAgenda(plan, overdue, overdueCount, dueSoon, dueSoonCount, last, lastOpen,
                    full.toString(), people, lang), IlmuAiService.SOURCE_OFFLINE, message };
        }
    }

    private static void appendTasks(StringBuilder sb, Task[] tasks, int count, String[][] people, String lang) {
        if (count == 0) sb.append("- none\n");
        for (int i = 0; i < count; i++) {
            Task t = tasks[i];
            sb.append("- [").append(t.getTaskId()).append("] ").append(t.getTitle()).append(" | ")
              .append(t.getDepartmentName()).append(" | owner ").append(ownerOf(t, people, lang))
              .append(" | due ").append(t.getDueDate()).append('\n');
        }
    }

    /** The agenda written by Java when ILMU AI is not available. */
    static String offlineAgenda(UpcomingMeeting plan, Task[] overdue, int overdueCount, Task[] dueSoon, int dueSoonCount,
                                Meeting last, Task[] lastOpen, String full, String[][] people, String lang) {
        StringBuilder sb = new StringBuilder();
        int item = 0;
        if (overdueCount > 0) {
            sb.append(++item).append(". ").append(pick(lang, "Overdue work", "Tugasan lewat", "逾期的工作")).append('\n');
            for (int i = 0; i < overdueCount && i < 6; i++) taskLine(sb, overdue[i], people, lang);
        }
        if (dueSoonCount > 0) {
            sb.append(++item).append(". ").append(pick(lang, "Due in the coming week", "Perlu siap minggu ini",
                    "未来一周要完成的工作")).append('\n');
            for (int i = 0; i < dueSoonCount && i < 6; i++) taskLine(sb, dueSoon[i], people, lang);
        }
        if (last != null && lastOpen.length > 0) {
            sb.append(++item).append(". ").append(pick(lang, "Still open from ", "Masih terbuka dari ", "上次会议未完成："))
              .append(last.getTitle()).append(" [").append(last.getMeetingId()).append("]\n");
            for (int i = 0; i < lastOpen.length && i < 6; i++) taskLine(sb, lastOpen[i], people, lang);
        }
        if (!full.isEmpty()) {
            sb.append(++item).append(". ").append(pick(lang, "Departments at their limit: ",
                    "Jabatan yang sudah penuh: ", "已满的部门：")).append(full).append('\n');
        }
        if (!plan.getAgenda().isEmpty()) {
            sb.append(++item).append(". ").append(plan.getAgenda().replace('\n', ' ')).append('\n');
        }
        sb.append(++item).append(". ").append(pick(lang, "Any other business", "Hal-hal lain", "其他事项"));
        return sb.toString();
    }

    private static void taskLine(StringBuilder sb, Task t, String[][] people, String lang) {
        sb.append("   - [").append(t.getTaskId()).append("] ").append(t.getTitle()).append(" (")
          .append(ownerOf(t, people, lang)).append(", ")
          .append(pick(lang, "due ", "tarikh akhir ", "截止 ")).append(t.getDueDate()).append(")\n");
    }

    /** Drops every line that names a T-n / M-n id the workspace does not have (no invented work). */
    static String dropUnknownIds(String text, FileManager data) {
        if (text == null) return "";
        String[] lines = text.replace("\r", "").split("\n");
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < lines.length; i++) {
            if (namesUnknownId(lines[i], data)) continue;
            sb.append(lines[i]).append('\n');
        }
        return sb.toString().replace("**", "");
    }

    private static boolean namesUnknownId(String line, FileManager data) {
        for (int i = 0; i + 2 < line.length(); i++) {
            char c = line.charAt(i);
            if ((c != 'T' && c != 'M') || line.charAt(i + 1) != '-' || !Character.isDigit(line.charAt(i + 2))) continue;
            if (i > 0 && Character.isLetterOrDigit(line.charAt(i - 1))) continue;
            int end = i + 2;
            while (end < line.length() && Character.isDigit(line.charAt(end))) end++;
            String id = line.substring(i, end);
            boolean known = c == 'T' ? data.findTask(id) != null : data.findMeeting(id) != null;
            if (!known) return true;
        }
        return false;
    }

    // =====================================================================
    //  2. Weekly progress report
    // =====================================================================

    /**
     * Progress of the last 7 days (today included).
     *
     * @return { report text, aiSource, fallback message or null }; the numbers are in the text
     */
    public String[] weeklyReport(User user, Workspace workspace, FileManager data, String[][] people, String lang) {
        LocalDate today = Task.today();
        LocalDate start = today.minusDays(6);
        data.rebuildDepartmentTasks();
        Task[] tasks = WorkspaceService.visibleTasks(user, workspace, data.getTasks(), data.getTaskCount());
        int taskCount = tasks.length;

        int doneOnTime = 0, doneLate = 0, created = 0, overdueNow = 0, dueNext = 0;
        Task[] overdueList = new Task[taskCount];
        Task[] nextList = new Task[taskCount];
        Task[] doneList = new Task[taskCount];
        int doneListCount = 0;
        for (int i = 0; i < taskCount; i++) {
            Task t = tasks[i];
            LocalDate due = Task.parseDate(t.getDueDate());
            if (t.isCompleted()) {
                LocalDate done = Task.parseDate(t.getCompletedDate());
                if (done != null && !done.isBefore(start) && !done.isAfter(today)) {
                    if (due == null || !done.isAfter(due)) doneOnTime++;
                    else doneLate++;
                    doneList[doneListCount++] = t;
                }
            } else if (t.isOverdue()) {
                overdueList[overdueNow++] = t;
            } else if (due != null && !due.isAfter(today.plusDays(7))) {
                nextList[dueNext++] = t;
            }
            Meeting from = data.findMeeting(t.getMeetingId());
            LocalDate made = from == null ? null : Task.parseDate(from.getDate());
            if (made != null && !made.isBefore(start) && !made.isAfter(today)) created++;
        }
        Meeting[] meetings = data.getMeetings();
        StringBuilder held = new StringBuilder();
        int meetingsHeld = 0;
        for (int i = 0; i < data.getMeetingCount(); i++) {
            LocalDate d = Task.parseDate(meetings[i].getDate());
            if (d != null && !d.isBefore(start) && !d.isAfter(today)) {
                meetingsHeld++;
                held.append("   - [").append(meetings[i].getMeetingId()).append("] ").append(meetings[i].getTitle())
                    .append(" (").append(meetings[i].getDate()).append(")\n");
            }
        }

        // per department: finished this week / open / overdue (2D int array, one row per department)
        int deptCount = data.getDepartmentCount();
        int[][] perDept = new int[deptCount][3];
        for (int d = 0; d < deptCount; d++) {
            String name = data.getDepartments()[d].getName();
            for (int i = 0; i < taskCount; i++) {
                Task t = tasks[i];
                if (!name.equals(t.getDepartmentName())) continue;
                if (t.isCompleted()) {
                    LocalDate done = Task.parseDate(t.getCompletedDate());
                    if (done != null && !done.isBefore(start)) perDept[d][0]++;
                } else {
                    perDept[d][1]++;
                    if (t.isOverdue()) perDept[d][2]++;
                }
            }
        }

        StringBuilder body = new StringBuilder();
        body.append(pick(lang, "Finished this week: ", "Siap minggu ini: ", "本周完成："))
            .append(doneOnTime + doneLate).append(pick(lang, " (on time ", " (tepat masa ", "（准时 "))
            .append(doneOnTime).append(pick(lang, ", late ", ", lewat ", "，迟交 ")).append(doneLate)
            .append(pick(lang, ")\n", ")\n", "）\n"));
        body.append(pick(lang, "New tasks from meetings: ", "Tugasan baharu daripada mesyuarat: ", "会议产生的新任务："))
            .append(created).append('\n');
        body.append(pick(lang, "Overdue now: ", "Lewat sekarang: ", "目前逾期：")).append(overdueNow).append('\n');
        body.append(pick(lang, "Due in the next 7 days: ", "Perlu siap dalam 7 hari: ", "未来 7 天截止："))
            .append(dueNext).append("\n\n");

        body.append(pick(lang, "BY DEPARTMENT (finished this week / open / overdue)",
                "MENGIKUT JABATAN (siap minggu ini / terbuka / lewat)", "按部门（本周完成 / 未完成 / 逾期）")).append('\n');
        for (int d = 0; d < deptCount; d++) {
            Department department = data.getDepartments()[d];
            if (!workspace.canSeeDepartment(user, department.getRoutingKey())) continue;
            body.append("   ").append(department.getName()).append(": ")
                .append(perDept[d][0]).append(" / ").append(perDept[d][1]).append(" / ").append(perDept[d][2]).append('\n');
        }
        body.append('\n').append(pick(lang, "MEETINGS HELD", "MESYUARAT DIADAKAN", "本周会议")).append('\n');
        body.append(meetingsHeld == 0 ? "   - " + pick(lang, "none", "tiada", "无") + "\n" : held.toString());
        body.append('\n').append(pick(lang, "OVERDUE", "LEWAT", "逾期任务")).append('\n');
        appendReportTasks(body, overdueList, overdueNow, people, lang);
        body.append('\n').append(pick(lang, "DUE NEXT WEEK", "PERLU SIAP MINGGU DEPAN", "下周截止")).append('\n');
        appendReportTasks(body, nextList, dueNext, people, lang);
        body.append('\n').append(pick(lang, "FINISHED THIS WEEK", "SIAP MINGGU INI", "本周已完成")).append('\n');
        appendReportTasks(body, doneList, doneListCount, people, lang);

        String period = start + " - " + today;
        String header = pick(lang, "WEEKLY PROGRESS REPORT", "LAPORAN KEMAJUAN MINGGUAN", "每周进度报告")
                + "\n" + workspace.getName() + " · " + period + "\n\n";

        String prompt = "You are MinitAI. Write a 2 to 3 sentence summary of this team's week for its manager, in "
                + langName(lang) + ". Use ONLY the numbers and tasks below; say what went well, what is at risk "
                + "and the one thing to act on first, naming its task id. Plain text, no markdown.\n\n" + body;
        String summary;
        String source;
        String fallback = null;
        try {
            summary = dropUnknownIds(aiHelper.ask(prompt), data).trim();
            if (summary.isEmpty()) throw new AIServiceException("ILMU AI returned an empty summary.");
            source = IlmuAiService.SOURCE_LIVE;
        } catch (AIServiceException e) {
            fallback = "ILMU AI is unavailable (" + e.getMessage() + "). The summary was written by MinitAI.";
            AIHelper.logFallback("Weekly report", fallback);
            source = IlmuAiService.SOURCE_OFFLINE;
            summary = offlineSummary(doneOnTime, doneLate, overdueNow, dueNext,
                    overdueNow > 0 ? overdueList[0] : null, lang);
        }
        String text = header + pick(lang, "SUMMARY", "RINGKASAN", "摘要") + "\n" + summary + "\n\n" + body;
        return new String[] { text, source, fallback };
    }

    private static void appendReportTasks(StringBuilder sb, Task[] tasks, int count, String[][] people, String lang) {
        if (count == 0) sb.append("   - ").append(pick(lang, "none", "tiada", "无")).append('\n');
        for (int i = 0; i < count && i < 12; i++) {
            Task t = tasks[i];
            sb.append("   - [").append(t.getTaskId()).append("] ").append(t.getTitle()).append(" - ")
              .append(t.getDepartmentName()).append(", ").append(ownerOf(t, people, lang)).append(", ")
              .append(t.isCompleted() ? pick(lang, "done ", "siap ", "完成于 ") + t.getCompletedDate()
                                      : pick(lang, "due ", "tarikh akhir ", "截止 ") + t.getDueDate()).append('\n');
        }
        if (count > 12) sb.append("   ").append(pick(lang, "and ", "dan ", "另外 ")).append(count - 12)
                          .append(pick(lang, " more", " lagi", " 项")).append('\n');
    }

    /** The summary sentence written by Java when ILMU AI is not available. */
    static String offlineSummary(int onTime, int late, int overdue, int dueNext, Task first, String lang) {
        int done = onTime + late;
        String s = pick(lang,
                done + " task(s) were finished this week, " + onTime + " of them on time. " + overdue
                        + " task(s) are overdue and " + dueNext + " are due in the next 7 days.",
                done + " tugasan siap minggu ini, " + onTime + " daripadanya tepat masa. " + overdue
                        + " tugasan lewat dan " + dueNext + " perlu siap dalam 7 hari.",
                "本周完成了 " + done + " 项任务，其中 " + onTime + " 项准时完成。目前有 " + overdue
                        + " 项逾期，未来 7 天有 " + dueNext + " 项截止。");
        if (first != null) {
            s += pick(lang, " Start with [" + first.getTaskId() + "] " + first.getTitle() + ".",
                    " Mulakan dengan [" + first.getTaskId() + "] " + first.getTitle() + ".",
                    "建议先处理 [" + first.getTaskId() + "] " + first.getTitle() + "。");
        }
        return s;
    }

    // =====================================================================
    //  3. Calendar (.ics) export
    // =====================================================================

    /**
     * iCalendar text (RFC 5545) with the planned meetings and, when wanted, the
     * due dates of open tasks (all of them, or only this person's).
     *
     * @param username the person (for "mine"); tasks: "all", "mine" or "none"
     */
    public static String calendar(FileManager data, String workspaceName, String username, String tasks, String lang) {
        StringBuilder sb = new StringBuilder();
        line(sb, "BEGIN:VCALENDAR");
        line(sb, "VERSION:2.0");
        line(sb, "PRODID:-//MinitAI//WIX1002 Hackathon//EN");
        line(sb, "CALSCALE:GREGORIAN");
        line(sb, "X-WR-CALNAME:" + escapeIcs("MinitAI - " + workspaceName));
        line(sb, "X-WR-TIMEZONE:Asia/Kuala_Lumpur");
        String stamp = java.time.LocalDateTime.now().format(java.time.format.DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss"));

        UpcomingMeeting[] plans = data.getUpcomingSorted();
        for (int i = 0; i < plans.length; i++) {
            UpcomingMeeting u = plans[i];
            String day = u.getDate().replace("-", "");
            line(sb, "BEGIN:VEVENT");
            line(sb, "UID:" + u.getId() + "-" + day + "@minitai");
            line(sb, "DTSTAMP:" + stamp);
            if (u.getTime().isEmpty()) {
                line(sb, "DTSTART;VALUE=DATE:" + day);
            } else {
                String start = day + "T" + u.getTime().replace(":", "") + "00";
                java.time.LocalDateTime end = java.time.LocalDateTime.parse(u.getDate() + "T" + u.getTime()).plusHours(1);
                line(sb, "DTSTART;TZID=Asia/Kuala_Lumpur:" + start);
                line(sb, "DTEND;TZID=Asia/Kuala_Lumpur:" + end.format(java.time.format.DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss")));
            }
            line(sb, "SUMMARY:" + escapeIcs(u.getTitle()));
            StringBuilder desc = new StringBuilder();
            if (!u.getParticipants().isEmpty()) desc.append(pick(lang, "Participants: ", "Peserta: ", "参与者：")).append(u.getParticipants()).append('\n');
            if (!u.getAgenda().isEmpty()) desc.append(pick(lang, "Agenda:\n", "Agenda:\n", "议程：\n")).append(u.getAgenda());
            if (desc.length() > 0) line(sb, "DESCRIPTION:" + escapeIcs(desc.toString().trim()));
            if (!u.getLink().isEmpty()) {
                line(sb, "URL:" + u.getLink());
                line(sb, "LOCATION:" + escapeIcs(u.getPlatform().isEmpty() ? u.getLink() : u.getPlatform()));
            }
            line(sb, "END:VEVENT");
        }

        if (!"none".equals(tasks)) {
            Task[] open = data.getOpenTasksByDueDate();
            for (int i = 0; i < open.length; i++) {
                Task t = open[i];
                if ("mine".equals(tasks) && !t.isAssignedTo(username)) continue;
                LocalDate due = Task.parseDate(t.getDueDate());
                if (due == null) continue;
                line(sb, "BEGIN:VEVENT");
                line(sb, "UID:" + t.getTaskId() + "-due@minitai");
                line(sb, "DTSTAMP:" + stamp);
                line(sb, "DTSTART;VALUE=DATE:" + t.getDueDate().replace("-", ""));
                line(sb, "DTEND;VALUE=DATE:" + due.plusDays(1).toString().replace("-", ""));
                line(sb, "SUMMARY:" + escapeIcs(pick(lang, "Due: ", "Tarikh akhir: ", "截止：") + t.getTitle()));
                line(sb, "DESCRIPTION:" + escapeIcs(t.getTaskId() + " · " + t.getDepartmentName() + " · "
                        + t.getTaskType() + (t.getMeetingId().isEmpty() ? "" : " · " + t.getMeetingId())));
                line(sb, "TRANSP:TRANSPARENT");
                line(sb, "END:VEVENT");
            }
        }
        line(sb, "END:VCALENDAR");
        return sb.toString();
    }

    /** One content line, folded at 75 octets as RFC 5545 asks, ending in CRLF. */
    private static void line(StringBuilder sb, String content) {
        byte[] bytes = content.getBytes(java.nio.charset.StandardCharsets.UTF_8);
        if (bytes.length <= 75) {
            sb.append(content).append("\r\n");
            return;
        }
        // fold on character boundaries so multi-byte (Chinese) text is never split
        int used = 0;
        boolean first = true;
        StringBuilder piece = new StringBuilder();
        for (int i = 0; i < content.length(); i++) {
            String ch = content.substring(i, i + 1);
            int size = ch.getBytes(java.nio.charset.StandardCharsets.UTF_8).length;
            int limit = first ? 75 : 74;
            if (used + size > limit) {
                sb.append(first ? "" : " ").append(piece).append("\r\n");
                piece.setLength(0);
                used = 0;
                first = false;
            }
            piece.append(ch);
            used += size;
        }
        sb.append(first ? "" : " ").append(piece).append("\r\n");
    }

    /** Escapes text values: backslash, comma, semicolon and line breaks. */
    static String escapeIcs(String s) {
        if (s == null) return "";
        return s.replace("\\", "\\\\").replace(";", "\\;").replace(",", "\\,").replace("\r", "").replace("\n", "\\n");
    }
}
