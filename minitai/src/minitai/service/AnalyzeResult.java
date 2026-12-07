package minitai.service;

import minitai.model.Task;
import minitai.model.TranscriptQuote;

/**
 * Result envelope returned by IlmuAiService:
 * formal minutes draft, recommended tasks, the AI source indicator,
 * and the keywords the AI deemed important (participant names,
 * departments, deadline phrases) for GUI highlighting.
 */
public class AnalyzeResult {

    private final String formalMinutes;
    private final Task[] tasks;
    private final int taskCount;
    private final String aiSource;
    private final String[] keywords;
    private final TranscriptQuote[] taskSources;
    private String fallbackMessage; // null when the live AI answered

    public AnalyzeResult(String formalMinutes, Task[] tasks, int taskCount, String aiSource) {
        this(formalMinutes, tasks, taskCount, aiSource, new String[0]);
    }

    public AnalyzeResult(String formalMinutes, Task[] tasks, int taskCount, String aiSource, String[] keywords) {
        this.formalMinutes = formalMinutes;
        this.tasks = tasks;
        this.taskCount = taskCount;
        this.taskSources = new TranscriptQuote[taskCount];
        this.aiSource = aiSource;
        if (keywords == null) {
            keywords = new String[0];
        }
        this.keywords = keywords;
    }

    public String getFormalMinutes() { return formalMinutes; }
    public Task[] getTasks() { return tasks; }
    public int getTaskCount() { return taskCount; }
    public String getAiSource() { return aiSource; }
    public String[] getKeywords() { return keywords; }
    public void setTaskSource(int index, TranscriptQuote source) { taskSources[index] = source; }
    public TranscriptQuote getTaskSource(int index) { return taskSources[index]; }

    // Earlier open tasks this meeting reports as finished (parallel arrays + counter).
    private String[] followUpIds = new String[0];
    private String[] followUpEvidence = new String[0];
    private int followUpCount = 0;

    /** Stores the follow-up suggestions found by FollowUpDetector. */
    public void setFollowUps(String[] ids, String[] evidence, int count) {
        this.followUpIds = ids;
        this.followUpEvidence = evidence;
        this.followUpCount = count;
    }

    public String[] getFollowUpIds() { return followUpIds; }
    public String[] getFollowUpEvidence() { return followUpEvidence; }
    public int getFollowUpCount() { return followUpCount; }

    /** Clear message shown to the user when ILMU AI was unavailable (null otherwise). */
    public String getFallbackMessage() { return fallbackMessage; }
    public void setFallbackMessage(String fallbackMessage) { this.fallbackMessage = fallbackMessage; }
}
