/* TboiDroid Duo, Copyright (C) 2026 espi0207 <https://github.com/espi0207/tboidroid-duo>
 * SPDX-License-Identifier: GPL-3.0-only */
package org.tboi.recomp;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * The game throws away a run that it cannot read: one of the PC with a character of a mod that is not here, or a damaged
 * file. It would look as if it had ended, and with the saves in Steam it would be deleted there too. The native side notes
 * which (duo_runs.h, duo_saves.h), and it goes back to its place: the first, from the copy that is made on opening the
 * game (gamestateN.dat); a damaged one, from the second copy made each time that the game saves (gamestateN.ultima.dat).
 * That one has to be of the same moment: the game takes a run only with the progress that was saved with it.
 * Nothing of Android here: android/test/RunsTest.java tries it.
 */
final class Runs {
    private Runs() { }
    /** Beside the copies, one after another: 1 to 3, the save whose run it did not understand; 4 to 6, damaged; 7 to 9, the
     *  game deleted the file, which it does with those too; a to c, it deleted one saved in that same session: it ended. */
    static final String THROWN = "no-leidas.txt";

    private static File now(File saves, int slot) { return new File(saves, "gamestate" + slot + ".dat"); }
    private static File opened(File copies, int slot) { return new File(copies, "gamestate" + slot + ".dat"); }
    private static File second(File copies, int slot) { return new File(copies, "gamestate" + slot + ".ultima.dat"); }
    private static File progress(File saves, int slot) { return new File(saves, "persistentgamedata" + slot + ".dat"); }
    /** The progress that goes with a copy of a run. */
    private static File with(File copy) { return new File(copy.getPath().replaceFirst("\\.dat$", ".progreso.dat")); }
    /** The run that was there before the player put another one, or other progress. */
    private static File aside(File copies, int slot) { return new File(copies, "gamestate" + slot + ".antes.dat"); }

    private static void put(File from, File to) throws IOException {
        File half = new File(to.getPath() + ".back");
        try {
            Files.copy(from.toPath(), half.toPath(), StandardCopyOption.REPLACE_EXISTING);
            try (FileOutputStream f = new FileOutputStream(half, true)) { f.getFD().sync(); }      // or a power cut could leave the name without the contents
            half.setLastModified(from.lastModified());
            Files.move(half.toPath(), to.toPath(), StandardCopyOption.REPLACE_EXISTING);
        } finally { half.delete(); }
    }

    /** Whether it begins as a run does. One left empty or full of zeros does not. */
    private static boolean isRun(File f) throws IOException {
        byte[] h = new byte[11];
        try (InputStream in = new FileInputStream(f)) { return in.read(h) == h.length && new String(h, StandardCharsets.US_ASCII).equals("ISAACNG_GSR"); }
    }

    private static boolean same(File a, File b) throws IOException {
        return a.length() == b.length() && Arrays.equals(Files.readAllBytes(a.toPath()), Files.readAllBytes(b.toPath()));
    }

    /** Something other than the game has put a run there, or taken it away: the second copy is not of that one. */
    static synchronized void changed(File copies, int slot) throws IOException { Files.deleteIfExists(second(copies, slot).toPath()); }

    /** Whether a is b cut short: only its beginning, or with nothing but zeros from some point on. */
    static boolean cut(byte[] a, byte[] b) {
        int n = 0;
        while (n < a.length && n < b.length && a[n] == b[n]) n++;
        if (n == a.length) return a.length < b.length;
        for (int i = n; i < a.length; i++) if (a[i] != 0) return false;
        return a.length <= b.length;
    }

    /** An empty one is a run that was lost (back()). */
    static boolean inProgress(File run) { return run.isFile() && run.length() > 0; }

    /** Whether this is the run, or the progress, as the game wrote it, which is what the second copy is there for. One in doubt does not go to
     *  Steam, over a good one: it waits until the game saves it. That is also why the second copy goes when it is put in its
     *  place: it may be damaged too, and it would vouch for itself. */
    static synchronized boolean sure(File copies, String name, byte[] b) throws IOException {
        File f = new File(copies, name.replaceFirst("\\.dat$", ".ultima.dat"));
        return f.isFile() && f.length() == b.length && Arrays.equals(Files.readAllBytes(f.toPath()), b);
    }

    /** One of the two is the other cut short: the whole one goes in its place. Different in another way, the game will say. */
    private static void mend(File saves, File copies, int slot) throws IOException {
        File now = now(saves, slot), second = second(copies, slot);
        if (!now.isFile() || !second.isFile()) return;
        byte[] a = Files.readAllBytes(now.toPath()), b = Files.readAllBytes(second.toPath());
        if (cut(a, b) && isRun(second)) { put(second, now); Files.delete(second.toPath()); }
        else if (cut(b, a)) Files.delete(second.toPath());
    }

    /** A run and its progress take their places together, with a mark meanwhile (duo_saves.h). If a cut left them at half: to the end. */
    static synchronized void finish(File saves, File copies) throws IOException {
        for (int slot = 1; slot <= 3; slot++) {
            File mark = new File(saves, "par" + slot);
            if (!mark.isFile()) {
                // a run whose progress did not come: the second copy is of that one, and the one that is there is the one before
                if (Files.deleteIfExists(new File(saves, "gamestate" + slot + ".dat.tmp").toPath())) changed(copies, slot);
                Files.deleteIfExists(new File(saves, "persistentgamedata" + slot + ".dat.tmp").toPath());
                mend(saves, copies, slot);
                continue;
            }
            for (String n : new String[] { "gamestate" + slot + ".dat", "persistentgamedata" + slot + ".dat" }) {
                File from = new File(saves, n + ".tmp");
                if (from.isFile()) Files.move(from.toPath(), new File(saves, n).toPath(), StandardCopyOption.REPLACE_EXISTING);
            }
            Files.delete(mark.toPath());
        }
    }

    private static void pair(File run, File progress, File copy) throws IOException { put(run, copy); put(progress, with(copy)); }

    /** The runs that the player can go back to in a save, the last first: each one with its progress, and not the one that is there. */
    static synchronized List<File> earlier(File saves, File copies, int slot) {
        List<File> l = new ArrayList<>();
        for (File f : new File[] { aside(copies, slot), opened(copies, slot) }) try {
            if (!f.isFile() || !with(f).isFile() || !isRun(f) || now(saves, slot).isFile() && same(f, now(saves, slot)) || !l.isEmpty() && same(f, l.get(0))) continue;
            l.add(f);
        } catch (IOException e) { /* not that one */ }
        return l;
    }

    /** One of those takes its place, with its progress, and what was there is the one that can be gone back to. */
    static synchronized void swap(File saves, File copies, int slot, File chosen) throws IOException {
        File now = now(saves, slot), progress = progress(saves, slot), aside = aside(copies, slot);
        put(chosen, new File(now.getPath() + ".tmp"));
        put(with(chosen), new File(progress.getPath() + ".tmp"));
        if (now.isFile() && progress.isFile()) pair(now, progress, aside);
        changed(copies, slot);
        Files.write(new File(saves, "par" + slot).toPath(), new byte[0]);
        finish(saves, copies);
    }

    /** The same without taking it away. */
    static synchronized boolean copyAside(File saves, File copies, int slot) throws IOException {
        File now = now(saves, slot), progress = progress(saves, slot), opened = opened(copies, slot);
        if (!now.isFile() || !progress.isFile() || !isRun(now) || !second(copies, slot).isFile() && !(opened.isFile() && same(now, opened))) return false;
        pair(now, progress, aside(copies, slot));
        return true;
    }

    /** Other progress is about to be put there, with which the game would throw the run away: it is set aside with its own.
     *  Not one that has just been brought (changed): that one goes with what is coming. */
    static synchronized boolean setAside(File saves, File copies, int slot) throws IOException {
        if (!copyAside(saves, copies, slot)) return false;
        Files.delete(now(saves, slot).toPath());
        changed(copies, slot);
        return true;
    }

    /** The game is about to open: a copy of each run as it is now. One that does not even begin as a run is put right already. */
    static synchronized void keep(File saves, File copies) throws IOException {
        for (int slot = 1; slot <= 3; slot++) {
            File now = now(saves, slot), second = second(copies, slot);
            if (!now.isFile()) { Files.deleteIfExists(second.toPath()); continue; }          // it ended
            if (!isRun(now)) { if (second.isFile()) { put(second, now); Files.delete(second.toPath()); } else continue; }
            copies.mkdirs();
            if (!opened(copies, slot).isFile() || !with(opened(copies, slot)).isFile() || !same(now, opened(copies, slot))) {
                Files.deleteIfExists(with(opened(copies, slot)).toPath());      // never one with the progress of another
                put(now, opened(copies, slot));
                if (progress(saves, slot).isFile()) put(progress(saves, slot), with(opened(copies, slot)));
            }
        }
    }

    /** Those that the game threw away come back; how many. Once: what is imported later stays as it is. */
    static synchronized int back(File saves, File copies) {
        File note = new File(copies, THROWN);
        String all;
        try { all = new String(Files.readAllBytes(note.toPath()), StandardCharsets.ISO_8859_1); } catch (IOException none) { return 0; }
        int n = 0;
        for (int slot = 1; slot <= 3; slot++) {
            File to = now(saves, slot), opened = opened(copies, slot), second = second(copies, slot);
            boolean strange = all.indexOf('0' + slot) >= 0, damaged = all.indexOf('3' + slot) >= 0, deleted = all.indexOf('6' + slot) >= 0, ended = all.indexOf('a' + slot - 1) >= 0;
            try {
                if (to.exists()) continue;                                      // never over another one
                if (strange) { if (opened.isFile()) { put(opened, to); n++; } }
                else if (ended) Files.deleteIfExists(second.toPath());
                else if (damaged) {
                    if (second.isFile() && !(opened.isFile() && same(second, opened))) { put(second, to); Files.deleteIfExists(with(opened).toPath()); put(second, opened); Files.delete(second.toPath()); n++; }
                    else {                                                      // the second one is the same: it would be thrown away again
                        Files.deleteIfExists(second.toPath());
                        Files.createFile(to.toPath());                          // lost, which is not the same as ended: SaveSync does not delete Steam's
                    }
                } else if (deleted) Files.deleteIfExists(second.toPath());
            } catch (IOException e) { return n; }                               // the note stays, for the next time
        }
        note.delete();
        return n;
    }
}
