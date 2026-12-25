/* TboiDroid Duo, Copyright (C) 2026 espi0207 <https://github.com/espi0207/tboidroid-duo>
 * SPDX-License-Identifier: GPL-3.0-only */
#include "duo_board.h"
#include <stdio.h>
#include <string.h>
#define MAGIC 0x31425354u                                  /* TSB1 */
static board g_b[BOARDS]; static uint32_t g_used[BOARDS], g_turn; static char g_path[512];
static int good(const board *b) { return memchr(b->name, 0, BOARD_NAME) && b->name[0] && b->n >= 0 && b->n <= BOARD_DETAILS && (b->sort == 1 || b->sort == 2) && (b->has == 0 || b->has == 1); }
static void keep(void) {
  if (!g_path[0]) return;
  char t[520]; snprintf(t, sizeof t, "%s.new", g_path); FILE *f = fopen(t, "wb"); if (!f) return;
  uint32_t h[2] = {MAGIC, 0}; for (int i = 0; i < BOARDS; ++i) h[1] += g_b[i].has == 1;
  int ok = fwrite(h, sizeof h, 1, f) == 1;
  for (int i = 0; i < BOARDS && ok; ++i) if (g_b[i].has) ok = fwrite(&g_b[i], sizeof g_b[i], 1, f) == 1;
  if (fclose(f)) ok = 0;
  if (ok) rename(t, g_path); else remove(t);
}
void board_open(const char *path) {
  memset(g_b, 0, sizeof g_b); memset(g_used, 0, sizeof g_used); g_turn = 0; snprintf(g_path, sizeof g_path, "%s", path);
  FILE *f = fopen(g_path, "rb"); if (!f) return;
  uint32_t h[2]; if (fread(h, sizeof h, 1, f) == 1 && h[0] == MAGIC)
    for (uint32_t i = 0; i < h[1] && i < BOARDS; ++i) { board b; if (fread(&b, sizeof b, 1, f) != 1) break; if (good(&b) && b.has) { g_b[i] = b; g_used[i] = ++g_turn; } }
  fclose(f);
}
int board_find(const char *name, int sort, int show) {
  size_t n = name ? strnlen(name, BOARD_NAME) : 0; if (!n || n == BOARD_NAME) return 0;
  int at = 0;
  for (int i = 0; i < BOARDS; ++i) {
    if (!strcmp(g_b[i].name, name)) { if (sort == 1 || sort == 2) { g_b[i].sort = sort; g_b[i].show = show; } g_used[i] = ++g_turn; return i + 1; }
    if (g_b[i].has != g_b[at].has ? !g_b[i].has : g_used[i] < g_used[at]) at = i;   /* full: one with nothing in it makes way, or else the oldest */
  }
  memset(&g_b[at], 0, sizeof g_b[at]); memcpy(g_b[at].name, name, n); g_b[at].sort = sort == 1 ? 1 : 2; g_b[at].show = show; g_used[at] = ++g_turn; return at + 1;
}
const board *board_of(uint64_t h) { return h >= 1 && h <= BOARDS && g_b[h - 1].name[0] ? &g_b[h - 1] : NULL; }
int board_put(uint64_t h, int force, int32_t score, const int32_t *details, int n) {
  board *b = (board *)board_of(h); if (!b) return -1;
  if (b->has && !force && (b->sort == 1 ? score >= b->score : score <= b->score)) return 0;
  if (!details || n < 0) n = 0;
  if (n > BOARD_DETAILS) n = BOARD_DETAILS;
  b->has = 1; b->score = score; b->n = n; memset(b->details, 0, sizeof b->details); if (n) memcpy(b->details, details, (size_t)n * 4u); keep(); return 1;
}
