import cron, { type ScheduledTask } from "node-cron";
import type { AcpClient } from "./acp-client.js";
import type { ChatMessage, HubDatabase, RoutineKind, RoutineRecord } from "./db.js";
import { sendPushNotification } from "./push.js";

export interface RoutinePreset {
  id: string;
  name: string;
  description: string;
  kind: RoutineKind;
  cron: string;
  notifyOnlyIfRelevant: boolean;
  prompt: string;
  icon: string;
}

export const ROUTINE_PRESETS: RoutinePreset[] = [
  {
    id: "proactive_inbox",
    name: "Veille Emails importants",
    description:
      "Surveille tes emails non lus et t'alerte uniquement s'il y a un message urgent ou actionnable, avec proposition de réponse.",
    kind: "watcher",
    cron: "*/15 * * * *",
    notifyOnlyIfRelevant: true,
    prompt:
      "Vérifie les derniers emails non lus via Gmail (gmail_search avec 'is:unread newer_than:1d') ou IMAP (email_search). " +
      "Compare avec les identifiants déjà traités dans watcher_get_state pour cette veille afin de ne jamais alerter deux fois sur le même message. " +
      "Mets à jour l'état avec watcher_save_state. " +
      "S'il existe un email vraiment urgent, important ou qui attend une action, rédige un résumé concis en français et propose une réponse ou action rapide. " +
      "Sinon (newsletters, promos, ou rien de nouveau), réponds strictement [NOTHING_NEW].",
    icon: "mail",
  },
  {
    id: "calendar_heads_up",
    name: "Rappel Agenda imminent",
    description:
      "Vérifie tes prochains événements Google Calendar dans les 60 min et t'envoie un bref rappel de préparation une seule fois par RDV.",
    kind: "watcher",
    cron: "*/15 * * * *",
    notifyOnlyIfRelevant: true,
    prompt:
      "Liste les événements Google Calendar commençant dans les 60 prochaines minutes (gcal_list_events). " +
      "Compare avec les événements déjà signalés dans watcher_get_state pour cette veille afin de n'alerter qu'une seule fois par événement. " +
      "Enregistre les nouveaux identifiants avec watcher_save_state. " +
      "Si un événement démarre bientôt, envoie un rappel concis avec l'heure, le lieu/lien et les points clés de préparation. " +
      "Sinon, réponds strictement [NOTHING_NEW].",
    icon: "calendar",
  },
  {
    id: "morning_brief",
    name: "Brief matinal",
    description:
      "Chaque matin du lundi au vendredi à 8h, un récapitulatif court de ton agenda du jour et de tes emails prioritaires.",
    kind: "recurring",
    cron: "0 8 * * 1-5",
    notifyOnlyIfRelevant: false,
    prompt:
      "Prépare mon brief matinal concis pour bien démarrer la journée : " +
      "1) mes rendez-vous du jour dans l'agenda s'il est connecté, " +
      "2) les emails non lus importants s'ils sont connectés, " +
      "3) les priorités ou rappels éventuels en mémoire. Sois clair, structuré et court.",
    icon: "sun",
  },
  {
    id: "web_watcher",
    name: "Veille page web / prix",
    description:
      "Consulte une page web ou un tarif toutes les 4h et te prévient uniquement lorsqu'un changement est détecté.",
    kind: "watcher",
    cron: "0 */4 * * *",
    notifyOnlyIfRelevant: true,
    prompt:
      "Utilise web_fetch sur la page web surveillée, puis compare les informations clés (prix, disponibilité ou nouveauté) " +
      "avec l'état précédent enregistré via watcher_get_state. " +
      "Sauvegarde le nouvel état avec watcher_save_state. " +
      "S'il y a un changement concret, résume-le brièvement. Sinon, réponds strictement [NOTHING_NEW].",
    icon: "globe",
  },
];

const SILENT_SENTINEL_RE = /\[NOTHING_NEW\]/i;
const SILENT_EXACT_RE = /^(nothing[_ ]?new|no[_ ]?alert|rien de nouveau|aucune alerte|aucun changement)\.?$/i;

export function isSilentWatcherResponse(text: string): boolean {
  const trimmed = (text || "").trim();
  if (!trimmed) return true;
  if (SILENT_SENTINEL_RE.test(trimmed)) return true;
  if (SILENT_EXACT_RE.test(trimmed)) return true;
  return false;
}

export interface RoutineRunOutcome {
  found: boolean;
  silent: boolean;
  message: ChatMessage | null;
  routine: RoutineRecord | null;
  error?: string;
}

export class RoutineScheduler {
  private tasks = new Map<string, ScheduledTask>();
  private onceTicker: NodeJS.Timeout | null = null;
  private runningIds = new Set<string>();
  private readonly onceTickMs: number;
  private readonly onExternalAlert?: (msg: ChatMessage, routine: RoutineRecord) => Promise<void> | void;

  constructor(
    private db: HubDatabase,
    private acp: AcpClient,
    private onRoutineMessage: (msg: ChatMessage, routine: RoutineRecord) => void,
    private onActivity?: () => void,
    private onRoutinesChanged?: () => void,
    opts?: {
      onceTickMs?: number;
      onExternalAlert?: (msg: ChatMessage, routine: RoutineRecord) => Promise<void> | void;
    }
  ) {
    this.onceTickMs = opts?.onceTickMs ?? 30_000;
    this.onExternalAlert = opts?.onExternalAlert;
  }

  start(): void {
    this.reload();
  }

  stop(): void {
    for (const task of this.tasks.values()) {
      task.stop();
    }
    this.tasks.clear();
    if (this.onceTicker) {
      clearInterval(this.onceTicker);
      this.onceTicker = null;
    }
  }

  reload(): void {
    this.stop();
    for (const routine of this.db.listRoutines()) {
      if (!routine.enabled) continue;
      if (routine.kind === "once") continue;
      if (!cron.validate(routine.cron)) continue;
      const task = cron.schedule(routine.cron, () => {
        void this.runNow(routine.id);
      });
      this.tasks.set(routine.id, task);
    }

    // Periodic ticker for one-shot reminders (`kind === 'once'` & `run_at <= Date.now()`)
    this.onceTicker = setInterval(() => {
      this.checkDueOnceRoutines();
    }, this.onceTickMs);
    this.onceTicker.unref?.();
    this.checkDueOnceRoutines();
  }

  checkDueOnceRoutines(): void {
    const now = Date.now();
    for (const routine of this.db.listRoutines()) {
      if (!routine.enabled) continue;
      if (routine.kind !== "once") continue;
      if (routine.run_at === null || routine.run_at > now) continue;
      if (this.runningIds.has(routine.id)) continue;
      void this.runNowDetailed(routine.id);
    }
  }

  async runNow(id: string): Promise<ChatMessage | null> {
    const outcome = await this.runNowDetailed(id);
    return outcome.message;
  }

  async runNowDetailed(id: string): Promise<RoutineRunOutcome> {
    const routine = this.db.getRoutine(id);
    if (!routine) {
      return { found: false, silent: false, message: null, routine: null };
    }
    if (this.runningIds.has(id)) {
      return { found: true, silent: true, message: null, routine };
    }

    this.runningIds.add(id);
    const threadId = routine.thread_id || "main";
    const isOnce = routine.kind === "once";

    // Auto-disable one-shot reminder immediately upon firing so it never double-fires
    if (isOnce && routine.enabled) {
      this.db.updateRoutine(id, { enabled: false });
    }

    try {
      let promptText: string;
      if (routine.kind === "watcher" || routine.notify_only_if_relevant) {
        promptText =
          `[Veille proactive: ${routine.name} | routineId=${routine.id}]\n` +
          `État sauvegardé actuel: ${routine.state_json || "{}"}\n` +
          `Règle absolue : s'il n'y a rien de nouveau ou d'important à signaler, réponds uniquement [NOTHING_NEW].\n\n` +
          routine.prompt;
      } else if (isOnce) {
        promptText = `[Rappel ponctuel: ${routine.name}]\n${routine.prompt}`;
      } else {
        promptText = `[Routine planifiée: ${routine.name}]\n${routine.prompt}`;
      }

      const res = await this.acp.prompt({
        text: promptText,
        threadId,
      });

      const silent = routine.notify_only_if_relevant && isSilentWatcherResponse(res.text);
      if (silent) {
        const updated =
          this.db.updateRoutine(id, {
            last_run_at: Date.now(),
            last_status: "silent",
            ...(isOnce ? { enabled: false } : {}),
          }) || routine;
        this.onRoutinesChanged?.();
        return { found: true, silent: true, message: null, routine: updated };
      }

      const updated =
        this.db.updateRoutine(id, {
          last_run_at: Date.now(),
          last_status: "ok",
          ...(isOnce ? { enabled: false } : {}),
        }) || routine;

      const saved = this.db.addMessage({
        threadId,
        role: "routine",
        text: res.text || "(Routine terminée sans texte)",
        toolEvents: res.toolEvents,
        browserUrl: res.browserUrl,
        takeoverRequested: res.takeoverRequested,
      });

      this.db.addActivity({
        category: "routine",
        toolName: isOnce ? "reminder_run" : routine.kind === "watcher" ? "watcher_run" : "routine_run",
        title: `${isOnce ? "Rappel" : routine.kind === "watcher" ? "Veille" : "Routine"} · ${routine.name}`,
        detail: saved.text.slice(0, 180),
        status: "ok",
      });
      this.onActivity?.();
      this.onRoutinesChanged?.();
      this.onRoutineMessage(saved, updated);

      const pushChannel = res.takeoverRequested
        ? "sentinel"
        : routine.kind === "watcher"
          ? "watchers"
          : "routines";
      const pushType = res.takeoverRequested
        ? "takeover"
        : routine.kind === "watcher"
          ? "watcher"
          : "routine";
      const deepLink = res.takeoverRequested
        ? "ruzu://browser"
        : routine.kind === "watcher" || threadId !== "main"
          ? `ruzu://thread/${threadId}`
          : "ruzu://routines";

      await sendPushNotification(this.db, {
        title: `Ruzu · ${routine.name}`,
        body: saved.text,
        type: pushType,
        channel: pushChannel,
        deepLink,
        threadId,
        data: {
          type: pushType,
          channel: pushChannel,
          deepLink,
          routineId: routine.id,
          threadId,
          takeover: res.takeoverRequested,
        },
      });

      if (this.onExternalAlert) {
        await Promise.resolve(this.onExternalAlert(saved, updated)).catch(() => {});
      }

      return { found: true, silent: false, message: saved, routine: updated };
    } catch (err) {
      const msg = err instanceof Error ? err.message : String(err);
      const updated =
        this.db.updateRoutine(id, {
          last_run_at: Date.now(),
          last_status: `error: ${msg}`,
          ...(isOnce ? { enabled: false } : {}),
        }) || routine;
      this.db.addActivity({
        category: "routine",
        toolName: isOnce ? "reminder_run" : routine.kind === "watcher" ? "watcher_run" : "routine_run",
        title: `${isOnce ? "Rappel" : routine.kind === "watcher" ? "Veille" : "Routine"} · ${routine.name}`,
        detail: msg.slice(0, 180),
        status: "error",
      });
      this.onActivity?.();
      this.onRoutinesChanged?.();
      return { found: true, silent: false, message: null, routine: updated, error: msg };
    } finally {
      this.runningIds.delete(id);
    }
  }
}
