/* TboiDroid Duo, Copyright (C) 2026 espi0207 <https://github.com/espi0207/tboidroid-duo>
 * SPDX-License-Identifier: GPL-3.0-only
 * What was left in each room, read as the game's own map reads it (issue #14). */
#include <stdio.h>
#include <string.h>
#include "duo_level.h"

static uint32_t mem[0x40000];
static uint32_t rd(uint32_t a) { return a / 4u < sizeof mem / sizeof *mem && !(a & 3u) ? mem[a / 4u] : 0xdeadbeefu; }
static void wr(uint32_t a, uint32_t v) { mem[a / 4u] = v; }
static int bad, n;
static char out[4096];
static void is(const char *what, const char *want) { ++n; if (strcmp(out, want)) { ++bad; printf("BAD %s: \"%s\", not \"%s\"\n", what, out, want); } }

enum { LEVEL = 0x10000, HEAP = 0x40000, LIMIT = sizeof mem };
static uint32_t top;
static uint32_t room(int i) { return LEVEL + DUO_LEVEL_ROOMS + (uint32_t)i * DUO_ROOM_SIZE; }
static void rooms(int k) { memset(mem, 0, sizeof mem); top = HEAP; wr(LEVEL + DUO_LEVEL_COUNT, (uint32_t)k); }
/* the things of a room go one after another: every one of a room before the next room's */
static uint32_t thing(int i, uint32_t type, uint32_t variant, uint32_t sub) {
    uint32_t d = room(i), at = top; top += DUO_THING_SIZE;
    if (!rd(d + DUO_ROOM_THINGS)) wr(d + DUO_ROOM_THINGS, at);
    wr(d + DUO_ROOM_THINGS + 4u, top);
    wr(at, type); wr(at + 4u, variant); wr(at + 8u, sub); wr(at + 0x28u, 0x43a00000u); wr(at + 0x2cu, 0x438c0000u);
    return at;
}
static void look(void) { memset(out, '?', sizeof out); duo_level_left(rd, LEVEL, LIMIT, out, sizeof out); }

int main(void) {
    rooms(3); look(); is("nothing anywhere", "");
    wr(room(1) + DUO_ROOM_SHOWN, 5); thing(1, 5, 20, 1); thing(1, 5, 10, 3); look(); is("a coin and a soul heart", "1=5.20.1,5.10.3;");
    thing(1, 5, 20, 1); look(); is("the same twice is said once", "1=5.20.1,5.10.3;");
    wr(room(1) + DUO_ROOM_SHOWN, 0); look(); is("a room the map does not show is not told", "");
    rooms(2); wr(room(0) + DUO_ROOM_SHOWN, 1); wr(thing(0, 5, 100, 118) + 0x14u, 15); look(); is("what is for sale is not left behind", "");
    rooms(2); wr(room(0) + DUO_ROOM_SHOWN, 1); { uint32_t a = thing(0, 5, 40, 1); wr(a + 0x28u, 0); wr(a + 0x2cu, 0x80000000u); } look(); is("nor what is nowhere", "");
    rooms(2); wr(room(0) + DUO_ROOM_SHOWN, 1); wr(thing(0, 5, 40, 1) + 0x28u, 0); look(); is("at the left edge it is", "0=5.40.1;");
    rooms(2); wr(room(0) + DUO_ROOM_SHOWN, 1); thing(0, 6, 4, 0); thing(0, 10, 0, 0); thing(0, 1000, 161, 980); thing(0, 1000, 161, 1); thing(0, 960, 10, 0); thing(0, 960, 11, 0); look();
    is("a beggar, a portal and a tree, not a fly", "0=6.4.0,1000.161.980,960.10.0;");
    rooms(2); wr(room(0) + DUO_ROOM_SHOWN, 1); thing(0, 894, 0, 0); look(); is("a present in a room not visited", "");
    wr(room(0) + DUO_ROOM_VISITS, 1); look(); is("and once it is", "0=894.0.0;");
    wr(HEAP + 0x20u, 0x00010000u); look(); is("and once it is open", "");
    rooms(2); wr(room(1) + DUO_ROOM_SHOWN, 1); wr(room(1) + DUO_ROOM_GRIDS, HEAP); wr(room(1) + DUO_ROOM_GRIDS + 4u, HEAP + 0x40u); wr(HEAP + 0x20u, 18); look(); is("a way down", "1=0.18.0;");
    /* what cannot be is not followed */
    rooms(2); wr(room(0) + DUO_ROOM_SHOWN, 1); wr(room(0) + DUO_ROOM_THINGS, HEAP); wr(room(0) + DUO_ROOM_THINGS + 4u, HEAP + 100u); look(); is("a crooked list", "");
    wr(room(0) + DUO_ROOM_THINGS, LIMIT - 0x10u); wr(room(0) + DUO_ROOM_THINGS + 4u, LIMIT - 0x10u + DUO_THING_SIZE); look(); is("a list past the end", "");
    wr(room(0) + DUO_ROOM_THINGS, HEAP + DUO_THING_SIZE); wr(room(0) + DUO_ROOM_THINGS + 4u, HEAP); look(); is("a backwards list", "");
    rooms(100000); look(); is("too many rooms to be a floor", "");
    rooms(2); top = HEAP; duo_level_left(rd, 0, LIMIT, out, sizeof out); is("no level", "");
    /* a room with everything, and little room to say it: whole rooms or nothing, never half a word */
    rooms(3); for (int r = 0; r < 3; ++r) { wr(room(r) + DUO_ROOM_SHOWN, 1); for (int k = 1; k <= 60; ++k) thing(r, 5, 300, (uint32_t)k); }
    look(); { int c = 0; for (char *p = out; *p; ++p) c += *p == ';'; ++n; if (c != 3) { ++bad; printf("BAD three full rooms: %d\n", c); } }
    for (int cap = 1; cap < 1600; ++cap) { char b[1700]; memset(b, 0x7f, sizeof b); int l = duo_level_left(rd, LEVEL, LIMIT, b, cap); ++n;
        if (l >= cap || b[l] || (l && b[l - 1] != ';') || b[cap] != 0x7f) { ++bad; printf("BAD cap %d: %d\n", cap, l); break; } }
    printf("duo_level_test: %d checks, %d bad\n", n, bad);
    return bad != 0;
}
