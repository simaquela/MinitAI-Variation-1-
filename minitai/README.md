# MinitAI — Malaysian Meeting Intelligence & Task Segregation

**Universiti Malaya Fundamentals of Programming (FOP) Hackathon — Track 5: Business & Productivity**
Powered by **ILMU AI (YTL AI Labs)**.

MinitAI captures raw **Bahasa Melayu**, **English**, and **Manglish (Bahasa Rojak)** meeting speech or
transcripts, converts them into structured **formal meeting minutes**, and recommends
**department-segregated tasks** (`Marketing`, `Finance`, `Engineering`, `Operations`) for
human-in-the-loop review before saving to the Java backend.

---

## Quick Start

```bash
cd minitai

# 1. Compile (JDK 17+)
javac -d out -sourcepath src src/minitai/server/AppServer.java

# 2. Run  (keep .env in the working directory)
java -cp out minitai.server.AppServer

# 3. Open
http://localhost:8090
```

Demo accounts (seeded automatically on first start):

| Username | Password   | Full Name  | Role            |
|----------|------------|------------|-----------------|
| `admin`  | `admin123` | Ahmad Fariz | Meeting Host    |
| `lead`   | `lead123`  | Nurul Aina | Department Lead |

The login screen also has a **Demo Quick Login** button.

---

## Rubric Compliance

| Constraint | How it is met |
|---|---|
| 100% Java backend | All logic in `src/minitai/` (JDK 17+, standard library only) |
| **Zero Java Collections** | No `ArrayList`/`HashMap`/`List`/`Map`/etc. anywhere. Entities live in plain arrays (`User[]`, `Meeting[]`, `Department[]`, `Task[]`) with `int` counters. Custom JSON parser/builder built only on `String`/`StringBuilder`/arrays (`service/Json.java`). |
| Zero external frameworks | `com.sun.net.httpserver.HttpServer` for REST, `java.net.http.HttpClient` for ILMU AI |
| Inheritance & polymorphism | `abstract class Task` with `UrgentTask`, `ClientDeliverable`, `RoutineTask` overriding `calculatePriorityScore()`, `getDeadlineWarning()`, `getTaskType()` |
| Custom exceptions | `DepartmentCapacityExceededException`, `InvalidTranscriptException`, `DuplicateMeetingException`, `TaskNotFoundException` — thrown in Java, returned as structured HTTP 400 JSON, shown verbatim in the GUI toast banner |
| Text-file persistence | `users.txt`, `departments.txt`, `meetings.txt`, `tasks.txt` (pipe-delimited, newline/pipe escaped) |

## Project Layout

```
minitai/
├── .env                       # ILMU_API_KEY / ILMU_API_URL / ILMU_MODEL (not hardcoded in .java)
├── src/minitai/
│   ├── model/                 # Task (abstract) + 3 subclasses, Department, Meeting, User
│   ├── exception/             # 4 custom exceptions
│   ├── storage/FileManager.java   # txt persistence, seeding, escaping, shifting
│   ├── service/
│   │   ├── Json.java          # zero-collection JSON parser/serializer
│   │   ├── AnalyzeResult.java
│   │   └── IlmuAiService.java # live ILMU AI + offline Malay/Manglish fallback
│   └── server/AppServer.java  # HttpServer on :8090, CORS, REST, static frontend
├── frontend/                  # Teams-style GUI (index.html, styles.css, app.js)
└── chrome-extension/          # Manifest V3 side panel (caption sync, analyze, commit)
```

## REST API

| Method | Path | Description |
|---|---|---|
| POST | `/api/login` | Authenticate against `users.txt` |
| GET  | `/api/dashboard` | Departments + capacity + tasks (polymorphic `priorityScore`, `deadlineWarning`) + meetings |
| POST | `/api/ai/analyze` | Validate transcript, call ILMU AI (fallback parser offline), return draft — not saved |
| POST | `/api/meetings/commit` | Duplicate + capacity validation, persist to arrays & txt files |
| POST | `/api/tasks/toggle` | Toggle `PENDING`/`COMPLETED` |
| DELETE | `/api/tasks?taskId=T-1` | Delete via left-shifting |

Error responses are structured: `{"ok":false,"exception":"DepartmentCapacityExceededException","message":"..."}` — the GUI displays the exact Java exception name in a red toast banner.

## ILMU AI Configuration

`IlmuAiService` reads credentials **without hardcoding secrets in `.java` files**:

1. `ILMU_API_KEY`, `ILMU_API_URL`, `ILMU_MODEL` environment variables
2. Falls back to `.env` in the project root (already created)

If the key is missing or the network fails, the **offline Malay/Manglish keyword parser**
takes over automatically (`aiSource: OFFLINE_FALLBACK`); the GUI indicator shows
**ILMU AI Live** vs **Offline Fallback**.

## Exception Demo Recipes

- **`InvalidTranscriptException`** — Analyse with a blank or <15-character transcript.
- **`DuplicateMeetingException`** — Commit a meeting with an existing title (case-insensitive).
- **`DepartmentCapacityExceededException`** — Load the sample meeting and commit it 5 times
  without deleting tasks (each department holds max 5 tasks).
- **`TaskNotFoundException`** — Call `DELETE /api/tasks?taskId=T-999`.

## Chrome Extension

Load `chrome-extension/` via `chrome://extensions` → **Load unpacked**. Click the toolbar
icon to dock the MinitAI side panel beside **Google Meet**, **Microsoft Teams (Web)**, or
**Zoom (Web)**:

- **Live Caption Sync** — content script scrapes live captions from the active meeting tab
- **Mic Capture** — `SpeechRecognition` (`ms-MY`)
- **Analyze with ILMU AI** / **Commit to Dashboard** — same REST API as the web GUI
- Quick link opens `http://localhost:8090`

## Priority Score Reference

| Task Type | Score | Deadline Warning |
|---|---|---|
| `URGENT`  | `90 + max(0, 10 - deadlineDays)` | CRITICAL ESCALATION |
| `CLIENT`  | `75 + max(0, 10 - deadlineDays)` | EXTERNAL DEADLINE |
| `ROUTINE` | `40 + max(0, 10 - deadlineDays)` | STANDARD SCHEDULE |

## Build & Verify

```bash
javac -d out -sourcepath src src/minitai/server/AppServer.java   # zero errors

# verify no Java Collections anywhere:
grep -rE "java\.util\.(ArrayList|LinkedList|HashMap|HashSet|TreeMap|TreeSet|List|Map|Set|Collection|Arrays|Optional)" src/ \
  || echo "CLEAN: no java.util collections used"
```
