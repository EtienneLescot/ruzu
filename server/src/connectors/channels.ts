import crypto from "node:crypto";
import type { ChatMessage, HubDatabase, RoutineRecord, StoredExternalChannelRecord } from "../db.js";
import type { PublicVaultApproval } from "../vault-manager.js";
import { ConnectorSecretCipher } from "./crypto-store.js";
import { assertPublicHttpUrl } from "./web-fetch.js";

const PAIRING_CODE_TTL_MS = 10 * 60_000;
const PAIRING_ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
const TELEGRAM_TOKEN_RE = /^[A-Za-z0-9:_-]{10,160}$/;
const TELEGRAM_PAIRING_INPUT_RE = /^(?:\/(?:pair|start)\s+)?(RUZU-[A-Z0-9]{6})$/i;
const TELEGRAM_API_BASE = "https://api.telegram.org";
const MAX_TELEGRAM_MESSAGE_CHARS = 4000;

export interface ExternalChannelView {
  id: string;
  kind: "telegram" | "webhook";
  displayName: string;
  enabled: boolean;
  forwardWatchers: boolean;
  forwardSentinel: boolean;
  botUsername: string | null;
  pairedChatsCount: number;
  pairingCode: string | null;
  pairingExpiresAt: number | null;
  webhookUrl: string | null;
  inboundPath: string | null;
  lastActivityAt: number | null;
  lastError: string | null;
  createdAt: number;
  updatedAt: number;
}

interface TelegramChannelConfig {
  botUsername: string | null;
  botId: number | null;
  pairedChatIds: string[];
  pairingCode: string | null;
  pairingExpiresAt: number | null;
  updateOffset: number;
}

interface TelegramSecrets {
  botToken: string;
}

interface WebhookChannelConfig {
  webhookUrl: string;
  inboundPath: string;
}

interface WebhookSecrets {
  signingSecret: string;
}

export interface TelegramUpdate {
  update_id: number;
  message?: {
    message_id?: number;
    chat: { id: number | string; type?: string };
    from?: { id?: number; username?: string; first_name?: string };
    text?: string;
  };
  callback_query?: {
    id: string;
    from?: { id?: number; username?: string; first_name?: string };
    message?: {
      message_id?: number;
      chat: { id: number | string };
      text?: string;
    };
    data?: string;
  };
}

export interface InboundChannelMessage {
  channelId: string;
  channelKind: "telegram" | "webhook";
  threadId: string;
  text: string;
  senderLabel?: string;
}

export interface InboundChannelReply {
  replyText: string;
  threadId: string;
  messageId?: number;
}

export interface ExternalChannelsManagerOptions {
  fetchImpl?: typeof fetch;
  assertWebhookUrl?: (rawUrl: string) => Promise<URL>;
  enablePolling?: boolean;
  onInboundMessage?: (msg: InboundChannelMessage) => Promise<InboundChannelReply>;
  onSentinelChoice?: (approvalId: string, choiceId: string) => { ok: boolean; selectedLabel?: string };
  onSentinelReject?: (approvalId: string, reason?: string) => boolean;
  onChannelsChanged?: (channels: ExternalChannelView[]) => void;
  onActivity?: () => void;
}

export async function assertSafeWebhookUrl(rawUrl: string): Promise<URL> {
  const parsed = await assertPublicHttpUrl(rawUrl);
  if (parsed.protocol !== "https:") {
    throw new Error("L'URL webhook doit impérativement utiliser https://.");
  }
  return parsed;
}

export function generateTelegramPairingCode(): string {
  const bytes = crypto.randomBytes(6);
  let suffix = "";
  for (let i = 0; i < 6; i++) {
    suffix += PAIRING_ALPHABET[bytes[i] % PAIRING_ALPHABET.length];
  }
  return `RUZU-${suffix}`;
}

export function signWebhookPayload(secret: string, rawBody: Buffer | string): string {
  const hex = crypto.createHmac("sha256", secret).update(rawBody).digest("hex");
  return `sha256=${hex}`;
}

export function verifyWebhookSignature(
  secret: string,
  rawBody: Buffer | string,
  headerValue: string | undefined
): boolean {
  if (!secret || !headerValue) return false;
  const trimmed = headerValue.trim().toLowerCase();
  if (!/^sha256=[0-9a-f]{64}$/.test(trimmed)) return false;
  const expected = signWebhookPayload(secret, rawBody);
  const actualBuf = Buffer.from(trimmed, "utf8");
  const expectedBuf = Buffer.from(expected, "utf8");
  if (actualBuf.length !== expectedBuf.length) return false;
  return crypto.timingSafeEqual(actualBuf, expectedBuf);
}

function timingSafeStringMatch(a: string, b: string): boolean {
  const da = crypto.createHash("sha256").update(a, "utf8").digest();
  const db = crypto.createHash("sha256").update(b, "utf8").digest();
  return crypto.timingSafeEqual(da, db);
}

function sanitizeErrorText(err: unknown, secret?: string): string {
  let text = err instanceof Error ? err.message : String(err);
  if (secret && secret.length >= 6) {
    text = text.split(secret).join("[REDACTED]");
  }
  return text.slice(0, 240);
}

function parseTelegramConfig(raw: string): TelegramChannelConfig {
  try {
    const parsed = JSON.parse(raw || "{}") as Partial<TelegramChannelConfig>;
    return {
      botUsername: typeof parsed.botUsername === "string" && parsed.botUsername ? parsed.botUsername : null,
      botId: typeof parsed.botId === "number" ? parsed.botId : null,
      pairedChatIds: Array.isArray(parsed.pairedChatIds)
        ? Array.from(new Set(parsed.pairedChatIds.map((x) => String(x)).filter(Boolean)))
        : [],
      pairingCode: typeof parsed.pairingCode === "string" && parsed.pairingCode ? parsed.pairingCode : null,
      pairingExpiresAt: typeof parsed.pairingExpiresAt === "number" ? parsed.pairingExpiresAt : null,
      updateOffset: typeof parsed.updateOffset === "number" && Number.isFinite(parsed.updateOffset) ? parsed.updateOffset : 0,
    };
  } catch {
    return {
      botUsername: null,
      botId: null,
      pairedChatIds: [],
      pairingCode: null,
      pairingExpiresAt: null,
      updateOffset: 0,
    };
  }
}

function parseWebhookConfig(raw: string, id: string): WebhookChannelConfig {
  try {
    const parsed = JSON.parse(raw || "{}") as Partial<WebhookChannelConfig>;
    return {
      webhookUrl: typeof parsed.webhookUrl === "string" ? parsed.webhookUrl : "",
      inboundPath:
        typeof parsed.inboundPath === "string" && parsed.inboundPath
          ? parsed.inboundPath
          : `/api/channels/webhook/${id}/inbound`,
    };
  } catch {
    return {
      webhookUrl: "",
      inboundPath: `/api/channels/webhook/${id}/inbound`,
    };
  }
}

function chunkText(text: string, maxLen: number): string[] {
  const clean = text.trim() || "(Message vide)";
  if (clean.length <= maxLen) return [clean];
  const chunks: string[] = [];
  let offset = 0;
  while (offset < clean.length) {
    chunks.push(clean.slice(offset, offset + maxLen));
    offset += maxLen;
  }
  return chunks;
}

export class ExternalChannelsManager {
  private readonly cipher: ConnectorSecretCipher;
  private readonly fetchImpl: typeof fetch;
  private readonly assertWebhookUrlFn: (rawUrl: string) => Promise<URL>;
  private readonly pollingAllowed: boolean;
  private pollingActive = false;
  private pollAbort: AbortController | null = null;
  private pollTimer: NodeJS.Timeout | null = null;
  private stopped = false;

  constructor(
    private readonly db: HubDatabase,
    dataDir: string,
    private readonly opts: ExternalChannelsManagerOptions = {}
  ) {
    this.cipher = new ConnectorSecretCipher(dataDir);
    this.fetchImpl = opts.fetchImpl ?? fetch;
    this.assertWebhookUrlFn = opts.assertWebhookUrl ?? assertSafeWebhookUrl;
    this.pollingAllowed = opts.enablePolling !== false;
  }

  start(): void {
    this.stopped = false;
    this.syncTelegramPolling();
  }

  stop(): void {
    this.stopped = true;
    this.stopTelegramPolling();
  }

  private stopTelegramPolling(): void {
    this.pollingActive = false;
    if (this.pollTimer) {
      clearTimeout(this.pollTimer);
      this.pollTimer = null;
    }
    if (this.pollAbort) {
      this.pollAbort.abort();
      this.pollAbort = null;
    }
  }

  private syncTelegramPolling(): void {
    if (this.stopped || !this.pollingAllowed) {
      this.stopTelegramPolling();
      return;
    }
    const tg = this.db.getExternalChannel("telegram");
    if (!tg || !tg.enabled || !tg.secretsEnc) {
      this.stopTelegramPolling();
      return;
    }
    if (!this.pollingActive) {
      this.pollingActive = true;
      void this.runTelegramPollLoop();
    }
  }

  private toPublicView(rec: StoredExternalChannelRecord): ExternalChannelView {
    if (rec.kind === "telegram") {
      const cfg = parseTelegramConfig(rec.configJson);
      const codeActive = Boolean(cfg.pairingCode && cfg.pairingExpiresAt && Date.now() <= cfg.pairingExpiresAt);
      return {
        id: rec.id,
        kind: "telegram",
        displayName: rec.displayName,
        enabled: rec.enabled,
        forwardWatchers: rec.forwardWatchers,
        forwardSentinel: rec.forwardSentinel,
        botUsername: cfg.botUsername,
        pairedChatsCount: cfg.pairedChatIds.length,
        pairingCode: codeActive ? cfg.pairingCode : null,
        pairingExpiresAt: codeActive ? cfg.pairingExpiresAt : null,
        webhookUrl: null,
        inboundPath: null,
        lastActivityAt: rec.lastActivityAt,
        lastError: rec.lastError,
        createdAt: rec.createdAt,
        updatedAt: rec.updatedAt,
      };
    }

    const cfg = parseWebhookConfig(rec.configJson, rec.id);
    return {
      id: rec.id,
      kind: "webhook",
      displayName: rec.displayName,
      enabled: rec.enabled,
      forwardWatchers: rec.forwardWatchers,
      forwardSentinel: rec.forwardSentinel,
      botUsername: null,
      pairedChatsCount: 0,
      pairingCode: null,
      pairingExpiresAt: null,
      webhookUrl: cfg.webhookUrl,
      inboundPath: cfg.inboundPath,
      lastActivityAt: rec.lastActivityAt,
      lastError: rec.lastError,
      createdAt: rec.createdAt,
      updatedAt: rec.updatedAt,
    };
  }

  listChannels(): ExternalChannelView[] {
    return this.db.listExternalChannels().map((r) => this.toPublicView(r));
  }

  private emitChanged(): ExternalChannelView[] {
    const channels = this.listChannels();
    this.opts.onChannelsChanged?.(channels);
    return channels;
  }

  // ---- Telegram Bot Setup & Zero-Trust Pairing ----

  private async telegramApiCall<T = unknown>(
    botToken: string,
    method: string,
    body?: Record<string, unknown>,
    opts?: { timeoutMs?: number; signal?: AbortSignal }
  ): Promise<T> {
    const controller = new AbortController();
    const timeoutMs = opts?.timeoutMs ?? 12_000;
    const timer = setTimeout(() => controller.abort(), timeoutMs);
    const onExternalAbort = () => controller.abort();
    opts?.signal?.addEventListener("abort", onExternalAbort, { once: true });

    try {
      const res = await this.fetchImpl(`${TELEGRAM_API_BASE}/bot${botToken}/${method}`, {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify(body ?? {}),
        signal: controller.signal,
      });
      const data = (await res.json().catch(() => ({}))) as {
        ok?: boolean;
        result?: T;
        description?: string;
      };
      if (!res.ok || !data.ok) {
        throw new Error(data.description || `Telegram API error (${res.status})`);
      }
      return data.result as T;
    } finally {
      clearTimeout(timer);
      opts?.signal?.removeEventListener("abort", onExternalAbort);
    }
  }

  async configureTelegram(input: {
    botToken: string;
    displayName?: string;
    forwardWatchers?: boolean;
    forwardSentinel?: boolean;
    skipVerify?: boolean;
  }): Promise<{
    channel: ExternalChannelView;
    pairingCode: string;
    pairingExpiresAt: number;
    channels: ExternalChannelView[];
  }> {
    const botToken = (input.botToken || "").trim();
    if (!botToken || !TELEGRAM_TOKEN_RE.test(botToken) || !botToken.includes(":")) {
      throw new Error("Token bot Telegram invalide (format attendu : 123456:ABC-DEF...).");
    }

    let botUsername: string | null = null;
    let botId: number | null = null;

    if (!input.skipVerify) {
      try {
        const me = await this.telegramApiCall<{ id?: number; username?: string; first_name?: string }>(
          botToken,
          "getMe",
          {},
          { timeoutMs: 10_000 }
        );
        botUsername = me?.username ? `@${me.username.replace(/^@/, "")}` : null;
        botId = typeof me?.id === "number" ? me.id : null;
      } catch (err) {
        throw new Error(`Impossible de vérifier le bot Telegram : ${sanitizeErrorText(err, botToken)}`);
      }
    }

    const existing = this.db.getExternalChannel("telegram");
    const prevCfg = existing ? parseTelegramConfig(existing.configJson) : null;
    const prevSecrets = existing?.secretsEnc
      ? this.cipher.decryptJson<TelegramSecrets>(existing.secretsEnc)
      : null;
    const tokenChanged = !prevSecrets || prevSecrets.botToken !== botToken;

    const pairingCode = generateTelegramPairingCode();
    const pairingExpiresAt = Date.now() + PAIRING_CODE_TTL_MS;

    const nextCfg: TelegramChannelConfig = {
      botUsername: botUsername ?? (tokenChanged ? null : prevCfg?.botUsername ?? null),
      botId: botId ?? (tokenChanged ? null : prevCfg?.botId ?? null),
      pairedChatIds: tokenChanged ? [] : prevCfg?.pairedChatIds ?? [],
      pairingCode,
      pairingExpiresAt,
      updateOffset: tokenChanged ? 0 : prevCfg?.updateOffset ?? 0,
    };

    const displayName =
      (input.displayName || "").trim() ||
      (nextCfg.botUsername ? `Telegram (${nextCfg.botUsername})` : "Telegram");

    const secretsEnc = this.cipher.encryptJson({ botToken });
    const saved = this.db.upsertExternalChannel({
      id: "telegram",
      kind: "telegram",
      displayName,
      enabled: true,
      configJson: JSON.stringify(nextCfg),
      secretsEnc,
      forwardWatchers: input.forwardWatchers ?? true,
      forwardSentinel: input.forwardSentinel ?? true,
      lastError: null,
    });

    this.db.addActivity({
      category: "connector",
      toolName: "channel_telegram_setup",
      title: `Canal Telegram configuré${nextCfg.botUsername ? ` (${nextCfg.botUsername})` : ""}`,
      detail: "Code d'appairage Zero-Trust généré (valide 10 min).",
      status: "ok",
    });
    this.opts.onActivity?.();

    const channels = this.emitChanged();
    if (!input.skipVerify) {
      this.syncTelegramPolling();
    }

    return {
      channel: this.toPublicView(saved),
      pairingCode,
      pairingExpiresAt,
      channels,
    };
  }

  regenerateTelegramPairingCode(): {
    pairingCode: string;
    pairingExpiresAt: number;
    channels: ExternalChannelView[];
  } | null {
    const existing = this.db.getExternalChannel("telegram");
    if (!existing) return null;
    const cfg = parseTelegramConfig(existing.configJson);
    const pairingCode = generateTelegramPairingCode();
    const pairingExpiresAt = Date.now() + PAIRING_CODE_TTL_MS;
    cfg.pairingCode = pairingCode;
    cfg.pairingExpiresAt = pairingExpiresAt;

    this.db.updateExternalChannel("telegram", {
      configJson: JSON.stringify(cfg),
    });
    const channels = this.emitChanged();
    return { pairingCode, pairingExpiresAt, channels };
  }

  private getTelegramSecrets(): { record: StoredExternalChannelRecord; config: TelegramChannelConfig; botToken: string } | null {
    const rec = this.db.getExternalChannel("telegram");
    if (!rec || !rec.secretsEnc) return null;
    const secrets = this.cipher.decryptJson<TelegramSecrets>(rec.secretsEnc);
    if (!secrets?.botToken) return null;
    return {
      record: rec,
      config: parseTelegramConfig(rec.configJson),
      botToken: secrets.botToken,
    };
  }

  private async sendTelegramText(botToken: string, chatId: string, text: string): Promise<void> {
    const parts = chunkText(text, MAX_TELEGRAM_MESSAGE_CHARS);
    for (const part of parts) {
      await this.telegramApiCall(botToken, "sendMessage", {
        chat_id: chatId,
        text: part,
      });
    }
  }

  async handleTelegramUpdate(update: TelegramUpdate): Promise<{
    action: "paired" | "ignored_unpaired" | "replied" | "help" | "sentinel_resolved" | "ignored";
    chatId?: string;
    replyText?: string;
    approvalId?: string;
    choiceId?: string;
    ok?: boolean;
  }> {
    const ctx = this.getTelegramSecrets();
    if (!ctx || !ctx.record.enabled) {
      return { action: "ignored" };
    }
    const { config, botToken } = ctx;

    // 1. Sentinel inline keyboard callback query
    if (update.callback_query) {
      const cq = update.callback_query;
      const chatId = cq.message?.chat?.id !== undefined ? String(cq.message.chat.id) : "";
      if (!chatId || !config.pairedChatIds.includes(chatId)) {
        // Zero-Trust: silently ignore unpaired chat callbacks
        return { action: "ignored_unpaired", chatId };
      }

      const data = (cq.data || "").trim();
      let approvalId = "";
      let choiceId = "";
      let resolvedOk = false;
      let feedback = "⏱ Demande expirée ou déjà traitée.";

      if (data.startsWith("r:")) {
        approvalId = data.slice(2).trim();
        choiceId = "reject";
        resolvedOk = Boolean(this.opts.onSentinelReject?.(approvalId, "Refusé depuis Telegram"));
        feedback = resolvedOk ? "❌ Action refusée." : "⏱ Demande expirée ou déjà traitée.";
      } else if (data.startsWith("s:")) {
        const rest = data.slice(2);
        const sepIdx = rest.indexOf(":");
        if (sepIdx > 0) {
          approvalId = rest.slice(0, sepIdx).trim();
          choiceId = rest.slice(sepIdx + 1).trim();
          const outcome = this.opts.onSentinelChoice?.(approvalId, choiceId);
          resolvedOk = Boolean(outcome?.ok);
          feedback = resolvedOk
            ? `✅ ${outcome?.selectedLabel || "Action autorisée"}`
            : "⏱ Demande expirée ou déjà traitée.";
        }
      }

      this.db.updateExternalChannel("telegram", {
        lastActivityAt: Date.now(),
        lastError: null,
      });

      await this.telegramApiCall(botToken, "answerCallbackQuery", {
        callback_query_id: cq.id,
        text: feedback.slice(0, 180),
        show_alert: false,
      }).catch(() => {});

      if (cq.message?.message_id) {
        await this.telegramApiCall(botToken, "editMessageReplyMarkup", {
          chat_id: chatId,
          message_id: cq.message.message_id,
          reply_markup: { inline_keyboard: [] },
        }).catch(() => {});
      }

      return {
        action: "sentinel_resolved",
        chatId,
        approvalId,
        choiceId,
        ok: resolvedOk,
      };
    }

    // 2. Incoming text message
    if (update.message) {
      const chatId = String(update.message.chat.id);
      const text = (update.message.text || "").trim();
      if (!text) return { action: "ignored", chatId };

      const isPaired = config.pairedChatIds.includes(chatId);
      if (!isPaired) {
        const pairMatch = text.match(TELEGRAM_PAIRING_INPUT_RE);
        const candidate = pairMatch?.[1]?.toUpperCase() || "";
        const activeCode = config.pairingCode?.toUpperCase() || "";
        const notExpired = Boolean(config.pairingExpiresAt && Date.now() <= config.pairingExpiresAt);

        if (candidate && activeCode && notExpired && timingSafeStringMatch(candidate, activeCode)) {
          config.pairedChatIds = Array.from(new Set([...config.pairedChatIds, chatId]));
          // Burn single-use pairing code immediately upon pairing
          config.pairingCode = null;
          config.pairingExpiresAt = null;
          this.db.updateExternalChannel("telegram", {
            configJson: JSON.stringify(config),
            lastActivityAt: Date.now(),
            lastError: null,
          });
          this.db.addActivity({
            category: "connector",
            toolName: "channel_telegram_paired",
            title: "Chat Telegram appairé (Zero-Trust)",
            detail: `Chat #${chatId.slice(-4)} autorisé via code RUZU.`,
            status: "ok",
          });
          this.opts.onActivity?.();
          this.emitChanged();

          await this.sendTelegramText(
            botToken,
            chatId,
            "✅ Telegram appairé avec Ruzu ! Tu peux maintenant m'écrire ici, recevoir tes veilles proactives et valider tes actions Sentinel."
          ).catch(() => {});
          return { action: "paired", chatId };
        }

        // Zero-Trust: silently ignore all messages from strangers!
        return { action: "ignored_unpaired", chatId };
      }

      if (text === "/start" || text === "/help") {
        await this.sendTelegramText(
          botToken,
          chatId,
          "👋 Ton chat Telegram est connecté à Ruzu. Envoie directement ta demande ici !"
        ).catch(() => {});
        return { action: "help", chatId };
      }

      if (!this.opts.onInboundMessage) {
        return { action: "ignored", chatId };
      }

      this.db.ensureChannelThread("telegram", "Telegram");
      const senderLabel = update.message.from?.username
        ? `@${update.message.from.username}`
        : update.message.from?.first_name || "Telegram";

      try {
        const reply = await this.opts.onInboundMessage({
          channelId: "telegram",
          channelKind: "telegram",
          threadId: "telegram",
          text,
          senderLabel,
        });
        await this.sendTelegramText(botToken, chatId, reply.replyText);
        this.db.updateExternalChannel("telegram", {
          lastActivityAt: Date.now(),
          lastError: null,
        });
        return { action: "replied", chatId, replyText: reply.replyText };
      } catch (err) {
        const errMsg = sanitizeErrorText(err, botToken);
        this.db.updateExternalChannel("telegram", { lastError: errMsg });
        await this.sendTelegramText(
          botToken,
          chatId,
          "⚠️ Ruzu a rencontré une erreur temporaire. Réessaie dans un instant."
        ).catch(() => {});
        return { action: "replied", chatId, replyText: "" };
      }
    }

    return { action: "ignored" };
  }

  private async runTelegramPollLoop(): Promise<void> {
    let backoffMs = 2000;
    while (!this.stopped && this.pollingActive) {
      const ctx = this.getTelegramSecrets();
      if (!ctx || !ctx.record.enabled) {
        this.pollingActive = false;
        return;
      }

      const abort = new AbortController();
      this.pollAbort = abort;

      try {
        const updates = await this.telegramApiCall<TelegramUpdate[]>(
          ctx.botToken,
          "getUpdates",
          {
            offset: ctx.config.updateOffset,
            timeout: 25,
            allowed_updates: ["message", "callback_query"],
          },
          { timeoutMs: 35_000, signal: abort.signal }
        );
        backoffMs = 2000;

        if (Array.isArray(updates) && updates.length > 0) {
          let maxId = ctx.config.updateOffset;
          for (const upd of updates) {
            if (typeof upd.update_id === "number" && upd.update_id >= maxId) {
              maxId = upd.update_id + 1;
            }
          }
          // Persist offset before processing so restarts never replay messages
          const freshRec = this.db.getExternalChannel("telegram");
          if (freshRec) {
            const freshCfg = parseTelegramConfig(freshRec.configJson);
            freshCfg.updateOffset = maxId;
            this.db.updateExternalChannel("telegram", {
              configJson: JSON.stringify(freshCfg),
              lastError: null,
            });
          }

          for (const upd of updates) {
            if (this.stopped || !this.pollingActive) break;
            await this.handleTelegramUpdate(upd).catch(() => {});
          }
        }
      } catch (err) {
        if (this.stopped || !this.pollingActive || abort.signal.aborted) {
          return;
        }
        const errText = sanitizeErrorText(err, ctx.botToken);
        this.db.updateExternalChannel("telegram", { lastError: errText });
        await new Promise<void>((resolve) => {
          this.pollTimer = setTimeout(resolve, backoffMs);
          this.pollTimer.unref?.();
        });
        backoffMs = Math.min(backoffMs * 2, 30_000);
      }
    }
  }

  // ---- Generic Webhook / WhatsApp / Slack Bridge ----

  async createWebhookChannel(input: {
    displayName: string;
    webhookUrl: string;
    secret?: string;
    forwardWatchers?: boolean;
    forwardSentinel?: boolean;
  }): Promise<{
    channel: ExternalChannelView;
    signingSecret: string;
    inboundPath: string;
    channels: ExternalChannelView[];
  }> {
    const displayName = (input.displayName || "").trim().slice(0, 80);
    if (!displayName) {
      throw new Error("Nom du canal webhook requis.");
    }
    const parsedUrl = await this.assertWebhookUrlFn((input.webhookUrl || "").trim());
    const id = `webhook_${crypto.randomBytes(6).toString("hex")}`;
    const inboundPath = `/api/channels/webhook/${id}/inbound`;
    const providedSecret = (input.secret || "").trim();
    const signingSecret = providedSecret || `whsec_${crypto.randomBytes(24).toString("hex")}`;

    const config: WebhookChannelConfig = {
      webhookUrl: parsedUrl.toString(),
      inboundPath,
    };
    const secretsEnc = this.cipher.encryptJson({ signingSecret });

    const saved = this.db.upsertExternalChannel({
      id,
      kind: "webhook",
      displayName,
      enabled: true,
      configJson: JSON.stringify(config),
      secretsEnc,
      forwardWatchers: input.forwardWatchers ?? true,
      forwardSentinel: input.forwardSentinel ?? true,
      lastError: null,
    });

    this.db.addActivity({
      category: "connector",
      toolName: "channel_webhook_create",
      title: `Pont Webhook ajouté · ${displayName}`,
      detail: `URL cible : ${parsedUrl.origin}`,
      status: "ok",
    });
    this.opts.onActivity?.();

    const channels = this.emitChanged();
    return {
      channel: this.toPublicView(saved),
      signingSecret,
      inboundPath,
      channels,
    };
  }

  async handleWebhookInbound(input: {
    channelId: string;
    rawBody: Buffer | string;
    signatureHeader: string | undefined;
    body: { text?: string; message?: string; body?: string; sender?: string; threadId?: string };
  }): Promise<
    | { ok: true; reply: string; threadId: string; messageId?: number }
    | { ok: false; status: number; error: string }
  > {
    const rec = this.db.getExternalChannel(input.channelId);
    if (!rec || rec.kind !== "webhook") {
      return { ok: false, status: 404, error: "Canal webhook introuvable." };
    }
    if (!rec.enabled) {
      return { ok: false, status: 403, error: "Canal webhook désactivé." };
    }
    const secrets = this.cipher.decryptJson<WebhookSecrets>(rec.secretsEnc);
    if (!secrets?.signingSecret) {
      return { ok: false, status: 500, error: "Secret webhook indisponible." };
    }
    if (!verifyWebhookSignature(secrets.signingSecret, input.rawBody, input.signatureHeader)) {
      return { ok: false, status: 401, error: "Signature HMAC X-Ruzu-Signature invalide." };
    }

    const text = (input.body.text || input.body.message || input.body.body || "").trim();
    if (!text) {
      return { ok: false, status: 400, error: "Message texte requis (champ text, message ou body)." };
    }
    if (!this.opts.onInboundMessage) {
      return { ok: false, status: 503, error: "Gestionnaire de messages indisponible." };
    }

    let threadId = rec.id;
    if (typeof input.body.threadId === "string" && input.body.threadId.trim()) {
      const requested = input.body.threadId.trim();
      if (requested === "main" || this.db.getThread(requested)) {
        threadId = requested;
      }
    }
    if (threadId === rec.id) {
      this.db.ensureChannelThread(rec.id, rec.displayName);
    }

    const result = await this.opts.onInboundMessage({
      channelId: rec.id,
      channelKind: "webhook",
      threadId,
      text,
      senderLabel: typeof input.body.sender === "string" ? input.body.sender.trim() : rec.displayName,
    });

    this.db.updateExternalChannel(rec.id, {
      lastActivityAt: Date.now(),
      lastError: null,
    });

    return {
      ok: true,
      reply: result.replyText,
      threadId: result.threadId,
      messageId: result.messageId,
    };
  }

  private async sendSignedWebhook(
    rec: StoredExternalChannelRecord,
    eventType: string,
    payload: Record<string, unknown>
  ): Promise<boolean> {
    const cfg = parseWebhookConfig(rec.configJson, rec.id);
    const secrets = this.cipher.decryptJson<WebhookSecrets>(rec.secretsEnc);
    if (!cfg.webhookUrl || !secrets?.signingSecret) return false;

    let targetUrl: URL;
    try {
      targetUrl = await this.assertWebhookUrlFn(cfg.webhookUrl);
    } catch (err) {
      this.db.updateExternalChannel(rec.id, {
        lastError: sanitizeErrorText(err, secrets.signingSecret),
      });
      return false;
    }

    const rawBody = JSON.stringify({
      event: eventType,
      channelId: rec.id,
      timestamp: Date.now(),
      ...payload,
    });
    const signature = signWebhookPayload(secrets.signingSecret, rawBody);

    const controller = new AbortController();
    const timer = setTimeout(() => controller.abort(), 10_000);
    try {
      const res = await this.fetchImpl(targetUrl.toString(), {
        method: "POST",
        redirect: "error",
        headers: {
          "Content-Type": "application/json",
          "X-Ruzu-Event": eventType,
          "X-Ruzu-Channel-Id": rec.id,
          "X-Ruzu-Signature": signature,
        },
        body: rawBody,
        signal: controller.signal,
      });
      if (!res.ok) {
        this.db.updateExternalChannel(rec.id, {
          lastError: `Webhook HTTP ${res.status}`,
        });
        return false;
      }
      this.db.updateExternalChannel(rec.id, {
        lastActivityAt: Date.now(),
        lastError: null,
      });
      return true;
    } catch (err) {
      this.db.updateExternalChannel(rec.id, {
        lastError: sanitizeErrorText(err, secrets.signingSecret),
      });
      return false;
    } finally {
      clearTimeout(timer);
    }
  }

  // ---- CRUD Mutations ----

  updateChannel(
    id: string,
    patch: Partial<{ enabled: boolean; forwardWatchers: boolean; forwardSentinel: boolean }>
  ): { channel: ExternalChannelView; channels: ExternalChannelView[] } | null {
    const updated = this.db.updateExternalChannel(id, {
      ...(typeof patch.enabled === "boolean" ? { enabled: patch.enabled } : {}),
      ...(typeof patch.forwardWatchers === "boolean" ? { forwardWatchers: patch.forwardWatchers } : {}),
      ...(typeof patch.forwardSentinel === "boolean" ? { forwardSentinel: patch.forwardSentinel } : {}),
    });
    if (!updated) return null;
    if (updated.kind === "telegram") {
      this.syncTelegramPolling();
    }
    const channels = this.emitChanged();
    return { channel: this.toPublicView(updated), channels };
  }

  deleteChannel(id: string): { deleted: boolean; channels: ExternalChannelView[] } {
    const existing = this.db.getExternalChannel(id);
    const deleted = this.db.deleteExternalChannel(id);
    if (existing?.kind === "telegram") {
      this.stopTelegramPolling();
    }
    const channels = this.emitChanged();
    return { deleted, channels };
  }

  // ---- Proactive Watcher & Sentinel Outbound Forwarding ----

  async forwardWatcherAlert(input: {
    routine: RoutineRecord;
    message: ChatMessage;
  }): Promise<{ telegram: number; webhook: number }> {
    const counts = { telegram: 0, webhook: 0 };
    const all = this.db.listExternalChannels();
    for (const rec of all) {
      if (!rec.enabled || !rec.forwardWatchers) continue;
      if (rec.kind === "telegram") {
        const ctx = this.getTelegramSecrets();
        if (!ctx || ctx.config.pairedChatIds.length === 0) continue;
        const text = `🔔 ${input.routine.name}\n\n${input.message.text}`;
        for (const chatId of ctx.config.pairedChatIds) {
          try {
            await this.sendTelegramText(ctx.botToken, chatId, text);
            counts.telegram += 1;
          } catch (err) {
            this.db.updateExternalChannel("telegram", {
              lastError: sanitizeErrorText(err, ctx.botToken),
            });
          }
        }
        if (counts.telegram > 0) {
          this.db.updateExternalChannel("telegram", { lastActivityAt: Date.now(), lastError: null });
        }
      } else if (rec.kind === "webhook") {
        const ok = await this.sendSignedWebhook(rec, "watcher_alert", {
          routineId: input.routine.id,
          routineName: input.routine.name,
          routineKind: input.routine.kind,
          threadId: input.message.thread_id,
          text: input.message.text,
        });
        if (ok) counts.webhook += 1;
      }
    }
    return counts;
  }

  async forwardSentinelApproval(
    approval: PublicVaultApproval
  ): Promise<{ telegram: number; webhook: number }> {
    const counts = { telegram: 0, webhook: 0 };
    // Never forward biometric password/OTP credential modals to external chat channels
    if (approval.kind !== "choice" || !approval.choices || approval.choices.length === 0) {
      return counts;
    }

    const all = this.db.listExternalChannels();
    for (const rec of all) {
      if (!rec.enabled || !rec.forwardSentinel) continue;

      if (rec.kind === "telegram") {
        const ctx = this.getTelegramSecrets();
        if (!ctx || ctx.config.pairedChatIds.length === 0) continue;

        const lines: string[] = [
          `🛡️ Sentinel Ruzu · ${approval.title || "Confirmation requise"}`,
          approval.reason,
        ];
        if (approval.previewFields && approval.previewFields.length > 0) {
          lines.push("");
          for (const field of approval.previewFields) {
            lines.push(`• ${field.label} : ${field.value}`);
          }
        }
        const messageText = lines.join("\n").slice(0, MAX_TELEGRAM_MESSAGE_CHARS);

        const rowButtons: Array<{ text: string; callback_data: string }> = [];
        for (const choice of approval.choices) {
          const cb = `s:${approval.id}:${choice.id}`;
          if (Buffer.byteLength(cb, "utf8") > 64) continue;
          let label = choice.label.slice(0, 32);
          if (choice.id === "approve") label = "✅ Autoriser";
          else if (choice.id === "approve_session") label = "✅ 30 min";
          else if (choice.id === "draft") label = "📝 Brouillon";
          rowButtons.push({ text: label, callback_data: cb });
        }
        if (approval.allowCancel !== false) {
          rowButtons.push({ text: "❌ Refuser", callback_data: `r:${approval.id}` });
        }

        const inlineKeyboard: Array<Array<{ text: string; callback_data: string }>> = [];
        for (let i = 0; i < rowButtons.length; i += 2) {
          inlineKeyboard.push(rowButtons.slice(i, i + 2));
        }

        for (const chatId of ctx.config.pairedChatIds) {
          try {
            await this.telegramApiCall(ctx.botToken, "sendMessage", {
              chat_id: chatId,
              text: messageText,
              reply_markup: { inline_keyboard: inlineKeyboard },
            });
            counts.telegram += 1;
          } catch (err) {
            this.db.updateExternalChannel("telegram", {
              lastError: sanitizeErrorText(err, ctx.botToken),
            });
          }
        }
        if (counts.telegram > 0) {
          this.db.updateExternalChannel("telegram", { lastActivityAt: Date.now(), lastError: null });
        }
      } else if (rec.kind === "webhook") {
        const ok = await this.sendSignedWebhook(rec, "sentinel_approval", {
          approvalId: approval.id,
          title: approval.title || "Confirmation requise",
          reason: approval.reason,
          previewFields: approval.previewFields ?? [],
          choices: approval.choices,
          expiresAt: approval.expiresAt,
        });
        if (ok) counts.webhook += 1;
      }
    }
    return counts;
  }

  async sendTestNotification(input: {
    title: string;
    body: string;
    deepLink?: string;
  }): Promise<{ telegram: number; webhook: number; details: string[] }> {
    const result = { telegram: 0, webhook: 0, details: [] as string[] };
    const all = this.db.listExternalChannels();
    for (const rec of all) {
      if (!rec.enabled) continue;
      if (rec.kind === "telegram") {
        const ctx = this.getTelegramSecrets();
        if (!ctx) continue;
        if (ctx.config.pairedChatIds.length === 0) {
          result.details.push("telegram: aucun chat appairé");
          continue;
        }
        for (const chatId of ctx.config.pairedChatIds) {
          try {
            await this.sendTelegramText(ctx.botToken, chatId, `${input.title}\n${input.body}`);
            result.telegram += 1;
          } catch (err) {
            this.db.updateExternalChannel("telegram", {
              lastError: sanitizeErrorText(err, ctx.botToken),
            });
          }
        }
        result.details.push(`telegram: ${result.telegram}/${ctx.config.pairedChatIds.length}`);
      } else if (rec.kind === "webhook") {
        const ok = await this.sendSignedWebhook(rec, "push_test", {
          title: input.title,
          body: input.body,
          deepLink: input.deepLink || "ruzu://settings",
        });
        if (ok) result.webhook += 1;
        result.details.push(`webhook(${rec.displayName}): ${ok ? "sent" : "failed"}`);
      }
    }
    return result;
  }
}
