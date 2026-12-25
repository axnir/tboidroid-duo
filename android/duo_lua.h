/* TboiDroid Duo, Copyright (C) 2026 espi0207 <https://github.com/espi0207/tboidroid-duo>
 * SPDX-License-Identifier: GPL-3.0-only */
/* TboiDroid Duo: errors in Lua, and the game's own place.
 *
 * Lua goes back to a protected call with a longjmp, over the native frames of the game's functions that were running. A
 * pcall in a mod is one of those too, not only the game's lua_pcallk: what those functions left of the game's state is put
 * back at every one of them, in Lua's own ldo.c (which is compiled with this in front of it). */
#ifndef DUO_LUA_H
#define DUO_LUA_H
#include <setjmp.h>
#include <stdint.h>
typedef struct { jmp_buf jmp; uint32_t call_esp, lua_esp, seh; } duo_place;
void duo_place_keep(duo_place *p);
void duo_place_back(const duo_place *p);
#define LUAI_THROW(L, c) _longjmp((c)->b, 1)
#define LUAI_TRY(L, c, a) { duo_place place_; duo_place_keep(&place_); if (_setjmp((c)->b) == 0) { a } else duo_place_back(&place_); }
#define luai_jmpbuf jmp_buf
#endif
