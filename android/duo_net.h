/* TboiDroid Duo, Copyright (C) 2026 espi0207 <https://github.com/espi0207/tboidroid-duo>
 * SPDX-License-Identifier: GPL-3.0-only */
/* TboiDroid Duo: playing together without Steam (duo_net.c). */
#ifndef DUO_NET_H
#define DUO_NET_H
#include <stdint.h>
#include <stddef.h>
uint32_t duo_net_interface(uint32_t slot);                 /* the object for one of the game's Steam accessors, or 0 */
void duo_net_setup(const char *dir, const char *name);     /* where the player's number is kept, and their name */
void duo_net_version(uint32_t v);                          /* the app's number, which all have to share; 0, as on the PC: it is not said and anybody will do */
/* For friends who are not on the same network (Together.java): */
void duo_net_stun(const char *servers);                    /* "a.b.c.d:port a.b.c.d:port": who tells us our address outside; "": nobody asks */
void duo_net_far(const char *places);                      /* where friends keep a room, "a.b.c.d:port[*]#key", to look there too */
void duo_net_punch(const char *places);                    /* where somebody wants to come in from */
int duo_net_in_room(void);
int duo_net_status(char *out, size_t cap);                 /* "- | host | guest", players, can come in, looking for rooms, our address outside or "-" (with a * if each one sees another), the same for everyone (0, 1; -1 not known), the public key of the room, or "-", another version of this heard next door, somebody has a newer version of the app, somebody has an older one, and whose it is if it is known */
#endif
