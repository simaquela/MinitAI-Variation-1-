package minitai.service;

import minitai.exception.AIServiceException;
import minitai.exception.InvalidQuestionException;
import minitai.model.Meeting;
import minitai.model.Task;
import minitai.model.User;
import minitai.model.Workspace;
import minitai.model.TranscriptQuote;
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

    /** Words that mark a question about what was said in a meeting (EN, BM, Chinese). */
    /** Words that make a question about the asker ("which meeting needs me ..."). */
    private static final String[] SELF_WORDS = {
        " me ", " my ", " mine ", " i ", " i'm ", " saya ", " aku ", " ku ", "我"
    };
    /** At most this many of the asker's own open tasks are added to such a question. */
    private static final int MAX_OWN_TASKS = 4;

    private static final String[] MEETING_WORDS = {
        "meeting", "mesyuarat", "会议", "开会", "said", "say ", "says", "cakap", "kata ", "说了", "说过",
        "discuss", "bincang", "讨论", "decide", "decision", "keputusan", "决定", "agree", "setuju", "同意",
        "minutes", "minit", "纪要", "mention", "sebut", "提到", "promise", "janji", "答应"
    };

    /**
     * Words of a request to change something ("schedule a meeting", "rename
     * T-3", "改到周五"). Such a message goes to Lambtae's actions even when it
     * names a meeting, because it asks for a change, not for what was said.
     */
    private static final String[] REQUEST_WORDS = {
        "set up", "schedule", "plan a ", "plan the ", "book a ", "arrange a ", "organise a ", "organize a ",
        "rename", "reopen", "re-open", "open again", "change the ", "move t-", "push t-", "mark t-",
        "leave a note", "leave a comment", "add a comment", "remind ",
        "rancang", "jadualkan", "aturkan", "namakan semula", "buka semula", "tukar ", "pindahkan", "ingatkan",
        "帮我安排", "安排一", "安排个", "约一", "约个", "开个会", "改成", "改为", "改到", "改名", "重新打开",
        "标为完成", "留言", "提醒"
    };

    /**
     * True when a question asks what was said, decided or agreed in a meeting.
     * Lambtae passes such questions here, so the answer quotes the exact
     * transcript lines (the old "Ask MinitAI" page). A request to change
     * something is never one, even when it names a meeting.
     */
    public static boolean isMeetingQuestion(String question) {
        if (question == null) return false;
        String lower = " " + question.toLowerCase() + " ";
        for (int i = 0; i < REQUEST_WORDS.length; i++) {
            if (lower.contains(REQUEST_WORDS[i])) return false;
        }
        for (int i = 0; i < MEETING_WORDS.length; i++) {
            if (lower.contains(MEETING_WORDS[i])) return true;
        }
        return false;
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
        return ask(null, null, data, question, lang);
    }

    /** The authenticated workspace path supplies the caller's department visibility. */
    public AskResult ask(User user, Workspace ws, FileManager data, String question, String lang)
            throws InvalidQuestionException {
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
            meetingScore[i] = scoreMeeting(WorkspaceService.visibleMeeting(user, ws, meetings[i]), keywords, lower);
        }
        Task[] tasks = data.getTasks();
        int taskCount = data.getTaskCount();
        int[] taskScore = new int[taskCount];
        for (int i = 0; i < taskCount; i++) {
            if (ws == null || WorkspaceService.canSeeTask(user, ws, tasks[i])) {
                taskScore[i] = scoreTask(tasks[i], keywords, lower);
            }
        }

        Meeting[] pickedMeetings = new Meeting[MAX_MEETINGS];
        int pm = 0;
        Task[] pickedTasks = new Task[MAX_TASKS];
        int pt = 0;
        // A question about "me" always sees the asker's own open tasks and the meetings they
        // came from: keyword matching alone misses them when the task is in another language
        // ("picture" vs 照片拍摄).
        if (user != null && refersToAsker(lower)) {
            for (int i = 0; i < taskCount && pt < MAX_OWN_TASKS; i++) {
                Task t = tasks[i];
                if (t.isCompleted() || !t.getAssignee().equalsIgnoreCase(user.getUsername())
                        || (ws != null && !WorkspaceService.canSeeTask(user, ws, t))) continue;
                pickedTasks[pt++] = t;
                taskScore[i] = 0; // already picked
                for (int j = 0; j < meetingCount && pm < MAX_MEETINGS; j++) {
                    if (meetingScore[j] >= 0 && meetings[j].getMeetingId().equals(t.getMeetingId())) {
                        pickedMeetings[pm++] = WorkspaceService.visibleMeeting(user, ws, meetings[j]);
                        meetingScore[j] = -1; // already picked
                    }
                }
            }
        }
        while (pm < MAX_MEETINGS) {
            int best = bestIndex(meetingScore, meetingCount);
            if (best < 0) break;
            pickedMeetings[pm++] = WorkspaceService.visibleMeeting(user, ws, meetings[best]);
            meetingScore[best] = 0; // taken
        }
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
                if ((ws == null || WorkspaceService.canSeeTask(user, ws, open[i]))
                        && !containsTask(pickedTasks, pt, open[i])) pickedTasks[pt++] = open[i];
            }
        }
        // Nothing matched at all: give the two newest meetings as general context.
        if (general) {
            for (int i = meetingCount - 1; i >= 0 && pm < 2; i--) {
                pickedMeetings[pm++] = WorkspaceService.visibleMeeting(user, ws, meetings[i]);
            }
        }

        AskResult result = new AskResult(q, MAX_MEETINGS + MAX_TASKS);
        StringBuilder records = new StringBuilder();
        for (int i = 0; i < pm; i++) {
            Meeting m = pickedMeetings[i];
            result.addSource(m.getMeetingId(), m.getTitle(), "MEETING");
            records.append(describeMeeting(m)).append("\n");
            // the exact words said, so the answer can point at them instead of paraphrasing
            TranscriptQuote[] lines = matchingLines(m, keywords, QUOTES_PER_MEETING);
            if (lines.length > 0) {
                records.append("TRANSCRIPT LINES of ").append(m.getMeetingId()).append(" (exact words):\n");
                for (int k = 0; k < lines.length; k++) {
                    result.addQuote(lines[k]);
                    records.append("[").append(lines[k].getRef()).append("] ")
                           .append(lines[k].getSpeaker().isEmpty() ? "" : lines[k].getSpeaker() + ": ")
                           .append(lines[k].getText()).append("\n");
                }
            }
            records.append("\n");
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
                + "When you say what someone said, promised or decided, cite the transcript line it comes from, "
                + "e.g. [M-2 #4], and stay with those words; never invent a quote or a line number. "
                + (user == null ? "" : "The person asking is " + user.getFullName() + " (username "
                    + user.getUsername() + "); a task whose owner is that username is theirs, so \"me\" or "
                    + "\"my\" in the question means them. Task titles may be in another language than the question; "
                    + "match them by meaning. ")
                + "If the records do not contain the answer, say so plainly and suggest what to check. "
                + replyLanguage(lang)
                + "Be concise: at most 120 words, plain text, short bullet lines allowed.\n\n"
                + "RECORDS:\n" + records + "\nQUESTION: " + q;
        try {
            // AIHelper logs the reply to ai_log.txt; line references that were never sent are removed
            result.setAnswer(dropUnknownLineRefs(aiHelper.ask(prompt), result));
            result.setAiSource(IlmuAiService.SOURCE_LIVE);
        } catch (AIServiceException e) {
            String message = "ILMU AI is unavailable (" + e.getMessage() + "). "
                    + "Showing the records that best match your question instead.";
            AIHelper.logFallback("Ask MinitAI", message);
            result.setFallbackMessage(message);
            result.setAiSource(IlmuAiService.SOURCE_OFFLINE);
            result.setAnswer(offlineAnswer(pickedMeetings, pm, pickedTasks, pt, zh, result));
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
    public static String relatedRecords(User user, Workspace ws, FileManager data, String question, int maxMeetings, int maxTasks) {
        String lower = question == null ? "" : question.toLowerCase();
        String[] keywords = keywordsOf(lower);
        if (keywords.length == 0) return "";
        StringBuilder sb = new StringBuilder();
        Meeting[] meetings = data.getMeetings();
        int[] ms = new int[data.getMeetingCount()];
        for (int i = 0; i < ms.length; i++) {
            ms[i] = scoreMeeting(WorkspaceService.visibleMeeting(user, ws, meetings[i]), keywords, lower);
        }
        for (int k = 0; k < maxMeetings; k++) {
            int best = bestIndex(ms, ms.length);
            if (best < 0) break;
            sb.append(describeMeeting(WorkspaceService.visibleMeeting(user, ws, meetings[best]))).append("\n");
            ms[best] = 0;
        }
        Task[] tasks = data.getTasks();
        int[] ts = new int[data.getTaskCount()];
        for (int i = 0; i < ts.length; i++) {
            if (WorkspaceService.canSeeTask(user, ws, tasks[i])) ts[i] = scoreTask(tasks[i], keywords, lower);
        }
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
                + " | owner " + (t.getAssignee().isEmpty() ? "none" : t.getAssignee())
                + (t.getDescription().isEmpty() ? "" : " | " + t.getDescription());
    }

    /** True when the question is about the person asking (me / my / saya / 我 ...). */
    private static boolean refersToAsker(String lowerQuestion) {
        String padded = " " + lowerQuestion.replaceAll("[\\p{Punct}，。？！]", " ") + " ";
        return containsAny(padded, SELF_WORDS);
    }

    /** Plain list of the matching records, used when the AI is unavailable. */
    private static String offlineAnswer(Meeting[] meetings, int pm, Task[] tasks, int pt, boolean zh, AskResult result) {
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
        // the best matching words from the transcripts, word for word
        int shown = 0;
        for (int i = 0; i < result.getQuoteCount() && shown < 4; i++) {
            TranscriptQuote q = result.getQuote(i);
            if (shown == 0) sb.append(zh ? "\n\n会议中的原话：" : "\n\nWhat was said:");
            sb.append("\n- \"").append(q.getText()).append("\"")
              .append(q.getSpeaker().isEmpty() ? "" : " - " + q.getSpeaker())
              .append(" [").append(q.getRef()).append("]");
            shown++;
        }
        return sb.toString();
    }

    // ---------------- transcript evidence ----------------

    /** Transcript lines sent per meeting as evidence. */
    private static final int QUOTES_PER_MEETING = 4;

    /**
     * The transcript lines of a meeting that share the most words with the
     * question, in their original order, with 1-based line numbers. A line
     * "Siti: I will do it" is split into speaker and words. Long lines without
     * line breaks are cut at sentence ends first.
     */
    public static TranscriptQuote[] matchingLines(Meeting m, String[] keywords, int max) {
        String[] lines = transcriptLines(m.getRawTranscript());
        int[] score = new int[lines.length];
        for (int i = 0; i < lines.length; i++) {
            String lower = lines[i].toLowerCase();
            for (int k = 0; k < keywords.length; k++) {
                if (lower.contains(keywords[k])) score[i]++;
            }
        }
        boolean[] keep = new boolean[lines.length];
        int kept = 0;
        while (kept < max) {
            int best = bestIndex(score, score.length);
            if (best < 0) break;
            keep[best] = true;
            score[best] = 0;
            kept++;
        }
        TranscriptQuote[] out = new TranscriptQuote[kept];
        int n = 0;
        for (int i = 0; i < lines.length && n < kept; i++) {
            if (!keep[i]) continue;
            String line = lines[i];
            String speaker = "";
            int colon = firstColon(line);
            if (colon > 0 && colon <= 40) {
                speaker = line.substring(0, colon).trim();
                line = line.substring(colon + 1).trim();
            }
            out[n++] = new TranscriptQuote(m.getMeetingId(), m.getTitle(), i + 1, speaker, line);
        }
        return out;
    }

    /** Splits a transcript into its lines (non-empty), cutting very long lines at sentence ends. */
    public static String[] transcriptLines(String transcript) {
        if (transcript == null) return new String[0];
        String[] raw = transcript.replace("\r", "").split("\n");
        String[] out = new String[raw.length * 8 + 1];
        int n = 0;
        for (int i = 0; i < raw.length; i++) {
            String line = raw[i].trim();
            if (line.isEmpty()) continue;
            if (line.length() <= 300) {
                if (n < out.length) out[n++] = line;
                continue;
            }
            int start = 0;
            for (int c = 0; c < line.length(); c++) {
                char ch = line.charAt(c);
                boolean end = ch == '.' || ch == '!' || ch == '?' || ch == '\u3002' || ch == '\uff01' || ch == '\uff1f';
                if (end && c - start >= 40) {
                    if (n < out.length) out[n++] = line.substring(start, c + 1).trim();
                    start = c + 1;
                }
            }
            if (start < line.length() && !line.substring(start).trim().isEmpty() && n < out.length) {
                out[n++] = line.substring(start).trim();
            }
        }
        String[] result = new String[n];
        for (int i = 0; i < n; i++) result[i] = out[i];
        return result;
    }

    /** Index of the first ':' or full-width '\uff1a' (the "Name:" label), or -1. */
    private static int firstColon(String line) {
        int a = line.indexOf(':');
        int b = line.indexOf('\uff1a');
        if (a < 0) return b;
        if (b < 0) return a;
        return Math.min(a, b);
    }

    /**
     * Removes "[M-n #k]" references the AI made up (lines that were never
     * sent to it), so every line reference in an answer can be opened.
     */
    static String dropUnknownLineRefs(String answer, AskResult result) {
        if (answer == null) return "";
        StringBuilder sb = new StringBuilder();
        int from = 0;
        while (true) {
            int open = answer.indexOf("[M-", from);
            if (open < 0) break;
            int close = answer.indexOf(']', open);
            if (close < 0) break;
            String inside = answer.substring(open + 1, close);
            sb.append(answer, from, open);
            boolean lineRef = inside.matches("M-\\d+ #\\d+");
            if (!lineRef || result.findQuote(inside) != null) {
                sb.append(answer, open, close + 1);
            } else {
                // drop the space left before the removed reference
                while (sb.length() > 0 && sb.charAt(sb.length() - 1) == ' ') sb.setLength(sb.length() - 1);
            }
            from = close + 1;
        }
        sb.append(answer.substring(from));
        return sb.toString().trim();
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
