#!/usr/bin/env python3
"""Build the Android aarch64 port of the recompiled Repentance+ (M3).

Compiles the already-lifted C (the browsing-of-isaac lift from erofey88's
source release, prepared under build/isaac-work/out/browsing-native by the
M2 darkos build) with the Android NDK, plus the Android platform layer in
android/ (ANativeWindow+EGL/GLES3 window, OpenAL Soft OpenSL audio, touch
controls, gamepad/keyboard), links libisaac.so against an OpenAL Soft built
for Android, then packages a minimal APK (aapt2 + d8 + apksigner, no Gradle).

Inputs (produced by the M2 build, already on disk):
  build/isaac-work/out/browsing-native/{src,lua-5.3.3,lift-hooked}
  build/isaac-work/upstream/output/recomp/lift/gu
  src/erofey88/sources/isaac-switch-native/host/native
  android/vendor/openal-soft-1.24.3/build-android/libopenal.so

Outputs:
  android/build/libisaac.so
  android/build/tboi-recomp-debug.apk
"""
from __future__ import annotations

import argparse
import concurrent.futures as cf
import hashlib
import json
import os
import re
import shutil
import subprocess
import sys
import time
import zipfile
from pathlib import Path

AND = Path(__file__).resolve().parent
ROOT = AND.parent
NDK = Path(os.environ.get("ANDROID_NDK", str(Path.home() / "Android/ndk/29.0.14206865")))
SDK = Path(os.environ.get("ANDROID_HOME", str(Path.home() / "Android")))
API = 30          # the minSdkVersion: what a newer Android brings must not compile, or the library will not load on this one
CC = NDK / "toolchains/llvm/prebuilt/linux-x86_64/bin" / f"aarch64-linux-android{API}-clang"
ANDROID_JAR = SDK / os.environ.get("ANDROID_PLATFORM", "platforms/android-37.0") / "android.jar"
BUILD_TOOLS = SDK / os.environ.get("ANDROID_BUILD_TOOLS", "build-tools/37.0.0")

BN = ROOT / "build/isaac-work/out/browsing-native"
GU = ROOT / "build/isaac-work/upstream/output/recomp/lift/gu"
HOST = ROOT / "src/erofey88/sources/isaac-switch-native/host"
OPENAL_DIR = AND / "vendor/openal-soft-1.24.3"
OPENAL_BUILD = OPENAL_DIR / "build-android"
LUA = BN / "lua-5.3.3"

# --jit: without any of the game's code; the player's own program is translated on the device (android/jit, traductor/)
JIT = "--jit" in sys.argv
TRAD = Path(os.environ.get("TRADUCTOR", str(ROOT / "translator"))) / "target/aarch64-linux-android/release/libtrad.a"
# --game <version> (with --jit): the library for another version of the game. The sources are written with the places of
# 1.9.7.20; versions/<version>.json says where each of them is in that one.
GAME = sys.argv[sys.argv.index("--game") + 1] if "--game" in sys.argv else ""
OUT = AND / (("build-jit" + ("-" + GAME if GAME else "")) if JIT else "build")
LIB = "isaac" + ("-" + GAME if GAME else "")
OBJ = OUT / "obj"

LUA_CORE = ("lapi lcode lctype ldebug ldo ldump lfunc lgc llex lmem lobject lopcodes "
            "lparser lstate lstring ltable ltm lundump lvm lzio lauxlib lbaselib "
            "lbitlib lcorolib ldblib liolib lmathlib loslib lstrlib ltablib lutf8lib "
            "loadlib linit").split()

STEAM_SOURCES = {"native_steamcm.c", "native_steamproto.c",
                 "native_steamauth.c", "native_qr.c", "native_sha1.c", "native_zip.c"}
SKIP_NATIVE = {"native_window.c", "native_window_sdl.c", "native_lua_state.c"} | STEAM_SOURCES

COMMON = ["-fno-strict-aliasing", "-fwrapv", "-DRECOMP_MEM_IDENTITY=0",
          "-DRECOMP_MEM_CHECK=0", "-DISAAC_NATIVE=1"] + (["-DDUO_JIT=1", "-DDUO_STEAM=1", "-ffunction-sections", "-fdata-sections", "-fvisibility=hidden"] if JIT else [])

INC = (["-I", str(AND / "jit")] if JIT else []) + ["-I", str(AND),
       "-I", str(HOST / "native/compat"),
       "-I", str(HOST / "native"),
       "-I", str(BN / "src/scripts/recomp/host/include"),
       "-I", str(BN / "src/scripts/recomp/host/generated"),
       "-I", str(BN / "src/scripts/recomp/lift"),
       "-I", str(GU),
       "-I", str(LUA),
       "-I", str(OPENAL_DIR / "include")]

HOST_FLAGS = ["-include", str(AND / "duo_backtrace.h"), "-std=gnu11", "-O2", "-ffp-contract=off", "-fPIC", "-DNDEBUG", "-DISAAC_NATIVE_GL=1",
              "-DISAAC_NO_STEAM=1", "-D_REENTRANT", "-D_GNU_SOURCE",
              "-Wall", "-Wno-unused-parameter", "-Wno-unused-function"] + COMMON + INC
# Steam Cloud transport (CM websocket + sync engine): same flags, but without
# ISAAC_NO_STEAM so the files are compiled as the real transport.
STEAM_FLAGS = [f for f in HOST_FLAGS if not f.startswith("-DISAAC_NO_STEAM")]
LUA_FLAGS = ["-std=gnu99", "-DLUA_USE_POSIX", "-DLUA_USE_LONGJMP", "-w", "-O2", "-fPIC"] + COMMON
# musl's sines and logarithms, the same to the last bit on every device (android/libm)
LIBM = ("sin", "cos", "tan", "atan", "atan2", "asin", "acos", "exp", "log", "log10", "pow") if JIT else ()
LIBM_FLAGS = ["-std=gnu11", "-O2", "-ffp-contract=off", "-fno-builtin", "-U__FP_FAST_FMA", "-fPIC", "-w", "-include", AND / "libm/duo_libm.h", "-I", AND / "libm"]
LIFT_FLAGS = ["-std=gnu11", "-w", "-O2", "-ffp-contract=off", "-DNDEBUG", "-fPIC"] + COMMON + INC


def retarget(text, name, table):
    """A source with the places of the game (addresses, and the fields of its structures that moved) of another version."""
    at, fields = table["addresses"], table["fields"].get(name, {})

    def sub(m):
        digits = m.group(2).lower()
        if len(digits) >= 6:
            new = at.get(digits[-6:]) if not digits[:-6].strip("0") else None
        else:
            new = fields.get(digits.lstrip("0"))
        return m.group(1) + (new.rjust(len(digits), "0") if new else m.group(2)) + m.group(3)
    text = re.sub(r"\b(0[xX])([0-9a-fA-F]{2,8})([uU]?)\b", sub, text)
    return re.sub(r"\b(sub_00)([0-9a-f]{6})()\b", sub, text)


def for_game(units):
    """The same units, from copies made for GAME, with their headers."""
    table = json.loads((AND / "versions" / (GAME + ".json")).read_text())
    inc, src = OUT / "game-include", OUT / "game-src"
    for d in (inc, src):
        d.mkdir(parents=True, exist_ok=True)

    def put(dst, t):
        if not dst.exists() or dst.read_text() != t:
            dst.write_text(t)
    for h in (BN / "src/scripts/recomp/host/include/isaac_host.h", AND / "jit/dispatch_tbl.h"):
        put(inc / h.name, retarget(h.read_text(), h.name, table))
    # a place of the game that the table does not know would be a wrong one in this version, and nothing would tell: stop
    known, unknown = set(table["addresses"]) | set(table["leave"]), []
    lo, hi = 0x401000, 0xCC3000
    out = []
    for s, flags, prefix in units:
        t = s.read_text(errors="surrogateescape")
        n = retarget(t, s.name, table) if prefix in ("host_", "native_", "android_", "lift_") and s.name != "native_launcher.c" else t
        if prefix in ("host_", "native_", "android_", "lift_") and s.name not in ("native_launcher.c", "missing_fns.c"):
            code = re.sub(r"/\*.*?\*/|//[^\n]*|\"(?:\\.|[^\"\\\n])*\"", " ", t, flags=re.S)
            unknown += [f"{s.name}: 0x{a}" for a in re.findall(r"\b(?:0[xX]0*|sub_00)([0-9a-fA-F]{6})[uU]?\b", code)
                        if lo <= int(a, 16) < hi and a.lower() not in known]
        if n != t:
            put(src / (prefix + s.name), n)
            # the file keeps its name for the object; what it includes from beside it is still found
            flags = ["-I", str(inc)] + flags + ["-I", str(s.parent)]
            out.append((src / (prefix + s.name), flags, ""))
        else:
            out.append((s, (["-I", str(inc)] + flags) if prefix in ("host_", "native_", "android_", "lift_") else flags, prefix))
    if unknown:
        raise SystemExit(f"places of the game that versions/{GAME}.json does not have: " + ", ".join(sorted(set(unknown))))
    return out


def run(cmd, **kw):
    r = subprocess.run([str(c) for c in cmd], capture_output=True, text=True, **kw)
    return r


def sha_key(cmd) -> str:
    return hashlib.sha256(" ".join(str(c) for c in cmd).encode()).hexdigest()[:16]


def fresh(obj) -> bool:
    """Whether obj is newer than all that it was made from, headers too: the compiler writes them down (-MMD)."""
    dep = obj.with_suffix(".d")
    if not (obj.exists() and dep.exists()):
        return False
    made = obj.stat().st_mtime
    names = dep.read_text().split(":", 1)[1].replace("\\\n", " ").replace("\\ ", "\0").split()
    return all((f := Path(n.replace("\0", " "))).exists() and f.stat().st_mtime <= made for n in names)


def compile_jobs(jobs, nproc):
    failed = []
    t0 = time.time()

    def one(job):
        src, obj, key, cmd = job
        r = run(cmd)
        if r.returncode == 0:
            obj.with_suffix(".key").write_text(key)
        return src, obj, r

    with cf.ThreadPoolExecutor(max_workers=nproc) as ex:
        for src, obj, r in ex.map(one, jobs):
            if r.returncode:
                failed.append((src, r.stderr))
    return failed, time.time() - t0


def _duo_skip(va, ret_bytes, lo=0x9bbb04, hi=0x9bc4df, flag="isaac_duo_hide_pickups"):
    """At the top of lifted sub_<va>: while the panel is up, a call from the top HUD's pickup counter section
    (0x9bbb04-0x9bc4df of sub_009bb510: six blocks of "%02d" -> icon -> text, for coins, bombs, keys...) does
    nothing, returning exactly as the function's own `ret <n>` would. Calls from anywhere else are untouched.
    lo/hi: the range of return addresses (call sites) that are skipped; flag: the variable that says when."""
    head = f"void sub_{va}(CpuState *restrict s) {{\n"
    return (head,
            f"extern volatile int {flag};\n" + head +
            f"  if ({flag}) {{ uint32_t duo_ra = MEMR32(s->ESP);\n"
            f"    if (duo_ra >= 0x{lo:x}u && duo_ra < 0x{hi:x}u) {{"
            f" s->EIP = duo_ra; s->ESP += {4 + ret_bytes}u; return; }} }}\n")


# Isaac Duo: with the lower-screen panel showing coins, bombs and keys, the top screen's HUD stops drawing them.
# sub_009bb510 renders the player HUD; its pickup counters are the section that uses the "%02d" format (0xba2498).
# There the sprite renders (sub_0040b2f0 / sub_0040b390, ret 0xc) and the font draws (sub_00a34d10, ret 0x1c) are
# skipped; everything else (hearts, items, minimap, other callers) draws as always.
_DUO_TEXT = "  { extern uint32_t isaac_duo_text(uint32_t, uint32_t); ESI = isaac_duo_text(EAX, ESI); }\n"
DUO_LIFT_PATCHES = {
    "lifted_000.c": [_duo_skip("0040b2f0", 0xc), _duo_skip("0040b390", 0xc)],
    # (and StringTable's two getters, 0xa40a.. and 0xa40c80: a text with no translation falls back to English instead
    # of reading "StringTable::UntranslatedString"; isaac_duo_text, android_jni.c)
    "lifted_033.c": [_duo_skip("00a34d10", 0x1c),
                     ("  RECOMP_VA(0xa40b86u);\n", _DUO_TEXT + "  RECOMP_VA(0xa40b86u);\n"),
                     ("  RECOMP_VA(0xa40df1u);\n", _DUO_TEXT + "  RECOMP_VA(0xa40df1u);\n")],
    # and the minimap: sub_009a5b90 draws it (the "Frame" animation of minimap2.anm2, its surface, the rooms);
    # only the HUD's own call (0x9bb7f0, returning to 0x9bb7f5) is skipped; the map button's enlarged map goes with it
    # (the floor map is on the lower screen then)
    # and the boss's bar, the game's own (sub_009a2c60, the HUD's call at 0x9bb789), while the lower screen has the
    # boss's page up (isaac_duo_hide_boss)
    "lifted_030.c": [_duo_skip("009a5b90", 0, 0x9bb7f5, 0x9bb7f6),
                     _duo_skip("009a2c60", 4, 0x9bb78e, 0x9bb78f, "isaac_duo_hide_boss")],
    # and the things in hand: of the player's HUD (sub_009be740) the active items, the trinkets and the pocket items;
    # the hearts and everything else stay
    "lifted_022.c": [_duo_skip("0084de60", 0x18, 0x9be740, 0x9bf16f, "isaac_duo_hide_hands"),
                     _duo_skip("0084fa90", 0x14, 0x9be740, 0x9bf16f, "isaac_duo_hide_hands"),
                     _duo_skip("0084fc60", 0xc, 0x9be740, 0x9bf16f, "isaac_duo_hide_hands")],
    # the archives' name hash (sub_00a2f730, ECX = full path): a translated menu that is older than the game it is in
    # gets a key no archive has, so the game goes on to its own (isaac_duo_old_file, android_jni.c)
    "lifted_032.c": [("void sub_00a2f730(CpuState *restrict s) {\n",
                      "extern int isaac_duo_old_file(uint32_t);\nvoid sub_00a2f730(CpuState *restrict s) {\n"
                      "  if (isaac_duo_old_file(s->ECX)) { s->EAX = 0xd00dd00du; s->EIP = MEMR32(s->ESP); s->ESP += 4u; return; }\n")],
    # and achievements with the port's own mods: sub_0096f5e0 is the game's "a mod holds achievements back" check
    # (17 callers: PersistentGameData's read-only flag, the crossed trophy on the HUD...). It tests the mod lists
    # (+0x4b6a8, then sub_00904440 over +0x2a990: any mod enabled) and, with a mod on, whether the file has earned it
    # (Game+0x26ad0 / +0x26599). When every mod turned on is one Isaac Duo brings (isaac_duo_only_bundled_mods,
    # android_jni.c) it answers as an unmodded game does: nothing held back (0x96f654, AL = 0).
    "lifted_028.c": [("  RECOMP_VA(0x96f5f9u);\n  u17c00_1 = (uint8_t)(!ZF);\n  if (u17c00_1) {\n    goto L_0096f65d;\n  }\n",
                      "  RECOMP_VA(0x96f5f9u);\n  { extern int isaac_duo_only_bundled_mods(void);\n"
                      "    if (isaac_duo_only_bundled_mods()) goto L_0096f654; }\n"
                      "  u17c00_1 = (uint8_t)(!ZF);\n  if (u17c00_1) {\n    goto L_0096f65d;\n  }\n"),
                     # and the language: Manager::SetLanguage (sub_0096a380) in this build sets English whatever it is
                     # asked, though the translations and the resources.<lang> folders are all still there. Before it
                     # mounts the language's folder (0x96a400) the player's choice goes in.
                     ("  RECOMP_VA(0x96a400u);\nL_0096a400: ;\n",
                      "  RECOMP_VA(0x96a400u);\nL_0096a400: ;\n"
                      "  { extern void isaac_duo_set_language(uint32_t); isaac_duo_set_language(ESI); }\n")],
}

# Host runtime sources, patched the same way. fs_free_entry rebuilt the whole name index (65,536 slots) for every file
# the game deletes, and with many mods it deletes thousands at boot. A dead entry can stay in the index: fs_find skips
# entries that are not live and compares the whole name. It is rebuilt once enough of them pile up.
DUO_HOST_PATCHES = {
    # Windows' own answers. The game asks "_fdclass(x) <= 0" for "is it a number like any other"; with 8 for zero, zero was
    # not one. And rand() gives the PC's numbers.
    "host_shims_forward.c": [
        ("    /* MSVC _FPCLASS-ish: 0 finite, 1 inf, 2 nan, 4 subnormal, 8 zero. */\n"
         "    cpu->EAX = (c == FP_NAN) ? 2u : (c == FP_INFINITE) ? 1u :\n               (c == FP_ZERO) ? 8u : (c == FP_SUBNORMAL) ? 4u : 0u;\n",
         "    cpu->EAX = (c == FP_NAN) ? 2u : (c == FP_INFINITE) ? 1u : (c == FP_ZERO) ? 0u : (c == FP_SUBNORMAL) ? 0xfffffffeu : 0xffffffffu;\n"),
        ("    cpu->EAX = (uint32_t)(rand() & 0x7FFF);   /* MSVC RAND_MAX is 0x7FFF */\n",
         "    extern uint32_t duo_rand_seed; duo_rand_seed = duo_rand_seed * 214013u + 2531011u; cpu->EAX = duo_rand_seed >> 16 & 0x7fffu;\n"),
        ("    srand(isaac_arg(cpu, 0));\n", "    { extern uint32_t duo_rand_seed; duo_rand_seed = isaac_arg(cpu, 0); }\n")],
    "host_shims_fs.c": [("    fs_hash_rebuild();                        /* deletes are rare; keep the index exact */\n",
                         "    { static unsigned dead; if (++dead >= FS_HASH / 16u) { dead = 0; fs_hash_rebuild(); } }\n"),
        # a file whose bytes are somewhere else on the disk, read the first time the game asks for them (the mods);
        # what the game writes to one is kept by its name in the game, never there
        ("    char    *src;             /* lazy entries: the seed path the loader reads */\n", "    char    *src;             /* lazy entries: the seed path the loader reads */\n    uint8_t  away;            /* src is only where to read it from */\n"),
        ("    const uint8_t *data = e->data ? e->data : empty;\n    int r = g_persist_hook", "    if (e->away) src = \"\";\n    const uint8_t *data = e->data ? e->data : empty;\n    int r = g_persist_hook"),
        ("    int r = g_unlink_hook ?", "    if (e->away) src = \"\";\n    int r = g_unlink_hook ?"),
        ("    e->size = len; e->cap = 0; e->lazy = 1;\n", "    e->size = len; e->cap = 0; e->lazy = 1; e->away = 0;\n"),
        ("/* Round 14f: _access() and friends ask whether a guest path exists. */\n",
         "int isaac_fs_seed_from(const char *path, const char *src, uint32_t len) {\n"
         "    fs_entry *e = isaac_fs_seed_lazy(path, len) ? fs_seed_entry(path) : NULL; char *own = e ? strdup(src) : NULL;\n"
         "    if (!own) return 0;\n    free(e->src); e->src = own; e->away = 1; return 1;\n}\n\n"
         "/* Round 14f: _access() and friends ask whether a guest path exists. */\n")],
    # one of the game's threads keeps its place between turns (duo_co.c)
    "host_shims_module.c": [
        ("static void slice_job(unsigned i, CpuState *restrict cpu) {\n",
         "static void slice_job(unsigned i, CpuState *restrict cpu) {\n"
         "    { extern int duo_co_is(uint32_t), duo_co_slice(CpuState *, uint32_t, uint32_t);\n"
         "      if (duo_co_is(g_thr[i].entry_arg)) {\n"
         "        g_slicing = 1; g_slice_cur = i; g_slice_cs_last = 0u; g_slice_cs_repeat = 0u; ++g_thr[i].slices;\n"
         "        int done = duo_co_slice(cpu, g_thr[i].entry, g_thr[i].entry_arg); g_slicing = 0;\n"
         "        if (done) { g_thr[i].retired = 1; if (g_thr[i].tobj && isaac_is_guest_va(g_thr[i].tobj + 0x20u)) *(uint8_t *)isaac_g(g_thr[i].tobj + 0x20u) = 1; }\n"
         "        return; } }\n"),
        ("        ++g_thr[g_slice_cur].yields;\n",
         "        ++g_thr[g_slice_cur].yields;\n        { extern int duo_co_in(void); extern void duo_co_yield(void); if (duo_co_in()) { g_slice_cs_last = 0u; g_slice_cs_repeat = 0u; duo_co_yield(); return; } }\n"),
        ("    isaac_threads_yield();\n    isaac_log(\"[isaac][k32] WaitForSingleObject(0x%08x, %s) on an unsignalled \"",
         "    { extern int duo_co_in(void); if (duo_co_in()) { for (uint32_t t = 0; ms == INFINITE || t < ms; t += 16u) { isaac_threads_yield(); o = obj_of(h); if (!o) { cpu->EAX = WAIT_FAILED; return; }\n"
         "        if (o->signaled) { if (!o->manual_reset) o->signaled = 0; cpu->EAX = WAIT_OBJECT_0; return; } } cpu->EAX = WAIT_TIMEOUT; return; } }\n"
         "    isaac_threads_yield();\n    isaac_log(\"[isaac][k32] WaitForSingleObject(0x%08x, %s) on an unsignalled \""),
        # what waits in the game's own thread for something that one holds gives it its turns
        ("void isaac_threads_yield(void) {\n",
         "static void slice_job(unsigned i, CpuState *restrict cpu);\n"
         "void duo_co_turn(CpuState *restrict cpu) { extern int duo_co_is(uint32_t); if (g_slicing || !cpu) return;\n"
         "    for (unsigned i = 0; i < g_thr_n; ++i) if (!g_thr[i].retired && duo_co_is(g_thr[i].entry_arg)) slice_job(i, cpu); }\n"
         "void isaac_threads_yield(void) {\n"),
    ] if JIT else [],
    # the game's functions that Lua calls run on the game's stack, under whoever called Lua, as on Windows: with a fixed place
    # for each, one that came back into itself through a mod wrote over its own frame (and a big one, over its neighbour's)
    "host_lua.c": [
        # what the mods ask the game most, done in C (duo_lua_fast.h)
        ("static lua_CFunction trampoline_for(uint32_t guest_va) {\n    if (!guest_va) return NULL;\n",
         "int duo_lua_looks_up(uint32_t va);\n"
         "static lua_CFunction g_looks_up;\n"
         "static int duo_look_up(lua_State *L) { int r = duo_fast_index(L); return r >= 0 ? r : g_looks_up(L); }\n"
         "void *duo_lua_object(uint32_t esp, uint32_t lua, int at, uint32_t of, uint32_t ours, int fixed_too) { return duo_object_at(esp, (lua_State *)isaac_gp(lua), at, isaac_gp(of), isaac_gp(ours), fixed_too); }\n"
         "static lua_CFunction trampoline_own(uint32_t guest_va);\n"
         "static lua_CFunction trampoline_for(uint32_t guest_va) {\n"
         "    lua_CFunction f = trampoline_own(guest_va);\n"
         "    if (f && duo_lua_looks_up(guest_va)) { g_looks_up = f; return duo_look_up; }\n"
         "    return f;\n}\n"
         "static lua_CFunction trampoline_own(uint32_t guest_va) {\n    if (!guest_va) return NULL;\n"),
        # the game asks for far more collecting than there is garbage (duo_lua_gc.h)
        ("LUA_SHIM(lua_gc)      { cpu->EAX = (uint32_t)lua_gc(", "extern int isaac_duo_lua_gc(lua_State *L, int what, int data);\nLUA_SHIM(lua_gc)      { cpu->EAX = (uint32_t)isaac_duo_lua_gc("),
        ("static int call_guest_cfunction(lua_State *L, unsigned slot) {\n",
         "#include \"duo_lua_fast.h\"\n#include \"duo_lua.h\"\n"
         "extern void isaac_guest_jmp_save(void *dst), isaac_guest_jmp_restore(const void *src); extern uint32_t g_guest_call_esp;\n"
         "void duo_place_keep(duo_place *p) { isaac_guest_jmp_save(p->jmp); p->call_esp = g_guest_call_esp; p->lua_esp = g_lua_esp; p->seh = isaac_r32(ISAAC_TEB_VA); }\n"
         "void duo_place_back(const duo_place *p) { isaac_guest_jmp_restore(p->jmp); g_guest_call_esp = p->call_esp; g_lua_esp = p->lua_esp; isaac_w32(ISAAC_TEB_VA, p->seh); }\n"
         "static int call_guest_cfunction(lua_State *L, unsigned slot) {\n"),
        ("    cpu.ESP = ISAAC_STACK_TOP_VA - 0x8000 - slot * 0x400;\n",
         "    cpu.ESP = g_lua_esp ? (g_lua_esp - 0x40u) & ~15u : ISAAC_STACK_TOP_VA - 0x60000u;\n"
         "    if (cpu.ESP < ISAAC_STACK_TOP_VA - ISAAC_STACK_SIZE + 0x8000u) return luaL_error(L, \"stack overflow\");\n"),
        ("#define LUA_SHIM(name) void imp_lua5_3_3r__##name(CpuState *restrict cpu)\n",
         "#define LUA_SHIM(name) static void duo_##name(CpuState *restrict cpu); \\\n"
         "    void imp_lua5_3_3r__##name(CpuState *restrict cpu) { uint32_t was = g_lua_esp; g_lua_esp = cpu->ESP; duo_##name(cpu); g_lua_esp = was; } \\\n"
         "    static void duo_##name(CpuState *restrict cpu)\n"),
    ] if JIT else [],
    # a picture is kept small in one go, not measured first and then done (duo_pixels.h, issue #16)
    "host_gl_lazy.c": [
        ("#include <string.h>\n\n#define LAZY_TEXTURE_2D", "#include <string.h>\n#include \"duo_pixels.h\"\n" + ("int duo_pic_code(const uint8_t *, uint32_t, const uint8_t **, size_t *, int *); void duo_pic_code_is(const uint8_t *, uint32_t, const uint8_t *, size_t, int);\n" if JIT else
         "#define duo_pic_code(...) 0\n#define duo_pic_code_is(...) ((void)0)\n") + "\n#define LAZY_TEXTURE_2D"),
        ("    int gray = isaac_lazy_gray(px, npix);\n", "    const uint8_t *kept = NULL; size_t len = 0; int gray = 0, known = duo_pic_code(px, npix, &kept, &len, &gray);     /* duo_pictures.h */\n"
         "    if (known == 2) { ++g_lazy_refused; return 0; }\n    if (!known) gray = isaac_lazy_gray(px, npix);\n"),
        ("    size_t len = isaac_lazy_encode(px, npix, gray, NULL);\n    if ((uint64_t)len * 2u > raw) { ++g_lazy_refused; return 0; }\n",
         "    static uint8_t *room; static size_t most;                  /* half the biggest picture so far; the room of a huge one goes back */\n"
         "    if (most > 0x200000u && raw / 2u <= 0x200000u) { free(room); room = NULL; most = 0; }\n"
         "    if (raw / 2u > most) { uint8_t *more = (uint8_t *)realloc(room, raw / 2u); if (!more) return 0; room = more; most = raw / 2u; }\n"
         "    if (!known) {\n        len = duo_code(px, npix, gray, room, raw / 2u);\n"
         "        duo_pic_code_is(px, npix, len == (size_t)-1 ? NULL : room, len, gray); kept = room;\n"
         "        if (len == (size_t)-1) { ++g_lazy_refused; return 0; }\n    }\n"),
        ("    isaac_lazy_encode(px, npix, gray, code);\n    isaac_lazy_tex_drop(name);\n", "    memcpy(code, kept, len);\n    isaac_lazy_tex_drop(name);\n"),
    ],
    # the vertices go with each drawing and not into a buffer the GPU is still reading (duo_vertices.h)
    "host_gl_clientarrays.c": [
        ("static void ensure_buffers(void) {\n", "#include \"duo_vertices.h\"\nstatic void ensure_buffers(void) {\n    if (duo_vertices()) return;\n"),
        ("    glBindBuffer(target, r->buf);\n    if (r->cap < need) {",
         "    if (duo_vertices()) {\n        if (target != GL_ARRAY_BUFFER && g_bound_ibo) glBindBuffer(target, 0);\n        return duo_vertices_put(target != GL_ARRAY_BUFFER, src, bytes);\n    }\n"
         "    glBindBuffer(target, r->buf);\n    if (r->cap < need) {"),
        ("(const void *)(uintptr_t)(at + (a->client_ptr - base)));", "duo_vertices_at(0, at + (a->client_ptr - base)));"),
        ("        glBufferSubData(GL_ARRAY_BUFFER, (GLintptr)(at + off), (GLsizeiptr)bytes,\n",
         "        if (duo_vertices()) duo_vertices_write(0, at + off, isaac_g(a->client_ptr), bytes);\n        else glBufferSubData(GL_ARRAY_BUFFER, (GLintptr)(at + off), (GLsizeiptr)bytes,\n"),
        ("(const void *)(uintptr_t)(at + off));", "duo_vertices_at(0, at + off));"),
        ("        else g_idx_valid = 0;\n    }\n", "        else g_idx_valid = 0;\n        if (duo_vertices()) g_idx_valid = 0, g_bound_ibo = 0;     /* nothing of them stays */\n    }\n"),
        ("glDrawElements(mode, count, type, (const void *)(uintptr_t)iat);", "glDrawElements(mode, count, type, duo_vertices_at(1, iat));"),
    ],
    # a mod's screen effect written for a newer desktop GLSL: its words are changed for the ones here; and one that still is
    # no good leaves the picture as it was, instead of drawing it with whatever program came before
    "host_gl_webgl.c": [("    glGetShaderiv(shader, GL_COMPILE_STATUS, &ok);\n    if (!ok) {\n        char buf[512];\n",
        "    glGetShaderiv(shader, GL_COMPILE_STATUS, &ok);\n    if (!ok) {\n"
        "        static const char words[] = \"#define texture texture2D\\n#define textureLod(s, p, l) texture2D(s, p)\\n#define round(x) floor((x) + 0.5)\\n#define trunc(x) (sign(x) * floor(abs(x)))\\n\";\n"
        "        char *again = (char *)malloc(strlen(body) + sizeof words + sizeof header); const GLchar *a = again;\n"
        "        if (again) {\n"
        "            strcpy(again, words); if (frag && body != src) strcat(again, header);\n"
        "            strcat(again, body); glShaderSource(shader, 1, &a, NULL); glCompileShader(shader); glGetShaderiv(shader, GL_COMPILE_STATUS, &ok); free(again);\n"
        "            if (ok) isaac_log(\"[isaac][gl] shader %u (%s): written for a desktop, put in order\", shader, frag ? \"fragment\" : \"vertex\");\n"
        "        }\n"
        "    }\n"
        "    if (!ok) {\n        char buf[512];\n"),
        ("        isaac_log(\"[isaac][gl]   source head: %.300s\", body);\n",
         "        isaac_log(\"[isaac][gl]   source head: %.300s\", body);\n"
         "        const GLchar *plain = frag ? \"precision highp float;\\nvarying lowp vec4 Color0;\\nvarying mediump vec2 TexCoord0;\\nuniform sampler2D Texture0;\\nvoid main(void) { gl_FragColor = Color0 * texture2D(Texture0, TexCoord0); }\\n\"\n"
         "            : \"attribute vec3 Position;\\nattribute vec4 Color;\\nattribute vec2 TexCoord;\\nvarying vec4 Color0;\\nvarying vec2 TexCoord0;\\nuniform mat4 Transform;\\nvoid main(void) { Color0 = Color; TexCoord0 = TexCoord; gl_Position = Transform * vec4(Position.xyz, 1.0); }\\n\";\n"
         "        glShaderSource(shader, 1, &plain, NULL); glCompileShader(shader);\n"),
    ] if JIT else [],
    "host_shims_forward.c": [("    sleep_yield_web(ms);                     /* interactive pacing (round 25) */\n",
                              "    sleep_yield_web(ms);                     /* interactive pacing (round 25) */\n    { extern void duo_co_turn(CpuState *restrict cpu); duo_co_turn(cpu); }\n")] if JIT else [],
    # playing together (duo_net.c): some of Steam's interfaces, and its callbacks, are answered there
    "host_shims_steam.c": [("    steam_build_context();\n    if (steam_slot_is_fake(slot)) {",
                            "    steam_build_context();\n"
                            # the daily run's tables (0xa9bc50 to 0xa9c3f0): the device's own, duo_board.c
                            "    { extern uint32_t duo_net_boards(uint32_t); uint32_t ra = isaac_r32(cpu->ESP); if (slot == 0x00c213c8u && ra >= 0x00a9bc50u && ra < 0x00a9c3f0u) { isaac_w32(slot, duo_net_boards(slot)); cpu->EAX = slot; return; } }\n"
                            "    { extern uint32_t duo_net_interface(uint32_t); uint32_t o = duo_net_interface(slot); if (o) { isaac_w32(slot, o); cpu->EAX = slot; return; } }\n    if (steam_slot_is_fake(slot)) {")] if JIT else [],
    # the game's window has the shape of the player's screen, "<w>x<h>" in ISAAC_DUO_VIEW: never smaller than the usual
    # 960x540, so the game's scale stays at 2 and what is left over shows more of the floor, as on a PC
    "host_shims_win.c": [("#define NATIVE_SURFACE_W 960\n#define NATIVE_SURFACE_H 540\n",
                          "int isaac_duo_view(int h) {\n"
                          "    static int v[2];\n"
                          "    if (!v[0]) {\n"
                          "        const char *e = getenv(\"ISAAC_DUO_VIEW\"); int a = 0, b = 0;\n"
                          "        if (!e || sscanf(e, \"%dx%d\", &a, &b) != 2 || a < 960 || b < 540 || a > 1400 || b > 800) { a = 960; b = 540; }\n"
                          "        v[1] = b & ~1; v[0] = a & ~1;\n"
                          "    }\n"
                          "    return v[h];\n"
                          "}\n"
                          "#define NATIVE_SURFACE_W isaac_duo_view(0)\n#define NATIVE_SURFACE_H isaac_duo_view(1)\n")],
    "host_shims_misc.c": [("void imp_steam_api__%s(CpuState *restrict cpu) {" % n, "void imp_steam_api_old_%s(CpuState *restrict cpu) {" % n)
                          for n in ("SteamAPI_RegisterCallback", "SteamAPI_UnregisterCallback", "SteamAPI_RunCallbacks")] if JIT else [],
}


# and the platform's own files, the same way
DUO_NATIVE_PATCHES = {
    # how a save reaches the disk: duo_saves.h
    "native_main.c": [
        # a mod's files: each was read whole at the start, twice, used or not (33 mods: 880 MB)
        ("        uint8_t *buf = st.st_size ? read_file(path, &len) : NULL;\n        if (st.st_size && !buf) { ++g_mod_refused; continue; }\n",
         "        int isaac_fs_seed_from(const char *, const char *, uint32_t);\n        len = (uint32_t)st.st_size;\n        if (len && access(path, R_OK)) { ++g_mod_refused; continue; }\n"),
        ("            if (isaac_fs_seed(key, buf, st.st_size ? len : 0)) ++g_mod_files;\n", "            if (len ? isaac_fs_seed_from(key, path, len) : isaac_fs_seed(key, NULL, 0)) ++g_mod_files;\n"),
        ("        g_mod_bytes += (uint64_t)st.st_size;\n        free(buf);\n", "        g_mod_bytes += (uint64_t)st.st_size;\n"),
        ("static int persist(const char *key, const char *src, const uint8_t *data, uint32_t len) {\n",
         "#include \"duo_saves.h\"\nstatic int persist(const char *key, const char *src, const uint8_t *data, uint32_t len) {\n"),
        ("    char tmp[1210];\n    snprintf(tmp, sizeof tmp, \"%s.tmp\", path);\n    FILE *f = fopen(tmp, \"wb\");\n"
         "    if (!f) { fprintf(stderr, \"[native] save write FAILED for %s: %s\\n\", key, strerror(errno)); return 0; }\n"
         "    int ok = fwrite(data, 1, len, f) == len;\n    ok = (fclose(f) == 0) && ok;\n", "    int ok = saves_write(path, data, len);\n"),
        ("    if (ok) ok = rename(tmp, path) == 0;        /* a crash never leaves half a save */\n", ""),
        ("    unlink(path);\n    ++g_unlinked;\n", "    saves_delete(path);\n    ++g_unlinked;\n"),
        ("        printf(\"[native] saves: %u file(s) persisted", "        saves_settle();\n        printf(\"[native] saves: %u file(s) persisted")],
    "native_gl.c": [("#define SURFACE_W 960\n#define SURFACE_H 540\n",
                     "int isaac_duo_view(int h);                /* host_shims_win.c, above */\n#define SURFACE_W isaac_duo_view(0)\n#define SURFACE_H isaac_duo_view(1)\n")],
}


# Host sources in the --jit build: a C++ catch goes on at any address of the program, so its continuations are not written
# by hand; and nothing of the game's is called by name.
def _jit_eh(t):
    a, b = t.index("/* ---- the ten continuations"), t.index("/* a funclet or destructor, called")
    t = t[:a] + "static uint32_t fs_base(const CpuState *c) { return c->FS_OFFSET ? c->FS_OFFSET : ISAAC_TEB_VA; }\n" + t[b:]
    assert t.count("isaac_eh_tail(cont, cpu) || lifted_entry(cont)") == 1
    return t.replace("isaac_eh_tail(cont, cpu) || lifted_entry(cont)", "isaac_in_image(cont)")


def _jit_boot(t):
    old = 'const char *b = getenv("ISAAC_BENCH_DISPATCH");'
    assert t.count(old) == 1
    return t.replace(old, "const char *b = NULL;")


JIT_HOST = {"host_shims_eh.c": _jit_eh, "host_boot.c": _jit_boot} if JIT else {}
JIT_SKIP = {"missing_fns.c"} if JIT else set()


def main() -> int:
    ap = argparse.ArgumentParser()
    ap.add_argument("--jit", action="store_true")
    ap.add_argument("--game", default="", help="another version of the game than 1.9.7.20: one of versions/")
    ap.add_argument("--jobs", type=int, default=6)
    ap.add_argument("--skip-java", action="store_true")
    ap.add_argument("--skip-apk", action="store_true")
    ap.add_argument("--only", help="compile only sources whose name contains this")
    args = ap.parse_args()

    OBJ.mkdir(parents=True, exist_ok=True)
    OUT.mkdir(parents=True, exist_ok=True)

    # The lifted tree's gu/missing.txt leaves weak aborting stubs, but indirect
    # call sites resolve through dispatch_tbl, which has no entry for them. Add
    # a small hook to the host copy so android_isaac_gaps.c can resolve them.
    # Idempotent: a fresh M2 build regenerates host_trap.c without the hook.
    trap_c = BN / "src/scripts/recomp/host/src/host_trap.c"
    if trap_c.exists():
        t = trap_c.read_text()
        if "isaac_android_gap_call" not in t:
            old = ("    if (isaac_lifted_dispatch(target, s))\n"
                   "        return;\n"
                   "    recomp_call_indirect_slow(s, target);")
            new = ("    if (isaac_lifted_dispatch(target, s))\n"
                   "        return;\n"
                   "    if (isaac_android_gap_call(target, s))\n"
                   "        return;\n"
                   "    recomp_call_indirect_slow(s, target);")
            if old not in t:
                raise SystemExit("host_trap.c hook point not found; cannot patch gap dispatch")
            t = t.replace(old, new, 1)
            decl = "int isaac_android_gap_call(uint32_t target, CpuState *restrict cpu);\n"
            pos = t.find("int isaac_indirect_call(uint32_t target, CpuState *restrict cpu) {")
            if pos < 0:
                raise SystemExit("host_trap.c isaac_indirect_call not found; cannot patch gap dispatch")
            t = t[:pos] + decl + t[pos:]
            trap_c.write_text(t)

    units = []  # (src, flags, prefix)
    for table, folder in ((DUO_HOST_PATCHES, BN / "src/scripts/recomp/host/src"), (DUO_NATIVE_PATCHES, HOST / "native")):
        for name in table:
            if not (folder / name).exists():
                raise SystemExit(f"TboiDroid Duo patches for {name}, which is not in {folder}")

    # upstream host runtime (patched by the M2 prepare step)
    for s in sorted((BN / "src/scripts/recomp/host/src").glob("*.c")):
        if s.name == "host_audio_web.c" or s.name in JIT_SKIP:
            continue
        if s.name in DUO_HOST_PATCHES or s.name in JIT_HOST:
            t = JIT_HOST.get(s.name, lambda x: x)(s.read_text())
            for old, new in DUO_HOST_PATCHES.get(s.name, []):
                if t.count(old) != 1:
                    raise SystemExit(f"Isaac Duo patch point not found once in {s.name}: {old[:60]!r}")
                t = t.replace(old, new, 1)
            dst = OUT / "duo-host" / s.name
            dst.parent.mkdir(parents=True, exist_ok=True)
            if not dst.exists() or dst.read_text() != t:
                dst.write_text(t)
            units.append((dst, HOST_FLAGS + ["-I", str(s.parent)], "host_"))
            continue
        units.append((s, HOST_FLAGS, "host_"))
    for s in sorted((BN / "src/scripts/recomp/host/generated").glob("*.c")):
        units.append((s, HOST_FLAGS, "host_"))
    for name in ("boot_integration.c", "recomp_rt.c"):
        units.append((BN / "src/scripts/recomp/lift" / name, HOST_FLAGS, "host_"))

    # Lua 5.3.3 with the game DLL's ABI (LUA_EXTRASPACE 4)
    for name in LUA_CORE:
        units.append((LUA / (name + ".c"), LUA_FLAGS + (["-include", AND / "duo_lua.h"] if JIT and name == "ldo" else []), "lua_"))

    # lifted TUs + dispatch table + stubs (hooked copies from the M2 build)
    hooked = {}
    for s in sorted((BN / "lift-hooked").glob("*.c")):
        hooked[s.name] = s
    lift_srcs = [GU / "stubs.c", GU / "dispatch_tbl.c"] + sorted(GU.glob("lifted_*.c"))
    # Isaac Duo: patched copies of lifted functions (see DUO_LIFT_PATCHES)
    for name, edits in ({} if JIT else DUO_LIFT_PATCHES).items():
        src = hooked.get(name, GU / name)
        t = src.read_text()
        for old, new in edits:
            if t.count(old) != 1:
                raise SystemExit(f"Isaac Duo patch point not found once in {name}: {old[:60]!r}")
            t = t.replace(old, new, 1)
        dst = OUT / "duo-lift" / name
        dst.parent.mkdir(parents=True, exist_ok=True)
        if not dst.exists() or dst.read_text() != t:
            dst.write_text(t)
        hooked[name] = dst
    for s in [AND / "jit/jit_dispatch.c"] if JIT else lift_srcs:
        units.append((hooked.get(s.name, s), LIFT_FLAGS, "lift_"))

    # upstream native platform files (the darkos set), minus SDL window/steam
    for s in sorted((HOST / "native").glob("*.c")):
        if s.name in SKIP_NATIVE:
            continue
        if s.name in DUO_NATIVE_PATCHES:
            t = s.read_text()
            for old, new in DUO_NATIVE_PATCHES[s.name]:
                if t.count(old) != 1:
                    raise SystemExit(f"TboiDroid Duo patch point not found once in {s.name}: {old[:60]!r}")
                t = t.replace(old, new, 1)
            dst = OUT / "duo-host" / s.name
            dst.parent.mkdir(parents=True, exist_ok=True)
            if not dst.exists() or dst.read_text() != t:
                dst.write_text(t)
            units.append((dst, HOST_FLAGS + ["-I", str(s.parent)], "native_"))
            continue
        units.append((s, HOST_FLAGS, "native_"))

    # Steam Cloud transport (CM over TLS, upstream's sync engine, QR auth, SHA-1, ZIP)
    for s in sorted((HOST / "native").glob("*.c")):
        if s.name in STEAM_SOURCES and not JIT:           # with it, ours: android/steam
            units.append((s, STEAM_FLAGS, "native_"))

    # our Android platform layer
    for s in (AND / "native_lua_state_duo.c",
              AND / "native_window_android.c", AND / "android_input.c", AND / "android_jni.c",
              AND / "android_steam_jni.c", AND / "android_isaac_gaps.c")[:5 if JIT else 6]:
        units.append((s, HOST_FLAGS, "android_"))
    if JIT:
        units += [(AND / n, HOST_FLAGS, "android_") for n in ("duo_net.c", "duo_board.c", "duo_secure.c", "monocypher/monocypher.c", "steam/steam_stats.c", "steam/steam_game.c", "steam/steam_link.c", "steam/steam_cloud.c", "steam/steam_jni.c", "duo_co.c", "duo_backtrace.c")]
        units += [(AND / "steam/cm" / n, STEAM_FLAGS + ["-I", str(AND / "steam/cm")], "steam_") for n in ("native_steamcm.c", "native_steamproto.c", "native_steamauth.c", "native_qr.c", "native_sha1.c", "native_zip.c")]
        units += [(s, LIBM_FLAGS, "libm_") for s in sorted((AND / "libm").glob("*.c"))]

    if GAME:
        units = for_game(units)

    if args.only:
        units = [u for u in units if args.only in u[0].name]

    jobs = []
    for src, flags, prefix in units:
        obj = OBJ / (prefix + src.stem + ".o")
        cmd = [CC, "-c", "-MMD", "-MF", obj.with_suffix(".d")] + flags + [src, "-o", obj]
        key = sha_key(cmd)
        keyf = obj.with_suffix(".key")
        if keyf.exists() and keyf.read_text() == key and fresh(obj):
            continue
        jobs.append((src, obj, key, cmd))

    if jobs:
        print(f"compile: {len(jobs)} of {len(units)} objects stale, {args.jobs} jobs")
        failed, secs = compile_jobs(jobs, args.jobs)
        if failed:
            for src, err in failed:
                print("FAILED", src)
                lines = [l for l in err.splitlines() if "error" in l.lower()]
                for l in lines[:12]:
                    print("   ", l)
            print(f"compile: {len(failed)} failed in {secs:.1f}s")
            return 1
        print(f"compile: ok in {secs:.1f}s")
    else:
        print(f"compile: all {len(units)} objects up to date")
    if args.only:
        return 0

    objs = sorted({OBJ / (prefix + src.stem + ".o") for src, _, prefix in units})     # these and no others: what an older build left does not go in
    so = OUT / f"lib{LIB}.so"
    print(f"link: {len(objs)} objects -> {so}")
    r = run([CC, "-shared", "-o", so] + objs + ([TRAD, "-Wl,--gc-sections", "-Wl,--exclude-libs,ALL"] if JIT else []) + [
        "-L", OPENAL_BUILD, "-lopenal",
        "-lEGL", "-lGLESv3", "-landroid", "-llog", "-lm", "-ldl", "-lz",
        f"-Wl,-soname,lib{LIB}.so", "-Wl,-z,max-page-size=16384",
        "-Wl,--no-undefined", *["-Wl,--wrap=" + f for f in LIBM],
    ])
    if r.returncode:
        print(r.stdout[-3000:])
        print(r.stderr[-6000:])
        return 1
    print(f"link: ok, {so.stat().st_size / 1048576:.1f} MB")

    if args.skip_java:
        return 0
    return build_apk()


def build_apk() -> int:
    jdir = OUT / "java"
    classes = OUT / "classes"
    if classes.exists():
        shutil.rmtree(classes)
    classes.mkdir(parents=True)
    java_srcs = sorted((AND / "java").rglob("*.java"))
    r = run(["javac", "--release", "8", "-Xlint:-options", "-classpath", ANDROID_JAR,
             "-d", classes] + java_srcs)
    if r.returncode:
        print(r.stdout[-2000:])
        print(r.stderr[-4000:])
        return 1
    print("javac: ok")

    dexdir = OUT / "dex"
    if dexdir.exists():
        shutil.rmtree(dexdir)
    dexdir.mkdir()
    cfiles = sorted(classes.rglob("*.class"))
    r = run([BUILD_TOOLS / "d8", "--release", "--min-api", "30",
             "--lib", ANDROID_JAR, "--output", dexdir] + cfiles)
    if r.returncode:
        print(r.stdout[-2000:])
        print(r.stderr[-4000:])
        return 1
    if not (dexdir / "classes.dex").exists():
        print("d8: classes.dex missing")
        return 1
    print("d8: ok")

    base = OUT / "base.apk"
    link_args = [BUILD_TOOLS / "aapt2", "link", "-o", base,
                 "--manifest", AND / "AndroidManifest.xml",
                 "-I", ANDROID_JAR,
                 "-A", AND / "assets",
                 "--min-sdk-version", "30", "--target-sdk-version", "34"]
    res_dir = AND / "res"
    if res_dir.is_dir():
        res_zip = OUT / "res.zip"
        rc = run([BUILD_TOOLS / "aapt2", "compile", "--dir", res_dir, "-o", res_zip])
        if rc.returncode:
            print(rc.stdout[-2000:])
            print(rc.stderr[-4000:])
            return 1
        link_args += ["-R", res_zip]
    r = run(link_args)
    if r.returncode:
        print(r.stdout[-2000:])
        print(r.stderr[-4000:])
        return 1
    print("aapt2 link: ok")

    unaligned = OUT / "tboi-recomp-unaligned.apk"
    shutil.copyfile(base, unaligned)
    openal_out = OUT / "libopenal.so"
    src_openal = OPENAL_BUILD / "libopenal.so"
    if not openal_out.exists() or openal_out.stat().st_mtime < src_openal.stat().st_mtime:
        shutil.copyfile(src_openal, openal_out)
        strip = NDK / "toolchains/llvm/prebuilt/linux-x86_64/bin/llvm-strip"
        if strip.exists():
            run([strip, "--strip-unneeded", openal_out])
    libs = {
        "classes.dex": dexdir / "classes.dex",
        "lib/arm64-v8a/libisaac.so": OUT / "libisaac.so",
        "lib/arm64-v8a/libopenal.so": openal_out,
    }
    with zipfile.ZipFile(unaligned, "a") as z:
        for arc, path in libs.items():
            zi = zipfile.ZipInfo(arc)
            zi.compress_type = zipfile.ZIP_STORED
            zi.external_attr = 0o644 << 16
            z.writestr(zi, path.read_bytes())
    print("apk entries: classes.dex + 2 native libs")

    aligned = OUT / "tboi-recomp-aligned.apk"
    r = run([BUILD_TOOLS / "zipalign", "-P", "16", "-f", "4", unaligned, aligned])
    if r.returncode:
        print(r.stdout[-2000:])
        print(r.stderr[-2000:])
        return 1

    ks = AND / "debug.keystore"
    if not ks.exists():
        r = run(["keytool", "-genkeypair", "-keystore", ks, "-alias", "tboi",
                 "-storepass", "android", "-keypass", "android",
                 "-keyalg", "RSA", "-keysize", "2048", "-validity", "10000",
                 "-dname", "CN=TBOI Recomp Debug, O=local"])
        if r.returncode:
            print(r.stdout[-2000:], r.stderr[-2000:])
            return 1
    final = OUT / "tboi-recomp-debug.apk"
    r = run([BUILD_TOOLS / "apksigner", "sign", "--ks", ks, "--ks-key-alias", "tboi",
             "--ks-pass", "pass:android", "--key-pass", "pass:android",
             "--out", final, aligned])
    if r.returncode:
        print(r.stdout[-2000:], r.stderr[-2000:])
        return 1
    r = run([BUILD_TOOLS / "apksigner", "verify", "--verbose", final])
    print(r.stdout.strip().splitlines()[0] if r.stdout else "")
    print(f"apk: {final} ({final.stat().st_size / 1048576:.1f} MB)")
    return 0


if __name__ == "__main__":
    sys.exit(main())
