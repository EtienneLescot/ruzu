import crypto from "node:crypto";
import fs from "node:fs";
import http2 from "node:http2";
import type { HubDatabase } from "./db.js";

export interface PushStatus {
  apnsConfigured: boolean;
  fcmConfigured: boolean;
  relayConfigured?: boolean;
}

export interface PushPayload {
  title: string;
  body: string;
  data?: Record<string, unknown>;
}

interface ApnsConfig {
  keyId: string;
  teamId: string;
  bundleId: string;
  keyPem: string;
  useSandbox: boolean;
}

interface ServiceAccountJson {
  project_id: string;
  client_email: string;
  private_key: string;
  token_uri?: string;
}

function base64UrlEncode(input: Buffer | string): string {
  const buf = typeof input === "string" ? Buffer.from(input, "utf8") : input;
  return buf.toString("base64").replace(/=/g, "").replace(/\+/g, "-").replace(/\//g, "_");
}

function readSecretInput(inlineValue: string | undefined, filePath: string | undefined): string | null {
  if (inlineValue && inlineValue.trim()) {
    return inlineValue.replace(/\\n/g, "\n").trim();
  }
  if (filePath && filePath.trim() && fs.existsSync(filePath.trim())) {
    return fs.readFileSync(filePath.trim(), "utf8").trim();
  }
  return null;
}

function loadApnsConfig(): ApnsConfig | null {
  const keyId = process.env.APNS_KEY_ID?.trim();
  const teamId = process.env.APNS_TEAM_ID?.trim();
  const bundleId = process.env.APNS_BUNDLE_ID?.trim() || "me.ruzu.app";
  const keyPem = readSecretInput(process.env.APNS_PRIVATE_KEY_P8, process.env.APNS_KEY_PATH);
  if (!keyId || !teamId || !keyPem) return null;
  return {
    keyId,
    teamId,
    bundleId,
    keyPem,
    useSandbox: process.env.APNS_USE_SANDBOX === "true",
  };
}

function loadFcmConfig(): ServiceAccountJson | null {
  const raw = readSecretInput(
    process.env.FCM_SERVICE_ACCOUNT_JSON,
    process.env.FCM_SERVICE_ACCOUNT_PATH
  );
  if (!raw) return null;
  try {
    const parsed = JSON.parse(raw) as Partial<ServiceAccountJson>;
    if (!parsed.project_id || !parsed.client_email || !parsed.private_key) return null;
    return {
      project_id: parsed.project_id,
      client_email: parsed.client_email,
      private_key: parsed.private_key.replace(/\\n/g, "\n"),
      token_uri: parsed.token_uri || "https://oauth2.googleapis.com/token",
    };
  } catch {
    return null;
  }
}

export function getPushRelayUrl(): string | null {
  const raw = process.env.RUZU_PUSH_RELAY_URL?.trim().replace(/\/+$/, "");
  return raw ? raw : null;
}

export function sealPushPayload(
  pushE2eKeyB64: string,
  payload: PushPayload
): { ivB64: string; ciphertextB64: string } {
  const key = Buffer.from(pushE2eKeyB64, "base64");
  const iv = crypto.randomBytes(12);
  const cipher = crypto.createCipheriv("aes-256-gcm", key, iv);
  const plaintext = Buffer.from(JSON.stringify(payload), "utf8");
  const enc = Buffer.concat([cipher.update(plaintext), cipher.final(), cipher.getAuthTag()]);
  return {
    ivB64: iv.toString("base64"),
    ciphertextB64: enc.toString("base64"),
  };
}

export function getPushStatus(): PushStatus {
  const relayConfigured = getPushRelayUrl() !== null;
  return {
    apnsConfigured: loadApnsConfig() !== null,
    fcmConfigured: loadFcmConfig() !== null,
    ...(relayConfigured ? { relayConfigured: true } : {}),
  };
}

let cachedApnsJwt: { token: string; keyId: string; issuedAtSec: number } | null = null;

export function createApnsJwt(keyPem: string, keyId: string, teamId: string, nowSec?: number): string {
  const iat = nowSec ?? Math.floor(Date.now() / 1000);
  const header = base64UrlEncode(JSON.stringify({ alg: "ES256", kid: keyId }));
  const claims = base64UrlEncode(JSON.stringify({ iss: teamId, iat }));
  const signingInput = `${header}.${claims}`;
  const signature = crypto.sign("sha256", Buffer.from(signingInput, "utf8"), {
    key: keyPem,
    dsaEncoding: "ieee-p1363",
  });
  return `${signingInput}.${base64UrlEncode(signature)}`;
}

function getCachedApnsJwt(cfg: ApnsConfig): string {
  const nowSec = Math.floor(Date.now() / 1000);
  if (
    cachedApnsJwt &&
    cachedApnsJwt.keyId === cfg.keyId &&
    nowSec - cachedApnsJwt.issuedAtSec < 50 * 60
  ) {
    return cachedApnsJwt.token;
  }
  const token = createApnsJwt(cfg.keyPem, cfg.keyId, cfg.teamId, nowSec);
  cachedApnsJwt = { token, keyId: cfg.keyId, issuedAtSec: nowSec };
  return token;
}

export function createGoogleServiceAccountJwt(
  sa: ServiceAccountJson,
  scope = "https://www.googleapis.com/auth/firebase.messaging",
  nowSec?: number
): string {
  const iat = nowSec ?? Math.floor(Date.now() / 1000);
  const exp = iat + 3600;
  const header = base64UrlEncode(JSON.stringify({ alg: "RS256", typ: "JWT" }));
  const claims = base64UrlEncode(
    JSON.stringify({
      iss: sa.client_email,
      scope,
      aud: sa.token_uri || "https://oauth2.googleapis.com/token",
      iat,
      exp,
    })
  );
  const signingInput = `${header}.${claims}`;
  const signature = crypto.sign("RSA-SHA256", Buffer.from(signingInput, "utf8"), sa.private_key);
  return `${signingInput}.${base64UrlEncode(signature)}`;
}

let cachedFcmAccessToken: { accessToken: string; expiresAtMs: number; projectId: string } | null = null;

async function getFcmAccessToken(sa: ServiceAccountJson): Promise<string | null> {
  const nowMs = Date.now();
  if (
    cachedFcmAccessToken &&
    cachedFcmAccessToken.projectId === sa.project_id &&
    cachedFcmAccessToken.expiresAtMs - 60_000 > nowMs
  ) {
    return cachedFcmAccessToken.accessToken;
  }

  const assertion = createGoogleServiceAccountJwt(sa);
  const body = new URLSearchParams({
    grant_type: "urn:ietf:params:oauth:grant-type:jwt-bearer",
    assertion,
  });

  const res = await fetch(sa.token_uri || "https://oauth2.googleapis.com/token", {
    method: "POST",
    headers: { "Content-Type": "application/x-www-form-urlencoded" },
    body: body.toString(),
  });
  if (!res.ok) return null;

  const json = (await res.json()) as { access_token?: string; expires_in?: number };
  if (!json.access_token) return null;

  cachedFcmAccessToken = {
    accessToken: json.access_token,
    expiresAtMs: nowMs + (json.expires_in ?? 3600) * 1000,
    projectId: sa.project_id,
  };
  return json.access_token;
}

async function sendApnsToDevice(
  cfg: ApnsConfig,
  deviceToken: string,
  payload: PushPayload
): Promise<{ status: number; reason?: string }> {
  const authority = cfg.useSandbox ? "https://api.sandbox.push.apple.com" : "https://api.push.apple.com";
  const jwt = getCachedApnsJwt(cfg);
  const apnsBody = JSON.stringify({
    aps: {
      alert: {
        title: payload.title,
        body: payload.body.slice(0, 180),
      },
      sound: "default",
    },
    ...(payload.data ?? {}),
  });

  return await new Promise((resolve) => {
    const client = http2.connect(authority);
    let settled = false;
    const finish = (res: { status: number; reason?: string }) => {
      if (settled) return;
      settled = true;
      client.close();
      resolve(res);
    };

    client.setTimeout(8000, () => finish({ status: 0, reason: "timeout" }));
    client.on("error", () => finish({ status: 0, reason: "connect_error" }));

    const req = client.request({
      ":method": "POST",
      ":path": `/3/device/${encodeURIComponent(deviceToken)}`,
      authorization: `bearer ${jwt}`,
      "apns-topic": cfg.bundleId,
      "apns-push-type": "alert",
      "apns-priority": "10",
      "content-type": "application/json",
    });

    let status = 0;
    let raw = "";
    req.setEncoding("utf8");
    req.on("response", (headers) => {
      status = Number(headers[":status"] ?? 0);
    });
    req.on("data", (chunk) => {
      raw += chunk;
    });
    req.on("end", () => {
      let reason: string | undefined;
      try {
        reason = (JSON.parse(raw) as { reason?: string }).reason;
      } catch {
        // empty body on 200
      }
      finish({ status, reason });
    });
    req.on("error", () => finish({ status: 0, reason: "request_error" }));
    req.end(apnsBody);
  });
}

function stringifyFcmData(data: Record<string, unknown> | undefined): Record<string, string> {
  const out: Record<string, string> = {};
  if (!data) return out;
  for (const [k, v] of Object.entries(data)) {
    if (v === undefined || v === null) continue;
    out[k] = typeof v === "string" ? v : JSON.stringify(v);
  }
  return out;
}

async function sendFcmToDevice(
  sa: ServiceAccountJson,
  accessToken: string,
  deviceToken: string,
  payload: PushPayload
): Promise<void> {
  const res = await fetch(
    `https://fcm.googleapis.com/v1/projects/${encodeURIComponent(sa.project_id)}/messages:send`,
    {
      method: "POST",
      headers: {
        Authorization: `Bearer ${accessToken}`,
        "Content-Type": "application/json",
      },
      body: JSON.stringify({
        message: {
          token: deviceToken,
          notification: {
            title: payload.title,
            body: payload.body.slice(0, 180),
          },
          android: {
            priority: "HIGH",
          },
          data: stringifyFcmData(payload.data),
        },
      }),
    }
  );
  if (!res.ok) {
    const text = await res.text();
    if (res.status === 404 || text.includes("UNREGISTERED")) {
      throw new Error("UNREGISTERED");
    }
  }
}

export async function sendPushNotification(db: HubDatabase, payload: PushPayload): Promise<void> {
  const records = db.listPushTokenRecords();
  if (records.length === 0) return;

  const iosTokens = records.filter((r) => r.platform === "ios").map((r) => r.token);
  const androidTokens = records.filter((r) => r.platform === "android").map((r) => r.token);
  const relayUrl = getPushRelayUrl();

  if (iosTokens.length > 0) {
    const apnsCfg = loadApnsConfig();
    if (apnsCfg) {
      await Promise.all(
        iosTokens.map(async (token) => {
          try {
            const res = await sendApnsToDevice(apnsCfg, token, payload);
            if (
              res.status === 410 ||
              (res.status === 400 && (res.reason === "BadDeviceToken" || res.reason === "Unregistered"))
            ) {
              db.deletePushToken(token);
            }
          } catch {
            // Best-effort APNs delivery
          }
        })
      );
    } else if (relayUrl) {
      await Promise.all(
        iosTokens.map(async (token) => {
          try {
            await fetch(`${relayUrl}/v1/send`, {
              method: "POST",
              headers: { "Content-Type": "application/json" },
              body: JSON.stringify({
                platform: "ios",
                devicePushToken: token,
                title: payload.title,
                body: payload.body,
                type: typeof payload.data?.type === "string" ? payload.data.type : "alert",
              }),
            });
          } catch {
            // Best-effort relay delivery
          }
        })
      );
    }
  }

  if (androidTokens.length > 0) {
    const fcmCfg = loadFcmConfig();
    if (fcmCfg) {
      try {
        const accessToken = await getFcmAccessToken(fcmCfg);
        if (accessToken) {
          await Promise.all(
            androidTokens.map(async (token) => {
              try {
                await sendFcmToDevice(fcmCfg, accessToken, token, payload);
              } catch (err) {
                if (err instanceof Error && err.message === "UNREGISTERED") {
                  db.deletePushToken(token);
                }
              }
            })
          );
        }
      } catch {
        // Best-effort FCM delivery
      }
    } else if (relayUrl) {
      await Promise.all(
        androidTokens.map(async (token) => {
          try {
            await fetch(`${relayUrl}/v1/send`, {
              method: "POST",
              headers: { "Content-Type": "application/json" },
              body: JSON.stringify({
                platform: "android",
                devicePushToken: token,
                title: payload.title,
                body: payload.body,
                type: typeof payload.data?.type === "string" ? payload.data.type : "alert",
              }),
            });
          } catch {
            // Best-effort relay delivery
          }
        })
      );
    }
  }
}
