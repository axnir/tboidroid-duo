/* TboiDroid Duo, Copyright (C) 2026 espi0207 <https://github.com/espi0207/tboidroid-duo>
 * SPDX-License-Identifier: GPL-3.0-only */
package org.tboi.recomp;

import android.app.Activity;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;

/**
 * TboiDroid Duo: the touch controls, to be moved about. Each is dragged to its place; the one touched last can be made bigger
 * or smaller, or put away. It is kept on leaving, whichever way.
 */
public final class TouchEditor extends Activity {
    private static final int CHALK = 0xFFF6EDE4, DUST = 0xFFC3AFC1, LIGHT = 0xFFFFE2B0, KEY = 0xFF4A3850, SHELL = 0xFFE8705A;
    private static final int[] NAMES = { R.string.tc_move, R.string.tc_fire, R.string.tc_active, R.string.tc_bomb, R.string.tc_pocket, R.string.tc_drop, R.string.tc_map, R.string.tc_pause, R.string.tc_restart };

    private Board board;
    private TextView name, show;
    private SeekBar size, alpha;
    private Typeface plain, bold;
    private boolean setting;

    private int dp(float v) { return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics())); }
    private SharedPreferences prefs() { return getSharedPreferences(Launcher.PREFS, MODE_PRIVATE); }

    @Override protected void attachBaseContext(android.content.Context base) { super.attachBaseContext(GameLanguage.words(base)); }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        MenuPad.read(this);
        plain = Typeface.createFromAsset(getAssets(), "fonts/NationalPark-Regular.ttf");
        bold = Typeface.createFromAsset(getAssets(), "fonts/NationalPark-Bold.ttf");
        WindowManager.LayoutParams wide = getWindow().getAttributes();
        wide.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS;
        getWindow().setAttributes(wide);
        getWindow().setDecorFitsSystemWindows(false);
        FrameLayout root = new FrameLayout(this);
        root.addView(board = new Board(), new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(dp(330), ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER_HORIZONTAL | Gravity.TOP);
        lp.topMargin = dp(66);
        root.addView(tools(), lp);
        setContentView(root);
    }

    @Override public boolean dispatchKeyEvent(android.view.KeyEvent e) {
        android.view.KeyEvent t = MenuPad.turned(e);
        if (t == null) return super.dispatchKeyEvent(e);
        super.dispatchKeyEvent(t);
        return true;
    }

    @Override public void onWindowFocusChanged(boolean has) {
        super.onWindowFocusChanged(has);
        WindowInsetsController c = getWindow().getInsetsController();
        if (has && c != null) { c.hide(WindowInsets.Type.systemBars()); c.setSystemBarsBehavior(WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE); }
    }

    @Override protected void onPause() { super.onPause(); keep(); }
    @Override protected void onDestroy() { super.onDestroy(); board.skin.close(); }

    private void keep() {
        if (board.t != null) prefs().edit().putString(TouchLayout.PREF_PLACES, board.t.places()).putFloat(TouchLayout.PREF_ALPHA, board.t.alpha).commit();
    }

    // ---- the tools, in the middle, where no thumb plays -------------------------------------------------------------

    private View tools() {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        l.setPadding(dp(16), dp(12), dp(16), dp(12));
        GradientDrawable g = new GradientDrawable();
        g.setColor(0xF0231829); g.setCornerRadius(dp(10)); g.setStroke(dp(1.5f), 0xFF4E3B53);
        l.setBackground(g);
        l.setClickable(true);                                       // the board behind does not get its touches
        l.setFocusable(false);                                      // nor does it keep a pad from its buttons
        name = text(getString(R.string.tc_hint), 16, bold, LIGHT);
        l.addView(name);
        size = bar(l, R.string.tc_size, 70, v -> { if (board.pick >= 0) { board.t.resize(board.pick, 0.6f + v / 100f); board.invalidate(); } });
        alpha = bar(l, R.string.tc_alpha, 75, v -> { board.t.alpha = 0.25f + v / 100f; board.invalidate(); });
        LinearLayout one = row(l), two = row(l);
        show = button(R.string.tc_hide, KEY, v -> { if (board.pick >= 0) { board.t.show(board.pick, board.t.off[board.pick]); picked(); board.invalidate(); } });
        put(one, show);
        put(one, button(R.string.tc_mirror, KEY, v -> { board.t.mirror(); board.invalidate(); }));
        put(two, button(R.string.tc_usual, KEY, v -> { prefs().edit().remove(TouchLayout.PREF_PLACES).remove(TouchLayout.PREF_ALPHA).commit(); board.pick = -1; board.load(); picked(); }));
        put(two, button(R.string.tc_done, SHELL, v -> finish()));
        return l;
    }

    private interface Slide { void to(int v); }
    private SeekBar bar(LinearLayout l, int label, int max, Slide then) {
        LinearLayout r = row(l);
        r.addView(text(getString(label), 14.5f, plain, DUST), new LinearLayout.LayoutParams(dp(92), ViewGroup.LayoutParams.WRAP_CONTENT));
        SeekBar s = new SeekBar(this);
        s.setMax(max);
        s.setContentDescription(getString(label));
        s.setProgressTintList(android.content.res.ColorStateList.valueOf(LIGHT));
        s.setThumbTintList(android.content.res.ColorStateList.valueOf(LIGHT));
        s.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar b, int v, boolean user) { if (!setting && board.t != null) then.to(v); }
            @Override public void onStartTrackingTouch(SeekBar b) { }
            @Override public void onStopTrackingTouch(SeekBar b) { }
        });
        r.addView(s, new LinearLayout.LayoutParams(0, dp(40), 1));
        return s;
    }

    private LinearLayout row(LinearLayout l) {
        LinearLayout r = new LinearLayout(this);
        r.setGravity(Gravity.CENTER_VERTICAL);
        l.addView(r, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return r;
    }
    private void put(LinearLayout r, View v) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(44), 1);
        lp.setMargins(dp(3), dp(4), dp(3), 0);
        r.addView(v, lp);
    }
    private TextView text(String s, float sp, Typeface f, int color) {
        TextView t = new TextView(this);
        t.setText(s); t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp); t.setTypeface(f); t.setTextColor(color);
        return t;
    }
    private TextView button(int label, int color, View.OnClickListener click) {
        TextView t = text(getString(label), 14.5f, bold, color == SHELL ? 0xFF231629 : CHALK);
        GradientDrawable g = new GradientDrawable(), lit = new GradientDrawable();
        g.setColor(color); g.setCornerRadius(dp(8));
        lit.setColor(color); lit.setCornerRadius(dp(8)); lit.setStroke(dp(2), CHALK);
        android.graphics.drawable.StateListDrawable s = new android.graphics.drawable.StateListDrawable();
        s.addState(new int[] { android.R.attr.state_pressed }, lit);
        s.addState(new int[] { android.R.attr.state_focused }, lit);
        s.addState(new int[0], g);
        t.setBackground(s);
        t.setGravity(Gravity.CENTER);
        t.setMaxLines(1);
        t.setAutoSizeTextTypeUniformWithConfiguration(10, 15, 1, TypedValue.COMPLEX_UNIT_SP);
        t.setPadding(dp(8), 0, dp(8), 0);
        t.setFocusable(true);
        t.setOnClickListener(click);
        return t;
    }

    private void picked() {
        int i = board.pick;
        setting = true;
        name.setText(i < 0 ? getString(R.string.tc_hint) : getString(NAMES[i]));
        size.setEnabled(i >= 0); size.setAlpha(i >= 0 ? 1 : 0.4f);
        size.setProgress(i < 0 ? 40 : Math.round((board.t.scale[i] - 0.6f) * 100));
        alpha.setProgress(Math.round((board.t.alpha - 0.25f) * 100));
        boolean can = i >= 0 && TouchLayout.optional(i);
        show.setEnabled(can); show.setAlpha(can ? 1 : 0.4f);
        show.setText(i >= 0 && board.t.off[i] ? R.string.tc_show : R.string.tc_hide);
        setting = false;
    }

    // ---- the screen, as in a run ------------------------------------------------------------------------------------

    private final class Board extends View {
        final TouchSkin skin = new TouchSkin(this);
        TouchLayout t;
        int pick = -1, finger = -1, l, r;
        private float dx, dy;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final TouchSkin.Held sample = new TouchSkin.Held();

        Board() {
            super(TouchEditor.this);
            sample.active = 105; sample.charge = 6; sample.pocket = 1; sample.pocketKind = 1; sample.bombs = 3;      // the D6, the Fool
        }
        @Override public WindowInsets onApplyWindowInsets(WindowInsets in) {
            android.view.DisplayCutout cut = in.getDisplayCutout();
            int a = cut == null ? 0 : cut.getSafeInsetLeft(), b = cut == null ? 0 : cut.getSafeInsetRight();
            if (a != l || b != r) { l = a; r = b; keep(); load(); }
            return super.onApplyWindowInsets(in);
        }
        @Override protected void onSizeChanged(int w, int h, int ow, int oh) {
            load();
            setSystemGestureExclusionRects(java.util.Arrays.asList(new Rect(0, 0, dp(48), h), new Rect(w - dp(48), 0, w, h)));
        }
        void load() {
            if (getWidth() == 0) return;
            t = TouchLayout.load(getContext(), getWidth(), getHeight(), l, r);
            picked();
            invalidate();
        }

        @Override protected void onDraw(Canvas c) {
            c.drawColor(0xFF150D1A);
            if (t == null) return;
            // the game's picture, in the middle
            int[] v = ScreenShape.of(getSharedPreferences(Launcher.PREFS, MODE_PRIVATE).getBoolean(Launcher.PREF_FILL, false), getWidth(), getHeight());
            float w = Math.min(getWidth(), (float) getHeight() * v[0] / v[1]), h = w * v[1] / v[0], x = (getWidth() - w) / 2, y = (getHeight() - h) / 2;
            p.setStyle(Paint.Style.FILL); p.setColor(0xFF33283A); c.drawRect(x, y, x + w, y + h, p);
            p.setColor(0xFF3D3146); c.drawRect(x + w * 0.085f, y + h * 0.13f, x + w * 0.915f, y + h * 0.87f, p);
            skin.walk(c, t, t.x[0], t.y[0], true, 0, 0);
            skin.shoot(c, t, t.x[1], t.y[1], true, ThumbStick.NONE);
            for (int i = TouchLayout.ACTIVE; i < TouchLayout.N; i++) {
                float was = t.alpha;
                if (t.off[i]) t.alpha = 0.25f;
                skin.button(c, t, i, false, sample);
                t.alpha = was;
                if (t.off[i]) { p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(dp(2)); p.setColor(SHELL); float k = t.r[i] * 0.7f; c.drawLine(t.x[i] - k, t.y[i] + k, t.x[i] + k, t.y[i] - k, p); }
            }
            if (pick >= 0) { p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(dp(2.5f)); p.setColor(LIGHT); c.drawCircle(t.x[pick], t.y[pick], t.r[pick] + dp(4), p); }
        }

        @Override public boolean onTouchEvent(MotionEvent e) {
            if (t == null) return true;
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN: {
                    float px = e.getX(), py = e.getY();
                    int best = -1;
                    float near = dp(10);
                    for (int i = TouchLayout.N - 1; i >= 0; i--) { float d = (float) Math.hypot(px - t.x[i], py - t.y[i]) - t.r[i]; if (i < TouchLayout.ACTIVE ? best < 0 && d < 0 : d < near) { near = d; best = i; } }
                    pick = best;
                    finger = best < 0 ? -1 : e.getPointerId(0);
                    if (best >= 0) { dx = t.x[best] - px; dy = t.y[best] - py; }
                    picked();
                    break; }
                case MotionEvent.ACTION_MOVE: {
                    int k = finger < 0 ? -1 : e.findPointerIndex(finger);
                    if (k >= 0) t.put(pick, e.getX(k) + dx, e.getY(k) + dy);
                    break; }
                case MotionEvent.ACTION_UP: case MotionEvent.ACTION_CANCEL: finger = -1; break;
                default: return true;
            }
            invalidate();
            return true;
        }
    }
}
