/* TboiDroid Duo, Copyright (C) 2026 espi0207 <https://github.com/espi0207/tboidroid-duo>
 * SPDX-License-Identifier: GPL-3.0-only */
#ifndef DUO_PLAYER_H
#define DUO_PLAYER_H
#include <stdint.h>

#define DUO_PLAYER_PAD  0x161cu        /* Player: their controller, as the game numbers them (h_place, jit_dispatch.c) */
#define DUO_PLAYER_SIZE 0x17a8u        /* as much of one as is read */

static inline int duo_player_ok(uint32_t p, uint32_t limit) { return p >= 0x10000u && p <= limit - DUO_PLAYER_SIZE; }

/** Who holds this device, out of the game's list of players [begin, end): the first with the controller `mine`. Playing with
 * others the list starts with the host. The first of all if it is not known, 0 if there is no list. */
static inline uint32_t duo_player_mine(uint32_t (*rd)(uint32_t), uint32_t begin, uint32_t end, int mine, uint32_t limit) {
    if (!begin || end <= begin || end - begin > 64u || ((end - begin) & 3u)) return 0;
    if (mine >= 0) for (uint32_t at = begin; at < end; at += 4u) {
        uint32_t q = rd(at);
        if (duo_player_ok(q, limit) && rd(q + DUO_PLAYER_PAD) == (uint32_t)mine) return q;
    }
    uint32_t p = rd(begin);
    return duo_player_ok(p, limit) ? p : 0;
}
#endif
