/* MinitAI Meeting Companion — side panel logic */

const API_BASE = 'http://localhost:8090';
// Live department display names — refreshed from the Java backend so
// user-renamed departments appear in the panel's task dropdowns too.
// Falls back to the canonical four when the server is unreachable.
const DEPTS = {
  list: ['Marketing', 'Finance', 'Engineering', 'Operations'],
  refresh() {
    fetch(`${API_BASE}/api/departments`)
      .then(res => res.ok ? res.json() : null)
      .then(data => {
        if (data && Array.isArray(data.departments) && data.departments.length) {
          this.list = data.departments.map(d => d.name || d.routingKey);
        }
      })
      .catch(() => { /* keep cached/defaults */ });
  },
  includes(name) { return this.list.includes(name); },
};
const TYPES = ['UrgentTask', 'RoutineTask', 'ClientDeliverable'];
// Panel row value → backend taskType enum.
const TYPE_TO_API = { UrgentTask: 'URGENT', ClientDeliverable: 'CLIENT', RoutineTask: 'ROUTINE' };

/* ============================================================
   UI language switch (English ⇄ Bahasa Malaysia ⇄ 中文)
   ============================================================ */
const SP_I18N = {
  en: {
    'login.title': 'Sign in to MinitAI',
    'login.user': 'Email or Username',
    'login.pass': 'Password',
    'login.submit': 'Sign In',
    'login.submitting': 'Signing in…',
    'login.logout': 'Log out',
    'capture.privacy': 'Live audio goes to ILMU for transcription. When ILMU is configured, Analyze sends the transcript and participant names for drafting. Drafts stay in this companion and expire after 24 hours.',
    'cap.workspace': 'Destination workspace',
    'cap.owner': 'Owner',
    'cap.unassigned': 'No owner',
    'cap.dueDate': 'Due date',
    'cap.reviewOwner': 'Confirm the owner.',
    'cap.reviewDate': 'Confirm the due date.',
    'cap.evidence': 'Transcript line {n}',
    'login.hint': 'Same account as the web app, tasks you commit here land on your board.',
    'login.err.failed': 'Sign-in failed, is the MinitAI Java server running on localhost:8090?',
    'login.err.invalid': 'Invalid username or password.',
    'login.err.empty': 'Enter a username and password.',
    'login.toast.welcome': 'Welcome back, {name}! You are signed in on the extension and the web app.',
    'login.toast.bye': 'Signed out. The transcript captured in this panel is kept.',
    'cap.title': 'Live Transcription',
    'cap.record': 'Record Mic → ILMU ASR',
    'cap.stop': 'Stop Mic Capture',
    'cap.lang': 'Language',
    'cap.participants': 'Participants',
    'cap.participantsPh': 'e.g. Ahmad Fariz, Nurul Aina',
    'cap.allVoices': 'All participants, also capture meeting audio (share the meeting tab when Chrome asks, with "Share tab audio" ON)',
    'cap.sync': 'Sync live captions',
    'cap.allVoicesTitle': 'Capture all participants',
    'cap.allVoicesDesc': 'Also records the meeting tab’s audio. When Chrome asks, pick the meeting tab with "Share tab audio" on.',
    'det.found': '{platform} detected',
    'det.foundSub': 'Ready to record. Press Record below, or turn on caption sync to keep each speaker’s name.',
    'det.reading': 'Recording captions from {platform}',
    'det.readingSub': 'Each line arrives with the name of the person speaking.',
    'det.none': 'No meeting app in this tab',
    'det.noneSub': 'Open Teams, Google Meet or Zoom in this tab, or just record with the mic.',
    'cap.syncing': 'Syncing captions already shown in the meeting tab…',
    'cap.hint': 'Mic recording works anywhere, no captions needed. Caption sync is optional: it reads the captions already shown in Teams, Google Meet or Zoom, with the name of each speaker.',
    'cap.chars': 'characters',
    'cap.speaking': 'Now speaking (click to switch):',
    'cap.autoSpeaker.on': 'Auto-identify speakers: ON',
    'cap.autoSpeaker.off': 'Auto-identify speakers: OFF',
    'cap.autoSpeaker.hint': 'Voice-based switching + name detection, chips always win.',
    'act.analyze': '✦ Analyze with ILMU AI',
    'act.analyzing': 'Analyzing with ILMU AI…',
    'act.analyzeLive': '✦ Analyze with ILMU AI (LIVE)',
    'act.analyzeOffline': '✦ Analyze with ILMU AI (offline)',
    'act.tasks': 'AI-Recommended Tasks',
    'act.notesPh': 'How should this task be done? Add notes for the team…',
    'act.commit': '✓ Commit to Dashboard',
    'act.committing': 'Committing…',
    'act.committed': '✓ Committed to Dashboard',
    'act.send': 'Send Transcript to Web App & Open ↗',
    'act.open': 'Open Full Kanban Dashboard ↗',
    'act.noTasks': 'No tasks detected. Edit the transcript and re-analyze.',
    'clear.btn': '🗑 Clear Transcript (start new session)',
    'clear.confirm': 'Clear the captured transcript and start a new session?',
    'err.emptyTranscript': 'Capture or paste a transcript before running ILMU AI analysis.',
    'err.nothing': 'Nothing to commit, run ILMU AI analysis first.',
    'err.commitFailed': 'Commit failed, is the MinitAI Java server running on localhost:8090?',
    'err.serverDown': 'Could not reach the MinitAI Java server on localhost:8090.',
    'err.capacity': 'DepartmentCapacityExceededException: that department is full (max 5 tasks). Pick another department for one of the tasks.',
    'toast.committed': 'Committed to the dashboard, open localhost:8090 to see the tasks on the board.',
    'toast.autoPax': 'Participants added automatically: {names}. Click a speaker chip while recording to label who is talking.',
    'toast.autoSpeaker.on': 'Auto speaker identification ON, labels switch by voice and name cues (per-session, never stored).',
    'toast.autoSpeaker.off': 'Auto speaker identification OFF, click the chips to label speakers manually.',
    'mic.ready': 'Mic ready, press Record Mic to transcribe the meeting with ILMU ASR.',
    'mic.blocked': "Microphone is blocked. Click the tune (site settings) icon in Chrome's address bar → Microphone → Allow, then reopen this panel.",
    'mic.blockedRetry': "Microphone is blocked for this extension. Click the site-settings (tune) icon in Chrome's address bar → Microphone → Allow, then press Record again.",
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
    'login.title': 'Log masuk ke MinitAI',
    'login.user': 'E-mel atau Nama Pengguna',
    'login.pass': 'Kata Laluan',
    'login.submit': 'Log Masuk',
    'login.submitting': 'Sedang log masuk…',
    'login.logout': 'Log keluar',
    'capture.privacy': 'Audio langsung dihantar ke ILMU untuk transkripsi. Jika ILMU dikonfigurasi, Analisis menghantar transkrip dan nama peserta untuk menyediakan draf. Draf disimpan dalam pelayar ini selama 24 jam.',
    'cap.workspace': 'Ruang kerja destinasi',
    'cap.owner': 'Pemilik',
    'cap.unassigned': 'Tiada pemilik',
    'cap.dueDate': 'Tarikh akhir',
    'cap.reviewOwner': 'Sahkan pemilik tugasan.',
    'cap.reviewDate': 'Sahkan tarikh akhir.',
    'cap.evidence': 'Baris transkrip {n}',
    'login.hint': 'Akaun yang sama dengan aplikasi web, tugas yang dikomit di sini masuk ke papan anda.',
    'login.err.failed': 'Log masuk gagal, adakah pelayan Java MinitAI berjalan di localhost:8090?',
    'login.err.invalid': 'Nama pengguna atau kata laluan tidak sah.',
    'login.err.empty': 'Masukkan nama pengguna dan kata laluan.',
    'login.toast.welcome': 'Selamat kembali, {name}! Anda telah log masuk di ekstensi dan aplikasi web.',
    'login.toast.bye': 'Telah log keluar. Transkrip yang dirakam dalam panel ini dikekalkan.',
    'cap.title': 'Transkripsi Langsung',
    'cap.record': 'Rakam Mic → ILMU ASR',
    'cap.stop': 'Hentikan Rakaman Mic',
    'cap.lang': 'Bahasa',
    'cap.participants': 'Peserta',
    'cap.participantsPh': 'cth. Ahmad Fariz, Nurul Aina',
    'cap.allVoices': 'Semua peserta, rakam juga audio mesyuarat (kongsi tab mesyuarat apabila Chrome bertanya, dengan "Kongsi Audio Tab" AKTIF)',
    'cap.sync': 'Segerak sarikata langsung',
    'cap.allVoicesTitle': 'Rakam semua peserta',
    'cap.allVoicesDesc': 'Turut merakam audio tab mesyuarat. Apabila Chrome bertanya, pilih tab mesyuarat dengan "Kongsi audio tab" dihidupkan.',
    'det.found': '{platform} dikesan',
    'det.foundSub': 'Sedia untuk merakam. Tekan Rakam di bawah, atau hidupkan segerak sarikata untuk mengekalkan nama setiap penutur.',
    'det.reading': 'Merakam sarikata daripada {platform}',
    'det.readingSub': 'Setiap baris disertakan nama orang yang bercakap.',
    'det.none': 'Tiada aplikasi mesyuarat dalam tab ini',
    'det.noneSub': 'Buka Teams, Google Meet atau Zoom dalam tab ini, atau rakam sahaja dengan mic.',
    'cap.syncing': 'Menyegerakkan sarikata yang dipaparkan dalam tab mesyuarat…',
    'cap.hint': 'Rakaman mic berfungsi di mana-mana, tiada sarikata diperlukan. Penyegerakan sarikata adalah pilihan: ia membaca sarikata yang sudah dipaparkan dalam Teams, Google Meet atau Zoom, bersama nama setiap penutur.',
    'cap.chars': 'aksara',
    'cap.speaking': 'Sedang bercakap (klik untuk bertukar):',
    'cap.autoSpeaker.on': 'Pengecaman pembicara automatik: AKTIF',
    'cap.autoSpeaker.off': 'Pengecaman pembicara automatik: MATI',
    'cap.autoSpeaker.hint': 'Penukaran berasaskan suara + pengesanan nama, cip sentiasa diutamakan.',
    'act.analyze': '✦ Analisis dengan ILMU AI',
    'act.analyzing': 'Menganalisis dengan ILMU AI…',
    'act.analyzeLive': '✦ Analisis dengan ILMU AI (LANGSUNG)',
    'act.analyzeOffline': '✦ Analisis dengan ILMU AI (luar talian)',
    'act.tasks': 'Tugas Disyorkan AI',
    'act.notesPh': 'Bagaimana tugas ini perlu dilaksanakan? Tambah nota untuk pasukan…',
    'act.commit': '✓ Komit ke Papan Pemuka',
    'act.committing': 'Sedang komit…',
    'act.committed': '✓ Dikomit ke Papan Pemuka',
    'act.send': 'Hantar Transkrip ke Aplikasi Web & Buka ↗',
    'act.open': 'Buka Papan Pemuka Kanban Penuh ↗',
    'act.noTasks': 'Tiada tugas dikesan. Sunting transkrip dan analisis semula.',
    'clear.btn': '🗑 Kosongkan Transkrip (mula sesi baharu)',
    'clear.confirm': 'Kosongkan transkrip yang dirakam dan mulakan sesi baharu?',
    'err.emptyTranscript': 'Rakam atau tampal transkrip sebelum menjalankan analisis ILMU AI.',
    'err.nothing': 'Tiada apa-apa untuk dikomit, jalankan analisis ILMU AI dahulu.',
    'err.commitFailed': 'Komit gagal, adakah pelayan Java MinitAI berjalan di localhost:8090?',
    'err.serverDown': 'Tidak dapat menghubungi pelayan Java MinitAI di localhost:8090.',
    'err.capacity': 'DepartmentCapacityExceededException: jabatan tersebut penuh (maks 5 tugas). Pilih jabatan lain untuk salah satu tugas.',
    'toast.committed': 'Dikomit ke papan pemuka, buka localhost:8090 untuk melihat tugas di papan.',
    'toast.autoPax': 'Peserta ditambah secara automatik: {names}. Klik cip pembicara semasa merakam untuk melabelkan siapa sedang bercakap.',
    'toast.autoSpeaker.on': 'Pengecaman pembicara automatik AKTIF, label bertukar mengikut suara dan isyarat nama (sesi-sahaja, tidak disimpan).',
    'toast.autoSpeaker.off': 'Pengecaman pembicara automatik MATI, klik cip untuk melabelkan pembicara secara manual.',
    'mic.ready': 'Mic sedia, tekan Rakam Mic untuk mentranskripsi mesyuarat dengan ILMU ASR.',
    'mic.blocked': 'Mikrofon disekat. Klik ikon tala (tetapan tapak) dalam bar alamat Chrome → Mikrofon → Benarkan, kemudian buka semula panel ini.',
    'mic.blockedRetry': 'Mikrofon disekat untuk ekstensi ini. Klik ikon tetapan tapak (tala) dalam bar alamat Chrome → Mikrofon → Benarkan, kemudian tekan Rakam semula.',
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
    "login.title": "登录 MinitAI",
    "login.user": "电邮或用户名",
    "login.pass": "密码",
    "login.submit": "登录",
    "login.submitting": "正在登录…",
    "login.logout": "登出",
    'capture.privacy': '实时音频会发送到 ILMU 进行转录。配置 ILMU 后，分析会发送转录文本和参会者姓名以生成草稿。草稿保存在此浏览器中，24 小时后过期。',
    'cap.workspace': '保存到工作区',
    'cap.owner': '负责人',
    'cap.unassigned': '未分配',
    'cap.dueDate': '截止日期',
    'cap.reviewOwner': '请确认负责人。',
    'cap.reviewDate': '请确认截止日期。',
    'cap.evidence': '转录第 {n} 行',
    "login.hint": "和网页应用同一个账号，在这里保存的任务会出现在你的看板上。",
    "login.err.failed": "登录失败，MinitAI Java 服务器在 localhost:8090 上运行吗？",
    "login.err.invalid": "用户名或密码错误。",
    "login.err.empty": "请输入用户名和密码。",
    "login.toast.welcome": "欢迎回来，{name}！你已在扩展和网页应用上登录。",
    "login.toast.bye": "已登出。这个侧边栏记录的会议内容会保留。",
    "cap.title": "实时转录",
    "cap.record": "录制麦克风 → ILMU ASR",
    "cap.stop": "停止麦克风录音",
    "cap.lang": "语言",
    "cap.participants": "参与者",
    "cap.participantsPh": "例如：Ahmad Fariz, Nurul Aina",
    "cap.allVoices": "所有参与者，同时记录会议声音（Chrome 询问时分享会议分页，并开启“分享分页音频”）",
    "cap.sync": "同步实时字幕",
    "cap.allVoicesTitle": "记录所有参与者",
    "cap.allVoicesDesc": "同时录下会议分页的声音。Chrome 询问时，选择会议分页并开启“分享分页音频”。",
    "det.found": "已检测到 {platform}",
    "det.foundSub": "可以开始记录。按下面的“录制”，或开启字幕同步来保留每位发言者的名字。",
    "det.reading": "正在记录 {platform} 的字幕",
    "det.readingSub": "每一行都会附上说话人的名字。",
    "det.none": "这个分页没有会议软件",
    "det.noneSub": "在这个分页打开 Teams、Google Meet 或 Zoom，或直接用麦克风录音。",
    "cap.syncing": "正在同步会议分页上已显示的字幕…",
    "cap.hint": "麦克风录音在任何地方都能用，不需要字幕。字幕同步是可选的：它读取 Teams、Google Meet 或 Zoom 已显示的字幕，并附上每位发言者的名字。",
    "cap.chars": "个字符",
    "cap.speaking": "正在说话（点击切换）：",
    "cap.autoSpeaker.on": "自动识别说话人：开",
    "cap.autoSpeaker.off": "自动识别说话人：关",
    "cap.autoSpeaker.hint": "根据声音切换并识别名字，名字标签永远优先。",
    "act.analyze": "✦ 用 ILMU AI 分析",
    "act.analyzing": "ILMU AI 正在分析…",
    "act.analyzeLive": "✦ 用 ILMU AI 分析（实时）",
    "act.analyzeOffline": "✦ 用 ILMU AI 分析（离线）",
    "act.tasks": "AI 建议的任务",
    "act.notesPh": "这项任务应该怎么做？给团队写下备注…",
    "act.commit": "✓ 保存到仪表板",
    "act.committing": "正在保存…",
    "act.committed": "✓ 已保存到仪表板",
    "act.send": "把会议记录发送到网页应用并打开 ↗",
    "act.open": "打开完整看板 ↗",
    "act.noTasks": "没有找到任务。修改会议记录后重新分析。",
    "clear.btn": "🗑 清除会议记录（开始新的一场）",
    "clear.confirm": "要清除已记录的内容并开始新的一场吗？",
    "err.emptyTranscript": "在进行 ILMU AI 分析前，请先记录或粘贴会议记录。",
    "err.nothing": "没有可保存的内容，请先进行 ILMU AI 分析。",
    "err.commitFailed": "保存失败，MinitAI Java 服务器在 localhost:8090 上运行吗？",
    "err.serverDown": "无法连接 localhost:8090 上的 MinitAI Java 服务器。",
    "err.capacity": "DepartmentCapacityExceededException：这个部门已满（最多 5 项任务）。请为其中一项任务选择其他部门。",
    "toast.committed": "已保存到仪表板，打开 localhost:8090 在看板上查看任务。",
    "toast.autoPax": "已自动加入参与者：{names}。录音时点击名字标签，标注谁在说话。",
    "toast.autoSpeaker.on": "已开启自动识别说话人，标签会根据声音和名字切换（只在这次使用，不会保存）。",
    "toast.autoSpeaker.off": "已关闭自动识别说话人，点击名字标签手动标注。",
    "mic.ready": "麦克风已就绪，按“录制麦克风”用 ILMU ASR 转录会议。",
    "mic.blocked": "麦克风被阻止。点击 Chrome 地址栏的网站设置图标 → 麦克风 → 允许，然后重新打开这个侧边栏。",
    "mic.blockedRetry": "这个扩展的麦克风被阻止。点击 Chrome 地址栏的网站设置图标 → 麦克风 → 允许，然后再按“录制”。",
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

function applyPanelLang() {
  document.documentElement.lang = panelLang === 'zh' ? 'zh-Hans' : panelLang;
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
    btn.classList.toggle('is-active', btn.getAttribute('data-sp-lang') === panelLang);
  });
  if (typeof els !== 'undefined' && els.micLabel) {
    els.micLabel.textContent = recording ? tt('cap.stop') : tt('cap.record');
  }
  if (typeof els !== 'undefined' && els.syncLabel && !els.syncToggle.checked) {
    els.syncLabel.textContent = tt('cap.sync');
  }
  if (typeof els !== 'undefined' && els.loginBtn) {
    els.loginBtn.textContent = els.loginBtn.disabled ? tt('login.submitting') : tt('login.submit');
  }
  if (typeof renderMeetingBanner === 'function') renderMeetingBanner();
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
    // Notify bits that translate themselves outside applyPanelLang
    // (the Clear Transcript button label).
    window.dispatchEvent(new CustomEvent('minitai:panellangchange', { detail: { lang: panelLang } }));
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
  pasteBtn: document.getElementById('pasteBtn'),
  analyzeBtn: document.getElementById('analyzeBtn'),
  resultsCard: document.getElementById('resultsCard'),
  taskList: document.getElementById('taskList'),
  taskCount: document.getElementById('taskCount'),
  commitBtn: document.getElementById('commitBtn'),
  commitError: document.getElementById('commitError'),
  participantsInput: document.getElementById('participantsInput'),
  speakerChips: document.getElementById('speakerChips'),
  loginCard: document.getElementById('loginCard'),
  loginUsername: document.getElementById('loginUsername'),
  loginPassword: document.getElementById('loginPassword'),
  loginBtn: document.getElementById('loginBtn'),
  loginError: document.getElementById('loginError'),
  userChip: document.getElementById('userChip'),
  userAvatar: document.getElementById('userAvatar'),
  userName: document.getElementById('userName'),
  userRole: document.getElementById('userRole'),
  logoutBtn: document.getElementById('logoutBtn'),
};

/* ---------- Extension login (shares users.txt with the web app) ----------
 * POST /api/login authenticates against the same users.txt the website
 * uses, so one account works in both places. The core session (username,
 * full name, role) is kept in chrome.storage.local and pushed INTO the
 * website's localStorage.minitai.user by the handoff bridge (the panel's
 * chrome-extension:// origin cannot touch the localhost origin directly).
 * When the panel opens, a fresh website session (sign-in or sign-out)
 * registered in storage is pulled INTO the extension, keeping both sides
 * in step. */
const USER_KEY = 'minitai.panelUser';
let sessionSyncedAt = 0; // timestamp of the newest login/logout across both surfaces

function showLoginError(message) {
  if (!els.loginError) return;
  els.loginError.textContent = message;
  els.loginError.classList.remove('sp-error--hidden');
}

function hideLoginError() {
  if (els.loginError) els.loginError.classList.add('sp-error--hidden');
}

function renderUser() {
  const signedIn = !!panelUser;
  if (els.loginCard) els.loginCard.classList.toggle('sp-card--hidden', signedIn);
  if (els.userChip) els.userChip.hidden = !signedIn;
  if (signedIn) {
    const initials = String(panelUser.name || panelUser.username || '?')
      .split(' ').map(p => p[0]).filter(Boolean).slice(0, 2).join('').toUpperCase();
    els.userAvatar.textContent = initials || '?';
    els.userName.textContent = panelUser.name || panelUser.username;
    els.userRole.textContent = panelUser.workspace?.name || panelUser.role || '';
  }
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
  if (previous && draftScope(previous) !== draftScope(panelUser)) {
    resetCapture();
    if (!preserveDrafts && previous.username !== panelUser?.username) clearPanelAccount(previous.username).catch(() => {});
  }
  renderUser();
  if (draftScope(previous) !== draftScope(panelUser)) panelPeople = [];
  if (panelUser) {
    DEPTS.refresh();
    refreshPeople();
    if (draftScope(previous) !== draftScope(panelUser)) restoreSession();
    if (previous?.sessionToken !== panelUser.sessionToken) loadPanelWorkspaces();
  } else {
    document.getElementById('workspaceField').hidden = true;
  }
  if (persist) savePanelUser(preserveDrafts);
}

let panelUser = null;
let panelPeople = [];
let panelWorkspaces = [];

async function loadPanelWorkspaces() {
  const token = panelUser?.sessionToken;
  if (!token) return;
  try {
    const response = await fetch(API_BASE + '/api/workspaces');
    if (!response.ok || token !== panelUser?.sessionToken) return;
    const data = await response.json();
    if (token !== panelUser?.sessionToken) return;
    panelWorkspaces = data.workspaces.filter(ws => ws.canManage);
    const select = document.getElementById('workspaceSelect');
    const selected = panelWorkspaces.find(ws => ws.id === panelUser.workspace?.id) || panelWorkspaces[0];
    if (!selected) {
      document.getElementById('workspaceField').hidden = true;
      return;
    }
    select.replaceChildren(...panelWorkspaces.map(ws => new Option(ws.name, ws.id)));
    select.value = selected.id;
    document.getElementById('workspaceField').hidden = false;
    if (selected.id !== panelUser.workspace?.id) setPanelUser({ ...panelUser, workspace: selected }, { persist: false });
  } catch { /* Keep the sign-in response's destination if the list cannot be loaded. */ }
}

document.getElementById('workspaceSelect').addEventListener('change', event => {
  const selected = panelWorkspaces.find(ws => ws.id === event.target.value);
  if (panelUser && selected) setPanelUser({ ...panelUser, workspace: selected }, { persist: false });
});

async function refreshPeople() {
  const key = draftScope();
  if (!key) return;
  try {
    const response = await fetch(API_BASE + '/api/people');
    if (!response.ok) return;
    const data = await response.json();
    if (draftScope() !== key) return;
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

els.loginBtn?.addEventListener('click', async () => {
  const username = els.loginUsername.value.trim();
  const password = els.loginPassword.value;
  hideLoginError();
  if (!username || !password) {
    showLoginError(tt('login.err.empty'));
    return;
  }
  els.loginBtn.disabled = true;
  els.loginBtn.textContent = tt('login.submitting');
  try {
    const res = await fetch(`${API_BASE}/api/login`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ username, password }),
    });
    const data = await res.json().catch(() => ({}));
    if (!res.ok) {
      showLoginError(res.status === 400 ? tt('login.err.invalid') : `${tt('login.err.failed')} (HTTP ${res.status})`);
      return;
    }
    setPanelUser({
      username: data.username || username,
      sessionToken: data.sessionToken,
      workspace: data.workspace,
      canCreateTeams: !!data.canCreateTeams,
      name: data.fullName || data.username || username,
      role: data.role || '',
      profilePhoto: data.profilePhoto || '',
    });
    showToastPanel(tt('login.toast.welcome', { name: panelUser.name }));
  } catch {
    showLoginError(tt('login.err.failed'));
  } finally {
    els.loginBtn.disabled = false;
    els.loginBtn.textContent = tt('login.submit');
  }
});

els.loginPassword?.addEventListener('keydown', (e) => {
  if (e.key === 'Enter') els.loginBtn.click();
});

els.logoutBtn?.addEventListener('click', async () => {
  try {
    await fetch(API_BASE + '/api/logout', { method: 'POST', signal: AbortSignal.timeout(5000) });
  } catch {
    showToastPanel(tt('err.serverDown'), 'error');
    return;
  }
  setPanelUser(null);
  showToastPanel(tt('login.toast.bye'));
});

// Restore the last panel session on open, then check whether the website
// logged in/out more recently and mirror that into the extension.
(async () => {
  try {
    const store = await chrome.storage.local.get([USER_KEY, 'minitai.extensionUser']);
    const web = store['minitai.extensionUser'];
    if (web && typeof web.at === 'number') {
      sessionSyncedAt = web.at;
      setPanelUser(web.user, { persist: false });
    } else if (store[USER_KEY]) {
      setPanelUser(store[USER_KEY], { persist: false });
    }
    renderUser();
  } catch { /* storage unavailable — stay signed out */ }
})();

// A tab on the website just signed in or out — handoff.js posts it here via
// the background worker. Newest session wins so both surfaces agree.
chrome.runtime.onMessage.addListener((message) => {
  if (message?.type === 'WEB_SESSION_RELAY') {
    const at = message.at || 0;
    if (at >= (sessionSyncedAt || 0)) {
      sessionSyncedAt = at;
      setPanelUser(message.user, { persist: false, preserveDrafts: !!message.preserveDrafts });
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
  const changed = speakingIdx !== i;
  speakingIdx = speakingIdx === i ? -1 : i;
  renderSpeakerChips();
  persistPanelState();
  // A different speaker was picked — end the current transcript line so
  // the next chunk starts a fresh, correctly-labelled one.
  if (changed && recording) {
    const trimmed = els.transcript.value.replace(/[ \t]+$/, '');
    if (trimmed && !trimmed.endsWith('\n')) {
      els.transcript.value = trimmed + '\n';
      updateCount();
    }
  }
}

function currentSpeakerPrefix() {
  if (speakingIdx >= 0 && participants[speakingIdx]) return participants[speakingIdx] + ': ';
  return '';
}

/* ---------- Speaker auto-identification (permission-based) ----------
 * Automatic switching runs only after the user opts in via the
 * "Auto-identify speakers" button. Manual chip clicks always win.
 * Decides per chunk: (1) VOICE PRINT — the chunk's mean pitch
 * (autocorrelation-based) is matched against each participant's rolling
 * pitch profile (EMA-updated, per-session, never stored); (2) NAME
 * DETECTION — chunk text starting with a participant name ("Saya Ahmad
 * Fariz…", already server-snapped to the exact spelling) switches to
 * that person. Profiles reset when the participant list changes. */
let autoSpeaker = false;
const AUTO_SPEAKER_KEY = 'minitai.autoSpeaker';

function renderAutoSpeakerUi() {
  const bar = document.getElementById('paxModeBar');
  const btn = document.getElementById('autoSpeakerBtn');
  const label = document.getElementById('autoSpeakerLabel');
  if (!bar || !btn || !label) return;
  btn.classList.toggle('is-on', autoSpeaker);
  label.textContent = tt(autoSpeaker ? 'cap.autoSpeaker.on' : 'cap.autoSpeaker.off');
  bar.style.display = participants.length ? 'flex' : 'none';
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
    autoSpeaker = store[AUTO_SPEAKER_KEY] === '1';
    renderAutoSpeakerUi();
  }).catch(() => {});
})();

// Pitch profiles: speakingIdx → {mean}. Per-session only.
let voiceProfiles = {};
let candidateSamples = 0;
const CANDIDATE_CONFIRM = 30;  // ~0.35s of voiced frames confirms a switch
const PROFILE_TOLERANCE = 45;  // Hz band around a profile's mean

function resetVoiceProfiles() {
  voiceProfiles = {};
  candidateSamples = 0;
}

/* Mean pitch (Hz) of a PCM chunk: short-lag autocorrelation over 40ms
 * voiced frames, compared on a MEAN-REMOVED copy of each frame (a raw
 * strongly-DC signal never passes the periodicity gate); 0 when no
 * periodic energy was found. */
function estimatePitch(samples, sampleRate) {
  const frame = Math.floor(sampleRate * 0.04);
  if (frame < 160 || samples.length < frame) return 0;
  const step = Math.floor(frame / 2);
  const work = new Float32Array(frame);
  let sum = 0;
  let voiced = 0;
  for (let off = 0; off + frame <= samples.length; off += step) {
    let energy = 0;
    let mean = 0;
    for (let i = 0; i < frame; i++) {
      const v = samples[off + i];
      mean += v;
      energy += v * v;
    }
    if (energy / frame < 1e-5) continue;
    mean /= frame;
    let norm = 0;
    for (let i = 0; i < frame; i++) {
      work[i] = samples[off + i] - mean;
      norm += work[i] * work[i];
    }
    if (norm < 1e-6) continue;
    const minLag = Math.floor(sampleRate / 500);
    const maxLag = Math.floor(sampleRate / 80);
    let bestLag = -1;
    let bestVal = 0;
    for (let lag = minLag; lag <= maxLag && off + frame + lag <= samples.length; lag++) {
      let corr = 0;
      for (let i = 0; i < frame; i++) corr += work[i] * samples[off + lag + i];
      const score = corr / norm;
      if (score > bestVal) { bestVal = score; bestLag = lag; }
    }
    // Octave correction: autocorrelation also peaks at 2× the true period;
    // when the half-lag scores almost as high, the shorter lag is the period.
    if (bestLag > 0) {
      const halfLag = Math.round(bestLag / 2);
      if (halfLag >= minLag) {
        let corr = 0;
        for (let i = 0; i < frame; i++) corr += work[i] * samples[off + halfLag + i];
        const halfScore = corr / norm;
        if (halfScore > bestVal * 0.9) bestLag = halfLag;
      }
    }
    if (bestLag > 0 && bestVal > 0.30) {
      sum += sampleRate / bestLag;
      voiced++;
    }
  }
  return voiced >= 6 ? sum / voiced : 0;
}

/* Applies a chunk's pitch to the profiles; switches the label when the
 * voice matches a different participant or a genuinely new voice appears. */
function updateSpeakerFromVoice(pitchHz) {
  if (!autoSpeaker || !pitchHz || participants.length < 2) return -1;
  const current = speakingIdx >= 0 && participants[speakingIdx] ? voiceProfiles[speakingIdx] : null;
  if (current) {
    if (Math.abs(pitchHz - current.mean) <= PROFILE_TOLERANCE) {
      current.mean = current.mean * 0.85 + pitchHz * 0.15;
      candidateSamples = 0;
      return -1;
    }
    const matched = matchProfile(pitchHz);
    if (matched >= 0) {
      if (matched !== speakingIdx) switchSpeakerTo(matched);
      candidateSamples = 0;
      return matched;
    }
    // Out of every band: gather evidence before switching (intonation
    // spikes happen mid-sentence).
    candidateSamples++;
    if (candidateSamples >= CANDIDATE_CONFIRM) {
      const nextFree = firstUnprofiled();
      if (nextFree >= 0) switchSpeakerTo(nextFree);
      candidateSamples = 0;
      return nextFree;
    }
    return -1;
  }
  if (speakingIdx >= 0 && participants[speakingIdx]) {
    voiceProfiles[speakingIdx] = { mean: pitchHz };
    return -1;
  }
  const nextFree = firstUnprofiled();
  if (nextFree >= 0) switchSpeakerTo(nextFree);
  return nextFree;
}

function matchProfile(pitchHz) {
  let best = -1;
  let bestDist = Infinity;
  for (const key in voiceProfiles) {
    const idx = parseInt(key, 10);
    if (!participants[idx]) continue;
    const dist = Math.abs(pitchHz - voiceProfiles[key].mean);
    if (dist <= PROFILE_TOLERANCE && dist < bestDist) { best = idx; bestDist = dist; }
  }
  return best;
}

function firstUnprofiled() {
  for (let i = 0; i < participants.length; i++) {
    if (!voiceProfiles[i]) return i;
  }
  return -1;
}

/* Name self-identification in the chunk text ("Saya Ahmad Fariz…"). */
function updateSpeakerFromText(text) {
  if (!autoSpeaker || !text || participants.length < 2) return -1;
  const clean = String(text).trim().replace(/^[^A-Za-z]+/, '');
  const lower = clean.toLowerCase();
  for (let i = 0; i < participants.length; i++) {
    const first = participants[i].toLowerCase().split(' ')[0];
    if (!first || first.length < 3) continue;
    const re = new RegExp(`^(saya\\s+|ini\\s+|i'?m\\s+|nama saya\\s+)?${first.replace(/[.*+?^${}()|[\]\\]/g, '\\$&')}(\\s|,|$)`, 'i');
    if (re.test(lower) && i !== speakingIdx) {
      switchSpeakerTo(i);
      return i;
    }
  }
  return -1;
}

/* Switch with the same line-break semantics as a manual chip click. */
function switchSpeakerTo(i) {
  if (i < 0 || i >= participants.length || i === speakingIdx) return;
  setSpeaking(i);
}

function persistPanelState() {
  session.participants = participants;
  session.speakingIdx = speakingIdx;
  saveSession();
}

els.participantsInput.addEventListener('input', () => {
  const before = participants.join('|');
  participants = parseParticipants(els.participantsInput.value);
  if (speakingIdx >= participants.length) speakingIdx = participants.length ? 0 : -1;
  // A changed attendee list invalidates the per-session voice prints.
  if (participants.join('|') !== before) resetVoiceProfiles();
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
    if (!saved || draftScope() !== key || els.transcript.value) return;
    if (Date.now() - saved.at >= DRAFT_MAX_AGE) {
      await chrome.storage.local.remove(key);
      return;
    }
    session = saved;
    els.transcript.value = saved.transcript || '';
    transcribedWords = saved.words || 0;
    els.charCount.textContent = els.transcript.value.length;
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
  window.__minitaiRecognition?.abort();
  stopRecorderOnly();
  els.micBtn.classList.remove('is-recording');
  els.micLabel.textContent = tt('cap.record');
  session = newCapture();
  tasks = [];
  transcribedWords = 0;
  participants = [];
  speakingIdx = -1;
  els.transcript.value = '';
  els.participantsInput.value = '';
  els.charCount.textContent = '0';
  els.commitBtn.disabled = false;
  els.commitBtn.textContent = tt('act.commit');
  els.resultsCard.classList.add('sp-card--hidden');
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
  saveSession();
}
/* Each transcribed chunk lands on its OWN line, prefixed with the current
 * speaker ("Name:") — the running transcript reads as a clean
 * speaker-by-speaker log instead of one giant paragraph. */
/* Adds a speaker named by the meeting's captions to the participant list (max 12). */
function addCaptionSpeaker(name) {
  if (participants.some(p => p.toLowerCase() === name.toLowerCase()) || participants.length >= 12) return;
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

function appendTranscript(text) {
  if (!text) return;
  const line = currentSpeakerPrefix() + text.trim();
  const current = els.transcript.value.replace(/\s+$/, '');
  els.transcript.value = current ? current + '\n' + line : line;
  updateCount();
}
els.transcript.addEventListener('input', updateCount);
updateCount();

/* ---------- ILMU ASR engine probe ---------- */
let asrLive = null;
let asrFailures = 0; // consecutive rejected chunks → switch to Web Speech

(async () => {
  try {
    const res = await fetch(`${API_BASE}/api/asr/status`);
    const data = await res.json();
    asrLive = res.ok && typeof data.live === 'boolean' ? data.live : null;
    if (els.engineStatus) {
      els.engineStatus.innerHTML = asrLive
        ? '<span class="sp-dot sp-dot--live"></span> ILMU ASR v4.2 + LLM Live'
        : '<span class="sp-dot sp-dot--warn"></span> ILMU ASR offline, type or paste the transcript';
    }
  } catch { /* The recorder can still try the backend when started. */ }
})();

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

/* ---------- Mic permission pre-flight ----------
 * Chrome ties getUserMedia permission to the extension's own origin, so the
 * panel asks for it as soon as it opens. Once granted the choice persists
 * and Record works immediately for every later meeting. */
let micPermissionGranted = false;
(async () => {
  if (!navigator.mediaDevices?.getUserMedia) return;
  try {
    const stream = await navigator.mediaDevices.getUserMedia({ audio: true });
    stream.getTracks().forEach((t) => t.stop()); // probe only — release immediately
    micPermissionGranted = true;
    showMicStatus(tt('mic.ready'), 'live');
  } catch {
    showMicStatus(tt('mic.blocked'), 'off');
  }
})();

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
      if (recording) showMicStatus(tt('st.transcribing', { n }), 'transcribing');
    },
    (text, pitch) => {
      if (draftId !== session.id) return;
      if (text) {
        updateSpeakerFromVoice(pitch);
        updateSpeakerFromText(text);
        transcribedWords += text.split(/\s+/).length;
        appendTranscript(text);
      }
      if (recording) {
        showMicStatus(tt(text ? 'st.rec' : 'st.recWait', { src: sourceLabel(), n: transcribedWords }), 'live');
      }
    },
    (n, err) => showMicStatus(tt('st.chunkFail', { n, err: err.message }), 'warn')
  );
}

els.micBtn.addEventListener('click', async () => {
  if (!panelUser) { els.loginUsername.focus(); return; }
  if (recording) {
    stopMicCapture();
    return;
  }
  if (els.micBtn.disabled) return;
  if (asrLive === false || !navigator.mediaDevices?.getUserMedia) {
    startWebSpeechCapture();
    return;
  }
  els.micBtn.disabled = true;
  try {
    await startIlmuWavCapture();
  } catch (err) {
    stopRecorderOnly();
    asrQueue = null;
    const reason = `${err?.name || ''} ${err?.message || ''}`;
    if (/NotAllowed|Permission|denied|dismissed/i.test(reason)) {
      showMicStatus(tt('mic.blockedRetry'), 'off');
      return;
    }
    startWebSpeechCapture();
  } finally {
    els.micBtn.disabled = false;
  }
});

let silenceWatchdog = null;

async function startIlmuWavCapture() {
  meetingAudioEnded = false;
  mediaStream = await navigator.mediaDevices.getUserMedia({
    // echoCancellation / noiseSuppression stay OFF on purpose: they strip
    // the meeting audio coming out of the speakers, which is exactly the
    // remote participants' speech we want transcribed alongside the local
    // voice. (With headphones, remote audio never reaches the mic — that
    // is what the all-participants tab-share capture below is for.)
    audio: { echoCancellation: false, noiseSuppression: false, autoGainControl: true },
  });

  // "All participants": capture the meeting tab’s audio (remote speakers)
  // with getDisplayMedia and mix it with the mic so everyone is
  // transcribed — including when the user wears headphones.
  if (els.allVoicesToggle && els.allVoicesToggle.checked) {
    try {
      displayStream = await navigator.mediaDevices.getDisplayMedia({
        video: true, // Chrome requires a video track for tab sharing
        audio: true,
      });
      displayStream.getVideoTracks().forEach((t) => {
        t.stop(); // video is unused — drop it immediately
        displayStream.removeTrack(t);
      });
      const shared = displayStream;
      shared.getAudioTracks().forEach(track => {
        track.addEventListener('ended', () => {
          if (displayStream !== shared) return;
          displayStream = null;
          meetingAudioEnded = true;
          if (recording) showMicStatus(tt('st.rec', { src: sourceLabel(), n: transcribedWords }), 'warn');
        });
      });
      if (!displayStream.getAudioTracks().length) {
        displayStream.getTracks().forEach((t) => t.stop());
        displayStream = null;
        showMicStatus(tt('st.notShared'), 'warn');
      }
    } catch {
      displayStream = null;
      showMicStatus(tt('st.shareCancelled'), 'warn');
    }
  }

  audioContext = new (window.AudioContext || window.webkitAudioContext)();
  if (audioContext.state === 'suspended') {
    await audioContext.resume(); // autoplay policy can start contexts suspended
  }
  if (audioContext.state !== 'running') {
    mediaStream.getTracks().forEach((t) => t.stop());
    mediaStream = null;
    throw new Error('AudioContext would not start');
  }
  const mic = mediaStream;
  mic.getAudioTracks().forEach(track => {
    track.addEventListener('ended', () => {
      if (mediaStream === mic && recording) stopMicCapture(tt('st.captureEnded'));
    }, draftFetch);
  });
  if (!mic.getAudioTracks().some(track => track.readyState === 'live')) {
    throw new Error(tt('st.captureEnded'));
  }
  const source = audioContext.createMediaStreamSource(mic);
  // AudioWorklet capture (ScriptProcessorNode is deprecated — Chrome warned
  // on every recording session). The worklet file is a separate extension
  // resource, so the page's CSP is respected.
  await audioContext.audioWorklet.addModule('pcm-worklet.js');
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
  if (displayStream) {
    try {
      audioContext.createMediaStreamSource(displayStream).connect(workletNode);
    } catch {
      displayStream.getTracks().forEach(track => track.stop());
      displayStream = null;
    }
  }
  pcmBuffer = [];
  transcribedWords = 0;
  asrQueue = createAsrQueue();
  session.startedAt = Date.now();
  resetVoiceProfiles();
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
      asrQueue.enqueue(wav, els.asrLang.value, participants, estimatePitch(merged, sampleRate));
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
  showMicStatus(tt('st.rec', { src: sourceLabel(), n: 0 }), 'live');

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
    try { workletNode.port.onmessage = null; workletNode.disconnect(); } catch { /* already gone */ }
    workletNode = null;
  }
  if (audioContext) {
    try { audioContext.close(); } catch { /* already closed */ }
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
      els.asrLang.value, participants, estimatePitch(merged, state.sampleRate));
  }
  stopRecorderOnly();
  window.__minitaiRecognition?.stop();
  els.micBtn.classList.remove('is-recording');
  els.micLabel.textContent = tt('cap.record');
  if (asrQueue) {
    els.micBtn.disabled = true;
    showMicStatus(tt('st.finishing'), 'transcribing');
    await asrQueue.finish();
    els.micBtn.disabled = false;
  }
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
  if (!panelUser) { els.loginUsername.focus(); return; }
  if (els.micBtn.disabled || asrQueue) return;
  if (window.__minitaiRecognition) {
    stopMicCapture();
    window.__minitaiRecognition = null;
    els.browserSpeechBtn.textContent = tt('act.browserSpeech');
  } else {
    startBrowserSpeech();
  }
});

function logBrowserSpeech(text) {
  fetch(`${API_BASE}/api/asr/browser-log`, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ username: panelUser ? panelUser.username : null, text, language: els.asrLang ? els.asrLang.value : 'ms' }),
  }).catch(() => { /* server down: nothing else to do */ });
}

function startBrowserSpeech() {
  const SR = window.SpeechRecognition || window.webkitSpeechRecognition;
  if (!SR) {
    showMicStatus(tt('st.noVoice'), 'off');
    return;
  }
  const recognition = new SR();
  const srLang = els.asrLang ? els.asrLang.value : 'ms';
  // Manglish has no Web Speech locale — ms-MY handles the Malay half.
  recognition.lang = srLang === 'en' ? 'en-MY' : srLang === 'zh' ? 'zh-CN' : 'ms-MY';
  recognition.continuous = true;
  recognition.interimResults = false;
  recognition.onresult = (event) => {
    let chunk = '';
    for (let i = event.resultIndex; i < event.results.length; i++) {
      if (event.results[i].isFinal) chunk += event.results[i][0].transcript + ' ';
    }
    if (chunk.trim()) {
      transcribedWords += chunk.trim().split(/\s+/).length;
      appendTranscript(chunk.trim());
      logBrowserSpeech(chunk.trim());
      showMicStatus(tt('st.webSpeech', { n: transcribedWords }), 'warn');
    }
  };
  recognition.onend = () => {
    if (recording) { try { recognition.start(); } catch { /* restart race */ } }
    else {
      els.micBtn.classList.remove('is-recording');
      els.micLabel.textContent = tt('cap.record');
      window.__minitaiRecognition = null;
      els.browserSpeechBtn.textContent = tt('act.browserSpeech');
    }
  };
  recognition.onerror = () => recognition.onend();
  recognition.start();
  window.__minitaiRecognition = recognition;
  recording = true;
  els.micBtn.classList.add('is-recording');
  els.micLabel.textContent = tt('cap.stop');
  els.browserSpeechBtn.textContent = tt('act.browserSpeechStop');
  showMicStatus(tt('st.webSpeechStart'), 'warn');
}

/* ---------- Optional: passive caption sync (never enables captions) ---------- */
els.syncToggle.addEventListener('change', async () => {
  const enabled = els.syncToggle.checked;
  els.syncLabel.textContent = enabled ? tt('cap.syncing') : tt('cap.sync');

  const [tab] = await chrome.tabs.query({ active: true, currentWindow: true });
  if (!tab?.id) return;

  try {
    // every frame: Teams can show the meeting (and its captions) inside a frame
    await chrome.scripting.executeScript({
      target: { tabId: tab.id, allFrames: true },
      files: ['content.js'],
    });
    const res = await chrome.tabs.sendMessage(tab.id, { type: 'TOGGLE_SYNC', enabled });
    // remembered so the background can re-attach the reader if the meeting page reloads
    if (enabled) await chrome.storage.session.set({ 'minitai.syncTab': tab.id });
    else await chrome.storage.session.remove('minitai.syncTab');
    if (!enabled) { meetingReading = false; renderMeetingBanner(); }
    if (res?.platform && enabled) {
      els.platformHint.textContent = tt('hint.reading', { platform: res.platform });
    }
  } catch (err) {
    els.platformHint.textContent = tt('hint.noAccess');
    els.syncToggle.checked = false;
    els.syncLabel.textContent = tt('cap.sync');
  }
});

// Finished caption lines { who, text } relayed via the background service worker.
// The meeting app's own speaker label becomes the line's "Name: " prefix (the
// format the AI uses to attribute the minutes), and a new speaker joins the
// participant list. Recent lines are remembered so a reloaded meeting tab
// cannot add the lines still on its screen a second time.
const recentCaptionLines = [];
chrome.runtime.onMessage.addListener((message) => {
  if (message?.type === 'CAPTION_LINE_RELAY' && message.text) {
    let who = String(message.who || '').trim().slice(0, 60);
    // Meet / Teams call the person at this computer "You" (BM: "Anda")
    if (/^(you|anda|saya)$/i.test(who) && panelUser) who = panelUser.name || panelUser.username || who;
    const text = String(message.text).trim();
    const key = (who + '|' + text).toLowerCase();
    if (text && !recentCaptionLines.includes(key)) {
      recentCaptionLines.push(key);
      if (recentCaptionLines.length > 80) recentCaptionLines.shift();
      if (who) {
        addCaptionSpeaker(who);
        appendRawLine(who + ': ' + text);
      } else {
        appendTranscript(text); // no label (e.g. Zoom subtitles): use the chosen speaker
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
els.analyzeBtn.addEventListener('click', async () => {
  if (els.micBtn.disabled) return;
  const transcript = els.transcript.value.trim();
  const currentDraft = session.id;
  els.analyzeBtn.disabled = true;
  els.analyzeBtn.textContent = tt('act.analyzing');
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
    if (session.id !== currentDraft) {
      els.analyzeBtn.disabled = false;
      return;
    }
    // Response: { aiSource, formalMinutes, fallbackMessage?, tasks: [...] }
    const rawTasks = data.tasks || [];
    tasks = rawTasks.map(normalizeTask);
    session.formalMinutes = data.formalMinutes || '';
    els.analyzeBtn.textContent = data.aiSource === 'ILMU_LIVE'
      ? tt('act.analyzeLive')
      : tt('act.analyzeOffline');
    session.taskRows = tasks;
    saveSession();
    renderTasks();
    if (data.fallbackMessage) {
      // ILMU AI unavailable: the Java backend's clear fallback message.
      els.commitError.textContent = `AIServiceException: ${data.fallbackMessage}`;
      els.commitError.classList.remove('sp-error--hidden');
    }
  } catch (err) {
    els.resultsCard.classList.remove('sp-card--hidden');
    els.commitError.textContent = err.message === 'Failed to fetch' ? tt('err.serverDown') : err.message;
    els.commitError.classList.remove('sp-error--hidden');
  }
  els.analyzeBtn.disabled = false;
  els.analyzeBtn.textContent = tt('act.analyze');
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
    department: DEPTS.includes(department) ? department : DEPTS.list[DEPTS.list.length - 1] || 'Operations',
    type: TYPES.includes(mappedType) ? mappedType : 'RoutineTask',
    deadlineDays,
    dueDate: t.dueDate || '',
    assignee: t.assignee || '',
    evidence: t.evidence || '',
    evidenceLine: t.evidenceLine,
    // User-editable working notes ("how the task should be done").
    notes: t.notes || '',
  };
}

function renderTasks() {
  els.resultsCard.classList.remove('sp-card--hidden');
  els.commitError.classList.add('sp-error--hidden');
  els.taskCount.textContent = tasks.length;

  // NOTE: no inline onchange/onclick handlers here — extension pages enforce
  // a Content Security Policy that BLOCKS inline event handlers (they were
  // silently never fired, so panel edits to task rows were lost). Edits are
  // wired with delegated listeners on the list container instead.
  els.taskList.innerHTML = tasks.length
    ? tasks.map((t, i) => `
      <div class="sp-task-row" data-index="${i}">
        ${t.evidence ? `<p class="sp-login-hint"><strong>${escapeHtml(tt('cap.evidence', { n: t.evidenceLine }))}</strong> ${escapeHtml(t.evidence)}</p>` : ''}
        <input class="sp-task-row__title" data-field="title" value="${escapeHtml(t.title)}" />
        <div class="sp-task-row__fields">
          <select data-field="department">
            ${DEPTS.list.map(d => `<option ${d === t.department ? 'selected' : ''}>${escapeHtml(d)}</option>`).join('')}
          </select>
          <select data-field="type">
            ${TYPES.map(y => `<option ${y === t.type ? 'selected' : ''}>${y}</option>`).join('')}
          </select>
          <input type="number" min="1" max="60" data-field="deadlineDays" value="${t.deadlineDays}" title="Deadline (days)" />
        </div>
        <label class="sp-field-label">${tt('cap.dueDate')}
          <input class="sp-input" type="date" data-field="dueDate" value="${escapeHtml(t.dueDate || '')}" />
        </label>
        <p class="sp-login-hint" data-draft-date ${t.dueDate ? 'hidden' : ''}>${tt('cap.reviewDate')}</p>
        <label class="sp-field-label">${tt('cap.owner')}
          <select class="sp-input" data-field="assignee">
            <option value="">${tt('cap.unassigned')}</option>
            ${panelPeople.map(p => `<option value="${escapeHtml(p.username)}" ${p.username === t.assignee ? 'selected' : ''}>${escapeHtml(p.fullName)}</option>`).join('')}
          </select>
        </label>
        <p class="sp-login-hint" data-draft-owner ${t.assignee ? 'hidden' : ''}>${tt('cap.reviewOwner')}</p>
        <textarea class="sp-task-row__notes" rows="2" data-field="notes" placeholder="${tt('act.notesPh')}">${escapeHtml(t.notes || '')}</textarea>
      </div>`).join('')
    : `<div class="sp-empty">${tt('act.noTasks')}</div>`;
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
  } else if (field === 'deadlineDays') {
    task.deadlineDays = parseInt(e.target.value, 10) || 1;
  } else if (field === 'dueDate') {
    task.dueDate = e.target.value;
    row.querySelector('[data-draft-date]').hidden = Boolean(task.dueDate);
  } else if (field === 'assignee') {
    task.assignee = e.target.value;
    row.querySelector('[data-draft-owner]').hidden = Boolean(task.assignee);
  } else if (field === 'notes') {
    task.notes = e.target.value;
  }
  session.taskRows = tasks;
  saveSession();
});

/* ---------- Commit to Dashboard ---------- */
els.commitBtn.addEventListener('click', async () => {
  // Commit rules (tasks present, capacity, role, unique title) are checked by the Java backend.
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
        title: sessionTitle(),
        date: new Date(session.startedAt).toISOString().slice(0, 10),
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
          deadlineDays: t.deadlineDays,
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
    if (session.id === currentDraft) await discardCapture().catch(() => {});
    els.commitError.classList.add('sp-error--hidden');
    showToastPanel(tt('toast.committed'));
    // Tell any already-open localhost tab that tasks landed on the board —
    // the dashboard reloads itself and shows a success banner. sessionStorage
    // on the website cannot be written cross-origin, so the banner state is
    // carried in the message instead.
    try {
      const tabs = await chrome.tabs.query({ url: 'http://localhost:8090/*' });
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
    // network failure -> generic hint; otherwise the Java exception text as-is
    const message = err.message === "Failed to fetch" ? tt("err.commitFailed") : err.message;
    els.commitBtn.disabled = false;
    els.commitBtn.textContent = tt('act.commit');
    els.commitError.textContent = message;
    els.commitError.classList.remove('sp-error--hidden');
  }
});

/* ---------- Small inline toast for the panel ---------- */
function showToastPanel(message) {
  const existing = document.querySelector('.sp-toast');
  if (existing) existing.remove();
  const toast = document.createElement('div');
  toast.className = 'sp-toast';
  toast.textContent = message;
  document.body.appendChild(toast);
  setTimeout(() => toast.remove(), 5000);
}

/* ---------- Clear transcript (starts a fresh capture session) ---------- */
const clearBtn = document.createElement('button');
clearBtn.className = 'sp-btn sp-btn--ghost sp-btn--block';
clearBtn.textContent = tt('clear.btn');
window.addEventListener('minitai:panellangchange', () => {
  clearBtn.textContent = tt('clear.btn');
});
clearBtn.addEventListener('click', async () => {
  if (!window.confirm(tt('clear.confirm'))) return;
  await discardCapture().catch(() => {});
  showMicStatus(tt('st.newSession'), 'live');
});

const sendLink = document.getElementById('sendLink');
if (sendLink) sendLink.parentElement.insertBefore(clearBtn, sendLink);

/* ---------- Send to Web App ----------
 * Both links ("Send Transcript to Web App" and "Open Full Kanban Dashboard")
 * stage the panel's content into chrome.storage.local BEFORE navigating — the
 * write is awaited so the page load can never beat it (the old fire-and-forget
 * set() could lose the transcript to the navigation race). The dashboard link
 * carries a flag telling the website to open the review flow immediately, so
 * the captured minutes become board tasks in one click. */
async function stageHandoff(dest) {
  if (!draftScope() || !els.transcript.value.trim()) return null;
  session.participants = participants;
  session.speakingIdx = speakingIdx;
  saveSession();
  const id = session.id;
  await chrome.storage.local.set({
    [HANDOFF_KEY]: {
      id, owner: panelUser.username, workspace: panelUser.workspace.id,
      transcript: els.transcript.value, at: Date.now(), participants,
      title: sessionTitle(), openReview: dest === 'dashboard',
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

sendLink?.addEventListener('click', async (e) => {
  e.preventDefault();
  const id = await stageHandoff('transcribe').catch(() => null);
  if (!id) { showToastPanel(tt(panelUser ? 'err.serverDown' : 'login.err.failed')); return; }
  window.open(API_BASE + '/transcribe.html?fromExtension=' + encodeURIComponent(id), '_blank', 'noopener');
});

const openLink = document.querySelector('a[href="http://localhost:8090"]');
openLink?.addEventListener('click', async (e) => {
  e.preventDefault();
  const id = await stageHandoff('dashboard').catch(() => null);
  window.open(API_BASE + '/transcribe.html' + (id ? '?fromExtension=' + encodeURIComponent(id) : ''), '_blank', 'noopener');
});
