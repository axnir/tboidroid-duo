/* TboiDroid Duo, Copyright (C) 2026 espi0207 <https://github.com/espi0207/tboidroid-duo>
 * SPDX-License-Identifier: GPL-3.0-only */
/* TboiDroid Duo: where two consoles that are far apart find each other. A Cloudflare Worker.
 *
 * Every console has a code. While its player keeps a room open it says, every few seconds, "I am at this address"; a
 * console that has the code of a friend asks for it, and is told to the friend too, so that both can send to each other at
 * once and their routers let them in. From there on they play directly: nothing of the game comes through here.
 *
 * What is kept: for each code, an address, the public key of the room and the addresses of who asked, in memory, for a few
 * seconds. Nothing is written down. A code is made from a key only its console has, so nobody can stand in for somebody
 * else; and as the room's public key goes with its address, nobody on the way between the two consoles can either.
 *
 * Each address on the internet gets so many requests a minute (LIMIT, in wrangler.jsonc). */
import { DurableObject } from "cloudflare:workers";

const ALPHABET = "23456789ABCDEFGHJKLMNPQRSTUVWXYZ", ROOM_MS = 12000, GUEST_MS = 12000, GUESTS = 8, FRIENDS = 16;
const CODE = /^[2-9A-HJ-NP-Z]{8}$/, PUBLIC = /^[0-9a-f]{64}$/;

/** The code of a key: the first 40 bits of its SHA-256, five at a time. */
export async function codeOf(key) {
  const h = new Uint8Array(await crypto.subtle.digest("SHA-256", new TextEncoder().encode(key)));
  let n = 0n;
  for (let i = 0; i < 5; i++) n = (n << 8n) | BigInt(h[i]);
  let s = "";
  for (let i = 7; i >= 0; i--) s += ALPHABET[Number((n >> BigInt(i * 5)) & 31n)];
  return s;
}

/** "a.b.c.d:port", public, and not far from where the request itself comes from (127: a trial at home): nobody gives
 *  somebody else's. A * after it: that network shows another port to each one.
 *  What this cannot see: a request that comes over IPv6 says nothing about the IPv4 address in it. Who has a friend's code could
 *  give another one's there, and that friend's device would knock at it, some 70 small packets a second, for a minute at most. */
export function goodAddress(at, from) {
  const m = /^(\d{1,3})\.(\d{1,3})\.(\d{1,3})\.(\d{1,3}):(\d{1,5})\*?$/.exec(at || "");
  if (!m) return false;
  const [a, b, c, d, port] = m.slice(1).map(Number);
  if (a > 223 || b > 255 || c > 255 || d > 255 || port < 1024 || port > 65535) return false;
  if (a === 0 || a === 10 || a === 127 || (a === 100 && b >= 64 && b < 128) || (a === 169 && b === 254) || (a === 172 && b >= 16 && b < 32) || (a === 192 && b === 168)) return false;
  const f = /^(\d+)\.(\d+)\.\d+\.\d+$/.exec(from || "");
  return !f || f[1] === "127" || (Number(f[1]) === a && Number(f[2]) === b);
}

export class Meeting extends DurableObject {
  room = null;
  guests = new Map();
  host(at, pub) {
    const now = Date.now();
    this.room = at ? { at, pub, t: now } : null;
    for (const [g, t] of this.guests) if (now - t > GUEST_MS) this.guests.delete(g);
    return at ? [...this.guests.keys()] : [];
  }
  guest(at) {
    const now = Date.now();
    if (!this.room || now - this.room.t > ROOM_MS) return null;
    if (this.guests.has(at) || this.guests.size < GUESTS) this.guests.set(at, now);
    return this.room.at + "#" + this.room.pub;
  }
}

const json = (o, status = 200) => new Response(JSON.stringify(o), { status, headers: { "content-type": "application/json", "cache-control": "no-store" } });

export default {
  async fetch(request, env) {
    const path = new URL(request.url).pathname;
    if (request.method === "POST" && /^\/[01]\/(host|find)$/.test(path)) return json({ error: "update" }, 410);      // a version that is not served any more: from 0.3.0 the app says so
    if (request.method !== "POST" || (path !== "/2/host" && path !== "/2/find")) return new Response("TboiDroid Duo: where far friends meet. https://github.com/espi0207/tboidroid-duo\n", { status: path === "/" ? 200 : 404 });
    const from = request.headers.get("cf-connecting-ip");
    if (env.LIMIT && !(await env.LIMIT.limit({ key: from || "?" })).success) return json({ error: "too many" }, 429);
    if (Number(request.headers.get("content-length")) > 2000) return json({ error: "what" }, 400);
    let q;
    try { const t = await request.text(); if (t.length > 2000) throw 0; q = JSON.parse(t); if (!q || typeof q !== "object") throw 0; } catch { return json({ error: "what" }, 400); }
    const meeting = c => env.MEETING.get(env.MEETING.idFromName(c));
    if (path === "/2/host") {
      if (typeof q.key !== "string" || q.key.length < 32 || q.key.length > 128) return json({ error: "key" }, 400);
      if (q.at !== "" && !goodAddress(q.at, from)) return json({ error: "address" }, 400);          // "": the room is closed
      if (q.at !== "" && !PUBLIC.test(q.pub)) return json({ error: "pub" }, 400);
      return json({ guests: await meeting(await codeOf(q.key)).host(q.at, q.pub) });
    }
    if (!goodAddress(q.at, from) || !Array.isArray(q.codes)) return json({ error: "address" }, 400);
    const codes = [...new Set(q.codes.slice(0, 64))].filter(c => typeof c === "string" && CODE.test(c)).slice(0, FRIENDS);
    return json({ rooms: (await Promise.all(codes.map(c => meeting(c).guest(q.at)))).filter(Boolean) });
  },
};
