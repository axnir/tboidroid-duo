/* TboiDroid Duo, Copyright (C) 2026 espi0207 <https://github.com/espi0207/tboidroid-duo>
 * SPDX-License-Identifier: GPL-3.0-only */
package org.tboi.recomp;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;

/**
 * The game throws away a run that it cannot read: one of the PC with a character of a mod that is not here, for example.
 * It would look as if it had ended, and with the saves in Steam it would be deleted there too. The native side notes which
 * (duo_runs.h), and the copy that is made on opening the game (BundledMods.keepRuns) goes back to its place. Nothing of
 * Android here: android/test/RunsTest.java tries it.
 */
final class Runs {
    private Runs() { }
    /** Beside the copies: the numbers of the saves, one after another. The same name in android_jni.c. */
    static final String THROWN = "no-leidas.txt";

    /** Those that the game threw away come back; how many. Once: what is imported later stays as it is. */
    static synchronized int back(File saves, File copies) {
        File note = new File(copies, THROWN);
        String slots;
        try { slots = new String(Files.readAllBytes(note.toPath()), StandardCharsets.ISO_8859_1); } catch (IOException none) { return 0; }
        int n = 0;
        for (int slot = 1; slot <= 3; slot++) {
            String name = "gamestate" + slot + ".dat";
            File to = new File(saves, name), from = new File(copies, name), half = new File(saves, name + ".back");
            if (slots.indexOf('0' + slot) < 0 || to.exists() || !from.isFile()) continue;
            try {
                Files.copy(from.toPath(), half.toPath(), StandardCopyOption.REPLACE_EXISTING);
                Files.move(half.toPath(), to.toPath());             // never over another one
                n++;
            } catch (IOException e) { half.delete(); return n; }      // the note stays, for the next time
        }
        note.delete();
        return n;
    }
}
