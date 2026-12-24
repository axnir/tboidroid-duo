/* TboiDroid Duo, Copyright (C) 2026 espi0207 <https://github.com/espi0207/tboidroid-duo>
 * SPDX-License-Identifier: GPL-3.0-only */
/* TboiDroid Duo: what goes between two players, closed. (duo_secure.c)
 *
 * The one who comes in makes a key pair for the occasion, the room has another one, and from both come the keys of the
 * session (X25519, BLAKE2b). Each packet is then encrypted and signed with ChaCha20-Poly1305 and numbered, so nobody on
 * the way can read it, change it, repeat it or send one in somebody else's name. The primitives are Monocypher's.
 *
 * Before spending anything on somebody, the room makes them show that they are where they say (a cookie), and no answer to
 * a stranger is longer than the question: the port is of no use for flooding somebody else.
 *
 * Whose room it is: for a far friend the meeting place gives the room's public key, and only that one is taken. On the same
 * network nobody can vouch for it: whoever controls that network could stand in the middle from the start, and nobody else. */
#ifndef DUO_SECURE_H
#define DUO_SECURE_H
#include <stddef.h>
#include <stdint.h>

enum { SEC_KEY = 32, SEC_COOKIE = 16, SEC_ID = 8, SEC_MAC = 16, SEC_HELLO = 128, SEC_HEAD = 5 + SEC_ID + 8, SEC_OVER = SEC_HEAD + SEC_MAC, SEC_CONFIRM = 5 + SEC_ID + SEC_MAC };

typedef struct { uint8_t secret[SEC_KEY], pub[SEC_KEY]; } sec_pair;
typedef struct {
  uint8_t id[SEC_ID], out[SEC_KEY], in[SEC_KEY];
  uint64_t sent, top, seen[16];                            /* the last 1024 numbers that came in */
  int open;
} sec_session;

int sec_random(void *p, size_t n);                         /* 1: done. Never goes on without it */
int sec_make_pair(sec_pair *p);
void sec_wipe(void *p, size_t n);
int sec_same(const uint8_t *a, const uint8_t *b, size_t n);        /* in the same time whatever they are; n: 16, 32 */

void sec_cookie(uint8_t out[SEC_COOKIE], const uint8_t secret[SEC_KEY], const void *address, size_t n, const uint8_t guest[SEC_KEY]);
/** Both sides make the same session, `host` says which one this is. 0: the other's key is not a valid one. */
int sec_session_make(sec_session *s, const sec_pair *mine, const uint8_t theirs[SEC_KEY], uint64_t room, int host);
/** The proof that the room has the key it says, for the guest. */
void sec_confirm(const sec_session *s, uint8_t mac[SEC_MAC]);
int sec_confirmed(const sec_session *s, const uint8_t mac[SEC_MAC]);

/** `head`: the 5 bytes every packet begins with. How many bytes were written, or 0. */
size_t sec_seal(sec_session *s, const uint8_t head[5], const void *in, size_t n, uint8_t *out, size_t cap);
/** The whole packet as it came. How many bytes were inside, or -1: not theirs, changed on the way, or repeated. */
long sec_open(sec_session *s, const uint8_t *in, size_t n, uint8_t *out, size_t cap);
#endif
