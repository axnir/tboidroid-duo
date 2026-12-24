/* TboiDroid Duo, Copyright (C) 2026 espi0207 <https://github.com/espi0207/tboidroid-duo>
 * SPDX-License-Identifier: GPL-3.0-only */
package org.tboi.recomp;

import android.content.Context;
import android.util.Log;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Copies of all the progress of each save (persistentgamedataN.dat, a few KB), made when the game opens and before anything
 * takes its place. The game itself keeps none: with that file goes everything.
 */
final class Progress {
    private Progress() { }

    private static final int CLOSE = 5, MOST = 30, LARGEST = 1 << 20;
    private static final Pattern NAME = Pattern.compile("persistentgamedata([1-3])\\.(\\d{8}-\\d{6})\\.dat"),
            IMPORTED = Pattern.compile("(\\d{13})-persistentgamedata([1-3])\\.dat");

    static final class Copy {
        final File file;
        final int slot;
        final long when;
        int secrets = -1, deaths;                           // -1: it could not be read
        Copy(File file, int slot, long when) { this.file = file; this.slot = slot; this.when = when; }
    }

    private static File folder(Context c) { return new File(Files.root(c), "isaacduo-copias/progreso"); }
    private static SimpleDateFormat stamp() { return new SimpleDateFormat("yyyyMMdd-HHmmss", Locale.ROOT); }

    /** The game is about to open: keeps what each save has, if it is not what the last copy has. */
    static void keep(Context c) {
        for (int slot = 1; slot <= 3; slot++) {
            try { keep(c, slot); } catch (IOException | RuntimeException e) { Log.w("IsaacDuo", "copy of the progress: " + e); }
        }
    }

    private static void keep(Context c, int slot) throws IOException {
        File now = Files.save(c, slot);
        if (!now.isFile() || now.length() == 0 || now.length() > LARGEST) return;
        byte[] b = java.nio.file.Files.readAllBytes(now.toPath());
        if (!isSave(b)) return;                             // a damaged one must not push the good ones out
        List<Copy> l = of(c, slot);
        if (!l.isEmpty() && l.get(0).file.length() == b.length && Arrays.equals(b, java.nio.file.Files.readAllBytes(l.get(0).file.toPath()))) return;
        Files.copy(new ByteArrayInputStream(b), new File(folder(c), "persistentgamedata" + slot + "." + stamp().format(new Date()) + ".dat"));
        thin(of(c, slot));
    }

    /** Leaves the last few, and before them one for each day. */
    private static void thin(List<Copy> l) {
        SimpleDateFormat day = new SimpleDateFormat("yyyyMMdd", Locale.ROOT);
        String last = "";
        int kept = 0;
        for (Copy x : l) {
            String d = day.format(new Date(x.when));
            if (kept < CLOSE || (kept < MOST && !d.equals(last))) { kept++; last = d; }
            else if (!x.file.delete()) Log.w("IsaacDuo", "cannot delete " + x.file.getName());
        }
    }

    private static List<Copy> of(Context c, int slot) {
        List<Copy> l = new ArrayList<>();
        File[] all = folder(c).listFiles();
        SimpleDateFormat s = stamp();
        if (all != null) for (File f : all) {
            Matcher m = NAME.matcher(f.getName());
            if (!m.matches() || m.group(1).charAt(0) - '0' != slot || !f.isFile()) continue;
            try { l.add(new Copy(f, slot, s.parse(m.group(2)).getTime())); } catch (ParseException e) { /* not one of ours */ }
        }
        l.sort((x, y) -> Long.compare(y.when, x.when));
        return l;
    }

    /** All there are for a save, the newest first, with what each one has. Those kept before importing are here too. */
    static List<Copy> all(Context c, int slot) {
        List<Copy> l = of(c, slot);
        File[] before = new File(Files.root(c), "isaacduo-copias/antes-de-importar").listFiles();
        if (before != null) for (File f : before) {
            Matcher m = IMPORTED.matcher(f.getName());
            if (m.matches() && m.group(2).charAt(0) - '0' == slot && f.isFile()) l.add(new Copy(f, slot, Long.parseLong(m.group(1))));
        }
        l.sort((x, y) -> Long.compare(y.when, x.when));
        for (Copy x : l) look(x);
        return l;
    }

    private static boolean isSave(byte[] b) { return b.length > 32 && new String(b, 0, 11, StandardCharsets.US_ASCII).equals("ISAACNGSAVE"); }

    /** The file is a row of parts: kind, room in memory, how many, and the things, of four bytes in kinds 2 and 3 and of one in
     *  the others. In 1 are the secrets, in 2 the counters. The first eight have to be whole: a file cut short is no use. */
    private static void look(Copy x) {
        try {
            if (x.file.length() > LARGEST) return;
            byte[] b = java.nio.file.Files.readAllBytes(x.file.toPath());
            if (!isSave(b)) return;
            ByteBuffer d = ByteBuffer.wrap(b).order(ByteOrder.LITTLE_ENDIAN);
            int secrets = 0, p = 0x14;
            for (int kind = 1; kind <= 8; kind++) {
                if (p + 12 > b.length || d.getInt(p) != kind) return;
                long n = d.getInt(p + 8), bytes = kind == 2 || kind == 3 ? n * 4 : n;
                p += 12;
                if (n < 0 || bytes > b.length - p) return;
                if (kind == 1) for (int i = 1; i < n; i++) if (b[p + i] != 0) secrets++;
                if (kind == 2 && n > DEATHS) x.deaths = d.getInt(p + 4 * DEATHS);
                p += (int) bytes;
            }
            x.secrets = secrets;
        } catch (IOException | RuntimeException e) { Log.w("IsaacDuo", "copy " + x.file.getName() + ": " + e); }
    }
    private static final int DEATHS = 10;

    /** Puts a copy back. What the save has now is kept first, so this can be undone the same way. */
    static Files.Result restore(Context c, Copy x) {
        try {
            byte[] b = java.nio.file.Files.readAllBytes(x.file.toPath());
            if (!isSave(b)) throw new IOException(x.file.getName());
            keep(c, x.slot);
            Files.copy(new ByteArrayInputStream(b), Files.save(c, x.slot));
            return new Files.Result(true, c.getString(R.string.copy_done, x.slot));
        } catch (IOException | RuntimeException e) {
            return new Files.Result(false, c.getString(R.string.save_failed, String.valueOf(e.getMessage())));
        }
    }
}
