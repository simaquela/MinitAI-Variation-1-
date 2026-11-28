/* ============================================================
   MinitAI — shared app shell, state, and screen interactions
   ============================================================ */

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
};

/* ---------- Session state (persisted across screens) ---------- */
const MinitAI = {
  user: JSON.parse(localStorage.getItem('minitai.user') || 'null'),

  login(user) {
    this.user = user;
    localStorage.setItem('minitai.user', JSON.stringify(user));
  },
  logout() {
    localStorage.removeItem('minitai.user');
    window.location.href = 'index.html';
  },
};

/* ---------- App shell ---------- */
function renderShell(activeId, { userName, role } = {}) {
  const user = MinitAI.user || { name: userName || 'Aisyah Rahman', role: role || 'Meeting Host / Manager' };
  const initials = user.name.split(' ').map(p => p[0]).slice(0, 2).join('').toUpperCase();
  const railLink = (id, icon, label, href, extra = '') => `
    <a class="rail__link ${activeId === id ? 'is-active' : ''}" href="${href}" title="${label}" aria-label="${label}" ${extra}>
      ${ICONS[icon]}
    </a>`;

  document.body.insertAdjacentHTML('afterbegin', `
    <div class="app">
      <header class="topbar">
        <div class="topbar__search">
          ${ICONS.search}
          <input type="search" id="globalSearch" placeholder="Search tasks, meetings, departments…" />
        </div>
        <div class="topbar__spacer"></div>
        <div class="topbar__right">
          <span class="workspace-badge">${ICONS.workspace} YTL / UM Hackathon Workspace</span>
          <span class="status-pill"><span class="status-pill__dot"></span> ILMU AI Connected</span>
          <div class="user-chip">
            <div class="user-chip__avatar">${initials}</div>
            <div class="user-chip__meta">
              <span class="user-chip__name">${user.name}</span>
              <span class="user-chip__role">${user.role === 'Department Lead' ? 'Dept Lead' : 'Host / Manager'}</span>
            </div>
          </div>
        </div>
      </header>
      <div class="app__body">
        <nav class="rail">
          <div class="rail__logo">M</div>
          <div class="rail__nav">
            ${railLink('dashboard', 'dashboard', 'Dashboard', 'dashboard.html')}
            ${railLink('transcribe', 'mic', 'New Meeting (AI Transcribe)', 'transcribe.html')}
            ${railLink('departments', 'departments', 'Departments', 'dashboard.html#board')}
            ${railLink('history', 'history', 'Meeting History', 'history.html')}
          </div>
          <a class="rail__link rail__link--danger" href="#" onclick="MinitAI.logout(); return false;" title="User Profile / Logout" aria-label="User Profile / Logout">
            ${ICONS.user}
          </a>
        </nav>
        <main class="page" id="pageRoot"></main>
      </div>
    </div>
  `);

  // Move pre-rendered page content into the shell's <main>.
  const pageRoot = document.getElementById('pageRoot');
  for (const el of Array.from(document.body.children).slice(1)) {
    if (el.tagName === 'SCRIPT' || el.tagName === 'LINK' || el.tagName === 'STYLE') continue;
    if (el.classList?.contains('toast-region')) continue;
    pageRoot.appendChild(el);
  }
}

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

/* ---------- Demo backend exception ---------- */
const CAPACITY_DEMO_EXCEPTION = {
  title: 'DepartmentCapacityExceededException',
  message: 'Marketing department is full (max 5 tasks). Task rejected — assign to another department or complete existing tasks first.',
  stacktrace: 'com.minitai.task.DepartmentCapacityExceededException: Marketing department is full (max 5 tasks)&nbsp;&nbsp;at com.minitai.task.TaskService.commit(TaskService.java:87)',
};
