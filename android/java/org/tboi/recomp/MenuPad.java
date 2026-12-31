/* TboiDroid Duo, Copyright (C) 2026 espi0207 <https://github.com/espi0207/tboidroid-duo>
 * SPDX-License-Identifier: GPL-3.0-only */
package org.tboi.recomp;

import android.content.Context;
import android.provider.Settings;
import android.util.Log;
import android.view.InputDevice;
import android.view.KeyEvent;

/** The pads of this device, for PadButtons: read on opening a screen, in the menu's process and in the game's. */
final class MenuPad {
    private static boolean setting, ownHere, duoLite;
    private static int choice;

    /** GammaOS Next Lite on the Retroid Pocket Duo Lite: its pad sends the printed labels and the game's own KEY CONFIG
     *  carries the Nintendo shoot positions, so menus must not swap A/B either. */
    private static boolean isDuoLite(Context c) {
        try {
            c.getPackageManager().getPackageInfo("com.gammaos.rpduolite.frameworkres.overlay", 0);
            return true;
        } catch (android.content.pm.PackageManager.NameNotFoundException e) {
            return false;
        }
    }

    /** On the Duo Lite the Accept button setting is ignored and hidden: A stays confirm, B stays back. */
    static boolean fixed() { return duoLite; }

    /* AYN handhelds (Thor, Odin) in their Nintendo-style ABXY mode (system setting temp_abxy_layout_mode = 1) send A from the
     * right button, B from the bottom, X from the top and Y from the left. Measured on an AYN Thor. */
    @SuppressWarnings("deprecation")        // MULTI_PROCESS: read again what the menu's process has written
    static void read(Context c) {
        duoLite = isDuoLite(c);
        String v = null;
        try { v = Settings.System.getString(c.getContentResolver(), "temp_abxy_layout_mode"); } catch (RuntimeException ignored) { }
        setting = !duoLite && "1".equals(v);
        ownHere = false;
        for (int id : InputDevice.getDeviceIds()) {
            InputDevice d = InputDevice.getDevice(id);
            if (d != null && PadButtons.own(d.getName()) && (d.getSources() & InputDevice.SOURCE_GAMEPAD) == InputDevice.SOURCE_GAMEPAD) ownHere = true;
        }
        choice = duoLite ? PadButtons.BY_NAME : c.getSharedPreferences(Launcher.PREFS, Context.MODE_MULTI_PROCESS).getInt(PadButtons.PREF, PadButtons.BY_NAME);
        Log.i("IsaacRecomp", "[pad] temp_abxy_layout_mode=" + v + " own=" + ownHere + " accept=" + choice + " duoLite=" + duoLite);
    }

    static void choose(Context c, int place) {
        if (duoLite) return;
        c.getSharedPreferences(Launcher.PREFS, Context.MODE_PRIVATE).edit().putInt(PadButtons.PREF, place).commit();
        choice = place;
    }

    /** The place of the button that accepts, and whether this console's own pad has its A on the right. */
    /* Duo Lite: A is on the right and always accepts; report it so the menu's status line does not say "bottom". */
    static int shown() { return duoLite ? PadButtons.RIGHT : PadButtons.shown(choice, setting); }
    static boolean aOnRight() { return setting; }

    private static boolean aOnRight(KeyEvent e) { InputDevice d = e.getDevice(); return PadButtons.aOnRight(setting, d == null ? null : d.getName(), ownHere); }

    /** What a key counts as for the game. */
    static int key(KeyEvent e, boolean playing) { return playing ? PadButtons.play(aOnRight(e), e.getKeyCode()) : PadButtons.menu(choice, aOnRight(e), e.getKeyCode()); }
    static int says(KeyEvent e) { return PadButtons.says(choice, aOnRight(e), e.getKeyCode()); }

    /** For the app's own screens: the key that Android would make of it, or null if it is as Android has it already. */
    static KeyEvent turned(KeyEvent e) {
        int code = e.getKeyCode(), k = PadButtons.app(choice, aOnRight(e), code);
        if (k == code) return null;
        return new KeyEvent(e.getDownTime(), e.getEventTime(), e.getAction(), k,
                e.getRepeatCount(), e.getMetaState(), e.getDeviceId(), e.getScanCode(), e.getFlags(), e.getSource());
    }

    private MenuPad() { }
}
