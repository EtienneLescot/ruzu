import { execFile } from "node:child_process";
import fs from "node:fs";
import path from "node:path";
import type { ConnectorSecretCipher } from "./connectors/crypto-store.js";
import type { HubDatabase } from "./db.js";

export type AcpEngineId = "agy" | "claude" | "codex" | "opencode";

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
}

export interface ResolvedEngineLaunch {
  id: AcpEngineId;
  command: string;
  args: string[];
}

export interface EngineInstallSpec {
  packageName: string;
  envKeyName: string;
}

/**
 * Strict allowlist of npm packages and environment variables per ACP engine.
 * Never accepts arbitrary package names or shell expressions.
 */
export const ENGINE_INSTALL_ALLOWLIST: Readonly<Partial<Record<AcpEngineId, EngineInstallSpec>>> = Object.freeze({
  claude: {
    packageName: "@zed-industries/claude-code-acp",
    envKeyName: "ANTHROPIC_API_KEY",
  },
  codex: {
    packageName: "@zed-industries/codex-acp",
    envKeyName: "OPENAI_API_KEY",
  },
  opencode: {
    packageName: "opencode-ai",
    envKeyName: "OPENROUTER_API_KEY",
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
        "/home/node/.local/bin/claude-code-acp",
        "/usr/local/bin/claude-code-acp",
        "/home/node/.local/bin/claude",
        "/usr/local/bin/claude",
      ].filter((v): v is string => Boolean(v)),
    candidateBins: ["claude-code-acp", "claude"],
    resolveArgs: (cmd) =>
      parseJsonArgsEnv(
        process.env.CLAUDE_ACP_ARGS,
        /claude-code-acp/i.test(cmd) ? [] : ["--acp"]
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
      "installable" | "installing" | "packageName" | "envKeyName" | "hasCredentials" | "credentialHint"
    >
  > & { launchArgs?: string[] };

export type EngineDetectorFn = () => DetectedEngineEntry[];

// ---- Encrypted Per-Engine API Key Storage ----

const ENGINE_CRED_META_PREFIX = "engine_cred:";

interface StoredEngineCredential {
  apiKey: string;
  updatedAt: number;
}

export function maskApiKey(raw: string): string {
  const clean = raw.trim();
  if (clean.length <= 4) return "••••";
  if (clean.length <= 8) return `••••${clean.slice(-2)}`;
  return `${clean.slice(0, 4)}…${clean.slice(-4)}`;
}

export function getEngineCredentialMeta(
  db: HubDatabase,
  cipher: ConnectorSecretCipher,
  engineId: AcpEngineId
): { hasCredentials: boolean; credentialHint: string | null } {
  const enc = db.getMeta(`${ENGINE_CRED_META_PREFIX}${engineId}`);
  if (!enc) return { hasCredentials: false, credentialHint: null };
  const decrypted = cipher.decryptJson<StoredEngineCredential>(enc);
  if (!decrypted?.apiKey) return { hasCredentials: false, credentialHint: null };
  return {
    hasCredentials: true,
    credentialHint: maskApiKey(decrypted.apiKey),
  };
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

export function deleteEngineCredential(db: HubDatabase, engineId: AcpEngineId): boolean {
  const key = `${ENGINE_CRED_META_PREFIX}${engineId}`;
  const existed = db.getMeta(key) !== null;
  db.deleteMeta(key);
  return existed;
}

export function getActiveEngineEnv(
  db: HubDatabase,
  cipher: ConnectorSecretCipher,
  engineId: AcpEngineId
): Record<string, string | undefined> {
  const env: Record<string, string | undefined> = {};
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
  if (!enc) return env;
  const decrypted = cipher.decryptJson<StoredEngineCredential>(enc);
  if (!decrypted?.apiKey) return env;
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
  installingIds?: ReadonlySet<AcpEngineId>;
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
    const credMeta =
      opts.db && opts.cipher
        ? getEngineCredentialMeta(opts.db, opts.cipher, base.id)
        : {
            hasCredentials: Boolean(base.hasCredentials),
            credentialHint: base.credentialHint ?? null,
          };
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
      hasCredentials: credMeta.hasCredentials,
      credentialHint: credMeta.credentialHint,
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
    await runner(
      "npm",
      ["install", "--prefix", enginesDir, "--no-audit", "--no-fund", spec.packageName],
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
