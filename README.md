# MinitAI 🇲🇾 — Meeting Minutes & AI Task Segregation Dashboard

Turn Malay & Manglish meetings into actionable department tasks, powered by ILMU AI.

> **Extension error fix round (2026-12-03, fifth round).** The Chrome extension's Errors button reported `The ScriptProcessorNode is deprecated. Use AudioWorkletNode instead` from `sidepanel.js (startIlmuWavCapture)` on every mic recording. Fixed by migrating the PCM capture to **AudioWorkletNode** in both capture surfaces (extension panel + web transcribe page): a new `pcm-worklet.js` processor (extension + `frontend/`) batches 128-sample render quanta into 4096-sample blocks and posts them to the main thread, where the existing level-gate / 5s-chunk / 1s-overlap / WAV pipeline is unchanged. The worklet also runs on the audio rendering thread, so main-thread busy periods can no longer drop samples. Flush-on-stop and stop/teardown paths were rewired to the worklet's message port and a captured-state closure. Extension is now **v1.9.0** — reload it in `chrome://extensions` after pulling. Verified live: errors page clean after reload, and a real Record→ASR session on the web page transcribed room speech end-to-end through the new worklet path.

> **ASR accuracy round 4 (2026-12-03).** ILMU ASR voice-to-text efficacy, measured and improved, with a 10,000-case benchmark:
> 1. **Measured error profile (live API):** ILMU ASR v4.2 is the only ASR model YTL AI Labs offers (checked `/v1/models`; `prompt` biasing and `temperature` are ignored upstream). Live probes showed the real errors are *around* the model, not in it: all-lowercase unpunctuated output, name drift ("amir faris" for "Ahmad Fariz"), fabricated narration on silent chunks ("the bird chirps", "the sun was setting behind the mountains"), and whole words vanishing at 5-second chunk boundaries ("a hotfix deployed by tomorrow" disappeared at a cut — verified, then recovered with a 1s rolling overlap).
> 2. **Three-layer accuracy pipeline (new `service/AsrTextNormalizer.java`):** (a) *silence gate* in `IlmuAsrService` — WAV PCM energy measured server-side (RMS/peak, calibrated: speech ~1800 RMS vs ambient ~79), silent chunks rejected with `InvalidAudioException` BEFORE the API call, so hallucinations can't enter the transcript and tokens aren't wasted; (b) *text normalization* — sentence reconstruction (terminators + BM/EN discourse cues), casing restoration (sentence starts, days, months, Q1-Q4, acronyms), word-number digits, shout-case relaxation; (c) *participant name snapping* — exact and context-boosted fuzzy passes (word-level Levenshtein, one drifted token tolerated when the rest match, tuned to the observed "amir faris"→"Ahmad Fariz" drift) plus full-stream overlap dedup.
> 3. **Boundary-word recovery:** the browser recorder (transcribe.html + extension panel) now prepends the previous chunk's last 1 second of PCM to every new chunk, and flushes the residual buffer when recording stops (the final sentence used to be lost). Duplicated words from the overlap are removed server-side by adjacent-repeat dedup.
> 4. **Participants flow to ASR:** `/api/asr/transcribe` accepts repeated `?participants=` params; both frontends send the attendee list with every chunk so name snapping happens in real time.
> 5. **10,000-case benchmark (`service/AsrAccuracyBenchmark.java`, deterministic, zero collections):** simulates the measured error profile on meeting-speech corpora and scores baseline (raw passthrough) vs improved with WER — **5.94% → 0.08% WER (98.6% reduction), exact match 54.4% → 98.5%, well-formatted 0% → 100%, 1978/1978 hallucinations gated, 2867/2878 overlap duplications removed. The program exits non-zero if accuracy ever regresses.** A live eval (`service/LiveAsrEval.java`) on fresh ILMU TTS→ASR round trips confirms **1.52% → 0.96% WER** on real audio, with names and punctuation corrected.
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


MinitAI is a Microsoft Teams-inspired enterprise productivity suite for Malaysian businesses. It captures meetings in `ms-MY / Manglish`, formalizes the transcript into structured meeting minutes, and segregates the extracted action items into four department task boards (Marketing, Finance, Engineering, Operations) — all reviewed by a human before committing to the Java backend.

## Quick Start

```bash
cd minitai

# 1. Compile (JDK 17+)
javac -d out -sourcepath src src/minitai/server/AppServer.java

# 2. Run  (keep .env in the working directory for the live ILMU LLM key)
java -cp out minitai.server.AppServer

# 3. Open
http://localhost:8090
```

Demo accounts (seeded automatically on first start):

| Username | Password   | Full Name   | Role            |
|----------|------------|-------------|-----------------|
| `admin`  | `admin123` | Ahmad Fariz | Meeting Host    |
| `lead`   | `lead123`  | Nurul Aina  | Department Lead |

The login screen also has a **Demo Quick Login** link.

## Screens

| # | Screen | File | What it does |
|---|--------|------|--------------|
| 1 | Login | `minitai/frontend/index.html` | Split-screen enterprise login with role selector and Demo Quick Login |
| 2 | Dashboard | `minitai/frontend/dashboard.html` | KPI row, 4-column department Kanban (capacity 5/dept), task cards with priority & escalation badges, expandable detail panels, department drill-down links, error toast |
| 2b | Department Detail | `minitai/frontend/department.html` | Per-department page: full task breakdown with explanations, routing profile, priority formula, live capacity |
| 3 | New Meeting / AI Transcribe | `minitai/frontend/transcribe.html` | **Live ILMU ASR v4.2 voice transcription** (EN / BM) in 5-second chunks, `.txt` upload, sample transcript loader, Manglish→department mapping preview |
| 4 | Human-in-the-Loop Review | `minitai/frontend/review.html` | Editable formal minutes with **AI keyword highlighting** (participants/departments/deadlines) + AI-recommended task rows before commit |
| 5 | Meeting History & Archive | `minitai/frontend/history.html` | Searchable master-detail list with formal minutes, original transcript accordion, and task outcomes |

All screens share a persistent navigation shell (dark indigo icon rail + top header with global search, workspace badge, "ILMU AI Connected" status pill, and user avatar).

### Try the full flow

1. Open **http://localhost:8090** → sign in (or Demo Quick Login).
2. Click **"+ New Meeting Transcript"** → the transcript is pre-filled with a realistic Manglish meeting.
3. Click **"Analyze with ILMU AI"** → Review screen with formalized minutes and AI-recommended tasks.
4. Edit titles / departments / types / deadlines as needed.
5. Click **"Approve & Commit to System"** → back on the Dashboard with the new tasks. A rejected commit (department full, duplicate title) shows an error toast instead of navigating away.
6. Explore **Meeting History** (MTG-001 … MTG-004) for the master-detail archive view.

## REST API

| Method | Endpoint | Description |
|--------|----------|-------------|
| `POST` | `/api/login` | Body `{"username","password"}` → auth + role |
| `GET` | `/api/departments` | Live department list with routing keys + renameable display names |
| `POST` | `/api/departments/rename` | Body `{"routingKey","newName"}` → renames the display name and syncs every related task (400 `InvalidDepartmentNameException`, 404 `DepartmentNotFoundException`) |
| `GET` | `/api/dashboard` | Department capacity overview with tasks |
| `POST` | `/api/ai/analyze` | Body `{"transcript", "title", "participants", "minutesLanguage"}` → ILMU AI formal minutes + recommended tasks + `keywords` array (participants/departments/deadlines, highlighted in the Review GUI); participant names are fuzzy-corrected to the attendee list (or offline heuristic fallback) |
| `POST` | `/api/asr/transcribe` | Raw audio body + `?language=en\|ms\|manglish` + repeated `?participants=` → ILMU ASR v4.2 live transcription with silence gate, casing/punctuation restoration and participant-name snapping |
| `GET` | `/api/asr/status` | ASR engine availability (`ilmu-asr-v4.2`, supported languages) |
| `POST` | `/api/meetings/commit` | Body `{"title","date","formalMinutes","tasks":[...]}` → commits tasks (max **5 per department**; returns `409 DepartmentCapacityExceededException` when full, `400 DuplicateMeetingException` for repeat titles) |
| `POST` | `/api/tasks/toggle` | Toggle task completion |
| `DELETE` | `/api/tasks` | Remove a task |

**CORS is enabled globally** (`Access-Control-Allow-Origin: *`, `GET, POST, DELETE, OPTIONS`, `Content-Type` header allowed, OPTIONS preflight handled) in `minitai/src/minitai/server/AppServer.java`, so the Chrome extension can call `localhost:8090` without CORS errors.

## Chrome Extension — Meeting Companion (Side Panel)

MinitAI also ships as a **Chrome Side Panel extension** that sits next to Google Meet, Microsoft Teams (Web), and Zoom (Web) and captures live captions while your meeting runs. When Meet's captions are off, the extension turns them on automatically.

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
   - Optional: toggle **"Sync Live Captions"** to also read captions already shown in a Meet / Teams / Zoom tab. This is purely passive — the extension never enables captions or opens the meeting app's language settings. If captions are off, sync simply stays idle.
4. Click **"Analyze with ILMU AI"** (`POST /api/ai/analyze`) — extracted tasks appear as editable rows.
5. Click **"Commit to Dashboard"** (`POST /api/meetings/commit`) to push approved tasks to the board, then use **"Open Full Kanban Dashboard"** to jump to `http://localhost:8090` — the captured transcript is staged first, so the page opens with your meeting in the box (and the dashboard link continues straight into the Analyze → Review flow).
6. **Sign in** with the same account as the web app (e.g. `admin`/`admin123`) — the website and the panel share the session: sign in on either side and the other picks it up.

### Extension files

| File | Role |
|------|------|
| `chrome-extension/manifest.json` | Manifest V3 (v1.7.0); permissions `sidePanel`, `activeTab`, `scripting`, `storage`; host permissions for `localhost:8090`, Meet, Teams, Zoom |
| `chrome-extension/background.js` | Service worker — opens the side panel on icon click, relays caption updates, and relays login/logout sessions (`WEB_SESSION`) and commit notifications between the website tabs and the panel |
| `chrome-extension/content.js` | Detects Meet/Teams, scrapes live captions from the DOM when sync is toggled |
| `chrome-extension/handoff.js` | Content script on `localhost:8090` — bridges the extension ⇄ website: transcript handoff (replace + title + participants + openReview), session adoption, commit notifications (all via `window.postMessage`) |
| `chrome-extension/sidepanel.html` / `.js` / `.css` | The compact Teams-style companion panel UI and logic, including the login card + signed-in user chip |

## Project Structure

```
.
├── chrome-extension/     # Manifest V3 side panel extension
│   ├── manifest.json, background.js, content.js
│   └── sidepanel.html / .js / .css
└── minitai/              # Java backend + 5-screen web UI
    ├── .env              # ILMU AI API key (live mode)
    ├── README.md         # Hackathon rubric notes
    ├── src/minitai/
    │   ├── server/AppServer.java   # HTTP server + JSON API + CORS
    │   ├── service/                # IlmuAiService, IlmuAsrService, AsrTextNormalizer, AsrAccuracyBenchmark, LiveAsrEval, AnalyzeResult, Json
    │   ├── model/                  # Task types (Urgent/Client/Routine), Meeting, Department, User
    │   ├── exception/              # DepartmentCapacityExceededException, DuplicateMeetingException, ...
    │   └── storage/FileManager.java
    └── frontend/                  # Served at localhost:8090
        ├── index.html              # Screen 1: Login
        ├── dashboard.html          # Screen 2: Department Kanban dashboard
        ├── transcribe.html         # Screen 3: New meeting & AI transcription
        ├── review.html             # Screen 4: Human-in-the-loop review
        ├── history.html            # Screen 5: Meeting history & archive
        ├── styles.css              # Teams-inspired design system
        └── app.js                  # Shared shell, icons, toasts, session state
```

## Design Notes

- **Live ASR**: `POST /api/asr/transcribe` forwards recorded audio chunks to ILMU ASR v4.2 (`/v1/audio/transcriptions`, multipart). The transcribe page records with a ScriptProcessor into self-contained WAV chunks (5s + 1s rolling overlap) so text streams in while the meeting runs; English and Bahasa Malaysia are selectable, and the browser Web Speech API is a fallback when the server or ASR is unreachable. **All-participants capture:** a "Capture all participants" toggle (on by default) mixes the meeting tab's audio (`getDisplayMedia`, "Share tab audio") with the mic in a Web Audio graph, so remote speakers are transcribed alongside the local voice — even with headphones. A live status banner (green recording / blue transcribing / red error, with a running word count) shows exactly what the engine is doing. **Accuracy (2026-12-03 round):** 10,000-case deterministic benchmark — WER 5.94% → 0.08% (98.6% reduction), exact match 54.4% → 98.5%; live TTS→ASR eval 1.52% → 0.96%. See the ASR accuracy round note above for the full error model and fixes.
- **Palette**: light canvas `#F5F5F5` / `#FFFFFF`, Teams indigo `#4F52B2` / `#6264A7`, slate borders `#E1E1E1`; semantic badges — Red (UrgentTask), Amber (ClientDeliverable), Blue (RoutineTask), Green (Completed).
- **Error handling**: the Dashboard demonstrates a `DepartmentCapacityExceededException` toast on load, and the server genuinely returns it (HTTP 409) when a department exceeds 5 active tasks; the review screen surfaces rejected commits as toasts instead of navigating away.
- **Offline fallback**: when the ILMU LLM key is missing or the call fails, `IlmuAiService` falls back to a heuristic Malay/Manglish phrase-matching extractor so the demo always works.
