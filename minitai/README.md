# MinitAI — Malaysian Meeting Intelligence & Task Segregation

**Universiti Malaya WIX1002 Fundamentals of Programming (FOP) Hackathon — Track 5: Business & Productivity**
Powered by **ILMU AI (YTL AI Labs)**.

MinitAI captures raw **Bahasa Melayu**, **English**, and **Manglish (Bahasa Rojak)** meeting speech or
transcripts, converts them into structured **formal meeting minutes**, and recommends
**department-segregated tasks** (`Marketing`, `Finance`, `Engineering`, `Operations`) for
human-in-the-loop review before saving to the Java backend.

The full documentation (rules table, roles, file formats, console menu, REST API) is in the
project root `README.md`. This file is the short version for running and marking.

---

## Quick Start (run everything from this `minitai/` folder)

On Windows you can simply double-click `start-minitai.bat` in the project root (one level up): it checks Java, config.txt and the port, compiles, starts the server and opens the browser.

```bash
# 0. One-time setup: copy config.example.txt to config.txt and paste your ILMU API key
#    after ILMU_API_KEY=   (without a key the app still runs with the offline fallback)

# 1. Compile (JDK 17+)
javac -d out -sourcepath src src/minitai/server/AppServer.java

# 2. Run: starts the web GUI AND the Scanner text menu in this console
java -cp out minitai.server.AppServer

# 3. Open the GUI
http://localhost:8090
```

Demo accounts (seeded automatically on first start):

| Username | Password   | Full Name   | Role                   |
|----------|------------|-------------|------------------------|
| `admin`  | `admin123` | Ahmad Fariz | Meeting Host / Manager |
| `lead`   | `lead123`  | Nurul Aina  | Department Lead        |

## Rubric Compliance

| Constraint | How it is met |
|---|---|
| Java backend, GUI frontend | All logic in `src/minitai/` (standard library only); the web GUI in `frontend/` only calls the REST API |
| Text menu with `Scanner` | `console/ConsoleMenu.java` (runs next to the web server) |
| **Zero Java Collections** | Plain arrays (`User[]`, `Meeting[]`, `Department[]`, `Task[]`, `Message[]`, `Team[]`, `TeamMember[]`, `Workspace[]`, `TaskEvent[]`, `ChatTurn[]`) with `int` counters, 2D `int` arrays in `InsightsReport` / `CapacityCheck`; custom JSON parser (`service/Json.java`) |
| Inheritance & polymorphism | `Task` → `UrgentTask` / `ClientDeliverable` / `RoutineTask`; `User` → `MeetingHost` / `DepartmentLead` / `GuestUser`; `Workspace` → `PersonalWorkspace` / `TeamWorkspace` / `SampleWorkspace` (who may view / edit / manage); `Message` → `ChannelMessage` / `TaskComment` |
| Custom exceptions | 18 in `exception/`, thrown in Java and shown by name in the GUI and console |
| Text-file persistence | `users.txt`, `teams.txt`, `team_members.txt`; each workspace (Default team = this folder, `teams/T-n/`, `personal/<user>/`) has `departments.txt`, `meetings.txt`, `tasks.txt`, `messages.txt`, `task_history.txt`; reports in `reports/` |
| AI through one class | `service/AIHelper.java` — `String ask(String prompt)` + `transcribe(...)`, `HttpURLConnection`, JSON with `indexOf`/`substring` |
| API key | `config.txt` (git-ignored), template `config.example.txt` |
| Fallback | `AIServiceException` → clear fallback message + offline parser; the rest keeps working |
| AI log | `ai_log.txt` — every AI reply shown to a user (and every fallback) |

## Exception Demo Recipes (for the video)

| Exception | How to trigger it |
|---|---|
| `InvalidCredentialsException` | Sign in with a wrong password |
| `InvalidRegistrationException` | Register with a 3-character password or an existing username |
| `InvalidTranscriptException` | Analyze a blank or <15-character transcript |
| `DuplicateMeetingException` | Commit a meeting with an existing title (case-insensitive) |
| `DepartmentCapacityExceededException` | Commit tasks into a department that already has 5 pending tasks |
| `UnauthorizedActionException` | Sign in as `lead` and try to create a meeting (console option 8) or delete a task |
| `TaskNotFoundException` | Console option 5/9 with `T-999` |
| `MeetingNotFoundException` | Console option 6 with `M-99` |
| `AIServiceException` | Blank `ILMU_API_KEY` in `config.txt` (or disconnect the internet) and analyze a transcript |
| `InvalidDepartmentNameException` | Rename a department to a blank name |
| `InvalidQuestionException` | Ask MinitAI with a blank question (console option 11, press Enter) |
| `TeamNotFoundException` | Join a team with a wrong invite code (Team page, or console option 12 → `J`) |
| `InvalidTeamException` | Join a team you are already in, or try to leave a team you own |
| `InvalidMessageException` | Send a blank channel message or comment through the API, or post to the channel of your Personal workspace |
| `InvalidActionException` | Ask Lambtae "What is overdue?", mark that task done on the dashboard, then click the old "Mark … done" button in the chat |
| `UnauthorizedActionException` (owners) | As a team member, try to assign a task that someone else owns (task panel or console option 16) |
| `DepartmentCapacityExceededException` (advice) | On the review screen add tasks to a full department: the capacity panel offers moves and **Ask ILMU AI**; in the console option 8 prints the advice |
| `InvalidRegistrationException` (username) | Register the username `a b` or `<x>` |
| `UnauthorizedActionException` (teams) | Sign in as `lead` and try to create a team (console option 12 → `C`), or open another team's data with `?ws=T-2` |

## Priority Score Reference (polymorphism)

| Task Type | Score | Deadline Warning |
|---|---|---|
| `URGENT`  | `90 + bonus` | CRITICAL ESCALATION |
| `CLIENT`  | `75 + bonus` | EXTERNAL DEADLINE |
| `ROUTINE` | `40 + bonus` | STANDARD SCHEDULE |

`bonus = 10 - daysLeft`, clamped to 0-15, where `daysLeft` comes from the task's real due date (`Task.getDaysLeft()`). Overdue and due-today tasks share one wording in `Task.commonDeadlineWarning()` ("OVERDUE: was due ...", "DUE TODAY").

## Build & Verify

```bash
javac -d out -sourcepath src src/minitai/server/AppServer.java   # zero errors

# verify no Java Collections anywhere (java.util.Scanner for the console menu is allowed):
grep -rE "java\.util\.(ArrayList|LinkedList|HashMap|HashSet|TreeMap|TreeSet|List|Map|Set|Collection|Arrays|Optional)" src/ \
  || echo "CLEAN: no java.util collections used"
```
