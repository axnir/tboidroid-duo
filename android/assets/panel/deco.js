/* TboiDroid Duo, Copyright (C) 2026 espi0207 <https://github.com/espi0207/tboidroid-duo>
 * SPDX-License-Identifier: GPL-3.0-only */
/* TboiDroid Duo: the lower screen's backdrop: the floor you are on, seen from the same place as the top screen.
 *
 * Floor and walls are the game's own backdrop art, joined the way the game joins a room (one corner quarter per
 * corner, each corner a different variant of the sheet, so the two sides are not a mirror of each other). The walls
 * frame the panel; the title and the buttons sit on them. A lamp lights the map in dithered steps, and each floor has
 * its own air: embers, drips, water, a heartbeat, light from above, eyes in the dark. Built once per floor; only the
 * air moves, and it stands still with prefers-reduced-motion. */
'use strict';

const Deco = (() => {
  let W = LW, H = LH, HW = W / 2, HH = H / 2;
  const QW = 234, QH = 156, WALL = 52;          // the sheet's corner quarter, and where its wall ends
  const SIDE = 10, TOP = 20;                    // how much of the wall shows at the sides, and above and below
  const BAYER = [0, 8, 2, 10, 12, 4, 14, 6, 3, 11, 1, 9, 15, 7, 13, 5];
  const dith = (x, y) => (BAYER[(y & 3) * 4 + (x & 3)] + 0.5) / 16;
  const cache = new Map();
  const layer = (w = W, h = H) => { const c = document.createElement('canvas'); c.width = w; c.height = h; return c; };

  const AIR = {
    1: 'dust', 2: 'dust', 3: 'embers', 4: 'drips', 5: 'drips', 6: 'water', 31: 'water', 45: 'water', 32: 'drips', 46: 'embers',
    7: 'dust', 8: 'dust', 9: 'drips', 33: 'embers', 47: 'embers', 10: 'heart', 11: 'heart', 12: 'heart', 13: 'heart',
    34: 'heart', 43: 'heart', 44: 'heart', 14: 'embers', 15: 'holy', 16: 'eyes', 17: 'holy',
  };

  function build(b) {
    if (cache.has(b.gfx)) return cache.get(b.gfx);
    const img = Res.image(b.gfx);
    if (!img) return null;
    const cv2 = layer(), g = cv2.getContext('2d', { willReadFrequently: true });
    g.imageSmoothingEnabled = false;
    // floor under everything (some variants are walls only)
    for (let ty = 0, ry = 0; ty < H; ty += 80, ry++) for (let tx = 0, rx = 0; tx < W; tx += 160, rx++) {
      g.save(); g.translate(tx + (rx % 2 ? 160 : 0), ty + (ry % 2 ? 80 : 0)); g.scale(rx % 2 ? -1 : 1, ry % 2 ? -1 : 1);
      g.drawImage(img, 60, 60, 160, 80, 0, 0, 160, 80); g.restore();
    }
    // the four corners
    const ox = WALL - SIDE, oy = WALL - TOP, have = QH - oy;   // rows a quarter gives us below its cut
    const n = Math.max(1, Math.min(b.variants || 1, 2 * Math.floor(img.height / QH)));
    [[0, 0], [1, 0], [0, 1], [1, 1]].forEach(([fx, fy], i) => {
      const v = i % n, vx = (v % 2) * QW, vy = Math.floor(v / 2) * QH;
      g.save(); g.translate(fx ? W : 0, fy ? H : 0); g.scale(fx ? -1 : 1, fy ? -1 : 1);
      // the walls go on past the quarter's end to the middle of the screen
      const wide = Math.min(HW, QW - ox), tall = Math.min(HH, have);
      for (let y = tall; y < HH; y += 40) { const k = Math.min(40, HH - y); g.drawImage(img, vx + ox, vy + QH - 40, SIDE + 4, k, 0, y, SIDE + 4, k); }
      for (let x = wide; x < HW; x += 60) { const k = Math.min(60, HW - x); g.drawImage(img, vx + QW - 60, vy + oy, k, TOP + 4, x, 0, k, TOP + 4); }
      g.drawImage(img, vx + ox, vy + oy, wide, tall, 0, 0, wide, tall);
      g.restore();
    });
    // the lamp over the map: four dithered steps; a floor that is already dark is hardly dimmed
    const d = g.getImageData(0, 0, W, H), a = d.data;
    let lum = 0, cnt = 0;
    for (let y = 130; y < 230; y += 3) for (let x = 60; x < 90; x += 3) { const k = (y * W + x) * 4; lum += 0.3 * a[k] + 0.59 * a[k + 1] + 0.11 * a[k + 2]; cnt++; }
    lum /= cnt;
    const low = lum < 30 ? 0.9 : lum < 55 ? 0.66 : 0.5, steps = [1, 1 - (1 - low) * 0.35, 1 - (1 - low) * 0.7, low];
    const gain = lum < 30 ? 1.7 : lum < 45 ? 1.25 : 1;       // the darkest floors, lit enough to read their stones
    for (let y = 0, i = 0; y < H; y++) for (let x = 0; x < W; x++, i += 4) {
      const f = Math.min(2.999, Math.hypot((x - HW - 26) / 200, (y - HH + 7) / 170) * 3), lo = Math.floor(f);
      const k = steps[f - lo > dith(x, y) ? lo + 1 : lo] * gain;
      a[i] *= k; a[i + 1] *= k; a[i + 2] *= k; a[i + 3] = 255;
    }
    g.putImageData(d, 0, 0);
    const c = { canvas: cv2, air: AIR[b.id] || 'dust' };
    cache.set(b.gfx, c);
    return c;
  }

  /* ---- the air --------------------------------------------------------------------------------------------- */
  const hash = i => ((i * 104729) % 1009) / 1009;
  function drift(g, t, n, up, speed, cols, big) {      // specks: they thin out by dithering, not by fading
    for (let i = 0; i < n; i++) {
      const h = hash(i + 3), life = (H + 20) / (speed * (0.6 + h)), k = ((t + h * life) % life) / life;
      const y = Math.round(up ? H + 6 - k * (H + 12) : k * (H + 12) - 6), x = Math.round(hash(i * 7 + 1) * W + Math.sin(t * 0.9 + i) * 6);
      if (Math.sin(k * Math.PI) < dith(i, i >> 2)) continue;
      g.fillStyle = cols[i % cols.length]; const s = big && i % 4 === 0 ? 2 : 1; g.fillRect(x, y, s, s);
    }
  }
  const AIRS = {
    dust(g, t) { drift(g, t, 16, false, 5, ['rgba(255,236,206,0.35)', 'rgba(255,236,206,0.2)']); },
    embers(g, t) { drift(g, t, 26, true, 16, ['rgb(255,138,40)', 'rgb(214,70,24)', 'rgb(255,214,120)'], true); },
    drips(g, t) {
      [[70, 1], [84, 2.3], [262, 0.4], [64, 3.4], [270, 2]].forEach(([x, o], i) => {
        const k = ((t + o) % (3 + i * 0.5)) / (3 + i * 0.5);
        g.fillStyle = 'rgba(196,216,230,0.85)';
        if (k < 0.5) g.fillRect(x, TOP, 1, 1 + Math.round(k * 4));
        else if (k < 0.85) g.fillRect(x, Math.round(TOP + ((k - 0.5) / 0.35) ** 2 * 216), 1, 3);
        else { const r = Math.round((k - 0.85) * 24); g.fillRect(x - r, 238, 1, 1); g.fillRect(x + r, 238, 1, 1); g.fillRect(x - r + 1, 237, 1, 1); g.fillRect(x + r - 1, 237, 1, 1); }
      });
    },
    water(g, t) {                                      // the game's caustics over the floor, inside the walls
      const c = Res.image('gfx/backdrop/caustics.png');
      if (c) {
        g.save(); g.beginPath(); g.rect(SIDE, TOP, W - 2 * SIDE, H - 2 * TOP); g.clip();
        g.globalCompositeOperation = 'lighter'; g.globalAlpha = 0.4;
        const ox = -Math.round((t * 7) % 256), oy = -Math.round((t * 4) % 256);
        for (let y = oy; y < H; y += 256) for (let x = ox; x < W; x += 256) g.drawImage(c, x, y);
        g.restore();
      }
      AIRS.drips(g, t);
    },
    heart(g, t) {                                      // two beats and a rest
      const k = (t % 1.5) / 1.5, beat = Math.max(0, Math.sin(k * Math.PI * 5)) * (k < 0.6 && Math.floor(k * 5) % 2 === 0 ? 1 : 0);
      if (beat > 0) { g.save(); g.globalCompositeOperation = 'lighter'; g.fillStyle = `rgba(120,14,14,${(beat * 0.3).toFixed(2)})`; g.fillRect(0, 0, W, H); g.restore(); }
      drift(g, t, 8, false, 9, ['rgba(255,120,110,0.45)']);
    },
    holy(g, t) {
      const im = Res.image('gfx/backdrop/light_gradient.png');
      if (im) { g.save(); g.globalCompositeOperation = 'lighter'; g.globalAlpha = 0.2 + Math.sin(t * 0.8) * 0.04; g.drawImage(im, 0, 300, 500, 300, -20, -110, 350, 240); g.restore(); }
      drift(g, t, 22, false, 6, ['rgba(255,248,214,0.75)', 'rgba(255,248,214,0.4)']);
    },
    eyes(g, t) {                                       // pairs, watching from the dark
      [[70, 150], [78, 206], [30, 258], [100, 10], [262, 12], [64, 236]].forEach(([x, y], i) => {
        const p = 5 + i * 1.3, k = ((t + i * 2.2) % p) / p;
        if (k < 0.35 || (k > 0.6 && k < 0.63)) return;
        g.fillStyle = k < 0.4 || k > 0.96 ? 'rgb(96,12,12)' : 'rgb(226,36,30)'; g.fillRect(x, y, 2, 1); g.fillRect(x + 5, y, 2, 1);
      });
    },
  };

  /* ---- the rooms that matter: the same floor, lit differently ------------------------------------------------
   * boss: the edges of the room sink into a dark red that breathes slowly, the fight in the middle;
   * treasure: a warm gold light over the middle and a few glints, the item is waiting. Both are the room's own
   * floor, retinted in the lamp's dithered steps, built once per floor. */
  const MOODS = {
    boss(f) { const t = 0.35 + 0.65 * Math.max(0, Math.min(1, (f - 0.3) / 0.7)); return [1.1 - 0.3 * t, 1 - 0.85 * t, 1 - 0.82 * t]; },
    treasure(f) { const t = 0.45 + 0.55 * Math.max(0, 1 - f / 1.4); return [1 + 0.55 * t, 1 + 0.36 * t, 1 - 0.25 * t]; },
  };
  function mood(c, name) {
    if (c[name]) return c[name];
    const cv2 = layer(), g = cv2.getContext('2d', { willReadFrequently: true });
    g.drawImage(c.canvas, 0, 0);
    const d = g.getImageData(0, 0, W, H), a = d.data, tint = MOODS[name];
    for (let y = 0, i = 0; y < H; y++) for (let x = 0; x < W; x++, i += 4) {
      const f = Math.hypot((x - HW - 26) / 200, (y - HH + 7) / 170) * 3;           // the lamp's own measure, in 1/3 steps
      const step = (Math.floor(f) + (f - Math.floor(f) > dith(x, y) ? 1 : 0)) / 3;
      const k = tint(step);
      a[i] = Math.min(255, a[i] * k[0]); a[i + 1] = Math.min(255, a[i + 1] * k[1]); a[i + 2] = Math.min(255, a[i + 2] * k[2]);
    }
    g.putImageData(d, 0, 0);
    return (c[name] = cv2);
  }
  // a glint: the small four-point cross of the game's item sparkle, brightest in the middle of its life;
  // over the box r = [x, y, w, h] (the item on the panel), on top of everything
  function glints(g, t, r0) {
    for (let k = 0; k < 6; k++) {
      const life = 2.6, ph = (t / life + k * 0.377) % 1, cyc = Math.floor(t / life + k * 0.377);
      const rb = r0, r = h(k * 31 + cyc * 7), r2 = h(k * 17 + cyc * 13 + 5);
      const x = Math.round(rb[0] + r * rb[2]), y = Math.round(rb[1] + r2 * rb[3]);
      const on = Math.sin(ph * Math.PI);
      if (on < 0.35) continue;
      g.fillStyle = on > 0.8 ? '#fff6d0' : '#e8c060';
      g.fillRect(x, y, 1, 1);
      if (on > 0.6) { g.fillRect(x - 1, y, 3, 1); g.fillRect(x, y - 1, 1, 3); }
      if (on > 0.85) { g.fillRect(x - 2, y, 5, 1); g.fillRect(x, y - 2, 1, 5); }
    }
  }
  function h(n) { n = Math.imul(n ^ 0x9e3779b9, 0x85ebca6b); n ^= n >>> 13; n = Math.imul(n, 0xc2b2ae35); return ((n ^ (n >>> 16)) >>> 0) / 4294967296; }

  function draw(g, b, room) {
    g.fillStyle = '#000'; g.fillRect(0, 0, W, H);
    const c = b && build(b);
    if (!c) return;
    const still = window.matchMedia && matchMedia('(prefers-reduced-motion: reduce)').matches;
    const t = still ? 0 : performance.now() / 1000;
    g.drawImage(c.canvas, 0, 0);
    if (room && MOODS[room]) {
      g.globalAlpha = room === 'boss' ? 0.72 + 0.28 * Math.sin(t * 1.9) : 0.85 + 0.15 * Math.sin(t * 0.9);
      if (still) g.globalAlpha = 1;
      g.drawImage(mood(c, room), 0, 0);
      g.globalAlpha = 1;
    }
    AIRS[c.air](g, t);
  }
  /** What goes over the panel's own drawing: the glints around the treasure room's item. */
  function over(g, room, box) {
    if (room !== 'treasure' || !box) return;
    const still = window.matchMedia && matchMedia('(prefers-reduced-motion: reduce)').matches;
    if (!still) glints(g, performance.now() / 1000, box);
  }
  /** The page has another size. */
  function resize() { W = LW; H = LH; HW = W / 2; HH = H / 2; cache.clear(); }
  return { draw, over, resize, reset() { cache.clear(); } };
})();
