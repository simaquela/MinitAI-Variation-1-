// Tiny UML renderer: boxes are positioned by hand, arrows are routed orthogonally.
function renderUml(spec) {
  const root = document.getElementById('canvas');
  root.style.width = spec.width + 'px';
  root.style.height = spec.height + 'px';
  const els = {};
  for (const b of spec.boxes) {
    const d = document.createElement('div');
    d.className = 'box' + (b.abstract ? ' abstract' : '') + (b.kind ? ' ' + b.kind : '');
    d.style.left = b.x + 'px';
    d.style.top = b.y + 'px';
    d.style.width = (b.w || 230) + 'px';
    let h = '<div class="head">';
    if (b.stereo) h += '<div class="stereo">«' + b.stereo + '»</div>';
    h += '<div class="name">' + b.name + '</div></div>';
    if (b.fields) h += '<div class="sec">' + b.fields.map(f => '<div>' + esc(f) + '</div>').join('') + '</div>';
    if (b.methods) h += '<div class="sec">' + b.methods.map(m => '<div' + (m.startsWith('~') ? ' class="abs"' : '') + '>' + esc(m.replace(/^~/, '')) + '</div>').join('') + '</div>';
    d.innerHTML = h;
    root.appendChild(d);
    els[b.id] = d;
  }
  const svg = document.createElementNS('http://www.w3.org/2000/svg', 'svg');
  svg.setAttribute('width', spec.width);
  svg.setAttribute('height', spec.height);
  svg.innerHTML = '<defs>' +
    '<marker id="tri" viewBox="0 0 14 14" refX="13" refY="7" markerWidth="14" markerHeight="14" markerUnits="userSpaceOnUse" orient="auto"><path d="M1,1 L13,7 L1,13 Z" fill="#fff" stroke="#1f2a37" stroke-width="1.4"/></marker>' +
    '<marker id="open" viewBox="0 0 12 12" refX="11" refY="6" markerWidth="11" markerHeight="11" markerUnits="userSpaceOnUse" orient="auto"><path d="M1,1 L11,6 L1,11" fill="none" stroke="#1f2a37" stroke-width="1.4"/></marker>' +
    '<marker id="dia" viewBox="0 0 18 10" refX="1" refY="5" markerWidth="18" markerHeight="10" markerUnits="userSpaceOnUse" orient="auto"><path d="M1,5 L9,1 L17,5 L9,9 Z" fill="#1f2a37"/></marker>' +
    '</defs>';
  root.appendChild(svg);
  const r = id => { const e = els[id]; return { x: e.offsetLeft, y: e.offsetTop, w: e.offsetWidth, h: e.offsetHeight }; };
  for (const e of spec.edges) {
    const a = r(e.from), b = r(e.to);
    let pts;
    if (e.type === 'inherit') {
      const sx = a.x + a.w / 2, sy = a.y, tx = b.x + b.w / 2, ty = b.y + b.h;
      const my = e.my || (ty + 28);
      pts = [[sx, sy], [sx, my], [tx, my], [tx, ty]];
    } else {
      // association / dependency: side or vertical, routed by explicit ports
      const port = (box, side, off) => {
        off = off == null ? 0.5 : off;
        if (side === 'l') return [box.x, box.y + box.h * off];
        if (side === 'r') return [box.x + box.w, box.y + box.h * off];
        if (side === 't') return [box.x + box.w * off, box.y];
        return [box.x + box.w * off, box.y + box.h];
      };
      const s = port(a, e.fs || 'r', e.fo), t = port(b, e.ts || 'l', e.to2);
      if ((e.fs || 'r') === 'r' || e.fs === 'l') {
        const mx = e.mx || (s[0] + t[0]) / 2;
        pts = (e.ts === 't' || e.ts === 'b') ? [s, [t[0], s[1]], t] : [s, [mx, s[1]], [mx, t[1]], t];
      } else {
        const my = e.my || (s[1] + t[1]) / 2;
        pts = (e.ts === 'l' || e.ts === 'r') ? [s, [s[0], t[1]], t] : [s, [s[0], my], [t[0], my], t];
      }
    }
    const p = document.createElementNS('http://www.w3.org/2000/svg', 'polyline');
    p.setAttribute('points', pts.map(q => q.join(',')).join(' '));
    p.setAttribute('fill', 'none');
    p.setAttribute('stroke', '#1f2a37');
    p.setAttribute('stroke-width', '1.6');
    if (e.type === 'use') p.setAttribute('stroke-dasharray', '7 5');
    p.setAttribute('marker-end', e.type === 'inherit' ? 'url(#tri)' : 'url(#open)');
    if (e.type === 'compose') p.setAttribute('marker-start', 'url(#dia)');
    svg.appendChild(p);
    if (e.label) {
      const mid = pts[Math.floor(pts.length / 2) - (pts.length % 2 === 0 ? 1 : 0)];
      const nxt = pts[Math.floor(pts.length / 2) - (pts.length % 2 === 0 ? 0 : -1)] || mid;
      const t = document.createElementNS('http://www.w3.org/2000/svg', 'text');
      t.setAttribute('x', (mid[0] + nxt[0]) / 2 + (e.lx || 6));
      t.setAttribute('y', (mid[1] + nxt[1]) / 2 + (e.ly || -6));
      t.setAttribute('class', 'lbl');
      t.textContent = e.label;
      svg.appendChild(t);
    }
  }
  if (spec.notes) for (const n of spec.notes) {
    const d = document.createElement('div');
    d.className = 'note';
    d.style.left = n.x + 'px'; d.style.top = n.y + 'px'; d.style.width = n.w + 'px';
    d.innerHTML = n.html;
    root.appendChild(d);
  }
}
function esc(s) { return s.replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;'); }
