/* SPDX-License-Identifier: GPL-3.0-only
 * duo_lua_fast.h against the game's own two functions, copied call by call from its code (0x866620 and 0x865e70), over classes made at random. */
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include "lualib.h"
#include "lstate.h"
#include "../duo_lua_fast.h"
static int bad, n; static char ours_key;
static void ok(const char *what, int is) { ++n; if (!is) { ++bad; if (bad < 9) printf("BAD  %s\n", what); } }
static void field(lua_State *L, int at, const char *k) { at = lua_absindex(L, at); lua_pushstring(L, k); lua_rawget(L, at); }
static int game_index(lua_State *L) {
  lua_getmetatable(L, 1);
  for (;;) {
    lua_pushvalue(L, 2); lua_rawget(L, -2);
    if (lua_iscfunction(L, -1)) { lua_remove(L, -2); return 1; }
    if (lua_type(L, -1) != LUA_TNIL) return luaL_error(L, "not a cfunction");
    lua_settop(L, -2); field(L, -1, "__propget");
    if (lua_type(L, -1) != LUA_TTABLE) return luaL_error(L, "no __propget");
    lua_pushvalue(L, 2); lua_rawget(L, -2); lua_remove(L, -2);
    if (lua_iscfunction(L, -1)) { lua_remove(L, -2); lua_pushvalue(L, 1); lua_callk(L, 1, 1, 0, 0); return 1; }
    if (lua_type(L, -1) != LUA_TNIL) return luaL_error(L, "not a cfunction");
    lua_settop(L, -2); field(L, -1, "__parent");
    if (lua_type(L, -1) == LUA_TTABLE) { lua_remove(L, -2); continue; }
    if (lua_type(L, -1) != LUA_TNIL) return luaL_error(L, "__parent is not a table");
    return 1;
  }
}
static void *game_object(lua_State *L, int at, const void *of, const void *ours, int fixed_too) {     /* NULL: it is an error */
  int fixed; void *is = NULL, *end = NULL; int top = lua_gettop(L);
  lua_rawgetp(L, LUA_REGISTRYINDEX, of);
  if (lua_isuserdata(L, at)) {
    lua_getmetatable(L, at); lua_rawgetp(L, -1, ours);
    if (lua_type(L, -1) == LUA_TBOOLEAN) {
      lua_settop(L, -2); field(L, -1, "__const"); fixed = lua_type(L, -1) == LUA_TNIL; lua_settop(L, -2);
      if (fixed) { field(L, -2, "__const"); lua_replace(L, -3); }
      for (;;) {
        if (lua_rawequal(L, -1, -2)) { if (!fixed || fixed_too) is = lua_touserdata(L, at); break; }
        field(L, -1, "__parent"); if (lua_type(L, -1) != LUA_TTABLE) break;      /* with a parent that is neither, the game itself would close */
        lua_remove(L, -2);
      }
    }
  }
  lua_settop(L, top); return is ? is : end;
}
static int one(lua_State *L) { lua_pushfstring(L, "%d of %d", (int)lua_tointeger(L, lua_upvalueindex(1)), lua_gettop(L)); return 1; }
static int fails(lua_State *L) { return luaL_error(L, "inside"); }
static int nothing(lua_State *L) { (void)L; return 0; }
static int g_let;
static int fast_index(lua_State *L) { int r = duo_fast_index(L); if (r >= 0) return r; g_let += strcmp(lua_tostring(L, 2), "__parent") != 0; return game_index(L); }
static int pick(int of) { return rand() % of; }
static void value(lua_State *L, int odd) {                         /* something for a name: nearly always a function of C's */
  int k = pick(odd ? 12 : 9);
  if (k < 7) { lua_pushinteger(L, pick(1000)); lua_pushcclosure(L, one, 1); } else if (k == 7) lua_pushcfunction(L, nothing); else if (k == 8) lua_pushcfunction(L, fails); else if (k == 9) lua_pushinteger(L, 5); else if (k == 10) luaL_loadstring(L, "return 3"); else lua_pushboolean(L, 0);
}
static char keys[8]; static const char *const NAMES[] = { "Position", "HasCollectible", "ControllerIndex", "Type", "nope", "__parent", "__index" };
static void classes(lua_State *L, int odd) {                       /* eight, each with its fixed twin; a parent is an earlier one */
  for (int c = 0; c < 8; ++c) {
    int parent = c && pick(4) ? pick(c) : -1;
    lua_newtable(L); lua_newtable(L);                              /* the fixed one, the class */
    for (int t = -2; t <= -1; ++t) {
      int at = lua_absindex(L, t);
      if (!(odd && pick(12) == 0)) { lua_pushboolean(L, 1); lua_rawsetp(L, at, &ours_key); }
      for (int k = 0; k < 4; ++k) if (pick(4) == 0) { value(L, odd); lua_setfield(L, at, NAMES[k]); }
      if (!(odd && pick(12) == 0)) { lua_newtable(L); for (int k = 0; k < 4; ++k) if (pick(4) == 0) { value(L, odd); lua_setfield(L, -2, NAMES[k]); } lua_setfield(L, at, "__propget"); }
      if (parent >= 0) { lua_rawgetp(L, LUA_REGISTRYINDEX, &keys[parent]); if (t == -2) { lua_getfield(L, -1, "__const"); lua_remove(L, -2); } lua_setfield(L, at, "__parent"); }
      else if (odd && pick(9) == 0) { lua_pushinteger(L, 1); lua_setfield(L, at, "__parent"); }
    }
    lua_pushvalue(L, -2); lua_setfield(L, -2, "__const"); lua_rawsetp(L, LUA_REGISTRYINDEX, &keys[c]); lua_pop(L, 1);
  }
}
static void object(lua_State *L) {
  int k = pick(12); if (k == 0) { lua_newuserdata(L, 8); return; } if (k == 1) { lua_newtable(L); return; } if (k == 2) { lua_pushnil(L); return; }
  lua_newuserdata(L, 8); lua_rawgetp(L, LUA_REGISTRYINDEX, &keys[pick(8)]); if (pick(3) == 0) { lua_getfield(L, -1, "__const"); lua_remove(L, -2); } lua_setmetatable(L, -2);
}
/* What Lua throws away runs a function of the game's, on the game's stack: below where Lua was asked from, or it writes over what is there. */
static uint32_t seen; static int ends, high;
static int gone(lua_State *L) { (void)L; ++ends; if (g_lua_esp != seen) ++high; return 0; }
static void rubbish(lua_State *L) {
  for (int i = 0; i < 200; ++i) { lua_newuserdata(L, 8); lua_rawgetp(L, LUA_REGISTRYINDEX, &gone); lua_setmetatable(L, -2); lua_pop(L, 1); }
  G(L)->gcrunning = 1; luaE_setdebt(G(L), 1 << 20);
}
static void stack(void) {
  lua_State *L = luaL_newstate(); srand(1); classes(L, 0); lua_gc(L, LUA_GCSTOP, 0);
  lua_newtable(L); lua_pushcfunction(L, gone); lua_setfield(L, -2, "__gc"); lua_rawsetp(L, LUA_REGISTRYINDEX, &gone);
  lua_newuserdata(L, 8); lua_rawgetp(L, LUA_REGISTRYINDEX, &keys[0]); lua_setmetatable(L, -2);
  g_lua_esp = 9000; seen = 5000; rubbish(L); void *x = duo_object_at(5000, L, 1, &keys[0], &ours_key, 0);
  ok("something was thrown away while an object was looked at", ends > 0); ok("it ran below the game's own function", !high);
  ok("the object", x == lua_touserdata(L, 1)); ok("as it was", g_lua_esp == 9000);
  ends = high = 0; seen = 4000; lua_pushnumber(L, 1.5); rubbish(L); const char *t = duo_why_at(4000, L);
  ok("something was thrown away while the reason was read", ends > 0); ok("below, too", !high); ok("the reason", !strcmp(t, "1.5")); ok("as it was, too", g_lua_esp == 9000);
  g_lua_esp = 0; lua_gc(L, LUA_GCRESTART, 0); lua_close(L);
}
int main(void) {
  stack();
  int same = 0, objects = 0;
  for (int round = 0; round < 400; ++round) {
    lua_State *L = luaL_newstate(); srand(round); classes(L, round & 1); g_let = 0;
    for (int i = 0; i < 60; ++i) {
      char a[200], b[200]; int ra, rb;
      object(L);
      for (int c = 0; c < 8; ++c) for (int f = 0; f < 2; ++f) { int top = lua_gettop(L); void *x = game_object(L, top, &keys[c], &ours_key, f), *y = duo_fast_object(L, top, &keys[c], &ours_key, f);
        ok("the same object, or left to the game", x == y); ok("Lua's stack, as it was", lua_gettop(L) == top); objects += x != NULL; }
      if (!lua_isuserdata(L, -1) || !lua_getmetatable(L, -1)) { lua_pop(L, 1); continue; }
      lua_pop(L, 1); const char *name = NAMES[pick(7)];
      lua_pushcfunction(L, game_index); lua_pushvalue(L, -2); lua_pushstring(L, name); ra = lua_pcall(L, 2, 1, 0); snprintf(a, sizeof a, "%d %s", ra, luaL_tolstring(L, -1, NULL)); lua_pop(L, 2);
      lua_pushcfunction(L, fast_index); lua_pushvalue(L, -2); lua_pushstring(L, name); rb = lua_pcall(L, 2, 1, 0); snprintf(b, sizeof b, "%d %s", rb, luaL_tolstring(L, -1, NULL)); lua_pop(L, 2);
      if (strcmp(a, b)) { ok(a, 0); ok(b, 0); } else ok("the same", 1);
      same += !ra; ok("nothing left behind", lua_gettop(L) == 1); lua_pop(L, 1);
    }
    if (!(round & 1)) ok("with the game's own classes it is never left to it", !g_let);
    lua_close(L);
  }
  ok("there was something to look at", same > 2000 && objects > 2000);
  printf("%s  what the mods ask most, done here: %d checks\n", bad ? "BAD" : "good", n); return bad != 0;
}
