import cron, { type ScheduledTask } from "node-cron";
import type { AcpClient } from "./acp-client.js";
import type { ChatMessage, HubDatabase, RoutineRecord } from "./db.js";
import { sendPushNotification } from "./push.js";

export class RoutineScheduler {
  private tasks = new Map<string, ScheduledTask>();

  constructor(
    private db: HubDatabase,
    private acp: AcpClient,
    private onRoutineMessage: (msg: ChatMessage, routine: RoutineRecord) => void,
    private onActivity?: () => void
  ) {}

  start(): void {
    this.reload();
  }

  stop(): void {
    for (const task of this.tasks.values()) {
      task.stop();
    }
    this.tasks.clear();
  }

  reload(): void {
    this.stop();
    for (const routine of this.db.listRoutines()) {
      if (!routine.enabled) continue;
      if (!cron.validate(routine.cron)) continue;
      const task = cron.schedule(routine.cron, () => {
        void this.runNow(routine.id);
      });
      this.tasks.set(routine.id, task);
    }
  }

  async runNow(id: string): Promise<ChatMessage | null> {
    const routine = this.db.getRoutine(id);
    if (!routine) return null;

    try {
      const res = await this.acp.prompt({
        text: `[Routine planifiée: ${routine.name}]\n${routine.prompt}`,
      });
      const updated =
        this.db.updateRoutine(id, { last_run_at: Date.now(), last_status: "ok" }) || routine;
      const saved = this.db.addMessage({
        role: "routine",
        text: res.text || "(Routine terminée sans texte)",
        toolEvents: res.toolEvents,
        browserUrl: res.browserUrl,
        takeoverRequested: res.takeoverRequested,
      });
      this.db.addActivity({
        category: "routine",
        toolName: "routine_run",
        title: `Routine · ${routine.name}`,
        detail: saved.text.slice(0, 180),
        status: "ok",
      });
      this.onActivity?.();
      this.onRoutineMessage(saved, updated);
      await sendPushNotification(this.db, {
        title: `Ruzu · ${routine.name}`,
        body: saved.text,
        data: { routineId: routine.id, takeover: res.takeoverRequested },
      });
      return saved;
    } catch (err) {
      const msg = err instanceof Error ? err.message : String(err);
      this.db.updateRoutine(id, { last_run_at: Date.now(), last_status: `error: ${msg}` });
      this.db.addActivity({
        category: "routine",
        toolName: "routine_run",
        title: `Routine · ${routine.name}`,
        detail: msg.slice(0, 180),
        status: "error",
      });
      this.onActivity?.();
      return null;
    }
  }
}
