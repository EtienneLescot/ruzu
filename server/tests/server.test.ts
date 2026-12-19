import crypto from "node:crypto";
import fs from "node:fs";
import os from "node:os";
import path from "node:path";
import { afterAll, beforeAll, describe, expect, it } from "vitest";
import { WebSocket } from "ws";
import { createHubServer, type HubServerHandle } from "../src/index.js";
import { createApnsJwt } from "../src/push.js";

describe("agy-hub server", () => {
  let tmpDir: string;
  let mockAcpScript: string;
  let hub: HubServerHandle;

  beforeAll(async () => {
    tmpDir = fs.mkdtempSync(path.join(os.tmpdir(), "agy-hub-test-"));
    mockAcpScript = path.join(tmpDir, "mock-acp.mjs");

    fs.writeFileSync(
      mockAcpScript,
      `
import readline from "node:readline";
const rl = readline.createInterface({ input: process.stdin });
rl.on("line", (line) => {
  if (!line.trim()) return;
  const msg = JSON.parse(line);
  if (msg.method === "initialize") {
    process.stdout.write(JSON.stringify({ jsonrpc: "2.0", id: msg.id, result: { protocolVersion: 1 } }) + "\\n");
  } else if (msg.method === "session/new") {
    process.stdout.write(JSON.stringify({ jsonrpc: "2.0", id: msg.id, result: { sessionId: "mock-sess-1" } }) + "\\n");
  } else if (msg.method === "session/load") {
    process.stdout.write(JSON.stringify({ jsonrpc: "2.0", id: msg.id, result: {} }) + "\\n");
  } else if (msg.method === "session/prompt") {
    const promptText = msg.params?.prompt?.[0]?.text || "";
    const sid = msg.params?.sessionId;
    process.stdout.write(JSON.stringify({
      jsonrpc: "2.0",
      method: "session/update",
      params: {
        sessionId: sid,
        update: {
          sessionUpdate: "tool_call",
          toolCallId: "tc-1",
          title: "browser_navigate",
          status: "completed",
          rawInput: { url: "https://example.com" }
        }
      }
    }) + "\\n");
    const reply = promptText.includes("j'ai terminé dans le navigateur")
      ? "Repris ! Tâche terminée."
      : "Page ouverte sur https://example.com — Connecte-toi dans le Navigateur en direct puis appuie sur C'est bon, continue.";
    for (const part of [reply.slice(0, 20), reply.slice(20)]) {
      process.stdout.write(JSON.stringify({
        jsonrpc: "2.0",
        method: "session/update",
        params: {
          sessionId: sid,
          update: {
            sessionUpdate: "agent_message_chunk",
            content: { type: "text", text: part }
          }
        }
      }) + "\\n");
    }
    process.stdout.write(JSON.stringify({ jsonrpc: "2.0", id: msg.id, result: { stopReason: "end_turn" } }) + "\\n");
  }
});
`,
      "utf8"
    );

    const publicDir = path.join(tmpDir, "public");
    fs.mkdirSync(publicDir, { recursive: true });
    fs.writeFileSync(path.join(publicDir, "index.html"), "<html><body>Dot PWA</body></html>");

    hub = await createHubServer({
      port: 0,
      host: "127.0.0.1",
      dbPath: path.join(tmpDir, "test.sqlite"),
      publicDir,
      workspaceDir: tmpDir,
      acpCommand: process.execPath,
      acpArgs: [mockAcpScript],
      authMode: "tailnet",
    });
  });

  afterAll(async () => {
    await hub?.close();
    fs.rmSync(tmpDir, { recursive: true, force: true });
  });

  it("streams ACP response, detects browser URL + takeover, persists messages, and handles routines", async () => {
    const base = `http://127.0.0.1:${hub.port}`;

    const healthRes = await fetch(`${base}/api/health`);
    expect(healthRes.status).toBe(200);
    const healthJson = (await healthRes.json()) as {
      ok: boolean;
      push: {
        apnsConfigured: boolean;
        fcmConfigured: boolean;
        relayConfigured: boolean;
        webPushConfigured: boolean;
        registeredDevices: number;
        webSubscriptions: number;
      };
    };
    expect(healthJson.ok).toBe(true);
    expect(healthJson.push).toEqual({
      apnsConfigured: false,
      fcmConfigured: false,
      relayConfigured: false,
      webPushConfigured: true,
      registeredDevices: 0,
      webSubscriptions: 0,
    });

    const ws = new WebSocket(`ws://127.0.0.1:${hub.port}/ws`);
    const wsEvents: Array<Record<string, unknown>> = [];
    await new Promise<void>((resolve) => {
      ws.on("open", () => resolve());
      ws.on("message", (buf) => {
        wsEvents.push(JSON.parse(buf.toString("utf8")));
      });
    });

    const sendRes = await fetch(`${base}/api/messages`, {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ text: "Ouvre example.com" }),
    });
    expect(sendRes.status).toBe(200);
    const sendJson = (await sendRes.json()) as {
      assistantMessage: { text: string; browser_url: string; takeover_requested: boolean };
    };
    expect(sendJson.assistantMessage.browser_url).toBe("https://example.com");
    expect(sendJson.assistantMessage.takeover_requested).toBe(true);
    expect(sendJson.assistantMessage.text).toContain("example.com");

    expect(wsEvents.some((e) => e.type === "chat:delta")).toBe(true);
    expect(wsEvents.some((e) => e.type === "chat:tool")).toBe(true);
    expect(wsEvents.some((e) => e.type === "chat:done")).toBe(true);

    const takeoverRes = await fetch(`${base}/api/takeover/done`, { method: "POST" });
    expect(takeoverRes.status).toBe(200);
    const takeoverJson = (await takeoverRes.json()) as { assistantMessage: { text: string } };
    expect(takeoverJson.assistantMessage.text).toContain("Repris");

    const listRes = await fetch(`${base}/api/messages`);
    const listJson = (await listRes.json()) as { messages: Array<{ role: string }> };
    expect(listJson.messages.length).toBe(4);

    // Routines CRUD & run
    const createRoutine = await fetch(`${base}/api/routines`, {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ name: "Matin", cron: "0 8 * * *", prompt: "Resume mes mails" }),
    });
    expect(createRoutine.status).toBe(201);
    const { routine } = (await createRoutine.json()) as { routine: { id: string } };

    const runRes = await fetch(`${base}/api/routines/${routine.id}/run`, { method: "POST" });
    expect(runRes.status).toBe(200);

    const pushAndroidRes = await fetch(`${base}/api/push-tokens`, {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ token: "fcm-native-token-123", platform: "android" }),
    });
    expect(pushAndroidRes.status).toBe(200);

    const pushIosRes = await fetch(`${base}/api/push-tokens`, {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ token: "deadbeef0011223344", platform: "ios" }),
    });
    expect(pushIosRes.status).toBe(200);
    expect(hub.db.listPushTokens().length).toBe(2);

    const deletePushRes = await fetch(`${base}/api/push-tokens`, {
      method: "DELETE",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ token: "deadbeef0011223344" }),
    });
    expect(deletePushRes.status).toBe(200);
    expect(hub.db.listPushTokens()).toEqual(["fcm-native-token-123"]);

    const { privateKey } = crypto.generateKeyPairSync("ec", {
      namedCurve: "prime256v1",
      privateKeyEncoding: { type: "pkcs8", format: "pem" },
      publicKeyEncoding: { type: "spki", format: "pem" },
    });
    const apnsJwt = createApnsJwt(privateKey, "KEY123", "TEAM456", 1700000000);
    expect(apnsJwt.split(".").length).toBe(3);

    ws.close();
  });
});
