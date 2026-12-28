/* TboiDroid Duo, Copyright (C) 2026 espi0207 <https://github.com/espi0207/tboidroid-duo>
 * SPDX-License-Identifier: GPL-3.0-only */
package org.tboi.recomp;

import android.content.Context;
import android.util.Log;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Isaac Duo: the game's language.
 *
 * Repentance+ carries its translations (resources/packed/repentance_XX.a and the string table) but always starts in
 * English. The port gives it the player's choice: the one made in the start menu (kept in
 * game/isaacduo-idioma.txt), else the device's language. Only languages whose archive is in the player's game count.
 */
final class GameLanguage {
    private static final String TAG = "IsaacDuo";
    /** code, the string table's id, the archive's suffix. */
    private static final String[][] ALL = {
        { "en", "0", "" }, { "es", "4", "es" }, { "fr", "3", "fr" }, { "de", "5", "de" }, { "ru", "10", "ru" },
        { "jp", "2", "jp" }, { "kr", "11", "kr" }, { "zh", "13", "zh" },
    };

    private GameLanguage() {}

    private static File choiceFile(Context c) {
        return new File(Files.root(c), "isaacduo-idioma.txt");
    }

    private static boolean has(Context c, String[] l) {
        return l[2].isEmpty() || new File(DuoPanel.packedDir(c), "repentance_" + l[2] + ".a").isFile();
    }

    /** The languages this copy of the game has, as the game's own codes. */
    static List<String> available(Context c) {
        List<String> r = new ArrayList<>();
        for (String[] l : ALL) if (has(c, l)) r.add(l[0]);
        return r;
    }

    /** The language to play in. */
    static String current(Context c) {
        String want = null;
        File f = choiceFile(c);
        if (f.isFile()) {
            try (InputStream in = new FileInputStream(f)) {
                byte[] b = new byte[16];
                int n = in.read(b);
                if (n > 0) want = new String(b, 0, n, StandardCharsets.UTF_8).trim();
            } catch (IOException e) { Log.w(TAG, "language: " + e); }
        }
        if (want == null) {
            want = Locale.getDefault().getLanguage();
            if (want.equals("ja")) want = "jp";
            if (want.equals("ko")) want = "kr";
        }
        return available(c).contains(want) ? want : "en";
    }

    /** The same context, with the app's words in the language chosen in it, which may not be the device's. */
    static Context words(Context c) {
        android.content.res.Configuration k = new android.content.res.Configuration();
        k.setLocale(menu(c));
        return c.createConfigurationContext(k);
    }

    /** The menu's: the game's language or, before there is a game, the device's. */
    static Locale menu(Context c) {
        return Files.installed(c) || choiceFile(c).isFile() ? locale(current(c)) : Locale.getDefault();
    }

    static int id(String code) {
        for (String[] l : ALL) if (l[0].equals(code)) return Integer.parseInt(l[1]);
        return 0;
    }

    /** Each language in its own words. */
    static String name(String code) {
        switch (code) {
            case "es": return "Español";
            case "fr": return "Français";
            case "de": return "Deutsch";
            case "ru": return "Русский";
            case "jp": return "日本語";
            case "kr": return "한국어";
            case "zh": return "简体中文";
            default: return "English";
        }
    }

    static List<String> all() {
        List<String> r = new ArrayList<>();
        for (String[] l : ALL) r.add(l[0]);
        return r;
    }

    /** The language an archive of the game brings ("repentance_es.a"), or null. */
    static String ofArchive(String file) {
        for (String[] l : ALL) if (!l[2].isEmpty() && file.equalsIgnoreCase("repentance_" + l[2] + ".a")) return l[0];
        return null;
    }

    static Locale locale(String code) {
        return code.equals("jp") ? Locale.JAPANESE : code.equals("kr") ? Locale.KOREAN : code.equals("zh") ? Locale.CHINESE : new Locale(code);
    }

    /** Keeps the player's choice; the game takes it the next time it starts. */
    static void choose(Context c, String code) {
        if (!available(c).contains(code)) return;
        choiceFile(c).getParentFile().mkdirs();
        try (OutputStream out = new FileOutputStream(choiceFile(c))) {
            out.write(code.getBytes(StandardCharsets.UTF_8));
            Log.i(TAG, "language chosen: " + code);
        } catch (IOException e) { Log.w(TAG, "language: " + e); }
    }
}
