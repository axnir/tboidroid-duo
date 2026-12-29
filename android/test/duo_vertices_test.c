/* TboiDroid Duo, Copyright (C) 2026 espi0207 <https://github.com/espi0207/tboidroid-duo>
 * SPDX-License-Identifier: GPL-3.0-only
 * The game's vertices on their way to a GL that is not one: it draws by reading what GL would read. Every way of sending them
 * draws the same, and with the one for phones no buffer is written between drawings, which is what costs on a Mali.
 * CA_C is host_gl_clientarrays.c as it is compiled; the queue and its thread are the real ones. */
#include <GLES3/gl3.h>
#include <stdarg.h>
#include <stdint.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include CA_C
#include <pthread.h>
#include <time.h>

uint8_t *recomp_mem_base;
uint64_t isaac_native_now_ns(void) { struct timespec t; clock_gettime(CLOCK_MONOTONIC, &t); return (uint64_t)t.tv_sec * 1000000000ull + (uint64_t)t.tv_nsec; }

int isaac_glq_start(void);
void isaac_log(const char *f, ...) { (void)f; }
uint32_t isaac_va_escape(const void *p, const void *who) { (void)p; (void)who; abort(); }
/* ---- the GL ---- (the file's own calls go to the queue, whose calls come here) */
#undef glGenBuffers
#undef glBindBuffer
#undef glBufferData
#undef glBufferSubData
#undef glVertexAttribPointer
#undef glEnableVertexAttribArray
#undef glDrawElements
static struct { uint8_t *p; size_t n; } B[64]; static GLuint nb = 1, ab, eb;
static struct { int on, size, stride; GLenum type; const uint8_t *p; GLuint buf; } V[16];
static unsigned long long seen, draws, writes;
static void mix(const void *p, size_t n) { const uint8_t *b = p; while (n--) seen = (seen ^ *b++) * 1099511628211ull; }
void glGenBuffers(GLsizei n, GLuint *o) { while (n--) *o++ = nb++; }
void glBindBuffer(GLenum t, GLuint b) { if (t == GL_ARRAY_BUFFER) ab = b; else eb = b; }
void glBufferData(GLenum t, GLsizeiptr n, const void *d, GLenum u) { GLuint b = t == GL_ARRAY_BUFFER ? ab : eb; (void)u; B[b].p = realloc(B[b].p, (size_t)n); B[b].n = (size_t)n; if (d) memcpy(B[b].p, d, (size_t)n); else ++writes, memset(B[b].p, 0xdd, (size_t)n); }
void glBufferSubData(GLenum t, GLintptr o, GLsizeiptr n, const void *d) { GLuint b = t == GL_ARRAY_BUFFER ? ab : eb; if ((size_t)(o + n) > B[b].n) { puts("BAD  a write past the buffer"); exit(1); } memcpy(B[b].p + o, d, (size_t)n); ++writes; }
void glVertexAttribPointer(GLuint i, GLint s, GLenum t, GLboolean z, GLsizei st, const void *p) { (void)z; V[i].size = s; V[i].type = t; V[i].stride = st; V[i].p = p; V[i].buf = ab; }
void glEnableVertexAttribArray(GLuint i) { V[i].on = 1; }
void glDrawElements(GLenum m, GLsizei n, GLenum t, const void *p) {
    const uint8_t *ix = eb ? B[eb].p + (uintptr_t)p : p; (void)m; ++draws;
    for (int k = 0; k < n; ++k) { uint32_t i = 0; memcpy(&i, ix + k * (t == GL_UNSIGNED_INT ? 4 : 2), t == GL_UNSIGNED_INT ? 4 : 2);
        for (int a = 0; a < 16; ++a) if (V[a].on) mix((V[a].buf ? B[V[a].buf].p + (uintptr_t)V[a].p : V[a].p) + i * (uint32_t)V[a].stride, (size_t)V[a].size * 4); }
}
/* ---- the game ---- */
static uint8_t *G; static uint32_t rnd = 7; static uint32_t r_(void) { return rnd = rnd * 1103515245u + 12345u, rnd >> 8; }
static void attr(int i, int size, int stride, uint32_t va) { isaac_gl_enable_vertex_attrib_array((GLuint)i); glq_glEnableVertexAttribArray((GLuint)i); isaac_gl_vertex_attrib_pointer((GLuint)i, size, GL_FLOAT, 0, stride, va); }
static void game(void) {
    static const uint16_t q[6] = { 0, 1, 2, 2, 1, 3 }; uint32_t v = isaac_va(G), x = v + (24u << 20);
    rnd = 7;
    for (int f = 0; f < 400; ++f) {
        int big = f == 200, verts = big ? 60000 : 4 * (1 + (int)(r_() % 300)), quads = verts / 4, n = quads * 6, odd = r_() % 3 == 0, apart = r_() % 5 == 0;
        for (uint32_t i = 0; i < (uint32_t)verts * 100u; i += 4) { uint32_t w = r_(); memcpy(G + i, &w, 4); }     /* the same memory again: a drawing must have kept its own */
        for (int k = 0; k < n; ++k) { uint16_t w = (uint16_t)(q[k % 6] + k / 6 * 4); if (odd) w = (uint16_t)(r_() % (uint32_t)verts); memcpy(G + (24u << 20) + k * 2, &w, 2); }
        if (apart) { attr(0, 3, 12, v); attr(1, 4, 16, v + (uint32_t)verts * 12u); attr(2, 2, 8, v + (uint32_t)verts * 28u); }
        else { attr(0, 3, 100, v); attr(1, 4, 100, v + 12); attr(2, 2, 100, v + 28); }
        isaac_gl_draw_elements(GL_TRIANGLES, n, GL_UNSIGNED_SHORT, x);
    }
}
int main(int argc, char **argv) {
    int queue = argc > 2; setenv("DUO_VERTICES", argv[1], 1);
    recomp_mem_base = malloc(33u << 20); G = recomp_mem_base + 4096; if (queue) isaac_glq_start();
    game(); if (queue) isaac_glq_wait(isaac_glq_mark());
    printf("%llu %016llx %llu\n", draws, seen, writes); return 0;
}
