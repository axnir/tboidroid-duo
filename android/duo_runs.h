/* TboiDroid Duo, Copyright (C) 2026 espi0207 <https://github.com/espi0207/tboidroid-duo>
 * SPDX-License-Identifier: GPL-3.0-only
 * The game throws away a run that it cannot read, and says so in its log. From each line, the save (1 to 3) whose run has
 * just been thrown away, or 0; 4 to 6 if it was because the file is damaged. Runs.java puts it back. test/duo_runs_test.c tries it. */
#ifndef DUO_RUNS_H
#define DUO_RUNS_H
#include <string.h>

static int runs_thrown(const char *line, int *slot) {
    static const char loading[] = "Loading GameState ";
    const char *at = strstr(line, loading);
    if (at) { char c = at[sizeof loading - 1]; *slot = c >= '1' && c <= '3' ? c - '0' : 0; return 0; }
    if (!*slot) return 0;
    if (strstr(line, "Failed to read player data from gamestate")) return *slot;
    return strstr(line, "GameState header is incorrect") || (strstr(line, "GameState File ") && strstr(line, "Checksum invalid")) ? *slot + 3 : 0;
}
#endif
