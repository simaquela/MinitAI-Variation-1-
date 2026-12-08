/* Runs real HTTP and Scanner entry points with a disposable working directory. */
const assert = require('node:assert/strict');
const { spawn } = require('node:child_process');
const fs = require('node:fs/promises');
const net = require('node:net');
const vm = require('node:vm');
const os = require('node:os');
const path = require('node:path');

async function test() {
  const dir = await fs.mkdtemp(path.join(os.tmpdir(), 'minitai-regression-'));
  const out = path.resolve(process.argv[2] || path.join(__dirname, '../out'));
  const java = process.env.MINITAI_TEST_JAVA || 'java';
  const listener = net.createServer();
  await new Promise((resolve, reject) => listener.once('error', reject).listen(0, '127.0.0.1', resolve));
  const port = listener.address().port;
  await new Promise(resolve => listener.close(resolve));
  const base = 'http://127.0.0.1:' + port;
  let server;
  let output;
  const sessions = {};
  async function stop(input = '0' + String.fromCharCode(10)) {
    if (!server || server.exitCode !== null) return;
    const done = new Promise(resolve => server.once('close', resolve));
    server.stdin.end(input);
    const timeout = setTimeout(() => server.kill(), 2500);
    await done;
    clearTimeout(timeout);
  }
  async function start() {
    output = '';
    server = spawn(java, ['-Dminitai.legacyCharset=windows-1252', '-cp', out, 'minitai.server.AppServer'], { cwd: dir, stdio: 'pipe' });
    server.on('error', err => { output += err.message; });
    for (const stream of [server.stdout, server.stderr]) {
      stream.setEncoding('utf8');
      stream.on('data', data => { output += data; });
    }
    for (let retry = 0; retry < 80; retry++) {
      if (output.includes('MinitAI server running')) return;
      await new Promise(resolve => setTimeout(resolve, 100));
    }
    throw Error(output || 'Java server failed to start');
  }
  async function request(route, username, payload, expected = 200, method) {
    const url = new URL('/api/' + route, base);
    if (username) url.searchParams.set('username', username);
    const headers = { 'Content-Type': 'application/json' };
    if (sessions[username]) headers.Authorization = 'Bearer ' + sessions[username];
    const res = await fetch(url, {
      method: method || (payload ? 'POST' : 'GET'),
      headers,
      body: payload ? JSON.stringify({ username, ...payload }) : undefined,
    });
    const data = await res.json();
    if (Array.isArray(expected)) assert.ok(expected.includes(res.status), route + ' ' + JSON.stringify(data));
    else assert.equal(res.status, expected, route + ' ' + JSON.stringify(data));
    return data;
  }
  async function login(username, password) {
    const user = await request('login', username, { password });
    sessions[username] = user.sessionToken;
    return user;
  }
  try {
    await fs.writeFile(path.join(dir, 'config.txt'), 'SERVER_PORT=' + port + '\n');
    await fs.writeFile(path.join(dir, 'users.txt'),
      'admin|admin123|André Admin|Meeting Host / Manager\nlead|lead123|Lead|Department Lead\nstaff|staff123|Staff|Department Lead\n',
      'latin1');
    await fs.cp(path.join(__dirname, '../frontend'), path.join(dir, 'frontend'), { recursive: true });
    await fs.mkdir(path.join(dir, 'demo'));
    await fs.copyFile(path.join(__dirname, '../demo/capture_sample.txt'), path.join(dir, 'demo/capture_sample.txt'));
    await start();
    const page = await fetch(base + '/transcribe.html');
    assert.equal(page.status, 200);
    const pageHtml = await page.text();
    assert.match(pageHtml, /LiveAsrQueue\('',/);
    assert.doesNotMatch(pageHtml, /http:\/\/localhost:8090/);
    assert.match(output, /OFFLINE FALLBACK/);
    const legacy = await login('admin', 'admin123');
    assert.equal(legacy.fullName, 'André Admin');
    await login('staff', 'staff123');
    await login('lead', 'lead123');
    const sample = await request('meetings/sample?ws=T-1', 'lead');
    assert.match(sample.title, /Client Pitch/);
    assert.match(sample.transcript, /marketing/);
    await request('meetings/sample?ws=T-1', 'staff', undefined, 403);
    await request('dashboard?ws=T-1&username=admin', null, undefined, 401);
    const guest = await request('login/guest', null, {});
    sessions.guest = guest.sessionToken;
    await request('dashboard', 'guest');
    await request('ask', 'guest', { question: 'What is due this week?' });
    await request('meetings/commit?ws=T-1', 'guest', { username: 'admin' }, 403);
    await request('logout', 'guest', {});
    await request('dashboard', 'guest', undefined, 401);
    const foreign = await fetch(base + '/api/status', { headers: { Origin: 'http://example.test' } });
    assert.equal(foreign.status, 403);
    assert.equal(foreign.headers.get('access-control-allow-origin'), null);
    const manifest = JSON.parse(await fs.readFile(path.join(__dirname, '../chrome-extension/manifest.json'), 'utf8'));
    const chromeId = require('node:crypto').createHash('sha256').update(Buffer.from(manifest.key, 'base64'))
      .digest('hex').slice(0, 32).replace(/./g, ch => String.fromCharCode(97 + parseInt(ch, 16)));
    const origin = 'chrome-extension://' + chromeId;
    const preflight = await fetch(base + '/api/login', { method: 'OPTIONS', headers: { Origin: origin } });
    assert.equal(preflight.status, 204);
    assert.equal(preflight.headers.get('access-control-allow-origin'), origin);
    const panelLogin = await fetch(base + '/api/login', {
      method: 'POST', headers: { Origin: origin, 'Content-Type': 'application/json' },
      body: JSON.stringify({ username: 'admin', password: 'admin123' }),
    });
    assert.equal(panelLogin.status, 200);
    const panelUser = await panelLogin.json();
    const companion = await fetch(base + '/api/session', {
      headers: { Origin: origin, Authorization: 'Bearer ' + panelUser.sessionToken },
    });
    assert.equal(companion.status, 200);
    assert.equal((await companion.json()).username, 'admin');
    await checkRecordingInputs();
    await checkMicrophonePermissionPage();
    await checkHandoff(panelUser);
    const users = await fs.readFile(path.join(dir, 'users.txt'), 'utf8');
    assert.match(users, /admin|[a-f0-9]{32}:[a-f0-9]{64}|.*|pbkdf2|/);
    const personal = 'P-admin';
    const mine = await request('workspaces', 'admin');
    assert.ok(mine.workspaces.some(ws => ws.id === personal));
    await request('dashboard?ws=P-admin&username=admin', 'staff', undefined, [400, 403, 404]);
    const transcript = 'Aina: Pemasaran perlu siapkan poster untuk pelanggan sebelum Jumaat.\n陈明：财务部请核对预算。\nAina: Marketing kena settle client slides by Friday lah.';
    const analysis = await request('ai/analyze?ws=' + personal, 'admin', {
      transcript, title: 'Draf sintetik', date: '2026-12-07', minutesLanguage: 'ms',
    });
    assert.equal(analysis.aiSource, 'OFFLINE_FALLBACK');
    assert.ok(analysis.tasks.length > 0);
    assert.ok(analysis.tasks.some(task => task.evidenceLine === 2 && task.evidence.includes('财务部')));
    assert.ok(analysis.tasks.every(task => task.dateNeedsReview && task.ownerNeedsReview));
    const dated = await request('ai/analyze?ws=' + personal, 'admin', {
      transcript: 'Marketing will send the approved slides by 2026-12-11.',
      title: 'Explicit deadline fixture',
    });
    assert.equal(dated.tasks[0].dueDate, '2026-12-11');
    assert.equal(dated.tasks[0].dateNeedsReview, false);
    const task = {
      title: 'Siapkan poster 海报', description: 'Draf untuk pelanggan 客户', department: 'Marketing',
      taskType: 'ROUTINE', deadlineDays: 4, dueDate: '2026-12-11', assignee: 'staff',
    };
    const commit = { title: 'Mesyuarat campuran 混合会议', date: '2026-12-07', transcript, formalMinutes: 'Keputusan dan tindakan 决定' };
    const pending = path.join(dir, '.minitai-pending');
    await fs.writeFile(pending, 'Blocks creation of the staging directory');
    await request('meetings/commit?ws=T-1', 'admin', {
      ...commit, tasks: [task], commitKey: 'failed-fixture-key',
    }, 500);
    assert.deepEqual((await request('meetings?ws=T-1', 'admin')).meetings, []);
    await fs.unlink(pending);
    const created = await request('meetings/commit?ws=T-1', 'admin', {
      ...commit, commitKey: 'saved-meeting-fixture', tasks: [task, {...task, title: 'Budget 财务', department: 'Finance', assignee: ''}],
    });
    assert.equal(created.committedTasks, 2);
    await request('meetings/commit?ws=T-1', 'admin', {
      ...commit, title: 'Full department', tasks: Array.from({ length: 5 }, (_, i) => ({ ...task, title: 'Extra ' + i })),
    }, [400, 409]);
    const capacity = await request('capacity/check?ws=T-1', 'lead', {
      tasks: [{ title: 'Foreign task fixture', department: 'Finance' }],
    });
    assert.deepEqual(capacity.departments.map(item => item.name), ['Marketing']);
    await request('capacity/advice?ws=T-1', 'lead', { department: 'Finance' }, 403);
    const weekly = await request('report/weekly?ws=T-1', 'staff', {});
    assert.ok(!JSON.stringify(weekly).includes('Budget 财务'));
    const staff = await request('dashboard?ws=T-1', 'staff');
    const staffJson = JSON.stringify(staff);
    assert.ok(staffJson.includes(task.title));
    assert.deepEqual(staff.actionableWork.map(item => item.taskId), [created.tasks[0].taskId]);
    assert.deepEqual(staff.returnedWork, []);
    assert.deepEqual(staff.waitingWork, []);
    assert.ok(!staffJson.includes('Budget 财务'));
    assert.ok(!staffJson.includes('财务部请核对预算'));
    const staffMeetings = await request('meetings?ws=T-1', 'staff');
    assert.equal(staffMeetings.meetings[0].rawTranscript, '');
    assert.deepEqual((await request('meetings?ws=T-1&q=核对预算', 'staff')).meetings, []);
    assert.deepEqual(staffMeetings.meetings[0].tasks.map(item => item.title), [task.title]);
    const staffAsk = await request('ask?ws=T-1', 'staff', { question: 'What is the Budget task due date?' });
    assert.ok(!JSON.stringify(staffAsk).includes('Budget 财务'));
    await request('people?ws=T-1&taskId=' + created.tasks[1].taskId, 'staff', undefined, 404);
    const personalMeeting = await request('meetings/commit?ws=' + personal, 'admin', {
      ...commit, title: 'Personal fixture', tasks: [{ ...task, assignee: 'admin' }],
    });
    assert.equal(personalMeeting.committedTasks, 1);
    const submitted = await request('work/submit?ws=T-1', 'staff', {
      taskId: created.tasks[0].taskId,
      content: 'This is the completed poster draft for the customer with approval and final evidence attached.',
    }, 201);
    const submissionId = submitted.submission.id;
    assert.equal(submitted.submission.status, 'WAITING_REVIEW');
    assert.match(submitted.fallbackMessage, /advisory/);
    const waitingDash = await request('dashboard?ws=T-1', 'staff');
    assert.deepEqual(waitingDash.actionableWork, []);
    assert.deepEqual(waitingDash.waitingWork.map(item => item.taskId), [created.tasks[0].taskId]);
    assert.equal((await request('dashboard?ws=T-1', 'lead')).pendingReviews, 1);
    assert.equal((await request('work/queue?ws=T-1', 'admin')).queue[0].id, submissionId);
    const approval = { submissionId, approve: true };
    await fs.writeFile(pending, 'Blocks creation of the staging directory');
    await request('work/review?ws=T-1', 'admin', approval, 500);
    const waiting = await request('work/queue?ws=T-1', 'admin');
    assert.ok(waiting.queue.some(item => item.id === submissionId));
    await fs.unlink(pending);
    await request('work/review?ws=T-1', 'admin', approval);
    const approvedDash = await request('dashboard?ws=T-1', 'staff');
    assert.deepEqual(approvedDash.waitingWork, []);
    assert.equal(approvedDash.departments[0].tasks.find(item => item.taskId === created.tasks[0].taskId).reviewStatus, 'APPROVED');

    await stop();
    await fs.mkdir(pending);
    // Simulate an interruption after the marker, before the staged tasks were published.
    const taskFile = path.join(dir, 'tasks.txt');
    const tasks = await fs.readFile(taskFile, 'utf8');
    await fs.writeFile(path.join(pending, 'tasks.txt'), tasks);
    await fs.writeFile(path.join(pending, 'commit.txt'), 'tasks.txt\n');
    await fs.writeFile(taskFile, '');
    await start();
    await request('dashboard?ws=T-1', 'admin', undefined, 401);
    await login('admin', 'admin123');
    const repeat = await request('meetings/commit?ws=T-1', 'admin', {
      ...commit, commitKey: 'saved-meeting-fixture', tasks: [task, {...task, title: 'Budget 财务', department: 'Finance', assignee: ''}],
    });
    assert.equal(repeat.meetingId, created.meetingId);
    const approvalRetry = await request('work/review?ws=T-1', 'admin', approval);
    assert.equal(approvalRetry.submission.reviews.filter(item => item.kind === 'HUMAN').length, 1);
    const team = await request('dashboard?ws=T-1', 'admin');
    function findTask(value, title) {
      if (!value || typeof value !== 'object') return undefined;
      if (value.title === title && value.taskId) return value;
      for (const child of Object.values(value)) {
        const found = findTask(child, title);
        if (found) return found;
      }
    }
    const saved = findTask(team, task.title);
    assert.ok(saved, 'Persisted task missing');
    assert.equal(saved.status, 'COMPLETED');
    assert.equal(saved.assignee, 'staff');
    assert.equal(saved.dueDate, task.dueDate);
    const history = await request('meetings?ws=T-1', 'admin');
    assert.ok(history.meetings.some(item => item.title === commit.title && item.rawTranscript === transcript));
    assert.ok(!history.meetings.some(item => item.title === 'Personal fixture' || item.title === 'Full department'));
    const privateHistory = await request('meetings?ws=' + personal, 'admin');
    assert.deepEqual(privateHistory.meetings.map(item => item.title), ['Personal fixture']);
    await stop();
    await fs.appendFile(path.join(dir, 'config.txt'), 'SESSION_TTL_SECONDS=1' + String.fromCharCode(10));
    await start();
    await login('admin', 'admin123');
    await new Promise(resolve => setTimeout(resolve, 1100));
    await request('session', 'admin', undefined, 401);
    await stop(['1', 'staff', 'staff123', '1', '4', created.meetingId, '0', '0', ''].join(String.fromCharCode(10)));
    assert.match(output, /Siapkan poster 海报/);
    assert.doesNotMatch(output, /Budget|InvalidCredentialsException/);
    assert.match(output, /Goodbye/);
    console.log('Passed write-failure rollback, journal recovery after restart, and idempotent meeting and human approval retries.');
    console.log('Passed session issuance, expiry, logout, guest restrictions, restart revocation, companion origin, and server-derived identity.');
    console.log('Passed alternate port, Scanner sign-in, board and meeting history, offline analysis, workspace routing, capacity, department isolation, and UTF-8 / owner / date persistence after restart.');
  } finally {
    await stop();
    await fs.rm(dir, { recursive: true, force: true });
  }
}

/* Two recorder entry points use the same constraints and tab-only audio policy. */
async function checkRecordingInputs() {
  for (const file of ['frontend/live-asr.js', 'chrome-extension/live-asr.js']) {
    const script = await fs.readFile(path.join(__dirname, '..', file), 'utf8');
    let micOptions;
    let displayOptions;
    let shared;
    const mediaDevices = {
      getUserMedia: async options => { micOptions = options; },
      getDisplayMedia: async options => { displayOptions = options; return shared; },
    };
    const { openRecordingMicrophone, captureMeetingTabAudio } = vm.runInNewContext(
      script + '\n({ openRecordingMicrophone, captureMeetingTabAudio })', { navigator: { mediaDevices } });
    await openRecordingMicrophone();
    assert.deepEqual(structuredClone(micOptions.audio), {
      echoCancellation: true, noiseSuppression: true, autoGainControl: true,
    });

    function stream(surface, audioState) {
      const video = { readyState: 'live', getSettings: () => ({ displaySurface: surface }),
        stop() { this.readyState = 'ended'; } };
      const audio = audioState ? { readyState: audioState, stop() { this.readyState = 'ended'; } } : null;
      let videoTracks = [video];
      const audioTracks = audio ? [audio] : [];
      return { video, audio, getVideoTracks: () => videoTracks, getAudioTracks: () => audioTracks,
        getTracks: () => [...videoTracks, ...audioTracks], removeTrack() { videoTracks = []; } };
    }
    shared = stream('browser', 'live');
    assert.equal(await captureMeetingTabAudio(), shared);
    assert.equal(displayOptions.audio.suppressLocalAudioPlayback, false);
    assert.equal(displayOptions.systemAudio, 'exclude');
    assert.equal(displayOptions.windowAudio, 'exclude');
    assert.equal(shared.video.readyState, 'ended');
    assert.deepEqual(shared.getTracks(), [shared.audio]);
    assert.equal(shared.audio.readyState, 'live');

    for (const candidate of [stream('monitor', 'live'), stream('window', 'live'),
      stream('browser', null), stream('browser', 'ended')]) {
      shared = candidate;
      assert.equal(await captureMeetingTabAudio(), null);
      assert.ok(shared.getTracks().every(track => track.readyState === 'ended'));
    }
  }
  console.log('Passed microphone processing, local playback, tab audio, and rejected surface cleanup for both recorders.');
}

/* Exercise the extension permission page with the three Chrome permission outcomes. */
async function checkMicrophonePermissionPage() {
  const script = await fs.readFile(path.join(__dirname, '../chrome-extension/microphone-permission.js'), 'utf8');
  const flush = () => new Promise(resolve => setImmediate(resolve));
  const origin = 'chrome-extension://minitai-fixture';
  const elements = Object.fromEntries(['Title', 'Status', 'Retry', 'Settings'].map(suffix => [
    'micPermission' + suffix, { addEventListener(_event, handler) { this.click = handler; } },
  ]));
  let state = 'denied';
  let trackStopped = false;
  const events = [];
  vm.runInNewContext(script, {
    URLSearchParams, location: { search: '?lang=en', origin },
    document: { documentElement: {}, getElementById: id => elements[id] },
    microphonePermissionState: async () => state,
    async openRecordingMicrophone() {
      if (state !== 'granted') throw new DOMException('Permission denied', 'NotAllowedError');
      return { getTracks: () => [{ stop() { trackStopped = true; } }] };
    },
    chrome: { tabs: {
      getCurrent: async () => ({ id: 2, active: true, openerTabId: 1 }),
      create: async ({ url }) => { events.push(url); },
      update: async id => { events.push(['focus', id, trackStopped]); },
      remove: async id => { events.push(['close', id]); },
    } },
  });
  await flush();
  assert.equal(elements.micPermissionSettings.hidden, false);
  assert.match(elements.micPermissionStatus.textContent, /blocked/);
  elements.micPermissionSettings.click();
  assert.equal(events[0], 'chrome://settings/content/siteDetails?site=' + encodeURIComponent(origin));

  state = 'prompt';
  await elements.micPermissionRetry.click();
  assert.equal(elements.micPermissionSettings.hidden, true);
  assert.equal(elements.micPermissionRetry.hidden, false);
  assert.equal(trackStopped, false);
  assert.equal(events.length, 1);

  state = 'granted';
  await elements.micPermissionRetry.click();
  assert.match(elements.micPermissionStatus.textContent, /granted/);
  assert.deepEqual(events.slice(1), [['focus', 1, true], ['close', 2]]);
  console.log('Passed extension microphone permission retry, settings, track cleanup, and return to the meeting.');
}

/* Exercise the actual bridge script with disposable Chrome storage and a local page session. */
async function checkHandoff(user) {
  const script = await fs.readFile(path.join(__dirname, '../chrome-extension/handoff.js'), 'utf8');
  const origin = 'http://localhost:8090';
  const key = 'minitai.extensionHandoff';
  const panelKey = 'minitai.panelDraft.admin:T-1';
  const id = 'synthetic-handoff-id';
  const store = {
    'minitai.extensionUser': { at: Date.now(), user },
    [key]: { id, owner: 'admin', workspace: 'T-1', transcript: 'Finance to check the budget.', at: Date.now() },
    [panelKey]: { id },
  };
  async function run(username) {
    const posted = [];
    const listeners = {};
    const window = {
      addEventListener: (name, listener) => { listeners[name] = listener; },
      postMessage: (message, target) => { assert.equal(target, origin); posted.push(message); },
    };
    const chrome = {
      runtime: { getManifest: () => ({ version: '1.0' }), sendMessage: async () => {}, onMessage: { addListener() {} } },
      storage: { local: {
        async get(keys) {
          return Object.fromEntries([keys].flat().filter(name => store[name]).map(name => [name, store[name]]));
        },
        async remove(name) { delete store[name]; },
      } },
    };
    const localStorage = {
      getItem: name => name === 'minitai.user' ? JSON.stringify({ username, sessionToken: user.sessionToken }) : null,
    };
    vm.runInNewContext(script, { window, chrome, localStorage, URLSearchParams,
      document: { readyState: 'complete', documentElement: { dataset: {} } },
      location: { origin, search: '?fromExtension=' + id },
    });
    await new Promise(resolve => setImmediate(resolve));
    return { posted, async send(type) {
      await listeners.message({ source: window, origin, data: { type, id, owner: 'admin', workspace: 'T-1' } });
    } };
  }
  const other = await run('staff');
  assert.ok(!other.posted.some(message => message.type === 'TRANSCRIPT_HANDOFF'));
  const owner = await run('admin');
  assert.equal(owner.posted.find(message => message.type === 'TRANSCRIPT_HANDOFF')?.id, id);
  await owner.send('MINITAI_HANDOFF_RECEIVED');
  assert.equal(store[key], undefined);
  await owner.send('MINITAI_DRAFT_DONE');
  assert.equal(store[panelKey], undefined);
}

test().catch(error => { console.error(error); process.exitCode = 1; });
