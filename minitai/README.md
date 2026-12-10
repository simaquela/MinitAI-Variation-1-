# MinitAI — quick start & submission notes

Turns Bahasa Melayu / English / Manglish / Chinese meetings (live mic via ILMU ASR, pasted or uploaded `.txt`) into formal minutes and department tasks (a company starts with Marketing, Finance, Engineering, Operations; management adds or removes departments), reviewed by a human before saving. WIX1002 FOP Hackathon, Track 5: Business & Productivity.

See the [evaluator walkthrough](../README.md#evaluator-walkthrough) for current setup, the offline demo, draft storage and recovery.

## Run

```bash
javac -d out -sourcepath src src/minitai/server/AppServer.java   # zero errors
java  -cp out minitai.server.AppServer                            # console menu + web server
```

- The server reads `config.txt` from the working directory (run from inside `minitai/`). `SERVER_PORT` defaults to 8090. The web GUI is at http://localhost:8090 (guest mode: "Login as guest").
- No `ILMU_API_KEY` in config.txt? The app still runs — AI features (minutes analysis, ASR, the Lambtae assistant) show a clear fallback message; everything else works.
- Console menu: text menu with `Scanner` input (login / register / guest, meetings, tasks, ask, teams) alongside the GUI, per the assignment brief.
- See [demo sign-ins](../README.md#demo-sign-ins) for the default usernames, passwords, and company roles.

## Java topics coverage

| Topic | Where |
|---|---|
| Classes & objects | 92 classes in `src/minitai/`: 34 model, 28 service, 5 storage, 2 server, 1 console, 22 custom exceptions |
| Inheritance & polymorphism | `Task` → `UrgentTask`/`ClientDeliverable`/`RoutineTask`; `User` → `MeetingHost`/`DepartmentLead`/`GuestUser`; `Workspace` → `PersonalWorkspace`/`TeamWorkspace`/`SampleWorkspace`; `Message` → `ChannelMessage`/`TaskComment`; `CompanyRole` → `ManagementRole`/`SupervisorRole`/`EmployeeRole`; `Review` → `AIReview`/`HumanReview` (6 abstract parents) |
| Custom exceptions | 22 in `exception/`, thrown and caught — see the demo recipes below |
| Text files | `users.txt`, `teams.txt`, `team_members.txt` (`teamId|username|role|joinedDate|lastReadSeq|department|jobTitle`); per workspace: `departments.txt`, `meetings.txt`, `tasks.txt`, `messages.txt`, `task_history.txt`, `submissions.txt`, `reviews.txt`, `review_criteria.txt`; reports in `reports/` |
| Text menu (Scanner) | `console/ConsoleMenu.java` |
| HTTP server | `server/AppServer.java` (`com.sun.net.httpserver`) |
| AI through one class | `service/AIHelper.java` — `String ask(String prompt)` + `transcribe(...)`, `HttpURLConnection`, JSON with `indexOf`/`substring` |
| API key | `config.txt` (git-ignored), template `config.example.txt` |
| Fallback | `AIServiceException` → clear fallback message + offline parser; the rest keeps working |
| AI log | `ai_log.txt` — every AI reply shown to a user (and every fallback) |
| Plain arrays, no collections | audited: no `java.util` collections anywhere (`java.util.Scanner` for the console menu is allowed) |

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
| `InvalidQuestionException` | Ask the assistant a blank question (console option 11, press Enter) |
| `TeamNotFoundException` | Join a team with a wrong invite code (Team page, or console option 12 → `J`) |
| `InvalidTeamException` | Join a team you are already in, or try to leave a team you own |
| `InvalidMessageException` | Send a blank channel message or comment through the API, or post to the channel of your Personal workspace |
| `InvalidActionException` | Ask Lambtae "What is overdue?", mark that task done on the dashboard, then click the old "Mark … done" button in the chat |
| `UnauthorizedActionException` (owners) | As a team member, try to assign a task that someone else owns (task panel or console option 16) |
| `DepartmentCapacityExceededException` (advice) | On the review screen add tasks to a full department: the capacity panel offers moves and **Ask ILMU AI**; in the console option 8 prints the advice |
| `InvalidRegistrationException` (username) | Register the username `a b` or `<x>` |
| `InvalidSubmissionException` | As `staff`, open one of your tasks in **My tasks** and submit it with no work description |
| `SubmissionNotFoundException` | Call `/api/work/review` with a submission id that does not exist (e.g. `S-999`) |
| `InvalidMeetingException` | Plan an upcoming meeting with a past date or a link that is not `https://` |
| `InvalidAudioException` | Record a silent microphone chunk: it is rejected before ILMU ASR is called |
| `DepartmentNotFoundException` | Rename or move a task to a department key that does not exist (`/api/departments/rename`) |
| `NoCompanyException` | In the console, as a member of only one company (e.g. `staff`), leave it (option 15 → `L` → `YES`); you are logged out, then log in again and join or create one with option 12 |
| `WorkspaceSaveException` | Make a workspace's `tasks.txt` read-only and save a meeting: the draft is kept and the error explains how to retry |
| `UnauthorizedActionException` (teams) | Sign in as `lead` and try to create a team (console option 12 → `C`), or open another team's data with `?ws=T-2` |

## Priority Score Reference (polymorphism)

| Task Type | Score | Deadline Warning |
|---|---|---|
| `URGENT`  | `90 + bonus` | CRITICAL ESCALATION |
| `CLIENT`  | `75 + bonus` | EXTERNAL DEADLINE |
| `ROUTINE` | `40 + bonus` | STANDARD SCHEDULE |

`bonus = 10 - daysLeft`, clamped to 0-15, where `daysLeft` comes from the task's real due date (`Task.getDaysLeft()`). Overdue and due-today tasks share one wording in `Task.commonDeadlineWarning()` ("OVERDUE: was due ...", "DUE TODAY").

## ASR accuracy round 5 (2026-12-06)

> Transcript post-processing checked with a **50,000-case synthetic regression benchmark evenly distributed across all four supported languages** (12,500 cases each: English, Bahasa Melayu, Manglish, Chinese):
> 1. **Production bug fixed — overlap duplication was never actually removed.** The recorders prepend the previous chunk's 1s tail to every chunk, and the round-4 claim "server-side dedup removes the duplicated run" was wrong: the endpoint was stateless and `IlmuAsrService` never called any dedup, so every chunk boundary left duplicated words in real transcripts (the old benchmark tested a pipeline production never ran). Fixed with a proper streaming design: `POST /api/asr/transcribe` now accepts `?session=<id>` (generated per recording by transcribe.html and the extension), `IlmuAsrService` keeps the previous chunk's RAW text in a bounded session table (plain arrays, ring of 16), and `AsrTextNormalizer.stripChunkOverlap` removes the exact suffix/prefix word run (4-8 character run for Chinese) from each new chunk. `POST /api/asr/session-end` releases the state on stop.
> 2. **Chinese hallucination-gate bug fixed.** `isLikelyHallucination(text)` marked any ≤7-"word" text that merely CONTAINED a filler phrase as fabricated — Chinese has no spaces, so a whole real sentence counted as one word and got deleted. Now the gate only fires when the text consists SOLELY of hallucination phrases (greedy full cover), and a new `stripHallucinationTails` removes fabricated phrases tacked onto the end of otherwise real speech ("…confirm the budget thank you" → "…confirm the budget", longest-match wins).
> 3. **Content-preservation bug fixed.** The normalizer digitized recognized word-numbers ("komplen dua kali" → "komplen 2 kali") — rewriting recognized words changes meaning and hurt Manglish accuracy. Word-to-digit conversion removed; only casing of fixed-form tokens (Q1-Q4, acronyms, days, months) is restored. Chinese now also restores a lost sentence-final 。.
> 4. **Chunk-level hallucination gate in production.** `IlmuAsrService.transcribe` now applies the tail strip + gate to every returned chunk (the PCM energy gate cannot measure non-WAV payloads), returning `AsrChunk{raw, text}` so stream callers can chain the raw text for overlap dedup.
> 5. **50,000-case synthetic regression benchmark (`service/AsrAccuracyBenchmark.java`, deterministic LCG seed 20261206, zero collections):** runs each case as a stream of chunks through the EXACT production pipeline (tail strip → gate → overlap dedup → normalize) vs raw passthrough, scored per language (WER for en/ms/manglish, character error rate for zh) — **error rate 5.56% → 0.38% (93.2% reduction); exact match 53.78% → 93.87%; well-formed 0% → 100%.** Per language: en 0.24% / ms 0.07% / manglish 0.70% / zh 0.49% error. The program exits non-zero unless accuracy improves for EVERY language. Run: `java -cp out minitai.service.AsrAccuracyBenchmark [logpath]`.

## Build & Verify

```bash
javac -d out -sourcepath src src/minitai/server/AppServer.java   # zero errors

# verify no Java Collections anywhere (java.util.Scanner for the console menu is allowed):
grep -rE "java\.util\.(ArrayList|LinkedList|HashMap|HashSet|TreeMap|TreeSet|List|Map|Set|Collection|Arrays|Optional)" src/ \
  || echo "CLEAN: no java.util collections used"
```
