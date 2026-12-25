/* TboiDroid Duo, Copyright (C) 2026 espi0207 <https://github.com/espi0207/tboidroid-duo>
 * SPDX-License-Identifier: GPL-3.0-only */
/* TboiDroid Duo: a thread of the game that keeps its place.
 *
 * The port gives each of the game's worker threads a turn per frame, begun from its first line every time: good for the
 * ones that only look at a queue. The one that makes, joins and leaves rooms (its queue at 0x00c9fb54) waits for an answer
 * in the middle of a job, so this one has a native thread and a guest stack of its own. Only one of the two ever runs: they
 * hand over at the points where the other workers would give up their turn. */
#include <pthread.h>
#include <semaphore.h>
#include <setjmp.h>
#include <stdlib.h>
#include <string.h>
#include "isaac_host.h"

#define QUEUE_VA 0x00c9fb54u
#define STACK (512u << 10)
void isaac_guest_call(uint32_t va, CpuState *restrict cpu);
void isaac_guest_jmp_save(void *); void isaac_guest_jmp_restore(const void *);
extern uint32_t recomp_jmp_pending, g_reentry_eip, g_guest_call_esp; extern struct CpuState *recomp_last_cpu;

/* what belongs to whoever is running */
typedef struct { jmp_buf jmp; uint32_t pending, eip, esp, seh; struct CpuState *cpu; } place;
static void keep(place *p) { isaac_guest_jmp_save(p->jmp); p->pending = recomp_jmp_pending; p->eip = g_reentry_eip; p->esp = g_guest_call_esp; p->seh = isaac_r32(ISAAC_TEB_VA); p->cpu = recomp_last_cpu; }
static void back(const place *p) { isaac_guest_jmp_restore(p->jmp); recomp_jmp_pending = p->pending; g_reentry_eip = p->eip; g_guest_call_esp = p->esp; isaac_w32(ISAAC_TEB_VA, p->seh); recomp_last_cpu = p->cpu; }

static struct { int state, in; uint32_t entry, arg, stack; CpuState cpu; sem_t go, done; place its, ours; } g;   /* state: 0 new, 1 on its way, 2 ended */
int duo_co_is(uint32_t arg) { return arg == QUEUE_VA; }
int duo_co_in(void) { return g.in; }

static void *run(void *x) {
  while (sem_wait(&g.go)) ;
  recomp_jmp_pending = 0; g_reentry_eip = 0; isaac_w32(ISAAC_TEB_VA, 0xffffffffu);
  g.cpu.ESP = (g.stack + STACK - 64u) & ~15u; g.cpu.ECX = g.arg;
  g.cpu.ESP -= 4u; isaac_w32(g.cpu.ESP, g.arg); g.cpu.ESP -= 4u; isaac_w32(g.cpu.ESP, 0);
  isaac_guest_call(g.entry, &g.cpu);
  g.state = 2; sem_post(&g.done); return x;
}
/* its turn, until it waits for something; 1: it has ended */
int duo_co_slice(CpuState *cpu, uint32_t entry, uint32_t arg) {
  if (g.state == 2) return 1;
  keep(&g.ours);
  if (!g.state) {
    pthread_t t; pthread_attr_t a;
    g.entry = entry; g.arg = arg; g.cpu = *cpu; g.stack = isaac_guest_alloc(STACK);
    sem_init(&g.go, 0, 0); sem_init(&g.done, 0, 0); pthread_attr_init(&a); pthread_attr_setstacksize(&a, 16u << 20); pthread_attr_setdetachstate(&a, PTHREAD_CREATE_DETACHED);
    if (!g.stack || pthread_create(&t, &a, run, NULL)) { isaac_log("[net] the rooms' thread could not begin"); abort(); }
    g.state = 1;
  } else back(&g.its);
  g.in = 1; sem_post(&g.go); while (sem_wait(&g.done)) ; g.in = 0;
  back(&g.ours);
  return g.state == 2;
}
void duo_co_yield(void) { keep(&g.its); sem_post(&g.done); while (sem_wait(&g.go)) ; }

uint32_t duo_rand_seed = 1;                                /* rand(), as on the PC: build_android.py */
