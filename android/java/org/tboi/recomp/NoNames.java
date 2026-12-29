/* TboiDroid Duo, Copyright (C) 2026 espi0207 <https://github.com/espi0207/tboidroid-duo>
 * SPDX-License-Identifier: GPL-3.0-only */
package org.tboi.recomp;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** The log is made to be shown to others, and it has the players' names (the device's own, when they chose none: often a
 *  person's) and their numbers (a friend on a PC: their Steam account). Both out; each number becomes #1, #2..., the same
 *  one all along, so that what each player did can still be followed. */
final class NoNames {
    private static final String NAME = "(name)";
    /** Where the port and the game write a name. */
    private static final String[][] LINES = {
        { "(\\[net\\] player [0-9a-f]+, )[^\\r\\n]*", "$1" + NAME },
        { "(\\[net\\] )[^\\r\\n]*( \\([0-9a-f]+\\) comes in)", "$1" + NAME + "$2" },
        { "(message from user )[^\\r\\n]*( \\[[0-9]+\\])", "$1" + NAME + "$2" },
        { "((?:[Uu]ser:?|player) \")[^\\r\\n]*(\" [0-9]+)", "$1" + NAME + "$2" } };
    /** Where they write a number: the port's in hexadecimal, the game's only its last half. */
    private static final Pattern LONG = Pattern.compile("\\b1100001([0-9a-f]{8})\\b"), SHORT = Pattern.compile(
            "(?:[Uu]ser ?ID = |message from user [^\\r\\n]*\\[|User |(?:[Uu]ser:?|player) \"[^\\r\\n]*\" )([0-9]{4,10})\\b"),
            ANY = Pattern.compile("(?<![\\w.])(?:1100001([0-9a-f]{8})|(7656119[0-9]{10})|([0-9]{4,10}))(?![\\w.])");
    private static final long STEAM = 76561197960265728L;

    private NoNames() { }

    static String hide(String t, String own) {
        Map<Long, String> ids = new LinkedHashMap<>();
        for (Matcher m = LONG.matcher(t); m.find(); ) add(ids, Long.parseLong(m.group(1), 16));
        for (Matcher m = SHORT.matcher(t); m.find(); ) add(ids, Long.parseLong(m.group(1)));
        for (String[] l : LINES) t = t.replaceAll(l[0], l[1]);
        // anywhere else, only a name that cannot be a word of the log
        if (own != null && own.length() > 3 && !own.equals("Isaac") && !own.matches("[a-z]+")) t = t.replaceAll("(?<!\\w)" + Pattern.quote(own) + "(?!\\w)", Matcher.quoteReplacement(NAME));
        StringBuffer b = new StringBuffer(t.length());
        Matcher m = ANY.matcher(t);
        while (m.find()) {
            Long id = m.group(1) != null ? Long.valueOf(m.group(1), 16) : m.group(2) != null ? Long.valueOf(Long.parseLong(m.group(2)) - STEAM) : Long.valueOf(m.group(3));
            if (m.group(2) != null) add(ids, id);
            String s = ids.get(id);
            m.appendReplacement(b, Matcher.quoteReplacement(s == null ? m.group() : s));
        }
        return m.appendTail(b).toString();
    }

    private static void add(Map<Long, String> ids, long id) { if (!ids.containsKey(id)) ids.put(id, "#" + (ids.size() + 1)); }
}
