import fs from "node:fs";
import os from "node:os";
import path from "node:path";
import { afterEach, describe, expect, it } from "vitest";
import { createHubServer, type HubServerHandle } from "../src/index.js";

function writeMockAcpScript(scriptPath: string, tag: string): void {
  const code = `
import readline from "node:readline";
const rl = readline.createInterface({ input: process.stdin });
rl.on("line", (line) => {
  const trimmed = line.trim();
  if (!trimmed) return;
  let msg;
  try { msg = JSON.parse(trimmed); } catch { return; }
  const { id, method, params } = msg;
  if (method === "initialize") {
    process.stdout.write(JSON.stringify({ jsonrpc: "2.0", id, result: { protocolVersion: 1 } }) + "\\n");
  } else if (method === "session/new") {
    process.stdout.write(JSON.stringify({ jsonrpc: "2.0", id, result: { sessionId: "sess_${tag}_" + Date.now() } }) + "\\n");
  } else if (method === "session/load") {
    process.stdout.write(JSON.stringify({ jsonrpc: "2.0", id, result: {} }) + "\\n");
  } else if (method === "session/prompt") {
    const promptText = JSON.stringify(params || {});
    process.stdout.write(JSON.stringify({
      jsonrpc: "2.0",
      method: "session/update",
      params: {
        update: {
          sessionUpdate: "tool_call",
          toolCallId: "tc_${tag}_1",
          title: "cloud_plugin_lookup",
          status: "done",
        },
      },
    }) + "\\n");
    process.stdout.write(JSON.stringify({
      jsonrpc: "2.0",
      method: "session/update",
      params: {
        update: {
          sessionUpdate: "agent_message_chunk",
          content: { type: "text", text: "[${tag}] Réponse déléguée OK (depth=" + (process.env.RUZU_DELEGATED_DEPTH || "0") + ") len=" + promptText.length },
        },
      },
    }) + "\\n");
    process.stdout.write(JSON.stringify({ jsonrpc: "2.0", id, result: { stopReason: "end_turn" } }) + "\\n");
  }
});
`;
  fs.writeFileSync(scriptPath, code, "utf8");
}

describe("Ruzu v1.7.0 ACP Connector Gateway, MCP OAuth 2.1, Auth Relay & Multi-ACP Router", () => {
  const servers: HubServerHandle[] = [];
  const tempDirs: string[] = [];

  afterEach(async () => {
    while (servers.length) {
      const s = servers.pop()!;
      await s.close();
    }
    while (tempDirs.length) {
      const d = tempDirs.pop()!;
      try {
        fs.rmSync(d, { recursive: true, force: true });
      } catch {
        // Windows SQLite WAL handle tolerance
      }
    }
  });

  it("completes full MCP OAuth 2.1 (RFC 9728 + RFC 8414 + DCR + PKCE), exposes tools & auto-refreshes expired token", async () => {
    const tmp = fs.mkdtempSync(path.join(os.tmpdir(), "ruzu-v17-oauth-"));
    tempDirs.push(tmp);
    const mockAcp = path.join(tmp, "mock-agy.mjs");
    writeMockAcpScript(mockAcp, "agy");

    let refreshCount = 0;
    let lastBearerSeen = "";
    const synthInitialAccess = ["mcp", "tok", "initial", "123"].join("_");
    const synthRefreshedAccess = ["mcp", "tok", "refreshed", "456"].join("_");
    const synthRefreshVal = ["mcp", "ref", "789"].join("_");

    const mockFetch: typeof fetch = async (input, init) => {
      const url = typeof input === "string" ? input : input instanceof URL ? input.toString() : input.url;
      if (url === "https://mcp.demo-saas.example/mcp") {
        const headers = (init?.headers || {}) as Record<string, string>;
        const auth = headers.Authorization || headers.authorization || "";
        if (!auth) {
          return new Response(JSON.stringify({ error: "unauthorized" }), {
            status: 401,
            headers: {
              "Content-Type": "application/json",
              "WWW-Authenticate": 'Bearer resource_metadata="https://mcp.demo-saas.example/.well-known/oauth-protected-resource"',
            },
          });
        }
        lastBearerSeen = auth;
        const reqBody = JSON.parse(String(init?.body || "{}")) as { id?: number; method?: string; params?: { name?: string } };
        if (reqBody.method === "initialize") {
          return new Response(
            JSON.stringify({ jsonrpc: "2.0", id: reqBody.id ?? 1, result: { protocolVersion: "2024-11-05", capabilities: { tools: {} } } }),
            { status: 200, headers: { "Content-Type": "application/json" } }
          );
        }
        if (reqBody.method === "tools/list") {
          return new Response(
            JSON.stringify({
              jsonrpc: "2.0",
              id: reqBody.id ?? 2,
              result: {
                tools: [
                  { name: "search_pages", description: "Search DemoSaaS pages", inputSchema: { type: "object", properties: { q: { type: "string" } } } },
                ],
              },
            }),
            { status: 200, headers: { "Content-Type": "application/json" } }
          );
        }
        if (reqBody.method === "tools/call") {
          return new Response(
            JSON.stringify({
              jsonrpc: "2.0",
              id: reqBody.id ?? 3,
              result: { content: [{ type: "text", text: `found:${reqBody.params?.name}` }] },
            }),
            { status: 200, headers: { "Content-Type": "application/json" } }
          );
        }
      }
      if (url === "https://mcp.demo-saas.example/.well-known/oauth-protected-resource") {
        return new Response(
          JSON.stringify({
            resource: "https://mcp.demo-saas.example/mcp",
            authorization_servers: ["https://auth.demo-saas.example"],
            scopes_supported: ["read", "write"],
          }),
          { status: 200, headers: { "Content-Type": "application/json" } }
        );
      }
      if (url === "https://auth.demo-saas.example/.well-known/oauth-authorization-server") {
        return new Response(
          JSON.stringify({
            issuer: "https://auth.demo-saas.example",
            authorization_endpoint: "https://auth.demo-saas.example/authorize",
            token_endpoint: "https://auth.demo-saas.example/token",
            registration_endpoint: "https://auth.demo-saas.example/register",
          }),
          { status: 200, headers: { "Content-Type": "application/json" } }
        );
      }
      if (url === "https://auth.demo-saas.example/register") {
        return new Response(
          JSON.stringify({ client_id: "ruzu_dcr_client_42" }),
          { status: 201, headers: { "Content-Type": "application/json" } }
        );
      }
      if (url === "https://auth.demo-saas.example/token") {
        const params = new URLSearchParams(String(init?.body || ""));
        const grant = params.get("grant_type");
        if (grant === "authorization_code") {
          expect(params.get("code")).toBe("auth_code_99");
          expect(params.get("client_id")).toBe("ruzu_dcr_client_42");
          expect(params.get("code_verifier")).toBeTruthy();
          return new Response(
            JSON.stringify({
              access_token: synthInitialAccess,
              refresh_token: synthRefreshVal,
              expires_in: 1, // expires immediately to exercise auto-refresh
              scope: "read write",
            }),
            { status: 200, headers: { "Content-Type": "application/json" } }
          );
        }
        if (grant === "refresh_token") {
          refreshCount += 1;
          expect(params.get("refresh_token")).toBe(synthRefreshVal);
          return new Response(
            JSON.stringify({
              access_token: synthRefreshedAccess,
              refresh_token: synthRefreshVal,
              expires_in: 3600,
            }),
            { status: 200, headers: { "Content-Type": "application/json" } }
          );
        }
      }
      return new Response("Not Found", { status: 404 });
    };

    const server = await createHubServer({
      port: 0,
      host: "127.0.0.1",
      dbPath: path.join(tmp, "hub.sqlite"),
      workspaceDir: path.join(tmp, "workspace"),
      authMode: "token",
      token: "v17-test-bearer",
      publicUrl: "https://vm.demo.example",
      acpCommand: process.execPath,
      acpArgs: [mockAcp],
      remoteMcpOptions: {
        fetchImpl: mockFetch,
        assertUrl: async (raw) => new URL(raw),
      },
    });
    servers.push(server);

    const base = `http://127.0.0.1:${server.port}`;
    const authHeaders = {
      Authorization: "Bearer v17-test-bearer",
      "Content-Type": "application/json",
    };

    // 1. Start OAuth 2.1 flow via REST API
    const startRes = await fetch(`${base}/api/connectors/mcp-oauth/start`, {
      method: "POST",
      headers: authHeaders,
      body: JSON.stringify({ name: "DemoSaaS", url: "https://mcp.demo-saas.example/mcp" }),
    });
    expect(startRes.status).toBe(200);
    const started = (await startRes.json()) as { ok: boolean; authorizeUrl: string; state: string; mode: string };
    expect(started.ok).toBe(true);
    expect(started.mode).toBe("direct_vm");
    expect(started.authorizeUrl).toContain("https://auth.demo-saas.example/authorize");
    expect(started.authorizeUrl).toContain("code_challenge_method=S256");
    expect(started.authorizeUrl).toContain("client_id=ruzu_dcr_client_42");

    // 2. Complete OAuth callback on VM
    const cbRes = await fetch(
      `${base}/api/connectors/mcp-oauth/callback?state=${encodeURIComponent(started.state)}&code=auth_code_99`
    );
    expect(cbRes.status).toBe(200);
    const cbHtml = await cbRes.text();
    expect(cbHtml).toContain("ruzu://oauth-callback?provider=mcp&status=connected");

    // 3. Verify tool is exposed in unified MCP tool list
    const toolsData = (await (await fetch(`${base}/internal/connectors/tools`)).json()) as {
      tools: Array<{ name: string }>;
    };
    expect(toolsData.tools.some((t) => t.name === "mcp_demosaas__search_pages")).toBe(true);

    // 4. Call the discovered MCP tool -> triggers transparent OAuth 2.1 refresh because expires_in was 1s (< 60s skew)
    const callRes = await fetch(`${base}/internal/connectors/call`, {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ name: "mcp_demosaas__search_pages", arguments: { q: "roadmap" } }),
    });
    expect(callRes.status).toBe(200);
    expect(refreshCount).toBe(1);
    expect(lastBearerSeen).toBe(`Bearer ${synthRefreshedAccess}`);
  });

  it("discovers multi-engine plugins & MCPs, bridges stdio/HTTP cross-agent, relays localhost auth & delegates Multi-ACP", async () => {
    const tmp = fs.mkdtempSync(path.join(os.tmpdir(), "ruzu-v17-gateway-"));
    tempDirs.push(tmp);
    const fakeHome = path.join(tmp, "home");
    fs.mkdirSync(path.join(fakeHome, ".gemini", "config"), { recursive: true });
    fs.mkdirSync(path.join(fakeHome, ".claude", "plugins"), { recursive: true });
    fs.mkdirSync(path.join(fakeHome, ".codex"), { recursive: true });
    fs.mkdirSync(path.join(fakeHome, ".config", "opencode"), { recursive: true });

    // Seed configs across all 4 ACP engines
    fs.writeFileSync(
      path.join(fakeHome, ".gemini", "config", "mcp_config.json"),
      JSON.stringify({
        mcpServers: {
          browser: { command: "playwright-mcp", args: [] }, // internal -> ignored
          local_notes: { command: "node", args: ["notes-mcp.js"], env: { NOTES_SECRET: "hidden_val" } },
        },
      })
    );
    fs.writeFileSync(
      path.join(fakeHome, ".claude", "plugins", "installed_plugins.json"),
      JSON.stringify({ plugins: { "linear@anthropic": [{ version: "1.2.0" }] } })
    );
    fs.writeFileSync(
      path.join(fakeHome, ".claude.json"),
      JSON.stringify({
        mcpServers: {
          claude_sqlite: { command: "npx", args: ["-y", "mcp-sqlite"] },
        },
      })
    );
    fs.writeFileSync(
      path.join(fakeHome, ".codex", "config.toml"),
      `[mcp_servers.codex_figma]\nurl = "https://mcp.figma.com/mcp"\n`
    );
    fs.writeFileSync(
      path.join(fakeHome, ".config", "opencode", "opencode.json"),
      JSON.stringify({ mcp: { oc_docs: { type: "local", command: ["node", "docs.js"] } } })
    );

    const mockAgy = path.join(tmp, "mock-agy.mjs");
    const mockClaude = path.join(tmp, "mock-claude.mjs");
    writeMockAcpScript(mockAgy, "agy");
    writeMockAcpScript(mockClaude, "claude");

    const openedVmUrls: string[] = [];
    const execCalls: Array<{ file: string; args: readonly string[] }> = [];

    const server = await createHubServer({
      port: 0,
      host: "127.0.0.1",
      dbPath: path.join(tmp, "hub.sqlite"),
      workspaceDir: path.join(tmp, "workspace"),
      authMode: "token",
      token: "v17-gw-bearer",
      acpCommand: process.execPath,
      acpArgs: [mockAgy],
      gatewayHomeDir: fakeHome,
      engineDetector: () => [
        { id: "agy", name: "AGY (Antigravity)", command: process.execPath, launchArgs: [mockAgy], installed: true, description: "AGY" },
        { id: "claude", name: "Claude Code", command: process.execPath, launchArgs: [mockClaude], installed: true, description: "Claude" },
        { id: "codex", name: "OpenAI Codex", command: "codex", installed: false, description: "Codex" },
        { id: "opencode", name: "OpenCode", command: "opencode", installed: false, description: "OpenCode" },
      ],
      gatewayExecFile: async (file, args) => {
        execCalls.push({ file, args });
        if (args[0] === "plugin" && args[1] === "list") {
          return {
            stdout: JSON.stringify([{ name: "gdrive-official", enabled: true, version: "2.0.0" }]),
            stderr: "",
          };
        }
        return { stdout: `Plugin ${args[2]} ${args[1]} OK`, stderr: "" };
      },
      vaultOpenUrl: async (_cdp, url) => {
        openedVmUrls.push(url);
      },
    });
    servers.push(server);

    const base = `http://127.0.0.1:${server.port}`;
    const headers = {
      Authorization: "Bearer v17-gw-bearer",
      "Content-Type": "application/json",
    };

    // 1. Unified discovery across AGY, Claude, Codex, OpenCode
    const ovRes = await fetch(`${base}/api/gateway/overview`, { headers });
    expect(ovRes.status).toBe(200);
    const ov = (await ovRes.json()) as {
      ok: boolean;
      engines: Array<{ engineId: string; plugins: Array<{ name: string }>; mcpServers: Array<{ name: string; transport: string }> }>;
    };
    expect(ov.ok).toBe(true);
    const agyInv = ov.engines.find((e) => e.engineId === "agy")!;
    const claudeInv = ov.engines.find((e) => e.engineId === "claude")!;
    const codexInv = ov.engines.find((e) => e.engineId === "codex")!;
    const opencodeInv = ov.engines.find((e) => e.engineId === "opencode")!;
    expect(agyInv.plugins.some((p) => p.name === "gdrive-official")).toBe(true);
    expect(agyInv.mcpServers.map((m) => m.name)).toEqual(["local_notes"]); // internal browser excluded
    expect(claudeInv.plugins.some((p) => p.name === "linear@anthropic")).toBe(true);
    expect(claudeInv.mcpServers.map((m) => m.name)).toEqual(["claude_sqlite"]);
    expect(codexInv.mcpServers.map((m) => m.name)).toEqual(["codex_figma"]);
    expect(opencodeInv.mcpServers.map((m) => m.name)).toEqual(["oc_docs"]);
    // Secrets from env must never leak into overview JSON
    expect(JSON.stringify(ov)).not.toContain("hidden_val");

    // 1b. MCP tool gateway_connectors_list scopes to activeEngine + otherInstalledEngines by default (omits uninstalled codex/opencode)
    const toolInvRes = await fetch(`${base}/internal/connectors/call`, {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ name: "gateway_connectors_list", arguments: {} }),
    });
    expect(toolInvRes.status).toBe(200);
    const toolInv = (await toolInvRes.json()) as {
      ok: boolean;
      activeEngine: { engineId: string; installed: boolean };
      otherInstalledEngines: Array<{ engineId: string }>;
      installableEngines?: unknown[];
    };
    expect(toolInv.activeEngine.engineId).toBe("agy");
    expect(toolInv.otherInstalledEngines.map((e) => e.engineId)).toEqual(["claude"]);
    expect(toolInv.installableEngines).toBeUndefined();

    // 2. Bridge Claude's stdio MCP to all other engines (e.g., AGY)
    const bridgeRes = await fetch(`${base}/api/gateway/bridge-mcp`, {
      method: "POST",
      headers,
      body: JSON.stringify({ engineId: "claude", mcpName: "claude_sqlite" }),
    });
    expect(bridgeRes.status).toBe(200);
    const bridgeJson = (await bridgeRes.json()) as {
      ok: boolean;
      bridged: { kind: string; record: { id: string; sourceEngine: string } };
      overview: { bridgedStdio: Array<{ id: string }> };
    };
    expect(bridgeJson.bridged.kind).toBe("stdio");
    expect(bridgeJson.bridged.record.sourceEngine).toBe("claude");
    expect(bridgeJson.overview.bridgedStdio.length).toBe(1);

    // 3. Plugin CLI execution + strict injection rejection
    const okPlug = await fetch(`${base}/api/gateway/plugins/action`, {
      method: "POST",
      headers,
      body: JSON.stringify({ engineId: "agy", action: "install", target: "notion@official" }),
    });
    expect(okPlug.status).toBe(200);
    expect(execCalls.some((c) => c.args.join(" ") === "plugin install notion@official")).toBe(true);

    const badPlug = await fetch(`${base}/api/gateway/plugins/action`, {
      method: "POST",
      headers,
      body: JSON.stringify({ engineId: "agy", action: "install", target: "bad; rm -rf /" }),
    });
    expect(badPlug.status).toBe(400);

    // 4. Hybrid Auth Relay: localhost redirect_uri automatically routes to VM browser!
    const relayRes = await fetch(`${base}/api/gateway/auth-relay`, {
      method: "POST",
      headers,
      body: JSON.stringify({
        service: "Linear CLI",
        url: "https://example.com/oauth/authorize?redirect_uri=http%3A%2F%2F127.0.0.1%3A54321%2Fcallback",
      }),
    });
    expect(relayRes.status).toBe(200);
    const relayJson = (await relayRes.json()) as { ok: boolean; mode: string; openedInVmBrowser: boolean; block: { openBrowser?: boolean } };
    expect(relayJson.mode).toBe("vm_browser");
    expect(relayJson.openedInVmBrowser).toBe(true);
    expect(relayJson.block.openBrowser).toBe(true);
    expect(openedVmUrls.length).toBe(1);

    // 5. Multi-ACP Delegation: active=agy delegates to installed claude worker
    const delRes = await fetch(`${base}/api/gateway/delegate`, {
      method: "POST",
      headers,
      body: JSON.stringify({ targetEngine: "claude", task: "Vérifie mon projet Linear cloud" }),
    });
    expect(delRes.status).toBe(200);
    const delJson = (await delRes.json()) as { ok: boolean; engineId: string; text: string; toolsUsed: Array<{ name: string }> };
    expect(delJson.ok).toBe(true);
    expect(delJson.engineId).toBe("claude");
    expect(delJson.text).toContain("[claude]");
    expect(delJson.text).toContain("depth=1");
    expect(delJson.toolsUsed.some((t) => t.name === "cloud_plugin_lookup")).toBe(true);

    // Self-delegation (agy -> agy) is blocked cleanly
    const selfRes = await fetch(`${base}/api/gateway/delegate`, {
      method: "POST",
      headers,
      body: JSON.stringify({ targetEngine: "agy", task: "loop" }),
    });
    expect(selfRes.status).toBe(400);

    // Uninstalled engine (codex) returns clear 400
    const uninstRes = await fetch(`${base}/api/gateway/delegate`, {
      method: "POST",
      headers,
      body: JSON.stringify({ targetEngine: "codex", task: "code review" }),
    });
    expect(uninstRes.status).toBe(400);
  });
});
