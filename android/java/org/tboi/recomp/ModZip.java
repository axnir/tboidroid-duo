/* TboiDroid Duo, Copyright (C) 2026 espi0207 <https://github.com/espi0207/tboidroid-duo>
 * SPDX-License-Identifier: GPL-3.0-only */
package org.tboi.recomp;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.Enumeration;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * Opens a mod somebody else has packed. What is inside is not to be trusted: not its names, not its sizes, not how many there
 * are. No Android in here, so that it can be tried on its own (android/test/ModZipTest.java).
 */
final class ModZip {
    static final long MAX_BYTES = 768L << 20;
    static final int MAX_FILES = 40000, MAX_NAME = 200, MAX_DEPTH = 24;
    /** Nothing a mod of this game needs, and what somebody who meant harm would send: these never leave the pack. Not a reason
     *  to refuse the rest: many authors forget in it the script they build their mod with. */
    private static final Set<String> NEVER = new HashSet<>(java.util.Arrays.asList("exe", "dll", "so", "dylib", "bat", "cmd", "com", "scr", "msi", "ps1", "psm1", "vbs", "vbe", "js", "jse", "wsf", "hta", "lnk", "url", "reg", "sh", "apk", "dex", "jar", "sys", "drv", "cpl", "pif"));

    static final class Bad extends IOException {
        enum Why { NAME, BIG, BROKEN, NOT_A_MOD }
        final Why why;
        Bad(Why w, String m) { super(w + ": " + m); why = w; }
    }

    private ModZip() { }

    /** A name inside the pack, as a path below the folder; it throws if it wants to be anywhere else. */
    static String inside(String name) throws Bad {
        String n = name.replace('\\', '/');
        if (n.isEmpty() || n.length() > 900 || n.startsWith("/") || n.indexOf('\0') >= 0 || n.matches("^[A-Za-z]:.*")) throw new Bad(Bad.Why.NAME, "a path of its own");
        StringBuilder b = new StringBuilder();
        int depth = 0;
        for (String p : n.split("/")) {
            if (p.isEmpty() || p.equals(".")) continue;
            if (p.equals("..") || p.length() > MAX_NAME || ++depth > MAX_DEPTH) throw new Bad(Bad.Why.NAME, "a path that goes out, or too long");
            for (int i = 0; i < p.length(); i++) if (p.charAt(i) < ' ' || p.charAt(i) == 127) throw new Bad(Bad.Why.NAME, "signs that cannot be seen");
            b.append(b.length() > 0 ? "/" : "").append(p);
        }
        return b.toString();
    }

    static boolean program(String name) {
        String n = name.toLowerCase(Locale.ROOT).replaceAll("[. ]+$", "");
        return NEVER.contains(n.substring(n.lastIndexOf('.') + 1)) && n.indexOf('.') >= 0;
    }
    private static boolean junk(String path) { return path.startsWith("__MACOSX/") || path.endsWith(".DS_Store") || path.contains(".git/") || path.endsWith("Thumbs.db") || path.endsWith("desktop.ini"); }

    private static long room(File f) { while (f != null && !f.exists()) f = f.getAbsoluteFile().getParentFile(); return f == null ? 0 : f.getUsableSpace(); }

    interface Progress { void at(long done, long all); }

    /** Everything into `to`, an empty folder, or nothing: on any fault what had come out is deleted. */
    static void open(File zip, File to, Progress p) throws IOException {
        if (to.exists()) throw new IOException("not empty: " + to.getName());
        boolean ok = false;
        try (ZipFile z = new ZipFile(zip)) {
            long said = 0, done = 0;
            int n = 0;
            Set<String> names = new HashSet<>();
            for (Enumeration<? extends ZipEntry> e = z.entries(); e.hasMoreElements(); ) {
                ZipEntry x = e.nextElement();
                if (++n > MAX_FILES) throw new Bad(Bad.Why.BIG, "too many files");
                String in = inside(x.getName());
                if (x.isDirectory() || in.isEmpty() || junk(in) || program(in)) continue;
                if (!names.add(in.toLowerCase(Locale.ROOT))) throw new Bad(Bad.Why.NAME, "the same file twice");
                said += Math.max(0, x.getSize());
                if (said > MAX_BYTES) throw new Bad(Bad.Why.BIG, "too much");
            }
            if (room(to) < said + (64L << 20)) throw new Bad(Bad.Why.BIG, "no room");
            String base = to.getCanonicalPath() + File.separator;
            byte[] b = new byte[1 << 16];
            for (Enumeration<? extends ZipEntry> e = z.entries(); e.hasMoreElements(); ) {
                ZipEntry x = e.nextElement();
                String in = inside(x.getName());
                if (x.isDirectory() || in.isEmpty() || junk(in) || program(in)) continue;
                File f = new File(to, in);
                if (!f.getCanonicalPath().startsWith(base)) throw new Bad(Bad.Why.NAME, "a path that goes out");
                File dir = f.getParentFile();
                if (!dir.isDirectory() && !dir.mkdirs()) throw new Bad(Bad.Why.NAME, "a file where a folder goes");
                try (InputStream i = z.getInputStream(x); OutputStream o = new FileOutputStream(f)) {
                    long left = x.getSize();                                                  // what it said, and not one byte more
                    for (int k; (k = i.read(b)) > 0; ) {
                        if (left >= 0 && (left -= k) < 0) throw new Bad(Bad.Why.BROKEN, "more than it said");
                        if ((done += k) > MAX_BYTES) throw new Bad(Bad.Why.BIG, "too much");
                        o.write(b, 0, k);
                        if (p != null) p.at(done, said);
                    }
                }
            }
            ok = true;
        } catch (java.util.zip.ZipException | IllegalArgumentException e) {
            throw new Bad(Bad.Why.BROKEN, String.valueOf(e.getMessage()));
        } finally { if (!ok) wipe(to); }
    }

    /** The folder with the mod's metadata.xml: this one, or one a few levels in when the pack brings its own. */
    static File mod(File in, int deeper) throws Bad {
        if (new File(in, "metadata.xml").isFile()) return in;
        File[] all = in.listFiles(File::isDirectory);
        if (all != null && deeper > 0) {
            java.util.Arrays.sort(all);
            for (File d : all) try { return mod(d, deeper - 1); } catch (Bad next) { /* not in this one */ }
        }
        throw new Bad(Bad.Why.NOT_A_MOD, "no metadata.xml");
    }

    private static final java.util.regex.Pattern
        GIVES_UP = java.util.regex.Pattern.compile("\\bif\\s*\\(?\\s*(?:not\\s+(?:_G\\.)?REPENTOGON|(?:_G\\.)?REPENTOGON\\s*==\\s*nil)\\s*\\)?\\s*then\\b(?:(?!\\bend\\b)[\\s\\S]){0,600}?\\breturn\\b"),
        /* the first thing it does is look whether it is there, to say so and stop */
        FIRST = java.util.regex.Pattern.compile("\\A\\s*if\\b(?:(?!\\b(?:and|then)\\b)[^\\n])*(?:\\bnot\\s+(?:_G\\.)?REPENTOGON|\\bREPENTOGON\\s*==\\s*nil)\\b(?:(?!\\b(?:and|then)\\b)[^\\n])*\\bthen\\b[\\s\\S]{0,6000}?\\n[ \\t]{0,4}return[ \\t]*\\r?\\nend\\b"),
        /* the mod itself is what needs it: "No REPENTOGON required" and "the detailed descriptions require REPENTOGON" are of mods that go on without it */
        ASKS = java.util.regex.Pattern.compile("(?im)(?:^|[>.!?;:\\]]|\\b(?:mod|this|it|you|and|also))\\s*\\b(?:requires?|needs?|required)[ \\t*_:\"'(\\[\\]]{1,12}(?:the\\s+)?(?:url=[^\\]\\n]{0,200}\\]\\s*|\\w+[ \\t\\]]+)?(?:\\[\\w+\\])?repentogon");

    /** Whether the mod in `d` is for REPENTOGON, which adds itself to the Windows program. 2: without it, it stops at its first lines
     *  and says nothing, so the menu has to. 1: its page asks for it, but it goes on without, with what it can. 0: it does not need it. */
    static int needsMore(File d) {
        String lua = start(new File(d, "main.lua"));
        return GIVES_UP.matcher(lua).find() || FIRST.matcher(lua).find() ? 2 : ASKS.matcher(start(new File(d, "metadata.xml"))).find() ? 1 : 0;
    }

    private static String start(File f) {
        byte[] b = new byte[1 << 17];
        int n = 0;
        try (InputStream i = new java.io.FileInputStream(f)) { for (int k; n < b.length && (k = i.read(b, n, b.length - n)) > 0; ) n += k; } catch (IOException e) { return ""; }
        return new String(b, 0, n, java.nio.charset.StandardCharsets.ISO_8859_1).replaceAll("--\\[\\[[\\s\\S]*?\\]\\]", " ").replaceAll("--[^\n]*", " ");
    }

    /** What a mod's folder is called here: letters, numbers and little else, and never empty. */
    static String folder(String name) {
        String n = java.text.Normalizer.normalize(name, java.text.Normalizer.Form.NFKD).replaceAll("[^A-Za-z0-9 ._-]", "").replaceAll("\\s+", " ").trim().replaceAll("^[. ]+|[. ]+$", "").toLowerCase(Locale.ROOT);
        return n.isEmpty() ? "mod" : n.length() > 60 ? n.substring(0, 60).trim() : n;
    }

    static void wipe(File f) {
        if (!java.nio.file.Files.isSymbolicLink(f.toPath())) { File[] in = f.listFiles(); if (in != null) for (File x : in) wipe(x); }
        f.delete();
    }
}
