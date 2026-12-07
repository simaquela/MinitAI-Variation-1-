package minitai.model;

/**
 * Department supervisor: records meetings for, assigns, reviews and follows
 * the work of one department, but cannot manage the company itself.
 */
public class SupervisorRole extends CompanyRole {

    @Override
    public String getKey() { return SUPERVISOR; }

    @Override
    public String getTitle() { return "Department supervisor"; }

    @Override
    public boolean canLead() { return true; }

    @Override
    public boolean canAdminister() { return false; }

    @Override
    public boolean seesAllDepartments() { return false; }
}
