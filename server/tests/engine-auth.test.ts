import { spawn } from "node:child_process";
import fs from "node:fs";
import net from "node:net";
import os from "node:os";
import path from "node:path";
import { afterAll, beforeAll, describe, expect, it } from "vitest";
import { WebSocket } from "ws";
import { AcpClient, formatAcpRpcErrorMessage } from "../src/acp-client.js";
import { createHubServer, type HubServerHandle } from "../src/index.js";
import { ConnectorSecretCipher } from "../src/connectors/crypto-store.js";
import { HubDatabase } from "../src/db.js";
import {
  getActiveEngineEnv,
  getEngineConfigPaths,
  getEngineCredentialMeta,
  installAcpEngine,
  isAcpAuthError,
  killProcessTree,
  resolveAcpEngineLaunch,
  type AcpEngineInfo,
} from "../src/engines.js";

function createMockCodexOAuthAcpScript(filePath: string): void {
  fs.writeFileSync(
    filePath,
    `
import { spawn } from "node:child_process";
import fs from "node:fs";
import http from "node:http";
import path from "node:path";
import readline from "node:readline";

let callbackServer = null;
const rl = readline.createInterface({ input: process.stdin });

function send(obj) {
  process.stdout.write(JSON.stringify(obj) + "\\n");
}

rl.on("line", (line) => {
  if (!line.trim()) return;
  const msg = JSON.parse(line);

  const hyphenFlag = process.env.CODEX_HOME ? path.join(process.env.CODEX_HOME, "use-hyphenated-chatgpt") : "";
  const useHyphenatedMethod = Boolean(hyphenFlag && fs.existsSync(hyphenFlag));

  if (msg.method === "initialize") {
    send({
      jsonrpc: "2.0",
      id: msg.id,
      result: {
        protocolVersion: 1,
        authMethods: useHyphenatedMethod
          ? [
              { id: "api-key", name: "API Key" },
              { id: "chat-gpt", name: "Login with ChatGPT" }
            ]
          : [
              { id: "chatgpt", name: "Login with ChatGPT" },
              { id: "codex-api-key", name: "Codex API Key" },
              { id: "openai-api-key", name: "OpenAI API Key" }
            ]
      }
    });
    return;
  }

  if (msg.method === "authenticate") {
    const methodId = msg.params?.methodId;
    const expectedMethod = useHyphenatedMethod ? "chat-gpt" : "chatgpt";
    if (methodId !== expectedMethod) {
      send({ jsonrpc: "2.0", id: msg.id, error: { code: -32602, message: "Unsupported method: " + String(methodId) } });
      return;
    }
    const authId = msg.id;
    callbackServer = http.createServer((req, res) => {
      const u = new URL(req.url || "/", "http://127.0.0.1");
      if (u.pathname === "/auth/callback" && u.searchParams.get("code")) {
        const codexHome = process.env.CODEX_HOME;
        const silentRpcFlag = codexHome ? path.join(codexHome, "simulate-silent-rpc") : "";
        if (silentRpcFlag && fs.existsSync(silentRpcFlag)) {
          fs.rmSync(silentRpcFlag, { force: true });
          // Reproduce real prod bug: write auth.json at +150ms, never answer authenticate RPC,
          // and leave the HTTP callback response open (would previously stall 10s & fail).
          setTimeout(() => {
            if (codexHome) {
              fs.mkdirSync(codexHome, { recursive: true });
              fs.writeFileSync(
                path.join(codexHome, "auth.json"),
                JSON.stringify({
                  auth_mode: "chatgpt",
                  tokens: {
                    access_token: "chatgpt_fast_file_detect_" + u.searchParams.get("code"),
                    refresh_token: "chatgpt_refresh_fast",
                    id_token: "chatgpt_id_fast"
                  }
                }),
                "utf8"
              );
            }
          }, 150);
          return;
        }
        if (codexHome) {
          fs.mkdirSync(codexHome, { recursive: true });
          fs.writeFileSync(
            path.join(codexHome, "auth.json"),
            JSON.stringify({
              auth_mode: "chatgpt",
              tokens: {
                access_token: "chatgpt_access_" + u.searchParams.get("code"),
                refresh_token: "chatgpt_refresh_token",
                id_token: "chatgpt_id_token"
              }
            }),
            "utf8"
          );
        }
        res.writeHead(200, { "Content-Type": "text/plain" });
        res.end("Signed in");
        callbackServer.close();
        send({ jsonrpc: "2.0", id: authId, result: { ok: true } });
        return;
      }
      res.writeHead(400);
      res.end("Missing code");
    });

    callbackServer.listen(0, "127.0.0.1", () => {
      const addr = callbackServer.address();
      const port = typeof addr === "object" && addr ? addr.port : 1455;
      const redirectUri = encodeURIComponent("http://localhost:" + port + "/auth/callback");
      const authUrl = "https://auth.openai.com/oauth/authorize?client_id=app_codex_test&state=state123&redirect_uri=" + redirectUri;
      // If SIMULATE_SHARED_LOOPBACK_RACE flag file exists, close callback port immediately
      // and finish async token exchange 350ms later (reproduces real shared-loopback ECONNREFUSED race).
      const raceFlag = process.env.CODEX_HOME ? path.join(process.env.CODEX_HOME, "simulate-shared-loopback-race") : "";
      if (raceFlag && fs.existsSync(raceFlag)) {
        fs.rmSync(raceFlag, { force: true });
        setTimeout(() => {
          callbackServer.close();
          setTimeout(() => {
            const codexHome = process.env.CODEX_HOME;
            if (codexHome) {
              fs.mkdirSync(codexHome, { recursive: true });
              fs.writeFileSync(
                path.join(codexHome, "auth.json"),
                JSON.stringify({
                  auth_mode: "chatgpt",
                  tokens: {
                    access_token: "chatgpt_shared_loopback_ok",
                    refresh_token: "chatgpt_refresh_shared",
                    id_token: "chatgpt_id_shared"
                  }
                }),
                "utf8"
              );
            }
            send({ jsonrpc: "2.0", id: authId, result: { ok: true } });
          }, 350);
        }, 60);
      }
      // Invoke the xdg-open / BROWSER capture shim just like real codex-acp
      const browserBin = process.env.BROWSER || "xdg-open";
      const isWinCmd = process.platform === "win32" && browserBin.toLowerCase().endsWith(".cmd");
      const child = spawn(
        isWinCmd ? '"' + browserBin + '"' : browserBin,
        [isWinCmd ? '"' + authUrl + '"' : authUrl],
        {
          stdio: "ignore",
          shell: isWinCmd,
        }
      );
      child.on("error", () => {
        if (process.env.RUZU_AUTH_URL_FILE) {
          fs.writeFileSync(process.env.RUZU_AUTH_URL_FILE, authUrl + "\\n", "utf8");
        }
      });
    });
    return;
  }

  if (msg.method === "session/load") {
    send({ jsonrpc: "2.0", id: msg.id, error: { code: -32000, message: "session not found" } });
    return;
  }

  if (msg.method === "session/new") {
    const authFile = process.env.CODEX_HOME ? path.join(process.env.CODEX_HOME, "auth.json") : "";
    const hasFile = authFile && fs.existsSync(authFile);
    const hasKey = Boolean(process.env.OPENAI_API_KEY);
    if (!hasFile && !hasKey) {
      send({ jsonrpc: "2.0", id: msg.id, error: { code: -32000, message: "Authentication required" } });
      return;
    }
    send({ jsonrpc: "2.0", id: msg.id, result: { sessionId: "codex-sess-1" } });
    return;
  }

  if (msg.method === "session/prompt") {
    const text = msg.params?.prompt?.[0]?.text || "";
    if (text.includes("SIMULATE_EXPIRED_OAUTH")) {
      send({ jsonrpc: "2.0", id: msg.id, error: { code: -32001, message: "Authentication required: OAuth token expired" } });
      return;
    }
    send({
      jsonrpc: "2.0",
      method: "session/update",
      params: {
        sessionId: msg.params?.sessionId,
        update: {
          sessionUpdate: "agent_message_chunk",
          content: { type: "text", text: "Codex OK (" + (process.env.CODEX_HOME || "no-home") + ")" }
        }
      }
    });
    send({ jsonrpc: "2.0", id: msg.id, result: { stopReason: "end_turn" } });
  }
});
`,
    "utf8"
  );
}

function createMockClaudeApiOnlyAcpScript(filePath: string): void {
  fs.writeFileSync(
    filePath,
    `
import readline from "node:readline";
const rl = readline.createInterface({ input: process.stdin });
rl.on("line", (line) => {
  if (!line.trim()) return;
  const msg = JSON.parse(line);
  if (msg.method === "initialize") {
    process.stdout.write(JSON.stringify({
      jsonrpc: "2.0",
      id: msg.id,
      result: {
        protocolVersion: 1,
        authMethods: [{ id: "anthropic-api-key", name: "Anthropic API Key" }]
      }
    }) + "\\n");
  }
});
`,
    "utf8"
  );
}

function createMockAgyAcpScript(filePath: string): void {
  fs.writeFileSync(
    filePath,
    `
import readline from "node:readline";
const rl = readline.createInterface({ input: process.stdin });
rl.on("line", (line) => {
  if (!line.trim()) return;
  const msg = JSON.parse(line);
  if (msg.method === "initialize") {
    process.stdout.write(JSON.stringify({ jsonrpc: "2.0", id: msg.id, result: { protocolVersion: 1 } }) + "\\n");
  } else if (msg.method === "session/new") {
    process.stdout.write(JSON.stringify({ jsonrpc: "2.0", id: msg.id, result: { sessionId: "agy-sess-1" } }) + "\\n");
  } else if (msg.method === "session/prompt") {
    process.stdout.write(JSON.stringify({
      jsonrpc: "2.0",
      method: "session/update",
      params: {
        sessionId: msg.params?.sessionId,
        update: { sessionUpdate: "agent_message_chunk", content: { type: "text", text: "AGY OK" } }
      }
    }) + "\\n");
    process.stdout.write(JSON.stringify({ jsonrpc: "2.0", id: msg.id, result: { stopReason: "end_turn" } }) + "\\n");
  }
});
`,
    "utf8"
  );
}

describe("Multi-ACP Engine Authentication, Persistence & Guided OAuth", () => {
  let tmpDir: string;
  let enginesDir: string;
  let homeDir: string;
  let hub: HubServerHandle;
  let baseUrl: string;
  const ADMIN_TOKEN = "engine-auth-test-token";
  const AUTH = { Authorization: `Bearer ${ADMIN_TOKEN}` };

  let openedBrowserUrls: string[] = [];
  let closedTabIds: string[] = [];
  let mockBrowserTabs: Array<{ id: string; url: string; type?: string }> = [];

  beforeAll(async () => {
    process.env.AGY_SKIP_WARMUP = "1";
    tmpDir = fs.mkdtempSync(path.join(os.tmpdir(), "ruzu-engine-auth-"));
    enginesDir = path.join(tmpDir, "engines");
    homeDir = path.join(tmpDir, "home");
    fs.mkdirSync(enginesDir, { recursive: true });
    fs.mkdirSync(homeDir, { recursive: true });

    const mockAgyScript = path.join(tmpDir, "mock-agy.mjs");
    const mockCodexScript = path.join(tmpDir, "mock-codex.mjs");
    const mockClaudeScript = path.join(tmpDir, "mock-claude.mjs");
    createMockAgyAcpScript(mockAgyScript);
    createMockCodexOAuthAcpScript(mockCodexScript);
    createMockClaudeApiOnlyAcpScript(mockClaudeScript);

    hub = await createHubServer({
      port: 0,
      host: "127.0.0.1",
      dbPath: path.join(tmpDir, "hub.sqlite"),
      workspaceDir: path.join(tmpDir, "workspace"),
      acpCommand: process.execPath,
      acpArgs: [mockAgyScript],
      authMode: "token",
      token: ADMIN_TOKEN,
      enginesDir,
      engineHomeDir: homeDir,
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
          installed: true,
          description: "Codex",
          launchArgs: [mockCodexScript],
        },
        {
          id: "opencode",
          name: "OpenCode",
          command: "opencode",
          installed: true,
          description: "OpenCode",
        },
      ],
      engineAuthOptions: {
        cdpPollIntervalMs: 80,
        urlCaptureTimeoutMs: 8_000,
        probeBrowserAvailable: async () => true,
        openBrowserUrl: async (url) => {
          openedBrowserUrls.push(url);
          return true;
        },
        listBrowserTabs: async () => mockBrowserTabs,
        closeBrowserTab: async (tabId) => {
          closedTabIds.push(tabId);
        },
      },
    });
    baseUrl = `http://127.0.0.1:${hub.port}`;
  });

  afterAll(async () => {
    await hub?.close();
    fs.rmSync(tmpDir, { recursive: true, force: true, maxRetries: 10, retryDelay: 50 });
  });

  it("returns enriched AcpEngineInfo fields, blocks unauthenticated switch with 409 AUTH_REQUIRED, and supports activate: true on API key save", async () => {
    const listRes = await fetch(`${baseUrl}/api/engines`, { headers: AUTH });
    expect(listRes.status).toBe(200);
    const listJson = (await listRes.json()) as { active: string; engines: AcpEngineInfo[] };
    expect(listJson.active).toBe("agy");

    const agy = listJson.engines.find((e) => e.id === "agy")!;
    const codex = listJson.engines.find((e) => e.id === "codex")!;
    const claude = listJson.engines.find((e) => e.id === "claude")!;
    const opencode = listJson.engines.find((e) => e.id === "opencode")!;

    expect(agy.hasCredentials).toBe(true);
    expect(agy.authMethod).toBe("oauth");
    expect(agy.credentialHint).toBe("Google ✓");
    expect(agy.supportsOAuth).toBe(true);
    expect(agy.oauthLabel).toBe("Compte Google (AGY)");

    expect(codex.hasCredentials).toBe(false);
    expect(codex.authMethod).toBe("none");
    expect(codex.supportsOAuth).toBe(true);
    expect(codex.oauthLabel).toBe("ChatGPT (Plus / Pro)");

    expect(claude.hasCredentials).toBe(false);
    expect(claude.supportsOAuth).toBe(true);
    expect(claude.oauthLabel).toBe("Compte Claude");

    expect(opencode.hasCredentials).toBe(false);
    expect(opencode.supportsOAuth).toBe(false);
    expect(opencode.oauthLabel).toBeNull();

    // Switching to unauthenticated `codex` returns HTTP 409 AUTH_REQUIRED without mutating active engine!
    const guardRes = await fetch(`${baseUrl}/api/engines/active`, {
      method: "PATCH",
      headers: { ...AUTH, "Content-Type": "application/json" },
      body: JSON.stringify({ id: "codex" }),
    });
    expect(guardRes.status).toBe(409);
    const guardJson = (await guardRes.json()) as {
      ok: boolean;
      code: string;
      engineId: string;
      engine: AcpEngineInfo;
      engines: AcpEngineInfo[];
      error: string;
    };
    expect(guardJson.ok).toBe(false);
    expect(guardJson.code).toBe("AUTH_REQUIRED");
    expect(guardJson.engineId).toBe("codex");
    expect(guardJson.engine.id).toBe("codex");
    expect(guardJson.engines).toHaveLength(4);
    expect(guardJson.error).toContain("OpenAI Codex");

    // Verify active engine is STILL `agy`
    const afterGuard = (await (await fetch(`${baseUrl}/api/engines`, { headers: AUTH })).json()) as { active: string };
    expect(afterGuard.active).toBe("agy");

    // Saving API key with `activate: true` immediately switches active engine to `codex`
    const saveRes = await fetch(`${baseUrl}/api/engines/codex/credentials`, {
      method: "POST",
      headers: { ...AUTH, "Content-Type": "application/json" },
      body: JSON.stringify({ apiKey: "sk-proj-0000000000009a1f", activate: true }), // gitleaks:allow
    });
    expect(saveRes.status).toBe(200);
    const saveJson = (await saveRes.json()) as {
      ok: boolean;
      active: string;
      hasCredentials: boolean;
      credentialHint: string;
      engine: AcpEngineInfo;
    };
    expect(saveJson.ok).toBe(true);
    expect(saveJson.active).toBe("codex");
    expect(saveJson.hasCredentials).toBe(true);
    expect(saveJson.credentialHint).toBe("sk-p…9a1f");
    expect(saveJson.engine.authMethod).toBe("api_key");

    // Deleting active `codex` credentials cleans up and falls back to authenticated `agy`
    const delRes = await fetch(`${baseUrl}/api/engines/codex/credentials`, {
      method: "DELETE",
      headers: AUTH,
    });
    expect(delRes.status).toBe(200);
    const delJson = (await delRes.json()) as { ok: boolean; active: string; engine: AcpEngineInfo };
    expect(delJson.ok).toBe(true);
    expect(delJson.active).toBe("agy");
    expect(delJson.engine.hasCredentials).toBe(false);
    expect(delJson.engine.authMethod).toBe("none");
  });

  it("auto-migrates legacy ~/.codex/auth.json into persistent CODEX_HOME and injects persistent config dirs in getActiveEngineEnv", async () => {
    const cfgPaths = getEngineConfigPaths(enginesDir);
    const legacyDir = path.join(homeDir, ".codex");
    fs.mkdirSync(legacyDir, { recursive: true });
    // Empty/null auth.json must NOT be treated as valid credentials
    fs.writeFileSync(path.join(legacyDir, "auth.json"), JSON.stringify({ OPENAI_API_KEY: null, tokens: null }), "utf8");

    const beforeValid = (await (await fetch(`${baseUrl}/api/engines`, { headers: AUTH })).json()) as {
      engines: AcpEngineInfo[];
    };
    expect(beforeValid.engines.find((e) => e.id === "codex")?.hasCredentials).toBe(false);

    // Clean empty migrated file, write real legacy OAuth session
    fs.rmSync(cfgPaths.codexAuthFile, { force: true });
    fs.writeFileSync(
      path.join(legacyDir, "auth.json"),
      JSON.stringify({ tokens: { access_token: "legacy_oauth_tok", refresh_token: "legacy_ref" } }),
      "utf8"
    );

    const afterValid = (await (await fetch(`${baseUrl}/api/engines`, { headers: AUTH })).json()) as {
      engines: AcpEngineInfo[];
    };
    const codex = afterValid.engines.find((e) => e.id === "codex")!;
    expect(codex.hasCredentials).toBe(true);
    expect(codex.authMethod).toBe("oauth");
    expect(codex.credentialHint).toBe("ChatGPT ✓");
    expect(fs.existsSync(cfgPaths.codexAuthFile)).toBe(true);

    // Verify persistent config dirs injected into child env
    const env = getActiveEngineEnv(hub.db, (hub as unknown as { secretCipher?: never }).secretCipher ?? ({ decryptJson: () => null } as never), "codex", enginesDir);
    expect(env.CODEX_HOME).toBe(cfgPaths.codexHome);
    expect(env.CLAUDE_CONFIG_DIR).toBe(cfgPaths.claudeConfigDir);
    expect(env.XDG_DATA_HOME).toBe(cfgPaths.xdgDataHome);
    expect(env.XDG_CONFIG_HOME).toBe(cfgPaths.xdgConfigHome);

    // Clean up both persistent and legacy files via DELETE endpoint
    const delRes = await fetch(`${baseUrl}/api/engines/codex/credentials`, {
      method: "DELETE",
      headers: AUTH,
    });
    expect(delRes.status).toBe(200);
    expect(fs.existsSync(cfgPaths.codexAuthFile)).toBe(false);
    expect(fs.existsSync(path.join(legacyDir, "auth.json"))).toBe(false);
  });

  it("completes guided Codex OAuth flow (start -> status -> SSRF reject -> complete -> persisted CODEX_HOME/auth.json & auto-activate)", async () => {
    const startRes = await fetch(`${baseUrl}/api/engines/codex/auth/start`, {
      method: "POST",
      headers: { ...AUTH, "Content-Type": "application/json" },
      body: JSON.stringify({ openInBrowser: false }),
    });
    expect(startRes.status).toBe(200);
    const started = (await startRes.json()) as {
      ok: boolean;
      sessionId: string;
      engineId: string;
      authUrl: string;
      openedInBrowser: boolean;
      browserAvailable: boolean;
      status: string;
      instructions: string;
    };
    expect(started.ok).toBe(true);
    expect(started.engineId).toBe("codex");
    expect(started.status).toBe("pending");
    expect(started.openedInBrowser).toBe(false);
    expect(started.browserAvailable).toBe(true);
    expect(started.authUrl).toMatch(/^https:\/\/auth\.openai\.com\/oauth\/authorize\?/);

    // Status reports pending
    const statusPending = (await (
      await fetch(`${baseUrl}/api/engines/codex/auth/status?sessionId=${encodeURIComponent(started.sessionId)}`, {
        headers: AUTH,
      })
    ).json()) as { status: string };
    expect(statusPending.status).toBe("pending");

    // SSRF guard: reject non-localhost callback URL
    const ssrfRes = await fetch(`${baseUrl}/api/engines/codex/auth/complete`, {
      method: "POST",
      headers: { ...AUTH, "Content-Type": "application/json" },
      body: JSON.stringify({
        sessionId: started.sessionId,
        callbackUrlOrCode: "https://evil.example/auth/callback?code=steal",
      }),
    });
    expect(ssrfRes.status).toBe(400);

    // Extract captured redirect_uri from authUrl and submit valid callback URL
    const redirectUri = new URL(started.authUrl).searchParams.get("redirect_uri")!;
    const completeRes = await fetch(`${baseUrl}/api/engines/codex/auth/complete`, {
      method: "POST",
      headers: { ...AUTH, "Content-Type": "application/json" },
      body: JSON.stringify({
        sessionId: started.sessionId,
        callbackUrlOrCode: `${redirectUri}?code=codex_manual_ok&state=state123`,
        activate: true,
      }),
    });
    expect(completeRes.status).toBe(200);
    const completed = (await completeRes.json()) as {
      ok: boolean;
      active: string;
      engine: AcpEngineInfo;
      engines: AcpEngineInfo[];
    };
    expect(completed.ok).toBe(true);
    expect(completed.active).toBe("codex");
    expect(completed.engine.hasCredentials).toBe(true);
    expect(completed.engine.authMethod).toBe("oauth");
    expect(completed.engine.credentialHint).toBe("ChatGPT ✓");
    expect(fs.existsSync(getEngineConfigPaths(enginesDir).codexAuthFile)).toBe(true);

    // Status now reports completed
    const statusDone = (await (
      await fetch(`${baseUrl}/api/engines/codex/auth/status?sessionId=${encodeURIComponent(started.sessionId)}`, {
        headers: AUTH,
      })
    ).json()) as { status: string; active: string };
    expect(statusDone.status).toBe("completed");
    expect(statusDone.active).toBe("codex");

    // Verify a real chat turn works on the newly authenticated `codex` engine!
    const chatRes = await fetch(`${baseUrl}/api/messages`, {
      method: "POST",
      headers: { ...AUTH, "Content-Type": "application/json" },
      body: JSON.stringify({ text: "Bonjour Codex" }),
    });
    expect(chatRes.status).toBe(200);
    const chatJson = (await chatRes.json()) as { assistantMessage: { text: string } };
    expect(chatJson.assistantMessage.text).toContain("Codex OK");
  });

  it("auto-completes Codex OAuth via VM Chrome CDP tab watcher when openInBrowser: true and supports cancel", async () => {
    // Delete credentials first to start clean
    await fetch(`${baseUrl}/api/engines/codex/credentials`, { method: "DELETE", headers: AUTH });
    openedBrowserUrls = [];
    closedTabIds = [];
    mockBrowserTabs = [];

    const wsEvents: Array<Record<string, unknown>> = [];
    const ws = new WebSocket(`ws://127.0.0.1:${hub.port}/ws?token=${encodeURIComponent(ADMIN_TOKEN)}`);
    await new Promise<void>((resolve) => ws.on("open", () => resolve()));
    ws.on("message", (raw) => {
      try {
        wsEvents.push(JSON.parse(String(raw)) as Record<string, unknown>);
      } catch {
        // Ignore
      }
    });

    try {
      const startRes = await fetch(`${baseUrl}/api/engines/codex/auth/start`, {
        method: "POST",
        headers: { ...AUTH, "Content-Type": "application/json" },
        body: JSON.stringify({ openInBrowser: true }),
      });
      expect(startRes.status).toBe(200);
      const started = (await startRes.json()) as {
        sessionId: string;
        authUrl: string;
        openedInBrowser: boolean;
      };
      expect(started.openedInBrowser).toBe(true);
      expect(openedBrowserUrls).toEqual([started.authUrl]);

      // Simulate VM Chrome navigating to the localhost callback URL
      const redirectUri = new URL(started.authUrl).searchParams.get("redirect_uri")!;
      mockBrowserTabs = [
        { id: "tab-oauth-1", type: "page", url: `${redirectUri}?code=cdp_auto_code&state=state123` },
      ];

      // Poll status until auto-completed
      let finalStatus = "pending";
      for (let i = 0; i < 40; i++) {
        const s = (await (
          await fetch(`${baseUrl}/api/engines/codex/auth/status?sessionId=${encodeURIComponent(started.sessionId)}`, {
            headers: AUTH,
          })
        ).json()) as { status: string; active: string };
        finalStatus = s.status;
        if (finalStatus === "completed") break;
        await new Promise((r) => setTimeout(r, 80));
      }
      expect(finalStatus).toBe("completed");
      expect(closedTabIds).toContain("tab-oauth-1");
      expect(wsEvents.some((e) => e.type === "engine:auth_completed" && e.engineId === "codex")).toBe(true);

      // Verify cancel cleans up a pending session cleanly
      const cancelStart = (await (
        await fetch(`${baseUrl}/api/engines/codex/auth/start`, {
          method: "POST",
          headers: { ...AUTH, "Content-Type": "application/json" },
          body: JSON.stringify({ openInBrowser: false }),
        })
      ).json()) as { sessionId: string };
      const cancelRes = await fetch(`${baseUrl}/api/engines/codex/auth/cancel`, {
        method: "POST",
        headers: { ...AUTH, "Content-Type": "application/json" },
        body: JSON.stringify({ sessionId: cancelStart.sessionId }),
      });
      expect(cancelRes.status).toBe(200);
      const afterCancel = (await (
        await fetch(`${baseUrl}/api/engines/codex/auth/status?sessionId=${encodeURIComponent(cancelStart.sessionId)}`, {
          headers: AUTH,
        })
      ).json()) as { status: string };
      expect(afterCancel.status).toBe("expired");
    } finally {
      ws.close();
    }
  });

  it("survives shared-loopback ECONNREFUSED race mid-token-exchange without killing codex-acp and coalesces finalizeSuccess once", async () => {
    await fetch(`${baseUrl}/api/engines/codex/credentials`, { method: "DELETE", headers: AUTH });
    openedBrowserUrls = [];
    closedTabIds = [];
    mockBrowserTabs = [];

    const cfgPaths = getEngineConfigPaths(enginesDir);
    fs.mkdirSync(cfgPaths.codexHome, { recursive: true });
    // Instruct mock codex-acp to close its callback port immediately after emitting authUrl,
    // then resolve `authenticate` + write auth.json 350ms later while CDP watcher sees the callback tab.
    fs.writeFileSync(path.join(cfgPaths.codexHome, "simulate-shared-loopback-race"), "1", "utf8");

    const wsEvents: Array<Record<string, unknown>> = [];
    const ws = new WebSocket(`ws://127.0.0.1:${hub.port}/ws?token=${encodeURIComponent(ADMIN_TOKEN)}`);
    await new Promise<void>((resolve) => ws.on("open", () => resolve()));
    ws.on("message", (raw) => {
      try {
        wsEvents.push(JSON.parse(String(raw)) as Record<string, unknown>);
      } catch {
        // Ignore
      }
    });

    try {
      const startRes = await fetch(`${baseUrl}/api/engines/codex/auth/start`, {
        method: "POST",
        headers: { ...AUTH, "Content-Type": "application/json" },
        body: JSON.stringify({ openInBrowser: true }),
      });
      expect(startRes.status).toBe(200);
      const started = (await startRes.json()) as { sessionId: string; authUrl: string };
      const redirectUri = new URL(started.authUrl).searchParams.get("redirect_uri")!;

      // Wait briefly so mock codex-acp has closed its callback port -> CDP fetch hits ECONNREFUSED!
      await new Promise((r) => setTimeout(r, 120));
      mockBrowserTabs = [
        { id: "tab-race-1", type: "page", url: `${redirectUri}?code=shared_loopback_code&state=state123` },
      ];

      let finalStatus = "pending";
      for (let i = 0; i < 40; i++) {
        const s = (await (
          await fetch(`${baseUrl}/api/engines/codex/auth/status?sessionId=${encodeURIComponent(started.sessionId)}`, {
            headers: AUTH,
          })
        ).json()) as { status: string };
        finalStatus = s.status;
        if (finalStatus === "completed" || finalStatus === "failed") break;
        await new Promise((r) => setTimeout(r, 80));
      }

      expect(finalStatus).toBe("completed");
      expect(fs.existsSync(cfgPaths.codexAuthFile)).toBe(true);
      // Coalescing check: engine:auth_completed must be broadcast EXACTLY once!
      await new Promise((r) => setTimeout(r, 120));
      const completedEvents = wsEvents.filter((e) => e.type === "engine:auth_completed" && e.engineId === "codex");
      expect(completedEvents).toHaveLength(1);
    } finally {
      ws.close();
    }
  });

  it("handles API-key-only Claude ACP cleanly and rejects OAuth on OpenCode", async () => {
    const claudeStart = await fetch(`${baseUrl}/api/engines/claude/auth/start`, {
      method: "POST",
      headers: { ...AUTH, "Content-Type": "application/json" },
      body: JSON.stringify({ openInBrowser: false }),
    });
    expect(claudeStart.status).toBe(400);
    const claudeJson = (await claudeStart.json()) as { ok: boolean; error: string };
    expect(claudeJson.ok).toBe(false);
    expect(claudeJson.error).toContain("ANTHROPIC_API_KEY");

    const opencodeStart = await fetch(`${baseUrl}/api/engines/opencode/auth/start`, {
      method: "POST",
      headers: { ...AUTH, "Content-Type": "application/json" },
      body: JSON.stringify({ openInBrowser: false }),
    });
    expect(opencodeStart.status).toBe(400);
  });

  it("recovers gracefully from ACP auth errors during chat, broadcasts engine:auth_required, and flips hasCredentials to false", async () => {
    expect(isAcpAuthError("Authentication required")).toBe(true);
    expect(isAcpAuthError("Invalid API key provided")).toBe(true);
    expect(isAcpAuthError("Network timeout")).toBe(false);

    const wsEvents: Array<Record<string, unknown>> = [];
    const ws = new WebSocket(`ws://127.0.0.1:${hub.port}/ws?token=${encodeURIComponent(ADMIN_TOKEN)}`);
    await new Promise<void>((resolve) => ws.on("open", () => resolve()));
    ws.on("message", (raw) => {
      try {
        wsEvents.push(JSON.parse(String(raw)) as Record<string, unknown>);
      } catch {
        // Ignore
      }
    });

    try {
      // Codex is currently active with OAuth from previous test; trigger expired OAuth auth error during chat
      const res = await fetch(`${baseUrl}/api/messages`, {
        method: "POST",
        headers: { ...AUTH, "Content-Type": "application/json" },
        body: JSON.stringify({ text: "SIMULATE_EXPIRED_OAUTH" }),
      });
      expect(res.status).toBe(200);
      const body = (await res.json()) as { assistantMessage: { text: string } };
      expect(body.assistantMessage.text).toContain("OpenAI Codex");
      expect(body.assistantMessage.text).toContain("Connecter");
      expect(body.assistantMessage.text).toContain("AGY");

      // Give WS event a brief tick to arrive
      await new Promise((r) => setTimeout(r, 80));
      const authEvent = wsEvents.find((e) => e.type === "engine:auth_required") as
        | {
            type: string;
            engineId: string;
            engineName: string;
            supportsOAuth: boolean;
            oauthLabel: string | null;
            envKeyName: string | null;
          }
        | undefined;
      expect(authEvent).toBeDefined();
      expect(authEvent?.engineId).toBe("codex");
      expect(authEvent?.engineName).toBe("OpenAI Codex");
      expect(authEvent?.supportsOAuth).toBe(true);
      expect(authEvent?.oauthLabel).toBe("ChatGPT (Plus / Pro)");
      expect(authEvent?.envKeyName).toBe("OPENAI_API_KEY");

      // Verify hasCredentials flipped to false immediately after runtime OAuth expiration
      const enginesAfter = (await (await fetch(`${baseUrl}/api/engines`, { headers: AUTH })).json()) as {
        engines: AcpEngineInfo[];
      };
      expect(enginesAfter.engines.find((e) => e.id === "codex")?.hasCredentials).toBe(false);
    } finally {
      ws.close();
    }
  });

  it("detects extensionless ~/.gemini/antigravity-cli/antigravity-oauth-token-unified synchronously and self-heals startup from codex to agy", async () => {
    const healDir = fs.mkdtempSync(path.join(os.tmpdir(), "ruzu-agy-selfheal-"));
    const healHome = path.join(healDir, "home");
    const healEnginesDir = path.join(healDir, "engines");
    const healDbPath = path.join(healDir, "heal.sqlite");
    const agyCliDir = path.join(healHome, ".gemini", "antigravity-cli");
    fs.mkdirSync(agyCliDir, { recursive: true });
    fs.mkdirSync(healEnginesDir, { recursive: true });

    let healHub: HubServerHandle | null = null;
    try {
      // 1. Pre-seed DB stuck on unauthenticated `codex` (matches live OVH VM state)
      const preDb = new HubDatabase(healDbPath);
      const cipher = new ConnectorSecretCipher(healDir);
      preDb.setMeta("active_acp_engine", "codex");

      // Empty dir -> AGY not signed in
      expect(
        getEngineCredentialMeta(preDb, cipher, "agy", { enginesDir: healEnginesDir, homeDir: healHome })
      ).toEqual({ hasCredentials: false, authMethod: "none", credentialHint: null });

      // 0-byte file -> still false
      const unifiedTokenPath = path.join(agyCliDir, "antigravity-oauth-token-unified");
      fs.writeFileSync(unifiedTokenPath, "", "utf8");
      expect(
        getEngineCredentialMeta(preDb, cipher, "agy", { enginesDir: healEnginesDir, homeDir: healHome }).hasCredentials
      ).toBe(false);

      // Non-empty extensionless AGY file-keyring token -> synchronously detected as Google OAuth!
      fs.writeFileSync(unifiedTokenPath, "opaque-file-keyring-token-payload", "utf8");
      expect(
        getEngineCredentialMeta(preDb, cipher, "agy", { enginesDir: healEnginesDir, homeDir: healHome })
      ).toEqual({ hasCredentials: true, authMethod: "oauth", credentialHint: "Google ✓" });
      preDb.close();

      // 2. Boot fresh HubServer -> synchronous startup self-heal switches `codex` -> `agy` immediately!
      const mockAgy = path.join(healDir, "mock-agy.mjs");
      createMockAgyAcpScript(mockAgy);
      healHub = await createHubServer({
        port: 0,
        host: "127.0.0.1",
        dbPath: healDbPath,
        workspaceDir: path.join(healDir, "workspace"),
        acpCommand: process.execPath,
        acpArgs: [mockAgy],
        authMode: "token",
        token: ADMIN_TOKEN,
        enginesDir: healEnginesDir,
        engineHomeDir: healHome,
      });

      const res = await fetch(`http://127.0.0.1:${healHub.port}/api/engines`, { headers: AUTH });
      expect(res.status).toBe(200);
      const data = (await res.json()) as { active: string; engines: AcpEngineInfo[] };
      expect(data.active).toBe("agy");
      expect(healHub.db.getMeta("active_acp_engine")).toBe("agy");
      const agyInfo = data.engines.find((e) => e.id === "agy")!;
      expect(agyInfo.hasCredentials).toBe(true);
      expect(agyInfo.authMethod).toBe("oauth");
      expect(agyInfo.credentialHint).toBe("Google ✓");
    } finally {
      if (healHub) await healHub.close();
      fs.rmSync(healDir, { recursive: true, force: true, maxRetries: 10, retryDelay: 50 });
    }
  });

  it("terminates wrapper + grandchild process tree via killProcessTree so no orphan squats the TCP port", async () => {
    const treeDir = fs.mkdtempSync(path.join(os.tmpdir(), "ruzu-proctree-"));
    const grandchildScript = path.join(treeDir, "grandchild-tcp.mjs");
    const wrapperScript = path.join(treeDir, "wrapper-spawner.mjs");

    fs.writeFileSync(
      grandchildScript,
      `
import net from "node:net";
const srv = net.createServer();
srv.listen(0, "127.0.0.1", () => {
  const addr = srv.address();
  process.stdout.write("PORT=" + addr.port + "\\n");
});
setInterval(() => {}, 60000);
`,
      "utf8"
    );
    fs.writeFileSync(
      wrapperScript,
      `
import { spawn } from "node:child_process";
const child = spawn(process.execPath, [${JSON.stringify(grandchildScript)}], {
  stdio: ["ignore", "inherit", "inherit"],
});
child.on("exit", (code) => process.exit(code ?? 0));
setInterval(() => {}, 60000);
`,
      "utf8"
    );

    const wrapper = spawn(process.execPath, [wrapperScript], {
      stdio: ["pipe", "pipe", "pipe"],
      detached: process.platform !== "win32",
    });

    try {
      const heldPort = await new Promise<number>((resolve, reject) => {
        const t = setTimeout(() => reject(new Error("Timed out waiting for grandchild port")), 5_000);
        let buf = "";
        wrapper.stdout.on("data", (chunk: Buffer) => {
          buf += chunk.toString("utf8");
          const m = /PORT=(\d+)/.exec(buf);
          if (m) {
            clearTimeout(t);
            resolve(Number(m[1]));
          }
        });
        wrapper.on("error", (err) => {
          clearTimeout(t);
          reject(err);
        });
      });

      // Confirm port is actively held by grandchild
      const canBind = (port: number) =>
        new Promise<boolean>((resolve) => {
          const probe = net.createServer();
          probe.once("error", () => resolve(false));
          probe.listen(port, "127.0.0.1", () => {
            probe.close(() => resolve(true));
          });
        });
      expect(await canBind(heldPort)).toBe(false);

      // Kill the process tree and verify the grandchild dies and releases the port immediately
      killProcessTree(wrapper, 500);

      let freed = false;
      for (let i = 0; i < 40; i++) {
        if (await canBind(heldPort)) {
          freed = true;
          break;
        }
        await new Promise((r) => setTimeout(r, 80));
      }
      expect(freed).toBe(true);
    } finally {
      killProcessTree(wrapper, 200);
      fs.rmSync(treeDir, { recursive: true, force: true, maxRetries: 10, retryDelay: 50 });
    }
  });

  it("completes Codex OAuth in < 2s as soon as CODEX_HOME/auth.json is written even if authenticate RPC and HTTP callback hang", async () => {
    await fetch(`${baseUrl}/api/engines/codex/credentials`, { method: "DELETE", headers: AUTH });
    const cfgPaths = getEngineConfigPaths(enginesDir);
    fs.mkdirSync(cfgPaths.codexHome, { recursive: true });
    fs.writeFileSync(path.join(cfgPaths.codexHome, "simulate-silent-rpc"), "1", "utf8");

    const startRes = await fetch(`${baseUrl}/api/engines/codex/auth/start`, {
      method: "POST",
      headers: { ...AUTH, "Content-Type": "application/json" },
      body: JSON.stringify({ openInBrowser: false }),
    });
    expect(startRes.status).toBe(200);
    const started = (await startRes.json()) as { sessionId: string; authUrl: string };
    const redirectUri = new URL(started.authUrl).searchParams.get("redirect_uri")!;
    const callbackPort = Number(new URL(redirectUri).port);

    const t0 = Date.now();
    const completeRes = await fetch(`${baseUrl}/api/engines/codex/auth/complete`, {
      method: "POST",
      headers: { ...AUTH, "Content-Type": "application/json" },
      body: JSON.stringify({
        sessionId: started.sessionId,
        callbackUrlOrCode: `${redirectUri}?code=silent_rpc_fast&state=state123`,
        activate: true,
      }),
    });
    const elapsedMs = Date.now() - t0;

    expect(completeRes.status).toBe(200);
    expect(elapsedMs).toBeLessThan(2_000);
    const completed = (await completeRes.json()) as {
      ok: boolean;
      active: string;
      engine: AcpEngineInfo;
    };
    expect(completed.ok).toBe(true);
    expect(completed.active).toBe("codex");
    expect(completed.engine.hasCredentials).toBe(true);
    expect(completed.engine.authMethod).toBe("oauth");
    expect(completed.engine.credentialHint).toBe("ChatGPT ✓");

    // Verify callback port is released after cleanup (no lingering process holding port)
    let portFreed = false;
    for (let i = 0; i < 30; i++) {
      const ok = await new Promise<boolean>((resolve) => {
        const probe = net.createServer();
        probe.once("error", () => resolve(false));
        probe.listen(callbackPort, "127.0.0.1", () => {
          probe.close(() => resolve(true));
        });
      });
      if (ok) {
        portFreed = true;
        break;
      }
      await new Promise((r) => setTimeout(r, 80));
    }
    expect(portFreed).toBe(true);
  });

  it("selects hyphenated 'chat-gpt' authMethod advertised by @agentclientprotocol/codex-acp 2.18+", async () => {
    await fetch(`${baseUrl}/api/engines/codex/credentials`, { method: "DELETE", headers: AUTH });
    const cfgPaths = getEngineConfigPaths(enginesDir);
    fs.mkdirSync(cfgPaths.codexHome, { recursive: true });
    const hyphenFlag = path.join(cfgPaths.codexHome, "use-hyphenated-chatgpt");
    fs.writeFileSync(hyphenFlag, "1", "utf8");

    try {
      const startRes = await fetch(`${baseUrl}/api/engines/codex/auth/start`, {
        method: "POST",
        headers: { ...AUTH, "Content-Type": "application/json" },
        body: JSON.stringify({ openInBrowser: false }),
      });
      expect(startRes.status).toBe(200);
      const started = (await startRes.json()) as { ok: boolean; sessionId: string; authUrl: string };
      expect(started.ok).toBe(true);
      expect(started.authUrl).toMatch(/^https:\/\/auth\.openai\.com\/oauth\/authorize\?/);

      const redirectUri = new URL(started.authUrl).searchParams.get("redirect_uri")!;
      const completeRes = await fetch(`${baseUrl}/api/engines/codex/auth/complete`, {
        method: "POST",
        headers: { ...AUTH, "Content-Type": "application/json" },
        body: JSON.stringify({
          sessionId: started.sessionId,
          callbackUrlOrCode: `${redirectUri}?code=codex_hyphen_ok&state=state123`,
          activate: true,
        }),
      });
      expect(completeRes.status).toBe(200);
      const completed = (await completeRes.json()) as { ok: boolean; active: string; engine: AcpEngineInfo };
      expect(completed.ok).toBe(true);
      expect(completed.active).toBe("codex");
      expect(completed.engine.authMethod).toBe("oauth");
    } finally {
      fs.rmSync(hyphenFlag, { force: true });
    }
  });

  it("resolves claude-agent-acp ahead of legacy claude-code-acp with empty launch args", () => {
    const dir = fs.mkdtempSync(path.join(os.tmpdir(), "ruzu-claude-bin-"));
    try {
      const binDir = path.join(dir, "node_modules", ".bin");
      fs.mkdirSync(binDir, { recursive: true });
      fs.writeFileSync(path.join(binDir, "claude-code-acp"), "#!/usr/bin/env node\n", { mode: 0o755 });

      const legacyLaunch = resolveAcpEngineLaunch("claude", { enginesDir: dir });
      expect(path.basename(legacyLaunch.command)).toMatch(/^claude-code-acp/i);
      expect(legacyLaunch.args).toEqual([]);

      fs.writeFileSync(path.join(binDir, "claude-agent-acp"), "#!/usr/bin/env node\n", { mode: 0o755 });
      const officialLaunch = resolveAcpEngineLaunch("claude", { enginesDir: dir });
      expect(path.basename(officialLaunch.command)).toMatch(/^claude-agent-acp/i);
      expect(officialLaunch.args).toEqual([]);

      const cliLaunch = resolveAcpEngineLaunch("claude", {
        customDetector: () => [
          {
            id: "claude",
            name: "Claude Code",
            command: "/usr/local/bin/claude",
            installed: true,
            description: "Claude",
          },
        ],
      });
      expect(cliLaunch.args).toEqual(["--acp"]);
    } finally {
      fs.rmSync(dir, { recursive: true, force: true, maxRetries: 10, retryDelay: 50 });
    }
  });

  it("uninstalls legacy @zed-industries/* packages before installing official @agentclientprotocol/*@latest", async () => {
    const dir = fs.mkdtempSync(path.join(os.tmpdir(), "ruzu-legacy-migrate-"));
    try {
      // Case 1: legacy codex package present in node_modules/@zed-industries/codex-acp
      fs.mkdirSync(path.join(dir, "node_modules", "@zed-industries", "codex-acp"), { recursive: true });
      const codexCalls: Array<{ file: string; args: readonly string[]; shell?: false }> = [];
      await installAcpEngine("codex", {
        enginesDir: dir,
        execFileImpl: async (file, args, options) => {
          codexCalls.push({ file, args, shell: options.shell });
          return { stdout: "", stderr: "" };
        },
      });
      expect(codexCalls).toHaveLength(2);
      expect(codexCalls[0]).toEqual({
        file: "npm",
        args: ["uninstall", "--prefix", dir, "--no-audit", "--no-fund", "@zed-industries/codex-acp"],
        shell: false,
      });
      expect(codexCalls[1]).toEqual({
        file: "npm",
        args: ["install", "--prefix", dir, "--no-audit", "--no-fund", "@agentclientprotocol/codex-acp@latest"],
        shell: false,
      });

      // Case 2: legacy claude package recorded in package.json dependencies
      fs.writeFileSync(
        path.join(dir, "package.json"),
        JSON.stringify({ dependencies: { "@zed-industries/claude-code-acp": "^0.14.0" } }),
        "utf8"
      );
      const claudeCalls: Array<{ file: string; args: readonly string[]; shell?: false }> = [];
      await installAcpEngine("claude", {
        enginesDir: dir,
        execFileImpl: async (file, args, options) => {
          claudeCalls.push({ file, args, shell: options.shell });
          return { stdout: "", stderr: "" };
        },
      });
      expect(claudeCalls).toHaveLength(2);
      expect(claudeCalls[0]).toEqual({
        file: "npm",
        args: ["uninstall", "--prefix", dir, "--no-audit", "--no-fund", "@zed-industries/claude-code-acp"],
        shell: false,
      });
      expect(claudeCalls[1]).toEqual({
        file: "npm",
        args: ["install", "--prefix", dir, "--no-audit", "--no-fund", "@agentclientprotocol/claude-agent-acp@latest"],
        shell: false,
      });
    } finally {
      fs.rmSync(dir, { recursive: true, force: true, maxRetries: 10, retryDelay: 50 });
    }
  });

  it("extracts nested JSON-RPC msg.error.data details instead of opaque 'Internal error' and bounds length <= 280 chars", async () => {
    expect(
      formatAcpRpcErrorMessage({
        code: -32603,
        message: "Internal error",
        data: '{"error":{"message":"The model gpt-5.3-codex is not accessible on this account"}}',
      })
    ).toBe("The model gpt-5.3-codex is not accessible on this account");

    expect(
      formatAcpRpcErrorMessage({
        code: -32603,
        message: "Internal error",
        data: { message: "ChatGPT session expired" },
      })
    ).toBe("ChatGPT session expired");

    expect(
      formatAcpRpcErrorMessage({
        code: -32603,
        message: "Internal error",
        data: { message: "Internal error", details: "Upstream 502 Bad Gateway" },
      })
    ).toBe("Upstream 502 Bad Gateway");

    expect(
      formatAcpRpcErrorMessage({
        code: -32000,
        message: "Request failed",
        data: { error: { message: "401 Unauthorized: invalid_api_key" } },
      })
    ).toBe("Request failed: 401 Unauthorized: invalid_api_key");

    const longMsg = formatAcpRpcErrorMessage({
      code: -32603,
      message: "Internal error",
      data: { message: "X".repeat(500) },
    });
    expect(longMsg.length).toBeLessThanOrEqual(280);
    expect(longMsg.endsWith("…")).toBe(true);

    // End-to-end AcpClient verification: msg.error with generic "Internal error" + nested JSON in data.message
    const errDir = fs.mkdtempSync(path.join(os.tmpdir(), "ruzu-acp-err-"));
    const errScript = path.join(errDir, "mock-err-acp.mjs");
    fs.writeFileSync(
      errScript,
      `
import readline from "node:readline";
const rl = readline.createInterface({ input: process.stdin });
const send = (obj) => process.stdout.write(JSON.stringify(obj) + "\\n");
rl.on("line", (line) => {
  if (!line.trim()) return;
  const msg = JSON.parse(line);
  if (msg.method === "initialize") {
    send({ jsonrpc: "2.0", id: msg.id, result: { protocolVersion: 1 } });
  } else if (msg.method === "session/new") {
    send({ jsonrpc: "2.0", id: msg.id, result: { sessionId: "sess-err-1" } });
  } else if (msg.method === "session/prompt") {
    send({
      jsonrpc: "2.0",
      id: msg.id,
      error: {
        code: -32603,
        message: "Internal error",
        data: { message: JSON.stringify({ error: { message: "model_not_in_accessible_catalog" } }) }
      }
    });
  }
});
`,
      "utf8"
    );

    const db = new HubDatabase(path.join(errDir, "err.sqlite"));
    const client = new AcpClient(db, {
      workspaceDir: errDir,
      command: process.execPath,
      args: [errScript],
    });
    try {
      await expect(client.prompt({ text: "test prompt" })).rejects.toThrow("model_not_in_accessible_catalog");
    } finally {
      client.close();
      db.close();
      fs.rmSync(errDir, { recursive: true, force: true, maxRetries: 10, retryDelay: 50 });
    }
  });

  it("authenticates Claude Code via `claude-agent-acp --cli auth login --claudeai`, prioritizes full RUZU_AUTH_URL_FILE URL over shortened stdout URL, persists .credentials.json, and kills process tree", async () => {
    const claudeDir = fs.mkdtempSync(path.join(os.tmpdir(), "ruzu-claude-cli-oauth-"));
    const claudeEnginesDir = path.join(claudeDir, "engines");
    const claudeHomeDir = path.join(claudeDir, "home");
    fs.mkdirSync(claudeEnginesDir, { recursive: true });
    fs.mkdirSync(claudeHomeDir, { recursive: true });

    // Script name includes `claude-agent-acp` so detectClaudeCliLoginMode routes via `--cli auth login --claudeai`
    const mockClaudeAgentScript = path.join(claudeDir, "mock-claude-agent-acp.mjs");
    fs.writeFileSync(
      mockClaudeAgentScript,
      `
import { spawn } from "node:child_process";
import fs from "node:fs";
import http from "node:http";
import path from "node:path";
import readline from "node:readline";

const args = process.argv.slice(2);
const expected = ["--cli", "auth", "login", "--claudeai"];
if (args.length !== expected.length || args.some((a, i) => a !== expected[i])) {
  process.stderr.write("Unexpected args: " + JSON.stringify(args) + "\\n");
  process.exit(2);
}
if (process.env.ANTHROPIC_API_KEY) {
  process.stderr.write("ANTHROPIC_API_KEY should be stripped during Claude OAuth\\n");
  process.exit(3);
}
const configDir = process.env.CLAUDE_CONFIG_DIR;
if (!configDir) {
  process.stderr.write("Missing CLAUDE_CONFIG_DIR\\n");
  process.exit(4);
}

const writeCreds = (tag) => {
  fs.mkdirSync(configDir, { recursive: true });
  fs.writeFileSync(
    path.join(configDir, ".credentials.json"),
    JSON.stringify({
      claudeAiOauth: {
        accessToken: "claude_oauth_access_" + tag,
        refreshToken: "claude_oauth_refresh_" + tag,
        expiresAt: Date.now() + 3600_000,
        subscriptionType: "max"
      }
    }),
    "utf8"
  );
};

// Also support raw code paste via stdin ("Paste code here if prompted >")
const rl = readline.createInterface({ input: process.stdin });
rl.on("line", (line) => {
  const code = line.trim();
  if (!code) return;
  writeCreds("stdin_" + code);
  process.exit(0);
});

const server = http.createServer((req, res) => {
  const u = new URL(req.url || "/", "http://127.0.0.1");
  if (u.pathname === "/callback" && u.searchParams.get("code")) {
    writeCreds(u.searchParams.get("code"));
    res.writeHead(200, { "Content-Type": "text/plain" });
    res.end("Claude signed in");
    // Deliberately linger briefly to verify fast file watcher + killProcessTree release the callback port
    setInterval(() => {}, 60_000);
    return;
  }
  res.writeHead(400);
  res.end("Missing code");
});

server.listen(0, "127.0.0.1", () => {
  const addr = server.address();
  const port = typeof addr === "object" && addr ? addr.port : 39973;
  // 1) Immediately print shortened URL WITHOUT redirect_uri on stdout (real claude-agent-acp behavior)
  process.stdout.write("Open: https://claude.ai/oauth/authorize?z-short-preview\\nPaste code here if prompted > ");

  // 2) 120ms later, invoke BROWSER/xdg-open shim with the FULL OAuth URL carrying localhost:<port>/callback
  const fullUrl =
    "https://claude.com/cai/oauth/authorize?code=true&client_id=claude-code-test&redirect_uri=" +
    encodeURIComponent("http://localhost:" + port + "/callback") +
    "&state=st_claude_123";
  setTimeout(() => {
    const browserBin = process.env.BROWSER || "xdg-open";
    const isWinCmd = process.platform === "win32" && browserBin.toLowerCase().endsWith(".cmd");
    const child = spawn(
      isWinCmd ? '"' + browserBin + '"' : browserBin,
      [isWinCmd ? '"' + fullUrl + '"' : fullUrl],
      { stdio: "ignore", shell: isWinCmd }
    );
    child.on("error", () => {
      if (process.env.RUZU_AUTH_URL_FILE) {
        fs.writeFileSync(process.env.RUZU_AUTH_URL_FILE, fullUrl + "\\n", "utf8");
      }
    });
  }, 120);
});
`,
      "utf8"
    );

    const mockAgyScript = path.join(claudeDir, "mock-agy.mjs");
    createMockAgyAcpScript(mockAgyScript);

    let claudeHub: HubServerHandle | null = null;
    try {
      claudeHub = await createHubServer({
        port: 0,
        host: "127.0.0.1",
        dbPath: path.join(claudeDir, "hub.sqlite"),
        workspaceDir: path.join(claudeDir, "workspace"),
        acpCommand: process.execPath,
        acpArgs: [mockAgyScript],
        authMode: "token",
        token: ADMIN_TOKEN,
        enginesDir: claudeEnginesDir,
        engineHomeDir: claudeHomeDir,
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
            launchArgs: [mockClaudeAgentScript],
          },
        ],
        engineAuthOptions: {
          urlCaptureTimeoutMs: 6_000,
          probeBrowserAvailable: async () => true,
        },
      });
      const claudeBase = `http://127.0.0.1:${claudeHub.port}`;

      // Pre-save an API key to confirm OAuth strips ANTHROPIC_API_KEY during login and replaces it upon success
      await fetch(`${claudeBase}/api/engines/claude/credentials`, {
        method: "POST",
        headers: { ...AUTH, "Content-Type": "application/json" },
        body: JSON.stringify({ apiKey: "sk-ant-0000000000001234" }), // gitleaks:allow
      });

      // 1) Start Claude OAuth -> must wait past shortened stdout URL and return full RUZU_AUTH_URL_FILE URL
      const startRes = await fetch(`${claudeBase}/api/engines/claude/auth/start`, {
        method: "POST",
        headers: { ...AUTH, "Content-Type": "application/json" },
        body: JSON.stringify({ openInBrowser: false }),
      });
      expect(startRes.status).toBe(200);
      const started = (await startRes.json()) as {
        ok: boolean;
        sessionId: string;
        engineId: string;
        authUrl: string;
        instructions: string;
      };
      expect(started.ok).toBe(true);
      expect(started.engineId).toBe("claude");
      expect(started.authUrl).toMatch(/^https:\/\/claude\.com\/cai\/oauth\/authorize\?/);
      const parsedAuth = new URL(started.authUrl);
      const redirectUri = parsedAuth.searchParams.get("redirect_uri")!;
      expect(redirectUri).toMatch(/^http:\/\/localhost:\d+\/callback$/);
      const callbackPort = Number(new URL(redirectUri).port);
      expect(started.instructions).toContain(`http://localhost:${callbackPort}/callback`);

      // 2) Complete via loopback /callback relay -> persists .credentials.json, activates claude, releases port
      const completeRes = await fetch(`${claudeBase}/api/engines/claude/auth/complete`, {
        method: "POST",
        headers: { ...AUTH, "Content-Type": "application/json" },
        body: JSON.stringify({
          sessionId: started.sessionId,
          callbackUrlOrCode: `${redirectUri}?code=claude_cb_ok&state=st_claude_123`,
          activate: true,
        }),
      });
      expect(completeRes.status).toBe(200);
      const completed = (await completeRes.json()) as {
        ok: boolean;
        active: string;
        engine: AcpEngineInfo;
      };
      expect(completed.ok).toBe(true);
      expect(completed.active).toBe("claude");
      expect(completed.engine.hasCredentials).toBe(true);
      expect(completed.engine.authMethod).toBe("oauth");
      expect(completed.engine.credentialHint).toBe("Claude ✓");
      expect(fs.existsSync(getEngineConfigPaths(claudeEnginesDir).claudeAuthFile)).toBe(true);

      // Verify callback port is cleanly released after killProcessTree
      let portFreed = false;
      for (let i = 0; i < 30; i++) {
        const ok = await new Promise<boolean>((resolve) => {
          const probe = net.createServer();
          probe.once("error", () => resolve(false));
          probe.listen(callbackPort, "127.0.0.1", () => {
            probe.close(() => resolve(true));
          });
        });
        if (ok) {
          portFreed = true;
          break;
        }
        await new Promise((r) => setTimeout(r, 80));
      }
      expect(portFreed).toBe(true);

      // 3) Verify DELETE clears .credentials.json and raw code paste on stdin also completes cleanly
      const delRes = await fetch(`${claudeBase}/api/engines/claude/credentials`, {
        method: "DELETE",
        headers: AUTH,
      });
      expect(delRes.status).toBe(200);
      expect(fs.existsSync(getEngineConfigPaths(claudeEnginesDir).claudeAuthFile)).toBe(false);

      const start2 = (await (
        await fetch(`${claudeBase}/api/engines/claude/auth/start`, {
          method: "POST",
          headers: { ...AUTH, "Content-Type": "application/json" },
          body: JSON.stringify({ openInBrowser: false }),
        })
      ).json()) as { sessionId: string };
      const complete2 = await fetch(`${claudeBase}/api/engines/claude/auth/complete`, {
        method: "POST",
        headers: { ...AUTH, "Content-Type": "application/json" },
        body: JSON.stringify({
          sessionId: start2.sessionId,
          callbackUrlOrCode: "raw_code_paste_ok#st_claude_123",
          activate: true,
        }),
      });
      expect(complete2.status).toBe(200);
      const completed2 = (await complete2.json()) as { ok: boolean; active: string; engine: AcpEngineInfo };
      expect(completed2.ok).toBe(true);
      expect(completed2.active).toBe("claude");
      expect(completed2.engine.authMethod).toBe("oauth");
      expect(completed2.engine.credentialHint).toBe("Claude ✓");
    } finally {
      if (claudeHub) await claudeHub.close();
      fs.rmSync(claudeDir, { recursive: true, force: true, maxRetries: 10, retryDelay: 50 });
    }
  });
});
