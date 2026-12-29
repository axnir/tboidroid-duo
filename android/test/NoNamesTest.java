/* TboiDroid Duo, Copyright (C) 2026 espi0207 <https://github.com/espi0207/tboidroid-duo>
 * SPDX-License-Identifier: GPL-3.0-only */
package org.tboi.recomp;

public final class NoNamesTest {
    static void is(String a, String b) { if (!a.equals(b)) throw new AssertionError("\n<" + a + "> and not\n<" + b + ">"); }
    public static void main(String[] x) {
        // the lines as they are in the log, with a name that says who it is; [1821847448] is the account of 11000016c972f98
        String t = "I/IsaacRecomp(1): [ 1580.8] [net] player 11000010c579a11, A54 de Ana Gil\n"
                + "I/IsaacRecomp(1): [ 2.8] [net] Bob (the 1st) (11000016c972f98) comes in, 2 players\n"
                + "[odsa] [INFO] - [Frame 0] Received Save Data message from user Bob (the 1st) [1821847448]\r\n"
                + "[odsa] [INFO] - [Frame: 0] Adding remote player, UserID = 1821847448, device ID = 17825793 \n"
                + "[odsa] [INFO] - [Frame 0] User 1821847448 () joined lobby 851649344\n"
                + "[odsa] [INFO] - Local user ID = 207067665\n[odsa] [INFO] - Shared save user ID = 0\n"
                + "[odsa] [INFO] - [Frame 9] NetDesyncHandler::RemoveUser() Removing user \"Bob \"B\" x\" 1821847448\n"
                + "[odsa] [INFO] - NetManager::on_lobby_user_modified() :: 1 :: User: \"A54 de Ana Gil\" 207067665 \n"
                + "Steam 76561199782113176, in /data/A54 de Ana Gil/x\n";
        is(NoNames.hide(t, "A54 de Ana Gil"), "I/IsaacRecomp(1): [ 1580.8] [net] player #1, (name)\n"
                + "I/IsaacRecomp(1): [ 2.8] [net] (name) (#2) comes in, 2 players\n"
                + "[odsa] [INFO] - [Frame 0] Received Save Data message from user (name) [#2]\r\n"
                + "[odsa] [INFO] - [Frame: 0] Adding remote player, UserID = #2, device ID = 17825793 \n"
                + "[odsa] [INFO] - [Frame 0] User #2 () joined lobby 851649344\n"
                + "[odsa] [INFO] - Local user ID = #1\n[odsa] [INFO] - Shared save user ID = 0\n"
                + "[odsa] [INFO] - [Frame 9] NetDesyncHandler::RemoveUser() Removing user \"(name)\" #2\n"
                + "[odsa] [INFO] - NetManager::on_lobby_user_modified() :: 1 :: User: \"(name)\" #1 \n"
                + "Steam #2, in /data/(name)/x\n");
        // the player's line may be gone already (the log keeps the last ones): the game's own lines are enough
        is(NoNames.hide("message from user Eve [55512345]\nUserID = 55512345\n", ""), "message from user (name) [#1]\nUserID = #1\n");
        // a name that is also a word of the log does not spoil it, and a sign of regular expressions is only a sign
        is(NoNames.hide("I/IsaacRecomp: Isaac isaac.code game\n[net] player 11000010c579a11, Isaac\n", "Isaac"), "I/IsaacRecomp: Isaac isaac.code game\n[net] player #1, (name)\n");
        is(NoNames.hide("Marta, Martalog marta\n", "Marta"), "(name), Martalog marta\n"); is(NoNames.hide("a game of the game\n", "game"), "a game of the game\n");
        is(NoNames.hide("in a.b$ (x\n", "a.b$ (x"), "in (name)\n"); is(NoNames.hide("dump 0x1821847448 fps 58.9 err 404\n", null), "dump 0x1821847448 fps 58.9 err 404\n");
        StringBuilder b = new StringBuilder(); for (int i = 0; i < 60000; i++) b.append("[isaac][gl] draw 31 of 1821847448 \"x\" (y) user\n"); long a = System.nanoTime(); NoNames.hide(b.toString(), "Ana"); if (System.nanoTime() - a > 3e9) throw new AssertionError("slow");
        System.out.println("NoNamesTest: ok");
    }
}
