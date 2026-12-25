/* TboiDroid Duo, Copyright (C) 2026 espi0207 <https://github.com/espi0207/tboidroid-duo>
 * SPDX-License-Identifier: GPL-3.0-only */
package org.tboi.recomp;

public final class TypedTest {
    static void is(String a, String b) { if (!a.equals(b)) throw new AssertionError("<" + a + "> and not <" + b + ">"); }
    public static void main(String[] x) {
        is(Typed.code("N31N 8A1Q", 8), "N31N8A1Q"); is(Typed.code("n31n-8a1q extra", 8), "N31N8A1Q"); is(Typed.code("ñ€ \n", 8), ""); is(Typed.code("abc", 0), ""); is(Typed.code("abc", -3), "");
        is(Typed.chat("¿Qué tal, Íñigo?"), "Que tal, Inigo?"); is(Typed.chat("“Straße” — l’été"), "\"Strasse\" - l'ete"); is(Typed.chat("hola\n\u0007😀"), "hola"); is(Typed.chat("привет"), "");
        StringBuilder b = new StringBuilder(); for (int i = 0; i < 300; i++) b.append('ß'); if (Typed.chat(b).length() != Typed.CHAT_LENGTH) throw new AssertionError("length");
        System.out.println("TypedTest: ok");
    }
}
