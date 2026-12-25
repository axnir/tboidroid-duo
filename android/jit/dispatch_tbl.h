/* TboiDroid Duo, Copyright (C) 2026 espi0207 <https://github.com/espi0207/tboidroid-duo>
 * SPDX-License-Identifier: GPL-3.0-only */
/* TboiDroid Duo: what the port's sources expect from the table of the game's functions, here given by jit_dispatch.c. */
#ifndef DISPATCH_TBL_H
#define DISPATCH_TBL_H
#include <stdint.h>
#include "recomp_state.h"
#include "recomp_rt.h"
#define G_TEXT_LO 0x00401000u
#define G_TEXT_HI 0x00b3a014u
#define G_NDISPATCH jit_functions()
uint32_t jit_functions(void);
int isaac_lifted_dispatch(uint32_t va, CpuState *restrict cpu);
int isaac_lifted_dispatch_cached(uint32_t va, CpuState *restrict cpu);
int isaac_dispatch_return(uint32_t va, CpuState *restrict cpu);
void isaac_guest_call(uint32_t va, CpuState *restrict cpu);
void isaac_guest_longjmp(CpuState *restrict cpu);
#endif
