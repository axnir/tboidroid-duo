/* TboiDroid Duo, Copyright (C) 2026 espi0207 <https://github.com/espi0207/tboidroid-duo>
 * SPDX-License-Identifier: GPL-3.0-only */
package org.tboi.recomp;

/**
 * TboiDroid Duo: a thumb on the glass, as a stick. No Android in here, so that it can be tried on its own (ThumbStickTest).
 *
 * The centre goes after the thumb: past `reach` it is dragged along, so turning round takes the same short way wherever the
 * thumb has ended up, and it never has to be lifted. A fixed stick keeps its centre where it is drawn.
 *
 * To shoot (`shoot`) the game has four directions. The one held stays until the thumb is well inside another, so it does
 * not flicker on the diagonals; and crossing the middle keeps it, so going from one side to the other never lets go
 * (which would fire a half-charged shot). Lifting the thumb is what stops.
 */
final class ThumbStick {
    static final int NONE = -1, RIGHT = 0, UP = 1, LEFT = 2, DOWN = 3;
    private static final double QUARTER = Math.PI / 2, STICKY = Math.toRadians(12), EDGE = Math.toRadians(43), MAGNET = Math.toRadians(8);

    final boolean shoot;
    private float reach, dead;
    private boolean fixed;
    /** Where its centre is now. */
    float cx, cy;
    boolean on;
    /** What comes out, -1 to 1, y up. */
    float x, y;
    /** The direction being shot in. */
    int dir = NONE;

    ThumbStick(boolean shoot) { this.shoot = shoot; }

    /** reach: how far the thumb goes for all of it; dead: how far before it counts. In pixels. */
    void size(float reach, float dead, boolean fixed) { this.reach = reach; this.dead = dead; this.fixed = fixed; }

    /** A thumb lands at px, py on a stick whose centre is at ox, oy. */
    void down(float ox, float oy, float px, float py) {
        cx = ox; cy = oy; on = true; x = y = 0; dir = NONE;
        move(px, py);
    }

    void move(float px, float py) {
        if (!on) return;
        float dx = px - cx, dy = py - cy;
        float d = (float) Math.hypot(dx, dy);
        if (!fixed && d > reach) {
            cx = px - dx / d * reach; cy = py - dy / d * reach;
            dx = px - cx; dy = py - cy; d = reach;
        }
        if (d <= dead) { if (!shoot || dir == NONE) { x = y = 0; } return; }
        double a = Math.atan2(-dy, dx);
        if (shoot) {
            double off = dir == NONE ? Math.PI : turn(a - dir * QUARTER);
            if (Math.abs(off) > QUARTER / 2 + STICKY) { dir = (int) Math.floorMod(Math.round(a / QUARTER), 4L); off = turn(a - dir * QUARTER); }
            a = dir * QUARTER + Math.max(-EDGE, Math.min(EDGE, off));
            x = (float) Math.cos(a); y = (float) Math.sin(a);
            return;
        }
        double near = Math.round(a / QUARTER) * QUARTER;
        if (Math.abs(a - near) < MAGNET) a = near;              // straight is straight: doors, and lining up a shot
        float full = reach * 0.8f, m = d >= full ? 1f : (d - dead) / (full - dead);
        x = (float) Math.cos(a) * m; y = (float) Math.sin(a) * m;
    }

    void up() { on = false; x = y = 0; dir = NONE; }

    private static double turn(double a) { while (a > Math.PI) a -= 2 * Math.PI; while (a <= -Math.PI) a += 2 * Math.PI; return a; }
}
