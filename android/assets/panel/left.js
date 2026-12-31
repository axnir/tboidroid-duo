/* TboiDroid Duo, Copyright (C) 2026 espi0207 <https://github.com/espi0207/tboidroid-duo>
 * SPDX-License-Identifier: GPL-3.0-only */
'use strict';
/* What the floor's map says of each room besides its kind: what was left there, with the icons of the game's own map
 * (minimap_icons.anm2), chosen and put in order as it does. And the devil's and the angels' chances, as its HUD has them. */

const Left = (() => {
  const HEART = { 2: 0, 3: 5, 4: 9, 6: 6, 7: 8, 8: 3, 10: 4, 11: 7, 12: 2 }, COIN = { 2: 1, 3: 2, 6: 1, 7: 3 };
  const CHEST = { 50: 4, 51: 1, 52: 0, 53: 7, 54: 4, 55: 4, 56: 6, 57: 9, 58: 4, 60: 8, 360: 5, 390: 4 };
  const BEGGAR = { 4: 0, 5: 2, 6: 0, 7: 3, 9: 4, 13: 5, 15: 2, 18: 1 };
  const SLOT = { 2: 3, 3: 4, 8: 1, 10: 6, 11: 1, 12: 0, 16: 5, 17: 7, 19: 8 };
  const PICKUP = {
    10: s => ['IconHeart', HEART[s] == null ? 1 : HEART[s]], 20: s => ['IconCoin', COIN[s] || 0], 30: s => ['IconKey', s === 2 ? 1 : s === 4 ? 2 : 0],
    40: s => ['IconBomb', s === 4 ? 1 : 0], 42: () => ['IconPoop', 0], 69: s => ['IconChest', s === 2 ? 3 : 2], 70: s => ['IconPill', (s & 2047) === 14 ? 1 : 0],
    90: s => ['IconBattery', s === 4 ? 1 : 0], 100: () => ['IconItem', 0], 350: () => ['IconTrinket', 0],
  };
  const ORDER = ['IconChristmasTree', 'IconPresent', 'IconHeart', 'IconItem', 'IconTrinket', 'IconChest', 'IconRune', 'IconCard', 'IconPill',
    'IconKey', 'IconBomb', 'IconPoop', 'IconCoin', 'IconBattery', 'IconBeggar', 'IconSlot', 'IconLadder', 'IconPortal'];
  function icon(t, v, s, rune) {
    if (t === 5 && v === 300) return [rune ? 'IconRune' : 'IconCard', 0];
    if (t === 5) return CHEST[v] != null ? ['IconChest', CHEST[v]] : PICKUP[v] ? PICKUP[v](s) : null;
    if (t === 6) return v === 14 ? null : BEGGAR[v] != null ? ['IconBeggar', BEGGAR[v]] : ['IconSlot', SLOT[v] == null ? 2 : SLOT[v]];
    return t === 0 ? ['IconLadder', 0] : t === 1000 ? ['IconPortal', 0] : t === 960 ? ['IconChristmasTree', 0] : t === 894 ? ['IconPresent', 0] : null;
  }
  return {
    /** "5.20.1,5.300r.33" as [type, variant, subtype, is it a rune]. */
    parse: s => [...String(s || '').matchAll(/(?:^|,)(\d+)\.(\d+)(r?)\.(\d+)(?=,|$)/g)].map(m => [+m[1], +m[2], +m[4], m[3] === 'r']),
    /** Their icons, [name, frame]: one of each kind, the best (its highest frame), in the game's order. */
    icons(things) {
      const by = {};
      for (const t of things) { const i = icon(...t); if (i) by[i[0]] = Math.max(i[1], by[i[0]] || 0); }
      return ORDER.filter(k => k in by).map(k => [k, by[k]]);
    },
    /** Where n icons go in a cell (up to 4), in parts of it. */
    places: n => n < 2 ? [[.5, .5]] : n === 2 ? [[.25, .5], [.75, .5]] : [[.25, .25], [.75, .25], [.25, .75], [.75, .75]].slice(0, n),
  };
})();

const Deals = {
  /** The rows of the deals' chances, [frame of hudstats2, chance]: devil and angels; with Duality both rooms open, and it is one. */
  rows: ([devil, angel, , both]) => both ? [[10, devil]] : [[6, devil], [7, angel]],
};

const Rooms = {
  /** Whether the map draws a room: its box (display flags 1 and 2), or only its icon (4: a secret room the Blue Map tells of). */
  boxed: (r, here) => !!(r.flags & 3 || r.visited > 0 || here),
  shown: (r, here) => !!(r.flags & 7 || r.visited > 0 || here),
  /** Where a room is on the floor, 13 rooms wide: its cells, [column, row]. The mirror's world is drawn the other way round. */
  cells: (grid, shape, mirror) => shape.map(([x, y]) => { const c = grid % 13 + x; return [mirror ? 12 - c : c, Math.floor(grid / 13) + y]; }),
  /** A room's icon by its kind. The bosses' challenge room is the challenge room's subtype 1. */
  icon: (type, subtype, icons) => type === 11 && subtype === 1 ? 'IconBossAmbushRoom' : icons[type],
};
