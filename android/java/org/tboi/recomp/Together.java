/* TboiDroid Duo, Copyright (C) 2026 espi0207 <https://github.com/espi0207/tboidroid-duo>
 * SPDX-License-Identifier: GPL-3.0-only */
package org.tboi.recomp;

import android.content.Context;
import android.content.SharedPreferences;
import android.net.wifi.WifiManager;
import android.os.Build;
import android.provider.Settings;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Playing together (duo_net.c), the part that belongs to Android: the player's name, the wifi awake while there is somebody,
 * and the friends who are far. Near ones find each other by themselves. For the far ones each console has a code; while a
 * room is open, or rooms are being looked for, a small meeting place (meet/worker.js) tells the two consoles where the other
 * is, and from there on they play directly. Nobody is asked anything unless the player has turned the far friends on.
 */
final class Together {
    private static final String TAG = "IsaacDuo", MEET = "https://tboidroid-duo.espi0207.workers.dev";
    private static final String[] STUN = { "stun.cloudflare.com:3478", "stun.l.google.com:19302" };
    private static final String NAME = "net_name", FAR = "net_far", KEY = "net_key", FRIENDS = "net_friends";
    private static final String LETTERS = "23456789ABCDEFGHJKLMNPQRSTUVWXYZ";
    static final int FRIENDS_MAX = 16;

    private Together() { }

    private static SharedPreferences prefs(Context c) { return c.getSharedPreferences(Launcher.PREFS, Context.MODE_PRIVATE); }

    // ---- the player ------------------------------------------------------------------------------------------------

    /** Their name: the one they chose, or the one the device has. */
    static String name(Context c) {
        String n = prefs(c).getString(NAME, null);
        if (n == null) try { n = Settings.Global.getString(c.getContentResolver(), "device_name"); } catch (RuntimeException e) { /* another, then */ }
        n = clean(n);
        return n.isEmpty() ? clean(Build.MODEL).isEmpty() ? "Isaac" : clean(Build.MODEL) : n;
    }
    static void name(Context c, String n) { n = clean(n); if (n.isEmpty()) prefs(c).edit().remove(NAME).apply(); else prefs(c).edit().putString(NAME, n).apply(); }
    /** Only what the game's letters have, and no longer than what fits over a player's head. */
    private static String clean(String n) {
        if (n == null) return "";
        StringBuilder b = new StringBuilder();
        n = java.text.Normalizer.normalize(n, java.text.Normalizer.Form.NFD).replaceAll("\\p{M}+", "");
        for (char x : n.toCharArray()) if (x >= ' ' && x < 127 && b.length() < 16) b.append(x);
        return b.toString().trim();
    }

    // ---- the far friends -------------------------------------------------------------------------------------------

    static boolean far(Context c) { return prefs(c).getBoolean(FAR, false); }
    static void far(Context c, boolean on) { prefs(c).edit().putBoolean(FAR, on).apply(); }

    private static synchronized String key(Context c) {
        String k = prefs(c).getString(KEY, null);
        if (k == null) {
            byte[] b = new byte[24];
            new SecureRandom().nextBytes(b);
            StringBuilder s = new StringBuilder();
            for (byte x : b) s.append(String.format("%02x", x));
            prefs(c).edit().putString(KEY, k = s.toString()).commit();
        }
        return k;
    }

    /** This console's code, "ABCD-EFGH": the first 40 bits of its key's SHA-256, as the meeting place makes it too. */
    static String code(Context c) {
        try {
            byte[] h = MessageDigest.getInstance("SHA-256").digest(key(c).getBytes(StandardCharsets.UTF_8));
            long n = 0;
            for (int i = 0; i < 5; i++) n = n << 8 | (h[i] & 0xff);
            StringBuilder s = new StringBuilder();
            for (int i = 7; i >= 0; i--) { s.append(LETTERS.charAt((int) (n >> (i * 5) & 31))); if (i == 4) s.append('-'); }
            return s.toString();
        } catch (java.security.NoSuchAlgorithmException e) { return ""; }
    }

    /** What somebody typed, as a code, or null: any case and any separators; no code has an I, an O, a 0 or a 1. */
    static String readCode(String s) {
        String t = s == null ? "" : s.toUpperCase(java.util.Locale.ROOT).replaceAll("[^0-9A-Z]", "");
        if (t.length() != 8) return null;
        for (char x : t.toCharArray()) if (LETTERS.indexOf(x) < 0) return null;
        return t.substring(0, 4) + "-" + t.substring(4);
    }

    /** The friends: code to name, in the order they were added. */
    static Map<String, String> friends(Context c) {
        Map<String, String> m = new LinkedHashMap<>();
        for (String l : prefs(c).getString(FRIENDS, "").split("\n")) { int i = l.indexOf(' '); if (i > 0 && readCode(l.substring(0, i)) != null) m.put(l.substring(0, i), l.substring(i + 1)); }
        return m;
    }
    static void friend(Context c, String code, String name) {
        Map<String, String> m = friends(c);
        if (name == null) m.remove(code); else m.put(code, name.replace('\n', ' ').trim());
        StringBuilder b = new StringBuilder();
        for (Map.Entry<String, String> e : m.entrySet()) b.append(e.getKey()).append(' ').append(e.getValue()).append('\n');
        prefs(c).edit().putString(FRIENDS, b.toString()).apply();
    }

    // ---- while the game runs ---------------------------------------------------------------------------------------

    private static volatile boolean awake;
    /** The game's activity, coming and going. */
    static void awake(boolean on) { awake = on; }

    /** Before the game starts. */
    static void start(Context context) {
        Context c = context.getApplicationContext();
        NativeBridge.netSetup(c.getFilesDir().getAbsolutePath(), name(c));
        NativeBridge.netVersion(version(c) == null ? 0 : version(c).versionCode);
        Thread t = new Thread(() -> run(c), "together");
        t.setDaemon(true);
        t.start();
    }

    private static void run(Context c) {
        boolean far = far(c), told = false, warned = false, hopeless = false, other = false, late = false, newer = false, older = false;
        String key = far ? key(c) : "";
        JSONArray codes = new JSONArray();
        if (far) for (String f : friends(c).keySet()) codes.put(f.replace("-", ""));
        WifiManager wm = c.getSystemService(WifiManager.class);
        WifiManager.WifiLock fast = wm == null ? null : wm.createWifiLock(WifiManager.WIFI_MODE_FULL_LOW_LATENCY, "tboidroid:game");
        WifiManager.MulticastLock near = wm == null ? null : wm.createMulticastLock("tboidroid:near");
        if (fast != null) { fast.setReferenceCounted(false); near.setReferenceCounted(false); }
        long asked = 0, resolved = 0, wait = 3000;
        String stun = "";
        for (;;) {
            try { Thread.sleep(500); } catch (InterruptedException e) { return; }
            String[] s = NativeBridge.netStatus().split("\t", -1);           // duo_net.h says what each is
            if (s.length < 7) continue;
            boolean room = !s[0].equals("-"), host = s[0].equals("host"), open = host && s[2].equals("1"), looking = s[3].equals("1");
            boolean busy = awake && (room || looking);
            if (fast != null) try {
                if (busy && !fast.isHeld()) { fast.acquire(); near.acquire(); }
                if (!busy && fast.isHeld()) { fast.release(); near.release(); }
            } catch (RuntimeException e) { Log.w(TAG, "wifi: " + e); fast = null; }
            if (!other && s.length > 7 && s[7].equals("1")) { other = true; say(c, R.string.tog_other); }
            if (!room && !looking) newer = older = false;
            if (s.length > 10) {
                if (!newer && s[8].equals("1")) { newer = true; different(c, true, null); }
                if (!older && s[9].equals("1")) { older = true; different(c, false, s[10]); }
            }
            if (!far) continue;
            if (old && !late) { late = true; say(c, R.string.tog_late); }
            boolean ask = awake && (open || looking && !room && codes.length() > 0);
            // both are needed to know a hard network (duo_net.c), and right after changing networks a name may not be found: again until it is
            if (ask && stun.split(" ").length < STUN.length && System.currentTimeMillis() - resolved > 2000) {
                String now = resolve();
                resolved = System.currentTimeMillis();
                if (now.length() > stun.length()) NativeBridge.netStun(stun = now);
            }
            if (!ask) {
                if (told) { told = false; post("/2/host", key, "", null, null); }                // nobody can come in any more
                if (!room && !looking && !stun.isEmpty()) { stun = ""; NativeBridge.netStun(""); }
                continue;
            }
            if (hopeless && !warned) {
                warned = true;
                say(c, R.string.tog_closed);
            }
            if (s[4].startsWith("-") || System.currentTimeMillis() - asked < wait) continue;     // our own address is not known yet, or it is early
            asked = System.currentTimeMillis();
            JSONObject a = open ? post("/2/host", key, s[4], s[6], null) : post("/2/find", null, s[4], null, codes);
            wait = a == null ? Math.min(wait * 2, 30000) : 3000;
            if (a == null) continue;
            String they = join(a.optJSONArray(open ? "guests" : "rooms"));
            if (open) { told = true; NativeBridge.netPunch(they); }
            else NativeBridge.netFar(they);
            // a *: that network shows another door to each one (duo_net.c). With one of the two like that it can be done; with both, no
            hopeless = s[4].endsWith("*") && !they.isEmpty() && they.trim().replaceAll("[^ ]*\\*(#[0-9a-f]*)? ?", "").isEmpty();
        }
    }

    // ---- everybody with the same version -------------------------------------------------------------------------------

    private static android.content.pm.PackageInfo version(Context c) {
        try { return c.getPackageManager().getPackageInfo(c.getPackageName(), 0); }
        catch (android.content.pm.PackageManager.NameNotFoundException e) { return null; }
    }

    private static volatile boolean asking, known;
    /** The Online menu has just been opened (ControlsView). On its own: the network may take its time, and what this thread does cannot wait. Until there is an answer, each time. */
    static void askLatest(Context context) {
        final Context c = context.getApplicationContext();
        if (asking || known || version(c) == null) return;
        asking = true;
        Thread t = new Thread(() -> {
            String v = NewVersion.latest();
            known = v != null;
            asking = false;
            Log.i(TAG, "the latest version: " + (v == null ? "not known" : v));
            if (awake && NewVersion.after(v, version(c).versionName.replace("-dev", ""))) different(c, true, null);
        }, "latest version");
        t.setDaemon(true);
        t.start();
    }

    /** Ours is the old one, or theirs is. */
    private static void different(Context c, boolean ours, String whose) {
        Context w = c.createConfigurationContext(config(c));
        String t = ours ? w.getString(R.string.ver_newer) : whose == null || whose.isEmpty() ? w.getString(R.string.ver_older) : w.getString(R.string.ver_older_of, whose);
        Log.i(TAG, "versions: " + (ours ? "there is a newer one" : "theirs is older"));
        new android.os.Handler(c.getMainLooper()).post(() -> { if (!IsaacActivity.tell(t, ours)) android.widget.Toast.makeText(c, t, android.widget.Toast.LENGTH_LONG).show(); });
    }

    private static volatile boolean old;                                     // the meeting place no longer knows this version's way of asking
    private static void say(Context c, int what) {
        String t = c.createConfigurationContext(config(c)).getString(what);
        new android.os.Handler(c.getMainLooper()).post(() -> android.widget.Toast.makeText(c, t, android.widget.Toast.LENGTH_LONG).show());
    }

    private static android.content.res.Configuration config(Context c) {
        android.content.res.Configuration g = new android.content.res.Configuration();
        g.setLocale(GameLanguage.menu(c));
        return g;
    }

    private static String join(JSONArray a) {
        StringBuilder b = new StringBuilder();
        if (a != null) for (int i = 0; i < a.length(); i++) b.append(a.optString(i)).append(' ');
        return b.toString();
    }

    private static String resolve() {
        StringBuilder b = new StringBuilder();
        for (String s : STUN) try {
            int i = s.indexOf(':');
            for (InetAddress x : InetAddress.getAllByName(s.substring(0, i))) if (x instanceof Inet4Address) { b.append(x.getHostAddress()).append(s.substring(i)).append(' '); break; }
        } catch (IOException e) { Log.i(TAG, "far: " + e); }
        return b.toString();
    }

    private static JSONObject post(String path, String key, String at, String pub, JSONArray codes) {
        HttpURLConnection h = null;
        try {
            JSONObject q = new JSONObject().put("at", at);
            if (pub != null) q.put("pub", pub);
            if (key != null) q.put("key", key); else q.put("codes", codes);
            h = (HttpURLConnection) new URL(MEET + path).openConnection();
            h.setConnectTimeout(6000);
            h.setReadTimeout(6000);
            h.setDoOutput(true);
            h.setRequestProperty("Content-Type", "application/json");
            h.setRequestProperty("User-Agent", "TboiDroidDuo");
            try (OutputStream o = h.getOutputStream()) { o.write(q.toString().getBytes(StandardCharsets.UTF_8)); }
            if (h.getResponseCode() == 410) old = true;      // only a clear answer: a 404 can be anything
            if (h.getResponseCode() != 200) { Log.i(TAG, "far: the meeting place says " + h.getResponseCode()); return null; }
            try (InputStream in = h.getInputStream()) {
                ByteArrayOutputStream o = new ByteArrayOutputStream();
                byte[] b = new byte[2048];
                for (int n; (n = in.read(b)) > 0 && o.size() < 16384;) o.write(b, 0, n);
                return new JSONObject(o.toString("UTF-8"));
            }
        } catch (IOException | JSONException e) { Log.i(TAG, "far: " + e); return null; }
        finally { if (h != null) h.disconnect(); }
    }
}
