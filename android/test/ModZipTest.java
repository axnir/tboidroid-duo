/* TboiDroid Duo, Copyright (C) 2026 espi0207 <https://github.com/espi0207/tboidroid-duo>
 * SPDX-License-Identifier: GPL-3.0-only */
package org.tboi.recomp;

import java.io.*;
import java.nio.file.Files;
import java.util.Random;
import java.util.zip.*;

/** javac -d out java/org/tboi/recomp/ModZip.java test/ModZipTest.java && java -cp out org.tboi.recomp.ModZipTest [seconds] */
public final class ModZipTest {
    static File dir; static int n;
    static void yes(boolean b, String what) { if (!b) throw new AssertionError(what); }
    static File zip(Object... nameAndText) throws IOException {
        File f = new File(dir, "z" + n++ + ".zip");
        try (ZipOutputStream z = new ZipOutputStream(new FileOutputStream(f))) { for (int i = 0; i < nameAndText.length; i += 2) { z.putNextEntry(new ZipEntry((String) nameAndText[i])); z.write(nameAndText[i + 1] instanceof byte[] ? (byte[]) nameAndText[i + 1] : ((String) nameAndText[i + 1]).getBytes("UTF-8")); z.closeEntry(); } }
        return f;
    }
    static void bad(ModZip.Bad.Why why, File z) throws IOException {
        File to = new File(dir, "o" + n++);
        try { ModZip.open(z, to, null); if (why == ModZip.Bad.Why.NOT_A_MOD) ModZip.mod(to, 3); throw new AssertionError("went in: " + why); }
        catch (ModZip.Bad e) { yes(e.why == why, why + " but " + e); if (why != ModZip.Bad.Why.NOT_A_MOD) yes(!to.exists(), "left behind"); }
    }
    static int count(File f) { File[] in = f.listFiles(); int c = f.isFile() ? 1 : 0; if (in != null) for (File x : in) c += count(x); return c; }
    public static void main(String[] a) throws Exception {
        dir = Files.createTempDirectory("modzip").toFile(); File canary = new File(dir, "canary.txt"); Files.write(canary.toPath(), "mine".getBytes());
        File good = zip("My Mod/metadata.xml", "<metadata/>", "My Mod/main.lua", "x", "My Mod/content/items.xml", "y", "__MACOSX/x", "z", "My Mod/.DS_Store", "z"), to = new File(dir, "good");
        ModZip.open(good, to, null); yes(ModZip.mod(to, 3).getName().equals("My Mod") && count(to) == 3, "good");
        for (String s : new String[] { "../canary.txt", "a/../../canary.txt", "..\\canary.txt", "/etc/x", "C:\\x", "C:x", "a/..", "a\u0001b/x", new String(new char[300]).replace('\0', 'a') }) bad(ModZip.Bad.Why.NAME, zip("metadata.xml", "m", s, "gotcha"));
        for (String s : new String[] { "a/run.exe", "x.DLL", "lib.so", "a.bat", "a.PS1", "a.exe.", "a.exe ", "b.lnk", "b.apk", "patch.sh" }) {   // the mod comes in, and that stays out
            File out = new File(dir, "o" + n++); ModZip.open(zip("metadata.xml", "m", s, "gotcha"), out, null); yes(count(out) == 1, "came out: " + s);
        }
        String[][] lua = { { "1", "include('x')\nif not REPENTOGON then\n\treturn\nend" }, { "1", "if (REPENTOGON == nil) then print('no') return end" }, { "1", "if not _G.REPENTOGON then error() ; return end" }, { "1", "if not REPENTANCE_PLUS or not REPENTOGON then\n local M = RegisterMod('x', 1)\n M:AddCallback(1, function() if x then return end end)\n return\nend\nlocal y" }, { "0", "local M = RegisterMod('x', 1)\nif not REPENTOGON or not marks then return end" }, { "0", "-- a mod\n\nif REPENTOGON == nil then\n print(1) end" },
            { "0", "if not REPENTOGON then x = 1 end\nlocal function a() return 2 end" }, { "0", "if REPENTOGON then return end" }, { "0", "-- if not REPENTOGON then return end\nlocal x" }, { "0", "--[[ if not REPENTOGON then\nreturn end ]] local x" }, { "0", "" } };
        for (String[] l : lua) { File m = new File(dir, "l" + n++); m.mkdir(); Files.write(new File(m, "main.lua").toPath(), l[1].getBytes()); yes(ModZip.needsMore(m) == (l[0].equals("1") ? 2 : 0), "needs more: " + l[1]); }
        String[][] page = { { "1", "Requires REPENTOGON!" }, { "1", "requires [b]REPENTOGON[/b]" }, { "1", "You need the latest Repentogon" }, { "1", "This mod requires Repentogon to work!" }, { "1", "[h1]REQUIRED: REPENTOGON[/h1]" },
            { "1", "<description>Needs [url=https://repentogon.com]Repentogon[/url]" }, { "1", "A new character. It needs REPENTOGON." },
            { "0", "item effects (Detailed informations require REPENTOGON installed!), and more" }, { "0", "[*]No REPENTOGON, no other mods required.\n\u4e0d\u9700\u8981 REPENTOGON" }, { "0", "This mod doesn't need REPENTOGON" }, { "0", "Does not require REPENTOGON" }, { "1", "This mod requires [url=https://steamcommunity.com/sharedfiles/filedetails/?id=1]REPENTOGON[/url]" }, { "0", "Compatible with Repentogon" } };
        for (String[] x : page) { File m = new File(dir, "l" + n++); m.mkdir(); Files.write(new File(m, "metadata.xml").toPath(), x[1].getBytes(java.nio.charset.StandardCharsets.UTF_8)); yes(ModZip.needsMore(m) == (x[0].equals("1") ? 1 : 0), "page: " + x[1]); }
        bad(ModZip.Bad.Why.NAME, zip("metadata.xml", "m", "A.lua", "1", "a.lua", "2")); bad(ModZip.Bad.Why.NOT_A_MOD, zip("readme.txt", "m"));
        bad(ModZip.Bad.Why.NAME, zip("metadata.xml", "m", "a", "1", "a/b", "2"));
        Files.write(new File(dir, "no.zip").toPath(), "not a zip".getBytes()); bad(ModZip.Bad.Why.BROKEN, new File(dir, "no.zip"));
        /* a bomb: 900 MB of nothing in 900 KB */
        File bomb = new File(dir, "bomb.zip"); try (ZipOutputStream z = new ZipOutputStream(new FileOutputStream(bomb))) { z.putNextEntry(new ZipEntry("metadata.xml")); byte[] b = new byte[1 << 20]; for (int i = 0; i < 900; i++) z.write(b); }
        bad(ModZip.Bad.Why.BIG, bomb);
        /* one that says it is smaller than it is */
        byte[] l = Files.readAllBytes(zip("metadata.xml", new byte[100000]).toPath()); for (int i = l.length - 22 - 46 - 12; i < l.length - 4; i++) if (l[i] == 'P' && l[i + 1] == 'K' && l[i + 2] == 1 && l[i + 3] == 2) { l[i + 24] = 10; l[i + 25] = l[i + 26] = 0; } File lie = new File(dir, "lie.zip"); Files.write(lie.toPath(), l);
        File lt = new File(dir, "lie"); try { ModZip.open(lie, lt, null); yes(new File(lt, "metadata.xml").length() <= 10, "believed"); } catch (IOException e) { yes(!lt.exists(), "left behind"); }
        yes(ModZip.folder("../..").equals("mod") && ModZip.folder("Ünï/cödé!! \u0000").equals("unicode") && ModZip.folder("...x...").equals("x") && ModZip.folder("").equals("mod"), "folder " + ModZip.folder("Ünï/cödé!! \u0000"));
        byte[] g = Files.readAllBytes(good.toPath()); Random r = new Random(1); long end = System.currentTimeMillis() + 1000L * (a.length > 0 ? Integer.parseInt(a[0]) : 10); int tries = 0, in = 0;
        while (System.currentTimeMillis() < end) {
            byte[] b = r.nextInt(4) == 0 ? java.util.Arrays.copyOf(g, r.nextInt(g.length)) : g.clone(); for (int i = r.nextInt(6); i >= 0 && b.length > 0; i--) b[r.nextInt(b.length)] = (byte) r.nextInt();
            File f = new File(dir, "f.zip"), o = new File(dir, "f"); Files.write(f.toPath(), b); try { ModZip.open(f, o, null); in++; ModZip.wipe(o); } catch (IOException e) { yes(!o.exists(), "left behind"); } tries++;
        }
        yes(new String(Files.readAllBytes(canary.toPath())).equals("mine") && !new File(dir.getParentFile(), "canary.txt").exists(), "canary");
        System.out.println("good: " + tries + " broken packs, " + in + " could still be opened, nothing out of its folder"); ModZip.wipe(dir);
    }
}
