/* TboiDroid Duo, Copyright (C) 2026 espi0207 <https://github.com/espi0207/tboidroid-duo>
 * SPDX-License-Identifier: GPL-3.0-only */
/* The scripts' garbage: the game's own way of asking for it (sub_0086f320), with Lua's answer and with ours. In each of
 * several loads: that memory stays bounded, that every object with an end gets it, and how much work each way takes. */
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <time.h>
#include "lua.h"
#include "lauxlib.h"
#include "lualib.h"
#include "lstate.h"
#include "../duo_lua_gc.h"

static int g_made, g_ended;
static int ended(lua_State *L) { (void)L; ++g_ended; return 0; }
static int thing(lua_State *L) { lua_newuserdata(L, 24); luaL_setmetatable(L, "thing"); ++g_made; return 1; }

static struct { int d[10], n, hold, last, step; } E;
static void game_asks(lua_State *L, int ours) {          /* sub_0086f320, as it is */
    int (*gc)(lua_State *, int, int) = ours ? isaac_duo_lua_gc : lua_gc;
    int now = gc(L, LUA_GCCOUNT, 0), sum = 0, up = 1;
    E.d[E.n++ % 10] = now - (E.last < 0 ? now : E.last);
    E.last = now;
    for (int i = 0; i < 10; ++i) { sum += E.d[i]; if (E.d[i] < 0) up = 0; }
    if (up && sum > 0) { E.hold = 600; E.step += sum / 10; if (E.step > 10000) E.step = 10000; }
    else if (E.hold > 0) --E.hold;
    else { int c = E.step / 100; E.step -= c < 10 ? 10 : c; }
    if (E.step < 50) E.step = 50;
    gc(L, LUA_GCSTEP, E.step);
}
static double ms(void) { struct timespec t; clock_gettime(CLOCK_THREAD_CPUTIME_ID, &t); return t.tv_sec * 1e3 + t.tv_nsec / 1e6; }

static const char HEAP[] = "local n = ... ; keep = {} for i = 1, n do keep[i] = {i, tostring(i), {x = i}} end";
static const struct { const char *name, *frame; } LOAD[] = {
    {"nothing", ""},
    {"a little", "local s = '' for i = 1, 20 do s = s .. i end thing()"},
    {"a mod", "for i = 1, 200 do local t = {i, {i}} end for i = 1, 10 do thing() end"},
    {"a heavy mod", "for i = 1, 6000 do local t = {i, {i}, 'x' .. i} end for i = 1, 100 do thing() end"},
    {"one that keeps and lets go", "local f = ... ; hold = hold or {} hold[f % 900] = {thing(), {}, 'y' .. f} if f % 900 == 0 then hold = {} end"},
};

int main(int argc, char **argv) {                       /* with anything after its name, a heap as big as the game's too (two minutes) */
    int bad = 0, big = argc > 1 && argv[1] ? 64000 : 8000;
    for (int heap = 1000; heap <= big; heap *= 8) for (size_t l = 0; l < sizeof LOAD / sizeof *LOAD; ++l) {
        double cost[2], worst[2]; size_t top[2];
        for (int ours = 0; ours < 2; ++ours) {
            lua_State *L = luaL_newstate(); luaL_openlibs(L); memset(&E, 0, sizeof E); E.last = -1; E.step = 50; g_made = g_ended = 0;
            luaL_newmetatable(L, "thing"); lua_pushcfunction(L, ended); lua_setfield(L, -2, "__gc"); lua_pop(L, 1);
            lua_register(L, "thing", thing);
            if (luaL_loadstring(L, HEAP)) return 1;
            lua_pushinteger(L, heap); lua_call(L, 1, 0); lua_gc(L, LUA_GCCOLLECT, 0);
            size_t start = gettotalbytes(G(L)); int late = 0; cost[ours] = worst[ours] = 0; top[ours] = 0;
            if (luaL_loadstring(L, LOAD[l].frame)) return 1;
            for (int f = 1; f <= 7200; ++f) {
                lua_pushvalue(L, -1); lua_pushinteger(L, f); lua_call(L, 1, 0);
                double t = ms(); game_asks(L, ours); t = ms() - t; cost[ours] += t; if (t > worst[ours]) worst[ours] = t;
                if (gettotalbytes(G(L)) > top[ours]) top[ours] = gettotalbytes(G(L));
                if (f == 6000) late = g_made; }
            if (ours && l != 4 && g_ended < late) { printf("BAD: %d made by frame 6000, %d ended by 7200\n", late, g_ended); bad = 1; }
            if (ours && top[1] > 2 * start + (8u << 20)) { printf("BAD: from %zu KB to %zu KB\n", start >> 10, top[1] >> 10); bad = 1; }
            lua_close(L);
            if (g_ended != g_made) { printf("BAD: %d made, %d ended\n", g_made, g_ended); bad = 1; }
        }
        printf("%6d %-27s the game's %7.1f ms (worst frame %5.2f), top %6zu KB; ours %7.1f ms (%5.2f), %6zu KB\n", heap, LOAD[l].name, cost[0], worst[0], top[0] >> 10, cost[1], worst[1], top[1] >> 10);
    }
    puts(bad ? "duo_lua_gc_test: BAD" : "duo_lua_gc_test: ok");
    return bad;
}
