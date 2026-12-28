import crypto from "node:crypto";
import fs from "node:fs";
import { createRequire } from "node:module";
import path from "node:path";
import type { DatabaseSync as DatabaseSyncType } from "node:sqlite";
import {
  emitStructuredDiagnosticLog,
  sanitizeDiagnosticMeta,
  sanitizeDiagnosticText,
  VALID_DIAGNOSTIC_CATEGORIES,
  VALID_DIAGNOSTIC_LEVELS,
  VALID_DIAGNOSTIC_SOURCES,
  type DiagnosticCategory,
  type DiagnosticEventRecord,
  type DiagnosticLevel,
  type DiagnosticSource,
  type RecordDiagnosticInput,
} from "./diagnostics.js";

const { DatabaseSync } = createRequire(import.meta.url)("node:sqlite") as typeof import("node:sqlite");

/**
 * Infers native push platform ("ios" | "android") when missing/blank.
 * APNs device tokens are 64-character hex strings; FCM registration tokens are longer base64url/colon tokens.
 */
export function inferPushPlatform(token: string, platform?: string | null): "ios" | "android" {
  const normalized = typeof platform === "string" ? platform.trim().toLowerCase() : "";
  if (normalized === "ios" || normalized === "android") {
    return normalized;
  }
  return /^[a-f0-9]{64}$/i.test(token.trim()) ? "ios" : "android";
}

export interface ImageAttachment {
  data: string;
  mimeType: string;
}

export interface ToolEventRecord {
  id: string;
  name: string;
  status: string;
  url?: string;
  startedAt?: number;
  finishedAt?: number;
  durationMs?: number;
  summary?: string;
}

export type MessageDeliveryStatus = "sent" | "steered" | "queued" | "held_approval" | "cancelled";

export interface QueuedMessageRecord {
  id: string;
  threadId: string;
  messageId: number;
  clientMessageId: string | null;
  text: string;
  images: ImageAttachment[];
  status: "queued" | "held_approval" | "dispatched" | "cancelled";
  createdAt: number;
}

export interface ChatMessage {
  id: number;
  thread_id: string;
  role: "user" | "assistant" | "routine";
  text: string;
  images: ImageAttachment[];
  tool_events: ToolEventRecord[];
  artifacts?: ArtifactRecord[];
  rich_blocks?: RichBlock[];
  browser_url: string | null;
  takeover_requested: boolean;
  client_message_id?: string | null;
  delivery_status?: MessageDeliveryStatus | null;
  created_at: number;
}

export type ThreadKind = "chat" | "goal";
export type ThreadStatus = "active" | "paused" | "completed" | "archived";

export interface ThreadRecord {
  id: string;
  title: string;
  kind: ThreadKind;
  status: ThreadStatus;
  goalSummary: string;
  pinned: boolean;
  messageCount: number;
  lastMessagePreview: string;
  createdAt: number;
  updatedAt: number;
}

export interface StoredArtifactRow {
  id: string;
  threadId: string;
  title: string;
  filename: string;
  mimeType: string;
  sizeBytes: number;
  relPath: string;
  createdAt: number;
}

export interface ArtifactRecord {
  id: string;
  threadId: string;
  title: string;
  filename: string;
  mimeType: string;
  sizeBytes: number;
  downloadUrl: string;
  createdAt: number;
}

export type RichBlockKind = "image" | "metrics" | "table" | "chart" | "card" | "html";

export interface RichBlockMetric {
  label: string;
  value: string;
  delta?: string;
  tone?: "positive" | "accent" | "neutral";
}

export interface RichBlockChartPoint {
  label: string;
  value: number;
  color?: "positive" | "accent" | "neutral";
}

export interface RichBlockCardItem {
  label: string;
  value?: string;
  detail?: string;
  badge?: string;
  checked?: boolean;
}

export interface RichBlock {
  id: string;
  kind: RichBlockKind;
  title?: string;
  subtitle?: string;
  badge?: string;
  caption?: string;
  imageUrl?: string;
  mimeType?: string;
  artifactId?: string;
  metrics?: RichBlockMetric[];
  headers?: string[];
  rows?: string[][];
  chartType?: "bar" | "line" | "progress";
  unit?: string;
  series?: RichBlockChartPoint[];
  items?: RichBlockCardItem[];
  actionLabel?: string;
  actionUrl?: string;
  openBrowser?: boolean;
  html?: string;
  height?: number;
  createdAt?: number;
}

export type RoutineKind = "recurring" | "once" | "watcher";

export interface RoutineRecord {
  id: string;
  name: string;
  cron: string;
  prompt: string;
  enabled: boolean;
  last_run_at: number | null;
  last_status: string | null;
  created_at: number;
  kind: RoutineKind;
  run_at: number | null;
  notify_only_if_relevant: boolean;
  state_json: string;
  thread_id: string;
}

export interface PushTokenRecord {
  token: string;
  platform: string | null;
  device_id: string | null;
  push_e2e_key: string | null;
  updated_at: number;
}

export interface WebPushSubscriptionRecord {
  endpoint: string;
  p256dh: string;
  auth: string;
  createdAt: number;
  updatedAt: number;
}

export type ExternalChannelKind = "telegram" | "webhook";

export interface StoredExternalChannelRecord {
  id: string;
  kind: ExternalChannelKind;
  displayName: string;
  enabled: boolean;
  configJson: string;
  secretsEnc: string | null;
  forwardWatchers: boolean;
  forwardSentinel: boolean;
  lastActivityAt: number | null;
  lastError: string | null;
  createdAt: number;
  updatedAt: number;
}

export interface GpmExtensionConfig {
  enabled: boolean;
  googleConnected: boolean;
  passwordsSyncEnabled: boolean;
  accountHint: string | null;
  autoApproveLogins: boolean;
  allowAccountCreation: boolean;
  updatedAt: number;
}

export interface ConnectedSiteRecord {
  domain: string;
  lastUrl: string;
  connectedAt: number;
}

export interface PairedDeviceRecord {
  id: string;
  name: string;
  platform: string | null;
  pubkey: string | null;
  createdAt: number;
  lastSeenAt: number;
  revokedAt: number | null;
}

export type ConnectorAutonomy = "readonly" | "ask_before_write" | "autonomous";
export type ConnectorKind = "google_workspace" | "email_imap" | "web_fetch" | "remote_mcp";

export interface StoredConnectorRecord {
  id: string;
  kind: ConnectorKind;
  displayName: string;
  enabled: boolean;
  autonomy: ConnectorAutonomy;
  accountLabel: string | null;
  configJson: string;
  secretsEnc: string | null;
  updatedAt: number;
}

export interface VaultSiteRecord {
  id: string;
  label: string;
  domain: string;
  username_hint: string;
  source: string;
  has_totp: boolean;
  created_at: number;
  updated_at: number;
}

export type MemoryCategory = "preference" | "fact" | "contact" | "goal" | "instruction";

export interface MemoryRecord {
  id: string;
  category: MemoryCategory;
  content: string;
  source: "agent" | "user";
  pinned: boolean;
  confidence: number;
  lastAccessedAt: number | null;
  createdAt: number;
  updatedAt: number;
}

export interface UserProfile {
  displayName: string;
  tone: string;
  language: string;
  timezone: string;
  emailSignature: string;
  workContext: string;
  preferencesSummary: string;
  updatedAt: number;
}

export interface CrossThreadSearchHit {
  messageId: number;
  threadId: string;
  threadTitle: string;
  role: "user" | "assistant" | "routine";
  snippet: string;
  createdAt: number;
}

export interface QuietHoursConfig {
  enabled: boolean;
  startHour: number;
  startMinute: number;
  endHour: number;
  endMinute: number;
  timezone: string;
  allowSentinelUrgent: boolean;
}

export interface NotificationDigestItem {
  id: number;
  title: string;
  body: string;
  threadId: string | null;
  routineId: string | null;
  createdAt: number;
}

export interface RoutineRunRecord {
  id: number;
  routineId: string;
  status: "ok" | "silent" | "error";
  suppressed: boolean;
  summary: string;
  durationMs: number;
  createdAt: number;
}

export type ActivityCategory =
  | "connector"
  | "sentinel"
  | "memory"
  | "routine"
  | "vault"
  | "browser"
  | "workspace"
  | "channel";
export type ActivityStatus = "ok" | "approved" | "draft" | "denied" | "blocked" | "error";

export interface ActivityLogRecord {
  id: number;
  category: ActivityCategory;
  toolName: string;
  title: string;
  detail: string;
  status: ActivityStatus;
  threadId?: string | null;
  engineId?: string | null;
  durationMs?: number | null;
  metadata?: Record<string, unknown> | null;
  createdAt: number;
}

const VALID_MEMORY_CATEGORIES: ReadonlySet<string> = new Set([
  "preference",
  "fact",
  "contact",
  "goal",
  "instruction",
]);

const VALID_ACTIVITY_CATEGORIES: ReadonlySet<string> = new Set([
  "connector",
  "sentinel",
  "memory",
  "routine",
  "vault",
  "browser",
  "workspace",
  "channel",
]);

const VALID_ACTIVITY_STATUSES: ReadonlySet<string> = new Set([
  "ok",
  "approved",
  "draft",
  "denied",
  "blocked",
  "error",
]);

const STOPWORDS = new Set([
  "le", "la", "les", "un", "une", "des", "du", "de", "d", "l", "et", "ou", "a", "au", "aux",
  "en", "dans", "sur", "pour", "par", "avec", "sans", "ce", "cet", "cette", "ces", "mon", "ma",
  "mes", "ton", "ta", "tes", "son", "sa", "ses", "nos", "vos", "leurs", "je", "tu", "il", "elle",
  "on", "nous", "vous", "ils", "elles", "me", "te", "se", "lui", "que", "qui", "quoi", "dont",
  "est", "sont", "etre", "avoir", "ai", "as", "ont", "pas", "plus", "très", "tres", "tout",
  "the", "and", "for", "with", "that", "this", "from", "are", "was", "were", "have", "has",
  "you", "your", "can", "will", "please", "peux", "veux", "fais", "faire", "moi", "stp",
]);

export function normalizeTextForMatch(input: string): string {
  return input
    .normalize("NFD")
    .replace(/\p{Diacritic}/gu, "")
    .toLowerCase()
    .replace(/[^\p{L}\p{N}]+/gu, " ")
    .trim();
}

export function sanitizeFtsTokens(raw: string, opts?: { stripStopwords?: boolean; maxTokens?: number }): string[] {
  const maxTokens = opts?.maxTokens ?? 10;
  const cleaned = (raw || "")
    .normalize("NFC")
    .replace(/[^\p{L}\p{N}]+/gu, " ")
    .trim();
  if (!cleaned) return [];
  const rawTokens = cleaned.split(/\s+/).filter(Boolean);
  const seen = new Set<string>();
  const tokens: string[] = [];
  for (const t of rawTokens) {
    const fold = normalizeTextForMatch(t);
    if (!fold) continue;
    if (opts?.stripStopwords && (fold.length < 3 || STOPWORDS.has(fold))) {
      continue;
    }
    if (seen.has(fold)) continue;
    seen.add(fold);
    tokens.push(t);
    if (tokens.length >= maxTokens) break;
  }
  return tokens;
}

export function buildSafeFtsQuery(raw: string, mode: "and" | "or" = "and", stripStopwords = false): string {
  const tokens = sanitizeFtsTokens(raw, { stripStopwords, maxTokens: 10 });
  if (tokens.length === 0) return "";
  const joiner = mode === "or" ? " OR " : " AND ";
  // Quoting every token guarantees FTS5 operators (AND/OR/NOT/NEAR) and symbols never cause syntax errors.
  return tokens.map((tok) => `"${tok.replace(/"/g, "")}"*`).join(joiner);
}

function jaccardSimilarity(a: string, b: string): number {
  const tokA = new Set(normalizeTextForMatch(a).split(/\s+/).filter(Boolean));
  const tokB = new Set(normalizeTextForMatch(b).split(/\s+/).filter(Boolean));
  if (tokA.size === 0 || tokB.size === 0) return 0;
  let inter = 0;
  for (const t of tokA) {
    if (tokB.has(t)) inter += 1;
  }
  const union = tokA.size + tokB.size - inter;
  return union === 0 ? 0 : inter / union;
}

const SINGLE_VALUE_FACT_PATTERNS: Array<{ key: string; re: RegExp }> = [
  {
    key: "residence",
    re: /^(?:(?:l\s+)?utilisateur\s+|je\s+|il\s+|elle\s+)?(?:habite\s+a|vit\s+a|reside\s+a|domicile\s*(?:a)?|ville\s+de\s+residence|lives\s+in)\b/,
  },
  {
    key: "timezone",
    re: /^(?:(?:l\s+)?utilisateur\s+|mon\s+|my\s+)?(?:fuseau(?:\s+horaire)?|timezone|time\s+zone)\b/,
  },
  {
    key: "signature",
    re: /^(?:(?:l\s+)?utilisateur\s+|ma\s+|mon\s+|my\s+)?(?:signature(?:\s+email|\s+mail)?|email\s+signature)\b/,
  },
  {
    key: "preferred_airline",
    re: /^(?:(?:l\s+)?utilisateur\s+|ma\s+|mon\s+|my\s+)?(?:compagnie(?:\s+aerienne)?\s+preferee|preferred\s+airline)\b/,
  },
  {
    key: "preferred_language",
    re: /^(?:(?:l\s+)?utilisateur\s+|ma\s+|my\s+)?(?:langue\s+preferee|preferred\s+language)\b/,
  },
  {
    key: "display_name",
    re: /^(?:(?:l\s+)?utilisateur\s+|je\s+m\s+appelle|mon\s+prenom|mon\s+nom|prenom\s+de\s+l\s+utilisateur)\b/,
  },
  {
    key: "work_role",
    re: /^(?:(?:l\s+)?utilisateur\s+|mon\s+)?(?:poste\s+actuel|metier|profession|travaille\s+chez|entreprise\s+actuelle)\b/,
  },
];

function extractSingleValueFactKey(content: string): string | null {
  const norm = normalizeTextForMatch(content);
  if (!norm) return null;
  for (const p of SINGLE_VALUE_FACT_PATTERNS) {
    if (p.re.test(norm)) return p.key;
  }
  // Generic "Subject : Value" single-value pattern (only when prefix before ':' is clean & short)
  const colonIdx = content.indexOf(":");
  if (colonIdx > 2 && colonIdx <= 42) {
    const rawPrefix = content.slice(0, colonIdx);
    const normPrefix = normalizeTextForMatch(rawPrefix)
      .replace(/^(?:l\s+utilisateur\s+|mon\s+|ma\s+|mes\s+|my\s+)/, "")
      .trim();
    const rest = normalizeTextForMatch(content.slice(colonIdx + 1));
    if (normPrefix.length >= 4 && normPrefix.split(/\s+/).length <= 4 && rest.length >= 1) {
      return `kv:${normPrefix}`;
    }
  }
  return null;
}

export function isValidIanaTimezone(tz: string): boolean {
  if (!tz || typeof tz !== "string") return false;
  try {
    new Intl.DateTimeFormat("en-US", { timeZone: tz.trim() }).format(new Date());
    return true;
  } catch {
    return false;
  }
}

export class HubDatabase {
  private db: DatabaseSyncType;
  private ftsEnabled = false;
  private diagnosticInsertCount = 0;

  constructor(dbPath: string) {
    fs.mkdirSync(path.dirname(dbPath), { recursive: true });
    this.db = new DatabaseSync(dbPath);
    this.db.exec("PRAGMA journal_mode = WAL;");
    this.initSchema();
  }

  private initSchema(): void {
    this.db.exec(`
      CREATE TABLE IF NOT EXISTS threads (
        id TEXT PRIMARY KEY,
        title TEXT NOT NULL,
        kind TEXT NOT NULL DEFAULT 'chat',
        status TEXT NOT NULL DEFAULT 'active',
        goal_summary TEXT NOT NULL DEFAULT '',
        pinned INTEGER NOT NULL DEFAULT 0,
        created_at INTEGER NOT NULL,
        updated_at INTEGER NOT NULL
      );

      CREATE TABLE IF NOT EXISTS sessions (
        id TEXT PRIMARY KEY,
        acp_session_id TEXT,
        created_at INTEGER NOT NULL,
        updated_at INTEGER NOT NULL
      );

      CREATE TABLE IF NOT EXISTS messages (
        id INTEGER PRIMARY KEY AUTOINCREMENT,
        thread_id TEXT NOT NULL,
        role TEXT NOT NULL,
        text TEXT NOT NULL,
        images_json TEXT,
        tool_events_json TEXT,
        artifacts_json TEXT,
        browser_url TEXT,
        takeover_requested INTEGER NOT NULL DEFAULT 0,
        client_message_id TEXT,
        delivery_status TEXT,
        created_at INTEGER NOT NULL
      );

      CREATE INDEX IF NOT EXISTS idx_messages_thread ON messages(thread_id, id);

      CREATE TABLE IF NOT EXISTS queued_messages (
        id TEXT PRIMARY KEY,
        thread_id TEXT NOT NULL,
        message_id INTEGER NOT NULL,
        client_message_id TEXT,
        text TEXT NOT NULL,
        images_json TEXT,
        status TEXT NOT NULL DEFAULT 'queued',
        created_at INTEGER NOT NULL
      );

      CREATE INDEX IF NOT EXISTS idx_queued_messages_thread ON queued_messages(thread_id, status, created_at);

      CREATE TABLE IF NOT EXISTS routines (
        id TEXT PRIMARY KEY,
        name TEXT NOT NULL,
        cron TEXT NOT NULL,
        prompt TEXT NOT NULL,
        enabled INTEGER NOT NULL DEFAULT 1,
        last_run_at INTEGER,
        last_status TEXT,
        created_at INTEGER NOT NULL,
        kind TEXT NOT NULL DEFAULT 'recurring',
        run_at INTEGER,
        notify_only_if_relevant INTEGER NOT NULL DEFAULT 0,
        state_json TEXT NOT NULL DEFAULT '{}',
        thread_id TEXT NOT NULL DEFAULT 'main'
      );

      CREATE TABLE IF NOT EXISTS artifacts (
        id TEXT PRIMARY KEY,
        thread_id TEXT NOT NULL DEFAULT 'main',
        title TEXT NOT NULL,
        filename TEXT NOT NULL,
        mime_type TEXT NOT NULL,
        size_bytes INTEGER NOT NULL,
        rel_path TEXT NOT NULL,
        created_at INTEGER NOT NULL
      );

      CREATE INDEX IF NOT EXISTS idx_artifacts_thread ON artifacts(thread_id, created_at DESC);

      CREATE TABLE IF NOT EXISTS push_tokens (
        token TEXT PRIMARY KEY,
        platform TEXT,
        device_id TEXT,
        push_e2e_key TEXT,
        updated_at INTEGER NOT NULL
      );

      CREATE TABLE IF NOT EXISTS web_push_subscriptions (
        endpoint TEXT PRIMARY KEY,
        p256dh TEXT NOT NULL,
        auth TEXT NOT NULL,
        created_at INTEGER NOT NULL,
        updated_at INTEGER NOT NULL
      );

      CREATE TABLE IF NOT EXISTS external_channels (
        id TEXT PRIMARY KEY,
        kind TEXT NOT NULL,
        display_name TEXT NOT NULL,
        enabled INTEGER NOT NULL DEFAULT 1,
        config_json TEXT NOT NULL DEFAULT '{}',
        secrets_enc TEXT,
        forward_watchers INTEGER NOT NULL DEFAULT 1,
        forward_sentinel INTEGER NOT NULL DEFAULT 1,
        last_activity_at INTEGER,
        last_error TEXT,
        created_at INTEGER NOT NULL,
        updated_at INTEGER NOT NULL
      );

      CREATE TABLE IF NOT EXISTS vault_sites (
        id TEXT PRIMARY KEY,
        label TEXT NOT NULL,
        domain TEXT NOT NULL,
        username_hint TEXT NOT NULL,
        source TEXT NOT NULL,
        has_totp INTEGER NOT NULL DEFAULT 0,
        created_at INTEGER NOT NULL,
        updated_at INTEGER NOT NULL
      );

      CREATE INDEX IF NOT EXISTS idx_vault_sites_domain ON vault_sites(domain);

      CREATE TABLE IF NOT EXISTS extensions_config (
        id TEXT PRIMARY KEY,
        config_json TEXT NOT NULL,
        updated_at INTEGER NOT NULL
      );

      CREATE TABLE IF NOT EXISTS connected_sites (
        domain TEXT PRIMARY KEY,
        last_url TEXT NOT NULL,
        connected_at INTEGER NOT NULL
      );

      CREATE TABLE IF NOT EXISTS kv_meta (
        key TEXT PRIMARY KEY,
        value TEXT NOT NULL,
        updated_at INTEGER NOT NULL
      );

      CREATE TABLE IF NOT EXISTS pairing_tokens (
        token_hash TEXT PRIMARY KEY,
        expires_at INTEGER NOT NULL,
        created_at INTEGER NOT NULL,
        used_at INTEGER
      );

      CREATE TABLE IF NOT EXISTS paired_devices (
        id TEXT PRIMARY KEY,
        name TEXT NOT NULL,
        platform TEXT,
        pubkey TEXT,
        token_hash TEXT NOT NULL UNIQUE,
        push_e2e_key TEXT NOT NULL,
        created_at INTEGER NOT NULL,
        last_seen_at INTEGER NOT NULL,
        revoked_at INTEGER
      );

      CREATE TABLE IF NOT EXISTS connectors (
        id TEXT PRIMARY KEY,
        kind TEXT NOT NULL,
        display_name TEXT NOT NULL,
        enabled INTEGER NOT NULL DEFAULT 0,
        autonomy TEXT NOT NULL DEFAULT 'ask_before_write',
        account_label TEXT,
        config_json TEXT NOT NULL DEFAULT '{}',
        secrets_enc TEXT,
        updated_at INTEGER NOT NULL
      );

      CREATE TABLE IF NOT EXISTS memories (
        id TEXT PRIMARY KEY,
        category TEXT NOT NULL DEFAULT 'fact',
        content TEXT NOT NULL,
        source TEXT NOT NULL DEFAULT 'agent',
        pinned INTEGER NOT NULL DEFAULT 0,
        confidence REAL NOT NULL DEFAULT 1.0,
        last_accessed_at INTEGER,
        created_at INTEGER NOT NULL,
        updated_at INTEGER NOT NULL
      );

      CREATE INDEX IF NOT EXISTS idx_memories_updated ON memories(updated_at DESC);

      CREATE TABLE IF NOT EXISTS activity_log (
        id INTEGER PRIMARY KEY AUTOINCREMENT,
        category TEXT NOT NULL,
        tool_name TEXT NOT NULL,
        title TEXT NOT NULL,
        detail TEXT NOT NULL DEFAULT '',
        status TEXT NOT NULL DEFAULT 'ok',
        thread_id TEXT,
        engine_id TEXT,
        duration_ms INTEGER,
        metadata_json TEXT,
        created_at INTEGER NOT NULL
      );

      CREATE INDEX IF NOT EXISTS idx_activity_created ON activity_log(created_at DESC);

      CREATE TABLE IF NOT EXISTS notification_digest_queue (
        id INTEGER PRIMARY KEY AUTOINCREMENT,
        title TEXT NOT NULL,
        body TEXT NOT NULL,
        thread_id TEXT,
        routine_id TEXT,
        created_at INTEGER NOT NULL
      );

      CREATE TABLE IF NOT EXISTS routine_runs (
        id INTEGER PRIMARY KEY AUTOINCREMENT,
        routine_id TEXT NOT NULL,
        status TEXT NOT NULL,
        suppressed INTEGER NOT NULL DEFAULT 0,
        summary TEXT NOT NULL DEFAULT '',
        duration_ms INTEGER NOT NULL DEFAULT 0,
        created_at INTEGER NOT NULL
      );

      CREATE INDEX IF NOT EXISTS idx_routine_runs_routine ON routine_runs(routine_id, created_at DESC);

      CREATE TABLE IF NOT EXISTS diagnostics_events (
        id INTEGER PRIMARY KEY AUTOINCREMENT,
        category TEXT NOT NULL,
        level TEXT NOT NULL DEFAULT 'info',
        name TEXT NOT NULL,
        status_code INTEGER,
        duration_ms INTEGER,
        ttft_ms INTEGER,
        thread_id TEXT,
        engine_id TEXT,
        source TEXT NOT NULL DEFAULT 'server',
        message TEXT NOT NULL DEFAULT '',
        metadata_json TEXT,
        created_at INTEGER NOT NULL
      );

      CREATE INDEX IF NOT EXISTS idx_diagnostics_created ON diagnostics_events(created_at DESC);
      CREATE INDEX IF NOT EXISTS idx_diagnostics_cat_created ON diagnostics_events(category, created_at DESC);

      CREATE TABLE IF NOT EXISTS rich_blocks (
        id TEXT PRIMARY KEY,
        thread_id TEXT NOT NULL DEFAULT 'main',
        kind TEXT NOT NULL,
        payload_json TEXT NOT NULL,
        created_at INTEGER NOT NULL
      );

      CREATE INDEX IF NOT EXISTS idx_rich_blocks_thread_created ON rich_blocks(thread_id, created_at DESC);
    `);

    // Safe additive ALTER TABLE migrations for existing databases
    this.ensureColumn("routines", "kind", "TEXT NOT NULL DEFAULT 'recurring'");
    this.ensureColumn("routines", "run_at", "INTEGER");
    this.ensureColumn("routines", "notify_only_if_relevant", "INTEGER NOT NULL DEFAULT 0");
    this.ensureColumn("routines", "state_json", "TEXT NOT NULL DEFAULT '{}'");
    this.ensureColumn("routines", "thread_id", "TEXT NOT NULL DEFAULT 'main'");
    this.ensureColumn("messages", "artifacts_json", "TEXT");
    this.ensureColumn("messages", "rich_blocks_json", "TEXT");
    this.ensureColumn("messages", "client_message_id", "TEXT");
    this.ensureColumn("messages", "delivery_status", "TEXT");
    this.db.exec(`
      CREATE UNIQUE INDEX IF NOT EXISTS idx_messages_client_id
      ON messages(thread_id, client_message_id)
      WHERE client_message_id IS NOT NULL;
    `);
    this.ensureColumn("push_tokens", "device_id", "TEXT");
    this.ensureColumn("push_tokens", "push_e2e_key", "TEXT");
    // Repair legacy push_tokens rows stored with NULL/blank platform (e.g. Android kotlinx.serialization encodeDefaults=false)
    const missingPlatformRows = this.db
      .prepare("SELECT token FROM push_tokens WHERE platform IS NULL OR TRIM(platform) = ''")
      .all() as Array<{ token: string }>;
    if (missingPlatformRows.length > 0) {
      const repairStmt = this.db.prepare("UPDATE push_tokens SET platform = ? WHERE token = ?");
      for (const row of missingPlatformRows) {
        repairStmt.run(inferPushPlatform(row.token, null), row.token);
      }
    }
    this.ensureColumn("memories", "pinned", "INTEGER NOT NULL DEFAULT 0");
    this.ensureColumn("memories", "confidence", "REAL NOT NULL DEFAULT 1.0");
    this.ensureColumn("memories", "last_accessed_at", "INTEGER");
    this.ensureColumn("activity_log", "thread_id", "TEXT");
    this.ensureColumn("activity_log", "engine_id", "TEXT");
    this.ensureColumn("activity_log", "duration_ms", "INTEGER");
    this.ensureColumn("activity_log", "metadata_json", "TEXT");

    // SQLite FTS5 full-text indexes for Sovereign Memory v2 & cross-thread episodic search
    this.initFts5();

    // Seed default main thread
    const now = Date.now();
    this.db
      .prepare(
        `INSERT OR IGNORE INTO threads (id, title, kind, status, goal_summary, pinned, created_at, updated_at)
         VALUES ('main', 'Fil principal', 'chat', 'active', '', 1, ?, ?)`
      )
      .run(now, now);
  }

  private initFts5(): void {
    try {
      this.db.exec(`
        CREATE VIRTUAL TABLE IF NOT EXISTS memories_fts USING fts5(
          memory_id UNINDEXED,
          category,
          content,
          tokenize='unicode61 remove_diacritics 2'
        );

        CREATE VIRTUAL TABLE IF NOT EXISTS messages_fts USING fts5(
          message_id UNINDEXED,
          thread_id UNINDEXED,
          role UNINDEXED,
          text,
          tokenize='unicode61 remove_diacritics 2'
        );
      `);
      this.ftsEnabled = true;
      this.backfillFts5();
    } catch {
      this.ftsEnabled = false;
    }
  }

  private backfillFts5(): void {
    if (!this.ftsEnabled) return;
    try {
      this.db.exec(`
        DELETE FROM memories_fts WHERE memory_id NOT IN (SELECT id FROM memories);
        INSERT INTO memories_fts (memory_id, category, content)
        SELECT id, category, content FROM memories
        WHERE id NOT IN (SELECT memory_id FROM memories_fts);

        DELETE FROM messages_fts WHERE rowid NOT IN (SELECT id FROM messages);
        INSERT INTO messages_fts (rowid, message_id, thread_id, role, text)
        SELECT id, CAST(id AS TEXT), thread_id, role, text FROM messages
        WHERE id NOT IN (SELECT rowid FROM messages_fts);
      `);
    } catch {
      // Non-fatal: LIKE fallback remains active
    }
  }

  private syncMemoryFts(id: string, category: string, content: string): void {
    if (!this.ftsEnabled) return;
    try {
      this.db.prepare("DELETE FROM memories_fts WHERE memory_id = ?").run(id);
      this.db
        .prepare("INSERT INTO memories_fts (memory_id, category, content) VALUES (?, ?, ?)")
        .run(id, category, content);
    } catch {
      // Graceful fallback
    }
  }

  private deleteMemoryFts(id: string): void {
    if (!this.ftsEnabled) return;
    try {
      this.db.prepare("DELETE FROM memories_fts WHERE memory_id = ?").run(id);
    } catch {
      // Graceful fallback
    }
  }

  private syncMessageFts(id: number, threadId: string, role: string, text: string): void {
    if (!this.ftsEnabled) return;
    try {
      this.db
        .prepare(
          "INSERT OR REPLACE INTO messages_fts (rowid, message_id, thread_id, role, text) VALUES (?, ?, ?, ?, ?)"
        )
        .run(id, String(id), threadId, role, text);
    } catch {
      // Graceful fallback
    }
  }

  private deleteThreadMessagesFts(threadId: string): void {
    if (!this.ftsEnabled) return;
    try {
      this.db
        .prepare("DELETE FROM messages_fts WHERE rowid IN (SELECT id FROM messages WHERE thread_id = ?)")
        .run(threadId);
    } catch {
      // Graceful fallback
    }
  }

  private ensureColumn(table: string, column: string, definition: string): void {
    const cols = this.db.prepare(`PRAGMA table_info(${table})`).all() as Array<{ name: string }>;
    if (!cols.some((c) => c.name === column)) {
      this.db.exec(`ALTER TABLE ${table} ADD COLUMN ${column} ${definition};`);
    }
  }

  getMeta(key: string): string | null {
    const row = this.db
      .prepare("SELECT value FROM kv_meta WHERE key = ?")
      .get(key) as { value: string } | undefined;
    return row?.value ?? null;
  }

  setMeta(key: string, value: string): void {
    this.db
      .prepare(
        `INSERT INTO kv_meta (key, value, updated_at)
         VALUES (?, ?, ?)
         ON CONFLICT(key) DO UPDATE SET value = excluded.value, updated_at = excluded.updated_at`
      )
      .run(key, value, Date.now());
  }

  deleteMeta(key: string): void {
    this.db.prepare("DELETE FROM kv_meta WHERE key = ?").run(key);
  }

  getAcpSessionId(threadId = "main"): string | null {
    const row = this.db
      .prepare("SELECT acp_session_id FROM sessions WHERE id = ?")
      .get(threadId) as { acp_session_id: string | null } | undefined;
    return row?.acp_session_id ?? null;
  }

  setAcpSessionId(acpSessionId: string | null, threadId = "main"): void {
    const now = Date.now();
    this.db
      .prepare(
        `INSERT INTO sessions (id, acp_session_id, created_at, updated_at)
         VALUES (?, ?, ?, ?)
         ON CONFLICT(id) DO UPDATE SET acp_session_id = excluded.acp_session_id, updated_at = excluded.updated_at`
      )
      .run(threadId, acpSessionId, now, now);
  }

  addMessage(input: {
    threadId?: string;
    role: "user" | "assistant" | "routine";
    text: string;
    images?: ImageAttachment[];
    toolEvents?: ToolEventRecord[];
    artifacts?: ArtifactRecord[];
    richBlocks?: RichBlock[];
    browserUrl?: string | null;
    takeoverRequested?: boolean;
    clientMessageId?: string | null;
    deliveryStatus?: MessageDeliveryStatus | null;
  }): ChatMessage {
    const threadId = (input.threadId || "main").trim() || "main";
    const now = Date.now();
    const images = input.images ?? [];
    const toolEvents = input.toolEvents ?? [];
    const artifacts = input.artifacts ?? [];
    const richBlocks = input.richBlocks ?? [];
    const takeover = input.takeoverRequested ? 1 : 0;
    const clientMessageId = input.clientMessageId?.trim() ? input.clientMessageId.trim().slice(0, 128) : null;
    const deliveryStatus = input.deliveryStatus ?? null;

    if (clientMessageId) {
      const existing = this.findMessageByClientId(threadId, clientMessageId);
      if (existing) {
        return existing;
      }
    }

    // Keep thread row fresh
    this.db
      .prepare("UPDATE threads SET updated_at = ? WHERE id = ?")
      .run(now, threadId);

    const info = this.db
      .prepare(
        `INSERT INTO messages (thread_id, role, text, images_json, tool_events_json, artifacts_json, rich_blocks_json, browser_url, takeover_requested, client_message_id, delivery_status, created_at)
         VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)`
      )
      .run(
        threadId,
        input.role,
        input.text,
        images.length ? JSON.stringify(images) : null,
        toolEvents.length ? JSON.stringify(toolEvents) : null,
        artifacts.length ? JSON.stringify(artifacts) : null,
        richBlocks.length ? JSON.stringify(richBlocks) : null,
        input.browserUrl ?? null,
        takeover,
        clientMessageId,
        deliveryStatus,
        now
      );

    const msgId = Number(info.lastInsertRowid);
    this.syncMessageFts(msgId, threadId, input.role, input.text);

    return {
      id: msgId,
      thread_id: threadId,
      role: input.role,
      text: input.text,
      images,
      tool_events: toolEvents,
      ...(artifacts.length ? { artifacts } : {}),
      ...(richBlocks.length ? { rich_blocks: richBlocks } : {}),
      browser_url: input.browserUrl ?? null,
      takeover_requested: Boolean(takeover),
      ...(clientMessageId ? { client_message_id: clientMessageId } : {}),
      ...(deliveryStatus ? { delivery_status: deliveryStatus } : {}),
      created_at: now,
    };
  }

  private mapMessageRow(r: {
    id: number;
    thread_id: string;
    role: "user" | "assistant" | "routine";
    text: string;
    images_json: string | null;
    tool_events_json: string | null;
    artifacts_json: string | null;
    rich_blocks_json: string | null;
    browser_url: string | null;
    takeover_requested: number;
    client_message_id?: string | null;
    delivery_status?: string | null;
    created_at: number;
  }): ChatMessage {
    const parsedArtifacts = r.artifacts_json
      ? (JSON.parse(r.artifacts_json) as ArtifactRecord[])
      : [];
    const parsedRichBlocks = r.rich_blocks_json
      ? (JSON.parse(r.rich_blocks_json) as RichBlock[])
      : [];
    return {
      id: r.id,
      thread_id: r.thread_id,
      role: r.role,
      text: r.text,
      images: r.images_json ? (JSON.parse(r.images_json) as ImageAttachment[]) : [],
      tool_events: r.tool_events_json ? (JSON.parse(r.tool_events_json) as ToolEventRecord[]) : [],
      ...(parsedArtifacts.length ? { artifacts: parsedArtifacts } : {}),
      ...(parsedRichBlocks.length ? { rich_blocks: parsedRichBlocks } : {}),
      browser_url: r.browser_url,
      takeover_requested: Boolean(r.takeover_requested),
      ...(r.client_message_id ? { client_message_id: r.client_message_id } : {}),
      ...(r.delivery_status ? { delivery_status: r.delivery_status as MessageDeliveryStatus } : {}),
      created_at: r.created_at,
    };
  }

  findMessageByClientId(threadId: string, clientMessageId: string): ChatMessage | null {
    const cleanId = (clientMessageId || "").trim();
    if (!cleanId) return null;
    const tid = (threadId || "main").trim() || "main";
    const row = this.db
      .prepare(
        `SELECT id, thread_id, role, text, images_json, tool_events_json, artifacts_json, rich_blocks_json, browser_url, takeover_requested, client_message_id, delivery_status, created_at
         FROM messages WHERE thread_id = ? AND client_message_id = ? LIMIT 1`
      )
      .get(tid, cleanId) as Parameters<HubDatabase["mapMessageRow"]>[0] | undefined;
    return row ? this.mapMessageRow(row) : null;
  }

  getMessageById(id: number): ChatMessage | null {
    const row = this.db
      .prepare(
        `SELECT id, thread_id, role, text, images_json, tool_events_json, artifacts_json, rich_blocks_json, browser_url, takeover_requested, client_message_id, delivery_status, created_at
         FROM messages WHERE id = ? LIMIT 1`
      )
      .get(id) as Parameters<HubDatabase["mapMessageRow"]>[0] | undefined;
    return row ? this.mapMessageRow(row) : null;
  }

  updateMessageDeliveryStatus(id: number, status: MessageDeliveryStatus | null): void {
    this.db.prepare("UPDATE messages SET delivery_status = ? WHERE id = ?").run(status, id);
  }

  enqueueMessage(input: {
    id?: string;
    threadId?: string;
    messageId: number;
    clientMessageId?: string | null;
    text: string;
    images?: ImageAttachment[];
    status?: "queued" | "held_approval";
  }): QueuedMessageRecord {
    const id = input.id || crypto.randomUUID();
    const threadId = (input.threadId || "main").trim() || "main";
    const status = input.status || "queued";
    const images = input.images ?? [];
    const now = Date.now();
    this.db
      .prepare(
        `INSERT INTO queued_messages (id, thread_id, message_id, client_message_id, text, images_json, status, created_at)
         VALUES (?, ?, ?, ?, ?, ?, ?, ?)`
      )
      .run(
        id,
        threadId,
        input.messageId,
        input.clientMessageId ?? null,
        input.text,
        images.length ? JSON.stringify(images) : null,
        status,
        now
      );
    return {
      id,
      threadId,
      messageId: input.messageId,
      clientMessageId: input.clientMessageId ?? null,
      text: input.text,
      images,
      status,
      createdAt: now,
    };
  }

  private mapQueuedRow(r: {
    id: string;
    thread_id: string;
    message_id: number;
    client_message_id: string | null;
    text: string;
    images_json: string | null;
    status: string;
    created_at: number;
  }): QueuedMessageRecord {
    return {
      id: r.id,
      threadId: r.thread_id,
      messageId: r.message_id,
      clientMessageId: r.client_message_id,
      text: r.text,
      images: r.images_json ? (JSON.parse(r.images_json) as ImageAttachment[]) : [],
      status: r.status as QueuedMessageRecord["status"],
      createdAt: r.created_at,
    };
  }

  listQueuedMessages(threadId = "main"): QueuedMessageRecord[] {
    const tid = (threadId || "main").trim() || "main";
    const rows = this.db
      .prepare(
        `SELECT id, thread_id, message_id, client_message_id, text, images_json, status, created_at
         FROM queued_messages
         WHERE thread_id = ? AND status IN ('queued', 'held_approval')
         ORDER BY created_at ASC, rowid ASC`
      )
      .all(tid) as Parameters<HubDatabase["mapQueuedRow"]>[0][];
    return rows.map((r) => this.mapQueuedRow(r));
  }

  getQueuedMessage(id: string): QueuedMessageRecord | null {
    const row = this.db
      .prepare(
        `SELECT id, thread_id, message_id, client_message_id, text, images_json, status, created_at
         FROM queued_messages WHERE id = ? LIMIT 1`
      )
      .get(id) as Parameters<HubDatabase["mapQueuedRow"]>[0] | undefined;
    return row ? this.mapQueuedRow(row) : null;
  }

  updateQueuedMessageStatus(id: string, status: QueuedMessageRecord["status"]): void {
    this.db.prepare("UPDATE queued_messages SET status = ? WHERE id = ?").run(status, id);
  }

  markQueuedMessagesDispatched(ids: string[]): void {
    const stmt = this.db.prepare("UPDATE queued_messages SET status = 'dispatched' WHERE id = ?");
    for (const id of ids) {
      stmt.run(id);
    }
  }

  cancelQueuedMessage(id: string): QueuedMessageRecord | null {
    const existing = this.getQueuedMessage(id);
    if (!existing || (existing.status !== "queued" && existing.status !== "held_approval")) {
      return null;
    }
    this.db.prepare("UPDATE queued_messages SET status = 'cancelled' WHERE id = ?").run(id);
    this.updateMessageDeliveryStatus(existing.messageId, "cancelled");
    return { ...existing, status: "cancelled" };
  }

  clearQueuedMessages(threadId = "main"): number {
    const tid = (threadId || "main").trim() || "main";
    const pending = this.listQueuedMessages(tid);
    for (const item of pending) {
      this.updateMessageDeliveryStatus(item.messageId, "cancelled");
    }
    this.db
      .prepare("UPDATE queued_messages SET status = 'cancelled' WHERE thread_id = ? AND status IN ('queued', 'held_approval')")
      .run(tid);
    return pending.length;
  }

  listMessagesPage(
    threadId = "main",
    opts?: { limit?: number; beforeId?: number }
  ): { messages: ChatMessage[]; hasMore: boolean; nextBeforeId: number | null } {
    const safeLimit = Math.max(1, Math.min(Math.floor(opts?.limit ?? 50), 200));
    const beforeId =
      typeof opts?.beforeId === "number" && Number.isFinite(opts.beforeId) && opts.beforeId > 0
        ? Math.floor(opts.beforeId)
        : null;
    const queryLimit = safeLimit + 1;

    type MessageRow = Parameters<HubDatabase["mapMessageRow"]>[0];

    const rows = (
      beforeId !== null
        ? this.db
            .prepare(
              `SELECT id, thread_id, role, text, images_json, tool_events_json, artifacts_json, rich_blocks_json, browser_url, takeover_requested, client_message_id, delivery_status, created_at
               FROM messages WHERE thread_id = ? AND id < ? ORDER BY id DESC LIMIT ?`
            )
            .all(threadId, beforeId, queryLimit)
        : this.db
            .prepare(
              `SELECT id, thread_id, role, text, images_json, tool_events_json, artifacts_json, rich_blocks_json, browser_url, takeover_requested, client_message_id, delivery_status, created_at
               FROM messages WHERE thread_id = ? ORDER BY id DESC LIMIT ?`
            )
            .all(threadId, queryLimit)
    ) as MessageRow[];

    const hasMore = rows.length > safeLimit;
    const sliced = hasMore ? rows.slice(0, safeLimit) : rows;
    const messages = sliced.reverse().map((r) => this.mapMessageRow(r));

    return {
      messages,
      hasMore,
      nextBeforeId: hasMore && messages.length > 0 ? messages[0].id : null,
    };
  }

  listMessages(threadId = "main", limit = 200): ChatMessage[] {
    return this.listMessagesPage(threadId, { limit }).messages;
  }

  addRichBlock(threadId: string, block: RichBlock): RichBlock {
    const tid = (threadId || "main").trim() || "main";
    const now = block.createdAt ?? Date.now();
    const withTs: RichBlock = { ...block, createdAt: now };
    this.db
      .prepare(
        `INSERT INTO rich_blocks (id, thread_id, kind, payload_json, created_at)
         VALUES (?, ?, ?, ?, ?)`
      )
      .run(withTs.id, tid, withTs.kind, JSON.stringify(withTs), now);

    // Keep staging table bounded (permanent copy lives in messages.rich_blocks_json)
    this.db
      .prepare(
        `DELETE FROM rich_blocks
         WHERE id NOT IN (SELECT id FROM rich_blocks ORDER BY created_at DESC LIMIT 500)`
      )
      .run();
    return withTs;
  }

  listRichBlocksCreatedSince(threadId: string, sinceMs: number): RichBlock[] {
    const tid = (threadId || "main").trim() || "main";
    const rows = this.db
      .prepare(
        `SELECT payload_json FROM rich_blocks
         WHERE thread_id = ? AND created_at >= ?
         ORDER BY created_at ASC`
      )
      .all(tid, Math.round(sinceMs)) as Array<{ payload_json: string }>;
    const out: RichBlock[] = [];
    for (const r of rows) {
      try {
        out.push(JSON.parse(r.payload_json) as RichBlock);
      } catch {
        // ignore malformed payload
      }
    }
    return out;
  }

  clearThread(threadId = "main"): void {
    this.deleteThreadMessagesFts(threadId);
    this.db.prepare("DELETE FROM queued_messages WHERE thread_id = ?").run(threadId);
    this.db.prepare("DELETE FROM messages WHERE thread_id = ?").run(threadId);
    this.db.prepare("DELETE FROM sessions WHERE id = ?").run(threadId);
    this.db.prepare("UPDATE threads SET updated_at = ? WHERE id = ?").run(Date.now(), threadId);
  }

  // ---- Multi-Thread & Autonomous Goals ----

  private mapThreadRow(row: {
    id: string;
    title: string;
    kind: string;
    status: string;
    goal_summary: string;
    pinned: number;
    message_count: number;
    last_message_preview: string | null;
    created_at: number;
    updated_at: number;
  }): ThreadRecord {
    const kind: ThreadKind = row.kind === "goal" ? "goal" : "chat";
    const status: ThreadStatus =
      row.status === "paused" || row.status === "completed" || row.status === "archived"
        ? row.status
        : "active";
    return {
      id: row.id,
      title: row.title,
      kind,
      status,
      goalSummary: row.goal_summary || "",
      pinned: row.pinned === 1,
      messageCount: Number(row.message_count || 0),
      lastMessagePreview: (row.last_message_preview || "").replace(/\s+/g, " ").trim().slice(0, 140),
      createdAt: row.created_at,
      updatedAt: row.updated_at,
    };
  }

  listThreads(): ThreadRecord[] {
    const rows = this.db
      .prepare(
        `SELECT
           t.id,
           t.title,
           t.kind,
           t.status,
           t.goal_summary,
           t.pinned,
           t.created_at,
           t.updated_at,
           (SELECT COUNT(*) FROM messages m WHERE m.thread_id = t.id) AS message_count,
           (SELECT m.text FROM messages m WHERE m.thread_id = t.id ORDER BY m.id DESC LIMIT 1) AS last_message_preview
         FROM threads t
         ORDER BY CASE WHEN t.id = 'main' THEN 0 ELSE 1 END, t.pinned DESC, t.updated_at DESC`
      )
      .all() as Array<{
      id: string;
      title: string;
      kind: string;
      status: string;
      goal_summary: string;
      pinned: number;
      message_count: number;
      last_message_preview: string | null;
      created_at: number;
      updated_at: number;
    }>;
    return rows.map((r) => this.mapThreadRow(r));
  }

  getThread(id: string): ThreadRecord | null {
    const row = this.db
      .prepare(
        `SELECT
           t.id,
           t.title,
           t.kind,
           t.status,
           t.goal_summary,
           t.pinned,
           t.created_at,
           t.updated_at,
           (SELECT COUNT(*) FROM messages m WHERE m.thread_id = t.id) AS message_count,
           (SELECT m.text FROM messages m WHERE m.thread_id = t.id ORDER BY m.id DESC LIMIT 1) AS last_message_preview
         FROM threads t
         WHERE t.id = ?`
      )
      .get(id) as
      | {
          id: string;
          title: string;
          kind: string;
          status: string;
          goal_summary: string;
          pinned: number;
          message_count: number;
          last_message_preview: string | null;
          created_at: number;
          updated_at: number;
        }
      | undefined;
    return row ? this.mapThreadRow(row) : null;
  }

  createThread(input: {
    title: string;
    kind?: ThreadKind;
    goalSummary?: string;
    pinned?: boolean;
  }): ThreadRecord {
    const title = input.title.trim().slice(0, 120);
    if (!title) {
      throw new Error("Titre du fil requis.");
    }
    const kind: ThreadKind = input.kind === "goal" ? "goal" : "chat";
    const goalSummary = (input.goalSummary || "").trim().slice(0, 600);
    const pinned = input.pinned ? 1 : 0;
    const now = Date.now();
    const id = `thr_${crypto.randomBytes(6).toString("hex")}`;

    this.db
      .prepare(
        `INSERT INTO threads (id, title, kind, status, goal_summary, pinned, created_at, updated_at)
         VALUES (?, ?, ?, 'active', ?, ?, ?, ?)`
      )
      .run(id, title, kind, goalSummary, pinned, now, now);

    return this.getThread(id)!;
  }

  ensureChannelThread(id: string, title: string): ThreadRecord {
    const cleanId = id.trim().slice(0, 64) || "main";
    const cleanTitle = title.trim().slice(0, 120) || "Canal externe";
    const now = Date.now();
    this.db
      .prepare(
        `INSERT OR IGNORE INTO threads (id, title, kind, status, goal_summary, pinned, created_at, updated_at)
         VALUES (?, ?, 'chat', 'active', '', 0, ?, ?)`
      )
      .run(cleanId, cleanTitle, now, now);
    return this.getThread(cleanId)!;
  }

  updateThread(
    id: string,
    patch: Partial<{ title: string; status: ThreadStatus; goalSummary: string; pinned: boolean }>
  ): ThreadRecord | null {
    const existing = this.getThread(id);
    if (!existing) return null;
    const nextTitle =
      typeof patch.title === "string" && patch.title.trim()
        ? patch.title.trim().slice(0, 120)
        : existing.title;
    const nextStatus: ThreadStatus =
      patch.status === "active" ||
      patch.status === "paused" ||
      patch.status === "completed" ||
      patch.status === "archived"
        ? patch.status
        : existing.status;
    const nextGoalSummary =
      typeof patch.goalSummary === "string"
        ? patch.goalSummary.trim().slice(0, 600)
        : existing.goalSummary;
    const nextPinned = typeof patch.pinned === "boolean" ? patch.pinned : existing.pinned;
    const now = Date.now();

    this.db
      .prepare(
        `UPDATE threads
         SET title = ?, status = ?, goal_summary = ?, pinned = ?, updated_at = ?
         WHERE id = ?`
      )
      .run(nextTitle, nextStatus, nextGoalSummary, nextPinned ? 1 : 0, now, id);

    return this.getThread(id)!;
  }

  deleteThread(id: string): { deleted: boolean; resetMain: boolean } {
    if (id === "main") {
      this.clearThread("main");
      return { deleted: false, resetMain: true };
    }
    this.deleteThreadMessagesFts(id);
    this.db.prepare("DELETE FROM queued_messages WHERE thread_id = ?").run(id);
    this.db.prepare("DELETE FROM messages WHERE thread_id = ?").run(id);
    this.db.prepare("DELETE FROM sessions WHERE id = ?").run(id);
    const res = this.db.prepare("DELETE FROM threads WHERE id = ?").run(id);
    return { deleted: Number(res.changes) > 0, resetMain: false };
  }

  // ---- Artifacts & Deliverables ----

  private mapArtifactRow(r: {
    id: string;
    thread_id: string;
    title: string;
    filename: string;
    mime_type: string;
    size_bytes: number;
    created_at: number;
  }): ArtifactRecord {
    return {
      id: r.id,
      threadId: r.thread_id,
      title: r.title,
      filename: r.filename,
      mimeType: r.mime_type,
      sizeBytes: Number(r.size_bytes),
      downloadUrl: `/api/artifacts/${r.id}/download`,
      createdAt: r.created_at,
    };
  }

  addArtifact(input: {
    id: string;
    threadId?: string;
    title: string;
    filename: string;
    mimeType: string;
    sizeBytes: number;
    relPath: string;
  }): ArtifactRecord {
    const threadId = (input.threadId || "main").trim() || "main";
    const now = Date.now();
    this.db
      .prepare(
        `INSERT INTO artifacts (id, thread_id, title, filename, mime_type, size_bytes, rel_path, created_at)
         VALUES (?, ?, ?, ?, ?, ?, ?, ?)`
      )
      .run(
        input.id,
        threadId,
        input.title.trim().slice(0, 140),
        input.filename,
        input.mimeType,
        input.sizeBytes,
        input.relPath,
        now
      );
    return {
      id: input.id,
      threadId,
      title: input.title.trim().slice(0, 140),
      filename: input.filename,
      mimeType: input.mimeType,
      sizeBytes: input.sizeBytes,
      downloadUrl: `/api/artifacts/${input.id}/download`,
      createdAt: now,
    };
  }

  listArtifacts(threadId?: string, limit = 100): ArtifactRecord[] {
    const cap = Math.max(1, Math.min(limit, 300));
    const rows = threadId
      ? (this.db
          .prepare(
            `SELECT id, thread_id, title, filename, mime_type, size_bytes, created_at
             FROM artifacts WHERE thread_id = ? ORDER BY created_at DESC LIMIT ?`
          )
          .all(threadId, cap) as Array<{
          id: string;
          thread_id: string;
          title: string;
          filename: string;
          mime_type: string;
          size_bytes: number;
          created_at: number;
        }>)
      : (this.db
          .prepare(
            `SELECT id, thread_id, title, filename, mime_type, size_bytes, created_at
             FROM artifacts ORDER BY created_at DESC LIMIT ?`
          )
          .all(cap) as Array<{
          id: string;
          thread_id: string;
          title: string;
          filename: string;
          mime_type: string;
          size_bytes: number;
          created_at: number;
        }>);
    return rows.map((r) => this.mapArtifactRow(r));
  }

  listArtifactsCreatedSince(threadId: string, sinceMs: number): ArtifactRecord[] {
    const rows = this.db
      .prepare(
        `SELECT id, thread_id, title, filename, mime_type, size_bytes, created_at
         FROM artifacts WHERE thread_id = ? AND created_at >= ? ORDER BY created_at ASC`
      )
      .all(threadId, sinceMs) as Array<{
      id: string;
      thread_id: string;
      title: string;
      filename: string;
      mime_type: string;
      size_bytes: number;
      created_at: number;
    }>;
    return rows.map((r) => this.mapArtifactRow(r));
  }

  getArtifactInternal(id: string): StoredArtifactRow | null {
    const r = this.db
      .prepare(
        `SELECT id, thread_id, title, filename, mime_type, size_bytes, rel_path, created_at
         FROM artifacts WHERE id = ?`
      )
      .get(id) as
      | {
          id: string;
          thread_id: string;
          title: string;
          filename: string;
          mime_type: string;
          size_bytes: number;
          rel_path: string;
          created_at: number;
        }
      | undefined;
    if (!r) return null;
    return {
      id: r.id,
      threadId: r.thread_id,
      title: r.title,
      filename: r.filename,
      mimeType: r.mime_type,
      sizeBytes: Number(r.size_bytes),
      relPath: r.rel_path,
      createdAt: r.created_at,
    };
  }

  deleteArtifact(id: string): boolean {
    const res = this.db.prepare("DELETE FROM artifacts WHERE id = ?").run(id);
    return Number(res.changes) > 0;
  }

  // ---- Routines, Proactive Watchers & One-Shot Reminders ----

  private mapRoutineRow(r: {
    id: string;
    name: string;
    cron: string;
    prompt: string;
    enabled: number;
    last_run_at: number | null;
    last_status: string | null;
    created_at: number;
    kind: string | null;
    run_at: number | null;
    notify_only_if_relevant: number | null;
    state_json: string | null;
    thread_id: string | null;
  }): RoutineRecord {
    const kind: RoutineKind =
      r.kind === "once" || r.kind === "watcher" ? r.kind : "recurring";
    return {
      id: r.id,
      name: r.name,
      cron: r.cron,
      prompt: r.prompt,
      enabled: Boolean(r.enabled),
      last_run_at: r.last_run_at,
      last_status: r.last_status,
      created_at: r.created_at,
      kind,
      run_at: r.run_at ?? null,
      notify_only_if_relevant: Boolean(r.notify_only_if_relevant),
      state_json: r.state_json || "{}",
      thread_id: r.thread_id || "main",
    };
  }

  listRoutines(): RoutineRecord[] {
    const rows = this.db
      .prepare(
        `SELECT id, name, cron, prompt, enabled, last_run_at, last_status, created_at,
                kind, run_at, notify_only_if_relevant, state_json, thread_id
         FROM routines ORDER BY created_at DESC`
      )
      .all() as Array<{
      id: string;
      name: string;
      cron: string;
      prompt: string;
      enabled: number;
      last_run_at: number | null;
      last_status: string | null;
      created_at: number;
      kind: string | null;
      run_at: number | null;
      notify_only_if_relevant: number | null;
      state_json: string | null;
      thread_id: string | null;
    }>;
    return rows.map((r) => this.mapRoutineRow(r));
  }

  getRoutine(id: string): RoutineRecord | null {
    const r = this.db
      .prepare(
        `SELECT id, name, cron, prompt, enabled, last_run_at, last_status, created_at,
                kind, run_at, notify_only_if_relevant, state_json, thread_id
         FROM routines WHERE id = ?`
      )
      .get(id) as
      | {
          id: string;
          name: string;
          cron: string;
          prompt: string;
          enabled: number;
          last_run_at: number | null;
          last_status: string | null;
          created_at: number;
          kind: string | null;
          run_at: number | null;
          notify_only_if_relevant: number | null;
          state_json: string | null;
          thread_id: string | null;
        }
      | undefined;
    return r ? this.mapRoutineRow(r) : null;
  }

  createRoutine(input: {
    id: string;
    name: string;
    cron: string;
    prompt: string;
    enabled?: boolean;
    kind?: RoutineKind;
    run_at?: number | null;
    notify_only_if_relevant?: boolean;
    state_json?: string;
    thread_id?: string;
  }): RoutineRecord {
    const now = Date.now();
    const enabled = input.enabled ?? true;
    const kind: RoutineKind =
      input.kind === "once" || input.kind === "watcher" ? input.kind : "recurring";
    const runAt = typeof input.run_at === "number" && Number.isFinite(input.run_at) ? input.run_at : null;
    const notifyOnly =
      typeof input.notify_only_if_relevant === "boolean"
        ? input.notify_only_if_relevant
        : kind === "watcher";
    const stateJson = input.state_json || "{}";
    const threadId = (input.thread_id || "main").trim() || "main";

    this.db
      .prepare(
        `INSERT INTO routines (id, name, cron, prompt, enabled, created_at, kind, run_at, notify_only_if_relevant, state_json, thread_id)
         VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)`
      )
      .run(
        input.id,
        input.name,
        input.cron,
        input.prompt,
        enabled ? 1 : 0,
        now,
        kind,
        runAt,
        notifyOnly ? 1 : 0,
        stateJson,
        threadId
      );
    return {
      id: input.id,
      name: input.name,
      cron: input.cron,
      prompt: input.prompt,
      enabled,
      last_run_at: null,
      last_status: null,
      created_at: now,
      kind,
      run_at: runAt,
      notify_only_if_relevant: notifyOnly,
      state_json: stateJson,
      thread_id: threadId,
    };
  }

  updateRoutine(
    id: string,
    patch: Partial<{
      name: string;
      cron: string;
      prompt: string;
      enabled: boolean;
      last_run_at: number;
      last_status: string;
      kind: RoutineKind;
      run_at: number | null;
      notify_only_if_relevant: boolean;
      state_json: string;
      thread_id: string;
    }>
  ): RoutineRecord | null {
    const existing = this.getRoutine(id);
    if (!existing) return null;
    const nextKind: RoutineKind =
      patch.kind === "once" || patch.kind === "watcher" || patch.kind === "recurring"
        ? patch.kind
        : existing.kind;
    const next = {
      name: patch.name ?? existing.name,
      cron: patch.cron ?? existing.cron,
      prompt: patch.prompt ?? existing.prompt,
      enabled: patch.enabled ?? existing.enabled,
      last_run_at: patch.last_run_at ?? existing.last_run_at,
      last_status: patch.last_status ?? existing.last_status,
      kind: nextKind,
      run_at: patch.run_at !== undefined ? patch.run_at : existing.run_at,
      notify_only_if_relevant:
        typeof patch.notify_only_if_relevant === "boolean"
          ? patch.notify_only_if_relevant
          : existing.notify_only_if_relevant,
      state_json: patch.state_json ?? existing.state_json,
      thread_id:
        typeof patch.thread_id === "string" && patch.thread_id.trim()
          ? patch.thread_id.trim()
          : existing.thread_id,
    };
    this.db
      .prepare(
        `UPDATE routines
         SET name = ?, cron = ?, prompt = ?, enabled = ?, last_run_at = ?, last_status = ?,
             kind = ?, run_at = ?, notify_only_if_relevant = ?, state_json = ?, thread_id = ?
         WHERE id = ?`
      )
      .run(
        next.name,
        next.cron,
        next.prompt,
        next.enabled ? 1 : 0,
        next.last_run_at,
        next.last_status,
        next.kind,
        next.run_at,
        next.notify_only_if_relevant ? 1 : 0,
        next.state_json,
        next.thread_id,
        id
      );
    return { ...existing, ...next };
  }

  getRoutineState(routineId: string): Record<string, unknown> {
    const routine = this.getRoutine(routineId);
    if (!routine) return {};
    try {
      const parsed = JSON.parse(routine.state_json || "{}");
      return parsed && typeof parsed === "object" && !Array.isArray(parsed)
        ? (parsed as Record<string, unknown>)
        : {};
    } catch {
      return {};
    }
  }

  setRoutineState(routineId: string, state: Record<string, unknown>): boolean {
    const existing = this.getRoutine(routineId);
    if (!existing) return false;
    const serialized = JSON.stringify(state ?? {});
    if (serialized.length > 64 * 1024) {
      throw new Error("État de veille trop volumineux (limite : 64 Ko).");
    }
    this.db.prepare("UPDATE routines SET state_json = ? WHERE id = ?").run(serialized, routineId);
    return true;
  }

  deleteRoutine(id: string): boolean {
    this.db.prepare("DELETE FROM routine_runs WHERE routine_id = ?").run(id);
    const res = this.db.prepare("DELETE FROM routines WHERE id = ?").run(id);
    return Number(res.changes) > 0;
  }

  addRoutineRun(input: {
    routineId: string;
    status: "ok" | "silent" | "error";
    suppressed?: boolean;
    summary?: string;
    durationMs?: number;
  }): RoutineRunRecord {
    const now = Date.now();
    const suppressed = Boolean(input.suppressed || input.status === "silent");
    const summary = (input.summary || "").trim().slice(0, 320);
    const durationMs =
      typeof input.durationMs === "number" && Number.isFinite(input.durationMs)
        ? Math.max(0, Math.round(input.durationMs))
        : 0;
    const info = this.db
      .prepare(
        `INSERT INTO routine_runs (routine_id, status, suppressed, summary, duration_ms, created_at)
         VALUES (?, ?, ?, ?, ?, ?)`
      )
      .run(input.routineId, input.status, suppressed ? 1 : 0, summary, durationMs, now);

    // Keep last 50 runs per routine
    this.db
      .prepare(
        `DELETE FROM routine_runs
         WHERE routine_id = ?
           AND id NOT IN (
             SELECT id FROM routine_runs WHERE routine_id = ? ORDER BY id DESC LIMIT 50
           )`
      )
      .run(input.routineId, input.routineId);

    return {
      id: Number(info.lastInsertRowid),
      routineId: input.routineId,
      status: input.status,
      suppressed,
      summary,
      durationMs,
      createdAt: now,
    };
  }

  listRoutineRuns(
    routineId: string,
    limit = 20
  ): { runs: RoutineRunRecord[]; stats: { total: number; alerts: number; silent: number } } {
    const cap = Math.max(1, Math.min(limit, 50));
    const rows = this.db
      .prepare(
        `SELECT id, routine_id, status, suppressed, summary, duration_ms, created_at
         FROM routine_runs
         WHERE routine_id = ?
         ORDER BY id DESC
         LIMIT ?`
      )
      .all(routineId, cap) as Array<{
      id: number;
      routine_id: string;
      status: string;
      suppressed: number;
      summary: string;
      duration_ms: number;
      created_at: number;
    }>;

    const agg = this.db
      .prepare(
        `SELECT
           COUNT(*) AS total,
           COALESCE(SUM(CASE WHEN status = 'ok' AND suppressed = 0 THEN 1 ELSE 0 END), 0) AS alerts,
           COALESCE(SUM(CASE WHEN suppressed = 1 OR status = 'silent' THEN 1 ELSE 0 END), 0) AS silent
         FROM routine_runs
         WHERE routine_id = ?`
      )
      .get(routineId) as { total: number; alerts: number; silent: number } | undefined;

    return {
      runs: rows.map((r) => ({
        id: r.id,
        routineId: r.routine_id,
        status: (r.status === "silent" || r.status === "error" ? r.status : "ok") as "ok" | "silent" | "error",
        suppressed: r.suppressed === 1,
        summary: r.summary,
        durationMs: Number(r.duration_ms || 0),
        createdAt: r.created_at,
      })),
      stats: {
        total: Number(agg?.total ?? 0),
        alerts: Number(agg?.alerts ?? 0),
        silent: Number(agg?.silent ?? 0),
      },
    };
  }

  // ---- Quiet Hours Preferences & Night Digest Queue ----

  getNotificationPrefs(): QuietHoursConfig {
    const defaults: QuietHoursConfig = {
      enabled: false,
      startHour: 22,
      startMinute: 30,
      endHour: 7,
      endMinute: 30,
      timezone: "Europe/Paris",
      allowSentinelUrgent: true,
    };
    const raw = this.getMeta("notification_prefs_v1");
    if (!raw) return defaults;
    try {
      const parsed = JSON.parse(raw) as Partial<QuietHoursConfig>;
      const tz =
        typeof parsed.timezone === "string" && isValidIanaTimezone(parsed.timezone)
          ? parsed.timezone.trim()
          : defaults.timezone;
      const clamp = (v: unknown, min: number, max: number, fb: number) =>
        typeof v === "number" && Number.isFinite(v) ? Math.max(min, Math.min(max, Math.trunc(v))) : fb;
      return {
        enabled: Boolean(parsed.enabled),
        startHour: clamp(parsed.startHour, 0, 23, defaults.startHour),
        startMinute: clamp(parsed.startMinute, 0, 59, defaults.startMinute),
        endHour: clamp(parsed.endHour, 0, 23, defaults.endHour),
        endMinute: clamp(parsed.endMinute, 0, 59, defaults.endMinute),
        timezone: tz,
        allowSentinelUrgent: parsed.allowSentinelUrgent !== false,
      };
    } catch {
      return defaults;
    }
  }

  updateNotificationPrefs(patch: Partial<QuietHoursConfig>): QuietHoursConfig {
    const prev = this.getNotificationPrefs();
    const clamp = (v: unknown, min: number, max: number, fb: number) =>
      typeof v === "number" && Number.isFinite(v) ? Math.max(min, Math.min(max, Math.trunc(v))) : fb;
    const nextTz =
      typeof patch.timezone === "string" && isValidIanaTimezone(patch.timezone)
        ? patch.timezone.trim()
        : prev.timezone;
    const next: QuietHoursConfig = {
      enabled: typeof patch.enabled === "boolean" ? patch.enabled : prev.enabled,
      startHour: patch.startHour !== undefined ? clamp(patch.startHour, 0, 23, prev.startHour) : prev.startHour,
      startMinute:
        patch.startMinute !== undefined ? clamp(patch.startMinute, 0, 59, prev.startMinute) : prev.startMinute,
      endHour: patch.endHour !== undefined ? clamp(patch.endHour, 0, 23, prev.endHour) : prev.endHour,
      endMinute: patch.endMinute !== undefined ? clamp(patch.endMinute, 0, 59, prev.endMinute) : prev.endMinute,
      timezone: nextTz,
      allowSentinelUrgent:
        typeof patch.allowSentinelUrgent === "boolean" ? patch.allowSentinelUrgent : prev.allowSentinelUrgent,
    };
    this.setMeta("notification_prefs_v1", JSON.stringify(next));
    return next;
  }

  enqueueNotificationDigest(item: {
    title: string;
    body: string;
    threadId?: string | null;
    routineId?: string | null;
  }): NotificationDigestItem {
    const now = Date.now();
    const title = (item.title || "Ruzu").trim().slice(0, 140);
    const body = (item.body || "").trim().slice(0, 500);
    const threadId = item.threadId?.trim() || null;
    const routineId = item.routineId?.trim() || null;
    const info = this.db
      .prepare(
        `INSERT INTO notification_digest_queue (title, body, thread_id, routine_id, created_at)
         VALUES (?, ?, ?, ?, ?)`
      )
      .run(title, body, threadId, routineId, now);
    return {
      id: Number(info.lastInsertRowid),
      title,
      body,
      threadId,
      routineId,
      createdAt: now,
    };
  }

  listNotificationDigest(): NotificationDigestItem[] {
    const rows = this.db
      .prepare(
        `SELECT id, title, body, thread_id, routine_id, created_at
         FROM notification_digest_queue
         ORDER BY created_at ASC, id ASC`
      )
      .all() as Array<{
      id: number;
      title: string;
      body: string;
      thread_id: string | null;
      routine_id: string | null;
      created_at: number;
    }>;
    return rows.map((r) => ({
      id: r.id,
      title: r.title,
      body: r.body,
      threadId: r.thread_id,
      routineId: r.routine_id,
      createdAt: r.created_at,
    }));
  }

  countNotificationDigest(): number {
    const row = this.db
      .prepare("SELECT COUNT(*) AS c FROM notification_digest_queue")
      .get() as { c: number } | undefined;
    return Number(row?.c ?? 0);
  }

  consumeNotificationDigest(): NotificationDigestItem[] {
    this.db.exec("BEGIN");
    try {
      const items = this.listNotificationDigest();
      if (items.length > 0) {
        this.db.prepare("DELETE FROM notification_digest_queue").run();
      }
      this.db.exec("COMMIT");
      return items;
    } catch (err) {
      this.db.exec("ROLLBACK");
      throw err;
    }
  }

  upsertPushToken(
    token: string,
    platform?: string,
    opts?: { deviceId?: string | null; pushE2eKey?: string | null }
  ): void {
    const normalizedExplicit =
      typeof platform === "string" && (platform.trim().toLowerCase() === "ios" || platform.trim().toLowerCase() === "android")
        ? platform.trim().toLowerCase()
        : null;
    const resolvedPlatform = normalizedExplicit ?? inferPushPlatform(token, null);
    this.db
      .prepare(
        `INSERT INTO push_tokens (token, platform, device_id, push_e2e_key, updated_at)
         VALUES (?, ?, ?, ?, ?)
         ON CONFLICT(token) DO UPDATE SET
           platform = CASE
             WHEN ? IS NOT NULL THEN excluded.platform
             ELSE COALESCE(NULLIF(TRIM(push_tokens.platform), ''), excluded.platform)
           END,
           device_id = COALESCE(excluded.device_id, push_tokens.device_id),
           push_e2e_key = COALESCE(excluded.push_e2e_key, push_tokens.push_e2e_key),
           updated_at = excluded.updated_at`
      )
      .run(
        token,
        resolvedPlatform,
        opts?.deviceId ?? null,
        opts?.pushE2eKey ?? null,
        Date.now(),
        normalizedExplicit
      );
  }

  deletePushToken(token: string): void {
    this.db.prepare("DELETE FROM push_tokens WHERE token = ?").run(token);
  }

  listPushTokenRecords(): PushTokenRecord[] {
    return this.db
      .prepare(
        "SELECT token, platform, device_id, push_e2e_key, updated_at FROM push_tokens ORDER BY updated_at DESC"
      )
      .all() as unknown as PushTokenRecord[];
  }

  listPushTokens(): string[] {
    const rows = this.db.prepare("SELECT token FROM push_tokens").all() as Array<{ token: string }>;
    return rows.map((r) => r.token);
  }

  upsertWebPushSubscription(input: {
    endpoint: string;
    p256dh: string;
    auth: string;
  }): WebPushSubscriptionRecord {
    const now = Date.now();
    this.db
      .prepare(
        `INSERT INTO web_push_subscriptions (endpoint, p256dh, auth, created_at, updated_at)
         VALUES (?, ?, ?, ?, ?)
         ON CONFLICT(endpoint) DO UPDATE SET
           p256dh = excluded.p256dh,
           auth = excluded.auth,
           updated_at = excluded.updated_at`
      )
      .run(input.endpoint, input.p256dh, input.auth, now, now);
    const row = this.db
      .prepare(
        "SELECT endpoint, p256dh, auth, created_at, updated_at FROM web_push_subscriptions WHERE endpoint = ?"
      )
      .get(input.endpoint) as {
      endpoint: string;
      p256dh: string;
      auth: string;
      created_at: number;
      updated_at: number;
    };
    return {
      endpoint: row.endpoint,
      p256dh: row.p256dh,
      auth: row.auth,
      createdAt: row.created_at,
      updatedAt: row.updated_at,
    };
  }

  deleteWebPushSubscription(endpoint: string): boolean {
    const res = this.db.prepare("DELETE FROM web_push_subscriptions WHERE endpoint = ?").run(endpoint);
    return Number(res.changes) > 0;
  }

  listWebPushSubscriptions(): WebPushSubscriptionRecord[] {
    const rows = this.db
      .prepare(
        "SELECT endpoint, p256dh, auth, created_at, updated_at FROM web_push_subscriptions ORDER BY updated_at DESC"
      )
      .all() as Array<{
      endpoint: string;
      p256dh: string;
      auth: string;
      created_at: number;
      updated_at: number;
    }>;
    return rows.map((r) => ({
      endpoint: r.endpoint,
      p256dh: r.p256dh,
      auth: r.auth,
      createdAt: r.created_at,
      updatedAt: r.updated_at,
    }));
  }

  listVaultSites(): VaultSiteRecord[] {
    const rows = this.db
      .prepare(
        `SELECT id, label, domain, username_hint, source, has_totp, created_at, updated_at
         FROM vault_sites ORDER BY domain ASC, label ASC`
      )
      .all() as Array<{
      id: string;
      label: string;
      domain: string;
      username_hint: string;
      source: string;
      has_totp: number;
      created_at: number;
      updated_at: number;
    }>;
    return rows.map((r) => ({ ...r, has_totp: Boolean(r.has_totp) }));
  }

  upsertVaultSite(input: {
    id: string;
    label: string;
    domain: string;
    username_hint: string;
    source: string;
    has_totp?: boolean;
  }): VaultSiteRecord {
    const now = Date.now();
    const hasTotp = input.has_totp ? 1 : 0;
    this.db
      .prepare(
        `INSERT INTO vault_sites (id, label, domain, username_hint, source, has_totp, created_at, updated_at)
         VALUES (?, ?, ?, ?, ?, ?, ?, ?)
         ON CONFLICT(id) DO UPDATE SET
           label = excluded.label,
           domain = excluded.domain,
           username_hint = excluded.username_hint,
           source = excluded.source,
           has_totp = excluded.has_totp,
           updated_at = excluded.updated_at`
      )
      .run(input.id, input.label, input.domain, input.username_hint, input.source, hasTotp, now, now);

    return {
      id: input.id,
      label: input.label,
      domain: input.domain,
      username_hint: input.username_hint,
      source: input.source,
      has_totp: Boolean(hasTotp),
      created_at: now,
      updated_at: now,
    };
  }

  syncVaultSites(
    sites: Array<{
      id: string;
      label: string;
      domain: string;
      username_hint: string;
      source: string;
      has_totp?: boolean;
    }>
  ): VaultSiteRecord[] {
    this.db.exec("BEGIN");
    try {
      this.db.prepare("DELETE FROM vault_sites").run();
      for (const site of sites) {
        this.upsertVaultSite(site);
      }
      this.db.exec("COMMIT");
    } catch (err) {
      this.db.exec("ROLLBACK");
      throw err;
    }
    return this.listVaultSites();
  }

  deleteVaultSite(id: string): boolean {
    const res = this.db.prepare("DELETE FROM vault_sites WHERE id = ?").run(id);
    return Number(res.changes) > 0;
  }

  getGpmConfig(): GpmExtensionConfig {
    const row = this.db
      .prepare("SELECT config_json, updated_at FROM extensions_config WHERE id = 'google_password_manager'")
      .get() as { config_json: string; updated_at: number } | undefined;
    if (!row) {
      return {
        enabled: false,
        googleConnected: false,
        passwordsSyncEnabled: false,
        accountHint: null,
        autoApproveLogins: false,
        allowAccountCreation: true,
        updatedAt: 0,
      };
    }
    try {
      const parsed = JSON.parse(row.config_json) as Partial<GpmExtensionConfig>;
      return {
        enabled: Boolean(parsed.enabled),
        googleConnected: Boolean(parsed.googleConnected),
        passwordsSyncEnabled: Boolean(parsed.passwordsSyncEnabled),
        accountHint: typeof parsed.accountHint === "string" && parsed.accountHint.trim()
          ? parsed.accountHint.trim()
          : null,
        autoApproveLogins: Boolean(parsed.autoApproveLogins),
        allowAccountCreation: parsed.allowAccountCreation !== false,
        updatedAt: row.updated_at,
      };
    } catch {
      return {
        enabled: false,
        googleConnected: false,
        passwordsSyncEnabled: false,
        accountHint: null,
        autoApproveLogins: false,
        allowAccountCreation: true,
        updatedAt: row.updated_at,
      };
    }
  }

  updateGpmConfig(patch: Partial<Omit<GpmExtensionConfig, "updatedAt">>): GpmExtensionConfig {
    const prev = this.getGpmConfig();
    const now = Date.now();
    const next: GpmExtensionConfig = {
      enabled: patch.enabled ?? prev.enabled,
      googleConnected: patch.googleConnected ?? prev.googleConnected,
      passwordsSyncEnabled: patch.passwordsSyncEnabled ?? prev.passwordsSyncEnabled,
      accountHint: patch.accountHint !== undefined ? patch.accountHint : prev.accountHint,
      autoApproveLogins: patch.autoApproveLogins ?? prev.autoApproveLogins,
      allowAccountCreation: patch.allowAccountCreation ?? prev.allowAccountCreation,
      updatedAt: now,
    };
    this.db
      .prepare(
        `INSERT INTO extensions_config (id, config_json, updated_at)
         VALUES ('google_password_manager', ?, ?)
         ON CONFLICT(id) DO UPDATE SET config_json = excluded.config_json, updated_at = excluded.updated_at`
      )
      .run(JSON.stringify(next), now);
    return next;
  }

  listConnectedSites(): ConnectedSiteRecord[] {
    const rows = this.db
      .prepare("SELECT domain, last_url, connected_at FROM connected_sites ORDER BY connected_at DESC")
      .all() as Array<{ domain: string; last_url: string; connected_at: number }>;
    return rows.map((r) => ({
      domain: r.domain,
      lastUrl: r.last_url,
      connectedAt: r.connected_at,
    }));
  }

  upsertConnectedSite(domain: string, lastUrl: string): ConnectedSiteRecord {
    const cleanDomain = domain.trim().toLowerCase();
    const now = Date.now();
    this.db
      .prepare(
        `INSERT INTO connected_sites (domain, last_url, connected_at)
         VALUES (?, ?, ?)
         ON CONFLICT(domain) DO UPDATE SET last_url = excluded.last_url, connected_at = excluded.connected_at`
      )
      .run(cleanDomain, lastUrl || `https://${cleanDomain}/`, now);
    return {
      domain: cleanDomain,
      lastUrl: lastUrl || `https://${cleanDomain}/`,
      connectedAt: now,
    };
  }

  deleteConnectedSite(domain: string): boolean {
    const cleanDomain = domain.trim().toLowerCase();
    const res = this.db.prepare("DELETE FROM connected_sites WHERE domain = ?").run(cleanDomain);
    return Number(res.changes) > 0;
  }

  private hashSecret(raw: string): string {
    return crypto.createHash("sha256").update(raw).digest("hex");
  }

  createPairingBootstrap(ttlMs = 5 * 60_000): { token: string; expiresAt: number } {
    const now = Date.now();
    // Clean up expired bootstrap tokens older than 1 hour
    this.db.prepare("DELETE FROM pairing_tokens WHERE expires_at < ?").run(now - 3_600_000);
    const token = crypto.randomBytes(24).toString("base64url");
    const tokenHash = this.hashSecret(token);
    const expiresAt = now + ttlMs;
    this.db
      .prepare(
        "INSERT INTO pairing_tokens (token_hash, expires_at, created_at, used_at) VALUES (?, ?, ?, NULL)"
      )
      .run(tokenHash, expiresAt, now);
    return { token, expiresAt };
  }

  consumePairingBootstrap(rawToken: string): boolean {
    const clean = rawToken.trim();
    if (!clean) return false;
    const tokenHash = this.hashSecret(clean);
    const now = Date.now();
    const res = this.db
      .prepare(
        `UPDATE pairing_tokens
         SET used_at = ?
         WHERE token_hash = ? AND used_at IS NULL AND expires_at >= ?`
      )
      .run(now, tokenHash, now);
    return Number(res.changes) === 1;
  }

  createPairedDevice(input: {
    name?: string;
    platform?: string | null;
    pubkey?: string | null;
  }): { device: PairedDeviceRecord; deviceToken: string; pushE2eKey: string } {
    const now = Date.now();
    const id = crypto.randomUUID();
    const name = (input.name || "Appareil mobile").trim().slice(0, 80) || "Appareil mobile";
    const platform =
      input.platform === "android" || input.platform === "ios" ? input.platform : null;
    const pubkey = input.pubkey ? input.pubkey.trim().slice(0, 512) : null;
    const deviceToken = `ruzu_dev_${crypto.randomBytes(32).toString("base64url")}`;
    const tokenHash = this.hashSecret(deviceToken);
    const pushE2eKey = crypto.randomBytes(32).toString("base64");

    this.db
      .prepare(
        `INSERT INTO paired_devices (id, name, platform, pubkey, token_hash, push_e2e_key, created_at, last_seen_at, revoked_at)
         VALUES (?, ?, ?, ?, ?, ?, ?, ?, NULL)`
      )
      .run(id, name, platform, pubkey, tokenHash, pushE2eKey, now, now);

    return {
      device: {
        id,
        name,
        platform,
        pubkey,
        createdAt: now,
        lastSeenAt: now,
        revokedAt: null,
      },
      deviceToken,
      pushE2eKey,
    };
  }

  verifyDeviceToken(rawToken: string): PairedDeviceRecord | null {
    const clean = rawToken.trim();
    if (!clean) return null;
    const tokenHash = this.hashSecret(clean);
    const row = this.db
      .prepare(
        `SELECT id, name, platform, pubkey, created_at, last_seen_at, revoked_at
         FROM paired_devices
         WHERE token_hash = ? AND revoked_at IS NULL`
      )
      .get(tokenHash) as
      | {
          id: string;
          name: string;
          platform: string | null;
          pubkey: string | null;
          created_at: number;
          last_seen_at: number;
          revoked_at: number | null;
        }
      | undefined;
    if (!row) return null;
    const now = Date.now();
    this.db.prepare("UPDATE paired_devices SET last_seen_at = ? WHERE id = ?").run(now, row.id);
    return {
      id: row.id,
      name: row.name,
      platform: row.platform,
      pubkey: row.pubkey,
      createdAt: row.created_at,
      lastSeenAt: now,
      revokedAt: row.revoked_at,
    };
  }

  listPairedDevices(): PairedDeviceRecord[] {
    const rows = this.db
      .prepare(
        `SELECT id, name, platform, pubkey, created_at, last_seen_at, revoked_at
         FROM paired_devices
         WHERE revoked_at IS NULL
         ORDER BY created_at DESC`
      )
      .all() as Array<{
      id: string;
      name: string;
      platform: string | null;
      pubkey: string | null;
      created_at: number;
      last_seen_at: number;
      revoked_at: number | null;
    }>;
    return rows.map((r) => ({
      id: r.id,
      name: r.name,
      platform: r.platform,
      pubkey: r.pubkey,
      createdAt: r.created_at,
      lastSeenAt: r.last_seen_at,
      revokedAt: r.revoked_at,
    }));
  }

  getPairedDevicePushKey(deviceId: string): string | null {
    const clean = deviceId.trim();
    if (!clean) return null;
    const row = this.db
      .prepare("SELECT push_e2e_key FROM paired_devices WHERE id = ? AND revoked_at IS NULL")
      .get(clean) as { push_e2e_key: string | null } | undefined;
    return row?.push_e2e_key ?? null;
  }

  revokePairedDevice(id: string): boolean {
    const res = this.db
      .prepare("UPDATE paired_devices SET revoked_at = ? WHERE id = ? AND revoked_at IS NULL")
      .run(Date.now(), id);
    if (Number(res.changes) > 0) {
      this.db.prepare("DELETE FROM push_tokens WHERE device_id = ?").run(id);
      return true;
    }
    return false;
  }

  // ---- Omnichannel External Bridges ----

  private mapExternalChannelRow(r: {
    id: string;
    kind: string;
    display_name: string;
    enabled: number;
    config_json: string;
    secrets_enc: string | null;
    forward_watchers: number;
    forward_sentinel: number;
    last_activity_at: number | null;
    last_error: string | null;
    created_at: number;
    updated_at: number;
  }): StoredExternalChannelRecord {
    return {
      id: r.id,
      kind: (r.kind === "telegram" ? "telegram" : "webhook") as ExternalChannelKind,
      displayName: r.display_name,
      enabled: r.enabled === 1,
      configJson: r.config_json,
      secretsEnc: r.secrets_enc,
      forwardWatchers: r.forward_watchers === 1,
      forwardSentinel: r.forward_sentinel === 1,
      lastActivityAt: r.last_activity_at,
      lastError: r.last_error,
      createdAt: r.created_at,
      updatedAt: r.updated_at,
    };
  }

  listExternalChannels(): StoredExternalChannelRecord[] {
    const rows = this.db
      .prepare(
        `SELECT id, kind, display_name, enabled, config_json, secrets_enc,
                forward_watchers, forward_sentinel, last_activity_at, last_error,
                created_at, updated_at
         FROM external_channels
         ORDER BY CASE WHEN kind = 'telegram' THEN 0 ELSE 1 END, created_at DESC`
      )
      .all() as Array<{
      id: string;
      kind: string;
      display_name: string;
      enabled: number;
      config_json: string;
      secrets_enc: string | null;
      forward_watchers: number;
      forward_sentinel: number;
      last_activity_at: number | null;
      last_error: string | null;
      created_at: number;
      updated_at: number;
    }>;
    return rows.map((r) => this.mapExternalChannelRow(r));
  }

  getExternalChannel(id: string): StoredExternalChannelRecord | null {
    const row = this.db
      .prepare(
        `SELECT id, kind, display_name, enabled, config_json, secrets_enc,
                forward_watchers, forward_sentinel, last_activity_at, last_error,
                created_at, updated_at
         FROM external_channels WHERE id = ?`
      )
      .get(id) as
      | {
          id: string;
          kind: string;
          display_name: string;
          enabled: number;
          config_json: string;
          secrets_enc: string | null;
          forward_watchers: number;
          forward_sentinel: number;
          last_activity_at: number | null;
          last_error: string | null;
          created_at: number;
          updated_at: number;
        }
      | undefined;
    return row ? this.mapExternalChannelRow(row) : null;
  }

  upsertExternalChannel(input: {
    id: string;
    kind: ExternalChannelKind;
    displayName: string;
    enabled?: boolean;
    configJson?: string;
    secretsEnc?: string | null;
    forwardWatchers?: boolean;
    forwardSentinel?: boolean;
    lastActivityAt?: number | null;
    lastError?: string | null;
  }): StoredExternalChannelRecord {
    const now = Date.now();
    this.db
      .prepare(
        `INSERT INTO external_channels
           (id, kind, display_name, enabled, config_json, secrets_enc,
            forward_watchers, forward_sentinel, last_activity_at, last_error, created_at, updated_at)
         VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
         ON CONFLICT(id) DO UPDATE SET
           kind = excluded.kind,
           display_name = excluded.display_name,
           enabled = excluded.enabled,
           config_json = excluded.config_json,
           secrets_enc = excluded.secrets_enc,
           forward_watchers = excluded.forward_watchers,
           forward_sentinel = excluded.forward_sentinel,
           last_activity_at = COALESCE(excluded.last_activity_at, external_channels.last_activity_at),
           last_error = excluded.last_error,
           updated_at = excluded.updated_at`
      )
      .run(
        input.id,
        input.kind,
        input.displayName.trim().slice(0, 80) || input.kind,
        input.enabled === false ? 0 : 1,
        input.configJson ?? "{}",
        input.secretsEnc ?? null,
        input.forwardWatchers === false ? 0 : 1,
        input.forwardSentinel === false ? 0 : 1,
        input.lastActivityAt ?? null,
        input.lastError ?? null,
        now,
        now
      );
    return this.getExternalChannel(input.id)!;
  }

  updateExternalChannel(
    id: string,
    patch: Partial<{
      displayName: string;
      enabled: boolean;
      configJson: string;
      secretsEnc: string | null;
      forwardWatchers: boolean;
      forwardSentinel: boolean;
      lastActivityAt: number | null;
      lastError: string | null;
    }>
  ): StoredExternalChannelRecord | null {
    const existing = this.getExternalChannel(id);
    if (!existing) return null;
    const now = Date.now();
    this.db
      .prepare(
        `UPDATE external_channels
         SET display_name = ?, enabled = ?, config_json = ?, secrets_enc = ?,
             forward_watchers = ?, forward_sentinel = ?, last_activity_at = ?, last_error = ?, updated_at = ?
         WHERE id = ?`
      )
      .run(
        patch.displayName !== undefined ? patch.displayName.trim().slice(0, 80) : existing.displayName,
        patch.enabled !== undefined ? (patch.enabled ? 1 : 0) : existing.enabled ? 1 : 0,
        patch.configJson !== undefined ? patch.configJson : existing.configJson,
        patch.secretsEnc !== undefined ? patch.secretsEnc : existing.secretsEnc,
        patch.forwardWatchers !== undefined
          ? patch.forwardWatchers
            ? 1
            : 0
          : existing.forwardWatchers
            ? 1
            : 0,
        patch.forwardSentinel !== undefined
          ? patch.forwardSentinel
            ? 1
            : 0
          : existing.forwardSentinel
            ? 1
            : 0,
        patch.lastActivityAt !== undefined ? patch.lastActivityAt : existing.lastActivityAt,
        patch.lastError !== undefined ? patch.lastError : existing.lastError,
        now,
        id
      );
    return this.getExternalChannel(id)!;
  }

  deleteExternalChannel(id: string): boolean {
    const res = this.db.prepare("DELETE FROM external_channels WHERE id = ?").run(id);
    return Number(res.changes) > 0;
  }

  listConnectors(): StoredConnectorRecord[] {
    const rows = this.db
      .prepare(
        `SELECT id, kind, display_name, enabled, autonomy, account_label, config_json, secrets_enc, updated_at
         FROM connectors
         ORDER BY id ASC`
      )
      .all() as Array<{
      id: string;
      kind: string;
      display_name: string;
      enabled: number;
      autonomy: string;
      account_label: string | null;
      config_json: string;
      secrets_enc: string | null;
      updated_at: number;
    }>;
    return rows.map((r) => ({
      id: r.id,
      kind: r.kind as ConnectorKind,
      displayName: r.display_name,
      enabled: r.enabled === 1,
      autonomy: (r.autonomy === "readonly" || r.autonomy === "autonomous" ? r.autonomy : "ask_before_write") as ConnectorAutonomy,
      accountLabel: r.account_label,
      configJson: r.config_json,
      secretsEnc: r.secrets_enc,
      updatedAt: r.updated_at,
    }));
  }

  getConnector(id: string): StoredConnectorRecord | null {
    const row = this.db
      .prepare(
        `SELECT id, kind, display_name, enabled, autonomy, account_label, config_json, secrets_enc, updated_at
         FROM connectors
         WHERE id = ?`
      )
      .get(id) as
      | {
          id: string;
          kind: string;
          display_name: string;
          enabled: number;
          autonomy: string;
          account_label: string | null;
          config_json: string;
          secrets_enc: string | null;
          updated_at: number;
        }
      | undefined;
    if (!row) return null;
    return {
      id: row.id,
      kind: row.kind as ConnectorKind,
      displayName: row.display_name,
      enabled: row.enabled === 1,
      autonomy: (row.autonomy === "readonly" || row.autonomy === "autonomous" ? row.autonomy : "ask_before_write") as ConnectorAutonomy,
      accountLabel: row.account_label,
      configJson: row.config_json,
      secretsEnc: row.secrets_enc,
      updatedAt: row.updated_at,
    };
  }

  upsertConnector(input: {
    id: string;
    kind: ConnectorKind;
    displayName: string;
    enabled: boolean;
    autonomy: ConnectorAutonomy;
    accountLabel?: string | null;
    configJson?: string;
    secretsEnc?: string | null;
  }): StoredConnectorRecord {
    const now = Date.now();
    this.db
      .prepare(
        `INSERT INTO connectors (id, kind, display_name, enabled, autonomy, account_label, config_json, secrets_enc, updated_at)
         VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
         ON CONFLICT(id) DO UPDATE SET
           kind = excluded.kind,
           display_name = excluded.display_name,
           enabled = excluded.enabled,
           autonomy = excluded.autonomy,
           account_label = excluded.account_label,
           config_json = excluded.config_json,
           secrets_enc = excluded.secrets_enc,
           updated_at = excluded.updated_at`
      )
      .run(
        input.id,
        input.kind,
        input.displayName,
        input.enabled ? 1 : 0,
        input.autonomy,
        input.accountLabel ?? null,
        input.configJson ?? "{}",
        input.secretsEnc ?? null,
        now
      );
    return this.getConnector(input.id)!;
  }

  deleteConnector(id: string): boolean {
    const res = this.db.prepare("DELETE FROM connectors WHERE id = ?").run(id);
    return Number(res.changes) > 0;
  }

  // ---- Persistent User Memories v2 (SQLite FTS5 + Pinning + Consolidation) ----

  private mapMemoryRow(r: {
    id: string;
    category: string;
    content: string;
    source: string;
    pinned?: number | null;
    confidence?: number | null;
    last_accessed_at?: number | null;
    created_at: number;
    updated_at: number;
  }): MemoryRecord {
    return {
      id: r.id,
      category: (VALID_MEMORY_CATEGORIES.has(r.category) ? r.category : "fact") as MemoryCategory,
      content: r.content,
      source: r.source === "user" ? "user" : "agent",
      pinned: Number(r.pinned ?? 0) === 1,
      confidence: typeof r.confidence === "number" && Number.isFinite(r.confidence) ? r.confidence : 1.0,
      lastAccessedAt: typeof r.last_accessed_at === "number" ? r.last_accessed_at : null,
      createdAt: r.created_at,
      updatedAt: r.updated_at,
    };
  }

  getMemory(id: string): MemoryRecord | null {
    const row = this.db
      .prepare(
        `SELECT id, category, content, source, pinned, confidence, last_accessed_at, created_at, updated_at
         FROM memories WHERE id = ?`
      )
      .get(id) as
      | {
          id: string;
          category: string;
          content: string;
          source: string;
          pinned: number | null;
          confidence: number | null;
          last_accessed_at: number | null;
          created_at: number;
          updated_at: number;
        }
      | undefined;
    return row ? this.mapMemoryRow(row) : null;
  }

  listMemories(limit = 100): MemoryRecord[] {
    const rows = this.db
      .prepare(
        `SELECT id, category, content, source, pinned, confidence, last_accessed_at, created_at, updated_at
         FROM memories
         ORDER BY pinned DESC, updated_at DESC
         LIMIT ?`
      )
      .all(Math.max(1, Math.min(limit, 500))) as Array<{
      id: string;
      category: string;
      content: string;
      source: string;
      pinned: number | null;
      confidence: number | null;
      last_accessed_at: number | null;
      created_at: number;
      updated_at: number;
    }>;
    return rows.map((r) => this.mapMemoryRow(r));
  }

  listPinnedMemories(limit = 50): MemoryRecord[] {
    const rows = this.db
      .prepare(
        `SELECT id, category, content, source, pinned, confidence, last_accessed_at, created_at, updated_at
         FROM memories
         WHERE pinned = 1
         ORDER BY updated_at DESC
         LIMIT ?`
      )
      .all(Math.max(1, Math.min(limit, 200))) as Array<{
      id: string;
      category: string;
      content: string;
      source: string;
      pinned: number | null;
      confidence: number | null;
      last_accessed_at: number | null;
      created_at: number;
      updated_at: number;
    }>;
    return rows.map((r) => this.mapMemoryRow(r));
  }

  countMemories(category?: string): number {
    const cleanCat = category && VALID_MEMORY_CATEGORIES.has(category) ? category : null;
    const row = cleanCat
      ? (this.db.prepare("SELECT COUNT(*) AS c FROM memories WHERE category = ?").get(cleanCat) as { c: number })
      : (this.db.prepare("SELECT COUNT(*) AS c FROM memories").get() as { c: number });
    return Number(row?.c ?? 0);
  }

  addMemory(input: {
    content: string;
    category?: MemoryCategory;
    source?: "agent" | "user";
    pinned?: boolean;
    confidence?: number;
  }): MemoryRecord {
    const clean = input.content.trim().slice(0, 600);
    if (!clean) {
      throw new Error("Contenu mémoire vide.");
    }
    const category: MemoryCategory =
      input.category && VALID_MEMORY_CATEGORIES.has(input.category) ? input.category : "fact";
    const source: "agent" | "user" = input.source === "user" ? "user" : "agent";
    const confidence =
      typeof input.confidence === "number" && Number.isFinite(input.confidence)
        ? Math.max(0, Math.min(1, input.confidence))
        : 1.0;
    const now = Date.now();

    // Deduplicate case-insensitive exact match by refreshing category/timestamp
    const existing = this.db
      .prepare(
        "SELECT id, pinned, confidence, last_accessed_at, created_at FROM memories WHERE lower(trim(content)) = lower(?) LIMIT 1"
      )
      .get(clean) as
      | {
          id: string;
          pinned: number | null;
          confidence: number | null;
          last_accessed_at: number | null;
          created_at: number;
        }
      | undefined;

    if (existing) {
      const nextPinned = typeof input.pinned === "boolean" ? (input.pinned ? 1 : 0) : Number(existing.pinned ?? 0);
      this.db
        .prepare(
          "UPDATE memories SET category = ?, content = ?, source = ?, pinned = ?, confidence = ?, updated_at = ? WHERE id = ?"
        )
        .run(category, clean, source, nextPinned, confidence, now, existing.id);
      this.syncMemoryFts(existing.id, category, clean);
      return {
        id: existing.id,
        category,
        content: clean,
        source,
        pinned: nextPinned === 1,
        confidence,
        lastAccessedAt: existing.last_accessed_at ?? null,
        createdAt: existing.created_at,
        updatedAt: now,
      };
    }

    const id = `mem_${crypto.randomBytes(6).toString("hex")}`;
    const pinnedInt = input.pinned ? 1 : 0;
    this.db
      .prepare(
        `INSERT INTO memories (id, category, content, source, pinned, confidence, last_accessed_at, created_at, updated_at)
         VALUES (?, ?, ?, ?, ?, ?, NULL, ?, ?)`
      )
      .run(id, category, clean, source, pinnedInt, confidence, now, now);
    this.syncMemoryFts(id, category, clean);

    return {
      id,
      category,
      content: clean,
      source,
      pinned: pinnedInt === 1,
      confidence,
      lastAccessedAt: null,
      createdAt: now,
      updatedAt: now,
    };
  }

  updateMemory(
    id: string,
    patch: {
      content?: string;
      category?: MemoryCategory;
      pinned?: boolean;
      confidence?: number;
    }
  ): MemoryRecord | null {
    const existing = this.getMemory(id);
    if (!existing) return null;

    let nextContent = existing.content;
    if (patch.content !== undefined) {
      const trimmed = String(patch.content).trim().slice(0, 600);
      if (!trimmed) {
        throw new Error("Contenu mémoire vide.");
      }
      nextContent = trimmed;
    }
    const nextCategory: MemoryCategory =
      patch.category && VALID_MEMORY_CATEGORIES.has(patch.category) ? patch.category : existing.category;
    const nextPinned = typeof patch.pinned === "boolean" ? patch.pinned : existing.pinned;
    const nextConfidence =
      typeof patch.confidence === "number" && Number.isFinite(patch.confidence)
        ? Math.max(0, Math.min(1, patch.confidence))
        : existing.confidence;
    const now = Date.now();

    this.db
      .prepare(
        `UPDATE memories
         SET content = ?, category = ?, pinned = ?, confidence = ?, updated_at = ?
         WHERE id = ?`
      )
      .run(nextContent, nextCategory, nextPinned ? 1 : 0, nextConfidence, now, id);
    this.syncMemoryFts(id, nextCategory, nextContent);

    return {
      ...existing,
      content: nextContent,
      category: nextCategory,
      pinned: nextPinned,
      confidence: nextConfidence,
      updatedAt: now,
    };
  }

  deleteMemory(id: string): boolean {
    this.deleteMemoryFts(id);
    const res = this.db.prepare("DELETE FROM memories WHERE id = ?").run(id);
    return Number(res.changes) > 0;
  }

  searchMemories(opts?: {
    query?: string;
    category?: string;
    limit?: number;
    matchAny?: boolean;
    touchAccess?: boolean;
  }): MemoryRecord[] {
    const limit = Math.max(1, Math.min(opts?.limit ?? 200, 500));
    const category =
      opts?.category && VALID_MEMORY_CATEGORIES.has(opts.category) ? (opts.category as MemoryCategory) : null;
    const rawQuery = (opts?.query || "").trim();

    type MemRow = {
      id: string;
      category: string;
      content: string;
      source: string;
      pinned: number | null;
      confidence: number | null;
      last_accessed_at: number | null;
      created_at: number;
      updated_at: number;
    };

    const touchRows = (records: MemoryRecord[]): MemoryRecord[] => {
      if (records.length === 0 || opts?.touchAccess === false) return records;
      const now = Date.now();
      const stmt = this.db.prepare("UPDATE memories SET last_accessed_at = ? WHERE id = ?");
      for (const rec of records) {
        stmt.run(now, rec.id);
        rec.lastAccessedAt = now;
      }
      return records;
    };

    if (!rawQuery) {
      const rows = (
        category
          ? this.db
              .prepare(
                `SELECT id, category, content, source, pinned, confidence, last_accessed_at, created_at, updated_at
                 FROM memories WHERE category = ? ORDER BY pinned DESC, updated_at DESC LIMIT ?`
              )
              .all(category, limit)
          : this.db
              .prepare(
                `SELECT id, category, content, source, pinned, confidence, last_accessed_at, created_at, updated_at
                 FROM memories ORDER BY pinned DESC, updated_at DESC LIMIT ?`
              )
              .all(limit)
      ) as MemRow[];
      const mapped = rows.map((r) => this.mapMemoryRow(r));
      return opts?.touchAccess === true ? touchRows(mapped) : mapped;
    }

    const runFts = (ftsQuery: string): MemRow[] => {
      if (!this.ftsEnabled || !ftsQuery) return [];
      const sql = category
        ? `SELECT m.id, m.category, m.content, m.source, m.pinned, m.confidence, m.last_accessed_at, m.created_at, m.updated_at
           FROM memories_fts f
           JOIN memories m ON m.id = f.memory_id
           WHERE memories_fts MATCH ? AND m.category = ?
           ORDER BY (bm25(memories_fts) - CASE WHEN m.pinned = 1 THEN 2.0 ELSE 0.0 END) ASC, m.updated_at DESC
           LIMIT ?`
        : `SELECT m.id, m.category, m.content, m.source, m.pinned, m.confidence, m.last_accessed_at, m.created_at, m.updated_at
           FROM memories_fts f
           JOIN memories m ON m.id = f.memory_id
           WHERE memories_fts MATCH ?
           ORDER BY (bm25(memories_fts) - CASE WHEN m.pinned = 1 THEN 2.0 ELSE 0.0 END) ASC, m.updated_at DESC
           LIMIT ?`;
      return (category
        ? this.db.prepare(sql).all(ftsQuery, category, limit)
        : this.db.prepare(sql).all(ftsQuery, limit)) as MemRow[];
    };

    let rows: MemRow[] = [];
    try {
      if (opts?.matchAny) {
        const ftsOr = buildSafeFtsQuery(rawQuery, "or", true) || buildSafeFtsQuery(rawQuery, "or", false);
        rows = runFts(ftsOr);
      } else {
        const ftsAnd = buildSafeFtsQuery(rawQuery, "and", false);
        rows = runFts(ftsAnd);
        if (rows.length === 0) {
          const ftsOr = buildSafeFtsQuery(rawQuery, "or", false);
          if (ftsOr && ftsOr !== ftsAnd) {
            rows = runFts(ftsOr);
          }
        }
      }
    } catch {
      rows = [];
    }

    // Graceful LIKE / diacritic-normalized fallback when FTS returns no rows or is unavailable
    if (rows.length === 0) {
      const likeTerm = `%${rawQuery.toLowerCase()}%`;
      const likeSql = category
        ? `SELECT id, category, content, source, pinned, confidence, last_accessed_at, created_at, updated_at
           FROM memories
           WHERE category = ? AND lower(content) LIKE ?
           ORDER BY pinned DESC, updated_at DESC
           LIMIT ?`
        : `SELECT id, category, content, source, pinned, confidence, last_accessed_at, created_at, updated_at
           FROM memories
           WHERE lower(content) LIKE ?
           ORDER BY pinned DESC, updated_at DESC
           LIMIT ?`;
      rows = (category
        ? this.db.prepare(likeSql).all(category, likeTerm, limit)
        : this.db.prepare(likeSql).all(likeTerm, limit)) as MemRow[];

      if (rows.length === 0) {
        const normQuery = normalizeTextForMatch(rawQuery);
        if (normQuery) {
          const tokens = normQuery.split(/\s+/).filter(Boolean);
          const allCandidates = (
            category
              ? this.db
                  .prepare(
                    `SELECT id, category, content, source, pinned, confidence, last_accessed_at, created_at, updated_at
                     FROM memories WHERE category = ? ORDER BY pinned DESC, updated_at DESC LIMIT 500`
                  )
                  .all(category)
              : this.db
                  .prepare(
                    `SELECT id, category, content, source, pinned, confidence, last_accessed_at, created_at, updated_at
                     FROM memories ORDER BY pinned DESC, updated_at DESC LIMIT 500`
                  )
                  .all()
          ) as MemRow[];
          rows = allCandidates
            .filter((r) => {
              const normContent = normalizeTextForMatch(r.content);
              return opts?.matchAny
                ? tokens.some((t) => normContent.includes(t))
                : tokens.every((t) => normContent.includes(t));
            })
            .slice(0, limit);
        }
      }
    }

    return touchRows(rows.map((r) => this.mapMemoryRow(r)));
  }

  consolidateMemories(): { mergedCount: number; removedIds: string[]; memories: MemoryRecord[] } {
    const rawRows = this.db
      .prepare(
        `SELECT rowid AS _rowid, id, category, content, source, pinned, confidence, last_accessed_at, created_at, updated_at
         FROM memories
         ORDER BY pinned DESC, updated_at DESC, rowid DESC
         LIMIT 500`
      )
      .all() as Array<{
      _rowid: number;
      id: string;
      category: string;
      content: string;
      source: string;
      pinned: number | null;
      confidence: number | null;
      last_accessed_at: number | null;
      created_at: number;
      updated_at: number;
    }>;
    if (rawRows.length <= 1) {
      return { mergedCount: 0, removedIds: [], memories: rawRows.map((r) => this.mapMemoryRow(r)) };
    }

    // Priority order: pinned first, then newest updatedAt, then newest insertion rowid, then richer content
    const ordered = rawRows.map((r) => this.mapMemoryRow(r));

    const kept: Array<{ mem: MemoryRecord; norm: string; factKey: string | null }> = [];
    const removedIds: string[] = [];

    for (const candidate of ordered) {
      const candNorm = normalizeTextForMatch(candidate.content);
      const candFactKey = extractSingleValueFactKey(candidate.content);
      let isDuplicateOrSuperseded = false;

      for (const existing of kept) {
        // 1. Exact normalized match
        if (candNorm && existing.norm === candNorm) {
          isDuplicateOrSuperseded = true;
          break;
        }
        // 2. Substring containment (require meaningful minimum length >= 8 chars)
        const minLen = Math.min(candNorm.length, existing.norm.length);
        if (
          minLen >= 8 &&
          (existing.norm.includes(candNorm) || candNorm.includes(existing.norm))
        ) {
          // If candidate strictly contains existing AND neither is pinned (or same pin status)
          // and timestamps are equal, we already sorted longer first; otherwise existing has higher priority.
          isDuplicateOrSuperseded = true;
          break;
        }
        // 3. Near-identical Jaccard similarity >= 0.78
        if (jaccardSimilarity(candidate.content, existing.mem.content) >= 0.78) {
          isDuplicateOrSuperseded = true;
          break;
        }
        // 4. Conflicting single-value fact (same normalized subject prefix -> keep higher-priority newest/pinned)
        if (candFactKey && existing.factKey && candFactKey === existing.factKey) {
          isDuplicateOrSuperseded = true;
          break;
        }
      }

      if (isDuplicateOrSuperseded) {
        removedIds.push(candidate.id);
      } else {
        kept.push({ mem: candidate, norm: candNorm, factKey: candFactKey });
      }
    }

    if (removedIds.length > 0) {
      this.db.exec("BEGIN");
      try {
        const delMem = this.db.prepare("DELETE FROM memories WHERE id = ?");
        for (const id of removedIds) {
          delMem.run(id);
          this.deleteMemoryFts(id);
        }
        this.db.exec("COMMIT");
      } catch (err) {
        this.db.exec("ROLLBACK");
        throw err;
      }
    }

    return {
      mergedCount: removedIds.length,
      removedIds,
      memories: this.listMemories(200),
    };
  }

  // ---- Structured Sovereign User Profile ----

  getUserProfile(): UserProfile {
    const defaults: UserProfile = {
      displayName: "",
      tone: "",
      language: "fr",
      timezone: "Europe/Paris",
      emailSignature: "",
      workContext: "",
      preferencesSummary: "",
      updatedAt: 0,
    };
    const raw = this.getMeta("user_profile_v1");
    if (!raw) return defaults;
    try {
      const parsed = JSON.parse(raw) as Partial<UserProfile>;
      const tz =
        typeof parsed.timezone === "string" && isValidIanaTimezone(parsed.timezone)
          ? parsed.timezone.trim()
          : defaults.timezone;
      return {
        displayName: typeof parsed.displayName === "string" ? parsed.displayName : "",
        tone: typeof parsed.tone === "string" ? parsed.tone : "",
        language: typeof parsed.language === "string" && parsed.language.trim() ? parsed.language.trim() : "fr",
        timezone: tz,
        emailSignature: typeof parsed.emailSignature === "string" ? parsed.emailSignature : "",
        workContext: typeof parsed.workContext === "string" ? parsed.workContext : "",
        preferencesSummary: typeof parsed.preferencesSummary === "string" ? parsed.preferencesSummary : "",
        updatedAt: typeof parsed.updatedAt === "number" && Number.isFinite(parsed.updatedAt) ? parsed.updatedAt : 0,
      };
    } catch {
      return defaults;
    }
  }

  updateUserProfile(patch: Partial<Omit<UserProfile, "updatedAt">>): UserProfile {
    const prev = this.getUserProfile();
    const cleanStr = (val: unknown, maxLen: number, fallback: string) =>
      typeof val === "string" ? val.trim().slice(0, maxLen) : fallback;
    const nextTz =
      typeof patch.timezone === "string" && isValidIanaTimezone(patch.timezone)
        ? patch.timezone.trim()
        : prev.timezone;
    const nextLang =
      typeof patch.language === "string" && patch.language.trim()
        ? patch.language.trim().slice(0, 16)
        : prev.language;
    const next: UserProfile = {
      displayName: cleanStr(patch.displayName, 120, prev.displayName),
      tone: cleanStr(patch.tone, 200, prev.tone),
      language: nextLang,
      timezone: nextTz,
      emailSignature: cleanStr(patch.emailSignature, 500, prev.emailSignature),
      workContext: cleanStr(patch.workContext, 600, prev.workContext),
      preferencesSummary: cleanStr(patch.preferencesSummary, 800, prev.preferencesSummary),
      updatedAt: Date.now(),
    };
    this.setMeta("user_profile_v1", JSON.stringify(next));
    return next;
  }

  // ---- Cross-Thread Episodic Message Search (SQLite FTS5 + LIKE Fallback) ----

  searchMessagesCrossThread(opts: {
    query: string;
    threadId?: string;
    limit?: number;
  }): CrossThreadSearchHit[] {
    const rawQuery = (opts.query || "").trim();
    if (!rawQuery) return [];
    const limit = Math.max(1, Math.min(opts.limit ?? 20, 100));
    const threadId = opts.threadId?.trim() || null;

    type HitRow = {
      message_id: number;
      thread_id: string;
      thread_title: string | null;
      role: string;
      snippet: string;
      created_at: number;
    };

    const runFts = (ftsQuery: string): HitRow[] => {
      if (!this.ftsEnabled || !ftsQuery) return [];
      const sql = threadId
        ? `SELECT
             m.id AS message_id,
             m.thread_id AS thread_id,
             COALESCE(t.title, m.thread_id) AS thread_title,
             m.role AS role,
             snippet(messages_fts, 3, '', '', '…', 24) AS snippet,
             m.created_at AS created_at
           FROM messages_fts f
           JOIN messages m ON m.id = f.rowid
           LEFT JOIN threads t ON t.id = m.thread_id
           WHERE messages_fts MATCH ? AND m.thread_id = ?
           ORDER BY bm25(messages_fts) ASC, m.created_at DESC
           LIMIT ?`
        : `SELECT
             m.id AS message_id,
             m.thread_id AS thread_id,
             COALESCE(t.title, m.thread_id) AS thread_title,
             m.role AS role,
             snippet(messages_fts, 3, '', '', '…', 24) AS snippet,
             m.created_at AS created_at
           FROM messages_fts f
           JOIN messages m ON m.id = f.rowid
           LEFT JOIN threads t ON t.id = m.thread_id
           WHERE messages_fts MATCH ?
           ORDER BY bm25(messages_fts) ASC, m.created_at DESC
           LIMIT ?`;
      return (threadId
        ? this.db.prepare(sql).all(ftsQuery, threadId, limit)
        : this.db.prepare(sql).all(ftsQuery, limit)) as HitRow[];
    };

    let rows: HitRow[] = [];
    try {
      const ftsAnd = buildSafeFtsQuery(rawQuery, "and", false);
      rows = runFts(ftsAnd);
      if (rows.length === 0) {
        const ftsOr = buildSafeFtsQuery(rawQuery, "or", false);
        if (ftsOr && ftsOr !== ftsAnd) {
          rows = runFts(ftsOr);
        }
      }
    } catch {
      rows = [];
    }

    if (rows.length === 0) {
      const likeTerm = `%${rawQuery.toLowerCase()}%`;
      const sql = threadId
        ? `SELECT
             m.id AS message_id,
             m.thread_id AS thread_id,
             COALESCE(t.title, m.thread_id) AS thread_title,
             m.role AS role,
             m.text AS snippet,
             m.created_at AS created_at
           FROM messages m
           LEFT JOIN threads t ON t.id = m.thread_id
           WHERE m.thread_id = ? AND lower(m.text) LIKE ?
           ORDER BY m.created_at DESC
           LIMIT ?`
        : `SELECT
             m.id AS message_id,
             m.thread_id AS thread_id,
             COALESCE(t.title, m.thread_id) AS thread_title,
             m.role AS role,
             m.text AS snippet,
             m.created_at AS created_at
           FROM messages m
           LEFT JOIN threads t ON t.id = m.thread_id
           WHERE lower(m.text) LIKE ?
           ORDER BY m.created_at DESC
           LIMIT ?`;
      rows = (threadId
        ? this.db.prepare(sql).all(threadId, likeTerm, limit)
        : this.db.prepare(sql).all(likeTerm, limit)) as HitRow[];
    }

    return rows.map((r) => ({
      messageId: Number(r.message_id),
      threadId: r.thread_id,
      threadTitle: r.thread_title || r.thread_id,
      role: (r.role === "user" || r.role === "routine" ? r.role : "assistant") as "user" | "assistant" | "routine",
      snippet: (r.snippet || "").replace(/\s+/g, " ").trim().slice(0, 220),
      createdAt: r.created_at,
    }));
  }

  // ---- Transparent Activity & Sentinel Audit Trail v2 (5000 retention + rich filters) ----

  addActivity(input: {
    category: ActivityCategory;
    toolName: string;
    title: string;
    detail?: string;
    status?: ActivityStatus;
    threadId?: string | null;
    engineId?: string | null;
    durationMs?: number | null;
    metadata?: Record<string, unknown> | null;
  }): ActivityLogRecord {
    const now = Date.now();
    const detail = (input.detail ?? "").trim().slice(0, 400);
    const title = input.title.trim().slice(0, 140);
    const status: ActivityStatus = input.status ?? "ok";
    const threadId = input.threadId?.trim() || null;
    const engineId = input.engineId?.trim() || null;
    const durationMs =
      typeof input.durationMs === "number" && Number.isFinite(input.durationMs)
        ? Math.max(0, Math.round(input.durationMs))
        : null;
    const metadataJson = input.metadata ? JSON.stringify(input.metadata).slice(0, 2000) : null;

    const info = this.db
      .prepare(
        `INSERT INTO activity_log (category, tool_name, title, detail, status, thread_id, engine_id, duration_ms, metadata_json, created_at)
         VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)`
      )
      .run(
        input.category,
        input.toolName,
        title,
        detail,
        status,
        threadId,
        engineId,
        durationMs,
        metadataJson,
        now
      );

    // Keep audit log bounded to the 5000 most recent entries
    this.db
      .prepare(
        `DELETE FROM activity_log
         WHERE id NOT IN (SELECT id FROM activity_log ORDER BY id DESC LIMIT 5000)`
      )
      .run();

    return {
      id: Number(info.lastInsertRowid),
      category: input.category,
      toolName: input.toolName,
      title,
      detail,
      status,
      ...(threadId ? { threadId } : {}),
      ...(engineId ? { engineId } : {}),
      ...(durationMs !== null ? { durationMs } : {}),
      ...(input.metadata ? { metadata: input.metadata } : {}),
      createdAt: now,
    };
  }

  private mapActivityRow(r: {
    id: number;
    category: string;
    tool_name: string;
    title: string;
    detail: string;
    status: string;
    thread_id: string | null;
    engine_id: string | null;
    duration_ms: number | null;
    metadata_json: string | null;
    created_at: number;
  }): ActivityLogRecord {
    let parsedMeta: Record<string, unknown> | undefined;
    if (r.metadata_json) {
      try {
        const p = JSON.parse(r.metadata_json);
        if (p && typeof p === "object" && !Array.isArray(p)) {
          parsedMeta = p as Record<string, unknown>;
        }
      } catch {
        // ignore malformed metadata
      }
    }
    return {
      id: r.id,
      category: (VALID_ACTIVITY_CATEGORIES.has(r.category) ? r.category : "connector") as ActivityCategory,
      toolName: r.tool_name,
      title: r.title,
      detail: r.detail,
      status: (VALID_ACTIVITY_STATUSES.has(r.status) ? r.status : "ok") as ActivityStatus,
      ...(r.thread_id ? { threadId: r.thread_id } : {}),
      ...(r.engine_id ? { engineId: r.engine_id } : {}),
      ...(r.duration_ms !== null && r.duration_ms !== undefined ? { durationMs: Number(r.duration_ms) } : {}),
      ...(parsedMeta ? { metadata: parsedMeta } : {}),
      createdAt: r.created_at,
    };
  }

  queryActivity(opts?: {
    limit?: number;
    category?: string;
    status?: string;
    q?: string;
    threadId?: string;
  }): { items: ActivityLogRecord[]; total: number } {
    const limit = Math.max(1, Math.min(opts?.limit ?? 100, 5000));
    const whereParts: string[] = [];
    const params: Array<string | number> = [];

    if (opts?.category && VALID_ACTIVITY_CATEGORIES.has(opts.category)) {
      whereParts.push("category = ?");
      params.push(opts.category);
    }
    if (opts?.status && VALID_ACTIVITY_STATUSES.has(opts.status)) {
      whereParts.push("status = ?");
      params.push(opts.status);
    }
    if (opts?.threadId && opts.threadId.trim()) {
      whereParts.push("thread_id = ?");
      params.push(opts.threadId.trim());
    }
    if (opts?.q && opts.q.trim()) {
      const like = `%${opts.q.trim().toLowerCase()}%`;
      whereParts.push("(lower(title) LIKE ? OR lower(detail) LIKE ? OR lower(tool_name) LIKE ?)");
      params.push(like, like, like);
    }

    const whereClause = whereParts.length > 0 ? `WHERE ${whereParts.join(" AND ")}` : "";
    const countRow = this.db
      .prepare(`SELECT COUNT(*) AS c FROM activity_log ${whereClause}`)
      .get(...params) as { c: number } | undefined;
    const total = Number(countRow?.c ?? 0);

    const rows = this.db
      .prepare(
        `SELECT id, category, tool_name, title, detail, status, thread_id, engine_id, duration_ms, metadata_json, created_at
         FROM activity_log
         ${whereClause}
         ORDER BY id DESC
         LIMIT ?`
      )
      .all(...params, limit) as Array<{
      id: number;
      category: string;
      tool_name: string;
      title: string;
      detail: string;
      status: string;
      thread_id: string | null;
      engine_id: string | null;
      duration_ms: number | null;
      metadata_json: string | null;
      created_at: number;
    }>;

    return {
      items: rows.map((r) => this.mapActivityRow(r)),
      total,
    };
  }

  listActivity(limit = 80): ActivityLogRecord[] {
    return this.queryActivity({ limit }).items;
  }

  // ---- Sovereign Diagnostics & Dogfooding Telemetry (100% local, 14-day retention) ----

  recordDiagnostic(input: RecordDiagnosticInput): DiagnosticEventRecord {
    const now = typeof input.createdAt === "number" && Number.isFinite(input.createdAt) ? input.createdAt : Date.now();
    const category = (VALID_DIAGNOSTIC_CATEGORIES.has(input.category) ? input.category : "system") as DiagnosticCategory;
    const level = (input.level && VALID_DIAGNOSTIC_LEVELS.has(input.level) ? input.level : "info") as DiagnosticLevel;
    const source = (input.source && VALID_DIAGNOSTIC_SOURCES.has(input.source) ? input.source : "server") as DiagnosticSource;
    const name = sanitizeDiagnosticText(input.name || "event", 120) || "event";
    const message = sanitizeDiagnosticText(input.message, 600);
    const statusCode =
      typeof input.statusCode === "number" && Number.isFinite(input.statusCode)
        ? Math.round(input.statusCode)
        : null;
    const durationMs =
      typeof input.durationMs === "number" && Number.isFinite(input.durationMs)
        ? Math.max(0, Math.round(input.durationMs))
        : null;
    const ttftMs =
      typeof input.ttftMs === "number" && Number.isFinite(input.ttftMs)
        ? Math.max(0, Math.round(input.ttftMs))
        : null;
    const threadId = input.threadId?.trim().slice(0, 80) || null;
    const engineId = input.engineId?.trim().slice(0, 40) || null;
    const cleanMeta = sanitizeDiagnosticMeta(input.metadata);
    const metadataJson = cleanMeta ? JSON.stringify(cleanMeta).slice(0, 2000) : null;

    const info = this.db
      .prepare(
        `INSERT INTO diagnostics_events
           (category, level, name, status_code, duration_ms, ttft_ms, thread_id, engine_id, source, message, metadata_json, created_at)
         VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)`
      )
      .run(
        category,
        level,
        name,
        statusCode,
        durationMs,
        ttftMs,
        threadId,
        engineId,
        source,
        message,
        metadataJson,
        now
      );

    this.diagnosticInsertCount += 1;
    if (this.diagnosticInsertCount % 50 === 0) {
      const cutoff = now - 14 * 86_400_000;
      this.db.prepare("DELETE FROM diagnostics_events WHERE created_at < ?").run(cutoff);
      this.db
        .prepare(
          `DELETE FROM diagnostics_events
           WHERE id NOT IN (SELECT id FROM diagnostics_events ORDER BY id DESC LIMIT 20000)`
        )
        .run();
    }

    const record: DiagnosticEventRecord = {
      id: Number(info.lastInsertRowid),
      category,
      level,
      name,
      statusCode,
      durationMs,
      ttftMs,
      threadId,
      engineId,
      source,
      message,
      ...(cleanMeta ? { metadata: cleanMeta } : {}),
      createdAt: now,
    };
    emitStructuredDiagnosticLog(record);
    return record;
  }

  private mapDiagnosticRow(r: {
    id: number;
    category: string;
    level: string;
    name: string;
    status_code: number | null;
    duration_ms: number | null;
    ttft_ms: number | null;
    thread_id: string | null;
    engine_id: string | null;
    source: string;
    message: string;
    metadata_json: string | null;
    created_at: number;
  }): DiagnosticEventRecord {
    let metadata: Record<string, unknown> | undefined;
    if (r.metadata_json) {
      try {
        const parsed = JSON.parse(r.metadata_json);
        if (parsed && typeof parsed === "object" && !Array.isArray(parsed)) {
          metadata = parsed as Record<string, unknown>;
        }
      } catch {
        // ignore malformed json
      }
    }
    return {
      id: Number(r.id),
      category: (VALID_DIAGNOSTIC_CATEGORIES.has(r.category) ? r.category : "system") as DiagnosticCategory,
      level: (VALID_DIAGNOSTIC_LEVELS.has(r.level) ? r.level : "info") as DiagnosticLevel,
      name: r.name,
      statusCode: r.status_code !== null && r.status_code !== undefined ? Number(r.status_code) : null,
      durationMs: r.duration_ms !== null && r.duration_ms !== undefined ? Number(r.duration_ms) : null,
      ttftMs: r.ttft_ms !== null && r.ttft_ms !== undefined ? Number(r.ttft_ms) : null,
      threadId: r.thread_id || null,
      engineId: r.engine_id || null,
      source: (VALID_DIAGNOSTIC_SOURCES.has(r.source) ? r.source : "server") as DiagnosticSource,
      message: r.message || "",
      ...(metadata ? { metadata } : {}),
      createdAt: Number(r.created_at),
    };
  }

  queryDiagnostics(opts?: {
    sinceMs?: number;
    category?: string;
    level?: string;
    source?: string;
    limit?: number;
  }): { items: DiagnosticEventRecord[]; total: number } {
    const limit = Math.max(1, Math.min(opts?.limit ?? 100, 1000));
    const where: string[] = [];
    const params: Array<string | number> = [];

    if (typeof opts?.sinceMs === "number" && Number.isFinite(opts.sinceMs)) {
      where.push("created_at >= ?");
      params.push(Math.round(opts.sinceMs));
    }
    if (opts?.category && VALID_DIAGNOSTIC_CATEGORIES.has(opts.category)) {
      where.push("category = ?");
      params.push(opts.category);
    }
    if (opts?.level && VALID_DIAGNOSTIC_LEVELS.has(opts.level)) {
      where.push("level = ?");
      params.push(opts.level);
    }
    if (opts?.source && VALID_DIAGNOSTIC_SOURCES.has(opts.source)) {
      where.push("source = ?");
      params.push(opts.source);
    }

    const whereSql = where.length > 0 ? `WHERE ${where.join(" AND ")}` : "";
    const countRow = this.db
      .prepare(`SELECT COUNT(*) AS c FROM diagnostics_events ${whereSql}`)
      .get(...params) as { c: number } | undefined;

    const rows = this.db
      .prepare(
        `SELECT id, category, level, name, status_code, duration_ms, ttft_ms, thread_id, engine_id, source, message, metadata_json, created_at
         FROM diagnostics_events
         ${whereSql}
         ORDER BY id DESC
         LIMIT ?`
      )
      .all(...params, limit) as Array<{
      id: number;
      category: string;
      level: string;
      name: string;
      status_code: number | null;
      duration_ms: number | null;
      ttft_ms: number | null;
      thread_id: string | null;
      engine_id: string | null;
      source: string;
      message: string;
      metadata_json: string | null;
      created_at: number;
    }>;

    return {
      items: rows.map((r) => this.mapDiagnosticRow(r)),
      total: Number(countRow?.c ?? 0),
    };
  }

  listDiagnosticsSince(sinceMs: number, limit = 10_000): DiagnosticEventRecord[] {
    const safeLimit = Math.max(1, Math.min(limit, 20_000));
    const rows = this.db
      .prepare(
        `SELECT id, category, level, name, status_code, duration_ms, ttft_ms, thread_id, engine_id, source, message, metadata_json, created_at
         FROM diagnostics_events
         WHERE created_at >= ?
         ORDER BY id DESC
         LIMIT ?`
      )
      .all(Math.round(sinceMs), safeLimit) as Array<{
      id: number;
      category: string;
      level: string;
      name: string;
      status_code: number | null;
      duration_ms: number | null;
      ttft_ms: number | null;
      thread_id: string | null;
      engine_id: string | null;
      source: string;
      message: string;
      metadata_json: string | null;
      created_at: number;
    }>;
    return rows.map((r) => this.mapDiagnosticRow(r));
  }

  listRoutineRunsSince(sinceMs: number, limit = 2000): RoutineRunRecord[] {
    const safeLimit = Math.max(1, Math.min(limit, 5000));
    const rows = this.db
      .prepare(
        `SELECT id, routine_id, status, suppressed, summary, duration_ms, created_at
         FROM routine_runs
         WHERE created_at >= ?
         ORDER BY id DESC
         LIMIT ?`
      )
      .all(Math.round(sinceMs), safeLimit) as Array<{
      id: number;
      routine_id: string;
      status: string;
      suppressed: number;
      summary: string;
      duration_ms: number;
      created_at: number;
    }>;
    return rows.map((r) => ({
      id: Number(r.id),
      routineId: r.routine_id,
      status: r.status === "silent" ? "silent" : r.status === "error" ? "error" : "ok",
      suppressed: Boolean(r.suppressed),
      summary: r.summary || "",
      durationMs: Number(r.duration_ms || 0),
      createdAt: Number(r.created_at),
    }));
  }

  getDiagnosticsUsageSnapshot(sinceMs: number): {
    messagesTotal: number;
    userMessages: number;
    assistantMessages: number;
    routineMessages: number;
    threadsActive: number;
    memoriesTotal: number;
    activityTotal: number;
    activityErrors: number;
    connectorsEnabled: number;
  } {
    const cutoff = Math.round(sinceMs);
    const msgRows = this.db
      .prepare("SELECT role, COUNT(*) AS c FROM messages WHERE created_at >= ? GROUP BY role")
      .all(cutoff) as Array<{ role: string; c: number }>;
    let userMessages = 0;
    let assistantMessages = 0;
    let routineMessages = 0;
    for (const r of msgRows) {
      if (r.role === "user") userMessages = Number(r.c);
      else if (r.role === "assistant") assistantMessages = Number(r.c);
      else if (r.role === "routine") routineMessages = Number(r.c);
    }
    const threadsActive = Number(
      (
        this.db
          .prepare("SELECT COUNT(*) AS c FROM threads WHERE updated_at >= ?")
          .get(cutoff) as { c: number } | undefined
      )?.c ?? 0
    );
    const memoriesTotal = Number(
      (this.db.prepare("SELECT COUNT(*) AS c FROM memories").get() as { c: number } | undefined)?.c ?? 0
    );
    const activityTotal = Number(
      (
        this.db
          .prepare("SELECT COUNT(*) AS c FROM activity_log WHERE created_at >= ?")
          .get(cutoff) as { c: number } | undefined
      )?.c ?? 0
    );
    const activityErrors = Number(
      (
        this.db
          .prepare("SELECT COUNT(*) AS c FROM activity_log WHERE created_at >= ? AND status = 'error'")
          .get(cutoff) as { c: number } | undefined
      )?.c ?? 0
    );
    const connectorsEnabled = Number(
      (
        this.db
          .prepare("SELECT COUNT(*) AS c FROM connectors WHERE enabled = 1")
          .get() as { c: number } | undefined
      )?.c ?? 0
    );
    return {
      messagesTotal: userMessages + assistantMessages + routineMessages,
      userMessages,
      assistantMessages,
      routineMessages,
      threadsActive,
      memoriesTotal,
      activityTotal,
      activityErrors,
      connectorsEnabled,
    };
  }

  close(): void {
    this.db.close();
  }
}
