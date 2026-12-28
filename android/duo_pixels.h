/* TboiDroid Duo, Copyright (C) 2026 espi0207 <https://github.com/espi0207/tboidroid-duo>
 * SPDX-License-Identifier: GPL-3.0-only */
/* What a picture goes through on its way to the screen, sixteen bytes at a time. The game opens the PNGs of a room each
 * time one walks into it, and the picture on the screen waits: byte by byte that was a third of the wait (issue #16).
 * Each one gives exactly what the plain way does (test/duo_pixels_test.c). */
#ifndef DUO_PIXELS_H
#define DUO_PIXELS_H
#include <stddef.h>
#include <stdint.h>
#include <string.h>
#ifdef __ARM_NEON
#include <arm_neon.h>
#endif
#if defined(__aarch64__) && defined(__linux__)
#include <sys/auxv.h>
#endif

/* zlib's adler32 */
static inline uint32_t duo_adler(uint32_t adler, const uint8_t *p, uint32_t len) {
  uint32_t s1 = adler & 0xffffu, s2 = adler >> 16;
  while (len) {
    uint32_t n = len < 5552u ? len : 5552u; len -= n;          /* as many as fit before the remainder has to be taken */
#ifdef __ARM_NEON
    static const uint8_t W[16] = {16, 15, 14, 13, 12, 11, 10, 9, 8, 7, 6, 5, 4, 3, 2, 1};
    const uint8x16_t w = vld1q_u8(W); uint32x4_t sum = vdupq_n_u32(0), before = sum, in = sum; uint32_t blocks = n / 16u;
    s2 += s1 * 16u * blocks;
    for (uint32_t k = 0; k < blocks; ++k, p += 16) {
      uint8x16_t d = vld1q_u8(p);
      before = vaddq_u32(before, sum); sum = vpadalq_u16(sum, vpaddlq_u8(d));
      in = vpadalq_u16(in, vmlal_u8(vmull_u8(vget_low_u8(d), vget_low_u8(w)), vget_high_u8(d), vget_high_u8(w)));
    }
    s1 += vaddvq_u32(sum); s2 += vaddvq_u32(before) * 16u + vaddvq_u32(in); n &= 15u;
#endif
    while (n--) { s1 += *p++; s2 += s1; }
    s1 %= 65521u; s2 %= 65521u;
  }
  return s2 << 16 | s1;
}

/* zlib's crc32, with the processor's own instruction for it; 0: it has none */
#ifdef __aarch64__
__attribute__((target("crc"))) static inline uint32_t duo_crc_run(uint32_t c, const uint8_t *p, uint32_t len) {
  for (; len >= 8u; len -= 8u, p += 8) { uint64_t v; memcpy(&v, p, 8); c = __builtin_arm_crc32d(c, v); }
  while (len--) c = __builtin_arm_crc32b(c, *p++);
  return c;
}
#endif
static inline int duo_crc(uint32_t crc, const uint8_t *p, uint32_t len, uint32_t *out) {
#ifdef __aarch64__
  static int has = -1; if (has < 0) has = (getauxval(AT_HWCAP) >> 7 & 1u) != 0;          /* HWCAP_CRC32 */
  if (has) { *out = ~duo_crc_run(~crc, p, len); return 1; }
#endif
  (void)crc; (void)p; (void)len; (void)out; return 0;
}

/* a row of a PNG back from its filter (0 to 4); prev: the row over it, or NULL */
static inline void duo_unfilter(uint8_t *row, const uint8_t *prev, uint32_t len, uint32_t bpp, uint32_t filter) {
  uint32_t i = 0;
  if (filter == 2u) {
    if (!prev) return;
#ifdef __ARM_NEON
    for (; i + 16u <= len; i += 16u) vst1q_u8(row + i, vaddq_u8(vld1q_u8(row + i), vld1q_u8(prev + i)));
#endif
    for (; i < len; ++i) row[i] = (uint8_t)(row[i] + prev[i]);
    return;
  }
  if (!filter || filter > 4u) return;
#ifdef __ARM_NEON
  if (bpp == 4u && filter == 1u) {
    const uint8x16_t z = vdupq_n_u8(0); uint8x16_t a = z;
    for (; i + 16u <= len; i += 16u) {
      uint8x16_t x = vld1q_u8(row + i); x = vaddq_u8(x, vextq_u8(z, x, 12)); x = vaddq_u8(x, vextq_u8(z, x, 8)); x = vaddq_u8(x, a);
      vst1q_u8(row + i, x); a = vreinterpretq_u8_u32(vdupq_laneq_u32(vreinterpretq_u32_u8(x), 3));
    }
  } else if (bpp == 4u && prev) {
    uint8x8_t a = vdup_n_u8(0), c = a; uint32_t v;
    for (; i + 4u <= len; i += 4u) {
      memcpy(&v, prev + i, 4); uint8x8_t b = vreinterpret_u8_u32(vdup_n_u32(v)), p; memcpy(&v, row + i, 4);
      if (filter == 3u) p = vhadd_u8(a, b);
      else {
        uint8x8_t pa = vabd_u8(b, c), pb = vabd_u8(a, c); uint16x8_t pc = vabdq_u16(vaddl_u8(a, b), vaddl_u8(c, c));
        uint8x8_t near = vqmovn_u16(pc);                       /* past 255 the other two are nearer, as they are at 255 */
        uint8x8_t is_a = vand_u8(vcle_u8(pa, pb), vcle_u8(pa, near)), is_b = vcle_u8(pb, near);
        p = vbsl_u8(is_a, a, vbsl_u8(is_b, b, c));
      }
      a = vadd_u8(vreinterpret_u8_u32(vdup_n_u32(v)), p); c = b;
      v = vget_lane_u32(vreinterpret_u32_u8(a), 0); memcpy(row + i, &v, 4);
    }
  }
#endif
  for (; i < len; ++i) {
    int a = i >= bpp ? row[i - bpp] : 0, b = prev ? prev[i] : 0, c = i >= bpp && prev ? prev[i - bpp] : 0, p;
    if (filter == 1u) p = a; else if (filter == 3u) p = (a + b) >> 1;
    else { int lo = a < b ? a : b, hi = a > b ? a : b, k = 3 * c - a - b; p = k <= lo ? hi : k >= hi ? lo : c; }
    row[i] = (uint8_t)(row[i] + p);
  }
}

/* colours times their alpha, by the game's own table (alpha << 8 | colour) */
static inline void duo_alpha(uint8_t *p, uint32_t count, const uint8_t *t) {
  uint32_t i = 0;
  while (i < count) {
#ifdef __ARM_NEON
    if (i + 4u <= count) {                                     /* most of a picture is solid, or empty */
      uint32x4_t v = vld1q_u32((const uint32_t *)(const void *)(p + 4u * i)), a = vshrq_n_u32(v, 24);
      if (vminvq_u32(a) == 255u) { i += 4u; continue; }
      if (!vmaxvq_u32(a)) { vst1q_u32((uint32_t *)(void *)(p + 4u * i), vdupq_n_u32(0)); i += 4u; continue; }
    }
#endif
    for (uint32_t end = i + 4u < count ? i + 4u : count; i < end; ++i) {
      uint8_t *q = p + 4u * i; uint32_t a = (uint32_t)q[3] << 8;
      if (a == 0xff00u) continue;
      if (!a) { memset(q, 0, 4); continue; }
      q[0] = t[a | q[0]]; q[1] = t[a | q[1]]; q[2] = t[a | q[2]];
    }
  }
}

/* A texture kept small until it is used: the code of host_gl_lazy.c (isaac_lazy_encode), in one go. Its length, or
 * (size_t)-1 if it does not fit in cap. gray: every pixel is one byte four times, and one is kept. */
static inline size_t duo_code(const uint8_t *px, uint32_t np, int gray, uint8_t *out, size_t cap) {
  const uint32_t least = gray ? 3u : 2u; size_t o = 0; uint32_t i = 0, lit = 0;
#define DUO_PX(k) ({ uint32_t v_; memcpy(&v_, px + (size_t)(k) * 4u, 4); v_; })
#define DUO_HEAD(count, rep, size) do { uint8_t h_[5]; uint32_t v_ = (count) << 1 | (rep), k_ = 0; \
    do { h_[k_++] = (uint8_t)((v_ & 127u) | (v_ > 127u ? 128u : 0u)); v_ >>= 7; } while (v_); \
    if (o + k_ + (size_t)(size) > cap) return (size_t)-1; \
    memcpy(out + o, h_, k_); o += k_; } while (0)
  for (;;) {
    /* where the next run starts */
    for (;; ++i) {
#ifdef __ARM_NEON
      while (i + 6u <= np) {
        const uint32_t *q = (const uint32_t *)(const void *)(px + (size_t)i * 4u);
        uint32x4_t b = vld1q_u32(q + 1), e = vceqq_u32(vld1q_u32(q), b);
        if (gray) e = vandq_u32(e, vceqq_u32(b, vld1q_u32(q + 2)));
        if (vmaxvq_u32(e)) break;
        i += 4u;
      }
#endif
      if (i + least > np) { i = np; break; }
      uint32_t v = DUO_PX(i); if (v == DUO_PX(i + 1u) && (!gray || v == DUO_PX(i + 2u))) break;
    }
    if (i > lit) {
      uint32_t n = i - lit; DUO_HEAD(n, 0u, (size_t)n * (gray ? 1u : 4u));
      if (gray) for (uint32_t k = 0; k < n; ++k) out[o++] = px[(size_t)(lit + k) * 4u + 3u];
      else { memcpy(out + o, px + (size_t)lit * 4u, (size_t)n * 4u); o += (size_t)n * 4u; }
    }
    if (i >= np) return o;
    uint32_t v = DUO_PX(i), r = least;
#ifdef __ARM_NEON
    while (i + r + 4u <= np && vminvq_u32(vceqq_u32(vld1q_u32((const uint32_t *)(const void *)(px + (size_t)(i + r) * 4u)), vdupq_n_u32(v)))) r += 4u;
#endif
    while (i + r < np && DUO_PX(i + r) == v) ++r;
    DUO_HEAD(r, 1u, gray ? 1u : 4u);
    if (gray) out[o++] = (uint8_t)(v >> 24); else { memcpy(out + o, &v, 4); o += 4; }
    i += r; lit = i;
  }
#undef DUO_PX
#undef DUO_HEAD
}
#endif
