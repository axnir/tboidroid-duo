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
    /** isaac-ng.exe of Repentance+ v1.9.7.20 (Steam build 26934614): the one the recompiled code was made from. */
    static final String EXE_SHA256 = "c8337b957b7805aee1eac0c49cc7a8ea7ba2e195c7f84a0ab41051406df9426a";
    static final String VERSION = "1.9.7.20";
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
        System.out.println(sha256(exe).equals(EXE_SHA256) ? "known build" : "another build");
        java.nio.file.Files.write(new File(a[1]).toPath(), segments(exe));
    }
}
