# MinitAI 🇲🇾 — Meeting Minutes & AI Task Segregation Dashboard

MinitAI is a Microsoft Teams-inspired enterprise productivity suite for Malaysian businesses. It captures meetings in `ms-MY / English / Manglish / 中文`, formalizes the transcript into structured meeting minutes, and segregates the extracted action items into four department task boards (Marketing, Finance, Engineering, Operations) — all reviewed by a human before committing to the Java backend.

## Evaluator walkthrough

Install a JDK 17 or newer and check that `java -version` and `javac -version` run. In a terminal opened at the project root, run:

~~~sh
cd minitai
javac --release 17 -encoding UTF-8 -d out -sourcepath src src/minitai/server/AppServer.java
java -cp out minitai.server.AppServer
~~~

Open [MinitAI](http://localhost:8090). The same process starts the Scanner menu. On Windows, the project-root start-minitai.bat also opens the app. Choose `0` in that menu to stop. Offline startup needs no configuration. For live ILMU transcription and drafting, copy `config.example.txt` to `config.txt` inside `minitai/` and set `ILMU_API_KEY`. Keep that file private. The web app follows the configured `SERVER_PORT`.

### Demo sign-ins

These are the default credentials and company roles for a fresh demo setup.

| Username | Password | Company role |
| --- | --- | --- |
| `admin` | `admin123` | Management, with access to all departments |
| `lead` | `lead123` | Marketing supervisor |
| `staff` | `staff123` | Marketing employee |

Use **Demo Quick Login** to sign in as `admin`, or **Login as guest** for read-only access to the sample company without a password.

1. Open the workspace switcher and choose your intended destination. Every account has a private **Personal** workspace. Company members see the companies they belong to. Company management can capture and review across departments, and supervisors can create tasks for their department. Employees can capture in Personal and submit their assigned company tasks for review.
2. In **New meeting**, choose **Paste or upload** and paste the two lines below. Start with an empty department or use Personal. Give the meeting a unique title and continue to review.

~~~text
Aina: Marketing kena siapkan slides untuk client pitch by Friday, ya.
Aina: Saya akan check the final slides sebelum kita hantar kepada client.
~~~

3. Check the minutes and the Marketing task. In a company, select an available member as owner. Confirm the date in the date picker and verify the destination by the save button. Click **Approve and save meeting**. The saved meeting opens in History. Use its follow-up action to prepare a message for the department, or open the Board to track the task.
4. To try the Chrome companion, leave the server at **http://localhost:8090**. Open `chrome://extensions`, enable **Developer mode**, and select **Load unpacked** → `minitai/chrome-extension/`. Open the side panel and sign in to capture or hand off to the web app. The companion uses port 8090 for its API and handoff. This build includes a stable extension ID. If Chrome lists both an older development copy and this copy, disable the old copy and sign in again.

The server serves `minitai/frontend/` and the Chrome companion lives in `minitai/chrome-extension/`. Edit those canonical directories. Run `powershell -ExecutionPolicy Bypass -File sync-mirrors.ps1` at the project root to refresh the root copies. In NetBeans, use `minitai/src` as the source folder, `minitai.server.AppServer` as the main class, and `minitai/` as the working directory.

## Local data, sign-in and recovery

- **Web and Chrome sign-in.** The server listens on IPv4 loopback and accepts localhost and 127.0.0.1 at its configured port. The web app and companion use expiring bearer sessions issued by Java. Sign-out revokes the current session, and a server restart revokes all sessions. The default lifetime is eight hours, configurable downwards with SESSION_TTL_SECONDS. Older accounts keep their existing passwords and Java upgrades the stored hash on successful sign-in. Newly created accounts use salted PBKDF2.
- **Drafts.** Capture and review drafts are stored in the current browser or companion, scoped to the account and workspace. They expire after 24 hours and are removed on the next use of that surface. A companion handoff can be picked up within 10 minutes. A session timeout keeps an unsaved draft available to the same account until the draft expires. Use **Discard draft**, the companion's clear button or sign out to clear the corresponding local copies. Older browser drafts without an account or workspace are removed on first use. Approved output is stored by the Java server.
- **Provider content.** Live recording sends audio to ILMU for transcription. Analyze sends the transcript, title, participant names and eligible earlier tasks when ILMU is configured. The optional browser speech recognizer uses Chrome's Web Speech service and Java logs its recognized text. The raw capture and edited drafts stay on this device until the corresponding processing or save action.
- **Saved output and logs.** The default company stores meetings, tasks and related files in the minitai/ directory. Additional companies and Personal workspaces use teams/T-n/ and personal/<username>/. Delete unwanted tasks in the workspace. To clear complete meeting history or the local ai_log.txt, stop the app, back up its workspace folder and remove the relevant files. Removing meeting records alone leaves separate task and review records. Reply logging includes returned text and fallback notices. New entries omit copies of AI prompts. Delete the old log if you need to remove copies written by older versions.
- **Save recovery.** Meeting commits and human decisions stage file replacements inside .minitai-pending/ in their workspace. commit.txt lists the staged .txt names to publish. Java completes an interrupted publication before loading the workspace. Leave this folder in place until recovery finishes. If saving fails, leave the draft available, correct the workspace folder problem and retry.
- **Text encoding.** Newly written data and reports use UTF-8. The reader accepts a UTF-8 BOM and falls back to the machine's legacy encoding when bytes cannot decode as UTF-8. When moving old data from another Windows locale, use -Dminitai.legacyCharset=windows-1252 or the actual source charset before -cp. The next successful save rewrites the affected file in UTF-8. Back up old logs before upgrading to keep legacy log bytes separate.

## Regression checks

From minitai/, compile and run these checks with JDK 17+ and Node.js 18+.

~~~sh
javac --release 17 -encoding UTF-8 -d out -sourcepath src src/minitai/server/AppServer.java src/minitai/service/AsrAccuracyBenchmark.java
node tests/regression.cjs out
java -cp out minitai.service.AsrAccuracyBenchmark
~~~

The regression script uses disposable fixtures and a temporary local port. The 50,000-case ASR check uses synthetic transcript errors and scores post-processing in English, Bahasa Melayu, Manglish and Chinese. It measures changes to the supplied text.

### Real-audio evaluation plan

Use 12 recordings of about one minute with informed consent, three each in English, Bahasa Melayu, Manglish and Chinese. Include a clean single speaker, a two-person handover and a noisy or overlapping discussion per language. Put known names, an assigned owner and a deadline in each scenario. Agree with speakers before sending the recordings to ILMU. Keep audio access limited to the evaluation team and delete it after scoring.

Have two listeners verify the reference transcripts and label the expected names, owners and dates. Run the recordings through the same capture settings and ASR configuration used in the app. Compare raw output and post-processed output using word error rate for English, Bahasa Melayu and Manglish, and character error rate for Chinese. Report counts and exact-match rates for names, owners and normalized deadline dates. Record missing and incorrectly attributed fields separately. This evaluation has not been run for this change.

## Assignment Rules — How MinitAI Meets Them

| Rule | Where |
|------|-------|
| Java backend for all logic, GUI frontend | `minitai/src/minitai/**` (Java), `minitai/frontend/` (HTML/CSS/JS GUI that only calls the REST API) |
| ≥10 classes, Week 1–10 topics | 66 classes: models, services, storage, console, server, 18 custom exceptions |
| Text menu with `Scanner` | `console/ConsoleMenu.java` — login/register, role-based menus, input validation loops |
| Plain arrays + `int` counters, no Java Collections | `FileManager` (`User[]`, `Meeting[]`, `Task[]`, `Department[]`, `Message[]` + counters), `TeamStore` (`Team[]`), `Team` (`TeamMember[]`), `WorkspaceService` (opened `Workspace[]`), `FileManager` task history (`TaskEvent[]`), `InsightsReport` / `CapacityCheck` (2D `int` arrays, parallel `String[]` names), `Department.tasks[]`, `ConfigLoader` parallel arrays; loops for search/add/delete (left-shift); selection sort for Today's focus (`getOpenTasksByDueDate`); score arrays for Ask MinitAI retrieval |
| Inheritance & polymorphism | `Task` → `UrgentTask` / `ClientDeliverable` / `RoutineTask` (`calculatePriorityScore()`, `getDeadlineWarning()` — both use the shared due-date helpers `urgencyBonus()` / `commonDeadlineWarning()` in `Task`); `User` → `MeetingHost` / `DepartmentLead` / `GuestUser` (`canManageMeetings()`, `canEditTasks()`, `canCreateTeams()`, `isGuest()`, `getRole()`, `getWelcomeMessage()`); `Workspace` → `PersonalWorkspace` / `TeamWorkspace` / `SampleWorkspace` (`canView()`, `canEdit()`, `canManage()`, `roleOf()`, `hasChannel()`, `getReportPrefix()`, `manageRefusal()`); `Message` → `ChannelMessage` / `TaskComment` (`getKind()`, `getThreadId()`, `getThreadLabel()`) |
| In-app assistant (Lambtae) | `AssistantAgent` (prompt, checks, keyword router), `AssistantContext` (parallel arrays snapshot + selection sort of open tasks), `AssistantReply` (fixed-size arrays for links / actions / sources), `ChatTurn` + `FileManager` chat arrays (left shift keeps 40 lines per person) |
| Reports + analysis with arrays | `ProductivityAnalyzer` → `InsightsReport` (per department / person / meeting counts in 2D `int` arrays; rates and averages computed in Java), `CapacityAdvisor` → `CapacityCheck` (pending / incoming / closing / projected per department), `FollowUpMessageBuilder` (share text, EN/BM) |
| Custom exceptions | `AIServiceException`, `DepartmentCapacityExceededException`, `DuplicateMeetingException`, `InvalidTranscriptException`, `InvalidAudioException`, `InvalidCredentialsException`, `InvalidRegistrationException`, `InvalidMeetingException`, `MeetingNotFoundException`, `TaskNotFoundException`, `UnauthorizedActionException`, `InvalidDepartmentNameException`, `DepartmentNotFoundException`, `InvalidQuestionException`, `TeamNotFoundException`, `InvalidTeamException`, `InvalidMessageException`, `InvalidActionException` |
| Text-file persistence, reload on restart | `users.txt`, `teams.txt`, `team_members.txt`, and per workspace `departments.txt`, `meetings.txt`, `tasks.txt`, `messages.txt` (formats below) |
| Reports saved to file | `ReportGenerator` → `reports/meeting_<id>.txt`, `reports/summary_<timestamp>.txt` (GUI buttons + console options 6/7) |
| One AI helper class | `service/AIHelper.java` — `String ask(String prompt)` (and `transcribe(...)` for speech); **every** AI request goes through it: meeting analysis + owners + follow-up detection (`IlmuAiService`), Ask MinitAI (`MeetingAssistant`), capacity advice (`CapacityAdvisor`) and Lambtae (`AssistantAgent`) |
| `HttpURLConnection` + String-based JSON | `AIHelper.post()` uses `java.net.HttpURLConnection`; JSON built with string concatenation + `escapeJson`, parsed with `indexOf`/`substring` (`extractStringField`) |
| API key from `config.txt` | `storage/ConfigLoader.java` reads `config.txt`; `config.example.txt` documents the setup |
| Fallback: `AIServiceException` | Thrown by `AIHelper` (no key / no internet / bad reply); caught in `IlmuAiService` (offline parser + offline follow-up matching + clear `fallbackMessage`), `MeetingAssistant` (shows the matching records) and `AppServer` (speech) — the rest keeps working |
| AI log | Every AI reply shown to a user is appended to `ai_log.txt` (fallbacks are logged too, and so are lines from the optional browser speech recognition, via `POST /api/asr/browser-log` → `AIHelper.logExternalReply`) |
| ASR reply parsing | `AIHelper.extractTranscript()` reads the speech-to-text JSON with `indexOf`/`substring`: a top-level `"text"` wins, otherwise the `"text"` of every entry in a `"segments"` array is joined (string-aware bracket matching, no JSON library) |

## Users, Roles and Business Rules

Every user works in one **workspace** at a time: their private **Personal** workspace, or a **team** they belong to. What they may do depends on their role *in that workspace*:

| Workspace role | Can do |
|------|--------|
| **Personal (owner)** | Everything in their own workspace (meetings, tasks, reports). Nobody else can open it |
| **Team manager** | Create meetings (AI analysis + commit), delete tasks, rename departments, promote/demote and remove members, make a new invite code, plus everything a member can do |
| **Team member** | View the board / history / Today's focus, toggle task status, comment on tasks, post in the channel, ask MinitAI, export reports, leave the team |
| **Sample team viewer** (guest) | Read the sample board, history, channel and comments; every change throws `UnauthorizedActionException` |

The account role still matters:

| Account role | Can do |
|------|--------|
| **Meeting Host / Manager** | Create meetings (AI analysis + commit, confirm follow-ups), delete tasks, rename departments, toggle task status, ask MinitAI, export reports |
| **Department Lead** | View board / history / Today's focus, search, ask MinitAI, toggle task status, export reports — creating meetings, deleting tasks or renaming departments throws `UnauthorizedActionException` |
| **Guest** (`GuestUser`, "Login as guest") | Read-only tour of a built-in **sample workspace** (`minitai/demo/*.txt`: 4 history meetings, 16 tasks): view board / history / search, ask MinitAI about the sample data, export reports (saved as `reports/sample_*.txt`, header marked SAMPLE DATA). Every change (toggle, analyze, commit, delete, rename) throws `UnauthorizedActionException`. The demo files are opened by a read-only `FileManager`, so they never change. The username `guest` is reserved and cannot be registered |

- A department holds at most **5 PENDING tasks** (`DepartmentCapacityExceededException`); completed tasks do not count, and re-opening a completed task into a full department is refused.
- Meeting titles are unique, case-insensitive (`DuplicateMeetingException`).
- A transcript must have at least 15 characters (`InvalidTranscriptException`).
- Passwords need ≥ 6 characters; usernames are unique (`InvalidRegistrationException`).
- Task priority (polymorphic): URGENT `90 + bonus`, CLIENT `75 + bonus`, ROUTINE `40 + bonus`, where bonus = `10 − days left` clamped to 0–15 (days left come from the real due date, so overdue tasks rank highest).
- Every task has a real due date. A due date picked on the review screen may not be before the meeting date; otherwise it is meeting date + deadline days.
- Follow-ups: only an earlier task that is still PENDING can be closed by a later meeting, and only after the Meeting Host ticks it on the review screen. A meeting may be saved with no new tasks if it closes at least one follow-up.
- Ask MinitAI answers only from the user's own workspace (guests: the sample data); questions must be 3–500 characters (`InvalidQuestionException`).
- Teams: only a Meeting Host can **create** a team (`canCreateTeams()`; a Department Lead gets `UnauthorizedActionException`). Anyone with an account can **join** with the invite code (`TeamNotFoundException` for a wrong code, `InvalidTeamException` when already a member). Team names are 1–40 characters. The owner always stays a manager and cannot leave or be removed. A team holds at most 50 members.
- A user who is not a member of a team, or who opens someone else's Personal workspace, gets `UnauthorizedActionException` (HTTP 403).
- Messages and comments are 1–1000 characters (`InvalidMessageException`); only teams have a channel. Deleting a task deletes its comments.
- Unread counts and @mentions are computed in Java from each member's `lastReadSeq` (opening the channel marks it read).
- **Task owners:** an owner must be a person in the workspace (team members, or just you in Personal). Team managers assign anyone; a member may only take a free task or give back their own (`UnauthorizedActionException`). A member who leaves or is removed loses their open tasks (they become unassigned, written to the history).
- **Editing a saved task** (title 1–150 characters, a real due date, notes) and **moving** it to another department are for managers only; a move into a full department is refused. Every change is written to `task_history.txt`.
- **Capacity check:** the review screen and `POST /api/meetings/commit` count the department's open tasks + new tasks − tasks this meeting closes; over 5 is refused with `DepartmentCapacityExceededException` and the console prints advice.
- Usernames are 3–30 letters, digits, `.`, `_` or `-`; full names may not contain `|`, `<` or `>` (`InvalidRegistrationException`).

## Text File Formats (`minitai/`)

`meetings.txt` appends an optional seventh field with semicolon-separated department keys captured at approval. Company members can read full text for meetings within their department scope. Older unscoped company meetings keep their text for company management and remain listed for company members with their visible tasks.

`meeting_commits.txt` records `username|commitKey|payloadSHA256|meetingId` in each workspace. The receipt matches the approved draft on a retry without keeping a second copy of the meeting.

All records are one line each, fields separated by `|`. Newlines inside text are stored as `\n`; a `|` typed by a user is stored as `/`.

| File | Format |
|------|--------|
| `config.txt` | `KEY=VALUE` lines (`ILMU_API_KEY`, `ILMU_API_URL`, `ILMU_MODEL`, `ILMU_ASR_URL`, `ILMU_ASR_MODEL`, `ILMU_TTS_MODEL`, `SERVER_PORT`); `#` = comment |
| `users.txt` | `username\|password\|fullName\|role` |
| `teams.txt` | `teamId\|name\|inviteCode\|ownerUsername\|createdDate\|dataDir` (`dataDir` empty for Default team = the files in `minitai/`; other teams use `teams/T-n`) |
| `team_members.txt` | `teamId\|username\|role\|joinedDate\|lastReadSeq\|department` (role `ADMIN` = management, `SUPERVISOR` or `EMPLOYEE`; older files with `MANAGER`/`MEMBER` are read as `ADMIN`/`EMPLOYEE`; department = routing key such as `Marketing`, empty for management or someone not placed yet; `lastReadSeq` = newest channel message the member has seen) |
| `messages.txt` (in each workspace folder) | `kind\|seq\|threadId\|authorUsername\|authorName\|timestamp\|text` (kind `CHANNEL` with threadId `general`, or `TASK` with threadId = task id; timestamp `yyyy-MM-dd HH:mm`; author `minitai` = a note from MinitAI itself) |
| `personal/<username>/`, `teams/T-n/` | One folder per workspace with its own `departments.txt`, `meetings.txt`, `tasks.txt`, `messages.txt` (created on first save) |
| `departments.txt` | `routingKey\|displayName` |
| `meetings.txt` | `meetingId\|title\|date\|rawTranscript\|formalMinutes\|participant1;participant2;…` |
| `tasks.txt` | `taskId\|title\|description\|department\|meetingId\|status\|deadlineDays\|taskType\|notes\|dueDate\|completedDate\|assignee` (assignee = username of the owner, empty when nobody owns it; status `PENDING`/`COMPLETED`, type `URGENT`/`CLIENT`/`ROUTINE`, dates `yyyy-MM-dd`, completedDate empty while pending; rows without a dueDate get meeting date + deadlineDays when loaded) |
| `task_history.txt` (in each workspace folder) | `timestamp\|taskId\|username\|action\|detail` (action `CREATED`, `ASSIGNED`, `COMPLETED`, `REOPENED`, `CLOSED`, `MOVED`, `EDITED`, `DELETED`, `SUBMITTED`, `AI_REVIEWED` or `REVIEWED`; timestamp `yyyy-MM-dd HH:mm`; detail is free text such as `from M-4, owner siti`) |
| `submissions.txt` (in each workspace folder) | `id\|taskId\|username\|attempt\|submittedAt\|status\|forced\|link\|content` (id `S-n`; status `AI_CHECKING`, `AI_RETURNED`, `WAITING_REVIEW`, `RETURNED`, `APPROVED` or `SUPERSEDED`; forced `1` = sent to a manager although the AI asked for changes; content with `
` for line breaks) |
| `reviews.txt` (in each workspace folder) | `kind\|submissionId\|reviewer\|timestamp\|passed\|score\|source\|feedback\|suggestions\|checks` (kind `AI` or `HUMAN`; passed `1`/`0`; score 0-100, source `ILMU_LIVE`/`OFFLINE_FALLBACK` and checks (`OK: …` / `MISSING: …` lines) only for AI reviews; suggestions one per line) |
| `review_criteria.txt` (in each workspace folder) | `scope\|source\|updatedBy\|updatedAt\|references\|criteria` (scope `ALL` or a department name; source `ILMU_LIVE`, `OFFLINE_FALLBACK` or `MANUAL`; criteria one per line) |
| `upcoming_meetings.txt` (in each workspace folder) | `id\|title\|date\|time\|link\|participants\|agenda\|createdBy` (id `U-n`, date `yyyy-MM-dd`, time `HH:mm` or empty, link `https://…` or empty, agenda with `\n` for line breaks). Only plans from today on are shown, soonest first |
| `demo/capture_sample.txt` | Sample transcript for New meeting. The first line is the title and the remaining lines are the transcript. |
| `demo/preset_meetings.txt` | Demo history for **Load demo meetings**: `key\|title\|daysAgo\|participant1;participant2\|transcript\|formalMinutes` (`\n` = line break) |
| `demo/preset_tasks.txt` | `meetingKey\|title\|description\|department\|type\|dueOffsetDays\|state\|owner\|notes` (due date = today + offset; state `OPEN`, `DONE` on time or `LATE`; owner `1` = the manager loading it, `2`/`3` = the next team members, empty = nobody) |
| `assistant_chat.txt` (in each workspace folder) | `username\|role\|timestamp\|text\|links\|method` (role `USER`/`ASSISTANT`; links = page ids separated by `,`; method `ai` or `rules`). Each person sees only their own lines; at most 40 per person. Proposed actions are never stored |
| `ai_log.txt` | Blocks of `[yyyy-MM-dd HH:mm:ss] AI REPLY \| source` + request + reply (or `FALLBACK \| feature` + message), separated by a dashed line |
| `reports/meeting_<id>.txt` | Meeting report: details, participants, formal minutes, task table with priority and deadline warnings, progress |
| `reports/summary_<timestamp>.txt` | Department summary: per-department pending/completed/type counts (2D int array), capacity, pending tasks sorted by priority |
| `demo/departments.txt`, `demo/meetings.txt`, `demo/tasks.txt`, `demo/messages.txt`, `demo/task_history.txt` | Guest-mode sample workspace (with a sample channel and task comments), same formats as above, loaded read-only (`new FileManager("demo", true)`); its dates are shifted in memory so the newest sample meeting is always 3 days ago |
| `reports/sample_meeting_<id>.txt`, `reports/sample_summary_<timestamp>.txt` | Reports exported by a Guest from the sample data |
| `reports/team_T-n_…`, `reports/personal_<username>_…` | Reports exported from another team or a Personal workspace (Default team keeps the plain names); the report header names the workspace |

## Console Menu (Scanner)

Runs in the same console as the server. Main menu: `1 Login`, `2 Register`, `3 Login as guest (read-only sample data)`, `0 Quit`. After login:

| # | Option | Roles |
|---|--------|-------|
| 1 | View department task board | all |
| 2 | View meeting history | all |
| 3 | Search meetings | all |
| 4 | View a meeting's minutes and tasks | all |
| 5 | Mark a task completed / pending | Meeting Host, Department Lead (hidden for Guest) |
| 6 | Export a meeting report to file | all |
| 7 | Export the department summary report to file | all |
| 8 | New meeting: analyze a transcript with ILMU AI (type it or load a `.txt`), review/edit/remove tasks, commit | Meeting Host |
| 9 | Delete a task | Meeting Host |
| 10 | Today's focus: overdue, due today and due in the next 7 days | all |
| 11 | Ask MinitAI a question about past meetings (answer + cited sources) | all |
| 12 | Switch workspace (Personal / teams, with unread counts), create a team (`C`, Meeting Host) or join one with an invite code (`J`) | all except Guest |
| 13 | Team channel: the newest 15 posts and new @mentions, then write a message | team workspaces |
| 14 | Task comments: read a task's comments and add one | all (Guest read-only) |
| 15 | Team members; managers also see the invite code and can promote/demote (`P`), remove (`R`) or make a new code (`N`); anyone can leave (`L`) | team workspaces |
| 16 | My tasks (open tasks you own, most urgent first) and assign an owner to a task | all except Guest |
| 17 | Insights: completion, on-time rate, overdue and average days per department / person, and recent meetings | all |
| 18 | Share a follow-up message for a meeting or a department (EN/BM/中文 in the web app), optionally post it to the team channel | all (posting: team workspaces) |
| 19 | Edit a saved task (title, due date, notes) | managers |
| 20 | Ask Lambtae, the assistant: a chat loop; actions are listed as `[1]`, `[2]` … and run after `Y` | all (actions: who may do them) |
| 21 | Load demo meetings (4 sample meetings in EN / BM / Manglish / 中文 with tasks) | managers |
| 22 | Upcoming meetings: list; managers plan one (`p`), draft and save an agenda (`a U-n`) or remove one (`r U-n`) | all (plan / agenda / remove: managers) |
| 23 | Weekly progress report for the last 7 days, saved to `reports/` | all |
| 24 | Export the calendar (`reports/calendar_<workspace>.ics`): all open tasks, only mine, or none | all |
| 0 | Logout | all |

The menu header shows the current workspace and the user's role in it; options 5, 8 and 9 appear only when that role allows them. Option 8 also lists earlier tasks the meeting reported as done and asks which to close on commit (`Y`, `N` or numbers like `1,3`), lets you set each task's owner, and when a department would go over 5 open tasks it prints the capacity advice and returns to the review instead of losing the meeting. Option 14 also shows the task's history.

Invalid input (letters instead of numbers, out-of-range choices, unknown IDs) is caught and the menu asks again — the program never crashes.

## Screens

| # | Screen | File | What it does |
|---|--------|------|--------------|
| 1 | Login | `minitai/frontend/index.html` | Sign in / register through the Java backend (`/api/login`, `/api/register`), Demo Quick Login (admin), **Login as guest** (read-only sample workspace, yellow banner on every page) |
| 2 | Dashboard | `minitai/frontend/dashboard.html` | Zones: a **today strip** (next planned meeting with Start; *My work*: my open tasks and overdue count), **Today's focus** (overdue / due today / next 7 days, the 6 most urgent until *Show all*, Everyone / Mine, tick to complete with Undo), and a side column with the **department board preview** (how full, overdue, next task; links to its lane on the full board), **recent meetings** (x of y tasks done) and the **team channel** (unread / @mentions without marking it read). One column on phones; first-run guided tour; empty-workspace guide |
| 2b | Department board | `minitai/frontend/board.html` | The full board: one lane per department (at most 5 open tasks), task cards with type, due date, owner, Mark done / Reopen, comments, expandable priority explanation, delete (managers) and Rename departments. In the **Personal** workspace the page becomes **My tasks** with two tabs: **Personal** (lanes by due date: Overdue / Due today / Next 7 days / Later / Done, the department on each card) and **In my teams** (the tasks you own in every team, same lanes, each card naming its team; Mark done acts in that team, *Open in …* switches to it). The dashboard side panel counts Personal tasks the same way |
| 2b | Department Detail | `minitai/frontend/department.html` | Per-department page: full task breakdown with explanations, routing profile, priority formula, live capacity |
| 3 | New Meeting (capture hub) | `minitai/frontend/transcribe.html` | Starts empty with today's date; three sources in tabs: **Online meeting** (Chrome extension status + install steps; its transcript arrives here), **Paste or upload** (`.txt`, sample meeting), **Microphone** (live ILMU ASR v4.2 in 5-second chunks, EN / BM / Manglish / 中文). Right column: **upcoming meetings** (plan / start / remove), **open tasks to follow up**, **Load demo meetings**. If ILMU ASR is unavailable, an **optional** "Use browser speech recognition" button appears (Chrome Web Speech, clearly labelled as not ILMU AI; off unless clicked; every recognised line is logged to `ai_log.txt` by the backend) |
| 4 | Human-in-the-Loop Review | `minitai/frontend/review.html` | Editable **meeting title + participants** above the minutes, editable formal minutes with **AI keyword highlighting** (participants/departments/deadlines), AI-recommended task rows with **how-to-do-it notes** and a **due-date picker**, and **earlier tasks reported done** (with the quoted evidence) to confirm before commit |
| 6 | Ask MinitAI | `minitai/frontend/ask.html` | Ask about past meetings in BM or English; answer with cited `[M-x]`/`[T-x]` sources that open the meeting history; example questions |
| 7 | Team | `minitai/frontend/team.html` | The team's `#general` channel (live, @mentions highlighted, task/meeting ids link to the history), "You were mentioned" strip, member list with roles; managers see the invite code (copy / new code) and can promote, demote or remove members. Below: your workspaces, **Create a team** (Meeting Host) and **Join a team** with an invite code |
| 9 | Lambtae (every page) | `app.js` `MinitAIHelper` | The suitcase in the bottom-right corner opens the assistant: starter questions for your role, answers with sources (`T-n` opens the task panel, `M-n` the meeting), page links and one-click actions; **Ask Lambtae** appears next to text you highlight. Hidden on New meeting / Review, which keep their own bar there |
| 8 | Insights | `minitai/frontend/insights.html` | Totals line (completion, on time, overdue, average days), a per-department table and a per-person table with one-colour meters, and how much of each recent meeting's actions are done; export the summary report |
| 5 | Meeting History & Archive | `minitai/frontend/history.html` | Live archive from `/api/meetings` (search runs in Java), Export Meeting Report button: master-detail list with formal minutes, participant chips, original transcript accordion, and task outcomes with how-to notes |

Task cards on the Dashboard and Department pages show the task's **owner** and have a button that opens the **task panel**: owner (assign / take / give back), Activity (the task history), Edit (managers) and the comment thread. The Dashboard has an **Everyone / Mine** switch. Meeting history and the toast after a save have a **Share** button (copy, WhatsApp, e-mail, post to channel). The review screen shows an **Owner** picker per task and a **capacity panel** with fixes when a department would be full.

All screens share a persistent navigation shell (labelled sidebar with the **workspace switcher**, Dashboard / New meeting / Ask MinitAI / Meeting history / Insights / Team (with an unread badge) / Take the tour / Log out, plus a top bar with meeting search, live ILMU AI status pill (from `/api/status`), theme and language switches, and the user).

### Try the full flow

1. Open **http://localhost:8090** → sign in (or Demo Quick Login).
2. Click **New meeting**. To try the AI features on ready-made history first, press **Load demo meetings** in the right column. Then pick a source: **Online meeting** (Chrome extension), **Paste or upload** (or **Sample meeting**), or **Microphone**. The right column lists upcoming meetings and open tasks to follow up.
3. Click **"Analyze with ILMU AI"** → Review screen with formalized minutes and AI-recommended tasks.
4. Edit titles / departments / types / deadlines as needed.
5. Click **"Approve & Commit to System"** → back on the Dashboard with the new tasks. A rejected commit (department full, duplicate title) shows an error toast instead of navigating away.
6. Explore **Meeting History** for the archive and click **Export Meeting Report**; on the Dashboard click **Export Summary Report** (files appear in `minitai/reports/`).
7. Sign in as `lead` / `lead123` to see the Department Lead rules (no New Meeting / delete buttons; the backend also rejects those actions).
8. Log out and click **Login as guest** to browse the built-in sample meetings and tasks without an account (read-only).
9. **Follow-up:** record a second meeting that says an earlier task is finished (e.g. "Login bug tu dah fix") — the review screen lists it under "Earlier tasks reported done"; approve and the task is closed.
10. **Ask MinitAI:** open Ask MinitAI and try "What is overdue right now?" — the answer cites its sources.
11. **Teams:** as `admin`, open **Team** → Create a team ("Sales Team") and copy the invite code. Log in as `lead` → Team → Join a team with the code. Write `@lead` in the channel as admin; lead sees the badge and the highlighted mention. Comment on a task card from either account. Use the switcher (top of the sidebar) to go back to Default team or Personal — each has its own board.

## REST API

Protected routes take an `Authorization: Bearer <sessionToken>` header. Java derives the caller from that token. `POST /api/login`, `POST /api/login/guest` and `POST /api/register` return a token. `GET /api/session` returns the current account and `POST /api/logout` revokes the token. The meeting commit body accepts a stable `commitKey` for retries.

Every protected call carries the signed-in `username` and the workspace as `?ws=` (`P-<username>` for Personal, a team id such as `T-2`, or `SAMPLE`; POST bodies may send `workspaceId` instead). Without `ws` the user's default workspace is used (first team, otherwise Personal; guests always get the sample). The Java backend looks the user up in `users.txt`, checks they belong to the workspace and applies its role rules (`UnauthorizedActionException`, HTTP 403). Errors always come back as `{"ok":false,"exception":"<JavaExceptionName>","message":"…"}` and the GUI shows the exception name.

| Method | Endpoint | Description |
|--------|----------|-------------|
| `POST` | `/api/login` | Body `{"username","password"}` → account + role (`InvalidCredentialsException`) |
| `POST` | `/api/register` | Body `{"username","password","fullName","role"}` (`InvalidRegistrationException`) |
| `POST` | `/api/login/guest` | No body → the read-only `Guest` account; `GET` calls with `?username=guest` then return the sample workspace (`demo/*.txt`, `sampleData:true`) |
| `GET` | `/api/status` | AI availability for the status pill (`aiLive`, model, message) |
| `GET` | `/api/departments` | Live department list with routing keys, display names and pending counts |
| `POST` | `/api/departments/rename` | Body `{"username","routingKey","newName"}` — Meeting Host only |
| `GET` | `/api/dashboard` | Departments with tasks + `pendingCount`, meetings, `stats` (incl. `overdue`, `dueToday`, `dueThisWeek`) counted in Java, `focus` (Today's focus, sorted) and `today`. Every task carries `dueDate`, `completedDate`, `daysLeft`, `dueBucket` |
| `GET` | `/api/meetings?q=` | Meeting archive with tasks; optional keyword search done in Java |
| `POST` | `/api/ai/analyze` | Body `{"username","transcript","title","participants","minutesLanguage"}` — Meeting Host only. AI via `AIHelper.ask()`; when ILMU AI is unavailable the reply carries `fallbackMessage` (offline parser). Also returns `followUps`: earlier open tasks the meeting reports as done, each with `evidence` |
| `GET` | `/api/tasks/teams?username=` | The tasks you own in all your teams (open, plus finished in the last 14 days), each with `workspaceId`, `workspaceName`, `canEdit`, `meetingTitle` and `meetingDate`; used by My tasks → In my teams |
| `POST` | `/api/ask` | Body `{"username","question","lang"}` (`lang` `zh` / `ms` answers in Chinese / Malay; otherwise in the language of the question) → `answer`, `sources` (`id`, `title`, `kind`, `cited`), `aiSource`, optional `fallbackMessage`, and `quotes`: the exact transcript lines behind the answer (`ref` like `M-7 #2`, `meetingId`, `meetingTitle`, `line`, `speaker`, `text`, `cited`). The text is copied from `meetings.txt` by Java, never written by the AI; line references the AI makes up are removed. Any role (guests ask about the sample data); `InvalidQuestionException` |
| `GET` | `/api/tasks/open?username=` | Open tasks, most urgent first (the New Meeting agenda) |
| `POST` | `/api/asr/transcribe` | Raw WAV body + `?language=en\|ms\|manglish` + repeated `?participants=` → speech-to-text via `AIHelper.transcribe()`; HTTP 503 `AIServiceException` with a fallback message when unavailable |
| `GET` | `/api/asr/status` | ASR engine availability |
| `POST` | `/api/asr/browser-log` | Body `{"username","text","language"}` — logs a line from the optional browser speech recognition to `ai_log.txt` |
| `POST` | `/api/meetings/commit` | Body `{"username","title","date","transcript","formalMinutes","participants","tasks":[…],"completeTaskIds":[…]}` (each task may carry a `dueDate`) — Meeting Host only; `DuplicateMeetingException`, `DepartmentCapacityExceededException` (409), `InvalidMeetingException` |
| `POST` | `/api/tasks/toggle` | Body `{"username","taskId"}` — Meeting Host or Department Lead (Guest → 403); re-opening into a full department is refused |
| `DELETE` | `/api/tasks?taskId=&username=` | Meeting Host only (`TaskNotFoundException` 404) |
| `POST` | `/api/reports/meeting` | Body `{"username","meetingId"}` → saves `reports/meeting_<id>.txt` (`MeetingNotFoundException`) |
| `POST` | `/api/reports/summary` | Body `{"username"}` → saves `reports/summary_<timestamp>.txt` |
| `GET` | `/api/workspaces?username=` | Personal + the user's teams, each with `kind`, `role`, `canManage`, `canEdit`, `hasChannel`, `memberCount`, `unread`, `mentions`; plus `defaultWorkspace`, `canCreateTeams` |
| `POST` | `/api/teams` | Body `{"username","name"}` → new team + `inviteCode` (Meeting Host only; `InvalidTeamException`) |
| `POST` | `/api/teams/join` | Body `{"username","code"}` (`TeamNotFoundException` 404, `InvalidTeamException`) |
| `GET` | `/api/teams/members?username=&ws=` | Members with roles; `inviteCode` only for managers |
| `POST` | `/api/teams/members/role` | Body `{"username","member","role"}` — managers; the owner stays a manager |
| `POST` | `/api/teams/members/remove` | Body `{"username","member"}` — managers remove others; `member` = yourself means leave |
| `POST` | `/api/teams/invite/reset` | Body `{"username"}` → new `inviteCode` (managers) |
| `GET` | `/api/channel?username=&ws=&after=` | Channel posts newer than `after` (the page polls with the last `seq`), the user's new `mentions`, `latestSeq`, `canPost`; marks the channel read |
| `POST` | `/api/channel` | Body `{"username","text"}` (`InvalidMessageException`) |
| `GET` | `/api/tasks/comments?username=&ws=&taskId=` | A task's comments + `canComment` |
| `POST` | `/api/tasks/comments` | Body `{"username","taskId","text"}` |
| `GET` | `/api/people?username=&ws=` | People who can own a task here (`username`, `fullName`, `isYou`), `canManage`, `assignable` |
| `POST` | `/api/tasks/assign` | Body `{"username","taskId","assignee"}` (`""` unassigns); members may only take a free task or give back their own |
| `POST` | `/api/tasks/move` | Body `{"username","taskId","department"}` — managers; refused into a full department |
| `POST` | `/api/tasks/update` | Body `{"username","taskId","title","dueDate","notes"}` — managers; blank keeps the value; written to the history (`InvalidMeetingException` for a bad date or title) |
| `GET` | `/api/meetings/exists?username=&ws=&title=` | `exists: true` when a meeting with this title is already saved (the review screen warns while typing) |
| `GET` | `/api/share?username=&ws=&meetingId=&dept=&lang=` | Follow-up message text for a meeting or a department (`lang` `en`/`ms`) + `canPostToChannel` |
| `POST` | `/api/share/channel` | Body `{"username","meetingId","dept","lang"}` — posts the follow-up to the team channel |
| `GET` | `/api/insights?username=&ws=` | `totals`, `departments`, `people`, `meetings` from `ProductivityAnalyzer` (rates in %, `avgDaysX10` = average days × 10, −1 when nothing is done) |
| `POST` | `/api/capacity/check` | Body `{"username","tasks":[{department}…],"completeTaskIds":[…]}` → each department's `pending`, `incoming`, `closing`, `projected`, `over`, plus `anyOver` and `capacity` |
| `GET` | `/api/assistant?username=&ws=` | Your own chat with Lambtae here (`messages`), `saved` (false for guests), and your permissions |
| `POST` | `/api/assistant` | Body `{"username","message","page","quote","section","lang"}` → `text`, `links`, `actions` (`type` complete / assign / remind / share, `taskId`, `person`, `meetingId` + display names), `cites`, `method` (`ai`/`rules`), `model`, optional `fallbackMessage`; `InvalidQuestionException` |
| `DELETE` | `/api/assistant?username=&ws=` | Clears your chat with Lambtae in this workspace |
| `POST` | `/api/assistant/act` | Body `{"username","type","taskId","person","lang"}` — runs a confirmed action with the normal permission rules (`UnauthorizedActionException` 403, `InvalidActionException` 409 when the task is already done or the owner is you) |
| `GET` | `/api/upcoming?username=&ws=` | Planned meetings from today on, soonest first (`id`, `title`, `date`, `time`, `link`, `platform`, `participants`, `agenda`, `daysUntil`) and `canPlan` |
| `POST` | `/api/upcoming` | Body `{"username","ws","title","date","time","link","participants","agenda"}` — managers plan a meeting (`InvalidMeetingException` for a past date, bad time or a link that is not `https://`) |
| `DELETE` | `/api/upcoming?username=&ws=&id=U-n` | Managers remove a plan (`MeetingNotFoundException` when it does not exist) |
| `POST` | `/api/upcoming/agenda` | Body `{"username","ws","id","lang"}`: managers get an agenda draft (`agenda`, `aiSource`, `fallbackMessage`); nothing is saved |
| `POST` | `/api/upcoming/agenda/save` | Body `{"username","ws","id","agenda"}`: managers save the (edited) agenda on the plan |
| `POST` | `/api/report/weekly` | Body `{"username","ws","lang"}`: the weekly progress report (`text`, `aiSource`, `fallbackMessage`, `path` of the saved file; guests get no file) |
| `GET` | `/api/calendar.ics?username=&ws=&tasks=all\|mine\|none&lang=` | An iCalendar file: planned meetings plus open-task due dates (all-day events) |
| `GET` | `/api/meetings/sample?ws=` | Read the sample title and transcript when meeting capture is available in this workspace |
| `POST` | `/api/demo/load?username=&ws=` | Managers add the demo meeting history → `meetings`, `tasks`, `alreadyThere`, `skippedFull` |
| `POST` | `/api/capacity/advice` | Same body + `"department"` → ILMU AI advice on which tasks to close or move (`aiSource`, offline advice + `fallbackMessage` when the AI is unavailable) and the `candidates` it may suggest |

Login and register replies also carry `defaultWorkspace` and `workspace` (the workspace to open first), and every task in `/api/dashboard` and `/api/meetings` carries `commentCount`, `assignee` and `assigneeName`. `/api/dashboard` also returns `mine` (your open tasks), and `/api/tasks/comments` returns the task's `history`, the `task` itself and `canManage`. `/api/dashboard` adds a `workspace` object with the user's permissions there.

**CORS is enabled globally** (`Access-Control-Allow-Origin: *`, `GET, POST, DELETE, OPTIONS`, `Content-Type` header allowed, OPTIONS preflight handled) in `minitai/src/minitai/server/AppServer.java`, so the Chrome extension can call `localhost:8090` without CORS errors.

## Chrome Extension — Meeting Companion (Side Panel)

MinitAI also ships as a **Chrome Side Panel extension** that sits next to Google Meet, Microsoft Teams (Web) and Zoom (Web). It records the meeting with the mic (ILMU ASR) and can also read the captions the meeting app already shows, **with each speaker's name**. It never turns the app's captions on or off.

### Installing the extension

1. Open **`chrome://extensions`** in Chrome.
2. Toggle **Developer Mode** on (top-right corner).
3. Click **Load unpacked**.
4. Select the **`chrome-extension/`** folder from this project (the folder containing `manifest.json`).
5. The MinitAI icon appears in your Chrome toolbar — pin it for easy access.

### Using the extension

1. Start the Java server first (see Quick Start) — the panel talks to `http://localhost:8090`.
2. Click the MinitAI toolbar icon — the side panel opens next to your meeting (or anywhere).
3. **Record Mic → ILMU ASR** (the default path, works with NO captions in the meeting app): pick the language (Bahasa Malaysia / English / Manglish) and click the mic button. Your speech is recorded in 5-second chunks and transcribed live by ILMU ASR v4.2 straight into the transcript box.
   - **All participants:** keep the "All participants — also capture meeting audio" toggle ON and Chrome will ask what to share. Pick the **meeting tab** with **"Share tab audio" ON** — remote participants' speech is then mixed with your mic and transcribed too (this is the only way to capture remote voices when you wear headphones). The status line always shows which sources are live.
   - A live **status indicator** sits above the transcript: green = recording (with a running word count), blue = a chunk is being transcribed, red = an error. When you stop, it summarizes the session.
   - Optional fallback: if ILMU ASR is unreachable, a **"Use browser speech recognition"** button appears. It uses Chrome's Web Speech (not ILMU AI), runs only when you click it, and each recognised line is logged to `ai_log.txt` through `POST /api/asr/browser-log`.
   - Optional: toggle **"Sync Live Captions"** to also read captions already shown in a Teams / Google Meet / Zoom tab. Each finished line arrives as `Speaker: text` (the app's own speaker label; "You" becomes your name) and new speakers join the participant list, so the AI can attribute the minutes. The line someone is still speaking is followed until it is finished, so nothing is repeated, and a reloaded meeting tab is picked up again. This is purely passive — the extension never enables captions or opens the meeting app's settings. If captions are off, sync simply stays idle. Teams: *More (…) › Language and speech › Show live captions*; Meet: *CC*; Zoom: *Show captions* or open the *Transcript* panel.
4. Click **"Analyze with ILMU AI"** (`POST /api/ai/analyze`) — extracted tasks appear as editable rows.
5. Click **"Commit to Dashboard"** (`POST /api/meetings/commit`) to push approved tasks to the board, then use **"Open Full Kanban Dashboard"** to jump to `http://localhost:8090` — the captured transcript is staged first, so the page opens with your meeting in the box (and the dashboard link continues straight into the Analyze → Review flow).
6. **Sign in** with the same account as the web app (e.g. `admin`/`admin123`) — the website and the panel share the session: sign in on either side and the other picks it up.

### Extension files

| File | Role |
|------|------|
| `chrome-extension/manifest.json` | Manifest V3 (v1.7.0); permissions `sidePanel`, `activeTab`, `scripting`, `storage`; host permissions for `localhost:8090`, Meet, Teams, Zoom |
| `chrome-extension/background.js` | Service worker — opens the side panel on icon click, relays finished caption lines (`CAPTION_LINE`), re-attaches caption sync when the meeting tab reloads, and relays login/logout sessions (`WEB_SESSION`) and commit notifications between the website tabs and the panel |
| `chrome-extension/content.js` | Caption reader with one adapter per platform (Teams, Google Meet, Zoom, plus a generic fallback). Tracks each caption line by its element (from our Teams Caption Saver), so a line that is still being spoken updates in place; sends `{who, text}` once a line is final |
| `chrome-extension/test/fake-*.html` | Fake Teams / Meet / Zoom meetings for testing the caption reader without a real call: serve `chrome-extension/` (`python -m http.server`) and open `/test/fake-teams.html`; the box on the right shows what would be sent to MinitAI |
| `chrome-extension/test/panel-preview.html` | Opens the real side panel in a normal tab (the `chrome.*` API is stubbed) to check its look; `?url=https://teams.microsoft.com/` pretends the active tab is a Teams meeting |
| `chrome-extension/handoff.js` | Content script on `localhost:8090` — bridges the extension ⇄ website: transcript handoff (replace + title + participants + openReview), session adoption, commit notifications (all via `window.postMessage`) |
| `chrome-extension/sidepanel.html` / `.js` / `.css` | The compact Teams-style companion panel UI and logic, including the login card + signed-in user chip |

## Project Structure

```
.
├── chrome-extension/     # Manifest V3 side panel extension
│   ├── manifest.json, background.js, content.js
│   └── sidepanel.html / .js / .css
└── minitai/              # Java backend + 5-screen web UI
    ├── config.txt        # ILMU API key + port (git-ignored; copy config.example.txt)
    ├── ai_log.txt        # every AI reply shown to users (created at runtime)
    ├── reports/          # exported meeting / summary reports (created at runtime)
    ├── README.md         # Hackathon rubric notes
    ├── src/minitai/
    │   ├── server/AppServer.java   # HTTP server + JSON API + CORS
    │   ├── console/ConsoleMenu.java # Scanner text menu (role-based)
    │   ├── service/                # AIHelper (all AI calls), WorkspaceService (business rules), ReportGenerator, IlmuAiService, FollowUpDetector, MeetingAssistant, AskResult, IlmuAsrService, AsrTextNormalizer, AsrAccuracyBenchmark, LiveAsrEval, AnalyzeResult, Json
    │   ├── model/                  # Task (Urgent/Client/Routine), User (MeetingHost/DepartmentLead/GuestUser), Workspace (Personal/Team/Sample), Team, TeamMember, Message (ChannelMessage/TaskComment), Meeting, Department, Report
    │   ├── exception/              # DepartmentCapacityExceededException, DuplicateMeetingException, ...
    │   └── storage/                # FileManager (txt persistence per workspace, arrays + counters), TeamStore (teams.txt + team_members.txt), ConfigLoader (config.txt)
    └── frontend/                  # Served at localhost:8090
        ├── index.html              # Screen 1: Login
        ├── dashboard.html          # Screen 2: Department Kanban dashboard
        ├── transcribe.html         # Screen 3: New meeting & AI transcription
        ├── review.html             # Screen 4: Human-in-the-loop review
        ├── history.html            # Screen 5: Meeting history & archive
        ├── ask.html                # Screen 6: Ask MinitAI
        ├── team.html               # Screen 7: Team channel, members, create / join a team
        ├── styles.css              # Design system (OKLCH tokens, components, tour)
        └── app.js                  # Shared shell, workspace switcher, task comments dialog, icons, toasts, session state, due-date helpers, guided tour
```

## Design Notes

- **Live ASR**: `POST /api/asr/transcribe` forwards recorded audio chunks to ILMU ASR v4.2 (`/v1/audio/transcriptions`, multipart). The transcribe page records with a ScriptProcessor into self-contained WAV chunks (5s + 1s rolling overlap) so text streams in while the meeting runs; English, Bahasa Malaysia, Manglish and Chinese are selectable, and when ILMU ASR is unavailable the page stops recording and shows the `AIServiceException` fallback message (type or upload the transcript instead). **All-participants capture:** a "Capture all participants" toggle (on by default) mixes the meeting tab's audio (`getDisplayMedia`, "Share tab audio") with the mic in a Web Audio graph, so remote speakers are transcribed alongside the local voice — even with headphones. A live status banner (green recording / blue transcribing / red error, with a running word count) shows exactly what the engine is doing. **Accuracy (2026-12-06 round 5):** 50,000-case synthetic regression benchmark, 12,500 cases per language (en/ms/manglish/zh) — error rate 5.56% → 0.38% (93.2% reduction), exact match 53.78% → 93.87%, well-formed 0% → 100%; the recorder's rolling 1s overlap is now stripped server-side per recording session (`?session=` + `POST /api/asr/session-end`). See the ASR accuracy round 5 note in minitai/README.md for the full error model and fixes.
- **Design system**: OKLCH tokens with one deep-teal brand hue and neutrals tinted toward it; Plus Jakarta Sans (system fallback); a separately composed dark theme; status colours always paired with text or an icon (red = overdue/urgent, amber = due today/client, blue = routine, green = done); visible keyboard focus and `prefers-reduced-motion` support. Guidelines followed: the *impeccable* frontend-design rules (no gradients, no hero-metric cards, no nested cards, product language instead of class names), plus a 2026-12-07 pass from the *hallmark* and *tasteskill* checklists: no text under 12px, no tracked all-caps labels, no pure white, no `transition: all`, one motion scale (120 / 220 / 420ms, ease-out), press feedback on buttons, a 2px lift on clickable cards, a visible focus outline, 44px targets on touch screens, tabular numbers, and no em dashes in the interface copy. The extension's side panel follows the same rules. **Motion:** pages cross-fade with the View Transitions API while the sidebar stays still and the active nav item slides to its new place; the theme switch grows a circle of the new theme from the button; on first load sections and rows rise in, staggered, the timeline rail draws itself and progress bars fill (only on load, so re-rendering a list never replays them); toasts and dialogs spring in and toasts show a countdown bar; in the extension, cards rise in and the record button pulses a ring while recording. All motion is off with `prefers-reduced-motion`.
- **Error handling**: every Java exception reaches the GUI as `{exception, message}` and is shown as a toast with the exact exception name (e.g. `DepartmentCapacityExceededException` when a department already has 5 pending tasks); the console menu prints `[ExceptionName] message`.
- **Offline fallback**: when the key in `config.txt` is missing or the call fails, `AIHelper` throws `AIServiceException`; `IlmuAiService` catches it, logs it to `ai_log.txt`, returns a clear `fallbackMessage`, and drafts the minutes with the Java Malay/Manglish keyword parser so the demo always works.

## Historical release notes

Turn Malay, English, Manglish and Chinese meetings into actionable department tasks, powered by ILMU AI.

> **Personal workspace is back (2026-12-07).** Every account again has a private *Personal* workspace (`PersonalWorkspace`, `P-<username>`, `personal/<username>/`) where its owner can do everything: record, analyse with ILMU AI, assign and finish tasks. Employees, who cannot analyse meetings inside their company, use it for their own meetings; the record and review pages offer *Open my Personal workspace*. The switcher shows companies first, then Personal; a new account starts in Personal until it joins a company. The review page no longer asks ILMU AI to analyse when the person may not save the meeting.

> **Company structure round (2026-12-07).** No more Personal workspace: every account works inside a company, in a department, with a position.
> - **Three positions** (abstract `CompanyRole` with `ManagementRole`, `SupervisorRole`, `EmployeeRole`, stored in `team_members.txt`): **management** runs the company (places people in departments, invite code, every department); a **department supervisor** records meetings for, assigns, reviews and follows one department; an **employee** sees only their department.
> - **Employees**: the sidebar shows *My tasks* with two tabs, *My tasks* (hand in work) and *<Department>* (everyone's tasks, view only). Work is handed in inside the task itself; there is no separate review page for them, and they never tick a task done.
> - **Supervisors and management**: *To review* (work ILMU AI already checked, waiting for a person, plus review criteria) and *Department progress* / *Department board*. Every task list is filtered in Java by department (dashboard, board, meeting history, insights, assistant, comments, reviews).
> - **Recording a meeting as a supervisor**: the review screen only offers their own department. A task ILMU AI put in another department is flagged on its row (make it one of theirs, or remove it; management creates the others), and owners can only be people of that department.
> - **Joining**: a new account first sees only *Join a company*; management then sets their position and department on the Company page (also console option 15, `P`).
> - **No more flicker when switching pages**: `boot.js` in every page head applies the theme before the first paint, keeps the content hidden until the sidebar is built, and plays entry animations only on the first page of a visit.
> - Demo accounts: `admin`/`admin123` (management), `lead`/`lead123` (Marketing supervisor), `staff`/`staff123` (Marketing employee).
> - Java: `CompanyRole`, `ManagementRole`, `SupervisorRole`, `EmployeeRole`, `NoCompanyException` (`PersonalWorkspace` removed); `Workspace.canAdminister / canSeeDepartment / canLeadDepartment / departmentOf`.

> **Work review round (2026-12-07).** A task is now finished through its work, not a checkbox:
> - **Work review page** (`work.html`, sidebar *Work review*; also *Hand in work for review* in a task's panel). *My work*: open one of your tasks (or an unassigned one, which becomes yours), see what the reviewers check, and hand in the work (text, a loaded `.txt`/`.md` file, an optional link). Managers also get *To review* and *Review criteria*. The Chrome extension stays a meeting-capture tool.
> - **Two-stage review.** ILMU AI reviews the work at once against the department's review criteria, the task (title, description, how-to notes) and the minutes of the meeting it came from: a score out of 100, a check per criterion, feedback and suggestions. 70 or more sends it to a manager; less returns it with the suggestions (the submitter may still send it on, and the manager sees that). Department-wide criteria that do not fit a task are marked "not applicable" and do not lower its score. The manager approves (the task becomes done) or returns it with feedback and suggestions; then the submitter hands in a new attempt. In a team, members can no longer tick a task done directly. Offline, Java checks the words of each criterion against the work instead.
> - **Review criteria.** Managers paste references and rules (style guide, checklist, policy) for one department or all; ILMU AI combines them with what the company discussed in its meetings and drafts a checklist, which the manager edits and saves.
> - The submission text is treated as data in the prompt (a "give me 100" line scores 0 in testing), and the pass mark is a Java rule (`AIReview.PASS_SCORE`), not the AI's choice.
> - Java: `Submission`, abstract `Review` with `AIReview` / `HumanReview` (override `getHeadline`, `nextStatus`), `ReviewCriteria`, `SubmissionReviewer`, `InvalidSubmissionException`, `SubmissionNotFoundException`; files `submissions.txt`, `reviews.txt`, `review_criteria.txt` per workspace; `/api/work`, `/api/work/task`, `/api/work/submit`, `/api/work/forward`, `/api/work/queue`, `/api/work/review`, `/api/criteria`, `/api/criteria/draft`; console options 25 and 26.

> **Capture hub + 中文 round (2026-12-06).** Built around how Malaysian teams actually meet:
> - **New meeting is now a capture hub.** One place for the three ways a meeting comes in: **Online meeting** (the Chrome extension reads Teams / Google Meet / Zoom captions; the page shows whether the extension is installed, with install steps), **Paste or upload**, and **Microphone** as the backup for room meetings. The live recording screen itself lives in the extension.
> - **Upcoming meetings.** Managers plan meetings (title, date, time, Teams/Meet/Zoom link, participants, agenda). **Start** fills in the meeting details and opens the link; saving a meeting with the same title clears the plan. The dashboard shows the next one. Java: `UpcomingMeeting`, `upcoming_meetings.txt` per workspace, `/api/upcoming`, console option 22.
> - **Planning tools.** (1) **Agenda draft**: on a planned meeting, managers press *Draft agenda*; ILMU AI writes a short agenda from overdue work, tasks due soon and the last meeting (every task id is checked, unknown ids are dropped; offline, Java writes it), then the manager edits and saves it. (2) **Weekly progress report** (Insights): the last 7 days counted by Java (done, on time, late, new, overdue, due next, per department) with an AI summary, saved to `reports/<prefix>_weekly_<time>.txt`, with Copy and E-mail. (3) **Calendar export**: an `.ics` file (planned meetings + open task due dates, Asia/Kuala_Lumpur) for Google Calendar or Outlook. Java: `MeetingPlanner`; console options 22 (`a U-n`), 23, 24.
> - **Task timeline.** The task page has a Board / Timeline switch: Timeline groups the tasks by the meeting they came from (newest first, each with a progress bar), tasks in due-date order. Works in team workspaces and for My tasks in Personal.
> - **Load demo meetings.** One button (managers) adds 4 past sample meetings in English, BM, Manglish and Chinese, with minutes, owners and tasks that are done, late, overdue and due soon, so Ask MinitAI, Lambtae and Insights can be tried at once. Java: `DemoHistoryLoader` reads `demo/preset_meetings.txt` + `demo/preset_tasks.txt` (dates relative to today); loading twice adds nothing. `POST /api/demo/load`, console option 21.
> - **中文 everywhere.** A third interface language (EN | BM | 中文) in the web app and the extension. **Chinese speech recognition** (`zh`): checked live on 2026-12-06, ILMU ASR v4.2 returns punctuated Simplified Chinese with the `zh` hint and with auto-detect. With the interface in 中文 the minutes and tasks are written in Simplified Chinese (also in the offline fallback), Lambtae answers in Chinese and the share follow-up message is in Chinese. Classes: 68.

> **Caption sync round (2026-12-06).** The Chrome extension's caption sync now uses the line model of our Teams Caption Saver: every caption line keeps its **speaker's name** (`Ahmad Fariz: Finance kena settle invoice ABC…`), the line still being spoken is followed instead of being appended again and again, new speakers join the participant list, and sync resumes by itself after the meeting tab reloads. Works with Microsoft Teams (teams.microsoft.com / teams.live.com / teams.cloud.microsoft), Google Meet and Zoom Web, with a generic fallback for other apps. Lambtae now stays inside its closed briefcase until you hover.

> **Assistant round (2026-12-04, eleventh round): Lambtae.** The lamb in the suitcase from our Workforce Futures project now lives in the bottom-right corner of every MinitAI page (art in `minitai/frontend/art/`). Lambtae answers questions about *your* workspace (what to do today, what is late, who owns what, how full each department is, how the team is doing, how MinitAI works) in English or Bahasa Melayu, and can **propose actions you confirm with one click**: mark a task done (with Undo), give a task an owner or take it, remind the owner in `#general` with an @mention, or share a meeting's follow-up. Highlight any text on a page and choose **Ask Lambtae** to ask about it.
> - All of it is Java: `AssistantAgent` builds the facts from an `AssistantContext` snapshot (tasks, meetings, departments, people, insights and the meetings matching the question via `MeetingAssistant.relatedRecords`), asks ILMU AI through `AIHelper.ask()`, and returns an `AssistantReply` (text, page links, actions, sources).
> - Guardrails ported from Workforce Futures: closed facts only; every number and every `T-n`/`M-n` in an answer must exist in the facts or the answer is dropped; links and actions come from fixed lists and are checked against the person's permissions; Lambtae never changes anything itself. Running an action is a separate request (`POST /api/assistant/act`) that Java checks again on the live data (`InvalidActionException` when the task changed in the meantime).
> - Without ILMU AI (or when its answer fails the checks) a keyword router (EN / BM / Manglish) answers from the same facts, with the same kinds of actions; the fallback is logged to `ai_log.txt`.
> - Each person's conversation is private and saved per workspace in `assistant_chat.txt` (the last 40 lines; guests' chats are not saved). New classes: `AssistantAgent`, `AssistantContext`, `AssistantReply`, `ChatTurn`, `InvalidActionException` (66 classes, 18 custom exceptions). Console option 20.

> **Work-tracking round (2026-12-04, tenth round).** Five features that turn saved tasks into followed-up work, plus fixes from a usability audit (`docs/UX_AUDIT.md`):
> 1. **Task owners + "My tasks".** ILMU AI suggests an `owner` for each task from the transcript; Java matches it to a team member (`WorkspaceService.matchPerson`) and the review screen shows an Owner picker. Every task card shows its owner; the Dashboard has an **Everyone / Mine** switch. Managers assign anyone; members may take a free task or hand back their own. When someone leaves a team, their open tasks are unassigned and the channel says how many need a new owner.
> 2. **Share to WhatsApp / e-mail / channel.** `FollowUpMessageBuilder` writes a plain-text follow-up (EN or BM) for a meeting or a department: done ✅, open with owner and due date, overdue ⚠️. The Share dialog copies it, opens WhatsApp or e-mail, or posts it to the team channel.
> 3. **Task history.** Every change (created, assigned, completed, reopened, closed by a follow-up, moved, edited, deleted) is a `TaskEvent` in `task_history.txt`; the task panel shows it as "Activity". Managers can **edit** a saved task's title, due date and notes there.
> 4. **Insights.** `ProductivityAnalyzer` fills an `InsightsReport` (2D `int` arrays) with completion rate, on-time rate, overdue count and average days to finish per department and per person, plus how much each recent meeting's actions got done. Shown on the new Insights page and added to the summary report.
> 5. **Capacity advice.** Before saving, the review screen shows each department's load after this meeting (`CapacityAdvisor.check`). If a department would go over 5 open tasks, it offers fixes: move a new task elsewhere, mark an older task done (with Undo) or move it, or **ask ILMU AI** which tasks to close or move (through `AIHelper.ask()`, with an offline rule-based answer when the AI is unavailable).
>
> Audit fixes: a new meeting is saved in the workspace it was started in (the review screen switches back and says "Saving to …"); the review survives a reload without asking ILMU AI again; a duplicate title is flagged while typing; members see up front that only managers record meetings; usernames are limited to letters, digits and `._-`. New classes: `TaskEvent`, `FollowUpMessageBuilder`, `ProductivityAnalyzer`, `InsightsReport`, `CapacityAdvisor`, `CapacityCheck` (61 classes). New file `task_history.txt`, `tasks.txt` column 12 (`assignee`); new page `insights.html`; console options 16–19.

> **Teams round (2026-12-04, ninth round).** MinitAI now works like a small Microsoft Teams: every user has a private **Personal** workspace plus any number of **teams**, and managers and staff talk inside the app.
> 1. **Workspaces.** A workspace is a separate set of meetings, tasks, departments and messages in its own folder (`personal/<username>/`, `teams/T-n/`). A switcher at the top of the sidebar moves between Personal and each team; every API call carries `?ws=`. The data all accounts shared before this round became **Default team** (Meeting Hosts are its managers, everyone else a member), so nothing was lost.
> 2. **Teams with invite codes.** A Meeting Host creates a team and gets a 6-character invite code; staff join with the code. Team managers run meetings, delete tasks, promote/demote members, remove people and make a new code; members update tasks, comment and chat; anyone except the owner can leave.
> 3. **Team channel + task comments + @mentions.** Each team has a `#general` channel (the page polls every 4 s) and every task has a comment thread (button on each task card). `@username` mentions are found in Java; unread posts and new mentions show as badges in the sidebar and the switcher, and the channel lists "You were mentioned" since the last visit. MinitAI itself posts a note when someone joins/leaves or a meeting is saved. Guests see a read-only sample channel.
>
> Permissions now come from the workspace: the abstract `Workspace` class and its subclasses `PersonalWorkspace`, `TeamWorkspace` and `SampleWorkspace` override `canView`/`canEdit`/`canManage` (polymorphism). New classes: `Workspace` (+3 subclasses), `Team`, `TeamMember`, `Message` (+ `ChannelMessage`, `TaskComment`), `TeamStore`, and the exceptions `TeamNotFoundException`, `InvalidTeamException`, `InvalidMessageException` (55 classes, 17 custom exceptions). New files `teams.txt`, `team_members.txt`, `messages.txt`; new page `team.html`; console options 12–15.

> **Productivity round (2026-12-03, eighth round).** Business & Productivity features, a redesigned UI and a first-run tutorial:
> 1. **Real due dates + overdue reminders.** Every task now stores a calendar `dueDate` (meeting date + deadline days, or a date picked on the review screen) and a `completedDate` — new columns 10–11 in tasks.txt; older rows are migrated on load. "Due in 3 days" therefore stays correct after a restart. Java computes `getDaysLeft()`, `isOverdue()` and a due bucket (OVERDUE / TODAY / THIS_WEEK / LATER / DONE); priority scores now rise as the real date approaches (overdue ranks highest). The dashboard opens with **Today's focus** (overdue, due today, next 7 days — sorted in Java with a selection sort); reports gained an Overdue column and due dates.
> 2. **Meeting-to-meeting follow-up.** Analysis receives the open tasks from earlier meetings. When the new transcript says one is finished ("login bug tu dah fix", "invoice sudah dihantar"), ILMU AI returns it in `completedTaskIds` (offline: `FollowUpDetector` keyword matching). The review screen lists these with the quoted evidence; ticked ones are closed in the same commit (freeing department capacity), and the minutes get a "Follow-up on earlier tasks" section. The New Meeting page shows the open tasks to chase as an agenda.
> 3. **Ask MinitAI.** A new page (and console option 11) answers questions such as "Bila deadline mockup untuk Client ABC?" from the stored meetings and tasks. `MeetingAssistant` ranks records with keyword scoring in Java, sends only those to `AIHelper.ask()`, and the answer cites `[M-1]`/`[T-3]` sources that link to the meeting history. Offline, it lists the best-matching records instead.
> 4. **Redesign + onboarding.** New design system (OKLCH palette, Plus Jakarta Sans, labelled sidebar, plain-language task types instead of class names, no gradients or hero-metric cards), a 7-step guided tour that starts on first login (replay with "Take the tour"), an empty-workspace guide, Undo after marking a task done, delete confirmation, a working top search box, and a New Meeting page that starts empty with today's date.
>
> New classes: `FollowUpDetector`, `MeetingAssistant`, `AskResult`, `InvalidQuestionException` (42 classes in total). New endpoints: `POST /api/ask`, `GET /api/tasks/open`.

> **Speaker auto-identification round (2026-12-03, seventh round).** The transcript now labels who is talking automatically, with the user's permission:
> 1. **Permission-based.** A new "Auto-identify speakers" toggle (shown under the participant chips on both the web transcribe page and the extension side panel) opts the meeting into automatic labelling; the very first record-start also asks via a toast. Manual chip clicks ALWAYS override the engine, and voice profiles are per-session — nothing is stored after the meeting.
> 2. **Voice-print switching.** Each recorded chunk's mean fundamental pitch (mean-removed autocorrelation over 40 ms voiced frames, 80–500 Hz, with octave-error correction) is matched against per-participant rolling pitch profiles (EMA-updated, ±45 Hz tolerance). A voice inside the current speaker's band reinforces their profile; a voice matching another participant's band switches the label; a sustained unknown voice claims the next unprofiled participant after ~0.35 s of evidence (intonation spikes don't flip labels). Algorithm verified live in the browser with synthetic voices: 110→110.0 Hz, 210→209.8 Hz, 95→95.0 Hz, 240→180.6 Hz, silence→0; male-vs-female distinct, same-speaker drift stable.
> 3. **Name self-identification.** ASR text that starts with a participant's name — "Saya Ahmad Fariz…", "Ini Nurul Aina…", "I'm Suresh…" — switches the label outright (the server already snaps ASR name drift to the exact attendee spelling, so the cue is reliable).
>
> Two algorithm bugs were found and fixed during live verification (both surfaces): raw-frame autocorrelation never passed the periodicity gate on strongly-DC-offset signals (fixed by mean-removing each frame before correlation), and octave errors read 210 Hz as ~154 Hz (fixed by accepting the half-lag when it scores ≥90% of the best peak). Extension bumped to **v1.10.0** — reload in `chrome://extensions`.

> **Review-screen features round (2026-12-03, sixth round).** Three user-requested features, all verified live end-to-end:
> 1. **Editable meeting metadata on the Review screen.** The formalized-minutes panel now leads with an editable **Meeting Title** and **Participants** field (seeded from the transcribe screen's handoff). Corrections made during review flow straight into the commit — the title is what `DuplicateMeetingException` checks against and what lands in meetings.txt, and the participant list is stored on the meeting (semicolon-separated 6th column, legacy 5-column rows load fine) and shown as chips on the Meeting History page.
> 2. **How-to-do-it task notes.** Every AI-recommended task row (web Review screen AND the Chrome side panel) gained a "HOW TO DO IT (NOTES)" textarea — captions/instructions on how the task should be done, editable before commit. Notes are a new 9th column in tasks.txt (`…|type|notes`, escaped like other text fields), returned by `/api/dashboard`, `/api/meetings` and commit responses, shown under each task row in Meeting History, and persisted by the side panel's session storage (survives tab switches). Empty notes stay empty — nothing is forced into the field.
> 3. **Auto-populated participants + speaker-labelled transcript lines.** Pressing Record with an empty participant list now auto-fills it (signed-in user first, then the remembered attendee list from the previous session, deduped — editable live while recording) on both the web transcribe page and the extension side panel. Every transcribed chunk is written as its OWN line prefixed with the current speaker ("Ahmad Fariz: …") instead of one giant paragraph; switching the speaker chip ends the current line so the next chunk starts a fresh, correctly-labelled one. The ILMU analysis prompt already attributes each "Name:" line to its speaker in the formal minutes.
>
> Also in this round: **`GET /api/meetings`** — the full committed archive (minutes, transcript, participants, per-task notes) so the Meeting History screen shows the REAL meetings.txt data instead of hardcoded demo meetings (demo data remains the fallback when the server is unreachable). Zero java.util collections still (audited); server rebuilt and restarted on 8090; extension bumped to **v1.10.0** — reload it in `chrome://extensions` after pulling.

> **Extension error fix round (2026-12-03, fifth round).** The Chrome extension's Errors button reported `The ScriptProcessorNode is deprecated. Use AudioWorkletNode instead` from `sidepanel.js (startIlmuWavCapture)` on every mic recording. Fixed by migrating the PCM capture to **AudioWorkletNode** in both capture surfaces (extension panel + web transcribe page): a new `pcm-worklet.js` processor (extension + `frontend/`) batches 128-sample render quanta into 4096-sample blocks and posts them to the main thread, where the existing level-gate / 5s-chunk / 1s-overlap / WAV pipeline is unchanged. The worklet also runs on the audio rendering thread, so main-thread busy periods can no longer drop samples. Flush-on-stop and stop/teardown paths were rewired to the worklet's message port and a captured-state closure. Extension is now **v1.9.0** (superseded by v1.10.0 in the review-features round above) — reload it in `chrome://extensions` after pulling. Verified live: errors page clean after reload, and a real Record→ASR session on the web page transcribed room speech end-to-end through the new worklet path.

> **ASR accuracy round 4 (2026-12-03) — superseded by round 5 (2026-12-06), see minitai/README.md.** ILMU ASR voice-to-text efficacy, measured and improved, with a 10,000-case benchmark:
> 1. **Measured error profile (live API):** ILMU ASR v4.2 is the only ASR model YTL AI Labs offers (checked `/v1/models`; `prompt` biasing and `temperature` are ignored upstream). Live probes showed the real errors are *around* the model, not in it: all-lowercase unpunctuated output, name drift ("amir faris" for "Ahmad Fariz"), fabricated narration on silent chunks ("the bird chirps", "the sun was setting behind the mountains"), and whole words vanishing at 5-second chunk boundaries ("a hotfix deployed by tomorrow" disappeared at a cut — verified, then recovered with a 1s rolling overlap).
> 2. **Three-layer accuracy pipeline (new `service/AsrTextNormalizer.java`):** (a) *silence gate* in `IlmuAsrService` — WAV PCM energy measured server-side (RMS/peak, calibrated: speech ~1800 RMS vs ambient ~79), silent chunks rejected with `InvalidAudioException` BEFORE the API call, so hallucinations can't enter the transcript and tokens aren't wasted; (b) *text normalization* — sentence reconstruction (terminators + BM/EN discourse cues), casing restoration (sentence starts, days, months, Q1-Q4, acronyms), word-number digits, shout-case relaxation; (c) *participant name snapping* — exact and context-boosted fuzzy passes (word-level Levenshtein, one drifted token tolerated when the rest match, tuned to the observed "amir faris"→"Ahmad Fariz" drift) plus full-stream overlap dedup.
> 3. **Boundary-word recovery:** the browser recorder (transcribe.html + extension panel) now prepends the previous chunk's last 1 second of PCM to every new chunk, and flushes the residual buffer when recording stops (the final sentence used to be lost). Duplicated words from the overlap are removed server-side by adjacent-repeat dedup.
> 4. **Participants flow to ASR:** `/api/asr/transcribe` accepts repeated `?participants=` params; both frontends send the attendee list with every chunk so name snapping happens in real time.
> 5. **10,000-case benchmark (`service/AsrAccuracyBenchmark.java`, deterministic, zero collections):** simulates the measured error profile on meeting-speech corpora and scores baseline (raw passthrough) vs improved with WER — **5.94% → 0.08% WER (98.6% reduction), exact match 54.4% → 98.5%, well-formatted 0% → 100%, 1978/1978 hallucinations gated, 2867/2878 overlap duplications removed. The program exits non-zero if accuracy ever regresses.** A historical ILMU TTS-to-ASR round trip using generated speech (`service/LiveAsrEval.java`) reported 1.52% → 0.96% WER.
>
> Extension is now v1.8.0 (superseded by v1.9.0 in the error-fix round above) — reload it in `chrome://extensions` after pulling.

> **Feature round 3 (2026-12-03).** Extension login + reliable transcript handoff, verified live end-to-end:
> 1. **Extension login (shared accounts).** The Chrome side panel now has a sign-in card that authenticates against the SAME `users.txt` as the website (`POST /api/login`) — sign in on the panel and the website's topbar switches to that user (Ahmad Fariz / role / avatar initials) on the next page load; sign in or out on the website and the panel mirrors it, live and on next open. Newest action wins (timestamps in `chrome.storage.local` + `localStorage.minitai.userBroadcast`); legacy website sessions report with timestamp 0 so any real login supersedes them. A user chip in the panel shows the signed-in user with a Log out button. Core user data (username, full name, role) is carried across both surfaces — the panel's `chrome-extension://` origin can't touch `localhost` localStorage, so all traffic flows through `handoff.js` postMessages + the background service worker.
> 2. **Transcript handoff, fixed.** "Open Full Kanban Dashboard ↗" previously staged NOTHING (plain link to `localhost:8090`) and the "Send Transcript" link staged with a fire-and-forget storage write that could lose the race against navigation; the received transcript was also APPENDED to the demo sample text and the meeting title stayed "Weekly Sync…". Now: both links await a `chrome.storage.local` write before opening `transcribe.html?fromExtension=1`; `handoff.js` posts on the page's `load` event (was `document_start`, which raced the page's listener registration and silently dropped messages on some loads); the transcript REPLACES the sample text and carries the meeting title ("Side Panel Capture …") + participants; the dashboard link sets `openReview` so the page immediately runs ILMU analysis → review flow — captured minutes become board tasks in one click.
> 3. **Commit feedback.** After the panel's "✓ Commit to Dashboard", the panel notifies every open `localhost:8090` tab (`chrome.tabs.sendMessage` → `handoff.js` → `window.postMessage EXTENSION_COMMITTED`): the dashboard reloads itself WITHOUT a page refresh and shows a "Tasks Committed from Chrome Extension" toast. The full loop was verified live: capture (4,878 chars) → panel Analyze (2 tasks) → Commit → open dashboard columns updated in place (Engineering 3/5→4/5, Finance 3/5→4/5) → tasks.txt/meetings.txt persisted.
> 4. **CSP error fix.** The extension card's Errors button reported "Executing inline event handler violates CSP" — task rows were built with inline `onchange` attributes, which extension pages block (so panel edits to tasks were silently never applied). Rows now use `data-field` attributes with one delegated `change` listener; task edits work and persist. (The remaining entry on the errors page is only a *warning*: `ScriptProcessorNode` is deprecated — the mic capture still works.)
>
> Extension is now **v1.7.0** — reload it in `chrome://extensions` after pulling.

> **Feature round 2 (2026-12-03).** Department renaming + dark mode, verified live:
> 1. **Renameable departments (fully synced).** Each department has a fixed internal *routing key* (Marketing/Finance/Engineering/Operations — what the AI classifier and capacity logic key on) and a renameable *display name*. A pencil button on every board column (and the department page) opens a rename dialog; `FileManager.renameDepartment()` rewrites `departments.txt` (now `routingKey|displayName`) **and every related task in tasks.txt**, so the board, task cards, review dropdowns, minutes prose, keyword highlighting, mapping table, history labels and the Chrome extension all pick up the new name instantly. `/api/ai/analyze` tells ILMU the display-name mapping so minutes read naturally (e.g. "Marketing (Pemasaran)"), and `/api/meetings/commit` resolves either routing keys or display names. New endpoints: `GET /api/departments`, `POST /api/departments/rename`; new custom exceptions `InvalidDepartmentNameException` (blank/pipe/too-long/duplicate) and `DepartmentNotFoundException` (404). Renames survive server restarts (legacy single-name `departments.txt` lines migrate automatically).
> 2. **Dark mode.** A full dark palette via CSS variables on `<html data-theme="dark">` — same layout, features, badges and highlights, remapped colors (dark surfaces, adjusted badge/keyword tones, dark login gradient). Toggle in the topbar next to EN/BM (and on the login screen); preference persists in `localStorage.minitai.theme` and applies before first paint (no flash). Bump `manifest.json` version after pulling so the extension reloads cleanly.
>
> Fixed in the same round: `MinitAIDepts` caches live department names for all pages (was a hardcoded `DEPTS` array in review.html/sidepanel.js that would desync after a rename).

> **Feature round (2026-12-03).** Two user-requested features were added and verified live:
> 1. **AI keyword highlighting + participant-name fidelity.** `POST /api/ai/analyze` now returns a `keywords` array (participant names that appear in the minutes, task-bearing departments, and deadline phrases). The Review screen highlights them in the minutes editor — indigo = participant, blue = department, amber = deadline — with a legend under the editor. A Java-side fuzzy-match pass (word-level Levenshtein, distance ≤ 2 for 5+ letter words) snaps ASR misspellings to the exact attendee list, so "Ahmad Farez"/"Nurul Ainah" become "Ahmad Fariz"/"Nurul Aina" in the minutes and task text. The live ILMU prompt also demands exact participant spelling.
> 2. **Expandable dashboard cards + department detail pages.** Every task card has a **Details** toggle that expands an explanation panel inline (source meeting, deadline, the exact polymorphic priority formula from `UrgentTask`/`ClientDeliverable`/`RoutineTask`, and capacity status). Each department column header links to a new **department.html?dept=…** page with the full task breakdown, a department profile explaining how MinitAI routes transcript lines to it, the priority formula reference, and live capacity.
>
> Bug fixes in the same round: `Json.add()` array growth previously dropped the first item added past the initial capacity of 8 and left a null hole that crashed `serialize()` with an NPE (found live while testing the keywords array); it now grows in place. `review.html`'s minutes renderer also HTML-escapes AI output before injecting it (and no longer corrupts `**bold**` markers that span line breaks).

> **Bug-fix round (2026-11-29).** Three user-reported bugs were fixed:
> 1. **Analyzer did nothing on localhost** — a JS SyntaxError in `review.html` (a template literal opened with a backtick but closed with a quote) killed the whole review-page script, so analysis never rendered. Fixed; the flow was verified live end-to-end (ILMU LIVE analysis → 3 tasks → commit → dashboard).
> 2. **Commit "did not work"** — same script error left the commit button unwired, *and* the dashboard rendered 14 hardcoded demo tasks instead of calling `GET /api/dashboard`. The dashboard now loads all tasks/meetings live from the Java backend, and toggle/delete call `POST /api/tasks/toggle` / `DELETE /api/tasks` (persisted to tasks.txt). It also auto-refreshes when the tab regains focus, so extension/Review commits appear.
> 3. **Extension data lost on tab switch** — the side panel kept its transcript only in a DOM textarea that died with the panel. Panel state (transcript, word count, analyzed tasks) is now mirrored to `chrome.storage.local` and restored on every panel open. A new **"Send Transcript to Web App"** link (plus `handoff.js` content script on `localhost:8090`) transfers the captured transcript into the website's transcribe screen. **Reload the extension in chrome://extensions after pulling these changes** (manifest gained the `storage` permission and a content script).
