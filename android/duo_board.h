/* TboiDroid Duo, Copyright (C) 2026 espi0207 <https://github.com/espi0207/tboidroid-duo>
 * SPDX-License-Identifier: GPL-3.0-only */
/* The daily run's tables, kept in the device: only the player's own runs. Nothing goes to Steam's, and nothing comes from them. */
#ifndef DUO_BOARD_H
#define DUO_BOARD_H
#include <stdint.h>
#include <stddef.h>
#define BOARD_DETAILS 64
#define BOARD_NAME 128
#define BOARDS 512
typedef struct { char name[BOARD_NAME]; int32_t sort, show, has, score, n, details[BOARD_DETAILS]; } board;
int board_find(const char *name, int sort, int show);      /* its number from 1, made if it is new; 0: the name is no good. sort 1: the least is the best; 2: the most */
const board *board_of(uint64_t h);                         /* or NULL */
int board_put(uint64_t h, int force, int32_t score, const int32_t *details, int n);   /* 1 it is the best one now, 0 it was not, -1 no such table */
void board_open(const char *path);                         /* the file they are kept in; read now, written with each new best */
#endif
