package org.tboi.recomp;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.MappedByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.zip.DataFormatException;
import java.util.zip.Inflater;

/**
 * Isaac Duo: reads the game's own packed archives (resources/packed/*.a, "ARCH000") so the
 * second-screen panel can draw with the player's copy of the game's art. Nothing of the game is
 * shipped in the app: every image the panel shows is decoded here, from the files the player
 * imported.
 *
 * Format and codecs follow scripts/recomp/assets/archive.py (upstream): a 14-byte header
 * ("ARCH000", version, table offset, count), a table of {h1, h2, offset, size, x} records,
 * keys djb2 / FNV-1a over "resources/&lt;path&gt;" (lower-case, '/' separators), and three payload
 * encodings: 0 XOR + byte permutation, 1 LZW pieces, 2 deflate pieces with an ISAAC-keystream
 * "stored" tail.
 */
final class GameArchive {
    private static final int BLOCK = 0x400, PIECE_MAX = 0x7ff;

    private final MappedByteBuffer buf;
    private final int version;
    private final HashMap<Long, int[]> table = new HashMap<>();   // key -> {offset, size, h2}

    private GameArchive(File f) throws IOException {
        try (RandomAccessFile raf = new RandomAccessFile(f, "r"); FileChannel ch = raf.getChannel()) {
            buf = ch.map(FileChannel.MapMode.READ_ONLY, 0, ch.size());
        }
        buf.order(ByteOrder.LITTLE_ENDIAN);
        byte[] magic = bytes(0, 7);
        if (!"ARCH000".equals(new String(magic, StandardCharsets.US_ASCII))) throw new IOException(f + ": not ARCH000");
        version = buf.get(7) & 0xff;
        int tableOff = buf.getInt(8), count = buf.getShort(12) & 0xffff;
        for (int i = 0; i < count; i++) {
            int p = tableOff + 20 * i;
            int h1 = buf.getInt(p), h2 = buf.getInt(p + 4);
            table.put(key(h1, h2), new int[] { buf.getInt(p + 8), buf.getInt(p + 12), h2 });
        }
    }

    private static long key(int h1, int h2) { return ((long) h1 << 32) | (h2 & 0xffffffffL); }

    private static int fold(int c) {
        if (c >= 'A' && c <= 'Z') c += 32;
        if (c == '\\') c = '/';
        return c;
    }

    /** The archive key of a resource path such as "gfx/ui/minimap2.png". */
    static long keyOf(String path) {
        String p = path.replace('\\', '/');
        while (p.startsWith("./")) p = p.substring(2);
        while (p.startsWith("/")) p = p.substring(1);
        if (!p.toLowerCase(java.util.Locale.ROOT).startsWith("resources/")) p = "resources/" + p;
        return rawKey(p);
    }

    /** The key of a full archive path, as it is. */
    private static long rawKey(String p) {
        byte[] b = p.getBytes(StandardCharsets.UTF_8);
        int h1 = 0x1505, h2 = 0x5bb2220e;
        for (byte x : b) {
            int c = fold(x & 0xff);
            h1 = h1 * 33 + c;
            h2 = (h2 ^ c) * 0x1000193;
        }
        return key(h1, h2);
    }

    boolean has(long key) { return table.containsKey(key); }

    byte[] read(long key) throws IOException {
        int[] e = table.get(key);
        if (e == null) return null;
        switch (version) {
            case 0: return rawDecode(e[0], e[1], e[2]);
            case 1: return lzwDecode(e[0], e[1]);
            case 2: return minizDecode(e[0], e[1], e[2]);
            default: throw new IOException("archive version " + version);
        }
    }

    // ---- version 0: XOR keystream + per-dword byte permutation ----------------------------------

    private byte[] rawDecode(int off, int size, int h2) {
        int ndw = (size + 3) >>> 2;
        byte[] out = new byte[ndw * 4];
        int k = (h2 ^ 0xf9524287) | 1;
        for (int i = 0; i < ndw; i++) {
            int d = buf.getInt(off + i * 4) ^ k;
            byte b0 = (byte) d, b1 = (byte) (d >>> 8), b2 = (byte) (d >>> 16), b3 = (byte) (d >>> 24);
            int o = i * 4;
            switch (k & 0xf) {
                case 2:  out[o] = b3; out[o + 1] = b2; out[o + 2] = b1; out[o + 3] = b0; break;
                case 9:  out[o] = b1; out[o + 1] = b0; out[o + 2] = b3; out[o + 3] = b2; break;
                case 13: out[o] = b2; out[o + 1] = b3; out[o + 2] = b0; out[o + 3] = b1; break;
                default: out[o] = b0; out[o + 1] = b1; out[o + 2] = b2; out[o + 3] = b3;
            }
            k ^= k << 8;
            k ^= k >>> 9;
            k ^= k << 23;
        }
        if (out.length == size) return out;
        byte[] r = new byte[size];
        System.arraycopy(out, 0, r, 0, size);
        return r;
    }

    // ---- pieces (versions 1 and 2) ---------------------------------------------------------------

    private List<int[]> pieces(int off, int size) throws IOException {   // {payload offset, length, final}
        List<int[]> l = new ArrayList<>();
        int pos = off, n = (size + BLOCK - 1) / BLOCK;
        for (int i = 0; i < n; i++) {
            int hdr = buf.getInt(pos);
            int len = hdr & 0x7fffffff;
            if (len > PIECE_MAX) throw new IOException("piece too long");
            l.add(new int[] { pos + 4, len, hdr >>> 31 });
            pos += 4 + len;
        }
        return l;
    }

    private byte[] bytes(int off, int len) {
        byte[] b = new byte[len];
        ByteBuffer d = buf.duplicate();          // absolute bulk get needs API 34; a duplicate keeps it thread-safe
        d.position(off);
        d.get(b);
        return b;
    }

    // ---- version 1: LZW ---------------------------------------------------------------------------

    private byte[] lzwDecode(int off, int size) throws IOException {
        Lzw st = new Lzw();
        ByteArrayOutputStream out = new ByteArrayOutputStream(size);
        for (int[] p : pieces(off, size)) st.piece(bytes(p[0], p[1]), out);
        byte[] r = out.toByteArray();
        if (r.length < size) throw new IOException("LZW short");
        if (r.length == size) return r;
        byte[] t = new byte[size];
        System.arraycopy(r, 0, t, 0, size);
        return t;
    }

    private static final class Lzw {
        final int[] prefix = new int[0x1000];
        final byte[] chr = new byte[0x1000];
        final byte[] stack = new byte[0x1000];
        int next = 0x100, width = 8;
        byte[] d; int pos, n, bits; long bitbuf;

        Lzw() {
            for (int i = 0; i < 0x1000; i++) { prefix[i] = -1; chr[i] = (byte) i; }
        }

        int read(int w) {
            while (bits < w) {
                int b = pos < n ? d[pos] & 0xff : 0;
                pos++;
                bitbuf = ((bitbuf << 8) | b) & 0xffffffffL;
                bits += 8;
            }
            bits -= w;
            return (int) ((bitbuf >>> bits) & ((1 << w) - 1));
        }

        int emit(int code, ByteArrayOutputStream out) {
            if (code == -1) return -1;
            int sp = 0, c = code;
            while (c != -1) { stack[sp++] = chr[c]; c = prefix[c]; }
            int first = stack[sp - 1] & 0xff;
            while (sp > 0) out.write(stack[--sp]);
            return first;
        }

        void add(int prev, int last) {
            if (prev != -1 && next < 0x1000) { prefix[next] = prev; chr[next] = (byte) last; next++; }
        }

        void piece(byte[] data, ByteArrayOutputStream out) throws IOException {
            d = data; pos = 0; n = data.length; bits = 0; bitbuf = 0;
            if (n == 0) return;
            int prev = read(width);
            int last = emit(prev, out);
            while (true) {
                if (next + 1 > 0xfff) { next = 0x100; width = 8; prev = read(8); last = emit(prev, out); }
                if (pos >= n) break;
                while ((1 << width) <= next) width++;
                int code = read(width);
                if (code == next) {
                    add(prev, last);
                    last = emit(code, out);
                } else {
                    if (code > next) throw new IOException("LZW: wrong code");
                    last = emit(code, out);
                    add(prev, last);
                }
                prev = code;
                if (pos >= n) break;
            }
        }
    }

    // ---- version 2: deflate pieces, then an ISAAC-keystream stored tail -------------------------

    private byte[] minizDecode(int off, int size, int h2) throws IOException {
        byte[] out = new byte[size + BLOCK];
        int w = 0;
        Inflater inf = new Inflater(true);
        IsaacKs ks = null;
        boolean stored = false;
        try {
            for (int[] p : pieces(off, size)) {
                byte[] payload = bytes(p[0], p[1]);
                if (!stored) stored = p[2] == 0 && p[1] == BLOCK;
                if (stored) {
                    if (ks == null) ks = new IsaacKs(h2);
                    ks.apply(payload);
                    int c = Math.min(payload.length, out.length - w);
                    System.arraycopy(payload, 0, out, w, c);
                    w += c;
                } else {
                    inf.setInput(payload);
                    while (true) {
                        if (w == out.length) out = java.util.Arrays.copyOf(out, out.length * 2);
                        int got = inf.inflate(out, w, out.length - w);
                        w += got;
                        if (got == 0 && (inf.needsInput() || inf.finished())) break;
                    }
                }
            }
        } catch (DataFormatException e) {
            throw new IOException("deflate: " + e.getMessage());
        } finally {
            inf.end();
        }
        if (w < size) throw new IOException("deflate short " + w + "/" + size);
        return java.util.Arrays.copyOf(out, size);
    }

    /** ISAAC keystream seeded by PCG32 outputs, as archive.py's IsaacKeystream. */
    private static final class IsaacKs {
        final int[] rsl = new int[256], mm = new int[256];
        int aa, bb, cc, idx;

        IsaacKs(int seed) {
            long s = seed & 0xffffffffL;
            long low = ((((s << 15) ^ s) << 8) ^ (s >>> 9) ^ s) & 0xffffffffL;
            long state = (s << 32) | low;
            for (int i = 0; i < 256; i++) {
                int xs = (int) (((state ^ (state >>> 18)) >>> 27) & 0xffffffffL);
                int rot = (int) (state >>> 59);
                rsl[i] = Integer.rotateRight(xs, rot);
                state = state * 0x5851F42D4C957F2DL + 0x7f;
            }
            randinit();
        }

        private static void mix(int[] v) {
            int a = v[0], b = v[1], c = v[2], d = v[3], e = v[4], f = v[5], g = v[6], h = v[7];
            a ^= b << 11; d += a; b += c;
            b ^= c >>> 2; e += b; c += d;
            c ^= d << 8; f += c; d += e;
            d ^= e >>> 16; g += d; e += f;
            e ^= f << 10; h += e; f += g;
            f ^= g >>> 4; a += f; g += h;
            g ^= h << 8; b += g; h += a;
            h ^= a >>> 9; c += h; a += b;
            v[0] = a; v[1] = b; v[2] = c; v[3] = d; v[4] = e; v[5] = f; v[6] = g; v[7] = h;
        }

        private void randinit() {
            int[] v = new int[8];
            java.util.Arrays.fill(v, 0x9E3779B9);
            for (int i = 0; i < 4; i++) mix(v);
            for (int pass = 0; pass < 2; pass++) {
                int[] src = pass == 0 ? rsl : mm;
                for (int i = 0; i < 256; i += 8) {
                    for (int j = 0; j < 8; j++) v[j] += src[i + j];
                    mix(v);
                    System.arraycopy(v, 0, mm, i, 8);
                }
            }
            isaac();
        }

        private void isaac() {
            cc++;
            bb += cc;
            for (int i = 0; i < 256; i++) {
                int x = mm[i];
                switch (i & 3) {
                    case 0: aa ^= aa << 13; break;
                    case 1: aa ^= aa >>> 6; break;
                    case 2: aa ^= aa << 2; break;
                    default: aa ^= aa >>> 16;
                }
                aa += mm[(i + 128) & 0xff];
                int y = mm[(x >>> 2) & 0xff] + aa + bb;
                mm[i] = y;
                bb = mm[(y >>> 10) & 0xff] + x;
                rsl[i] = bb;
            }
        }

        void apply(byte[] data) {
            int n = data.length, words = (n + 3) >>> 2;
            for (int wi = 0; wi < words; wi++) {
                int k = rsl[idx++];
                if (idx > 0xff) { isaac(); idx = 0; }
                for (int j = 0; j < 4; j++) {
                    int p = wi * 4 + j;
                    if (p < n) data[p] ^= (byte) (k >>> (8 * j));
                }
            }
        }
    }

    // ---- the game's mount set ---------------------------------------------------------------------

    /** All archives of a game folder, later ones (Repentance+) first, like the game's mount order. */
    static final class Set {
        private final List<GameArchive> list = new ArrayList<>();

        private GameArchive translated;       // the language's own archive: its files live under "resources.<lang>/"
        private String prefix;

        Set(File packedDir, String lang) {
            File tr = new File(packedDir, "repentance_" + lang + ".a");
            if (!"en".equals(lang) && tr.isFile()) {
                try { translated = new GameArchive(tr); prefix = "resources." + lang + "/"; }
                catch (IOException e) { android.util.Log.w("IsaacDuo", "archive " + tr.getName() + ": " + e); }
            }
            String[] order = { "afterbirthp.a", "afterbirth.a", "graphics.a", "fonts.a", "config.a", "animations.a" };
            for (String n : order) {
                File f = new File(packedDir, n);
                if (!f.isFile()) continue;
                try { list.add(new GameArchive(f)); } catch (IOException e) { android.util.Log.w("IsaacDuo", "archive " + n + ": " + e); }
            }
        }

        boolean ok() { return !list.isEmpty(); }

        /** Decoded bytes of `path` (e.g. "gfx/ui/minimap2.png"), or null if no archive has it. */
        byte[] read(String path) {
            if (translated != null) {
                long t = rawKey(prefix + path);
                if (translated.has(t)) {
                    try { return translated.read(t); } catch (IOException | RuntimeException e) {
                        android.util.Log.w("IsaacDuo", "read " + prefix + path + ": " + e);
                    }
                }
            }
            long k = keyOf(path);
            for (GameArchive a : list) {
                if (!a.has(k)) continue;
                try { return a.read(k); } catch (IOException | RuntimeException e) {
                    android.util.Log.w("IsaacDuo", "read " + path + ": " + e);
                    return null;
                }
            }
            return null;
        }
    }

    /** Laptop check: java GameArchive.java &lt;archive&gt; &lt;path&gt; &lt;out&gt; */
    static byte[] readFile(File archive, String path) throws IOException {
        return new GameArchive(archive).read(keyOf(path));
    }
}
