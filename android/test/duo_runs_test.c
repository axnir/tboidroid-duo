/* TboiDroid Duo, Copyright (C) 2026 espi0207 <https://github.com/espi0207/tboidroid-duo>
 * SPDX-License-Identifier: GPL-3.0-only
 * duo_runs.h, with the lines of the game: a run of the PC with a character of a mod, opened without it. */
#include <stdio.h>
#include "duo_runs.h"
static int bad, slot;
static void is(const char *line, int want) { int got = runs_thrown(line, &slot); if (got != want) { bad++; printf("BAD  %s: %d, not %d\n", line, got, want); } }
int main(void) {
    is("[odsa] [ERROR] - Failed to read player data from gamestate ", 0);           /* it does not say which */
    is("[odsa] [INFO] - Loading GameState 1 from local folder!", 0);
    is("[odsa] [INFO] - GameState Version Loaded: 169", 0);
    is("[odsa] [ERROR] - Failed to read player data from gamestate ", 1);
    is("[odsa] [INFO] - Loading GameState 1 from local folder!", 0);
    is("[odsa] [INFO] - No Repentance save found! (./Documents/persistentgamedata2.dat)", 0);
    is("[odsa] [INFO] - Loading GameState 2 from local folder!", 0);
    is("[odsa] [INFO] - Loading GameState 3 from local folder!", 0);
    is("[odsa] [ERROR] - Failed to read player data from gamestate ", 3);
    is("[odsa] [INFO] - Loading GameState 9", 0); is("Failed to read player data from gamestate", 0);
    is("Loading GameState ", 0); is("Failed to read player data from gamestate", 0); is("", 0);
    /* damaged: 4 to 6, the copy made on opening is of the same damaged file */
    is("[odsa] [INFO] - Loading GameState 1 from local folder!", 0);
    is("[odsa] [WARN] - GameState header is incorrect (0 != 171).", 4);
    is("[odsa] [INFO] - Loading GameState 3 from local folder!", 0);
    is("[odsa] [INFO] - [warn] GameState File ./Documents/My Games/Binding of Isaac Repentance+/gamestate3.dat: Checksum invalid!", 6);
    is("[odsa] [INFO] - [warn] PersistentGameData checksum invalid!", 0);
    is("[odsa] [INFO] - Loading GameState 9", 0); is("GameState header is incorrect", 0);
    puts(bad ? "duo_runs_test: BAD" : "duo_runs_test: ok"); return bad != 0;
}
