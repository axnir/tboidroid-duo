/* TboiDroid Duo, Copyright (C) 2026 espi0207 <https://github.com/espi0207/tboidroid-duo>
 * SPDX-License-Identifier: GPL-3.0-only */
/* steam_stats_test <schema.bin> <app> <seconds>: Steam's side is played here, with the game's real list of achievements */
#include "../steam/steam_stats.h"
#include <assert.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <time.h>
#define ME 76561190000000001ull
static uint8_t B[1 << 20], C[1 << 20]; static size_t n;
static void v(uint64_t x) { while (x > 127) { B[n++] = (uint8_t)(x | 128); x >>= 7; } B[n++] = (uint8_t)x; }
static void f64(int f, uint64_t x) { v((uint64_t)f << 3 | 1); for (int i = 0; i < 8; ++i) B[n++] = (uint8_t)(x >> 8 * i); }
static void num(int f, uint64_t x) { v((uint64_t)f << 3); v(x); }
static void two(int f, uint32_t a, uint32_t b) { size_t at = n; num(1, a); num(2, b); uint8_t t[16]; size_t l = n - at; memcpy(t, B + at, l); n = at; v((uint64_t)f << 3 | 2); v(l); memcpy(B + n, t, l); n += l; }
int main(int c, char **a) {
  (void)c; static uint8_t L[1 << 20]; FILE *f = fopen(a[1], "rb"); size_t l = fread(L, 1, sizeof L, f); fclose(f); uint32_t app = (uint32_t)atoi(a[2]); static steam_stats s, z; static char T[70000];
  #define ANSWER(w1, app_) (n = 0, f64(1, app_), num(2, 1), num(3, 77), v(4 << 3 | 2), v(l), memcpy(B + n, L, l), n += l, two(5, 1, w1))
  stats_begin(&s, app, ME); assert(stats_ask(&s, C, sizeof C) > 18);
  /* before there is a connection */
  assert(stats_store(&s, C, sizeof C) == 0);
  ANSWER(5u, app); assert(stats_answer(&s, B, n) == 0); printf("app %u: %d achievements in %d words\n", app, s.achievements, s.words);
  char x0[64], x1[64], y[64]; strcpy(x0, s.a[0].name); strcpy(x1, s.a[1].name); strcpy(y, s.a[s.achievements - 1].name); assert(s.w[s.a[0].word].id == 1 && s.a[0].bit == 0 && s.a[1].bit == 1);
  assert(stats_has(&s, x0) && !stats_has(&s, x1)); assert(stats_unlock(&s, x0) == 0 && stats_unlock(&s, "not one of them") == -1 && stats_waiting(&s) == 0 && stats_store(&s, C, sizeof C) == 0);
  assert(stats_unlock(&s, x1) == 1 && stats_unlock(&s, x1) == 0 && stats_unlock(&s, y) == 1 && stats_waiting(&s) == 2);
  /* what is sent has all that Steam had: 5 | 2 */
  size_t k = stats_store(&s, C, sizeof C); assert(k); uint8_t w7[] = {6 << 3 | 2, 4, 8, 1, 16, 7}; assert(memmem(C, k, w7, sizeof w7));
  /* kept for another day, only for this account and this game */
  size_t t = stats_save(&s, T, sizeof T); assert(t); stats_begin(&z, app, ME + 1); assert(stats_load(&z, T, t) == 0); stats_begin(&z, app + 1, ME); assert(stats_load(&z, T, t) == 0); stats_begin(&z, app, ME); assert(stats_load(&z, T, t) == 2 && stats_waiting(&z) == 2);
  ANSWER(5u, app); assert(!stats_answer(&z, B, n) && stats_waiting(&z) == 2 && stats_store(&z, C, sizeof C) == k);
  /* Steam says no, says nothing, says it of another game, says it is out of date: it goes on waiting */
  n = 0; f64(1, app); num(2, 2); assert(stats_stored(&s, B, n) == -1 && stats_waiting(&s) == 2); assert(stats_stored(&s, B, 0) == -1 && stats_waiting(&s) == 2); n = 0; f64(1, app + 1); num(2, 1); assert(stats_stored(&s, B, n) == -1 && stats_waiting(&s) == 2);
  n = 0; f64(1, app); num(2, 1); num(5, 1); assert(stats_stored(&s, B, n) == 1 && stats_waiting(&s) == 2 && !stats_store(&s, C, sizeof C)); ANSWER(13u, app); assert(!stats_answer(&s, B, n) && stats_waiting(&s) == 2);
  k = stats_store(&s, C, sizeof C); uint8_t w15[] = {6 << 3 | 2, 4, 8, 1, 16, 15}; assert(memmem(C, k, w15, sizeof w15));
  n = 0; f64(1, app); num(2, 1); num(3, 99); two(4, 1, 13); assert(stats_stored(&s, B, n) == -1 && stats_waiting(&s) == 1 && !(s.w[0].value & 2));
  k = stats_store(&s, C, sizeof C); assert(k); n = 0; f64(1, app); num(2, 1); num(3, 100); assert(!stats_stored(&s, B, n) && !stats_waiting(&s) && stats_has(&s, x1) && stats_has(&s, y) && s.crc == 100);
  /* the number that keeps the PC game from wiping the account: with the first achievement, once, and never on its own */
  if (app == 250900) {
    stats_begin(&z, app, ME); stats_number(&z, "version", 1000); ANSWER(0u, app); assert(!stats_answer(&z, B, n) && !stats_store(&z, C, sizeof C)); assert(stats_unlock(&z, x1) == 1); k = stats_store(&z, C, sizeof C); uint8_t v7[] = {6 << 3 | 2, 5, 8, 7, 16, 0xe8, 7}; assert(memmem(C, k, v7, sizeof v7));
    n = 0; f64(1, app); num(2, 1); assert(!stats_stored(&z, B, n) && !stats_waiting(&z)); assert(stats_unlock(&z, y) == 1); k = stats_store(&z, C, sizeof C); assert(k && !memmem(C, k, v7, sizeof v7));
    n = 0; ANSWER(0u, app); two(5, 7, 1000); assert(!stats_answer(&z, B, n)); k = stats_store(&z, C, sizeof C); assert(k && !memmem(C, k, v7, sizeof v7));
  }
  /* another game's answer, one cut anywhere, one with bits changed: nothing breaks, and nothing half read stays */
  ANSWER(0u, app + 1); z = s; assert(stats_answer(&s, B, n) == -1 && !memcmp(&z, &s, sizeof s)); ANSWER(0u, app); size_t all = n; static uint8_t K[1 << 20]; memcpy(K, B, all);
  srand(3); time_t end = time(NULL) + atoi(a[3]); long tries = 0, taken = 0;
  while (time(NULL) < end) {
    size_t m = all; memcpy(B, K, all); if (rand() % 3 == 0) m = (size_t)rand() % all; for (int i = rand() % 6; i >= 0; --i) B[(size_t)(rand() % 2 ? rand() % 400 : rand()) % all] = (uint8_t)rand();
    uint8_t *h = malloc(m ? m : 1); memcpy(h, B, m); z = s; int r = stats_answer(&z, h, m); if (r) assert(!memcmp(&z, &s, sizeof s)); else { ++taken; assert(z.achievements <= STATS_ACHIEVEMENTS && z.words <= STATS_WORDS); }
    z = s; size_t q = m < 64 ? m : (size_t)rand() % 64; uint8_t *g = malloc(q ? q : 1); for (size_t i = 0; i < q; ++i) g[i] = (uint8_t)rand(); stats_stored(&z, g, q); stats_load(&z, (char *)g, q); free(g); free(h); ++tries;
  }
  printf("%ld broken answers, %ld could still be read: nothing broken\n", tries, taken); return 0;
}
