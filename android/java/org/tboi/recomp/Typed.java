/* TboiDroid Duo, Copyright (C) 2026 espi0207 <https://github.com/espi0207/tboidroid-duo>
 * SPDX-License-Identifier: GPL-3.0-only */
package org.tboi.recomp;

import java.text.Normalizer;

/** What is written, as the game's own keys can type it. No Android in here, for its test (android/test/TypedTest.java). */
final class Typed {
    static final int CODE_LENGTH = 8, CHAT_LENGTH = 100;
    private Typed() { }

    /** A seed or a password, up to `room` letters of it: capitals and digits only, so one copied as "ABCD 1234" goes in whole. */
    static String code(CharSequence s, int room) {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < s.length() && b.length() < room; i++) {
            char c = s.charAt(i);
            if (c >= 'a' && c <= 'z') c -= 32;
            if (c >= 'A' && c <= 'Z' || c >= '0' && c <= '9') b.append(c);
        }
        return b.toString();
    }

    /** A line of chat with the letters there are on the keys the game knows: "¿qué?" is "que?". */
    static String chat(CharSequence s) {
        String d = Normalizer.normalize(s, Normalizer.Form.NFD);
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < d.length() && b.length() < CHAT_LENGTH; i++) {
            char c = d.charAt(i);
            if (c == '\u2018' || c == '\u2019') c = '\'';
            else if (c == '\u201c' || c == '\u201d' || c == '\u00ab' || c == '\u00bb') c = '"';
            else if (c == '\u2013' || c == '\u2014') c = '-';
            else if (c == '\u00df') { b.append("ss"); continue; }
            else if (c == '\u00a0' || c == '\t' || c == '\n') c = ' ';
            if (c >= ' ' && c <= '~') b.append(c);
        }
        String t = b.toString().trim();
        return t.length() > CHAT_LENGTH ? t.substring(0, CHAT_LENGTH) : t;
    }
}
