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
        String ln = "ms".equals(lang) || "zh".equals(lang) ? lang : "en";
        Locale locale = Locale.forLanguageTag("ms".equals(ln) ? "ms-MY" : "zh".equals(ln) ? "zh-Hans-MY" : "en-MY");
        boolean all = deptFilter == null || deptFilter.trim().isEmpty();

        StringBuilder sb = new StringBuilder();
        sb.append('*').append(pick(ln, "Follow-up: ", "Tindakan susulan: ", "会议跟进：")).append(meeting.getTitle()).append('*');
        String date = formatDate(meeting.getDate(), locale);
        if (!date.isEmpty()) sb.append(" (").append(date).append(')');
        sb.append('\n');
        sb.append(pick(ln, "Action items from the meeting", "Item tindakan daripada mesyuarat", "会议的行动事项"));
        if (!all) sb.append(pick(ln, " for ", " untuk ", " — ")).append(deptFilter.trim());
        sb.append(":\n");

        int printed = 0;
        for (int d = 0; d < departmentCount; d++) {
            String dept = departments[d].getName();
            if (!all && !dept.equalsIgnoreCase(deptFilter.trim())) continue;
            int inDept = 0;
            for (int i = 0; i < tasks.length; i++) {
                if (!dept.equals(tasks[i].getDepartmentName())) continue;
                if (inDept == 0) sb.append('\n').append('*').append(dept).append("*\n");
                sb.append(line(tasks[i], ln, locale, people)).append('\n');
                inDept++;
                printed++;
            }
        }
        if (printed == 0) {
            sb.append('\n').append(pick(ln, "No action items.", "Tiada item tindakan.", "没有行动事项。")).append('\n');
        }
        sb.append('\n').append(pick(ln, "Please reply when your item is done. - sent from MinitAI",
                "Sila balas apabila tugasan anda selesai. - dihantar daripada MinitAI",
                "完成后请回复。— 由 MinitAI 发送"));
        return sb.toString();
    }

    /** "• Title - Owner - due Thu, 11 Dec" (+ done / overdue marks). */
    private static String line(Task t, String ln, Locale locale, String[][] people) {
        StringBuilder sb = new StringBuilder("• ");
        if (t.isCompleted()) sb.append("✅ ");
        sb.append(t.getTitle());
        sb.append(" - ").append(ownerName(t.getAssignee(), people, ln));
        if (t.isCompleted()) {
            sb.append(pick(ln, " (done)", " (selesai)", "（已完成）"));
        } else {
            String due = formatDate(t.getDueDate(), locale);
            if (!due.isEmpty()) sb.append(pick(ln, " - due ", " - tarikh akhir ", " - 截止 ")).append(due);
            if (t.isOverdue()) sb.append(pick(ln, " ⚠️ overdue", " ⚠️ lewat", " ⚠️ 逾期"));
        }
        return sb.toString();
    }

    /** The English, Malay or Chinese wording for the chosen language. */
    private static String pick(String ln, String en, String ms, String zh) {
        return "ms".equals(ln) ? ms : "zh".equals(ln) ? zh : en;
    }

    private static String ownerName(String username, String[][] people, String ln) {
        if (username == null || username.isEmpty()) return pick(ln, "no owner yet", "tiada pemilik", "未指定负责人");
        for (int i = 0; i < people.length; i++) {
            if (people[i][0].equalsIgnoreCase(username)) return people[i][1];
        }
        return username;
    }

    /** yyyy-MM-dd -> "Thu, 11 Dec" ("" when blank or invalid). */
    private static String formatDate(String iso, Locale locale) {
        LocalDate d = Task.parseDate(iso);
        if (d == null) return "";
        boolean thisYear = d.getYear() == Task.today().getYear();
        String pattern = "zh".equals(locale.getLanguage())
                ? (thisYear ? "M月d日（EEE）" : "yyyy年M月d日（EEE）")   // 12月9日（周三）
                : (thisYear ? "EEE, d MMM" : "EEE, d MMM yyyy");
        return d.format(DateTimeFormatter.ofPattern(pattern, locale));
    }
}
