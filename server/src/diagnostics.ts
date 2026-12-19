import type { HubDatabase } from "./db.js";

export type DiagnosticCategory =
  | "http"
  | "turn"
  | "push"
  | "ws"
  | "connector"
  | "routine"
  | "client_error"
  | "friction"
  | "system";

export type DiagnosticLevel = "info" | "warn" | "error";

export type DiagnosticSource = "server" | "android" | "ios" | "web";

export interface DiagnosticEventRecord {
  id: number;
  category: DiagnosticCategory;
  level: DiagnosticLevel;
  name: string;
  statusCode: number | null;
  durationMs: number | null;
  ttftMs: number | null;
  threadId: string | null;
  engineId: string | null;
  source: DiagnosticSource;
  message: string;
  metadata?: Record<string, unknown>;
  createdAt: number;
}

export interface RecordDiagnosticInput {
  category: DiagnosticCategory;
  level?: DiagnosticLevel;
  name: string;
  statusCode?: number | null;
  durationMs?: number | null;
  ttftMs?: number | null;
  threadId?: string | null;
  engineId?: string | null;
  source?: DiagnosticSource;
  message?: string;
  metadata?: Record<string, unknown>;
  createdAt?: number;
}

export const VALID_DIAGNOSTIC_CATEGORIES = new Set<string>([
  "http",
  "turn",
  "push",
  "ws",
  "connector",
  "routine",
  "client_error",
  "friction",
  "system",
]);

export const VALID_DIAGNOSTIC_LEVELS = new Set<string>(["info", "warn", "error"]);
export const VALID_DIAGNOSTIC_SOURCES = new Set<string>(["server", "android", "ios", "web"]);

const SENSITIVE_KEY_RE = /(secret|token|password|passwd|apikey|api_key|authorization|cookie|private_key|passphrase|credential|code_verifier)/i;

const SECRET_VALUE_PATTERNS: Array<[RegExp, string]> = [
  [/Bearer\s+[A-Za-z0-9._~+/-]+=*/gi, "Bearer [REDACTED]"],
  [/([?&](?:token|access_token|refresh_token|code|key|api_key|secret|password|sig)=)[^&\s]+/gi, "$1[REDACTED]"],
  [/("(?:access_token|refresh_token|client_secret|password|apiKey|api_key|authToken|token|secret)"\s*:\s*")[^"]*(")/gi, "$1[REDACTED]$2"],
  [/\b(?:sk|pk|ghp|gho|xoxb|xoxp|AIza)[A-Za-z0-9_-]{12,}\b/g, "[REDACTED_KEY]"],
];

export function sanitizeDiagnosticText(raw: string | undefined | null, maxLen = 600): string {
  if (!raw) return "";
  let out = String(raw).replace(/[\u0000-\u0008\u000b\u000c\u000e-\u001f]/g, " ").trim();
  for (const [re, replacement] of SECRET_VALUE_PATTERNS) {
    out = out.replace(re, replacement);
  }
  return out.length > maxLen ? `${out.slice(0, maxLen - 1)}…` : out;
}

export function sanitizeDiagnosticMeta(
  meta: Record<string, unknown> | undefined | null,
  depth = 0
): Record<string, unknown> | undefined {
  if (!meta || typeof meta !== "object" || Array.isArray(meta)) return undefined;
  const clean: Record<string, unknown> = {};
  const entries = Object.entries(meta).slice(0, 24);
  for (const [key, val] of entries) {
    if (SENSITIVE_KEY_RE.test(key)) {
      clean[key] = "[REDACTED]";
      continue;
    }
    if (val === null || val === undefined) continue;
    if (typeof val === "string") {
      clean[key] = sanitizeDiagnosticText(val, 240);
    } else if (typeof val === "number" || typeof val === "boolean") {
      clean[key] = val;
    } else if (Array.isArray(val)) {
      clean[key] = val.slice(0, 12).map((item) =>
        typeof item === "string"
          ? sanitizeDiagnosticText(item, 140)
          : typeof item === "number" || typeof item === "boolean"
            ? item
            : "[obj]"
      );
    } else if (typeof val === "object" && depth < 1) {
      const nested = sanitizeDiagnosticMeta(val as Record<string, unknown>, depth + 1);
      if (nested && Object.keys(nested).length > 0) {
        clean[key] = nested;
      }
    }
  }
  return Object.keys(clean).length > 0 ? clean : undefined;
}

export function normalizeDiagnosticPath(rawUrl: string): string {
  const pathOnly = rawUrl.split("?")[0] || "/";
  return pathOnly
    .replace(/^(\/api\/threads\/)[^/]+/, "$1:id")
    .replace(/^(\/api\/routines\/)[^/]+(\/(?:run|runs|snooze))?/, "$1:id$2")
    .replace(/^(\/api\/artifacts\/)[^/]+(\/download)?/, "$1:id$2")
    .replace(/^(\/api\/memories\/)[^/]+/, "$1:id")
    .replace(/^(\/api\/connectors\/remote-mcp\/)[^/]+(\/refresh)?/, "$1:id$2")
    .replace(/^(\/api\/connectors\/)(?!google|email|remote-mcp|presets|web-fetch)[^/]+/, "$1:id")
    .replace(/^(\/api\/channels\/)(?!telegram|webhook)[^/]+/, "$1:id")
    .replace(/^(\/api\/engines\/)(?!active)[^/]+(\/(?:install|credentials))?/, "$1:id$2")
    .replace(/^(\/api\/vault\/sites\/)[^/]+/, "$1:id")
    .replace(/^(\/api\/vault\/approvals\/)[^/]+(\/[^/]+)?/, "$1:id$2")
    .replace(/^(\/api\/sentinel\/sessions\/)[^/]+/, "$1:id")
    .replace(/^(\/api\/devices\/)[^/]+/, "$1:id");
}

export function percentile(values: number[], p: number): number | null {
  if (values.length === 0) return null;
  const sorted = [...values].sort((a, b) => a - b);
  const idx = Math.min(sorted.length - 1, Math.max(0, Math.ceil((p / 100) * sorted.length) - 1));
  return Math.round(sorted[idx]);
}

export function emitStructuredDiagnosticLog(event: DiagnosticEventRecord): void {
  if (process.env.VITEST || process.env.NODE_ENV === "test") return;
  if (event.level === "info" && event.category !== "friction") return;
  const line = JSON.stringify({
    ts: new Date(event.createdAt).toISOString(),
    cat: event.category,
    lvl: event.level,
    src: event.source,
    name: event.name,
    ...(event.statusCode !== null ? { code: event.statusCode } : {}),
    ...(event.durationMs !== null ? { ms: event.durationMs } : {}),
    ...(event.ttftMs !== null ? { ttft: event.ttftMs } : {}),
    ...(event.engineId ? { engine: event.engineId } : {}),
    ...(event.message ? { msg: event.message } : {}),
  });
  if (event.level === "error") {
    console.error(`[diag] ${line}`);
  } else {
    console.warn(`[diag] ${line}`);
  }
}

export interface DiagnosticsSummary {
  windowDays: number;
  sinceIso: string;
  generatedAt: string;
  uptimeSeconds: number;
  activeEngineId: string;
  counts: {
    totalEvents: number;
    byCategory: Record<string, number>;
    byLevel: Record<string, number>;
  };
  turns: {
    total: number;
    errors: number;
    withFailedTools: number;
    takeoverCount: number;
    ttftMs: { p50: number | null; p95: number | null; max: number | null };
    totalMs: { p50: number | null; p95: number | null; max: number | null };
    avgToolsPerTurn: number;
    byEngine: Record<string, number>;
  };
  http: {
    error4xx: number;
    error5xx: number;
    slowCount: number;
    topErrorRoutes: Array<{ route: string; statusCode: number | null; count: number; lastMessage: string }>;
    topSlowRoutes: Array<{ route: string; count: number; p95Ms: number | null; maxMs: number }>;
  };
  push: {
    dispatches: number;
    deliveredTotal: number;
    failedDispatches: number;
    queuedQuietHours: number;
    registeredDevices: number;
    webSubscriptions: number;
    recentFailures: Array<{ createdAt: number; message: string; details?: unknown }>;
  };
  websocket: {
    opens: number;
    closes: number;
    abnormalCloses: number;
    errors: number;
    avgSessionSec: number | null;
  };
  routines: {
    totalRuns: number;
    okRuns: number;
    silentRuns: number;
    errorRuns: number;
    avgDurationMs: number | null;
    recentErrors: Array<{ routineId: string; summary: string; createdAt: number }>;
  };
  clientErrors: {
    total: number;
    byName: Array<{ name: string; count: number; lastMessage: string; source: string }>;
    recent: Array<{
      id: number;
      name: string;
      source: string;
      statusCode: number | null;
      message: string;
      metadata?: Record<string, unknown>;
      createdAt: number;
    }>;
  };
  frictions: {
    total: number;
    items: Array<{
      id: number;
      tag: string;
      screen: string;
      source: string;
      threadId: string | null;
      appVersion: string;
      message: string;
      createdAt: number;
    }>;
  };
  usage: {
    messagesTotal: number;
    userMessages: number;
    assistantMessages: number;
    routineMessages: number;
    threadsActive: number;
    memoriesTotal: number;
    activityTotal: number;
    activityErrors: number;
    connectorsEnabled: number;
  };
  highlights: string[];
}

export function buildDiagnosticsSummary(
  db: HubDatabase,
  opts: { days: number; activeEngineId: string; startedAtMs: number; nowMs?: number }
): DiagnosticsSummary {
  const nowMs = opts.nowMs ?? Date.now();
  const days = Math.max(1, Math.min(30, Math.round(opts.days || 7)));
  const sinceMs = nowMs - days * 86_400_000;

  const events = db.listDiagnosticsSince(sinceMs, 10_000);
  const routineRuns = db.listRoutineRunsSince(sinceMs, 2000);
  const usage = db.getDiagnosticsUsageSnapshot(sinceMs);
  const registeredDevices = db.listPushTokenRecords().length;
  const webSubscriptions = db.listWebPushSubscriptions().length;

  const byCategory: Record<string, number> = {};
  const byLevel: Record<string, number> = { info: 0, warn: 0, error: 0 };
  for (const e of events) {
    byCategory[e.category] = (byCategory[e.category] || 0) + 1;
    byLevel[e.level] = (byLevel[e.level] || 0) + 1;
  }

  // Turns
  const turnEvents = events.filter((e) => e.category === "turn");
  const ttftVals: number[] = [];
  const totalVals: number[] = [];
  let turnErrors = 0;
  let turnFailedTools = 0;
  let takeoverCount = 0;
  let totalTools = 0;
  const byEngine: Record<string, number> = {};
  for (const e of turnEvents) {
    if (e.level === "error") turnErrors += 1;
    if (e.ttftMs !== null && e.ttftMs >= 0) ttftVals.push(e.ttftMs);
    if (e.durationMs !== null && e.durationMs >= 0) totalVals.push(e.durationMs);
    const eng = e.engineId || "unknown";
    byEngine[eng] = (byEngine[eng] || 0) + 1;
    const meta = e.metadata || {};
    if (typeof meta.toolCount === "number") totalTools += meta.toolCount;
    if (typeof meta.failedTools === "number" && meta.failedTools > 0) turnFailedTools += 1;
    if (meta.takeoverRequested === true) takeoverCount += 1;
  }

  // HTTP
  const httpEvents = events.filter((e) => e.category === "http");
  let error4xx = 0;
  let error5xx = 0;
  let slowCount = 0;
  const errRouteMap = new Map<string, { route: string; statusCode: number | null; count: number; lastMessage: string }>();
  const slowRouteMap = new Map<string, number[]>();
  for (const e of httpEvents) {
    const code = e.statusCode ?? 0;
    if (code >= 500) {
      error5xx += 1;
    } else if (code >= 400) {
      error4xx += 1;
    }
    if (code >= 400) {
      const key = `${e.name}|${code}`;
      const prev = errRouteMap.get(key);
      if (prev) {
        prev.count += 1;
      } else {
        errRouteMap.set(key, { route: e.name, statusCode: code, count: 1, lastMessage: e.message });
      }
    }
    if ((e.durationMs ?? 0) >= 1500 && code < 400) {
      slowCount += 1;
      const arr = slowRouteMap.get(e.name) ?? [];
      arr.push(e.durationMs ?? 0);
      slowRouteMap.set(e.name, arr);
    }
  }
  const topErrorRoutes = Array.from(errRouteMap.values())
    .sort((a, b) => b.count - a.count)
    .slice(0, 10);
  const topSlowRoutes = Array.from(slowRouteMap.entries())
    .map(([route, vals]) => ({
      route,
      count: vals.length,
      p95Ms: percentile(vals, 95),
      maxMs: Math.max(...vals),
    }))
    .sort((a, b) => (b.p95Ms ?? 0) - (a.p95Ms ?? 0))
    .slice(0, 10);

  // Push
  const pushEvents = events.filter((e) => e.category === "push");
  let deliveredTotal = 0;
  let failedDispatches = 0;
  let queuedQuietHours = 0;
  const recentFailures: Array<{ createdAt: number; message: string; details?: unknown }> = [];
  for (const e of pushEvents) {
    const meta = e.metadata || {};
    if (typeof meta.delivered === "number") deliveredTotal += meta.delivered;
    if (meta.queuedForDigest === true) queuedQuietHours += 1;
    if (e.level === "error") {
      failedDispatches += 1;
      if (recentFailures.length < 10) {
        recentFailures.push({ createdAt: e.createdAt, message: e.message, details: meta.details });
      }
    }
  }

  // WebSocket
  const wsEvents = events.filter((e) => e.category === "ws");
  let wsOpens = 0;
  let wsCloses = 0;
  let wsAbnormalCloses = 0;
  let wsErrors = 0;
  const wsDurationsMs: number[] = [];
  for (const e of wsEvents) {
    if (e.name === "ws_open") wsOpens += 1;
    else if (e.name === "ws_close") {
      wsCloses += 1;
      if (e.statusCode !== null && e.statusCode !== 1000 && e.statusCode !== 1001) {
        wsAbnormalCloses += 1;
      }
      if (e.durationMs !== null && e.durationMs >= 0) wsDurationsMs.push(e.durationMs);
    } else if (e.name === "ws_error") {
      wsErrors += 1;
    }
  }
  const avgSessionSec =
    wsDurationsMs.length > 0
      ? Math.round(wsDurationsMs.reduce((a, b) => a + b, 0) / wsDurationsMs.length / 1000)
      : null;

  // Routines
  let okRuns = 0;
  let silentRuns = 0;
  let errorRuns = 0;
  let routineDurSum = 0;
  const recentRoutineErrors: Array<{ routineId: string; summary: string; createdAt: number }> = [];
  for (const r of routineRuns) {
    if (r.status === "ok") okRuns += 1;
    else if (r.status === "silent") silentRuns += 1;
    else {
      errorRuns += 1;
      if (recentRoutineErrors.length < 10) {
        recentRoutineErrors.push({ routineId: r.routineId, summary: r.summary, createdAt: r.createdAt });
      }
    }
    routineDurSum += r.durationMs;
  }

  // Client errors
  const clientErrEvents = events.filter((e) => e.category === "client_error");
  const clientErrMap = new Map<string, { name: string; count: number; lastMessage: string; source: string }>();
  for (const e of clientErrEvents) {
    const key = `${e.source}|${e.name}`;
    const prev = clientErrMap.get(key);
    if (prev) prev.count += 1;
    else clientErrMap.set(key, { name: e.name, count: 1, lastMessage: e.message, source: e.source });
  }

  // Frictions
  const frictionEvents = events.filter((e) => e.category === "friction");
  const frictionItems = frictionEvents.slice(0, 50).map((e) => {
    const meta = e.metadata || {};
    return {
      id: e.id,
      tag: typeof meta.tag === "string" && meta.tag ? meta.tag : e.name,
      screen: typeof meta.screen === "string" ? meta.screen : "",
      source: e.source,
      threadId: e.threadId,
      appVersion: typeof meta.appVersion === "string" ? meta.appVersion : "",
      message: e.message,
      createdAt: e.createdAt,
    };
  });

  // Auto highlights for fast dogfooding triage
  const highlights: string[] = [];
  if (frictionItems.length > 0) {
    highlights.push(`${frictionItems.length} friction(s) signalée(s) manuellement.`);
  }
  if (turnErrors > 0) {
    highlights.push(`Tours ACP : ${turnErrors}/${turnEvents.length} en erreur.`);
  }
  const p95Turn = percentile(totalVals, 95);
  if (p95Turn !== null && p95Turn >= 15_000) {
    highlights.push(`Latence tours ACP élevée : p95 = ${(p95Turn / 1000).toFixed(1)} s.`);
  }
  if (error5xx > 0) {
    highlights.push(`Serveur HTTP : ${error5xx} erreur(s) 5xx.`);
  }
  if (failedDispatches > 0) {
    highlights.push(`Push : ${failedDispatches}/${pushEvents.length} envoi(s) en échec.`);
  }
  if (wsAbnormalCloses >= 3) {
    highlights.push(`WebSocket : ${wsAbnormalCloses} coupure(s) anormale(s).`);
  }
  if (errorRuns > 0) {
    highlights.push(`Routines/Veilles : ${errorRuns}/${routineRuns.length} échec(s).`);
  }
  if (clientErrEvents.length > 0) {
    highlights.push(`Mobile/Client : ${clientErrEvents.length} erreur(s) remontée(s).`);
  }
  if (highlights.length === 0) {
    highlights.push("Aucune anomalie majeure détectée sur la période.");
  }

  return {
    windowDays: days,
    sinceIso: new Date(sinceMs).toISOString(),
    generatedAt: new Date(nowMs).toISOString(),
    uptimeSeconds: Math.max(0, Math.round((nowMs - opts.startedAtMs) / 1000)),
    activeEngineId: opts.activeEngineId,
    counts: {
      totalEvents: events.length,
      byCategory,
      byLevel,
    },
    turns: {
      total: turnEvents.length,
      errors: turnErrors,
      withFailedTools: turnFailedTools,
      takeoverCount,
      ttftMs: {
        p50: percentile(ttftVals, 50),
        p95: percentile(ttftVals, 95),
        max: ttftVals.length > 0 ? Math.max(...ttftVals) : null,
      },
      totalMs: {
        p50: percentile(totalVals, 50),
        p95: p95Turn,
        max: totalVals.length > 0 ? Math.max(...totalVals) : null,
      },
      avgToolsPerTurn: turnEvents.length > 0 ? Number((totalTools / turnEvents.length).toFixed(2)) : 0,
      byEngine,
    },
    http: {
      error4xx,
      error5xx,
      slowCount,
      topErrorRoutes,
      topSlowRoutes,
    },
    push: {
      dispatches: pushEvents.length,
      deliveredTotal,
      failedDispatches,
      queuedQuietHours,
      registeredDevices,
      webSubscriptions,
      recentFailures,
    },
    websocket: {
      opens: wsOpens,
      closes: wsCloses,
      abnormalCloses: wsAbnormalCloses,
      errors: wsErrors,
      avgSessionSec,
    },
    routines: {
      totalRuns: routineRuns.length,
      okRuns,
      silentRuns,
      errorRuns,
      avgDurationMs: routineRuns.length > 0 ? Math.round(routineDurSum / routineRuns.length) : null,
      recentErrors: recentRoutineErrors,
    },
    clientErrors: {
      total: clientErrEvents.length,
      byName: Array.from(clientErrMap.values())
        .sort((a, b) => b.count - a.count)
        .slice(0, 10),
      recent: clientErrEvents.slice(0, 20).map((e) => ({
        id: e.id,
        name: e.name,
        source: e.source,
        statusCode: e.statusCode,
        message: e.message,
        ...(e.metadata ? { metadata: e.metadata } : {}),
        createdAt: e.createdAt,
      })),
    },
    frictions: {
      total: frictionEvents.length,
      items: frictionItems,
    },
    usage,
    highlights,
  };
}
