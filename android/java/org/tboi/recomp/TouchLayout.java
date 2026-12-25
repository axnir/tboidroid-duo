/* TboiDroid Duo, Copyright (C) 2026 espi0207 <https://github.com/espi0207/tboidroid-duo>
 * SPDX-License-Identifier: GPL-3.0-only */
package org.tboi.recomp;

import android.content.Context;
import android.content.SharedPreferences;

/**
 * TboiDroid Duo: where each touch control is, how big and whether it is there at all. Sizes are of a thumb (dp), not of the
 * screen. What the player moves (TouchEditor) is kept as fractions of the screen; the rest follows the usual places.
 */
final class TouchLayout {
    static final int MOVE = 0, FIRE = 1, ACTIVE = 2, BOMB = 3, POCKET = 4, DROP = 5, MAP = 6, PAUSE = 7, RESTART = 8, N = 9;
    static final String PREF_PLACES = "touch_places", PREF_ALPHA = "touch_alpha", PREF_FIXED = "touch_fixed", PREF_BUZZ = "touch_buzz";

    /** From the bottom corner of its side (the top middle for the last three) to the centre, and the radius; in dp. */
    private static final float[][] USUAL = {
            { 104, 100, 54 }, { 106, 102, 58 },
            { 208, 66, 31 }, { 190, 142, 28 }, { 271, 52, 27 }, { 325, 45, 22 },         // over the bottom wall, where nobody walks, and clear of the doors
            { 0, 27, 19 }, { 48, 27, 19 }, { 96, 27, 19 } };

    final float[] x = new float[N], y = new float[N], r = new float[N], scale = new float[N];
    final boolean[] off = new boolean[N];
    private final boolean[] moved = new boolean[N];
    float alpha = 0.8f, dp;
    boolean fixed, buzz;
    int w, h;

    /** These can be put away; without the others there is no playing. */
    static boolean optional(int i) { return i >= ACTIVE && i != PAUSE; }

    static TouchLayout load(Context c, int w, int h, int left, int right) {
        TouchLayout t = new TouchLayout();
        SharedPreferences p = c.getSharedPreferences(Launcher.PREFS, Context.MODE_PRIVATE);
        t.alpha = Math.max(0.25f, Math.min(1f, p.getFloat(PREF_ALPHA, 0.8f)));
        t.fixed = p.getBoolean(PREF_FIXED, false);
        t.buzz = p.getBoolean(PREF_BUZZ, true);
        t.usual(c.getResources().getDisplayMetrics().density, w, h, left, right);
        t.read(p.getString(PREF_PLACES, ""));
        return t;
    }

    void usual(float density, int w, int h, int left, int right) {
        this.w = w; this.h = h;
        // a little smaller where they would not fit, a little bigger on a tablet
        dp = density * Math.max(0.6f, Math.min(1.25f, Math.min(h / density / 400f, w / density / 780f)));
        for (int i = 0; i < N; i++) {
            float[] u = USUAL[i];
            r[i] = u[2] * dp; scale[i] = 1; off[i] = false; moved[i] = false;
            if (i >= MAP) { x[i] = w * 0.5f + (52 + u[0]) * dp; y[i] = u[1] * dp; }
            else { x[i] = i == MOVE ? left + u[0] * dp : w - right - u[0] * dp; y[i] = h - u[1] * dp; }
        }
    }

    /** "id,x,y,scale,off;..." of what the player has touched. Anything odd in it is passed over. */
    private void read(String s) {
        for (String one : s.split(";")) try {
            String[] v = one.split(",");
            if (v.length != 5) continue;
            int i = Integer.parseInt(v[0]);
            if (i < 0 || i >= N) continue;
            float fx = Float.parseFloat(v[1]), fy = Float.parseFloat(v[2]), k = Float.parseFloat(v[3]);
            if (!(fx >= 0 && fx <= 1 && fy >= 0 && fy <= 1 && k >= 0.5f && k <= 2f)) continue;
            resize(i, k);
            off[i] = optional(i) && v[4].equals("1");
            put(i, fx * w, fy * h);
        } catch (NumberFormatException ignored) { }
    }

    String places() {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < N; i++) if (moved[i])
            b.append(i).append(',').append(x[i] / w).append(',').append(y[i] / h).append(',').append(scale[i]).append(',').append(off[i] ? 1 : 0).append(';');
        return b.toString();
    }

    void put(int i, float px, float py) {
        moved[i] = true;
        x[i] = Math.max(r[i], Math.min(w - r[i], px));
        y[i] = Math.max(r[i], Math.min(h - r[i], py));
    }
    void resize(int i, float k) { moved[i] = true; scale[i] = k; r[i] = USUAL[i][2] * dp * k; put(i, x[i], y[i]); }
    void show(int i, boolean on) { moved[i] = true; off[i] = !on; }
    /** For the left hand: everything on the other side. */
    void mirror() { for (int i = 0; i < N; i++) put(i, w - x[i], y[i]); }

    boolean leftHanded() { return x[MOVE] > x[FIRE]; }

    /** The button under a finger, or -1: the nearest of those it touches, with some room around them. */
    int hit(float px, float py) {
        int best = -1;
        float near = Float.MAX_VALUE;
        for (int i = ACTIVE; i < N; i++) {
            if (off[i]) continue;
            float d = (float) Math.hypot(px - x[i], py - y[i]) - r[i];
            if (d <= 7 * dp && d < near) { near = d; best = i; }
        }
        // a button's margin never eats into the pad
        if (best >= 0 && near > 0 && Math.hypot(px - x[FIRE], py - y[FIRE]) < r[FIRE]) return -1;
        return best;
    }
}
