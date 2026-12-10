/* MinitAI Meeting Companion — background service worker (Manifest V3) */

const CAPTION_HOSTS = ['meet.google.com', 'teams.microsoft.com', 'teams.live.com', 'teams.cloud.microsoft'];
const isMeetingHost = (host) => !!host && (CAPTION_HOSTS.includes(host) || host === 'zoom.us' || host.endsWith('.zoom.us')
  || host === 'zoom.com' || host.endsWith('.zoom.com'));

// Open the side panel when the extension toolbar icon is clicked.
chrome.sidePanel
  .setPanelBehavior({ openPanelOnActionClick: true })
  .catch((err) => console.error('MinitAI: failed to set panel behavior', err));

// Also open the panel automatically when the user navigates to a meeting host.
chrome.tabs.onUpdated.addListener((tabId, changeInfo, tab) => {
  if (changeInfo.status !== 'complete' || !tab.url) return;
  const host = safeHost(tab.url);
  if (isMeetingHost(host)) {
    chrome.sidePanel.setOptions({
      tabId,
      path: 'sidepanel.html',
      enabled: true,
    });
    resumeCaptionSync(tabId);
  }
});

// Caption sync was on for this tab and the meeting page reloaded: the reader was
// lost with the old page, so attach it again (in every frame) and switch it on.
async function resumeCaptionSync(tabId) {
  try {
    const { 'minitai.syncTab': syncTab } = await chrome.storage.session.get('minitai.syncTab');
    if (syncTab !== tabId) return;
    await chrome.scripting.executeScript({ target: { tabId, allFrames: true }, files: ['content.js'] });
    await chrome.tabs.sendMessage(tabId, { type: 'TOGGLE_SYNC', enabled: true });
  } catch { /* tab closed or not reachable: the panel's toggle still works */ }
}

function safeHost(url) {
  try {
    return new URL(url).hostname;
  } catch {
    return null;
  }
}

// Relay caption updates and status reports from content scripts to the side panel.
chrome.runtime.onMessage.addListener((message, _sender, sendResponse) => {
  if (message?.type === 'CAPTION_LINE') {
    // One finished caption line { who, text } from the meeting tab.
    chrome.runtime.sendMessage({
      type: 'CAPTION_LINE_RELAY',
      who: message.who || '',
      text: message.text,
      platform: message.platform,
    }).catch(() => {
      // Side panel not open yet — nothing to relay to.
    });
  }
  if (message?.type === 'CAPTIONS_STATUS') {
    chrome.runtime.sendMessage({
      type: 'CAPTIONS_STATUS_RELAY',
      status: message.status,
      detail: message.detail,
      platform: message.platform,
      captionsOn: message.captionsOn,
    }).catch(() => {});
  }
  let fromLocalhost = false;
  try { fromLocalhost = new URL(_sender.url).hostname === 'localhost'; } catch { /* no sender URL */ }
  if (message?.type === 'WEB_SESSION' && fromLocalhost) {
    // The website (localhost tab) signed in or out — mirror the session into
    // the side panel so both surfaces share the same core user data. Newest
    // wins: a legacy website session (at = 0, stored before this sync
    // existed) must never overwrite a real extension login, and a genuine
    // website sign-in/out (real timestamp) always supersedes it.
    chrome.storage.local.get(null).then(async (store) => {
      const existing = store['minitai.extensionUser'];
      const at = typeof message.at === 'number' ? message.at : 0;
      if (existing && typeof existing.at === 'number' && existing.at > at) return; // older — ignore
      const oldOwner = existing?.user?.username;
      if (!message.preserveDrafts && oldOwner && oldOwner !== message.user?.username) {
        const prefix = 'minitai.panelDraft.' + encodeURIComponent(oldOwner) + ':';
        const keys = Object.keys(store).filter(key => key.startsWith(prefix));
        if (store['minitai.extensionHandoff']?.owner === oldOwner) keys.push('minitai.extensionHandoff');
        if (store['minitai.panelUser']?.username === oldOwner) keys.push('minitai.panelUser');
        if (keys.length) await chrome.storage.local.remove(keys);
      }
      return chrome.storage.local.set({
        'minitai.extensionUser': { at, user: message.user || null, preserveDrafts: Boolean(message.preserveDrafts) },
      }).then(() => {
        chrome.runtime.sendMessage({
          type: 'WEB_SESSION_RELAY',
          user: message.user || null,
          at,
          preserveDrafts: Boolean(message.preserveDrafts),
        }).catch(() => { /* panel closed — storage entry covers the next open */ });
      });
    }).catch(() => {});
  }
  sendResponse({ ok: true });
  return false;
});
