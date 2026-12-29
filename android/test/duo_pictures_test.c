/* the pictures of a room kept for the next one (duo_pictures.h) */
#include <stdio.h>
#include <stdlib.h>
#include "../duo_pictures.h"
static int bad, n;
static void is(const char *what, long got, long want) { ++n; if (got != want) { ++bad; printf("BAD    %s: %ld, not %ld\n", what, got, want); } }
static uint8_t *pic(uint32_t bytes, int k) { static uint8_t b[8 << 20]; for (uint32_t i = 0; i < bytes; ++i) b[i] = (uint8_t)(i * 7u + (uint32_t)k * 31u); return b; }
static duo_pic_key key(uint32_t id, uint32_t bytes) { duo_pic_key k; memset(&k, 0, sizeof k); k.entry = 0x1000u + id * 24u; k.record[1] = id * 0x9e3779b1u; k.w = 256; k.h = bytes / 1024u; return k; }
static void load(uint32_t id, uint32_t bytes) { duo_pic_key k = key(id, bytes); if (!duo_pic_get(&k, bytes)) duo_pic_put(&k, pic(bytes, (int)id), bytes); }
static int has(uint32_t id, uint32_t bytes) { duo_pic_key k = key(id, bytes); const uint8_t *p = duo_pic_get(&k, bytes); return p ? !memcmp(p, pic(bytes, (int)id), bytes) ? 1 : -1 : 0; }
int main(void) {
  const uint32_t M = 1u << 20;
  is("nothing yet", has(1, M), 0);
  load(1, M); is("seen once: not kept", has(1, M), 0); is("  and takes no memory", (long)duo_pic_bytes(), 0);
  load(1, M); is("twice: kept, the same", has(1, M), 1);
  { duo_pic_key k = key(1, M); k.record[2] = 5; is("the same place with another record is another picture", duo_pic_get(&k, M) != NULL, 0);
    k = key(1, M); k.flags = 8; is("  or with other colours", duo_pic_get(&k, M) != NULL, 0); k = key(1, M); is("  or another size", duo_pic_get(&k, M / 2) != NULL, 0); }
  for (uint32_t i = 2; i <= 40; ++i) { load(i, M); load(i, M); has(1, M); }
  is("never more than it may", duo_pic_bytes() <= DUO_PIC_MOST, 1); is("the one in use stays", has(1, M), 1); is("  the last too", has(40, M), 1); is("  the oldest goes", has(2, M), 0);
  load(50, DUO_PIC_MOST / 4 + 1024); load(50, DUO_PIC_MOST / 4 + 1024); is("a huge one is not kept", has(50, DUO_PIC_MOST / 4 + 1024), 0);
  srand(7); int wrong = 0; for (int i = 0; i < 20000; ++i) { uint32_t id = (uint32_t)(rand() % 300) + 100u, b = (id % 37u + 1u) * 1024u; if (has(id, b) < 0) ++wrong; load(id, b); if (duo_pic_bytes() > DUO_PIC_MOST) ++wrong; }
  is("20000 at random: never another one's", wrong, 0);
  { duo_pic_key k = key(700, M); load(700, M); load(700, M); duo_pic *p = duo_pic_find(&k, M); is("its small form is not known", p->coded, 0);
    duo_pic_code_put(p, pic(5000, 9), 5000, 1); is("  now it is", p->coded, 1); is("  the same", !memcmp(p->code, pic(5000, 9), 5000) && p->codelen == 5000 && p->gray == 1, 1); size_t was = duo_pic_bytes();
    duo_pic_code_put(p, NULL, 0, 0); is("  known once: it stays", p->coded == 1 && duo_pic_bytes() == was, 1);
    k = key(701, M); load(701, M); load(701, M); p = duo_pic_find(&k, M); duo_pic_code_put(p, NULL, 0, 0); is("one that does not get small", p->coded, 2);
    for (uint32_t i = 800; i < 840; ++i) { k = key(i, M); load(i, M); load(i, M); p = duo_pic_find(&k, M); duo_pic_code_put(p, pic(M / 2, (int)i), M / 2, 0); if (duo_pic_bytes() > DUO_PIC_MOST || duo_pic_find(&k, M) != p) ++wrong; } is("with them, never more than it may, and never without the one at hand", wrong, 0); }
  duo_pic_clear(); is("cleared", (long)duo_pic_bytes(), 0); is("  really", has(1, M), 0);
  printf(bad ? "duo_pictures_test: %d BAD of %d\n" : "duo_pictures_test: ok, %d checks\n", bad ? bad : n, n); return bad != 0;
}
