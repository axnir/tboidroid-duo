/* TboiDroid Duo, Copyright (C) 2026 espi0207 <https://github.com/espi0207/tboidroid-duo>
 * SPDX-License-Identifier: GPL-3.0-only */
package org.tboi.recomp;

import android.view.KeyEvent;

import java.util.function.Consumer;

/**
 * The pad in this app's own menus, with the same two buttons as in the game: the lower one says yes and the right one goes back.
 * Android goes by their names, and in AYN's Nintendo-style layout those two are swapped (ControlsView.readPadLayout, issue #9).
 */
final class MenuPad {
    private static boolean backDown;

    /** Whether it was one of the two: `press` gets it as the pad's centre, and `back` runs when the other is let go. */
    static boolean key(KeyEvent e, Consumer<KeyEvent> press, Runnable back) {
        if (!ControlsView.byPosition()) return false;
        int c = e.getKeyCode(), a = e.getAction();
        if (c == KeyEvent.KEYCODE_BUTTON_B) {
            press.accept(new KeyEvent(e.getDownTime(), e.getEventTime(), a, KeyEvent.KEYCODE_DPAD_CENTER, e.getRepeatCount(),
                    e.getMetaState(), e.getDeviceId(), e.getScanCode(), e.getFlags(), e.getSource()));
            return true;
        }
        if (c != KeyEvent.KEYCODE_BUTTON_A) return false;
        if (a == KeyEvent.ACTION_DOWN) { if (e.getRepeatCount() == 0) backDown = true; }
        else if (a == KeyEvent.ACTION_UP && backDown) { backDown = false; if (!e.isCanceled()) back.run(); }
        return true;
    }

    private MenuPad() { }
}
