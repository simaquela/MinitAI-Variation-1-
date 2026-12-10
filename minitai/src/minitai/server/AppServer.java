package minitai.server;

import java.io.BufferedReader;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.io.PrintStream;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import minitai.console.ConsoleMenu;
import minitai.exception.AIServiceException;
import minitai.exception.DepartmentCapacityExceededException;
import minitai.exception.InvalidActionException;
import minitai.exception.InvalidAudioException;
import minitai.exception.InvalidCredentialsException;
import minitai.exception.MeetingNotFoundException;
import minitai.exception.TaskNotFoundException;
import minitai.exception.TeamNotFoundException;
import minitai.exception.UnauthorizedActionException;
import minitai.model.AIReview;
import minitai.model.ChatTurn;
import minitai.model.Department;
import minitai.model.Meeting;
import minitai.model.Message;
import minitai.model.Report;
import minitai.model.Review;
import minitai.model.ReviewCriteria;
import minitai.model.Submission;
import minitai.model.Task;
import minitai.model.TaskEvent;
import minitai.model.Team;
import minitai.model.TeamMember;
import minitai.model.TeamWorkspace;
import minitai.model.UpcomingMeeting;
import minitai.model.GuestUser;
import minitai.model.User;
import minitai.model.Workspace;
import minitai.service.AIHelper;
import minitai.service.SubmissionReviewer;
import minitai.service.AnalyzeResult;
import minitai.service.AskResult;
import minitai.service.AsrChunk;
import minitai.service.AssistantAgent;
import minitai.service.AssistantReply;
import minitai.service.CapacityAdvisor;
import minitai.service.CapacityCheck;
import minitai.service.InsightsReport;
import minitai.service.MeetingAssistant;
import minitai.service.MeetingPlanner;
import minitai.service.IlmuAiService;
import minitai.service.IlmuAsrService;
import minitai.service.Json;
import minitai.service.ReportGenerator;
import minitai.service.SpeakerNameDetector;
import minitai.service.WorkspaceService;
import minitai.storage.ConfigLoader;
import minitai.storage.FileManager;
import minitai.storage.TeamStore;

/**
 * MinitAI entry point. Starts the HTTP server (REST API + the web GUI in
 * frontend/) and then the Scanner text menu (ConsoleMenu) in this console.
 * Both share one WorkspaceService, so every business rule lives in Java.
 * The port and the AI key come from config.txt.
 */
public class AppServer {

    private final String renderHostname = System.getenv("RENDER_EXTERNAL_HOSTNAME");
    private final boolean hosted = renderHostname != null && !renderHostname.isBlank();
    private final ConfigLoader config = new ConfigLoader();
    private final FileManager fileManager = new FileManager(!hosted);
    private final AIHelper aiHelper = new AIHelper(config);
    private final IlmuAiService aiService = new IlmuAiService(aiHelper);
    private final IlmuAsrService asrService = new IlmuAsrService(aiHelper);
    // read-only sample workspace shown to "Login as guest" (demo/*.txt)
    private final FileManager demoFileManager = new FileManager("demo", true);
    // teams.txt + team_members.txt; every team has its own data folder
    private final TeamStore teamStore = new TeamStore();
    private final WorkspaceService workspace =
            new WorkspaceService(fileManager, demoFileManager, aiService, new ReportGenerator(),
                    new MeetingAssistant(aiHelper), teamStore, new CapacityAdvisor(aiHelper),
                    new AssistantAgent(aiHelper), new MeetingPlanner(aiHelper),
                    new SubmissionReviewer(aiHelper), !hosted);

    private final ThreadLocal<User> requestUser = new ThreadLocal<>();
    private final WebSessions sessions = new WebSessions(config.getInt("SESSION_TTL_SECONDS", 28800));

    /** Starts the web server, then the console menu on the same data. */
    public static void main(String[] args) {
        System.setOut(new PrintStream(System.out, true, StandardCharsets.UTF_8));
        AppServer app = new AppServer();
        try {
            app.start();
        } catch (IOException e) {
            if (app.hosted) throw new IllegalStateException("Could not start the hosted web server.", e);
            System.out.println("Could not start the web server (" + e.getMessage() + "). "
                    + "Is the port in config.txt (SERVER_PORT) already in use? The console menu still works.");
        }
        if (!app.hosted) new ConsoleMenu(app.workspace, app.aiHelper).run();
    }

    private void start() throws IOException {
        int port = hosted ? Integer.parseInt(System.getenv().getOrDefault("PORT", "10000"))
                : config.getInt("SERVER_PORT", 8090);
        String bindHost = hosted ? "0.0.0.0" : "127.0.0.1";
        HttpServer server = HttpServer.create(new InetSocketAddress(bindHost, port), 0);
        server.createContext("/", this::handleRoot);
        server.setExecutor(null); // default dispatcher; no java.util thread pools
        server.start();
        System.out.println(hosted ? "MinitAI server running at https://" + renderHostname
                : "MinitAI server running at http://localhost:" + port);
        if (!hosted && !config.isFileFound()) {
            System.out.println("config.txt not found - copy config.example.txt to config.txt and add your ILMU_API_KEY.");
        }
        System.out.println("ILMU AI mode: " + (aiService.isLiveConfigured() ? "LIVE" : "OFFLINE FALLBACK"));
        System.out.println("Model: " + aiService.getModel());
        System.out.println("ILMU ASR: " + (asrService.isLiveConfigured() ? "LIVE" : "OFFLINE FALLBACK")
                + " (engine " + asrService.getModel() + ", en + ms + manglish)");
    }

    // ---------------- routing ----------------

    private void handleRoot(HttpExchange exchange) throws IOException {
        try {
            String method = exchange.getRequestMethod();
            String path = exchange.getRequestURI().getPath();

            if (!allowedHost(exchange) || !allowedOrigin(exchange)) {
                trySendError(exchange, 403, "UnauthorizedActionException",
                        hosted ? "Open MinitAI at https://" + renderHostname + "." : "Open MinitAI on localhost.");
                return;
            }
            // CORS preflight
            if ("OPTIONS".equals(method)) {
                sendCorsHeaders(exchange);
                exchange.sendResponseHeaders(204, -1);
                exchange.close();
                return;
            }

            if (path.startsWith("/api/")) {
                requestUser.set(sessions.userFor(bearer(exchange)));
                try {
                    handleApi(exchange, method, path);
                } finally {
                    requestUser.remove();
                }
            } else {
                serveStatic(exchange, path);
            }
        } catch (Exception e) {
            trySendError(exchange, 500, e.getClass().getSimpleName(), e.getMessage() == null ? "Internal error" : e.getMessage());
        }
    }

    private void handleApi(HttpExchange exchange, String method, String path) throws IOException {
        exchange.getResponseHeaders().set("Cache-Control", "no-store");
        if (!publicRoute(path, method)) {
            User caller = viewUser(exchange);
            if (caller == null) {
                trySendError(exchange, 401, "SessionExpired", "Sign in to continue.");
                return;
            }
            if (caller instanceof GuestUser && !guestRoute(path, method)) {
                trySendError(exchange, 403, "UnauthorizedActionException", "Guest access is read-only.");
                return;
            }
        }
        if ("/api/logout".equals(path) && "POST".equals(method)) {
            sessions.revoke(bearer(exchange));
            sendJson(exchange, 200, Json.newObject().put("ok", Json.ofBool(true)));
        } else if ("/api/session".equals(path) && "GET".equals(method)) {
            sendJson(exchange, 200, userToJson(viewUser(exchange)));
        } else if ("/api/login".equals(path) && "POST".equals(method)) {
            handleLogin(exchange);
        } else if ("/api/login/guest".equals(path) && "POST".equals(method)) {
            sendSession(exchange, 200, workspace.loginAsGuest());
        } else if ("/api/asr/browser-log".equals(path) && "POST".equals(method)) {
            handleBrowserSpeechLog(exchange);
        } else if ("/api/asr/identify-text".equals(path) && "POST".equals(method)) {
            handleIdentifyTranscript(exchange);
        } else if ("/api/register".equals(path) && "POST".equals(method)) {
            handleRegister(exchange);
        } else if ("/api/account/password".equals(path) && "POST".equals(method)) {
            handleAccountUpdate(exchange, false);
        } else if ("/api/account/photo".equals(path) && "POST".equals(method)) {
            handleAccountUpdate(exchange, true);
        } else if ("/api/status".equals(path) && "GET".equals(method)) {
            handleStatus(exchange);
        } else if ("/api/dashboard".equals(path) && "GET".equals(method)) {
            handleDashboard(exchange);
        } else if ("/api/meetings/sample".equals(path) && "GET".equals(method)) {
            handleCaptureSample(exchange);
        } else if ("/api/meetings".equals(path) && "GET".equals(method)) {
            handleListMeetings(exchange);
        } else if ("/api/departments".equals(path) && "GET".equals(method)) {
            handleListDepartments(exchange);
        } else if ("/api/departments/rename".equals(path) && "POST".equals(method)) {
            handleRenameDepartment(exchange);
        } else if ("/api/departments/add".equals(path) && "POST".equals(method)) {
            handleAddDepartment(exchange);
        } else if ("/api/departments/remove".equals(path) && "POST".equals(method)) {
            handleRemoveDepartment(exchange);
        } else if ("/api/ai/analyze".equals(path) && "POST".equals(method)) {
            handleAnalyze(exchange);
        } else if ("/api/meetings/commit".equals(path) && "POST".equals(method)) {
            handleCommit(exchange);
        } else if ("/api/tasks/toggle".equals(path) && "POST".equals(method)) {
            handleToggle(exchange);
        } else if ("/api/tasks".equals(path) && "DELETE".equals(method)) {
            handleDeleteTask(exchange);
        } else if ("/api/reports/meeting".equals(path) && "POST".equals(method)) {
            handleMeetingReport(exchange);
        } else if ("/api/reports/summary".equals(path) && "POST".equals(method)) {
            handleSummaryReport(exchange);
        } else if ("/api/asr/transcribe".equals(path) && "POST".equals(method)) {
            handleAsrTranscribe(exchange);
        } else if ("/api/asr/session-end".equals(path) && "POST".equals(method)) {
            handleAsrSessionEnd(exchange);
        } else if ("/api/asr/status".equals(path) && "GET".equals(method)) {
            handleAsrStatus(exchange);
        } else if ("/api/ask".equals(path) && "POST".equals(method)) {
            handleAsk(exchange);
        } else if ("/api/tasks/teams".equals(path) && "GET".equals(method)) {
            handleTeamTasks(exchange);
        } else if ("/api/tasks/open".equals(path) && "GET".equals(method)) {
            handleOpenTasks(exchange);
        } else if ("/api/workspaces".equals(path) && "GET".equals(method)) {
            handleWorkspaces(exchange);
        } else if ("/api/teams".equals(path) && "POST".equals(method)) {
            handleCreateTeam(exchange);
        } else if ("/api/teams/join".equals(path) && "POST".equals(method)) {
            handleJoinTeam(exchange);
        } else if ("/api/teams/members".equals(path) && "GET".equals(method)) {
            handleMembers(exchange);
        } else if ("/api/teams/members/role".equals(path) && "POST".equals(method)) {
            handleMemberRole(exchange);
        } else if ("/api/teams/members/title".equals(path) && "POST".equals(method)) {
            handleMemberTitle(exchange);
        } else if ("/api/teams/members/remove".equals(path) && "POST".equals(method)) {
            handleRemoveMember(exchange);
        } else if ("/api/teams/invite/reset".equals(path) && "POST".equals(method)) {
            handleResetInvite(exchange);
        } else if ("/api/channel".equals(path) && "GET".equals(method)) {
            handleChannel(exchange);
        } else if ("/api/channel".equals(path) && "POST".equals(method)) {
            handlePostChannel(exchange);
        } else if ("/api/tasks/comments".equals(path) && "GET".equals(method)) {
            handleTaskComments(exchange);
        } else if ("/api/tasks/comments".equals(path) && "POST".equals(method)) {
            handleAddTaskComment(exchange);
        } else if ("/api/people".equals(path) && "GET".equals(method)) {
            handlePeople(exchange);
        } else if ("/api/tasks/assign".equals(path) && "POST".equals(method)) {
            handleAssign(exchange);
        } else if ("/api/tasks/move".equals(path) && "POST".equals(method)) {
            handleMoveTask(exchange);
        } else if ("/api/tasks/update".equals(path) && "POST".equals(method)) {
            handleUpdateTask(exchange);
        } else if ("/api/ref".equals(path) && "GET".equals(method)) {
            handleRef(exchange);
        } else if ("/api/meetings/exists".equals(path) && "GET".equals(method)) {
            handleTitleExists(exchange);
        } else if ("/api/share".equals(path) && "GET".equals(method)) {
            handleShare(exchange);
        } else if ("/api/share/channel".equals(path) && "POST".equals(method)) {
            handleShareToChannel(exchange);
        } else if ("/api/insights".equals(path) && "GET".equals(method)) {
            handleInsights(exchange);
        } else if ("/api/capacity/check".equals(path) && "POST".equals(method)) {
            handleCapacityCheck(exchange);
        } else if ("/api/capacity/advice".equals(path) && "POST".equals(method)) {
            handleCapacityAdvice(exchange);
        } else if ("/api/assistant".equals(path) && "GET".equals(method)) {
            handleAssistantHistory(exchange);
        } else if ("/api/assistant".equals(path) && "POST".equals(method)) {
            handleAssistantAsk(exchange);
        } else if ("/api/assistant".equals(path) && "DELETE".equals(method)) {
            handleAssistantClear(exchange);
        } else if ("/api/assistant/act".equals(path) && "POST".equals(method)) {
            handleAssistantAct(exchange);
        } else if ("/api/upcoming".equals(path) && "GET".equals(method)) {
            handleUpcomingList(exchange);
        } else if ("/api/upcoming".equals(path) && "POST".equals(method)) {
            handleUpcomingPlan(exchange);
        } else if ("/api/upcoming".equals(path) && "DELETE".equals(method)) {
            handleUpcomingCancel(exchange);
        } else if ("/api/upcoming/agenda".equals(path) && "POST".equals(method)) {
            handleAgendaDraft(exchange);
        } else if ("/api/upcoming/agenda/save".equals(path) && "POST".equals(method)) {
            handleAgendaSave(exchange);
        } else if ("/api/report/weekly".equals(path) && "POST".equals(method)) {
            handleWeeklyReport(exchange);
        } else if ("/api/calendar.ics".equals(path) && "GET".equals(method)) {
            handleCalendar(exchange);
        } else if ("/api/demo/load".equals(path) && "POST".equals(method)) {
            handleDemoLoad(exchange);
        } else if ("/api/work".equals(path) && "GET".equals(method)) {
            handleWorkList(exchange);
        } else if ("/api/work/task".equals(path) && "GET".equals(method)) {
            handleWorkTask(exchange);
        } else if ("/api/work/submit".equals(path) && "POST".equals(method)) {
            handleWorkSubmit(exchange);
        } else if ("/api/work/forward".equals(path) && "POST".equals(method)) {
            handleWorkForward(exchange);
        } else if ("/api/work/queue".equals(path) && "GET".equals(method)) {
            handleWorkQueue(exchange);
        } else if ("/api/work/review".equals(path) && "POST".equals(method)) {
            handleWorkReview(exchange);
        } else if ("/api/criteria".equals(path) && "GET".equals(method)) {
            handleCriteriaList(exchange);
        } else if ("/api/criteria/draft".equals(path) && "POST".equals(method)) {
            handleCriteriaDraft(exchange);
        } else if ("/api/criteria".equals(path) && "POST".equals(method)) {
            handleCriteriaSave(exchange);
        } else {
            trySendError(exchange, 404, "RouteNotFoundException", "No route for " + method + " " + path);
        }
    }

    // ---------------- work submissions and reviews ----------------

    /** One review stage as JSON; AI reviews add score, source and criteria checks. */
    private Json reviewToJson(Workspace ws, Review r) {
        Json o = Json.newObject();
        o.put("kind", r.getKind());
        o.put("headline", r.getHeadline());             // polymorphic
        o.put("reviewer", r.getReviewer());
        o.put("reviewerName", r instanceof AIReview ? r.getReviewer() : workspace.displayNameIn(ws, r.getReviewer()));
        o.put("timestamp", r.getTimestamp());
        o.put("passed", Json.ofBool(r.isPassed()));
        o.put("feedback", r.getFeedback());
        Json sug = Json.newArray();
        String[] list = r.getSuggestionList();
        for (int i = 0; i < list.length; i++) sug.add(Json.ofString(list[i]));
        o.put("suggestions", sug);
        if (r instanceof AIReview) {
            AIReview ai = (AIReview) r;
            o.put("score", ai.getScore());
            o.put("passScore", AIReview.PASS_SCORE);
            o.put("aiSource", ai.getSource());
            Json checks = Json.newArray();
            String[] lines = ai.getCheckList();
            for (int i = 0; i < lines.length; i++) {
                Json c = Json.newObject();
                String line = lines[i];
                boolean ok = !line.toUpperCase().startsWith("MISSING");
                int colon = line.indexOf(':');
                String head = colon > 0 ? line.substring(0, colon).trim().toUpperCase() : "";
                if (colon > 0 && (head.equals("OK") || head.equals("MISSING"))) line = line.substring(colon + 1).trim();
                c.put("ok", Json.ofBool(ok));
                c.put("text", line);
                checks.add(c);
            }
            o.put("checks", checks);
        }
        return o;
    }

    /** A submission with its reviews (AI stage first). */
    private Json submissionToJson(Workspace ws, Submission s) {
        Json o = Json.newObject();
        o.put("id", s.getId());
        o.put("taskId", s.getTaskId());
        o.put("username", s.getUsername());
        o.put("name", workspace.displayNameIn(ws, s.getUsername()));
        o.put("attempt", s.getAttempt());
        o.put("submittedAt", s.getSubmittedAt());
        o.put("content", s.getContent());
        o.put("link", s.getLink());
        o.put("status", s.getStatus());
        o.put("forced", Json.ofBool(s.isForced()));
        o.put("needsRevision", Json.ofBool(s.needsRevision()));
        Review[] reviews = workspace.reviewsOf(ws, s.getId());
        Json arr = Json.newArray();
        for (int i = 0; i < reviews.length; i++) arr.add(reviewToJson(ws, reviews[i]));
        o.put("reviews", arr);
        return o;
    }

    private static Json criteriaToJson(ReviewCriteria c) {
        Json o = Json.newObject();
        o.put("scope", c.getScope());
        o.put("references", c.getReferences());
        o.put("criteria", c.getCriteria());
        o.put("source", c.getSource());
        o.put("updatedBy", c.getUpdatedBy());
        o.put("updatedAt", c.getUpdatedAt());
        return o;
    }

    /**
     * GET /api/work?username=&ws= : the tasks the user can hand in work for, each
     * with its newest submission, plus how many submissions wait for review.
     */
    private void handleWorkList(HttpExchange exchange) throws IOException {
        User user = viewUser(exchange);
        Workspace ws = viewWorkspace(exchange, user);
        if (ws == null) return;
        try {
            Task[] list = workspace.submittableTasks(user, ws);
            Json arr = Json.newArray();
            for (int i = 0; i < list.length; i++) {
                Json t = taskToJson(list[i], ws);
                Submission latest = workspace.latestSubmission(ws, list[i].getTaskId());
                if (latest != null) t.put("latest", submissionToJson(ws, latest));
                arr.add(t);
            }
            Json res = Json.newObject();
            res.put("ok", Json.ofBool(true));
            res.put("tasks", arr);
            res.put("workspace", workspaceToJson(user, ws));
            res.put("canSubmit", Json.ofBool(ws.canEdit(user)));
            res.put("canReview", Json.ofBool(ws.canManage(user)));
            res.put("waiting", ws.canManage(user) ? workspace.reviewQueue(user, ws).length : 0);
            res.put("passScore", AIReview.PASS_SCORE);
            sendJson(exchange, 200, res);
        } catch (Exception e) {
            sendException(exchange, e);
        }
    }

    /** GET /api/work/task?username=&ws=&taskId= : a task with every attempt and the criteria that apply. */
    private void handleWorkTask(HttpExchange exchange) throws IOException {
        User user = viewUser(exchange);
        Workspace ws = viewWorkspace(exchange, user);
        if (ws == null) return;
        try {
            String taskId = queryParam(exchange, "taskId");
            Submission[] subs = workspace.submissionsFor(user, ws, taskId);
            Task task = ws.getData().findTask(taskId);
            Json res = Json.newObject();
            res.put("ok", Json.ofBool(true));
            res.put("task", taskToJson(task, ws, user));
            Json arr = Json.newArray();
            for (int i = subs.length - 1; i >= 0; i--) arr.add(submissionToJson(ws, subs[i])); // newest first
            res.put("submissions", arr);
            ReviewCriteria c = ws.getData().criteriaForDepartment(task.getDepartmentName());
            if (c != null) res.put("criteria", criteriaToJson(c));
            res.put("canSubmit", Json.ofBool(ws.canEdit(user) && !task.isCompleted()
                    && (task.getAssignee().isEmpty() || task.isAssignedTo(user.getUsername()))));
            res.put("canReview", Json.ofBool(WorkspaceService.canLeadTask(user, ws, task)));
            sendJson(exchange, 200, res);
        } catch (Exception e) {
            sendException(exchange, e);
        }
    }

    /** POST /api/work/submit?ws= {username, taskId, content, link, lang}: hand in work; the AI reviews it at once. */
    private void handleWorkSubmit(HttpExchange exchange) throws IOException {
        Json body = readJsonBody(exchange);
        try {
            User user = viewUser(exchange);
            Workspace ws = requestWorkspace(exchange, user, body);
            Object[] r = workspace.submitWork(user, ws, body.getString("taskId"), body.getString("content"),
                    body.getString("link"), body.getString("lang"));
            Json res = Json.newObject();
            res.put("ok", Json.ofBool(true));
            res.put("submission", submissionToJson(ws, (Submission) r[0]));
            if (r[2] != null) res.put("fallbackMessage", (String) r[2]);
            sendJson(exchange, 201, res);
        } catch (Exception e) {
            sendException(exchange, e);
        }
    }

    /** POST /api/work/forward?ws= {username, submissionId}: send AI-returned work to a human anyway. */
    private void handleWorkForward(HttpExchange exchange) throws IOException {
        Json body = readJsonBody(exchange);
        try {
            User user = viewUser(exchange);
            Workspace ws = requestWorkspace(exchange, user, body);
            Submission s = workspace.sendToReviewer(user, ws, body.getString("submissionId"));
            Json res = Json.newObject();
            res.put("ok", Json.ofBool(true));
            res.put("submission", submissionToJson(ws, s));
            sendJson(exchange, 200, res);
        } catch (Exception e) {
            sendException(exchange, e);
        }
    }

    /** GET /api/work/queue?username=&ws= : work waiting for a human reviewer (managers). */
    private void handleWorkQueue(HttpExchange exchange) throws IOException {
        User user = viewUser(exchange);
        Workspace ws = viewWorkspace(exchange, user);
        if (ws == null) return;
        try {
            Submission[] list = workspace.reviewQueue(user, ws);
            Json arr = Json.newArray();
            for (int i = 0; i < list.length; i++) {
                Json o = submissionToJson(ws, list[i]);
                Task t = ws.getData().findTask(list[i].getTaskId());
                if (t != null) o.put("task", taskToJson(t, ws));
                arr.add(o);
            }
            Json res = Json.newObject();
            res.put("ok", Json.ofBool(true));
            res.put("queue", arr);
            sendJson(exchange, 200, res);
        } catch (Exception e) {
            sendException(exchange, e);
        }
    }

    /** POST /api/work/review?ws= {username, submissionId, approve, feedback, suggestions} (managers). */
    private void handleWorkReview(HttpExchange exchange) throws IOException {
        Json body = readJsonBody(exchange);
        try {
            User user = viewUser(exchange);
            Workspace ws = requestWorkspace(exchange, user, body);
            boolean approve = "true".equals(body.getString("approve"));
            workspace.reviewSubmission(user, ws, body.getString("submissionId"), approve,
                    body.getString("feedback"), body.getString("suggestions"));
            Json res = Json.newObject();
            res.put("ok", Json.ofBool(true));
            res.put("submission", submissionToJson(ws, workspace.findSubmission(ws, body.getString("submissionId"))));
            sendJson(exchange, 200, res);
        } catch (Exception e) {
            sendException(exchange, e);
        }
    }

    /** GET /api/criteria?username=&ws= : saved review criteria and the departments they can be set for. */
    private void handleCriteriaList(HttpExchange exchange) throws IOException {
        User user = viewUser(exchange);
        Workspace ws = viewWorkspace(exchange, user);
        if (ws == null) return;
        try {
            ReviewCriteria[] list = workspace.reviewCriteria(ws);
            Json arr = Json.newArray();
            for (int i = 0; i < list.length; i++) arr.add(criteriaToJson(list[i]));
            Json scopes = Json.newArray();
            scopes.add(Json.ofString(ReviewCriteria.ALL));
            Department[] deps = ws.getData().getDepartments();
            for (int i = 0; i < ws.getData().getDepartmentCount(); i++) scopes.add(Json.ofString(deps[i].getName()));
            Json res = Json.newObject();
            res.put("ok", Json.ofBool(true));
            res.put("criteria", arr);
            res.put("scopes", scopes);
            res.put("canEdit", Json.ofBool(ws.canManage(user)));
            sendJson(exchange, 200, res);
        } catch (Exception e) {
            sendException(exchange, e);
        }
    }

    /** POST /api/criteria/draft?ws= {username, scope, references, lang}: AI-inferred criteria (managers, not saved). */
    private void handleCriteriaDraft(HttpExchange exchange) throws IOException {
        Json body = readJsonBody(exchange);
        try {
            User user = viewUser(exchange);
            Workspace ws = requestWorkspace(exchange, user, body);
            String[] r = workspace.draftReviewCriteria(user, ws, body.getString("scope"), body.getString("references"),
                    body.getString("lang"));
            Json res = Json.newObject();
            res.put("ok", Json.ofBool(true));
            res.put("scope", r[0]);
            res.put("criteria", r[1]);
            res.put("aiSource", r[2]);
            if (r[3] != null) res.put("fallbackMessage", r[3]);
            sendJson(exchange, 200, res);
        } catch (Exception e) {
            sendException(exchange, e);
        }
    }

    /** POST /api/criteria?ws= {username, scope, references, criteria, source}: save (empty criteria = remove). */
    private void handleCriteriaSave(HttpExchange exchange) throws IOException {
        Json body = readJsonBody(exchange);
        try {
            User user = viewUser(exchange);
            Workspace ws = requestWorkspace(exchange, user, body);
            ReviewCriteria c = workspace.saveReviewCriteria(user, ws, body.getString("scope"),
                    body.getString("references"), body.getString("criteria"), body.getString("source"));
            Json res = Json.newObject();
            res.put("ok", Json.ofBool(true));
            if (c != null) res.put("saved", criteriaToJson(c));
            else res.put("removed", Json.ofBool(true));
            sendJson(exchange, 200, res);
        } catch (Exception e) {
            sendException(exchange, e);
        }
    }

    // ---------------- upcoming meetings ----------------

    /** One planned meeting as JSON (daysUntil and platform are computed in Java). */
    private Json upcomingToJson(UpcomingMeeting u) {
        Json o = Json.newObject();
        o.put("id", u.getId());
        o.put("title", u.getTitle());
        o.put("date", u.getDate());
        o.put("time", u.getTime());
        o.put("link", u.getLink());
        o.put("platform", u.getPlatform());
        o.put("participants", u.getParticipants());
        o.put("agenda", u.getAgenda());
        o.put("createdBy", u.getCreatedBy());
        o.put("daysUntil", u.getDaysUntil());
        return o;
    }

    /** GET /api/upcoming?username=&ws= : planned meetings from today on, soonest first. */
    private void handleUpcomingList(HttpExchange exchange) throws IOException {
        try {
            User user = viewUser(exchange);
            Workspace ws = requestWorkspace(exchange, user, null);
            UpcomingMeeting[] list = workspace.upcomingMeetings(ws);
            Json arr = Json.newArray();
            for (int i = 0; i < list.length; i++) arr.add(upcomingToJson(list[i]));
            Json res = Json.newObject();
            res.put("upcoming", arr);
            res.put("canPlan", Json.ofBool(ws.canManage(user)));
            sendJson(exchange, 200, res);
        } catch (Exception e) {
            sendException(exchange, e);
        }
    }

    /** POST /api/upcoming {username, ws, title, date, time, link, participants, agenda} (managers). */
    private void handleUpcomingPlan(HttpExchange exchange) throws IOException {
        Json body = readJsonBody(exchange);
        try {
            User user = viewUser(exchange);
            Workspace ws = requestWorkspace(exchange, user, body);
            UpcomingMeeting u = workspace.planMeeting(user, ws, body.getString("title"), body.getString("date"),
                    body.getString("time"), body.getString("link"), body.getString("participants"),
                    body.getString("agenda"));
            Json res = Json.newObject();
            res.put("ok", Json.ofBool(true));
            res.put("upcoming", upcomingToJson(u));
            sendJson(exchange, 200, res);
        } catch (Exception e) {
            sendException(exchange, e);
        }
    }

    /** DELETE /api/upcoming?username=&ws=&id=U-n (managers). */
    private void handleUpcomingCancel(HttpExchange exchange) throws IOException {
        try {
            User user = viewUser(exchange);
            Workspace ws = requestWorkspace(exchange, user, null);
            workspace.cancelPlannedMeeting(user, ws, queryParam(exchange, "id"));
            Json res = Json.newObject();
            res.put("ok", Json.ofBool(true));
            sendJson(exchange, 200, res);
        } catch (Exception e) {
            sendException(exchange, e);
        }
    }

    // ---------------- planning tools ----------------

    /** POST /api/upcoming/agenda {username, ws, id, lang}: an agenda draft for a planned meeting (managers). */
    private void handleAgendaDraft(HttpExchange exchange) throws IOException {
        Json body = readJsonBody(exchange);
        try {
            User user = viewUser(exchange);
            Workspace ws = requestWorkspace(exchange, user, body);
            String[] r = workspace.draftAgenda(user, ws, body.getString("id"), body.getString("lang"));
            Json res = Json.newObject();
            res.put("ok", Json.ofBool(true));
            res.put("agenda", r[0]);
            res.put("aiSource", r[1]);
            if (r[2] != null) res.put("fallbackMessage", r[2]);
            sendJson(exchange, 200, res);
        } catch (Exception e) {
            sendException(exchange, e);
        }
    }

    /** POST /api/upcoming/agenda/save {username, ws, id, agenda} (managers). */
    private void handleAgendaSave(HttpExchange exchange) throws IOException {
        Json body = readJsonBody(exchange);
        try {
            User user = viewUser(exchange);
            Workspace ws = requestWorkspace(exchange, user, body);
            UpcomingMeeting u = workspace.saveAgenda(user, ws, body.getString("id"), body.getString("agenda"));
            Json res = Json.newObject();
            res.put("ok", Json.ofBool(true));
            res.put("upcoming", upcomingToJson(u));
            sendJson(exchange, 200, res);
        } catch (Exception e) {
            sendException(exchange, e);
        }
    }

    /** POST /api/report/weekly {username, ws, lang}: the last 7 days, also saved to reports/. */
    private void handleWeeklyReport(HttpExchange exchange) throws IOException {
        Json body = readJsonBody(exchange);
        try {
            User user = viewUser(exchange);
            Workspace ws = requestWorkspace(exchange, user, body);
            String[] r = workspace.weeklyReport(user, ws, body == null ? null : body.getString("lang"));
            Json res = Json.newObject();
            res.put("ok", Json.ofBool(true));
            res.put("text", r[0]);
            res.put("aiSource", r[1]);
            if (r[2] != null) res.put("fallbackMessage", r[2]);
            res.put("path", r[3]);
            sendJson(exchange, 200, res);
        } catch (Exception e) {
            sendException(exchange, e);
        }
    }

    /** GET /api/calendar.ics?username=&ws=&tasks=all|mine|none&lang= : an iCalendar download. */
    private void handleCalendar(HttpExchange exchange) throws IOException {
        try {
            User user = viewUser(exchange);
            Workspace ws = requestWorkspace(exchange, user, null);
            String ics = workspace.calendar(user, ws, queryParam(exchange, "tasks"), queryParam(exchange, "lang"));
            byte[] bytes = ics.getBytes(StandardCharsets.UTF_8);
            sendCorsHeaders(exchange);
            exchange.getResponseHeaders().set("Content-Type", "text/calendar; charset=utf-8");
            exchange.getResponseHeaders().set("Content-Disposition", "attachment; filename=\"minitai-calendar.ics\"");
            exchange.sendResponseHeaders(200, bytes.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(bytes);
            }
        } catch (Exception e) {
            sendException(exchange, e);
        }
    }

    // ---------------- demo meeting history ----------------

    /** POST /api/demo/load?username=&ws= : adds the preset demo meetings (managers only). */
    private void handleDemoLoad(HttpExchange exchange) throws IOException {
        try {
            User user = viewUser(exchange);
            Workspace ws = requestWorkspace(exchange, user, null);
            int[] r = workspace.loadDemoHistory(user, ws);
            Json res = Json.newObject();
            res.put("ok", Json.ofBool(true));
            res.put("meetings", r[0]);
            res.put("tasks", r[1]);
            res.put("alreadyThere", r[2]);
            res.put("skippedFull", r[3]);
            sendJson(exchange, 200, res);
        } catch (Exception e) {
            sendException(exchange, e);
        }
    }

    // ---------------- Lambtae, the in-app assistant ----------------

    /** GET: the person's own chat with Lambtae here, plus who they are to it. */
    private void handleAssistantHistory(HttpExchange exchange) throws IOException {
        try {
            User user = viewUser(exchange);
            Workspace ws = requestWorkspace(exchange, user, null);
            ChatTurn[] turns = workspace.assistantHistory(user, ws);
            Json arr = Json.newArray();
            for (int i = 0; i < turns.length; i++) {
                Json o = Json.newObject();
                o.put("role", turns[i].isFromUser() ? "user" : "assistant");
                o.put("text", turns[i].getText());
                o.put("at", turns[i].getTimestamp());
                o.put("method", turns[i].getMethod());
                Json links = Json.newArray();
                String[] parts = turns[i].getLinks().isEmpty() ? new String[0] : turns[i].getLinks().split(",");
                for (int k = 0; k < parts.length; k++) links.add(Json.ofString(parts[k]));
                o.put("links", links);
                arr.add(o);
            }
            Json res = Json.newObject();
            res.put("ok", Json.ofBool(true));
            res.put("name", AssistantAgent.NAME);
            res.put("messages", arr);
            res.put("saved", Json.ofBool(!user.isGuest()));
            res.put("canEdit", Json.ofBool(ws.canEdit(user)));
            res.put("canManage", Json.ofBool(ws.canManage(user)));
            res.put("hasChannel", Json.ofBool(ws.hasChannel()));
            sendJson(exchange, 200, res);
        } catch (Exception e) {
            sendException(exchange, e);
        }
    }

    /** POST body: {username, message, page, quote, section, lang} -> Lambtae's reply. */
    private void handleAssistantAsk(HttpExchange exchange) throws IOException {
        Json body = readJsonBody(exchange);
        try {
            User user = viewUser(exchange);
            Workspace ws = requestWorkspace(exchange, user, body);
            AssistantReply r = workspace.askAssistant(user, ws, body.getString("message"), body.getString("page"),
                    body.getString("quote"), body.getString("section"), body.getString("lang"));
            sendJson(exchange, 200, assistantReplyToJson(r));
        } catch (Exception e) {
            sendException(exchange, e);
        }
    }

    /** DELETE: clears the person's chat with Lambtae in this workspace. */
    private void handleAssistantClear(HttpExchange exchange) throws IOException {
        try {
            User user = viewUser(exchange);
            Workspace ws = requestWorkspace(exchange, user, null);
            Json res = Json.newObject();
            res.put("ok", Json.ofBool(true));
            res.put("removed", workspace.clearAssistant(user, ws));
            sendJson(exchange, 200, res);
        } catch (Exception e) {
            sendException(exchange, e);
        }
    }

    /** POST body: {username, type, taskId, person, value, when, lang}: runs a confirmed action (checked again in Java). */
    private void handleAssistantAct(HttpExchange exchange) throws IOException {
        Json body = readJsonBody(exchange);
        try {
            User user = viewUser(exchange);
            Workspace ws = requestWorkspace(exchange, user, body);
            Task t = workspace.runAssistantAction(user, ws, body.getString("type"), body.getString("taskId"),
                    body.getString("person"), body.getString("value"), body.getString("when"), body.getString("lang"));
            Json res;
            if (t != null) {
                res = taskToJson(t, ws);
            } else {                       // a planned meeting has no task
                res = Json.newObject();
                res.put("ok", Json.ofBool(true));
            }
            res.put("action", body.getString("type"));
            sendJson(exchange, 200, res);
        } catch (Exception e) {
            sendException(exchange, e);
        }
    }

    private static Json assistantReplyToJson(AssistantReply r) {
        Json res = Json.newObject();
        res.put("ok", Json.ofBool(true));
        res.put("role", "assistant");
        res.put("text", r.getText());
        res.put("method", r.getMethod());
        res.put("model", r.getModel());
        if (!r.getIntent().isEmpty()) res.put("intent", r.getIntent());
        if (!r.getFallbackMessage().isEmpty()) res.put("fallbackMessage", r.getFallbackMessage());
        Json links = Json.newArray();
        for (int i = 0; i < r.getLinkCount(); i++) links.add(Json.ofString(r.getLink(i)));
        res.put("links", links);
        Json actions = Json.newArray();
        for (int i = 0; i < r.getActionCount(); i++) {
            Json a = Json.newObject();
            a.put("type", r.getActionType(i));
            a.put("taskId", r.getActionTask(i));
            a.put("taskTitle", r.getActionTaskTitle(i));
            a.put("person", r.getActionPerson(i));
            a.put("personName", r.getActionPersonName(i));
            a.put("meetingId", r.getActionMeeting(i));
            a.put("meetingTitle", r.getActionMeetingTitle(i));
            a.put("value", r.getActionValue(i));
            a.put("before", r.getActionBefore(i));
            a.put("when", r.getActionWhen(i));
            actions.add(a);
        }
        res.put("actions", actions);
        Json cites = Json.newArray();
        for (int i = 0; i < r.getCiteCount(); i++) {
            Json c = Json.newObject();
            c.put("id", r.getCite(i));
            c.put("title", r.getCiteTitle(i));
            cites.add(c);
        }
        res.put("cites", cites);
        // exact transcript lines behind a meeting answer (copied from meetings.txt, not written by the AI)
        Json quotes = Json.newArray();
        for (int i = 0; i < r.getQuoteCount(); i++) {
            minitai.model.TranscriptQuote q = r.getQuote(i);
            Json o = Json.newObject();
            o.put("meetingId", q.getMeetingId());
            o.put("meetingTitle", q.getMeetingTitle());
            o.put("line", q.getLineNo());
            o.put("speaker", q.getSpeaker());
            o.put("text", q.getText());
            quotes.add(o);
        }
        res.put("quotes", quotes);
        return res;
    }

    // ---------------- POST /api/login ----------------

    private void handleLogin(HttpExchange exchange) throws IOException {
        Json body = readJsonBody(exchange);
        try {
            User user = workspace.login(body == null ? null : body.getString("username"),
                    body == null ? null : body.getString("password"));
            exchange.getResponseHeaders().set("Cache-Control", "no-store");
            sendSession(exchange, 200, user);
        } catch (Exception e) {
            sendException(exchange, e);
        }
    }

    private void handleAccountUpdate(HttpExchange exchange, boolean photo) throws IOException {
        String contentType = exchange.getRequestHeaders().getFirst("Content-Type");
        if (contentType == null || !contentType.split(";", 2)[0].trim().equalsIgnoreCase("application/json")) {
            trySendError(exchange, 415, "InvalidRequest", "Send account changes as JSON.");
            return;
        }
        int limit = photo ? 82_000 : 8_192;
        Json body;
        try (InputStream input = exchange.getRequestBody()) {
            byte[] bytes = input.readNBytes(limit + 1);
            if (bytes.length > limit) {
                trySendError(exchange, 413, "InvalidRequest", "The account update is too large.");
                return;
            }
            body = Json.parse(new String(bytes, StandardCharsets.UTF_8));
        }
        if (body == null || !body.isObject()) {
            trySendError(exchange, 400, "InvalidRequest", "The account update is invalid.");
            return;
        }
        User user = viewUser(exchange);
        Json currentPassword = body.get("currentPassword");
        if (currentPassword == null || !currentPassword.isString()) {
            trySendError(exchange, 401, new InvalidCredentialsException());
            return;
        }
        Json value = body.get(photo ? "profilePhoto" : "newPassword");
        String change = value != null && value.isString() ? value.asString() : null;
        try {
            if (photo) workspace.changeProfilePhoto(user.getUsername(), currentPassword.asString(), change);
            else {
                workspace.changePassword(user.getUsername(), currentPassword.asString(), change);
                sessions.revokeOtherSessions(user, bearer(exchange));
            }
            sendJson(exchange, 200, Json.newObject().put("ok", Json.ofBool(true)));
        } catch (InvalidCredentialsException e) {
            trySendError(exchange, 401, e);
        } catch (Exception e) {
            sendException(exchange, e);
        }
    }

    // ---------------- POST /api/register ----------------

    private void handleRegister(HttpExchange exchange) throws IOException {
        Json body = readJsonBody(exchange);
        try {
            User user = workspace.register(
                    body == null ? null : body.getString("username"),
                    body == null ? null : body.getString("password"),
                    body == null ? null : body.getString("fullName"),
                    body == null ? null : body.getString("role"));
            sendSession(exchange, 201, user);
        } catch (Exception e) {
            sendException(exchange, e);
        }
    }

    /** Account fields the GUI keeps for the session (never the password). */
    private Json userToJson(User user) {
        Json res = Json.newObject();
        res.put("ok", Json.ofBool(true));
        res.put("username", user.getUsername());
        res.put("fullName", user.getFullName());
        if (!user.getProfilePhoto().isEmpty()) res.put("profilePhoto", user.getProfilePhoto());
        res.put("role", user.getRole());
        res.put("canManageMeetings", Json.ofBool(user.canManageMeetings()));
        res.put("canCreateTeams", Json.ofBool(user.canCreateTeams()));
        Workspace ws = workspace.defaultWorkspaceFor(user);
        res.put("defaultWorkspace", ws == null ? "" : ws.getWorkspaceId());
        if (ws != null) res.put("workspace", workspaceToJson(user, ws));
        // Personal always exists, so defaultWorkspaceFor never returns null: ask about companies directly.
        res.put("hasCompany", Json.ofBool(workspace.hasCompany(user)));
        return res;
    }

    // ---------------- GET /api/status ----------------

    /** Send the built-in capture sample to users who can create meetings here. */
    private void handleCaptureSample(HttpExchange exchange) throws IOException {
        User user = viewUser(exchange);
        Workspace ws = viewWorkspace(exchange, user);
        if (ws == null) return;
        if (!ws.canManage(user)) {
            sendException(exchange, new UnauthorizedActionException("Meeting capture is unavailable in this workspace."));
            return;
        }
        try (java.io.BufferedReader input = minitai.storage.TextFiles.read(java.nio.file.Path.of("demo", "capture_sample.txt"))) {
            Json response = Json.newObject();
            response.put("title", input.readLine());
            StringBuilder transcript = new StringBuilder();
            String line;
            while ((line = input.readLine()) != null) {
                if (transcript.length() > 0) transcript.append('\n');
                transcript.append(line);
            }
            response.put("transcript", transcript.toString());
            sendJson(exchange, 200, response);
        } catch (IOException e) {
            sendException(exchange, e);
        }
    }

    /** AI availability for the GUI's status pill. */
    private void handleStatus(HttpExchange exchange) throws IOException {
        Json res = Json.newObject();
        res.put("ok", Json.ofBool(true));
        res.put("app", "MinitAI"); // lets the Chrome extension recognise this server on any localhost port
        res.put("aiLive", Json.ofBool(aiHelper.isConfigured()));
        res.put("model", aiHelper.getModel());
        res.put("asrEngine", aiHelper.getAsrModel());
        res.put("message", aiHelper.isConfigured()
                ? "ILMU AI connected"
                : "ILMU AI unavailable: no API key configured. Offline fallback is active.");
        sendJson(exchange, 200, res);
    }

    // ---------------- GET /api/dashboard ----------------

    private void handleDashboard(HttpExchange exchange) throws IOException {
        User user = viewUser(exchange);
        Workspace ws = viewWorkspace(exchange, user); // guest = sample data
        if (ws == null) return;
        FileManager data = ws.getData();
        data.rebuildDepartmentTasks();
        Json res = Json.newObject();

        Json departments = Json.newArray();
        for (int d = 0; d < data.getDepartmentCount(); d++) {
            Department dept = data.getDepartments()[d];
            if (!ws.canSeeDepartment(user, dept.getRoutingKey())) continue; // other departments stay hidden
            Json deptObj = Json.newObject();
            deptObj.put("name", dept.getName());
            deptObj.put("routingKey", dept.getRoutingKey());
            deptObj.put("capacity", Department.CAPACITY);
            deptObj.put("taskCount", dept.getTaskCount());
            deptObj.put("pendingCount", dept.getPendingCount());
            Json taskArr = Json.newArray();
            for (int i = 0; i < dept.getTaskCount(); i++) {
                taskArr.add(taskToJson(dept.getTasks()[i], ws, user));
            }
            deptObj.put("canLead", Json.ofBool(ws.canLeadDepartment(user, dept.getRoutingKey())));
            deptObj.put("tasks", taskArr);
            departments.add(deptObj);
        }
        res.put("departments", departments);

        Json meetings = Json.newArray();
        for (int i = 0; i < data.getMeetingCount(); i++) {
            meetings.add(meetingToJson(WorkspaceService.visibleMeeting(user, ws, data.getMeetings()[i])));
        }
        res.put("meetings", meetings);
        res.put("stats", dashboardStats(user, ws));
        // "Today's focus": overdue, due today and due this week, most urgent first (sorted in Java).
        Json focus = Json.newArray();
        Task[] allOpen = data.getOpenTasksByDueDate();
        Task[] open = WorkspaceService.visibleTasks(user, ws, allOpen, allOpen.length);
        for (int i = 0; i < open.length; i++) {
            if ("LATER".equals(open[i].getDueBucket())) break; // sorted, so the rest are later too
            focus.add(taskToJson(open[i], ws, user));
        }
        res.put("focus", focus);
        // "Assigned to you": open tasks owned by this user, most urgent first
        Json mine = Json.newArray();
        Task[] myTasks = workspace.myOpenTasks(user, ws);
        Json returned = Json.newArray();
        Json actionable = Json.newArray();
        Json waiting = Json.newArray();
        for (Task task : myTasks) {
            Json row = taskToJson(task, ws, user);
            mine.add(row);
            String status = row.getString("reviewStatus");
            if (Submission.RETURNED.equals(status) || Submission.AI_RETURNED.equals(status)) returned.add(row);
            else if (Submission.WAITING_REVIEW.equals(status) || Submission.AI_CHECKING.equals(status)) waiting.add(row);
            else actionable.add(row);
        }
        res.put("mine", mine);
        res.put("returnedWork", returned);
        res.put("actionableWork", actionable);
        res.put("waitingWork", waiting);
        if (ws instanceof TeamWorkspace && ws.canManage(user)) {
            try {
                res.put("pendingReviews", workspace.reviewQueue(user, ws).length);
            } catch (UnauthorizedActionException e) {
                sendException(exchange, e);
                return;
            }
        }
        // "What to do next": worked out in Java from the live data, shown as links
        Json next = Json.newArray();
        minitai.model.NextStep[] steps = workspace.nextSteps(user, ws);
        for (int i = 0; i < steps.length; i++) {
            Json s = Json.newObject();
            s.put("kind", steps[i].getKind());
            s.put("count", steps[i].getCount());
            s.put("taskId", steps[i].getTaskId());
            s.put("title", steps[i].getTitle());
            s.put("names", steps[i].getNames());
            next.add(s);
        }
        res.put("nextSteps", next);
        res.put("today", Task.today().toString());
        res.put("sampleData", Json.ofBool(data.isReadOnly()));
        res.put("workspace", workspaceToJson(user, ws));
        res.put("aiSource", aiService.isLiveConfigured() ? IlmuAiService.SOURCE_LIVE : IlmuAiService.SOURCE_OFFLINE);
        sendJson(exchange, 200, res);
    }

    /**
     * KPI numbers for the dashboard, counted here in Java with loops:
     * meetings, active/completed tasks, high-priority alerts (pending URGENT
     * tasks or pending tasks due within 2 days) and full departments.
     */
    private Json dashboardStats(User user, Workspace ws) {
        FileManager data = ws.getData();
        int active = 0;
        int completed = 0;
        int alerts = 0;
        int overdue = 0;
        int dueToday = 0;
        int dueThisWeek = 0;
        for (int i = 0; i < data.getTaskCount(); i++) {
            Task t = data.getTasks()[i];
            if (!WorkspaceService.canSeeTask(user, ws, t)) continue;
            if (t.isCompleted()) {
                completed++;
            } else {
                active++;
                // real dates now: overdue / due within 2 days / urgent type
                if ("URGENT".equals(t.getTaskType()) || t.getDaysLeft() <= 2) alerts++;
                String bucket = t.getDueBucket();
                if ("OVERDUE".equals(bucket)) overdue++;
                else if ("TODAY".equals(bucket)) dueToday++;
                else if ("THIS_WEEK".equals(bucket)) dueThisWeek++;
            }
        }
        int full = 0;
        for (int d = 0; d < data.getDepartmentCount(); d++) {
            Department dept = data.getDepartments()[d];
            if (dept.isFull() && ws.canSeeDepartment(user, dept.getRoutingKey())) full++;
        }
        Json stats = Json.newObject();
        stats.put("meetings", data.getMeetingCount());
        stats.put("activeTasks", active);
        stats.put("completedTasks", completed);
        stats.put("alerts", alerts);
        stats.put("fullDepartments", full);
        stats.put("overdue", overdue);
        stats.put("dueToday", dueToday);
        stats.put("dueThisWeek", dueThisWeek);
        return stats;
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
        o.put("dueDate", t.getDueDate());                   // real calendar date (yyyy-MM-dd)
        o.put("completedDate", t.getCompletedDate());
        o.put("daysLeft", t.getDaysLeft());                 // negative = overdue
        o.put("dueBucket", t.getDueBucket());               // OVERDUE / TODAY / THIS_WEEK / LATER / DONE
        return o;
    }

    /**
     * Task fields plus what this person may do with it (decided in Java):
     * canLead = may assign / edit / delete / review it (management, or the
     * supervisor of its department); isMine = they own it and may hand in work.
     */
    private Json taskToJson(Task t, Workspace ws, User user) {
        Json o = taskToJson(t, ws);
        o.put("canLead", Json.ofBool(user != null && WorkspaceService.canLeadTask(user, ws, t)));
        o.put("isMine", Json.ofBool(user != null && t.isAssignedTo(user.getUsername())));
        return o;
    }

    /** Task fields plus its owner's name and how many comments it has in its workspace. */
    private Json taskToJson(Task t, Workspace ws) {
        Json o = taskToJson(t);
        o.put("assignee", t.getAssignee());
        o.put("assigneeName", workspace.displayNameIn(ws, t.getAssignee()));
        o.put("departmentKey", WorkspaceService.departmentKeyOf(ws, t));
        o.put("commentCount", ws.getData().countCommentsFor(t.getTaskId()));
        Submission latest = ws.getData().latestSubmissionFor(t.getTaskId());
        o.put("reviewStatus", latest == null ? "" : latest.getStatus()); // "" = nothing handed in yet
        return o;
    }

    private Json meetingToJson(Meeting m) {
        Json o = Json.newObject();
        o.put("meetingId", m.getMeetingId());
        o.put("title", m.getTitle());
        o.put("date", m.getDate());
        o.put("rawTranscript", m.getRawTranscript());
        // numbered the same way as the "[M-n #k]" evidence lines of Ask MinitAI
        Json lines = Json.newArray();
        String[] tl = minitai.service.MeetingAssistant.transcriptLines(m.getRawTranscript());
        for (int i = 0; i < tl.length; i++) lines.add(Json.ofString(tl[i]));
        o.put("transcriptLines", lines);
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
        User user = viewUser(exchange);
        Workspace ws = viewWorkspace(exchange, user);
        if (ws == null) return;
        FileManager data = ws.getData();
        Json res = Json.newObject();
        res.put("ok", Json.ofBool(true));
        Json meetings = Json.newArray();
        // Optional ?q= keyword: linear search over meetings, newest first.
        Meeting[] found = workspace.searchMeetings(user, ws, queryParam(exchange, "q"));
        for (int i = 0; i < found.length; i++) {
            Meeting m = found[i];
            Json mo = meetingToJson(m);
            Json taskArr = Json.newArray();
            for (int j = 0; j < data.getTaskCount(); j++) {
                Task tj = data.getTasks()[j];
                if (tj.getMeetingId().equals(m.getMeetingId()) && WorkspaceService.canSeeTask(user, ws, tj)) {
                    taskArr.add(taskToJson(tj, ws, user));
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
        Workspace ws = viewWorkspace(exchange, viewUser(exchange));
        if (ws == null) return;
        FileManager data = ws.getData();
        data.rebuildDepartmentTasks();
        Json res = Json.newObject();
        res.put("ok", Json.ofBool(true));
        Json arr = Json.newArray();
        for (int d = 0; d < data.getDepartmentCount(); d++) {
            Department dept = data.getDepartments()[d];
            Json o = Json.newObject();
            o.put("routingKey", dept.getRoutingKey());
            o.put("name", dept.getName());
            o.put("capacity", Department.CAPACITY);
            o.put("taskCount", dept.getTaskCount());
            o.put("pendingCount", dept.getPendingCount());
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
                    "routingKey is required (the department's key from GET /api/departments).");
            return;
        }

        try {
            User user = viewUser(exchange);
            Department renamed = workspace.renameDepartment(user, requestWorkspace(exchange, user, body),
                    routingKey.trim(), newName);
            System.out.println("[DEPT] renamed '" + routingKey.trim() + "' -> '" + renamed.getName() + "'");
            Json res = Json.newObject();
            res.put("ok", Json.ofBool(true));
            res.put("routingKey", renamed.getRoutingKey());
            res.put("name", renamed.getName());
            sendJson(exchange, 200, res);
        } catch (minitai.exception.DepartmentNotFoundException e) {
            trySendError(exchange, 404, e);
        } catch (Exception e) {
            sendException(exchange, e);
        }
    }

    // ---------------- POST /api/departments/add and /remove ----------------

    /** Body: {username, name}. Adds a department (management). */
    private void handleAddDepartment(HttpExchange exchange) throws IOException {
        Json body = readJsonBody(exchange);
        try {
            User user = viewUser(exchange);
            Department added = workspace.addDepartment(user, requestWorkspace(exchange, user, body),
                    body == null ? null : body.getString("name"));
            Json res = Json.newObject();
            res.put("ok", Json.ofBool(true));
            res.put("routingKey", added.getRoutingKey());
            res.put("name", added.getName());
            sendJson(exchange, 200, res);
        } catch (Exception e) {
            sendException(exchange, e);
        }
    }

    /** Body: {username, routingKey}. Removes an empty department (management). */
    private void handleRemoveDepartment(HttpExchange exchange) throws IOException {
        Json body = readJsonBody(exchange);
        try {
            User user = viewUser(exchange);
            Department removed = workspace.removeDepartment(user, requestWorkspace(exchange, user, body),
                    body == null ? null : body.getString("routingKey"));
            Json res = Json.newObject();
            res.put("ok", Json.ofBool(true));
            res.put("routingKey", removed.getRoutingKey());
            res.put("name", removed.getName());
            sendJson(exchange, 200, res);
        } catch (minitai.exception.DepartmentNotFoundException e) {
            trySendError(exchange, 404, e);
        } catch (Exception e) {
            sendException(exchange, e);
        }
    }

    // ---------------- POST /api/ai/analyze ----------------

    /**
     * Body: {username, transcript, title, minutesLanguage?, participants?}.
     * Runs the AI feature through WorkspaceService (Meeting Host only). When
     * ILMU AI is unavailable the reply carries a fallbackMessage for the GUI.
     */
    private void handleAnalyze(HttpExchange exchange) throws IOException {
        Json body = readJsonBody(exchange);
        String transcript = body == null ? null : body.getString("transcript");
        String title = body == null ? null : body.getString("title");

        // Optional minutes language ("en" | "ms" | "zh"): formal BM or Simplified Chinese minutes.
        String minutesLanguage = body == null ? null : body.getString("minutesLanguage");
        if (!"ms".equals(minutesLanguage) && !"zh".equals(minutesLanguage)) minutesLanguage = "en";

        // Optional participant list: lets the AI attribute "Name: ..." lines to speakers.
        String[] participants = parseParticipants(body == null ? null : body.get("participants"));
        // nobody typed the attendees: take them from the speaker labels ("Amir: ...")
        if (participants.length == 0) participants = minitai.service.SpeakerNameDetector.labelledSpeakers(transcript, 12);

        AnalyzeResult result;
        Workspace ws;
        try {
            User user = viewUser(exchange);
            ws = requestWorkspace(exchange, user, body);
            result = workspace.analyze(user, ws, transcript, title, participants, minutesLanguage);
        } catch (Exception e) {
            sendException(exchange, e);
            return;
        }
        Json res = Json.newObject();
        res.put("aiSource", result.getAiSource());
        res.put("formalMinutes", result.getFormalMinutes());
        res.put("minutesLanguage", minutesLanguage);
        if (result.getFallbackMessage() != null) {
            res.put("fallbackMessage", result.getFallbackMessage());
        }
        // Keywords the AI deems important — the review GUI highlights them.
        Json keywords = Json.newArray();
        String[] kws = result.getKeywords();
        for (int i = 0; i < kws.length; i++) {
            keywords.add(Json.ofString(kws[i]));
        }
        res.put("keywords", keywords);
        Json tasks = Json.newArray();
        for (int i = 0; i < result.getTaskCount(); i++) {
            Task task = result.getTasks()[i];
            Json draft = taskToJson(task, ws);
            minitai.model.TranscriptQuote source = result.getTaskSource(i);
            if (source != null) {
                draft.put("evidence", source.getText());
                draft.put("evidenceLine", source.getLineNo());
            }
            draft.put("ownerNeedsReview", Json.ofBool(task.getAssignee().isEmpty()));
            draft.put("dateNeedsReview", Json.ofBool(task.getDueDate().isEmpty()));
            tasks.add(draft);
        }
        Json attendees = Json.newArray();
        for (int p = 0; p < participants.length; p++) attendees.add(Json.ofString(participants[p]));
        res.put("participants", attendees);
        res.put("tasks", tasks);
        // Earlier open tasks this meeting reports as finished (reviewer confirms on commit).
        Json followUps = Json.newArray();
        for (int i = 0; i < result.getFollowUpCount(); i++) {
            Task earlier = ws.getData().findTask(result.getFollowUpIds()[i]);
            if (earlier == null) continue;
            Json f = taskToJson(earlier);
            f.put("evidence", result.getFollowUpEvidence()[i] == null ? "" : result.getFollowUpEvidence()[i]);
            followUps.add(f);
        }
        res.put("followUps", followUps);
        sendJson(exchange, 200, res);
    }

    // ---------------- POST /api/ask ----------------

    /**
     * Body: {username, question, lang?}. "Ask MinitAI": Java finds the matching
     * meetings/tasks, AIHelper.ask() answers from them with [id] citations.
     * Guests ask about the sample data. Falls back to a record list offline.
     */
    private void handleAsk(HttpExchange exchange) throws IOException {
        Json body = readJsonBody(exchange);
        try {
            User user = viewUser(exchange);
            AskResult result = workspace.ask(user, requestWorkspace(exchange, user, body),
                    body == null ? null : body.getString("question"),
                    body == null ? null : body.getString("lang")); // answer in the screen's language
            Json res = Json.newObject();
            res.put("ok", Json.ofBool(true));
            res.put("question", result.getQuestion());
            res.put("answer", result.getAnswer());
            res.put("aiSource", result.getAiSource());
            if (result.getFallbackMessage() != null) res.put("fallbackMessage", result.getFallbackMessage());
            Json sources = Json.newArray();
            for (int i = 0; i < result.getSourceCount(); i++) {
                Json s = Json.newObject();
                s.put("id", result.getSourceId(i));
                s.put("title", result.getSourceTitle(i));
                s.put("kind", result.getSourceKind(i));
                s.put("cited", Json.ofBool(result.isSourceCited(i)));
                sources.add(s);
            }
            res.put("sources", sources);
            // exact transcript lines behind the answer (copied from meetings.txt, not written by the AI)
            Json quotes = Json.newArray();
            for (int i = 0; i < result.getQuoteCount(); i++) {
                minitai.model.TranscriptQuote q = result.getQuote(i);
                Json o = Json.newObject();
                o.put("ref", q.getRef());
                o.put("meetingId", q.getMeetingId());
                o.put("meetingTitle", q.getMeetingTitle());
                o.put("line", q.getLineNo());
                o.put("speaker", q.getSpeaker());
                o.put("text", q.getText());
                o.put("cited", Json.ofBool(q.isCited()));
                quotes.add(o);
            }
            res.put("quotes", quotes);
            sendJson(exchange, 200, res);
        } catch (Exception e) {
            sendException(exchange, e);
        }
    }

    // ---------------- GET /api/tasks/open?username= ----------------

    /** Open tasks, most urgent first - the transcribe page shows them as the follow-up agenda. */
    private void handleOpenTasks(HttpExchange exchange) throws IOException {
        try {
            User user = viewUser(exchange);
            Workspace ws = workspace.workspaceFor(user, queryParam(exchange, "ws"));
            Task[] all = workspace.openTasksFor(ws);
            Task[] open = WorkspaceService.visibleTasks(user, ws, all, all.length);
            Json res = Json.newObject();
            res.put("ok", Json.ofBool(true));
            Json arr = Json.newArray();
            for (int i = 0; i < open.length; i++) arr.add(taskToJson(open[i]));
            res.put("tasks", arr);
            sendJson(exchange, 200, res);
        } catch (Exception e) {
            sendException(exchange, e);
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

    /**
     * Body: {username, title, date, transcript, formalMinutes, participants, tasks:[...]}.
     * Converts the reviewed task rows into Task objects and lets
     * WorkspaceService check every business rule before saving.
     */
    private void handleCommit(HttpExchange exchange) throws IOException {
        Json body = readJsonBody(exchange);
        if (body == null) {
            trySendError(exchange, 400, "InvalidMeetingException", "Request body must be valid JSON.");
            return;
        }
        // Attendee list edited on the review screen — stored semicolon-separated.
        String[] participants = parseParticipants(body.get("participants"));
        StringBuilder attendeeLine = new StringBuilder();
        for (int i = 0; i < participants.length; i++) {
            if (i > 0) attendeeLine.append(';');
            attendeeLine.append(participants[i]);
        }

        Json tasksArr = body.get("tasks");
        int draftCount = tasksArr == null || !tasksArr.isArray() ? 0 : tasksArr.length();
        Task[] drafts = new Task[draftCount];
        for (int i = 0; i < draftCount; i++) {
            Json t = tasksArr.get(i);
            if (t == null || !t.isObject()) continue;
            drafts[i] = Task.fromType(IlmuAiService.normalizeType(t.getString("taskType")), "DRAFT-" + (i + 1),
                    safe(t.getString("title")), safe(t.getString("description")),
                    safe(t.getString("department")), null, t.getInt("deadlineDays"), "PENDING",
                    safe(t.getString("notes")));
            drafts[i].setDueDate(t.getString("dueDate")); // optional date picked on the review screen
            drafts[i].setAssignee(t.getString("assignee")); // optional owner (username in this workspace)
        }

        // Earlier tasks the reviewer confirmed as finished in this meeting.
        Json completeArr = body.get("completeTaskIds");
        int completeCount = completeArr == null || !completeArr.isArray() ? 0 : completeArr.length();
        String[] completeIds = new String[completeCount];
        for (int i = 0; i < completeCount; i++) {
            Json id = completeArr.get(i);
            completeIds[i] = id == null || id.asString() == null ? "" : id.asString();
        }

        try {
            User user = viewUser(exchange);
            Workspace ws = requestWorkspace(exchange, user, body);
            Meeting meeting = workspace.commitMeeting(user, ws, body.getString("title"), body.getString("date"),
                    body.getString("transcript"), body.getString("formalMinutes"), attendeeLine.toString(),
                    drafts, draftCount, completeIds, completeCount, body.getString("commitKey"),
                    commitFingerprint(body));
            Task[] saved = ws.getData().getTasksForMeeting(meeting.getMeetingId());
            Json savedTasks = Json.newArray();
            for (int i = 0; i < saved.length; i++) savedTasks.add(taskToJson(saved[i], ws));

            Json res = Json.newObject();
            res.put("ok", Json.ofBool(true));
            res.put("meetingId", meeting.getMeetingId());
            res.put("workspaceId", ws.getWorkspaceId());
            res.put("committedTasks", saved.length);
            res.put("participants", participantNamesJson(participants));
            res.put("tasks", savedTasks);
            res.put("aiSource", aiService.isLiveConfigured() ? IlmuAiService.SOURCE_LIVE : IlmuAiService.SOURCE_OFFLINE);
            sendJson(exchange, 200, res);
        } catch (Exception e) {
            sendException(exchange, e);
        }
    }

    /** A receipt compares a retry with the original payload without storing another copy. */
    private static String commitFingerprint(Json body) throws java.security.NoSuchAlgorithmException {
        java.security.MessageDigest hash = java.security.MessageDigest.getInstance("SHA-256");
        return java.util.HexFormat.of().formatHex(hash.digest(body.serialize().getBytes(StandardCharsets.UTF_8)));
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

    // ---------------- POST /api/asr/transcribe (ILMU ASR v4.2) ----------------

    /**
     * Accepts a raw audio payload (self-contained WAV recorded in the browser)
     * as the request body with ?language=en|ms|manglish|zh and forwards it to
     * ILMU ASR through AIHelper. Optional repeated ?participants=Name query
     * params let the accuracy pipeline snap misheard names to the attendee
     * list. A client-generated ?session= id identifies one recording stream
     * so the server can strip the rolling 1s overlap the recorder prepends
     * to every chunk; POST /api/asr/session-end clears it on stop.
     * When the AI is unavailable an AIServiceException fallback message is returned.
     */
    private void handleAsrTranscribe(HttpExchange exchange) throws IOException {
        String query = exchange.getRequestURI().getRawQuery();
        String language = "en";
        String filename = "audio.wav";
        String sessionId = "";
        String[] participants = new String[0];
        if (query != null) {
            String[] pairs = query.split("&");
            String[] found = new String[12];
            int pi = 0;
            for (int i = 0; i < pairs.length; i++) {
                int eq = pairs[i].indexOf('=');
                if (eq <= 0) continue;
                String k = pairs[i].substring(0, eq);
                String v = URLDecoder.decode(pairs[i].substring(eq + 1), StandardCharsets.UTF_8);
                if ("language".equals(k)) language = v;
                else if ("filename".equals(k)) filename = v;
                else if ("session".equals(k)) sessionId = v.trim();
                else if ("participants".equals(k) && !v.trim().isEmpty()
                        && v.length() <= 60 && !v.contains("|")) {
                    if (pi < found.length) found[pi++] = v.trim();
                }
            }
            participants = new String[pi];
            for (int i = 0; i < pi; i++) participants[i] = found[i];
        }

        User user = viewUser(exchange);
        try {
            WorkspaceService.requireManager(user, requestWorkspace(exchange, user, null), "record meetings");
        } catch (Exception e) {
            sendException(exchange, e);
            return;
        }
        sessionId = scopedAsrSession(exchange, sessionId);
        byte[] audio = readAll(exchange.getRequestBody());
        System.out.println("[ASR] transcribe request: language=" + language
                + ", " + audio.length + " bytes"
                + (participants.length > 0 ? ", participants=" + participants.length : ""));
        AsrChunk chunk;
        try {
            chunk = asrService.transcribeStream(audio, language, filename, participants, sessionId);
        } catch (InvalidAudioException e) {
            trySendError(exchange, 400, e);
            return;
        } catch (AIServiceException e) {
            String message = "Live transcription is unavailable (" + e.getMessage()
                    + "). Type or upload the transcript instead - everything else keeps working.";
            AIHelper.logFallback("Speech transcription", message);
            trySendError(exchange, 503, "AIServiceException", message);
            return;
        }

        Json res = Json.newObject();
        res.put("ok", Json.ofBool(true));
        res.put("engine", asrService.getModel());
        res.put("language", language);
        res.put("durationMs", audio.length); // placeholder-size signal for the client
        res.put("text", Json.ofString(chunk.text));
        res.put("speaker", Json.ofString(chunk.speaker));
        sendJson(exchange, 200, res);
    }

    // ---------------- POST /api/asr/session-end ----------------

    private static String scopedAsrSession(HttpExchange exchange, String id) {
        if (!id.matches("[A-Za-z0-9_-]{1,80}")) return "";
        return bearer(exchange) + ":" + id;
    }

    /** Clears one recording stream's overlap-dedup state on recording stop. */
    private void handleAsrSessionEnd(HttpExchange exchange) throws IOException {
        String query = exchange.getRequestURI().getRawQuery();
        String sessionId = "";
        if (query != null) {
            String[] pairs = query.split("&");
            for (int i = 0; i < pairs.length; i++) {
                int eq = pairs[i].indexOf('=');
                if (eq <= 0) continue;
                String k = pairs[i].substring(0, eq);
                String v = URLDecoder.decode(pairs[i].substring(eq + 1), StandardCharsets.UTF_8);
                if ("session".equals(k)) sessionId = v.trim();
            }
        }
        asrService.endStream(scopedAsrSession(exchange, sessionId));
        Json res = Json.newObject();
        res.put("ok", Json.ofBool(true));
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
        langs.add(Json.ofString("zh"));
        res.put("languages", langs);
        sendJson(exchange, 200, res);
    }

    // ---------------- POST /api/tasks/toggle ----------------

    /** Body: {username, taskId}. Any logged-in role may update a task's status. */
    private void handleToggle(HttpExchange exchange) throws IOException {
        Json body = readJsonBody(exchange);
        try {
            User user = viewUser(exchange);
            String taskId = body.getString("taskId");
            if (taskId == null || taskId.trim().isEmpty()) throw new TaskNotFoundException("(blank)");
            Workspace ws = requestWorkspace(exchange, user, body);
            sendJson(exchange, 200, taskToJson(workspace.toggleTask(user, ws, taskId.trim()), ws));
        } catch (Exception e) {
            sendException(exchange, e);
        }
    }

    // ---------------- DELETE /api/tasks?taskId=...&username=... ----------------

    /** Deletes a task (Meeting Host only). */
    private void handleDeleteTask(HttpExchange exchange) throws IOException {
        String taskId = queryParam(exchange, "taskId");
        if (taskId == null) {
            Json body = readJsonBody(exchange);
            if (body != null) taskId = body.getString("taskId");
        }
        try {
            User user = viewUser(exchange);
            workspace.deleteTask(user, workspace.workspaceFor(user, queryParam(exchange, "ws")), taskId);
            Json res = Json.newObject();
            res.put("ok", Json.ofBool(true));
            res.put("deleted", taskId.trim());
            sendJson(exchange, 200, res);
        } catch (Exception e) {
            sendException(exchange, e);
        }
    }

    // ---------------- POST /api/reports/meeting, /api/reports/summary ----------------

    /** Body: {username, meetingId}. Saves reports/meeting_<id>.txt and returns its text. */
    private void handleMeetingReport(HttpExchange exchange) throws IOException {
        Json body = readJsonBody(exchange);
        try {
            User user = viewUser(exchange);
            sendReport(exchange, workspace.exportMeetingReport(user, requestWorkspace(exchange, user, body),
                    body.getString("meetingId")));
        } catch (Exception e) {
            sendException(exchange, e);
        }
    }

    /** Body: {username}. Saves reports/summary_<timestamp>.txt and returns its text. */
    private void handleSummaryReport(HttpExchange exchange) throws IOException {
        Json body = readJsonBody(exchange);
        try {
            User user = viewUser(exchange);
            sendReport(exchange, workspace.exportSummaryReport(user, requestWorkspace(exchange, user, body)));
        } catch (Exception e) {
            sendException(exchange, e);
        }
    }

    private static void sendReport(HttpExchange exchange, Report report) throws IOException {
        Json res = Json.newObject();
        res.put("ok", Json.ofBool(true));
        res.put("filePath", report.getFilePath());
        res.put("content", report.getContent());
        sendJson(exchange, 200, res);
    }

    // ---------------- workspaces: which data a request works on ----------------

    /** The authenticated caller, independently of any identity in the payload. */
    private User viewUser(HttpExchange exchange) {
        return requestUser.get();
    }

    private static String bearer(HttpExchange exchange) {
        String header = exchange.getRequestHeaders().getFirst("Authorization");
        return header != null && header.startsWith("Bearer ") ? header.substring(7) : "";
    }

    private static boolean publicRoute(String path, String method) {
        if ("POST".equals(method)) {
            return "/api/login".equals(path) || "/api/login/guest".equals(path) || "/api/register".equals(path);
        }
        return "GET".equals(method) && ("/api/status".equals(path) || "/api/asr/status".equals(path));
    }

    /** Guests can query sample data, export sample reports, and end their session. */
    private static boolean guestRoute(String path, String method) {
        if ("GET".equals(method)) return true;
        return "POST".equals(method) && ("/api/logout".equals(path) || "/api/ask".equals(path)
                || "/api/assistant".equals(path) || "/api/report/weekly".equals(path)
                || "/api/reports/meeting".equals(path) || "/api/reports/summary".equals(path)
                || "/api/asr/browser-log".equals(path) || "/api/asr/identify-text".equals(path));
    }

    private void sendSession(HttpExchange exchange, int status, User user) throws IOException {
        Json result = userToJson(user);
        result.put("sessionToken", sessions.issue(user));
        sendJson(exchange, status, result);
    }

    /**
     * The workspace a GET request reads (?ws=, default = the user's first
     * company; guests always get the sample data). Sends the error
     * and returns null when the user is not logged in or not a member.
     */
    private Workspace viewWorkspace(HttpExchange exchange, User user) throws IOException {
        try {
            if (user == null) throw new UnauthorizedActionException("Please log in first.");
            return workspace.workspaceFor(user, queryParam(exchange, "ws"));
        } catch (Exception e) {
            sendException(exchange, e);
            return null;
        }
    }

    /** The workspace a POST request changes: ?ws= or the body's "workspaceId". */
    private Workspace requestWorkspace(HttpExchange exchange, User user, Json body)
            throws UnauthorizedActionException, TeamNotFoundException {
        String id = queryParam(exchange, "ws");
        if ((id == null || id.trim().isEmpty()) && body != null) id = body.getString("workspaceId");
        return workspace.workspaceFor(user, id);
    }

    /** What the GUI needs to know about a workspace for this user (permissions come from Java). */
    private Json workspaceToJson(User user, Workspace ws) {
        Json o = Json.newObject();
        o.put("id", ws.getWorkspaceId());
        o.put("name", ws.getName());
        o.put("kind", ws.getKind());                       // PERSONAL / TEAM / SAMPLE
        o.put("role", ws.roleOf(user));                    // ADMIN / SUPERVISOR / EMPLOYEE / VIEWER
        o.put("canManage", Json.ofBool(ws.canManage(user)));        // leads work: meetings, assign, review
        o.put("canAdminister", Json.ofBool(ws.canAdminister(user))); // runs the company: members, departments
        o.put("department", ws.departmentOf(user));                  // routing key, "" = all / none
        o.put("departmentName", workspace.departmentName(ws, ws.departmentOf(user)));
        o.put("canEdit", Json.ofBool(ws.canEdit(user)));
        o.put("hasChannel", Json.ofBool(ws.hasChannel()));
        if (ws instanceof TeamWorkspace) {
            o.put("memberCount", ((TeamWorkspace) ws).getTeam().getMemberCount());
        }
        return o;
    }

    private Json messageToJson(User user, Message m) {
        Json o = Json.newObject();
        o.put("id", m.getMessageId());
        o.put("seq", m.getSeq());
        o.put("kind", m.getKind());
        o.put("threadId", m.getThreadId());
        o.put("author", m.getAuthorUsername());
        o.put("authorName", m.getAuthorName());
        o.put("timestamp", m.getTimestamp());
        o.put("text", m.getText());
        o.put("system", Json.ofBool("minitai".equals(m.getAuthorUsername())));
        o.put("mine", Json.ofBool(user != null && m.getAuthorUsername().equalsIgnoreCase(user.getUsername())));
        o.put("mentionsYou", Json.ofBool(user != null && m.mentions(user.getUsername())));
        return o;
    }

    // ---------------- GET /api/workspaces?username= ----------------

    /** The workspace switcher: every company of the user, with unread channel posts and @mentions. */
    /**
     * GET /api/tasks/teams?username= : the tasks this person owns in all of
     * their teams, each with "workspaceId" and "workspaceName" (My tasks, Team tab).
     */
    private void handleTeamTasks(HttpExchange exchange) throws IOException {
        User user = viewUser(exchange);
        if (user == null) {
            trySendError(exchange, 403, "UnauthorizedActionException", "Please log in first.");
            return;
        }
        minitai.service.TeamTaskList list = workspace.teamTasksOf(user);
        Json arr = Json.newArray();
        for (int i = 0; i < list.getCount(); i++) {
            Workspace ws = list.getWorkspace(i);
            Json o = taskToJson(list.getTask(i), ws, user);
            o.put("workspaceId", ws.getWorkspaceId());
            o.put("workspaceName", ws.getName());
            o.put("canEdit", Json.ofBool(ws.canEdit(user)));
            // the meeting the task came from, for the timeline view
            Meeting m = ws.getData().findMeeting(list.getTask(i).getMeetingId());
            o.put("meetingTitle", m == null ? "" : m.getTitle());
            o.put("meetingDate", m == null ? "" : m.getDate());
            arr.add(o);
        }
        Json res = Json.newObject();
        res.put("ok", Json.ofBool(true));
        res.put("tasks", arr);
        sendJson(exchange, 200, res);
    }

    private void handleWorkspaces(HttpExchange exchange) throws IOException {
        User user = viewUser(exchange);
        if (user == null) {
            trySendError(exchange, 403, "UnauthorizedActionException", "Please log in first.");
            return;
        }
        Workspace[] list = workspace.workspacesOf(user);
        Json arr = Json.newArray();
        for (int i = 0; i < list.length; i++) {
            Json o = workspaceToJson(user, list[i]);
            o.put("unread", workspace.unreadFor(user, list[i]));
            o.put("mentions", workspace.mentionsFor(user, list[i]).length);
            arr.add(o);
        }
        Json res = Json.newObject();
        res.put("ok", Json.ofBool(true));
        res.put("workspaces", arr);
        Workspace first = workspace.defaultWorkspaceFor(user);
        res.put("defaultWorkspace", first == null ? "" : first.getWorkspaceId());
        res.put("hasCompany", Json.ofBool(workspace.hasCompany(user)));
        res.put("canCreateTeams", Json.ofBool(user.canCreateTeams()));
        sendJson(exchange, 200, res);
    }

    // ---------------- POST /api/teams, /api/teams/join ----------------

    /** Body: {username, name}. Creates a team (Meeting Host only); the reply carries the invite code. */
    private void handleCreateTeam(HttpExchange exchange) throws IOException {
        Json body = readJsonBody(exchange);
        try {
            User user = viewUser(exchange);
            Workspace ws = workspace.createTeam(user, body.getString("name"));
            Json res = workspaceToJson(user, ws);
            res.put("ok", Json.ofBool(true));
            res.put("inviteCode", ((TeamWorkspace) ws).getTeam().getInviteCode());
            sendJson(exchange, 201, res);
        } catch (Exception e) {
            sendException(exchange, e);
        }
    }

    /** Body: {username, code}. Joins a team with its invite code. */
    private void handleJoinTeam(HttpExchange exchange) throws IOException {
        Json body = readJsonBody(exchange);
        try {
            User user = viewUser(exchange);
            Workspace ws = workspace.joinTeam(user, body.getString("code"));
            Json res = workspaceToJson(user, ws);
            res.put("ok", Json.ofBool(true));
            sendJson(exchange, 200, res);
        } catch (Exception e) {
            sendException(exchange, e);
        }
    }

    // ---------------- team members ----------------

    /** GET ?username=&ws= : the member list; managers also get the invite code. */
    private void handleMembers(HttpExchange exchange) throws IOException {
        User user = viewUser(exchange);
        Workspace ws = viewWorkspace(exchange, user);
        if (ws == null) return;
        if (!(ws instanceof TeamWorkspace)) {
            trySendError(exchange, 400, "InvalidTeamException", "This is not a team workspace.");
            return;
        }
        Team team = ((TeamWorkspace) ws).getTeam();
        Json res = workspaceToJson(user, ws);
        res.put("ok", Json.ofBool(true));
        res.put("owner", team.getOwnerUsername());
        res.put("createdDate", team.getCreatedDate());
        if (ws.canAdminister(user)) res.put("inviteCode", team.getInviteCode());
        Json deps = Json.newArray();
        for (int d = 0; d < ws.getData().getDepartmentCount(); d++) {
            Department dep = ws.getData().getDepartments()[d];
            Json o = Json.newObject();
            o.put("key", dep.getRoutingKey());
            o.put("name", dep.getName());
            deps.add(o);
        }
        res.put("departments", deps);
        Json arr = Json.newArray();
        for (int i = 0; i < team.getMemberCount(); i++) {
            TeamMember m = team.getMembers()[i];
            Json o = Json.newObject();
            o.put("username", m.getUsername());
            o.put("fullName", workspace.fullNameOf(m.getUsername()));
            o.put("role", m.getRole());
            o.put("department", m.getDepartment());
            o.put("departmentName", workspace.departmentName(ws, m.getDepartment()));
            o.put("jobTitle", m.getJobTitle());
            o.put("joinedDate", m.getJoinedDate());
            o.put("isOwner", Json.ofBool(team.isOwner(m.getUsername())));
            o.put("isYou", Json.ofBool(m.getUsername().equalsIgnoreCase(user.getUsername())));
            arr.add(o);
        }
        res.put("members", arr);
        sendJson(exchange, 200, res);
    }

    /** Body: {username, member, role, department}. Places a member: position + department (management only). */
    private void handleMemberRole(HttpExchange exchange) throws IOException {
        Json body = readJsonBody(exchange);
        try {
            User user = viewUser(exchange);
            Workspace ws = requestWorkspace(exchange, user, body);
            String dept = body.getString("department");
            TeamMember m = dept == null
                    ? workspace.setMemberRole(user, ws, body.getString("member"), body.getString("role"))
                    : workspace.setMemberRole(user, ws, body.getString("member"), body.getString("role"), dept);
            Json res = Json.newObject();
            res.put("ok", Json.ofBool(true));
            res.put("username", m.getUsername());
            res.put("role", m.getRole());
            res.put("department", m.getDepartment());
            sendJson(exchange, 200, res);
        } catch (Exception e) {
            sendException(exchange, e);
        }
    }

    /** Body: {username, member, title}. Sets a job title (management, or the member themself). */
    private void handleMemberTitle(HttpExchange exchange) throws IOException {
        Json body = readJsonBody(exchange);
        try {
            User user = viewUser(exchange);
            Workspace ws = requestWorkspace(exchange, user, body);
            TeamMember m = workspace.setJobTitle(user, ws, body.getString("member"), body.getString("title"));
            Json res = Json.newObject();
            res.put("ok", Json.ofBool(true));
            res.put("username", m.getUsername());
            res.put("jobTitle", m.getJobTitle());
            sendJson(exchange, 200, res);
        } catch (Exception e) {
            sendException(exchange, e);
        }
    }

    /** Body: {username, member}. Removes a member, or leaves the team when member = username. */
    private void handleRemoveMember(HttpExchange exchange) throws IOException {
        Json body = readJsonBody(exchange);
        try {
            User user = viewUser(exchange);
            workspace.removeMember(user, requestWorkspace(exchange, user, body), body.getString("member"));
            Json res = Json.newObject();
            res.put("ok", Json.ofBool(true));
            Workspace first = workspace.defaultWorkspaceFor(user);
            res.put("defaultWorkspace", first == null ? "" : first.getWorkspaceId());
            sendJson(exchange, 200, res);
        } catch (Exception e) {
            sendException(exchange, e);
        }
    }

    /** Body: {username}. New invite code (managers only). */
    private void handleResetInvite(HttpExchange exchange) throws IOException {
        Json body = readJsonBody(exchange);
        try {
            User user = viewUser(exchange);
            String code = workspace.resetInviteCode(user, requestWorkspace(exchange, user, body));
            Json res = Json.newObject();
            res.put("ok", Json.ofBool(true));
            res.put("inviteCode", code);
            sendJson(exchange, 200, res);
        } catch (Exception e) {
            sendException(exchange, e);
        }
    }

    // ---------------- team channel ----------------

    /**
     * GET ?username=&ws=&after=N : channel posts newer than N (the page polls
     * every few seconds with the last seq it has). Also returns the @mentions
     * of this user since their last visit, then marks the channel read.
     */
    private void handleChannel(HttpExchange exchange) throws IOException {
        User user = viewUser(exchange);
        Workspace ws = viewWorkspace(exchange, user);
        if (ws == null) return;
        int after = 0;
        try {
            String a = queryParam(exchange, "after");
            if (a != null) after = Integer.parseInt(a.trim());
        } catch (NumberFormatException e) {
            after = 0;
        }
        try {
            Message[] mentions = workspace.mentionsFor(user, ws);
            Message[] list = workspace.channel(user, ws, after);
            Json res = Json.newObject();
            res.put("ok", Json.ofBool(true));
            Json arr = Json.newArray();
            for (int i = 0; i < list.length; i++) arr.add(messageToJson(user, list[i]));
            res.put("messages", arr);
            Json men = Json.newArray();
            for (int i = 0; i < mentions.length; i++) men.add(messageToJson(user, mentions[i]));
            res.put("mentions", men);
            res.put("latestSeq", ws.getData().getLatestMessageSeq());
            res.put("canPost", Json.ofBool(ws.canEdit(user)));
            sendJson(exchange, 200, res);
        } catch (Exception e) {
            sendException(exchange, e);
        }
    }

    /** Body: {username, text}. Posts to the channel of ?ws=. */
    private void handlePostChannel(HttpExchange exchange) throws IOException {
        Json body = readJsonBody(exchange);
        try {
            User user = viewUser(exchange);
            Message m = workspace.postChannelMessage(user, requestWorkspace(exchange, user, body), body.getString("text"));
            Json res = messageToJson(user, m);
            res.put("ok", Json.ofBool(true));
            sendJson(exchange, 201, res);
        } catch (Exception e) {
            sendException(exchange, e);
        }
    }

    // ---------------- people and task owners ----------------

    /** GET ?username=&ws= : who tasks can be assigned to in this workspace. */
    private void handlePeople(HttpExchange exchange) throws IOException {
        User user = viewUser(exchange);
        Workspace ws = viewWorkspace(exchange, user);
        if (ws == null) return;
        // ?taskId= limits the list to the people who may own that task (its department)
        // ?department= gives the people of one department (a supervisor's review screen)
        Task forTask = ws.getData().findTask(queryParam(exchange, "taskId"));
        String deptParam = queryParam(exchange, "department");
        if (queryParam(exchange, "taskId") != null && (forTask == null || !WorkspaceService.canSeeTask(user, ws, forTask))) {
            trySendError(exchange, 404, new TaskNotFoundException(queryParam(exchange, "taskId")));
            return;
        }
        // Everyone in the company, each with their department: a task follows the
        // person it is given to, so a leader may pick anyone whose department they lead.
        String[][] people = forTask == null && deptParam != null && !deptParam.trim().isEmpty()
                ? workspace.peopleOfDepartment(ws, deptParam) : workspace.peopleOf(ws);
        String taskDept = forTask == null ? "" : WorkspaceService.departmentKeyOf(ws, forTask);
        Json arr = Json.newArray();
        for (int i = 0; i < people.length; i++) {
            String who = people[i][0];
            String home = workspace.homeDepartmentOf(ws, who);
            boolean unplaced = workspace.isUnplaced(ws, who);
            boolean sameDept = forTask != null && workspace.canOwn(ws, who, taskDept);
            // may this user give a task to them (moving it to their department when needed)?
            boolean eligible = !unplaced && (home.isEmpty() || sameDept || ws.canLeadDepartment(user, home));
            Json o = Json.newObject();
            o.put("username", who);
            o.put("fullName", people[i][1]);
            o.put("isYou", Json.ofBool(who.equalsIgnoreCase(user.getUsername())));
            o.put("department", home);
            o.put("departmentName", home.isEmpty() ? "" : workspace.departmentName(ws, home));
            o.put("jobTitle", workspace.jobTitleOf(ws, who));
            o.put("unplaced", Json.ofBool(unplaced));
            o.put("eligible", Json.ofBool(eligible));
            o.put("movesTask", Json.ofBool(forTask != null && !unplaced && !sameDept));
            arr.add(o);
        }
        Json res = Json.newObject();
        res.put("ok", Json.ofBool(true));
        res.put("people", arr);
        res.put("canManage", Json.ofBool(forTask == null ? ws.canManage(user)
                : WorkspaceService.canLeadTask(user, ws, forTask)));
        res.put("assignable", Json.ofBool(true));
        sendJson(exchange, 200, res);
    }

    /** Body: {username, taskId, assignee}. assignee "" unassigns. */
    private void handleAssign(HttpExchange exchange) throws IOException {
        Json body = readJsonBody(exchange);
        try {
            User user = viewUser(exchange);
            Workspace ws = requestWorkspace(exchange, user, body);
            Task t = workspace.assignTask(user, ws, body.getString("taskId"), body.getString("assignee"));
            sendJson(exchange, 200, taskToJson(t, ws));
        } catch (Exception e) {
            sendException(exchange, e);
        }
    }

    /** Body: {username, taskId, department}. Moves a task to another department (managers). */
    private void handleMoveTask(HttpExchange exchange) throws IOException {
        Json body = readJsonBody(exchange);
        try {
            User user = viewUser(exchange);
            Workspace ws = requestWorkspace(exchange, user, body);
            Task t = workspace.moveTask(user, ws, body.getString("taskId"), body.getString("department"));
            sendJson(exchange, 200, taskToJson(t, ws));
        } catch (minitai.exception.DepartmentNotFoundException e) {
            trySendError(exchange, 404, e);
        } catch (Exception e) {
            sendException(exchange, e);
        }
    }

    /** Body: {username, taskId, title?, dueDate?, notes?}. Corrects a saved task (managers). */
    private void handleUpdateTask(HttpExchange exchange) throws IOException {
        Json body = readJsonBody(exchange);
        try {
            User user = viewUser(exchange);
            Workspace ws = requestWorkspace(exchange, user, body);
            Task t = workspace.updateTask(user, ws, body.getString("taskId"), body.getString("title"),
                    body.getString("dueDate"), body.getString("notes"));
            sendJson(exchange, 200, taskToJson(t, ws));
        } catch (Exception e) {
            sendException(exchange, e);
        }
    }

    /** GET ?username=&ws=&title= : is this meeting title already used? (checked again on commit) */
    /**
     * GET ?id=T-13 or ?id=M-4 : the few fields a hover card shows for a reference.
     * Java checks visibility: a task the caller may not see answers 404 like any
     * other hidden task; a meeting's title and date are shared metadata.
     */
    private void handleRef(HttpExchange exchange) throws IOException {
        User user = viewUser(exchange);
        Workspace ws = viewWorkspace(exchange, user);
        if (ws == null) return;
        String id = queryParam(exchange, "id");
        id = id == null ? "" : id.trim().toUpperCase();
        FileManager data = ws.getData();
        Json res = Json.newObject();
        res.put("ok", Json.ofBool(true));
        res.put("id", id);
        if (id.startsWith("T-")) {
            Task t = data.findTask(id);
            if (t == null || !WorkspaceService.canSeeTask(user, ws, t)) {
                trySendError(exchange, 404, new TaskNotFoundException(id));
                return;
            }
            Meeting from = data.findMeeting(t.getMeetingId());
            res.put("kind", "task");
            res.put("title", t.getTitle());
            res.put("department", t.getDepartmentName());
            res.put("status", t.getStatus());
            res.put("dueDate", t.getDueDate());
            res.put("dueBucket", t.getDueBucket());
            res.put("assignee", t.getAssignee());
            res.put("assigneeName", t.getAssignee().isEmpty() ? "" : workspace.displayNameIn(ws, t.getAssignee()));
            res.put("meetingId", t.getMeetingId());
            res.put("meetingTitle", from == null ? "" : from.getTitle());
        } else if (id.startsWith("M-")) {
            Meeting found = data.findMeeting(id);
            if (found == null) {
                trySendError(exchange, 404, new MeetingNotFoundException(id));
                return;
            }
            Meeting m = WorkspaceService.visibleMeeting(user, ws, found);
            int all = 0, open = 0;
            Task[] tasks = data.getTasks();
            for (int i = 0; i < data.getTaskCount(); i++) {
                if (id.equals(tasks[i].getMeetingId()) && WorkspaceService.canSeeTask(user, ws, tasks[i])) {
                    all++;
                    if (!tasks[i].isCompleted()) open++;
                }
            }
            res.put("kind", "meeting");
            res.put("title", m.getTitle());
            res.put("date", m.getDate());
            res.put("participants", m.getParticipants());
            res.put("taskCount", all);
            res.put("openCount", open);
        } else {
            trySendError(exchange, 404, new TaskNotFoundException(id));
            return;
        }
        sendJson(exchange, 200, res);
    }

    private void handleTitleExists(HttpExchange exchange) throws IOException {
        User user = viewUser(exchange);
        Workspace ws = viewWorkspace(exchange, user);
        if (ws == null) return;
        Json res = Json.newObject();
        res.put("ok", Json.ofBool(true));
        res.put("exists", Json.ofBool(workspace.meetingTitleTaken(ws, queryParam(exchange, "title"))));
        sendJson(exchange, 200, res);
    }

    // ---------------- share a follow-up ----------------

    /** GET ?username=&ws=&meetingId=&dept=&lang= : WhatsApp / e-mail ready follow-up text. */
    private void handleShare(HttpExchange exchange) throws IOException {
        User user = viewUser(exchange);
        Workspace ws = viewWorkspace(exchange, user);
        if (ws == null) return;
        try {
            String text = workspace.shareText(user, ws, queryParam(exchange, "meetingId"), queryParam(exchange, "dept"),
                    queryParam(exchange, "lang"));
            Json res = Json.newObject();
            res.put("ok", Json.ofBool(true));
            res.put("text", text);
            res.put("canPostToChannel", Json.ofBool(ws.hasChannel() && ws.canEdit(user)));
            sendJson(exchange, 200, res);
        } catch (Exception e) {
            sendException(exchange, e);
        }
    }

    /** Body: {username, meetingId, dept, lang}. Posts the follow-up text to the team channel. */
    private void handleShareToChannel(HttpExchange exchange) throws IOException {
        Json body = readJsonBody(exchange);
        try {
            User user = viewUser(exchange);
            Workspace ws = requestWorkspace(exchange, user, body);
            Message m = workspace.shareToChannel(user, ws, body.getString("meetingId"), body.getString("dept"),
                    body.getString("lang"));
            Json res = messageToJson(user, m);
            res.put("ok", Json.ofBool(true));
            sendJson(exchange, 201, res);
        } catch (Exception e) {
            sendException(exchange, e);
        }
    }

    // ---------------- insights ----------------

    /** GET ?username=&ws= : productivity numbers counted in Java (ProductivityAnalyzer). */
    private void handleInsights(HttpExchange exchange) throws IOException {
        User user = viewUser(exchange);
        Workspace ws = viewWorkspace(exchange, user);
        if (ws == null) return;
        InsightsReport r = workspace.insights(user, ws);
        Json res = Json.newObject();
        res.put("ok", Json.ofBool(true));
        res.put("totals", statsRow(r.getTotals()));
        Json depts = Json.newArray();
        for (int d = 0; d < r.getDepartments().length; d++) {
            Json o = statsRow(r.getByDepartment()[d]);
            o.put("name", r.getDepartments()[d]);
            depts.add(o);
        }
        res.put("departments", depts);
        Json people = Json.newArray();
        for (int p = 0; p < r.getPersonNames().length; p++) {
            Json o = statsRow(r.getByPerson()[p]);
            o.put("username", r.getPersonUsernames()[p]);
            o.put("name", r.getPersonNames()[p]);
            people.add(o);
        }
        res.put("people", people);
        Json meetings = Json.newArray();
        for (int m = 0; m < r.getMeetingIds().length; m++) {
            Json o = Json.newObject();
            o.put("meetingId", r.getMeetingIds()[m]);
            o.put("title", r.getMeetingTitles()[m]);
            o.put("date", r.getMeetingDates()[m]);
            o.put("tasks", r.getByMeeting()[m][InsightsReport.M_TASKS]);
            o.put("done", r.getByMeeting()[m][InsightsReport.M_DONE]);
            o.put("open", r.getByMeeting()[m][InsightsReport.M_OPEN]);
            meetings.add(o);
        }
        res.put("meetings", meetings);
        sendJson(exchange, 200, res);
    }

    private static Json statsRow(int[] row) {
        Json o = Json.newObject();
        o.put("open", row[InsightsReport.OPEN]);
        o.put("done", row[InsightsReport.DONE]);
        o.put("overdue", row[InsightsReport.OVERDUE]);
        o.put("onTime", row[InsightsReport.ON_TIME]);
        o.put("completionRate", InsightsReport.completionRate(row));
        o.put("onTimeRate", InsightsReport.onTimeRate(row));
        o.put("avgDaysX10", InsightsReport.averageDaysTimes10(row)); // -1 = no finished tasks yet
        return o;
    }

    // ---------------- department capacity ----------------

    /** Reads {"tasks":[{"department","title"}...], "completeTaskIds":[...]} from a body. */
    private static String[][] incomingFrom(Json body) {
        Json arr = body == null ? null : body.get("tasks");
        int n = arr == null || !arr.isArray() ? 0 : arr.length();
        String[] depts = new String[n];
        String[] titles = new String[n];
        int k = 0;
        for (int i = 0; i < n; i++) {
            Json t = arr.get(i);
            if (t == null || !t.isObject() || t.getString("department") == null) continue;
            depts[k] = t.getString("department");
            titles[k] = t.getString("title") == null ? "" : t.getString("title");
            k++;
        }
        String[] d2 = new String[k];
        String[] t2 = new String[k];
        for (int i = 0; i < k; i++) { d2[i] = depts[i]; t2[i] = titles[i]; }
        Json close = body == null ? null : body.get("completeTaskIds");
        int c = close == null || !close.isArray() ? 0 : close.length();
        String[] ids = new String[c];
        for (int i = 0; i < c; i++) {
            Json id = close.get(i);
            ids[i] = id == null || id.asString() == null ? "" : id.asString();
        }
        return new String[][] { d2, t2, ids };
    }

    /**
     * Body: {username, tasks:[{department,title}], completeTaskIds:[]}. The
     * projected load of every department if the reviewed meeting were saved,
     * and for each department over its limit the tasks that could make room
     * and the departments with free slots.
     */
    private void handleCapacityCheck(HttpExchange exchange) throws IOException {
        Json body = readJsonBody(exchange);
        try {
            User user = viewUser(exchange);
            Workspace ws = requestWorkspace(exchange, user, body);
            String[][] in = incomingFrom(body);
            CapacityCheck check = workspace.capacityCheck(user, ws, in[0], in[0].length, in[2], in[2].length);
            Json res = Json.newObject();
            res.put("ok", Json.ofBool(true));
            res.put("capacity", Department.CAPACITY);
            res.put("anyOver", Json.ofBool(check.anyOver()));
            Json arr = Json.newArray();
            for (int i = 0; i < check.size(); i++) {
                Json o = Json.newObject();
                o.put("name", check.getName(i));
                o.put("pending", check.get(i, CapacityCheck.PENDING));
                o.put("incoming", check.get(i, CapacityCheck.INCOMING));
                o.put("closing", check.get(i, CapacityCheck.CLOSING));
                o.put("projected", check.get(i, CapacityCheck.PROJECTED));
                o.put("free", check.freeSlots(i));
                o.put("over", Json.ofBool(check.isOver(i)));
                if (check.isOver(i)) {
                    Json cands = Json.newArray();
                    Task[] c = workspace.makeRoomCandidates(ws, check.getName(i));
                    for (int k = 0; k < c.length; k++) cands.add(taskToJson(c[k], ws));
                    o.put("makeRoom", cands);
                }
                arr.add(o);
            }
            res.put("departments", arr);
            sendJson(exchange, 200, res);
        } catch (Exception e) {
            sendException(exchange, e);
        }
    }

    /** Body: {username, department, tasks:[...], completeTaskIds:[...]}. ILMU AI advice for a full department. */
    private void handleCapacityAdvice(HttpExchange exchange) throws IOException {
        Json body = readJsonBody(exchange);
        try {
            User user = viewUser(exchange);
            Workspace ws = requestWorkspace(exchange, user, body);
            String[][] in = incomingFrom(body);
            String dept = body.getString("department");
            // only the new tasks headed for this department go into the prompt
            int n = 0;
            for (int i = 0; i < in[0].length; i++) {
                if (in[0][i].equalsIgnoreCase(dept)) n++;
            }
            String[] titles = new String[n];
            int k = 0;
            for (int i = 0; i < in[0].length; i++) {
                if (in[0][i].equalsIgnoreCase(dept)) titles[k++] = in[1][i];
            }
            String[] advice = workspace.capacityAdvice(user, ws, dept, in[0], titles, n, in[2], in[2].length);
            Json res = Json.newObject();
            res.put("ok", Json.ofBool(true));
            res.put("advice", advice[0]);
            res.put("aiSource", advice[1]);
            if (advice[2] != null) res.put("fallbackMessage", advice[2]);
            sendJson(exchange, 200, res);
        } catch (Exception e) {
            sendException(exchange, e);
        }
    }

    // ---------------- task comments ----------------

    /** GET ?username=&ws=&taskId= : the comments under one task. */
    private void handleTaskComments(HttpExchange exchange) throws IOException {
        User user = viewUser(exchange);
        Workspace ws = viewWorkspace(exchange, user);
        if (ws == null) return;
        try {
            Message[] list = workspace.taskComments(user, ws, queryParam(exchange, "taskId"));
            Json res = Json.newObject();
            res.put("ok", Json.ofBool(true));
            Json arr = Json.newArray();
            for (int i = 0; i < list.length; i++) arr.add(messageToJson(user, list[i]));
            res.put("comments", arr);
            res.put("canComment", Json.ofBool(ws.canEdit(user)));
            TaskEvent[] history = workspace.taskHistory(ws, queryParam(exchange, "taskId"));
            Json hist = Json.newArray();
            for (int i = 0; i < history.length; i++) {
                Json h = Json.newObject();
                h.put("timestamp", history[i].getTimestamp());
                h.put("username", history[i].getUsername());
                h.put("name", workspace.displayNameIn(ws, history[i].getUsername()));
                h.put("action", history[i].getAction());
                h.put("detail", history[i].getDetail());
                hist.add(h);
            }
            res.put("history", hist);
            Task task = ws.getData().findTask(queryParam(exchange, "taskId"));
            if (task != null) res.put("task", taskToJson(task, ws, user));
            res.put("canManage", Json.ofBool(task != null && WorkspaceService.canLeadTask(user, ws, task)));
            sendJson(exchange, 200, res);
        } catch (Exception e) {
            sendException(exchange, e);
        }
    }

    /** Body: {username, taskId, text}. Comments on a task of ?ws=. */
    private void handleAddTaskComment(HttpExchange exchange) throws IOException {
        Json body = readJsonBody(exchange);
        try {
            User user = viewUser(exchange);
            Message m = workspace.addTaskComment(user, requestWorkspace(exchange, user, body),
                    body.getString("taskId"), body.getString("text"));
            Json res = messageToJson(user, m);
            res.put("ok", Json.ofBool(true));
            sendJson(exchange, 201, res);
        } catch (Exception e) {
            sendException(exchange, e);
        }
    }

    /**
     * POST /api/asr/browser-log body {username, text, language, participants}.
     * The optional browser speech fallback runs in Chrome (not ILMU AI); its
     * recognized text is sent here so the Java backend still records every
     * AI reply shown to the user in ai_log.txt.
     */
    private void handleBrowserSpeechLog(HttpExchange exchange) throws IOException {
        Json body = readJsonBody(exchange);
        String text = body == null ? null : body.getString("text");
        if (text == null || text.trim().isEmpty()) {
            trySendError(exchange, 400, "InvalidAudioException", "No recognized text to log.");
            return;
        }
        User user = viewUser(exchange);
        if (!user.isGuest()) {
            try {
                WorkspaceService.requireManager(user, requestWorkspace(exchange, user, body), "record meetings");
            } catch (Exception e) {
                sendException(exchange, e);
                return;
            }
            String lang = body.getString("language");
            AIHelper.logExternalReply("Browser Web Speech (optional fallback, user opted in)"
                    + (lang == null ? "" : " language=" + lang)
                    + " user=" + user.getUsername(), text.trim());
        }
        Json res = Json.newObject();
        res.put("ok", Json.ofBool(true));
        res.put("speaker", Json.ofString(SpeakerNameDetector.detect(text, parseParticipants(body.get("participants")))));
        sendJson(exchange, 200, res);
    }

    /** Adds labels to pasted text where a speaker explicitly introduces themselves. */
    private void handleIdentifyTranscript(HttpExchange exchange) throws IOException {
        Json body = readJsonBody(exchange);
        String text = body == null ? null : body.getString("text");
        if (text == null) {
            trySendError(exchange, 400, "InvalidActionException", "A transcript is required.");
            return;
        }
        String[] roster = new String[12];
        String[] initial = parseParticipants(body.get("participants"));
        System.arraycopy(initial, 0, roster, 0, initial.length);
        int count = initial.length;
        int labelled = 0;
        String[] lines = text.split("\\R", -1);
        for (int i = 0; i < lines.length; i++) {
            String name = SpeakerNameDetector.detect(lines[i], roster);
            if (name.isEmpty()) continue;
            lines[i] = name + ": " + lines[i].stripLeading();
            labelled++;
            boolean exists = false;
            for (int n = 0; n < count; n++) {
                if (roster[n].equalsIgnoreCase(name)) exists = true;
            }
            if (!exists && count < roster.length) roster[count++] = name;
        }
        String[] names = new String[count];
        System.arraycopy(roster, 0, names, 0, count);
        Json res = Json.newObject();
        res.put("text", Json.ofString(String.join("\n", lines)));
        res.put("participants", participantNamesJson(names));
        res.put("labelled", labelled);
        sendJson(exchange, 200, res);
    }

    /** Reads one URL query parameter (decoded); null when absent. */
    private static String queryParam(HttpExchange exchange, String name) {
        String query = exchange.getRequestURI().getRawQuery();
        if (query == null) return null;
        String[] pairs = query.split("&");
        for (int i = 0; i < pairs.length; i++) {
            int eq = pairs[i].indexOf('=');
            if (eq > 0 && name.equals(pairs[i].substring(0, eq))) {
                return URLDecoder.decode(pairs[i].substring(eq + 1), StandardCharsets.UTF_8);
            }
        }
        return null;
    }

    // ---------------- static files ----------------

    private void serveStatic(HttpExchange exchange, String path) throws IOException {
        if ("/".equals(path)) path = "/index.html";
        if (EXTENSION_ZIP_PATH.equals(path)) {
            sendExtensionZip(exchange);
            return;
        }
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
            // Byte ranges let the browser seek in a video (the how-to on the New meeting page).
            exchange.getResponseHeaders().set("Accept-Ranges", "bytes");
            long[] range = parseRange(exchange.getRequestHeaders().getFirst("Range"), bytes.length);
            if (range == null) {
                exchange.sendResponseHeaders(200, bytes.length);
                try (OutputStream os = exchange.getResponseBody()) {
                    os.write(bytes);
                }
            } else if (range[0] < 0) {
                exchange.getResponseHeaders().set("Content-Range", "bytes */" + bytes.length);
                exchange.sendResponseHeaders(416, -1);
                exchange.close();
            } else {
                int start = (int) range[0];
                int length = (int) (range[1] - range[0] + 1);
                exchange.getResponseHeaders().set("Content-Range", "bytes " + range[0] + "-" + range[1] + "/" + bytes.length);
                exchange.sendResponseHeaders(206, length);
                try (OutputStream os = exchange.getResponseBody()) {
                    os.write(bytes, start, length);
                }
            }
        } catch (IOException e) {
            trySendError(exchange, 404, "FileNotFoundException", "Static resource not found: " + relative);
        }
    }

    /**
     * Reads a single "Range: bytes=a-b" header (also "a-" and "-n").
     * Returns null for no / unsupported header (send the whole file), {-1, -1} when the
     * range cannot be satisfied (416), otherwise {first, last} byte, both inclusive.
     */
    static long[] parseRange(String header, long size) {
        if (header == null || !header.startsWith("bytes=") || header.indexOf(',') >= 0) return null;
        String spec = header.substring(6).trim();
        int dash = spec.indexOf('-');
        if (dash < 0) return null;
        try {
            String from = spec.substring(0, dash).trim();
            String to = spec.substring(dash + 1).trim();
            long first;
            long last;
            if (from.isEmpty()) {              // "-n": the last n bytes
                if (to.isEmpty()) return null;
                long n = Long.parseLong(to);
                if (n <= 0) return new long[] {-1, -1};
                first = Math.max(0, size - n);
                last = size - 1;
            } else {
                first = Long.parseLong(from);
                last = to.isEmpty() ? size - 1 : Math.min(Long.parseLong(to), size - 1);
            }
            if (first >= size || first > last) return new long[] {-1, -1};
            return new long[] {first, last};
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /** Download link on the New meeting page: the Chrome extension, zipped on request. */
    static final String EXTENSION_ZIP_PATH = "/download/minitai-extension.zip";
    private static final String EXTENSION_DIR = "chrome-extension";

    /**
     * Zips the chrome-extension folder (without its test pages) into one download, so the
     * link always gives the version this server runs. Unzip it, then "Load unpacked" in Chrome.
     */
    private void sendExtensionZip(HttpExchange exchange) throws IOException {
        java.io.File root = new java.io.File(EXTENSION_DIR);
        if (!new java.io.File(root, "manifest.json").isFile()) {
            trySendError(exchange, 404, "FileNotFoundException", "The chrome-extension folder is missing next to the server.");
            return;
        }
        java.io.ByteArrayOutputStream buffer = new java.io.ByteArrayOutputStream();
        try (java.util.zip.ZipOutputStream zip = new java.util.zip.ZipOutputStream(buffer)) {
            addToZip(zip, root, "minitai-extension/");
        }
        byte[] bytes = buffer.toByteArray();
        sendCorsHeaders(exchange);
        exchange.getResponseHeaders().set("Cache-Control", "no-store");
        exchange.getResponseHeaders().set("Content-Type", "application/zip");
        exchange.getResponseHeaders().set("Content-Disposition", "attachment; filename=\"minitai-extension.zip\"");
        exchange.sendResponseHeaders(200, bytes.length);
        try (OutputStream os = exchange.getResponseBody()) {
            os.write(bytes);
        }
    }

    /** Adds every file under dir to the zip, by recursion over plain File[] arrays. */
    private static void addToZip(java.util.zip.ZipOutputStream zip, java.io.File dir, String prefix) throws IOException {
        java.io.File[] files = dir.listFiles();
        if (files == null) return;
        for (int i = 0; i < files.length; i++) {
            java.io.File f = files[i];
            if (f.isDirectory()) {
                if (!"test".equals(f.getName())) addToZip(zip, f, prefix + f.getName() + "/");
                continue;
            }
            zip.putNextEntry(new java.util.zip.ZipEntry(prefix + f.getName()));
            try (InputStream is = new FileInputStream(f)) {
                zip.write(readAll(is));
            }
            zip.closeEntry();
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
        if (p.endsWith(".webm")) return "video/webm";
        if (p.endsWith(".mp4")) return "video/mp4";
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

    /** The public key in the unpacked companion's manifest fixes its origin. */
    private static final String COMPANION_ORIGIN = "chrome-extension://fcghiicekbfkbjedhkdggbmjdpbaoclj";

    private boolean allowedHost(HttpExchange exchange) {
        String host = exchange.getRequestHeaders().getFirst("Host");
        if (hosted) return renderHostname.equalsIgnoreCase(host) || (renderHostname + ":443").equalsIgnoreCase(host);
        int port = exchange.getLocalAddress().getPort();
        return ("localhost:" + port).equalsIgnoreCase(host)
                || ("127.0.0.1:" + port).equals(host);
    }

    private boolean allowedOrigin(HttpExchange exchange) {
        String origin = exchange.getRequestHeaders().getFirst("Origin");
        if (origin == null) return true;
        if (hosted) return ("https://" + renderHostname).equalsIgnoreCase(origin);
        return COMPANION_ORIGIN.equals(origin)
                || ("http://" + exchange.getRequestHeaders().getFirst("Host")).equals(origin);
    }

    private static void sendCorsHeaders(HttpExchange exchange) {
        if (!COMPANION_ORIGIN.equals(exchange.getRequestHeaders().getFirst("Origin"))) return;
        exchange.getResponseHeaders().set("Vary", "Origin");
        exchange.getResponseHeaders().set("Access-Control-Allow-Origin", COMPANION_ORIGIN);
        exchange.getResponseHeaders().set("Access-Control-Allow-Methods", "GET, POST, DELETE, OPTIONS");
        exchange.getResponseHeaders().set("Access-Control-Allow-Headers", "Authorization, Content-Type");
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

    /**
     * Sends a caught exception to the GUI as {ok:false, exception, message}
     * with a matching HTTP status, so the exact Java exception name is shown.
     */
    private static void sendException(HttpExchange exchange, Exception e) throws IOException {
        int status = 400;
        if (e instanceof UnauthorizedActionException) status = 403;
        else if (e instanceof TaskNotFoundException || e instanceof MeetingNotFoundException
                || e instanceof TeamNotFoundException
                || e instanceof minitai.exception.SubmissionNotFoundException) status = 404;
        else if (e instanceof DepartmentCapacityExceededException || e instanceof InvalidActionException) status = 409;
        else if (e instanceof AIServiceException) status = 503;
        else if (e instanceof IOException || e instanceof minitai.exception.WorkspaceSaveException) status = 500;
        trySendError(exchange, status, e);
    }
}
