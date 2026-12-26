/* TboiDroid Duo, Copyright (C) 2026 espi0207 <https://github.com/espi0207/tboidroid-duo>
 * SPDX-License-Identifier: GPL-3.0-only */
/* TboiDroid Link: the PC game and TboiDroid Duo in the same room.
 *
 * One file, winmm.dll, next to isaac-ng.exe. The game loads it as it would Windows' own, which it goes on using for
 * everything. Nothing of the game nor of Steam is changed on the disk, and Steam goes on being asked for all it was asked:
 * the game does not start without it. In memory two things change, and only if this is the version of the game it was made for:
 *  - who answers for the online rooms: duo_net.c, the same code the Android app has, in the place of Steam's rooms;
 *  - sines, logarithms and their like, which come from musl, as on Android: two games that play together have to agree to the
 *    last bit, and Windows' own round some of them otherwise.
 * Take the file away and it is all as before. tboidroid-link.ini turns it on, and has the name and the friends' codes. */
#include "isaac_host.h"
#include "sockets.h"
#include <winhttp.h>
#include <bcrypt.h>
#include <math.h>
#include <stdarg.h>
#include <stdio.h>
#include <string.h>
#include <time.h>
#include "../android/duo_net.h"

static char g_folder[MAX_PATH], g_ini[MAX_PATH + 32]; static FILE *g_log; static int g_on;
void isaac_log(const char *f, ...) {
  if (!g_log) return;
  va_list a; va_start(a, f); vfprintf(g_log, f, a); va_end(a); fputc('\n', g_log); fflush(g_log);
}
uint32_t isaac_guest_alloc(uint32_t n) { return (uint32_t)(uintptr_t)calloc(1, n + 4u); }       /* and a zero behind: object() looks for the end */

/* ---- the game's calls to our objects ------------------------------ */
/* Steam's are C++ objects: `this` in ECX, the rest on the stack, taken away by who is called. Each entry of our tables is five
 * bytes that say which one it is and go to one place. */
int isaac_android_gap_call(uint32_t target, CpuState *s);
__attribute__((used)) uint32_t link_method(uint32_t *regs) {         /* regs: edx, ecx, eax, target, return address, arguments */
  CpuState s = {.EAX = regs[2], .EDX = regs[0], .ECX = regs[1], .ESP = (uint32_t)(uintptr_t)&regs[4]}; uint32_t esp = s.ESP;
  if (!isaac_android_gap_call(regs[3], &s)) isaac_log("a call to nothing: %08x", regs[3]);
  regs[2] = s.EAX; regs[0] = s.EDX; return s.ESP - esp - 4u;         /* the bytes of its arguments */
}
extern char link_enter[];
__asm__(".text\n.globl _link_enter\n_link_enter:\n"
  "  pushl %eax\n  pushl %ecx\n  pushl %edx\n  movl %esp, %eax\n  pushl %ebp\n  movl %esp, %ebp\n  andl $-16, %esp\n  subl $16, %esp\n  movl %eax, (%esp)\n  call _link_method\n  movl %ebp, %esp\n  popl %ebp\n"
  "  movl 16(%esp), %ecx\n"                                /* where it goes back to */
  "  leal 16(%esp,%eax), %eax\n  movl %ecx, (%eax)\n"      /* over the last argument */
  "  movl (%esp), %edx\n  movl 8(%esp), %ecx\n  xchgl %eax, %ecx\n  movl %ecx, %esp\n  ret\n");
/** duo_net.c puts numbers in the tables; here they have to be code. */
static uint32_t object(uint32_t slot) {
  static struct { uint32_t slot, o; } done[4]; static uint8_t *code; static int used;
  for (int i = 0; i < 4; ++i) if (done[i].o && done[i].slot == slot) return done[i].o;
  uint32_t o = duo_net_interface(slot); if (!o) return 0;
  if (!code && !(code = VirtualAlloc(NULL, 8192, MEM_COMMIT | MEM_RESERVE, PAGE_READWRITE))) return 0;
  DWORD old; VirtualProtect(code, 8192, PAGE_READWRITE, &old);
  for (uint32_t *m = (uint32_t *)(uintptr_t)isaac_r32(o); *m >= 0xfe000000u && used + 10 <= 8192; ++m) {
    uint8_t *c = code + used; used += 10; c[0] = 0x68; memcpy(c + 1, m, 4); c[5] = 0xe9; int32_t d = (int32_t)(link_enter - (char *)(c + 10)); memcpy(c + 6, &d, 4); *m = (uint32_t)(uintptr_t)c;
  }
  VirtualProtect(code, 8192, PAGE_EXECUTE_READ, &old); FlushInstructionCache(GetCurrentProcess(), code, 8192);
  for (int i = 0; i < 4; ++i) if (!done[i].o) { done[i].slot = slot; done[i].o = o; break; }
  return o;
}
void isaac_guest_call(uint32_t f, CpuState *s) {           /* one of the game's: `this` in ECX, its arguments already on a stack of their own */
  uint32_t n = 0, a[4]; while (n < 4) { a[n] = isaac_r32(s->ESP + 4u + 4u * n); ++n; }
  extern void link_call(uint32_t f, uint32_t self, const uint32_t *a, uint32_t words); link_call(f, s->ECX, a, 4);        /* it takes the ones it has; the rest go with the frame */
}
__asm__(".globl _link_call\n_link_call:\n  pushl %ebp\n  movl %esp, %ebp\n  pushl %esi\n  movl 20(%ebp), %ecx\n  movl 16(%ebp), %esi\n"
  "1: testl %ecx, %ecx\n  jz 2f\n  decl %ecx\n  pushl (%esi,%ecx,4)\n  jmp 1b\n2: movl 12(%ebp), %ecx\n  call *8(%ebp)\n  leal -4(%ebp), %esp\n  popl %esi\n  popl %ebp\n  ret\n");

/* ---- Steam's functions, with ours in front ------------------------ */
typedef void *(__cdecl *init_fn)(void *); typedef void (__cdecl *reg_fn)(void *, int); typedef void (__cdecl *unreg_fn)(void *); typedef void (__cdecl *res_fn)(void *, uint64_t); typedef void (__cdecl *run_fn)(void);
static init_fn s_context; static reg_fn s_reg; static unreg_fn s_unreg; static res_fn s_res, s_unres; static run_fn s_run;
void imp_steam_api__SteamAPI_RegisterCallback(CpuState *); void imp_steam_api__SteamAPI_UnregisterCallback(CpuState *); void imp_steam_api__SteamAPI_RegisterCallResult(CpuState *); void imp_steam_api__SteamAPI_UnregisterCallResult(CpuState *); void imp_steam_api__SteamAPI_RunCallbacks(CpuState *);
static uint32_t g_text[512];
static CpuState with(uint32_t a, uint32_t b, uint32_t c) { static uint32_t st[8]; st[1] = a; st[2] = b; st[3] = c; return (CpuState){.ESP = (uint32_t)(uintptr_t)st}; }
#define SLOT_MATCH 0x00c84fe4u
#define SLOT_NET 0x00c85000u
#define SLOT_USER 0x00c84ff4u
#define SLOT_FRIENDS 0x00c84fd8u
/* The player's own Steam user and friends stay Steam's, but for what the rooms need: who is who in them. That is a copy of
 * Steam's table with one or two entries changed, on an object of ours that calls Steam's with its own `this`. */
typedef struct { uint32_t *table; uint32_t real; uint32_t t[96]; uint8_t code[96 * 16]; } front;
static front *g_front;
static uint32_t in_front(int which, uint32_t real, uint32_t ours, const uint8_t *mine, int n, int methods) {
  if (!real) return 0;
  if (!g_front && !(g_front = VirtualAlloc(NULL, 2 * sizeof *g_front, MEM_COMMIT | MEM_RESERVE, PAGE_READWRITE))) return real;
  front *f = &g_front[which]; if (f->real == real) return (uint32_t)(uintptr_t)f;
  DWORD old; VirtualProtect(g_front, 2 * sizeof *g_front, PAGE_READWRITE, &old);
  f->table = f->t; f->real = real; const uint32_t *o = (const uint32_t *)(uintptr_t)isaac_r32(ours);
  for (int i = 0; i < methods; ++i) {
    int is = 0; for (int k = 0; k < n; ++k) is |= mine[k] == i;
    if (is) { f->t[i] = o[i]; continue; }
    /* mov ecx, real; mov eax, [ecx]; jmp [eax + 4 i] */
    uint8_t *c = f->code + 16 * i; uint32_t d = 4u * (uint32_t)i; c[0] = 0xb9; memcpy(c + 1, &real, 4); c[5] = 0x8b; c[6] = 0x01; c[7] = 0xff; c[8] = 0xa0; memcpy(c + 9, &d, 4); f->t[i] = (uint32_t)(uintptr_t)c;
  }
  VirtualProtect(g_front, 2 * sizeof *g_front, PAGE_EXECUTE_READ, &old); FlushInstructionCache(GetCurrentProcess(), g_front, 2 * sizeof *g_front); return (uint32_t)(uintptr_t)f;
}
static void *__cdecl l_context(void *slot) {
  static uint32_t give[4]; uint32_t at = ISAAC_MADE_AT((uint32_t)(uintptr_t)slot); void *r = s_context(slot);
  if (at != SLOT_MATCH && at != SLOT_NET && at != SLOT_USER && at != SLOT_FRIENDS) return r;
  extern void link_ready(void); link_ready(); int k = at == SLOT_MATCH ? 0 : at == SLOT_NET ? 1 : at == SLOT_USER ? 2 : 3; uint32_t real = r ? *(uint32_t *)r : 0;
  static const uint8_t user[] = {2}, friends[] = {7};      /* GetSteamID; GetFriendPersonaName */
#ifndef LINK_WITHOUT_STEAM
  if (!real) return r;                                     /* no Steam, no rooms */
#else
  if (!real) { give[k] = object(at); return &give[k]; }    /* only for trying it out, never in what is given away */
#endif
  give[k] = k < 2 ? object(at) : k == 2 ? in_front(0, real, object(at), user, 1, 36) : in_front(1, real, object(at), friends, 1, 80);
  return give[k] ? &give[k] : r;
}
static void __cdecl l_reg(void *o, int id) { s_reg(o, id); CpuState s = with((uint32_t)(uintptr_t)o, (uint32_t)id, 0); imp_steam_api__SteamAPI_RegisterCallback(&s); }
static void __cdecl l_unreg(void *o) { s_unreg(o); CpuState s = with((uint32_t)(uintptr_t)o, 0, 0); imp_steam_api__SteamAPI_UnregisterCallback(&s); }
#define OURS(c) ((c) && (c) < 0x100000u)                   /* duo_net.c counts its calls from 1; Steam's are far above */
static void __cdecl l_res(void *o, uint64_t c) { if (!OURS(c)) { s_res(o, c); return; } CpuState s = with((uint32_t)(uintptr_t)o, (uint32_t)c, 0); imp_steam_api__SteamAPI_RegisterCallResult(&s); }
static void __cdecl l_unres(void *o, uint64_t c) { if (!OURS(c)) { s_unres(o, c); return; } CpuState s = with((uint32_t)(uintptr_t)o, (uint32_t)c, 0); imp_steam_api__SteamAPI_UnregisterCallResult(&s); }
static void __cdecl l_run(void) { s_run(); CpuState s = {.ESP = (uint32_t)(uintptr_t)&g_text[500]}; imp_steam_api__SteamAPI_RunCallbacks(&s); }

/* ---- numbers ------------------------------------------------------- */
double __wrap_sin(double), __wrap_cos(double), __wrap_asin(double), __wrap_acos(double), __wrap_atan(double), __wrap_exp(double), __wrap_log(double), __wrap_log10(double), __wrap_pow(double, double), __wrap_atan2(double, double);
/* The game gives the number in XMM0 and wants the answer there; the calculations are done in 64 bits whatever the game has
 * asked of the old unit. */
#define ONE(n) __asm__(".globl _l_" #n "\n_l_" #n ":\n  pushl %ebp\n  movl %esp, %ebp\n  andl $-16, %esp\n  subl $16, %esp\n  movsd %xmm0, (%esp)\n  call ___wrap_" #n "\n  fstpl (%esp)\n  movsd (%esp), %xmm0\n  movl %ebp, %esp\n  popl %ebp\n  ret\n"); void l_##n(void);
ONE(sin) ONE(cos) ONE(asin) ONE(acos) ONE(atan) ONE(exp) ONE(log) ONE(log10)
__asm__(".globl _l_pow\n_l_pow:\n  pushl %ebp\n  movl %esp, %ebp\n  andl $-16, %esp\n  subl $16, %esp\n  movsd %xmm0, (%esp)\n  movsd %xmm1, 8(%esp)\n  call ___wrap_pow\n  fstpl (%esp)\n  movsd (%esp), %xmm0\n  movl %ebp, %esp\n  popl %ebp\n  ret\n"); void l_pow(void);
__asm__(".globl _l_atan2\n_l_atan2:\n  pushl %ebp\n  movl %esp, %ebp\n  andl $-16, %esp\n  subl $16, %esp\n  fstpl 8(%esp)\n  fstpl (%esp)\n  call ___wrap_atan2\n  movl %ebp, %esp\n  popl %ebp\n  ret\n"); void l_atan2(void);

/* ---- friends who are far: Together.java, for Windows --------------- */
static const char LETTERS[] = "23456789ABCDEFGHJKLMNPQRSTUVWXYZ"; static char g_key[65], g_codes[1024];
static void code_of(const char *key, char out[10]) {
  uint8_t h[32]; BCRYPT_ALG_HANDLE a = NULL; memset(h, 0, sizeof h); out[0] = 0;
  if (BCryptOpenAlgorithmProvider(&a, BCRYPT_SHA256_ALGORITHM, NULL, 0)) return;
  if (!BCryptHash(a, NULL, 0, (PUCHAR)key, (ULONG)strlen(key), h, 32)) { uint64_t n = 0; for (int i = 0; i < 5; ++i) n = n << 8 | h[i]; int k = 0; for (int i = 7; i >= 0; --i) { out[k++] = LETTERS[n >> (5 * i) & 31]; if (i == 4) out[k++] = '-'; } out[k] = 0; }
  BCryptCloseAlgorithmProvider(a, 0);
}
/** One question to the meeting place, over HTTPS with Windows' own checks. The answer's length, or -1. */
static int ask(HINTERNET net, const wchar_t *path, const char *body, char *out, size_t cap) {
  HINTERNET c = WinHttpConnect(net, L"tboidroid-duo.espi0207.workers.dev", INTERNET_DEFAULT_HTTPS_PORT, 0), q = c ? WinHttpOpenRequest(c, L"POST", path, NULL, WINHTTP_NO_REFERER, WINHTTP_DEFAULT_ACCEPT_TYPES, WINHTTP_FLAG_SECURE) : NULL; DWORD n = (DWORD)strlen(body), st = 0, l = sizeof st, got = 0, k; int r = -1;
  if (q && WinHttpSendRequest(q, L"Content-Type: application/json\r\n", (DWORD)-1, (void *)body, n, n, 0) && WinHttpReceiveResponse(q, NULL) && WinHttpQueryHeaders(q, WINHTTP_QUERY_STATUS_CODE | WINHTTP_QUERY_FLAG_NUMBER, NULL, &st, &l, NULL) && st == 200) {
    while (got < cap - 1 && WinHttpReadData(q, out + got, (DWORD)(cap - 1 - got), &k) && k) got += k;
    out[got] = 0; r = (int)got;
  }
  if (q) WinHttpCloseHandle(q);
  if (c) WinHttpCloseHandle(c);
  return r;
}
/** The addresses in ["a","b"]: only what duo_net.c's own reader will look at, nothing else of what came. */
static void addresses(const char *json, char *out, size_t cap) {
  size_t n = 0; const char *p = strchr(json, '['); out[0] = 0; if (!p) return;
  for (; *p && *p != ']' && n + 2 < cap; ++p) { if (strchr("0123456789abcdef.:*#", *p)) out[n++] = *p; else if (*p == ',') out[n++] = ' '; }
  out[n] = 0;
}
static int resolve(char *out, size_t cap) {
  static const char *H[2] = {"stun.cloudflare.com", "stun.l.google.com"}, *P[2] = {"3478", "19302"}; size_t n = 0; int k = 0; out[0] = 0;
  for (int i = 0; i < 2; ++i) { struct addrinfo h = {.ai_family = AF_INET, .ai_socktype = SOCK_DGRAM}, *r = NULL; if (getaddrinfo(H[i], P[i], &h, &r) || !r) continue; char ip[32] = ""; inet_ntop(AF_INET, &((struct sockaddr_in *)r->ai_addr)->sin_addr, ip, sizeof ip); freeaddrinfo(r); if (*ip) { n += (size_t)snprintf(out + n, cap - n, "%s:%s ", ip, P[i]); ++k; } }
  return k;
}
static DWORD WINAPI together(void *x) {
  (void)x; HINTERNET net = WinHttpOpen(L"TboiDroidLink", WINHTTP_ACCESS_TYPE_DEFAULT_PROXY, NULL, NULL, 0); int told = 0, stun = 0; ULONGLONG asked = 0, tried = 0, wait = 3000; char b[2300], o[8192], a[4096];
  if (!net) return 0;
  WinHttpSetTimeouts(net, 6000, 6000, 6000, 6000);
  for (;; Sleep(500)) {
    char s[256], *f[8] = {0}; duo_net_status(s, sizeof s); int n = 0; for (char *p = s; p && n < 8;) { f[n++] = p; if ((p = strchr(p, '\t'))) *p++ = 0; } if (n < 7) continue;
    int room = *f[0] != '-', open = !strcmp(f[0], "host") && *f[2] == '1', looking = *f[3] == '1', want = open || (looking && !room && g_codes[0]);
    if (want && stun < 2 && GetTickCount64() - tried > 2000) { int k = resolve(a, sizeof a); tried = GetTickCount64(); if (k > stun) { duo_net_stun(a); stun = k; } }      /* both, or a hard network is not known */
    if (!want) { if (told) { told = 0; snprintf(b, sizeof b, "{\"key\":\"%s\",\"at\":\"\"}", g_key); ask(net, L"/2/host", b, o, sizeof o); } if (!room && !looking && stun) { stun = 0; duo_net_stun(""); } continue; }
    if (*f[4] == '-' || GetTickCount64() - asked < wait) continue;
    asked = GetTickCount64();
    if (open) snprintf(b, sizeof b, "{\"key\":\"%s\",\"at\":\"%s\",\"pub\":\"%s\"}", g_key, f[4], f[6]); else snprintf(b, sizeof b, "{\"at\":\"%s\",\"codes\":[%s]}", f[4], g_codes);
    if (ask(net, open ? L"/2/host" : L"/2/find", b, o, sizeof o) < 0) { wait = wait * 2 > 30000 ? 30000 : wait * 2; continue; }
    wait = 3000; addresses(o, a, sizeof a); if (open) { told = 1; duo_net_punch(a); } else duo_net_far(a);
  }
}

/* ---- going in ------------------------------------------------------ */
static uint32_t g_list;
static int hook(uint32_t at, const void *mine, void *real) {         /* one entry of the game's own list of what it uses */
  uint32_t *p = (uint32_t *)(uintptr_t)(at + g_list + link_moved); DWORD old; if (real) *(uint32_t *)real = *p;
  if (!VirtualProtect(p, 4, PAGE_READWRITE, &old)) return 0;
  *p = (uint32_t)(uintptr_t)mine; VirtualProtect(p, 4, old, &old); return 1;
}
/* The places in the game that are written here are for 0x400000, where it was made to be. Wine puts it there; Windows, in a
 * different place each time it starts. */
uint32_t link_moved;
/* The versions of the game it is made for, by when their programs were made. In v1.9.7.22 what it uses is somewhere else:
 * the list of what the game takes from Windows and Steam, all of it 0x8000 further; and of the game's own, these. */
#define GAME_20 0x6b0775bfu
#define GAME_22 0x6b2e00d5u
static uint32_t g_list;
static int g_22;
uint32_t link_made_at(uint32_t a) {
  static const struct { uint32_t here, was, n, wn; } P[] = {{0xc8e104, SLOT_MATCH, 1, 1}, {0xc8e120, SLOT_NET, 1, 1}, {0xc8e114, SLOT_USER, 1, 1}, {0xc8e0ec, SLOT_FRIENDS, 1, 1}, {0xc2a3c8, 0xc213c8, 1, 1}, {0xc8e0f8, 0xc84fcc, 1, 1},
    {0x9a1d80, 0x99a3f0, 0x2e9, 0x242}};                    /* the last, a function: which part of it does not matter */
  a -= link_moved; if (!g_22) return a;
  for (unsigned i = 0; i < sizeof P / sizeof *P; ++i) if (a - P[i].here < P[i].n) { uint32_t d = a - P[i].here; return P[i].was + (d < P[i].wn ? d : P[i].wn - 1); }
  return 0;                                                 /* none of those it asks about */
}
static int the_game(void) {
  const uint8_t *m = (const uint8_t *)GetModuleHandleA(NULL); const IMAGE_NT_HEADERS32 *h = (const IMAGE_NT_HEADERS32 *)(m + ((const IMAGE_DOS_HEADER *)m)->e_lfanew);
  isaac_log("the game: at %p, made %08lx, text %08lx", m, h->FileHeader.TimeDateStamp, h->OptionalHeader.SizeOfCode);
  link_moved = (uint32_t)(uintptr_t)m - 0x400000u; uint32_t t = h->FileHeader.TimeDateStamp;
  g_22 = t == GAME_22; g_list = g_22 ? 0x8000u : 0; return g_22 || t == GAME_20;
}
static void write_ini(const char *key) {
  FILE *f = fopen(g_ini, "wb"); if (!f) return;
  char code[10]; code_of(key, code);
  fprintf(f, "; TboiDroid Link: rooms with TboiDroid Duo, from the game's own Online menu.\r\n; on=0: the game's own rooms, with Steam, as always.\r\n; name: what the others see. Empty, the name you have on Steam.\r\n[link]\r\non=1\r\nname=\r\n; Give your code to your friends, and write theirs here, with spaces between them: friends=ABCD-EFGH JKLM-NPQR\r\nyour_code=%s\r\nfriends=\r\n; Yours alone: who has this key can pass for you. Never give it to anybody.\r\nkey=%s\r\n", code, key); fclose(f);
}
/* The name of who plays, as Steam has it. Not the computer's: many are called after their owner. */
static void steam_name(char *out, size_t cap) {
  HMODULE m = GetModuleHandleA("steam_api.dll"); void *(__cdecl *friends)(void) = NULL; char f[40]; const char *n = NULL;
  for (int v = 15; m && !friends && v < 25; ++v) { snprintf(f, sizeof f, "SteamAPI_SteamFriends_v%03d", v); friends = (void *)GetProcAddress(m, f); }
  const char *(__cdecl *get)(void *) = m ? (void *)GetProcAddress(m, "SteamAPI_ISteamFriends_GetPersonaName") : NULL; void *o = friends && get ? friends() : NULL;
  if (o) n = get(o); size_t k = 0; for (; n && n[k] && k + 1 < cap; ++k) out[k] = (unsigned char)n[k] < 32 ? ' ' : n[k];
  if (n && n[k]) while (k && ((unsigned char)n[k] & 0xc0) == 0x80) --k;      /* never half a letter */
  out[k] = 0; if (!out[0]) strcpy(out, "PC");
}
static void settle(void) {
  char name[64], fr[600]; WSADATA w; WSAStartup(MAKEWORD(2, 2), &w); GetPrivateProfileStringA("link", "key", "", g_key, sizeof g_key, g_ini);
  int ok = strlen(g_key) >= 48; for (char *p = g_key; *p; ++p) ok &= !!strchr("0123456789abcdef", *p);
  if (!ok) { uint8_t r[24]; extern int sec_random(void *, size_t); if (!sec_random(r, sizeof r)) return; for (int i = 0; i < 24; ++i) sprintf(g_key + 2 * i, "%02x", r[i]); write_ini(g_key); }
  GetPrivateProfileStringA("link", "name", "", name, 17, g_ini); if (!name[0]) steam_name(name, 25); GetPrivateProfileStringA("link", "friends", "", fr, sizeof fr, g_ini);
  char c[9]; int k = 0, m = 0; size_t o = 0;
  for (char *p = fr;; ++p) { if (*p && *p != ' ' && *p != ',' && *p != ';') { char u = (char)(*p >= 'a' && *p <= 'z' ? *p - 32 : *p); if (u == '-') continue; if (k < 9) { if (k < 8 && strchr(LETTERS, u)) c[k++] = u; else k = 9; } continue; } if (k == 8 && m < 16) { c[8] = 0; o += (size_t)snprintf(g_codes + o, sizeof g_codes - o, "%s\"%s\"", m++ ? "," : "", c); } k = 0; if (!*p) break; }
  duo_net_setup(g_folder, name); isaac_log("%d friends far away", m); CloseHandle(CreateThread(NULL, 0, together, NULL, 0, NULL));
}
static void ready(void) { static int once; if (!once) { once = 1; settle(); } }
static int __cdecl l_user(void) { static int (__cdecl *real)(void); if (!real) { ready(); real = (void *)GetProcAddress(GetModuleHandleA("steam_api.dll"), "SteamAPI_GetHSteamUser"); } return real ? real() : 0; }
void link_ready(void) { ready(); }
BOOL WINAPI DllMain(HINSTANCE me, DWORD why, void *x) {
  (void)x; if (why != DLL_PROCESS_ATTACH) return TRUE;
  DisableThreadLibraryCalls(me); GetModuleFileNameA(NULL, g_folder, sizeof g_folder); char *p = strrchr(g_folder, '\\'); if (p) *p = 0;
  snprintf(g_ini, sizeof g_ini, "%s\\tboidroid-link.ini", g_folder); char l[MAX_PATH + 32]; snprintf(l, sizeof l, "%s\\tboidroid-link.log", g_folder);
  if (!GetPrivateProfileIntA("link", "on", 1, g_ini)) return TRUE;
  g_log = fopen(l, "w"); isaac_log("TboiDroid Link " LINK_VERSION);
  if (!the_game()) { isaac_log("this is not the version of the game it was made for: nothing has been changed"); return TRUE; }
  g_on = hook(0xb3ba98, l_context, &s_context) && hook(0xb3ba80, l_run, &s_run) && hook(0xb3ba88, l_reg, &s_reg) && hook(0xb3ba90, l_unreg, &s_unreg) && hook(0xb3ba8c, l_res, &s_res) && hook(0xb3ba94, l_unres, &s_unres) && hook(0xb3ba9c, l_user, NULL);
  static const struct { uint32_t at; void (*f)(void); } N[] = {{0xb3b870, l_atan2}, {0xb3b880, l_acos}, {0xb3b884, l_asin}, {0xb3b898, l_cos}, {0xb3b89c, l_exp}, {0xb3b8a0, l_log10}, {0xb3b8a4, l_log}, {0xb3b8a8, l_pow}, {0xb3b8ac, l_sin}, {0xb3b8b4, l_atan}};
  for (unsigned i = 0; i < sizeof N / sizeof *N; ++i) g_on &= hook(N[i].at, (const void *)N[i].f, NULL);
  isaac_log(g_on ? "the rooms are ours" : "something could not be put in its place"); return TRUE;
}

/* winmm.S: the real one of a function, by its number. Windows' is taken from its own folder, never from another place. */
extern uint32_t real[]; extern const char *const link_names[]; uint32_t link_found;
static uint32_t __stdcall nothing(void) { return 0; }
void link_winmm(uint32_t i) {
  static HMODULE w; if (!w) { char p[MAX_PATH + 16]; UINT n = GetSystemDirectoryA(p, MAX_PATH); if (n && n < MAX_PATH) { strcpy(p + n, "\\winmm.dll"); w = LoadLibraryA(p); } }
  uint32_t f = w ? (uint32_t)(uintptr_t)GetProcAddress(w, link_names[i]) : 0; link_found = real[i] = f ? f : (uint32_t)(uintptr_t)nothing;
}
