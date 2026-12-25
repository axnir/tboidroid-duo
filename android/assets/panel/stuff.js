/* TboiDroid Duo, Copyright (C) 2026 espi0207 <https://github.com/espi0207/tboidroid-duo>
 * SPDX-License-Identifier: GPL-3.0-only */
'use strict';
/* TboiDroid Duo: "My Stuff", the pause screen's inventory page (PauseScreen_MyStuff.anm2), live and to the touch. On the
 * left everything Isaac has; on the right the thing touched, with its quality and what it does (tell.js); below, trinkets, active items and what is in the pocket. */

const Stuff = (() => {
  let sel = { kind: 'item', i: 0 }, scroll = 0;
  const COLS = 4, ROWS = 4;
  const itemRows = () => Math.ceil((snap ? snap.items.length : 0) / COLS);
  const limit = () => Math.max(0, itemRows() - ROWS);

  /** The thing selected: its name, words, picture, the key to ask about it with, and the button that uses it. */
  function chosen() {
    if (!snap) return null;
    const { kind, i } = sel;
    if (kind === 'item') { const t = snap.items[i]; return t && { key: 'c' + t.id, kind: 'c', id: t.id, name: t.name, desc: t.desc, gfx: itemPath(t.gfx) }; }
    if (kind === 'trinket') { const t = snap.trinkets[i]; return t && { key: 't' + t.id, kind: 't', id: t.id, name: t.name, desc: t.desc, gfx: itemPath(t.gfx, 'trinket') }; }
    if (kind === 'active') { const a = snap.actives[i]; return a && { key: 'c' + a.id, kind: 'c', id: a.id, name: a.name, desc: a.desc, gfx: itemPath(a.gfx), use: a.slot === 0 ? 'active' : a.slot === 2 ? 'pocket' : null }; }
    const p = snap.pocket[i];
    if (!p) return null;
    const known = p.kind !== 'pill' || p.known;
    return { key: known ? (p.kind === 'pill' ? 'p' : 'k') + p.id : '', kind: p.kind === 'pill' ? 'p' : 'k', id: p.id, effect: p.effect, name: known && p.name ? p.name : ui('unknownPill'), desc: p.desc || '', pocket: p,
             use: p.slot === 0 ? 'pocket' : null };
  }
  function pick(kind, i) { sel = { kind, i }; host.buzz(8); dirty = true; }

  function cursor(x, y) { A.stuff.draw(ctx, 'Idle', gameT(), x - 10, y - 36, { only: ['Cursor'] }); }

  function words(x, y, w, h) {
    const s = chosen();
    if (!s) return;
    const { desc, set, quality } = describe(s, About.of(s.key) || {});
    // the name beside the picture, with its quality; one with a word too long for that goes below, on the whole width
    const name = plainName(s.name).toUpperCase(), nx = x + 68, nw = w - 68, beside = F.up.wrap(name, nw);
    const wide = beside.length > 3 || name.split(/\s+/).some(t => F.up.width(t) > nw), { f, lh, lines } = wide ? nameLines(name, w) : { f: F.up, lh: 14, lines: beside };
    const im = s.gfx && Res.image(s.gfx), b = im && bbox(s.gfx, im, 0, 0, 32, 32), up = b ? b.y * 2 : 0, tall = b ? b.h * 2 : 56;
    if (s.gfx) sprite(s.gfx, x + 4, y - 4 - (wide ? up : 0), { s: 2 });
    else if (s.pocket) drawPocketIcon(s.pocket, x + 36, y + 28, 2);
    let yy = wide ? y - 2 + tall : y + 22 - lines.length * 7;
    for (const line of lines) { f.draw(ctx, line, wide ? x + w / 2 : nx + nw / 2, yy, { align: 0.5, color: INK }); yy += lh; }
    drawQuality(quality, nx + nw / 2, wide ? y - 8 + tall / 2 : yy + 3);
    if (!wide) yy = y + 62;
    const n = drawPages(s.key, set, desc, x, yy + 2, w, h - (yy + 2 - y));
    if (n > 1) hits.push({ x, y, w, h, fn: () => turnPage(s.key) });
  }

  return {
    /** A finger down on the page: up and down, it moves the list. */
    start(p) {
      const from = scroll, y = p.y;
      if (p.x > LW / 2) return null;
      return { move(q) { scroll = Math.max(0, Math.min(limit(), from - Math.round((q.y - y) / 24))); } };
    },
    draw() {
      Deco.draw(ctx, backdropFor()); ctx.fillStyle = 'rgba(0,0,0,0.55)'; ctx.fillRect(0, 0, LW, LH);
      if (!A.stuff || !F.up) return;
      if (!chosen()) {                                        // it is gone: the first thing there is
        const k = [['item', snap.items], ['active', snap.actives], ['pocket', snap.pocket], ['trinket', snap.trinkets]].find(([, l]) => l.length);
        sel = { kind: k ? k[0] : 'item', i: 0 };
      }
      const px = Math.round((LW - 310) / 2) - 3, py = Math.round((LH - 272) / 2);
      A.stuff.draw(ctx, 'Idle', 0, px, py, { only: ['Paper'] });
      // the left half of the top paper: 4 x 4 cells of 32 (the page's own cursor grid)
      const gx = px + 12, gy = py + 38, items = snap.items;
      scroll = Math.max(0, Math.min(scroll, limit()));
      for (let k = 0; k < COLS * ROWS; k++) {
        const i = scroll * COLS + k, it = items[i];
        if (!it) break;
        const cx = gx + (k % COLS) * 32, cy = gy + Math.floor(k / COLS) * 31;
        sprite(itemPath(it.gfx), cx, cy);
        if (it.num > 1) hudText('\u00d7' + it.num, cx + 30, cy + 20, { align: 1 });
        hits.push({ x: cx, y: cy, w: 32, h: 31, fn: () => pick('item', i) });
        if (sel.kind === 'item' && sel.i === i) cursor(cx, cy);
      }
      if (!items.length) ink(ui('none'), gx + 64, gy + 52, { align: 0.5, color: INK_SOFT });
      const arrow = (layer, y, d) => {
        A.stuff.draw(ctx, 'Idle', 0, px, py, { only: [layer] });
        hits.push({ x: px + 60, y: py + y, w: 40, h: 24, fn: () => { scroll += d; } });
      };
      if (scroll > 0) arrow('ItemsArrowUp', 20, -1);
      if (scroll < limit()) arrow('ItemsArrowDown', 155, 1);
      // the bottom paper: trinkets, then what is in the hands and the pocket
      const by = py + 200;
      snap.trinkets.forEach((t, i) => {
        const cx = gx + i * 36;
        sprite(itemPath(t.gfx, 'trinket'), cx, by);
        hits.push({ x: cx, y: by, w: 32, h: 32, fn: () => pick('trinket', i) });
        if (sel.kind === 'trinket' && sel.i === i) cursor(cx, by);
      });
      const hand = [...snap.actives.map((a, i) => ['active', i]), ...snap.pocket.map((p, i) => ['pocket', i])].slice(0, 4);
      hand.forEach(([kind, i], k) => {
        const cx = px + 154 + k * 36;
        if (kind === 'active') { sprite(itemPath(snap.actives[i].gfx), cx, by); drawCharge(snap.actives[i], cx + 33, by + 16); }
        else drawPocketIcon(snap.pocket[i], cx + 16, by + 16);
        hits.push({ x: cx, y: by, w: 34, h: 32, fn: () => {
          const s = sel.kind === kind && sel.i === i && chosen();
          if (s && s.use) use(s.use); else pick(kind, i);
        } });
        if (sel.kind === kind && sel.i === i) cursor(cx, by);
      });
      // the first active item and the first pocket slot: a second tap uses them, like the button would
      const s = chosen();
      if (s && s.use) ui('tapAgain').split('\n').forEach((l, i) => ink(l, px + 156, by + 35 + i * 10, { color: INK_SOFT }));
      words(px + 158, py + 28, 136, 136);                     // the paper's torn edge starts at 166
      // the page's own "back" paper (64 x 64 at 306, 188 of the page), brought inside the corner
      const x = LW - 58, y = LH - 60;
      A.stuff.draw(ctx, 'Idle', 0, x - 306, y - 188, { only: ['BackPaper'] });
      hits.push({ x, y, w: 58, h: 60, fn: () => goPage('map') });
    },
  };
})();
