package minitai.service;

import minitai.model.Department;

/**
 * The projected load of every department if a meeting were saved now:
 * pending tasks today + new tasks - earlier tasks closed by follow-ups.
 * One row per department in a 2D int array (columns below).
 */
public class CapacityCheck {

    public static final int PENDING = 0;
    public static final int INCOMING = 1;
    public static final int CLOSING = 2;
    public static final int PROJECTED = 3;
    public static final int COLUMNS = 4;

    private final String[] names;
    private final int[][] counts;

    CapacityCheck(String[] names, int[][] counts) {
        this.names = names;
        this.counts = counts;
    }

    public int size() { return names.length; }
    public String getName(int i) { return names[i]; }
    public int get(int i, int column) { return counts[i][column]; }

    /** More pending tasks than Department.CAPACITY after the save. */
    public boolean isOver(int i) { return counts[i][PROJECTED] > Department.CAPACITY; }

    /** Slots still free after the save (0 when full or over). */
    public int freeSlots(int i) { return Math.max(0, Department.CAPACITY - counts[i][PROJECTED]); }

    /** True when at least one department would go over capacity. */
    public boolean anyOver() {
        for (int i = 0; i < names.length; i++) {
            if (isOver(i)) return true;
        }
        return false;
    }

    public int indexOf(String name) {
        for (int i = 0; i < names.length; i++) {
            if (names[i].equalsIgnoreCase(name)) return i;
        }
        return -1;
    }
}
