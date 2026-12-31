/* TboiDroid Duo, Copyright (C) 2026 espi0207 <https://github.com/espi0207/tboidroid-duo>
 * SPDX-License-Identifier: GPL-3.0-only */
package org.tboi.recomp;

public final class NewVersionTest {
    static void is(Object a, Object b, String what) { if (!String.valueOf(a).equals(String.valueOf(b))) { System.out.println("BAD  " + what + ": " + a); System.exit(1); } System.out.println("good  " + what); }
    public static void main(String[] x) {
        String at = "https://github.com/espi0207/tboidroid-duo/releases/tag/";
        is(NewVersion.in(at + "v0.3.6"), "0.3.6", "the number in GitHub's answer");
        is(NewVersion.in(null), null, "no answer"); is(NewVersion.in("https://github.com/login"), null, "sent somewhere else");
        is(NewVersion.in("https://example.com/espi0207/tboidroid-duo/releases/tag/v9.9.9"), null, "somebody else's page");
        is(NewVersion.in(at + "v0.3.6-beta"), null, "a trial one"); is(NewVersion.in(at + "v0.3.99999999999"), null, "a number that is not one");
        is(NewVersion.after("0.3.6", "0.3.5"), true, "newer"); is(NewVersion.after("0.3.5", "0.3.5"), false, "the same"); is(NewVersion.after("0.3.4", "0.3.5"), false, "older: before it is out");
        is(NewVersion.after("0.3.10", "0.3.9"), true, "ten is after nine"); is(NewVersion.after("0.4", "0.3.9"), true, "with fewer numbers"); is(NewVersion.after("0.3.5", "0.3.5.0"), false, "a zero more is the same");
        is(NewVersion.after("0.3.6", ""), false, "ours is not known"); is(NewVersion.after(null, "0.3.5"), false, "theirs is not known");
    }
}
