#define _GNU_SOURCE
/* JNI bridge between IsaacActivity / NativeBridge and the recompiled game.
 *
 * The game itself (isaac_native_main) is the Linux aarch64 host from
 * erofey88/isaac-repentance-plus-native-aarch64 rebuilt for bionic; this
 * file only marshals the Android lifecycle, the Surface and input into it.
 */
#include <android/log.h>
#include <android/native_window.h>
#include <android/native_window_jni.h>
#include <jni.h>
#include <errno.h>
#include <pthread.h>
#include <stdint.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <strings.h>
#include <sys/stat.h>
#include <unistd.h>

#include "android_input.h"
#include "duo_net.h"
#include "android_steam_tls.h"
#include "native_steamcm.h"
#include "native_steamsync.h"

/* All host/x86-translated logging goes to stderr; an app's stderr is not
 * visible in logcat. Pipe it to logcat (tag IsaacRecomp) once the library
 * loads. */
#define LOGCAT_TAG "IsaacRecomp"
static int g_log_pipe[2] = {-1, -1};

static void *log_thread(void *arg) {
    (void)arg;
    char buf[512], line[1024];
    size_t n = 0;
    for (;;) {
        ssize_t got = read(g_log_pipe[0], buf, sizeof buf);
        if (got <= 0) break;
        for (ssize_t i = 0; i < got; ++i) {
            char ch = buf[i];
            if (ch == '\n' || n >= sizeof line - 1) {
                line[n] = 0;
                n = 0;
                if (line[0]) __android_log_print(ANDROID_LOG_INFO, LOGCAT_TAG, "%s", line);
            } else if (ch != '\r') {
                line[n++] = ch;
            }
        }
    }
    return NULL;
}

/* TboiDroid Duo: the player's program, translated for this device (android/jit/jit_dispatch.c). */
void jit_files(const char *segs, const char *code); int jit_make(int threads); uint32_t jit_total(void), jit_progress(void);
JNIEXPORT jint JNICALL Java_org_tboi_recomp_NativeBridge_prepare(JNIEnv *env, jclass c, jstring segs, jstring code, jint threads) {
    (void)c;
    const char *a = (*env)->GetStringUTFChars(env, segs, NULL), *b = (*env)->GetStringUTFChars(env, code, NULL);
    jit_files(a, b);
    (*env)->ReleaseStringUTFChars(env, segs, a); (*env)->ReleaseStringUTFChars(env, code, b);
    return jit_make(threads);
}
JNIEXPORT jint JNICALL Java_org_tboi_recomp_NativeBridge_prepared(JNIEnv *env, jclass c) {
    (void)env; (void)c;
    uint32_t n = jit_total();
    return n ? (jint)(100u * jit_progress() / n) : 0;
}

JNIEXPORT jint JNICALL JNI_OnLoad(JavaVM *vm, void *reserved) {
    (void)reserved;
    android_steam_jni_init((void *)vm);
    if (g_log_pipe[0] < 0 && pipe(g_log_pipe) == 0) {
        pthread_t t;
        if (pthread_create(&t, NULL, log_thread, NULL) == 0) pthread_detach(t);
        dup2(g_log_pipe[1], STDOUT_FILENO);
        dup2(g_log_pipe[1], STDERR_FILENO);
    }
    return JNI_VERSION_1_6;
}

int isaac_native_main(int argc, char **argv);
void isaac_native_request_quit(void);

void android_window_set_pending(ANativeWindow *w);
void android_window_set_drawable(int w, int h);
void android_window_set_paused(int paused);

static int path_ok(const char *dir) {
    char b[4096];
    struct stat st;
    snprintf(b, sizeof b, "%s/isaac.segs.bin", dir);
    if (stat(b, &st) != 0) return 0;
    snprintf(b, sizeof b, "%s/guest", dir);
    return stat(b, &st) == 0;
}

static void log_path(const char *tag, const char *dir) {
    fprintf(stderr, "[android] %s: %s%s\n", tag, dir, path_ok(dir) ? " (game files ok)" : "");
}

/* ---- Steam Cloud saves ---------------------------------------------------
 * The same sync engine and CM transport the Switch build uses
 * (native_steamsync.c / native_steamcm.c): pull before the game opens its
 * saves, push after it closes them, against <root>/steam-token.txt. The token
 * file is the two-line format from STEAM-CLOUD.md; with no file the sync is
 * skipped silently and the game runs offline. All progress goes to logcat
 * (tag IsaacRecomp) through the stderr pipe. ISAAC_STEAM_SYNC=0 disables it.
 */
static void steam_sync_log(void *user, const char *line) {
    (void)user;
    fprintf(stderr, "[steam-sync] %s\n", line);
    fflush(stderr);
}

static void steam_sync_slot(void *user, int slot, int status) {
    (void)user;
    static const char *const names[] = {
        "empty", "same", "downloaded", "upload", "local-only", "failed",
    };
    const char *s = (status >= 0 && status < (int)(sizeof names / sizeof names[0]))
                        ? names[status] : "?";
    fprintf(stderr, "[steam-sync] slot %d (%s): %s\n", slot,
            isaac_steamsync_local_name(slot) ? isaac_steamsync_local_name(slot) : "", s);
    fflush(stderr);
}

static void steam_sync_own(void *user, int status, const char *missing) {
    (void)user;
    static const char *const names[] = { "unknown", "all", "partial", "none" };
    const char *s = (status >= 0 && status < (int)(sizeof names / sizeof names[0]))
                        ? names[status] : "?";
    fprintf(stderr, "[steam-sync] ownership: %s%s%s\n", s,
            (missing && *missing) ? ", missing " : "", missing ? missing : "");
    fflush(stderr);
}

static int steam_sync_run(int push, const char *root, const char *saves) {
    const char *off = getenv("ISAAC_STEAM_SYNC");
    if (off && !strcmp(off, "0")) return 0;
    char tokpath[4096];
    snprintf(tokpath, sizeof tokpath, "%s/steam-token.txt", root);
    uint64_t steamid = 0;
    char token[1000];
    char err[256] = "";
    if (isaac_steamsync_read_token(tokpath, &steamid, token, sizeof token, err, sizeof err) != 0) {
        fprintf(stderr, "[steam-sync] %s: %s (sync skipped)\n", push ? "push" : "pull", err);
        fflush(stderr);
        return -1;
    }
    fprintf(stderr, "[steam-sync] %s: account %llu\n", push ? "push" : "pull",
            (unsigned long long)steamid);
    fflush(stderr);

    isaac_steamcm_set_log(steam_sync_log, NULL);
    isaac_steamsync_set_log(steam_sync_log, NULL);
    isaac_steamsync_set_slot_fn(steam_sync_slot, NULL);
    isaac_steamsync_set_own_fn(steam_sync_own, NULL);
    isaac_steamsync_set_ask(NULL, NULL);

    isaac_steamsync_cfg cfg;
    memset(&cfg, 0, sizeof cfg);
    cfg.save_dir = saves;
    cfg.steamid = steamid;
    cfg.token = token;
    cfg.prompt = 0;
    cfg.timeout_ms = 20000;
    cfg.keep_pull_marker = 0;
    int rc = push ? isaac_steamsync_push(&cfg) : isaac_steamsync_pull(&cfg);
    fprintf(stderr, "[steam-sync] %s done: rc=%d\n", push ? "push" : "pull", rc);
    fflush(stderr);
    memset(token, 0, sizeof token);
    return rc;
}

JNIEXPORT void JNICALL
Java_org_tboi_recomp_NativeBridge_setSurface(JNIEnv *env, jclass cls, jobject surface) {
    (void)cls;
    ANativeWindow *w = NULL;
    if (surface != NULL) {
        w = ANativeWindow_fromSurface(env, surface);
        if (w == NULL)
            fprintf(stderr, "[android] ANativeWindow_fromSurface failed\n");
    }
    android_window_set_pending(w);
}

JNIEXPORT void JNICALL
Java_org_tboi_recomp_NativeBridge_setDrawableSize(JNIEnv *env, jclass cls, jint w, jint h) {
    (void)env; (void)cls;
    android_window_set_drawable((int)w, (int)h);
}

JNIEXPORT void JNICALL
Java_org_tboi_recomp_NativeBridge_setPaused(JNIEnv *env, jclass cls, jint paused) {
    (void)env; (void)cls;
    android_window_set_paused((int)paused);
}

JNIEXPORT void JNICALL
Java_org_tboi_recomp_NativeBridge_setTouch(JNIEnv *env, jclass cls,
                                           jint lx, jint ly, jint rx, jint ry,
                                           jint buttons, jint lt, jint rt) {
    (void)env; (void)cls;
    android_input_set(0, (int)lx, (int)ly, (int)rx, (int)ry,
                      (int)buttons, (int)lt, (int)rt);
}

JNIEXPORT void JNICALL
Java_org_tboi_recomp_NativeBridge_setPad(JNIEnv *env, jclass cls,
                                         jint lx, jint ly, jint rx, jint ry,
                                         jint buttons, jint lt, jint rt) {
    (void)env; (void)cls;
    android_input_set(1, (int)lx, (int)ly, (int)rx, (int)ry,
                      (int)buttons, (int)lt, (int)rt);
}

JNIEXPORT void JNICALL
Java_org_tboi_recomp_NativeBridge_keyEvent(JNIEnv *env, jclass cls, jint keycode, jint down) {
    (void)env; (void)cls;
    android_input_keycode((int)keycode, (int)down);
}

/* TboiDroid Duo: what TypeBox.java has for the game, in plain ASCII. */
JNIEXPORT void JNICALL
Java_org_tboi_recomp_NativeBridge_type(JNIEnv *env, jclass cls, jstring line) {
    (void)cls;
    char b[256];
    jsize n = line ? (*env)->GetStringUTFLength(env, line) : 0;
    if (n <= 0 || n >= (jsize)sizeof b) return;
    (*env)->GetStringUTFRegion(env, line, 0, (*env)->GetStringLength(env, line), b);
    b[n] = 0;
    android_input_text(b);
}

/* Isaac Duo: the lower-screen panel presses controller buttons (source 2), so it works for a player who joined
 * with a controller, which the game does not let the keyboard drive. */
JNIEXPORT void JNICALL
Java_org_tboi_recomp_NativeBridge_panelPad(JNIEnv *env, jclass cls, jint buttons, jint lt, jint rt) {
    (void)env; (void)cls;
    android_input_set(2, 0, 0, 0, 0, (int)buttons, (int)lt, (int)rt);
}

extern volatile int isaac_duo_sharp, isaac_duo_save_on_leave;
JNIEXPORT void JNICALL
Java_org_tboi_recomp_NativeBridge_setSharp(JNIEnv *env, jclass cls, jboolean on) {
    (void)env; (void)cls;
    isaac_duo_sharp = on ? 1 : 0;
}

JNIEXPORT void JNICALL
Java_org_tboi_recomp_NativeBridge_setSaveOnLeave(JNIEnv *env, jclass cls, jboolean on) {
    (void)env; (void)cls;
    isaac_duo_save_on_leave = on ? 1 : 0;
}

void isaac_duo_panel_ask(const char *what);
JNIEXPORT void JNICALL
Java_org_tboi_recomp_NativeBridge_panelAsk(JNIEnv *env, jclass cls, jstring what) {
    (void)cls;
    const char *c = what ? (*env)->GetStringUTFChars(env, what, NULL) : NULL;
    isaac_duo_panel_ask(c);
    if (c) (*env)->ReleaseStringUTFChars(env, what, c);
}

extern volatile int isaac_duo_save_soon;
JNIEXPORT void JNICALL
Java_org_tboi_recomp_NativeBridge_saveSoon(JNIEnv *env, jclass cls) {
    (void)env; (void)cls;
    isaac_duo_save_soon = 1;
}

extern volatile int isaac_duo_panel_player;
JNIEXPORT void JNICALL
Java_org_tboi_recomp_NativeBridge_panelPlayer(JNIEnv *env, jclass cls, jint index) {
    (void)env; (void)cls;
    isaac_duo_panel_player = (int)index;
}

extern volatile int isaac_duo_hide_pickups;
JNIEXPORT void JNICALL
Java_org_tboi_recomp_NativeBridge_setPanelShown(JNIEnv *env, jclass cls, jboolean shown) {
    (void)env; (void)cls;
    isaac_duo_hide_pickups = shown ? 1 : 0;
}

JNIEXPORT void JNICALL
Java_org_tboi_recomp_NativeBridge_requestQuit(JNIEnv *env, jclass cls) {
    (void)env; (void)cls;
    isaac_native_request_quit();
}

/* ---- 1.9.7.20.J514 state offsets -----------------------------------------
 * Each offset below was checked against inputs/isaac-ng.exe.unpacked.exe
 * (sha256 b29ce1c1...fd79ace) by disassembly; none is taken from the older
 * 1.9.7.17 web lift (whose globals differ):
 *   Game*        0x00c9a5f8 - 0x004304a8 loads it before walking +0x1baa8
 *   Manager*     0x00c9b194 - 0x006f1a70 uses it for ItemConfig at +0x2a6d4
 *   MenuManager* 0x00c9b9a4 - screen id at +0x40 (existing credit overlay)
 *   Player vector Game+0x1baa8 (begin) / +0x1baaac (end)
 *   ActiveItemDesc[4] Player+0x1580, stride 0x20:
 *     id +0x00, charge +0x08 (getter 0x0050c470 shifts slot <<5),
 *     max charges +0x1c (0x005c5cee copies ItemConfig item+0x74 there)
 *   PocketItem[4] Player+0x17a0, stride 0x08: id +0, kind +4
 *   Trinket[2] Player+0x16c0 (0x005c432a / 0x005c4759)
 *   Bombs Player+0x1364 (0x00430c32); golden bomb byte Player+0x1361
 */
extern uint8_t *recomp_mem_base;
#define ANDROID_MENU_MGR_PTR  0x00c9b9a4u
#define ANDROID_GAME_PTR      0x00c9a5f8u
#define ANDROID_GAME_PAUSE    0x23a7cu        /* TboiDroid Duo: 0 playing, 1 the pause menu, more inside it; its cursor 8 bytes later */
#define ANDROID_GAME_OVER     0x1d520u        /* TboiDroid Duo: 2 with the last page of the diary on screen (exit, start again), 0 if not */
#define ANDROID_MGR_PTR       0x00c9b194u
#define ANDROID_GUEST_LIMIT   0x4c100000u
#define ANDROID_GAME_PLAYERS  0x1baa8u
#define ANDROID_P_ACTIVES     0x1580u
#define ANDROID_P_POCKETS     0x17a0u
#define ANDROID_P_TRINKETS    0x16c0u
#define ANDROID_P_BOMBS       0x1364u
#define ANDROID_P_GOLDEN_BOMB 0x1361u
#define ANDROID_ACTIVE_STRIDE 0x20u
#define ANDROID_ACTIVE_CHARGE 0x08u
#define ANDROID_ACTIVE_MAX    0x1cu

static int android_guest_ok(uint32_t addr, uint32_t len) {
    if (!recomp_mem_base || addr < 0x10000u) return 0;
    return (uint64_t)addr + (uint64_t)len <= (uint64_t)ANDROID_GUEST_LIMIT;
}

static uint32_t android_rd32(uint32_t addr) {
    uint32_t v = 0;
    if (android_guest_ok(addr, 4)) memcpy(&v, recomp_mem_base + addr, 4);
    return v;
}

static int32_t android_rd32s(uint32_t addr) {
    int32_t v = 0;
    if (android_guest_ok(addr, 4)) memcpy(&v, recomp_mem_base + addr, 4);
    return v;
}

static uint16_t android_rd16(uint32_t addr) {
    uint16_t v = 0;
    if (android_guest_ok(addr, 2)) memcpy(&v, recomp_mem_base + addr, 2);
    return v;
}

static uint8_t android_rd8(uint32_t addr) {
    uint8_t v = 0;
    if (android_guest_ok(addr, 1)) memcpy(&v, recomp_mem_base + addr, 1);
    return v;
}

static int android_menu_screen(void) {
    uint32_t mgr = android_rd32(ANDROID_MENU_MGR_PTR);
    if (!mgr || !android_guest_ok(mgr, 0x44u)) return -1;
    return (int)android_rd32s(mgr + 0x40u);
}

JNIEXPORT jint JNICALL
Java_org_tboi_recomp_NativeBridge_menuScreen(JNIEnv *env, jclass cls) {
    (void)env; (void)cls;
    return (jint)android_menu_screen();
}

JNIEXPORT jint JNICALL
Java_org_tboi_recomp_NativeBridge_readGameState(JNIEnv *env, jclass cls, jintArray out) {
    (void)cls;
    jint v[23];
    int i;
    for (i = 0; i < 23; ++i) v[i] = 0;
    int screen = android_menu_screen();
    v[1] = screen;
    int in_run = 0;
    uint32_t game = android_rd32(ANDROID_GAME_PTR);
    if (game >= 0x10000u && game <= ANDROID_GUEST_LIMIT - 0x1bab0u) {
        uint32_t begin = android_rd32(game + ANDROID_GAME_PLAYERS);
        uint32_t end = android_rd32(game + ANDROID_GAME_PLAYERS + 4u);
        if (begin && end > begin && (end - begin) <= 64u && ((end - begin) & 3u) == 0u) {
            uint32_t player = android_rd32(begin);
            int count = (int)((end - begin) / 4u);
            /* The game has no MenuManager while a run is on (its pointer is 0). */
            int menu_screen = screen >= 0;
            if (player >= 0x10000u && player <= ANDROID_GUEST_LIMIT - 0x17a8u && !menu_screen) {
                in_run = 1;
                v[0] = 1;
                v[14] = (jint)player;
                v[15] = count;
                uint32_t a0 = player + ANDROID_P_ACTIVES;
                int32_t id0 = android_rd32s(a0);
                if (id0 > 0) {
                    v[2] = id0;
                    v[3] = android_rd32s(a0 + ANDROID_ACTIVE_CHARGE);
                    v[4] = (jint)android_rd16(a0 + ANDROID_ACTIVE_MAX);
                    int32_t id1 = android_rd32s(a0 + ANDROID_ACTIVE_STRIDE);
                    if (id1 > 0) {
                        v[5] = id1;
                        v[16] = android_rd32s(a0 + ANDROID_ACTIVE_STRIDE + ANDROID_ACTIVE_CHARGE);
                        v[17] = (jint)android_rd16(a0 + ANDROID_ACTIVE_STRIDE + ANDROID_ACTIVE_MAX);
                    }
                }
                uint32_t own = a0 + 2u * ANDROID_ACTIVE_STRIDE;      /* the tainted characters' own, in the pocket */
                if (android_rd32s(own) > 0) {
                    v[19] = android_rd32s(own);
                    v[20] = android_rd32s(own + ANDROID_ACTIVE_CHARGE);
                    v[21] = (jint)android_rd16(own + ANDROID_ACTIVE_MAX);
                }
                for (i = 0; i < 2; ++i) {
                    uint32_t pk = player + ANDROID_P_POCKETS + (uint32_t)i * 8u;
                    int32_t pid = android_rd32s(pk);
                    int32_t pkind = android_rd32s(pk + 4u);
                    if (pid > 0 || pkind == 2) {
                        v[6 + i * 2] = pid;
                        v[7 + i * 2] = pkind;
                    }
                }
                v[10] = android_rd32s(player + ANDROID_P_TRINKETS);
                v[11] = android_rd32s(player + ANDROID_P_TRINKETS + 4u);
                v[12] = android_rd32s(player + ANDROID_P_BOMBS);
                v[13] = android_rd8(player + ANDROID_P_GOLDEN_BOMB) ? 1 : 0;
            }
        }
    }
    if (in_run) v[18] = android_rd32s(game + ANDROID_GAME_PAUSE);
    if (in_run) v[22] = android_rd32s(game + ANDROID_GAME_OVER);
    jsize room = (*env)->GetArrayLength(env, out);
    (*env)->SetIntArrayRegion(env, out, 0, room < 23 ? room : 23, v);
    return (jint)in_run;
}

/* Isaac Duo: the panel snapshot runs only while a run is on (same test as
 * readGameState). */
int android_duo_in_run(void) {
    if (android_menu_screen() >= 0) return 0;
    uint32_t game = android_rd32(ANDROID_GAME_PTR);
    if (game < 0x10000u || game > ANDROID_GUEST_LIMIT - 0x1bab0u) return 0;
    uint32_t begin = android_rd32(game + ANDROID_GAME_PLAYERS);
    uint32_t end = android_rd32(game + ANDROID_GAME_PLAYERS + 4u);
    if (!begin || end <= begin || (end - begin) > 64u || ((end - begin) & 3u)) return 0;
    uint32_t player = android_rd32(begin);
    return player >= 0x10000u && player <= ANDROID_GUEST_LIMIT - 0x17a8u;
}

/* Isaac Duo: where the game's menus are, for the lower screen: the screen's id; on the character page, the character
 * under the cursor (MenuManager+0x19c4, a PlayerType; -2 on "Random", whose place in the wheel, +0x1544, is 0); and the
 * save slot, from the name of its file (Manager+0x1c, an MSVC std::string: ".../persistentgamedata1.dat"). On the page
 * where the file is chosen (screen 2), the one under the cursor (MenuManager+0x2f8, from 0). */
JNIEXPORT jint JNICALL
Java_org_tboi_recomp_NativeBridge_menuState(JNIEnv *env, jclass cls) {
    (void)env; (void)cls;
    uint32_t mm = android_rd32(ANDROID_MENU_MGR_PTR), mgr = android_rd32(ANDROID_MGR_PTR);
    int screen = android_menu_screen(), who = -1, slot = 0;
    if (screen < 0) screen = 0;
    if (screen == 5 && mm) {
        who = android_rd32s(mm + 0x1544u) == 0 ? -2 : android_rd32s(mm + 0x19c4u);
        if (who < -2 || who > 60) who = -1;
    }
    if (mgr) {
        uint32_t s = mgr + 0x1cu, len = android_rd32(s + 0x10u);
        if (len > 5u && len < 300u) {
            uint32_t p = android_rd32(s + 0x14u) >= 16u ? android_rd32(s) : s;
            int c = android_rd8(p + len - 5u);
            if (c >= '1' && c <= '3') slot = c - '0';
        }
    }
    if (screen == 2 && mm) {
        uint32_t at = android_rd32(mm + 0x2f8u);
        if (at < 3u) slot = (int)at + 1;
    }
    return (jint)(((screen & 0xff) << 16) | ((slot & 0xff) << 8) | ((who + 2) & 0xff));
}

/* TboiDroid Duo: which entry of the menu on screen is under the cursor (from 0), or -1 if we do not know. Where each menu
 * keeps it inside the MenuManager was found by moving the cursor and looking at what changed. */
JNIEXPORT jint JNICALL
Java_org_tboi_recomp_NativeBridge_menuCursor(JNIEnv *env, jclass cls) {
    (void)env; (void)cls;
    static const struct { int screen; uint32_t at; } where[] = {
        { 2, 0x2f8u }, { 3, 0xb94u }, { 5, 0x153cu }, { 7, 0x268cu }, { 9, 0x2a28u }, { 10, 0xced4u }, { 18, 0xe9bcu }, { 19, 0xdcc8u }, { 21, 0xf5b8u } };
    uint32_t mm = android_rd32(ANDROID_MENU_MGR_PTR);
    int screen = android_menu_screen();
    uint32_t game = android_rd32(ANDROID_GAME_PTR);
    if (!mm && game && android_rd32(game + ANDROID_GAME_PAUSE) == 1u) return android_rd32s(game + ANDROID_GAME_PAUSE + 8u) & 7;
    if (mm && screen == 2 && android_rd32(mm + 0x2f4u) == 2u) return 16 + (android_rd8(mm + 0x2fcu) ? 1 : 0);     /* "are you sure?", to delete a file: 16 yes, 17 no */
    for (unsigned i = 0; mm && i < sizeof where / sizeof *where; ++i)
        if (where[i].screen == screen) { int32_t v = android_rd32s(mm + where[i].at);
            if (screen == 21 && v >= 0 && v < 6 && android_rd32(mm + 0xdcc8u) == 2u) return 32 + v;      /* a room for friends has other papers */
            return v >= 0 && v < 128 ? v : -1; }
    return -1;
}

/* TboiDroid Duo: is the game waiting for something to be typed? 0 no, 1 a seed, 2 a room's password, 3 a new room's seed, 4 the chat;
 * and 8 more if there is a chat to write in. Where it keeps each one was found by going in and out and looking at what changed. */
JNIEXPORT jint JNICALL
Java_org_tboi_recomp_NativeBridge_typing(JNIEnv *env, jclass cls) {
    (void)env; (void)cls;
    uint32_t mm = android_rd32(ANDROID_MENU_MGR_PTR), mgr = android_rd32(ANDROID_MGR_PTR);
    int screen = android_menu_screen(), talk = duo_net_in_room() && (screen == 17 || (!mm && android_rd32(ANDROID_GAME_PTR))) ? 8 : 0;
    if (mm && screen == 5 && android_rd32(mm + 0x1534u) == 1u) return 1;
    if (mm && screen == 18 && android_rd8(mm + 0xeb50u) == 1u) return 2;
    if (mm && screen == 21 && android_rd8(mm + 0xf5c4u) == 1u) return 3;
    if (talk && mgr && android_rd32(mgr + 0x4c9a8u)) return talk | 4;
    return talk;
}

/* TboiDroid Duo: is the game's menu asking "are you sure?" (Manager+0x4d444)? */
JNIEXPORT jboolean JNICALL
Java_org_tboi_recomp_NativeBridge_menuAsks(JNIEnv *env, jclass cls) {
    (void)env; (void)cls;
    uint32_t mgr = android_rd32(ANDROID_MGR_PTR);
    return mgr && android_menu_screen() >= 0 && android_rd8(mgr + 0x4d444u) == 1;
}

/* Playing together: see duo_net.h. */
#include "duo_net.h"
#define NET_TEXT(name, arg) const char *name = (*env)->GetStringUTFChars(env, arg, NULL)
JNIEXPORT void JNICALL Java_org_tboi_recomp_NativeBridge_netSetup(JNIEnv *env, jclass cls, jstring dir, jstring who) {
    (void)cls; NET_TEXT(d, dir); NET_TEXT(n, who); duo_net_setup(d, n);
    (*env)->ReleaseStringUTFChars(env, dir, d); (*env)->ReleaseStringUTFChars(env, who, n);
}
JNIEXPORT jstring JNICALL Java_org_tboi_recomp_NativeBridge_netStatus(JNIEnv *env, jclass cls) {
    (void)cls; char b[256]; duo_net_status(b, sizeof b); return (*env)->NewStringUTF(env, b);
}
#define NET_PLACES(java, native) JNIEXPORT void JNICALL Java_org_tboi_recomp_NativeBridge_##java(JNIEnv *env, jclass cls, jstring s) { (void)cls; NET_TEXT(t, s); native(t); (*env)->ReleaseStringUTFChars(env, s, t); }
NET_PLACES(netStun, duo_net_stun)
NET_PLACES(netFar, duo_net_far)
NET_PLACES(netPunch, duo_net_punch)

int isaac_duo_panel_read(unsigned *seq, char *dst, int cap);

/* Latest panel snapshot, or null when it has not changed since the last call. */
JNIEXPORT jstring JNICALL
Java_org_tboi_recomp_NativeBridge_panelState(JNIEnv *env, jclass cls) {
    (void)cls;
    static unsigned seq;
    static char buf[32768];
    int n = isaac_duo_panel_read(&seq, buf, (int)sizeof buf);
    if (n < 0) return NULL;
    return (*env)->NewStringUTF(env, buf);
}

void isaac_duo_panel_script(const char *src);

JNIEXPORT void JNICALL
Java_org_tboi_recomp_NativeBridge_setPanelScript(JNIEnv *env, jclass cls, jstring src) {
    (void)cls;
    if (!src) { isaac_duo_panel_script(NULL); return; }
    const char *c = (*env)->GetStringUTFChars(env, src, NULL);
    if (!c) return;
    isaac_duo_panel_script(c);
    (*env)->ReleaseStringUTFChars(env, src, c);
}

JNIEXPORT jint JNICALL
Java_org_tboi_recomp_NativeBridge_start(JNIEnv *env, jclass cls,
                                        jstring jinternal, jstring jexternal) {
    (void)cls;
    const char *internal = (*env)->GetStringUTFChars(env, jinternal, NULL);
    const char *external = jexternal ? (*env)->GetStringUTFChars(env, jexternal, NULL) : NULL;
    if (!internal) return 95;

    char root[4096];
    root[0] = 0;
    char cand[4096];

    /* 1) /sdcard/Android/data/org.tboi.recomp/files/game (adb push friendly)
     * 2) /data/user/0/org.tboi.recomp/files/game   (app-private/internal)
     * 3) the base dirs themselves, if the files sit directly in them */
    if (external && *external) {
        snprintf(cand, sizeof cand, "%s/game", external);
        log_path("external game", cand);
        if (path_ok(cand)) snprintf(root, sizeof root, "%s", cand);
        if (!root[0] && path_ok(external)) snprintf(root, sizeof root, "%s", external);
    }
    if (!root[0]) {
        snprintf(cand, sizeof cand, "%s/game", internal);
        log_path("internal game", cand);
        if (path_ok(cand)) snprintf(root, sizeof root, "%s", cand);
    }
    if (!root[0] && path_ok(internal)) snprintf(root, sizeof root, "%s", internal);

    if (!root[0]) {
        fprintf(stderr, "[android] game files not found. Put isaac.segs.bin and guest/ under\n"
                        "[android]   %s/game   or   %s/game\n",
                internal, external ? external : "(no external dir)");
        (*env)->ReleaseStringUTFChars(env, jinternal, internal);
        if (external) (*env)->ReleaseStringUTFChars(env, jexternal, external);
        return 97;
    }

    char segs[4096], guest[4096], saves[4096], crash[4096], mods[4096];
    snprintf(segs, sizeof segs, "%s/isaac.segs.bin", root);
    snprintf(guest, sizeof guest, "%s/guest", root);
    snprintf(saves, sizeof saves, "%s/saves", root);
    snprintf(crash, sizeof crash, "%s/crash.txt", root);
    snprintf(mods, sizeof mods, "%s/mods", root);

    fprintf(stderr, "[android] game root: %s\n", root);
    fprintf(stderr, "[android] binary: %s (%s), payload: %s\n",
            "libisaac.so", "aarch64", segs);

    mkdir(saves, 0755);
    mkdir(mods, 0755);
    setenv("HOME", root, 1);
    setenv("XDG_DATA_HOME", root, 1);
    setenv("ISAAC_SAVE_DIR", saves, 1);
    setenv("ISAAC_NATIVE_WINDOW", "1", 1);
    setenv("ISAAC_NATIVE_MODS", "1", 1);
    setenv("ISAAC_NATIVE_MODS_DIR", mods, 1);
    setenv("PORTMASTER_FULLSCREEN", "1", 1);
    setenv("ISAAC_LOG_TIME", "1", 1);
    setenv("ISAAC_SKIP_SIZE_CHECK", "1", 1);
    setenv("ISAAC_CRASH_LOG", crash, 1);
    unsetenv("ALSOFT_DRIVERS");   /* OpenAL Soft: default Android OpenSL backend */

    { char code[4096];
      snprintf(code, sizeof code, "%s/isaac.code", root); jit_files(segs, code); }
    char *argv[5];
    argv[0] = (char *)"isaac";
    argv[1] = segs;
    argv[2] = guest;
    argv[3] = (char *)"main";
    argv[4] = NULL;

    (*env)->ReleaseStringUTFChars(env, jinternal, internal);
    if (external) (*env)->ReleaseStringUTFChars(env, jexternal, external);

    /* Save sync: pull before the game opens its saves, push after it closes
     * them. Failures are logged and never keep the game from running. */
    steam_sync_run(0, root, saves);

    int rc = isaac_native_main(4, argv);
    fprintf(stderr, "[android] isaac_native_main returned %d\n", rc);

    steam_sync_run(1, root, saves);
    fflush(stderr);
    return (jint)rc;
}

/* Isaac Duo: achievements with the mods the port brings.
 * The game holds achievements and progress back while any mod is loaded (until Mom is beaten without mods). The mods
 * Isaac Duo puts in mods/ itself carry a ".isaacduo-version" file (BundledMods.java). When every enabled mod there is
 * one of those, the game's check (sub_0096f5e0, see DUO_LIFT_PATCHES) carries on as on an unmodded game; any other
 * mod turned on and it is the game's own rule again. A mod is enabled when its folder has a metadata.xml and no
 * disable.it. Read again at most every two seconds: the Mods menu can turn mods on and off while the game runs. */
#include <dirent.h>
#include <time.h>
int isaac_duo_only_bundled_mods(void) {
    static int cached = 0;
    static double at = -10.0;
    struct timespec ts;
    clock_gettime(CLOCK_MONOTONIC, &ts);
    double now = ts.tv_sec + ts.tv_nsec / 1e9;
    if (now - at < 2.0) return cached;
    at = now;
    const char *dir = getenv("ISAAC_NATIVE_MODS_DIR");
    DIR *d = dir ? opendir(dir) : NULL;
    int ours = 0, foreign = 0;
    if (d) {
        struct dirent *e;
        char p[4096];
        struct stat st;
        while ((e = readdir(d)) != NULL) {
            if (e->d_name[0] == '.') continue;
            snprintf(p, sizeof p, "%s/%s/metadata.xml", dir, e->d_name);
            if (stat(p, &st) != 0) continue;                       /* not a mod */
            snprintf(p, sizeof p, "%s/%s/disable.it", dir, e->d_name);
            if (stat(p, &st) == 0) continue;                       /* turned off */
            snprintf(p, sizeof p, "%s/%s/.isaacduo-version", dir, e->d_name);
            /* these two only show things, whoever put them there (BundledMods.trusted) */
            if (stat(p, &st) == 0 || !strcasecmp(e->d_name, "external item descriptions_836319872")
                || !strcasecmp(e->d_name, "enhanced boss bars_2635267643")) ours++; else foreign++;
        }
        closedir(d);
    }
    int v = ours > 0 && foreign == 0;
    if (v != cached || at < 1.0)
        __android_log_print(ANDROID_LOG_INFO, "IsaacDuo", "achievements: %d of ours, %d other mods on -> %s",
                            ours, foreign, v ? "allowed" : "game's rule");
    cached = v;
    return v;
}

/* Isaac Duo: the game's language.
 * GameLanguage.java picks it (the player's choice, else the device's) when the language's archive is there;
 * SetLanguage takes it from here (see DUO_LIFT_PATCHES). The ids are the string table's own <language id>.
 * Manager+0x4abf0 and +0x4ac08 are StringTables: +0 the language, +4 a std::map<language id, column>. */
static volatile int g_duo_language;          /* 0 = English */
static uint32_t g_duo_english;               /* English's column + 1; 0 = not known yet */

JNIEXPORT void JNICALL
Java_org_tboi_recomp_NativeBridge_setLanguage(JNIEnv *env, jclass cls, jint id) {
    (void)env; (void)cls;
    g_duo_language = (int)id;
}

/* The column of a language in a StringTable, or -1. MSVC's map node: left +0, parent +4, right +8, isnil +0xd,
 * key +0x10, value +0x14; the map's head node is the nil, and its parent is the root. */
static int duo_language_column(uint32_t table, int id) {
    uint32_t head = android_rd32(table + 4u), n = android_rd32(head + 4u);
    for (int depth = 0; depth < 32 && android_guest_ok(n, 0x18u) && !android_rd8(n + 0xdu); ++depth) {
        int32_t key = android_rd32s(n + 0x10u);
        if (key == id) return (int)android_rd32s(n + 0x14u);
        n = android_rd32(n + (id < key ? 0u : 8u));
    }
    return -1;
}

void isaac_duo_set_language(uint32_t manager) {
    static const uint32_t tables[2] = { 0x4abf0u, 0x4ac08u };
    int id = g_duo_language, set = 0;
    if (id <= 0) return;
    int en = duo_language_column(manager + tables[0], 0);
    if (en < 0) return;                      /* no table: leave the game as it is */
    g_duo_english = (uint32_t)en + 1u;
    for (int i = 0; i < 2; ++i) {
        uint32_t at = manager + tables[i];
        if (duo_language_column(at, id) < 0 || !android_guest_ok(at, 4)) continue;
        uint32_t v = (uint32_t)id;
        memcpy(recomp_mem_base + at, &v, 4);
        ++set;
    }
    __android_log_print(ANDROID_LOG_INFO, "IsaacDuo", "language %d: %d table(s), English is column %d", id, set, en);
}

/* The text the game is about to use: `texts` is the key's row (one pointer a column), `text` the chosen one. */
uint32_t isaac_duo_text(uint32_t texts, uint32_t text) {
    if (g_duo_language <= 0 || !g_duo_english || (text && android_rd8(text))) return text;
    uint32_t en = android_rd32(texts + 4u * (g_duo_english - 1u));
    return en ? en : text;
}

/* The translations' main menu is Repentance's, not Repentance+'s: its sheets have other entries in other places ("Mods"
 * where the game now has "Challenges"), so each would open something else. Those files are passed over and the game uses
 * its own, in English. The title page and the character menu did not change and stay translated. `path` is the whole
 * name the game asks an archive for, "resources.es/gfx/ui/main menu/gamemenu.png". */
int isaac_duo_old_file(uint32_t path) {
    static const char dir[] = "/gfx/ui/main menu/";
    char p[160];
    int n = 0;
    if (g_duo_language <= 0 || !path) return 0;
    for (; n < (int)sizeof p - 1; ++n) {
        char c = (char)android_rd8(path + (uint32_t)n);
        if (!c) break;
        p[n] = c == '\\' ? '/' : c >= 'A' && c <= 'Z' ? (char)(c + 32) : c;
        if (n == 10 && strncmp(p, "resources.", 10) != 0) return 0;      /* the usual case: not a translated file */
    }
    p[n] = 0;
    if (strncmp(p, "resources.", 10) != 0 || !strchr(p, '/')) return 0;
    const char *f = strchr(p, '/');
    if (strncmp(f, dir, sizeof dir - 1) != 0) return 0;
    f += sizeof dir - 1;
    return strncmp(f, "titlemenu", 9) != 0 && strncmp(f, "charactermenu", 13) != 0;
}

/* Isaac Duo: is this a moment the run can be saved? In a run, the way the game's own exit asks it (Manager state 2,
 * Game+0x2659a), and with no room (+0x1b83c) or floor (+0x1c034) transition under way. */
int android_duo_can_save(void) {
    if (!android_duo_in_run()) return 0;
    uint32_t mgr = android_rd32(ANDROID_MGR_PTR), game = android_rd32(ANDROID_GAME_PTR);
    return mgr && android_rd32(mgr + 8u) == 2u && android_rd8(game + 0x2659au)
        && android_rd32(game + 0x1b83cu) == 0u && android_rd32(game + 0x1c034u) == 0u;
}
