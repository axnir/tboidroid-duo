/* TboiDroid Duo, Copyright (C) 2026 espi0207 <https://github.com/espi0207/tboidroid-duo>
 * SPDX-License-Identifier: GPL-3.0-only */
package org.tboi.recomp;

final class PadHeldTest {
    static int bad;
    static final int A = 96, B = 97, L2 = 104, DP_RIGHT = 22, BIT_A = 0x1000, BIT_B = 0x2000;       // Android's keys, XInput's bits
    static final int UP = PadHeld.UP, RIGHT = PadHeld.RIGHT;
    static void is(String what, int got, int want) { if (got != want) { bad++; System.out.println("BAD  " + what + ": " + got + ", not " + want); } }
    public static void main(String[] a) {
        // issue #18: a D-pad that comes as an axis (most of them), and shooting with the buttons while walking
        PadHeld p = new PadHeld();
        p.axes(1, 0, 0, 0); is("walk right", p.buttons(), RIGHT);
        p.key(A, BIT_A, true); is("walk, and then shoot", p.buttons(), RIGHT | BIT_A);
        p.key(B, BIT_B, true); is("another shot on top", p.buttons(), RIGHT | BIT_A | BIT_B);
        p.key(A, BIT_A, false); is("let go of the first", p.buttons(), RIGHT | BIT_B);
        p.axes(1, -1, 0, 0); is("turn while shooting", p.buttons(), RIGHT | UP | BIT_B);
        p.key(B, BIT_B, false); is("stop shooting, still walking", p.buttons(), RIGHT | UP);
        p.axes(0, 0, 0, 0); is("stop", p.buttons(), 0);
        p.key(A, BIT_A, true); p.axes(1, 0, 0, 0); is("shoot, and then walk", p.buttons(), RIGHT | BIT_A);
        p.axes(0, 0, 0, 0); is("stop walking, still shooting", p.buttons(), BIT_A);
        // a D-pad that comes as keys
        p = new PadHeld();
        p.key(DP_RIGHT, RIGHT, true); p.key(A, BIT_A, true); is("keys: walk and shoot", p.buttons(), RIGHT | BIT_A);
        p.axes(0, 0, 0, 0); is("keys: a stick moves meanwhile", p.buttons(), RIGHT | BIT_A);
        p.key(DP_RIGHT, RIGHT, false); is("keys: stop walking", p.buttons(), BIT_A);
        // triggers that are only an axis
        p = new PadHeld();
        p.axes(0, 0, 1, 0); is("left trigger", p.lt(), 255); is("not the right one", p.rt(), 0);
        p.key(A, BIT_A, true); is("a button does not let go of the trigger", p.lt(), 255);
        p.axes(0, 0, 0.5f, 0); is("half way", p.lt(), 127);
        p.axes(0, 0, 0, 0); is("trigger let go", p.lt(), 0);
        // and those that are a key, or both
        p.key(L2, PadHeld.LT, true); is("as a key", p.lt(), 255); is("it is no button", p.buttons(), BIT_A);
        p.axes(0, 0, 0, 0); is("as a key, and a stick moves", p.lt(), 255);
        p.key(L2, PadHeld.LT, false); is("as a key, let go", p.lt(), 0);
        p.axes(0, 0, 1, 1); p.key(A, BIT_A, true); p.clear(); is("all let go", p.buttons() + p.lt() + p.rt(), 0);
        if (bad > 0) System.exit(1);
        System.out.println("good  the pad: walking and shooting at once, with any D-pad");
    }
}
