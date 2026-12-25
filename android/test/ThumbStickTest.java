/* TboiDroid Duo, Copyright (C) 2026 espi0207 <https://github.com/espi0207/tboidroid-duo>
 * SPDX-License-Identifier: GPL-3.0-only */
package org.tboi.recomp;

/** javac -d out ThumbStick.java ThumbStickTest.java && java -cp out org.tboi.recomp.ThumbStickTest */
public final class ThumbStickTest {
    private static int bad, all;
    private static void is(String what, boolean ok) { all++; if (!ok) { bad++; System.out.println("BAD  " + what); } }
    private static ThumbStick stick(boolean shoot, boolean fixed) { ThumbStick s = new ThumbStick(shoot); s.size(100, 25, fixed); return s; }
    /** Drags in small steps, as a finger does; how many times it went quiet on the way. */
    private static int drag(ThumbStick s, float x0, float y0, float x1, float y1) {
        int quiet = 0;
        for (int i = 1; i <= 50; i++) { s.move(x0 + (x1 - x0) * i / 50, y0 + (y1 - y0) * i / 50); if (s.x == 0 && s.y == 0) quiet++; }
        return quiet;
    }
    public static void main(String[] a) {
        int R = ThumbStick.RIGHT, U = ThumbStick.UP, L = ThumbStick.LEFT, D = ThumbStick.DOWN;
        ThumbStick s = stick(true, false);
        s.down(0, 0, 0, 0); is("landing does not shoot", s.dir == ThumbStick.NONE && s.x == 0);
        drag(s, 0, 0, 300, 0); is("right", s.dir == R && s.x > .99);
        int q = drag(s, 300, 0, 160, 0); is("a short way back turns round", s.dir == L && s.x < -.99); is("and never lets go", q == 0);
        q = drag(s, 160, 0, 160, -140); is("then up", s.dir == U && s.y > .7 && q == 0);
        q = drag(s, 160, -140, 160, 20); is("then down", s.dir == D && s.y < -.7 && q == 0);
        s.up(); is("lifting stops", s.dir == ThumbStick.NONE && s.x == 0 && s.y == 0);
        // every direction to every other one, without lifting
        int[][] v = { { 1, 0 }, { 0, -1 }, { -1, 0 }, { 0, 1 } };
        for (int f = 0; f < 2; f++) for (int i = 0; i < 4; i++) for (int j = 0; j < 4; j++) {
            s = stick(true, f == 1); s.down(500, 500, 500 + v[i][0] * 90, 500 + v[i][1] * 90);
            is("lands shooting " + i, s.dir == i);
            q = drag(s, 500 + v[i][0] * 90, 500 + v[i][1] * 90, 500 + v[j][0] * 90, 500 + v[j][1] * 90);
            is((f == 1 ? "fixed " : "") + i + " to " + j, s.dir == j && q == 0);
        }
        // a thumb trembling on the diagonal
        s = stick(true, true); s.down(0, 0, 90, 0); int turns = 0, was = s.dir;
        for (int i = 0; i < 200; i++) { double t = Math.toRadians(45 + (i % 2 == 0 ? 8 : -8)); s.move((float) Math.cos(t) * 90, (float) -Math.sin(t) * 90); if (s.dir != was) { turns++; was = s.dir; } }
        is("no flicker on the diagonal", turns == 0);
        // the axis the game goes by is always the one of the direction held
        for (int g = 0; g < 360; g++) { s.move((float) Math.cos(Math.toRadians(g)) * 90, (float) -Math.sin(Math.toRadians(g)) * 90);
            boolean across = Math.abs(s.x) > Math.abs(s.y); is("axis at " + g, across == (s.dir == R || s.dir == L)); }
        // walking
        s = stick(false, false); s.down(0, 0, 0, 0); s.move(20, 0); is("a resting thumb does not walk", s.x == 0);
        s.move(50, 0); is("half way walks slowly", s.x > .3 && s.x < .7 && s.y == 0);
        s.move(90, 0); is("all the way runs", s.x == 1);
        s.move((float) Math.cos(Math.toRadians(20)) * 90, (float) -Math.sin(Math.toRadians(20)) * 90); is("20 degrees is 20 degrees", Math.abs(Math.toDegrees(Math.atan2(s.y, s.x)) - 20) < .5);
        s.move((float) Math.cos(Math.toRadians(5)) * 90, (float) -Math.sin(Math.toRadians(5)) * 90); is("5 degrees is straight", s.y == 0);
        drag(s, 90, 0, 600, 0); drag(s, 600, 0, 440, 0); is("walking turns round too", s.x < -.5);
        for (int g = 0; g < 360; g++) { s = stick(false, true); s.down(0, 0, (float) Math.cos(Math.toRadians(g)) * 300, (float) Math.sin(Math.toRadians(g)) * 300); is("never over 1", Math.hypot(s.x, s.y) < 1.0001); }
        System.out.println((all - bad) + " of " + all + " right"); if (bad > 0) System.exit(1);
    }
}
