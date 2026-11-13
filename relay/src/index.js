// MaruMaru push relay (iOS): turns a server's push into an Apple wake-up for the app's Notification Service Extension.
//
// - POST /register {"token": "<APNs device token hex>"}  ->  {"device": "<id>"}  (the app, once per install or token change)
// - POST /push/<device>/<account>   Web Push from Mastodon or Misskey (body encrypted; never read or kept)
// - POST /_matrix/push/v1/notify    Matrix push gateway; each device's pushkey is a /push/<device>/<account> URL
//
// It holds only device id -> APNs token. It never sees login tokens, and payloads are dropped: the wake-up carries just
// the account's id, and the extension asks the account's own server what's new.

const enc = new TextEncoder();

function b64url(bytes) {
  let s = "";
  for (const b of new Uint8Array(bytes)) s += String.fromCharCode(b);
  return btoa(s).replace(/\+/g, "-").replace(/\//g, "_").replace(/=+$/, "");
}

function randomId() {
  return b64url(crypto.getRandomValues(new Uint8Array(16)));
}

/** Apple's provider token (ES256 JWT), reused for 50 minutes as Apple asks. */
let cachedJwt = null;
async function apnsJwt(env) {
  const now = Math.floor(Date.now() / 1000);
  if (cachedJwt && now - cachedJwt.at < 3000) return cachedJwt.token;
  const pem = env.APNS_KEY.replace(/-----[^-]+-----/g, "").replace(/\s+/g, "");
  const der = Uint8Array.from(atob(pem), (c) => c.charCodeAt(0));
  const key = await crypto.subtle.importKey("pkcs8", der, { name: "ECDSA", namedCurve: "P-256" }, false, ["sign"]);
  const head = b64url(enc.encode(JSON.stringify({ alg: "ES256", kid: env.APNS_KEY_ID })));
  const body = b64url(enc.encode(JSON.stringify({ iss: env.APNS_TEAM_ID, iat: now })));
  const sig = await crypto.subtle.sign({ name: "ECDSA", hash: "SHA-256" }, key, enc.encode(`${head}.${body}`));
  cachedJwt = { at: now, token: `${head}.${body}.${b64url(sig)}` };
  return cachedJwt.token;
}

/** A visible alert the extension rewrites (mutable-content); it carries only which account to check. */
async function wake(env, device, account, room) {
  const token = await env.DEVICES.get(device);
  if (!token) return 410;
  const host = env.APNS_SANDBOX === "1" ? "api.sandbox.push.apple.com" : "api.push.apple.com";
  const r = await fetch(`https://${host}/3/device/${token}`, {
    method: "POST",
    headers: {
      authorization: `bearer ${await apnsJwt(env)}`,
      "apns-topic": env.APNS_TOPIC,
      "apns-push-type": "alert",
      "apns-priority": "10",
      "apns-collapse-id": account.slice(0, 64),
    },
    // A Matrix room id (never its content) lets the extension name the chat from the app's own list.
    body: JSON.stringify({ aps: { alert: { title: "MaruMaru", body: "New notification" }, "mutable-content": 1, sound: "default" }, account, ...(room ? { room } : {}) }),
  });
  // Apple says the token is gone: forget the device, and its servers stop being answered.
  if (r.status === 410 || r.status === 400) await env.DEVICES.delete(device);
  return r.status;
}

function pathParts(url) {
  const m = new URL(url).pathname.match(/^\/push\/([A-Za-z0-9_-]{10,40})\/([A-Za-z0-9_-]{1,80})$/);
  return m ? { device: m[1], account: m[2] } : null;
}

export default {
  async fetch(req, env) {
    const url = new URL(req.url);
    if (req.method === "POST" && url.pathname === "/register") {
      const { token } = await req.json().catch(() => ({}));
      if (typeof token !== "string" || !/^[0-9a-f]{64,200}$/i.test(token)) return new Response("bad token", { status: 400 });
      const device = randomId();
      await env.DEVICES.put(device, token);
      return Response.json({ device });
    }
    if (url.pathname === "/_matrix/push/v1/notify") {
      // UnifiedPush gateway discovery (GET) and Matrix's notify (POST).
      if (req.method === "GET") return Response.json({ unifiedpush: { gateway: "matrix" } });
      const body = await req.json().catch(() => ({}));
      const rejected = [];
      for (const d of body?.notification?.devices ?? []) {
        const p = typeof d.pushkey === "string" ? pathParts(d.pushkey) : null;
        const room = typeof body.notification.room_id === "string" ? body.notification.room_id.slice(0, 255) : undefined;
        if (!p || (await wake(env, p.device, p.account, room)) === 410) rejected.push(d.pushkey);
      }
      return Response.json({ rejected });
    }
    if (req.method === "POST" && url.pathname.startsWith("/push/")) {
      const p = pathParts(req.url);
      if (!p) return new Response("not found", { status: 404 });
      const status = await wake(env, p.device, p.account);
      // Web Push: 201 accepted; 410 tells the server to drop this subscription.
      return new Response(null, { status: status === 410 ? 410 : 201 });
    }
    return new Response("MaruMaru push relay", { status: 404 });
  },
};
