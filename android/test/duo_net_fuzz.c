/* TboiDroid Duo, Copyright (C) 2026 espi0207 <https://github.com/espi0207/tboidroid-duo>
 * SPDX-License-Identifier: GPL-3.0-only */
/* What a stranger, and a player who was let in but means harm, can send: everything goes through got() with the address and
 * undefined behaviour sanitizers on. duo_net_fuzz [seconds] [seed] */
#include "../duo_net.c"
#include <stdarg.h>
static u8 mem[1 << 20]; static u32 at = 0x1000;
void isaac_log(const char *f, ...) { char b[2048]; va_list a; va_start(a, f); vsnprintf(b, sizeof b, f, a); va_end(a); }
uint32_t isaac_guest_alloc(uint32_t n) { u32 a = at; at += (n + 15u) & ~15u; return at < sizeof mem ? a : 0; }
void isaac_guest_call(u32 va, CpuState *restrict cpu) { (void)va; (void)cpu; }
uint8_t *recomp_mem_base = mem;
static unsigned R; static u32 rn(u32 n) { R = R * 1103515245u + 12345u; return n ? (R >> 8) % n : 0; }
static struct sockaddr_in addr(void) { struct sockaddr_in a = {.sin_family = AF_INET, .sin_port = htons((u16)(1024 + rn(5)))}; a.sin_addr.s_addr = htonl(0x7f000001u + rn(3)); return a; }
static void rnds(buf *w, unsigned n) { while (n--) put8(w, (u8)rn(256)); }
static void some_values(buf *w) { unsigned n = rn(6) ? rn(5) : rn(256); put8(w, (u8)n); for (unsigned i = 0; i < n && !w->bad; ++i) for (int k = 0; k < 2; ++k) { unsigned l = rn(5) ? rn(12) : rn(256); put8(w, (u8)l); rnds(w, l); } }
static u64 ids[6]; static u64 an_id(void) { return rn(8) ? ids[rn(6)] : (u64)rn(~0u) << 32 | rn(~0u); }
/** A message of the inside, well made or nearly. */
static void inner(buf *w, u8 *b, size_t cap) {
  static const u8 T[] = {M_JOIN, M_STATE, M_BYE, M_ALIVE, M_DATA, M_NO, M_ROOM, 0, 255}; u8 t = T[rn(sizeof T)]; start(w, b, cap, t); u64 lob = rn(9) ? (g_room.id ? g_room.id : g_join.lobby) : an_id();
  switch (t) {
  case M_JOIN: put64(w, lob); put64(w, an_id()); { unsigned n = rn(3) ? rn(20) : rn(256); put8(w, (u8)n); rnds(w, n); } if (rn(3)) put(w, g_proof, PROOF); else rnds(w, rn(20)); break;
  case M_STATE: case M_ROOM: put64(w, lob); put64(w, an_id()); put32(w, rn(3) ? g_room.version + 1 + rn(3) : rn(~0u)); rnds(w, 3); some_values(w); { unsigned n = rn(5) ? rn(5) : rn(256); put8(w, (u8)n); for (unsigned i = 0; i < n && !w->bad; ++i) { put64(w, ids[(i + rn(2)) % 6]); unsigned l = rn(3) ? rn(20) : rn(256); put8(w, (u8)l); rnds(w, l); some_values(w); } } break;
  case M_BYE: put64(w, lob); put64(w, an_id()); break;
  case M_ALIVE: put64(w, lob); put64(w, an_id()); put32(w, rn(9)); some_values(w); break;
  case M_DATA: put64(w, an_id()); put64(w, an_id()); put8(w, (u8)rn(4)); rnds(w, rn(3) ? rn(200) : rn(6000)); break;
  case M_NO: put64(w, lob); put64(w, an_id()); put32(w, rn(6)); break;
  default: rnds(w, rn(300));
  }
  if (!rn(4)) w->n = 5 + rn((u32)w->n - 4); if (!rn(5) && w->n > 5) b[5 + rn((u32)w->n - 5)] ^= (u8)(1u << rn(8));
  w->bad = 0;
}
static void game(void) {                                   /* and the game, that goes on asking meanwhile */
  static CpuState c; CpuState *s = &c; s->ESP = 0x80000u;
  static const u8 M[] = {17, 18, 19, 21, 22, 24, 28, 32, 35}; u32 m = M[rn(sizeof M)], *a = (u32 *)(void *)(mem + s->ESP + 4); u64 l = rn(3) || !g_nseen ? g_room.id : g_seen[rn((u32)g_nseen)].id;
  for (int i = 0; i < 9; ++i) a[i] = rn(3) ? rn(12) : rn(~0u);
  strcpy((char *)mem + 0x90000, "key");
#define P64(i, v) (a[i] = (u32)(v), a[(i) + 1] = (u32)((v) >> 32))
  if (m == 18 || m == 35) { a[0] = 0x90100; P64(1, l); } else P64(0, l);
  if (m == 19) a[2] = 0x90000; if (m == 24) { P64(2, an_id()); a[4] = 0x90000; } if (m == 22) { a[3] = 0x91000; a[4] = 256; a[5] = 0x92000; a[6] = 256; }
  match(s, m); g_ev_r = g_ev_w; if (rn(2)) { a[0] = 0x93000; a[1] = 1400; a[2] = 0x94000; a[3] = 0x94010; net(s, 2); }
}
int main(int n, char **v) {
  int secs = n > 1 ? atoi(v[1]) : 20; R = n > 2 ? (unsigned)atoi(v[2]) : 1; static u8 b[70000], o[70000]; static CpuState c; unsigned long k = 0, in = 0; u64 t0 = now_ms();
  strcpy(g_dir, "/tmp"); g_me = 0x0110000100001234ull; g_fd = open("/dev/null", O_RDWR); ids[0] = g_me; for (int i = 1; i < 6; ++i) ids[i] = 0x0110000100002000ull + (u64)i;
  while (now_ms() - t0 < (u64)secs * 1000u) {
    int host = rn(2); sec_session peer[3]; sec_pair p; struct sockaddr_in from[3]; int np = 0;
    c.ESP = 0x80000u; u32 *a = (u32 *)(void *)(mem + c.ESP + 4); leave(); shut_all(); g_nseen = 0; memset(g_seen, 0, 0); g_q ? (void)(g_qr = g_qw) : (void)0; g_ar = g_aw;
    if (host) {
      a[0] = 2; a[1] = 4; match(&c, 13);
      for (np = 0; np < 3; ++np) {                         /* three get in as they should */
        sec_make_pair(&p); from[np] = addr(); u8 at6[6], ck[16]; memcpy(at6, &from[np].sin_addr, 4); memcpy(at6 + 4, &from[np].sin_port, 2); sec_cookie(ck, g_cookies, at6, 6, p.pub);
        memset(b, 0, 200); buf w; start(&w, b, sizeof b, M_KNOCK); put64(&w, g_room.id); put(&w, p.pub, 32); put(&w, ck, 16); buf r = {b, 0, SEC_HELLO, 0}; got(&r, &from[np]); sec_session_make(&peer[np], &p, g_pair.pub, g_room.id, 0);
        start(&w, b, sizeof b, M_JOIN); put64(&w, g_room.id); put64(&w, ids[1 + np]); puts_(&w, "friend"); put(&w, g_proof, PROOF); size_t m = sec_seal(&peer[np], b, b + 4, w.n - 4, o, sizeof o); o[4] = M_SEALED; m = (--peer[np].sent, sec_seal(&peer[np], o, b + 4, w.n - 4, o + 35000, 35000)); buf q = {o + 35000, 0, m, 0}; got(&q, &from[np]);
      }
      if (g_room.n != 4) { printf("three good ones did not get in: %d\n", g_room.n); return 1; }
    } else {                                               /* in the room of somebody who is no friend */
      sec_pair h; sec_make_pair(&h); sec_make_pair(&g_guest); u64 lob = 0x0184000000000000ull | 5; g_join.call = 1; g_join.lobby = lob; g_join.t0 = now_ms(); from[0] = addr(); np = 1; sec_session_make(&peer[0], &h, g_guest.pub, lob, 1); sec_session_make(&g_link[1].s, &g_guest, h.pub, lob, 0); g_link[1].at = from[0];
    }
    for (int i = 0; i < 400; ++i, ++k) {
      buf w; int who_ = (int)rn((u32)np); static const u8 head[5] = {'T', 'D', 'N', '2', M_SEALED};
      if (rn(4)) { inner(&w, b, 40000); size_t m = sec_seal(&peer[who_], head, b + 4, w.n - 4, o, sizeof o); buf r = {o, 0, m, 0}; ++in; got(&r, &from[who_]); }
      else { static const u8 T[] = {M_ASK, M_ROOM, M_KNOCK, M_COOKIE, M_OPEN, M_SEALED, M_JOIN, M_DATA, 77}; start(&w, b, 2000, T[rn(sizeof T)]); if (b[4] == M_ROOM) { put(&w, g_nonce, 8); rnds(&w, 32); u8 *tt = o; buf x; inner(&x, tt, 1000); put(&w, tt + 5, x.n - 5); } else rnds(&w, rn(300)); if (b[4] == M_ASK && rn(2)) w.n = ASK_SIZE; struct sockaddr_in f = addr(); buf r = {b, 0, w.n, 0}; got(&r, &f); }
      if (!rn(3)) game();
      if (g_room.n < 0 || g_room.n > PLAYERS || g_nseen > ROOMS) { printf("impossible room\n"); return 1; }
      if (host && !who(&g_room, g_me)) { printf("the one who keeps the room was put out\n"); return 1; }
    }
    for (int i = 0; i < g_nseen; ++i) clear_room(&g_seen[i]);
    g_nseen = 0; memset(&g_join, 0, sizeof g_join);
  }
  leave(); printf("%lu messages, %lu of them from inside: nothing broken\n", k, in); return 0;
}
