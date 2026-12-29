/* TboiDroid Duo, Copyright (C) 2026 espi0207 <https://github.com/espi0207/tboidroid-duo>
 * SPDX-License-Identifier: GPL-3.0-only */
/* Playing together with another version of the app: who is told, and who still comes in as always. */
#include "../duo_net.c"
#include <stdarg.h>
static u8 mem[1 << 20]; static u32 at = 0x1000;
void isaac_log(const char *f, ...) { (void)f; }
uint32_t isaac_guest_alloc(uint32_t n) { u32 a = at; at += (n + 15u) & ~15u; return at < sizeof mem ? a : 0; }
void isaac_guest_call(u32 va, CpuState *restrict cpu) { (void)va; (void)cpu; }
uint8_t *recomp_mem_base = mem;
static int bad; static void ok(int c, const char *what) { printf("%s  %s\n", c ? "good" : "BAD", what); bad |= !c; }
static int peer; static struct sockaddr_in there;
static u8 in[2048]; static ssize_t heard(void) { return recv(peer, in, sizeof in, MSG_DONTWAIT); }
static void quiet(void) { while (heard() > 0) { } }
static char st[512], *f[12]; static void status(void) { duo_net_status(st, sizeof st); int n = 0; memset(f, 0, sizeof f); for (char *p = st; p && n < 12;) { f[n++] = p; if ((p = strchr(p, '\t'))) *p++ = 0; } }
static CpuState c; static u32 *a;
static void from_them(buf *w) { buf r = {w->b, 0, w->n, 0}; got(&r, &there); }
/** Somebody asks for rooms, with the number v; 0: as the PC and the versions before 0.3.5, with nothing there. */
static void asks(u32 v) { static u8 b[ASK_SIZE]; memset(b, 0, sizeof b); buf w; start(&w, b, sizeof b, M_ASK); put(&w, "12345678", 8); if (v) { put32(&w, SAYS); put32(&w, v); } w.n = ASK_SIZE; from_them(&w); }
/** What came back: 1 a room, with the number it says in *v; 2 the word that an old version understands. */
static int answer(u32 *v) { ssize_t n = heard(); if (n < 5) return 0; if (!memcmp(in, "TDN9", 4)) return 2; if (in[4] != M_ROOM) return -1; buf r = {in, 5 + 8 + SEC_KEY, (size_t)n, 0}; room o; if (!take_room(&r, &o)) return -1; clear_room(&o); *v = number_in(&r); return 1; }
/** A room of theirs answers. */
static void room_says(u32 v, u64 id, const char *name) {
  static u8 b[ASK_SIZE]; buf w; room r; memset(&r, 0, sizeof r); r.id = id; r.owner = 0x0110000100005555ull; r.version = 1; r.type = 2; r.max = 4; r.joinable = 1; r.n = 1; r.p[0].id = r.owner; snprintf(r.p[0].name, sizeof r.p[0].name, "%s", name);
  u8 k[SEC_KEY] = {7}; start(&w, b, sizeof b, M_ROOM); put(&w, g_nonce, 8); put(&w, k, SEC_KEY); put_room(&w, &r); if (v) { put32(&w, SAYS); put32(&w, v); } from_them(&w);
}
static void looks(void) { memset(&g_newer, 0, sizeof g_newer); memset(&g_older, 0, sizeof g_older); g_nseen = 0; g_find.max = ROOMS; g_find.call = 1; g_find.t0 = g_find_t = now_ms(); g_word_t = 0; quiet(); }
int main(void) {
  strcpy(g_dir, "/tmp"); snprintf(g_name, sizeof g_name, "Me"); g_me = 0x0110000100001234ull; memcpy(g_nonce, "abcdefgh", 8);
  peer = socket(AF_INET, SOCK_DGRAM, 0); there.sin_family = AF_INET; there.sin_addr.s_addr = htonl(0x7f000001u); bind(peer, (void *)&there, sizeof there); socklen_t l = sizeof there; getsockname(peer, (void *)&there, &l);
  duo_net_version(9); c.ESP = 0x80000u; a = (u32 *)(void *)(mem + c.ESP + 4); u32 v = 0; int k, words = 0, cards = 0;

  /* who keeps the room */
  a[0] = 2; a[1] = 4; match(&c, 13); quiet();
  asks(9); k = answer(&v); status(); ok(k == 1 && v == 9 && !answer(&v), "the same number: the room, with ours, and nothing else"); ok(!strcmp(f[8], "0") && !strcmp(f[9], "0"), "and no notice");
  asks(0); while ((k = answer(&v))) { cards += k == 1; words += k == 2; } ok(cards == 1 && words == 1, "no number (the PC, 0.3.4): the room as always, and the word that the old app understands");
  cards = words = 0; for (int i = 0; i < 40; ++i) asks(0); while ((k = answer(&v))) { cards += k == 1; words += k == 2; } ok(cards == 40 && words == 0, "asking again and again: the room each time, and the word not again");
  status(); ok(!strcmp(f[8], "0") && !strcmp(f[9], "0"), "and here no notice about them"); ok(!strcmp(f[7], "0"), "nor the one of another version next door");
  asks(10); status(); ok(!strcmp(f[8], "1") && !strcmp(f[9], "0"), "a newer one asks: there is a newer version"); memset(&g_newer, 0, sizeof g_newer);
  asks(8); status(); ok(!strcmp(f[8], "0") && !strcmp(f[9], "1") && f[10] && !*f[10], "an older one asks: theirs is older, without a name"); quiet();
  g_word_t = 0; g_room.joinable = 0; asks(0); ok(!answer(&v), "with the run going there is no answer and no word: nothing is said in the middle of it"); leave();

  /* who looks for one */
  looks(); room_says(9, 0x0184000000000001ull, "Ana"); status(); ok(g_nseen == 1 && !strcmp(f[8], "0") && !strcmp(f[9], "0") && heard() < 0, "a room with the same number is seen, and nothing is said");
  looks(); room_says(0, 0x0184000000000002ull, "PC"); status(); ok(g_nseen == 1 && !strcmp(f[8], "0") && !strcmp(f[9], "0"), "one without a number (the PC) is seen as always"); ok(answer(&v) == 2 && !answer(&v), "and gets the word, once");
  looks(); room_says(10, 0x0184000000000003ull, "Ana"); status(); ok(!g_nseen && !strcmp(f[8], "1"), "a newer one is not seen, and we are told to update");
  looks(); room_says(8, 0x0184000000000004ull, "Ana\tB"); status(); ok(!g_nseen && !strcmp(f[9], "1") && !strcmp(f[10], "Ana?B"), "an older one is not seen, and we are told whose it is");
  looks(); ask_rooms(); ok(1, "asking does not break"); buf w; static u8 b[ASK_SIZE]; memset(b, 0, sizeof b); start(&w, b, sizeof b, M_ASK); put(&w, g_nonce, 8); say_number(&w); ok(w.n < ASK_SIZE, "the number fits in the question");

  /* the word itself, heard by one of these */
  looks(); g_other_t = 0; another((const u8 *)"TDN9\1", 5, &there); status(); ok(!strcmp(f[7], "0") && !strcmp(f[8], "0"), "the word is not for us: heard here, it says nothing");
  another((const u8 *)"TDN4\1", 5, &there); status(); ok(!strcmp(f[7], "1"), "another way of talking still is");

  /* the PC's: without a number of its own */
  duo_net_version(0); looks(); room_says(10, 0x0184000000000005ull, "Ana"); status(); ok(g_nseen == 1 && !strcmp(f[8], "0") && heard() < 0, "without a number of our own, everything as always");
  return bad;
}
