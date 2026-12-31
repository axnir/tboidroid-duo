#!/bin/bash
# TboiDroid Duo, Copyright (C) 2026 espi0207 <https://github.com/espi0207/tboidroid-duo>
# SPDX-License-Identifier: GPL-3.0-only
# run.sh [seconds]: the online's tests on a PC, with the sanitizers. Needs what build_android.py needs (the lift's headers).
set -e   # one command each: a failure on the left of && would not stop it
cd "$(dirname "$0")"; R=$(cd ../.. && pwd); O=${TMP_OUT:-$(mktemp -d)}; BN=$R/build/isaac-work/out/browsing-native; H=$R/src/erofey88/sources/isaac-switch-native/host; HS=$BN/src/scripts/recomp/host
S="-g -O1 -fsanitize=address,undefined -fno-sanitize-recover=undefined"
gcc $S -Wall -Wextra -I.. duo_secure_test.c ../duo_secure.c ../monocypher/monocypher.c -o $O/secure; $O/secure
mkdir $O/cuts; gcc $S -pthread -Wall -Wextra -I.. duo_saves_test.c -o $O/savesc; $O/savesc $O/cuts 2>/dev/null
if command -v javac >/dev/null; then javac -encoding UTF-8 -d $O/typed ../java/org/tboi/recomp/Typed.java TypedTest.java; java -cp $O/typed org.tboi.recomp.TypedTest; javac -encoding UTF-8 -d $O/typed ../java/org/tboi/recomp/NoNames.java NoNamesTest.java; java -cp $O/typed org.tboi.recomp.NoNamesTest; javac -encoding UTF-8 -d $O/typed ../java/org/tboi/recomp/NewVersion.java NewVersionTest.java; java -cp $O/typed org.tboi.recomp.NewVersionTest; javac -encoding UTF-8 -d $O/typed ../java/org/tboi/recomp/PadHeld.java PadHeldTest.java; java -cp $O/typed org.tboi.recomp.PadHeldTest; javac -encoding UTF-8 -d $O/saves ../java/org/tboi/recomp/{SaveSync,GameImage,ScreenShape,PadButtons}.java ScreenShapeTest.java PadButtonsTest.java SaveSyncTest.java GameImageTest.java ../java/org/tboi/recomp/Runs.java RunsTest.java; java -cp $O/saves org.tboi.recomp.ScreenShapeTest; java -cp $O/saves org.tboi.recomp.PadButtonsTest; java -cp $O/saves org.tboi.recomp.RunsTest $O/cuts; java -cp $O/saves org.tboi.recomp.SaveSyncTest; java -cp $O/saves org.tboi.recomp.GameImageTest; else echo "no javac: the Java tests NOT run"; fi
gcc $S -Wall -Wextra -I.. duo_runs_test.c -o $O/runs; $O/runs
gcc $S -Wall -Wextra -I.. duo_player_test.c -o $O/player; $O/player
gcc $S -Wall -Wextra -I.. duo_level_test.c -o $O/level; $O/level
gcc $S -Wall -Wextra -I.. duo_pixels_test.c -o $O/pixels; $O/pixels
gcc $S -Wall -Wextra -I.. duo_pictures_test.c -o $O/pictures; $O/pictures
python3 - "$R" $O/fs.c <<'PY'
import sys; from pathlib import Path
R, out = Path(sys.argv[1]), Path(sys.argv[2]); sys.argv = sys.argv[:1] + ["--jit"]; sys.path.insert(0, str(R / "android")); import build_android as b
n = "host_shims_fs.c"; t = b.JIT_HOST.get(n, lambda x: x)((b.BN / "src/scripts/recomp/host/src" / n).read_text())
for old, new in b.DUO_HOST_PATCHES[n]: assert t.count(old) == 1; t = t.replace(old, new)
out.write_text(t)
PY
gcc -g -O1 -w -std=gnu11 -fno-strict-aliasing -DRECOMP_MEM_IDENTITY=0 -DRECOMP_MEM_CHECK=0 -DISAAC_NATIVE=1 -D_GNU_SOURCE -DFS_C="\"$O/fs.c\"" -I../jit -I.. -I$H/native/compat -I$H/native -I$HS/include -I$HS/generated -I$HS/src -I$BN/src/scripts/recomp/lift -I$BN/build/isaac-work/upstream/output/recomp/lift/gu -I$R/build/isaac-work/upstream/output/recomp/lift/gu duo_mod_files_test.c -no-pie -Wl,--unresolved-symbols=ignore-all -o $O/modfiles; $O/modfiles
if command -v node >/dev/null; then node panel_left_test.js; else echo "panel_left_test: no node here, not run"; fi
gcc $S -Wall -Wextra -I.. duo_board_test.c ../duo_board.c -o $O/board; (cd $O && ./board)
L=../../src/upstream/tools/lua-5.3.3/src; gcc -O2 -w -DLUA_USE_POSIX -I$L duo_lua_gc_test.c $(ls $L/*.c | grep -vE "/luac?\.c$") -o $O/luagc -lm -ldl; $O/luagc
gcc $S -w -DLUA_USE_POSIX -I$L duo_lua_fast_test.c $(ls $L/*.c | grep -vE "/luac?\.c$") -o $O/fast -lm -ldl; $O/fast
gcc $S -w -std=gnu11 -fno-sanitize=alignment -fno-strict-aliasing -fwrapv -DRECOMP_MEM_IDENTITY=0 -DRECOMP_MEM_CHECK=0 -DISAAC_NATIVE=1 -D_GNU_SOURCE -DSTRANGERS=2000000000 -I../jit -I.. -I$H/native/compat -I$H/native -I$HS/include -I$HS/generated -I$HS/src -I$BN/src/scripts/recomp/lift -I$R/build/isaac-work/upstream/output/recomp/lift/gu duo_net_fuzz.c ../duo_board.c ../duo_secure.c ../monocypher/monocypher.c -o $O/net -lm
gcc $S -w -std=gnu11 -fno-sanitize=alignment -fno-strict-aliasing -fwrapv -DRECOMP_MEM_IDENTITY=0 -DRECOMP_MEM_CHECK=0 -DISAAC_NATIVE=1 -D_GNU_SOURCE -DSTRANGERS=2000000000 -I../jit -I.. -I$H/native/compat -I$H/native -I$HS/include -I$HS/generated -I$HS/src -I$BN/src/scripts/recomp/lift -I$R/build/isaac-work/upstream/output/recomp/lift/gu duo_version_test.c ../duo_board.c ../duo_secure.c ../monocypher/monocypher.c -o $O/version -lm; $O/version
python3 - "$R" $O/ca.c <<'PY'
import sys; from pathlib import Path
R, out = Path(sys.argv[1]), Path(sys.argv[2]); sys.argv = sys.argv[:1] + ["--jit"]; sys.path.insert(0, str(R / "android")); import build_android as b
n = "host_gl_clientarrays.c"; t = (b.BN / "src/scripts/recomp/host/src" / n).read_text()
for old, new in b.DUO_HOST_PATCHES[n]: assert t.count(old) == 1; t = t.replace(old, new)
out.write_text(t)
PY
gcc $S -w -std=gnu11 -fno-sanitize=alignment -fno-strict-aliasing -DRECOMP_MEM_IDENTITY=0 -DRECOMP_MEM_CHECK=0 -DISAAC_NATIVE=1 -DISAAC_NATIVE_GL=1 -D_GNU_SOURCE -DCA_C="\"$O/ca.c\"" -I.. -I$H/native/compat -I$H/native -I$HS/include -I$HS/generated -I$HS/src -I$BN/src/scripts/recomp/lift -I$BN/build/isaac-work/upstream/output/recomp/lift/gu -I$R/build/isaac-work/upstream/output/recomp/lift/gu duo_vertices_test.c $H/native/native_glq.c -o $O/vert -lGLESv2 -lpthread
for q in "" q; do a=$($O/vert 0 $q 2>/dev/null); b=$($O/vert 1 $q 2>/dev/null); if [ "${a% *}" = "${b% *}" ] && [ "${b##* }" = 0 ] && [ "${a##* }" != 0 ]; then echo "good  the vertices go with each drawing (${a% *}), no buffer written between them${q:+, with the queue}"; else echo "BAD  vertices: $a | $b"; exit 1; fi; done
P=(); for i in 1 2 3 4; do $O/net ${1:-20} $RANDOM > $O/net$i.txt 2>&1 & P+=($!); done; bad=0; for p in "${P[@]}"; do wait $p || bad=1; done; for i in 1 2 3 4; do head -c 1500 $O/net$i.txt; done; exit $bad
