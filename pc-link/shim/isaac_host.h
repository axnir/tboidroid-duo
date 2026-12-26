/* TboiDroid Duo, Copyright (C) 2026 espi0207 <https://github.com/espi0207/tboidroid-duo>
 * SPDX-License-Identifier: GPL-3.0-only */
/* What duo_net.c takes from the Android port, for the game's own PC program: here its memory is this one. */
#ifndef LINK_HOST_H
#define LINK_HOST_H
#include <stdint.h>
#include <stddef.h>
typedef struct { uint32_t EAX, EDX, ECX, ESP, EIP; } CpuState;
static inline void *isaac_g(uint32_t a) { return (void *)(uintptr_t)a; }
static inline uint32_t isaac_r32(uint32_t a) { return *(volatile uint32_t *)(uintptr_t)a; }
static inline void isaac_w32(uint32_t a, uint32_t v) { *(volatile uint32_t *)(uintptr_t)a = v; }
static inline uint32_t isaac_arg(CpuState *s, unsigned n) { return isaac_r32(s->ESP + 4u + 4u * n); }
uint32_t isaac_guest_alloc(uint32_t n);
extern uint32_t link_moved;                               /* how far from where it was made to be has Windows put the game */
uint32_t link_made_at(uint32_t a);                        /* a place in the game, by the number it has in v1.9.7.20, which is how they are written */
#define ISAAC_MADE_AT(a) link_made_at(a)
void isaac_log(const char *f, ...) __attribute__((format(gnu_printf, 1, 2)));
#endif
