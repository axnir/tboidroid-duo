#!/usr/bin/env python3
# TboiDroid Duo, Copyright (C) 2026 espi0207 <https://github.com/espi0207/tboidroid-duo>
# SPDX-License-Identifier: GPL-3.0-only
"""android/texts/*.txt -> android/assets/panel/texts.js.
c1, c2, c3 (collectibles), t (trinkets), k (cards and runes) and p (pills): a line each, id|stat changes|Spanish|English.
fr, de, ru: a line each, kind and id|text, only for what has words; decimals with a point, as in the others."""
import json, pathlib, re
D = pathlib.Path(__file__).parent
read = lambda f: (D / (f + '.txt')).read_text(encoding='utf8').splitlines()
LANGS = ('fr', 'de', 'ru')
other = {l: dict(x.split('|', 1) for x in read(l)) for l in LANGS}
def comma(s):                                      # 3.5 -> 3,5, but not inside [ ], where tell.js does it
    return re.sub(r'\[[^\]]*\]|(\d)\.(\d)', lambda m: m[0] if m[1] is None else m[1] + ',' + m[2], s)
out = []
for kind, files in (('c', ('c1', 'c2', 'c3')), ('t', ('t',)), ('k', ('k',)), ('p', ('p',))):
    rows = {}
    for f in files:
        for line in read(f):
            i, stats, es, en = line.split('|')
            assert int(i) not in rows, (kind, i)
            more = [comma(other[l].pop(kind + i)) if en else '' for l in LANGS]
            codes = lambda s: sorted(re.findall(r'\[[^\]]*\]', s))
            for l, x in zip(LANGS, more): assert codes(x) == codes(en) and x.count('#') == en.count('#'), (l, kind, i)
            rows[int(i)] = [stats, en, es] + more if en else [stats]
    out.append(f'  {kind}: {{\n' + ''.join(f'    {i}: {json.dumps(rows[i], ensure_ascii=False)},\n' for i in sorted(rows)) + '  },\n')
assert not any(other.values()), other
(D / '../assets/panel/texts.js').write_text("""'use strict';
/* TboiDroid Duo: what every collectible (c), trinket (t), card or rune (k) and pill effect (p) does, in this project's own
 * words: [stat changes, English, Spanish, French, German, Russian]. "#" starts a line; stat changes are written T+0.7 and
 * spelt out by tell.js, also inside [ ]. Made by android/texts/make.py. */
const TEXTS = {
""" + ''.join(out) + '};\n', encoding='utf8')
