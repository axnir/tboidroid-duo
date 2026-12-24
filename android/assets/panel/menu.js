/* TboiDroid Duo, Copyright (C) 2026 espi0207 <https://github.com/espi0207/tboidroid-duo>
 * SPDX-License-Identifier: GPL-3.0-only */
'use strict';
/* TboiDroid Duo: the lower screen out of a run, on the main menu's wall of doodles.
 *   title    nothing of anyone's: no file has been chosen yet
 *   marks    every character with the bosses beaten (the game's own completion paper), normal and tainted; while the
 *            file is being chosen, those of the one under the cursor
 *   diary    the last runs, and the save's own totals
 *   choosing on the character page: who is under the cursor, their birthright, who they have not beaten yet; how to
 *            unlock them, if they still are not
 * All of it is read from the save file the game keeps (persistentgamedataN.dat, never written here), but for the diary,
 * which the panel notes down while you play (its own storage). */

/* ---- the save file ------------------------------------------------------------------------------------------
 * "ISAACNGSAVE10R  ", a checksum, then chunks: type, bytes, count (u32 each) and the data. Chunk 1: a byte for each
 * achievement; chunk 2: the counters (i32), the completion marks among them, 0 no, 1 beaten, 2 beaten on hard. Where each
 * mark lives: github.com/jamesthejellyfish/isaac-save-edit-script (MIT). */
const Save = (() => {
  const NORMAL = [0, 1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 13, 14, 15, 16, 18, 19];
  const TAINTED = [21, 22, 23, 24, 25, 26, 27, 28, 29, 30, 31, 32, 33, 34, 35, 36, 37];
  // the marks, in the file's order: the layer of completion_widget.anm2, and the game's name for the boss
  const MARKS = [['Heart', 'MOMS_HEART'], ['Cross', 'ISAAC'], ['UpsideDownCross', 'SATAN'], ['Star', 'Boss Rush'], ['Polaroid', 'BLUEBABY_NAME'],
    ['Negative', 'THE_LAMB'], ['MegaSatan', 'MEGA_SATAN'], ['Greed', 'ULTRA_GREED'], ['Hush', 'HUSH'], [null, 'DELIRIUM'],
    ['Knife', 'MOTHER'], ['DadsNote', 'THE_BEAST']];
  const JUMP = [{ 5: 0x14, 8: 0x3C, 9: 0x3B0, 10: 0x50 }, { 8: 0x04, 9: 0x37C, 10: 0x84 }, { 8: 0x4C, 9: 0x3C, 10: 0x3C }];
  let data = null, slot = -1, raw = '';
  function parse(b64) {
    if (!b64) return null;
    const s = atob(b64), d = new DataView(new ArrayBuffer(s.length));
    for (let i = 0; i < s.length; i++) d.setUint8(i, s.charCodeAt(i));
    if (!s.startsWith('ISAACNGSAVE10R')) return null;
    const out = { ach: null, counts: null };
    for (let p = 0x14, k = 0; p + 12 <= s.length && k < 12; k++) {
      const type = d.getUint32(p, true), n = d.getUint32(p + 8, true);
      p += 12;
      if (type === 1 && p + n <= s.length) { out.ach = new Uint8Array(d.buffer, p, n); p += n; }
      else if (type === 2 && p + n * 4 <= s.length) { out.counts = new DataView(d.buffer, p, n * 4); break; }
      else break;
    }
    return out.ach && out.counts ? out : null;
  }
  return {
    NORMAL, TAINTED, MARKS,
    /** Reads a slot's file. False: it is the same as it was. */
    use(n) {
      let b = '';
      try { b = host.save(n) || ''; } catch (e) { /* none */ }
      if (n === slot && b === raw) return false;
      slot = n; raw = b;
      try { data = parse(b); } catch (e) { data = null; }
      return true;
    },
    get ok() { return !!data; },
    get slot() { return slot; },
    count(i) { return data && (i + 1) * 4 <= data.counts.byteLength ? data.counts.getInt32(i * 4, true) : 0; },
    secrets() { return data ? data.ach.reduce((a, v, i) => a + (i > 0 && v ? 1 : 0), 0) : 0; },
    achieved(i) { return !data || !(i > 0) || !!data.ach[i]; },
    /** The twelve marks of a character (its PlayerType): 0, 1 or 2 each; null if it has none of its own. */
    marks(type) {
      const c = NORMAL.indexOf(type) >= 0 ? NORMAL.indexOf(type) : TAINTED.indexOf(type) >= 0 ? 17 + TAINTED.indexOf(type) : -1;
      if (!data || c < 0) return null;
      const [base, step, jump] = c < 14 ? [0x6C + c * 4, 56, JUMP[0]] : c === 14 ? [0x32C, 4, JUMP[1]] : [0x31C + c * 4, 76, JUMP[2]];
      const out = [];
      for (let i = 0, at = base; i < 12; i++) {
        const v = at + i * step + 4 <= data.counts.byteLength ? data.counts.getInt32(at + i * step, true) : 0;
        out.push(v > 0 ? Math.min(2, v) : 0);
        at += jump[i] || 0;
      }
      return out;
    },
  };
})();

/* ---- the characters: players.xml ---------------------------------------------------------------------------- */
const Players = (() => {
  const all = new Map();
  Res.text('players.xml').then(t => {
    if (!t) return;
    const root = new DOMParser().parseFromString(t, 'text/xml').documentElement;
    for (const p of root.getElementsByTagName('player')) {
      const a = k => p.getAttribute(k) || '';
      all.set(+a('id'), { name: a('name'), birthright: a('birthright'), achievement: +a('achievement') || 0,
        portrait: (root.getAttribute('portraitroot') || '') + a('portrait') });
    }
    dirty = true;
  }).catch(() => {});
  return {
    get: id => all.get(id) || null,
    /** Their portraits, asked for ahead, so that going from one to the next shows it at once. */
    portraits() { for (const p of all.values()) if (p.portrait) Res.image(p.portrait); },
  };
})();
/** A character's head, 32 x 32, from the co-op menu. */
function drawHead(type, x, y, alpha) {
  const a = A.heads && A.heads.anims.Main, i = type >= 21 ? type : type + 1;
  if (!a) return;
  for (const l of a.layers) {
    const f = l.frames.length > 1 && l.frames[i], img = f && Res.image(A.heads.sheets[A.heads.layerSheet[l.id]]);
    if (!img) continue;
    ctx.save(); if (alpha != null) ctx.globalAlpha = alpha;
    ctx.drawImage(img, f.cx, f.cy, f.w, f.h, x, y, f.w, f.h); ctx.restore();
    return;
  }
}

/* ---- the diary: a line for each run, noted while it is played ------------------------------------------------- */
const Journal = (() => {
  const KEEP = 40;
  let runs = [];
  try { const r = JSON.parse(localStorage.getItem('diary')); if (Array.isArray(r)) runs = r; } catch (e) { /* none yet */ }
  let cur = null, saved = 0;
  const store = () => { try { localStorage.setItem('diary', JSON.stringify(runs)); } catch (e) { /* not kept */ } saved = performance.now(); };
  return {
    /** One snapshot of the run in progress. */
    note(s) {
      if (!s.seed || !(s.time > 0)) return;
      const slot = Math.max(1, Menu.slot());
      if (!cur || cur.seed !== s.seed || cur.slot !== slot || s.time + 300 < cur.time) {
        cur = runs[0] && runs[0].seed === s.seed && runs[0].slot === slot && !runs[0].end && s.time + 300 >= runs[0].time ? runs[0] : null;
        if (!cur) {
          if (runs[0] && !runs[0].end) runs[0].end = runs[0].dead ? 'died' : 'quit';     // begun again before it ended
          cur = { seed: s.seed, slot, day: Date.now() };
          runs.unshift(cur);
          runs.length = Math.min(runs.length, KEEP);
        }
      }
      const before = cur.floor + cur.items + cur.dead;
      Object.assign(cur, { time: s.time, floor: s.floor.name, items: s.items.length, dead: s.dead, hard: s.difficulty % 2 === 1 });
      if (s.view === s.own) cur.who = s.ptype;
      if (before !== cur.floor + cur.items + cur.dead || performance.now() - saved > 10000) store();
    },
    leave() { cur = null; store(); },
    /** The runs, newest first. The game deletes a run's file when it ends: the last one goes on, or it does not. */
    list(slot) {
      const r = runs[0];
      if (r && !r.end && !cur && !host.running(r.slot)) { r.end = r.dead ? 'died' : 'won'; store(); }
      return runs.filter(x => !slot || x.slot === slot);
    },
  };
})();

/* ---- the pages ---------------------------------------------------------------------------------------------- */
const Menu = (() => {
  const TITLE = 1, FILES = 2;                                 // the game's screens
  let screen = 0, slot = 0, who = -1;
  // on the page of the files, one can be deleted or copied without leaving it
  setInterval(() => { if (screen === FILES && Save.use(slot)) dirty = true; }, 1000);
  let tab = 'marks', tainted = false, picked = -1, top = 0;

  /* The collection menu's sheet ("STUFF I FOUND"), at any size: its corners, its edges repeated from clean stretches (no
   * title, no doodles), its paper colour inside, and the pin it hangs from. */
  const P = { f: 'gfx/ui/main menu/CollectionMenu.png', c: 10, l: 3, t: 10, r: 383, b: 185,
    top: [130, 120], bottom: [80, 200], left: [58, 60], right: [74, 24], pin: [103, 3, 22, 18], paper: 'rgb(233,218,223)' };
  function sheet(x, y, w, h) {
    const img = Res.image(P.f), c = P.c;
    if (!img) return;
    ctx.fillStyle = P.paper;
    ctx.fillRect(x + c, y + c, w - 2 * c, h - 2 * c);
    const run = (n, len, f) => { for (let i = 0; i < n; i += len) f(i, Math.min(len, n - i)); };
    run(w - 2 * c, P.top[1], (i, n) => ctx.drawImage(img, P.top[0], P.t, n, c, x + c + i, y, n, c));
    run(w - 2 * c, P.bottom[1], (i, n) => ctx.drawImage(img, P.bottom[0], P.b - c, n, c, x + c + i, y + h - c, n, c));
    run(h - 2 * c, P.left[1], (i, n) => ctx.drawImage(img, P.l, P.left[0], c, n, x, y + c + i, c, n));
    run(h - 2 * c, P.right[1], (i, n) => ctx.drawImage(img, P.r - c, P.right[0], c, n, x + w - c, y + c + i, c, n));
    ctx.drawImage(img, P.l, P.t, c, c, x, y, c, c);
    ctx.drawImage(img, P.r - c, P.t, c, c, x + w - c, y, c, c);
    ctx.drawImage(img, P.l, P.b - c, c, c, x, y + h - c, c, c);
    ctx.drawImage(img, P.r - c, P.b - c, c, c, x + w - c, y + h - c, c, c);
    const [px, py, pw, ph] = P.pin;
    ctx.drawImage(img, px, py, pw, ph, x + Math.round((w - pw) / 2), y - 6, pw, ph);
  }

  /** The game's completion paper with a character's marks; red ones were beaten on hard. */
  function paper(marks, x, y) {
    const im = Res.image('gfx/ui/completion_widget.png'), a = A.widget && A.widget.anims.Idle;
    if (!im || !a) return;
    a.layers.forEach(l => {
      const name = A.widget.layerName[l.id];
      let f;
      if (name === 'Paper') f = l.frames[marks[9]];                             // Delirium's mark is the paper itself
      else { const k = Save.MARKS.findIndex(m => m[0] === name); f = k >= 0 && marks[k] ? l.frames[marks[k]] : null; }
      if (f) ctx.drawImage(im, f.cx, f.cy, f.w, f.h, x + f.x - f.px, y + f.y - f.py, f.w, f.h);
    });
  }
  const bossName = k => (Strings.has(k) ? Strings.get(k) : k);
  /** The bosses still to beat, in ink; what does not fit is counted. */
  function toBeat(marks, x, y, w, h) {
    const left = Save.MARKS.filter((m, i) => !marks[i]).map(m => bossName(m[1]));
    ink(ui(left.length ? 'left' : 'allDone'), x, y, { color: INK_SOFT });
    if (!left.length) return;
    const lines = (F.tmx || F.pf).wrap(left.join(', '), w), fit = Math.max(1, Math.floor((h - 12) / 11));
    lines.slice(0, fit).forEach((l, i) => ink(i === fit - 1 && lines.length > fit ? l + '…' : l, x, y + 12 + i * 11));
  }

  /** A locked character: how to unlock them, in place of the bosses. The next free line. */
  function toUnlock(type, pl, x, y, w) {
    const f = F.tmx || F.pf;
    for (const l of f.wrap(ui('locked'), w)) { ink(l, x, y, { color: INK_RED }); y += 11; }
    y += 5;
    for (const l of f.wrap(howToUnlock(type, plainName(pl.name)), w)) { ink(l, x, y); y += 11; }
    return y;
  }

  /** Words to touch, underlined, like the ones in the port's own menu. */
  function link(s, x, y, align, on, fn) {
    const f = F.tmx || F.pf;
    if (!f) return;
    const w = Math.round(f.width(s)), lx = Math.round(x - w * align);
    f.draw(ctx, s, lx, y, { color: on ? INK_RED : INK });
    ctx.fillStyle = on ? INK_RED : INK_SOFT; ctx.fillRect(lx, y + 13, w, 1);
    hits.push({ x: lx - 8, y: y - 9, w: w + 16, h: 32, fn: () => { host.buzz(12); fn(); } });
  }

  function drawMarks(x0, y0) {
    const list = tainted ? Save.TAINTED : Save.NORMAL;
    if (!list.includes(picked)) picked = list[0];
    sheet(x0 + 5, y0 + 10, 184, 218);
    ink((screen === FILES ? ui('file') + ' ' + slot + (tainted ? ' - ' : '') : '') + (tainted ? ui('tainted') : screen === FILES ? '' : ui('marks')), x0 + 97, y0 + 22, { align: 0.5, color: INK_SOFT });
    list.forEach((type, i) => {
      const row = Math.floor(i / 5), inRow = row === 3 ? list.length - 15 : 5;
      const x = x0 + 97 - inRow * 17 + (i % 5) * 34, y = y0 + 33 + row * 44, m = Save.marks(type) || [], pl = Players.get(type);
      const open = !pl || Save.achieved(pl.achievement), n = m.filter(Boolean).length;
      if (type === picked) { ctx.fillStyle = 'rgba(58,42,37,0.14)'; ctx.fillRect(x, y - 1, 34, 44); }
      drawHead(type, x + 1, y, open ? 1 : 0.3);
      ink(n + '/12', x + 17, y + 32, { align: 0.5, color: n === 12 ? INK_RED : n ? INK : INK_SOFT });
      hits.push({ x, y, w: 34, h: 44, fn: () => { picked = type; host.buzz(8); } });
    });
    const pl = Players.get(picked), m = Save.marks(picked), x = x0 + 196, w = 108;
    if (!pl || !m || !F.up) return;
    const locked = !Save.achieved(pl.achievement);              // no marks then: the words take their place
    if (!locked) paper(m, x + 6, y0 + 9);
    let y = y0 + (locked ? 14 : 106);
    const n = nameLines(plainName(pl.name).toUpperCase(), w);
    for (const l of n.lines) { n.f.draw(ctx, l, x + w / 2, y, { align: 0.5, color: INK }); y += n.lh; }
    if (locked) toUnlock(picked, pl, x, y + 5, w);
    else toBeat(m, x, y + 5, w, y0 + 228 - y - 5);
  }

  /** Before a file is chosen: Isaac, and nobody's progress. */
  function drawTitle(x0, y0) {
    const pl = Players.get(0), im = pl && Res.image(pl.portrait);
    if (im) ctx.drawImage(im, 0, 0, Math.min(144, im.width), Math.min(144, im.height), x0 + 155 - 72, y0 + 52, Math.min(144, im.width), Math.min(144, im.height));
  }

  const floorName = n => Strings.get(n) || n;
  function drawDiary(x0, y0) {
    sheet(x0 + 5, y0 + 10, 300, 218);
    const f = F.tmx || F.pf;
    if (!f) return;
    let y = y0 + 24;
    if (Save.ok && screen !== 9) {
      // the save's own totals (the game's page of them, on the top screen, already has them)
      const s = [ui('secrets') + ' ' + Save.secrets(), ui('deaths') + ' ' + Save.count(COUNT.deaths), ui('streak') + ' ' + Save.count(COUNT.streak)];
      s.forEach((t, i) => ink(t, x0 + 20 + i * 135, y, { align: i / 2, color: INK_SOFT }));
      y += 15;
    }
    const all = Journal.list(slot), fit = 5;
    if (!all.length) { f.wrap(ui('noRuns'), 220).forEach((l, i) => ink(l, x0 + 155, y + 60 + i * 11, { align: 0.5, color: INK_SOFT })); return; }
    top = Math.max(0, Math.min(top, all.length - fit));
    all.slice(top, top + fit).forEach((r, i) => {
      const yy = y + i * 35, pl = Players.get(r.who);
      if (i) { ctx.fillStyle = 'rgba(58,42,37,0.18)'; ctx.fillRect(x0 + 18, yy - 1, 274, 1); }
      drawHead(r.who, x0 + 14, yy);
      ink(pl ? plainName(pl.name) : '', x0 + 50, yy + 5);
      ink(floorName(r.floor) + (r.hard ? ' (' + ui('hard') + ')' : ''), x0 + 50, yy + 17, { color: INK_SOFT });
      ink(r.end ? ui(r.end) : ui('current'), x0 + 290, yy + 5, { align: 1, color: r.end === 'died' ? INK_RED : INK });
      const d = new Date(r.day);
      ink(d.getDate() + '/' + (d.getMonth() + 1) + '   ' + fmtTime(r.time), x0 + 290, yy + 17, { align: 1, color: INK_SOFT });
    });
  }

  function drawChoosing(x0, y0) {
    const pl = who >= 0 ? Players.get(who) : null, m = who >= 0 ? Save.marks(who) : null;
    if (!F.up) return;
    if (!pl) {                                            // Random: anyone
      sprite('gfx/items/collectibles/questionmark.png', x0 + 155 - 48, y0 + 74, { s: 3 });
      return;
    }
    const im = Res.image(pl.portrait);
    if (im) ctx.drawImage(im, 0, 0, Math.min(144, im.width), Math.min(144, im.height), x0 - 3, y0 + 46, Math.min(144, im.width), Math.min(144, im.height));
    const n = nameLines(plainName(pl.name).toUpperCase(), 136);
    n.lines.forEach((l, i) => n.f.draw(ctx, l, x0 + 69, y0 + 24 + i * n.lh, { align: 0.5, color: INK }));
    sheet(x0 + 138, y0 + 12, 167, 214);
    const x = x0 + 152, w = 140;
    let y = y0 + 28;
    const f = F.tmx || F.pf;
    const locked = !Save.achieved(pl.achievement);
    if (locked) y = toUnlock(who, pl, x, y, w) + 8;
    ink(ui('birthright'), x, y, { color: INK_SOFT }); y += 12;
    f.wrap(plainName(pl.birthright), w).slice(0, 3).forEach(l => { ink(l, x, y); y += 10; });
    y += 8;
    const last = Journal.list(slot).find(r => r.who === who);
    if (last) {
      ink(ui('lastRun'), x, y, { color: INK_SOFT }); y += 12;
      f.wrap(floorName(last.floor) + ', ' + fmtTime(last.time), w).slice(0, 2).forEach(l => { ink(l, x, y); y += 10; });
      y += 8;
    }
    if (m && !locked) toBeat(m, x, y, w, y0 + 216 - y);
  }

  return {
    slot: () => slot,
    set(s, n, w) {
      // until a file is chosen, the last one that was
      if (n) try { localStorage.setItem('slot', n); } catch (e) { /* the first, then */ }
      else n = Math.max(1, Math.min(3, +localStorage.getItem('slot') || 1));
      if (s !== screen || n !== Save.slot) Save.use(n);
      if (s === 3 && screen !== 3) Players.portraits();
      screen = s; slot = n; who = w;
    },
    start(p) {
      if (screen === 5 || tab !== 'diary') return null;
      const from = top, y = p.y;
      return { move(q) { top = from - Math.round((q.y - y) / 35); } };
    },
    draw() {
      drawWall();
      if (!F.tmx && !F.pf) return;
      const x0 = Math.floor((LW - MINW) / 2), y0 = Math.floor((LH - MINH) / 2);
      if (screen === 5 && who !== -1) { drawChoosing(x0, y0); return; }
      const y = y0 + 240, out = () => { if (host.menu) link(ui('options'), x0 + 300, y, 1, false, () => host.menu()); };
      if (screen <= TITLE) { drawTitle(x0, y0); out(); return; }
      const marks = tab === 'marks' && Save.ok;
      if (marks) drawMarks(x0, y0); else drawDiary(x0, y0);
      if (Save.ok) {
        link(marks ? ui(tainted ? 'untainted' : 'tainted') : ui('marks'), x0 + 14, y, 0, false,
          () => { if (marks) tainted = !tainted; else tab = 'marks'; });
        if (marks) link(ui('diary'), x0 + 122, y, 0.5, false, () => { tab = 'diary'; top = 0; });
      }
      // the way back to the port's start menu, for when the icon opens the game straight away
      out();
    },
  };
})();
// places in the save's counters (the game's EventCounter)
const COUNT = { deaths: 10, streak: 23 };
