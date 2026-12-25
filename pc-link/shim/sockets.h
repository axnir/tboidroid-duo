/* TboiDroid Duo, Copyright (C) 2026 espi0207 <https://github.com/espi0207/tboidroid-duo>
 * SPDX-License-Identifier: GPL-3.0-only */
/* The few calls of duo_net.c that Windows has under another name. */
#ifndef LINK_SOCKETS_H
#define LINK_SOCKETS_H
#define WIN32_LEAN_AND_MEAN
#include <winsock2.h>
#include <ws2tcpip.h>
#include <iphlpapi.h>
#include <stdint.h>
#include <stdlib.h>
#undef near
#undef far
#undef FAR
typedef CRITICAL_SECTION link_lock;
#define SOCK_CLOEXEC 0
#define SOCK_NONBLOCK 0
#define MSG_NOSIGNAL 0
#ifndef IFF_BROADCAST
#define IFF_BROADCAST 2
#endif
#undef errno
#define errno link_errno()
#undef EINTR
#undef ECONNREFUSED
#define EINTR WSAEINTR
#define ECONNREFUSED WSAECONNRESET                       /* what Windows says when a packet sent before found nobody */
static inline int link_errno(void) { return WSAGetLastError(); }
static inline int link_socket(int a, int b, int c) { SOCKET s = socket(a, b, c); u_long on = 1; if (s == INVALID_SOCKET) return -1; ioctlsocket(s, FIONBIO, &on); return (int)s; }
#define socket(a, b, c) link_socket(a, b, c)
#define close(s) closesocket((SOCKET)(s))
#define setsockopt(s, l, o, v, n) setsockopt((SOCKET)(s), l, o, (const char *)(v), n)
#define sendto(s, b, n, f, a, l) sendto((SOCKET)(s), (const char *)(b), (int)(n), f, a, l)
#define recvfrom(s, b, n, f, a, l) recvfrom((SOCKET)(s), (char *)(b), (int)(n), f, a, l)
#define bind(s, a, n) bind((SOCKET)(s), a, n)
#define getsockname(s, a, n) getsockname((SOCKET)(s), a, n)
struct ifaddrs { struct ifaddrs *ifa_next; struct sockaddr *ifa_addr, *ifa_netmask, *ifa_broadaddr; unsigned ifa_flags; struct sockaddr_in a, m, b; };
static inline void freeifaddrs(struct ifaddrs *l) { while (l) { struct ifaddrs *n = l->ifa_next; free(l); l = n; } }
static inline int getifaddrs(struct ifaddrs **out) {
  ULONG n = 32768; IP_ADAPTER_ADDRESSES *t = malloc(n), *i; *out = NULL; if (!t) return -1;
  if (GetAdaptersAddresses(AF_INET, GAA_FLAG_SKIP_ANYCAST | GAA_FLAG_SKIP_MULTICAST | GAA_FLAG_SKIP_DNS_SERVER, NULL, t, &n)) { free(t); return -1; }
  for (i = t; i; i = i->Next) {
    if (i->OperStatus != IfOperStatusUp || i->IfType == IF_TYPE_SOFTWARE_LOOPBACK) continue;
    for (IP_ADAPTER_UNICAST_ADDRESS *u = i->FirstUnicastAddress; u; u = u->Next) {
      if (u->Address.lpSockaddr->sa_family != AF_INET || u->OnLinkPrefixLength < 8 || u->OnLinkPrefixLength > 30) continue;
      struct ifaddrs *x = calloc(1, sizeof *x); if (!x) break;
      uint32_t mask = htonl(0xffffffffu << (32 - u->OnLinkPrefixLength)); x->a = *(struct sockaddr_in *)u->Address.lpSockaddr; x->m = x->b = x->a; x->m.sin_addr.s_addr = mask; x->b.sin_addr.s_addr |= ~mask;
      x->ifa_addr = (struct sockaddr *)&x->a; x->ifa_netmask = (struct sockaddr *)&x->m; x->ifa_broadaddr = (struct sockaddr *)&x->b; x->ifa_flags = IFF_BROADCAST; x->ifa_next = *out; *out = x;
    }
  }
  free(t); return 0;
}
#endif
