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
  sendResponse({ ok: true });
  return false;
});
