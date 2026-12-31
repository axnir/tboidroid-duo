/* TboiDroid Duo, Copyright (C) 2026 espi0207 <https://github.com/espi0207/tboidroid-duo>
 * SPDX-License-Identifier: GPL-3.0-only */
'use strict';
/* TboiDroid Duo: the lower screen while you play: the New 3DS version's layout, in the room you are in.
 *   - behind: the room's own floor and walls (deco.js), the same room as the top screen;
 *   - left: the active item and its charge (twice the HUD's size), a pause-screen scrap with coins, bombs, keys and
 *     trinkets, then every stat with the devil and angel chances;
 *   - middle: the floor's map on the deeds paper, as big as it fits, its name above, time and curses on the paper;
 *   - right: the pocket item and every passive item, newest first, scrolling;
 *   - bottom: the pad's Pause / Map / Drop buttons, each a tap away.
 * A tap on any of it writes all there is to know about it on the paper, until it is touched again or the room changes;
 * a finger dragged over the map draws on it. */

const BACKDROPS = {};
Res.text('backdrops.xml').then(x => {
  if (!x) return;
  for (const m of x.matchAll(/<backdrop\b([^>]*)\/>/g)) {
    const a = {};
    for (const kv of m[1].matchAll(/(\w+)="([^"]*)"/g)) a[kv[1]] = kv[2];
    BACKDROPS[a.id] = { id: +a.id, gfx: 'gfx/backdrop/' + a.gfx, walls: +(a.walls || 0), variants: +(a.wallvariants || 1) };
  }
  dirty = true;
});

// the backdrop of the room you are in; for the few rooms drawn by an animation (Mega Satan, the planetarium, the
// closets) the last ordinary one stays
let lastBackdrop = null;
function backdropFor() {
  const want = +(Q.get('bd') || (snap && snap.floor.backdrop) || 1);
  const b = BACKDROPS[want];
  if (b && /\.png$/i.test(b.gfx)) lastBackdrop = b;
  return lastBackdrop || BACKDROPS[1];
}

/* ---- something touched: its card on the paper ------------------------------------------------------------ */
let focus = null;    // {key, kind, id, name, desc, gfx, quality} : kind c, t, k, p as in the snapshot's card, or curse
function look(f) {
  focus = focus && focus.key === f.key ? null : f;
  if (!focus) About.rest();
  host.buzz(10);
  dirty = true;
}

const MAP_PAPER = { f: 'gfx/ui/DeedsMenu.png', x: 1, y: 6, w: 188, h: 209 };
function drawMapPaper(x, y) {
  const img = Res.image(MAP_PAPER.f);
  if (!img) return;
  ctx.drawImage(img, MAP_PAPER.x, MAP_PAPER.y, MAP_PAPER.w, MAP_PAPER.h, x, y, MAP_PAPER.w, MAP_PAPER.h);
}

/* ---- left: active item (twice the HUD's size), what you carry, stats, trinkets -------------------------- */
function drawActiveBig(x, y) {
  const act = snap.actives.find(a => a.slot === 0);
  if (!act || act.id <= 0) return;
  const d = pressed('active') ? 1 : 0;
  sprite(itemPath(act.gfx), x + d, y + d, { s: 2 });
  if (act.max > 0 && A.charge) {
    ctx.save(); ctx.translate(x + 62 + d, y + 34 + d); ctx.scale(2, 2);
    drawCharge(act, 0, 0); ctx.restore();
  }
  hits.push({ x, y, w: 72, h: 64, fn: () => use('active') });
}

function drawStatsAll(x, y, step) {
  if (!A.stats) return;
  const now = performance.now();
  const rows = snap.stats.map((v, i) => [i, fmtStat(v, i)]);
  const pl = snap.deals[2];
  // the game's own value can pass 1 (no damage on the boss, etc.); its HUD never shows more than 100%
  const pct = v => Math.round(Math.min(1, Math.max(0, v)) * 100) + '%';
  for (const [i, v] of Deals.rows(snap.deals)) rows.push([i, pct(v)]);
  if (pl > 0 && snap.players < 2) rows.push([8, pct(pl)]);            // the planetarium's, when there is one
  rows.forEach(([i, label], k) => {
    const sy = y + k * step;
    drawAnmIdx(A.stats, 'Idle', i, x, sy);
    const w = hudText(label, x + 18, sy + 3);
    const fx = statFx[i];
    if (fx && fx.until > now) hudText(fx.dir > 0 ? '\u2191' : '\u2193', x + 20 + w, sy + 3, { color: fx.dir > 0 ? '#6fd86f' : '#e05050' });
  });
}


function drawCarryNote(x, y) {
  // the small pause screen's straight scrap (PauseScreen_small.png, 77 x 54), made 12 px taller by repeating a
  // plain band of its middle (rows 30-36, where the paper has no marks and both edges run straight)
  const img = Res.image('gfx/ui/PauseScreen_small.png'), sx = 241, sy = 102, w = 77;
  if (img) {
    ctx.drawImage(img, sx, sy, w, 36, x, y, w, 36);
    ctx.drawImage(img, sx, sy + 30, w, 6, x, y + 36, w, 6);
    ctx.drawImage(img, sx, sy + 30, w, 6, x, y + 42, w, 6);
    ctx.drawImage(img, sx, sy + 36, w, 18, x, y + 48, w, 18);
  }
  if (A.pickups) {
    const rows = [[0, snap.coins, null], [snap.goldBomb ? 6 : 2, snap.bombs, 'bomb'], [snap.goldKey ? 3 : 1, snap.keys, null]];
    rows.forEach(([f, v, act], k) => {
      const yy = y + 8 + k * 17, d = act && pressed(act) ? 1 : 0;
      drawAnmIdx(A.pickups, 'Idle', f, x + 8 + d, yy + d);
      text('tm', String(v).padStart(2, '0'), x + 24, yy, { color: INK });
      if (act && v > 0) hits.push({ x: x + 2, y: yy - 2, w: 40, h: 17, fn: () => use(act) });
    });
  }
  const tr = snap.trinkets.slice(0, 2);
  tr.forEach((t, i) => {
    const tx = x + 42 + (tr.length > 1 ? (i ? 3 : -3) : 0), ty = y + (tr.length > 1 ? 4 + i * 28 : 18);
    sprite(itemPath(t.gfx, 'trinket'), tx, ty);
    hits.push({ x: tx, y: ty, w: 32, h: 28, fn: () => look({ key: 't' + t.id, kind: 't', id: t.id, name: t.name, desc: t.desc, gfx: t.gfx, quality: -1 }) });
  });
}

const CURSE_KEYS = ['CURSE_OF_DARKNESS', 'CURSE_OF_THE_LABYRINTH', 'CURSE_OF_THE_LOST', 'CURSE_OF_THE_UNKNOWN',
  'CURSE_OF_THE_CURSED', 'CURSE_OF_THE_MAZE', 'CURSE_OF_THE_BLIND', 'CURSE_OF_THE_GIANT'];
function drawCurseIcons(rx, y) {
  if (!A.mapicons) return;
  const c = Q.get('curses') != null ? +Q.get('curses') : snap.floor.curses;
  const on = CURSE_KEYS.map((k, i) => [k, i]).filter(([, i]) => c & (1 << i));
  on.forEach(([k, i], n) => {
    const x = rx - n * 17;
    drawAnmIdx(A.mapicons, 'curses', i, x + 8, y + 8);
    hits.push({ x, y, w: 17, h: 17, fn: () => look({ key: 'curse' + i, kind: 'curse', id: i, name: '#' + k + '_NAME', desc: Strings.has(k + '_DESCRIPTION') ? '#' + k + '_DESCRIPTION' : '', quality: -1 }) });
  });
}

/* ---- right: what is in the pocket, and every passive item, scrolling ----------------------------------------
 * The card, rune or pill twice its size; the tainted characters' own active item goes there too, with its charge. What
 * waits behind, and the second active item of the Schoolbag, are smaller: the top screen no longer shows them. */
function drawPocketBig(cx, y) {
  const own = snap.actives.find(a => a.slot === 2), cards = snap.pocket, d = pressed('pocket') ? 1 : 0;
  let rest = cards.slice(1);
  if (own) {
    sprite(itemPath(own.gfx), cx - 15 + d, y + 6 + d);
    drawCharge(own, cx - 18 + d, y + 22 + d);
    rest = cards;
  } else if (cards.length) drawPocketIcon(cards[0], cx + d, y + 24 + d, 2);
  if (own || cards.length) hits.push({ x: cx - 20, y, w: 40, h: 50, fn: () => use('pocket') });
  rest.slice(0, 2).forEach((c, i) => {
    const x = cx - 34 - i * 18;
    drawPocketIcon(c, x, y + 12);
    if (c.kind === 'card' || c.known) hits.push({ x: x - 9, y: 0, w: 18, h: 26, fn: () => look({ key: (c.kind === 'card' ? 'k' : 'p') + c.id, kind: c.kind === 'card' ? 'k' : 'p', id: c.id, effect: c.effect, name: c.name, desc: c.desc, quality: -1 }) });
  });
}
function drawSecondActive(x, y) {
  const a = snap.actives.find(a => a.slot === 1);
  if (!a) return;
  sprite(itemPath(a.gfx), x, y);
  hits.push({ x, y, w: 32, h: 32, fn: () => look({ key: 'c' + a.id, kind: 'c', id: a.id, name: a.name, desc: a.desc, gfx: a.gfx, quality: -1 }) });
}

let colScroll = 0;
const COL = { x: 1e9, per: 26 };
/** A finger dragged up or down over the column scrolls it, an item for each one it passes. */
const Column = {
  start(p) {
    if (p.x < COL.x - 6) return null;
    const from = colScroll, y = p.y;
    return { move(q) { colScroll = from - Math.round((q.y - y) / COL.per); } };
  },
};

/* The passive items, newest at the top, lying on the floor with the shadow the game gives them. */
function drawItemColumn3(x, y0, y1) {
  const items = snap.items.slice().reverse(), per = 26;
  const fit = Math.floor((y1 - y0 - 16) / per);
  colScroll = Math.max(0, Math.min(colScroll, Math.max(0, items.length - fit)));
  COL.x = x; COL.per = per;
  const sh = Res.image('gfx/shadow.png'), now = performance.now();
  items.slice(colScroll, colScroll + fit).forEach((it, k) => {
    const y = y0 + (colScroll > 0 ? 12 : 0) + k * per;
    const fresh = newItem && newItem.id === it.id && now - newItem.at < 3000;
    const bob = fresh ? Math.round(Math.sin(now / 110) * 2) : 0;
    if (sh) { ctx.globalAlpha = 0.55; ctx.drawImage(sh, x + 5, y + 21, 22, 7); ctx.globalAlpha = 1; }
    sprite(itemPath(it.gfx), x, y - 4 + bob);
    hits.push({ x, y: y - 2, w: 34, h: per, fn: () => look({ key: 'c' + it.id, kind: 'c', id: it.id, name: it.name, desc: it.desc, gfx: it.gfx, quality: it.quality }) });
  });
  if (colScroll > 0) { hudText('+' + colScroll, x + 16, y0 - 2, { align: 0.5 }); hits.push({ x, y: y0 - 6, w: 34, h: 14, fn: () => { colScroll = Math.max(0, colScroll - fit); dirty = true; } }); }
  const rest = items.length - colScroll - fit;
  if (rest > 0) { hudText('+' + rest, x + 16, y1 - 13, { align: 0.5 }); hits.push({ x, y: y1 - 16, w: 34, h: 14, fn: () => { colScroll += fit; dirty = true; } }); }
}


// Room types on the map, and the cells each shape covers from the room's GridIndex (13 columns a floor).
const ROOM_ICON = {
  2: 'IconShop', 4: 'IconTreasureRoom', 5: 'IconBoss', 6: 'IconMiniboss', 7: 'IconSecretRoom', 8: 'IconSuperSecretRoom',
  9: 'IconArcade', 10: 'IconCurseRoom', 11: 'IconAmbushRoom', 12: 'IconLibrary', 13: 'IconSacrificeRoom', 14: 'IconDevilRoom',
  15: 'IconAngelRoom', 18: 'IconIsaacsRoom', 19: 'IconBarrenRoom', 20: 'IconChestRoom', 21: 'IconDiceRoom', 24: 'IconPlanetarium',
  25: 'IconTeleporterRoom', 29: 'IconUltraSecretRoom',
};
const SHAPE_CELLS = {
  1: [[0, 0]], 2: [[0, 0]], 3: [[0, 0]], 4: [[0, 0], [0, 1]], 5: [[0, 0], [0, 1]], 6: [[0, 0], [1, 0]], 7: [[0, 0], [1, 0]],
  8: [[0, 0], [1, 0], [0, 1], [1, 1]], 9: [[1, 0], [0, 1], [1, 1]], 10: [[0, 0], [0, 1], [1, 1]], 11: [[0, 0], [1, 0], [1, 1]],
  12: [[0, 0], [1, 0], [0, 1]],
};
function isCurrent(r) { return (r.grid === snap.map.cur || r.safe === snap.map.curSafe) && snap.map.cur >= 0; }
function mapRooms() { return snap.map.rooms.filter(r => r.grid >= 0 && Rooms.shown(r, isCurrent(r))); }
function showRoomTip(r, x, y) {
  const here = isCurrent(r), lines = [here ? ui('current') : roomName(r.type)];
  if (!here) lines.push(r.visited > 0 ? (r.clear ? ui('cleared') : '') : ui('unexplored'));
  tip = { x, y, lines: lines.filter(Boolean), until: performance.now() + 2500 };
  host.buzz(10);
  dirty = true;
}

/* ---- drawing on the map ------------------------------------------------------------------------------------
 * A finger dragged over the map leaves a red pencil line: where the secret room may be, what was left behind. The lines
 * are kept in the map's own cells, so they stay on their rooms when the map grows, and one set for each floor of the run
 * in progress (in the panel's storage: they are there again after closing the app). */
const Doodle = (() => {
  let fit = null, store = null, line = null;     // fit: where the map is now, {x, y, w, h, ox, oy, cw, ch}
  const floorKey = () => [snap.floor.stage, snap.floor.stype, snap.floor.dim].join('.');
  function lines() {
    if (!store || store.seed !== snap.seed) {
      try { store = JSON.parse(localStorage.getItem('doodles')); } catch (e) { store = null; }
      if (!store || store.seed !== snap.seed || !store.floors) store = { seed: snap.seed, floors: {} };
    }
    return store.floors[floorKey()] || (store.floors[floorKey()] = []);
  }
  const save = () => { try { localStorage.setItem('doodles', JSON.stringify(store)); } catch (e) { /* no room: this session only */ } };
  const cell = p => [Math.round((p.x - fit.ox) / fit.cw * 100) / 100, Math.round((p.y - fit.oy) / fit.ch * 100) / 100];
  const inside = p => fit && p.x >= fit.x && p.x < fit.x + fit.w && p.y >= fit.y && p.y < fit.y + fit.h;
  function stroke(pts) {
    ctx.fillStyle = INK_RED;
    let a = null;
    for (const [c, r] of pts) {
      const b = [Math.round(fit.ox + c * fit.cw), Math.round(fit.oy + r * fit.ch)];
      const n = a ? Math.max(1, Math.abs(b[0] - a[0]), Math.abs(b[1] - a[1])) : 1;
      for (let i = 1; i <= n; i++) {
        const x = a ? Math.round(a[0] + (b[0] - a[0]) * i / n) : b[0], y = a ? Math.round(a[1] + (b[1] - a[1]) * i / n) : b[1];
        if (inside({ x, y })) ctx.fillRect(x, y, 2, 2);
      }
      a = b;
    }
  }
  return {
    /** The map is not on the paper: there is nothing to draw on. */
    off() { fit = null; line = null; },
    start(p) {
      if (!inside(p)) return null;
      const all = lines();
      line = [cell(p)];
      if (all.length > 200) all.shift();
      all.push(line);
      const mine = line;
      return {
        move(q) {
          if (!fit || line !== mine) return;
          const c = cell(q), l = mine[mine.length - 1];
          if (Math.hypot((c[0] - l[0]) * fit.cw, (c[1] - l[1]) * fit.ch) >= 2 && mine.length < 600) mine.push(c);
        },
        up() { line = null; save(); },
      };
    },
    draw(x, y, w, h, place) {
      fit = Object.assign({ x, y, w, h }, place);
      const all = lines().filter(l => l.length > 1);
      all.forEach(stroke);
      if (!all.length) return;
      const s = ui('erase'), f = F.tmx || F.pf, sw = f.width(s), sx = x + 2, sy = y - 8;
      f.draw(ctx, s, sx, sy, { color: INK_RED });
      ctx.fillStyle = INK_RED; ctx.fillRect(sx, sy + 11, Math.round(sw), 1);
      hits.push({ x: sx - 6, y: sy - 6, w: sw + 12, h: 24, fn: () => { store.floors[floorKey()] = []; save(); host.buzz(18); } });
    },
  };
})();

/* The floor's map, as big as the paper allows. The game's minimap rooms are plain boxes (a near-black outline round
 * a grey body: 100 visited, 64 not yet, 212 where you are); here they are drawn the same way at whatever whole-pixel
 * size fits, so the map grows with the paper instead of being scaled. The room icons stay the game's own sprites,
 * doubled when the rooms are big enough to hold them. */
const ROOM_COL = { cur: [212, 212, 212], vis: [100, 100, 100], new: [64, 64, 64] };
// where an icon's drawing really is inside its 16 x 16 frame (the sheet keeps them near the top left corner)
function iconBox(name, frame = 0) {
  const key = 'icon:' + name + frame;
  if (bboxCache.has(key)) return bboxCache.get(key);
  if (!Res.image('gfx/ui/minimap_icons.png')) return null;
  const c = document.createElement('canvas'); c.width = c.height = 16;
  A.icons.draw(c.getContext('2d'), name, frame, 0, 0, { still: true });
  const b = bbox(key, c, 0, 0, 16, 16);
  bboxCache.set(key, b);
  return b;
}
function drawMapFit(x0, y0, w, h) {
  const rooms = mapRooms();
  if (!rooms.length) { Doodle.off(); return; }
  const cellsOf = r => Rooms.cells(r.grid, SHAPE_CELLS[r.shape] || [[0, 0]], snap.floor.mirror);
  let minC = 99, minR = 99, maxC = -1, maxR = -1;
  for (const r of rooms) for (const [c, rr] of cellsOf(r)) { minC = Math.min(minC, c); maxC = Math.max(maxC, c); minR = Math.min(minR, rr); maxR = Math.max(maxR, rr); }
  const cols = maxC - minC + 1, rows = maxR - minR + 1;
  // cell size: the game's 9 x 8 proportion, the biggest that fits, never past 4 times the small map
  let cw = Math.min(36, Math.floor((w - 4) / cols), Math.floor(((h - 4) / rows) * 9 / 8));
  cw = Math.max(9, cw);
  const ch = Math.max(8, Math.round(cw * 8 / 9));
  const gap = cw >= 20 ? 2 : 1, line = cw >= 20 ? 2 : 1;
  const ox = Math.round(x0 + (w - cols * cw) / 2 - minC * cw), oy = Math.round(y0 + (h - rows * ch) / 2 - minR * ch);
  const owner = new Map(), boxed = r => Rooms.boxed(r, isCurrent(r));
  rooms.forEach((r, i) => cellsOf(r).forEach(([c, rr]) => owner.set(c + ',' + rr, i)));
  const rect = (c, rr, i, pad) => {
    const same = (dc, dr) => owner.get((c + dc) + ',' + (rr + dr)) === i;
    const l = same(-1, 0) ? 0 : pad, rt = same(1, 0) ? 0 : pad, t = same(0, -1) ? 0 : pad, b = same(0, 1) ? 0 : pad;
    return [ox + c * cw + l, oy + rr * ch + t, cw - l - rt, ch - t - b];
  };
  // shadow on the paper, outline, then the room itself with a lighter top edge
  rooms.forEach((r, i) => {
    if (!boxed(r)) return;
    ctx.fillStyle = 'rgba(42,41,35,0.55)';
    for (const [c, rr] of cellsOf(r)) { const [x, y, ww, hh] = rect(c, rr, i, gap - line); ctx.fillRect(x + 1, y + 1, ww, hh); }
  });
  rooms.forEach((r, i) => {
    if (!boxed(r)) return;
    ctx.fillStyle = 'rgb(5,5,4)';
    for (const [c, rr] of cellsOf(r)) { const [x, y, ww, hh] = rect(c, rr, i, gap - line); ctx.fillRect(x, y, ww, hh); }
  });
  rooms.forEach((r, i) => {
    const col = isCurrent(r) ? ROOM_COL.cur : r.visited > 0 && r.clear ? ROOM_COL.vis : ROOM_COL.new;
    let bx0 = 1e9, by0 = 1e9, bx1 = -1e9, by1 = -1e9;
    for (const [c, rr] of cellsOf(r)) {
      const [x, y, ww, hh] = rect(c, rr, i, gap);
      if (boxed(r)) {
        ctx.fillStyle = `rgb(${col.join(',')})`; ctx.fillRect(x, y, ww, hh);
        if (owner.get(c + ',' + (rr - 1)) !== i) { ctx.fillStyle = `rgb(${col.map(v => Math.min(255, v + 28)).join(',')})`; ctx.fillRect(x, y, ww, 1); }
      }
      bx0 = Math.min(bx0, x); by0 = Math.min(by0, y); bx1 = Math.max(bx1, x + ww); by1 = Math.max(by1, y + hh);
    }
    hits.push({ x: bx0, y: by0, w: bx1 - bx0, h: by1 - by0, fn: () => showRoomTip(r, (bx0 + bx1) / 2, by0) });
    r._box = [bx0, by0, bx1, by1];
  });
  if (A.icons) {
    // the biggest whole scale that leaves the room's own colour around the icon (they are up to 9 x 8 pixels)
    const is = cw - 6 >= 27 && ch - 6 >= 24 ? 3 : cw - 4 >= 18 && ch - 4 >= 16 ? 2 : 1;
    for (const r of rooms) {
      // its kind, and what was left in it: up to four, as on the game's big map; the first in rooms as small as on its little one
      const kind = Rooms.icon(r.type, r.subtype, ROOM_ICON);
      const all = [...(kind && (r.flags & 4 || r.visited > 0) ? [[kind, 0]] : []), ...r.left].filter(([k]) => A.icons.has(k)).slice(0, cw >= 14 ? 4 : 1);
      const boxes = all.map(([k, f]) => iconBox(k, f));
      if (!all.length || !r._box || boxes.some(b => !b)) continue;
      const [bx0, by0, bx1, by1] = r._box;
      let ix = (bx0 + bx1) / 2, iy = (by0 + by1) / 2;
      if (r.shape >= 9 && r.shape <= 12) {       // an L: in the middle of one of its rooms, not on the bend
        const [c, rr] = cellsOf(r)[0], i = rooms.indexOf(r), [x, y, ww, hh] = rect(c, rr, i, gap);
        ix = x + ww / 2; iy = y + hh / 2;
      }
      const n = all.length, iw = cw - 2 * gap, ih = ch - 2 * gap;
      const s = n === 1 ? is : Math.max(1, Math.min(2, ...boxes.map(b => Math.floor(Math.min(iw / 2 / b.w, ih / (n > 2 ? 2 : 1) / b.h)))));
      Left.places(n).forEach(([px, py], k) => {
        // each in its part of the room; where that is smaller than the icon, against the edge rather than over it
        const b = boxes[k], hold = (p, size, len) => { const m = Math.max(0, (len - size) / 2); return Math.max(-m, Math.min(m, (p - .5) * len)); };
        const dx = hold(px, b.w * s, iw), dy = hold(py, b.h * s, ih);
        A.icons.draw(ctx, all[k][0], all[k][1], Math.round(ix + dx - (b.x + b.w / 2) * s), Math.round(iy + dy - (b.y + b.h / 2) * s), { scale: s, still: true });
      });
    }
  }
  Doodle.draw(x0, y0, w, h, { ox, oy, cw, ch });
}

// Pause and Drop press the pad's own buttons (their icons from buttons.png). The middle one is the panel's: with two
// screens the big map is already below, so instead it opens My Stuff, everything you carry with what it does
// (its icon: the map's item icon from minimap_icons).
const PAD_BTN = { pause: [96, 112], drop: [96, 80] };
function drawPadButtons(x0, x1, y) {
  const img = Res.image('gfx/ui/buttons.png');
  const keys = ['pause', 'items', 'drop'], w = (x1 - x0) / keys.length;
  keys.forEach((k, i) => {
    const cx = Math.round(x0 + w * i + w / 2), d = pressed(k) ? 1 : 0;
    const tw = F.pf ? F.pf.width(ui(k)) : 24, bx = Math.round(cx - (18 + tw) / 2);
    if (k === 'items') { if (A.icons) A.icons.draw(ctx, 'IconItem', 0, bx - 6 + d, y - 5 + d, { scale: 2 }); }
    else if (img) ctx.drawImage(img, PAD_BTN[k][0], PAD_BTN[k][1], 32, 16, bx - 8 + d, y - 1 + d, 32, 16);
    hudText(ui(k), bx + 18 + d, y - 1 + d);
    hits.push({ x: bx - 4, y: y - 4, w: tw + 26, h: 22,
                fn: k === 'items' ? () => { pressFx = { what: k, at: performance.now() }; goPage('stuff'); } : () => use(k) });
  });
}

/* ---- a boss fight: the boss instead of the map ------------------------------------------------------------
 * While a boss of the room is alive the middle column shows it the way the game's VS screen does
 * (bossportraits.xml + gfx/ui/boss/versusscreen.anm2): the floor's boss spot, the boss portrait standing on it at
 * its own pivot, its hand-drawn name, and under it the game's boss health bar (gfx/ui/ui_bosshealthbar.png: the bar
 * at y 32-64, the fill strip at y 0-32, white, tinted the bar's red) holding every boss of the room together. */
const SPOT = {   // stage -> stage type -> the floor's boss spot (the names the game's own files use)
  1: ['01_basement', '02_cellar', '13_burning_basement', null, '01x_downpour', '02x_dross'],
  3: ['03_caves', '04_catacombs', '14_drowned_caves', null, '03x_mines', '04x_ashpit'],
  5: ['05_depths', '06_necropolis', '15_dank_depths', null, '05x_mausoleum', '06x_gehenna'],
  7: ['07_womb', '08_utero', '16_scarred_womb', null, '07x_corpse', '07x_corpse'],
  9: ['17_blue_womb'], 10: ['09_sheol', '10_cathedral'], 11: ['11_darkroom', '12_chest'], 12: ['19_void'],
};
function spotSheet() {
  const st = snap.floor.stage, row = SPOT[st] || SPOT[st - 1];
  return 'gfx/ui/boss/bossspot_' + ((row && (row[snap.floor.stype] || row[0])) || '01_basement') + '.png';
}
let bossXml = null;                       // id -> {portrait, name, px, py}
function bossInfo(id) {
  if (!bossXml) {
    bossXml = {};
    Res.text('bossportraits.xml').then(t => {
      const doc = new DOMParser().parseFromString(t, 'text/xml');
      const root = doc.documentElement.getAttribute('root') || 'gfx/ui/boss/';
      for (const b of doc.getElementsByTagName('boss'))
        bossXml[b.getAttribute('id')] = { portrait: root + b.getAttribute('portrait'), name: root + b.getAttribute('nameimage'),
                                         px: +b.getAttribute('pivotX') || 96, py: +b.getAttribute('pivotY') || 132 };
      dirty = true;
    }).catch(() => {});
  }
  return bossXml[id];
}
// The fight lasts until the game calls the room cleared: what the boss leaves behind has to die too.
function bossFight() {
  return snap && snap.floor.roomType === 5 && snap.boss && (snap.boss.list.length > 0 || (!snap.boss.clear && snap.boss.id > 0));
}
const bossBar = { rows: [], last: [], at: 0, trail: -1, seen: false };    // what the bars show, eased toward the real value
function bossOff() { bossBar.rows = []; bossBar.last = []; bossBar.trail = -1; bossBar.seen = false; }
const frac = b => (b.max > 0 ? Math.max(0, Math.min(1, b.hp / b.max)) : 0);
/** The bosses to show: every kind with its own bar (Enhanced Boss Bars), or without that mod all of them in one. */
function bossRows() {
  const l = snap.boss.list;
  if (l.length) { bossBar.last = l; bossBar.seen = true; }
  const now = l.length ? l : bossBar.last.map(b => Object.assign({}, b, { hp: 0 }));   // dead, the room not yet cleared
  if (!now.length || now.every(b => b.bar)) return now.slice(0, 6);
  return [{ hp: now.reduce((a, b) => a + Math.max(0, b.hp), 0), max: now.reduce((a, b) => a + b.max, 0) }];
}
function bossBusy() {
  if (!bossFight()) return false;
  const rows = bossRows();
  return rows.some((b, i) => b.moves || Math.abs((bossBar.rows[i] || 0) - frac(b)) > 0.002)
    || (rows.length > 0 && !rows[0].bar && Math.abs(bossBar.trail - bossBar.rows[0]) > 0.002);
}
let motherCv = null;
function motherHead(por, sw, sh) {
  if (motherCv) return motherCv;
  motherCv = document.createElement('canvas'); motherCv.width = sw; motherCv.height = sh;
  const g = motherCv.getContext('2d');
  g.drawImage(por, Math.round(por.width / 2 - sw / 2), 0, sw, sh, 0, 0, sw, sh);
  const im = g.getImageData(0, 0, sw, sh), d = im.data, F = 18;
  const B = [0, 8, 2, 10, 12, 4, 14, 6, 3, 11, 1, 9, 15, 7, 13, 5];      // 4x4 Bayer
  for (let y = 0; y < sh; y++) for (let x = 0; x < sw; x++) {
    const e = Math.min(Math.min(x, sw - 1 - x) / F, y / 40);   // 0 at the cuts, 1 further in (the bottom is her own edge)
    if (e < 1 && e * 16 <= B[(y & 3) * 4 + (x & 3)]) d[(y * sw + x) * 4 + 3] = 0;
  }
  g.putImageData(im, 0, 0);
  return motherCv;
}
let tintCv = null;
function drawBossBar(x0, y, w, frac, trail) {
  const img = Res.image('gfx/ui/ui_bosshealthbar.png');
  if (!img) return;
  // the bar: its left end (the skull) and right end as they are, the middle stretched
  const L = 30, R = 110, E = 134;
  ctx.drawImage(img, 0, 32, L, 32, x0, y, L, 32);
  ctx.drawImage(img, L, 32, R - L, 32, x0 + L, y, w - L - (E - R), 32);
  ctx.drawImage(img, R, 32, E - R, 32, x0 + w - (E - R), y, E - R, 32);
  // the fill: the white strip, tinted; what was just lost stays a moment in a paler red
  const fx = x0 + 22, fw = w - 22 - (E - 129);
  if (!tintCv) { tintCv = document.createElement('canvas'); tintCv.width = 320; tintCv.height = 32; }
  const strip = (part, color) => {
    const pw = Math.round(fw * part);
    if (pw <= 0) return;
    const g = tintCv.getContext('2d');
    g.globalCompositeOperation = 'source-over'; g.clearRect(0, 0, 320, 32); g.imageSmoothingEnabled = false;
    g.drawImage(img, 22, 0, 107, 32, 0, 0, fw, 32);
    g.globalCompositeOperation = 'source-in'; g.fillStyle = color; g.fillRect(0, 0, 320, 32);
    ctx.drawImage(tintCv, 0, 0, pw, 32, fx, y, pw, 32);
  };
  strip(trail, '#f0a0a0');
  strip(frac, '#c81e1e');
}
/* A bar as Enhanced Boss Bars draws it (its onRender): the bar's back, the fill cut from the right by the life lost, and
 * the piece that closes it; then the boss's icon. The files are that mod's own; x, y is where the fill starts. */
const BAR_MOD = 'mods/enhanced boss bars_2635267643/resources/';
const barAnm = new Map(), barRed = new Map();
function modBar(b, size, x, y, shown) {
  const path = BAR_MOD + (b.anm || 'gfx/ui/bosshp_bars/custom_bosshp.anm2');
  if (!barAnm.has(path)) { barAnm.set(path, null); Anm2.load(path).then(a => { barAnm.set(path, a); dirty = true; }); }
  const an = barAnm.get(path);
  const img = Res.image(BAR_MOD + b.bar);
  if (!an || !img) return;
  let ink = img;
  if (/custom_bosshp_default\.png$/.test(b.bar)) {           // the plain bar is white, coloured by the mod's "vanillaDefault"
    ink = barRed.get(b.bar);
    if (!ink) {
      ink = document.createElement('canvas'); ink.width = img.width; ink.height = img.height;
      const g = ink.getContext('2d');
      g.drawImage(img, 0, 0); g.globalCompositeOperation = 'multiply'; g.fillStyle = 'rgb(204,0,0)'; g.fillRect(0, 0, ink.width, ink.height);
      g.globalCompositeOperation = 'destination-in'; g.drawImage(img, 0, 0);
      barRed.set(b.bar, ink);
    }
  }
  const lost = 100 - Math.min(99, Math.ceil(shown * 100)), pct = Math.floor(size / 120 * 100);
  const part = (name, sheet, dx, crop) => {
    const a = an.anims[name];
    if (!a) return;
    const t = b.moves ? gameT() % a.length : Math.min(lost, a.length - 1);
    for (const l of a.layers) {
      const f = Anm2.at(l.frames, t), w = f ? Math.floor(f.w - crop) : 0;
      if (f && f.vis && w > 0) ctx.drawImage(sheet, f.cx, f.cy, w, f.h, Math.round(x + dx + f.x - f.px), Math.round(y + f.y - f.py), w, f.h);
    }
  };
  const gone = size / 100 * lost;
  part('bg' + pct, img, 0, 0);
  part('charge' + pct, ink, 0, 1 + gone);
  part('endDeco', ink, size - 1 - gone, 0);
  const ic = b.icon && Res.image(BAR_MOD + b.icon);
  if (ic) { const k = Math.min(ic.width, ic.height, 64); ctx.drawImage(ic, 0, 0, k, k, Math.round(x - 7 - k / 2), Math.round(y - k / 2), k, k); }
}
function drawBossPage(px, py, w) {
  const cx = Math.round(px + w / 2);
  const info = bossInfo(snap.boss.id);
  // the floor's boss spot, narrowed to the column (it is a soft patch of floor, it takes the stretch)
  const spot = Res.image(spotSheet());
  const footY = py + 178;
  if (spot) ctx.drawImage(spot, 0, 4, 260, 70, cx - 96, footY - 18, 192, 52);
  if (info) {
    const por = Res.image(info.portrait);
    if (por) {
      if (por.width > 400 && por.height > 400) {       // Mother: her sheet is the head and the hands apart; the head
        const sw = 188, sh = 143;                       // (0-143), its middle, at full size, the cut edges dithered away
        ctx.drawImage(motherHead(por, sw, sh), cx - sw / 2, footY - sh + 12);
      } else {                                          // one 192x192 frame (some sheets hold two side by side)
        ctx.drawImage(por, 0, 0, 192, 192, cx - info.px, footY - info.py, 192, 192);
      }
    }
    const nm = Res.image(info.name);
    const b = nm && bbox(info.name, nm, 0, 0, nm.width, nm.height);
    if (b) ctx.drawImage(nm, b.x, b.y, b.w, b.h, cx - Math.round(b.w / 2), py + 2, b.w, b.h);
  }
  // the bars, eased: down quickly, and on the game's own bar the trail of what was lost after it
  const rows = bossRows(), now = performance.now();
  const dt = Math.min(0.1, (now - (bossBar.at || now)) / 1000); bossBar.at = now;
  bossBar.rows.length = rows.length;
  rows.forEach((b, i) => {
    const f = frac(b), s = bossBar.rows[i];
    bossBar.rows[i] = s == null || s < f ? f : s + (f - s) * Math.min(1, dt * 14);
  });
  if (!rows.length) return;
  if (!rows[0].bar) {
    const s = bossBar.rows[0];
    bossBar.trail = bossBar.trail < s ? s : bossBar.trail + (s - bossBar.trail) * Math.min(1, dt * 3);
    drawBossBar(px + 6, py + 195, w - 12, s, bossBar.trail);
    return;
  }
  // one across; two, half each; more, three to a line
  const per = rows.length < 3 ? rows.length : 3, size = [0, 120, 60, 30][per], lines = Math.ceil(rows.length / per), cell = w / per;
  rows.forEach((b, i) => {
    const line = Math.floor(i / per), inLine = Math.min(per, rows.length - line * per);
    const x = px + (w - inLine * cell) / 2 + (i % per) * cell + (cell - size) / 2 + 5;
    modBar(b, size, Math.round(x), py + 211 + Math.round((line - (lines - 1) / 2) * 20), bossBar.rows[i]);
  });
}

/* ---- a card on the paper -----------------------------------------------------------------------------------
 * What Isaac is standing by (in a treasure room, the nearest pedestal from anywhere), or a thing of his touched on the
 * panel: its picture, its name, its quality in stars, what it costs and what it does (tell.js). What the game hides stays hidden. */
let glintBox = null;                        // where the item is drawn, for deco.js's glints
// what it costs, as the shop writes it: coins, or the devil's hearts (the frames of the shop item's "Hearts")
const PRICE_HEARTS = { '-1': 0, '-2': 1, '-3': 2, '-4': 3, '-6': 4, '-7': 5, '-8': 6, '-9': 7 };
function drawPrice(price, cx, y) {
  if (price > 0 && A.pickups) {
    const s = String(price), w = F.tm.width(s);
    F.tm.draw(ctx, s, cx - (w + 16) / 2, y + 2, { color: INK });
    drawAnmIdx(A.pickups, 'Idle', 0, Math.round(cx - (w + 16) / 2 + w + 1), y);
  } else if (PRICE_HEARTS[price] != null && A.shop) {
    drawAnmIdx(A.shop, 'Hearts', PRICE_HEARTS[price], Math.round(cx), y + 8);
  }
}
/** The picture of a card, twice its size, in the 64 x 64 at x, y. False: it has none (a machine, a beggar). */
function drawPicture(c, x, y) {
  if (c.kind === 'c') return sprite(c.id ? itemPath(c.gfx) : 'gfx/items/collectibles/questionmark.png', x, y, { s: 2 }) || true;
  if (c.kind === 't') return sprite(itemPath(c.gfx, 'trinket'), x, y, { s: 2 }) || true;
  if (c.kind === 'k' || c.kind === 'p') { drawPocketIcon({ kind: c.kind === 'k' ? 'card' : 'pill', id: c.id }, x + 32, y + 32, 2); return true; }
  if (c.kind === 'curse') { drawAnmIdx(A.mapicons, 'curses', c.id, x + 32, y + 32, { scale: 3 }); return true; }
  return false;
}
function drawCard(px, py, c, mine) {
  drawMapPaper(px, py);
  if (!F.up) return;
  const x = px + 14, w = MAP_PAPER.w - 30, hidden = c.kind === 'c' && !c.id;
  const { desc, set, quality } = hidden ? { desc: '', set: '', quality: -1 } : describe(c, (mine && c.kind !== 'curse' && About.of(c.key)) || {});
  const name = hidden ? '???' : (plainName(c.name) || (c.kind === 'p' ? ui('unknownPill') : '')).toUpperCase();
  const pictured = c.kind !== 'o';
  // the picture, its name and quality beside it; a name with a word too long for that goes over it, on the paper's
  // whole width
  const nx = x + 62, nw = w - 62;
  const wide = !pictured || name.split(/\s+/).some(t => F.up.width(t) > nw);
  let top = py + 10, ny = wide ? py + 14 : py + 20;
  for (const line of F.up.wrap(name, wide ? w : nw).slice(0, 3)) {
    F.up.draw(ctx, line, wide ? x + w / 2 : nx + nw / 2, ny, { align: 0.5, color: INK }); ny += 14;
  }
  if (wide) { top = ny - 2; ny = top + 20; }
  if (pictured) drawPicture(c, x - 4, top);
  if (c.kind === 'c' && !hidden && !mine) glintBox = [x, top + 2, 56, 56];
  const priced = c.price > 0 || PRICE_HEARTS[c.price] != null, mid = nx + nw / 2, rated = !hidden && quality >= 0;
  if (rated) drawQuality(quality, mid, ny + 2);
  if (priced) drawPrice(c.price, pictured ? mid : x + w / 2, ny + (rated ? 15 : 4));
  const y = top + (pictured ? 72 : priced ? 44 : 14), key = c.key || c.kind + c.id;
  const n = hidden ? 1 : drawPages(key, set, desc, x, y, w - 2, py + MAP_PAPER.h - 20 - y);
  // a touch turns the page; after the last one, what was touched to be read is put away
  if (mine || n > 1) hits.push({ x: px, y: py, w: MAP_PAPER.w, h: MAP_PAPER.h, fn: () => {
    if (mine && (turned.key !== key || turned.n % n === n - 1)) look(c); else turnPage(key);
  } });
}

// everything over the floor goes on its own layer, so that the air can move under it without drawing it again
let uiCv = null;
// the rooms whose floor is lit differently (deco.js): a boss room, a treasure room
function roomMood() {
  if (!snap) return null;
  return snap.floor.roomType === 5 ? 'boss' : snap.floor.roomType === 4 ? 'treasure' : null;
}
function drawRoomPage() {
  Deco.draw(ctx, backdropFor(), roomMood());
  if (!uiCv) { uiCv = document.createElement('canvas'); uiCv.width = LW; uiCv.height = LH; }
  const screen = ctx;
  ctx = uiCv.getContext('2d');
  ctx.setTransform(1, 0, 0, 1, 0, 0); ctx.globalAlpha = 1; ctx.imageSmoothingEnabled = false;
  ctx.clearRect(0, 0, LW, LH);
  try { drawRoomUi(); } finally { ctx = screen; }
  ctx.drawImage(uiCv, 0, 0);
  Deco.over(ctx, roomMood(), glintBox);
}
/** The room again, with the panel as it was last drawn: only the air has moved. */
function layRoom() {
  Deco.draw(ctx, backdropFor(), roomMood());
  ctx.drawImage(uiCv, 0, 0);
  Deco.over(ctx, roomMood(), glintBox);
}
// the Curse of the Lost takes the map away; the paper is blank but for the curse
function drawLost(px, py) {
  if (!A.mapicons || !F.up) return;
  const cx = Math.round(px + MAP_PAPER.w / 2), cy = py + 74;
  drawAnmIdx(A.mapicons, 'curses', 2, cx, cy, { scale: 3 });
  const name = Strings.get('#CURSE_OF_THE_LOST_NAME').toUpperCase();
  F.up.wrap(name, MAP_PAPER.w - 40).forEach((l, i) => F.up.draw(ctx, l, cx, cy + 34 + i * 14, { align: 0.5, color: INK }));
}

// Jacob and Esau, or people playing together: whose things these are, under the stats; a touch shows the next one
function drawPlayerTab(x, y) {
  if (snap.players < 2) return;
  hudText('\u2190 ' + snap.pname + ' \u2192', x + 40, y + 3, { align: 0.5 });
  hits.push({ x, y: y - 4, w: 80, h: 22, fn: () => { host.player((snap.view + 1) % snap.players); host.buzz(12); } });
}

/* The time, and what it still opens: the Boss Rush, by beating Mom before its hour, and then the way to Hush, by beating
 * Mom's Heart before the other; each with its mark (completion_widget.png: the star, Hush) and the time left. */
function drawClock(cx, y) {
  const s = (Strings.has('MINIMAP_TIME_LABEL') ? Strings.get('MINIMAP_TIME_LABEL') + ' ' : '') + fmtTime(snap.time);
  const g = snap.goals, t = snap.time, left = g.rush > t ? g.rush - t : g.hush > t ? g.hush - t : 0;
  const img = left && Res.image('gfx/ui/completion_widget.png');
  if (!img || !F.tm) { text('tm', s, cx, y, { align: 0.5, color: INK }); return; }
  const l = fmtTime(left), w = F.tm.width(s), x = Math.round(cx - (w + 26 + F.tm.width(l)) / 2);
  text('tm', s, x, y, { color: INK });
  ctx.drawImage(img, g.rush > t ? 80 : 128, 112, 16, 16, x + w + 8, y - 2, 16, 16);
  text('tm', l, x + w + 26, y, { color: left < 1800 ? INK_RED : INK });
}

function drawRoomUi() {
  // left band: active (big), the pause screen's plain sheet with what you carry, then the stats
  drawActiveBig(4, 2);
  drawCarryNote(3, 60);
  drawStatsAll(6, 130, 14);
  drawPlayerTab(4, 250);
  // the middle: the floor's name, and on the deeds paper its map, the time and the curses; or a card, or the boss
  const px = 87 + Math.floor((LW - MINW) / 2), py = 22 + Math.floor((LH - MINH) / 2), fight = bossFight();
  glintBox = null;
  titleText(Strings.get(snap.floor.name) || snap.floor.name, px + MAP_PAPER.w / 2, py - 17, { align: 0.5 });
  if (!fight) bossOff();
  if (focus || fight || snap.card) Doodle.off();
  if (focus) drawCard(px, py, focus, true);
  else if (fight) drawBossPage(px, py, MAP_PAPER.w);
  else if (snap.card) drawCard(px, py, snap.card, false);
  else {
    drawMapPaper(px, py);
    if (snap.floor.curses & 4) { Doodle.off(); drawLost(px, py); } else drawMapFit(px + 12, py + 14, MAP_PAPER.w - 26, MAP_PAPER.h - 46);
    drawClock(px + MAP_PAPER.w / 2, py + MAP_PAPER.h - 27);
    drawCurseIcons(px + MAP_PAPER.w - 24, py + 9);
  }
  drawSecondActive(70, 0);
  // right band
  drawPocketBig(LW - 19, 2);
  drawItemColumn3(LW - 33, 58, LH - 4);
  drawPadButtons(px + 5, px + MAP_PAPER.w - 1, LH - 17);
}
