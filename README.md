# MinitAI

MinitAI turns **Bahasa Rojak meetings into editable minutes and trackable tasks**, even when speakers switch between Bahasa Melayu and English mid-sentence. It also supports meetings in Bahasa Melayu, English and Mandarin.

**[Open the web app on Vercel](https://minitai-amk4-fwq8zmqnh-minit-ai.vercel.app/)** · [Render backup](https://minitai-variation-1.onrender.com/) · [Project report (PDF)](docs/MinitAI%20Report.pdf)

## Chrome extension

The **MinitAI Meeting Companion** captures live captions from Google Meet, Microsoft Teams and Zoom in desktop Chrome. Use the side panel to review the transcript and draft minutes and tasks, then save them to your workspace.

**[Download the Chrome extension and local server (ZIP)](docs/downloads/MinitAI-Judging.zip?raw=1)** · **[Read the Chrome extension setup guide](#enable-the-chrome-extension)**

The ZIP includes everything from this repository needed to run the companion locally. Install JDK 17 or newer, start the local server and load the extension in Chrome. Caption capture works without an ILMU API key.

## Start here

- **Try it in your browser** — [Open the hosted demo](#option-a--use-the-hosted-website) and log in as a guest to browse sample minutes and tasks. If Vercel asks you to sign in, use the Render backup.
- **See the workflow** — [Follow a sample meeting](#sample-meeting-walkthrough) from transcript to approved minutes and department tasks.
- **Run it locally** — [Start the Java app](#start-the-app) and try the [demo sign-ins](#demo-sign-ins).

## Evaluator walkthrough

### Option A — Use the hosted website

1. Open [MinitAI on Vercel](https://minitai-amk4-fwq8zmqnh-minit-ai.vercel.app/). If needed, use the [Render backup](https://minitai-variation-1.onrender.com/). You can browse the web demo and work with pasted transcripts without installing anything.
2. To browse sample data, choose **Log in as guest**. Open **Meeting history** to read sample minutes or **Department board** to see the sample tasks. Guest access is read-only.
3. To try saving a meeting, choose **Create an account** on the sign-in page. The three-step sign-up asks how you will use MinitAI: pick **I run a team** to create a company, **I am joining my team** to enter an invite code, or **Just me for now**. A short tour starts on the first visit. Choose **Quick introduction** in the sidebar to replay it. Use your **Personal** workspace and follow the [sample meeting walkthrough](#sample-meeting-walkthrough) below.

The Render backup uses offline drafting. Render Free may take a moment to wake up, and accounts and meetings on Render reset after a server restart or redeploy.

#### Optional — Capture with the Chrome extension and save on the hosted site

The Chrome companion connects to the local MinitAI server (`http://localhost:8090`, or the `SERVER_PORT` in `config.txt`) and uses the local web app's sign-in. Keep your hosted MinitAI account open in a separate tab for reviewing and saving.

1. Extract the judging ZIP, install **JDK 17 or newer**, and double-click `start-minitai.bat` on Windows. Leave the server window open. On macOS or Linux, use the [local startup commands](#start-the-app).
2. In desktop Chrome, open `chrome://extensions`, turn on **Developer mode**, and click **Load unpacked**. Select the extracted `minitai/chrome-extension` folder containing `manifest.json`.
3. Sign in to the local web app with `admin` / `admin123`, then open **MinitAI Meeting Companion**. It uses that sign-in, so there is no second login. In a Meet, Teams, or Zoom test meeting, turn on captions and enable **Sync live captions** in the companion. Caption capture works without an ILMU API key.
4. Click **Copy** under the transcript in the side panel. In your hosted MinitAI tab, open **New meeting → Paste or upload**, paste the transcript, and choose **Continue to draft review**. Review the minutes and tasks, then click **Approve and save meeting** to save the meeting and tasks.

### Option B — Download and run on localhost

Use this option to test the Chrome extension or the local demo accounts.

#### Start the app

1. Download and extract the judging ZIP, or extract the full repository from **Code → Download ZIP** on GitHub. Open the extracted project folder containing `start-minitai.bat` and the `minitai/` folder.
2. Install **JDK 17 or newer** and make sure `java` and `javac` work in your terminal.
3. On Windows, double-click **`start-minitai.bat`** in the extracted project folder. It compiles MinitAI, starts the server, and opens the browser. If the browser does not open, go to [http://localhost:8090](http://localhost:8090).
4. Leave the server window open. On the local sign-in page, choose **Demo quick login** or sign in with `admin` / `admin123`. Then try the extension or the sample meeting walkthrough.

On macOS or Linux, open a terminal in the extracted project folder and run the following commands. Then open [http://localhost:8090](http://localhost:8090).

```sh
cd minitai
javac --release 17 -encoding UTF-8 -d out -sourcepath src src/minitai/server/AppServer.java
java -cp out minitai.server.AppServer
```

Enter `0` at the main console menu to stop the server.

You can paste a transcript and draft minutes and tasks offline. For live ILMU transcription and AI drafting, copy `minitai/config.example.txt` to `minitai/config.txt`, set `ILMU_API_KEY` and restart. The Windows launcher creates this config file if it is missing. Keep your key private. If you change `SERVER_PORT`, open the web app on that port.

#### Enable the Chrome extension

1. With the local server running, open **New meeting → Online meeting → Install the extension** and click **Download the extension (.zip)** (Java zips the `minitai/chrome-extension` folder; the page also has a 20-second how-to video). Unzip it. You can also use `minitai/chrome-extension` from the extracted project directly.
2. Enter `chrome://extensions` in desktop Chrome, turn on **Developer mode**, click **Load unpacked**, and select the folder that contains `manifest.json`.
3. Sign in to the web app (for example `admin` / `admin123`) and open **MinitAI Meeting Companion** from Chrome’s Extensions menu. The side panel has no password form: it uses the web app's sign-in in this browser and finds the server on any localhost port. If no MinitAI tab is open, it opens the dashboard in a background tab to connect.
4. Turn on captions in a Google Meet, Microsoft Teams, or Zoom test meeting. Enable **Sync live captions** in the side panel, then click **Analyze with ILMU AI**. Review the meeting title, minutes and tasks in the side panel (pick each owner and the task moves to their department) and click **Save to dashboard**, or choose **Review in web app** for the full review screen. This caption demo works without an ILMU API key.

For live audio, configure ILMU and enable **Share tab audio** when selecting the meeting tab to include remote speakers.

MinitAI adds names from speaker-labelled captions to the transcript and participant list. For microphone and pasted transcripts, introduce yourself with a cue such as “My name is Nurul Aina”, “Nama saya Nurul Aina”, or “我叫陈明”. Shorter introductions such as “I'm Nurul Aina” work when the name is already in the participant list. Use **Auto-label Transcript** on pasted text. Unidentified speech stays unlabeled unless you select a participant manually.

#### Demo sign-ins

Use **Demo quick login** to try the full workflow as the demo manager. Use **Log in as guest** to browse sample meetings and tasks in read-only mode without a password.

| Username | Demo password | Default company role |
| --- | --- | --- |
| `admin` | `admin123` | Management |
| `lead` | `lead123` | Marketing supervisor |
| `staff` | `staff123` | Marketing employee |

![Sign-in page with Demo Quick Login and Login as guest below the sign-in form](docs/screenshots/01-sign-in.png)

## Sample meeting walkthrough

Use these steps with a hosted account in **Personal** or with the local demo account. The screenshots show the local company workspace, so some labels differ in **Personal**.

### 1. Choose a workspace and add a transcript

Use the switcher at the top of the sidebar. **Personal** is private. Choose your company if the minutes and tasks should be shared. Management can capture and review across departments. Supervisors can do so for their department. Employees can capture in **Personal** and submit their assigned company work for review.

Open **New meeting → Paste or upload → Sample meeting** to follow the screenshots. The screenshots use the offline fallback in the Default team. Use **Personal** if you want to try the sample privately. For your own meeting, paste the transcript or choose a `.txt` file. Speaker labels such as `Aina: …` help attribute statements. Check the meeting title, date, language and participants, then click **Continue to draft review** at the end of the form. Give the meeting a unique title if you try the sample twice.

**Microphone** records audio with ILMU. **Online meeting** uses the Chrome companion for Teams, Google Meet or Zoom in Chrome.

![New meeting with Paste or upload selected, the sample transcript filled in and Continue to draft review](docs/screenshots/02-capture.png)

### 2. Review the minutes and tasks

Read and edit the minutes on the left. On the right, check each task's title, owner and due date. Pick the owner first: the task moves to that person's department. Each task shows the transcript line it came from. If the draft reports that an earlier task was finished, tick it only after confirming it.

Each company department can hold **five open tasks**. If a department is full, review the capacity guidance and adjust the draft before saving. Check the workspace shown in the save bar, then click **Approve and save meeting**.

![Review screen with editable minutes, suggested tasks and the Approve and save meeting button](docs/screenshots/03-review.png)

### 3. Find the minutes and track the work

The saved meeting opens in **Meeting history**, where you can see the minutes, source transcript and linked tasks. Use **Share follow-up** to prepare a message or **Export Meeting Report** to keep a copy.

![Meeting history displaying the saved meeting and its minutes](docs/screenshots/04-history.png)

Open **Department board** to find the tasks in your current workspace. Choose **View details** on a card to see its owner, due date, notes and activity. Use **Mark done** where your role allows it. Company employees can open an assigned task from **My tasks** and submit their work for review. Ask **Lambtae**, the assistant in the corner, about workspace tasks or meetings (answers about meetings quote the transcript), or open **Insights** for a progress summary. The dashboard's **Next steps** list tells each role what to do next, for example placing new members in a department or reviewing handed-in work.

![Company task board with saved tasks grouped by Marketing, Finance, Engineering and Operations](docs/screenshots/05-board.png)

## Drafts and saved data

- Unsaved drafts stay in the current browser or companion for up to **24 hours**. Return with the same account and workspace to resume. Extension handoff expires after **10 minutes**. **Discard draft** or signing out clears the corresponding local draft.
- Saved meetings and tasks are stored locally under `minitai/`. Back up the relevant workspace folder before editing or removing its files. If a save fails, keep the draft, fix the workspace folder issue and retry. Leave any `.minitai-pending/` folder in place so the server can finish an interrupted save.
- With ILMU configured, live transcription sends audio to ILMU and draft analysis sends the transcript and meeting context. The optional Chrome speech recognition fallback uses Chrome's speech service.

## Render deployment

Create a Render **Web Service** from the project branch, select **Docker**, and use `/` as the health check path. Render supplies the service hostname and port. The hosted app starts with the sample guest workspace and fresh account storage. Use **Create an account** to try saving a meeting.

On Render Free, server data resets when the service restarts or redeploys. Use sample data on that plan. The hosted app uses offline drafting unless you configure `ILMU_API_KEY` in Render. The unpacked Chrome companion connects to the local server on port 8090.

## Project notes

MinitAI was built for the WIX1002 Fundamentals of Programming hackathon. The Java backend handles workspace rules, AI integration and text-file storage. The app includes a browser interface and a Scanner-based console. See the [Java and assignment notes](minitai/README.md).

### Team

WIX1002 Fundamentals of Programming, Group 12, OCC 15 (lecturer: Dr. Syazwani binti Ramli). Track 5: Business & Productivity.

| Member |
| --- |
| Ho Jin Xian |
| Joy-Elle Abigail Andy |
| Chew Chee Kin |
| Amir Hazriq |

### UN Sustainable Development Goal

MinitAI supports **SDG 8: Decent Work and Economic Growth** (target 8.2, higher productivity through technological upgrading and innovation). Malaysian SMEs often hold meetings in a mix of Bahasa Melayu, English and Chinese, and the decisions are lost when nobody writes formal minutes. MinitAI turns those meetings into minutes and owned, dated tasks for each department, checks that no department is overloaded (at most five open tasks), tracks completion and on-time rates, and reviews submitted work against clear criteria. Teams spend less time on admin and follow-up, and workloads stay fair and visible.
