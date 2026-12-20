import fs from "node:fs";
import os from "node:os";
import path from "node:path";
import { afterEach, describe, expect, it } from "vitest";
import { WebSocket } from "ws";
import { HubDatabase } from "../src/db.js";
import { buildDiagnosticsSummary, normalizeDiagnosticPath, sanitizeDiagnosticText } from "../src/diagnostics.js";
import { createHubServer, type HubServerHandle } from "../src/index.js";

const cleanupDirs: string[] = [];
const activeServers: HubServerHandle[] = [];

function writeDiagMockAcp(filePath: string): void {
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
    process.stdout.write(JSON.stringify({ jsonrpc: "2.0", id: msg.id, result: { sessionId: "diag-s-" + seq } }) + "\\n");
  } else if (msg.method === "session/load") {
    process.stdout.write(JSON.stringify({ jsonrpc: "2.0", id: msg.id, result: {} }) + "\\n");
  } else if (msg.method === "session/prompt") {
    const sid = msg.params?.sessionId || "none";
    process.stdout.write(JSON.stringify({
      jsonrpc: "2.0",
      method: "session/update",
      params: { sessionId: sid, update: { sessionUpdate: "agent_thought_chunk", content: { type: "text", text: "Analyse du message" } } }
    }) + "\\n");
    process.stdout.write(JSON.stringify({
      jsonrpc: "2.0",
      method: "session/update",
      params: { sessionId: sid, update: { sessionUpdate: "agent_message_chunk", content: { type: "text", text: "Réponse diag OK" } } }
    }) + "\\n");
    process.stdout.write(JSON.stringify({ jsonrpc: "2.0", id: msg.id, result: { stopReason: "end_turn" } }) + "\\n");
  }
});
`,
    "utf8"
  );
}

afterEach(async () => {
  while (activeServers.length > 0) {
    const s = activeServers.pop()!;
    await s.close().catch(() => {});
  }
  while (cleanupDirs.length > 0) {
    const d = cleanupDirs.pop()!;
    try {
      fs.rmSync(d, { recursive: true, force: true });
    } catch {
      // Windows SQLite WAL cleanup tolerance
    }
  }
});

describe("Sovereign Diagnostics & Dogfooding v1.5.1", () => {
  it("sanitizes secrets and normalizes dynamic route IDs cleanly", () => {
    const fakeJwt = ["eyJ", "hbGciOiJIUzI1NiJ9", ".body.sig"].join("");
    const fakeKey = ["sk", "live", "1234567890abcdef"].join("_");
    const raw =
      `Failed with Bearer ${fakeJwt} and ?token=abc123&code=xyz789 and key ${fakeKey}`;
    const clean = sanitizeDiagnosticText(raw);
    expect(clean).not.toContain(fakeJwt);
    expect(clean).not.toContain("abc123");
    expect(clean).not.toContain("xyz789");
    expect(clean).not.toContain(fakeKey);
    expect(clean).toContain("[REDACTED]");

    expect(normalizeDiagnosticPath("/api/threads/thr_98765?foo=bar")).toBe("/api/threads/:id");
    expect(normalizeDiagnosticPath("/api/routines/rt_123/runs")).toBe("/api/routines/:id/runs");
    expect(normalizeDiagnosticPath("/api/artifacts/art_1/download")).toBe("/api/artifacts/:id/download");
    expect(normalizeDiagnosticPath("/api/connectors/google/exchange")).toBe("/api/connectors/google/exchange");
  });

  it("records HTTP errors, ACP turn TTFT/latency, Push telemetry, WS lifecycle, client frictions & builds summary", async () => {
    const tmp = fs.mkdtempSync(path.join(os.tmpdir(), "ruzu-diag-test-"));
    cleanupDirs.push(tmp);
    const mockAcp = path.join(tmp, "mock-acp.mjs");
    writeDiagMockAcp(mockAcp);

    const server = await createHubServer({
      port: 0,
      host: "127.0.0.1",
      dbPath: path.join(tmp, "hub.sqlite"),
      workspaceDir: path.join(tmp, "workspace"),
      authMode: "token",
      authToken: "unit-test-bearer-value",
      acpCommand: process.execPath,
      acpArgs: [mockAcp],
      pushOptions: {
        relayUrlOverride: "https://push.example.test",
        fetchImpl: async () => new Response("internal relay failure", { status: 502 }),
      },
    });
    activeServers.push(server);

    const base = `http://127.0.0.1:${server.port}`;
    const headers = {
      Authorization: "Bearer unit-test-bearer-value",
      "Content-Type": "application/json",
    };

    // 1. Health reports serverVersion
    const healthRes = await fetch(`${base}/api/health`, { headers });
    expect(healthRes.status).toBe(200);
    const health = (await healthRes.json()) as { serverVersion?: string };
    expect(health.serverVersion).toBe("1.7.0");

    // 2. Trigger HTTP 404 to verify HTTP error recording
    const notFoundRes = await fetch(`${base}/api/threads/nonexistent_thread_42`, {
      method: "DELETE",
      headers,
    });
    expect(notFoundRes.status).toBe(404);

    // 3. Connect & close WebSocket to verify WS lifecycle logging
    await new Promise<void>((resolve, reject) => {
      const ws = new WebSocket(`ws://127.0.0.1:${server.port}/ws?token=unit-test-bearer-value`);
      ws.on("open", () => ws.close(1000, "done"));
      ws.on("close", () => resolve());
      ws.on("error", reject);
    });

    // 4. Execute a chat turn to verify ACP TTFT + totalMs recording
    const turnRes = await fetch(`${base}/api/messages`, {
      method: "POST",
      headers,
      body: JSON.stringify({ text: "Bonjour Ruzu test diagnostic" }),
    });
    expect(turnRes.status).toBe(200);

    // 5. Register a push token and trigger failing test push to verify push diagnostics
    await fetch(`${base}/api/push/register`, {
      method: "POST",
      headers,
      body: JSON.stringify({ token: "sample_push_device_handle_123", platform: "android" }),
    });
    await fetch(`${base}/api/push/test`, { method: "POST", headers, body: "{}" });

    // 6. Submit client friction report & client error with bearer value to test redaction
    const syntheticHeaderVal = ["synth", "bearer", "redaction", "check"].join("_");
    const frictionRes = await fetch(`${base}/api/diagnostics/client`, {
      method: "POST",
      headers,
      body: JSON.stringify({
        kind: "friction",
        tag: "UX",
        screen: "Fil (main)",
        appVersion: "1.5.1 (10)",
        message: `Le bouton était un peu petit avec Bearer ${syntheticHeaderVal}`,
      }),
    });
    expect(frictionRes.status).toBe(201);

    const clientErrRes = await fetch(`${base}/api/diagnostics/client`, {
      method: "POST",
      headers,
      body: JSON.stringify({
        kind: "client_error",
        name: "ws_disconnect",
        statusCode: 1006,
        message: "Socket closed abruptly",
      }),
    });
    expect(clientErrRes.status).toBe(201);

    // 7. Fetch diagnostics summary & events
    const summaryRes = await fetch(`${base}/api/diagnostics/summary?days=7`, { headers });
    expect(summaryRes.status).toBe(200);
    const summary = (await summaryRes.json()) as ReturnType<typeof buildDiagnosticsSummary>;

    expect(summary.turns.total).toBeGreaterThanOrEqual(1);
    expect(summary.turns.totalMs.p50).not.toBeNull();
    expect(summary.http.error4xx).toBeGreaterThanOrEqual(1);
    expect(summary.http.topErrorRoutes.some((r) => r.route === "DELETE /api/threads/:id")).toBe(true);
    expect(summary.websocket.opens).toBeGreaterThanOrEqual(1);
    expect(summary.websocket.closes).toBeGreaterThanOrEqual(1);
    expect(summary.push.dispatches).toBeGreaterThanOrEqual(1);
    expect(summary.push.failedDispatches).toBeGreaterThanOrEqual(1);
    expect(summary.clientErrors.total).toBe(1);
    expect(summary.frictions.total).toBe(1);
    expect(summary.frictions.items[0].message).not.toContain(syntheticHeaderVal);
    expect(summary.frictions.items[0].message).toContain("[REDACTED]");
    expect(summary.highlights.length).toBeGreaterThan(0);

    const eventsRes = await fetch(`${base}/api/diagnostics/events?category=friction&days=7`, { headers });
    expect(eventsRes.status).toBe(200);
    const eventsBody = (await eventsRes.json()) as { total: number; items: Array<{ category: string }> };
    expect(eventsBody.total).toBe(1);
    expect(eventsBody.items[0].category).toBe("friction");
  });

  it("supports direct HubDatabase diagnostic query filtering & safe metadata redaction", () => {
    const tmp = fs.mkdtempSync(path.join(os.tmpdir(), "ruzu-diag-db-"));
    cleanupDirs.push(tmp);
    const db = new HubDatabase(path.join(tmp, "db.sqlite"));
    const ev = db.recordDiagnostic({
      category: "connector",
      level: "error",
      name: "google_exchange",
      message: "OAuth failed",
      metadata: {
        access_token: ["synth", "oauth", "sample"].join("."),
        provider: "google_workspace",
      },
    });
    expect(ev.metadata?.access_token).toBe("[REDACTED]");
    expect(ev.metadata?.provider).toBe("google_workspace");
    const q = db.queryDiagnostics({ category: "connector", level: "error" });
    expect(q.total).toBe(1);
    db.close();
  });

  it("exposes ui_show_image & ui_show_card MCP tools, persists rich_blocks on messages, and guards SSRF/XSS URLs", async () => {
    const tmp = fs.mkdtempSync(path.join(os.tmpdir(), "ruzu-visual-test-"));
    cleanupDirs.push(tmp);
    const mockAcp = path.join(tmp, "mock-acp.mjs");
    writeDiagMockAcp(mockAcp);
    const wsDir = path.join(tmp, "workspace");
    fs.mkdirSync(wsDir, { recursive: true });
    // Minimal 1x1 valid PNG
    const tinyPng = Buffer.from(
      "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mNk+A8AAQUBAScY42YAAAAASUVORK5CYII=",
      "base64"
    );
    fs.writeFileSync(path.join(wsDir, "chart.png"), tinyPng);

    const server = await createHubServer({
      port: 0,
      host: "127.0.0.1",
      dbPath: path.join(tmp, "hub.sqlite"),
      workspaceDir: wsDir,
      authMode: "token",
      authToken: "visual-test-bearer",
      acpCommand: process.execPath,
      acpArgs: [mockAcp],
      captureBrowserScreenshot: async () => Buffer.from([0xff, 0xd8, 0xff, 0xd9]),
    });
    activeServers.push(server);

    const base = `http://127.0.0.1:${server.port}`;
    const internalHeaders = { "Content-Type": "application/json" };

    // 1. Verify visual tools are listed
    const toolsRes = await fetch(`${base}/internal/connectors/tools`);
    const toolsData = (await toolsRes.json()) as { tools: Array<{ name: string }> };
    expect(toolsData.tools.some((t) => t.name === "ui_show_image")).toBe(true);
    expect(toolsData.tools.some((t) => t.name === "ui_show_card")).toBe(true);

    // 2. Show workspace PNG image
    const imgRes = await fetch(`${base}/internal/connectors/call`, {
      method: "POST",
      headers: internalHeaders,
      body: JSON.stringify({
        name: "ui_show_image",
        arguments: { filePath: "chart.png", title: "Graphique ventes", caption: "T4 2026" },
      }),
    });
    expect(imgRes.status).toBe(200);
    const imgJson = (await imgRes.json()) as { ok: boolean; block: { kind: string; imageUrl: string } };
    expect(imgJson.ok).toBe(true);
    expect(imgJson.block.kind).toBe("image");
    expect(imgJson.block.imageUrl).toContain("/api/artifacts/");

    // 3. Capture browser image
    const capRes = await fetch(`${base}/internal/connectors/call`, {
      method: "POST",
      headers: internalHeaders,
      body: JSON.stringify({
        name: "ui_show_image",
        arguments: { captureBrowser: true, title: "Page live" },
      }),
    });
    expect(capRes.status).toBe(200);
    const capJson = (await capRes.json()) as { ok: boolean; block: { openBrowser?: boolean } };
    expect(capJson.block.openBrowser).toBe(true);

    // 4. Reject private SSRF image URL
    const ssrfRes = await fetch(`${base}/internal/connectors/call`, {
      method: "POST",
      headers: internalHeaders,
      body: JSON.stringify({
        name: "ui_show_image",
        arguments: { url: "http://127.0.0.1:8787/secret.png" },
      }),
    });
    expect(ssrfRes.status).toBeGreaterThanOrEqual(400);

    // 5. Show rich chart & card (and verify javascript: actionUrl is stripped)
    const cardRes = await fetch(`${base}/internal/connectors/call`, {
      method: "POST",
      headers: internalHeaders,
      body: JSON.stringify({
        name: "ui_show_card",
        arguments: {
          kind: "chart",
          title: "Dépenses mensuelles",
          chartType: "bar",
          unit: "€",
          actionUrl: "javascript:alert(1)",
          openBrowser: true,
          series: [
            { label: "Oct", value: 120, color: "positive" },
            { label: "Nov", value: 185, color: "accent" },
          ],
        },
      }),
    });
    expect(cardRes.status).toBe(200);
    const cardJson = (await cardRes.json()) as { ok: boolean; block: { kind: string; actionUrl?: string; series?: unknown[] } };
    expect(cardJson.ok).toBe(true);
    expect(cardJson.block.kind).toBe("chart");
    expect(cardJson.block.actionUrl).toBeUndefined();
    expect(cardJson.block.series?.length).toBe(2);
  });

  it("paginates GET /api/messages backward with before cursor, limit, hasMore and nextBeforeId", async () => {
    const tmp = fs.mkdtempSync(path.join(os.tmpdir(), "ruzu-pagination-test-"));
    cleanupDirs.push(tmp);
    const dbPath = path.join(tmp, "hub.sqlite");
    const seedDb = new HubDatabase(dbPath);
    const createdIds: number[] = [];
    for (let i = 1; i <= 7; i += 1) {
      const m = seedDb.addMessage({
        threadId: "main",
        role: i % 2 === 1 ? "user" : "assistant",
        text: `Message numéro ${i}`,
      });
      createdIds.push(m.id);
    }
    seedDb.close();

    const mockAcp = path.join(tmp, "mock-acp.mjs");
    writeDiagMockAcp(mockAcp);
    const server = await createHubServer({
      port: 0,
      host: "127.0.0.1",
      dbPath,
      workspaceDir: path.join(tmp, "workspace"),
      authMode: "token",
      authToken: "pagination-test-bearer",
      acpCommand: process.execPath,
      acpArgs: [mockAcp],
    });
    activeServers.push(server);

    const base = `http://127.0.0.1:${server.port}`;
    const headers = { Authorization: "Bearer pagination-test-bearer" };

    // Page 1: newest 3 -> [5, 6, 7]
    const p1Res = await fetch(`${base}/api/messages?threadId=main&limit=3`, { headers });
    expect(p1Res.status).toBe(200);
    const p1 = (await p1Res.json()) as {
      messages: Array<{ id: number; text: string }>;
      hasMore: boolean;
      nextBeforeId: number | null;
    };
    expect(p1.messages.map((m) => m.id)).toEqual(createdIds.slice(4, 7));
    expect(p1.hasMore).toBe(true);
    expect(p1.nextBeforeId).toBe(createdIds[4]);

    // Page 2: older 3 before id[4] -> [2, 3, 4]
    const p2Res = await fetch(
      `${base}/api/messages?threadId=main&limit=3&before=${p1.nextBeforeId}`,
      { headers }
    );
    expect(p2Res.status).toBe(200);
    const p2 = (await p2Res.json()) as {
      messages: Array<{ id: number; text: string }>;
      hasMore: boolean;
      nextBeforeId: number | null;
    };
    expect(p2.messages.map((m) => m.id)).toEqual(createdIds.slice(1, 4));
    expect(p2.hasMore).toBe(true);
    expect(p2.nextBeforeId).toBe(createdIds[1]);

    // Page 3: remaining 1 before id[1] -> [1], hasMore = false
    const p3Res = await fetch(
      `${base}/api/messages?threadId=main&limit=3&before=${p2.nextBeforeId}`,
      { headers }
    );
    expect(p3Res.status).toBe(200);
    const p3 = (await p3Res.json()) as {
      messages: Array<{ id: number; text: string }>;
      hasMore: boolean;
      nextBeforeId: number | null;
    };
    expect(p3.messages.map((m) => m.id)).toEqual(createdIds.slice(0, 1));
    expect(p3.hasMore).toBe(false);
    expect(p3.nextBeforeId).toBeNull();
  });
});
