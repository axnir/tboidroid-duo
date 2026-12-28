/* TboiDroid Duo, Copyright (C) 2026 espi0207 <https://github.com/espi0207/tboidroid-duo>
 * SPDX-License-Identifier: GPL-3.0-only
 * duo_saves.h. With a folder, it leaves there what a cut at each step leaves, for RunsTest.java. */
#include <signal.h>
#include <stdlib.h>
#include <sys/resource.h>
#include <sys/wait.h>
static int g_cut = -1, g_step;
#define SAVES_STEP(what) do { if (g_step++ == g_cut) kill(getpid(), SIGKILL); } while (0)
#define SAVES_WAIT_US 60000
#include "duo_saves.h"

static int bad, done;
static char dir[600], copies[700];
static void is(const char *what, long got, long want) { ++done; if (got != want) { ++bad; printf("BAD  %s: %ld, not %ld\n", what, got, want); } }
static const char *at(const char *n) { static char p[4][900]; static int i; i = (i + 1) & 3; snprintf(p[i], sizeof p[i], "%s/%s", dir, n); return p[i]; }
/* the last byte says which save it is of; 0: there is none */
static int which(const char *p) { FILE *f = fopen(p, "rb"); if (!f) return 0; int c = fseek(f, -1, SEEK_END) ? -1 : fgetc(f); fclose(f); return c < 0 ? -1 : c - '0'; }
static int put(const char *n, size_t len, int k) { char *b = malloc(len); memset(b, 'x', len); b[len - 1] = (char)('0' + k); int ok = saves_write(at(n), b, len); free(b); return ok; }
#define RUN(k) put("gamestate2.dat", 90000, k)
#define PROGRESS(k) put("persistentgamedata2.dat", 4000, k)
static int r(void) { return which(at("gamestate2.dat")); }
static int p(void) { return which(at("persistentgamedata2.dat")); }
static void fresh(const char *in, const char *name) { snprintf(dir, sizeof dir, "%s/%s", in, name); mkdir(dir, 0755); snprintf(copies, sizeof copies, "%s-copies", dir); duo_saves_copies(copies); }
static long note(char *out) { char q[900]; snprintf(q, sizeof q, "%s/no-leidas.txt", copies); FILE *f = fopen(q, "r"); size_t n = f ? fread(out, 1, 9, f) : 0; if (f) fclose(f); out[n] = 0; return (long)n; }
static int accepted(void) { char q[900]; snprintf(q, sizeof q, "%s/persistentgamedata2.ultima.dat", copies); return which(q); }
static int second(void) { char q[900]; snprintf(q, sizeof q, "%s/gamestate2.ultima.dat", copies); return which(q); }

int main(int argc, char **argv) {
    char own[] = "/tmp/saves-XXXXXX", n[10];
    const char *in = mkdtemp(own);
    fresh(in, "a");
    is("written", RUN(1) & PROGRESS(1), 1); is("  the run", r(), 1); is("  the progress", p(), 1); is("  the second copy", second(), 1); is("  the progress's too", accepted(), 1); is("  no mark", access(at("par2"), F_OK), -1);
    RUN(2); is("the run waits for its progress", r(), 1); PROGRESS(2); is("  both", r() * 10 + p(), 22);
    RUN(3); usleep(200000); is("if none comes it goes alone", r() * 10 + p(), 32);
    RUN(4); saves_settle(); is("or on closing", r(), 4);
    RUN(5); RUN(6); PROGRESS(6); is("two in a row: the last one", r() * 10 + p(), 66); usleep(200000); is("  and it stays", r() * 10 + p(), 66);
    PROGRESS(7); is("progress alone", r() * 10 + p(), 67); is("  with its copy", accepted(), 7);
    put("20261228.persistentgamedata2.dat", 4000, 8); RUN(8); put("20261228.persistentgamedata2.dat", 4000, 8); put("persistentgamedata1.dat", 4000, 8); is("the game's own backup or another save do not bring the run", r(), 6); PROGRESS(8); is("  its progress does", r() * 10 + p(), 88);
    saves_delete(at("gamestate2.dat")); is("deleted one of this session: it ended", (note(n), !strcmp(n, "b")), 1); is("  nor a second copy", second(), 0); is("  really", r(), 0);
    RUN(9); saves_delete(at("gamestate2.dat")); usleep(200000); is("deleted while it waited: it does not appear later", r(), 0); saves_delete(at("gamestate2.dat")); is("  noted once", (note(n), !strcmp(n, "bb")), 1);
    fresh(in, "b"); { FILE *f = fopen(at("gamestate2.dat"), "wb"); fputc('1', f); fclose(f); mkdir(copies, 0755); } saves_delete(at("gamestate2.dat")); is("deleted one from before", (note(n), !strcmp(n, "8")), 1);
    put("options.ini", 80, 1); is("something else", which(at("options.ini")), 1);
    /* no room */
    fresh(in, "c"); RUN(1); PROGRESS(1);
    struct rlimit was, l; getrlimit(RLIMIT_FSIZE, &was); l = was; signal(SIGXFSZ, SIG_IGN);
    l.rlim_cur = 50000; setrlimit(RLIMIT_FSIZE, &l); is("no room for the run: it says so", RUN(2), 0); PROGRESS(1); is("  and the last one stays", r() * 10 + p(), 11); is("  the second copy too", second(), 1);
    { char q[900]; snprintf(q, sizeof q, "%s/gamestate2.ultima.dat.tmp", copies); mkdir(q, 0755); setrlimit(RLIMIT_FSIZE, &was); is("the run fits and its second copy does not", RUN(5) & PROGRESS(5), 1); is("  the old one is not left as if it were of this one", r() * 10 + second(), 50); rmdir(q); RUN(1); PROGRESS(1); }
    l.rlim_cur = 2000; setrlimit(RLIMIT_FSIZE, &l); is("no room for the progress", PROGRESS(3), 0); is("  nor a copy of what is not there", accepted(), 1); is("  the last one stays", r() * 10 + p(), 11);
    setrlimit(RLIMIT_FSIZE, &was); is("and with room again", RUN(4) & PROGRESS(4), 1); is("  both", r() * 10 + p(), 44);
    int steps = 0;
    for (int k = 0; argc > 1 && k < 40; ++k) {
        char name[20]; snprintf(name, sizeof name, "%02d", k); fresh(argv[1], name); duo_saves_copies("");
        pid_t c = fork();
        if (!c) { RUN(1); PROGRESS(1); g_step = 0; g_cut = k; RUN(2); PROGRESS(2); _exit(0); }
        int s; waitpid(c, &s, 0); if (!WIFSIGNALED(s)) break;
        ++steps;
    }
    if (argc > 1) is("a cut at every step", steps, 7);
    /* and at any moment, whole files always */
    for (int i = 0; argc > 1 && i < 150; ++i) {
        char name[20]; snprintf(name, sizeof name, "r%03d", i); fresh(argv[1], name); duo_saves_copies("");
        int go[2]; if (pipe(go)) return 1;
        pid_t c = fork();
        if (!c) { RUN(1); PROGRESS(1); if (write(go[1], "x", 1) != 1) _exit(1); for (int k = 0;; k ^= 1) { RUN(k + 1); PROGRESS(k + 1); } }
        char x; if (read(go[0], &x, 1) != 1) return 1; usleep((unsigned)(i * 137 % 20000)); kill(c, SIGKILL); waitpid(c, NULL, 0); close(go[0]); close(go[1]);
    }
    char rm[80]; snprintf(rm, sizeof rm, "rm -rf %s", in); if (system(rm)) return 1;
    if (bad) printf("duo_saves_test: %d BAD of %d\n", bad, done); else printf("duo_saves_test: ok, %d checks\n", done);
    return bad != 0;
}
