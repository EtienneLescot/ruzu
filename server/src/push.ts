import crypto from "node:crypto";
import fs from "node:fs";
import http2 from "node:http2";
import { assertPublicHttpUrl } from "./connectors/web-fetch.js";
import {
  inferPushPlatform,
  type HubDatabase,
  type PushTokenRecord,
  type QuietHoursConfig,
  type WebPushSubscriptionRecord,
} from "./db.js";

export { inferPushPlatform };

export type PushChannel = "sentinel" | "watchers" | "routines";

export interface PushStatus {
  apnsConfigured: boolean;
  fcmConfigured: boolean;
  relayConfigured: boolean;
  webPushConfigured: boolean;
  registeredDevices?: number;
  webSubscriptions?: number;
}

export interface PushPayload {
  title: string;
  body: string;
  type?: string;
  channel?: PushChannel;
  deepLink?: string;
  threadId?: string;
  approvalId?: string;
  routineId?: string;
  data?: Record<string, unknown>;
}

export interface PushDeliverySummary {
  fcm: number;
  apns: number;
  web: number;
  queuedForDigest?: boolean;
  details: string[];
}

export interface SendPushOptions {
  fetchImpl?: typeof fetch;
  assertEndpointUrl?: (rawUrl: string) => Promise<URL>;
  relayUrlOverride?: string | null;
  nowMs?: number;
  bypassQuietHours?: boolean;
}

function getLocalHourMinute(timezone: string, nowMs: number): { hour: number; minute: number } {
  let safeTz = "Europe/Paris";
  try {
    new Intl.DateTimeFormat("en-US", { timeZone: timezone }).format(new Date(nowMs));
    safeTz = timezone;
  } catch {
    // Fallback to Europe/Paris
  }
  const parts = new Intl.DateTimeFormat("en-US", {
    timeZone: safeTz,
    hour: "2-digit",
    minute: "2-digit",
    hourCycle: "h23",
  }).formatToParts(new Date(nowMs));
  const rawHour = Number(parts.find((p) => p.type === "hour")?.value ?? "0");
  const rawMinute = Number(parts.find((p) => p.type === "minute")?.value ?? "0");
  const hour = Number.isFinite(rawHour) ? rawHour % 24 : 0;
  const minute = Number.isFinite(rawMinute) ? rawMinute % 60 : 0;
  return { hour, minute };
}

export function isInQuietHours(cfg: QuietHoursConfig, nowMs = Date.now()): boolean {
  if (!cfg.enabled) return false;
  const startMin = cfg.startHour * 60 + cfg.startMinute;
  const endMin = cfg.endHour * 60 + cfg.endMinute;
  if (startMin === endMin) return false;
  const { hour, minute } = getLocalHourMinute(cfg.timezone || "Europe/Paris", nowMs);
  const nowMin = hour * 60 + minute;
  if (startMin < endMin) {
    return nowMin >= startMin && nowMin < endMin;
  }
  // Overnight quiet window (e.g., 22:30 -> 07:30)
  return nowMin >= startMin || nowMin < endMin;
}

export function computeTomorrowMorningTimestamp(
  timezone = "Europe/Paris",
  targetHour = 9,
  targetMinute = 0,
  nowMs = Date.now()
): number {
  let safeTz = "Europe/Paris";
  try {
    new Intl.DateTimeFormat("en-US", { timeZone: timezone }).format(new Date(nowMs));
    safeTz = timezone;
  } catch {
    // fallback
  }
  const fmt = new Intl.DateTimeFormat("en-CA", {
    timeZone: safeTz,
    year: "numeric",
    month: "2-digit",
    day: "2-digit",
    hour: "2-digit",
    minute: "2-digit",
    hourCycle: "h23",
  });
  // Step forward to tomorrow in the user's timezone by probing ~24h ahead and converging to exact local targetHour:targetMinute
  const partsToday = fmt.formatToParts(new Date(nowMs));
  const todayDateStr = `${partsToday.find((p) => p.type === "year")?.value}-${partsToday.find((p) => p.type === "month")?.value}-${partsToday.find((p) => p.type === "day")?.value}`;
  // Construct UTC baseline for tomorrow + 09:00, then adjust offset iteratively (converges in 2 steps even across DST)
  const [y, m, d] = todayDateStr.split("-").map(Number);
  const tomorrowUtc = Date.UTC(y, (m || 1) - 1, (d || 1) + 1, targetHour, targetMinute, 0, 0);
  let guess = tomorrowUtc;
  for (let i = 0; i < 3; i++) {
    const p = fmt.formatToParts(new Date(guess));
    const gy = Number(p.find((x) => x.type === "year")?.value ?? y);
    const gm = Number(p.find((x) => x.type === "month")?.value ?? m);
    const gd = Number(p.find((x) => x.type === "day")?.value ?? d);
    const gh = Number(p.find((x) => x.type === "hour")?.value ?? 0) % 24;
    const gmin = Number(p.find((x) => x.type === "minute")?.value ?? 0) % 60;
    const observedAsUtc = Date.UTC(gy, gm - 1, gd, gh, gmin, 0, 0);
    const diffMs = tomorrowUtc - observedAsUtc;
    if (diffMs === 0) break;
    guess += diffMs;
  }
  return guess > nowMs ? guess : nowMs + 12 * 3600_000;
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

export interface VapidKeyMaterial {
  publicKey: string;
  privateKey: crypto.KeyObject;
}

function base64UrlEncode(input: Buffer | Uint8Array | string): string {
  const buf = typeof input === "string" ? Buffer.from(input, "utf8") : Buffer.from(input);
  return buf.toString("base64").replace(/=/g, "").replace(/\+/g, "-").replace(/\//g, "_");
}

export function base64UrlDecode(input: string): Buffer {
  const normalized = input.trim().replace(/-/g, "+").replace(/_/g, "/");
  const padLen = (4 - (normalized.length % 4)) % 4;
  return Buffer.from(normalized + "=".repeat(padLen), "base64");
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
  if (key.length !== 32) {
    throw new Error("pushE2eKey must be 32 bytes (AES-256)");
  }
  const iv = crypto.randomBytes(12);
  const cipher = crypto.createCipheriv("aes-256-gcm", key, iv);
  const plaintext = Buffer.from(JSON.stringify(payload), "utf8");
  const enc = Buffer.concat([cipher.update(plaintext), cipher.final(), cipher.getAuthTag()]);
  return {
    ivB64: iv.toString("base64"),
    ciphertextB64: enc.toString("base64"),
  };
}

export function getPushStatus(db?: HubDatabase): PushStatus {
  const relayConfigured = getPushRelayUrl() !== null;
  const status: PushStatus = {
    apnsConfigured: loadApnsConfig() !== null,
    fcmConfigured: loadFcmConfig() !== null,
    relayConfigured,
    webPushConfigured: true,
  };
  if (db) {
    status.registeredDevices = db.listPushTokenRecords().length;
    status.webSubscriptions = db.listWebPushSubscriptions().length;
  }
  return status;
}

// ---- Sovereign Web Push (VAPID P-256 RFC 8292 + Message Encryption RFC 8291 aes128gcm) ----

export async function assertSafeWebPushEndpoint(rawUrl: string): Promise<URL> {
  const parsed = await assertPublicHttpUrl(rawUrl);
  if (parsed.protocol !== "https:") {
    throw new Error("Web Push endpoint must use https://.");
  }
  return parsed;
}

export function validateWebPushKeys(p256dh: string, auth: string): {
  uaPublicBytes: Buffer;
  authSecret: Buffer;
} {
  const uaPublicBytes = base64UrlDecode(p256dh);
  if (uaPublicBytes.length !== 65 || uaPublicBytes[0] !== 0x04) {
    throw new Error("Invalid Web Push p256dh public key (expected 65-byte uncompressed P-256 point).");
  }
  const authSecret = base64UrlDecode(auth);
  if (authSecret.length !== 16) {
    throw new Error("Invalid Web Push auth secret (expected 16 bytes).");
  }
  return { uaPublicBytes, authSecret };
}

export function getOrCreateVapidKeys(db: HubDatabase): VapidKeyMaterial {
  const storedPub = db.getMeta("vapid_public_key");
  const storedPriv = db.getMeta("vapid_private_jwk");
  if (storedPub && storedPriv) {
    try {
      const jwk = JSON.parse(storedPriv) as crypto.JsonWebKey;
      const privateKey = crypto.createPrivateKey({ key: jwk, format: "jwk" });
      const pubBytes = base64UrlDecode(storedPub);
      if (pubBytes.length === 65 && pubBytes[0] === 0x04) {
        return { publicKey: storedPub, privateKey };
      }
    } catch {
      // Fall through to regenerate clean keypair
    }
  }

  const { privateKey } = crypto.generateKeyPairSync("ec", { namedCurve: "prime256v1" });
  const jwk = privateKey.export({ format: "jwk" }) as crypto.JsonWebKey;
  if (!jwk.x || !jwk.y || !jwk.d) {
    throw new Error("Failed to export generated VAPID P-256 JWK.");
  }
  const xBytes = base64UrlDecode(jwk.x);
  const yBytes = base64UrlDecode(jwk.y);
  const rawUncompressed = Buffer.concat([Buffer.from([0x04]), xBytes, yBytes]);
  const publicKey = base64UrlEncode(rawUncompressed);

  db.setMeta("vapid_public_key", publicKey);
  db.setMeta("vapid_private_jwk", JSON.stringify(jwk));
  return { publicKey, privateKey };
}

export function createVapidJwt(
  privateKey: crypto.KeyObject,
  audienceOrigin: string,
  subject = process.env.RUZU_VAPID_SUBJECT?.trim() || "mailto:push@ruzu.me",
  nowSec?: number
): string {
  const iat = nowSec ?? Math.floor(Date.now() / 1000);
  const exp = iat + 12 * 3600;
  const header = base64UrlEncode(JSON.stringify({ typ: "JWT", alg: "ES256" }));
  const claims = base64UrlEncode(JSON.stringify({ aud: audienceOrigin, exp, sub: subject }));
  const signingInput = `${header}.${claims}`;
  const signature = crypto.sign("sha256", Buffer.from(signingInput, "utf8"), {
    key: privateKey,
    dsaEncoding: "ieee-p1363",
  });
  return `${signingInput}.${base64UrlEncode(signature)}`;
}

/**
 * RFC 8291 + RFC 8188 `aes128gcm` Web Push content encryption using only Node built-in `node:crypto`.
 */
export function encryptWebPushPayload(
  subscription: { p256dh: string; auth: string },
  plaintext: Buffer | string
): Buffer {
  const { uaPublicBytes, authSecret } = validateWebPushKeys(subscription.p256dh, subscription.auth);
  const plaintextBuf = typeof plaintext === "string" ? Buffer.from(plaintext, "utf8") : plaintext;

  // Ephemeral application server ECDH P-256 keypair
  const ecdh = crypto.createECDH("prime256v1");
  ecdh.generateKeys();
  const asPublicBytes = ecdh.getPublicKey(); // 65-byte uncompressed point
  const ecdhSecret = ecdh.computeSecret(uaPublicBytes);

  const salt = crypto.randomBytes(16);

  // RFC 8291 §3.3: IKM = HKDF(salt=auth_secret, ikm=ecdh_secret, info="WebPush: info\0" || ua_public || as_public, 32)
  const keyInfo = Buffer.concat([
    Buffer.from("WebPush: info\0", "utf8"),
    uaPublicBytes,
    asPublicBytes,
  ]);
  const ikm = Buffer.from(crypto.hkdfSync("sha256", ecdhSecret, authSecret, keyInfo, 32));

  // RFC 8291 §3.4 & RFC 8188 §2.2/2.3: CEK (16 bytes) and NONCE (12 bytes)
  const cek = Buffer.from(
    crypto.hkdfSync("sha256", ikm, salt, Buffer.from("Content-Encoding: aes128gcm\0", "utf8"), 16)
  );
  const nonce = Buffer.from(
    crypto.hkdfSync("sha256", ikm, salt, Buffer.from("Content-Encoding: nonce\0", "utf8"), 12)
  );

  // RFC 8188 §2: final record delimiter 0x02 appended to plaintext
  const paddedPlaintext = Buffer.concat([plaintextBuf, Buffer.from([0x02])]);
  const cipher = crypto.createCipheriv("aes-128-gcm", cek, nonce);
  const ciphertext = Buffer.concat([cipher.update(paddedPlaintext), cipher.final(), cipher.getAuthTag()]);

  // RFC 8188 §2.1 header: salt (16) || rs (4 BE) || idlen (1) || keyid (65)
  const recordSize = Math.max(4096, paddedPlaintext.length + 16);
  const rsBuf = Buffer.alloc(4);
  rsBuf.writeUInt32BE(recordSize, 0);

  return Buffer.concat([
    salt,
    rsBuf,
    Buffer.from([asPublicBytes.length]),
    asPublicBytes,
    ciphertext,
  ]);
}

async function sendWebPushToSubscription(
  db: HubDatabase,
  vapid: VapidKeyMaterial,
  sub: WebPushSubscriptionRecord,
  payloadJson: string,
  channel: PushChannel,
  opts?: SendPushOptions
): Promise<{ ok: boolean; status: number; reason?: string }> {
  const assertFn = opts?.assertEndpointUrl ?? assertSafeWebPushEndpoint;
  const fetchFn = opts?.fetchImpl ?? fetch;
  let endpointUrl: URL;
  try {
    endpointUrl = await assertFn(sub.endpoint);
  } catch (err) {
    return { ok: false, status: 0, reason: err instanceof Error ? err.message : "invalid_endpoint" };
  }

  const encryptedBody = encryptWebPushPayload({ p256dh: sub.p256dh, auth: sub.auth }, payloadJson);
  const jwt = createVapidJwt(vapid.privateKey, endpointUrl.origin);
  const urgency = channel === "sentinel" || channel === "watchers" ? "high" : "normal";

  const controller = new AbortController();
  const timer = setTimeout(() => controller.abort(), 10_000);
  try {
    const res = await fetchFn(endpointUrl.toString(), {
      method: "POST",
      redirect: "error",
      headers: {
        Authorization: `vapid t=${jwt}, k=${vapid.publicKey}`,
        "Content-Type": "application/octet-stream",
        "Content-Encoding": "aes128gcm",
        TTL: "86400",
        Urgency: urgency,
      },
      body: new Uint8Array(encryptedBody),
      signal: controller.signal,
    });
    if (res.status === 404 || res.status === 410) {
      db.deleteWebPushSubscription(sub.endpoint);
      return { ok: false, status: res.status, reason: "subscription_expired_removed" };
    }
    return { ok: res.ok, status: res.status };
  } catch (err) {
    return { ok: false, status: 0, reason: err instanceof Error ? err.message : "fetch_error" };
  } finally {
    clearTimeout(timer);
  }
}

// ---- APNs & FCM Direct + Zero-Knowledge Relay ----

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

async function getFcmAccessToken(
  sa: ServiceAccountJson,
  fetchFn: typeof fetch = fetch
): Promise<string | null> {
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

  const res = await fetchFn(sa.token_uri || "https://oauth2.googleapis.com/token", {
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

function resolveEffectiveType(payload: PushPayload): string {
  if (payload.type && payload.type.trim()) return payload.type.trim();
  if (typeof payload.data?.type === "string" && payload.data.type.trim()) {
    return payload.data.type.trim();
  }
  return "alert";
}

function resolveEffectiveChannel(payload: PushPayload, effectiveType: string): PushChannel {
  if (payload.channel === "sentinel" || payload.channel === "watchers" || payload.channel === "routines") {
    return payload.channel;
  }
  if (effectiveType === "vault_approval" || effectiveType === "takeover") return "sentinel";
  if (effectiveType === "watcher") return "watchers";
  return "routines";
}

function resolveAndroidChannelId(channel: PushChannel): string {
  if (channel === "sentinel") return "ruzu_sentinel";
  if (channel === "watchers") return "ruzu_watchers";
  return "ruzu_routines";
}

function resolveEffectiveRoutineId(payload: PushPayload): string | undefined {
  if (payload.routineId && payload.routineId.trim()) return payload.routineId.trim();
  if (typeof payload.data?.routineId === "string" && payload.data.routineId.trim()) {
    return payload.data.routineId.trim();
  }
  return undefined;
}

function resolveApnsCategory(channel: PushChannel, effectiveType: string): string | undefined {
  if (effectiveType === "takeover") return "RUZU_TAKEOVER";
  if (channel === "sentinel" || effectiveType === "vault_approval") return "RUZU_SENTINEL";
  if (channel === "watchers" || effectiveType === "watcher") return "RUZU_WATCHER";
  if (channel === "routines" || effectiveType === "routine") return "RUZU_ROUTINE";
  return undefined;
}

async function sendApnsToDevice(
  cfg: ApnsConfig,
  deviceToken: string,
  payload: PushPayload,
  effectiveType: string,
  channel: PushChannel
): Promise<{ status: number; reason?: string }> {
  const authority = cfg.useSandbox ? "https://api.sandbox.push.apple.com" : "https://api.push.apple.com";
  const jwt = getCachedApnsJwt(cfg);
  const category = resolveApnsCategory(channel, effectiveType);
  const routineId = resolveEffectiveRoutineId(payload);
  const apnsBody = JSON.stringify({
    aps: {
      alert: {
        title: payload.title,
        body: payload.body.slice(0, 180),
      },
      sound: "default",
      ...(category ? { category } : {}),
    },
    ...(payload.data ?? {}),
    type: effectiveType,
    channel,
    ...(payload.deepLink ? { deepLink: payload.deepLink } : {}),
    ...(payload.threadId ? { threadId: payload.threadId } : {}),
    ...(payload.approvalId ? { approvalId: payload.approvalId } : {}),
    ...(routineId ? { routineId } : {}),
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

function stringifyFcmData(
  payload: PushPayload,
  effectiveType: string,
  channel: PushChannel
): Record<string, string> {
  const out: Record<string, string> = {};
  if (payload.data) {
    for (const [k, v] of Object.entries(payload.data)) {
      if (v === undefined || v === null) continue;
      out[k] = typeof v === "string" ? v : JSON.stringify(v);
    }
  }
  out.type = effectiveType;
  out.channel = channel;
  if (payload.deepLink) out.deepLink = payload.deepLink;
  if (payload.threadId) out.threadId = payload.threadId;
  if (payload.approvalId) out.approvalId = payload.approvalId;
  const routineId = resolveEffectiveRoutineId(payload);
  if (routineId) out.routineId = routineId;
  return out;
}

async function sendFcmToDevice(
  sa: ServiceAccountJson,
  accessToken: string,
  deviceToken: string,
  payload: PushPayload,
  effectiveType: string,
  channel: PushChannel,
  fetchFn: typeof fetch = fetch
): Promise<boolean> {
  const res = await fetchFn(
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
            notification: {
              channel_id: resolveAndroidChannelId(channel),
            },
          },
          data: stringifyFcmData(payload, effectiveType, channel),
        },
      }),
    }
  );
  if (!res.ok) {
    const text = await res.text();
    if (res.status === 404 || text.includes("UNREGISTERED")) {
      throw new Error("UNREGISTERED");
    }
    return false;
  }
  return true;
}

function buildRelayRequestBody(
  platform: "ios" | "android",
  record: PushTokenRecord,
  payload: PushPayload,
  effectiveType: string,
  channel: PushChannel
): { body: Record<string, unknown>; encrypted: boolean } {
  const routineId = resolveEffectiveRoutineId(payload);
  const cleanPayload: PushPayload = {
    title: payload.title,
    body: payload.body.slice(0, 240),
    type: effectiveType,
    channel,
    ...(payload.deepLink ? { deepLink: payload.deepLink } : {}),
    ...(payload.threadId ? { threadId: payload.threadId } : {}),
    ...(payload.approvalId ? { approvalId: payload.approvalId } : {}),
    ...(routineId ? { routineId } : {}),
  };

  if (record.push_e2e_key) {
    try {
      const { ivB64, ciphertextB64 } = sealPushPayload(record.push_e2e_key, cleanPayload);
      return {
        encrypted: true,
        body: {
          platform,
          devicePushToken: record.token,
          ivB64,
          ciphertextB64,
          channel,
          type: effectiveType,
          ...(routineId ? { routineId } : {}),
        },
      };
    } catch {
      // Fall back to plaintext only if stored key was somehow malformed
    }
  }

  return {
    encrypted: false,
    body: {
      platform,
      devicePushToken: record.token,
      title: cleanPayload.title,
      body: cleanPayload.body.slice(0, 180),
      type: effectiveType,
      channel,
      ...(cleanPayload.deepLink ? { deepLink: cleanPayload.deepLink } : {}),
      ...(cleanPayload.threadId ? { threadId: cleanPayload.threadId } : {}),
      ...(cleanPayload.approvalId ? { approvalId: cleanPayload.approvalId } : {}),
      ...(routineId ? { routineId } : {}),
    },
  };
}

async function sendViaRelay(
  db: HubDatabase,
  relayUrl: string,
  platform: "ios" | "android",
  record: PushTokenRecord,
  payload: PushPayload,
  effectiveType: string,
  channel: PushChannel,
  fetchFn: typeof fetch
): Promise<{ ok: boolean; encrypted: boolean; status: number }> {
  const { body, encrypted } = buildRelayRequestBody(platform, record, payload, effectiveType, channel);
  const controller = new AbortController();
  const timer = setTimeout(() => controller.abort(), 10_000);
  try {
    const res = await fetchFn(`${relayUrl}/v1/send`, {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify(body),
      signal: controller.signal,
    });
    if (!res.ok) {
      const txt = await res.text().catch(() => "");
      if (txt.includes("UNREGISTERED") || txt.includes("BadDeviceToken") || txt.includes("Unregistered")) {
        db.deletePushToken(record.token);
      }
      return { ok: false, encrypted, status: res.status };
    }
    return { ok: true, encrypted, status: res.status };
  } catch {
    return { ok: false, encrypted, status: 0 };
  } finally {
    clearTimeout(timer);
  }
}

export async function sendPushNotification(
  db: HubDatabase,
  payload: PushPayload,
  opts?: SendPushOptions
): Promise<PushDeliverySummary> {
  const pushStartedAt = Date.now();
  const summary: PushDeliverySummary = { fcm: 0, apns: 0, web: 0, details: [] };
  const effectiveType = resolveEffectiveType(payload);
  const channel = resolveEffectiveChannel(payload, effectiveType);
  const routineId = resolveEffectiveRoutineId(payload);
  const relayStatuses: number[] = [];

  // Quiet Hours enforcement: queue non-urgent pushes into notification_digest_queue
  const quietPrefs = db.getNotificationPrefs();
  const bypassQuiet =
    opts?.bypassQuietHours === true ||
    effectiveType === "test" ||
    effectiveType === "digest" ||
    (channel === "sentinel" && quietPrefs.allowSentinelUrgent);

  if (!bypassQuiet && isInQuietHours(quietPrefs, opts?.nowMs)) {
    db.enqueueNotificationDigest({
      title: payload.title,
      body: payload.body,
      threadId: payload.threadId ?? null,
      routineId: routineId ?? null,
    });
    summary.queuedForDigest = true;
    summary.details.push("queued: quiet_hours");
    try {
      db.recordDiagnostic({
        category: "push",
        level: "info",
        name: "push_dispatch",
        durationMs: Date.now() - pushStartedAt,
        threadId: payload.threadId ?? null,
        message: "Queued for quiet hours digest",
        metadata: {
          effectiveType,
          channel,
          queuedForDigest: true,
          attempted: 0,
          delivered: 0,
        },
      });
    } catch {
      // Non-fatal telemetry
    }
    return summary;
  }

  const records = db.listPushTokenRecords();
  const webSubs = db.listWebPushSubscriptions();
  if (records.length === 0 && webSubs.length === 0) {
    return summary;
  }

  const fetchFn = opts?.fetchImpl ?? fetch;
  const iosRecords = records.filter((r) => inferPushPlatform(r.token, r.platform) === "ios");
  const androidRecords = records.filter((r) => inferPushPlatform(r.token, r.platform) === "android");
  const relayUrl = opts?.relayUrlOverride !== undefined ? opts.relayUrlOverride : getPushRelayUrl();

  if (iosRecords.length > 0) {
    const apnsCfg = loadApnsConfig();
    if (apnsCfg) {
      await Promise.all(
        iosRecords.map(async (rec) => {
          try {
            const res = await sendApnsToDevice(apnsCfg, rec.token, payload, effectiveType, channel);
            if (res.status >= 200 && res.status < 300) {
              summary.apns += 1;
            } else if (
              res.status === 410 ||
              (res.status === 400 && (res.reason === "BadDeviceToken" || res.reason === "Unregistered"))
            ) {
              db.deletePushToken(rec.token);
            }
          } catch {
            // Best-effort APNs delivery
          }
        })
      );
      summary.details.push(`apns(direct): ${summary.apns}/${iosRecords.length}`);
    } else if (relayUrl) {
      let e2eeCount = 0;
      await Promise.all(
        iosRecords.map(async (rec) => {
          const r = await sendViaRelay(db, relayUrl, "ios", rec, payload, effectiveType, channel, fetchFn);
          relayStatuses.push(r.status);
          if (r.ok) {
            summary.apns += 1;
            if (r.encrypted) e2eeCount += 1;
          }
        })
      );
      summary.details.push(`apns(relay): ${summary.apns}/${iosRecords.length} (e2ee=${e2eeCount})`);
    } else {
      summary.details.push(`apns: skipped (${iosRecords.length} device(s), no APNs/relay configured)`);
    }
  }

  if (androidRecords.length > 0) {
    const fcmCfg = loadFcmConfig();
    if (fcmCfg) {
      try {
        const accessToken = await getFcmAccessToken(fcmCfg, fetchFn);
        if (accessToken) {
          await Promise.all(
            androidRecords.map(async (rec) => {
              try {
                const ok = await sendFcmToDevice(
                  fcmCfg,
                  accessToken,
                  rec.token,
                  payload,
                  effectiveType,
                  channel,
                  fetchFn
                );
                if (ok) summary.fcm += 1;
              } catch (err) {
                if (err instanceof Error && err.message === "UNREGISTERED") {
                  db.deletePushToken(rec.token);
                }
              }
            })
          );
          summary.details.push(`fcm(direct): ${summary.fcm}/${androidRecords.length}`);
        }
      } catch {
        summary.details.push("fcm(direct): token_error");
      }
    } else if (relayUrl) {
      let e2eeCount = 0;
      await Promise.all(
        androidRecords.map(async (rec) => {
          const r = await sendViaRelay(db, relayUrl, "android", rec, payload, effectiveType, channel, fetchFn);
          relayStatuses.push(r.status);
          if (r.ok) {
            summary.fcm += 1;
            if (r.encrypted) e2eeCount += 1;
          }
        })
      );
      summary.details.push(`fcm(relay): ${summary.fcm}/${androidRecords.length} (e2ee=${e2eeCount})`);
    } else {
      summary.details.push(`fcm: skipped (${androidRecords.length} device(s), no FCM/relay configured)`);
    }
  }

  if (webSubs.length > 0) {
    const vapid = getOrCreateVapidKeys(db);
    const webPayloadJson = JSON.stringify({
      title: payload.title,
      body: payload.body.slice(0, 240),
      type: effectiveType,
      channel,
      ...(payload.deepLink ? { deepLink: payload.deepLink } : {}),
      ...(payload.threadId ? { threadId: payload.threadId } : {}),
      ...(payload.approvalId ? { approvalId: payload.approvalId } : {}),
      ...(routineId ? { routineId } : {}),
    });
    await Promise.all(
      webSubs.map(async (sub) => {
        const r = await sendWebPushToSubscription(db, vapid, sub, webPayloadJson, channel, opts);
        if (r.ok) summary.web += 1;
      })
    );
    summary.details.push(`web(vapid): ${summary.web}/${webSubs.length}`);
  }

  const attempted = iosRecords.length + androidRecords.length + webSubs.length;
  const delivered = summary.apns + summary.fcm + summary.web;
  const hasFailed = attempted > 0 && delivered < attempted;
  const worstStatus = relayStatuses.find((s) => s === 0 || s >= 400) ?? (relayStatuses[0] ?? null);
  try {
    db.recordDiagnostic({
      category: "push",
      level: hasFailed ? "error" : "info",
      name: "push_dispatch",
      statusCode: worstStatus,
      durationMs: Date.now() - pushStartedAt,
      threadId: payload.threadId ?? null,
      message: hasFailed
        ? `Push delivery incomplete (${delivered}/${attempted}): ${summary.details.join("; ")}`
        : summary.details.join("; "),
      metadata: {
        effectiveType,
        channel,
        attempted,
        delivered,
        fcm: summary.fcm,
        apns: summary.apns,
        web: summary.web,
        details: summary.details,
      },
    });
  } catch {
    // Non-fatal telemetry
  }

  return summary;
}
