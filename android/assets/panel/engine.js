/* TboiDroid Duo, Copyright (C) 2026 espi0207 <https://github.com/espi0207/tboidroid-duo>
 * SPDX-License-Identifier: GPL-3.0-only */
'use strict';
/* Isaac Duo panel engine: draws with the game's own files, the way the game reads them.
 *   - images: /game/<path>, decoded from the player's archives by the app (GameArchive)
 *   - .anm2:  the game's sprite animation format (spritesheets, layers, frames, pivots)
 *   - .fnt:   the game's bitmap fonts (BMFont binary, version 3)
 *   - stringtable.sta: the game's text table, every language
 * Nothing here is invented art: when a file is missing, the thing is simply not drawn. */

const Res = (() => {
  const MAX_IMAGE_BYTES = 48 << 20;
  const images = new Map();      // lower-case path -> {img, ok, failed}, in LRU order
  const texts = new Map();
  let imageBytes = 0, onLoad = () => {};
  const sizeOf = im => im && im.width && im.height ? im.width * im.height * 4 : 0;
  function trimImages() {
    while (images.size > 24 && imageBytes > MAX_IMAGE_BYTES) {
      const k = images.keys().next().value, e = images.get(k);
      imageBytes -= sizeOf(e.img);
      images.delete(k);
    }
  }
  const norm = p => p.replace(/\\/g, '/').replace(/^\.?\//, '').replace(/^resources\//i, '');
  // the game's files; "mods/..." are the files of the mods Isaac Duo brings (from the APK)
  const url = p => (norm(p).startsWith('mods/') ? '/' : '/game/') + norm(p).split('/').map(encodeURIComponent).join('/');
  return {
    set onload(f) { onLoad = f; },
    norm,
    /** The image now, or null (and it starts loading; onload fires when it arrives). */
    image(path) {
      if (!path) return null;
      const k = norm(path).toLowerCase();
      let e = images.get(k);
      if (e) {
        images.delete(k); images.set(k, e);                  // most recently used
      } else {
        e = { img: new Image(), ok: false, failed: false };
        e.img.onload = () => { e.ok = true; imageBytes += sizeOf(e.img); trimImages(); onLoad(); };
        e.img.onerror = () => { e.failed = true; };
        e.img.src = url(path);
        images.set(k, e);
      }
      return e.ok ? e.img : null;
    },
    imageAsync(path) {
      return new Promise(res => {
        const k = norm(path).toLowerCase();
        const im = this.image(path);
        if (im) return res(im);
        const e = images.get(k);
        e.img.addEventListener('load', () => res(e.img), { once: true });
        e.img.addEventListener('error', () => res(null), { once: true });
      });
    },
    /** Changes an image once it is loaded: fn draws on a copy, which takes its place. */
    async edit(path, fn) {
      const im = await this.imageAsync(path);
      if (!im) return;
      const c = document.createElement('canvas');
      c.width = im.width; c.height = im.height;
      const g = c.getContext('2d');
      g.drawImage(im, 0, 0);
      fn(g);
      const e = images.get(norm(path).toLowerCase());
      if (!e) return;
      imageBytes += sizeOf(c) - sizeOf(e.img);
      e.img = c;
      trimImages();
      onLoad();
    },
    /** Lets go of an image that is no longer needed (a big sheet a smaller copy was made from). */
    forget(path) { const k = norm(path).toLowerCase(), e = images.get(k); if (e) { imageBytes -= sizeOf(e.img); images.delete(k); } },
    failed(path) { const e = images.get(norm(path).toLowerCase()); return !!(e && e.failed); },
    async text(path) {
      const k = norm(path).toLowerCase();
      if (!texts.has(k)) texts.set(k, fetch(url(path)).then(r => r.ok ? r.text() : null).catch(() => null));
      return texts.get(k);
    },
    async bytes(path) {
      const r = await fetch(url(path)).catch(() => null);
      return r && r.ok ? new Uint8Array(await r.arrayBuffer()) : null;
    },
  };
})();

/* ---- anm2 -------------------------------------------------------------------------------- */

class Anm2 {
  static async load(path) {
    const xml = await Res.text(path);
    if (!xml) return null;
    return new Anm2(xml, Res.norm(path).replace(/[^/]*$/, ''));
  }

  constructor(xml, dir) {
    const doc = new DOMParser().parseFromString(xml, 'text/xml');
    const num = (e, a, d = 0) => { const v = e.getAttribute(a); return v == null ? d : parseFloat(v); };
    const bool = (e, a) => (e.getAttribute(a) || '').toLowerCase() !== 'false';
    this.sheets = {};
    for (const s of doc.querySelectorAll('Spritesheets > Spritesheet')) this.sheets[s.getAttribute('Id')] = dir + s.getAttribute('Path');
    this.layerSheet = {};
    this.layerName = {};
    for (const l of doc.querySelectorAll('Layers > Layer')) {
      this.layerSheet[l.getAttribute('Id')] = l.getAttribute('SpritesheetId');
      this.layerName[l.getAttribute('Id')] = l.getAttribute('Name');
    }
    const frame = f => ({
      x: num(f, 'XPosition'), y: num(f, 'YPosition'), px: num(f, 'XPivot'), py: num(f, 'YPivot'),
      cx: num(f, 'XCrop'), cy: num(f, 'YCrop'), w: num(f, 'Width'), h: num(f, 'Height'),
      sx: num(f, 'XScale', 100) / 100, sy: num(f, 'YScale', 100) / 100, delay: Math.max(1, num(f, 'Delay', 1)),
      vis: bool(f, 'Visible'), a: num(f, 'AlphaTint', 255) / 255, rot: num(f, 'Rotation'),
      r: num(f, 'RedTint', 255), g: num(f, 'GreenTint', 255), b: num(f, 'BlueTint', 255),
      interp: (f.getAttribute('Interpolated') || '').toLowerCase() === 'true',
    });
    this.anims = {};
    this.defaultAnim = (doc.querySelector('Animations') || doc.documentElement).getAttribute('DefaultAnimation');
    for (const a of doc.querySelectorAll('Animations > Animation')) {
      const root = [...a.querySelectorAll('RootAnimation > Frame')].map(frame);
      const layers = [...a.querySelectorAll('LayerAnimations > LayerAnimation')].map(la => ({
        id: la.getAttribute('LayerId'), vis: bool(la, 'Visible'), frames: [...la.querySelectorAll('Frame')].map(frame),
      }));
      this.anims[a.getAttribute('Name')] = {
        length: Math.max(1, num(a, 'FrameNum', 1)), loop: (a.getAttribute('Loop') || '').toLowerCase() === 'true', root, layers,
      };
    }
  }

  has(name) { return !!this.anims[name]; }
  length(name) { const a = this.anims[name]; return a ? a.length : 0; }

  /** The frame of a track at animation time t (in game frames), interpolated like the game does. */
  static at(frames, t) {
    let start = 0;
    for (let i = 0; i < frames.length; i++) {
      const f = frames[i];
      if (t < start + f.delay || i === frames.length - 1) {
        if (f.interp && i + 1 < frames.length) {
          const n = frames[i + 1], k = Math.min(1, (t - start) / f.delay);
          return Object.assign({}, f, {
            x: f.x + (n.x - f.x) * k, y: f.y + (n.y - f.y) * k, sx: f.sx + (n.sx - f.sx) * k, sy: f.sy + (n.sy - f.sy) * k,
            a: f.a + (n.a - f.a) * k, rot: f.rot + (n.rot - f.rot) * k,
          });
        }
        return f;
      }
      start += f.delay;
    }
    return frames[frames.length - 1];
  }

  /** Draws animation `name` at frame time t (game frames, 30/s); returns false if a sheet is not loaded yet. o.still: that
   * very frame, as the game sets it, even past the length the animation says it has (the map's coins). */
  draw(ctx, name, t, x, y, o = {}) {
    const a = this.anims[name];
    if (!a) return true;
    let tt = t;
    if (o.still) tt = t; else if (a.loop) tt = ((t % a.length) + a.length) % a.length; else tt = Math.min(t, a.length - 1);
    const root = a.root.length ? Anm2.at(a.root, tt) : { x: 0, y: 0, sx: 1, sy: 1, a: 1, rot: 0 };
    let all = true;
    for (const l of a.layers) {
      if (!l.vis || !l.frames.length) continue;
      if (o.only && !o.only.includes(this.layerName[l.id])) continue;
      if (o.skip && o.skip.includes(this.layerName[l.id])) continue;
      const f = Anm2.at(l.frames, tt);
      if (!f.vis || f.w <= 0 || f.h <= 0) continue;
      const sheet = o.sheet && o.sheetLayer === this.layerName[l.id] ? o.sheet : this.sheets[this.layerSheet[l.id]];
      const img = Res.image(sheet);
      if (!img) { all = false; continue; }
      ctx.save();
      ctx.globalAlpha *= f.a * root.a * (o.alpha == null ? 1 : o.alpha);
      ctx.translate(Math.round(x + root.x * (o.scale || 1)), Math.round(y + root.y * (o.scale || 1)));
      if (o.scale) ctx.scale(o.scale, o.scale);
      if (o.flipX) ctx.scale(-1, 1);
      ctx.scale(root.sx, root.sy);
      ctx.translate(f.x, f.y);
      if (f.rot) ctx.rotate(f.rot * Math.PI / 180);
      ctx.scale(f.sx, f.sy);
      ctx.drawImage(img, f.cx, f.cy, f.w, f.h, -f.px, -f.py, f.w, f.h);
      ctx.restore();
    }
    return all;
  }
}

/* ---- bitmap fonts --------------------------------------------------------------------------- */

class BitFont {
  static async load(path) {
    const b = await Res.bytes(path);
    if (!b || b[0] !== 66 || b[1] !== 77 || b[2] !== 70) return null;
    return new BitFont(b, Res.norm(path).replace(/[^/]*$/, ''));
  }

  constructor(b, dir) {
    const dv = new DataView(b.buffer, b.byteOffset, b.byteLength);
    this.chars = new Map();
    this.kern = new Map();
    this.pages = [];
    let i = 4;
    while (i + 5 <= b.length) {
      const type = b[i], size = dv.getUint32(i + 1, true), d = i + 5;
      if (type === 2) {
        this.lineHeight = dv.getUint16(d, true);
        this.base = dv.getUint16(d + 2, true);
      } else if (type === 3) {
        let s = d;
        while (s < d + size) {
          let e = s;
          while (e < d + size && b[e]) e++;
          this.pages.push(dir + new TextDecoder().decode(b.subarray(s, e)));
          s = e + 1;
        }
      } else if (type === 4) {
        for (let c = d; c + 20 <= d + size; c += 20) {
          this.chars.set(dv.getUint32(c, true), {
            x: dv.getUint16(c + 4, true), y: dv.getUint16(c + 6, true), w: dv.getUint16(c + 8, true), h: dv.getUint16(c + 10, true),
            xo: dv.getInt16(c + 12, true), yo: dv.getInt16(c + 14, true), adv: dv.getInt16(c + 16, true), page: b[c + 18],
          });
        }
      } else if (type === 5) {
        for (let c = d; c + 10 <= d + size; c += 10) this.kern.set(dv.getUint32(c, true) * 65536 + dv.getUint32(c + 4, true), dv.getInt16(c + 8, true));
      }
      i = d + size;
    }
    this.tinted = new Map();
  }

  ready() { return !!this.atlas || this.pages.every(p => Res.image(p)); }

  /* ---- a small sheet of its own ------------------------------------------------------------------------------
   * teammeatex, the game's font for other languages, holds every script in one 4096 x 2048 page. A panel needs a few
   * hundred of its letters: they are packed into a small sheet, the ones `first` accepts straight away and, with
   * `more`, any other the moment a text asks for it (Chinese, Japanese, Korean). */
  async pack(first, more) {
    const img = await Res.imageAsync(this.pages[0]);
    if (!img) return null;
    const f = Object.create(BitFont.prototype);
    Object.assign(f, { lineHeight: this.lineHeight, base: this.base, kern: this.kern, chars: new Map(), tinted: new Map(), pages: [],
                       all: this.chars, src: img, pen: { x: 0, y: 0, row: 0 } });
    f.atlas = document.createElement('canvas');
    f.atlas.width = 512; f.atlas.height = more ? 2048 : 512;
    for (const c of this.chars.keys()) if (first(c)) f.add(c);
    if (!more) { f.src = null; f.all = null; Res.forget(this.pages[0]); }
    return f;
  }
  /** Copies one letter into the sheet, and into the coloured copies there already are. */
  add(code) {
    const g = this.src && this.all.get(code);
    if (!g || g.page !== 0) return null;
    const p = this.pen;
    if (p.x + g.w + 1 > this.atlas.width) { p.x = 0; p.y += p.row + 1; p.row = 0; }
    if (p.y + g.h > this.atlas.height) return null;
    const n = Object.assign({}, g, { x: p.x, y: p.y, page: 0 });
    p.x += g.w + 1; p.row = Math.max(p.row, g.h);
    this.chars.set(code, n);
    if (g.w && g.h) {
      this.atlas.getContext('2d').drawImage(this.src, g.x, g.y, g.w, g.h, n.x, n.y, g.w, g.h);
      for (const [k, c] of this.tinted) this.tint(c, k.slice(1), n);
    }
    return n;
  }
  /** Colours one letter of a coloured copy (multiply: a white letter takes the colour, a baked shadow stays dark). */
  tint(c, color, n) {
    const t = document.createElement('canvas');
    t.width = n.w; t.height = n.h;
    const x = t.getContext('2d');
    x.drawImage(this.atlas, n.x, n.y, n.w, n.h, 0, 0, n.w, n.h);
    x.globalCompositeOperation = 'multiply'; x.fillStyle = color; x.fillRect(0, 0, n.w, n.h);
    x.globalCompositeOperation = 'destination-in'; x.drawImage(this.atlas, n.x, n.y, n.w, n.h, 0, 0, n.w, n.h);
    const to = c.getContext('2d');
    to.globalCompositeOperation = 'source-over';               // page() leaves it on destination-in
    to.drawImage(t, n.x, n.y);
  }

  /** A copy of page p tinted by colour (multiply: a white glyph takes the colour, a baked shadow stays dark). */
  page(p, color) {
    const img = this.atlas || Res.image(this.pages[p]);
    if (!img) return null;
    if (!color) return img;
    const k = p + color;
    let c = this.tinted.get(k);
    if (!c) {
      c = document.createElement('canvas');
      c.width = img.width; c.height = img.height;
      const x = c.getContext('2d');
      x.drawImage(img, 0, 0);
      x.globalCompositeOperation = 'multiply';
      x.fillStyle = color;
      x.fillRect(0, 0, c.width, c.height);
      x.globalCompositeOperation = 'destination-in';
      x.drawImage(img, 0, 0);
      this.tinted.set(k, c);
    }
    return c;
  }

  own(code) { return this.chars.get(code) || (this.src ? this.add(code) : null); }
  /** The letter and the font it comes from: this one, else `fallback`, else a question mark. */
  glyph(code) {
    let g = this.own(code);
    if (g) return [g, this];
    if (this.fallback && (g = this.fallback.own(code))) return [g, this.fallback];
    return [this.chars.get(63), this];
  }

  width(s) {
    let w = 0, prev = 0;
    for (const ch of String(s)) {
      const code = ch.codePointAt(0), [g] = this.glyph(code);
      if (!g) continue;
      w += g.adv + (this.kern.get(prev * 65536 + code) || 0);
      prev = code;
    }
    return w;
  }

  /** Draws s with its left (align 0), centre (0.5) or right (1) at x and its top at y. */
  draw(ctx, s, x, y, o = {}) {
    s = String(s);
    const w = this.width(s);
    let cx = Math.round(x - w * (o.align || 0)), prev = 0;
    const cy = Math.round(y);
    for (const ch of s) {
      const code = ch.codePointAt(0), [g, f] = this.glyph(code);
      if (!g) continue;
      cx += this.kern.get(prev * 65536 + code) || 0;
      const pg = f.page(g.page, o.color);
      if (pg && g.w && g.h) ctx.drawImage(pg, g.x, g.y, g.w, g.h, cx + g.xo, cy + g.yo + (f === this ? 0 : this.base - f.base), g.w, g.h);
      cx += g.adv;
      prev = code;
    }
    return w;
  }

  /** Splits s into lines no wider than maxW (by words; a word longer than a line is cut). */
  wrap(s, maxW) {
    const out = [];
    for (const para of String(s).split(/\n|\\n/)) {
      let line = '';
      for (const word of para.split(/\s+/)) {
        if (!word) continue;
        const t = line ? line + ' ' + word : word;
        if (this.width(t) <= maxW) { line = t; continue; }
        if (line) out.push(line);
        line = word;
        while (this.width(line) > maxW && line.length > 1) {
          let k = line.length - 1;
          while (k > 1 && this.width(line.slice(0, k)) > maxW) k--;
          out.push(line.slice(0, k));
          line = line.slice(k);
        }
      }
      out.push(line);
    }
    return out;
  }
}

/* ---- the game's text table ----------------------------------------------------------------- */

const Strings = (() => {
  const LANG = { en: 1, jp: 2, ja: 2, kr: 3, ko: 3, zh: 4, ru: 5, de: 6, es: 7, sp: 7, fr: 8 };
  let table = new Map(), lang = '', loading = null;
  return {
    get lang() { return lang; },
    /** Loads the game's strings for a language code (the game's Options.Language). */
    async use(code) {
      code = (code || 'en').toLowerCase();
      if (!(code in LANG)) code = 'en';
      if (code === lang && !loading) return;
      lang = code;
      const want = LANG[code];
      loading = (async () => {
        const xml = await Res.text('stringtable.sta');
        const t = new Map();
        if (xml) {
          const keyRe = /<key name="([^"]+)">([\s\S]*?)<\/key>/g;
          const strRe = /<string>([\s\S]*?)<\/string>|<string\s*\/>/g;
          let m;
          while ((m = keyRe.exec(xml))) {
            const parts = [];
            let s;
            strRe.lastIndex = 0;
            while ((s = strRe.exec(m[2]))) parts.push(s[1] || '');
            let v = parts[want - 1] || '';
            if (!v) v = parts[0] || '';
            t.set(m[1], v.replace(/&amp;/g, '&').replace(/&lt;/g, '<').replace(/&gt;/g, '>').replace(/&quot;/g, '"').replace(/&apos;/g, "'"));
          }
        }
        if (lang === code) table = t;
        loading = null;
      })();
      return loading;
    },
    /** "#KEY" or "KEY" -> the game's text; anything else (a mod's plain name) unchanged. */
    get(s) {
      if (!s) return '';
      const k = s[0] === '#' ? s.slice(1) : s;
      return table.get(k) || (s[0] === '#' || /^[A-Z0-9_]+$/.test(s) ? k.replace(/_(NAME|DESCRIPTION)$/, '').replace(/_/g, ' ') : s);
    },
    has(k) { return table.has(k); },
  };
})();
