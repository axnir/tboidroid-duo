/* TboiDroid Duo, Copyright (C) 2026 espi0207 <https://github.com/espi0207/tboidroid-duo>
 * SPDX-License-Identifier: GPL-3.0-only */
package org.tboi.recomp;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** The saves and Steam's cloud, against a cloud and a device made of maps. */
final class SaveSyncTest {
    static int bad, done;
    static void is(String what, Object got, Object want) { done++; if (!Objects.equals(got, want)) { bad++; System.out.println("BAD  " + what + ": " + got + ", not " + want); } }

    /** A save with that many secrets and deaths, and a number of its own. */
    static byte[] save(int secrets, int deaths, int id) {
        ByteBuffer d = ByteBuffer.allocate(4000).order(ByteOrder.LITTLE_ENDIAN);
        d.put("ISAACNGSAVE09R  ".getBytes(StandardCharsets.US_ASCII)).putInt(0);
        int[] n = { 0, 642, 60, 14, 40, 7, 10, 10, 10 };
        for (int k = 1; k <= 8; k++) {
            int bytes = k == 2 || k == 3 ? n[k] * 4 : n[k];
            d.putInt(k).putInt(bytes).putInt(n[k]);
            int at = d.position();
            if (k == 1) for (int i = 1; i <= secrets; i++) d.put(at + i, (byte) 1);
            if (k == 2) { d.putInt(at + 40, deaths); d.putInt(at + 80, id); }
            d.position(at + bytes);
        }
        return Arrays.copyOf(d.array(), d.position() + 8);
    }
    static byte[] run(int id) { return ("ISAACNG_GSR0170" + (char) 0 + id).getBytes(StandardCharsets.US_ASCII); }

    static final class Steam implements SaveSync.Cloud {
        final TreeMap<String, byte[]> f = new TreeMap<>(); int calls, failAt = -1; boolean lie, taken; Set<String> batch; int begun, over;
        public void begin(List<String> up, List<String> gone) throws IOException { step(); if (taken) throw new IOException("too many"); if (batch != null) throw new AssertionError("two at once"); batch = new HashSet<>(up); batch.addAll(gone); begun++; }
        public void end(boolean ok) { if (batch == null) throw new AssertionError("none open"); batch = null; over++; }
        void in(String n) { if (batch == null || !batch.contains(n)) throw new AssertionError(n + " outside its batch"); }
        void step() throws IOException { if (calls++ == failAt) throw new IOException("cut"); }
        public Map<String, SaveSync.Entry> list() throws IOException {
            step(); Map<String, SaveSync.Entry> m = new HashMap<>();
            for (Map.Entry<String, byte[]> e : f.entrySet()) m.put(e.getKey(), new SaveSync.Entry(SaveSync.sha(e.getValue()), 1000));
            return m;
        }
        public byte[] get(String n) throws IOException { step(); if (!f.containsKey(n)) throw new IOException("gone"); return lie ? save(300, 1, 99) : f.get(n); }
        public void put(String n, byte[] b) throws IOException { in(n); step(); f.put(n, b); step(); }      // the second: it arrived, but the answer did not
        public void delete(String n) throws IOException { in(n); step(); f.remove(n); }
    }
    static final class Device implements SaveSync.Local {
        final TreeMap<String, byte[]> f = new TreeMap<>(); final List<byte[]> kept = new ArrayList<>(); String state = ""; final Set<Integer> busy = new HashSet<>(); boolean full, stuck;
        public byte[] read(String n) { return f.get(n); }
        public void write(String n, byte[] b, long when) throws IOException { if (!in) throw new AssertionError("alone"); if (full || stuck) throw new IOException("full"); f.put(n, b); }
        public void delete(String n) { if (!in) throw new AssertionError("alone"); f.remove(n); }
        public void keep(String n, byte[] b, boolean chosen) throws IOException { if (full) throw new IOException("full"); kept.add(b); }
        public boolean busy(int slot) { return busy.contains(slot); }
        public void together(SaveSync.Moves m) throws IOException { if (stopped) throw new IOException("stopped"); in = true; m.go(); in = false; }
        boolean stopped, in;
        public int runs() { return 170; }
        byte[] doubt; public boolean sure(String n, byte[] b) { return b != doubt; }
        public String state() { return state; }
        public void state(String s) { state = s; }
        boolean has(byte[] b) { for (byte[] k : kept) if (Arrays.equals(k, b)) return true; return false; }
    }
    static final String P = "persistentgamedata1.dat", R = "gamestate1.dat", CP = "rep+" + P, CR = "rep+" + R;
    static int asked; static int answer; static SaveSync.Side here, there;
    static final SaveSync.Ask ASK = (slot, h, s) -> { asked++; here = h; there = s; return answer; };
    static final SaveSync.Ask NEVER = (slot, h, s) -> { throw new AssertionError("asked"); };

    static SaveSync.Outcome go(Device d, Steam s, SaveSync.Ask ask) {
        asked = 0;
        try { return SaveSync.run("1", d, s, ask); } catch (IOException e) { return null; }
        finally { if (s.batch != null || s.begun != s.over) throw new AssertionError("a batch left open"); }
    }
    static Device dev(byte[] p, byte[] r) { Device d = new Device(); if (p != null) d.f.put(P, p); if (r != null) d.f.put(R, r); return d; }
    static Steam steam(byte[] p, byte[] r) { Steam d = new Steam(); if (p != null) d.f.put(CP, p); if (r != null) d.f.put(CR, r); return d; }
    static boolean same(Device d, Steam s) { return Arrays.equals(d.f.get(P), s.f.get(CP)) && Arrays.equals(d.f.get(R), s.f.get(CR)); }

    public static void main(String[] a) throws Exception {
        byte[] A = save(10, 3, 1), B = save(12, 4, 2), C = save(12, 5, 3), blank = save(0, 0, 0), poor = save(2, 9, 4);

        // the first time
        { Device d = dev(null, null); Steam s = steam(A, run(1)); go(d, s, NEVER); is("an empty device takes Steam's", Arrays.equals(d.f.get(P), A) && Arrays.equals(d.f.get(R), run(1)), true); }
        { Device d = dev(blank, null); Steam s = steam(A, null); go(d, s, NEVER); is("one just opened too", d.f.get(P) == A, true); }
        { Device d = dev(A, run(1)); Steam s = steam(null, null); go(d, s, NEVER); is("an empty cloud takes the device's", same(d, s) && s.f.size() == 2, true); }
        { Device d = dev(A, null); Steam s = steam(blank, null); go(d, s, NEVER); is("a cloud just opened too", s.f.get(CP) == A, true); }
        { Device d = dev(A, run(1)); Steam s = steam(B, null); answer = SaveSync.LATER; go(d, s, ASK); is("two different ones: asks", asked, 1);
          is("later: nothing moves", d.f.get(P) == A && s.f.get(CP) == B && d.f.get(R) != null, true);
          is("what it shows", here.secrets + " " + here.deaths + " " + here.run + " / " + there.secrets + " " + there.deaths + " " + there.run, "10 3 true / 12 4 false");
          go(d, s, ASK); is("and asks again the next time", asked, 1);
          go(d, s, null); is("with nobody to ask, nothing moves", d.f.get(P) == A && s.f.get(CP) == B, true);
          answer = SaveSync.STEAM; go(d, s, ASK); is("Steam's: the whole of it, run included", same(d, s) && d.f.get(P) == B && !d.f.containsKey(R), true);
          is("and what was here is kept", d.has(A) && d.has(run(1)), true); }
        { Device d = dev(A, run(1)); Steam s = steam(B, run(2)); answer = SaveSync.HERE; go(d, s, ASK); is("the device's", same(d, s) && s.f.get(CP) == A, true); is("and what Steam had is kept here", d.has(B) && d.has(run(2)), true); }
        { Device d = dev(blank, null); Steam s = steam(save(0, 0, 0), null); SaveSync.Outcome o = go(d, s, NEVER); is("nothing in either", o.down + o.up, 0); }

        // afterwards
        { Device d = dev(null, null); Steam s = steam(A, run(1)); go(d, s, NEVER);
          is("nothing new: nothing moves", go(d, s, NEVER).down + go(d, s, NEVER).up, 0);
          d.f.put(P, B); d.f.put(R, run(2)); is("played here", go(d, s, NEVER).up, 1); is("played here: it goes up", same(d, s) && s.f.get(CP) == B, true);
          s.f.put(CP, C); s.f.put(CR, run(3)); is("played on the PC", go(d, s, NEVER).down, 1); is("played on the PC: it comes", same(d, s) && d.f.get(P) == C, true);
          d.f.remove(R); go(d, s, NEVER); is("a run that ended here ends there", s.f.containsKey(CR), false);
          s.f.put(CR, run(4)); go(d, s, NEVER); s.f.remove(CR); go(d, s, NEVER); is("one that ended there ends here", d.f.containsKey(R), false); is("and is kept", d.has(run(4)), true);
          d.f.put(P, B); s.f.put(CR, run(5)); answer = SaveSync.LATER; go(d, s, ASK); is("progress here and a run there: asks, does not mix them", asked, 1);
          answer = SaveSync.HERE; go(d, s, ASK); is("  and one of the two stays whole", same(d, s) && !s.f.containsKey(CR) && s.f.get(CP) == B, true); is("  the other is kept", d.has(run(5)) && d.has(C), true); }

        // what would lose something
        { Device d = dev(null, null); Steam s = steam(A, null); go(d, s, NEVER); s.f.put(CP, poor); answer = SaveSync.LATER; go(d, s, ASK); is("Steam's has fewer secrets than the one here: asks", asked, 1); is("  and nothing moves", d.f.get(P) == A, true); }
        { Device d = dev(null, null); Steam s = steam(A, null); go(d, s, NEVER); d.f.put(P, blank); answer = SaveSync.LATER; go(d, s, ASK); is("one emptied here: asks", asked, 1); answer = SaveSync.HERE; go(d, s, ASK); is("  sent if they say so, and Steam's kept", s.f.get(CP) == blank && d.has(A), true); }
        { Device d = dev(null, null); Steam s = steam(A, null); go(d, s, NEVER); d.f.remove(P); go(d, s, NEVER); is("one that is gone here comes back", d.f.get(P) == A, true); }
        { Device d = dev(null, null); Steam s = steam(A, null); go(d, s, NEVER); s.f.remove(CP); go(d, s, NEVER); is("one that is gone there goes up", s.f.get(CP) == A, true); }
        { Device d = dev(Arrays.copyOf(B, 300), null); Steam s = steam(null, null); go(d, s, NEVER); is("one cut short does not go up", s.f.isEmpty(), true); }
        { Device d = dev(null, null); Steam s = steam(A, null); go(d, s, NEVER); d.f.put(P, Arrays.copyOf(B, 300)); go(d, s, null); is("nor over a good one", s.f.get(CP) == A, true); }
        { Device d = dev(null, null); Steam s = steam(Arrays.copyOf(B, 300), null); go(d, s, NEVER); is("nor does one come down", d.f.isEmpty(), true); }
        { Device d = dev(A, null); Steam s = steam(null, new byte[0]); s.f.put(CP, A); SaveSync.Outcome o = go(d, s, NEVER); is("a run that is not one stays there", d.f.containsKey(R), false); }
        for (byte[] lost : new byte[][] { new byte[0], new byte[54508] }) {          // damaged here: it has not ended
            Device d = dev(null, null); Steam s = steam(A, run(1)); go(d, s, NEVER); d.f.put(R, lost); SaveSync.leave("1", d, s); is("a run lost here is not deleted there", s.f.containsKey(CR) && d.f.get(R) == lost, true);
            go(d, s, NEVER); is("  and with the game closed it comes back", same(d, s) && Arrays.equals(d.f.get(R), run(1)), true);
            d.f.put(R, lost); d.f.put(P, B); go(d, s, null); is("  with other progress: nothing moves", s.f.containsKey(CR) && s.f.get(CP) == A && d.f.get(P) == B, true);
        }
        {   // the progress, with something changed inside though it reads well
            Device d = dev(null, null); Steam s = steam(A, null); go(d, s, NEVER); d.f.put(P, d.doubt = B); SaveSync.Outcome o = go(d, s, NEVER); is("progress in doubt does not go up", s.f.get(CP) == A && d.f.get(P) == B && o.unsure == 1, true);
            SaveSync.leave("1", d, s); is("  nor on leaving", s.f.get(CP) == A, true); d.f.put(R, run(1)); go(d, s, NEVER); is("  nor the run that goes with it", s.f.containsKey(CR), false);
            d.doubt = null; go(d, s, NEVER); is("  once the game has saved it, both", same(d, s), true);
            Steam e = steam(null, null); Device f = dev(B, null); f.doubt = B; go(f, e, NEVER); is("  nor the first time, with nothing there", e.f.isEmpty(), true);
        }
        for (int which : new int[] { SaveSync.STEAM, SaveSync.HERE, SaveSync.LATER }) {      // lost here for good, and Steam still has a run with its progress
            Device d = dev(null, null); Steam s = steam(A, run(1)); go(d, s, NEVER); d.f.put(R, new byte[0]); d.f.put(P, B); answer = which; SaveSync.Outcome o = go(d, s, ASK);
            is("lost here and not in Steam: it asks", asked == 1 && !here.run && there.run, true);
            if (which == SaveSync.STEAM) is("  Steam's: run and progress, and the progress of here is kept", same(d, s) && d.f.get(P) == A && d.has(B), true);
            if (which == SaveSync.HERE) { is("  the one here: the progress goes up, and the run of Steam is kept here", s.f.get(CP) == B && !s.f.containsKey(CR) && d.has(run(1)), true); go(d, s, NEVER); is("  once", s.f.get(CP) == B, true); }
            if (which == SaveSync.LATER) is("  later: nothing moves", s.f.get(CP) == A && s.f.containsKey(CR) && d.f.get(P) == B && o.waiting == 1, true);
        }
        {   // damaged here though it begins well: Steam keeps the good one until the game has said
            Device d = dev(null, null); Steam s = steam(A, run(1)); go(d, s, NEVER); byte[] good = d.f.get(R); d.f.put(R, d.doubt = run(2)); SaveSync.Outcome o = go(d, s, NEVER);
            is("a run in doubt does not go up", s.f.get(CR) == good && d.f.get(R) == d.doubt && o.unsure == 1, true); SaveSync.leave("1", d, s); is("  nor on leaving", s.f.get(CR) == good, true);
            d.f.put(P, B); go(d, s, NEVER); is("  nor its progress", s.f.get(CP) == A && s.f.get(CR) == good, true); d.f.put(R, run(3)); go(d, s, NEVER); is("  the next one that the game saves, yes", same(d, s), true);
            d.f.put(R, d.doubt = run(4)); s.f.put(CR, run(5)); answer = SaveSync.HERE; go(d, s, ASK); is("  both changed and it is chosen: still not", asked == 1 && d.f.get(R) == d.doubt && Arrays.equals(s.f.get(CR), run(5)), true); answer = SaveSync.STEAM; go(d, s, ASK); is("  Steam's, yes", same(d, s) && d.has(run(4)), true);
            d.doubt = d.f.get(R); s.f.put(CR, run(6)); go(d, s, NEVER); is("  only Steam changed: it comes", same(d, s), true);
        }
        {   // the same, the other way: sent damaged by an older version of the app
            byte[] whole = "ISAACNG_GSR0170\0 and all of this".getBytes(StandardCharsets.US_ASCII); Device d = dev(null, null); Steam s = steam(A, whole); go(d, s, NEVER);
            s.f.put(CR, Arrays.copyOf(whole, 20)); SaveSync.Outcome o = go(d, s, NEVER); is("one cut in Steam does not come over the whole one", d.f.get(R) == whole && o.broken == 1, true);
        }
        { Device d = dev(A, new byte[0]); Steam s = steam(null, null); go(d, s, NEVER); is("lost, and there is none there: the progress goes up", s.f.get(CP) == A && !s.f.containsKey(CR), true); }
        { Device d = dev(A, null); Steam s = steam(B, null); s.lie = true; answer = SaveSync.STEAM; go(d, s, ASK); is("something else than what the list says is not taken", d.f.get(P) == A, true); }
        { Device d = dev(A, null); Steam s = steam(B, null); d.full = true; answer = SaveSync.STEAM; go(d, s, ASK); is("no room to keep it: nothing moves", d.f.get(P) == A && s.f.get(CP) == B, true); answer = SaveSync.HERE; go(d, s, ASK); is("  neither way", s.f.get(CP) == B, true); }
        { Device d = dev(null, null); d.busy.add(1); Steam s = steam(A, null); go(d, s, NEVER); is("an older save waiting for the game: that slot waits", d.f.isEmpty() && s.f.get(CP) == A, true); }

        // with the game open: only up
        { Device d = dev(null, null); Steam s = steam(A, null); go(d, s, NEVER); s.f.put(CP, B); is("leaving: nothing comes down", SaveSync.leave("1", d, s).down, 0); is("  really", d.f.get(P) == A, true);
          d.f.put(P, C); is("  and nothing goes over what is new there", SaveSync.leave("1", d, s).waiting, 1); is("  really", s.f.get(CP) == B, true); }
        { Device d = dev(null, null); Steam s = steam(A, null); go(d, s, NEVER); d.f.put(P, B); d.f.put(R, run(1)); is("leaving: up", SaveSync.leave("1", d, s).up, 1); is("  really", same(d, s), true); }
        { Device d = dev(A, null); Steam s = steam(null, null); is("leaving before the first time: up if there is nothing there", SaveSync.leave("1", d, s).up, 1); }

        { Device d = dev(null, null); Steam s = steam(A, null); SaveSync.leave("1", d, s); is("leaving before the first time: nothing comes down", d.f.isEmpty(), true); }

        { Device d = dev(null, null); Steam s = steam(A, null); go(d, s, NEVER); d.f.put(P, B); s.taken = true; is("another device is sending", go(d, s, NEVER), null); is("  nothing has moved", s.f.get(CP) == A && d.f.get(P) == B, true); s.taken = false; go(d, s, NEVER); is("  and later it goes", s.f.get(CP) == B, true); }

        // cut in the middle: the next time it goes on the same way
        { Device d = dev(null, null); Steam s = steam(A, null); go(d, s, NEVER); d.f.put(P, B); s.calls = 0; s.failAt = 1; int n = 0; while (go(d, s, NEVER) == null) { s.calls = 0; s.failAt = ++n > 2 ? -1 : 1; } is("cut while sending", s.f.get(CP) == B && d.f.get(P) == B, true);
          d.f.put(P, C); s.calls = 0; s.failAt = 2; go(d, s, NEVER); s.failAt = -1; go(d, s, NEVER); is("cut before the cloud has it", same(d, s) && d.f.get(P) == C, true); }
        { Device d = dev(null, null); Steam s = steam(A, null); go(d, s, NEVER); s.f.put(CP, B); d.stuck = true; go(d, s, NEVER); d.stuck = false; go(d, s, NEVER); is("cut while writing here", same(d, s) && d.f.get(P) == B, true); }

        { Device d = dev(null, null); is("news: before the first time, none without saves", SaveSync.news("1", d), false); d.f.put(P, A); is("news: with one", SaveSync.news("1", d), true);
          Steam s = steam(null, null); go(d, s, NEVER); is("news: sent", SaveSync.news("1", d), false); is("news: for another account", SaveSync.news("2", d), true); d.f.put(R, run(1)); is("news: a run", SaveSync.news("1", d), true); go(d, s, NEVER); d.f.remove(R); is("news: it ended", SaveSync.news("1", d), true); }

        { Device d = dev(null, null); Steam s = steam(A, null); go(d, s, NEVER); s.f.put(CP, B); s.f.put(CR, run(1)); d.stopped = true; go(d, s, NEVER); is("told to stop: neither of the two files", d.f.get(P) == A && !d.f.containsKey(R), true); }
        { Device d = dev(A, null); Steam s = steam(B, null); answer = SaveSync.LATER; go(d, s, ASK); String was = here.what + there.what; go(d, s, ASK); is("the same question has the same name", here.what + there.what, was); s.f.put(CP, C); go(d, s, ASK); is("and another one, another", (here.what + there.what).equals(was), false); }

        // a run of a newer version of the game: the one here would not see it, and it would look as if it had ended
        { byte[] newer = "ISAACNG_GSR0171\0 on the PC".getBytes(StandardCharsets.US_ASCII), older = "ISAACNG_GSR0169\0 before".getBytes(StandardCharsets.US_ASCII);
          Device d = dev(null, null); Steam s = steam(A, newer); SaveSync.Outcome o = go(d, s, NEVER); is("a newer run does not come", d.f.isEmpty(), true); is("  and it is said", o.newer, 1);
          d.f.put(P, C); go(d, s, NEVER); is("  nor is it taken away from there", s.f.get(CR) == newer && s.f.get(CP) == A, true);
          s.f.remove(CR); answer = SaveSync.HERE; go(d, s, ASK); is("  once it is over, all goes on", same(d, s) && s.f.get(CP) == C, true);
          s.f.put(CR, newer); SaveSync.leave("1", d, s); d.f.put(P, A); SaveSync.leave("1", d, s); is("  leaving, neither", s.f.get(CR) == newer && s.f.get(CP) == C, true);
          s.f.put(CR, older); d.f.put(P, C); go(d, s, NEVER); is("an older one does", d.f.get(R) == older, true); }

        { Device d = dev(null, null); Steam s = steam(A, run(1)); go(d, s, NEVER); is("a run that comes is kept too: here it may not open", d.has(run(1)), true); }

        // accounts, and the other two saves
        { Device d = dev(null, null); Steam s = steam(A, null); go(d, s, NEVER); Steam other = steam(B, null); asked = 0; answer = SaveSync.LATER; SaveSync.run("2", d, other, ASK); is("another account starts again: asks", asked, 1); is("  nothing of one in the other", other.f.get(CP) == B, true); }
        { Device d = new Device(); d.f.put("persistentgamedata2.dat", A); Steam s = new Steam(); s.f.put("rep+persistentgamedata3.dat", B); s.f.put("ab_persistentgamedata1.dat", C); s.f.put("rep_persistentgamedata1.dat", C); go(d, s, NEVER);
          is("each in its place", s.f.get("rep+persistentgamedata2.dat") == A && d.f.get("persistentgamedata3.dat") == B && !d.f.containsKey(P) && s.f.size() == 4, true); }
        { Device d = dev(null, null); Steam s = steam(A, null); go(d, s, NEVER); for (String junk : new String[] { "", "\0\0", "x y z\n\n1 2", d.state.substring(0, d.state.length() / 2) }) { Device e = dev(A, null); e.state = junk; go(e, s, NEVER); is("notes that cannot be read", e.f.get(P) == A && s.f.get(CP) == A, true); } }

        for (int i = 0; i < 4000; i++) fuzz(i);
        System.out.println(bad == 0 ? "good  SaveSyncTest, " + done + " checks" : bad + " BAD in SaveSyncTest");
        System.exit(bad == 0 ? 0 : 1);
    }

    /** Two devices and a PC take turns, with the connection failing anywhere and any answer: nothing played is lost. */
    static void fuzz(int seed) {
        Random x = new Random(seed);
        Steam s = new Steam(); Device[] d = { new Device(), new Device() };
        Map<String, String> from = new HashMap<>();                       // what each save was before the last game: sha, sha
        Set<String> all = new LinkedHashSet<>(); int id = 0;
        for (int turn = 0; turn < 25; turn++) {
            int who = x.nextInt(3);
            Map<String, byte[]> f = who == 2 ? s.f : d[who].f; String p = who == 2 ? CP : P, r = who == 2 ? CR : R;
            if (x.nextInt(3) > 0) {
                byte[] was = f.get(p); int[] had = was == null ? new int[] { 0, 0 } : SaveSync.look(was);
                byte[] now = save(Math.min(600, had[0] + x.nextInt(3)), had[1] + 1, ++id); String h = SaveSync.sha(now);
                if (was != null) from.put(h, SaveSync.sha(was));
                f.put(p, now); all.add(h);
                if (x.nextBoolean()) f.put(r, run(id)); else f.remove(r);
            }
            if (who < 2) {
                s.calls = 0; s.failAt = x.nextInt(3) == 0 ? x.nextInt(10) : -1;
                boolean leaving = x.nextInt(3) == 0;
                try { if (leaving) SaveSync.leave("1", d[who], s); else SaveSync.run("1", d[who], s, (slot, h, t) -> x.nextInt(3)); } catch (IOException cut) { /* as in life */ }
                s.failAt = -1;
            }
            Set<String> live = new HashSet<>();
            for (Map<String, byte[]> m : Arrays.asList(s.f, d[0].f, d[1].f)) for (Map.Entry<String, byte[]> e : m.entrySet()) if (e.getKey().endsWith(P)) follow(from, live, e.getValue());
            for (Device k : d) for (byte[] b : k.kept) follow(from, live, b);
            for (String h : all) if (!live.contains(h)) { bad++; System.out.println("BAD  lost, seed " + seed + ", turn " + turn); return; }
        }
        // and with the connection back, everything ends the same
        try { for (int i = 0; i < 2; i++) for (Device k : d) SaveSync.run("1", k, s, (slot, h, t) -> SaveSync.STEAM); } catch (IOException e) { bad++; System.out.println("BAD  " + e); return; }
        done++; if (!same(d[0], s) || !same(d[1], s)) { bad++; System.out.println("BAD  not the same at the end, seed " + seed); }
    }
    static void follow(Map<String, String> from, Set<String> live, byte[] b) { for (String h = SaveSync.sha(b); h != null && live.add(h); h = from.get(h)) { } }
}
