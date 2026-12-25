/* TboiDroid Duo, Copyright (C) 2026 espi0207 <https://github.com/espi0207/tboidroid-duo>
 * SPDX-License-Identifier: GPL-3.0-only */
/* steam_split_fuzz <seconds> <seed>: Steam's messages, broken in every way, into the reader of steam/cm */
#include "native_steamproto.h"
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <time.h>
#include <zlib.h>
static unsigned long seen, bytes; static uint8_t scratch[1 << 16];
static void on(void *u, const isaac_cmmsg *m) { (void)u; char t[80]; ++seen; for (size_t i = 0; i < m->blen; ++i) bytes += m->body[i]; for (size_t i = 0; i < m->hlen; ++i) bytes += m->hdr[i]; isaac_pbr_str(m->hdr, m->hlen, 12, t, sizeof t); bytes += isaac_pbr_uint(m->body, m->blen, 1, 2); }
static size_t multi(uint8_t *o, size_t cap, const uint8_t *in, size_t n, int zip) {
  static uint8_t a[1 << 16], z[1 << 16]; size_t l = n + 4; if (l > 30000) return 0; memcpy(a, &(uint32_t){(uint32_t)n}, 4); memcpy(a + 4, in, n); const uint8_t *b = a; isaac_pbw w; static uint8_t body[1 << 16];
  if (zip) { z_stream s = {0}; deflateInit2(&s, 1, Z_DEFLATED, 31, 8, 0); s.next_in = a; s.avail_in = (uInt)l; s.next_out = z; s.avail_out = sizeof z; deflate(&s, Z_FINISH); l = s.total_out; deflateEnd(&s); b = z; }
  isaac_pbw_init(&w, body, sizeof body); if (zip) isaac_pbw_varint(&w, 1, n + 4); isaac_pbw_bytes(&w, 2, b, l); return w.overflow ? 0 : isaac_cm_frame(o, cap, 1, NULL, 0, body, w.len);
}
int main(int c, char **v) {
  time_t end = time(NULL) + atoi(v[1]); srand(c > 2 ? (unsigned)atoi(v[2]) : 1); unsigned long n = 0; static uint8_t a[1 << 16], b[1 << 16];
  while (time(NULL) < end) for (int k = 0; k < 200; ++k, ++n) {
    uint8_t h[40], d[200]; for (int i = 0; i < 200; ++i) d[i] = (uint8_t)rand(); isaac_pbw w; isaac_pbw_init(&w, h, sizeof h); isaac_pbw_fixed64(&w, 1, 7); isaac_pbw_str(&w, 12, "Some.Method#1");
    size_t l = isaac_cm_frame(a, sizeof a, (unsigned)rand() % 9000, h, w.len, d, (size_t)rand() % 200); int deep = rand() % 5;
    for (int i = 0; i < deep; ++i) { size_t m = multi(b, sizeof b, a, l, i == deep - 1 && rand() % 2); if (!m) break; memcpy(a, b, m); l = m; if (rand() % 6 == 0) a[(size_t)rand() % l] = (uint8_t)rand(); }
    if (rand() % 3 == 0) l = (size_t)rand() % (l + 1);
    if (l >= 8 && rand() % 4 == 0) memcpy(a + 4, &(uint32_t){rand() % 2 ? 0xfffffff8u + (uint32_t)rand() % 8 : (uint32_t)rand()}, 4);
    for (int i = rand() % 4; i && l; --i) a[(size_t)rand() % (rand() % 2 && l > 24 ? 24 : l)] = rand() % 3 ? (uint8_t)rand() : 255;
    uint8_t *x = malloc(l ? l : 1); memcpy(x, a, l); isaac_cm_split(x, l, scratch, sizeof scratch, on, NULL); free(x);
  }
  printf("%lu messages, %lu read: nothing broken\n", n, seen); return 0;
}
