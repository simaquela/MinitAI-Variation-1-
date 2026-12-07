/* MinitAI side panel: the Workspace tab.
 * Hand in the work for a task, see the ILMU AI review (score, criteria checks,
 * suggestions), send it on, and (managers) approve or return work and set the
 * review criteria of a department. Every rule, check and AI call is in the
 * Java backend (/api/work/*, /api/criteria); this file only shows the JSON
 * and sends what the person typed. Loaded after sidepanel.js and uses its
 * globals: API_BASE, panelUser, panelLang, tt, SP_I18N, escapeHtml,
 * showToastPanel, renderUser. */

(() => {
  const WORK_I18N = {
    en: {
      'tab.meeting': 'Meeting',
      'tab.work': 'Workspace',
      'work.ws': 'Workspace',
      'work.mine': 'My work',
      'work.queue': 'To review',
      'work.criteria': 'Review criteria',
      'work.hint': 'Hand in the work for a task here. ILMU AI checks it first, then a manager approves it and the task is done.',
      'work.loading': 'Loading…',
      'work.offline': 'Cannot reach the MinitAI server on localhost:8090.',
      'work.none': 'No open tasks for you here. Unassigned tasks also appear in this list.',
      'work.due': 'due {date}',
      'work.free': 'unassigned, yours when you submit',
      'st.none': 'Not handed in',
      'st.AI_CHECKING': 'AI checking',
      'st.AI_RETURNED': 'Changes needed (AI)',
      'st.WAITING_REVIEW': 'Waiting for reviewer',
      'st.RETURNED': 'Returned by reviewer',
      'st.APPROVED': 'Approved',
      'st.SUPERSEDED': 'Replaced',
      'd.back': '← All my work',
      'd.task': 'Task',
      'd.notes': 'How to do it',
      'd.standard': 'What the reviewers check',
      'd.standardNone': 'No criteria saved for this department yet. The AI uses general ones: the task is done as asked, the result is explained, and there is evidence.',
      'd.latest': 'Latest feedback',
      'd.your': 'Your submission (attempt {n})',
      'd.new': 'Hand in your work',
      'd.again': 'Hand in a revised version',
      'd.contentPh': 'What did you do, what is the result, where is it? Paste the text of the work or describe it.',
      'd.link': 'Link (optional)',
      'd.linkPh': 'https://… link to the file or document',
      'd.file': 'Load a .txt / .md file',
      'd.submit': 'Submit for review',
      'd.submitting': 'ILMU AI is reviewing your work…',
      'd.forward': 'Send to a reviewer anyway',
      'd.forwardHint': 'Think the AI is wrong? A manager will see that you sent it on.',
      'd.waiting': 'Your work passed the AI check and is waiting for a manager. You can still replace it with a newer version.',
      'd.approved': 'Approved, this task is done.',
      'd.history': 'Earlier attempts ({n})',
      'r.ai': 'AI check',
      'r.score': '{score}/100 (pass mark {pass})',
      'r.offline': 'Checked offline by MinitAI (ILMU AI was unavailable).',
      'r.checks': 'Criteria',
      'r.suggestions': 'Suggestions',
      'r.feedback': 'Feedback',
      'r.approvedBy': 'Approved by {name}',
      'r.returnedBy': 'Returned by {name}',
      'r.forced': 'Sent on although the AI asked for changes',
      'q.none': 'Nothing is waiting for review.',
      'q.by': 'by {name}, attempt {n}, {time}',
      'q.fb': 'Feedback for {name}',
      'q.fbPh': 'What is good, what has to change',
      'q.sg': 'Suggestions, one per line (optional)',
      'q.approve': 'Approve, task done',
      'q.return': 'Return for changes',
      'q.approved': 'Approved. The task is now done.',
      'q.returned': 'Returned with your feedback.',
      'c.scope': 'Applies to',
      'c.all': 'Every department',
      'c.refs': 'Your references and rules',
      'c.refsPh': 'Paste a style guide, checklist, policy or examples of good work. ILMU AI combines them with what the meetings said.',
      'c.infer': '✦ Infer criteria with ILMU AI',
      'c.inferring': 'ILMU AI is reading your references and the meetings…',
      'c.list': 'Criteria (one per line, edit freely)',
      'c.save': 'Save criteria',
      'c.saved': 'Criteria saved. New submissions are checked against them.',
      'c.removed': 'Criteria removed. The AI uses general ones again.',
      'c.by': 'Saved by {name} on {time}',
      'c.ai': 'Drafted by ILMU AI, check it before saving.',
      'submitted.pass': 'Passed the AI check ({score}/100). A manager will review it.',
      'submitted.fail': 'The AI asked for changes ({score}/100). See the suggestions.',
      'forwarded': 'Sent to a reviewer.',
    },
    ms: {
      'tab.meeting': 'Mesyuarat',
      'tab.work': 'Ruang kerja',
      'work.ws': 'Ruang kerja',
      'work.mine': 'Kerja saya',
      'work.queue': 'Untuk disemak',
      'work.criteria': 'Kriteria semakan',
      'work.hint': 'Serahkan kerja bagi tugasan di sini. ILMU AI menyemaknya dahulu, kemudian pengurus meluluskannya dan tugasan selesai.',
      'work.loading': 'Memuatkan…',
      'work.offline': 'Tidak dapat menghubungi pelayan MinitAI di localhost:8090.',
      'work.none': 'Tiada tugasan terbuka untuk anda di sini. Tugasan tanpa pemilik juga dipaparkan.',
      'work.due': 'tarikh akhir {date}',
      'work.free': 'tiada pemilik, jadi milik anda apabila dihantar',
      'st.none': 'Belum diserahkan',
      'st.AI_CHECKING': 'AI sedang menyemak',
      'st.AI_RETURNED': 'Perlu dibaiki (AI)',
      'st.WAITING_REVIEW': 'Menunggu penyemak',
      'st.RETURNED': 'Dikembalikan penyemak',
      'st.APPROVED': 'Diluluskan',
      'st.SUPERSEDED': 'Diganti',
      'd.back': '← Semua kerja saya',
      'd.task': 'Tugasan',
      'd.notes': 'Cara melaksanakan',
      'd.standard': 'Apa yang disemak',
      'd.standardNone': 'Belum ada kriteria untuk jabatan ini. AI menggunakan kriteria umum: tugasan dibuat seperti diminta, hasil diterangkan, dan ada bukti.',
      'd.latest': 'Maklum balas terkini',
      'd.your': 'Serahan anda (cubaan {n})',
      'd.new': 'Serahkan kerja anda',
      'd.again': 'Serahkan versi yang dibaiki',
      'd.contentPh': 'Apa yang anda buat, apa hasilnya, di mana ia? Tampal teks kerja atau terangkan.',
      'd.link': 'Pautan (pilihan)',
      'd.linkPh': 'https://… pautan ke fail atau dokumen',
      'd.file': 'Muat fail .txt / .md',
      'd.submit': 'Hantar untuk semakan',
      'd.submitting': 'ILMU AI sedang menyemak kerja anda…',
      'd.forward': 'Hantar kepada penyemak juga',
      'd.forwardHint': 'Rasa AI silap? Pengurus akan nampak anda menghantarnya juga.',
      'd.waiting': 'Kerja anda lulus semakan AI dan menunggu pengurus. Anda masih boleh menggantikannya dengan versi baharu.',
      'd.approved': 'Diluluskan, tugasan ini selesai.',
      'd.history': 'Cubaan terdahulu ({n})',
      'r.ai': 'Semakan AI',
      'r.score': '{score}/100 (markah lulus {pass})',
      'r.offline': 'Disemak luar talian oleh MinitAI (ILMU AI tidak tersedia).',
      'r.checks': 'Kriteria',
      'r.suggestions': 'Cadangan',
      'r.feedback': 'Maklum balas',
      'r.approvedBy': 'Diluluskan oleh {name}',
      'r.returnedBy': 'Dikembalikan oleh {name}',
      'r.forced': 'Dihantar walaupun AI meminta pembaikan',
      'q.none': 'Tiada kerja menunggu semakan.',
      'q.by': 'oleh {name}, cubaan {n}, {time}',
      'q.fb': 'Maklum balas untuk {name}',
      'q.fbPh': 'Apa yang baik, apa yang perlu diubah',
      'q.sg': 'Cadangan, satu setiap baris (pilihan)',
      'q.approve': 'Luluskan, tugasan selesai',
      'q.return': 'Kembalikan untuk dibaiki',
      'q.approved': 'Diluluskan. Tugasan kini selesai.',
      'q.returned': 'Dikembalikan dengan maklum balas anda.',
      'c.scope': 'Untuk',
      'c.all': 'Semua jabatan',
      'c.refs': 'Rujukan dan peraturan anda',
      'c.refsPh': 'Tampal panduan gaya, senarai semak, polisi atau contoh kerja yang baik. ILMU AI menggabungkannya dengan isi mesyuarat.',
      'c.infer': '✦ Jana kriteria dengan ILMU AI',
      'c.inferring': 'ILMU AI sedang membaca rujukan dan mesyuarat…',
      'c.list': 'Kriteria (satu setiap baris, boleh diedit)',
      'c.save': 'Simpan kriteria',
      'c.saved': 'Kriteria disimpan. Serahan baharu disemak berdasarkannya.',
      'c.removed': 'Kriteria dibuang. AI kembali menggunakan kriteria umum.',
      'c.by': 'Disimpan oleh {name} pada {time}',
      'c.ai': 'Draf oleh ILMU AI, semak sebelum menyimpan.',
      'submitted.pass': 'Lulus semakan AI ({score}/100). Pengurus akan menyemaknya.',
      'submitted.fail': 'AI meminta pembaikan ({score}/100). Lihat cadangan.',
      'forwarded': 'Dihantar kepada penyemak.',
    },
    zh: {
      'tab.meeting': '会议',
      'tab.work': '工作区',
      'work.ws': '工作区',
      'work.mine': '我的工作',
      'work.queue': '待审核',
      'work.criteria': '审核标准',
      'work.hint': '在这里提交任务成果。ILMU AI 先审核，再由主管批准，任务才算完成。',
      'work.loading': '加载中…',
      'work.offline': '无法连接 localhost:8090 上的 MinitAI 服务器。',
      'work.none': '这里没有你的待办任务。未指派的任务也会显示在这里。',
      'work.due': '截止 {date}',
      'work.free': '未指派，提交后归你',
      'st.none': '未提交',
      'st.AI_CHECKING': 'AI 审核中',
      'st.AI_RETURNED': '需修改（AI）',
      'st.WAITING_REVIEW': '等待主管审核',
      'st.RETURNED': '主管退回',
      'st.APPROVED': '已批准',
      'st.SUPERSEDED': '已被新版本取代',
      'd.back': '← 我的全部工作',
      'd.task': '任务',
      'd.notes': '操作说明',
      'd.standard': '审核标准',
      'd.standardNone': '这个部门还没有保存审核标准。AI 会用通用标准：按要求完成、说明结果、附上证据。',
      'd.latest': '最新反馈',
      'd.your': '你的提交（第 {n} 次）',
      'd.new': '提交你的成果',
      'd.again': '提交修改后的版本',
      'd.contentPh': '你做了什么、结果如何、成果在哪里？可以粘贴成果内容或进行描述。',
      'd.link': '链接（可选）',
      'd.linkPh': 'https://… 文件或文档链接',
      'd.file': '载入 .txt / .md 文件',
      'd.submit': '提交审核',
      'd.submitting': 'ILMU AI 正在审核你的成果…',
      'd.forward': '仍然提交给主管',
      'd.forwardHint': '觉得 AI 判断有误？主管会看到你是坚持提交的。',
      'd.waiting': '你的成果已通过 AI 审核，正在等待主管。你仍可以用新版本替换。',
      'd.approved': '已批准，任务完成。',
      'd.history': '之前的提交（{n}）',
      'r.ai': 'AI 审核',
      'r.score': '{score}/100（及格线 {pass}）',
      'r.offline': '由 MinitAI 离线检查（ILMU AI 不可用）。',
      'r.checks': '标准',
      'r.suggestions': '修改建议',
      'r.feedback': '评价',
      'r.approvedBy': '{name} 已批准',
      'r.returnedBy': '{name} 退回修改',
      'r.forced': 'AI 要求修改，但提交者坚持提交',
      'q.none': '没有待审核的成果。',
      'q.by': '{name}，第 {n} 次，{time}',
      'q.fb': '给 {name} 的评价',
      'q.fbPh': '哪里做得好，哪里需要修改',
      'q.sg': '修改建议，每行一条（可选）',
      'q.approve': '批准，任务完成',
      'q.return': '退回修改',
      'q.approved': '已批准，任务已完成。',
      'q.returned': '已附上你的评价退回。',
      'c.scope': '适用于',
      'c.all': '所有部门',
      'c.refs': '你的参考资料和规则',
      'c.refsPh': '粘贴风格指南、检查清单、制度或优秀成果示例。ILMU AI 会结合会议内容推断标准。',
      'c.infer': '✦ 用 ILMU AI 推断审核标准',
      'c.inferring': 'ILMU AI 正在阅读你的资料和会议内容…',
      'c.list': '审核标准（每行一条，可自由修改）',
      'c.save': '保存标准',
      'c.saved': '标准已保存，新的提交会按它审核。',
      'c.removed': '标准已删除，AI 改回使用通用标准。',
      'c.by': '{name} 于 {time} 保存',
      'c.ai': 'ILMU AI 起草，保存前请检查。',
      'submitted.pass': '已通过 AI 审核（{score}/100），等待主管审核。',
      'submitted.fail': 'AI 要求修改（{score}/100），请查看建议。',
      'forwarded': '已提交给主管。',
    },
  };
  for (const lang in WORK_I18N) SP_I18N[lang] = Object.assign(SP_I18N[lang] || {}, WORK_I18N[lang]);

  const $ = (id) => document.getElementById(id);
  const esc = (s) => escapeHtml(s == null ? '' : String(s));
  const state = { view: 'meeting', ws: '', pane: 'mine', taskId: '', canReview: false, scopes: [], criteria: [] };

  // ---------------- API ----------------

  async function api(path, opts = {}) {
    const res = await fetch(API_BASE + path, opts);
    const data = await res.json().catch(() => ({}));
    if (!res.ok || data.ok === false) {
      const err = new Error(data.message || ('HTTP ' + res.status));
      err.exception = data.exception;
      throw err;
    }
    return data;
  }
  const q = (extra = '') => `?username=${encodeURIComponent(panelUser.username)}&ws=${encodeURIComponent(state.ws)}${extra}`;
  const post = (path, body) => api(path + `?ws=${encodeURIComponent(state.ws)}`, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify(Object.assign({ username: panelUser.username }, body)),
  });

  // ---------------- tabs ----------------

  function showView(view) {
    state.view = view;
    $('meetingView').hidden = view !== 'meeting';
    $('workView').hidden = view !== 'work';
    document.querySelectorAll('.sp-tab').forEach((b) => {
      const on = b.dataset.view === view;
      b.classList.toggle('is-active', on);
      b.setAttribute('aria-selected', on ? 'true' : 'false');
    });
    if (view === 'work') loadWorkspaces();
  }
  document.querySelectorAll('.sp-tab').forEach((b) => b.addEventListener('click', () => showView(b.dataset.view)));

  // the tabs only make sense when signed in: wrap renderUser from sidepanel.js
  const baseRenderUser = renderUser;
  let shownUser = null;
  renderUser = function () {
    baseRenderUser();
    const signedIn = !!panelUser;
    const who = signedIn ? panelUser.username : null;
    if (who !== shownUser) { // another account: start from its own default workspace
      shownUser = who;
      Object.assign(state, { ws: '', pane: 'mine', taskId: '', canReview: false });
    }
    $('viewTabs').hidden = !signedIn;
    if (!signedIn && state.view === 'work') showView('meeting');
    if (signedIn) refreshBadge();
  };

  function showPane(pane) {
    state.pane = pane;
    document.querySelectorAll('.sp-seg__btn').forEach((b) => b.classList.toggle('is-active', b.dataset.pane === pane));
    $('paneMine').hidden = pane !== 'mine';
    $('paneQueue').hidden = pane !== 'queue';
    $('paneCriteria').hidden = pane !== 'criteria';
    if (pane === 'mine') (state.taskId ? openTask(state.taskId) : loadMine());
    if (pane === 'queue') loadQueue();
    if (pane === 'criteria') loadCriteria();
  }
  document.querySelectorAll('.sp-seg__btn').forEach((b) => b.addEventListener('click', () => {
    if (b.dataset.pane === 'mine') state.taskId = '';
    showPane(b.dataset.pane);
  }));

  // ---------------- workspaces ----------------

  async function loadWorkspaces() {
    if (!panelUser) return;
    const sel = $('workWs');
    try {
      const data = await api(`/api/workspaces?username=${encodeURIComponent(panelUser.username)}`);
      const list = (data.workspaces || []).filter((w) => w.kind !== 'SAMPLE' || data.workspaces.length === 1);
      if (!state.ws || !list.some((w) => w.id === state.ws)) state.ws = data.defaultWorkspace || (list[0] && list[0].id) || '';
      const current = list.find((w) => w.id === state.ws);
      setReviewer(!!(current && current.canManage));
      if (!state.canReview && state.pane !== 'mine') state.pane = 'mine';
      sel.innerHTML = list.map((w) => `<option value="${esc(w.id)}"${w.id === state.ws ? ' selected' : ''}>${esc(w.name)}</option>`).join('');
      showPane(state.pane);
    } catch {
      $('paneMine').innerHTML = `<div class="sp-error">${esc(tt('work.offline'))}</div>`;
    }
  }
  $('workWs').addEventListener('change', () => {
    state.ws = $('workWs').value;
    state.taskId = '';
    state.pane = 'mine';
    loadWorkspaces();
  });

  /** Shows the manager-only buttons when the workspace says this user may review. */
  function setReviewer(can) {
    state.canReview = can;
    $('segQueue').hidden = !can;
    $('segCriteria').hidden = !can;
  }

  async function refreshBadge() {
    if (!panelUser) return;
    try {
      const data = await api(`/api/work${q()}`);
      if (!state.ws) state.ws = data.workspace && data.workspace.id;
      const badge = $('workBadge');
      badge.hidden = !data.waiting;
      badge.textContent = data.waiting || 0;
    } catch { /* server offline: no badge */ }
  }

  // ---------------- shared rendering ----------------

  function stateClass(status) {
    if (status === 'APPROVED') return 'sp-state--ok';
    if (status === 'WAITING_REVIEW') return 'sp-state--wait';
    if (status === 'AI_RETURNED' || status === 'RETURNED') return 'sp-state--fix';
    if (status === 'AI_CHECKING') return 'sp-state--busy';
    return '';
  }
  function statePill(status) {
    return `<span class="sp-state ${stateClass(status)}">${esc(tt(status ? 'st.' + status : 'st.none'))}</span>`;
  }

  function reviewHtml(r) {
    const pass = r.passed ? 'sp-review--pass' : 'sp-review--fail';
    let head;
    if (r.kind === 'AI') {
      head = `${esc(tt('r.ai'))}: <span class="sp-score">${esc(tt('r.score', { score: r.score, pass: r.passScore }))}</span>`;
    } else {
      head = esc(tt(r.passed ? 'r.approvedBy' : 'r.returnedBy', { name: r.reviewerName || r.reviewer }));
    }
    let html = `<div class="sp-review ${pass}"><div class="sp-review__head">${head}</div>`
      + `<div class="sp-review__by">${esc(r.timestamp)}</div>`;
    if (r.kind === 'AI' && r.aiSource === 'OFFLINE_FALLBACK') html += `<div class="sp-note">${esc(tt('r.offline'))}</div>`;
    if (r.feedback) html += `<div class="sp-section-label">${esc(tt('r.feedback'))}</div><div class="sp-text">${esc(r.feedback)}</div>`;
    if (r.checks && r.checks.length) {
      html += `<div class="sp-section-label">${esc(tt('r.checks'))}</div><ul class="sp-checks">`
        + r.checks.map((c) => `<li class="${c.ok ? 'is-ok' : 'is-miss'}">${esc(c.text)}</li>`).join('') + '</ul>';
    }
    if (r.suggestions && r.suggestions.length) {
      html += `<div class="sp-section-label">${esc(tt('r.suggestions'))}</div><ul class="sp-suggest">`
        + r.suggestions.map((s) => `<li>${esc(s)}</li>`).join('') + '</ul>';
    }
    return html + '</div>';
  }

  function workHtml(sub) {
    let html = `<div class="sp-text">${esc(sub.content)}</div>`;
    if (sub.link) html += `<div style="margin-top:6px"><a class="sp-link" href="${esc(sub.link)}" target="_blank" rel="noopener noreferrer">${esc(sub.link)}</a></div>`;
    if (sub.forced) html += `<div class="sp-note">${esc(tt('r.forced'))}</div>`;
    return html;
  }

  const fail = (el, e) => { el.innerHTML = `<div class="sp-error">${esc(e.message || tt('work.offline'))}</div>`; };

  // ---------------- My work ----------------

  async function loadMine() {
    const pane = $('paneMine');
    pane.innerHTML = `<div class="sp-empty">${esc(tt('work.loading'))}</div>`;
    try {
      const data = await api(`/api/work${q()}`);
      setReviewer(!!data.canReview);
      $('queueBadge').textContent = data.waiting || 0;
      $('workBadge').hidden = !data.waiting;
      $('workBadge').textContent = data.waiting || 0;
      const tasks = data.tasks || [];
      if (!tasks.length) {
        pane.innerHTML = `<div class="sp-empty">${esc(tt('work.none'))}</div>`;
        return;
      }
      pane.innerHTML = tasks.map((t) => `
        <div class="sp-work">
          <button type="button" class="sp-work__open" data-task="${esc(t.taskId)}">
            <div class="sp-work__head">
              <div class="sp-work__title">${esc(t.title)}</div>
              ${statePill(t.reviewStatus)}
            </div>
            <div class="sp-work__meta">${esc(t.taskId)} · ${esc(t.department)} · ${esc(tt('work.due', { date: t.dueDate || '-' }))}${t.assignee ? '' : ' · ' + esc(tt('work.free'))}</div>
          </button>
        </div>`).join('');
      pane.querySelectorAll('[data-task]').forEach((b) => b.addEventListener('click', () => openTask(b.dataset.task)));
    } catch (e) {
      fail(pane, e);
    }
  }

  async function openTask(taskId) {
    state.taskId = taskId;
    const pane = $('paneMine');
    pane.innerHTML = `<div class="sp-empty">${esc(tt('work.loading'))}</div>`;
    let data;
    try {
      data = await api(`/api/work/task${q('&taskId=' + encodeURIComponent(taskId))}`);
    } catch (e) {
      fail(pane, e);
      return;
    }
    const t = data.task;
    const subs = data.submissions || [];
    const latest = subs[0];
    let html = `<button type="button" class="sp-back" id="workBack">${esc(tt('d.back'))}</button>`;
    html += `<div class="sp-work"><div class="sp-work__head"><div class="sp-work__title">${esc(t.title)}</div>${statePill(t.reviewStatus)}</div>`
      + `<div class="sp-work__meta">${esc(t.taskId)} · ${esc(t.department)} · ${esc(tt('work.due', { date: t.dueDate || '-' }))}</div>`;
    if (t.description) html += `<div class="sp-text" style="margin-top:6px">${esc(t.description)}</div>`;
    if (t.notes) html += `<div class="sp-section-label">${esc(tt('d.notes'))}</div><div class="sp-text">${esc(t.notes)}</div>`;
    html += `<div class="sp-section-label">${esc(tt('d.standard'))}</div>`;
    if (data.criteria && data.criteria.criteria) {
      html += '<ul class="sp-suggest">' + data.criteria.criteria.split('\n').filter((l) => l.trim())
        .map((l) => `<li>${esc(l.replace(/^\s*[-*]\s*/, ''))}</li>`).join('') + '</ul>';
    } else {
      html += `<div class="sp-hint">${esc(tt('d.standardNone'))}</div>`;
    }
    html += '</div>';

    if (latest) {
      html += `<div class="sp-work"><div class="sp-work__head"><div class="sp-work__title">${esc(tt('d.your', { n: latest.attempt }))}</div>${statePill(latest.status)}</div>`
        + `<div class="sp-work__meta">${esc(latest.submittedAt)}</div>` + workHtml(latest);
      (latest.reviews || []).slice().reverse().forEach((r) => { html += reviewHtml(r); });
      if (latest.status === 'WAITING_REVIEW') html += `<div class="sp-hint" style="margin-top:8px">${esc(tt('d.waiting'))}</div>`;
      if (latest.status === 'APPROVED') html += `<div class="sp-hint" style="margin-top:8px">${esc(tt('d.approved'))}</div>`;
      if (latest.status === 'AI_RETURNED' && latest.username === panelUser.username) {
        html += `<button type="button" class="sp-btn sp-btn--block" id="workForward" style="margin-top:8px">${esc(tt('d.forward'))}</button>`
          + `<div class="sp-hint" style="margin-top:4px">${esc(tt('d.forwardHint'))}</div>`;
      }
      html += '</div>';
    }

    if (data.canSubmit) {
      html += `<div class="sp-work"><div class="sp-work__title">${esc(tt(latest ? 'd.again' : 'd.new'))}</div>
        <textarea class="sp-textarea" id="workContent" style="margin-top:8px" placeholder="${esc(tt('d.contentPh'))}"></textarea>
        <label class="sp-field-row" style="margin-top:8px"><span class="sp-field-label">${esc(tt('d.link'))}</span>
          <input class="sp-input" id="workLink" type="url" placeholder="${esc(tt('d.linkPh'))}" /></label>
        <label class="sp-btn sp-btn--ghost sp-btn--block" style="display:block;text-align:center">${esc(tt('d.file'))}
          <input type="file" id="workFile" accept=".txt,.md,.csv,text/plain" hidden /></label>
        <button type="button" class="sp-btn sp-btn--primary sp-btn--block" id="workSubmit">${esc(tt('d.submit'))}</button>
        <div class="sp-error sp-error--hidden" id="workError"></div>
      </div>`;
    }

    if (subs.length > 1) {
      html += `<details class="sp-details"><summary>${esc(tt('d.history', { n: subs.length - 1 }))}</summary>`
        + subs.slice(1).map((s) => `<div class="sp-work"><div class="sp-work__head"><div class="sp-work__title">${esc(tt('d.your', { n: s.attempt }))}</div>${statePill(s.status)}</div>`
          + `<div class="sp-work__meta">${esc(s.submittedAt)}</div>${workHtml(s)}${(s.reviews || []).map(reviewHtml).join('')}</div>`).join('')
        + '</details>';
    }
    pane.innerHTML = html;

    $('workBack').addEventListener('click', () => { state.taskId = ''; loadMine(); });
    const fwd = $('workForward');
    if (fwd) fwd.addEventListener('click', async () => {
      fwd.disabled = true;
      try {
        await post('/api/work/forward', { submissionId: latest.id });
        showToastPanel(tt('forwarded'));
        openTask(taskId);
      } catch (e) {
        fwd.disabled = false;
        showToastPanel(e.message);
      }
    });
    const file = $('workFile');
    if (file) file.addEventListener('change', async () => {
      const f = file.files && file.files[0];
      if (f) $('workContent').value = (await f.text()).slice(0, 8000);
    });
    const btn = $('workSubmit');
    if (btn) btn.addEventListener('click', async () => {
      const err = $('workError');
      err.classList.add('sp-error--hidden');
      btn.disabled = true;
      btn.textContent = tt('d.submitting');
      try {
        const res = await post('/api/work/submit', {
          taskId, content: $('workContent').value, link: $('workLink').value, lang: panelLang,
        });
        const ai = (res.submission.reviews || [])[0];
        if (ai) showToastPanel(tt(ai.passed ? 'submitted.pass' : 'submitted.fail', { score: ai.score }));
        openTask(taskId);
      } catch (e) {
        err.textContent = e.message;
        err.classList.remove('sp-error--hidden');
        btn.disabled = false;
        btn.textContent = tt('d.submit');
      }
    });
  }

  // ---------------- Review queue (managers) ----------------

  async function loadQueue() {
    const pane = $('paneQueue');
    pane.innerHTML = `<div class="sp-empty">${esc(tt('work.loading'))}</div>`;
    try {
      const data = await api(`/api/work/queue${q()}`);
      const list = data.queue || [];
      $('queueBadge').textContent = list.length;
      $('workBadge').hidden = !list.length;
      $('workBadge').textContent = list.length;
      if (!list.length) {
        pane.innerHTML = `<div class="sp-empty">${esc(tt('q.none'))}</div>`;
        return;
      }
      pane.innerHTML = list.map((s) => `
        <div class="sp-work" data-sub="${esc(s.id)}">
          <div class="sp-work__head"><div class="sp-work__title">${esc(s.task ? s.task.title : s.taskId)}</div>${statePill(s.status)}</div>
          <div class="sp-work__meta">${esc(s.taskId)}${s.task ? ' · ' + esc(s.task.department) : ''} · ${esc(tt('q.by', { name: s.name, n: s.attempt, time: s.submittedAt }))}</div>
          <div style="margin-top:8px">${workHtml(s)}</div>
          ${(s.reviews || []).map(reviewHtml).join('')}
          <div class="sp-section-label">${esc(tt('q.fb', { name: s.name }))}</div>
          <textarea class="sp-textarea" data-f="fb" style="min-height:60px" placeholder="${esc(tt('q.fbPh'))}"></textarea>
          <div class="sp-section-label">${esc(tt('q.sg'))}</div>
          <textarea class="sp-textarea" data-f="sg" style="min-height:50px"></textarea>
          <div class="sp-row-btns">
            <button type="button" class="sp-btn sp-btn--danger" data-act="return">${esc(tt('q.return'))}</button>
            <button type="button" class="sp-btn sp-btn--primary" data-act="approve">${esc(tt('q.approve'))}</button>
          </div>
          <div class="sp-error sp-error--hidden" data-f="err"></div>
        </div>`).join('');
      pane.querySelectorAll('[data-sub]').forEach((card) => {
        card.querySelectorAll('[data-act]').forEach((b) => b.addEventListener('click', async () => {
          const approve = b.dataset.act === 'approve';
          const err = card.querySelector('[data-f="err"]');
          err.classList.add('sp-error--hidden');
          b.disabled = true;
          try {
            await post('/api/work/review', {
              submissionId: card.dataset.sub, approve,
              feedback: card.querySelector('[data-f="fb"]').value,
              suggestions: card.querySelector('[data-f="sg"]').value,
            });
            showToastPanel(tt(approve ? 'q.approved' : 'q.returned'));
            loadQueue();
          } catch (e) {
            err.textContent = e.message;
            err.classList.remove('sp-error--hidden');
            b.disabled = false;
          }
        }));
      });
    } catch (e) {
      fail(pane, e);
    }
  }

  // ---------------- Review criteria (managers) ----------------

  async function loadCriteria() {
    const pane = $('paneCriteria');
    pane.innerHTML = `<div class="sp-empty">${esc(tt('work.loading'))}</div>`;
    try {
      const data = await api(`/api/criteria${q()}`);
      state.scopes = data.scopes || ['ALL'];
      state.criteria = data.criteria || [];
      pane.innerHTML = `<div class="sp-work">
        <label class="sp-field-row"><span class="sp-field-label">${esc(tt('c.scope'))}</span>
          <select class="sp-select" id="critScope">${state.scopes.map((s) =>
            `<option value="${esc(s)}">${esc(s === 'ALL' ? tt('c.all') : s)}</option>`).join('')}</select></label>
        <div class="sp-section-label">${esc(tt('c.refs'))}</div>
        <textarea class="sp-textarea" id="critRefs" style="min-height:100px" placeholder="${esc(tt('c.refsPh'))}"></textarea>
        <label class="sp-btn sp-btn--ghost sp-btn--block" style="display:block;text-align:center;margin-top:6px">${esc(tt('d.file'))}
          <input type="file" id="critFile" accept=".txt,.md,.csv,text/plain" hidden /></label>
        <button type="button" class="sp-btn sp-btn--block" id="critInfer">${esc(tt('c.infer'))}</button>
        <div class="sp-section-label">${esc(tt('c.list'))}</div>
        <textarea class="sp-textarea" id="critList" style="min-height:120px"></textarea>
        <div class="sp-hint" id="critInfo"></div>
        <button type="button" class="sp-btn sp-btn--primary sp-btn--block" id="critSave" style="margin-top:8px">${esc(tt('c.save'))}</button>
        <div class="sp-error sp-error--hidden" id="critError"></div>
      </div>`;
      let source = 'MANUAL';
      const fill = () => {
        const scope = $('critScope').value;
        const saved = state.criteria.find((c) => c.scope.toLowerCase() === scope.toLowerCase());
        $('critRefs').value = saved ? saved.references : '';
        $('critList').value = saved ? saved.criteria : '';
        $('critInfo').textContent = saved ? tt('c.by', { name: saved.updatedBy, time: saved.updatedAt }) : '';
        source = saved ? saved.source : 'MANUAL';
      };
      fill();
      $('critScope').addEventListener('change', fill);
      $('critList').addEventListener('input', () => { source = 'MANUAL'; });
      $('critFile').addEventListener('change', async () => {
        const f = $('critFile').files && $('critFile').files[0];
        if (f) $('critRefs').value = (await f.text()).slice(0, 6000);
      });
      const showErr = (m) => { $('critError').textContent = m; $('critError').classList.remove('sp-error--hidden'); };
      $('critInfer').addEventListener('click', async () => {
        const b = $('critInfer');
        $('critError').classList.add('sp-error--hidden');
        b.disabled = true;
        b.textContent = tt('c.inferring');
        try {
          const r = await post('/api/criteria/draft', { scope: $('critScope').value, references: $('critRefs').value, lang: panelLang });
          $('critList').value = r.criteria;
          source = r.aiSource;
          $('critInfo').textContent = r.fallbackMessage || tt('c.ai');
        } catch (e) {
          showErr(e.message);
        } finally {
          b.disabled = false;
          b.textContent = tt('c.infer');
        }
      });
      $('critSave').addEventListener('click', async () => {
        $('critError').classList.add('sp-error--hidden');
        try {
          const r = await post('/api/criteria', {
            scope: $('critScope').value, references: $('critRefs').value, criteria: $('critList').value, source,
          });
          showToastPanel(tt(r.removed ? 'c.removed' : 'c.saved'));
          const keep = $('critScope').value;
          await loadCriteria();
          $('critScope').value = keep;
          $('critScope').dispatchEvent(new Event('change'));
        } catch (e) {
          showErr(e.message);
        }
      });
    } catch (e) {
      fail(pane, e);
    }
  }

  // re-render the open pane when the language changes
  window.addEventListener('minitai:panellangchange', () => {
    if (state.view === 'work') showPane(state.pane);
  });

  applyPanelLang(); // translate the tab labels added by this file
  renderUser();
})();
