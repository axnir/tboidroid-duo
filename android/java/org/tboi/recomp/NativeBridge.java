package org.tboi.recomp;

import android.view.Surface;

/** JNI boundary to libisaac.so (the port) and libopenal.so. GameCode.load comes first. */
public final class NativeBridge {
    private NativeBridge() {}

    /** Android Surface (from SurfaceView holder) or null when it is destroyed. */
    public static native void setSurface(Surface surface);

    /** Current drawable size; the game surface always stays 960x540. */
    public static native void setDrawableSize(int w, int h);

    /** 1 = activity is paused/surface gone (game thread blocks, 0% CPU). */
    public static native void setPaused(int paused);

    /** TboiDroid Duo: translates the player's program (GameCode). Blocks; negative when it could not. */
    public static native int prepare(String segs, String code, int threads);

    /** How far prepare has got, 0 to 100. */
    public static native int prepared();

    /**
     * Starts the recompiled game on the calling thread and returns when the
     * game exits. Looks for the game files (isaac.segs.bin + guest/) in
     * external/files/game first, then internal/files/game.
     */
    public static native int start(String internalFilesDir, String externalFilesDir);

    /** On-screen touch controls state (source 0). */
    public static native void setTouch(int lx, int ly, int rx, int ry,
                                      int buttons, int lt, int rt);

    /** Physical gamepad state (source 1). */
    public static native void setPad(int lx, int ly, int rx, int ry,
                                    int buttons, int lt, int rt);

    /** Isaac Duo: the lower-screen panel is up (the top HUD then leaves coins, bombs and keys to it). */
    public static native void setPanelShown(boolean shown);

    /** Isaac Duo lower-screen panel: its own controller buttons (source 2), merged with the others. */
    public static native void panelPad(int buttons, int lt, int rt);

    /** Physical keyboard: delivers the key to the game's Win32 key shim. */
    public static native void keyEvent(int androidKeyCode, int down);

    /** Ask the game to quit cleanly (Start+Select). */
    public static native void requestQuit();

    /**
     * Engine MenuManager screen id (3 = main menu paper, 9 = stats, 10 = options,
     * 16 = mods, 5 = character select, ...), or -1 before the manager exists /
     * when unavailable.
     */
    public static native int menuScreen();

    /** Isaac Duo: latest second-screen snapshot (text), or null if unchanged. */
    public static native String panelState();

    /** Isaac Duo: something of Isaac's the panel wants to know all about ("c118"), or "" for nothing. */
    public static native void panelAsk(String what);

    /** Isaac Duo: save the run at the next frame, without waiting for the app to be left. */
    public static native void saveSoon();

    /** Isaac Duo: the game's menus: screen id in the third byte, save slot (1-3) in the second, and in the first the
     *  character under the cursor on the character page, plus 2 (0: "Random", 1: none). */
    public static native int menuState();

    /** Isaac Duo: which player the lower screen shows (0 = the first). */
    public static native void panelPlayer(int index);

    /** Isaac Duo: enlarge the picture with its pixels' edges, instead of smoothing them. */
    public static native void setSharp(boolean on);

    /** Isaac Duo: save the run when the app goes to the background. */
    public static native void setSaveOnLeave(boolean on);

    /** Isaac Duo: the game's language (the string table's id, 0 = English). Before start(). */
    public static native void setLanguage(int id);

    /** Isaac Duo: the snapshot script (Lua source returning a function), run between frames. */
    public static native void setPanelScript(String luaSource);

    /**
     * Read-only snapshot of the 1.9.7.20.J514 run state used by the browsing-style
     * touch HUD. Returns 1 when a run is active, 0 otherwise. The array must hold
     * at least 20 ints; unreadable / unavailable fields are left at zero.
     *
     *  [0] in-run flag        [1] menu screen id     [2] active item id
     *  [3] active charge     [4] active max charge  [5] second active id
     *  [6] pocket id         [7] pocket kind        [8] second pocket id
     *  [9] second pocket kind[10] trinket 0 id      [11] trinket 1 id
     * [12] bombs             [13] golden bomb flag  [14] player pointer
     * [15] player count      [16] active2 charge   [17] active2 max charge
     * [18] pocket2 active id [19] pocket2 active charge
     */
    public static native int readGameState(int[] out);
}
