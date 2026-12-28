/* TboiDroid Duo, Copyright (C) 2026 espi0207 <https://github.com/espi0207/tboidroid-duo>
 * SPDX-License-Identifier: GPL-3.0-only */
package org.tboi.recomp;

import android.app.Activity;
import android.app.ActivityManager;
import android.app.ActivityOptions;
import android.content.Intent;
import android.os.Bundle;
import android.os.SystemClock;
import android.util.Log;
import android.view.Display;
import android.view.InputDevice;
import android.view.KeyEvent;
import android.view.MotionEvent;

import java.lang.ref.WeakReference;

/**
 * An empty black screen under the second-screen panel. The panel is a Presentation, a window and not an activity, so
 * whatever was on that display (a launcher with an animated wallpaper, say) stayed resumed and kept drawing unseen: on
 * the AYN Thor, most of a core and the heat that goes with it. With this in front of it, Android stops it.
 */
public final class PanelBack extends Activity {
    private static final String AT = "at", GAME = "game";
    private static PanelBack live;
    private boolean under;                                          // something else is in front of it
    private static WeakReference<Activity> player = new WeakReference<>(null);

    /** Opens it under the panel of `game`, on display `d`. Once up, it gives the buttons back to the game's screen. */
    static void open(Activity game, Display d) {
        player = new WeakReference<>(game);
        if (live != null && !live.under) return;
        close();
        try {
            game.startActivity(new Intent(game, PanelBack.class).putExtra(AT, SystemClock.elapsedRealtime()).putExtra(GAME, game.getTaskId())
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_NO_ANIMATION),
                    ActivityOptions.makeBasic().setLaunchDisplayId(d.getDisplayId()).toBundle());
        } catch (RuntimeException e) { Log.w("IsaacDuo", "panel back: " + e); }      // a display that takes no activities
    }

    static void close() {
        if (live != null) live.finishAndRemoveTask();
        live = null;                                                // Android takes its time to destroy it, and the game may be back before
    }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        // Android opens it again by itself if the game's process dies: then there is nothing to cover.
        if (b != null || SystemClock.elapsedRealtime() - getIntent().getLongExtra(AT, 0) > 20_000) { finishAndRemoveTask(); return; }
        if (live != null && live != this) live.finishAndRemoveTask();
        live = this;
    }

    @Override protected void onResume() {
        super.onResume();
        under = false;
        int game = getIntent().getIntExtra(GAME, -1);
        getIntent().removeExtra(GAME);
        if (live == this && game != -1) getSystemService(ActivityManager.class).moveTaskToFront(game, ActivityManager.MOVE_TASK_NO_USER_ACTION);
    }

    // Android may still leave the buttons on this display. Whatever arrives here is the game's: with nobody to take it,
    // Android would call the game hung after five seconds and close it.
    @Override public boolean dispatchKeyEvent(KeyEvent e) {
        Activity g = player.get();
        return g != null && !g.isFinishing() ? g.dispatchKeyEvent(e) : super.dispatchKeyEvent(e);
    }

    @Override public boolean dispatchGenericMotionEvent(MotionEvent e) {
        Activity g = player.get();
        return g != null && !g.isFinishing() && e.isFromSource(InputDevice.SOURCE_CLASS_JOYSTICK)
                ? g.dispatchGenericMotionEvent(e) : super.dispatchGenericMotionEvent(e);
    }

    // The lower screen went home, or to another app: the game goes on above, but the player may be on their way out.
    @Override protected void onStop() {
        super.onStop();
        under = true;
        if (live == this && !isFinishing() && getSystemService(android.os.PowerManager.class).isInteractive()) NativeBridge.saveSoon();
    }

    @Override protected void onDestroy() {
        if (live == this) live = null;
        super.onDestroy();
    }
}
