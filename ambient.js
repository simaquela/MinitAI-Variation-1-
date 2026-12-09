/* MinitAI - breathing background (display only: no data, no business logic).
 * A fixed <canvas> behind the page with a few soft lights drifting on slow
 * paths and breathing in and out. The colours come from CSS variables
 * (--amb-base, --amb-1 .. --amb-3), so the light and dark themes each have
 * their own set and a theme switch repaints at once.
 *
 * Kept cheap on purpose:
 * - drawn at 1/10 of the screen size and scaled up by the browser (the lights
 *   are soft, so nothing is lost), with GPU radial gradients, no pixel loops;
 * - at most 30 frames a second, paused while the tab is hidden;
 * - one still frame when the user asks for reduced motion. */
(function () {
  var SCALE = 10;
  var FPS = 30;
  var BREATH = 9000; // ms for one breath in and out

  var root = document.documentElement;
  var canvas = document.createElement('canvas');
  canvas.className = 'ambient';
  canvas.setAttribute('aria-hidden', 'true');
  var ctx = canvas.getContext('2d', { alpha: false });
  var reduce = window.matchMedia('(prefers-reduced-motion: reduce)');
  var colors = null;
  var w = 0, h = 0, last = 0, raf = 0, t0 = performance.now();

  // each light: colour slot, home position (0..1), drift size, speeds, radius, phase
  var lights = [
    { c: 1, x: 0.88, y: 0.12, dx: 0.10, dy: 0.08, sx: 0.000043, sy: 0.000031, r: 0.55, p: 0.0 },
    { c: 2, x: 0.10, y: 0.92, dx: 0.09, dy: 0.07, sx: 0.000029, sy: 0.000047, r: 0.60, p: 2.1 },
    { c: 3, x: 0.62, y: 0.70, dx: 0.14, dy: 0.10, sx: 0.000037, sy: 0.000023, r: 0.42, p: 4.2 },
    { c: 1, x: 0.25, y: 0.18, dx: 0.08, dy: 0.06, sx: 0.000021, sy: 0.000039, r: 0.35, p: 5.3 },
  ];

  function readColors() {
    var css = getComputedStyle(root);
    var get = function (name) { return css.getPropertyValue(name).trim(); };
    colors = { base: get('--amb-base') || '#fff', 1: get('--amb-1'), 2: get('--amb-2'), 3: get('--amb-3'),
      strength: parseFloat(get('--amb-strength')) || 0.8 };
  }

  // "oklch(0.9 0.05 195)" -> same colour at the given alpha
  function withAlpha(color, a) {
    if (!color) return 'rgba(0,0,0,0)';
    if (color.indexOf('oklch(') === 0) return color.replace(/\)\s*$/, ' / ' + a.toFixed(3) + ')');
    return color;
  }

  function resize() {
    w = Math.max(16, Math.ceil(window.innerWidth / SCALE));
    h = Math.max(16, Math.ceil(window.innerHeight / SCALE));
    canvas.width = w;
    canvas.height = h;
  }

  function draw(now) {
    var t = now - t0;
    var breath = 0.5 - 0.5 * Math.cos((t / BREATH) * Math.PI * 2); // 0..1..0
    ctx.globalAlpha = 1;
    ctx.fillStyle = colors.base;
    ctx.fillRect(0, 0, w, h);
    var size = Math.max(w, h);
    for (var i = 0; i < lights.length; i++) {
      var L = lights[i];
      var color = colors[L.c];
      if (!color) continue;
      var x = (L.x + L.dx * Math.sin(t * L.sx + L.p)) * w;
      var y = (L.y + L.dy * Math.cos(t * L.sy + L.p * 1.3)) * h;
      // each light breathes a little out of step with the others
      var b = 0.5 - 0.5 * Math.cos((t / BREATH) * Math.PI * 2 + L.p * 0.6);
      var r = size * L.r * (0.9 + 0.14 * b);
      var a = colors.strength * (0.72 + 0.28 * (0.6 * b + 0.4 * breath));
      var g = ctx.createRadialGradient(x, y, 0, x, y, r);
      g.addColorStop(0, withAlpha(color, a));
      g.addColorStop(0.55, withAlpha(color, a * 0.35));
      g.addColorStop(1, withAlpha(color, 0));
      ctx.fillStyle = g;
      ctx.fillRect(0, 0, w, h);
    }
  }

  function loop(now) {
    raf = requestAnimationFrame(loop);
    if (now - last < 1000 / FPS) return;
    last = now;
    draw(now);
  }

  function start() {
    cancelAnimationFrame(raf);
    draw(performance.now());
    if (!reduce.matches && !document.hidden) raf = requestAnimationFrame(loop);
  }

  function init() {
    document.body.prepend(canvas);
    root.classList.add('has-ambient');
    readColors();
    resize();
    start();
    window.addEventListener('resize', function () { resize(); draw(performance.now()); });
    document.addEventListener('visibilitychange', start);
    if (reduce.addEventListener) reduce.addEventListener('change', start);
    // the theme toggle changes data-theme on <html>: read the new colours
    new MutationObserver(function () { readColors(); draw(performance.now()); })
      .observe(root, { attributes: true, attributeFilter: ['data-theme'] });
  }

  if (document.readyState === 'loading') document.addEventListener('DOMContentLoaded', init);
  else init();
})();
