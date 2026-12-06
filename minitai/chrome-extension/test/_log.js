// Shows what the caption reader would send to the MinitAI side panel.
(() => {
  const box = document.createElement('pre');
  box.id = 'sent';
  box.style.cssText = 'position:fixed;right:16px;top:16px;width:420px;max-height:80vh;overflow:auto;background:#fff;color:#111;padding:10px;font:12px/1.5 Consolas,monospace;border-radius:6px';
  box.textContent = 'Sent to MinitAI:\n';
  document.addEventListener('DOMContentLoaded', () => document.body.appendChild(box));
  window.addEventListener('minitai-caption', (e) => {
    const m = e.detail;
    if (m.type === 'CAPTION_LINE') box.textContent += (m.who ? m.who + ': ' : '') + m.text + '\n';
    else box.textContent += '[' + m.status + ' · ' + m.platform + ']\n';
  });
})();
