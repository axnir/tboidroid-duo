/* TboiDroid Duo, Copyright (C) 2026 espi0207 <https://github.com/espi0207/tboidroid-duo>
 * SPDX-License-Identifier: GPL-3.0-only
 * The game's vertices, handed to GL with each drawing. They went into one 4 MB buffer, a piece per drawing, while the GPU was
 * still reading the pieces before: a Mali's driver may answer that by copying the whole buffer, every time. From plain memory,
 * which the game uses on a PC too and GLES3 takes, GL copies what the drawing needs and nothing waits. Only the render
 * thread writes here, in the order of the drawings, and a drawing has read its own by the time it returns. */
#ifndef DUO_VERTICES_H
#define DUO_VERTICES_H
static struct { uint8_t *p; uint32_t n; } g_dv[2];     /* vertices, indices */
static int duo_vertices(void) {
  static int on = -1; if (on < 0) { const char *e = getenv("DUO_VERTICES"); on = !(e && *e == '0'); isaac_log("[isaac][gl] vertices %s", on ? "with each drawing" : "in one buffer"); }
  return on;
}
typedef struct { uint8_t *to; uint32_t n; } dv_copy;
static void dv_copy_x(const void *a) { dv_copy c; memcpy(&c, a, sizeof c); memcpy(c.to, (const uint8_t *)a + sizeof c, c.n); }
static void dv_free_x(const void *a) { void *p; memcpy(&p, a, sizeof p); free(p); }
static void duo_vertices_write(int ix, uint32_t at, const void *src, uint32_t n) {
  while (n) {                                          /* in pieces: the queue has its size */
    uint32_t k = n < (1u << 20) ? n : 1u << 20; dv_copy c = { g_dv[ix].p + at, k };
    uint8_t *q = isaac_glq_begin(dv_copy_x, sizeof c + k); memcpy(q, &c, sizeof c); memcpy(q + sizeof c, src, k); isaac_glq_end();
    src = (const uint8_t *)src + k; at += k; n -= k;
  }
}
static uint32_t duo_vertices_put(int ix, const void *src, uint32_t n) {
  if (g_dv[ix].n < n) {
    uint32_t m = n + n / 2 < (1u << 18) ? 1u << 18 : n + n / 2; uint8_t *p = malloc(m), *old = g_dv[ix].p; if (!p) abort();
    if (old) isaac_glq_post(dv_free_x, &old, sizeof old);        /* once the drawings before this have read it */
    g_dv[ix].p = p; g_dv[ix].n = m;
  }
  if (src) duo_vertices_write(ix, 0, src, n);
  return 0;
}
static const void *duo_vertices_at(int ix, uint32_t at) { return duo_vertices() ? g_dv[ix].p + at : (const void *)(uintptr_t)at; }
#endif
