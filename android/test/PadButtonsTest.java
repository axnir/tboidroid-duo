/* TboiDroid Duo, Copyright (C) 2026 espi0207 <https://github.com/espi0207/tboidroid-duo>
 * SPDX-License-Identifier: GPL-3.0-only */
package org.tboi.recomp;

final class PadButtonsTest {
    static int bad;
    static final int A = 96, B = 97, X = 99, Y = 100, START = 108, L1 = 102;                    // Android's
    static void is(String what, Object got, Object want) { if (!got.equals(want)) { bad++; System.out.println("BAD  " + what + ": " + got + ", not " + want); } }
    public static void main(String[] a) {
        int none = PadButtons.BY_NAME, right = PadButtons.RIGHT, bottom = PadButtons.BOTTOM;
        // a pad with its A on the right (AYN's, as Nintendo's) sends A from the right; an Xbox one, from the bottom
        for (boolean onRight : new boolean[] { true, false }) {
            int atRight = onRight ? A : B, atBottom = onRight ? B : A;
            String pad = onRight ? "A on the right" : "A at the bottom";
            is(pad + ", never chosen: A accepts", PadButtons.says(none, onRight, A), 1);
            is(pad + ", never chosen: B goes back", PadButtons.says(none, onRight, B), -1);
            is(pad + ", right: accepts", PadButtons.says(right, onRight, atRight), 1);
            is(pad + ", right: the bottom goes back", PadButtons.says(right, onRight, atBottom), -1);
            is(pad + ", bottom: accepts", PadButtons.says(bottom, onRight, atBottom), 1);
            is(pad + ", bottom: the right goes back", PadButtons.says(bottom, onRight, atRight), -1);
            for (int choice : new int[] { none, right, bottom }) {
                is(pad + ", start accepts", PadButtons.says(choice, onRight, START), 1);
                for (int other : new int[] { X, Y, L1, 4, 66 }) { is(pad + ", another says nothing", PadButtons.says(choice, onRight, other), 0); is(pad + ", another stays in the menus", PadButtons.menu(choice, onRight, other), other); }
                is(pad + ", one of each", PadButtons.menu(choice, onRight, A) + PadButtons.menu(choice, onRight, B), A + B);
            }
        }
        // what is shown as chosen before anybody chooses is what happens
        is("shown, A on the right", PadButtons.shown(none, true), right); is("shown, A at the bottom", PadButtons.shown(none, false), bottom);
        is("shown, chosen", PadButtons.shown(bottom, true), bottom); is("shown, chosen", PadButtons.shown(right, false), right);
        is("something odd kept is as never chosen", PadButtons.says(7, true, A), 1);
        // to shoot, only the place counts: Isaac's are Xbox's, A down, B right, X left, Y up
        is("shoot right", PadButtons.play(true, A), B); is("shoot down", PadButtons.play(true, B), A); is("shoot up", PadButtons.play(true, X), Y); is("shoot left", PadButtons.play(true, Y), X);
        for (int k : new int[] { A, B, X, Y, START }) is("shoot, Xbox", PadButtons.play(false, k), k);
        is("start, playing", PadButtons.play(true, START), START);
        // AYN's setting is of the pad of the console, not of one that is plugged into it; and to Android that one has AYN's maker too: only its name is its own
        is("the console's own", PadButtons.aOnRight(true, "Odin Controller", true), true); is("an Xbox one on that console", PadButtons.aOnRight(true, "Microsoft X-Box 360 pad", true), false);
        is("a console whose own is not known", PadButtons.aOnRight(true, "Some pad", false), true); is("without the setting", PadButtons.aOnRight(false, "Odin Controller", true), false);
        is("no name", PadButtons.aOnRight(true, null, true), false); is("own", PadButtons.own("AYN Thor Controller"), true); is("not own", PadButtons.own("Xbox Wireless Controller"), false); is("no name, not own", PadButtons.own(null), false);
        // the app's own screens: a keyboard's Esc goes back there, whatever the pad's setting; the rest that Android has already stays its own
        for (int choice : new int[] { none, right, bottom }) for (boolean onRight : new boolean[] { false, true }) {
            is("Esc goes back", PadButtons.app(choice, onRight, 111), 4);
            for (int k : new int[] { 4, 61, 66, 19, 20, 21, 22, 23, X, Y }) is("Android's own", PadButtons.app(choice, onRight, k), k);
        }
        is("the other accepts", PadButtons.app(right, false, B), 23); is("the other goes back", PadButtons.app(right, false, A), 4);
        is("as Android has them", PadButtons.app(bottom, false, A), A); is("as Android has them", PadButtons.app(bottom, false, B), B);
        // the arrows of a keyboard are not the cross of a pad, though Android calls them the same
        int keys = 0x101, pad = 0x501, stick = 0x1000511;                                   // InputDevice.SOURCE_*: keyboard, with gamepad, with joystick too
        for (int k = 19; k <= 22; k++) {
            is("a keyboard's arrow", PadButtons.arrow(k, true, keys), true); is("a pad's cross", PadButtons.arrow(k, false, pad), false);
            is("a pad's, though it has letters", PadButtons.arrow(k, true, pad), false); is("with sticks", PadButtons.arrow(k, true, stick), false); is("a remote's", PadButtons.arrow(k, false, 0x301), false);
        }
        is("its middle button is no arrow", PadButtons.arrow(23, true, keys), false); is("nor its letters", PadButtons.arrow(51, true, keys), false);
        System.out.println((bad == 0 ? "good" : "BAD") + "  pad buttons"); if (bad > 0) System.exit(1);
    }
}
