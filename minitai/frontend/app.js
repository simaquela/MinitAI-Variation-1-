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

  toggle() {
    this.setTheme(this.theme === 'dark' ? 'light' : 'dark');
  },
};
MinitAITheme.apply();

/* ---------- Live departments (renameable) ----------
 * Departments come from the Java backend so user-renamed labels are
 * used everywhere. Cached with a 30s TTL; pages re-render on the
 * 'minitai:deptschange' event. Falls back to the canonical four when
 * the server is unreachable. */
const MinitAIDepts = {
  API: 'http://localhost:8090',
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

  /** Force-drop the cache so the next list() refetches. */
  invalidate() {
    this.cache = null;
    this.fetchedAt = 0;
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
    }).catch(() => ({ ok: false, message: 'Could not reach the Java server on localhost:8090.' }));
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
  moon: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round"><path d="M21 12.8A9 9 0 1 1 11.2 3a7 7 0 0 0 9.8 9.8z"/></svg>',
  pencil: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round"><path d="M17 3a2.8 2.8 0 1 1 4 4L7.5 20.5 2 22l1.5-5.5z"/></svg>',
};

/* ---------- Session state (persisted across screens) ----------
 * The session is also mirrored into localStorage as a broadcast for the
 * Chrome extension: its handoff.js content script reads
 * 'minitai.userBroadcast' on page load (and the panel reads it on open) so
 * signing in or out on the website keeps the extension's login in step,
 * and vice versa — the extension login posts its session through the same
 * channel ('minitai.extensionUser' in chrome.storage.local). */const MinitAI = {
  user: JSON.parse(localStorage.getItem('minitai.user') || 'null'),
  // Timestamp of the last sign-in/out on the website; sessions stored before
  // this extension sync existed have no broadcast entry and count as 0, so
  // any extension login (always newer) supersedes them.
  lastSessionAt: 0,

  /** Username of the signed-in account (sent with every protected API call). */
  username() {
    return this.user && this.user.username ? this.user.username : null;
  },

  /** Only a Meeting Host / Manager may create meetings, delete tasks or rename departments. */
  canManage() {
    return !!this.user && String(this.user.role || '').startsWith('Meeting Host');
  },

  /** Guests (read-only sample data) cannot change task status. */
  canEdit() {
    return !!this.user && !this.isGuest();
  },

  /** True for "Login as guest" (built-in sample data from demo/*.txt). */
  isGuest() {
    return !!this.user && this.user.role === 'Guest';
  },

  /** Internal pages need a real backend login; otherwise go to the login page. */
  requireLogin() {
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
      title: err.exception || fallbackTitle || 'Request failed',
      message: err.message || `HTTP ${res.status}`,
    });
    return err;
  },

  login(user) {
    this.user = user;
    this.lastSessionAt = Date.now();
    localStorage.setItem('minitai.user', JSON.stringify(user));
    localStorage.setItem('minitai.userBroadcast', JSON.stringify({ at: this.lastSessionAt, user }));
  },
  logout() {
    this.user = null;
    this.lastSessionAt = Date.now();
    localStorage.removeItem('minitai.user');
    // Broadcast the sign-out too — the extension mirrors it, and the
    // userBroadcast timestamp proves the website acted last.
    localStorage.setItem('minitai.userBroadcast', JSON.stringify({ at: this.lastSessionAt, user: null }));
    window.location.href = 'index.html';
  },
};
MinitAIDepts.refresh(); // needs MinitAI.username() for guest sample data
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
  if (!msg.user) return;
  MinitAI.login(msg.user);
  location.reload(); // re-render the shell/topbar with the signed-in user
});

/* ---------- App shell ---------- */
function renderShell(activeId) {
  if (!MinitAI.requireLogin()) return;
  const user = MinitAI.user;
  const initials = user.name.split(' ').map(p => p[0]).slice(0, 2).join('').toUpperCase();
  const shellT = (key, fallback) => (typeof t === 'function' ? t(key) : fallback);
  const railLink = (id, icon, labelKey, fallback, href, extra = '') => {
    const label = shellT(labelKey, fallback);
    return `
    <a class="rail__link ${activeId === id ? 'is-active' : ''}" href="${href}" title="${label}" aria-label="${label}" ${extra}>
      ${ICONS[icon]}
    </a>`;
  };

  document.body.insertAdjacentHTML('afterbegin', `
    <div class="app">
      <header class="topbar">
        <div class="topbar__search">
          ${ICONS.search}
          <input type="search" id="globalSearch" data-i18n-placeholder="shell.search" placeholder="Search tasks, meetings, departments…" />
        </div>
        <div class="topbar__spacer"></div>
        <div class="topbar__right">
          <span class="workspace-badge">${ICONS.workspace} <span data-i18n="shell.workspace">YTL / UM Hackathon Workspace</span></span>
          <span class="status-pill" id="aiStatusPill" title="ILMU AI status"><span class="status-pill__dot"></span> <span id="aiStatusText">ILMU AI…</span></span>
          <button type="button" class="theme-toggle" id="themeToggleBtn" title="Theme" aria-label="Toggle dark mode" onclick="MinitAITheme.toggle()">${ICONS.moon}</button>
          <div class="lang-switch" role="group" data-i18n-title="shell.lang.aria" title="Interface language">
            <button type="button" class="lang-switch__btn" data-lang-btn="en" onclick="MinitAILang.setLang('en')">EN</button>
            <button type="button" class="lang-switch__btn" data-lang-btn="ms" onclick="MinitAILang.setLang('ms')">BM</button>
          </div>
          <div class="user-chip">
            <div class="user-chip__avatar">${initials}</div>
            <div class="user-chip__meta">
              <span class="user-chip__name">${user.name}</span>
              <span class="user-chip__role" data-i18n="${user.role === 'Guest' ? 'shell.role.guest' : user.role === 'Department Lead' ? 'shell.role.lead' : 'shell.role.host'}">${user.role === 'Guest' ? 'Guest (read-only)' : user.role === 'Department Lead' ? 'Dept Lead' : 'Host / Manager'}</span>
            </div>
          </div>
        </div>
      </header>
      <div class="app__body">
        <nav class="rail">
          <div class="rail__logo">M</div>
          <div class="rail__nav">
            ${railLink('dashboard', 'dashboard', 'shell.nav.dashboard', 'Dashboard', 'dashboard.html')}
            ${railLink('transcribe', 'mic', 'shell.nav.transcribe', 'New Meeting (AI Transcribe)', 'transcribe.html')}
            ${railLink('departments', 'departments', 'shell.nav.departments', 'Departments', 'dashboard.html#board')}
            ${railLink('history', 'history', 'shell.nav.history', 'Meeting History', 'history.html')}
          </div>
          <a class="rail__link rail__link--danger" href="#" onclick="MinitAI.logout(); return false;" data-i18n-title="shell.nav.logout" title="Log Out" aria-label="Log Out">
            ${ICONS.user}
          </a>
        </nav>
        <main class="page" id="pageRoot"></main>
      </div>
    </div>
  `);

  // Highlight the active EN/BM toggle for the current language.
  document.querySelectorAll('[data-lang-btn]').forEach((btn) => {
    btn.classList.toggle('is-active', btn.getAttribute('data-lang-btn') === MinitAILang.lang);
  });

  // Keep the topbar theme toggle's icon/title in step with the active theme.
  syncThemeToggle();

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
  const pageRoot = document.getElementById('pageRoot');
  for (const el of Array.from(document.body.children).slice(1)) {
    if (el.tagName === 'SCRIPT' || el.tagName === 'LINK' || el.tagName === 'STYLE') continue;
    if (el.classList?.contains('toast-region')) continue;
    pageRoot.appendChild(el);
  }

  // Guest mode: make it obvious that the board shows built-in SAMPLE data (demo/*.txt).
  if (MinitAI.isGuest()) {
    pageRoot.insertAdjacentHTML('afterbegin', `<div class="guest-banner">${ICONS.info} <span>${t('guest.banner')}</span>
      <a href="#" onclick="MinitAI.logout(); return false;">${t('guest.banner.login')}</a></div>`);
  }
}

/** Keeps every .theme-toggle button's icon/title aligned with the theme. */
function syncThemeToggle() {
  document.querySelectorAll('.theme-toggle').forEach((btn) => {
    const dark = MinitAITheme.theme === 'dark';
    btn.innerHTML = dark ? ICONS.sun : ICONS.moon;
    btn.title = dark ? t('shell.theme.light') : t('shell.theme.dark');
    btn.setAttribute('aria-label', btn.title);
    btn.setAttribute('aria-pressed', String(dark));
  });
}

window.addEventListener('minitai:themechange', () => syncThemeToggle());

/* ---------- Toasts ---------- */
function showToast({ title, message, stacktrace, type = 'error', timeout = 9000 }) {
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
    </div>
    <button class="toast__close" aria-label="Dismiss">${ICONS.x}</button>
  `;
  toast.querySelector('.toast__close').addEventListener('click', () => toast.remove());
  region.appendChild(toast);
  if (timeout) setTimeout(() => toast.remove(), timeout);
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
      <p class="modal__sub">${t('dept.rename.sub')}</p>
      <div class="modal__rows">
        ${depts.map(d => `
          <div class="modal__row" data-key="${escapeAttr(d.routingKey)}">
            <span class="modal__row-key" title="${escapeAttr(t('dept.rename.keyHint'))}">${escapeHtmlApp(d.routingKey)}</span>
            <input class="input modal__row-input" data-key="${escapeAttr(d.routingKey)}"
              value="${escapeAttr(d.name)}" maxlength="30"
              placeholder="${escapeAttr(d.routingKey)}" />
          </div>`).join('')}
      </div>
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
