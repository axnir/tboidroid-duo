/* TboiDroid Duo, Copyright (C) 2026 espi0207 <https://github.com/espi0207/tboidroid-duo>
 * SPDX-License-Identifier: GPL-3.0-only */
package org.tboi.recomp;

import android.animation.ValueAnimator;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.pm.ShortcutInfo;
import android.content.pm.ShortcutManager;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Insets;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.Animatable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.Icon;
import android.graphics.drawable.StateListDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.RadioButton;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;

import java.io.File;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * TboiDroid Duo's start menu, drawn as the console it is for. On the left, the mark (a droid made of two screens, crying
 * from one onto the other) and Play; on the right, a screen with the choices, by what the player wants to do: each one with
 * how it is now, and what it has inside one page further. The menu speaks the language chosen for the game and works whole
 * with a controller.
 */
public final class Launcher extends Activity {
    static final String PREFS = "isaacduo";
    static final String PREF_PANEL = "second_screen", PREF_SKIP = "skip_menu", PREF_SHARP = "sharp", PREF_FILL = "fill_screen",
            PREF_TOUCH = "touch_buttons", PREF_SAVE_LEAVE = "save_on_leave", PREF_PLAYED = "played_at";
    static final int TOUCH_AUTO = 0, TOUCH_ALWAYS = 1, TOUCH_NEVER = 2;
    /** The long-press shortcut "Options": always shows the menu. */
    static final String ACTION_OPTIONS = "io.github.espi0207.tboidroidduo.OPTIONS";

    private static final int PICK_GAME = 1, PICK_MOD = 2, PICK_SAVE_IN = 3, PICK_SAVE_OUT = 4, PICK_LOG = 5, PICK_MOD_ZIP = 6;
    private static final int MAIN = 0, LANGUAGE = 1, MODS = 2, PICTURE = 3, TOGETHER = 4, STEAM = 5, LIBRARY = 6, COPIES = 7, LICENSES = 8,
            CONTROLS = 9, SAVES = 10, APP = 11, HELP = 12, HOW = 13, WHERE = 14, PANEL = 15;      // PANEL: only a row, it has no page

    // the console's case, its screens, its coral shell, the light of its eyes and its tears
    private static final int CASE = 0xFF33283A, DROP = 0xFF3D3146, SCREEN_TOP = 0xFF231829, SCREEN_LOW = 0xFF150D1A,
            BEZEL = 0xFF4E3B53, LINE = 0xFF3B2C41, KEY = 0xFF4A3850, KEY_LIT = 0xFF6D5571, SHELL = 0xFFE8705A, SHELL_LOW = 0xFFC9523F,
            LIGHT = 0xFFFFE2B0, TEAR = 0xFF6CC5E8, CHALK = 0xFFF6EDE4, DUST = 0xFFC3AFC1, INK = 0xFF231629, ALERT = 0xFFFFA58F;

    private Typeface plain, bold;
    private TextView play, status, importBtn;
    private ProgressBar bar;
    private ScrollView pages;
    private int page = MAIN, exportSlot = 1;
    private static boolean busy;                    // a copy is going on (it outlives a rotation or a language change)
    private final Handler ui = new Handler(Looper.getMainLooper());

    private int dp(float v) { return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics())); }
    private SharedPreferences prefs() { return getSharedPreferences(PREFS, MODE_PRIVATE); }

    @Override protected void attachBaseContext(Context base) {
        super.attachBaseContext(GameLanguage.words(base));
    }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        MenuPad.read(this);
        publishShortcut();
        if (b != null) exportSlot = b.getInt("slot", 1);
        // opened again from the home screen with the game running above it in the same task: the game shows
        if (!isTaskRoot() && Intent.ACTION_MAIN.equals(getIntent().getAction()) && getIntent().hasCategory(Intent.CATEGORY_LAUNCHER)) {
            finish();
            return;
        }
        if (b == null && prefs().getBoolean(PREF_SKIP, false) && !ACTION_OPTIONS.equals(getIntent().getAction()) && Files.installed(this) && GameCode.ready(this)) {
            opening();
            return;
        }
        // the mods the port brings are there to be seen before the first game
        if (Files.installed(this)) BundledMods.setUp(getAssets(), Files.root(this));

        plain = Typeface.createFromAsset(getAssets(), "fonts/NationalPark-Regular.ttf");
        bold = Typeface.createFromAsset(getAssets(), "fonts/NationalPark-Bold.ttf");

        // the background beside the camera too; what is in front keeps away from it (the padding below)
        android.view.WindowManager.LayoutParams wide = getWindow().getAttributes();
        wide.layoutInDisplayCutoutMode = android.view.WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS;
        getWindow().setAttributes(wide);
        getWindow().setDecorFitsSystemWindows(false);
        LinearLayout root = new LinearLayout(this);
        root.setBackground(new Shell());
        root.setOnApplyWindowInsetsListener((v, in) -> {
            Insets i = in.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
            v.setPadding(i.left, i.top, i.right, i.bottom);
            return in;
        });
        root.addView(left(b == null), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 0.42f));
        pages = new ScrollView(this);
        pages.setDefaultFocusHighlightEnabled(false);      // with a pad and nothing else to choose, Android tints the whole column
        pages.setFillViewport(true);
        pages.setVerticalScrollBarEnabled(false);
        pages.setBackground(new Glass());
        pages.setClipToOutline(true);
        pages.setPadding(dp(8), dp(6), dp(8), dp(6));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 0.58f);
        lp.setMargins(0, dp(18), dp(22), dp(18));
        android.widget.FrameLayout bezel = new android.widget.FrameLayout(this);
        bezel.setBackground(shape(BEZEL, 0, 0));
        ((GradientDrawable) bezel.getBackground()).setCornerRadius(dp(18));
        bezel.setPadding(dp(6), dp(6), dp(6), dp(6));
        bezel.addView(pages);
        // that there is more below: the page fades there, with a small arrow, until its end is reached
        pages.setVerticalFadingEdgeEnabled(true);
        pages.setFadingEdgeLength(dp(46));
        ImageView more = arrow(90);
        more.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        more.setVisibility(View.INVISIBLE);
        bezel.addView(more, new android.widget.FrameLayout.LayoutParams(dp(20), dp(20), Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL));
        pages.getViewTreeObserver().addOnPreDrawListener(() -> {
            // a few points of margin are not something to read
            boolean below = pages.getChildCount() > 0 && pages.getChildAt(0).getBottom() + pages.getPaddingBottom() - pages.getHeight() - pages.getScrollY() > dp(16);
            int v = below ? View.VISIBLE : View.INVISIBLE;
            if (more.getVisibility() != v) more.setVisibility(v);
            return true;
        });
        root.addView(bezel, lp);
        setContentView(root);
        root.setSystemUiVisibility(View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);

        show(b == null ? MAIN : b.getInt("page", MAIN));
        refresh();
        if (play.isEnabled()) play.requestFocus();
        // a new version of the app, or files put here by hand: the game is translated again, once
        if (Files.installed(this) && !GameCode.ready(this)) work(this::prepare);
    }

    private Files.Result prepare(Files.Progress p) {
        try { GameCode.prepare(getApplicationContext(), p); return new Files.Result(true, getString(R.string.prepared)); }
        catch (java.io.IOException | UnsatisfiedLinkError e) {
            android.util.Log.w("IsaacDuo", "game code", e);
            return new Files.Result(false, getString(R.string.code_failed));
        }
    }

    @Override protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putInt("slot", exportSlot);
        out.putInt("page", page == LANGUAGE ? above(page) : page);
    }

    @Override protected void onResume() {
        super.onResume();
        if (play != null && !busy) { refresh(); if (page == MAIN) told(); sendSaves(); }
        screens().registerDisplayListener(plugged, ui);
    }

    @Override protected void onPause() { super.onPause(); screens().unregisterDisplayListener(plugged); }

    private android.hardware.display.DisplayManager screens() { return getSystemService(android.hardware.display.DisplayManager.class); }
    /** A second screen that comes or goes while the menu is there: its row too. */
    private final android.hardware.display.DisplayManager.DisplayListener plugged = new android.hardware.display.DisplayManager.DisplayListener() {
        @Override public void onDisplayAdded(int id) { if (page == MAIN && pages != null) told(); }
        @Override public void onDisplayRemoved(int id) { if (page == MAIN && pages != null) told(); }
        @Override public void onDisplayChanged(int id) { }
    };

    /** The first page again, as things are now, without moving from where the player is. */
    private void told() {
        View had = pages.findFocus();
        Object row = had == null ? null : had.getTag();
        int y = pages.getScrollY();
        show(MAIN);
        View now = row == null ? null : pages.findViewWithTag(row);
        if (now != null) now.requestFocus(); else if (had != null) play.requestFocus();
        pages.post(() -> pages.scrollTo(0, y));
    }

    @Override protected void onDestroy() { stopAsking(); stopSaves(); web.shutdownNow(); super.onDestroy(); }

    @Override public void onBackPressed() {
        if (page != MAIN) show(above(page)); else super.onBackPressed();
    }

    // ---- opening straight into the game: a moment to change your mind -----------------------------------------------

    private boolean opening;
    private long openedAt;
    private TextView openingText;
    private final Runnable go = this::launch;

    /** With "Open the game directly" on, the mark shows for a moment, and a touch or a button brings the menu back. */
    private void opening() {
        opening = true;
        openedAt = android.os.SystemClock.uptimeMillis();
        plain = Typeface.createFromAsset(getAssets(), "fonts/NationalPark-Regular.ttf");
        bold = Typeface.createFromAsset(getAssets(), "fonts/NationalPark-Bold.ttf");
        LinearLayout l = column();
        l.setGravity(Gravity.CENTER);
        l.setBackgroundColor(CASE);
        ImageView mark = new ImageView(this);
        mark.setImageResource(R.drawable.marca_anim);
        l.addView(mark, new LinearLayout.LayoutParams(dp(104), dp(131)));
        if (ValueAnimator.areAnimatorsEnabled() && mark.getDrawable() instanceof Animatable) mark.post(((Animatable) mark.getDrawable())::start);
        TextView t = text(getString(R.string.opening), 24, bold, CHALK), h = text(getString(R.string.opening_menu), 16, plain, DUST);
        t.setGravity(Gravity.CENTER);
        h.setGravity(Gravity.CENTER);
        l.addView(t, below(18));
        l.addView(h, below(4));
        openingText = t;
        setContentView(l);
        l.setSystemUiVisibility(View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);
        startGame();
    }

    private boolean toMenu() {
        if (!opening) return false;
        opening = false;
        ui.removeCallbacks(go);
        stopSaves();
        getIntent().setAction(ACTION_OPTIONS);
        recreate();
        return true;
    }

    @Override public boolean dispatchKeyEvent(android.view.KeyEvent e) {
        // a new press only: the button that opened the app may still be going up
        if (opening) { if (e.getAction() == android.view.KeyEvent.ACTION_DOWN && e.getRepeatCount() == 0) toMenu(); return true; }
        android.view.KeyEvent t = MenuPad.turned(e);
        if (t == null) return super.dispatchKeyEvent(e);
        super.dispatchKeyEvent(t);
        return true;
    }

    @Override public boolean dispatchTouchEvent(android.view.MotionEvent e) {
        if (opening) { if (e.getActionMasked() == android.view.MotionEvent.ACTION_DOWN) toMenu(); return true; }
        return super.dispatchTouchEvent(e);
    }

    @Override protected void onStop() {
        super.onStop();
        if (opening) { opening = false; ui.removeCallbacks(go); stopSaves(); finish(); }       // gone elsewhere meanwhile: no game popping up later
    }

    /** From the game's title page on the lower screen: ends the game and shows this menu. */
    static Intent menuIntent(Context c) {
        return new Intent(ACTION_OPTIONS).setClass(c, Launcher.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
    }

    // ---- left: the mark and Play ---------------------------------------------------------------------

    private ImageView mark;
    /** A phone lying down: Play has to fit. */
    private boolean low() { return getResources().getConfiguration().screenHeightDp < 420; }
    private View left(boolean open) {
        boolean low = low();
        LinearLayout col = column();
        col.setGravity(Gravity.CENTER_VERTICAL);
        col.setPadding(dp(38), dp(low ? 10 : 16), dp(34), dp(low ? 10 : 16));

        mark = new ImageView(this);
        mark.setImageResource(R.drawable.marca_anim);
        mark.setScaleType(ImageView.ScaleType.FIT_START);
        col.addView(mark, new LinearLayout.LayoutParams(dp(low ? 62 : 86), dp(low ? 78 : 108)));
        // the tears fall once, when the menu opens
        if (open && ValueAnimator.areAnimatorsEnabled() && mark.getDrawable() instanceof Animatable)
            mark.post(((Animatable) mark.getDrawable())::start);

        TextView title = text(getString(R.string.app_name), 40, bold, CHALK);
        title.setMaxLines(1);
        title.setAutoSizeTextTypeUniformWithConfiguration(24, low ? 40 : 48, 1, TypedValue.COMPLEX_UNIT_SP);     // one line, as big as fits
        title.setGravity(Gravity.CENTER_VERTICAL);
        title.setIncludeFontPadding(false);
        title.setLetterSpacing(-0.02f);
        LinearLayout.LayoutParams tlp = below(low ? 8 : 12);
        tlp.height = dp(low ? 46 : 54);
        col.addView(title, tlp);
        View tagline = text(getString(R.string.tagline), 14.5f, plain, DUST);
        col.addView(tagline, below(4));

        play = text(getString(R.string.btn_play), 25, bold, INK);
        play.setGravity(Gravity.CENTER);
        StateListDrawable key = new StateListDrawable();
        key.addState(new int[] { android.R.attr.state_pressed }, new Key(SHELL_LOW, 0));
        key.addState(new int[] { android.R.attr.state_focused }, new Key(SHELL, CHALK));
        key.addState(new int[0], new Key(SHELL, 0));
        play.setBackground(key);
        play.setFocusable(true);
        play.setOnClickListener(v -> startGame());
        LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(62));
        plp.topMargin = dp(low ? 14 : 22);
        col.addView(play, plp);

        bar = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        bar.setMax(100);
        bar.setProgressTintList(ColorStateList.valueOf(TEAR));
        bar.setVisibility(View.GONE);
        col.addView(bar, below(12));
        status = text("", 14, plain, DUST);
        status.setVisibility(View.GONE);
        status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        col.addView(status, below(10));
        importBtn = button(R.string.btn_import, v -> pickFolder(PICK_GAME));
        importBtn.setVisibility(View.GONE);
        LinearLayout.LayoutParams ip = below(10);
        ip.width = ViewGroup.LayoutParams.WRAP_CONTENT;
        col.addView(importBtn, ip);

        ScrollView sv = new ScrollView(this);
        sv.setDefaultFocusHighlightEnabled(false);      // with a pad and nothing else to choose, Android tints the whole column
        sv.setFillViewport(true);
        sv.setVerticalScrollBarEnabled(false);
        sv.addView(col);
        sv.getViewTreeObserver().addOnPreDrawListener(() -> {        // with big letters, Play before anything else
            if (sv.getHeight() == 0 || play.getBottom() + dp(6) <= sv.getHeight()) return true;
            View less = tagline.getVisibility() == View.VISIBLE ? tagline : mark;
            if (less.getVisibility() != View.VISIBLE) return true;
            less.setVisibility(View.GONE);
            return false;
        });
        return sv;
    }

    /** Under Play: only problems and the result of what was just done. */
    private void say(String m, boolean alert) {
        status.setText(m);
        status.setTextColor(alert ? ALERT : DUST);
        status.setVisibility(m == null || m.isEmpty() ? View.GONE : View.VISIBLE);
    }

    private void refresh() {
        boolean ok = Files.installed(this);
        play.setEnabled(ok && !busy);
        play.setFocusable(ok);
        play.setAlpha(ok && !busy ? 1f : 0.4f);
        importBtn.setVisibility(ok || busy ? View.GONE : View.VISIBLE);
        mark.setVisibility(importBtn.getVisibility() == View.VISIBLE && low() ? View.GONE : View.VISIBLE);       // that button matters more
        if (!ok) { say(getString(R.string.no_data), true); return; }
        // crash.txt is written when the game falls over; newer than the last start, it is news
        long at = prefs().getLong(PREF_PLAYED, 0);
        File crash = Files.crashFile(this);
        if (at > 0 && crash.isFile() && crash.length() > 0 && crash.lastModified() > at) say(getString(R.string.crash), true);
    }

    private void startGame() {
        if (saves != null) { stopSaves(); launch(); return; }                     // Play again: without waiting for Steam
        if (!SteamCloud.on(this) || !SteamCloud.online(this) || !gameOpen().isEmpty()) { launch(); return; }
        if (opening) openingText.setText(R.string.saves_wait); else say(getString(R.string.saves_wait) + " " + getString(R.string.saves_skip), false);
        ui.postDelayed(enough, 15000);
        checkSaves(new java.util.HashMap<>(), x -> {
            if (x.how != SteamCloud.OK || x.what.newer > 0) android.widget.Toast.makeText(getApplicationContext(), told(x), android.widget.Toast.LENGTH_LONG).show();
            launch();
        });
    }

    private void launch() {
        long early = opening ? openedAt + 1600 - android.os.SystemClock.uptimeMillis() : 0;
        if (early > 0) { ui.postDelayed(go, early); return; }                     // time to go back to the menu
        stopSaves();
        if (play != null) say("", false);
        boolean direct = opening;
        opening = false;
        playNow();
        if (direct) finish();
    }

    // ---- the saves in Steam Cloud, before playing ---------------------------------------------------------------------

    private SteamCloud.Turn saves;                              // the one going on; null, none
    private interface Checked { void done(SteamCloud.Result r); }
    private final Runnable enough = () -> {
        if (saves == null) return;
        stopSaves();
        android.widget.Toast.makeText(getApplicationContext(), getString(R.string.saves_no_net), android.widget.Toast.LENGTH_LONG).show();
        launch();
    };

    private void stopSaves() {
        ui.removeCallbacks(enough);
        if (saves != null) { saves.stop(); saves = null; }
    }

    private static final class Question { int slot; SaveSync.Side here, steam; String name() { return slot + here.what + steam.what; } }

    /** Compares the saves with Steam's. What has to be asked is asked with the connection closed, and then it goes again with the
     *  answers: each is good only for the very two saves that were on the screen. */
    private void checkSaves(java.util.Map<String, Integer> answers, Checked then) {
        SteamCloud.Turn t = saves = new SteamCloud.Turn();
        Context app = getApplicationContext();
        List<Question> ask = new ArrayList<>();
        SavesUp.start(app);
        new Thread(() -> {
            SteamCloud.Result x;
            try { x = t.go(app, false, (slot, here, steam) -> {
                Question q = new Question();
                q.slot = slot; q.here = here; q.steam = steam;
                Integer a = answers.get(q.name());
                if (a != null) return a;
                ask.add(q);
                return SaveSync.LATER;
            }); } finally { SavesUp.done(app); }
            ui.post(() -> {
                if (saves != t || isDestroyed()) return;
                if (x.how != SteamCloud.OK || ask.isEmpty()) { stopSaves(); then.done(x); return; }
                ui.removeCallbacks(enough);
                askSave(ask, 0, answers, x, then);
            });
        }, "steam-saves").start();
    }

    private void askSave(List<Question> l, int i, java.util.Map<String, Integer> answers, SteamCloud.Result x, Checked then) {
        if (i == l.size()) {
            boolean any = false;
            for (Question q : l) any |= answers.get(q.name()) != SaveSync.LATER;
            if (any) checkSaves(answers, then); else { stopSaves(); then.done(x); }
            return;
        }
        Question q = l.get(i);
        SteamCloud.Turn t = saves;
        Pick chosen = a -> { if (saves != t || isDestroyed()) return; answers.put(q.name(), a); askSave(l, i + 1, answers, x, then); };
        ask(new AlertDialog.Builder(this).setTitle(getString(R.string.saves_ask, q.slot))
                .setMessage(getString(R.string.saves_ask_here, side(q.here)) + "\n\n" + getString(R.string.saves_ask_there, side(q.steam)) + "\n\n" + getString(R.string.saves_ask_more, getString(R.string.copies_title)))
                .setPositiveButton(R.string.saves_use_here, (d, w) -> chosen.set(SaveSync.HERE)).setNegativeButton(R.string.saves_use_there, (d, w) -> chosen.set(SaveSync.STEAM))
                .setNeutralButton(R.string.saves_use_later, (d, w) -> chosen.set(SaveSync.LATER)).setOnCancelListener(d -> chosen.set(SaveSync.LATER)));
    }

    private String side(SaveSync.Side s) {
        return (s.when > 0 ? when(s.when * 1000) + "\n" : "") + getString(R.string.copy_what, s.secrets, s.deaths) + (s.run ? " · " + getString(R.string.saves_run) : "");
    }

    private String told(SteamCloud.Result x) {
        if (x.how == SteamCloud.SIGN_IN_AGAIN) return getString(R.string.steam_again);
        if (x.how == SteamCloud.NOT_OWNED) return getString(R.string.steam_not_owned);
        if (x.how != SteamCloud.OK) return getString(R.string.saves_no_net);
        if (x.what.newer > 0) return getString(R.string.saves_newer);
        if (x.what.broken > 0) return getString(R.string.saves_broken);
        if (x.what.unsure > 0) return getString(R.string.saves_unsure);
        if (x.what.waiting > 0) return getString(R.string.saves_later);
        return x.what.down + x.what.up == 0 ? getString(R.string.saves_same) : getString(R.string.saves_moved, x.what.down, x.what.up);
    }

    /** Back from the game: what is new here goes to Steam. */
    private void sendSaves() {
        if (saves != null || !SteamCloud.on(this)) return;
        Context app = getApplicationContext();
        SavesUp.start(app);                                         // the lid may be closed right now
        new Thread(() -> {
            try {
                for (int i = 0; i < 28 && !gameOpen().isEmpty(); i++) android.os.SystemClock.sleep(250);
                if (gameOpen().isEmpty()) new SteamCloud.Turn().go(app, true, null);
            } finally { SavesUp.done(app); }
        }, "steam-saves-up").start();
    }

    private static File endingMark(Context c) { return new File(c.getNoBackupFilesDir(), "game-ending"); }
    /** The game's process, over: it may still be sending a save, and another game does not begin in it. */
    static void ending(Context c) { try { Files.copy(new java.io.ByteArrayInputStream(new byte[0]), endingMark(c)); } catch (IOException e) { android.util.Log.w("IsaacDuo", "ending: " + e); } }

    private void playNow() { playNow(24); }
    private void playNow(int left) {
        if (endingMark(this).isFile()) {
            if (left > 0 && !gameOpen().isEmpty()) { ui.postDelayed(() -> { if (!isDestroyed()) playNow(left - 1); }, 250); return; }
            if (!endingMark(this).delete()) android.util.Log.w("IsaacDuo", "ending: it stays");
        }
        prefs().edit().putLong(PREF_PLAYED, System.currentTimeMillis()).commit();       // the game's process reads them from disk
        startActivity(new Intent(this, IsaacActivity.class));
    }

    // ---- right: the pages ---------------------------------------------------------------------------------

    /** The page a page was opened from. */
    private int above(int which) {
        switch (which) {
            case LIBRARY: return MODS;
            case COPIES: case WHERE: return SAVES;
            case LICENSES: return HELP;
            case HOW: return TOGETHER;
            case LANGUAGE: return Files.installed(this) ? APP : MAIN;         // without the game's files, it is on the first one
            default: return MAIN;
        }
    }

    private LinearLayout made(int which) {
        switch (which) {
            case LANGUAGE: return languagePage();
            case TOGETHER: return togetherPage();
            case HOW: return howPage();
            case SAVES: return savesPage();
            case WHERE: return wherePage();
            case COPIES: return copiesPage();
            case MODS: return modsPage();
            case LIBRARY: return libraryPage();
            case PICTURE: return picturePage();
            case CONTROLS: return controlsPage();
            case STEAM: return steamPage();
            case APP: return appPage();
            case HELP: return helpPage();
            case LICENSES: return licensesPage();
            default: return mainPage();
        }
    }

    private static final int FIRST = View.generateViewId();
    private void show(int which) {
        int from = page;
        page = which;
        if (which != STEAM) stopAsking();
        LinearLayout p = made(which);
        pages.removeAllViews();
        pages.addView(p);
        pages.scrollTo(0, 0);
        if (which != MAIN) p.getChildAt(0).requestFocus();
        // from Play, to the right: the first of the page, not the one that happens to be at its side
        for (int i = 0; i < p.getChildCount(); i++) if (p.getChildAt(i).isFocusable()) { p.getChildAt(i).setId(FIRST); play.setNextFocusRightId(FIRST); break; }
        if (from != MAIN && which != from) { View row = p.findViewWithTag(from); if (row != null) row.requestFocus(); }     // back where it was opened from
    }

    private LinearLayout mainPage() {
        LinearLayout p = column();
        p.setGravity(Gravity.CENTER_VERTICAL);
        if (!Files.installed(this)) { p.addView(languageRow(null)); p.addView(line()); }       // the first thing to be able to read the rest
        p.addView(door(TOGETHER, R.string.row_together, togetherNow()));
        p.addView(line());
        p.addView(door(SAVES, R.string.hdr_saves, savesNow()));
        p.addView(line());
        List<Files.Mod> mods = Files.mods(this);
        int on = 0;
        for (Files.Mod m : mods) if (m.on) on++;
        p.addView(door(MODS, R.string.row_mods, mods.isEmpty() ? getString(R.string.mods_none) : getString(R.string.mods_count, on, mods.size())));
        p.addView(line());
        p.addView(door(PICTURE, R.string.hdr_picture, getString(R.string.state_pixels, low(prefs().getBoolean(PREF_SHARP, false) ? R.string.pic_sharp : R.string.pic_soft))
                + (oddShape() && prefs().getBoolean(PREF_FILL, false) ? " · " + getString(R.string.state_fill) : "")));
        p.addView(line());
        int touch = prefs().getInt(PREF_TOUCH, TOUCH_AUTO);
        p.addView(door(CONTROLS, R.string.row_controls, getString(R.string.state_controls, low(touch == TOUCH_ALWAYS ? R.string.touch_always : touch == TOUCH_NEVER ? R.string.touch_never : R.string.touch_auto),
                low(MenuPad.shown() == PadButtons.RIGHT ? R.string.pad_right : R.string.pad_bottom))));
        p.addView(line());
        if (DuoPanel.findSecondDisplay(this) != null) {
            p.addView(tag(toggle(getString(R.string.row_panel), getString(R.string.row_panel_help), prefs().getBoolean(PREF_PANEL, true), true, x -> keep(PREF_PANEL, x)), PANEL));
            p.addView(line());
        }
        p.addView(door(STEAM, R.string.row_steam, getString(SteamAccount.in(this) ? R.string.row_steam_in : R.string.row_steam_help)));
        p.addView(line());
        p.addView(door(APP, R.string.row_app, GameLanguage.name(GameLanguage.current(this)) + " · " + getString(Files.installed(this) ? R.string.state_files : R.string.state_no_files)));
        p.addView(line());
        p.addView(door(HELP, R.string.row_help, getString(R.string.row_help_help)));
        return p;
    }

    /** A row that opens a page, with how things are in it. */
    private View door(int to, int title, String now) { return tag(row(getString(title), now, arrow(0), v -> show(to)), to); }
    private View languageRow(String help) { return tag(row(getString(R.string.row_language), help, value(GameLanguage.name(GameLanguage.current(this))), v -> show(LANGUAGE)), LANGUAGE); }
    /** A word inside a line. */
    /** A size as it is written in the app's language: 1,1 GB. Android's own Formatter goes by the device's until Android 14. */
    private String big(long bytes) {
        Locale l = getResources().getConfiguration().getLocales().get(0);
        boolean g = bytes >= 1000000000L, m = bytes >= 1000000;
        android.icu.text.NumberFormat n = android.icu.text.NumberFormat.getInstance(l);
        n.setMaximumFractionDigits(g || m && bytes < 10000000 ? 1 : 0);
        return android.icu.text.MeasureFormat.getInstance(l, android.icu.text.MeasureFormat.FormatWidth.SHORT, n).format(new android.icu.util.Measure(
                bytes / (g ? 1e9 : m ? 1e6 : 1e3), g ? android.icu.util.MeasureUnit.GIGABYTE : m ? android.icu.util.MeasureUnit.MEGABYTE : android.icu.util.MeasureUnit.KILOBYTE));
    }

    private String low(int word) { return getString(word).toLowerCase(getResources().getConfiguration().getLocales().get(0)); }

    private String togetherNow() {
        if (!Together.far(this)) return getString(R.string.state_near);
        int n = Together.friends(this).size();
        return n == 0 ? getString(R.string.state_far_none) : getResources().getQuantityString(R.plurals.state_far, n, n);
    }

    private String savesNow() {
        StringBuilder runs = new StringBuilder();
        int going = 0, some = 0;
        for (int s = 1; s <= 3; s++) {
            if (Files.save(this, s).length() > 0) some++;
            if (Files.going(this, s)) { going++; runs.append(runs.length() > 0 ? ", " : "").append(s); }
        }
        return (going > 0 ? getResources().getQuantityString(R.plurals.state_runs, going, runs) : some > 0 ? getResources().getQuantityString(R.plurals.state_saves, some, some) : getString(R.string.state_no_saves))
                + (SteamCloud.on(this) ? " · " + getString(R.string.state_cloud) : "");
    }

    private boolean oddShape() {
        Rect all = getWindowManager().getMaximumWindowMetrics().getBounds();
        return ScreenShape.matters(all.width(), all.height());
    }

    private static View tag(View v, int page) { v.setTag(page); return v; }

    private void keep(String pref, boolean on) { prefs().edit().putBoolean(pref, on).apply(); }

    private LinearLayout languagePage() {
        LinearLayout p = subPage(R.string.row_language);
        List<String> have = GameLanguage.available(this);
        String now = GameLanguage.current(this);
        for (String code : GameLanguage.all()) {
            boolean there = have.contains(code);
            RadioButton dot = dot(code.equals(now));
            LinearLayout r = row(GameLanguage.name(code), there ? null : getString(R.string.lang_missing), dot, !there ? null : v -> {
                GameLanguage.choose(this, code);
                recreate();                                     // the menu changes language too
            });
            if (!there) r.setAlpha(0.5f);
            p.addView(r);
        }
        if (have.size() < GameLanguage.all().size()) p.addView(note(getString(R.string.lang_help)));
        return p;
    }

    private LinearLayout togetherPage() {
        LinearLayout p = subPage(R.string.row_together);
        p.addView(row(getString(R.string.tog_name), null, value(Together.name(this)), v -> askName()));
        boolean far = Together.far(this);
        p.addView(toggle(getString(R.string.tog_far), getString(R.string.tog_far_help), far, true, on -> { Together.far(this, on); show(TOGETHER); focus(FAR); }, FAR));
        if (far) {
            p.addView(row(getString(R.string.tog_code), getString(R.string.tog_code_help), value(Together.code(this)), v -> shareCode()));
            java.util.Map<String, String> friends = Together.friends(this);
            for (java.util.Map.Entry<String, String> f : friends.entrySet())
                p.addView(row(f.getValue(), f.getKey(), arrow(0), v -> askForget(f.getKey(), f.getValue())));
            if (friends.size() < Together.FRIENDS_MAX) p.addView(buttons(button(R.string.tog_add, v -> askFriend())));
        }
        p.addView(door(HOW, R.string.how_title, getString(R.string.how_help)));
        return p;
    }

    private static final String FAR = "far";
    private void focus(Object row) { View v = pages.findViewWithTag(row); if (v != null) v.requestFocus(); }

    private LinearLayout howPage() {
        LinearLayout p = subPage(R.string.how_title);
        int[][] parts = { { R.string.how_near, R.string.tog_near }, { R.string.tog_far, R.string.how_far }, { R.string.how_need, R.string.tog_same }, { R.string.how_see, R.string.tog_private } };
        for (int[] x : parts) { p.addView(heading(x[0])); p.addView(told(getString(x[1]))); }
        return p;
    }

    /** Words long enough to go past the screen: with a pad, each is a stop on the way down. */
    private TextView told(String s) {
        TextView t = note(s);
        t.setFocusable(true);
        t.setBackground(rowStates());
        return t;
    }

    private android.widget.EditText field(String hint, String now, int type, int max) {
        android.widget.EditText e = new android.widget.EditText(this);
        e.setHint(hint);
        e.setTypeface(plain);
        e.setTextColor(CHALK);
        e.setHintTextColor(DUST);
        e.setBackgroundTintList(ColorStateList.valueOf(DUST));
        e.setSingleLine(true);
        e.setInputType(type);
        e.setFilters(new android.text.InputFilter[] { new android.text.InputFilter.LengthFilter(max) });
        if (now != null) { e.setText(now); e.setSelection(e.length()); }
        return e;
    }

    /** A question, dressed like the rest of the menu. */
    private AlertDialog ask(AlertDialog.Builder b) { return Dress.on(b.show(), look(bold, plain)); }

    static Dress.Look look(Typeface bold, Typeface plain) {
        Dress.Look k = new Dress.Look();
        k.title = k.strong = bold; k.body = plain; k.round = 14;
        k.back = SCREEN_TOP; k.line = BEZEL; k.words = CHALK; k.soft = DUST; k.call = SHELL; k.onCall = INK;
        return k;
    }

    private AlertDialog.Builder ask(int title, android.widget.EditText... fields) {
        LinearLayout l = column();
        l.setPadding(dp(22), dp(8), dp(22), 0);
        for (android.widget.EditText e : fields) l.addView(e);
        return new AlertDialog.Builder(this).setTitle(title).setView(l).setNegativeButton(R.string.cancel, null);
    }

    private static final int WORDS = android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_FLAG_CAP_WORDS | android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS,
            CODES = android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS | android.text.InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD;

    private void askName() {
        android.widget.EditText e = field(getString(R.string.tog_name), Together.name(this), WORDS, 16);
        ask(ask(R.string.tog_name, e).setPositiveButton(R.string.save, (d, i) -> { Together.name(this, e.getText().toString()); show(TOGETHER); }));
    }

    private void askFriend() {
        android.widget.EditText code = field(getString(R.string.tog_friend_code), null, CODES, 12), name = field(getString(R.string.tog_friend_name), null, WORDS, 24);
        AlertDialog d = ask(ask(R.string.tog_add, code, name).setPositiveButton(R.string.save, null));
        d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {         // it stays open until the code is good
            String c = Together.readCode(code.getText().toString());
            if (c == null || c.equals(Together.code(this))) { code.setError(getString(c == null ? R.string.tog_code_bad : R.string.tog_code_own)); code.requestFocus(); return; }
            String n = name.getText().toString().trim();
            Together.friend(this, c, n.isEmpty() ? c : n);
            d.dismiss();
            show(TOGETHER);
        });
    }

    private void askForget(String code, String name) {
        ask(new AlertDialog.Builder(this).setTitle(name).setMessage(getString(R.string.tog_forget_sure, code)).setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.tog_forget, (d, i) -> { Together.friend(this, code, null); show(TOGETHER); }));
    }

    private void shareCode() {
        Intent i = new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, getString(R.string.tog_share, Together.code(this)));
        startActivity(Intent.createChooser(i, getString(R.string.tog_code)));
    }

    // ---- the Steam account ---------------------------------------------------------------------------------------------

    private volatile int asking;                                // which of the sign-ins is the one on the screen; 0, none
    private static int asked;
    private void stopAsking() { if (asking != 0) { asking = 0; new Thread(() -> { try { SteamAccount.forget(); } catch (UnsatisfiedLinkError e) { /* then there is nothing to forget */ } }).start(); } }

    private LinearLayout steamPage() {
        LinearLayout p = subPage(R.string.row_steam);
        if (SteamAccount.in(this)) {
            int last = SteamAccount.last(this), n = SteamAccount.waiting(this);
            p.addView(row(SteamAccount.name(this), getString(last == SteamAccount.SIGN_IN_AGAIN ? R.string.steam_again : last == SteamAccount.NOT_OWNED ? R.string.steam_not_owned : R.string.steam_on), null, null));
            if (n > 0) p.addView(note(getResources().getQuantityString(R.plurals.steam_waiting, n, n)));
            p.addView(note(getString(R.string.steam_rules)));
            p.addView(toggle(getString(R.string.saves_row), getString(R.string.saves_help), SteamCloud.on(this), true, on -> {
                prefs().edit().putBoolean(SteamCloud.PREF, on).commit();             // the game's process reads them from disk
                stopSaves();
                if (on) checkNow(); else say("", false);
            }));
            p.addView(note(getString(R.string.saves_note)));
            p.addView(buttons(button(R.string.steam_out, v -> work(x -> {
                boolean told = SteamAccount.leave(getApplicationContext());
                return new Files.Result(told, getString(told ? R.string.steam_out_done : R.string.steam_out_half));
            }))));
            return p;
        }
        p.addView(note(getString(R.string.steam_what)));
        p.addView(note(getString(R.string.steam_without)));
        p.addView(note(getString(R.string.steam_safe)));
        p.addView(buttons(button(R.string.steam_enter, v -> askSteam(p))));
        return p;
    }

    private void checkNow() {
        withGameClosed(() -> {
            say(getString(R.string.saves_wait), false);
            checkSaves(new java.util.HashMap<>(), x -> say(told(x), x.how != SteamCloud.OK || x.what.broken + x.what.newer > 0));
        });
    }

    private void askSteam(LinearLayout p) {
        final int me = asking = ++asked;
        p.removeViews(1, p.getChildCount() - 1);
        ImageView code = new ImageView(this);
        code.setContentDescription(getString(R.string.steam_scan));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(190), dp(190));
        lp.gravity = Gravity.CENTER_HORIZONTAL;
        lp.setMargins(0, dp(6), 0, dp(6));
        p.addView(code, lp);
        TextView words = note(getString(R.string.steam_asking));
        p.addView(words);
        TextView here = button(R.string.steam_same, null);
        View same = buttons(here);
        same.setVisibility(View.GONE);
        p.addView(same);
        new Thread(() -> {
            try {
                GameCode.load(Launcher.this);
                String url = SteamAccount.begin(SteamAccount.device());
                int misses = 0;
                String fail = getString(R.string.steam_no_net);
                while (url != null && asking == me) {
                    if (!url.startsWith("https://s.team/")) { url = null; break; }         // only Steam's own
                    byte[] s = SteamAccount.squares(url);
                    final String now = url;
                    ui.post(() -> {
                        if (asking != me || s == null) return;
                        code.setImageDrawable(new Squares(s));
                        words.setText(R.string.steam_scan);
                        same.setVisibility(View.VISIBLE);
                        here.setOnClickListener(v -> { try { startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(now))); } catch (android.content.ActivityNotFoundException e) { say(getString(R.string.steam_no_app), true); } });
                    });
                    String next = null;
                    while (next == null && asking == me) {
                        Thread.sleep(5000);
                        if (asking != me) return;
                        String[] r = SteamAccount.poll();
                        if (r[0].equals("in")) {
                            int how = SteamAccount.welcome(getApplicationContext(), r[1], r[2], r[3]);
                            String what = getString(how == SteamAccount.KEPT ? R.string.steam_done : how == SteamAccount.NOT_KEPT ? R.string.steam_cannot_keep : R.string.steam_no_game)
                                    + (how == SteamAccount.WITHOUT_GAME_UNTOLD ? " " + getString(R.string.steam_out_half) : "");
                            ui.post(() -> { if (isDestroyed()) return; asking = 0; show(STEAM); say(what, how != SteamAccount.KEPT); });
                            return;
                        }
                        if (r[0].equals("code")) next = r[1];
                        else if (r[0].equals("over")) next = SteamAccount.begin(SteamAccount.device());
                        misses = r[0].equals("none") ? misses + 1 : 0;
                        if (misses > 6 || (r[0].equals("over") && next == null)) break;
                    }
                    url = next;
                }
                if (asking == me) ui.post(() -> { if (!isDestroyed() && asking == me) { show(STEAM); say(fail, true); } });
            } catch (InterruptedException e) { /* over */
            } catch (UnsatisfiedLinkError e) {
                android.util.Log.w("IsaacDuo", "steam: " + e.getMessage());
                ui.post(() -> { if (!isDestroyed() && asking == me) { show(STEAM); say(getString(R.string.steam_no_net), true); } });
            }
        }, "steam-sign-in").start();
    }

    /** A QR code: dark on light with its margin, whatever the menu's colours are, or cameras do not see it. */
    private static final class Squares extends Drawable {
        private final byte[] m;
        private final int n;
        private final Paint ink = new Paint();
        Squares(byte[] m) { this.m = m; n = (int) Math.round(Math.sqrt(m.length)); }
        @Override public void draw(Canvas c) {
            Rect b = getBounds();
            int s = Math.max(1, Math.min(b.width(), b.height()) / (n + 8)), x = b.left + (b.width() - s * n) / 2, y = b.top + (b.height() - s * n) / 2;
            ink.setColor(0xFFFFFFFF);
            c.drawRect(x - 4 * s, y - 4 * s, x + (n + 4) * s, y + (n + 4) * s, ink);
            ink.setColor(0xFF000000);
            for (int i = 0; i < m.length; i++) if (m[i] != 0) c.drawRect(x + i % n * s, y + i / n * s, x + (i % n + 1) * s, y + (i / n + 1) * s, ink);
        }
        @Override public void setAlpha(int a) { }
        @Override public void setColorFilter(ColorFilter f) { }
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }

    private LinearLayout modsPage() {
        LinearLayout p = subPage(R.string.row_mods);
        List<Files.Mod> mods = Files.mods(this);
        TextView achievements = note("");
        Runnable tell = () -> {
            boolean foreign = false;
            for (Files.Mod m : mods) foreign |= m.on && !m.trusted;
            achievements.setText(foreign ? R.string.mods_ach_no : R.string.mods_ach_ok);
            achievements.setTextColor(foreign ? ALERT : DUST);
        };
        if (mods.isEmpty()) p.addView(note(getString(R.string.mods_none)));
        for (Files.Mod m : mods) {
            int more = m.ours ? 0 : ModZip.needsMore(m.dir);
            p.addView(toggle(m.name, getString(m.ours ? R.string.mods_ours : more == 2 ? R.string.mods_windows : more == 1 ? R.string.lib_windows : R.string.mods_own), m.on, true, on -> {
                try { Files.turn(m, on); } catch (IOException e) { say(getString(R.string.imp_failed, m.name), true); }
                tell.run();
            }));
        }
        if (!mods.isEmpty()) { tell.run(); p.addView(achievements); p.addView(note(getString(R.string.mods_run))); }
        List<Files.Mod> own = new java.util.ArrayList<>();
        for (Files.Mod m : mods) if (!m.ours) own.add(m);
        boolean eid = false, bars = false;
        for (Files.Mod m : mods) { eid |= m.dir.getName().equalsIgnoreCase(BundledMods.EID); bars |= m.dir.getName().equalsIgnoreCase(BundledMods.BARS); }
        if (!bars && Files.installed(this))
            p.addView(row(getString(R.string.mods_bars), getString(R.string.mods_bars_help), arrow(0), v -> work(x -> Files.downloadBars(this, x))));
        if (!eid) p.addView(note(getString(R.string.mods_eid)));
        if (Files.installed(this)) {
            p.addView(tag(row(getString(R.string.lib_title), getString(R.string.lib_help), arrow(0), v -> show(LIBRARY)), LIBRARY), 1);
            p.addView(buttons(button(R.string.btn_add_mod, v -> pickFolder(PICK_MOD)), button(R.string.btn_add_zip, v -> { if (!busy) pick(new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"), PICK_MOD_ZIP); })));
        }
        if (!own.isEmpty()) p.addView(row(getString(R.string.mods_remove), getString(R.string.mods_remove_help), arrow(0), v -> askRemove(own)));
        return p;
    }

    private void askRemove(List<Files.Mod> own) {
        if (busy) return;
        String[] names = new String[own.size()];
        for (int i = 0; i < names.length; i++) names[i] = own.get(i).name;
        ask(new AlertDialog.Builder(this).setTitle(R.string.mods_remove).setNegativeButton(R.string.cancel, null).setItems(names, (d, i) ->
                ask(new AlertDialog.Builder(this).setTitle(names[i]).setMessage(R.string.mods_remove_sure).setNegativeButton(R.string.cancel, null)
                        .setPositiveButton(R.string.mods_remove_yes, (e, w) -> withGameClosed(R.string.close_game_mod, () -> work(q -> Files.remove(this, own.get(i))))))));
    }

    private static List<ModLibrary.Item> shelf;                // as it came the last time, while the menu lives
    private static long shelfAt;
    private final java.util.concurrent.ExecutorService web = java.util.concurrent.Executors.newFixedThreadPool(3);

    /** What there is on GameBanana for this game, each with its picture and its author. */
    private LinearLayout libraryPage() {
        LinearLayout p = subPage(R.string.lib_title);
        p.addView(note(getString(R.string.lib_from)));
        LinearLayout in = column();
        p.addView(in);
        if (shelf != null && System.currentTimeMillis() - shelfAt < 15 * 60000L) { fill(in, shelf); return p; }
        in.addView(note(getString(R.string.lib_loading)));
        web.execute(() -> {
            List<ModLibrary.Item> l = null;
            try { l = ModLibrary.list(); } catch (IOException | org.json.JSONException | RuntimeException e) { android.util.Log.w("IsaacDuo", "library: " + e); }
            final List<ModLibrary.Item> got = l;
            ui.post(() -> {
                if (isDestroyed() || in.getParent() != p) return;
                in.removeAllViews();
                if (got != null) { shelf = got; shelfAt = System.currentTimeMillis(); }
                if (got == null) { in.addView(note(getString(R.string.mod_no_net))); in.addView(buttons(button(R.string.lib_again, v -> show(LIBRARY)))); }
                else if (got.isEmpty()) in.addView(note(getString(R.string.lib_empty)));
                else fill(in, got);
            });
        });
        return p;
    }

    private void fill(LinearLayout in, List<ModLibrary.Item> items) {
        java.util.Set<String> have = new java.util.HashSet<>();
        for (Files.Mod m : Files.mods(this)) have.add(m.dir.getName().replaceFirst("^.*_", ""));
        for (ModLibrary.Item x : items) {
            boolean mine = have.contains("gb" + x.id);
            LinearLayout r = row(x.name, x.author.isEmpty() ? null : getString(R.string.lib_by, x.author), mine ? value(getString(R.string.lib_have)) : arrow(0), v -> askMod(x, mine));
            ImageView pic = new ImageView(this);
            pic.setScaleType(ImageView.ScaleType.CENTER_CROP);
            pic.setBackground(shape(KEY, 0, 0));
            pic.setClipToOutline(true);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(64), dp(48));
            lp.rightMargin = dp(14);
            r.addView(pic, 0, lp);
            in.addView(r);
            web.execute(() -> { android.graphics.Bitmap b = isDestroyed() ? null : ModLibrary.picture(x); if (b != null) ui.post(() -> pic.setImageBitmap(b)); });
        }
    }

    private void askMod(ModLibrary.Item x, boolean mine) {
        if (busy || looking) return;
        looking = true;
        say(getString(R.string.lib_loading), false);
        web.execute(() -> {
            ModLibrary.Offer o = null;
            try { o = ModLibrary.offer(x); } catch (IOException | org.json.JSONException | RuntimeException e) { android.util.Log.w("IsaacDuo", "library: " + e); }
            final ModLibrary.Offer got = o;
            ui.post(() -> {
                looking = false;
                if (isDestroyed() || page != LIBRARY) return;
                say(got == null ? getString(R.string.mod_no_net) : "", got == null);
                if (got == null) return;
                String what = (got.text.isEmpty() ? "" : got.text + "\n\n") + (got.file != null ? getString(R.string.lib_what, x.author, big(got.size)) : getString(got.otherKind ? R.string.lib_other_kind : R.string.lib_none)) + (got.windows ? "\n\n" + getString(R.string.lib_windows) : "");
                AlertDialog.Builder b = new AlertDialog.Builder(this).setTitle(x.name).setMessage(what)
                        .setNegativeButton(R.string.cancel, null)
                        .setNeutralButton(R.string.lib_page, (d, w) -> { try { startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(x.page))); } catch (android.content.ActivityNotFoundException e) { say(x.page, false); } });
                if (got.file != null) b.setPositiveButton(mine ? R.string.lib_update : R.string.lib_install, (d, w) -> withGameClosed(R.string.close_game_mod, () -> work(q -> Files.fromLibrary(this, x, got, q))));
                ask(b);
            });
        });
    }
    private boolean looking;

    private LinearLayout picturePage() {
        LinearLayout p = subPage(R.string.hdr_picture);
        p.addView(choice(R.string.pic_pixels, new int[] { R.string.pic_soft, R.string.pic_sharp }, new int[] { R.string.pic_soft_help, R.string.pic_sharp_help },
                prefs().getBoolean(PREF_SHARP, false) ? 1 : 0, i -> keep(PREF_SHARP, i == 1)));
        if (oddShape()) {
            p.addView(line());
            p.addView(toggle(getString(R.string.pic_fill), getString(R.string.pic_fill_help), prefs().getBoolean(PREF_FILL, false), true, x -> keep(PREF_FILL, x)));
        }
        return p;
    }

    private LinearLayout controlsPage() {
        LinearLayout p = subPage(R.string.row_controls);
        if (!MenuPad.fixed()) {                 // Duo Lite: A stays confirm, B stays back; the setting would swap them
            p.addView(acceptRow());
            p.addView(line());
        }
        p.addView(choice(R.string.hdr_touch, new int[] { R.string.touch_auto, R.string.touch_always, R.string.touch_never },
                new int[] { R.string.touch_auto_help, R.string.touch_always_help, R.string.touch_never_help },
                prefs().getInt(PREF_TOUCH, TOUCH_AUTO), i -> prefs().edit().putInt(PREF_TOUCH, i).apply()));
        p.addView(line());
        p.addView(row(getString(R.string.touch_place), getString(R.string.touch_place_help), arrow(0), v -> startActivity(new Intent(this, TouchEditor.class))));
        p.addView(line());
        p.addView(toggle(getString(R.string.touch_follow), getString(R.string.touch_follow_help), !prefs().getBoolean(TouchLayout.PREF_FIXED, false), true, x -> keep(TouchLayout.PREF_FIXED, !x)));
        p.addView(line());
        p.addView(toggle(getString(R.string.touch_buzz), getString(R.string.touch_buzz_help), prefs().getBoolean(TouchLayout.PREF_BUZZ, true), true, x -> keep(TouchLayout.PREF_BUZZ, x)));
        return p;
    }

    private LinearLayout savesPage() {
        LinearLayout p = subPage(R.string.hdr_saves);
        if (Files.installed(this)) {
            p.addView(note(Files.describe(this, 1) + "\n" + Files.describe(this, 2) + "\n" + Files.describe(this, 3)));
            p.addView(buttons(button(R.string.btn_import_save, v -> pickFile()), button(R.string.btn_export_save, v -> askExport())));
            p.addView(row(getString(R.string.btn_restore_run), getString(R.string.restore_help), arrow(0), v -> askRestore()));
            p.addView(line());
            p.addView(door(COPIES, R.string.copies_title, getString(R.string.copies_help)));
            p.addView(line());
        }
        p.addView(toggle(getString(R.string.save_leave), getString(R.string.save_leave_help), prefs().getBoolean(PREF_SAVE_LEAVE, true), true, x -> keep(PREF_SAVE_LEAVE, x)));
        p.addView(line());
        p.addView(door(WHERE, R.string.where_title, getString(R.string.where_help)));
        return p;
    }

    private LinearLayout wherePage() {
        LinearLayout p = subPage(R.string.where_title);
        p.addView(told(getString(R.string.save_help)));
        return p;
    }

    private LinearLayout appPage() {
        LinearLayout p = subPage(R.string.row_app);
        p.addView(languageRow(getString(R.string.lang_what)));
        p.addView(line());
        p.addView(toggle(getString(R.string.row_direct), getString(R.string.row_direct_help), prefs().getBoolean(PREF_SKIP, false), true, x -> keep(PREF_SKIP, x)));
        p.addView(heading(R.string.hdr_files));
        if (Files.installed(this)) {
            StringBuilder l = new StringBuilder();
            for (String c : GameLanguage.available(this)) l.append(l.length() > 0 ? ", " : "").append(GameLanguage.name(c));
            p.addView(note(getString(R.string.files_ok, big(Files.size(new File(Files.root(this), "guest"))))
                    + "\n" + getString(R.string.files_langs, l)));
        } else p.addView(note(getString(R.string.no_data)));
        p.addView(buttons(button(R.string.btn_import, v -> pickFolder(PICK_GAME))));
        p.addView(told(getString(R.string.files_help)));
        return p;
    }

    private LinearLayout helpPage() {
        LinearLayout p = subPage(R.string.row_help);
        p.addView(heading(R.string.hdr_problem));
        p.addView(buttons(button(R.string.btn_copy_log, v -> copyLog()), button(R.string.btn_export_log, v -> askLog())));
        p.addView(heading(R.string.hdr_about));
        p.addView(note(getString(Origin.ours(this) ? R.string.origin_ours : R.string.origin_other)));
        p.addView(told(getString(R.string.about, version())));
        p.addView(door(LICENSES, R.string.licenses_title, getString(R.string.licenses_help)));
        return p;
    }

    /** What others wrote and is in the app, each with its license (assets/licenses.txt, made by android/licenses.py). */
    private LinearLayout licensesPage() {
        LinearLayout p = subPage(R.string.licenses_title);
        p.addView(note(getString(R.string.licenses_note)));
        StringBuilder all = new StringBuilder();
        try (java.io.Reader r = new java.io.InputStreamReader(getAssets().open("licenses.txt"), java.nio.charset.StandardCharsets.UTF_8)) {
            char[] b = new char[8192];
            for (int n; (n = r.read(b)) > 0; ) all.append(b, 0, n);
        } catch (java.io.IOException e) { return p; }
        for (String one : all.toString().split("\f")) {
            String[] part = one.split("\n", 3);
            if (part.length < 3) continue;
            TextView[] words = { null };                          // only made if somebody wants to read it
            LinearLayout box = column();
            box.addView(row(part[0], part[1], null, v -> {
                if (words[0] == null) { words[0] = note(part[2]); words[0].setTextIsSelectable(true); box.addView(words[0]); }
                else words[0].setVisibility(words[0].getVisibility() == View.VISIBLE ? View.GONE : View.VISIBLE);
            }));
            p.addView(box);
        }
        return p;
    }

    /** The copies of the progress of each save. */
    private LinearLayout copiesPage() {
        LinearLayout p = subPage(R.string.copies_title), in = column();
        p.addView(note(getString(R.string.copies_note)));
        p.addView(in);
        web.execute(() -> {
            List<List<Progress.Copy>> l = new ArrayList<>();
            for (int s = 1; s <= 3; s++) l.add(Progress.all(this, s));
            ui.post(() -> {
                if (isDestroyed() || in.getParent() != p) return;
                boolean none = true;
                for (int s = 1; s <= 3; s++) {
                    if (l.get(s - 1).isEmpty()) continue;
                    none = false;
                    in.addView(heading(getString(R.string.copies_slot, s)));
                    for (Progress.Copy c : l.get(s - 1)) {
                        LinearLayout r = row(when(c), what(c), arrow(0), v -> askCopy(c));
                        if (c.secrets < 0) { r.setOnClickListener(null); r.setClickable(false); r.setFocusable(false); r.setAlpha(0.5f); }
                        in.addView(r);
                    }
                }
                if (none) in.addView(note(getString(R.string.copies_none)));
            });
        });
        return p;
    }

    private String when(Progress.Copy c) { return when(c.when); }
    private String when(long t) {
        Locale l = getResources().getConfiguration().getLocales().get(0);       // the app's: DateUtils takes the device's
        return new SimpleDateFormat(android.text.format.DateFormat.getBestDateTimePattern(l, android.text.format.DateFormat.is24HourFormat(this) ? "EEEdMMMHmm" : "EEEdMMMhmm"), l).format(new Date(t));
    }

    private String what(Progress.Copy c) { return c.secrets < 0 ? getString(R.string.copy_bad) : getString(R.string.copy_what, c.secrets, c.deaths); }

    private void askCopy(Progress.Copy c) {
        ask(new AlertDialog.Builder(this).setTitle(getString(R.string.copy_ask, c.slot, when(c))).setMessage(what(c) + "\n\n" + getString(R.string.copy_ask_more))
                .setNegativeButton(R.string.cancel, null).setPositiveButton(R.string.copy_yes, (d, w) -> withGameClosed(() -> done(Progress.restore(this, c)))));
    }

    private List<Integer> gameOpen() {
        List<Integer> open = new ArrayList<>();
        List<android.app.ActivityManager.RunningAppProcessInfo> l = getSystemService(android.app.ActivityManager.class).getRunningAppProcesses();
        if (l != null) for (android.app.ActivityManager.RunningAppProcessInfo q : l) if (q.processName.endsWith(":game")) open.add(q.pid);
        return open;
    }

    /** The game keeps its progress in memory and would write it over whatever is put in its place. */
    private void withGameClosed(Runnable then) { withGameClosed(R.string.close_game_more, then); }

    /** And it reads a mod's files when it needs them, so they cannot go while it is open. */
    private void withGameClosed(int why, Runnable then) {
        List<Integer> open = gameOpen();
        if (open.isEmpty()) { then.run(); return; }
        ask(new AlertDialog.Builder(this).setTitle(R.string.close_game).setMessage(why).setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.close_game_yes, (d, w) -> {
                    for (int pid : open) android.os.Process.killProcess(pid);
                    ui.postDelayed(then, 400);
                }));
    }

    private String version() {
        try { return getPackageManager().getPackageInfo(getPackageName(), 0).versionName; }
        catch (PackageManager.NameNotFoundException e) { return "?"; }
    }

    // ---- files, saves and the log ------------------------------------------------------------------------------

    private interface Work { Files.Result run(Files.Progress p); }

    /** The app from the start, in a new process: with another version of the game, it needs another library. */
    private void again() {
        startActivity(Intent.makeRestartActivityTask(getComponentName()));
        Runtime.getRuntime().exit(0);
    }

    private void work(Work w) {
        if (busy) return;
        busy = true;
        refresh();
        say("", false);
        bar.setProgress(0);
        bar.setVisibility(View.VISIBLE);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        new Thread(() -> {
            long[] last = { 0 };
            Files.Result r = w.run((file, pct) -> {
                long now = System.currentTimeMillis();
                if (now - last[0] < 150) return;
                last[0] = now;
                ui.post(() -> { bar.setProgress(pct); say(file == null ? getString(R.string.preparing, pct) : getString(R.string.imp_copying, file, pct), false); });
            });
            ui.post(() -> {
                busy = false;
                bar.setVisibility(View.GONE);
                getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
                if (isDestroyed()) return;
                if (GameCode.stale(this)) { again(); return; }
                refresh();
                show(page);
                say(r.message, !r.ok);
                if (r.ok && page == MAIN && play.isEnabled()) play.requestFocus();
            });
        }, "files").start();
    }

    private void pick(Intent i, int what) {
        try { startActivityForResult(i, what); }
        catch (android.content.ActivityNotFoundException e) { say(getString(R.string.imp_failed, "Android"), true); }
    }

    private void pickFolder(int what) { if (!busy) pick(new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE), what); }

    private void pickFile() {
        pick(new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"), PICK_SAVE_IN);
    }

    private interface Slot { void picked(int slot); }

    private void askSlot(String title, String[] items, Slot then) {
        ask(new AlertDialog.Builder(this).setTitle(title).setItems(items, (d, i) -> then.picked(i + 1)).setNegativeButton(R.string.cancel, null));
    }

    private String[] slots() { return new String[] { Files.describe(this, 1), Files.describe(this, 2), Files.describe(this, 3) }; }

    private void askExport() {
        askSlot(getString(R.string.dlg_export), slots(), s -> {
            if (!Files.save(this, s).isFile()) { say(getString(R.string.save_none, s), true); return; }
            exportSlot = s;
            pick(new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("application/octet-stream")
                    .putExtra(Intent.EXTRA_TITLE, "rep+persistentgamedata" + s + ".dat"), PICK_SAVE_OUT);
        });
    }

    private void askRestore() {
        List<Integer> there = new ArrayList<>();
        List<File> runs = new ArrayList<>();
        List<String> names = new ArrayList<>();
        for (int s = 1; s <= 3; s++) for (File f : Files.earlierRuns(this, s)) { there.add(s); runs.add(f); names.add(getString(R.string.run_from, s, Files.when(this, f))); }
        if (there.isEmpty()) { say(getString(R.string.run_none), false); return; }
        askSlot(getString(R.string.dlg_restore), names.toArray(new String[0]), i -> ask(new AlertDialog.Builder(this).setTitle(names.get(i - 1)).setMessage(R.string.run_ask_more)
                .setNegativeButton(R.string.cancel, null).setPositiveButton(R.string.copy_yes, (d, w) -> withGameClosed(() -> done(Files.restoreRun(this, there.get(i - 1), runs.get(i - 1)))))));
    }

    private void done(Files.Result r) {
        show(page);
        say(r.message, !r.ok);
    }

    private void copyLog() {
        ClipboardManager cm = getSystemService(ClipboardManager.class);
        String t = Files.log(this, version(), 150);
        cm.setPrimaryClip(ClipData.newPlainText("TboiDroid Duo", t.substring(Math.max(0, t.length() - 60_000))));
        say(getString(R.string.log_copied), false);
    }

    private void askLog() {
        pick(new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("text/plain").putExtra(Intent.EXTRA_TITLE,
                "tboidroid-duo-" + new SimpleDateFormat("yyyyMMdd-HHmm", Locale.ROOT).format(new Date()) + ".txt"), PICK_LOG);
    }

    private void writeLog(Uri to) {
        try (OutputStream o = getContentResolver().openOutputStream(to)) {
            byte[] b = Files.log(this, version(), 5000).getBytes(StandardCharsets.UTF_8);
            o.write(b);
            say(getString(R.string.log_done, (b.length + 1023) / 1024), false);
        } catch (IOException | RuntimeException e) { say(getString(R.string.log_failed, String.valueOf(e.getMessage())), true); }
    }

    @Override protected void onActivityResult(int what, int result, Intent data) {
        super.onActivityResult(what, result, data);
        if (result != RESULT_OK || data == null || data.getData() == null || play == null) return;
        Uri u = data.getData();
        switch (what) {
            case PICK_GAME: work(p -> {
                Files.Result r = Files.importGame(this, u, p);
                if (r.ok) BundledMods.setUp(getAssets(), Files.root(this));
                return r;
            }); break;
            case PICK_MOD: withGameClosed(R.string.close_game_mod, () -> work(p -> Files.addMods(this, u, p))); break;
            case PICK_MOD_ZIP: withGameClosed(R.string.close_game_mod, () -> work(p -> Files.addZip(this, u, p))); break;
            case PICK_SAVE_IN: {
                String name = Files.name(getContentResolver(), u);
                String[] s = slots();
                int guess = Files.guessSlot(name);
                s[guess - 1] += "  \u2190";
                askSlot(getString(R.string.dlg_import, name), s, i -> withGameClosed(() -> done(Files.importSave(this, u, i))));
                break;
            }
            case PICK_SAVE_OUT: done(Files.exportSave(this, exportSlot, u)); break;
            case PICK_LOG: writeLog(u); break;
            default: break;
        }
    }

    /** The long-press "Options", for when the icon opens the game straight away. Published here, not in a resource: a
     *  static shortcut has to name the app's id, and it is not the one in the manifest (it is renamed when packaging). */
    private void publishShortcut() {
        try {
            ShortcutManager sm = getSystemService(ShortcutManager.class);
            sm.setDynamicShortcuts(Collections.singletonList(new ShortcutInfo.Builder(this, "options")
                    .setShortLabel(getString(R.string.shortcut_options)).setLongLabel(getString(R.string.shortcut_options_long))
                    .setIcon(Icon.createWithResource(this, R.mipmap.ic_launcher))
                    .setIntent(menuIntent(this)).build()));
        } catch (RuntimeException ignored) { }      // a home screen without shortcuts, or too many at once: nothing is lost
    }

    // ---- pieces ------------------------------------------------------------------------------------------------

    private interface Flip { void set(boolean on); }
    private interface Pick { void set(int i); }

    private LinearLayout column() {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }

    /** A page with its name on top; the name goes back. */
    private LinearLayout subPage(int title) {
        LinearLayout p = column(), back = new LinearLayout(this);
        p.setPadding(0, dp(6), 0, dp(18));
        back.setGravity(Gravity.CENTER_VERTICAL);
        back.setPadding(dp(8), 0, dp(14), 0);
        back.setBackground(rowStates());
        back.setFocusable(true);
        back.setContentDescription(getString(R.string.back_from, getString(title)));
        back.setOnClickListener(v -> show(above(page)));
        back.addView(arrow(180));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.leftMargin = dp(8);
        back.addView(text(getString(title), 23, bold, CHALK), lp);
        p.addView(back, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(54)));
        return p;
    }

    private LinearLayout row(String title, String help, View control, View.OnClickListener click) {
        LinearLayout r = new LinearLayout(this), words = column();
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setMinimumHeight(dp(56));
        r.setPadding(dp(14), dp(8), dp(12), dp(8));
        words.addView(text(title, 17.5f, bold, CHALK));
        if (help != null) words.addView(text(help, 13.5f, plain, DUST));
        boolean under = control instanceof LinearLayout && getResources().getConfiguration().fontScale > 1.4f;     // side by side, the title was cut in the middle of a word
        if (under) r.setOrientation(LinearLayout.VERTICAL);
        r.addView(words, new LinearLayout.LayoutParams(under ? ViewGroup.LayoutParams.MATCH_PARENT : 0, ViewGroup.LayoutParams.WRAP_CONTENT, under ? 0 : 1));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        if (under) lp.topMargin = dp(2); else lp.leftMargin = dp(18);
        if (control != null) r.addView(control, lp);
        if (click != null) {
            r.setBackground(rowStates());
            r.setFocusable(true);
            r.setOnClickListener(click);
        }
        return r;
    }

    private View toggle(String title, String help, boolean on, boolean enabled, Flip then, Object tag) { View v = toggle(title, help, on, enabled, then); v.setTag(tag); return v; }
    private View toggle(String title, String help, boolean on, boolean enabled, Flip then) {
        Switch s = new Switch(this);
        int[][] st = { { android.R.attr.state_checked }, { } };
        s.setThumbTintList(new ColorStateList(st, new int[] { LIGHT, DUST }));
        s.setTrackTintList(new ColorStateList(st, new int[] { SHELL, KEY_LIT }));
        s.setChecked(on);
        s.setClickable(false);
        s.setFocusable(false);
        if (!enabled) { s.setEnabled(false); s.setAlpha(0.4f); }
        return row(title, help, s, !enabled ? null : v -> { s.toggle(); then.set(s.isChecked()); });
    }

    /** Which button accepts in the menus, by its place: the pads do not agree on the letters. Each press changes it, there and then. */
    private View acceptRow() {
        TextView where = text("", 17, bold, LIGHT);
        Diamond four = new Diamond(this);
        LinearLayout side = new LinearLayout(this);
        side.setGravity(Gravity.CENTER_VERTICAL);
        side.addView(where);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(38), dp(38));
        lp.leftMargin = dp(12);
        side.addView(four, lp);
        LinearLayout r = row(getString(R.string.pad_accept), " ", side, null);
        TextView help = (TextView) ((ViewGroup) r.getChildAt(0)).getChildAt(1);
        Runnable say = () -> {
            boolean right = MenuPad.shown() == PadButtons.RIGHT;
            String a = MenuPad.aOnRight() ? " (A)" : "", b = MenuPad.aOnRight() ? " (B)" : "";            // the letters only where they are known
            where.setText(getString(right ? R.string.pad_right : R.string.pad_bottom) + (right ? a : b));
            help.setText(getString(right ? R.string.pad_right_help : R.string.pad_bottom_help, right ? b : a));
            four.right = right;
            four.invalidate();
        };
        say.run();
        r.setBackground(rowStates());
        r.setFocusable(true);
        r.setOnClickListener(v -> { MenuPad.choose(this, MenuPad.shown() == PadButtons.RIGHT ? PadButtons.BOTTOM : PadButtons.RIGHT); say.run(); });
        return r;
    }

    /** The four buttons of a pad, with the one that accepts lit. */
    private static final class Diamond extends View {
        private final android.graphics.Paint ink = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        boolean right;
        Diamond(Context c) { super(c); }
        @Override protected void onDraw(android.graphics.Canvas c) {
            float m = getWidth() / 2f, far = getWidth() * .32f, r = getWidth() * .15f;
            for (int i = 0; i < 4; i++) {                       // right, bottom, left, top
                boolean lit = i == (right ? 0 : 1);
                ink.setColor(lit ? LIGHT : KEY_LIT);
                c.drawCircle(m + (i == 0 ? far : i == 2 ? -far : 0), m + (i == 1 ? far : i == 3 ? -far : 0), lit ? r * 1.15f : r, ink);
            }
        }
    }

    private RadioButton dot(boolean on) {
        RadioButton d = new RadioButton(this);
        d.setButtonTintList(new ColorStateList(new int[][] { { android.R.attr.state_checked }, { } }, new int[] { LIGHT, DUST }));
        d.setClickable(false);
        d.setFocusable(false);
        d.setChecked(on);
        return d;
    }

    /** One of two or three: its name, what the one that is on does, and a key for each. */
    private View choice(int title, int[] names, int[] helps, int now, Pick then) {
        LinearLayout box = column();
        box.setPadding(0, dp(8), 0, dp(2));
        TextView name = text(getString(title), 17.5f, bold, CHALK), help = text("", 13.5f, plain, DUST);
        name.setPadding(dp(14), 0, dp(14), 0);
        help.setPadding(dp(14), 0, dp(14), 0);
        help.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        box.addView(name);
        box.addView(help);
        TextView[] keys = new TextView[names.length];
        int[] at = { now };
        Runnable paint = () -> {
            help.setText(helps[at[0]]);
            for (int k = 0; k < keys.length; k++) {
                boolean on = k == at[0];
                keys[k].setSelected(on);
                keys[k].setTextColor(on ? INK : CHALK);
                keys[k].setBackground(keyStates(on ? LIGHT : KEY, on ? DUST : KEY_LIT));
                keys[k].setPadding(dp(10), dp(6), dp(10), dp(6));
            }
        };
        for (int i = 0; i < names.length; i++) { int me = i; keys[i] = button(names[i], v -> { at[0] = me; paint.run(); then.set(me); }); }
        paint.run();
        box.addView(buttons(keys));
        return box;
    }

    /** A key that may be as light as the ring of what is chosen with a pad: the ring goes around it, apart. */
    private StateListDrawable keyStates(int fill, int down) {
        StateListDrawable s = new StateListDrawable();
        s.addState(new int[] { android.R.attr.state_pressed }, shape(down, 0, 0));
        s.addState(new int[] { android.R.attr.state_focused }, new android.graphics.drawable.LayerDrawable(new Drawable[] { shape(0, LIGHT, 2), new android.graphics.drawable.InsetDrawable(shape(fill, 0, 0), dp(4)) }));
        s.addState(new int[0], shape(fill, 0, 0));
        return s;
    }

    private View value(String s) {
        LinearLayout l = new LinearLayout(this);
        l.setGravity(Gravity.CENTER_VERTICAL);
        l.addView(text(s, 17, bold, LIGHT));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(20), dp(20));
        lp.leftMargin = dp(6);
        l.addView(arrow(0), lp);
        return l;
    }

    private ImageView arrow(int turn) {
        ImageView i = new ImageView(this);
        i.setImageResource(R.drawable.ic_flecha);
        i.setRotation(turn);
        return i;
    }

    private View line() {
        View v = new View(this);
        v.setBackgroundColor(LINE);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, dp(1.5f)));
        lp.setMargins(dp(14), dp(2), dp(14), dp(2));
        v.setLayoutParams(lp);
        return v;
    }

    private TextView heading(int s) { return heading(getString(s)); }

    private TextView heading(String s) {
        TextView t = text(s, 19, bold, LIGHT);
        t.setPadding(dp(14), dp(24), dp(14), dp(2));
        t.setAccessibilityHeading(true);
        return t;
    }

    private TextView note(String s) {
        TextView t = text(s, 13.5f, plain, DUST);
        t.setLineSpacing(0, 1.12f);
        t.setPadding(dp(14), dp(6), dp(14), dp(6));
        return t;
    }

    private TextView button(int label, View.OnClickListener click) {
        TextView t = text(getString(label), 15, bold, CHALK);
        t.setGravity(Gravity.CENTER);
        t.setMinHeight(dp(48));
        t.setPadding(dp(16), dp(6), dp(16), dp(6));
        StateListDrawable bg = new StateListDrawable();
        bg.addState(new int[] { android.R.attr.state_pressed }, shape(KEY_LIT, 0, 0));
        bg.addState(new int[] { android.R.attr.state_focused }, shape(KEY, LIGHT, 2));
        bg.addState(new int[0], shape(KEY, 0, 0));
        t.setBackground(bg);
        t.setFocusable(true);
        t.setOnClickListener(click);
        return t;
    }

    private View buttons(TextView... bs) {
        LinearLayout l = new Keys(this, dp(10));
        l.setPadding(dp(14), dp(6), dp(14), dp(6));
        for (TextView b : bs) l.addView(b);
        return l;
    }

    /** Keys side by side, all as wide; one under the other when some word would not fit (long languages, big letters). */
    private static final class Keys extends LinearLayout {
        private final int gap;
        Keys(Context c, int gap) { super(c); this.gap = gap; }
        @Override protected void onMeasure(int w, int h) {
            int n = getChildCount(), room = MeasureSpec.getSize(w) - getPaddingLeft() - getPaddingRight(), each = n == 0 ? room : (room - gap * (n - 1)) / n;
            boolean fit = true;
            for (int i = 0; i < n && n > 1; i++) {
                TextView t = (TextView) getChildAt(i);
                for (String word : t.getText().toString().split(" ")) fit &= t.getPaint().measureText(word) + t.getPaddingLeft() + t.getPaddingRight() <= each;
                fit &= t.getPaint().measureText(t.getText().toString()) + t.getPaddingLeft() + t.getPaddingRight() <= each * 1.9f;       // two lines at most
            }
            setOrientation(fit ? HORIZONTAL : VERTICAL);
            for (int i = 0; i < n; i++) {
                LayoutParams lp = fit ? new LayoutParams(0, LayoutParams.MATCH_PARENT, 1) : new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
                if (i > 0) { if (fit) lp.leftMargin = gap; else lp.topMargin = gap; }
                LayoutParams had = (LayoutParams) getChildAt(i).getLayoutParams();
                if (had == null || had.width != lp.width || had.leftMargin != lp.leftMargin || had.topMargin != lp.topMargin || had.weight != lp.weight) getChildAt(i).setLayoutParams(lp);
            }
            super.onMeasure(w, h);
        }
    }

    private TextView text(String s, float sp, Typeface tf, int color) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setTypeface(tf);
        t.setTextColor(color);
        return t;
    }

    private GradientDrawable shape(int fill, int stroke, int width) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(fill);
        g.setCornerRadius(dp(8));
        if (width > 0) g.setStroke(dp(width), stroke);
        return g;
    }

    private StateListDrawable rowStates() {
        StateListDrawable s = new StateListDrawable();
        s.addState(new int[] { android.R.attr.state_pressed }, shape(KEY, 0, 0));
        s.addState(new int[] { android.R.attr.state_focused }, shape(0x33A07C8E, LIGHT, 2));
        return s;
    }

    private LinearLayout.LayoutParams below(int top) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(top);
        return lp;
    }

    private abstract static class Drawn extends Drawable {
        final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        @Override public void setAlpha(int a) { }
        @Override public void setColorFilter(ColorFilter f) { }
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }

    /** The case: plain, with a few tears going down its margins, where there are no words. */
    private final class Shell extends Drawn {
        private final android.graphics.Path drop = new android.graphics.Path();
        @Override public void draw(Canvas c) {
            Rect b = getBounds();
            c.drawColor(CASE);
            p.setColor(DROP);
            float left = b.left + dp(18), right = b.left + b.width() * 0.42f - dp(15);
            float[][] at = { { left, 0.16f, 1f }, { left, 0.55f, 0.7f }, { left, 0.86f, 1.15f }, { right, 0.08f, 0.8f }, { right, 0.38f, 1.1f }, { right, 0.72f, 0.75f } };
            for (float[] d : at) {
                float x = d[0], y = b.top + b.height() * d[1], r = dp(6) * d[2];
                drop.reset();
                drop.moveTo(x, y - 2.4f * r);
                drop.cubicTo(x + 0.5f * r, y - 1.3f * r, x + r, y - 0.7f * r, x + r, y);
                drop.arcTo(x - r, y - r, x + r, y + r, 0, 180, false);
                drop.cubicTo(x - r, y - 0.7f * r, x - 0.5f * r, y - 1.3f * r, x, y - 2.4f * r);
                drop.close();
                c.drawPath(drop, p);
            }
        }
    }

    /** The screen the choices are on. */
    private final class Glass extends Drawn {
        @Override public void draw(Canvas c) {
            Rect b = getBounds();
            p.setShader(new LinearGradient(0, b.top, 0, b.bottom, SCREEN_TOP, SCREEN_LOW, Shader.TileMode.CLAMP));
            c.drawRect(b, p);
        }
        @Override public void getOutline(android.graphics.Outline o) { o.setRoundRect(getBounds(), dp(12)); }
    }

    /** Play is a key of the console's coral shell. */
    private final class Key extends Drawn {
        private final int color, ring;
        Key(int color, int ring) { this.color = color; this.ring = ring; }
        @Override public void draw(Canvas c) {
            Rect b = getBounds();
            float r = dp(14);
            p.setStyle(Paint.Style.FILL);
            p.setColor(SHELL_LOW);
            c.drawRoundRect(b.left, b.top, b.right, b.bottom, r, r, p);
            p.setColor(color);
            c.drawRoundRect(b.left, b.top, b.right, b.bottom - dp(4), r, r, p);
            if (ring != 0) {
                float w = dp(3);
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(w);
                p.setColor(ring);
                c.drawRoundRect(b.left + w / 2, b.top + w / 2, b.right - w / 2, b.bottom - w / 2, r, r, p);
            }
        }
    }
}
