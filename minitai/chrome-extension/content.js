/* MinitAI Meeting Companion — content script
 * Passively reads captions already rendered in the meeting tab (Google Meet,
 * Teams Web, Zoom Web) and streams them to the side panel when "Sync Live
 * Captions" is toggled on. It NEVER clicks the meeting app's own caption
 * button or opens its settings — if captions are off, sync simply idles and
 * the panel's mic capture works regardless.
 */

(() => {
  if (window.__minitaiContentLoaded) return;
  window.__minitaiContentLoaded = true;

  const MEET_SELECTORS = [
    // Google Meet caption lines — known class names across builds.
    '.a8cCxd',
    '.iTTsbe .a8cCxd',
    '.iTTsbe',
    '.KMdsef',
    // Caption region matched by aria-label across locales (Captions/Sarikata/
    // Terjemahan). Its textContent covers all rendered lines regardless of
    // per-line class changes between Meet builds.
    'div[role="region"][aria-label*="caption" i]',
    'div[aria-label*="sarikata" i]',
    'div[aria-label*="terjemahan" i]',
    // Teams + Zoom captions.
    'div[data-tid="closed-captions"]',
    'div[data-tid="captions-display"]',
    '[aria-label*="captions" i][role="region"]',
  ];

  // UI chrome that must never be treated as spoken text. Meet renders an
  // "arrow_downwardJump to bottom" chip near captions when the transcript
  // scrolls — without this filter it ends up in the meeting minutes.
  const UI_TEXT_FILTER = /^[\s_]*(arrow_downwardjump to bottom|jump to bottom|arrow_downward|show fewer replies|show more replies)[\s_]*$/i;

  function detectPlatform() {
    const host = location.hostname;
    if (host === 'meet.google.com') return 'Google Meet';
    if (host === 'teams.microsoft.com' || host === 'teams.live.com') return 'Microsoft Teams (Web)';
    if (host.endsWith('zoom.us')) return 'Zoom (Web)';
    return null;
  }

  function cleanLine(line) {
    const cleaned = line.replace(/\s+/g, ' ').trim();
    if (!cleaned) return '';
    // Strip a leading UI glyph word left over from icon adjacency.
    return cleaned.replace(/^arrow_downward\s*/i, '').trim();
  }

  function isUiText(line) {
    return UI_TEXT_FILTER.test(line);
  }

  function scrapeCaptions() {
    let text = '';
    for (const selector of MEET_SELECTORS) {
      try {
        const nodes = document.querySelectorAll(selector);
        if (nodes.length) {
          const lines = Array.from(nodes)
            .map(n => cleanLine(n.textContent))
            .filter(l => l && !isUiText(l));
          if (lines.length) {
            text = lines.join(' ');
            break;
          }
        }
      } catch { /* invalid selector on this DOM — skip */ }
    }
    if (!text) {
      // Last-ditch sweep: any element whose class or test id mentions captions.
      try {
        const nodes = document.querySelectorAll('[class*="caption" i], [data-testid*="caption" i]');
        const lines = Array.from(nodes)
          .map(n => cleanLine(n.textContent))
          .filter(l => l && !isUiText(l));
        if (lines.length) text = lines.join(' ');
      } catch { /* ignore */ }
    }
    return text;
  }

  let syncEnabled = false;
  let captionText = '';
  let lastCurrent = '';
  let observer = null;
  let lastSent = '';
  let lastStatus = '';

  function sendStatus(status, detail) {
    if (status === lastStatus) return;
    lastStatus = status;
    chrome.runtime.sendMessage({
      type: 'CAPTIONS_STATUS',
      status,
      detail: detail || '',
      platform: detectPlatform(),
      captionsOn: status === 'capturing',
    }).catch(() => {});
  }

  function pushCaptions() {
    const current = scrapeCaptions();
    // Meet re-renders the same visible line on many mutations; only fold a
    // NEW line into the transcript so one sentence is never duplicated.
    if (current && current !== lastCurrent) {
      lastCurrent = current;
      captionText = captionText ? captionText + ' ' + current : current;
    }
    if (captionText && captionText !== lastSent) {
      lastSent = captionText;
      chrome.runtime.sendMessage({
        type: 'CAPTIONS_UPDATED',
        text: captionText,
        source: detectPlatform(),
      }).catch(() => {});
    }
    if (current) {
      sendStatus('capturing', '');
    } else {
      // Passive mode: nothing rendered means captions are off or nobody is
      // speaking. We never toggle the meeting app's caption setting.
      sendStatus('waiting', 'no captions visible');
    }
  }

  function startObserving() {
    stopObserving();
    observer = new MutationObserver(() => pushCaptions());
    observer.observe(document.body, { childList: true, subtree: true, characterData: true });
    // Poll too: Meet sometimes re-renders without mutations we observe.
    window.__minitaiPoll = setInterval(pushCaptions, 800);
    pushCaptions();
  }

  function stopObserving() {
    if (observer) {
      observer.disconnect();
      observer = null;
    }
    if (window.__minitaiPoll) {
      clearInterval(window.__minitaiPoll);
      window.__minitaiPoll = null;
    }
    captionText = '';
    lastCurrent = '';
    lastSent = '';
    lastStatus = '';
  }

  chrome.runtime.onMessage.addListener((message, _sender, sendResponse) => {
    if (message?.type === 'TOGGLE_SYNC') {
      syncEnabled = message.enabled;
      if (syncEnabled) startObserving();
      else stopObserving();
      sendResponse({ ok: true, platform: detectPlatform(), syncEnabled });
    }
    if (message?.type === 'PING_PLATFORM') {
      sendResponse({ ok: true, platform: detectPlatform() });
    }
    return true; // async sendResponse
  });
})();
