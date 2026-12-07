package minitai.service;

import minitai.model.TranscriptQuote;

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

    // exact transcript lines behind the answer ("[M-7 #3]"), copied from meetings.txt
    private static final int MAX_QUOTES = 16;
    private final TranscriptQuote[] quotes = new TranscriptQuote[MAX_QUOTES];
    private int quoteCount = 0;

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

    /** Adds a transcript line used as evidence; ignores duplicates and overflow. */
    public void addQuote(TranscriptQuote q) {
        for (int i = 0; i < quoteCount; i++) {
            if (quotes[i].getRef().equals(q.getRef())) return;
        }
        if (quoteCount < MAX_QUOTES) quotes[quoteCount++] = q;
    }

    /** The evidence line with this reference ("M-7 #3"), or null. */
    public TranscriptQuote findQuote(String ref) {
        for (int i = 0; i < quoteCount; i++) {
            if (quotes[i].getRef().equals(ref)) return quotes[i];
        }
        return null;
    }

    /**
     * Marks every source whose "[id]" appears in the answer, and every
     * transcript line whose "[M-n #k]" does. A meeting counts as cited when
     * one of its lines is.
     */
    public void markCitations() {
        for (int q = 0; q < quoteCount; q++) {
            quotes[q].setCited(answer != null && answer.contains("[" + quotes[q].getRef() + "]"));
        }
        for (int i = 0; i < sourceCount; i++) {
            boolean cited = answer != null && answer.contains("[" + sourceIds[i] + "]");
            for (int q = 0; q < quoteCount && !cited; q++) {
                if (quotes[q].isCited() && quotes[q].getMeetingId().equals(sourceIds[i])) cited = true;
            }
            sourceCited[i] = cited;
        }
    }

    public int getQuoteCount() { return quoteCount; }
    public TranscriptQuote getQuote(int i) { return quotes[i]; }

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
