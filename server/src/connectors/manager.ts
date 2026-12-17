import type { ConnectorAutonomy, ConnectorKind, HubDatabase, StoredConnectorRecord } from "../db.js";
import type { PreviewField, VaultManager } from "../vault-manager.js";
import { ConnectorSecretCipher } from "./crypto-store.js";
import {
  EMAIL_PRESETS,
  emailRead,
  emailSaveDraft,
  emailSearch,
  emailSend,
  verifyEmailConnection,
  type EmailImapSecrets,
} from "./email-imap.js";
import {
  createGoogleOAuthStart,
  ensureFreshGoogleAccessToken,
  exchangeGoogleCode,
  gcalCreateEvent,
  gcalListEvents,
  gdocsCreate,
  gdocsRead,
  gdriveSearch,
  gmailCreateDraft,
  gmailRead,
  gmailSearch,
  gmailSend,
  gsheetsAppendRows,
  gsheetsRead,
  type GoogleWorkspaceSecrets,
  type PendingGoogleOAuth,
} from "./google-workspace.js";
import { runWebFetch } from "./web-fetch.js";

export interface McpToolSpec {
  name: string;
  description: string;
  inputSchema: Record<string, unknown>;
}

export interface PublicConnectorView {
  id: string;
  kind: ConnectorKind;
  displayName: string;
  description: string;
  connected: boolean;
  enabled: boolean;
  autonomy: ConnectorAutonomy;
  accountLabel: string | null;
  authMode?: "byo" | "relay" | "imap_smtp" | "none";
  capabilities: string[];
  toolsCount: number;
  updatedAt: number;
}

const WEB_FETCH_TOOLS: McpToolSpec[] = [
  {
    name: "web_fetch",
    description:
      "Récupère rapidement une page web publique, une documentation ou un flux JSON en texte propre sans ouvrir Chrome (< 1 s). Utilise cet outil en priorité pour toute lecture simple avant d'ouvrir le navigateur.",
    inputSchema: {
      type: "object",
      properties: {
        url: { type: "string", description: "URL publique http:// ou https:// à lire." },
        maxChars: { type: "number", description: "Nombre max de caractères retournés (défaut: 12000)." },
      },
      required: ["url"],
      additionalProperties: false,
    },
  },
];

const GOOGLE_WORKSPACE_TOOLS: McpToolSpec[] = [
  {
    name: "gmail_search",
    description: "Recherche des emails dans Gmail (syntaxe Gmail standard : from:, subject:, is:unread, newer_than:7d…).",
    inputSchema: {
      type: "object",
      properties: {
        query: { type: "string", description: "Requête Gmail (ex: 'is:unread', 'from:sncf')." },
        maxResults: { type: "number", description: "Nombre max de résultats (défaut: 10, max: 25)." },
      },
      required: ["query"],
      additionalProperties: false,
    },
  },
  {
    name: "gmail_read",
    description: "Lit le contenu complet d'un email Gmail par son messageId.",
    inputSchema: {
      type: "object",
      properties: { messageId: { type: "string" } },
      required: ["messageId"],
      additionalProperties: false,
    },
  },
  {
    name: "gmail_create_draft",
    description: "Crée un brouillon dans Gmail sans envoyer l'email.",
    inputSchema: {
      type: "object",
      properties: {
        to: { type: "string" },
        subject: { type: "string" },
        body: { type: "string" },
        cc: { type: "string" },
      },
      required: ["to", "subject", "body"],
      additionalProperties: false,
    },
  },
  {
    name: "gmail_send",
    description:
      "Envoie un email via Gmail. En mode 'ask_before_write' (défaut), affiche automatiquement une carte Sentinel sur le téléphone pour laisser l'utilisateur valider l'envoi ou enregistrer en brouillon.",
    inputSchema: {
      type: "object",
      properties: {
        to: { type: "string" },
        subject: { type: "string" },
        body: { type: "string" },
        cc: { type: "string" },
      },
      required: ["to", "subject", "body"],
      additionalProperties: false,
    },
  },
  {
    name: "gcal_list_events",
    description: "Liste les prochains événements dans Google Calendar.",
    inputSchema: {
      type: "object",
      properties: {
        timeMin: { type: "string", description: "Date ISO de début (défaut: maintenant)." },
        timeMax: { type: "string", description: "Date ISO de fin optionnelle." },
        query: { type: "string", description: "Filtre texte optionnel." },
        maxResults: { type: "number" },
      },
      additionalProperties: false,
    },
  },
  {
    name: "gcal_create_event",
    description: "Crée un événement dans Google Calendar (validé par Sentinel si mode ask_before_write).",
    inputSchema: {
      type: "object",
      properties: {
        summary: { type: "string" },
        startIso: { type: "string", description: "Date/heure ISO 8601 (ex: 2026-12-20T14:00:00+01:00)." },
        endIso: { type: "string", description: "Date/heure ISO 8601 de fin." },
        description: { type: "string" },
        location: { type: "string" },
        attendees: { type: "array", items: { type: "string" } },
      },
      required: ["summary", "startIso", "endIso"],
      additionalProperties: false,
    },
  },
  {
    name: "gdrive_search",
    description: "Recherche des fichiers, Google Docs et Google Sheets dans Google Drive.",
    inputSchema: {
      type: "object",
      properties: {
        query: { type: "string", description: "Terme recherché dans le nom du fichier." },
        maxResults: { type: "number" },
      },
      additionalProperties: false,
    },
  },
  {
    name: "gdocs_read",
    description: "Lit le texte complet d'un Google Doc par son documentId.",
    inputSchema: {
      type: "object",
      properties: { documentId: { type: "string" } },
      required: ["documentId"],
      additionalProperties: false,
    },
  },
  {
    name: "gdocs_create",
    description: "Crée un nouveau Google Doc avec un titre et du contenu texte.",
    inputSchema: {
      type: "object",
      properties: {
        title: { type: "string" },
        content: { type: "string" },
      },
      required: ["title"],
      additionalProperties: false,
    },
  },
  {
    name: "gsheets_read",
    description: "Lit une plage de cellules d'un Google Sheet (ex: 'Feuille 1!A1:E20').",
    inputSchema: {
      type: "object",
      properties: {
        spreadsheetId: { type: "string" },
        range: { type: "string" },
      },
      required: ["spreadsheetId", "range"],
      additionalProperties: false,
    },
  },
  {
    name: "gsheets_append_rows",
    description: "Ajoute une ou plusieurs lignes à un Google Sheet (validé par Sentinel si ask_before_write).",
    inputSchema: {
      type: "object",
      properties: {
        spreadsheetId: { type: "string" },
        range: { type: "string" },
        rows: {
          type: "array",
          items: { type: "array", items: { type: "string" } },
        },
      },
      required: ["spreadsheetId", "range", "rows"],
      additionalProperties: false,
    },
  },
];

const EMAIL_IMAP_TOOLS: McpToolSpec[] = [
  {
    name: "email_search",
    description: "Recherche ou liste les derniers emails via IMAP (boîte email universelle connectée).",
    inputSchema: {
      type: "object",
      properties: {
        query: { type: "string", description: "Texte recherché (optionnel ; vide = derniers messages)." },
        mailbox: { type: "string", description: "Dossier IMAP (défaut: INBOX)." },
        maxResults: { type: "number" },
      },
      additionalProperties: false,
    },
  },
  {
    name: "email_read",
    description: "Lit le contenu d'un email IMAP par son UID numérique.",
    inputSchema: {
      type: "object",
      properties: {
        uid: { type: "number" },
        mailbox: { type: "string" },
      },
      required: ["uid"],
      additionalProperties: false,
    },
  },
  {
    name: "email_create_draft",
    description: "Enregistre un brouillon d'email dans le dossier Brouillons IMAP sans l'envoyer.",
    inputSchema: {
      type: "object",
      properties: {
        to: { type: "string" },
        subject: { type: "string" },
        body: { type: "string" },
        cc: { type: "string" },
      },
      required: ["to", "subject", "body"],
      additionalProperties: false,
    },
  },
  {
    name: "email_send",
    description:
      "Envoie un email via SMTP. En mode 'ask_before_write' (défaut), demande d'abord validation 1-tap Sentinel sur le téléphone.",
    inputSchema: {
      type: "object",
      properties: {
        to: { type: "string" },
        subject: { type: "string" },
        body: { type: "string" },
        cc: { type: "string" },
      },
      required: ["to", "subject", "body"],
      additionalProperties: false,
    },
  },
];

export class ConnectorManager {
  private readonly cipher: ConnectorSecretCipher;
  private readonly pendingGoogleOAuth = new Map<string, PendingGoogleOAuth>();

  constructor(
    private readonly db: HubDatabase,
    private readonly vault: VaultManager,
    dataDir: string,
    private readonly onChanged?: () => void
  ) {
    this.cipher = new ConnectorSecretCipher(dataDir);
    this.ensureDefaults();
  }

  private ensureDefaults(): void {
    if (!this.db.getConnector("web_fetch")) {
      this.db.upsertConnector({
        id: "web_fetch",
        kind: "web_fetch",
        displayName: "Lecture Web rapide",
        enabled: true,
        autonomy: "autonomous",
        accountLabel: "Actif par défaut · Sans Chrome",
        configJson: JSON.stringify({}),
        secretsEnc: null,
      });
    }
  }

  private isConnectedRecord(rec: StoredConnectorRecord | null): boolean {
    if (!rec) return false;
    if (rec.kind === "web_fetch") return true;
    return Boolean(rec.secretsEnc);
  }

  listPublicConnectors(): PublicConnectorView[] {
    const byId = new Map(this.db.listConnectors().map((r) => [r.id, r]));

    const google = byId.get("google_workspace") ?? null;
    const googleCfg = google ? (JSON.parse(google.configJson || "{}") as { mode?: "byo" | "relay" }) : {};
    const email = byId.get("email_imap") ?? null;
    const webFetch = byId.get("web_fetch") ?? null;

    return [
      {
        id: "google_workspace",
        kind: "google_workspace",
        displayName: "Google Workspace",
        description: "Gmail, Agenda, Drive, Docs et Sheets via API native (10× plus rapide que le navigateur).",
        connected: this.isConnectedRecord(google),
        enabled: Boolean(google?.enabled && this.isConnectedRecord(google)),
        autonomy: google?.autonomy ?? "ask_before_write",
        accountLabel: google?.accountLabel ?? null,
        authMode: googleCfg.mode ?? (process.env.GOOGLE_OAUTH_CLIENT_ID ? "byo" : "relay"),
        capabilities: ["Gmail", "Calendar", "Drive", "Docs", "Sheets"],
        toolsCount: GOOGLE_WORKSPACE_TOOLS.length,
        updatedAt: google?.updatedAt ?? 0,
      },
      {
        id: "email_imap",
        kind: "email_imap",
        displayName: "Email universel (IMAP / SMTP)",
        description: "Gmail (mot de passe d'application), iCloud, Outlook, OVH Mail, Fastmail — zéro limite OAuth.",
        connected: this.isConnectedRecord(email),
        enabled: Boolean(email?.enabled && this.isConnectedRecord(email)),
        autonomy: email?.autonomy ?? "ask_before_write",
        accountLabel: email?.accountLabel ?? null,
        authMode: "imap_smtp",
        capabilities: ["Recherche", "Lecture", "Brouillons", "Envoi SMTP"],
        toolsCount: EMAIL_IMAP_TOOLS.length,
        updatedAt: email?.updatedAt ?? 0,
      },
      {
        id: "web_fetch",
        kind: "web_fetch",
        displayName: "Lecture Web rapide",
        description: "Lit instantanément articles, docs et JSON sans lancer Chrome (protégé anti-SSRF).",
        connected: true,
        enabled: webFetch ? webFetch.enabled : true,
        autonomy: "autonomous",
        accountLabel: "Intégré · Zéro configuration",
        authMode: "none",
        capabilities: ["HTML → Texte", "JSON", "Anti-SSRF"],
        toolsCount: WEB_FETCH_TOOLS.length,
        updatedAt: webFetch?.updatedAt ?? 0,
      },
    ];
  }

  getEmailPresets() {
    return Object.values(EMAIL_PRESETS);
  }

  updateConnector(
    id: string,
    patch: { enabled?: boolean; autonomy?: ConnectorAutonomy }
  ): PublicConnectorView | null {
    const existing = this.db.getConnector(id);
    if (!existing) return null;
    const autonomy =
      patch.autonomy === "readonly" || patch.autonomy === "ask_before_write" || patch.autonomy === "autonomous"
        ? patch.autonomy
        : existing.autonomy;
    const enabled = typeof patch.enabled === "boolean" ? patch.enabled : existing.enabled;
    this.db.upsertConnector({
      id: existing.id,
      kind: existing.kind,
      displayName: existing.displayName,
      enabled,
      autonomy,
      accountLabel: existing.accountLabel,
      configJson: existing.configJson,
      secretsEnc: existing.secretsEnc,
    });
    this.onChanged?.();
    return this.listPublicConnectors().find((c) => c.id === id) ?? null;
  }

  disconnectConnector(id: string): boolean {
    if (id === "web_fetch") {
      this.updateConnector("web_fetch", { enabled: false });
      return true;
    }
    const ok = this.db.deleteConnector(id);
    if (ok) this.onChanged?.();
    return ok;
  }

  // ---- Google Workspace OAuth (supports BOTH BYO per-user Client ID AND stateless auth.ruzu.me relay) ----

  startGoogleOAuth(input: {
    publicVmUrl?: string;
    byoClientId?: string;
    byoClientSecret?: string;
  }): { authUrl: string; state: string; mode: "byo" | "relay"; redirectUri: string } {
    // Cleanup expired states (> 15 min)
    const now = Date.now();
    for (const [k, v] of this.pendingGoogleOAuth.entries()) {
      if (now - v.createdAt > 15 * 60_000) this.pendingGoogleOAuth.delete(k);
    }
    const { authUrl, pending } = createGoogleOAuthStart(input);
    this.pendingGoogleOAuth.set(pending.state, pending);
    return {
      authUrl,
      state: pending.state,
      mode: pending.mode,
      redirectUri: pending.redirectUri,
    };
  }

  async completeGoogleOAuth(input: { state: string; code: string }): Promise<PublicConnectorView> {
    const pending = this.pendingGoogleOAuth.get(input.state);
    if (!pending) {
      throw new Error("Session OAuth expirée ou invalide. Relance la connexion Google Workspace.");
    }
    this.pendingGoogleOAuth.delete(input.state);
    const secrets = await exchangeGoogleCode({ code: input.code, pending });
    const existing = this.db.getConnector("google_workspace");
    this.db.upsertConnector({
      id: "google_workspace",
      kind: "google_workspace",
      displayName: "Google Workspace",
      enabled: true,
      autonomy: existing?.autonomy ?? "ask_before_write",
      accountLabel: secrets.email || "Compte Google connecté",
      configJson: JSON.stringify({ mode: secrets.mode, scopes: secrets.scopes || [] }),
      secretsEnc: this.cipher.encryptJson(secrets as unknown as Record<string, unknown>),
    });
    this.onChanged?.();
    return this.listPublicConnectors().find((c) => c.id === "google_workspace")!;
  }

  // ---- Universal Email (IMAP / SMTP) ----

  async configureEmailImap(input: {
    preset?: string;
    email: string;
    password: string;
    imapHost?: string;
    imapPort?: number;
    imapSecure?: boolean;
    smtpHost?: string;
    smtpPort?: number;
    smtpSecure?: boolean;
    displayName?: string;
    autonomy?: ConnectorAutonomy;
    skipVerify?: boolean;
  }): Promise<PublicConnectorView> {
    const preset = input.preset ? EMAIL_PRESETS[input.preset.toLowerCase()] : undefined;
    const email = input.email.trim();
    const password = input.password;
    if (!email || !password) {
      throw new Error("Adresse email et mot de passe requis.");
    }
    const imapHost = (input.imapHost || preset?.imapHost || "").trim();
    const smtpHost = (input.smtpHost || preset?.smtpHost || "").trim();
    if (!imapHost || !smtpHost) {
      throw new Error("Serveurs IMAP et SMTP requis (ou choisis un fournisseur préréglé).");
    }
    const secrets: EmailImapSecrets = {
      email,
      password,
      imapHost,
      imapPort: Number(input.imapPort || preset?.imapPort || 993),
      imapSecure: typeof input.imapSecure === "boolean" ? input.imapSecure : (preset?.imapSecure ?? true),
      smtpHost,
      smtpPort: Number(input.smtpPort || preset?.smtpPort || 465),
      smtpSecure: typeof input.smtpSecure === "boolean" ? input.smtpSecure : (preset?.smtpSecure ?? true),
      displayName: input.displayName?.trim() || undefined,
    };

    if (!input.skipVerify) {
      await verifyEmailConnection(secrets);
    }

    const existing = this.db.getConnector("email_imap");
    this.db.upsertConnector({
      id: "email_imap",
      kind: "email_imap",
      displayName: "Email universel (IMAP / SMTP)",
      enabled: true,
      autonomy: input.autonomy ?? existing?.autonomy ?? "ask_before_write",
      accountLabel: email,
      configJson: JSON.stringify({
        preset: preset?.id || "custom",
        imapHost: secrets.imapHost,
        imapPort: secrets.imapPort,
        smtpHost: secrets.smtpHost,
        smtpPort: secrets.smtpPort,
      }),
      secretsEnc: this.cipher.encryptJson(secrets as unknown as Record<string, unknown>),
    });
    this.onChanged?.();
    return this.listPublicConnectors().find((c) => c.id === "email_imap")!;
  }

  // ---- Dynamic MCP Tools Exposure (Zero Context Bloat) ----

  listActiveMcpTools(): McpToolSpec[] {
    const tools: McpToolSpec[] = [];
    const byId = new Map(this.db.listConnectors().map((r) => [r.id, r]));

    const wf = byId.get("web_fetch");
    if (!wf || wf.enabled) {
      tools.push(...WEB_FETCH_TOOLS);
    }
    const gw = byId.get("google_workspace");
    if (gw?.enabled && gw.secretsEnc) {
      tools.push(...GOOGLE_WORKSPACE_TOOLS);
    }
    const em = byId.get("email_imap");
    if (em?.enabled && em.secretsEnc) {
      tools.push(...EMAIL_IMAP_TOOLS);
    }
    return tools;
  }

  // ---- Sentinel Policy Enforcement ----

  private async enforceWritePolicy(input: {
    connector: StoredConnectorRecord;
    title: string;
    message: string;
    previewFields: PreviewField[];
    primaryLabel: string;
    primaryDescription?: string;
    allowDraftFallback?: boolean;
  }): Promise<"proceed" | "draft" | "blocked"> {
    if (input.connector.autonomy === "readonly") {
      return "blocked";
    }
    if (input.connector.autonomy === "autonomous") {
      return "proceed";
    }
    const options = [
      {
        id: "approve",
        label: input.primaryLabel,
        description: input.primaryDescription,
      },
      ...(input.allowDraftFallback
        ? [
            {
              id: "draft",
              label: "Enregistrer en brouillon",
              description: "Ne pas envoyer tout de suite",
            },
          ]
        : []),
    ];
    const decision = await this.vault.requestActionApproval({
      title: input.title,
      message: input.message,
      previewFields: input.previewFields,
      options,
      allowCancel: true,
    });
    if (!decision.ok || decision.status !== "choice_selected") {
      return "blocked";
    }
    return decision.selectedId === "draft" ? "draft" : "proceed";
  }

  private async getFreshGoogleToken(): Promise<{ token: string; rec: StoredConnectorRecord }> {
    const rec = this.db.getConnector("google_workspace");
    if (!rec || !rec.enabled || !rec.secretsEnc) {
      throw new Error("Le connecteur Google Workspace n'est pas activé.");
    }
    const secrets = this.cipher.decryptJson<GoogleWorkspaceSecrets>(rec.secretsEnc);
    if (!secrets) {
      throw new Error("Impossible de déchiffrer les identifiants Google Workspace. Reconnecte-le.");
    }
    const token = await ensureFreshGoogleAccessToken(secrets, (updated) => {
      this.db.upsertConnector({
        id: rec.id,
        kind: rec.kind,
        displayName: rec.displayName,
        enabled: rec.enabled,
        autonomy: rec.autonomy,
        accountLabel: updated.email || rec.accountLabel,
        configJson: rec.configJson,
        secretsEnc: this.cipher.encryptJson(updated as unknown as Record<string, unknown>),
      });
    });
    return { token, rec };
  }

  private getEmailImapSecrets(): { secrets: EmailImapSecrets; rec: StoredConnectorRecord } {
    const rec = this.db.getConnector("email_imap");
    if (!rec || !rec.enabled || !rec.secretsEnc) {
      throw new Error("Le connecteur Email universel (IMAP/SMTP) n'est pas activé.");
    }
    const secrets = this.cipher.decryptJson<EmailImapSecrets>(rec.secretsEnc);
    if (!secrets) {
      throw new Error("Impossible de déchiffrer les identifiants Email IMAP/SMTP.");
    }
    return { secrets, rec };
  }

  async executeTool(name: string, args: Record<string, unknown>): Promise<unknown> {
    if (name === "web_fetch") {
      const wf = this.db.getConnector("web_fetch");
      if (wf && !wf.enabled) throw new Error("Le connecteur Lecture Web rapide est désactivé.");
      return await runWebFetch({
        url: String(args.url || ""),
        maxChars: typeof args.maxChars === "number" ? args.maxChars : undefined,
      });
    }

    // ---- Google Workspace Tools ----
    if (name.startsWith("gmail_") || name.startsWith("gcal_") || name.startsWith("gdrive_") || name.startsWith("gdocs_") || name.startsWith("gsheets_")) {
      const { token, rec } = await this.getFreshGoogleToken();

      if (name === "gmail_search") {
        return await gmailSearch(token, String(args.query || ""), Number(args.maxResults || 10));
      }
      if (name === "gmail_read") {
        return await gmailRead(token, String(args.messageId || ""));
      }
      if (name === "gmail_create_draft") {
        if (rec.autonomy === "readonly") {
          return { ok: false, blocked: true, reason: "Connecteur Google Workspace en mode Lecture seule." };
        }
        return await gmailCreateDraft(token, {
          to: String(args.to || ""),
          subject: String(args.subject || ""),
          body: String(args.body || ""),
          cc: args.cc ? String(args.cc) : undefined,
        });
      }
      if (name === "gmail_send") {
        const to = String(args.to || "");
        const subject = String(args.subject || "");
        const body = String(args.body || "");
        const cc = args.cc ? String(args.cc) : undefined;
        const decision = await this.enforceWritePolicy({
          connector: rec,
          title: "Envoyer cet email ?",
          message: `Gmail · ${rec.accountLabel || "Compte Google"}`,
          previewFields: [
            { label: "À", value: to },
            ...(cc ? [{ label: "Cc", value: cc }] : []),
            { label: "Objet", value: subject },
            { label: "Aperçu", value: body.slice(0, 320) },
          ],
          primaryLabel: "Envoyer l'email",
          primaryDescription: "Envoi immédiat via Gmail",
          allowDraftFallback: true,
        });
        if (decision === "blocked") {
          return { ok: false, blocked: true, reason: "Envoi refusé par l'utilisateur ou bloqué en mode lecture seule." };
        }
        if (decision === "draft") {
          const draft = await gmailCreateDraft(token, { to, subject, body, cc });
          return { ...draft, savedAsDraftInsteadOfSending: true };
        }
        return await gmailSend(token, { to, subject, body, cc });
      }

      if (name === "gcal_list_events") {
        return await gcalListEvents(token, {
          timeMin: args.timeMin ? String(args.timeMin) : undefined,
          timeMax: args.timeMax ? String(args.timeMax) : undefined,
          query: args.query ? String(args.query) : undefined,
          maxResults: typeof args.maxResults === "number" ? args.maxResults : undefined,
        });
      }
      if (name === "gcal_create_event") {
        const summary = String(args.summary || "");
        const startIso = String(args.startIso || "");
        const endIso = String(args.endIso || "");
        const attendees = Array.isArray(args.attendees) ? args.attendees.map(String) : [];
        const decision = await this.enforceWritePolicy({
          connector: rec,
          title: "Créer cet événement ?",
          message: `Google Calendar · ${rec.accountLabel || "Agenda"}`,
          previewFields: [
            { label: "Événement", value: summary },
            { label: "Début", value: startIso },
            { label: "Fin", value: endIso },
            ...(attendees.length ? [{ label: "Invités", value: attendees.join(", ") }] : []),
          ],
          primaryLabel: "Ajouter à l'agenda",
          primaryDescription: attendees.length ? "Des invitations seront envoyées" : "Événement privé",
        });
        if (decision === "blocked") {
          return { ok: false, blocked: true, reason: "Création d'événement refusée par l'utilisateur ou mode lecture seule." };
        }
        return await gcalCreateEvent(token, {
          summary,
          startIso,
          endIso,
          description: args.description ? String(args.description) : undefined,
          location: args.location ? String(args.location) : undefined,
          attendees,
        });
      }

      if (name === "gdrive_search") {
        return await gdriveSearch(token, String(args.query || ""), Number(args.maxResults || 15));
      }
      if (name === "gdocs_read") {
        return await gdocsRead(token, String(args.documentId || ""));
      }
      if (name === "gdocs_create") {
        const title = String(args.title || "");
        const content = args.content ? String(args.content) : "";
        const decision = await this.enforceWritePolicy({
          connector: rec,
          title: "Créer ce Google Doc ?",
          message: `Google Docs · ${rec.accountLabel || "Drive"}`,
          previewFields: [
            { label: "Titre", value: title },
            ...(content ? [{ label: "Aperçu", value: content.slice(0, 260) }] : []),
          ],
          primaryLabel: "Créer le document",
        });
        if (decision === "blocked") {
          return { ok: false, blocked: true, reason: "Création refusée par l'utilisateur ou mode lecture seule." };
        }
        return await gdocsCreate(token, title, content || undefined);
      }
      if (name === "gsheets_read") {
        return await gsheetsRead(token, String(args.spreadsheetId || ""), String(args.range || "A1:Z50"));
      }
      if (name === "gsheets_append_rows") {
        const spreadsheetId = String(args.spreadsheetId || "");
        const range = String(args.range || "A1");
        const rows = Array.isArray(args.rows)
          ? args.rows.map((r) => (Array.isArray(r) ? r.map(String) : [String(r)]))
          : [];
        const decision = await this.enforceWritePolicy({
          connector: rec,
          title: "Modifier ce Google Sheet ?",
          message: `Google Sheets · ${rec.accountLabel || "Drive"}`,
          previewFields: [
            { label: "Feuille", value: `${spreadsheetId.slice(0, 16)}… (${range})` },
            { label: "Lignes ajoutées", value: `${rows.length} ligne(s)` },
          ],
          primaryLabel: "Ajouter les lignes",
        });
        if (decision === "blocked") {
          return { ok: false, blocked: true, reason: "Modification refusée par l'utilisateur ou mode lecture seule." };
        }
        return await gsheetsAppendRows(token, spreadsheetId, range, rows);
      }
    }

    // ---- Universal Email (IMAP / SMTP) ----
    if (name.startsWith("email_")) {
      const { secrets, rec } = this.getEmailImapSecrets();
      if (name === "email_search") {
        return await emailSearch(secrets, {
          query: args.query ? String(args.query) : undefined,
          mailbox: args.mailbox ? String(args.mailbox) : undefined,
          maxResults: typeof args.maxResults === "number" ? args.maxResults : undefined,
        });
      }
      if (name === "email_read") {
        return await emailRead(secrets, {
          uid: Number(args.uid),
          mailbox: args.mailbox ? String(args.mailbox) : undefined,
        });
      }
      if (name === "email_create_draft") {
        if (rec.autonomy === "readonly") {
          return { ok: false, blocked: true, reason: "Connecteur Email en mode Lecture seule." };
        }
        return await emailSaveDraft(secrets, {
          to: String(args.to || ""),
          subject: String(args.subject || ""),
          body: String(args.body || ""),
          cc: args.cc ? String(args.cc) : undefined,
        });
      }
      if (name === "email_send") {
        const to = String(args.to || "");
        const subject = String(args.subject || "");
        const body = String(args.body || "");
        const cc = args.cc ? String(args.cc) : undefined;
        const decision = await this.enforceWritePolicy({
          connector: rec,
          title: "Envoyer cet email ?",
          message: `SMTP · ${secrets.email}`,
          previewFields: [
            { label: "À", value: to },
            ...(cc ? [{ label: "Cc", value: cc }] : []),
            { label: "Objet", value: subject },
            { label: "Aperçu", value: body.slice(0, 320) },
          ],
          primaryLabel: "Envoyer l'email",
          primaryDescription: `Via ${secrets.smtpHost}`,
          allowDraftFallback: true,
        });
        if (decision === "blocked") {
          return { ok: false, blocked: true, reason: "Envoi refusé par l'utilisateur ou bloqué en mode lecture seule." };
        }
        if (decision === "draft") {
          const draft = await emailSaveDraft(secrets, { to, subject, body, cc });
          return { ...draft, savedAsDraftInsteadOfSending: true };
        }
        return await emailSend(secrets, { to, subject, body, cc });
      }
    }

    throw new Error(`Outil connecteur inconnu: ${name}`);
  }
}
