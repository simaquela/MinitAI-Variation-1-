/* Apply the saved panel theme before the stylesheet paints. */
const PANEL_THEME_KEY = 'minitai.panelTheme';

try {
  if (localStorage.getItem(PANEL_THEME_KEY) === 'dark') {
    document.documentElement.dataset.theme = 'dark';
  }
} catch { /* Use the default palette if storage is unavailable. */ }
