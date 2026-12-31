/* TboiDroid Duo, Copyright (C) 2026 espi0207 <https://github.com/espi0207/tboidroid-duo>
 * SPDX-License-Identifier: GPL-3.0-only */
/* What the mods ask the game most, done here.
 *
 * Each time a mod reads something of an object of the game (player.Position, or the function it is about to call) the game's own
 * lookup runs, the one LuaBridge brings, and it asks Lua some fifteen things, each through the translator: with a few big mods that
 * is thousands of times for each step, and twice as many with two players. These two do the same with the same tables. Only what
 * goes well: if anything is not as it should be, they leave Lua's stack as it was and the game does it, with its own errors. */
#ifndef DUO_LUA_FAST_H
#define DUO_LUA_FAST_H
#include "lua.h"
#include "lauxlib.h"
/* object, name: 1, what it is worth on top; -1: the game has to do it */
static int duo_fast_index(lua_State *L) {
  int top = lua_gettop(L);
  if (top != 2 || !lua_getmetatable(L, 1)) return -1;
  for (int far = 0; far < 32; ++far) {                             /* the class is on top; its parents, one by one, in its place */
    if (!lua_istable(L, -1)) break;
    lua_pushvalue(L, 2); lua_rawget(L, -2);
    if (lua_iscfunction(L, -1)) return 1;
    if (!lua_isnil(L, -1)) break;
    lua_pushliteral(L, "__propget"); lua_rawget(L, -3);
    if (!lua_istable(L, -1)) break;
    lua_pushvalue(L, 2); lua_rawget(L, -2);
    if (lua_iscfunction(L, -1)) { lua_pushvalue(L, 1); lua_call(L, 1, 1); return 1; }
    if (!lua_isnil(L, -1)) break;
    lua_pop(L, 3);
    lua_pushliteral(L, "__parent"); lua_rawget(L, -2);
    if (lua_isnil(L, -1)) return 1;
    lua_remove(L, -2);
  }
  lua_settop(L, top); return -1;
}
/* the object at a place (from 1), if it is of the class kept under that key or of one that comes from it; NULL: the game has to do it */
static void *duo_fast_object(lua_State *L, int at, const void *of, const void *ours, int fixed_too) {
  int top = lua_gettop(L), fixed; void *is = NULL;
  if (at < 1 || at > top || !lua_isuserdata(L, at) || !lua_checkstack(L, 8)) return NULL;
  lua_rawgetp(L, LUA_REGISTRYINDEX, of);                           /* top + 1: the class it has to be */
  if (!lua_istable(L, -1) || !lua_getmetatable(L, at)) goto out;   /* top + 2: the one it is of */
  if (lua_rawgetp(L, -1, ours) != LUA_TBOOLEAN) goto out;
  lua_pop(L, 1);
  lua_pushliteral(L, "__const"); fixed = lua_rawget(L, -2) == LUA_TNIL; lua_pop(L, 1);
  if (fixed) {                                                     /* one that cannot be changed is looked for among those */
    if (!fixed_too) goto out;
    lua_pushliteral(L, "__const"); if (lua_rawget(L, top + 1) != LUA_TTABLE) goto out;
    lua_replace(L, top + 1);
  }
  for (int far = 0; far < 32; ++far) {
    if (lua_rawequal(L, -1, top + 1)) { is = lua_touserdata(L, at); break; }
    lua_pushliteral(L, "__parent"); if (lua_rawget(L, -2) != LUA_TTABLE) break;
    lua_remove(L, -2);
  }
out:
  lua_settop(L, top); return is;
}
/* From a hook, in the middle of a function of the game's that Lua called: what Lua runs meanwhile (the end of an object it throws
 * away is a function of the game's too) goes below esp, where that function's stack ends, and not on top of it. */
static uint32_t g_lua_esp;                     /* the game's stack at the Lua call that is running; 0: none is */
static void *duo_object_at(uint32_t esp, lua_State *L, int at, const void *of, const void *ours, int fixed_too) {
  uint32_t was = g_lua_esp; g_lua_esp = esp; void *is = duo_fast_object(L, at, of, ours, fixed_too); g_lua_esp = was; return is;
}
static const char *duo_why_at(uint32_t esp, lua_State *L) { uint32_t was = g_lua_esp; g_lua_esp = esp; const char *t = lua_tostring(L, -1); g_lua_esp = was; return t ? t : "(no text)"; }
#endif
