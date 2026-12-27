/* TboiDroid Duo, Copyright (C) 2026 espi0207 <https://github.com/espi0207/tboidroid-duo>
 * SPDX-License-Identifier: GPL-3.0-only */
package org.tboi.recomp;

import java.nio.charset.StandardCharsets;

/** What an isaac-ng.exe says it is, to tell the player why it is not the one. With files: what each of them is. */
final class GameImageTest {
    static int bad;
    static byte[] exe(String title) {
        byte[] b = new byte[5000], t = title.getBytes(StandardCharsets.US_ASCII);
        System.arraycopy(t, 0, b, 3000, t.length);
        return b;
    }
    static void is(String what, Object got, Object want) {
        if (!String.valueOf(got).equals(String.valueOf(want))) { bad++; System.out.println("BAD  " + what + ": " + got + ", not " + want); }
    }
    public static void main(String[] a) throws Exception {
        is("Repentance+", GameImage.title(exe("Binding of Isaac: Repentance+ v1.9.7.22.J527")), "Repentance+ v1.9.7.22");
        is("Repentance", GameImage.title(exe("Binding of Isaac: Repentance v1.7.9b.J835")), "Repentance v1.7.9b");
        is("no build", GameImage.title(exe("Binding of Isaac: Afterbirth+ v1.06")), "Afterbirth+ v1.06");
        is("a title without a version, then the one with it", GameImage.title(exe("Binding of Isaac: Repentance+ \0\0Binding of Isaac: Repentance+ v1.9.7.20.J514")), "Repentance+ v1.9.7.20");
        is("nothing", GameImage.title(exe("Some other game v1.0")), null);
        is("cut at the end", GameImage.title("Binding of Isaac: Repentance+ v1.9".getBytes(StandardCharsets.US_ASCII)), "Repentance+ v1.9");
        is("empty", GameImage.title(new byte[0]), null);

        is("another one", GameImage.why(exe("Binding of Isaac: Repentance+ v1.9.9.99.J1")), GameImage.OTHER);
        is("without Repentance+", GameImage.why(exe("Binding of Isaac: Repentance v1.7.9b.J835")), GameImage.NO_PLUS);
        is("ours, but changed", GameImage.why(exe("Binding of Isaac: Repentance+ v1.9.7.22.J527")), GameImage.CHANGED);
        is("not known", GameImage.why(exe("x")), GameImage.OTHER);

        for (String n : new String[] { "isaac-ng.exe", "Isaac-ng.exe.original.exe", "isaac-ng.original.exe", "isaac-ng.exe.bak" }) is(n, GameImage.maybe(n), true);
        for (String n : new String[] { "isaac.exe", "crash_uploader.exe", "steam_api.dll" }) is(n, GameImage.maybe(n), false);
        for (String f : a) {
            byte[] b = java.nio.file.Files.readAllBytes(java.nio.file.Path.of(f));
            GameImage.Version v = GameImage.of(b);
            System.out.println(f + ": " + (v == null ? "none of ours, " + GameImage.why(b) : v.name) + ", " + GameImage.title(b));
            b[0x3c + 200] ^= 1;
            is("one byte changed", GameImage.of(b) == null && GameImage.why(b) == GameImage.CHANGED, true);
        }
        System.out.println(bad == 0 ? "good  GameImageTest" : bad + " BAD in GameImageTest");
        System.exit(bad == 0 ? 0 : 1);
    }
}
