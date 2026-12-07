package minitai.service;

import minitai.exception.AIServiceException;
import minitai.exception.InvalidQuestionException;
import minitai.model.Meeting;
import minitai.model.Task;
import minitai.storage.FileManager;

/**
 * "Ask MinitAI": answers questions about past meetings and tasks, e.g.
 * "Bila deadline invois Client ABC?" or "What did Finance promise last week?".
 *
 * Step 1 (Java, no AI): keyword search scores every meeting and task in the
 *         plain arrays and keeps the best matches (selection by loops).
 * Step 2 (AI): only those records are sent with the question through
 *         AIHelper.ask(); the model must answer from them and cite [M-1] / [T-3].
 * Fallback: when ILMU AI is unavailable (AIServiceException) the user still
 *         gets the matching records, with a clear message.
 */
public class MeetingAssistant {

    private static final int MAX_MEETINGS = 3;
    private static final int MAX_TASKS = 8;
    private static final int MINUTES_LIMIT = 1200; // characters of minutes sent per meeting

    /** Words that carry no search meaning (English + Malay). */
    private static final String[] STOP_WORDS = {
        "the", "and", "for", "with", "what", "when", "who", "which", "where", "how", "did", "does",
        "was", "were", "are", "is", "has", "have", "about", "from", "that", "this", "there", "our",
        "any", "all", "can", "you", "tell", "show", "list", "give", "please", "task", "tasks",
        "apa", "bila", "siapa", "mana", "yang", "untuk", "dengan", "dan", "ada", "tak", "tidak",
        "boleh", "kita", "saya", "dia", "itu", "ini", "tu", "ni", "ke", "ka", "lah", "kah", "pun",
        "dalam", "pada", "dari", "kepada", "berapa", "macam", "mana", "tugas", "mesyuarat", "meeting"
    };

    /** Two-character Chinese words that carry no search meaning. */
    private static final String[] CHINESE_STOP_WORDS = {
        "什么", "哪些", "哪个", "我们", "你们", "他们", "这个", "那个", "一下", "现在", "有没", "没有",
        "是不", "不是", "怎么", "怎样", "为什", "可以", "告诉", "请问", "的是", "了吗", "会议", "任务"
    };

    /** Words meaning the user asks about dates / deadlines / progress. */
    private static final String[] DEADLINE_WORDS = {
        "deadline", "due", "overdue", "late", "lewat", "tarikh", "bila", "when", "today", "hari ini",
        "esok", "tomorrow", "minggu", "week", "pending", "belum", "outstanding", "urgent", "segera",
        "截止", "逾期", "什么时候", "几时", "今天", "明天", "本周", "这个星期", "未完成", "紧急", "迟"
    };

    private final AIHelper aiHelper;

    public MeetingAssistant(AIHelper aiHelper) {
        this.aiHelper = aiHelper;
    }

    /** Rejects blank, too-short or too-long questions. */
    public static String validateQuestion(String question) throws InvalidQuestionException {
        if (question == null || question.trim().isEmpty()) {
            throw new InvalidQuestionException("Please type a question.");
        }
        String q = question.trim();
        if (q.length() < 3) throw new InvalidQuestionException("The question is too short.");
        if (q.length() > 500) throw new InvalidQuestionException("Please keep the question under 500 characters.");
        return q;
    }

    /**
     * Answers a question from the given workspace (real data, or the guest
     * sample data). Always returns a result; AI failures become a fallback.
     */
    public AskResult ask(FileManager data, String question) throws InvalidQuestionException {
        return ask(data, question, "");
    }

    /**
     * Same, answering in the language of the person's screen: "zh" Simplified
     * Chinese, "ms" Bahasa Melayu; anything else answers in the language of
     * the question (so Manglish questions get Manglish-friendly answers).
     */
    public AskResult ask(FileManager data, String question, String lang) throws InvalidQuestionException {
        boolean zh = "zh".equals(lang);
        String q = validateQuestion(question);
        String lower = q.toLowerCase();
        String[] keywords = keywordsOf(lower);
        boolean aboutDeadlines = containsAny(lower, DEADLINE_WORDS);

        // ---- Step 1: rank records with loops over the plain arrays ----
        Meeting[] meetings = data.getMeetings();
        int meetingCount = data.getMeetingCount();
        int[] meetingScore = new int[meetingCount];
        for (int i = 0; i < meetingCount; i++) {
            meetingScore[i] = scoreMeeting(meetings[i], keywords, lower);
        }
        Task[] tasks = data.getTasks();
        int taskCount = data.getTaskCount();
        int[] taskScore = new int[taskCount];
        for (int i = 0; i < taskCount; i++) {
            taskScore[i] = scoreTask(tasks[i], keywords, lower);
        }

        Meeting[] pickedMeetings = new Meeting[MAX_MEETINGS];
        int pm = 0;
        while (pm < MAX_MEETINGS) {
            int best = bestIndex(meetingScore, meetingCount);
            if (best < 0) break;
            pickedMeetings[pm++] = meetings[best];
            meetingScore[best] = 0; // taken
        }
        Task[] pickedTasks = new Task[MAX_TASKS];
        int pt = 0;
        while (pt < MAX_TASKS) {
            int best = bestIndex(taskScore, taskCount);
            if (best < 0) break;
            pickedTasks[pt++] = tasks[best];
            taskScore[best] = 0;
        }

        // Deadline questions also get the most urgent open tasks.
        boolean general = pm == 0 && pt == 0;
        if (aboutDeadlines || general) {
            Task[] open = data.getOpenTasksByDueDate();
            for (int i = 0; i < open.length && pt < MAX_TASKS; i++) {
                if (!containsTask(pickedTasks, pt, open[i])) pickedTasks[pt++] = open[i];
            }
        }
        // Nothing matched at all: give the two newest meetings as general context.
        if (general) {
            for (int i = meetingCount - 1; i >= 0 && pm < 2; i--) pickedMeetings[pm++] = meetings[i];
        }

        AskResult result = new AskResult(q, MAX_MEETINGS + MAX_TASKS);
        StringBuilder records = new StringBuilder();
        for (int i = 0; i < pm; i++) {
            Meeting m = pickedMeetings[i];
            result.addSource(m.getMeetingId(), m.getTitle(), "MEETING");
            records.append(describeMeeting(m)).append("\n\n");
        }
        for (int i = 0; i < pt; i++) {
            Task t = pickedTasks[i];
            result.addSource(t.getTaskId(), t.getTitle(), "TASK");
            records.append(describeTask(t)).append("\n");
        }

        if (result.getSourceCount() == 0) {
            result.setAiSource(IlmuAiService.SOURCE_OFFLINE);
            result.setAnswer(zh
                    ? "这个工作区还没有会议或任务，所以没有可搜索的内容。请先在“新会议”录制或粘贴第一场会议。"
                    : "There are no meetings or tasks in this workspace yet, so there is nothing to search. "
                    + "Record or paste your first meeting under New Meeting.");
            return result;
        }

        // ---- Step 2: ask ILMU AI, grounded in those records only ----
        String prompt = "You are MinitAI, the meeting assistant of a Malaysian company. Today is "
                + withWeekday(Task.today().toString()) + ". Answer the user's question using ONLY the records below. "
                + "Cite every record you rely on with its id in square brackets, e.g. [M-2] or [T-7]. "
                + "If the records do not contain the answer, say so plainly and suggest what to check. "
                + replyLanguage(lang)
                + "Be concise: at most 120 words, plain text, short bullet lines allowed.\n\n"
                + "RECORDS:\n" + records + "\nQUESTION: " + q;
        try {
            result.setAnswer(aiHelper.ask(prompt)); // AIHelper logs the reply to ai_log.txt
            result.setAiSource(IlmuAiService.SOURCE_LIVE);
        } catch (AIServiceException e) {
            String message = "ILMU AI is unavailable (" + e.getMessage() + "). "
                    + "Showing the records that best match your question instead.";
            AIHelper.logFallback("Ask MinitAI", message);
            result.setFallbackMessage(message);
            result.setAiSource(IlmuAiService.SOURCE_OFFLINE);
            result.setAnswer(offlineAnswer(pickedMeetings, pm, pickedTasks, pt, zh));
        }
        result.markCitations();
        return result;
    }

    /**
     * The meetings and tasks whose words match the question best, as record
     * lines ("[M-2] Meeting ..."), or "" when nothing matches. Lambtae, the
     * in-app assistant, adds these to its facts so it can answer questions about
     * what was said in a meeting with the same search as Ask MinitAI.
     */
    public static String relatedRecords(FileManager data, String question, int maxMeetings, int maxTasks) {
        String lower = question == null ? "" : question.toLowerCase();
        String[] keywords = keywordsOf(lower);
        if (keywords.length == 0) return "";
        StringBuilder sb = new StringBuilder();
        Meeting[] meetings = data.getMeetings();
        int[] ms = new int[data.getMeetingCount()];
        for (int i = 0; i < ms.length; i++) ms[i] = scoreMeeting(meetings[i], keywords, lower);
        for (int k = 0; k < maxMeetings; k++) {
            int best = bestIndex(ms, ms.length);
            if (best < 0) break;
            sb.append(describeMeeting(meetings[best])).append("\n");
            ms[best] = 0;
        }
        Task[] tasks = data.getTasks();
        int[] ts = new int[data.getTaskCount()];
        for (int i = 0; i < ts.length; i++) ts[i] = scoreTask(tasks[i], keywords, lower);
        for (int k = 0; k < maxTasks; k++) {
            int best = bestIndex(ts, ts.length);
            if (best < 0) break;
            sb.append(describeTask(tasks[best])).append("\n");
            ts[best] = 0;
        }
        return sb.toString();
    }

    // ---------------- scoring ----------------

    private static int scoreMeeting(Meeting m, String[] keywords, String lowerQuestion) {
        int score = 0;
        if (lowerQuestion.contains(m.getMeetingId().toLowerCase())) score += 20;
        String title = m.getTitle().toLowerCase();
        String people = m.getParticipants().toLowerCase();
        String minutes = m.getFormalMinutes().toLowerCase();
        String transcript = m.getRawTranscript().toLowerCase();
        for (int k = 0; k < keywords.length; k++) {
            if (title.contains(keywords[k])) score += 3;
            if (people.contains(keywords[k])) score += 2;
            if (minutes.contains(keywords[k])) score += 1;
            if (transcript.contains(keywords[k])) score += 1;
        }
        return score;
    }

    private static int scoreTask(Task t, String[] keywords, String lowerQuestion) {
        int score = 0;
        if (lowerQuestion.contains(t.getTaskId().toLowerCase() + " ")
                || lowerQuestion.endsWith(t.getTaskId().toLowerCase())) score += 20;
        String title = t.getTitle().toLowerCase();
        String description = t.getDescription().toLowerCase();
        String dept = t.getDepartmentName().toLowerCase();
        String notes = t.getNotes().toLowerCase();
        for (int k = 0; k < keywords.length; k++) {
            if (title.contains(keywords[k])) score += 3;
            if (dept.contains(keywords[k])) score += 2;
            if (description.contains(keywords[k])) score += 1;
            if (notes.contains(keywords[k])) score += 1;
        }
        return score;
    }

    /** Index of the highest positive score, or -1. */
    private static int bestIndex(int[] scores, int count) {
        int best = -1;
        for (int i = 0; i < count; i++) {
            if (scores[i] > 0 && (best < 0 || scores[i] > scores[best])) best = i;
        }
        return best;
    }

    /** Splits the question into search words (3+ letters, not stop words). */
    private static String[] keywordsOf(String lower) {
        String[] raw = lower.split("[^a-z0-9]+");
        // Chinese has no spaces: every pair of neighbouring characters is a search word
        String[] cjk = chineseBigrams(lower);
        String[] temp = new String[raw.length + cjk.length];
        int n = 0;
        for (int i = 0; i < cjk.length; i++) {
            boolean seen = false;
            for (int j = 0; j < n; j++) {
                if (temp[j].equals(cjk[i])) seen = true;
            }
            if (!seen) temp[n++] = cjk[i];
        }
        for (int i = 0; i < raw.length; i++) {
            String w = raw[i];
            if (w.length() < 3 || isStopWord(w)) continue;
            boolean seen = false;
            for (int j = 0; j < n; j++) {
                if (temp[j].equals(w)) seen = true;
            }
            if (!seen) temp[n++] = w;
        }
        String[] result = new String[n];
        for (int i = 0; i < n; i++) result[i] = temp[i];
        return result;
    }

    /** Two-character pieces of every run of Chinese characters, without stop words. */
    private static String[] chineseBigrams(String text) {
        String[] out = new String[text.length()];
        int n = 0;
        for (int i = 0; i + 1 < text.length(); i++) {
            if (!isChinese(text.charAt(i)) || !isChinese(text.charAt(i + 1))) continue;
            String pair = text.substring(i, i + 2);
            boolean stop = false;
            for (int k = 0; k < CHINESE_STOP_WORDS.length; k++) {
                if (CHINESE_STOP_WORDS[k].equals(pair)) stop = true;
            }
            if (!stop) out[n++] = pair;
        }
        String[] result = new String[n];
        for (int i = 0; i < n; i++) result[i] = out[i];
        return result;
    }

    private static boolean isChinese(char c) {
        return c >= '\u4e00' && c <= '\u9fff';
    }

    // ---------------- record text ----------------

    private static String describeMeeting(Meeting m) {
        String minutes = m.getFormalMinutes();
        if (minutes.length() > MINUTES_LIMIT) minutes = minutes.substring(0, MINUTES_LIMIT) + " ...";
        return "[" + m.getMeetingId() + "] Meeting \"" + m.getTitle() + "\" on " + withWeekday(m.getDate())
                + (m.getParticipants().isEmpty() ? "" : ". Participants: " + m.getParticipants().replace(";", ", "))
                + ". Minutes: " + minutes;
    }

    private static String describeTask(Task t) {
        String state;
        if (t.isCompleted()) {
            state = "COMPLETED" + (t.getCompletedDate().isEmpty() ? "" : " on " + t.getCompletedDate());
        } else if (t.isOverdue()) {
            state = "PENDING, OVERDUE by " + (-t.getDaysLeft()) + " day(s)";
        } else {
            state = "PENDING, " + t.getDaysLeft() + " day(s) left";
        }
        return "[" + t.getTaskId() + "] Task \"" + t.getTitle() + "\" | " + t.getDepartmentName()
                + " | " + t.getTaskType() + " | due " + withWeekday(t.getDueDate()) + " | " + state
                + " | from meeting " + t.getMeetingId()
                + (t.getDescription().isEmpty() ? "" : " | " + t.getDescription());
    }

    /** Plain list of the matching records, used when the AI is unavailable. */
    private static String offlineAnswer(Meeting[] meetings, int pm, Task[] tasks, int pt, boolean zh) {
        StringBuilder sb = new StringBuilder(zh ? "与你的问题最相关的记录：" : "Records that match your question:");
        for (int i = 0; i < pm; i++) {
            sb.append("\n- [").append(meetings[i].getMeetingId()).append("] ").append(meetings[i].getTitle())
              .append(" (").append(meetings[i].getDate()).append(")");
        }
        for (int i = 0; i < pt; i++) {
            Task t = tasks[i];
            sb.append("\n- [").append(t.getTaskId()).append("] ").append(t.getTitle()).append(" - ")
              .append(t.getDepartmentName()).append(", ")
              .append(zh ? (t.isCompleted() ? "已完成" : (t.isOverdue() ? "逾期" : t.getDueDate() + " 截止"))
                         : (t.isCompleted() ? "completed" : (t.isOverdue() ? "OVERDUE" : "due " + t.getDueDate())));
        }
        return sb.toString();
    }

    // ---------------- helpers ----------------

    /** The answer-language rule of the prompt for the person's interface language. */
    private static String replyLanguage(String lang) {
        if ("zh".equals(lang)) {
            return "Reply in Simplified Chinese (简体中文), even when the question or the records are in another "
                    + "language; keep record ids, people's names and department names as written. ";
        }
        if ("ms".equals(lang)) return "Reply in Bahasa Melayu. ";
        return "Reply in the same language as the question (Bahasa Melayu, English, Manglish or Chinese). ";
    }

    /** "2026-12-07" -> "2026-12-07 (Monday)" so the AI never has to guess the weekday. */
    private static String withWeekday(String date) {
        java.time.LocalDate d = Task.parseDate(date);
        if (d == null) return date;
        String day = d.getDayOfWeek().toString();
        return date + " (" + day.charAt(0) + day.substring(1).toLowerCase() + ")";
    }

    private static boolean isStopWord(String w) {
        for (int i = 0; i < STOP_WORDS.length; i++) {
            if (STOP_WORDS[i].equals(w)) return true;
        }
        return false;
    }

    private static boolean containsAny(String haystack, String[] needles) {
        for (int i = 0; i < needles.length; i++) {
            if (haystack.contains(needles[i])) return true;
        }
        return false;
    }

    private static boolean containsTask(Task[] arr, int count, Task t) {
        for (int i = 0; i < count; i++) {
            if (arr[i] == t) return true;
        }
        return false;
    }
}
