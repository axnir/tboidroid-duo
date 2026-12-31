/* TboiDroid Duo, Copyright (C) 2026 espi0207 <https://github.com/espi0207/tboidroid-duo>
 * SPDX-License-Identifier: GPL-3.0-only
 * node panel_left_test.js: the icons of what was left in a room, those of the game's own map and in its order (issue #14),
 * and the devil's and angels' share (issue #15). */
'use strict';
const fs = require('fs'), vm = require('vm'), path = require('path');
const c = vm.createContext({});
vm.runInContext(fs.readFileSync(path.join(__dirname, '../assets/panel/left.js'), 'utf8') + '\n;this.Left = Left; this.Deals = Deals; this.Rooms = Rooms;', c);
let n = 0, bad = 0;
const is = (what, got, want) => { n++; const g = JSON.stringify(got), w = JSON.stringify(want); if (g !== w) { bad++; console.log(`BAD ${what}: ${g}, not ${w}`); } };
const of = s => c.Left.icons(c.Left.parse(s)).map(i => i.join(' '));
is('nothing', of(''), []); is('nothing at all', of(undefined), []);
is('hearts', ['5.10.1', '5.10.2', '5.10.3', '5.10.4', '5.10.5', '5.10.6', '5.10.7', '5.10.8', '5.10.9', '5.10.10', '5.10.11', '5.10.12', '5.10.0'].map(s => of(s)[0]),
  [1, 0, 5, 9, 1, 6, 8, 3, 1, 4, 7, 2, 1].map(f => 'IconHeart ' + f));
is('coins', [1, 2, 3, 4, 5, 6, 7].map(s => of('5.20.' + s)[0]), [0, 1, 2, 0, 0, 1, 3].map(f => 'IconCoin ' + f));
is('keys', [1, 2, 3, 4].map(s => of('5.30.' + s)[0]), [0, 1, 0, 2].map(f => 'IconKey ' + f));
is('bombs', [1, 2, 4].map(s => of('5.40.' + s)[0]), [0, 0, 1].map(f => 'IconBomb ' + f));
is('pills', [3, 14, 2048 + 14].map(s => of('5.70.' + s)[0]), [0, 1, 1].map(f => 'IconPill ' + f));
is('batteries', [1, 4].map(s => of('5.90.' + s)[0]), [0, 1].map(f => 'IconBattery ' + f));
is('chests', [50, 51, 52, 53, 54, 55, 56, 57, 58, 60, 360, 390].map(v => of(`5.${v}.1`)[0]), [4, 1, 0, 7, 4, 4, 6, 9, 4, 8, 5, 4].map(f => 'IconChest ' + f));
is('bags', [1, 2].map(s => of('5.69.' + s)[0]), [2, 3].map(f => 'IconChest ' + f));
is('card, rune', [of('5.300.1'), of('5.300r.33')], [['IconCard 0'], ['IconRune 0']]);
is('item, trinket, poop', [of('5.100.118'), of('5.350.5'), of('5.42.0')], [['IconItem 0'], ['IconTrinket 0'], ['IconPoop 0']]);
is('machines', [1, 2, 3, 8, 10, 11, 12, 16, 17, 19, 20].map(v => of(`6.${v}.0`)[0]), [2, 3, 4, 1, 6, 1, 0, 5, 7, 8, 2].map(f => 'IconSlot ' + f));
is('beggars', [4, 5, 6, 7, 9, 13, 15, 18].map(v => of(`6.${v}.0`)[0]), [0, 2, 0, 3, 4, 5, 2, 1].map(f => 'IconBeggar ' + f));
is('a donation machine\'s neighbour the map leaves out', of('6.14.0'), []);
is('ways', [of('0.18.0'), of('1000.161.980'), of('960.10.0'), of('894.0.0')], [['IconLadder 0'], ['IconPortal 0'], ['IconChristmasTree 0'], ['IconPresent 0']]);
is('things it has no icon for', of('5.41.1,5.110.0,5.370.0,7.1.1'), []);
is('the best of each kind', of('5.10.2,5.10.3,5.10.1,5.20.1,5.20.3'), ['IconHeart 5', 'IconCoin 2']);
is('the game\'s order', of('6.3.0,6.4.0,5.90.1,5.20.1,5.42.0,5.40.1,5.30.1,5.70.1,5.300.1,5.300r.40,5.50.1,5.350.1,5.100.1,5.10.1,0.18.0,1000.161.980'),
  ['IconHeart 1', 'IconItem 0', 'IconTrinket 0', 'IconChest 4', 'IconRune 0', 'IconCard 0', 'IconPill 0', 'IconKey 0', 'IconBomb 0', 'IconPoop 0', 'IconCoin 0', 'IconBattery 0', 'IconBeggar 0', 'IconSlot 4', 'IconLadder 0', 'IconPortal 0']);
is('broken words', of('5.10,,x,5..1,5.20.1'), ['IconCoin 0']);
// where they go in a cell, in fractions of it: the middle; two in a row; four corners
is('one', c.Left.places(1), [[.5, .5]]); is('two', c.Left.places(2), [[.25, .5], [.75, .5]]);
is('four', c.Left.places(4), [[.25, .25], [.75, .25], [.25, .75], [.75, .75]]); is('three', c.Left.places(3), [[.25, .25], [.75, .25], [.25, .75]]);
// the rows of the devil's and the angels' chances: [icon in hudstats2, chance]
is('apart', c.Deals.rows([.34, 0, .01, 0]), [[6, .34], [7, 0]]);
is('with Duality one is both', c.Deals.rows([.34, .34, .01, 1]), [[10, .34]]);
is('a snapshot without the last word', c.Deals.rows([.34, .1, .01]), [[6, .34], [7, .1]]);
// which rooms the map draws: 1 its box, 4 only its icon (the Blue Map's secret rooms), and those one has been in
const R = (flags, visited, here) => [c.Rooms.shown({ flags, visited }, here), c.Rooms.boxed({ flags, visited }, here)];
is('unknown', R(0, 0), [false, false]); is('seen', R(1, 0), [true, true]); is('shadow', R(2, 0), [true, true]); is('seen with its icon', R(5, 0), [true, true]);
is('only the icon', R(4, 0), [true, false]); is('been in', R(0, 1), [true, true]); is('in it', R(4, 0, true), [true, true]);
// the challenge room and the bosses' one: its subtype says it, whatever its layout
is('challenge rooms', [[11, 0], [11, 1], [5, 1], [4, 34]].map(a => c.Rooms.icon(...a, { 4: 'T', 5: 'B', 11: 'IconAmbushRoom' })), ['IconAmbushRoom', 'IconBossAmbushRoom', 'B', 'T']);
// a room's cells on the 13 x 13 floor; in the mirror's world the map is the other way round, as in the game
is('an L', c.Rooms.cells(84, [[1, 0], [0, 1], [1, 1]], false), [[7, 6], [6, 7], [7, 7]]);
is('an L in the mirror', c.Rooms.cells(84, [[1, 0], [0, 1], [1, 1]], true), [[5, 6], [6, 7], [5, 7]]);
console.log(`panel_left_test: ${n} checks, ${bad} bad`);
process.exit(bad ? 1 : 0);
