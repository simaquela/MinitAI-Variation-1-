package minitai.service;

/**
 * Answer from "Ask MinitAI": the reply text plus the meeting / task
 * records it was based on (parallel arrays with one counter), so the GUI
 * can show clickable sources under the answer.
 */
public class AskResult {

    private final String question;
    private String answer = "";
    private String aiSource = IlmuAiService.SOURCE_LIVE;
    private String fallbackMessage; // null when ILMU AI answered

    private final String[] sourceIds;
    private final String[] sourceTitles;
    private final String[] sourceKinds;   // "MEETING" or "TASK"
    private final boolean[] sourceCited;  // true when the answer quotes [id]
    private int sourceCount = 0;

    public AskResult(String question, int maxSources) {
        this.question = question;
        this.sourceIds = new String[maxSources];
        this.sourceTitles = new String[maxSources];
        this.sourceKinds = new String[maxSources];
        this.sourceCited = new boolean[maxSources];
    }

    /** Adds a record used as context; ignores duplicates and overflow. */
    public void addSource(String id, String title, String kind) {
        for (int i = 0; i < sourceCount; i++) {
            if (sourceIds[i].equals(id)) return;
        }
        if (sourceCount >= sourceIds.length) return;
        sourceIds[sourceCount] = id;
        sourceTitles[sourceCount] = title;
        sourceKinds[sourceCount] = kind;
        sourceCount++;
    }

    /** Marks every source whose "[id]" appears in the answer text. */
    public void markCitations() {
        for (int i = 0; i < sourceCount; i++) {
            sourceCited[i] = answer != null && answer.contains("[" + sourceIds[i] + "]");
        }
    }

    public String getQuestion() { return question; }
    public String getAnswer() { return answer; }
    public void setAnswer(String answer) { this.answer = answer == null ? "" : answer.trim(); }
    public String getAiSource() { return aiSource; }
    public void setAiSource(String aiSource) { this.aiSource = aiSource; }
    public String getFallbackMessage() { return fallbackMessage; }
    public void setFallbackMessage(String fallbackMessage) { this.fallbackMessage = fallbackMessage; }
    public int getSourceCount() { return sourceCount; }
    public String getSourceId(int i) { return sourceIds[i]; }
    public String getSourceTitle(int i) { return sourceTitles[i]; }
    public String getSourceKind(int i) { return sourceKinds[i]; }
    public boolean isSourceCited(int i) { return sourceCited[i]; }
}
