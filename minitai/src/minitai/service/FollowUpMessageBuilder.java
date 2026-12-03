package minitai.service;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

import minitai.model.Department;
import minitai.model.Meeting;
import minitai.model.Task;

/**
 * Builds a ready-to-send follow-up message for one meeting, in English or
 * Bahasa Melayu, formatted for WhatsApp (*bold*) and readable in e-mail.
 * Tasks are grouped by department; each line shows the owner, the due date
 * and whether it is done or overdue. Built entirely in Java with loops.
 */
public class FollowUpMessageBuilder {

    private FollowUpMessageBuilder() { }

    /**
     * @param meeting    the meeting to follow up
     * @param tasks      the meeting's tasks (right-sized array)
     * @param deptFilter a department display name, or null / "" for all
     * @param lang       "ms" for Bahasa Melayu, anything else English
     * @param people     {username, fullName} pairs used to print owner names
     */
    public static String build(Meeting meeting, Task[] tasks, Department[] departments, int departmentCount,
                               String deptFilter, String lang, String[][] people) {
        boolean ms = "ms".equals(lang);
        Locale locale = ms ? Locale.forLanguageTag("ms-MY") : Locale.forLanguageTag("en-MY");
        boolean all = deptFilter == null || deptFilter.trim().isEmpty();

        StringBuilder sb = new StringBuilder();
        sb.append('*').append(ms ? "Tindakan susulan: " : "Follow-up: ").append(meeting.getTitle()).append('*');
        String date = formatDate(meeting.getDate(), locale);
        if (!date.isEmpty()) sb.append(" (").append(date).append(')');
        sb.append('\n');
        sb.append(ms ? "Item tindakan daripada mesyuarat" : "Action items from the meeting");
        if (!all) sb.append(ms ? " untuk " : " for ").append(deptFilter.trim());
        sb.append(":\n");

        int printed = 0;
        for (int d = 0; d < departmentCount; d++) {
            String dept = departments[d].getName();
            if (!all && !dept.equalsIgnoreCase(deptFilter.trim())) continue;
            int inDept = 0;
            for (int i = 0; i < tasks.length; i++) {
                if (!dept.equals(tasks[i].getDepartmentName())) continue;
                if (inDept == 0) sb.append('\n').append('*').append(dept).append("*\n");
                sb.append(line(tasks[i], ms, locale, people)).append('\n');
                inDept++;
                printed++;
            }
        }
        if (printed == 0) {
            sb.append('\n').append(ms ? "Tiada item tindakan." : "No action items.").append('\n');
        }
        sb.append('\n').append(ms ? "Sila balas apabila tugasan anda selesai. - dihantar daripada MinitAI"
                                  : "Please reply when your item is done. - sent from MinitAI");
        return sb.toString();
    }

    /** "• Title - Owner - due Thu, 11 Dec" (+ done / overdue marks). */
    private static String line(Task t, boolean ms, Locale locale, String[][] people) {
        StringBuilder sb = new StringBuilder("• ");
        if (t.isCompleted()) sb.append("✅ ");
        sb.append(t.getTitle());
        sb.append(" - ").append(ownerName(t.getAssignee(), people, ms));
        if (t.isCompleted()) {
            sb.append(ms ? " (selesai)" : " (done)");
        } else {
            String due = formatDate(t.getDueDate(), locale);
            if (!due.isEmpty()) sb.append(ms ? " - tarikh akhir " : " - due ").append(due);
            if (t.isOverdue()) sb.append(ms ? " ⚠️ lewat" : " ⚠️ overdue");
        }
        return sb.toString();
    }

    private static String ownerName(String username, String[][] people, boolean ms) {
        if (username == null || username.isEmpty()) return ms ? "tiada pemilik" : "no owner yet";
        for (int i = 0; i < people.length; i++) {
            if (people[i][0].equalsIgnoreCase(username)) return people[i][1];
        }
        return username;
    }

    /** yyyy-MM-dd -> "Thu, 11 Dec" ("" when blank or invalid). */
    private static String formatDate(String iso, Locale locale) {
        LocalDate d = Task.parseDate(iso);
        if (d == null) return "";
        String pattern = d.getYear() == Task.today().getYear() ? "EEE, d MMM" : "EEE, d MMM yyyy";
        return d.format(DateTimeFormatter.ofPattern(pattern, locale));
    }
}
