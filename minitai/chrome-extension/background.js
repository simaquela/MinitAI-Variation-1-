/* MinitAI Meeting Companion — background service worker (Manifest V3) */

const CAPTION_HOSTS = ['meet.google.com', 'teams.microsoft.com'];

// Open the side panel when the extension toolbar icon is clicked.
chrome.sidePanel
  .setPanelBehavior({ openPanelOnActionClick: true })
  .catch((err) => console.error('MinitAI: failed to set panel behavior', err));

// Also open the panel automatically when the user navigates to a meeting host.
chrome.tabs.onUpdated.addListener((tabId, changeInfo, tab) => {
  if (changeInfo.status !== 'complete' || !tab.url) return;
  const host = safeHost(tab.url);
  if (host && CAPTION_HOSTS.includes(host)) {
    chrome.sidePanel.setOptions({
      tabId,
      path: 'sidepanel.html',
      enabled: true,
    });
  }
});

function safeHost(url) {
  try {
    return new URL(url).hostname;
  } catch {
    return null;
  }
}

// Relay caption updates and status reports from content scripts to the side panel.
chrome.runtime.onMessage.addListener((message, _sender, sendResponse) => {
  if (message?.type === 'CAPTIONS_UPDATED') {
    chrome.runtime.sendMessage({
      type: 'CAPTIONS_UPDATED_RELAY',
      text: message.text,
      source: message.source,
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
  if (message?.type === 'WEB_SESSION') {
    // The website (localhost tab) signed in or out — mirror the session into
    // the side panel so both surfaces share the same core user data. Newest
    // wins: a legacy website session (at = 0, stored before this sync
    // existed) must never overwrite a real extension login, and a genuine
    // website sign-in/out (real timestamp) always supersedes it.
    chrome.storage.local.get('minitai.extensionUser').then((store) => {
      const existing = store['minitai.extensionUser'];
      const at = typeof message.at === 'number' ? message.at : 0;
      if (existing && typeof existing.at === 'number' && existing.at > at) return; // older — ignore
      return chrome.storage.local.set({
        'minitai.extensionUser': { at, user: message.user || null },
      }).then(() => {
        chrome.runtime.sendMessage({
          type: 'WEB_SESSION_RELAY',
          user: message.user || null,
          at,
        }).catch(() => { /* panel closed — storage entry covers the next open */ });
      });
    }).catch(() => {});
  }
  sendResponse({ ok: true });
  return false;
});
