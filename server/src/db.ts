import crypto from "node:crypto";
import fs from "node:fs";
import { createRequire } from "node:module";
import path from "node:path";
import type { DatabaseSync as DatabaseSyncType } from "node:sqlite";

const { DatabaseSync } = createRequire(import.meta.url)("node:sqlite") as typeof import("node:sqlite");

export interface ImageAttachment {
  data: string;
  mimeType: string;
}

export interface ToolEventRecord {
  id: string;
  name: string;
  status: string;
  url?: string;
}

export interface ChatMessage {
  id: number;
  thread_id: string;
  role: "user" | "assistant" | "routine";
  text: string;
  images: ImageAttachment[];
  tool_events: ToolEventRecord[];
  artifacts?: ArtifactRecord[];
  browser_url: string | null;
  takeover_requested: boolean;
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
  createdAt: number;
  updatedAt: number;
}

export type ActivityCategory = "connector" | "sentinel" | "memory" | "routine" | "vault";
export type ActivityStatus = "ok" | "approved" | "draft" | "denied" | "blocked" | "error";

export interface ActivityLogRecord {
  id: number;
  category: ActivityCategory;
  toolName: string;
  title: string;
  detail: string;
  status: ActivityStatus;
  createdAt: number;
}

export class HubDatabase {
  private db: DatabaseSyncType;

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
        created_at INTEGER NOT NULL
      );

      CREATE INDEX IF NOT EXISTS idx_messages_thread ON messages(thread_id, id);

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
        created_at INTEGER NOT NULL
      );

      CREATE INDEX IF NOT EXISTS idx_activity_created ON activity_log(created_at DESC);
    `);

    // Safe additive ALTER TABLE migrations for existing databases
    this.ensureColumn("routines", "kind", "TEXT NOT NULL DEFAULT 'recurring'");
    this.ensureColumn("routines", "run_at", "INTEGER");
    this.ensureColumn("routines", "notify_only_if_relevant", "INTEGER NOT NULL DEFAULT 0");
    this.ensureColumn("routines", "state_json", "TEXT NOT NULL DEFAULT '{}'");
    this.ensureColumn("routines", "thread_id", "TEXT NOT NULL DEFAULT 'main'");
    this.ensureColumn("messages", "artifacts_json", "TEXT");
    this.ensureColumn("push_tokens", "device_id", "TEXT");
    this.ensureColumn("push_tokens", "push_e2e_key", "TEXT");

    // Seed default main thread
    const now = Date.now();
    this.db
      .prepare(
        `INSERT OR IGNORE INTO threads (id, title, kind, status, goal_summary, pinned, created_at, updated_at)
         VALUES ('main', 'Fil principal', 'chat', 'active', '', 1, ?, ?)`
      )
      .run(now, now);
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
    browserUrl?: string | null;
    takeoverRequested?: boolean;
  }): ChatMessage {
    const threadId = (input.threadId || "main").trim() || "main";
    const now = Date.now();
    const images = input.images ?? [];
    const toolEvents = input.toolEvents ?? [];
    const artifacts = input.artifacts ?? [];
    const takeover = input.takeoverRequested ? 1 : 0;

    // Keep thread row fresh
    this.db
      .prepare("UPDATE threads SET updated_at = ? WHERE id = ?")
      .run(now, threadId);

    const info = this.db
      .prepare(
        `INSERT INTO messages (thread_id, role, text, images_json, tool_events_json, artifacts_json, browser_url, takeover_requested, created_at)
         VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)`
      )
      .run(
        threadId,
        input.role,
        input.text,
        images.length ? JSON.stringify(images) : null,
        toolEvents.length ? JSON.stringify(toolEvents) : null,
        artifacts.length ? JSON.stringify(artifacts) : null,
        input.browserUrl ?? null,
        takeover,
        now
      );

    return {
      id: Number(info.lastInsertRowid),
      thread_id: threadId,
      role: input.role,
      text: input.text,
      images,
      tool_events: toolEvents,
      ...(artifacts.length ? { artifacts } : {}),
      browser_url: input.browserUrl ?? null,
      takeover_requested: Boolean(takeover),
      created_at: now,
    };
  }

  listMessages(threadId = "main", limit = 200): ChatMessage[] {
    const rows = this.db
      .prepare(
        `SELECT id, thread_id, role, text, images_json, tool_events_json, artifacts_json, browser_url, takeover_requested, created_at
         FROM messages WHERE thread_id = ? ORDER BY id DESC LIMIT ?`
      )
      .all(threadId, limit) as Array<{
      id: number;
      thread_id: string;
      role: "user" | "assistant" | "routine";
      text: string;
      images_json: string | null;
      tool_events_json: string | null;
      artifacts_json: string | null;
      browser_url: string | null;
      takeover_requested: number;
      created_at: number;
    }>;

    return rows.reverse().map((r) => {
      const parsedArtifacts = r.artifacts_json
        ? (JSON.parse(r.artifacts_json) as ArtifactRecord[])
        : [];
      return {
        id: r.id,
        thread_id: r.thread_id,
        role: r.role,
        text: r.text,
        images: r.images_json ? (JSON.parse(r.images_json) as ImageAttachment[]) : [],
        tool_events: r.tool_events_json ? (JSON.parse(r.tool_events_json) as ToolEventRecord[]) : [],
        ...(parsedArtifacts.length ? { artifacts: parsedArtifacts } : {}),
        browser_url: r.browser_url,
        takeover_requested: Boolean(r.takeover_requested),
        created_at: r.created_at,
      };
    });
  }

  clearThread(threadId = "main"): void {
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
    const res = this.db.prepare("DELETE FROM routines WHERE id = ?").run(id);
    return Number(res.changes) > 0;
  }

  upsertPushToken(
    token: string,
    platform?: string,
    opts?: { deviceId?: string | null; pushE2eKey?: string | null }
  ): void {
    this.db
      .prepare(
        `INSERT INTO push_tokens (token, platform, device_id, push_e2e_key, updated_at)
         VALUES (?, ?, ?, ?, ?)
         ON CONFLICT(token) DO UPDATE SET
           platform = COALESCE(excluded.platform, push_tokens.platform),
           device_id = COALESCE(excluded.device_id, push_tokens.device_id),
           push_e2e_key = COALESCE(excluded.push_e2e_key, push_tokens.push_e2e_key),
           updated_at = excluded.updated_at`
      )
      .run(token, platform ?? null, opts?.deviceId ?? null, opts?.pushE2eKey ?? null, Date.now());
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

  // ---- Persistent User Memories ----

  listMemories(limit = 100): MemoryRecord[] {
    const rows = this.db
      .prepare(
        `SELECT id, category, content, source, created_at, updated_at
         FROM memories
         ORDER BY updated_at DESC
         LIMIT ?`
      )
      .all(Math.max(1, Math.min(limit, 500))) as Array<{
      id: string;
      category: string;
      content: string;
      source: string;
      created_at: number;
      updated_at: number;
    }>;
    return rows.map((r) => ({
      id: r.id,
      category: (["preference", "fact", "contact", "goal", "instruction"].includes(r.category)
        ? r.category
        : "fact") as MemoryCategory,
      content: r.content,
      source: r.source === "user" ? "user" : "agent",
      createdAt: r.created_at,
      updatedAt: r.updated_at,
    }));
  }

  addMemory(input: {
    content: string;
    category?: MemoryCategory;
    source?: "agent" | "user";
  }): MemoryRecord {
    const clean = input.content.trim().slice(0, 600);
    if (!clean) {
      throw new Error("Contenu mémoire vide.");
    }
    const category: MemoryCategory =
      input.category && ["preference", "fact", "contact", "goal", "instruction"].includes(input.category)
        ? input.category
        : "fact";
    const source: "agent" | "user" = input.source === "user" ? "user" : "agent";
    const now = Date.now();

    // Deduplicate case-insensitive exact match by refreshing category/timestamp
    const existing = this.db
      .prepare("SELECT id, created_at FROM memories WHERE lower(trim(content)) = lower(?) LIMIT 1")
      .get(clean) as { id: string; created_at: number } | undefined;

    if (existing) {
      this.db
        .prepare("UPDATE memories SET category = ?, content = ?, source = ?, updated_at = ? WHERE id = ?")
        .run(category, clean, source, now, existing.id);
      return {
        id: existing.id,
        category,
        content: clean,
        source,
        createdAt: existing.created_at,
        updatedAt: now,
      };
    }

    const id = `mem_${crypto.randomBytes(6).toString("hex")}`;
    this.db
      .prepare(
        `INSERT INTO memories (id, category, content, source, created_at, updated_at)
         VALUES (?, ?, ?, ?, ?, ?)`
      )
      .run(id, category, clean, source, now, now);

    return {
      id,
      category,
      content: clean,
      source,
      createdAt: now,
      updatedAt: now,
    };
  }

  deleteMemory(id: string): boolean {
    const res = this.db.prepare("DELETE FROM memories WHERE id = ?").run(id);
    return Number(res.changes) > 0;
  }

  // ---- Transparent Activity & Sentinel Audit Trail ----

  addActivity(input: {
    category: ActivityCategory;
    toolName: string;
    title: string;
    detail?: string;
    status?: ActivityStatus;
  }): ActivityLogRecord {
    const now = Date.now();
    const detail = (input.detail ?? "").trim().slice(0, 400);
    const status: ActivityStatus = input.status ?? "ok";
    const info = this.db
      .prepare(
        `INSERT INTO activity_log (category, tool_name, title, detail, status, created_at)
         VALUES (?, ?, ?, ?, ?, ?)`
      )
      .run(input.category, input.toolName, input.title.trim().slice(0, 140), detail, status, now);

    // Keep audit log bounded to the 300 most recent entries
    this.db
      .prepare(
        `DELETE FROM activity_log
         WHERE id NOT IN (SELECT id FROM activity_log ORDER BY id DESC LIMIT 300)`
      )
      .run();

    return {
      id: Number(info.lastInsertRowid),
      category: input.category,
      toolName: input.toolName,
      title: input.title.trim().slice(0, 140),
      detail,
      status,
      createdAt: now,
    };
  }

  listActivity(limit = 80): ActivityLogRecord[] {
    const rows = this.db
      .prepare(
        `SELECT id, category, tool_name, title, detail, status, created_at
         FROM activity_log
         ORDER BY id DESC
         LIMIT ?`
      )
      .all(Math.max(1, Math.min(limit, 300))) as Array<{
      id: number;
      category: string;
      tool_name: string;
      title: string;
      detail: string;
      status: string;
      created_at: number;
    }>;
    return rows.map((r) => ({
      id: r.id,
      category: r.category as ActivityCategory,
      toolName: r.tool_name,
      title: r.title,
      detail: r.detail,
      status: r.status as ActivityStatus,
      createdAt: r.created_at,
    }));
  }

  close(): void {
    this.db.close();
  }
}
