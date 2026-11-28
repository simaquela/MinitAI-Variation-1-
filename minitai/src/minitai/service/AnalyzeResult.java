package minitai.service;

import minitai.model.Task;

/**
 * Result envelope returned by IlmuAiService:
 * formal minutes draft, recommended tasks, and the AI source indicator.
 */
public class AnalyzeResult {

    private final String formalMinutes;
    private final Task[] tasks;
    private final int taskCount;
    private final String aiSource;

    public AnalyzeResult(String formalMinutes, Task[] tasks, int taskCount, String aiSource) {
        this.formalMinutes = formalMinutes;
        this.tasks = tasks;
        this.taskCount = taskCount;
        this.aiSource = aiSource;
    }

    public String getFormalMinutes() { return formalMinutes; }
    public Task[] getTasks() { return tasks; }
    public int getTaskCount() { return taskCount; }
    public String getAiSource() { return aiSource; }
}
