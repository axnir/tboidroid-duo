/* TboiDroid Duo, Copyright (C) 2026 espi0207 <https://github.com/espi0207/tboidroid-duo>
 * SPDX-License-Identifier: GPL-3.0-only */
package org.tboi.recomp;

/**
 * The size of the window the game thinks it has (issue #12): 960x540, or the shape of the screen if the player wants it filled.
 * Never less than 960 or 540, and then every one of the game's points is two pixels, as always, and what is left over shows more
 * around the room, as in a window of that shape on a PC.
 */
final class ScreenShape {
    static final int W = 960, H = 540;
    private static final int MOST_W = 1400, MOST_H = 800;             // host_shims_win.c's too (build_android.py)
    static int w = W, h = H;

    static void set(boolean fill, int sw, int sh) { int[] v = of(fill, sw, sh); w = v[0]; h = v[1]; }

    static int[] of(boolean fill, int sw, int sh) {
        if (!fill || sw <= 0 || sh <= 0) return new int[] { W, H };
        if ((long) sw * H >= (long) sh * W) return new int[] { Math.min(MOST_W, Math.round((float) sw * H / sh / 2) * 2), H };
        return new int[] { W, Math.min(MOST_H, Math.round((float) sh * W / sw / 2) * 2) };
    }

    /** Whether it would be seen: not on a screen that already is 16:9. */
    static boolean matters(int sw, int sh) { int[] v = of(true, Math.max(sw, sh), Math.min(sw, sh)); return v[0] > W + 8 || v[1] > H + 8; }

    /** The game's options with that size in them: it reads it there besides in its window. */
    static String options(String s, int w, int h) { return line(line(s, "WindowWidth", w), "WindowHeight", h); }
    private static String line(String s, String name, int v) {
        return s.contains(name + "=") ? s.replaceAll("(?m)^" + name + "=\\d*", name + "=" + v) : s.replaceFirst("\\[Options\\](\r?\n)", "[Options]$1" + name + "=" + v + "$1");
    }

    private ScreenShape() { }
}
