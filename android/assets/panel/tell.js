/* TboiDroid Duo, Copyright (C) 2026 espi0207 <https://github.com/espi0207/tboidroid-duo>
 * SPDX-License-Identifier: GPL-3.0-only */
'use strict';
/* TboiDroid Duo: what a thing does. The words are texts.js; quality and what a thing counts towards, the game's own
 * (items_metadata.xml, stringtable.sta). In a language texts.js does not speak, External Item Descriptions' translation
 * if the player has that mod, else English. */
const Tell = (() => {
  const STAT = {
    en: { T: 'tears', D: 'damage', R: 'range', S: 'speed', V: 'shot speed', L: 'luck', dec: '.',
          H: ['heart container', 'heart containers'], s: ['soul heart', 'soul hearts'], b: ['black heart', 'black hearts'], e: ['eternal heart', 'eternal hearts'],
          c: ['coin', 'coins'], o: ['bomb', 'bombs'], k: ['key', 'keys'], h: ['heals a heart', 'heals % hearts'], hF: 'heals you fully', F: 'You can fly',
          dev: '% more Devil and Angel Rooms', pl: '% more planetariums', set: 'Counts towards', and: ' and ', have: 'you have' },
    es: { T: 'lágrimas', D: 'daño', R: 'alcance', S: 'velocidad', V: 'velocidad de disparo', L: 'suerte', dec: ',',
          H: ['contenedor de corazón', 'contenedores de corazón'], s: ['corazón de alma', 'corazones de alma'], b: ['corazón negro', 'corazones negros'],
          e: ['corazón eterno', 'corazones eternos'], c: ['moneda', 'monedas'], o: ['bomba', 'bombas'], k: ['llave', 'llaves'],
          h: ['cura un corazón', 'cura % corazones'], hF: 'te cura del todo', F: 'Puedes volar',
          dev: ' % más de salas del Diablo y del Ángel', pl: ' % más de planetarios', set: 'Cuenta para', and: ' y ', have: 'llevas' },
    fr: { T: 'larmes', D: 'dégâts', R: 'portée', S: 'vitesse', V: 'vitesse de tir', L: 'chance', dec: ',',
          H: ['réceptacle de cœur', 'réceptacles de cœur'], s: ['cœur d\'âme', 'cœurs d\'âme'], b: ['cœur noir', 'cœurs noirs'],
          e: ['cœur éternel', 'cœurs éternels'], c: ['pièce', 'pièces'], o: ['bombe', 'bombes'], k: ['clé', 'clés'],
          h: ['soigne un cœur', 'soigne % cœurs'], hF: 'te soigne à fond', F: 'Tu peux voler',
          dev: ' % de salles du Diable et de l\'Ange en plus', pl: ' % de planétariums en plus', set: 'Compte pour', and: ' et ', have: 'tu as' },
    de: { T: 'Tränen', D: 'Schaden', R: 'Reichweite', S: 'Tempo', V: 'Schusstempo', L: 'Glück', dec: ',',
          H: ['Herzcontainer', 'Herzcontainer'], s: ['Seelenherz', 'Seelenherzen'], b: ['schwarzes Herz', 'schwarze Herzen'],
          e: ['ewiges Herz', 'ewige Herzen'], c: ['Münze', 'Münzen'], o: ['Bombe', 'Bomben'], k: ['Schlüssel', 'Schlüssel'],
          h: ['heilt ein Herz', 'heilt % Herzen'], hF: 'heilt dich ganz', F: 'Du kannst fliegen',
          dev: ' % mehr Teufels- und Engelsräume', pl: ' % mehr Planetarien', set: 'Zählt für', and: ' und ', have: 'du hast' },
    ru: { T: 'слёзы', D: 'урон', R: 'дальность', S: 'скорость', V: 'скорость выстрела', L: 'удача', dec: ',',
          H: ['контейнер сердца', 'контейнера сердец', 'контейнеров сердец'], s: ['сердце души', 'сердца души', 'сердец души'],
          b: ['чёрное сердце', 'чёрных сердца', 'чёрных сердец'], e: ['вечное сердце', 'вечных сердца', 'вечных сердец'],
          c: ['монета', 'монеты', 'монет'], o: ['бомба', 'бомбы', 'бомб'], k: ['ключ', 'ключа', 'ключей'],
          h: ['лечит сердце', 'лечит % сердца', 'лечит % сердец'], hF: 'полностью лечит', F: 'Ты можешь летать',
          dev: ' % к шансу комнат Дьявола и Ангела', pl: ' % к шансу планетариев', set: 'Входит в набор:', and: ' и ', have: 'у тебя' },
    zh: { T: '眼泪', D: '伤害', R: '射程', S: '速度', V: '弹速', L: '幸运', dec: '.',
          H: ['心之容器', '心之容器'], s: ['魂心', '魂心'], b: ['黑心', '黑心'], e: ['永恒之心', '永恒之心'],
          c: ['硬币', '硬币'], o: ['炸弹', '炸弹'], k: ['钥匙', '钥匙'],
          h: ['回复一颗心', '回复 % 颗心'], hF: '完全恢复生命', F: '可以飞行',
          dev: '% 恶魔房与天使房概率', pl: '% 星象馆概率', set: '属于', and: ' 和 ', have: '你已拥有' },
  };
  /** Which of a word's forms goes with a number: one or many, and in Russian 1, 2 to 4 or 5 and more. */
  const form = (words, v) => {
    if (words.length < 3) return words[+v === 1 ? 0 : 1];
    const n = +v % 100, u = n % 10;
    return words[v % 1 ? 1 : n > 10 && n < 20 ? 2 : u === 1 ? 0 : u > 1 && u < 5 ? 1 : 2];
  };
  const cap = s => s.charAt(0).toUpperCase() + s.slice(1);
  /** "T+0.7 Dx1.5 H+1" in words: what goes up, what goes down, and what you get, a line each. */
  function stats(code, w) {
    const up = [], down = [], get = [], lines = [], num = v => String(v).replace('.', w.dec);
    for (const t of code.split(' ').filter(Boolean)) {
      if (t === 'F') { lines.push(w.F); continue; }
      if (t === 'hF') { get.push(w.hF); continue; }
      const m = /^(dev|pl|[TDRSVLHsbeckoh])([+x-]?)([\d.]+)$/.exec(t);
      if (!m) continue;
      const [, k, op, v] = m;
      if (k === 'dev' || k === 'pl') lines.push('+' + num(v) + w[k]);
      else if (k === 'h') get.push(form(w.h, v).replace('%', num(v)));
      else if ('TDRSVL'.includes(k)) {
        const more = op === 'x' ? +v >= 1 : op === '+';
        (more ? up : down).push(w[k] + ' ' + (op === 'x' ? 'x' : op) + num(v));
      } else get.push('+' + v + ' ' + form(w[k], v));
    }
    const out = [];
    if (up.length) out.push('↑ ' + cap(up.join(', ')));
    if (down.length) out.push('↓ ' + cap(down.join(', ')));
    if (get.length) out.push(cap(get.join(', ')));
    return out.concat(lines);
  }
  /** The same inside a sentence. */
  function inline(code, w) {
    return code.split(' ').map(t => {
      const m = /^(dev|pl|[TDRSVL])([+x-])([\d.]+)$/.exec(t);
      if (!m) return t;
      const v = m[3].replace('.', w.dec);
      return m[1].length > 1 ? '+' + v + w[m[1]] : w[m[1]] + ' ' + (m[2] === 'x' ? 'x' : m[2]) + v;
    }).join(', ');
  }

  const OURS = ['en', 'es', 'fr', 'de', 'ru', 'zh'];                // in the order of texts.js
  const SETS = { guppy: 'GUPPY', fly: 'BEELZEBUB', mushroom: 'FUN_GUY', angel: 'SERAPHIM', bob: 'BOB', syringe: 'SPUN', mom: 'YES_MOTHER',
    baby: 'CONJOINED', devil: 'LEVIATHAN', poop: 'OH_CRAP', book: 'BOOK_WORM', spider: 'SPIDER_BABY' };
  const meta = { c: new Map(), t: new Map() };
  Res.text('items_metadata.xml').then(x => {
    if (!x) return;
    const root = new DOMParser().parseFromString(x, 'text/xml').documentElement;
    for (const e of root.children) {
      const m = e.tagName === 'trinket' ? meta.t : e.tagName === 'item' ? meta.c : null;
      if (m) m.set(+e.getAttribute('id'), { quality: e.hasAttribute('quality') ? +e.getAttribute('quality') : -1, tags: (e.getAttribute('tags') || '').split(' ') });
    }
    dirty = true;
  }).catch(() => {});
  /** The transformations a collectible counts towards, and how many things of each Isaac has. */
  function sets(id, w) {
    const m = meta.c.get(id);
    if (!m || !snap) return '';
    const has = [...snap.items, ...snap.actives].map(i => i.id);
    const list = m.tags.filter(t => SETS[t] && Strings.has('TRANSFORMATION_' + SETS[t])).map(t => {
      const n = new Set(has.filter(i => (meta.c.get(i) || { tags: [] }).tags.includes(t))).size;
      return Strings.get('#TRANSFORMATION_' + SETS[t]).replace(/[¡!¿?]/g, '').trim() + (n ? ' (' + w.have + ' ' + n + ')' : '');
    });
    return list.length ? w.set + ' ' + list.join(w.and) : '';
  }

  return {
    /** {desc, set, quality} of a thing: kind c, t, k or p (then id is the pill's effect). Null if there is nothing to say. */
    of(kind, id) {
      const at = OURS.indexOf(Strings.lang), own = at >= 0, w = STAT[Strings.lang] || STAT.en;
      if (kind === 't') id &= 32767;                               // a golden one is the same trinket, doubled
      const t = TEXTS[kind] && TEXTS[kind][id];
      const m = meta[kind] && meta[kind].get(id);
      if (!t) return m ? { own, desc: '', set: kind === 'c' ? sets(id, w) : '', quality: m.quality } : null;
      const say = (t[own ? at + 1 : 1] || '').replace(/\[([^\]]+)\]/g, (_, c) => inline(c, w));
      return { own, desc: stats(t[0], w).concat(say ? say.split('#') : []).join('#'), set: kind === 'c' ? sets(id, w) : '', quality: kind === 'c' && m ? m.quality : -1 };
    },
  };
})();

/** A thing's quality, 0 to 4, as stars: the game's own ink star (the Boss Rush's, completion_widget.png). Centred on x. */
function drawQuality(q, x, y) {
  const im = Res.image('gfx/ui/completion_widget.png'), b = im && bbox('star', im, 80, 112, 16, 16);
  if (!b || !(q >= 0)) return;
  const step = b.w + 2, x0 = Math.round(x - (4 * step - 2) / 2);
  for (let i = 0; i < 4; i++) {
    ctx.save(); if (i >= q) ctx.globalAlpha = 0.16;
    ctx.drawImage(im, 80 + b.x, 112 + b.y, b.w, b.h, x0 + i * step, Math.round(y), b.w, b.h);
    ctx.restore();
  }
}
