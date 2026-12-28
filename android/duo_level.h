/* TboiDroid Duo, Copyright (C) 2026 espi0207 <https://github.com/espi0207/tboidroid-duo>
 * SPDX-License-Identifier: GPL-3.0-only */
#ifndef DUO_LEVEL_H
#define DUO_LEVEL_H
#include <stdint.h>
#include <stdio.h>

/* The floor's rooms as the game keeps them, one after another in the order of Lua's ListIndex, and in each one what was
 * in it on leaving. The game's own map draws its icons from here (sub_009a2cd0); Lua does not give it. */
#define DUO_LEVEL_ROOMS  0x14u
#define DUO_LEVEL_COUNT  0x182ccu
#define DUO_ROOM_SIZE    0xb8u
#define DUO_ROOM_SHOWN   0x3cu        /* what the map shows of it: 0, nothing */
#define DUO_ROOM_VISITS  0x40u
#define DUO_ROOM_GRIDS   0x68u        /* begin and end: rocks, doors, stairs... 0x20 bytes each */
#define DUO_ROOM_THINGS  0x74u        /* begin and end: pickups, machines... */
#define DUO_THING_SIZE   0x78u
#define DUO_LEVEL_MAX    1024u

static inline int duo_level_list(uint32_t b, uint32_t e, uint32_t size, uint32_t limit) {
    return b >= 0x10000u && e > b && e <= limit && !(b & 3u) && !((e - b) % size) && (e - b) / size <= 4096u;
}

/** What was left in the floor's rooms, those the map looks at and has an icon for: "3=5.20.1,5.10.3;7=6.4.0;", room=type.variant.
 * subtype, each said once (stairs down: 0.18.0). A room that does not fit is left out whole. Returns its length. */
static inline int duo_level_left(uint32_t (*rd)(uint32_t), uint32_t level, uint32_t limit, char *dst, int cap) {
    int len = 0;
    if (cap < 1) return 0;
    dst[0] = 0;
    if (level < 0x10000u || level > limit - DUO_LEVEL_COUNT - 4u) return 0;
    const uint32_t count = rd(level + DUO_LEVEL_COUNT);
    if (!count || count > DUO_LEVEL_MAX || level + DUO_LEVEL_ROOMS + count * DUO_ROOM_SIZE > limit) return 0;
    for (uint32_t i = 0; i < count; ++i) {
        const uint32_t d = level + DUO_LEVEL_ROOMS + i * DUO_ROOM_SIZE;
        if (!rd(d + DUO_ROOM_SHOWN)) continue;
        uint32_t seen[64][3];
        int n = 0;
        uint32_t b = rd(d + DUO_ROOM_THINGS), e = rd(d + DUO_ROOM_THINGS + 4u);
        if (duo_level_list(b, e, DUO_THING_SIZE, limit)) for (; b < e && n < 63; b += DUO_THING_SIZE) {
            const uint32_t t = rd(b), v = rd(b + 4u), s = rd(b + 8u);
            if (t == 5u) {                                     /* not what is for sale, nor what has no place */
                if (rd(b + 0x14u) || !((rd(b + 0x28u) | rd(b + 0x2cu)) & 0x7fffffffu)) continue;
            } else if (t == 894u) {                            /* a present (v1.9.7.22): closed, where one has been */
                if (!rd(d + DUO_ROOM_VISITS) || (rd(b + 0x20u) >> 16 & 0xffu)) continue;
            } else if (t != 6u && !(t == 1000u && v == 161u && s == 980u) && !(t == 960u && v == 10u)) continue;
            int k = 0;
            while (k < n && (seen[k][0] != t || seen[k][1] != v || seen[k][2] != s)) ++k;
            if (k == n) { seen[n][0] = t; seen[n][1] = v; seen[n][2] = s; ++n; }
        }
        b = rd(d + DUO_ROOM_GRIDS); e = rd(d + DUO_ROOM_GRIDS + 4u);
        if (duo_level_list(b, e, 0x20u, limit)) for (; b < e; b += 0x20u) if (rd(b) == 18u) {
            seen[n][0] = 0; seen[n][1] = 18u; seen[n][2] = 0; ++n;
            break;
        }
        if (!n) continue;
        const int from = len;
        for (int k = 0; k <= n; ++k) {
            const int w = k == n ? snprintf(dst + len, (size_t)(cap - len), ";")
                : k ? snprintf(dst + len, (size_t)(cap - len), ",%u.%u.%u", seen[k][0], seen[k][1], seen[k][2])
                    : snprintf(dst + len, (size_t)(cap - len), "%u=%u.%u.%u", i, seen[k][0], seen[k][1], seen[k][2]);
            if (w < 0 || w >= cap - len) { len = from; dst[len] = 0; break; }
            len += w;
        }
    }
    return len;
}
#endif
