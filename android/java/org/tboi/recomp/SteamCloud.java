/* TboiDroid Duo, Copyright (C) 2026 espi0207 <https://github.com/espi0207/tboidroid-duo>
 * SPDX-License-Identifier: GPL-3.0-only */
package org.tboi.recomp;

import android.content.Context;
import android.net.ConnectivityManager;
import android.util.Log;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;

/**
 * The saves, the same here and in the account's Steam Cloud, if the player wants. Before the game opens, both ways; when it
 * goes to the background, only up. What goes where is decided in SaveSync; here are the files, the connection and the turn:
 * the menu and the game are two processes, and only one of them does this at a time.
 */
final class SteamCloud {
    static final String PREF = "steam_saves";
    static final int OK = 0, NO_NET = 1, SIGN_IN_AGAIN = 2, NOT_OWNED = 3, FAILED = 4;
    private static final String TAG = "IsaacDuo";

    private SteamCloud() { }

    private static native int open(int app, String account, String token, String device);
    private static native String[] files();
    private static native byte[] download(String name);
    private static native boolean upload(String name, byte[] b);
    private static native boolean remove(String name);
    private static native void close();

    static boolean on(Context c) { return SteamAccount.in(c) && c.getSharedPreferences(Launcher.PREFS, Context.MODE_PRIVATE).getBoolean(PREF, false); }
    private static File notes(Context c) { return new File(c.getNoBackupFilesDir(), "steam-saves"); }

    static boolean online(Context c) { ConnectivityManager m = c.getSystemService(ConnectivityManager.class); return m != null && m.getActiveNetwork() != null; }

    /** What came of it. how: OK or why not; what: which saves moved, null if it did not get that far. */
    static final class Result {
        final int how; final SaveSync.Outcome what;
        Result(int how, SaveSync.Outcome what) { this.how = how; this.what = what; }
    }

    /** Once through, that can be told to stop: after stop() returns, no save of this device changes any more. */
    static final class Turn {
        private boolean stopped;
        synchronized void stop() { stopped = true; }
        void still() throws IOException { if (stopped) throw new IOException("stopped"); }

        /** It blocks. leaving: the game is open. ask may be null. */
        Result go(Context c, boolean leaving, SaveSync.Ask ask) {
            synchronized (SteamCloud.class) {
                String[] s = SteamAccount.session(c);
                if (s == null) return new Result(SIGN_IN_AGAIN, null);
                if (!online(c)) return new Result(NO_NET, null);
                try (RandomAccessFile f = new RandomAccessFile(new File(c.getNoBackupFilesDir(), "steam-saves.lock"), "rw"); java.nio.channels.FileLock turn = f.getChannel().lock()) {
                    BundledMods.runsBack(org.tboi.recomp.Files.root(c));       // before it looks as if they had ended
                    Here here = new Here(c, this);
                    if (leaving && !SaveSync.news(s[0], here)) return new Result(OK, new SaveSync.Outcome());
                    GameCode.load(c);
                    long t = System.nanoTime();
                    int how = open(SteamAccount.APP, s[0], s[1], SteamAccount.device());
                    if (how != OK) return new Result(how, null);
                    try {
                        SaveSync.Outcome o = leaving ? SaveSync.leave(s[0], here, THERE) : SaveSync.run(s[0], here, THERE, ask);
                        Log.i(TAG, "steam saves: " + o.down + " down, " + o.up + " up, " + o.waiting + " waiting, " + o.broken + " not whole, " + o.newer + " newer, " + (System.nanoTime() - t) / 1000000 + " ms");
                        return new Result(OK, o);
                    } finally { close(); }
                } catch (IOException | RuntimeException | UnsatisfiedLinkError e) {
                    Log.w(TAG, "steam saves: " + e);
                    return new Result(FAILED, null);
                } finally { Arrays.fill(s, null); }
            }
        }
    }

    private static final SaveSync.Cloud THERE = new SaveSync.Cloud() {
        @Override public Map<String, SaveSync.Entry> list() throws IOException {
            String[] l = files();
            if (l == null) throw new IOException("the list");
            Map<String, SaveSync.Entry> m = new HashMap<>();
            for (int i = 0; i + 2 < l.length; i += 3) m.put(l[i], new SaveSync.Entry(l[i + 1], Long.parseLong(l[i + 2])));
            return m;
        }
        @Override public byte[] get(String n) throws IOException { byte[] b = download(n); if (b == null) throw new IOException("down " + n); return b; }
        @Override public void put(String n, byte[] b) throws IOException { if (!upload(n, b)) throw new IOException("up " + n); }
        @Override public void delete(String n) throws IOException { if (!remove(n)) throw new IOException("delete " + n); }
    };

    private static final class Here implements SaveSync.Local {
        private static final int RUNS = 10;
        private final Context c; private final Turn turn;
        Here(Context c, Turn turn) { this.c = c; this.turn = turn; }

        private File file(String n) { return new File(org.tboi.recomp.Files.save(c, 1).getParentFile(), n); }
        @Override public byte[] read(String n) throws IOException { File f = file(n); return f.isFile() ? Files.readAllBytes(f.toPath()) : null; }
        @Override public long when(String n) { return file(n).lastModified() / 1000; }
        @Override public void write(String n, byte[] b, long when) throws IOException {
            org.tboi.recomp.Files.copy(new ByteArrayInputStream(b), file(n));
            if (when > 0 && !file(n).setLastModified(when * 1000)) Log.w(TAG, "steam saves: the date of " + n);
        }
        @Override public void delete(String n) throws IOException { Files.deleteIfExists(file(n).toPath()); }
        @Override public void together(SaveSync.Moves m) throws IOException { synchronized (turn) { turn.still(); m.go(); } }
        @Override public void keep(String n, byte[] b, boolean chosen) throws IOException {
            if (n.startsWith("persistent") && !chosen) { Progress.keep(c, n.charAt(n.length() - 5) - '0'); return; }        // the one that is here
            Progress.keepApart(c, n, b);
            if (n.startsWith("persistent")) return;
            File[] runs = new File(org.tboi.recomp.Files.root(c), "isaacduo-copias/antes-de-importar").listFiles((d, x) -> x.matches("\\d{13}-gamestate[123]\\.dat"));
            if (runs == null) return;
            Arrays.sort(runs);                              // the name begins with when
            for (int i = 0; i < runs.length - RUNS; i++) if (!runs[i].delete()) Log.w(TAG, "cannot delete " + runs[i].getName());
        }
        @Override public boolean busy(int slot) { return org.tboi.recomp.Files.waiting(c, slot); }
        @Override public int runs() { GameImage.Version v = GameImage.of(new File(org.tboi.recomp.Files.root(c), "isaac.segs.bin")); return v != null ? v.runs : 0; }
        @Override public String state() { try { return new String(Files.readAllBytes(notes(c).toPath()), StandardCharsets.UTF_8); } catch (IOException none) { return ""; } }
        @Override public void state(String s) throws IOException { org.tboi.recomp.Files.copy(new ByteArrayInputStream(s.getBytes(StandardCharsets.UTF_8)), notes(c)); }
    }
}
