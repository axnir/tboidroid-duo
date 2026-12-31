/* TboiDroid Duo, Copyright (C) 2026 espi0207 <https://github.com/espi0207/tboidroid-duo>
 * SPDX-License-Identifier: GPL-3.0-only */
/* The pictures of a room, kept for the next one. The game opens the same PNGs in nearly every room (the rays of light, the
 * shading, the backdrop of the floor), some of them twice, and the picture on the screen waits (issue #16). Those that it
 * asks for a second time are kept as they were left, up to 16 MB, the least used go first.
 * Only what comes from the game's own archives: what is in them does not change, and their record says which one it is. The
 * files of a mod are read each time. */
#ifndef DUO_PICTURES_H
#define DUO_PICTURES_H
#include <stdint.h>
#include <stdlib.h>
#include <string.h>

#define DUO_PIC_MOST (16u << 20)
#define DUO_PIC_N 256u
#define DUO_PIC_SEEN 1024u                      /* power of two */

typedef struct { uint32_t entry, record[6], w, h, flags; } duo_pic_key;       /* where its record is, and what it says */
/* coded: whether its small form (host_gl_lazy.c) is known: 0 no, 1 it is code, 2 it does not get small */
typedef struct { duo_pic_key key; uint32_t len; uint64_t used; uint8_t *px, *code; uint32_t codelen; uint8_t coded, gray; } duo_pic;

static duo_pic g_pic[DUO_PIC_N];
static duo_pic_key g_pic_seen[DUO_PIC_SEEN];
static uint64_t g_pic_clock;
static size_t g_pic_bytes;

static inline size_t duo_pic_bytes(void) { return g_pic_bytes; }
static inline void duo_pic_drop(duo_pic *p) { free(p->px); free(p->code); g_pic_bytes -= p->len + p->codelen; memset(p, 0, sizeof *p); }
static inline void duo_pic_clear(void) { for (uint32_t i = 0; i < DUO_PIC_N; ++i) if (g_pic[i].px) duo_pic_drop(&g_pic[i]); memset(g_pic_seen, 0, sizeof g_pic_seen); }

static inline duo_pic *duo_pic_find(const duo_pic_key *k, uint32_t len) {
  for (uint32_t i = 0; i < DUO_PIC_N; ++i)
    if (g_pic[i].px && g_pic[i].len == len && !memcmp(&g_pic[i].key, k, sizeof *k)) { g_pic[i].used = ++g_pic_clock; return &g_pic[i]; }
  return NULL;
}
static inline const uint8_t *duo_pic_get(const duo_pic_key *k, uint32_t len) { const duo_pic *p = duo_pic_find(k, len); return p ? p->px : NULL; }

/* what is over the most it may, but not this one */
static inline void duo_pic_fit(const duo_pic *stays, uint32_t more) {
  while (g_pic_bytes + more > DUO_PIC_MOST) {
    duo_pic *old = NULL;
    for (uint32_t i = 0; i < DUO_PIC_N; ++i) if (g_pic[i].px && &g_pic[i] != stays && (!old || g_pic[i].used < old->used)) old = &g_pic[i];
    if (!old) return;
    duo_pic_drop(old);
  }
}

/* one that had to be read; the first time it is only noted (NULL) */
static inline duo_pic *duo_pic_put(const duo_pic_key *k, const uint8_t *px, uint32_t len) {
  if (!len || len > DUO_PIC_MOST / 4u) return NULL;
  duo_pic_key *seen = &g_pic_seen[(k->entry * 0x9e3779b1u) >> 22 & (DUO_PIC_SEEN - 1u)];
  if (memcmp(seen, k, sizeof *k)) { *seen = *k; return NULL; }
  uint8_t *copy = (uint8_t *)malloc(len);
  if (!copy) return NULL;
  duo_pic_fit(NULL, len);
  duo_pic *room = NULL, *old = NULL;
  for (uint32_t i = 0; i < DUO_PIC_N; ++i) if (!g_pic[i].px) room = &g_pic[i]; else if (!old || g_pic[i].used < old->used) old = &g_pic[i];
  if (!room) { duo_pic_drop(old); room = old; }
  memcpy(copy, px, len); room->key = *k; room->len = len; room->used = ++g_pic_clock; room->px = copy; g_pic_bytes += len;
  return room;
}

/* its small form, or NULL: it does not get small */
static inline void duo_pic_code_put(duo_pic *p, const uint8_t *code, uint32_t len, int gray) {
  if (p->coded) return;
  if (!code) { p->coded = 2; return; }
  if (len > DUO_PIC_MOST / 4u || !(p->code = (uint8_t *)malloc(len ? len : 1u))) return;
  duo_pic_fit(p, len); memcpy(p->code, code, len); p->codelen = len; p->gray = (uint8_t)gray; p->coded = 1; g_pic_bytes += len;
}
#endif
