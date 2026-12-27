package org.tboi.recomp;

import java.io.File;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Isaac Duo: isaac.segs.bin from the player's own isaac-ng.exe.
 *
 * The recompiled code is in libisaac.so; what it still takes from the .exe is the program's initial memory: its headers
 * and sections, each at its address, as Windows would load them. That is all this does (the same as upstream's
 * scripts/recomp/host/memimage.py): it reads the file, nothing in it is changed, decrypted or run. Left out are .reloc
 * (only for loading somewhere else) and .bind (Steam's own piece, which is no part of the game).
 *
 * The file: "ISMG", version 1, count, image base; then address and length of each segment; then their bytes. Runs of 256
 * zeros or more are not stored.
 */
final class GameImage {
    /** A version of the game this app knows: its isaac-ng.exe, when it was made (in its own headers), and the library with
     *  the places of that one (android/versions). */
    static final class Version {
        final String name, sha256, library; final int made, runs;             // runs: the version its gamestateN.dat have
        Version(String name, String sha256, int made, int runs, String library) { this.name = name; this.sha256 = sha256; this.made = made; this.runs = runs; this.library = library; }
    }
    /** Repentance+, from the newest: Steam builds 27665785 and 26934614. */
    static final Version[] KNOWN = {
        new Version("1.9.7.22", "b45abb39fe9a48eaeb975bc85f44c578c623ed0d555365cf76e4237254e6387e", 0x6b2e00d5, 171, "isaac-1.9.7.22"),
        new Version("1.9.7.20", "c8337b957b7805aee1eac0c49cc7a8ea7ba2e195c7f84a0ab41051406df9426a", 0x6b0775bf, 170, "isaac"),
    };

    /** The version an isaac-ng.exe is, or null: another one. */
    static Version of(byte[] exe) throws IOException {
        String h = sha256(exe);
        for (Version v : KNOWN) if (v.sha256.equals(h)) return v;
        return null;
    }

    // ---- when it is none of these: why

    static final int OTHER = 0, NO_PLUS = 1, CHANGED = 2;

    /** Which game an isaac-ng.exe says it is, from the title of its window: "Repentance v1.7.9b"; null if it does not say. */
    static String title(byte[] exe) {
        byte[] head = "Binding of Isaac: ".getBytes(StandardCharsets.US_ASCII);
        for (int i = 0; i + head.length < exe.length; i++) {
            int k = 0;
            while (k < head.length && exe[i + k] == head[k]) k++;
            if (k < head.length) continue;
            int end = i + k;
            while (end < exe.length && end < i + k + 60 && exe[end] >= 32 && exe[end] < 127) end++;
            java.util.regex.Matcher m = TITLE.matcher(new String(exe, i + k, end - i - k, StandardCharsets.US_ASCII));
            if (m.lookingAt()) return m.group(1) + " v" + m.group(2);
        }
        return null;
    }
    private static final java.util.regex.Pattern TITLE = java.util.regex.Pattern.compile("(\\w+\\+?) v(\\d+(?:\\.\\d+[a-z]?)+)");

    /** Why one is not good: another version; the game without Repentance+; or one of ours that something has changed since
     *  Steam put it there, as some launchers for Android do. */
    static int why(byte[] exe) {
        String t = title(exe);
        if (t == null) return OTHER;
        if (!t.startsWith("Repentance+ ")) return NO_PLUS;
        for (Version v : KNOWN) if (t.equals("Repentance+ v" + v.name)) return CHANGED;
        return OTHER;
    }

    /** A file that may be the game's program as Steam left it: those launchers keep it beside theirs, "isaac-ng.exe.original.exe". */
    static boolean maybe(String name) { return name.toLowerCase(Locale.ROOT).startsWith("isaac-ng."); }

    /** The version an isaac.segs.bin was made from, or null: none of these. */
    static Version of(File segs) {
        try (java.io.RandomAccessFile f = new java.io.RandomAccessFile(segs, "r")) {
            byte[] b = new byte[(int) Math.min(f.length(), 1 << 16)];
            f.readFully(b);
            ByteBuffer d = ByteBuffer.wrap(b).order(ByteOrder.LITTLE_ENDIAN);
            int base = d.getInt(12), made = at(d, base + at(d, base + 0x3c) + 8);
            for (Version v : KNOWN) if (v.made == made) return v;
        } catch (IOException | RuntimeException none) { /* not one of ours */ }
        return null;
    }

    /** Four bytes of the program's memory; those that are not stored are zeros. */
    private static int at(ByteBuffer d, int address) {
        int count = d.getInt(8), from = 16 + 8 * count, v = 0;
        for (int i = 0; i < count && from < d.limit(); from += d.getInt(20 + 8 * i++)) {
            int start = d.getInt(16 + 8 * i), length = d.getInt(20 + 8 * i);
            for (int k = 0; k < 4; k++) if (address + k >= start && address + k < start + length) v |= (d.get(from + address + k - start) & 0xff) << (8 * k);
        }
        return v;
    }

    /** The versions, to say them: "1.9.7.22 / 1.9.7.20". */
    static String versions() {
        StringBuilder s = new StringBuilder();
        for (Version v : KNOWN) s.append(s.length() > 0 ? " / " : "").append(v.name);
        return s.toString();
    }
    private static final int ZERO_RUN = 256;

    private GameImage() { }

    static String sha256(byte[] b) throws IOException {
        try {
            StringBuilder s = new StringBuilder();
            for (byte x : MessageDigest.getInstance("SHA-256").digest(b)) s.append(String.format(Locale.ROOT, "%02x", x));
            return s.toString();
        } catch (NoSuchAlgorithmException e) { throw new IOException(e); }
    }

    static byte[] segments(byte[] exe) throws IOException {
        try {
            ByteBuffer d = ByteBuffer.wrap(exe).order(ByteOrder.LITTLE_ENDIAN);
            int pe = d.getInt(0x3c), count = d.getShort(pe + 6) & 0xffff, opt = d.getShort(pe + 20) & 0xffff;
            int base = d.getInt(pe + 24 + 28), size = d.getInt(pe + 24 + 56), headers = d.getInt(pe + 24 + 60);
            if (d.getInt(pe) != 0x4550 || size <= 0 || size > 64 << 20) throw new IOException("PE");
            byte[] m = new byte[size];
            System.arraycopy(exe, 0, m, 0, headers);
            for (int i = 0; i < count; i++) {
                int s = pe + 24 + opt + 40 * i;
                String name = new String(exe, s, 8, StandardCharsets.US_ASCII).trim();
                if (name.equals(".reloc") || name.equals(".bind")) continue;
                int virtual = d.getInt(s + 8), at = d.getInt(s + 12), raw = d.getInt(s + 16), from = d.getInt(s + 20);
                System.arraycopy(exe, from, m, at, virtual == 0 ? raw : Math.min(raw, virtual));
            }
            List<int[]> segs = new ArrayList<>();
            for (int i = 0; i < size; ) {
                while (i < size && m[i] == 0) i++;
                if (i >= size) break;
                int start = i, end = i;                                  // end: one past the last byte that is not zero
                for (int zeros = 0; i < size && zeros < ZERO_RUN; i++) {
                    if (m[i] == 0) zeros++; else { zeros = 0; end = i + 1; }
                }
                segs.add(new int[] { start, end - start });
            }
            ByteBuffer head = ByteBuffer.allocate(16 + 8 * segs.size()).order(ByteOrder.LITTLE_ENDIAN);
            head.put("ISMG".getBytes(StandardCharsets.US_ASCII)).putInt(1).putInt(segs.size()).putInt(base);
            for (int[] s : segs) head.putInt(base + s[0]).putInt(s[1]);
            ByteArrayOutputStream out = new ByteArrayOutputStream(size);
            out.write(head.array());
            for (int[] s : segs) out.write(m, s[0], s[1]);
            return out.toByteArray();
        } catch (RuntimeException e) { throw new IOException("PE: " + e.getMessage()); }
    }

    /** Laptop check: java GameImage.java <exe> <out> */
    public static void main(String[] a) throws IOException {
        byte[] exe = java.nio.file.Files.readAllBytes(new File(a[0]).toPath());
        Version v = of(exe);
        java.nio.file.Files.write(new File(a[1]).toPath(), segments(exe));
        Version w = of(new File(a[1]));
        System.out.println((v == null ? "another build" : v.name) + ", and from its segments " + (w == null ? "another build" : w.name));
    }
}
