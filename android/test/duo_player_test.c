/* TboiDroid Duo, Copyright (C) 2026 espi0207 <https://github.com/espi0207/tboidroid-duo>
 * SPDX-License-Identifier: GPL-3.0-only
 * Whose things the touch buttons show: those of who holds the device, not of the first in the list (issue #6). */
#include <stdio.h>
#include <string.h>
#include "duo_player.h"

static uint32_t mem[0x10000];
static uint32_t rd(uint32_t a) { return a / 4u < sizeof mem / sizeof *mem && !(a & 3u) ? mem[a / 4u] : 0; }
static int bad, n;
static void is(const char *what, uint32_t got, uint32_t want) { ++n; if (got != want) { ++bad; printf("BAD %s: %x, not %x\n", what, got, want); } }

int main(void) {
    const uint32_t list = 0x100u, host = 0x12000u, me = 0x16000u, esau = 0x1a000u, limit = sizeof mem;
    mem[list / 4] = host; mem[list / 4 + 1] = me; mem[list / 4 + 2] = esau;
    mem[(host + DUO_PLAYER_PAD) / 4] = 3; mem[(me + DUO_PLAYER_PAD) / 4] = 1; mem[(esau + DUO_PLAYER_PAD) / 4] = 1;
    is("the guest of a room", duo_player_mine(rd, list, list + 8, 1, limit), me);
    is("the host", duo_player_mine(rd, list, list + 8, 3, limit), host);
    is("Jacob, not Esau", duo_player_mine(rd, list, list + 12, 1, limit), me);
    is("not known yet: the first", duo_player_mine(rd, list, list + 8, -1, limit), host);
    is("nobody has it: the first", duo_player_mine(rd, list, list + 8, 7, limit), host);
    is("alone, whatever was left from before", duo_player_mine(rd, list, list + 4, 1, limit), host);
    mem[(host + DUO_PLAYER_PAD) / 4] = 0;
    is("controller 0 is one too", duo_player_mine(rd, list, list + 8, 0, limit), host);
    is("no list", duo_player_mine(rd, 0, 0, 1, limit), 0);
    is("backwards", duo_player_mine(rd, list + 8, list, 1, limit), 0);
    is("crooked", duo_player_mine(rd, list, list + 6, 1, limit), 0);
    is("too long to be one", duo_player_mine(rd, list, list + 68, 1, limit), 0);
    mem[list / 4] = 0xfffffff0u;
    is("a first that is nowhere", duo_player_mine(rd, list, list + 4, -1, limit), 0);
    is("and it is not asked", duo_player_mine(rd, list, list + 8, 1, limit), me);
    printf("duo_player_test: %d checks, %d bad\n", n, bad);
    return bad != 0;
}
