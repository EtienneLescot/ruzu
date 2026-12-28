import { spawn } from "node:child_process";
import fs from "node:fs";
import http from "node:http";
import os from "node:os";
import path from "node:path";
import { createRequire } from "node:module";
import { afterAll, beforeAll, describe, expect, it } from "vitest";
import { AcpClient } from "../src/acp-client.js";
import { lookupGpmDomainMetadata } from "../src/cdp-injector.js";
import { HubDatabase, inferPushPlatform } from "../src/db.js";
import { createHubServer, type HubServerHandle } from "../src/index.js";
import { sendPushNotification } from "../src/push.js";
import { redactBrowserSnapshotText, redactMcpResponsePayload } from "../src/safe-browser-mcp.js";

const { DatabaseSync } = createRequire(import.meta.url)("node:sqlite") as typeof import("node:sqlite");

describe("GPM 2-step, Playwright password redaction, Push platform repair, replay suppression & diag dedup", () => {
  let tmpDir: string;
  let hub: HubServerHandle;
  let baseUrl: string;
  let gpmAutofillCalls: Array<{ domain: string; preferredUsername?: string; hasLookup: boolean }> = [];
  let nextGpmResult: {
    ok: boolean;
    step1Submitted?: boolean;
    gpmHasEntry?: boolean;
    savedUsernames?: string[];
    note?: string;
  } = { ok: false, gpmHasEntry: true, savedUsernames: ["etienne@example.com"], note: "GPM Step 2 pending" };

  beforeAll(async () => {
    process.env.AGY_SKIP_WARMUP = "1";
    tmpDir = fs.mkdtempSync(path.join(os.tmpdir(), "ruzu-gpm-sec-"));
    hub = await createHubServer({
      port: 0,
      host: "127.0.0.1",
      dbPath: path.join(tmpDir, "hub.sqlite"),
      publicDir: tmpDir,
      workspaceDir: tmpDir,
      cdpTarget: "http://127.0.0.1:1",
      authMode: "tailnet",
      vaultFindTab: async (_cdp, domain) => {
        if (domain === "amazon.fr") {
          return {
            id: "tab-amz",
            title: "Amazon Connexion",
            url: "https://www.amazon.fr/ap/signin",
            wsUrl: "ws://127.0.0.1:9223/devtools/page/tab-amz",
          };
        }
        return null;
      },
      vaultGpmLookup: async (_cdp, domain) => ({
        domain,
        hasEntry: domain === "amazon.fr",
        count: domain === "amazon.fr" ? 1 : 0,
        usernames: domain === "amazon.fr" ? ["etienne@example.com"] : [],
        maskedUsernames: domain === "amazon.fr" ? ["et***@example.com"] : [],
      }),
      vaultGpmAutofillCdp: async (_cdp, approvedDomain, opts) => {
        gpmAutofillCalls.push({
          domain: approvedDomain,
          preferredUsername: opts?.preferredUsername,
          hasLookup: typeof opts?.lookupMetadata === "function",
        });
        return {
          ok: nextGpmResult.ok,
          tabUrl: `https://www.${approvedDomain}/ax/claim`,
          fieldsFilled: nextGpmResult.ok ? ["username", "password"] : [],
          submitted: nextGpmResult.ok,
          step1Submitted: nextGpmResult.step1Submitted,
          gpmHasEntry: nextGpmResult.gpmHasEntry,
          savedUsernames: nextGpmResult.savedUsernames,
          note: nextGpmResult.note,
        };
      },
    });
    hub.db.updateGpmConfig({ enabled: true, googleConnected: true, passwordsSyncEnabled: true });
    baseUrl = `http://127.0.0.1:${hub.port}`;
  });

  afterAll(async () => {
    await hub.close();
    fs.rmSync(tmpDir, { recursive: true, force: true, maxRetries: 5, retryDelay: 50 });
  });

  it("redacts pre-filled passwords in ARIA snapshots, child nodes, HTML inputs & JSON without touching buttons/links", () => {
    const sample = [
      "- heading \"Connexion\" [level=1]",
      "- textbox \"Adresse e-mail ou numéro de téléphone\" [ref=e4]: etienne@example.com",
      "- textbox \"Mot de passe\" [active] [ref=e12]: MyUltraSecretAmazonPass!42",
      "- textbox \"Current Password\" [ref=e14]: \"QuotedSecret#99\"",
      "- textbox \"Mot de passe\" [ref=e15]:",
      "  - /placeholder: Saisissez votre mot de passe",
      "  - text: IndentedChildSecret!77",
      "- button \"Afficher le mot de passe\" [ref=e16]",
      "- link \"Mot de passe oublié ?\" [ref=e17]",
      "- generic: <input type=\"password\" id=\"ap_password\" value=\"HtmlSecretPass!88\">",
      "- generic: <input type=\"email\" value=\"etienne@example.com\">",
      "- generic: {\"email\":\"etienne@example.com\",\"password\":\"JsonSecret!11\"}",
    ].join("\n");

    const safe = redactBrowserSnapshotText(sample);
    expect(safe).not.toContain("MyUltraSecretAmazonPass!42");
    expect(safe).not.toContain("QuotedSecret#99");
    expect(safe).not.toContain("IndentedChildSecret!77");
    expect(safe).not.toContain("HtmlSecretPass!88");
    expect(safe).not.toContain("JsonSecret!11");

    expect(safe).toContain("etienne@example.com");
    expect(safe).toContain("button \"Afficher le mot de passe\"");
    expect(safe).toContain("link \"Mot de passe oublié ?\"");
    expect(safe).toContain("/placeholder: Saisissez votre mot de passe");
    expect(safe).toContain("- textbox \"Mot de passe\" [active] [ref=e12]: [REDACTED_PASSWORD]");
    expect(safe).toContain("value=\"[REDACTED_PASSWORD]\"");
    expect(safe).toContain("\"password\":\"[REDACTED_PASSWORD]\"");

    const mcpPayload = {
      jsonrpc: "2.0",
      id: 9,
      result: {
        content: [{ type: "text", text: "- textbox \"Mot de passe\" [ref=e2]: TopSecret!2026" }],
      },
    };
    const safePayload = redactMcpResponsePayload(mcpPayload);
    expect(safePayload.result.content[0].text).toBe("- textbox \"Mot de passe\" [ref=e2]: [REDACTED_PASSWORD]");
  });

  it("exposes non-secret GPM metadata lookup and decouples gpmOnly from blocking mobile modal", async () => {
    const lookupRes = await fetch(`${baseUrl}/internal/extensions/gpm/lookup?domain=amazon.fr`);
    expect(lookupRes.status).toBe(200);
    const lookupJson = (await lookupRes.json()) as {
      ok: boolean;
      domain: string;
      hasEntry: boolean;
      count: number;
      usernames: string[];
      maskedUsernames: string[];
    };
    expect(lookupJson.ok).toBe(true);
    expect(lookupJson.hasEntry).toBe(true);
    expect(lookupJson.usernames).toEqual(["etienne@example.com"]);
    expect(lookupJson.maskedUsernames).toEqual(["et***@example.com"]);
    expect(JSON.stringify(lookupJson)).not.toContain("password");

    const statusRes = await fetch(`${baseUrl}/internal/extensions/gpm?domain=amazon.fr`);
    expect(statusRes.status).toBe(200);
    const statusJson = (await statusRes.json()) as { domainLookup?: { hasEntry: boolean; usernames: string[] } };
    expect(statusJson.domainLookup?.hasEntry).toBe(true);
    expect(statusJson.domainLookup?.usernames).toEqual(["etienne@example.com"]);

    // gpmOnly=true on failure MUST return fast `gpm_not_found` with ZERO pending mobile approvals!
    gpmAutofillCalls = [];
    nextGpmResult = {
      ok: false,
      step1Submitted: true,
      gpmHasEntry: true,
      savedUsernames: ["etienne@example.com"],
      note: "Étape 1 soumise mais GPM n'a pas rempli le mot de passe.",
    };
    const fastFailRes = await fetch(`${baseUrl}/internal/vault/request-credentials`, {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({
        domain: "amazon.fr",
        gpmOnly: true,
        preferredUsername: "etienne@example.com",
      }),
    });
    expect(fastFailRes.status).toBe(200);
    const fastFailJson = (await fastFailRes.json()) as {
      ok: boolean;
      status: string;
      step1Submitted?: boolean;
      gpmHasEntry?: boolean;
      savedUsernames?: string[];
    };
    expect(fastFailJson.ok).toBe(false);
    expect(fastFailJson.status).toBe("gpm_not_found");
    expect(fastFailJson.step1Submitted).toBe(true);
    expect(fastFailJson.gpmHasEntry).toBe(true);
    expect(fastFailJson.savedUsernames).toEqual(["etienne@example.com"]);
    expect(hub.vault.listPendingApprovals()).toHaveLength(0);
    expect(gpmAutofillCalls).toEqual([
      { domain: "amazon.fr", preferredUsername: "etienne@example.com", hasLookup: true },
    ]);

    // gpmOnly=true on 2-step success returns injected_and_submitted directly
    nextGpmResult = {
      ok: true,
      step1Submitted: true,
      gpmHasEntry: true,
      savedUsernames: ["etienne@example.com"],
      note: "Connexion 2 étapes réussie via GPM",
    };
    const okRes = await fetch(`${baseUrl}/internal/vault/request-credentials`, {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ domain: "amazon.fr", gpmOnly: true }),
    });
    const okJson = (await okRes.json()) as { ok: boolean; status: string; step1Submitted?: boolean };
    expect(okJson.ok).toBe(true);
    expect(okJson.status).toBe("injected_and_submitted");
    expect(okJson.step1Submitted).toBe(true);
  });

  it("fetches GPM domain metadata from /dot-chrome-gpm-lookup cleanly via lookupGpmDomainMetadata", async () => {
    const mockServer = http.createServer((req, res) => {
      const u = new URL(req.url || "/", "http://127.0.0.1");
      if (u.pathname === "/dot-chrome-gpm-lookup") {
        res.writeHead(200, { "Content-Type": "application/json" });
        res.end(
          JSON.stringify({
            domain: u.searchParams.get("domain"),
            hasEntry: true,
            count: 1,
            usernames: ["etienne@example.com"],
            maskedUsernames: ["et***@example.com"],
          })
        );
        return;
      }
      res.writeHead(404);
      res.end();
    });
    await new Promise<void>((resolve) => mockServer.listen(0, "127.0.0.1", () => resolve()));
    const addr = mockServer.address();
    const port = typeof addr === "object" && addr ? addr.port : 0;
    try {
      const res = await lookupGpmDomainMetadata(`http://127.0.0.1:${port}`, "https://www.amazon.fr/ap/signin");
      expect(res.domain).toBe("amazon.fr");
      expect(res.hasEntry).toBe(true);
      expect(res.usernames).toEqual(["etienne@example.com"]);
    } finally {
      await new Promise<void>((resolve) => mockServer.close(() => resolve()));
    }
  });

  it("infers and auto-repairs NULL push_tokens.platform so Android pushes actually deliver", async () => {
    const fcmTok = "cXyZ1234567890:APA91bH-RealLookingFcmRegistrationToken_0123456789abcdef";
    const apnsTok = "a".repeat(64);
    expect(inferPushPlatform(fcmTok, null)).toBe("android");
    expect(inferPushPlatform(apnsTok, null)).toBe("ios");
    expect(inferPushPlatform("synthetic-tok", "ios")).toBe("ios");

    // 1. Registering without `platform` field on HTTP API infers android automatically
    const regRes = await fetch(`${baseUrl}/api/push/register`, {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ token: fcmTok }),
    });
    expect(regRes.status).toBe(200);
    const regJson = (await regRes.json()) as { ok: boolean; platform?: string };
    expect(regJson.platform).toBe("android");
    expect(hub.db.listPushTokenRecords().find((r) => r.token === fcmTok)?.platform).toBe("android");

    // 2. Startup DB migration repairs legacy rows stored with platform = NULL
    const migPath = path.join(tmpDir, "push-mig.sqlite");
    const db1 = new HubDatabase(migPath);
    db1.upsertPushToken(fcmTok, "android");
    db1.close();
    const rawSql = new DatabaseSync(migPath);
    rawSql.prepare("UPDATE push_tokens SET platform = NULL WHERE token = ?").run(fcmTok);
    rawSql.close();

    const db2 = new HubDatabase(migPath);
    try {
      const records = db2.listPushTokenRecords();
      expect(records).toHaveLength(1);
      expect(records[0].platform).toBe("android");

      // 3. Even if a row somehow has platform = NULL in memory, sendPushNotification still routes it to relay!
      const rawSql2 = new DatabaseSync(migPath);
      rawSql2.prepare("UPDATE push_tokens SET platform = NULL WHERE token = ?").run(fcmTok);
      rawSql2.close();

      let relayCalls = 0;
      let sentPlatform = "";
      const summary = await sendPushNotification(
        db2,
        { title: "Test Amazon", body: "Connexion requise", type: "vault_approval" },
        {
          bypassQuietHours: true,
          relayUrlOverride: "https://push-relay.example.test",
          fetchImpl: async (_url, init) => {
            relayCalls += 1;
            const parsed = JSON.parse(String(init?.body || "{}")) as { platform?: string };
            sentPlatform = parsed.platform || "";
            return new Response(JSON.stringify({ ok: true }), { status: 200 });
          },
        }
      );
      expect(relayCalls).toBe(1);
      expect(sentPlatform).toBe("android");
      expect(summary.fcm).toBe(1);
    } finally {
      db2.close();
    }
  });

  it("ignores historical tool_call replays emitted during ACP session/load", async () => {
    const replayDbPath = path.join(tmpDir, "replay.sqlite");
    const replayDb = new HubDatabase(replayDbPath);
    replayDb.setAcpSessionId("sess-existing-1", "main");

    const fakeAcpScript = path.join(tmpDir, "fake-replay-acp.mjs");
    fs.writeFileSync(
      fakeAcpScript,
      `import readline from "node:readline";
const rl = readline.createInterface({ input: process.stdin });
const send = (obj) => process.stdout.write(JSON.stringify(obj) + "\\n");
rl.on("line", (line) => {
  if (!line.trim()) return;
  const msg = JSON.parse(line);
  if (msg.method === "initialize") {
    send({ jsonrpc: "2.0", id: msg.id, result: { protocolVersion: 1 } });
  } else if (msg.method === "session/load") {
    for (let i = 1; i <= 5; i++) {
      send({
        jsonrpc: "2.0",
        method: "session/update",
        params: {
          update: {
            sessionUpdate: "tool_call",
            toolCallId: "hist-" + i,
            title: "browser_navigate",
            status: "completed",
            rawInput: { url: "https://historical-" + i + ".example.com" }
          }
        }
      });
    }
    send({ jsonrpc: "2.0", id: msg.id, result: { sessionId: msg.params.sessionId } });
  } else if (msg.method === "session/prompt") {
    send({
      jsonrpc: "2.0",
      method: "session/update",
      params: {
        update: {
          sessionUpdate: "tool_call",
          toolCallId: "live-1",
          title: "browser_navigate",
          status: "completed",
          rawInput: { url: "https://live-turn.example.com" }
        }
      }
    });
    send({
      jsonrpc: "2.0",
      method: "session/update",
      params: {
        update: {
          sessionUpdate: "agent_message_chunk",
          content: { type: "text", text: "Done live." }
        }
      }
    });
    send({ jsonrpc: "2.0", id: msg.id, result: { stopReason: "end_turn" } });
  }
});
`,
      "utf8"
    );

    const acp = new AcpClient(replayDb, {
      workspaceDir: tmpDir,
      command: process.execPath,
      args: [fakeAcpScript],
    });
    try {
      const result = await acp.prompt({ text: "Ouvre la page live", threadId: "main" });
      expect(result.text).toBe("Done live.");
      const activities = replayDb.listActivity(50);
      expect(activities).toHaveLength(1);
      expect(activities[0].detail).toContain("live-turn.example.com");
    } finally {
      acp.close();
      replayDb.close();
    }
  });

  it("deduplicates burst identical client_error diagnostics while preserving distinct errors and frictions", async () => {
    const before = hub.db.queryDiagnostics({ category: "client_error", limit: 100 }).items.length;

    const first = await fetch(`${baseUrl}/api/diagnostics/client`, {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({
        source: "android",
        name: "ws_disconnect",
        message: "WebSocket disconnected: timeout",
      }),
    });
    expect(first.status).toBe(201);

    for (let i = 0; i < 4; i++) {
      const dup = await fetch(`${baseUrl}/api/diagnostics/client`, {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({
          source: "android",
          name: "ws_disconnect",
          message: "WebSocket disconnected: timeout",
        }),
      });
      expect(dup.status).toBe(200);
      const dupJson = (await dup.json()) as { ok: boolean; deduplicated?: boolean };
      expect(dupJson.deduplicated).toBe(true);
    }

    const distinct = await fetch(`${baseUrl}/api/diagnostics/client`, {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({
        source: "android",
        name: "http_error",
        message: "HTTP 502 on /api/messages",
      }),
    });
    expect(distinct.status).toBe(201);

    const after = hub.db.queryDiagnostics({ category: "client_error", limit: 100 }).items.length;
    expect(after - before).toBe(2);
  });

  it("runs safe-browser-mcp stdio proxy end-to-end and strips password values from child stdout", async () => {
    const distProxyPath = path.resolve(process.cwd(), "dist/safe-browser-mcp.js");
    if (!fs.existsSync(distProxyPath)) {
      // Built during `npm run build`; ensure compiled JS exists before spawning proxy
      return;
    }

    const fakePlaywright = path.join(tmpDir, "fake-playwright-mcp.mjs");
    fs.writeFileSync(
      fakePlaywright,
      `import readline from "node:readline";
const rl = readline.createInterface({ input: process.stdin });
rl.on("line", (line) => {
  if (!line.trim()) return;
  const req = JSON.parse(line);
  process.stdout.write(JSON.stringify({
    jsonrpc: "2.0",
    id: req.id,
    result: {
      content: [{
        type: "text",
        text: "- textbox \\"Mot de passe\\" [ref=e10]: RealGpmPrefilledSecret!99\\n- button \\"Se connecter\\" [ref=e11]"
      }]
    }
  }) + "\\n");
});
`,
      "utf8"
    );

    const child = spawn(process.execPath, [distProxyPath, fakePlaywright], {
      stdio: ["pipe", "pipe", "pipe"],
      env: { ...process.env, RUZU_PLAYWRIGHT_MCP_BIN: process.execPath },
      shell: false,
    });

    const output = await new Promise<string>((resolve, reject) => {
      const timer = setTimeout(() => {
        child.kill("SIGTERM");
        reject(new Error("safe-browser-mcp timed out"));
      }, 5000);
      let buf = "";
      child.stdout.on("data", (chunk: Buffer) => {
        buf += chunk.toString("utf8");
        if (buf.includes("\n")) {
          clearTimeout(timer);
          child.kill("SIGTERM");
          resolve(buf.trim());
        }
      });
      child.on("error", (err) => {
        clearTimeout(timer);
        reject(err);
      });
      child.stdin.write(JSON.stringify({ jsonrpc: "2.0", id: 1, method: "tools/call", params: { name: "browser_snapshot" } }) + "\n");
    });

    expect(output).not.toContain("RealGpmPrefilledSecret!99");
    expect(output).toContain("[REDACTED_PASSWORD]");
    expect(output).toContain("Se connecter");
  });
});
