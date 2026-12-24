/* TboiDroid Duo, Copyright (C) 2026 espi0207 <https://github.com/espi0207/tboidroid-duo>
 * SPDX-License-Identifier: GPL-3.0-only */
package org.tboi.recomp;

import android.app.ActivityManager;
import android.content.Context;
import android.content.pm.PackageManager;
import android.util.Log;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;

/**
 * TboiDroid Duo: the game's code. The app brings none of it: the player's own program (isaac.segs.bin, from their
 * isaac-ng.exe) is translated here, once, into isaac.code beside it. It takes some twenty seconds, when the game is
 * imported and again when a new version of the app translates another way.
 */
final class GameCode {
    private static boolean loaded;

    private GameCode() { }

    /** The app's own libraries; before anything of NativeBridge is used. */
    static synchronized void load() {
        if (loaded) return;
        System.loadLibrary("openal");
        System.loadLibrary("isaac");
        loaded = true;
    }

    private static File code(Context c) { return new File(Files.root(c), "isaac.code"); }
    private static File mark(Context c) { return new File(Files.root(c), "isaac.code.made"); }

    /** What a translation is made from: this installation of the app and these game files. */
    private static String now(Context c) {
        long app = 0;
        try { app = c.getPackageManager().getPackageInfo(c.getPackageName(), 0).lastUpdateTime; }
        catch (PackageManager.NameNotFoundException never) { /* it is this app */ }
        File segs = new File(Files.root(c), "isaac.segs.bin");
        return app + " " + segs.length() + " " + segs.lastModified();
    }

    /** Whether the game can start at once. */
    static boolean ready(Context c) {
        try { return code(c).length() > 0 && now(c).equals(BundledMods.read(mark(c)).trim()); }
        catch (IOException none) { return false; }
    }

    /** Translates the game if it has to; it returns when it is done. The native side knows whether what is there will do. */
    static synchronized void prepare(Context c, Files.Progress p) throws IOException {
        if (ready(c)) return;
        load();
        ActivityManager.MemoryInfo m = new ActivityManager.MemoryInfo();
        ((ActivityManager) c.getSystemService(Context.ACTIVITY_SERVICE)).getMemoryInfo(m);
        // each thread takes up to a hundred-odd MB with the longest functions
        final int threads = Math.max(1, Math.min(Runtime.getRuntime().availableProcessors(), (int) (m.availMem >> 28)));
        final String segs = new File(Files.root(c), "isaac.segs.bin").getPath(), code = code(c).getPath();
        final int[] left = { -1 };
        long t = System.nanoTime();
        Thread work = new Thread(() -> left[0] = NativeBridge.prepare(segs, code, threads), "translate");
        work.start();
        try {
            for (; work.isAlive(); work.join(200)) p.at(null, NativeBridge.prepared());
        } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
        if (left[0] < 0) throw new IOException("isaac.code");
        try (FileOutputStream o = new FileOutputStream(mark(c))) { o.write(now(c).getBytes("UTF-8")); }
        Log.i("IsaacDuo", "game translated in " + (System.nanoTime() - t) / 1000000 + " ms with " + threads + " threads, " + left[0] + " functions left for later");
    }
}
