/* TboiDroid Duo, Copyright (C) 2026 espi0207 <https://github.com/espi0207/tboidroid-duo>
 * SPDX-License-Identifier: GPL-3.0-only
 * A mod's files are read when the game asks for them (isaac_fs_seed_from), and what is written to one is kept where it was before.
 * Built by run.sh around host_shims_fs.c as build_android.py leaves it; what is not reached here is left unresolved. */
#include FS_C
#include <stdio.h>
static int wrong, n, reads; static char asked[300], kept_key[300], kept_src[300];
static void is(const char *what, long got, long want) { ++n; if (got != want) { ++wrong; printf("FAIL %s: %ld, not %ld\n", what, got, want); } }
static int reader(const char *src, uint8_t *dst, uint32_t len) { ++reads; snprintf(asked, sizeof asked, "%s", src); if (strstr(src, "gone")) return 0; memset(dst, 'm', len); return 1; }
static int persist(const char *key, const char *src, const uint8_t *data, uint32_t len) { (void)data; (void)len; snprintf(kept_key, sizeof kept_key, "%s", key); snprintf(kept_src, sizeof kept_src, "%s", src); return 1; }
static int removed(const char *key, const char *src) { return persist(key, src, NULL, 0); }
void isaac_log(const char *f, ...) { (void)f; }
int main(void) {
  const char *K = "c:/isaac/mods/One/main.lua"; const uint8_t *d = NULL; uint32_t len = 0;
  isaac_fs_set_lazy_reader(reader); isaac_fs_set_persist_hooks(persist, removed);
  is("a mod's file", isaac_fs_seed_from(K, "/data/x/mods/One/main.lua", 5), 1); is("nothing is read yet", reads, 0);
  is("asked for", isaac_fs_read_whole(K, &d, &len), 1); is("  whole", len, 5); is("  its bytes", d && d[0] == 'm' && d[4] == 'm', 1); is("  from where it is", strcmp(asked, "/data/x/mods/One/main.lua"), 0);
  isaac_fs_read_whole(K, &d, &len); is("read once", reads, 1);
  fs_entry *e = fs_find("c:/isaac/mods/one/main.lua"); is("it is in the table", e != NULL, 1); if (!e) return 1;
  fs_persist(e); is("written: kept by its name in the game", strcmp(kept_key, e->key), 0); is("  and not where the mod is", strcmp(kept_src, ""), 0);
  strcpy(kept_src, "?"); fs_unpersist(e); is("deleted: the same", strcmp(kept_src, ""), 0);
  is("one of the game's own", isaac_fs_seed_lazy("resources/A.txt", 3), 1); e = fs_find("c:/isaac/resources/a.txt"); if (e) fs_persist(e); is("  is kept as always", strcmp(kept_src, "resources/A.txt"), 0);
  isaac_fs_seed_from("c:/isaac/mods/one/b.txt", "/data/b", 3); isaac_fs_seed_lazy("c:/isaac/mods/one/b.txt", 3); e = fs_find("c:/isaac/mods/one/b.txt"); fs_persist(e); is("put again as the game's", strcmp(kept_src, "c:/isaac/mods/one/b.txt"), 0);
  isaac_fs_seed_from("c:/isaac/mods/one/c.txt", "/data/gone", 3); is("one that is no longer there", isaac_fs_read_whole("c:/isaac/mods/one/c.txt", &d, &len) ? len : 0, 0);
  printf("duo_mod_files_test: %s, %d checks\n", wrong ? "FAILED" : "ok", n); return wrong != 0;
}
