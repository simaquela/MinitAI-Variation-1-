package minitai.service;

import java.io.BufferedReader;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;

/**
 * Reads the preset demo meeting history ("Load demo meetings") from
 * demo/preset_meetings.txt and demo/preset_tasks.txt.
 *
 * The files are written relative to today: a meeting says how many days ago
 * it happened and a task says how many days from today it is due, so the
 * demo always has overdue, due-soon and finished work whenever it is loaded.
 * Rows are kept as String[] in plain arrays with a counter (no collections).
 * WorkspaceService.loadDemoHistory turns the rows into real meetings and tasks.
 */
public class DemoHistoryLoader {

    /** Folder of the preset files (the server runs inside minitai/). */
    public static final String FOLDER = "demo";
    public static final String MEETINGS_FILE = "preset_meetings.txt";
    public static final String TASKS_FILE = "preset_tasks.txt";

    private static final int MAX_ROWS = 50;

    /** key|title|daysAgo|participants|transcript|formalMinutes */
    private final String[][] meetings = new String[MAX_ROWS][];
    private int meetingCount = 0;
    /** meetingKey|title|description|department|type|dueOffsetDays|state|owner|notes */
    private final String[][] tasks = new String[MAX_ROWS][];
    private int taskCount = 0;

    /**
     * Loads both files.
     *
     * @throws IOException when a file is missing or a row has the wrong number of fields
     */
    public DemoHistoryLoader() throws IOException {
        meetingCount = readRows(MEETINGS_FILE, meetings, 6);
        taskCount = readRows(TASKS_FILE, tasks, 9);
    }

    /** Reads non-comment rows with exactly `fields` pipe-separated fields; "\n" becomes a line break. */
    private static int readRows(String filename, String[][] into, int fields) throws IOException {
        int n = 0;
        java.io.File file = new java.io.File(FOLDER, filename);
        try (BufferedReader in = new BufferedReader(new InputStreamReader(
                new FileInputStream(file), StandardCharsets.UTF_8))) {
            String line;
            int lineNo = 0;
            while ((line = in.readLine()) != null) {
                lineNo++;
                if (line.trim().isEmpty() || line.startsWith("#")) continue;
                String[] parts = line.split("\\|", -1);
                if (parts.length != fields) {
                    throw new IOException(filename + " line " + lineNo + " has " + parts.length
                            + " fields instead of " + fields + ".");
                }
                for (int i = 0; i < parts.length; i++) parts[i] = parts[i].replace("\\n", "\n").trim();
                if (n < into.length) into[n++] = parts;
            }
        }
        return n;
    }

    public int getMeetingCount() { return meetingCount; }
    public String[] getMeeting(int i) { return meetings[i]; }
    public int getTaskCount() { return taskCount; }
    public String[] getTask(int i) { return tasks[i]; }

    /** Days-ago field of a meeting row, or 0 when it is not a number. */
    public static int intOf(String s) {
        try {
            return Integer.parseInt(s.trim());
        } catch (NumberFormatException e) {
            return 0;
        }
    }
}
