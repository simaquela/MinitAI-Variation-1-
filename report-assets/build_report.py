# -*- coding: utf-8 -*-
"""Builds the MinitAI report content as paste-ready HTML chunks (one per template section)
plus a helper page with one "Copy" button per chunk for pasting into Google Docs."""
import html, base64, os

HERE = os.path.dirname(os.path.abspath(__file__))
SHOTS = os.path.join(HERE, 'shots')

FONT = "font-family:Arial;font-size:11pt;color:#000000;font-style:normal;"
P = f'<p style="{FONT}line-height:1.3;margin:0 0 8pt 0;text-align:justify;">'
H = lambda t: f'<p style="{FONT}font-weight:bold;margin:10pt 0 4pt 0;">{t}</p>'
CAP = lambda t: f'<p style="font-family:Arial;font-size:9.5pt;font-style:italic;color:#333333;text-align:center;margin:2pt 0 12pt 0;">{t}</p>'


def p(t):
    return P + t + '</p>'


# Lists are written as indented paragraphs: a pasted <ul>/<ol> joins the template's
# auto-numbered heading list in Google Docs and renumbers every heading after it.
def ul(items):
    return ''.join(f'<p style="{FONT}line-height:1.3;margin:0 0 4pt 18pt;text-indent:-12pt;">&#8226;&nbsp;&nbsp;{i}</p>' for i in items)


def ol(items):
    return ''.join(f'<p style="{FONT}line-height:1.3;margin:0 0 4pt 18pt;text-indent:-18pt;">{n + 1}.&nbsp;&nbsp;{i}</p>' for n, i in enumerate(items))


def code(src):
    lines = html.escape(src.strip('\n')).split('\n')
    # one zero-spacing paragraph per line: Docs turns <br> into spaced paragraphs
    body = ''.join('<p style="margin:0;padding:0;line-height:1.0;font-family:\'Courier New\';font-size:8.5pt;'
                   'color:#1f2a37;font-style:normal;">' + (l.replace(' ', '&nbsp;') or '&nbsp;') + '</p>'
                   for l in lines)
    return ('<table style="border-collapse:collapse;width:100%;margin:4pt 0 10pt 0;"><tr>'
            '<td style="background:#f2f4f6;border:1px solid #c9d1d9;padding:6pt;">'
            f'{body}</td></tr></table>')


def table(head, rows, widths=None):
    th = ''.join(f'<td style="background:#d9e2f3;border:1px solid #8c9aa8;padding:4pt;{FONT}font-size:10pt;font-weight:bold;'
                 + (f'width:{widths[i]};' if widths else '') + f'">{h}</td>' for i, h in enumerate(head))
    trs = ''
    for r in rows:
        trs += '<tr>' + ''.join(f'<td style="border:1px solid #8c9aa8;padding:4pt;{FONT}font-size:10pt;vertical-align:top;">{c}</td>' for c in r) + '</tr>'
    return f'<table style="border-collapse:collapse;width:100%;margin:4pt 0 10pt 0;"><tr>{th}</tr>{trs}</table>'


def c(t):  # inline code
    return f'<span style="font-family:\'Courier New\';font-size:10pt;">{html.escape(t)}</span>'


def img(name, width=600):
    path = os.path.join(SHOTS if not name.startswith('uml') else HERE, name)
    mime = 'image/png' if name.endswith('.png') else 'image/jpeg'
    data = base64.b64encode(open(path, 'rb').read()).decode()
    return f'<p style="text-align:center;margin:6pt 0 0 0;"><img src="data:{mime};base64,{data}" width="{width}"></p>'


S = {}  # chunk id -> html

# ---------------------------------------------------------------- 1.1
S['overview'] = p(
    '<b>MinitAI</b> is a meeting-minutes and task-tracking system for Malaysian small and medium-sized companies '
    '(Track 5: Business &amp; Productivity). Malaysian teams often meet in a mix of Bahasa Melayu, English, Manglish and '
    'Chinese, and decisions are lost when nobody writes formal minutes or follows up on who must do what. MinitAI captures a '
    'meeting in three ways (live microphone transcription with ILMU ASR, captions read from Microsoft Teams, Google Meet or '
    'Zoom by a Chrome side-panel extension, or a pasted / uploaded .txt transcript). ILMU AI then drafts formal minutes and '
    'action items, and routes every item to one of four departments (Marketing, Finance, Engineering, Operations). A manager '
    'reviews and edits the draft before anything is saved (human in the loop). Saved tasks get an owner, a real due date, a '
    'priority score and a department capacity limit; employees hand in their work, ILMU AI pre-checks it against review '
    'criteria and a manager approves it. Managers and staff can also ask questions about past meetings (Ask MinitAI), chat '
    'with an in-app assistant (Lambtae), view productivity insights and export reports. The system is used by company '
    'management, department supervisors, employees and read-only guests. All logic runs in a Java backend (90 classes) that '
    'serves a web GUI and also offers a Scanner-based text menu.')
S['overview'] += p(
    '<b>UN Sustainable Development Goal: SDG 8, Decent Work and Economic Growth (target 8.2).</b> Target 8.2 calls for higher '
    'economic productivity through technological upgrading and innovation. MinitAI raises the productivity of small teams by '
    'turning unstructured, multilingual meetings into accountable work: every action item has an owner and a due date, no '
    'department can be overloaded with more than five open tasks (a fair workload), overdue work is flagged early, and '
    'completion and on-time rates per department and per person are measured. Less time is spent writing minutes and chasing '
    'follow-ups, and staff get clear, fairly distributed work, which supports decent work.')

# ---------------------------------------------------------------- 1.2 objectives (typed, not pasted)
OBJECTIVES = [
    'To convert multilingual meeting transcripts (BM, English, Manglish, Chinese) into formal minutes and department tasks with ILMU AI, reviewed by a human before saving.',
    'To enforce workplace business rules in Java: role-based permissions, at most 5 open tasks per department, unique meeting titles and real due dates.',
    'To store all data in plain .txt files with plain arrays and counters (no Java Collections) and reload it after every restart.',
    'To help teams follow up on work through owners, overdue reminders, AI work review, insights and exported reports.',
    'To keep the system usable when the AI service is unavailable, with clear fallback messages and an offline parser.',
]
S['objectives_lead'] = p('MinitAI has five objectives:')
S['objectives_full'] = p('MinitAI has five objectives:') + ul(OBJECTIVES)

# ---------------------------------------------------------------- 1.3
S['roles'] = p(
    'MinitAI has two levels of roles. The <b>account role</b> (stored in users.txt) decides who may create a company. Inside a '
    'company, each member has a <b>company position</b> and a department (stored in team_members.txt), which decides what they '
    'can see and change. Every account also has a private Personal workspace where the owner can do everything.')
S['roles'] += table(['User type', 'What they can do'], [
    ['<b>Management</b> (position ADMIN, e.g. admin / Ahmad Fariz)', 'Sees and runs every department: records meetings with AI analysis, reviews and saves the draft, assigns, edits, moves and deletes tasks, renames departments, places members in departments, manages the invite code, approves or returns submitted work, sets review criteria, plans meetings and exports reports.'],
    ['<b>Department supervisor</b> (SUPERVISOR, e.g. lead / Nurul Aina)', 'Leads one department: records meetings whose tasks are all in that department, assigns, edits, deletes and reviews its tasks and sets its review criteria. Other departments are read-only.'],
    ['<b>Employee</b> (EMPLOYEE, e.g. staff / Siti Rahman)', 'Sees only their department\'s tasks, takes free tasks, comments, posts in the channel and hands in work for their own tasks. Cannot record company meetings, delete tasks or tick a task done (work must be approved).'],
    ['<b>Guest</b> (GuestUser)', 'Read-only tour of a built-in sample workspace: may browse the board, history and channel, ask MinitAI about the sample data and export sample reports. Every change throws UnauthorizedActionException.'],
    ['<b>Meeting Host / Manager</b> vs <b>Department Lead</b> (account roles)', 'Only a Meeting Host account may create a company and becomes its management. Anyone may join a company with its 6-character invite code.'],
], ['32%', '68%'])
S['roles'] += H('Main business rules')
S['roles'] += ul([
    'A department holds at most <b>5 PENDING tasks</b>; completed tasks do not count (DepartmentCapacityExceededException).',
    'Meeting titles are unique, case-insensitive (DuplicateMeetingException); a transcript needs at least 15 characters (InvalidTranscriptException).',
    'Nothing from the AI is saved until a manager approves the reviewed draft; a due date may not be earlier than the meeting date.',
    'Task priority is polymorphic: URGENT 90, CLIENT 75, ROUTINE 40, plus an urgency bonus of 10 minus days left (0 to 15), so overdue work ranks first.',
    'Work review: an AI score of at least 70 (AIReview.PASS_SCORE, a Java rule) sends the work to a manager; a lower score returns it with suggestions. Only a manager\'s approval completes the task.',
    'Passwords need at least 6 characters and are stored as PBKDF2 hashes; usernames are 3 to 30 letters, digits, ".", "_" or "-" (InvalidRegistrationException).',
    'Every task change (created, assigned, completed, moved, edited, deleted, reviewed) is written to task_history.txt as an audit trail.',
])

# ---------------------------------------------------------------- 2.1
S['diagram_intro'] = p(
    'MinitAI has 90 classes in six packages (model 33, service 27, storage 5, server 2, console 1, exception 22), which is too '
    'many to read in one picture. The design is therefore shown in two diagrams. Diagram 2.1a shows every abstract class, its '
    'subclasses and the methods they override, plus the 22 custom exceptions. Diagram 2.1b shows the main classes, the plain '
    'arrays that hold the objects and how the web GUI, the Scanner menu, the business rules, storage and AI classes work together.')
S['diagram_imgs'] = (img('uml-inheritance.png', 620) + CAP('Diagram 2.1a: Abstract classes, subclasses and custom exceptions')
                     + img('uml-architecture.png', 620) + CAP('Diagram 2.1b: Main classes and their relationships'))

# ---------------------------------------------------------------- 2.2
S['classes'] = p('The table describes every class, grouped by package. Classes with the same role are listed together.') + table(
    ['Class name', 'Type', 'Purpose / responsibility'], [
        ['Task', 'Abstract (model)', 'A department task: id, title, description, department, meeting, status, due date, owner, notes. Declares calculatePriorityScore(), getDeadlineWarning(), getTaskType(); computes days left, overdue state and due bucket.'],
        ['UrgentTask, ClientDeliverable, RoutineTask', 'Subclasses of Task', 'Task types URGENT / CLIENT / ROUTINE with their own priority formula and deadline wording. Created by the factory Task.fromType().'],
        ['User', 'Abstract (model)', 'An account (username, password hash, full name). Declares getRole(), canManageMeetings(), canEditTasks(), getWelcomeMessage().'],
        ['MeetingHost, DepartmentLead, GuestUser', 'Subclasses of User', 'Account roles. MeetingHost may create companies and meetings; DepartmentLead tracks tasks; GuestUser is read-only.'],
        ['Workspace', 'Abstract (model)', 'A separate set of meetings, tasks and messages with its own folder. Declares canView(), canEdit(), canManage(), roleOf(), getReportPrefix().'],
        ['PersonalWorkspace, TeamWorkspace, SampleWorkspace', 'Subclasses of Workspace', 'Private workspace (owner only), company workspace (rights from company position and department) and the read-only guest sample.'],
        ['CompanyRole', 'Abstract (model)', 'A position in a company. Declares canLead(), canAdminister(), seesAllDepartments().'],
        ['ManagementRole, SupervisorRole, EmployeeRole', 'Subclasses of CompanyRole', 'The three positions with different rights (see section 1.3).'],
        ['Message', 'Abstract (model)', 'A message with sequence number, author, time and text; finds @mentions.'],
        ['ChannelMessage, TaskComment', 'Subclasses of Message', 'A post in the #general channel, and a comment on one task.'],
        ['Review', 'Abstract (model)', 'A review of submitted work. Declares getHeadline() and nextStatus().'],
        ['AIReview, HumanReview', 'Subclasses of Review', 'The AI pre-check (score, checks, pass mark 70) and the manager decision (approve or return).'],
        ['Meeting, Department', 'Class (model)', 'Meeting: title, date, transcript, formal minutes, participants. Department: routing key, display name and its tasks in a Task[] array with a counter and the capacity rule.'],
        ['Team, TeamMember', 'Class (model)', 'A company with invite code and a TeamMember[] array (max 50); a member\'s position, department and last read message.'],
        ['Submission, ReviewCriteria, TaskEvent, UpcomingMeeting', 'Class (model)', 'Handed-in work and its status; a department\'s review checklist; one audit-trail line; a planned meeting with agenda.'],
        ['Report, ChatTurn, TranscriptQuote', 'Class (model)', 'A generated report file; one line of the assistant chat; one quoted transcript line used as evidence.'],
        ['AppServer', 'Class (server, main)', 'Entry point. Starts the HTTP server (com.sun.net.httpserver) and the Scanner menu, maps /api/... requests to the service layer and returns JSON; turns any exception into {"ok":false,"exception":...}.'],
        ['WebSessions', 'Class (server)', 'In-memory sign-in sessions for the browser and the Chrome extension.'],
        ['ConsoleMenu', 'Class (console)', 'Scanner text menu with 26 role-based options; validates every input and prints [ExceptionName] messages.'],
        ['WorkspaceService', 'Class (service)', 'All business rules: login and registration, permissions, analysing and committing meetings, task changes, teams, work review, reports.'],
        ['AIHelper', 'Class (service)', 'The only class that talks to ILMU AI: ask(String prompt) and transcribe(...) with HttpURLConnection, JSON with indexOf / substring, ai_log.txt logging, AIServiceException.'],
        ['IlmuAiService, FollowUpDetector', 'Class (service)', 'Builds the analysis prompt, parses minutes and tasks, falls back to an offline keyword parser; detects earlier tasks reported as done.'],
        ['IlmuAsrService, AsrTextNormalizer, AsrChunk', 'Class (service)', 'Speech to text through AIHelper.transcribe(), silence gate, overlap removal, casing and name correction.'],
        ['MeetingAssistant, AskResult, DraftEvidence', 'Class (service)', 'Ask MinitAI: finds matching meetings and tasks, asks the AI and checks every cited source and quote.'],
        ['AssistantAgent, AssistantContext, AssistantReply', 'Class (service)', 'Lambtae assistant: answers from a snapshot of the workspace and proposes actions that Java checks again.'],
        ['CapacityAdvisor, CapacityCheck', 'Class (service)', 'Projects each department\'s load before saving and advises what to close or move (AI with offline rules).'],
        ['ProductivityAnalyzer, InsightsReport', 'Class (service)', 'Completion, on-time and overdue rates per department and person in 2D int arrays.'],
        ['MeetingPlanner, SubmissionReviewer', 'Class (service)', 'Agenda drafts, weekly report and calendar export; AI review of submitted work and criteria drafts.'],
        ['ReportGenerator, FollowUpMessageBuilder', 'Class (service)', 'Writes meeting and summary reports to reports/*.txt; writes follow-up text for WhatsApp, e-mail or the channel.'],
        ['AnalyzeResult, Json, TeamTaskList, DemoHistoryLoader', 'Class (service)', 'AI result envelope; a small JSON parser built on String and arrays; tasks a person owns in all teams; loads demo meetings.'],
        ['AsrAccuracyBenchmark, LiveAsrEval', 'Class (service, test tools)', 'Regression benchmark (50,000 synthetic cases) and live check of the speech-to-text clean-up.'],
        ['FileManager', 'Class (storage)', 'Loads and saves all workspace .txt files into plain arrays (User[], Department[], Meeting[], Task[], Message[], ...) each with an int counter.'],
        ['TeamStore, ConfigLoader', 'Class (storage)', 'teams.txt and team_members.txt in a Team[] array; reads config.txt (API key, port) into parallel String[] arrays.'],
        ['TextFiles, WorkspaceWrites', 'Class (storage)', 'UTF-8 file reading; writes a save as one batch and finishes an interrupted save on the next start.'],
        ['22 custom exceptions', 'Subclasses of Exception', 'See section 3.3.'],
    ], ['24%', '18%', '58%'])

# ---------------------------------------------------------------- 2.3
S['inherit'] = p(
    'MinitAI uses six abstract parent classes. Each parent declares abstract methods (or default methods) and each subclass '
    'overrides them with its own rule. The rest of the program only calls the parent type (for example Task t or Workspace ws), '
    'so the correct behaviour is chosen at run time (dynamic binding).') + table(
    ['Parent (abstract)', 'Subclasses', 'Overridden methods and how they differ'], [
        ['Task', 'UrgentTask, ClientDeliverable, RoutineTask', 'calculatePriorityScore(): 90, 75 or 40 plus urgencyBonus(). getDeadlineWarning(): "CRITICAL ESCALATION", "EXTERNAL DEADLINE" or "STANDARD SCHEDULE". getTaskType(): URGENT / CLIENT / ROUTINE.'],
        ['User', 'MeetingHost, DepartmentLead, GuestUser', 'getRole(), canManageMeetings() (true / false / false), canEditTasks() (true / true / false), canCreateTeams() (only MeetingHost), isGuest() (only GuestUser), getWelcomeMessage().'],
        ['Workspace', 'PersonalWorkspace, TeamWorkspace, SampleWorkspace', 'canView / canEdit / canManage: owner only, by company position, or read-only for everyone. roleOf(), getReportPrefix(), hasChannel() and manageRefusal() also differ.'],
        ['CompanyRole', 'ManagementRole, SupervisorRole, EmployeeRole', 'canLead(), canAdminister(), seesAllDepartments(): management true/true/true, supervisor true/false/false, employee false/false/false.'],
        ['Message', 'ChannelMessage, TaskComment', 'getKind() CHANNEL / TASK, getThreadId() "general" / the task id, getThreadLabel().'],
        ['Review', 'AIReview, HumanReview', 'getHeadline() and nextStatus(): the AI review returns WAITING_REVIEW (score of 70 or more) or AI_RETURNED; the human review returns APPROVED or RETURNED.'],
    ], ['17%', '28%', '55%'])
S['inherit'] += p('Example: the board sorts tasks by priority without knowing their types. The factory creates the right subclass from the type stored in tasks.txt, and each subclass answers differently:')
S['inherit'] += code('''
// Task.java (abstract parent)
public abstract int calculatePriorityScore();
protected int urgencyBonus() {            // shared helper: 10 - days left, clamped 0..15
    int bonus = 10 - getDaysLeft();
    if (bonus < 0) bonus = 0;
    if (bonus > 15) bonus = 15;
    return bonus;
}
public static Task fromType(String taskType, ...) {   // factory used when loading tasks.txt
    if ("URGENT".equals(taskType)) return new UrgentTask(...);
    else if ("CLIENT".equals(taskType)) return new ClientDeliverable(...);
    return new RoutineTask(...);
}

// UrgentTask.java                         // ClientDeliverable: 75 + ...   RoutineTask: 40 + ...
@Override
public int calculatePriorityScore() {
    return 90 + urgencyBonus();
}
''')

# ---------------------------------------------------------------- 2.4
S['files'] = p('All data is stored in UTF-8 .txt files, one record per line, fields separated by "|". A "|" typed by a user is stored as "/" and a line break inside text as "\\n". The account files are in the minitai/ folder; every workspace (company or Personal) has its own folder with the workspace files.') + table(
    ['File name', 'Format', 'Example line'], [
        ['users.txt', 'username|passwordHash|fullName|role|hashType|photo', 'admin|73f012dc15...|Ahmad Fariz|Meeting Host / Manager|pbkdf2|'],
        ['teams.txt', 'teamId|name|inviteCode|ownerUsername|createdDate|dataDir', 'T-1|Default team|EGSUN6|admin|2026-12-04|'],
        ['team_members.txt', 'teamId|username|role|joinedDate|lastReadSeq|department', 'T-1|lead|SUPERVISOR|2026-12-04|0|Marketing'],
        ['departments.txt', 'routingKey|displayName', 'Marketing|Marketing'],
        ['meetings.txt', 'meetingId|title|date|rawTranscript|formalMinutes|participants', 'M-1|Q4 client pitch kickoff (demo)|2026-11-16|Ahmad Fariz: Okay guys, kita start...|...|Ahmad Fariz;Siti Rahman'],
        ['tasks.txt', 'taskId|title|description|department|meetingId|status|deadlineDays|taskType|notes|dueDate|completedDate|assignee', 'T-16|Fix login bug|Engineering team needs to fix the pending login bug...|Engineering|M-5|PENDING|3|URGENT||2026-12-11||'],
        ['task_history.txt', 'timestamp|taskId|username|action|detail', '2026-12-07 09:52|T-1|admin|CREATED|from M-1 (demo), owner Nurul Aina'],
        ['messages.txt', 'kind|seq|threadId|authorUsername|authorName|timestamp|text', 'CHANNEL|1|general|minitai|MinitAI|2026-12-07 09:52|Ahmad Fariz loaded the demo meeting ...'],
        ['submissions.txt', 'id|taskId|username|attempt|submittedAt|status|forced|link|content', 'S-1|T-14|staff|1|2026-12-08 10:15|WAITING_REVIEW|0||Slides finished with the new pricing table'],
        ['reviews.txt', 'kind|submissionId|reviewer|timestamp|passed|score|source|feedback|suggestions|checks', 'AI|S-1|ILMU AI|2026-12-08 10:15|1|82|ILMU_LIVE|Covers the pricing table|...|OK: ...'],
        ['review_criteria.txt', 'scope|source|updatedBy|updatedAt|references|criteria', 'Marketing|MANUAL|admin|2026-12-07 11:00||Uses the new pricing table'],
        ['upcoming_meetings.txt', 'id|title|date|time|link|participants|agenda|createdBy', 'U-1|Client pitch rehearsal|2026-12-10|10:00|https://meet.google.com/...|Ahmad Fariz;Nurul Aina||admin'],
        ['assistant_chat.txt', 'username|role|timestamp|text|links|method', 'admin|USER|2026-12-08 15:57|Which tasks have no owner?||'],
        ['config.txt', 'KEY=VALUE lines (# = comment)', 'SERVER_PORT=8090  (ILMU_API_KEY=... is never committed)'],
        ['ai_log.txt', 'Blocks: [time] AI REPLY | source, then the reply (or FALLBACK | feature + message)', '[2026-12-08 15:57:50] AI REPLY | ask() model=ilmu-v3.1'],
        ['reports/meeting_&lt;id&gt;.txt, reports/summary_&lt;time&gt;.txt', 'Generated text reports (see Figure 16)', 'MINITAI MEETING REPORT ... Meeting ID : M-5 ...'],
    ], ['20%', '37%', '43%'])
S['files'] += p('<i>Note: the submissions, reviews, criteria and upcoming-meeting example lines are shortened illustrations of the format; the other example lines are copied from the running system.</i>')

# ---------------------------------------------------------------- 3.1
S['arrays'] = p(
    'No Java Collections (ArrayList, HashMap, List, Map, Set, Arrays, Optional ...) are used anywhere; this was checked with a '
    'grep over src/ before every push, and java.util.Scanner is the only java.util class used. Every group of objects is a '
    'fixed-size plain array with its own int counter: FileManager keeps User[100], Department[20], Meeting[500], Task[2000], '
    'Message[5000], Submission[1000] and more; Department keeps Task[200]; Team keeps TeamMember[50]; TeamStore keeps Team[]; '
    'ConfigLoader keeps parallel String[] keys and values; InsightsReport uses 2D int arrays for per-department counts. Adding '
    'writes at index count and increments the counter; searching is a for loop from 0 to count; removing shifts the later '
    'elements one place to the left. Today\'s focus is ordered with a selection sort.')
S['arrays'] += code('''
// Department.java: Task[] tasks = new Task[MAX_TASKS];  int taskCount = 0;
public void addTask(Task task) throws DepartmentCapacityExceededException {
    if ("PENDING".equals(task.getStatus()) && isFull()) {       // business rule: max 5 open tasks
        throw new DepartmentCapacityExceededException(name, CAPACITY);
    }
    if (taskCount >= tasks.length) {
        throw new DepartmentCapacityExceededException(name, tasks.length);
    }
    tasks[taskCount] = task;                                   // add at the end
    taskCount++;
}

public void removeTask(String taskId) throws TaskNotFoundException {
    int foundIndex = -1;
    for (int i = 0; i < taskCount; i++) {                      // linear search
        if (tasks[i].getTaskId().equals(taskId)) { foundIndex = i; break; }
    }
    if (foundIndex == -1) throw new TaskNotFoundException(taskId);
    for (int i = foundIndex; i < taskCount - 1; i++) {         // shift left
        tasks[i] = tasks[i + 1];
    }
    tasks[taskCount - 1] = null;
    taskCount--;
}
''')

# ---------------------------------------------------------------- 3.2
S['methods'] = p('The most important methods are in WorkspaceService (business rules), Department (capacity), AIHelper (AI) and FileManager (storage). Each method checks the rule first and throws a custom exception when it is broken, so the GUI and the console get the same behaviour.') + table(
    ['Method', 'Explanation'], [
        ['WorkspaceService.analyze(user, ws, transcript, ...)', 'Checks that the user may record meetings here (requireManager) and that the transcript has at least 15 characters (InvalidTranscriptException), then asks IlmuAiService for minutes and tasks. Earlier open tasks are sent too, so the AI can report which ones were finished.'],
        ['WorkspaceService.commitMeeting(...)', 'Saves a reviewed meeting. Rejects a missing title, date or minutes and a date that is not real (InvalidMeetingException), a duplicate title (DuplicateMeetingException), an owner who is not a member, a supervisor adding tasks outside their department (UnauthorizedActionException) and any department that would exceed 5 open tasks (DepartmentCapacityExceededException). All files are written as one batch.'],
        ['Department.addTask(task) / removeTask(id)', 'Array add and left-shift delete with the capacity rule (see 3.1).'],
        ['WorkspaceService.toggleTask(user, ws, id)', 'Marks a task done or open. In a company only management or the department supervisor may do this; employees must hand in work. Re-opening a task into a full department is refused. The change is written to task_history.txt.'],
        ['WorkspaceService.canSeeTask(user, ws, task)', 'Every task list (dashboard, board, history, insights, assistant) is filtered through this check, so an employee never receives another department\'s tasks; a hidden task answers TaskNotFoundException.'],
        ['WorkspaceService.submitWork(...) / reviewSubmission(...)', 'An employee hands in work for their own task (InvalidSubmissionException for an empty or finished task). SubmissionReviewer asks ILMU AI for a score; the pass mark 70 is a Java constant. Only a manager\'s approval completes the task.'],
        ['AIHelper.ask(prompt)', 'Builds the JSON request with String concatenation, sends it with HttpURLConnection, reads the "content" field with indexOf / substring, logs the reply to ai_log.txt and throws AIServiceException when the key or the internet is missing.'],
        ['FileManager.saveTasks() / loadTasks()', 'Writes every task as one "|" line and rebuilds the correct Task subclass with Task.fromType() when the program starts.'],
    ], ['33%', '67%'])
S['methods'] += p('Example: the role check that every editing method calls first.')
S['methods'] += code('''
// WorkspaceService.java
public static boolean canSeeTask(User user, Workspace ws, Task task) {
    return task != null && ws.canSeeDepartment(user, departmentKeyOf(ws, task));   // polymorphic call
}

public synchronized Meeting commitMeeting(User user, Workspace ws, String title, ...) throws ... {
    requireManager(user, ws, "commit meetings");                // UnauthorizedActionException
    ...
    if (fileManager.meetingTitleExists(title.trim())) {
        throw new DuplicateMeetingException(title.trim());
    }
    ...
    for (int d = 0; d < fileManager.getDepartmentCount(); d++) {     // count new tasks per department
        if (departments[d].getName().equals(live)) {
            incoming[d]++;
            if (departments[d].getPendingCount() + incoming[d] > Department.CAPACITY) {
                throw new DepartmentCapacityExceededException(live, Department.CAPACITY);
            }
        }
    }
    ...
}
''')

# ---------------------------------------------------------------- 3.3
S['exceptions'] = p('MinitAI defines 22 custom exceptions (all extend java.lang.Exception). They are thrown by the model and service classes and caught in two central places: AppServer catches them for every web request and returns {"ok":false,"exception":"Name","message":"..."}, which the GUI shows as a red message with the exception name; ConsoleMenu catches them around every menu option and prints "[Name] message". The program therefore never crashes on invalid input.') + table(
    ['Exception', 'When it is thrown', 'Where it is caught / handled'], [
        ['InvalidCredentialsException', 'Wrong username or password', 'AppServer /api/login (Figure 13); ConsoleMenu login'],
        ['InvalidRegistrationException', 'Password under 6 characters, taken or invalid username, bad full name', 'AppServer /api/register; ConsoleMenu register'],
        ['UnauthorizedActionException', 'A role does something it may not (employee deletes a task, guest edits, supervisor outside their department)', 'AppServer (HTTP 403); ConsoleMenu (Figure 12)'],
        ['DepartmentCapacityExceededException', 'A department would have more than 5 open tasks', 'Review screen toast (Figure 14); ConsoleMenu option 8 prints capacity advice'],
        ['DuplicateMeetingException', 'A meeting title already exists (case-insensitive)', 'AppServer /api/meetings/commit; ConsoleMenu'],
        ['InvalidTranscriptException', 'Transcript blank or shorter than 15 characters', 'AppServer /api/ai/analyze; ConsoleMenu option 8'],
        ['InvalidMeetingException', 'Bad date or title, no tasks, past date for a planned meeting, link not https://', 'AppServer; ConsoleMenu'],
        ['MeetingNotFoundException', 'Unknown meeting id (e.g. M-99)', 'AppServer reports; ConsoleMenu option 6 (Figure 12)'],
        ['TaskNotFoundException', 'Unknown or hidden task id (e.g. T-999)', 'AppServer (HTTP 404); ConsoleMenu option 5 (Figure 12)'],
        ['AIServiceException', 'No API key, no internet or a bad AI reply (thrown only by AIHelper)', 'IlmuAiService, MeetingAssistant, AssistantAgent, CapacityAdvisor, MeetingPlanner, SubmissionReviewer, AppServer: fallback message + offline result (Figure 15)'],
        ['InvalidAudioException', 'Empty or silent audio chunk, unsupported language', 'AppServer /api/asr/transcribe'],
        ['InvalidQuestionException', 'Ask MinitAI / Lambtae question blank or too long', 'AppServer /api/ask; ConsoleMenu option 11'],
        ['InvalidDepartmentNameException, DepartmentNotFoundException', 'Blank, duplicate or too long department name; unknown department key', 'AppServer /api/departments/rename and /api/tasks/move'],
        ['TeamNotFoundException, InvalidTeamException', 'Wrong invite code; already a member, owner leaves, bad team name', 'AppServer /api/teams/join; ConsoleMenu option 12'],
        ['NoCompanyException', 'The user left their only company', 'ConsoleMenu returns to the main menu'],
        ['InvalidMessageException', 'Blank or too long message or comment', 'AppServer /api/channel and comments; ConsoleMenu'],
        ['InvalidActionException', 'An assistant action is no longer valid (task already done)', 'AppServer /api/assistant/act (HTTP 409)'],
        ['InvalidSubmissionException, SubmissionNotFoundException', 'Empty work, task already done or not yours; unknown submission id', 'AppServer /api/work/...; ConsoleMenu options 25 and 26'],
        ['WorkspaceSaveException', 'A .txt file cannot be read or written', 'AppServer; the draft is kept so the user can retry'],
    ], ['27%', '38%', '35%'])

# ---------------------------------------------------------------- 3.4
S['fileio'] = p(
    '<b>Saving.</b> FileManager rewrites a whole file from its array after every change (for example saveTasks() writes one line '
    'per task from tasks[0] to tasks[taskCount-1]). Text fields are escaped first: "|" becomes "/" and a line break becomes "\\n". '
    'A meeting save touches several files (meetings, tasks, history, messages), so WorkspaceWrites first writes them to a '
    '.minitai-pending folder and then replaces the real files; if the program stops in the middle, the next start finishes the '
    'save, so the files never disagree. Generated reports are written by ReportGenerator to reports/meeting_&lt;id&gt;.txt and '
    'reports/summary_&lt;time&gt;.txt, and every AI reply is appended to ai_log.txt.')
S['fileio'] += p(
    '<b>Loading and restoring.</b> When AppServer starts, ConfigLoader reads config.txt, FileManager reads users.txt and the '
    'workspace files, and TeamStore reads teams.txt and team_members.txt. Each line is split on "|" (split("\\\\|", -1)), the '
    'fields are unescaped and the correct object is rebuilt: Task.fromType() creates an UrgentTask, ClientDeliverable or '
    'RoutineTask from the type column, and User.create() creates the right User subclass. Missing optional columns from older '
    'files get defaults (for example a missing due date becomes meeting date + deadline days), so old data still loads. '
    'Figures 18 and 19 show the data after a restart.')
S['fileio'] += code('''
// FileManager.java
public void saveTasks() {
    String[] lines = new String[taskCount];
    for (int i = 0; i < taskCount; i++) {
        Task t = tasks[i];
        lines[i] = escape(t.getTaskId()) + "|" + escape(t.getTitle()) + "|" + escape(t.getDescription())
                + "|" + escape(t.getDepartmentName()) + "|" + escape(t.getMeetingId())
                + "|" + escape(t.getStatus()) + "|" + t.getDeadlineDays() + "|" + t.getTaskType()
                + "|" + escape(t.getNotes()) + "|" + t.getDueDate() + "|" + t.getCompletedDate()
                + "|" + escape(t.getAssignee());
    }
    writeLines(TASKS_FILE, lines, taskCount);
}

private void loadTasks() {
    String[] lines = readLines(TASKS_FILE);
    for (int i = 0; i < lines.length; i++) {
        String[] parts = lines[i].split("\\\\|", -1);
        if (parts.length >= 8) {
            tasks[taskCount] = Task.fromType(parts[7].trim(), parts[0], parts[1], unescape(parts[2]),
                    parts[3], parts[4], deadlineDays, status, notes);       // polymorphic rebuild
            ...
            taskCount++;
        }
    }
}
''')

# ---------------------------------------------------------------- 3.5
S['frontend'] = p(
    '<b>Frontend tool:</b> HTML, CSS and JavaScript (no framework), served by the Java backend at http://localhost:8090, plus a '
    'Chrome side-panel extension (Manifest V3) for capturing online meetings. The interface is available in English, Bahasa '
    'Melayu and Chinese, with a light and a dark theme.')
S['frontend'] += p('<b>Main screens and navigation.</b> After signing in (Figure 1), a sidebar on every page links to the screens the user\'s role allows, and a switcher at the top changes between the company and the Personal workspace:')
S['frontend'] += ul([
    '<b>Dashboard</b>: today\'s focus (overdue, due today, next 7 days), department load, next planned meeting, recent meetings (Figures 2 and 11).',
    '<b>New meeting</b>: online meeting (Chrome extension), paste or upload a .txt, or microphone (Figure 3), then <b>Review</b>: editable minutes and AI-recommended tasks with department, type, due date and owner (Figure 4).',
    '<b>Meeting history</b>: saved minutes, transcript and tasks, share follow-up, export report (Figure 5).',
    '<b>Department board</b>: one lane per department with at most 5 open tasks, task details, comments and history (Figure 6).',
    '<b>Ask MinitAI</b> (Figure 7), <b>Lambtae</b> assistant on every page (Figure 8), <b>Insights</b> (Figure 9), <b>Team</b> page with channel, members and invite code (Figure 10), <b>Submission reviews</b> and <b>My tasks</b>.',
])
S['frontend'] += p(
    '<b>Connection to the Java backend.</b> The pages contain no business logic or data. Every action calls the Java REST API '
    'with fetch() and JSON (for example POST /api/ai/analyze, POST /api/meetings/commit, GET /api/dashboard, POST '
    '/api/tasks/toggle). AppServer (com.sun.net.httpserver.HttpServer) checks the signed-in session, passes the request to '
    'WorkspaceService and returns JSON; an exception comes back as {"ok":false,"exception":"...","message":"..."} and the page '
    'shows its name. The Chrome extension calls the same API, so the browser, the extension and the Scanner menu all use the '
    'same Java rules and the same .txt files.')

# ---------------------------------------------------------------- 3.6
S['ai'] = p(
    'MinitAI uses <b>ILMU AI</b> (model ilmu-v3.1 for text and ilmu-asr-v4.2 for speech). Every request goes through one class, '
    '<b>AIHelper</b>, and its method <b>String ask(String prompt)</b> (speech uses AIHelper.transcribe). AIHelper reads the API key '
    'from config.txt (never from source code or GitHub), sends the request with java.net.HttpURLConnection, builds and reads the '
    'JSON with String methods (indexOf, substring) and appends every reply shown to a user to ai_log.txt (Figure 17). If the key '
    'or the internet is missing it throws AIServiceException; the caller shows a clear fallback message and uses an offline '
    'Java parser, so the rest of the program keeps working (Figure 15).')
S['ai'] += p('The AI is used for:')
S['ai'] += ul([
    '<b>Meeting analysis</b> (IlmuAiService): formal minutes, action items with department, type, due date and suggested owner, and earlier tasks the meeting reports as done.',
    '<b>Speech to text</b> (IlmuAsrService): live microphone transcription in 5-second chunks, cleaned in Java (silence gate, overlap removal, name correction).',
    '<b>Ask MinitAI</b> (MeetingAssistant) and the <b>Lambtae</b> assistant (AssistantAgent): answers only from the user\'s own meetings and tasks. Java removes any answer that cites a task or meeting id that does not exist.',
    '<b>Work review</b> (SubmissionReviewer): scores handed-in work against the department\'s review criteria; <b>capacity advice</b> (CapacityAdvisor) and <b>agenda / weekly report</b> drafts (MeetingPlanner).',
])
S['ai'] += code('''
// AIHelper.java (shortened)
public String ask(String prompt) throws AIServiceException {
    if (!isConfigured()) throw new AIServiceException("No ILMU_API_KEY found in config.txt.");
    String requestJson = "{\\"model\\":\\"" + escapeJson(model) + "\\",\\"temperature\\":0.2,"
            + "\\"messages\\":[{\\"role\\":\\"user\\",\\"content\\":\\"" + escapeJson(prompt) + "\\"}]}";
    String responseJson = post(chatUrl, "application/json; charset=utf-8",
                               requestJson.getBytes(StandardCharsets.UTF_8));   // HttpURLConnection
    int messageIndex = responseJson.indexOf("\\"message\\"");
    String content = extractStringField(responseJson, "content", messageIndex);  // indexOf / substring
    if (content == null || content.trim().isEmpty())
        throw new AIServiceException("ILMU AI returned no reply text.");
    logReply("ask() model=" + model, content);                                    // ai_log.txt
    return content.trim();
}
''')
S['ai'] += p('<b>Example input and output (Ask MinitAI, Figure 7).</b>')
S['ai'] += table(['Input (question)', 'Output (ILMU AI answer shown by MinitAI)'], [[
    'When is the client pitch slides deadline and who should prepare it?',
    'Based on the records, the client pitch slides deadline is Friday, December 11, 2026, and the Marketing team should prepare it. This is mentioned in both the meeting minutes [M-5] and the task record [T-14]. Ahmad Fariz emphasized that "marketing kena settle slides by Friday lah" [M-5 #1]. Task T-14 shows "Finalize client pitch presentation slides" is assigned to Marketing with a due date of 2026-12-13 (Sunday), but the meeting transcript indicates Friday as the deadline [T-14].'
]], ['35%', '65%'])
S['ai'] += p('<b>Example input and output (meeting analysis, Figure 4).</b> Input transcript (Manglish): "Eh boss, next week punya client pitch tu, marketing kena settle slides by Friday lah, finance check budget sekali, engineering fix login bug asap. ..." Output: formal minutes with agenda, discussion and action items, and six tasks, for example "Fix login bug" (Engineering, URGENT, due 2026-12-11), "Finalize client pitch presentation slides" (Marketing, CLIENT) and "Arrange halal-certified catering" (Operations, CLIENT).')

# ---------------------------------------------------------------- 4
S['shots_intro'] = p('Figures 1 to 19 were captured from the running system on 8 December 2026 (web GUI in Chrome, Scanner menu in the console, and the generated files). Figures 13 to 15 show custom exceptions, Figures 16 and 17 generated files, and Figures 18 and 19 the data reloaded after a restart.')
FIGS = [
    ('fig01-signin.jpg', 'Sign-in page (login, register, demo quick login, guest access)'),
    ('fig02-dashboard.jpg', 'Management dashboard: today\'s focus, department load and next meeting'),
    ('fig03-new-meeting.jpg', 'New meeting: transcript pasted (BM / English / Manglish), title, date, language and participants'),
    ('fig04-review.jpg', 'Review screen: formal minutes drafted by ILMU AI (keywords highlighted) and AI-recommended tasks to edit before saving'),
    ('fig05-history-report.jpg', 'Meeting history after saving, and "Report Saved" after Export Meeting Report (reports/meeting_M-5.txt)'),
    ('fig06-board.jpg', 'Department board: one lane per department, at most 5 open tasks each'),
    ('fig07-ask.jpg', 'Ask MinitAI: AI answer with cited sources [M-5], [T-14] and the exact transcript line'),
    ('fig08-lambtae.jpg', 'Lambtae assistant: AI answer about tasks without an owner, with one-click actions'),
    ('fig09-insights.jpg', 'Insights: completion, on-time rate, overdue and average time per department'),
    ('fig10-team.jpg', 'Company page: #general channel, invite code, members with positions and departments'),
    ('fig11-employee.jpg', 'Employee view (staff): only their own work and department, no management functions'),
    ('fig14-console-rules.png', 'Scanner text menu: UnauthorizedActionException, TaskNotFoundException, MeetingNotFoundException and invalid input handled without crashing'),
    ('fig12-invalid-credentials.jpg', 'InvalidCredentialsException after a wrong password'),
    ('fig13-capacity.jpg', 'DepartmentCapacityExceededException: Operations already has 5 open tasks; the review screen also suggests fixes'),
    ('fig15-ai-fallback.png', 'AIServiceException: no API key in config.txt, a clear fallback message and the offline parser keep the program working'),
    ('fig16-report-file.png', 'Generated output file reports/meeting_M-5.txt'),
    ('fig19-ai-log.png', 'ai_log.txt: every AI reply shown to a user is logged'),
    ('fig17-after-restart.jpg', 'After restarting the server: the dashboard reloads 5 meetings and the new tasks from the .txt files'),
    ('fig18-tasks-file.png', 'After restart: server log and the tasks.txt rows of meeting M-5'),
]
S['shots'] = ''.join(img(f, 600) + CAP(f'Figure {i + 1}: {cap}') for i, (f, cap) in enumerate(FIGS))

# ---------------------------------------------------------------- 5
S['checklist'] = p('Show where each requirement is demonstrated in the project:') + table(
    ['#', 'Requirement', 'Done?', 'Evidence (Figure / section)'], [
        ['1', 'Backend written in Java', 'Yes', 'Sections 2.2, 3.2; 90 Java classes in minitai/src; Figures 12, 15'],
        ['2', 'GUI frontend connected to the backend', 'Yes', 'Section 3.5; Figures 1 to 11, 13, 14'],
        ['3', 'Plain arrays with counters (no Collections)', 'Yes', 'Section 3.1; Diagram 2.1b'],
        ['4', 'Inheritance and polymorphism', 'Yes', 'Section 2.3; Diagram 2.1a (6 abstract parents, 16 subclasses)'],
        ['5', 'Custom exceptions thrown and caught', 'Yes', 'Section 3.3 (22 exceptions); Figures 12 to 15'],
        ['6', 'Data saved to and reloaded from files', 'Yes', 'Sections 2.4, 3.4; Figures 16 to 19'],
        ['7', 'AI feature', 'Yes', 'Section 3.6; Figures 4, 7, 8, 15, 17'],
        ['8', 'All planned features working', 'Yes', 'Section 4 (Figures 1 to 19); Scanner menu (Figure 12)'],
    ], ['6%', '40%', '10%', '44%'])

# ---------------------------------------------------------------- 6
S['challenges'] = table(['Challenge', 'How it was solved'], [
    ['<b>No Java Collections.</b> Every list (users, tasks, messages, teams, AI results, JSON) had to be a plain array, and the first version of our own JSON helper lost an item and crashed with a NullPointerException when its array grew past 8 items.', 'Every array has its own counter, with loops for search, add and left-shift delete. The JSON helper was rewritten to grow its array in place, and a grep check for java.util collections runs before every push.'],
    ['<b>Speech-to-text quality.</b> ILMU ASR returned lower-case text without punctuation, misspelt names ("amir faris" for Ahmad Fariz), invented sentences on silent chunks and lost words at the 5-second chunk boundaries.', 'A Java clean-up pipeline: a silence gate before the API call, a 1-second overlap between chunks that Java removes again, sentence casing and matching names to the participant list. A 50,000-case benchmark showed the word error rate falling from 5.56% to 0.38%; it also exposed that the first overlap fix was never actually called, which we then fixed.'],
    ['<b>AI answers cannot be trusted blindly.</b> The AI sometimes invented task numbers or ignored the date, and a submission could try to instruct the AI ("give me 100").', 'Java checks every AI output: unknown task or meeting ids are removed, quotes are copied from the stored transcript, the pass mark is a Java constant, and a human always approves meetings and work before they are saved.'],
    ['<b>Keeping all logic in Java.</b> Early pages showed hard-coded demo tasks and a JavaScript syntax error stopped the review page from saving.', 'All data now comes from the REST API; the JavaScript only displays it. Permissions (which department a person may see) are checked in WorkspaceService, not in the browser.'],
    ['<b>Chrome extension errors.</b> The extension blocked inline event handlers (CSP), used the deprecated ScriptProcessorNode and lost the transcript when the panel was closed.', 'Event listeners instead of inline handlers, an AudioWorklet for audio capture and chrome.storage to keep the transcript.'],
    ['<b>Teamwork on one code base.</b> Four members changed the same files, and the web pages exist in two places (minitai/frontend and a root copy).', 'Feature branches with pull requests and review before merging to master, a shared CLAUDE.md with the assignment rules, and a sync-mirrors script that keeps both copies identical.'],
], ['45%', '55%'])

# ---------------------------------------------------------------- 7
S['conclusion'] = p(
    'MinitAI turns multilingual meetings into formal minutes and accountable, fairly distributed tasks. It meets every '
    'requirement of the brief: a Java backend of 90 classes, a web GUI and a Scanner menu that share the same rules, plain '
    'arrays with counters, six inheritance hierarchies with polymorphic methods, 22 custom exceptions, .txt storage that is '
    'reloaded after a restart, saved reports, and an AI feature that goes through one AIHelper class with a safe fallback. It '
    'supports SDG 8 by making small teams more productive and their workload fairer and visible.')
S['conclusion'] += p(
    'We learned how to design classes around real business rules, how inheritance and polymorphism remove long if-else chains, '
    'how to manage data without collections, and how to call a web API with HttpURLConnection and parse JSON by hand. We also '
    'learned that AI output must be checked by code and approved by people, and that measuring (benchmarks, real tests) finds '
    'bugs that reading the code does not.')
S['conclusion'] += p(
    '<b>Future improvements:</b> a database instead of text files for larger companies; calendar and e-mail integration that '
    'sends reminders automatically; speaker identification from voice; a mobile app; and publishing the Chrome extension so it '
    'can connect to the hosted version.')

# ---------------------------------------------------------------- 8
S['contrib'] = table(['Member name', 'Matric No.', 'Tasks / classes completed'], [
    ['Chew Chee Kin (Leader)', '26006069', 'Project lead and system architecture; AppServer REST API and WebSessions; WorkspaceService business rules; AIHelper and the ILMU AI integration (IlmuAiService, IlmuAsrService, AsrTextNormalizer, MeetingAssistant, AssistantAgent); Chrome extension; integration testing and repository management.'],
    ['Ho Jin Xian', '24083966', 'Model layer and inheritance: Task, UrgentTask, ClientDeliverable, RoutineTask, User, MeetingHost, DepartmentLead, GuestUser, Meeting, Department; the custom exception classes; FileManager text-file storage with plain arrays and counters; ConfigLoader.'],
    ['Joy-Elle Abigail Andy', '25001841', 'Web GUI (HTML, CSS, JavaScript): sign-in, dashboard, new meeting, review, history, board and insights pages, design system and EN / BM / Chinese translations; ReportGenerator and report formats; ProductivityAnalyzer and InsightsReport.'],
    ['Amir Hazriq', '22001124', 'ConsoleMenu (Scanner text menu and input validation); company features: Workspace subclasses, CompanyRole subclasses, Team, TeamMember, TeamStore, Message, ChannelMessage, TaskComment; work review (Submission, Review, AIReview, HumanReview, SubmissionReviewer); exception test cases and the video demo script.'],
], ['24%', '14%', '62%'])

# ---------------------------------------------------------------- 9
REFS = [
    'Fowler, M. (2003). <i>UML distilled: A brief guide to the standard object modeling language</i> (3rd ed.). Addison-Wesley.',
    'Google. (2026). <i>chrome.sidePanel</i>. Chrome for Developers. https://developer.chrome.com/docs/extensions/reference/api/sidePanel',
    'Liang, Y. D. (2019). <i>Introduction to Java programming and data structures, comprehensive version</i> (12th ed.). Pearson.',
    'MDN Web Docs. (2026). <i>AudioWorklet</i>. Mozilla. https://developer.mozilla.org/en-US/docs/Web/API/AudioWorklet',
    'MDN Web Docs. (2026). <i>Using the Fetch API</i>. Mozilla. https://developer.mozilla.org/en-US/docs/Web/API/Fetch_API/Using_Fetch',
    'Oracle. (2021). <i>Class HttpURLConnection</i>. Java SE 17 API specification. https://docs.oracle.com/en/java/javase/17/docs/api/java.base/java/net/HttpURLConnection.html',
    'Oracle. (2021). <i>Package com.sun.net.httpserver</i>. Java SE 17 API specification. https://docs.oracle.com/en/java/javase/17/docs/api/jdk.httpserver/com/sun/net/httpserver/package-summary.html',
    'Oracle. (2021). <i>Class Scanner</i>. Java SE 17 API specification. https://docs.oracle.com/en/java/javase/17/docs/api/java.base/java/util/Scanner.html',
    'United Nations. (n.d.). <i>Goal 8: Promote sustained, inclusive and sustainable economic growth, full and productive employment and decent work for all</i>. https://sdgs.un.org/goals/goal8',
    'YTL AI Labs. (2026). <i>ILMU AI API</i> [Large language model and speech recognition API]. https://api.ilmu.ai',
]
S['refs'] = ol(REFS)

# ---------------------------------------------------------------- output
order = list(S.keys())
page = ['<!DOCTYPE html><html><head><meta charset="utf-8"><title>MinitAI report chunks</title>',
        '<style>body{font-family:Arial;max-width:900px;margin:20px auto} .bar{position:sticky;top:0;background:#fff;padding:8px;border-bottom:2px solid #333;z-index:9}',
        '.bar button{margin:2px;font-size:12px} .chunk{border:1px dashed #999;margin:18px 0;padding:10px} .chunk h6{margin:0 0 6px;color:#900;font-size:12px}</style></head><body>',
        '<div class="bar" id="bar"><span id="st">ready</span><br>']
for k in order:
    page.append(f'<button id="b-{k}" onclick="cp(\'{k}\')">{k}</button>')
page.append('</div>')
for k in order:
    page.append(f'<div class="chunk"><h6>{k}</h6><div id="c-{k}">{S[k]}</div></div>')
page.append('''<script>
async function cp(k){
  const el=document.getElementById('c-'+k);
  const htmlStr='<meta charset="utf-8">'+el.innerHTML;
  try{
    await navigator.clipboard.write([new ClipboardItem({'text/html':new Blob([htmlStr],{type:'text/html'}),'text/plain':new Blob([el.innerText],{type:'text/plain'})})]);
    document.getElementById('st').textContent='copied '+k;
  }catch(e){
    const r=document.createRange(); r.selectNodeContents(el); const s=getSelection(); s.removeAllRanges(); s.addRange(r);
    const ok=document.execCommand('copy'); s.removeAllRanges();
    document.getElementById('st').textContent=(ok?'copied(exec) ':'FAILED ')+k+' '+e;
  }
}
</script></body></html>''')
open(os.path.join(HERE, 'report-chunks.html'), 'w', encoding='utf-8').write('\n'.join(page))
open(os.path.join(HERE, 'objectives.txt'), 'w', encoding='utf-8').write('\n'.join(OBJECTIVES))
print('chunks:', ', '.join(order))
