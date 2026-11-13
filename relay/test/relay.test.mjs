// node --test relay/test: the relay against a stand-in key store and a stand-in Apple, with a real P-256 key.
import test from "node:test";
import assert from "node:assert";
import relay from "../src/index.js";

const { privateKey } = await crypto.subtle.generateKey({ name: "ECDSA", namedCurve: "P-256" }, true, ["sign"]);
const pkcs8 = Buffer.from(await crypto.subtle.exportKey("pkcs8", privateKey)).toString("base64");

function env() {
  const kv = new Map();
  return {
    DEVICES: { get: async (k) => kv.get(k) ?? null, put: async (k, v) => kv.set(k, v), delete: async (k) => kv.delete(k) },
    APNS_KEY: `-----BEGIN PRIVATE KEY-----\n${pkcs8}\n-----END PRIVATE KEY-----`, APNS_KEY_ID: "KEY", APNS_TEAM_ID: "TEAM", APNS_TOPIC: "app.marumaru",
  };
}

const sent = [];
globalThis.fetch = async (url, init) => { sent.push({ url, init }); return new Response(null, { status: url.includes("gone") ? 410 : 200 }); };

test("register, then a Web Push wakes the device with only the account id", async () => {
  const e = env();
  const reg = await relay.fetch(new Request("https://r/register", { method: "POST", body: JSON.stringify({ token: "ab".repeat(32) }) }), e);
  const { device } = await reg.json();
  const r = await relay.fetch(new Request(`https://r/push/${device}/acct1`, { method: "POST", body: "encrypted bytes" }), e);
  assert.equal(r.status, 201);
  const call = sent.at(-1);
  assert.match(call.url, /api\.push\.apple\.com\/3\/device\/(ab){32}$/);
  assert.match(call.init.headers.authorization, /^bearer [\w-]+\.[\w-]+\.[\w-]+$/);
  const body = JSON.parse(call.init.body);
  assert.equal(body.account, "acct1");
  assert.equal(body.aps["mutable-content"], 1);
  assert.ok(!call.init.body.includes("encrypted bytes"), "the server's payload is never passed on");
});

test("Matrix gateway: discovery, and unknown pushkeys rejected", async () => {
  const e = env();
  const g = await relay.fetch(new Request("https://r/_matrix/push/v1/notify"), e);
  assert.deepEqual(await g.json(), { unifiedpush: { gateway: "matrix" } });
  const n = await relay.fetch(new Request("https://r/_matrix/push/v1/notify", { method: "POST", body: JSON.stringify({ notification: { devices: [{ pushkey: "https://r/push/nosuchdevice123/acct" }] } }) }), e);
  assert.deepEqual((await n.json()).rejected, ["https://r/push/nosuchdevice123/acct"]);
});

test("bad registrations and paths are refused", async () => {
  const e = env();
  assert.equal((await relay.fetch(new Request("https://r/register", { method: "POST", body: "{}" }), e)).status, 400);
  assert.equal((await relay.fetch(new Request("https://r/push/../x", { method: "POST" }), e)).status, 404);
});

test("Matrix: the room id (not content) is passed on", async () => {
  const e = env();
  const { device } = await (await relay.fetch(new Request("https://r/register", { method: "POST", body: JSON.stringify({ token: "cd".repeat(32) }) }), e)).json();
  const n = await relay.fetch(new Request("https://r/_matrix/push/v1/notify", { method: "POST", body: JSON.stringify({ notification: { room_id: "!abc:matrix.org", event_id: "$e", devices: [{ pushkey: `https://r/push/${device}/acct2` }] } }) }), e);
  assert.deepEqual((await n.json()).rejected, []);
  const body = JSON.parse(sent.at(-1).init.body);
  assert.equal(body.room, "!abc:matrix.org");
  assert.equal(body.account, "acct2");
});
