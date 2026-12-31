/* TboiDroid Duo, Copyright (C) 2026 espi0207 <https://github.com/espi0207/tboidroid-duo>
 * SPDX-License-Identifier: GPL-3.0-only */
/* TboiDroid Duo: playing together without Steam.
 *
 * The game's online mode asks Steam for four things: rooms ("lobbies"), packets to another player, who the player is, and
 * names. Here the port answers instead, and the game's own Online menu works between devices on the same network, or with
 * one it is told the address of. Steam and its servers are not involved, and its players are not reachable.
 *
 * Steam's side, for the game: objects with a table of methods (the public Steamworks SDK's order: ISteamMatchmaking 009,
 * ISteamNetworking 006, ISteamUser 023, ISteamFriends 017), whose entries are addresses of no code, caught by
 * isaac_android_gap_call; and its callbacks, given in SteamAPI_RunCallbacks.
 *
 * Our side: UDP. Who makes the room keeps it (its values, its players and theirs) and tells the others; they repeat what
 * they want until they see it done. The players' packets go through the one who made the room, so nobody else has to be
 * reachable. The game already numbers, repeats and checks its own messages: here they are only carried.
 *
 * Nothing that comes in is believed until it is known who it is from. Only two questions are answered to a stranger, from
 * the same network or sent by the meeting place: "what room do you have" and "I want to come in". Everything else goes
 * inside a session (duo_secure.h), tied to one player, who can only speak for themselves. */
#define _GNU_SOURCE
#ifdef _WIN32
#include "sockets.h"                                       /* pc-link/shim */
#include <ctype.h>
#else
#include <arpa/inet.h>
#include <ctype.h>
#include <errno.h>
#include <fcntl.h>
#include <ifaddrs.h>
#include <net/if.h>
#include <netinet/in.h>
#endif
#include <pthread.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <time.h>
#ifndef LINK_GAME
#include "duo_board.h"
#endif
#ifndef _WIN32
#include <sys/socket.h>
#include <unistd.h>
#endif

#include "isaac_host.h"
#include "duo_net.h"
#ifdef DUO_STEAM
#include "steam/steam_game.h"
#endif
#include "duo_secure.h"

typedef uint64_t u64; typedef uint32_t u32; typedef uint16_t u16; typedef uint8_t u8;
#define LOG(...) isaac_log("[net] " __VA_ARGS__)
void isaac_guest_call(u32 va, CpuState *restrict cpu);
#ifndef ISAAC_MADE_AT                                      /* on Windows the game is not where it was made to be (pc-link/shim) */
#define ISAAC_MADE_AT(a) (a)
#endif

enum { PORT = 28420, PORTS = 4, PLAYERS = 8, VALUES = 48, KEY = 48, VALUE = 256, ROOMS = 24, QUEUE = 1024, PACKET = 1400, STATE = 8192 };
enum { ALIVE_MS = 250, LOST_MS = 15000, JOIN_MS = 8000, SEARCH_MS = 700, QUIET_MS = 2500 };
static const char MAGIC[4] = {'T', 'D', 'N', '2'};
enum { M_ASK = 1, M_ROOM, M_JOIN, M_STATE, M_BYE, M_ALIVE, M_DATA, M_NO, M_HELLO, M_SEALED = 32, M_KNOCK, M_COOKIE, M_OPEN };
enum { ASK_SIZE = 1200, LINKS = 16, PROOF = 16 };

static u64 now_ms(void) { struct timespec t; clock_gettime(CLOCK_MONOTONIC, &t); return (u64)t.tv_sec * 1000u + (u64)t.tv_nsec / 1000000u; }

/* ---- rooms ------------------------------------------------------- */
typedef struct { char k[KEY], v[VALUE]; } value;
typedef struct { value *v; int n; } values;                /* v: room for VALUES of them */
typedef struct { u64 id; char name[40]; values data; int link; u64 seen; u8 proof[PROOF]; } player;         /* link: only for who keeps the room; 0, none */
typedef struct { u64 id, owner; u32 version, type, max, joinable; values data; player p[PLAYERS]; int n; struct sockaddr_in at; u64 seen; u8 pub[SEC_KEY]; } room;

static room g_room;                                        /* the one the player is in; id 0: none */
static room g_seen[ROOMS]; static int g_nseen;             /* the ones that answered */
static u64 g_me; static char g_name[40] = "Isaac", g_dir[512];

static const char *get(const values *d, const char *k) { for (int i = 0; i < d->n; ++i) if (!strcmp(d->v[i].k, k)) return d->v[i].v; return NULL; }
static int set(values *d, const char *k, const char *v) {  /* 1: it changed */
  if (!d->v && !(d->v = calloc(VALUES, sizeof *d->v))) return 0;
  for (int i = 0; i < d->n; ++i) if (!strcmp(d->v[i].k, k)) { if (!strncmp(d->v[i].v, v, VALUE - 1)) return 0; snprintf(d->v[i].v, VALUE, "%s", v); return 1; }
  if (d->n >= VALUES) { LOG("no place for the value '%s'", k); return 0; }
  snprintf(d->v[d->n].k, KEY, "%s", k); snprintf(d->v[d->n++].v, VALUE, "%s", v); return 1;
}
static int unset(values *d, const char *k) { for (int i = 0; i < d->n; ++i) if (!strcmp(d->v[i].k, k)) { d->v[i] = d->v[--d->n]; return 1; } return 0; }
static void clear_room(room *r) { free(r->data.v); for (int i = 0; i < PLAYERS; ++i) free(r->p[i].data.v); memset(r, 0, sizeof *r); }
static player *who(room *r, u64 id) { for (int i = 0; i < r->n; ++i) if (r->p[i].id == id) return &r->p[i]; return NULL; }
static room *room_of(u64 id) { if (id && g_room.id == id) return &g_room; for (int i = 0; i < g_nseen; ++i) if (g_seen[i].id == id) return &g_seen[i]; return NULL; }
static int mine(void) { return g_room.id && g_room.owner == g_me; }

/* the sessions: of who keeps the room, one for each player (1 to LINKS); of who came in, the first one */
typedef struct { sec_session s; struct sockaddr_in at; u64 who, t; u8 pub[SEC_KEY]; } link_;
static link_ g_link[LINKS + 1]; static sec_pair g_pair, g_guest; static u8 g_cookies[SEC_KEY], g_proof[PROOF], g_nonce[8];
static void shut(int l) { if (l > 0 && l <= LINKS) sec_wipe(&g_link[l], sizeof g_link[l]); }
static void shut_all(void) { sec_wipe(g_link, sizeof g_link); sec_wipe(&g_pair, sizeof g_pair); sec_wipe(&g_guest, sizeof g_guest); }

/* ---- bytes ------------------------------------------------------- */
typedef struct { u8 *b; size_t n, cap; int bad; } buf;
static void put(buf *w, const void *p, size_t n) { if (w->n + n > w->cap) { w->bad = 1; return; } memcpy(w->b + w->n, p, n); w->n += n; }
static void put8(buf *w, u8 v) { put(w, &v, 1); }
static void put32(buf *w, u32 v) { put(w, &v, 4); }
static void put64(buf *w, u64 v) { put(w, &v, 8); }
static void puts_(buf *w, const char *s) { size_t n = strlen(s); if (n > 255) n = 255; put8(w, (u8)n); put(w, s, n); }
static void take(buf *r, void *p, size_t n) { if (r->bad || r->n + n > r->cap) { r->bad = 1; memset(p, 0, n); return; } memcpy(p, r->b + r->n, n); r->n += n; }
static u8 take8(buf *r) { u8 v; take(r, &v, 1); return v; }
static u32 take32(buf *r) { u32 v; take(r, &v, 4); return v; }
static u64 take64(buf *r) { u64 v; take(r, &v, 8); return v; }
static void takes(buf *r, char *s, size_t cap) { u8 n = take8(r); char t[256]; take(r, t, n); t[r->bad ? 0 : n] = 0; snprintf(s, cap, "%s", t); }
static void put_values(buf *w, const values *d) { put8(w, (u8)d->n); for (int i = 0; i < d->n; ++i) { puts_(w, d->v[i].k); puts_(w, d->v[i].v); } }
static void take_values(buf *r, values *d) { int n = take8(r); char k[KEY], v[VALUE]; for (int i = 0; i < n && !r->bad; ++i) { takes(r, k, sizeof k); takes(r, v, sizeof v); if (!r->bad) set(d, k, v); } }
/** Somebody's name: what the game's letters have, whoever wrote it. */
static void clean(char *s) { for (; *s; ++s) if ((u8)*s < 32 || (u8)*s > 126) *s = '?'; }
static void start(buf *w, u8 *b, size_t cap, u8 type) { w->b = b; w->n = 0; w->cap = cap; w->bad = 0; put(w, MAGIC, 4); put8(w, type); }

/* ---- the socket -------------------------------------------------- */
static int g_fd = -1; static u16 g_port;
enum { MANY = 256, ROUTES = 8 };
static int g_many[MANY], g_nmany; static struct { struct sockaddr_in to; int fd; u64 t; } g_route[ROUTES];     /* see "friends who are far" */
static int same(const struct sockaddr_in *a, const struct sockaddr_in *b) { return a->sin_addr.s_addr == b->sin_addr.s_addr && a->sin_port == b->sin_port; }
static int net_socket(void) {
  if (g_fd >= 0) return g_fd;
  int fd = socket(AF_INET, SOCK_DGRAM | SOCK_CLOEXEC | SOCK_NONBLOCK, 0), on = 1, big = 1 << 20;
  if (fd < 0) { LOG("no socket: %s", strerror(errno)); return -1; }
  setsockopt(fd, SOL_SOCKET, SO_BROADCAST, &on, sizeof on);
  setsockopt(fd, SOL_SOCKET, SO_RCVBUF, &big, sizeof big); setsockopt(fd, SOL_SOCKET, SO_SNDBUF, &big, sizeof big);
  int tos = 0xb8; setsockopt(fd, IPPROTO_IP, IP_TOS, &tos, sizeof tos);                      /* the network's fast lane */
  struct sockaddr_in a = {.sin_family = AF_INET};
  for (int i = 0; i <= PORTS; ++i) {                       /* the last try: any port, still good to go and join somebody */
    a.sin_port = i < PORTS ? htons((u16)(PORT + i)) : 0;
    if (!bind(fd, (struct sockaddr *)&a, sizeof a)) { socklen_t n = sizeof a; getsockname(fd, (struct sockaddr *)&a, &n); g_port = ntohs(a.sin_port); g_fd = fd; LOG("listening on port %u", g_port); return fd; }
  }
  LOG("no port: %s", strerror(errno)); close(fd); return -1;
}
static int fd_to(const struct sockaddr_in *to) { for (int k = 0; k < ROUTES; ++k) if (g_route[k].fd && same(&g_route[k].to, to)) return g_route[k].fd; return g_fd; }
#ifdef DUO_NET_TEST                                        /* laptop only: a bad network, DUO_NET_BAD="ms jitter lost%" */
static struct late { struct late *next; u64 at; struct sockaddr_in to; size_t n; u8 b[]; } *g_late;
static void bad_send(const buf *w, const struct sockaddr_in *to) {
  static int ms = -1, jit, lost; if (ms < 0) { ms = 0; const char *e = getenv("DUO_NET_BAD"); if (e) sscanf(e, "%d %d %d", &ms, &jit, &lost);; LOG("bad network: %d ms, up to %d more, %d%% lost", ms, jit, lost); }
  if (rand() % 100 < lost) return;
  struct late *l = malloc(sizeof *l + w->n), **p = &g_late; l->at = now_ms() + (u64)ms + (jit ? (u64)(rand() % jit) : 0); l->to = *to; l->n = w->n; memcpy(l->b, w->b, w->n);
  while (*p && (*p)->at <= l->at) p = &(*p)->next;
  l->next = *p; *p = l;
}
static void bad_flush(void) { u64 t = now_ms(); while (g_late && g_late->at <= t) { struct late *l = g_late; g_late = l->next; sendto(fd_to(&l->to), l->b, l->n, MSG_NOSIGNAL, (struct sockaddr *)&l->to, sizeof l->to); free(l); } }
#endif
static void send_to(const buf *w, const struct sockaddr_in *to) {
  if (w->bad) { LOG("a message was too long (type %u)", w->b[4]); return; }
#ifdef DUO_NET_TEST
  if (net_socket() >= 0 && to->sin_port) { bad_send(w, to); return; }
#endif
  if (net_socket() >= 0 && to->sin_port) sendto(fd_to(to), w->b, w->n, MSG_NOSIGNAL, (const struct sockaddr *)to, sizeof *to);
}
/** To everyone near: each network's broadcast, and this device itself (two games in it, for testing). */
static void send_near(const buf *w) {
#ifdef DUO_NET_TEST
  if (getenv("DUO_NET_ONLY_FAR")) return;
#endif
  struct sockaddr_in a = {.sin_family = AF_INET}; struct ifaddrs *l = NULL;
  for (int i = 0; i < PORTS; ++i) {
    a.sin_port = htons((u16)(PORT + i));
    if (a.sin_port != htons(g_port)) { a.sin_addr.s_addr = htonl(INADDR_LOOPBACK); send_to(w, &a); }
    a.sin_addr.s_addr = htonl(INADDR_BROADCAST); send_to(w, &a);
  }
  if (getifaddrs(&l)) return;
  for (struct ifaddrs *i = l; i; i = i->ifa_next) {
    if (!i->ifa_addr || i->ifa_addr->sa_family != AF_INET || !(i->ifa_flags & IFF_BROADCAST) || !i->ifa_broadaddr) continue;
    a.sin_addr = ((struct sockaddr_in *)i->ifa_broadaddr)->sin_addr;
    for (int k = 0; k < PORTS; ++k) { a.sin_port = htons((u16)(PORT + k)); send_to(w, &a); }
  }
  freeifaddrs(l);
}

/* ---- friends who are far ------------------------------------------ */
/* The app (Together.java) finds out where they are; it speaks from a thread of its own, so what it leaves is kept under a lock.
 * Home routers only let in what answers something that went out: so both sides send to each other at once.
 *
 * That needs a router that keeps one door for everybody. Phone networks, and some others, open another door for each address
 * that is spoken to ("hard", a * after the address): which one, only the other side will see, and it is not let in before it
 * knocks there. With one hard side it can still be found, because doors are only 64 thousand: the hard one knocks from many
 * sockets, so that it has many doors open towards the other, and the other tries doors until it hits one (256 open and
 * 1000 tries: 98 %). From there on that socket is the one for that address. Two hard sides cannot. */
#define LOCKED(x) do { pthread_mutex_lock(&g_far_lock); x; pthread_mutex_unlock(&g_far_lock); } while (0)
enum { FAR = 8, TRIES = 4000, FRESH_MS = 20000 };
typedef struct { struct sockaddr_in at; int hard, has; u8 pub[SEC_KEY]; } place;          /* has: the meeting place gave the room's key */
static pthread_mutex_t g_far_lock = PTHREAD_MUTEX_INITIALIZER;
static place g_far[FAR], g_punch[FAR]; static struct sockaddr_in g_stun[2], g_out[2]; static int g_nfar, g_npunch, g_nstun; static u64 g_punch_t, g_find_t, g_stun_t;
static struct { struct sockaddr_in at; u64 t; } g_found[FAR];          /* doors of hard ones, found: only the game's thread */
static u64 g_trying;                                                   /* the last time somebody was still being tried */
static int places(const char *s, place *o, int max) {
  int n = 0; char ip[32]; unsigned port; int used;
  while (n < max && sscanf(s, " %31[0-9.]:%u%n", ip, &port, &used) == 2) { s += used; o[n].hard = *s == '*'; s += o[n].hard; o[n].has = 0;
    if (*s == '#') { int k = 0; unsigned v; while (k < SEC_KEY && isxdigit((u8)s[1 + 2 * k]) && isxdigit((u8)s[2 + 2 * k]) && sscanf(s + 1 + 2 * k, "%2x", &v) == 1) o[n].pub[k++] = (u8)v; o[n].has = k == SEC_KEY; s += 1 + 2 * k; }
    o[n].at = (struct sockaddr_in){.sin_family = AF_INET, .sin_port = htons((u16)port)}; if (port && port < 65536u && inet_pton(AF_INET, ip, &o[n].at.sin_addr) == 1) ++n; }
  return n;
}
void duo_net_stun(const char *s) { place p[2]; int n = places(s, p, 2); LOCKED(for (int i = 0; i < n; ++i) g_stun[i] = p[i].at; if (n != g_nstun) { g_stun_t = now_ms(); memset(g_out, 0, sizeof g_out); } g_nstun = n); }
void duo_net_far(const char *s) { LOCKED(g_nfar = places(s, g_far, FAR)); }
void duo_net_punch(const char *s) { LOCKED(g_npunch = places(s, g_punch, FAR); g_punch_t = now_ms()); }

static u64 rnd32(void);
static int near_socket(void) {
  int fd = socket(AF_INET, SOCK_DGRAM | SOCK_CLOEXEC | SOCK_NONBLOCK, 0), tos = 0xb8; if (fd < 0) return -1;
  struct sockaddr_in a = {.sin_family = AF_INET}; setsockopt(fd, IPPROTO_IP, IP_TOS, &tos, sizeof tos);
  if (bind(fd, (struct sockaddr *)&a, sizeof a)) { close(fd); return -1; }
  return fd;
}
static void many_close(void) { for (int i = 0; i < MANY; ++i) if (g_many[i] > 0) { close(g_many[i]); g_many[i] = 0; } g_nmany = 0; }
static void many_open(void) { int had = g_nmany; if (had == MANY) return; for (int i = 0; i < MANY; ++i) if (g_many[i] <= 0) { g_many[i] = near_socket(); g_nmany += g_many[i] > 0; } if (!had) LOG("this network is a hard one: %d doors", g_nmany); }
/** Socket i of the many got something from an address that was knocked at: it is the one for it. */
static void many_hit(int i, const struct sockaddr_in *from) {
  int k = 0; while (k < ROUTES && g_route[k].fd && !same(&g_route[k].to, from)) ++k;
  if (k == ROUTES) return;
  if (g_route[k].fd) { g_route[k].t = now_ms(); return; }
  g_route[k].to = *from; g_route[k].fd = g_many[i]; g_route[k].t = now_ms(); g_many[i] = 0; --g_nmany; LOG("a door found, from the hard side");
}
static void found(const struct sockaddr_in *from) {        /* something came from there: is it one of the hard ones'? */
  int hard = 0, old = -1; u64 t = now_ms();
  for (int i = 0; i < FAR; ++i) { if (g_found[i].t && same(&g_found[i].at, from)) { g_found[i].t = t; return; } if (old < 0 || g_found[i].t < g_found[old].t) old = i; }
  LOCKED(for (int i = 0; i < g_nfar; ++i) hard |= g_far[i].hard && g_far[i].at.sin_addr.s_addr == from->sin_addr.s_addr; for (int i = 0; i < g_npunch; ++i) hard |= g_punch[i].hard && g_punch[i].at.sin_addr.s_addr == from->sin_addr.s_addr);
  if (hard) { g_found[old].at = *from; g_found[old].t = t; LOG("a door found, from the easy side"); }
}
/** To a far one: at its address, or at the doors found if it is a hard one. How many. */
static int send_place(const buf *w, const place *p) {
  if (!p->hard) { send_to(w, &p->at); return 1; }
  int n = 0; for (int i = 0; i < FAR; ++i) if (g_found[i].t && now_ms() - g_found[i].t < FRESH_MS && g_found[i].at.sin_addr.s_addr == p->at.sin_addr.s_addr) { send_to(w, &g_found[i].at); ++n; }
  return n;
}
static void send_far(const buf *w) { place a[FAR]; int n; LOCKED(n = g_nfar; memcpy(a, g_far, sizeof a)); for (int i = 0; i < n; ++i) send_place(w, &a[i]); }
static void far_poll(u64 t) {
  static u64 stun, hello, knock, used; static unsigned turn; static struct { struct sockaddr_in at; int n; u64 t; } tried[FAR];
  struct sockaddr_in s[2]; place a[FAR]; int n, known, hard; u64 since;
  LOCKED(n = g_nstun; memcpy(s, g_stun, sizeof s); known = g_out[0].sin_port && (g_nstun < 2 || g_out[1].sin_port); hard = known && g_nstun > 1 && !same(&g_out[0], &g_out[1]));
  if (n && t - stun >= (known ? 12000u : 700u)) {         /* a STUN binding request, which also keeps the router's door open */
    u8 b[20] = {0, 1, 0, 0, 0x21, 0x12, 0xa4, 0x42, 'T', 'D', 'N', '1', 0, 0, 0, 0, 0, 0, 0, 0}; stun = t;
    if (net_socket() >= 0) for (int i = 0; i < n; ++i) { b[19] = (u8)i; sendto(g_fd, b, sizeof b, MSG_NOSIGNAL, (struct sockaddr *)&s[i], sizeof s[i]); }
  }
  for (int k = 0; k < ROUTES; ++k) if (g_route[k].fd && t - g_route[k].t > FRESH_MS) { close(g_route[k].fd); memset(&g_route[k], 0, sizeof g_route[k]); }
  LOCKED(n = g_npunch; memcpy(a, g_punch, sizeof a); since = t - g_punch_t);
  if (!n || since >= 10000u) { LOCKED(n = g_nfar; memcpy(a, g_far, sizeof a)); since = g_find_t ? t - g_find_t : 60000u; if (since < 60000u && !g_room.id) since = 0; }     /* who looks for a room knocks too */
  if (since >= 10000u) n = 0;
  if (g_nmany && t - used > 15000u) many_close();
  if (!n) return;
  u8 b[8]; buf w; start(&w, b, sizeof b, M_HELLO);
  if (t - hello >= 150u) { hello = t; for (int i = 0; i < n; ++i) send_place(&w, &a[i]); }
  if (t - knock < 15u) return;
  knock = t;
  for (int i = 0; i < n; ++i) {
    place *p = &a[i]; if (p->hard == hard) continue;       /* two easy ones need none of this, and two hard ones cannot */
    if (hard) {
      int k = 0; while (k < ROUTES && !(g_route[k].fd && same(&g_route[k].to, &p->at))) ++k;
      if (k < ROUTES) continue;
      many_open(); used = g_trying = t;
      for (int c = 0; c < 4; ++c) { int f = g_many[turn++ % MANY]; if (f > 0) sendto(f, w.b, w.n, MSG_NOSIGNAL, (struct sockaddr *)&p->at, sizeof p->at); }
    } else {
      int k = 0, o = 0; while (k < FAR && !(g_found[k].t && t - g_found[k].t < FRESH_MS && g_found[k].at.sin_addr.s_addr == p->at.sin_addr.s_addr)) ++k;
      if (k < FAR) continue;
      for (k = 0; k < FAR && !same(&tried[k].at, &p->at); ++k) if (tried[k].t < tried[o].t) o = k;
      if (k == FAR) { k = o; tried[k].at = p->at; tried[k].n = 0; tried[k].t = t; }
      if (tried[k].n >= TRIES) { if (t - tried[k].t < 30000u) continue; tried[k].n = 0; tried[k].t = t; }
      g_trying = t;
      for (int c = 0; c < 6; ++c, ++tried[k].n) {          /* first around the one that is known (some give them in a row), then anywhere */
        int port = tried[k].n < 24 ? ntohs(p->at.sin_port) + tried[k].n - 12 : 1024 + (int)(rnd32() % 64512u); if (port < 1024 || port > 65535) continue;
        struct sockaddr_in q = p->at; q.sin_port = htons((u16)port); send_to(&w, &q);
      }
    }
  }
}
static int stun_answer(const u8 *b, size_t n) {
  if (n < 20 || b[0] != 1 || b[1] != 1 || memcmp(b + 4, "\x21\x12\xa4\x42TDN1", 8) || b[19] > 1) return 0;
  for (size_t p = 20; p + 4 <= n;) {
    u32 type = (u32)b[p] << 8 | b[p + 1], len = (u32)b[p + 2] << 8 | b[p + 3]; if (p + 4 + len > n) break;
    if (type == 0x20 && len >= 8 && b[p + 5] == 1) {      /* our address, XORed with the cookie */
      struct sockaddr_in o = {.sin_family = AF_INET}; u8 *q = (u8 *)&o.sin_port, *i = (u8 *)&o.sin_addr; q[0] = b[p + 6] ^ 0x21; q[1] = b[p + 7] ^ 0x12; for (int k = 0; k < 4; ++k) i[k] = b[p + 8 + k] ^ b[4 + k];
      LOCKED(if (!same(&g_out[b[19]], &o)) LOG("our address outside is known (%u)", b[19]);       /* not which: logs are shared */ g_out[b[19]] = o);
    }
    p += 4u + ((len + 3u) & ~3u);
  }
  return 1;
}

/* ---- who may knock ------------------------------------------------ */
/** On one of this device's own networks. */
static int near(const struct sockaddr_in *a) {
  static struct { u32 net, mask; } n[16]; static int k; static u64 t; u32 ip = a->sin_addr.s_addr;
  if ((ntohl(ip) >> 24) == 127) return 1;
  if (!t || now_ms() - t > 3000u) {
    struct ifaddrs *l = NULL; t = now_ms(); k = 0;
    if (!getifaddrs(&l)) { for (struct ifaddrs *i = l; i && k < 16; i = i->ifa_next) if (i->ifa_addr && i->ifa_netmask && i->ifa_addr->sa_family == AF_INET && (i->ifa_flags & IFF_BROADCAST)) { n[k].mask = ((struct sockaddr_in *)i->ifa_netmask)->sin_addr.s_addr; n[k].net = ((struct sockaddr_in *)i->ifa_addr)->sin_addr.s_addr & n[k].mask; ++k; } freeifaddrs(l); }
  }
  for (int i = 0; i < k; ++i) if (n[i].mask && (ip & n[i].mask) == n[i].net) return 1;
  return 0;
}
/** One the meeting place has told about: 1, and 2 if it also gave a key that is this one. */
static int told(const struct sockaddr_in *a, const u8 *pub) {
  int k = 0;
  LOCKED(for (int i = 0; i < g_npunch; ++i) if (g_punch[i].at.sin_addr.s_addr == a->sin_addr.s_addr) k |= 1;
         for (int i = 0; i < g_nfar; ++i) if (g_far[i].at.sin_addr.s_addr == a->sin_addr.s_addr) k |= pub && g_far[i].has && sec_same(pub, g_far[i].pub, SEC_KEY) ? 3 : 1);
  return k == 3 ? 2 : k;
}
#ifndef STRANGERS
#define STRANGERS 200
#endif
/** Strangers get so many answers a second between all of them. */
static int spare(void) { static u64 t; static int n; u64 now = now_ms(); if (now - t >= 1000u) { t = now; n = 0; } return n++ < STRANGERS; }

/* ---- what is told to the game ------------------------------------ */
typedef struct { int id; u64 call; u8 data[32]; int n; } event;
static event g_ev[64]; static unsigned g_ev_r, g_ev_w;
static u64 g_calls;
static void tell(int id, u64 call, const void *p, int n) {
  if (g_ev_w - g_ev_r >= 64u) { LOG("too many notices"); return; }
  event *e = &g_ev[g_ev_w++ % 64u]; e->id = id; e->call = call; e->n = n; memset(e->data, 0, sizeof e->data); memcpy(e->data, p, (size_t)n);
}
static void tell_data(u64 lobby, u64 of) { struct { u64 l, m; u32 ok, pad; } e = {lobby, of, 1, 0}; tell(505, 0, &e, 24); }
static void tell_player(u64 id, u32 what) { struct { u64 l, who, by; u32 what, pad; } e = {g_room.id, id, id, what, 0}; tell(506, 0, &e, 32); }   /* 1 in, 2 out, 4 lost */
static void tell_enter(u64 call, u64 lobby, u32 how) { struct { u64 l; u32 perm; u32 locked; u32 how, pad; } e = {lobby, 0, 0, how, 0}; tell(504, call, &e, 24); }   /* 1 ok, 2 gone, 4 full, 5 error */

/* ---- inside a session --------------------------------------------- */
static size_t seal(int l, const buf *w, u8 *out, size_t cap) {
  static const u8 head[5] = {'T', 'D', 'N', '2', M_SEALED};
  if (w->bad || l < 1 || l > LINKS || !g_link[l].s.open) return 0;
  return sec_seal(&g_link[l].s, head, w->b + 4, w->n - 4, out, cap);
}
static void send_link(const buf *w, int l) { static u8 o[STATE + 64]; size_t n = seal(l, w, o, sizeof o); if (n) { buf c = {o, n, n, 0}; send_to(&c, &g_link[l].at); } }

/* ---- packets for the game ---------------------------------------- */
/* The game sends its packets once and asks again when one is missing, which costs a whole trip. Each goes twice, a moment
 * apart (bad networks lose them in bunches); the game already throws away what it has. */
static struct { u64 at; struct sockaddr_in to; u32 n; u8 b[PACKET + SEC_OVER]; } *g_again; static unsigned g_ar, g_aw;
static void send_twice(const buf *in, int l) {                /* the same bytes: the second one, if the first got there, is a repeated number and is thrown away */
  u8 o[PACKET + SEC_OVER]; size_t k = seal(l, in, o, sizeof o); if (!k) return;
  buf c = {o, k, k, 0}, *w = &c; const struct sockaddr_in *to = &g_link[l].at;
  send_to(w, to);
  if ( (!g_again && !(g_again = malloc(QUEUE * sizeof *g_again))) || g_aw - g_ar >= QUEUE) return;
  unsigned i = g_aw++ % QUEUE; g_again[i].at = now_ms() + 12u; g_again[i].to = *to; g_again[i].n = (u32)w->n; memcpy(g_again[i].b, w->b, w->n);
}
static void send_again(void) { u64 t = now_ms(); while (g_ar != g_aw && g_again[g_ar % QUEUE].at <= t) { unsigned i = g_ar++ % QUEUE; buf w = {g_again[i].b, g_again[i].n, g_again[i].n, 0}; send_to(&w, &g_again[i].to); } }
static struct { u64 from; u32 n; u8 chan, b[PACKET]; } *g_q; static unsigned g_qr, g_qw; static u32 g_lost;
static void arrived(u64 from, u8 chan, const u8 *p, u32 n) {
  if (!g_q && !(g_q = malloc(QUEUE * sizeof *g_q))) return;
  if (n > PACKET || g_qw - g_qr >= QUEUE) { ++g_lost; return; }
  unsigned i = g_qw++ % QUEUE; g_q[i].from = from; g_q[i].n = n; g_q[i].chan = chan; memcpy(g_q[i].b, p, n);
}

/* ---- keeping the room -------------------------------------------- */
static void put_room(buf *w, const room *r) {
  put64(w, r->id); put64(w, r->owner); put32(w, r->version); put8(w, (u8)r->type); put8(w, (u8)r->max); put8(w, (u8)r->joinable); put_values(w, &r->data);
  put8(w, (u8)r->n); for (int i = 0; i < r->n; ++i) { put64(w, r->p[i].id); puts_(w, r->p[i].name); put_values(w, &r->p[i].data); }
}
static int take_room(buf *r, room *o) {
  memset(o, 0, sizeof *o); o->id = take64(r); o->owner = take64(r); o->version = take32(r); o->type = take8(r); o->max = take8(r); o->joinable = take8(r); take_values(r, &o->data);
  o->n = take8(r); if (o->n > PLAYERS) { r->bad = 1; o->n = 0; }
  for (int i = 0; i < o->n && !r->bad; ++i) { o->p[i].id = take64(r); takes(r, o->p[i].name, sizeof o->p[i].name); take_values(r, &o->p[i].data); }
  int owner = 0; for (int i = 0; i < o->n; ++i) { clean(o->p[i].name); owner |= o->p[i].id == o->owner; for (int k = 0; k < i; ++k) if (o->p[k].id == o->p[i].id) r->bad = 1; }
  if (o->max > PLAYERS) o->max = PLAYERS;
  if (r->bad || o->id >> 48 != 0x0184 || !owner) { clear_room(o); return 0; }
  return 1;
}
static void send_state(int l) { static u8 b[STATE]; buf w; start(&w, b, sizeof b, M_STATE); put_room(&w, &g_room); send_link(&w, l); }
/* Everybody on Android plays with the same version of the app: each one says its number (duo_net_version) after what the versions
 * before 0.3.5 read, and one that is not ours is not played with. Who says none is the PC, whose DLL is still the same, or an app
 * from before: they come in as always. That app does have a notice for when it hears another way of talking next door, so it is
 * sent a word of one ('9', which no version speaks) for it to be seen; the PC only writes it in its log. */
enum { SAYS = 0x56445454, WORD_MS = 5000 };
static u32 g_number; static u64 g_word_t; static struct { u64 t; char name[40]; } g_newer, g_older;
void duo_net_version(uint32_t v) { g_number = v; }
static void say_number(buf *w) { if (g_number && !w->bad && w->n + 8 <= w->cap) { put32(w, SAYS); put32(w, g_number); } }
static u32 number_in(buf *r) { if (r->bad || r->cap - r->n < 8 || take32(r) != SAYS) return 0; return take32(r); }
/** Whether who said the number v has another version, and then it is kept for the notice. */
static int differs(u32 v, const char *name) {
  if (!v || !g_number || v == g_number) return 0;
  static int said; if (said++ < 2) LOG("they have version %u and this is %u: not played with", v, g_number);
  if (v > g_number) g_newer.t = now_ms(); else { g_older.t = now_ms(); snprintf(g_older.name, sizeof g_older.name, "%s", name); }
  return 1;
}
static void a_word(const struct sockaddr_in *to) {
  u64 t = now_ms(); if (!g_number || !near(to) || (g_word_t && t - g_word_t < WORD_MS)) return;
  g_word_t = t; u8 b[5]; buf w; start(&w, b, sizeof b, M_ASK); b[3] = '9'; send_to(&w, to);
}
/** The room, for who looks for one: its values and who is in, and never longer than the question. */
static void send_card(const u8 nonce[8], const struct sockaddr_in *to) {
  u8 b[ASK_SIZE]; buf w; room r = g_room; for (int i = 0; i < r.n; ++i) r.p[i].data.n = 0;
  start(&w, b, sizeof b, M_ROOM); put(&w, nonce, 8); put(&w, g_pair.pub, SEC_KEY); put_room(&w, &r); say_number(&w); send_to(&w, to);
}
static void changed(void) { ++g_room.version; for (int i = 0; i < g_room.n; ++i) if (g_room.p[i].id != g_me) send_state(g_room.p[i].link); }
static void drop(int i, u32 what) { u64 id = g_room.p[i].id; shut(g_room.p[i].link); free(g_room.p[i].data.v); g_room.p[i] = g_room.p[--g_room.n]; memset(&g_room.p[g_room.n], 0, sizeof *g_room.p); LOG("player %llx is out (%u), %d left", (unsigned long long)id, what, g_room.n); tell_player(id, what); }

/* going into a room */
static struct { u64 call, lobby, t0, last; struct sockaddr_in at; u8 pub[SEC_KEY], cookie[SEC_COOKIE]; } g_join;
static void ask_in(void) {
  u8 b[256]; buf w; g_join.last = now_ms();
  if (g_link[1].s.open) { start(&w, b, sizeof b, M_JOIN); put64(&w, g_join.lobby); put64(&w, g_me); puts_(&w, g_name); put(&w, g_proof, PROOF); say_number(&w); send_link(&w, 1); return; }
  memset(b, 0, sizeof b); start(&w, b, sizeof b, M_KNOCK); put64(&w, g_join.lobby); put(&w, g_guest.pub, SEC_KEY); put(&w, g_join.cookie, SEC_COOKIE); w.n = SEC_HELLO; send_to(&w, &g_join.at);
}
static void join_over(u32 how) { u64 c = g_join.call, l = g_join.lobby; memset(&g_join, 0, sizeof g_join); if (how != 1) { shut_all(); } tell_enter(c, l, how); }

/* the state of the room the player is in, from who keeps it */
static void follow(room *n) {
  u64 t = now_ms();
  if (g_join.call && n->id == g_join.lobby && who(n, g_me)) {
    clear_room(&g_room); g_room = *n; g_room.seen = t;
    LOG("in room %llx with %d players", (unsigned long long)n->id, n->n); join_over(1); return;
  }
  if (n->id != g_room.id || mine()) { clear_room(n); return; }
  g_room.seen = t;
  if ((int32_t)(n->version - g_room.version) <= 0) { clear_room(n); return; }
  if (!who(n, g_me)) {                                     /* put out */
    LOG("out of the room"); tell_player(g_me, 8); clear_room(n); clear_room(&g_room); shut_all(); return;
  }
  room old = g_room; g_room = *n; g_room.seen = t;
  for (int i = 0; i < old.n; ++i) if (!who(&g_room, old.p[i].id)) tell_player(old.p[i].id, 2);
  for (int i = 0; i < g_room.n; ++i) {
    player *p = &g_room.p[i], *o = who(&old, p->id); int diff = 0;
    if (!o) { tell_player(p->id, 1); continue; }
    if (p->id == g_me) { values v = p->data; p->data = o->data; o->data = v; continue; }      /* mine are mine */
    for (int k = 0; k < p->data.n; ++k) { const char *v = get(&o->data, p->data.v[k].k); diff |= !v || strcmp(v, p->data.v[k].v); }
    if (diff) tell_data(g_room.id, p->id);
  }
  int diff = old.data.n != g_room.data.n;
  for (int k = 0; k < g_room.data.n && !diff; ++k) { const char *v = get(&old.data, g_room.data.v[k].k); diff = !v || strcmp(v, g_room.data.v[k].v); }
  if (diff) tell_data(g_room.id, g_room.id);
  clear_room(&old);
}
static void leave(void) {
  if (!g_room.id) return;
  u8 b[64]; buf w; start(&w, b, sizeof b, M_BYE); put64(&w, g_room.id); put64(&w, g_me);
  for (int k = 0; k < 3; ++k) {
    if (mine()) { for (int i = 0; i < g_room.n; ++i) if (g_room.p[i].id != g_me) send_link(&w, g_room.p[i].link); }
    else send_link(&w, 1);
  }
  LOG("room %llx left (%u packets did not fit)", (unsigned long long)g_room.id, g_lost); clear_room(&g_room); shut_all();
}
/* who kept the room is gone: the player stays alone in it */
static void alone(u32 what) { for (int i = g_room.n - 1; i >= 0; --i) if (g_room.p[i].id != g_me) drop(i, what); g_room.owner = g_me; g_room.joinable = 0; ++g_room.version; shut_all(); tell_data(g_room.id, g_room.id); }

/* ---- looking for rooms ------------------------------------------- */
static struct { u64 call, t0, last; int max, slots; struct { char k[KEY], v[VALUE]; int cmp, number; } f[16]; int nf; } g_find, g_next;
static u64 g_list[ROOMS]; static int g_nlist;
/* Another version of this next door: the two do not understand each other, and without a word from here two friends would only
 * see that the other's room is not in the list. The versions before this one ask with nine bytes, and answer to that question:
 * it is asked once in each search, with a tenth byte so that nobody takes it for one of theirs. What they say is not read. */
static u64 g_other_t, g_other_asked;
static void ask_others(void) {
  if (g_other_asked == g_find.t0) return;
  g_other_asked = g_find.t0;
  u8 b[10]; buf w; start(&w, b, sizeof b, M_ASK); b[3] = '1'; put32(&w, 1); put8(&w, 0); send_near(&w);
}
static void another(const u8 *b, size_t n, const struct sockaddr_in *from) {
  if (memcmp(b, MAGIC, 3) || b[3] < '1' || b[3] >= '9' || !near(from)) return;
  if (b[3] == '1' && !(b[4] == M_ASK && n == 9 && mine()) && !(b[4] == M_ROOM && g_find_t && now_ms() - g_find_t < 5000u)) return;
  static int said; if (!said++) LOG("another version of TboiDroid Duo next door (%c): it cannot be played with", b[3]);
  g_other_t = now_ms();
}
static void ask_rooms(void) { u8 b[ASK_SIZE] = {0}; buf w; start(&w, b, sizeof b, M_ASK); put(&w, g_nonce, 8); say_number(&w); w.n = ASK_SIZE; if (net_socket() < 0) return; send_near(&w); send_far(&w); ask_others(); g_find.last = now_ms(); }
static int fits(const room *r) {
  if (!r->joinable || r->type == 0 || r->n >= (int)r->max - (g_find.slots > 1 ? g_find.slots - 1 : 0)) return 0;
  for (int i = 0; i < g_find.nf; ++i) {
    const char *v = get(&r->data, g_find.f[i].k); int c;
    if (!v) { if (g_find.f[i].cmp == 3) continue; LOG("room %llx: it has no '%s'", (unsigned long long)r->id, g_find.f[i].k); return 0; }
    if (g_find.f[i].number) { long a = atol(v), b = atol(g_find.f[i].v); c = (a > b) - (a < b); } else c = strcmp(v, g_find.f[i].v);
    int ok = 1; switch (g_find.f[i].cmp) { case -2: ok = c <= 0; break; case -1: ok = c < 0; break; case 0: ok = !c; break; case 1: ok = c > 0; break; case 2: ok = c >= 0; break; case 3: ok = !!c; break; }
    if (!ok) { LOG("room %llx: '%s' is '%s' and '%s' was asked for (%d)", (unsigned long long)r->id, g_find.f[i].k, v, g_find.f[i].v, g_find.f[i].cmp); return 0; }
  }
  return 1;
}

/* ---- the network, once in a while --------------------------------- */
/** What came inside session l. Each side only takes what the other may say, and a player speaks only for themselves. */
static void inside(buf *r, int l) {
  u8 type = r->b[4]; r->n = 5; u64 t = now_ms(); buf w; static u8 b[STATE]; link_ *k = &g_link[l]; int host = mine();
  k->t = t;
  switch (type) {
  case M_JOIN: {
    u64 to = take64(r), id = take64(r); char name[40]; u8 proof[PROOF]; takes(r, name, sizeof name); take(r, proof, PROOF); if (r->bad || !host) break;
    clean(name); player *p = who(&g_room, id);
    u32 no = differs(number_in(r), name) ? 2 : to != g_room.id || (k->who && k->who != id) || id >> 32 != 0x01100001u || id == g_me || (p && p->link != l && !sec_same(proof, p->proof, PROOF)) ? 2 : !p && (g_room.n >= (int)g_room.max || g_room.n >= PLAYERS) ? 4 : !p && !g_room.joinable ? 2 : 0;
    if (no) { start(&w, b, sizeof b, M_NO); put64(&w, to); put64(&w, id); put32(&w, no); send_link(&w, l); break; }
    k->who = id;
    if (!p) { p = &g_room.p[g_room.n++]; memset(p, 0, sizeof *p); p->id = id; snprintf(p->name, sizeof p->name, "%s", name); memcpy(p->proof, proof, PROOF); p->link = l; p->seen = t; LOG("%s (%llx) comes in, %d players", name, (unsigned long long)id, g_room.n); tell_player(id, 1); changed(); }
    else { if (p->link != l) { shut(p->link); p->link = l; } p->seen = t; send_state(l); }
    break; }
  case M_NO: { u64 to = take64(r), id = take64(r); u32 no = take32(r); if (!r->bad && !host && g_join.call && to == g_join.lobby && id == g_me) { LOG("not let in (%u)", no); join_over(no == 4 ? 4 : 2); } break; }
  case M_STATE: { room n; if (!host && take_room(r, &n)) follow(&n); break; }
  case M_BYE: {
    u64 to = take64(r), id = take64(r); if (r->bad || to != g_room.id) break;
    if (host) { for (int i = 0; id == k->who && i < g_room.n; ++i) if (g_room.p[i].id == id) { drop(i, 2); changed(); break; } }
    else if (id == g_room.owner) alone(2);
    break; }
  case M_ALIVE: {                                          /* from a player: how far they have the room, and their own values */
    u64 to = take64(r), id = take64(r); (void)take32(r); player *p; if (r->bad || !host || to != g_room.id || id != k->who || !(p = who(&g_room, id))) break;
    p->seen = t; values d = {0}; int diff = 0; take_values(r, &d);
    if (!r->bad) for (int i = 0; i < d.n; ++i) diff |= set(&p->data, d.v[i].k, d.v[i].v);
    free(d.v);
    if (diff) { tell_data(g_room.id, id); changed(); } else send_state(l);         /* the answer is a sign of life too */
    break; }
  case M_DATA: {
    u64 to = take64(r), id = take64(r); u8 chan = take8(r); if (r->bad || !g_room.id || id == g_me) break;
    player *p = who(&g_room, id); if (!p || (host && id != k->who)) break;
    if (host) p->seen = t; else g_room.seen = t;
    if (to == g_me) arrived(id, chan, r->b + r->n, (u32)(r->cap - r->n));
    else if (host) { player *d = who(&g_room, to); if (d) { buf raw = {r->b, r->cap, r->cap, 0}; send_link(&raw, d->link); } }
    break; }
  }
}
/** A stranger wants a session: first the cookie, that shows they get what is sent to where they say they are. */
static void knocked(buf *r, const struct sockaddr_in *from) {
  u8 pub[SEC_KEY], c[SEC_COOKIE], ok[SEC_COOKIE], b[64], at[6]; buf w; u64 id = take64(r), t = now_ms(); take(r, pub, SEC_KEY); take(r, c, SEC_COOKIE);
  if (r->bad || r->cap != SEC_HELLO || !mine() || id != g_room.id) return;
  memcpy(at, &from->sin_addr, 4); memcpy(at + 4, &from->sin_port, 2); sec_cookie(ok, g_cookies, at, 6, pub);
  if (!sec_same(c, ok, SEC_COOKIE)) { start(&w, b, sizeof b, M_COOKIE); put(&w, pub, 8); put(&w, ok, SEC_COOKIE); send_to(&w, from); return; }
  int l = 0; for (int i = 1; i <= LINKS && !l; ++i) if (g_link[i].s.open && sec_same(g_link[i].pub, pub, SEC_KEY)) l = i;
  if (!l) {                                                /* a free one, or the oldest that never became a player */
    for (int i = 1; i <= LINKS; ++i) if (!g_link[i].who && (!l || !g_link[i].s.open || (g_link[l].s.open && g_link[i].t < g_link[l].t))) { l = i; if (!g_link[i].s.open) break; }
    if (!l) return;
    shut(l); if (!sec_session_make(&g_link[l].s, &g_pair, pub, g_room.id, 1)) return;
    memcpy(g_link[l].pub, pub, SEC_KEY); g_link[l].at = *from; g_link[l].t = t;
  }
  u8 mac[SEC_MAC]; sec_confirm(&g_link[l].s, mac); start(&w, b, sizeof b, M_OPEN); put(&w, g_link[l].s.id, SEC_ID); put(&w, mac, SEC_MAC); send_to(&w, from);
}
static void got(buf *r, const struct sockaddr_in *from) {
  static u8 in[65536]; u8 type = r->b[4]; r->n = 5; u64 t = now_ms();
  switch (type) {
  case M_SEALED:
    if (r->cap < SEC_OVER + 1) break;
    for (int l = 1; l <= LINKS; ++l) {
      sec_session *s = &g_link[l].s; if (!s->open || memcmp(s->id, r->b + 5, SEC_ID)) continue;
      u64 top = s->top; long n = sec_open(s, r->b, r->cap, in + 4, sizeof in - 4); if (n < 1) break;
      if (s->top > top && !same(from, &g_link[l].at)) { g_link[l].at = *from; LOG("a player goes on from another address"); }        /* wifi to data and the like: the newest packet says where */
      buf c = {in, 5, (size_t)n + 4, 0}; inside(&c, l); break;
    }
    break;
  case M_ASK: { u8 nonce[8]; if (r->cap != ASK_SIZE || !mine() || !g_room.joinable || !(near(from) || told(from, NULL)) || !spare()) break; take(r, nonce, 8); send_card(nonce, from); u32 v = number_in(r); if (!v) a_word(from); else differs(v, ""); break; }
  case M_KNOCK: if ((near(from) || told(from, NULL)) && spare()) knocked(r, from); break;
  case M_ROOM: {
    room n; u8 nonce[8], pub[SEC_KEY]; take(r, nonce, 8); take(r, pub, SEC_KEY); if (r->bad || memcmp(nonce, g_nonce, 8)) break;
    int far = told(from, pub); if (far != 2 && !near(from)) { static int said; if (far && !said++) LOG("a far room that is not the one the meeting place gave: not taken"); break; }
    if (!take_room(r, &n)) break;
    if (n.id == g_room.id || n.owner == g_me) { clear_room(&n); break; }
    u32 v = number_in(r); if (!v) a_word(from); else { player *o = who(&n, n.owner); if (differs(v, o ? o->name : "")) { clear_room(&n); break; } }
    int i = 0, old = 0; while (i < g_nseen && g_seen[i].id != n.id) { if (g_seen[i].seen < g_seen[old].seen) old = i; ++i; }
    if (i < g_nseen && !sec_same(g_seen[i].pub, pub, SEC_KEY) && far != 2 && t - g_seen[i].seen < LOST_MS) { clear_room(&n); break; }        /* somebody else with its number: the first one stays */
    if (i == ROOMS) i = old;
    if (i == g_nseen) ++g_nseen; else clear_room(&g_seen[i]);
    g_seen[i] = n; g_seen[i].at = *from; g_seen[i].seen = t; memcpy(g_seen[i].pub, pub, SEC_KEY); break; }
  case M_COOKIE: { u8 k[8], c[SEC_COOKIE]; take(r, k, 8); take(r, c, SEC_COOKIE); if (r->bad || !g_join.call || g_link[1].s.open || !same(from, &g_join.at) || memcmp(k, g_guest.pub, 8)) break; if (memcmp(c, g_join.cookie, SEC_COOKIE)) { memcpy(g_join.cookie, c, SEC_COOKIE); ask_in(); } break; }
  case M_OPEN: {
    u8 id[SEC_ID], mac[SEC_MAC]; sec_session s; take(r, id, SEC_ID); take(r, mac, SEC_MAC); if (r->bad || !g_join.call || g_link[1].s.open || !same(from, &g_join.at)) break;
    if (sec_session_make(&s, &g_guest, g_join.pub, g_join.lobby, 0) && !memcmp(s.id, id, SEC_ID) && sec_confirmed(&s, mac)) { g_link[1].s = s; g_link[1].at = *from; g_link[1].t = t; ask_in(); } else LOG("the room's key is not the one it said");
    sec_wipe(&s, sizeof s); break; }
  }
}
static void poll_net(void) {
  static u8 b[65536]; struct sockaddr_in from; socklen_t fl; ssize_t n;
  if (g_fd < 0) return;
#ifdef DUO_NET_TEST
  bad_flush();
#endif
  for (int k = 0; k < 4096; ++k) {
    fl = sizeof from; n = recvfrom(g_fd, b, sizeof b, 0, (struct sockaddr *)&from, &fl);
    if (n < 0) { if (errno == ECONNREFUSED || errno == EINTR) continue; break; }
    if (stun_answer(b, (size_t)n) || n < 5) continue;
    if (memcmp(b, MAGIC, 4)) { another(b, (size_t)n, &from); continue; }
    found(&from); buf r = {b, 0, (size_t)n, 0}; got(&r, &from);
  }
  for (int i = 0; i < ROUTES + (g_nmany ? MANY : 0); ++i) {      /* the sockets of a hard network: only from who was knocked at */
    int fd = i < ROUTES ? g_route[i].fd : g_many[i - ROUTES], ok = 0;
    for (int k = 0; fd > 0 && k < 1024; ++k) {
      fl = sizeof from; n = recvfrom(fd, b, sizeof b, 0, (struct sockaddr *)&from, &fl);
      if (n < 0) { if (errno == ECONNREFUSED || errno == EINTR) continue; break; }
      if (n < 5 || memcmp(b, MAGIC, 4)) continue;
      if (i < ROUTES) { ok = same(&g_route[i].to, &from); if (ok) g_route[i].t = now_ms(); }
      else { LOCKED(for (int p = 0; p < g_nfar; ++p) ok |= same(&g_far[p].at, &from); for (int p = 0; p < g_npunch; ++p) ok |= same(&g_punch[p].at, &from)); if (ok) many_hit(i - ROUTES, &from); }
      if (ok) { buf r = {b, 0, (size_t)n, 0}; got(&r, &from); }
      if (i >= ROUTES && g_many[i - ROUTES] != fd) break;       /* it is a route now */
    }
  }
  send_again();
  u64 t = now_ms(); static u64 alive; far_poll(t);
  if (g_join.call) { if (t - g_join.t0 > JOIN_MS) { LOG("nobody answers from the room"); join_over(5); } else if (t - g_join.last > 200) ask_in(); }
  if (g_find.call) {
    int any = 0; for (int i = 0; i < g_nseen; ++i) any |= g_seen[i].seen >= g_find.t0;
    /* nobody yet: a phone's Wi-Fi that was dozing, or a PC that has to find out where we are, can take more than a second */
    if (t - g_find.t0 >= (any ? SEARCH_MS + (g_nfar ? 900u : 0u) : t - g_find.t0 < 7000u && t - g_trying < 1200u ? 7000u : QUIET_MS)) {
      g_nlist = 0; for (int i = 0; i < g_nseen; ++i) if (g_seen[i].seen >= g_find.t0 && fits(&g_seen[i]) && g_nlist < g_find.max) g_list[g_nlist++] = g_seen[i].id;
      u32 c = (u32)g_nlist; LOG("%d rooms answered, %u of them good", g_nseen, c); tell(510, g_find.call, &c, 4); g_find.call = 0;
    } else if (t - g_find.last > 150) ask_rooms();
  }
  if (!g_room.id || t - alive < ALIVE_MS) return;
  alive = t;
  if (mine()) { int out = 0; for (int i = g_room.n - 1; i >= 0; --i) if (g_room.p[i].id != g_me && t - g_room.p[i].seen > LOST_MS) { drop(i, 4); out = 1; } if (out) changed(); }
  else if (t - g_room.seen > LOST_MS) alone(4);
  else { static u8 o[STATE]; buf w; start(&w, o, sizeof o, M_ALIVE); put64(&w, g_room.id); put64(&w, g_me); put32(&w, g_room.version); player *p = who(&g_room, g_me); values none = {0}; put_values(&w, p ? &p->data : &none); send_link(&w, 1); }
}
int duo_net_in_room(void) { return g_room.id != 0; }
int duo_net_status(char *out, size_t cap) {
  char key[2 * SEC_KEY + 1] = "-"; if (mine() && g_pair.pub[0] | g_pair.pub[1] | g_pair.pub[2]) for (int i = 0; i < SEC_KEY; ++i) snprintf(key + 2 * i, 3, "%02x", g_pair.pub[i]);
  char ip[32] = "-"; struct sockaddr_in o[2]; int n; LOCKED(memcpy(o, g_out, sizeof o); n = g_nstun);
  int same_all = n < 2 || !o[0].sin_port || !o[1].sin_port ? -1 : same(&o[0], &o[1]);
  if (o[0].sin_port && (same_all >= 0 || now_ms() - g_stun_t > 2500u)) inet_ntop(AF_INET, &o[0].sin_addr, ip, sizeof ip);      /* with both answers, to know if it is a hard one */
  return snprintf(out, cap, "%s\t%d\t%d\t%d\t%s:%u%s\t%d\t%s\t%d\t%d\t%d\t%s", !g_room.id ? "-" : mine() ? "host" : "guest", g_room.n, g_room.joinable && g_room.type != 0 && g_room.n < (int)g_room.max, g_find_t && now_ms() - g_find_t < 60000u, ip, ntohs(o[0].sin_port), same_all ? "" : "*", same_all, key, g_other_t && now_ms() - g_other_t < 10000u,
                  g_newer.t && now_ms() - g_newer.t < 10000u, g_older.t && now_ms() - g_older.t < 10000u, g_older.name);
}

/* ---- who the player is -------------------------------------------- */
void duo_net_setup(const char *dir, const char *name) {
  if (dir) snprintf(g_dir, sizeof g_dir, "%s", dir);
  if (name && *name) snprintf(g_name, sizeof g_name, "%s", name);
}
static u64 rnd32(void) { u32 v = 0; for (int i = 0; i < 1000 && (!sec_random(&v, 4) || (v &= 0x7fffffffu) < 1000u); ++i) ; return v; }
static u64 me(void) {
  if (g_me) return g_me;
  char p[600]; unsigned v = 0; const char *n = getenv("DUO_NET_NAME"); if (n) snprintf(g_name, sizeof g_name, "%s", n);
  if (!g_dir[0]) { const char *d = getenv("ISAAC_SAVE_DIR"); snprintf(g_dir, sizeof g_dir, "%s", d ? d : "."); }
  snprintf(p, sizeof p, "%s/duo-player.txt", g_dir);
  FILE *f = fopen(p, "r"); if (f) { if (fscanf(f, "%u", &v) != 1) v = 0; fclose(f); }
  if (v < 1000u) { v = (u32)rnd32(); if ((f = fopen(p, "w"))) { fprintf(f, "%u\n", v); fclose(f); } }
  g_me = 0x0110000100000000ull | v; LOG("player %llx, %s", (unsigned long long)g_me, g_name); return g_me;
}

/* ---- Steam's objects ---------------------------------------------- */
#define GAP 0xfe000000u                                    /* no code there: interface << 12 | method << 4 */
enum { I_MATCH = 1, I_NET, I_USER, I_FRIENDS, I_STATS, I_UTILS };
static const struct { u32 slot; int i, methods; } SLOTS[] = {{0x00c84fe4u, I_MATCH, 38}, {0x00c85000u, I_NET, 24}, {0x00c84ff4u, I_USER, 36}, {0x00c84fd8u, I_FRIENDS, 80}, {0x00c213c8u, I_STATS, 44}, {0x00c84fccu, I_UTILS, 32}};
static u32 g_obj[I_UTILS + 1], g_str; static unsigned g_str_at;
static int g_boards;                                       /* it is the daily run's part of the game that asks */
u32 duo_net_interface(u32 slot) {
  for (unsigned k = 0; k < sizeof SLOTS / sizeof *SLOTS; ++k) {
    if (SLOTS[k].slot != slot) continue;
    int i = SLOTS[k].i;
#ifdef DUO_STEAM
    if (i == I_STATS && !steam_game_on() && !g_boards) return 0;        /* nobody has signed in: as before */
#else
    if (i == I_STATS && !g_boards) return 0;
#endif
    if (!g_obj[i]) {
      u32 o = isaac_guest_alloc(8u + 4u * (u32)SLOTS[k].methods); if (!o) return 0;
      isaac_w32(o, o + 8u); isaac_w32(o + 4u, 0);
      for (int m = 0; m < SLOTS[k].methods; ++m) isaac_w32(o + 8u + 4u * (u32)m, GAP | (u32)i << 12 | (u32)m << 4);
      g_obj[i] = o;
    }
    return g_obj[i];
  }
  return 0;
}
/* a text for the game: it is good until 64 more have been given */
static u32 text(const char *s) {
  if (!g_str && !(g_str = isaac_guest_alloc(64u * VALUE))) return 0;
  u32 a = g_str + VALUE * (g_str_at++ % 64u); snprintf((char *)isaac_g(a), VALUE, "%s", s); return a;
}
#define A(n) isaac_arg(s, (unsigned)(n))
#define A64(n) ((u64)A(n) | (u64)A((n) + 1) << 32)
#define S(n) (A(n) ? (const char *)isaac_g(A(n)) : "")
static void w64(u32 va, u64 v) { isaac_w32(va, (u32)v); isaac_w32(va + 4u, (u32)(v >> 32)); }
static void r64(CpuState *s, u64 v) { s->EAX = (u32)v; s->EDX = (u32)(v >> 32); }
static u32 give_id(CpuState *s, u64 v) { w64(A(0), v); return A(0); }      /* a CSteamID comes back through its first argument */
static void filter(const char *k, const char *v, int cmp, int number) {
  if (g_next.nf >= 16) return;
  snprintf(g_next.f[g_next.nf].k, KEY, "%s", k); snprintf(g_next.f[g_next.nf].v, VALUE, "%s", v); g_next.f[g_next.nf].cmp = cmp; g_next.f[g_next.nf++].number = number;
}

static int match(CpuState *s, u32 m) {                     /* the bytes of its arguments */
  room *r; player *p; char num[24]; s->EAX = 0;
  switch (m) {
  case 0: return 0; case 1: return 28; case 2: return 24; case 3: return 20;                 /* favourite servers: none */
  case 4: g_find = g_next; memset(&g_next, 0, sizeof g_next); if (g_find.max <= 0 || g_find.max > ROOMS) g_find.max = ROOMS;
    g_find.call = ++g_calls; g_find.t0 = g_find_t = now_ms(); g_find.last = 0; if (sec_random(g_nonce, sizeof g_nonce)) ask_rooms(); r64(s, g_find.call); return 0;
  case 5: filter(S(0), S(1), (int)A(2), 0); return 12;
  case 6: snprintf(num, sizeof num, "%d", (int)A(1)); filter(S(0), num, (int)A(2), 1); return 12;
  case 7: return 8; case 8: g_next.slots = (int)A(0); return 4; case 9: return 4; case 10: g_next.max = (int)A(0); return 4; case 11: return 8;
  case 12: give_id(s, (int)A(1) >= 0 && (int)A(1) < g_nlist ? g_list[A(1)] : 0); s->EAX = A(0); return 8;
  case 13: {
    leave(); (void)me(); net_socket(); shut_all(); if (!sec_make_pair(&g_pair) || !sec_random(g_cookies, sizeof g_cookies)) { LOG("no random numbers: no room"); r64(s, 0); return 8; }
    g_room.id = 0x0184000000000000ull | rnd32(); g_room.owner = g_me; g_room.type = A(0); g_room.max = A(1) > PLAYERS ? PLAYERS : A(1); g_room.joinable = 1; g_room.version = 1;
    g_room.n = 1; g_room.p[0].id = g_me; snprintf(g_room.p[0].name, sizeof g_room.p[0].name, "%s", g_name);
    struct { u32 ok, pad; u64 l; } e = {1, 0, g_room.id}; u64 c = ++g_calls; tell(513, c, &e, 16); tell_enter(0, g_room.id, 1);
    LOG("room %llx made: type %u, %u players", (unsigned long long)g_room.id, g_room.type, g_room.max); r64(s, c); return 8; }
  case 14: {
    u64 l = A64(0), c = ++g_calls; if (l && l == g_room.id) { tell_enter(c, l, 1); r64(s, c); return 8; }                 /* the one it has just made */
    r = room_of(l); leave(); (void)me(); LOG("going into room %llx", (unsigned long long)l);
    if (!r) tell_enter(c, l, 2); else if (shut_all(), memset(&g_join, 0, sizeof g_join), !sec_make_pair(&g_guest) || !sec_random(g_proof, sizeof g_proof)) tell_enter(c, l, 5);
    else { g_join.call = c; g_join.lobby = l; g_join.t0 = now_ms(); g_join.at = r->at; memcpy(g_join.pub, r->pub, SEC_KEY); ask_in(); }
    r64(s, c); return 8; }
  case 15: if (A64(0) == g_room.id) leave(); return 8;
  case 16: return 16;
  case 17: r = room_of(A64(0)); s->EAX = r ? (u32)r->n : 0; return 8;
  case 18: r = room_of(A64(1)); s->EAX = give_id(s, r && (int)A(3) >= 0 && (int)A(3) < r->n ? r->p[A(3)].id : 0); return 16;
  case 19: { r = room_of(A64(0)); const char *v = r ? get(&r->data, S(2)) : NULL; s->EAX = text(v ? v : ""); return 12; }
  case 20: if (A64(0) == g_room.id && mine()) { if (set(&g_room.data, S(2), S(3))) { changed(); tell_data(g_room.id, g_room.id); } s->EAX = 1; } return 16;
  case 21: r = room_of(A64(0)); s->EAX = r ? (u32)r->data.n : 0; return 8;
  case 22: r = room_of(A64(0)); if (r && (int)A(2) >= 0 && (int)A(2) < r->data.n) { value *v = &r->data.v[A(2)]; if ((int)A(4) > 0) snprintf(isaac_g(A(3)), A(4), "%s", v->k); if ((int)A(6) > 0) snprintf(isaac_g(A(5)), A(6), "%s", v->v); s->EAX = 1; } return 28;
  case 23: if (A64(0) == g_room.id && mine()) { if (unset(&g_room.data, S(2))) { changed(); tell_data(g_room.id, g_room.id); } s->EAX = 1; } return 12;
  case 24: { r = room_of(A64(0)); p = r ? who(r, A64(2)) : NULL; const char *v = p ? get(&p->data, S(4)) : NULL; s->EAX = text(v ? v : ""); return 20; }
  case 25: if (A64(0) == g_room.id && (p = who(&g_room, g_me)) && set(&p->data, S(2), S(3))) { if (mine()) changed(); tell_data(g_room.id, g_me); } return 16;
  case 26: return 16; case 27: return 32;                  /* the room's chat: the game does not use it */
  case 28: r = room_of(A64(0)); if (r) { tell_data(r->id, r->id); s->EAX = 1; } return 8;
  case 29: return 24; case 30: return 20;
  case 31: if (A64(0) == g_room.id && mine()) { g_room.max = A(2) > PLAYERS ? PLAYERS : A(2); changed(); s->EAX = 1; } return 12;
  case 32: r = room_of(A64(0)); s->EAX = r ? r->max : 0; return 8;
  case 33: if (A64(0) == g_room.id && mine()) { g_room.type = A(2); changed(); s->EAX = 1; } return 12;
  case 34: if (A64(0) == g_room.id && mine()) { g_room.joinable = A(2) & 0xffu; changed(); s->EAX = 1; } return 12;
  case 35: r = room_of(A64(1)); s->EAX = give_id(s, r ? r->owner : 0); return 12;
  case 36: return 16; default: return 16;
  }
}
static int net(CpuState *s, u32 m) {
  s->EAX = 0;
  switch (m) {
  case 0: {                                                /* SendP2PPacket(who, bytes, how many, how, channel) */
    u64 to = A64(0); u32 n = A(3); if (!g_room.id || n > PACKET - 32) { if (n > PACKET - 32) LOG("packet of %u bytes: too long", n); return 24; }
    s->EAX = 1; if (to == g_me) { arrived(g_me, (u8)A(5), isaac_g(A(2)), n); return 24; }
    u8 b[PACKET]; buf w; start(&w, b, sizeof b, M_DATA); put64(&w, to); put64(&w, g_me); put8(&w, (u8)A(5)); put(&w, isaac_g(A(2)), n);
    player *p = mine() ? who(&g_room, to) : NULL; if (!mine()) send_twice(&w, 1); else if (p) send_twice(&w, p->link); else s->EAX = 0;
    return 24; }
  case 1: poll_net(); if (g_qr != g_qw) { if (A(0)) isaac_w32(A(0), g_q[g_qr % QUEUE].n); s->EAX = 1; } return 8;
  case 2: if (g_qr != g_qw) { unsigned i = g_qr++ % QUEUE; u32 n = g_q[i].n < A(1) ? g_q[i].n : A(1); memcpy(isaac_g(A(0)), g_q[i].b, n); if (A(2)) isaac_w32(A(2), n); if (A(3)) w64(A(3), g_q[i].from); s->EAX = 1; } return 20;
  case 3: s->EAX = 1; return 8; case 4: s->EAX = 1; return 8; case 5: return 12; case 6: return 12; case 7: s->EAX = 1; return 4;
  default: LOG("networking method %u is not here", m); return 0;
  }
}
static int user(CpuState *s, u32 m) {
  s->EAX = 0;
  switch (m) {
  case 0: s->EAX = 1; return 0;
  case 1: { u32 ra = ISAAC_MADE_AT(isaac_r32(s->ESP)); s->EAX = ra >= 0x99a3f0u && ra < 0x99a632u; if (s->EAX) g_find_t = now_ms(); return 0; }    /* connected? Only for the Online menu: not for Epic's servers nor the daily run's */
  case 2: s->EAX = give_id(s, me()); return 4;
  case 3: return 28; case 4: return 8; case 5: return 16; case 6: return 8; case 7: case 8: case 12: return 0; case 13: return 16; case 14: return 4;
  default: LOG("user method %u is not here", m); return 0;
  }
}
static int friends(CpuState *s, u32 m) {
  s->EAX = 0;
  switch (m) {
  case 0: (void)me(); s->EAX = text(g_name); return 0;
  case 1: return 4; case 2: s->EAX = 1; return 0; case 3: return 4; case 4: s->EAX = give_id(s, 0); return 12; case 5: case 6: return 8;
  case 7: { u64 id = A64(0); player *p = who(&g_room, id); for (int i = 0; !p && i < g_nseen; ++i) p = who(&g_seen[i], id); s->EAX = text(id == g_me ? g_name : p ? p->name : ""); return 8; }
  case 8: return 12; case 9: return 12; case 10: return 8; case 11: return 8; case 12: return 0; case 17: return 12; case 28: return 4; case 29: return 12; case 30: return 8; case 32: case 33: return 8;
  case 34: case 35: case 36: return 8; case 37: return 12; case 43: s->EAX = 1; return 8; case 44: return 0; case 45: s->EAX = text(""); return 12; case 46: return 8; case 47: return 12; case 48: return 8; case 49: return 12;
  default: LOG("friends method %u is not here", m); return 0;
  }
}
#ifndef LINK_GAME
/** The game asks for Steam's statistics from many places; only its tables' part (0xa9bc50 to 0xa9c3f0) is answered without an account. */
u32 duo_net_boards(u32 slot) { g_boards = 1; u32 o = duo_net_interface(slot); g_boards = 0; return o; }
/** ISteamUserStats 21 to 31, the daily run's tables. What it gives back is the bytes of its arguments, or -1: it is not one of these. */
static int boards(CpuState *s, u32 m) {
  static int open; if (!open) { open = 1; char p[600]; const char *d = getenv("ISAAC_SAVE_DIR"); snprintf(p, sizeof p, "%s/duo-daily.dat", d ? d : "."); board_open(p); }
  s->EAX = s->EDX = 0;
  if (m == 21 || m == 22) { struct { u64 h; u32 found, pad; } e = {(u64)board_find(S(0), m == 21 ? (int)A(1) : 0, m == 21 ? (int)A(2) : 0), 0, 0}; e.found = e.h != 0; u64 c = ++g_calls; tell(1104, c, &e, 16); r64(s, c); return m == 21 ? 12 : 4; }
  if (m < 23 || m > 31) return -1;
  u64 h = A64(0); const board *b = board_of(h);
  switch (m) {
  case 23: s->EAX = text(b ? b->name : ""); return 8;
  case 24: s->EAX = b ? (u32)b->has : 0; return 8;
  case 25: s->EAX = b ? (u32)b->sort : 0; return 8;
  case 26: s->EAX = b ? (u32)b->show : 0; return 8;
  case 27: { int from = (int)A(3), to = (int)A(4), mine = b && b->has && (A(2) != 0 || (from <= 1 && to >= 1)); struct { u64 h, e; u32 n, pad; } e = {h, h, (u32)mine, 0}; u64 c = ++g_calls; tell(1105, c, &e, 24); r64(s, c); return 20; }
  case 28: { int mine = 0; if (b && b->has && A(2) && A(3) <= 100u) for (u32 i = 0; i < A(3); ++i) { u64 id; memcpy(&id, isaac_g(A(2) + 8u * i), 8); mine |= id == me(); } struct { u64 h, e; u32 n, pad; } e = {h, h, (u32)mine, 0}; u64 c = ++g_calls; tell(1105, c, &e, 24); r64(s, c); return 16; }
  case 29: if (b && b->has && !A(2) && A(3)) {             /* LeaderboardEntry_t: who, rank, score, how many details, what goes with it */
      int n = b->n < (int)A(5) ? b->n : (int)A(5); if (n < 0 || !A(4)) n = 0;
      w64(A(3), me()); isaac_w32(A(3) + 8u, 1); isaac_w32(A(3) + 12u, (u32)b->score); isaac_w32(A(3) + 16u, (u32)b->n); isaac_w32(A(3) + 20u, 0); w64(A(3) + 24u, ~0ull);
      if (n) memcpy(isaac_g(A(4)), b->details, (size_t)n * 4u); s->EAX = 1;
    } return 24;
  case 30: { int k = board_put(h, A(2) == 2, (int32_t)A(3), A(4) ? isaac_g(A(4)) : NULL, A(5) > BOARD_DETAILS ? BOARD_DETAILS : (int)A(5));
      struct { u32 ok, pad; u64 h; int32_t score; u32 changed; int32_t now, was; } e = {k >= 0, 0, h, (int32_t)A(3), k == 1, k >= 0, 0}; u64 c = ++g_calls; tell(1106, c, &e, 32); r64(s, c); return 24; }
  case 31: { struct { u32 how, pad; u64 h; } e = {b ? 1 : 2, 0, h}; u64 c = ++g_calls; tell(1111, c, &e, 16); r64(s, c); return 16; }
  }
  return -1;
}
#endif
#ifdef DUO_STEAM
static void *at_guest(uint32_t a) { return isaac_g(a); }
static int stats(CpuState *s, u32 m) { int k = boards(s, m); if (k >= 0) return k; u32 a[6]; for (int i = 0; i < 6; ++i) a[i] = A(i); steam_game_result r; int n = steam_game_call(m, a, at_guest, &r); s->EAX = r.eax; s->EDX = r.edx; return n; }
#else
static int stats(CpuState *s, u32 m) {
#ifndef LINK_GAME
  int k = boards(s, m); if (k >= 0) return k;
#endif
  (void)m; s->EAX = 0; return 0; }
#endif
/* Steam's clock. Without it the game takes it to be 1 January 1970: for the daily run, for its records and for the rooms */
static int utils(CpuState *s, u32 m) {
  s->EAX = 0;
  switch (m) {
  case 2: s->EAX = 1; return 0;
  case 3: s->EAX = (u32)time(NULL); return 0;
  case 5: case 6: return 12;                               /* pictures: there are none */
  case 8: s->EAX = 255; return 0;                          /* on mains */
  case 9: s->EAX = 250900; return 0;                       /* The Binding of Isaac: Rebirth */
  case 0: case 1: case 4: case 14: case 15: case 17: case 18: return 0;
  case 7: case 12: return 8; case 10: case 16: return 4; case 11: return 12; case 13: return 24;
  default: LOG("utils method %u is not here", m); return 0;
  }
}
int isaac_android_gap_call(u32 target, CpuState *restrict s) {
  if (target < GAP || target - GAP >= 0x7000u) return 0;
  static int trace = -1; if (trace < 0) trace = getenv("DUO_NET_TRACE") != NULL; u32 ra = ISAAC_MADE_AT(isaac_r32(s->ESP));
  u32 i = target >> 12 & 0xfu, m = (target & 0xfffu) >> 4; int n = i == I_MATCH ? match(s, m) : i == I_NET ? net(s, m) : i == I_USER ? user(s, m) : i == I_FRIENDS ? friends(s, m) : i == I_STATS ? stats(s, m) : i == I_UTILS ? utils(s, m) : 0;
  if (trace && !(i == I_NET && m < 3)) LOG("%u.%u from %08x -> %08x", i, m, ra, s->EAX);
  s->EIP = isaac_r32(s->ESP); s->ESP += 4u + (u32)n;
  return 1;
}

/* ---- its callbacks ------------------------------------------------ */
static struct { u32 obj; int id; u64 call; } g_cb[96]; static int g_ncb;
static void listen_(u32 obj, int id, u64 call) { if (getenv("DUO_NET_TRACE")) LOG("%08x listens: %d, call %llu", obj, id, (unsigned long long)call); if (g_ncb < 96) { g_cb[g_ncb].obj = obj; g_cb[g_ncb].id = id; g_cb[g_ncb++].call = call; } else LOG("no place for a callback"); }
static void unlisten(u32 obj, u64 call, int result) { for (int i = 0; i < g_ncb; ++i) if (g_cb[i].obj == obj && (result ? g_cb[i].call == call : g_cb[i].id != 0)) { g_cb[i] = g_cb[--g_ncb]; return; } }
void imp_steam_api__SteamAPI_RegisterCallback(CpuState *restrict s) { listen_(A(0), (int)A(1), 0); s->EAX = 0; }
void imp_steam_api__SteamAPI_UnregisterCallback(CpuState *restrict s) { unlisten(A(0), 0, 0); s->EAX = 0; }
void imp_steam_api__SteamAPI_RegisterCallResult(CpuState *restrict s) { listen_(A(0), 0, A64(1)); s->EAX = 0; }
void imp_steam_api__SteamAPI_UnregisterCallResult(CpuState *restrict s) { unlisten(A(0), A64(1), 1); s->EAX = 0; }
/* CCallbackBase, as MSVC lays it out: Run(void *, bool, SteamAPICall_t), Run(void *), GetCallbackSizeBytes() */
static void run(CpuState *s, u32 obj, const event *e, int result) {
  if (getenv("DUO_NET_TRACE")) LOG("notice %d (call %llu) to %08x, %08x", e->id, (unsigned long long)e->call, obj, isaac_r32(obj + 0x1cu));
  CpuState c = *s; u32 sp = (s->ESP - 0x100u) & ~15u, data = sp; memcpy(isaac_g(data), e->data, sizeof e->data);
  if (result) { sp -= 16u; isaac_w32(sp, data); isaac_w32(sp + 4u, 0); w64(sp + 8u, e->call); } else { sp -= 4u; isaac_w32(sp, data); }
  sp -= 4u; isaac_w32(sp, 0); c.ESP = sp; c.ECX = obj;
  isaac_guest_call(isaac_r32(isaac_r32(obj) + (result ? 0u : 4u)), &c);
}
#ifdef DUO_NET_TEST
u32 duo_test_unlock;                                       /* the laptop's tests: the game's own function that gives an achievement */
#endif
void imp_steam_api__SteamAPI_RunCallbacks(CpuState *restrict s) {
  static int in; s->EAX = 0; if (in) return;
#ifdef DUO_NET_TEST
  if (duo_test_unlock) { CpuState c = *s; u32 sp = (s->ESP - 0x100u) & ~15u; isaac_w32(sp, duo_test_unlock); duo_test_unlock = 0; isaac_w32(sp - 4u, 0); c.ESP = sp - 4u; c.ECX = 0x00c83498u; isaac_guest_call(0x00a80b40u, &c); }
#endif
  in = 1; poll_net();
  for (unsigned end = g_ev_w; g_ev_r != end;) {
    event e = g_ev[g_ev_r++ % 64u];
    if (e.call) { for (int i = 0; i < g_ncb; ++i) if (g_cb[i].call == e.call) { u32 o = g_cb[i].obj; g_cb[i] = g_cb[--g_ncb]; run(s, o, &e, 1); break; } }
    else { u32 o[96]; int n = 0; for (int i = 0; i < g_ncb; ++i) if (!g_cb[i].call && g_cb[i].id == e.id) o[n++] = g_cb[i].obj; for (int i = 0; i < n; ++i) run(s, o[i], &e, 0); }
  }
  in = 0;
}

/* CreateFileA: only the chat asks for it, for the date of a list of words of the player's own to hide. There is none. */
void imp_kernel32__CreateFileA(CpuState *restrict s) { s->EAX = 0xffffffffu; }
