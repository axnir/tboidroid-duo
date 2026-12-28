/* TboiDroid Duo, Copyright (C) 2026 espi0207 <https://github.com/espi0207/tboidroid-duo>
 * SPDX-License-Identifier: GPL-3.0-only */
package org.tboi.recomp;

import android.annotation.SuppressLint;
import android.app.Presentation;
import android.content.Context;
import android.graphics.Color;
import android.hardware.display.DisplayManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Log;
import android.view.Display;
import android.view.HapticFeedbackConstants;
import android.view.KeyEvent;
import android.view.WindowManager;
import android.webkit.JavascriptInterface;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;

import org.json.JSONObject;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Isaac Duo: the second screen. A Presentation on the other display (the AYN Thor's lower screen)
 * holding a WebView page (assets/panel) that draws with the game's own art, read from the player's
 * game files by GameArchive. What it shows comes from the game itself: a snapshot that the game's
 * Lua API returns between frames (native_lua_state_duo.c, assets/panel/snapshot.lua).
 *
 * Without a second display none of this runs and the game is the same as ever.
 */
final class DuoPanel extends Presentation {
    private static final String TAG = "IsaacDuo";
    private static final String HOST = "https://isaacduo.local/";

    private final IsaacActivity act;
    private static String startLang;                    // the game reads it once, at start
    private final Handler ui = new Handler(Looper.getMainLooper());
    private WebView web;
    private boolean ready, running;
    private int lastMode = -99, lastMenu = -1;
    private static volatile GameArchive.Set archives;
    private static final int CACHE_MAX_BYTES = 24 << 20, CACHE_MAX_ITEMS = 512;
    private static final Map<String, byte[]> cache = new LinkedHashMap<>(64, 0.75f, true);
    private static long cacheBytes;

    private final Runnable tick = new Runnable() {
        @Override public void run() {
            if (!running) return;
            frame();
            devScript();
            ui.postDelayed(this, 150);
        }
    };

    DuoPanel(IsaacActivity act, Display display) {
        super(act, display);
        this.act = act;
        if (startLang == null) startLang = GameLanguage.current(act);
    }

    /** The display to draw on: a presentation display, else any that is not the main one. */
    static Display findSecondDisplay(Context ctx) {
        DisplayManager dm = (DisplayManager) ctx.getSystemService(Context.DISPLAY_SERVICE);
        if (dm == null) return null;
        Display[] ds = dm.getDisplays(DisplayManager.DISPLAY_CATEGORY_PRESENTATION);
        if (ds.length > 0) return ds[0];
        for (Display d : dm.getDisplays()) if (d.getDisplayId() != Display.DEFAULT_DISPLAY) return d;
        return null;
    }

    /** The folder with the game's packed archives, where the native side looks for the game. */
    static File packedDir(Context ctx) {
        File ext = ctx.getExternalFilesDir(null);
        File[] roots = { ext != null ? new File(ext, "game") : null, new File(ctx.getFilesDir(), "game") };
        for (File r : roots) {
            if (r == null) continue;
            File p = new File(r, "guest/resources/packed");
            if (new File(p, "afterbirthp.a").isFile()) return p;
        }
        return new File(ctx.getFilesDir(), "game/guest/resources/packed");
    }

    private static String readAsset(Context ctx, String name) {
        try (InputStream in = ctx.getAssets().open(name)) {
            ByteArrayOutputStream o = new ByteArrayOutputStream();
            byte[] b = new byte[16384];
            int n;
            while ((n = in.read(b)) > 0) o.write(b, 0, n);
            return o.toString("UTF-8");
        } catch (IOException e) {
            Log.w(TAG, "asset " + name + ": " + e);
            return null;
        }
    }

    /** Hands the snapshot script to the game (safe to call before the game has started). */
    static void installScript(Context ctx) {
        String src = readAsset(ctx, "panel/snapshot.lua");
        if (src != null) NativeBridge.setPanelScript(src);
    }

    /** Development builds only (android:debuggable): files/dev.lua takes the snapshot script's place whenever it changes. */
    private long devSeen;
    private void devScript() {
        if ((getContext().getApplicationInfo().flags & android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE) == 0) return;
        File f = new File(getContext().getFilesDir(), "dev.lua");
        if (!f.isFile() || f.lastModified() == devSeen) return;
        devSeen = f.lastModified();
        try { NativeBridge.setPanelScript(new String(java.nio.file.Files.readAllBytes(f.toPath()), java.nio.charset.StandardCharsets.UTF_8)); }
        catch (IOException e) { Log.w(TAG, "dev.lua: " + e); }
    }

    @SuppressLint({ "SetJavaScriptEnabled", "AddJavascriptInterface" })
    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        // Touching the panel must not take focus (or the buttons) from the game.
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        web = new WebView(getContext());
        web.setBackgroundColor(Color.BLACK);
        web.setVerticalScrollBarEnabled(false);
        web.setHorizontalScrollBarEnabled(false);
        web.setOverScrollMode(WebView.OVER_SCROLL_NEVER);
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setAllowFileAccess(false);
        s.setAllowContentAccess(false);
        s.setSupportZoom(false);
        s.setMediaPlaybackRequiresUserGesture(true);
        web.addJavascriptInterface(new Bridge(), "DuoHost");
        web.setWebViewClient(new WebViewClient() {
            @Override public void onPageFinished(WebView v, String url) { ready = true; lastMode = -99; lastMenu = -1; }
            @Override public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) { return true; }
            @Override public WebResourceResponse shouldInterceptRequest(WebView v, WebResourceRequest r) {
                return serve(r.getUrl().toString());
            }
        });
        setContentView(web);
        web.loadUrl(HOST + "panel/index.html");
    }

    @Override protected void onStart() {
        super.onStart();
        running = true;
        ui.removeCallbacks(tick);
        ui.post(tick);
    }

    @Override protected void onStop() {
        running = false;
        ui.removeCallbacks(tick);
        super.onStop();
    }

    /** Out of sight while the game is not on the screen either, and back, with its page as it was. */
    void goAway() { hide(); running = false; ui.removeCallbacks(tick); web.onPause(); }
    void comeBack() { show(); web.onResume(); running = true; ui.removeCallbacks(tick); ui.post(tick); }

    // ---- page files: the panel from the app, the art from the player's game ------------------

    private WebResourceResponse serve(String url) {
        if (!url.startsWith(HOST)) return notFound();
        String path = url.substring(HOST.length());
        int q = path.indexOf('?');
        if (q >= 0) path = path.substring(0, q);
        path = android.net.Uri.decode(path);
        try {
            if (path.startsWith("panel/")) {
                if (path.contains("..")) return notFound();
                InputStream in = getContext().getAssets().open(path);
                return response(mime(path), in);
            }
            if (path.startsWith("mods/")) {             // a mod's files: from the APK if it brings it, else the player's
                if (path.contains("..")) return notFound();
                InputStream in;
                try { in = getContext().getAssets().open(path); }
                catch (IOException e) { in = new java.io.FileInputStream(new File(Files.root(getContext()), path)); }
                return response(mime(path), in);
            }
            if (path.startsWith("game/")) {
                String res = path.substring(5), key = res.toLowerCase(Locale.ROOT);
                byte[] data;
                synchronized (cache) { data = cache.get(key); }      // access-order LRU
                if (data == null) {
                    GameArchive.Set set = archives;
                    if (set == null) {
                        synchronized (DuoPanel.class) {
                            if (archives == null) archives = new GameArchive.Set(packedDir(getContext()), startLang);
                            set = archives;
                        }
                    }
                    data = set.read(res);
                    if (data == null) return notFound();
                    synchronized (cache) {
                        byte[] old = cache.put(key, data);
                        cacheBytes += data.length - (old == null ? 0 : old.length);
                        while (!cache.isEmpty() && (cache.size() > CACHE_MAX_ITEMS || cacheBytes > CACHE_MAX_BYTES)) {
                            Iterator<Map.Entry<String, byte[]>> it = cache.entrySet().iterator();
                            cacheBytes -= it.next().getValue().length;
                            it.remove();
                        }
                    }
                }
                return response(mime(res), new ByteArrayInputStream(data));
            }
        } catch (IOException e) {
            return notFound();
        }
        return notFound();
    }

    private static WebResourceResponse response(String mime, InputStream in) {
        WebResourceResponse r = new WebResourceResponse(mime, mime.startsWith("text/") || mime.endsWith("javascript") ? "utf-8" : null, in);
        Map<String, String> h = new HashMap<>();
        h.put("Access-Control-Allow-Origin", "*");
        h.put("Cache-Control", "max-age=86400");
        r.setResponseHeaders(h);
        return r;
    }

    private static WebResourceResponse notFound() {
        WebResourceResponse r = new WebResourceResponse("text/plain", "utf-8", new ByteArrayInputStream(new byte[0]));
        r.setStatusCodeAndReasonPhrase(404, "Not Found");
        return r;
    }

    private static String mime(String p) {
        String l = p.toLowerCase(Locale.ROOT);
        if (l.endsWith(".html")) return "text/html";
        if (l.endsWith(".js")) return "application/javascript";
        if (l.endsWith(".css")) return "text/css";
        if (l.endsWith(".png")) return "image/png";
        if (l.endsWith(".lua")) return "text/plain";
        if (l.endsWith(".anm2") || l.endsWith(".xml")) return "text/xml";
        return "application/octet-stream";
    }

    // ---- loop: game state -> page ----------------------------------------------------------------

    private final int[] gs = new int[20];

    private void frame() {
        if (web == null || !ready) return;
        try {
            int inRun = NativeBridge.readGameState(gs);
            int mode = inRun != 0 ? 1 : 0;
            if (mode != lastMode) {
                lastMode = mode;
                web.evaluateJavascript("duo.mode(" + mode + "," + gs[1] + ")", null);
            }
            if (mode == 0) {
                int m = NativeBridge.menuState();
                if (m != lastMenu) {
                    lastMenu = m;
                    web.evaluateJavascript("duo.menu(" + ((m >> 16) & 0xff) + "," + ((m >> 8) & 0xff) + "," + ((m & 0xff) - 2) + ")", null);
                }
            } else lastMenu = -1;
            if (mode == 1) {
                String snap = NativeBridge.panelState();
                if (snap != null) web.evaluateJavascript("duo.snap(" + JSONObject.quote(snap) + ")", null);
            }
        } catch (Throwable t) {
            Log.w(TAG, "panel: " + t);
        }
    }

    // ---- what the page can ask for -----------------------------------------------------------------

    private final class Bridge {
        /** Presses a game key for a moment: the same keys the game's keyboard controls use. */
        @JavascriptInterface public void press(String k) {
            final int code = keyFor(k);
            final int[] pad = padFor(k);
            if (code == 0 && pad == null) return;
            Log.i(TAG, "press " + k);
            ui.post(() -> {
                // As a controller button (the game ties a player who joined with a controller to it and ignores the
                // keyboard), and as the key, for a player on the keyboard. Held over several frames so the game sees it.
                if (pad != null) NativeBridge.panelPad(pad[0], pad[1], pad[2]);
                if (code != 0) NativeBridge.keyEvent(code, 1);
                ui.postDelayed(() -> {
                    if (pad != null) NativeBridge.panelPad(0, 0, 0);
                    if (code != 0) NativeBridge.keyEvent(code, 0);
                }, 120);
            });
        }

        @JavascriptInterface public void buzz(int ms) {
            ui.post(() -> {
                if (web != null) web.performHapticFeedback(ms >= 40 ? HapticFeedbackConstants.LONG_PRESS : HapticFeedbackConstants.VIRTUAL_KEY,
                        HapticFeedbackConstants.FLAG_IGNORE_GLOBAL_SETTING);
            });
        }

        /** The language the game started in. */
        @JavascriptInterface public String lang() { return startLang; }

        /** The start menu, from the title page only: in a run it would end it. */
        @JavascriptInterface public void menu() {
            ui.post(() -> { if (lastMode == 0) act.openMenu(); });
        }

        /** Something of Isaac's to know all about ("c118"); "" for nothing. The answer comes in the snapshot. */
        @JavascriptInterface public void ask(String what) { NativeBridge.panelAsk(what); }

        /** A save slot's file of progress (persistentgamedataN.dat), in base64, or "" if there is none. Read only. */
        @JavascriptInterface public String save(int slot) {
            java.io.File f = Files.save(getContext(), slot);
            if (slot < 1 || slot > 3 || !f.isFile() || f.length() > 1 << 20) return "";
            try { return android.util.Base64.encodeToString(java.nio.file.Files.readAllBytes(f.toPath()), android.util.Base64.NO_WRAP); }
            catch (IOException e) { return ""; }
        }

        /** Is there a run in progress in a slot? */
        @JavascriptInterface public boolean running(int slot) {
            java.io.File f = Files.run(getContext(), slot);
            return slot >= 1 && slot <= 3 && f.isFile() && f.length() > 0;
        }

        /** Which player to show (Jacob or Esau, co-op). */
        @JavascriptInterface public void player(int i) { NativeBridge.panelPlayer(i); }

        @JavascriptInterface public void log(String m) { Log.i(TAG, "page: " + m); }

        @JavascriptInterface public long uptime() { return SystemClock.uptimeMillis(); }
    }

    private static int keyFor(String k) {
        if (k == null) return 0;
        switch (k) {
            case "active": return KeyEvent.KEYCODE_SPACE;
            case "pocket": return KeyEvent.KEYCODE_Q;
            case "drop":   return KeyEvent.KEYCODE_CTRL_LEFT;
            case "bomb":   return KeyEvent.KEYCODE_E;
            case "map":    return KeyEvent.KEYCODE_TAB;
            case "pause":  return KeyEvent.KEYCODE_ESCAPE;
            default: return 0;
        }
    }

    /* The game's default controller bindings, as its own tutorial floor draws them (controls_buttons.anm2): bomb LB,
     * active item LT; pill/card RB (checked on the device: a pill was taken). XInput bits as in ControlsView. {buttons, left trigger, right trigger} */
    private static int[] padFor(String k) {
        switch (k) {
            case "active": return new int[] { 0, 255, 0 };
            case "pocket": return new int[] { 0x0200, 0, 0 };
            case "bomb":   return new int[] { 0x0100, 0, 0 };
            case "drop":   return new int[] { 0, 0, 255 };
            case "map":    return new int[] { 0x0020, 0, 0 };
            case "pause":  return new int[] { 0x0010, 0, 0 };
            default:       return null;
        }
    }
}
