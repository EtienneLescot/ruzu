import fs from "node:fs";
import { createRequire } from "node:module";
import os from "node:os";
import path from "node:path";
import { afterAll, beforeAll, describe, expect, it } from "vitest";
import { WebSocket } from "ws";
import { HubDatabase, buildSafeFtsQuery } from "../src/db.js";
import { createHubServer, escapeCsvCell, type HubServerHandle } from "../src/index.js";
import { isInQuietHours, sendPushNotification } from "../src/push.js";

const { DatabaseSync } = createRequire(import.meta.url)("node:sqlite") as typeof import("node:sqlite");

function createV15MockAcp(filePath: string): void {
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
    process.stdout.write(JSON.stringify({ jsonrpc: "2.0", id: msg.id, result: { sessionId: "v15-s-" + seq } }) + "\\n");
  } else if (msg.method === "session/load") {
    process.stdout.write(JSON.stringify({ jsonrpc: "2.0", id: msg.id, result: {} }) + "\\n");
  } else if (msg.method === "session/prompt") {
    const sid = msg.params?.sessionId || "none";
    const promptText = msg.params?.prompt?.[0]?.text || "";

    if (promptText.includes("TRIGGER_TOOLS")) {
      process.stdout.write(JSON.stringify({
        jsonrpc: "2.0",
        method: "session/update",
        params: {
          sessionId: sid,
          update: {
            sessionUpdate: "tool_call",
            toolCallId: "tc-browser-1",
            title: "browser_navigate",
            status: "in_progress",
            rawInput: { url: "https://www.sncf-connect.com/billets" }
          }
        }
      }) + "\\n");
      process.stdout.write(JSON.stringify({
        jsonrpc: "2.0",
        method: "session/update",
        params: {
          sessionId: sid,
          update: {
            sessionUpdate: "tool_call_update",
            toolCallId: "tc-browser-1",
            title: "browser_navigate",
            status: "completed",
            rawInput: { url: "https://www.sncf-connect.com/billets" }
          }
        }
      }) + "\\n");
      process.stdout.write(JSON.stringify({
        jsonrpc: "2.0",
        method: "session/update",
        params: {
          sessionId: sid,
          update: {
            sessionUpdate: "tool_call",
            toolCallId: "tc-ws-1",
            title: "write_file",
            status: "completed",
            rawInput: { path: "/workspace/notes.md" }
          }
        }
      }) + "\\n");
    }

    let reply = "OK";
    if (promptText.includes("ECHO_PROMPT")) {
      reply = "PROMPT_SEEN::" + promptText;
    } else if (promptText.includes("WATCHER_SILENT")) {
      reply = "[NOTHING_NEW]";
    } else if (promptText.includes("WATCHER_ALERT")) {
      reply = "Nouvel email urgent de la banque concernant le virement.";
    } else if (promptText.includes("WATCHER_ERROR")) {
      process.stdout.write(JSON.stringify({
        jsonrpc: "2.0",
        id: msg.id,
        error: { code: -32000, message: "simulated watcher failure" }
      }) + "\\n");
      return;
    }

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

describe("Ruzu v1.5.0 backend: Sovereign Memory v2, Transparency/Audit v2, Sentinel Sessions, Browser Guard & Quiet Hours", () => {
  let tmpDir: string;
  let mockAcpScript: string;
  let hub: HubServerHandle;

  const ADMIN_TOKEN = "v15-admin-secret-token";
  const AUTH = { Authorization: `Bearer ${ADMIN_TOKEN}` };
  const FAKE_JPEG = Buffer.from([0xff, 0xd8, 0xff, 0xe0, 0x00, 0x10, 0x4a, 0x46, 0x49, 0x46, 0xff, 0xd9]);

  let screenshotReturnBuf: Buffer | null = FAKE_JPEG;
  let screenshotCalls = 0;
  let mockClockMs: number | undefined;
  const capturedRelayPushes: Array<Record<string, unknown>> = [];

  beforeAll(async () => {
    tmpDir = fs.mkdtempSync(path.join(os.tmpdir(), "ruzu-v15-test-"));
    mockAcpScript = path.join(tmpDir, "mock-acp-v15.mjs");
    createV15MockAcp(mockAcpScript);

    const mockPushFetch: typeof fetch = async (input, init) => {
      const url = typeof input === "string" ? input : input instanceof URL ? input.toString() : input.url;
      if (url.startsWith("https://relay.v15.test/v1/send")) {
        capturedRelayPushes.push(JSON.parse(String(init?.body || "{}")) as Record<string, unknown>);
        return new Response(JSON.stringify({ ok: true }), { status: 200 });
      }
      return new Response("not mocked", { status: 404 });
    };

    const pushOpts = {
      fetchImpl: mockPushFetch,
      relayUrlOverride: "https://relay.v15.test",
      get nowMs() {
        return mockClockMs;
      },
    };

    hub = await createHubServer({
      port: 0,
      host: "127.0.0.1",
      dbPath: path.join(tmpDir, "v15.sqlite"),
      workspaceDir: path.join(tmpDir, "workspace"),
      acpCommand: process.execPath,
      acpArgs: [mockAcpScript],
      authMode: "token",
      token: ADMIN_TOKEN,
      vaultApprovalTtlMs: 10_000,
      sessionApprovalTtlMs: 30 * 60_000,
      pushOptions: pushOpts,
      vaultFindTab: async (_cdp, domain) => ({
        id: "tab-1",
        title: domain,
        url: `https://${domain}/login`,
        wsUrl: "ws://127.0.0.1:9223/devtools/page/1",
      }),
      captureBrowserScreenshot: async () => {
        screenshotCalls += 1;
        return screenshotReturnBuf;
      },
    });
  });

  afterAll(async () => {
    await hub?.close();
    fs.rmSync(tmpDir, { recursive: true, force: true });
  });

  it("1. Migrates legacy memories/activity_log safely, backfills SQLite FTS5, and handles French accents & unsafe syntax", () => {
    const legacyPath = path.join(tmpDir, "legacy-v14.sqlite");
    const raw = new DatabaseSync(legacyPath);
    raw.exec(`
      CREATE TABLE threads (
        id TEXT PRIMARY KEY,
        title TEXT NOT NULL,
        kind TEXT NOT NULL DEFAULT 'chat',
        status TEXT NOT NULL DEFAULT 'active',
        goal_summary TEXT NOT NULL DEFAULT '',
        pinned INTEGER NOT NULL DEFAULT 0,
        created_at INTEGER NOT NULL,
        updated_at INTEGER NOT NULL
      );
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
      CREATE TABLE memories (
        id TEXT PRIMARY KEY,
        category TEXT NOT NULL DEFAULT 'fact',
        content TEXT NOT NULL,
        source TEXT NOT NULL DEFAULT 'agent',
        created_at INTEGER NOT NULL,
        updated_at INTEGER NOT NULL
      );
      CREATE TABLE activity_log (
        id INTEGER PRIMARY KEY AUTOINCREMENT,
        category TEXT NOT NULL,
        tool_name TEXT NOT NULL,
        title TEXT NOT NULL,
        detail TEXT NOT NULL DEFAULT '',
        status TEXT NOT NULL DEFAULT 'ok',
        created_at INTEGER NOT NULL
      );
      INSERT INTO threads (id, title, kind, status, goal_summary, pinned, created_at, updated_at)
        VALUES ('thr_old', 'Voyage été', 'chat', 'active', '', 0, 1700000000000, 1700000000000);
      INSERT INTO messages (thread_id, role, text, created_at)
        VALUES ('thr_old', 'user', 'Réservation hôtel près de l''opéra à Lyon', 1700000001000);
      INSERT INTO memories (id, category, content, source, created_at, updated_at)
        VALUES ('mem_legacy_1', 'preference', 'Adore le café serré sans sucre le matin', 'user', 1700000000000, 1700000000000);
      INSERT INTO activity_log (category, tool_name, title, detail, status, created_at)
        VALUES ('connector', 'web_fetch', 'Ancienne action', 'ok', 'ok', 1700000000000);
    `);
    raw.close();

    const migrated = new HubDatabase(legacyPath);

    // Backfilled memories_fts matches accent-insensitively ("cafe" -> "café") and updates last_accessed_at
    const memHits = migrated.searchMemories({ query: "cafe" });
    expect(memHits).toHaveLength(1);
    expect(memHits[0].id).toBe("mem_legacy_1");
    expect(memHits[0].pinned).toBe(false);
    expect(memHits[0].confidence).toBe(1.0);
    expect(memHits[0].lastAccessedAt).toBeTypeOf("number");

    // Backfilled messages_fts matches accent-insensitively ("reservation hotel opera")
    const msgHits = migrated.searchMessagesCrossThread({ query: "reservation hotel opera" });
    expect(msgHits).toHaveLength(1);
    expect(msgHits[0].threadId).toBe("thr_old");
    expect(msgHits[0].threadTitle).toBe("Voyage été");

    // Pinned boost: pinned memory ranks ahead of unpinned memory matching the same term
    migrated.addMemory({ content: "Préfère les vols en classe éco", category: "preference", pinned: false });
    const pinnedMem = migrated.addMemory({
      content: "Préfère les vols directs le matin",
      category: "preference",
      pinned: true,
    });
    const volHits = migrated.searchMemories({ query: "vols" });
    expect(volHits.length).toBeGreaterThanOrEqual(2);
    expect(volHits[0].id).toBe(pinnedMem.id);

    // Unsafe FTS5 syntax characters MUST NOT crash
    expect(() =>
      migrated.searchMemories({ query: '""" (OR) NOT:foo -bar * ^ [] \\ café?' })
    ).not.toThrow();
    expect(() =>
      migrated.searchMessagesCrossThread({ query: '--- "hotel" * NEAR/3 (NOT OR) :: !!' })
    ).not.toThrow();
    expect(buildSafeFtsQuery('NOT "café" -sucre *')).toBe('"NOT"* AND "café"* AND "sucre"*');

    // Migrated activity_log works cleanly with new columns
    const act = migrated.queryActivity({ limit: 10 });
    expect(act.total).toBe(1);
    expect(act.items[0].title).toBe("Ancienne action");

    migrated.close();
  });

  it("2. Consolidates memories (Jaccard dedup, substring containment & single-value fact contradictions keeping newest/pinned)", async () => {
    const base = `http://127.0.0.1:${hub.port}`;
    const ws = new WebSocket(`ws://127.0.0.1:${hub.port}/ws`, { headers: AUTH });
    const wsEvents: Array<Record<string, unknown>> = [];
    await new Promise<void>((resolve) => {
      ws.on("open", () => resolve());
      ws.on("message", (buf) => wsEvents.push(JSON.parse(buf.toString("utf8"))));
    });

    // Near-identical duplicates (Jaccard >= 0.78)
    hub.db.addMemory({ content: "Préfère les vols directs le matin tôt", category: "preference" });
    hub.db.addMemory({ content: "Préfère les vols directs le matin", category: "preference" });

    // Substring containment
    hub.db.addMemory({ content: "Allergique aux arachides", category: "fact" });
    hub.db.addMemory({ content: "Allergique aux arachides et fruits à coque", category: "fact" });

    // Conflicting single-value fact: unpinned older vs unpinned newer -> keep newest
    const oldCity = hub.db.addMemory({ content: "Habite à Lyon", category: "fact" });
    await new Promise((r) => setTimeout(r, 15));
    const newCity = hub.db.addMemory({ content: "Habite à Paris", category: "fact" });

    // Conflicting single-value fact: pinned older vs unpinned newer -> keep pinned!
    const pinnedAirline = hub.db.addMemory({
      content: "Compagnie préférée : Air France",
      category: "preference",
      pinned: true,
    });
    await new Promise((r) => setTimeout(r, 15));
    const unpinnedAirline = hub.db.addMemory({
      content: "Compagnie préférée : Lufthansa",
      category: "preference",
      pinned: false,
    });

    // Unrelated memory must survive
    const unrelated = hub.db.addMemory({ content: "Mon médecin traitant est le Dr Martin", category: "contact" });

    const res = await fetch(`${base}/api/memories/consolidate`, {
      method: "POST",
      headers: AUTH,
    });
    expect(res.status).toBe(200);
    const json = (await res.json()) as {
      ok: boolean;
      mergedCount: number;
      removedIds: string[];
      memories: Array<{ id: string; content: string; pinned: boolean }>;
    };
    expect(json.ok).toBe(true);
    expect(json.mergedCount).toBe(4);
    expect(json.removedIds).toContain(oldCity.id);
    expect(json.removedIds).toContain(unpinnedAirline.id);

    const remainingIds = json.memories.map((m) => m.id);
    expect(remainingIds).toContain(newCity.id);
    expect(remainingIds).toContain(pinnedAirline.id);
    expect(remainingIds).toContain(unrelated.id);
    expect(remainingIds).not.toContain(oldCity.id);
    expect(remainingIds).not.toContain(unpinnedAirline.id);

    // Wait briefly for WS broadcast
    await new Promise((r) => setTimeout(r, 40));
    expect(wsEvents.some((e) => e.type === "memories:updated")).toBe(true);
    ws.close();
  });

  it("3. Manages UserProfile, Memory CRUD/Export/Import, MCP Memory v2 tools, Cross-Thread Search & Dynamic BM25 Prompt Injection", async () => {
    const base = `http://127.0.0.1:${hub.port}`;
    const ws = new WebSocket(`ws://127.0.0.1:${hub.port}/ws`, { headers: AUTH });
    const wsEvents: Array<Record<string, unknown>> = [];
    await new Promise<void>((resolve) => {
      ws.on("open", () => resolve());
      ws.on("message", (buf) => wsEvents.push(JSON.parse(buf.toString("utf8"))));
    });

    // Default profile
    const getProf0 = (await (await fetch(`${base}/api/profile`, { headers: AUTH })).json()) as {
      profile: { displayName: string; language: string; timezone: string };
    };
    expect(getProf0.profile.displayName).toBe("");
    expect(getProf0.profile.language).toBe("fr");
    expect(getProf0.profile.timezone).toBe("Europe/Paris");

    // PATCH profile -> broadcasts profile:updated
    const patchProf = await fetch(`${base}/api/profile`, {
      method: "PATCH",
      headers: { ...AUTH, "Content-Type": "application/json" },
      body: JSON.stringify({
        displayName: "Étienne",
        tone: "direct et chaleureux",
        emailSignature: "Bien à vous, Étienne",
        workContext: "Fondateur produit IA",
        preferencesSummary: "Réponses très courtes",
      }),
    });
    expect(patchProf.status).toBe(200);
    const profJson = (await patchProf.json()) as { ok: boolean; profile: { displayName: string; updatedAt: number } };
    expect(profJson.ok).toBe(true);
    expect(profJson.profile.displayName).toBe("Étienne");
    expect(profJson.profile.updatedAt).toBeGreaterThan(0);

    await new Promise((r) => setTimeout(r, 40));
    expect(wsEvents.some((e) => e.type === "profile:updated")).toBe(true);

    // Create + PATCH memory + GET /api/memories?q=&category=
    const createdMemRes = await fetch(`${base}/api/memories`, {
      method: "POST",
      headers: { ...AUTH, "Content-Type": "application/json" },
      body: JSON.stringify({ content: "Numéro de fidélité SNCF : 2909-XY", category: "fact" }),
    });
    expect(createdMemRes.status).toBe(201);
    const createdMem = ((await createdMemRes.json()) as { memory: { id: string } }).memory;

    const patchMemRes = await fetch(`${base}/api/memories/${createdMem.id}`, {
      method: "PATCH",
      headers: { ...AUTH, "Content-Type": "application/json" },
      body: JSON.stringify({ content: "Carte Avantage SNCF : 2909-XY", pinned: true, category: "preference" }),
    });
    expect(patchMemRes.status).toBe(200);
    const patchedMem = ((await patchMemRes.json()) as { ok: boolean; memory: { content: string; pinned: boolean; category: string } }).memory;
    expect(patchedMem.content).toBe("Carte Avantage SNCF : 2909-XY");
    expect(patchedMem.pinned).toBe(true);
    expect(patchedMem.category).toBe("preference");

    const searchMemRes = await fetch(`${base}/api/memories?q=avantage&category=preference`, { headers: AUTH });
    expect(searchMemRes.status).toBe(200);
    const searchMemJson = (await searchMemRes.json()) as { memories: Array<{ id: string }>; total: number };
    expect(searchMemJson.total).toBeGreaterThanOrEqual(1);
    expect(searchMemJson.memories.some((m) => m.id === createdMem.id)).toBe(true);

    // Export JSON & Markdown
    const expJsonRes = await fetch(`${base}/api/memories/export?format=json`, { headers: AUTH });
    expect(expJsonRes.status).toBe(200);
    expect(expJsonRes.headers.get("content-disposition")).toContain("attachment");
    const expJson = JSON.parse(await expJsonRes.text()) as {
      profile: { displayName: string };
      memories: Array<{ id: string }>;
    };
    expect(expJson.profile.displayName).toBe("Étienne");
    expect(expJson.memories.some((m) => m.id === createdMem.id)).toBe(true);

    const expMdRes = await fetch(`${base}/api/memories/export?format=md`, { headers: AUTH });
    expect(expMdRes.status).toBe(200);
    expect(expMdRes.headers.get("content-disposition")).toContain(".md");
    const expMd = await expMdRes.text();
    expect(expMd).toContain("Étienne");
    expect(expMd).toContain("[Épinglé] Carte Avantage SNCF");

    // Import JSON
    const impRes = await fetch(`${base}/api/memories/import`, {
      method: "POST",
      headers: { ...AUTH, "Content-Type": "application/json" },
      body: JSON.stringify({
        memories: [
          { content: "Code digicode immeuble secondaire : 4412B", category: "fact", pinned: false },
          { content: "", category: "fact" },
        ],
        profile: { tone: "concis et pro" },
      }),
    });
    expect(impRes.status).toBe(200);
    const impJson = (await impRes.json()) as {
      ok: boolean;
      importedCount: number;
      profile: { tone: string };
    };
    expect(impJson.ok).toBe(true);
    expect(impJson.importedCount).toBe(1);
    expect(impJson.profile.tone).toBe("concis et pro");

    // Verify all 5 new Agnostic MCP tools are exposed & callable
    const toolsJson = (await (await fetch(`${base}/internal/connectors/tools`)).json()) as {
      tools: Array<{ name: string }>;
    };
    const toolNames = toolsJson.tools.map((t) => t.name);
    for (const expected of ["memory_search", "memory_update", "history_search", "profile_get", "profile_update"]) {
      expect(toolNames).toContain(expected);
    }

    const mcpProfileGet = (await (
      await fetch(`${base}/internal/connectors/call`, {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ name: "profile_get", arguments: {} }),
      })
    ).json()) as { ok: boolean; profile: { displayName: string } };
    expect(mcpProfileGet.ok).toBe(true);
    expect(mcpProfileGet.profile.displayName).toBe("Étienne");

    const mcpMemSearch = (await (
      await fetch(`${base}/internal/connectors/call`, {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ name: "memory_search", arguments: { query: "digicode" } }),
      })
    ).json()) as { ok: boolean; memories: Array<{ content: string }> };
    expect(mcpMemSearch.ok).toBe(true);
    expect(mcpMemSearch.memories.some((m) => m.content.includes("4412B"))).toBe(true);

    // Cross-thread episodic search via REST & MCP history_search
    const threadB = hub.db.createThread({ title: "Projet Tokyo", kind: "goal", goalSummary: "Organiser le voyage" });
    hub.db.addMessage({
      threadId: threadB.id,
      role: "assistant",
      text: "Nous avons retenu le restaurant ramen d'Shinjuku pour le dîner du vendredi.",
    });

    const histRes = await fetch(`${base}/api/messages/search?q=shinjuku%20diner`, { headers: AUTH });
    expect(histRes.status).toBe(200);
    const histJson = (await histRes.json()) as {
      results: Array<{ threadId: string; threadTitle: string; snippet: string }>;
    };
    expect(histJson.results.length).toBeGreaterThanOrEqual(1);
    expect(histJson.results[0].threadId).toBe(threadB.id);
    expect(histJson.results[0].threadTitle).toBe("Projet Tokyo");

    const mcpHist = (await (
      await fetch(`${base}/internal/connectors/call`, {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ name: "history_search", arguments: { query: "ramen" } }),
      })
    ).json()) as { ok: boolean; results: Array<{ threadId: string }> };
    expect(mcpHist.ok).toBe(true);
    expect(mcpHist.results.some((r) => r.threadId === threadB.id)).toBe(true);

    // Dynamic prompt injection in acp-client.ts:
    // Seed an older memory far beyond top 20 recent so ONLY BM25 retrieval brings it in!
    const oldUniqueMem = hub.db.addMemory({
      content: "Mon passeport biométrique expire en novembre 2031 (numéro X99-ZETA)",
      category: "fact",
      pinned: false,
    });
    await new Promise((r) => setTimeout(r, 15));
    for (let i = 0; i < 24; i++) {
      hub.db.addMemory({ content: `Note récente de remplissage numéro ${i}`, category: "fact", pinned: false });
    }

    const threadC = hub.db.createThread({ title: "Test Prompt Injection" });
    const turnRes = await fetch(`${base}/api/messages`, {
      method: "POST",
      headers: { ...AUTH, "Content-Type": "application/json" },
      body: JSON.stringify({
        threadId: threadC.id,
        text: "ECHO_PROMPT Peux-tu vérifier mon passeport biométrique ?",
      }),
    });
    expect(turnRes.status).toBe(200);
    const turnJson = (await turnRes.json()) as { assistantMessage: { text: string } };
    expect(turnJson.assistantMessage.text).toContain("[Profil utilisateur]");
    expect(turnJson.assistantMessage.text).toContain("Étienne");
    expect(turnJson.assistantMessage.text).toContain("Carte Avantage SNCF"); // pinned
    expect(turnJson.assistantMessage.text).toContain("X99-ZETA"); // BM25 retrieved beyond top 20!
    // Verify deduplication: pinned memory should appear only once in prompt
    const sncfCount = (turnJson.assistantMessage.text.match(/Carte Avantage SNCF/g) || []).length;
    expect(sncfCount).toBe(1);
    expect(oldUniqueMem.id).toBeTruthy();

    ws.close();
  });

  it("4. Tracks tool telemetry & browser/workspace audit trail, supports filtered GET /api/activity & formula-safe CSV export", async () => {
    const base = `http://127.0.0.1:${hub.port}`;
    const ws = new WebSocket(`ws://127.0.0.1:${hub.port}/ws`, { headers: AUTH });
    const toolEventsWs: Array<Record<string, unknown>> = [];
    await new Promise<void>((resolve) => {
      ws.on("open", () => resolve());
      ws.on("message", (buf) => {
        const ev = JSON.parse(buf.toString("utf8")) as Record<string, unknown>;
        if (ev.type === "chat:tool") toolEventsWs.push(ev);
      });
    });

    try {
      const threadTools = hub.db.createThread({ title: "Audit Outils" });
      const res = await fetch(`${base}/api/messages`, {
        method: "POST",
        headers: { ...AUTH, "Content-Type": "application/json" },
        body: JSON.stringify({ threadId: threadTools.id, text: "TRIGGER_TOOLS cherche un billet" }),
      });
      expect(res.status).toBe(200);
      const turn = (await res.json()) as {
        assistantMessage: {
          tool_events: Array<{
            id: string;
            status: string;
            startedAt?: number;
            finishedAt?: number;
            durationMs?: number;
            summary?: string;
          }>;
        };
      };

      const browserTool = turn.assistantMessage.tool_events.find((t) => t.id === "tc-browser-1");
      expect(browserTool).toBeDefined();
      expect(browserTool?.status).toBe("done");
      expect(browserTool?.startedAt).toBeTypeOf("number");
      expect(browserTool?.finishedAt).toBeTypeOf("number");
      expect(browserTool?.durationMs).toBeGreaterThanOrEqual(0);
      expect(browserTool?.summary).toContain("sncf-connect.com");
      expect(toolEventsWs.some((e) => (e.tool as { summary?: string })?.summary?.includes("sncf-connect.com"))).toBe(true);

      // Browser and workspace actions were logged in activity_log with threadId, engineId & durationMs
      const actBrowser = (await (
        await fetch(`${base}/api/activity?category=browser&threadId=${encodeURIComponent(threadTools.id)}`, {
          headers: AUTH,
        })
      ).json()) as {
        items: Array<{ category: string; threadId?: string; engineId?: string; durationMs?: number; title: string }>;
        total: number;
      };
      expect(actBrowser.total).toBeGreaterThanOrEqual(1);
      expect(actBrowser.items[0].category).toBe("browser");
      expect(actBrowser.items[0].threadId).toBe(threadTools.id);
      expect(actBrowser.items[0].engineId).toBe("agy");
      expect(actBrowser.items[0].durationMs).toBeTypeOf("number");

      const actWorkspace = (await (
        await fetch(`${base}/api/activity?category=workspace&q=travail`, { headers: AUTH })
      ).json()) as { items: Array<{ category: string }>; total: number };
      expect(actWorkspace.total).toBeGreaterThanOrEqual(1);
      expect(actWorkspace.items[0].category).toBe("workspace");

      // CSV formula-injection neutralization & RFC 4180 escaping
      hub.db.addActivity({
        category: "connector",
        toolName: "csv_test",
        title: '=CMD|" /C calc"!A0',
        detail: 'Ligne 1, "citée"\n+SUM(A1:A2)',
        status: "ok",
      });
      expect(escapeCsvCell("=1+1")).toBe("'=1+1");
      expect(escapeCsvCell("+1+1")).toBe("'+1+1");
      expect(escapeCsvCell("-2+3")).toBe("'-2+3");
      expect(escapeCsvCell("@SUM(1,2)")).toBe(`"'@SUM(1,2)"`);
      expect(escapeCsvCell('a,"b"')).toBe('"a,""b"""');

      const csvRes = await fetch(`${base}/api/activity/export?format=csv&q=csv_test`, { headers: AUTH });
      expect(csvRes.status).toBe(200);
      expect(csvRes.headers.get("content-type")).toContain("text/csv");
      expect(csvRes.headers.get("content-disposition")).toContain("attachment");
      const csvText = await csvRes.text();
      expect(csvText).toContain("id,createdAt,category,status,toolName,title,detail,threadId,engineId,durationMs");
      // Formula cell is prefixed with ' and quotes doubled per RFC 4180
      expect(csvText).toContain(`"'=CMD|"" /C calc""!A0"`);

      const jsonExp = await fetch(`${base}/api/activity/export?format=json&q=csv_test`, { headers: AUTH });
      expect(jsonExp.status).toBe(200);
      const parsedExp = JSON.parse(await jsonExp.text()) as { total: number; items: Array<{ toolName: string }> };
      expect(parsedExp.total).toBe(1);
      expect(parsedExp.items[0].toolName).toBe("csv_test");
    } finally {
      ws.close();
    }
  });

  it("5. Enforces Zero-Exposure 423 redaction on GET /api/browser/screenshot during Vault approval and exposes Sentinel 30-min sessions + revoke", async () => {
    const base = `http://127.0.0.1:${hub.port}`;

    // 5a. Browser screenshot unauthenticated -> 401
    const unauth = await fetch(`${base}/api/browser/screenshot`);
    expect(unauth.status).toBe(401);

    // 5b. Normal screenshot -> 200 image/jpeg with Cache-Control: no-store
    screenshotReturnBuf = FAKE_JPEG;
    const okShot = await fetch(`${base}/api/browser/screenshot`, { headers: AUTH });
    expect(okShot.status).toBe(200);
    expect(okShot.headers.get("content-type")).toContain("image/jpeg");
    expect(okShot.headers.get("cache-control")).toContain("no-store");
    const bodyBuf = Buffer.from(await okShot.arrayBuffer());
    expect(bodyBuf.equals(FAKE_JPEG)).toBe(true);

    // 5c. No active web page -> 204
    screenshotReturnBuf = null;
    const noPage = await fetch(`${base}/api/browser/screenshot`, { headers: AUTH });
    expect(noPage.status).toBe(204);
    screenshotReturnBuf = FAKE_JPEG;

    // 5d. Active Vault credentials approval -> IMMEDIATELY 423 redacted without invoking capture provider!
    const callsBefore = screenshotCalls;
    const credReqPromise = hub.vault.requestCredentials({
      domain: "bank.example.fr",
      reason: "Connexion bancaire",
      tryGpmFirst: false,
    });
    await new Promise((r) => setTimeout(r, 30));
    const pendingList = hub.vault.listPendingApprovals();
    expect(pendingList.length).toBeGreaterThan(0);

    const redactedRes = await fetch(`${base}/api/browser/screenshot`, { headers: AUTH });
    expect(redactedRes.status).toBe(423);
    const redactedJson = (await redactedRes.json()) as { ok: boolean; redacted: boolean; reason: string };
    expect(redactedJson).toEqual({ ok: false, redacted: true, reason: "vault_active" });
    expect(screenshotCalls).toBe(callsBefore); // Capture provider was NEVER invoked!

    // Clean up credentials approval
    hub.vault.rejectApproval(pendingList[0].id, "test cleanup");
    await credReqPromise;

    // After vault closes, screenshot works again
    const restoredShot = await fetch(`${base}/api/browser/screenshot`, { headers: AUTH });
    expect(restoredShot.status).toBe(200);

    // 5e. Sentinel 30-min session grant, list, WS broadcast & revoke
    const ws = new WebSocket(`ws://127.0.0.1:${hub.port}/ws`, { headers: AUTH });
    const sentinelWsEvents: Array<{ sessions: Array<{ connectorId: string }> }> = [];
    await new Promise<void>((resolve) => {
      ws.on("open", () => resolve());
      ws.on("message", (buf) => {
        const ev = JSON.parse(buf.toString("utf8")) as { type?: string; sessions?: Array<{ connectorId: string }> };
        if (ev.type === "sentinel:sessions" && Array.isArray(ev.sessions)) {
          sentinelWsEvents.push({ sessions: ev.sessions });
        }
      });
    });

    // Register a mock remote MCP connector with a mutating tool
    const mockMcpConnector = await hub.connectors.addRemoteMcpConnector({
      name: "Linear Test",
      url: "https://mcp.linear.test/v1",
      autonomy: "ask_before_write",
      skipVerify: true,
      tools: [{ name: "create_issue", description: "Create issue", inputSchema: { type: "object", properties: {} } }],
    }).catch(() => null);
    // Because default SSRF guard resolves DNS on mcp.linear.test, insert directly via DB for offline deterministic test:
    expect(mockMcpConnector).toBeNull();

    hub.db.upsertConnector({
      id: "email_imap",
      kind: "email_imap",
      displayName: "Email universel (IMAP / SMTP)",
      enabled: true,
      autonomy: "ask_before_write",
      accountLabel: "alice@example.fr",
      configJson: JSON.stringify({}),
      secretsEnc: null,
    });
    // Configure valid encrypted email connector pointing to closed local port for instant deterministic fail
    await fetch(`${base}/api/connectors/email/configure`, {
      method: "POST",
      headers: { ...AUTH, "Content-Type": "application/json" },
      body: JSON.stringify({
        email: "alice@example.fr",
        password: "secret-app-password",
        imapHost: "127.0.0.1",
        imapPort: 1,
        imapSecure: false,
        smtpHost: "127.0.0.1",
        smtpPort: 1,
        smtpSecure: false,
        skipVerify: true,
      }),
    });

    // Trigger Sentinel approval on email_send and choose approve_session via /choice alias!
    const sendPromise = fetch(`${base}/internal/connectors/call`, {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({
        name: "email_send",
        arguments: { to: "bob@example.fr", subject: "Test", body: "Bonjour" },
      }),
    }).catch(() => null);

    let sentinelApprovalId = "";
    for (let i = 0; i < 25; i++) {
      const list = hub.vault.listPendingApprovals();
      if (list.length > 0) {
        sentinelApprovalId = list[0].id;
        break;
      }
      await new Promise((r) => setTimeout(r, 30));
    }
    expect(sentinelApprovalId).not.toBe("");

    // Use /api/vault/approvals/:id/choice alias with approve_session
    const choiceRes = await fetch(`${base}/api/vault/approvals/${sentinelApprovalId}/choice`, {
      method: "POST",
      headers: { ...AUTH, "Content-Type": "application/json" },
      body: JSON.stringify({ choiceId: "approve_session" }),
    });
    expect(choiceRes.status).toBe(200);

    // Wait for session to register (SMTP send itself will fail against offline host, which is fine — grant already recorded!)
    await new Promise((r) => setTimeout(r, 60));

    const sessRes = await fetch(`${base}/api/sentinel/sessions`, { headers: AUTH });
    expect(sessRes.status).toBe(200);
    const sessJson = (await sessRes.json()) as {
      sessions: Array<{ connectorId: string; displayName: string; expiresAt: number; remainingSeconds: number }>;
    };
    expect(sessJson.sessions).toHaveLength(1);
    expect(sessJson.sessions[0].connectorId).toBe("email_imap");
    expect(sessJson.sessions[0].remainingSeconds).toBeGreaterThan(1700);
    expect(sentinelWsEvents.some((e) => e.sessions.some((s) => s.connectorId === "email_imap"))).toBe(true);

    // Revoke Sentinel session via DELETE
    const revRes = await fetch(`${base}/api/sentinel/sessions/email_imap`, {
      method: "DELETE",
      headers: AUTH,
    });
    expect(revRes.status).toBe(200);
    const revJson = (await revRes.json()) as { ok: boolean; sessions: unknown[] };
    expect(revJson.ok).toBe(true);
    expect(revJson.sessions).toHaveLength(0);

    await new Promise((r) => setTimeout(r, 40));
    expect(sentinelWsEvents.some((e) => e.sessions.length === 0)).toBe(true);

    // Audit trail logged the revocation
    const revokeAudit = hub.db.queryActivity({ category: "sentinel", q: "sentinel_session_revoke" });
    expect(revokeAudit.total).toBeGreaterThanOrEqual(1);

    await sendPromise;
    ws.close();
  });

  it("6. Enforces Quiet Hours digest queuing + Sentinel breakthrough + morning digest flush, Routine Edit, Snooze & routine_runs stats", async () => {
    const base = `http://127.0.0.1:${hub.port}`;

    // Register a mock native device token to capture relay pushes
    hub.db.upsertPushToken("fcm-v15-token", "android");

    // 6a. Notification preferences GET & PATCH
    const prefs0 = (await (await fetch(`${base}/api/notifications/preferences`, { headers: AUTH })).json()) as {
      preferences: { enabled: boolean; startHour: number; endHour: number; allowSentinelUrgent: boolean; digestPendingCount: number };
    };
    expect(prefs0.preferences.enabled).toBe(false);
    expect(prefs0.preferences.startHour).toBe(22);
    expect(prefs0.preferences.endHour).toBe(7);
    expect(prefs0.preferences.allowSentinelUrgent).toBe(true);
    expect(prefs0.preferences.digestPendingCount).toBe(0);

    const patchPrefs = await fetch(`${base}/api/notifications/preferences`, {
      method: "PATCH",
      headers: { ...AUTH, "Content-Type": "application/json" },
      body: JSON.stringify({
        enabled: true,
        startHour: 22,
        startMinute: 30,
        endHour: 7,
        endMinute: 30,
        timezone: "Europe/Paris",
        allowSentinelUrgent: true,
      }),
    });
    expect(patchPrefs.status).toBe(200);

    // 03:00 AM Paris time (CET = UTC+1 in January -> 2026-01-15T02:00:00Z is 03:00 Europe/Paris)
    const threeAmParis = Date.parse("2026-01-15T02:00:00Z");
    // 08:00 AM Paris time -> 2026-01-15T07:00:00Z is 08:00 Europe/Paris
    const eightAmParis = Date.parse("2026-01-15T07:00:00Z");

    const quietCfg = hub.db.getNotificationPrefs();
    expect(isInQuietHours(quietCfg, threeAmParis)).toBe(true);
    expect(isInQuietHours(quietCfg, eightAmParis)).toBe(false);

    // 6b. During Quiet Hours (03:00 Paris): watcher push is queued, NOT sent to relay!
    capturedRelayPushes.length = 0;
    const queuedRes = await sendPushNotification(
      hub.db,
      {
        title: "Veille Prix",
        body: "Le vol Paris-Tokyo a baissé de 80 €",
        type: "watcher",
        channel: "watchers",
        threadId: "main",
        routineId: "rtn-price-1",
      },
      {
        relayUrlOverride: "https://relay.v15.test",
        nowMs: threeAmParis,
        fetchImpl: async (_u, init) => {
          capturedRelayPushes.push(JSON.parse(String(init?.body || "{}")) as Record<string, unknown>);
          return new Response(JSON.stringify({ ok: true }), { status: 200 });
        },
      }
    );
    expect(queuedRes.queuedForDigest).toBe(true);
    expect(capturedRelayPushes).toHaveLength(0);

    // Pending digest count is reflected in GET /api/notifications/preferences
    const prefsQueued = (await (await fetch(`${base}/api/notifications/preferences`, { headers: AUTH })).json()) as {
      preferences: { digestPendingCount: number };
    };
    expect(prefsQueued.preferences.digestPendingCount).toBe(1);

    // Urgent Sentinel push BREAKS THROUGH quiet hours when allowSentinelUrgent = true!
    const urgentRes = await sendPushNotification(
      hub.db,
      {
        title: "Ruzu · Validation Sentinel",
        body: "Confirmer l'envoi d'email ?",
        type: "vault_approval",
        channel: "sentinel",
        approvalId: "app-urgent-1",
      },
      {
        relayUrlOverride: "https://relay.v15.test",
        nowMs: threeAmParis,
        fetchImpl: async (_u, init) => {
          capturedRelayPushes.push(JSON.parse(String(init?.body || "{}")) as Record<string, unknown>);
          return new Response(JSON.stringify({ ok: true }), { status: 200 });
        },
      }
    );
    expect(urgentRes.queuedForDigest).toBeUndefined();
    expect(urgentRes.fcm).toBe(1);
    expect(capturedRelayPushes).toHaveLength(1);

    // Flush attempt during quiet hours (03:00) must NOT flush yet
    const notYet = await hub.scheduler.flushNightDigestIfReady(threeAmParis);
    expect(notYet.flushed).toBe(false);
    expect(hub.db.countNotificationDigest()).toBe(1);

    // Flush once quiet hours end (08:00 Paris) -> ONE grouped "Résumé de la nuit" message + push!
    capturedRelayPushes.length = 0;
    const flushed = await hub.scheduler.flushNightDigestIfReady(eightAmParis);
    expect(flushed.flushed).toBe(true);
    expect(flushed.count).toBe(1);
    expect(flushed.message?.text).toContain("Résumé de la nuit");
    expect(flushed.message?.text).toContain("Veille Prix");
    expect(hub.db.countNotificationDigest()).toBe(0);
    expect(capturedRelayPushes).toHaveLength(1);
    expect(capturedRelayPushes[0].title).toBe("Ruzu · Résumé de la nuit");

    // Turn off quiet hours for routine run tests so push includes routineId immediately
    mockClockMs = eightAmParis;
    await fetch(`${base}/api/notifications/preferences`, {
      method: "PATCH",
      headers: { ...AUTH, "Content-Type": "application/json" },
      body: JSON.stringify({ enabled: false }),
    });

    // 6c. Routine Edit (PATCH /api/routines/:id), routine_runs stats & routineId in push payload
    const createWatcher = await fetch(`${base}/api/routines`, {
      method: "POST",
      headers: { ...AUTH, "Content-Type": "application/json" },
      body: JSON.stringify({
        name: "Veille Banque",
        cron: "*/15 * * * *",
        prompt: "WATCHER_SILENT vérifie la banque",
        kind: "watcher",
        notifyOnlyIfRelevant: true,
      }),
    });
    expect(createWatcher.status).toBe(201);
    const watcher = ((await createWatcher.json()) as { routine: { id: string } }).routine;

    // Run 1: silent ([NOTHING_NEW])
    const r1 = await fetch(`${base}/api/routines/${watcher.id}/run`, { method: "POST", headers: AUTH });
    expect(r1.status).toBe(200);
    expect(((await r1.json()) as { silent: boolean }).silent).toBe(true);

    // Edit routine via PATCH /api/routines/:id (name, cron, prompt, notifyOnlyIfRelevant, threadId)
    const editRes = await fetch(`${base}/api/routines/${watcher.id}`, {
      method: "PATCH",
      headers: { ...AUTH, "Content-Type": "application/json" },
      body: JSON.stringify({
        name: "Veille Banque VIP",
        cron: "*/30 * * * *",
        prompt: "WATCHER_ALERT vérifie les virements urgents",
        notifyOnlyIfRelevant: true,
      }),
    });
    expect(editRes.status).toBe(200);
    const editJson = (await editRes.json()) as {
      ok: boolean;
      routine: { name: string; cron: string; prompt: string };
    };
    expect(editJson.ok).toBe(true);
    expect(editJson.routine.name).toBe("Veille Banque VIP");
    expect(editJson.routine.cron).toBe("*/30 * * * *");

    // Run 2: alert -> sends push containing routineId!
    capturedRelayPushes.length = 0;
    const r2 = await fetch(`${base}/api/routines/${watcher.id}/run`, { method: "POST", headers: AUTH });
    expect(r2.status).toBe(200);
    expect(capturedRelayPushes.some((p) => p.routineId === watcher.id)).toBe(true);

    // Run 3: error
    await fetch(`${base}/api/routines/${watcher.id}`, {
      method: "PATCH",
      headers: { ...AUTH, "Content-Type": "application/json" },
      body: JSON.stringify({ prompt: "WATCHER_ERROR" }),
    });
    const r3 = await fetch(`${base}/api/routines/${watcher.id}/run`, { method: "POST", headers: AUTH });
    expect(r3.status).toBe(500);

    // Verify GET /api/routines/:id/runs?limit=20 stats
    const runsRes = await fetch(`${base}/api/routines/${watcher.id}/runs?limit=20`, { headers: AUTH });
    expect(runsRes.status).toBe(200);
    const runsJson = (await runsRes.json()) as {
      runs: Array<{ status: string; suppressed: boolean; durationMs: number; summary: string }>;
      stats: { total: number; alerts: number; silent: number };
    };
    expect(runsJson.stats).toEqual({ total: 3, alerts: 1, silent: 1 });
    expect(runsJson.runs).toHaveLength(3);
    expect(runsJson.runs[0].status).toBe("error");
    expect(runsJson.runs[1].status).toBe("ok");
    expect(runsJson.runs[2].status).toBe("silent");
    expect(runsJson.runs[2].suppressed).toBe(true);

    // 6d. Snooze (+15 min and untilTomorrowMorning)
    const beforeSnooze = Date.now();
    const snooze15 = await fetch(`${base}/api/routines/${watcher.id}/snooze`, {
      method: "POST",
      headers: { ...AUTH, "Content-Type": "application/json" },
      body: JSON.stringify({ minutes: 15 }),
    });
    expect(snooze15.status).toBe(200);
    const s15Json = (await snooze15.json()) as {
      ok: boolean;
      routine: { kind: string; run_at: number; name: string };
      routines: unknown[];
    };
    expect(s15Json.ok).toBe(true);
    expect(s15Json.routine.kind).toBe("once");
    expect(s15Json.routine.name).toContain("(reporté)");
    expect(s15Json.routine.run_at).toBeGreaterThanOrEqual(beforeSnooze + 14 * 60_000);
    expect(s15Json.routine.run_at).toBeLessThanOrEqual(beforeSnooze + 16 * 60_000);

    const snoozeTomorrow = await fetch(`${base}/api/routines/${watcher.id}/snooze`, {
      method: "POST",
      headers: { ...AUTH, "Content-Type": "application/json" },
      body: JSON.stringify({ untilTomorrowMorning: true }),
    });
    expect(snoozeTomorrow.status).toBe(200);
    const sTomJson = (await snoozeTomorrow.json()) as {
      ok: boolean;
      routine: { kind: string; run_at: number };
    };
    expect(sTomJson.ok).toBe(true);
    expect(sTomJson.routine.kind).toBe("once");
    expect(sTomJson.routine.run_at).toBeGreaterThan(Date.now());
  });

  it("7. SYSTEM_PROMPT.md documents v1.5 memory/profile/history tools while strictly keeping zero jargon", () => {
    const promptPath = path.resolve(
      path.dirname(new URL(import.meta.url).pathname.replace(/^\/([A-Z]:)/, "$1")),
      "../config/SYSTEM_PROMPT.md"
    );
    const prompt = fs.readFileSync(promptPath, "utf8");
    expect(prompt).toContain("ZÉRO JARGON TECHNIQUE");
    for (const tool of ["memory_search", "memory_update", "history_search", "profile_get", "profile_update"]) {
      expect(prompt).toContain(tool);
    }
    expect(prompt).toContain("FTS5");
    expect(prompt).toContain("BM25");
  });
});
