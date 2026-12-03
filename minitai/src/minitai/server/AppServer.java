package minitai.server;

import java.io.BufferedReader;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import minitai.exception.DepartmentCapacityExceededException;
import minitai.exception.DuplicateMeetingException;
import minitai.exception.InvalidAudioException;
import minitai.exception.InvalidTranscriptException;
import minitai.exception.TaskNotFoundException;
import minitai.model.ClientDeliverable;
import minitai.model.Department;
import minitai.model.Meeting;
import minitai.model.RoutineTask;
import minitai.model.Task;
import minitai.model.UrgentTask;
import minitai.service.AnalyzeResult;
import minitai.service.IlmuAiService;
import minitai.service.IlmuAsrService;
import minitai.service.Json;
import minitai.storage.FileManager;

/**
 * MinitAI HTTP server (port 8090) exposing the REST API and the
 * static Teams-style frontend from the frontend/ directory.
 */
public class AppServer {

    private static final String[] DEPARTMENT_NAMES = {"Marketing", "Finance", "Engineering", "Operations"};
    private static final String[] TASK_TYPES = {"URGENT", "CLIENT", "ROUTINE"};

    private final FileManager fileManager = new FileManager();
    private final IlmuAiService aiService = new IlmuAiService();
    private final IlmuAsrService asrService = new IlmuAsrService();

    public static void main(String[] args) throws IOException {
        new AppServer().start();
    }

    private void start() throws IOException {
        HttpServer server = HttpServer.create(new InetSocketAddress(8090), 0);
        server.createContext("/", this::handleRoot);
        server.setExecutor(null); // default dispatcher; no java.util thread pools
        server.start();
        System.out.println("MinitAI server running at http://localhost:8090");
        System.out.println("ILMU AI mode: " + (aiService.isLiveConfigured() ? "LIVE (key loaded)" : "OFFLINE FALLBACK"));
        System.out.println("Model: " + aiService.getModel());
        System.out.println("ILMU ASR: " + (asrService.isLiveConfigured() ? "LIVE" : "OFFLINE FALLBACK")
                + " (engine " + asrService.getModel() + ", en + ms + manglish)");
    }

    // ---------------- routing ----------------

    private void handleRoot(HttpExchange exchange) throws IOException {
        try {
            String method = exchange.getRequestMethod();
            String path = exchange.getRequestURI().getPath();

            // CORS preflight
            if ("OPTIONS".equals(method)) {
                sendCorsHeaders(exchange);
                exchange.sendResponseHeaders(204, -1);
                exchange.close();
                return;
            }

            if (path.startsWith("/api/")) {
                handleApi(exchange, method, path);
            } else {
                serveStatic(exchange, path);
            }
        } catch (Exception e) {
            trySendError(exchange, 500, e.getClass().getSimpleName(), e.getMessage() == null ? "Internal error" : e.getMessage());
        }
    }

    private void handleApi(HttpExchange exchange, String method, String path) throws IOException {
        if ("/api/login".equals(path) && "POST".equals(method)) {
            handleLogin(exchange);
        } else if ("/api/register".equals(path) && "POST".equals(method)) {
            handleRegister(exchange);
        } else if ("/api/dashboard".equals(path) && "GET".equals(method)) {
            handleDashboard(exchange);
        } else if ("/api/meetings".equals(path) && "GET".equals(method)) {
            handleListMeetings(exchange);
        } else if ("/api/departments".equals(path) && "GET".equals(method)) {
            handleListDepartments(exchange);
        } else if ("/api/departments/rename".equals(path) && "POST".equals(method)) {
            handleRenameDepartment(exchange);
        } else if ("/api/ai/analyze".equals(path) && "POST".equals(method)) {
            handleAnalyze(exchange);
        } else if ("/api/meetings/commit".equals(path) && "POST".equals(method)) {
            handleCommit(exchange);
        } else if ("/api/tasks/toggle".equals(path) && "POST".equals(method)) {
            handleToggle(exchange);
        } else if ("/api/tasks".equals(path) && "DELETE".equals(method)) {
            handleDeleteTask(exchange);
        } else if ("/api/asr/transcribe".equals(path) && "POST".equals(method)) {
            handleAsrTranscribe(exchange);
        } else if ("/api/asr/status".equals(path) && "GET".equals(method)) {
            handleAsrStatus(exchange);
        } else {
            trySendError(exchange, 404, "RouteNotFoundException", "No route for " + method + " " + path);
        }
    }

    // ---------------- POST /api/login ----------------

    private void handleLogin(HttpExchange exchange) throws IOException {
        Json body = readJsonBody(exchange);
        String username = body == null ? null : body.getString("username");
        String password = body == null ? null : body.getString("password");

        minitai.model.User user = username == null ? null : fileManager.authenticate(username, password == null ? "" : password);
        if (user == null) {
            trySendError(exchange, 400, "InvalidCredentialsException",
                    "Invalid username or password. Try the Demo Quick Login button.");
            return;
        }
        Json res = Json.newObject();
        res.put("ok", Json.ofBool(true));
        res.put("username", user.getUsername());
        res.put("fullName", user.getFullName());
        res.put("role", user.getRole());
        sendJson(exchange, 200, res);
    }

    // ---------------- POST /api/register ----------------

    private void handleRegister(HttpExchange exchange) throws IOException {
        Json body = readJsonBody(exchange);
        String username = body == null ? null : body.getString("username");
        String password = body == null ? null : body.getString("password");
        String fullName = body == null ? null : body.getString("fullName");
        String role = body == null ? null : body.getString("role");

        if (username == null || username.trim().isEmpty()
                || password == null || password.trim().isEmpty()) {
            trySendError(exchange, 400, "InvalidRegistrationException",
                    "Username and password are required.");
            return;
        }
        if (password.trim().length() < 6) {
            trySendError(exchange, 400, "InvalidRegistrationException",
                    "Password must be at least 6 characters.");
            return;
        }
        if (username.trim().contains("|") || (fullName != null && fullName.contains("|"))) {
            trySendError(exchange, 400, "InvalidRegistrationException",
                    "Username and full name cannot contain the '|' character.");
            return;
        }
        if (role == null || role.trim().isEmpty()
                || !("Meeting Host / Manager".equals(role.trim()) || "Department Lead".equals(role.trim()))) {
            trySendError(exchange, 400, "InvalidRegistrationException",
                    "Role must be 'Meeting Host / Manager' or 'Department Lead'.");
            return;
        }

        String name = (fullName == null || fullName.trim().isEmpty())
                ? username.trim() : fullName.trim();
        minitai.model.User user = fileManager.register(
                username.trim(), password, name, role.trim());
        if (user == null) {
            trySendError(exchange, 409, "DuplicateUsernameException",
                    "Username '" + username.trim() + "' is already taken. Choose another one.");
            return;
        }

        Json res = Json.newObject();
        res.put("ok", Json.ofBool(true));
        res.put("username", user.getUsername());
        res.put("fullName", user.getFullName());
        res.put("role", user.getRole());
        sendJson(exchange, 201, res);
    }

    // ---------------- GET /api/dashboard ----------------

    private void handleDashboard(HttpExchange exchange) throws IOException {
        fileManager.rebuildDepartmentTasks();
        Json res = Json.newObject();

        Json departments = Json.newArray();
        for (int d = 0; d < fileManager.getDepartmentCount(); d++) {
            Department dept = fileManager.getDepartments()[d];
            Json deptObj = Json.newObject();
            deptObj.put("name", dept.getName());
            deptObj.put("routingKey", dept.getRoutingKey());
            deptObj.put("capacity", Department.CAPACITY);
            deptObj.put("taskCount", dept.getTaskCount());
            Json taskArr = Json.newArray();
            for (int i = 0; i < dept.getTaskCount(); i++) {
                taskArr.add(taskToJson(dept.getTasks()[i]));
            }
            deptObj.put("tasks", taskArr);
            departments.add(deptObj);
        }
        res.put("departments", departments);

        Json meetings = Json.newArray();
        for (int i = 0; i < fileManager.getMeetingCount(); i++) {
            meetings.add(meetingToJson(fileManager.getMeetings()[i]));
        }
        res.put("meetings", meetings);
        res.put("aiSource", aiService.isLiveConfigured() ? IlmuAiService.SOURCE_LIVE : IlmuAiService.SOURCE_OFFLINE);
        sendJson(exchange, 200, res);
    }

    private Json taskToJson(Task t) {
        Json o = Json.newObject();
        o.put("taskId", t.getTaskId());
        o.put("title", t.getTitle());
        o.put("description", t.getDescription());
        o.put("department", t.getDepartmentName());
        o.put("meetingId", t.getMeetingId());
        o.put("deadlineDays", t.getDeadlineDays());
        o.put("status", t.getStatus());
        o.put("taskType", t.getTaskType());
        o.put("notes", t.getNotes());               // user's "how to do it" captions
        o.put("priorityScore", t.calculatePriorityScore()); // polymorphic dispatch
        o.put("deadlineWarning", t.getDeadlineWarning());   // polymorphic dispatch
        return o;
    }

    private Json meetingToJson(Meeting m) {
        Json o = Json.newObject();
        o.put("meetingId", m.getMeetingId());
        o.put("title", m.getTitle());
        o.put("date", m.getDate());
        o.put("rawTranscript", m.getRawTranscript());
        o.put("formalMinutes", m.getFormalMinutes());
        Json parts = Json.newArray();
        String[] names = m.getParticipantList();
        for (int i = 0; i < names.length; i++) {
            parts.add(Json.ofString(names[i]));
        }
        o.put("participants", parts);
        return o;
    }

    // ---------------- GET /api/meetings ----------------

    /**
     * Full meeting archive (id, title, date, transcript, minutes,
     * participants) plus every task belonging to each meeting — used by the
     * Meeting History screen so committed meetings (including their attendee
     * lists and task notes) are visible after a restart.
     */
    private void handleListMeetings(HttpExchange exchange) throws IOException {
        Json res = Json.newObject();
        res.put("ok", Json.ofBool(true));
        Json meetings = Json.newArray();
        for (int i = 0; i < fileManager.getMeetingCount(); i++) {
            Meeting m = fileManager.getMeetings()[i];
            Json mo = meetingToJson(m);
            Json taskArr = Json.newArray();
            for (int j = 0; j < fileManager.getTaskCount(); j++) {
                if (fileManager.getTasks()[j].getMeetingId().equals(m.getMeetingId())) {
                    taskArr.add(taskToJson(fileManager.getTasks()[j]));
                }
            }
            mo.put("tasks", taskArr);
            meetings.add(mo);
        }
        res.put("meetings", meetings);
        sendJson(exchange, 200, res);
    }

    // ---------------- GET /api/departments ----------------

    /** Live department list: routing keys + user display names. */
    private void handleListDepartments(HttpExchange exchange) throws IOException {
        fileManager.rebuildDepartmentTasks();
        Json res = Json.newObject();
        res.put("ok", Json.ofBool(true));
        Json arr = Json.newArray();
        for (int d = 0; d < fileManager.getDepartmentCount(); d++) {
            Department dept = fileManager.getDepartments()[d];
            Json o = Json.newObject();
            o.put("routingKey", dept.getRoutingKey());
            o.put("name", dept.getName());
            o.put("capacity", Department.CAPACITY);
            o.put("taskCount", dept.getTaskCount());
            arr.add(o);
        }
        res.put("departments", arr);
        sendJson(exchange, 200, res);
    }

    // ---------------- POST /api/departments/rename ----------------

    /**
     * Renames a department's display name. Body: {routingKey, newName}.
     * Syncs the new name onto every stored task, persists departments.txt
     * and tasks.txt, so the board, minutes, dropdowns and department pages
     * all show the user's chosen label immediately.
     */
    private void handleRenameDepartment(HttpExchange exchange) throws IOException {
        Json body = readJsonBody(exchange);
        String routingKey = body == null ? null : body.getString("routingKey");
        String newName = body == null ? null : body.getString("newName");

        if (routingKey == null || routingKey.trim().isEmpty()) {
            trySendError(exchange, 400, "InvalidDepartmentNameException",
                    "routingKey is required (Marketing, Finance, Engineering or Operations).");
            return;
        }

        try {
            Department renamed = fileManager.renameDepartment(routingKey.trim(), newName);
            System.out.println("[DEPT] renamed '" + routingKey.trim() + "' -> '" + renamed.getName() + "'");
            Json res = Json.newObject();
            res.put("ok", Json.ofBool(true));
            res.put("routingKey", renamed.getRoutingKey());
            res.put("name", renamed.getName());
            sendJson(exchange, 200, res);
        } catch (minitai.exception.DepartmentNotFoundException e) {
            trySendError(exchange, 404, e);
        } catch (minitai.exception.InvalidDepartmentNameException e) {
            trySendError(exchange, 400, e);
        }
    }

    /** routingKey|displayName pairs for the AI service's display mapping. */
    private String[][] departmentMapping() {
        int n = fileManager.getDepartmentCount();
        String[][] mapping = new String[n][];
        for (int i = 0; i < n; i++) {
            Department d = fileManager.getDepartments()[i];
            mapping[i] = new String[] { d.getRoutingKey(), d.getName() };
        }
        return mapping;
    }

    // ---------------- POST /api/ai/analyze ----------------

    private void handleAnalyze(HttpExchange exchange) throws IOException {
        Json body = readJsonBody(exchange);
        String transcript = body == null ? null : body.getString("transcript");
        String title = body == null ? null : body.getString("title");

        // Optional minutes language ("en" | "ms"): the UI sends "ms" when the
        // user switched the interface to Bahasa Malaysia so the generated
        // minutes and task text come back in formal BM as well.
        String minutesLanguage = body == null ? null : body.getString("minutesLanguage");
        if (!"ms".equals(minutesLanguage)) minutesLanguage = "en";

        // Optional participant list: lets the AI attribute each labelled
        // transcript line ("Name: ...") to its speaker in the formal minutes.
        String[] participants = parseParticipants(body == null ? null : body.get("participants"));

        try {
            validateTranscript(transcript);
        } catch (InvalidTranscriptException e) {
            trySendError(exchange, 400, e);
            return;
        }

        AnalyzeResult result = aiService.analyzeTranscript(transcript, title, participants, minutesLanguage, departmentMapping());
        Json res = Json.newObject();
        res.put("aiSource", result.getAiSource());
        res.put("formalMinutes", result.getFormalMinutes());
        res.put("minutesLanguage", minutesLanguage);
        // Keywords the AI deems important (participant names that appear in
        // the minutes, task-bearing departments, deadline phrases) — the
        // review GUI highlights these in the minutes editor.
        Json keywords = Json.newArray();
        String[] kws = result.getKeywords();
        for (int i = 0; i < kws.length; i++) {
            keywords.add(Json.ofString(kws[i]));
        }
        res.put("keywords", keywords);
        Json tasks = Json.newArray();
        for (int i = 0; i < result.getTaskCount(); i++) {
            tasks.add(taskToJson(result.getTasks()[i]));
        }
        res.put("tasks", tasks);
        sendJson(exchange, 200, res);
    }

    private void validateTranscript(String transcript) throws InvalidTranscriptException {
        if (transcript == null) {
            throw new InvalidTranscriptException("Transcript is required.");
        }
        if (transcript.trim().isEmpty()) {
            throw new InvalidTranscriptException("Transcript cannot be blank.");
        }
        if (transcript.trim().length() < 15) {
            throw new InvalidTranscriptException("Transcript must be at least 15 characters. Got "
                    + transcript.trim().length() + ".");
        }
    }

    /**
     * Normalizes a JSON "participants" array into a clean name array:
     * trimmed, non-blank, max 12 entries, each <= 60 chars, no '|' (the
     * .txt storage delimiters). Returns an empty array for null/absent.
     */
    private static String[] parseParticipants(Json parts) {
        if (parts == null || !parts.isArray()) return new String[0];
        int n = parts.length();
        if (n > 12) n = 12; // sane cap for one meeting's attendee list
        String[] names = new String[n];
        int count = 0;
        for (int i = 0; i < n; i++) {
            Json p = parts.get(i);
            String name = p == null ? null : p.asString();
            if (name == null) continue;
            name = name.trim();
            if (name.isEmpty() || name.length() > 60 || name.contains("|")) continue;
            names[count] = name;
            count++;
        }
        String[] result = new String[count];
        for (int i = 0; i < count; i++) result[i] = names[i];
        return result;
    }

    // ---------------- POST /api/meetings/commit ----------------

    private void handleCommit(HttpExchange exchange) throws IOException {
        Json body = readJsonBody(exchange);
        if (body == null) {
            trySendError(exchange, 400, "InvalidRequestBodyException", "Request body must be valid JSON.");
            return;
        }
        String title = body.getString("title");
        String date = body.getString("date");
        String transcript = body.getString("transcript");
        String minutes = body.getString("formalMinutes");
        Json tasksArr = body.get("tasks");

        if (title == null || title.trim().isEmpty() || date == null || date.trim().isEmpty()) {
            trySendError(exchange, 400, "InvalidMeetingException", "Meeting title and date are required.");
            return;
        }
        if (minutes == null || minutes.trim().isEmpty()) {
            trySendError(exchange, 400, "InvalidMeetingException", "Formal minutes are required before commit.");
            return;
        }
        if (tasksArr == null || !tasksArr.isArray() || tasksArr.length() == 0) {
            trySendError(exchange, 400, "InvalidMeetingException", "At least one reviewed task is required before commit.");
            return;
        }

        // Attendee list edited on the review screen — stored on the meeting
        // (semicolon-separated) so the archive keeps who was present.
        String[] participants = parseParticipants(body.get("participants"));
        StringBuilder attendeeLine = new StringBuilder();
        for (int i = 0; i < participants.length; i++) {
            if (i > 0) attendeeLine.append(';');
            attendeeLine.append(participants[i]);
        }

        // 1. duplicate meeting title check (case-insensitive)
        if (fileManager.meetingTitleExists(title)) {
            trySendError(exchange, 400, new DuplicateMeetingException(title));
            return;
        }

        // 2. department capacity pre-check (DepartmentCapacityExceededException)
        // Counts are taken from the authoritative tasks array, so stale
        // department counts can never let an overflow task through.
        // Departments resolve by routing key OR current display name so a
        // renamed department still routes correctly, and the slot index is
        // derived from the RESOLVED department (routing key), so a renamed
        // department is counted against its own column, never the Operations
        // fallback slot.
        fileManager.rebuildDepartmentTasks();
        int[] incomingCounts = new int[DEPARTMENT_NAMES.length];
        for (int i = 0; i < tasksArr.length(); i++) {
            Json t = tasksArr.get(i);
            String dept = resolveLiveDepartment(t.getString("department"));
            Department existing = fileManager.findDepartment(dept);
            int base = existing == null ? 0 : existing.getTaskCount();
            String routingKey = existing == null ? IlmuAiService.normalizeDepartment(dept) : existing.getRoutingKey();
            int idx = -1;
            for (int di = 0; di < DEPARTMENT_NAMES.length; di++) {
                if (DEPARTMENT_NAMES[di].equals(routingKey)) { idx = di; break; }
            }
            int slot = idx < 0 ? DEPARTMENT_NAMES.length - 1 : idx;
            incomingCounts[slot]++;
            if (base + incomingCounts[slot] > Department.CAPACITY) {
                trySendError(exchange, 400, new DepartmentCapacityExceededException(dept, Department.CAPACITY));
                return;
            }
        }
        // 3. persist meeting
        String meetingId = fileManager.nextMeetingId();
        fileManager.addMeeting(new Meeting(meetingId, title.trim(), date.trim(),
                transcript == null ? "" : transcript, minutes, attendeeLine.toString()));

        // 4. persist tasks
        Json savedTasks = Json.newArray();
        int committed = 0;
        for (int i = 0; i < tasksArr.length(); i++) {
            Json t = tasksArr.get(i);
            String taskTitle = t.getString("title");
            if (taskTitle == null || taskTitle.trim().isEmpty()) continue;
            String department = resolveLiveDepartment(t.getString("department"));
            String type = IlmuAiService.normalizeType(t.getString("taskType"));
            int deadlineDays = t.getInt("deadlineDays");
            if (deadlineDays < 1) deadlineDays = 5;
            // User-written working notes ("how the task should be done") from
            // the review screen / side panel — stored as the notes column.
            String notes = safe(t.getString("notes"));

            String id = fileManager.nextTaskId();
            Task task;
            if ("URGENT".equals(type)) {
                task = new UrgentTask(id, taskTitle.trim(), safe(t.getString("description")),
                        department, meetingId, deadlineDays, "PENDING", notes);
            } else if ("CLIENT".equals(type)) {
                task = new ClientDeliverable(id, taskTitle.trim(), safe(t.getString("description")),
                        department, meetingId, deadlineDays, "PENDING", notes);
            } else {
                task = new RoutineTask(id, taskTitle.trim(), safe(t.getString("description")),
                        department, meetingId, deadlineDays, "PENDING", notes);
            }
            fileManager.addTask(task);
            savedTasks.add(taskToJson(task));
            committed++;
        }
        fileManager.rebuildDepartmentTasks();

        Json res = Json.newObject();
        res.put("ok", Json.ofBool(true));
        res.put("meetingId", meetingId);
        res.put("committedTasks", committed);
        res.put("participants", participantNamesJson(participants));
        res.put("tasks", savedTasks);
        res.put("aiSource", aiService.isLiveConfigured() ? IlmuAiService.SOURCE_LIVE : IlmuAiService.SOURCE_OFFLINE);
        sendJson(exchange, 200, res);
    }

    /** Builds a JSON string array from the participant names. */
    private static Json participantNamesJson(String[] participants) {
        Json arr = Json.newArray();
        for (int i = 0; i < participants.length; i++) {
            arr.add(Json.ofString(participants[i]));
        }
        return arr;
    }

    private static String safe(String s) { return s == null ? "" : s; }

    /**
     * Resolves a task's department reference (routing key or current display
     * name) to the owning department's canonical name for capacity checks and
     * persistence. Renamed departments keep routing through their key, while
     * the stored task carries the department's live display name.
     */
    private String resolveLiveDepartment(String reference) {
        if (reference == null || reference.trim().isEmpty()) return "Operations";
        Department dept = fileManager.resolveDepartment(reference);
        if (dept != null) return dept.getName();
        return IlmuAiService.normalizeDepartment(reference);
    }

    // ---------------- POST /api/asr/transcribe (ILMU ASR v4.2) ----------------

    /**
     * Accepts a raw audio payload (self-contained WAV recorded in the browser)
     * as the request body with ?language=en|ms|manglish and forwards it to
     * ILMU ASR v4.2. "manglish" lets the API auto-detect mixed BM + EN speech.
     * Optional repeated ?participants=Name query params supply the attendee
     * list so the accuracy pipeline can snap ASR name drift ("amir faris")
     * back to the canonical spellings ("Ahmad Fariz").
     */
    private void handleAsrTranscribe(HttpExchange exchange) throws IOException {
        String query = exchange.getRequestURI().getRawQuery();
        String language = "en";
        String filename = "audio.webm";
        String[] participants = new String[0];
        if (query != null) {
            String[] pairs = query.split("&");
            String[] found = new String[pairs.length];
            int pi = 0;
            for (int i = 0; i < pairs.length; i++) {
                int eq = pairs[i].indexOf('=');
                if (eq <= 0) continue;
                String k = pairs[i].substring(0, eq);
                String v = URLDecoder.decode(pairs[i].substring(eq + 1), StandardCharsets.UTF_8);
                if ("language".equals(k)) language = v;
                else if ("filename".equals(k)) filename = v;
                else if ("participants".equals(k) && !v.trim().isEmpty()
                        && v.length() <= 60 && !v.contains("|")) {
                    if (pi < found.length) found[pi++] = v.trim();
                }
            }
            participants = new String[pi];
            for (int i = 0; i < pi; i++) participants[i] = found[i];
        }

        byte[] audio = readAll(exchange.getRequestBody());

        if (!asrService.isSupportedLanguage(language)) {
            trySendError(exchange, 400, "InvalidAudioException",
                    "Unsupported language '" + language + "'. ILMU ASR v4.2 supports English (en), Bahasa Malaysia (ms) and Manglish (manglish).");
            return;
        }
        if (audio == null || audio.length == 0) {
            trySendError(exchange, 400, new InvalidAudioException("Audio payload is empty. Record some audio before requesting transcription."));
            return;
        }

        if (!asrService.isLiveConfigured()) {
            trySendError(exchange, 503, "AsrNotConfiguredException",
                    "ILMU ASR is not configured. Set ILMU_API_KEY in the environment or .env file.");
            return;
        }

        System.out.println("[ASR] transcribe request: language=" + language
                + ", filename=" + filename + ", " + audio.length + " bytes"
                + (participants.length > 0 ? ", participants=" + participants.length : ""));
        String text;
        try {
            text = asrService.transcribe(audio, language, filename, participants);
        } catch (InvalidAudioException e) {
            System.out.println("[ASR] rejected (InvalidAudioException): " + e.getMessage());
            trySendError(exchange, 400, e);
            return;
        } catch (Exception e) {
            // network / API failure — the client falls back to Web Speech API
            System.out.println("[ASR] upstream failure: "
                    + (e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage()));
            trySendError(exchange, 502, "AsrServiceException",
                    "ILMU ASR request failed: " + (e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage()));
            return;
        }
        System.out.println("[ASR] transcribed (" + language + "): "
                + (text.length() > 120 ? text.substring(0, 120) + "..." : text));

        Json res = Json.newObject();
        res.put("ok", Json.ofBool(true));
        res.put("engine", asrService.getModel());
        res.put("language", language);
        res.put("durationMs", audio.length); // placeholder-size signal for the client
        res.put("text", text);
        sendJson(exchange, 200, res);
    }

    // ---------------- GET /api/asr/status ----------------

    private void handleAsrStatus(HttpExchange exchange) throws IOException {
        Json res = Json.newObject();
        res.put("ok", Json.ofBool(true));
        res.put("engine", asrService.getModel());
        res.put("live", Json.ofBool(asrService.isLiveConfigured()));
        Json langs = Json.newArray();
        langs.add(Json.ofString("en"));
        langs.add(Json.ofString("ms"));
        langs.add(Json.ofString("manglish"));
        res.put("languages", langs);
        sendJson(exchange, 200, res);
    }

    // ---------------- POST /api/tasks/toggle ----------------

    private void handleToggle(HttpExchange exchange) throws IOException {
        Json body = readJsonBody(exchange);
        String taskId = body == null ? null : body.getString("taskId");
        if (taskId == null || taskId.trim().isEmpty()) {
            trySendError(exchange, 400, "InvalidRequestException", "taskId is required.");
            return;
        }
        try {
            Task toggled = fileManager.toggleTask(taskId.trim());
            fileManager.rebuildDepartmentTasks();
            sendJson(exchange, 200, taskToJson(toggled));
        } catch (TaskNotFoundException e) {
            trySendError(exchange, 400, e);
        }
    }

    // ---------------- DELETE /api/tasks ----------------

    private void handleDeleteTask(HttpExchange exchange) throws IOException {
        String query = exchange.getRequestURI().getRawQuery();
        String taskId = null;
        if (query != null) {
            String[] pairs = query.split("&");
            for (int i = 0; i < pairs.length; i++) {
                int eq = pairs[i].indexOf('=');
                if (eq > 0 && "taskId".equals(pairs[i].substring(0, eq))) {
                    taskId = URLDecoder.decode(pairs[i].substring(eq + 1), StandardCharsets.UTF_8);
                }
            }
        }
        if (taskId == null || taskId.trim().isEmpty()) {
            Json body = readJsonBody(exchange);
            taskId = body == null ? null : body.getString("taskId");
        }
        if (taskId == null || taskId.trim().isEmpty()) {
            trySendError(exchange, 400, "InvalidRequestException", "taskId is required (query string or JSON body).");
            return;
        }
        try {
            fileManager.deleteTask(taskId.trim());
            fileManager.rebuildDepartmentTasks();
            Json res = Json.newObject();
            res.put("ok", Json.ofBool(true));
            res.put("deleted", taskId.trim());
            sendJson(exchange, 200, res);
        } catch (TaskNotFoundException e) {
            trySendError(exchange, 400, e);
        }
    }

    // ---------------- static files ----------------

    private void serveStatic(HttpExchange exchange, String path) throws IOException {
        if ("/".equals(path)) path = "/index.html";
        String relative = path.startsWith("/") ? path.substring(1) : path;
        if (relative.contains("..")) {
            trySendError(exchange, 400, "InvalidPathException", "Path traversal is not allowed.");
            return;
        }
        String file = "frontend/" + relative;
        try (InputStream is = new FileInputStream(file)) {
            String mime = guessMime(relative);
            byte[] bytes = readAll(is);
            sendCorsHeaders(exchange);
            // Dev server: always serve fresh files so UI edits show after a normal reload.
            exchange.getResponseHeaders().set("Cache-Control", "no-cache, no-store, must-revalidate");
            exchange.getResponseHeaders().set("Pragma", "no-cache");
            exchange.getResponseHeaders().set("Expires", "0");
            exchange.getResponseHeaders().set("Content-Type", mime);
            exchange.sendResponseHeaders(200, bytes.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(bytes);
            }
        } catch (IOException e) {
            trySendError(exchange, 404, "FileNotFoundException", "Static resource not found: " + relative);
        }
    }

    private static String guessMime(String path) {
        String p = path.toLowerCase();
        if (p.endsWith(".html")) return "text/html; charset=utf-8";
        if (p.endsWith(".css")) return "text/css; charset=utf-8";
        if (p.endsWith(".js")) return "application/javascript; charset=utf-8";
        if (p.endsWith(".png")) return "image/png";
        if (p.endsWith(".jpg") || p.endsWith(".jpeg")) return "image/jpeg";
        if (p.endsWith(".svg")) return "image/svg+xml";
        if (p.endsWith(".ico")) return "image/x-icon";
        return "application/octet-stream";
    }

    private static byte[] readAll(InputStream is) throws IOException {
        byte[] buffer = new byte[8192];
        byte[] data = new byte[65536];
        int total = 0;
        int read;
        while ((read = is.read(buffer)) > 0) {
            if (total + read > data.length) {
                byte[] bigger = new byte[data.length * 2];
                for (int i = 0; i < total; i++) bigger[i] = data[i];
                data = bigger;
            }
            for (int i = 0; i < read; i++) data[total + i] = buffer[i];
            total += read;
        }
        byte[] exact = new byte[total];
        for (int i = 0; i < total; i++) exact[i] = data[i];
        return exact;
    }

    // ---------------- helpers ----------------

    private static Json readJsonBody(HttpExchange exchange) throws IOException {
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(exchange.getRequestBody(), StandardCharsets.UTF_8))) {
            StringBuilder sb = new StringBuilder();
            char[] buffer = new char[4096];
            int read;
            while ((read = reader.read(buffer)) > 0) {
                sb.append(buffer, 0, read);
            }
            String raw = sb.toString();
            if (raw.trim().isEmpty()) return null;
            return Json.parse(raw);
        }
    }

    private static void sendCorsHeaders(HttpExchange exchange) {
        exchange.getResponseHeaders().set("Access-Control-Allow-Origin", "*");
        exchange.getResponseHeaders().set("Access-Control-Allow-Methods", "GET, POST, DELETE, OPTIONS");
        exchange.getResponseHeaders().set("Access-Control-Allow-Headers", "Content-Type");
    }

    private static void sendJson(HttpExchange exchange, int status, Json json) throws IOException {
        sendCorsHeaders(exchange);
        byte[] bytes = json.serialize().getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "application/json; charset=utf-8");
        exchange.sendResponseHeaders(status, bytes.length);
        try (OutputStream os = exchange.getResponseBody()) {
            os.write(bytes);
        }
    }

    private static void trySendError(HttpExchange exchange, int status, Exception e) throws IOException {
        trySendError(exchange, status, e.getClass().getSimpleName(), e.getMessage() == null ? "" : e.getMessage());
    }

    private static void trySendError(HttpExchange exchange, int status, String exceptionName, String message) throws IOException {
        Json err = Json.newObject();
        err.put("ok", Json.ofBool(false));
        err.put("exception", exceptionName);
        err.put("message", message);
        sendJson(exchange, status, err);
    }
}
