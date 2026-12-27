/* TboiDroid Duo, Copyright (C) 2026 espi0207 <https://github.com/espi0207/tboidroid-duo>
 * SPDX-License-Identifier: GPL-3.0-only */
package org.tboi.recomp;

import android.content.res.AssetManager;
import android.util.Log;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * What Isaac Duo brings ready to play, set up before the game starts:
 *
 *  - the mods in assets/mods (listed in assets/mods/mods.txt as "folder<TAB>version") are copied to the game's mods
 *    folder, so they show up enabled in the Mods menu. Turning one off there is kept: the game marks it with a
 *    disable.it file, which an update carries over. A mod the player deletes is not put back, and a folder of the
 *    same name that we did not put there (the player's own copy) is never touched.
 *  - the game's own charge bar (Options > Charge Bars) starts on, once; the player can turn it off again.
 */
final class BundledMods {
    private static final String TAG = "IsaacDuo";
    static final String MARK = ".isaacduo-version";
    /** The mods TboiDroid Duo is made to work with: they only show things, the game plays the same with them, so they do
     *  not hold achievements back, whoever put them there (the same names as in android_jni.c). */
    static final String EID = "external item descriptions_836319872", BARS = "enhanced boss bars_2635267643";
    static boolean trusted(File mod) {
        return new File(mod, MARK).exists() || mod.getName().equalsIgnoreCase(EID) || mod.getName().equalsIgnoreCase(BARS);
    }
    static final String OPTIONS = "saves/documents/my games/binding of isaac repentance+/options.ini";

    private BundledMods() {}

    /** The folder the native side will run the game from (the same choice as android_jni.c), or null. */
    static File gameRoot(String internal, String external) {
        if (external != null) {
            File e = new File(external, "game");
            if (hasGame(e)) return e;
            if (hasGame(new File(external))) return new File(external);
        }
        File i = new File(internal, "game");
        if (hasGame(i)) return i;
        return hasGame(new File(internal)) ? new File(internal) : null;
    }

    private static boolean hasGame(File d) {
        return new File(d, "isaac.segs.bin").exists() && new File(d, "guest").exists();
    }

    static void setUp(AssetManager am, File root) {
        if (root == null) return;
        try { installMods(am, root); } catch (Exception e) { Log.w(TAG, "bundled mods: " + e); }
        try { chargeBarsOnce(root); } catch (Exception e) { Log.w(TAG, "charge bars: " + e); }
    }

    /** Those that the game could not read and threw away: from that copy. */
    static void runsBack(File root) {
        if (root == null) return;
        int n = Runs.back(new File(root, OPTIONS).getParentFile(), new File(root, "isaacduo-copias"));
        if (n > 0) Log.i(TAG, "runs put back: " + n);
    }

    /** The size of the game's window, before it starts (ScreenShape). */
    static void shape(File root) {
        NativeBridge.setView(ScreenShape.w, ScreenShape.h);
        File ini = root == null ? null : new File(root, OPTIONS);
        if (ini == null || !ini.isFile() && ScreenShape.w == ScreenShape.W && ScreenShape.h == ScreenShape.H) return;
        try {
            String s = ini.isFile() ? new String(java.nio.file.Files.readAllBytes(ini.toPath()), java.nio.charset.StandardCharsets.ISO_8859_1) : "[Options]\n";
            String t = ScreenShape.options(s, ScreenShape.w, ScreenShape.h);
            if (!t.equals(s)) Files.copy(new java.io.ByteArrayInputStream(t.getBytes(java.nio.charset.StandardCharsets.ISO_8859_1)), ini);
        } catch (IOException e) { Log.w(TAG, "screen shape: " + e); }
    }

    /** A copy of the runs in progress as they were when the app was opened (game/isaacduo-copias): the port now also
     *  saves when you leave the app, and this keeps the save from before that at hand. */
    static void keepRuns(File root) {
        if (root == null) return;
        runsBack(root);
        File from = new File(root, OPTIONS).getParentFile(), to = new File(root, "isaacduo-copias");
        for (int i = 1; i <= 3; i++) {
            File f = new File(from, "gamestate" + i + ".dat");
            if (!f.isFile()) continue;
            to.mkdirs();
            File tmp = new File(to, f.getName() + ".tmp");
            try (InputStream in = new FileInputStream(f); OutputStream out = new FileOutputStream(tmp)) {
                byte[] b = new byte[65536];
                for (int n; (n = in.read(b)) > 0; ) out.write(b, 0, n);
            } catch (IOException e) { Log.w(TAG, "run copy: " + e); continue; }
            if (!tmp.renameTo(new File(to, f.getName()))) Log.w(TAG, "run copy: cannot rename " + tmp);
        }
    }

    /* ---- mods ------------------------------------------------------------------------------------------- */

    private static void installMods(AssetManager am, File root) throws IOException {
        List<String[]> list = new ArrayList<>();
        try (BufferedReader r = new BufferedReader(new InputStreamReader(am.open("mods/mods.txt"), StandardCharsets.UTF_8))) {
            for (String l; (l = r.readLine()) != null; ) {
                String[] p = l.split("\t");
                if (p.length == 2 && !p[0].isEmpty()) list.add(p);
            }
        } catch (IOException none) {
            return;                                             // this build brings no mods
        }
        File mods = new File(root, "mods");
        mods.mkdirs();
        File record = new File(root, "isaacduo-mods.txt");      // every mod we have ever put there
        String seen = record.exists() ? read(record) : "";
        StringBuilder add = new StringBuilder();
        for (String[] m : list) {
            String folder = m[0], version = m[1];
            File dest = new File(mods, folder), mark = new File(dest, MARK);
            boolean ours = mark.exists(), known = ("\n" + seen).contains("\n" + folder + "\n");
            if (dest.exists() && !ours) { Log.i(TAG, "mod " + folder + ": the player's own copy, left alone"); continue; }
            if (!dest.exists() && known) { Log.i(TAG, "mod " + folder + ": deleted by the player, not put back"); continue; }
            if (ours && version.equals(read(mark).trim())) continue;
            boolean off = new File(dest, "disable.it").exists();
            File tmp = new File(root, ".mod-copy");
            deleteAll(tmp);
            copyAssets(am, "mods/" + folder, tmp);
            write(new File(tmp, MARK), version);
            if (off) write(new File(tmp, "disable.it"), "");
            deleteAll(dest);
            if (!tmp.renameTo(dest)) throw new IOException("cannot move " + tmp + " to " + dest);
            if (!known) add.append(folder).append('\n');
            Log.i(TAG, "mod " + folder + " " + version + (ours ? " updated" : " installed") + (off ? " (kept off)" : ""));
        }
        if (add.length() > 0) write(record, seen + add);
    }

    private static void copyAssets(AssetManager am, String from, File to) throws IOException {
        String[] names = am.list(from);
        if (names == null || names.length == 0) {             // a file
            to.getParentFile().mkdirs();
            try (InputStream in = am.open(from); OutputStream out = new FileOutputStream(to)) {
                byte[] b = new byte[65536];
                for (int n; (n = in.read(b)) > 0; ) out.write(b, 0, n);
            }
            return;
        }
        to.mkdirs();
        for (String n : names) copyAssets(am, from + "/" + n, new File(to, n));
    }

    /* ---- the game's charge bar, on from the start ----------------------------------------------------- */

    private static void chargeBarsOnce(File root) throws IOException {
        File done = new File(root, ".isaacduo-chargebars");
        if (done.exists()) return;
        File ini = new File(root, OPTIONS);
        if (ini.exists()) {
            String s = read(ini);
            String t = s.contains("ChargeBars=") ? s.replaceAll("ChargeBars=\\d+", "ChargeBars=1")
                                                 : s.replace("[Options]", "[Options]\nChargeBars=1");
            if (!t.equals(s)) write(ini, t);
        } else {
            // no options yet: the game fills in the rest with its defaults on its first run
            ini.getParentFile().mkdirs();
            write(ini, "[Options]\nChargeBars=1\n");
        }
        write(done, "");
        Log.i(TAG, "charge bars on");
    }

    /* ---- files ---------------------------------------------------------------------------------------------- */

    static String read(File f) throws IOException {
        try (InputStream in = new FileInputStream(f)) {
            byte[] b = new byte[(int) f.length()];
            int off = 0;
            for (int n; off < b.length && (n = in.read(b, off, b.length - off)) > 0; ) off += n;
            return new String(b, 0, off, StandardCharsets.UTF_8);
        }
    }

    static void write(File f, String s) throws IOException {
        try (OutputStream out = new FileOutputStream(f)) { out.write(s.getBytes(StandardCharsets.UTF_8)); }
    }

    static void deleteAll(File f) {
        File[] in = f.listFiles();
        if (in != null) for (File c : in) deleteAll(c);
        f.delete();
    }
}
