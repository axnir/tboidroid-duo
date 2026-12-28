/* The game's Lua state, for the host's questions about mods.
 *
 * Lua's own state hooks (luai_userstateopen/close, defined in luaconf.h by
 * build_native.py) report the state the game opens; it closes it and opens
 * a new one when the mods reload.
 *
 * isaac_native_mod_menu_open says whether Mod Config Menu is on screen. MCM
 * does not pause the game: the tick keeps advancing under it, so the Switch
 * pad would read the face buttons by position as in play, and the right
 * button (Xbox B) would go back where the player means to accept
 * (native_switch.c). Raw reads only: no metamethod and no mod code runs.
 *
 * isaac_native_lua_running says whether the game's state is inside a call
 * (a mod callback, or the engine running a script): a pixel read asked then
 * comes from a mod's Sprite:GetTexel and must be exact (patch 0007). */
#include "lua.h"
#include "lstate.h"

static lua_State *g_L;

void isaac_native_lua_opened(lua_State *L) { g_L = L; }
void isaac_native_lua_closed(lua_State *L) { if (g_L == L) g_L = NULL; }

/* globals[table][field] is truthy; the globals table is at the top. */
static int global_field_set(lua_State *L, const char *table, const char *field) {
    int set = 0;
    lua_pushstring(L, table);
    if (lua_rawget(L, -2) == LUA_TTABLE) {
        lua_pushstring(L, field);
        lua_rawget(L, -2);
        set = lua_toboolean(L, -1);
        lua_pop(L, 1);
    }
    lua_pop(L, 1);
    return set;
}

int isaac_native_mod_menu_open(void) {
    lua_State *L = g_L;
    if (!L || !lua_checkstack(L, 3)) return 0;
    int top = lua_gettop(L);
    lua_rawgeti(L, LUA_REGISTRYINDEX, LUA_RIDX_GLOBALS);
    int open = global_field_set(L, "ModConfigMenu", "IsVisible");
    lua_settop(L, top);
    return open;
}

int isaac_native_lua_running(void) {
    lua_State *L = g_L;
    return L && L->ci != &L->base_ci;
}

#include "isaac_host.h"

#include "duo_lua_gc.h"                               /* how much of the scripts' garbage to collect in each frame */

/* ---- Isaac Duo: second-screen panel snapshot -------------------------------
 *
 * Replaces the upstream native_lua_state.c in the Android build (same three
 * functions above, unchanged) and adds the panel's data source.
 *
 * At most every PANEL_EVERY presented frames, on the game thread, right
 * before the swap, and only while a run is on and no Lua call is running,
 * a small chunk is run in the game's own Lua state. It asks the game's Lua
 * API (the same one mods use) for stats, hearts, pickups, items and the
 * floor map, and returns one text snapshot. This is NOT a mod: nothing is
 * registered, so the game does not count a mod and achievements stay on.
 *
 * An error raised inside a guest lua_CFunction longjmps from the host
 * lua_error back to our lua_pcall over that call's isaac_guest_call frame;
 * the guest jump buffer, g_guest_call_esp and the SEH head are restored the
 * same way host_lua.c's lua_pcallk shim does. */
#include "lauxlib.h"
#include <pthread.h>
#include <setjmp.h>
#include <stdlib.h>
#include <stdint.h>
#include <stdio.h>
#include <string.h>
#include <time.h>

int android_duo_in_run(void);                       /* android_jni.c */
int android_duo_can_save(void);
int isaac_duo_only_bundled_mods(void);              /* the same */
extern void isaac_guest_jmp_save(void *dst);
extern void isaac_guest_jmp_restore(const void *src);
extern uint32_t g_guest_call_esp;

#include "duo_level.h"

/* Set while the lower-screen panel is up: the top HUD then skips its coin/bomb/key counters (lifted_030.c patch). */
volatile int isaac_duo_hide_pickups = 0;
/* And what the snapshot says the top screen leaves to it: the things in hand (active items, trinkets, pocket items: the
 * parts of the player's HUD, sub_009be740), and the boss's bar. Both only while the panel is up. */
volatile int isaac_duo_hide_hands = 0, isaac_duo_hide_boss = 0;

/* What the player has touched on the panel, for the snapshot to say all about ("c118"). */
static char g_panel_ask[16];               /* guarded by g_panel_lock */

/* Which player the panel shows (Jacob or Esau, co-op): set by the page. */
volatile int isaac_duo_panel_player = -1;          /* -1: who holds this device */
extern volatile int isaac_duo_mine;                /* their controller, as the game numbers them (jit_dispatch.c) */

#define PANEL_EVERY 15
#define PANEL_MAX   32768
#define DUO_GUEST_LIMIT 0x4c100000u                /* as in android_jni.c */
#define DUO_GAME_PTR    0x00c9a5f8u                /* the Game; its Level comes first */

/* The snapshot script comes from the app (assets/panel/snapshot.lua, via setPanelScript): a
 * chunk that returns the function to call. Set from the UI thread, picked up here. */
static pthread_mutex_t g_panel_lock = PTHREAD_MUTEX_INITIALIZER;
static char *g_script;             /* guarded by g_panel_lock */
static unsigned g_script_ver;      /* guarded by g_panel_lock */
static unsigned g_loaded_ver;
static int g_panel_ref = LUA_NOREF;
static lua_State *g_panel_L;
static unsigned g_panel_frame;
static char g_panel_buf[PANEL_MAX];
static unsigned g_panel_seq;
static double g_panel_ms_max, g_panel_ms_sum;
static unsigned g_panel_runs, g_panel_errs;

void isaac_duo_panel_script(const char *src) {
    char *copy = src ? strdup(src) : NULL;
    pthread_mutex_lock(&g_panel_lock);
    free(g_script);
    g_script = copy;
    ++g_script_ver;
    pthread_mutex_unlock(&g_panel_lock);
}

static double now_ms(void) {
    struct timespec ts;
    clock_gettime(CLOCK_MONOTONIC, &ts);
    return ts.tv_sec * 1000.0 + ts.tv_nsec / 1e6;
}

/* lua_pcall over guest code: put back what a Lua error thrown under a guest lua_CFunction skips
 * (see host_lua.c, LUA_SHIM(lua_pcallk)). */
static int guarded_pcall(lua_State *L, int nargs, int nres) {
    jmp_buf guest_saved;
    const uint32_t guest_esp_saved = g_guest_call_esp;
    const uint32_t seh_saved = isaac_r32(ISAAC_TEB_VA);
    isaac_guest_jmp_save(guest_saved);
    int rc = lua_pcall(L, nargs, nres, 0);
    isaac_guest_jmp_restore(guest_saved);
    g_guest_call_esp = guest_esp_saved;
    isaac_w32(ISAAC_TEB_VA, seh_saved);
    return rc;
}

/* Calls a function of the game that takes nothing, on the game thread between frames. Returns what it leaves in XMM0. */
static float game_call(uint32_t va) {
    jmp_buf guest_saved;
    const uint32_t guest_esp_saved = g_guest_call_esp;
    const uint32_t seh_saved = isaac_r32(ISAAC_TEB_VA);
    isaac_guest_jmp_save(guest_saved);
    CpuState cpu;
    float x;
    memset(&cpu, 0, sizeof cpu);
    cpu.FS_OFFSET = ISAAC_TEB_VA;
    cpu.ESP = ISAAC_STACK_TOP_VA - 0x60000u;        /* far below the main loop's own frames; the stack is 1 MiB */
    cpu.ESP -= 4;
    isaac_w32(cpu.ESP, 0);                          /* return address */
    isaac_guest_call(va, &cpu);
    isaac_guest_jmp_restore(guest_saved);
    g_guest_call_esp = guest_esp_saved;
    isaac_w32(ISAAC_TEB_VA, seh_saved);
    memcpy(&x, cpu.ZMM0, sizeof x);
    return x;
}

static uint32_t duo_rd(uint32_t va) { return va >= 0x10000u && va <= DUO_GUEST_LIMIT - 4u ? isaac_r32(va) : 0; }

static void note_error(const char *what, const char *msg) {
    if (g_panel_errs++ < 8) fprintf(stderr, "[duo] panel %s: %s\n", what, msg ? msg : "?");
}

/* (Re)load the script into state L; on success g_panel_ref holds the snapshot function. */
static void load_script(lua_State *L, int top) {
    char *src = NULL;
    unsigned ver;
    pthread_mutex_lock(&g_panel_lock);
    ver = g_script_ver;
    if (g_script) src = strdup(g_script);
    pthread_mutex_unlock(&g_panel_lock);
    if (g_panel_ref != LUA_NOREF && g_panel_L == L) luaL_unref(L, LUA_REGISTRYINDEX, g_panel_ref);
    g_panel_ref = LUA_NOREF;
    g_panel_L = L;
    g_loaded_ver = ver;
    if (!src) return;
    if (luaL_loadbufferx(L, src, strlen(src), "=isaacduo", "t") != LUA_OK) {
        note_error("script", lua_tostring(L, -1));
    } else if (guarded_pcall(L, 0, 1) != LUA_OK) {
        note_error("script init", lua_tostring(L, -1));
    } else if (lua_type(L, -1) == LUA_TFUNCTION) {
        g_panel_ref = luaL_ref(L, LUA_REGISTRYINDEX);
    } else {
        note_error("script", "did not return a function");
    }
    free(src);
    lua_settop(L, top);
}

void isaac_duo_panel_tick(void) {
    lua_State *L = g_L;
    if (++g_panel_frame % PANEL_EVERY) return;
    if (!isaac_duo_hide_pickups || !android_duo_in_run()) isaac_duo_hide_hands = isaac_duo_hide_boss = 0;
    if (!L || L->ci != &L->base_ci || !android_duo_in_run()) return;
    if (!lua_checkstack(L, 10)) return;
    int top = lua_gettop(L);
    unsigned ver;
    char ask[sizeof g_panel_ask];
    pthread_mutex_lock(&g_panel_lock);
    ver = g_script_ver;
    memcpy(ask, g_panel_ask, sizeof ask);
    pthread_mutex_unlock(&g_panel_lock);
    if (g_panel_L != L || ver != g_loaded_ver) load_script(L, top);   /* new state after a mod reload */
    if (g_panel_ref == LUA_NOREF) return;
    double t0 = now_ms();
    lua_rawgeti(L, LUA_REGISTRYINDEX, g_panel_ref);
    lua_pushboolean(L, isaac_duo_hide_pickups);
    lua_pushinteger(L, isaac_duo_panel_player);
    lua_pushboolean(L, isaac_duo_only_bundled_mods());
    lua_pushstring(L, ask);
    lua_pushinteger(L, isaac_duo_mine);
    /* what Lua does not give, asked of the game itself: how much of the chance of a deal is the angels' (sub_00801f30, the
     * one that chooses the room, and the HUD's), and what was left in each room, for the map */
    static char left[12288];
    lua_pushnumber(L, game_call(0x00801f30u));
    duo_level_left(duo_rd, duo_rd(DUO_GAME_PTR), DUO_GUEST_LIMIT, left, sizeof left);
    lua_pushstring(L, left);
    int rc = guarded_pcall(L, 7, 2);
    double ms = now_ms() - t0;
    size_t n = 0;
    const int at = rc == LUA_OK ? -2 : -1;             /* text and flags; or the error */
    const char *s = lua_type(L, at) == LUA_TSTRING ? lua_tolstring(L, at, &n) : NULL;
    const int flags = rc == LUA_OK && isaac_duo_hide_pickups ? (int)lua_tointeger(L, -1) : 0;
    isaac_duo_hide_hands = flags & 1;
    isaac_duo_hide_boss = (flags >> 1) & 1;
    if (rc != LUA_OK) {
        note_error("error", s);
    } else if (s) {
        if (n >= PANEL_MAX) n = PANEL_MAX - 1;
        pthread_mutex_lock(&g_panel_lock);
        if (n != strlen(g_panel_buf) || memcmp(g_panel_buf, s, n)) {
            memcpy(g_panel_buf, s, n);
            g_panel_buf[n] = 0;
            ++g_panel_seq;
        }
        pthread_mutex_unlock(&g_panel_lock);
    }
    lua_settop(L, top);
    if (ms > g_panel_ms_max) g_panel_ms_max = ms;
    g_panel_ms_sum += ms;
    if (++g_panel_runs % 240 == 0) {
        fprintf(stderr, "[duo] panel runs=%u avg=%.2f ms max=%.2f ms bytes=%zu\n",
                g_panel_runs, g_panel_ms_sum / 240.0, g_panel_ms_max, n);
        g_panel_ms_sum = 0;
        g_panel_ms_max = 0;
    }
}

void isaac_duo_panel_ask(const char *what) {
    pthread_mutex_lock(&g_panel_lock);
    snprintf(g_panel_ask, sizeof g_panel_ask, "%s", what ? what : "");
    pthread_mutex_unlock(&g_panel_lock);
}

/* Is Isaac alive? Dying is not a moment to save: the game deletes the run at the end of it. */
static int duo_player_alive(lua_State *L) {
    static const char src[] = "local p = Isaac.GetPlayer(0) return p ~= nil and not p:IsDead()";
    int top = lua_gettop(L), ok = 0;
    if (luaL_loadbufferx(L, src, sizeof src - 1, "=isaacduo-save", "t") == LUA_OK && guarded_pcall(L, 0, 1) == LUA_OK)
        ok = lua_toboolean(L, -1);
    lua_settop(L, top);
    return ok;
}

/* The app goes to the background (native_window_android.c, on the game thread, between frames): save the run, as the
 * game does when its window is closed. By itself the game saves at the start of each floor, so an app Android ends
 * while it is away would lose the floor. sub_0096eec0 is the game's save-the-run function, no arguments; its exit
 * (sub_00700bb0) calls it at this same point of a frame. The file is written whole or not at all (persist()). */
void isaac_duo_save_on_pause(void) {
    lua_State *L = g_L;
    const char *why = !L || L->ci != &L->base_ci ? "a script is running" : !lua_checkstack(L, 4) ? "no room in Lua"
                    : !android_duo_can_save() ? "not in a run, or changing room" : !duo_player_alive(L) ? "Isaac is dying" : NULL;
    if (why) { fprintf(stderr, "[duo] not saved on leaving the app: %s\n", why); return; }
    double t0 = now_ms();
    game_call(0x0096eec0u);
    fprintf(stderr, "[duo] run saved on leaving the app (%.0f ms)\n", now_ms() - t0);
}

/* Copies the latest snapshot if it changed since *seq; returns its length or -1. */
int isaac_duo_panel_read(unsigned *seq, char *dst, int cap) {
    int r = -1;
    pthread_mutex_lock(&g_panel_lock);
    if (g_panel_seq != *seq) {
        *seq = g_panel_seq;
        r = (int)strlen(g_panel_buf);
        if (r >= cap) r = cap - 1;
        memcpy(dst, g_panel_buf, (size_t)r);
        dst[r] = 0;
    }
    pthread_mutex_unlock(&g_panel_lock);
    return r;
}
