package minitai.model;

/**
 * A generated text report: the file it was saved to and its content.
 */
public class Report {

    private final String filePath;
    private final String content;

    public Report(String filePath, String content) {
        this.filePath = filePath;
        this.content = content;
    }

    public String getFilePath() { return filePath; }
    public String getContent() { return content; }
}
