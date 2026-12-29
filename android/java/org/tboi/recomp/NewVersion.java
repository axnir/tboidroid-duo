/* TboiDroid Duo, Copyright (C) 2026 espi0207 <https://github.com/espi0207/tboidroid-duo>
 * SPDX-License-Identifier: GPL-3.0-only */
package org.tboi.recomp;

import java.io.IOException;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Whether there is a newer version of the app, asked when the game's Online menu is opened: everybody has to play with the
 *  same one. GitHub is asked where its latest release is, and only the number in that address is looked at. Nothing about
 *  who plays is sent, and without an answer in a few seconds nothing is said. */
final class NewVersion {
    static final String PAGE = "https://github.com/espi0207/tboidroid-duo/releases/latest";
    private static final Pattern TAG = Pattern.compile("https://github\\.com/espi0207/tboidroid-duo/releases/tag/v(\\d{1,6}(?:\\.\\d{1,6}){1,3})");
    private static final int WAIT = 4000;

    private NewVersion() { }

    /** The latest one, "0.3.6", or null if it could not be known. */
    static String latest() {
        HttpURLConnection c = null;
        try {
            c = (HttpURLConnection) new URL(PAGE).openConnection();
            c.setRequestMethod("HEAD");
            c.setInstanceFollowRedirects(false);
            c.setConnectTimeout(WAIT);
            c.setReadTimeout(WAIT);
            c.setRequestProperty("User-Agent", "TboiDroidDuo");
            return c.getResponseCode() / 100 == 3 ? in(c.getHeaderField("Location")) : null;
        } catch (IOException | RuntimeException e) { return null; }
        finally { if (c != null) c.disconnect(); }
    }

    static String in(String location) {
        Matcher m = location == null ? null : TAG.matcher(location);
        return m != null && m.matches() ? m.group(1) : null;
    }

    /** Whether a is a later version than b; no if either is not known. */
    static boolean after(String a, String b) {
        String ok = "\\d{1,6}(\\.\\d{1,6})*";
        if (a == null || b == null || !a.matches(ok) || !b.matches(ok)) return false;
        String[] x = a.split("\\."), y = b.split("\\.");
        for (int i = 0; i < Math.max(x.length, y.length); i++) {
            int p = i < x.length ? Integer.parseInt(x[i]) : 0, q = i < y.length ? Integer.parseInt(y[i]) : 0;
            if (p != q) return p > q;
        }
        return false;
    }
}
