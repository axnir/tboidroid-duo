/* TboiDroid Duo, Copyright (C) 2026 espi0207 <https://github.com/espi0207/tboidroid-duo>
 * SPDX-License-Identifier: GPL-3.0-only */
/* TboiDroid Duo: what goes between two players, closed. See duo_secure.h. */
#define _GNU_SOURCE
#include "duo_secure.h"
#include "monocypher/monocypher.h"
#include <string.h>
#ifdef _WIN32
#include <windows.h>
#include <bcrypt.h>
int sec_random(void *p, size_t n) { return BCryptGenRandom(NULL, p, (ULONG)n, BCRYPT_USE_SYSTEM_PREFERRED_RNG) == 0; }
#else
#include <errno.h>
#include <sys/random.h>
int sec_random(void *p, size_t n) {
  uint8_t *b = p;
  while (n) { ssize_t k = getrandom(b, n > 256 ? 256 : n, 0); if (k < 0 && errno == EINTR) continue; if (k <= 0) return 0; b += k; n -= (size_t)k; }
  return 1;
}
#endif

void sec_wipe(void *p, size_t n) { crypto_wipe(p, n); }
int sec_same(const uint8_t *a, const uint8_t *b, size_t n) { return n == 16 ? !crypto_verify16(a, b) : n == 32 ? !crypto_verify32(a, b) : 0; }
int sec_make_pair(sec_pair *p) { if (!sec_random(p->secret, SEC_KEY)) { crypto_wipe(p, sizeof *p); return 0; } crypto_x25519_public_key(p->pub, p->secret); return 1; }

static void put64le(uint8_t *b, uint64_t v) { for (int i = 0; i < 8; ++i) b[i] = (uint8_t)(v >> (8 * i)); }
static uint64_t get64le(const uint8_t *b) { uint64_t v = 0; for (int i = 7; i >= 0; --i) v = v << 8 | b[i]; return v; }

void sec_cookie(uint8_t out[SEC_COOKIE], const uint8_t secret[SEC_KEY], const void *address, size_t n, const uint8_t guest[SEC_KEY]) {
  crypto_blake2b_ctx c; crypto_blake2b_keyed_init(&c, SEC_COOKIE, secret, SEC_KEY);
  crypto_blake2b_update(&c, address, n); crypto_blake2b_update(&c, guest, SEC_KEY); crypto_blake2b_final(&c, out);
}

int sec_session_make(sec_session *s, const sec_pair *mine, const uint8_t theirs[SEC_KEY], uint64_t room, int host) {
  static const uint8_t none[SEC_KEY]; uint8_t shared[SEC_KEY], k[64], r[8]; crypto_blake2b_ctx c;
  memset(s, 0, sizeof *s);
  crypto_x25519(shared, mine->secret, theirs);
  if (!crypto_verify32(shared, none)) { crypto_wipe(shared, sizeof shared); return 0; }       /* a key made so that the result is known */
  put64le(r, room);
  crypto_blake2b_init(&c, sizeof k);
  crypto_blake2b_update(&c, (const uint8_t *)"TboiDroid Duo session 2", 23);
  crypto_blake2b_update(&c, shared, sizeof shared); crypto_blake2b_update(&c, r, 8);
  crypto_blake2b_update(&c, host ? mine->pub : theirs, SEC_KEY); crypto_blake2b_update(&c, host ? theirs : mine->pub, SEC_KEY);
  crypto_blake2b_final(&c, k);
  memcpy(host ? s->out : s->in, k, 32); memcpy(host ? s->in : s->out, k + 32, 32);
  crypto_blake2b_init(&c, SEC_ID); crypto_blake2b_update(&c, (const uint8_t *)"id", 2); crypto_blake2b_update(&c, k, sizeof k); crypto_blake2b_final(&c, s->id);
  s->open = 1; crypto_wipe(shared, sizeof shared); crypto_wipe(k, sizeof k); return 1;
}
static void confirm_of(const uint8_t key[SEC_KEY], uint8_t mac[SEC_MAC]) { crypto_blake2b_keyed(mac, SEC_MAC, key, SEC_KEY, (const uint8_t *)"the room is here", 16); }
void sec_confirm(const sec_session *s, uint8_t mac[SEC_MAC]) { confirm_of(s->out, mac); }
int sec_confirmed(const sec_session *s, const uint8_t mac[SEC_MAC]) { uint8_t m[SEC_MAC]; confirm_of(s->in, m); return !crypto_verify16(m, mac); }

size_t sec_seal(sec_session *s, const uint8_t head[5], const void *in, size_t n, uint8_t *out, size_t cap) {
  uint8_t nonce[24] = {0};
  if (!s->open || cap < SEC_OVER || n > cap - SEC_OVER || s->sent == UINT64_MAX) return 0;
  memcpy(out, head, 5); memcpy(out + 5, s->id, SEC_ID); put64le(out + 5 + SEC_ID, ++s->sent); put64le(nonce, s->sent);
  crypto_aead_lock(out + SEC_HEAD, out + SEC_HEAD + n, s->out, nonce, out, SEC_HEAD, in, n);
  return n + SEC_OVER;
}
long sec_open(sec_session *s, const uint8_t *in, size_t n, uint8_t *out, size_t cap) {
  uint8_t nonce[24] = {0};
  if (!s->open || n < SEC_OVER || n - SEC_OVER > cap || memcmp(in + 5, s->id, SEC_ID)) return -1;
  uint64_t k = get64le(in + 5 + SEC_ID); size_t m = n - SEC_OVER; const uint64_t W = 1024;
  if (!k || (k <= s->top && (s->top - k >= W || (s->seen[k / 64 % 16] >> (k % 64) & 1u)))) return -1;
  put64le(nonce, k);
  if (crypto_aead_unlock(out, in + n - SEC_MAC, s->in, nonce, in, SEC_HEAD, in + SEC_HEAD, m)) return -1;
  if (k > s->top) {                                        /* only now: a false one must not move the window */
    if (k - s->top >= W) memset(s->seen, 0, sizeof s->seen); else for (uint64_t i = s->top + 1; i <= k; ++i) s->seen[i / 64 % 16] &= ~(1ull << (i % 64));
    s->top = k;
  }
  s->seen[k / 64 % 16] |= 1ull << (k % 64); return (long)m;
}
