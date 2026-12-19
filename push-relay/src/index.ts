/**
 * Ruzu Zero-Knowledge Push Relay (push.ruzu.me)
 *
 * Stateless Cloudflare Worker — zero database, zero logging, zero plaintext access.
 * User VMs encrypt notification payloads locally with AES-256-GCM using the per-device
 * `pushE2eKey` exchanged during QR pairing (`ruzu://pair`), then POST only the opaque
 * ciphertext + platform + device push token here so APNs (.p8) and FCM credentials stay
 * safely off public IaC repos.
 */

export interface Env {
  APNS_KEY_ID?: string;
  APNS_TEAM_ID?: string;
  APNS_BUNDLE_ID?: string;
  APNS_PRIVATE_KEY_P8?: string;
  FCM_SERVICE_ACCOUNT_JSON?: string;
}

interface RelaySendRequest {
  platform: "ios" | "android";
  devicePushToken: string;
  ciphertextB64?: string;
  ivB64?: string;
  title?: string;
  body?: string;
  type?: string;
  channel?: "sentinel" | "watchers" | "routines";
  deepLink?: string;
  threadId?: string;
  approvalId?: string;
  sandbox?: boolean;
}

function resolveAndroidChannelId(channel?: string, type?: string): string {
  if (channel === "sentinel" || type === "vault_approval" || type === "takeover") {
    return "ruzu_sentinel";
  }
  if (channel === "watchers" || type === "watcher") {
    return "ruzu_watchers";
  }
  return "ruzu_routines";
}

function resolveApnsCategory(channel?: string, type?: string): string | undefined {
  if (type === "takeover") return "RUZU_TAKEOVER";
  if (channel === "sentinel" || type === "vault_approval") return "RUZU_SENTINEL";
  if (channel === "watchers" || type === "watcher") return "RUZU_WATCHER";
  return undefined;
}

interface GoogleServiceAccount {
  project_id: string;
  client_email: string;
  private_key: string;
  token_uri?: string;
}

function b64Url(bytes: Uint8Array | string): string {
  const buf = typeof bytes === "string" ? new TextEncoder().encode(bytes) : bytes;
  let bin = "";
  for (const b of buf) bin += String.fromCharCode(b);
  return btoa(bin).replace(/=/g, "").replace(/\+/g, "-").replace(/\//g, "_");
}

function pemToArrayBuffer(pem: string): ArrayBuffer {
  const clean = pem
    .replace(/\\n/g, "\n")
    .replace(/-----BEGIN [A-Z ]+-----/g, "")
    .replace(/-----END [A-Z ]+-----/g, "")
    .replace(/\s+/g, "");
  const bin = atob(clean);
  const bytes = new Uint8Array(bin.length);
  for (let i = 0; i < bin.length; i++) bytes[i] = bin.charCodeAt(i);
  return bytes.buffer;
}

async function createApnsJwt(env: Env): Promise<string> {
  const key = await crypto.subtle.importKey(
    "pkcs8",
    pemToArrayBuffer(env.APNS_PRIVATE_KEY_P8!),
    { name: "ECDSA", namedCurve: "P-256" },
    false,
    ["sign"]
  );
  const header = b64Url(JSON.stringify({ alg: "ES256", kid: env.APNS_KEY_ID }));
  const claims = b64Url(JSON.stringify({ iss: env.APNS_TEAM_ID, iat: Math.floor(Date.now() / 1000) }));
  const input = `${header}.${claims}`;
  const sig = await crypto.subtle.sign(
    { name: "ECDSA", hash: "SHA-256" },
    key,
    new TextEncoder().encode(input)
  );
  return `${input}.${b64Url(new Uint8Array(sig))}`;
}

async function getFcmAccessToken(sa: GoogleServiceAccount): Promise<string> {
  const key = await crypto.subtle.importKey(
    "pkcs8",
    pemToArrayBuffer(sa.private_key),
    { name: "RSASSA-PKCS1-v1_5", hash: "SHA-256" },
    false,
    ["sign"]
  );
  const now = Math.floor(Date.now() / 1000);
  const tokenUri = sa.token_uri || "https://oauth2.googleapis.com/token";
  const header = b64Url(JSON.stringify({ alg: "RS256", typ: "JWT" }));
  const claims = b64Url(
    JSON.stringify({
      iss: sa.client_email,
      scope: "https://www.googleapis.com/auth/firebase.messaging",
      aud: tokenUri,
      iat: now,
      exp: now + 3600,
    })
  );
  const input = `${header}.${claims}`;
  const sig = await crypto.subtle.sign("RSASSA-PKCS1-v1_5", key, new TextEncoder().encode(input));
  const assertion = `${input}.${b64Url(new Uint8Array(sig))}`;

  const res = await fetch(tokenUri, {
    method: "POST",
    headers: { "Content-Type": "application/x-www-form-urlencoded" },
    body: new URLSearchParams({
      grant_type: "urn:ietf:params:oauth:grant-type:jwt-bearer",
      assertion,
    }).toString(),
  });
  if (!res.ok) throw new Error(`OAuth token error (${res.status})`);
  const json = (await res.json()) as { access_token?: string };
  if (!json.access_token) throw new Error("Missing access_token");
  return json.access_token;
}

function jsonResponse(body: unknown, status = 200): Response {
  return new Response(JSON.stringify(body), {
    status,
    headers: { "Content-Type": "application/json", "Cache-Control": "no-store" },
  });
}

export default {
  async fetch(request: Request, env: Env): Promise<Response> {
    const url = new URL(request.url);

    if (request.method === "GET" && (url.pathname === "/" || url.pathname === "/health")) {
      return jsonResponse({
        ok: true,
        service: "ruzu-push-relay",
        zeroKnowledge: true,
        apnsConfigured: Boolean(env.APNS_KEY_ID && env.APNS_TEAM_ID && env.APNS_PRIVATE_KEY_P8),
        fcmConfigured: Boolean(env.FCM_SERVICE_ACCOUNT_JSON),
      });
    }

    if (request.method !== "POST" || url.pathname !== "/v1/send") {
      return jsonResponse({ error: "Not found" }, 404);
    }

    const contentLength = Number(request.headers.get("content-length") || "0");
    if (Number.isFinite(contentLength) && contentLength > 4096) {
      return jsonResponse({ error: "Payload too large (max 4 KB)" }, 413);
    }
    const rawText = await request.text();
    if (rawText.length > 4096) {
      return jsonResponse({ error: "Payload too large (max 4 KB)" }, 413);
    }

    let body: RelaySendRequest;
    try {
      body = JSON.parse(rawText) as RelaySendRequest;
    } catch {
      return jsonResponse({ error: "Invalid JSON" }, 400);
    }

    const token = typeof body.devicePushToken === "string" ? body.devicePushToken.trim() : "";
    if (!token || (body.platform !== "ios" && body.platform !== "android")) {
      return jsonResponse({ error: "platform ('ios'|'android') and devicePushToken required" }, 400);
    }

    if (body.platform === "ios") {
      if (!env.APNS_KEY_ID || !env.APNS_TEAM_ID || !env.APNS_PRIVATE_KEY_P8) {
        return jsonResponse({ error: "APNs not configured on relay" }, 503);
      }
      const jwt = await createApnsJwt(env);
      const host = body.sandbox ? "https://api.sandbox.push.apple.com" : "https://api.push.apple.com";
      const category = resolveApnsCategory(body.channel, body.type);
      const apnsPayload = body.ciphertextB64
        ? {
            aps: {
              "mutable-content": 1,
              alert: { title: "Ruzu", body: "Nouvelle notification chiffrée" },
              sound: "default",
              ...(category ? { category } : {}),
            },
            ruzu_enc: { iv: body.ivB64 || "", ct: body.ciphertextB64 },
            ...(body.channel ? { channel: body.channel } : {}),
            ...(body.type ? { type: body.type } : {}),
          }
        : {
            aps: {
              alert: {
                title: (body.title || "Ruzu").slice(0, 80),
                body: (body.body || "Ruzu attend ton action").slice(0, 180),
              },
              sound: "default",
              ...(category ? { category } : {}),
            },
            type: body.type || "alert",
            ...(body.channel ? { channel: body.channel } : {}),
            ...(body.deepLink ? { deepLink: body.deepLink } : {}),
            ...(body.threadId ? { threadId: body.threadId } : {}),
            ...(body.approvalId ? { approvalId: body.approvalId } : {}),
          };

      const apnsRes = await fetch(`${host}/3/device/${encodeURIComponent(token)}`, {
        method: "POST",
        headers: {
          authorization: `bearer ${jwt}`,
          "apns-topic": env.APNS_BUNDLE_ID || "me.ruzu.app",
          "apns-push-type": "alert",
          "apns-priority": "10",
          "content-type": "application/json",
        },
        body: JSON.stringify(apnsPayload),
      });
      if (!apnsRes.ok) {
        const errText = await apnsRes.text();
        return jsonResponse({ ok: false, upstreamStatus: apnsRes.status, error: errText.slice(0, 180) }, 502);
      }
      return jsonResponse({ ok: true, platform: "ios" });
    }

    // Android FCM HTTP v1
    if (!env.FCM_SERVICE_ACCOUNT_JSON) {
      return jsonResponse({ error: "FCM not configured on relay" }, 503);
    }
    const sa = JSON.parse(env.FCM_SERVICE_ACCOUNT_JSON) as GoogleServiceAccount;
    const accessToken = await getFcmAccessToken(sa);
    const fcmMessage = body.ciphertextB64
      ? {
          token,
          android: { priority: "HIGH" },
          data: {
            encrypted: "1",
            iv: body.ivB64 || "",
            ct: body.ciphertextB64,
            ...(body.channel ? { channel: body.channel } : {}),
            ...(body.type ? { type: body.type } : {}),
          },
        }
      : {
          token,
          android: {
            priority: "HIGH",
            notification: {
              channel_id: resolveAndroidChannelId(body.channel, body.type),
            },
          },
          notification: {
            title: (body.title || "Ruzu").slice(0, 80),
            body: (body.body || "Ruzu attend ton action").slice(0, 180),
          },
          data: {
            type: body.type || "alert",
            ...(body.channel ? { channel: body.channel } : {}),
            ...(body.deepLink ? { deepLink: body.deepLink } : {}),
            ...(body.threadId ? { threadId: body.threadId } : {}),
            ...(body.approvalId ? { approvalId: body.approvalId } : {}),
          },
        };

    const fcmRes = await fetch(
      `https://fcm.googleapis.com/v1/projects/${encodeURIComponent(sa.project_id)}/messages:send`,
      {
        method: "POST",
        headers: {
          Authorization: `Bearer ${accessToken}`,
          "Content-Type": "application/json",
        },
        body: JSON.stringify({ message: fcmMessage }),
      }
    );
    if (!fcmRes.ok) {
      const errText = await fcmRes.text();
      return jsonResponse({ ok: false, upstreamStatus: fcmRes.status, error: errText.slice(0, 180) }, 502);
    }
    return jsonResponse({ ok: true, platform: "android" });
  },
};
