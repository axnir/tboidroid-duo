/* TboiDroid Duo, Copyright (C) 2026 espi0207 <https://github.com/espi0207/tboidroid-duo>
 * SPDX-License-Identifier: GPL-3.0-only */
package org.tboi.recomp;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

/** Runs that the game threw away because it could not read them. */
final class RunsTest {
    static int bad, done;
    static void is(String what, Object got, Object want) { done++; if (!got.equals(want)) { bad++; System.out.println("BAD  " + what + ": " + got + ", not " + want); } }

    static File root, saves, copies;
    static void set(String thrown, String here, String copy) throws IOException {
        root = Files.createTempDirectory("runs").toFile(); saves = new File(root, "saves"); copies = new File(root, "copies"); saves.mkdirs(); copies.mkdirs();
        if (thrown != null) write(new File(copies, Runs.THROWN), thrown);
        if (here != null) write(new File(saves, "gamestate1.dat"), here);
        if (copy != null) write(new File(copies, "gamestate1.dat"), copy);
    }
    static void write(File f, String s) throws IOException { Files.write(f.toPath(), s.getBytes(StandardCharsets.ISO_8859_1)); }
    static String run(int n) throws IOException { File f = new File(saves, "gamestate" + n + ".dat"); return f.exists() ? new String(Files.readAllBytes(f.toPath()), StandardCharsets.ISO_8859_1) : "none"; }

    public static void main(String[] a) throws Exception {
        set("1", null, "the PC's"); is("thrown away: how many come back", Runs.back(saves, copies), 1); is("  it is there again", run(1), "the PC's");
        new File(saves, "gamestate1.dat").delete(); is("  once only: not over what is imported later", Runs.back(saves, copies), 0); is("  really", run(1), "none");
        write(new File(copies, Runs.THROWN), "11"); is("  but yes if the game does it again", Runs.back(saves, copies), 1);
        set(null, null, "ended"); is("one that ended does not", Runs.back(saves, copies), 0); is("  really", run(1), "none");
        set("1", "a new one", "the PC's"); is("nor over another that was begun", Runs.back(saves, copies), 0); is("  really", run(1), "a new one");
        set("2", null, "of save 1"); write(new File(copies, "gamestate2.dat"), "of save 2"); Runs.back(saves, copies); is("of another save: that one", run(2), "of save 2"); is("  and only that one", run(1), "none");
        set("13", null, "one"); write(new File(copies, "gamestate3.dat"), "three"); is("two of them", Runs.back(saves, copies), 2); is("  really", run(1) + run(3), "onethree");
        set("1", null, null); is("without a copy", Runs.back(saves, copies), 0); is("  nothing is made up", run(1), "none");
        set("9x\n\u00ff", null, "x"); is("something else in the note", Runs.back(saves, copies), 0);
        is("no folder at all", Runs.back(new File(root, "no"), new File(root, "no")), 0);
        System.out.println((bad == 0 ? "good" : bad + " BAD in") + "  RunsTest, " + done + " checks"); if (bad > 0) System.exit(1);
    }
}
