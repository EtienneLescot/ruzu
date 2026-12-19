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
  browser_url: string | null;
  takeover_requested: boolean;
  created_at: number;
}

export interface RoutineRecord {
  id: string;
  name: string;
  cron: string;
  prompt: string;
  enabled: boolean;
  last_run_at: number | null;
  last_status: string | null;
  created_at: number;
}

export interface PushTokenRecord {
  token: string;
  platform: string | null;
  updated_at: number;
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
        created_at INTEGER NOT NULL
      );

      CREATE TABLE IF NOT EXISTS push_tokens (
        token TEXT PRIMARY KEY,
        platform TEXT,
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
    browserUrl?: string | null;
    takeoverRequested?: boolean;
  }): ChatMessage {
    const threadId = input.threadId ?? "main";
    const now = Date.now();
    const images = input.images ?? [];
    const toolEvents = input.toolEvents ?? [];
    const takeover = input.takeoverRequested ? 1 : 0;

    const info = this.db
      .prepare(
        `INSERT INTO messages (thread_id, role, text, images_json, tool_events_json, browser_url, takeover_requested, created_at)
         VALUES (?, ?, ?, ?, ?, ?, ?, ?)`
      )
      .run(
        threadId,
        input.role,
        input.text,
        images.length ? JSON.stringify(images) : null,
        toolEvents.length ? JSON.stringify(toolEvents) : null,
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
      browser_url: input.browserUrl ?? null,
      takeover_requested: Boolean(takeover),
      created_at: now,
    };
  }

  listMessages(threadId = "main", limit = 200): ChatMessage[] {
    const rows = this.db
      .prepare(
        `SELECT id, thread_id, role, text, images_json, tool_events_json, browser_url, takeover_requested, created_at
         FROM messages WHERE thread_id = ? ORDER BY id DESC LIMIT ?`
      )
      .all(threadId, limit) as Array<{
      id: number;
      thread_id: string;
      role: "user" | "assistant" | "routine";
      text: string;
      images_json: string | null;
      tool_events_json: string | null;
      browser_url: string | null;
      takeover_requested: number;
      created_at: number;
    }>;

    return rows.reverse().map((r) => ({
      id: r.id,
      thread_id: r.thread_id,
      role: r.role,
      text: r.text,
      images: r.images_json ? (JSON.parse(r.images_json) as ImageAttachment[]) : [],
      tool_events: r.tool_events_json ? (JSON.parse(r.tool_events_json) as ToolEventRecord[]) : [],
      browser_url: r.browser_url,
      takeover_requested: Boolean(r.takeover_requested),
      created_at: r.created_at,
    }));
  }

  clearThread(threadId = "main"): void {
    this.db.prepare("DELETE FROM messages WHERE thread_id = ?").run(threadId);
    this.db.prepare("DELETE FROM sessions WHERE id = ?").run(threadId);
  }

  listRoutines(): RoutineRecord[] {
    const rows = this.db
      .prepare(
        "SELECT id, name, cron, prompt, enabled, last_run_at, last_status, created_at FROM routines ORDER BY created_at DESC"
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
    }>;
    return rows.map((r) => ({ ...r, enabled: Boolean(r.enabled) }));
  }

  getRoutine(id: string): RoutineRecord | null {
    const r = this.db
      .prepare(
        "SELECT id, name, cron, prompt, enabled, last_run_at, last_status, created_at FROM routines WHERE id = ?"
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
        }
      | undefined;
    return r ? { ...r, enabled: Boolean(r.enabled) } : null;
  }

  createRoutine(input: { id: string; name: string; cron: string; prompt: string; enabled?: boolean }): RoutineRecord {
    const now = Date.now();
    const enabled = input.enabled ?? true;
    this.db
      .prepare(
        `INSERT INTO routines (id, name, cron, prompt, enabled, created_at) VALUES (?, ?, ?, ?, ?, ?)`
      )
      .run(input.id, input.name, input.cron, input.prompt, enabled ? 1 : 0, now);
    return {
      id: input.id,
      name: input.name,
      cron: input.cron,
      prompt: input.prompt,
      enabled,
      last_run_at: null,
      last_status: null,
      created_at: now,
    };
  }

  updateRoutine(
    id: string,
    patch: Partial<{ name: string; cron: string; prompt: string; enabled: boolean; last_run_at: number; last_status: string }>
  ): RoutineRecord | null {
    const existing = this.getRoutine(id);
    if (!existing) return null;
    const next = {
      name: patch.name ?? existing.name,
      cron: patch.cron ?? existing.cron,
      prompt: patch.prompt ?? existing.prompt,
      enabled: patch.enabled ?? existing.enabled,
      last_run_at: patch.last_run_at ?? existing.last_run_at,
      last_status: patch.last_status ?? existing.last_status,
    };
    this.db
      .prepare(
        `UPDATE routines SET name = ?, cron = ?, prompt = ?, enabled = ?, last_run_at = ?, last_status = ? WHERE id = ?`
      )
      .run(
        next.name,
        next.cron,
        next.prompt,
        next.enabled ? 1 : 0,
        next.last_run_at,
        next.last_status,
        id
      );
    return { ...existing, ...next };
  }

  deleteRoutine(id: string): boolean {
    const res = this.db.prepare("DELETE FROM routines WHERE id = ?").run(id);
    return Number(res.changes) > 0;
  }

  upsertPushToken(token: string, platform?: string): void {
    this.db
      .prepare(
        `INSERT INTO push_tokens (token, platform, updated_at)
         VALUES (?, ?, ?)
         ON CONFLICT(token) DO UPDATE SET platform = excluded.platform, updated_at = excluded.updated_at`
      )
      .run(token, platform ?? null, Date.now());
  }

  deletePushToken(token: string): void {
    this.db.prepare("DELETE FROM push_tokens WHERE token = ?").run(token);
  }

  listPushTokenRecords(): PushTokenRecord[] {
    return this.db
      .prepare("SELECT token, platform, updated_at FROM push_tokens ORDER BY updated_at DESC")
      .all() as unknown as PushTokenRecord[];
  }

  listPushTokens(): string[] {
    const rows = this.db.prepare("SELECT token FROM push_tokens").all() as Array<{ token: string }>;
    return rows.map((r) => r.token);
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

  revokePairedDevice(id: string): boolean {
    const res = this.db
      .prepare("UPDATE paired_devices SET revoked_at = ? WHERE id = ? AND revoked_at IS NULL")
      .run(Date.now(), id);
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
