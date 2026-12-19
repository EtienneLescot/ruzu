import fs from "node:fs";
import path from "node:path";

export type AcpEngineId = "agy" | "claude" | "codex" | "opencode";

export interface AcpEngineInfo {
  id: AcpEngineId;
  name: string;
  command: string;
  installed: boolean;
  description: string;
}

export interface ResolvedEngineLaunch {
  id: AcpEngineId;
  command: string;
  args: string[];
}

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

function findInPath(binName: string): string | null {
  const rawPath = process.env.PATH || "";
  if (!rawPath) return null;
  const dirs = rawPath.split(path.delimiter).filter(Boolean);
  const exts =
    process.platform === "win32"
      ? (process.env.PATHEXT || ".EXE;.CMD;.BAT;.COM")
          .split(";")
          .map((e) => e.trim())
          .filter(Boolean)
      : [""];

  for (const dir of dirs) {
    for (const ext of exts) {
      const hasExt = ext && binName.toLowerCase().endsWith(ext.toLowerCase());
      const candidate = path.join(dir, hasExt ? binName : `${binName}${ext}`);
      if (isExecutableFile(candidate)) {
        return candidate;
      }
    }
  }
  return null;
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

export type EngineDetectorFn = () => Array<AcpEngineInfo & { launchArgs?: string[] }>;

function resolveBinaryForDefinition(def: EngineDefinition): { command: string; installed: boolean } {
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
  for (const bin of def.candidateBins) {
    const found = findInPath(bin);
    if (found) return { command: found, installed: true };
  }
  return { command: def.canonicalCommand, installed: false };
}

export function detectAcpEngines(customDetector?: EngineDetectorFn): AcpEngineInfo[] {
  if (customDetector) {
    return customDetector().map(({ id, name, command, installed, description }) => ({
      id,
      name,
      command,
      installed,
      description,
    }));
  }
  return ENGINE_DEFINITIONS.map((def) => {
    const { command, installed } = resolveBinaryForDefinition(def);
    return {
      id: def.id,
      name: def.name,
      command,
      installed,
      description: def.description,
    };
  });
}

export function resolveAcpEngineLaunch(
  engineId: AcpEngineId,
  opts?: {
    customDetector?: EngineDetectorFn;
    defaultAgyCommand?: string;
    defaultAgyArgs?: string[];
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
  const { command } = resolveBinaryForDefinition(def);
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
