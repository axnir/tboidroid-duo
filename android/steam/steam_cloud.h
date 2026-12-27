/* TboiDroid Duo, Copyright (C) 2026 espi0207 <https://github.com/espi0207/tboidroid-duo>
 * SPDX-License-Identifier: GPL-3.0-only */
#pragma once
/* The game's files in the account's Steam Cloud, one session at a time. What goes where is SaveSync.java's business. */
#include <stddef.h>
#include <stdint.h>
#include "cm/native_steamcm.h"
enum { STEAM_CLOUD_OPEN = 0, STEAM_CLOUD_NO_NET = 1, STEAM_CLOUD_SIGN_IN_AGAIN = 2, STEAM_CLOUD_NOT_OWNED = 3 };
/* STEAM_CLOUD_OPEN: until steam_cloud_close, by this same thread, nobody else in the process talks to Steam. */
int steam_cloud_open(uint32_t app, uint64_t account, const char *token);
/* How many there are, all of them in *list (good until the next one), or -1. */
int steam_cloud_list(const isaac_cloud_file **list);
/* 0 or -1. get: the bytes, good until the next call. */
int steam_cloud_get(const char *name, const uint8_t **bytes, size_t *len);
int steam_cloud_put(const char *name, const void *bytes, size_t len);
int steam_cloud_delete(const char *name);
void steam_cloud_close(void);
