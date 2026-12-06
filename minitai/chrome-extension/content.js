/* MinitAI Meeting Companion — caption reader (content script)
 *
 * Passively reads the live captions a meeting app already shows and sends each
 * finished line to the side panel as { who, text }. It NEVER clicks the meeting
 * app's caption button or opens its settings: when captions are off, sync idles
 * and the panel's mic capture works regardless.
 *
 * Line model (from our Teams Caption Saver): every caption line on screen is tied
 * to its element. The line someone is still speaking is rewritten by the app, so
 * its entry follows the element's text instead of being added again. A line is
 * sent once it is final: a newer line has started and it stopped changing, or it
 * has not changed for a few seconds. Speakers come from the app's own labels.
 *
 * One adapter per platform (Microsoft Teams, Google Meet, Zoom Web) plus a
 * generic fallback for other apps that mark their captions in the page.
 */

(() => {
  if (window.__minitaiCaptionsLoaded) return;
  window.__minitaiCaptionsLoaded = true;

  const hasExt = typeof chrome !== 'undefined' && chrome.runtime && chrome.runtime.id;
  const textOf = (el) => (el && (el.innerText || el.textContent) || '').replace(/\s+/g, ' ').trim();
  const first = (root, sel) => { try { return root.querySelector(sel); } catch { return null; } };
  const all = (root, sel) => { try { return Array.from(root.querySelectorAll(sel)); } catch { return []; } };

  // UI words that sit next to captions and must never become spoken text.
  const UI_TEXT = /^[\s_]*(arrow_downward\s*jump to bottom|jump to bottom|arrow_downward|show fewer replies|show more replies|live captions?|captions?|sarikata)[\s_]*$/i;

  /* ---------------- platform adapters ----------------
   * Each returns the caption lines on screen as { el, who, text }, oldest first.
   * Several selector variants per app, because they rename them over time. */

  // Microsoft Teams (web): data-tid="closed-caption-text" + data-tid="author".
  const TEAMS = {
    name: 'Microsoft Teams',
    match: (h) => h === 'teams.microsoft.com' || h === 'teams.live.com' || h === 'teams.cloud.microsoft',
    read() {
      const TEXT = '[data-tid="closed-caption-text"], [data-tid*="caption-text"]';
      const AUTHOR = '[data-tid="author"], [data-tid*="author"], .fui-ChatMessageCompact__author, .ui-chat__message__author';
      const ITEM = '.fui-ChatMessageCompact, [data-tid="closed-caption-message"], [data-tid="closed-caption-item"], [role="listitem"]';
      const ROOT = '[data-tid="closed-caption-v2-window-wrapper"], [data-tid="closed-caption-renderer-wrapper"], '
        + '[data-tid="closed-captions-renderer"], [data-tid="closed-caption-v2-virtual-list-content"]';
      const out = [];
      const texts = all(document, TEXT);
      if (texts.length) {
        texts.forEach((el) => {
          const item = el.closest(ITEM) || (el.parentElement && el.parentElement.parentElement) || el.parentElement;
          const a = item && first(item, AUTHOR);
          out.push({ el, who: a ? textOf(a) : null, text: textOf(el) });
        });
        return out;
      }
      const root = first(document, ROOT);
      if (!root) return out;
      all(root, ITEM).forEach((item) => {
        if (item.parentElement && item.parentElement.closest(ITEM)) return; // nested
        const a = first(item, AUTHOR);
        const who = a ? textOf(a) : null;
        let text = textOf(item);
        if (who && text.startsWith(who)) text = text.slice(who.length).trim();
        out.push({ el: item, who, text });
      });
      return out;
    },
  };

  // Google Meet: a captions region with one block per speaker turn.
  const MEET = {
    name: 'Google Meet',
    match: (h) => h === 'meet.google.com',
    read() {
      const region = first(document,
        'div[role="region"][aria-label*="caption" i], div[role="region"][aria-label*="sarikata" i], '
        + 'div[role="region"][aria-label*="terjemahan" i], div[jsname="dsyhDe"], .a4cQT');
      if (!region) return [];
      const NAME = '.NWpY1d, .zs7s8d, .KcIKyf, [data-self-name]';
      const TEXT = '.ygicle, .bh44bd, .iTTsbe, .VbkSUe';
      let blocks = all(region, '.nMcdL, .TBMuR, .CNusmb');
      if (!blocks.length) blocks = Array.from(region.children);
      const out = [];
      blocks.forEach((b) => {
        const n = first(b, NAME);
        const who = n ? textOf(n) : null;
        const t = first(b, TEXT);
        let text = t ? textOf(t) : textOf(b);
        if (!t && who && text.startsWith(who)) text = text.slice(who.length).trim();
        out.push({ el: b, who, text });
      });
      return out;
    },
  };

  // Zoom (web client): the transcript panel has names; the subtitle overlay does not.
  const ZOOM = {
    name: 'Zoom',
    match: (h) => h === 'zoom.us' || h.endsWith('.zoom.us') || h === 'zoom.com' || h.endsWith('.zoom.com'),
    read() {
      const items = all(document, '.lt-full-transcript__item, .transcript-list-item');
      if (items.length) {
        return items.map((it) => {
          const n = first(it, '.lt-full-transcript__display-name, .transcript-list-item__name');
          const m = first(it, '.lt-full-transcript__message, .transcript-list-item__message');
          return { el: it, who: n ? textOf(n) : null, text: m ? textOf(m) : textOf(it) };
        });
      }
      return all(document, '.live-transcription-subtitle__item, #live-transcription-subtitle > *')
        .map((el) => ({ el, who: null, text: textOf(el) }));
    },
  };

  // Any other app that marks its captions in the page (class / test id / aria label).
  const GENERIC = {
    name: null,
    match: () => true,
    read() {
      const region = first(document,
        '[aria-label*="caption" i][aria-live], [role="region"][aria-label*="caption" i], '
        + '[data-testid*="caption" i], [class*="caption-window" i], [class*="captions-container" i]');
      if (!region) return [];
      const rows = Array.from(region.children).filter((c) => textOf(c));
      return (rows.length ? rows : [region]).map((el) => ({ el, who: null, text: textOf(el) }));
    },
  };

  const ADAPTERS = [TEAMS, MEET, ZOOM];
  const host = location.hostname;
  // test pages (test/*.html) name the platform they imitate
  const forced = typeof window.__minitaiCaptionTest === 'string'
    ? ADAPTERS.find((a) => a.name.toLowerCase().includes(window.__minitaiCaptionTest)) : null;
  const adapter = forced || ADAPTERS.find((a) => a.match(host)) || GENERIC;
  const platform = adapter.name;

  /* ---------------- line tracking ---------------- */
  const FINAL_AFTER_NEWER = 1500; // ms unchanged once a newer line exists
  const FINAL_AFTER_IDLE = 4000;  // ms unchanged with no newer line
  let entries = [];               // { who, text, sentText, changedAt, sent }
  let nodeEntry = new WeakMap();  // caption element -> entry
  let syncing = false;
  let observer = null;
  let poll = null;
  let lastStatus = '';

  function scan() {
    const now = Date.now();
    let lastWho = '';
    const lines = adapter.read();
    lines.forEach(({ el, who, text }) => {
      if (!text || UI_TEXT.test(text)) return;
      if (who == null || who === '') who = lastWho; // same speaker continues
      lastWho = who;
      let e = nodeEntry.get(el);
      if (e && e.who !== who) e = null;               // element reused for another line
      if (!e) {
        e = { who, text, sentText: '', changedAt: now, sent: false };
        entries.push(e);
        nodeEntry.set(el, e);
      } else if (e.text !== text) {
        e.text = text;           // the speaker is still talking: follow the line
        e.changedAt = now;
        e.sent = false;          // anything added after an early send goes out later
      }
    });
    flush(false);
    if (entries.length > 400) entries = entries.slice(-200); // sent lines are not needed any more
    status(lines.length ? 'capturing' : 'waiting');
  }

  /* Sends every line that is final (all of them when force is true). */
  function flush(force) {
    const now = Date.now();
    entries.forEach((e, i) => {
      if (e.sent || !e.text) return;
      const newer = i < entries.length - 1;
      const quiet = now - e.changedAt;
      if (force || (newer && quiet >= FINAL_AFTER_NEWER) || quiet >= FINAL_AFTER_IDLE) {
        e.sent = true;
        // only the part not sent yet (a long turn can be sent in pieces)
        const part = e.sentText && e.text.startsWith(e.sentText) ? e.text.slice(e.sentText.length).trim() : e.text;
        e.sentText = e.text;
        if (part) send({ type: 'CAPTION_LINE', who: e.who || '', text: part, platform });
      }
    });
  }

  function status(s) {
    // Teams may put the meeting in a frame: only the top page reports "waiting",
    // so a frame without captions does not hide the one that has them.
    if (s === 'waiting' && window !== window.top) return;
    if (s === lastStatus) return;
    lastStatus = s;
    send({ type: 'CAPTIONS_STATUS', status: s, detail: s === 'waiting' ? 'no captions visible' : '',
      platform, captionsOn: s === 'capturing' });
  }

  function send(msg) {
    if (hasExt) {
      chrome.runtime.sendMessage(msg).catch(() => { /* panel closed */ });
    } else {
      // test pages without the extension: expose the lines for checking
      (window.__minitaiCaptionLog = window.__minitaiCaptionLog || []).push(msg);
      window.dispatchEvent(new CustomEvent('minitai-caption', { detail: msg }));
    }
  }

  function start() {
    if (syncing) return;
    syncing = true;
    entries = [];
    nodeEntry = new WeakMap();
    // Lines already on screen when sync starts are part of the meeting too.
    let pending = false;
    observer = new MutationObserver(() => {
      if (pending) return;
      pending = true;
      setTimeout(() => { pending = false; if (syncing) scan(); }, 250);
    });
    observer.observe(document.body, { childList: true, subtree: true, characterData: true });
    poll = setInterval(scan, 1000); // also catches lines that went quiet
    scan();
  }

  function stop() {
    if (!syncing) return;
    flush(true); // the last line someone said is not lost
    syncing = false;
    if (observer) observer.disconnect();
    observer = null;
    clearInterval(poll);
    poll = null;
    lastStatus = '';
  }

  window.addEventListener('pagehide', () => { if (syncing) flush(true); });

  if (hasExt) {
    chrome.runtime.onMessage.addListener((message, _sender, sendResponse) => {
      if (message?.type === 'TOGGLE_SYNC') {
        if (message.enabled) start(); else stop();
        sendResponse({ ok: true, platform, syncEnabled: syncing });
      }
      if (message?.type === 'PING_PLATFORM') {
        sendResponse({ ok: true, platform });
      }
      return false;
    });
  } else if (window.__minitaiCaptionTest) {
    start(); // test pages under test/ load this file directly
  }
})();
