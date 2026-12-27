/* TboiDroid Duo, Copyright (C) 2026 espi0207 <https://github.com/espi0207/tboidroid-duo>
 * SPDX-License-Identifier: GPL-3.0-only */
package org.tboi.recomp;

final class ScreenShapeTest {
    static int bad;
    static void is(String what, Object got, Object want) { if (!got.equals(want)) { bad++; System.out.println("BAD  " + what + ": " + got + ", not " + want); } }
    static String of(boolean fill, int w, int h) { int[] v = ScreenShape.of(fill, w, h); return v[0] + "x" + v[1]; }
    public static void main(String[] a) {
        is("off", of(false, 2400, 1080), "960x540"); is("16:9", of(true, 1920, 1080), "960x540"); is("20:9", of(true, 2400, 1080), "1200x540"); is("S24", of(true, 3120, 1440), "1170x540");
        is("4:3", of(true, 1024, 768), "960x720"); is("16:10", of(true, 1280, 800), "960x600"); is("square", of(true, 1080, 1080), "960x800"); is("very long", of(true, 3000, 1000), "1400x540"); is("nothing", of(true, 0, 0), "960x540");
        is("seen, 16:9", ScreenShape.matters(1080, 1920), false); is("seen, 20:9", ScreenShape.matters(1080, 2400), true); is("seen, 4:3", ScreenShape.matters(1024, 768), true);
        for (int w = 400; w < 4000; w += 37) for (int h = 400; h < 2600; h += 41) {           // the game's scale stays at 2: floor(min(h/240, w/400))
            int[] v = ScreenShape.of(true, w, h);
            if ((v[0] & 1 | v[1] & 1) != 0 || v[0] < 960 || v[1] < 540 || v[0] > 1400 || v[1] > 800 || Math.min(v[1] / 240, v[0] / 400) != 2) is(w + "x" + h, v[0] + "x" + v[1], "scale 2");
        }
        is("options", ScreenShape.options("[Options]\r\nWindowWidth=960\r\nWindowHeight=540\r\nX=1\r\n", 1200, 540), "[Options]\r\nWindowWidth=1200\r\nWindowHeight=540\r\nX=1\r\n");
        is("options, not there", ScreenShape.options("[Options]\nChargeBars=1\n", 960, 720), "[Options]\nWindowHeight=720\nWindowWidth=960\nChargeBars=1\n");
        System.out.println((bad == 0 ? "good" : "BAD") + "  screen shape"); if (bad > 0) System.exit(1);
    }
}
