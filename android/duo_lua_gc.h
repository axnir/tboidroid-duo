/* TboiDroid Duo, Copyright (C) 2026 espi0207 <https://github.com/espi0207/tboidroid-duo>
 * SPDX-License-Identifier: GPL-3.0-only */
/* ---- Isaac Duo: the garbage of the scripts ----------------------------------
 *
 * In every frame the game (sub_0086f320) asks Lua how much memory it holds and then tells it to collect a little. If the
 * memory has not gone down in ten frames it asks for more the next time, up to 10 MB in a frame, and it takes ten seconds
 * of calm to ask for less. A few bytes in each frame are enough to fool that: with Isaac standing still in the first room
 * it ends up going over the 14 MB of the scripts three times a second to free 40 KB, a sixth of the work of the game's thread.
 *
 * Here a new round waits until there is something to collect (a sixteenth more memory than the last one left, and at least
 * 512 KB) or 600 frames have gone by; the game's own first setting takes some 300. And each round is spread over some 50
 * frames, whatever the game asks for. Lua's own collection, when memory grows fast, is as it was. It counts frames and not time, and
 * reads nothing of the game's: how much memory there is was never the same here and on a PC (pointers are twice as big). */
#include "lgc.h"
#define GC_FRAMES 600
int isaac_duo_lua_gc(lua_State *L, int what, int data) {
    static lua_State *of;
    static lu_mem left;                                /* what the last round left */
    static int since;
    if (what != LUA_GCSTEP || data <= 0) return lua_gc(L, what, data);
    global_State *g = G(L);
    if (of != g->mainthread) { of = g->mainthread; left = 0; since = 0; }
    ++since;
    const lu_mem more = left / 16 > 512 * 1024 ? left / 16 : 512 * 1024;
    if (g->gcstate == GCSpause && gettotalbytes(g) < left + more && since < GC_FRAMES) return 0;
    lu_mem most = gettotalbytes(g) / 24;
    if (most < 256 * 1024) most = 256 * 1024;
    if (issweepphase(g) || g->gcstate == GCScallfin) most /= 8;     /* Lua counts little for looking at an object there */
    const lu_byte was = g->gcrunning;
    g->gcrunning = 1;
    luaE_setdebt(g, g->GCdebt > 0 ? g->GCdebt + (l_mem)most : (l_mem)most);
    luaC_step(L);
    g->gcrunning = was;
    if (g->gcstate != GCSpause) return 0;
    left = gettotalbytes(g);
    since = 0;
    return 1;
}
