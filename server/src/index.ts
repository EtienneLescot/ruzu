import crypto from "node:crypto";
import fs from "node:fs";
import http from "node:http";
import os from "node:os";
import path from "node:path";
import { fileURLToPath, pathToFileURL } from "node:url";
import cors from "cors";
import cron from "node-cron";
import express, { type NextFunction, type Request, type Response } from "express";
import httpProxy from "http-proxy";
import { WebSocket, WebSocketServer } from "ws";
import { AcpClient } from "./acp-client.js";
import { ArtifactManager } from "./artifacts.js";
import {
  captureActivePageScreenshot,
  type CdpAtomicCredentialsFn,
  type CdpCheckPostLoginFn,
  type CdpGpmAutofillFn,
  type CdpInjectorFn,
  type CdpOtpInjectorFn,
  type CdpPasswordOnlyFn,
  type CdpScreenshotFn,
  type CdpSessionInjectorFn,
  type CdpSignupFn,
  type FindTabFn,
  type GpmLookupFn,
  type OpenUrlFn,
} from "./cdp-injector.js";
import { AcpConnectorGateway } from "./connectors/acp-gateway.js";
import { ExternalChannelsManager, type ExternalChannelsManagerOptions } from "./connectors/channels.js";
import { ConnectorSecretCipher } from "./connectors/crypto-store.js";
import { ConnectorManager } from "./connectors/manager.js";
import type { RemoteMcpClientOptions } from "./connectors/remote-mcp.js";
import { MultiAcpRouter } from "./multi-acp-router.js";
import {
  HubDatabase,
  type ActivityLogRecord,
  type ConnectorAutonomy,
  type ImageAttachment,
  type MemoryCategory,
  type MemoryRecord,
  type QuietHoursConfig,
  type RoutineKind,
  type ThreadKind,
  type ThreadStatus,
  type ToolEventRecord,
  type UserProfile,
} from "./db.js";
import {
  buildDiagnosticsSummary,
  normalizeDiagnosticPath,
  type DiagnosticSource,
} from "./diagnostics.js";
import {
  deleteEngineCredential,
  detectAcpEngines,
  getActiveEngineEnv,
  getEnginesDir,
  installAcpEngine,
  probeAgyLoginStatus,
  resolveAcpEngineLaunch,
  saveEngineCredential,
  VALID_ENGINE_IDS,
  type AcpEngineId,
  type EngineDetectorFn,
  type EngineExecFileFn,
} from "./engines.js";
import { EngineAuthManager, type BrowserTabEntry } from "./engine-auth.js";
import { buildPairUri, normalizePublicUrl, renderQrSvg, renderQrTerminal } from "./pairing.js";
import {
  assertSafeWebPushEndpoint,
  computeTomorrowMorningTimestamp,
  getOrCreateVapidKeys,
  getPushRelayUrl,
  getPushStatus,
  inferPushPlatform,
  sendPushNotification,
  validateWebPushKeys,
  type SendPushOptions,
} from "./push.js";
import { AuthFailureLimiter, extractClientIp, IpRateLimiter } from "./rate-limit.js";
import { ROUTINE_PRESETS, RoutineScheduler } from "./scheduler.js";
import { ChatOrchestrator } from "./chat-orchestrator.js";
import { normalizeDomain, type SealedVaultEnvelope } from "./vault-crypto.js";
import { resolveDefaultLoginUrl, VaultManager } from "./vault-manager.js";

export interface HubServerOptions {
  port?: number;
  host?: string;
  dbPath?: string;
  publicDir?: string;
  browserTarget?: string;
  cdpTarget?: string;
  authMode?: string;
  token?: string;
  publicUrl?: string;
  workspaceDir?: string;
  systemPromptPath?: string;
  acpCommand?: string;
  acpArgs?: string[];
  vaultFindTab?: FindTabFn;
  vaultInjectCdp?: CdpInjectorFn;
  vaultInjectAtomicCredentialsCdp?: CdpAtomicCredentialsFn;
  vaultInjectPasswordOnlyCdp?: CdpPasswordOnlyFn;
  vaultInjectOtpCdp?: CdpOtpInjectorFn;
  vaultInjectOtpAtomicCdp?: CdpOtpInjectorFn;
  vaultCheckPostLoginCdp?: CdpCheckPostLoginFn;
  vaultInjectSessionCdp?: CdpSessionInjectorFn;
  vaultGpmAutofillCdp?: CdpGpmAutofillFn;
  vaultGpmLookup?: GpmLookupFn;
  vaultSignupCdp?: CdpSignupFn;
  vaultOpenUrl?: OpenUrlFn;
  vaultApprovalTtlMs?: number;
  vaultPasswordTokenTtlMs?: number;
  routineOnceTickMs?: number;
  remoteMcpOptions?: RemoteMcpClientOptions;
  engineDetector?: EngineDetectorFn;
  enginesDir?: string;
  engineHomeDir?: string;
  engineExecFile?: EngineExecFileFn;
  engineAuthOptions?: {
    sessionTtlMs?: number;
    urlCaptureTimeoutMs?: number;
    cdpPollIntervalMs?: number;
    fetchImpl?: typeof fetch;
    openBrowserUrl?: (url: string) => Promise<boolean>;
    probeBrowserAvailable?: () => Promise<boolean>;
    listBrowserTabs?: () => Promise<BrowserTabEntry[]>;
    closeBrowserTab?: (tabId: string) => Promise<void>;
  };
  channelsOptions?: Pick<ExternalChannelsManagerOptions, "fetchImpl" | "assertWebhookUrl" | "enablePolling">;
  pushOptions?: SendPushOptions;
  sessionApprovalTtlMs?: number;
  captureBrowserScreenshot?: CdpScreenshotFn;
  gatewayHomeDir?: string;
  gatewayExecFile?: EngineExecFileFn;
  multiAcpIdleTtlMs?: number;
  idleDebounceMs?: number;
  steerAckWindowMs?: number;
  rateLimitNow?: () => number;
}

export interface HubServerHandle {
  app: express.Express;
  server: http.Server;
  db: HubDatabase;
  acp: AcpClient;
  scheduler: RoutineScheduler;
  vault: VaultManager;
  artifacts: ArtifactManager;
  connectors: ConnectorManager;
  channels: ExternalChannelsManager;
  port: number;
  close: () => Promise<void>;
}

const __filename = fileURLToPath(import.meta.url);
const __dirname = path.dirname(__filename);

/**
 * RFC 4180 CSV cell escaping with spreadsheet formula-injection neutralization (=, +, -, @, TAB, CR).
 */
export function escapeCsvCell(value: unknown): string {
  if (value === null || value === undefined) return "";
  let s = String(value);
  if (/^[\t\r ]*[=+\-@]|^[\t\r]/.test(s)) {
    s = `'${s}`;
  }
  if (/[",\r\n]/.test(s)) {
    return `"${s.replace(/"/g, '""')}"`;
  }
  return s;
}

export function formatActivityCsv(items: ActivityLogRecord[]): string {
  const header = "id,createdAt,category,status,toolName,title,detail,threadId,engineId,durationMs";
  const rows = items.map((item) =>
    [
      item.id,
      new Date(item.createdAt).toISOString(),
      item.category,
      item.status,
      item.toolName,
      item.title,
      item.detail,
      item.threadId ?? "",
      item.engineId ?? "",
      item.durationMs ?? "",
    ]
      .map(escapeCsvCell)
      .join(",")
  );
  return [header, ...rows].join("\r\n") + "\r\n";
}

function formatMemoriesMarkdown(profile: UserProfile, memories: MemoryRecord[]): string {
  const lines: string[] = [
    "# Ruzu · Sauvegarde Mémoire Souveraine",
    "",
    `_Exporté le ${new Date().toISOString()}_`,
    "",
    "## Profil utilisateur",
    "",
  ];
  const profileRows: Array<[string, string]> = [
    ["Nom", profile.displayName],
    ["Ton souhaité", profile.tone],
    ["Langue", profile.language],
    ["Fuseau horaire", profile.timezone],
    ["Contexte professionnel", profile.workContext],
    ["Signature email", profile.emailSignature],
    ["Préférences clés", profile.preferencesSummary],
  ];
  for (const [label, val] of profileRows) {
    if (val) lines.push(`- **${label}** : ${val}`);
  }
  lines.push("", "## Souvenirs persistants", "");
  if (memories.length === 0) {
    lines.push("_Aucun souvenir enregistré._");
  } else {
    const categories: Array<{ id: MemoryCategory; label: string }> = [
      { id: "preference", label: "Préférences" },
      { id: "fact", label: "Faits" },
      { id: "contact", label: "Contacts" },
      { id: "goal", label: "Objectifs" },
      { id: "instruction", label: "Instructions" },
    ];
    for (const cat of categories) {
      const group = memories.filter((m) => m.category === cat.id);
      if (group.length === 0) continue;
      lines.push(`### ${cat.label}`, "");
      for (const m of group) {
        const pinBadge = m.pinned ? "[Épinglé] " : "";
        lines.push(`- ${pinBadge}${m.content}`);
      }
      lines.push("");
    }
  }
  return lines.join("\n");
}

export async function createHubServer(opts: HubServerOptions = {}): Promise<HubServerHandle> {
  const port = opts.port ?? Number(process.env.AGY_HUB_PORT || 8787);
  const host = opts.host ?? (process.env.AGY_HUB_HOST || "0.0.0.0");
  const dataDir = process.env.DATA_DIR || "/data";
  const dbPath = opts.dbPath ?? path.join(dataDir, "agy-dots.sqlite");
  const publicDir =
    opts.publicDir ??
    process.env.PUBLIC_DIR ??
    (fs.existsSync("/app/public")
      ? "/app/public"
      : path.resolve(__dirname, "../public"));
  const browserTarget = opts.browserTarget ?? (process.env.BROWSER_TARGET || "http://browser:3000");
  const cdpTarget = opts.cdpTarget ?? (process.env.CDP_TARGET || "http://browser:9223");
  const authMode = opts.authMode ?? (process.env.AGY_DOTS_AUTH_MODE || "tailnet");
  const authToken = opts.token ?? (process.env.AGY_DOTS_TOKEN || "");
  const configuredPublicUrl = normalizePublicUrl(opts.publicUrl ?? (process.env.RUZU_PUBLIC_URL || ""));
  const workspaceDir = opts.workspaceDir ?? (process.env.WORKSPACE_DIR || "/workspace");
  const systemPromptPath =
    opts.systemPromptPath ??
    (fs.existsSync("/app/config/SYSTEM_PROMPT.md")
      ? "/app/config/SYSTEM_PROMPT.md"
      : path.resolve(__dirname, "../config/SYSTEM_PROMPT.md"));

  const db = new HubDatabase(dbPath);
  const hubDataDir = path.dirname(dbPath);
  const enginesDir = opts.enginesDir ?? getEnginesDir(hubDataDir);
  const engineHomeDir =
    opts.engineHomeDir ??
    opts.gatewayHomeDir ??
    (opts.engineDetector ? path.join(hubDataDir, "engine-home") : os.homedir());
  const pushOptions = opts.pushOptions;
  const secretCipher = new ConnectorSecretCipher(hubDataDir);
  const installingEngines = new Set<AcpEngineId>();
  const authInvalidatedEngines = new Set<AcpEngineId>();
  let cachedAgySignedIn: boolean | null = null;

  function listEnginesInfo() {
    return detectAcpEngines({
      customDetector: opts.engineDetector,
      enginesDir,
      homeDir: engineHomeDir,
      installingIds: installingEngines,
      invalidatedAuthIds: authInvalidatedEngines,
      cachedAgySignedIn,
      db,
      cipher: secretCipher,
    });
  }

  function buildAuthRequiredErrorMessage(engineId: AcpEngineId, engineName: string): string {
    if (engineId === "codex") {
      return "Connecte ton compte OpenAI Codex (abonnement ChatGPT ou clé API) avant de l'activer.";
    }
    if (engineId === "claude") {
      return "Connecte ton compte Claude Code (abonnement Claude ou clé API) avant de l'activer.";
    }
    if (engineId === "agy") {
      return "Connecte ton compte Google (AGY) avant de l'activer.";
    }
    return `Configure ta clé API ${engineName} avant de l'activer.`;
  }

  const savedEngineRaw = db.getMeta("active_acp_engine");
  let activeEngineId: AcpEngineId =
    savedEngineRaw && VALID_ENGINE_IDS.has(savedEngineRaw)
      ? (savedEngineRaw as AcpEngineId)
      : "agy";

  // Self-heal on startup if a non-AGY saved engine has no valid credentials while AGY is ready
  if (activeEngineId !== "agy") {
    const startupEngines = listEnginesInfo();
    const activeInfo = startupEngines.find((e) => e.id === activeEngineId);
    const agyInfo = startupEngines.find((e) => e.id === "agy");
    if ((!activeInfo?.installed || !activeInfo.hasCredentials) && agyInfo?.hasCredentials) {
      activeEngineId = "agy";
      db.setMeta("active_acp_engine", "agy");
    }
  }

  const initialLaunch = resolveAcpEngineLaunch(activeEngineId, {
    customDetector: opts.engineDetector,
    defaultAgyCommand: opts.acpCommand,
    defaultAgyArgs: opts.acpArgs,
    enginesDir,
  });

  const wss = new WebSocketServer({ noServer: true });
  const clients = new Set<WebSocket>();
  let chatOrchestrator: ChatOrchestrator | null = null;

  function broadcast(event: Record<string, unknown>): void {
    const raw = JSON.stringify(event);
    for (const client of clients) {
      if (client.readyState === WebSocket.OPEN) {
        client.send(raw);
      }
    }
    if (event.type === "vault:approval_resolved" && chatOrchestrator) {
      queueMicrotask(() => {
        void chatOrchestrator?.onApprovalsCleared().catch(() => undefined);
      });
    }
  }

  const serverStartedAtMs = Date.now();
  const SERVER_VERSION = "1.7.0";
  let connectors!: ConnectorManager;
  const acpGateway = new AcpConnectorGateway(db, secretCipher, {
    homeDir: opts.gatewayHomeDir,
    enginesDir,
    detectEngines: opts.engineDetector,
    execFileFn: opts.gatewayExecFile ?? opts.engineExecFile,
    getActiveEngineId: () => activeEngineId,
  });
  const multiAcpRouter = new MultiAcpRouter(db, secretCipher, {
    workspaceDir,
    systemPromptPath,
    enginesDir,
    detectEngines: opts.engineDetector,
    idleTtlMs: opts.multiAcpIdleTtlMs,
    getBridgedStdioServers: (engId) => acpGateway.listBridgedStdioForAcp(engId),
    onActivity: () => {
      broadcast({ type: "activity:updated", items: db.listActivity(80) });
    },
  });

  function buildActiveConnectorsSummaryForAgent(): string {
    try {
      const active = connectors
        .listPublicConnectors()
        .filter((c) => c.connected && c.enabled);
      if (active.length === 0) return "";
      const tools = connectors.listActiveMcpTools().map((t) => t.name);
      const toolSet = new Set(tools);
      const lines: string[] = [];
      for (const c of active) {
        if (c.id === "google_workspace") {
          const gTools = tools.filter((n) => /^(gmail|gcal|gdrive|gdocs|gsheets)_/.test(n));
          lines.push(
            `- Google Workspace (${c.accountLabel || "connecté"}, autonomie=${c.autonomy}) : utilise ${gTools.join(", ")} au lieu d'ouvrir mail.google.com / calendar / drive dans Chrome.`
          );
        } else if (c.id === "email_imap") {
          const eTools = tools.filter((n) => n.startsWith("email_"));
          lines.push(`- Email IMAP/SMTP (${c.accountLabel || "connecté"}, autonomie=${c.autonomy}) : utilise ${eTools.join(", ")}.`);
        } else if (c.kind === "remote_mcp") {
          const rTools = tools.filter((n) => n.startsWith(`${c.id}__`));
          if (rTools.length > 0) {
            lines.push(`- ${c.displayName} (${c.accountLabel || "MCP"}) : ${rTools.slice(0, 12).join(", ")}.`);
          }
        } else if (c.id === "web_fetch" && toolSet.has("web_fetch")) {
          lines.push(`- Lecture web rapide : web_fetch.`);
        }
      }
      return lines.join("\n");
    } catch {
      return "";
    }
  }

  const acp = new AcpClient(db, {
    workspaceDir,
    systemPromptPath,
    command: initialLaunch.command,
    args: initialLaunch.args,
    extraEnv: getActiveEngineEnv(db, secretCipher, activeEngineId, enginesDir),
    steerAckWindowMs: opts.steerAckWindowMs,
    getActiveEngineId: () => activeEngineId,
    getActiveConnectorsSummary: () => buildActiveConnectorsSummaryForAgent(),
    getExtraMcpServers: () => acpGateway.listBridgedStdioForAcp(activeEngineId),
    onActivity: () => {
      broadcast({ type: "activity:updated", items: db.listActivity(80) });
    },
  });

  async function switchActiveEngineInternal(targetId: AcpEngineId): Promise<void> {
    activeEngineId = targetId;
    db.setMeta("active_acp_engine", activeEngineId);
    const launch = resolveAcpEngineLaunch(activeEngineId, {
      customDetector: opts.engineDetector,
      defaultAgyCommand: opts.acpCommand,
      defaultAgyArgs: opts.acpArgs,
      enginesDir,
    });
    const extraEnv = getActiveEngineEnv(db, secretCipher, activeEngineId, enginesDir);
    await acp.configureEngine(launch.command, launch.args, extraEnv);
    const refreshed = listEnginesInfo();
    const targetInfo = refreshed.find((e) => e.id === activeEngineId);
    if (process.env.AGY_SKIP_WARMUP !== "1" && targetInfo?.installed && targetInfo.hasCredentials) {
      void acp.ensureReady("main").catch((err) => {
        console.error("[agy-hub] ACP restart warmup deferred:", err instanceof Error ? err.message : err);
      });
    }
  }

  const engineAuth = new EngineAuthManager(db, secretCipher, {
    workspaceDir,
    enginesDir,
    homeDir: engineHomeDir,
    cdpTarget,
    customDetector: opts.engineDetector,
    defaultAgyCommand: opts.acpCommand,
    defaultAgyArgs: opts.acpArgs,
    sessionTtlMs: opts.engineAuthOptions?.sessionTtlMs,
    urlCaptureTimeoutMs: opts.engineAuthOptions?.urlCaptureTimeoutMs,
    cdpPollIntervalMs: opts.engineAuthOptions?.cdpPollIntervalMs,
    fetchImpl: opts.engineAuthOptions?.fetchImpl,
    openBrowserUrl: opts.engineAuthOptions?.openBrowserUrl,
    probeBrowserAvailable: opts.engineAuthOptions?.probeBrowserAvailable,
    listBrowserTabs: opts.engineAuthOptions?.listBrowserTabs,
    closeBrowserTab: opts.engineAuthOptions?.closeBrowserTab,
    listEnginesInfo: () => listEnginesInfo(),
    onAuthCompleted: async (engineId, activate) => {
      authInvalidatedEngines.delete(engineId);
      if (engineId === "agy") {
        const probed = await probeAgyLoginStatus({
          command: opts.acpCommand,
          enginesDir,
          execFileImpl: opts.engineExecFile,
        }).catch(() => null);
        if (probed !== null) cachedAgySignedIn = probed;
      }
      const afterAuth = listEnginesInfo();
      const targetInfo = afterAuth.find((e) => e.id === engineId);
      if (!targetInfo?.hasCredentials) {
        return;
      }
      if (activate && (targetInfo.installed || engineId === "agy")) {
        await switchActiveEngineInternal(engineId);
      } else if (engineId === activeEngineId) {
        await switchActiveEngineInternal(activeEngineId);
      }
      const refreshed = listEnginesInfo();
      const engine = refreshed.find((e) => e.id === engineId) ?? null;
      broadcast({ type: "engines:updated", active: activeEngineId, engines: refreshed });
      broadcast({
        type: "engine:auth_completed",
        engineId,
        active: activeEngineId,
        engine,
        engines: refreshed,
      });
    },
  });

  wss.on("connection", (ws) => {
    const connectedAt = Date.now();
    clients.add(ws);
    try {
      db.recordDiagnostic({
        category: "ws",
        level: "info",
        name: "ws_open",
        metadata: { activeClients: clients.size },
      });
    } catch {
      // Non-fatal
    }
    ws.on("error", (err) => {
      try {
        db.recordDiagnostic({
          category: "ws",
          level: "error",
          name: "ws_error",
          durationMs: Date.now() - connectedAt,
          message: err instanceof Error ? err.message : String(err),
        });
      } catch {
        // Non-fatal
      }
    });
    ws.on("close", (code, reasonBuf) => {
      clients.delete(ws);
      const abnormal = code !== 1000 && code !== 1001;
      try {
        db.recordDiagnostic({
          category: "ws",
          level: abnormal ? "warn" : "info",
          name: "ws_close",
          statusCode: code,
          durationMs: Date.now() - connectedAt,
          message: reasonBuf ? reasonBuf.toString("utf8").slice(0, 120) : "",
        });
      } catch {
        // Non-fatal
      }
    });
    ws.send(
      JSON.stringify({
        type: "ready",
        acpReady: acp.isReady,
        steeringCapability: acp.steeringCapability,
      })
    );
  });

  const artifacts = new ArtifactManager(db, workspaceDir, (threadId) => {
    broadcast({ type: "artifacts:updated", threadId, artifacts: db.listArtifacts() });
  });

  let channels!: ExternalChannelsManager;

  function getNotificationPreferencesPayload() {
    return {
      ...db.getNotificationPrefs(),
      digestPendingCount: db.countNotificationDigest(),
    };
  }

  const scheduler = new RoutineScheduler(
    db,
    acp,
    (msg, routine) => {
      broadcast({ type: "routine:done", threadId: msg.thread_id, message: msg, routine });
      broadcast({ type: "threads:updated", threads: db.listThreads() });
    },
    () => {
      broadcast({ type: "activity:updated", items: db.listActivity(80) });
    },
    () => {
      broadcast({ type: "routines:updated", routines: db.listRoutines() });
    },
    {
      onceTickMs: opts.routineOnceTickMs,
      pushOptions: opts.pushOptions,
      onExternalAlert: async (msg, routine) => {
        await channels.forwardWatcherAlert({ routine, message: msg });
      },
      onDigestMessage: (msg, count) => {
        broadcast({ type: "routine:done", threadId: msg.thread_id, message: msg, digestCount: count });
        broadcast({ type: "threads:updated", threads: db.listThreads() });
      },
      onNotificationPrefsChanged: () => {
        broadcast({ type: "notifications:prefs_updated", preferences: getNotificationPreferencesPayload() });
      },
    }
  );

  const vault = new VaultManager(db, cdpTarget, broadcast, {
    findTab: opts.vaultFindTab,
    injectCdp: opts.vaultInjectCdp,
    injectAtomicCredentialsCdp: opts.vaultInjectAtomicCredentialsCdp,
    injectPasswordOnlyCdp: opts.vaultInjectPasswordOnlyCdp,
    injectOtpCdp: opts.vaultInjectOtpCdp,
    injectOtpAtomicCdp: opts.vaultInjectOtpAtomicCdp,
    checkPostLoginCdp: opts.vaultCheckPostLoginCdp,
    injectSessionCdp: opts.vaultInjectSessionCdp,
    gpmAutofillCdp: opts.vaultGpmAutofillCdp,
    gpmLookup: opts.vaultGpmLookup,
    signupCdp: opts.vaultSignupCdp,
    openUrl: opts.vaultOpenUrl,
    approvalTtlMs: opts.vaultApprovalTtlMs,
    passwordTokenTtlMs: opts.vaultPasswordTokenTtlMs,
    onApprovalRequested: (approval) => {
      void channels.forwardSentinelApproval(approval);
    },
  });

  channels = new ExternalChannelsManager(db, hubDataDir, {
    fetchImpl: opts.channelsOptions?.fetchImpl,
    assertWebhookUrl: opts.channelsOptions?.assertWebhookUrl,
    enablePolling: opts.channelsOptions?.enablePolling,
    onInboundMessage: async (inbound) => {
      const turn = await runChatTurn(inbound.text, undefined, { threadId: inbound.threadId });
      return {
        replyText: turn.assistantMessage.text,
        threadId: inbound.threadId,
        messageId: turn.assistantMessage.id,
      };
    },
    onSentinelChoice: (approvalId, choiceId) => vault.submitChoice(approvalId, choiceId),
    onSentinelReject: (approvalId, reason) => vault.rejectApproval(approvalId, reason),
    onChannelsChanged: (list) => {
      broadcast({ type: "channels:updated", channels: list });
    },
    onActivity: () => {
      broadcast({ type: "activity:updated", items: db.listActivity(80) });
    },
  });

  let lastConnectorToolSignature = "";
  connectors = new ConnectorManager(
    db,
    vault,
    path.dirname(dbPath),
    () => {
      broadcast({ type: "connectors:updated", connectors: connectors.listPublicConnectors() });
      try {
        const nextSig = connectors
          .listActiveMcpTools()
          .map((t) => t.name)
          .sort()
          .join(",");
        if (lastConnectorToolSignature && nextSig !== lastConnectorToolSignature) {
          acp.markToolsChanged();
          db.recordDiagnostic({
            category: "connector",
            level: "info",
            name: "mcp_tools_refreshed",
            message: `Active MCP toolset changed (${nextSig.split(",").filter(Boolean).length} tools)`,
          });
        }
        lastConnectorToolSignature = nextSig;
      } catch {
        // Non-fatal
      }
    },
    {
      onMemoriesChanged: () => {
        broadcast({ type: "memories:updated", memories: db.listMemories(200) });
      },
      onProfileChanged: () => {
        broadcast({ type: "profile:updated", profile: db.getUserProfile() });
      },
      onRoutinesChanged: () => {
        scheduler.reload();
        broadcast({ type: "routines:updated", routines: db.listRoutines() });
      },
      onActivity: () => {
        broadcast({ type: "activity:updated", items: db.listActivity(80) });
      },
      onSentinelSessionsChanged: () => {
        broadcast({ type: "sentinel:sessions", sessions: connectors.listActiveSentinelSessions() });
      },
      onRichBlockCreated: (threadId, block) => {
        broadcast({ type: "chat:visual", threadId, block });
      },
      captureBrowserImage: async () => {
        if (vault.listPendingApprovals().length > 0) {
          return null;
        }
        const captureFn = opts.captureBrowserScreenshot ?? captureActivePageScreenshot;
        return await captureFn(cdpTarget);
      },
      openUrlInVmBrowser: async (targetUrl: string) => {
        if (opts.vaultOpenUrl) {
          await opts.vaultOpenUrl(cdpTarget, targetUrl);
          return true;
        }
        const endpoint = `${cdpTarget.replace(/\/+$/, "")}/json/new?${encodeURIComponent(targetUrl)}`;
        try {
          const putRes = await fetch(endpoint, { method: "PUT" });
          if (putRes.ok) return true;
        } catch {
          // Fallback to GET below
        }
        try {
          const getRes = await fetch(endpoint, { method: "GET" });
          return getRes.ok;
        } catch {
          return false;
        }
      },
      getPublicVmUrl: () => configuredPublicUrl || null,
      getActiveEngineId: () => activeEngineId,
      gateway: acpGateway,
      multiAcpRouter,
      artifacts,
      remoteMcpOptions: opts.remoteMcpOptions,
      sessionApprovalTtlMs: opts.sessionApprovalTtlMs,
    }
  );

  const browserProxy = httpProxy.createProxyServer({
    target: browserTarget,
    ws: true,
    changeOrigin: true,
  });

  browserProxy.on("proxyRes", (proxyRes) => {
    delete proxyRes.headers["x-frame-options"];
    if (typeof proxyRes.headers["content-security-policy"] === "string") {
      proxyRes.headers["content-security-policy"] = proxyRes.headers[
        "content-security-policy"
      ].replace(/frame-ancestors[^;]*(;|$)/gi, "frame-ancestors 'self' https://* http://*;");
    }
  });

  browserProxy.on("error", (_err, _req, res) => {
    if (res && "writeHead" in res && !res.headersSent) {
      res.writeHead(502, { "Content-Type": "application/json" });
      res.end(JSON.stringify({ error: "Live browser upstream unavailable" }));
    }
  });

  const app = express();
  app.disable("x-powered-by");

  // Restrict CORS: native iOS/Android clients do not need wildcard CORS.
  // Allow explicit RUZU_ALLOWED_ORIGINS (comma-separated) only when configured.
  const allowedOrigins = new Set(
    (process.env.RUZU_ALLOWED_ORIGINS || "")
      .split(",")
      .map((s) => s.trim())
      .filter(Boolean)
  );
  if (allowedOrigins.size > 0) {
    app.use(
      cors({
        origin: (origin, cb) => {
          if (!origin || allowedOrigins.has(origin)) cb(null, true);
          else cb(null, false);
        },
      })
    );
  }
  app.use(
    express.json({
      limit: "25mb",
      verify: (req, _res, buf) => {
        (req as Request & { rawBody?: Buffer }).rawBody = buf;
      },
    })
  );

  // Initialize baseline MCP tool signature for change detection
  lastConnectorToolSignature = connectors
    .listActiveMcpTools()
    .map((t) => t.name)
    .sort()
    .join(",");

  // Sovereign HTTP diagnostics middleware: records /api/* errors (>=400 except expected 423 vault redaction) and slow calls (>=1500ms)
  app.use((req: Request, res: Response, next: NextFunction) => {
    if (!req.path.startsWith("/api/") || req.path.startsWith("/api/diagnostics")) {
      next();
      return;
    }
    const reqStartedAt = Date.now();
    const origJson = res.json.bind(res);
    res.json = ((body: unknown) => {
      if (body && typeof body === "object" && "error" in body) {
        res.locals.diagError = String((body as { error: unknown }).error ?? "");
      }
      return origJson(body);
    }) as Response["json"];

    res.on("finish", () => {
      const durationMs = Math.max(0, Date.now() - reqStartedAt);
      const status = res.statusCode;
      const isTurnRoute = req.path === "/api/messages" || req.path === "/api/takeover/done";
      const isExpectedVaultLock = status === 423 && req.path === "/api/browser/screenshot";
      const shouldLogError = status >= 400 && !isExpectedVaultLock;
      const shouldLogSlow = !isTurnRoute && status < 400 && durationMs >= 1500;
      if (!shouldLogError && !shouldLogSlow) return;
      try {
        db.recordDiagnostic({
          category: "http",
          level: status >= 500 ? "error" : "warn",
          name: `${req.method} ${normalizeDiagnosticPath(req.originalUrl || req.path)}`,
          statusCode: status,
          durationMs,
          message: typeof res.locals.diagError === "string" ? res.locals.diagError : "",
        });
      } catch {
        // Non-fatal
      }
    });
    next();
  });

  const liveBrowserCookieKey = crypto.randomBytes(32);

  function paramStr(value: string | string[] | undefined): string {
    return Array.isArray(value) ? (value[0] ?? "") : (value ?? "");
  }

  function timingSafeEquals(a: string, b: string): boolean {
    const da = crypto.createHash("sha256").update(a, "utf8").digest();
    const dbDigest = crypto.createHash("sha256").update(b, "utf8").digest();
    return crypto.timingSafeEqual(da, dbDigest);
  }

  function mintLiveBrowserCookie(ttlMs = 3600_000): string {
    const expHex = (Date.now() + ttlMs).toString(16);
    const macHex = crypto
      .createHmac("sha256", liveBrowserCookieKey)
      .update(expHex, "utf8")
      .digest("hex");
    return `${expHex}.${macHex}`;
  }

  function verifyLiveBrowserCookie(cookieHeader: string | undefined): boolean {
    if (!cookieHeader) return false;
    const match = cookieHeader.match(/(?:^|;\s*)ruzu_lb_session=([0-9a-f]+)\.([0-9a-f]{64})(?:;|$)/i);
    if (!match) return false;
    const [, expHex, macHex] = match;
    const exp = Number.parseInt(expHex, 16);
    if (!Number.isFinite(exp) || Date.now() >= exp) return false;
    const expected = crypto
      .createHmac("sha256", liveBrowserCookieKey)
      .update(expHex, "utf8")
      .digest("hex");
    return timingSafeEquals(macHex.toLowerCase(), expected);
  }

  function extractTokenFromIncoming(req: http.IncomingMessage): string {
    const auth = req.headers.authorization || "";
    if (auth.startsWith("Bearer ")) {
      return auth.slice("Bearer ".length).trim();
    }
    try {
      const u = new URL(req.url || "/", "http://127.0.0.1");
      return (u.searchParams.get("token") || "").trim();
    } catch {
      return "";
    }
  }

  function stripTokenQuery(rawUrl: string): string {
    try {
      const u = new URL(rawUrl, "http://127.0.0.1");
      if (!u.searchParams.has("token")) return rawUrl;
      u.searchParams.delete("token");
      const qs = u.searchParams.toString();
      return `${u.pathname}${qs ? `?${qs}` : ""}`;
    } catch {
      return rawUrl;
    }
  }

  function isLoopbackAddress(remote: string | undefined): boolean {
    return remote === "127.0.0.1" || remote === "::1" || remote === "::ffff:127.0.0.1";
  }

  function isTokenValid(candidate: string): boolean {
    if (!candidate) return false;
    if (authToken && timingSafeEquals(candidate, authToken)) return true;
    return Boolean(db.verifyDeviceToken(candidate));
  }

  function isAuthorized(req: Request): boolean {
    if (authMode !== "token") return true;
    if (!authToken && db.listPairedDevices().length === 0) return true;
    return isTokenValid(extractTokenFromIncoming(req));
  }

  function isLiveBrowserAuthorized(req: http.IncomingMessage): { ok: boolean; viaToken: boolean } {
    if (authMode !== "token") return { ok: true, viaToken: false };
    if (!authToken && db.listPairedDevices().length === 0) return { ok: true, viaToken: false };
    if (isTokenValid(extractTokenFromIncoming(req))) return { ok: true, viaToken: true };
    if (verifyLiveBrowserCookie(req.headers.cookie)) return { ok: true, viaToken: false };
    return { ok: false, viaToken: false };
  }

  function resolveEffectivePublicUrl(req: Request, requestedUrl?: string): string {
    const explicit = normalizePublicUrl(requestedUrl || "");
    if (explicit) return explicit;
    if (configuredPublicUrl) return configuredPublicUrl;
    const forwardedProto = (req.headers["x-forwarded-proto"] as string | undefined)?.split(",")[0]?.trim();
    const forwardedHost = (req.headers["x-forwarded-host"] as string | undefined)?.split(",")[0]?.trim();
    const hostHeader = forwardedHost || req.headers.host || "";
    if (!hostHeader || /^127\.0\.0\.1(?::\d+)?$|^localhost(?::\d+)?$/i.test(hostHeader)) {
      return "";
    }
    const proto = forwardedProto || (req.secure ? "https" : "https");
    return normalizePublicUrl(`${proto}://${hostHeader}`);
  }

  // Bounded-memory zero-friction rate limiters:
  // - Pairing exchange: max 10 requests / 15 min per IP
  // - Failed auth lockout: 30 failed attempts (401) in 10 min -> 10 min lockout (valid auth never counted)
  const pairExchangeLimiter = new IpRateLimiter({
    maxRequests: 10,
    windowMs: 15 * 60_000,
    maxEntries: 10_000,
    now: opts.rateLimitNow,
  });
  const authFailureLimiter = new AuthFailureLimiter({
    maxFailures: 30,
    windowMs: 10 * 60_000,
    lockoutMs: 10 * 60_000,
    maxEntries: 10_000,
    now: opts.rateLimitNow,
  });

  function requireAuth(req: Request, res: Response, next: NextFunction): void {
    const ip = extractClientIp(req);
    const lock = authFailureLimiter.check(ip);
    if (!lock.allowed) {
      res.setHeader("Retry-After", String(lock.retryAfterSeconds));
      res.status(429).json({ error: "Too many failed authentication attempts. Try again later." });
      return;
    }
    if (!isAuthorized(req)) {
      authFailureLimiter.recordFailure(ip);
      res.status(401).json({ error: "Unauthorized" });
      return;
    }
    next();
  }

  function requireLoopback(req: Request, res: Response, next: NextFunction): void {
    if (!isLoopbackAddress(req.socket.remoteAddress)) {
      res.status(403).json({ error: "Loopback only" });
      return;
    }
    next();
  }

  async function probeBrowserReady(): Promise<boolean> {
    try {
      const controller = new AbortController();
      const t = setTimeout(() => controller.abort(), 1500);
      const res = await fetch(`${cdpTarget}/json/version`, { signal: controller.signal });
      clearTimeout(t);
      return res.ok;
    } catch {
      return false;
    }
  }

  app.get("/api/health", async (req, res) => {
    const privileged = isLoopbackAddress(req.socket.remoteAddress) || isAuthorized(req);
    if (!privileged) {
      res.json({
        ok: true,
        serverName: "Ruzu",
      });
      return;
    }
    const browserReady = await probeBrowserReady();
    res.json({
      ok: true,
      serverName: "Ruzu",
      serverVersion: SERVER_VERSION,
      acpReady: acp.isReady,
      browserReady,
      authMode,
      sessionId: acp.currentSessionId,
      push: getPushStatus(db),
    });
  });

  async function buildBootstrapResponse(req: Request, requestedUrl?: string) {
    const { token, expiresAt } = db.createPairingBootstrap(5 * 60_000);
    const publicUrl = resolveEffectivePublicUrl(req, requestedUrl);
    const pairUri = buildPairUri(publicUrl, token);
    const [qrTerminal, qrSvg] = await Promise.all([
      renderQrTerminal(pairUri),
      renderQrSvg(pairUri),
    ]);
    return {
      ok: true,
      token,
      expiresAt,
      publicUrl,
      pairUri,
      qrTerminal,
      qrSvg,
    };
  }

  // Pairing bootstrap: loopback CLI (install.sh / ruzu-pair) or authenticated admin client
  app.post("/internal/pair/bootstrap", requireLoopback, async (req, res) => {
    const body = (req.body || {}) as { publicUrl?: string };
    try {
      res.json(await buildBootstrapResponse(req, body.publicUrl));
    } catch (err) {
      res.status(500).json({ error: err instanceof Error ? err.message : String(err) });
    }
  });

  app.post("/api/pair/bootstrap", requireAuth, async (req, res) => {
    const body = (req.body || {}) as { publicUrl?: string };
    try {
      res.json(await buildBootstrapResponse(req, body.publicUrl));
    } catch (err) {
      res.status(500).json({ error: err instanceof Error ? err.message : String(err) });
    }
  });

  // Public 1-scan QR pairing exchange: burns single-use 5-min bootstrapToken -> issues revocable deviceToken + pushE2eKey
  app.post("/api/pair/exchange", (req, res) => {
    const remoteIp = extractClientIp(req);
    const rate = pairExchangeLimiter.consume(remoteIp);
    if (!rate.allowed) {
      res.setHeader("Retry-After", String(rate.retryAfterSeconds));
      res.status(429).json({ error: "Too many pairing attempts. Try again later." });
      return;
    }

    const body = (req.body || {}) as {
      bootstrapToken?: string;
      deviceName?: string;
      platform?: string;
      devicePubkey?: string;
    };
    const bootstrapToken = typeof body.bootstrapToken === "string" ? body.bootstrapToken.trim() : "";
    if (!bootstrapToken || !db.consumePairingBootstrap(bootstrapToken)) {
      res.status(401).json({
        error: "Code d'appairage invalide ou expiré. Génère un nouveau QR code sur ta VM.",
      });
      return;
    }

    const created = db.createPairedDevice({
      name: body.deviceName,
      platform: body.platform,
      pubkey: body.devicePubkey,
    });
    res.status(201).json({
      ok: true,
      serverName: "Ruzu",
      authMode,
      deviceId: created.device.id,
      deviceName: created.device.name,
      deviceToken: created.deviceToken,
      pushE2eKey: created.pushE2eKey,
    });
  });

  app.get("/api/pair/devices", requireAuth, (_req, res) => {
    res.json({ devices: db.listPairedDevices() });
  });

  app.delete("/api/pair/devices/:id", requireAuth, (req, res) => {
    const ok = db.revokePairedDevice(paramStr(req.params.id));
    if (!ok) {
      res.status(404).json({ error: "Appareil introuvable" });
      return;
    }
    res.json({ ok: true, devices: db.listPairedDevices() });
  });

  app.get("/api/browser/tabs", requireAuth, async (_req, res) => {
    try {
      const controller = new AbortController();
      const t = setTimeout(() => controller.abort(), 2000);
      const r = await fetch(`${cdpTarget}/json/list`, { signal: controller.signal });
      clearTimeout(t);
      if (!r.ok) {
        res.status(502).json({ tabs: [] });
        return;
      }
      const list = (await r.json()) as Array<{
        id: string;
        type: string;
        title: string;
        url: string;
      }>;
      const tabs = list
        .filter((item) => item.type === "page" && !item.url.startsWith("devtools://"))
        .map((item) => ({ id: item.id, title: item.title, url: item.url }));
      res.json({ tabs });
    } catch {
      res.json({ tabs: [] });
    }
  });

  // Live Browser lightweight preview screenshot with strict Zero-Exposure Vault guard
  app.get("/api/browser/screenshot", requireAuth, async (_req, res) => {
    res.setHeader("Cache-Control", "no-store");
    res.setHeader("X-Content-Type-Options", "nosniff");

    // Zero-Exposure Guarantee: NEVER capture or expose the browser screen while any Vault approval is active
    const pendingVault = vault.listPendingApprovals();
    if (pendingVault.length > 0) {
      res.status(423).json({ ok: false, redacted: true, reason: "vault_active" });
      return;
    }

    try {
      const captureFn = opts.captureBrowserScreenshot ?? captureActivePageScreenshot;
      const jpeg = await captureFn(cdpTarget);
      if (!jpeg || jpeg.length === 0) {
        res.status(204).end();
        return;
      }
      res.setHeader("Content-Type", "image/jpeg");
      res.status(200).send(jpeg);
    } catch {
      res.status(204).end();
    }
  });

  // ---- Multi-Thread & Autonomous Goals ----

  app.get("/api/threads", requireAuth, (_req, res) => {
    res.json({ threads: db.listThreads() });
  });

  app.post("/api/threads", requireAuth, (req, res) => {
    const body = (req.body || {}) as {
      title?: string;
      kind?: ThreadKind;
      goalSummary?: string;
      pinned?: boolean;
    };
    const title = typeof body.title === "string" ? body.title.trim() : "";
    if (!title) {
      res.status(400).json({ error: "title required" });
      return;
    }
    try {
      const thread = db.createThread({
        title,
        kind: body.kind === "goal" ? "goal" : "chat",
        goalSummary: typeof body.goalSummary === "string" ? body.goalSummary : "",
        pinned: Boolean(body.pinned),
      });
      const threads = db.listThreads();
      broadcast({ type: "threads:updated", threads });
      res.status(201).json({ ok: true, thread, threads });
    } catch (err) {
      res.status(400).json({ error: err instanceof Error ? err.message : String(err) });
    }
  });

  app.patch("/api/threads/:id", requireAuth, (req, res) => {
    const id = paramStr(req.params.id);
    const body = (req.body || {}) as Partial<{
      title: string;
      status: ThreadStatus;
      goalSummary: string;
      pinned: boolean;
    }>;
    const thread = db.updateThread(id, body);
    if (!thread) {
      res.status(404).json({ error: "Thread not found" });
      return;
    }
    const threads = db.listThreads();
    broadcast({ type: "threads:updated", threads });
    res.json({ ok: true, thread, threads });
  });

  app.delete("/api/threads/:id", requireAuth, async (req, res) => {
    const id = paramStr(req.params.id);
    if (id === "main") {
      await acp.resetSession("main");
      const threads = db.listThreads();
      broadcast({ type: "thread:reset", threadId: "main" });
      broadcast({ type: "threads:updated", threads });
      res.json({ ok: true, threads });
      return;
    }
    const existing = db.getThread(id);
    if (!existing) {
      res.status(404).json({ error: "Thread not found" });
      return;
    }
    await acp.resetSession(id);
    db.deleteThread(id);
    const threads = db.listThreads();
    broadcast({ type: "threads:updated", threads });
    res.json({ ok: true, threads });
  });

  app.get("/api/messages/search", requireAuth, (req, res) => {
    const q = typeof req.query.q === "string" ? req.query.q.trim() : "";
    const threadId =
      typeof req.query.threadId === "string" && req.query.threadId.trim()
        ? req.query.threadId.trim()
        : undefined;
    const rawLimit = Number(req.query.limit || 20);
    const limit = Number.isFinite(rawLimit) ? Math.max(1, Math.min(rawLimit, 100)) : 20;
    const results = q ? db.searchMessagesCrossThread({ query: q, threadId, limit }) : [];
    res.json({ results });
  });

  app.get("/api/messages", requireAuth, (req, res) => {
    const threadId =
      typeof req.query.threadId === "string" && req.query.threadId.trim()
        ? req.query.threadId.trim()
        : "main";
    const rawLimit = Number(req.query.limit);
    const limit =
      req.query.limit !== undefined && Number.isFinite(rawLimit) && rawLimit > 0
        ? Math.max(1, Math.min(Math.floor(rawLimit), 200))
        : 50;
    const rawBefore = req.query.before ?? req.query.beforeId;
    const parsedBefore = rawBefore !== undefined ? Number(rawBefore) : NaN;
    const beforeId =
      Number.isFinite(parsedBefore) && parsedBefore > 0 ? Math.floor(parsedBefore) : undefined;
    const page = db.listMessagesPage(threadId, { limit, beforeId });
    const queuedItems = chatOrchestrator ? chatOrchestrator.listQueued(threadId) : [];
    res.json({
      messages: page.messages,
      threadId,
      hasMore: page.hasMore,
      nextBeforeId: page.nextBeforeId,
      activeRun: chatOrchestrator ? chatOrchestrator.getActiveRun(threadId) : null,
      queuedMessages: queuedItems.map((item, idx) => ({
        id: item.id,
        threadId: item.threadId,
        messageId: item.messageId,
        clientMessageId: item.clientMessageId,
        text: item.text,
        status: item.status,
        position: idx + 1,
        createdAt: item.createdAt,
      })),
      steeringCapability: acp.steeringCapability,
    });
  });

  app.get("/api/messages/queue", requireAuth, (req, res) => {
    const threadId =
      typeof req.query.threadId === "string" && req.query.threadId.trim()
        ? req.query.threadId.trim()
        : "main";
    const items = chatOrchestrator ? chatOrchestrator.listQueued(threadId) : [];
    res.json({
      threadId,
      steeringCapability: acp.steeringCapability,
      activeRun: chatOrchestrator ? chatOrchestrator.getActiveRun(threadId) : null,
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
  });

  app.post("/api/messages/queue/:id/prioritize", requireAuth, async (req, res) => {
    if (!chatOrchestrator) {
      res.status(503).json({ error: "Orchestrator not ready" });
      return;
    }
    const result = await chatOrchestrator.prioritizeQueuedMessage(paramStr(req.params.id));
    if (!result.ok) {
      res.status(404).json({ error: result.error || "Queued message not found" });
      return;
    }
    res.json({ ok: true, threadId: result.threadId });
  });

  app.delete("/api/messages/queue/:id", requireAuth, (req, res) => {
    if (!chatOrchestrator) {
      res.status(503).json({ error: "Orchestrator not ready" });
      return;
    }
    const result = chatOrchestrator.cancelQueuedMessage(paramStr(req.params.id));
    if (!result.ok) {
      res.status(404).json({ error: "Queued message not found" });
      return;
    }
    res.json({ ok: true, threadId: result.threadId });
  });

  app.delete("/api/messages", requireAuth, async (req, res) => {
    const threadId =
      typeof req.query.threadId === "string" && req.query.threadId.trim()
        ? req.query.threadId.trim()
        : "main";
    chatOrchestrator?.resetThread(threadId);
    await acp.resetSession(threadId);
    broadcast({ type: "thread:reset", threadId });
    broadcast({ type: "threads:updated", threads: db.listThreads() });
    res.json({ ok: true, threadId });
  });

  chatOrchestrator = new ChatOrchestrator(db, acp, {
    cdpTarget,
    idleDebounceMs: opts.idleDebounceMs,
    getActiveEngineId: () => activeEngineId,
    hasPendingApproval: () => vault.listPendingApprovals().length > 0,
    broadcast,
    onAuthError: (engineId) => {
      const id = (VALID_ENGINE_IDS.has(engineId) ? engineId : activeEngineId) as AcpEngineId;
      const before = listEnginesInfo().find((e) => e.id === id);
      // If OAuth session expired/failed at runtime, mark unauthenticated immediately
      if (before && before.authMethod !== "api_key") {
        authInvalidatedEngines.add(id);
      }
      const refreshed = listEnginesInfo();
      const info = refreshed.find((e) => e.id === id);
      broadcast({ type: "engines:updated", active: activeEngineId, engines: refreshed });
      const engineName = info?.name || id;
      const supportsOAuth = Boolean(info?.supportsOAuth);
      const oauthLabel = info?.oauthLabel ?? null;
      const envKeyName = info?.envKeyName ?? null;
      const recoveryMessage = supportsOAuth
        ? `Le moteur **${engineName}** nécessite une connexion avant de pouvoir répondre.\n\nAppuie sur **Connecter** ci-dessus (${oauthLabel || "connexion compte"}${envKeyName ? ` ou clé API ${envKeyName}` : ""}) ou reviens sur **AGY** dans **Paramètres → Ton IA**.`
        : `Le moteur **${engineName}** nécessite une clé API (${envKeyName || "clé API"}) avant de pouvoir répondre.\n\nAppuie sur **Connecter** ci-dessus ou reviens sur **AGY** dans **Paramètres → Ton IA**.`;
      return {
        engineId: id,
        engineName,
        supportsOAuth,
        oauthLabel,
        envKeyName,
        recoveryMessage,
      };
    },
    pushOptions,
  });

  async function runChatTurn(
    text: string,
    images?: ImageAttachment[],
    turnOpts?: { displayText?: string; threadId?: string; clientMessageId?: string | null }
  ): Promise<{
    userMessage: ReturnType<HubDatabase["addMessage"]>;
    assistantMessage: ReturnType<HubDatabase["addMessage"]>;
  }> {
    const res = await chatOrchestrator!.acceptMessage({
      text,
      displayText: turnOpts?.displayText,
      images,
      threadId: turnOpts?.threadId,
      clientMessageId: turnOpts?.clientMessageId,
      async: false,
    });
    return {
      userMessage: res.userMessage,
      assistantMessage:
        res.assistantMessage ??
        db.addMessage({
          threadId: turnOpts?.threadId || "main",
          role: "assistant",
          text: "(Action annulée)",
        }),
    };
  }

  app.post("/api/messages", requireAuth, async (req, res) => {
    const body = (req.body || {}) as {
      text?: string;
      images?: ImageAttachment[];
      threadId?: string;
      clientMessageId?: string;
      async?: boolean;
    };
    const text = typeof body.text === "string" ? body.text.trim() : "";
    const images = Array.isArray(body.images) ? body.images : [];
    const threadId = typeof body.threadId === "string" && body.threadId.trim() ? body.threadId.trim() : "main";
    const clientMessageId =
      typeof body.clientMessageId === "string" && body.clientMessageId.trim()
        ? body.clientMessageId.trim().slice(0, 128)
        : null;
    const preferHeader = String(req.headers.prefer || "").toLowerCase();
    const isAsync =
      body.async === true ||
      req.query.async === "true" ||
      req.query.async === "1" ||
      preferHeader.includes("respond-async");

    if (!text && images.length === 0) {
      res.status(400).json({ error: "text or images required" });
      return;
    }
    if (threadId !== "main" && !db.getThread(threadId)) {
      res.status(404).json({ error: "Thread not found" });
      return;
    }
    try {
      if (isAsync) {
        const accepted = await chatOrchestrator!.acceptMessage({
          text: text || "(Image envoyée)",
          images,
          threadId,
          clientMessageId,
          async: true,
        });
        res.status(202).json(accepted);
        return;
      }
      const result = await runChatTurn(text || "(Image envoyée)", images, { threadId, clientMessageId });
      res.json(result);
    } catch (err) {
      res.status(500).json({ error: err instanceof Error ? err.message : String(err) });
    }
  });

  app.post("/api/cancel", requireAuth, async (req, res) => {
    const body = (req.body || {}) as { threadId?: string };
    const threadId = typeof body.threadId === "string" && body.threadId.trim() ? body.threadId.trim() : undefined;
    if (chatOrchestrator) {
      await chatOrchestrator.cancelRun(threadId);
    } else {
      await acp.cancel(threadId);
    }
    res.json({ ok: true });
  });

  app.post("/api/takeover/done", requireAuth, async (req, res) => {
    const body = (req.body || {}) as { threadId?: string };
    const threadId = typeof body.threadId === "string" && body.threadId.trim() ? body.threadId.trim() : "main";
    try {
      const result = await runChatTurn("C'est bon, j'ai terminé dans le navigateur. Continue.", undefined, {
        threadId,
      });
      res.json(result);
    } catch (err) {
      res.status(500).json({ error: err instanceof Error ? err.message : String(err) });
    }
  });

  // ---- Proactive Watchers, One-Shot Reminders & Routines ----

  function parseRunAt(raw: unknown): number | null {
    if (raw === null || raw === undefined || raw === "") return null;
    if (typeof raw === "number" && Number.isFinite(raw) && raw > 0) return raw;
    if (typeof raw === "string") {
      const asNum = Number(raw);
      if (Number.isFinite(asNum) && asNum > 0) return asNum;
      const parsed = Date.parse(raw);
      if (Number.isFinite(parsed)) return parsed;
    }
    return Number.NaN;
  }

  app.get("/api/routines/presets", requireAuth, (_req, res) => {
    res.json({ presets: ROUTINE_PRESETS });
  });

  app.get("/api/routines", requireAuth, (_req, res) => {
    res.json({ routines: db.listRoutines() });
  });

  app.post("/api/routines", requireAuth, (req, res) => {
    const body = (req.body || {}) as {
      name?: string;
      cron?: string;
      prompt?: string;
      enabled?: boolean;
      kind?: RoutineKind;
      run_at?: number | string | null;
      runAt?: number | string | null;
      notify_only_if_relevant?: boolean;
      notifyOnlyIfRelevant?: boolean;
      thread_id?: string;
      threadId?: string;
    };
    const name = typeof body.name === "string" ? body.name.trim() : "";
    const expr = typeof body.cron === "string" ? body.cron.trim() : "";
    const prompt = typeof body.prompt === "string" ? body.prompt.trim() : "";
    const kind: RoutineKind =
      body.kind === "once" || body.kind === "watcher" ? body.kind : "recurring";
    const runAtVal = parseRunAt(body.run_at !== undefined ? body.run_at : body.runAt);

    if (!name || !prompt) {
      res.status(400).json({ error: "Invalid routine (name and prompt required)" });
      return;
    }
    if (kind === "once") {
      if (runAtVal === null || Number.isNaN(runAtVal)) {
        res.status(400).json({ error: "Invalid one-shot reminder (valid run_at timestamp required)" });
        return;
      }
    } else {
      if (!expr || !cron.validate(expr)) {
        res.status(400).json({ error: "Invalid routine (name, valid cron expression, and prompt required)" });
        return;
      }
      if (Number.isNaN(runAtVal)) {
        res.status(400).json({ error: "Invalid run_at value" });
        return;
      }
    }

    const notifyOnly =
      typeof body.notify_only_if_relevant === "boolean"
        ? body.notify_only_if_relevant
        : typeof body.notifyOnlyIfRelevant === "boolean"
          ? body.notifyOnlyIfRelevant
          : kind === "watcher";
    const threadId =
      typeof body.thread_id === "string" && body.thread_id.trim()
        ? body.thread_id.trim()
        : typeof body.threadId === "string" && body.threadId.trim()
          ? body.threadId.trim()
          : "main";

    const created = db.createRoutine({
      id: crypto.randomUUID(),
      name,
      cron: kind === "once" ? expr || "" : expr,
      prompt,
      enabled: body.enabled ?? true,
      kind,
      run_at: kind === "once" ? runAtVal : null,
      notify_only_if_relevant: notifyOnly,
      thread_id: threadId,
    });
    scheduler.reload();
    broadcast({ type: "routines:updated", routines: db.listRoutines() });
    res.status(201).json({ routine: created });
  });

  app.patch("/api/routines/:id", requireAuth, (req, res) => {
    const id = paramStr(req.params.id);
    const existing = db.getRoutine(id);
    if (!existing) {
      res.status(404).json({ error: "Routine not found" });
      return;
    }
    const body = (req.body || {}) as Partial<{
      name: string;
      cron: string;
      prompt: string;
      enabled: boolean;
      kind: RoutineKind;
      run_at: number | string | null;
      runAt: number | string | null;
      notify_only_if_relevant: boolean;
      notifyOnlyIfRelevant: boolean;
      thread_id: string;
      threadId: string;
    }>;

    if (body.name !== undefined && !String(body.name).trim()) {
      res.status(400).json({ error: "Invalid name" });
      return;
    }
    if (body.prompt !== undefined && !String(body.prompt).trim()) {
      res.status(400).json({ error: "Invalid prompt" });
      return;
    }

    const effectiveKind: RoutineKind =
      body.kind === "once" || body.kind === "watcher" || body.kind === "recurring"
        ? body.kind
        : existing.kind;

    const effectiveCron = body.cron !== undefined ? String(body.cron).trim() : existing.cron;
    if (effectiveKind !== "once" && (!effectiveCron || !cron.validate(effectiveCron))) {
      res.status(400).json({ error: "Invalid cron expression" });
      return;
    }

    const rawRunAt = body.run_at !== undefined ? body.run_at : body.runAt;
    let parsedRunAt: number | null | undefined;
    if (rawRunAt !== undefined) {
      const v = parseRunAt(rawRunAt);
      if (Number.isNaN(v)) {
        res.status(400).json({ error: "Invalid run_at value" });
        return;
      }
      parsedRunAt = v;
    }
    const effectiveRunAt = parsedRunAt !== undefined ? parsedRunAt : existing.run_at;
    if (effectiveKind === "once" && (effectiveRunAt === null || !Number.isFinite(effectiveRunAt))) {
      res.status(400).json({ error: "Invalid one-shot reminder (valid runAt required)" });
      return;
    }

    const notifyOnly =
      typeof body.notify_only_if_relevant === "boolean"
        ? body.notify_only_if_relevant
        : typeof body.notifyOnlyIfRelevant === "boolean"
          ? body.notifyOnlyIfRelevant
          : undefined;
    const threadId =
      typeof body.thread_id === "string"
        ? body.thread_id
        : typeof body.threadId === "string"
          ? body.threadId
          : undefined;

    const updated = db.updateRoutine(id, {
      name: body.name !== undefined ? String(body.name).trim() : undefined,
      cron: body.cron !== undefined ? String(body.cron).trim() : undefined,
      prompt: body.prompt !== undefined ? String(body.prompt).trim() : undefined,
      enabled: body.enabled,
      kind: body.kind,
      run_at: parsedRunAt,
      notify_only_if_relevant: notifyOnly,
      thread_id: threadId,
    });
    if (!updated) {
      res.status(404).json({ error: "Routine not found" });
      return;
    }
    scheduler.reload();
    const routines = db.listRoutines();
    broadcast({ type: "routines:updated", routines });
    res.json({ ok: true, routine: updated, routines });
  });

  app.get("/api/routines/:id/runs", requireAuth, (req, res) => {
    const id = paramStr(req.params.id);
    if (!db.getRoutine(id)) {
      res.status(404).json({ error: "Routine not found" });
      return;
    }
    const rawLimit = Number(req.query.limit || 20);
    const limit = Number.isFinite(rawLimit) ? Math.max(1, Math.min(rawLimit, 50)) : 20;
    const data = db.listRoutineRuns(id, limit);
    res.json(data);
  });

  app.post("/api/routines/:id/snooze", requireAuth, (req, res) => {
    const id = paramStr(req.params.id);
    const existing = db.getRoutine(id);
    if (!existing) {
      res.status(404).json({ error: "Routine not found" });
      return;
    }
    const body = (req.body || {}) as { minutes?: number; untilTomorrowMorning?: boolean };
    let runAt: number;
    let labelDetail: string;
    if (body.untilTomorrowMorning === true) {
      const tz = db.getNotificationPrefs().timezone || db.getUserProfile().timezone || "Europe/Paris";
      runAt = computeTomorrowMorningTimestamp(tz, 9, 0, Date.now());
      labelDetail = `Demain 9h00 (${tz})`;
    } else {
      const mins =
        typeof body.minutes === "number" && Number.isFinite(body.minutes)
          ? Math.max(1, Math.min(Math.round(body.minutes), 7 * 24 * 60))
          : 15;
      runAt = Date.now() + mins * 60_000;
      labelDetail = `Dans ${mins} min`;
    }

    const baseName = existing.name.replace(/\s*\(reporté\)\s*$/i, "").trim();
    const snoozed = db.createRoutine({
      id: crypto.randomUUID(),
      name: `${baseName} (reporté)`.slice(0, 120),
      cron: "",
      prompt: existing.prompt,
      enabled: true,
      kind: "once",
      run_at: runAt,
      notify_only_if_relevant: false,
      thread_id: existing.thread_id || "main",
    });
    scheduler.reload();
    db.addActivity({
      category: "routine",
      toolName: "routine_snooze",
      title: `Reporté · ${baseName}`,
      detail: labelDetail,
      status: "ok",
      threadId: existing.thread_id || "main",
    });
    const routines = db.listRoutines();
    broadcast({ type: "routines:updated", routines });
    broadcast({ type: "activity:updated", items: db.listActivity(80) });
    res.json({ ok: true, routine: snoozed, routines });
  });

  // ---- Quiet Hours & Notification Digest Preferences ----

  app.get("/api/notifications/preferences", requireAuth, (_req, res) => {
    res.json({ preferences: getNotificationPreferencesPayload() });
  });

  app.patch("/api/notifications/preferences", requireAuth, (req, res) => {
    const body = (req.body || {}) as Partial<QuietHoursConfig>;
    db.updateNotificationPrefs(body);
    const preferences = getNotificationPreferencesPayload();
    broadcast({ type: "notifications:prefs_updated", preferences });
    res.json({ ok: true, preferences });
  });

  app.delete("/api/routines/:id", requireAuth, (req, res) => {
    const ok = db.deleteRoutine(paramStr(req.params.id));
    if (!ok) {
      res.status(404).json({ error: "Routine not found" });
      return;
    }
    scheduler.reload();
    broadcast({ type: "routines:updated", routines: db.listRoutines() });
    res.json({ ok: true });
  });

  app.post("/api/routines/:id/run", requireAuth, async (req, res) => {
    const outcome = await scheduler.runNowDetailed(paramStr(req.params.id));
    if (!outcome.found) {
      res.status(404).json({ error: "Routine not found" });
      return;
    }
    if (outcome.error) {
      res.status(500).json({ error: outcome.error, routine: outcome.routine });
      return;
    }
    res.json({
      ok: true,
      silent: outcome.silent,
      message: outcome.message,
      routine: outcome.routine,
    });
  });

  // ---- Native Push Tokens (E2EE), Sovereign Web Push (VAPID), & Push Test ----

  const handleRegisterPushToken = (req: Request, res: Response) => {
    const body = (req.body || {}) as { token?: string; platform?: string; deviceId?: string };
    if (!body.token || typeof body.token !== "string" || !body.token.trim()) {
      res.status(400).json({ error: "token required" });
      return;
    }
    const cleanToken = body.token.trim();
    const platform = inferPushPlatform(cleanToken, body.platform);
    const incomingToken = extractTokenFromIncoming(req);
    const authDevice = incomingToken ? db.verifyDeviceToken(incomingToken) : null;
    const requestedDeviceId =
      typeof body.deviceId === "string" && body.deviceId.trim() ? body.deviceId.trim() : null;
    const resolvedDeviceId = authDevice?.id ?? requestedDeviceId;
    const pushE2eKey = resolvedDeviceId ? db.getPairedDevicePushKey(resolvedDeviceId) : null;

    db.upsertPushToken(cleanToken, platform, {
      deviceId: resolvedDeviceId,
      pushE2eKey,
    });
    res.json({ ok: true, platform, e2ee: Boolean(pushE2eKey), deviceId: resolvedDeviceId });
  };

  const handleDeletePushToken = (req: Request, res: Response) => {
    const body = (req.body || {}) as { token?: string };
    if (!body.token || typeof body.token !== "string" || !body.token.trim()) {
      res.status(400).json({ error: "token required" });
      return;
    }
    db.deletePushToken(body.token.trim());
    res.json({ ok: true });
  };

  app.post("/api/push/register", requireAuth, handleRegisterPushToken);
  app.delete("/api/push/register", requireAuth, handleDeletePushToken);
  app.post("/api/push-tokens", requireAuth, handleRegisterPushToken);
  app.delete("/api/push-tokens", requireAuth, handleDeletePushToken);

  app.get("/api/push/web/vapid-key", requireAuth, (_req, res) => {
    const { publicKey } = getOrCreateVapidKeys(db);
    res.json({ publicKey });
  });

  app.post("/api/push/web/subscribe", requireAuth, async (req, res) => {
    const body = (req.body || {}) as {
      endpoint?: string;
      keys?: { p256dh?: string; auth?: string };
      p256dh?: string;
      auth?: string;
    };
    const endpoint = typeof body.endpoint === "string" ? body.endpoint.trim() : "";
    const p256dh = typeof body.keys?.p256dh === "string"
      ? body.keys.p256dh.trim()
      : typeof body.p256dh === "string"
        ? body.p256dh.trim()
        : "";
    const auth = typeof body.keys?.auth === "string"
      ? body.keys.auth.trim()
      : typeof body.auth === "string"
        ? body.auth.trim()
        : "";

    if (!endpoint || !p256dh || !auth) {
      res.status(400).json({ ok: false, error: "endpoint, keys.p256dh et keys.auth requis." });
      return;
    }
    try {
      const assertFn = opts.pushOptions?.assertEndpointUrl ?? assertSafeWebPushEndpoint;
      const parsed = await assertFn(endpoint);
      validateWebPushKeys(p256dh, auth);
      db.upsertWebPushSubscription({ endpoint: parsed.toString(), p256dh, auth });
      res.json({ ok: true });
    } catch (err) {
      res.status(400).json({ ok: false, error: err instanceof Error ? err.message : String(err) });
    }
  });

  app.delete("/api/push/web/subscribe", requireAuth, (req, res) => {
    const body = (req.body || {}) as { endpoint?: string };
    const endpoint = typeof body.endpoint === "string" ? body.endpoint.trim() : "";
    if (!endpoint) {
      res.status(400).json({ ok: false, error: "endpoint required" });
      return;
    }
    db.deleteWebPushSubscription(endpoint);
    res.json({ ok: true });
  });

  app.post("/api/push/test", requireAuth, async (_req, res) => {
    const testPayload = {
      title: "Ruzu · Test de notification",
      body: "Les notifications temps réel fonctionnent !",
      type: "test",
      channel: "routines" as const,
      deepLink: "ruzu://settings",
    };
    const [pushSummary, channelsSummary] = await Promise.all([
      sendPushNotification(db, testPayload, opts.pushOptions),
      channels.sendTestNotification(testPayload),
    ]);
    const relayConfigured = Boolean(
      opts.pushOptions?.relayUrlOverride !== undefined
        ? opts.pushOptions.relayUrlOverride
        : getPushRelayUrl()
    );
    res.json({
      ok: true,
      sent: {
        fcm: pushSummary.fcm,
        apns: pushSummary.apns,
        web: pushSummary.web,
        telegram: channelsSummary.telegram,
        webhook: channelsSummary.webhook,
      },
      relayConfigured,
      details: [...pushSummary.details, ...channelsSummary.details],
    });
  });

  // ---- Omnichannel External Bridges (Telegram & Signed Webhooks) ----

  app.get("/api/channels", requireAuth, (_req, res) => {
    res.json({ channels: channels.listChannels() });
  });

  app.post("/api/channels/telegram", requireAuth, async (req, res) => {
    const body = (req.body || {}) as {
      botToken?: string;
      displayName?: string;
      forwardWatchers?: boolean;
      forwardSentinel?: boolean;
      skipVerify?: boolean;
    };
    try {
      const outcome = await channels.configureTelegram({
        botToken: body.botToken || "",
        displayName: body.displayName,
        forwardWatchers: body.forwardWatchers,
        forwardSentinel: body.forwardSentinel,
        skipVerify: Boolean(body.skipVerify),
      });
      res.json({ ok: true, ...outcome });
    } catch (err) {
      res.status(400).json({ ok: false, error: err instanceof Error ? err.message : String(err) });
    }
  });

  app.post("/api/channels/telegram/pairing-code", requireAuth, (_req, res) => {
    const outcome = channels.regenerateTelegramPairingCode();
    if (!outcome) {
      res.status(404).json({ ok: false, error: "Canal Telegram non configuré." });
      return;
    }
    res.json({ ok: true, ...outcome });
  });

  app.post("/api/channels/webhook", requireAuth, async (req, res) => {
    const body = (req.body || {}) as {
      displayName?: string;
      webhookUrl?: string;
      secret?: string;
      forwardWatchers?: boolean;
      forwardSentinel?: boolean;
    };
    try {
      const outcome = await channels.createWebhookChannel({
        displayName: body.displayName || "",
        webhookUrl: body.webhookUrl || "",
        secret: body.secret,
        forwardWatchers: body.forwardWatchers,
        forwardSentinel: body.forwardSentinel,
      });
      res.json({ ok: true, ...outcome });
    } catch (err) {
      res.status(400).json({ ok: false, error: err instanceof Error ? err.message : String(err) });
    }
  });

  app.post("/api/channels/webhook/:id/inbound", async (req, res) => {
    const id = paramStr(req.params.id);
    const rawBody =
      (req as Request & { rawBody?: Buffer }).rawBody ?? Buffer.from(JSON.stringify(req.body ?? {}), "utf8");
    const sigHeader =
      typeof req.headers["x-ruzu-signature"] === "string" ? req.headers["x-ruzu-signature"] : undefined;
    const body = (req.body || {}) as {
      text?: string;
      message?: string;
      body?: string;
      sender?: string;
      threadId?: string;
    };
    try {
      const outcome = await channels.handleWebhookInbound({
        channelId: id,
        rawBody,
        signatureHeader: sigHeader,
        body,
      });
      if (!outcome.ok) {
        res.status(outcome.status).json({ ok: false, error: outcome.error });
        return;
      }
      res.json(outcome);
    } catch (err) {
      res.status(500).json({ ok: false, error: err instanceof Error ? err.message : String(err) });
    }
  });

  app.patch("/api/channels/:id", requireAuth, (req, res) => {
    const id = paramStr(req.params.id);
    const body = (req.body || {}) as {
      enabled?: boolean;
      forwardWatchers?: boolean;
      forwardSentinel?: boolean;
    };
    const outcome = channels.updateChannel(id, body);
    if (!outcome) {
      res.status(404).json({ ok: false, error: "Canal externe introuvable." });
      return;
    }
    res.json({ ok: true, ...outcome });
  });

  app.delete("/api/channels/:id", requireAuth, (req, res) => {
    const id = paramStr(req.params.id);
    const outcome = channels.deleteChannel(id);
    if (!outcome.deleted) {
      res.status(404).json({ ok: false, error: "Canal externe introuvable." });
      return;
    }
    res.json({ ok: true, channels: outcome.channels });
  });

  async function probeLiveChromeGpm(): Promise<{
    signedIn: boolean;
    syncEnabled: boolean;
    passwordsSyncEnabled: boolean;
    accountHint: string | null;
    mode?: string;
    cdpReady?: boolean;
  } | null> {
    try {
      const controller = new AbortController();
      const t = setTimeout(() => controller.abort(), 1500);
      const res = await fetch(`${cdpTarget}/dot-chrome-status`, { signal: controller.signal });
      clearTimeout(t);
      if (!res.ok) return null;
      return (await res.json()) as {
        signedIn: boolean;
        syncEnabled: boolean;
        passwordsSyncEnabled: boolean;
        accountHint: string | null;
        mode?: string;
        cdpReady?: boolean;
      };
    } catch {
      return null;
    }
  }

  let googleWatchTimer: NodeJS.Timeout | null = null;

  function startGoogleSignInWatcher() {
    if (googleWatchTimer) clearInterval(googleWatchTimer);
    const deadline = Date.now() + 6 * 60_000;
    googleWatchTimer = setInterval(async () => {
      if (Date.now() > deadline) {
        if (googleWatchTimer) clearInterval(googleWatchTimer);
        googleWatchTimer = null;
        return;
      }
      const live = await probeLiveChromeGpm();
      if (live?.signedIn && live.mode !== "clean-signin") {
        if (googleWatchTimer) clearInterval(googleWatchTimer);
        googleWatchTimer = null;
        const updated = await resolveLiveGpmConfig();
        broadcast({ type: "extensions:gpm_updated", gpm: updated });
      }
    }, 2500);
  }

  async function resolveLiveGpmConfig() {
    const stored = db.getGpmConfig();
    const live = await probeLiveChromeGpm();
    if (!live) return stored;
    // Live Chrome profile is the single source of truth for Google sign-in & password sync,
    // while `enabled` remains an EXPLICIT user authorization (signing into Google on the web
    // does NOT automatically authorize Google Password Manager!).
    const googleConnected = Boolean(live.signedIn);
    const passwordsSyncEnabled = Boolean(live.passwordsSyncEnabled);
    const enabled = googleConnected ? stored.enabled : false;
    const accountHint = googleConnected ? live.accountHint || stored.accountHint : null;
    if (
      stored.googleConnected !== googleConnected ||
      stored.passwordsSyncEnabled !== passwordsSyncEnabled ||
      stored.enabled !== enabled ||
      stored.accountHint !== accountHint
    ) {
      return db.updateGpmConfig({
        googleConnected,
        passwordsSyncEnabled,
        enabled,
        accountHint,
      });
    }
    return stored;
  }

  // Extension: Live Google Password Manager (explicit authorization + Chrome sync state)
  app.get("/api/extensions/gpm", requireAuth, async (_req, res) => {
    res.json({ gpm: await resolveLiveGpmConfig() });
  });

  app.patch("/api/extensions/gpm", requireAuth, async (req, res) => {
    const body = (req.body || {}) as Partial<{
      enabled: boolean;
      googleConnected: boolean;
      passwordsSyncEnabled: boolean;
      accountHint: string | null;
      autoApproveLogins: boolean;
      allowAccountCreation: boolean;
    }>;
    const live = await probeLiveChromeGpm();
    const patch = { ...body };
    if (live) {
      patch.googleConnected = live.signedIn;
      patch.passwordsSyncEnabled = live.passwordsSyncEnabled;
      if (!live.signedIn) {
        patch.enabled = false;
        patch.accountHint = null;
      } else if (live.accountHint) {
        patch.accountHint = live.accountHint;
      }
    }
    const updated = db.updateGpmConfig(patch);
    broadcast({ type: "extensions:gpm_updated", gpm: updated });
    res.json({ gpm: updated });
  });

  // Smart 1-button activation for Google Password Manager:
  // - Already signed into Google & Chrome passwords synced -> immediately authorizes Dot (200)
  // - Already signed into Google web, sync not active yet -> authorizes Dot + asks Dot to finish Chrome profile sync (202)
  // - Not signed into Google yet -> authorizes Dot + asks Dot to sign into Google & activate Chrome sync (202)
  app.post("/api/extensions/gpm/activate", requireAuth, async (_req, res) => {
    const live = await probeLiveChromeGpm();
    const googleConnected = Boolean(live?.signedIn);
    const passwordsSyncEnabled = Boolean(live?.passwordsSyncEnabled);
    const accountHint = googleConnected ? live?.accountHint || db.getGpmConfig().accountHint : null;

    const updated = db.updateGpmConfig({
      enabled: true,
      googleConnected,
      passwordsSyncEnabled,
      accountHint,
    });
    broadcast({ type: "extensions:gpm_updated", gpm: updated });

    if (googleConnected && passwordsSyncEnabled) {
      res.json({ ok: true, mode: "authorized", gpm: updated });
      return;
    }

    const mode = googleConnected ? "sync_activation" : "full_login_and_sync";
    const prompt = googleConnected
      ? "L'utilisateur vient d'autoriser Google Password Manager dans Ruzu et son compte Google est déjà connecté dans le navigateur. " +
        "Finalise uniquement la synchronisation du profil Chrome pour activer le gestionnaire de mots de passe : " +
        "regarde si une bulle/onglet de connexion profil Chrome ('Continuer en tant que...' / 'Activer la synchronisation' / chrome://settings/syncSetup) est ouvert ou ouvre les paramètres de synchro Chrome, " +
        "et active la synchronisation via cua-driver ou le navigateur (sans jamais montrer le navigateur sauf blocage imprévu). Vérifie ensuite avec gpm_status et confirme en une phrase simple."
      : "L'utilisateur souhaite activer Google Password Manager dans Ruzu. " +
        "Connecte-le d'abord à son compte Google (https://accounts.google.com/) en utilisant les modales sécurisées (identifiants + 2FA, sans ouvrir le navigateur), " +
        "puis finalise l'activation de la synchronisation Chrome ('Continuer en tant que...' / 'Activer la synchronisation') via cua-driver ou le navigateur. " +
        "Vérifie ensuite avec gpm_status, appelle vault_mark_connected pour google.com et confirme en une phrase simple.";

    res.status(202).json({ ok: true, mode, gpm: updated });
    void runChatTurn(prompt, undefined, { displayText: "Active Google Password Manager" })
      .then(async () => {
        const refreshed = await resolveLiveGpmConfig();
        broadcast({ type: "extensions:gpm_updated", gpm: refreshed });
      })
      .catch((err) => {
        console.error("[agy-hub] gpm activate turn failed:", err instanceof Error ? err.message : err);
      });
  });

  app.post("/api/extensions/gpm/start-google-auth", requireAuth, async (_req, res) => {
    try {
      const result = await vault.startGoogleAuthSession();
      startGoogleSignInWatcher();
      res.json(result);
    } catch (err) {
      res.status(500).json({ error: err instanceof Error ? err.message : String(err) });
    }
  });

  app.post("/api/extensions/gpm/finish-google-auth", requireAuth, async (_req, res) => {
    try {
      if (googleWatchTimer) {
        clearInterval(googleWatchTimer);
        googleWatchTimer = null;
      }
      await vault.finishGoogleAuthSession();
      const gpm = await resolveLiveGpmConfig();
      broadcast({ type: "extensions:gpm_updated", gpm });
      res.json({ ok: true, gpm });
    } catch (err) {
      res.status(500).json({ error: err instanceof Error ? err.message : String(err) });
    }
  });

  // Connected sites (100% on-device login + 2FA -> persistent Chrome VM session)
  app.get("/api/connections", requireAuth, async (_req, res) => {
    const activeTab = await vault.getActiveWebTabInfo();
    res.json({
      sites: db.listConnectedSites(),
      activeTab,
    });
  });

  app.post("/api/connections/start", requireAuth, async (req, res) => {
    const body = (req.body || {}) as { domain?: string; url?: string };
    const approval = await vault.startPunctualAuthSession(body.domain, body.url);
    if (!approval) {
      res.status(400).json({ error: "Indique un site à connecter (ex. amazon.fr ou github.com)." });
      return;
    }
    res.json({ approval });
  });

  // Agent-driven connection: delegates the entire login + 2FA flow to Dot (agy acp)
  // so the AI analyzes every screen and invokes atomic blind-tunnel tools without showing a browser.
  app.post("/api/connections/agent-start", requireAuth, (req, res) => {
    const body = (req.body || {}) as { domain?: string; url?: string };
    const cleanDomain = normalizeDomain(body.domain || body.url || "");
    if (!cleanDomain) {
      res.status(400).json({ error: "Indique un site à connecter (ex. amazon.fr ou github.com)." });
      return;
    }
    const targetUrl = resolveDefaultLoginUrl(cleanDomain, body.url);
    const prompt =
      `Connecte-moi à ${cleanDomain} (${targetUrl}) dans le navigateur en autonomie complète. ` +
      `Si la page propose plusieurs méthodes de connexion (ex. Google, Apple, email/mot de passe), utilise ask_user_choice pour me laisser choisir en 1 tap. ` +
      `Sinon gère chaque étape (cookies, email, mot de passe, 2FA) avec tes outils dédiés sans jamais me montrer le navigateur sauf CAPTCHA, puis appelle vault_mark_connected.`;

    res.status(202).json({ ok: true, mode: "agent", domain: cleanDomain, targetUrl });
    void runChatTurn(prompt, undefined, { displayText: `Connecte-moi à ${cleanDomain}` }).catch((err) => {
      console.error("[agy-hub] agent-start turn failed:", err instanceof Error ? err.message : err);
    });
  });

  app.delete("/api/connections/:domain", requireAuth, async (req, res) => {
    const domain = decodeURIComponent(paramStr(req.params.domain)).trim();
    if (!domain) {
      res.status(400).json({ error: "Domaine manquant." });
      return;
    }
    const result = await vault.disconnectSite(domain);
    res.json({ ok: true, removedCookies: result.removedCookies, sites: db.listConnectedSites() });
  });

  app.post("/api/vault/punctual/start", requireAuth, async (req, res) => {
    const body = (req.body || {}) as { domain?: string; url?: string };
    const approval = await vault.startPunctualAuthSession(body.domain, body.url);
    if (!approval) {
      res.status(400).json({ error: "Indique un site à connecter (ex. amazon.fr ou github.com)." });
      return;
    }
    res.json({ approval });
  });

  app.get("/api/vault/approvals", requireAuth, (_req, res) => {
    res.json({ approvals: vault.listPendingApprovals() });
  });

  app.post("/api/vault/approvals/:id/approve-gpm", requireAuth, async (req, res) => {
    const body = (req.body || {}) as { email?: string };
    const outcome = await vault.approveWithGpm(paramStr(req.params.id), { email: body.email });
    if (!outcome.ok) {
      res.status(outcome.needsMobileAuth ? 409 : 400).json({
        ok: false,
        needsMobileAuth: Boolean(outcome.needsMobileAuth),
        error: outcome.error || "Impossible d'utiliser Google Password Manager automatiquement.",
      });
      return;
    }
    res.json({
      ok: true,
      fieldsFilled: outcome.result?.fieldsFilled ?? [],
      submitted: outcome.result?.submitted ?? false,
    });
  });

  app.post("/api/vault/approvals/:id/fulfill", requireAuth, async (req, res) => {
    const envelope = (req.body || {}) as SealedVaultEnvelope;
    if (!envelope.ivB64 || !envelope.ciphertextB64 || !envelope.approvedDomain) {
      res.status(400).json({ error: "Incomplete encrypted vault envelope" });
      return;
    }
    const outcome = await vault.fulfillApproval(paramStr(req.params.id), envelope);
    if (!outcome.ok && outcome.nextStep !== "2fa_code" && outcome.nextStep !== "2fa_push") {
      res.status(400).json({
        ok: false,
        nextStep: outcome.nextStep ?? "error",
        promptHint: outcome.promptHint,
        nextApproval: outcome.nextApproval,
        error: outcome.error || "Injection failed",
      });
      return;
    }
    res.json({
      ok: true,
      nextStep: outcome.nextStep ?? "done",
      promptHint: outcome.promptHint,
      nextApproval: outcome.nextApproval,
      fieldsFilled: outcome.result?.fieldsFilled ?? [],
      submitted: outcome.result?.submitted ?? false,
    });
  });

  app.get("/api/vault/approvals/:id/status", requireAuth, async (req, res) => {
    const status = await vault.checkPushApproval(paramStr(req.params.id));
    res.json(status);
  });

  app.post("/api/vault/approvals/:id/confirm-push", requireAuth, (req, res) => {
    const ok = vault.confirmPushApproval(paramStr(req.params.id));
    if (!ok) {
      res.status(404).json({ error: "Approval not found or already resolved" });
      return;
    }
    res.json({ ok: true });
  });

  const handleApprovalChoice = (req: Request, res: Response) => {
    const body = (req.body || {}) as { choiceId?: string; choice?: string };
    const choiceId =
      typeof body.choiceId === "string" && body.choiceId.trim()
        ? body.choiceId.trim()
        : typeof body.choice === "string" && body.choice.trim()
          ? body.choice.trim()
          : "";
    if (!choiceId) {
      res.status(400).json({ error: "choiceId required" });
      return;
    }
    const approvalId = paramStr(req.params.id);
    const outcome = vault.submitChoice(approvalId, choiceId);
    if (!outcome.ok) {
      if (choiceId === "reject" || choiceId === "deny" || choiceId === "cancel") {
        const rejected = vault.rejectApproval(approvalId, "Refusé depuis la notification");
        if (rejected) {
          res.json({ ok: true, rejected: true });
          return;
        }
      }
      res.status(404).json({ error: "Choice approval not found or invalid option" });
      return;
    }
    res.json({ ok: true, selectedLabel: outcome.selectedLabel });
  };

  app.post("/api/vault/approvals/:id/choose", requireAuth, handleApprovalChoice);
  app.post("/api/vault/approvals/:id/choice", requireAuth, handleApprovalChoice);

  app.post("/api/vault/approvals/:id/reject", requireAuth, (req, res) => {
    const body = (req.body || {}) as { reason?: string };
    const ok = vault.rejectApproval(paramStr(req.params.id), body.reason);
    if (!ok) {
      res.status(404).json({ error: "Approval not found or already resolved" });
      return;
    }
    res.json({ ok: true });
  });

  // Loopback-only internal endpoints consumed by dot-gpm-vault MCP server (zero plaintext ever returned)
  app.get("/internal/extensions/gpm/lookup", requireLoopback, async (req, res) => {
    const rawDomain = typeof req.query.domain === "string" ? req.query.domain.trim() : "";
    if (!rawDomain) {
      res.status(400).json({ ok: false, error: "domain required" });
      return;
    }
    const lookup = await vault.lookupGpmDomain(rawDomain);
    res.json({ ok: true, ...lookup });
  });

  app.get("/internal/extensions/gpm", requireLoopback, async (req, res) => {
    const rawDomain = typeof req.query.domain === "string" ? req.query.domain.trim() : "";
    const [gpm, live, domainLookup] = await Promise.all([
      resolveLiveGpmConfig(),
      probeLiveChromeGpm(),
      rawDomain ? vault.lookupGpmDomain(rawDomain) : Promise.resolve(null),
    ]);
    const googleSignedIn = Boolean(live?.signedIn ?? gpm.googleConnected);
    const passwordsSyncEnabled = Boolean(live?.passwordsSyncEnabled ?? gpm.passwordsSyncEnabled);
    const gpmAuthorized = Boolean(gpm.enabled);
    const gpmReady = gpmAuthorized && googleSignedIn && passwordsSyncEnabled;
    res.json({
      mobileAuthReady: true,
      googleSignedIn,
      gpmAuthorized,
      gpmReady,
      connectedSites: db.listConnectedSites().map((s) => s.domain),
      gpm,
      ...(domainLookup ? { domainLookup } : {}),
      chromeSync: live
        ? {
            signedIn: live.signedIn,
            syncEnabled: live.syncEnabled,
            passwordsSyncEnabled: live.passwordsSyncEnabled,
          }
        : null,
      note: gpmReady
        ? "Google Password Manager est actif et autorisé : propose 'Continuer avec Google Password Manager' en option principale, et les autres méthodes (Google Sign-In, Apple, Saisir mes identifiants) en options secondaires repliables."
        : "Google Password Manager n'est pas encore actif/autorisé : propose directement les méthodes du site (Google Sign-In si présent, Saisir mes identifiants, etc.) sans prétendre que GPM Chrome est prêt.",
    });
  });

  app.post("/internal/vault/ask-choice", requireLoopback, async (req, res) => {
    const body = (req.body || {}) as {
      title?: string;
      message?: string;
      options?: Array<{ id: string; label: string; description?: string; secondary?: boolean }>;
      secondaryLabel?: string;
      allowCancel?: boolean;
    };
    const result = await vault.requestChoice({
      title: body.title || "",
      message: body.message,
      options: Array.isArray(body.options) ? body.options : [],
      secondaryLabel: body.secondaryLabel,
      allowCancel: body.allowCancel,
    });
    res.json(result);
  });

  app.post("/internal/vault/request-credentials", requireLoopback, async (req, res) => {
    const body = (req.body || {}) as {
      domain?: string;
      reason?: string;
      submit?: boolean;
      tryGpmFirst?: boolean;
      gpmOnly?: boolean;
      preferredUsername?: string;
    };
    if (!body.domain || typeof body.domain !== "string") {
      res.status(400).json({ ok: false, error: "domain required" });
      return;
    }
    const result = await vault.requestCredentials({
      domain: body.domain,
      reason: body.reason,
      submit: body.submit,
      tryGpmFirst: body.tryGpmFirst,
      gpmOnly: body.gpmOnly,
      preferredUsername: body.preferredUsername,
    });
    res.json(result);
  });

  app.post("/internal/vault/inject-password", requireLoopback, async (req, res) => {
    const body = (req.body || {}) as { domain?: string; credentialToken?: string; submit?: boolean };
    if (!body.domain || !body.credentialToken) {
      res.status(400).json({ ok: false, error: "domain and credentialToken required" });
      return;
    }
    const result = await vault.injectPendingPassword({
      domain: body.domain,
      credentialToken: body.credentialToken,
      submit: body.submit,
    });
    res.json(result);
  });

  app.post("/internal/vault/request-otp", requireLoopback, async (req, res) => {
    const body = (req.body || {}) as { domain?: string; prompt?: string; digits?: number; submit?: boolean };
    if (!body.domain || typeof body.domain !== "string") {
      res.status(400).json({ ok: false, error: "domain required" });
      return;
    }
    const result = await vault.requestOtp({
      domain: body.domain,
      prompt: body.prompt,
      digits: body.digits,
      submit: body.submit,
    });
    res.json(result);
  });

  app.post("/internal/vault/request-push", requireLoopback, async (req, res) => {
    const body = (req.body || {}) as { domain?: string; prompt?: string; matchCode?: string };
    if (!body.domain || typeof body.domain !== "string") {
      res.status(400).json({ ok: false, error: "domain required" });
      return;
    }
    const result = await vault.requestPushApproval({
      domain: body.domain,
      prompt: body.prompt,
      matchCode: body.matchCode,
    });
    res.json(result);
  });

  app.post("/internal/vault/mark-connected", requireLoopback, async (req, res) => {
    const body = (req.body || {}) as { domain?: string; url?: string };
    if (!body.domain || typeof body.domain !== "string") {
      res.status(400).json({ ok: false, error: "domain required" });
      return;
    }
    const result = await vault.markConnected(body.domain, body.url);
    res.json(result);
  });

  app.post("/internal/vault/login", requireLoopback, async (req, res) => {
    const body = (req.body || {}) as { domain?: string; reason?: string };
    if (!body.domain || typeof body.domain !== "string") {
      res.status(400).json({ ok: false, error: "domain required" });
      return;
    }
    const result = await vault.requestLogin({
      domain: body.domain,
      reason: body.reason,
    });
    res.json(result);
  });

  app.post("/internal/vault/signup", requireLoopback, async (req, res) => {
    const body = (req.body || {}) as { domain?: string; email?: string; reason?: string };
    if (!body.domain || typeof body.domain !== "string") {
      res.status(400).json({ ok: false, error: "domain required" });
      return;
    }
    const result = await vault.requestSignup({
      domain: body.domain,
      email: body.email,
      reason: body.reason,
    });
    res.json(result);
  });

  // ---- Agent-Agnostic Connectors API (Mobile UI + Loopback MCP) ----

  app.get("/api/connectors", requireAuth, (_req, res) => {
    res.json({
      connectors: connectors.listPublicConnectors(),
      emailPresets: connectors.getEmailPresets(),
      remoteMcpPresets: connectors.getRemoteMcpPresets(),
    });
  });

  app.post("/api/connectors/remote-mcp", requireAuth, async (req, res) => {
    const body = (req.body || {}) as {
      name?: string;
      url?: string;
      authToken?: string;
      headerName?: string;
      autonomy?: ConnectorAutonomy;
      skipVerify?: boolean;
    };
    try {
      const connector = await connectors.addRemoteMcpConnector({
        name: body.name || "",
        url: body.url || "",
        authToken: body.authToken,
        headerName: body.headerName,
        autonomy: body.autonomy,
        skipVerify: Boolean(body.skipVerify),
      });
      res.json({ ok: true, connector, connectors: connectors.listPublicConnectors() });
    } catch (err) {
      res.status(400).json({ ok: false, error: err instanceof Error ? err.message : String(err) });
    }
  });

  app.post("/api/connectors/remote-mcp/:id/refresh", requireAuth, async (req, res) => {
    const id = paramStr(req.params.id);
    try {
      const connector = await connectors.refreshRemoteMcpConnector(id);
      if (!connector) {
        res.status(404).json({ ok: false, error: "Connecteur MCP introuvable." });
        return;
      }
      res.json({ ok: true, connector, connectors: connectors.listPublicConnectors() });
    } catch (err) {
      res.status(400).json({ ok: false, error: err instanceof Error ? err.message : String(err) });
    }
  });

  app.patch("/api/connectors/:id", requireAuth, (req, res) => {
    const id = paramStr(req.params.id);
    const body = (req.body || {}) as { enabled?: boolean; autonomy?: ConnectorAutonomy };
    const updated = connectors.updateConnector(id, body);
    if (!updated) {
      res.status(404).json({ error: "Connecteur introuvable ou non configuré." });
      return;
    }
    res.json({ ok: true, connector: updated, connectors: connectors.listPublicConnectors() });
  });

  app.delete("/api/connectors/:id", requireAuth, (req, res) => {
    const id = paramStr(req.params.id);
    connectors.disconnectConnector(id);
    res.json({ ok: true, connectors: connectors.listPublicConnectors() });
  });

  // ---- Universal MCP OAuth 2.1 & ACP Connector Gateway API ----

  app.get("/api/gateway/overview", requireAuth, async (_req, res) => {
    try {
      const overview = await connectors.getGatewayOverview();
      res.json({ ok: true, ...overview });
    } catch (err) {
      res.status(500).json({ ok: false, error: err instanceof Error ? err.message : String(err) });
    }
  });

  app.post("/api/connectors/mcp-oauth/start", requireAuth, async (req, res) => {
    const body = (req.body || {}) as {
      preset?: string;
      name?: string;
      url?: string;
      scope?: string;
      clientId?: string;
      clientSecret?: string;
      autonomy?: ConnectorAutonomy;
      useRelayFallback?: boolean;
    };
    try {
      const publicVmUrl = resolveEffectivePublicUrl(req);
      const started = await connectors.startMcpOAuth({
        preset: body.preset,
        name: body.name,
        url: body.url,
        scope: body.scope,
        clientId: body.clientId,
        clientSecret: body.clientSecret,
        autonomy: body.autonomy,
        publicVmUrl,
        useRelayFallback: Boolean(body.useRelayFallback),
      });
      res.json({ ok: true, ...started });
    } catch (err) {
      res.status(400).json({ ok: false, error: err instanceof Error ? err.message : String(err) });
    }
  });

  app.post("/api/connectors/mcp-oauth/exchange", requireAuth, async (req, res) => {
    const body = (req.body || {}) as { state?: string; code?: string; skipVerify?: boolean };
    if (!body.state || !body.code) {
      res.status(400).json({ ok: false, error: "state et code requis." });
      return;
    }
    try {
      const connector = await connectors.completeMcpOAuth({
        state: body.state.trim(),
        code: body.code.trim(),
        skipVerify: Boolean(body.skipVerify),
      });
      res.json({ ok: true, connector, connectors: connectors.listPublicConnectors() });
    } catch (err) {
      res.status(400).json({ ok: false, error: err instanceof Error ? err.message : String(err) });
    }
  });

  app.get("/api/connectors/mcp-oauth/callback", async (req, res) => {
    const state = typeof req.query.state === "string" ? req.query.state.trim() : "";
    const code = typeof req.query.code === "string" ? req.query.code.trim() : "";
    const oauthErr = typeof req.query.error === "string" ? req.query.error.trim() : "";
    const esc = (s: string) =>
      s.replace(/&/g, "&amp;").replace(/</g, "&lt;").replace(/>/g, "&gt;").replace(/"/g, "&quot;");

    if (oauthErr || !state || !code) {
      const reason = esc(oauthErr || "Paramètres OAuth MCP incomplets.");
      res.status(400).type("html").send(
        `<!doctype html><html lang="fr"><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1"><title>Ruzu · Connexion annulée</title><body style="margin:0;background:#101a12;color:#eef0e6;font-family:system-ui,sans-serif;display:grid;place-items:center;min-height:100vh;padding:24px"><div style="max-width:420px;background:#18241b;border:1px solid rgba(236,240,228,.12);border-radius:16px;padding:24px;text-align:center"><h2 style="margin:0 0 8px">Connexion annulée</h2><p style="color:#acb5a6">${reason}</p><a href="ruzu://oauth-callback?provider=mcp&status=error" style="display:inline-block;margin-top:14px;padding:10px 18px;border-radius:10px;background:#eef0e6;color:#101a12;text-decoration:none;font-weight:600">Retourner dans Ruzu</a></div></body></html>`
      );
      return;
    }
    try {
      const connector = await connectors.completeMcpOAuth({ state, code });
      const deepLink = `ruzu://oauth-callback?provider=mcp&status=connected&connectorId=${encodeURIComponent(connector.id)}`;
      res.status(200).type("html").send(
        `<!doctype html><html lang="fr"><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1"><meta http-equiv="refresh" content="0;url=${deepLink}"><title>Ruzu · ${esc(connector.displayName)} connecté</title><body style="margin:0;background:#101a12;color:#eef0e6;font-family:system-ui,sans-serif;display:grid;place-items:center;min-height:100vh;padding:24px"><div style="max-width:420px;background:#18241b;border:1px solid rgba(236,240,228,.12);border-radius:16px;padding:24px;text-align:center"><h2 style="margin:0 0 8px">${esc(connector.displayName)} connecté</h2><p style="color:#acb5a6">Partagé automatiquement entre tous tes moteurs ACP. Tes jetons restent chiffrés sur ta VM.</p><a href="${deepLink}" style="display:inline-block;margin-top:14px;padding:10px 18px;border-radius:10px;background:#eef0e6;color:#101a12;text-decoration:none;font-weight:600">Ouvrir Ruzu</a></div></body></html>`
      );
    } catch (err) {
      const msg = esc(err instanceof Error ? err.message : String(err));
      res.status(400).type("html").send(
        `<!doctype html><html lang="fr"><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1"><title>Ruzu · Erreur OAuth MCP</title><body style="margin:0;background:#101a12;color:#eef0e6;font-family:system-ui,sans-serif;display:grid;place-items:center;min-height:100vh;padding:24px"><div style="max-width:420px;background:#18241b;border:1px solid rgba(236,240,228,.12);border-radius:16px;padding:24px;text-align:center"><h2 style="margin:0 0 8px">Échec de la connexion</h2><p style="color:#acb5a6">${msg}</p></div></body></html>`
      );
    }
  });

  app.post("/api/gateway/plugins/action", requireAuth, async (req, res) => {
    const body = (req.body || {}) as {
      engineId?: AcpEngineId;
      action?: "install" | "enable" | "disable" | "uninstall";
      target?: string;
    };
    if (!body.action || !body.target) {
      res.status(400).json({ ok: false, error: "action et target requis." });
      return;
    }
    try {
      const result = await connectors.manageGatewayPlugin({
        engineId: body.engineId,
        action: body.action,
        target: body.target,
        requireSentinel: false,
      });
      const overview = await connectors.getGatewayOverview();
      res.json({ ok: true, result, overview });
    } catch (err) {
      res.status(400).json({ ok: false, error: err instanceof Error ? err.message : String(err) });
    }
  });

  app.post("/api/gateway/bridge-mcp", requireAuth, async (req, res) => {
    const body = (req.body || {}) as {
      engineId?: AcpEngineId;
      mcpName?: string;
      skipVerify?: boolean;
    };
    if (!body.engineId || !body.mcpName) {
      res.status(400).json({ ok: false, error: "engineId et mcpName requis." });
      return;
    }
    try {
      const bridged = await connectors.bridgeGatewayMcp({
        engineId: body.engineId,
        mcpName: body.mcpName,
        skipVerify: Boolean(body.skipVerify),
      });
      const overview = await connectors.getGatewayOverview();
      res.json({ ok: true, bridged, overview });
    } catch (err) {
      res.status(400).json({ ok: false, error: err instanceof Error ? err.message : String(err) });
    }
  });

  app.delete("/api/gateway/bridged-stdio/:id", requireAuth, async (req, res) => {
    const id = decodeURIComponent(paramStr(req.params.id)).trim();
    const removed = connectors.removeBridgedStdio(id);
    if (!removed) {
      res.status(404).json({ ok: false, error: "Connecteur partagé introuvable." });
      return;
    }
    const overview = await connectors.getGatewayOverview();
    res.json({ ok: true, overview });
  });

  app.post("/api/gateway/auth-relay", requireAuth, async (req, res) => {
    const body = (req.body || {}) as {
      service?: string;
      url?: string;
      userCode?: string;
      mode?: "auto" | "mobile_oauth" | "device_code" | "vm_browser";
      threadId?: string;
    };
    try {
      const result = await connectors.relayExternalAuth({
        service: body.service || "Service",
        url: body.url,
        userCode: body.userCode,
        mode: body.mode,
        threadId: body.threadId,
      });
      res.json(result);
    } catch (err) {
      res.status(400).json({ ok: false, error: err instanceof Error ? err.message : String(err) });
    }
  });

  app.post("/api/gateway/delegate", requireAuth, async (req, res) => {
    const body = (req.body || {}) as {
      targetEngine?: AcpEngineId;
      task?: string;
      context?: string;
      threadId?: string;
    };
    if (!body.targetEngine || !VALID_ENGINE_IDS.has(body.targetEngine) || !body.task?.trim()) {
      res.status(400).json({ ok: false, error: "targetEngine valide et task requis." });
      return;
    }
    try {
      const result = await multiAcpRouter.delegate({
        targetEngine: body.targetEngine,
        task: body.task,
        context: body.context,
        threadId: body.threadId || "main",
        activeEngineId,
      });
      res.json(result);
    } catch (err) {
      res.status(400).json({ ok: false, error: err instanceof Error ? err.message : String(err) });
    }
  });

  app.post("/api/connectors/google/start", requireAuth, (req, res) => {
    const body = (req.body || {}) as { clientId?: string; clientSecret?: string };
    const publicVmUrl = resolveEffectivePublicUrl(req);
    const started = connectors.startGoogleOAuth({
      publicVmUrl,
      byoClientId: body.clientId,
      byoClientSecret: body.clientSecret,
    });
    res.json({ ok: true, ...started });
  });

  app.post("/api/connectors/google/exchange", requireAuth, async (req, res) => {
    const body = (req.body || {}) as { state?: string; code?: string };
    if (!body.state || !body.code) {
      res.status(400).json({ ok: false, error: "state et code requis." });
      return;
    }
    try {
      const connector = await connectors.completeGoogleOAuth({
        state: body.state.trim(),
        code: body.code.trim(),
      });
      res.json({ ok: true, connector, connectors: connectors.listPublicConnectors() });
    } catch (err) {
      res.status(400).json({ ok: false, error: err instanceof Error ? err.message : String(err) });
    }
  });

  // Direct OAuth callback for per-user BYO Google Client ID (VM <-> Google directly, zero third party)
  app.get("/api/connectors/google/callback", async (req, res) => {
    const state = typeof req.query.state === "string" ? req.query.state.trim() : "";
    const code = typeof req.query.code === "string" ? req.query.code.trim() : "";
    const oauthErr = typeof req.query.error === "string" ? req.query.error.trim() : "";
    const esc = (s: string) =>
      s.replace(/&/g, "&amp;").replace(/</g, "&lt;").replace(/>/g, "&gt;").replace(/"/g, "&quot;");

    if (oauthErr || !state || !code) {
      const reason = esc(oauthErr || "Paramètres OAuth incomplets.");
      res.status(400).type("html").send(
        `<!doctype html><html lang="fr"><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1"><title>Ruzu · Connexion annulée</title><body style="margin:0;background:#101a12;color:#eef0e6;font-family:system-ui,sans-serif;display:grid;place-items:center;min-height:100vh;padding:24px"><div style="max-width:420px;background:#18241b;border:1px solid rgba(236,240,228,.12);border-radius:16px;padding:24px;text-align:center"><h2 style="margin:0 0 8px">Connexion annulée</h2><p style="color:#acb5a6">${reason}</p><a href="ruzu://oauth-callback?provider=google&status=error" style="display:inline-block;margin-top:14px;padding:10px 18px;border-radius:10px;background:#eef0e6;color:#101a12;text-decoration:none;font-weight:600">Retourner dans Ruzu</a></div></body></html>`
      );
      return;
    }
    try {
      await connectors.completeGoogleOAuth({ state, code });
      const deepLink = `ruzu://oauth-callback?provider=google&status=connected`;
      res.status(200).type("html").send(
        `<!doctype html><html lang="fr"><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1"><meta http-equiv="refresh" content="0;url=${deepLink}"><title>Ruzu · Google Workspace connecté</title><body style="margin:0;background:#101a12;color:#eef0e6;font-family:system-ui,sans-serif;display:grid;place-items:center;min-height:100vh;padding:24px"><div style="max-width:420px;background:#18241b;border:1px solid rgba(236,240,228,.12);border-radius:16px;padding:24px;text-align:center"><h2 style="margin:0 0 8px">Google Workspace connecté</h2><p style="color:#acb5a6">Tes jetons restent chiffrés exclusivement sur ta VM.</p><a href="${deepLink}" style="display:inline-block;margin-top:14px;padding:10px 18px;border-radius:10px;background:#eef0e6;color:#101a12;text-decoration:none;font-weight:600">Ouvrir Ruzu</a></div></body></html>`
      );
    } catch (err) {
      const msg = esc(err instanceof Error ? err.message : String(err));
      res.status(400).type("html").send(
        `<!doctype html><html lang="fr"><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1"><title>Ruzu · Erreur OAuth</title><body style="margin:0;background:#101a12;color:#eef0e6;font-family:system-ui,sans-serif;display:grid;place-items:center;min-height:100vh;padding:24px"><div style="max-width:420px;background:#18241b;border:1px solid rgba(236,240,228,.12);border-radius:16px;padding:24px;text-align:center"><h2 style="margin:0 0 8px">Échec de la connexion</h2><p style="color:#acb5a6">${msg}</p></div></body></html>`
      );
    }
  });

  app.post("/api/connectors/email/configure", requireAuth, async (req, res) => {
    const body = (req.body || {}) as {
      preset?: string;
      email?: string;
      password?: string;
      imapHost?: string;
      imapPort?: number;
      imapSecure?: boolean;
      smtpHost?: string;
      smtpPort?: number;
      smtpSecure?: boolean;
      displayName?: string;
      autonomy?: ConnectorAutonomy;
      skipVerify?: boolean;
    };
    try {
      const connector = await connectors.configureEmailImap({
        preset: body.preset,
        email: body.email || "",
        password: body.password || "",
        imapHost: body.imapHost,
        imapPort: body.imapPort,
        imapSecure: body.imapSecure,
        smtpHost: body.smtpHost,
        smtpPort: body.smtpPort,
        smtpSecure: body.smtpSecure,
        displayName: body.displayName,
        autonomy: body.autonomy,
        skipVerify: body.skipVerify,
      });
      res.json({ ok: true, connector, connectors: connectors.listPublicConnectors() });
    } catch (err) {
      res.status(400).json({ ok: false, error: err instanceof Error ? err.message : String(err) });
    }
  });

  // ---- Active Sentinel 30-min Sessions ----

  app.get("/api/sentinel/sessions", requireAuth, (_req, res) => {
    res.json({ sessions: connectors.listActiveSentinelSessions() });
  });

  app.delete("/api/sentinel/sessions/:connectorId", requireAuth, (req, res) => {
    const connectorId = decodeURIComponent(paramStr(req.params.connectorId)).trim();
    connectors.revokeSentinelSession(connectorId);
    res.json({ ok: true, sessions: connectors.listActiveSentinelSessions() });
  });

  // ---- Sovereign Memory v2 & User Profile ----

  app.get("/api/profile", requireAuth, (_req, res) => {
    res.json({ profile: db.getUserProfile() });
  });

  app.patch("/api/profile", requireAuth, (req, res) => {
    const body = (req.body || {}) as Partial<Omit<UserProfile, "updatedAt">>;
    const profile = db.updateUserProfile(body);
    db.addActivity({
      category: "memory",
      toolName: "profile_update",
      title: "Profil utilisateur mis à jour",
      detail: profile.displayName || profile.tone || "Profil mis à jour",
      status: "ok",
    });
    broadcast({ type: "profile:updated", profile });
    broadcast({ type: "activity:updated", items: db.listActivity(80) });
    res.json({ ok: true, profile });
  });

  app.get("/api/memories/export", requireAuth, (req, res) => {
    const format = typeof req.query.format === "string" && req.query.format.toLowerCase() === "md" ? "md" : "json";
    const profile = db.getUserProfile();
    const memories = db.listMemories(500);
    const dateStamp = new Date().toISOString().slice(0, 10);
    res.setHeader("X-Content-Type-Options", "nosniff");
    res.setHeader("Cache-Control", "private, no-store");
    if (format === "md") {
      res.setHeader("Content-Type", "text/markdown; charset=utf-8");
      res.setHeader("Content-Disposition", `attachment; filename="ruzu-memories-${dateStamp}.md"`);
      res.status(200).send(formatMemoriesMarkdown(profile, memories));
      return;
    }
    res.setHeader("Content-Type", "application/json; charset=utf-8");
    res.setHeader("Content-Disposition", `attachment; filename="ruzu-memories-${dateStamp}.json"`);
    res.status(200).send(
      JSON.stringify(
        {
          version: "1.5.0",
          exportedAt: new Date().toISOString(),
          profile,
          memories,
        },
        null,
        2
      )
    );
  });

  app.post("/api/memories/consolidate", requireAuth, (_req, res) => {
    const result = db.consolidateMemories();
    db.addActivity({
      category: "memory",
      toolName: "memory_consolidate",
      title:
        result.mergedCount > 0
          ? `Mémoire consolidée (${result.mergedCount} doublon${result.mergedCount > 1 ? "s" : ""} fusionné${result.mergedCount > 1 ? "s" : ""})`
          : "Consolidation mémoire (aucun doublon)",
      detail: `${result.memories.length} souvenir(s) actif(s)`,
      status: "ok",
    });
    broadcast({ type: "memories:updated", memories: result.memories });
    broadcast({ type: "activity:updated", items: db.listActivity(80) });
    res.json({
      ok: true,
      mergedCount: result.mergedCount,
      removedIds: result.removedIds,
      memories: result.memories,
    });
  });

  app.post("/api/memories/import", requireAuth, (req, res) => {
    const body = (req.body || {}) as {
      memories?: Array<{
        content?: string;
        category?: MemoryCategory;
        pinned?: boolean;
        confidence?: number;
        source?: "agent" | "user";
      }>;
      profile?: Partial<Omit<UserProfile, "updatedAt">>;
    };
    let importedCount = 0;
    if (Array.isArray(body.memories)) {
      for (const item of body.memories.slice(0, 500)) {
        if (!item || typeof item.content !== "string" || !item.content.trim()) continue;
        try {
          db.addMemory({
            content: item.content,
            category: item.category,
            pinned: Boolean(item.pinned),
            confidence: typeof item.confidence === "number" ? item.confidence : undefined,
            source: item.source === "agent" ? "agent" : "user",
          });
          importedCount += 1;
        } catch {
          // Skip invalid item
        }
      }
    }
    let profile = db.getUserProfile();
    if (body.profile && typeof body.profile === "object" && !Array.isArray(body.profile)) {
      profile = db.updateUserProfile(body.profile);
      broadcast({ type: "profile:updated", profile });
    }
    const memories = db.listMemories(200);
    db.addActivity({
      category: "memory",
      toolName: "memory_import",
      title: `Mémoire importée (${importedCount} élément${importedCount > 1 ? "s" : ""})`,
      detail: body.profile ? "Souvenirs et profil restaurés" : "Souvenirs restaurés",
      status: "ok",
    });
    broadcast({ type: "memories:updated", memories });
    broadcast({ type: "activity:updated", items: db.listActivity(80) });
    res.json({ ok: true, importedCount, memories, profile });
  });

  app.get("/api/memories", requireAuth, (req, res) => {
    const q = typeof req.query.q === "string" ? req.query.q.trim() : "";
    const category =
      typeof req.query.category === "string" && req.query.category.trim()
        ? req.query.category.trim()
        : undefined;
    const rawLimit = Number(req.query.limit || 200);
    const limit = Number.isFinite(rawLimit) ? Math.max(1, Math.min(rawLimit, 500)) : 200;
    const memories = db.searchMemories({
      query: q || undefined,
      category,
      limit,
      touchAccess: Boolean(q),
    });
    const total = q ? memories.length : db.countMemories(category);
    res.json({ memories, total });
  });

  app.post("/api/memories", requireAuth, (req, res) => {
    const body = (req.body || {}) as { content?: string; category?: MemoryCategory; pinned?: boolean };
    const content = (body.content || "").trim();
    if (!content) {
      res.status(400).json({ ok: false, error: "content required" });
      return;
    }
    try {
      const memory = db.addMemory({
        content,
        category: body.category,
        source: "user",
        pinned: Boolean(body.pinned),
      });
      db.addActivity({
        category: "memory",
        toolName: "memory_add_manual",
        title: "Mémoire ajoutée",
        detail: content,
        status: "ok",
      });
      const memories = db.listMemories(200);
      broadcast({ type: "memories:updated", memories });
      broadcast({ type: "activity:updated", items: db.listActivity(80) });
      res.status(201).json({ ok: true, memory, memories });
    } catch (err) {
      res.status(400).json({ ok: false, error: err instanceof Error ? err.message : String(err) });
    }
  });

  app.patch("/api/memories/:id", requireAuth, (req, res) => {
    const id = paramStr(req.params.id);
    const body = (req.body || {}) as {
      content?: string;
      category?: MemoryCategory;
      pinned?: boolean;
      confidence?: number;
    };
    try {
      const memory = db.updateMemory(id, {
        content: body.content,
        category: body.category,
        pinned: body.pinned,
        confidence: body.confidence,
      });
      if (!memory) {
        res.status(404).json({ ok: false, error: "Memory not found" });
        return;
      }
      const memories = db.listMemories(200);
      db.addActivity({
        category: "memory",
        toolName: "memory_update",
        title: "Mémoire modifiée",
        detail: memory.content,
        status: "ok",
      });
      broadcast({ type: "memories:updated", memories });
      broadcast({ type: "activity:updated", items: db.listActivity(80) });
      res.json({ ok: true, memory, memories });
    } catch (err) {
      res.status(400).json({ ok: false, error: err instanceof Error ? err.message : String(err) });
    }
  });

  app.delete("/api/memories/:id", requireAuth, (req, res) => {
    const ok = db.deleteMemory(String(req.params.id));
    const memories = db.listMemories(200);
    if (ok) {
      broadcast({ type: "memories:updated", memories });
    }
    res.json({ ok, memories });
  });

  // ---- Transparent Audit Trail v2 (Filters, Search & CSV/JSON Export) ----

  app.get("/api/activity/export", requireAuth, (req, res) => {
    const format = typeof req.query.format === "string" && req.query.format.toLowerCase() === "json" ? "json" : "csv";
    const category = typeof req.query.category === "string" && req.query.category.trim() ? req.query.category.trim() : undefined;
    const status = typeof req.query.status === "string" && req.query.status.trim() ? req.query.status.trim() : undefined;
    const q = typeof req.query.q === "string" && req.query.q.trim() ? req.query.q.trim() : undefined;
    const threadId = typeof req.query.threadId === "string" && req.query.threadId.trim() ? req.query.threadId.trim() : undefined;
    const rawLimit = Number(req.query.limit || 5000);
    const limit = Number.isFinite(rawLimit) ? Math.max(1, Math.min(rawLimit, 5000)) : 5000;
    const { items, total } = db.queryActivity({ limit, category, status, q, threadId });
    const dateStamp = new Date().toISOString().slice(0, 10);

    res.setHeader("X-Content-Type-Options", "nosniff");
    res.setHeader("Cache-Control", "private, no-store");
    if (format === "json") {
      res.setHeader("Content-Type", "application/json; charset=utf-8");
      res.setHeader("Content-Disposition", `attachment; filename="ruzu-audit-${dateStamp}.json"`);
      res.status(200).send(
        JSON.stringify({ version: "1.5.0", exportedAt: new Date().toISOString(), total, items }, null, 2)
      );
      return;
    }
    res.setHeader("Content-Type", "text/csv; charset=utf-8");
    res.setHeader("Content-Disposition", `attachment; filename="ruzu-audit-${dateStamp}.csv"`);
    res.status(200).send(formatActivityCsv(items));
  });

  app.get("/api/activity", requireAuth, (req, res) => {
    const rawLimit = Number(req.query.limit || 100);
    const limit = Number.isFinite(rawLimit) ? Math.max(1, Math.min(rawLimit, 5000)) : 100;
    const category = typeof req.query.category === "string" && req.query.category.trim() ? req.query.category.trim() : undefined;
    const status = typeof req.query.status === "string" && req.query.status.trim() ? req.query.status.trim() : undefined;
    const q = typeof req.query.q === "string" && req.query.q.trim() ? req.query.q.trim() : undefined;
    const threadId = typeof req.query.threadId === "string" && req.query.threadId.trim() ? req.query.threadId.trim() : undefined;
    const result = db.queryActivity({ limit, category, status, q, threadId });
    res.json(result);
  });

  // ---- Sovereign Diagnostics & Dogfooding API (100% local on user's VM) ----

  const clientDiagRateWindow = { startedAt: Date.now(), errors: 0, frictions: 0 };
  const recentClientErrorDiag = new Map<string, number>();
  const CLIENT_ERROR_DEDUP_MS = 30_000;

  app.post("/api/diagnostics/client", requireAuth, (req, res) => {
    const now = Date.now();
    if (now - clientDiagRateWindow.startedAt > 60_000) {
      clientDiagRateWindow.startedAt = now;
      clientDiagRateWindow.errors = 0;
      clientDiagRateWindow.frictions = 0;
    }

    const body = (req.body || {}) as {
      kind?: string;
      name?: string;
      tag?: string;
      screen?: string;
      threadId?: string;
      source?: string;
      appVersion?: string;
      osVersion?: string;
      statusCode?: number;
      durationMs?: number;
      message?: string;
      metadata?: Record<string, unknown>;
    };

    const isFriction = body.kind === "friction";
    const message = typeof body.message === "string" ? body.message.trim() : "";
    if (!message) {
      res.status(400).json({ error: "message required" });
      return;
    }

    const rawSource = typeof body.source === "string" ? body.source.trim().toLowerCase() : "android";
    const source: DiagnosticSource =
      rawSource === "ios" || rawSource === "web" || rawSource === "android" ? rawSource : "android";
    const tag = typeof body.tag === "string" ? body.tag.trim().slice(0, 48) : "";
    const diagName =
      (typeof body.name === "string" && body.name.trim()) ||
      (isFriction ? tag || "friction" : "client_error");

    if (!isFriction) {
      const dedupKey = `${source}|${diagName}|${message.slice(0, 120)}`;
      const lastSeen = recentClientErrorDiag.get(dedupKey);
      if (lastSeen !== undefined && now - lastSeen < CLIENT_ERROR_DEDUP_MS) {
        res.status(200).json({ ok: true, deduplicated: true });
        return;
      }
      if (recentClientErrorDiag.size >= 500) {
        for (const [k, ts] of recentClientErrorDiag.entries()) {
          if (now - ts >= CLIENT_ERROR_DEDUP_MS) {
            recentClientErrorDiag.delete(k);
          }
        }
        if (recentClientErrorDiag.size >= 500) {
          recentClientErrorDiag.clear();
        }
      }
      recentClientErrorDiag.set(dedupKey, now);
    }

    if (isFriction) {
      if (clientDiagRateWindow.frictions >= 30) {
        res.status(429).json({ error: "Trop de signalements rapprochés, réessaie dans une minute." });
        return;
      }
      clientDiagRateWindow.frictions += 1;
    } else {
      if (clientDiagRateWindow.errors >= 60) {
        res.status(429).json({ error: "Client diagnostics rate limit reached" });
        return;
      }
      clientDiagRateWindow.errors += 1;
    }

    const screen = typeof body.screen === "string" ? body.screen.trim().slice(0, 64) : "";
    const appVersion = typeof body.appVersion === "string" ? body.appVersion.trim().slice(0, 48) : "";
    const osVersion = typeof body.osVersion === "string" ? body.osVersion.trim().slice(0, 48) : "";

    const record = db.recordDiagnostic({
      category: isFriction ? "friction" : "client_error",
      level: isFriction ? "warn" : "error",
      name: diagName,
      statusCode: typeof body.statusCode === "number" ? body.statusCode : null,
      durationMs: typeof body.durationMs === "number" ? body.durationMs : null,
      threadId: typeof body.threadId === "string" ? body.threadId : null,
      engineId: activeEngineId,
      source,
      message,
      metadata: {
        ...(body.metadata && typeof body.metadata === "object" ? body.metadata : {}),
        ...(tag ? { tag } : {}),
        ...(screen ? { screen } : {}),
        ...(appVersion ? { appVersion } : {}),
        ...(osVersion ? { osVersion } : {}),
      },
    });

    res.status(201).json({ ok: true, id: record.id, createdAt: record.createdAt });
  });

  app.get("/api/diagnostics/events", requireAuth, (req, res) => {
    const rawDays = Number(req.query.days || 7);
    const days = Number.isFinite(rawDays) ? Math.max(1, Math.min(Math.round(rawDays), 30)) : 7;
    const rawLimit = Number(req.query.limit || 100);
    const limit = Number.isFinite(rawLimit) ? Math.max(1, Math.min(Math.round(rawLimit), 1000)) : 100;
    const category =
      typeof req.query.category === "string" && req.query.category.trim() ? req.query.category.trim() : undefined;
    const level =
      typeof req.query.level === "string" && req.query.level.trim() ? req.query.level.trim() : undefined;
    const source =
      typeof req.query.source === "string" && req.query.source.trim() ? req.query.source.trim() : undefined;
    const sinceMs = Date.now() - days * 86_400_000;
    const result = db.queryDiagnostics({ sinceMs, category, level, source, limit });
    res.json({ days, ...result });
  });

  app.get("/api/diagnostics/summary", requireAuth, (req, res) => {
    const rawDays = Number(req.query.days || 7);
    const days = Number.isFinite(rawDays) ? Math.max(1, Math.min(Math.round(rawDays), 30)) : 7;
    const summary = buildDiagnosticsSummary(db, {
      days,
      activeEngineId,
      startedAtMs: serverStartedAtMs,
    });
    res.json(summary);
  });

  // ---- Files & Artifacts API ----

  app.get("/api/artifacts", requireAuth, (req, res) => {
    const threadId =
      typeof req.query.threadId === "string" && req.query.threadId.trim()
        ? req.query.threadId.trim()
        : undefined;
    res.json({ artifacts: db.listArtifacts(threadId) });
  });

  app.get("/api/artifacts/:id/download", requireAuth, (req, res) => {
    const id = paramStr(req.params.id);
    try {
      const resolved = artifacts.resolveDownload(id);
      if (!resolved) {
        res.status(404).json({ error: "Artifact not found" });
        return;
      }
      res.setHeader("Content-Type", resolved.artifact.mimeType);
      res.setHeader("Content-Disposition", resolved.contentDisposition);
      res.setHeader("X-Content-Type-Options", "nosniff");
      res.setHeader("Cache-Control", "private, no-store");
      res.setHeader("Content-Length", String(resolved.sizeBytes));
      const stream = fs.createReadStream(resolved.absPath);
      stream.on("error", () => {
        if (!res.headersSent) {
          res.status(500).json({ error: "Failed to read artifact" });
        } else {
          res.end();
        }
      });
      stream.pipe(res);
    } catch (err) {
      res.status(403).json({ error: err instanceof Error ? err.message : "Artifact access blocked" });
    }
  });

  app.delete("/api/artifacts/:id", requireAuth, (req, res) => {
    const id = paramStr(req.params.id);
    const ok = db.deleteArtifact(id);
    const list = db.listArtifacts();
    if (ok) {
      broadcast({ type: "artifacts:updated", artifacts: list });
    }
    res.json({ ok, artifacts: list });
  });

  // ---- Multi-ACP Engine Selector, Installer & Encrypted Credentials API ----

  app.get("/api/engines", requireAuth, (_req, res) => {
    const engines = listEnginesInfo();
    res.json({ active: activeEngineId, engines });
  });

  app.patch("/api/engines/active", requireAuth, async (req, res) => {
    const body = (req.body || {}) as { id?: string; force?: boolean };
    const candidate = typeof body.id === "string" ? body.id.trim().toLowerCase() : "";
    if (!candidate || !VALID_ENGINE_IDS.has(candidate)) {
      res.status(400).json({ ok: false, error: "Moteur ACP inconnu." });
      return;
    }
    const engines = listEnginesInfo();
    const target = engines.find((e) => e.id === candidate);
    if (!target || (!target.installed && target.id !== "agy")) {
      res.status(400).json({
        ok: false,
        error: `Le moteur '${candidate}' n'est pas installé sur ta VM.`,
      });
      return;
    }
    if (!target.hasCredentials && !body.force) {
      res.status(409).json({
        ok: false,
        code: "AUTH_REQUIRED",
        engineId: target.id,
        engine: target,
        engines,
        error: buildAuthRequiredErrorMessage(target.id, target.name),
      });
      return;
    }

    await switchActiveEngineInternal(target.id);
    const refreshed = listEnginesInfo();
    const engine = refreshed.find((e) => e.id === activeEngineId) ?? null;
    broadcast({ type: "engines:updated", active: activeEngineId, engines: refreshed });
    res.json({ ok: true, active: activeEngineId, engine, engines: refreshed });
  });

  app.post("/api/engines/:id/install", requireAuth, async (req, res) => {
    const candidate = paramStr(req.params.id).trim().toLowerCase();
    if (!VALID_ENGINE_IDS.has(candidate)) {
      res.status(400).json({ ok: false, error: "Moteur ACP inconnu." });
      return;
    }
    const engineId = candidate as AcpEngineId;
    if (installingEngines.has(engineId)) {
      res.status(409).json({ ok: false, error: `Installation de '${engineId}' déjà en cours.` });
      return;
    }

    // Broadcast installing=true state as soon as the install lock is acquired
    const installPromise = installAcpEngine(engineId, {
      enginesDir,
      execFileImpl: opts.engineExecFile,
      installingLocks: installingEngines,
    });
    if (installingEngines.has(engineId)) {
      broadcast({ type: "engines:updated", active: activeEngineId, engines: listEnginesInfo() });
    }

    try {
      await installPromise;
      const refreshed = listEnginesInfo();
      const engine = refreshed.find((e) => e.id === engineId) ?? null;
      db.addActivity({
        category: "connector",
        toolName: "engine_install",
        title: `Moteur ACP installé · ${engine?.name || engineId}`,
        detail: engine?.packageName ? `Paquet ${engine.packageName} prêt sur la VM.` : "Prêt sur la VM.",
        status: "ok",
      });
      broadcast({ type: "activity:updated", items: db.listActivity(80) });
      broadcast({ type: "engines:updated", active: activeEngineId, engines: refreshed });
      res.json({ ok: true, active: activeEngineId, engine, engines: refreshed });
    } catch (err) {
      const code = (err as { code?: string })?.code;
      const msg = err instanceof Error ? err.message : String(err);
      const refreshed = listEnginesInfo();
      broadcast({ type: "engines:updated", active: activeEngineId, engines: refreshed });
      if (code === "ALREADY_INSTALLING") {
        res.status(409).json({ ok: false, error: msg });
        return;
      }
      const status = msg.includes("liste autorisée") ? 400 : 500;
      res.status(status).json({ ok: false, error: msg });
    }
  });

  app.post("/api/engines/:id/credentials", requireAuth, async (req, res) => {
    const candidate = paramStr(req.params.id).trim().toLowerCase();
    if (!VALID_ENGINE_IDS.has(candidate)) {
      res.status(400).json({ ok: false, error: "Moteur ACP inconnu." });
      return;
    }
    const engineId = candidate as AcpEngineId;
    const body = (req.body || {}) as { apiKey?: string; activate?: boolean };
    try {
      const saved = saveEngineCredential(db, secretCipher, engineId, body.apiKey || "");
      authInvalidatedEngines.delete(engineId);
      const currentList = listEnginesInfo();
      const targetInfo = currentList.find((e) => e.id === engineId);
      if (body.activate === true && targetInfo && (targetInfo.installed || engineId === "agy")) {
        await switchActiveEngineInternal(engineId);
      } else if (engineId === activeEngineId) {
        await switchActiveEngineInternal(activeEngineId);
      }
      const refreshed = listEnginesInfo();
      const engine = refreshed.find((e) => e.id === engineId) ?? null;
      broadcast({ type: "engines:updated", active: activeEngineId, engines: refreshed });
      res.json({
        ok: true,
        active: activeEngineId,
        hasCredentials: saved.hasCredentials,
        credentialHint: saved.credentialHint,
        envKeyName: saved.envKeyName,
        engine,
        engines: refreshed,
      });
    } catch (err) {
      res.status(400).json({ ok: false, error: err instanceof Error ? err.message : String(err) });
    }
  });

  app.delete("/api/engines/:id/credentials", requireAuth, async (req, res) => {
    const candidate = paramStr(req.params.id).trim().toLowerCase();
    if (!VALID_ENGINE_IDS.has(candidate)) {
      res.status(400).json({ ok: false, error: "Moteur ACP inconnu." });
      return;
    }
    const engineId = candidate as AcpEngineId;
    engineAuth.cancelAuth(engineId);
    deleteEngineCredential(db, engineId, { enginesDir, homeDir: engineHomeDir });
    if (engineId === "agy") {
      cachedAgySignedIn = false;
      authInvalidatedEngines.add("agy");
    } else {
      authInvalidatedEngines.delete(engineId);
    }

    if (engineId === activeEngineId) {
      const postDelete = listEnginesInfo();
      const agyInfo = postDelete.find((e) => e.id === "agy");
      if (engineId !== "agy" && agyInfo?.hasCredentials) {
        await switchActiveEngineInternal("agy");
      } else {
        await switchActiveEngineInternal(activeEngineId);
      }
    }
    const refreshed = listEnginesInfo();
    const engine = refreshed.find((e) => e.id === engineId) ?? null;
    broadcast({ type: "engines:updated", active: activeEngineId, engines: refreshed });
    res.json({ ok: true, active: activeEngineId, engine, engines: refreshed });
  });

  // ---- Guided Multi-ACP Engine OAuth Endpoints ----

  app.post("/api/engines/:id/auth/start", requireAuth, async (req, res) => {
    const candidate = paramStr(req.params.id).trim().toLowerCase();
    if (!VALID_ENGINE_IDS.has(candidate)) {
      res.status(400).json({ ok: false, error: "Moteur ACP inconnu." });
      return;
    }
    const engineId = candidate as AcpEngineId;
    const body = (req.body || {}) as { openInBrowser?: boolean };
    try {
      const started = await engineAuth.startAuth(engineId, {
        openInBrowser: Boolean(body.openInBrowser),
      });
      res.json(started);
    } catch (err) {
      res.status(400).json({ ok: false, error: err instanceof Error ? err.message : String(err) });
    }
  });

  app.post("/api/engines/:id/auth/complete", requireAuth, async (req, res) => {
    const candidate = paramStr(req.params.id).trim().toLowerCase();
    if (!VALID_ENGINE_IDS.has(candidate)) {
      res.status(400).json({ ok: false, error: "Moteur ACP inconnu." });
      return;
    }
    const engineId = candidate as AcpEngineId;
    const body = (req.body || {}) as {
      sessionId?: string;
      callbackUrlOrCode?: string;
      activate?: boolean;
    };
    const sessionId = typeof body.sessionId === "string" ? body.sessionId.trim() : "";
    const callbackUrlOrCode = typeof body.callbackUrlOrCode === "string" ? body.callbackUrlOrCode.trim() : "";
    if (!sessionId || !callbackUrlOrCode) {
      res.status(400).json({ ok: false, error: "sessionId et callbackUrlOrCode requis." });
      return;
    }
    try {
      await engineAuth.completeAuth(engineId, sessionId, callbackUrlOrCode, body.activate !== false);
      const refreshed = listEnginesInfo();
      const engine = refreshed.find((e) => e.id === engineId) ?? null;
      res.json({ ok: true, active: activeEngineId, engine, engines: refreshed });
    } catch (err) {
      res.status(400).json({ ok: false, error: err instanceof Error ? err.message : String(err) });
    }
  });

  app.get("/api/engines/:id/auth/status", requireAuth, (req, res) => {
    const candidate = paramStr(req.params.id).trim().toLowerCase();
    if (!VALID_ENGINE_IDS.has(candidate)) {
      res.status(400).json({ ok: false, error: "Moteur ACP inconnu." });
      return;
    }
    const engineId = candidate as AcpEngineId;
    const sessionId = typeof req.query.sessionId === "string" ? req.query.sessionId.trim() : "";
    if (!sessionId) {
      res.status(400).json({ ok: false, error: "sessionId requis." });
      return;
    }
    const status = engineAuth.getStatus(engineId, sessionId);
    const refreshed = listEnginesInfo();
    const engine = refreshed.find((e) => e.id === engineId) ?? null;
    res.json({
      ...status,
      active: activeEngineId,
      engine,
      engines: refreshed,
    });
  });

  app.post("/api/engines/:id/auth/cancel", requireAuth, (req, res) => {
    const candidate = paramStr(req.params.id).trim().toLowerCase();
    if (!VALID_ENGINE_IDS.has(candidate)) {
      res.status(400).json({ ok: false, error: "Moteur ACP inconnu." });
      return;
    }
    const engineId = candidate as AcpEngineId;
    const body = (req.body || {}) as { sessionId?: string };
    const sessionId = typeof body.sessionId === "string" ? body.sessionId.trim() : undefined;
    engineAuth.cancelAuth(engineId, sessionId || undefined);
    res.json({ ok: true });
  });

  app.get("/internal/connectors/tools", requireLoopback, (_req, res) => {
    res.json({ tools: connectors.listActiveMcpTools() });
  });

  app.post("/internal/connectors/call", requireLoopback, async (req, res) => {
    const body = (req.body || {}) as { name?: string; arguments?: Record<string, unknown> };
    if (!body.name || typeof body.name !== "string") {
      res.status(400).json({ ok: false, error: "tool name required" });
      return;
    }
    try {
      const result = await connectors.executeTool(body.name, body.arguments || {});
      res.json(result);
    } catch (err) {
      res.status(400).json({ ok: false, error: err instanceof Error ? err.message : String(err) });
    }
  });

  // Live Browser reverse proxy (Selkies / KasmVNC) — strict auth + signed HttpOnly session cookie
  app.use((req, res, next) => {
    if (req.path === "/live-browser") {
      const qs = req.url.includes("?") ? req.url.slice(req.url.indexOf("?")) : "";
      res.redirect(302, `/live-browser/${qs}`);
      return;
    }
    if (req.path.startsWith("/live-browser/")) {
      const ip = extractClientIp(req);
      const lock = authFailureLimiter.check(ip);
      if (!lock.allowed) {
        res.setHeader("Retry-After", String(lock.retryAfterSeconds));
        res.status(429).json({ error: "Too many failed authentication attempts. Try again later." });
        return;
      }
      const authResult = isLiveBrowserAuthorized(req);
      if (!authResult.ok) {
        authFailureLimiter.recordFailure(ip);
        res.status(401).send("Unauthorized");
        return;
      }
      if (authResult.viaToken) {
        const isHttps =
          req.secure ||
          (req.headers["x-forwarded-proto"] as string | undefined)?.split(",")[0]?.trim() === "https";
        const cookieParts = [
          `ruzu_lb_session=${mintLiveBrowserCookie()}`,
          "HttpOnly",
          "SameSite=Lax",
          "Path=/live-browser",
          "Max-Age=3600",
        ];
        if (isHttps) cookieParts.push("Secure");
        res.setHeader("Set-Cookie", cookieParts.join("; "));
      }
      req.url = stripTokenQuery(req.url.replace(/^\/live-browser/, "") || "/");
      browserProxy.web(req, res);
      return;
    }
    next();
  });

  // Static native landing page + APK download + SPA fallback
  if (fs.existsSync(publicDir)) {
    app.use(
      "/downloads",
      express.static(path.join(publicDir, "downloads"), {
        setHeaders: (res, filePath) => {
          if (filePath.endsWith(".apk")) {
            res.setHeader("Content-Type", "application/vnd.android.package-archive");
          }
        },
      })
    );
    app.use(express.static(publicDir));
    app.get("*", (req, res, next) => {
      if (
        req.path.startsWith("/api/") ||
        req.path.startsWith("/internal/") ||
        req.path.startsWith("/live-browser")
      ) {
        next();
        return;
      }
      if (req.path === "/app" || req.path.startsWith("/app/")) {
        const appIndex = path.join(publicDir, "app", "index.html");
        if (fs.existsSync(appIndex)) {
          res.sendFile(appIndex);
          return;
        }
      }
      const indexFile = path.join(publicDir, "index.html");
      if (fs.existsSync(indexFile)) {
        res.sendFile(indexFile);
        return;
      }
      next();
    });
  }

  const server = http.createServer(app);

  server.on("upgrade", (req, socket, head) => {
    const urlPath = (req.url || "").split("?")[0];
    if (urlPath === "/ws") {
      if (authMode === "token" && (authToken || db.listPairedDevices().length > 0)) {
        const ip = extractClientIp(req);
        const lock = authFailureLimiter.check(ip);
        if (!lock.allowed) {
          socket.write(
            `HTTP/1.1 429 Too Many Requests\r\nRetry-After: ${lock.retryAfterSeconds}\r\nConnection: close\r\n\r\n`
          );
          socket.destroy();
          return;
        }
        const u = new URL(req.url || "/", "http://127.0.0.1");
        const qTok = u.searchParams.get("token") || "";
        const auth = req.headers.authorization || "";
        const bearerTok = auth.startsWith("Bearer ") ? auth.slice("Bearer ".length).trim() : "";
        if (!isTokenValid(qTok) && !isTokenValid(bearerTok)) {
          authFailureLimiter.recordFailure(ip);
          socket.write("HTTP/1.1 401 Unauthorized\r\n\r\n");
          socket.destroy();
          return;
        }
      }
      wss.handleUpgrade(req, socket, head, (ws) => {
        wss.emit("connection", ws, req);
      });
      return;
    }
    if (urlPath.startsWith("/live-browser")) {
      const ip = extractClientIp(req);
      const lock = authFailureLimiter.check(ip);
      if (!lock.allowed) {
        socket.write(
          `HTTP/1.1 429 Too Many Requests\r\nRetry-After: ${lock.retryAfterSeconds}\r\nConnection: close\r\n\r\n`
        );
        socket.destroy();
        return;
      }
      if (!isLiveBrowserAuthorized(req).ok) {
        authFailureLimiter.recordFailure(ip);
        socket.write("HTTP/1.1 401 Unauthorized\r\n\r\n");
        socket.destroy();
        return;
      }
      req.url = stripTokenQuery((req.url || "/").replace(/^\/live-browser/, "") || "/");
      browserProxy.ws(req, socket, head);
      return;
    }
    socket.destroy();
  });

  await new Promise<void>((resolve) => {
    server.listen(port, host, () => resolve());
  });

  const addr = server.address();
  const actualPort = typeof addr === "object" && addr ? addr.port : port;
  scheduler.start();
  channels.start();

  // Warm up ACP & probe AGY sign-in status in background without blocking requests
  if (process.env.AGY_SKIP_WARMUP !== "1") {
    if (!opts.engineDetector) {
      void probeAgyLoginStatus({
        command: opts.acpCommand,
        enginesDir,
        execFileImpl: opts.engineExecFile,
      })
        .then(async (signedIn) => {
          if (signedIn === null) return;
          let changed = signedIn !== cachedAgySignedIn;
          cachedAgySignedIn = signedIn;
          if (signedIn) {
            authInvalidatedEngines.delete("agy");
            if (activeEngineId !== "agy") {
              const currentEngines = listEnginesInfo();
              const activeInfo = currentEngines.find((e) => e.id === activeEngineId);
              if (!activeInfo?.installed || !activeInfo.hasCredentials) {
                await switchActiveEngineInternal("agy");
                changed = true;
              }
            }
          }
          if (changed) {
            broadcast({ type: "engines:updated", active: activeEngineId, engines: listEnginesInfo() });
          }
        })
        .catch(() => undefined);
    }
    void acp.ensureReady().catch((err) => {
      console.error("[agy-hub] ACP warmup deferred:", err instanceof Error ? err.message : err);
    });
  }

  return {
    app,
    server,
    db,
    acp,
    scheduler,
    vault,
    artifacts,
    connectors,
    channels,
    port: actualPort,
    close: async () => {
      if (googleWatchTimer) {
        clearInterval(googleWatchTimer);
        googleWatchTimer = null;
      }
      engineAuth.close();
      channels.stop();
      chatOrchestrator?.close();
      vault.close();
      scheduler.stop();
      multiAcpRouter.closeAll();
      acp.close();
      for (const client of clients) {
        try {
          client.terminate();
        } catch {
          // Ignore
        }
      }
      clients.clear();
      wss.close();
      browserProxy.close();
      server.closeAllConnections?.();
      await new Promise<void>((resolve) => server.close(() => resolve()));
      db.close();
    },
  };
}

if (process.argv[1] && import.meta.url === pathToFileURL(process.argv[1]).href) {
  createHubServer()
    .then((hub) => {
      console.log(`[agy-hub] listening on port ${hub.port}`);
    })
    .catch((err) => {
      console.error("[agy-hub] fatal:", err);
      process.exit(1);
    });
}
