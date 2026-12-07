/* MinitAI - runs in <head>, before the first paint of every page.
 * 1. Applies the saved light / dark theme, so a dark page never flashes white.
 * 2. Hides the page content until app.js has built the sidebar and top bar
 *    around it (html.booting, removed once the page's scripts have run),
 *    so the content does not jump into place.
 * 3. Plays the entry animations only on the first page of a visit; moving
 *    between pages then only cross-fades (no second fade-in on top).
 * Display only: no data, no business logic. */
(function () {
  var root = document.documentElement;
  try {
    root.setAttribute('data-theme', localStorage.getItem('minitai.theme') === 'dark' ? 'dark' : 'light');
    var lang = localStorage.getItem('minitai.lang');
    if (lang) root.lang = lang === 'zh' ? 'zh-Hans' : lang;
    if (sessionStorage.getItem('minitai.entered')) root.classList.add('is-settled');
    else sessionStorage.setItem('minitai.entered', '1');
  } catch (e) { /* storage blocked: defaults are fine */ }
  root.classList.add('booting');
  document.addEventListener('DOMContentLoaded', function () { root.classList.remove('booting'); });
})();
