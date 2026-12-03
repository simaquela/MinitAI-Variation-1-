package minitai.service;

import minitai.model.Task;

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
    private String fallbackMessage; // null when the live AI answered

    public AnalyzeResult(String formalMinutes, Task[] tasks, int taskCount, String aiSource) {
        this(formalMinutes, tasks, taskCount, aiSource, new String[0]);
    }

    public AnalyzeResult(String formalMinutes, Task[] tasks, int taskCount, String aiSource, String[] keywords) {
        this.formalMinutes = formalMinutes;
        this.tasks = tasks;
        this.taskCount = taskCount;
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

    /** Clear message shown to the user when ILMU AI was unavailable (null otherwise). */
    public String getFallbackMessage() { return fallbackMessage; }
    public void setFallbackMessage(String fallbackMessage) { this.fallbackMessage = fallbackMessage; }
}
