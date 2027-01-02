import fs from "node:fs";
import http from "node:http";
import { createRequire } from "node:module";
import os from "node:os";
import path from "node:path";
import { afterAll, beforeAll, describe, expect, it } from "vitest";
import { WebSocket } from "ws";
import { HubDatabase } from "../src/db.js";
import { createHubServer, type HubServerHandle } from "../src/index.js";

const { DatabaseSync } = createRequire(import.meta.url)("node:sqlite") as typeof import("node:sqlite");

function createMockAcpScript(filePath: string, engineTag: string): void {
  fs.writeFileSync(
    filePath,
    `
import readline from "node:readline";
let seq = 0;
const loaded = new Set();
const rl = readline.createInterface({ input: process.stdin });
rl.on("line", (line) => {
  if (!line.trim()) return;
  const msg = JSON.parse(line);
  if (msg.method === "initialize") {
    process.stdout.write(JSON.stringify({ jsonrpc: "2.0", id: msg.id, result: { protocolVersion: 1 } }) + "\\n");
  } else if (msg.method === "session/new") {
    seq += 1;
    const sid = "${engineTag}-sess-" + seq;
    loaded.add(sid);
    process.stdout.write(JSON.stringify({ jsonrpc: "2.0", id: msg.id, result: { sessionId: sid } }) + "\\n");
  } else if (msg.method === "session/load") {
    const sid = msg.params?.sessionId;
    if (typeof sid === "string" && sid.startsWith("${engineTag}-")) {
      loaded.add(sid);
      process.stdout.write(JSON.stringify({ jsonrpc: "2.0", id: msg.id, result: {} }) + "\\n");
    } else {
      process.stdout.write(JSON.stringify({ jsonrpc: "2.0", id: msg.id, error: { code: -32000, message: "unknown session" } }) + "\\n");
    }
  } else if (msg.method === "session/prompt") {
    const sid = msg.params?.sessionId || "none";
    const text = msg.params?.prompt?.[0]?.text || "";
    let reply = "Engine=${engineTag} Session=" + sid + " Echo=" + text.slice(-40);
    if (text.includes("FORCE_NOTHING_NEW")) {
      reply = "[NOTHING_NEW]";
    } else if (text.includes("FORCE_URGENT_ALERT")) {
      reply = "Alerte urgente : facture impayée reçue.";
    } else if (text.includes("REMINDER_PING")) {
      reply = "Rappel exécuté : appelle le dentiste.";
    }
    process.stdout.write(JSON.stringify({
      jsonrpc: "2.0",
      method: "session/update",
      params: {
        sessionId: sid,
        update: {
          sessionUpdate: "agent_message_chunk",
          content: { type: "text", text: reply }
        }
      }
    }) + "\\n");
    process.stdout.write(JSON.stringify({ jsonrpc: "2.0", id: msg.id, result: { stopReason: "end_turn" } }) + "\\n");
  }
});
`,
    "utf8"
  );
}

describe("Ruzu v1.3 ISO-parity suite (Watchers, Multi-Thread, Remote MCP, Artifacts, Engines)", () => {
  let tmpDir: string;
  let workspaceDir: string;
  let outsideDir: string;
  let mockAgyScript: string;
  let mockClaudeScript: string;
  let hub: HubServerHandle;
  let mockMcpServer: http.Server;
  let mockMcpPort: number;
  let mockMcpToolsList: Array<{ name: string; description: string; inputSchema: Record<string, unknown> }>;
  let mockMcpCalls: Array<{ auth: string | undefined; toolName: string; args: unknown }>;
  const AUTH = { Authorization: "Bearer iso-test-secret" };

  beforeAll(async () => {
    tmpDir = fs.mkdtempSync(path.join(os.tmpdir(), "ruzu-iso-test-"));
    workspaceDir = path.join(tmpDir, "workspace");
    outsideDir = path.join(tmpDir, "outside");
    fs.mkdirSync(workspaceDir, { recursive: true });
    fs.mkdirSync(outsideDir, { recursive: true });

    mockAgyScript = path.join(tmpDir, "mock-agy.mjs");
    mockClaudeScript = path.join(tmpDir, "mock-claude.mjs");
    createMockAcpScript(mockAgyScript, "agy");
    createMockAcpScript(mockClaudeScript, "claude");

    // Local mock Streamable HTTP MCP server (used ONLY with injected test assertUrl for non-SSRF hub)
    mockMcpToolsList = [
      {
        name: "search_pages",
        description: "Search Notion pages",
        inputSchema: { type: "object", properties: { query: { type: "string" } } },
      },
      {
        name: "create_page",
        description: "Create a Notion page",
        inputSchema: { type: "object", properties: { title: { type: "string" } } },
      },
    ];
    mockMcpCalls = [];

    mockMcpServer = http.createServer(async (req, res) => {
      const chunks: Buffer[] = [];
      for await (const chunk of req) chunks.push(chunk as Buffer);
      const raw = Buffer.concat(chunks).toString("utf8");
      const msg = JSON.parse(raw || "{}") as {
        id?: number;
        method?: string;
        params?: { name?: string; arguments?: unknown };
      };
      if (msg.method === "initialize") {
        res.writeHead(200, {
          "Content-Type": "application/json",
          "Mcp-Session-Id": "mock-mcp-sess-42",
        });
        res.end(
          JSON.stringify({
            jsonrpc: "2.0",
            id: msg.id,
            result: { protocolVersion: "2025-03-26", capabilities: { tools: {} } },
          })
        );
        return;
      }
      if (msg.method === "notifications/initialized") {
        res.writeHead(202);
        res.end();
        return;
      }
      if (msg.method === "tools/list") {
        // Test SSE Streamable HTTP parsing!
        res.writeHead(200, { "Content-Type": "text/event-stream" });
        const payload = JSON.stringify({
          jsonrpc: "2.0",
          id: msg.id,
          result: { tools: mockMcpToolsList },
        });
        res.end(`event: message\ndata: ${payload}\n\n`);
        return;
      }
      if (msg.method === "tools/call") {
        mockMcpCalls.push({
          auth: req.headers.authorization,
          toolName: msg.params?.name || "",
          args: msg.params?.arguments,
        });
        res.writeHead(200, { "Content-Type": "application/json" });
        res.end(
          JSON.stringify({
            jsonrpc: "2.0",
            id: msg.id,
            result: { content: [{ type: "text", text: `Executed ${msg.params?.name}` }] },
          })
        );
        return;
      }
      res.writeHead(404);
      res.end();
    });

    await new Promise<void>((resolve) => {
      mockMcpServer.listen(0, "127.0.0.1", () => resolve());
    });
    const mcpAddr = mockMcpServer.address();
    mockMcpPort = typeof mcpAddr === "object" && mcpAddr ? mcpAddr.port : 0;

    hub = await createHubServer({
      port: 0,
      host: "127.0.0.1",
      dbPath: path.join(tmpDir, "iso.sqlite"),
      workspaceDir,
      acpCommand: process.execPath,
      acpArgs: [mockAgyScript],
      authMode: "token",
      token: "iso-test-secret",
      routineOnceTickMs: 60,
      vaultApprovalTtlMs: 10_000,
      engineDetector: () => [
        {
          id: "agy",
          name: "AGY (Antigravity)",
          command: process.execPath,
          installed: true,
          description: "Default engine",
          launchArgs: [mockAgyScript],
        },
        {
          id: "claude",
          name: "Claude Code",
          command: process.execPath,
          installed: true,
          description: "Mock Claude ACP",
          launchArgs: [mockClaudeScript],
        },
        {
          id: "codex",
          name: "OpenAI Codex",
          command: "codex",
          installed: false,
          description: "Not installed",
        },
        {
          id: "opencode",
          name: "OpenCode",
          command: "opencode",
          installed: false,
          description: "Not installed",
        },
      ],
    });
  });

  afterAll(async () => {
    await hub?.close();
    await new Promise<void>((resolve) => mockMcpServer.close(() => resolve()));
    await new Promise((r) => setTimeout(r, 80));
    fs.rmSync(tmpDir, { recursive: true, force: true, maxRetries: 15, retryDelay: 80 });
  });

  it("safely migrates legacy SQLite routines & messages tables via ALTER TABLE", () => {
    const legacyPath = path.join(tmpDir, "legacy.sqlite");
    const raw = new DatabaseSync(legacyPath);
    raw.exec(`
      CREATE TABLE routines (
        id TEXT PRIMARY KEY,
        name TEXT NOT NULL,
        cron TEXT NOT NULL,
        prompt TEXT NOT NULL,
        enabled INTEGER NOT NULL DEFAULT 1,
        last_run_at INTEGER,
        last_status TEXT,
        created_at INTEGER NOT NULL
      );
      INSERT INTO routines (id, name, cron, prompt, enabled, created_at)
      VALUES ('r-old', 'Ancienne routine', '0 8 * * *', 'Bonjour', 1, 1700000000000);
      CREATE TABLE messages (
        id INTEGER PRIMARY KEY AUTOINCREMENT,
        thread_id TEXT NOT NULL,
        role TEXT NOT NULL,
        text TEXT NOT NULL,
        images_json TEXT,
        tool_events_json TEXT,
        browser_url TEXT,
        takeover_requested INTEGER NOT NULL DEFAULT 0,
        created_at INTEGER NOT NULL
      );
    `);
    raw.close();

    const migrated = new HubDatabase(legacyPath);
    const oldRoutine = migrated.getRoutine("r-old");
    expect(oldRoutine).not.toBeNull();
    expect(oldRoutine?.kind).toBe("recurring");
    expect(oldRoutine?.run_at).toBeNull();
    expect(oldRoutine?.notify_only_if_relevant).toBe(false);
    expect(oldRoutine?.state_json).toBe("{}");
    expect(oldRoutine?.thread_id).toBe("main");
    expect(migrated.listThreads().some((t) => t.id === "main" && t.title === "Fil principal")).toBe(true);
    migrated.close();
  });

  it("Block 1: supports proactive presets, silent [NOTHING_NEW] watchers, watermark state, and one-shot reminders", async () => {
    const base = `http://127.0.0.1:${hub.port}`;

    // 1. 4 ready-to-enable presets
    const presetsRes = await fetch(`${base}/api/routines/presets`, { headers: AUTH });
    expect(presetsRes.status).toBe(200);
    const presetsJson = (await presetsRes.json()) as {
      presets: Array<{
        id: string;
        name: string;
        kind: string;
        cron: string;
        notifyOnlyIfRelevant: boolean;
        icon: string;
      }>;
    };
    expect(presetsJson.presets.map((p) => p.id)).toEqual([
      "proactive_inbox",
      "calendar_heads_up",
      "morning_brief",
      "web_watcher",
    ]);
    expect(presetsJson.presets[0].notifyOnlyIfRelevant).toBe(true);
    expect(presetsJson.presets[0].kind).toBe("watcher");
    expect(presetsJson.presets[2].kind).toBe("recurring");
    expect(presetsJson.presets[2].notifyOnlyIfRelevant).toBe(false);

    // 2. Create silent watcher via MCP tool + test state read/write
    const createdWatcher = (await (
      await fetch(`${base}/internal/connectors/call`, {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({
          name: "watcher_create",
          arguments: {
            name: "Veille silencieuse test",
            cron: "*/15 * * * *",
            prompt: "FORCE_NOTHING_NEW",
          },
        }),
      })
    ).json()) as { ok: boolean; routine: { id: string; kind: string; notify_only_if_relevant: boolean } };
    expect(createdWatcher.ok).toBe(true);
    expect(createdWatcher.routine.kind).toBe("watcher");
    expect(createdWatcher.routine.notify_only_if_relevant).toBe(true);

    const wId = createdWatcher.routine.id;
    const saveState = (await (
      await fetch(`${base}/internal/connectors/call`, {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({
          name: "watcher_save_state",
          arguments: { routineId: wId, state: { lastUid: 99, seenIds: ["m1", "m2"] } },
        }),
      })
    ).json()) as { ok: boolean };
    expect(saveState.ok).toBe(true);

    const getState = (await (
      await fetch(`${base}/internal/connectors/call`, {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({
          name: "watcher_get_state",
          arguments: { routineId: wId },
        }),
      })
    ).json()) as { ok: boolean; state: { lastUid: number; seenIds: string[] } };
    expect(getState.ok).toBe(true);
    expect(getState.state).toEqual({ lastUid: 99, seenIds: ["m1", "m2"] });

    // Run watcher when response is [NOTHING_NEW] -> NO chat message posted, last_status === "silent"
    const beforeCount = hub.db.listMessages("main").length;
    const silentRunRes = await fetch(`${base}/api/routines/${wId}/run`, {
      method: "POST",
      headers: AUTH,
    });
    expect(silentRunRes.status).toBe(200);
    const silentRun = (await silentRunRes.json()) as {
      ok: boolean;
      silent: boolean;
      message: unknown;
      routine: { last_status: string; last_run_at: number };
    };
    expect(silentRun.ok).toBe(true);
    expect(silentRun.silent).toBe(true);
    expect(silentRun.message).toBeNull();
    expect(silentRun.routine.last_status).toBe("silent");
    expect(silentRun.routine.last_run_at).toBeGreaterThan(0);
    expect(hub.db.listMessages("main").length).toBe(beforeCount);

    // Update watcher prompt to trigger real alert -> message IS posted & last_status === "ok"
    const patchRes = await fetch(`${base}/api/routines/${wId}`, {
      method: "PATCH",
      headers: { ...AUTH, "Content-Type": "application/json" },
      body: JSON.stringify({ prompt: "FORCE_URGENT_ALERT" }),
    });
    expect(patchRes.status).toBe(200);

    const alertRunRes = await fetch(`${base}/api/routines/${wId}/run`, {
      method: "POST",
      headers: AUTH,
    });
    expect(alertRunRes.status).toBe(200);
    const alertRun = (await alertRunRes.json()) as {
      ok: boolean;
      silent: boolean;
      message: { text: string; role: string };
      routine: { last_status: string };
    };
    expect(alertRun.silent).toBe(false);
    expect(alertRun.message.role).toBe("routine");
    expect(alertRun.message.text).toContain("Alerte urgente");
    expect(alertRun.routine.last_status).toBe("ok");
    expect(hub.db.listMessages("main").length).toBe(beforeCount + 1);

    // 3. One-shot reminder via MCP tool `reminder_create` -> auto-fires via ticker & auto-disables (enabled = false)
    const pastIso = new Date(Date.now() - 500).toISOString();
    const reminderCreate = (await (
      await fetch(`${base}/internal/connectors/call`, {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({
          name: "reminder_create",
          arguments: {
            name: "Dentiste",
            runAtIso: pastIso,
            prompt: "REMINDER_PING",
          },
        }),
      })
    ).json()) as { ok: boolean; routine: { id: string; kind: string; enabled: boolean } };
    expect(reminderCreate.ok).toBe(true);
    expect(reminderCreate.routine.kind).toBe("once");

    // Wait for ticker to auto-fire and disable the one-shot reminder
    let firedRoutine = hub.db.getRoutine(reminderCreate.routine.id);
    for (let i = 0; i < 40; i++) {
      firedRoutine = hub.db.getRoutine(reminderCreate.routine.id);
      if (firedRoutine && !firedRoutine.enabled && firedRoutine.last_status === "ok") break;
      await new Promise((r) => setTimeout(r, 50));
    }
    expect(firedRoutine?.enabled).toBe(false);
    expect(firedRoutine?.last_status).toBe("ok");
    expect(hub.db.listMessages("main").some((m) => m.text.includes("Rappel exécuté"))).toBe(true);

    // 4. REST POST /api/routines supports kind='once', run_at, notify_only_if_relevant, thread_id & rejects missing run_at
    const badOnce = await fetch(`${base}/api/routines`, {
      method: "POST",
      headers: { ...AUTH, "Content-Type": "application/json" },
      body: JSON.stringify({ name: "Bad Once", kind: "once", prompt: "Ping" }),
    });
    expect(badOnce.status).toBe(400);

    const futureRunAt = Date.now() + 3_600_000;
    const goodOnce = await fetch(`${base}/api/routines`, {
      method: "POST",
      headers: { ...AUTH, "Content-Type": "application/json" },
      body: JSON.stringify({
        name: "Rappel REST",
        kind: "once",
        run_at: futureRunAt,
        notify_only_if_relevant: false,
        thread_id: "main",
        prompt: "Appeler Jean",
      }),
    });
    expect(goodOnce.status).toBe(201);
    const goodOnceJson = (await goodOnce.json()) as {
      routine: { kind: string; run_at: number; notify_only_if_relevant: boolean; thread_id: string };
    };
    expect(goodOnceJson.routine.kind).toBe("once");
    expect(goodOnceJson.routine.run_at).toBe(futureRunAt);
    expect(goodOnceJson.routine.notify_only_if_relevant).toBe(false);
    expect(goodOnceJson.routine.thread_id).toBe("main");
  });

  it("Block 2: manages multi-threads & autonomous goals with isolated ACP sessions and WS threadId", async () => {
    const base = `http://127.0.0.1:${hub.port}`;

    const ws = new WebSocket(`ws://127.0.0.1:${hub.port}/ws?token=iso-test-secret`);
    const wsEvents: Array<Record<string, unknown>> = [];
    await new Promise<void>((resolve) => {
      ws.on("open", () => resolve());
      ws.on("message", (buf) => wsEvents.push(JSON.parse(buf.toString("utf8"))));
    });

    // Seeded main thread exists
    const initialThreads = (await (await fetch(`${base}/api/threads`, { headers: AUTH })).json()) as {
      threads: Array<{ id: string; title: string }>;
    };
    expect(initialThreads.threads.some((t) => t.id === "main" && t.title === "Fil principal")).toBe(true);

    // Create autonomous goal thread
    const createRes = await fetch(`${base}/api/threads`, {
      method: "POST",
      headers: { ...AUTH, "Content-Type": "application/json" },
      body: JSON.stringify({
        title: "Veille voyage Japon",
        kind: "goal",
        goalSummary: "Trouver un vol direct Paris-Tokyo sous 800€",
      }),
    });
    expect(createRes.status).toBe(201);
    const created = (await createRes.json()) as {
      ok: boolean;
      thread: {
        id: string;
        title: string;
        kind: string;
        status: string;
        goalSummary: string;
        pinned: boolean;
        messageCount: number;
      };
      threads: unknown[];
    };
    expect(created.ok).toBe(true);
    expect(created.thread.kind).toBe("goal");
    expect(created.thread.status).toBe("active");
    expect(created.thread.goalSummary).toContain("Paris-Tokyo");
    const goalId = created.thread.id;

    // Send a message in main and a message in goal thread -> separate ACP sessions & isolated histories
    const mainMsgRes = await fetch(`${base}/api/messages`, {
      method: "POST",
      headers: { ...AUTH, "Content-Type": "application/json" },
      body: JSON.stringify({ text: "Salut fil principal", threadId: "main" }),
    });
    expect(mainMsgRes.status).toBe(200);
    const mainMsg = (await mainMsgRes.json()) as { assistantMessage: { text: string; thread_id: string } };
    expect(mainMsg.assistantMessage.thread_id).toBe("main");

    const goalMsgRes = await fetch(`${base}/api/messages`, {
      method: "POST",
      headers: { ...AUTH, "Content-Type": "application/json" },
      body: JSON.stringify({ text: "Commence la recherche de vols", threadId: goalId }),
    });
    expect(goalMsgRes.status).toBe(200);
    const goalMsg = (await goalMsgRes.json()) as { assistantMessage: { text: string; thread_id: string } };
    expect(goalMsg.assistantMessage.thread_id).toBe(goalId);

    // ACP session IDs in DB must differ per thread
    const mainSessId = hub.db.getAcpSessionId("main");
    const goalSessId = hub.db.getAcpSessionId(goalId);
    expect(mainSessId).toBeTruthy();
    expect(goalSessId).toBeTruthy();
    expect(goalSessId).not.toBe(mainSessId);

    // WS events include threadId
    expect(wsEvents.some((e) => e.type === "threads:updated")).toBe(true);
    expect(wsEvents.some((e) => e.type === "chat:done" && e.threadId === goalId)).toBe(true);

    // Messages are strictly isolated by threadId
    const goalMsgs = (await (await fetch(`${base}/api/messages?threadId=${goalId}`, { headers: AUTH })).json()) as {
      messages: Array<{ thread_id: string }>;
    };
    expect(goalMsgs.messages.length).toBe(2);
    expect(goalMsgs.messages.every((m) => m.thread_id === goalId)).toBe(true);

    // Patch thread metadata
    const patchRes = await fetch(`${base}/api/threads/${goalId}`, {
      method: "PATCH",
      headers: { ...AUTH, "Content-Type": "application/json" },
      body: JSON.stringify({ status: "paused", pinned: true }),
    });
    expect(patchRes.status).toBe(200);
    const patched = (await patchRes.json()) as { thread: { status: string; pinned: boolean } };
    expect(patched.thread.status).toBe("paused");
    expect(patched.thread.pinned).toBe(true);

    // DELETE /api/threads/main must NEVER delete main, only reset it
    const delMain = await fetch(`${base}/api/threads/main`, { method: "DELETE", headers: AUTH });
    expect(delMain.status).toBe(200);
    expect(hub.db.getThread("main")).not.toBeNull();
    expect(hub.db.listMessages("main").length).toBe(0);

    // DELETE non-main thread deletes it completely
    const delGoal = await fetch(`${base}/api/threads/${goalId}`, { method: "DELETE", headers: AUTH });
    expect(delGoal.status).toBe(200);
    expect(hub.db.getThread(goalId)).toBeNull();
    expect(hub.db.listMessages(goalId).length).toBe(0);

    ws.close();
  });

  it("Block 3: enforces SSRF on Remote MCP and protects mutating tools with Sentinel + 30-min task scope", async () => {
    const base = `http://127.0.0.1:${hub.port}`;

    // 1. Presets exposed in GET /api/connectors
    const listRes = await fetch(`${base}/api/connectors`, { headers: AUTH });
    expect(listRes.status).toBe(200);
    const listJson = (await listRes.json()) as {
      remoteMcpPresets: Array<{ id: string; name: string; defaultUrl: string }>;
    };
    expect(listJson.remoteMcpPresets.map((p) => p.id)).toEqual(
      expect.arrayContaining([
        "notion",
        "github",
        "linear",
        "slack",
        "zapier",
        "custom",
      ])
    );

    // 2. Default hub strictly blocks loopback, metadata, private IP, and file:// URLs (EVEN with skipVerify: true!)
    for (const badUrl of [
      `http://127.0.0.1:${mockMcpPort}/mcp`,
      "http://localhost:8787/api/health",
      "http://169.254.169.254/latest/meta-data/",
      "http://10.0.0.5/mcp",
      "file:///etc/passwd",
    ]) {
      const blockedRes = await fetch(`${base}/api/connectors/remote-mcp`, {
        method: "POST",
        headers: { ...AUTH, "Content-Type": "application/json" },
        body: JSON.stringify({ name: "Evil", url: badUrl, skipVerify: true }),
      });
      expect(blockedRes.status).toBe(400);
    }

    // 3. Dedicated test hub with explicit allow-local assertUrl to test full Streamable HTTP MCP + Sentinel 30-min grant
    const mcpHub = await createHubServer({
      port: 0,
      host: "127.0.0.1",
      dbPath: path.join(tmpDir, "mcp-local.sqlite"),
      workspaceDir,
      acpCommand: process.execPath,
      acpArgs: [mockAgyScript],
      authMode: "token",
      token: "iso-test-secret",
      vaultApprovalTtlMs: 10_000,
      remoteMcpOptions: {
        assertUrl: async (raw) => new URL(raw),
      },
    });

    try {
      const mcpBase = `http://127.0.0.1:${mcpHub.port}`;
      const addRes = await fetch(`${mcpBase}/api/connectors/remote-mcp`, {
        method: "POST",
        headers: { ...AUTH, "Content-Type": "application/json" },
        body: JSON.stringify({
          name: "Notion Pro",
          url: `http://127.0.0.1:${mockMcpPort}/mcp`,
          authToken: "ntn_super_secret_token_999",
          autonomy: "ask_before_write",
        }),
      });
      expect(addRes.status).toBe(200);
      const addRaw = await addRes.text();
      // Encrypted token must NEVER leak in API responses
      expect(addRaw).not.toContain("ntn_super_secret_token_999");

      const addJson = JSON.parse(addRaw) as {
        ok: boolean;
        connector: { id: string; kind: string; remoteUrl: string; capabilities: string[]; toolsCount: number };
      };
      expect(addJson.ok).toBe(true);
      expect(addJson.connector.kind).toBe("remote_mcp");
      expect(addJson.connector.id).toBe("mcp_notion-pro");
      expect(addJson.connector.capabilities).toEqual(["search_pages", "create_page"]);
      expect(addJson.connector.toolsCount).toBe(2);

      // Tools appear prefixed in /internal/connectors/tools
      const toolsData = (await (await fetch(`${mcpBase}/internal/connectors/tools`)).json()) as {
        tools: Array<{ name: string }>;
      };
      const toolNames = toolsData.tools.map((t) => t.name);
      expect(toolNames).toContain("mcp_notion-pro__search_pages");
      expect(toolNames).toContain("mcp_notion-pro__create_page");

      // Refresh discovers newly added tool
      mockMcpToolsList.push({
        name: "delete_page",
        description: "Delete a page",
        inputSchema: { type: "object", properties: { id: { type: "string" } } },
      });
      const refreshRes = await fetch(`${mcpBase}/api/connectors/remote-mcp/${addJson.connector.id}/refresh`, {
        method: "POST",
        headers: AUTH,
      });
      expect(refreshRes.status).toBe(200);
      const refreshJson = (await refreshRes.json()) as { connector: { capabilities: string[] } };
      expect(refreshJson.connector.capabilities).toContain("delete_page");

      // Read-only tool (`search_pages`) runs directly without Sentinel prompt and sends Bearer token
      const readCall = (await (
        await fetch(`${mcpBase}/internal/connectors/call`, {
          method: "POST",
          headers: { "Content-Type": "application/json" },
          body: JSON.stringify({
            name: "mcp_notion-pro__search_pages",
            arguments: { query: "Roadmap" },
          }),
        })
      ).json()) as { ok: boolean };
      expect(readCall.ok).toBe(true);
      expect(mockMcpCalls.at(-1)?.auth).toBe("Bearer ntn_super_secret_token_999");

      // Mutating tool (`create_page`) pauses on Sentinel -> choose `approve_session` (30 min)!
      const mutCall1Promise = fetch(`${mcpBase}/internal/connectors/call`, {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({
          name: "mcp_notion-pro__create_page",
          arguments: { title: "Notes Q1" },
        }),
      }).then((r) => r.json() as Promise<{ ok: boolean }>);

      let pendingApproval: { id: string; choices?: Array<{ id: string }> } | undefined;
      for (let i = 0; i < 20; i++) {
        const list = (await (await fetch(`${mcpBase}/api/vault/approvals`, { headers: AUTH })).json()) as {
          approvals: Array<{ id: string; choices?: Array<{ id: string }> }>;
        };
        if (list.approvals.length > 0) {
          pendingApproval = list.approvals[0];
          break;
        }
        await new Promise((r) => setTimeout(r, 30));
      }
      expect(pendingApproval).toBeDefined();
      expect(pendingApproval?.choices?.map((c) => c.id)).toEqual(["approve", "approve_session"]);

      const chooseRes = await fetch(`${mcpBase}/api/vault/approvals/${pendingApproval!.id}/choose`, {
        method: "POST",
        headers: { ...AUTH, "Content-Type": "application/json" },
        body: JSON.stringify({ choiceId: "approve_session" }),
      });
      expect(chooseRes.status).toBe(200);
      expect((await mutCall1Promise).ok).toBe(true);

      // Second mutating call on the SAME connector executes IMMEDIATELY within the 30-min window without Sentinel popup!
      const mutCall2 = (await (
        await fetch(`${mcpBase}/internal/connectors/call`, {
          method: "POST",
          headers: { "Content-Type": "application/json" },
          body: JSON.stringify({
            name: "mcp_notion-pro__delete_page",
            arguments: { id: "page-123" },
          }),
        })
      ).json()) as { ok: boolean };
      expect(mutCall2.ok).toBe(true);

      // Switching connector to readonly invalidates the 30-min grant and immediately blocks mutating tools!
      await fetch(`${mcpBase}/api/connectors/${addJson.connector.id}`, {
        method: "PATCH",
        headers: { ...AUTH, "Content-Type": "application/json" },
        body: JSON.stringify({ autonomy: "readonly" }),
      });
      const blockedMut = (await (
        await fetch(`${mcpBase}/internal/connectors/call`, {
          method: "POST",
          headers: { "Content-Type": "application/json" },
          body: JSON.stringify({
            name: "mcp_notion-pro__create_page",
            arguments: { title: "Should fail" },
          }),
        })
      ).json()) as { ok: boolean; blocked?: boolean };
      expect(blockedMut.ok).toBe(false);
      expect(blockedMut.blocked).toBe(true);

      // Audit log captured read + mutating + blocked calls
      const actJson = (await (await fetch(`${mcpBase}/api/activity?limit=20`, { headers: AUTH })).json()) as {
        items: Array<{ toolName: string; category: string; status: string }>;
      };
      expect(actJson.items.some((i) => i.toolName === "mcp_notion-pro__search_pages")).toBe(true);
      expect(actJson.items.some((i) => i.toolName === "mcp_notion-pro__create_page" && i.category === "sentinel" && i.status === "approved")).toBe(
        true
      );
      expect(actJson.items.some((i) => i.toolName === "mcp_notion-pro__delete_page" && i.category === "sentinel")).toBe(
        true
      );
      expect(actJson.items.some((i) => i.toolName === "mcp_notion-pro__create_page" && i.status === "blocked")).toBe(
        true
      );
    } finally {
      await mcpHub.close();
    }
  });

  it("Block 4: publishes workspace artifacts with strict path-traversal & symlink containment and authenticated download", async () => {
    const base = `http://127.0.0.1:${hub.port}`;

    // Create a secret file outside workspace and a valid file inside workspace
    const secretFile = path.join(outsideDir, "secret.txt");
    fs.writeFileSync(secretFile, "TOP_SECRET_OUTSIDE", "utf8");

    const reportsDir = path.join(workspaceDir, "reports");
    fs.mkdirSync(reportsDir, { recursive: true });
    const validFile = path.join(reportsDir, "synthese-mails.md");
    fs.writeFileSync(validFile, "# Synthèse\n\nTout va bien !", "utf8");

    // 1. Path traversal (`..`) MUST be rejected
    const travRes = await fetch(`${base}/internal/connectors/call`, {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({
        name: "artifact_publish",
        arguments: { filePath: "../outside/secret.txt" },
      }),
    });
    expect(travRes.status).toBe(400);

    // 2. Absolute path outside workspace MUST be rejected
    const absRes = await fetch(`${base}/internal/connectors/call`, {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({
        name: "artifact_publish",
        arguments: { filePath: secretFile },
      }),
    });
    expect(absRes.status).toBe(400);

    // 3. Symlink inside workspace escaping outside MUST be rejected (best-effort if OS permits symlinks)
    const linkPath = path.join(workspaceDir, "escape-link.txt");
    let symlinkCreated = false;
    try {
      fs.symlinkSync(secretFile, linkPath);
      symlinkCreated = true;
    } catch {
      // Windows without Developer Mode may disallow file symlinks
    }
    if (symlinkCreated) {
      const symRes = await fetch(`${base}/internal/connectors/call`, {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({
          name: "artifact_publish",
          arguments: { filePath: "escape-link.txt" },
        }),
      });
      expect(symRes.status).toBe(400);
    }

    // 4. Valid workspace file publishes cleanly
    const pubRes = await fetch(`${base}/internal/connectors/call`, {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({
        name: "artifact_publish",
        arguments: {
          filePath: "reports/synthese-mails.md",
          title: "Synthèse des emails",
          threadId: "main",
        },
      }),
    });
    expect(pubRes.status).toBe(200);
    const pubJson = (await pubRes.json()) as {
      ok: boolean;
      artifact: {
        id: string;
        threadId: string;
        title: string;
        filename: string;
        mimeType: string;
        sizeBytes: number;
        downloadUrl: string;
      };
    };
    expect(pubJson.ok).toBe(true);
    expect(pubJson.artifact.filename).toBe("synthese-mails.md");
    expect(pubJson.artifact.mimeType).toContain("text/markdown");
    expect(pubJson.artifact.downloadUrl).toBe(`/api/artifacts/${pubJson.artifact.id}/download`);

    // 5. GET /api/artifacts lists it
    const listArt = (await (await fetch(`${base}/api/artifacts?threadId=main`, { headers: AUTH })).json()) as {
      artifacts: Array<{ id: string }>;
    };
    expect(listArt.artifacts.some((a) => a.id === pubJson.artifact.id)).toBe(true);

    // 6. Download MUST require authentication (401 without Bearer)
    const unauthDl = await fetch(`${base}${pubJson.artifact.downloadUrl}`);
    expect(unauthDl.status).toBe(401);

    // 7. Authenticated download streams file with safe attachment Content-Disposition
    const authDl = await fetch(`${base}${pubJson.artifact.downloadUrl}`, { headers: AUTH });
    expect(authDl.status).toBe(200);
    expect(authDl.headers.get("content-disposition")).toContain("attachment;");
    expect(authDl.headers.get("content-disposition")).toContain("synthese-mails.md");
    expect(authDl.headers.get("x-content-type-options")).toBe("nosniff");
    expect(await authDl.text()).toContain("# Synthèse");

    // 8. Delete artifact
    const delArt = await fetch(`${base}/api/artifacts/${pubJson.artifact.id}`, {
      method: "DELETE",
      headers: AUTH,
    });
    expect(delArt.status).toBe(200);
    const delJson = (await delArt.json()) as { ok: boolean; artifacts: Array<{ id: string }> };
    expect(delJson.ok).toBe(true);
    expect(delJson.artifacts.some((a) => a.id === pubJson.artifact.id)).toBe(false);
  });

  it("Block 5: lists ACP engines, rejects uninstalled/unknown engines, and cleanly switches active engine", async () => {
    const base = `http://127.0.0.1:${hub.port}`;

    const listRes = await fetch(`${base}/api/engines`, { headers: AUTH });
    expect(listRes.status).toBe(200);
    const listJson = (await listRes.json()) as {
      active: string;
      engines: Array<{ id: string; name: string; command: string; installed: boolean; description: string }>;
    };
    expect(listJson.active).toBe("agy");
    expect(listJson.engines.map((e) => e.id)).toEqual(["agy", "claude", "codex", "opencode"]);

    // Reject unknown engine
    const badRes = await fetch(`${base}/api/engines/active`, {
      method: "PATCH",
      headers: { ...AUTH, "Content-Type": "application/json" },
      body: JSON.stringify({ id: "does-not-exist" }),
    });
    expect(badRes.status).toBe(400);

    // Reject uninstalled engine
    const uninstalledRes = await fetch(`${base}/api/engines/active`, {
      method: "PATCH",
      headers: { ...AUTH, "Content-Type": "application/json" },
      body: JSON.stringify({ id: "codex" }),
    });
    expect(uninstalledRes.status).toBe(400);

    // Guard: unauthenticated installed `claude` engine returns 409 AUTH_REQUIRED without mutating active engine
    const unauthSwitchRes = await fetch(`${base}/api/engines/active`, {
      method: "PATCH",
      headers: { ...AUTH, "Content-Type": "application/json" },
      body: JSON.stringify({ id: "claude" }),
    });
    expect(unauthSwitchRes.status).toBe(409);
    expect(hub.db.getMeta("active_acp_engine")).toBeNull();

    // Configure credentials for `claude` and switch -> persists in kv_meta and restarts ACP!
    const credRes = await fetch(`${base}/api/engines/claude/credentials`, {
      method: "POST",
      headers: { ...AUTH, "Content-Type": "application/json" },
      body: JSON.stringify({ apiKey: "sk-ant-iso-test-12345678" }),
    });
    expect(credRes.status).toBe(200);

    const switchRes = await fetch(`${base}/api/engines/active`, {
      method: "PATCH",
      headers: { ...AUTH, "Content-Type": "application/json" },
      body: JSON.stringify({ id: "claude" }),
    });
    expect(switchRes.status).toBe(200);
    const switchJson = (await switchRes.json()) as { ok: boolean; active: string };
    expect(switchJson.ok).toBe(true);
    expect(switchJson.active).toBe("claude");
    expect(hub.db.getMeta("active_acp_engine")).toBe("claude");

    // Verify next prompt actually executes on the `claude` ACP process!
    const promptRes = await fetch(`${base}/api/messages`, {
      method: "POST",
      headers: { ...AUTH, "Content-Type": "application/json" },
      body: JSON.stringify({ text: "Test nouveau moteur" }),
    });
    expect(promptRes.status).toBe(200);
    const promptJson = (await promptRes.json()) as { assistantMessage: { text: string } };
    expect(promptJson.assistantMessage.text).toContain("Engine=claude");
  });
});
