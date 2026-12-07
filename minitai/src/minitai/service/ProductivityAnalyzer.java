package minitai.service;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;

import minitai.model.Meeting;
import minitai.model.Task;
import minitai.storage.FileManager;

/**
 * Manager's view of productivity, counted in Java with loops and 2D int
 * arrays: per department and per person (open, done, overdue, done on time,
 * average days from meeting to completion) and, for the most recent
 * meetings, how many of their tasks are finished.
 */
public class ProductivityAnalyzer {

    public static final int RECENT_MEETINGS = 6;

    private ProductivityAnalyzer() { }

    /**
     * @param data   the workspace's data
     * @param people {username, fullName} pairs of the workspace (may be empty)
     */
    public static InsightsReport analyze(FileManager data, String[][] people) {
        String[] all = new String[data.getDepartmentCount()];
        for (int d = 0; d < all.length; d++) all[d] = data.getDepartments()[d].getName();
        return analyze(data, people, data.getTasks(), data.getTaskCount(), all);
    }

    /**
     * Counts only the given tasks and departments: a department supervisor or
     * an employee sees the numbers of their own department, management all.
     *
     * @param tasks     the tasks this person may see
     * @param deptNames the departments this person may see
     */
    public static InsightsReport analyze(FileManager data, String[][] people, Task[] tasks, int taskTotal,
                                         String[] deptNames) {
        int deptCount = deptNames.length;
        int[][] byDept = new int[deptCount][InsightsReport.COLUMNS];

        String[] usernames = new String[people.length];
        String[] names = new String[people.length];
        for (int p = 0; p < people.length; p++) {
            usernames[p] = people[p][0];
            names[p] = people[p][1];
        }
        int[][] byPerson = new int[people.length][InsightsReport.COLUMNS];

        for (int i = 0; i < taskTotal; i++) {
            Task t = tasks[i];
            int d = indexOf(deptNames, t.getDepartmentName());
            int p = indexOfIgnoreCase(usernames, t.getAssignee());
            if (d >= 0) count(byDept[d], t, data);
            if (p >= 0) count(byPerson[p], t, data);
        }

        // the most recent meetings (meetings are stored oldest first)
        int mCount = Math.min(RECENT_MEETINGS, data.getMeetingCount());
        String[] ids = new String[mCount];
        String[] titles = new String[mCount];
        String[] dates = new String[mCount];
        int[][] byMeeting = new int[mCount][InsightsReport.M_COLUMNS];
        for (int k = 0; k < mCount; k++) {
            Meeting m = data.getMeetings()[data.getMeetingCount() - 1 - k];
            ids[k] = m.getMeetingId();
            titles[k] = m.getTitle();
            dates[k] = m.getDate();
            Task[] mt = data.getTasksForMeeting(m.getMeetingId());
            for (int i = 0; i < mt.length; i++) {
                if (indexOf(deptNames, mt[i].getDepartmentName()) < 0) continue; // a department this person cannot see
                byMeeting[k][InsightsReport.M_TASKS]++;
                if (mt[i].isCompleted()) byMeeting[k][InsightsReport.M_DONE]++;
                else byMeeting[k][InsightsReport.M_OPEN]++;
            }
        }
        return new InsightsReport(deptNames, byDept, usernames, names, byPerson, ids, titles, dates, byMeeting);
    }

    /** Adds one task to a stats row. */
    private static void count(int[] row, Task t, FileManager data) {
        if (!t.isCompleted()) {
            row[InsightsReport.OPEN]++;
            if (t.isOverdue()) row[InsightsReport.OVERDUE]++;
            return;
        }
        row[InsightsReport.DONE]++;
        LocalDate done = Task.parseDate(t.getCompletedDate());
        LocalDate due = Task.parseDate(t.getDueDate());
        if (done != null && due != null && !done.isAfter(due)) row[InsightsReport.ON_TIME]++;
        Meeting m = data.findMeeting(t.getMeetingId());
        LocalDate start = m == null ? null : Task.parseDate(m.getDate());
        if (done != null && start != null && !done.isBefore(start)) {
            row[InsightsReport.DAYS_SUM] += (int) ChronoUnit.DAYS.between(start, done);
            row[InsightsReport.DAYS_COUNT]++;
        }
    }

    private static int indexOf(String[] values, String value) {
        for (int i = 0; i < values.length; i++) {
            if (values[i].equals(value)) return i;
        }
        return -1;
    }

    private static int indexOfIgnoreCase(String[] values, String value) {
        if (value == null || value.isEmpty()) return -1;
        for (int i = 0; i < values.length; i++) {
            if (values[i].equalsIgnoreCase(value)) return i;
        }
        return -1;
    }
}
