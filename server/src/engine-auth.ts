import { spawn, type ChildProcessWithoutNullStreams } from "node:child_process";
import crypto from "node:crypto";
import fs from "node:fs";
import os from "node:os";
import path from "node:path";
import readline from "node:readline";
import type { ConnectorSecretCipher } from "./connectors/crypto-store.js";
import { formatAcpRpcErrorMessage } from "./acp-client.js";
import type { HubDatabase } from "./db.js";
import {
  deleteEngineCredential,
  ensureEngineConfigDirs,
  getActiveEngineEnv,
  getPersistedAuthFileSignature,
  inspectPersistedEngineOAuth,
  killProcessTree,
  resolveAcpEngineLaunch,
  type AcpEngineId,
  type AcpEngineInfo,
  type EngineDetectorFn,
  type ResolvedEngineLaunch,
} from "./engines.js";

export type EngineAuthSessionStatus = "pending" | "completed" | "failed" | "expired";

export interface EngineAuthStartResult {
  ok: true;
  sessionId: string;
  engineId: AcpEngineId;
  authUrl: string;
  openedInBrowser: boolean;
  browserAvailable: boolean;
  status: "pending";
  instructions: string;
}

export interface EngineAuthStatusResult {
  ok: true;
  sessionId: string;
  engineId: AcpEngineId;
  status: EngineAuthSessionStatus;
  error?: string;
}

export interface BrowserTabEntry {
  id: string;
  type?: string;
  url: string;
  title?: string;
}

export interface EngineAuthManagerOptions {
  workspaceDir: string;
  enginesDir: string;
  homeDir?: string;
  cdpTarget: string;
  customDetector?: EngineDetectorFn;
  defaultAgyCommand?: string;
  defaultAgyArgs?: string[];
  sessionTtlMs?: number;
  urlCaptureTimeoutMs?: number;
  cdpPollIntervalMs?: number;
  fetchImpl?: typeof fetch;
  openBrowserUrl?: (url: string) => Promise<boolean>;
  probeBrowserAvailable?: () => Promise<boolean>;
  listBrowserTabs?: () => Promise<BrowserTabEntry[]>;
  closeBrowserTab?: (tabId: string) => Promise<void>;
  listEnginesInfo: () => AcpEngineInfo[];
  onAuthCompleted: (engineId: AcpEngineId, activate: boolean) => Promise<void>;
}

interface PendingRpc {
  resolve: (value: unknown) => void;
  reject: (err: Error) => void;
  timer: NodeJS.Timeout;
}

interface AuthSessionRecord {
  sessionId: string;
  engineId: AcpEngineId;
  mode: "acp_oauth" | "cli_login";
  status: EngineAuthSessionStatus;
  error?: string;
  authUrl: string;
  callbackPort: number | null;
  callbackPath: string;
  openedInBrowser: boolean;
  activateOnComplete: boolean;
  baselineAuthSignature: string;
  proc: ChildProcessWithoutNullStreams | null;
  rl: readline.Interface | null;
  shimDir: string | null;
  ttlTimer: NodeJS.Timeout | null;
  cdpPollTimer: NodeJS.Timeout | null;
  completionPromise: Promise<void>;
  inFlightComplete: Promise<void> | null;
  finalizePromise: Promise<void> | null;
  pendingRpcs: Map<number, PendingRpc>;
  createdAt: number;
}

const DEFAULT_SESSION_TTL_MS = 10 * 60_000;
const DEFAULT_URL_CAPTURE_TIMEOUT_MS = 10_000;
const DEFAULT_CDP_POLL_INTERVAL_MS = 1_000;
const OAUTH_URL_RE = /https:\/\/[^\s"'<>)\]]+/gi;
const SAFE_CALLBACK_QUERY_KEYS = new Set(["code", "state", "scope", "session_state", "authuser", "hd", "prompt"]);

function createUrlCaptureShimDir(): { shimDir: string; urlFile: string; browserBin: string } {
  const shimDir = fs.mkdtempSync(path.join(os.tmpdir(), "ruzu-auth-shim-"));
  try {
    if (process.platform !== "win32") fs.chmodSync(shimDir, 0o700);
  } catch {
    // Non-fatal
  }
  const urlFile = path.join(shimDir, "captured-url.txt");
  const posixScript =
    "#!/bin/sh\ntmp=\"${RUZU_AUTH_URL_FILE}.tmp.$$\"\nprintf '%s\\n' \"$1\" > \"$tmp\" && mv -f \"$tmp\" \"$RUZU_AUTH_URL_FILE\"\n";
  const xdgOpenPath = path.join(shimDir, "xdg-open");
  const openPath = path.join(shimDir, "open");
  fs.writeFileSync(xdgOpenPath, posixScript, { mode: 0o755 });
  fs.writeFileSync(openPath, posixScript, { mode: 0o755 });
  try {
    if (process.platform !== "win32") {
      fs.chmodSync(xdgOpenPath, 0o755);
      fs.chmodSync(openPath, 0o755);
    }
  } catch {
    // Non-fatal
  }

  let browserBin = xdgOpenPath;
  if (process.platform === "win32") {
    const winCmd = path.join(shimDir, "xdg-open.cmd");
    fs.writeFileSync(
      winCmd,
      '@echo off\r\nsetlocal EnableDelayedExpansion\r\nset "U=%~1"\r\n>"%RUZU_AUTH_URL_FILE%" echo(!U!\r\n',
      "utf8"
    );
    browserBin = winCmd;
  }
  return { shimDir, urlFile, browserBin };
}

function extractOAuthUrlFromText(text: string): string | null {
  const matches = text.match(OAUTH_URL_RE);
  if (!matches) return null;
  let fallback: string | null = null;
  for (const raw of matches) {
    const cleaned = raw.replace(/[.,;!?]+$/, "");
    try {
      const u = new URL(cleaned);
      if (u.protocol !== "https:") continue;
      if (
        /oauth|authorize|login|signin|auth\./i.test(u.href) ||
        u.searchParams.has("client_id") ||
        u.searchParams.has("redirect_uri")
      ) {
        if (hasLoopbackRedirectUri(u.href)) return u.href;
        if (!fallback) fallback = u.href;
      }
    } catch {
      // Skip invalid URLs
    }
  }
  return fallback;
}

function hasLoopbackRedirectUri(authUrl: string): boolean {
  return parseCallbackSpecFromAuthUrl(authUrl).port !== null;
}

function detectClaudeCliLoginMode(launch: ResolvedEngineLaunch): "claude_agent_acp" | "claude_cli" | null {
  const cmdBase = path.basename(launch.command || "").toLowerCase();
  const joined = `${cmdBase} ${(launch.args || []).join(" ")}`.toLowerCase();
  if (/claude-code-acp/.test(joined)) return null;
  if (/claude-agent-acp/.test(joined)) return "claude_agent_acp";
  if (/^claude(?:\.(?:exe|cmd|bat))?$/.test(cmdBase)) return "claude_cli";
  return null;
}

function parseCallbackSpecFromAuthUrl(authUrl: string): { port: number | null; callbackPath: string } {
  try {
    const parsed = new URL(authUrl);
    const redirectUri = parsed.searchParams.get("redirect_uri");
    if (!redirectUri) return { port: null, callbackPath: "/auth/callback" };
    const redir = new URL(redirectUri);
    if (redir.protocol !== "http:") return { port: null, callbackPath: "/auth/callback" };
    if (redir.hostname !== "localhost" && redir.hostname !== "127.0.0.1") {
      return { port: null, callbackPath: "/auth/callback" };
    }
    const portNum = Number(redir.port || "80");
    if (!Number.isInteger(portNum) || portNum < 1 || portNum > 65535) {
      return { port: null, callbackPath: "/auth/callback" };
    }
    return { port: portNum, callbackPath: redir.pathname || "/auth/callback" };
  } catch {
    return { port: null, callbackPath: "/auth/callback" };
  }
}

function buildSafeLocalCallbackUrl(
  rawCallbackUrl: string,
  expectedPort: number,
  expectedPath: string
): { localUrl: string; code: string } {
  let parsed: URL;
  try {
    parsed = new URL(rawCallbackUrl.trim());
  } catch {
    throw new Error("URL de retour invalide. Colle l'URL complète commençant par http://localhost:…");
  }

  if (parsed.protocol !== "http:" && parsed.protocol !== "https:") {
    throw new Error("Protocole de l'URL de retour non autorisé.");
  }
  if (parsed.hostname !== "localhost" && parsed.hostname !== "127.0.0.1") {
    throw new Error("L'URL de retour doit pointer vers localhost ou 127.0.0.1.");
  }

  const normalizedExpected = expectedPath.replace(/\/+$/, "") || "/";
  const normalizedActual = parsed.pathname.replace(/\/+$/, "") || "/";
  if (normalizedActual !== normalizedExpected) {
    throw new Error(`Chemin de callback inattendu (attendu : ${expectedPath}).`);
  }

  const oauthError = parsed.searchParams.get("error");
  if (oauthError) {
    const desc = parsed.searchParams.get("error_description");
    throw new Error(desc ? `Connexion refusée : ${desc}` : `Connexion refusée (${oauthError}).`);
  }

  const code = (parsed.searchParams.get("code") || "").trim();
  if (!code || code.length > 4096 || /[\r\n\0]/.test(code)) {
    throw new Error("Paramètre 'code' manquant ou invalide dans l'URL de retour.");
  }

  // Reconstruct strictly against loopback 127.0.0.1:<server-captured-port><server-captured-path> (ZERO SSRF)
  const localTarget = new URL(`http://127.0.0.1:${expectedPort}${expectedPath}`);
  for (const [k, v] of parsed.searchParams.entries()) {
    if (SAFE_CALLBACK_QUERY_KEYS.has(k) && v.length <= 4096 && !/[\r\n\0]/.test(v)) {
      localTarget.searchParams.set(k, v);
    }
  }
  return { localUrl: localTarget.toString(), code };
}

function buildInstructions(engineId: AcpEngineId, callbackPort: number | null, callbackPath: string): string {
  if (engineId === "codex") {
    const portPart = callbackPort ? `http://localhost:${callbackPort}${callbackPath}` : "http://localhost:1455/…";
    return `Connecte-toi à ChatGPT puis colle l'URL de retour (${portPart}) ci-dessous, ou utilise le navigateur Ruzu pour une validation automatique.`;
  }
  if (engineId === "claude") {
    const portPart = callbackPort ? `http://localhost:${callbackPort}${callbackPath}` : "http://localhost:…";
    return `Connecte-toi à ton compte Claude puis colle l'URL de retour (${portPart}) ci-dessous, ou utilise le navigateur Ruzu pour une validation automatique.`;
  }
  return "Connecte-toi à ton compte Google puis colle le code ou l'URL de retour ci-dessous, ou utilise le navigateur Ruzu.";
}

export class EngineAuthManager {
  private readonly sessions = new Map<string, AuthSessionRecord>();
  private readonly sessionTtlMs: number;
  private readonly urlCaptureTimeoutMs: number;
  private readonly cdpPollIntervalMs: number;
  private readonly fetchImpl: typeof fetch;

  constructor(
    private readonly db: HubDatabase,
    private readonly cipher: ConnectorSecretCipher,
    private readonly opts: EngineAuthManagerOptions
  ) {
    this.sessionTtlMs = opts.sessionTtlMs ?? DEFAULT_SESSION_TTL_MS;
    this.urlCaptureTimeoutMs = opts.urlCaptureTimeoutMs ?? DEFAULT_URL_CAPTURE_TIMEOUT_MS;
    this.cdpPollIntervalMs = opts.cdpPollIntervalMs ?? DEFAULT_CDP_POLL_INTERVAL_MS;
    this.fetchImpl = opts.fetchImpl ?? fetch;
  }

  private async checkBrowserAvailable(): Promise<boolean> {
    if (this.opts.probeBrowserAvailable) {
      return await this.opts.probeBrowserAvailable();
    }
    try {
      const controller = new AbortController();
      const t = setTimeout(() => controller.abort(), 1200);
      const res = await this.fetchImpl(`${this.opts.cdpTarget.replace(/\/+$/, "")}/json/version`, {
        signal: controller.signal,
      });
      clearTimeout(t);
      return res.ok;
    } catch {
      return false;
    }
  }

  private async openUrlInBrowser(url: string): Promise<boolean> {
    if (this.opts.openBrowserUrl) {
      return await this.opts.openBrowserUrl(url);
    }
    const endpoint = `${this.opts.cdpTarget.replace(/\/+$/, "")}/json/new?${encodeURIComponent(url)}`;
    try {
      const putRes = await this.fetchImpl(endpoint, { method: "PUT" });
      if (putRes.ok) return true;
    } catch {
      // Fallback to GET below
    }
    try {
      const getRes = await this.fetchImpl(endpoint, { method: "GET" });
      return getRes.ok;
    } catch {
      return false;
    }
  }

  private async listTabs(): Promise<BrowserTabEntry[]> {
    if (this.opts.listBrowserTabs) {
      return await this.opts.listBrowserTabs();
    }
    try {
      const controller = new AbortController();
      const t = setTimeout(() => controller.abort(), 1500);
      const res = await this.fetchImpl(`${this.opts.cdpTarget.replace(/\/+$/, "")}/json/list`, {
        signal: controller.signal,
      });
      clearTimeout(t);
      if (!res.ok) return [];
      const parsed = (await res.json()) as BrowserTabEntry[];
      return Array.isArray(parsed) ? parsed : [];
    } catch {
      return [];
    }
  }

  private async closeTab(tabId: string): Promise<void> {
    if (this.opts.closeBrowserTab) {
      await this.opts.closeBrowserTab(tabId);
      return;
    }
    try {
      await this.fetchImpl(`${this.opts.cdpTarget.replace(/\/+$/, "")}/json/close/${encodeURIComponent(tabId)}`);
    } catch {
      // Non-fatal
    }
  }

  private cleanupSessionResources(session: AuthSessionRecord): void {
    if (session.ttlTimer) {
      clearTimeout(session.ttlTimer);
      session.ttlTimer = null;
    }
    if (session.cdpPollTimer) {
      clearInterval(session.cdpPollTimer);
      session.cdpPollTimer = null;
    }
    for (const [id, pending] of session.pendingRpcs.entries()) {
      clearTimeout(pending.timer);
      pending.reject(new Error("Session d'authentification terminée."));
      session.pendingRpcs.delete(id);
    }
    try {
      session.rl?.close();
    } catch {
      // Ignore
    }
    session.rl = null;
    if (session.proc) {
      killProcessTree(session.proc);
    }
    session.proc = null;
    if (session.shimDir) {
      const dir = session.shimDir;
      session.shimDir = null;
      try {
        fs.rmSync(dir, { recursive: true, force: true });
      } catch {
        // Ignore
      }
    }
  }

  private startCdpAutoWatcher(session: AuthSessionRecord): void {
    if (!session.callbackPort) return;
    const expectedPath = session.callbackPath.replace(/\/+$/, "") || "/";
    const port = session.callbackPort;

    session.cdpPollTimer = setInterval(() => {
      if (session.status !== "pending" || session.inFlightComplete) return;
      void (async () => {
        const tabs = await this.listTabs();
        for (const tab of tabs) {
          if (!tab?.url) continue;
          let parsed: URL;
          try {
            parsed = new URL(tab.url);
          } catch {
            continue;
          }
          const isLoopback = parsed.hostname === "localhost" || parsed.hostname === "127.0.0.1";
          const tabPort = Number(parsed.port || (parsed.protocol === "https:" ? "443" : "80"));
          const tabPath = parsed.pathname.replace(/\/+$/, "") || "/";
          if (
            isLoopback &&
            tabPort === port &&
            tabPath === expectedPath &&
            (parsed.searchParams.has("code") || parsed.searchParams.has("error"))
          ) {
            if (session.cdpPollTimer) {
              clearInterval(session.cdpPollTimer);
              session.cdpPollTimer = null;
            }
            if (tab.id) {
              void this.closeTab(tab.id).catch(() => undefined);
            }
            try {
              await this.completeAuth(session.engineId, session.sessionId, tab.url, true);
            } catch (err) {
              // Never SIGTERM a live ACP child mid-token-exchange; only mark failed if it already exited
              if (session.status === "pending" && (!session.proc || session.proc.exitCode !== null)) {
                session.status = "failed";
                session.error = err instanceof Error ? err.message : String(err);
                this.cleanupSessionResources(session);
              }
            }
            return;
          }
        }
      })().catch(() => undefined);
    }, this.cdpPollIntervalMs);
    session.cdpPollTimer.unref?.();
  }

  private finalizeSuccess(session: AuthSessionRecord, activate: boolean): Promise<void> {
    if (session.status === "completed") return Promise.resolve();
    if (session.finalizePromise) return session.finalizePromise;
    const run = (async () => {
      // Remove any conflicting encrypted API key so the freshly persisted OAuth session is active
      if (session.engineId === "codex" || session.engineId === "claude") {
        deleteEngineCredential(this.db, session.engineId, { deleteOAuthFiles: false });
      }
      this.cleanupSessionResources(session);
      await this.opts.onAuthCompleted(session.engineId, activate);
      const updated = this.opts.listEnginesInfo().find((e) => e.id === session.engineId);
      if (!updated?.hasCredentials) {
        session.status = "failed";
        session.error =
          "La connexion s'est terminée mais aucune session persistante n'a été détectée sur la VM. Réessaie ou utilise une clé API.";
        throw new Error(session.error);
      }
      session.status = "completed";
      session.error = undefined;
    })().finally(() => {
      session.finalizePromise = null;
    });
    session.finalizePromise = run;
    return run;
  }

  async startAuth(
    engineId: AcpEngineId,
    options?: { openInBrowser?: boolean }
  ): Promise<EngineAuthStartResult> {
    if (engineId === "opencode") {
      throw new Error("OpenCode utilise une clé API (OPENROUTER_API_KEY). Colle ta clé dans la section Clé API.");
    }

    const engines = this.opts.listEnginesInfo();
    const target = engines.find((e) => e.id === engineId);
    if (!target || (!target.installed && engineId !== "agy")) {
      throw new Error(`Le moteur '${engineId}' n'est pas installé sur ta VM.`);
    }

    // Cancel any existing pending auth session for this engine to free callback port (e.g. 1455)
    this.cancelAuth(engineId);

    const openInBrowserRequested = Boolean(options?.openInBrowser);
    const browserAvailable = await this.checkBrowserAvailable();

    let session: AuthSessionRecord;
    if (engineId === "agy") {
      session = await this.startAgyCliLoginSession();
    } else if (engineId === "claude") {
      const launch = resolveAcpEngineLaunch("claude", {
        customDetector: this.opts.customDetector,
        enginesDir: this.opts.enginesDir,
      });
      const cliMode = detectClaudeCliLoginMode(launch);
      session = cliMode
        ? await this.startClaudeCliLoginSession(launch, cliMode)
        : await this.startAcpOAuthSession("claude");
    } else {
      session = await this.startAcpOAuthSession(engineId);
    }

    let openedInBrowser = false;
    if (openInBrowserRequested && browserAvailable) {
      openedInBrowser = await this.openUrlInBrowser(session.authUrl);
      session.openedInBrowser = openedInBrowser;
      if (openedInBrowser) {
        this.startCdpAutoWatcher(session);
      }
    }

    this.sessions.set(session.sessionId, session);
    session.ttlTimer = setTimeout(() => {
      if (session.status === "pending") {
        session.status = "expired";
        session.error = "La session de connexion a expiré. Relance la connexion.";
        this.cleanupSessionResources(session);
      }
    }, this.sessionTtlMs);
    session.ttlTimer.unref?.();

    return {
      ok: true,
      sessionId: session.sessionId,
      engineId,
      authUrl: session.authUrl,
      openedInBrowser,
      browserAvailable,
      status: "pending",
      instructions: buildInstructions(engineId, session.callbackPort, session.callbackPath),
    };
  }

  private async startAcpOAuthSession(engineId: "codex" | "claude"): Promise<AuthSessionRecord> {
    const launch = resolveAcpEngineLaunch(engineId, {
      customDetector: this.opts.customDetector,
      enginesDir: this.opts.enginesDir,
    });
    ensureEngineConfigDirs(this.opts.enginesDir);
    const baseEnv = getActiveEngineEnv(this.db, this.cipher, engineId, this.opts.enginesDir);
    const { shimDir, urlFile, browserBin } = createUrlCaptureShimDir();

    const childEnv: NodeJS.ProcessEnv = { ...process.env };
    for (const [k, v] of Object.entries(baseEnv)) {
      if (v === undefined) delete childEnv[k];
      else childEnv[k] = v;
    }
    // Strip API key during interactive OAuth sign-in so the ACP server performs subscription OAuth
    if (engineId === "codex") delete childEnv.OPENAI_API_KEY;
    if (engineId === "claude") delete childEnv.ANTHROPIC_API_KEY;

    childEnv.PATH = `${shimDir}${path.delimiter}${childEnv.PATH || ""}`;
    childEnv.RUZU_AUTH_URL_FILE = urlFile;
    childEnv.BROWSER = browserBin;

    const baselineAuthSignature = getPersistedAuthFileSignature(
      engineId,
      this.opts.enginesDir,
      this.opts.homeDir
    );

    fs.mkdirSync(this.opts.workspaceDir, { recursive: true });
    const proc = spawn(launch.command, launch.args, {
      cwd: this.opts.workspaceDir,
      stdio: ["pipe", "pipe", "pipe"],
      env: childEnv,
      shell: false,
      detached: process.platform !== "win32",
    });

    const pendingRpcs = new Map<number, PendingRpc>();
    let nextRpcId = 1;
    let capturedFromStream: string | null = null;
    let stderrTail = "";

    const rl = readline.createInterface({ input: proc.stdout });
    rl.on("line", (line) => {
      const trimmed = line.trim();
      if (!trimmed) return;
      try {
        const msg = JSON.parse(trimmed) as Record<string, unknown>;
        if (typeof msg.id === "number" && !msg.method) {
          const entry = pendingRpcs.get(msg.id);
          if (!entry) return;
          clearTimeout(entry.timer);
          pendingRpcs.delete(msg.id);
          if (msg.error) {
            entry.reject(new Error(formatAcpRpcErrorMessage(msg.error)));
          } else {
            entry.resolve(msg.result);
          }
          return;
        }
      } catch {
        // Non-JSON line — scan for OAuth URL
      }
      if (!capturedFromStream) {
        capturedFromStream = extractOAuthUrlFromText(trimmed);
      }
    });

    proc.stderr.on("data", (chunk: Buffer) => {
      const text = chunk.toString("utf8");
      stderrTail = (stderrTail + text).slice(-2000);
      if (!capturedFromStream) {
        capturedFromStream = extractOAuthUrlFromText(text);
      }
    });

    const sendRpc = <T = unknown>(method: string, params: Record<string, unknown>, timeoutMs: number): Promise<T> => {
      if (proc.killed) {
        return Promise.reject(new Error("Le processus ACP s'est arrêté."));
      }
      const id = nextRpcId++;
      return new Promise<T>((resolve, reject) => {
        const timer = setTimeout(() => {
          pendingRpcs.delete(id);
          reject(new Error(`Timeout ACP sur ${method}`));
        }, timeoutMs);
        timer.unref?.();
        pendingRpcs.set(id, { resolve: (v) => resolve(v as T), reject, timer });
        proc.stdin.write(JSON.stringify({ jsonrpc: "2.0", id, method, params }) + "\n");
      });
    };

    const cleanupFailure = () => {
      for (const [id, p] of pendingRpcs.entries()) {
        clearTimeout(p.timer);
        pendingRpcs.delete(id);
      }
      try {
        rl.close();
      } catch {
        // Ignore
      }
      killProcessTree(proc);
      try {
        fs.rmSync(shimDir, { recursive: true, force: true });
      } catch {
        // Ignore
      }
    };

    let initResult: { authMethods?: Array<{ id?: string; name?: string; description?: string }> };
    try {
      initResult = await sendRpc(
        "initialize",
        { protocolVersion: 1, clientCapabilities: {} },
        this.urlCaptureTimeoutMs
      );
    } catch (err) {
      cleanupFailure();
      throw new Error(
        `Impossible d'initialiser ${engineId} pour la connexion OAuth : ${err instanceof Error ? err.message : String(err)}`
      );
    }

    const methods = Array.isArray(initResult?.authMethods) ? initResult.authMethods : [];
    let selectedMethodId: string | null = null;
    if (engineId === "codex") {
      const chatgptMethod =
        methods.find((m) => typeof m.id === "string" && /^chat-?gpt$/i.test(m.id.trim())) ??
        methods.find((m) => typeof m.id === "string" && !/api[-_]?key/i.test(m.id));
      selectedMethodId = chatgptMethod?.id || "chat-gpt";
    } else {
      const oauthMethod = methods.find(
        (m) =>
          typeof m.id === "string" &&
          !/api[-_]?key/i.test(m.id) &&
          /oauth|claude|login|account|web|subscription|browser/i.test(`${m.id} ${m.name || ""}`)
      );
      if (!oauthMethod?.id) {
        cleanupFailure();
        throw new Error(
          "La version installée de Claude Code ACP prend uniquement en charge la connexion par clé API (ANTHROPIC_API_KEY). Colle ta clé API ci-dessous."
        );
      }
      selectedMethodId = oauthMethod.id;
    }

    const authState: { error: Error | null; settled: boolean } = { error: null, settled: false };
    const authRpcPromise = sendRpc("authenticate", { methodId: selectedMethodId }, this.sessionTtlMs)
      .then(() => {
        authState.settled = true;
      })
      .catch((err) => {
        authState.settled = true;
        authState.error = err instanceof Error ? err : new Error(String(err));
        throw authState.error;
      });
    // Avoid unhandled rejection before complete/watcher attaches
    authRpcPromise.catch(() => undefined);

    const authUrl = await this.waitForCapturedUrl({
      urlFile,
      getStreamUrl: () => capturedFromStream,
      isAborted: () => Boolean(authState.error) || (proc.exitCode !== null && !capturedFromStream),
    });

    if (!authUrl) {
      cleanupFailure();
      const combinedErr = `${authState.error?.message || ""}\n${stderrTail}`;
      if (/address\s+already\s+in\s+use|eaddrinuse/i.test(combinedErr)) {
        throw new Error(
          `Le port OAuth local (1455) est déjà occupé par une session précédente pour ${engineId}. Réessaie dans quelques secondes ou utilise une clé API.`
        );
      }
      if (authState.settled && !authState.error) {
        const currentInfo = this.opts.listEnginesInfo().find((e) => e.id === engineId);
        if (currentInfo?.hasCredentials) {
          throw new Error(
            `${currentInfo.name} est déjà connecté sur ta VM. Actualise les réglages pour l'activer.`
          );
        }
      }
      if (engineId === "claude") {
        throw new Error(
          authState.error?.message ||
            "La version installée de Claude Code ACP ne propose pas de lien OAuth interactif. Utilise ta clé API ANTHROPIC_API_KEY ci-dessous."
        );
      }
      throw new Error(
        authState.error?.message ||
          `Impossible de récupérer l'URL de connexion OAuth pour ${engineId}.${stderrTail ? ` (${stderrTail.slice(-180).trim()})` : ""}`
      );
    }

    const { port, callbackPath } = parseCallbackSpecFromAuthUrl(authUrl);
    const session: AuthSessionRecord = {
      sessionId: crypto.randomUUID(),
      engineId,
      mode: "acp_oauth",
      status: authState.settled && !authState.error ? "completed" : "pending",
      authUrl,
      callbackPort: port,
      callbackPath,
      openedInBrowser: false,
      activateOnComplete: true,
      baselineAuthSignature,
      proc,
      rl,
      shimDir,
      ttlTimer: null,
      cdpPollTimer: null,
      completionPromise: authRpcPromise,
      inFlightComplete: null,
      finalizePromise: null,
      pendingRpcs,
      createdAt: Date.now(),
    };

    proc.on("exit", (code) => {
      if (session.status === "pending" && !session.inFlightComplete && !session.finalizePromise) {
        if (code === 0 && authState.settled && !authState.error) {
          void this.finalizeSuccess(session, session.activateOnComplete).catch(() => undefined);
        } else {
          session.status = "failed";
          session.error = authState.error?.message || `Le processus de connexion s'est fermé (code ${code ?? "?"}).`;
          this.cleanupSessionResources(session);
        }
      }
    });

    // If authenticate resolves asynchronously on its own (e.g. external callback), finalize automatically
    void authRpcPromise.then(
      () => {
        if (session.status === "pending" && !session.inFlightComplete && !session.finalizePromise) {
          void this.finalizeSuccess(session, session.activateOnComplete).catch(() => undefined);
        }
      },
      (err) => {
        if (session.status === "pending" && !session.inFlightComplete && !session.finalizePromise) {
          session.status = "failed";
          session.error = err instanceof Error ? err.message : String(err);
          this.cleanupSessionResources(session);
        }
      }
    );

    return session;
  }

  private async startClaudeCliLoginSession(
    launch: ResolvedEngineLaunch,
    cliMode: "claude_agent_acp" | "claude_cli"
  ): Promise<AuthSessionRecord> {
    ensureEngineConfigDirs(this.opts.enginesDir);
    const baseEnv = getActiveEngineEnv(this.db, this.cipher, "claude", this.opts.enginesDir);
    const { shimDir, urlFile, browserBin } = createUrlCaptureShimDir();

    const childEnv: NodeJS.ProcessEnv = { ...process.env };
    for (const [k, v] of Object.entries(baseEnv)) {
      if (v === undefined) delete childEnv[k];
      else childEnv[k] = v;
    }
    // Explicitly strip ANTHROPIC_API_KEY so Claude CLI performs Claude subscription OAuth
    delete childEnv.ANTHROPIC_API_KEY;

    childEnv.PATH = `${shimDir}${path.delimiter}${childEnv.PATH || ""}`;
    childEnv.RUZU_AUTH_URL_FILE = urlFile;
    childEnv.BROWSER = browserBin;

    const spawnArgs =
      cliMode === "claude_agent_acp"
        ? [...launch.args.filter((a) => a !== "--acp"), "--cli", "auth", "login", "--claudeai"]
        : ["auth", "login", "--claudeai"];

    const baselineAuthSignature = getPersistedAuthFileSignature(
      "claude",
      this.opts.enginesDir,
      this.opts.homeDir
    );

    fs.mkdirSync(this.opts.workspaceDir, { recursive: true });
    const proc = spawn(launch.command, spawnArgs, {
      cwd: this.opts.workspaceDir,
      stdio: ["pipe", "pipe", "pipe"],
      env: childEnv,
      shell: false,
      detached: process.platform !== "win32",
    });

    const cleanupFailure = () => {
      killProcessTree(proc);
      try {
        fs.rmSync(shimDir, { recursive: true, force: true });
      } catch {
        // Ignore
      }
    };

    let capturedFromStream: string | null = null;
    let outputTail = "";
    const onChunk = (chunk: Buffer) => {
      const text = chunk.toString("utf8");
      outputTail = (outputTail + text).slice(-2000);
      const found = extractOAuthUrlFromText(text) ?? extractOAuthUrlFromText(outputTail.slice(-1200));
      if (
        found &&
        (!capturedFromStream || (!hasLoopbackRedirectUri(capturedFromStream) && hasLoopbackRedirectUri(found)))
      ) {
        capturedFromStream = found;
      }
    };
    proc.stdout.on("data", onChunk);
    proc.stderr.on("data", onChunk);

    const exitState: { settled: boolean; error: Error | null } = { settled: false, error: null };
    const exitPromise = new Promise<void>((resolve, reject) => {
      proc.on("error", (err) => {
        exitState.settled = true;
        exitState.error = err;
        reject(err);
      });
      proc.on("exit", (code) => {
        exitState.settled = true;
        if (code === 0) {
          resolve();
        } else {
          exitState.error = new Error(
            outputTail.trim().slice(-240) || `claude auth login a échoué (code ${code ?? "?"})`
          );
          reject(exitState.error);
        }
      });
    });
    exitPromise.catch(() => undefined);

    const authUrl = await this.waitForCapturedUrl({
      urlFile,
      getStreamUrl: () => capturedFromStream,
      isAborted: () => exitState.settled && !capturedFromStream,
    });

    if (!authUrl) {
      cleanupFailure();
      if (exitState.settled && !exitState.error) {
        const currentInfo = this.opts.listEnginesInfo().find((e) => e.id === "claude");
        if (currentInfo?.hasCredentials) {
          throw new Error(
            `${currentInfo.name} est déjà connecté sur ta VM. Actualise les réglages pour l'activer.`
          );
        }
      }
      throw new Error(
        exitState.error?.message || "Impossible de récupérer l'URL de connexion OAuth pour Claude Code."
      );
    }

    const { port, callbackPath } = parseCallbackSpecFromAuthUrl(authUrl);
    const session: AuthSessionRecord = {
      sessionId: crypto.randomUUID(),
      engineId: "claude",
      mode: "cli_login",
      status: "pending",
      authUrl,
      callbackPort: port,
      callbackPath,
      openedInBrowser: false,
      activateOnComplete: true,
      baselineAuthSignature,
      proc,
      rl: null,
      shimDir,
      ttlTimer: null,
      cdpPollTimer: null,
      completionPromise: exitPromise,
      inFlightComplete: null,
      finalizePromise: null,
      pendingRpcs: new Map(),
      createdAt: Date.now(),
    };

    void exitPromise.then(
      () => {
        if (session.status === "pending" && !session.inFlightComplete && !session.finalizePromise) {
          void this.finalizeSuccess(session, session.activateOnComplete).catch(() => undefined);
        }
      },
      (err) => {
        if (session.status === "pending" && !session.inFlightComplete && !session.finalizePromise) {
          if (this.hasFreshPersistedCredentials(session)) {
            void this.finalizeSuccess(session, session.activateOnComplete).catch(() => undefined);
            return;
          }
          session.status = "failed";
          session.error = err instanceof Error ? err.message : String(err);
          this.cleanupSessionResources(session);
        }
      }
    );

    return session;
  }

  private async startAgyCliLoginSession(): Promise<AuthSessionRecord> {
    const launch = resolveAcpEngineLaunch("agy", {
      customDetector: this.opts.customDetector,
      defaultAgyCommand: this.opts.defaultAgyCommand,
      defaultAgyArgs: this.opts.defaultAgyArgs,
      enginesDir: this.opts.enginesDir,
    });
    const { shimDir, urlFile, browserBin } = createUrlCaptureShimDir();
    const childEnv: NodeJS.ProcessEnv = {
      ...process.env,
      PATH: `${shimDir}${path.delimiter}${process.env.PATH || ""}`,
      RUZU_AUTH_URL_FILE: urlFile,
      BROWSER: browserBin,
    };

    const agyArgs =
      this.opts.defaultAgyCommand && this.opts.defaultAgyArgs?.length
        ? [...this.opts.defaultAgyArgs, "login", "--no-browser"]
        : ["login", "--no-browser"];

    const baselineAuthSignature = getPersistedAuthFileSignature(
      "agy",
      this.opts.enginesDir,
      this.opts.homeDir
    );

    fs.mkdirSync(this.opts.workspaceDir, { recursive: true });
    const proc = spawn(launch.command, agyArgs, {
      cwd: this.opts.workspaceDir,
      stdio: ["pipe", "pipe", "pipe"],
      env: childEnv,
      shell: false,
      detached: process.platform !== "win32",
    });

    let capturedFromStream: string | null = null;
    let outputTail = "";
    const onChunk = (chunk: Buffer) => {
      const text = chunk.toString("utf8");
      outputTail = (outputTail + text).slice(-2000);
      const found = extractOAuthUrlFromText(text) ?? extractOAuthUrlFromText(outputTail.slice(-1200));
      if (
        found &&
        (!capturedFromStream || (!hasLoopbackRedirectUri(capturedFromStream) && hasLoopbackRedirectUri(found)))
      ) {
        capturedFromStream = found;
      }
    };
    proc.stdout.on("data", onChunk);
    proc.stderr.on("data", onChunk);

    const exitState: { settled: boolean; error: Error | null } = { settled: false, error: null };
    const exitPromise = new Promise<void>((resolve, reject) => {
      proc.on("error", (err) => {
        exitState.settled = true;
        exitState.error = err;
        reject(err);
      });
      proc.on("exit", (code) => {
        exitState.settled = true;
        if (code === 0) {
          resolve();
        } else {
          exitState.error = new Error(outputTail.trim().slice(-240) || `agy login a échoué (code ${code ?? "?"})`);
          reject(exitState.error);
        }
      });
    });
    exitPromise.catch(() => undefined);

    const authUrl = await this.waitForCapturedUrl({
      urlFile,
      getStreamUrl: () => capturedFromStream,
      isAborted: () => exitState.settled && !capturedFromStream,
    });

    if (!authUrl) {
      killProcessTree(proc);
      try {
        fs.rmSync(shimDir, { recursive: true, force: true });
      } catch {
        // Ignore
      }
      throw new Error(
        exitState.error?.message || "Impossible de récupérer l'URL de connexion Google pour AGY."
      );
    }

    const { port, callbackPath } = parseCallbackSpecFromAuthUrl(authUrl);
    const session: AuthSessionRecord = {
      sessionId: crypto.randomUUID(),
      engineId: "agy",
      mode: "cli_login",
      status: "pending",
      authUrl,
      callbackPort: port,
      callbackPath,
      openedInBrowser: false,
      activateOnComplete: true,
      baselineAuthSignature,
      proc,
      rl: null,
      shimDir,
      ttlTimer: null,
      cdpPollTimer: null,
      completionPromise: exitPromise,
      inFlightComplete: null,
      finalizePromise: null,
      pendingRpcs: new Map(),
      createdAt: Date.now(),
    };

    void exitPromise.then(
      () => {
        if (session.status === "pending" && !session.inFlightComplete) {
          void this.finalizeSuccess(session, session.activateOnComplete).catch(() => undefined);
        }
      },
      (err) => {
        if (session.status === "pending" && !session.inFlightComplete) {
          session.status = "failed";
          session.error = err instanceof Error ? err.message : String(err);
          this.cleanupSessionResources(session);
        }
      }
    );

    return session;
  }

  private async waitForCapturedUrl(params: {
    urlFile: string;
    getStreamUrl: () => string | null;
    isAborted: () => boolean;
    preferLoopbackGraceMs?: number;
  }): Promise<string | null> {
    const deadline = Date.now() + this.urlCaptureTimeoutMs;
    const graceMs = params.preferLoopbackGraceMs ?? 1_200;
    let firstNonLoopbackStreamAt: number | null = null;
    let lastFallbackUrl: string | null = null;

    const readUrlFile = (): string | null => {
      try {
        if (fs.existsSync(params.urlFile)) {
          const raw = fs.readFileSync(params.urlFile, "utf8").trim();
          return extractOAuthUrlFromText(raw);
        }
      } catch {
        // Ignore transient read race
      }
      return null;
    };

    while (Date.now() < deadline) {
      const fromFile = readUrlFile();
      if (fromFile) return fromFile;

      const fromStream = params.getStreamUrl();
      if (fromStream) {
        if (hasLoopbackRedirectUri(fromStream)) return fromStream;
        lastFallbackUrl = fromStream;
        if (firstNonLoopbackStreamAt === null) {
          firstNonLoopbackStreamAt = Date.now();
        } else if (Date.now() - firstNonLoopbackStreamAt >= graceMs) {
          return fromStream;
        }
      }

      if (params.isAborted()) {
        return readUrlFile() ?? params.getStreamUrl() ?? lastFallbackUrl;
      }
      await new Promise((r) => setTimeout(r, 80));
    }
    return readUrlFile() ?? params.getStreamUrl() ?? lastFallbackUrl;
  }

  async completeAuth(
    engineId: AcpEngineId,
    sessionId: string,
    callbackUrlOrCode: string,
    activate = true
  ): Promise<void> {
    const session = this.sessions.get(sessionId);
    if (!session || session.engineId !== engineId) {
      throw new Error("Session de connexion introuvable ou expirée. Relance la connexion.");
    }
    if (session.status === "completed") {
      if (activate) {
        await this.opts.onAuthCompleted(engineId, true);
      }
      return;
    }
    if (session.status === "expired") {
      throw new Error("Session de connexion expirée. Relance la connexion.");
    }
    if (session.status === "failed") {
      throw new Error(session.error || "La session de connexion a échoué.");
    }

    if (session.inFlightComplete) {
      await session.inFlightComplete;
      return;
    }

    const rawInput = (callbackUrlOrCode || "").trim();
    if (!rawInput || rawInput.length > 8192 || /[\r\n\0]/.test(rawInput)) {
      throw new Error("URL de retour ou code d'autorisation invalide.");
    }

    session.activateOnComplete = activate;

    const runComplete = async (): Promise<void> => {
      if (session.mode === "acp_oauth") {
        if (!session.callbackPort) {
          throw new Error("Port de callback OAuth indisponible pour cette session.");
        }
        const { localUrl } = buildSafeLocalCallbackUrl(rawInput, session.callbackPort, session.callbackPath);
        await this.relayAndWaitForAcpOAuth(session, localUrl);
      } else {
        // CLI login (Claude Code / AGY): supports either localhost callback URL OR raw authorization code via stdin
        const looksLikeUrl = /^https?:\/\//i.test(rawInput);
        if (looksLikeUrl && session.callbackPort) {
          const { localUrl, code } = buildSafeLocalCallbackUrl(rawInput, session.callbackPort, session.callbackPath);
          await this.relayAndWaitForAcpOAuth(session, localUrl, { fallbackStdinCode: code });
        } else {
          if (!this.hasFreshPersistedCredentials(session)) {
            if (!session.proc || session.proc.killed || session.proc.exitCode !== null) {
              throw new Error(`Le processus de connexion ${session.engineId.toUpperCase()} n'est plus actif.`);
            }
            session.proc.stdin.write(`${rawInput}\n`);
            await this.waitForCompletionOrFreshCredentials(
              session,
              15_000,
              `Timeout lors de la validation ${session.engineId.toUpperCase()}.`
            );
          }
        }
      }

      await this.finalizeSuccess(session, activate);
    };

    session.inFlightComplete = runComplete().finally(() => {
      session.inFlightComplete = null;
    });

    try {
      await session.inFlightComplete;
    } catch (err) {
      if (session.status === "pending") {
        // Keep session pending on bad user-pasted URL so they can retry without restarting OAuth!
        // Only mark failed if child process actually exited.
        if (!session.proc || session.proc.exitCode !== null) {
          session.status = "failed";
          session.error = err instanceof Error ? err.message : String(err);
          this.cleanupSessionResources(session);
        }
      }
      throw err;
    }
  }

  private hasFreshPersistedCredentials(session: AuthSessionRecord): boolean {
    const sig = getPersistedAuthFileSignature(session.engineId, this.opts.enginesDir, this.opts.homeDir);
    if (sig === "absent" || sig === session.baselineAuthSignature) {
      return false;
    }
    return inspectPersistedEngineOAuth(session.engineId, this.opts.enginesDir, this.opts.homeDir).hasCredentials;
  }

  /**
   * Relays the callback to the local ACP/CLI server while racing:
   * 1) `session.completionPromise` (`authenticate` JSON-RPC response or CLI exit 0), AND
   * 2) a lightweight 200ms watcher detecting freshly-written valid persisted credentials on disk
   *    (with a 200ms flush-settle re-verification), so valid credentials written on disk finish
   *    immediately even if the child stalls its HTTP response, RPC reply, or process exit.
   * For CLI login sessions, optionally falls back to writing `fallbackStdinCode` on stdin if the
   * loopback fetch fails while the CLI child is still alive.
   */
  private async relayAndWaitForAcpOAuth(
    session: AuthSessionRecord,
    localUrl: string,
    opts?: { fallbackStdinCode?: string }
  ): Promise<void> {
    const fetchController = new AbortController();
    const fetchTimer = setTimeout(() => fetchController.abort(), 5_000);
    fetchTimer.unref?.();

    let fetchErr: Error | null = null;
    const fetchPromise = Promise.resolve()
      .then(() =>
        this.fetchImpl(localUrl, {
          method: "GET",
          redirect: "manual",
          signal: fetchController.signal,
        })
      )
      .then(() => undefined)
      .catch((err) => {
        fetchErr = err instanceof Error ? err : new Error(String(err));
      })
      .finally(() => {
        clearTimeout(fetchTimer);
      });

    await new Promise<void>((resolve, reject) => {
      let settled = false;
      let settleDelayTimer: NodeJS.Timeout | null = null;

      const finish = (err?: Error) => {
        if (settled) return;
        settled = true;
        clearInterval(pollTimer);
        clearTimeout(overallTimer);
        clearTimeout(fetchTimer);
        if (settleDelayTimer) clearTimeout(settleDelayTimer);
        try {
          fetchController.abort();
        } catch {
          // Ignore
        }
        if (err) reject(err);
        else resolve();
      };

      const checkFreshFile = () => {
        if (settled || settleDelayTimer) return;
        if (!this.hasFreshPersistedCredentials(session)) return;
        // Brief 200ms settle so atomic/non-atomic disk writes finish flushing complete JSON
        settleDelayTimer = setTimeout(() => {
          settleDelayTimer = null;
          if (settled) return;
          if (this.hasFreshPersistedCredentials(session)) {
            finish();
          }
        }, 200);
        settleDelayTimer.unref?.();
      };

      const pollTimer = setInterval(checkFreshFile, 200);
      pollTimer.unref?.();

      const overallTimer = setTimeout(() => {
        if (this.hasFreshPersistedCredentials(session)) {
          finish();
          return;
        }
        finish(
          new Error(
            fetchErr
              ? `Impossible de transmettre le callback OAuth au moteur local : ${fetchErr.message}`
              : "Timeout lors de la validation OAuth."
          )
        );
      }, 15_000);
      overallTimer.unref?.();

      // Path A: `authenticate` JSON-RPC response or CLI exit resolves
      void session.completionPromise.then(
        () => finish(),
        (err) => {
          if (this.hasFreshPersistedCredentials(session)) {
            finish();
            return;
          }
          finish(err instanceof Error ? err : new Error(String(err)));
        }
      );

      // On loopback fetch failure: fallback to stdin code for CLI sessions if alive,
      // or fail fast ONLY if the child process is already dead AND no fresh auth file exists.
      void fetchPromise.then(() => {
        if (settled) return;
        checkFreshFile();
        if (fetchErr) {
          const procAlive = Boolean(session.proc && !session.proc.killed && session.proc.exitCode === null);
          if (procAlive && opts?.fallbackStdinCode && !this.hasFreshPersistedCredentials(session)) {
            try {
              session.proc?.stdin.write(`${opts.fallbackStdinCode}\n`);
            } catch {
              // Ignore broken pipe
            }
            return;
          }
          if (!procAlive && !this.hasFreshPersistedCredentials(session)) {
            finish(
              new Error(`Impossible de transmettre le callback OAuth au moteur local : ${fetchErr.message}`)
            );
          }
        }
      });

      // Check immediately in case credentials were already written before completeAuth ran
      checkFreshFile();
    });
  }

  private async waitForCompletionOrFreshCredentials(
    session: AuthSessionRecord,
    timeoutMs: number,
    timeoutMessage: string
  ): Promise<void> {
    await new Promise<void>((resolve, reject) => {
      let settled = false;
      let settleDelayTimer: NodeJS.Timeout | null = null;

      const finish = (err?: Error) => {
        if (settled) return;
        settled = true;
        clearInterval(pollTimer);
        clearTimeout(overallTimer);
        if (settleDelayTimer) clearTimeout(settleDelayTimer);
        if (err) reject(err);
        else resolve();
      };

      const checkFreshFile = () => {
        if (settled || settleDelayTimer) return;
        if (!this.hasFreshPersistedCredentials(session)) return;
        settleDelayTimer = setTimeout(() => {
          settleDelayTimer = null;
          if (settled) return;
          if (this.hasFreshPersistedCredentials(session)) {
            finish();
          }
        }, 200);
        settleDelayTimer.unref?.();
      };

      const pollTimer = setInterval(checkFreshFile, 200);
      pollTimer.unref?.();

      const overallTimer = setTimeout(() => {
        if (this.hasFreshPersistedCredentials(session)) {
          finish();
          return;
        }
        finish(new Error(timeoutMessage));
      }, timeoutMs);
      overallTimer.unref?.();

      void session.completionPromise.then(
        () => finish(),
        (err) => {
          if (this.hasFreshPersistedCredentials(session)) {
            finish();
            return;
          }
          finish(err instanceof Error ? err : new Error(String(err)));
        }
      );

      checkFreshFile();
    });
  }

  getStatus(engineId: AcpEngineId, sessionId: string): EngineAuthStatusResult {
    const session = this.sessions.get(sessionId);
    if (!session || session.engineId !== engineId) {
      return {
        ok: true,
        sessionId,
        engineId,
        status: "expired",
        error: "Session de connexion introuvable ou expirée.",
      };
    }
    return {
      ok: true,
      sessionId: session.sessionId,
      engineId: session.engineId,
      status: session.status,
      ...(session.error ? { error: session.error } : {}),
    };
  }

  cancelAuth(engineId: AcpEngineId, sessionId?: string): void {
    for (const [id, session] of this.sessions.entries()) {
      if (session.engineId !== engineId) continue;
      if (sessionId && id !== sessionId) continue;
      if (session.status === "pending") {
        session.status = "expired";
        session.error = "Connexion annulée.";
      }
      this.cleanupSessionResources(session);
      this.sessions.delete(id);
    }
  }

  close(): void {
    for (const [id, session] of this.sessions.entries()) {
      this.cleanupSessionResources(session);
      this.sessions.delete(id);
    }
  }
}
