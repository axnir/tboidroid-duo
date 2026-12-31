/* TboiDroid Duo, Copyright (C) 2026 espi0207 <https://github.com/espi0207/tboidroid-duo>
 * SPDX-License-Identifier: GPL-3.0-only */
'use strict';
/* TboiDroid Duo: the lower screen, drawn with the game's own art, letters and words.
 *   room.js   in a run: the floor's map in the room you are in, what you carry, the boss, what you are standing by
 *   left.js   what was left in each room, for the map; the deals' chances
 *   stuff.js  "My Stuff", the pause screen's inventory page, live, with all there is to know about each thing
 *   menu.js   out of a run: each character's completion marks, the character you are choosing, your last runs
 *   deco.js   the room's floor, walls and air
 *   tell.js   what each thing does, in words (texts.js)
 * This file is what they share: the data, the canvas, the drawing helpers and the loop. The game sends a snapshot a few
 * times a second (snapshot.lua); out of a run, where its menus are (NativeBridge.menuState) and the save's progress. */

const Q = new URLSearchParams(location.search);      // laptop preview only (dev/serve.py)
const host = window.DuoHost || {
  press() {}, buzz() {}, log(m) { console.log(m); }, lang() { return Q.get('lang') || 'en'; }, uptime() { return performance.now(); },
  player() {}, menu() { console.log('menu'); }, ask(w) { if (window.devAsk) window.devAsk(w); }, save() { return window.devSave || ''; },
  running() { return false; },
};

const cv = document.getElementById('c');
let ctx = cv.getContext('2d');
let LW = 310, LH = 270, SCALE = 4;
let dirty = true;
Res.onload = () => { dirty = true; };

const F = {};      // fonts: up (Upheaval, names), tm (Team Meat 12, numbers), tmx (Team Meat with every letter, texts), pf (the HUD's)
const A = {};      // anm2

/* ---- data from the game ---------------------------------------------------------------------- */

let mode = 0;           // 0 = no run (menus), 1 = in a run
let snap = null;        // the parsed snapshot
let rawSnap = '';
const statFx = [];      // per stat: {dir, until}
let lastStats = null;
let newItem = null;     // {id, at}
let lastItemIds = null;

function parseSnap(t) {
  const out = {};
  for (const line of t.split('\n')) {
    const f = line.split('\x01');
    out[f[0]] = f.slice(1);
  }
  const list = (s, fn) => (s || '').split('\x02').filter(Boolean).map(x => fn(x.split('\x03')));
  const n = v => (v === '' || v == null ? 0 : Number(v));
  const G = out.G || [], S = out.S || [], C = out.C || [], Fl = out.F || [], B = out.B || [], R = out.R || [], K = out.K || [], D = out.D;
  return {
    seed: G[0] || '', time: n(G[1]), paused: G[2] === '1', difficulty: n(G[3]), ptype: n(G[4]), pname: G[5] || '', lang: G[6] || 'en',
    players: n(G[7]) || 1, view: n(G[8]), own: n(G[9]),
    stats: S.slice(0, 6).map(n), deals: S.slice(6, 10).map(n),
    coins: n(C[0]), bombs: n(C[1]), keys: n(C[2]), goldKey: C[3] === '1' || C[3] === 'true', goldBomb: C[4] === '1' || C[4] === 'true',
    floor: { stage: n(Fl[0]), stype: n(Fl[1]), name: Fl[2] || '', curses: n(Fl[3]), room: n(Fl[5]), roomType: n(Fl[6]),
             clear: Fl[7] === '1', dim: n(Fl[8]), backdrop: n(Fl[9]), mirror: Fl[10] === '1' },
    actives: list((out.A || [])[0], a => ({ slot: n(a[0]), id: n(a[1]), charge: n(a[2]), battery: n(a[3]), max: n(a[4]),
                                            name: a[5], desc: a[6], gfx: a[7], ctype: n(a[8]) })),
    pocket: list((out.P || [])[0], p => p[1] === 'card'
      ? { slot: n(p[0]), kind: 'card', id: n(p[2]), name: p[3], desc: p[4], hud: p[5], ctype: n(p[6]) }
      : { slot: n(p[0]), kind: 'pill', id: n(p[2]), name: p[3], known: p[4] === '1', effect: p[5] ? n(p[5]) : -1 }),
    trinkets: list((out.T || [])[0], t => ({ slot: n(t[0]), id: n(t[1]), name: t[2], desc: t[3], gfx: t[4] })),
    items: list((out.I || [])[0], i => ({ id: n(i[0]), num: n(i[1]), name: i[2], desc: i[3], gfx: i[4], quality: n(i[5]) })),
    card: list((out.X || [])[0], x => ({ kind: x[0], id: n(x[1]), quality: x[2] === '' ? -1 : n(x[2]), name: x[3] || '', gfx: x[4] || '', desc: x[5] || '',
                                         price: n(x[6]), set: x[7] || '', effect: x[8] ? n(x[8]) : -1 }))[0] || null,
    about: D ? { key: D[0], desc: D[1] || '', set: D[2] || '', quality: D[3] ? n(D[3]) : -1 } : null,
    goals: { rush: n(K[0]), hush: n(K[1]) }, dead: K[2] === '1',
    boss: { id: n(B[0]), clear: B[2] !== '0', list: list(B[1], b => ({ hp: n(b[0]), max: n(b[1]), icon: b[2] || '', bar: b[3] || '', anm: b[4] || '', moves: b[5] === '1' })) },
    map: { cur: n(R[0]), curSafe: n(R[1]),
           rooms: list(R[2], r => ({ grid: n(r[0]), safe: n(r[1]), type: n(r[2]), shape: n(r[3]), flags: n(r[4]),
                                     clear: r[5] === '1', visited: n(r[6]), rflags: n(r[7]), subtype: n(r[8]), left: Left.icons(Left.parse(r[9])) })) },
  };
}

window.duo = {
  mode(m) {
    if (m === mode) return;
    mode = m;
    if (m === 0) {
      Deco.reset();
      Journal.leave();
      snap = null; rawSnap = ''; lastStats = null; lastItemIds = null; focus = null;
      if (page === 'stuff') page = 'map';
    }
    dirty = true;
  },
  /** The game's menus: the screen, the save slot, and on the character page who is under the cursor (-2: Random). */
  menu(screen, slot, who) { Menu.set(screen, slot, who); dirty = true; },
  snap(t) {
    if (t === rawSnap) return;
    rawSnap = t;
    const s = parseSnap(t);
    const now = performance.now();
    if (snap && s.view !== snap.view) { lastStats = null; lastItemIds = null; colScroll = 0; focus = null; }     // another player: nothing is "new"
    if (snap && s.seed !== snap.seed) Deco.reset();
    if (snap && (s.floor.room !== snap.floor.room || s.seed !== snap.seed)) focus = null;
    if (snap && s.card && (!snap.card || snap.card.id !== s.card.id || snap.card.kind !== s.card.kind)) focus = null;   // something new to read
    if (lastStats) {
      s.stats.forEach((v, i) => {
        const d = v - lastStats[i];
        if (Math.abs(d) >= 0.005) statFx[i] = { dir: d > 0 ? 1 : -1, until: now + 4000 };
      });
    }
    lastStats = s.stats;
    const ids = s.items.map(i => i.id);
    if (lastItemIds && ids.length > lastItemIds.length) {
      const added = s.items.find(i => !lastItemIds.includes(i.id));
      if (added) newItem = { id: added.id, at: now };
    }
    if (!lastItemIds || ids.length !== lastItemIds.length) About.clear();       // what is said of a thing depends on the rest
    lastItemIds = ids;
    if (s.about) About.got(s.about);
    if (!snap || s.lang !== snap.lang) Strings.use(s.lang).then(() => { dirty = true; });
    snap = s;
    mode = 1;
    Journal.note(s);
    dirty = true;
  },
};

/** What EID says of the things Isaac has, asked for one at a time ("c118") and kept. */
const About = {
  known: new Map(), asked: '',
  got(a) { this.known.set(a.key, a); },
  clear() { this.known.clear(); },
  of(key) {
    if (!key) return null;
    if (key !== this.asked) { this.asked = key; host.ask(key); }
    return this.known.get(key) || null;
  },
  rest() { if (this.asked) { this.asked = ''; host.ask(''); } },
};

/** The words, the quality and the transformations of a thing: {kind, id, effect, desc, set, quality}. `said` is what
 *  External Item Descriptions answers of it, for the languages the panel has no words for. */
function describe(c, said = {}) {
  const game = Strings.get(c.desc), theirs = said.desc || (c.desc && c.desc[0] !== '#' ? c.desc : '');
  const t = 'ctkp'.includes(c.kind) ? Tell.of(c.kind, c.kind === 'p' ? c.effect : c.id) : null;
  if (!t) return { desc: said.desc || game, set: said.set || c.set || '', quality: c.quality };
  return { desc: t.own ? t.desc || game : theirs || t.desc || game, set: t.set || said.set || c.set || '', quality: t.quality };
}

/* ---- the canvas ------------------------------------------------------------------------------
 * The page is drawn small, 310 x 270 or somewhat more, as the game draws its own screen, and shown big. On a screen that
 * holds it a whole number of times (the AYN Thor's 1240 x 1080 is 4 x 310 x 270) each of its pixels is a square of
 * them; on any other it is drawn one size up and brought down to fit, so that nothing is cut and no pixel is skewed. */

const MINW = 310, MINH = 270;
let shown = null;              // the canvas's own context, when the page is drawn apart and copied to it
function resize() {
  const W = Math.round(window.innerWidth * devicePixelRatio), H = Math.round(window.innerHeight * devicePixelRatio);
  if (W < 2 || H < 2) return;
  let s = Math.min(W / MINW, H / MINH);
  const whole = Math.floor(s + 0.001), exact = whole >= 1 && whole / s > 0.9;
  if (exact) s = whole;
  LW = Math.max(MINW, Math.floor(W / s));
  LH = Math.max(MINH, Math.floor(H / s));
  SCALE = s;
  const k = exact ? 1 : Math.max(1, Math.ceil(s));
  cv.width = LW * k;
  cv.height = LH * k;
  cv.style.imageRendering = exact ? '' : 'auto';
  if (exact) { shown = null; ctx = cv.getContext('2d'); } else {
    shown = cv.getContext('2d');
    const c = document.createElement('canvas'); c.width = LW; c.height = LH;
    ctx = c.getContext('2d');
  }
  cv.style.width = (LW * s / devicePixelRatio) + 'px';
  cv.style.height = (LH * s / devicePixelRatio) + 'px';
  cv.style.left = Math.round((W - LW * s) / 2) / devicePixelRatio + 'px';
  cv.style.top = Math.round((H - LH * s) / 2) / devicePixelRatio + 'px';
  ctx.imageSmoothingEnabled = false;
  uiCv = null;
  Deco.resize();
  dirty = true;
}
window.addEventListener('resize', resize);
function present() {
  if (!shown) return;
  shown.imageSmoothingEnabled = false;
  shown.drawImage(ctx.canvas, 0, 0, cv.width, cv.height);
}

const INK = '#3a2a25', INK_SOFT = '#7c6656', INK_RED = '#9c2323';

/* ---- page state -------------------------------------------------------------------------------- */

let page = 'map';              // in a run: 'map' | 'stuff'
let pageAnim = null;           // {at}
let tip = null;                // {x, y, lines, until}
const hits = [];               // tap targets of the last frame: {x, y, w, h, fn}
/** Draws moved by dx, dy, tap targets included. */
function moved(dx, dy, fn) {
  const n = hits.length;
  ctx.save(); ctx.translate(dx, dy);
  fn();
  ctx.restore();
  for (let i = n; i < hits.length; i++) { hits[i].x += dx; hits[i].y += dy; }
}

/* ---- drawing helpers --------------------------------------------------------------------------- */

const gameT = () => performance.now() * 0.03;     // anm2 time in game frames (30/s)

function text(font, s, x, y, o = {}) { return F[font] ? F[font].draw(ctx, s, x, y, o) : 0; }

/** White text with the game's HUD look (PF has its shadow baked in). */
function hudText(s, x, y, o = {}) { return text('pf', s, x, y, Object.assign({ color: '#ffffff' }, o)); }

/** Upheaval with a one-pixel dark drop, the way the game writes names over the play field. */
function titleText(s, x, y, o = {}) {
  if (!F.up) return 0;
  F.up.draw(ctx, s, x + 1, y + 1, Object.assign({}, o, { color: '#000000' }));
  return F.up.draw(ctx, s, x, y, Object.assign({ color: '#ffffff' }, o));
}
/** Writing on paper. */
function ink(s, x, y, o = {}) { return text(F.tmx ? 'tmx' : 'pf', s, x, y, Object.assign({ color: INK }, o)); }

function itemPath(p, kind) {
  if (!p) return null;
  p = p.replace(/\\/g, '/');
  if (/^(resources\/)?gfx\//i.test(p)) return p;
  return (kind === 'trinket' ? 'gfx/items/trinkets/' : 'gfx/items/collectibles/') + p;
}

function sprite(path, x, y, o = {}) {
  const im = Res.image(path);
  if (!im) return false;
  ctx.save();
  if (o.alpha != null) ctx.globalAlpha = o.alpha;
  ctx.drawImage(im, 0, 0, im.width, im.height, Math.round(x), Math.round(y), im.width * (o.s || 1), im.height * (o.s || 1));
  ctx.restore();
  return true;
}

function fmtStat(v, i) {
  if (i === 5) return (Math.round(v * 100) / 100).toString();
  return v.toFixed(2);
}

function fmtTime(frames) {
  const s = Math.max(0, Math.floor(frames / 30)), h = Math.floor(s / 3600), m = Math.floor(s / 60) % 60, ss = s % 60;
  const p = v => String(v).padStart(2, '0');
  return h ? `${h}:${p(m)}:${p(ss)}` : `${p(m)}:${p(ss)}`;
}

/** Frame i of an animation that is a sheet of pictures (hudstats2: frame i is stat i), its pivot at x, y. */
function drawAnmIdx(an, anim, i, x, y, o = {}) {
  const a = an && an.anims[anim];
  if (!a) return;
  const k = o.scale || 1;
  for (const l of a.layers) {
    if (o.layer != null && an.layerName[l.id] !== o.layer) continue;
    const f = l.frames[i];
    if (!f) continue;
    const img = Res.image(an.sheets[an.layerSheet[l.id]]);
    if (img) ctx.drawImage(img, f.cx, f.cy, f.w, f.h, x - f.px * k, y - f.py * k, f.w * k, f.h * k);
  }
}

// the part of an image that is not empty, measured once
const bboxCache = new Map();
function bbox(path, img, sx, sy, sw, sh) {
  const key = path + ':' + sx + ':' + sy;
  if (bboxCache.has(key)) return bboxCache.get(key);
  const c = document.createElement('canvas'); c.width = sw; c.height = sh;
  const g = c.getContext('2d'); g.drawImage(img, sx, sy, sw, sh, 0, 0, sw, sh);
  const d = g.getImageData(0, 0, sw, sh).data;
  let x0 = sw, y0 = sh, x1 = -1, y1 = -1;
  for (let y = 0; y < sh; y++) for (let x = 0; x < sw; x++) if (d[(y * sw + x) * 4 + 3] > 0) {
    if (x < x0) x0 = x; if (x > x1) x1 = x; if (y < y0) y0 = y; if (y > y1) y1 = y;
  }
  const r = x1 < 0 ? null : { x: x0, y: y0, w: x1 - x0 + 1, h: y1 - y0 + 1 };
  bboxCache.set(key, r);
  return r;
}

/** EID's markup, for paper: "#" starts a line, {{...}} are its inline icons and colours. */
function plainLines(desc) {
  return String(desc || '').split('#').map(l => l.replace(/\{\{[^}]*\}\}/g, ' ').replace(/\s+/g, ' ').trim()).filter(Boolean);
}
const plainName = s => plainLines(Strings.get(s)).join(' ');

/** A name in capitals, in as many lines as it takes: the game's big letters, or its small ones when a word is wider than
 * the place or it would take more than `most` lines. {f, lh, lines}, to draw line by line. */
function nameLines(name, w, most = 2) {
  const big = F.up.wrap(name, w);
  if (!(F.tmx || F.pf) || (big.length <= most && !name.split(/\s+/).some(t => F.up.width(t) > w))) return { f: F.up, lh: 14, lines: big };
  const f = F.tmx || F.pf;
  return { f, lh: 11, lines: f.wrap(name, w) };
}

/* A text on paper, a page at a time when it is longer than its place: `set` first, softer (what it counts towards), then
 * each line with a dot before it. Returns the number of pages; turnPage(key) goes to the next one. */
const turned = { key: '', n: 0 };
const paged = new Map();
function drawPages(key, set, desc, x, y, w, h) {
  const f = F.tmx || F.pf;
  if (!f) return 1;
  const id = [key, w, h, set, desc, f === F.tmx].join('|');
  let pages = paged.get(id);
  if (!pages) {
    const all = [];
    if (set) f.wrap(set, w).forEach(t => all.push({ t, soft: true }));
    for (const l of plainLines(desc)) f.wrap(l, w - 6).forEach((t, k) => all.push({ t, dot: k === 0 }));
    const split = max => {
      const out = [[]];
      let at = 0;
      for (const l of all) {
        if (at && at + 10 + (l.dot ? 2 : 0) > max) { out.push([]); at = 0; }
        at += 10 + (at && l.dot ? 2 : 0);
        out[out.length - 1].push(l);
      }
      return out;
    };
    pages = split(h);
    if (pages.length > 1) pages = split(h - 10);              // the page number takes a line
    if (paged.size > 60) paged.clear();
    paged.set(id, pages);
  }
  if (turned.key !== key) { turned.key = key; turned.n = 0; }
  const cur = turned.n % pages.length;
  let yy = y;
  pages[cur].forEach((l, k) => {
    if (l.dot && k) yy += 2;
    if (l.dot) { ctx.fillStyle = INK; ctx.fillRect(x, yy + 6, 2, 2); }
    f.draw(ctx, l.t, l.soft ? x : x + 6, yy, { color: l.soft ? INK_SOFT : INK });
    yy += 10;
  });
  if (pages.length > 1) f.draw(ctx, (cur + 1) + '/' + pages.length, x + w, y + h - 9, { align: 1, color: INK_SOFT });
  return pages.length;
}
function turnPage(key) { if (turned.key === key) { turned.n++; host.buzz(8); dirty = true; } }

/* ---- words of the panel's own (everything else is the game's text) --------------------------------- */

const WORDS = {
  en: { current: 'You are here', unexplored: 'Not explored', cleared: 'Cleared', none: 'Nothing yet', unknownPill: 'Unknown pill',
        file: 'File', tapAgain: 'Tap it again\nto use it', pause: 'Pause', items: 'Items', drop: 'Drop', erase: 'Erase',
        marks: 'Marks', tainted: 'Tainted', diary: 'Runs', options: 'Port options', left: 'Still to beat', allDone: 'Everything beaten',
        noRuns: 'Your runs will be written down here.', died: 'Died', won: 'Finished', quit: 'Left', secrets: 'Secrets', deaths: 'Deaths', streak: 'Best streak',
        lastRun: 'Last run', untainted: 'Normal characters', birthright: 'Birthright', locked: 'Not unlocked yet', hard: 'hard', normal: 'normal' },
  es: { current: 'Estás aquí', unexplored: 'Sin explorar', cleared: 'Despejada', none: 'Nada aún', unknownPill: 'Píldora sin identificar',
        file: 'Archivo', tapAgain: 'Tócalo otra vez\npara usarlo', pause: 'Pausa', items: 'Objetos', drop: 'Soltar', erase: 'Borrar',
        marks: 'Marcas', tainted: 'Mancillados', diary: 'Partidas', options: 'Opciones del port', left: 'Te falta vencer a', allDone: 'Lo has vencido todo',
        noRuns: 'Aquí se irán apuntando tus partidas.', died: 'Moriste', won: 'Terminada', quit: 'La dejaste', secrets: 'Secretos', deaths: 'Muertes', streak: 'Mejor racha',
        lastRun: 'Última partida', untainted: 'Normales', birthright: 'Derecho de nacimiento', locked: 'Aún sin desbloquear', hard: 'difícil', normal: 'normal' },
  fr: { current: 'Tu es ici', unexplored: 'Inexplorée', cleared: 'Nettoyée', none: 'Rien encore', unknownPill: 'Pilule inconnue',
        file: 'Fichier', tapAgain: 'Touche encore\npour utiliser', pause: 'Pause', items: 'Objets', drop: 'Lâcher', erase: 'Effacer',
        marks: 'Marques', tainted: 'Corrompus', diary: 'Parties', options: 'Options du port', left: 'Reste à vaincre', allDone: 'Tout est vaincu',
        noRuns: 'Tes parties seront notées ici.', died: 'Mort', won: 'Terminée', quit: 'Abandonnée', secrets: 'Secrets', deaths: 'Morts', streak: 'Meilleure série',
        lastRun: 'Dernière partie', untainted: 'Normaux', birthright: 'Droit d\u2019aînesse', locked: 'Pas encore débloqué', hard: 'difficile', normal: 'normal' },
  de: { current: 'Du bist hier', unexplored: 'Unerforscht', cleared: 'Geräumt', none: 'Noch nichts', unknownPill: 'Unbekannte Pille',
        file: 'Datei', tapAgain: 'Nochmal tippen\nzum Benutzen', pause: 'Pause', items: 'Items', drop: 'Ablegen', erase: 'Löschen',
        marks: 'Marken', tainted: 'Verdorbene', diary: 'Läufe', options: 'Port-Optionen', left: 'Noch zu besiegen', allDone: 'Alles besiegt',
        noRuns: 'Hier stehen bald deine Läufe.', died: 'Gestorben', won: 'Geschafft', quit: 'Verlassen', secrets: 'Geheimnisse', deaths: 'Tode', streak: 'Beste Serie',
        lastRun: 'Letzter Lauf', untainted: 'Normale', birthright: 'Geburtsrecht', locked: 'Noch nicht frei', hard: 'schwer', normal: 'normal' },
  ru: { current: 'Ты здесь', unexplored: 'Не исследовано', cleared: 'Зачищено', none: 'Пока ничего', unknownPill: 'Неизвестная пилюля',
        file: 'Файл', tapAgain: 'Нажми ещё раз:\nиспользовать', pause: 'Пауза', items: 'Вещи', drop: 'Бросить', erase: 'Стереть',
        marks: 'Отметки', tainted: 'Порченые', diary: 'Забеги', options: 'Настройки порта', left: 'Осталось победить', allDone: 'Побеждены все',
        noRuns: 'Здесь будут записаны твои забеги.', died: 'Смерть', won: 'Пройден', quit: 'Брошен', secrets: 'Секреты', deaths: 'Смерти', streak: 'Лучшая серия',
        lastRun: 'Последний забег', untainted: 'Обычные', birthright: 'Право первородства', locked: 'Ещё не открыто', hard: 'сложный', normal: 'обычный' },
  zh: { current: '你在这里', unexplored: '未探索', cleared: '已清除', none: '暂无', unknownPill: '未知药丸',
        file: '存档', tapAgain: '再点一次\n即可使用', pause: '暂停', items: '道具', drop: '丢弃', erase: '抹除',
        marks: '完成标记', tainted: '堕落', diary: '记录', options: 'TboiDroid Duo 选项', left: '尚待击败', allDone: '已全部击败',
        noRuns: '你的游戏记录会写在这里。', died: '死亡', won: '通关', quit: '退出', secrets: '秘密', deaths: '死亡次数', streak: '最佳连胜',
        lastRun: '上一局', untainted: '普通角色', birthright: '长子权', locked: '尚未解锁', hard: '困难', normal: '普通' },
};
const ui = k => (WORDS[Strings.lang] || WORDS.en)[k] || WORDS.en[k];

// The game's own words for room types (RunStatus: "Shopping in %s" ...) are sentences; the panel only needs names.
const ROOM_NAME = {
  en: { 1: 'Room', 2: 'Shop', 4: 'Treasure Room', 5: 'Boss Room', 6: 'Miniboss Room', 7: 'Secret Room', 8: 'Super Secret Room',
        9: 'Arcade', 10: 'Curse Room', 11: 'Challenge Room', 12: 'Library', 13: 'Sacrifice Room', 14: 'Devil Room', 15: 'Angel Room',
        16: 'Crawl Space', 17: 'Boss Rush', 18: "Isaac's Bedroom", 19: 'Barren Bedroom', 20: 'Vault', 21: 'Dice Room',
        22: 'Black Market', 24: 'Planetarium', 25: 'Teleporter', 29: 'Ultra Secret Room' },
  es: { 1: 'Sala', 2: 'Tienda', 4: 'Sala del tesoro', 5: 'Sala del jefe', 6: 'Sala del minijefe', 7: 'Sala secreta',
        8: 'Sala supersecreta', 9: 'Sala recreativa', 10: 'Sala maldita', 11: 'Sala de desafío', 12: 'Biblioteca',
        13: 'Sala del sacrificio', 14: 'Sala del Diablo', 15: 'Sala del Ángel', 16: 'Sótano oculto', 17: 'Boss Rush',
        18: 'Habitación de Isaac', 19: 'Habitación vacía', 20: 'Cámara acorazada', 21: 'Sala de los dados', 22: 'Mercado negro',
        24: 'Planetario', 25: 'Teletransportador', 29: 'Sala ultrasecreta' },
  fr: { 1: 'Salle', 2: 'Boutique', 4: 'Salle au trésor', 5: 'Salle du boss', 6: 'Salle de mini-boss', 7: 'Salle secrète',
        8: 'Salle super secrète', 9: 'Arcade', 10: 'Salle maudite', 11: 'Salle de défi', 12: 'Bibliothèque', 13: 'Salle de sacrifice',
        14: 'Salle du Diable', 15: 'Salle de l\u2019Ange', 16: 'Passage caché', 17: 'Boss Rush', 18: 'Chambre d\u2019Isaac', 19: 'Chambre vide',
        20: 'Salle des coffres', 21: 'Salle des dés', 22: 'Marché noir', 24: 'Planétarium', 25: 'Téléporteur', 29: 'Salle ultra secrète' },
  de: { 1: 'Raum', 2: 'Laden', 4: 'Schatzraum', 5: 'Bossraum', 6: 'Minibossraum', 7: 'Geheimraum', 8: 'Supergeheimer Raum',
        9: 'Spielhalle', 10: 'Fluchraum', 11: 'Herausforderung', 12: 'Bibliothek', 13: 'Opferraum', 14: 'Teufelsraum', 15: 'Engelsraum',
        16: 'Kriechkeller', 17: 'Boss Rush', 18: 'Isaacs Zimmer', 19: 'Leeres Zimmer', 20: 'Tresorraum', 21: 'Würfelraum',
        22: 'Schwarzmarkt', 24: 'Planetarium', 25: 'Teleporter', 29: 'Ultrageheimer Raum' },
  ru: { 1: 'Комната', 2: 'Магазин', 4: 'Сокровищница', 5: 'Комната босса', 6: 'Комната мини-босса', 7: 'Секретная комната',
        8: 'Суперсекретная комната', 9: 'Аркада', 10: 'Проклятая комната', 11: 'Комната испытаний', 12: 'Библиотека',
        13: 'Комната жертвоприношений', 14: 'Комната Дьявола', 15: 'Комната Ангела', 16: 'Лаз', 17: 'Boss Rush', 18: 'Спальня Айзека',
        19: 'Пустая спальня', 20: 'Хранилище', 21: 'Комната с кубиками', 22: 'Чёрный рынок', 24: 'Планетарий', 25: 'Телепорт',
        29: 'Ультрасекретная комната' },
  zh: { 1: '房间', 2: '商店', 4: '宝箱房', 5: 'Boss 房', 6: '小 Boss 房', 7: '隐藏房', 8: '超级隐藏房',
        9: '街机房', 10: '诅咒房', 11: '挑战房', 12: '图书馆', 13: '献祭房', 14: '恶魔房', 15: '天使房',
        16: '地下通道', 17: 'Boss Rush', 18: '以撒的卧室', 19: '空卧室', 20: '金库', 21: '骰子房',
        22: '黑市', 24: '星象馆', 25: '传送房', 29: '超级隐藏房' },
};
const roomName = t => { const n = ROOM_NAME[Strings.lang] || ROOM_NAME.en; return n[t] || n[1]; };

/* ---- shared pieces ------------------------------------------------------------------------------ */

function drawTip() {
  if (!tip || !F.pf) return;
  if (performance.now() > tip.until) { tip = null; return; }
  const w = Math.max(...tip.lines.map(l => F.pf.width(l))) + 8, h = tip.lines.length * 10 + 6;
  const x = Math.round(Math.min(LW - w - 2, Math.max(2, tip.x - w / 2)));
  let y = Math.round(tip.y - h - 2);
  if (y < 2) y = tip.y + 20;
  ctx.fillStyle = 'rgba(0,0,0,0.78)';
  ctx.fillRect(x, y, w, h);
  tip.lines.forEach((l, i) => hudText(l, x + 4, y + 2 + i * 10));
}

/** The main menu's wall of doodles (TitleMenu.png's 480 x 272 background, both sides of its centre sheet, stitched). */
function drawWall() {
  const bg = Res.image('gfx/ui/main menu/TitleMenu.png');
  const oy = Math.round((LH - 272) / 2);
  ctx.fillStyle = 'rgb(204,190,187)';
  ctx.fillRect(0, 0, LW, LH);
  if (bg) {
    const l = Math.min(138, Math.ceil(LW / 2)), r = Math.min(142, Math.ceil(LW / 2));   // the sheet's shadow ends at 337
    ctx.drawImage(bg, 0, 0, l, 272, 0, oy, l, 272);
    ctx.drawImage(bg, 480 - r, 0, r, 272, LW - r, oy, r, 272);
  }
}

/* Things in hand. A tap does what the controller's button does (DuoHost.press -> the panel's own pad buttons). */
let pressFx = null;        // {what, at}
function use(what) {
  if (snap && snap.view !== snap.own && what !== 'pause') return;      // the buttons are those of who holds the device
  host.press(what);
  host.buzz(18);
  pressFx = { what, at: performance.now() };
  dirty = true;
}
function pressed(what) { return pressFx && pressFx.what === what && performance.now() - pressFx.at < 160; }

function drawCharge(a, x, y) {
  if (!a || a.max <= 0 || !A.charge) return;
  A.charge.draw(ctx, 'BarEmpty', 0, x, y);
  const k = Math.min(1, a.charge / a.max);
  const full = A.charge.anims.BarFull;
  if (full && k > 0) {
    const f = full.layers[0] && full.layers[0].frames[0];
    const img = f && Res.image(A.charge.sheets[A.charge.layerSheet[full.layers[0].id]]);
    if (img) {
      const hh = Math.round(f.h * k);
      ctx.drawImage(img, f.cx, f.cy + f.h - hh, f.w, hh, x - f.px, y - f.py + f.h - hh, f.w, hh);
    }
  }
  const ov = 'BarOverlay' + a.max;
  if (A.charge.has(ov)) A.charge.draw(ctx, ov, 0, x, y);
}

const PILL_ANM = ['', 'Blue-Blue', 'White-Blue', 'Orange-Orange', 'White-White', 'Dots-Red', 'Pink-Red', 'Blue-Cadetblue',
  'Yellow-Orange', 'Dots-White', 'White-Azure', 'Black-Yellow', 'White-Black', 'White-Yellow', 'Gold-Gold'];
const pillAnm = new Map();
/** A pocket item as the game's HUD draws it: the card's front, or the pill's own HUD animation. Centre at x, y. */
function drawPocketIcon(p, x, y, scale = 1) {
  if (!p) return;
  if (p.kind === 'pill') {
    const c = p.id & 2047, horse = p.id & 2048, n = PILL_ANM[c];
    if (!n) return;
    const path = `gfx/005.${String(70 + c).padStart(3, '0')}_${horse ? 'Horse Pill' : 'Pill'} ${n}.anm2`;
    let a = pillAnm.get(path);
    if (a === undefined) { pillAnm.set(path, null); Anm2.load(path).then(x => { pillAnm.set(path, x); dirty = true; }); return; }
    if (a) a.draw(ctx, a.has('HUD') ? 'HUD' : 'Idle', 0, x, y, { scale });
    return;
  }
  if (A.cards && A.cards.anims.CardFronts) {
    const l = A.cards.anims.CardFronts.layers.find(l => l.frames.length > 1) || A.cards.anims.CardFronts.layers[0];
    const f = l && l.frames[p.id];
    const img = f && Res.image(A.cards.sheets[A.cards.layerSheet[l.id]]);
    if (img) { ctx.drawImage(img, f.cx, f.cy, f.w, f.h, Math.round(x - f.w * scale / 2), Math.round(y - f.h * scale / 2), f.w * scale, f.h * scale); return; }
  }
  if (A.icons) A.icons.draw(ctx, p.ctype === 3 ? 'IconRune' : 'IconCard', 0, x - 8, y - 8);
}

function goPage(p) {
  if (p === page) return;
  pageAnim = { at: performance.now() };
  page = p;
  if (p !== 'stuff') About.rest();
  host.buzz(12);
  dirty = true;
}

/* ---- touch ---------------------------------------------------------------------------------------- */

/** A pointer's place on the page. */
function at(e) {
  const r = cv.getBoundingClientRect();
  return { x: (e.clientX - r.left) * LW / r.width, y: (e.clientY - r.top) * LH / r.height };
}
let down = null;               // {x, y, on: what follows the finger (move, up), or null}
cv.addEventListener('pointerdown', e => {
  const p = at(e);
  down = { x: p.x, y: p.y, id: e.pointerId, far: false, on: null };
  if (mode === 1 && snap && page === 'map') down.on = Doodle.start(p) || Column.start(p);
  else if (mode === 1 && page === 'stuff') down.on = Stuff.start(p);
  else if (mode === 0) down.on = Menu.start(p);
});
cv.addEventListener('pointermove', e => {
  if (!down || e.pointerId !== down.id) return;
  const p = at(e);
  if (Math.hypot(p.x - down.x, p.y - down.y) > 5) down.far = true;
  if (down.far && down.on) { down.on.move(p); dirty = true; }
});
const lift = e => {
  if (!down || e.pointerId !== down.id) return;
  const p = at(e), d = down;
  down = null;
  if (d.far) { if (d.on && d.on.up) d.on.up(p); dirty = true; return; }
  if (e.type === 'pointercancel') return;
  for (let i = hits.length - 1; i >= 0; i--) {
    const h = hits[i];
    if (p.x >= h.x && p.x < h.x + h.w && p.y >= h.y && p.y < h.y + h.h) { h.fn(); dirty = true; break; }
  }
};
cv.addEventListener('pointerup', lift);
cv.addEventListener('pointercancel', lift);

/* ---- loop ------------------------------------------------------------------------------------------- */

const still = window.matchMedia ? matchMedia('(prefers-reduced-motion: reduce)') : { matches: false };
// the room's air (dust, embers, drips...) moves on its own; it only needs 15 frames a second, the rest 30
function ambient() { return mode === 1 && !!snap && page !== 'stuff' && !still.matches; }
function busy() {
  const now = performance.now();
  return (pressFx && now - pressFx.at < 200) || (page === 'stuff' && mode === 1) || (tip && tip.until > now) || statFx.some(f => f && f.until > now)
    || (newItem && now - newItem.at < 3000) || (pageAnim && now - pageAnim.at < 250) || bossBusy();
}

let lastDraw = 0;
function loop(now) {
  const b = busy();
  if (!dirty) {
    if (!b && !ambient()) { setTimeout(() => loop(performance.now()), 66); return; }
    const gap = (b ? 32 : 66) - (now - lastDraw);
    if (gap > 0) { setTimeout(() => loop(performance.now()), gap); return; }
  }
  lastDraw = now;
  // only the room's air moves: lay the floor and the air, then the rest of the panel as it was last drawn
  if (!dirty && !b && uiCv && mode === 1 && snap && page !== 'stuff') {
    layRoom();
    present();
    requestAnimationFrame(loop);
    return;
  }
  dirty = false;
  hits.length = 0;
  ctx.setTransform(1, 0, 0, 1, 0, 0);
  ctx.globalAlpha = 1;
  ctx.imageSmoothingEnabled = false;
  if (mode !== 1 || !snap) Menu.draw();
  else if (page === 'stuff') Stuff.draw();
  else drawRoomPage();
  if (pageAnim) {
    const k = (now - pageAnim.at) / 250;
    if (k < 1) { ctx.fillStyle = `rgba(0,0,0,${(1 - k) * 0.8})`; ctx.fillRect(0, 0, LW, LH); } else pageAnim = null;
  }
  drawTip();
  present();
  requestAnimationFrame(loop);
}

/* ---- boot ---------------------------------------------------------------------------------------- */

async function boot() {
  resize();
  const lang = host.lang() || 'en';
  const load = { icons: 'gfx/ui/minimap_icons.anm2', stats: 'gfx/ui/hudstats2.anm2', stuff: 'gfx/ui/PauseScreen_MyStuff.anm2',
    charge: 'gfx/ui/ui_chargebar.anm2', cards: 'gfx/ui/ui_cardspills.anm2', pickups: 'gfx/ui/hudpickups.anm2',
    mapicons: 'gfx/ui/mapitemicons.anm2', shop: 'gfx/005.150_shop item.anm2', heads: 'gfx/ui/coop menu.anm2', widget: 'gfx/ui/completion_widget.anm2' };
  const fonts = { tm: 'font/teammeatfont12.fnt', up: 'font/Upheaval.fnt', pf: 'font/PFTempestaSevenCondensed.fnt', tmx: 'font/teammeatex/teammeatex10.fnt' };
  await Promise.all([Strings.use(lang),
    ...Object.entries(load).map(async ([k, p]) => { A[k] = await Anm2.load(p).catch(() => null); }),
    ...Object.entries(fonts).map(async ([k, p]) => { F[k] = await BitFont.load(p).catch(() => null); })]);
  // the letters the texts are written with: this language's, at once; Chinese, Japanese and Korean ones as they come up
  const latin = c => c < 0x250 || (c >= 0x2000 && c < 0x2070) || (c >= 0x2190 && c < 0x2200) || c === 0x20ac;
  const cjk = ['jp', 'ja', 'kr', 'ko', 'zh'].includes(lang);
  const full = F.tmx;
  F.tmx = null;
  if (full) {
    F.tmx = await full.pack(c => latin(c) || (lang === 'ru' && c >= 0x400 && c < 0x530), cjk).catch(() => null);
    for (const k of ['up', 'tm', 'pf']) if (F[k] && F.tmx) F[k].fallback = F.tmx;
  }
  dirty = true;
  requestAnimationFrame(loop);
  host.log('panel ready ' + LW + 'x' + LH + ' x' + SCALE.toFixed(2));
}
