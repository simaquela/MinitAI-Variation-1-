package minitai.service;

/**
 * Result of ProductivityAnalyzer: numbers kept in 2D int arrays, one row
 * per department / person / meeting. Column indexes are the constants below.
 */
public class InsightsReport {

    // department and person rows
    public static final int OPEN = 0;
    public static final int DONE = 1;
    public static final int OVERDUE = 2;
    public static final int ON_TIME = 3;      // completed on or before the due date
    public static final int DAYS_SUM = 4;     // total days from meeting to completion
    public static final int DAYS_COUNT = 5;   // completed tasks with a measurable duration
    public static final int COLUMNS = 6;

    // meeting rows
    public static final int M_TASKS = 0;
    public static final int M_DONE = 1;
    public static final int M_OPEN = 2;         // tasks of this meeting still open
    public static final int M_COLUMNS = 3;

    final String[] departments;
    final int[][] byDepartment;
    final String[] personUsernames;
    final String[] personNames;
    final int[][] byPerson;
    final String[] meetingIds;
    final String[] meetingTitles;
    final String[] meetingDates;
    final int[][] byMeeting;
    final int[] totals = new int[COLUMNS];

    InsightsReport(String[] departments, int[][] byDepartment, String[] personUsernames, String[] personNames,
                   int[][] byPerson, String[] meetingIds, String[] meetingTitles, String[] meetingDates,
                   int[][] byMeeting) {
        this.departments = departments;
        this.byDepartment = byDepartment;
        this.personUsernames = personUsernames;
        this.personNames = personNames;
        this.byPerson = byPerson;
        this.meetingIds = meetingIds;
        this.meetingTitles = meetingTitles;
        this.meetingDates = meetingDates;
        this.byMeeting = byMeeting;
        for (int d = 0; d < byDepartment.length; d++) {
            for (int c = 0; c < COLUMNS; c++) totals[c] += byDepartment[d][c];
        }
    }

    public String[] getDepartments() { return departments; }
    public int[][] getByDepartment() { return byDepartment; }
    public String[] getPersonUsernames() { return personUsernames; }
    public String[] getPersonNames() { return personNames; }
    public int[][] getByPerson() { return byPerson; }
    public String[] getMeetingIds() { return meetingIds; }
    public String[] getMeetingTitles() { return meetingTitles; }
    public String[] getMeetingDates() { return meetingDates; }
    public int[][] getByMeeting() { return byMeeting; }
    public int[] getTotals() { return totals; }

    /** Completed / all tasks, 0-100. */
    public static int completionRate(int[] row) {
        int all = row[OPEN] + row[DONE];
        return all == 0 ? 0 : row[DONE] * 100 / all;
    }

    /** Completed on time / completed, 0-100 (0 when nothing is done yet). */
    public static int onTimeRate(int[] row) {
        return row[DONE] == 0 ? 0 : row[ON_TIME] * 100 / row[DONE];
    }

    /** Average days from the meeting to completion, one decimal (x10), -1 when unknown. */
    public static int averageDaysTimes10(int[] row) {
        return row[DAYS_COUNT] == 0 ? -1 : row[DAYS_SUM] * 10 / row[DAYS_COUNT];
    }

    /** Plain-text table for the console and the summary report. */
    public String toText() {
        StringBuilder sb = new StringBuilder();
        sb.append(String.format("%-16s %5s %5s %8s %9s %8s %9s%n", "Department", "Open", "Done", "Overdue",
                "Complete", "On time", "Avg days"));
        for (int d = 0; d < departments.length; d++) appendRow(sb, departments[d], byDepartment[d]);
        appendRow(sb, "ALL", totals);
        if (personNames.length > 0) {
            sb.append(String.format("%n%-22s %5s %5s %8s%n", "Person", "Open", "Done", "Overdue"));
            for (int p = 0; p < personNames.length; p++) {
                sb.append(String.format("%-22s %5d %5d %8d%n", cut(personNames[p], 22),
                        byPerson[p][OPEN], byPerson[p][DONE], byPerson[p][OVERDUE]));
            }
        }
        if (meetingIds.length > 0) {
            sb.append(String.format("%n%-6s %-34s %6s %5s%n", "ID", "Recent meetings", "Tasks", "Done"));
            for (int m = 0; m < meetingIds.length; m++) {
                sb.append(String.format("%-6s %-34s %6d %5d%n", meetingIds[m], cut(meetingTitles[m], 34),
                        byMeeting[m][M_TASKS], byMeeting[m][M_DONE]));
            }
        }
        return sb.toString();
    }

    private static void appendRow(StringBuilder sb, String name, int[] row) {
        int avg = averageDaysTimes10(row);
        sb.append(String.format("%-16s %5d %5d %8d %8d%% %7d%% %9s%n", cut(name, 16), row[OPEN], row[DONE],
                row[OVERDUE], completionRate(row), onTimeRate(row),
                avg < 0 ? "-" : (avg / 10) + "." + (avg % 10)));
    }

    private static String cut(String s, int max) {
        return s.length() <= max ? s : s.substring(0, max - 1) + "…";
    }
}
