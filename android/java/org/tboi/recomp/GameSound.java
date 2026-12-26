/* TboiDroid Duo, Copyright (C) 2026 espi0207 <https://github.com/espi0207/tboidroid-duo>
 * SPDX-License-Identifier: GPL-3.0-only */
package org.tboi.recomp;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.AudioFocusRequest;
import android.media.AudioManager;
import android.provider.Settings;
import android.util.Log;

/**
 * The game sounds with the volume of its own screen. AYN's consoles with two (Thor) have a volume for each, and an app with an
 * activity on the lower one, as PanelBack is, gets that one: with it at 0 the game was silent and the volume keys did nothing
 * (issue #8). They leave out the app that has the audio focus, if it asked for it from the upper screen: so it is asked for
 * before PanelBack opens, and kept for as long as it is there. Only on those consoles: on the rest nobody else's music changes.
 */
final class GameSound {
    private static final String LOWER_VOLUME = "secondary_screen_volume_level";
    private static AudioFocusRequest held;

    static void take(Context c) {
        if (held != null) return;
        try {
            if (Settings.System.getString(c.getContentResolver(), LOWER_VOLUME) == null) return;
            // "may duck": whatever is already playing goes on, a little lower
            AudioFocusRequest r = new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
                    .setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_GAME).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
                    .setOnAudioFocusChangeListener(x -> { if (x == AudioManager.AUDIOFOCUS_LOSS) held = null; })
                    .build();
            int got = c.getSystemService(AudioManager.class).requestAudioFocus(r);
            if (got == AudioManager.AUDIOFOCUS_REQUEST_GRANTED) held = r;
            Log.i("IsaacDuo", "sound of the upper screen: " + (held != null));
        } catch (RuntimeException e) { Log.w("IsaacDuo", "sound: " + e); }
    }

    static void leave(Context c) {
        if (held == null) return;
        c.getSystemService(AudioManager.class).abandonAudioFocusRequest(held);
        held = null;
    }

    private GameSound() { }
}
