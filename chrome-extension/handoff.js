/* MinitAI — localhost handoff bridge (content script).
 * Runs on http://localhost pages (any port) that answer /api/status as MinitAI. The side panel (chrome-extension://
 * origin) cannot write the page's localStorage, so everything the panel
 * stages in chrome.storage.local is relayed into the page through
 * window.postMessage:
 *   - TRANSCRIPT_HANDOFF on /transcribe.html?fromExtension=1: the captured
 *     transcript REPLACES the demo sample text in the box (it used to append,
 *     which mixed the meeting into the sample content), together with the
 *     meeting title, participants and an openReview flag that sends the page
 *     straight to the review flow.
 *   - EXTENSION_USER_SESSION on every page: the extension login/logout, so
 *     signing in on the panel signs the website in with the same core user
 *     data (username, full name, role).
 * Messages are posted only after the page fully loaded — posting earlier
 * (document_start) raced the page's own script registration and the message
 * was silently dropped on some loads.
 */
(async () => {
  if (location.hostname !== 'localhost' || window.__minitaiHandoffLoaded) return;
  window.__minitaiHandoffLoaded = true;

  // Lets the New meeting page say "extension connected (vX)" instead of
  // showing the install steps. Only a version number is shared.
  try {
    document.documentElement.dataset.minitaiExt = chrome.runtime.getManifest().version;
  } catch { /* extension reloaded: the page just shows the install steps */ }

  // MinitAI may run on any port (config.txt). Only act on a page whose server
  // says it is MinitAI, and tell the side panel where that server is.
  try {
    const status = await (await fetch('/api/status', { cache: 'no-store' })).json();
    if (status?.app !== 'MinitAI') return;
  } catch { return; }
  chrome.storage.local.set({ 'minitai.apiBase': location.origin }).catch(() => {});


  const HANDOFF_KEY = 'minitai.extensionHandoff';
  const USER_KEY = 'minitai.extensionUser';
  const BROADCAST_KEY = 'minitai.userBroadcast';

  // Resolve when the page (including its inline scripts and their message
  // listeners) has fully loaded, so no postMessage is ever dropped.
  function whenPageReady(fn) {
    if (document.readyState === 'complete') fn();
    else window.addEventListener('load', () => fn(), { once: true });
  }

  // Relay the extension's login session to the page. The page adopts it only
  // when it is newer than the website's own last sign-in/out.
  whenPageReady(() => {
    chrome.storage.local.get(USER_KEY).then((store) => {
      const wrapped = store[USER_KEY];
      if (!wrapped) return;
      if (Date.now() - (wrapped.at || 0) > 7 * 24 * 60 * 60 * 1000) return; // stale
      window.postMessage({
        source: 'minitai-extension',
        type: 'EXTENSION_USER_SESSION',
        user: wrapped.user,
        at: wrapped.at,
        preserveDrafts: wrapped.preserveDrafts,
      }, location.origin);
    }).catch(() => {});
  });

  // Relay commit notifications from the panel to an open dashboard tab.
  // This is a listener, not a dispatch — safe to register immediately.
  chrome.runtime.onMessage.addListener((message, _sender, _sendResponse) => {
    if (message?.type === 'EXTENSION_COMMITTED') {
      window.postMessage({
        source: 'minitai-extension',
        type: 'EXTENSION_COMMITTED',
        owner: message.owner,
        workspace: message.workspace,
        committedTasks: message.committedTasks,
        meetingId: message.meetingId,
      }, location.origin);
    }
  });

  // Report website-side sign-in / sign-out to the extension so the panel
  // mirrors the same core user session. Sessions created before this sync
  // existed have no broadcast entry — they are reported with timestamp 0 so
  // the extension still picks the user up, without ever overriding a newer
  // extension-side login.
  let lastBroadcast = -1;
  function reportSession() {
    let user = null;
    let at = 0;
    let preserveDrafts = false;
    try {
      const entry = JSON.parse(localStorage.getItem(BROADCAST_KEY) || 'null');
      if (entry && typeof entry.at === 'number') {
        user = entry.user || null;
        at = entry.at;
        preserveDrafts = Boolean(entry.preserveDrafts);
      } else {
        user = JSON.parse(localStorage.getItem('minitai.user') || 'null'); // legacy session
        at = 0;
      }
    } catch { /* corrupted entry — ignore */ }
    if (at === lastBroadcast) return; // unchanged
    lastBroadcast = at;
    chrome.runtime.sendMessage({ type: 'WEB_SESSION', user, at, preserveDrafts })
      .catch(() => { /* service worker asleep — next panel open reads storage */ });
  }
  reportSession();
  window.addEventListener('storage', (e) => {
    if (e.key === BROADCAST_KEY || e.key === 'minitai.user') reportSession();
  });

  function signedIn() {
    try { return JSON.parse(localStorage.getItem('minitai.user') || 'null'); }
    catch { return null; }
  }

  window.addEventListener('message', async event => {
    if (event.source !== window || event.origin !== location.origin) return;
    const message = event.data;
    if (!['MINITAI_HANDOFF_RECEIVED', 'MINITAI_DRAFT_DONE'].includes(message?.type)) return;
    if (signedIn()?.username !== message.owner || typeof message.workspace !== 'string') return;
    const draftKey = 'minitai.panelDraft.' + encodeURIComponent(message.owner) + ':' + encodeURIComponent(message.workspace);
    const store = await chrome.storage.local.get([HANDOFF_KEY, draftKey]);
    if (store[HANDOFF_KEY]?.id === message.id && store[HANDOFF_KEY].owner === message.owner) {
      await chrome.storage.local.remove(HANDOFF_KEY);
    }
    if (message.type === 'MINITAI_DRAFT_DONE' && store[draftKey]?.id === message.id) {
      await chrome.storage.local.remove(draftKey);
    }
  });

  const params = new URLSearchParams(location.search);
  // Start on the public page so the existing session relay can sign the website
  // in before a protected page checks its session.
  const launchPage = new Map([
    ['capture', '/transcribe.html'],
    ['board', '/board.html'],
    ['dashboard', '/dashboard.html'],
  ]).get(params.get('companion'));
  if (launchPage && location.pathname === '/index.html') {
    whenPageReady(async () => {
      const store = await chrome.storage.local.get([USER_KEY, HANDOFF_KEY]).catch(() => ({}));
      const user = signedIn();
      const owner = store[USER_KEY]?.user;
      if (!user?.sessionToken || user.username !== owner?.username) return;

      const target = new URL(launchPage, location.origin);
      if (launchPage === '/transcribe.html') {
        const id = params.get('fromExtension');
        const handoff = store[HANDOFF_KEY];
        if (!id || handoff?.id !== id || handoff.owner !== user.username
            || Date.now() - handoff.at >= 10 * 60 * 1000) return;
        target.searchParams.set('fromExtension', id);
      } else if (params.has('workspace')) {
        target.searchParams.set('workspace', params.get('workspace'));
      }
      location.replace(target.href);
    });
    return;
  }
  if (!params.get('fromExtension')) return;

  whenPageReady(() => {
    chrome.storage.local.get(HANDOFF_KEY).then((store) => {
      const handoff = store[HANDOFF_KEY];
      const user = signedIn();
      if (!handoff?.transcript || handoff.id !== params.get('fromExtension')
          || handoff.owner !== user?.username || !user?.sessionToken) return;
      // Only recent handoffs apply (older than 10 minutes are stale).
      if (Date.now() - (handoff.at || 0) > 10 * 60 * 1000) return;
      window.postMessage({
        source: 'minitai-extension',
        type: 'TRANSCRIPT_HANDOFF',
        id: handoff.id,
        owner: handoff.owner,
        workspace: handoff.workspace,
        transcript: handoff.transcript,
        participants: handoff.participants,
        title: handoff.title,
        openReview: !!handoff.openReview,
      }, location.origin);
    }).catch(() => {});
  });
})();
