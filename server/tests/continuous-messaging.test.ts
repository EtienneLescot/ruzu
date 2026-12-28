import fs from "node:fs";
import os from "node:os";
import path from "node:path";
import { afterEach, describe, expect, it } from "vitest";
import { WebSocket } from "ws";
import { createHubServer, type HubServerHandle } from "../src/index.js";

/**
 * Generates a configurable mock ACP process script that simulates:
 * - "meta_steering": advertises `_meta.steering.supported = true` (codex-acp / claude-agent-acp / newer opencode acp)
 * - "concurrent_prompt": emulates `agy acp` 1.5+ concurrent `session/prompt` mid-turn injection
 * - "none": legacy/non-steering ACP adapter (1 prompt at a time, rejects concurrent prompts with -32600)
 */
function writeMockAcpScript(
  dir: string,
  mode: "meta_steering" | "concurrent_prompt" | "concurrent_prompt_handoff" | "none",
  opts?: { turnDelayMs?: number; rejectSteerCode?: number; logFile?: string }
): string {
  const scriptPath = path.join(dir, `mock-acp-${mode}-${Date.now()}-${Math.random().toString(36).slice(2, 6)}.mjs`);
  const turnDelayMs = opts?.turnDelayMs ?? 300;
  const rejectSteerCode = opts?.rejectSteerCode ?? 0;
  const logFile = opts?.logFile ?? "";

  fs.writeFileSync(
    scriptPath,
    `
import fs from "node:fs";
import readline from "node:readline";

const MODE = ${JSON.stringify(mode)};
const TURN_DELAY_MS = ${turnDelayMs};
const REJECT_STEER_CODE = ${rejectSteerCode};
const LOG_FILE = ${JSON.stringify(logFile)};

function logEvent(entry) {
  if (!LOG_FILE) return;
  fs.appendFileSync(LOG_FILE, JSON.stringify({ ts: Date.now(), ...entry }) + "\\n");
}

function send(obj) {
  process.stdout.write(JSON.stringify(obj) + "\\n");
}

const rl = readline.createInterface({ input: process.stdin });
let activeTurn = null;
let sessionSeq = 0;

rl.on("line", (line) => {
  if (!line.trim()) return;
  const msg = JSON.parse(line);
  logEvent({ method: msg.method, id: msg.id, params: msg.params });

  if (msg.method === "initialize") {
    const result = {
      protocolVersion: 1,
      ...(MODE === "meta_steering" ? { _meta: { steering: { supported: true } } } : {}),
    };
    send({ jsonrpc: "2.0", id: msg.id, result });
    return;
  }

  if (msg.method === "session/new") {
    sessionSeq += 1;
    send({ jsonrpc: "2.0", id: msg.id, result: { sessionId: "sess-" + sessionSeq } });
    return;
  }

  if (msg.method === "session/load") {
    send({ jsonrpc: "2.0", id: msg.id, result: {} });
    return;
  }

  if (msg.method === "_session/steering") {
    if (REJECT_STEER_CODE) {
      send({
        jsonrpc: "2.0",
        id: msg.id,
        error: { code: REJECT_STEER_CODE, message: "Mock steering rejection " + REJECT_STEER_CODE },
      });
      return;
    }
    if (!activeTurn) {
      send({ jsonrpc: "2.0", id: msg.id, result: { outcome: "promptRequired" } });
      return;
    }
    const steerText = msg.params?.prompt?.[0]?.text || "";
    activeTurn.steered.push(steerText);
    send({ jsonrpc: "2.0", id: msg.id, result: { outcome: "injected" } });
    return;
  }

  if (msg.method === "session/cancel") {
    if (activeTurn) {
      clearTimeout(activeTurn.timer);
      const t = activeTurn;
      activeTurn = null;
      send({
        jsonrpc: "2.0",
        method: "session/update",
        params: {
          sessionId: t.sid,
          update: { sessionUpdate: "agent_message_chunk", content: { type: "text", text: "Interrompu." } },
        },
      });
      send({ jsonrpc: "2.0", id: t.id, result: { stopReason: "cancelled" } });
    }
    return;
  }

  if (msg.method === "session/prompt") {
    const sid = msg.params?.sessionId;
    const promptText = msg.params?.prompt?.[0]?.text || "";

    if (activeTurn && activeTurn.sid === sid) {
      if (MODE === "concurrent_prompt" || MODE === "concurrent_prompt_handoff") {
        if (REJECT_STEER_CODE) {
          send({
            jsonrpc: "2.0",
            id: msg.id,
            error: { code: REJECT_STEER_CODE, message: "Can't add prompt waiting for permission" },
          });
          return;
        }
        activeTurn.steered.push(promptText);
        if (MODE === "concurrent_prompt_handoff") {
          // Exact agy acp 1.6.4 wire behavior: immediately resolve the previous session/prompt ID
          // (~15ms) and transfer live stream & final completion ownership to the newer request ID!
          const previousId = activeTurn.id;
          activeTurn.id = msg.id;
          setTimeout(() => {
            send({ jsonrpc: "2.0", id: previousId, result: { stopReason: "end_turn" } });
          }, 15);
          return;
        }
        // Ack once active turn finishes
        activeTurn.concurrentIds.push(msg.id);
        return;
      }
      send({
        jsonrpc: "2.0",
        id: msg.id,
        error: { code: -32600, message: "Session already has an active prompt in progress" },
      });
      return;
    }

    const turn = { id: msg.id, sid, text: promptText, steered: [], concurrentIds: [], timer: null };
    activeTurn = turn;
    if (MODE === "concurrent_prompt_handoff") {
      // Emit only a tool call before steering arrives (zero text yet -> would produce '(Aucune réponse texte)' if handoff breaks)
      send({
        jsonrpc: "2.0",
        method: "session/update",
        params: {
          sessionId: sid,
          update: {
            sessionUpdate: "tool_call",
            toolCallId: "t-amz-1",
            title: "browser_navigate",
            status: "running",
          },
        },
      });
    } else {
      send({
        jsonrpc: "2.0",
        method: "session/update",
        params: {
          sessionId: sid,
          update: { sessionUpdate: "agent_message_chunk", content: { type: "text", text: "Début: " } },
        },
      });
    }

    turn.timer = setTimeout(() => {
      if (activeTurn !== turn) return;
      activeTurn = null;
      const steeredSuffix = turn.steered.length ? " | STEERED=" + turn.steered.join(" + ") : "";
      if (MODE === "concurrent_prompt_handoff") {
        send({
          jsonrpc: "2.0",
          method: "session/update",
          params: {
            sessionId: sid,
            update: {
              sessionUpdate: "agent_message_chunk",
              content: { type: "text", text: "Partie 1 (" + turn.text.slice(-120) + ")." },
            },
          },
        });
        send({
          jsonrpc: "2.0",
          method: "session/update",
          params: { sessionId: sid, update: { sessionUpdate: "usage_update" } },
        });
        send({
          jsonrpc: "2.0",
          method: "session/update",
          params: {
            sessionId: sid,
            update: {
              sessionUpdate: "agent_message_chunk",
              content: { type: "text", text: "Suite" + steeredSuffix },
            },
          },
        });
        send({ jsonrpc: "2.0", id: turn.id, result: { stopReason: "end_turn" } });
        return;
      }
      send({
        jsonrpc: "2.0",
        method: "session/update",
        params: {
          sessionId: sid,
          update: {
            sessionUpdate: "agent_message_chunk",
            content: { type: "text", text: "OK(" + turn.text.slice(-350) + ")" + steeredSuffix },
          },
        },
      });
      send({ jsonrpc: "2.0", id: turn.id, result: { stopReason: "end_turn" } });
      for (const cid of turn.concurrentIds) {
        send({ jsonrpc: "2.0", id: cid, result: { stopReason: "end_turn" } });
      }
    }, TURN_DELAY_MS);
  }
});
`,
    "utf8"
  );
  return scriptPath;
}

function waitForWsEvent(
  events: Array<Record<string, unknown>>,
  predicate: (e: Record<string, unknown>) => boolean,
  timeoutMs = 5000
): Promise<Record<string, unknown>> {
  const existing = events.find(predicate);
  if (existing) return Promise.resolve(existing);
  return new Promise((resolve, reject) => {
    const start = Date.now();
    const interval = setInterval(() => {
      const hit = events.find(predicate);
      if (hit) {
        clearInterval(interval);
        resolve(hit);
      } else if (Date.now() - start > timeoutMs) {
        clearInterval(interval);
        reject(new Error(`Timeout waiting for WS event. Seen: ${events.map((e) => e.type).join(", ")}`));
      }
    }, 20);
  });
}

describe("Continuous non-blocking messaging & capability-aware ACP steering", () => {
  const handles: HubServerHandle[] = [];
  const sockets: WebSocket[] = [];
  const tempDirs: string[] = [];

  afterEach(async () => {
    while (sockets.length) {
      const s = sockets.pop()!;
      try {
        s.terminate();
      } catch {}
    }
    while (handles.length) {
      const h = handles.pop()!;
      await h.close();
    }
    while (tempDirs.length) {
      const d = tempDirs.pop()!;
      try {
        fs.rmSync(d, { recursive: true, force: true, maxRetries: 5, retryDelay: 50 });
      } catch {}
    }
  });

  async function bootHub(
    mode: "meta_steering" | "concurrent_prompt" | "concurrent_prompt_handoff" | "none",
    opts?: { turnDelayMs?: number; rejectSteerCode?: number; idleDebounceMs?: number; steerAckWindowMs?: number }
  ) {
    const tmpDir = fs.mkdtempSync(path.join(os.tmpdir(), "ruzu-cont-"));
    tempDirs.push(tmpDir);
    const logFile = path.join(tmpDir, "acp-events.jsonl");
    const mockScript = writeMockAcpScript(tmpDir, mode, {
      turnDelayMs: opts?.turnDelayMs ?? 350,
      rejectSteerCode: opts?.rejectSteerCode ?? 0,
      logFile,
    });
    const publicDir = path.join(tmpDir, "public");
    fs.mkdirSync(publicDir, { recursive: true });
    fs.writeFileSync(path.join(publicDir, "index.html"), "<html></html>");

    // For `concurrent_prompt` mode, emulate `agy` engine detection (activeEngineId defaults to "agy");
    // for `none` mode, force a non-agy engine id by passing RUZU_AGY_CONCURRENT_STEER=false cleanly via env or custom engine.
    const prevSkipWarmup = process.env.AGY_SKIP_WARMUP;
    process.env.AGY_SKIP_WARMUP = "1";
    const prevFlag = process.env.RUZU_AGY_CONCURRENT_STEER;
    if (mode === "none") {
      process.env.RUZU_AGY_CONCURRENT_STEER = "false";
    } else {
      process.env.RUZU_AGY_CONCURRENT_STEER = "true";
    }

    const hub = await createHubServer({
      port: 0,
      host: "127.0.0.1",
      dbPath: path.join(tmpDir, "test.sqlite"),
      publicDir,
      workspaceDir: tmpDir,
      acpCommand: process.execPath,
      acpArgs: [mockScript],
      authMode: "tailnet",
      idleDebounceMs: opts?.idleDebounceMs ?? 0,
      steerAckWindowMs: opts?.steerAckWindowMs ?? 60,
    });

    handles.push(hub);
    try {
      await hub.acp.ensureReady("main");
    } finally {
      if (prevFlag === undefined) delete process.env.RUZU_AGY_CONCURRENT_STEER;
      else process.env.RUZU_AGY_CONCURRENT_STEER = prevFlag;
      if (prevSkipWarmup === undefined) delete process.env.AGY_SKIP_WARMUP;
      else process.env.AGY_SKIP_WARMUP = prevSkipWarmup;
    }

    const base = `http://127.0.0.1:${hub.port}`;
    const wsEvents: Array<Record<string, unknown>> = [];
    const ws = new WebSocket(`ws://127.0.0.1:${hub.port}/ws`);
    sockets.push(ws);
    ws.on("message", (buf) => {
      try {
        wsEvents.push(JSON.parse(buf.toString("utf8")) as Record<string, unknown>);
      } catch {}
    });
    await new Promise<void>((resolve, reject) => {
      ws.on("open", () => resolve());
      ws.on("error", reject);
    });
    await waitForWsEvent(wsEvents, (e) => e.type === "ready");

    const readLog = () =>
      fs.existsSync(logFile)
        ? fs
            .readFileSync(logFile, "utf8")
            .trim()
            .split("\n")
            .filter(Boolean)
            .map((l) => JSON.parse(l) as { method?: string; params?: Record<string, unknown> })
        : [];

    return { hub, base, ws, wsEvents, readLog };
  }

  it("returns 202 Accepted immediately, deduplicates clientMessageId, and exposes activeRun snapshot", async () => {
    const { base, ws, wsEvents } = await bootHub("meta_steering", { turnDelayMs: 350 });

    const t0 = Date.now();
    const res1 = await fetch(`${base}/api/messages`, {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ text: "Analyse mes factures", clientMessageId: "cid-dedup-1", async: true }),
    });
    const elapsed = Date.now() - t0;
    expect(res1.status).toBe(202);
    expect(elapsed).toBeLessThan(250);
    const body1 = (await res1.json()) as {
      accepted: boolean;
      delivery: string;
      userMessage: { id: number; client_message_id: string };
      steeringCapability: string;
    };
    expect(body1.accepted).toBe(true);
    expect(body1.delivery).toBe("started");
    expect(body1.steeringCapability).toBe("meta_steering");

    // Duplicate retry with identical clientMessageId must NOT trigger a second prompt
    const resDup = await fetch(`${base}/api/messages`, {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ text: "Analyse mes factures", clientMessageId: "cid-dedup-1", async: true }),
    });
    expect(resDup.status).toBe(202);
    const bodyDup = (await resDup.json()) as { deduplicated?: boolean; userMessage: { id: number } };
    expect(bodyDup.deduplicated).toBe(true);
    expect(bodyDup.userMessage.id).toBe(body1.userMessage.id);

    // GET /api/messages returns live activeRun while streaming
    const snapRes = await fetch(`${base}/api/messages?threadId=main`);
    const snap = (await snapRes.json()) as {
      activeRun: { runId: string } | null;
      steeringCapability: string;
    };
    expect(snap.activeRun).not.toBeNull();
    expect(snap.steeringCapability).toBe("meta_steering");

    await waitForWsEvent(wsEvents, (e) => e.type === "chat:done");
    ws.close();
  });

  it("uses native _session/steering automatically when adapter advertises _meta.steering.supported=true without cancelling", async () => {
    const { base, ws, wsEvents, readLog } = await bootHub("meta_steering", { turnDelayMs: 400 });

    const r1 = await fetch(`${base}/api/messages`, {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ text: "Cherche un vol lundi", clientMessageId: "m1", async: true }),
    });
    expect(r1.status).toBe(202);
    await waitForWsEvent(wsEvents, (e) => e.type === "chat:delta");

    // Mid-turn follow-up -> steered natively via _session/steering!
    const r2 = await fetch(`${base}/api/messages`, {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ text: "Plutôt mardi matin", clientMessageId: "m2", async: true }),
    });
    expect(r2.status).toBe(202);
    const b2 = (await r2.json()) as { delivery: string; userMessage: { delivery_status: string } };
    expect(b2.delivery).toBe("steered");
    expect(b2.userMessage.delivery_status).toBe("steered");

    const done = await waitForWsEvent(wsEvents, (e) => e.type === "chat:done");
    const doneMsg = done.message as { text: string };
    expect(doneMsg.text).toContain("STEERED=Plutôt mardi matin");

    const methods = readLog().map((e) => e.method);
    expect(methods).toContain("_session/steering");
    expect(methods).not.toContain("session/cancel");
    ws.close();
  });

  it("uses concurrent session/prompt steering on agy acp and falls back safely to queue on -32603", async () => {
    // 1. Happy path concurrent_prompt steering
    const okCtx = await bootHub("concurrent_prompt", { turnDelayMs: 400, steerAckWindowMs: 50 });
    await fetch(`${okCtx.base}/api/messages`, {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ text: "Tâche AGY 1", async: true }),
    });
    await waitForWsEvent(okCtx.wsEvents, (e) => e.type === "chat:delta");

    const steerRes = await fetch(`${okCtx.base}/api/messages`, {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ text: "Précision AGY en vol", async: true }),
    });
    const steerBody = (await steerRes.json()) as { delivery: string };
    expect(steerBody.delivery).toBe("steered");

    const done = await waitForWsEvent(okCtx.wsEvents, (e) => e.type === "chat:done");
    expect((done.message as { text: string }).text).toContain("STEERED=Précision AGY en vol");
    okCtx.ws.close();

    // 2. Rejection with -32603 (permission/question waiting) -> safely held without losing message!
    const blockedCtx = await bootHub("concurrent_prompt", {
      turnDelayMs: 350,
      rejectSteerCode: -32603,
      steerAckWindowMs: 80,
    });
    await fetch(`${blockedCtx.base}/api/messages`, {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ text: "Tâche AGY bloquée", async: true }),
    });
    await waitForWsEvent(blockedCtx.wsEvents, (e) => e.type === "chat:delta");

    const blockedRes = await fetch(`${blockedCtx.base}/api/messages`, {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ text: "Message pendant attente", async: true }),
    });
    const blockedBody = (await blockedRes.json()) as { delivery: string; queueId?: string };
    expect(blockedBody.delivery).toBe("held_approval");
    expect(blockedBody.queueId).toBeTruthy();
    blockedCtx.ws.close();
  });

  it("keeps streaming attached across chained agy acp concurrent session/prompt handoffs without empty reply", async () => {
    const ctx = await bootHub("concurrent_prompt_handoff", { turnDelayMs: 450, steerAckWindowMs: 60 });

    const r1 = await fetch(`${ctx.base}/api/messages`, {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ text: "Cherche 2 hubs USB-C HDMI", clientMessageId: "h-1", async: true }),
    });
    expect(r1.status).toBe(202);
    await waitForWsEvent(ctx.wsEvents, (e) => e.type === "chat:tool");

    // 2nd message triggers immediate early resolution of prompt #1 (15ms) while stream transfers to prompt #2
    const r2 = await fetch(`${ctx.base}/api/messages`, {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ text: "Ajoute aussi clavier et souris", clientMessageId: "h-2", async: true }),
    });
    const b2 = (await r2.json()) as { delivery: string };
    expect(b2.delivery).toBe("steered");

    // 3rd chained message triggers immediate early resolution of prompt #2 -> stream transfers to prompt #3
    const r3 = await fetch(`${ctx.base}/api/messages`, {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ text: "Avec switchs Everglide Oreo", clientMessageId: "h-3", async: true }),
    });
    const b3 = (await r3.json()) as { delivery: string };
    expect(b3.delivery).toBe("steered");

    const done = await waitForWsEvent(ctx.wsEvents, (e) => e.type === "chat:done", 6000);
    const doneMsg = done.message as { text: string };
    expect(doneMsg.text).not.toContain("(Aucune réponse texte)");
    expect(doneMsg.text).toContain("Partie 1");
    expect(doneMsg.text).toContain("\n\nSuite | STEERED=Ajoute aussi clavier et souris + Avec switchs Everglide Oreo");

    // Confirm only 1 final assistant message was persisted (no premature empty assistant bubble!)
    const assistantMessages = ctx.hub.db.listMessages("main", 20).filter((m) => m.role === "assistant");
    expect(assistantMessages).toHaveLength(1);
    ctx.ws.close();
  });

  it("uses non-destructive collect queue on non-steering adapters (and on images), coalescing burst messages without session/cancel", async () => {
    const { base, ws, wsEvents, readLog } = await bootHub("none", { turnDelayMs: 350 });

    await fetch(`${base}/api/messages`, {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ text: "Tour principal", async: true }),
    });
    await waitForWsEvent(wsEvents, (e) => e.type === "chat:delta");

    // Two follow-ups while busy -> queued (NOT cancelled!)
    const q1 = await (
      await fetch(`${base}/api/messages`, {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ text: "Ajoute du lait", clientMessageId: "q-1", async: true }),
      })
    ).json();
    const q2 = await (
      await fetch(`${base}/api/messages`, {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ text: "Et du pain aussi", clientMessageId: "q-2", async: true }),
      })
    ).json();

    expect((q1 as { delivery: string; queuePosition: number }).delivery).toBe("queued");
    expect((q1 as { queuePosition: number }).queuePosition).toBe(1);
    expect((q2 as { delivery: string; queuePosition: number }).delivery).toBe("queued");
    expect((q2 as { queuePosition: number }).queuePosition).toBe(2);

    // Wait for BOTH turns to complete (1st turn + coalesced 2nd turn)
    await waitForWsEvent(
      wsEvents,
      () => wsEvents.filter((e) => e.type === "chat:done").length >= 2,
      6000
    );

    const doneMsgs = wsEvents
      .filter((e) => e.type === "chat:done")
      .map((e) => (e.message as { text: string }).text);
    expect(doneMsgs[1]).toContain("#1 : Ajoute du lait");
    expect(doneMsgs[1]).toContain("#2 : Et du pain aussi");

    // Verify NO destructive session/cancel was ever sent
    const methods = readLog().map((e) => e.method);
    expect(methods).not.toContain("session/cancel");

    // Verify user messages were NOT duplicated in SQLite
    const listRes = await fetch(`${base}/api/messages?threadId=main`);
    const listData = (await listRes.json()) as { messages: Array<{ role: string; text: string }> };
    const userMsgs = listData.messages.filter((m) => m.role === "user");
    expect(userMsgs.map((m) => m.text)).toEqual(["Tour principal", "Ajoute du lait", "Et du pain aussi"]);
    ws.close();
  });

  it("triggers immediate session/cancel on explicit stop phrases ('stop' / 'laisse tomber') and clears queue", async () => {
    const { base, ws, wsEvents, readLog } = await bootHub("none", { turnDelayMs: 800 });

    await fetch(`${base}/api/messages`, {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ text: "Longue recherche", async: true }),
    });
    await waitForWsEvent(wsEvents, (e) => e.type === "chat:delta");

    // Queue a message first
    await fetch(`${base}/api/messages`, {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ text: "Message en attente", async: true }),
    });

    // Explicit stop phrase cancels immediately and clears pending queue
    const stopRes = await fetch(`${base}/api/messages`, {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ text: "laisse tomber !", async: true }),
    });
    const stopBody = (await stopRes.json()) as { delivery: string };
    expect(stopBody.delivery).toBe("cancelled");

    await waitForWsEvent(wsEvents, (e) => e.type === "chat:done");
    const methods = readLog().map((e) => e.method);
    expect(methods).toContain("session/cancel");

    const qRes = await (await fetch(`${base}/api/messages/queue?threadId=main`)).json();
    expect((qRes as { items: unknown[] }).items).toHaveLength(0);
    ws.close();
  });

  it("supports 1-tap Prioritize (cancels active run and dispatches queued item immediately) and Cancel queued item", async () => {
    const { base, ws, wsEvents, readLog } = await bootHub("none", { turnDelayMs: 900 });

    await fetch(`${base}/api/messages`, {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ text: "Tâche lente", async: true }),
    });
    await waitForWsEvent(wsEvents, (e) => e.type === "chat:delta");

    const qDrop = (await (
      await fetch(`${base}/api/messages`, {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ text: "À supprimer", async: true }),
      })
    ).json()) as { queueId: string };

    const qUrgent = (await (
      await fetch(`${base}/api/messages`, {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ text: "Urgent prioritaire", async: true }),
      })
    ).json()) as { queueId: string };

    // Remove the first queued item
    const delRes = await fetch(`${base}/api/messages/queue/${qDrop.queueId}`, { method: "DELETE" });
    expect(delRes.ok).toBe(true);

    // Prioritize the second queued item -> interrupts active turn and runs Urgent immediately
    const prioRes = await fetch(`${base}/api/messages/queue/${qUrgent.queueId}/prioritize`, { method: "POST" });
    expect(prioRes.ok).toBe(true);

    await waitForWsEvent(
      wsEvents,
      () => wsEvents.filter((e) => e.type === "chat:done").length >= 2,
      6000
    );

    const doneTexts = wsEvents
      .filter((e) => e.type === "chat:done")
      .map((e) => (e.message as { text: string }).text);
    expect(doneTexts[0]).toContain("Interrompu.");
    expect(doneTexts[1]).toContain("Urgent prioritaire");
    expect(doneTexts[1]).not.toContain("À supprimer");
    expect(readLog().map((e) => e.method)).toContain("session/cancel");
    ws.close();
  });

  it("holds messages safely while a Sentinel/Vault approval is pending and flushes them once resolved", async () => {
    const { hub, base, ws, wsEvents } = await bootHub("meta_steering", { turnDelayMs: 600 });

    await fetch(`${base}/api/messages`, {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ text: "Envoie l'email", async: true }),
    });
    await waitForWsEvent(wsEvents, (e) => e.type === "chat:delta");

    // Simulate an active pending Sentinel/Vault choice approval
    const approvalPromise = hub.vault.requestChoice({
      title: "Valider l'envoi",
      message: "Confirmation Sentinel",
      options: [
        { id: "send", label: "Envoyer" },
        { id: "draft", label: "Brouillon" },
      ],
    });
    const pendingList = hub.vault.listPendingApprovals();
    expect(pendingList.length).toBe(1);

    // User types a message while Sentinel card is open -> MUST be held_approval (not steered!)
    const heldRes = await fetch(`${base}/api/messages`, {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ text: "Mets aussi Paul en copie", clientMessageId: "held-1", async: true }),
    });
    const heldBody = (await heldRes.json()) as { delivery: string; queueId: string };
    expect(heldBody.delivery).toBe("held_approval");

    // Resolve the Sentinel approval -> held message is automatically flushed via native steering!
    hub.vault.submitChoice(pendingList[0].id, "send");
    await approvalPromise;

    await waitForWsEvent(
      wsEvents,
      (e) => e.type === "chat:delivery" && e.clientMessageId === "held-1" && e.delivery === "steered"
    );

    const done = await waitForWsEvent(wsEvents, (e) => e.type === "chat:done");
    expect((done.message as { text: string }).text).toContain("STEERED=Mets aussi Paul en copie");
    ws.close();
  });

  it("coalesces rapid burst messages sent while idle using the micro-debounce window into 1 single prompt", async () => {
    const { base, ws, wsEvents, readLog } = await bootHub("none", {
      turnDelayMs: 120,
      idleDebounceMs: 140,
    });

    const r1 = await fetch(`${base}/api/messages`, {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ text: "Regarde mes mails", async: true }),
    });
    expect(r1.status).toBe(202);

    // Second bubble arrives 30ms later (inside the 140ms debounce window)
    await new Promise((r) => setTimeout(r, 30));
    const r2 = await fetch(`${base}/api/messages`, {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ text: "surtout celui de Marc", async: true }),
    });
    expect(r2.status).toBe(202);
    const b2 = (await r2.json()) as { delivery: string };
    expect(b2.delivery).toBe("steered");

    const done = await waitForWsEvent(wsEvents, (e) => e.type === "chat:done");
    const doneText = (done.message as { text: string }).text;
    expect(doneText).toContain("#1 : Regarde mes mails");
    expect(doneText).toContain("#2 : surtout celui de Marc");

    // Only ONE session/prompt RPC was sent!
    const promptCalls = readLog().filter((e) => e.method === "session/prompt");
    expect(promptCalls).toHaveLength(1);
    ws.close();
  });

  it("prioritizes live user messages ahead of queued background routines/watchers", async () => {
    const { hub, ws } = await bootHub("none", { turnDelayMs: 120 });

    const completionOrder: string[] = [];
    // Start a first background task so the lane is occupied
    const bg1 = hub.acp
      .prompt({ text: "BG_1", threadId: "main", priority: "background" })
      .then(() => completionOrder.push("BG_1"));
    // Enqueue a second background watcher while BG_1 is active
    const bg2 = hub.acp
      .prompt({ text: "BG_2", threadId: "main", priority: "background" })
      .then(() => completionOrder.push("BG_2"));
    // Enqueue a live user prompt AFTER BG_2 -> must jump ahead of BG_2!
    const user1 = hub.acp
      .prompt({ text: "USER_LIVE", threadId: "main", priority: "user" })
      .then(() => completionOrder.push("USER_LIVE"));

    await Promise.all([bg1, bg2, user1]);
    expect(completionOrder).toEqual(["BG_1", "USER_LIVE", "BG_2"]);
    ws.close();
  });

  it("falls back to safe collect queue (without cancel) when user sends an image mid-turn even on a steering-enabled engine", async () => {
    const { base, ws, wsEvents, readLog } = await bootHub("meta_steering", { turnDelayMs: 300 });

    await fetch(`${base}/api/messages`, {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ text: "Tour texte initial", async: true }),
    });
    await waitForWsEvent(wsEvents, (e) => e.type === "chat:delta");

    // Image attachment during active turn -> cannot steer binary image block -> safe queue
    const imgRes = await fetch(`${base}/api/messages`, {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({
        text: "Regarde cette capture",
        images: [{ data: "iVBORw0KGgo=", mimeType: "image/png" }],
        async: true,
      }),
    });
    expect(imgRes.status).toBe(202);
    const imgBody = (await imgRes.json()) as { delivery: string; queueId: string };
    expect(imgBody.delivery).toBe("queued");
    expect(imgBody.queueId).toBeTruthy();

    await waitForWsEvent(
      wsEvents,
      () => wsEvents.filter((e) => e.type === "chat:done").length >= 2,
      6000
    );

    const methods = readLog().map((e) => e.method);
    expect(methods).not.toContain("_session/steering");
    expect(methods).not.toContain("session/cancel");
    ws.close();
  });
});
