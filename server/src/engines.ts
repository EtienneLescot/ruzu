import { execFile, execFileSync, type ChildProcess } from "node:child_process";
import fs from "node:fs";
import os from "node:os";
import path from "node:path";
import type { ConnectorSecretCipher } from "./connectors/crypto-store.js";
import type { HubDatabase } from "./db.js";

export type AcpEngineId = "agy" | "claude" | "codex" | "opencode";
export type EngineAuthMethod = "oauth" | "api_key" | "none";

export interface AcpEngineInfo {
  id: AcpEngineId;
  name: string;
  command: string;
  installed: boolean;
  description: string;
  installable: boolean;
  installing: boolean;
  packageName: string | null;
  envKeyName: string | null;
  hasCredentials: boolean;
  credentialHint: string | null;
  authMethod: EngineAuthMethod;
  supportsOAuth: boolean;
  oauthLabel: string | null;
}

export interface ResolvedEngineLaunch {
  id: AcpEngineId;
  command: string;
  args: string[];
}

export interface EngineInstallSpec {
  packageName: string;
  envKeyName: string;
  legacyPackageName?: string;
}

export interface EngineOAuthSpec {
  supportsOAuth: boolean;
  oauthLabel: string | null;
  oauthHint: string | null;
}

export interface EngineConfigPaths {
  codexHome: string;
  claudeConfigDir: string;
  xdgDataHome: string;
  xdgConfigHome: string;
  codexAuthFile: string;
  claudeAuthFile: string;
  opencodeAuthFile: string;
}

/**
 * Strict allowlist of npm packages and environment variables per ACP engine.
 * Never accepts arbitrary package names or shell expressions.
 */
export const ENGINE_INSTALL_ALLOWLIST: Readonly<Partial<Record<AcpEngineId, EngineInstallSpec>>> = Object.freeze({
  claude: {
    packageName: "@agentclientprotocol/claude-agent-acp",
    envKeyName: "ANTHROPIC_API_KEY",
    legacyPackageName: "@zed-industries/claude-code-acp",
  },
  codex: {
    packageName: "@agentclientprotocol/codex-acp",
    envKeyName: "OPENAI_API_KEY",
    legacyPackageName: "@zed-industries/codex-acp",
  },
  opencode: {
    packageName: "opencode-ai",
    envKeyName: "OPENROUTER_API_KEY",
  },
});

export const ENGINE_OAUTH_META: Readonly<Record<AcpEngineId, EngineOAuthSpec>> = Object.freeze({
  codex: {
    supportsOAuth: true,
    oauthLabel: "ChatGPT (Plus / Pro)",
    oauthHint: "ChatGPT ✓",
  },
  claude: {
    supportsOAuth: true,
    oauthLabel: "Compte Claude",
    oauthHint: "Claude ✓",
  },
  agy: {
    supportsOAuth: true,
    oauthLabel: "Compte Google (AGY)",
    oauthHint: "Google ✓",
  },
  opencode: {
    supportsOAuth: false,
    oauthLabel: null,
    oauthHint: null,
  },
});

export type EngineExecFileFn = (
  file: string,
  args: readonly string[],
  options: { timeout: number; maxBuffer: number; shell?: false }
) => Promise<{ stdout: string; stderr: string }>;

interface EngineDefinition {
  id: AcpEngineId;
  name: string;
  canonicalCommand: string;
  description: string;
  candidatePaths: () => string[];
  candidateBins: string[];
  resolveArgs: (resolvedCommand: string) => string[];
}

function parseJsonArgsEnv(envVal: string | undefined, fallback: string[]): string[] {
  if (!envVal) return fallback;
  try {
    const parsed = JSON.parse(envVal);
    if (Array.isArray(parsed) && parsed.every((x) => typeof x === "string")) {
      return parsed;
    }
  } catch {
    // Ignore malformed env override
  }
  return fallback;
}

function isExecutableFile(filePath: string): boolean {
  try {
    const stat = fs.statSync(filePath);
    if (!stat.isFile()) return false;
    if (process.platform === "win32") return true;
    fs.accessSync(filePath, fs.constants.X_OK);
    return true;
  } catch {
    return false;
  }
}

function findBinInDir(dir: string, binName: string): string | null {
  if (!dir) return null;
  const exts =
    process.platform === "win32"
      ? (process.env.PATHEXT || ".EXE;.CMD;.BAT;.COM")
          .split(";")
          .map((e) => e.trim())
          .filter(Boolean)
      : [""];

  for (const ext of exts) {
    const hasExt = ext && binName.toLowerCase().endsWith(ext.toLowerCase());
    const candidate = path.join(dir, hasExt ? binName : `${binName}${ext}`);
    if (isExecutableFile(candidate)) {
      return candidate;
    }
  }
  // On Windows, npm also drops extensionless shims alongside .cmd; check exact name as fallback
  if (process.platform === "win32") {
    const exact = path.join(dir, binName);
    if (isExecutableFile(exact)) return exact;
  }
  return null;
}

function findInPath(binName: string): string | null {
  const rawPath = process.env.PATH || "";
  if (!rawPath) return null;
  const dirs = rawPath.split(path.delimiter).filter(Boolean);
  for (const dir of dirs) {
    const found = findBinInDir(dir, binName);
    if (found) return found;
  }
  return null;
}

export function getEnginesDir(dataDir?: string): string {
  const fromEnv = process.env.ENGINES_DIR?.trim();
  if (fromEnv) return fromEnv;
  const baseDataDir = dataDir || process.env.DATA_DIR || "/data";
  return path.join(baseDataDir, "engines");
}

export function getEngineConfigPaths(enginesDir: string): EngineConfigPaths {
  const codexHome = path.join(enginesDir, "codex-home");
  const claudeConfigDir = path.join(enginesDir, "claude-home");
  const xdgDataHome = path.join(enginesDir, "opencode-data");
  const xdgConfigHome = path.join(enginesDir, "xdg-config");
  return {
    codexHome,
    claudeConfigDir,
    xdgDataHome,
    xdgConfigHome,
    codexAuthFile: path.join(codexHome, "auth.json"),
    claudeAuthFile: path.join(claudeConfigDir, ".credentials.json"),
    opencodeAuthFile: path.join(xdgDataHome, "opencode", "auth.json"),
  };
}

function ensurePrivateDir(dirPath: string): void {
  try {
    fs.mkdirSync(dirPath, { recursive: true, mode: 0o700 });
    if (process.platform !== "win32") {
      fs.chmodSync(dirPath, 0o700);
    }
  } catch {
    // Non-fatal on read-only or restricted test environments
  }
}

export function ensureEngineConfigDirs(enginesDir: string): EngineConfigPaths {
  const paths = getEngineConfigPaths(enginesDir);
  ensurePrivateDir(enginesDir);
  ensurePrivateDir(paths.codexHome);
  ensurePrivateDir(paths.claudeConfigDir);
  ensurePrivateDir(paths.xdgDataHome);
  ensurePrivateDir(paths.xdgConfigHome);
  return paths;
}

const ENGINE_DEFINITIONS: EngineDefinition[] = [
  {
    id: "agy",
    name: "AGY (Antigravity)",
    canonicalCommand: "agy",
    description: "Moteur par défaut optimisé pour Ruzu (Google Antigravity ACP).",
    candidatePaths: () =>
      [process.env.AGY_COMMAND, "/home/node/.local/bin/agy", "/usr/local/bin/agy"].filter(
        (v): v is string => Boolean(v)
      ),
    candidateBins: ["agy"],
    resolveArgs: () =>
      parseJsonArgsEnv(process.env.AGY_ARGS, ["acp", "--sandbox", "--dangerously-skip-permissions"]),
  },
  {
    id: "claude",
    name: "Claude Code",
    canonicalCommand: "claude",
    description: "Agent Anthropic Claude Code connecté via protocole ACP.",
    candidatePaths: () =>
      [
        process.env.CLAUDE_ACP_COMMAND,
        "/home/node/.local/bin/claude-agent-acp",
        "/usr/local/bin/claude-agent-acp",
        "/home/node/.local/bin/claude-code-acp",
        "/usr/local/bin/claude-code-acp",
        "/home/node/.local/bin/claude",
        "/usr/local/bin/claude",
      ].filter((v): v is string => Boolean(v)),
    candidateBins: ["claude-agent-acp", "claude-code-acp", "claude"],
    resolveArgs: (cmd) =>
      parseJsonArgsEnv(
        process.env.CLAUDE_ACP_ARGS,
        /claude-(?:agent|code)-acp/i.test(cmd) ? [] : ["--acp"]
      ),
  },
  {
    id: "codex",
    name: "OpenAI Codex",
    canonicalCommand: "codex",
    description: "Agent OpenAI Codex CLI connecté via protocole ACP.",
    candidatePaths: () =>
      [
        process.env.CODEX_ACP_COMMAND,
        "/home/node/.local/bin/codex-acp",
        "/usr/local/bin/codex-acp",
        "/home/node/.local/bin/codex",
        "/usr/local/bin/codex",
      ].filter((v): v is string => Boolean(v)),
    candidateBins: ["codex-acp", "codex"],
    resolveArgs: (cmd) =>
      parseJsonArgsEnv(
        process.env.CODEX_ACP_ARGS,
        /codex-acp/i.test(cmd) ? [] : ["--acp"]
      ),
  },
  {
    id: "opencode",
    name: "OpenCode",
    canonicalCommand: "opencode",
    description: "Agent open-source multi-modèles OpenCode ACP.",
    candidatePaths: () =>
      [
        process.env.OPENCODE_ACP_COMMAND,
        "/home/node/.local/bin/opencode",
        "/usr/local/bin/opencode",
      ].filter((v): v is string => Boolean(v)),
    candidateBins: ["opencode"],
    resolveArgs: () => parseJsonArgsEnv(process.env.OPENCODE_ACP_ARGS, ["acp"]),
  },
];

export const VALID_ENGINE_IDS: ReadonlySet<string> = new Set(ENGINE_DEFINITIONS.map((e) => e.id));

export type DetectedEngineEntry = Pick<
  AcpEngineInfo,
  "id" | "name" | "command" | "installed" | "description"
> &
  Partial<
    Pick<
      AcpEngineInfo,
      | "installable"
      | "installing"
      | "packageName"
      | "envKeyName"
      | "hasCredentials"
      | "credentialHint"
      | "authMethod"
      | "supportsOAuth"
      | "oauthLabel"
    >
  > & { launchArgs?: string[] };

export type EngineDetectorFn = () => DetectedEngineEntry[];

// ---- Encrypted Per-Engine API Key & Persisted OAuth Session Detection ----

const ENGINE_CRED_META_PREFIX = "engine_cred:";

interface StoredEngineCredential {
  apiKey: string;
  updatedAt: number;
}

export interface EngineCredentialState {
  hasCredentials: boolean;
  authMethod: EngineAuthMethod;
  credentialHint: string | null;
}

export function maskApiKey(raw: string): string {
  const clean = raw.trim();
  if (clean.length <= 4) return "••••";
  if (clean.length <= 8) return `••••${clean.slice(-2)}`;
  return `${clean.slice(0, 4)}…${clean.slice(-4)}`;
}

function readJsonObjectSafe(filePath: string): Record<string, unknown> | null {
  try {
    const stat = fs.statSync(filePath);
    if (!stat.isFile() || stat.size < 2 || stat.size > 2 * 1024 * 1024) return null;
    const parsed = JSON.parse(fs.readFileSync(filePath, "utf8"));
    if (parsed && typeof parsed === "object" && !Array.isArray(parsed)) {
      return parsed as Record<string, unknown>;
    }
    return null;
  } catch {
    return null;
  }
}

function hasNonEmptyStringField(obj: Record<string, unknown>, keys: readonly string[]): string | null {
  for (const k of keys) {
    const val = obj[k];
    if (typeof val === "string" && val.trim().length > 0) {
      return val.trim();
    }
  }
  return null;
}

function migrateLegacyFileIfNeeded(legacyPath: string, persistentPath: string): void {
  try {
    if (fs.existsSync(persistentPath)) return;
    if (!fs.existsSync(legacyPath)) return;
    const stat = fs.statSync(legacyPath);
    if (!stat.isFile() || stat.size < 2) return;
    ensurePrivateDir(path.dirname(persistentPath));
    fs.copyFileSync(legacyPath, persistentPath);
    if (process.platform !== "win32") {
      fs.chmodSync(persistentPath, 0o600);
    }
  } catch {
    // Non-fatal: caller will still inspect legacyPath as fallback
  }
}

function inspectCodexAuthFile(filePath: string): EngineCredentialState | null {
  const json = readJsonObjectSafe(filePath);
  if (!json) return null;

  const tokensObj =
    json.tokens && typeof json.tokens === "object" && !Array.isArray(json.tokens)
      ? (json.tokens as Record<string, unknown>)
      : null;
  if (
    tokensObj &&
    hasNonEmptyStringField(tokensObj, ["access_token", "refresh_token", "id_token", "accessToken", "refreshToken"])
  ) {
    return {
      hasCredentials: true,
      authMethod: "oauth",
      credentialHint: ENGINE_OAUTH_META.codex.oauthHint,
    };
  }

  if (hasNonEmptyStringField(json, ["access_token", "refresh_token", "id_token", "accessToken", "refreshToken"])) {
    return {
      hasCredentials: true,
      authMethod: "oauth",
      credentialHint: ENGINE_OAUTH_META.codex.oauthHint,
    };
  }

  const fileApiKey = hasNonEmptyStringField(json, ["OPENAI_API_KEY", "api_key", "apiKey"]);
  if (fileApiKey) {
    return {
      hasCredentials: true,
      authMethod: "api_key",
      credentialHint: maskApiKey(fileApiKey),
    };
  }
  return null;
}

function inspectClaudeAuthFile(filePath: string): EngineCredentialState | null {
  const json = readJsonObjectSafe(filePath);
  if (!json) return null;

  const oauthObj =
    json.claudeAiOauth && typeof json.claudeAiOauth === "object" && !Array.isArray(json.claudeAiOauth)
      ? (json.claudeAiOauth as Record<string, unknown>)
      : json.oauthAccount && typeof json.oauthAccount === "object" && !Array.isArray(json.oauthAccount)
        ? (json.oauthAccount as Record<string, unknown>)
        : null;
  if (
    oauthObj &&
    hasNonEmptyStringField(oauthObj, [
      "accessToken",
      "refreshToken",
      "access_token",
      "refresh_token",
      "accountUuid",
      "emailAddress",
    ])
  ) {
    return {
      hasCredentials: true,
      authMethod: "oauth",
      credentialHint: ENGINE_OAUTH_META.claude.oauthHint,
    };
  }

  if (hasNonEmptyStringField(json, ["accessToken", "refreshToken", "access_token", "refresh_token", "token"])) {
    return {
      hasCredentials: true,
      authMethod: "oauth",
      credentialHint: ENGINE_OAUTH_META.claude.oauthHint,
    };
  }

  const apiKey = hasNonEmptyStringField(json, ["ANTHROPIC_API_KEY", "apiKey", "api_key"]);
  if (apiKey) {
    return {
      hasCredentials: true,
      authMethod: "api_key",
      credentialHint: maskApiKey(apiKey),
    };
  }
  return null;
}

function inspectOpencodeAuthFile(filePath: string): EngineCredentialState | null {
  const json = readJsonObjectSafe(filePath);
  if (!json) return null;
  for (const val of Object.values(json)) {
    if (typeof val === "string" && val.trim().length > 0) {
      return {
        hasCredentials: true,
        authMethod: "api_key",
        credentialHint: maskApiKey(val),
      };
    }
    if (val && typeof val === "object" && !Array.isArray(val)) {
      const rec = val as Record<string, unknown>;
      const type = typeof rec.type === "string" ? rec.type.toLowerCase() : "";
      if (type === "oauth" && hasNonEmptyStringField(rec, ["access", "refresh", "access_token", "accessToken"])) {
        return {
          hasCredentials: true,
          authMethod: "oauth",
          credentialHint: "OpenCode ✓",
        };
      }
      const key = hasNonEmptyStringField(rec, ["key", "apiKey", "api_key", "token"]);
      if (key) {
        return {
          hasCredentials: true,
          authMethod: "api_key",
          credentialHint: maskApiKey(key),
        };
      }
    }
  }
  return null;
}

function hasAnyValidJsonAuthInDir(dirPath: string): boolean {
  try {
    if (!fs.existsSync(dirPath)) return false;
    const entries = fs.readdirSync(dirPath, { withFileTypes: true });
    for (const entry of entries) {
      if (!entry.isFile() || !entry.name.toLowerCase().endsWith(".json")) continue;
      if (/mcp_config|settings|preferences/i.test(entry.name)) continue;
      const obj = readJsonObjectSafe(path.join(dirPath, entry.name));
      if (!obj) continue;
      if (
        hasNonEmptyStringField(obj, [
          "access_token",
          "refresh_token",
          "id_token",
          "accessToken",
          "refreshToken",
          "token",
          "active",
          "email",
        ]) ||
        (obj.tokens && typeof obj.tokens === "object")
      ) {
        return true;
      }
    }
  } catch {
    return false;
  }
  return false;
}

function isNonEmptyFile(filePath: string): boolean {
  try {
    const stat = fs.statSync(filePath);
    return stat.isFile() && stat.size > 0;
  } catch {
    return false;
  }
}

function inspectAgyPersistedAuth(homeDir: string, cachedAgySignedIn?: boolean | null): EngineCredentialState {
  const agyCliDir = path.join(homeDir, ".gemini", "antigravity-cli");
  if (
    isNonEmptyFile(path.join(agyCliDir, "antigravity-oauth-token-unified")) ||
    isNonEmptyFile(path.join(agyCliDir, "antigravity-oauth-token-unified-session"))
  ) {
    return {
      hasCredentials: true,
      authMethod: "oauth",
      credentialHint: ENGINE_OAUTH_META.agy.oauthHint,
    };
  }

  const oauthCredsPath = path.join(homeDir, ".gemini", "oauth_creds.json");
  const oauthJson = readJsonObjectSafe(oauthCredsPath);
  if (
    oauthJson &&
    hasNonEmptyStringField(oauthJson, ["access_token", "refresh_token", "id_token", "accessToken", "refreshToken"])
  ) {
    return {
      hasCredentials: true,
      authMethod: "oauth",
      credentialHint: ENGINE_OAUTH_META.agy.oauthHint,
    };
  }

  const googleAccountsPath = path.join(homeDir, ".gemini", "google_accounts.json");
  const googleAccounts = readJsonObjectSafe(googleAccountsPath);
  if (googleAccounts && hasNonEmptyStringField(googleAccounts, ["active"])) {
    return {
      hasCredentials: true,
      authMethod: "oauth",
      credentialHint: ENGINE_OAUTH_META.agy.oauthHint,
    };
  }

  if (
    hasAnyValidJsonAuthInDir(path.join(homeDir, ".gemini", "antigravity-cli")) ||
    hasAnyValidJsonAuthInDir(path.join(homeDir, ".config", "antigravity"))
  ) {
    return {
      hasCredentials: true,
      authMethod: "oauth",
      credentialHint: ENGINE_OAUTH_META.agy.oauthHint,
    };
  }

  if (cachedAgySignedIn === true) {
    return {
      hasCredentials: true,
      authMethod: "oauth",
      credentialHint: ENGINE_OAUTH_META.agy.oauthHint,
    };
  }

  return { hasCredentials: false, authMethod: "none", credentialHint: null };
}

/**
 * Probes `agy login --status` asynchronously without blocking request handlers.
 * Returns `true` if signed in, `false` if explicitly unauthenticated, or `null` if indeterminate.
 */
export async function probeAgyLoginStatus(opts?: {
  command?: string;
  enginesDir?: string;
  execFileImpl?: EngineExecFileFn;
}): Promise<boolean | null> {
  const launch = resolveAcpEngineLaunch("agy", {
    defaultAgyCommand: opts?.command,
    enginesDir: opts?.enginesDir,
  });
  const runner = opts?.execFileImpl ?? defaultExecFile;
  try {
    const res = await runner(launch.command, ["login", "--status"], {
      timeout: 5_000,
      maxBuffer: 256 * 1024,
      shell: false,
    });
    const combined = `${res.stdout}\n${res.stderr}`.toLowerCase();
    if (/not\s+logged\s+in|not\s+authenticated|logged\s+out|unauthenticated|no\s+credentials/.test(combined)) {
      return false;
    }
    return true;
  } catch (err) {
    const msg = err instanceof Error ? err.message.toLowerCase() : String(err).toLowerCase();
    if (/not\s+logged\s+in|not\s+authenticated|logged\s+out|unauthenticated/.test(msg)) {
      return false;
    }
    return null;
  }
}

function inspectClaudePersistedAuth(cfgPaths: EngineConfigPaths, homeDir: string): EngineCredentialState {
  const altPersistent = path.join(cfgPaths.claudeConfigDir, "credentials.json");
  const legacyDot = path.join(homeDir, ".claude", ".credentials.json");
  const legacyAlt = path.join(homeDir, ".claude", "credentials.json");
  migrateLegacyFileIfNeeded(legacyDot, cfgPaths.claudeAuthFile);
  if (!fs.existsSync(cfgPaths.claudeAuthFile) && !fs.existsSync(altPersistent)) {
    migrateLegacyFileIfNeeded(legacyAlt, altPersistent);
  }
  for (const candidate of [cfgPaths.claudeAuthFile, altPersistent, legacyDot, legacyAlt]) {
    const found = inspectClaudeAuthFile(candidate);
    if (found) return found;
  }
  return { hasCredentials: false, authMethod: "none", credentialHint: null };
}

export function getEngineCredentialMeta(
  db: HubDatabase,
  cipher: ConnectorSecretCipher,
  engineId: AcpEngineId,
  opts?: {
    enginesDir?: string;
    homeDir?: string;
    cachedAgySignedIn?: boolean | null;
    invalidatedAuthIds?: ReadonlySet<AcpEngineId>;
  }
): EngineCredentialState {
  // 1. Encrypted API key in Hub SQLite takes precedence for API-key-capable engines
  const enc = db.getMeta(`${ENGINE_CRED_META_PREFIX}${engineId}`);
  if (enc) {
    const decrypted = cipher.decryptJson<StoredEngineCredential>(enc);
    if (decrypted?.apiKey) {
      return {
        hasCredentials: true,
        authMethod: "api_key",
        credentialHint: maskApiKey(decrypted.apiKey),
      };
    }
  }

  // If runtime explicitly flagged this engine's OAuth session as expired/revoked, report unauthenticated
  if (opts?.invalidatedAuthIds?.has(engineId)) {
    return { hasCredentials: false, authMethod: "none", credentialHint: null };
  }

  const enginesDir = opts?.enginesDir ?? getEnginesDir();
  const homeDir = opts?.homeDir ?? os.homedir();
  const cfgPaths = getEngineConfigPaths(enginesDir);

  if (engineId === "codex") {
    const legacyCodexAuth = path.join(homeDir, ".codex", "auth.json");
    migrateLegacyFileIfNeeded(legacyCodexAuth, cfgPaths.codexAuthFile);
    const fromPersistent = inspectCodexAuthFile(cfgPaths.codexAuthFile);
    if (fromPersistent) return fromPersistent;
    const fromLegacy = inspectCodexAuthFile(legacyCodexAuth);
    if (fromLegacy) return fromLegacy;
    return { hasCredentials: false, authMethod: "none", credentialHint: null };
  }

  if (engineId === "claude") {
    return inspectClaudePersistedAuth(cfgPaths, homeDir);
  }

  if (engineId === "opencode") {
    const legacyOpencodeAuth = path.join(homeDir, ".local", "share", "opencode", "auth.json");
    migrateLegacyFileIfNeeded(legacyOpencodeAuth, cfgPaths.opencodeAuthFile);
    const fromPersistent = inspectOpencodeAuthFile(cfgPaths.opencodeAuthFile);
    if (fromPersistent) return fromPersistent;
    const fromLegacy = inspectOpencodeAuthFile(legacyOpencodeAuth);
    if (fromLegacy) return fromLegacy;
    return { hasCredentials: false, authMethod: "none", credentialHint: null };
  }

  if (engineId === "agy") {
    return inspectAgyPersistedAuth(homeDir, opts?.cachedAgySignedIn);
  }

  return { hasCredentials: false, authMethod: "none", credentialHint: null };
}

export function saveEngineCredential(
  db: HubDatabase,
  cipher: ConnectorSecretCipher,
  engineId: AcpEngineId,
  apiKey: string
): { envKeyName: string; hasCredentials: boolean; credentialHint: string } {
  const spec = ENGINE_INSTALL_ALLOWLIST[engineId];
  if (!spec) {
    throw new Error(`Le moteur '${engineId}' ne nécessite pas de clé API.`);
  }
  const cleanKey = (apiKey || "").trim();
  if (!cleanKey || cleanKey.length > 512 || /[\r\n\0]/.test(cleanKey)) {
    throw new Error("Clé API invalide.");
  }
  const encrypted = cipher.encryptJson({ apiKey: cleanKey, updatedAt: Date.now() });
  db.setMeta(`${ENGINE_CRED_META_PREFIX}${engineId}`, encrypted);
  return {
    envKeyName: spec.envKeyName,
    hasCredentials: true,
    credentialHint: maskApiKey(cleanKey),
  };
}

function unlinkSafe(filePath: string): boolean {
  try {
    if (fs.existsSync(filePath)) {
      fs.unlinkSync(filePath);
      return true;
    }
  } catch {
    // Non-fatal
  }
  return false;
}

export function deleteEngineCredential(
  db: HubDatabase,
  engineId: AcpEngineId,
  opts?: { enginesDir?: string; homeDir?: string; deleteOAuthFiles?: boolean }
): boolean {
  const key = `${ENGINE_CRED_META_PREFIX}${engineId}`;
  let removed = db.getMeta(key) !== null;
  db.deleteMeta(key);

  if (opts?.deleteOAuthFiles === false) {
    return removed;
  }

  const enginesDir = opts?.enginesDir ?? getEnginesDir();
  const cfgPaths = getEngineConfigPaths(enginesDir);
  const homeDir = opts?.homeDir;

  if (engineId === "codex") {
    if (unlinkSafe(cfgPaths.codexAuthFile)) removed = true;
    if (homeDir && unlinkSafe(path.join(homeDir, ".codex", "auth.json"))) removed = true;
  } else if (engineId === "claude") {
    if (unlinkSafe(cfgPaths.claudeAuthFile)) removed = true;
    if (unlinkSafe(path.join(cfgPaths.claudeConfigDir, "credentials.json"))) removed = true;
    if (homeDir && unlinkSafe(path.join(homeDir, ".claude", ".credentials.json"))) removed = true;
    if (homeDir && unlinkSafe(path.join(homeDir, ".claude", "credentials.json"))) removed = true;
  } else if (engineId === "opencode") {
    if (unlinkSafe(cfgPaths.opencodeAuthFile)) removed = true;
    if (homeDir && unlinkSafe(path.join(homeDir, ".local", "share", "opencode", "auth.json"))) removed = true;
  } else if (engineId === "agy" && homeDir) {
    if (unlinkSafe(path.join(homeDir, ".gemini", "oauth_creds.json"))) removed = true;
    if (unlinkSafe(path.join(homeDir, ".gemini", "antigravity-cli", "antigravity-oauth-token-unified"))) removed = true;
    if (unlinkSafe(path.join(homeDir, ".gemini", "antigravity-cli", "antigravity-oauth-token-unified-session"))) {
      removed = true;
    }
  }

  return removed;
}

export function getActiveEngineEnv(
  db: HubDatabase,
  cipher: ConnectorSecretCipher,
  engineId: AcpEngineId,
  enginesDir?: string
): Record<string, string | undefined> {
  const resolvedEnginesDir = enginesDir ?? getEnginesDir();
  const cfgPaths = ensureEngineConfigDirs(resolvedEnginesDir);

  const env: Record<string, string | undefined> = {
    CODEX_HOME: cfgPaths.codexHome,
    CLAUDE_CONFIG_DIR: cfgPaths.claudeConfigDir,
    XDG_DATA_HOME: cfgPaths.xdgDataHome,
    XDG_CONFIG_HOME: cfgPaths.xdgConfigHome,
  };

  for (const [id, spec] of Object.entries(ENGINE_INSTALL_ALLOWLIST)) {
    if (!spec) continue;
    if (id !== engineId) {
      // Explicitly strip other engines' API keys from the spawned ACP child process
      env[spec.envKeyName] = undefined;
    }
  }
  const activeSpec = ENGINE_INSTALL_ALLOWLIST[engineId];
  if (!activeSpec) return env;
  const enc = db.getMeta(`${ENGINE_CRED_META_PREFIX}${engineId}`);
  if (!enc) {
    // Strip stale ambient key when engine has no stored key so OAuth sessions work cleanly
    env[activeSpec.envKeyName] = undefined;
    return env;
  }
  const decrypted = cipher.decryptJson<StoredEngineCredential>(enc);
  if (!decrypted?.apiKey) {
    env[activeSpec.envKeyName] = undefined;
    return env;
  }
  env[activeSpec.envKeyName] = decrypted.apiKey;
  return env;
}

// ---- Binary Resolution & Detection ----

function resolveBinaryForDefinition(
  def: EngineDefinition,
  enginesDir: string
): { command: string; installed: boolean } {
  for (const explicit of def.candidatePaths()) {
    if (path.isAbsolute(explicit)) {
      if (isExecutableFile(explicit)) {
        return { command: explicit, installed: true };
      }
    } else {
      const found = findInPath(explicit);
      if (found) return { command: found, installed: true };
    }
  }
  // Check persistent `/data/engines/node_modules/.bin` before system PATH
  const enginesBinDir = path.join(enginesDir, "node_modules", ".bin");
  for (const bin of def.candidateBins) {
    const foundLocal = findBinInDir(enginesBinDir, bin);
    if (foundLocal) return { command: foundLocal, installed: true };
  }
  for (const bin of def.candidateBins) {
    const found = findInPath(bin);
    if (found) return { command: found, installed: true };
  }
  return { command: def.canonicalCommand, installed: false };
}

export interface DetectEnginesOptions {
  customDetector?: EngineDetectorFn;
  enginesDir?: string;
  homeDir?: string;
  installingIds?: ReadonlySet<AcpEngineId>;
  invalidatedAuthIds?: ReadonlySet<AcpEngineId>;
  cachedAgySignedIn?: boolean | null;
  db?: HubDatabase;
  cipher?: ConnectorSecretCipher;
}

export function detectAcpEngines(
  optsOrDetector?: EngineDetectorFn | DetectEnginesOptions
): AcpEngineInfo[] {
  const opts: DetectEnginesOptions =
    typeof optsOrDetector === "function" ? { customDetector: optsOrDetector } : (optsOrDetector ?? {});
  const enginesDir = opts.enginesDir ?? getEnginesDir();
  const installingIds = opts.installingIds ?? new Set<AcpEngineId>();

  const enrich = (base: DetectedEngineEntry): AcpEngineInfo => {
    const spec = ENGINE_INSTALL_ALLOWLIST[base.id];
    const oauthSpec = ENGINE_OAUTH_META[base.id];

    let credState: EngineCredentialState;
    if (opts.db && opts.cipher) {
      credState = getEngineCredentialMeta(opts.db, opts.cipher, base.id, {
        enginesDir,
        homeDir: opts.homeDir,
        cachedAgySignedIn: opts.cachedAgySignedIn,
        invalidatedAuthIds: opts.invalidatedAuthIds,
      });
      // In customDetector test harnesses, honor explicit mock credentials and allow mocked `agy` default
      if (opts.customDetector) {
        if (base.hasCredentials !== undefined && !credState.hasCredentials && !opts.invalidatedAuthIds?.has(base.id)) {
          credState = {
            hasCredentials: base.hasCredentials,
            authMethod: base.authMethod ?? (base.hasCredentials ? "oauth" : "none"),
            credentialHint:
              base.credentialHint !== undefined
                ? base.credentialHint
                : base.hasCredentials
                  ? oauthSpec.oauthHint
                  : null,
          };
        } else if (
          base.id === "agy" &&
          base.hasCredentials === undefined &&
          !credState.hasCredentials &&
          !opts.invalidatedAuthIds?.has("agy")
        ) {
          credState = {
            hasCredentials: true,
            authMethod: "oauth",
            credentialHint: oauthSpec.oauthHint,
          };
        }
      }
    } else {
      const hasCreds = Boolean(base.hasCredentials);
      credState = {
        hasCredentials: hasCreds,
        authMethod: base.authMethod ?? (hasCreds ? "oauth" : "none"),
        credentialHint: base.credentialHint ?? (hasCreds ? oauthSpec.oauthHint : null),
      };
    }

    return {
      id: base.id,
      name: base.name,
      command: base.command,
      installed: base.installed,
      description: base.description,
      installable: base.installable ?? Boolean(spec),
      installing: base.installing ?? installingIds.has(base.id),
      packageName: base.packageName !== undefined ? base.packageName : (spec?.packageName ?? null),
      envKeyName: base.envKeyName !== undefined ? base.envKeyName : (spec?.envKeyName ?? null),
      hasCredentials: credState.hasCredentials,
      credentialHint: credState.credentialHint,
      authMethod: credState.authMethod,
      supportsOAuth: base.supportsOAuth ?? oauthSpec.supportsOAuth,
      oauthLabel: base.oauthLabel !== undefined ? base.oauthLabel : oauthSpec.oauthLabel,
    };
  };

  if (opts.customDetector) {
    return opts.customDetector().map(enrich);
  }

  return ENGINE_DEFINITIONS.map((def) => {
    const { command, installed } = resolveBinaryForDefinition(def, enginesDir);
    return enrich({
      id: def.id,
      name: def.name,
      command,
      installed,
      description: def.description,
    });
  });
}

export function resolveAcpEngineLaunch(
  engineId: AcpEngineId,
  opts?: {
    customDetector?: EngineDetectorFn;
    defaultAgyCommand?: string;
    defaultAgyArgs?: string[];
    enginesDir?: string;
  }
): ResolvedEngineLaunch {
  if (opts?.customDetector) {
    const found = opts.customDetector().find((e) => e.id === engineId);
    if (found) {
      const def = ENGINE_DEFINITIONS.find((d) => d.id === engineId)!;
      if (engineId === "agy" && opts.defaultAgyCommand) {
        return {
          id: "agy",
          command: opts.defaultAgyCommand,
          args: opts.defaultAgyArgs ?? def.resolveArgs(opts.defaultAgyCommand),
        };
      }
      return {
        id: engineId,
        command: found.command,
        args: found.launchArgs ?? def.resolveArgs(found.command),
      };
    }
  }

  const def = ENGINE_DEFINITIONS.find((d) => d.id === engineId) ?? ENGINE_DEFINITIONS[0];
  if (def.id === "agy" && opts?.defaultAgyCommand) {
    return {
      id: "agy",
      command: opts.defaultAgyCommand,
      args: opts.defaultAgyArgs ?? def.resolveArgs(opts.defaultAgyCommand),
    };
  }
  const enginesDir = opts?.enginesDir ?? getEnginesDir();
  const { command } = resolveBinaryForDefinition(def, enginesDir);
  const effectiveCmd =
    def.id === "agy" && !command.includes(path.sep)
      ? process.env.AGY_COMMAND || "/home/node/.local/bin/agy"
      : command;
  return {
    id: def.id,
    command: effectiveCmd,
    args: def.resolveArgs(effectiveCmd),
  };
}

// ---- Safe Allowlisted Engine Installer (ZERO shell execution) ----

function defaultExecFile(
  file: string,
  args: readonly string[],
  options: { timeout: number; maxBuffer: number; shell?: false }
): Promise<{ stdout: string; stderr: string }> {
  return new Promise((resolve, reject) => {
    execFile(file, args, { ...options, shell: false }, (err, stdout, stderr) => {
      if (err) {
        reject(new Error(stderr?.trim() || err.message || "npm install failed"));
        return;
      }
      resolve({ stdout: String(stdout ?? ""), stderr: String(stderr ?? "") });
    });
  });
}

function hasLegacyPackageInstalled(enginesDir: string, legacyPackageName: string): boolean {
  const pkgDir = path.join(enginesDir, "node_modules", ...legacyPackageName.split("/"));
  if (fs.existsSync(pkgDir)) return true;
  const manifest = readJsonObjectSafe(path.join(enginesDir, "package.json"));
  if (!manifest) return false;
  for (const field of ["dependencies", "optionalDependencies", "devDependencies"]) {
    const section = manifest[field];
    if (section && typeof section === "object" && !Array.isArray(section)) {
      if (Object.prototype.hasOwnProperty.call(section, legacyPackageName)) {
        return true;
      }
    }
  }
  return false;
}

export async function installAcpEngine(
  engineId: string,
  opts?: {
    enginesDir?: string;
    execFileImpl?: EngineExecFileFn;
    installingLocks?: Set<AcpEngineId>;
  }
): Promise<{ engineId: AcpEngineId; packageName: string; enginesDir: string }> {
  const cleanId = (engineId || "").trim().toLowerCase() as AcpEngineId;
  const spec = ENGINE_INSTALL_ALLOWLIST[cleanId];
  if (!spec) {
    throw new Error(`Le moteur '${engineId}' n'est pas dans la liste autorisée d'installation.`);
  }

  const locks = opts?.installingLocks;
  if (locks?.has(cleanId)) {
    const err = new Error(`Installation de '${cleanId}' déjà en cours.`) as Error & { code?: string };
    err.code = "ALREADY_INSTALLING";
    throw err;
  }

  const enginesDir = opts?.enginesDir ?? getEnginesDir();
  fs.mkdirSync(enginesDir, { recursive: true });

  locks?.add(cleanId);
  try {
    const runner = opts?.execFileImpl ?? defaultExecFile;
    if (spec.legacyPackageName && hasLegacyPackageInstalled(enginesDir, spec.legacyPackageName)) {
      try {
        await runner(
          "npm",
          ["uninstall", "--prefix", enginesDir, "--no-audit", "--no-fund", spec.legacyPackageName],
          {
            timeout: 2 * 60_000,
            maxBuffer: 4 * 1024 * 1024,
            shell: false,
          }
        );
      } catch {
        try {
          fs.rmSync(
            path.join(enginesDir, "node_modules", ...spec.legacyPackageName.split("/")),
            { recursive: true, force: true }
          );
        } catch {
          // Ignore fallback cleanup failure and proceed with install
        }
      }
    }
    await runner(
      "npm",
      ["install", "--prefix", enginesDir, "--no-audit", "--no-fund", `${spec.packageName}@latest`],
      {
        timeout: 5 * 60_000,
        maxBuffer: 4 * 1024 * 1024,
        shell: false,
      }
    );
    return { engineId: cleanId, packageName: spec.packageName, enginesDir };
  } finally {
    locks?.delete(cleanId);
  }
}

export function inspectPersistedEngineOAuth(
  engineId: AcpEngineId,
  enginesDir: string,
  homeDir = os.homedir()
): EngineCredentialState {
  const cfgPaths = getEngineConfigPaths(enginesDir);

  if (engineId === "codex") {
    const legacyCodexAuth = path.join(homeDir, ".codex", "auth.json");
    migrateLegacyFileIfNeeded(legacyCodexAuth, cfgPaths.codexAuthFile);
    const fromPersistent = inspectCodexAuthFile(cfgPaths.codexAuthFile);
    if (fromPersistent) return fromPersistent;
    const fromLegacy = inspectCodexAuthFile(legacyCodexAuth);
    if (fromLegacy) return fromLegacy;
    return { hasCredentials: false, authMethod: "none", credentialHint: null };
  }

  if (engineId === "claude") {
    return inspectClaudePersistedAuth(cfgPaths, homeDir);
  }

  if (engineId === "opencode") {
    const legacyOpencodeAuth = path.join(homeDir, ".local", "share", "opencode", "auth.json");
    migrateLegacyFileIfNeeded(legacyOpencodeAuth, cfgPaths.opencodeAuthFile);
    const fromPersistent = inspectOpencodeAuthFile(cfgPaths.opencodeAuthFile);
    if (fromPersistent) return fromPersistent;
    const fromLegacy = inspectOpencodeAuthFile(legacyOpencodeAuth);
    if (fromLegacy) return fromLegacy;
    return { hasCredentials: false, authMethod: "none", credentialHint: null };
  }

  if (engineId === "agy") {
    return inspectAgyPersistedAuth(homeDir);
  }

  return { hasCredentials: false, authMethod: "none", credentialHint: null };
}

function fileStatSignature(filePath: string): string {
  try {
    const stat = fs.statSync(filePath);
    if (!stat.isFile()) return "absent";
    return `${stat.mtimeMs}:${stat.size}`;
  } catch {
    return "absent";
  }
}

export function getPersistedAuthFileSignature(
  engineId: AcpEngineId,
  enginesDir: string,
  homeDir = os.homedir()
): string {
  const cfgPaths = getEngineConfigPaths(enginesDir);
  if (engineId === "codex") {
    return `${fileStatSignature(cfgPaths.codexAuthFile)}|${fileStatSignature(path.join(homeDir, ".codex", "auth.json"))}`;
  }
  if (engineId === "claude") {
    return [
      fileStatSignature(cfgPaths.claudeAuthFile),
      fileStatSignature(path.join(cfgPaths.claudeConfigDir, "credentials.json")),
      fileStatSignature(path.join(homeDir, ".claude", ".credentials.json")),
      fileStatSignature(path.join(homeDir, ".claude", "credentials.json")),
    ].join("|");
  }
  if (engineId === "opencode") {
    return `${fileStatSignature(cfgPaths.opencodeAuthFile)}|${fileStatSignature(path.join(homeDir, ".local", "share", "opencode", "auth.json"))}`;
  }
  if (engineId === "agy") {
    const agyDir = path.join(homeDir, ".gemini", "antigravity-cli");
    return [
      fileStatSignature(path.join(agyDir, "antigravity-oauth-token-unified")),
      fileStatSignature(path.join(agyDir, "antigravity-oauth-token-unified-session")),
      fileStatSignature(path.join(homeDir, ".gemini", "oauth_creds.json")),
      fileStatSignature(path.join(homeDir, ".gemini", "google_accounts.json")),
    ].join("|");
  }
  return "absent";
}

/**
 * Terminates a spawned child AND its entire descendant process group (critical for
 * npm bin wrappers such as `codex-acp` that spawn a native Rust child binary).
 * Callers MUST spawn with `detached: process.platform !== "win32"` on POSIX so
 * `-proc.pid` targets only the child's own process group and never the parent Hub.
 */
export function killProcessTree(proc: ChildProcess | null | undefined, sigkillAfterMs = 1_500): void {
  if (!proc) return;
  try {
    proc.stdin?.end();
  } catch {
    // Ignore
  }
  const pid = proc.pid;

  if (process.platform === "win32") {
    if (proc.exitCode !== null) return;
    if (typeof pid === "number" && pid > 0) {
      try {
        execFileSync("taskkill", ["/pid", String(pid), "/T", "/F"], {
          shell: false,
          timeout: 3_000,
          stdio: "ignore",
        });
      } catch {
        if (proc.exitCode === null && !proc.killed) {
          try {
            proc.kill("SIGKILL");
          } catch {
            // Ignore
          }
        }
      }
    } else if (!proc.killed) {
      try {
        proc.kill("SIGTERM");
      } catch {
        // Ignore
      }
    }
    return;
  }

  // POSIX: send SIGTERM to the entire process group (-pid), then escalate to SIGKILL after 1.5s
  if (typeof pid === "number" && pid > 0) {
    let signaledGroup = false;
    try {
      process.kill(-pid, "SIGTERM");
      signaledGroup = true;
    } catch {
      if (proc.exitCode === null && !proc.killed) {
        try {
          proc.kill("SIGTERM");
        } catch {
          // Ignore
        }
      }
    }
    if (signaledGroup || proc.exitCode === null) {
      const escalate = setTimeout(() => {
        if (signaledGroup) {
          try {
            process.kill(-pid, "SIGKILL");
          } catch {
            // Process group already gone (ESRCH)
          }
        }
        if (proc.exitCode === null) {
          try {
            proc.kill("SIGKILL");
          } catch {
            // Ignore
          }
        }
      }, sigkillAfterMs);
      escalate.unref?.();
    }
  } else if (proc.exitCode === null && !proc.killed) {
    try {
      proc.kill("SIGTERM");
    } catch {
      // Ignore
    }
  }
}

export const ACP_AUTH_ERROR_RE =
  /authentication\s+required|not\s+authenticated|unauthenticated|unauthorized|invalid[\s_-]*api[\s_-]*key|missing[\s_-]*api[\s_-]*key|login\s+required|please\s+log\s*in|sign\s*in\s+required/i;

export function isAcpAuthError(message: string): boolean {
  return ACP_AUTH_ERROR_RE.test(message || "");
}
