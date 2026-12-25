/* TboiDroid Duo, Copyright (C) 2026 espi0207 <https://github.com/espi0207/tboidroid-duo>
 * SPDX-License-Identifier: GPL-3.0-only */
/* cc -g -fsanitize=address,undefined -Iandroid android/test/duo_board_test.c android/duo_board.c -o /tmp/t && /tmp/t */
#include "duo_board.h"
#include <assert.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#define F "duo_board_test.dat"
static uint8_t raw[260000]; static size_t rn;
static void rd(void) { FILE *f = fopen(F, "rb"); assert(f); rn = fread(raw, 1, sizeof raw, f); fclose(f); }
static void wr(const void *p, size_t n) { FILE *f = fopen(F, "wb"); assert(f); fwrite(p, 1, n, f); fclose(f); }
static void sane(void) { for (uint64_t h = 0; h <= BOARDS + 1; ++h) { const board *b = board_of(h); if (b) assert(strnlen(b->name, BOARD_NAME) < BOARD_NAME && b->n >= 0 && b->n <= BOARD_DETAILS && (b->has == 0 || b->has == 1)); } }
int main(void) {
  remove(F); board_open(F); int32_t d[100]; for (int i = 0; i < 100; ++i) d[i] = i;
  assert(!board_of(0) && !board_of(1) && !board_of(~0ull) && !board_find(NULL, 1, 1) && !board_find("", 1, 1));
  char big[300]; memset(big, 'a', 299); big[299] = 0; assert(!board_find(big, 2, 1)); big[BOARD_NAME - 1] = 0; int l = board_find(big, 2, 1); assert(l && !strcmp(board_of(l)->name, big));
  int a = board_find("20261224_scores_solo_R+", 2, 1), t = board_find("20261224_times_solo_R+", 1, 2); assert(a && t && a != t && a == board_find("20261224_scores_solo_R+", 0, 0) && board_of(a)->sort == 2);
  assert(board_put(a, 0, 50, d, 12) == 1 && board_put(a, 0, 40, d, 3) == 0 && board_put(a, 0, 50, d, 3) == 0 && board_of(a)->score == 50 && board_of(a)->n == 12);
  assert(board_put(a, 1, 10, d, 3) == 1 && board_of(a)->score == 10 && board_of(a)->details[2] == 2 && board_of(a)->details[3] == 0);
  assert(board_put(t, 0, 900, NULL, 5) == 1 && board_of(t)->n == 0 && board_put(t, 0, 950, d, 5) == 0 && board_put(t, 0, 800, d, 100) == 1 && board_of(t)->n == BOARD_DETAILS && board_put(t, 0, 700, d, -5) == 1 && board_of(t)->n == 0);
  assert(board_put(0, 0, 1, d, 1) == -1 && board_put(BOARDS + 1, 0, 1, d, 1) == -1 && board_put(~0ull, 1, 1, d, 1) == -1);
  board_open(F); a = board_find("20261224_scores_solo_R+", 2, 1); assert(board_of(a)->has && board_of(a)->score == 10); t = board_find("20261224_times_solo_R+", 1, 2); assert(board_of(t)->score == 700);
  /* more days than there is room for: the last ones stay */
  for (int i = 0; i < 900; ++i) { char n[40]; snprintf(n, sizeof n, "day%d", i); assert(board_put(board_find(n, 2, 1), 0, i, d, 4) == 1); }
  board_open(F); int k = board_find("day899", 2, 1); assert(board_of(k)->has && board_of(k)->score == 899); k = board_find("day0", 2, 1); assert(!board_of(k)->has);
  /* looking at old days does not take a run away */
  for (int i = 0; i < 2000; ++i) { char n[40]; snprintf(n, sizeof n, "old%d", i); assert(board_find(n, 2, 1)); }
  k = board_find("day898", 2, 1); assert(board_of(k)->has && board_of(k)->score == 898);
  /* a file that is cut, or with anything in it */
  rd(); static uint8_t w[260000]; for (size_t n = 0; n < rn; n += 997) { wr(raw, n); board_open(F); sane(); }
  srand(7); for (int i = 0; i < 4000; ++i) { memcpy(w, raw, rn); for (int j = 0; j < 40; ++j) w[(size_t)rand() % rn] = (uint8_t)rand(); wr(w, rn); board_open(F); sane(); board_put(board_find("x", 2, 1), 0, 1, d, 64); }
  memset(w, 0xff, rn); wr(w, rn); board_open(F); sane();
  remove(F); puts("duo_board_test: ok"); return 0;
}
