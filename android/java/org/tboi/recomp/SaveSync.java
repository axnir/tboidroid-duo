/* TboiDroid Duo, Copyright (C) 2026 espi0207 <https://github.com/espi0207/tboidroid-duo>
 * SPDX-License-Identifier: GPL-3.0-only */
package org.tboi.recomp;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;

/**
 * The saves of this device and those in Steam's cloud, made the same. Nothing of Android here: SteamCloud.java brings the
 * files and the connection, and android/test/SaveSyncTest.java tries it.
 *
 * A save is its progress and its run in progress, and they go together: never the progress of one side with the run of the
 * other. What each side had the last time is noted, so what has changed since is known:
 *   only one of them has changed     that one goes to the other side
 *   both, or it is the first time    the player chooses; until they do, nothing moves
 *   it would leave fewer secrets     the same
 *   the run here is damaged          Steam's comes back, if the progress is the same; if not, nothing moves
 *   Steam's run is of a newer game   nothing moves: the game here would throw it away, and it would look as if it had ended
 * What is about to be replaced is kept first, and if it cannot be kept it is not replaced.
 */
final class SaveSync {
    private SaveSync() { }

    static final class Entry {
        final String sha; final long when;                  // SHA-1, and seconds
        Entry(String sha, long when) { this.sha = sha.toLowerCase(Locale.ROOT); this.when = when; }
    }
    interface Cloud {
        Map<String, Entry> list() throws IOException;       // all of them, or it fails
        byte[] get(String name) throws IOException;
        void put(String name, byte[] b) throws IOException;
        void delete(String name) throws IOException;
        /** Around what goes up and what is deleted, so that Steam knows when it is over. It fails if now is not the moment. */
        default void begin(List<String> up, List<String> gone) throws IOException { }
        default void end(boolean ok) { }
    }
    interface Local {
        byte[] read(String name) throws IOException;        // null: there is none
        void write(String name, byte[] b, long when) throws IOException;
        void delete(String name) throws IOException;
        /** Before it is replaced. chosen: the player preferred the other one, and nothing of this is in it. */
        void keep(String name, byte[] b, boolean chosen) throws IOException;
        /** Not now: something else is to be done with that save first. */
        boolean busy(int slot);
        String state();
        void state(String s) throws IOException;
        /** Whether a run, or the progress, is as the game wrote it. */
        boolean sure(String name, byte[] b) throws IOException;
        /** The newest version of a run that the game here understands. It throws away one that it does not. */
        int runs();
        /** All of it or, if it is no longer the moment, nothing. */
        void together(Moves m) throws IOException;
        default long when(String name) { return 0; }
    }
    interface Moves { void go() throws IOException; }
    /** What one side has, for the player to choose. what: which one it is. */
    static final class Side { int secrets, deaths; boolean run; long when; String what; }
    static final int LATER = 0, HERE = 1, STEAM = 2;
    interface Ask { int which(int slot, Side here, Side steam); }

    /** Saves that came, that went, that wait for the player to choose, and that were left alone: not whole, with a run of a
     *  newer version of the game, or with one that may not be as the game wrote it. */
    static final class Outcome { int down, up, waiting, broken, newer, unsure; }

    /** With the game closed. ask null: what has to be asked waits. */
    static Outcome run(String account, Local d, Cloud c, Ask ask) throws IOException { return new Work(account, d, c, ask, false).all(); }
    /** With the game open, which has its saves in memory: only sends what is new here, if nothing is new there. */
    static Outcome leave(String account, Local d, Cloud c) throws IOException { return new Work(account, d, c, null, true).all(); }

    /** Whether there is anything here that was not here the last time: without it there is no need to go and ask. */
    static boolean news(String account, Local d) throws IOException {
        Work w = new Work(account, d, null, null, true);
        w.remember();
        for (int slot = 1; slot <= 3; slot++) for (String n : new String[] { progress(slot), game(slot) }) {
            byte[] b = w.mine(n);
            String[] was = w.last.get(n);
            if (!(b == null ? NONE : sha(b)).equals(was == null ? NONE : was[0])) return true;
        }
        return false;
    }

    // ---- the files --------------------------------------------------------------------------------------------------

    static String progress(int slot) { return "persistentgamedata" + slot + ".dat"; }
    static String game(int slot) { return "gamestate" + slot + ".dat"; }
    /** Its name in the cloud: Repentance+ has its own, beside those of the versions before it. */
    static String there(String name) { return "rep+" + name; }

    static String sha(byte[] b) {
        try {
            StringBuilder s = new StringBuilder();
            for (byte x : MessageDigest.getInstance("SHA-1").digest(b)) s.append(Character.forDigit(x >> 4 & 15, 16)).append(Character.forDigit(x & 15, 16));
            return s.toString();
        } catch (NoSuchAlgorithmException e) { throw new IllegalStateException(e); }
    }

    /** {secrets, deaths, whether there is anything at all}, or null: it is not a save, or not a whole one.
     *  The file is a row of parts: kind, room in memory, how many, and the things, of four bytes in kinds 2 and 3 and of one in
     *  the others. In 1 are the secrets, in 2 the counters. The first eight have to be whole: a file cut short is no use. */
    static int[] look(byte[] b) {
        if (b.length <= 32 || !new String(b, 0, 11, StandardCharsets.US_ASCII).equals("ISAACNGSAVE")) return null;
        ByteBuffer d = ByteBuffer.wrap(b).order(ByteOrder.LITTLE_ENDIAN);
        int[] r = new int[3];
        int p = 0x14;
        for (int kind = 1; kind <= 8; kind++) {
            if (p + 12 > b.length || d.getInt(p) != kind) return null;
            long n = d.getInt(p + 8), bytes = kind == 2 || kind == 3 ? n * 4 : n;
            p += 12;
            if (n < 0 || bytes > b.length - p) return null;
            if (kind == 1) for (int i = 1; i < n; i++) if (b[p + i] != 0) r[0]++;
            if (kind == 2 && n > DEATHS) r[1] = d.getInt(p + 4 * DEATHS);
            for (int i = 0; i < bytes && r[2] == 0; i++) if (b[p + i] != 0) r[2] = 1;
            p += (int) bytes;
        }
        return r;
    }
    private static final int DEATHS = 10;
    /** "ISAACNG_GSR0171": the number is the version of the run. */
    private static boolean isRun(byte[] b) { return b.length > 16 && new String(b, 0, 15, StandardCharsets.US_ASCII).matches("ISAACNG_GSR\\d{4}"); }
    private static int version(byte[] run) { return Integer.parseInt(new String(run, 11, 4, StandardCharsets.US_ASCII)); }

    // ---- one time through ---------------------------------------------------------------------------------------------

    private static final String NONE = "-";
    private static final class Work {
        final String account; final Local d; final Cloud c; final Ask ask; final boolean leaving;
        final Map<String, String[]> last = new TreeMap<>();           // name: what was here and what was there, the last time
        final Outcome o = new Outcome();
        Map<String, Entry> cloud;

        Work(String account, Local d, Cloud c, Ask ask, boolean leaving) { this.account = account; this.d = d; this.c = c; this.ask = ask; this.leaving = leaving; }

        void remember() {
            String[] lines = d.state().split("\n");
            if (lines[0].equals("account " + account)) for (String l : lines) {
                String[] w = l.split(" ");
                if (w.length == 3 && w[1].matches("-|[0-9a-f]{40}") && w[2].matches("-|[0-9a-f]{40}")) last.put(w[0], new String[] { w[1], w[2] });
            }
        }

        Outcome all() throws IOException {
            remember();
            cloud = c.list();
            for (int s = 1; s <= 3; s++) if (!d.busy(s)) one(s);
            return o;
        }

        void note(String name, String here, String there) throws IOException {
            String[] was = last.put(name, new String[] { here, there });
            if (was != null && was[0].equals(here) && was[1].equals(there)) return;
            StringBuilder s = new StringBuilder("account " + account + "\n");
            for (Map.Entry<String, String[]> e : last.entrySet()) s.append(e.getKey()).append(' ').append(e.getValue()[0]).append(' ').append(e.getValue()[1]).append('\n');
            d.state(s.toString());
        }

        byte[] mine(String name) throws IOException { byte[] b = d.read(name); return b == null || b.length == 0 ? null : b; }
        String his(String name) { Entry e = cloud.get(there(name)); return e == null ? NONE : e.sha; }
        byte[] fetch(String name) throws IOException {
            byte[] b = c.get(there(name));
            if (!sha(b).equals(his(name))) throw new IOException(name + ": not what the list says");
            return b;
        }
        boolean changed(String name, String now, int side) { String[] w = last.get(name); return w == null || !w[side].equals(now); }

        void one(int slot) throws IOException {
            String p = progress(slot), r = game(slot);
            byte[] hp = mine(p), run = d.read(r), hr = run != null && run.length == 0 && his(r).equals(NONE) ? null : run;
            boolean lost = hr != null && !isRun(hr);
            String hps = hp == null ? NONE : sha(hp), hrs = hr == null ? NONE : sha(hr), cps = his(p), crs = his(r);
            boolean sameP = hps.equals(cps), sameR = hrs.equals(crs), known = last.containsKey(p);
            if (sameP && sameR) { note(p, hps, cps); note(r, hrs, crs); return; }

            boolean here = !sameP && changed(p, hps, 0) || !sameR && changed(r, hrs, 0), there = !sameP && changed(p, cps, 1) || !sameR && changed(r, crs, 1);
            if (known && !here && !there) return;
            if (known && leaving && there) { if (here) o.waiting++; return; }

            int[] h = hp == null ? null : look(hp);
            if (hp != null && h == null || lost && (leaving || !sameP && ask == null || crs.equals(NONE))) { o.broken++; return; }
            byte[] cp = sameP ? hp : cps.equals(NONE) ? null : fetch(p), cr = sameR ? hr : crs.equals(NONE) ? null : fetch(r);
            int[] s = cp == null ? null : look(cp);
            if (cp != null && s == null || cr != null && (!isRun(cr) || hr != null && !sameR && Runs.cut(cr, hr))) { o.broken++; return; }
            if (!sameR && cr != null && version(cr) > d.runs()) { o.newer++; return; }

            boolean noneHere = (hr == null || lost) && (hp == null || h[2] == 0), noneThere = cr == null && (cp == null || s[2] == 0);
            int way;
            if (noneHere && noneThere) { note(p, hps, cps); note(r, hrs, crs); return; }
            if (hp == null || cp == null) {
                if (hp == null && cp == null) return;                  // a run without its progress is nothing
                way = hp == null ? STEAM : HERE;
            } else if (!known) way = noneHere ? STEAM : noneThere ? HERE : sameP && hr == null ? STEAM : sameP && cr == null ? HERE : LATER;
            else if (lost) way = sameP ? STEAM : LATER;            // with other progress, only if the player says so
            else if (here && there) way = LATER;
            else if (here) way = h[0] < s[0] ? LATER : HERE;
            else way = s[0] < h[0] ? LATER : STEAM;

            boolean chosen = way == LATER;
            if (chosen) {
                if (ask != null) way = ask.which(slot, side(h, lost ? null : hr, hps + hrs, Math.max(d.when(p), hr == null ? 0 : d.when(r))), side(s, cr, cps + crs, Math.max(when(p), when(r))));
                if (way != HERE && way != STEAM) { o.waiting++; return; }
            }
            if (way == STEAM && leaving) return;
            if (way == HERE && (!sameP && !d.sure(p, hp) || !sameR && hr != null && !lost && !d.sure(r, hr))) { o.unsure++; return; }      // it could go over a good one

            if (way == HERE) {
                byte[] goes = lost ? null : hr;                         // what was lost here does not go: the save goes without a run
                String goesSha = lost ? NONE : hrs;
                if (!sameP && cp != null && s[2] != 0 && (chosen || changed(p, cps, 1))) d.keep(p, cp, true);
                if (!sameR && cr != null && (chosen || changed(r, crs, 1))) d.keep(r, cr, true);
                List<String> up = new ArrayList<>(), gone = new ArrayList<>();
                if (!sameP) up.add(there(p));
                if (!sameR) (goes == null ? gone : up).add(there(r));
                c.begin(up, gone);
                boolean ok = false;
                try {
                    if (!sameP) { c.put(there(p), hp); note(p, hps, hps); }
                    if (!sameR) { if (goes == null) c.delete(there(r)); else c.put(there(r), goes); note(r, goesSha, goesSha); }
                    ok = true;
                } finally { c.end(ok); }
                if (sameP) note(p, hps, cps);
                if (sameR) note(r, hrs, crs);
                o.up++;
            } else d.together(() -> {
                if (!sameP && hp != null && h[2] != 0) d.keep(p, hp, chosen);
                if (!sameR && hr != null && !lost) d.keep(r, hr, chosen);
                if (!sameP) { d.write(p, cp, when(p)); note(p, cps, cps); }
                if (!sameR && cr != null) d.keep(r, cr, true);          // with other mods the game here does not open it, and a new run would go over it
                if (!sameR) { if (cr == null) d.delete(r); else d.write(r, cr, when(r)); note(r, crs, crs); }
                if (sameP) note(p, hps, cps);
                if (sameR) note(r, hrs, crs);
                o.down++;
            });
        }

        long when(String name) { Entry e = cloud.get(there(name)); return e == null ? 0 : e.when; }
        static Side side(int[] l, byte[] run, String what, long when) { Side s = new Side(); s.what = what; if (l != null) { s.secrets = l[0]; s.deaths = l[1]; } s.run = run != null; s.when = when; return s; }
    }
}
