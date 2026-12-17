import crypto from "node:crypto";
import fs from "node:fs";
import os from "node:os";
import path from "node:path";
import { afterAll, beforeAll, describe, expect, it } from "vitest";
import { WebSocket } from "ws";
import { createHubServer, type HubServerHandle } from "../src/index.js";
import { getPushRelayUrl, getPushStatus, sealPushPayload } from "../src/push.js";

describe("Ruzu QR pairing & revocable device tokens", () => {
  let tmpDir: string;
  let hub: HubServerHandle;

  beforeAll(async () => {
    tmpDir = fs.mkdtempSync(path.join(os.tmpdir(), "ruzu-pair-test-"));
    const mockAcp = path.join(tmpDir, "mock-acp.mjs");
    fs.writeFileSync(
      mockAcp,
      `
import readline from "node:readline";
const rl = readline.createInterface({ input: process.stdin });
rl.on("line", (line) => {
  if (!line.trim()) return;
  const msg = JSON.parse(line);
  if (msg.method === "initialize") {
    process.stdout.write(JSON.stringify({ jsonrpc: "2.0", id: msg.id, result: { protocolVersion: 1 } }) + "\\n");
  }
});
`,
      "utf8"
    );

    hub = await createHubServer({
      port: 0,
      host: "127.0.0.1",
      dbPath: path.join(tmpDir, "pair.sqlite"),
      workspaceDir: tmpDir,
      acpCommand: process.execPath,
      acpArgs: [mockAcp],
      authMode: "token",
      token: "static-admin-secret",
      publicUrl: "https://203-0-113-42.sslip.io",
    });
  });

  afterAll(async () => {
    await hub?.close();
    fs.rmSync(tmpDir, { recursive: true, force: true });
  });

  it("issues single-use bootstrap QR, exchanges for revocable deviceToken, authenticates HTTP & WS, and enforces revocation", async () => {
    const base = `http://127.0.0.1:${hub.port}`;

    // 1. Unauthenticated API call rejected in token mode
    const unauthRes = await fetch(`${base}/api/messages`);
    expect(unauthRes.status).toBe(401);

    // 2. Loopback bootstrap generates ruzu://pair URI + QR SVG + terminal QR
    const bootRes = await fetch(`${base}/internal/pair/bootstrap`, {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({}),
    });
    expect(bootRes.status).toBe(200);
    const boot = (await bootRes.json()) as {
      ok: boolean;
      token: string;
      pairUri: string;
      publicUrl: string;
      qrTerminal: string;
      qrSvg: string;
    };
    expect(boot.ok).toBe(true);
    expect(boot.publicUrl).toBe("https://203-0-113-42.sslip.io");
    expect(boot.pairUri).toContain("ruzu://pair?");
    expect(boot.pairUri).toContain(encodeURIComponent("https://203-0-113-42.sslip.io"));
    expect(boot.qrSvg).toContain("<svg");
    expect(boot.qrTerminal.length).toBeGreaterThan(20);

    // 3. Exchange single-use bootstrapToken -> deviceToken + pushE2eKey
    const exchRes = await fetch(`${base}/api/pair/exchange`, {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({
        bootstrapToken: boot.token,
        deviceName: "Pixel 11",
        platform: "android",
        devicePubkey: "ed25519-test-pubkey",
      }),
    });
    expect(exchRes.status).toBe(201);
    const paired = (await exchRes.json()) as {
      ok: boolean;
      serverName: string;
      deviceId: string;
      deviceToken: string;
      pushE2eKey: string;
    };
    expect(paired.ok).toBe(true);
    expect(paired.serverName).toBe("Ruzu");
    expect(paired.deviceToken.startsWith("ruzu_dev_")).toBe(true);
    expect(paired.pushE2eKey.length).toBeGreaterThan(20);

    // 4. Reusing the same bootstrapToken fails immediately (single-use)
    const reuseRes = await fetch(`${base}/api/pair/exchange`, {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ bootstrapToken: boot.token }),
    });
    expect(reuseRes.status).toBe(401);

    // 5. Device token authenticates HTTP and WebSocket
    const msgRes = await fetch(`${base}/api/messages`, {
      headers: { Authorization: `Bearer ${paired.deviceToken}` },
    });
    expect(msgRes.status).toBe(200);

    const wsConnected = await new Promise<boolean>((resolve) => {
      const ws = new WebSocket(
        `ws://127.0.0.1:${hub.port}/ws?token=${encodeURIComponent(paired.deviceToken)}`
      );
      ws.on("open", () => {
        ws.close();
        resolve(true);
      });
      ws.on("error", () => resolve(false));
    });
    expect(wsConnected).toBe(true);

    // 6. List paired devices & revoke the device
    const listRes = await fetch(`${base}/api/pair/devices`, {
      headers: { Authorization: `Bearer ${paired.deviceToken}` },
    });
    expect(listRes.status).toBe(200);
    const { devices } = (await listRes.json()) as { devices: Array<{ id: string; name: string }> };
    expect(devices.some((d) => d.id === paired.deviceId && d.name === "Pixel 11")).toBe(true);

    const revokeRes = await fetch(`${base}/api/pair/devices/${paired.deviceId}`, {
      method: "DELETE",
      headers: { Authorization: "Bearer static-admin-secret" },
    });
    expect(revokeRes.status).toBe(200);

    // 7. Revoked device token is immediately rejected
    const afterRevokeRes = await fetch(`${base}/api/messages`, {
      headers: { Authorization: `Bearer ${paired.deviceToken}` },
    });
    expect(afterRevokeRes.status).toBe(401);
  });

  it("seals push notification payloads with AES-256-GCM and exposes relay status", () => {
    const key = crypto.randomBytes(32);
    const keyB64 = key.toString("base64");
    const payload = {
      title: "Connexion requise",
      body: "Valide ElevenLabs sur ton mobile",
      data: { type: "vault_approval", domain: "elevenlabs.io" },
    };

    const sealed1 = sealPushPayload(keyB64, payload);
    const sealed2 = sealPushPayload(keyB64, payload);
    expect(sealed1.ivB64).not.toBe(sealed2.ivB64);

    // Decrypt sealed1 with standard AES-256-GCM to verify zero-knowledge envelope
    const iv = Buffer.from(sealed1.ivB64, "base64");
    const combined = Buffer.from(sealed1.ciphertextB64, "base64");
    const authTag = combined.subarray(combined.length - 16);
    const ciphertext = combined.subarray(0, combined.length - 16);
    const decipher = crypto.createDecipheriv("aes-256-gcm", key, iv);
    decipher.setAuthTag(authTag);
    const decrypted = Buffer.concat([decipher.update(ciphertext), decipher.final()]).toString("utf8");
    expect(JSON.parse(decrypted)).toEqual(payload);

    // Relay URL parsing and PushStatus reporting
    const prev = process.env.RUZU_PUSH_RELAY_URL;
    try {
      process.env.RUZU_PUSH_RELAY_URL = "https://push.ruzu.me///";
      expect(getPushRelayUrl()).toBe("https://push.ruzu.me");
      expect(getPushStatus().relayConfigured).toBe(true);
    } finally {
      if (prev === undefined) delete process.env.RUZU_PUSH_RELAY_URL;
      else process.env.RUZU_PUSH_RELAY_URL = prev;
    }
  });

  it("blocks unauthenticated HTTP & WebSocket access to /live-browser and omits wildcard CORS", async () => {
    const base = `http://127.0.0.1:${hub.port}`;

    // 1. No wildcard CORS header or X-Powered-By header
    const healthRes = await fetch(`${base}/api/health`, {
      headers: { Origin: "https://evil.example" },
    });
    expect(healthRes.status).toBe(200);
    expect(healthRes.headers.get("access-control-allow-origin")).toBeNull();
    expect(healthRes.headers.get("x-powered-by")).toBeNull();

    // 2. Unauthenticated HTTP /live-browser/ rejected with 401
    const unauthHttp = await fetch(`${base}/live-browser/`);
    expect(unauthHttp.status).toBe(401);

    // 3. Forged ruzu_lb_session cookie rejected with 401
    const forgedHttp = await fetch(`${base}/live-browser/`, {
      headers: { Cookie: "ruzu_lb_session=ffffffffffff.0000000000000000000000000000000000000000000000000000000000000000" },
    });
    expect(forgedHttp.status).toBe(401);

    // 4. Unauthenticated WebSocket upgrade to /live-browser/ rejected with 401
    const unauthWsStatus = await new Promise<number>((resolve) => {
      const ws = new WebSocket(`ws://127.0.0.1:${hub.port}/live-browser/websockify`);
      ws.on("unexpected-response", (_req, res) => resolve(res.statusCode ?? 0));
      ws.on("open", () => {
        ws.close();
        resolve(200);
      });
      ws.on("error", () => {
        // unexpected-response fires before error on HTTP 401
      });
    });
    expect(unauthWsStatus).toBe(401);

    // 5. Authenticated HTTP /live-browser/ mints HttpOnly SameSite=Lax signed cookie
    const authHttp = await fetch(`${base}/live-browser/?token=static-admin-secret`);
    const setCookie = authHttp.headers.get("set-cookie") || "";
    expect(setCookie).toContain("ruzu_lb_session=");
    expect(setCookie).toContain("HttpOnly");
    expect(setCookie).toContain("SameSite=Lax");
    expect(setCookie).toContain("Path=/live-browser");
  });
});
