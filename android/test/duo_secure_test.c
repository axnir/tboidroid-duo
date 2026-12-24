/* TboiDroid Duo, Copyright (C) 2026 espi0207 <https://github.com/espi0207/tboidroid-duo>
 * SPDX-License-Identifier: GPL-3.0-only */
/* cc -fsanitize=address,undefined -I.. duo_secure_test.c ../duo_secure.c ../monocypher/monocypher.c && ./a.out */
#include "duo_secure.h"
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
static int bad; 
#define OK(x) do { if (!(x)) { ++bad; printf("FAILS %d: %s\n", __LINE__, #x); } } while (0)
int main(void) {
  static const uint8_t H[5] = {'T', 'D', 'N', '2', 32}; sec_pair a, b, e; sec_session h, g, x; uint8_t p[1500], q[1500], o[1500], m[16], c1[16], c2[16];
  OK(sec_make_pair(&a) && sec_make_pair(&b) && sec_make_pair(&e)); OK(sec_session_make(&h, &a, b.pub, 77, 1)); OK(sec_session_make(&g, &b, a.pub, 77, 0));
  sec_confirm(&h, m); OK(sec_confirmed(&g, m)); m[3] ^= 1; OK(!sec_confirmed(&g, m));
  sec_confirm(&g, m); OK(!sec_confirmed(&g, m));           /* its own proof given back to it */
  OK(sec_session_make(&x, &b, a.pub, 78, 0) && memcmp(x.in, g.in, 32));                       /* another room, other keys */
  OK(sec_session_make(&x, &b, e.pub, 77, 0) && (sec_confirm(&h, m), !sec_confirmed(&x, m)));   /* somebody in the middle */
  uint8_t low[32] = {0}; OK(!sec_session_make(&x, &b, low, 77, 0) && !x.open); low[0] = 1; OK(!sec_session_make(&x, &b, low, 77, 0));
  sec_cookie(c1, a.secret, "1.2.3.4:5", 9, b.pub); sec_cookie(c2, a.secret, "1.2.3.4:6", 9, b.pub); OK(!sec_same(c1, c2, 16));
  size_t n = sec_seal(&g, H, "hello", 5, p, sizeof p); OK(n == 5 + SEC_OVER);
  for (size_t i = 0; i < n; ++i) for (int k = 0; k < 8; ++k) { memcpy(q, p, n); q[i] ^= (uint8_t)(1 << k); OK(sec_open(&h, q, n, o, sizeof o) == -1); }     /* every bit counts */
  for (size_t i = 0; i < n; ++i) OK(sec_open(&h, p, i, o, sizeof o) == -1);
  OK(sec_open(&g, p, n, o, sizeof o) == -1);               /* sent back to who sent it */
  OK(sec_open(&h, p, n, o, 4) == -1); OK(sec_open(&h, p, n, o, sizeof o) == 5 && !memcmp(o, "hello", 5)); OK(sec_open(&h, p, n, o, sizeof o) == -1);   /* repeated */
  /* out of order, lost and repeated ones against a plain list */
  enum { N = 6000 }; static uint8_t s[N][SEC_OVER + 4]; static char came[N]; for (int i = 0; i < N; ++i) sec_seal(&g, H, &i, 4, s[i], sizeof s[i]);
  srand(4); int top = -1; for (int r = 0; r < 200000; ++r) { int i = top + rand() % 1400 - 1300; if (rand() % 900 == 0) i = top + 900 + rand() % 900; if (i < 0 || i >= N) continue;
    int want = !came[i] && (i > top || top - i < 1024), got = sec_open(&h, s[i], sizeof s[i], o, sizeof o) == 4; if (want != got) { OK(want == got); break; } if (got) { came[i] = 1; if (i > top) top = i; } }
  OK(top > N / 2);
  for (int r = 0; r < 300000; ++r) { size_t k = (size_t)rand() % 90; for (size_t i = 0; i < k; ++i) q[i] = (uint8_t)rand(); if (k > 13 && r & 1) { memcpy(q, H, 5); memcpy(q + 5, h.id, 8); } OK(sec_open(&h, q, k, o, sizeof o) == -1); }
  OK(!sec_seal(&g, H, p, 1400, q, 1400)); sec_wipe(&g, sizeof g); OK(!sec_seal(&g, H, "x", 1, q, sizeof q));
  printf(bad ? "%d BAD\n" : "secure: all good\n", bad); return bad != 0;
}
