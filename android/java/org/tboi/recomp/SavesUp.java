/* TboiDroid Duo, Copyright (C) 2026 espi0207 <https://github.com/espi0207/tboidroid-duo>
 * SPDX-License-Identifier: GPL-3.0-only */
package org.tboi.recomp;

import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.os.IBinder;
import android.os.PowerManager;
import android.util.Log;

/**
 * Nothing but being there while a save goes to Steam from the background: Android stops an app that has nothing running a few
 * seconds after it is left, and the console sleeps when its lid is closed, and either would cut the save half way (issue #13).
 */
public class SavesUp extends Service {
    /** The same in the process of the game. */
    public static final class Game extends SavesUp { }

    private static PowerManager.WakeLock awake;
    private static int going;

    private static Intent here(Context c) { return new Intent(c, android.app.Application.getProcessName().endsWith(":game") ? Game.class : SavesUp.class); }

    static synchronized void start(Context c) {
        going++;
        try {
            if (awake == null) { awake = c.getSystemService(PowerManager.class).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "tboidroidduo:saves"); awake.setReferenceCounted(false); }
            awake.acquire(45_000);
            c.startService(here(c));
        } catch (RuntimeException e) { Log.w("IsaacDuo", "saves up: " + e); }           // it goes all the same, without this
    }

    static synchronized void done(Context c) {
        if (--going > 0) return;
        c.stopService(here(c));
        if (awake != null && awake.isHeld()) awake.release();
    }

    @Override public int onStartCommand(Intent i, int flags, int id) { return START_NOT_STICKY; }
    @Override public IBinder onBind(Intent i) { return null; }
}
