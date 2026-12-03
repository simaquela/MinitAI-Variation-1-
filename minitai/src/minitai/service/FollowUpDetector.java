package minitai.service;

import minitai.model.Task;

/**
 * Meeting-to-meeting follow-up: finds earlier OPEN tasks that the new
 * meeting reports as finished ("Login bug tu dah siap", "invoice sudah
 * dihantar", "T-3 done").
 *
 * With ILMU AI the open-task list is added to the analysis prompt and the
 * model returns "completedTaskIds". When the AI is unavailable the same job
 * is done offline here with keyword overlap. Either way the Meeting Host
 * confirms each suggestion on the review screen before anything changes.
 *
 * Uses only plain arrays and String methods.
 */
public final class FollowUpDetector {

    /** Phrases that report work as finished (Malay, English, Manglish). */
    private static final String[] DONE_WORDS = {
        "dah siap", "sudah siap", "siap dah", "telah siap", "selesai", "dah settle", "sudah settle",
        "settled", "done", "completed", "finished", "dah hantar", "sudah hantar", "telah dihantar",
        "sudah dihantar", "dah submit", "submitted", "delivered", "dah fix", "sudah fix", "fixed",
        "resolved", "dah beres", "beres", "dah book", "sudah book", "booked", "dah bayar", "sudah bayar",
        "paid", "approved", "lulus", "dah lulus"
    };

    /** Short words ignored when comparing a sentence with a task title. */
    private static final String[] STOP_WORDS = {
        "the", "and", "for", "with", "from", "into", "this", "that", "next", "week", "dengan", "untuk",
        "yang", "kepada", "pada", "dari", "dan", "tu", "ni", "kena", "akan", "dah", "sudah", "lagi",
        "prepare", "finalize", "update", "review", "check", "semak", "sediakan"
    };

    public static final int MAX_FOLLOW_UPS = 20;

    private FollowUpDetector() { }

    /** Extra prompt text listing the open tasks, or "" when there are none. */
    public static String buildPromptSection(Task[] open, int openCount) {
        if (open == null || openCount == 0) return "";
        StringBuilder sb = new StringBuilder();
        sb.append("\n\nEarlier OPEN tasks from previous meetings (not finished yet):\n");
        int limit = Math.min(openCount, 30); // keep the prompt short
        for (int i = 0; i < limit; i++) {
            Task t = open[i];
            sb.append("[").append(t.getTaskId()).append("] ").append(t.getTitle())
              .append(" (").append(t.getDepartmentName()).append(", due ").append(t.getDueDate()).append(")\n");
        }
        sb.append("FOLLOW-UP RULE: if the transcript says one of these earlier tasks is now finished ")
          .append("(e.g. 'dah siap', 'selesai', 'done', 'sudah dihantar'), add it to a top-level JSON array ")
          .append("\"completedTaskIds\":[{\"taskId\":\"T-3\",\"evidence\":\"short quote from the transcript\"}]. ")
          .append("Only use task ids from the list above, and do NOT create a new task for work that is ")
          .append("reported as already finished. Use an empty array when nothing was reported done.");
        return sb.toString();
    }

    /**
     * Reads "completedTaskIds" from the AI reply. Ids not in the open list are
     * ignored (the model cannot close a task it was not shown).
     *
     * @return number of follow-ups written into outIds / outEvidence
     */
    public static int parseFromReply(Json parsed, Task[] open, int openCount,
                                     String[] outIds, String[] outEvidence) {
        if (parsed == null || open == null) return 0;
        Json arr = parsed.get("completedTaskIds");
        if (arr == null || !arr.isArray()) return 0;
        int count = 0;
        for (int i = 0; i < arr.length() && count < outIds.length; i++) {
            Json item = arr.get(i);
            String id;
            String evidence = "";
            if (item.isObject()) {
                id = item.getString("taskId");
                String ev = item.getString("evidence");
                if (ev != null) evidence = ev.trim();
            } else {
                id = item.asString(); // tolerate a plain ["T-3"] list
            }
            Task match = findOpen(open, openCount, id);
            if (match == null || contains(outIds, count, match.getTaskId())) continue;
            outIds[count] = match.getTaskId();
            outEvidence[count] = evidence;
            count++;
        }
        return count;
    }

    /**
     * Offline detection: a sentence with a "done" phrase that mentions a task
     * id, or shares at least two meaningful words with an open task's title
     * (one word when the title itself has only one), closes that task.
     *
     * @param used marks the sentences that were consumed as follow-ups, so the
     *             offline parser does not also turn them into new tasks
     * @return number of follow-ups written into outIds / outEvidence
     */
    public static int detectOffline(String[] sentences, boolean[] used, Task[] open, int openCount,
                                    String[] outIds, String[] outEvidence) {
        if (sentences == null || open == null || openCount == 0) return 0;
        int count = 0;
        for (int s = 0; s < sentences.length && count < outIds.length; s++) {
            String sentence = sentences[s] == null ? "" : sentences[s].trim();
            if (sentence.isEmpty()) continue;
            String lower = sentence.toLowerCase();
            if (!containsAny(lower, DONE_WORDS)) continue;

            Task best = null;
            int bestScore = 0;
            for (int i = 0; i < openCount; i++) {
                Task t = open[i];
                if (contains(outIds, count, t.getTaskId())) continue;
                int score;
                if (lower.contains(t.getTaskId().toLowerCase())) {
                    score = 100; // explicit "T-3 done"
                } else {
                    score = sharedWords(lower, t.getTitle());
                    int needed = significantWordCount(t.getTitle()) <= 1 ? 1 : 2;
                    if (score < needed) score = 0;
                }
                if (score > bestScore) {
                    bestScore = score;
                    best = t;
                }
            }
            if (best != null) {
                outIds[count] = best.getTaskId();
                outEvidence[count] = sentence.length() > 160 ? sentence.substring(0, 157) + "..." : sentence;
                count++;
                if (used != null && s < used.length) used[s] = true;
            }
        }
        return count;
    }

    /** Counts title words (4+ letters, not stop words) that also appear in the sentence. */
    private static int sharedWords(String lowerSentence, String title) {
        String[] words = title == null ? new String[0] : title.toLowerCase().split("[^a-z0-9]+");
        int shared = 0;
        for (int i = 0; i < words.length; i++) {
            if (isSignificant(words[i]) && lowerSentence.contains(words[i])) shared++;
        }
        return shared;
    }

    private static int significantWordCount(String title) {
        String[] words = title == null ? new String[0] : title.toLowerCase().split("[^a-z0-9]+");
        int n = 0;
        for (int i = 0; i < words.length; i++) {
            if (isSignificant(words[i])) n++;
        }
        return n;
    }

    private static boolean isSignificant(String word) {
        if (word == null || word.length() < 4) return false;
        for (int i = 0; i < STOP_WORDS.length; i++) {
            if (STOP_WORDS[i].equals(word)) return false;
        }
        return true;
    }

    private static Task findOpen(Task[] open, int openCount, String id) {
        if (id == null) return null;
        for (int i = 0; i < openCount; i++) {
            if (open[i].getTaskId().equalsIgnoreCase(id.trim())) return open[i];
        }
        return null;
    }

    private static boolean contains(String[] arr, int count, String value) {
        for (int i = 0; i < count; i++) {
            if (arr[i] != null && arr[i].equalsIgnoreCase(value)) return true;
        }
        return false;
    }

    private static boolean containsAny(String haystack, String[] needles) {
        for (int i = 0; i < needles.length; i++) {
            if (haystack.contains(needles[i])) return true;
        }
        return false;
    }
}
