import { AcpClient, type PromptResult } from "./acp-client.js";
import type { ConnectorSecretCipher } from "./connectors/crypto-store.js";
import type { HubDatabase } from "./db.js";
import {
  detectAcpEngines,
  getActiveEngineEnv,
  resolveAcpEngineLaunch,
  type AcpEngineId,
  type EngineDetectorFn,
} from "./engines.js";

export interface DelegateTaskInput {
  targetEngine: AcpEngineId;
  task: string;
  context?: string;
  threadId?: string;
  activeEngineId: AcpEngineId;
}

export interface DelegateTaskResult {
  ok: boolean;
  engineId: AcpEngineId;
  engineName: string;
  text: string;
  stopReason: string;
  toolsUsed: Array<{ name: string; status: string; summary?: string }>;
  durationMs: number;
}

export interface MultiAcpRouterOptions {
  workspaceDir: string;
  systemPromptPath?: string;
  enginesDir?: string;
  detectEngines?: EngineDetectorFn;
  idleTtlMs?: number;
  requestTimeoutMs?: number;
  getBridgedStdioServers?: (targetEngine: AcpEngineId) => Array<{
    name: string;
    command: string;
    args: string[];
    env: Array<{ name: string; value: string }>;
  }>;
  createClient?: (engineId: AcpEngineId, command: string, args: string[], extraEnv: Record<string, string | undefined>) => AcpClient;
  onActivity?: () => void;
}

interface PooledWorker {
  client: AcpClient;
  lastUsedAt: number;
  idleTimer: NodeJS.Timeout;
}

const DEFAULT_IDLE_TTL_MS = 5 * 60_000;
const DEFAULT_DELEGATE_TIMEOUT_MS = 120_000;

/**
 * Multi-ACP Router: allows the active primary ACP engine to delegate a bounded sub-task
 * to another installed ACP engine on the VM (e.g., to access an engine-exclusive cloud plugin
 * or specialized coding/reasoning capability) with strict anti-recursion depth=1 guards and
 * idle worker auto-reaping to preserve VM RAM.
 */
export class MultiAcpRouter {
  private readonly workers = new Map<AcpEngineId, PooledWorker>();
  private inFlightDepth = 0;
  private readonly idleTtlMs: number;
  private readonly requestTimeoutMs: number;

  constructor(
    private readonly db: HubDatabase,
    private readonly cipher: ConnectorSecretCipher,
    private readonly opts: MultiAcpRouterOptions
  ) {
    this.idleTtlMs = opts.idleTtlMs ?? DEFAULT_IDLE_TTL_MS;
    this.requestTimeoutMs = opts.requestTimeoutMs ?? DEFAULT_DELEGATE_TIMEOUT_MS;
  }

  get activeWorkerEngines(): AcpEngineId[] {
    return Array.from(this.workers.keys());
  }

  private scheduleReap(engineId: AcpEngineId, worker: PooledWorker): void {
    clearTimeout(worker.idleTimer);
    worker.idleTimer = setTimeout(() => {
      const current = this.workers.get(engineId);
      if (current === worker) {
        this.workers.delete(engineId);
        worker.client.close();
      }
    }, this.idleTtlMs);
    worker.idleTimer.unref?.();
  }

  private getOrCreateWorker(engineId: AcpEngineId): AcpClient {
    const existing = this.workers.get(engineId);
    if (existing) {
      existing.lastUsedAt = Date.now();
      this.scheduleReap(engineId, existing);
      return existing.client;
    }

    const launch = resolveAcpEngineLaunch(engineId, {
      customDetector: this.opts.detectEngines,
      enginesDir: this.opts.enginesDir,
    });
    const envOverrides = getActiveEngineEnv(this.db, this.cipher, engineId, this.opts.enginesDir);
    const extraEnv: Record<string, string | undefined> = {
      ...envOverrides,
      RUZU_DELEGATED_DEPTH: "1",
    };

    const client = this.opts.createClient
      ? this.opts.createClient(engineId, launch.command, launch.args, extraEnv)
      : new AcpClient(this.db, {
          workspaceDir: this.opts.workspaceDir,
          systemPromptPath: this.opts.systemPromptPath,
          command: launch.command,
          args: launch.args,
          extraEnv,
          requestTimeoutMs: this.requestTimeoutMs,
          getActiveEngineId: () => engineId,
          getExtraMcpServers: () => this.opts.getBridgedStdioServers?.(engineId) ?? [],
          onActivity: this.opts.onActivity,
        });

    const worker: PooledWorker = {
      client,
      lastUsedAt: Date.now(),
      idleTimer: setTimeout(() => {}, this.idleTtlMs),
    };
    this.workers.set(engineId, worker);
    this.scheduleReap(engineId, worker);
    return client;
  }

  async delegate(input: DelegateTaskInput): Promise<DelegateTaskResult> {
    const task = (input.task || "").trim();
    if (!task) {
      throw new Error("La description de la sous-tâche (task) est obligatoire.");
    }
    if (this.inFlightDepth >= 1) {
      throw new Error("Délégation multi-ACP récursive bloquée (profondeur maximale = 1).");
    }

    const engines = detectAcpEngines({
      customDetector: this.opts.detectEngines,
      enginesDir: this.opts.enginesDir,
      db: this.db,
      cipher: this.cipher,
    });
    const targetInfo = engines.find((e) => e.id === input.targetEngine);
    if (!targetInfo) {
      throw new Error(`Moteur ACP cible inconnu : '${input.targetEngine}'.`);
    }
    if (!targetInfo.installed) {
      throw new Error(
        `Le moteur '${targetInfo.name}' n'est pas encore installé sur cette VM. Installe-le depuis Paramètres → Moteur d'agent (ACP).`
      );
    }
    if (input.targetEngine === input.activeEngineId) {
      throw new Error(
        `Tu es déjà en train d'exécuter sur '${targetInfo.name}'. Exécute cette action directement sans te déléguer à toi-même.`
      );
    }

    const startedAt = Date.now();
    this.inFlightDepth += 1;
    const delegateThreadId = `delegate_${input.targetEngine}_${(input.threadId || "main").slice(0, 32)}`;
    const composedPrompt = [
      "[Sous-tâche déléguée par la Passerelle Multi-ACP Ruzu — réponds de façon directe, factuelle et structurée sans re-déléguer à un autre moteur ACP]",
      input.context?.trim() ? `Contexte :\n${input.context.trim().slice(0, 3000)}` : "",
      `Tâche :\n${task.slice(0, 6000)}`,
    ]
      .filter(Boolean)
      .join("\n\n");

    try {
      const client = this.getOrCreateWorker(input.targetEngine);
      const res: PromptResult = await client.prompt({
        text: composedPrompt,
        threadId: delegateThreadId,
      });
      const durationMs = Math.max(0, Date.now() - startedAt);
      const toolsUsed = res.toolEvents.map((t) => ({
        name: t.name,
        status: t.status,
        ...(t.summary ? { summary: t.summary } : {}),
      }));

      try {
        this.db.addActivity({
          category: "connector",
          toolName: "acp_delegate",
          title: `Délégation Multi-ACP → ${targetInfo.name}`,
          detail: task.slice(0, 200),
          status: "ok",
          threadId: input.threadId || "main",
          engineId: input.targetEngine,
          durationMs,
        });
        this.opts.onActivity?.();
      } catch {
        // Non-fatal
      }

      return {
        ok: true,
        engineId: input.targetEngine,
        engineName: targetInfo.name,
        text: res.text.trim(),
        stopReason: res.stopReason,
        toolsUsed,
        durationMs,
      };
    } catch (err) {
      const durationMs = Math.max(0, Date.now() - startedAt);
      const msg = err instanceof Error ? err.message : String(err);
      try {
        this.db.addActivity({
          category: "connector",
          toolName: "acp_delegate",
          title: `Échec délégation Multi-ACP → ${targetInfo.name}`,
          detail: msg.slice(0, 200),
          status: "error",
          threadId: input.threadId || "main",
          engineId: input.targetEngine,
          durationMs,
        });
        this.opts.onActivity?.();
      } catch {
        // Non-fatal
      }
      throw err;
    } finally {
      this.inFlightDepth = Math.max(0, this.inFlightDepth - 1);
    }
  }

  closeEngine(engineId: AcpEngineId): void {
    const worker = this.workers.get(engineId);
    if (!worker) return;
    clearTimeout(worker.idleTimer);
    this.workers.delete(engineId);
    worker.client.close();
  }

  closeAll(): void {
    for (const [id, worker] of this.workers.entries()) {
      clearTimeout(worker.idleTimer);
      worker.client.close();
      this.workers.delete(id);
    }
  }
}
