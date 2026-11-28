package minitai.exception;

/**
 * Thrown when a task is added to a Department that already holds
 * its fixed capacity of 5 tasks.
 */
public class DepartmentCapacityExceededException extends Exception {

    public DepartmentCapacityExceededException(String departmentName, int capacity) {
        super("Department '" + departmentName + "' has reached its maximum capacity of "
                + capacity + " tasks. Complete or delete a task before adding more.");
    }
}
