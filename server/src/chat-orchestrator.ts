import crypto from "node:crypto";
import type { AcpClient, PromptResult, SteeringCapability } from "./acp-client.js";
import type {
  ChatMessage,
  HubDatabase,
  ImageAttachment,
  MessageDeliveryStatus,
  QueuedMessageRecord,
  ToolEventRecord,
} from "./db.js";
import { sendPushNotification, type SendPushOptions } from "./push.js";
import { isAcpAuthError } from "./engines.js";

export type DeliveryOutcome = "started" | "steered" | "queued" | "held_approval" | "cancelled";

export interface ChatAuthErrorRecovery {
  engineId: string;
  engineName: string;
  supportsOAuth: boolean;
  oauthLabel: string | null;
  envKeyName: string | null;
  recoveryMessage: string;
}

export interface ActiveRunSnapshot {
  runId: string;
  threadId: string;
  startedAt: number;
  text: string;
  thought: string;
  tools: ToolEventRecord[];
}

export interface AcceptMessageInput {
  text: string;
  displayText?: string;
  images?: ImageAttachment[];
  threadId?: string;
  clientMessageId?: string | null;
  async?: boolean;
}

export interface AcceptMessageResult {
  accepted: true;
  delivery: DeliveryOutcome;
  runId: string | null;
  userMessage: ChatMessage;
  assistantMessage?: ChatMessage;
  queueId?: string | null;
  queuePosition?: number;
  steeringCapability: SteeringCapability;
  deduplicated?: boolean;
}

export interface ChatOrchestratorOptions {
  cdpTarget: string;
  idleDebounceMs?: number;
  getActiveEngineId: () => string;
  hasPendingApproval: () => boolean;
  broadcast: (event: Record<string, unknown>) => void;
  onAuthError?: (engineId: string, errorMessage: string) => ChatAuthErrorRecovery | null;
  pushOptions?: SendPushOptions;
}

interface ActiveRunState {
  runId: string;
  threadId: string;
  startedAt: number;
  text: string;
  thought: string;
  tools: Map<string, ToolEventRecord>;
  suppressedByStop: boolean;
  prioritizedQueueId: string | null;
  promise: Promise<{ userMessage: ChatMessage; assistantMessage: ChatMessage }>;
}

interface IdleDebounceBucket {
  runId: string;
  threadId: string;
  entries: Array<{
    userMessage: ChatMessage;
    text: string;
    images: ImageAttachment[];
  }>;
  timer: NodeJS.Timeout;
  resolveTurn: (value: { userMessage: ChatMessage; assistantMessage: ChatMessage }) => void;
  rejectTurn: (err: Error) => void;
  turnPromise: Promise<{ userMessage: ChatMessage; assistantMessage: ChatMessage }>;
}

const EXPLICIT_STOP_RE =
  /^(?:stop|arr[êe]te(?:\s+tout)?|annule(?:\s+tout)?|laisse\s+tomber|oublie(?:\s+[çc]a)?|cancel|abort|never\s*mind|nevermind|stop\s+tout|stop\s+it)[\s!.?,…]*$/i;

export function isExplicitStopPhrase(text: string): boolean {
  const cleaned = (text || "").trim();
  if (!cleaned || cleaned.length > 40) return false;
  return EXPLICIT_STOP_RE.test(cleaned);
}

function coalesceQueuedPrompt(items: Array<{ text: string; images: ImageAttachment[] }>): {
  text: string;
  images: ImageAttachment[];
} {
  if (items.length === 1) {
    return { text: items[0].text, images: items[0].images };
  }
  const lines = [
    "[Messages envoyés par l'utilisateur pendant le tour précédent — traite-les ensemble dans l'ordre]",
    ...items.map((item, idx) => `#${idx + 1} : ${item.text}`),
  ];
  const images: ImageAttachment[] = [];
  for (const item of items) {
    for (const img of item.images) images.push(img);
  }
  return { text: lines.join("\n"), images };
}

export class ChatOrchestrator {
  private activeRuns = new Map<string, ActiveRunState>();
  private idleDebouncers = new Map<string, IdleDebounceBucket>();
  private readonly idleDebounceMs: number;

  constructor(
    private readonly db: HubDatabase,
    private readonly acp: AcpClient,
    private readonly opts: ChatOrchestratorOptions
  ) {
    const envVal = process.env.RUZU_IDLE_DEBOUNCE_MS;
    const envMs = envVal !== undefined ? Number(envVal) : NaN;
    this.idleDebounceMs =
      opts.idleDebounceMs !== undefined
        ? Math.max(0, opts.idleDebounceMs)
        : Number.isFinite(envMs) && envMs >= 0
          ? envMs
          : 350;
  }

  getActiveRun(threadId = "main"): ActiveRunSnapshot | null {
    const tid = (threadId || "main").trim() || "main";
    const active = this.activeRuns.get(tid);
    if (active) {
      return {
        runId: active.runId,
        threadId: active.threadId,
        startedAt: active.startedAt,
        text: active.text,
        thought: active.thought,
        tools: Array.from(active.tools.values()),
      };
    }
    const debounced = this.idleDebouncers.get(tid);
    if (debounced) {
      return {
        runId: debounced.runId,
        threadId: tid,
        startedAt: debounced.entries[0]?.userMessage.created_at ?? Date.now(),
        text: "",
        thought: "",
        tools: [],
      };
    }
    return null;
  }

  listQueued(threadId = "main"): QueuedMessageRecord[] {
    return this.db.listQueuedMessages(threadId);
  }

  private emitQueueUpdated(threadId: string): QueuedMessageRecord[] {
    const items = this.db.listQueuedMessages(threadId);
    this.opts.broadcast({
      type: "chat:queue_updated",
      threadId,
      items: items.map((item, idx) => ({
        id: item.id,
        threadId: item.threadId,
        messageId: item.messageId,
        clientMessageId: item.clientMessageId,
        text: item.text,
        status: item.status,
        position: idx + 1,
        createdAt: item.createdAt,
      })),
    });
    return items;
  }

  private emitDelivery(
    threadId: string,
    messageId: number,
    delivery: DeliveryOutcome | "sent",
    extra?: { clientMessageId?: string | null; runId?: string | null; queueId?: string | null; queuePosition?: number }
  ): void {
    this.opts.broadcast({
      type: "chat:delivery",
      threadId,
      messageId,
      delivery,
      ...(extra?.clientMessageId ? { clientMessageId: extra.clientMessageId } : {}),
      ...(extra?.runId ? { runId: extra.runId } : {}),
      ...(extra?.queueId ? { queueId: extra.queueId } : {}),
      ...(typeof extra?.queuePosition === "number" ? { queuePosition: extra.queuePosition } : {}),
    });
  }

  /**
   * Main non-blocking entry point for all incoming user messages (mobile, web, channels).
   * - When `async: true`: returns immediately (< 50ms) with delivery status while execution & events flow over WebSocket.
   * - When `async` is falsy (legacy clients / existing sync tests): executes and awaits the assistant reply.
   */
  async acceptMessage(input: AcceptMessageInput): Promise<AcceptMessageResult> {
    const threadId = (input.threadId || "main").trim() || "main";
    const text = (input.text || "").trim();
    const displayText = (input.displayText || text || "(Image envoyée)").trim();
    const images = input.images ?? [];
    const clientMessageId = input.clientMessageId?.trim() || null;
    const isAsync = Boolean(input.async);

    // 1. Idempotency check (clientMessageId deduplication — prevents network-retry double-texting)
    if (clientMessageId) {
      const existing = this.db.findMessageByClientId(threadId, clientMessageId);
      if (existing) {
        const active = this.activeRuns.get(threadId);
        const queued = this.db.listQueuedMessages(threadId);
        const qIdx = queued.findIndex((q) => q.messageId === existing.id);
        const status = (existing.delivery_status || "sent") as DeliveryOutcome | "sent";
        const delivery: DeliveryOutcome = status === "sent" ? "started" : status;
        return {
          accepted: true,
          delivery,
          runId: active?.runId ?? this.idleDebouncers.get(threadId)?.runId ?? null,
          userMessage: existing,
          ...(qIdx >= 0 ? { queueId: queued[qIdx].id, queuePosition: qIdx + 1 } : {}),
          steeringCapability: this.acp.steeringCapability,
          deduplicated: true,
        };
      }
    }

    // 2. Pending idle debounce burst (user rapid-fired multiple bubbles while agent was idle)
    const pendingBucket = this.idleDebouncers.get(threadId);
    if (pendingBucket) {
      if (isExplicitStopPhrase(text) && images.length === 0) {
        clearTimeout(pendingBucket.timer);
        this.idleDebouncers.delete(threadId);
        for (const entry of pendingBucket.entries) {
          this.db.updateMessageDeliveryStatus(entry.userMessage.id, "cancelled");
          this.emitDelivery(threadId, entry.userMessage.id, "cancelled", {
            clientMessageId: entry.userMessage.client_message_id,
            runId: pendingBucket.runId,
          });
        }
        const stopMsg = this.db.addMessage({
          threadId,
          role: "user",
          text: displayText,
          clientMessageId,
          deliveryStatus: "cancelled",
        });
        this.opts.broadcast({ type: "chat:user_message", threadId, message: stopMsg });
        this.opts.broadcast({ type: "chat:cancelled", runId: pendingBucket.runId, threadId });
        pendingBucket.rejectTurn(new Error("Turn cancelled before dispatch"));
        return {
          accepted: true,
          delivery: "cancelled",
          runId: pendingBucket.runId,
          userMessage: stopMsg,
          steeringCapability: this.acp.steeringCapability,
        };
      }

      const userMessage = this.db.addMessage({
        threadId,
        role: "user",
        text: displayText,
        images,
        clientMessageId,
        deliveryStatus: "steered",
      });
      pendingBucket.entries.push({ userMessage, text: text || displayText, images });
      this.opts.broadcast({ type: "chat:user_message", threadId, message: userMessage });
      this.emitDelivery(threadId, userMessage.id, "steered", {
        clientMessageId,
        runId: pendingBucket.runId,
      });

      clearTimeout(pendingBucket.timer);
      pendingBucket.timer = setTimeout(() => {
        this.flushIdleDebounce(threadId);
      }, this.idleDebounceMs);
      pendingBucket.timer.unref?.();

      if (isAsync) {
        return {
          accepted: true,
          delivery: "steered",
          runId: pendingBucket.runId,
          userMessage,
          steeringCapability: this.acp.steeringCapability,
        };
      }
      const result = await pendingBucket.turnPromise;
      return {
        accepted: true,
        delivery: "steered",
        runId: pendingBucket.runId,
        userMessage,
        assistantMessage: result.assistantMessage,
        steeringCapability: this.acp.steeringCapability,
      };
    }

    // 3. Active foreground run on this thread -> apply the 4-case capability-aware rule
    const active = this.activeRuns.get(threadId);
    if (active) {
      // Case A: Explicit stop phrase -> immediate session/cancel on all engines
      if (isExplicitStopPhrase(text) && images.length === 0) {
        const stopMsg = this.db.addMessage({
          threadId,
          role: "user",
          text: displayText,
          clientMessageId,
          deliveryStatus: "cancelled",
        });
        active.suppressedByStop = true;
        active.prioritizedQueueId = null;
        this.db.clearQueuedMessages(threadId);
        this.opts.broadcast({ type: "chat:user_message", threadId, message: stopMsg });
        this.emitDelivery(threadId, stopMsg.id, "cancelled", {
          clientMessageId,
          runId: active.runId,
        });
        this.emitQueueUpdated(threadId);
        await this.acp.cancel(threadId);
        return {
          accepted: true,
          delivery: "cancelled",
          runId: active.runId,
          userMessage: stopMsg,
          steeringCapability: this.acp.steeringCapability,
        };
      }

      // Case B: Active turn is paused waiting for Sentinel / Vault / choice approval -> hold safely
      if (this.opts.hasPendingApproval()) {
        const userMessage = this.db.addMessage({
          threadId,
          role: "user",
          text: displayText,
          images,
          clientMessageId,
          deliveryStatus: "held_approval",
        });
        const queued = this.db.enqueueMessage({
          threadId,
          messageId: userMessage.id,
          clientMessageId,
          text: text || displayText,
          images,
          status: "held_approval",
        });
        this.opts.broadcast({ type: "chat:user_message", threadId, message: userMessage });
        const allQueued = this.emitQueueUpdated(threadId);
        const queuePosition = Math.max(1, allQueued.findIndex((q) => q.id === queued.id) + 1);
        this.emitDelivery(threadId, userMessage.id, "held_approval", {
          clientMessageId,
          runId: active.runId,
          queueId: queued.id,
          queuePosition,
        });
        return {
          accepted: true,
          delivery: "held_approval",
          runId: active.runId,
          userMessage,
          queueId: queued.id,
          queuePosition,
          steeringCapability: this.acp.steeringCapability,
        };
      }

      // Case C: Engine advertises native non-destructive steering (+ text-only payload)
      if (images.length === 0 && this.acp.steeringCapability !== "none") {
        const userMessage = this.db.addMessage({
          threadId,
          role: "user",
          text: displayText,
          images,
          clientMessageId,
          deliveryStatus: "sent",
        });

        const steerRes = await this.acp.steer(
          { text: text || displayText, images, threadId },
          {
            onLateReject: (code) => {
              // If concurrent prompt rejected asynchronously after ack window, safely fall back to queue
              const fallbackStatus = code === -32603 ? "held_approval" : "queued";
              this.db.updateMessageDeliveryStatus(userMessage.id, fallbackStatus);
              const q = this.db.enqueueMessage({
                threadId,
                messageId: userMessage.id,
                clientMessageId,
                text: text || displayText,
                images,
                status: fallbackStatus,
              });
              const all = this.emitQueueUpdated(threadId);
              const pos = Math.max(1, all.findIndex((item) => item.id === q.id) + 1);
              this.emitDelivery(threadId, userMessage.id, fallbackStatus, {
                clientMessageId,
                runId: active.runId,
                queueId: q.id,
                queuePosition: pos,
              });
              if (!this.activeRuns.has(threadId) && fallbackStatus === "queued") {
                void this.drainQueuedMessages(threadId);
              }
            },
          }
        );

        if (steerRes.outcome === "injected" || steerRes.outcome === "startedNewTurn") {
          this.db.updateMessageDeliveryStatus(userMessage.id, "steered");
          const updatedMsg: ChatMessage = { ...userMessage, delivery_status: "steered" };
          this.opts.broadcast({ type: "chat:user_message", threadId, message: updatedMsg });
          this.emitDelivery(threadId, userMessage.id, "steered", {
            clientMessageId,
            runId: active.runId,
          });
          if (isAsync) {
            return {
              accepted: true,
              delivery: "steered",
              runId: active.runId,
              userMessage: updatedMsg,
              steeringCapability: this.acp.steeringCapability,
            };
          }
          const activeResult = await active.promise;
          return {
            accepted: true,
            delivery: "steered",
            runId: active.runId,
            userMessage: updatedMsg,
            assistantMessage: activeResult.assistantMessage,
            steeringCapability: this.acp.steeringCapability,
          };
        }

        if (steerRes.outcome === "promptRequired" && !this.activeRuns.has(threadId)) {
          return this.startFreshTurn({
            threadId,
            promptText: text || displayText,
            images,
            existingUserMessage: userMessage,
            isAsync,
          });
        }

        // Blocked approval or unsupported/busy -> graceful non-destructive fallback to safe queue
        const fallbackStatus: "queued" | "held_approval" =
          steerRes.outcome === "blocked_approval" ? "held_approval" : "queued";
        this.db.updateMessageDeliveryStatus(userMessage.id, fallbackStatus);
        const updatedMsg: ChatMessage = { ...userMessage, delivery_status: fallbackStatus };
        const queued = this.db.enqueueMessage({
          threadId,
          messageId: userMessage.id,
          clientMessageId,
          text: text || displayText,
          images,
          status: fallbackStatus,
        });
        this.opts.broadcast({ type: "chat:user_message", threadId, message: updatedMsg });
        const allQueued = this.emitQueueUpdated(threadId);
        const queuePosition = Math.max(1, allQueued.findIndex((q) => q.id === queued.id) + 1);
        this.emitDelivery(threadId, userMessage.id, fallbackStatus, {
          clientMessageId,
          runId: active.runId,
          queueId: queued.id,
          queuePosition,
        });
        if (!this.activeRuns.has(threadId) && fallbackStatus === "queued") {
          void this.drainQueuedMessages(threadId);
        }
        return {
          accepted: true,
          delivery: fallbackStatus,
          runId: active.runId,
          userMessage: updatedMsg,
          queueId: queued.id,
          queuePosition,
          steeringCapability: this.acp.steeringCapability,
        };
      }

      // Case D: Engine without native steering (or image attachment) -> safe `collect` queue (NEVER force cancel)
      const userMessage = this.db.addMessage({
        threadId,
        role: "user",
        text: displayText,
        images,
        clientMessageId,
        deliveryStatus: "queued",
      });
      const queued = this.db.enqueueMessage({
        threadId,
        messageId: userMessage.id,
        clientMessageId,
        text: text || displayText,
        images,
        status: "queued",
      });
      this.opts.broadcast({ type: "chat:user_message", threadId, message: userMessage });
      const allQueued = this.emitQueueUpdated(threadId);
      const queuePosition = Math.max(1, allQueued.findIndex((q) => q.id === queued.id) + 1);
      this.emitDelivery(threadId, userMessage.id, "queued", {
        clientMessageId,
        runId: active.runId,
        queueId: queued.id,
        queuePosition,
      });

      if (isAsync) {
        return {
          accepted: true,
          delivery: "queued",
          runId: active.runId,
          userMessage,
          queueId: queued.id,
          queuePosition,
          steeringCapability: this.acp.steeringCapability,
        };
      }

      // Legacy sync caller sending while busy: wait for current turn + drain
      await active.promise.catch(() => undefined);
      const nextActive = this.activeRuns.get(threadId);
      if (nextActive) {
        const res = await nextActive.promise;
        return {
          accepted: true,
          delivery: "queued",
          runId: nextActive.runId,
          userMessage,
          assistantMessage: res.assistantMessage,
          queueId: queued.id,
          queuePosition,
          steeringCapability: this.acp.steeringCapability,
        };
      }
      const res = await this.drainQueuedMessages(threadId);
      return {
        accepted: true,
        delivery: "queued",
        runId: null,
        userMessage,
        ...(res ? { assistantMessage: res.assistantMessage } : {}),
        queueId: queued.id,
        queuePosition,
        steeringCapability: this.acp.steeringCapability,
      };
    }

    // 4. Thread is idle -> save message immediately & start turn (with optional short idle debounce for async bursts)
    const userMessage = this.db.addMessage({
      threadId,
      role: "user",
      text: displayText,
      images,
      clientMessageId,
      deliveryStatus: "sent",
    });

    if (isAsync && this.idleDebounceMs > 0) {
      const runId = crypto.randomUUID();
      let resolveTurn!: (value: { userMessage: ChatMessage; assistantMessage: ChatMessage }) => void;
      let rejectTurn!: (err: Error) => void;
      const turnPromise = new Promise<{ userMessage: ChatMessage; assistantMessage: ChatMessage }>((res, rej) => {
        resolveTurn = res;
        rejectTurn = rej;
      });
      // Prevent unhandled rejection if caller doesn't await turnPromise in async mode
      turnPromise.catch(() => undefined);

      this.opts.broadcast({ type: "chat:start", runId, threadId, userMessage });
      const timer = setTimeout(() => {
        this.flushIdleDebounce(threadId);
      }, this.idleDebounceMs);
      timer.unref?.();

      this.idleDebouncers.set(threadId, {
        runId,
        threadId,
        entries: [{ userMessage, text: text || displayText, images }],
        timer,
        resolveTurn,
        rejectTurn,
        turnPromise,
      });

      return {
        accepted: true,
        delivery: "started",
        runId,
        userMessage,
        steeringCapability: this.acp.steeringCapability,
      };
    }

    return this.startFreshTurn({
      threadId,
      promptText: text || displayText,
      images,
      existingUserMessage: userMessage,
      isAsync,
    });
  }

  private flushIdleDebounce(threadId: string): void {
    const bucket = this.idleDebouncers.get(threadId);
    if (!bucket) return;
    this.idleDebouncers.delete(threadId);
    const merged = coalesceQueuedPrompt(bucket.entries);
    const leadUserMessage = bucket.entries[0].userMessage;
    void this.executeTurn({
      threadId,
      promptText: merged.text,
      images: merged.images,
      userMessage: leadUserMessage,
      runId: bucket.runId,
      alreadyBroadcastStart: true,
    }).then(
      (res) => bucket.resolveTurn(res),
      (err) => bucket.rejectTurn(err instanceof Error ? err : new Error(String(err)))
    );
  }

  private async startFreshTurn(params: {
    threadId: string;
    promptText: string;
    images: ImageAttachment[];
    existingUserMessage: ChatMessage;
    isAsync: boolean;
  }): Promise<AcceptMessageResult> {
    const runId = crypto.randomUUID();
    const promise = this.executeTurn({
      threadId: params.threadId,
      promptText: params.promptText,
      images: params.images,
      userMessage: params.existingUserMessage,
      runId,
      alreadyBroadcastStart: false,
    });

    if (params.isAsync) {
      promise.catch(() => undefined);
      return {
        accepted: true,
        delivery: "started",
        runId,
        userMessage: params.existingUserMessage,
        steeringCapability: this.acp.steeringCapability,
      };
    }

    const result = await promise;
    return {
      accepted: true,
      delivery: "started",
      runId,
      userMessage: result.userMessage,
      assistantMessage: result.assistantMessage,
      steeringCapability: this.acp.steeringCapability,
    };
  }

  private executeTurn(params: {
    threadId: string;
    promptText: string;
    images: ImageAttachment[];
    userMessage: ChatMessage;
    runId: string;
    alreadyBroadcastStart: boolean;
  }): Promise<{ userMessage: ChatMessage; assistantMessage: ChatMessage }> {
    const { threadId, promptText, images, userMessage, runId, alreadyBroadcastStart } = params;
    const turnStartedAt = Date.now();
    let firstTokenAt: number | null = null;

    if (!alreadyBroadcastStart) {
      this.opts.broadcast({ type: "chat:start", runId, threadId, userMessage });
    }

    const activeState: ActiveRunState = {
      runId,
      threadId,
      startedAt: turnStartedAt,
      text: "",
      thought: "",
      tools: new Map(),
      suppressedByStop: false,
      prioritizedQueueId: null,
      promise: Promise.resolve({ userMessage, assistantMessage: userMessage }),
    };

    const promise = (async (): Promise<{ userMessage: ChatMessage; assistantMessage: ChatMessage }> => {
      try {
        const result: PromptResult = await this.acp.prompt(
          { text: promptText, images, threadId, priority: "user" },
          {
            onDelta: (delta) => {
              if (firstTokenAt === null) firstTokenAt = Date.now();
              activeState.text += delta;
              this.opts.broadcast({ type: "chat:delta", runId, threadId, delta });
            },
            onThought: (delta) => {
              if (firstTokenAt === null) firstTokenAt = Date.now();
              activeState.thought = (activeState.thought + delta).slice(-600);
              this.opts.broadcast({ type: "chat:thought", runId, threadId, delta });
            },
            onTool: (tool: ToolEventRecord) => {
              if (firstTokenAt === null) firstTokenAt = Date.now();
              activeState.tools.set(tool.id, tool);
              this.opts.broadcast({ type: "chat:tool", runId, threadId, tool });
            },
          }
        );

        let browserUrl = result.browserUrl;
        if (browserUrl === "live") {
          try {
            const r = await fetch(`${this.opts.cdpTarget}/json/list`);
            if (r.ok) {
              const list = (await r.json()) as Array<{ type: string; url: string }>;
              const page = list.find((t) => t.type === "page" && /^https?:/i.test(t.url));
              if (page) browserUrl = page.url;
            }
          } catch {
            // Keep "live"
          }
        }

        const turnArtifacts = this.db.listArtifactsCreatedSince(threadId, turnStartedAt);
        const turnRichBlocks = this.db.listRichBlocksCreatedSince(threadId, turnStartedAt);

        const assistantMessage = this.db.addMessage({
          threadId,
          role: "assistant",
          text: result.text || "(Aucune réponse texte)",
          toolEvents: result.toolEvents,
          artifacts: turnArtifacts,
          richBlocks: turnRichBlocks,
          browserUrl,
          takeoverRequested: result.takeoverRequested,
        });

        this.opts.broadcast({ type: "chat:done", runId, threadId, message: assistantMessage });
        this.opts.broadcast({ type: "threads:updated", threads: this.db.listThreads() });

        if (result.takeoverRequested) {
          void sendPushNotification(
            this.db,
            {
              title: "Ruzu attend ton action",
              body: assistantMessage.text,
              type: "takeover",
              channel: "sentinel",
              deepLink: "ruzu://browser",
              threadId,
              data: {
                type: "takeover",
                channel: "sentinel",
                deepLink: "ruzu://browser",
                threadId,
                browserUrl,
              },
            },
            this.opts.pushOptions
          );
        }

        try {
          const failedTools = result.toolEvents.filter((t) => t.status === "error" || t.status === "failed").length;
          this.db.recordDiagnostic({
            category: "turn",
            level: failedTools > 0 ? "warn" : "info",
            name: "acp_turn",
            durationMs: Date.now() - turnStartedAt,
            ttftMs: firstTokenAt !== null ? Math.max(0, firstTokenAt - turnStartedAt) : null,
            threadId,
            engineId: this.opts.getActiveEngineId(),
            message: failedTools > 0 ? `${failedTools} tool(s) reported error` : "",
            metadata: {
              toolCount: result.toolEvents.length,
              failedTools,
              takeoverRequested: result.takeoverRequested,
              stopReason: result.stopReason,
            },
          });
        } catch {
          // Non-fatal
        }

        return { userMessage, assistantMessage };
      } catch (err) {
        const errorMsg = err instanceof Error ? err.message : String(err);
        try {
          this.db.recordDiagnostic({
            category: "turn",
            level: "error",
            name: "acp_turn",
            durationMs: Date.now() - turnStartedAt,
            ttftMs: firstTokenAt !== null ? Math.max(0, firstTokenAt - turnStartedAt) : null,
            threadId,
            engineId: this.opts.getActiveEngineId(),
            message: errorMsg,
          });
        } catch {
          // Non-fatal
        }
        if (isAcpAuthError(errorMsg) && this.opts.onAuthError) {
          const recovery = this.opts.onAuthError(this.opts.getActiveEngineId(), errorMsg);
          if (recovery) {
            const assistantMessage = this.db.addMessage({
              threadId,
              role: "assistant",
              text: recovery.recoveryMessage,
            });
            this.opts.broadcast({
              type: "engine:auth_required",
              engineId: recovery.engineId,
              engineName: recovery.engineName,
              supportsOAuth: recovery.supportsOAuth,
              oauthLabel: recovery.oauthLabel,
              envKeyName: recovery.envKeyName,
            });
            this.opts.broadcast({ type: "chat:done", runId, threadId, message: assistantMessage });
            this.opts.broadcast({ type: "threads:updated", threads: this.db.listThreads() });
            return { userMessage, assistantMessage };
          }
        }
        this.opts.broadcast({ type: "chat:error", runId, threadId, error: errorMsg });
        throw err;
      } finally {
        if (this.activeRuns.get(threadId) === activeState) {
          this.activeRuns.delete(threadId);
        }
        const shouldDrain =
          (!activeState.suppressedByStop || activeState.prioritizedQueueId !== null) &&
          !this.opts.hasPendingApproval();
        if (shouldDrain) {
          const prioritized = activeState.prioritizedQueueId;
          queueMicrotask(() => {
            void this.drainQueuedMessages(threadId, prioritized ?? undefined).catch(() => undefined);
          });
        }
      }
    })();

    activeState.promise = promise;
    this.activeRuns.set(threadId, activeState);
    return promise;
  }

  /**
   * Drains queued messages on `threadId` using safe `collect` coalescing.
   */
  async drainQueuedMessages(
    threadId = "main",
    prioritizedQueueId?: string
  ): Promise<{ userMessage: ChatMessage; assistantMessage: ChatMessage } | null> {
    const tid = (threadId || "main").trim() || "main";
    if (this.activeRuns.has(tid) || this.idleDebouncers.has(tid)) return null;
    if (this.opts.hasPendingApproval()) return null;

    let pending = this.db.listQueuedMessages(tid);
    if (pending.length === 0) return null;

    if (prioritizedQueueId) {
      const idx = pending.findIndex((p) => p.id === prioritizedQueueId);
      if (idx > 0) {
        const [target] = pending.splice(idx, 1);
        pending = [target, ...pending];
      }
    }

    const ids = pending.map((p) => p.id);
    this.db.markQueuedMessagesDispatched(ids);
    for (const item of pending) {
      this.db.updateMessageDeliveryStatus(item.messageId, "sent");
      this.emitDelivery(tid, item.messageId, "sent", {
        clientMessageId: item.clientMessageId,
        queueId: item.id,
      });
    }
    this.emitQueueUpdated(tid);

    const coalesced = coalesceQueuedPrompt(pending);
    const leadMessage =
      this.db.getMessageById(pending[0].messageId) ??
      this.db.addMessage({
        threadId: tid,
        role: "user",
        text: pending[0].text,
        images: pending[0].images,
        deliveryStatus: "sent",
      });

    return this.executeTurn({
      threadId: tid,
      promptText: coalesced.text,
      images: coalesced.images,
      userMessage: leadMessage,
      runId: crypto.randomUUID(),
      alreadyBroadcastStart: false,
    });
  }

  /**
   * Triggered automatically when a Sentinel / Vault / choice approval resolves.
   * Flushes any messages held while approval was pending (via native steering if run is still active,
   * or by draining the queue if the turn already finished).
   */
  async onApprovalsCleared(): Promise<void> {
    if (this.opts.hasPendingApproval()) return;

    const threads = this.db.listThreads();
    for (const t of threads) {
      const pending = this.db.listQueuedMessages(t.id);
      const held = pending.filter((p) => p.status === "held_approval");
      if (held.length === 0) continue;

      const active = this.activeRuns.get(t.id);
      if (active && this.acp.steeringCapability !== "none") {
        for (const item of held) {
          if (item.images.length > 0) {
            this.db.updateQueuedMessageStatus(item.id, "queued");
            this.db.updateMessageDeliveryStatus(item.messageId, "queued");
            this.emitDelivery(t.id, item.messageId, "queued", {
              clientMessageId: item.clientMessageId,
              queueId: item.id,
            });
            continue;
          }
          const steerRes = await this.acp.steer({ text: item.text, threadId: t.id });
          if (steerRes.outcome === "injected" || steerRes.outcome === "startedNewTurn") {
            this.db.markQueuedMessagesDispatched([item.id]);
            this.db.updateMessageDeliveryStatus(item.messageId, "steered");
            this.emitDelivery(t.id, item.messageId, "steered", {
              clientMessageId: item.clientMessageId,
              runId: active.runId,
              queueId: item.id,
            });
          } else {
            this.db.updateQueuedMessageStatus(item.id, "queued");
            this.db.updateMessageDeliveryStatus(item.messageId, "queued");
            this.emitDelivery(t.id, item.messageId, "queued", {
              clientMessageId: item.clientMessageId,
              queueId: item.id,
            });
          }
        }
        this.emitQueueUpdated(t.id);
        if (!this.activeRuns.has(t.id)) {
          void this.drainQueuedMessages(t.id).catch(() => undefined);
        }
      } else {
        for (const item of held) {
          this.db.updateQueuedMessageStatus(item.id, "queued");
          this.db.updateMessageDeliveryStatus(item.messageId, "queued");
          this.emitDelivery(t.id, item.messageId, "queued", {
            clientMessageId: item.clientMessageId,
            queueId: item.id,
          });
        }
        this.emitQueueUpdated(t.id);
        if (!active) {
          void this.drainQueuedMessages(t.id).catch(() => undefined);
        }
      }
    }
  }

  /**
   * Explicit 1-tap user action ("Prioriser") on a queued message:
   * interrupts the active turn via `session/cancel` and immediately dispatches this queued item next.
   */
  async prioritizeQueuedMessage(queueId: string): Promise<{ ok: boolean; threadId?: string; error?: string }> {
    const item = this.db.getQueuedMessage(queueId);
    if (!item || (item.status !== "queued" && item.status !== "held_approval")) {
      return { ok: false, error: "Queued message not found or already dispatched" };
    }
    if (this.opts.hasPendingApproval()) {
      return { ok: false, error: "Resolve pending Sentinel approval before prioritizing" };
    }
    const tid = item.threadId;
    if (item.status === "held_approval") {
      this.db.updateQueuedMessageStatus(item.id, "queued");
    }
    const active = this.activeRuns.get(tid);
    if (active) {
      active.prioritizedQueueId = item.id;
      active.suppressedByStop = false;
      await this.acp.cancel(tid);
      return { ok: true, threadId: tid };
    }
    void this.drainQueuedMessages(tid, item.id).catch(() => undefined);
    return { ok: true, threadId: tid };
  }

  cancelQueuedMessage(queueId: string): { ok: boolean; threadId?: string } {
    const cancelled = this.db.cancelQueuedMessage(queueId);
    if (!cancelled) return { ok: false };
    this.emitDelivery(cancelled.threadId, cancelled.messageId, "cancelled", {
      clientMessageId: cancelled.clientMessageId,
      queueId: cancelled.id,
    });
    this.emitQueueUpdated(cancelled.threadId);
    return { ok: true, threadId: cancelled.threadId };
  }

  async cancelRun(threadId?: string): Promise<void> {
    const tid = (threadId || "main").trim() || "main";
    const bucket = this.idleDebouncers.get(tid);
    if (bucket) {
      clearTimeout(bucket.timer);
      this.idleDebouncers.delete(tid);
      for (const entry of bucket.entries) {
        this.db.updateMessageDeliveryStatus(entry.userMessage.id, "cancelled");
        this.emitDelivery(tid, entry.userMessage.id, "cancelled", {
          clientMessageId: entry.userMessage.client_message_id,
          runId: bucket.runId,
        });
      }
      this.opts.broadcast({ type: "chat:cancelled", runId: bucket.runId, threadId: tid });
      bucket.rejectTurn(new Error("Cancelled"));
      return;
    }

    const active = this.activeRuns.get(tid);
    if (active) {
      active.suppressedByStop = true;
      active.prioritizedQueueId = null;
    }
    await this.acp.cancel(tid);
  }

  resetThread(threadId = "main"): void {
    const tid = (threadId || "main").trim() || "main";
    const bucket = this.idleDebouncers.get(tid);
    if (bucket) {
      clearTimeout(bucket.timer);
      this.idleDebouncers.delete(tid);
      bucket.rejectTurn(new Error("Thread reset"));
    }
    const active = this.activeRuns.get(tid);
    if (active) {
      active.suppressedByStop = true;
      active.prioritizedQueueId = null;
    }
    this.db.clearQueuedMessages(tid);
    this.emitQueueUpdated(tid);
  }

  close(): void {
    for (const [, bucket] of this.idleDebouncers) {
      clearTimeout(bucket.timer);
      bucket.rejectTurn(new Error("Server closed"));
    }
    this.idleDebouncers.clear();
  }
}
