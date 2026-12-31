/* TboiDroid Duo, Copyright (C) 2026 espi0207 <https://github.com/espi0207/tboidroid-duo>
 * SPDX-License-Identifier: GPL-3.0-only */
package org.tboi.recomp;

/**
 * What is held on the pad. A D-pad and the triggers come as keys on some pads and as axes on others, in messages of their own that
 * say nothing of the rest: each kind is kept apart and put together on asking, so that a button does not let go of the D-pad
 * (issue #18) nor the other way round.
 */
final class PadHeld {
    static final int UP = 0x0001, DOWN = 0x0002, LEFT = 0x0004, RIGHT = 0x0008;     // XInput's
    static final int LT = -1, RT = -2;                                             // the triggers, among the keys
    private final java.util.HashMap<Integer, Integer> keys = new java.util.HashMap<Integer, Integer>();
    private int hat, ltAxis, rtAxis;

    /** A key: the button it is, or LT or RT. */
    void key(int code, int button, boolean down) { if (down) keys.put(code, button); else keys.remove(code); }

    /** The D-pad and the triggers, for the pads that have them as axes. */
    void axes(float hatX, float hatY, float lt, float rt) {
        hat = (hatY < -0.5f ? UP : hatY > 0.5f ? DOWN : 0) | (hatX < -0.5f ? LEFT : hatX > 0.5f ? RIGHT : 0);
        ltAxis = pressed(lt);
        rtAxis = pressed(rt);
    }
    private static int pressed(float v) { return (int) (Math.max(0f, Math.min(1f, v)) * 255f); }

    void clear() { keys.clear(); hat = ltAxis = rtAxis = 0; }

    int buttons() { int b = hat; for (int k : keys.values()) if (k > 0) b |= k; return b; }
    int lt() { return keys.containsValue(LT) ? 255 : ltAxis; }
    int rt() { return keys.containsValue(RT) ? 255 : rtAxis; }
}
