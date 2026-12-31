/* TboiDroid Duo, Copyright (C) 2026 espi0207 <https://github.com/espi0207/tboidroid-duo>
 * SPDX-License-Identifier: GPL-3.0-only */
/* TboiDroid Duo: runs the player's own isaac-ng.exe, translated on the device (traductor/, libtrad.a).
 *
 * This file has none of the game's code: it is the table of what has been translated, by address, the way in and out of
 * it (calls, imported Windows functions, longjmp) and the hooks: places of the program where the port does something of
 * its own first. Every translated function is `void f(CpuState *)`: registers in the state, guest return address on top
 * of the guest stack; its `ret` leaves the address in EIP. A call from one to another goes through a slot. */
#include <setjmp.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <sys/mman.h>
#include <sys/stat.h>
#include <time.h>
#include <unistd.h>

#include "isaac_host.h"
#include "dispatch_tbl.h"
#include "duo_pixels.h"
#include "duo_pictures.h"

typedef void (*guest_fn)(CpuState *restrict, uint32_t va);

/* the translator (traductor/trad/src/game.rs) */
void td_init(const uint8_t *segs, size_t len, const uint32_t *hooks, size_t n);
uint32_t td_total(void), td_progress(void);
int td_make(const char *path, uint32_t threads);
int td_load(const char *path, const uint64_t *syms, void (*add)(uint32_t, const uint8_t *), void (*slot)(uint32_t, uint32_t));
const uint8_t *td_one(uint32_t va, void (*slot)(uint32_t, uint32_t));
void td_why(char *buf, size_t cap);

extern uint32_t recomp_jmp_pending;
void recomp_run_pending(CpuState *restrict cpu);
void recomp_call_indirect(CpuState *restrict s, uint32_t target);

static guest_fn *g_fn;                 /* by address - G_TEXT_LO; pages nobody touches cost nothing */
static guest_fn g_slot[65536];         /* one for each address called directly */
static uint32_t *g_slot_va;
static uint32_t g_slots;
static uint32_t g_count, g_late, g_calls;
const uint32_t g_dva[1] = {0}, g_ndispatch = 0;   /* recomp_rt.c's profile: nothing here */
uint32_t g_reentry_eip;
extern struct CpuState *recomp_last_cpu;      /* for the crash report */

uint32_t jit_functions(void) { return g_count; }
static double now_ms(void) { struct timespec t; clock_gettime(CLOCK_MONOTONIC, &t); return t.tv_sec * 1e3 + t.tv_nsec / 1e6; }

/* ---- hooks ------------------------------------------------------- */
#define R32(a) (*(uint32_t *)isaac_g(a))
#define ARG(n) R32(s->ESP + 4u + 4u * (n))
static int ret(CpuState *s, uint32_t n) { s->EIP = R32(s->ESP); s->ESP += 4u + n; return 1; }

extern volatile int isaac_duo_hide_pickups, isaac_duo_hide_boss, isaac_duo_hide_hands;
uint32_t isaac_duo_text(uint32_t, uint32_t);
int isaac_duo_old_file(uint32_t), isaac_duo_only_bundled_mods(void);
void isaac_duo_set_language(uint32_t);
void isaac_hook_anm2_text(uint32_t esp), isaac_hook_stream_path(uint32_t esp);
int isaac_render_gate(void); void isaac_render_skipped(CpuState *restrict s); int isaac_archive_verify_on(void);

/* What the lower screen shows is not drawn above: these calls, from those places, do nothing. */
static int skip(CpuState *s, int on, uint32_t lo, uint32_t hi, uint32_t n) { uint32_t ra; return on && (ra = R32(s->ESP)) >= lo && ra < hi ? ret(s, n) : 0; }
#define SKIP(name, flag, lo, hi, n) static int name(CpuState *s) { return skip(s, flag, lo, hi, n); }
SKIP(h_pick_c, isaac_duo_hide_pickups, 0x9bbb04u, 0x9bc4dfu, 0xcu)
SKIP(h_pick_font, isaac_duo_hide_pickups, 0x9bbb04u, 0x9bc4dfu, 0x1cu)
SKIP(h_map, isaac_duo_hide_pickups, 0x9bb7f5u, 0x9bb7f6u, 0u)
SKIP(h_boss, isaac_duo_hide_boss, 0x9bb78eu, 0x9bb78fu, 4u)
SKIP(h_hand18, isaac_duo_hide_hands, 0x9be740u, 0x9bf16fu, 0x18u)
SKIP(h_hand14, isaac_duo_hide_hands, 0x9be740u, 0x9bf16fu, 0x14u)
SKIP(h_handc, isaac_duo_hide_hands, 0x9be740u, 0x9bf16fu, 0xcu)
static int h_text(CpuState *s) { s->ESI = isaac_duo_text(s->EAX, s->ESI); return 0; }
static int h_old_file(CpuState *s) { if (!isaac_duo_old_file(s->ECX)) return 0; s->EAX = 0xd00dd00du; return ret(s, 0); }
static int h_mods_ok(CpuState *s) { (void)s; return isaac_duo_only_bundled_mods(); }
/* Playing together (duo_net.c): always as with Steam, never through Epic's servers, and so without asking about them. */
static int h_service(CpuState *s) { if (ARG(0) == 3u) ARG(0) = 2u; return 0; }
/* It does not let anyone with mods in. The two the port gets along with only draw: they are let in. */
static int h_online_mods(CpuState *s) { if (!isaac_duo_only_bundled_mods()) return 0; s->EAX &= ~0xffu; return ret(s, 0); }
static int h_cross(CpuState *s) { uint32_t m = R32(0xc9b194u); (void)s; if (m && !R32(m + 0x2a6ccu)) R32(m + 0x2a6ccu) = 1u; return 0; }
/* The game gives each player a place on the screen: the first is who holds this device, also when playing with others. */
volatile int isaac_duo_mine = -1;
static int h_place(CpuState *s) { if (!s->ESI) isaac_duo_mine = (int)R32(s->EDI + 0x161cu); return 0; }
static int h_language(CpuState *s) { isaac_duo_set_language(s->ESI); return 0; }

/* The port's own, from before Duo: what each does is told in lift_patches.py. */
static int h_read_only(CpuState *s) { s->EBX &= ~0xffu; return 1; }
static int h_render(CpuState *s) { if (!isaac_render_gate()) return 0; isaac_render_skipped(s); return 1; }
static int h_mod_path(CpuState *s) { while (s->ESI && *(uint8_t *)isaac_g(s->ESI) == '/') ++s->ESI; return 0; }
static int h_verify(CpuState *s) { if (isaac_archive_verify_on()) return 0; s->ESP += 0xcu; s->EDI = R32(s->EBP - 0xe6cu); return 1; }
static int h_anm2(CpuState *s) { isaac_hook_anm2_text(s->ESP); return 0; }
static int h_stream(CpuState *s) { isaac_hook_stream_path(s->ESP); return 0; }

/* Libraries anyone can read the source of (zlib, miniz, libpng, stb_vorbis, libvorbis, the C runtime), in native code. */
int isaac_fast_tinfl_ok(uint32_t, uint32_t, uint32_t, uint32_t, uint32_t, uint32_t, uint32_t), isaac_fast_tinfl(uint32_t, uint32_t, uint32_t, uint32_t, uint32_t, uint32_t, uint32_t);
int isaac_fast_inflate_ring_ok(uint32_t, uint32_t, uint32_t, uint32_t, uint32_t, uint32_t), isaac_fast_inflate_ring(uint32_t, uint32_t, uint32_t, uint32_t, uint32_t, uint32_t);
int isaac_fast_imdct_r_loop_ok(uint32_t, uint32_t, uint32_t, uint32_t, uint32_t, uint32_t, uint32_t *, uint32_t *); void isaac_fast_imdct_r_loop(uint32_t, uint32_t, uint32_t, uint32_t, uint32_t, uint32_t);
int isaac_fast_inverse_mdct_ok(uint32_t, uint32_t, uint32_t, uint32_t); void isaac_fast_inverse_mdct(uint32_t, uint32_t, uint32_t, uint32_t);
int isaac_fast_vorbis_bitrev_ok(uint32_t, uint32_t);
int64_t isaac_fast_x87_trunc_i64(double); int32_t isaac_fast_x87_trunc_i32(double);
static int h_tinfl(CpuState *s) { if (!isaac_fast_tinfl_ok(s->ECX, s->EDX, ARG(0), ARG(1), ARG(2), ARG(3), ARG(4))) return 0; s->EAX = (uint32_t)isaac_fast_tinfl(s->ECX, s->EDX, ARG(0), ARG(1), ARG(2), ARG(3), ARG(4)); return ret(s, 0); }
static int h_inflate(CpuState *s) { if (!isaac_fast_inflate_ring_ok(s->ECX, s->EDX, ARG(0), ARG(1), ARG(2), ARG(3))) return 0; s->EAX = (uint32_t)isaac_fast_inflate_ring(s->ECX, s->EDX, ARG(0), ARG(1), ARG(2), ARG(3)); return ret(s, 0); }
static int h_imdct_loop(CpuState *s) { uint32_t lo = 0, len = 0; if (!isaac_fast_imdct_r_loop_ok(s->ECX, s->EDX, ARG(0), ARG(1), ARG(2), ARG(3), &lo, &len)) return 0; isaac_fast_imdct_r_loop(s->ECX, s->EDX, ARG(0), ARG(1), ARG(2), ARG(3)); return ret(s, 0); }
static int h_imdct(CpuState *s) { if (!isaac_fast_inverse_mdct_ok(s->ECX, s->EDX, ARG(0), ARG(1))) return 0; isaac_fast_inverse_mdct(s->ECX, s->EDX, ARG(0), ARG(1)); return ret(s, 0); }
static const uint8_t *span(uint32_t va, uint64_t len) { return va && isaac_is_guest_va(va) && (len < 2u || (va + len - 1u <= 0xffffffffu && isaac_is_guest_va((uint32_t)(va + len - 1u)))) ? isaac_g(va) : NULL; }
static int h_adler(CpuState *s) { const uint8_t *p = span(ARG(1), ARG(2)); if (!p) return 0; s->EAX = duo_adler(ARG(0), p, ARG(2)); return ret(s, 0); }
static int h_crc(CpuState *s) { const uint8_t *p = span(s->EDX, ARG(0)); return p && duo_crc(s->ECX, p, ARG(0), &s->EAX) ? ret(s, 0) : 0; }
static int h_unfilter(CpuState *s) {                    /* png_read_filter_row: png_row_info has the row's bytes at 4, the bits of a pixel at 0xb */
  const uint8_t *info = span(s->EDX, 12); if (!info || ARG(2) > 4u) return 0;
  uint32_t len = R32(s->EDX + 4u), bpp = (info[0xb] + 7u) >> 3; uint8_t *row = (uint8_t *)span(ARG(0), len); if (!row || !len || !bpp) return 0;
  duo_unfilter(row, span(ARG(1), len), len, bpp, ARG(2)); return ret(s, 0);
}
static int h_alpha(CpuState *s) {                       /* a picture's colours times their alpha: ECX the pixels, EDX rows, of ARG(0); two tables */
  uint64_t n = (uint64_t)s->EDX * ARG(0); uint8_t *p = (uint8_t *)span(s->ECX, n * 4u); if (!p || n > 0x10000000u) return 0;
  duo_alpha(p, (uint32_t)n, isaac_g(*(uint8_t *)isaac_g(0xc9f954u) & 8u ? 0xc4b830u : 0xc3b830u)); return ret(s, 0);
}
/* The game's PNG reader (0xa84980), when all is ready to read the rows: a picture of its archives that was kept (duo_pictures.h) is
 * put in its place, and neither the rows, nor the alpha, nor the end of the file are gone through. DUO_PICTURES=0: no; =2: they
 * are, to see that it is the same. */
static struct { duo_pic_key key; const uint8_t *had, *up; duo_pic *pic; uint32_t len, ebp; } g_reads;
static int g_pics = -1; static uint32_t g_pics_had, g_pics_read, g_pics_wrong, g_pics_small;
static int h_pic_rows(CpuState *s) {
  memset(&g_reads, 0, sizeof g_reads);
  if (g_pics < 0) { const char *e = getenv("DUO_PICTURES"); g_pics = e ? atoi(e) : 1; }
  uint32_t file = R32(s->EBP + 8u), image = R32(s->EBP - 0x40u), px = R32(s->EBP - 0x34u);
  if (!g_pics || R32(s->EBP - 0x24u) != 4u || !span(file, 16) || R32(file) != 0xbc59c0u || !span(R32(file + 0xcu), 24)) return 0;
  duo_pic_key k = { .entry = R32(file + 0xcu), .w = R32(image + 0x18u), .h = R32(image + 0x1cu), .flags = *(uint8_t *)isaac_g(0xc9f954u) };
  uint64_t len = (uint64_t)k.w * k.h * 4u; uint8_t *to = (uint8_t *)span(px, len);
  if (!to || !len || len > DUO_PIC_MOST) return 0;
  memcpy(k.record, isaac_g(k.entry), sizeof k.record);
  g_reads.key = k; g_reads.len = (uint32_t)len; g_reads.ebp = s->EBP; g_reads.pic = duo_pic_find(&k, (uint32_t)len); g_reads.had = g_reads.pic ? g_reads.pic->px : NULL;
  if (!g_reads.had) { ++g_pics_read; return 0; }
  ++g_pics_had;
  if (g_pics == 2) return 0;
  memcpy(to, g_reads.had, len); return 1;
}
static int pic_put(CpuState *s) { return g_reads.had && g_reads.ebp == s->EBP && g_pics != 2; }
static int h_pic_alpha(CpuState *s) { return pic_put(s); }
static int h_pic_keep(CpuState *s) {
  if (!g_reads.len || g_reads.ebp != s->EBP) return 0;
  const uint8_t *px = span(R32(s->EBP - 0x34u), g_reads.len); if (!px) return 0;
  g_reads.up = px;                                      /* the next thing the game does is to give it to a texture */
  if (pic_put(s)) return 0;
  if (!g_reads.had) g_reads.pic = duo_pic_put(&g_reads.key, px, g_reads.len);
  else if (memcmp(px, g_reads.had, g_reads.len)) fprintf(stderr, "[jit] picture %08x is not as it was kept (%u)\n", g_reads.key.entry, ++g_pics_wrong);
  if (g_pics == 2 && !((g_pics_had + g_pics_read) % 500u)) fprintf(stderr, "[jit] pictures: %u kept, %u read, %u small, %u wrong, %u KB\n", g_pics_had, g_pics_read, g_pics_small, g_pics_wrong, (unsigned)(duo_pic_bytes() >> 10));
  return 0;
}
static int h_pic_end(CpuState *s) { int put = pic_put(s); memset(&g_reads, 0, sizeof g_reads); return put; }
/* host_gl_lazy.c, about these pixels: 1, this is their small form; 2, they do not get small; 0, it is not known */
int duo_pic_code(const uint8_t *px, uint32_t npix, const uint8_t **code, size_t *len, int *gray) {
  const duo_pic *p = g_reads.up == px && g_reads.len == npix * 4u ? g_reads.pic : NULL;
  if (!p || !p->coded || g_pics == 2) return 0;
  *code = p->code; *len = p->codelen; *gray = p->gray; return p->coded;
}
void duo_pic_code_is(const uint8_t *px, uint32_t npix, const uint8_t *code, size_t len, int gray) {
  duo_pic *p = g_reads.up == px && g_reads.len == npix * 4u ? g_reads.pic : NULL;
  if (!p) return;
  if (g_pics == 2 && p->coded) { ++g_pics_small; if (p->coded == 1 ? !code || p->codelen != len || p->gray != gray || memcmp(p->code, code, len) : code != NULL) fprintf(stderr, "[jit] picture %08x: its small form is not as it was kept (%u)\n", p->key.entry, ++g_pics_wrong); }
  duo_pic_code_put(p, code, (uint32_t)len, gray);
}
static int h_bitrev(CpuState *s) { return isaac_fast_vorbis_bitrev_ok(s->ECX, s->EDX) ? 0 : ret(s, 0); }
static double st0_pop(CpuState *s) { double d; memcpy(&d, s->ST0, 8); memcpy(s->ST0, s->ST1, 10); memcpy(s->ST1, s->ST2, 10); memcpy(s->ST2, s->ST3, 10); memcpy(s->ST3, s->ST4, 10); memcpy(s->ST4, s->ST5, 10); memcpy(s->ST5, s->ST6, 10); memcpy(s->ST6, s->ST7, 10); return d; }
static int h_to_i32(CpuState *s) { s->EAX = (uint32_t)isaac_fast_x87_trunc_i32(st0_pop(s)); return ret(s, 0); }
static int h_to_i64(CpuState *s) { uint64_t v = (uint64_t)isaac_fast_x87_trunc_i64(st0_pop(s)); s->EAX = (uint32_t)v; s->EDX = (uint32_t)(v >> 32); s->ECX = s->ESP; return ret(s, 0); }

/* address, where the code goes on when the hook gives 1 (0: it returns to its caller), the hook */
/* What the mods ask the game most, without the translator (duo_lua_fast.h): what is an object of, for all the game's functions that
 * Lua calls (ECX: Lua, EDX: the place; the class, and whether one that cannot be changed will do), and to look a name up in it. */
void *duo_lua_object(uint32_t esp, uint32_t lua, int at, uint32_t of, uint32_t ours, int fixed_too);
static int h_object(CpuState *s) {
  void *is = duo_lua_object(s->ESP, s->ECX, (int)s->EDX, R32(s->ESP + 4u), 0xca5570u, (uint8_t)R32(s->ESP + 8u) != 0);
  if (!is) return 0;
  s->EAX = isaac_va(is); return ret(s, 0);
}
int duo_lua_looks_up(uint32_t va) { return va == 0x866620u; }
static const struct hook { uint32_t va, to; int (*f)(CpuState *); } HOOKS[] = {
  {0x40b2f0u, 0, h_pick_c}, {0x40b390u, 0, h_pick_c}, {0xa34d10u, 0, h_pick_font}, {0x9a5b90u, 0, h_map}, {0x9a2c60u, 0, h_boss},
  {0x84de60u, 0, h_hand18}, {0x84fa90u, 0, h_hand14}, {0x84fc60u, 0, h_handc},
  {0xa40b86u, 0, h_text}, {0xa40df1u, 0, h_text}, {0xa2f730u, 0, h_old_file}, {0x96f5f9u, 0x96f654u, h_mods_ok}, {0x96a400u, 0, h_language},
  {0xa432f0u, 0, h_service}, {0x998901u, 0, h_cross}, {0x9215e0u, 0, h_online_mods}, {0x9c0024u, 0, h_place},
  {0x93ee74u, 0x93ee77u, h_read_only}, {0x946971u, 0x946976u, h_render}, {0xa30d88u, 0, h_mod_path}, {0xa3190du, 0xa319e1u, h_verify},
  {0x865e70u, 0, h_object}, {0x410043u, 0, h_anm2}, {0xa314c0u, 0, h_stream},
  {0xaa6890u, 0, h_tinfl}, {0xafc8e0u, 0, h_inflate}, {0xac42f0u, 0, h_imdct_loop}, {0xac4920u, 0, h_imdct}, {0xacecf0u, 0, h_adler},
  {0xad3ca0u, 0, h_unfilter}, {0xa863f0u, 0, h_alpha}, {0xab1e80u, 0, h_crc}, {0xadc670u, 0, h_bitrev}, {0xb116e0u, 0, h_to_i32}, {0xb11760u, 0, h_to_i64},
  {0xa84d94u, 0xa84dd6u, h_pic_rows}, {0xa84e4fu, 0xa84e6eu, h_pic_alpha}, {0xa84e6eu, 0, h_pic_keep}, {0xa84f4du, 0xa84f52u, h_pic_end},
};
#define NHOOKS (sizeof HOOKS / sizeof *HOOKS)
static uint32_t jit_hook(CpuState *s, uint32_t va) {
  for (unsigned i = 0; i < NHOOKS; ++i) if (HOOKS[i].va == va) return (uint32_t)HOOKS[i].f(s);
  return 0;
}

/* ---- instructions the translator leaves to the port -------------- */
uint32_t recomp_other_cpuid(CpuState *s, uint32_t leaf);
static uint32_t jit_trap(CpuState *s, uint32_t va) {
  const uint8_t *p = (const uint8_t *)isaac_g(va);
  if (p[0] == 0x0fu && p[1] == 0xa2u) {                                    /* cpuid: no AVX, no MMX */
    uint32_t r = recomp_other_cpuid(s, s->EAX);
    s->EAX = R32(r); s->EBX = R32(r + 4u); s->EDX = R32(r + 8u); s->ECX = R32(r + 12u);
    return 1;
  }
  if (p[0] == 0x8cu) return 1;                                             /* mov m16, sreg: only for the crash report of the C runtime */
  if (p[0] == 0x9cu) { s->ESP -= 4u; R32(s->ESP) = s->eflags | 2u; return 1; }   /* pushfd, popfd: is there a cpuid? */
  if (p[0] == 0x9du) { s->eflags = R32(s->ESP); s->ESP += 4u; return 1; }
  fprintf(stderr, "[jit] instruction not translated at %08x: %02x %02x %02x %02x %02x %02x (esp %08x, returns to %08x)\n",
          va, p[0], p[1], p[2], p[3], p[4], p[5], s->ESP, R32(s->ESP));
  abort();
}

/* ---- the table --------------------------------------------------- */
static void jit_add(uint32_t va, const uint8_t *code) { g_fn[va - G_TEXT_LO] = (guest_fn)(uintptr_t)code; ++g_count; }
static void jit_new_slot(uint32_t n, uint32_t va);
static guest_fn jit_get(uint32_t va) {
  uint32_t off = va - G_TEXT_LO;
  if (off >= G_TEXT_HI - G_TEXT_LO) return NULL;
  if (g_fn[off]) return g_fn[off];
  double t = now_ms();
  const uint8_t *code = td_one(va, jit_new_slot);
  if (!code) { char w[160]; td_why(w, sizeof w); fprintf(stderr, "[jit] %08x cannot be translated: %s\n", va, w); return NULL; }
  jit_add(va, code); ++g_late;
  for (uint32_t i = 0; i < g_slots; ++i) if (g_slot_va[i] == va) { g_slot[i] = g_fn[off]; break; }
  t = now_ms() - t;
  if (t > 8.0 || g_late <= 40u) fprintf(stderr, "[jit] %08x translated now, %.1f ms (number %u)\n", va, t, g_late);
  return g_fn[off];
}
static void jit_call(CpuState *s, uint32_t va) {
  uint32_t off = va - G_TEXT_LO;
  ++g_calls;
  if (off < G_TEXT_HI - G_TEXT_LO) { guest_fn f = g_fn[off] ? g_fn[off] : jit_get(va); if (f) { f(s, va); return; } }
  recomp_call_indirect(s, va);
  if (recomp_jmp_pending) recomp_run_pending(s);
}
static void jit_new_slot(uint32_t n, uint32_t va) { guest_fn f = g_fn[va - G_TEXT_LO]; g_slot[n] = f ? f : (guest_fn)jit_call; g_slot_va[n] = va; if (n >= g_slots) g_slots = n + 1; }

/* The program is translated the first time (or when the app or the game change) and kept in `cache`. */
static char g_segs[4096], g_cache[4096];
static uint8_t *g_blob; static size_t g_blob_len;
void jit_files(const char *segs, const char *cache) { snprintf(g_segs, sizeof g_segs, "%s", segs); snprintf(g_cache, sizeof g_cache, "%s", cache); }
static int jit_init(void) {
  if (g_blob) return 1;
  FILE *f = fopen(g_segs, "rb"); if (!f) return 0;
  fseek(f, 0, SEEK_END); g_blob_len = (size_t)ftell(f); rewind(f); uint8_t *b = malloc(g_blob_len);
  if (!b || fread(b, 1, g_blob_len, f) != g_blob_len) { fclose(f); free(b); return 0; }
  fclose(f);
  uint32_t h[2 * NHOOKS]; for (unsigned i = 0; i < NHOOKS; ++i) { h[2 * i] = HOOKS[i].va; h[2 * i + 1] = HOOKS[i].to; }
  td_init(b, g_blob_len, h, NHOOKS); g_blob = b;
  return 1;
}
/* -1: it could not; otherwise it is there. Asked from the app, with its progress on the screen, or when the game starts. */
int jit_make(int threads) { return jit_init() ? td_make(g_cache, (uint32_t)threads) : -1; }
uint32_t jit_total(void) { return td_total(); }
uint32_t jit_progress(void) { return td_progress(); }

static void jit_start(void) {
  if (g_fn) return;
  double t = now_ms();
  if (jit_make(4) < 0) { fprintf(stderr, "[jit] the game could not be translated (%s, %s)\n", g_segs, g_cache); abort(); }
  double t1 = now_ms();
  g_fn = mmap(NULL, (size_t)(G_TEXT_HI - G_TEXT_LO) * sizeof *g_fn, PROT_READ | PROT_WRITE, MAP_PRIVATE | MAP_ANONYMOUS | MAP_NORESERVE, -1, 0);
  g_slot_va = calloc(65536, 4);
  if (g_fn == MAP_FAILED || !g_slot_va) abort();
  const uint64_t syms[6] = {(uint64_t)(uintptr_t)recomp_mem_base, (uint64_t)(uintptr_t)g_slot, (uint64_t)(uintptr_t)jit_call,
                            (uint64_t)(uintptr_t)jit_call, (uint64_t)(uintptr_t)jit_hook, (uint64_t)(uintptr_t)jit_trap};
  if (td_load(g_cache, syms, jit_add, jit_new_slot) < 0) { fprintf(stderr, "[jit] the translation could not be loaded\n"); abort(); }
  for (uint32_t i = 0; i < g_slots; ++i) { guest_fn f = g_fn[g_slot_va[i] - G_TEXT_LO]; if (f) g_slot[i] = f; }
  fprintf(stderr, "[jit] %u functions and %u slots ready: translating %.0f ms, loading %.0f ms\n", g_count, g_slots, t1 - t, now_ms() - t1);
}

/* ---- the port's side ---------------------------------------------- */
int isaac_lifted_dispatch_cached(uint32_t va, CpuState *restrict cpu) {
  uint32_t off = va - G_TEXT_LO;
  if (off >= G_TEXT_HI - G_TEXT_LO || !g_fn || !g_fn[off]) return 0;
  ++g_calls; g_fn[off](cpu, va);
  return 1;
}
int isaac_lifted_dispatch(uint32_t va, CpuState *restrict cpu) {
  if (!g_fn) jit_start();
  guest_fn f = jit_get(va);
  if (!f) return 0;
  ++g_calls; f(cpu, va);
  return 1;
}
int isaac_dispatch_return(uint32_t va, CpuState *restrict cpu) { return isaac_lifted_dispatch(va, cpu); }   /* any address will do */
uint32_t isaac_dispatch_calls(void) { return g_calls; }
void isaac_dispatch_report(void) { fprintf(stderr, "[jit] %u functions, %u of them translated while playing, %u calls through the table\n", g_count, g_late, g_calls); }

/* setjmp/longjmp of the game (and C++ exceptions, which host_shims_eh.c carries out): the native frames are dropped and
 * the game goes on from the address in EIP, function by function, until it leaves the program (a return address of 0). */
/* _setjmp and not setjmp: on Android that one keeps the signals too, two calls to the system each time a mod asks the game something. */
static jmp_buf g_guest_jmp;
uint32_t g_guest_call_esp = 0xFFFFFFFFu;
void isaac_guest_longjmp(CpuState *restrict cpu) { (void)cpu; _longjmp(g_guest_jmp, 1); }
void isaac_guest_jmp_save(void *dst) { memcpy(dst, g_guest_jmp, sizeof(jmp_buf)); }
void isaac_guest_jmp_restore(const void *src) { memcpy(g_guest_jmp, src, sizeof(jmp_buf)); }
unsigned isaac_guest_jmp_size(void) { return (unsigned)sizeof(jmp_buf); }
static __attribute__((noinline)) void guest_call(uint32_t va, CpuState *restrict cpu) {
  recomp_last_cpu = (struct CpuState *)cpu;
  if (_setjmp(g_guest_jmp) == 0) {
    if (isaac_lifted_dispatch(va, cpu)) { if (recomp_jmp_pending) recomp_run_pending(cpu); return; }
    fprintf(stderr, "[jit] call to %08x, which is not in the program\n", va);
    abort();
  }
  for (;;) {
    if (recomp_jmp_pending) recomp_run_pending(cpu);
    if (cpu->EIP < G_TEXT_LO || cpu->EIP >= G_TEXT_HI || !isaac_lifted_dispatch(cpu->EIP, cpu)) return;
  }
}
void isaac_guest_call(uint32_t va, CpuState *restrict cpu) {
  jmp_buf saved; uint32_t esp = g_guest_call_esp;
  memcpy(saved, g_guest_jmp, sizeof(jmp_buf));
  g_guest_call_esp = cpu->ESP;
  guest_call(va, cpu);
  memcpy(g_guest_jmp, saved, sizeof(jmp_buf));
  g_guest_call_esp = esp;
}
