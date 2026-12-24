// TboiDroid Duo, Copyright (C) 2026 espi0207 <https://github.com/espi0207/tboidroid-duo>
// SPDX-License-Identifier: GPL-3.0-only
// node test.mjs <address of the worker>: the ways in, right and wrong
import assert from "node:assert/strict";
const B = process.argv[2], post = async (p, o) => { const r = await fetch(B + p, { method: "POST", body: typeof o === "string" ? o : JSON.stringify(o) }); return [r.status, await r.json()]; };
const key = "k".repeat(40), other = "z".repeat(40), at = process.argv[3] || "203.0.113.5:28420", me = process.argv[4] || "203.0.113.9:40000";
const pub = "ab".repeat(32);
const { createHash } = await import("node:crypto"), A = "23456789ABCDEFGHJKLMNPQRSTUVWXYZ";
const code = k => { let n = 0n; for (const b of createHash("sha256").update(k).digest().subarray(0, 5)) n = n << 8n | BigInt(b); return [7, 6, 5, 4, 3, 2, 1, 0].map(i => A[Number(n >> BigInt(i * 5) & 31n)]).join(""); };
assert.deepEqual(await post("/2/find", { codes: [code(key)], at: me }), [200, { rooms: [] }]);
assert.deepEqual(await post("/2/host", { key, at, pub }), [200, { guests: [] }]);
assert.deepEqual(await post("/2/find", { codes: [code(key), code(other), "no", 7], at: me }), [200, { rooms: [at + "#" + pub] }]);
assert.deepEqual(await post("/2/host", { key, at, pub }), [200, { guests: [me] }]);
assert.deepEqual(await post("/2/host", { key: other, at, pub }), [200, { guests: [] }]);
for (const bad of ["10.0.0.1:5000", "203.0.113.5", "203.0.113.5:80", "300.1.1.1:5000", "8.8.8.8:70000", 5, null]) assert.equal((await post("/2/host", { key, at: bad, pub }))[0], 400, String(bad));
assert.deepEqual(await post("/2/host", { key: other, at: at + "*", pub }), [200, { guests: [] }]);
assert.deepEqual(await post("/2/find", { codes: [code(other)], at: me + "*" }), [200, { rooms: [at + "*#" + pub] }]);
assert.deepEqual(await post("/2/host", { key: other, at: "" }), [200, { guests: [] }]);
assert.equal((await post("/2/host", { key: "short", at, pub }))[0], 400);
assert.equal((await post("/2/find", "{nope"))[0], 400);
for (const bad of [undefined, "", "AB".repeat(32), "ab".repeat(31), 5, pub + "\n"]) assert.equal((await post("/2/host", { key, at, pub: bad }))[0], 400, String(bad));
for (const bad of ["null", "5", "[]", JSON.stringify({ codes: "x", at: me }), JSON.stringify({ codes: [{}, null, ["A"]], at: "x" }), "x".repeat(3000)]) assert.equal((await post("/2/find", bad))[0], 400, bad.slice(0, 30));
assert.equal((await fetch(B + "/1/host", { method: "POST", body: "{}" })).status, 410);
assert.equal((await fetch(B + "/9/host", { method: "POST", body: "{}" })).status, 404);
assert.deepEqual(await post("/2/host", { key, at: "" }), [200, { guests: [] }]);
assert.deepEqual(await post("/2/find", { codes: [code(key)], at: me }), [200, { rooms: [] }]);
console.log("good; the code of the test key is", code(key));
