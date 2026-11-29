/* MinitAI Meeting Companion — side panel logic */

const API_BASE = 'http://localhost:8090';
const DEPTS = ['Marketing', 'Finance', 'Engineering', 'Operations'];
const TYPES = ['UrgentTask', 'RoutineTask', 'ClientDeliverable'];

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
  ccBtn: document.getElementById('ccBtn'),
  micBtn: document.getElementById('micBtn'),
  micLabel: document.getElementById('micLabel'),
  allVoicesToggle: document.getElementById('allVoicesToggle'),
  pasteBtn: document.getElementById('pasteBtn'),
  analyzeBtn: document.getElementById('analyzeBtn'),
  resultsCard: document.getElementById('resultsCard'),
  taskList: document.getElementById('taskList'),
  taskCount: document.getElementById('taskCount'),
  commitBtn: document.getElementById('commitBtn'),
  commitError: document.getElementById('commitError'),
};

let tasks = [];
let recording = false;
let displayStream = null; // meeting tab audio (all participants) when shared
let transcribedWords = 0;

/* ---------- Session persistence (data survives tab switches & panel closes) ----------
 * A side panel document is destroyed whenever the user switches tabs in a way
 * that closes it (or closes it manually) — every transcript written so far was
 * lost. All panel state is therefore mirrored into chrome.storage.local and
 * restored on every panel open. The transcript is keyed by capture session:
 * a recording started fresh resets it, while reopening the panel mid-meeting
 * keeps appending to the same running transcript. */
const STORE_KEY = 'minitai.session';
const session = {
  transcript: '',
  taskRows: [],       // last analyzed task rows {title, department, type, deadlineDays}
  words: 0,           // running word count for status lines
  startedAt: null,    // capture start timestamp (null = no active capture)
};

function saveSession() {
  session.transcript = els.transcript.value;
  session.words = transcribedWords;
  chrome.storage.local.set({ [STORE_KEY]: session }).catch(() => {});
}

function restoreSession() {
  return chrome.storage.local.get(STORE_KEY).then((store) => {
    const saved = store[STORE_KEY];
    if (!saved) return;
    session.taskRows = saved.taskRows || [];
    if (saved.transcript) {
      els.transcript.value = saved.transcript;
      updateCount();
    }
    if (saved.words) transcribedWords = saved.words;
    if (saved.taskRows && saved.taskRows.length) {
      tasks = saved.taskRows;
      renderTasks();
    }
  }).catch(() => {});
}
restoreSession();

function sourceLabel() {
  return displayStream ? 'mic + meeting audio (all participants)' : 'mic only';
}

/* ---------- Transcript bookkeeping ---------- */
function updateCount() {
  els.charCount.textContent = els.transcript.value.length;
  saveSession();
}
function appendTranscript(text) {
  if (!text) return;
  const current = els.transcript.value.trimEnd();
  els.transcript.value = current ? current + ' ' + text : text;
  updateCount();
}
els.transcript.addEventListener('input', updateCount);
updateCount();

/* ---------- ILMU ASR engine probe ---------- */
let asrLive = false;
let asrFailures = 0; // consecutive rejected chunks → switch to Web Speech

(async () => {
  try {
    const res = await fetch(`${API_BASE}/api/asr/status`);
    const data = await res.json();
    asrLive = !!data.live;
    if (els.engineStatus) {
      els.engineStatus.innerHTML = asrLive
        ? '<span class="sp-dot sp-dot--live"></span> ILMU ASR v4.2 + LLM Live'
        : '<span class="sp-dot sp-dot--warn"></span> ILMU ASR offline — Web Speech fallback';
    }
  } catch { /* server down — mic falls back to Web Speech */ }
})();

function showMicStatus(text, kind) {
  if (!els.micStatus) return;
  els.micStatus.classList.remove('sp-status--hidden');
  els.micStatus.classList.remove('sp-status--live', 'sp-status--transcribing', 'sp-status--warn', 'sp-status--off');
  if (kind === 'live') els.micStatus.classList.add('sp-status--live');
  else if (kind === 'transcribing') els.micStatus.classList.add('sp-status--transcribing');
  else if (kind === 'off') els.micStatus.classList.add('sp-status--off');
  else els.micStatus.classList.add('sp-status--warn');
  els.micStatusText.textContent = text;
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
    showMicStatus('Mic ready — press Record Mic to transcribe the meeting with ILMU ASR.', 'live');
  } catch {
    showMicStatus('Microphone is blocked. Click the tune (site settings) icon in Chrome\'s address bar → Microphone → Allow, then reopen this panel.', 'off');
  }
})();

/* ---------- Mic capture via ILMU ASR v4.2 (ms / en / Manglish) ----------
 *
 * MediaRecorder is deliberately NOT used: its timeslice chunks are
 * non-self-contained webm fragments (no headers), which ILMU ASR rejects
 * with "unsupported audio format" — that is why older versions silently
 * captured nothing. Instead we record raw PCM through a ScriptProcessor
 * and build a complete 16-bit mono WAV file for every chunk, which the
 * API accepts and transcribes accurately. */
let audioContext = null;
let mediaStream = null;
let scriptNode = null;
let pcmBuffer = [];
let chunkSeq = 0;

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

async function transcribeChunkWithIlmu(blob, seq) {
  if (recording) {
    showMicStatus(`◌ Transcribing chunk ${seq} — listening continues…`, 'transcribing');
  }
  const attempt = async () => {
    const lang = els.asrLang ? els.asrLang.value : 'ms';
    // "manglish" tells the server to omit the language hint so ILMU ASR
    // auto-detects and transcribes mixed BM + EN in one pass.
    const query = lang === 'manglish'
      ? 'language=manglish'
      : `language=${encodeURIComponent(lang)}`;
    const res = await fetch(
      `${API_BASE}/api/asr/transcribe?${query}&filename=chunk.wav`,
      { method: 'POST', body: blob }
    );
    const data = await res.json().catch(() => ({}));
    if (res.ok && data.text && data.text.trim()) return data.text.trim();
    if (res.ok) return ''; // silent chunk (nobody spoke)
    throw new Error(data.message || `HTTP ${res.status}`);
  };
  try {
    let text = '';
    try {
      text = await attempt();
    } catch {
      text = await attempt(); // one retry for transient network hiccups
    }
    if (text) {
      asrFailures = 0;
      transcribedWords += text.split(/\s+/).length;
      appendTranscript(text);
      // Guard on `recording`: a chunk can resolve after the user pressed
      // Stop, and it must not overwrite the "Recording stopped" summary.
      if (recording) {
        showMicStatus(`● Recording — ${sourceLabel()} · ILMU ASR: ${transcribedWords} words transcribed`, 'live');
      } else {
        showMicStatus(`Recording stopped — ${transcribedWords} words transcribed. Edit the transcript, then Analyze.`, 'warn');
      }
    } else if (recording) {
      showMicStatus(`● Recording — ${sourceLabel()} · waiting for speech…`, 'live');
    }
    return true;
  } catch (err) {
    asrFailures++;
    showMicStatus(`Chunk ${seq} failed — ${err.message}`, 'off');
    return false;
  }
}

els.micBtn.addEventListener('click', async () => {
  if (recording) {
    stopMicCapture();
    return;
  }
  if (!navigator.mediaDevices?.getUserMedia) {
    startWebSpeechCapture();
    return;
  }
  // ILMU ASR is always the primary engine; Web Speech is only a fallback.
  // (Previously one failed chunk permanently pushed the session to Web
  // Speech — now only two consecutive failures switch mid-capture.)
  try {
    await startIlmuWavCapture();
    return;
  } catch (err) {
    const reason = `${(err && err.name) || ''} ${(err && err.message) || ''}`;
    if (/NotAllowed|Permission|denied|dismissed/i.test(reason)) {
      showMicStatus('Microphone is blocked for this extension. Click the site-settings (tune) icon in Chrome\'s address bar → Microphone → Allow, then press Record again.', 'off');
      return; // Web Speech needs the same permission — no point falling back
    }
    showMicStatus(`Mic unavailable (${(err && (err.name || err.message)) || 'error'}) — trying browser speech…`, 'warn');
  }
  startWebSpeechCapture();
});

let silenceWatchdog = null;

async function startIlmuWavCapture() {
  mediaStream = await navigator.mediaDevices.getUserMedia({
    // echoCancellation / noiseSuppression stay OFF on purpose: they strip
    // the meeting audio coming out of the speakers, which is exactly the
    // remote participants' speech we want transcribed alongside the local
    // voice. (With headphones, remote audio never reaches the mic — that
    // is what the all-participants tab-share capture below is for.)
    audio: { echoCancellation: false, noiseSuppression: false, autoGainControl: true },
  });

  // "All participants": capture the meeting tab's audio (remote speakers)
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
      displayStream.getAudioTracks().forEach((t) => {
        t.addEventListener('ended', () => { if (recording) stopMicCapture(); });
      });
      if (!displayStream.getAudioTracks().length) {
        displayStream.getTracks().forEach((t) => t.stop());
        displayStream = null;
        showMicStatus('Meeting audio not shared — capturing your mic only. Re-start and enable "Share tab audio" to capture remote participants.', 'warn');
      }
    } catch {
      displayStream = null;
      showMicStatus('Meeting audio share cancelled — capturing your mic only.', 'warn');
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
  const source = audioContext.createMediaStreamSource(mediaStream);
  scriptNode = audioContext.createScriptProcessor(4096, 1, 1);
  // Meeting audio is summed into the same mono input as the mic: Web Audio
  // mixes every source connected to a node's input, and the mono
  // ScriptProcessor down-mixes stereo tab audio automatically.
  if (displayStream) {
    try {
      audioContext.createMediaStreamSource(displayStream).connect(scriptNode);
    } catch { /* keep mic-only path if display wiring fails */ }
  }
  pcmBuffer = [];
  chunkSeq = 0;
  transcribedWords = 0;
  session.startedAt = Date.now();
  let chunkSamples = 0;
  let soundSamples = 0;
  let firstChunk = true;
  scriptNode.onaudioprocess = (e) => {
    if (!recording) return;
    const input = e.inputBuffer.getChannelData(0);
    // simple level gate: skip near-silent windows so we don't send
    // chunks of room noise and pay for nothing
    let peak = 0;
    for (let i = 0; i < input.length; i++) {
      const v = Math.abs(input[i]);
      if (v > peak) peak = v;
    }
    if (peak > 0.005) {
      pcmBuffer.push(new Float32Array(input));
      chunkSamples += input.length;
      soundSamples += input.length;
    }
    const sampleRate = audioContext.sampleRate;
    const target = firstChunk ? sampleRate * 3 : sampleRate * 5; // first chunk lands fast
    if (chunkSamples >= target) {
      firstChunk = false;
      const merged = new Float32Array(chunkSamples);
      let off = 0;
      for (const b of pcmBuffer) { merged.set(b, off); off += b.length; }
      pcmBuffer = [];
      chunkSamples = 0;
      const seq = ++chunkSeq;
      transcribeChunkWithIlmu(encodeWav(merged, sampleRate), seq).then((ok) => {
        if (!ok && asrFailures >= 2 && recording) {
          // ILMU ASR keeps failing — keep capturing via browser speech
          stopRecorderOnly();
          startWebSpeechCapture();
        }
      });
    }
  };
  source.connect(scriptNode);
  scriptNode.connect(audioContext.destination); // required for onaudioprocess to fire

  recording = true;
  els.micBtn.classList.add('is-recording');
  const langNames = { ms: 'Bahasa Malaysia', en: 'English', manglish: 'Manglish (BM + EN)' };
  els.micLabel.textContent = 'Stop Mic Capture';
  showMicStatus(
    `● Recording — ${sourceLabel()} · ILMU ASR (${langNames[els.asrLang.value] || 'BM'}) · 0 words transcribed`,
    'live'
  );

  silenceWatchdog = setTimeout(() => {
    if (recording && soundSamples === 0) {
      showMicStatus('Mic is live but no sound detected yet — check the input device and keep speaking. If you wear headphones, remote voices need "All participants" tab audio.', 'warn');
    }
  }, 7000);
}

function stopRecorderOnly() {
  if (silenceWatchdog) { clearTimeout(silenceWatchdog); silenceWatchdog = null; }
  if (scriptNode) {
    try { scriptNode.disconnect(); scriptNode.onaudioprocess = null; } catch { /* already gone */ }
    scriptNode = null;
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

function stopMicCapture() {
  stopRecorderOnly();
  window.__minitaiRecognition?.stop();
  recording = false;
  els.micBtn.classList.remove('is-recording');
  els.micLabel.textContent = 'Record Mic → ILMU ASR';
  showMicStatus(
    transcribedWords > 0
      ? `Recording stopped — ${transcribedWords} words transcribed. Edit the transcript, then Analyze.`
      : 'Recording stopped — no speech transcribed. Check the mic / audio share and try again.',
    'warn'
  );
}

function startWebSpeechCapture() {
  const SR = window.SpeechRecognition || window.webkitSpeechRecognition;
  if (!SR) {
    showMicStatus('Voice capture unavailable in this browser build.', 'off');
    return;
  }
  const recognition = new SR();
  const srLang = els.asrLang ? els.asrLang.value : 'ms';
  // Manglish has no Web Speech locale — ms-MY handles the Malay half and
  // tolerates English loan words reasonably well as a fallback.
  recognition.lang = srLang === 'en' ? 'en-MY' : 'ms-MY';
  recognition.continuous = true;
  recognition.interimResults = false;
  recognition.onresult = (event) => {
    let chunk = '';
    for (let i = event.resultIndex; i < event.results.length; i++) {
      if (event.results[i].isFinal) chunk += event.results[i][0].transcript + ' ';
    }
    if (chunk) {
      transcribedWords += chunk.trim().split(/\s+/).length;
      appendTranscript(chunk.trim());
      showMicStatus(`● Recording — Web Speech fallback (local mic only) · ${transcribedWords} words transcribed`, 'warn');
    }
  };
  recognition.onend = () => {
    if (recording) { try { recognition.start(); } catch { /* restart race */ } }
    else {
      els.micBtn.classList.remove('is-recording');
      els.micLabel.textContent = 'Record Mic → ILMU ASR';
      window.__minitaiRecognition = null;
    }
  };
  recognition.onerror = () => recognition.onend();
  recognition.start();
  window.__minitaiRecognition = recognition;
  recording = true;
  els.micBtn.classList.add('is-recording');
  els.micLabel.textContent = 'Stop Mic Capture';
  showMicStatus('● Recording — Web Speech fallback (local mic only, ms-MY / en-MY)', 'warn');
}

/* ---------- Optional: passive caption sync (never enables captions) ---------- */
els.syncToggle.addEventListener('change', async () => {
  const enabled = els.syncToggle.checked;
  els.syncLabel.textContent = enabled
    ? 'Syncing captions already shown in the meeting tab…'
    : 'Optional: Sync Live Captions (Meet / Teams / Zoom)';

  const [tab] = await chrome.tabs.query({ active: true, currentWindow: true });
  if (!tab?.id) return;

  try {
    await chrome.scripting.executeScript({
      target: { tabId: tab.id },
      files: ['content.js'],
    });
    const res = await chrome.tabs.sendMessage(tab.id, { type: 'TOGGLE_SYNC', enabled });
    if (res?.platform && enabled) {
      els.platformHint.textContent =
        `Reading captions from ${res.platform}. If the meeting has captions off, this stays idle — the mic button works regardless.`;
    }
  } catch (err) {
    els.platformHint.textContent =
      'Could not access this tab for captions. That is fine — mic recording works anywhere.';
    els.syncToggle.checked = false;
    els.syncLabel.textContent = 'Optional: Sync Live Captions (Meet / Teams / Zoom)';
  }
});

// Caption updates relayed via the background service worker. Captions arrive
// as a growing transcript of the whole meeting, so only fold in the NEW tail
// (text beyond what we've already seen) — otherwise every update would
// duplicate the entire meeting so far, and it would wipe the mic transcript.
let captionSeenLength = 0;
chrome.runtime.onMessage.addListener((message) => {
  if (message?.type === 'CAPTIONS_UPDATED_RELAY' && message.text) {
    const text = String(message.text);
    if (text.length > captionSeenLength) {
      const fresh = text.slice(captionSeenLength).trim();
      captionSeenLength = text.length;
      if (fresh) appendTranscript(fresh);
    }
  }
  if (message?.type === 'CAPTIONS_STATUS_RELAY') {
    showCaptionStatus(message);
  }
});

function showCaptionStatus(message) {
  if (!els.captionsStatus) return;
  els.captionsStatus.classList.remove('sp-status--hidden');
  els.captionsStatus.classList.remove('sp-status--live', 'sp-status--warn', 'sp-status--off');

  if (message.status === 'capturing') {
    els.captionsStatus.classList.add('sp-status--live');
    els.captionsStatusText.textContent = `Capturing captions from ${message.platform || 'meeting'}…`;
  } else if (message.status === 'waiting') {
    els.captionsStatus.classList.add('sp-status--live');
    els.captionsStatusText.textContent = 'Captions are on — text will appear as people speak.';
  } else {
    els.captionsStatus.classList.add('sp-status--warn');
    els.captionsStatusText.textContent =
      'No captions detected (they may be off) — mic recording still works.';
  }
}

// Probe the current tab's platform when the panel opens.
(async () => {
  try {
    const [tab] = await chrome.tabs.query({ active: true, currentWindow: true });
    if (!tab?.id) return;
    await chrome.scripting.executeScript({ target: { tabId: tab.id }, files: ['content.js'] });
    const res = await chrome.tabs.sendMessage(tab.id, { type: 'PING_PLATFORM' });
    if (res?.platform) {
      els.platformHint.textContent =
        `Detected ${res.platform}. Mic recording needs no captions — caption sync is optional.`;
    }
  } catch {
    /* not a meeting tab — keep default hint */
  }
})();

/* ---------- Analyze with ILMU AI ---------- */
els.analyzeBtn.addEventListener('click', async () => {
  const transcript = els.transcript.value.trim();
  if (!transcript) {
    els.commitError.textContent = 'Capture or paste a transcript before running ILMU AI analysis.';
    els.commitError.classList.remove('sp-error--hidden');
    els.resultsCard.classList.remove('sp-card--hidden');
    return;
  }
  els.analyzeBtn.disabled = true;
  els.analyzeBtn.textContent = 'Analyzing with ILMU AI…';

  try {
    const res = await fetch(`${API_BASE}/api/ai/analyze`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ transcript, language: 'ms-MY / en-MY' }),
    });
    if (!res.ok) throw new Error(`analyze failed: ${res.status}`);
    const data = await res.json();
    // ILMU LIVE response: { aiSource, formalMinutes, tasks: [...] }
    const rawTasks = data.tasks || data.recommendedTasks || [];
    tasks = rawTasks.map(normalizeTask);
    els.analyzeBtn.textContent = data.aiSource === 'ILMU_LIVE'
      ? '✦ Analyze with ILMU AI (LIVE)'
      : '✦ Analyze with ILMU AI (offline)';
  } catch {
    // Offline fallback — mirrors the web app's heuristic extraction.
    tasks = extractTasksLocally(transcript);
  }

  session.taskRows = tasks;
  saveSession();
  renderTasks();
  els.analyzeBtn.disabled = false;
  els.analyzeBtn.innerHTML = '✦ Analyze with ILMU AI';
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
    department: DEPTS.includes(department) ? department : 'Operations',
    type: TYPES.includes(mappedType) ? mappedType : 'RoutineTask',
    deadlineDays,
  };
}

function extractTasksLocally(transcript) {
  const rules = [
    { re: /marketing|slides|campaign|mockup|social media/i, department: 'Marketing', title: 'Marketing follow-up from meeting', type: 'ClientDeliverable', deadlineDays: 5 },
    { re: /finance|budget|invoice|payment|gst/i, department: 'Finance', title: 'Finance follow-up from meeting', type: 'RoutineTask', deadlineDays: 7 },
    { re: /engineering|bug|login|deploy|fix|ci\s*pipeline/i, department: 'Engineering', title: 'Engineering follow-up from meeting', type: 'UrgentTask', deadlineDays: 2 },
    { re: /operations|book|room|catering|logistics|register/i, department: 'Operations', title: 'Operations follow-up from meeting', type: 'RoutineTask', deadlineDays: 4 },
  ];
  const matches = rules.filter(r => r.re.test(transcript));
  return (matches.length ? matches : [rules[3]]).map(r => ({
    title: r.title,
    department: r.department,
    type: r.type,
    deadlineDays: r.deadlineDays,
  }));
}

function renderTasks() {
  els.resultsCard.classList.remove('sp-card--hidden');
  els.commitError.classList.add('sp-error--hidden');
  els.taskCount.textContent = tasks.length;

  els.taskList.innerHTML = tasks.length
    ? tasks.map((t, i) => `
      <div class="sp-task-row">
        <input class="sp-task-row__title" value="${t.title.replace(/"/g, '&quot;')}"
          onchange="tasks[${i}].title = this.value" />
        <div class="sp-task-row__fields">
          <select onchange="tasks[${i}].department = this.value">
            ${DEPTS.map(d => `<option ${d === t.department ? 'selected' : ''}>${d}</option>`).join('')}
          </select>
          <select onchange="tasks[${i}].type = this.value">
            ${TYPES.map(y => `<option ${y === t.type ? 'selected' : ''}>${y}</option>`).join('')}
          </select>
          <input type="number" min="1" max="60" value="${t.deadlineDays}"
            onchange="tasks[${i}].deadlineDays = parseInt(this.value, 10) || 1" title="Deadline (days)" />
        </div>
      </div>`).join('')
    : '<div class="sp-empty">No tasks detected. Edit the transcript and re-analyze.</div>';
}

/* ---------- Commit to Dashboard ---------- */
els.commitBtn.addEventListener('click', async () => {
  if (!tasks.length) {
    els.commitError.textContent = 'Nothing to commit — run ILMU AI analysis first.';
    els.commitError.classList.remove('sp-error--hidden');
    return;
  }
  els.commitBtn.disabled = true;
  els.commitBtn.textContent = 'Committing…';

  try {
    const res = await fetch(`${API_BASE}/api/meetings/commit`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({
        source: 'chrome-side-panel',
        title: `Side Panel Capture ${new Date().toLocaleString('en-CA', { dateStyle: 'medium', timeStyle: 'short' })}`,
        date: new Date().toISOString().slice(0, 10),
        transcript: els.transcript.value,
        formalMinutes: 'Committed via MinitAI Chrome side panel.',
        tasks,
      }),
    });
    if (!res.ok) {
      const body = await res.text();
      throw new Error(body || `commit failed: ${res.status}`);
    }
    els.commitBtn.textContent = '✓ Committed to Dashboard';
    els.commitError.classList.add('sp-error--hidden');
    showToastPanel('Committed to the dashboard — open localhost:8090 to see the tasks on the board.');
  } catch (err) {
    let message = `Commit failed — is the MinitAI Java server running on localhost:8090? (${err.message})`;
    if (err.message.includes('DepartmentCapacityExceededException')) {
      message = 'DepartmentCapacityExceededException: that department is full (max 5 tasks). Pick another department for one of the tasks.';
    }
    els.commitBtn.disabled = false;
    els.commitBtn.textContent = '✓ Commit to Dashboard';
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
clearBtn.textContent = '🗑 Clear Transcript (start new session)';
clearBtn.addEventListener('click', () => {
  if (!els.transcript.value) return;
  if (!window.confirm('Clear the captured transcript and start a new session?')) return;
  els.transcript.value = '';
  updateCount();
  tasks = [];
  session.taskRows = [];
  transcribedWords = 0;
  saveSession();
  els.resultsCard.classList.add('sp-card--hidden');
  showMicStatus('New session — press Record Mic to start transcribing.', 'live');
});

const sendLink = document.querySelector('a[href*="fromExtension=1"]');
if (sendLink) sendLink.parentElement.insertBefore(clearBtn, sendLink);

/* ---------- Send to Web App ----------
 * The link navigates to /transcribe.html?fromExtension=1 which pulls this
 * transcript from chrome.storage.local (the panel and the localhost page run
 * different origins, so localStorage can't be shared). */
sendLink?.addEventListener('click', () => {
  // Persist the latest transcript text right before the handoff, then place a
  // copy in the key the web app polls for.
  session.transcript = els.transcript.value;
  session.taskRows = tasks;
  chrome.storage.local.set({
    [STORE_KEY]: session,
    'minitai.extensionHandoff': { transcript: els.transcript.value, at: Date.now() },
  }).catch(() => {});
});
