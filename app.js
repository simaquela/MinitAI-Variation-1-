/* ============================================================
   MinitAI — shared app shell, state, and screen interactions
   ============================================================ */

/* ---------- Light / Dark theme engine ----------
 * The theme is a data-theme attribute on <html> (localStorage
 * 'minitai.theme': 'light' | 'dark'). Applied as early as possible
 * so the first paint already matches the saved preference. */
const MinitAITheme = {
  theme: (localStorage.getItem('minitai.theme') === 'dark') ? 'dark' : 'light',

  apply() {
    document.documentElement.setAttribute('data-theme', this.theme);
  },

  setTheme(theme) {
    this.theme = theme === 'dark' ? 'dark' : 'light';
    localStorage.setItem('minitai.theme', this.theme);
    this.apply();
    window.dispatchEvent(new CustomEvent('minitai:themechange', { detail: { theme: this.theme } }));
  },

  /* Switching theme: a circle of the new theme grows from the button that was
   * pressed (View Transitions API). Plain switch when unsupported or reduced motion. */
  toggle(ev) {
    const next = this.theme === 'dark' ? 'light' : 'dark';
    const reduce = window.matchMedia('(prefers-reduced-motion: reduce)').matches;
    if (!document.startViewTransition || reduce) { this.setTheme(next); return; }
    const x = ev && ev.clientX ? ev.clientX : window.innerWidth - 40;
    const y = ev && ev.clientY ? ev.clientY : 24;
    const r = Math.hypot(Math.max(x, window.innerWidth - x), Math.max(y, window.innerHeight - y));
    const root = document.documentElement;
    root.classList.add('theme-vt');
    const vt = document.startViewTransition(() => this.setTheme(next));
    vt.ready.then(() => root.animate(
      { clipPath: [`circle(0px at ${x}px ${y}px)`, `circle(${r}px at ${x}px ${y}px)`] },
      { duration: 560, easing: 'cubic-bezier(0.16, 1, 0.3, 1)', pseudoElement: '::view-transition-new(root)' }))
      .catch(() => { /* skipped (tab hidden): the theme is already switched */ });
    const done = () => root.classList.remove('theme-vt');
    vt.finished.then(done, done);
  },
};
MinitAITheme.apply();

/* ---------- Live departments (renameable) ----------
 * Departments come from the Java backend so user-renamed labels are
 * used everywhere. Cached with a 30s TTL; pages re-render on the
 * 'minitai:deptschange' event. Falls back to the canonical four when
 * the server is unreachable. */
const MinitAIDepts = {
  API: '',
  cache: null,
  fetchedAt: 0,
  TTL: 30000,

  DEFAULTS: [
    { routingKey: 'Marketing', name: 'Marketing' },
    { routingKey: 'Finance', name: 'Finance' },
    { routingKey: 'Engineering', name: 'Engineering' },
    { routingKey: 'Operations', name: 'Operations' },
  ],

  /** Returns the cached list, refreshing when stale. Synchronous. */
  list() {
    if (!this.cache || Date.now() - this.fetchedAt > this.TTL) this.refresh();
    return this.cache || this.DEFAULTS;
  },

  /** Display names only — for dropdowns and classification checks. */
  names() {
    return this.list().map(d => d.name);
  },

  /** Fetches fresh names from /api/departments (async, fire-and-forget). */
  refresh() {
    fetch(`${this.API}/api/departments?username=${encodeURIComponent(MinitAI.username() || '')}`)
      .then(res => res.ok ? res.json() : null)
      .then(data => {
        if (data && Array.isArray(data.departments) && data.departments.length) {
          this.cache = data.departments.map(d => ({
            routingKey: d.routingKey || d.name,
            name: d.name || d.routingKey,
          }));
          this.fetchedAt = Date.now();
          window.dispatchEvent(new CustomEvent('minitai:deptschange', { detail: { departments: this.cache } }));
        }
      })
      .catch(() => { /* server unreachable — cached/DEFAULTS stay in use */ });
  },

  /** Fetches the list now and waits for it (used after adding or removing a department). */
  async load() {
    try {
      const res = await fetch(`${this.API}/api/departments?username=${encodeURIComponent(MinitAI.username() || '')}`);
      const data = res.ok ? await res.json() : null;
      if (data && Array.isArray(data.departments) && data.departments.length) {
        this.cache = data.departments.map(d => ({ routingKey: d.routingKey || d.name, name: d.name || d.routingKey }));
        this.fetchedAt = Date.now();
        window.dispatchEvent(new CustomEvent('minitai:deptschange', { detail: { departments: this.cache } }));
      }
    } catch { /* keep the cached list */ }
    return this.list();
  },

  /** Force-drop the cache so the next list() refetches. */
  invalidate() {
    this.cache = null;
    this.fetchedAt = 0;
  },

  /** Adds (POST /api/departments/add) or removes (…/remove) a department; resolves {ok, message?}. */
  change(path, body) {
    return fetch(`${this.API}/api/departments/${path}`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify(Object.assign({ username: MinitAI.username() }, body)),
    }).then(async res => {
      const data = await res.json().catch(() => ({}));
      if (res.ok) { this.invalidate(); return { ok: true, name: data.name }; }
      return { ok: false, message: data.message || `HTTP ${res.status}` };
    }).catch(() => ({ ok: false, message: 'Could not reach the Java server.' }));
  },

  /** Renames a department via the Java backend; resolves {ok, message?}. */
  rename(routingKey, newName) {
    return fetch(`${this.API}/api/departments/rename`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ routingKey, newName, username: MinitAI.username() }),
    }).then(async res => {
      if (res.ok) {
        this.invalidate();
        return { ok: true };
      }
      const err = await res.json().catch(() => ({}));
      return { ok: false, message: err.message || `HTTP ${res.status}` };
    }).catch(() => ({ ok: false, message: 'Could not reach the Java server.' }));
  },
};
// first refresh happens after MinitAI (the session) is defined below

/* ---------- Shared inline SVG icon set ---------- */
const ICONS = {
  dashboard: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round"><rect x="3" y="3" width="7" height="9" rx="1.5"/><rect x="14" y="3" width="7" height="5" rx="1.5"/><rect x="14" y="12" width="7" height="9" rx="1.5"/><rect x="3" y="16" width="7" height="5" rx="1.5"/></svg>',
  mic: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round"><rect x="9" y="2" width="6" height="12" rx="3"/><path d="M5 10a7 7 0 0 0 14 0"/><line x1="12" y1="19" x2="12" y2="22"/></svg>',
  departments: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round"><rect x="3" y="3" width="6" height="6" rx="1"/><rect x="15" y="3" width="6" height="6" rx="1"/><rect x="9" y="15" width="6" height="6" rx="1"/><path d="M6 9v3h12V9"/><path d="M12 12v3"/></svg>',
  history: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round"><path d="M3 12a9 9 0 1 0 3-6.7"/><path d="M3 4v5h5"/><path d="M12 7v5l3.5 2"/></svg>',
  user: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round"><circle cx="12" cy="8" r="4"/><path d="M4 21c1.5-3.5 4.5-5 8-5s6.5 1.5 8 5"/></svg>',
  logout: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round"><path d="M9 21H5a2 2 0 0 1-2-2V5a2 2 0 0 1 2-2h4"/><path d="M16 17l5-5-5-5"/><path d="M21 12H9"/></svg>',
  search: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round"><circle cx="11" cy="11" r="7"/><path d="m21 21-4.3-4.3"/></svg>',
  workspace: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round"><path d="M12 2 2 7l10 5 10-5-10-5z"/><path d="M2 17l10 5 10-5"/><path d="M2 12l10 5 10-5"/></svg>',
  check: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.4" stroke-linecap="round" stroke-linejoin="round"><path d="M20 6 9 17l-5-5"/></svg>',
  trash: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round"><path d="M3 6h18"/><path d="M8 6V4a1 1 0 0 1 1-1h6a1 1 0 0 1 1 1v2"/><path d="M19 6l-1 14a2 2 0 0 1-2 2H8a2 2 0 0 1-2-2L5 6"/><line x1="10" y1="11" x2="10" y2="17"/><line x1="14" y1="11" x2="14" y2="17"/></svg>',
  x: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.2" stroke-linecap="round"><path d="M18 6 6 18"/><path d="M6 6l12 12"/></svg>',
  plus: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.2" stroke-linecap="round"><path d="M12 5v14"/><path d="M5 12h14"/></svg>',
  upload: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round"><path d="M21 15v4a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2v-4"/><path d="m7 10 5-5 5 5"/><path d="M12 15V5"/></svg>',
  sparkles: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round"><path d="M12 3l1.9 5.1L19 10l-5.1 1.9L12 17l-1.9-5.1L5 10l5.1-1.9L12 3z"/><path d="M19 15l.9 2.1L22 18l-2.1.9L19 21l-.9-2.1L16 18l2.1-.9L19 15z"/></svg>',
  clock: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round"><circle cx="12" cy="12" r="9"/><path d="M12 7v5l3.5 2"/></svg>',
  alert: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round"><path d="M10.3 3.9 1.8 18a2 2 0 0 0 1.7 3h17a2 2 0 0 0 1.7-3L13.7 3.9a2 2 0 0 0-3.4 0z"/><line x1="12" y1="9" x2="12" y2="13"/><circle cx="12" cy="17" r="0.4" fill="currentColor"/></svg>',
  shield: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round"><path d="M12 22s8-3.6 8-10V5l-8-3-8 3v7c0 6.4 8 10 8 10z"/><path d="m9 12 2 2 4-4"/></svg>',
  doc: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round"><path d="M14 2H6a2 2 0 0 0-2 2v16a2 2 0 0 0 2 2h12a2 2 0 0 0 2-2V8z"/><path d="M14 2v6h6"/><path d="M16 13H8"/><path d="M16 17H8"/><path d="M10 9H8"/></svg>',
  bolt: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round"><path d="M13 2 3 14h9l-1 8 10-12h-9l1-8z"/></svg>',
  users: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round"><circle cx="9" cy="8" r="3.5"/><path d="M2.5 20c1.2-3 3.7-4.5 6.5-4.5s5.3 1.5 6.5 4.5"/><circle cx="17" cy="9" r="2.5"/><path d="M16.5 15.6c2 .4 3.7 1.7 4.6 4.4"/></svg>',
  chevron: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round"><path d="m6 9 6 6 6-6"/></svg>',
  info: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round"><circle cx="12" cy="12" r="9"/><path d="M12 16v-5"/><circle cx="12" cy="8" r="0.4" fill="currentColor"/></svg>',
  sun: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round"><circle cx="12" cy="12" r="4"/><path d="M12 2v2M12 20v2M4.9 4.9l1.4 1.4M17.7 17.7l1.4 1.4M2 12h2M20 12h2M4.9 19.1l1.4-1.4M17.7 6.3l1.4-1.4"/></svg>',
  preferences: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round"><path d="M4 7h9m4 0h3M4 17h3m4 0h9M13 4v6M7 14v6"/></svg>',
  moon: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round"><path d="M21 12.8A9 9 0 1 1 11.2 3a7 7 0 0 0 9.8 9.8z"/></svg>',
  pencil: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round"><path d="M17 3a2.8 2.8 0 1 1 4 4L7.5 20.5 2 22l1.5-5.5z"/></svg>',
  ask: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round"><path d="M21 12a8 8 0 0 1-11.6 7.1L4 20.5l1.4-4.9A8 8 0 1 1 21 12z"/><path d="M9.5 9.5a2.5 2.5 0 0 1 4.9.7c0 1.6-2.4 2-2.4 3.3"/><circle cx="12" cy="16.3" r="0.4" fill="currentColor"/></svg>',
  help: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round"><circle cx="12" cy="12" r="9"/><path d="M9.5 9.3a2.6 2.6 0 0 1 5 .9c0 1.7-2.5 2.1-2.5 3.6"/><circle cx="12" cy="17" r="0.4" fill="currentColor"/></svg>',
  calendar: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round"><rect x="3" y="4.5" width="18" height="16.5" rx="2"/><path d="M3 9.5h18"/><path d="M8 2.5v4M16 2.5v4"/></svg>',
  send: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round"><path d="M22 2 11 13"/><path d="M22 2 15 22l-4-9-9-4 20-7z"/></svg>',
  review: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round"><rect x="5" y="4" width="14" height="17" rx="2"/><path d="M9 4V3h6v1"/><path d="m9 13 2 2 4-4"/></svg>',
  chart: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round"><path d="M4 20V10"/><path d="M10 20V4"/><path d="M16 20v-7"/><path d="M22 20H2"/></svg>',
  share: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round"><circle cx="18" cy="5" r="3"/><circle cx="6" cy="12" r="3"/><circle cx="18" cy="19" r="3"/><path d="m8.6 13.5 6.8 4"/><path d="m15.4 6.5-6.8 4"/></svg>',
  chat: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round"><path d="M21 11.5a8.4 8.4 0 0 1-9 8.4 9 9 0 0 1-3.9-.9L3 20.5l1.6-4.3A8 8 0 0 1 3.6 11.5 8.4 8.4 0 0 1 12 3a8.4 8.4 0 0 1 9 8.5z"/></svg>',
  arrowRight: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round"><path d="M5 12h14"/><path d="m13 6 6 6-6 6"/></svg>',
};

function readStoredSession() {
  try {
    const user = JSON.parse(localStorage.getItem('minitai.user') || 'null');
    return user?.sessionToken ? user : null;
  } catch { return null; }
}

/* ---------- Session state (persisted across screens) ----------
 * The session is also mirrored into localStorage as a broadcast for the
 * Chrome extension: its handoff.js content script reads
 * 'minitai.userBroadcast' on page load (and the panel reads it on open) so
 * signing in or out on the website keeps the extension's login in step,
 * and vice versa — the extension login posts its session through the same
 * channel ('minitai.extensionUser' in chrome.storage.local). */const MinitAI = {
  user: readStoredSession(),
  // Timestamp of the last sign-in/out on the website; sessions stored before
  // this extension sync existed have no broadcast entry and count as 0, so
  // any extension login (always newer) supersedes them.
  lastSessionAt: 0,

  /** Username of the signed-in account (sent with every protected API call). */
  username() {
    return this.user && this.user.username ? this.user.username : null;
  },

  /* ---- Companies ----
   * Each user works in one company at a time; every API call carries its id
   * as ?ws= (see the fetch wrapper below). Their position there (ADMIN =
   * management, SUPERVISOR, EMPLOYEE), their department and what they may do
   * (canManage / canAdminister / canEdit) are decided in Java and stored here. */
  ws: null,

  wsKey() {
    return `minitai.ws.${this.username() || 'anon'}`;
  },

  workspaceId() {
    return this.ws && this.ws.id ? this.ws.id : null;
  },

  setWorkspace(ws) {
    if (!ws || !ws.id) return;
    this.ws = {
      id: ws.id, name: ws.name, kind: ws.kind, role: ws.role,
      canManage: !!ws.canManage, canAdminister: !!ws.canAdminister, canEdit: !!ws.canEdit,
      hasChannel: !!ws.hasChannel, memberCount: ws.memberCount || 0,
      department: ws.department || '', departmentName: ws.departmentName || '',
    };
    localStorage.setItem(this.wsKey(), JSON.stringify(this.ws));
  },

  /** Switches workspace and opens a page in it (the dashboard by default). */
  switchWorkspace(ws, target) {
    this.setWorkspace(ws);
    window.location.href = target || 'dashboard.html';
  },

  /** Display name: "Sample team" or the company's name. */
  workspaceName(ws = this.ws) {
    if (!ws) return '';
    if (ws.kind === 'SAMPLE') return t('ws.sample');
    if (ws.kind === 'PERSONAL') return t('ws.personal');
    return ws.name;
  },

  /** The signed-in person's own Personal workspace, as Java describes it (P-<username>, owner does everything). */
  personalWorkspace() {
    return { id: `P-${this.username()}`, name: 'Personal', kind: 'PERSONAL', role: 'OWNER',
      canManage: true, canAdminister: true, canEdit: true, hasChannel: false, memberCount: 1 };
  },

  /** True in the Personal workspace (private notebook: no company, no departments to answer to). */
  isPersonal(ws = this.ws) {
    return !!ws && ws.kind === 'PERSONAL';
  },

  /** Position in the company, in plain words, with the department ("Supervisor · Marketing"). */
  workspaceRole(ws = this.ws) {
    const key = { ADMIN: 'ws.role.admin', SUPERVISOR: 'ws.role.supervisor', EMPLOYEE: 'ws.role.employee', VIEWER: 'ws.role.viewer', OWNER: 'ws.role.owner' }[ws && ws.role];
    if (!key) return '';
    if (ws.role === 'ADMIN' || ws.role === 'VIEWER' || ws.role === 'OWNER') return t(key);
    return t(key) + ' · ' + (ws.departmentName || t('ws.noDept'));
  },

  /** An employee: sees their department and hands in work for their own tasks. */
  isEmployee() {
    return !!this.ws && this.ws.role === 'EMPLOYEE';
  },

  /** Management: runs the company (members, departments, every department's work). */
  canAdminister() {
    return !!(this.ws && this.ws.canAdminister);
  },

  /** Name of the person's own department ("" for management). */
  departmentName() {
    return (this.ws && this.ws.departmentName) || '';
  },

  /** Leads work here: records meetings, assigns and reviews (management and supervisors). */
  canManage() {
    if (this.ws) return !!this.ws.canManage;
    return !!this.user && String(this.user.role || '').startsWith('Meeting Host');
  },

  /** May change task status, comment and chat here (guests cannot). */
  canEdit() {
    if (this.ws) return !!this.ws.canEdit;
    return !!this.user && !this.isGuest();
  },

  /** Only team workspaces (and the guest sample) have a channel. */
  hasChannel() {
    return !!(this.ws && this.ws.hasChannel);
  },

  /** True for "Login as guest" (built-in sample data from demo/*.txt). */
  isGuest() {
    return !!this.user && this.user.role === 'Guest';
  },

  /** Locale for dates: Malay or English (Malaysia). */
  locale() {
    const lang = typeof MinitAILang !== 'undefined' ? MinitAILang.lang : 'en';
    return lang === 'ms' ? 'ms-MY' : lang === 'zh' ? 'zh-Hans-MY' : 'en-MY';
  },

  /** "2026-12-05" -> "Sat, 5 Dec" (with the year only when it is not this year). */
  fmtDate(iso, withWeekday = true) {
    if (!iso) return '';
    const [y, m, d] = iso.split('-').map(Number);
    if (!y || !m || !d) return iso;
    const date = new Date(y, m - 1, d);
    const opts = { day: 'numeric', month: 'short' };
    if (withWeekday) opts.weekday = 'short';
    if (y !== new Date().getFullYear()) opts.year = 'numeric';
    return date.toLocaleDateString(this.locale(), opts);
  },

  /**
   * Due-date label for a task from the Java fields dueBucket / daysLeft:
   * {text, tone} where tone is overdue | today | soon | later | done.
   */
  dueLabel(task) {
    const n = task.daysLeft;
    switch (task.dueBucket) {
      case 'DONE':
        return { tone: 'done', text: task.completedDate ? t('due.doneOn', { date: this.fmtDate(task.completedDate, false) }) : t('due.done') };
      case 'OVERDUE':
        return { tone: 'overdue', text: t(Math.abs(n) === 1 ? 'due.overdue1' : 'due.overdue', { n: Math.abs(n) }) };
      case 'TODAY':
        return { tone: 'today', text: t('due.today') };
      case 'THIS_WEEK':
        return { tone: 'soon', text: n === 1 ? t('due.tomorrow') : t('due.on', { date: this.fmtDate(task.dueDate) }) };
      default:
        return { tone: 'later', text: t('due.on', { date: this.fmtDate(task.dueDate) }) };
    }
  },

  /** Plain-language task type ("Client deliverable"), never the Java class name. */
  typeLabel(task) {
    const key = { URGENT: 'type.urgent', CLIENT: 'type.client', ROUTINE: 'type.routine' }[task.taskType];
    return key ? t(key) : (task.taskType || '');
  },

  /** Small due-date chip markup shared by every page. */
  dueChip(task) {
    const d = task.dueDate && task.reviewStatus === 'WAITING_REVIEW' && task.status !== 'COMPLETED'
      ? { tone: 'later', text: t('due.on', { date: this.fmtDate(task.dueDate) }) }
      : this.dueLabel(task);
    const icon = d.tone === 'overdue' ? ICONS.alert : d.tone === 'done' ? ICONS.check : ICONS.calendar;
    return `<span class="due-chip due-chip--${d.tone}" title="${escapeAttr(task.dueDate || '')}">${icon}<span>${escapeHtmlApp(d.text)}</span></span>`;
  },

  /** True on the page where people join or create a company. */
  onJoinPage() {
    return /(^|\/)team\.html$/.test(location.pathname);
  },

  onAccountPage() {
    return /(^|\/)settings\.html$/.test(location.pathname);
  },

  /** Internal pages need a real backend login; otherwise go to the login page. */
  requireLogin() {
    if (this.user && !this.isGuest() && !this.ws && !this.onJoinPage() && !this.onAccountPage()) {
      window.location.replace('team.html#join'); // no company yet
      return false;
    }
    if (!this.username()) {
      window.location.replace('index.html');
      return false;
    }
    return true;
  },

  /**
   * Turns a failed API response into a toast showing the Java exception
   * name and message, e.g. "UnauthorizedActionException".
   */
  async showApiError(res, fallbackTitle) {
    const err = await res.json().catch(() => ({}));
    showToast({
      title: escapeHtmlApp(err.exception || fallbackTitle || "Request failed"),
      message: escapeHtmlApp(err.message || `HTTP ${res.status}`),
    });
    return err;
  },

  login(user) {
    if (this.username() && this.username() !== user.username) MinitAIDrafts.clearAccount(this.username());
    this.user = user;
    this.lastSessionAt = Date.now();
    // start in the company Java picked; an account without one goes to "join a company"
    if (user.workspace) this.setWorkspace(user.workspace);
    else this.ws = null;
    localStorage.setItem('minitai.user', JSON.stringify(user));
    localStorage.setItem('minitai.userBroadcast', JSON.stringify({ at: this.lastSessionAt, user }));
  },
  setProfilePhoto(username, photo) {
    const saved = JSON.parse(localStorage.getItem('minitai.user') || 'null');
    if (saved?.username !== username || this.username() !== username) return;
    saved.profilePhoto = photo;
    localStorage.setItem('minitai.user', JSON.stringify(saved));
    this.user.profilePhoto = photo;
    renderProfileAvatar(document.getElementById('topbarAvatar'), photo);
  },
  async logout() {
    if (this.user?.sessionToken) {
      try {
        await fetch("/api/logout", { method: "POST", signal: AbortSignal.timeout(5000) });
      } catch {
        showToast({ title: t("session.logoutError") });
        return;
      }
    }
    this.clearSession();
  },
  clearSession({ preserveDrafts = false } = {}) {
    if (!preserveDrafts) MinitAIDrafts.clearAccount(this.username());
    this.user = null;
    this.lastSessionAt = Date.now();
    localStorage.removeItem('minitai.user');
    // Broadcast the sign-out too — the extension mirrors it, and the
    // userBroadcast timestamp proves the website acted last.
    localStorage.setItem('minitai.userBroadcast', JSON.stringify({ at: this.lastSessionAt, user: null, preserveDrafts }));
    window.location.href = 'index.html';
  },
};
/* UI drafts belong to an account and workspace and expire 24 hours after editing. */
const MinitAIDrafts = {
  prefix: 'minitai.captureDraft.',
  maxAge: 24 * 60 * 60 * 1000,

  key(kind, username = MinitAI.username(), workspace = MinitAI.workspaceId()) {
    if (!username || !workspace) return null;
    return this.prefix + encodeURIComponent(username) + ':' + encodeURIComponent(workspace) + ':' + kind;
  },

  read(kind) {
    const key = this.key(kind);
    if (!key) return null;
    try {
      const entry = JSON.parse(localStorage.getItem(key) || 'null');
      if (entry && Date.now() - entry.at < this.maxAge) return entry.value;
      localStorage.removeItem(key);
    } catch { localStorage.removeItem(key); }
    return null;
  },

  write(kind, value) {
    const key = this.key(kind);
    if (!key) return false;
    try {
      localStorage.setItem(key, JSON.stringify({ at: Date.now(), value }));
      return true;
    } catch { return false; }
  },

  remove(kind) {
    const key = this.key(kind);
    if (key) localStorage.removeItem(key);
  },

  clearAccount(username) {
    if (!username) return;
    const prefix = this.prefix + encodeURIComponent(username) + ':';
    for (const key of Object.keys(localStorage)) if (key.startsWith(prefix)) localStorage.removeItem(key);
  },

  sweep() {
    for (const key of ['minitai.pendingTranscript', 'minitai.reviewDraft', 'minitai.lastCommit', 'minitai.participants']) {
      localStorage.removeItem(key); // These older entries have no reliable account owner.
    }
    for (const key of Object.keys(localStorage)) {
      if (!key.startsWith(this.prefix)) continue;
      try {
        const entry = JSON.parse(localStorage.getItem(key) || 'null');
        if (entry && Date.now() - entry.at < this.maxAge) continue;
      } catch { /* Discard malformed entries. */ }
      localStorage.removeItem(key);
    }
  },
};
MinitAIDrafts.sweep();

try {
  MinitAI.ws = JSON.parse(localStorage.getItem(MinitAI.wsKey()) || 'null');
} catch { MinitAI.ws = null; }

/* Every call to the Java API carries the current workspace as ?ws=, so each
 * page shows and changes only that workspace's data. */
(() => {
  const nativeFetch = window.fetch.bind(window);
  window.fetch = async (input, init) => {
    if (typeof input !== 'string' || !input.startsWith('/api/')) return nativeFetch(input, init);
    const url = new URL(input, location.origin);
    const workspace = MinitAI.workspaceId();
    if (workspace && !url.searchParams.has('ws')) url.searchParams.set('ws', workspace);
    const headers = new Headers(init?.headers);
    const token = MinitAI.user?.sessionToken;
    if (token) headers.set('Authorization', 'Bearer ' + token);
    const response = await nativeFetch(url, { ...init, headers });
    if (url.pathname !== '/api/logout' && token && response.status === 401 && MinitAI.user?.sessionToken === token) {
      const error = await response.clone().json().catch(() => ({}));
      if (error.exception === 'SessionExpired') MinitAI.clearSession({ preserveDrafts: true });
    }
    return response;
  };
})();
// The companion's public landing page may still have an older web session.
// Let the session relay finish before any authenticated requests.
if (location.pathname !== '/index.html' || !new URLSearchParams(location.search).has('companion')) {
  MinitAIDepts.refresh();
}
try {
  const broadcast = JSON.parse(localStorage.getItem('minitai.userBroadcast') || 'null');
  MinitAI.lastSessionAt = broadcast && typeof broadcast.at === 'number' ? broadcast.at : 0;
} catch { /* corrupted entry — keep 0 */ }

/* Adoption of an extension-side login: handoff.js (content script) posts
 * EXTENSION_USER_SESSION once the page has loaded. The newest session wins —
 * an extension login newer than the website's last sign-in/out is adopted
 * (and broadcast back so other tabs pick it up); a newer website action is
 * respected instead. */
window.addEventListener('message', (event) => {
  if (event.source !== window) return;
  const msg = event.data;
  if (!msg || msg.source !== 'minitai-extension' || msg.type !== 'EXTENSION_USER_SESSION') return;
  const at = msg.at || 0;
  if (at <= MinitAI.lastSessionAt) return; // website acted more recently
  if (!msg.user) {
    if (MinitAI.user) MinitAI.clearSession({ preserveDrafts: Boolean(msg.preserveDrafts) });
    return;
  }
  if (!msg.user.sessionToken || msg.user.sessionToken === MinitAI.user?.sessionToken) return;
  MinitAI.login(msg.user);
  location.reload(); // re-render the shell/topbar with the signed-in user
});

window.addEventListener('storage', (event) => {
  if (event.key !== 'minitai.user') return;
  const current = readStoredSession();
  if (current?.sessionToken !== MinitAI.user?.sessionToken) location.reload();
});

/* ---------- App shell ---------- */
function profileAvatar(user, id) {
  const initials = user.name.trim().split(/\s+/).slice(0, 2).map(word => word[0]).join('').toUpperCase() || '?';
  return `<span class="user-chip__avatar" id="${id}" aria-hidden="true"><span>${escapeHtmlApp(initials)}</span><img alt="" hidden></span>`;
}

function renderProfileAvatar(avatar, photo) {
  if (!avatar) return;
  const initials = avatar.querySelector('span');
  const image = avatar.querySelector('img');
  const hasPhoto = typeof photo === 'string' && photo.startsWith('data:image/jpeg;base64,');
  if (hasPhoto) image.src = photo;
  else image.removeAttribute('src');
  image.hidden = !hasPhoto;
  initials.hidden = hasPhoto;
}

function initProfileMenu() {
  const button = document.getElementById('profileMenuButton');
  const menu = document.getElementById('profileMenu');
  const profile = button.parentElement;
  const toggle = (open) => {
    menu.hidden = !open;
    button.setAttribute('aria-expanded', String(open));
  };
  button.addEventListener('click', () => toggle(menu.hidden));
  const closeOutside = (event) => {
    if (!menu.hidden && !profile.contains(event.target)) toggle(false);
  };
  document.addEventListener('click', closeOutside);
  document.addEventListener('focusin', closeOutside);
  profile.addEventListener('keydown', (event) => {
    if (event.key !== 'Escape' || menu.hidden) return;
    toggle(false);
    button.focus();
  });
  menu.addEventListener('click', (event) => {
    if (!event.target.closest('a, button')) return;
    toggle(false);
    button.focus();
  }, { capture: true });
  renderProfileAvatar(document.getElementById('topbarAvatar'), MinitAI.user.profilePhoto);
  window.addEventListener('storage', (event) => {
    if (event.key !== 'minitai.user' || !event.newValue) return;
    const saved = JSON.parse(event.newValue);
    if (saved?.username !== MinitAI.username()) return;
    MinitAI.user.profilePhoto = saved.profilePhoto;
    renderProfileAvatar(document.getElementById('topbarAvatar'), saved.profilePhoto);
  });
}

function renderShell(activeId) {
  if (!MinitAI.requireLogin()) return;
  const user = MinitAI.user;
  const shellT = (key, fallback) => (typeof t === 'function' ? t(key) : fallback);
  // Labelled sidebar links: an icon alone does not tell a first-time user where it goes.
  const navLink = (id, icon, labelKey, fallback, href) => {
    const label = shellT(labelKey, fallback);
    return `
    <a class="sidebar__link ${activeId === id ? 'is-active' : ''}" href="${href}" data-nav="${id}" ${activeId === id ? 'aria-current="page"' : ''}>
      ${ICONS[icon]}<span data-i18n="${labelKey}">${label}</span>
    </a>`;
  };

  document.body.insertAdjacentHTML('afterbegin', `
    <div class="app">
      <header class="topbar">
        <a class="topbar__brand" href="dashboard.html"><img class="topbar__mark" src="art/icon.svg" alt="" width="30" height="30" /><span>MinitAI</span></a>
        <div class="topbar__right">
          <span class="status-pill" id="aiStatusPill" title="ILMU AI status"><span class="status-pill__dot"></span> <span id="aiStatusText">ILMU AI…</span></span>
          <button type="button" class="theme-toggle" id="helpTourBtn" data-i18n-title="shell.nav.tour" title="${escapeAttr(t('shell.nav.tour'))}" aria-label="${escapeAttr(t('shell.nav.tour'))}" onclick="MinitAITour.start(true)">${ICONS.help}</button>
          <button type="button" class="theme-toggle" id="themeToggleBtn" title="Theme" aria-label="Toggle dark mode" onclick="MinitAITheme.toggle(event)">${ICONS.moon}</button>
          <div class="lang-switch" role="group" data-i18n-title="shell.lang.aria" title="Interface language">
            <button type="button" class="lang-switch__btn" data-lang-btn="en" onclick="MinitAILang.setLang('en')">EN</button>
            <button type="button" class="lang-switch__btn" data-lang-btn="ms" onclick="MinitAILang.setLang('ms')">BM</button>
            <button type="button" class="lang-switch__btn" data-lang-btn="zh" lang="zh-Hans" onclick="MinitAILang.setLang('zh')">中文</button>
          </div>
          <div class="profile-menu">
            <button type="button" class="user-chip profile-menu__button" id="profileMenuButton" aria-expanded="false"
              aria-controls="profileMenu" aria-labelledby="profileMenuLabel profileName profileRole">
              <span id="profileMenuLabel" class="sr-only" data-i18n="account.menu">Profile menu</span>
              ${profileAvatar(user, 'topbarAvatar')}
              <span class="user-chip__meta">
                <span class="user-chip__name" id="profileName">${escapeHtmlApp(user.name)}</span>
                <span class="user-chip__role" id="profileRole">${escapeHtmlApp(MinitAI.workspaceRole())}</span>
              </span>
              ${ICONS.chevron}
            </button>
            <nav class="ws-menu profile-menu__panel" id="profileMenu" aria-labelledby="profileMenuLabel" hidden>
              <a class="ws-menu__item" href="settings.html">${ICONS.user}<span data-i18n="account.title">Account settings</span></a>
              <a class="ws-menu__item" href="settings.html#preferences">${ICONS.preferences}<span data-i18n="account.preferences">Preferences</span></a>
              <button class="ws-menu__item" type="button" onclick="MinitAITour.start(true)">${ICONS.help}<span data-i18n="shell.nav.tour">Take the tour</span></button>
              <div class="ws-menu__sep"></div>
              <button class="ws-menu__item" type="button" onclick="MinitAI.logout()">${ICONS.logout}<span data-i18n="shell.nav.logout">Log out</span></button>
            </nav>
          </div>
        </div>
      </header>
      <div class="app__body">
        <nav class="sidebar" aria-label="Main">
          <div class="ws-switch" id="wsSwitch">
            <button type="button" class="ws-switch__btn" id="wsSwitchBtn" aria-haspopup="menu" aria-expanded="false" aria-controls="wsMenu">
              <span class="ws-switch__avatar" id="wsAvatar" aria-hidden="true">${escapeHtmlApp((MinitAI.workspaceName() || '·').slice(0, 1).toUpperCase())}</span>
              <span class="ws-switch__text">
                <span class="ws-switch__name" id="wsName">${escapeHtmlApp(MinitAI.workspaceName() || '…')}</span>
                <span class="ws-switch__role" id="wsRole">${escapeHtmlApp(MinitAI.workspaceRole())}</span>
              </span>
              <span class="ws-switch__dot" id="wsDot" hidden></span>
              ${ICONS.chevron}
            </button>
            <div class="ws-menu" id="wsMenu" role="menu" hidden></div>
          </div>
          <div class="sidebar__nav">
            ${navLink('dashboard', 'dashboard', 'shell.nav.dashboard', 'Dashboard', 'dashboard.html')}
            <div class="sidebar__group">
              ${navLink('board', MinitAI.isEmployee() ? 'check' : 'departments',
                MinitAI.isEmployee() ? 'shell.nav.myTasks' : MinitAI.canAdminister() || MinitAI.isGuest() ? 'shell.nav.board' : 'shell.nav.progress',
                'Tasks', 'board.html')}
              ${MinitAI.canManage() && !MinitAI.isPersonal()
                ? navLink('work', 'review', 'shell.nav.review', 'Submission reviews', 'work.html').replace('</a>', '<span class="nav-badge" id="reviewBadge" hidden></span></a>')
                : ''}
            </div>
            <div class="sidebar__group">
              ${MinitAI.canManage() ? navLink('transcribe', 'mic', 'shell.nav.newMeeting', 'New meeting', 'transcribe.html') : ''}
              ${navLink('history', 'history', 'shell.nav.history', 'Meeting history', 'history.html')}
            </div>
            <div class="sidebar__group">
              ${navLink('team', 'chat', 'shell.nav.team', 'Team', 'team.html').replace('</a>', '<span class="nav-badge" id="teamBadge" hidden></span></a>')}
              ${MinitAI.isEmployee() ? '' : navLink('insights', 'chart', 'shell.nav.insights', 'Insights', 'insights.html')}
            </div>
          </div>
          <div class="sidebar__foot">
            <button type="button" class="sidebar__link" id="tourBtn" onclick="MinitAITour.start(true)">
              ${ICONS.help}<span data-i18n="shell.nav.tour">Take the tour</span>
            </button>
            <button type="button" class="sidebar__link" onclick="MinitAI.logout()">
              ${ICONS.logout}<span data-i18n="shell.nav.logout">Log out</span>
            </button>
          </div>
        </nav>
        <main class="page" id="pageRoot"></main>
      </div>
    </div>
  `);

  // (The top search box was removed: Meeting history and Ask MinitAI have their own search.)

  // Highlight the active EN/BM toggle for the current language.
  document.querySelectorAll('[data-lang-btn]').forEach((btn) => {
    btn.classList.toggle('is-active', btn.getAttribute('data-lang-btn') === MinitAILang.lang);
  });

  // Keep the topbar theme toggle's icon/title in step with the active theme.
  syncThemeToggle();
  initProfileMenu();

  // Real AI status from the Java backend (config.txt key present or not).
  fetch(`${MinitAIDepts.API}/api/status`)
    .then(res => res.json())
    .then(data => {
      const pill = document.getElementById('aiStatusPill');
      document.getElementById('aiStatusText').textContent = data.aiLive
        ? t('shell.connected') : t('shell.offline');
      pill.title = data.message || '';
      pill.classList.toggle('is-offline', !data.aiLive);
    })
    .catch(() => {
      document.getElementById('aiStatusText').textContent = t('shell.serverDown');
      document.getElementById('aiStatusPill').classList.add('is-offline');
    });

  // Move pre-rendered page content into the shell's <main>.
  // no company yet: the only place to go is "join or create a company"
  if (!MinitAI.ws && !MinitAI.isGuest()) {
    document.querySelectorAll('.sidebar__nav .sidebar__link:not([data-nav="team"])').forEach(a => a.remove());
    const sw = document.getElementById('wsSwitch');
    if (sw) sw.hidden = true;
  }
  const pageRoot = document.getElementById('pageRoot');
  for (const el of Array.from(document.body.children).slice(1)) {
    if (el.tagName === 'SCRIPT' || el.tagName === 'LINK' || el.tagName === 'STYLE') continue;
    if (el.classList?.contains('toast-region')) continue;
    pageRoot.appendChild(el);
  }

  MinitAIWorkspaces.init();
  window.addEventListener('minitai:langchange', () => {
    document.getElementById('profileRole').textContent = MinitAI.workspaceRole();
    document.getElementById('wsRole').textContent = MinitAI.workspaceRole();
    document.getElementById('wsName').textContent = MinitAI.workspaceName();
  });
  MinitAIHelper.init(activeId);

  // Guest mode: make it obvious that the board shows built-in SAMPLE data (demo/*.txt).
  if (MinitAI.isGuest()) {
    pageRoot.insertAdjacentHTML('afterbegin', `<div class="guest-banner">${ICONS.info} <span>${t('guest.banner')}</span>
      <a href="#" onclick="MinitAI.logout(); return false;">${t('guest.banner.login')}</a></div>`);
  }
}

/* ---------- Workspace switcher (sidebar) ----------
 * Lists Personal + the user's teams from GET /api/workspaces, with unread
 * channel posts and @mentions counted in Java. If the stored workspace is
 * gone (left the team) or its permissions changed, the page reloads in the
 * right workspace. */
const MinitAIWorkspaces = {
  list: [],
  canCreateTeams: false,
  timer: null,

  init() {
    const notice = sessionStorage.getItem('minitai.wsNotice');
    if (notice) {
      sessionStorage.removeItem('minitai.wsNotice');
      setTimeout(() => showToast({ title: t('ws.moved.title'), message: escapeHtmlApp(notice), type: 'success' }), 300);
    }
    const btn = document.getElementById('wsSwitchBtn');
    const menu = document.getElementById('wsMenu');
    if (!btn || !menu) return;
    btn.addEventListener('click', (e) => {
      e.stopPropagation();
      this.toggleMenu(menu.hidden);
    });
    document.addEventListener('click', (e) => {
      if (!menu.hidden && !menu.contains(e.target)) this.toggleMenu(false);
    });
    document.addEventListener('keydown', (e) => {
      if (e.key === 'Escape' && !menu.hidden) { this.toggleMenu(false); btn.focus(); }
    });
    this.refresh();
    // unread counts stay fresh while the page is open
    this.timer = setInterval(() => { if (!document.hidden) this.refresh(); }, 20000);
  },

  toggleMenu(open) {
    const btn = document.getElementById('wsSwitchBtn');
    const menu = document.getElementById('wsMenu');
    menu.hidden = !open;
    btn.setAttribute('aria-expanded', open ? 'true' : 'false');
    if (open) {
      const first = menu.querySelector('[role="menuitem"]');
      if (first) first.focus();
    }
  },

  async refresh() {
    if (!MinitAI.username()) return;
    let data;
    try {
      const res = await fetch(`${MinitAIDepts.API}/api/workspaces?username=${encodeURIComponent(MinitAI.username())}`);
      if (!res.ok) return;
      data = await res.json();
    } catch { return; }
    this.list = data.workspaces || [];
    this.canCreateTeams = !!data.canCreateTeams;
    const before = MinitAI.ws;
    if (data.needsCompany) { // left or removed from the last company
      MinitAI.ws = null;
      localStorage.removeItem(MinitAI.wsKey());
      if (!MinitAI.onJoinPage() && !MinitAI.onAccountPage()) location.replace('team.html#join');
      return;
    }
    // Companion links can select a workspace only if Java lists it for this user.
    const url = new URL(location.href);
    const requested = url.searchParams.get('workspace');
    const fromCompanion = requested && /\/(board|dashboard)\.html$/.test(url.pathname);
    let current = fromCompanion ? this.list.find(w => w.id === requested) : null;
    if (fromCompanion) {
      url.searchParams.delete('workspace');
      history.replaceState(history.state, '', url);
    }
    if (!current) current = this.list.find(w => before && w.id === before.id);
    if (!current) current = this.list.find(w => w.id === data.defaultWorkspace) || this.list[0];
    if (!current) return;
    MinitAI.setWorkspace(current);
    // reload only when what the page shows really changes (position, department, permissions)
    const changed = !before || before.id !== current.id || before.canManage !== !!current.canManage
      || before.canEdit !== !!current.canEdit || before.hasChannel !== !!current.hasChannel
      || before.role !== current.role || (before.department || '') !== (current.department || '')
      || !!before.canAdminister !== !!current.canAdminister;
    if (changed) {
      if (before && before.id !== current.id) {
        sessionStorage.setItem('minitai.wsNotice', t('ws.moved', { name: MinitAI.workspaceName(current) }));
      }
      location.reload();
      return;
    }
    this.render();
  },

  /** Number of submissions waiting for this leader's review, on the "To review" link. */
  async refreshReviewBadge() {
    const badge = document.getElementById('reviewBadge');
    if (!badge || !MinitAI.canManage()) return;
    try {
      const res = await fetch(`${MinitAIDepts.API}/api/work/queue?username=${encodeURIComponent(MinitAI.username())}`);
      const data = await res.json();
      const n = res.ok ? (data.queue || []).length : 0;
      badge.hidden = n === 0;
      badge.textContent = n > 99 ? '99+' : String(n);
    } catch { /* server offline: no badge */ }
  },

  render() {
    const cur = MinitAI.ws;
    this.refreshReviewBadge();
    const set = (id, text) => { const el = document.getElementById(id); if (el) el.textContent = text; };
    set('wsName', MinitAI.workspaceName(cur));
    set('wsRole', MinitAI.workspaceRole(cur));
    set('profileRole', MinitAI.workspaceRole(cur));
    set('wsAvatar', (MinitAI.workspaceName(cur) || '·').slice(0, 1).toUpperCase());

    // Team link badge: unread posts in the current team; a dot on the switcher for other workspaces.
    const here = this.list.find(w => w.id === cur.id) || {};
    const badge = document.getElementById('teamBadge');
    if (badge) {
      const n = (here.unread || 0);
      badge.hidden = n === 0;
      badge.textContent = n > 99 ? '99+' : String(n);
      badge.classList.toggle('is-mention', (here.mentions || 0) > 0);
      badge.title = here.mentions ? t('ws.mentions', { n: here.mentions }) : t('ws.unread', { n });
    }
    const elsewhere = this.list.some(w => w.id !== cur.id && (w.unread || w.mentions));
    const dot = document.getElementById('wsDot');
    if (dot) dot.hidden = !elsewhere;

    const menu = document.getElementById('wsMenu');
    if (!menu) return;
    const items = this.list.map(w => {
      const isCur = w.id === cur.id;
      const count = w.unread ? `<span class="ws-menu__count ${w.mentions ? 'is-mention' : ''}">${w.mentions ? '@' : ''}${w.unread}</span>` : '';
      return `<button type="button" role="menuitem" class="ws-menu__item ${isCur ? 'is-current' : ''}" data-ws="${escapeAttr(w.id)}">
          <span class="ws-menu__avatar" aria-hidden="true">${escapeHtmlApp(MinitAI.workspaceName(w).slice(0, 1).toUpperCase())}</span>
          <span class="ws-menu__text"><span class="ws-menu__name">${escapeHtmlApp(MinitAI.workspaceName(w))}</span>
            <span class="ws-menu__role">${escapeHtmlApp(MinitAI.workspaceRole(w))}${w.kind === 'TEAM' ? ' · ' + escapeHtmlApp(t(w.memberCount === 1 ? 'ws.members1' : 'ws.members', { n: w.memberCount })) : ''}</span></span>
          ${count}${isCur ? ICONS.check : ''}
        </button>`;
    }).join('');
    menu.innerHTML = `<div class="ws-menu__label">${escapeHtmlApp(t('ws.menu.label'))}</div>${items}
      ${MinitAI.isGuest() ? '' : `<div class="ws-menu__sep"></div>
      <a role="menuitem" class="ws-menu__item ws-menu__item--action" href="team.html#join">${ICONS.plus}<span>${escapeHtmlApp(t(this.canCreateTeams ? 'ws.menu.createJoin' : 'ws.menu.join'))}</span></a>`}`;
    menu.querySelectorAll('[data-ws]').forEach(el => {
      el.addEventListener('click', () => {
        const w = this.list.find(x => x.id === el.getAttribute('data-ws'));
        if (!w || w.id === cur.id) { this.toggleMenu(false); return; }
        // stay on the same kind of page; the team page needs a team
        const page = location.pathname.split('/').pop() || 'dashboard.html';
        const keep = ['dashboard.html', 'history.html', 'team.html', 'transcribe.html', 'insights.html', 'work.html'];
        let target = keep.includes(page) ? page : 'dashboard.html';
        if (target === 'transcribe.html' && !w.canManage) target = 'dashboard.html';
        MinitAI.switchWorkspace(w, target);
      });
    });
  },
};

/* ---------- References (T-13, M-4) ----------
 * Every task / meeting id on screen is a link with data-ref. Hover or focus shows a
 * small card with what Java reports for it (GET /api/ref, visibility checked in Java);
 * a click opens the meeting in Meeting history, or the task's detail panel. */
const MinitAIRefs = {
  cache: new Map(),
  card: null,
  timer: 0,

  href(id) {
    return id.startsWith('M-') ? `history.html?meeting=${encodeURIComponent(id)}` : `history.html?task=${encodeURIComponent(id)}`;
  },
  /** One reference link. `label` defaults to the id. */
  html(id, label, cls = '') {
    if (!id) return '';
    return `<a class="ref-link ${cls}" data-ref="${escapeAttr(id)}" href="${escapeAttr(this.href(id))}">${escapeHtmlApp(label || id)}</a>`;
  },
  /** Turns ids inside already-escaped text into reference links. */
  linkify(escaped) {
    return String(escaped).replace(/\b([TM]-\d+)\b/g, (m, id) => this.html(id));
  },

  /** { kind, title, ... } | { hidden } when Java says the caller may not see it |
   *  { unavailable } when the server could not answer (offline, or an older server). */
  async get(id) {
    if (!this.cache.has(id)) {
      const req = fetch(`${MinitAIDepts.API}/api/ref?id=${encodeURIComponent(id)}&username=${encodeURIComponent(MinitAI.username() || '')}`)
        .then(async (r) => {
          if (r.ok) return r.json();
          const body = await r.json().catch(() => ({}));
          const notFound = body.exception === 'TaskNotFoundException' || body.exception === 'MeetingNotFoundException';
          return notFound ? { hidden: true } : { unavailable: true };
        })
        .catch(() => ({ unavailable: true }));
      this.cache.set(id, req);
      // only keep real answers: a failed lookup is tried again next time
      req.then(d => { if (d.unavailable) this.cache.delete(id); });
    }
    return this.cache.get(id);
  },

  cardHtml(id, d) {
    const esc = escapeHtmlApp;
    const open = `<p class="ref-card__open">${esc(t(id.startsWith('M-') ? 'ref.openMeeting' : 'ref.openTask'))} →</p>`;
    if (!d || d.unavailable) return `<p class="ref-card__meta">${esc(id)}</p><p class="ref-card__meta">${esc(t('ref.unavailable'))}</p>${open}`;
    if (d.hidden) return `<p class="ref-card__meta">${esc(id)}</p><p class="ref-card__title">${esc(t('ref.hidden'))}</p>`;
    if (d.kind === 'meeting') {
      return `<p class="ref-card__meta">${esc(id)}${d.date ? ' · ' + esc(MinitAI.fmtDate(d.date)) : ''}</p>
        <p class="ref-card__title">${esc(d.title)}</p>
        <p class="ref-card__meta">${esc(t('ref.meetingTasks', { n: d.taskCount, open: d.openCount }))}</p>${open}`;
    }
    const done = d.status === 'COMPLETED';
    return `<p class="ref-card__meta">${esc(id)} · ${esc(d.department || '')}</p>
      <p class="ref-card__title">${esc(d.title)}</p>
      <p class="ref-card__meta">${esc(done ? t('ref.done') : d.dueDate ? t('ref.due', { date: MinitAI.fmtDate(d.dueDate) }) : '')}${' · ' + esc(d.assigneeName || t('owner.none'))}</p>
      ${d.meetingTitle ? `<p class="ref-card__meta">${esc(t('ref.from', { id: d.meetingId, title: d.meetingTitle }))}</p>` : ''}${open}`;
  },

  async show(el) {
    const id = el.dataset.ref;
    if (!this.card) {
      this.card = document.createElement('a');
      this.card.className = 'ref-card';
      this.card.id = 'refCard';
      this.card.tabIndex = -1; // the reference itself stays the keyboard target
      document.body.appendChild(this.card);
    }
    this.anchor = el;
    // same target as the reference: a meeting opens in Meeting history, a task opens its panel
    this.card.dataset.ref = id;
    this.card.href = this.href(id);
    this.card.innerHTML = `<p class="ref-card__meta">${escapeHtmlApp(id)}</p><p class="ref-card__meta">${escapeHtmlApp(t('common.loading'))}</p>`;
    this.place(el);
    el.setAttribute('aria-describedby', 'refCard');
    const data = await this.get(id);
    if (this.anchor !== el) return;
    this.card.innerHTML = this.cardHtml(id, data);
    this.place(el);
  },
  place(el) {
    const r = el.getBoundingClientRect();
    const c = this.card;
    c.hidden = false;
    const w = c.offsetWidth, h = c.offsetHeight;
    const left = Math.max(8, Math.min(r.left, window.innerWidth - w - 8));
    const below = r.bottom + 6 + h <= window.innerHeight;
    c.style.left = left + 'px';
    c.style.top = (below ? r.bottom + 6 : Math.max(8, r.top - h - 6)) + 'px';
  },
  hide() {
    clearTimeout(this.timer);
    if (this.anchor) this.anchor.removeAttribute('aria-describedby');
    this.anchor = null;
    if (this.card) this.card.hidden = true;
  },

  init() {
    const inCard = (node) => !!(this.card && node && this.card.contains(node));
    const over = (e) => {
      if (inCard(e.target)) { clearTimeout(this.timer); return; } // moving onto the card keeps it open
      const el = e.target.closest?.('[data-ref]');
      if (!el || el === this.anchor) return;
      clearTimeout(this.timer);
      this.timer = setTimeout(() => this.show(el), e.type === 'focusin' ? 0 : 250);
    };
    const out = (e) => {
      const from = inCard(e.target) ? this.card : e.target.closest?.('[data-ref]');
      if (!from || from.contains(e.relatedTarget)) return;
      // a short grace period lets the pointer travel from the reference to the card
      if (inCard(e.relatedTarget) || this.anchor?.contains(e.relatedTarget)) return;
      clearTimeout(this.timer);
      this.timer = setTimeout(() => this.hide(), 120);
    };
    document.addEventListener('mouseover', over);
    document.addEventListener('focusin', over);
    document.addEventListener('mouseout', out);
    document.addEventListener('focusout', out);
    document.addEventListener('scroll', () => this.hide(), true);
    document.addEventListener('keydown', (e) => { if (e.key === 'Escape') this.hide(); });
    // a task reference opens its detail panel on this page instead of leaving it
    document.addEventListener('click', (e) => {
      const el = e.target.closest('a[data-ref^="T-"]');
      if (!el || e.ctrlKey || e.metaKey || e.shiftKey) return;
      e.preventDefault();
      e.stopPropagation();
      this.hide();
      const id = el.dataset.ref;
      const known = typeof window.findTaskForComments === 'function' ? window.findTaskForComments(id) : null;
      MinitAIComments.open(known || { taskId: id, title: id }, window.onCommentsChanged, 'details');
    }, true);
  },
};
MinitAIRefs.init();

/* ---------- Message text (channel + comments) ----------
 * Escapes the text, then highlights @mentions and links task / meeting ids
 * (T-3, M-1) to the meeting history. Display only: mentions are matched in Java. */
const MinitAIText = {
  render(text) {
    const me = (MinitAI.username() || '').toLowerCase();
    return escapeHtmlApp(text)
      .replace(/(^|[^\w.-])@([A-Za-z0-9_.-]+)/g, (m, pre, name) =>
        `${pre}<span class="mention ${name.toLowerCase() === me ? 'is-you' : ''}">@${name}</span>`)
      .replace(/\b([TM]-\d+)\b/g, (m, id) => MinitAIRefs.html(id))
      .replace(/\n/g, '<br>');
  },

  /** "2026-12-04 09:30" -> "Today 09:30" / "Thu, 3 Dec 09:30". */
  when(ts) {
    if (!ts) return '';
    const [d, time] = ts.split(' ');
    const today = new Date();
    const iso = `${today.getFullYear()}-${String(today.getMonth() + 1).padStart(2, '0')}-${String(today.getDate()).padStart(2, '0')}`;
    return `${d === iso ? t('chat.today') : MinitAI.fmtDate(d)} ${time || ''}`.trim();
  },

  initials(name) {
    return String(name || '?').split(' ').map(p => p[0]).slice(0, 2).join('').toUpperCase();
  },

  /** One message row (shared by the channel and the comment dialog). */
  row(m) {
    if (m.system) {
      return `<li class="msg msg--system" data-seq="${m.seq}"><span>${this.render(m.text)}</span><time>${escapeHtmlApp(this.when(m.timestamp))}</time></li>`;
    }
    return `<li class="msg ${m.mine ? 'is-mine' : ''} ${m.mentionsYou ? 'mentions-you' : ''}" data-seq="${m.seq}">
        <span class="msg__avatar" aria-hidden="true">${escapeHtmlApp(this.initials(m.authorName))}</span>
        <div class="msg__body">
          <div class="msg__head"><strong>${escapeHtmlApp(m.authorName)}</strong><span class="msg__user">@${escapeHtmlApp(m.author)}</span><time>${escapeHtmlApp(this.when(m.timestamp))}</time></div>
          <p class="msg__text">${this.render(m.text)}</p>
        </div>
      </li>`;
  },
};

/* ---------- People of the current workspace (task owners) ----------
 * From GET /api/people (Java decides who is in the workspace). Cached per
 * page; `assignable` is false in a Personal workspace (only one person). */
const MinitAIPeople = {
  data: null,
  async load(force = false) {
    if (this.data && !force) return this.data;
    try {
      const res = await fetch(`${MinitAIDepts.API}/api/people?username=${encodeURIComponent(MinitAI.username() || '')}`);
      this.data = res.ok ? await res.json() : { people: [], assignable: false };
    } catch {
      this.data = { people: [], assignable: false };
    }
    return this.data;
  },
  /**
   * <option>s for an owner select: grouped by department (as Java reports it),
   * management first, people without a department disabled with a reason.
   */
  options(people, selected) {
    const esc = escapeHtmlApp;
    const groups = new Map();
    for (const p of people) {
      const key = p.unplaced ? '~' : (p.departmentName || '');
      if (!groups.has(key)) groups.set(key, []);
      groups.get(key).push(p);
    }
    const order = [...groups.keys()].sort((a, b) => (a === '' ? -1 : b === '' ? 1 : a === '~' ? 1 : b === '~' ? -1 : a.localeCompare(b)));
    const opt = (p) => `<option value="${escapeAttr(p.username)}" ${p.username === selected ? 'selected' : ''} ${p.eligible === false ? 'disabled' : ''}>${esc(p.fullName)}${p.jobTitle ? ' · ' + esc(p.jobTitle) : ''}${p.isYou ? ' ' + esc(t('team.you')) : ''}${p.unplaced ? ' · ' + esc(t('owner.noDept')) : ''}</option>`;
    if (order.length === 1 && order[0] === '') return people.map(opt).join(''); // no departments (personal, sample)
    return order.map(key => `<optgroup label="${escapeAttr(key === '' ? t('ws.role.admin') : key === '~' ? t('owner.noDeptGroup') : key)}">${groups.get(key).map(opt).join('')}</optgroup>`).join('');
  },
  name(username) {
    const p = (this.data?.people || []).find(x => x.username.toLowerCase() === String(username || '').toLowerCase());
    return p ? p.fullName : username;
  },
};

/** Small owner chip for task cards: initials + first name, or "No owner". */
MinitAI.ownerChip = function (task) {
  if (!this.ws) return '';
  if (!task.assignee) {
    return `<span class="owner-chip owner-chip--none" title="${escapeAttr(t('owner.none.title'))}">${escapeHtmlApp(t('owner.none'))}</span>`;
  }
  const name = task.assigneeName || task.assignee;
  const mine = task.assignee.toLowerCase() === String(this.username() || '').toLowerCase();
  return `<span class="owner-chip ${mine ? 'is-you' : ''}" title="${escapeAttr(t('owner.title', { name }))}">
      <span class="owner-chip__avatar" aria-hidden="true">${escapeHtmlApp(MinitAIText.initials(name))}</span>
      <span>${escapeHtmlApp(mine ? t('owner.you') : name.split(' ')[0])}</span></span>`;
};

/**
 * One task card (board lanes, department page). The whole card opens the task's
 * details (app.js click handler); the ids are references with a hover card.
 * Re-open and delete live in the details panel; the card keeps "Mark done" for
 * open work and the owner's hand-in action. opts.toggle names the page's toggle function.
 */
MinitAI.taskCard = function (task, opts = {}) {
  const esc = escapeHtmlApp;
  const done = task.status === 'COMPLETED';
  const markDone = task.canLead && !done && opts.toggle
    ? `<button type="button" class="link-btn" onclick="${opts.toggle}('${escapeAttr(task.taskId)}')">${ICONS.check}<span>${esc(t('task.markDone'))}</span></button>` : '';
  const ids = MinitAIRefs.html(task.taskId) + (task.meetingId ? ' · ' + MinitAIRefs.html(task.meetingId) : '');
  return `
    <article class="task-card ${opts.cls || ''} ${done ? 'is-done' : ''} ${this.isMine(task) && !done ? 'is-mine' : ''}"
      data-id="${escapeAttr(task.taskId)}" tabindex="0" aria-label="${escapeAttr(t('task.openDetails', { title: task.title }))}">
      <div class="task-card__top">
        ${MinitAIWork.badge(MinitAIWork.status(task))}
        ${this.dueChip(task)}
      </div>
      <h3 class="task-card__title">${esc(task.title)}</h3>
      ${opts.showDept ? `<p class="task-card__dept">${esc(task.department || '')}</p>` : ''}
      <p class="task-card__ids">${ids}</p>
      <div class="task-card__actions">
        <span class="task-card__owner">${this.ownerChip(task) || esc(t('owner.none'))}</span>
        ${markDone}
        ${MinitAIWork.action(task, { card: true })}
        ${MinitAIComments.button(task)}
      </div>
    </article>`;
};

/** True when the signed-in user owns this task. */
MinitAI.isMine = function (task) {
  return !!task.assignee && task.assignee.toLowerCase() === String(this.username() || '').toLowerCase();
};

/* ---------- Task panel (owner, activity, comments) ----------
 * Opened from a task card. GET /api/tasks/comments returns the comments,
 * the task's change history (task_history.txt) and the task itself; the
 * owner is changed with POST /api/tasks/assign (Java checks who may). */
const MinitAIComments = {
  async open(task, onChange, section = "discussion") {
    this.close();
    this.changed = false;
    this.onChange = onChange;
    const lastFocus = document.activeElement;
    const overlay = document.createElement('div');
    overlay.className = 'modal-overlay';
    overlay.innerHTML = `
      <div class="modal comments" role="dialog" aria-modal="true" aria-labelledby="commentsTitle">
        <div class="comments__head">
          <div>
            <h2 class="modal__title" id="commentsTitle" tabindex="-1">${escapeHtmlApp(task.title)}</h2>
            <p class="modal__sub">${this.subHtml(task)}</p>
          </div>
          <div class="comments__head-actions">
            <button type="button" class="link-btn" id="doneBtn" hidden></button>
            <button type="button" class="link-btn link-btn--muted" id="editBtn" hidden>${ICONS.pencil}<span>${escapeHtmlApp(t('task.edit'))}</span></button>
            <button type="button" class="icon-btn icon-btn--delete" id="deleteBtn" hidden title="${escapeAttr(t('dash.delete.title'))}" aria-label="${escapeAttr(t('dash.delete.named', { title: task.title }))}">${ICONS.trash}</button>
            <button type="button" class="icon-btn" data-close aria-label="${escapeAttr(t('chat.close'))}">${ICONS.x}</button>
          </div>
        </div>
        <form class="task-panel__edit" id="editBox" hidden autocomplete="off">
          <label class="field"><span class="field__label">${escapeHtmlApp(t('review.label.title'))}</span>
            <input class="input" id="editTitle" maxlength="150" required /></label>
          <label class="field"><span class="field__label">${escapeHtmlApp(t('review.label.due'))}</span>
            <input class="input" id="editDue" type="date" required /></label>
          <label class="field task-panel__edit-notes"><span class="field__label">${escapeHtmlApp(t('review.label.notes'))}</span>
            <textarea class="input" id="editNotes" rows="2"></textarea></label>
          <div class="task-panel__edit-actions">
            <button type="button" class="btn btn--subtle btn--sm" id="editCancel">${escapeHtmlApp(t('common.cancel'))}</button>
            <button type="submit" class="btn btn--primary btn--sm">${escapeHtmlApp(t('task.edit.save'))}</button>
          </div>
        </form>
        ${task.description ? '<p class="task-panel__description work-text">' + escapeHtmlApp(task.description) + '</p>' : ''}
        ${task.notes ? '<p class="task-panel__description work-text">' + escapeHtmlApp(task.notes) + '</p>' : ''}
        <div class="task-panel__owner" id="ownerRow" hidden></div>
        <section class="task-panel__work" id="workBox" hidden aria-label="${escapeAttr(t('work.title'))}"></section>
        <details class="task-panel__history" id="historyBox" hidden>
          <summary>${escapeHtmlApp(t('history.title'))} <span class="muted" id="historyCount"></span></summary>
          <ol class="activity" id="historyList"></ol>
        </details>
        <ul class="msg-list comments__list" id="commentsList" tabindex="-1" aria-live="polite"><li class="msg-list__empty">${escapeHtmlApp(t('chat.loading'))}</li></ul>
        ${MinitAI.canEdit() ? `
        <form class="composer" id="commentsForm" autocomplete="off">
          <label for="commentsInput" class="sr-only">${escapeHtmlApp(t('comments.label'))}</label>
          <textarea id="commentsInput" class="composer__input" rows="2" maxlength="1000" placeholder="${escapeAttr(t('comments.placeholder'))}"></textarea>
          <button type="submit" class="btn btn--primary">${ICONS.send}<span>${escapeHtmlApp(t('chat.send'))}</span></button>
        </form>` : `<p class="composer__readonly">${escapeHtmlApp(t('comments.readonly'))}</p>`}
      </div>`;
    document.body.appendChild(overlay);
    this.overlay = overlay;
    const dialog = overlay.querySelector('[role="dialog"]');
    const closeButton = dialog.querySelector('[data-close]');
    const app = document.querySelector('.app');
    this.app = app;
    if (app) app.inert = true;
    closeButton.focus();
    this.onKey = (e) => {
      if (e.key === 'Escape') this.close(lastFocus);
      if (e.key !== 'Tab') return;
      const controls = [...dialog.querySelectorAll('button, a[href], input, textarea, select, summary')]
        .filter(el => !el.disabled && el.tabIndex >= 0 && el.getClientRects().length);
      const first = controls[0];
      const last = controls[controls.length - 1];
      if ((e.shiftKey && (document.activeElement === first || !controls.includes(document.activeElement)))
          || (!e.shiftKey && document.activeElement === last)) {
        e.preventDefault();
        (e.shiftKey ? last : first)?.focus();
      }
    };
    document.addEventListener('keydown', this.onKey);
    overlay.addEventListener('click', (e) => { if (e.target === overlay || e.target.closest('[data-close]')) this.close(lastFocus); });

    const list = overlay.querySelector('#commentsList');
    const load = async () => {
      try {
        const res = await fetch(`${MinitAIDepts.API}/api/tasks/comments?username=${encodeURIComponent(MinitAI.username())}&taskId=${encodeURIComponent(task.taskId)}`);
        const data = await res.json();
        if (!res.ok) { list.innerHTML = `<li class="msg-list__empty">${escapeHtmlApp(data.message || '')}</li>`; return 0; }
        const items = data.comments || [];
        list.innerHTML = items.length ? items.map(m => MinitAIText.row(m)).join('')
          : `<li class="msg-list__empty">${escapeHtmlApp(t('comments.empty'))}</li>`;
        list.scrollTop = list.scrollHeight;
        if (this.overlay !== overlay) return;
        this.renderHistory(data.history || []);
        if (data.task) {
          this.task = data.task;
          this.overlay.querySelector('#commentsTitle').textContent = data.task.title;
          // the department can change (a task follows its new owner)
          this.overlay.querySelector('.modal__sub').innerHTML = this.subHtml(data.task);
          const leads = !!(data.canManage && MinitAI.canEdit());
          this.overlay.querySelector('#editBtn').hidden = !leads;
          this.overlay.querySelector('#deleteBtn').hidden = !leads;
          const doneBtn = this.overlay.querySelector('#doneBtn');
          doneBtn.hidden = !leads;
          doneBtn.innerHTML = data.task.status === 'COMPLETED'
            ? `<span>${escapeHtmlApp(t('task.reopen'))}</span>`
            : `${ICONS.check}<span>${escapeHtmlApp(t('task.markDone'))}</span>`;
          await MinitAIWork.render(overlay.querySelector('#workBox'), data.task, async () => {
            if (this.overlay !== overlay) { onChange?.(); return; }
            this.changed = true;
            await load();
            if (this.overlay === overlay) this.focusSection(overlay, 'work');
          });
          if (this.overlay === overlay) await this.renderOwner(data.task, !!data.canManage);
        }
        return items.length;
      } catch {
        list.innerHTML = `<li class="msg-list__empty">${escapeHtmlApp(t('login.err.server'))}</li>`;
        return 0;
      }
    };
    this.reload = load;
    await load();

    // managers can correct a saved task (POST /api/tasks/update; Java validates)
    const editBox = overlay.querySelector('#editBox');
    overlay.querySelector('#editBtn').addEventListener('click', () => {
      const cur = this.task || task;
      editBox.hidden = !editBox.hidden;
      if (editBox.hidden) return;
      editBox.querySelector('#editTitle').value = cur.title || '';
      editBox.querySelector('#editDue').value = cur.dueDate || '';
      editBox.querySelector('#editNotes').value = cur.notes || '';
      editBox.querySelector('#editTitle').focus();
    });
    overlay.querySelector('#editCancel').addEventListener('click', () => { editBox.hidden = true; });
    // mark done / re-open and delete live here, not on the card (Java checks who may)
    overlay.querySelector('#doneBtn').addEventListener('click', async () => {
      const res = await fetch(`${MinitAIDepts.API}/api/tasks/toggle`, {
        method: 'POST', headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ taskId: task.taskId, username: MinitAI.username() }),
      });
      if (!res.ok) { await MinitAI.showApiError(res, t('dash.toast.toggle.title')); return; }
      this.changed = true;
      MinitAIRefs.cache.delete(task.taskId);
      await load();
    });
    overlay.querySelector('#deleteBtn').addEventListener('click', async () => {
      const cur = this.task || task;
      if (!window.confirm(t('dash.delete.confirm', { title: cur.title }))) return;
      const res = await fetch(`${MinitAIDepts.API}/api/tasks?taskId=${encodeURIComponent(task.taskId)}&username=${encodeURIComponent(MinitAI.username())}`, { method: 'DELETE' });
      if (!res.ok) { await MinitAI.showApiError(res, t('dash.toast.delete.title')); return; }
      showToast({ title: t('dash.toast.deleted.title'), message: t('dash.toast.deleted.msg'), type: 'success', timeout: 4000 });
      this.changed = true;
      MinitAIRefs.cache.delete(task.taskId);
      this.close(lastFocus);
    });
    editBox.addEventListener('submit', async (e) => {
      e.preventDefault();
      const res = await fetch(`${MinitAIDepts.API}/api/tasks/update`, {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({
          username: MinitAI.username(), taskId: task.taskId,
          title: editBox.querySelector('#editTitle').value,
          dueDate: editBox.querySelector('#editDue').value,
          notes: editBox.querySelector('#editNotes').value,
        }),
      });
      if (!res.ok) { await MinitAI.showApiError(res, t('task.edit.err')); return; }
      editBox.hidden = true;
      this.changed = true;
      showToast({ title: t('task.edit.saved'), message: '', type: 'success', timeout: 3000 });
      await load();
    });

    if (this.overlay === overlay && document.activeElement === closeButton) this.focusSection(overlay, section);
    const form = overlay.querySelector('#commentsForm');
    if (!form) return;
    const input = form.querySelector('textarea');
    input.addEventListener('keydown', (e) => {
      if (e.key === 'Enter' && !e.shiftKey) { e.preventDefault(); form.requestSubmit(); }
    });
    form.addEventListener('submit', async (e) => {
      e.preventDefault();
      const text = input.value.trim();
      if (!text) return;
      const btn = form.querySelector('button');
      btn.disabled = true;
      try {
        const res = await fetch(`${MinitAIDepts.API}/api/tasks/comments`, {
          method: 'POST',
          headers: { 'Content-Type': 'application/json' },
          body: JSON.stringify({ username: MinitAI.username(), taskId: task.taskId, text }),
        });
        if (!res.ok) { await MinitAI.showApiError(res, t('comments.err')); return; }
        input.value = '';
        this.changed = true;
        await load();
      } catch {
        showToast({ title: t('comments.err'), message: t('login.err.server') });
      } finally {
        btn.disabled = false;
        input.focus();
      }
    });
  },

  /** Move focus to the section chosen on the task card. */
  focusSection(overlay, section) {
    const targets = { submission: ['#workFormTitle', '#workTitle'], feedback: ['#latestFeedback', '#workTitle'],
      work: ['#workTitle'], details: ['#commentsTitle'], discussion: ['#commentsInput', '#commentsList'] };
    const target = (targets[section] || []).map(selector => overlay.querySelector(selector))
      .find(el => el?.getClientRects().length);
    target?.focus();
  },

  /** Who did what to the task (task_history.txt), newest last. */
  /** "T-13 · Operations · From M-4 · due" with the ids as references. */
  subHtml(task) {
    return [MinitAIRefs.html(task.taskId), escapeHtmlApp(task.department || ''),
      task.meetingId ? `${escapeHtmlApp(t('ref.fromShort'))} ${MinitAIRefs.html(task.meetingId)}` : '',
      MinitAI.dueChip(task)].filter(Boolean).join(' · ');
  },

  renderHistory(history) {
    const box = this.overlay.querySelector('#historyBox');
    box.hidden = history.length === 0;
    this.overlay.querySelector('#historyCount').textContent = history.length ? `(${history.length})` : '';
    this.overlay.querySelector('#historyList').innerHTML = history.map(h => {
      const key = `history.${String(h.action || '').toLowerCase()}`;
      const what = t(key, { detail: h.detail || '' });
      return `<li><time>${escapeHtmlApp(MinitAIText.when(h.timestamp))}</time>
        <span><strong>${escapeHtmlApp(h.name || h.username)}</strong> ${MinitAIRefs.linkify(escapeHtmlApp(what === key ? h.action : what))}</span></li>`;
    }).join('');
  },

  /** Owner row: a select for managers, "Take it" / "Give back" for members, read-only otherwise. */
  async renderOwner(task, canManage) {
    const row = this.overlay.querySelector('#ownerRow');
    let people = { people: [], assignable: false };
    try {
      const res = await fetch(`${MinitAIDepts.API}/api/people?username=${encodeURIComponent(MinitAI.username())}&taskId=${encodeURIComponent(task.taskId)}`);
      if (res.ok) people = await res.json();
    } catch { /* offline: read-only owner */ }
    if (!people.assignable) { row.hidden = true; return; }
    row.hidden = false;
    const me = MinitAI.username();
    const ownerName = task.assignee ? (task.assigneeName || task.assignee) : t('owner.none');
    let control = `<span class="task-panel__owner-name">${escapeHtmlApp(ownerName)}</span>`;
    if (MinitAI.canEdit() && canManage) {
      // everyone, grouped by department; picking someone from another department
      // moves the task there with them (Java re-checks and moves it on save)
      control = `<select class="select" id="ownerSelect" aria-label="${escapeAttr(t('owner.label'))}" aria-describedby="ownerHint">
          <option value="">${escapeHtmlApp(t('owner.none'))}</option>
          ${MinitAIPeople.options(people.people, task.assignee)}
        </select><span class="task-panel__hint" id="ownerHint" hidden></span>`;
    } else if (MinitAI.canEdit() && !task.assignee && people.people.some(p => p.isYou && !p.movesTask && !p.unplaced)) {
      control += ` <button type="button" class="link-btn" data-owner="${escapeAttr(me)}">${escapeHtmlApp(t('owner.take'))}</button>`;
    } else if (MinitAI.canEdit() && MinitAI.isMine(task)) {
      control += ` <button type="button" class="link-btn link-btn--muted" data-owner="">${escapeHtmlApp(t('owner.giveBack'))}</button>`;
    }
    row.innerHTML = `<span class="task-panel__label">${escapeHtmlApp(t('owner.label'))}</span>${control}`;
    const assign = async (username) => {
      const res = await fetch(`${MinitAIDepts.API}/api/tasks/assign`, {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ username: me, taskId: task.taskId, assignee: username }),
      });
      if (!res.ok) { await MinitAI.showApiError(res, t('owner.err')); return; }
      const saved = await res.json().catch(() => ({}));
      this.changed = true;
      const person = people.people.find(p => p.username === username);
      const moved = saved.department && saved.department !== task.department;
      // say what happens next: where the task is now and where its owner finds it
      showToast({
        title: username ? t('owner.assignedTo', { name: person ? person.fullName : username }) : t('owner.saved'),
        message: moved ? escapeHtmlApp(t('owner.movedTo', { dept: saved.department })) : '',
        type: 'success', timeout: 7000,
      });
      await this.reload();
    };
    const select = row.querySelector('#ownerSelect');
    if (select) {
      const hint = row.querySelector('#ownerHint');
      select.addEventListener('change', () => {
        const p = people.people.find(x => x.username === select.value);
        hint.hidden = !(p && p.movesTask);
        if (p && p.movesTask) hint.textContent = t('owner.willMove', { dept: p.departmentName });
        assign(select.value);
      });
    }
    row.querySelectorAll('[data-owner]').forEach(b => b.addEventListener('click', () => assign(b.getAttribute('data-owner'))));
  },

  close(returnFocus) {
    if (this.overlay) this.overlay.remove();
    this.overlay = null;
    if (this.app) this.app.inert = false;
    this.app = null;
    if (this.onKey) document.removeEventListener('keydown', this.onKey);
    this.onKey = null;
    const refresh = this.changed && this.onChange;
    this.changed = false;
    returnFocus?.focus();
    if (typeof refresh !== 'function') return;
    const taskId = returnFocus?.dataset.comments;
    Promise.resolve(refresh()).then(() => {
      if (!taskId || this.overlay || document.activeElement !== document.body) return;
      const actions = [...document.querySelectorAll('[data-comments]')].filter(el => el.dataset.comments === taskId);
      const replacement = actions.find(el => Boolean(el.dataset.taskSection) === Boolean(returnFocus.dataset.taskSection));
      (replacement || document.getElementById('focusTitle'))?.focus();
    });
  },

  /** Small "comments" button for a task card. */
  button(task) {
    const n = task.commentCount || 0;
    return `<button type="button" class="link-btn link-btn--muted task-card__comments" data-comments="${escapeAttr(task.taskId)}"
      aria-label="${escapeAttr(t('comments.open', { title: task.title }))}">${ICONS.chat}<span>${n ? n : escapeHtmlApp(t('comments.add'))}</span></button>`;
  },
};

/* ---------- Work review: a task's submissions and reviews ----------
 * Used inside the task panel (the owner hands in work there) and on the
 * "To review" page. Java decides everything: canSubmit, the AI score and
 * pass mark, the criteria checks; this only shows them. */
const MinitAIWork = {
  esc(s) { return escapeHtmlApp(s == null ? '' : String(s)); },

  /** Keep completed legacy tasks and reviewed tasks recognizable across views. */
  status(task) {
    return task.status === 'COMPLETED' && task.reviewStatus !== 'APPROVED' ? 'COMPLETED' : task.reviewStatus;
  },

  /** opts.card: on a task card the card itself opens the details, so no "View details" button. */
  action(task, opts = {}) {
    const actions = {
      RETURNED: ['feedback', 'ux.feedback'],
      AI_RETURNED: ['feedback', 'ux.feedback'],
      WAITING_REVIEW: ['work', 'ux.submission'],
      AI_CHECKING: ['work', 'ux.submission'],
      APPROVED: ['work', 'ux.submission'],
      COMPLETED: ['details', 'ux.details'],
    };
    const [section, label] = task.isMine && !task.canLead
      ? (actions[this.status(task)] || ['submission', 'task.handIn']) : ['details', 'ux.details'];
    if (opts.card && section === 'details') return '';
    return '<button type="button" class="link-btn" data-comments="' + escapeAttr(task.taskId)
      + '" data-task-section="' + section + '">' + this.esc(t(label)) + '</button>';
  },

  badge(status) {
    const cls = { APPROVED: 'is-ok', COMPLETED: 'is-ok', WAITING_REVIEW: 'is-wait', AI_RETURNED: 'is-fix', RETURNED: 'is-fix', AI_CHECKING: 'is-busy' }[status] || '';
    return `<span class="work-state ${cls}">${this.esc(t(status ? 'st.' + status : 'st.none'))}</span>`;
  },

  review(r) {
    const advisory = r.kind === 'AI' && r.aiSource === 'OFFLINE_FALLBACK';
    const head = advisory ? this.esc(t('r.advisory')) : r.kind === 'AI'
      ? `${this.esc(t('r.ai'))}: <span class="tabular">${this.esc(t('r.score', { score: r.score, pass: r.passScore }))}</span>`
      : this.esc(t(r.passed ? 'r.approvedBy' : 'r.returnedBy', { name: r.reviewerName || r.reviewer }));
    let html = `<div class="work-review ${advisory ? '' : r.passed ? 'is-pass' : 'is-fail'}">
      <div class="work-review__head">${head}</div><div class="work-review__time">${this.esc(r.timestamp)}</div>`;
    if (advisory) html += `<p class="work-note">${this.esc(t('r.offline'))}</p>`;
    if (r.feedback) html += `<p class="work-review__label">${this.esc(t('r.feedback'))}</p><p class="work-text">${this.esc(r.feedback)}</p>`;
    if (r.checks && r.checks.length) {
      html += `<p class="work-review__label">${this.esc(t('r.checks'))}</p><ul class="work-checks">`
        + r.checks.map(c => `<li class="${c.ok ? 'is-ok' : 'is-miss'}"><span class="sr-only">${this.esc(t(c.ok ? 'r.met' : 'r.missing'))}</span>${this.esc(c.text)}</li>`).join('') + '</ul>';
    }
    if (r.suggestions && r.suggestions.length) {
      html += `<p class="work-review__label">${this.esc(t('r.suggestions'))}</p><ul class="work-suggest">`
        + r.suggestions.map(x => `<li>${this.esc(x)}</li>`).join('') + '</ul>';
    }
    return html + '</div>';
  },

  body(sub) {
    let html = `<p class="work-text">${this.esc(sub.content)}</p>`;
    if (sub.link) html += `<p><a class="work-link" href="${this.esc(sub.link)}" target="_blank" rel="noopener noreferrer">${this.esc(sub.link)}</a></p>`;
    if (sub.forced) html += `<p class="work-note">${this.esc(t('r.forced'))}</p>`;
    return html;
  },

  /** Criteria lines without "- " bullets. */
  lines(text) {
    return String(text || '').split('\n').map(l => l.replace(/^\s*[-*]\s*/, '').trim()).filter(Boolean);
  },

  async post(path, body) {
    const res = await fetch(`${MinitAIDepts.API}${path}`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify(Object.assign({ username: MinitAI.username() }, body)),
    });
    const data = await res.json().catch(() => ({}));
    if (!res.ok || data.ok === false) throw new Error(data.message || `HTTP ${res.status}`);
    return data;
  },

  /**
   * The "Work" part of the task panel. The owner sees what reviewers check,
   * the latest feedback and the hand-in form; leaders see the latest
   * submission and a link to review it; everyone else sees nothing here.
   */
  async render(box, task, onChange) {
    if (!box) return;
    if (!task.isMine && !task.canLead) { box.hidden = true; return; }
    let data;
    try {
      const res = await fetch(`${MinitAIDepts.API}/api/work/task?username=${encodeURIComponent(MinitAI.username())}&taskId=${encodeURIComponent(task.taskId)}`);
      data = await res.json();
      if (!res.ok) { box.hidden = true; return; }
    } catch { box.hidden = true; return; }
    const subs = data.submissions || [];
    const latest = subs[0];
    const owner = task.isMine && !task.canLead;
    if (!owner && !latest) { box.hidden = true; return; }
    box.hidden = false;
    let html = `<div class="work-detail__head"><h3 class="work-block__title" id="workTitle" tabindex="-1">${this.esc(t('work.title'))}</h3>${this.badge(this.status(data.task))}</div>`;
    const criteria = data.criteria ? this.lines(data.criteria.criteria) : [];
    const reviews = (latest?.reviews || []).slice().reverse();
    const returned = latest && ['RETURNED', 'AI_RETURNED'].includes(latest.status);
    const feedback = returned && reviews.find(r => r.kind === (latest.status === 'RETURNED' ? 'HUMAN' : 'AI'));
    if (feedback) {
      html += '<div id="latestFeedback" class="work-block" tabindex="-1">' + this.review(feedback) + '</div>';
      if (owner && latest.status === 'AI_RETURNED') {
        html += `<div class="work-actions"><button type="button" class="btn btn--subtle btn--sm" data-work="forward">${this.esc(t('d.forward'))}</button>
          <span class="muted">${this.esc(t('d.forwardHint'))}</span></div>`;
      }
    }
    if (latest) {
      const waiting = latest.status === 'WAITING_REVIEW';
      if (waiting) {
        html += owner ? `<p class="work-note">${this.esc(t('d.waiting'))}</p>`
          : `<p class="work-actions"><a class="btn btn--primary btn--sm" href="work.html">${this.esc(t('d.goReview'))}</a></p>`;
      }
      if (latest.status === 'APPROVED') html += `<p class="work-note">${this.esc(t('d.approved'))}</p>`;
      const detail = `<p class="work-review__time">${this.esc(latest.submittedAt)}</p>${this.body(latest)}
        ${reviews.filter(r => r !== feedback).map(r => this.review(r)).join('')}`;
      html += `<details class="work-history" ${returned ? '' : 'open'}>
        <summary>${this.esc(t(owner ? 'd.your' : 'd.their', { n: latest.attempt, name: latest.name }))}</summary>
        ${detail}</details>`;
    }
    if (owner && data.canSubmit) {
      const submitLabel = returned ? 'ux.revise' : latest?.status === 'WAITING_REVIEW' ? 'ux.replace' : 'd.submit';
      html += `<div class="work-block"><h4 class="work-block__title" id="workFormTitle" tabindex="-1">${this.esc(t(latest ? 'd.again' : 'd.new'))}</h4>
        <p class="work-review__label">${this.esc(t('d.standard'))}</p>
        ${criteria.length ? '<ul class="work-suggest">' + criteria.map(line => '<li>' + this.esc(line) + '</li>').join('') + '</ul>'
          : '<p class="muted">' + this.esc(t('d.standardNone')) + '</p>'}
        <label class="sr-only" for="workContent">${this.esc(t('d.new'))}</label>
        <textarea class="textarea" id="workContent" rows="5" placeholder="${this.esc(t('d.contentPh'))}"></textarea>
        <label class="field__label" for="workLinkInput" style="margin-top:8px">${this.esc(t('d.link'))}</label>
        <input class="input" id="workLinkInput" type="url" placeholder="${this.esc(t('d.linkPh'))}" />
        <div class="work-actions">
          <button type="button" class="btn btn--subtle btn--sm" id="workFileButton">${this.esc(t('work.file'))}</button>
          <input type="file" id="workFile" accept=".txt,.md,.csv,text/plain" hidden />
          <button type="button" class="btn btn--primary" data-work="submit">${this.esc(t(submitLabel))}</button>
        </div></div>`;
    }
    if (subs.length > 1) {
      html += `<details class="work-history"><summary>${this.esc(t('d.history', { n: subs.length - 1 }))}</summary>`
        + subs.slice(1).map(x => `<div class="work-block"><div class="work-detail__head"><h4 class="work-block__title">${this.esc(t('d.your', { n: x.attempt }))}</h4>${this.badge(x.status)}</div>
          <p class="work-review__time">${this.esc(x.submittedAt)}</p>${this.body(x)}${(x.reviews || []).map(r => this.review(r)).join('')}</div>`).join('')
        + '</details>';
    }
    box.innerHTML = html;

    const fwd = box.querySelector('[data-work="forward"]');
    if (fwd) fwd.addEventListener('click', async () => {
      fwd.disabled = true;
      try {
        await this.post('/api/work/forward', { submissionId: latest.id });
        showToast({ title: this.esc(t('forwarded')), message: '', type: 'success', timeout: 3000 });
        onChange();
      } catch (err) { fwd.disabled = false; showToast({ title: this.esc(t('work.err')), message: this.esc(err.message) }); }
    });
    const file = box.querySelector('#workFile');
    box.querySelector('#workFileButton')?.addEventListener('click', () => file.click());
    if (file) file.addEventListener('change', async () => {
      const f = file.files && file.files[0];
      if (!f) return;
      try {
        const content = box.querySelector('#workContent');
        content.value = (await f.text()).slice(0, 8000);
        content.focus();
      } catch {
        showToast({ title: this.esc(t('ux.fileError')) });
      }
      file.value = '';
    });
    const btn = box.querySelector('[data-work="submit"]');
    if (btn) btn.addEventListener('click', async () => {
      btn.disabled = true;
      const label = btn.textContent;
      btn.textContent = t('d.submitting');
      try {
        const res = await this.post('/api/work/submit', {
          taskId: task.taskId, content: box.querySelector('#workContent').value,
          link: box.querySelector('#workLinkInput').value, lang: MinitAILang.lang,
        });
        const ai = (res.submission.reviews || []).find(review => review.kind === 'AI');
        if (ai) {
          const advisory = ai.aiSource === 'OFFLINE_FALLBACK';
          const title = advisory ? t('submitted.advisory')
            : t(res.submission.status === 'WAITING_REVIEW' ? 'submitted.pass' : 'submitted.fail', { score: ai.score });
          showToast({ title: this.esc(title), message: advisory ? this.esc(t('r.offline')) : '',
            type: res.submission.status === 'WAITING_REVIEW' ? 'success' : 'info', timeout: 6000 });
        }
        onChange();
      } catch (err) {
        btn.disabled = false;
        btn.textContent = label;
        showToast({ title: this.esc(t('work.err')), message: this.esc(err.message) });
      }
    });
  },
};

/* ---------- Share a meeting follow-up ----------
 * The text is written by Java (GET /api/share, FollowUpMessageBuilder); this
 * dialog only shows it and hands it to the clipboard, WhatsApp, e-mail or
 * the team channel (POST /api/share/channel). */
const MinitAIShare = {
  async open(meetingId, meetingTitle) {
    this.close();
    const lastFocus = document.activeElement;
    const depts = MinitAIDepts.names();
    const overlay = document.createElement('div');
    overlay.className = 'modal-overlay';
    overlay.innerHTML = `
      <div class="modal share" role="dialog" aria-modal="true" aria-labelledby="shareTitle">
        <div class="comments__head">
          <div>
            <h2 class="modal__title" id="shareTitle">${escapeHtmlApp(t('share.title'))}</h2>
            <p class="modal__sub">${escapeHtmlApp(meetingTitle || meetingId)}</p>
          </div>
          <button type="button" class="icon-btn" data-close aria-label="${escapeAttr(t('chat.close'))}">${ICONS.x}</button>
        </div>
        <div class="share__body">
          <div class="share__options">
            <label class="field"><span class="field__label">${escapeHtmlApp(t('share.dept'))}</span>
              <select class="select" id="shareDept"><option value="">${escapeHtmlApp(t('share.allDepts'))}</option>
                ${depts.map(d => `<option>${escapeHtmlApp(d)}</option>`).join('')}</select></label>
            <label class="field"><span class="field__label">${escapeHtmlApp(t('share.lang'))}</span>
              <select class="select" id="shareLang"><option value="en">English</option><option value="ms" ${MinitAILang.lang === 'ms' ? 'selected' : ''}>Bahasa Melayu</option><option value="zh" ${MinitAILang.lang === 'zh' ? 'selected' : ''}>中文</option></select></label>
          </div>
          <label class="sr-only" for="shareText">${escapeHtmlApp(t('share.preview'))}</label>
          <textarea class="share__text" id="shareText" rows="12" readonly></textarea>
          <p class="share__hint">${escapeHtmlApp(t('share.hint'))}</p>
        </div>
        <div class="modal__actions share__actions">
          <button type="button" class="btn btn--subtle" id="shareChannel" hidden>${ICONS.chat}<span>${escapeHtmlApp(t('share.channel'))}</span></button>
          <a class="btn btn--subtle" id="shareMail" target="_blank" rel="noopener">${escapeHtmlApp(t('share.email'))}</a>
          <a class="btn btn--subtle" id="shareWa" target="_blank" rel="noopener">WhatsApp</a>
          <button type="button" class="btn btn--primary" id="shareCopy">${escapeHtmlApp(t('share.copy'))}</button>
        </div>
      </div>`;
    document.body.appendChild(overlay);
    this.overlay = overlay;
    this.onKey = (e) => { if (e.key === 'Escape') this.close(lastFocus); };
    document.addEventListener('keydown', this.onKey);
    overlay.addEventListener('click', (e) => { if (e.target === overlay || e.target.closest('[data-close]')) this.close(lastFocus); });

    const textEl = overlay.querySelector('#shareText');
    const deptEl = overlay.querySelector('#shareDept');
    const langEl = overlay.querySelector('#shareLang');
    const load = async () => {
      textEl.value = t('chat.loading');
      try {
        const res = await fetch(`${MinitAIDepts.API}/api/share?username=${encodeURIComponent(MinitAI.username())}&meetingId=${encodeURIComponent(meetingId)}&dept=${encodeURIComponent(deptEl.value)}&lang=${langEl.value}`);
        const data = await res.json();
        textEl.value = res.ok ? data.text : (data.message || '');
        overlay.querySelector('#shareChannel').hidden = !data.canPostToChannel;
        const subject = `${t('share.subject')}: ${meetingTitle || meetingId}`;
        overlay.querySelector('#shareWa').href = `https://wa.me/?text=${encodeURIComponent(textEl.value)}`;
        overlay.querySelector('#shareMail').href = `mailto:?subject=${encodeURIComponent(subject)}&body=${encodeURIComponent(textEl.value.replace(/\*/g, ''))}`;
      } catch {
        textEl.value = t('login.err.server');
      }
    };
    deptEl.addEventListener('change', load);
    langEl.addEventListener('change', load);
    overlay.querySelector('#shareCopy').addEventListener('click', async () => {
      try {
        await navigator.clipboard.writeText(textEl.value);
      } catch {
        textEl.select(); // clipboard blocked: select it so Ctrl+C works
        document.execCommand && document.execCommand('copy');
      }
      showToast({ title: t('share.copied'), message: escapeHtmlApp(t('share.copiedMsg')), type: 'success', timeout: 4000 });
    });
    overlay.querySelector('#shareChannel').addEventListener('click', async () => {
      const res = await fetch(`${MinitAIDepts.API}/api/share/channel`, {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ username: MinitAI.username(), meetingId, dept: deptEl.value, lang: langEl.value }),
      });
      if (!res.ok) { await MinitAI.showApiError(res, t('team.err.post')); return; }
      showToast({ title: t('share.posted'), message: '', type: 'success', timeout: 4000,
        action: { label: escapeHtmlApp(t('share.openChannel')), onClick: () => { window.location.href = 'team.html'; } } });
    });
    await load();
    overlay.querySelector('#shareCopy').focus();
  },

  close(returnFocus) {
    if (this.overlay) this.overlay.remove();
    this.overlay = null;
    if (this.onKey) document.removeEventListener('keydown', this.onKey);
    this.onKey = null;
    if (returnFocus && returnFocus.focus) returnFocus.focus();
  },
};

// one click handler for every task card's comments button
document.addEventListener('click', (e) => {
  if (typeof window.findTaskForComments !== 'function') return;
  const btn = e.target.closest('[data-comments]');
  if (btn) {
    const task = window.findTaskForComments(btn.getAttribute('data-comments'));
    if (task) MinitAIComments.open(task, window.onCommentsChanged, btn.dataset.taskSection || 'discussion');
    return;
  }
  // a click anywhere else on a task card (not on its own buttons or links) opens the details
  const card = e.target.closest('.task-card[data-id]');
  if (!card || e.target.closest('button, a, input, select, textarea, label, summary')) return;
  const task = window.findTaskForComments(card.dataset.id);
  if (task) MinitAIComments.open(task, window.onCommentsChanged, 'details');
});
document.addEventListener('keydown', (e) => {
  if ((e.key !== 'Enter' && e.key !== ' ') || !e.target.matches?.('.task-card[data-id]')) return;
  e.preventDefault();
  e.target.click();
});

/* ---------- First-run tutorial ----------
 * Replay it from the sidebar or profile menu. Steps without a visible control
 * appear in the centre. Escape closes and arrow keys move between steps. */
const MinitAITour = {
  index: 0,
  steps: [],
  els: null,
  lastFocus: null,

  storageKey() {
    return `minitai.tourDone.${MinitAI.username() || 'anon'}`;
  },

  /** Steps for the current user; each {target?, title, body}. */
  buildSteps() {
    const guest = MinitAI.isGuest();
    const employee = MinitAI.isEmployee();
    const personal = MinitAI.isPersonal();
    const manager = MinitAI.canManage();
    return [
      { title: 'tour.welcome.title', body: guest ? 'tour.welcome.guest' : 'tour.welcome.body' },
      { target: '#wsSwitchBtn', title: 'tour.ws.title', body: guest ? 'tour.workspace.guest' : 'tour.ws.body' },
      { target: '[data-nav="transcribe"]', title: 'shell.nav.newMeeting',
        body: guest ? 'tour.capture.guest' : manager ? 'tour.capture.body' : 'tour.capture.personal' },
      { target: '#nextMeeting', title: 'tour.planning.title',
        body: manager ? 'tour.planning.body' : 'tour.planning.viewer' },
      { title: 'tour.draft.title', body: guest ? 'tour.draft.guest' : 'tour.draft.body' },
      { target: '#focusPanel', title: employee ? 'ux.action' : 'focus.title',
        body: employee ? 'ux.introEmployee' : 'tour.focus.body' },
      { target: '[data-nav="board"]', title: employee ? 'shell.nav.myTasks' : 'tour.tasks.title',
        body: employee ? 'tour.tasks.employee' : personal ? 'tour.tasks.personal' : 'tour.tasks.department' },
      { target: employee ? '[data-nav="board"]' : '[data-nav="work"]', title: 'shell.nav.review',
        body: manager && !personal ? 'tour.submissions.manager' : employee ? 'tour.submissions.employee' : 'tour.submissions.overview' },
      { target: '[data-nav="history"]', title: 'shell.nav.history',
        body: guest ? 'tour.history.guest' : 'tour.history.body' },
      { target: '[data-nav="team"]', title: 'shell.nav.team',
        body: guest ? 'tour.team.bodyGuest' : !personal && MinitAI.canAdminister() ? 'tour.team.admin' : 'tour.team.body' },
      { target: '[data-nav="insights"]', title: 'shell.nav.insights',
        body: employee ? 'tour.insights.employee' : 'tour.insights.body' },
      { target: '#helperCase', title: 'tour.helper.title', body: guest ? 'tour.lambtae.guest' : 'tour.helper.body' },
      { target: '#profileMenuButton', title: 'tour.settings.title',
        body: guest ? 'tour.settings.guest' : 'tour.settings.body' },
    ];
  },

  /** A role-specific control may be absent or hidden in the current layout. */
  currentTarget() {
    const selector = this.steps[this.index].target;
    const target = selector ? document.querySelector(selector) : null;
    return target?.getClientRects().length ? target : null;
  },

  start() {
    // The tour points at dashboard elements; elsewhere, go there first.
    if (!location.pathname.endsWith('/dashboard.html')) {
      sessionStorage.setItem('minitai.tourPending', '1');
      window.location.href = 'dashboard.html';
      return;
    }
    this.close(false);
    this.steps = this.buildSteps();
    this.index = 0;
    this.lastFocus = document.activeElement;
    const layer = document.createElement('div');
    layer.className = 'tour';
    layer.innerHTML = `
      <div class="tour__ring" aria-hidden="true"></div>
      <div class="tour__card" role="dialog" aria-modal="true" aria-labelledby="tourTitle" aria-describedby="tourBody" tabindex="-1">
        <div class="tour__step" id="tourStep"></div>
        <h2 class="tour__title" id="tourTitle"></h2>
        <p class="tour__body" id="tourBody"></p>
        <div class="tour__actions">
          <button type="button" class="btn btn--ghost" id="tourSkip"></button>
          <span class="tour__spacer"></span>
          <button type="button" class="btn btn--subtle" id="tourBack"></button>
          <button type="button" class="btn btn--primary" id="tourNext"></button>
        </div>
      </div>`;
    document.body.appendChild(layer);
    this.els = {
      layer,
      ring: layer.querySelector('.tour__ring'),
      card: layer.querySelector('.tour__card'),
      step: layer.querySelector('#tourStep'),
      title: layer.querySelector('#tourTitle'),
      body: layer.querySelector('#tourBody'),
      skip: layer.querySelector('#tourSkip'),
      back: layer.querySelector('#tourBack'),
      next: layer.querySelector('#tourNext'),
    };
    this.els.skip.addEventListener('click', () => this.close(true));
    this.els.back.addEventListener('click', () => this.go(this.index - 1));
    this.els.next.addEventListener('click', () => {
      if (this.index >= this.steps.length - 1) this.close(true);
      else this.go(this.index + 1);
    });
    layer.addEventListener('keydown', (e) => {
      if (e.key === 'Escape') this.close(true);
      else if (e.key === 'ArrowRight') this.els.next.click();
      else if (e.key === 'ArrowLeft' && this.index > 0) this.go(this.index - 1);
      else if (e.key === 'Tab') this.trapFocus(e);
    });
    this.onResize = () => this.position();
    window.addEventListener('resize', this.onResize);
    this.go(0);
  },

  go(i) {
    if (!this.els || i < 0 || i >= this.steps.length) return;
    this.index = i;
    const step = this.steps[i];
    this.els.step.textContent = t('tour.stepOf', { n: i + 1, total: this.steps.length });
    this.els.title.textContent = t(step.title);
    this.els.body.textContent = t(step.body);
    this.els.skip.textContent = t('tour.skip');
    this.els.back.textContent = t('tour.back');
    this.els.back.hidden = i === 0;
    this.els.next.textContent = i === this.steps.length - 1 ? t('tour.done') : t('tour.next');
    const target = this.currentTarget();
    if (target) target.scrollIntoView({ block: 'nearest', behavior: 'instant' });
    this.position();
    const { card, next } = this.els;
    // Focusing Next can scroll the heading out of view on short screens.
    card.scrollTop = 0;
    const initialFocus = card.scrollHeight > card.clientHeight ? card : next;
    initialFocus.focus({ preventScroll: true });
  },

  /** Puts the highlight ring on the target and the card beside it (or centred). */
  position() {
    if (!this.els) return;
    const target = this.currentTarget();
    const card = this.els.card;
    const ring = this.els.ring;
    if (!target) {
      ring.classList.add('is-hidden');
      card.classList.add('is-centered');
      card.style.left = '';
      card.style.top = '';
      return;
    }
    card.classList.remove('is-centered');
    ring.classList.remove('is-hidden');
    const r = target.getBoundingClientRect();
    const pad = 6;
    // very tall targets (the board) get a ring around their visible part only
    const top = Math.max(r.top, 8);
    const bottom = Math.min(r.bottom, window.innerHeight - 8);
    ring.style.left = `${r.left - pad}px`;
    ring.style.top = `${top - pad}px`;
    ring.style.width = `${r.width + pad * 2}px`;
    ring.style.height = `${Math.max(bottom - top, 24) + pad * 2}px`;

    const cw = card.offsetWidth;
    const ch = card.offsetHeight;
    const gap = 14;
    let left;
    let topPos;
    if (r.right + gap + cw < window.innerWidth) {            // right of target
      left = r.right + gap;
      topPos = top;
    } else if (bottom + gap + ch < window.innerHeight) {      // below
      left = r.left;
      topPos = bottom + gap;
    } else {                                                   // above
      left = r.left;
      topPos = top - gap - ch;
    }
    left = Math.min(Math.max(12, left), window.innerWidth - cw - 12);
    topPos = Math.min(Math.max(12, topPos), window.innerHeight - ch - 12);
    card.style.left = `${left}px`;
    card.style.top = `${topPos}px`;
  },

  trapFocus(e) {
    const focusable = Array.from(this.els.card.querySelectorAll('button:not([hidden])'));
    if (!focusable.length) return;
    const first = focusable[0];
    const last = focusable[focusable.length - 1];
    if (e.shiftKey && (document.activeElement === first || document.activeElement === this.els.card)) {
      e.preventDefault();
      last.focus();
    }
    else if (!e.shiftKey && document.activeElement === last) { e.preventDefault(); first.focus(); }
  },

  close(remember) {
    if (remember) localStorage.setItem(this.storageKey(), '1');
    if (!this.els) return;
    window.removeEventListener('resize', this.onResize);
    this.els.layer.remove();
    this.els = null;
    if (this.lastFocus && this.lastFocus.focus) this.lastFocus.focus();
  },
};

/** Keeps every .theme-toggle button's icon/title aligned with the theme. */
/* ---------- Lambtae, the in-app assistant (bottom-right of every page) ----------
 * The lamb in the suitcase, reused from our Workforce Futures helper. Java does
 * all the work (POST /api/assistant): it answers from this workspace's data and
 * may propose actions. An action runs only when the person clicks it, and Java
 * checks it again (POST /api/assistant/act). This module only shows things.
 * Highlight text on any page and choose "Ask Lambtae" to ask about it. */
const MinitAIHelper = {
  NAME: 'Lambtae', // a name, so the same in every language
  open: false,
  loaded: false,
  busy: false,
  saved: true,
  messages: [],
  quote: null,
  page: '',

  lambImg(cls) {
    return `<img class="${cls}" src="art/lamb.png" alt="" draggable="false" onerror="this.onerror=null;this.src='art/lamb.svg'">`;
  },

  /* The suitcase: a back (lid + handle) and a front, with the lamb between them. */
  caseSvg() {
    const back = `<svg class="case-back" viewBox="0 0 120 100" aria-hidden="true">
      <g class="case-lid"><path class="case-handle" d="M46 24v-7a6 6 0 0 1 6-6h16a6 6 0 0 1 6 6v7" fill="none" stroke-width="5" stroke-linecap="round"/>
      <rect class="case-shell" x="8" y="22" width="104" height="22" rx="7" stroke-width="2"/>
      <rect class="case-latch" x="53" y="36" width="14" height="9" rx="2" stroke-width="1.5"/></g>
      <rect class="case-inside" x="12" y="38" width="96" height="10"/></svg>`;
    const front = `<svg class="case-front" viewBox="0 0 120 100" aria-hidden="true">
      <rect class="case-shell" x="8" y="42" width="104" height="52" rx="7" stroke-width="2"/>
      <rect class="case-stitch" x="14" y="48" width="92" height="40" rx="4" fill="none" stroke-width="1.2" stroke-dasharray="3 4"/>
      <rect class="case-latch" x="55" y="42" width="10" height="6" rx="1.5" stroke-width="1.2"/>
      <circle class="case-badge" cx="92" cy="72" r="9"/><path class="case-badge-half" d="M92 63a9 9 0 0 1 0 18z"/></svg>`;
    return `${back}<span class="case-peek">${this.lambImg('case-lamb')}</span>${front}`;
  },

  storeKey() { return 'minitai.helper.' + (MinitAI.username() || '') + '.' + (MinitAI.workspaceId() || ''); },

  init(activeId) {
    if (!MinitAI.user || document.getElementById('helper')) return;
    // the review / new meeting flow keeps its own sticky bar in that corner
    if (activeId === 'transcribe') return;
    this.page = activeId || '';
    const seen = localStorage.getItem('minitai.helperSeen') === '1';
    const root = document.createElement('div');
    root.id = 'helper';
    root.className = 'helper' + (seen ? '' : ' is-new');
    root.innerHTML = `
      <section class="helper-chat" id="helperChat" role="dialog" aria-modal="false" aria-labelledby="helperTitle" hidden>
        <header class="helper-chat__head">
          <span class="helper-chat__peek" aria-hidden="true">${this.lambImg('helper-chat__lamb')}</span>
          <div class="helper-chat__who">
            <h2 id="helperTitle">${this.NAME}</h2>
            <p id="helperSub"></p>
          </div>
          <div class="helper-chat__tools">
            <button type="button" class="icon-btn" id="helperClear">${ICONS.trash}</button>
            <button type="button" class="icon-btn" id="helperClose">${ICONS.x}</button>
          </div>
        </header>
        <div class="helper-chat__log" id="helperLog" aria-live="polite"></div>
        <div class="helper-chat__quote" id="helperQuote" hidden>
          <blockquote id="helperQuoteText"></blockquote>
          <button type="button" class="icon-btn" id="helperQuoteDrop">${ICONS.x}</button>
        </div>
        <form class="helper-chat__form" id="helperForm" autocomplete="off">
          <label class="sr-only" for="helperInput" id="helperInputLabel"></label>
          <textarea id="helperInput" rows="1" maxlength="500"></textarea>
          <button type="submit" class="btn btn--primary btn--sm" id="helperSend">${ICONS.send}<span id="helperSendText"></span></button>
        </form>
        <p class="helper-chat__foot" id="helperFoot"></p>
      </section>
      <span class="helper__label" id="helperLabel" aria-hidden="true"></span>
      <button type="button" class="helper__case" id="helperCase" aria-expanded="false" aria-controls="helperChat">${this.caseSvg()}</button>`;
    document.body.appendChild(root);
    this.root = root;

    root.querySelector('#helperCase').addEventListener('click', () => this.toggle());
    root.querySelector('#helperClose').addEventListener('click', () => this.toggle(false));
    root.querySelector('#helperClear').addEventListener('click', () => this.clear());
    root.querySelector('#helperQuoteDrop').addEventListener('click', () => { this.quote = null; this.renderQuote(); });
    const input = root.querySelector('#helperInput');
    root.querySelector('#helperForm').addEventListener('submit', (e) => { e.preventDefault(); this.send(input.value); });
    input.addEventListener('keydown', (e) => {
      if (e.key === 'Enter' && !e.shiftKey) { e.preventDefault(); this.send(input.value); }
    });
    input.addEventListener('input', () => { input.style.height = 'auto'; input.style.height = Math.min(input.scrollHeight, 120) + 'px'; });
    root.addEventListener('keydown', (e) => { if (e.key === 'Escape' && this.open) { this.toggle(false); } });
    root.querySelector('#helperLog').addEventListener('click', (e) => this.onLogClick(e));
    window.addEventListener('minitai:langchange', () => { this.renderText(); this.renderLog(); });
    this.renderText();
    this.initSelection();
    // old "Ask MinitAI" links land here (ask.html redirects to #ask): open the chat
    if (location.hash === '#ask') {
      history.replaceState(null, '', location.pathname + location.search);
      this.toggle(true);
    } else if (sessionStorage.getItem(this.OPEN_KEY)) {
      // the chat was open on the previous page: keep it open, without taking focus
      this.toggle(true, { focus: false });
    }
  },

  /* Open/closed survives page changes within this tab. */
  OPEN_KEY: 'minitai.helperOpen',

  /* Static words in the current language. */
  renderText() {
    const r = this.root;
    if (!r) return;
    r.querySelector('#helperSub').textContent = t('helper.sub', { ws: MinitAI.workspaceName() });
    r.querySelector('#helperLabel').textContent = t('helper.ask', { name: this.NAME });
    const caseBtn = r.querySelector('#helperCase');
    const caseLabel = t(this.open ? 'helper.close' : 'helper.open', { name: this.NAME });
    caseBtn.setAttribute('aria-label', caseLabel);
    caseBtn.title = caseLabel;
    for (const [id, key] of [['#helperClear', 'helper.clear'], ['#helperClose', 'chat.close'], ['#helperQuoteDrop', 'helper.quoteDrop']]) {
      const b = r.querySelector(id);
      b.setAttribute('aria-label', t(key));
      b.title = t(key);
    }
    r.querySelector('#helperClear').hidden = !this.messages.length;
    r.querySelector('#helperInputLabel').textContent = t('helper.ask', { name: this.NAME });
    r.querySelector('#helperInput').placeholder = t(this.quote ? 'helper.placeholderQuote' : 'helper.placeholder');
    r.querySelector('#helperSendText').textContent = t('helper.send');
    r.querySelector('#helperFoot').textContent = t('helper.foot');
  },

  async toggle(force, opts = {}) {
    const open = typeof force === 'boolean' ? force : !this.open;
    if (open === this.open) return;
    const r = this.root;
    this.open = open;
    if (open) sessionStorage.setItem(this.OPEN_KEY, '1');
    else sessionStorage.removeItem(this.OPEN_KEY);
    r.classList.toggle('is-open', open);
    r.querySelector('#helperChat').hidden = !open;
    r.querySelector('#helperCase').setAttribute('aria-expanded', String(open));
    this.renderText();
    if (!open) {
      this.quote = null;
      this.renderQuote();
      r.querySelector('#helperCase').focus();
      return;
    }
    if (!localStorage.getItem('minitai.helperSeen')) {
      localStorage.setItem('minitai.helperSeen', '1');
      r.classList.remove('is-new');
    }
    if (opts.focus !== false) r.querySelector('#helperInput').focus();
    if (!this.loaded) await this.load();
  },

  async load() {
    this.renderLog();
    try {
      const res = await fetch(`${MinitAIDepts.API}/api/assistant?username=${encodeURIComponent(MinitAI.username())}`);
      const data = await res.json();
      if (!res.ok) throw new Error(data.message || `HTTP ${res.status}`);
      this.saved = !!data.saved;
      this.messages = data.saved ? this.withViewDetails(data.messages || [])
        : JSON.parse(sessionStorage.getItem(this.storeKey()) || '[]'); // guests: this tab only
    } catch {
      this.messages = [];
    }
    this.loaded = true;
    this.renderText();
    this.renderLog();
  },

  remember() {
    if (!this.saved) sessionStorage.setItem(this.storeKey(), JSON.stringify(this.messages.slice(-40)));
    // assistant_chat.txt keeps the text only; this tab also keeps the quotes,
    // sources and action buttons so they survive a page change
    else sessionStorage.setItem(this.storeKey() + '.view', JSON.stringify(this.messages.slice(-40)));
  },

  /* Server history plus the quotes/sources this tab already showed for the same messages. */
  withViewDetails(messages) {
    let view;
    try { view = JSON.parse(sessionStorage.getItem(this.storeKey() + '.view') || '[]'); } catch { view = []; }
    const offset = messages.length - view.length;
    if (!view.length || offset < 0) return messages;
    return messages.map((m, i) => {
      const v = view[i - offset];
      return v && v.role === m.role && v.text === m.text ? { ...m, ...v } : m;
    });
  },

  /* Starter questions that fit the person's role here (sent in the current language). */
  suggestions() {
    if (MinitAI.isGuest()) return ['helper.q.overdue', 'helper.q.meeting', 'helper.q.team', 'helper.q.app'];
    if (MinitAI.isEmployee()) return ['helper.q.today', 'helper.q.mine', 'helper.q.meeting', 'helper.q.channel'];
    if (MinitAI.canManage()) return ['helper.q.overdue', 'helper.q.owners', 'helper.q.meeting', 'helper.q.full'];
    return ['helper.q.today', 'helper.q.week', 'helper.q.meeting', 'helper.q.channel'];
  },

  renderLog() {
    const log = this.root && this.root.querySelector('#helperLog');
    if (!log) return;
    const esc = escapeHtmlApp;
    let html = '';
    if (!this.loaded) {
      html = `<p class="helper-chat__note">${esc(t('helper.opening'))}</p>`;
    } else if (!this.messages.length) {
      const first = (MinitAI.user.name || '').split(' ')[0];
      html = `<div class="hmsg hmsg--bot"><p>${esc(t('helper.hello', { name: first }))}</p><p class="hmsg__hint">${esc(t('helper.tip', { name: this.NAME }))}</p></div>
        <div class="helper-chat__suggest">${this.suggestions().map(k => `<button type="button" class="helper-chip" data-ask="${escapeAttr(t(k))}">${esc(t(k))}</button>`).join('')}</div>`;
    }
    html += this.messages.map((m, i) => this.msgHtml(m, i)).join('');
    if (this.busy) html += `<div class="hmsg hmsg--bot hmsg--typing" aria-label="${escapeAttr(t('helper.thinking', { name: this.NAME }))}"><span></span><span></span><span></span></div>`;
    log.innerHTML = html;
    log.scrollTop = log.scrollHeight;
  },

  msgHtml(m, i) {
    const esc = escapeHtmlApp;
    if (m.role === 'user') {
      return `<div class="hmsg hmsg--me">${m.quote ? `<blockquote class="hmsg__quote">${esc(m.quote)}</blockquote>` : ''}<p>${esc(m.text)}</p></div>`;
    }
    const pages = { dashboard: 'shell.nav.dashboard', transcribe: 'shell.nav.newMeeting', history: 'shell.nav.history', insights: 'shell.nav.insights', team: 'shell.nav.team' };
    const links = (m.links || []).filter(p => pages[p]).map(p =>
      `<a class="btn btn--subtle btn--sm helper-link" href="${p}.html">${esc(t(pages[p]))} →</a>`).join('');
    const actions = (m.actions || []).map((a, k) => {
      const state = a.done ? ' is-done' : '';
      const label = a.done ? this.doneLabel(a) : this.actionLabel(a);
      return `<button type="button" class="helper-action${state}" data-act="${i}:${k}" title="${esc(label)}" ${a.done || a.running ? 'disabled' : ''}>
        ${a.done ? ICONS.check : this.actionIcon(a.type)}<span>${esc(label)}</span></button>`;
    }).join('');
    const cites = (m.cites || []).map(c => MinitAIRefs.html(c.id, c.id, 'helper-cite')).join('');
    // exact transcript lines (copied by Java from the saved meeting, not written by the AI)
    const quotes = (m.quotes || []).map(q => `<a class="helper-quote" href="history.html?meeting=${encodeURIComponent(q.meetingId)}">
        <span class="helper-quote__text">“${esc(q.text)}”</span>
        <span class="helper-quote__meta">${q.speaker ? esc(q.speaker) + ' · ' : ''}${esc(q.meetingTitle)} · ${esc(t('ask.quoteLine', { id: q.meetingId, n: q.line }))}</span></a>`).join('');
    const how = m.method === 'ai' ? t('helper.how.ai', { model: m.model || 'ILMU AI' }) : t('helper.how.rules');
    return `<div class="hmsg hmsg--bot">
      ${m.fallbackMessage ? `<p class="hmsg__fallback">${ICONS.info}<span>${esc(t('helper.fallback'))}</span></p>` : ''}
      <p>${MinitAIRefs.linkify(esc(m.text))}</p>
      ${actions ? `<div class="helper-actions">${actions}</div>` : ''}
      ${links ? `<div class="helper-links">${links}</div>` : ''}
      ${quotes ? `<div class="helper-quotes"><span>${esc(t('helper.said'))}</span>${quotes}</div>` : ''}
      ${cites ? `<div class="helper-cites"><span>${esc(t('helper.sources'))}</span>${cites}</div>` : ''}
      <span class="hmsg__how">${esc(how)}</span></div>`;
  },

  actionIcon(type) {
    return { complete: ICONS.check, assign: ICONS.user, remind: ICONS.chat, share: ICONS.share, rename: ICONS.pencil,
      due: ICONS.calendar, move: ICONS.departments, reopen: ICONS.arrowRight, comment: ICONS.chat, plan: ICONS.calendar }[type] || ICONS.bolt;
  },

  actionLabel(a) {
    switch (a.type) {
      case 'complete': return t('helper.act.complete', { id: a.taskId, title: a.taskTitle });
      case 'assign': return a.person === MinitAI.username()
        ? t('helper.act.take', { id: a.taskId, title: a.taskTitle })
        : t('helper.act.assign', { id: a.taskId, name: a.personName });
      case 'remind': return t('helper.act.remind', { id: a.taskId, name: a.personName });
      case 'rename': return t('helper.act.rename', { id: a.taskId, before: a.before, value: a.value });
      case 'due': return t('helper.act.due', { id: a.taskId, before: MinitAI.fmtDate(a.before), value: MinitAI.fmtDate(a.value) });
      case 'move': return t('helper.act.move', { id: a.taskId, before: a.before, value: a.value });
      case 'reopen': return t('helper.act.reopen', { id: a.taskId, title: a.taskTitle });
      case 'comment': return t('helper.act.comment', { id: a.taskId, value: a.value });
      case 'plan': return t('helper.act.plan', { value: a.value, when: this.whenLabel(a.when) });
      default: return t('helper.act.share', { id: a.meetingId, title: a.meetingTitle });
    }
  },

  /* "2026-12-15 15:00" -> "Tue, 15 Dec 15:00" in the UI language. */
  whenLabel(when) {
    const [date, time] = String(when || '').split(' ');
    return MinitAI.fmtDate(date) + (time ? ' ' + time : '');
  },

  doneLabel(a) {
    return { complete: t('helper.done.complete', { id: a.taskId }), assign: t('helper.done.assign', { id: a.taskId, name: a.personName }),
      remind: t('helper.done.remind', { name: a.personName }), rename: t('helper.done.rename', { id: a.taskId }),
      due: t('helper.done.due', { id: a.taskId, value: MinitAI.fmtDate(a.value) }), move: t('helper.done.move', { id: a.taskId, value: a.value }),
      reopen: t('helper.done.reopen', { id: a.taskId }), comment: t('helper.done.comment', { id: a.taskId }),
      plan: t('helper.done.plan', { value: a.value }) }[a.type] || t('helper.done.share');
  },

  async onLogClick(e) {
    const ask = e.target.closest('[data-ask]');
    if (ask) { this.send(ask.dataset.ask); return; }
    const btn = e.target.closest('[data-act]');
    if (btn) {
      const [i, k] = btn.dataset.act.split(':').map(Number);
      await this.run(this.messages[i], this.messages[i].actions[k]);
    }
  },

  /* One click runs the action the button names; Java checks it again. */
  async run(msg, a) {
    if (a.type === 'share') {
      MinitAIShare.open(a.meetingId, a.meetingTitle);
      return;
    }
    a.running = true;
    this.renderLog();
    try {
      const res = await fetch(`${MinitAIDepts.API}/api/assistant/act`, {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ username: MinitAI.username(), type: a.type, taskId: a.taskId, person: a.person,
          value: a.value || '', when: a.when || '', lang: MinitAILang.lang }),
      });
      if (!res.ok) { await MinitAI.showApiError(res, t('helper.actFailed')); return; }
      a.done = true;
      this.remember();
      this.changed();
      if (a.type === 'complete') {
        showToast({ title: escapeHtmlApp(this.doneLabel(a)), message: '', type: 'success', timeout: 6000,
          action: { label: escapeHtmlApp(t('task.undo')), onClick: async () => {
            const undo = await fetch(`${MinitAIDepts.API}/api/tasks/toggle`, { method: 'POST', headers: { 'Content-Type': 'application/json' },
              body: JSON.stringify({ username: MinitAI.username(), taskId: a.taskId }) });
            if (!undo.ok) { await MinitAI.showApiError(undo, t('helper.actFailed')); return; }
            a.done = false;
            this.renderLog();
            this.changed();
          } } });
      }
    } finally {
      a.running = false;
      this.renderLog();
    }
  },

  /* Tell the page its data changed, so it reloads what it shows. */
  changed() {
    window.dispatchEvent(new CustomEvent('minitai:datachanged'));
  },

  async send(text) {
    const msg = String(text || '').trim();
    if (!msg || this.busy) return;
    const input = this.root.querySelector('#helperInput');
    const q = this.quote;
    this.quote = null;
    this.renderQuote();
    this.messages.push({ role: 'user', text: msg, ...(q ? { quote: q.text } : {}) });
    input.value = '';
    input.style.height = 'auto';
    this.busy = true;
    this.renderLog();
    try {
      const res = await fetch(`${MinitAIDepts.API}/api/assistant`, {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ username: MinitAI.username(), message: msg, page: this.page, lang: MinitAILang.lang,
          quote: q ? q.text : '', section: q ? q.section : '' }),
      });
      const data = await res.json();
      if (!res.ok) throw new Error(data.message || `HTTP ${res.status}`);
      this.messages.push(data);
    } catch (err) {
      this.messages.push({ role: 'assistant', text: t('helper.error', { err: err.message }), method: 'rules', links: [], actions: [] });
    } finally {
      this.busy = false;
      this.remember();
      this.renderText();
      this.renderLog();
      input.focus();
    }
  },

  async clear() {
    if (this.saved) {
      const res = await fetch(`${MinitAIDepts.API}/api/assistant?username=${encodeURIComponent(MinitAI.username())}`, { method: 'DELETE' });
      if (!res.ok) { await MinitAI.showApiError(res, t('helper.actFailed')); return; }
    }
    this.messages = [];
    this.remember();
    this.renderText();
    this.renderLog();
    this.root.querySelector('#helperInput').focus();
  },

  renderQuote() {
    const box = this.root.querySelector('#helperQuote');
    box.hidden = !this.quote;
    this.root.querySelector('#helperQuoteText').textContent = this.quote ? this.quote.text : '';
    this.root.querySelector('#helperInput').placeholder = t(this.quote ? 'helper.placeholderQuote' : 'helper.placeholder');
    if (!this.quote && typeof CSS !== 'undefined' && CSS.highlights) CSS.highlights.delete('lambtae');
  },

  /* "Ask Lambtae" next to text the person highlights on the page. */
  initSelection() {
    const bar = document.createElement('button');
    bar.type = 'button';
    bar.className = 'helper-selbar';
    bar.hidden = true;
    document.body.appendChild(bar);
    let range = null;
    const hide = () => { bar.hidden = true; };
    const show = () => {
      const sel = window.getSelection();
      const text = sel && !sel.isCollapsed ? sel.toString().trim() : '';
      const root = document.getElementById('pageRoot');
      if (!text || text.length < 2 || text.length > 600 || !root) return hide();
      const node = sel.anchorNode && (sel.anchorNode.nodeType === 1 ? sel.anchorNode : sel.anchorNode.parentElement);
      if (!node || !root.contains(node) || node.closest('input, textarea, [contenteditable="true"]')) return hide();
      range = sel.getRangeAt(0).cloneRange();
      const rect = range.getBoundingClientRect();
      bar.innerHTML = `${ICONS.sparkles}<span>${escapeHtmlApp(t('helper.ask', { name: this.NAME }))}</span>`;
      bar.hidden = false;
      const top = rect.top - bar.offsetHeight - 8;
      bar.style.top = `${Math.max(8, top < 8 ? rect.bottom + 8 : top)}px`;
      bar.style.left = `${Math.min(window.innerWidth - bar.offsetWidth - 8, Math.max(8, rect.left + rect.width / 2 - bar.offsetWidth / 2))}px`;
      bar._text = text;
      const holder = node.closest('section, article, .card, .task-card, .modal, li, tr');
      const heading = holder && holder.querySelector('h1, h2, h3, h4, .task-card__title, th');
      bar._section = heading ? heading.textContent.trim().slice(0, 80) : '';
    };
    document.addEventListener('mouseup', (e) => { if (e.target !== bar && !bar.contains(e.target)) setTimeout(show, 0); });
    document.addEventListener('keyup', (e) => { if (e.shiftKey || e.key === 'Shift') show(); });
    document.addEventListener('scroll', hide, true);
    document.addEventListener('mousedown', (e) => { if (e.target !== bar && !bar.contains(e.target)) hide(); });
    bar.addEventListener('click', async () => {
      hide();
      this.quote = { text: bar._text, section: bar._section };
      if (range && typeof Highlight !== 'undefined' && typeof CSS !== 'undefined' && CSS.highlights) {
        CSS.highlights.set('lambtae', new Highlight(range));
      }
      window.getSelection().removeAllRanges();
      await this.toggle(true);
      this.renderQuote();
      this.root.querySelector('#helperInput').focus();
    });
  },
};

function syncThemeToggle() {
  document.querySelectorAll('.theme-toggle:not(#helpTourBtn)').forEach((btn) => {
    const dark = MinitAITheme.theme === 'dark';
    btn.innerHTML = dark ? ICONS.sun : ICONS.moon;
    btn.title = dark ? t('shell.theme.light') : t('shell.theme.dark');
    btn.setAttribute('aria-label', btn.title);
    btn.setAttribute('aria-pressed', String(dark));
  });
}

window.addEventListener('minitai:themechange', () => syncThemeToggle());

/* ---------- Toasts ---------- */
function showToast({ title, message = '', stacktrace, type = 'error', timeout = 9000, action }) {
  let region = document.querySelector('.toast-region');
  if (!region) {
    region = document.createElement('div');
    region.className = 'toast-region';
    document.body.appendChild(region);
  }
  const toast = document.createElement('div');
  toast.className = `toast ${type === 'success' ? 'toast--success' : ''}`;
  toast.innerHTML = `
    <div class="toast__icon">${type === 'success' ? ICONS.check : ICONS.alert}</div>
    <div class="toast__content">
      <div class="toast__title">${title}</div>
      <div class="toast__message">${message}</div>
      ${stacktrace ? `<div class="toast__stack">${stacktrace}</div>` : ''}
      ${action ? `<button type="button" class="link-btn toast__action">${action.label}</button>` : ''}
    </div>
    <button class="toast__close" aria-label="Dismiss">${ICONS.x}</button>
  `;
  // leave with a short slide instead of vanishing
  const dismiss = () => {
    if (toast.classList.contains('is-leaving')) return;
    toast.classList.add('is-leaving');
    setTimeout(() => toast.remove(), 200);
  };
  toast.querySelector('.toast__close').addEventListener('click', dismiss);
  if (action) {
    toast.querySelector('.toast__action').addEventListener('click', () => { dismiss(); action.onClick(); });
  }
  if (timeout) {
    // a thin bar shows how long the toast stays
    toast.classList.add('toast--timed');
    toast.style.setProperty('--toast-ms', timeout + 'ms');
    setTimeout(dismiss, timeout);
  }
  region.appendChild(toast);
  return toast;
}

/**
 * Asks the Java backend to save a report .txt file and shows where it went.
 * kind: 'meeting' (needs meetingId) or 'summary'.
 */
async function exportReport(kind, meetingId) {
  try {
    const res = await fetch(`${MinitAIDepts.API}/api/reports/${kind}`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ username: MinitAI.username(), meetingId }),
    });
    if (!res.ok) { await MinitAI.showApiError(res, 'Report failed'); return; }
    const data = await res.json();
    showToast({
      title: t('report.saved.title'),
      message: t('report.saved.msg', { path: escapeHtmlApp(data.filePath) }),
      type: 'success',
      timeout: 7000,
    });
  } catch {
    showToast({ title: t('report.failed.title'), message: t('report.failed.msg') });
  }
}

/* ---------- Department rename modal ----------
 * Opens a dialog listing every department with its current display name;
 * the user edits one and saves — the backend syncs the new name onto every
 * related task (tasks.txt), and 'minitai:deptschange' re-renders open pages. */
function openDepartmentRenameModal() {
  // one modal at a time
  const existing = document.getElementById('deptRenameModal');
  if (existing) { existing.remove(); }

  const depts = MinitAIDepts.list();
  const overlay = document.createElement('div');
  overlay.className = 'modal-overlay';
  overlay.id = 'deptRenameModal';
  overlay.innerHTML = `
    <div class="modal" role="dialog" aria-modal="true" aria-labelledby="deptRenameTitle">
      <h2 class="modal__title" id="deptRenameTitle">${t('dept.rename.title')}</h2>
      <div class="modal__rows">
        ${depts.map(d => `
          <div class="modal__row modal__row--dept" data-key="${escapeAttr(d.routingKey)}">
            <span class="modal__row-key" title="${escapeAttr(t('dept.rename.keyHint'))}">${escapeHtmlApp(d.routingKey)}</span>
            <input class="input modal__row-input" data-key="${escapeAttr(d.routingKey)}"
              value="${escapeAttr(d.name)}" maxlength="30" aria-label="${escapeAttr(t('dept.nameOf', { name: d.name }))}"
              placeholder="${escapeAttr(d.routingKey)}" />
            <button type="button" class="icon-btn icon-btn--delete" data-remove="${escapeAttr(d.routingKey)}"
              title="${escapeAttr(t('dept.remove', { name: d.name }))}" aria-label="${escapeAttr(t('dept.remove', { name: d.name }))}" ${depts.length <= 1 ? 'disabled' : ''}>${ICONS.trash}</button>
          </div>`).join('')}
      </div>
      <form class="modal__add" id="deptAddForm">
        <label class="task-row__label" for="deptAddInput">${t('dept.add.label')}</label>
        <div class="modal__add-row">
          <input class="input" id="deptAddInput" maxlength="30" placeholder="${escapeAttr(t('dept.add.ph'))}" />
          <button type="submit" class="btn btn--subtle">${ICONS.plus}<span>${t('dept.add.btn')}</span></button>
        </div>
      </form>
      <div class="modal__error" id="deptRenameError" hidden></div>
      <div class="modal__actions">
        <button type="button" class="btn btn--subtle" id="deptRenameCancel">${t('dept.rename.cancel')}</button>
        <button type="button" class="btn btn--primary" id="deptRenameSave">${t('dept.rename.save')}</button>
      </div>
    </div>`;
  document.body.appendChild(overlay);

  const close = () => overlay.remove();
  overlay.addEventListener('click', (e) => { if (e.target === overlay) close(); });
  overlay.querySelector('#deptRenameCancel').addEventListener('click', close);
  overlay.addEventListener('keydown', (e) => { if (e.key === 'Escape') close(); });

  // add / remove happen at once (Java checks the rules); then the list reopens fresh
  const changed = async (result, toastKey) => {
    const errBox = overlay.querySelector('#deptRenameError');
    if (!result.ok) { errBox.textContent = result.message; errBox.hidden = false; return; }
    showToast({ title: t(toastKey, { name: result.name || '' }), message: '', type: 'success', timeout: 4000 });
    await MinitAIDepts.load();
    openDepartmentRenameModal();
  };
  overlay.querySelector('#deptAddForm').addEventListener('submit', async (e) => {
    e.preventDefault();
    const name = overlay.querySelector('#deptAddInput').value.trim();
    if (!name) { overlay.querySelector('#deptAddInput').focus(); return; }
    await changed(await MinitAIDepts.change('add', { name }), 'dept.add.done');
  });
  overlay.querySelectorAll('[data-remove]').forEach(btn => btn.addEventListener('click', async () => {
    const d = depts.find(x => x.routingKey === btn.dataset.remove);
    if (!window.confirm(t('dept.remove.confirm', { name: d ? d.name : btn.dataset.remove }))) return;
    await changed(await MinitAIDepts.change('remove', { routingKey: btn.dataset.remove }), 'dept.remove.done');
  }));

  overlay.querySelector('#deptRenameSave').addEventListener('click', async () => {
    const saveBtn = overlay.querySelector('#deptRenameSave');
    const errBox = overlay.querySelector('#deptRenameError');
    errBox.hidden = true;
    saveBtn.disabled = true;

    // Collect only genuinely changed fields.
    const edits = [];
    overlay.querySelectorAll('.modal__row-input').forEach(input => {
      const key = input.getAttribute('data-key');
      const val = input.value.trim();
      const original = depts.find(d => d.routingKey === key);
      if (original && val && val !== original.name) edits.push({ key, val });
    });

    if (!edits.length) {
      errBox.textContent = t('dept.rename.noChange');
      errBox.hidden = false;
      saveBtn.disabled = false;
      return;
    }

    let failure = null;
    for (const edit of edits) {
      const result = await MinitAIDepts.rename(edit.key, edit.val);
      if (!result.ok) { failure = result.message; break; }
    }

    if (failure) {
      errBox.textContent = failure;
      errBox.hidden = false;
      saveBtn.disabled = false;
      MinitAIDepts.refresh();
      return;
    }

    MinitAIDepts.refresh();
    showToast({
      title: t('dept.rename.toast.title'),
      message: t('dept.rename.toast.msg', { n: edits.length }),
      type: 'success',
      timeout: 4500,
    });
    close();
  });

  const first = overlay.querySelector('.modal__row-input');
  if (first) first.focus();
}

/* Small shared escaping helpers for the modal markup. */
function escapeHtmlApp(s) {
  return String(s ?? '').replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;');
}
function escapeAttr(s) {
  return escapeHtmlApp(s).replace(/"/g, '&quot;');
}

/* ---------- Motion ----------
 * Entry animations (sections and list rows rising in) only run while the page
 * is first loading. After that, <html> gets .is-settled so re-rendering a list
 * (ticking a task, switching a tab) does not replay them. */
window.addEventListener('load', () => {
  setTimeout(() => document.documentElement.classList.add('is-settled'), 1400);
});
