package minitai.service;

import java.io.BufferedReader;
import java.io.FileReader;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;

import minitai.model.ClientDeliverable;
import minitai.model.RoutineTask;
import minitai.model.Task;
import minitai.model.UrgentTask;

/**
 * Calls the live ILMU AI (YTL AI Labs) chat completions API to convert
 * Malay / Manglish meeting speech into formal minutes and structured tasks.
 * Falls back to a local Malay/Manglish keyword parser when the API key,
 * network, or response is unavailable.
 *
 * No secrets are hardcoded: credentials are read from environment
 * variables first, then the local .env file in the project root.
 */
public class IlmuAiService {

    public static final String SOURCE_LIVE = "ILMU_LIVE";
    public static final String SOURCE_OFFLINE = "OFFLINE_FALLBACK";

    /** Canonical routing keys — always fixed even when display names change. */
    private static final String[] DEPARTMENT_KEYS = {"Marketing", "Finance", "Engineering", "Operations"};

    private final String apiKey;
    private final String apiUrl;
    private final String model;
    private int taskSeq = 100; // offline task id sequence

    public IlmuAiService() {
        String key = System.getenv("ILMU_API_KEY");
        String url = System.getenv("ILMU_API_URL");
        String mdl = System.getenv("ILMU_MODEL");
        if (key == null || key.trim().isEmpty() || url == null || url.trim().isEmpty() || mdl == null) {
            String[] env = readEnvFile(".env");
            if (key == null || key.trim().isEmpty()) key = env[0];
            if (url == null || url.trim().isEmpty()) url = env[1];
            if (mdl == null || mdl.trim().isEmpty()) mdl = env[2];
        }
        this.apiKey = key == null ? "" : key.trim();
        this.apiUrl = (url == null || url.trim().isEmpty())
                ? "https://api.ilmu.ai/v1/chat/completions" : url.trim();
        this.model = (mdl == null || mdl.trim().isEmpty()) ? "ilmu-v3.1" : mdl.trim();
    }

    /**
     * Reads ILMU_API_KEY, ILMU_API_URL, ILMU_MODEL from a .env file.
     * Returns a 3-element String array (defaults filled in where missing).
     */
    private static String[] readEnvFile(String path) {
        String key = "";
        String url = "";
        String mdl = "";
        try {
            BufferedReader br = new BufferedReader(new FileReader(path));
            try {
                String line;
                while ((line = br.readLine()) != null) {
                    String trimmed = line.trim();
                    if (trimmed.length() == 0 || trimmed.charAt(0) == '#') continue;
                    int eq = trimmed.indexOf('=');
                    if (eq <= 0) continue;
                    String k = trimmed.substring(0, eq).trim();
                    String v = trimmed.substring(eq + 1).trim();
                    if (v.startsWith("\"") && v.endsWith("\"") && v.length() >= 2) {
                        v = v.substring(1, v.length() - 1);
                    }
                    if ("ILMU_API_KEY".equals(k)) key = v;
                    else if ("ILMU_API_URL".equals(k)) url = v;
                    else if ("ILMU_MODEL".equals(k)) mdl = v;
                }
            } finally {
                br.close();
            }
        } catch (Exception ignored) {
            // .env missing — offline fallback will be used
        }
        return new String[] { key, url, mdl };
    }

    public boolean isLiveConfigured() {
        return apiKey != null && apiKey.length() > 0;
    }

    public String getModel() { return model; }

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
        if (isLiveConfigured()) {
            try {
                AnalyzeResult live = callIlmuLive(transcript, meetingTitle, participants, minutesLanguage, departments);
                if (live != null) return live;
            } catch (Exception ignored) {
                // network failure -> fall through to offline parser
            }
        }
        return offlineAnalyze(transcript, meetingTitle, participants, minutesLanguage, departments);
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
                                       String minutesLanguage, String[][] departments) throws Exception {
        Json request = Json.newObject();
        request.put("model", model);
        Json messages = Json.newArray();
        Json sys = Json.newObject();
        sys.put("role", "system");
        sys.put("content", buildSystemPrompt(participants, minutesLanguage, departments));
        Json user = Json.newObject();
        user.put("role", "user");
        StringBuilder userContent = new StringBuilder();
        userContent.append("Meeting title: ").append(meetingTitle == null ? "Untitled" : meetingTitle);
        if (participants != null && participants.length > 0) {
            userContent.append("\nParticipants (attendees): ");
            for (int i = 0; i < participants.length; i++) {
                if (i > 0) userContent.append(", ");
                userContent.append(participants[i]);
            }
        }
        userContent.append("\nRaw transcript (Malay / Manglish / English):\n").append(transcript);
        user.put("content", userContent.toString());
        messages.add(sys);
        messages.add(user);
        request.put("messages", messages);
        request.put("temperature", Json.ofNumber("0.2"));

        HttpRequest httpRequest = HttpRequest.newBuilder()
                .uri(URI.create(apiUrl))
                .header("Authorization", "Bearer " + apiKey)
                .header("Content-Type", "application/json")
                .timeout(Duration.ofSeconds(60))
                .POST(HttpRequest.BodyPublishers.ofString(request.serialize()))
                .build();

        HttpClient client = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(20))
                .build();
        HttpResponse<String> response = client.send(httpRequest, HttpResponse.BodyHandlers.ofString());
        if (response.statusCode() < 200 || response.statusCode() >= 300) {
            return null;
        }

        Json body = Json.parse(response.body());
        if (body == null || !body.isObject()) return null;
        Json choices = body.get("choices");
        if (choices == null || !choices.isArray() || choices.length() == 0) return null;
        Json first = choices.get(0);
        Json message = first.get("message");
        if (message == null) return null;
        String content = message.getString("content");
        if (content == null || content.trim().isEmpty()) return null;

        String jsonBlock = Json.extractJsonBlock(content);
        Json parsed = jsonBlock == null ? null : Json.parse(jsonBlock);
        if (parsed == null || !parsed.isObject()) return null;

        String formalMinutes = parsed.getString("formalMinutes");
        Json tasksArr = parsed.get("tasks");
        if (formalMinutes == null || tasksArr == null || !tasksArr.isArray()) return null;

        Task[] tasks = new Task[tasksArr.length()];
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
            String routingKey = normalizeDepartment(department);
            tasks[count] = buildTask("T-" + (taskSeq + i + 1), title,
                    description == null ? "" : description,
                    displayDepartment(routingKey, departments),
                    normalizeType(taskType),
                    Math.max(1, deadlineDays));
            count++;
        }
        if (count == 0) return null;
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
        return new AnalyzeResult(correctedMinutes, tasks, count, SOURCE_LIVE, keywords);
    }

    private String buildSystemPrompt(String[] participants, String minutesLanguage, String[][] departments) {
        boolean malayMinutes = "ms".equals(minutesLanguage);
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
                + "Translate and formalize Bahasa Melayu, English and Manglish (Bahasa Rojak) meeting speech "
                + "into structured formal meeting minutes in "
                + (malayMinutes
                    ? "formal professional Bahasa Melayu (Bahasa Malaysia baku). Section headings must be "
                      + "Tajuk Mesyuarat, Hadirin, Agenda, Perbincangan, dan Item Tindakan. "
                    : "professional English. ")
                + "Then recommend department-segregated action items. "
                + "Respond with STRICT JSON only, no markdown, matching exactly: "
                + "{\"formalMinutes\":\"...\", \"tasks\":[{\"title\":\"...\", \"description\":\"...\", "
                + "\"department\":\"" + deptSpec + "\", "
                + "\"taskType\":\"URGENT|CLIENT|ROUTINE\", \"deadlineDays\": 5}]} "
                + "Rules: formalMinutes must contain sections "
                + (malayMinutes ? "Agenda, Perbincangan, Item Tindakan. " : "Agenda, Discussion, Action Items. ")
                + "Each task needs a department, type and deadline in days. "
                + "IMPORTANT: department and taskType values in the JSON tasks MUST be exactly the routing keys "
                + "(" + deptSpec + ") and URGENT/CLIENT/ROUTINE for routing. "
                + (deptNote.length() > 0
                    ? "In the formalMinutes prose, refer to departments by their display names: " + deptNote + ". "
                    : "")
                + (malayMinutes
                    ? "Task titles and descriptions must be in Bahasa Melayu. "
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
                    + (malayMinutes ? "Perbincangan" : "Discussion")
                    + " section, attribute each point to its speaker by name "
                    + (malayMinutes
                        ? "(e.g. 'Ahmad Fariz melaporkan bahawa...'), so every part of the minutes is properly labelled. "
                        : "(e.g. 'Ahmad Fariz reported that...'), so every part of the minutes is properly labelled. ")
                    + "If a line has no speaker label, attribute it to the chair/meeting host. ";
        }
        prompt = prompt + "Output ONLY the JSON object.";
        return prompt;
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
        String[] sentences = splitSentences(transcript);
        Task[] found = new Task[sentences.length];
        int count = 0;

        for (int i = 0; i < sentences.length; i++) {
            String sentence = sentences[i];
            if (sentence.trim().isEmpty()) continue;
            String lower = sentence.toLowerCase();

            String department = classifyDepartment(lower);
            String type = classifyType(lower);
            int deadline = classifyDeadline(lower);

            String title = buildTaskTitle(sentence);
            Task task = buildTask("T-" + (++taskSeq), title, "Action item derived from: \"" + sentence.trim() + "\"",
                    displayDepartment(department, departments), type, deadline);
            found[count] = task;
            count++;
        }

        String minutes = buildFormalMinutes(meetingTitle, transcript, found, count, participants, minutesLanguage);
        minutes = correctParticipantNames(minutes, participants);
        minutes = replaceDepartmentNames(minutes, departments);
        for (int i = 0; i < count; i++) {
            found[i].setTitle(correctParticipantNames(found[i].getTitle(), participants));
            found[i].setDescription(correctParticipantNames(found[i].getDescription(), participants));
        }
        String[] keywords = extractKeywords(minutes, found, count, participants, departments);
        return new AnalyzeResult(minutes, found, count, SOURCE_OFFLINE, keywords);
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
        // split on . ! ? and newlines using only String/arrays
        String normalized = text.replace('\n', '.').replace('!', '.').replace('?', '.');
        String[] rough = normalized.split("\\.");
        return rough;
    }

    private static String classifyDepartment(String lower) {
        if (containsAny(lower, new String[] {"marketing", "slides", "pitch", "campaign", "promo", "iklan", "brand"})) return "Marketing";
        if (containsAny(lower, new String[] {"finance", "budget", "kos", "invoice", "payment", "bayaran", "finance kena"})) return "Finance";
        if (containsAny(lower, new String[] {"engineering", "bug", "deploy", "server", "login", "api", "code", "dev", "release"})) return "Engineering";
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
