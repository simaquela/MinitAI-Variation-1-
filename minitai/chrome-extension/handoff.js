/* MinitAI — localhost handoff bridge (content script).
 * Runs only on http://localhost:8090/transcribe.html. The side panel cannot
 * write into the page's localStorage (different origin), so the extension
 * handoff value in chrome.storage.local is relayed into the page through a
 * window.postMessage — the page listens for it and fills the transcript box.
 */
(() => {
  if (window.__minitaiHandoffLoaded) return;
  window.__minitaiHandoffLoaded = true;

  const HANDOFF_KEY = 'minitai.extensionHandoff';
  const params = new URLSearchParams(location.search);
  if (!params.get('fromExtension')) return;

  chrome.storage.local.get(HANDOFF_KEY).then((store) => {
    const handoff = store[HANDOFF_KEY];
    if (!handoff || !handoff.transcript) return;
    // Only recent handoffs apply (older than 10 minutes are stale).
    if (Date.now() - (handoff.at || 0) > 10 * 60 * 1000) return;
    window.postMessage({
      source: 'minitai-extension',
      type: 'TRANSCRIPT_HANDOFF',
      transcript: handoff.transcript,
      participants: handoff.participants,
    }, '*');
  }).catch(() => {});
})();
