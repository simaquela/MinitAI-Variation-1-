# CLAUDE.md — MinitAI (WIX1002 FOP Hackathon, Track 5: Business & Productivity)

Read this before changing anything. It lists the official assignment rules the
code MUST satisfy and the project conventions. Deadline: **11:00 pm, 10 Dec 2026**
(hackathon portal + Spectrum). The assignment is 15% of the course grade.

## What the app is
MinitAI turns Bahasa Melayu / English / Manglish / Chinese meetings (live mic via ILMU ASR,
pasted or uploaded `.txt`) into formal minutes and department tasks, reviewed by a human before saving. A company
starts with Marketing, Finance, Engineering, Operations; management adds / removes departments
(`FileManager.addDepartment` / `removeDepartment`: 1-30 chars, unique, at most 20, never one
that still has tasks or people, at least one kept). AI routing matches the company's own list
(`IlmuAiService.matchDepartment`), never a hard-coded four.
- Java backend: `minitai/src/minitai/` (HTTP server on port from `config.txt`, default 8090)
- Web GUI served by the backend: `minitai/frontend/`
- Chrome side-panel extension: `minitai/chrome-extension/`
  The panel has no password form: it uses the web app's session (handoff.js reports it; the panel also
  reads it from an open MinitAI tab, or opens the dashboard in a background tab) and Java checks the token.
  It finds the server on any localhost port (`/api/status` answers `"app":"MinitAI"`; handoff.js stores
  `minitai.apiBase`). The New meeting page links `/download/minitai-extension.zip` (zipped by Java) and
  shows `frontend/media/extension-howto.webm`.

## Mandatory assignment rules (never break these)
**Java backend**
- ALL logic (classes, business rules, storage, file I/O, exceptions) is Java. The
  frontend only displays data and calls the Java REST API — no business logic,
  fake data, or browser-side AI processing in JS. Sample data for guest mode lives
  in `minitai/demo/*.txt` and is served by Java, never hard-coded in JS.
  The one documented exception: an explicit, opt-in "browser speech recognition"
  button (Chrome Web Speech) that only appears when ILMU ASR is unavailable; it is
  labelled "not ILMU AI" and every recognised line is POSTed to
  `/api/asr/browser-log` so Java writes it to `ai_log.txt`. Keep it opt-in.
- **No Java Collections** (`ArrayList`, `LinkedList`, `HashMap`, `List`, `Map`, `Set`,
  `Arrays`, `Optional` …) for storing objects. Use plain arrays (`Task[]`,
  `Meeting[]`, `User[]`) with a separate `int` counter each; loops for search/add/delete.
- At least **10 Java classes**; demonstrate Java topics Week 1–10.
- **Text menu reading input with `Scanner`** (console menu) in addition to the GUI.
- **Inheritance & polymorphism**: abstract parent + ≥2 subclasses overriding methods
  (`Task` → `UrgentTask`/`ClientDeliverable`/`RoutineTask`; `User` → `MeetingHost`/`DepartmentLead`/`GuestUser`;
  `Workspace` → `PersonalWorkspace`/`TeamWorkspace`/`SampleWorkspace`; `Message` → `ChannelMessage`/`TaskComment`).
- **Custom exceptions** for invalid situations, thrown and caught; invalid input must never crash the program.
- **Text files**: all data saved to `.txt` and reloaded on restart; document every file
  format (README); **generated reports are saved to files** (`reports/`).
- Menus and business rules implemented for **every user role**.
- Comment every class and key method; clear names; consistent indentation; must compile
  in NetBeans/any IDE (`javac -d out -sourcepath src src/minitai/server/AppServer.java`).

**AI integration**
- **Every** AI request (chat AND speech-to-text) goes through class **`AIHelper`**
  and its **`String ask(String prompt)`** method (ASR uses `AIHelper.transcribe`).
  No other class may open an HTTP connection to the AI.
- Use **`java.net.HttpURLConnection`** (not `java.net.http.HttpClient`).
- In `AIHelper`, build and parse JSON with **String methods** (`indexOf`, `substring`) — no libraries.
- API key is read from **`config.txt`** (never `.env`, never in source). `config.txt` is
  git-ignored; `config.example.txt` + README explain setup for the evaluator.
- When the key or internet is unavailable, `AIHelper` throws **`AIServiceException`**;
  callers catch it, show a **clear fallback message**, and the rest of the app keeps working.
- **Every AI reply shown to a user is appended to `ai_log.txt`.**

**GUI / submission**
- A GUI is required (console-only is rejected). The frontend must use the Java backend for all processing.
- Submit: source `.zip` (Java + frontend + data `.txt` files + run instructions), report
  (.docx/.pdf), 5–7 min video. Naming: `GroupNo_TrackNo_ProjectName` (e.g. `G05_T5_MinitAI.zip`).
- Report/video must name at least one **UN SDG** and explain how MinitAI addresses it.

## Roles and business rules
- **Personal workspace** (`PersonalWorkspace`, id `P-<username>`, folder `personal/<username>/`): every account has
  one, only its owner sees it and may do everything there (record and analyse meetings, assign, tick done). It is
  for personal use; an employee who may not analyse meetings in their company does it here ("Open my Personal
  workspace" on the record / review pages). The switcher lists the companies first, then Personal; an account
  without a company starts in Personal.
- **Companies, departments, positions**: a team is a company
  (`teams/T-n/`; the files in `minitai/` are "Default team", T-1). Each member has a position
  (`CompanyRole` -> `ManagementRole` ADMIN / `SupervisorRole` SUPERVISOR / `EmployeeRole` EMPLOYEE) and a
  department (routing key) in `team_members.txt`. Management sees and runs every department (members,
  departments, invite code, meetings, reviews). A supervisor leads ONE department: records meetings whose
  tasks are all in it, assigns, edits, deletes and reviews its tasks, sets its criteria. An employee sees
  ONLY their department's tasks (others' read-only) and hands in work for their own tasks inside the task
  panel; they never tick tasks done. Java filters every task list by `WorkspaceService.canSeeTask` /
  `canLeadTask` (dashboard, board, meetings, insights, assistant, comments, reviews); tasks of other
  departments answer TaskNotFoundException. An account without a company works in Personal and joins or
  creates one on the Company page (team.html#join). Every API call carries `?ws=`.
  `teams.txt` + `team_members.txt` are handled by `TeamStore`. Demo: admin (management), lead
  (Marketing supervisor), staff (Marketing employee).
- Only a Meeting Host account can create a company (`canCreateTeams()`) and becomes its management;
  anyone joins with the 6-character invite code as an employee without a department until management
  places them. The owner stays in management and cannot leave.
- Teams have a `#general` channel and every task has comments (`messages.txt` per workspace,
  `Message` subclasses). @mentions, unread counts (`lastReadSeq`) are computed in Java.
- Account roles below still decide who may create teams and what a guest sees; inside a
  team the team role above applies.
- **Meeting Host / Manager**: create meetings (AI analysis + commit), delete tasks,
  toggle task status, export reports.
- **Department Lead**: view board/history, toggle task status, export reports. Cannot
  create meetings or delete tasks (`UnauthorizedActionException`).
- **Guest** (`GuestUser`, "Login as guest", console option 3): read-only view of the
  sample workspace in `minitai/demo/` (opened by `new FileManager("demo", true)`,
  writes are ignored). May view and export reports (`reports/sample_*.txt`); every
  change throws `UnauthorizedActionException`. Username `guest` is reserved.
  `WorkspaceService.dataFor(user)` picks the demo or real data.
- Tasks have real dates: `tasks.txt` columns 10-11 are `dueDate|completedDate` (yyyy-MM-dd).
  Overdue / due-soon logic lives in `Task` (`getDaysLeft`, `getDueBucket`); the GUI only
  formats the Java fields. Follow-ups (`FollowUpDetector`) close earlier tasks only after
  the host confirms them on review. There is no separate "Ask MinitAI" page any more
  (`ask.html` redirects to `dashboard.html#ask`): Lambtae's `WorkspaceService.askAssistant` sends
  meeting questions (`MeetingAssistant.isMeetingQuestion`) to `MeetingAssistant`, which answers only
  from the user's own data via `AIHelper.ask()` and returns transcript quotes; everything else goes
  to `AssistantAgent`.
- **Task follows its owner**: pick the person first. `assignTask`, `commit` and `suggestOwners`
  move a task into its owner's home department (people without a department cannot own tasks).
  `/api/people` returns everyone with `department`, `departmentName`, `jobTitle`, `unplaced`,
  `eligible`, `movesTask`; the web review and the extension group owners by department from it.
- **Positions vs job titles**: the three permission levels stay (`CompanyRole`); each member also
  has a free-text job title (`team_members.txt` column 7, set by management or the member).
- **Guidance**: the dashboard's "Next steps" come from Java (`NextStep`, `WorkspaceService.nextSteps`,
  at most 3 per user). Sign-up is three steps (account, password, how you will use MinitAI: run a
  team / join with a code / just me). The tour starts on the first visit. Quick introduction in
  the sidebar replays it. Keep the UI self-explanatory: no paragraphs explaining what a section does.
- A department holds at most **5 PENDING** tasks (`DepartmentCapacityExceededException`);
  completed tasks do not count. Meeting titles are unique (`DuplicateMeetingException`).
- Tasks have an owner (`tasks.txt` column 12 `assignee`, a username). Team managers assign
  anyone; members may take a free task or give back their own; leavers' open tasks are
  unassigned. Every task change is a `TaskEvent` in `task_history.txt` (per workspace).
  Insights (`ProductivityAnalyzer` → `InsightsReport`), capacity advice (`CapacityAdvisor`,
  AI via `AIHelper.ask()` with an offline fallback) and share text (`FollowUpMessageBuilder`)
  are computed in Java; the GUI only shows them.
- Usability audit and its open items: `docs/UX_AUDIT.md`.
- **Lambtae** (`AssistantAgent`, reused from our Workforce Futures helper; art in `frontend/art/`):
  answers from an `AssistantContext` snapshot via `AIHelper.ask()`, drops answers with unknown
  numbers or ids, falls back to a keyword router, and only PROPOSES actions (complete / assign /
  remind / share / rename / due / move / reopen / comment / plan; the new value travels in the
  action's `value` / `when`, and the button shows "before → after"). Proposals are checked against
  the snapshot (`AssistantAgent.proposeIfAllowed`); `WorkspaceService.runAssistantAction` re-checks
  every action on live data by calling the same method the GUI uses. Requests to change something
  ("schedule a meeting", "改到周五") never go to `MeetingAssistant` (`REQUEST_WORDS`).
  The model also returns `intent` (chat / question / request); Java keeps data-changing actions
  only for a request (`AssistantAgent.actionFitsIntent`, share is always allowed, a missing intent
  counts as a question), so "I'm tired" can never offer to mark tasks done.
  When Java drops a proposed action (nothing would change, wrong role, unknown id), `proposeIfAllowed`
  returns why in the person's language and the answer says it instead of promising a button.
  Chat history: `assistant_chat.txt` per workspace, private per user, never for guests.
- **Upcoming meetings** (`UpcomingMeeting`, `upcoming_meetings.txt` per workspace): managers plan,
  everyone sees them; saving a meeting with the same title removes the plan. **Load demo meetings**
  (`DemoHistoryLoader`, `demo/preset_*.txt`, dates relative to today) adds sample history for managers.
- **Planning tools** (`MeetingPlanner`): agenda draft for a plan (AI, unknown task ids dropped, Java
  fallback; managers edit and save it), weekly progress report (Java counts, AI summary, saved to
  `reports/*_weekly_*.txt`) and an `.ics` calendar export. The task page has a Board / Timeline view
  (tasks grouped by the meeting they came from).
- **Work review** (`Submission`, `Review` → `AIReview`/`HumanReview`, `ReviewCriteria`, `SubmissionReviewer`;
  `submissions.txt`, `reviews.txt`, `review_criteria.txt` per workspace; web page `frontend/work.html`,
  NOT in the extension, which is for meeting capture plus its own draft review: copy transcript,
  editable title and minutes, owner-first tasks, save to dashboard): the owner of a task (an unassigned task is taken on submit) hands in
  work; ILMU AI scores it against the department's criteria, the task and its meeting minutes (offline: Java
  keyword check); score >= `AIReview.PASS_SCORE` goes to a manager, else back with suggestions (the submitter
  may send it on anyway, flagged `forced`). Managers approve (task COMPLETED) or return it (feedback required).
  In a TEAM workspace members cannot mark a task done directly any more (`toggleTask` refuses). Managers set
  criteria: references + company knowledge (departments, recent minutes) → AI draft → edit → save.
- Languages: UI is EN / BM / 中文 (`lang.js` has `en`, `ms`, `zh`; the extension's `SP_I18N` too).
  ASR accepts `en`, `ms`, `manglish`, `zh`; minutes language follows the UI (`en`/`ms`/`zh`).
- Demo accounts: `admin` / `admin123` (management), `lead` / `lead123` (Marketing supervisor),
  `staff` / `staff123` (Marketing employee).
- Page loads: `frontend/boot.js` (in every `<head>`) sets the theme before the first paint, hides
  `#page` until the shell is built (`html.booting`) and plays entry animations only on the first page of a
  visit. Keep it in new pages to avoid the switch flicker.

## Conventions
- Edit files under `minitai/` (that is what the server serves). The root-level copies
  (`/index.html`, `/app.js`, `/chrome-extension/` …) are mirrors: after editing, copy the
  changed files to the root mirror so both stay identical.
- Run the server from inside `minitai/` (it reads `config.txt` and the `.txt` data files
  from the working directory).
- Never commit `config.txt`, `.env`, `out/` or logs with secrets. Never print the API key.
- Work on a feature branch, not `master`. After each larger batch of changes, commit and
  push the branch to `origin` (`simaquela/MinitAI-Variation-1-`).
- Before pushing: compile with zero errors and grep that no `java.util` collection
  classes appear in `minitai/src` (`java.util.Scanner` for the console menu is allowed).
- UI polish rules (hallmark / tasteskill pass): text ≥ 12px, no tracked caps, no pure white
  (`--on-brand`), no `transition: all`, no em dashes in copy, focus outline, reduced motion;
  the extension's side panel follows the same rules.
- Motion layer (end of `styles.css`): view transitions between pages and for the theme switch,
  entry animations only while `<html>` lacks `.is-settled` (set 1.4s after load), everything inside
  `prefers-reduced-motion: no-preference`.
- UI follows the impeccable design rules: OKLCH tokens in `styles.css` (`--brand-*`; legacy
  `--indigo-*` names are aliases), no hero-metric cards / nested cards. Gradients ONLY on the
  background layer: the breathing canvas (`frontend/ambient.js`, colours `--amb-*`), sidebar /
  top bar glass, board lanes in DARK only (`--lane-grad`; light lanes have no box, just the 3px
  capacity line and white cards), the login brand panel and the large `.page__title`
  (`--title-grad`). Never on buttons, cards, badges or small text. Light and dark each have their
  own `--amb-*` set (white + faint teal / blue; deep ink blue + teal / indigo glow). Plain
  product language (never Java class names) in the GUI, every string in `lang.js` (EN + BM + 中文).
- Talk to the user (team member) in Chinese; keep code, identifiers and commit messages in English.
