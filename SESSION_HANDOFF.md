# MinitAI — Full Session Handoff Document

**Project:** MinitAI — Malaysian Meeting Intelligence & Task Segregation Workspace
**Event:** UM Fundamentals of Programming (WIX1002 / FOP) Hackathon — Track 5: Business & Productivity
**Powered by:** ILMU AI (YTL AI Labs)
**Date of session:** 2026-11-27
**Purpose of this document:** Complete handoff of everything built, changed, and verified in this session so a new chat can continue without data loss.

---

## 1. Project Overview

MinitAI captures Bahasa Melayu, English, and Manglish (Bahasa Rojak) meeting speech or transcripts, converts them into formal structured minutes via ILMU AI, and recommends department-segregated action items (Marketing, Finance, Engineering, Operations) for human-in-the-loop review before committing to the Java backend.

**Owner:** Ho Jin Xian (Alvin), student at Universiti Malaya (24083966@siswa.um.edu.my), org "University of Malaya" on the ILMU console, hackathon plan "WIX1002 UM Hackathon" (23.3M/700M tokens used, expires 31 Dec 2026).

## 2. Two Working Locations (IMPORTANT)

1. **`C:\Users\User\.ilmucode\workspace\default\`** — the ILMUcode agent workspace. **All work this session happened here** and was verified here (server runs from here).
2. **`E:\FSKTM\WIX1002 Fundementals of Programming\Hackathon\minitai`** — the user's stated project location. An `E:\...\Hackathon\minitai` folder exists (seen in Chrome's folder picker; it contained a `minitai` subfolder). **NOT yet synced with the C: workspace — must be synced before the video/report.**

Within the C: workspace there are effectively **two copies of everything** that ARE in sync (verified identical at end of session):
- Root: `index.html`, `dashboard.html`, `transcribe.html`, `review.html`, `history.html`, `styles.css`, `app.js`, `README.md`, `chrome-extension/`
- `minitai/` folder: `minitai/frontend/` (the UI files the server actually serves), `minitai/chrome-extension/` (identical copy), plus the Java backend, `.env`, and `.txt` data files.

The **server serves files from `minitai/frontend/`** (working directory must be `minitai/` when running). The root-level copies are the editing masters — after any edit, **copy to `minitai/frontend/`** and for extension changes also to `minitai/chrome-extension/`.

## 3. Build & Run (verified working)

```bash
cd "C:\Users\User\.ilmucode\workspace\default\minitai"
javac -d out -sourcepath src src/minitai/server/AppServer.java
java -cp out minitai.server.AppServer
# → serves web UI + REST API at http://localhost:8090
```

- Java on this machine: JDK 27 at `C:\Program Files\Java\jdk-27\bin\java.exe` (compiles fine).
- The server prints `MinitAI server running at http://localhost:8090` and `ILMU AI mode: LIVE (key loaded)` / model on startup.
- **Server port changed from 8080 to 8090** (user request, 2026-11-28). Everything — Java server bind, review.html/index.html fetch calls, extension sidepanel.js/manifest.json host permission, both READMEs — now uses 8090. **After this change the extension MUST be reloaded in chrome://extensions** (host_permissions changed) and the server rebuilt/restarted. Historical 8080 mentions below refer to the old port. Background shell tasks for the server can report "failed" wrappers while the java process survives — always check actual port health with `curl http://localhost:8090/` and `netstat -ano | findstr :8090` before restarting, or you'll hit `java.net.BindException: Address already in use`.
- `.env` in `minitai/` holds `ILMU_API_KEY` (redacted — do not commit), `ILMU_API_URL` (https://api.ilmu.ai/v1/chat/completions), `ILMU_MODEL=ilmu-v3.1`. Read from env vars or `.env`; never hardcoded in `.java`.

## 4. Mandatory FOP Rubric Constraints (from user, strictly enforced)

1. **100% Java backend** — all business logic, models, file I/O, exceptions, ILMU HTTP calls in standard Java (JDK 17+; `com.sun.net.httpserver.HttpServer` + `java.net.http.HttpClient`; no frameworks).
2. **ZERO Java Collections** — no `ArrayList`, `HashMap`, `List`, `Map`, etc. anywhere. Plain arrays (`User[]`, `Meeting[]`, `Department[]`, `Task[]`) with int counters, manual left-shift deletion, custom string-based JSON parser (`Json.java`).
3. **OOP inheritance & polymorphism** — `abstract class Task` with `UrgentTask`, `ClientDeliverable`, `RoutineTask` overriding `calculatePriorityScore()`, `getDeadlineWarning()`, `getTaskType()`.
4. **Custom exceptions** — `DepartmentCapacityExceededException` (max 5 tasks/department), `InvalidTranscriptException`, `DuplicateMeetingException`, `TaskNotFoundException`; thrown in Java, caught in `AppServer`, returned as HTTP 400 JSON so GUI shows exact Java exception names.
5. **Text file persistence** — pipe-delimited `.txt` (`users.txt`, `departments.txt`, `meetings.txt`, `tasks.txt`), newlines escaped (`\n` → `\\n`), save-on-update, reload on restart.

## 5. Complete File Inventory (C: workspace)

### 5.1 Java backend — `minitai/src/minitai/` (18 files, all compile)
- `server/AppServer.java` — HTTP server, static serving from `frontend/`, CORS (see §7), API routes: `POST /api/login`, **`POST /api/register` (added this session)**, `GET /api/dashboard`, `POST /api/ai/analyze`, `POST /api/meetings/commit`, `POST /api/tasks/toggle`, `DELETE /api/tasks`. OPTIONS preflight → 204.
- `service/IlmuAiService.java` — live ILMU call (`ilmu-v3.1`, temperature 0.2, 60s timeout, system prompt demands STRICT JSON `{formalMinutes, tasks:[{title,description,department,taskType,deadlineDays}]}`), plus offline Malay/Manglish keyword fallback parser. Returns `aiSource: "ILMU_LIVE"` or offline.
- `service/Json.java` — custom string-based JSON parser/serializer (no java.util collections).
- `service/AnalyzeResult.java` — analysis result holder.
- `model/Task.java` (abstract) + `UrgentTask.java`, `ClientDeliverable.java`, `RoutineTask.java` — polymorphic task types.
- `model/Department.java`, `model/Meeting.java`, `model/User.java` (username, password, fullName, role).
- `exception/` — `DepartmentCapacityExceededException`, `DuplicateMeetingException`, `InvalidTranscriptException`, `TaskNotFoundException`.
- `storage/FileManager.java` — array-based store, `.txt` persistence, `authenticate()`, **`usernameExists()` + `register()` (added this session — appends user, saves immediately)**, `meetingTitleExists()`, manual array ops.
- Compiled classes in `minitai/out/`.

### 5.2 Web UI — `minitai/frontend/` (masters at workspace root, identical copies)
- `index.html` — Login **with Create Account mode** (added this session): toggle Sign In ↔ Create account (Full Name, Username/Email, Password, Confirm Password, Role dropdown: Meeting Host / Manager, Department Lead). Register → `POST /api/register`; falls back to localStorage `minitai.users` if server unreachable. Demo Quick Login. Seeded accounts: `admin/admin123` (Ahmad Fariz, Meeting Host), `lead/lead123` (Nurul Aina, Department Lead), plus registered `alvin.hjx/secret99` (Alvin Ho Jin Xian, Department Lead) persisted in users.txt.
- `dashboard.html` — KPI row (48 meetings, 14 active tasks, 3 high-priority alerts, capacity 4/4), 4-column department Kanban (capacity 5/dept, red bar when full), task cards (type badge red/amber/blue/green, Priority score, "Escalation: Due in X days", complete/delete icons), `DepartmentCapacityExceededException` demo toast on load, "+ New Meeting Transcript" CTA.
- `transcribe.html` — meeting title + date, Start Voice Recording (pulsing red mic, ms-MY/Manglish pill), Upload .txt, Load Sample Manglish Meeting, pre-filled sample transcript, "Analyze with ILMU AI" → saves transcript to localStorage `minitai.pendingTranscript` → `review.html`; right column: ILMU LLM Live status + Manglish→department mapping table + tips.
- `review.html` — **(fixed this session to actually call the API)** on load, POSTs `minitai.pendingTranscript` to `/api/ai/analyze`, shows "Analyzing…" state, renders real AI formalMinutes (markdown→HTML) into contenteditable minutes editor, real task rows (title/department/type/deadline editable, remove X) with AI priority + deadlineWarning badges, "✦ ILMU LIVE" / "Offline Fallback" pill, empty/failed states with toasts. Sticky bar: Back to Edit, Approve & Commit → `POST /api/meetings/commit` (on rejection: toast + stay; on network fail: localStorage `minitai.committedTasks` fallback → dashboard). Commit disabled if 0 tasks.
- `history.html` — searchable master list (MTG-001…004 demo meetings) + detail: formal minutes, collapsible "View Original Manglish Transcript" accordion, task list with completion badges.
- `styles.css` — Teams-inspired design system (canvas #F5F5F5/#FFFFFF, indigo #4F52B2/#6264A7, borders #E1E1E1; red=Urgent, amber=ClientDeliverable, blue=Routine, green=Completed).
- `app.js` — shared shell (dark indigo icon rail + topbar with global search, "YTL / UM Hackathon Workspace" badge, "ILMU AI Connected" pill, user avatar), ICONS svg set, `MinitAI.login()/logout()` session (localStorage `minitai.user`), `showToast()`, `CAPACITY_DEMO_EXCEPTION`. **Contains the renderShell() fix (see §6.3).**

### 5.3 Chrome extension — `chrome-extension/` (identical copy in `minitai/chrome-extension/`)
- `manifest.json` — MV3, permissions `sidePanel`, `activeTab`, `scripting`; host permissions `http://localhost:8090/*`, `https://meet.google.com/*`, `https://teams.microsoft.com/*`; `side_panel.default_path: sidepanel.html`; background service worker; icons 16/48/128 (indigo solid PNGs generated via `server/IconGen.java` — wait, IconGen lives in the root `server/` dir which was deleted; see §6.4).
- `background.js` — opens panel on icon click; relays `CAPTIONS_UPDATED` and **`CAPTIONS_STATUS`** (new) to panel; auto setOptions on Meet/Teams tab loads.
- `content.js` — **(rewritten this session)** robust caption scraping: Meet selector list (`.a8cCxd`, `.iTTsbe`, `.KMdsef`, aria-label "caption"/"sarikata"/"terjemahan", Teams `data-tid` selectors) + generic fallback; MutationObserver **+ 800ms polling**; `findCaptionToggle()` locates Meet's CC button by aria-label; reports status (`capturing` / `waiting` / `captions-off` + `toggle-available`); handles `TOGGLE_SYNC`, `PING_PLATFORM`, **`ENABLE_CAPTIONS`** (clicks Meet's CC button).
- `sidepanel.html/.css/.js` — Teams-style companion: Live Meeting Sync toggle, **status indicator (green capturing / amber none / red off)** + **"▶ Enable Meet Captions (CC)" button** (new), Mic Voice Capture (Web Speech API, ms-MY), Manual Paste box, "✦ Analyze with ILMU AI" → `POST /api/ai/analyze` (normalizes `taskType`/`department`/`deadlineDays`; offline heuristic fallback), editable task rows, "✓ Commit to Dashboard" → `POST /api/meetings/commit` (sends `title` "Side Panel Capture <date>", `date`, `transcript`, `formalMinutes`, `tasks`), "Open Full Kanban Dashboard ↗" → `http://localhost:8090`.

### 5.4 Data files — `minitai/`
- `users.txt` (3 lines): `admin|admin123|Ahmad Fariz|Meeting Host`, `lead|lead123|Nurul Aina|Department Lead`, `alvin.hjx|secret99|Alvin Ho Jin Xian|Department Lead`
- `departments.txt`: Marketing, Finance, Engineering, Operations
- `meetings.txt` (3): M-1 "Q3 Client Pitch Prep (Manglish)" (full sample transcript + ILMU minutes), M-2 "Smoke Test Meeting A", M-3 "E2E Verification Meeting"
- `tasks.txt` (6): T-1…T-6 (T-5, T-6 from session smoke tests; format `id|title|desc|dept|meetingId|status|deadlineDays|type`)
- `server.log`, `README.md` (hackathon rubric notes, demo accounts)

## 6. Key Events This Session (chronological)

1. **Built the 5-screen UI + extension + a standalone Java server** (`server/AppServer.java`, `IconGen.java` at workspace root) — all verified working.
2. **Port-8080 conflict:** a more complete parallel `minitai/` Java project appeared in the workspace mid-session (its own AppServer, models, exceptions, FileManager, live ILMU integration) and took the port; the root `server/` dir was removed in that change. **Resolution:** adopted the `minitai/` project as the backend; copied my 5-screen UI into `minitai/frontend/`; deleted duplicate; realigned the extension's commit payload to its API (`title`, `date`, `formalMinutes`, `tasks`; analyze normalizes `taskType`/`deadlineDays`).
3. **"localhost not loading" bug:** every screen except login hung — Chrome "Page Unresponsive" → `RESULT_CODE_HUNG`. **Root cause:** infinite loop in `renderShell()` in `app.js` (a `while` re-appended trailing `<script>` tags to `<body>` without removing them, so the loop never terminated). **Fix:** replaced with `for (const el of Array.from(document.body.children).slice(1))` that skips SCRIPT/LINK/STYLE/toast-region. Deployed to `minitai/frontend/`; killed the hung tab; reload verified the full Kanban renders.
4. **IconGen note:** the icon PNGs were generated by a throwaway `server/IconGen.java` which no longer exists; the PNGs themselves are committed in `chrome-extension/icons/` and need no regeneration.
5. **Create Account feature (user request "otherwise we would always be checking it out as a guest"):** added `FileManager.usernameExists()`/`register()`, `POST /api/register` in AppServer (validates: username+password required, password ≥ 6 chars, no `|` char, role must be exactly "Meeting Host / Manager" or "Department Lead"; duplicate → 409 `DuplicateUsernameException`; success → 201 + persists to users.txt), and login-screen Create Account mode with localStorage fallback. **Verified live:** register `alvin.hjx` OK, duplicate rejected, short password rejected, login with new account OK, users.txt shows the new line.
6. **"Extension does nothing when I talk in Meet" fix:** Meet captions were OFF and the old panel never said so + selectors were fragile. Rewrote `content.js` (robust selectors + polling + CC-button detection + status reporting), added `ENABLE_CAPTIONS` handler, background relays `CAPTIONS_STATUS`, panel got a status indicator + "Enable Meet Captions (CC)" button. Extension was reloaded in Chrome (service worker active). **Final live verification was NOT completed** because the Meet tab got closed — user must re-test (see §9).
7. **"Analyzer doesn't process the transcript" fix:** the web UI never called the analyzer — the transcribe button only stashed the transcript in localStorage and review.html displayed **hardcoded demo minutes/tasks**. **Fix:** review.html now POSTs to `/api/ai/analyze` on load, renders real minutes + tasks (with priority/deadlineWarning badges, LIVE/offline pill, loading/error/empty states, commit guarded on 0 tasks). Verified: request returns `ILMU_LIVE` with Marketing/Finance/Engineering tasks; hardcoded list removed from served page.

## 7. Backend Behavior Verified Live (curl)

- `GET /` and all pages/styles/scripts → 200; unknown page → 404; `OPTIONS` preflight → 204 with `Access-Control-Allow-Origin: *`, `GET, POST, DELETE, OPTIONS`, `Content-Type`.
- `POST /api/login` `admin/admin123` → `{ok, username, fullName, role}`.
- `POST /api/register` → 201; duplicate → 409 `DuplicateUsernameException`; password < 6 → 400 `InvalidRegistrationException`.
- `POST /api/ai/analyze` with sample Manglish → `aiSource: "ILMU_LIVE"`, formal minutes (Agenda/Discussion/Action Items), tasks correctly segregated (Finalize Client Pitch Slides→Marketing/CLIENT, Review Pitch Budget→Finance/CLIENT, Fix Login Bug→Engineering/URGENT, + Operations). Empty transcript → `InvalidTranscriptException`. Non-JSON body → `InvalidTranscriptException`. Note: analysis takes a few seconds (60s timeout) — brief "Analyzing…" is normal.
- `POST /api/meetings/commit` requires `title`, `date`, `formalMinutes`, `tasks[]` (missing → `InvalidMeetingException`; duplicate title → `DuplicateMeetingException`; full department → 409 `DepartmentCapacityExceededException` "Marketing department is full (max 5 tasks)"). Task routing by department now correct (earlier bug with a `window.length() > 200` guard was fixed).
- `GET /api/dashboard` → departments with capacity/taskCount/tasks.

## 8. Chrome Extension State in the User's Browser

- Loaded as **unpacked** from `C:\Users\User\.ilmucode\workspace\default\chrome-extension`, ID `koccncfcifijpnmciagnclfpebcmgphc`, v1.0.0 "MinitAI Meeting Companion", **enabled, pinned to toolbar**, service worker active after last reload.
- Developer Mode is ON in `chrome://extensions`.
- The side panel was opened and its UI verified (Analyze button, sync toggle, status line, dashboard link).
- **After any extension file edit: click the ↻ Reload button on the extension card** (or at `chrome://extensions/?id=koccncfcifijpnmciagnclfpebcmgphc`).

## 9. Outstanding / TODO (next steps for the new chat)

0f. **Department renaming + dark mode round (2026-12-03, later):** both verified live in the browser.
   (a) **Renameable departments:** `Department` model now has `routingKey` (fixed: Marketing/Finance/Engineering/Operations, used by AI classification + capacity) + renameable `displayName`. `departments.txt` format is `routingKey|displayName` (legacy single-name lines auto-migrate on load via `resolveRoutingKey`). `FileManager.renameDepartment()` validates (blank/pipe/>30 chars/duplicate → `InvalidDepartmentNameException`; bad key → `DepartmentNotFoundException`, both new custom exceptions in `exception/`), renames the department AND rewrites every matching task's department in tasks.txt, saves, rebuilds. New routes in AppServer: `GET /api/departments`, `POST /api/departments/rename` (+ `routingKey` now included in `/api/dashboard` department objects). `IlmuAiService` takes a `String[][] departments` routingKey→displayName mapping: the live prompt still demands routing keys in JSON tasks but tells the model the display names for prose ("Marketing is called \"Pemasaran\""), task departments are stored under display names, offline minutes get `replaceDepartmentNames()`, keywords use display names. `handleCommit` resolves task departments via `resolveLiveDepartment()` (routing key OR display name). Frontend: `MinitAIDepts` object in app.js (fetch/cache/TTL/rename + `minitai:deptschange` event) replaces all hardcoded DEPTS arrays; rename modal `openDepartmentRenameModal()` (pencil buttons on every board column header + department page button); dashboard/department/review/transcribe/history all re-render on dept change; department.html resolves by routing key first. Extension sidepanel.js: DEPTS is now a live object with `.refresh()/.includes()/.list`. **Verified live:** rename Marketing→Pemasaran + Finance→Kewangan synced tasks.txt, dashboard columns, dept page (?dept=Finance shows "Kewangan Jabatan"), review dropdowns + keyword legend, AI minutes prose ("Marketing (Pemasaran)"), commit-by-display-name routing, restart persistence, all validation errors; then restored canonical names for a clean demo baseline.
   (b) **Dark mode:** `[data-theme="dark"]` CSS-variable palette in styles.css (dark surfaces/borders, adjusted badges/marks/login gradient) + `MinitAITheme` engine in app.js (localStorage `minitai.theme`, applied before first paint, `minitai:themechange` event, `syncThemeToggle()` sun/moon icon). Toggle button in the topbar (renderShell) AND on the login screen (index.html `#loginThemeToggle`). Verified on dashboard/department/review/login in the browser; keyword marks and badges restyled for dark.
   (c) Server rebuilt and restarted on 8090 with this build (background task); all root↔frontend↔chrome-extension copies verified in sync; Collections audit re-run clean (no java.util anywhere); departments.txt/tasks.txt back to canonical names after testing.

0e. **Keyword highlighting + department drill-down feature round (2026-12-03):** two user-requested features, all verified live in the browser.
   (a) **AI keywords & participant fidelity:** `AnalyzeResult` gained a `keywords` field; `IlmuAiService` extracts keywords (participant names that appear in the minutes, departments with tasks, deadline phrases incl. BM day names) via `extractKeywords()`, and `correctParticipantNames()` (word-level Levenshtein ≤ 2 for 5+ letter words, multi-word name matching with punctuation preservation) snaps ASR misspellings to the exact attendee list — applied to minutes + task titles/descriptions in BOTH the live and offline paths. The live system prompt now demands exact participant spelling. `/api/ai/analyze` returns `keywords: [...]`; `review.html` highlights them in the minutes editor (`mark.kw`, `kw--name`/`kw--dept`/`kw--date` classes) with a legend under the editor; classify/highlight run on HTML-ESCAPED text (the old renderer injected raw AI HTML — fixed).
   (b) **Dashboard expandable cards + department pages:** every task card has a "Details" toggle (`toggleCardDetail()`) expanding an inline explanation panel (source meeting, deadline, exact priority formula per task type, capacity status — i18n keys `dash.exp.*`); each department column header links to the NEW `department.html?dept=…` page (6th screen, `renderShell('departments')`) showing all tasks with always-open explanations, a routing profile per department (EN+BM), the priority formula reference, and live capacity. All strings in `lang.js` EN+BM.
   (c) **`Json.add()` growth bug (pre-existing, found live):** arrays past the initial capacity of 8 dropped the first new item and left a null hole → NPE in `serialize()`. Fixed to grow in place (items is no longer final). Verified with 9-element test + live API.
   (d) Server rebuilt and running on 8090 with this build; all root↔frontend copies verified in sync; Collections audit re-run clean (comments only).

0. **ILMU ASR v4.2 integration (done 2026-11-28, this session):** new `service/IlmuAsrService.java` (multipart forward to `https://api.ilmu.ai/v1/audio/transcriptions`, model `ilmu-asr-v4.2`, languages `en`/`ms` only — plain Java, no collections, boundary from `Math.random()`), new `exception/InvalidAudioException.java`, two new routes in `AppServer`: `POST /api/asr/transcribe?language=en|ms` (raw audio bytes as request body; 400 `InvalidAudioException` for empty audio / unsupported language, 502 `AsrServiceException` on upstream failure) and `GET /api/asr/status`. `.env` gained `ILMU_ASR_URL=https://api.ilmu.ai` and `ILMU_ASR_MODEL=ilmu-asr-v4.2`. `transcribe.html` was reworked: "Start Live Transcription" uses MediaRecorder with 5-second chunks POSTed to the server so the transcript streams in live during the meeting; language selector (Bahasa Malaysia / English); Web Speech API fallback if the server is down or a chunk fails; LIVE status line under the button (probe via `/api/asr/status`). Extension `sidepanel.js` mic now records and chunks to ILMU ASR too, falling back to Web Speech; `sidepanel.html` status pill updated. **Accuracy verified end-to-end through `/api/asr/transcribe` with ILMU TTS (`ilmu-tts-v2`, voices nova/marin) generated audio: English 28/28 words exact (100%), BM 23/25 (92%, two spelling variants).** BM ASR output also verified to flow through `/api/ai/analyze` (`ILMU_LIVE`, correct Marketing/Finance/Engineering segregation). Server rebuilt and restarted on 8090; frontend/extension copies synced. NOTE for the demo video: recording uses the browser mic, so test in the actual browser; the accuracy numbers above are from server-side curl tests with generated audio.

0b. **"Meet captions not transcribing" fix (2026-11-28, same session):** root causes found and fixed in the extension. (a) `content.js` never turned captions ON — it only scraped, so with Meet CC off (the default) nothing appeared; it now clicks Meet's CC button automatically when sync starts (retry loop ~30s for lazy-rendered toolbars) and reports `enabling-captions` status. (b) Caption duplication bug: `pushCaptions()` re-appended the same visible line on every DOM mutation, so one sentence became "hello hello hello"; now a line is only folded in when the visible caption text CHANGES. (c) Manifest v1.1.0: added host permissions `https://teams.live.com/*` and `https://*.zoom.us/*` so the extension now works on Google Meet, Teams (both domains) and Zoom (Web) — the extension was RELOADED in the user's Chrome (verified: version 1.1.0, new hosts in site access list, "Reloaded" toast seen). (d) `sidepanel.js` mic: if ILMU ASR rejects 2+ chunks (e.g. browser webm quirk), the running capture auto-switches to Web Speech so audio is never lost. Also verified: ILMU ASR accepts flac/m4a/mp3/mp4/mpeg/mpga/ogg/wav/webm, but the `filename` extension we send steers decoding — `.opus` filename is REJECTED while the same bytes as `.ogg` work; MediaRecorder chunks are sent as `chunk.webm` and webm is in the supported list. TTS (`/v1/audio/speech`) supports flac/mp3/opus/wav (no webm); valid voices: ash, echo, nova, onyx, sage, alloy, cedar, coral, fable, marin, verse, ballad, shimmer, voice_1..5.
0d. **Manglish mode + WAV chunking rework (2026-11-28 ~01:19, parallel session on this machine):** another session modified `IlmuAsrService.java` (SUPPORTED_LANGUAGES now `en`/`ms`/`manglish`; for `manglish` the `language` multipart field is OMITTED so ILMU ASR auto-detects BM+EN mix per chunk — verified live 2026-11-28: a Manglish TTS sample came back perfectly transcribed) and rewrote the browser mic capture in `transcribe.html` (and sidepanel.js) to use ScriptProcessor → self-contained 16-bit mono WAV chunks instead of MediaRecorder webm timeslice chunks. Reason (their comment, confirmed by my earlier format tests): MediaRecorder timeslice chunks are webm FRAGMENTS without headers, which ILMU ASR rejects; only the first chunk of a recording is self-contained. So `chunk.wav` is now the filename everywhere. AppServer unchanged in this round. Server (PID 8156) runs this build; all master/served/extension copies verified in sync; source recompiles clean. `/api/asr/status` now reports `["en","ms","manglish"]`.

0c. **"Don't force live captions" rework (2026-11-28, third fix round — user request):** the user did NOT want captions required, Meet kept prompting for caption language when the extension auto-clicked CC, and "Arrow_downwardJump to bottom" leaked into transcripts. Extension is now v1.2.0 (reloaded & verified in user's Chrome). (a) The auto-CC clicker was REMOVED entirely from `content.js` — caption sync is now purely passive (only reads captions already rendered; never clicks the meeting app's buttons or opens its settings). (b) Side panel restructured mic-first: "Record Mic → ILMU ASR" is the primary action with a BM/EN language selector; it transcribes from the mic in 5s chunks with no captions needed anywhere. (c) "Sync Live Captions" is now an explicitly OPTIONAL toggle (labelled "Optional: Sync Live Captions (Meet / Teams / Zoom)") with its own status line that says "No captions detected (they may be off) — mic recording still works." (d) `arrow_downwardJump to bottom` bug fixed: `content.js` now filters Meet UI chrome (regex `UI_TEXT_FILTER` + leading `arrow_downward` strip) before folding caption lines into the transcript. (e) Mic status line shows live progress ("ILMU ASR transcribed N words"). Removed the "Enable Meet Captions (CC)" button and `ENABLE_CAPTIONS` handler from the panel/content script. IMPORTANT: the web app transcribe.html already works mic-only (its ASR path never touched captions); only the extension needed the rework. NOTE: the language selector in the panel/HTML now also offers Manglish (see 0d) — sidepanel.js manglish support came from the parallel session.
2. **Sync C: workspace → E:\FSKTM\WIX1002 Fundementals of Programming\Hackathon\minitai** (user's official project dir). Never done this session.
3. **Final code audit** for the rubric: line-by-line zero-java.util-Collections sweep of all 18 Java files (spot-checks passed: `User[] users`, `server.setExecutor(null)` — avoids `Executors` thread pools; but the session's additions `register()`/`handleRegister()` and everything else needs the formal audit), confirm live ILMU API response, `.txt` reload-on-restart, and trigger all 4 custom exceptions deliberately.
4. **Record the 5–7 min video** (code walkthrough, live GUI demo, .txt reload demo, deliberately trigger each custom exception).
5. **Write the FOP Project Report** (.docx/.pdf: UML class diagram, class descriptions, code snippets, output screenshots).
6. **README.md at workspace root** documents structure/API/extension-install — should be reconciled with `minitai/README.md` (hackathon rubric notes) and updated with Create Account + analyzer fixes.
7. `.env` is plaintext in the project dir — add `.gitignore` before pushing anywhere public.

## 10. Session Workflows & Gotchas (for the next agent)

- **Editing UI files:** edit root masters → `cp <file> minitai/frontend/` → hard-refresh browser (F5). Extension files: edit root `chrome-extension/` → copy to `minitai/chrome-extension/` → click Reload on the extension card.
- **The server must run with CWD = `minitai/`** (it serves `frontend/` relative to CWD and reads `.env` from CWD).
- **No Node/Python on this machine** — for JS syntax checks a throwaway Java brace-balance checker was used (it false-positives on template literals `${}`); Python is absent, `node` is absent. Java and Git Bash are available.
- **Background server tasks** die if their shell task is stopped; restart with the §3 command. An old server may still hold port 8080 — check `netstat -ano | findstr :8090` and kill the stale PID first (`powershell Stop-Process -Id <pid> -Force`).
- **Chrome automation notes** (if using computer-use again): the user's Chrome is on display 2 (multi-monitor); a fullscreen game (Wuthering Waves) often grabs focus; Chrome's `chrome://extensions` Developer-mode toggle ignores plain AXPress — use `perform_action` AXToggle on it; the "Load unpacked" folder dialog needs the path typed into the "Folder:" field then "Select Folder"; a second Chrome window/process hosts file dialogs. One earlier folder-picker attempt picked a wrong folder (`E:\...\Hackathon`) producing a "Could not load manifest" error — that's why the extension is loaded from the C: path.
- **User context:** student is also running ILMUcode with an ILMU API key from the UM hackathon plan (console.ilmu.ai, org University of Malaya) — the `.env` key is theirs, credit balance was ~RM 19.94 with 669.9M tokens remaining.
- The user's in-app browser had localhost tabs; the Meet window was separate. User personality: casual, hackathon student; wants things tested for real.

## 11. Quick Reference — API Contract

| Method | Path | Body | Success | Errors |
|---|---|---|---|---|
| POST | /api/login | `{username, password}` | 200 `{ok, username, fullName, role}` | 400 InvalidCredentialsException |
| POST | /api/register | `{username, password, fullName, role}` | 201 `{ok, username, fullName, role}` | 400 InvalidRegistrationException (validation), 409 DuplicateUsernameException |
| GET | /api/dashboard | — | 200 departments+tasks | — |
| POST | /api/ai/analyze | `{transcript, title?}` | 200 `{aiSource, formalMinutes, tasks:[{taskId,title,description,department,meetingId,deadlineDays,status,taskType,priorityScore,deadlineWarning}]}` | 400 InvalidTranscriptException |
| POST | /api/asr/transcribe | raw audio bytes + `?language=en\|ms&filename=` | 200 `{ok, engine:"ilmu-asr-v4.2", language, text}` | 400 InvalidAudioException, 502 AsrServiceException, 503 AsrNotConfiguredException |
| GET | /api/asr/status | — | 200 `{ok, engine, live, languages:["en","ms"]}` | — |
| POST | /api/meetings/commit | `{title, date, transcript, formalMinutes, tasks:[{title, department, type, deadlineDays, description?}]}` | 200 `{ok, meetingId, committedTasks, tasks, aiSource}` | 400 InvalidMeetingException (missing fields/tasks), 400 DuplicateMeetingException, 409 DepartmentCapacityExceededException |
| POST | /api/tasks/toggle | task id | 200 | 404 TaskNotFoundException |
| DELETE | /api/tasks | task id | 200 | 404 TaskNotFoundException |

CORS on every response: `Access-Control-Allow-Origin: *`, `Access-Control-Allow-Methods: GET, POST, DELETE, OPTIONS`, `Access-Control-Allow-Headers: Content-Type`; OPTIONS → 204.

taskType enum: `URGENT` | `CLIENT` | `ROUTINE`. Department names: `Marketing` | `Finance` | `Engineering` | `Operations`. Max 5 active tasks per department.
