import fs from "node:fs";
import os from "node:os";
import path from "node:path";
import { afterAll, beforeAll, describe, expect, it } from "vitest";
import { ConnectorSecretCipher } from "../src/connectors/crypto-store.js";
import { assertPublicHttpUrl } from "../src/connectors/web-fetch.js";
import { createHubServer, type HubServerHandle } from "../src/index.js";

describe("Ruzu agent-agnostic connectors, Sentinel gate & SSRF protection", () => {
  let tmpDir: string;
  let hub: HubServerHandle;
  const AUTH = { Authorization: "Bearer test-admin-secret" };

  beforeAll(async () => {
    tmpDir = fs.mkdtempSync(path.join(os.tmpdir(), "ruzu-conn-test-"));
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
      dbPath: path.join(tmpDir, "conn.sqlite"),
      workspaceDir: tmpDir,
      acpCommand: process.execPath,
      acpArgs: [mockAcp],
      authMode: "token",
      token: "test-admin-secret",
      publicUrl: "https://207-11-160-24.sslip.io",
      vaultApprovalTtlMs: 10_000,
    });
  });

  afterAll(async () => {
    await hub?.close();
    fs.rmSync(tmpDir, { recursive: true, force: true });
  });

  it("encrypts and decrypts connector secrets with per-VM AES-256-GCM key", () => {
    const cipher = new ConnectorSecretCipher(path.join(tmpDir, "cipher-test"));
    const secret = { refreshToken: "1//super-secret-refresh", password: "app-password-123" };
    const enc = cipher.encryptJson(secret);
    expect(enc.startsWith("v1.")).toBe(true);
    expect(enc).not.toContain("super-secret-refresh");
    expect(enc).not.toContain("app-password-123");
    expect(cipher.decryptJson(enc)).toEqual(secret);
  });

  it("blocks internal, loopback, Docker bridge, and cloud metadata URLs against SSRF", async () => {
    await expect(assertPublicHttpUrl("http://127.0.0.1:8787/api/health")).rejects.toThrow();
    await expect(assertPublicHttpUrl("http://169.254.169.254/latest/meta-data/")).rejects.toThrow();
    await expect(assertPublicHttpUrl("http://172.18.0.2:9223/json/version")).rejects.toThrow();
    await expect(assertPublicHttpUrl("http://browser:3000/")).rejects.toThrow();
    await expect(assertPublicHttpUrl("file:///etc/passwd")).rejects.toThrow();
  });

  it("supports both per-user BYO Google Client ID and stateless auth.ruzu.me relay", async () => {
    const base = `http://127.0.0.1:${hub.port}`;

    // 1. Default relay mode when no BYO Client ID is given
    const relayRes = await fetch(`${base}/api/connectors/google/start`, {
      method: "POST",
      headers: { ...AUTH, "Content-Type": "application/json" },
      body: JSON.stringify({}),
    });
    expect(relayRes.status).toBe(200);
    const relayData = (await relayRes.json()) as { mode: string; authUrl: string; state: string };
    expect(relayData.mode).toBe("relay");
    expect(relayData.authUrl).toContain("https://auth.ruzu.me/google/start");
    expect(relayData.authUrl).toContain("code_challenge=");

    // 2. Sovereign per-user BYO Client ID points redirect_uri directly to the user's own VM
    const byoRes = await fetch(`${base}/api/connectors/google/start`, {
      method: "POST",
      headers: { ...AUTH, "Content-Type": "application/json" },
      body: JSON.stringify({ clientId: "123456-user.apps.googleusercontent.com", clientSecret: "secret-xyz" }),
    });
    expect(byoRes.status).toBe(200);
    const byoData = (await byoRes.json()) as { mode: string; authUrl: string; redirectUri: string };
    expect(byoData.mode).toBe("byo");
    expect(byoData.redirectUri).toBe("https://207-11-160-24.sslip.io/api/connectors/google/callback");
    expect(byoData.authUrl).toContain("https://accounts.google.com/o/oauth2/v2/auth");
    expect(byoData.authUrl).toContain(encodeURIComponent("https://207-11-160-24.sslip.io/api/connectors/google/callback"));
  });

  it("exposes tools dynamically and enforces Sentinel approval & readonly policies on email_send", async () => {
    const base = `http://127.0.0.1:${hub.port}`;

    // Initially built-in memory/routine/web_fetch tools are exposed, without email_* or gmail_*
    const initialTools = (await (await fetch(`${base}/internal/connectors/tools`)).json()) as {
      tools: Array<{ name: string }>;
    };
    const initialNames = initialTools.tools.map((t) => t.name);
    expect(initialNames).toContain("web_fetch");
    expect(initialNames).toContain("memory_save");
    expect(initialNames).toContain("routine_create");
    expect(initialNames).not.toContain("email_send");
    expect(initialNames).not.toContain("gmail_send");

    // Configure universal IMAP/SMTP connector (skip live socket verify in unit test)
    const cfgRes = await fetch(`${base}/api/connectors/email/configure`, {
      method: "POST",
      headers: { ...AUTH, "Content-Type": "application/json" },
      body: JSON.stringify({
        preset: "ovh",
        email: "etienne@example.fr",
        password: "super-secret-imap-password",
        skipVerify: true,
      }),
    });
    expect(cfgRes.status).toBe(200);
    const cfgJson = await cfgRes.text();
    // Password must NEVER appear in public API response
    expect(cfgJson).not.toContain("super-secret-imap-password");

    // Now email_* tools appear dynamically in MCP tools list
    const nextTools = (await (await fetch(`${base}/internal/connectors/tools`)).json()) as {
      tools: Array<{ name: string }>;
    };
    expect(nextTools.tools.map((t) => t.name)).toContain("email_send");
    expect(nextTools.tools.map((t) => t.name)).toContain("email_search");

    // 1. Switch to readonly -> email_send immediately blocked without prompting
    await fetch(`${base}/api/connectors/email_imap`, {
      method: "PATCH",
      headers: { ...AUTH, "Content-Type": "application/json" },
      body: JSON.stringify({ autonomy: "readonly" }),
    });
    const readonlyCall = (await (
      await fetch(`${base}/internal/connectors/call`, {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({
          name: "email_send",
          arguments: { to: "alice@example.fr", subject: "Test", body: "Hello" },
        }),
      })
    ).json()) as { ok: boolean; blocked?: boolean };
    expect(readonlyCall.ok).toBe(false);
    expect(readonlyCall.blocked).toBe(true);

    // 2. Switch to ask_before_write -> email_send pauses on Sentinel approval with previewFields
    await fetch(`${base}/api/connectors/email_imap`, {
      method: "PATCH",
      headers: { ...AUTH, "Content-Type": "application/json" },
      body: JSON.stringify({ autonomy: "ask_before_write" }),
    });

    const callPromise = fetch(`${base}/internal/connectors/call`, {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({
        name: "email_send",
        arguments: { to: "marie@example.fr", subject: "RDV mardi", body: "Bonjour Marie, c'est confirmé !" },
      }),
    }).then((r) => r.json() as Promise<{ ok: boolean; blocked?: boolean }>);

    // Poll pending approvals until Sentinel card appears
    let approval: { id: string; previewFields?: Array<{ label: string; value: string }>; choices?: Array<{ id: string }> } | undefined;
    for (let i = 0; i < 20; i++) {
      const list = (await (await fetch(`${base}/api/vault/approvals`, { headers: AUTH })).json()) as {
        approvals: Array<{ id: string; previewFields?: Array<{ label: string; value: string }>; choices?: Array<{ id: string }> }>;
      };
      if (list.approvals.length > 0) {
        approval = list.approvals[0];
        break;
      }
      await new Promise((r) => setTimeout(r, 40));
    }
    expect(approval).toBeDefined();
    expect(approval?.previewFields?.some((f) => f.label === "À" && f.value === "marie@example.fr")).toBe(true);
    expect(approval?.choices?.map((c) => c.id)).toEqual(["approve", "approve_session", "draft"]);

    // Reject on mobile -> call cleanly aborts without sending!
    const rejRes = await fetch(`${base}/api/vault/approvals/${approval!.id}/reject`, {
      method: "POST",
      headers: { ...AUTH, "Content-Type": "application/json" },
      body: JSON.stringify({ reason: "Refusé" }),
    });
    expect(rejRes.status).toBe(200);
    const outcome = await callPromise;
    expect(outcome.ok).toBe(false);
    expect(outcome.blocked).toBe(true);

    // 3. Sentinel denial must be recorded in the chronological audit trail
    const activityRes = await fetch(`${base}/api/activity?limit=20`, { headers: AUTH });
    expect(activityRes.status).toBe(200);
    const activity = (await activityRes.json()) as {
      items: Array<{ category: string; toolName: string; status: string; detail: string }>;
    };
    expect(
      activity.items.some(
        (i) => i.category === "sentinel" && i.toolName === "email_send" && i.status === "denied"
      )
    ).toBe(true);
  });

  it("supports persistent memory MCP/REST tools, agent-managed routines, and audit log", async () => {
    const base = `http://127.0.0.1:${hub.port}`;

    // Memory & Routine MCP tools are always exposed to any ACP agent
    const toolsData = (await (await fetch(`${base}/internal/connectors/tools`)).json()) as {
      tools: Array<{ name: string }>;
    };
    const names = toolsData.tools.map((t) => t.name);
    expect(names).toContain("memory_save");
    expect(names).toContain("memory_list");
    expect(names).toContain("memory_delete");
    expect(names).toContain("routine_create");
    expect(names).toContain("routine_list");
    expect(names).toContain("routine_toggle");
    expect(names).toContain("routine_delete");

    // Agent saves a memory via MCP + deduplicates exact same content
    const save1 = (await (
      await fetch(`${base}/internal/connectors/call`, {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({
          name: "memory_save",
          arguments: { content: "Préfère les vols directs le matin", category: "preference" },
        }),
      })
    ).json()) as { ok: boolean; memory: { id: string; category: string } };
    expect(save1.ok).toBe(true);
    expect(save1.memory.category).toBe("preference");

    const save2 = (await (
      await fetch(`${base}/internal/connectors/call`, {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({
          name: "memory_save",
          arguments: { content: "Préfère les vols directs le matin", category: "preference" },
        }),
      })
    ).json()) as { ok: boolean; memory: { id: string } };
    expect(save2.memory.id).toBe(save1.memory.id);

    // User adds a manual memory via REST and deletes the agent one
    const postMem = await fetch(`${base}/api/memories`, {
      method: "POST",
      headers: { ...AUTH, "Content-Type": "application/json" },
      body: JSON.stringify({ content: "Signature pro : Bien à toi, Étienne", category: "instruction" }),
    });
    expect(postMem.status).toBe(201);
    const postData = (await postMem.json()) as { ok: boolean; memories: Array<{ id: string }> };
    expect(postData.memories.length).toBeGreaterThanOrEqual(2);

    const delMem = await fetch(`${base}/api/memories/${save1.memory.id}`, {
      method: "DELETE",
      headers: AUTH,
    });
    expect(delMem.status).toBe(200);

    // Agent creates, toggles, and deletes a routine via MCP
    const badCronRes = await fetch(`${base}/internal/connectors/call`, {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({
        name: "routine_create",
        arguments: { name: "Bad", cron: "not a cron", prompt: "Test" },
      }),
    });
    expect(badCronRes.status).toBe(400);

    const createdRoutine = (await (
      await fetch(`${base}/internal/connectors/call`, {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({
          name: "routine_create",
          arguments: { name: "Brief 8h", cron: "0 8 * * *", prompt: "Résume mes emails importants" },
        }),
      })
    ).json()) as { ok: boolean; routine: { id: string; enabled: boolean } };
    expect(createdRoutine.ok).toBe(true);
    expect(createdRoutine.routine.enabled).toBe(true);

    const toggled = (await (
      await fetch(`${base}/internal/connectors/call`, {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({
          name: "routine_toggle",
          arguments: { id: createdRoutine.routine.id, enabled: false },
        }),
      })
    ).json()) as { ok: boolean; routine: { enabled: boolean } };
    expect(toggled.ok).toBe(true);
    expect(toggled.routine.enabled).toBe(false);

    const deletedRoutine = (await (
      await fetch(`${base}/internal/connectors/call`, {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({
          name: "routine_delete",
          arguments: { id: createdRoutine.routine.id },
        }),
      })
    ).json()) as { ok: boolean };
    expect(deletedRoutine.ok).toBe(true);

    // Activity trail reflects memory + routine actions
    const actData = (await (await fetch(`${base}/api/activity?limit=50`, { headers: AUTH })).json()) as {
      items: Array<{ toolName: string }>;
    };
    const toolsLogged = actData.items.map((i) => i.toolName);
    expect(toolsLogged).toContain("memory_save");
    expect(toolsLogged).toContain("routine_create");
    expect(toolsLogged).toContain("routine_toggle");
    expect(toolsLogged).toContain("routine_delete");
  });
});
