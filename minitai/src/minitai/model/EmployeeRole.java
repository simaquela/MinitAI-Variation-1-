package minitai.model;

/**
 * Employee: sees the tasks of their own department (others' only to read)
 * and hands in the work for their own tasks for review.
 */
public class EmployeeRole extends CompanyRole {

    @Override
    public String getKey() { return EMPLOYEE; }

    @Override
    public String getTitle() { return "Employee"; }

    @Override
    public boolean canLead() { return false; }

    @Override
    public boolean canAdminister() { return false; }

    @Override
    public boolean seesAllDepartments() { return false; }
}
