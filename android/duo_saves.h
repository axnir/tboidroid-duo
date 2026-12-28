/* TboiDroid Duo, Copyright (C) 2026 espi0207 <https://github.com/espi0207/tboidroid-duo>
 * SPDX-License-Identifier: GPL-3.0-only
 * How a save reaches the disk. The game writes the run in progress (gamestateN.dat) and a moment later the progress
 * (persistentgamedataN.dat), and takes a run only with the progress that was saved with it: closed between the two, the
 * run was lost. So the run waits for its progress and both take their places together: written apart, then a mark (parN),
 * then the two names, then the mark goes. Runs.finish() ends what a cut left at half. If no progress comes, the run goes alone.
 * Of each run and each progress a second copy is kept (isaacduo-copias/gamestateN.ultima.dat, persistentgamedataN.ultima.dat): what
 * is not the same as its copy is not as the game wrote it, and does not go to Steam. And what is deleted is noted for Runs.java:
 * 7 to 9, or a to c if this same session had saved it, which is one that ended. test/duo_saves_test.c tries it. */
#ifndef DUO_SAVES_H
#define DUO_SAVES_H
#include <pthread.h>
#include <stdint.h>
#include <stdio.h>
#include <string.h>
#include <sys/stat.h>
#include <unistd.h>

#ifndef SAVES_WAIT_US
#define SAVES_WAIT_US 500000
#endif
#ifndef SAVES_STEP
#define SAVES_STEP(what)                        /* the test cuts here */
#endif

static pthread_mutex_t g_saves_lock = PTHREAD_MUTEX_INITIALIZER;
static char g_saves_copies[1100];               /* isaacduo-copias; empty: neither second copies nor notes */
static char g_saves_run[4][1200];               /* the run that waits, or "" */
static unsigned g_saves_turn[4];
static int g_saves_mine[4];                     /* this session has saved a run there */

__attribute__((visibility("default"))) void duo_saves_copies(const char *dir) { snprintf(g_saves_copies, sizeof g_saves_copies, "%s", dir); }

/* 1 to 3 if the name of the file is what, the number and ".dat"; or 0 */
static int saves_slot(const char *path, const char *what) {
    const char *n = strrchr(path, '/');
    size_t w = strlen(what);
    n = n ? n + 1 : path;
    return !strncmp(n, what, w) && n[w] >= '1' && n[w] <= '3' && !strcmp(n + w + 1, ".dat") ? n[w] - '0' : 0;
}

static int saves_whole(const char *path, const void *data, size_t len) {
    FILE *f = fopen(path, "wb");
    if (!f) return 0;
    int ok = fwrite(data, 1, len, f) == len;
    ok = fflush(f) == 0 && fsync(fileno(f)) == 0 && ok;       /* or a power cut could leave the name without the contents */
    ok = fclose(f) == 0 && ok;
    if (!ok) unlink(path);
    return ok;
}

static void saves_note(char c) {
    char p[1200];
    if (!g_saves_copies[0]) return;
    snprintf(p, sizeof p, "%s/no-leidas.txt", g_saves_copies);
    FILE *f = fopen(p, "a");
    if (f) { fputc(c, f); fflush(f); fsync(fileno(f)); fclose(f); }
}

static void saves_second(int slot, char *out, size_t cap) { snprintf(out, cap, "%s/gamestate%d.ultima.dat", g_saves_copies, slot); }

static void saves_copy(const char *what, int slot, const void *data, size_t len) {
    char second[1200], half[1210];
    if (!g_saves_copies[0]) return;
    mkdir(g_saves_copies, 0755);
    snprintf(second, sizeof second, "%s/%s%d.ultima.dat", g_saves_copies, what, slot);
    snprintf(half, sizeof half, "%s.tmp", second);
    if (!saves_whole(half, data, len) || rename(half, second) != 0) unlink(second);      /* the old one is not of this */
}

static int saves_rename(const char *path) {
    char tmp[1210];
    snprintf(tmp, sizeof tmp, "%s.tmp", path);
    return rename(tmp, path) == 0;
}

/* the run that waits goes alone: its progress has not changed */
static int saves_alone(int slot) {
    if (!g_saves_run[slot][0]) return 1;
    int ok = saves_rename(g_saves_run[slot]);
    g_saves_run[slot][0] = 0;
    return ok;
}

static void saves_settle(void) {
    pthread_mutex_lock(&g_saves_lock);
    for (int i = 1; i <= 3; ++i) saves_alone(i);
    pthread_mutex_unlock(&g_saves_lock);
}

static void *saves_waited(void *arg) {
    unsigned a = (unsigned)(uintptr_t)arg, slot = a & 3u;
    usleep(SAVES_WAIT_US);
    pthread_mutex_lock(&g_saves_lock);
    if (g_saves_turn[slot] == a >> 2) saves_alone((int)slot);
    pthread_mutex_unlock(&g_saves_lock);
    return NULL;
}

static int saves_write_(const char *path, const void *data, size_t len) {
    char tmp[1210], mark[1210];
    snprintf(tmp, sizeof tmp, "%s.tmp", path);
    int run = saves_slot(path, "gamestate"), slot = saves_slot(path, "persistentgamedata");
    if (run) g_saves_run[run][0] = 0;            /* one newer than the one that waits */
    SAVES_STEP("begin");
    if (!saves_whole(tmp, data, len)) return 0;
    SAVES_STEP("written");
    if (run) {
        g_saves_mine[run] = 1;
        snprintf(g_saves_run[run], sizeof g_saves_run[run], "%s", path);
        unsigned turn = ++g_saves_turn[run] & 0x3fffffffu;
        g_saves_turn[run] = turn;
        pthread_t t;
        if (pthread_create(&t, NULL, saves_waited, (void *)(uintptr_t)(turn << 2 | (unsigned)run)) == 0) pthread_detach(t);
        else return saves_alone(run);
        saves_copy("gamestate", run, data, len);
        return 1;
    }
    if (!slot || !g_saves_run[slot][0]) return rename(tmp, path) == 0;
    snprintf(mark, sizeof mark, "%s", path);
    snprintf(strrchr(mark, '/') + 1, 8, "par%d", slot);
    if (!saves_whole(mark, "", 0)) { saves_alone(slot); return rename(tmp, path) == 0; }
    SAVES_STEP("marked");
    int ok = saves_alone(slot);
    SAVES_STEP("the run in its place");
    ok = rename(tmp, path) == 0 && ok;
    SAVES_STEP("both in their places");
    unlink(mark);
    return ok;
}

static int saves_write(const char *path, const void *data, size_t len) {
    pthread_mutex_lock(&g_saves_lock);
    int ok = saves_write_(path, data, len), slot = saves_slot(path, "persistentgamedata");
    if (ok && slot) saves_copy("persistentgamedata", slot, data, len);
    pthread_mutex_unlock(&g_saves_lock);
    fprintf(stderr, "[native] save %s: %u bytes, %s\n", strrchr(path, '/') ? strrchr(path, '/') + 1 : path, (unsigned)len, ok ? "written" : "FAILED");
    return ok;
}

static void saves_delete(const char *path) {
    char other[1210];
    int run = saves_slot(path, "gamestate");
    pthread_mutex_lock(&g_saves_lock);
    int waiting = run && g_saves_run[run][0];
    if (waiting) { g_saves_run[run][0] = 0; snprintf(other, sizeof other, "%s.tmp", path); unlink(other); }
    if ((unlink(path) == 0 || waiting) && run) {
        if (g_saves_mine[run]) {
            if (g_saves_copies[0]) { saves_second(run, other, sizeof other); unlink(other); }
            g_saves_mine[run] = 0;
            saves_note((char)('a' + run - 1));
        } else saves_note((char)('6' + run));
        fprintf(stderr, "[native] save gamestate%d.dat: deleted\n", run);
    }
    pthread_mutex_unlock(&g_saves_lock);
}
#endif
