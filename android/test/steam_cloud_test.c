/* TboiDroid Duo, Copyright (C) 2026 espi0207 <https://github.com/espi0207/tboidroid-duo>
 * SPDX-License-Identifier: GPL-3.0-only */
/* steam_cloud_test <port> <how>: Steam's cloud, against fake_steam.py */
#include "../steam/steam_cloud.h"
#define main other_main
#include "steam_link_test.c"
#undef main
static int bad; static void is(const char *w, long a, long b) { if (a != b) { bad++; printf("BAD  %s: %ld, not %ld\n", w, a, b); } }
static const isaac_cloud_file *find(const char *n, int *count) { const isaac_cloud_file *l; *count = steam_cloud_list(&l); for (int i = 0; i < *count; ++i) if (!strcmp(l[i].name, n)) return l + i; return NULL; }
int main(int c, char **v) {
  (void)c; port = atoi(v[1]); const char *how = v[2]; int n, noise = !strncmp(how, "noise", 5); const uint8_t *b; size_t len; const char *A = "rep+persistentgamedata1.dat", *B = "rep+gamestate1.dat";
  int s = steam_cloud_open(250900, 76561190000000001ull, "a.fake.token");
  if (noise) { if (!s) { static uint8_t x[70000]; find(A, &n); steam_cloud_get(A, &b, &len); steam_cloud_put(B, x, sizeof x); steam_cloud_delete(B); steam_cloud_close(); } return 0; }
  is("open", s, !strcmp(how, "refused") ? STEAM_CLOUD_SIGN_IN_AGAIN : !strcmp(how, "notowned") ? STEAM_CLOUD_NOT_OWNED : STEAM_CLOUD_OPEN);
  if (!s) {
    const isaac_cloud_file *f = find(A, &n); is("files", n, !strcmp(how, "many") ? 132 : 2); is("ours is there", f != NULL, 1); if (f) is("its size", f->size, 10256);
    is("get", steam_cloud_get(A, &b, &len), 0); is("length", (long)len, 10256); is("bytes", b && !memcmp(b, "ISAACNGSAVE09R  ", 16) && b[10255] == 255, 1);
    is("get one that is not there", steam_cloud_get("rep+no.dat", &b, &len), -1);
    static uint8_t x[70000]; for (size_t i = 0; i < sizeof x; ++i) x[i] = (uint8_t)(i * 7);
    is("put a new one", steam_cloud_put(B, x, sizeof x), 0); f = find(B, &n); is("  it is there", f && f->size == sizeof x, 1); is("  the same", !steam_cloud_get(B, &b, &len) && len == sizeof x && !memcmp(b, x, len), 1);
    is("put it again", steam_cloud_put(B, x, sizeof x), 0); x[5] ^= 1; is("put another over it", steam_cloud_put(B, x, sizeof x), 0); is("  the new one", !steam_cloud_get(B, &b, &len) && !memcmp(b, x, len), 1);
    is("delete", steam_cloud_delete(B), 0); is("  it is gone", find(B, &n) == NULL, 1); is("delete one that is not there", steam_cloud_delete(B), 0);
    steam_cloud_close(); is("closed: nothing answers", steam_cloud_list(&f), -1);
    is("open again", steam_cloud_open(250900, 76561190000000001ull, "a.fake.token"), 0); steam_cloud_close();
  }
  printf("%s  cloud %s\n", bad ? "BAD" : "good", how); return bad != 0;
}
