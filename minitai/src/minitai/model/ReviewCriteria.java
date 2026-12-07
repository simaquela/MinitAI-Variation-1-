package minitai.model;

/**
 * What "good work" means in one department of a workspace (one line of
 * review_criteria.txt). A manager pastes references and rules (a style guide,
 * a checklist, a policy); ILMU AI combines them with what it knows about the
 * company (departments, recent meeting minutes) and drafts a checklist of
 * criteria, which the manager can edit before saving. The scope ALL applies
 * to every department that has no criteria of its own.
 */
public class ReviewCriteria {

    public static final String ALL = "ALL";
    public static final int MAX_REFERENCES = 6000;
    public static final int MAX_CRITERIA = 3000;

    private final String scope;        // ALL or a department name
    private String references;         // rules / reference text from the manager
    private String criteria;           // the checklist used by the AI review, one per line
    private String source;             // ILMU_LIVE, OFFLINE_FALLBACK or MANUAL
    private String updatedBy;
    private String updatedAt;

    public ReviewCriteria(String scope, String references, String criteria, String source,
                          String updatedBy, String updatedAt) {
        this.scope = scope == null || scope.trim().isEmpty() ? ALL : scope.trim();
        this.references = references == null ? "" : references.trim();
        this.criteria = criteria == null ? "" : criteria.trim();
        this.source = source == null ? "" : source;
        this.updatedBy = updatedBy == null ? "" : updatedBy;
        this.updatedAt = updatedAt == null ? "" : updatedAt;
    }

    public String getScope() { return scope; }
    public boolean isWorkspaceWide() { return ALL.equalsIgnoreCase(scope); }
    public String getReferences() { return references; }
    public String getCriteria() { return criteria; }
    public String[] getCriteriaList() { return Review.splitLines(criteria); }
    public String getSource() { return source; }
    public String getUpdatedBy() { return updatedBy; }
    public String getUpdatedAt() { return updatedAt; }

    /** Replaces the references, the checklist and who changed them. */
    public void update(String references, String criteria, String source, String updatedBy, String updatedAt) {
        this.references = references == null ? "" : references.trim();
        this.criteria = criteria == null ? "" : criteria.trim();
        this.source = source == null ? "" : source;
        this.updatedBy = updatedBy == null ? "" : updatedBy;
        this.updatedAt = updatedAt == null ? "" : updatedAt;
    }
}
