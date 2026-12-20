import { execFile } from "node:child_process";
import fs from "node:fs";
import os from "node:os";
import path from "node:path";
import type { HubDatabase } from "../db.js";
import {
  detectAcpEngines,
  resolveAcpEngineLaunch,
  VALID_ENGINE_IDS,
  type AcpEngineId,
  type EngineDetectorFn,
  type EngineExecFileFn,
} from "../engines.js";
import type { ConnectorSecretCipher } from "./crypto-store.js";
import { assertSafePublicUrl, slugifyRemoteMcpName } from "./remote-mcp.js";

export interface EnginePluginEntry {
  engineId: AcpEngineId;
  name: string;
  enabled: boolean;
  version?: string;
  description?: string;
  source?: string;
}

export interface EngineMcpEntry {
  engineId: AcpEngineId;
  name: string;
  transport: "http" | "stdio";
  url?: string;
  command?: string;
  args?: string[];
  hasEnv?: boolean;
  bridgeable: boolean;
  alreadyShared: boolean;
  sharedConnectorId?: string;
}

export interface EngineGatewayInventory {
  engineId: AcpEngineId;
  engineName: string;
  installed: boolean;
  active: boolean;
  hasCredentials: boolean;
  supportsPluginCli: boolean;
  pluginEcosystemHint: string;
  plugins: EnginePluginEntry[];
  mcpServers: EngineMcpEntry[];
}

export interface BridgedStdioRecord {
  id: string;
  name: string;
  sourceEngine: AcpEngineId;
  command: string;
  args: string[];
  envKeys: string[];
  enabled: boolean;
  createdAt: number;
}

export interface ResolvedBridgedStdioServer {
  id: string;
  name: string;
  sourceEngine: AcpEngineId;
  command: string;
  args: string[];
  env: Array<{ name: string; value: string }>;
}

export interface PluginActionResult {
  ok: boolean;
  engineId: AcpEngineId;
  action: "install" | "enable" | "disable" | "uninstall";
  target: string;
  output: string;
  detectedAuthUrl?: string;
  detectedLocalhostAuth?: boolean;
}

export interface AcpGatewayOptions {
  homeDir?: string;
  enginesDir?: string;
  detectEngines?: EngineDetectorFn;
  execFileFn?: EngineExecFileFn;
  getActiveEngineId?: () => AcpEngineId;
}

const INTERNAL_RUZU_MCP_NAMES = new Set(["browser", "cua-driver", "vault", "connectors"]);
const PLUGIN_TARGET_RE = /^[a-zA-Z0-9][a-zA-Z0-9._:@/-]{0,127}$/;
const BRIDGED_STDIO_META_KEY = "gateway_bridged_stdio_v1";
const BRIDGED_STDIO_ENV_PREFIX = "gateway_bridged_stdio_env:";
const URL_IN_OUTPUT_RE = /https?:\/\/[^\s"'<>)\]]+/gi;

const defaultExecFile: EngineExecFileFn = (file, args, options) =>
  new Promise((resolve, reject) => {
    execFile(
      file,
      [...args],
      { timeout: options.timeout, maxBuffer: options.maxBuffer, shell: false },
      (err, stdout, stderr) => {
        if (err) {
          const e = err as Error & { stdout?: string; stderr?: string };
          e.stdout = String(stdout || "");
          e.stderr = String(stderr || "");
          reject(e);
          return;
        }
        resolve({ stdout: String(stdout || ""), stderr: String(stderr || "") });
      }
    );
  });

function readJsonFileSafe(filePath: string): Record<string, unknown> | null {
  try {
    if (!fs.existsSync(filePath)) return null;
    const raw = fs.readFileSync(filePath, "utf8");
    const parsed = JSON.parse(raw);
    if (parsed && typeof parsed === "object" && !Array.isArray(parsed)) {
      return parsed as Record<string, unknown>;
    }
    return null;
  } catch {
    return null;
  }
}

interface RawDiscoveredMcp {
  name: string;
  transport: "http" | "stdio";
  url?: string;
  command?: string;
  args?: string[];
  env?: Record<string, string>;
}

function extractMcpServersMap(obj: unknown): RawDiscoveredMcp[] {
  if (!obj || typeof obj !== "object" || Array.isArray(obj)) return [];
  const out: RawDiscoveredMcp[] = [];
  for (const [rawName, val] of Object.entries(obj as Record<string, unknown>)) {
    const name = rawName.trim();
    if (!name || INTERNAL_RUZU_MCP_NAMES.has(name.toLowerCase())) continue;
    if (!val || typeof val !== "object" || Array.isArray(val)) continue;
    const rec = val as Record<string, unknown>;
    const urlVal =
      typeof rec.url === "string"
        ? rec.url.trim()
        : typeof rec.serverUrl === "string"
          ? rec.serverUrl.trim()
          : typeof rec.httpUrl === "string"
            ? rec.httpUrl.trim()
            : "";
    if (urlVal) {
      out.push({ name, transport: "http", url: urlVal });
      continue;
    }
    if (typeof rec.command === "string" && rec.command.trim()) {
      const args = Array.isArray(rec.args)
        ? rec.args.filter((a): a is string => typeof a === "string")
        : [];
      const env: Record<string, string> = {};
      if (rec.env && typeof rec.env === "object" && !Array.isArray(rec.env)) {
        for (const [ek, ev] of Object.entries(rec.env as Record<string, unknown>)) {
          if (typeof ev === "string") env[ek] = ev;
        }
      }
      out.push({
        name,
        transport: "stdio",
        command: rec.command.trim(),
        args,
        ...(Object.keys(env).length > 0 ? { env } : {}),
      });
    } else if (Array.isArray(rec.command) && rec.command.length > 0 && typeof rec.command[0] === "string") {
      // OpenCode format: { type: "local", command: ["npx", "-y", "..."] }
      const cmdParts = rec.command.filter((a): a is string => typeof a === "string");
      out.push({
        name,
        transport: "stdio",
        command: cmdParts[0],
        args: cmdParts.slice(1),
      });
    }
  }
  return out;
}

/**
 * Lightweight, bounded TOML parser for Codex `[mcp_servers.<name>]` sections.
 */
function parseCodexMcpToml(filePath: string): RawDiscoveredMcp[] {
  try {
    if (!fs.existsSync(filePath)) return [];
    const content = fs.readFileSync(filePath, "utf8").slice(0, 262_144);
    const lines = content.split(/\r?\n/);
    const sections = new Map<string, { url?: string; command?: string; args?: string[]; env: Record<string, string> }>();
    let currentName: string | null = null;
    let inEnvSub = false;

    for (const rawLine of lines) {
      const line = rawLine.replace(/#.*$/, "").trim();
      if (!line) continue;
      const headerMatch = line.match(/^\[([^\]]+)\]$/);
      if (headerMatch) {
        const section = headerMatch[1].trim();
        const envMatch = section.match(/^mcp_servers\.([A-Za-z0-9._-]+)\.env$/);
        const srvMatch = section.match(/^mcp_servers\.([A-Za-z0-9._-]+)$/);
        if (envMatch) {
          currentName = envMatch[1];
          inEnvSub = true;
          if (!sections.has(currentName)) sections.set(currentName, { env: {} });
        } else if (srvMatch) {
          currentName = srvMatch[1];
          inEnvSub = false;
          if (!sections.has(currentName)) sections.set(currentName, { env: {} });
        } else {
          currentName = null;
          inEnvSub = false;
        }
        continue;
      }
      if (!currentName) continue;
      const entry = sections.get(currentName)!;
      const kv = line.match(/^([A-Za-z0-9_-]+)\s*=\s*(.+)$/);
      if (!kv) continue;
      const key = kv[1];
      const rawVal = kv[2].trim();
      if (inEnvSub) {
        const strMatch = rawVal.match(/^"(.*)"$/) || rawVal.match(/^'(.*)'$/);
        if (strMatch) entry.env[key] = strMatch[1];
        continue;
      }
      if (key === "url" || key === "command") {
        const strMatch = rawVal.match(/^"(.*)"$/) || rawVal.match(/^'(.*)'$/);
        if (strMatch) {
          if (key === "url") entry.url = strMatch[1].trim();
          else entry.command = strMatch[1].trim();
        }
      } else if (key === "args" && rawVal.startsWith("[") && rawVal.endsWith("]")) {
        const inner = rawVal.slice(1, -1);
        const parsedArgs: string[] = [];
        for (const m of inner.matchAll(/"([^"]*)"|'([^']*)'/g)) {
          parsedArgs.push(m[1] ?? m[2] ?? "");
        }
        entry.args = parsedArgs;
      }
    }

    const out: RawDiscoveredMcp[] = [];
    for (const [name, data] of sections.entries()) {
      if (INTERNAL_RUZU_MCP_NAMES.has(name.toLowerCase())) continue;
      if (data.url) {
        out.push({ name, transport: "http", url: data.url });
      } else if (data.command) {
        out.push({
          name,
          transport: "stdio",
          command: data.command,
          args: data.args ?? [],
          ...(Object.keys(data.env).length > 0 ? { env: data.env } : {}),
        });
      }
    }
    return out;
  } catch {
    return [];
  }
}

export function detectLocalhostOAuthRedirect(rawUrl: string): boolean {
  try {
    const u = new URL(rawUrl);
    if (["localhost", "127.0.0.1", "::1"].includes(u.hostname.toLowerCase())) {
      return true;
    }
    const redirectUri = u.searchParams.get("redirect_uri") || u.searchParams.get("callback") || "";
    if (!redirectUri) return false;
    const redir = new URL(redirectUri);
    return ["localhost", "127.0.0.1", "::1"].includes(redir.hostname.toLowerCase());
  } catch {
    return false;
  }
}

export class AcpConnectorGateway {
  private readonly homeDir: string;
  private readonly execFileFn: EngineExecFileFn;

  constructor(
    private readonly db: HubDatabase,
    private readonly cipher: ConnectorSecretCipher,
    private readonly opts: AcpGatewayOptions = {}
  ) {
    this.homeDir = opts.homeDir || os.homedir();
    this.execFileFn = opts.execFileFn ?? defaultExecFile;
  }

  // ---- Bridged Stdio MCP Store (Cross-Engine Projection) ----

  listBridgedStdioRecords(): BridgedStdioRecord[] {
    const raw = this.db.getMeta(BRIDGED_STDIO_META_KEY);
    if (!raw) return [];
    try {
      const parsed = JSON.parse(raw);
      return Array.isArray(parsed) ? (parsed as BridgedStdioRecord[]) : [];
    } catch {
      return [];
    }
  }

  private saveBridgedStdioRecords(records: BridgedStdioRecord[]): void {
    this.db.setMeta(BRIDGED_STDIO_META_KEY, JSON.stringify(records));
  }

  listBridgedStdioForAcp(targetEngine?: AcpEngineId): ResolvedBridgedStdioServer[] {
    const records = this.listBridgedStdioRecords().filter((r) => r.enabled);
    const out: ResolvedBridgedStdioServer[] = [];
    for (const rec of records) {
      // Avoid duplicating a stdio MCP back into the engine that already loads it natively
      if (targetEngine && rec.sourceEngine === targetEngine) continue;
      const encEnv = this.db.getMeta(`${BRIDGED_STDIO_ENV_PREFIX}${rec.id}`);
      const envObj = encEnv ? this.cipher.decryptJson<Record<string, string>>(encEnv) : null;
      const envList: Array<{ name: string; value: string }> = [];
      if (envObj && typeof envObj === "object") {
        for (const [k, v] of Object.entries(envObj)) {
          if (typeof v === "string") envList.push({ name: k, value: v });
        }
      }
      out.push({
        id: rec.id,
        name: rec.id,
        sourceEngine: rec.sourceEngine,
        command: rec.command,
        args: rec.args,
        env: envList,
      });
    }
    return out;
  }

  removeBridgedStdio(id: string): boolean {
    const records = this.listBridgedStdioRecords();
    const filtered = records.filter((r) => r.id !== id);
    if (filtered.length === records.length) return false;
    this.saveBridgedStdioRecords(filtered);
    this.db.deleteMeta(`${BRIDGED_STDIO_ENV_PREFIX}${id}`);
    return true;
  }

  // ---- Multi-Engine Discovery (AGY, Claude, Codex, OpenCode) ----

  private discoverAgyDiskPlugins(): EnginePluginEntry[] {
    const pluginsRoot = path.join(this.homeDir, ".gemini", "config", "plugins");
    if (!fs.existsSync(pluginsRoot)) return [];
    const cfg = readJsonFileSafe(path.join(this.homeDir, ".gemini", "config", "config.json"));
    const pluginState =
      cfg?.plugins && typeof cfg.plugins === "object"
        ? (cfg.plugins as Record<string, { enabled?: boolean }>)
        : {};
    const out: EnginePluginEntry[] = [];
    try {
      for (const entry of fs.readdirSync(pluginsRoot, { withFileTypes: true })) {
        if (!entry.isDirectory()) continue;
        const manifest = readJsonFileSafe(path.join(pluginsRoot, entry.name, "plugin.json"));
        const name = typeof manifest?.name === "string" ? manifest.name : entry.name;
        const st = pluginState[entry.name] || pluginState[name];
        out.push({
          engineId: "agy",
          name,
          enabled: st?.enabled === undefined ? true : Boolean(st.enabled),
          version: typeof manifest?.version === "string" ? manifest.version : undefined,
          description: typeof manifest?.description === "string" ? manifest.description : undefined,
        });
      }
    } catch {
      // Ignore unreadable dir
    }
    return out;
  }

  private async discoverAgyPlugins(agyCommand: string): Promise<EnginePluginEntry[]> {
    const byName = new Map<string, EnginePluginEntry>();
    try {
      const { stdout } = await this.execFileFn(agyCommand, ["plugin", "list", "--json"], {
        timeout: 6_000,
        maxBuffer: 512_000,
        shell: false,
      });
      const parsed = JSON.parse(stdout.trim() || "[]");
      if (Array.isArray(parsed)) {
        for (const x of parsed) {
          if (!x || typeof x !== "object") continue;
          const rec = x as Record<string, unknown>;
          const item: EnginePluginEntry = {
            engineId: "agy",
            name: String(rec.name || rec.id || "plugin"),
            enabled: rec.enabled === undefined ? true : Boolean(rec.enabled),
            version: typeof rec.version === "string" ? rec.version : undefined,
            description: typeof rec.description === "string" ? rec.description : undefined,
            source: typeof rec.marketplace === "string" ? rec.marketplace : typeof rec.source === "string" ? rec.source : undefined,
          };
          byName.set(item.name.toLowerCase(), item);
        }
      }
    } catch {
      // Fallback to disk discovery below
    }
    for (const diskItem of this.discoverAgyDiskPlugins()) {
      if (!byName.has(diskItem.name.toLowerCase())) {
        byName.set(diskItem.name.toLowerCase(), diskItem);
      }
    }
    return Array.from(byName.values());
  }

  private discoverClaudePlugins(): EnginePluginEntry[] {
    const out: EnginePluginEntry[] = [];
    const seen = new Set<string>();
    const installed = readJsonFileSafe(path.join(this.homeDir, ".claude", "plugins", "installed_plugins.json"));
    const settings = readJsonFileSafe(path.join(this.homeDir, ".claude", "settings.json"));
    const enabledMap =
      settings?.enabledPlugins && typeof settings.enabledPlugins === "object"
        ? (settings.enabledPlugins as Record<string, unknown>)
        : {};

    if (installed?.plugins && typeof installed.plugins === "object") {
      for (const [key, val] of Object.entries(installed.plugins as Record<string, unknown>)) {
        seen.add(key);
        const rec = Array.isArray(val) ? (val[0] as Record<string, unknown> | undefined) : (val as Record<string, unknown> | undefined);
        out.push({
          engineId: "claude",
          name: key,
          enabled: key in enabledMap ? Boolean(enabledMap[key]) : true,
          version: typeof rec?.version === "string" ? rec.version : undefined,
        });
      }
    }
    for (const [key, enabled] of Object.entries(enabledMap)) {
      if (seen.has(key)) continue;
      out.push({
        engineId: "claude",
        name: key,
        enabled: Boolean(enabled),
      });
    }
    return out;
  }

  private discoverRawMcpsForEngine(engineId: AcpEngineId): RawDiscoveredMcp[] {
    const byName = new Map<string, RawDiscoveredMcp>();
    const addAll = (list: RawDiscoveredMcp[]) => {
      for (const item of list) {
        if (!byName.has(item.name)) byName.set(item.name, item);
      }
    };

    if (engineId === "agy") {
      const cfg1 = readJsonFileSafe(path.join(this.homeDir, ".gemini", "config", "mcp_config.json"));
      const cfg2 = readJsonFileSafe(path.join(this.homeDir, ".gemini", "antigravity", "mcp_config.json"));
      addAll(extractMcpServersMap(cfg1?.mcpServers));
      addAll(extractMcpServersMap(cfg2?.mcpServers));
    } else if (engineId === "claude") {
      const c1 = readJsonFileSafe(path.join(this.homeDir, ".claude.json"));
      const c2 = readJsonFileSafe(path.join(this.homeDir, ".claude", "mcp.json"));
      const c3 = readJsonFileSafe(path.join(this.homeDir, ".claude", "settings.json"));
      addAll(extractMcpServersMap(c1?.mcpServers));
      addAll(extractMcpServersMap(c2?.mcpServers));
      addAll(extractMcpServersMap(c3?.mcpServers));
    } else if (engineId === "codex") {
      addAll(parseCodexMcpToml(path.join(this.homeDir, ".codex", "config.toml")));
    } else if (engineId === "opencode") {
      const oc = readJsonFileSafe(path.join(this.homeDir, ".config", "opencode", "opencode.json"));
      addAll(extractMcpServersMap(oc?.mcp));
    }

    return Array.from(byName.values());
  }

  async discoverAllEngines(sharedRemoteUrlsByConnector: Map<string, string>): Promise<{
    activeEngineId: AcpEngineId;
    engines: EngineGatewayInventory[];
    bridgedStdio: BridgedStdioRecord[];
  }> {
    const savedRaw = this.db.getMeta("active_acp_engine");
    const active: AcpEngineId =
      this.opts.getActiveEngineId?.() ??
      (savedRaw && VALID_ENGINE_IDS.has(savedRaw) ? (savedRaw as AcpEngineId) : "agy");
    const engines = detectAcpEngines({
      customDetector: this.opts.detectEngines,
      enginesDir: this.opts.enginesDir,
      db: this.db,
      cipher: this.cipher,
    });
    const bridgedStdio = this.listBridgedStdioRecords();

    const inventories: EngineGatewayInventory[] = [];
    for (const eng of engines) {
      let plugins: EnginePluginEntry[] = [];
      if (eng.id === "agy" && eng.installed) {
        plugins = await this.discoverAgyPlugins(eng.command);
      } else if (eng.id === "claude") {
        plugins = this.discoverClaudePlugins();
      }

      const rawMcps = this.discoverRawMcpsForEngine(eng.id);
      const mcpServers: EngineMcpEntry[] = rawMcps.map((raw) => {
        let alreadyShared = false;
        let sharedConnectorId: string | undefined;
        if (raw.transport === "http" && raw.url) {
          const norm = raw.url.replace(/\/+$/, "").toLowerCase();
          for (const [cid, curl] of sharedRemoteUrlsByConnector.entries()) {
            if (curl.replace(/\/+$/, "").toLowerCase() === norm) {
              alreadyShared = true;
              sharedConnectorId = cid;
              break;
            }
          }
        } else if (raw.transport === "stdio") {
          const matched = bridgedStdio.find(
            (b) => b.sourceEngine === eng.id && b.name.toLowerCase() === raw.name.toLowerCase()
          );
          if (matched) {
            alreadyShared = true;
            sharedConnectorId = matched.id;
          }
        }

        return {
          engineId: eng.id,
          name: raw.name,
          transport: raw.transport,
          ...(raw.url ? { url: raw.url } : {}),
          ...(raw.command ? { command: raw.command } : {}),
          ...(raw.args ? { args: raw.args } : {}),
          hasEnv: Boolean(raw.env && Object.keys(raw.env).length > 0),
          bridgeable: true,
          alreadyShared,
          ...(sharedConnectorId ? { sharedConnectorId } : {}),
        };
      });

      const pluginEcosystemHint =
        eng.id === "agy"
          ? "Plugins Antigravity (dossier/URL/marketplace) + connecteurs OAuth 2.1 Ruzu partagés"
          : eng.id === "claude"
            ? "Plugins Claude Code + serveurs MCP locaux/distants + connecteurs OAuth 2.1 Ruzu partagés"
            : eng.id === "codex"
              ? "Serveurs MCP Codex (config.toml) + connecteurs OAuth 2.1 Ruzu partagés"
              : "Serveurs MCP OpenCode (opencode.json) + connecteurs OAuth 2.1 Ruzu partagés";

      inventories.push({
        engineId: eng.id,
        engineName: eng.name,
        installed: eng.installed,
        active: eng.id === active,
        hasCredentials: eng.hasCredentials,
        supportsPluginCli: eng.id === "agy" || eng.id === "claude",
        pluginEcosystemHint,
        plugins,
        mcpServers,
      });
    }

    return {
      activeEngineId: active,
      engines: inventories,
      bridgedStdio,
    };
  }

  /**
   * Executes a validated plugin lifecycle command (`install`, `enable`, `disable`, `uninstall`)
   * on the target ACP engine CLI with shell:false and strict argument validation.
   */
  async manageEnginePlugin(input: {
    engineId: AcpEngineId;
    action: "install" | "enable" | "disable" | "uninstall";
    target: string;
  }): Promise<PluginActionResult> {
    const cleanTarget = (input.target || "").trim();
    if (!PLUGIN_TARGET_RE.test(cleanTarget) || cleanTarget.includes("..")) {
      throw new Error("Nom de plugin invalide (caractères autorisés : lettres, chiffres, ., _, :, @, /, -).");
    }
    if (input.engineId !== "agy" && input.engineId !== "claude") {
      throw new Error(`Le moteur '${input.engineId}' ne supporte pas la gestion CLI de plugins.`);
    }

    const launch = resolveAcpEngineLaunch(input.engineId, {
      customDetector: this.opts.detectEngines,
      enginesDir: this.opts.enginesDir,
    });
    const engines = detectAcpEngines({
      customDetector: this.opts.detectEngines,
      enginesDir: this.opts.enginesDir,
      db: this.db,
      cipher: this.cipher,
    });
    const engineMeta = engines.find((e) => e.id === input.engineId);
    if (!engineMeta?.installed) {
      throw new Error(`Le moteur '${input.engineId}' n'est pas installé sur cette VM.`);
    }

    const cliCmd = input.engineId === "claude" && /claude-code-acp/i.test(launch.command)
      ? "claude"
      : launch.command;
    const args = ["plugin", input.action, cleanTarget];

    try {
      const { stdout, stderr } = await this.execFileFn(cliCmd, args, {
        timeout: 60_000,
        maxBuffer: 2 * 1024 * 1024,
        shell: false,
      });
      const combined = [stdout.trim(), stderr.trim()].filter(Boolean).join("\n").slice(0, 2000);
      const urls = combined.match(URL_IN_OUTPUT_RE) ?? [];
      const authUrl = urls.find((u) => /^https:\/\//i.test(u));
      const localhostAuth = urls.some((u) => detectLocalhostOAuthRedirect(u));
      return {
        ok: true,
        engineId: input.engineId,
        action: input.action,
        target: cleanTarget,
        output: combined || `Action '${input.action}' effectuée sur ${cleanTarget}.`,
        ...(authUrl ? { detectedAuthUrl: authUrl } : {}),
        ...(localhostAuth ? { detectedLocalhostAuth: true } : {}),
      };
    } catch (err) {
      const e = err as Error & { stdout?: string; stderr?: string };
      const detail = (e.stderr || e.stdout || e.message || "Erreur CLI").trim().slice(0, 500);
      throw new Error(`Échec ${input.engineId} plugin ${input.action} '${cleanTarget}' : ${detail}`);
    }
  }

  /**
   * Resolves a discovered MCP server from one ACP engine and either returns its HTTP URL
   * (to be registered as a shared remote_mcp connector) or registers it as a bridged stdio MCP
   * projected into all other ACP engines.
   */
  bridgeDiscoveredMcp(input: {
    engineId: AcpEngineId;
    mcpName: string;
  }):
    | { kind: "http"; name: string; url: string }
    | { kind: "stdio"; record: BridgedStdioRecord } {
    const rawList = this.discoverRawMcpsForEngine(input.engineId);
    const found = rawList.find((m) => m.name.toLowerCase() === input.mcpName.trim().toLowerCase());
    if (!found) {
      throw new Error(`Serveur MCP '${input.mcpName}' introuvable dans la configuration de ${input.engineId}.`);
    }
    if (found.transport === "http" && found.url) {
      return { kind: "http", name: found.name, url: found.url };
    }
    if (!found.command) {
      throw new Error(`Serveur MCP '${found.name}' sans commande exploitable.`);
    }

    const id = `bridge_${input.engineId}_${slugifyRemoteMcpName(found.name)}`;
    const existing = this.listBridgedStdioRecords().filter((r) => r.id !== id);
    const envKeys = found.env ? Object.keys(found.env) : [];
    const record: BridgedStdioRecord = {
      id,
      name: found.name,
      sourceEngine: input.engineId,
      command: found.command,
      args: found.args ?? [],
      envKeys,
      enabled: true,
      createdAt: Date.now(),
    };
    this.saveBridgedStdioRecords([...existing, record]);
    if (found.env && envKeys.length > 0) {
      this.db.setMeta(`${BRIDGED_STDIO_ENV_PREFIX}${id}`, this.cipher.encryptJson(found.env));
    }
    return { kind: "stdio", record };
  }

  /**
   * Validates an external auth URL for hybrid auth relay (Mobile OAuth, Device Code, or VM Browser for localhost callbacks).
   */
  async classifyAuthRelay(input: {
    service: string;
    url?: string;
    userCode?: string;
    mode?: "auto" | "mobile_oauth" | "device_code" | "vm_browser";
  }): Promise<{
    mode: "mobile_oauth" | "device_code" | "vm_browser";
    service: string;
    safeUrl?: string;
    userCode?: string;
    needsVmBrowser: boolean;
  }> {
    const service = (input.service || "Service").trim().slice(0, 80) || "Service";
    const userCode = input.userCode?.trim().slice(0, 48) || undefined;
    let safeUrl: string | undefined;
    if (input.url?.trim()) {
      const parsed = await assertSafePublicUrl(input.url.trim());
      if (parsed.protocol !== "https:") {
        throw new Error("Seules les URLs HTTPS publiques sont autorisées pour le relais d'authentification.");
      }
      safeUrl = parsed.toString();
    }

    const isLocalhostCallback = safeUrl ? detectLocalhostOAuthRedirect(safeUrl) : false;
    let mode: "mobile_oauth" | "device_code" | "vm_browser";
    if (input.mode && input.mode !== "auto") {
      mode = input.mode;
    } else if (userCode) {
      mode = "device_code";
    } else if (isLocalhostCallback) {
      mode = "vm_browser";
    } else {
      mode = "mobile_oauth";
    }

    return {
      mode,
      service,
      ...(safeUrl ? { safeUrl } : {}),
      ...(userCode ? { userCode } : {}),
      needsVmBrowser: mode === "vm_browser",
    };
  }
}
