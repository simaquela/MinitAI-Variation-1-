package minitai.service;

import minitai.exception.AIServiceException;
import minitai.model.ClientDeliverable;
import minitai.model.RoutineTask;
import minitai.model.Task;
import minitai.model.TranscriptQuote;
import minitai.model.UrgentTask;

/**
 * MinitAI's AI feature: converts Malay / Manglish / English meeting speech
 * into formal minutes and structured, department-segregated tasks.
 *
 * Every AI request goes through AIHelper.ask(). When AIHelper throws
 * AIServiceException (no key in config.txt, no internet, unreadable reply)
 * it is caught here: a clear fallback message is attached to the result,
 * logged to ai_log.txt, and the local Malay/Manglish keyword parser drafts
 * the minutes so the rest of the program keeps working.
 */
public class IlmuAiService {

    public static final String SOURCE_LIVE = "ILMU_LIVE";
    public static final String SOURCE_OFFLINE = "OFFLINE_FALLBACK";

    /** Canonical routing keys — always fixed even when display names change. */
    private static final String[] DEPARTMENT_KEYS = {"Marketing", "Finance", "Engineering", "Operations"};

    private final AIHelper aiHelper;
    private int taskSeq = 100; // draft task id sequence (real ids are assigned on commit)

    /** @param aiHelper the single gateway used for every AI request */
    public IlmuAiService(AIHelper aiHelper) {
        this.aiHelper = aiHelper;
    }

    /** True when config.txt holds an API key. */
    public boolean isLiveConfigured() {
        return aiHelper.isConfigured();
    }

    public String getModel() { return aiHelper.getModel(); }

    /** Analyzes a raw transcript; always returns a usable result. */
    public AnalyzeResult analyzeTranscript(String transcript, String meetingTitle) {
        return analyzeTranscript(transcript, meetingTitle, new String[0], "en");
    }

    /**
     * Analyzes a raw transcript with an optional participant list. When the
     * transcript lines carry "Name:" speaker labels, the formal minutes can
     * attribute each discussion point to the right participant.
     * Always returns a usable result.
     */
    public AnalyzeResult analyzeTranscript(String transcript, String meetingTitle, String[] participants) {
        return analyzeTranscript(transcript, meetingTitle, participants, "en");
    }

    /**
     * Full analyze call: participant list plus minutesLanguage ("en" or "ms").
     * "ms" makes the live model and the offline parser write the formal
     * minutes (and task text) in Bahasa Melayu; department and taskType enum
     * values stay in their canonical English form so routing keeps working.
     * departments maps routing keys to the user's display names so minutes
     * and task text use the renamed labels; pass null for defaults.
     * Always returns a usable result.
     */
    public AnalyzeResult analyzeTranscript(String transcript, String meetingTitle, String[] participants, String minutesLanguage) {
        return analyzeTranscript(transcript, meetingTitle, participants, minutesLanguage, null);
    }

    /** Analyzes with default (routing-key) department labels. */
    public AnalyzeResult analyzeTranscript(String transcript, String meetingTitle, String[] participants,
                                           String minutesLanguage, String[][] departments) {
        return analyzeTranscript(transcript, meetingTitle, participants, minutesLanguage, departments, null, 0);
    }

    /**
     * Full analysis including meeting-to-meeting follow-up: openTasks are the
     * earlier PENDING tasks; the result lists the ones this meeting reports as
     * finished (getFollowUpIds) so the reviewer can close them on commit.
     */
    public AnalyzeResult analyzeTranscript(String transcript, String meetingTitle, String[] participants,
                                           String minutesLanguage, String[][] departments,
                                           Task[] openTasks, int openCount) {
        try {
            return callIlmuLive(transcript, meetingTitle, participants, minutesLanguage, departments, openTasks, openCount);
        } catch (AIServiceException e) {
            // AI unavailable: show a clear fallback message and keep working offline.
            String message = "ILMU AI is unavailable (" + e.getMessage() + "). "
                    + "These minutes and tasks were drafted by the offline keyword parser instead - "
                    + "please review them carefully before committing.";
            AIHelper.logFallback("Meeting analysis", message);
            AnalyzeResult offline = offlineAnalyze(transcript, meetingTitle, participants, minutesLanguage, departments,
                    openTasks, openCount);
            offline.setFallbackMessage(message);
            return offline;
        }
    }

    /** Maps a routing key to the user's display name (or the key itself). */
    private static String displayDepartment(String routingKey, String[][] departments) {
        if (departments != null) {
            for (int i = 0; i < departments.length; i++) {
                if (departments[i] != null && departments[i].length >= 2
                        && departments[i][0] != null && departments[i][0].equalsIgnoreCase(routingKey)) {
                    return departments[i][1];
                }
            }
        }
        return routingKey;
    }

    // ---------------- Live ILMU AI request ----------------

    private AnalyzeResult callIlmuLive(String transcript, String meetingTitle, String[] participants,
                                       String minutesLanguage, String[][] departments,
                                       Task[] openTasks, int openCount) throws AIServiceException {
        // One prompt = instructions + meeting data, sent through AIHelper.ask().
        StringBuilder userContent = new StringBuilder();
        userContent.append(buildSystemPrompt(participants, minutesLanguage, departments));
        userContent.append(FollowUpDetector.buildPromptSection(openTasks, openCount)).append("\n\n");
        userContent.append("Meeting title: ").append(meetingTitle == null ? "Untitled" : meetingTitle);
        if (participants != null && participants.length > 0) {
            userContent.append("\nParticipants (attendees): ");
            for (int i = 0; i < participants.length; i++) {
                if (i > 0) userContent.append(", ");
                userContent.append(participants[i]);
            }
        }
        userContent.append("\nRaw transcript (Malay / Manglish / English):\n").append(transcript);

        String content = aiHelper.ask(userContent.toString());

        String jsonBlock = Json.extractJsonBlock(content);
        Json parsed = jsonBlock == null ? null : Json.parse(jsonBlock);
        if (parsed == null || !parsed.isObject()) throw new AIServiceException("ILMU AI reply was not valid JSON.");

        String formalMinutes = parsed.getString("formalMinutes");
        Json tasksArr = parsed.get("tasks");
        if (formalMinutes == null || tasksArr == null || !tasksArr.isArray()) throw new AIServiceException("ILMU AI reply was missing formalMinutes or tasks.");

        Task[] tasks = new Task[tasksArr.length()];
        String[] transcriptLines = transcript.split("\\R", -1);
        TranscriptQuote[] sources = new TranscriptQuote[tasks.length];
        int count = 0;
        for (int i = 0; i < tasksArr.length(); i++) {
            Json t = tasksArr.get(i);
            if (!t.isObject()) continue;
            String title = t.getString("title");
            if (title == null || title.trim().isEmpty()) continue;
            String description = t.getString("description");
            String department = t.getString("department");
            String taskType = t.getString("taskType");
            int deadlineDays = t.getInt("deadlineDays");
            String routingKey = matchDepartment(department, departments);
            tasks[count] = buildTask("T-" + (taskSeq + i + 1), title,
                    description == null ? "" : description,
                    displayDepartment(routingKey, departments),
                    normalizeType(taskType),
                    Math.max(1, deadlineDays));
            // owner name hint; WorkspaceService maps it to a team member's username
            String owner = t.getString("owner");
            sources[count] = DraftEvidence.find(transcriptLines, t.getString("evidence"));
            if (DraftEvidence.supportsOwner(sources[count], owner)) tasks[count].setAssignee(owner);
            String suggestedDate = t.getString("dueDate");
            if (suggestedDate != null && !suggestedDate.isBlank()) {
                tasks[count].setDueDate(DraftEvidence.explicitDate(sources[count], suggestedDate));
            }
            count++;
        }
        String[] followIds = new String[FollowUpDetector.MAX_FOLLOW_UPS];
        String[] followEvidence = new String[FollowUpDetector.MAX_FOLLOW_UPS];
        int followCount = FollowUpDetector.parseFromReply(parsed, openTasks, openCount, followIds, followEvidence);
        // A pure progress-update meeting may close old tasks without creating new ones.
        if (count == 0 && followCount == 0) throw new AIServiceException("ILMU AI reply contained no usable tasks.");
        taskSeq += count;

        // Fidelity pass: the transcript's ASR text may misspell attendee
        // names; snap near-miss spellings to the exact participant list so
        // the minutes attribute actions to the right person.
        String correctedMinutes = correctParticipantNames(formalMinutes, participants);
        for (int i = 0; i < count; i++) {
            tasks[i].setTitle(correctParticipantNames(tasks[i].getTitle(), participants));
            tasks[i].setDescription(correctParticipantNames(tasks[i].getDescription(), participants));
        }

        String[] keywords = extractKeywords(correctedMinutes, tasks, count, participants, departments);
        AnalyzeResult live = new AnalyzeResult(correctedMinutes, tasks, count, SOURCE_LIVE, keywords);
        for (int i = 0; i < count; i++) live.setTaskSource(i, sources[i]);
        for (int i = 0; i < followCount; i++) {
            TranscriptQuote source = DraftEvidence.find(transcriptLines, followEvidence[i]);
            followEvidence[i] = source == null ? "" : source.getText();
        }
        live.setFollowUps(followIds, followEvidence, followCount);
        return live;
    }

    private String buildSystemPrompt(String[] participants, String minutesLanguage, String[][] departments) {
        boolean malayMinutes = "ms".equals(minutesLanguage);
        boolean chineseMinutes = "zh".equals(minutesLanguage);
        // The AI must return routing keys, but the minutes prose should use the
        // user's department display names. When departments are renamed we tell
        // the model the mapping so minutes read naturally.
        StringBuilder deptSpec = new StringBuilder();
        StringBuilder deptNote = new StringBuilder();
        if (departments != null && departments.length > 0) {
            for (int i = 0; i < departments.length; i++) {
                if (departments[i] == null || departments[i].length < 2) continue;
                String key = departments[i][0];
                String display = departments[i][1];
                if (key == null || display == null || key.trim().isEmpty()) continue;
                if (deptSpec.length() > 0) deptSpec.append("|");
                deptSpec.append(key.trim());
                if (!key.trim().equals(display.trim())) {
                    if (deptNote.length() > 0) deptNote.append("; ");
                    deptNote.append(key.trim()).append(" is called \"").append(display.trim()).append("\"");
                }
            }
        }
        if (deptSpec.length() == 0) {
            for (int i = 0; i < DEPARTMENT_KEYS.length; i++) {
                if (i > 0) deptSpec.append("|");
                deptSpec.append(DEPARTMENT_KEYS[i]);
            }
        }
        String prompt = "You are MinitAI, a Malaysian corporate meeting intelligence engine for YTL AI Labs. "
                + "Translate and formalize Bahasa Melayu, English, Manglish (Bahasa Rojak) and Malaysian Chinese "
                + "(Mandarin, often mixed with English or Malay words) meeting speech "
                + "into structured formal meeting minutes in "
                + (malayMinutes
                    ? "formal professional Bahasa Melayu (Bahasa Malaysia baku). Section headings must be "
                      + "Tajuk Mesyuarat, Hadirin, Agenda, Perbincangan, dan Item Tindakan. "
                    : chineseMinutes
                    ? "formal Simplified Chinese (简体中文) as used in Malaysian companies. Section headings must be "
                      + "会议主题, 出席者, 议程, 讨论, 行动事项. Keep people's names and company names as spoken. "
                    : "professional English. ")
                + "Then recommend department-segregated action items. "
                + "Respond with STRICT JSON only, no markdown, matching exactly: "
                + "{\"formalMinutes\":\"...\", \"tasks\":[{\"title\":\"...\", \"description\":\"...\", "
                + "\"department\":\"" + deptSpec + "\", "
                + "\"taskType\":\"URGENT|CLIENT|ROUTINE\", \"deadlineDays\": 5, \"owner\":\"...\", \"evidence\":\"...\", \"dueDate\":\"\"}]} "
                + "Rules: formalMinutes must contain sections "
                + (malayMinutes ? "Agenda, Perbincangan, Item Tindakan. "
                    : chineseMinutes ? "议程, 讨论, 行动事项. " : "Agenda, Discussion, Action Items. ")
                + "Each task needs a department, type and suggested deadline in days. "
                + "For evidence, copy a short verbatim excerpt on one transcript line that establishes the action, "
                + "including its owner and date where possible. Use an empty string if there is no matching excerpt. "
                + "Set dueDate only for an unambiguous yyyy-MM-dd date written literally in the evidence. "
                + "\"owner\" is the full name of the participant who agreed to do the task "
                + "(spelled exactly as in the participant list), or an empty string when nobody was named. "
                + "IMPORTANT: department and taskType values in the JSON tasks MUST be exactly the routing keys "
                + "(" + deptSpec + ") and URGENT/CLIENT/ROUTINE for routing. "
                + (deptNote.length() > 0
                    ? "In the formalMinutes prose, refer to departments by their display names: " + deptNote + ". "
                    : "")
                + (malayMinutes
                    ? "Task titles and descriptions must be in Bahasa Melayu. "
                    : chineseMinutes
                    ? "Task titles and descriptions must be in Simplified Chinese. "
                    : "Task titles and descriptions must be in English. ")
                + "Language of transcripts may be 'Eh boss, next week punya client pitch tu, marketing kena settle slides by Friday lah'. ";
        if (participants != null && participants.length > 0) {
            StringBuilder names = new StringBuilder();
            for (int i = 0; i < participants.length; i++) {
                if (i > 0) names.append(", ");
                names.append(participants[i]);
            }
            prompt = prompt
                    + "The transcript lines may be prefixed with 'Name:' speaker labels from this participant list: "
                    + names + ". "
                    + "IMPORTANT: spell every participant name EXACTLY as written in that list "
                    + "(same capitalisation and spelling, e.g. 'Ahmad Fariz' stays 'Ahmad Fariz') "
                    + "whenever the name appears in the minutes, task titles or descriptions. "
                    + "In the formalMinutes "
                    + (malayMinutes ? "Perbincangan" : chineseMinutes ? "讨论" : "Discussion")
                    + " section, attribute each point to its speaker by name "
                    + (malayMinutes
                        ? "(e.g. 'Ahmad Fariz melaporkan bahawa...'), so every part of the minutes is properly labelled. "
                        : chineseMinutes
                        ? "(e.g. 'Ahmad Fariz 表示……'), so every part of the minutes is properly labelled. "
                        : "(e.g. 'Ahmad Fariz reported that...'), so every part of the minutes is properly labelled. ")
                    + "If a line has no speaker label, attribute it to the chair/meeting host. ";
        }
        prompt = prompt + "Output ONLY the JSON object.";
        return prompt;
    }

    /**
     * Offline minutes in Simplified Chinese (minutesLanguage "zh"), same
     * sections as the English and Malay versions. Task titles stay as the
     * offline parser found them.
     */
    private String buildChineseMinutes(String title, String transcript, Task[] tasks, int count, String[] participants) {
        StringBuilder sb = new StringBuilder();
        sb.append("正式会议记录\n");
        sb.append("会议主题：").append(title == null || title.trim().isEmpty() ? "未命名会议" : title.trim()).append("\n");
        sb.append("记录：MinitAI（离线备用分析）\n");
        if (participants != null && participants.length > 0) {
            sb.append("出席者：");
            for (int i = 0; i < participants.length; i++) {
                if (i > 0) sb.append("、");
                sb.append(participants[i]);
            }
            sb.append("\n");
        }
        sb.append("\n一、议程\n   - 检讨会议中提出的事项。\n\n");
        sb.append("二、讨论\n");
        String[] sentences = splitSentences(transcript);
        int discussion = 0;
        for (int i = 0; i < sentences.length; i++) {
            String line = sentences[i].trim();
            if (line.isEmpty()) continue;
            discussion++;
            sb.append("   ").append(discussion).append(". ").append(line).append("\n");
        }
        sb.append("\n三、行动事项\n");
        if (count == 0) {
            sb.append("   - 记录中没有找到明确的行动事项。\n");
        } else {
            for (int i = 0; i < count; i++) {
                Task t = tasks[i];
                sb.append("   ").append(i + 1).append(". [").append(t.getDepartmentName()).append("] ")
                        .append(t.getTitle()).append("（").append(t.getTaskType()).append("，")
                        .append(t.getDeadlineDays()).append(" 天内完成）\n");
            }
        }
        sb.append("\n注：此记录在没有 ILMU AI 连接的情况下于本地生成，原始记录已保留以供审核。\n");
        return sb.toString();
    }

    // ---------------- Offline Malay/Manglish fallback parser ----------------

    /**
     * Deterministic local parser: splits the transcript into sentences and
     * classifies each by department / task-type keywords, then assembles
     * formal minutes. Used when ILMU AI is unreachable.
     */
    public AnalyzeResult offlineAnalyze(String transcript, String meetingTitle) {
        return offlineAnalyze(transcript, meetingTitle, new String[0]);
    }

    /**
     * Same as {@link #offlineAnalyze(String, String)} but preserves the
     * "Name:" speaker labels of the transcript in the Discussion section so
     * minutes remain attributed when the offline parser runs.
     */
    public AnalyzeResult offlineAnalyze(String transcript, String meetingTitle, String[] participants) {
        return offlineAnalyze(transcript, meetingTitle, participants, "en");
    }

    /** Offline parser with minutes language: "ms" writes the minutes in Bahasa Melayu. */
    public AnalyzeResult offlineAnalyze(String transcript, String meetingTitle, String[] participants, String minutesLanguage) {
        return offlineAnalyze(transcript, meetingTitle, participants, minutesLanguage, null);
    }

    /** Offline parser with department display-name mapping. */
    public AnalyzeResult offlineAnalyze(String transcript, String meetingTitle, String[] participants,
                                        String minutesLanguage, String[][] departments) {
        return offlineAnalyze(transcript, meetingTitle, participants, minutesLanguage, departments, null, 0);
    }

    /** Offline parser plus offline follow-up detection against earlier open tasks. */
    public AnalyzeResult offlineAnalyze(String transcript, String meetingTitle, String[] participants,
                                        String minutesLanguage, String[][] departments,
                                        Task[] openTasks, int openCount) {
        String[] sentences = splitSentences(transcript);
        Task[] found = new Task[sentences.length];
        TranscriptQuote[] sources = new TranscriptQuote[found.length];
        String[] transcriptLines = transcript.split("\\R", -1);
        int count = 0;

        // Sentences that report an earlier task as finished become follow-ups, not new tasks.
        boolean[] used = new boolean[sentences.length];
        String[] followIds = new String[FollowUpDetector.MAX_FOLLOW_UPS];
        String[] followEvidence = new String[FollowUpDetector.MAX_FOLLOW_UPS];
        int followCount = FollowUpDetector.detectOffline(sentences, used, openTasks, openCount,
                followIds, followEvidence);

        for (int i = 0; i < sentences.length; i++) {
            String sentence = sentences[i];
            if (sentence.trim().isEmpty() || used[i]) continue;
            String lower = sentence.toLowerCase();

            String department = classifyDepartment(lower, departments);
            String type = classifyType(lower);
            int deadline = classifyDeadline(lower);

            String title = buildTaskTitle(sentence);
            Task task = buildTask("T-" + (++taskSeq), title, "Action item derived from: \"" + sentence.trim() + "\"",
                    displayDepartment(department, departments), type, deadline);
            sources[count] = DraftEvidence.find(transcriptLines, sentence);
            task.setDueDate(DraftEvidence.explicitDate(sources[count], ""));
            found[count++] = task;
        }

        String minutes = buildFormalMinutes(meetingTitle, transcript, found, count, participants, minutesLanguage);
        minutes = correctParticipantNames(minutes, participants);
        minutes = replaceDepartmentNames(minutes, departments);
        for (int i = 0; i < count; i++) {
            found[i].setTitle(correctParticipantNames(found[i].getTitle(), participants));
            found[i].setDescription(correctParticipantNames(found[i].getDescription(), participants));
        }
        String[] keywords = extractKeywords(minutes, found, count, participants, departments);
        AnalyzeResult offline = new AnalyzeResult(minutes, found, count, SOURCE_OFFLINE, keywords);
        for (int i = 0; i < count; i++) offline.setTaskSource(i, sources[i]);
        offline.setFollowUps(followIds, followEvidence, followCount);
        return offline;
    }

    /** Rewrites canonical department names to display names in minutes text. */
    private static String replaceDepartmentNames(String text, String[][] departments) {
        if (text == null || departments == null) return text;
        String result = text;
        for (int i = 0; i < departments.length; i++) {
            if (departments[i] == null || departments[i].length < 2) continue;
            String key = departments[i][0];
            String display = departments[i][1];
            if (key == null || display == null || key.equals(display)) continue;
            result = result.replace(key, display);
        }
        return result;
    }

    private static String[] splitSentences(String text) {
        return text.split("[\\r\\n.!?。！？]+");
    }

    /**
     * Offline routing: a department the sentence names (by its key or its
     * display name, so custom departments work too), else the keyword lists
     * of the four default departments, matched to this company's list.
     */
    private static String classifyDepartment(String lower, String[][] departments) {
        if (departments != null) {
            for (int i = 0; i < departments.length; i++) {
                if (departments[i] == null || departments[i].length < 2) continue;
                for (int k = 0; k < 2; k++) {
                    String name = departments[i][k] == null ? "" : departments[i][k].trim().toLowerCase();
                    if (name.length() >= 3 && lower.contains(name)) return departments[i][0];
                }
            }
        }
        return matchDepartment(classifyDepartment(lower), departments);
    }

    private static String classifyDepartment(String lower) {
        if (containsAny(lower, new String[] {"marketing", "slides", "pitch", "campaign", "promo", "iklan", "brand", "pemasaran", "市场部", "营销"})) return "Marketing";
        if (containsAny(lower, new String[] {"finance", "budget", "kos", "invoice", "payment", "bayaran", "finance kena", "kewangan", "财务", "预算"})) return "Finance";
        if (containsAny(lower, new String[] {"engineering", "bug", "deploy", "server", "login", "api", "code", "dev", "release", "kejuruteraan", "工程", "技术"})) return "Engineering";
        if (containsAny(lower, new String[] {"operations", "ops", "logistik", "logistics", "procurement", "stok", "stock", "admin"})) return "Operations";
        return "Operations";
    }

    private static String classifyType(String lower) {
        if (containsAny(lower, new String[] {"asap", "urgent", "segera", "critical", "down", "bug", "immediately", "sekarang"})) return "URGENT";
        if (containsAny(lower, new String[] {"client", "klien", "customer", "pelanggan", "pitch", "deliverable", "deliver"})) return "CLIENT";
        return "ROUTINE";
    }

    private static int classifyDeadline(String lower) {
        if (containsAny(lower, new String[] {"today", "hari ini", "now", "sekarang", "asap", "immediately"})) return 1;
        if (containsAny(lower, new String[] {"tomorrow", "esok", "tomorow"})) return 2;
        if (containsAny(lower, new String[] {"this week", "minggu ini"})) return 3;
        if (containsAny(lower, new String[] {"friday", "jumaat", "by friday"})) return 5;
        if (containsAny(lower, new String[] {"next week", "minggu depan", "minggu dpn"})) return 7;
        if (containsAny(lower, new String[] {"month", "bulan"})) return 30;
        return 5;
    }

    private static boolean containsAny(String haystack, String[] needles) {
        for (int i = 0; i < needles.length; i++) {
            if (haystack.contains(needles[i])) return true;
        }
        return false;
    }

    private static String buildTaskTitle(String sentence) {
        String cleaned = sentence.trim();
        if (cleaned.isEmpty()) return "Follow-up action";
        // strip a leading "Name:" speaker label (added by the transcribe UI)
        cleaned = stripSpeakerLabel(cleaned);
        // strip leading rojak fillers for a cleaner action title
        String[] fillers = new String[] {"eh, ", "eh ", "lah, ", "okay ", "ok ", "so ", "macam "};
        for (int i = 0; i < fillers.length; i++) {
            if (cleaned.toLowerCase().startsWith(fillers[i])) {
                cleaned = cleaned.substring(fillers[i].length());
            }
        }
        if (cleaned.length() > 80) cleaned = cleaned.substring(0, 77) + "...";
        if (cleaned.isEmpty()) return "Follow-up action";
        return Character.toUpperCase(cleaned.charAt(0)) + cleaned.substring(1);
    }

    /** Removes a leading "Name:" speaker label, e.g. "Ahmad Fariz: fix the bug" -> "fix the bug". */
    private static String stripSpeakerLabel(String line) {
        if (line == null) return line;
        int colon = line.indexOf(':');
        if (colon <= 1 || colon > 31) return line; // no short name-like prefix
        for (int i = 0; i < colon; i++) {
            char c = line.charAt(i);
            boolean ok = (c >= 'A' && c <= 'Z') || (c >= 'a' && c <= 'z')
                    || c == ' ' || c == '.' || c == '\'' || c == '-';
            if (!ok) return line; // not a plain name — keep the text untouched
        }
        String rest = line.substring(colon + 1).trim();
        return rest.isEmpty() ? line : rest;
    }

    private String buildFormalMinutes(String title, String transcript, Task[] tasks, int count, String[] participants, String minutesLanguage) {
        if ("zh".equals(minutesLanguage)) {
            return buildChineseMinutes(title, transcript, tasks, count, participants);
        }
        boolean malay = "ms".equals(minutesLanguage);
        StringBuilder sb = new StringBuilder();
        sb.append(malay ? "MINIT MESYUARAT FORMAL\n" : "FORMAL MEETING MINUTES\n");
        sb.append(malay ? "Mesyuarat: " : "Meeting: ").append(title == null || title.trim().isEmpty() ? (malay ? "Mesyuarat Tanpa Tajuk" : "Untitled Meeting") : title.trim()).append("\n");
        sb.append(malay ? "Disediakan oleh: MinitAI (Penganalisis Sandaran Luar Talian)\n" : "Prepared by: MinitAI (Offline Fallback Parser)\n");
        if (participants != null && participants.length > 0) {
            sb.append(malay ? "Hadirin: " : "Participants: ");
            for (int i = 0; i < participants.length; i++) {
                if (i > 0) sb.append(", ");
                sb.append(participants[i]);
            }
            sb.append("\n");
        }
        sb.append("\n1. ").append(malay ? "AGENDA\n" : "AGENDA\n");
        sb.append(malay
                ? "   - Semakan perkara yang dibangkitkan dalam perbincangan mesyuarat yang dirakam.\n\n"
                : "   - Review of matters raised in the recorded meeting discussion.\n\n");
        sb.append("2. ").append(malay ? "PERBINCANGAN\n" : "DISCUSSION\n");
        String[] sentences = splitSentences(transcript);
        int discussion = 0;
        for (int i = 0; i < sentences.length; i++) {
            String s = sentences[i].trim();
            if (s.isEmpty()) continue;
            discussion++;
            // Keep the "Name:" speaker label so each part stays attributed.
            sb.append("   ").append(discussion).append(". ")
                    .append(Character.toUpperCase(s.charAt(0))).append(s.substring(1)).append(".\n");
        }
        sb.append("\n3. ").append(malay ? "ITEM TINDAKAN\n" : "ACTION ITEMS\n");
        if (count == 0) {
            sb.append(malay
                    ? "   - Tiada item tindakan khusus dikenal pasti dalam transkrip.\n"
                    : "   - No specific action items were identified in the transcript.\n");
        } else {
            for (int i = 0; i < count; i++) {
                Task t = tasks[i];
                sb.append("   ").append(i + 1).append(". [").append(t.getDepartmentName()).append("] ")
                        .append(t.getTitle())
                        .append(" (").append(t.getTaskType()).append(malay ? ", perlu diselesaikan dalam " : ", due in ")
                        .append(t.getDeadlineDays()).append(malay ? " hari)\n" : " day(s))\n");
            }
        }
        sb.append("\n").append(malay
                ? "Nota: Minit dijana secara setempat tanpa sambungan ILMU AI.\n"
                : "Note: Minutes generated locally without ILMU AI connectivity.\n");
        sb.append(malay
                ? "Transkrip asal dikekalkan untuk tujuan audit.\n"
                : "Source transcript preserved for audit purposes.\n");
        return sb.toString();
    }

    // ---------------- participant-name fidelity & keyword extraction ----------------

    /**
     * Snaps near-miss spellings of participant names in free text to the
     * exact attendee list. ASR output commonly writes "Ahmad Farez" or
     * "Nurul Aina" with wrong casing; a word-level Levenshtein match
     * (distance <= 2 for words of 5+ letters) re-uses the canonical
     * spelling so the minutes and task text always name people correctly.
     */
    static String correctParticipantNames(String text, String[] participants) {
        if (text == null || text.isEmpty() || participants == null || participants.length == 0) return text;
        String result = text;
        for (int p = 0; p < participants.length; p++) {
            String canonical = participants[p] == null ? "" : participants[p].trim();
            if (canonical.length() < 3) continue;
            result = replaceNameVariants(result, canonical);
        }
        return result;
    }

    /** Replaces loose spellings of one canonical name (and per-token variants). */
    private static String replaceNameVariants(String text, String canonical) {
        String[] words = text.split(" ");
        boolean changed = false;
        for (int i = 0; i < words.length; i++) {
            String token = words[i];
            if (token.length() < 3) continue;
            String cleanedToken = stripPunctuation(token);
            if (cleanedToken.isEmpty()) continue;
            String fullCanonicalLower = canonical.toLowerCase();
            String tokenLower = cleanedToken.toLowerCase();
            if (tokenLower.equals(fullCanonicalLower)) {
                // Whole-name match (single-word name): fix casing only.
                if (!token.equals(canonical)) { words[i] = mergePunctuation(token, canonical); changed = true; }
                continue;
            }
            // Whole-name match inside one token (single-word names only).
            String[] canonicalParts = canonical.split(" ");
            if (canonicalParts.length == 1 && tokenLower.equals(fullCanonicalLower)) continue;
            if (canonicalParts.length == 1
                    && isFuzzyMatch(tokenLower, fullCanonicalLower)
                    && !token.equals(canonical)) {
                words[i] = mergePunctuation(token, canonical);
                changed = true;
                continue;
            }
            // Multi-word name: match consecutive tokens against the name parts.
            if (canonicalParts.length > 1) {
                for (int c = 0; c <= words.length - canonicalParts.length; c++) {
                    boolean allMatch = true;
                    for (int k = 0; k < canonicalParts.length; k++) {
                        String t = stripPunctuation(words[c + k]);
                        String cp = canonicalParts[k].toLowerCase();
                        if (t.length() < 2 || !isFuzzyMatch(t.toLowerCase(), cp)) { allMatch = false; break; }
                    }
                    if (allMatch) {
                        // Preserve leading punctuation of the first token and
                        // trailing punctuation of the last token (e.g. the
                        // comma in "Nurul Ainah, Ahmad Fariz").
                        String first = words[c];
                        String lead = first.substring(0, leadingPunctLen(first));
                        String last = words[c + canonicalParts.length - 1];
                        String trail = "";
                        int end = last.length();
                        while (end > 0 && !isNameChar(last.charAt(end - 1))) { trail = last.charAt(end - 1) + trail; end--; }
                        words[c] = lead + canonical + trail;
                        for (int k = 1; k < canonicalParts.length; k++) words[c + k] = "";
                        changed = true;
                        c += canonicalParts.length - 1;
                    }
                }
            }
        }
        if (!changed) return text;
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < words.length; i++) {
            if (words[i].isEmpty()) continue;
            if (sb.length() > 0) sb.append(' ');
            sb.append(words[i]);
        }
        return sb.toString();
    }

    /** Upper/lowercase-insensitive Levenshtein similarity gate. */
    private static boolean isFuzzyMatch(String a, String b) {
        if (a.equals(b)) return true;
        int limit = (a.length() >= 5 || b.length() >= 5) ? 2 : (a.length() >= 4 ? 1 : 0);
        return levenshtein(a, b) <= limit;
    }

    private static int levenshtein(String a, String b) {
        int[][] d = new int[a.length() + 1][b.length() + 1];
        for (int i = 0; i <= a.length(); i++) d[i][0] = i;
        for (int j = 0; j <= b.length(); j++) d[0][j] = j;
        for (int i = 1; i <= a.length(); i++) {
            for (int j = 1; j <= b.length(); j++) {
                int cost = a.charAt(i - 1) == b.charAt(j - 1) ? 0 : 1;
                int min = d[i - 1][j] + 1;
                if (d[i][j - 1] + 1 < min) min = d[i][j - 1] + 1;
                if (d[i - 1][j - 1] + cost < min) min = d[i - 1][j - 1] + cost;
                d[i][j] = min;
    }
        }
        return d[a.length()][b.length()];
    }

    private static String stripPunctuation(String token) {
        int start = leadingPunctLen(token);
        int end = token.length();
        while (end > start && !isNameChar(token.charAt(end - 1))) end--;
        return token.substring(start, end);
    }

    private static int leadingPunctLen(String token) {
        int i = 0;
        while (i < token.length() && !isNameChar(token.charAt(i))) i++;
        return i;
    }

    private static boolean isNameChar(char c) {
        return Character.isLetter(c) || c == '\'' || c == '-';
    }

    /** Re-attaches a token's surrounding punctuation to the corrected name. */
    private static String mergePunctuation(String token, String canonical) {
        String lead = token.substring(0, leadingPunctLen(token));
        String trail = "";
        int end = token.length();
        while (end > 0 && !isNameChar(token.charAt(end - 1))) { trail = token.charAt(end - 1) + trail; end--; }
        return lead + canonical + trail;
    }

    /**
     * Derives the keywords ILMU AI deems important from the generated
     * minutes and tasks: every participant name that actually appears in
     * the minutes (so the reviewer sees who owns what), the department
     * display names with committed tasks, and deadline-bearing phrases.
     * Capped so the highlighter stays readable.
     */
    static String[] extractKeywords(String minutes, Task[] tasks, int count, String[] participants) {
        return extractKeywords(minutes, tasks, count, participants, null);
    }

    static String[] extractKeywords(String minutes, Task[] tasks, int count, String[] participants, String[][] departments) {
        String[] found = new String[64];
        int n = 0;

        // Participant names mentioned in the minutes — highest-value keywords.
        if (participants != null) {
            for (int i = 0; i < participants.length && n < 24; i++) {
                String name = participants[i] == null ? "" : participants[i].trim();
                if (name.length() < 3) continue;
                if (minutes.contains(name)) {
                    found[n++] = name;
                }
            }
        }

        // Departments (display names) that own extracted tasks.
        for (int i = 0; i < count && n < found.length; i++) {
            String dept = tasks[i].getDepartmentName();
            if (dept == null || dept.isEmpty()) continue;
            boolean seen = false;
            for (int j = 0; j < n; j++) if (found[j].equalsIgnoreCase(dept)) { seen = true; break; }
            if (!seen) found[n++] = dept;
        }

        // Deadline phrases from the minutes — "Friday", "by Thursday", dates.
        String[] deadlinePhrases = {"asap", "urgent", "segera", "today", "hari ini",
                "tomorrow", "esok", "this week", "minggu ini", "next week", "minggu depan",
                "monday", "tuesday", "wednesday", "thursday", "friday", "saturday", "sunday",
                "isnin", "selasa", "rabu", "khamis", "jumaat", "sabtu", "ahad",
                "deadline", "tarikh akhir", "by end of month", "end of month"};
        String lowerMinutes = minutes == null ? "" : minutes.toLowerCase();
        for (int i = 0; i < deadlinePhrases.length && n < found.length; i++) {
            if (lowerMinutes.contains(deadlinePhrases[i])) found[n++] = deadlinePhrases[i];
        }

        String[] exact = new String[n];
        for (int i = 0; i < n; i++) exact[i] = found[i];
        return exact;
    }

    // ---------------- shared helpers ----------------

    /**
     * The routing key of this company's department that the AI's answer names:
     * exact key or display name first, then the first 3 letters, then the old
     * four-department guess when that department exists; else the first
     * department. Works for departments the company added itself.
     */
    public static String matchDepartment(String reply, String[][] departments) {
        if (departments == null || departments.length == 0 || departments[0] == null) return normalizeDepartment(reply);
        String r = reply == null ? "" : reply.trim().toLowerCase();
        if (!r.isEmpty()) {
            for (int i = 0; i < departments.length; i++) {
                if (departments[i] == null) continue;
                if (r.equals(nz(departments[i][0]).toLowerCase()) || r.equals(nz(departments[i][1]).toLowerCase())) return departments[i][0];
            }
            if (r.length() >= 3) {
                String head = r.substring(0, 3);
                for (int i = 0; i < departments.length; i++) {
                    if (departments[i] == null) continue;
                    if (nz(departments[i][0]).toLowerCase().startsWith(head) || nz(departments[i][1]).toLowerCase().startsWith(head)) {
                        return departments[i][0];
                    }
                }
            }
            String legacy = normalizeDepartment(r);
            for (int i = 0; i < departments.length; i++) {
                if (departments[i] != null && legacy.equalsIgnoreCase(departments[i][0])) return departments[i][0];
            }
        }
        return departments[0][0];
    }

    private static String nz(String s) { return s == null ? "" : s.trim(); }

    public static String normalizeDepartment(String department) {
        if (department == null) return "Operations";
        String d = department.trim().toLowerCase();
        if (d.startsWith("mar")) return "Marketing";
        if (d.startsWith("fin")) return "Finance";
        if (d.startsWith("eng")) return "Engineering";
        if (d.startsWith("ope")) return "Operations";
        return "Operations";
    }

    public static String normalizeType(String type) {
        if (type == null) return "ROUTINE";
        String t = type.trim().toUpperCase();
        if (t.contains("URG")) return "URGENT";
        if (t.contains("CLI")) return "CLIENT";
        return "ROUTINE";
    }

    private static Task buildTask(String id, String title, String description, String department,
                                  String type, int deadlineDays) {
        if ("URGENT".equals(type)) {
            return new UrgentTask(id, title, description, department, null, deadlineDays, "PENDING");
        } else if ("CLIENT".equals(type)) {
            return new ClientDeliverable(id, title, description, department, null, deadlineDays, "PENDING");
        }
        return new RoutineTask(id, title, description, department, null, deadlineDays, "PENDING");
    }
}
