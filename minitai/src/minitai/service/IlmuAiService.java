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
        if (isLiveConfigured()) {
            try {
                AnalyzeResult live = callIlmuLive(transcript, meetingTitle);
                if (live != null) return live;
            } catch (Exception ignored) {
                // network failure -> fall through to offline parser
            }
        }
        return offlineAnalyze(transcript, meetingTitle);
    }

    // ---------------- Live ILMU AI request ----------------

    private AnalyzeResult callIlmuLive(String transcript, String meetingTitle) throws Exception {
        Json request = Json.newObject();
        request.put("model", model);
        Json messages = Json.newArray();
        Json sys = Json.newObject();
        sys.put("role", "system");
        sys.put("content", buildSystemPrompt());
        Json user = Json.newObject();
        user.put("role", "user");
        user.put("content", "Meeting title: " + (meetingTitle == null ? "Untitled" : meetingTitle)
                + "\nRaw transcript (Malay / Manglish / English):\n" + transcript);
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
            tasks[count] = buildTask("T-" + (taskSeq + i + 1), title,
                    description == null ? "" : description,
                    normalizeDepartment(department),
                    normalizeType(taskType),
                    Math.max(1, deadlineDays));
            count++;
        }
        if (count == 0) return null;
        taskSeq += count;
        return new AnalyzeResult(formalMinutes, tasks, count, SOURCE_LIVE);
    }

    private String buildSystemPrompt() {
        return "You are MinitAI, a Malaysian corporate meeting intelligence engine for YTL AI Labs. "
                + "Translate and formalize Bahasa Melayu, English and Manglish (Bahasa Rojak) meeting speech "
                + "into structured formal meeting minutes in professional English. "
                + "Then recommend department-segregated action items. "
                + "Respond with STRICT JSON only, no markdown, matching exactly: "
                + "{\"formalMinutes\":\"...\", \"tasks\":[{\"title\":\"...\", \"description\":\"...\", "
                + "\"department\":\"Marketing|Finance|Engineering|Operations\", "
                + "\"taskType\":\"URGENT|CLIENT|ROUTINE\", \"deadlineDays\": 5}]} "
                + "Rules: formalMinutes must contain sections Agenda, Discussion, Action Items. "
                + "Each task needs a department, type and deadline in days. "
                + "Language of transcripts may be 'Eh boss, next week punya client pitch tu, marketing kena settle slides by Friday lah'. "
                + "Output ONLY the JSON object.";
    }

    // ---------------- Offline Malay/Manglish fallback parser ----------------

    /**
     * Deterministic local parser: splits the transcript into sentences and
     * classifies each by department / task-type keywords, then assembles
     * formal minutes. Used when ILMU AI is unreachable.
     */
    public AnalyzeResult offlineAnalyze(String transcript, String meetingTitle) {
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
                    department, type, deadline);
            found[count] = task;
            count++;
        }

        String minutes = buildFormalMinutes(meetingTitle, transcript, found, count);
        return new AnalyzeResult(minutes, found, count, SOURCE_OFFLINE);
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

    private String buildFormalMinutes(String title, String transcript, Task[] tasks, int count) {
        StringBuilder sb = new StringBuilder();
        sb.append("FORMAL MEETING MINUTES\n");
        sb.append("Meeting: ").append(title == null || title.trim().isEmpty() ? "Untitled Meeting" : title.trim()).append("\n");
        sb.append("Prepared by: MinitAI (Offline Fallback Parser)\n\n");
        sb.append("1. AGENDA\n");
        sb.append("   - Review of matters raised in the recorded meeting discussion.\n\n");
        sb.append("2. DISCUSSION\n");
        String[] sentences = splitSentences(transcript);
        int discussion = 0;
        for (int i = 0; i < sentences.length; i++) {
            String s = sentences[i].trim();
            if (s.isEmpty()) continue;
            discussion++;
            sb.append("   ").append(discussion).append(". ").append(Character.toUpperCase(s.charAt(0))).append(s.substring(1)).append(".\n");
        }
        sb.append("\n3. ACTION ITEMS\n");
        if (count == 0) {
            sb.append("   - No specific action items were identified in the transcript.\n");
        } else {
            for (int i = 0; i < count; i++) {
                Task t = tasks[i];
                sb.append("   ").append(i + 1).append(". [").append(t.getDepartmentName()).append("] ")
                        .append(t.getTitle())
                        .append(" (").append(t.getTaskType()).append(", due in ")
                        .append(t.getDeadlineDays()).append(" day(s))\n");
            }
        }
        sb.append("\nNote: Minutes generated locally without ILMU AI connectivity.\n");
        sb.append("Source transcript preserved for audit purposes.\n");
        return sb.toString();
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
