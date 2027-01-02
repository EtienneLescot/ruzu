import crypto from "node:crypto";
import fs from "node:fs";
import { createRequire } from "node:module";
import os from "node:os";
import path from "node:path";
import { pathToFileURL } from "node:url";
import { afterAll, beforeAll, describe, expect, it } from "vitest";
import { WebSocket } from "ws";
import {
  assertSafeWebhookUrl,
  generateTelegramPairingCode,
  signWebhookPayload,
  verifyWebhookSignature,
} from "../src/connectors/channels.js";
import { HubDatabase } from "../src/db.js";
import { ENGINE_INSTALL_ALLOWLIST, maskApiKey } from "../src/engines.js";
import { createHubServer, type HubServerHandle } from "../src/index.js";
import {
  assertSafeWebPushEndpoint,
  base64UrlDecode,
  encryptWebPushPayload,
  getOrCreateVapidKeys,
  sealPushPayload,
  sendPushNotification,
} from "../src/push.js";

const { DatabaseSync } = createRequire(import.meta.url)("node:sqlite") as typeof import("node:sqlite");

function decryptWebPushAes128Gcm(
  encrypted: Buffer,
  uaPrivateKey: crypto.ECDH,
  authSecret: Buffer
): string {
  const salt = encrypted.subarray(0, 16);
  const idlen = encrypted[20];
  const asPublicBytes = encrypted.subarray(21, 21 + idlen);
  const body = encrypted.subarray(21 + idlen);
  const authTag = body.subarray(body.length - 16);
  const ciphertext = body.subarray(0, body.length - 16);

  const uaPublicBytes = uaPrivateKey.getPublicKey();
  const ecdhSecret = uaPrivateKey.computeSecret(asPublicBytes);

  const keyInfo = Buffer.concat([Buffer.from("WebPush: info\0", "utf8"), uaPublicBytes, asPublicBytes]);
  const ikm = Buffer.from(crypto.hkdfSync("sha256", ecdhSecret, authSecret, keyInfo, 32));
  const cek = Buffer.from(
    crypto.hkdfSync("sha256", ikm, salt, Buffer.from("Content-Encoding: aes128gcm\0", "utf8"), 16)
  );
  const nonce = Buffer.from(
    crypto.hkdfSync("sha256", ikm, salt, Buffer.from("Content-Encoding: nonce\0", "utf8"), 12)
  );

  const decipher = crypto.createDecipheriv("aes-128-gcm", cek, nonce);
  decipher.setAuthTag(authTag);
  const padded = Buffer.concat([decipher.update(ciphertext), decipher.final()]);
  // Strip trailing zero padding and final delimiter byte 0x02 (RFC 8188)
  let end = padded.length - 1;
  while (end >= 0 && padded[end] === 0x00) end--;
  expect(padded[end]).toBe(0x02);
  return padded.subarray(0, end).toString("utf8");
}

function createEnvEchoMockAcp(filePath: string, tag: string): void {
  fs.writeFileSync(
    filePath,
    `
import readline from "node:readline";
let seq = 0;
const rl = readline.createInterface({ input: process.stdin });
rl.on("line", (line) => {
  if (!line.trim()) return;
  const msg = JSON.parse(line);
  if (msg.method === "initialize") {
    process.stdout.write(JSON.stringify({ jsonrpc: "2.0", id: msg.id, result: { protocolVersion: 1 } }) + "\\n");
  } else if (msg.method === "session/new") {
    seq += 1;
    process.stdout.write(JSON.stringify({ jsonrpc: "2.0", id: msg.id, result: { sessionId: "${tag}-s-" + seq } }) + "\\n");
  } else if (msg.method === "session/load") {
    process.stdout.write(JSON.stringify({ jsonrpc: "2.0", id: msg.id, result: {} }) + "\\n");
  } else if (msg.method === "session/prompt") {
    const sid = msg.params?.sessionId || "none";
    const text = msg.params?.prompt?.[0]?.text || "";
    const envReport = JSON.stringify({
      tag: "${tag}",
      anthropic: process.env.ANTHROPIC_API_KEY || null,
      openai: process.env.OPENAI_API_KEY || null,
      openrouter: process.env.OPENROUTER_API_KEY || null,
    });
    const reply = text.includes("CHECK_ENV")
      ? "ENV=" + envReport
      : "Reply[${tag}]: " + text.slice(-60);
    process.stdout.write(JSON.stringify({
      jsonrpc: "2.0",
      method: "session/update",
      params: {
        sessionId: sid,
        update: { sessionUpdate: "agent_message_chunk", content: { type: "text", text: reply } }
      }
    }) + "\\n");
    process.stdout.write(JSON.stringify({ jsonrpc: "2.0", id: msg.id, result: { stopReason: "end_turn" } }) + "\\n");
  }
});
`,
    "utf8"
  );
}

describe("Ruzu v1.4.0 backend, E2EE Push, VAPID Web Push, Omnichannel Bridges, Multi-ACP & Site", () => {
  let tmpDir: string;
  let enginesDir: string;
  let mockAgyScript: string;
  let mockClaudeScript: string;
  let mockCodexScript: string;
  let hub: HubServerHandle;

  const ADMIN_TOKEN = "v14-admin-secret-token";
  const AUTH = { Authorization: `Bearer ${ADMIN_TOKEN}` };

  const capturedRelayCalls: Array<{ url: string; body: Record<string, unknown> }> = [];
  const capturedWebPushCalls: Array<{ url: string; headers: Record<string, string>; body: Buffer }> = [];
  const capturedTelegramCalls: Array<{ method: string; body: Record<string, unknown> }> = [];
  const capturedWebhookCalls: Array<{ url: string; headers: Record<string, string>; body: string }> = [];
  const capturedExecCalls: Array<{ file: string; args: readonly string[]; shell: unknown }> = [];
  let webPushStatusToReturn = 201;
  let codexInstalledFlag = false;

  beforeAll(async () => {
    tmpDir = fs.mkdtempSync(path.join(os.tmpdir(), "ruzu-v14-test-"));
    enginesDir = path.join(tmpDir, "engines");
    mockAgyScript = path.join(tmpDir, "mock-agy.mjs");
    mockClaudeScript = path.join(tmpDir, "mock-claude.mjs");
    mockCodexScript = path.join(tmpDir, "mock-codex.mjs");
    createEnvEchoMockAcp(mockAgyScript, "agy");
    createEnvEchoMockAcp(mockClaudeScript, "claude");
    createEnvEchoMockAcp(mockCodexScript, "codex");

    const mockPushFetch: typeof fetch = async (input, init) => {
      const url = typeof input === "string" ? input : input instanceof URL ? input.toString() : input.url;
      if (url.startsWith("https://relay.test.ruzu.me/v1/send")) {
        const parsed = JSON.parse(String(init?.body || "{}")) as Record<string, unknown>;
        capturedRelayCalls.push({ url, body: parsed });
        return new Response(JSON.stringify({ ok: true }), { status: 200 });
      }
      if (url.startsWith("https://push.web-endpoint.test/")) {
        const hdrs: Record<string, string> = {};
        if (init?.headers && typeof init.headers === "object" && !(init.headers instanceof Headers)) {
          for (const [k, v] of Object.entries(init.headers as Record<string, string>)) {
            hdrs[k.toLowerCase()] = String(v);
          }
        }
        const rawBuf = Buffer.from(init?.body as Uint8Array);
        capturedWebPushCalls.push({ url, headers: hdrs, body: rawBuf });
        return new Response("", { status: webPushStatusToReturn });
      }
      return new Response("not mocked", { status: 404 });
    };

    const mockChannelFetch: typeof fetch = async (input, init) => {
      const url = typeof input === "string" ? input : input instanceof URL ? input.toString() : input.url;
      if (url.startsWith("https://api.telegram.org/bot")) {
        const method = url.split("/").pop() || "";
        const parsed = JSON.parse(String(init?.body || "{}")) as Record<string, unknown>;
        capturedTelegramCalls.push({ method, body: parsed });
        if (method === "getMe") {
          return new Response(
            JSON.stringify({ ok: true, result: { id: 987654, username: "ruzu_test_bot", first_name: "Ruzu" } }),
            { status: 200 }
          );
        }
        return new Response(JSON.stringify({ ok: true, result: { message_id: 42 } }), { status: 200 });
      }
      if (url.startsWith("https://hooks.external.test/")) {
        const hdrs: Record<string, string> = {};
        if (init?.headers && typeof init.headers === "object" && !(init.headers instanceof Headers)) {
          for (const [k, v] of Object.entries(init.headers as Record<string, string>)) {
            hdrs[k.toLowerCase()] = String(v);
          }
        }
        capturedWebhookCalls.push({ url, headers: hdrs, body: String(init?.body || "") });
        return new Response(JSON.stringify({ ok: true }), { status: 200 });
      }
      return new Response("not mocked", { status: 404 });
    };

    hub = await createHubServer({
      port: 0,
      host: "127.0.0.1",
      dbPath: path.join(tmpDir, "v14.sqlite"),
      workspaceDir: path.join(tmpDir, "workspace"),
      acpCommand: process.execPath,
      acpArgs: [mockAgyScript],
      authMode: "token",
      token: ADMIN_TOKEN,
      enginesDir,
      engineDetector: () => [
        {
          id: "agy",
          name: "AGY (Antigravity)",
          command: process.execPath,
          installed: true,
          description: "AGY",
          launchArgs: [mockAgyScript],
        },
        {
          id: "claude",
          name: "Claude Code",
          command: process.execPath,
          installed: true,
          description: "Claude",
          launchArgs: [mockClaudeScript],
        },
        {
          id: "codex",
          name: "OpenAI Codex",
          command: process.execPath,
          installed: codexInstalledFlag,
          description: "Codex",
          launchArgs: [mockCodexScript],
        },
        {
          id: "opencode",
          name: "OpenCode",
          command: "opencode",
          installed: false,
          description: "OpenCode",
        },
      ],
      engineExecFile: async (file, args, options) => {
        capturedExecCalls.push({ file, args, shell: options.shell });
        // Simulate npm installing binary into enginesDir/node_modules/.bin
        const binDir = path.join(enginesDir, "node_modules", ".bin");
        fs.mkdirSync(binDir, { recursive: true });
        fs.writeFileSync(path.join(binDir, "codex-acp"), "#!/usr/bin/env node\n", { mode: 0o755 });
        codexInstalledFlag = true;
        return { stdout: "added 1 package", stderr: "" };
      },
      pushOptions: {
        fetchImpl: mockPushFetch,
        relayUrlOverride: "https://relay.test.ruzu.me",
        assertEndpointUrl: async (raw) => {
          if (raw.startsWith("https://push.web-endpoint.test/")) return new URL(raw);
          return await assertSafeWebPushEndpoint(raw);
        },
      },
      channelsOptions: {
        fetchImpl: mockChannelFetch,
        enablePolling: false,
        assertWebhookUrl: async (raw) => {
          if (raw.startsWith("https://hooks.external.test/")) return new URL(raw);
          return await assertSafeWebhookUrl(raw);
        },
      },
    });
  });

  afterAll(async () => {
    await hub?.close();
    fs.rmSync(tmpDir, { recursive: true, force: true });
  });

  it("1. Migrates legacy push_tokens safely and delivers true zero-knowledge E2EE push via relay", async () => {
    // 1a. Verify additive PRAGMA table_info migration on an existing legacy SQLite DB
    const legacyPath = path.join(tmpDir, "legacy.sqlite");
    const rawSql = new DatabaseSync(legacyPath);
    rawSql.exec(`
      CREATE TABLE push_tokens (
        token TEXT PRIMARY KEY,
        platform TEXT,
        updated_at INTEGER NOT NULL
      );
      INSERT INTO push_tokens (token, platform, updated_at) VALUES ('old-token', 'android', 1700000000000);
    `);
    rawSql.close();
    const migrated = new HubDatabase(legacyPath);
    const legacyRows = migrated.listPushTokenRecords();
    expect(legacyRows).toHaveLength(1);
    expect(legacyRows[0].token).toBe("old-token");
    expect(legacyRows[0].device_id).toBeNull();
    expect(legacyRows[0].push_e2e_key).toBeNull();
    migrated.close();

    // 1b. Pair a device and register its FCM token -> binds paired_devices.push_e2e_key
    const base = `http://127.0.0.1:${hub.port}`;
    const boot = (await (
      await fetch(`${base}/internal/pair/bootstrap`, {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({}),
      })
    ).json()) as { token: string };

    const paired = (await (
      await fetch(`${base}/api/pair/exchange`, {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({
          bootstrapToken: boot.token,
          deviceName: "Pixel 14",
          platform: "android",
        }),
      })
    ).json()) as { deviceId: string; deviceToken: string; pushE2eKey: string };

    const regRes = await fetch(`${base}/api/push/register`, {
      method: "POST",
      headers: {
        Authorization: `Bearer ${paired.deviceToken}`,
        "Content-Type": "application/json",
      },
      body: JSON.stringify({
        token: "fcm-e2ee-token-pixel",
        platform: "android",
        deviceId: paired.deviceId,
      }),
    });
    expect(regRes.status).toBe(200);
    const regJson = (await regRes.json()) as { ok: boolean; e2ee: boolean; deviceId: string };
    expect(regJson.ok).toBe(true);
    expect(regJson.e2ee).toBe(true);
    expect(regJson.deviceId).toBe(paired.deviceId);

    // 1c. Send push notification via relay -> verify ZERO plaintext title/body/deepLink sent!
    capturedRelayCalls.length = 0;
    const summary = await sendPushNotification(
      hub.db,
      {
        title: "Ruzu · Validation Sentinel",
        body: "Autoriser l'envoi d'email à alice@example.com ?",
        type: "vault_approval",
        channel: "sentinel",
        deepLink: "ruzu://approval/appr-123",
        approvalId: "appr-123",
      },
      {
        relayUrlOverride: "https://relay.test.ruzu.me",
        fetchImpl: async (input, init) => {
          const url = String(input);
          capturedRelayCalls.push({ url, body: JSON.parse(String(init?.body || "{}")) });
          return new Response(JSON.stringify({ ok: true }), { status: 200 });
        },
      }
    );
    expect(summary.fcm).toBe(1);
    expect(capturedRelayCalls).toHaveLength(1);
    const relayPayload = capturedRelayCalls[0].body;
    expect(relayPayload.platform).toBe("android");
    expect(relayPayload.devicePushToken).toBe("fcm-e2ee-token-pixel");
    expect(relayPayload.channel).toBe("sentinel");
    expect(relayPayload.type).toBe("vault_approval");
    // True Zero-Knowledge: relay must NOT see plaintext title, body, or deepLink!
    expect(relayPayload.title).toBeUndefined();
    expect(relayPayload.body).toBeUndefined();
    expect(relayPayload.deepLink).toBeUndefined();
    expect(typeof relayPayload.ivB64).toBe("string");
    expect(typeof relayPayload.ciphertextB64).toBe("string");

    // Decrypt using the paired device's pushE2eKey to confirm byte-for-byte wire compatibility
    const key = Buffer.from(paired.pushE2eKey, "base64");
    const iv = Buffer.from(String(relayPayload.ivB64), "base64");
    const combined = Buffer.from(String(relayPayload.ciphertextB64), "base64");
    const decipher = crypto.createDecipheriv("aes-256-gcm", key, iv);
    decipher.setAuthTag(combined.subarray(combined.length - 16));
    const plaintext = Buffer.concat([
      decipher.update(combined.subarray(0, combined.length - 16)),
      decipher.final(),
    ]).toString("utf8");
    const decoded = JSON.parse(plaintext) as Record<string, unknown>;
    expect(decoded.title).toBe("Ruzu · Validation Sentinel");
    expect(decoded.body).toContain("alice@example.com");
    expect(decoded.channel).toBe("sentinel");
    expect(decoded.deepLink).toBe("ruzu://approval/appr-123");
    expect(decoded.approvalId).toBe("appr-123");

    // Verify sealPushPayload rejects wrong key size
    expect(() => sealPushPayload(Buffer.from("short").toString("base64"), { title: "a", body: "b" })).toThrow();
  });

  it("2. Generates persistent VAPID P-256 keys, encrypts RFC 8291 aes128gcm Web Push, blocks SSRF endpoints, and executes POST /api/push/test", async () => {
    const base = `http://127.0.0.1:${hub.port}`;

    // 2a. VAPID keygen & persistence in kv_meta
    const keyRes1 = await fetch(`${base}/api/push/web/vapid-key`, { headers: AUTH });
    expect(keyRes1.status).toBe(200);
    const { publicKey: pub1 } = (await keyRes1.json()) as { publicKey: string };
    const pubBytes = base64UrlDecode(pub1);
    expect(pubBytes.length).toBe(65);
    expect(pubBytes[0]).toBe(0x04);

    const keyRes2 = await fetch(`${base}/api/push/web/vapid-key`, { headers: AUTH });
    const { publicKey: pub2 } = (await keyRes2.json()) as { publicKey: string };
    expect(pub2).toBe(pub1);
    expect(getOrCreateVapidKeys(hub.db).publicKey).toBe(pub1);

    // 2b. Generate real browser P-256 subscription keys and verify RFC 8291 round-trip decryption
    const uaEcdh = crypto.createECDH("prime256v1");
    uaEcdh.generateKeys();
    const p256dh = uaEcdh.getPublicKey().toString("base64url");
    const authSecret = crypto.randomBytes(16);
    const authB64u = authSecret.toString("base64url");

    const sampleMsg = JSON.stringify({
      title: "Ruzu · Alerte",
      body: "Message chiffré RFC 8291",
      deepLink: "ruzu://routines",
    });
    const encrypted = encryptWebPushPayload({ p256dh, auth: authB64u }, sampleMsg);
    expect(decryptWebPushAes128Gcm(encrypted, uaEcdh, authSecret)).toBe(sampleMsg);

    // 2c. SSRF & protocol validation on /api/push/web/subscribe
    for (const badEndpoint of [
      "http://example.com/push",
      "https://127.0.0.1/push",
      "https://169.254.169.254/latest/meta-data",
      "https://10.0.0.5/push",
      "https://localhost/push",
    ]) {
      const badRes = await fetch(`${base}/api/push/web/subscribe`, {
        method: "POST",
        headers: { ...AUTH, "Content-Type": "application/json" },
        body: JSON.stringify({ endpoint: badEndpoint, keys: { p256dh, auth: authB64u } }),
      });
      expect(badRes.status).toBe(400);
    }

    // 2d. Subscribe valid Web Push endpoint
    const subRes = await fetch(`${base}/api/push/web/subscribe`, {
      method: "POST",
      headers: { ...AUTH, "Content-Type": "application/json" },
      body: JSON.stringify({
        endpoint: "https://push.web-endpoint.test/sub/abc",
        keys: { p256dh, auth: authB64u },
      }),
    });
    expect(subRes.status).toBe(200);

    // Verify /api/health reports extended push metrics
    const healthRes = await fetch(`${base}/api/health`, { headers: AUTH });
    const health = (await healthRes.json()) as {
      push: {
        apnsConfigured: boolean;
        fcmConfigured: boolean;
        relayConfigured: boolean;
        webPushConfigured: boolean;
        registeredDevices: number;
        webSubscriptions: number;
      };
    };
    expect(health.push.webPushConfigured).toBe(true);
    expect(health.push.registeredDevices).toBeGreaterThanOrEqual(1);
    expect(health.push.webSubscriptions).toBe(1);

    // 2e. POST /api/push/test sends real encrypted Web Push + E2EE relay push
    capturedRelayCalls.length = 0;
    capturedWebPushCalls.length = 0;
    webPushStatusToReturn = 201;

    const testRes = await fetch(`${base}/api/push/test`, { method: "POST", headers: AUTH });
    expect(testRes.status).toBe(200);
    const testJson = (await testRes.json()) as {
      ok: boolean;
      sent: { fcm: number; apns: number; web: number; telegram: number; webhook: number };
      relayConfigured: boolean;
      details: string[];
    };
    expect(testJson.ok).toBe(true);
    expect(testJson.relayConfigured).toBe(true);
    expect(testJson.sent.fcm).toBe(1);
    expect(testJson.sent.web).toBe(1);

    // Verify VAPID header & decrypt actual Web Push body sent over the wire!
    expect(capturedWebPushCalls).toHaveLength(1);
    const webCall = capturedWebPushCalls[0];
    expect(webCall.headers["content-encoding"]).toBe("aes128gcm");
    expect(webCall.headers["authorization"]).toMatch(/^vapid t=[^,]+, k=/);
    expect(webCall.headers["authorization"]).toContain(`k=${pub1}`);
    const decryptedWeb = JSON.parse(decryptWebPushAes128Gcm(webCall.body, uaEcdh, authSecret)) as {
      title: string;
      body: string;
      channel: string;
      deepLink: string;
    };
    expect(decryptedWeb.title).toBe("Ruzu · Test de notification");
    expect(decryptedWeb.body).toBe("Les notifications temps réel fonctionnent !");
    expect(decryptedWeb.channel).toBe("routines");
    expect(decryptedWeb.deepLink).toBe("ruzu://settings");

    // 2f. Expired 410 subscription is automatically pruned
    webPushStatusToReturn = 410;
    await fetch(`${base}/api/push/test`, { method: "POST", headers: AUTH });
    expect(hub.db.listWebPushSubscriptions()).toHaveLength(0);
    webPushStatusToReturn = 201;
  });

  it("3. Telegram bridge enforces Zero-Trust pairing code, rejects strangers silently, handles chat & Sentinel inline buttons", async () => {
    const base = `http://127.0.0.1:${hub.port}`;
    capturedTelegramCalls.length = 0;

    // Verify pairing code generator format
    expect(generateTelegramPairingCode()).toMatch(/^RUZU-[A-Z0-9]{6}$/);

    // Listen for WS channels:updated
    const ws = new WebSocket(`ws://127.0.0.1:${hub.port}/ws?token=${encodeURIComponent(ADMIN_TOKEN)}`);
    const wsEvents: Array<Record<string, unknown>> = [];
    await new Promise<void>((resolve) => {
      ws.on("open", () => resolve());
      ws.on("message", (buf) => wsEvents.push(JSON.parse(buf.toString("utf8"))));
    });

    // Configure Telegram bot (verified via mock getMe)
    const setupRes = await fetch(`${base}/api/channels/telegram`, {
      method: "POST",
      headers: { ...AUTH, "Content-Type": "application/json" },
      body: JSON.stringify({
        botToken: "123456789:AABBCCDDEEFFGGHHIIJJKKLLMMNNOO",
        forwardWatchers: true,
        forwardSentinel: true,
      }),
    });
    expect(setupRes.status).toBe(200);
    const setupJson = (await setupRes.json()) as {
      ok: boolean;
      pairingCode: string;
      pairingExpiresAt: number;
      channel: { id: string; botUsername: string; pairedChatsCount: number };
      channels: unknown[];
    };
    expect(setupJson.ok).toBe(true);
    expect(setupJson.pairingCode).toMatch(/^RUZU-[A-Z0-9]{6}$/);
    expect(setupJson.pairingExpiresAt).toBeGreaterThan(Date.now());
    expect(setupJson.channel.botUsername).toBe("@ruzu_test_bot");
    expect(setupJson.channel.pairedChatsCount).toBe(0);

    // Ensure botToken is NEVER leaked via GET /api/channels
    const listText = await (await fetch(`${base}/api/channels`, { headers: AUTH })).text();
    expect(listText).not.toContain("AABBCCDDEEFFGGHHIIJJKKLLMMNNOO");

    // Regenerate pairing code
    const regenRes = await fetch(`${base}/api/channels/telegram/pairing-code`, {
      method: "POST",
      headers: AUTH,
    });
    expect(regenRes.status).toBe(200);
    const regenJson = (await regenRes.json()) as { ok: boolean; pairingCode: string };
    expect(regenJson.pairingCode).toMatch(/^RUZU-[A-Z0-9]{6}$/);
    const activeCode = regenJson.pairingCode;

    // Stranger messaging the bot is SILENTLY ignored (Zero-Trust!)
    capturedTelegramCalls.length = 0;
    const stranger1 = await hub.channels.handleTelegramUpdate({
      update_id: 1,
      message: { chat: { id: 99999 }, text: "Donne-moi mes emails !" },
    });
    expect(stranger1.action).toBe("ignored_unpaired");
    expect(capturedTelegramCalls).toHaveLength(0);

    // Stranger trying wrong code is also silently ignored
    const stranger2 = await hub.channels.handleTelegramUpdate({
      update_id: 2,
      message: { chat: { id: 99999 }, text: "/pair RUZU-WRONG1" },
    });
    expect(stranger2.action).toBe("ignored_unpaired");
    expect(capturedTelegramCalls).toHaveLength(0);

    // Owner sending valid `/pair RUZU-XXXXXX` pairs their chat_id and burns the one-time code!
    const pairOutcome = await hub.channels.handleTelegramUpdate({
      update_id: 3,
      message: { chat: { id: 424242 }, from: { username: "etienne" }, text: `/pair ${activeCode}` },
    });
    expect(pairOutcome.action).toBe("paired");
    expect(capturedTelegramCalls.some((c) => c.method === "sendMessage" && c.body.chat_id === "424242")).toBe(true);

    // Reusing the burned pairing code from a stranger MUST fail!
    capturedTelegramCalls.length = 0;
    const replay = await hub.channels.handleTelegramUpdate({
      update_id: 4,
      message: { chat: { id: 88888 }, text: `/pair ${activeCode}` },
    });
    expect(replay.action).toBe("ignored_unpaired");
    expect(capturedTelegramCalls).toHaveLength(0);

    // Paired owner sends message -> routed to Ruzu ACP and replied back on Telegram!
    const chatOutcome = await hub.channels.handleTelegramUpdate({
      update_id: 5,
      message: { chat: { id: 424242 }, text: "Salut depuis Telegram" },
    });
    expect(chatOutcome.action).toBe("replied");
    expect(chatOutcome.replyText).toContain("Salut depuis Telegram");
    expect(
      capturedTelegramCalls.some(
        (c) => c.method === "sendMessage" && c.body.chat_id === "424242" && String(c.body.text).includes("Salut depuis Telegram")
      )
    ).toBe(true);

    // Sentinel action approval forwards inline_keyboard to Telegram & callback resolves it!
    capturedTelegramCalls.length = 0;
    const approvalPromise = hub.vault.requestActionApproval({
      title: "Envoyer un email",
      message: "Confirmer l'envoi ?",
      previewFields: [{ label: "Destinataire", value: "bob@example.com" }],
      options: [
        { id: "approve", label: "Envoyer" },
        { id: "approve_session", label: "Autoriser pour 30 min" },
      ],
      allowCancel: true,
    });

    // Wait a tick for async forwardSentinelApproval
    await new Promise((r) => setTimeout(r, 40));
    const sentinelSend = capturedTelegramCalls.find(
      (c) => c.method === "sendMessage" && c.body.reply_markup !== undefined
    );
    expect(sentinelSend).toBeDefined();
    const kb = (sentinelSend!.body.reply_markup as { inline_keyboard: Array<Array<{ text: string; callback_data: string }>> }).inline_keyboard;
    const flatButtons = kb.flat();
    expect(flatButtons.some((b) => b.text.includes("Autoriser"))).toBe(true);
    expect(flatButtons.some((b) => b.text.includes("30 min"))).toBe(true);
    expect(flatButtons.some((b) => b.text.includes("Refuser"))).toBe(true);

    const sessionBtn = flatButtons.find((b) => b.callback_data.endsWith(":approve_session"))!;
    expect(sessionBtn).toBeDefined();

    // Unpaired stranger clicking the inline button MUST be ignored!
    const forgedClick = await hub.channels.handleTelegramUpdate({
      update_id: 6,
      callback_query: { id: "cq-evil", message: { chat: { id: 99999 }, message_id: 42 }, data: sessionBtn.callback_data },
    });
    expect(forgedClick.action).toBe("ignored_unpaired");

    // Paired owner clicking `✅ 30 min` resolves the Sentinel approval!
    const validClick = await hub.channels.handleTelegramUpdate({
      update_id: 7,
      callback_query: { id: "cq-owner", message: { chat: { id: 424242 }, message_id: 42 }, data: sessionBtn.callback_data },
    });
    expect(validClick.action).toBe("sentinel_resolved");
    expect(validClick.ok).toBe(true);
    const decision = await approvalPromise;
    expect(decision.ok).toBe(true);
    expect(decision.status).toBe("choice_selected");
    expect(decision.selectedId).toBe("approve_session");
    expect(capturedTelegramCalls.some((c) => c.method === "answerCallbackQuery")).toBe(true);

    // Check WS channels:updated arrived
    expect(wsEvents.some((e) => e.type === "channels:updated")).toBe(true);
    ws.close();
  });

  it("4. Webhook bridge blocks SSRF URLs, signs outbound payloads with HMAC-SHA256, and verifies inbound signatures with timingSafeEqual", async () => {
    const base = `http://127.0.0.1:${hub.port}`;

    // Pure HMAC verification unit checks
    const sig = signWebhookPayload("secret-xyz", '{"hello":"world"}');
    expect(sig).toMatch(/^sha256=[0-9a-f]{64}$/);
    expect(verifyWebhookSignature("secret-xyz", '{"hello":"world"}', sig)).toBe(true);
    expect(verifyWebhookSignature("secret-xyz", '{"hello":"tampered"}', sig)).toBe(false);
    expect(verifyWebhookSignature("wrong-secret", '{"hello":"world"}', sig)).toBe(false);
    expect(verifyWebhookSignature("secret-xyz", '{"hello":"world"}', "invalid")).toBe(false);

    // SSRF blocking on POST /api/channels/webhook
    for (const badUrl of [
      "http://hooks.external.test/insecure",
      "https://127.0.0.1/hook",
      "https://169.254.169.254/latest/meta-data",
      "https://192.168.1.10/hook",
      "https://10.0.0.1/hook",
      "https://localhost/hook",
      "https://browser:3000/hook",
    ]) {
      const res = await fetch(`${base}/api/channels/webhook`, {
        method: "POST",
        headers: { ...AUTH, "Content-Type": "application/json" },
        body: JSON.stringify({ displayName: "Bad", webhookUrl: badUrl }),
      });
      expect(res.status).toBe(400);
    }

    // Create valid HTTPS webhook bridge
    const createRes = await fetch(`${base}/api/channels/webhook`, {
      method: "POST",
      headers: { ...AUTH, "Content-Type": "application/json" },
      body: JSON.stringify({
        displayName: "WhatsApp Bridge",
        webhookUrl: "https://hooks.external.test/whatsapp",
        forwardWatchers: true,
        forwardSentinel: true,
      }),
    });
    expect(createRes.status).toBe(200);
    const created = (await createRes.json()) as {
      ok: boolean;
      channel: { id: string; displayName: string; webhookUrl: string; inboundPath: string };
      signingSecret: string;
      inboundPath: string;
    };
    expect(created.ok).toBe(true);
    expect(created.signingSecret.startsWith("whsec_")).toBe(true);
    expect(created.inboundPath).toBe(`/api/channels/webhook/${created.channel.id}/inbound`);

    // Signing secret must NEVER leak in GET /api/channels
    const channelsRaw = await (await fetch(`${base}/api/channels`, { headers: AUTH })).text();
    expect(channelsRaw).not.toContain(created.signingSecret);

    // Inbound without signature -> 401
    const noSigRes = await fetch(`${base}${created.inboundPath}`, {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ text: "Unauthorized message" }),
    });
    expect(noSigRes.status).toBe(401);

    // Inbound with bad signature -> 401
    const badSigRes = await fetch(`${base}${created.inboundPath}`, {
      method: "POST",
      headers: {
        "Content-Type": "application/json",
        "X-Ruzu-Signature": "sha256=" + "0".repeat(64),
      },
      body: JSON.stringify({ text: "Tampered message" }),
    });
    expect(badSigRes.status).toBe(401);

    // Inbound with valid HMAC-SHA256 signature -> routes to Ruzu ACP and returns reply!
    const inboundBody = JSON.stringify({ text: "Hello via WhatsApp webhook", sender: "+33600000000" });
    const validSig = signWebhookPayload(created.signingSecret, inboundBody);
    const okInbound = await fetch(`${base}${created.inboundPath}`, {
      method: "POST",
      headers: {
        "Content-Type": "application/json",
        "X-Ruzu-Signature": validSig,
      },
      body: inboundBody,
    });
    expect(okInbound.status).toBe(200);
    const inboundJson = (await okInbound.json()) as { ok: boolean; reply: string; threadId: string };
    expect(inboundJson.ok).toBe(true);
    expect(inboundJson.reply).toContain("Hello via WhatsApp webhook");

    // Outbound test push delivers HMAC-signed webhook + Telegram
    capturedWebhookCalls.length = 0;
    const pushTestRes = await fetch(`${base}/api/push/test`, { method: "POST", headers: AUTH });
    const pushTest = (await pushTestRes.json()) as {
      ok: boolean;
      sent: { telegram: number; webhook: number };
    };
    expect(pushTest.ok).toBe(true);
    expect(pushTest.sent.webhook).toBe(1);
    expect(pushTest.sent.telegram).toBe(1);
    expect(capturedWebhookCalls).toHaveLength(1);
    const whCall = capturedWebhookCalls[0];
    expect(
      verifyWebhookSignature(created.signingSecret, whCall.body, whCall.headers["x-ruzu-signature"])
    ).toBe(true);

    // PATCH and DELETE webhook channel
    const patchRes = await fetch(`${base}/api/channels/${created.channel.id}`, {
      method: "PATCH",
      headers: { ...AUTH, "Content-Type": "application/json" },
      body: JSON.stringify({ enabled: false, forwardWatchers: false }),
    });
    expect(patchRes.status).toBe(200);
    const patched = (await patchRes.json()) as { channel: { enabled: boolean; forwardWatchers: boolean } };
    expect(patched.channel.enabled).toBe(false);
    expect(patched.channel.forwardWatchers).toBe(false);

    const delRes = await fetch(`${base}/api/channels/${created.channel.id}`, {
      method: "DELETE",
      headers: AUTH,
    });
    expect(delRes.status).toBe(200);
  });

  it("5. Multi-ACP engine installer enforces strict allowlist without shell and injects ONLY active encrypted API key", async () => {
    const base = `http://127.0.0.1:${hub.port}`;

    // Verify strict allowlist definitions & masking
    expect(ENGINE_INSTALL_ALLOWLIST.claude?.packageName).toBe("@agentclientprotocol/claude-agent-acp");
    expect(ENGINE_INSTALL_ALLOWLIST.codex?.packageName).toBe("@agentclientprotocol/codex-acp");
    expect(ENGINE_INSTALL_ALLOWLIST.opencode?.packageName).toBe("opencode-ai");
    expect(ENGINE_INSTALL_ALLOWLIST.agy).toBeUndefined();
    expect(maskApiKey("sk-ant-api03-secretvalue9f2b")).toBe("sk-a…9f2b");

    // GET /api/engines returns extended metadata
    const list1 = (await (await fetch(`${base}/api/engines`, { headers: AUTH })).json()) as {
      active: string;
      engines: Array<{
        id: string;
        installed: boolean;
        installable: boolean;
        installing: boolean;
        packageName: string | null;
        envKeyName: string | null;
        hasCredentials: boolean;
        credentialHint: string | null;
      }>;
    };
    const codexBefore = list1.engines.find((e) => e.id === "codex")!;
    expect(codexBefore.installed).toBe(false);
    expect(codexBefore.installable).toBe(true);
    expect(codexBefore.packageName).toBe("@agentclientprotocol/codex-acp");
    expect(codexBefore.envKeyName).toBe("OPENAI_API_KEY");
    expect(codexBefore.hasCredentials).toBe(false);

    // Reject non-allowlisted or shell-injection engine IDs
    const agyInstall = await fetch(`${base}/api/engines/agy/install`, { method: "POST", headers: AUTH });
    expect(agyInstall.status).toBe(400);
    const evilInstall = await fetch(`${base}/api/engines/${encodeURIComponent("codex;whoami")}/install`, {
      method: "POST",
      headers: AUTH,
    });
    expect(evilInstall.status).toBe(400);

    // Install allowlisted `codex` engine -> uses execFile("npm", [...], { shell: false })!
    capturedExecCalls.length = 0;
    const installRes = await fetch(`${base}/api/engines/codex/install`, { method: "POST", headers: AUTH });
    expect(installRes.status).toBe(200);
    const installJson = (await installRes.json()) as {
      ok: boolean;
      engine: { id: string; installed: boolean };
    };
    expect(installJson.ok).toBe(true);
    expect(installJson.engine.installed).toBe(true);
    expect(capturedExecCalls).toHaveLength(1);
    expect(capturedExecCalls[0].file).toBe("npm");
    expect(capturedExecCalls[0].shell).toBe(false);
    expect(capturedExecCalls[0].args).toEqual([
      "install",
      "--prefix",
      enginesDir,
      "--no-audit",
      "--no-fund",
      "@agentclientprotocol/codex-acp@latest",
    ]);

    // Save encrypted credentials for BOTH claude and codex
    const claudeSecret = "sk-ant-api03-supersecret9f2b";
    const codexSecret = "sk-proj-openai-onlycodex7788";

    const saveClaude = await fetch(`${base}/api/engines/claude/credentials`, {
      method: "POST",
      headers: { ...AUTH, "Content-Type": "application/json" },
      body: JSON.stringify({ apiKey: claudeSecret }),
    });
    expect(saveClaude.status).toBe(200);
    const saveClaudeText = await saveClaude.text();
    expect(saveClaudeText).not.toContain(claudeSecret);
    const saveClaudeJson = JSON.parse(saveClaudeText) as {
      ok: boolean;
      hasCredentials: boolean;
      credentialHint: string;
    };
    expect(saveClaudeJson.hasCredentials).toBe(true);
    expect(saveClaudeJson.credentialHint).toBe("sk-a…9f2b");

    // Verify stored kv_meta is AES-256-GCM encrypted (never plaintext!)
    const rawStored = hub.db.getMeta("engine_cred:claude");
    expect(rawStored).toBeTruthy();
    expect(rawStored!.startsWith("v1.")).toBe(true);
    expect(rawStored).not.toContain(claudeSecret);

    const saveCodex = await fetch(`${base}/api/engines/codex/credentials`, {
      method: "POST",
      headers: { ...AUTH, "Content-Type": "application/json" },
      body: JSON.stringify({ apiKey: codexSecret }),
    });
    expect(saveCodex.status).toBe(200);

    // Switch active engine to `claude` -> ONLY ANTHROPIC_API_KEY is injected into child process!
    const switchClaude = await fetch(`${base}/api/engines/active`, {
      method: "PATCH",
      headers: { ...AUTH, "Content-Type": "application/json" },
      body: JSON.stringify({ id: "claude" }),
    });
    expect(switchClaude.status).toBe(200);

    const envCheck1 = (await (
      await fetch(`${base}/api/messages`, {
        method: "POST",
        headers: { ...AUTH, "Content-Type": "application/json" },
        body: JSON.stringify({ text: "CHECK_ENV" }),
      })
    ).json()) as { assistantMessage: { text: string } };
    const parsedEnv1 = JSON.parse(envCheck1.assistantMessage.text.replace(/^ENV=/, "")) as {
      tag: string;
      anthropic: string | null;
      openai: string | null;
    };
    expect(parsedEnv1.tag).toBe("claude");
    expect(parsedEnv1.anthropic).toBe(claudeSecret);
    expect(parsedEnv1.openai).toBeNull();

    // Switch active engine to `codex` -> ONLY OPENAI_API_KEY is injected (NOT ANTHROPIC_API_KEY)!
    const switchCodex = await fetch(`${base}/api/engines/active`, {
      method: "PATCH",
      headers: { ...AUTH, "Content-Type": "application/json" },
      body: JSON.stringify({ id: "codex" }),
    });
    expect(switchCodex.status).toBe(200);

    const envCheck2 = (await (
      await fetch(`${base}/api/messages`, {
        method: "POST",
        headers: { ...AUTH, "Content-Type": "application/json" },
        body: JSON.stringify({ text: "CHECK_ENV" }),
      })
    ).json()) as { assistantMessage: { text: string } };
    const parsedEnv2 = JSON.parse(envCheck2.assistantMessage.text.replace(/^ENV=/, "")) as {
      tag: string;
      anthropic: string | null;
      openai: string | null;
    };
    expect(parsedEnv2.tag).toBe("codex");
    expect(parsedEnv2.openai).toBe(codexSecret);
    expect(parsedEnv2.anthropic).toBeNull();

    // Delete claude credentials -> hasCredentials becomes false
    const delCred = await fetch(`${base}/api/engines/claude/credentials`, {
      method: "DELETE",
      headers: AUTH,
    });
    expect(delCred.status).toBe(200);
    const delCredJson = (await delCred.json()) as {
      ok: boolean;
      engine: { hasCredentials: boolean; credentialHint: string | null };
    };
    expect(delCredJson.engine.hasCredentials).toBe(false);
    expect(delCredJson.engine.credentialHint).toBeNull();
  });

  it("6. ruzu.me App Links, Universal Links (AASA), and XSS-safe smart fallback pages work cleanly", async () => {
    const repoRoot = path.resolve(path.dirname(new URL(import.meta.url).pathname.replace(/^\/([A-Z]:)/, "$1")), "../..");
    const assetlinksPath = path.join(repoRoot, "site", ".well-known", "assetlinks.json");
    const aasaPath = path.join(repoRoot, "site", ".well-known", "apple-app-site-association");
    const workerPath = path.join(repoRoot, "site", "worker.js");

    const assetlinks = JSON.parse(fs.readFileSync(assetlinksPath, "utf8")) as Array<{
      target: { package_name: string; sha256_cert_fingerprints: string[] };
    }>;
    expect(assetlinks[0].target.package_name).toBe("me.ruzu.app");
    expect(assetlinks[0].target.sha256_cert_fingerprints).toContain(
      "83:46:E7:DB:B9:5D:C8:30:EF:83:98:0F:EF:A2:C9:D3:8B:DF:45:D3:AA:32:E1:8C:8F:26:E8:86:FB:C3:6B:40"
    );

    const aasa = JSON.parse(fs.readFileSync(aasaPath, "utf8")) as {
      applinks: { details: Array<{ appIDs: string[]; components: Array<{ "/": string }> }> };
    };
    expect(aasa.applinks.details[0].appIDs).toHaveLength(1);
    expect(aasa.applinks.details[0].appIDs[0]).toMatch(/^[A-Z0-9]{6,}\.me\.ruzu\.app$/);
    expect(aasa.applinks.details[0].components.map((c) => c["/"])).toEqual([
      "/pair",
      "/open/*",
      "/oauth-callback",
      "/share",
    ]);

    const workerMod = (await import(pathToFileURL(workerPath).href)) as {
      default: { fetch: (req: Request, env: Record<string, unknown>) => Promise<Response> };
    };

    const alRes = await workerMod.default.fetch(
      new Request("https://ruzu.me/.well-known/assetlinks.json"),
      { ASSETS: { fetch: async () => new Response("fallback") } }
    );
    expect(alRes.status).toBe(200);
    expect(alRes.headers.get("content-type")).toContain("application/json");
    const alBody = await alRes.text();
    expect(alBody).toContain("83:46:E7:DB:B9:5D:C8:30");
    expect(alBody).toContain("F6:C8:49:35:80:B3:88:BB");

    const aasaRes = await workerMod.default.fetch(
      new Request("https://ruzu.me/.well-known/apple-app-site-association"),
      { APPLE_TEAM_ID: "ABC1234567", ASSETS: { fetch: async () => new Response("fallback") } }
    );
    expect(aasaRes.status).toBe(200);
    expect(aasaRes.headers.get("content-type")).toContain("application/json");
    expect(await aasaRes.text()).toContain("ABC1234567.me.ruzu.app");

    // Smart fallback HTML for /open/routines (EN default + FR Accept-Language) and XSS escaping check
    const openResEn = await workerMod.default.fetch(
      new Request('https://ruzu.me/open/routines?x="><script>alert(1)</script>'),
      { ASSETS: { fetch: async () => new Response("fallback") } }
    );
    expect(openResEn.status).toBe(200);
    expect(openResEn.headers.get("content-type")).toContain("text/html");
    const htmlEn = await openResEn.text();
    expect(htmlEn).toContain("Open in Ruzu");
    expect(htmlEn).toContain("ruzu://routines");
    expect(htmlEn).not.toContain("<script>");

    const openResFr = await workerMod.default.fetch(
      new Request('https://ruzu.me/open/routines?x="><script>alert(1)</script>', {
        headers: { "Accept-Language": "fr-FR,fr;q=0.9" },
      }),
      { ASSETS: { fetch: async () => new Response("fallback") } }
    );
    expect(openResFr.status).toBe(200);
    const htmlFr = await openResFr.text();
    expect(htmlFr).toContain("Ouvrir dans Ruzu");
    expect(htmlFr).not.toContain("<script>");

    // Waitlist API (Cloudflare KV mock)
    const kvStore = new Map<string, string>();
    const mockKv = {
      get: async (k: string) => kvStore.get(k) ?? null,
      put: async (k: string, v: string) => {
        kvStore.set(k, v);
      },
      list: async ({ prefix = "" }: { prefix?: string } = {}) => ({
        keys: Array.from(kvStore.keys())
          .filter((k) => k.startsWith(prefix))
          .map((name) => ({ name })),
        list_complete: true,
      }),
    };
    const wlEnv = {
      RUZU_WAITLIST: mockKv,
      WAITLIST_ADMIN_TOKEN: "secret-admin-token",
      ANDROID_BETA_URL: "https://play.google.com/apps/testing/me.ruzu.app",
      ANDROID_GROUP_URL: "https://groups.google.com/g/ruzu-beta",
      ASSETS: { fetch: async () => new Response("fallback") },
    };

    const badEmailRes = await workerMod.default.fetch(
      new Request("https://ruzu.me/api/waitlist", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ email: "not-an-email" }),
      }),
      wlEnv
    );
    expect(badEmailRes.status).toBe(400);

    const okJoinRes = await workerMod.default.fetch(
      new Request("https://ruzu.me/api/waitlist", {
        method: "POST",
        headers: { "Content-Type": "application/json", "CF-Connecting-IP": "1.2.3.4" },
        body: JSON.stringify({ email: "Tester@Example.com", platform: "android", provider: "claude", lang: "en" }),
      }),
      wlEnv
    );
    expect(okJoinRes.status).toBe(200);
    const okJoinJson = (await okJoinRes.json()) as { ok: boolean; count: number; alreadyJoined: boolean };
    expect(okJoinJson.ok).toBe(true);
    expect(okJoinJson.count).toBe(1);
    expect(okJoinJson.alreadyJoined).toBe(false);

    // Export rejects unauthorized and returns androidEmails when authorized
    const unauthExport = await workerMod.default.fetch(
      new Request("https://ruzu.me/api/waitlist/export"),
      wlEnv
    );
    expect(unauthExport.status).toBe(401);

    const authExport = await workerMod.default.fetch(
      new Request("https://ruzu.me/api/waitlist/export", {
        headers: { Authorization: "Bearer secret-admin-token" },
      }),
      wlEnv
    );
    expect(authExport.status).toBe(200);
    const exportJson = (await authExport.json()) as { ok: boolean; androidEmails: string[] };
    expect(exportJson.androidEmails).toContain("tester@example.com");
  });
});
