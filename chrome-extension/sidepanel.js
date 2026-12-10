/* MinitAI Meeting Companion — side panel logic */

// Where the MinitAI Java server is. handoff.js stores the address of any MinitAI page it sees
// (the port comes from config.txt); port 8090 is the default until then.
let API_BASE = 'http://localhost:8090';
// Live department display names — refreshed from the Java backend so
// user-renamed departments appear in the panel's task dropdowns too.
// Falls back to the canonical four when the server is unreachable.
const DEPTS = {
  defaults: ['Marketing', 'Finance', 'Engineering', 'Operations'],
  list: [],
  async refresh() {
    const key = draftScope();
    const workspace = panelUser.workspace;
    try {
      const res = await fetch(`${API_BASE}/api/departments`);
      if (!res.ok) return;
      const data = await res.json();
      if (draftScope() !== key || panelUser.workspace !== workspace) return;
      const departments = workspace.role === 'SUPERVISOR'
        ? data.departments.filter(d => d.routingKey === workspace.department)
        : data.departments;
      if (departments.length) this.list = departments.map(d => d.name || d.routingKey);
      if (tasks.length) renderTasks();
    } catch { /* Keep the current workspace's department labels. */ }
  },
  includes(name) { return this.list.includes(name); },
};
const TYPES = ['UrgentTask', 'RoutineTask', 'ClientDeliverable'];
// Panel row value → backend taskType enum.
const TYPE_TO_API = { UrgentTask: 'URGENT', ClientDeliverable: 'CLIENT', RoutineTask: 'ROUTINE' };
const TYPE_LABEL = { UrgentTask: 'ui.taskUrgent', ClientDeliverable: 'ui.taskClient', RoutineTask: 'ui.taskRoutine' };
const ROLE_LABEL = { ADMIN: 'ui.roleAdmin', SUPERVISOR: 'ui.roleSupervisor', EMPLOYEE: 'ui.roleEmployee', VIEWER: 'ui.roleViewer', OWNER: 'ui.roleOwner' };

/* ============================================================
   UI language switch (English ⇄ Bahasa Malaysia ⇄ 中文)
   ============================================================ */
const SP_I18N = {
  en: {
    'ui.interface': "Interface language",
    'ui.themeDark': 'Switch to dark mode',
    'ui.themeLight': 'Switch to light mode',
    'ui.workspace': "Workspace",
    'ui.capture': "Capture",
    'ui.settings': "Capture settings",
    'ui.transcript': "Transcript",
    'ui.transcriptPlaceholder': "Record a meeting, sync captions, or paste a transcript here.",
    'ui.review': "Review",
    'ui.viewReview': "View review",
    'ui.backToTranscript': "Back to transcript",
    'ui.destination': "Save to {workspace}",
    'ui.web': "MinitAI web app",
    'ui.webReview': "Review in web app",
    'ui.tasksLink': "Open My Tasks",
    'ui.limitedTitle': "Meeting capture",
    'ui.limited': "Meeting capture is available in your Personal workspace.",
    'ui.readOnly': "This workspace has read-only access. Open the web app to view its board.",
    'ui.personalAction': "Open Personal workspace",
    'ui.personal': "Personal",
    'ui.sample': "Sample workspace",
    'ui.roleAdmin': "Management · All departments",
    'ui.roleSupervisor': "Supervisor",
    'ui.roleEmployee': "Employee",
    'ui.roleViewer': "Viewer",
    'ui.roleOwner': "Private workspace",
    'ui.roleDepartment': "{role} · {department}",
    'ui.live': "ILMU ASR available",
    'ui.offline': "ILMU ASR offline",
    'ui.unknown': "ILMU ASR status unavailable",
    'ui.taskTitle': "Task title",
    'ui.taskDepartment': "Department",
    'ui.pickDepartment': "Select a department",
    'ui.taskType': "Task type",
    'ui.taskUrgent': "Urgent",
    'ui.taskRoutine': "Routine",
    'ui.taskClient': "Client deliverable",
    'ui.taskDays': "Deadline in days",
    'ui.taskNotes': "Task notes",
    'ui.handoffError': "Could not send the transcript. Keep this panel open and try again.",
    'ui.addTranscript': "Add a transcript before continuing.",
    'login.title': 'Connect to MinitAI',
    'connect.looking': 'Looking for MinitAI at {base}…',
    'connect.signin': 'Sign in on the MinitAI web app. This panel connects by itself.',
    'connect.down': 'MinitAI is not running at {base}. Start the server, then open MinitAI.',
    'connect.open': 'Open MinitAI',
    'login.logout': 'Log out',
    'capture.privacy': 'Live audio goes to ILMU for transcription. When ILMU is configured, Analyze sends the transcript and participant names for drafting. Drafts stay in this companion and expire after 24 hours.',
    'cap.workspace': 'Destination workspace',
    'cap.owner': 'Owner',
    'cap.unassigned': 'No owner',
    'cap.dueDate': 'Due date',
    'cap.reviewOwner': 'Confirm the owner.',
    'cap.reviewDate': 'Confirm the due date.',
    'cap.evidence': 'Transcript line {n}',
    'login.toast.welcome': 'Signed in as {name} in Chrome and on the web',
    'login.toast.bye': 'Signed out.',
    'cap.title': 'Live Transcription',
    'cap.record': 'Start recording',
    'cap.stop': 'Stop recording',
    'cap.lang': 'Transcription language',
    'cap.participants': 'Participants',
    'cap.participantsPh': 'e.g. Ahmad Fariz, Nurul Aina',
    'cap.allVoices': 'All participants, also capture meeting audio (share the meeting tab when Chrome asks, with "Share tab audio" ON)',
    'cap.sync': 'Sync live captions',
    'cap.allVoicesTitle': 'Capture all participants',
    'cap.allVoicesDesc': 'Also records the meeting tab’s audio. When Chrome asks, pick the meeting tab with "Share tab audio" on.',
    'det.found': '{platform} detected',
    'det.foundSub': 'You can capture tab audio or sync visible captions.',
    'det.reading': 'Recording captions from {platform}',
    'det.readingSub': 'Each line arrives with the name of the person speaking.',
    'det.none': 'No meeting app in this tab',
    'det.noneSub': 'Open Teams, Google Meet or Zoom in this tab, or just record with the mic.',
    'cap.syncing': 'Syncing captions already shown in the meeting tab…',
    'cap.hint': 'Reads captions already visible in Teams, Google Meet, or Zoom.',
    'cap.chars': 'characters',
    'cap.speaking': 'Now speaking (click to switch):',
    'cap.autoSpeaker.on': 'Auto-identify speakers: ON',
    'cap.autoSpeaker.off': 'Auto-identify speakers: OFF',
    "cap.autoSpeaker.hint": "Labels spoken introductions. Select a participant to set the label manually.",
    'act.analyze': 'Analyze with ILMU AI',
    'act.analyzing': 'Analyzing with ILMU AI…',
    'act.analyzeLive': '✦ Analyze with ILMU AI (LIVE)',
    'act.analyzeOffline': '✦ Analyze with ILMU AI (offline)',
    'act.tasks': 'AI-suggested tasks',
    'act.notesPh': 'How should this task be done? Add notes for the team…',
    'act.commit': 'Save to dashboard',
    'act.committing': 'Saving…',
    'act.committed': '✓ Committed to Dashboard',
    'act.send': 'Send transcript to web app',
    'act.open': 'Open dashboard',
    'act.noTasks': 'No tasks detected. Edit the transcript and re-analyze.',
    'clear.btn': 'Clear transcript',
    'act.copy': 'Copy',
    'act.copied': 'Copied',
    'err.copy': 'Could not copy. Select the text and press Ctrl+C.',
    'rev.meetingTitle': 'Meeting title',
    'rev.minutes': 'Minutes',
    'rev.addTask': 'Add task',
    'rev.removeTask': 'Remove task',
    'rev.newTask': 'New task',
    'owner.followed': 'Moved to {dept}',
    'owner.noDept': 'no department',
    'toast.saved': 'Saved {n} tasks to {workspace}.',
    'act.openDashboard': 'Open dashboard',
    'clear.confirm': 'Clear the captured transcript and start a new session?',
    'err.emptyTranscript': 'Capture or paste a transcript before running ILMU AI analysis.',
    'err.nothing': 'Nothing to commit, run ILMU AI analysis first.',
    'err.commitFailed': 'Commit failed, could not reach the MinitAI Java server.',
    'err.serverDown': 'Could not reach the MinitAI Java server.',
    'err.capacity': 'DepartmentCapacityExceededException: that department is full (max 5 tasks). Pick another department for one of the tasks.',
    'toast.committed': 'Committed to the dashboard. Open MinitAI to see the tasks on the board.',
    'toast.autoPax': 'Participants added automatically: {names}. Click a speaker chip while recording to label who is talking.',
    "toast.autoSpeaker.on": "Spoken introductions can now add speaker labels.",
    'toast.autoSpeaker.off': 'Auto speaker identification OFF, click the chips to label speakers manually.',
    'mic.ready': 'Mic ready, press Record Mic to transcribe the meeting with ILMU ASR.',
    'mic.request': 'Allow microphone access in the MinitAI tab.',
    'mic.ready': 'Microphone access granted. Start recording when ready.',
    'mic.retry': 'Microphone access is needed. Try starting recording again.',
    'mic.unavailable': 'Microphone access failed. Check your Chrome and device microphone settings.',
    'src.micMeeting': 'mic + meeting audio (all participants)',
    'src.micOnly': 'mic only',
    'st.transcribing': '◌ Transcribing chunk {n}, listening continues…',
    'st.rec': '● Recording, {src} · ILMU ASR: {n} words transcribed',
    'st.recWait': '● Recording, {src} · waiting for speech…',
    'st.stopped': 'Recording stopped, {n} words transcribed. Edit the transcript, then Analyze.',
    'st.stoppedEmpty': 'Recording stopped, no speech transcribed. Check the mic / audio share and try again.',
    'st.chunkFail': 'Chunk {n} failed, {err}',
    "st.shareEnded": "mic only (meeting audio sharing ended)",
    "st.captureEnded": "The microphone or audio capture stopped.",
    "st.finishing": "Finishing transcription of recorded audio…",
    "st.missed": "{n} audio chunks could not be transcribed",
    'st.notShared': 'Meeting audio not shared, capturing your mic only. Re-start and enable "Share tab audio" to capture remote participants.',
    'st.shareCancelled': 'Meeting audio share cancelled, capturing your mic only.',
    'st.silence': 'Mic is live but no sound detected yet, check the input device and keep speaking. If you wear headphones, remote voices need "All participants" tab audio.',
    'st.newSession': 'New session, press Record Mic to start transcribing.',
    'st.asrFallback': 'Live transcription unavailable (AIServiceException: no ILMU key or no internet). Type or paste the transcript, analysis still works.',
    'st.webSpeechStart': '● Recording, browser speech (optional, not ILMU AI; local mic only) · lines are logged to ai_log.txt',
    'st.webSpeech': '● Recording, browser speech (optional) · {n} words transcribed',
    'act.browserSpeech': 'Use browser speech recognition (optional, Chrome Web Speech, not ILMU AI)',
    'act.browserSpeechStop': 'Stop browser speech recognition',
    'st.noVoice': 'Voice capture unavailable in this browser build.',
    'st.micUnavailable': 'Mic unavailable ({err}), trying browser speech…',
    'cc.capturing': 'Capturing captions from {platform}…',
    'cc.waiting': 'Captions are on, text will appear as people speak.',
    'cc.none': 'No captions detected (they may be off), mic recording still works.',
    'hint.reading': 'Reading captions from {platform}. If the meeting has captions off, this stays idle, the mic button works regardless.',
    'hint.noAccess': 'Could not access this tab for captions. That is fine, mic recording works anywhere.',
    'hint.detected': 'Detected {platform}. Mic recording needs no captions, caption sync is optional.',
  },
  ms: {
    'ui.interface': "Bahasa antara muka",
    'ui.themeDark': 'Tukar kepada mod gelap',
    'ui.themeLight': 'Tukar kepada mod cerah',
    'ui.workspace': "Ruang kerja",
    'ui.capture': "Rakaman",
    'ui.settings': "Tetapan rakaman",
    'ui.transcript': "Transkrip",
    'ui.transcriptPlaceholder': "Rakam mesyuarat, segerakkan sari kata atau tampal transkrip di sini.",
    'ui.review': "Semakan",
    'ui.viewReview': "Lihat semakan",
    'ui.backToTranscript': "Kembali ke transkrip",
    'ui.destination': "Simpan ke {workspace}",
    'ui.web': "Aplikasi web MinitAI",
    'ui.webReview': "Semak dalam aplikasi web",
    'ui.tasksLink': "Buka Tugasan Saya",
    'ui.limitedTitle': "Rakaman mesyuarat",
    'ui.limited': "Rakaman mesyuarat tersedia dalam ruang kerja Peribadi anda.",
    'ui.readOnly': "Ruang kerja ini hanya boleh dilihat. Buka aplikasi web untuk melihat papan tugas.",
    'ui.personalAction': "Buka ruang kerja Peribadi",
    'ui.personal': "Peribadi",
    'ui.sample': "Ruang kerja contoh",
    'ui.roleAdmin': "Pengurusan · Semua jabatan",
    'ui.roleSupervisor': "Penyelia",
    'ui.roleEmployee': "Pekerja",
    'ui.roleViewer': "Pelawat",
    'ui.roleOwner': "Ruang kerja peribadi",
    'ui.roleDepartment': "{role} · {department}",
    'ui.live': "ILMU ASR tersedia",
    'ui.offline': "ILMU ASR luar talian",
    'ui.unknown': "Status ILMU ASR tidak tersedia",
    'ui.taskTitle': "Tajuk tugasan",
    'ui.taskDepartment': "Jabatan",
    'ui.pickDepartment': "Pilih jabatan",
    'ui.taskType': "Jenis tugasan",
    'ui.taskUrgent': "Segera",
    'ui.taskRoutine': "Rutin",
    'ui.taskClient': "Hasil kerja pelanggan",
    'ui.taskDays': "Tempoh dalam hari",
    'ui.taskNotes': "Nota tugasan",
    'ui.handoffError': "Transkrip tidak dapat dihantar. Biarkan panel ini terbuka dan cuba lagi.",
    'ui.addTranscript': "Masukkan transkrip sebelum meneruskan.",
    'login.title': 'Sambung ke MinitAI',
    'connect.looking': 'Mencari MinitAI di {base}…',
    'connect.signin': 'Log masuk di aplikasi web MinitAI. Panel ini akan bersambung sendiri.',
    'connect.down': 'MinitAI tidak berjalan di {base}. Mulakan pelayan, kemudian buka MinitAI.',
    'connect.open': 'Buka MinitAI',
    'login.logout': 'Log keluar',
    'capture.privacy': 'Audio langsung dihantar ke ILMU untuk transkripsi. Jika ILMU dikonfigurasi, Analisis menghantar transkrip dan nama peserta untuk menyediakan draf. Draf disimpan dalam pelayar ini selama 24 jam.',
    'cap.workspace': 'Ruang kerja destinasi',
    'cap.owner': 'Pemilik',
    'cap.unassigned': 'Tiada pemilik',
    'cap.dueDate': 'Tarikh akhir',
    'cap.reviewOwner': 'Sahkan pemilik tugasan.',
    'cap.reviewDate': 'Sahkan tarikh akhir.',
    'cap.evidence': 'Baris transkrip {n}',
    'login.toast.welcome': 'Log masuk sebagai {name} dalam Chrome dan aplikasi web',
    'login.toast.bye': 'Telah log keluar.',
    'cap.title': 'Transkripsi Langsung',
    'cap.record': 'Mula merakam',
    'cap.stop': 'Henti merakam',
    'cap.lang': 'Bahasa transkripsi',
    'cap.participants': 'Peserta',
    'cap.participantsPh': 'cth. Ahmad Fariz, Nurul Aina',
    'cap.allVoices': 'Semua peserta, rakam juga audio mesyuarat (kongsi tab mesyuarat apabila Chrome bertanya, dengan "Kongsi Audio Tab" AKTIF)',
    'cap.sync': 'Segerak sarikata langsung',
    'cap.allVoicesTitle': 'Rakam semua peserta',
    'cap.allVoicesDesc': 'Turut merakam audio tab mesyuarat. Apabila Chrome bertanya, pilih tab mesyuarat dengan "Kongsi audio tab" dihidupkan.',
    'det.found': '{platform} dikesan',
    'det.foundSub': 'Anda boleh merakam audio tab atau menyegerakkan sari kata yang dipaparkan.',
    'det.reading': 'Merakam sarikata daripada {platform}',
    'det.readingSub': 'Setiap baris disertakan nama orang yang bercakap.',
    'det.none': 'Tiada aplikasi mesyuarat dalam tab ini',
    'det.noneSub': 'Buka Teams, Google Meet atau Zoom dalam tab ini, atau rakam sahaja dengan mic.',
    'cap.syncing': 'Menyegerakkan sarikata yang dipaparkan dalam tab mesyuarat…',
    'cap.hint': 'Membaca sari kata yang dipaparkan dalam Teams, Google Meet atau Zoom.',
    'cap.chars': 'aksara',
    'cap.speaking': 'Sedang bercakap (klik untuk bertukar):',
    'cap.autoSpeaker.on': 'Pengecaman pembicara automatik: AKTIF',
    'cap.autoSpeaker.off': 'Pengecaman pembicara automatik: MATI',
    "cap.autoSpeaker.hint": "Melabelkan pengenalan diri. Pilih peserta untuk menetapkan label secara manual.",
    'act.analyze': 'Analisis dengan ILMU AI',
    'act.analyzing': 'Menganalisis dengan ILMU AI…',
    'act.analyzeLive': '✦ Analisis dengan ILMU AI (LANGSUNG)',
    'act.analyzeOffline': '✦ Analisis dengan ILMU AI (luar talian)',
    'act.tasks': 'Tugasan cadangan AI',
    'act.notesPh': 'Bagaimana tugas ini perlu dilaksanakan? Tambah nota untuk pasukan…',
    'act.commit': 'Simpan ke papan pemuka',
    'act.committing': 'Sedang menyimpan…',
    'act.committed': '✓ Dikomit ke Papan Pemuka',
    'act.send': 'Hantar transkrip ke aplikasi web',
    'act.open': 'Buka papan pemuka',
    'act.noTasks': 'Tiada tugas dikesan. Sunting transkrip dan analisis semula.',
    'clear.btn': 'Kosongkan transkrip',
    'act.copy': 'Salin',
    'act.copied': 'Disalin',
    'err.copy': 'Tidak dapat menyalin. Pilih teks dan tekan Ctrl+C.',
    'rev.meetingTitle': 'Tajuk mesyuarat',
    'rev.minutes': 'Minit',
    'rev.addTask': 'Tambah tugas',
    'rev.removeTask': 'Buang tugas',
    'rev.newTask': 'Tugas baharu',
    'owner.followed': 'Dipindah ke {dept}',
    'owner.noDept': 'tiada jabatan',
    'toast.saved': '{n} tugas disimpan ke {workspace}.',
    'act.openDashboard': 'Buka papan pemuka',
    'clear.confirm': 'Kosongkan transkrip yang dirakam dan mulakan sesi baharu?',
    'err.emptyTranscript': 'Rakam atau tampal transkrip sebelum menjalankan analisis ILMU AI.',
    'err.nothing': 'Tiada apa-apa untuk dikomit, jalankan analisis ILMU AI dahulu.',
    'err.commitFailed': 'Komit gagal, tidak dapat menghubungi pelayan Java MinitAI.',
    'err.serverDown': 'Tidak dapat menghubungi pelayan Java MinitAI.',
    'err.capacity': 'DepartmentCapacityExceededException: jabatan tersebut penuh (maks 5 tugas). Pilih jabatan lain untuk salah satu tugas.',
    'toast.committed': 'Dikomit ke papan pemuka. Buka MinitAI untuk melihat tugas di papan.',
    'toast.autoPax': 'Peserta ditambah secara automatik: {names}. Klik cip pembicara semasa merakam untuk melabelkan siapa sedang bercakap.',
    "toast.autoSpeaker.on": "Pengenalan diri kini boleh menambah label pembicara.",
    'toast.autoSpeaker.off': 'Pengecaman pembicara automatik MATI, klik cip untuk melabelkan pembicara secara manual.',
    'mic.ready': 'Mic sedia, tekan Rakam Mic untuk mentranskripsi mesyuarat dengan ILMU ASR.',
    'mic.request': 'Benarkan akses mikrofon dalam tab MinitAI.',
    'mic.ready': 'Akses mikrofon dibenarkan. Mulakan rakaman apabila bersedia.',
    'mic.retry': 'Akses mikrofon diperlukan. Cuba mulakan rakaman sekali lagi.',
    'mic.unavailable': 'Akses mikrofon gagal. Semak tetapan mikrofon Chrome dan peranti anda.',
    'src.micMeeting': 'mic + audio mesyuarat (semua peserta)',
    'src.micOnly': 'mic sahaja',
    'st.transcribing': '◌ Mentranskrip cebisan {n}, pendengaran diteruskan…',
    'st.rec': '● Merakam, {src} · ILMU ASR: {n} perkataan ditranskrip',
    'st.recWait': '● Merakam, {src} · menunggu ucapan…',
    'st.stopped': 'Rakaman dihentikan, {n} perkataan ditranskrip. Sunting transkrip, kemudian Analisis.',
    'st.stoppedEmpty': 'Rakaman dihentikan, tiada ucapan ditranskrip. Semak mic / perkongsian audio dan cuba lagi.',
    'st.chunkFail': 'Cebisan {n} gagal, {err}',
    "st.shareEnded": "mikrofon sahaja (perkongsian audio mesyuarat tamat)",
    "st.captureEnded": "Mikrofon atau rakaman audio telah terhenti.",
    "st.finishing": "Menyelesaikan transkripsi audio yang dirakam…",
    "st.missed": "{n} bahagian audio tidak dapat ditranskrip",
    'st.notShared': 'Audio mesyuarat tidak dikongsi, merakam mic anda sahaja. Mulakan semula dan aktifkan "Kongsi Audio Tab" untuk merakam peserta jauh.',
    'st.shareCancelled': 'Perkongsian audio mesyuarat dibatalkan, merakam mic anda sahaja.',
    'st.silence': 'Mic aktif tetapi tiada bunyi dikesan lagi, semak peranti input dan teruskan bercakap. Jika anda memakai fon kepala, suara jauh memerlukan audio tab "Semua peserta".',
    'st.newSession': 'Sesi baharu, tekan Rakam Mic untuk mula mentranskripsi.',
    'st.asrFallback': 'Transkripsi langsung tidak tersedia (AIServiceException: tiada kunci ILMU atau internet). Taip atau tampal transkrip, analisis masih berfungsi.',
    'st.webSpeechStart': '● Merakam, suara pelayar (pilihan, bukan ILMU AI; mic setempat sahaja) · baris direkod dalam ai_log.txt',
    'st.webSpeech': '● Merakam, suara pelayar (pilihan) · {n} perkataan ditranskrip',
    'act.browserSpeech': 'Guna pengecaman suara pelayar (pilihan, Chrome Web Speech, bukan ILMU AI)',
    'act.browserSpeechStop': 'Hentikan pengecaman suara pelayar',
    'st.noVoice': 'Rakaman suara tidak tersedia dalam binaan pelayar ini.',
    'st.micUnavailable': 'Mic tidak tersedia ({err}), mencuba pertuturan pelayar…',
    'cc.capturing': 'Merakam sarikata daripada {platform}…',
    'cc.waiting': 'Sarikata aktif, teks akan muncul apabila orang bercakap.',
    'cc.none': 'Tiada sarikata dikesan (mungkin dimatikan), rakaman mic tetap berfungsi.',
    'hint.reading': 'Membaca sarikata daripada {platform}. Jika sarikata mesyuarat dimatikan, ia kekal teragak-agak, butang mic berfungsi tanpa mengira itu.',
    'hint.noAccess': 'Tidak dapat mengakses tab ini untuk sarikata. Tak mengapa, rakaman mic berfungsi di mana-mana.',
    'hint.detected': '{platform} dikesan. Rakaman mic tidak memerlukan sarikata, penyegerakan sarikata adalah pilihan.',
  },
  zh: {
    'ui.interface': "界面语言",
    'ui.themeDark': '切换到深色模式',
    'ui.themeLight': '切换到浅色模式',
    'ui.workspace': "工作区",
    'ui.capture': "会议记录",
    'ui.settings': "记录设置",
    'ui.transcript': "转录文本",
    'ui.transcriptPlaceholder': "录制会议、同步字幕，或在此粘贴转录文本。",
    'ui.review': "审阅",
    'ui.viewReview': "查看审阅",
    'ui.backToTranscript': "返回转录文本",
    'ui.destination': "保存到{workspace}",
    'ui.web': "MinitAI 网页应用",
    'ui.webReview': "在网页中审阅",
    'ui.tasksLink': "打开我的任务",
    'ui.limitedTitle': "会议记录",
    'ui.limited': "你可以在个人工作区记录会议。",
    'ui.readOnly': "此工作区为只读。打开网页应用即可查看任务看板。",
    'ui.personalAction': "打开个人工作区",
    'ui.personal': "个人",
    'ui.sample': "示例工作区",
    'ui.roleAdmin': "管理层 · 所有部门",
    'ui.roleSupervisor': "主管",
    'ui.roleEmployee': "员工",
    'ui.roleViewer': "访客",
    'ui.roleOwner': "私人工作区",
    'ui.roleDepartment': "{role} · {department}",
    'ui.live': "ILMU ASR 可用",
    'ui.offline': "ILMU ASR 离线",
    'ui.unknown': "无法获取 ILMU ASR 状态",
    'ui.taskTitle': "任务标题",
    'ui.taskDepartment': "部门",
    'ui.pickDepartment': "选择部门",
    'ui.taskType': "任务类型",
    'ui.taskUrgent': "紧急任务",
    'ui.taskRoutine': "常规任务",
    'ui.taskClient': "客户交付任务",
    'ui.taskDays': "截止期限（天）",
    'ui.taskNotes': "任务备注",
    'ui.handoffError': "无法发送转录文本。请保持此面板打开并重试。",
    'ui.addTranscript': "请先添加转录文本。",
    "login.title": "连接 MinitAI",
    "connect.looking": "正在 {base} 查找 MinitAI…",
    "connect.signin": "请在 MinitAI 网页登录，本面板会自动连接。",
    "connect.down": "{base} 上没有运行 MinitAI。请先启动服务器，再打开 MinitAI。",
    "connect.open": "打开 MinitAI",
    "login.logout": "登出",
    'capture.privacy': '实时音频会发送到 ILMU 进行转录。配置 ILMU 后，分析会发送转录文本和参会者姓名以生成草稿。草稿保存在此浏览器中，24 小时后过期。',
    'cap.workspace': '保存到工作区',
    'cap.owner': '负责人',
    'cap.unassigned': '未分配',
    'cap.dueDate': '截止日期',
    'cap.reviewOwner': '请确认负责人。',
    'cap.reviewDate': '请确认截止日期。',
    'cap.evidence': '转录第 {n} 行',
    "login.toast.welcome": "已在 Chrome 扩展和网页应用中登录为 {name}",
    "login.toast.bye": "已登出。",
    "cap.title": "实时转录",
    "cap.record": "开始录制",
    "cap.stop": "停止录制",
    "cap.lang": "转录语言",
    "cap.participants": "参与者",
    "cap.participantsPh": "例如：Ahmad Fariz, Nurul Aina",
    "cap.allVoices": "所有参与者，同时记录会议声音（Chrome 询问时分享会议分页，并开启“分享分页音频”）",
    "cap.sync": "同步实时字幕",
    "cap.allVoicesTitle": "记录所有参与者",
    "cap.allVoicesDesc": "同时录下会议分页的声音。Chrome 询问时，选择会议分页并开启“分享分页音频”。",
    "det.found": "已检测到 {platform}",
    "det.foundSub": "可录制标签页音频或同步已显示的字幕。",
    "det.reading": "正在记录 {platform} 的字幕",
    "det.readingSub": "每一行都会附上说话人的名字。",
    "det.none": "这个分页没有会议软件",
    "det.noneSub": "在这个分页打开 Teams、Google Meet 或 Zoom，或直接用麦克风录音。",
    "cap.syncing": "正在同步会议分页上已显示的字幕…",
    "cap.hint": "读取 Teams、Google Meet 或 Zoom 已显示的字幕。",
    "cap.chars": "个字符",
    "cap.speaking": "正在说话（点击切换）：",
    "cap.autoSpeaker.on": "自动识别说话人：开",
    "cap.autoSpeaker.off": "自动识别说话人：关",
    "cap.autoSpeaker.hint": "识别自我介绍中的姓名。点击参与者可手动标注。",
    "act.analyze": "用 ILMU AI 分析",
    "act.analyzing": "ILMU AI 正在分析…",
    "act.analyzeLive": "✦ 用 ILMU AI 分析（实时）",
    "act.analyzeOffline": "✦ 用 ILMU AI 分析（离线）",
    "act.tasks": "AI 建议的任务",
    "act.notesPh": "这项任务应该怎么做？给团队写下备注…",
    "act.commit": "保存到仪表板",
    "act.committing": "正在保存…",
    "act.committed": "✓ 已保存到仪表板",
    "act.send": "发送转录文本到网页应用",
    "act.open": "打开仪表板",
    "act.noTasks": "没有找到任务。修改会议记录后重新分析。",
    "clear.btn": "清除转录文本",
    'act.copy': '复制',
    'act.copied': '已复制',
    'err.copy': '无法复制，请选中文本后按 Ctrl+C。',
    'rev.meetingTitle': '会议标题',
    'rev.minutes': '会议纪要',
    'rev.addTask': '添加任务',
    'rev.removeTask': '删除任务',
    'rev.newTask': '新任务',
    'owner.followed': '已移到{dept}',
    'owner.noDept': '未分配部门',
    'toast.saved': '已保存 {n} 个任务到{workspace}。',
    'act.openDashboard': '打开仪表板',
    "clear.confirm": "要清除已记录的内容并开始新的一场吗？",
    "err.emptyTranscript": "在进行 ILMU AI 分析前，请先记录或粘贴会议记录。",
    "err.nothing": "没有可保存的内容，请先进行 ILMU AI 分析。",
    "err.commitFailed": "保存失败，无法连接 MinitAI Java 服务器。",
    "err.serverDown": "无法连接 MinitAI Java 服务器。",
    "err.capacity": "DepartmentCapacityExceededException：这个部门已满（最多 5 项任务）。请为其中一项任务选择其他部门。",
    "toast.committed": "已保存到仪表板。打开 MinitAI 在看板上查看任务。",
    "toast.autoPax": "已自动加入参与者：{names}。录音时点击名字标签，标注谁在说话。",
    "toast.autoSpeaker.on": "现在可根据自我介绍自动添加说话人标签。",
    "toast.autoSpeaker.off": "已关闭自动识别说话人，点击名字标签手动标注。",
    "mic.ready": "麦克风已就绪，按“录制麦克风”用 ILMU ASR 转录会议。",
    "mic.request": "请在 MinitAI 标签页中允许使用麦克风。",
    "mic.ready": "已允许使用麦克风。准备好后即可开始录制。",
    "mic.retry": "需要麦克风权限。请再次尝试开始录制。",
    "mic.unavailable": "无法使用麦克风。请检查 Chrome 和设备的麦克风设置。",
    "src.micMeeting": "麦克风 + 会议声音（所有参与者）",
    "src.micOnly": "只有麦克风",
    "st.transcribing": "◌ 正在转录第 {n} 段，持续聆听中…",
    "st.rec": "● 录音中，{src} · ILMU ASR：已转录 {n} 个词",
    "st.recWait": "● 录音中，{src} · 等待说话…",
    "st.stopped": "录音已停止，已转录 {n} 个词。修改会议记录后再分析。",
    "st.stoppedEmpty": "录音已停止，没有转录到任何内容。请检查麦克风或音频分享后再试。",
    "st.chunkFail": "第 {n} 段失败，{err}",
    "st.shareEnded": "仅麦克风（会议音频共享已结束）",
    "st.captureEnded": "麦克风或音频采集已停止。",
    "st.finishing": "正在完成已录音频的转录…",
    "st.missed": "{n} 段音频未能转录",
    "st.notShared": "没有分享会议声音，只记录你的麦克风。要记录远程参与者，请重新开始并开启“分享分页音频”。",
    "st.shareCancelled": "已取消分享会议声音，只记录你的麦克风。",
    "st.silence": "麦克风已开启，但还没检测到声音，请检查输入设备并继续说话。如果你戴着耳机，远程的声音需要“所有参与者”分页音频。",
    "st.newSession": "新的一场，按“录制麦克风”开始转录。",
    "st.asrFallback": "实时转录无法使用（AIServiceException：没有 ILMU 密钥或没有网络）。请输入或粘贴会议记录，分析仍然可用。",
    "st.webSpeechStart": "● 录音中，浏览器语音（可选，不是 ILMU AI；只有本机麦克风）· 每行都会记录到 ai_log.txt",
    "st.webSpeech": "● 录音中，浏览器语音（可选）· 已转录 {n} 个词",
    "act.browserSpeech": "使用浏览器语音识别（可选，Chrome Web Speech，不是 ILMU AI）",
    "act.browserSpeechStop": "停止浏览器语音识别",
    "st.noVoice": "这个浏览器版本无法录音。",
    "st.micUnavailable": "麦克风无法使用（{err}），正在尝试浏览器语音…",
    "cc.capturing": "正在记录 {platform} 的字幕…",
    "cc.waiting": "字幕已开启，有人说话时文字就会出现。",
    "cc.none": "没有检测到字幕（可能没开启），麦克风录音仍然可用。",
    "hint.reading": "正在读取 {platform} 的字幕。如果会议没有开启字幕，这里会保持空闲，麦克风按钮照常可用。",
    "hint.noAccess": "无法读取这个分页的字幕。没关系，麦克风录音在任何地方都能用。",
    "hint.detected": "已检测到 {platform}。麦克风录音不需要字幕，字幕同步是可选的。",
  },
};

const SP_LANG_KEY = 'minitai.panelLang';
let panelLang = 'en';
function tt(key, params) {
  let s = (SP_I18N[panelLang] && SP_I18N[panelLang][key]) || SP_I18N.en[key] || key;
  if (params) {
    for (const k in params) s = s.split('{' + k + '}').join(String(params[k]));
  }
  return s;
}

const themeToggle = document.getElementById('themeToggle');

function renderThemeToggle() {
  const label = tt(document.documentElement.dataset.theme === 'dark' ? 'ui.themeLight' : 'ui.themeDark');
  themeToggle.title = label;
  themeToggle.setAttribute('aria-label', label);
}

function applyPanelTheme(theme) {
  document.documentElement.dataset.theme = theme === 'dark' ? 'dark' : 'light';
  renderThemeToggle();
}

renderThemeToggle();
themeToggle.addEventListener('click', () => {
  const theme = document.documentElement.dataset.theme === 'dark' ? 'light' : 'dark';
  applyPanelTheme(theme);
  try {
    localStorage.setItem(PANEL_THEME_KEY, theme);
  } catch { /* The selected theme still applies to this panel. */ }
});
window.addEventListener('storage', (event) => {
  if (event.key === PANEL_THEME_KEY) applyPanelTheme(event.newValue);
});

function applyPanelLang() {
  document.documentElement.lang = panelLang === 'zh' ? 'zh-Hans' : panelLang;
  renderThemeToggle();
  document.querySelectorAll('[data-sp-i18n]').forEach((el) => {
    el.textContent = tt(el.getAttribute('data-sp-i18n'));
  });
  document.querySelectorAll('[data-sp-i18n-placeholder]').forEach((el) => {
    el.placeholder = tt(el.getAttribute('data-sp-i18n-placeholder'));
  });
  document.querySelectorAll('[data-sp-i18n-title]').forEach((el) => {
    el.title = tt(el.getAttribute('data-sp-i18n-title'));
    el.setAttribute('aria-label', el.title);
  });
  document.querySelectorAll('.sp-lang-btn').forEach((btn) => {
    const active = btn.dataset.spLang === panelLang;
    btn.classList.toggle('is-active', active);
    btn.setAttribute('aria-pressed', String(active));
  });
  els.micLabel.textContent = tt(recording ? 'cap.stop' : 'cap.record');
  els.syncLabel.textContent = tt(els.syncToggle.checked ? 'cap.syncing' : 'cap.sync');
  els.browserSpeechBtn.textContent = tt(window.__minitaiRecognition ? 'act.browserSpeechStop' : 'act.browserSpeech');
  if (!panelUser) renderConnectStatus();
  els.analyzeBtn.textContent = tt(els.analyzeBtn.disabled ? 'act.analyzing' : 'act.analyze');
  els.commitBtn.textContent = tt(els.commitBtn.disabled ? 'act.committing' : 'act.commit');
  renderMeetingBanner();
  renderUser();
  renderEngineStatus();
  renderSpeakerChips();
  if (!els.resultsCard.classList.contains('sp-card--hidden')) renderTasks();
}

chrome.storage.local.get(SP_LANG_KEY).then((store) => {
  if (store[SP_LANG_KEY] === 'ms' || store[SP_LANG_KEY] === 'en' || store[SP_LANG_KEY] === 'zh') {
    panelLang = store[SP_LANG_KEY];
  }
  applyPanelLang();
}).catch(() => {});

document.querySelectorAll('.sp-lang-btn').forEach((btn) => {
  btn.addEventListener('click', () => {
    const picked = btn.getAttribute('data-sp-lang');
    panelLang = picked === 'ms' || picked === 'zh' ? picked : 'en';
    chrome.storage.local.set({ [SP_LANG_KEY]: panelLang }).catch(() => {});
    applyPanelLang();
  });
});

const els = {
  transcript: document.getElementById('transcriptBox'),
  charCount: document.getElementById('charCount'),
  engineStatus: document.getElementById('engineStatus'),
  asrLang: document.getElementById('asrLang'),
  micStatus: document.getElementById('micStatus'),
  micStatusText: document.getElementById('micStatusText'),
  syncToggle: document.getElementById('syncToggle'),
  syncLabel: document.getElementById('syncLabel'),
  platformHint: document.getElementById('platformHint'),
  captionsStatus: document.getElementById('captionsStatus'),
  captionsStatusDot: document.getElementById('captionsStatusDot'),
  captionsStatusText: document.getElementById('captionsStatusText'),
  micBtn: document.getElementById('micBtn'),
  browserSpeechBtn: document.getElementById('browserSpeechBtn'),
  micLabel: document.getElementById('micLabel'),
  allVoicesToggle: document.getElementById('allVoicesToggle'),
  analyzeBtn: document.getElementById('analyzeBtn'),
  analysisError: document.getElementById('analysisError'),
  analysisNotice: document.getElementById('analysisNotice'),
  resultsCard: document.getElementById('resultsCard'),
  taskList: document.getElementById('taskList'),
  taskCount: document.getElementById('taskCount'),
  commitBtn: document.getElementById('commitBtn'),
  commitError: document.getElementById('commitError'),
  participantsInput: document.getElementById('participantsInput'),
  speakerChips: document.getElementById('speakerChips'),
  loginCard: document.getElementById('loginCard'),
  connectStatus: document.getElementById('connectStatus'),
  connectBtn: document.getElementById('connectBtn'),
  userChip: document.getElementById('userChip'),
  userName: document.getElementById('userName'),
  userRole: document.getElementById('userRole'),
  logoutBtn: document.getElementById('logoutBtn'),
  workspaceField: document.getElementById('workspaceField'),
  workspaceSelect: document.getElementById('workspaceSelect'),
  captureFlow: document.getElementById('captureFlow'),
  capturePrivacy: document.getElementById('capturePrivacy'),
  limitedSection: document.getElementById('limitedSection'),
  limitedHint: document.getElementById('limitedHint'),
  personalBtn: document.getElementById('personalBtn'),
  reviewTitle: document.getElementById('reviewTitle'),
  reviewLink: document.getElementById('reviewLink'),
  reviewDestination: document.getElementById('reviewDestination'),
  dashboardLink: document.getElementById('dashboardLink'),
  dashboardLabel: document.getElementById('dashboardLabel'),
  clearBtn: document.getElementById('clearBtn'),
  handoffActions: document.getElementById('handoffActions'),
  copyTranscriptBtn: document.getElementById('copyTranscriptBtn'),
  meetingTitleInput: document.getElementById('meetingTitleInput'),
  minutesBox: document.getElementById('minutesBox'),
  minutesText: document.getElementById('minutesText'),
  copyMinutesBtn: document.getElementById('copyMinutesBtn'),
  addTaskBtn: document.getElementById('addTaskBtn'),
  webReviewLink: document.getElementById('webReviewLink'),
};

/* ---------- Session: the panel uses the web app's sign-in ----------
 * The panel has no password form. It uses the session of the MinitAI web
 * app in this browser: handoff.js reports every website sign-in/out, and
 * when the panel opens signed out it reads the session from an open MinitAI
 * tab itself, or opens the dashboard in a background tab so handoff.js can
 * report it (see autoConnect). Java checks the session token on every call,
 * so roles and permissions are still decided by the server. A sign-out on
 * the panel is mirrored back to the website. */
const USER_KEY = 'minitai.panelUser';
const PANEL_WORKSPACE_PREFIX = 'minitai.panelWorkspace.';
let sessionSyncedAt = 0; // timestamp of the newest login/logout across both surfaces

let connectState = 'looking'; // looking | signin | down
function renderConnectStatus() {
  if (!els.connectStatus) return;
  els.connectStatus.textContent = tt('connect.' + connectState, { base: API_BASE.replace(/^https?:\/\//, '') });
}

function applyApiBase(base) {
  if (typeof base !== 'string' || !/^http:\/\/localhost(:\d+)?$/.test(base)) return;
  const changed = API_BASE !== base;
  API_BASE = base;
  if (changed) loadAsrStatus(); // the first check may have gone to the default port
  if (els.webReviewLink) els.webReviewLink.href = API_BASE + '/transcribe.html';
  if (!panelUser && els.dashboardLink) els.dashboardLink.href = API_BASE + '/dashboard.html';
  if (!panelUser) renderConnectStatus();
}

function workspaceName(workspace) {
  if (workspace?.kind === 'PERSONAL') return tt('ui.personal');
  if (workspace?.kind === 'SAMPLE') return tt('ui.sample');
  return workspace?.name || '';
}

function personalWorkspace() {
  return panelWorkspaces.find(ws => ws.kind === 'PERSONAL' && ws.canManage);
}

function renderUser() {
  const workspace = panelUser?.workspace;
  const canCapture = Boolean(workspace?.canManage);
  const isEmployee = workspace?.role === 'EMPLOYEE';
  const available = panelWorkspaces.length ? panelWorkspaces : workspace ? [workspace] : [];
  els.loginCard.hidden = Boolean(panelUser);
  els.userChip.hidden = !panelUser;
  els.workspaceField.hidden = !available.length;
  els.captureFlow.hidden = !canCapture;
  els.capturePrivacy.hidden = !canCapture;
  els.limitedSection.hidden = !workspace || canCapture;
  els.personalBtn.hidden = !personalWorkspace();
  updateTranscriptActions();
  els.dashboardLabel.textContent = tt(isEmployee ? 'ui.tasksLink' : 'act.open');
  if (panelUser && workspace) {
    const params = new URLSearchParams({ companion: isEmployee ? 'board' : 'dashboard', workspace: workspace.id });
    els.dashboardLink.href = API_BASE + '/index.html?' + params;
  } else {
    els.dashboardLink.href = API_BASE + '/dashboard.html';
  }
  els.workspaceSelect.replaceChildren(...available.map(ws => new Option(workspaceName(ws), ws.id)));
  els.workspaceSelect.value = workspace?.id || '';
  if (!panelUser) return;

  els.userName.textContent = panelUser.name || panelUser.username;
  const role = ROLE_LABEL[workspace?.role] ? tt(ROLE_LABEL[workspace.role]) : panelUser.role || '';
  const department = workspace?.departmentName || workspace?.department;
  els.userRole.textContent = department ? tt('ui.roleDepartment', { role, department }) : role;
  els.limitedHint.textContent = tt(personalWorkspace() ? 'ui.limited' : 'ui.readOnly');
  els.reviewDestination.textContent = tt('ui.destination', { workspace: workspaceName(workspace) });
}

async function savePanelUser(preserveDrafts) {
  sessionSyncedAt = Date.now();
  try {
    if (panelUser) {
      await chrome.storage.local.set({
        [USER_KEY]: panelUser,
        // The website reads this on load and adopts the session, so signing
        // in on the extension also signs the web app in.
        'minitai.extensionUser': { at: sessionSyncedAt, user: panelUser },
      });
    } else {
      await chrome.storage.local.remove([USER_KEY]);
      await chrome.storage.local.set({
        // A sign-out on the panel is also broadcast with its timestamp.
        'minitai.extensionUser': { at: sessionSyncedAt, user: null, preserveDrafts },
      });
    }
  } catch { /* storage unavailable — session lives for this panel only */ }
}

function setPanelUser(user, { persist = true, preserveDrafts = false } = {}) {
  const previous = panelUser;
  panelUser = user?.sessionToken ? user : null;
  const changedAccount = previous?.sessionToken !== panelUser?.sessionToken;
  const changedScope = draftScope(previous) !== draftScope(panelUser);
  if (changedAccount) panelWorkspaces = [];
  if (previous && (changedScope || (previous.workspace?.canManage && !panelUser?.workspace?.canManage))) {
    if (els.syncToggle.checked) {
      els.syncToggle.checked = false;
      els.syncToggle.dispatchEvent(new Event('change'));
    }
    resetCapture();
    if (!preserveDrafts && previous.username !== panelUser?.username) clearPanelAccount(previous.username).catch(() => {});
  }
  const workspace = panelUser?.workspace;
  if (previous?.workspace !== workspace) {
    panelPeople = [];
    DEPTS.list = workspace?.role === 'SUPERVISOR'
      ? [workspace.departmentName || workspace.department].filter(Boolean)
      : [...DEPTS.defaults];
  }
  renderUser();
  if (workspace?.canManage && previous?.workspace !== workspace) {
    DEPTS.refresh();
    refreshPeople();
    if (changedScope) restoreSession();
  }
  if (changedAccount && panelUser) loadPanelWorkspaces();
  if (persist) savePanelUser(preserveDrafts);
  if (previous && !panelUser) autoConnect(); // signed out here or on the web: look again
}

let panelUser = null;
let panelPeople = [];
let panelWorkspaces = [];

async function loadPanelWorkspaces() {
  const token = panelUser?.sessionToken;
  if (!token) return;
  const preferenceKey = PANEL_WORKSPACE_PREFIX + panelUser.username;
  try {
    const [response, preferences] = await Promise.all([
      fetch(API_BASE + '/api/workspaces'),
      chrome.storage.session.get(preferenceKey).catch(() => ({})),
    ]);
    if (!response.ok || token !== panelUser?.sessionToken) return;
    const data = await response.json();
    if (token !== panelUser?.sessionToken) return;
    panelWorkspaces = data.workspaces;
    const selected = panelWorkspaces.find(ws => ws.id === preferences[preferenceKey])
      || panelWorkspaces.find(ws => ws.id === panelUser.workspace?.id)
      || panelWorkspaces.find(ws => ws.id === data.defaultWorkspace) || panelWorkspaces[0];
    setPanelUser({ ...panelUser, workspace: selected }, { persist: false });
  } catch { /* Keep the sign-in response's destination if the list cannot be loaded. */ }
  finally {
    if (token === panelUser?.sessionToken && panelUser.workspace?.canManage) restoreCaptionSync();
  }
}

function switchPanelWorkspace(workspace) {
  const preferenceKey = PANEL_WORKSPACE_PREFIX + panelUser.username;
  setPanelUser({ ...panelUser, workspace }, { persist: false });
  chrome.storage.session.set({ [preferenceKey]: workspace.id }).catch(() => {});
}

els.workspaceSelect.addEventListener('change', event => {
  const selected = panelWorkspaces.find(ws => ws.id === event.target.value);
  if (panelUser && selected) switchPanelWorkspace(selected);
});

els.personalBtn.addEventListener('click', () => {
  const personal = personalWorkspace();
  if (!panelUser || !personal) return;
  switchPanelWorkspace(personal);
  document.getElementById('captureTitle').focus();
});

async function refreshPeople() {
  const key = draftScope();
  const workspace = panelUser?.workspace;
  if (!key || !workspace?.canManage) return;
  try {
    // Everyone, each with their department and whether this user may give
    // them a task (Java decides "eligible"); the task follows its owner.
    const response = await fetch(API_BASE + '/api/people');
    if (!response.ok) return;
    const data = await response.json();
    if (draftScope() !== key || panelUser.workspace !== workspace) return;
    panelPeople = data.people || [];
    if (tasks.length) renderTasks();
  } catch { /* The web review can also assign tasks. */ }
}

const nativeFetch = window.fetch.bind(window);
window.fetch = async (input, init) => {
  if (typeof input !== 'string' || !input.startsWith(API_BASE + '/api/')) return nativeFetch(input, init);
  const url = new URL(input);
  const token = panelUser?.sessionToken;
  if (panelUser?.workspace?.id) url.searchParams.set('ws', panelUser.workspace.id);
  const headers = new Headers(init?.headers);
  if (token) headers.set('Authorization', 'Bearer ' + token);
  const response = await nativeFetch(url, { ...init, headers });
  if (url.pathname !== "/api/logout" && token && response.status === 401 && panelUser?.sessionToken === token) {
    const error = await response.clone().json().catch(() => ({}));
    if (error.exception === 'SessionExpired') setPanelUser(null, { preserveDrafts: true });
  }
  return response;
};

els.logoutBtn?.addEventListener('click', async () => {
  try {
    await fetch(API_BASE + '/api/logout', { method: 'POST', signal: AbortSignal.timeout(5000) });
  } catch {
    showToastPanel(tt('err.serverDown'), 'error');
    return;
  }
  setPanelUser(null);
  els.connectBtn.focus();
  showToastPanel(tt('login.toast.bye'));
});

// Restore the last panel session on open, then check whether the website
// logged in/out more recently and mirror that into the extension.
(async () => {
  try {
    const store = await chrome.storage.local.get([USER_KEY, 'minitai.extensionUser', 'minitai.apiBase']);
    applyApiBase(store['minitai.apiBase']);
    const web = store['minitai.extensionUser'];
    if (web && typeof web.at === 'number') {
      sessionSyncedAt = web.at;
      setPanelUser(web.user, { persist: false });
    } else if (store[USER_KEY]) {
      setPanelUser(store[USER_KEY], { persist: false });
    }
    renderUser();
  } catch { /* storage unavailable — stay signed out */ }
  autoConnect();
})();

/* Find the web app's session when the panel is signed out: check that the
 * server answers as MinitAI, read the signed-in user from an open MinitAI tab
 * and keep it only if Java accepts its token. With no MinitAI tab open, the
 * dashboard opens once in a background tab; handoff.js then reports its
 * session, or the person signs in there and the panel follows. */
let connecting = false;
let openedDashboard = false;
async function autoConnect() {
  if (panelUser || connecting) return;
  connecting = true;
  connectState = 'looking';
  renderConnectStatus();
  try {
    let isMinitAi = false;
    try {
      const status = await nativeFetch(API_BASE + '/api/status', { signal: AbortSignal.timeout(3000) });
      isMinitAi = (await status.json())?.app === 'MinitAI';
    } catch { /* server not running */ }
    if (!isMinitAi) { connectState = 'down'; return; }
    const tabs = await chrome.tabs.query({ url: API_BASE + '/*' });
    for (const tab of tabs) {
      if (panelUser) return;
      const [read] = await chrome.scripting.executeScript({
        target: { tabId: tab.id },
        func: () => { try { return JSON.parse(localStorage.getItem('minitai.user') || 'null'); } catch { return null; } },
      }).catch(() => []);
      const user = read?.result;
      if (!user?.sessionToken) continue;
      const check = await nativeFetch(API_BASE + '/api/workspaces', {
        headers: { Authorization: 'Bearer ' + user.sessionToken },
        signal: AbortSignal.timeout(5000),
      }).catch(() => null);
      if (!check?.ok || panelUser) continue;
      setPanelUser(user, { persist: false });
      showToastPanel(tt('login.toast.welcome', { name: panelUser.name || panelUser.username }));
      return;
    }
    if (!tabs.length && !openedDashboard) {
      openedDashboard = true;
      chrome.tabs.create({ url: API_BASE + '/dashboard.html', active: false }).catch(() => {});
    }
    connectState = 'signin';
  } finally {
    connecting = false;
    if (!panelUser) renderConnectStatus();
  }
}

els.connectBtn?.addEventListener('click', () => {
  chrome.tabs.create({ url: API_BASE + '/index.html' }).catch(() => {});
});
window.addEventListener('focus', () => autoConnect());
chrome.storage.onChanged.addListener((changes, area) => {
  if (area === 'local' && changes['minitai.apiBase']) {
    applyApiBase(changes['minitai.apiBase'].newValue);
    autoConnect();
  }
});

// A tab on the website just signed in or out — handoff.js posts it here via
// the background worker. Newest session wins so both surfaces agree.
chrome.runtime.onMessage.addListener((message) => {
  if (message?.type === 'WEB_SESSION_RELAY') {
    const at = message.at || 0;
    if (at >= (sessionSyncedAt || 0)) {
      sessionSyncedAt = at;
      const user = message.user?.sessionToken && message.user.sessionToken === panelUser?.sessionToken
        ? { ...message.user, workspace: panelUser.workspace }
        : message.user;
      setPanelUser(user, { persist: false, preserveDrafts: !!message.preserveDrafts });
    }
  }
});

let tasks = [];
let recording = false;
let displayStream = null; // meeting tab audio (all participants) when shared
let transcribedWords = 0;

/* ---------- Participants & speaker labelling ----------
 * Same model as the web app: a participant list plus a "now speaking"
 * pointer — each recorded chunk becomes its own "Name:" line so the
 * analysis can attribute every part of the minutes.
 *
 * AUTO-POPULATION: when recording starts with an empty list, the signed-in
 * user plus the last remembered attendees fill it in (still editable). */
let participants = [];
let speakingIdx = -1;

function parseParticipants(raw) {
  return raw.split(/[,;\n]+/)
    .map(p => p.trim().replace(/[:.]+$/, ''))
    .filter(p => p.length > 0)
    .slice(0, 12);
}

/* Seeds the participant list: signed-in user first, then the remembered
 * attendee list from the previous session (deduped, newest-first). */
function autoFillParticipants() {
  const names = [];
  const seen = {};
  const add = (name) => {
    name = String(name || '').trim();
    if (name && !seen[name.toLowerCase()] && names.length < 12) {
      seen[name.toLowerCase()] = true;
      names.push(name);
    }
  };
  add(panelUser ? (panelUser.name || panelUser.username) : null);
  add(participants.slice(0, 12)); // restoreSession may have loaded old names
  if (!names.length) return false;
  participants = names;
  els.participantsInput.value = names.join(', ');
  renderSpeakerChips();
  persistPanelState();
  showToastPanel(tt('toast.autoPax', { names: names.join(', ') }));
  return true;
}

function escapeHtml(s) {
  return String(s).replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;').replace(/"/g, '&quot;');
}

function renderSpeakerChips() {
  els.speakerChips.querySelectorAll('.speaker-chip, .speaker-chips__label').forEach(c => c.remove());
  if (!participants.length) {
    els.speakerChips.style.display = 'none';
    renderAutoSpeakerUi();
    return;
  }
  els.speakerChips.style.display = 'flex';
  const label = document.createElement('span');
  label.className = 'speaker-chips__label';
  label.textContent = tt('cap.speaking');
  els.speakerChips.appendChild(label);
  participants.forEach((name, i) => {
    const chip = document.createElement('button');
    chip.type = 'button';
    chip.className = 'speaker-chip' + (i === speakingIdx ? ' is-speaking' : '');
    chip.innerHTML = `<span class="speaker-chip__dot"></span>${escapeHtml(name)}`;
    chip.addEventListener('click', () => setSpeaking(i));
    els.speakerChips.appendChild(chip);
  });
  renderAutoSpeakerUi();
}

function setSpeaking(i) {
  speakingIdx = speakingIdx === i ? -1 : i;
  renderSpeakerChips();
  persistPanelState();
}

let autoSpeaker = true;
const AUTO_SPEAKER_KEY = 'minitai.autoSpeaker';

function renderAutoSpeakerUi() {
  const bar = document.getElementById('paxModeBar');
  const btn = document.getElementById('autoSpeakerBtn');
  const label = document.getElementById('autoSpeakerLabel');
  if (!bar || !btn || !label) return;
  btn.classList.toggle('is-on', autoSpeaker);
  label.textContent = tt(autoSpeaker ? 'cap.autoSpeaker.on' : 'cap.autoSpeaker.off');
  btn.setAttribute('aria-pressed', autoSpeaker);
}

(function wireAutoSpeaker() {
  const btn = document.getElementById('autoSpeakerBtn');
  if (!btn) return;
  btn.addEventListener('click', () => {
    autoSpeaker = !autoSpeaker;
    chrome.storage.local.set({ [AUTO_SPEAKER_KEY]: autoSpeaker ? '1' : '0' }).catch(() => {});
    renderAutoSpeakerUi();
    showToastPanel(tt(autoSpeaker ? 'toast.autoSpeaker.on' : 'toast.autoSpeaker.off'));
  });
  chrome.storage.local.get(AUTO_SPEAKER_KEY).then((store) => {
    autoSpeaker = store[AUTO_SPEAKER_KEY] !== '0';
    renderAutoSpeakerUi();
  }).catch(() => {});
})();

function persistPanelState() {
  session.participants = participants;
  session.speakingIdx = speakingIdx;
  saveSession();
}

els.participantsInput.addEventListener('input', () => {
  const selected = participants[speakingIdx];
  participants = parseParticipants(els.participantsInput.value);
  speakingIdx = participants.indexOf(selected);
  renderSpeakerChips();
  persistPanelState();
});

/* ---------- Session persistence (data survives tab switches & panel closes) ----------
 * A side panel document is destroyed whenever the user switches tabs in a way
 * that closes it (or closes it manually) — every transcript written so far was
 * lost. All panel state is therefore mirrored into chrome.storage.local and
 * restored on every panel open. The transcript is keyed by capture session:
 * a recording started fresh resets it, while reopening the panel mid-meeting
 * keeps appending to the same running transcript. */
const DRAFT_PREFIX = 'minitai.panelDraft.';
const DRAFT_MAX_AGE = 24 * 60 * 60 * 1000;
const HANDOFF_KEY = 'minitai.extensionHandoff';

function draftScope(user = panelUser) {
  if (!user?.username || !user.workspace?.id) return null;
  return DRAFT_PREFIX + encodeURIComponent(user.username) + ':' + encodeURIComponent(user.workspace.id);
}

function newCapture() {
  return {
    id: crypto.randomUUID(), startedAt: Date.now(),
    transcript: '', taskRows: [], formalMinutes: '', words: 0, participants: [], speakingIdx: -1,
  };
}

let session = newCapture();

/** Store draft data only when the panel has a destination from Java. */
function saveSession() {
  const key = draftScope();
  if (!key) return;
  session.transcript = els.transcript.value;
  session.words = transcribedWords;
  chrome.storage.local.set({ [key]: { ...session, at: Date.now() } }).catch(() => {});
}

async function restoreSession() {
  const key = draftScope();
  if (!key) return;
  try {
    const saved = (await chrome.storage.local.get(key))[key];
    if (!saved || draftScope() !== key || els.transcript.value || recording || els.micBtn.disabled) return;
    if (Date.now() - saved.at >= DRAFT_MAX_AGE) {
      await chrome.storage.local.remove(key);
      return;
    }
    session = saved;
    els.transcript.value = saved.transcript || '';
    transcribedWords = saved.words || 0;
    els.charCount.textContent = els.transcript.value.length;
    updateTranscriptActions();
    participants = saved.participants || [];
    speakingIdx = saved.speakingIdx ?? -1;
    els.participantsInput.value = participants.join(', ');
    renderSpeakerChips();
    tasks = saved.taskRows || [];
    if (tasks.length) renderTasks();
  } catch { /* Keep the panel usable if storage is unavailable. */ }
}

function resetCapture() {
  recording = false;
  const recognition = window.__minitaiRecognition;
  window.__minitaiRecognition = null;
  recognition?.abort();
  stopRecorderOnly();
  asrQueue = null;
  browserQueue = null;
  els.micBtn.disabled = false;
  els.micBtn.classList.remove('is-recording');
  els.micLabel.textContent = tt('cap.record');
  els.micStatus.classList.add('sp-status--hidden');
  els.browserSpeechBtn.classList.add('sp-btn--hidden');
  session = newCapture();
  tasks = [];
  transcribedWords = 0;
  participants = [];
  speakingIdx = -1;
  els.transcript.value = '';
  els.participantsInput.value = '';
  els.charCount.textContent = '0';
  els.analyzeBtn.disabled = false;
  els.analyzeBtn.textContent = tt('act.analyze');
  els.analysisError.classList.add('sp-error--hidden');
  els.analysisNotice.hidden = true;
  els.commitBtn.disabled = false;
  els.commitBtn.textContent = tt('act.commit');
  els.commitError.classList.add('sp-error--hidden');
  els.resultsCard.classList.add('sp-card--hidden');
  els.reviewLink.hidden = true;
  updateTranscriptActions();
  renderSpeakerChips();
}

async function clearPanelAccount(username) {
  const prefix = DRAFT_PREFIX + encodeURIComponent(username) + ':';
  const store = await chrome.storage.local.get(null);
  const keys = Object.keys(store).filter(key => key.startsWith(prefix));
  if (store[HANDOFF_KEY]?.owner === username) keys.push(HANDOFF_KEY);
  if (keys.length) await chrome.storage.local.remove(keys);
}

async function discardCapture() {
  const key = draftScope();
  const id = session.id;
  resetCapture();
  if (key) await chrome.storage.local.remove(key);
  const handoff = (await chrome.storage.local.get(HANDOFF_KEY))[HANDOFF_KEY];
  if (handoff?.id === id) await chrome.storage.local.remove(HANDOFF_KEY);
}

chrome.storage.local.get(null).then(store => {
  const expired = Object.keys(store).filter(key => key.startsWith(DRAFT_PREFIX)
    && Date.now() - (store[key]?.at || 0) >= DRAFT_MAX_AGE);
  const handoff = store[HANDOFF_KEY];
  if (handoff && (!handoff.owner || Date.now() - handoff.at >= 10 * 60 * 1000)) expired.push(HANDOFF_KEY);
  return chrome.storage.local.remove(['minitai.session', ...expired]);
}).catch(() => {});

chrome.storage.onChanged.addListener((changes, area) => {
  const change = changes[draftScope()];
  if (area === 'local' && change?.oldValue?.id === session.id && !change.newValue) resetCapture();
});

function sourceLabel() {
  if (meetingAudioEnded) return tt('st.shareEnded');
  return tt(displayStream ? 'src.micMeeting' : 'src.micOnly');
}

/* ---------- Transcript bookkeeping ---------- */
function updateCount() {
  els.charCount.textContent = els.transcript.value.length;
  updateTranscriptActions();
  saveSession();
}

function updateTranscriptActions() {
  const hasTranscript = Boolean(els.transcript.value.trim());
  els.handoffActions.hidden = !panelUser?.workspace?.canManage || !hasTranscript;
}
/* Each transcribed chunk lands on its OWN line, prefixed with the current
 * speaker ("Name:") — the running transcript reads as a clean
 * speaker-by-speaker log instead of one giant paragraph. */
/* Adds a name detected in speech or supplied by meeting captions. */
function addDetectedSpeaker(name) {
  if (!name || participants.length >= 12 || participants.some(p => p.toLowerCase() === name.toLowerCase())) return;
  participants.push(name);
  els.participantsInput.value = participants.join(', ');
  renderSpeakerChips();
  persistPanelState();
}

/* Appends a line that already carries its speaker. */
function appendRawLine(line) {
  const current = els.transcript.value.replace(/\s+$/, '');
  els.transcript.value = current ? current + '\n' + line : line;
  updateCount();
}

function appendTranscript(text, speaker, selection = '') {
  if (!text) return;
  if (!selection) addDetectedSpeaker(speaker);
  appendRawLine(renderSpeakerLine(text, speaker, selection));
}
els.transcript.addEventListener('input', updateCount);
els.asrLang.addEventListener('change', () => {
  document.getElementById('captureLanguage').textContent = els.asrLang.selectedOptions[0].textContent;
});
updateCount();

/* ---------- ILMU ASR engine probe ---------- */
let asrLive = null;
let asrFailures = 0; // consecutive rejected chunks → switch to Web Speech

function renderEngineStatus() {
  const dot = document.createElement('span');
  dot.className = 'sp-dot' + (asrLive === true ? ' sp-dot--live' : asrLive === false ? ' sp-dot--warn' : '');
  dot.setAttribute('aria-hidden', 'true');
  els.engineStatus.replaceChildren(dot, tt(asrLive === true ? 'ui.live' : asrLive === false ? 'ui.offline' : 'ui.unknown'));
}

async function loadAsrStatus() {
  try {
    const res = await fetch(`${API_BASE}/api/asr/status`);
    const data = await res.json();
    asrLive = res.ok && typeof data.live === 'boolean' ? data.live : null;
  } catch { /* The recorder can still try the backend when started. */ }
  renderEngineStatus();
}
loadAsrStatus();

function showMicStatus(text, kind) {
  if (!els.micStatus) return;
  els.micStatus.classList.remove('sp-status--hidden');
  els.micStatus.classList.remove('sp-status--live', 'sp-status--transcribing', 'sp-status--warn', 'sp-status--off');
  if (kind === 'live') els.micStatus.classList.add('sp-status--live');
  else if (kind === 'transcribing') els.micStatus.classList.add('sp-status--transcribing');
  else if (kind === 'off') els.micStatus.classList.add('sp-status--off');
  else els.micStatus.classList.add('sp-status--warn');
  els.micStatusText.textContent = text + (asrQueue?.missed ? ' · ' + tt('st.missed', { n: asrQueue.missed }) : '');
}

/* ---------- Mic capture via ILMU ASR v4.2 (ms / en / Manglish) ----------
 *
 * MediaRecorder is deliberately NOT used: its timeslice chunks are
 * non-self-contained webm fragments (no headers), which ILMU ASR rejects
 * with "unsupported audio format" — that is why older versions silently
 * captured nothing. Instead we record raw PCM through an AudioWorklet
 * (pcm-worklet.js) and build a complete 16-bit mono WAV file for every
 * chunk, which the API accepts and transcribes accurately. The worklet
 * replaced the deprecated ScriptProcessorNode that Chrome flagged on the
 * extension's errors page — it also runs on the audio rendering thread,
 * so main-thread busy periods can no longer drop samples. */
let audioContext = null;
let mediaStream = null;
let workletNode = null;
let pcmBuffer = [];
let asrQueue = null;
let meetingAudioEnded = false;

function encodeWav(samples, sampleRate) {
  const buffer = new ArrayBuffer(44 + samples.length * 2);
  const view = new DataView(buffer);
  const writeStr = (off, s) => { for (let i = 0; i < s.length; i++) view.setUint8(off + i, s.charCodeAt(i)); };
  writeStr(0, 'RIFF');
  view.setUint32(4, 36 + samples.length * 2, true);
  writeStr(8, 'WAVE');
  writeStr(12, 'fmt ');
  view.setUint32(16, 16, true);       // PCM chunk size
  view.setUint16(20, 1, true);        // PCM format
  view.setUint16(22, 1, true);        // mono
  view.setUint32(24, sampleRate, true);
  view.setUint32(28, sampleRate * 2, true); // byte rate
  view.setUint16(32, 2, true);        // block align
  view.setUint16(34, 16, true);       // bits per sample
  writeStr(36, 'data');
  view.setUint32(40, samples.length * 2, true);
  let off = 44;
  for (let i = 0; i < samples.length; i++, off += 2) {
    const s = Math.max(-1, Math.min(1, samples[i]));
    view.setInt16(off, s < 0 ? s * 0x8000 : s * 0x7FFF, true);
  }
  return new Blob([view], { type: 'audio/wav' });
}

function createAsrQueue() {
  const draftId = session.id;
  const token = panelUser?.sessionToken;
  const draftFetch = (url, init) => {
    if (draftId !== session.id || token !== panelUser?.sessionToken) {
      const error = new Error('Capture ended');
      error.retryable = false;
      throw error;
    }
    return fetch(url, init);
  };
  return new LiveAsrQueue(API_BASE,
    n => {
      if (draftId === session.id && recording) showMicStatus(tt('st.transcribing', { n }), 'transcribing');
    },
    (text, speaker, selection) => {
      if (draftId !== session.id) return;
      if (text) {
        transcribedWords += text.split(/\s+/).length;
        appendTranscript(text, speaker, selection);
      }
      if (recording) {
        showMicStatus(tt(text ? 'st.rec' : 'st.recWait', { src: sourceLabel(), n: transcribedWords }), 'live');
      }
    },
    (n, err) => {
      if (draftId === session.id) showMicStatus(tt('st.chunkFail', { n, err: err.message }), 'warn');
    },
    draftFetch
  );
}

let micPermissionTab = null;

// Chrome can suppress the microphone prompt in the panel. Request it from
// a visible extension tab, which shares the panel's microphone permission.
async function openMicrophonePermissionTab(draftId) {
  try {
    if (micPermissionTab) {
      micPermissionTab.draftId = draftId;
      await chrome.tabs.update(micPermissionTab.id, { active: true });
    } else {
      const [opener] = await chrome.tabs.query({ active: true, currentWindow: true });
      if (draftId !== session.id) return;
      const tab = await chrome.tabs.create({
        url: chrome.runtime.getURL('microphone-permission.html') + '?lang=' + panelLang,
        openerTabId: opener?.id,
        windowId: opener?.windowId,
      });
      micPermissionTab = { id: tab.id, draftId };
    }
    if (draftId === session.id) showMicStatus(tt('mic.request'), 'warn');
  } catch {
    if (draftId === session.id) showMicStatus(tt('mic.unavailable'), 'off');
  }
}

chrome.tabs.onRemoved.addListener(async tabId => {
  if (tabId !== micPermissionTab?.id) return;
  const { draftId } = micPermissionTab;
  micPermissionTab = null;
  const granted = (await microphonePermissionState()) === 'granted';
  if (draftId !== session.id || recording || els.micBtn.disabled) return;
  showMicStatus(tt(granted ? 'mic.ready' : 'mic.retry'), granted ? 'live' : 'warn');
});

async function startWithMicrophone(start, onFailure) {
  els.micBtn.disabled = true;
  const draftId = session.id;
  try {
    const state = await microphonePermissionState();
    if (draftId !== session.id) return;
    if (state === 'prompt' || state === 'denied') {
      await openMicrophonePermissionTab(draftId);
      return;
    }
    await start(draftId);
  } catch (err) {
    if (draftId !== session.id) return;
    if (err?.name === 'NotAllowedError') {
      const state = await microphonePermissionState();
      if (draftId !== session.id) return;
      if (state === 'granted') showMicStatus(tt('mic.unavailable'), 'off');
      else await openMicrophonePermissionTab(draftId);
    } else {
      onFailure();
    }
  } finally {
    if (draftId === session.id) els.micBtn.disabled = false;
  }
}

els.micBtn.addEventListener('click', () => {
  if (!panelUser?.workspace?.canManage) return;
  if (recording) {
    stopMicCapture();
    return;
  }
  if (els.micBtn.disabled) return;
  if (asrLive === false || !navigator.mediaDevices?.getUserMedia) {
    startWebSpeechCapture();
    return;
  }
  startWithMicrophone(async draftId => {
    try {
      await startIlmuWavCapture(draftId);
    } catch (error) {
      if (draftId === session.id) {
        stopRecorderOnly();
        asrQueue = null;
      }
      throw error;
    }
  }, startWebSpeechCapture);
});

let silenceWatchdog = null;

async function startIlmuWavCapture(draftId) {
  meetingAudioEnded = false;
  let shareStatus = '';
  if (els.allVoicesToggle?.checked) {
    try {
      const shared = await captureMeetingTabAudio();
      if (draftId !== session.id) {
        shared?.getTracks().forEach(track => track.stop());
        return;
      }
      displayStream = shared;
      if (!shared) shareStatus = 'st.notShared';
    } catch {
      if (draftId !== session.id) return;
      shareStatus = 'st.shareCancelled';
    }
  }

  const mic = await openRecordingMicrophone();
  if (draftId !== session.id) {
    mic.getTracks().forEach(track => track.stop());
    return;
  }
  mediaStream = mic;
  // Keep the capture graph off the system's playback device.
  audioContext = new (window.AudioContext || window.webkitAudioContext)({ sinkId: { type: 'none' } });
  if (audioContext.state === 'suspended') {
    await audioContext.resume(); // autoplay policy can start contexts suspended
  }
  if (draftId !== session.id) return;
  if (audioContext.state !== 'running') {
    throw new Error('AudioContext would not start');
  }
  mic.getAudioTracks().forEach(track => {
    track.addEventListener('ended', () => {
      if (mediaStream === mic && recording) stopMicCapture(tt('st.captureEnded'));
    });
  });
  if (!hasLiveAudio(mic)) {
    throw new Error(tt('st.captureEnded'));
  }
  const source = audioContext.createMediaStreamSource(mic);
  // AudioWorklet capture (ScriptProcessorNode is deprecated — Chrome warned
  // on every recording session). The worklet file is a separate extension
  // resource, so the page's CSP is respected.
  await audioContext.audioWorklet.addModule('pcm-worklet.js');
  if (draftId !== session.id) return;
  if (!hasLiveAudio(mic)) throw new Error(tt('st.captureEnded'));
  workletNode = new AudioWorkletNode(audioContext, 'pcm-capture-processor', {
    numberOfInputs: 1,
    numberOfOutputs: 0, // capture-only: nothing is played back
    channelCount: 1,
    channelCountMode: 'explicit',
    channelInterpretation: 'speakers',
  });
  // Meeting audio is summed into the same mono input as the mic: Web Audio
  // mixes every source connected to a node's input, and the explicit mono
  // channel count down-mixes stereo tab audio automatically.
  const shared = displayStream;
  if (shared) {
    try {
      if (!hasLiveAudio(shared)) throw new Error(tt('st.captureEnded'));
      const meetingSource = audioContext.createMediaStreamSource(shared);
      meetingSource.connect(workletNode);
      shared.getAudioTracks().forEach(track => track.addEventListener('ended', () => {
        if (displayStream !== shared || hasLiveAudio(shared)) return;
        meetingSource.disconnect();
        displayStream = null;
        meetingAudioEnded = true;
        if (recording) showMicStatus(tt('st.recWait', { src: sourceLabel(), n: transcribedWords }), 'warn');
      }));
    } catch {
      shared.getTracks().forEach(track => track.stop());
      displayStream = null;
      shareStatus = 'st.notShared';
    }
  }
  pcmBuffer = [];
  transcribedWords = 0;
  asrQueue = createAsrQueue();
  session.startedAt = Date.now();
  renderAutoSpeakerUi();
  let chunkSamples = 0;
  let heardSound = false;
  let hasSpeech = false;
  let firstChunk = true;
  // Rolling 1-second tail kept from the previous chunk and PREPENDED to the
  // next one: words straddling a 5s chunk boundary used to be lost entirely
  // (verified live - "a hotfix deployed by tomorrow" vanished at a cut).
  // With the overlap the boundary words survive in both chunks and the
  // server strips the re-heard duplicate via the session's raw-text chain.
  let overlapTail = null;
  workletNode.port.onmessage = (e) => {
    if (!recording) return;
    const input = e.data;
    if (!(input instanceof Float32Array) || input.length === 0) return;
    // simple level gate: skip near-silent windows so we don't send
    // chunks of room noise and pay for nothing
    let peak = 0;
    for (let i = 0; i < input.length; i++) {
      const v = Math.abs(input[i]);
      if (v > peak) peak = v;
    }
    pcmBuffer.push(input);
    chunkSamples += input.length;
    hasSpeech ||= peak > 0.005;
    heardSound ||= hasSpeech;
    const sampleRate = audioContext.sampleRate;
    const target = firstChunk ? sampleRate * 3 : sampleRate * 5; // first chunk lands fast
    if (chunkSamples >= target) {
      if (!hasSpeech) {
        pcmBuffer = [];
        chunkSamples = 0;
        overlapTail = null;
        return;
      }
      firstChunk = false;
      hasSpeech = false;
      const merged = new Float32Array(chunkSamples);
      let off = 0;
      for (const b of pcmBuffer) { merged.set(b, off); off += b.length; }
      // send THIS chunk prefixed with the PREVIOUS chunk's tail, then keep
      // this chunk's last 1s as the tail for the next one
      const wav = encodeWavWithOverlap(merged, sampleRate, overlapTail);
      const tailLen = Math.min(sampleRate, merged.length);
      overlapTail = merged.slice(merged.length - tailLen);
      pcmBuffer = [];
      chunkSamples = 0;
      asrQueue.enqueue(wav, els.asrLang.value, participants, participants[speakingIdx], autoSpeaker);
    }
  };
  // used by stopMicCapture to flush the final buffered speech
  const flushState = () => ({ tail: overlapTail, buffer: pcmBuffer.slice(), samples: chunkSamples, hasSpeech, sampleRate: audioContext.sampleRate });
  workletNode.__getFlushState = flushState;
  workletNode.onprocessorerror = () => stopMicCapture(tt('st.captureEnded'));
  source.connect(workletNode);

  recording = true;
  els.browserSpeechBtn.classList.add('sp-btn--hidden');
  els.micBtn.classList.add('is-recording');
  els.micLabel.textContent = tt('cap.stop');
  // Auto-populate the attendee list the moment recording starts — the
  // signed-in user + the remembered list, still editable while recording.
  if (!participants.length) autoFillParticipants();
  showMicStatus(shareStatus ? tt(shareStatus) : tt('st.recWait', { src: sourceLabel(), n: 0 }),
    shareStatus ? 'warn' : 'live');

  silenceWatchdog = setTimeout(() => {
    if (recording && !heardSound) {
      showMicStatus(tt('st.silence'), 'warn');
    }
  }, 7000);
}

/* Prepends the previous chunk's tail (up to 1s) to the current samples,
 * producing a self-contained WAV with the overlap. When tail is null
 * (first chunk) the WAV is plain. */
function encodeWavWithOverlap(samples, sampleRate, tail) {
  let body = samples;
  if (tail && tail.length) {
    body = new Float32Array(tail.length + samples.length);
    body.set(tail, 0);
    body.set(samples, tail.length);
  }
  return encodeWav(body, sampleRate);
}

function stopRecorderOnly() {
  if (silenceWatchdog) { clearTimeout(silenceWatchdog); silenceWatchdog = null; }
  if (workletNode) {
    workletNode.port.onmessage = null;
    workletNode.onprocessorerror = null;
    workletNode.disconnect();
    workletNode = null;
  }
  if (audioContext) {
    audioContext.close().catch(() => {});
    audioContext = null;
  }
  if (displayStream) {
    displayStream.getTracks().forEach((t) => t.stop());
    displayStream = null;
  }
  if (mediaStream) {
    mediaStream.getTracks().forEach((t) => t.stop());
    mediaStream = null;
  }
  pcmBuffer = [];
}

async function stopMicCapture(reason = '') {
  if (!recording) return;
  const draftId = session.id;
  recording = false;
  const state = workletNode?.__getFlushState();
  if (state?.hasSpeech) {
    const merged = new Float32Array(state.samples);
    let offset = 0;
    for (const block of state.buffer) {
      merged.set(block, offset);
      offset += block.length;
    }
    asrQueue.enqueue(encodeWavWithOverlap(merged, state.sampleRate, state.tail),
      els.asrLang.value, participants, participants[speakingIdx], autoSpeaker);
  }
  stopRecorderOnly();
  const browserStopped = stopBrowserRecognition(window.__minitaiRecognition);
  els.micBtn.classList.remove('is-recording');
  els.micLabel.textContent = tt('cap.record');
  if (asrQueue || browserQueue) {
    els.micBtn.disabled = true;
    showMicStatus(tt('st.finishing'), 'transcribing');
    const activeBrowserQueue = browserQueue;
    if (asrQueue) await asrQueue.finish();
    await browserStopped;
    if (draftId !== session.id) return;
    if (activeBrowserQueue) await activeBrowserQueue.pending;
    if (draftId !== session.id) return;
    browserQueue = null;
    window.__minitaiRecognition = null;
    els.browserSpeechBtn.textContent = tt('act.browserSpeech');
    els.micBtn.disabled = false;
  }
  if (draftId !== session.id) return;
  const summary = tt(transcribedWords ? 'st.stopped' : 'st.stoppedEmpty', { n: transcribedWords });
  showMicStatus(reason ? reason + ' ' + summary : summary, 'warn');
  asrQueue = null;
}

/**
 * Fallback when live transcription is unavailable (AIServiceException from the
 * Java backend: no key in config.txt, no internet, or no microphone): capture
 * stops and a clear message asks the user to type or paste the transcript.
 * The OPTIONAL browser speech button is then offered — the user decides.
 */
function startWebSpeechCapture() {
  recording = false;
  els.micBtn.classList.remove('is-recording');
  els.micLabel.textContent = tt('cap.record');
  showMicStatus(tt('st.asrFallback'), 'warn');
  els.browserSpeechBtn.textContent = tt('act.browserSpeech');
  els.browserSpeechBtn.classList.remove('sp-btn--hidden');
}

/* Optional browser speech recognition, started only by the user's click.
 * It is Chrome's Web Speech engine (not ILMU AI); every recognized line is
 * sent to the Java backend so it is still recorded in ai_log.txt. */
els.browserSpeechBtn.addEventListener('click', () => {
  if (!panelUser?.workspace?.canManage) return;
  if (els.micBtn.disabled || asrQueue) return;
  if (window.__minitaiRecognition) {
    stopMicCapture();
  } else {
    startWithMicrophone(startBrowserSpeech, () => showMicStatus(tt('st.noVoice'), 'off'));
  }
});

let browserQueue = null;

function startBrowserSpeech() {
  const SR = window.SpeechRecognition || window.webkitSpeechRecognition;
  if (!SR) {
    showMicStatus(tt('st.noVoice'), 'off');
    return;
  }
  const recognition = new SR();
  const draftId = session.id;
  const token = panelUser?.sessionToken;
  const srLang = els.asrLang ? els.asrLang.value : 'ms';
  // Manglish has no Web Speech locale — ms-MY handles the Malay half.
  recognition.lang = srLang === 'en' ? 'en-MY' : srLang === 'zh' ? 'zh-CN' : 'ms-MY';
  recognition.continuous = true;
  recognition.interimResults = false;
  if (!participants.length) autoFillParticipants();
  const sameCapture = () => draftId === session.id && token === panelUser?.sessionToken;
  browserQueue = new BrowserSpeechQueue(API_BASE, (text, speaker, selection) => {
    if (!sameCapture()) return;
    transcribedWords += text.split(/\s+/).length;
    appendTranscript(text, speaker, selection);
    if (recording) showMicStatus(tt('st.webSpeech', { n: transcribedWords }), 'warn');
  });
  const queue = browserQueue;
  recognition.onresult = (event) => {
    if (!sameCapture()) return;
    let chunk = '';
    for (let i = event.resultIndex; i < event.results.length; i++) {
      if (event.results[i].isFinal) chunk += event.results[i][0].transcript + ' ';
    }
    if (chunk.trim()) queue.enqueue(chunk.trim(), srLang, participants, participants[speakingIdx], autoSpeaker);
  };
  recognition.onerror = event => {
    if (window.__minitaiRecognition !== recognition || !sameCapture()) return;
    if (event.error === 'not-allowed' || event.error === 'service-not-allowed') {
      stopMicCapture(tt('mic.unavailable'));
    }
  };
  recognition.onend = () => {
    if (draftId !== session.id) return;
    if (recording) { try { recognition.start(); } catch { /* restart race */ } }
    else {
      els.micBtn.classList.remove('is-recording');
      els.micLabel.textContent = tt('cap.record');
      window.__minitaiRecognition = null;
      els.browserSpeechBtn.textContent = tt('act.browserSpeech');
    }
  };
  try {
    recognition.start();
  } catch (err) {
    browserQueue = null;
    throw err;
  }
  window.__minitaiRecognition = recognition;
  recording = true;
  els.micBtn.classList.add('is-recording');
  els.micLabel.textContent = tt('cap.stop');
  els.browserSpeechBtn.textContent = tt('act.browserSpeechStop');
  showMicStatus(tt('st.webSpeechStart'), 'warn');
}

/* ---------- Optional: passive caption sync (never enables captions) ---------- */
const CAPTION_TAB_KEY = 'minitai.syncTab';
const CAPTION_SCOPE_KEY = 'minitai.syncScope';
let captionSyncChange = Promise.resolve();

async function restoreCaptionSync() {
  const scope = draftScope();
  try {
    const stored = await chrome.storage.session.get([CAPTION_TAB_KEY, CAPTION_SCOPE_KEY]);
    if (scope !== draftScope() || stored[CAPTION_SCOPE_KEY] !== scope || !stored[CAPTION_TAB_KEY]) return;
    els.syncToggle.checked = true;
    els.syncLabel.textContent = tt('cap.syncing');
  } catch { /* The toggle can still be turned on manually. */ }
}

els.syncToggle.addEventListener('change', () => {
  const enabled = els.syncToggle.checked;
  const scope = draftScope();
  if (enabled && !panelUser?.workspace?.canManage) {
    els.syncToggle.checked = false;
    return;
  }
  els.syncLabel.textContent = tt(enabled ? 'cap.syncing' : 'cap.sync');
  if (!enabled) {
    els.platformHint.textContent = tt('cap.hint');
    els.captionsStatus.classList.add('sp-status--hidden');
    meetingReading = false;
    renderMeetingBanner();
  }
  captionSyncChange = captionSyncChange.then(() => changeCaptionSync(enabled, scope));
});

async function changeCaptionSync(enabled, scope) {
  try {
    if (!enabled) {
      const saved = await chrome.storage.session.get(CAPTION_TAB_KEY);
      await chrome.storage.session.remove([CAPTION_TAB_KEY, CAPTION_SCOPE_KEY]);
      if (saved[CAPTION_TAB_KEY]) {
        await chrome.tabs.sendMessage(saved[CAPTION_TAB_KEY], { type: 'TOGGLE_SYNC', enabled: false });
      }
      return;
    }
    if (scope !== draftScope() || !els.syncToggle.checked) return;
    const [tab] = await chrome.tabs.query({ active: true, currentWindow: true });
    if (!tab?.id) throw new Error('No active tab');
    // Teams can show the captions inside a frame.
    await chrome.scripting.executeScript({
      target: { tabId: tab.id, allFrames: true },
      files: ['content.js'],
    });
    const res = await chrome.tabs.sendMessage(tab.id, { type: 'TOGGLE_SYNC', enabled: true });
    await chrome.storage.session.set({ [CAPTION_TAB_KEY]: tab.id, [CAPTION_SCOPE_KEY]: scope });
    if (res?.platform && scope === draftScope() && els.syncToggle.checked) {
      els.platformHint.textContent = tt('hint.reading', { platform: res.platform });
    }
  } catch {
    if (!enabled || scope !== draftScope() || !els.syncToggle.checked) return;
    els.platformHint.textContent = tt('hint.noAccess');
    els.syncToggle.checked = false;
    els.syncLabel.textContent = tt('cap.sync');
  }
}

// Finished caption lines { who, text } relayed via the background service worker.
// The meeting app's own speaker label becomes the line's "Name: " prefix (the
// format the AI uses to attribute the minutes), and a new speaker joins the
// participant list. Recent lines are remembered so a reloaded meeting tab
// cannot add the lines still on its screen a second time.
const recentCaptionLines = [];
chrome.runtime.onMessage.addListener((message) => {
  if (!panelUser?.workspace?.canManage || !els.syncToggle.checked) return;
  if (message?.type === 'CAPTION_LINE_RELAY' && message.text) {
    let who = String(message.who || '').trim().slice(0, 60);
    // Meet / Teams call the person at this computer "You" (BM: "Anda")
    if (/^(you|anda|saya)$/i.test(who) && panelUser) who = panelUser.name || panelUser.username || who;
    const knownName = participants.find(name => name.toLowerCase() === who.toLowerCase());
    who = knownName || who;
    const text = String(message.text).trim();
    const key = (who + '|' + text).toLowerCase();
    if (text && !recentCaptionLines.includes(key)) {
      recentCaptionLines.push(key);
      if (recentCaptionLines.length > 80) recentCaptionLines.shift();
      if (who) {
        addDetectedSpeaker(who);
        appendRawLine(renderSpeakerLine(text, who));
      } else {
        appendTranscript(text, '', participants[speakingIdx]);
      }
    }
  }
  if (message?.type === 'CAPTIONS_STATUS_RELAY') {
    showCaptionStatus(message);
  }
});

function showCaptionStatus(message) {
  meetingReading = message.status === 'capturing';
  renderMeetingBanner();
  if (!els.captionsStatus) return;
  els.captionsStatus.classList.remove('sp-status--hidden');
  els.captionsStatus.classList.remove('sp-status--live', 'sp-status--warn', 'sp-status--off');

  if (message.status === 'capturing') {
    els.captionsStatus.classList.add('sp-status--live');
    els.captionsStatusText.textContent = tt('cc.capturing', { platform: message.platform || 'meeting' });
  } else if (message.status === 'waiting') {
    els.captionsStatus.classList.add('sp-status--live');
    els.captionsStatusText.textContent = tt('cc.waiting');
  } else {
    els.captionsStatus.classList.add('sp-status--warn');
    els.captionsStatusText.textContent = tt('cc.none');
  }
}

/* ---------- Which meeting app is in the active tab ----------
 * Read from the tab's address only (the meeting hosts are in the manifest's
 * host_permissions, so Chrome shares their URL). Nothing on the page is read
 * until the user turns caption sync on. */
let meetingApp = null;      // 'Microsoft Teams' | 'Google Meet' | 'Zoom' | null
let meetingReading = false; // captions are arriving from that app

function meetingAppOf(url) {
  let host = '';
  try { host = new URL(url).hostname; } catch { return null; }
  if (host === 'teams.microsoft.com' || host === 'teams.live.com' || host === 'teams.cloud.microsoft') return 'Microsoft Teams';
  if (host === 'meet.google.com') return 'Google Meet';
  if (host === 'zoom.us' || host.endsWith('.zoom.us') || host === 'zoom.com' || host.endsWith('.zoom.com')) return 'Zoom';
  return null;
}

function renderMeetingBanner() {
  const box = document.getElementById('meetingBanner');
  if (!box) return;
  const state = !meetingApp ? 'none' : meetingReading ? 'reading' : 'found';
  box.dataset.state = state;
  document.getElementById('meetingTitle').textContent =
    state === 'none' ? tt('det.none') : tt(state === 'reading' ? 'det.reading' : 'det.found', { platform: meetingApp });
  document.getElementById('meetingSub').textContent =
    tt(state === 'none' ? 'det.noneSub' : state === 'reading' ? 'det.readingSub' : 'det.foundSub');
}

async function refreshMeetingBanner() {
  try {
    const [tab] = await chrome.tabs.query({ active: true, currentWindow: true });
    const app = tab && tab.url ? meetingAppOf(tab.url) : null;
    if (app !== meetingApp) meetingReading = false;
    meetingApp = app;
  } catch {
    meetingApp = null;
  }
  renderMeetingBanner();
}
refreshMeetingBanner();
chrome.tabs.onActivated.addListener(refreshMeetingBanner);
chrome.tabs.onUpdated.addListener((_id, info) => { if (info.url || info.status === 'complete') refreshMeetingBanner(); });

// Probe the current tab's platform when the panel opens.
(async () => {
  try {
    const [tab] = await chrome.tabs.query({ active: true, currentWindow: true });
    if (!tab?.id) return;
    await chrome.scripting.executeScript({ target: { tabId: tab.id, allFrames: true }, files: ['content.js'] });
    const res = await chrome.tabs.sendMessage(tab.id, { type: 'PING_PLATFORM' });
    if (res?.platform) {
      els.platformHint.textContent = tt('hint.detected', { platform: res.platform });
    }
  } catch {
    /* not a meeting tab — keep default hint */
  }
})();

/* ---------- Analyze with ILMU AI ---------- */
let analyzingDraft = null;
let committingDraft = null;

els.analyzeBtn.addEventListener('click', async () => {
  if (!panelUser?.workspace?.canManage || els.micBtn.disabled || committingDraft === session.id) return;
  const transcript = els.transcript.value.trim();
  if (!transcript) {
    els.analysisError.textContent = tt('ui.addTranscript');
    els.analysisError.classList.remove('sp-error--hidden');
    els.transcript.focus();
    return;
  }
  const currentDraft = session.id;
  analyzingDraft = currentDraft;
  els.analyzeBtn.disabled = true;
  els.analyzeBtn.textContent = tt('act.analyzing');
  els.analysisError.classList.add('sp-error--hidden');
  els.commitError.classList.add('sp-error--hidden');

  // All analysis runs in the Java backend (AIHelper → ILMU AI, or the Java
  // offline parser when AIServiceException is caught). Errors such as
  // InvalidTranscriptException or UnauthorizedActionException are shown as-is.
  try {
    const res = await fetch(`${API_BASE}/api/ai/analyze`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({
        username: panelUser ? panelUser.username : null,
        transcript,
        participants,
        // minutes follow the panel's EN/BM interface language
        minutesLanguage: panelLang === 'ms' || panelLang === 'zh' ? panelLang : 'en',
        language: 'ms-MY / en-MY',
      }),
    });
    const data = await res.json().catch(() => ({}));
    if (!res.ok) throw new Error(`${data.exception || 'Error'}: ${data.message || res.status}`);
    if (session.id !== currentDraft) return;
    // Response: { aiSource, formalMinutes, fallbackMessage?, tasks: [...] }
    const rawTasks = data.tasks || [];
    tasks = rawTasks.map(normalizeTask);
    session.formalMinutes = data.formalMinutes || '';
    if (!session.meetingTitle) session.meetingTitle = sessionTitle();
    session.taskRows = tasks;
    session.analysisNotice = data.fallbackMessage || '';
    saveSession();
    renderTasks();
    els.reviewTitle.focus();
    els.reviewTitle.scrollIntoView({ block: 'start' });
  } catch (err) {
    if (session.id !== currentDraft) return;
    els.analysisError.textContent = err.message === 'Failed to fetch' ? tt('err.serverDown') : err.message;
    els.analysisError.classList.remove('sp-error--hidden');
  } finally {
    if (analyzingDraft === currentDraft) analyzingDraft = null;
    if (session.id === currentDraft) {
      els.analyzeBtn.disabled = false;
      els.analyzeBtn.textContent = tt('act.analyze');
    }
  }
});

function normalizeTask(t) {
  const department = t.department || t.departmentName;
  const deadlineDays = Number.isFinite(t.deadlineDays)
    ? t.deadlineDays
    : parseInt(t.deadline, 10) || 7;
  const type = (t.type || t.taskType || '').toLowerCase();
  const mappedType = type.includes('urgent')
    ? 'UrgentTask'
    : type.includes('client') ? 'ClientDeliverable' : 'RoutineTask';
  const rawTitle = t.title || t.taskTitle || 'Untitled task';
  return {
    title: String(rawTitle).replace(/_/g, ' ').trim(),
    department: department || '',
    type: TYPES.includes(mappedType) ? mappedType : 'RoutineTask',
    deadlineDays,
    dueDate: t.dueDate || addDaysIso(deadlineDays),
    dateGuessed: !t.dueDate || Boolean(t.dateNeedsReview),
    assignee: t.assignee || '',
    evidence: t.evidence || '',
    evidenceLine: t.evidenceLine,
    // User-editable working notes ("how the task should be done").
    notes: t.notes || '',
  };
}

function addDaysIso(days) {
  const d = new Date();
  d.setDate(d.getDate() + (Number(days) || 7));
  return d.toLocaleDateString('en-CA');
}

function daysUntil(iso) {
  const due = new Date(iso + 'T00:00:00');
  const today = new Date();
  today.setHours(0, 0, 0, 0);
  return Math.max(1, Math.round((due - today) / 86400000));
}

/* Owner <option>s grouped by department as Java reports them: management
 * first, people without a department last and disabled. */
function ownerOptions(selected) {
  const groups = new Map();
  for (const p of panelPeople) {
    const key = p.unplaced ? '~' : (p.departmentName || '');
    if (!groups.has(key)) groups.set(key, []);
    groups.get(key).push(p);
  }
  const opt = p => `<option value="${escapeHtml(p.username)}" ${p.username === selected ? 'selected' : ''} ${p.eligible === false ? 'disabled' : ''}>${escapeHtml(p.fullName)}${p.jobTitle ? ' · ' + escapeHtml(p.jobTitle) : ''}${p.unplaced ? ' · ' + escapeHtml(tt('owner.noDept')) : ''}</option>`;
  const keys = [...groups.keys()].sort((a, b) => (a === '' ? -1 : b === '' ? 1 : a === '~' ? 1 : b === '~' ? -1 : a.localeCompare(b)));
  if (keys.length === 1 && keys[0] === '') return panelPeople.map(opt).join('');
  return keys.map(k => `<optgroup label="${escapeHtml(k === '' ? tt('ui.roleAdmin').split(' · ')[0] : k === '~' ? tt('owner.noDept') : k)}">${groups.get(k).map(opt).join('')}</optgroup>`).join('');
}

function renderTasks() {
  els.resultsCard.classList.remove('sp-card--hidden');
  els.reviewLink.hidden = false;
  els.commitBtn.hidden = !tasks.length;
  els.taskCount.textContent = tasks.length;
  els.analysisNotice.hidden = !session.analysisNotice;
  els.analysisNotice.textContent = session.analysisNotice || '';
  els.meetingTitleInput.value = session.meetingTitle || sessionTitle();
  els.minutesBox.hidden = !session.formalMinutes;
  if (els.minutesText.value !== (session.formalMinutes || '')) els.minutesText.value = session.formalMinutes || '';

  // NOTE: no inline onchange/onclick handlers here — extension pages enforce
  // a Content Security Policy that BLOCKS inline event handlers. Edits are
  // wired with delegated listeners on the list container instead.
  els.taskList.innerHTML = tasks.length
    ? tasks.map((t, i) => `
      <div class="sp-task-row" data-index="${i}">
        <div class="sp-task-row__head">
          <input class="sp-input sp-task-row__title" data-field="title" required maxlength="120" aria-label="${escapeHtml(tt('ui.taskTitle'))}" value="${escapeHtml(t.title)}" placeholder="${escapeHtml(tt('rev.newTask'))}" />
          <button class="sp-icon-btn" type="button" data-remove title="${escapeHtml(tt('rev.removeTask'))}" aria-label="${escapeHtml(tt('rev.removeTask'))}">×</button>
        </div>
        ${t.evidence ? `<blockquote class="sp-evidence">“${escapeHtml(t.evidence)}”<cite>${escapeHtml(tt('cap.evidence', { n: t.evidenceLine }))}</cite></blockquote>` : ''}
        <label class="sp-field-row">
          <span class="sp-field-label">${tt('cap.owner')}</span>
          <select class="sp-select" data-field="assignee">
            <option value="">${tt('cap.unassigned')}</option>
            ${ownerOptions(t.assignee)}
          </select>
          <span class="sp-help" data-draft-owner ${t.assignee ? 'hidden' : ''}>${tt('cap.reviewOwner')}</span>
        </label>
        <div class="sp-task-row__fields">
          <label class="sp-field-row">
            <span class="sp-field-label">${tt('ui.taskDepartment')}</span>
            <select class="sp-select" data-field="department" required>
              <option value="" ${DEPTS.includes(t.department) ? '' : 'selected'}>${tt('ui.pickDepartment')}</option>
              ${DEPTS.list.map(d => `<option ${d === t.department ? 'selected' : ''}>${escapeHtml(d)}</option>`).join('')}
            </select>
            <span class="sp-help sp-moved" data-moved hidden></span>
          </label>
          <label class="sp-field-row">
            <span class="sp-field-label">${tt('ui.taskType')}</span>
            <select class="sp-select" data-field="type">
              ${TYPES.map(type => `<option value="${type}" ${type === t.type ? 'selected' : ''}>${tt(TYPE_LABEL[type])}</option>`).join('')}
            </select>
          </label>
          <label class="sp-field-row">
            <span class="sp-field-label">${tt('cap.dueDate')}</span>
            <input class="sp-input" type="date" data-field="dueDate" required value="${escapeHtml(t.dueDate || '')}" />
            <span class="sp-help" data-draft-date ${t.dateGuessed ? '' : 'hidden'}>${tt('cap.reviewDate')}</span>
          </label>
        </div>
        <label class="sp-field-row">
          <span class="sp-field-label">${tt('ui.taskNotes')}</span>
          <textarea class="sp-input sp-task-row__notes" rows="2" data-field="notes" placeholder="${escapeHtml(tt('act.notesPh'))}">${escapeHtml(t.notes || '')}</textarea>
        </label>
      </div>`).join('')
    : `<p class="sp-help">${tt('act.noTasks')}</p>`;
}

/* Delegated edit handling: one listener covers all current and future rows.
 * `input` (not just change) so notes typed into the textarea persist live. */
els.taskList.addEventListener('input', (e) => {
  const row = e.target.closest('.sp-task-row');
  const field = e.target.getAttribute('data-field');
  if (!row || !field) return;
  const task = tasks[parseInt(row.getAttribute('data-index'), 10)];
  if (!task) return;
  if (field === 'title') {
    task.title = e.target.value;
  } else if (field === 'department') {
    task.department = e.target.value;
  } else if (field === 'type') {
    task.type = e.target.value;
  } else if (field === 'dueDate') {
    task.dueDate = e.target.value;
    task.dateGuessed = false;
    row.querySelector('[data-draft-date]').hidden = true;
  } else if (field === 'assignee') {
    task.assignee = e.target.value;
    row.querySelector('[data-draft-owner]').hidden = Boolean(task.assignee);
    // Pick the person first: the task follows them into their department.
    const person = panelPeople.find(p => p.username === task.assignee);
    const dept = person?.departmentName;
    const moved = row.querySelector('[data-moved]');
    if (dept && dept !== task.department && DEPTS.includes(dept)) {
      task.department = dept;
      row.querySelector('select[data-field="department"]').value = dept;
      moved.textContent = tt('owner.followed', { dept });
      moved.hidden = false;
    } else {
      moved.hidden = true;
    }
  } else if (field === 'notes') {
    task.notes = e.target.value;
  }
  session.taskRows = tasks;
  saveSession();
});

els.taskList.addEventListener('click', (e) => {
  const remove = e.target.closest('[data-remove]');
  if (!remove) return;
  const index = parseInt(remove.closest('.sp-task-row').getAttribute('data-index'), 10);
  tasks.splice(index, 1);
  session.taskRows = tasks;
  saveSession();
  renderTasks();
  const rows = els.taskList.querySelectorAll('.sp-task-row__title');
  (rows[Math.min(index, rows.length - 1)] || els.addTaskBtn).focus();
});

els.addTaskBtn.addEventListener('click', () => {
  tasks.push({
    title: '', department: DEPTS.list.length === 1 ? DEPTS.list[0] : '', type: 'RoutineTask',
    deadlineDays: 7, dueDate: addDaysIso(7), dateGuessed: false, assignee: '', evidence: '', notes: '',
  });
  session.taskRows = tasks;
  saveSession();
  renderTasks();
  const rows = els.taskList.querySelectorAll('.sp-task-row__title');
  rows[rows.length - 1].focus();
});

els.meetingTitleInput.addEventListener('input', () => {
  session.meetingTitle = els.meetingTitleInput.value;
  saveSession();
});

els.minutesText.addEventListener('input', () => {
  session.formalMinutes = els.minutesText.value;
  saveSession();
});

/* One click copies the whole text; the button says so for a moment.
 * The async Clipboard API is refused when the side panel is not the focused
 * document, so fall back to a hidden textarea + copy command (allowed in
 * extension pages by the clipboardWrite permission). */
function copyWithSelection(text) {
  const area = document.createElement('textarea');
  area.value = text;
  area.setAttribute('readonly', '');
  area.style.position = 'fixed';
  area.style.opacity = '0';
  document.body.appendChild(area);
  area.select();
  const ok = document.execCommand('copy');
  area.remove();
  return ok;
}

async function copyText(text, button) {
  let ok = false;
  try {
    await navigator.clipboard.writeText(text);
    ok = true;
  } catch {
    try { ok = copyWithSelection(text); } catch { ok = false; }
  }
  if (!ok) {
    showToastPanel(tt('err.copy'));
    return;
  }
  button.textContent = tt('act.copied');
  setTimeout(() => { button.textContent = tt('act.copy'); }, 1500);
}

els.copyTranscriptBtn.addEventListener('click', () => copyText(els.transcript.value, els.copyTranscriptBtn));
els.copyMinutesBtn.addEventListener('click', () => copyText(els.minutesText.value, els.copyMinutesBtn));

/* ---------- Commit to Dashboard ---------- */
els.commitBtn.addEventListener('click', async () => {
  // Commit rules (tasks present, capacity, role, unique title) are checked by the Java backend.
  if (!panelUser?.workspace?.canManage || analyzingDraft === session.id) return;
  const invalid = els.meetingTitleInput.matches(':invalid') ? els.meetingTitleInput
    : els.taskList.querySelector('[data-field]:invalid');
  if (invalid) {
    invalid.reportValidity();
    invalid.focus();
    return;
  }
  committingDraft = session.id;
  els.commitBtn.disabled = true;
  els.commitBtn.textContent = tt('act.committing');
  const owner = panelUser?.username;
  const workspace = panelUser?.workspace?.id;
  const currentDraft = session.id;

  try {
    const res = await fetch(`${API_BASE}/api/meetings/commit`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({
        source: 'chrome-side-panel',
        commitKey: session.id,
        username: panelUser ? panelUser.username : null,
        title: (session.meetingTitle || '').trim() || sessionTitle(),
        date: new Date(session.startedAt).toLocaleDateString('en-CA'), // local day, not UTC
        transcript: els.transcript.value,
        // the minutes written by the Java backend's AI analysis
        formalMinutes: session.formalMinutes || '',
        // The attendee list travels with the meeting so the archive keeps
        // who was present.
        participants,
        // Field names match the Java API contract: department / taskType /
        // deadlineDays / notes (previously department values went through but
        // the type + deadline were sent under different keys and lost).
        tasks: tasks.map(t => ({
          title: t.title,
          department: t.department,
          taskType: TYPE_TO_API[t.type] || 'ROUTINE',
          deadlineDays: t.dueDate ? daysUntil(t.dueDate) : t.deadlineDays,
          dueDate: t.dueDate || '',
          assignee: t.assignee || '',
          notes: t.notes || '',
        })),
      }),
    });
    const data = await res.json().catch(() => ({}));
    if (!res.ok) {
      // show the Java exception name + message (e.g. UnauthorizedActionException)
      throw new Error(`${data.exception || 'Error'}: ${data.message || res.status}`);
    }
    data.committedTasks = data.committedTasks ?? tasks.length;
    if (session.id === currentDraft) {
      await discardCapture().catch(() => {});
      if (panelUser?.username === owner && panelUser?.workspace?.id === workspace) {
        document.getElementById('transcriptTitle').focus();
        showToastPanel(tt('toast.saved', { n: data.committedTasks ?? tasks.length, workspace: workspaceName(panelUser.workspace) }), {
          label: tt('act.openDashboard'),
          run: () => chrome.tabs.create({ url: API_BASE + '/dashboard.html?ws=' + encodeURIComponent(workspace) }),
        });
      }
    }
    // Tell any already-open localhost tab that tasks landed on the board —
    // the dashboard reloads itself and shows a success banner. sessionStorage
    // on the website cannot be written cross-origin, so the banner state is
    // carried in the message instead.
    try {
      const tabs = await chrome.tabs.query({ url: API_BASE + '/*' });
      for (const tab of tabs) {
        chrome.tabs.sendMessage(tab.id, {
          type: 'EXTENSION_COMMITTED',
          owner,
          workspace,
          committedTasks: data.committedTasks || 0,
          meetingId: data.meetingId || '',
        }).catch(() => { /* tab not listening — it refreshes on focus */ });
      }
    } catch { /* tabs API unavailable — dashboard still refreshes on focus */ }
  } catch (err) {
    if (session.id !== currentDraft) return;
    // network failure -> generic hint; otherwise the Java exception text as-is
    const message = err.message === "Failed to fetch" ? tt("err.commitFailed") : err.message;
    els.commitBtn.disabled = false;
    els.commitBtn.textContent = tt('act.commit');
    els.commitError.textContent = message;
    els.commitError.classList.remove('sp-error--hidden');
  } finally {
    if (committingDraft === currentDraft) committingDraft = null;
  }
});

/* ---------- Small inline toast for the panel ---------- */
function showToastPanel(message, action) {
  const existing = document.querySelector('.sp-toast');
  if (existing) existing.remove();
  const toast = document.createElement('div');
  toast.className = 'sp-toast';
  toast.setAttribute('role', 'status');
  toast.textContent = message;
  if (action) {
    const button = document.createElement('button');
    button.type = 'button';
    button.className = 'sp-toast__action';
    button.textContent = action.label;
    button.addEventListener('click', () => { toast.remove(); action.run(); });
    toast.appendChild(button);
  }
  document.body.appendChild(toast);
  setTimeout(() => toast.remove(), action ? 9000 : 5000);
}

/* ---------- Clear transcript (starts a fresh capture session) ---------- */
els.clearBtn.addEventListener('click', async () => {
  if (!window.confirm(tt('clear.confirm'))) return;
  await discardCapture().catch(() => {});
  showMicStatus(tt('st.newSession'), 'live');
});

/* ---------- Send to Web App ----------
 * Await storage before opening the web app so the handoff is ready on page load. */
async function stageHandoff(openReview) {
  if (!draftScope() || !panelUser.workspace.canManage || !els.transcript.value.trim()) return null;
  session.participants = participants;
  session.speakingIdx = speakingIdx;
  saveSession();
  const id = session.id;
  await chrome.storage.local.set({
    [HANDOFF_KEY]: {
      id, owner: panelUser.username, workspace: panelUser.workspace.id,
      transcript: els.transcript.value, at: Date.now(), participants,
      title: sessionTitle(), openReview,
    },
  });
  return id;
}

function sessionTitle() {
  if (session.startedAt) {
    return 'Side Panel Capture ' + new Date(session.startedAt)
      .toLocaleString('en-CA', { dateStyle: 'medium', timeStyle: 'short' });
  }
  return 'Side Panel Capture ' + new Date().toLocaleString('en-CA', { dateStyle: 'medium', timeStyle: 'short' });
}

for (const link of [els.webReviewLink]) {
  link.addEventListener('click', async event => {
    event.preventDefault();
    const id = await stageHandoff(link === els.webReviewLink).catch(() => null);
    if (!id) {
      showToastPanel(tt('ui.handoffError'));
      return;
    }
    const params = new URLSearchParams({ companion: 'capture', fromExtension: id });
    await chrome.tabs.create({ url: API_BASE + '/index.html?' + params })
      .catch(() => showToastPanel(tt('ui.handoffError')));
  });
}
