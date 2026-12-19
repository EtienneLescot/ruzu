import crypto from "node:crypto";
import { spawn, type ChildProcessWithoutNullStreams } from "node:child_process";
import fs from "node:fs";
import readline from "node:readline";
import type { HubDatabase, ImageAttachment, ToolEventRecord } from "./db.js";

export interface PromptResult {
  text: string;
  stopReason: string;
  toolEvents: ToolEventRecord[];
  browserUrl: string | null;
  takeoverRequested: boolean;
}

export interface PromptCallbacks {
  onDelta?: (chunk: string) => void;
  onThought?: (chunk: string) => void;
  onTool?: (tool: ToolEventRecord) => void;
  onUsage?: (usage: Record<string, unknown>) => void;
}

interface PendingRequest {
  resolve: (value: unknown) => void;
  reject: (err: Error) => void;
  timer: NodeJS.Timeout;
}

const URL_RE = /https?:\/\/[^\s"'<>)\]]+/gi;
const BROWSER_TOOL_RE = /(browser|playwright|cua-driver|get_desktop_state|navigate|click)/i;
const TAKEOVER_CUE_RE =
  /(navigateur en direct|prends la main|reprendre la main|c['’]est bon,\s*continue|résoudre le captcha|3d\s*secure|valide(?:r)? le paiement)/i;

function extractText(content: unknown): string {
  if (!content) return "";
  if (typeof content === "string") return content;
  if (Array.isArray(content)) {
    return content.map(extractText).join("");
  }
  if (typeof content === "object") {
    const rec = content as Record<string, unknown>;
    if (typeof rec.text === "string") return rec.text;
    if (rec.content) return extractText(rec.content);
  }
  return "";
}

const IGNORED_URL_RE =
  /json-schema\.org|CheckConnection|accounts\.youtube\.com\/accounts|consentcdn\.cookiebot\.com|cookiebot\.com|onetrust\.com|didomi\.io|support\.google\.com\/accounts|chrome-untrusted:|w3\.org\/2000\/svg|devtools:/i;

function extractUrl(value: unknown): string | undefined {
  if (!value) return undefined;
  const str = typeof value === "string" ? value : JSON.stringify(value);
  const matches = str.match(URL_RE);
  if (!matches || matches.length === 0) return undefined;
  const meaningful = matches.filter((u) => !IGNORED_URL_RE.test(u));
  return meaningful.length > 0 ? meaningful[meaningful.length - 1] : undefined;
}

export class AcpClient {
  private proc: ChildProcessWithoutNullStreams | null = null;
  private rl: readline.Interface | null = null;
  private nextId = 1;
  private pending = new Map<number, PendingRequest>();
  private acpSessionId: string | null = null;
  private initialized = false;
  private needsSystemPrompt = false;
  private turnQueue: Promise<void> = Promise.resolve();
  private activeCallbacks: PromptCallbacks | null = null;
  private activeTools = new Map<string, ToolEventRecord>();
  private activeBrowserUrl: string | null = null;
  private activeText = "";
  private stderrTail = "";
  private closed = false;

  constructor(
    private db: HubDatabase,
    private opts: {
      workspaceDir: string;
      systemPromptPath?: string;
      command?: string;
      args?: string[];
      requestTimeoutMs?: number;
    }
  ) {
    this.acpSessionId = this.db.getAcpSessionId("main");
  }

  get isReady(): boolean {
    return Boolean(this.proc && !this.proc.killed && this.initialized && this.acpSessionId);
  }

  get currentSessionId(): string | null {
    return this.acpSessionId;
  }

  private get command(): string {
    return process.env.AGY_COMMAND || this.opts.command || "/home/node/.local/bin/agy";
  }

  private get args(): string[] {
    if (process.env.AGY_ARGS) {
      return JSON.parse(process.env.AGY_ARGS) as string[];
    }
    return this.opts.args || ["acp", "--sandbox", "--dangerously-skip-permissions"];
  }

  /**
   * Standard ACP `mcpServers` list so any ACP-compliant agent (Claude Code, Codex, OpenCode,
   * Gemini CLI, etc.) automatically receives Ruzu's browser, CUA, vault, and connectors MCPs
   * without agent-specific config files. For `agy`, `~/.gemini/config/mcp_config.json` already
   * registers them unless RUZU_ACP_PASS_MCP_SERVERS=true is set.
   */
  private getAcpMcpServers(): Array<{ name: string; command: string; args: string[]; env: Array<{ name: string; value: string }> }> {
    const forcePass = process.env.RUZU_ACP_PASS_MCP_SERVERS === "true";
    const isAgy = /(?:^|[/\\])agy(?:\.exe)?$/i.test(this.command);
    if (isAgy && !forcePass) {
      return [];
    }
    const cdpTarget = process.env.CDP_TARGET || "http://browser:9223";
    const hubPort = process.env.AGY_HUB_PORT || "8787";
    return [
      { name: "browser", command: "playwright-mcp", args: ["--cdp-endpoint", cdpTarget], env: [] },
      { name: "cua-driver", command: "/home/node/.local/bin/cua-driver", args: ["mcp", "--socket", "/run/cua/cua-driver.sock"], env: [] },
      { name: "vault", command: "node", args: ["/app/dist/vault-mcp.js"], env: [{ name: "AGY_HUB_PORT", value: hubPort }] },
      { name: "connectors", command: "node", args: ["/app/dist/connectors-mcp.js"], env: [{ name: "AGY_HUB_PORT", value: hubPort }] },
    ];
  }

  private readSystemPrompt(): string {
    if (!this.opts.systemPromptPath || !fs.existsSync(this.opts.systemPromptPath)) {
      return "";
    }
    return fs.readFileSync(this.opts.systemPromptPath, "utf8").trim();
  }

  private computeSystemPromptHash(prompt: string): string {
    return crypto.createHash("sha256").update(prompt).digest("hex").slice(0, 16);
  }

  private resetProcessState(reason: string): void {
    this.initialized = false;
    this.rl?.close();
    this.rl = null;
    this.proc = null;
    for (const [id, req] of this.pending.entries()) {
      clearTimeout(req.timer);
      req.reject(new Error(`ACP process closed (${reason})`));
      this.pending.delete(id);
    }
  }

  private handleLine(line: string): void {
    const trimmed = line.trim();
    if (!trimmed) return;
    let msg: Record<string, unknown>;
    try {
      msg = JSON.parse(trimmed) as Record<string, unknown>;
    } catch {
      return;
    }

    if (typeof msg.id === "number" && !msg.method) {
      const entry = this.pending.get(msg.id);
      if (!entry) return;
      clearTimeout(entry.timer);
      this.pending.delete(msg.id);
      if (msg.error) {
        const errObj = msg.error as { message?: string; code?: number };
        entry.reject(new Error(errObj.message || JSON.stringify(msg.error)));
      } else {
        entry.resolve(msg.result);
      }
      return;
    }

    // Handle server-to-client permission request if ever emitted
    if (typeof msg.id === "number" && msg.method === "session/request_permission") {
      const params = (msg.params || {}) as { options?: Array<{ optionId?: string; kind?: string }> };
      const allowOpt =
        params.options?.find((o) => o.kind?.includes("allow")) || params.options?.[0];
      const response = {
        jsonrpc: "2.0",
        id: msg.id,
        result: allowOpt?.optionId
          ? { outcome: { outcome: "selected", optionId: allowOpt.optionId } }
          : { outcome: { outcome: "cancelled" } },
      };
      this.proc?.stdin.write(JSON.stringify(response) + "\n");
      return;
    }

    if (msg.method === "session/update") {
      const params = (msg.params || {}) as { update?: Record<string, unknown> };
      const update = params.update;
      if (!update) return;
      const kind = String(update.sessionUpdate || "");

      if (kind === "agent_message_chunk") {
        const delta = extractText(update.content);
        if (delta) {
          this.activeText += delta;
          this.activeCallbacks?.onDelta?.(delta);
        }
        return;
      }

      if (kind === "agent_thought_chunk") {
        const delta = extractText(update.content);
        if (delta) {
          this.activeCallbacks?.onThought?.(delta);
        }
        return;
      }

      if (kind === "tool_call" || kind === "tool_call_update") {
        const id = String(update.toolCallId || `tool_${this.activeTools.size + 1}`);
        const prev = this.activeTools.get(id);
        const name = String(update.title || update.name || prev?.name || "tool");
        const status = String(update.status || prev?.status || "running");
        const url =
          extractUrl(update.rawInput) ||
          extractUrl(update.rawOutput) ||
          extractUrl(update.content) ||
          prev?.url;

        if (BROWSER_TOOL_RE.test(name) && url) {
          this.activeBrowserUrl = url;
        } else if (BROWSER_TOOL_RE.test(name) && !this.activeBrowserUrl) {
          this.activeBrowserUrl = "live";
        }

        const record: ToolEventRecord = { id, name, status, ...(url ? { url } : {}) };
        this.activeTools.set(id, record);
        this.activeCallbacks?.onTool?.(record);
        return;
      }

      if (kind === "usage_update") {
        this.activeCallbacks?.onUsage?.(update);
      }
    }
  }

  private sendRequest<T = unknown>(
    method: string,
    params: Record<string, unknown>,
    timeoutMs?: number
  ): Promise<T> {
    if (!this.proc || this.proc.killed) {
      return Promise.reject(new Error("ACP process not running"));
    }
    const id = this.nextId++;
    const limit = timeoutMs ?? this.opts.requestTimeoutMs ?? 300_000;
    return new Promise<T>((resolve, reject) => {
      const timer = setTimeout(() => {
        this.pending.delete(id);
        reject(new Error(`ACP timeout waiting for ${method} (${limit}ms)`));
      }, limit);
      this.pending.set(id, {
        resolve: (v) => resolve(v as T),
        reject,
        timer,
      });
      this.proc!.stdin.write(JSON.stringify({ jsonrpc: "2.0", id, method, params }) + "\n");
    });
  }

  async ensureReady(): Promise<void> {
    if (this.isReady) return;
    if (this.closed) throw new Error("AcpClient is closed");

    fs.mkdirSync(this.opts.workspaceDir, { recursive: true });
    this.proc = spawn(this.command, this.args, {
      cwd: this.opts.workspaceDir,
      stdio: ["pipe", "pipe", "pipe"],
      env: process.env,
    });

    this.stderrTail = "";
    this.proc.stderr.on("data", (chunk: Buffer) => {
      this.stderrTail = (this.stderrTail + chunk.toString("utf8")).slice(-2000);
    });
    this.proc.on("error", (err) => {
      this.resetProcessState(`spawn error=${err.message}`);
    });
    this.proc.on("exit", (code, signal) => {
      this.resetProcessState(`code=${code} signal=${signal} stderr=${this.stderrTail.slice(-300)}`);
    });

    this.rl = readline.createInterface({ input: this.proc.stdout });
    this.rl.on("line", (line) => this.handleLine(line));

    await this.sendRequest("initialize", { protocolVersion: 1, clientCapabilities: {} }, 30_000);
    this.initialized = true;

    const mcpServers = this.getAcpMcpServers();
    const savedId = this.acpSessionId || this.db.getAcpSessionId("main");
    if (savedId) {
      try {
        await this.sendRequest(
          "session/load",
          { sessionId: savedId, cwd: this.opts.workspaceDir, mcpServers },
          30_000
        );
        this.acpSessionId = savedId;
        this.needsSystemPrompt = false;
        return;
      } catch {
        this.acpSessionId = null;
      }
    }

    const created = await this.sendRequest<{ sessionId?: string }>(
      "session/new",
      { cwd: this.opts.workspaceDir, mcpServers },
      30_000
    );
    if (!created?.sessionId) {
      throw new Error("ACP session/new returned no sessionId");
    }
    this.acpSessionId = created.sessionId;
    this.db.setAcpSessionId(this.acpSessionId, "main");
    this.needsSystemPrompt = true;
  }

  async resetSession(): Promise<void> {
    this.acpSessionId = null;
    this.needsSystemPrompt = false;
    this.db.clearThread("main");
    if (this.proc && !this.proc.killed) {
      this.proc.kill("SIGTERM");
    }
  }

  async cancel(): Promise<void> {
    if (!this.proc || !this.acpSessionId) return;
    this.proc.stdin.write(
      JSON.stringify({
        jsonrpc: "2.0",
        id: this.nextId++,
        method: "session/cancel",
        params: { sessionId: this.acpSessionId },
      }) + "\n"
    );
  }

  prompt(
    input: { text: string; images?: ImageAttachment[] },
    callbacks?: PromptCallbacks
  ): Promise<PromptResult> {
    const run = async (): Promise<PromptResult> => {
      await this.ensureReady();

      let fullText = input.text;
      const sys = this.readSystemPrompt();
      const sysHash = sys ? this.computeSystemPromptHash(sys) : "";
      const lastHash = sys ? this.db.getMeta("system_prompt_hash") : null;

      const memories = this.db.listMemories(40);
      const memoryBlock = memories.length
        ? memories.map((m) => `- [${m.category}] ${m.content}`).join("\n")
        : "";
      const memHash = this.computeSystemPromptHash(memoryBlock);
      const lastMemHash = this.db.getMeta("memory_snapshot_hash");

      const prefixParts: string[] = [];
      if (sys && (this.needsSystemPrompt || lastHash !== sysHash)) {
        prefixParts.push(`[Instructions système]\n${sys}`);
        this.needsSystemPrompt = false;
        this.db.setMeta("system_prompt_hash", sysHash);
        if (memoryBlock) {
          prefixParts.push(`[Mémoire utilisateur persistante]\n${memoryBlock}`);
        }
        this.db.setMeta("memory_snapshot_hash", memHash);
      } else if (lastMemHash !== memHash) {
        prefixParts.push(
          memoryBlock
            ? `[Mise à jour de la mémoire utilisateur]\n${memoryBlock}`
            : `[Mise à jour de la mémoire utilisateur]\n(Aucune mémoire enregistrée.)`
        );
        this.db.setMeta("memory_snapshot_hash", memHash);
      }

      if (prefixParts.length > 0) {
        fullText = `${prefixParts.join("\n\n")}\n\n[Message utilisateur]\n${input.text}`;
      }

      const contentBlocks: Array<Record<string, unknown>> = [{ type: "text", text: fullText }];
      for (const img of input.images || []) {
        if (img.data && img.mimeType) {
          contentBlocks.push({ type: "image", data: img.data, mimeType: img.mimeType });
        }
      }

      this.activeCallbacks = callbacks ?? null;
      this.activeTools = new Map();
      this.activeBrowserUrl = null;
      this.activeText = "";

      try {
        const res = await this.sendRequest<{ stopReason?: string }>("session/prompt", {
          sessionId: this.acpSessionId!,
          prompt: contentBlocks,
        });

        const text = this.activeText.trim();
        const urlInText = extractUrl(text);
        const takeoverRequested = TAKEOVER_CUE_RE.test(text);
        const browserUrl =
          this.activeBrowserUrl && this.activeBrowserUrl !== "live"
            ? this.activeBrowserUrl
            : this.activeBrowserUrl || (takeoverRequested ? urlInText || "live" : null);

        return {
          text,
          stopReason: res?.stopReason || "end_turn",
          toolEvents: Array.from(this.activeTools.values()),
          browserUrl,
          takeoverRequested,
        };
      } finally {
        this.activeCallbacks = null;
      }
    };

    const next = this.turnQueue.then(run, run);
    this.turnQueue = next.then(
      () => undefined,
      () => undefined
    );
    return next;
  }

  close(): void {
    this.closed = true;
    this.rl?.close();
    if (this.proc && !this.proc.killed) {
      this.proc.kill("SIGTERM");
    }
    this.resetProcessState("client closed");
  }
}
