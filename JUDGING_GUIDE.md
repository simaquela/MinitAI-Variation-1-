# MinitAI judging guide

Keep three windows open during judging. Use the server terminal to show Java running, Chrome to show the app and its requests, and VS Code to show the implementation. Open a second PowerShell tab for manual API calls.

## Start MinitAI locally

From the Hackathon folder, double-click [`start-minitai.bat`](start-minitai.bat). Leave the server window open. Go to [http://localhost:8090](http://localhost:8090) and choose **Demo quick login**, or sign in with the local demo credentials `admin` / `admin123`. If the terminal prints a different port, use that port throughout this guide.

If the judge asks you to compile and start it yourself, use these PowerShell commands from the Hackathon folder. Use JDK 17 or newer. Run either the launcher or these commands for a given port.

```powershell
cd minitai
javac --release 17 -encoding UTF-8 -d out -sourcepath src src/minitai/server/AppServer.java
java -cp out minitai.server.AppServer
```

To show the source, run `code .` from the **Hackathon** folder in a separate terminal or open that folder in VS Code. Press **Ctrl+P**, type the file name, then use **Ctrl+F** to find the method named below. The Java server serves the web files under [`minitai/frontend/`](minitai/frontend/).

## Open and call the API

### Show the JSON in Chrome

| Open | What to point out |
| --- | --- |
| [http://localhost:8090](http://localhost:8090) | The MinitAI web app |
| [http://localhost:8090/api/status](http://localhost:8090/api/status) | `ok: true` means the server responded. `aiLive` indicates whether ILMU is configured. |
| [http://localhost:8090/api/asr/status](http://localhost:8090/api/asr/status) | The live speech-to-text configuration |

**Say this**

> “The same Java process serves the website and the API. Offline drafting still works when `aiLive` is false.”

### Send an authenticated GET from PowerShell

Run this in the second PowerShell tab. The login response stays in `$login`, so the bearer token stays out of the displayed output. Use the local demo account for the presentation.

```powershell
$base = 'http://localhost:8090'
$credentials = @{ username = 'admin'; password = 'admin123' } | ConvertTo-Json

$login = Invoke-RestMethod -Uri "$base/api/login" -Method Post `
  -ContentType 'application/json' -Body $credentials

$headers = @{ Authorization = "Bearer $($login.sessionToken)" }

Invoke-RestMethod -Uri "$base/api/meetings" -Headers $headers |
  ConvertTo-Json -Depth 8
```

If the list is empty, save a sample meeting or run the draft request below. To show workspace IDs, call `Invoke-RestMethod -Uri "$base/api/workspaces" -Headers $headers`. For a specific workspace, append `?ws=WORKSPACE_ID` to the meetings URL using an ID returned for that account.

### Send a POST that drafts a meeting

Use the same PowerShell tab so `$base` and `$headers` are still defined.

```powershell
$draft = @{
  title = 'Judging API demo'
  transcript = 'Aina will update the marketing slides before 2027-01-15.'
  participants = @('Aina')
  minutesLanguage = 'en'
} | ConvertTo-Json

Invoke-RestMethod -Uri "$base/api/ai/analyze" -Method Post `
  -ContentType 'application/json' -Headers $headers -Body $draft |
  ConvertTo-Json -Depth 8
```

**Say this**

> “This is the same drafting endpoint the review page calls. Here are the source mode, draft minutes and proposed tasks. Approval sends a separate request.” Point out `aiSource`, `formalMinutes`, and `tasks` in the response.

If a protected request returns `401`, rerun the login and rebuild `$headers`. The Java server keeps sessions in memory, so restarting it invalidates the previous token.

### Show the same request from the browser

1. In Chrome, open **F12 → Network → Fetch/XHR**.
2. In MinitAI, open **New meeting → Paste or upload → Sample meeting**.
3. Click **Continue to draft review**, select `analyze` in Network, and open **Payload** and **Response**.
4. In [`AppServer.java`](minitai/src/minitai/server/AppServer.java), search for `handleAnalyze()` and show how the request reaches Java. If the judge asks where approval goes, open `handleCommit()`.

| Request | Method in `AppServer.java` |
| --- | --- |
| `GET /api/status` | `handleStatus()` |
| `POST /api/login` | `handleLogin()` |
| `GET /api/meetings` | `handleListMeetings()` |
| `POST /api/ai/analyze` | `handleAnalyze()` |
| `POST /api/meetings/commit` | `handleCommit()` |

For the upstream ILMU call, open [`AIHelper.java`](minitai/src/minitai/service/AIHelper.java) and search for `ask()`, `transcribe()`, or `postForBytes()`. Show [`config.example.txt`](minitai/config.example.txt) if asked where the provider URL and model are configured. The real key belongs in `minitai/config.txt` and should stay off screen.

## Twelve questions and answers

| Judge asks | Say this out loud | Files and methods to open |
| --- | --- | --- |
| **1. What happens when you click Approve?** | “The review page sends the edited minutes, tasks and checked follow-ups to Java. Java checks permissions, dates, owners and capacity, then saves the changes and returns the meeting ID.” | [`review.html`](minitai/frontend/review.html) → search `commitBtn`. [`AppServer.java`](minitai/src/minitai/server/AppServer.java) → `handleCommit()`. [`WorkspaceService.java`](minitai/src/minitai/service/WorkspaceService.java) → `commitMeeting()`. |
| **2. Can two people grab the last open-task slot?** | “Both can see the slot during preview. Inside one Java process, saves take the same service lock and recount open tasks before writing. Once the first save fills the fifth slot, the second is rejected. The console uses the same method.” | [`WorkspaceService.java`](minitai/src/minitai/service/WorkspaceService.java) → `commitMeeting()`, search `getPendingCount() + incoming[d]`. [`ConsoleMenu.java`](minitai/src/minitai/console/ConsoleMenu.java) → `newMeeting()`. |
| **3. What happens if the server stops during a save or the browser retries?** | “We stage the files and write a commit marker. On restart, Java can finish applying the staged files. A retry with the same draft key and payload gets back the original meeting ID. The receipt is saved in the same batch.” | [`WorkspaceWrites.java`](minitai/src/minitai/storage/WorkspaceWrites.java) → `commit()`, `recover()`. [`FileManager.java`](minitai/src/minitai/storage/FileManager.java) → `SaveBatch`, `meetingCommitReceipt()`. [`AppServer.java`](minitai/src/minitai/server/AppServer.java) → `commitFingerprint()`. |
| **4. Where is the Java polymorphism?** | “The server calls `calculatePriorityScore()` on a `Task`. Java picks the implementation for urgent, client deliverable or routine. When we reload the file, the stored type tells `Task.fromType()` which subclass to create.” | [`AppServer.java`](minitai/src/minitai/server/AppServer.java) → `taskToJson()`, search `calculatePriorityScore()`. [`Task.java`](minitai/src/minitai/model/Task.java) → `fromType()`. [`FileManager.java`](minitai/src/minitai/storage/FileManager.java) → `loadTasks()`. |
| **5. What if AI makes up an owner, date or quote?** | “We check that the quote occurs on one transcript line and that the wording supports the owner or explicit date. The person also has to be eligible for that department. Unsupported details can leave the owner blank and show an estimated date flagged for review. The task itself can still appear as a suggestion.” | [`DraftEvidence.java`](minitai/src/minitai/service/DraftEvidence.java) → `find()`, `supportsOwner()`, `explicitDate()`. [`WorkspaceService.java`](minitai/src/minitai/service/WorkspaceService.java) → `suggestOwners()`. [`review.html`](minitai/frontend/review.html) → search `dateNeedsReview`. |
| **6. What can the app do offline?** | “The offline parser uses sentence and keyword rules to draft minutes, route tasks and identify possible follow-ups. It can turn discussion into a task suggestion, so the reviewer can edit it. The review screen shows which drafting path ran.” | [`IlmuAiService.java`](minitai/src/minitai/service/IlmuAiService.java) → `analyzeTranscript()`, `offlineAnalyze()`. [`review.html`](minitai/frontend/review.html) → search `lastAiSource`. |
| **7. What does the 5.56% to 0.38% result measure?** | “It measures text cleanup on 50,000 synthetic cases. We use word error rate for English, Malay and Manglish, and character error rate for Chinese. To measure accuracy in real meetings, we’d run unseen recordings with human-verified transcripts and compare results by language and audio conditions.” | [`AsrAccuracyBenchmark.java`](minitai/src/minitai/service/AsrAccuracyBenchmark.java) → `run()`, `wer()`, `cer()`. |
| **8. How do you handle ASR chunk overlap?** | “We send chunks in order and compare the end of the previous result with the start of the next. Chinese uses character matching. A real repeated phrase can match the same rule. The queue retries eligible failures once, and a retry after a lost response can confuse the overlap comparison.” | [`live-asr.js`](minitai/frontend/live-asr.js) → `LiveAsrQueue.enqueue()`, `request()`. [`IlmuAsrService.java`](minitai/src/minitai/service/IlmuAsrService.java) → `transcribeStream()`. [`AsrTextNormalizer.java`](minitai/src/minitai/service/AsrTextNormalizer.java) → `stripChunkOverlap()`. |
| **9. How do you know who is speaking?** | “For Meet, Teams and Zoom we read names from caption labels. For microphone or pasted text, we detect introductions such as ‘My name is Aina’. Otherwise the text stays unlabeled unless the user picks a speaker.” | [`content.js`](chrome-extension/content.js) → caption adapters and `scan()`. [`SpeakerNameDetector.java`](minitai/src/minitai/service/SpeakerNameDetector.java) → `detect()`. [`transcribe.html`](minitai/frontend/transcribe.html) → `appendTranscript()`. |
| **10. Where are workspace and department permissions enforced?** | “Java reads the user from the session and checks workspace membership. Within a company, role and department determine who can see and manage tasks. Meeting history can show the title and date while restricting the minutes and transcript.” | [`WorkspaceService.java`](minitai/src/minitai/service/WorkspaceService.java) → `workspaceFor()`, `visibleMeeting()`, `updateTask()`. [`TeamWorkspace.java`](minitai/src/minitai/model/TeamWorkspace.java) → `canSeeDepartment()`, `canLeadDepartment()`. |
| **11. Where does the data go and what survives?** | “Browser drafts can survive a refresh for up to 24 hours. Explicit sign-out clears them. Live ILMU transcription sends audio to ILMU, and live drafting sends the transcript and meeting context. Provider replies can appear in `ai_log.txt`. Approved local meetings are saved to workspace files and survive a normal server restart. The hosted demo’s storage resets on restart or redeploy.” | [`app.js`](minitai/frontend/app.js) → `MinitAIDrafts`, `clearSession()`. [`IlmuAiService.java`](minitai/src/minitai/service/IlmuAiService.java) → `callIlmuLive()`. [`AIHelper.java`](minitai/src/minitai/service/AIHelper.java) → `transcribe()`, `logReply()`. |
| **12. What happens if ILMU is slow?** | “Our HTTP handlers call the provider synchronously. They use the JDK’s default executor, so a slow call can delay other web requests. The provider connection has a 20-second connect timeout and a separate 90-second read timeout. I’d measure response latency, errors and recording backlogs under simultaneous load before quoting a user limit.” | [`AppServer.java`](minitai/src/minitai/server/AppServer.java) → `start()`. [`AIHelper.java`](minitai/src/minitai/service/AIHelper.java) → `postForBytes()`. [`live-asr.js`](minitai/frontend/live-asr.js) → `LiveAsrQueue.enqueue()`. |

## Live demo of the fifth-slot rule

1. Use a **company** workspace with four open tasks in one department. Prepare two drafts with **different meeting titles**, each adding one task to that department. Use separate browser profiles so each draft has its own browser storage.
2. Preview both drafts before saving. Approve the first draft and show the board at five open tasks.
3. Approve the second draft. Show the capacity error, then open History and the department board. Only the first meeting should appear and the department should still have five open tasks.
4. Open [`WorkspaceService.java`](minitai/src/minitai/service/WorkspaceService.java) and find `commitMeeting()`. Point to the current pending-count check and the later `beginSave()` call.

**Say this**

> “The preview saw four tasks. When I approved the second draft, Java checked the live count again and rejected the save before starting the batch.”

## What was verified

The existing [`regression.cjs`](minitai/tests/regression.cjs) suite passed against a disposable workspace, including write-failure rollback, journal replay after restart, retry handling, capacity, workspace isolation, and Scanner entry points. The live ASR tests used a local mock provider. The synthetic ASR benchmark reproduced the 5.56% to 0.38% result across 50,000 generated cases.
