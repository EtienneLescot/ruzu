import crypto from "node:crypto";
import { spawn, type ChildProcessWithoutNullStreams } from "node:child_process";
import fs from "node:fs";
import readline from "node:readline";
import type { HubDatabase, ImageAttachment, MemoryRecord, ToolEventRecord, UserProfile } from "./db.js";
import { killProcessTree } from "./engines.js";

const GENERIC_RPC_ERROR_RE = /^(?:internal|server|unknown|unexpected)\s+error$/i;

function extractDetailFromRpcData(data: unknown, depth = 0): string | null {
  if (data == null || depth > 3) return null;

  if (typeof data === "string") {
    const trimmed = data.trim();
    if (!trimmed) return null;
    if ((trimmed.startsWith("{") && trimmed.endsWith("}")) || (trimmed.startsWith("[") && trimmed.endsWith("]"))) {
      try {
        const parsed = JSON.parse(trimmed) as unknown;
        const nested = extractDetailFromRpcData(parsed, depth + 1);
        if (nested) return nested;
      } catch {
        // Not valid JSON; check for embedded JSON below
      }
    }
    const jsonStart = trimmed.indexOf("{");
    const jsonEnd = trimmed.lastIndexOf("}");
    if (jsonStart > 0 && jsonEnd > jsonStart) {
      try {
        const parsed = JSON.parse(trimmed.slice(jsonStart, jsonEnd + 1)) as unknown;
        const nested = extractDetailFromRpcData(parsed, depth + 1);
        if (nested) return nested;
      } catch {
        // Fall through to raw string
      }
    }
    return trimmed;
  }

  if (typeof data === "object" && !Array.isArray(data)) {
    const obj = data as Record<string, unknown>;
    let genericFallback: string | null = null;
    for (const key of ["message", "detail", "details", "reason", "error_description"]) {
      const val = obj[key];
      if (typeof val === "string" && val.trim()) {
        const resolved = extractDetailFromRpcData(val, depth + 1) ?? val.trim();
        if (!GENERIC_RPC_ERROR_RE.test(resolved)) return resolved;
        if (!genericFallback) genericFallback = resolved;
      }
    }
    if (obj.error !== undefined) {
      const nested = extractDetailFromRpcData(obj.error, depth + 1);
      if (nested && !GENERIC_RPC_ERROR_RE.test(nested)) return nested;
      if (nested && !genericFallback) genericFallback = nested;
    }
    if (obj.data !== undefined) {
      const nested = extractDetailFromRpcData(obj.data, depth + 1);
      if (nested && !GENERIC_RPC_ERROR_RE.test(nested)) return nested;
      if (nested && !genericFallback) genericFallback = nested;
    }
    if (genericFallback) return genericFallback;
    try {
      const serialized = JSON.stringify(obj);
      if (serialized && serialized !== "{}") return serialized;
    } catch {
      return null;
    }
  }

  return null;
}

function clampRpcErrorMessage(raw: string, maxLength = 280): string {
  const compact = raw.replace(/\s+/g, " ").trim();
  if (compact.length <= maxLength) return compact;
  return `${compact.slice(0, Math.max(1, maxLength - 1)).trimEnd()}…`;
}

export function formatAcpRpcErrorMessage(error: unknown, maxLength = 280): string {
  if (!error || typeof error !== "object") {
    return clampRpcErrorMessage(String(error ?? "ACP RPC error"), maxLength);
  }
  const errObj = error as { message?: unknown; code?: unknown; data?: unknown };
  const baseMessage = typeof errObj.message === "string" ? errObj.message.trim() : "";
  const detail = extractDetailFromRpcData(errObj.data);

  if (detail) {
    if (!baseMessage || GENERIC_RPC_ERROR_RE.test(baseMessage)) {
      return clampRpcErrorMessage(detail, maxLength);
    }
    if (detail.toLowerCase().includes(baseMessage.toLowerCase())) {
      return clampRpcErrorMessage(detail, maxLength);
    }
    if (baseMessage.toLowerCase().includes(detail.toLowerCase())) {
      return clampRpcErrorMessage(baseMessage, maxLength);
    }
    return clampRpcErrorMessage(`${baseMessage}: ${detail}`, maxLength);
  }

  if (baseMessage) {
    return clampRpcErrorMessage(baseMessage, maxLength);
  }

  try {
    return clampRpcErrorMessage(JSON.stringify(error), maxLength);
  } catch {
    return "ACP RPC error";
  }
}

export type SteeringCapability = "meta_steering" | "concurrent_prompt" | "none";
export type TurnPriority = "user" | "background";

export interface SteerResult {
  outcome: "injected" | "promptRequired" | "startedNewTurn" | "unsupported" | "busy" | "blocked_approval" | "failed";
  method?: "_session/steering" | "session/prompt";
  error?: string;
}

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
const WORKSPACE_TOOL_RE =
  /(?:^|[\s:/_-])(bash|shell|exec|terminal|run_command|execute|read_file|write_file|edit_file|create_file|delete_file|list_dir|search_files|glob|grep|workspace)(?:$|[\s:/_-])/i;
const TAKEOVER_CUE_RE =
  /(navigateur en direct|prends la main|reprendre la main|c['’]est bon,\s*continue|résoudre le captcha|3d\s*secure|valide(?:r)? le paiement)/i;

function normalizeToolStatus(raw: string, toolName: string): "running" | "done" | "error" | "waiting_sentinel" {
  const s = (raw || "").trim().toLowerCase();
  if (/sentinel|waiting|approval|pending_approval/.test(s)) return "waiting_sentinel";
  if (/error|fail|denied|reject|cancel/.test(s)) return "error";
  if (/done|complet|finish|success|ok/.test(s)) return "done";
  if (/vault_request|ask_user_choice/i.test(toolName) && (!s || s === "running" || s === "in_progress" || s === "pending")) {
    return "waiting_sentinel";
  }
  return "running";
}

function safeHostname(url?: string): string {
  if (!url) return "";
  try {
    return new URL(url).hostname.replace(/^www\./i, "");
  } catch {
    return "";
  }
}

export function buildHumanToolSummary(name: string, url?: string, status?: string): string {
  const n = (name || "").trim().toLowerCase();
  const host = safeHostname(url);
  if (n.includes("navigate") || n.includes("open_url") || n.includes("goto")) {
    return host ? `Ouverture de ${host}` : "Ouverture d'une page web";
  }
  if (n.includes("click") || n.includes("type") || n.includes("fill") || n.includes("press")) {
    return host ? `Action sur ${host}` : "Interaction sur la page";
  }
  if (n.includes("snapshot") || n.includes("screenshot") || n.includes("browser") || n.includes("playwright")) {
    return host ? `Consultation de ${host}` : "Consultation du navigateur";
  }
  if (n.includes("cua-driver") || n.includes("desktop")) {
    return "Interaction visuelle sur l'écran";
  }
  if (n === "web_fetch" || n.includes("web_fetch")) {
    return host ? `Lecture de ${host}` : "Lecture d'une page web";
  }
  if (n.includes("gmail_send") || n.includes("email_send")) {
    return status === "waiting_sentinel" ? "En attente de validation d'envoi" : "Envoi d'un email";
  }
  if (n.includes("gmail_create_draft") || n.includes("email_create_draft")) {
    return "Préparation d'un brouillon";
  }
  if (n.includes("gmail_search") || n.includes("email_search")) {
    return "Recherche dans tes emails";
  }
  if (n.includes("gmail_read") || n.includes("email_read")) {
    return "Lecture d'un email";
  }
  if (n.includes("gcal_create")) return "Création d'un événement d'agenda";
  if (n.includes("gcal_")) return "Consultation de ton agenda";
  if (n.includes("gdrive_")) return "Recherche dans Google Drive";
  if (n.includes("gdocs_create")) return "Création d'un document";
  if (n.includes("gdocs_")) return "Lecture d'un document";
  if (n.includes("gsheets_append")) return "Mise à jour d'un tableur";
  if (n.includes("gsheets_")) return "Lecture d'un tableur";
  if (n.includes("memory_search")) return "Recherche dans ta mémoire";
  if (n.includes("memory_save") || n.includes("memory_update")) return "Mise à jour de ta mémoire";
  if (n.includes("memory_delete")) return "Suppression d'un souvenir";
  if (n.includes("memory_")) return "Consultation de ta mémoire";
  if (n.includes("history_search")) return "Recherche dans tes conversations";
  if (n.includes("profile_")) return "Consultation de ton profil";
  if (n.includes("routine_") || n.includes("watcher_") || n.includes("reminder_")) {
    return "Gestion des routines et veilles";
  }
  if (n.includes("artifact_publish")) return "Préparation d'un fichier téléchargeable";
  if (n.includes("ui_show_image")) return "Préparation d'un visuel";
  if (n.includes("ui_show_card")) return "Mise en forme visuelle";
  if (n.includes("gateway_connectors_list")) return "Inventaire de tes connecteurs & agents";
  if (n.includes("gateway_connect_mcp_oauth")) return "Préparation de la connexion OAuth";
  if (n.includes("gateway_plugin_manage")) return "Gestion d'un plugin d'agent";
  if (n.includes("gateway_bridge_mcp")) return "Partage d'un connecteur entre agents";
  if (n.includes("gateway_auth_relay")) return "Relais d'authentification sécurisé";
  if (n.includes("acp_delegate")) return "Délégation vers un autre moteur ACP";
  if (n.includes("vault_") || n.includes("gpm_")) return "Accès sécurisé au coffre-fort";
  if (n.includes("ask_user_choice")) return "En attente de ton choix";
  if (n.startsWith("mcp_")) {
    const parts = n.split("__");
    const service = (parts[0] || "").replace(/^mcp_/, "").replace(/[-_]+/g, " ").trim();
    return service ? `Action sur ${service}` : "Action sur un service connecté";
  }
  if (WORKSPACE_TOOL_RE.test(n)) {
    return "Action dans l'espace de travail";
  }
  const cleanFallback = name
    .replace(/[_-]+/g, " ")
    .replace(/\s+/g, " ")
    .trim()
    .slice(0, 80);
  return cleanFallback ? `Étape · ${cleanFallback}` : "Action en cours";
}

function formatCompactUserProfile(profile: UserProfile): string {
  const lines: string[] = [];
  if (profile.displayName) lines.push(`- Nom : ${profile.displayName}`);
  if (profile.tone) lines.push(`- Ton souhaité : ${profile.tone}`);
  if (profile.language && (profile.language !== "fr" || profile.updatedAt > 0)) {
    lines.push(`- Langue : ${profile.language}`);
  }
  if (profile.timezone && (profile.timezone !== "Europe/Paris" || profile.updatedAt > 0)) {
    lines.push(`- Fuseau horaire : ${profile.timezone}`);
  }
  if (profile.workContext) lines.push(`- Contexte pro : ${profile.workContext}`);
  if (profile.emailSignature) lines.push(`- Signature email : ${profile.emailSignature}`);
  if (profile.preferencesSummary) lines.push(`- Préférences clés : ${profile.preferencesSummary}`);
  const hasMeaningfulContent = Boolean(
    profile.displayName ||
      profile.tone ||
      profile.workContext ||
      profile.emailSignature ||
      profile.preferencesSummary ||
      profile.language !== "fr" ||
      profile.timezone !== "Europe/Paris"
  );
  return hasMeaningfulContent ? lines.join("\n") : "";
}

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
  private loadedSessions = new Map<string, string>();
  private sessionInitPromises = new Map<string, Promise<string>>();
  private sessionsNeedingSystemPrompt = new Set<string>();
  private activeSessionId: string | null = null;
  private runtimeCommand?: string;
  private runtimeArgs?: string[];
  private runtimeExtraEnv?: Record<string, string | undefined>;
  private initialized = false;
  private initPromise: Promise<void> | null = null;
  private steeringCap: SteeringCapability = "none";
  private isExecutingTurn = false;
  private activePriorityKind: TurnPriority | null = null;
  private userLane: Array<() => Promise<void>> = [];
  private backgroundLane: Array<() => Promise<void>> = [];
  private activeCallbacks: PromptCallbacks | null = null;
  private activeTools = new Map<string, ToolEventRecord>();
  private loggedAuditToolIds = new Set<string>();
  private activeThreadId = "main";
  private activeBrowserUrl: string | null = null;
  private activeText = "";
  private activeConcurrentPrompts: Array<Promise<{ stopReason?: string } | null>> = [];
  private sawSubTurnBoundaryAfterText = false;
  private stderrTail = "";
  private pendingToolsRefresh = false;
  private closed = false;

  constructor(
    private db: HubDatabase,
    private opts: {
      workspaceDir: string;
      systemPromptPath?: string;
      command?: string;
      args?: string[];
      extraEnv?: Record<string, string | undefined>;
      requestTimeoutMs?: number;
      steerAckWindowMs?: number;
      getActiveEngineId?: () => string;
      getActiveConnectorsSummary?: () => string;
      getExtraMcpServers?: () => Array<{
        name: string;
        command: string;
        args: string[];
        env: Array<{ name: string; value: string }>;
      }>;
      onActivity?: () => void;
    }
  ) {}

  get isReady(): boolean {
    return Boolean(this.proc && !this.proc.killed && this.initialized && this.loadedSessions.size > 0);
  }

  get steeringCapability(): SteeringCapability {
    return this.steeringCap;
  }

  get isBusy(): boolean {
    return this.isExecutingTurn || this.activeSessionId !== null;
  }

  get activePriority(): TurnPriority | null {
    return this.activePriorityKind;
  }

  get activeThread(): string | null {
    return this.activeSessionId ? this.activeThreadId : null;
  }

  private isAgyCommand(): boolean {
    if (/(?:^|[/\\])agy(?:\.exe)?$/i.test(this.command)) return true;
    return this.opts.getActiveEngineId?.() === "agy";
  }

  get currentSessionId(): string | null {
    return this.loadedSessions.get("main") ?? this.db.getAcpSessionId("main");
  }

  private get command(): string {
    return this.runtimeCommand || process.env.AGY_COMMAND || this.opts.command || "/home/node/.local/bin/agy";
  }

  private get args(): string[] {
    if (this.runtimeArgs) {
      return this.runtimeArgs;
    }
    if (process.env.AGY_ARGS) {
      return JSON.parse(process.env.AGY_ARGS) as string[];
    }
    return this.opts.args || ["acp", "--sandbox", "--dangerously-skip-permissions"];
  }

  async configureEngine(
    command: string,
    args: string[],
    extraEnv?: Record<string, string | undefined>
  ): Promise<void> {
    this.runtimeCommand = command;
    this.runtimeArgs = args;
    this.runtimeExtraEnv = extraEnv ? { ...extraEnv } : {};
    const prevProc = this.proc;
    this.resetProcessState("engine switched");
    if (prevProc) {
      killProcessTree(prevProc);
    }
  }

  /**
   * Forces the ACP agent process to respawn and re-query MCP `tools/list` (preserving all SQLite
   * sessions so `session/load` seamlessly resumes conversations with newly connected tools).
   */
  markToolsChanged(): void {
    if (this.closed) return;
    if (!this.proc || this.proc.killed) {
      this.pendingToolsRefresh = false;
      return;
    }
    if (this.activeSessionId !== null) {
      this.pendingToolsRefresh = true;
      return;
    }
    this.pendingToolsRefresh = false;
    const prevProc = this.proc;
    this.resetProcessState("mcp tools updated");
    killProcessTree(prevProc);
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
    const extra = this.opts.getExtraMcpServers?.() ?? [];
    if (isAgy && !forcePass) {
      return extra;
    }
    const cdpTarget = process.env.CDP_TARGET || "http://browser:9223";
    const hubPort = process.env.AGY_HUB_PORT || "8787";
    return [
      { name: "browser", command: "node", args: ["/app/dist/safe-browser-mcp.js", "--cdp-endpoint", cdpTarget], env: [] },
      { name: "cua-driver", command: "/home/node/.local/bin/cua-driver", args: ["mcp", "--socket", "/run/cua/cua-driver.sock"], env: [] },
      { name: "vault", command: "node", args: ["/app/dist/vault-mcp.js"], env: [{ name: "AGY_HUB_PORT", value: hubPort }] },
      { name: "connectors", command: "node", args: ["/app/dist/connectors-mcp.js"], env: [{ name: "AGY_HUB_PORT", value: hubPort }] },
      ...extra,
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
    this.initPromise = null;
    this.steeringCap = "none";
    this.loadedSessions.clear();
    this.sessionInitPromises.clear();
    this.sessionsNeedingSystemPrompt.clear();
    this.activeSessionId = null;
    this.activePriorityKind = null;
    this.activeConcurrentPrompts = [];
    this.sawSubTurnBoundaryAfterText = false;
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
        const errObj = msg.error as { message?: string; code?: number; data?: unknown };
        const err = new Error(formatAcpRpcErrorMessage(errObj)) as Error & { code?: number };
        if (typeof errObj.code === "number") err.code = errObj.code;
        entry.reject(err);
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
      // Ignore historical updates replayed during `session/load` before any active turn starts
      if (this.activeSessionId === null) return;
      const params = (msg.params || {}) as { update?: Record<string, unknown> };
      const update = params.update;
      if (!update) return;
      const kind = String(update.sessionUpdate || "");

      if (kind === "agent_message_chunk") {
        let delta = extractText(update.content);
        if (delta) {
          if (
            this.sawSubTurnBoundaryAfterText &&
            this.activeText.length > 0 &&
            !this.activeText.endsWith("\n") &&
            !/^\s*\n/.test(delta)
          ) {
            delta = `\n\n${delta}`;
          }
          this.sawSubTurnBoundaryAfterText = false;
          this.activeText += delta;
          this.activeCallbacks?.onDelta?.(delta);
        }
        return;
      }

      if (kind === "agent_thought_chunk") {
        const delta = extractText(update.content);
        if (delta) {
          if (this.activeText.trim().length > 0) {
            this.sawSubTurnBoundaryAfterText = true;
          }
          this.activeCallbacks?.onThought?.(delta);
        }
        return;
      }

      if (kind === "tool_call" || kind === "tool_call_update") {
        const now = Date.now();
        const id = String(update.toolCallId || `tool_${this.activeTools.size + 1}`);
        const prev = this.activeTools.get(id);
        const name = String(update.title || update.name || prev?.name || "tool");
        const rawStatus = String(update.status || prev?.status || "running");
        const status = normalizeToolStatus(rawStatus, name);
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

        const startedAt = prev?.startedAt ?? now;
        const isTerminal = status === "done" || status === "error";
        const finishedAt = isTerminal ? (prev?.finishedAt ?? now) : undefined;
        const durationMs = finishedAt !== undefined ? Math.max(0, finishedAt - startedAt) : undefined;
        const summary = buildHumanToolSummary(name, url, status);

        const record: ToolEventRecord = {
          id,
          name,
          status,
          ...(url ? { url } : {}),
          startedAt,
          ...(finishedAt !== undefined ? { finishedAt } : {}),
          ...(durationMs !== undefined ? { durationMs } : {}),
          summary,
        };
        this.activeTools.set(id, record);
        this.activeCallbacks?.onTool?.(record);

        if (isTerminal && !this.loggedAuditToolIds.has(id)) {
          const isBrowser = BROWSER_TOOL_RE.test(name);
          const isWorkspace = !isBrowser && WORKSPACE_TOOL_RE.test(name);
          if (isBrowser || isWorkspace) {
            this.loggedAuditToolIds.add(id);
            try {
              this.db.addActivity({
                category: isBrowser ? "browser" : "workspace",
                toolName: name,
                title: summary,
                detail: isBrowser && url ? url.slice(0, 240) : "",
                status: status === "error" ? "error" : "ok",
                threadId: this.activeThreadId,
                engineId: this.opts.getActiveEngineId?.() || null,
                durationMs: durationMs ?? 0,
              });
              this.opts.onActivity?.();
            } catch {
              // Non-fatal
            }
          }
        }
        return;
      }

      if (kind === "usage_update") {
        if (this.activeText.trim().length > 0) {
          this.sawSubTurnBoundaryAfterText = true;
        }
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

  private async ensureProcessInitialized(): Promise<void> {
    if (this.proc && !this.proc.killed && this.initialized) return;
    if (this.closed) throw new Error("AcpClient is closed");
    if (this.initPromise) {
      return await this.initPromise;
    }

    const doInit = async (): Promise<void> => {
      fs.mkdirSync(this.opts.workspaceDir, { recursive: true });
      const extraEnv = this.runtimeExtraEnv ?? this.opts.extraEnv ?? {};
      const childEnv: NodeJS.ProcessEnv = { ...process.env };
      for (const [k, v] of Object.entries(extraEnv)) {
        if (v === undefined) {
          delete childEnv[k];
        } else {
          childEnv[k] = v;
        }
      }
      const spawned = spawn(this.command, this.args, {
        cwd: this.opts.workspaceDir,
        stdio: ["pipe", "pipe", "pipe"],
        env: childEnv,
        detached: process.platform !== "win32",
      });
      this.proc = spawned;

      this.stderrTail = "";
      spawned.stderr.on("data", (chunk: Buffer) => {
        this.stderrTail = (this.stderrTail + chunk.toString("utf8")).slice(-2000);
      });
      spawned.on("error", (err) => {
        if (this.proc === spawned) {
          this.resetProcessState(`spawn error=${err.message}`);
        }
      });
      spawned.on("exit", (code, signal) => {
        if (this.proc === spawned) {
          this.resetProcessState(`code=${code} signal=${signal} stderr=${this.stderrTail.slice(-300)}`);
        }
      });

      this.rl = readline.createInterface({ input: spawned.stdout });
      this.rl.on("line", (line) => {
        if (this.proc === spawned) this.handleLine(line);
      });

      const initRes = await this.sendRequest<Record<string, unknown>>(
        "initialize",
        { protocolVersion: 1, clientCapabilities: {} },
        30_000
      );
      if (this.proc !== spawned || this.closed) {
        killProcessTree(spawned);
        throw new Error("ACP process superseded during initialize");
      }
      const rootMeta = (initRes?._meta || {}) as Record<string, unknown>;
      const capsMeta = ((initRes?.agentCapabilities as Record<string, unknown> | undefined)?._meta || {}) as Record<
        string,
        unknown
      >;
      const metaSteering = (rootMeta.steering || capsMeta.steering) as { supported?: boolean } | undefined;
      if (metaSteering?.supported === true) {
        this.steeringCap = "meta_steering";
      } else if (this.isAgyCommand() && process.env.RUZU_AGY_CONCURRENT_STEER !== "false") {
        this.steeringCap = "concurrent_prompt";
      } else {
        this.steeringCap = "none";
      }
      this.initialized = true;
    };

    const p = doInit().finally(() => {
      if (this.initPromise === p) {
        this.initPromise = null;
      }
    });
    this.initPromise = p;
    return await p;
  }

  private async ensureThreadSession(threadId = "main"): Promise<string> {
    const tid = (threadId || "main").trim() || "main";
    await this.ensureProcessInitialized();

    const loaded = this.loadedSessions.get(tid);
    if (loaded) {
      return loaded;
    }

    const inflight = this.sessionInitPromises.get(tid);
    if (inflight) {
      return await inflight;
    }

    const createOrLoad = async (): Promise<string> => {
      const mcpServers = this.getAcpMcpServers();
      const savedId = this.db.getAcpSessionId(tid);
      if (savedId) {
        try {
          await this.sendRequest(
            "session/load",
            { sessionId: savedId, cwd: this.opts.workspaceDir, mcpServers },
            30_000
          );
          this.loadedSessions.set(tid, savedId);
          return savedId;
        } catch {
          // Saved session could not be loaded (e.g. engine switch or expired session) -> create new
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
      this.loadedSessions.set(tid, created.sessionId);
      this.db.setAcpSessionId(created.sessionId, tid);
      this.sessionsNeedingSystemPrompt.add(tid);
      return created.sessionId;
    };

    const sp = createOrLoad().finally(() => {
      if (this.sessionInitPromises.get(tid) === sp) {
        this.sessionInitPromises.delete(tid);
      }
    });
    this.sessionInitPromises.set(tid, sp);
    return await sp;
  }

  async ensureReady(threadId = "main"): Promise<void> {
    await this.ensureThreadSession(threadId);
  }

  async resetSession(threadId = "main"): Promise<void> {
    const tid = (threadId || "main").trim() || "main";
    this.loadedSessions.delete(tid);
    this.sessionsNeedingSystemPrompt.delete(tid);
    this.db.clearThread(tid);
    const sysKey = tid === "main" ? "system_prompt_hash" : `system_prompt_hash:${tid}`;
    const memKey = tid === "main" ? "memory_snapshot_hash" : `memory_snapshot_hash:${tid}`;
    this.db.deleteMeta(sysKey);
    this.db.deleteMeta(memKey);
    if (tid === "main" && this.proc) {
      killProcessTree(this.proc);
    }
  }

  async cancel(threadId?: string): Promise<boolean> {
    const tid = threadId?.trim();
    const targetSessionId =
      (tid && this.activeSessionId && this.activeThreadId === tid ? this.activeSessionId : null) ||
      (tid ? this.loadedSessions.get(tid) : null) ||
      this.activeSessionId ||
      this.loadedSessions.get("main");
    if (!this.proc || this.proc.killed || !targetSessionId) return false;
    this.proc.stdin.write(
      JSON.stringify({
        jsonrpc: "2.0",
        id: this.nextId++,
        method: "session/cancel",
        params: { sessionId: targetSessionId },
      }) + "\n"
    );
    return true;
  }

  /**
   * Attempts non-destructive mid-turn steering using the active ACP adapter's negotiated capability:
   * - `_session/steering` when advertised via `InitializeResponse._meta.steering.supported === true`
   *   (codex-acp, newer claude-agent-acp, newer opencode acp).
   * - Concurrent `session/prompt` on `agy acp` (1.5+), guarded against `-32600` (busy) and `-32603`
   *   (blocked waiting for permission/question).
   * Never issues destructive `session/cancel`; callers fall back to a safe `collect` queue on non-injected outcomes.
   */
  async steer(
    input: { text: string; images?: ImageAttachment[]; threadId?: string },
    opts?: { onLateReject?: (code: number | undefined, message: string) => void }
  ): Promise<SteerResult> {
    const threadId = (input.threadId || "main").trim() || "main";
    if (!this.proc || this.proc.killed || !this.activeSessionId || this.activeThreadId !== threadId) {
      return { outcome: "promptRequired" };
    }
    if (this.activePriorityKind !== "user") {
      return { outcome: "busy" };
    }
    if ((input.images?.length || 0) > 0) {
      return { outcome: "unsupported" };
    }
    const sessionId = this.activeSessionId;

    const classifyError = (err: unknown): { outcome: SteerResult["outcome"]; code?: number; message: string } => {
      const e = err as Error & { code?: number };
      const message = e?.message || String(err);
      const code = e?.code;
      if (code === -32601 || /method not found|not implemented/i.test(message)) {
        return { outcome: "unsupported", code, message };
      }
      if (code === -32603 || /permission|question|approval|elicitation/i.test(message)) {
        return { outcome: "blocked_approval", code, message };
      }
      if (code === -32600 || /busy|already running|in progress|one prompt/i.test(message)) {
        return { outcome: "busy", code, message };
      }
      return { outcome: "failed", code, message };
    };

    if (this.steeringCap === "meta_steering") {
      try {
        const res = await this.sendRequest<{ outcome?: string }>(
          "_session/steering",
          {
            sessionId,
            prompt: [{ type: "text", text: input.text }],
            _meta: { steering: { idleBehavior: "promptRequired" } },
          },
          15_000
        );
        const raw = String(res?.outcome || "injected");
        if (raw === "promptRequired") return { outcome: "promptRequired", method: "_session/steering" };
        if (raw === "startedNewTurn") return { outcome: "startedNewTurn", method: "_session/steering" };
        if (raw === "failed") return { outcome: "failed", method: "_session/steering" };
        return { outcome: "injected", method: "_session/steering" };
      } catch (err) {
        const classified = classifyError(err);
        if (classified.outcome === "unsupported") {
          this.steeringCap = "none";
        }
        return { outcome: classified.outcome, method: "_session/steering", error: classified.message };
      }
    }

    if (this.steeringCap === "concurrent_prompt") {
      const ackWindowMs = this.opts.steerAckWindowMs ?? 250;
      const reqPromise = this.sendRequest<{ stopReason?: string }>(
        "session/prompt",
        {
          sessionId,
          prompt: [{ type: "text", text: input.text }],
        },
        this.opts.requestTimeoutMs
      );
      // Track handed-off concurrent prompt before waiting on the ack window:
      // `agy acp` resolves the previous `session/prompt` immediately (~25ms) and streams
      // all remaining / follow-up updates under this newer request ID until it settles.
      this.activeConcurrentPrompts.push(reqPromise.catch(() => null));

      let settledEarly = false;
      const guarded = reqPromise.then(
        () => {
          settledEarly = true;
          return { outcome: "injected" as const, method: "session/prompt" as const };
        },
        (err: unknown) => {
          const classified = classifyError(err);
          if (classified.outcome === "unsupported") {
            this.steeringCap = "none";
          }
          if (settledEarly) {
            opts?.onLateReject?.(classified.code, classified.message);
          }
          return {
            outcome: classified.outcome,
            method: "session/prompt" as const,
            error: classified.message,
          };
        }
      );

      return await new Promise<SteerResult>((resolve) => {
        const timer = setTimeout(() => {
          settledEarly = true;
          resolve({ outcome: "injected", method: "session/prompt" });
        }, ackWindowMs);
        timer.unref?.();
        void guarded.then((result) => {
          if (!settledEarly) {
            clearTimeout(timer);
            settledEarly = true;
            resolve(result);
          }
        });
      });
    }

    return { outcome: "unsupported" };
  }

  private drainLanes(): void {
    if (this.isExecutingTurn) return;
    const nextTask = this.userLane.shift() ?? this.backgroundLane.shift();
    if (!nextTask) return;
    this.isExecutingTurn = true;
    void nextTask().finally(() => {
      this.isExecutingTurn = false;
      this.drainLanes();
    });
  }

  prompt(
    input: { text: string; images?: ImageAttachment[]; threadId?: string; priority?: TurnPriority },
    callbacks?: PromptCallbacks
  ): Promise<PromptResult> {
    const priority: TurnPriority = input.priority === "background" ? "background" : "user";
    const run = async (): Promise<PromptResult> => {
      const threadId = (input.threadId || "main").trim() || "main";
      const sessionId = await this.ensureThreadSession(threadId);
      this.activeSessionId = sessionId;
      this.activePriorityKind = priority;

      let fullText = input.text;
      const sys = this.readSystemPrompt();
      const sysHash = sys ? this.computeSystemPromptHash(sys) : "";
      const sysMetaKey = threadId === "main" ? "system_prompt_hash" : `system_prompt_hash:${threadId}`;
      const memMetaKey = threadId === "main" ? "memory_snapshot_hash" : `memory_snapshot_hash:${threadId}`;
      const connMetaKey = threadId === "main" ? "connectors_snapshot_hash" : `connectors_snapshot_hash:${threadId}`;
      const lastHash = sys ? this.db.getMeta(sysMetaKey) : null;
      const connectorsBlock = (this.opts.getActiveConnectorsSummary?.() || "").trim();
      const connectorsHash = this.computeSystemPromptHash(connectorsBlock);
      const lastConnectorsHash = this.db.getMeta(connMetaKey);

      const profile = this.db.getUserProfile();
      const profileBlock = formatCompactUserProfile(profile);
      const pinnedMemories = this.db.listPinnedMemories(30);
      const recentMemories = this.db.listMemories(20);
      const relevantMemories = input.text.trim()
        ? this.db.searchMemories({ query: input.text, limit: 10, matchAny: true })
        : [];

      const dedupeMemories = (lists: MemoryRecord[][]): MemoryRecord[] => {
        const seen = new Set<string>();
        const out: MemoryRecord[] = [];
        for (const list of lists) {
          for (const m of list) {
            if (seen.has(m.id)) continue;
            seen.add(m.id);
            out.push(m);
          }
        }
        return out;
      };

      const baseMemories = dedupeMemories([pinnedMemories, recentMemories]);
      const baseIds = new Set(baseMemories.map((m) => m.id));
      const allTurnMemories = dedupeMemories([baseMemories, relevantMemories]);
      const extraRelevantMemories = relevantMemories.filter((m) => !baseIds.has(m.id));

      const formatMemoryLine = (m: MemoryRecord) =>
        `- [${m.category}${m.pinned ? " ★" : ""}] ${m.content}`;
      const baseMemoryBlock = baseMemories.length ? baseMemories.map(formatMemoryLine).join("\n") : "";
      const fullMemoryBlock = allTurnMemories.length ? allTurnMemories.map(formatMemoryLine).join("\n") : "";
      const memHash = this.computeSystemPromptHash(`${profileBlock}\n---\n${baseMemoryBlock}`);
      const lastMemHash = this.db.getMeta(memMetaKey);

      const needsSys = this.sessionsNeedingSystemPrompt.has(threadId);
      const prefixParts: string[] = [];
      if (sys && (needsSys || lastHash !== sysHash)) {
        prefixParts.push(`[Instructions système]\n${sys}`);
        this.sessionsNeedingSystemPrompt.delete(threadId);
        this.db.setMeta(sysMetaKey, sysHash);
        const threadRecord = this.db.getThread(threadId);
        if (threadRecord && threadRecord.kind === "goal" && threadRecord.goalSummary) {
          prefixParts.push(`[Objectif autonome du fil : ${threadRecord.title}]\n${threadRecord.goalSummary}`);
        }
        if (profileBlock) {
          prefixParts.push(`[Profil utilisateur]\n${profileBlock}`);
        }
        if (fullMemoryBlock) {
          prefixParts.push(`[Mémoire utilisateur persistante]\n${fullMemoryBlock}`);
        }
        this.db.setMeta(memMetaKey, memHash);
      } else if (lastMemHash !== memHash) {
        if (profileBlock) {
          prefixParts.push(`[Profil utilisateur]\n${profileBlock}`);
        }
        prefixParts.push(
          fullMemoryBlock
            ? `[Mise à jour de la mémoire utilisateur]\n${fullMemoryBlock}`
            : `[Mise à jour de la mémoire utilisateur]\n(Aucune mémoire enregistrée.)`
        );
        this.db.setMeta(memMetaKey, memHash);
      } else if (extraRelevantMemories.length > 0) {
        prefixParts.push(
          `[Souvenirs pertinents pour ce message]\n${extraRelevantMemories.map(formatMemoryLine).join("\n")}`
        );
      }

      if (connectorsBlock && (needsSys || lastHash !== sysHash || lastConnectorsHash !== connectorsHash)) {
        prefixParts.push(
          `[Connecteurs natifs actifs — À UTILISER EN PRIORITÉ ABSOLUE AVANT LE NAVIGATEUR]\n${connectorsBlock}`
        );
        this.db.setMeta(connMetaKey, connectorsHash);
      } else if (!connectorsBlock && lastConnectorsHash && lastConnectorsHash !== connectorsHash) {
        this.db.setMeta(connMetaKey, connectorsHash);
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
      this.loggedAuditToolIds = new Set();
      this.activeThreadId = threadId;
      this.activeBrowserUrl = null;
      this.activeText = "";
      this.activeConcurrentPrompts = [];
      this.sawSubTurnBoundaryAfterText = false;

      try {
        let res = await this.sendRequest<{ stopReason?: string }>("session/prompt", {
          sessionId,
          prompt: contentBlocks,
        });

        // If one or more concurrent `session/prompt` steer requests were dispatched while this
        // turn was active (e.g. `agy acp` handoff where the older request resolves immediately
        // and transfers streaming ownership to the newer request), stay attached until ALL
        // handed-off prompts have completed so no streamed output is ever dropped.
        while (this.activeConcurrentPrompts.length > 0) {
          const nextSteer = this.activeConcurrentPrompts.shift()!;
          const steerFinal = await nextSteer;
          if (steerFinal?.stopReason) {
            res = steerFinal;
          }
        }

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
        this.activeSessionId = null;
        this.activePriorityKind = null;
        this.activeConcurrentPrompts = [];
        this.sawSubTurnBoundaryAfterText = false;
        if (this.pendingToolsRefresh && !this.closed && this.proc && !this.proc.killed) {
          this.pendingToolsRefresh = false;
          const prevProc = this.proc;
          this.resetProcessState("mcp tools updated");
          killProcessTree(prevProc);
        }
      }
    };

    return new Promise<PromptResult>((resolve, reject) => {
      const wrapped = async () => {
        try {
          resolve(await run());
        } catch (err) {
          reject(err);
        }
      };
      if (priority === "background") {
        this.backgroundLane.push(wrapped);
      } else {
        this.userLane.push(wrapped);
      }
      this.drainLanes();
    });
  }

  close(): void {
    this.closed = true;
    const prevProc = this.proc;
    this.resetProcessState("client closed");
    if (prevProc) {
      killProcessTree(prevProc);
    }
  }
}
