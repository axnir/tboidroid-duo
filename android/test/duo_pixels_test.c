/* TboiDroid Duo, Copyright (C) 2026 espi0207 <https://github.com/espi0207/tboidroid-duo>
 * SPDX-License-Identifier: GPL-3.0-only */
/* duo_pixels.h against the plain way of doing each thing, byte by byte. The vectors are ARM's: on a PC this tries the
 * rest of it; on a phone, all of it (NDK clang --target=aarch64-linux-android29 -O2, then adb push and run). */
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <time.h>
#include "duo_pixels.h"

static unsigned n, bad; static uint64_t R = 88172645463325252ull;
static uint32_t rnd(void) { R ^= R << 13; R ^= R >> 7; R ^= R << 17; return (uint32_t)(R >> 16); }
static void is(const char *what, unsigned k, int ok) { ++n; if (!ok && bad++ < 20) printf("BAD %s %u\n", what, k); }
static double ms(void) { struct timespec t; clock_gettime(CLOCK_MONOTONIC, &t); return t.tv_sec * 1e3 + t.tv_nsec / 1e6; }

static uint32_t adler0(uint32_t a, const uint8_t *p, uint32_t len) {
  uint32_t s1 = a & 0xffff, s2 = a >> 16;
  while (len--) { s1 = (s1 + *p++) % 65521; s2 = (s2 + s1) % 65521; }
  return s2 << 16 | s1;
}
static uint32_t crc0(uint32_t c, const uint8_t *p, uint32_t len) {
  c = ~c; while (len--) { c ^= *p++; for (int k = 0; k < 8; ++k) c = c & 1 ? c >> 1 ^ 0xedb88320u : c >> 1; } return ~c;
}
static void row0(uint8_t *row, const uint8_t *prev, uint32_t len, uint32_t bpp, int f) {      /* the PNG specification, 9.2 */
  for (uint32_t i = 0; i < len; ++i) {
    int a = i >= bpp ? row[i - bpp] : 0, b = prev ? prev[i] : 0, c = i >= bpp && prev ? prev[i - bpp] : 0, p = 0;
    if (f == 1) p = a;
    if (f == 2) p = b;
    if (f == 3) p = (a + b) / 2;
    if (f == 4) { int q = a + b - c, pa = abs(q - a), pb = abs(q - b), pc = abs(q - c); p = pa <= pb && pa <= pc ? a : pb <= pc ? b : c; }
    row[i] = (uint8_t)(row[i] + p);
  }
}
static void alpha0(uint8_t *p, uint32_t count, const uint8_t *t) {
  for (; count--; p += 4) { if (p[3] == 255) continue; if (!p[3]) { memset(p, 0, 4); continue; } for (int k = 0; k < 3; ++k) p[k] = t[p[3] << 8 | p[k]]; }
}
/* the texture's code, as host_gl_lazy.c writes it: a head (count * 2 + repeated?, 7 bits to a byte), then one value or count of them */
static size_t code0(const uint32_t *px, uint32_t np, int gray, uint8_t *out) {
  size_t o = 0; uint32_t least = gray ? 3 : 2, i = 0;
  while (i < np) {
    uint32_t r = 1, lit = i; while (i + r < np && px[i + r] == px[i]) ++r;
    int rep = r >= least;
    if (!rep) { do { i += r; for (r = 1; i + r < np && px[i + r] == px[i]; ) ++r; } while (i < np && r < least); r = i - lit; } else i += r;
    uint32_t v = r << 1 | rep; do { out[o++] = (v & 127) | (v > 127 ? 128 : 0); v >>= 7; } while (v);
    for (uint32_t k = 0; k < (rep ? 1 : r); ++k) { if (gray) out[o++] = px[lit + k] >> 24; else { memcpy(out + o, px + lit + k, 4); o += 4; } }
  }
  return o;
}

/* pictures like the game's: empty, flat, soft edges, noise */
static void paint(uint8_t *p, uint32_t np, int gray) {
  for (uint32_t i = 0; i < np; ) {
    uint32_t kind = rnd() % 5, len = 1 + rnd() % (kind < 2 ? 90 : 9), v = rnd(); if (kind == 0) v = 0; if (kind == 1) v |= 0xff000000u;
    while (len-- && i < np) { if (kind > 2) v = rnd() | (kind == 3 ? 0xff000000u : 0); uint32_t w = gray ? (v >> 24) * 0x01010101u : v; memcpy(p + 4 * i++, &w, 4); }
  }
}

int main(void) {
  enum { MAX = 1 << 21 };
  uint8_t *a = malloc(MAX + 64), *b = malloc(MAX + 64), *c = malloc(MAX + 64), *t = malloc(65536), *o1 = malloc(2 * MAX), *o2 = malloc(2 * MAX);
  for (unsigned i = 0; i < 65536; ++i) t[i] = (uint8_t)rnd();
  for (unsigned i = 0; i < MAX + 64; ++i) a[i] = (uint8_t)rnd();
  for (unsigned k = 0; k < 6000; ++k) {
    uint32_t len = k < 600 ? k : rnd() % 20000, off = rnd() % 33, s = k & 1 ? 1 : rnd() % 65521 << 16 | rnd() % 65521;
    is("adler", len, duo_adler(s, a + off, len) == adler0(s, a + off, len));
    uint32_t z = k & 1 ? 0 : rnd(), out = 0; if (duo_crc(z, a + off, len, &out)) is("crc", len, out == crc0(z, a + off, len));
  }
  memset(b, 255, MAX); is("adler, all 255", 0, duo_adler(65520u << 16 | 65520u, b, MAX) == adler0(65520u << 16 | 65520u, b, MAX));
  for (unsigned k = 0; k < 40000; ++k) {
    uint32_t bpp = (const uint8_t[]){1, 2, 3, 4, 6, 8, 4, 4}[k & 7], len = (k < 4000 ? k / 8 : rnd() % 300) * bpp, off = rnd() % 17, f = rnd() % 5; int first = rnd() % 8 == 0;
    if (rnd() & 1) for (uint32_t i = 0; i < len + 32; ++i) a[off + i] = rnd() % 3 ? 0 : (uint8_t)(rnd() % 7);
    memcpy(b, a + off, len + 40); memcpy(c, a + off, len + 40);
    const uint8_t *prev = first ? NULL : a + 4000 + rnd() % 5000;
    duo_unfilter(b, prev, len, bpp, f); row0(c, prev, len, bpp, f);
    is("row", f * 10 + bpp, !memcmp(b, c, len + 40));
  }
  for (unsigned k = 0; k < 3000; ++k) {
    uint32_t np = k < 200 ? k : rnd() % 5000; int gray = k & 1; paint(b + 4, np, gray); memcpy(c, b, 4 * np + 16);
    duo_alpha(b + 4, np, t); alpha0(c + 4, np, t); is("alpha", np, !memcmp(b, c, 4 * np + 16));
    paint(b, np, gray); size_t want = code0((uint32_t *)b, np, gray, o1), cap = k % 3 ? 4 * (size_t)np / 2 : want ? want - 1 : 0;
    memset(o2, 0xee, cap + 64); size_t got = duo_code(b, np, gray, o2, cap); int past = 0; for (int i = 0; i < 64; ++i) past |= o2[cap + i] != 0xee;
    is("code", np, !past && (want > cap ? got == (size_t)-1 : got == want && !memcmp(o1, o2, want)));
  }
  double T[9]; paint(b, MAX / 4, 0); uint32_t sink = 0;
  T[0] = ms(); sink += duo_adler(1, b, MAX); T[1] = ms(); uint32_t z = 0; duo_crc(0, b, MAX, &z); sink += z; T[2] = ms();
  for (uint32_t y = 1; y < 512; ++y) duo_unfilter(a + 4096 * y, a + 4096 * (y - 1), 4096, 4, 4);
  T[3] = ms();
  sink += (uint32_t)duo_code(b, MAX / 4, 0, o2, MAX); T[4] = ms(); duo_alpha(b, MAX / 4, t); T[5] = ms();
  printf("duo_pixels_test: %u checks, %u bad; 2 MB in ms: adler %.2f, crc %.2f, rows %.2f, code %.2f, alpha %.2f (%x)\n", n, bad, T[1] - T[0], T[2] - T[1], T[3] - T[2], T[4] - T[3], T[5] - T[4], sink & 1);
  free(a); free(b); free(c); free(t); free(o1); free(o2); return bad != 0;
}
