package minitai.model;

/** Company management: sees and runs every department of the company. */
public class ManagementRole extends CompanyRole {

    @Override
    public String getKey() { return ADMIN; }

    @Override
    public String getTitle() { return "Management"; }

    @Override
    public boolean canLead() { return true; }

    @Override
    public boolean canAdminister() { return true; }

    @Override
    public boolean seesAllDepartments() { return true; }
}
