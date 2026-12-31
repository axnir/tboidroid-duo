package org.tboi.recomp;

import android.app.Activity;
import android.content.pm.ActivityInfo;
import android.os.Build;
import android.os.Bundle;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.SurfaceHolder;
import android.view.SurfaceView;
import android.view.View;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.WindowManager;
import android.widget.FrameLayout;

/**
 * Single activity hosting the recompiled Repentance+:
 *   SurfaceView -> native EGL/GLES3 window (libisaac.so)
 *   ControlsView (on top) -> on-screen sticks/buttons + gamepad/keyboard routing
 *
 * The game runs on its own thread (SurfaceHolder callback starts it once);
 * the game files are looked up by the native side in
 * ExternalFilesDir/game and FilesDir/game:
 *     game/isaac.segs.bin
 *     game/guest/resources/...
 */
public class IsaacActivity extends Activity {
    private SurfaceView surfaceView;
    private ControlsView controls;
    private TypeBox typing;
    private boolean started;
    private DuoPanel panel;
    private boolean wantPanel, over;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        try { GameCode.load(this); }
        catch (UnsatisfiedLinkError e) {
            android.util.Log.e("IsaacDuo", "game code", e);
            android.widget.Toast.makeText(this, GameLanguage.words(this).getString(R.string.code_failed), android.widget.Toast.LENGTH_LONG).show();
            finish();
            return;
        }
        setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
                | WindowManager.LayoutParams.FLAG_FULLSCREEN);

        // the whole screen, camera and all: the picture in the middle of it and not beside
        WindowManager.LayoutParams wide = getWindow().getAttributes();
        wide.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS;
        getWindow().setAttributes(wide);
        FrameLayout root = new FrameLayout(this);
        surfaceView = new SurfaceView(this);
        root.addView(surfaceView, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        controls = new ControlsView(this);
        controls.setPicture(surfaceView);
        controls.setDefaultFocusHighlightEnabled(false);      // Android's own focus frame, round the whole picture
        final android.content.SharedPreferences prefs = getSharedPreferences(Launcher.PREFS, MODE_PRIVATE);
        controls.setTouchMode(prefs.getInt(Launcher.PREF_TOUCH, Launcher.TOUCH_AUTO));
        NativeBridge.setSharp(prefs.getBoolean(Launcher.PREF_SHARP, false));
        NativeBridge.setSaveOnLeave(prefs.getBoolean(Launcher.PREF_SAVE_LEAVE, true));
        final boolean fill = prefs.getBoolean(Launcher.PREF_FILL, false);
        wantPanel = prefs.getBoolean(Launcher.PREF_PANEL, true);
        root.addView(controls, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        typing = new TypeBox(this, root, controls);
        setContentView(root);
        DuoPanel.installScript(this);   // Isaac Duo: the second screen's data source
        // WindowInsetsController needs the DecorView installed by setContentView.
        hideSystemBars();

        surfaceView.getHolder().addCallback(new SurfaceHolder.Callback() {
            @Override
            public void surfaceCreated(SurfaceHolder holder) {
                NativeBridge.setSurface(holder.getSurface());
                if (!started) {
                    started = true;
                    android.graphics.Rect all = holder.getSurfaceFrame();
                    ScreenShape.set(fill, all.width(), all.height());
                    controls.shaped();
                    final String internal = getFilesDir().getAbsolutePath();
                    java.io.File extf = getExternalFilesDir(null);
                    final String external = extf != null ? extf.getAbsolutePath() : null;
                    Thread t = new Thread(null, new Runnable() {
                        @Override
                        public void run() {
                            java.io.File game = BundledMods.gameRoot(internal, external);
                            BundledMods.setUp(getAssets(), game);
                            BundledMods.keepRuns(game);
                            BundledMods.shape(game);
                            Files.putAwayOlder(IsaacActivity.this);
                            Progress.keep(IsaacActivity.this);
                            String lang = GameLanguage.current(IsaacActivity.this);
                            android.util.Log.i("IsaacDuo", "language: " + lang);
                            NativeBridge.setLanguage(GameLanguage.id(lang));
                            Together.start(IsaacActivity.this);
                            SteamAccount.play(IsaacActivity.this);
                            int rc = NativeBridge.start(internal, external);
                            runOnUiThread(new Runnable() {
                                @Override
                                public void run() {
                                    over = true;
                                    Launcher.ending(IsaacActivity.this);
                                    finish();
                                }
                            });
                        }
                    }, "isaac-main", 64L << 20);
                    t.start();
                }
            }

            @Override
            public void surfaceChanged(SurfaceHolder holder, int format, int w, int h) {
                NativeBridge.setDrawableSize(w, h);
            }

            @Override
            public void surfaceDestroyed(SurfaceHolder holder) {
                NativeBridge.setSurface(null);
            }
        });
    }

    private void hideSystemBars() {
        if (Build.VERSION.SDK_INT >= 30) {
            getWindow().setDecorFitsSystemWindows(false);
            WindowInsetsController c = getWindow().getInsetsController();
            if (c != null) {
                c.hide(WindowInsets.Type.systemBars());
                c.setSystemBarsBehavior(
                        WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
            }
        } else {
            getWindow().getDecorView().setSystemUiVisibility(
                    View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                            | View.SYSTEM_UI_FLAG_FULLSCREEN
                            | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                            | View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                            | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                            | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
        }
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus && (typing == null || !typing.open())) hideSystemBars();
    }

    @Override
    protected void onResume() {
        super.onResume();
        MenuPad.read(this);
        NativeBridge.setPaused(0);
        away = false;
        if (typing != null) typing.resume();
        Together.awake(true);
        here = this;
        showPanel();
        getSystemService(android.hardware.display.DisplayManager.class).registerDisplayListener(plugged, null);
    }

    /** The second screen unplugged and plugged in again with the game open: the panel goes back to it. Only one that
     *  was there before: a display that turns up on its own, such as a cast of this screen, is left alone. */
    private final android.hardware.display.DisplayManager.DisplayListener plugged = new android.hardware.display.DisplayManager.DisplayListener() {
        @Override public void onDisplayAdded(int id) { if (panel != null && !panel.isShowing()) showPanel(); }
        @Override public void onDisplayRemoved(int id) { }
        @Override public void onDisplayChanged(int id) { }
    };

    /** Isaac Duo: back to the start menu, from the title page: the game ends (its saves are already on disk). */
    void openMenu() {
        over = true;
        Launcher.ending(this);
        startActivity(Launcher.menuIntent(this));
    }

    private boolean panelAway;
    // ---- Isaac Duo: the second screen (optional: without one, none of this does anything) ----

    private void showPanel() {
        if (!wantPanel) return;
        try {
            if (panel != null && panel.isShowing() && !panelAway) { PanelBack.open(this, panel.getDisplay()); return; }      // there already; what goes under it, perhaps not
            if (panel != null && panel.isShowing()) {           // back from somewhere else: the same one, as it was
                GameSound.take(this);
                panel.comeBack();
                panelAway = false;
                PanelBack.open(this, panel.getDisplay());
                return;
            }
            panelAway = false;
            android.view.Display d = DuoPanel.findSecondDisplay(this);
            if (d == null) return;
            GameSound.take(this);
            panel = new DuoPanel(this, d);
            // While it is up it shows coins, bombs and keys, so the top HUD leaves them out; back if it goes away
            // (screen unplugged, app closed): with a single screen the game's HUD is untouched.
            panel.setOnDismissListener(x -> NativeBridge.setPanelShown(false));
            panel.show();
            NativeBridge.setPanelShown(true);
            PanelBack.open(this, d);
        } catch (Throwable t) {
            android.util.Log.w("IsaacDuo", "panel: " + t);
            NativeBridge.setPanelShown(false);
            panel = null;
        }
    }

    @Override
    protected void onStop() {
        super.onStop();
        // Asleep it stays, ready for waking up; if you go somewhere else, the other display goes back to what it had.
        if (getSystemService(android.os.PowerManager.class).isInteractive()) {
            if (panel != null && panel.isShowing()) { panel.goAway(); panelAway = true; }        // a window of its own, which does not go with this one (issue #11)
            PanelBack.close();
            GameSound.leave(this);
        }
    }

    @Override
    protected void onDestroy() {
        PanelBack.close();
        GameSound.leave(this);
        if (panel != null) { try { panel.dismiss(); } catch (Throwable ignored) { } panel = null; }
        if (told != null) { try { told.dismiss(); } catch (RuntimeException ignored) { } told = null; }
        super.onDestroy();
        // The game keeps its state for as long as its process lives: the next time has to start in a new one.
        if (over) new Thread(() -> {
            android.os.SystemClock.sleep(300);
            SteamCloud.finish(5);
            android.os.Process.killProcess(android.os.Process.myPid());
        }, "the end").start();
    }

    private static IsaacActivity here;          // while it is in front
    private android.app.AlertDialog told;
    /** Something to be read before going on, over the game and with the pad too: with `page`, there is a newer version, and a
     *  button that goes to it. False in the middle of a run, where it would take the controls away, if the game is not in front, or
     *  if something is being written. */
    static boolean tell(String what, boolean page) {
        final IsaacActivity a = here;
        if (a == null || a.isFinishing() || a.controls.inRun() || a.typing != null && a.typing.open()) return false;
        if (a.told != null && a.told.isShowing()) return true;          // one is enough
        android.content.Context w = GameLanguage.words(a);
        a.controls.releaseAll();                // what is held down would stay so in the game
        android.app.AlertDialog.Builder b = new android.app.AlertDialog.Builder(new android.view.ContextThemeWrapper(a, android.R.style.Theme_DeviceDefault_NoActionBar_Fullscreen)).setMessage(what);
        if (page) b.setNegativeButton(w.getString(R.string.ver_later), null).setPositiveButton(w.getString(R.string.ver_see), (d, i) -> {
            try { a.startActivity(new android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(NewVersion.PAGE))); }
            catch (android.content.ActivityNotFoundException e) { android.widget.Toast.makeText(a, NewVersion.PAGE, android.widget.Toast.LENGTH_LONG).show(); }
        });
        else b.setPositiveButton(w.getString(R.string.ver_ok), null);
        android.graphics.Typeface bold = android.graphics.Typeface.createFromAsset(a.getAssets(), "fonts/NationalPark-Bold.ttf"), plain = android.graphics.Typeface.createFromAsset(a.getAssets(), "fonts/NationalPark-Regular.ttf");
        final android.app.AlertDialog d = a.told = Dress.on(b.show(), Launcher.look(bold, plain));
        // it comes on its own: a button that was being pressed for the game does not choose here
        final android.view.View[] all = { d.getButton(android.app.AlertDialog.BUTTON_POSITIVE), d.getButton(android.app.AlertDialog.BUTTON_NEGATIVE) };
        for (android.view.View v : all) v.setEnabled(false);
        all[0].postDelayed(() -> { for (android.view.View v : all) v.setEnabled(true); all[0].setFocusableInTouchMode(true); all[0].requestFocus(); }, 1000);     // marked for the pad even right after a touch
        return true;
    }

    private volatile boolean away;
    /** In the background, once the game has written the run (PREF_SAVE_LEAVE): from here it may never come back. */
    private void sendSaves() {
        away = true;
        final android.content.Context app = getApplicationContext();
        final boolean cloud = SteamCloud.on(this) && !over;
        if (cloud) SavesUp.start(app);
        new Thread(() -> {
            try {
                android.os.SystemClock.sleep(2500);
                if (away) BundledMods.runsBack(Files.root(app));
                if (away && cloud) new SteamCloud.Turn().go(app, true, null);
            } finally { if (cloud) SavesUp.done(app); }
        }, "steam-saves-up").start();
    }

    @Override
    protected void onPause() {
        super.onPause();
        getSystemService(android.hardware.display.DisplayManager.class).unregisterDisplayListener(plugged);
        NativeBridge.setPaused(1);
        if (typing != null) typing.pause();
        Together.awake(false);
        if (here == this) here = null;
        SteamAccount.pause(this);
        sendSaves();
        controls.releaseAll();
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        if (event.getAction() == KeyEvent.ACTION_DOWN || event.getAction() == KeyEvent.ACTION_UP) {
            if (typing != null && typing.open()) return typing.key(event) || super.dispatchKeyEvent(event);
            if (controls.handleKey(event)) return true;
        }
        return super.dispatchKeyEvent(event);
    }

    @Override
    public boolean dispatchGenericMotionEvent(MotionEvent event) {
        if (typing != null && typing.open()) return super.dispatchGenericMotionEvent(event);
        if (controls.handleMotion(event)) return true;
        return super.dispatchGenericMotionEvent(event);
    }
}
