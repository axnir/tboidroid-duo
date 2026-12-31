/* TboiDroid Duo, Copyright (C) 2026 espi0207 <https://github.com/espi0207/tboidroid-duo>
 * SPDX-License-Identifier: GPL-3.0-only */
package org.tboi.recomp;

import android.content.ContentResolver;
import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.os.StatFs;
import android.provider.DocumentsContract;
import android.provider.OpenableColumns;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.text.DateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Isaac Duo: what the start menu does with files: the game's, the languages', the mods' and the saves. */
final class Files {
    static final class Result {
        final boolean ok; final String message;
        Result(boolean ok, String message) { this.ok = ok; this.message = message; }
    }
    interface Progress { void at(String file, int percent); }

    private Files() { }

    /** The game's folder: where it is, or where an import puts it. */
    static File root(Context c) {
        File ext = c.getExternalFilesDir(null);
        File r = BundledMods.gameRoot(c.getFilesDir().getAbsolutePath(), ext != null ? ext.getAbsolutePath() : null);
        return r != null ? r : new File(c.getFilesDir(), "game");
    }

    static boolean installed(Context c) {
        File r = root(c);
        return new File(r, "isaac.segs.bin").isFile() && new File(r, "guest/resources/packed/afterbirthp.a").isFile();
    }

    static long size(File f) {
        if (f.isFile()) return f.length();
        long n = 0;
        File[] in = f.listFiles();
        if (in != null) for (File x : in) n += size(x);
        return n;
    }

    static void copy(InputStream in, File to) throws IOException {
        to.getParentFile().mkdirs();
        File part = new File(to.getPath() + ".part");
        try (OutputStream o = new FileOutputStream(part)) {
            byte[] b = new byte[1 << 18];
            for (int n; (n = in.read(b)) > 0; ) o.write(b, 0, n);
            if (to.getName().endsWith(".dat")) ((FileOutputStream) o).getFD().sync();       // a save: a power cut must not leave the name without the contents
        }
        if (!part.renameTo(to)) { part.delete(); throw new IOException(to.getName()); }
    }

    static String name(ContentResolver cr, Uri u) {
        try (Cursor c = cr.query(u, new String[] { OpenableColumns.DISPLAY_NAME }, null, null, null)) {
            if (c != null && c.moveToFirst() && c.getString(0) != null) return c.getString(0);
        } catch (RuntimeException ignored) { }
        return String.valueOf(u.getLastPathSegment());
    }

    // ---- a picked folder ---------------------------------------------------------------------------------

    static final class Doc {
        String id, name; long size; boolean dir;
    }

    private static List<Doc> list(ContentResolver cr, Uri tree, String id) {
        List<Doc> out = new ArrayList<>();
        try (Cursor c = cr.query(DocumentsContract.buildChildDocumentsUriUsingTree(tree, id), new String[] {
                DocumentsContract.Document.COLUMN_DOCUMENT_ID, DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                DocumentsContract.Document.COLUMN_MIME_TYPE, DocumentsContract.Document.COLUMN_SIZE }, null, null, null)) {
            while (c != null && c.moveToNext()) {
                Doc d = new Doc();
                d.id = c.getString(0);
                d.name = c.getString(1);
                d.dir = DocumentsContract.Document.MIME_TYPE_DIR.equals(c.getString(2));
                d.size = c.isNull(3) ? 0 : c.getLong(3);
                // a name is one name: nothing that climbs out of the folder it is copied to
                if (d.name == null || d.name.isEmpty() || d.name.contains("/") || d.name.equals("..") || d.name.equals(".")) continue;
                out.add(d);
            }
        }
        return out;
    }

    private static Doc child(List<Doc> in, String name) {
        for (Doc d : in) if (d.name.equalsIgnoreCase(name)) return d;
        return null;
    }

    private static long treeSize(ContentResolver cr, Uri tree, Doc d) {
        if (!d.dir) return d.size;
        long n = 0;
        for (Doc x : list(cr, tree, d.id)) n += treeSize(cr, tree, x);
        return n;
    }

    private static final class Copier {
        final ContentResolver cr; final Uri tree; final Progress p; final long total; long done;
        Copier(ContentResolver cr, Uri tree, long total, Progress p) { this.cr = cr; this.tree = tree; this.total = Math.max(1, total); this.p = p; }
        void copy(Doc d, File to) throws IOException {
            if (d.dir) {
                to.mkdirs();
                for (Doc x : list(cr, tree, d.id)) copy(x, new File(to, x.name));
                return;
            }
            p.at(d.name, (int) (done * 100 / total));
            // a file already there with the same size stays: an import that was cut short goes on where it stopped
            if (!(to.isFile() && to.length() == d.size && d.size > 0)) {
                try (InputStream in = cr.openInputStream(DocumentsContract.buildDocumentUriUsingTree(tree, d.id))) {
                    if (in == null) throw new IOException(d.name);
                    Files.copy(in, to);
                }
            }
            done += d.size;
            p.at(d.name, (int) (done * 100 / total));
        }
    }

    // What the game reads from its folder. The rest of a Steam copy (repentance.a, Windows' libraries...) it never opens.
    private static final String[] ARCHIVES = { "afterbirth.a", "afterbirthp.a", "animations.a", "config.a", "fonts.a", "graphics.a",
            "music.a", "rooms.a", "sfx.a", "videos.a" };

    /** The first folder, from the picked one down to two levels in, that holds all these names. */
    private static List<Doc> find(ContentResolver cr, Uri tree, List<Doc> here, int deeper, String... names) {
        boolean all = true;
        for (String n : names) all &= child(here, n) != null;
        if (all) return here;
        if (deeper > 0) for (Doc d : here) if (d.dir && !d.name.startsWith(".")) {
            List<Doc> f = find(cr, tree, list(cr, tree, d.id), deeper - 1, names);
            if (f != null) return f;
        }
        return null;
    }

    private static Result space(Context c, File dest, long total) {
        dest.mkdirs();
        long have = size(new File(dest, "guest")), free = new StatFs(dest.getPath()).getAvailableBytes();
        return total - have <= free - (200L << 20) ? null : new Result(false, c.getString(R.string.imp_no_space, (total - have) / 1e9, free / 1e9));
    }

    /**
     * The game, from its Steam folder: the archives and scripts are copied and isaac.segs.bin is made from
     * isaac-ng.exe (GameImage). A folder already prepared (isaac.segs.bin and guest) works too, and so does the
     * resources folder alone, to add languages to a game that is already here.
     */
    static Result importGame(Context c, Uri tree, Progress p) {
        ContentResolver cr = c.getContentResolver();
        try {
            List<Doc> top = list(cr, tree, DocumentsContract.getTreeDocumentId(tree));
            File dest = root(c);
            List<Doc> ready = find(cr, tree, top, 1, "isaac.segs.bin", "guest");
            if (ready != null) {
                Doc segs = child(ready, "isaac.segs.bin"), guest = child(ready, "guest");
                long total = segs.size + treeSize(cr, tree, guest);
                Result no = space(c, dest, total + (90L << 20));      // and the translated program
                if (no != null) return no;
                Copier k = new Copier(cr, tree, total, p);
                k.copy(guest, new File(dest, "guest"));
                k.copy(segs, new File(dest, "isaac.segs.bin"));          // last: with it in place the game counts as there
                return ready(c, p);
            }
            List<Doc> steam = find(cr, tree, top, 2, "isaac-ng.exe", "resources");
            if (steam != null) return importSteam(c, cr, tree, steam, dest, p);

            // no .exe: the resources folder, or its packed folder, for the languages in it
            List<Doc> here = top;
            for (String step : new String[] { "resources", "packed" }) {
                Doc d = child(here, step);
                if (d != null && d.dir) here = list(cr, tree, d.id);
            }
            List<Doc> packs = languages(here);
            if (packs.isEmpty()) return new Result(false, c.getString(R.string.imp_nothing));
            if (!installed(c)) return new Result(false, c.getString(R.string.imp_whole_folder));
            long total = 0;
            for (Doc d : packs) total += d.size;
            Copier k = new Copier(cr, tree, total, p);
            StringBuilder names = new StringBuilder();
            for (Doc d : packs) {
                k.copy(d, new File(dest, "guest/resources/packed/" + d.name.toLowerCase(Locale.ROOT)));
                names.append(names.length() > 0 ? ", " : "").append(GameLanguage.name(GameLanguage.ofArchive(d.name)));
            }
            return new Result(true, c.getString(R.string.imp_langs, names));
        } catch (IOException | RuntimeException e) {
            android.util.Log.w("IsaacDuo", "import", e);
            return new Result(false, c.getString(R.string.imp_failed, String.valueOf(e.getMessage())));
        }
    }

    /** The end of an import: the game is there; its program is translated for this device. */
    private static Result ready(Context c, Progress p) {
        if (!installed(c)) return new Result(false, c.getString(R.string.imp_nothing));
        try { GameCode.prepare(c, p); }
        catch (IOException | UnsatisfiedLinkError e) {
            android.util.Log.w("IsaacDuo", "game code", e);
            return new Result(false, c.getString(R.string.code_failed));
        }
        return new Result(true, c.getString(R.string.imp_done));
    }

    private static List<Doc> languages(List<Doc> packed) {
        List<Doc> r = new ArrayList<>();
        for (Doc d : packed) if (!d.dir && GameLanguage.ofArchive(d.name) != null) r.add(d);
        return r;
    }

    private static Result importSteam(Context c, ContentResolver cr, Uri tree, List<Doc> steam, File dest, Progress p) throws IOException {
        // the .exe first: another version of the game stops here, before a gigabyte is copied
        List<Doc> programs = new ArrayList<>();
        programs.add(child(steam, "isaac-ng.exe"));
        for (Doc d : steam) if (!d.dir && d != programs.get(0) && GameImage.maybe(d.name)) programs.add(d);   // as Steam left it, if something has changed it
        byte[] program = null, first = null;
        for (Doc d : programs) {
            if (d.size > 64 << 20) continue;
            p.at(d.name, 0);
            byte[] b = read(cr, tree, d);
            if (first == null) first = b;
            if (GameImage.of(b) != null) { program = b; break; }
        }
        if (program == null) return new Result(false, notThisOne(c, first));

        List<Doc> resources = list(cr, tree, child(steam, "resources").id);
        Doc packedDir = child(resources, "packed"), scripts = child(resources, "scripts");
        if (packedDir == null) return new Result(false, c.getString(R.string.imp_missing, "resources/packed"));
        if (scripts == null) return new Result(false, c.getString(R.string.imp_missing, "resources/scripts"));
        List<Doc> packed = list(cr, tree, packedDir.id), take = new ArrayList<>();
        for (String n : ARCHIVES) {
            Doc d = child(packed, n);
            if (d == null || d.size == 0) return new Result(false, c.getString(R.string.imp_missing, "resources/packed/" + n));
            take.add(d);
        }
        take.addAll(languages(packed));
        long total = treeSize(cr, tree, scripts);
        for (Doc d : take) total += d.size;
        Map<String, Doc> workshop = new LinkedHashMap<>();
        for (String n : new String[] { BundledMods.EID, BundledMods.BARS }) {
            Doc m = workshopMod(c, cr, tree, steam, n);
            if (m != null) { workshop.put(n, m); total += treeSize(cr, tree, m); }
        }
        Result no = space(c, dest, total + (90L << 20));      // and the translated program
        if (no != null) return no;

        File guest = new File(dest, "guest"), segs = new File(dest, "isaac.segs.bin");
        Copier k = new Copier(cr, tree, total, p);
        k.copy(scripts, new File(guest, "resources/scripts"));
        for (Doc d : take) k.copy(d, new File(guest, "resources/packed/" + d.name.toLowerCase(Locale.ROOT)));
        for (Map.Entry<String, Doc> m : workshop.entrySet()) k.copy(m.getValue(), new File(dest, "mods/" + m.getKey()));
        Doc path = child(steam, "savedatapath.txt");                     // only informative, but the game looks at it
        if (path != null) k.copy(path, new File(guest, path.name));
        copy(new java.io.ByteArrayInputStream(GameImage.segments(program)), segs);       // last: with it the game counts as there
        return ready(c, p);
    }

    private static byte[] read(ContentResolver cr, Uri tree, Doc d) throws IOException {
        try (InputStream in = cr.openInputStream(DocumentsContract.buildDocumentUriUsingTree(tree, d.id))) {
            if (in == null) throw new IOException(d.name);
            java.io.ByteArrayOutputStream o = new java.io.ByteArrayOutputStream(10 << 20);
            byte[] b = new byte[1 << 18];
            for (int n; (n = in.read(b)) > 0; ) o.write(b, 0, n);
            return o.toByteArray();
        }
    }

    private static String sha(byte[] b) { try { return GameImage.sha256(b); } catch (IOException e) { return "?"; } }

    /** What to tell about a program that is none of ours: which game it is, and what to do. */
    private static String notThisOne(Context c, byte[] exe) {
        String t = exe == null ? null : GameImage.title(exe);
        android.util.Log.w("IsaacDuo", "isaac-ng.exe: " + (exe == null ? "too big" : exe.length + " bytes, " + t + ", " + sha(exe)));
        if (t == null) return c.getString(R.string.imp_version, GameImage.versions());
        int why = GameImage.why(exe);
        if (why == GameImage.NO_PLUS) return c.getString(R.string.imp_no_plus, t);
        if (why == GameImage.CHANGED) return c.getString(R.string.imp_changed, t);
        return c.getString(R.string.imp_version_is, t, GameImage.versions());
    }

    /** A mod this app is made to work with, when the player has it from the Workshop (it is in the game's own mods folder)
     *  and it is not here yet. */
    private static Doc workshopMod(Context c, ContentResolver cr, Uri tree, List<Doc> steam, String name) throws IOException {
        if (new File(root(c), "mods/" + name).exists()) return null;
        try { if (c.getAssets().list("mods/" + name).length > 0) return null; } catch (IOException none) { /* not in this build */ }
        Doc mods = child(steam, "mods"), m = mods == null || !mods.dir ? null : child(list(cr, tree, mods.id), name);
        return m != null && m.dir && child(list(cr, tree, m.id), "metadata.xml") != null ? m : null;
    }

    /** Enhanced Boss Bars, from its author's own page (github.com/wofsauge/Enhanced-Boss-Bars), always the same version. Its
     *  pictures are cut from the game's, so the app does not carry it: the player asks for it. */
    private static final String BARS_ZIP = "https://codeload.github.com/wofsauge/Enhanced-Boss-Bars/zip/e04d51992c03cc436b32e6827a5326595cf4614c";
    static Result downloadBars(Context c, Progress p) {
        File dest = new File(root(c), "mods/" + BundledMods.BARS), tmp = new File(root(c), ".mod-copy");
        BundledMods.deleteAll(tmp);
        try {
            java.net.HttpURLConnection web = (java.net.HttpURLConnection) new java.net.URL(BARS_ZIP).openConnection();
            web.setConnectTimeout(15000);
            web.setReadTimeout(20000);
            if (web.getResponseCode() != 200) throw new IOException("HTTP " + web.getResponseCode());
            String base = tmp.getCanonicalPath() + File.separator;
            long done = 0;
            try (java.util.zip.ZipInputStream z = new java.util.zip.ZipInputStream(web.getInputStream())) {
                for (java.util.zip.ZipEntry e; (e = z.getNextEntry()) != null; ) {
                    String name = e.getName().substring(e.getName().indexOf('/') + 1);          // without the archive's own folder
                    if (e.isDirectory() || name.isEmpty() || name.endsWith(".ipynb")) continue;
                    File f = new File(tmp, name);
                    if (!f.getCanonicalPath().startsWith(base)) throw new IOException(name);
                    f.getParentFile().mkdirs();
                    try (OutputStream o = new FileOutputStream(f)) {
                        byte[] b = new byte[1 << 16];
                        for (int n; (n = z.read(b)) > 0; ) { o.write(b, 0, n); if ((done += n) > 32 << 20) throw new IOException("too big"); }
                    }
                    p.at("Enhanced Boss Bars", (int) Math.min(99, done / 14000));               // some 1.4 MB
                }
            } finally { web.disconnect(); }
            if (!new File(tmp, "metadata.xml").isFile()) throw new IOException("metadata.xml");
            dest.getParentFile().mkdirs();
            if (dest.exists() || !tmp.renameTo(dest)) throw new IOException(dest.getName());
            return new Result(true, c.getString(R.string.mod_added, "Enhanced Boss Bars"));
        } catch (IOException e) {
            android.util.Log.w("IsaacDuo", "download", e);
            BundledMods.deleteAll(tmp);
            return new Result(false, c.getString(R.string.mod_no_net));
        }
    }

    // ---- mods --------------------------------------------------------------------------------------------

    static final class Mod { File dir; String name; boolean on, ours, trusted; }

    static List<Mod> mods(Context c) {
        List<Mod> out = new ArrayList<>();
        File[] in = new File(root(c), "mods").listFiles();
        if (in != null) for (File d : in) {
            File meta = new File(d, "metadata.xml");
            if (d.getName().startsWith(".") || !meta.isFile()) continue;
            Mod m = new Mod();
            m.dir = d;
            m.name = d.getName().replaceFirst("_\\d+$", "");
            try {
                java.util.regex.Matcher x = java.util.regex.Pattern.compile("<name>\\s*([^<]+?)\\s*</name>").matcher(BundledMods.read(meta));
                if (x.find()) m.name = x.group(1).replace("&amp;", "&").replace("&apos;", "'").replace("&quot;", "\"");
            } catch (IOException ignored) { }
            // authors put signs in front ("!!~", "'") to choose where the game's list shows them: not part of the name
            String clean = m.name.replaceFirst("^[^\\p{L}\\p{N}\\[(]+", "");
            if (!clean.isEmpty()) m.name = clean;
            m.on = !new File(d, "disable.it").exists();
            m.ours = new File(d, BundledMods.MARK).exists();
            m.trusted = BundledMods.trusted(d);
            out.add(m);
        }
        out.sort((a, b) -> a.ours != b.ours ? (a.ours ? -1 : 1) : a.name.compareToIgnoreCase(b.name));
        return out;
    }

    /** The way the game itself turns a mod off: a disable.it file in its folder. */
    static void turn(Mod m, boolean on) throws IOException {
        File f = new File(m.dir, "disable.it");
        if (on) { if (f.exists() && !f.delete()) throw new IOException(f.getName()); }
        else BundledMods.write(f, "");
        m.on = on;
    }

    /** A mod's folder, or a folder with several. */
    static Result addMods(Context c, Uri tree, Progress p) {
        ContentResolver cr = c.getContentResolver();
        try {
            String id = DocumentsContract.getTreeDocumentId(tree);
            List<Doc> top = list(cr, tree, id), found = new ArrayList<>();
            if (child(top, "metadata.xml") != null) {
                Doc d = new Doc();
                d.id = id; d.dir = true;
                d.name = name(cr, DocumentsContract.buildDocumentUriUsingTree(tree, id)).replace('/', '_');
                if (d.name.startsWith(".")) d.name = "mod";
                found.add(d);
            } else for (Doc d : top) if (d.dir && child(list(cr, tree, d.id), "metadata.xml") != null) found.add(d);
            if (found.isEmpty()) return new Result(false, c.getString(R.string.mod_bad));
            long total = 0;
            for (Doc d : found) total += treeSize(cr, tree, d);
            Copier k = new Copier(cr, tree, total, p);
            StringBuilder names = new StringBuilder();
            for (Doc d : found) {
                k.copy(d, new File(root(c), "mods/" + d.name));
                names.append(names.length() > 0 ? ", " : "").append(d.name.replaceFirst("_\\d+$", ""));
            }
            return added(c, names.toString(), found.size() == 1 ? new File(root(c), "mods/" + found.get(0).name) : null);
        } catch (IOException | RuntimeException e) {
            return new Result(false, c.getString(R.string.imp_failed, String.valueOf(e.getMessage())));
        }
    }

    private static Result fault(Context c, IOException e) {
        android.util.Log.w("IsaacDuo", "mod: " + e);
        if (!(e instanceof ModZip.Bad)) return new Result(false, c.getString(R.string.mod_no_net));
        switch (((ModZip.Bad) e).why) {
            case NAME: return new Result(false, c.getString(R.string.mod_unsafe));
            case BIG: return new Result(false, c.getString(R.string.mod_big));
            case NOT_A_MOD: return new Result(false, c.getString(R.string.mod_zip_bad));
            default: return new Result(false, c.getString(R.string.mod_broken));
        }
    }

    /** It is in; and if it can do nothing here, that is said now and not left to find out in the game. */
    private static Result added(Context c, String name, File mod) {
        int more = mod == null ? 0 : ModZip.needsMore(mod);
        return new Result(more != 2, c.getString(R.string.mod_added, name) + (more == 0 ? "" : ". " + c.getString(more == 2 ? R.string.mods_windows : R.string.lib_windows)));
    }

    static Result fromLibrary(Context c, ModLibrary.Item x, ModLibrary.Offer o, Progress p) {
        try {
            File mods = new File(root(c), "mods");
            return added(c, x.name, new File(mods, ModLibrary.install(mods, x, o, pct -> p.at(x.name, pct))));
        } catch (IOException e) { return fault(c, e); }
    }

    /** One the player added, folder and all. First out of the way in one move, so that a mod is never left by halves. */
    static Result remove(Context c, Mod m) {
        File mods = new File(root(c), "mods"), gone = new File(root(c), ".mod-gone");
        ModZip.wipe(gone);
        if (m.ours || !mods.equals(m.dir.getParentFile()) || !m.dir.renameTo(gone)) return new Result(false, c.getString(R.string.imp_failed, m.name));
        ModZip.wipe(gone);
        return new Result(true, c.getString(R.string.mod_removed, m.name));
    }

    /** A mod in a ZIP of the player's own. */
    static Result addZip(Context c, Uri from, Progress p) {
        File work = new File(root(c), ".mod-zip");
        ModZip.wipe(work);
        try (InputStream in = c.getContentResolver().openInputStream(from)) {
            if (in == null || !work.mkdirs()) return new Result(false, c.getString(R.string.mod_broken));
            String name = name(c.getContentResolver(), from).replaceFirst("(?i)\\.zip$", "");
            File zip = new File(work, "mod.zip");
            try (OutputStream o = new FileOutputStream(zip)) {
                byte[] b = new byte[1 << 16];
                long n = 0;
                for (int k; (k = in.read(b)) > 0; ) { if ((n += k) > ModLibrary.MAX_FILE) throw new ModZip.Bad(ModZip.Bad.Why.BIG, "too much"); o.write(b, 0, k); }
            }
            File mods = new File(root(c), "mods");
            return added(c, name, new File(mods, ModLibrary.place(mods, zip, name, "zip", (d, all) -> p.at(name, all > 0 ? (int) (d * 99 / all) : 0))));
        } catch (ModZip.Bad e) { return fault(c, e);
        } catch (IOException | RuntimeException e) { android.util.Log.w("IsaacDuo", "zip", e); return new Result(false, c.getString(R.string.mod_broken));
        } finally { ModZip.wipe(work); }
    }

    // ---- saves: persistentgamedataN.dat is all the progress, gamestateN.dat the run in progress ------------

    private static File saves(Context c) { return new File(root(c), BundledMods.OPTIONS).getParentFile(); }
    static File save(Context c, int slot) { return new File(saves(c), "persistentgamedata" + slot + ".dat"); }
    static File run(Context c, int slot) { return new File(saves(c), "gamestate" + slot + ".dat"); }
    private static File copies(Context c) { return new File(root(c), "isaacduo-copias"); }
    static List<File> earlierRuns(Context c, int slot) { return Runs.earlier(saves(c), copies(c), slot); }
    /** Before other progress takes the place of what that save has. */
    static void setAside(Context c, int slot) throws IOException { Runs.setAside(saves(c), copies(c), slot); }

    /** Before what is in Steam takes its place: "Go back to the earlier run" has both. */
    static void copyAside(Context c, int slot) throws IOException { Runs.copyAside(saves(c), copies(c), slot); }
    static boolean sure(Context c, String name, byte[] b) throws IOException { return Runs.sure(copies(c), name, b); }
    static void finishRuns(Context c) throws IOException { Runs.finish(saves(c), copies(c)); }

    static String when(Context c, File f) {
        return DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT, c.getResources().getConfiguration().getLocales().get(0)).format(new Date(f.lastModified()));
    }

    static String describe(Context c, int slot) {
        File f = save(c, slot);
        if (!f.isFile() || f.length() == 0) return c.getString(waiting(c, slot) ? R.string.save_waiting : R.string.save_empty, slot);
        return c.getString(Runs.inProgress(run(c, slot)) ? R.string.save_info_run : R.string.save_info, slot, when(c, f));
    }

    /** Is there a run in progress in that save? */
    static boolean going(Context c, int slot) { File f = save(c, slot); return f.isFile() && f.length() > 0 && Runs.inProgress(run(c, slot)); }

    static int guessSlot(String name) {
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("([123])\\.dat").matcher(name.toLowerCase(Locale.ROOT));
        return m.find() ? m.group(1).charAt(0) - '0' : 1;
    }

    // The saves of the versions before Repentance+. The game has a converter for each and looks for them in the folder that version
    // had in Documents, slot by slot, when its own folder has none. Put in the slot as they are, the older ones are not read.
    private static final String[] OLDER = { "rebirth", "afterbirth", "afterbirth+", "repentance" };
    private static File olderDir(Context c, String version) { return new File(saves(c).getParentFile(), "binding of isaac " + version); }

    /** Whose a save is, by its header and how many achievements it lists; null for Repentance+ and for what is not known. */
    static String older(byte[] h) {
        String head = new String(h, 0, 14, StandardCharsets.US_ASCII);
        int achievements = java.nio.ByteBuffer.wrap(h).order(java.nio.ByteOrder.LITTLE_ENDIAN).getInt(28);
        switch (head) {
            case "ISAACNGSAVE06R": return "rebirth";
            case "ISAACNGSAVE07R": case "ISAACNGSAVE08R": return "afterbirth";
            case "ISAACNGSAVE09R": return achievements <= 404 ? "afterbirth+" : achievements <= 638 ? "repentance" : null;
            default: return null;
        }
    }

    /** The older saves that the game has converted by now leave their folder, or they would come back if the slot was emptied. */
    static void putAwayOlder(Context c) {
        for (String v : OLDER) for (int s = 1; s <= 3; s++) {
            File f = new File(olderDir(c, v), save(c, s).getName()), now = save(c, s);
            if (!f.isFile() || !now.isFile() || now.length() == 0) continue;
            File to = new File(root(c), "isaacduo-copias/convertidas/" + System.currentTimeMillis() + "-" + v + "-" + f.getName());
            to.getParentFile().mkdirs();
            if (!f.renameTo(to)) android.util.Log.w("IsaacDuo", "older save still there: " + f);
        }
    }

    /** One is waiting for the game to open. */
    static boolean waiting(Context c, int slot) {
        for (String v : OLDER) if (new File(olderDir(c, v), save(c, slot).getName()).isFile()) return true;
        return false;
    }

    static Result importSave(Context c, Uri from, int slot) {
        File tmp = new File(c.getCacheDir(), "import.dat");
        try {
            try (InputStream in = c.getContentResolver().openInputStream(from)) {
                if (in == null) return new Result(false, c.getString(R.string.save_bad));
                copy(in, tmp);
            }
            byte[] h = new byte[32];
            try (InputStream in = new FileInputStream(tmp)) { if (in.read(h) < h.length) return new Result(false, c.getString(R.string.save_bad)); }
            String head = new String(h, 0, 11, StandardCharsets.US_ASCII), older = older(h);
            File to = head.equals("ISAACNGSAVE") ? save(c, slot) : head.equals("ISAACNG_GSR") ? run(c, slot) : null;
            if (to == null) return new Result(false, c.getString(R.string.save_bad));
            if (to.isFile()) try (InputStream in = new FileInputStream(to)) {
                copy(in, new File(root(c), "isaacduo-copias/antes-de-importar/" + System.currentTimeMillis() + "-" + to.getName()));
            }
            setAside(c, slot);
            for (String v : OLDER) new File(olderDir(c, v), save(c, slot).getName()).delete();   // one that waited for the game, from another import
            if (older != null) {                             // the game converts it when it opens, if the slot is empty
                try (InputStream in = new FileInputStream(tmp)) { copy(in, new File(olderDir(c, older), to.getName())); }
                if (to.exists() && !to.delete()) throw new IOException(to.getName());
                return new Result(true, c.getString(R.string.save_done_older, slot));
            }
            try (InputStream in = new FileInputStream(tmp)) { copy(in, to); }
            if (to.equals(run(c, slot))) Runs.changed(copies(c), slot);
            return new Result(true, c.getString(R.string.save_done_in, slot));
        } catch (IOException | RuntimeException e) {
            return new Result(false, c.getString(R.string.save_failed, String.valueOf(e.getMessage())));
        } finally {
            tmp.delete();
        }
    }

    static Result exportSave(Context c, int slot, Uri to) {
        try (InputStream in = new FileInputStream(save(c, slot)); OutputStream o = c.getContentResolver().openOutputStream(to)) {
            if (o == null) throw new IOException(String.valueOf(to));
            byte[] b = new byte[65536];
            for (int n; (n = in.read(b)) > 0; ) o.write(b, 0, n);
            return new Result(true, c.getString(R.string.save_done_out, slot));
        } catch (IOException | RuntimeException e) {
            return new Result(false, c.getString(R.string.save_failed, String.valueOf(e.getMessage())));
        }
    }

    /** Swaps the run in progress, and its progress, with a copy: that can be undone the same way. */
    static Result restoreRun(Context c, int slot, File chosen) {
        try {
            Runs.finish(saves(c), copies(c));
            org.tboi.recomp.Progress.keep(c, slot);
            Runs.swap(saves(c), copies(c), slot, chosen);
            return new Result(true, c.getString(R.string.run_done, slot));
        } catch (IOException | RuntimeException e) {
            return new Result(false, c.getString(R.string.save_failed, String.valueOf(e.getMessage())));
        }
    }

    // ---- the log -----------------------------------------------------------------------------------------

    static File crashFile(Context c) { return new File(root(c), "crash.txt"); }

    static String log(Context c, String version, int lines) {
        StringBuilder s = new StringBuilder("=== TboiDroid Duo " + version + " ===\n");
        s.append(android.os.Build.MANUFACTURER).append(' ').append(android.os.Build.MODEL).append(", Android ")
                .append(android.os.Build.VERSION.RELEASE);
        if (android.os.Build.VERSION.SDK_INT >= 31) s.append(", ").append(android.os.Build.SOC_MODEL);
        s.append("\nlanguage ").append(GameLanguage.current(c)).append("; mods:");
        for (Mod m : mods(c)) s.append(' ').append(m.dir.getName()).append(m.on ? "" : " (off)").append(';');
        File crash = crashFile(c);
        if (crash.isFile() && crash.length() > 0) try {
            String t = BundledMods.read(crash);
            s.append("\n\n=== crash.txt, ").append(when(c, crash)).append(" ===\n").append(t.substring(Math.max(0, t.length() - 60_000)));
        } catch (IOException ignored) { }
        s.append("\n\n=== log ===\n");
        // an app reads only its own lines, the game's process included
        try {
            Process p = new ProcessBuilder("logcat", "-d", "-t", String.valueOf(lines), "-v", "time").redirectErrorStream(true).start();
            try (InputStream in = p.getInputStream()) {
                java.io.ByteArrayOutputStream b = new java.io.ByteArrayOutputStream();
                byte[] x = new byte[65536];
                for (int n; (n = in.read(x)) > 0 && b.size() < 4 << 20; ) b.write(x, 0, n);
                s.append(b.toString("UTF-8"));
            }
            p.destroy();
        } catch (IOException e) { s.append(e); }
        return NoNames.hide(s.toString(), Together.name(c));        // it is made to be shown to others
    }
}
