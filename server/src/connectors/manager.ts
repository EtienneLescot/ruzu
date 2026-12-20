import crypto from "node:crypto";
import cron from "node-cron";
import type { ArtifactManager } from "../artifacts.js";
import type {
  ActivityCategory,
  ActivityStatus,
  ConnectorAutonomy,
  ConnectorKind,
  HubDatabase,
  MemoryCategory,
  RichBlock,
  RichBlockCardItem,
  RichBlockChartPoint,
  RichBlockKind,
  RichBlockMetric,
  StoredConnectorRecord,
} from "../db.js";
import type { PreviewField, VaultManager } from "../vault-manager.js";
import type { AcpEngineId } from "../engines.js";
import type { MultiAcpRouter } from "../multi-acp-router.js";
import type { AcpConnectorGateway, BridgedStdioRecord, EngineGatewayInventory } from "./acp-gateway.js";
import { ConnectorSecretCipher } from "./crypto-store.js";
import {
  buildMcpAuthorizeUrl,
  discoverMcpOAuthMetadata,
  exchangeMcpOAuthCode,
  generateMcpPkcePair,
  refreshMcpOAuthToken,
  registerMcpOAuthClient,
} from "./mcp-oauth.js";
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
import {
  assertSafePublicUrl,
  callRemoteMcpTool,
  discoverRemoteMcpTools,
  isMutatingRemoteTool,
  REMOTE_MCP_PRESETS,
  sanitizeHeaderName,
  slugifyRemoteMcpName,
  type RemoteMcpClientOptions,
  type RemoteMcpConfig,
  type RemoteMcpPreset,
  type RemoteMcpSecrets,
  type RemoteMcpToolDefinition,
} from "./remote-mcp.js";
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
  authMode?: "byo" | "relay" | "imap_smtp" | "remote_mcp" | "oauth_mcp" | "none";
  remoteUrl?: string | null;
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

const MEMORY_TOOLS: McpToolSpec[] = [
  {
    name: "memory_save",
    description:
      "Enregistre un fait durable, une préférence, un contact ou un objectif de l'utilisateur dans sa mémoire persistante souveraine (visible et modifiable dans l'app).",
    inputSchema: {
      type: "object",
      properties: {
        content: {
          type: "string",
          description: "Phrase claire et concise à retenir (ex: 'Préfère les vols le matin', 'Mon médecin est le Dr Martin').",
        },
        category: {
          type: "string",
          enum: ["preference", "fact", "contact", "goal", "instruction"],
          description: "Catégorie : preference, fact, contact, goal ou instruction (défaut: fact).",
        },
        pinned: {
          type: "boolean",
          description: "Épingler ce souvenir en priorité permanente (optionnel).",
        },
      },
      required: ["content"],
      additionalProperties: false,
    },
  },
  {
    name: "memory_search",
    description:
      "Recherche plein texte pertinente (BM25, insensible aux accents) dans la mémoire persistante de l'utilisateur.",
    inputSchema: {
      type: "object",
      properties: {
        query: { type: "string", description: "Mots-clés à rechercher dans les souvenirs." },
        category: {
          type: "string",
          enum: ["preference", "fact", "contact", "goal", "instruction"],
          description: "Filtre catégorie optionnel.",
        },
        limit: { type: "number", description: "Nombre maximum de résultats (défaut: 15)." },
      },
      required: ["query"],
      additionalProperties: false,
    },
  },
  {
    name: "memory_update",
    description:
      "Modifie le contenu, la catégorie ou l'épinglage d'un souvenir existant par son identifiant (préférer à un doublon).",
    inputSchema: {
      type: "object",
      properties: {
        id: { type: "string", description: "Identifiant mémoire (ex: mem_...)." },
        content: { type: "string", description: "Nouveau contenu du souvenir." },
        category: {
          type: "string",
          enum: ["preference", "fact", "contact", "goal", "instruction"],
          description: "Nouvelle catégorie optionnelle.",
        },
        pinned: { type: "boolean", description: "Épingler ou désépingler ce souvenir." },
      },
      required: ["id"],
      additionalProperties: false,
    },
  },
  {
    name: "memory_list",
    description: "Liste les éléments enregistrés dans la mémoire persistante de l'utilisateur.",
    inputSchema: {
      type: "object",
      properties: {},
      additionalProperties: false,
    },
  },
  {
    name: "memory_delete",
    description: "Supprime un souvenir précis de la mémoire persistante par son id (quand l'utilisateur demande d'oublier une information).",
    inputSchema: {
      type: "object",
      properties: {
        id: { type: "string", description: "Identifiant mémoire (ex: mem_...)." },
      },
      required: ["id"],
      additionalProperties: false,
    },
  },
  {
    name: "history_search",
    description:
      "Recherche plein texte dans l'historique de toutes les conversations et fils de l'utilisateur pour retrouver une discussion passée.",
    inputSchema: {
      type: "object",
      properties: {
        query: { type: "string", description: "Mots-clés à rechercher dans les échanges passés." },
        threadId: { type: "string", description: "Limiter optionnellement à un fil précis." },
        limit: { type: "number", description: "Nombre max d'extraits retournés (défaut: 10)." },
      },
      required: ["query"],
      additionalProperties: false,
    },
  },
  {
    name: "profile_get",
    description:
      "Consulte le profil structuré de l'utilisateur (nom, ton, langue, fuseau horaire, signature email, contexte pro, préférences).",
    inputSchema: {
      type: "object",
      properties: {},
      additionalProperties: false,
    },
  },
  {
    name: "profile_update",
    description:
      "Met à jour un ou plusieurs champs du profil structuré de l'utilisateur (nom, ton, langue, fuseau horaire, signature email, contexte pro, préférences).",
    inputSchema: {
      type: "object",
      properties: {
        displayName: { type: "string" },
        tone: { type: "string" },
        language: { type: "string" },
        timezone: { type: "string" },
        emailSignature: { type: "string" },
        workContext: { type: "string" },
        preferencesSummary: { type: "string" },
      },
      additionalProperties: false,
    },
  },
];

const ROUTINE_TOOLS: McpToolSpec[] = [
  {
    name: "routine_list",
    description: "Liste toutes les routines automatiques planifiées sur la VM de l'utilisateur.",
    inputSchema: {
      type: "object",
      properties: {},
      additionalProperties: false,
    },
  },
  {
    name: "routine_create",
    description:
      "Crée une routine automatique récurrente exécutée en arrière-plan (ex: brief matinal, veille prix, résumé emails).",
    inputSchema: {
      type: "object",
      properties: {
        name: { type: "string", description: "Nom court lisible (ex: 'Brief matinal')." },
        cron: {
          type: "string",
          description: "Expression cron 5 champs (ex: '0 8 * * *' tous les jours à 8h, '30 8 * * 1-5' jours ouvrés à 8h30, '0 */6 * * *' toutes les 6h).",
        },
        prompt: { type: "string", description: "Instruction complète que Ruzu exécutera à chaque déclenchement." },
      },
      required: ["name", "cron", "prompt"],
      additionalProperties: false,
    },
  },
  {
    name: "routine_toggle",
    description: "Active ou met en pause une routine existante par son id.",
    inputSchema: {
      type: "object",
      properties: {
        id: { type: "string" },
        enabled: { type: "boolean" },
      },
      required: ["id", "enabled"],
      additionalProperties: false,
    },
  },
  {
    name: "routine_delete",
    description: "Supprime une routine planifiée par son id.",
    inputSchema: {
      type: "object",
      properties: {
        id: { type: "string" },
      },
      required: ["id"],
      additionalProperties: false,
    },
  },
  {
    name: "reminder_create",
    description:
      "Crée un rappel ponctuel unique qui se déclenchera automatiquement à une date/heure précise puis se désactivera.",
    inputSchema: {
      type: "object",
      properties: {
        name: { type: "string", description: "Nom court lisible du rappel." },
        runAtIso: { type: "string", description: "Date/heure cible au format ISO 8601 (ex: 2026-12-20T18:00:00+01:00)." },
        prompt: { type: "string", description: "Instruction ou message à rappeler au moment prévu." },
        threadId: { type: "string", description: "Fil cible optionnel (défaut: 'main')." },
      },
      required: ["name", "runAtIso", "prompt"],
      additionalProperties: false,
    },
  },
  {
    name: "watcher_create",
    description:
      "Crée une veille proactive silencieuse qui s'exécute périodiquement et ne prévient l'utilisateur que si quelque chose de nouveau ou d'important survient (sinon répond [NOTHING_NEW]).",
    inputSchema: {
      type: "object",
      properties: {
        name: { type: "string", description: "Nom court de la veille (ex: 'Veille Emails importants')." },
        cron: { type: "string", description: "Expression cron 5 champs (ex: '*/15 * * * *' ou '0 */4 * * *')." },
        prompt: { type: "string", description: "Instruction de veille utilisant watcher_get_state et watcher_save_state." },
        threadId: { type: "string", description: "Fil cible optionnel (défaut: 'main')." },
      },
      required: ["name", "cron", "prompt"],
      additionalProperties: false,
    },
  },
  {
    name: "watcher_get_state",
    description:
      "Lit l'état persistant (repères/watermarks) d'une veille proactive pour éviter les alertes en double.",
    inputSchema: {
      type: "object",
      properties: {
        routineId: { type: "string", description: "Identifiant de la routine/veille." },
      },
      required: ["routineId"],
      additionalProperties: false,
    },
  },
  {
    name: "watcher_save_state",
    description:
      "Sauvegarde l'état persistant (ex: derniers IDs d'emails, événements ou prix vus) d'une veille proactive.",
    inputSchema: {
      type: "object",
      properties: {
        routineId: { type: "string", description: "Identifiant de la routine/veille." },
        state: { type: "object", description: "Objet JSON contenant les repères sauvegardés." },
      },
      required: ["routineId", "state"],
      additionalProperties: false,
    },
  },
];

const ARTIFACT_TOOLS: McpToolSpec[] = [
  {
    name: "artifact_publish",
    description:
      "Publie un fichier généré dans l'espace de travail (Markdown, CSV, PDF, image, archive…) pour que l'utilisateur puisse le télécharger directement depuis son mobile ou le web.",
    inputSchema: {
      type: "object",
      properties: {
        filePath: { type: "string", description: "Chemin du fichier dans l'espace de travail (sans '..')." },
        title: { type: "string", description: "Titre lisible optionnel." },
        threadId: { type: "string", description: "Identifiant du fil associé (défaut: 'main')." },
      },
      required: ["filePath"],
      additionalProperties: false,
    },
  },
];

const VISUAL_TOOLS: McpToolSpec[] = [
  {
    name: "ui_show_image",
    description:
      "Affiche une image directement dans la conversation (image générée dans /workspace, URL HTTPS publique d'image, ou capture instantanée de la page ouverte dans le navigateur avec captureBrowser: true).",
    inputSchema: {
      type: "object",
      properties: {
        filePath: { type: "string", description: "Chemin d'une image dans l'espace de travail (PNG, JPG, WebP, GIF, SVG)." },
        url: { type: "string", description: "URL HTTPS publique directe d'une image à afficher (max 4 Mo)." },
        captureBrowser: { type: "boolean", description: "True pour capturer et afficher la page actuellement ouverte dans le navigateur." },
        title: { type: "string", description: "Titre court optionnel." },
        caption: { type: "string", description: "Légende affichée sous l'image." },
        openBrowser: { type: "boolean", description: "True pour proposer un bouton « Ouvrir le navigateur » sous l'image." },
        threadId: { type: "string", description: "Identifiant du fil cible (défaut: 'main')." },
      },
      additionalProperties: false,
    },
  },
  {
    name: "ui_show_card",
    description:
      "Affiche un bloc visuel riche directement dans la conversation : indicateurs clés ('metrics'), tableau comparatif ('table'), graphique natif ('chart'), carte structurée/récap/navigateur ('card') ou widget interactif/diagramme SVG/HTML autonome ('html').",
    inputSchema: {
      type: "object",
      properties: {
        kind: {
          type: "string",
          enum: ["metrics", "table", "chart", "card", "html"],
          description: "Type de bloc visuel.",
        },
        title: { type: "string", description: "Titre de la carte." },
        subtitle: { type: "string", description: "Sous-titre optionnel." },
        badge: { type: "string", description: "Petit badge de statut (ex: 'En direct', '3 nouveaux')." },
        caption: { type: "string", description: "Note ou source en pied de carte." },
        metrics: {
          type: "array",
          description: "Pour kind='metrics' : liste de 1 à 6 indicateurs {label, value, delta?, tone?}.",
          items: {
            type: "object",
            properties: {
              label: { type: "string" },
              value: { type: "string" },
              delta: { type: "string" },
              tone: { type: "string", enum: ["positive", "accent", "neutral"] },
            },
            required: ["label", "value"],
          },
        },
        headers: {
          type: "array",
          description: "Pour kind='table' : en-têtes de colonnes.",
          items: { type: "string" },
        },
        rows: {
          type: "array",
          description: "Pour kind='table' : lignes de données.",
          items: { type: "array", items: { type: "string" } },
        },
        chartType: {
          type: "string",
          enum: ["bar", "line", "progress"],
          description: "Pour kind='chart' : barres, courbe ou progression.",
        },
        unit: { type: "string", description: "Unité des valeurs du graphique (ex: '€', '%', 'h')." },
        series: {
          type: "array",
          description: "Pour kind='chart' : points {label, value, color?}.",
          items: {
            type: "object",
            properties: {
              label: { type: "string" },
              value: { type: "number" },
              color: { type: "string", enum: ["positive", "accent", "neutral"] },
            },
            required: ["label", "value"],
          },
        },
        items: {
          type: "array",
          description: "Pour kind='card' : éléments structurés {label, value?, detail?, badge?, checked?}.",
          items: {
            type: "object",
            properties: {
              label: { type: "string" },
              value: { type: "string" },
              detail: { type: "string" },
              badge: { type: "string" },
              checked: { type: "boolean" },
            },
            required: ["label"],
          },
        },
        actionLabel: { type: "string", description: "Libellé d'un bouton d'action (ex: 'Ouvrir le navigateur' ou 'Voir le lien')." },
        actionUrl: { type: "string", description: "URL HTTPS publique à ouvrir sur clic." },
        openBrowser: { type: "boolean", description: "True pour que le bouton ouvre le navigateur interne Ruzu." },
        html: {
          type: "string",
          description: "Pour kind='html' : fragment HTML/SVG/CSS/JS autonome (variables CSS --bg, --surface, --text, --muted, --accent, --positive disponibles).",
        },
        height: { type: "number", description: "Hauteur initiale souhaitée en dp pour kind='html' (140 à 520)." },
        threadId: { type: "string", description: "Identifiant du fil cible (défaut: 'main')." },
      },
      required: ["kind"],
      additionalProperties: false,
    },
  },
];

const GATEWAY_TOOLS: McpToolSpec[] = [
  {
    name: "gateway_connectors_list",
    description:
      "Dresse l'inventaire centré sur le moteur ACP ACTUELLEMENT ACTIF (plugins installés, serveurs MCP natifs, connecteurs partagés Ruzu, presets OAuth 2.1) et les éventuels autres moteurs déjà installés pour le routage Multi-ACP. Par défaut n'inclut PAS les moteurs non installés (passe includeUninstalled: true uniquement si l'utilisateur demande quels autres moteurs installer).",
    inputSchema: {
      type: "object",
      properties: {
        includeUninstalled: {
          type: "boolean",
          description: "True uniquement si l'utilisateur demande quels autres moteurs peuvent être installés.",
        },
      },
      additionalProperties: false,
    },
  },
  {
    name: "gateway_connect_mcp_oauth",
    description:
      "Lance une connexion OAuth 2.1 universelle (RFC 9728/8414 + DCR + PKCE) vers un serveur MCP (Notion, Linear, Figma, GitHub, Slack, Canva, Stripe, Vercel, Supabase, Cloudflare ou URL HTTPS personnalisée) et affiche dans le chat une carte 1-clic pour l'utilisateur. Une fois connecté, l'outil est partagé automatiquement entre TOUS les agents ACP.",
    inputSchema: {
      type: "object",
      properties: {
        preset: {
          type: "string",
          description: "Preset optionnel : notion, linear, figma, github, slack, canva, stripe, vercel, supabase, cloudflare.",
        },
        name: { type: "string", description: "Nom d'affichage du service (ex: 'Notion')." },
        url: { type: "string", description: "URL HTTPS du serveur MCP (optionnelle si preset fourni)." },
        scope: { type: "string", description: "Scopes OAuth optionnels." },
        clientId: { type: "string", description: "Client ID OAuth optionnel (si le serveur ne supporte pas DCR)." },
        threadId: { type: "string", description: "Fil cible (défaut: 'main')." },
      },
      additionalProperties: false,
    },
  },
  {
    name: "gateway_plugin_manage",
    description:
      "Installe, active, désactive ou désinstalle un plugin natif sur un moteur ACP (agy ou claude), recharge automatiquement les outils ACP, et détecte si une phase d'authentification est requise.",
    inputSchema: {
      type: "object",
      properties: {
        action: { type: "string", enum: ["install", "enable", "disable", "uninstall"] },
        target: { type: "string", description: "Identifiant ou nom du plugin (ex: 'notion@marketplace' ou 'my-plugin')." },
        engineId: {
          type: "string",
          enum: ["agy", "claude"],
          description: "Moteur ACP cible (défaut: moteur actif).",
        },
        threadId: { type: "string" },
      },
      required: ["action", "target"],
      additionalProperties: false,
    },
  },
  {
    name: "gateway_bridge_mcp",
    description:
      "Partage un serveur MCP (HTTP ou stdio) découvert dans la configuration d'un agent (agy, claude, codex, opencode) vers la Passerelle Ruzu afin que TOUS les autres agents ACP y aient accès automatiquement.",
    inputSchema: {
      type: "object",
      properties: {
        engineId: { type: "string", enum: ["agy", "claude", "codex", "opencode"] },
        mcpName: { type: "string", description: "Nom exact du serveur MCP tel que retourné par gateway_connectors_list." },
      },
      required: ["engineId", "mcpName"],
      additionalProperties: false,
    },
  },
  {
    name: "gateway_auth_relay",
    description:
      "Relaye une étape d'authentification externe (OAuth mobile, Device Code RFC 8628, ou callback localhost/127.0.0.1 ouvert directement dans le navigateur de la VM) en affichant une carte d'action claire dans le chat.",
    inputSchema: {
      type: "object",
      properties: {
        service: { type: "string", description: "Nom du service ou plugin à authentifier." },
        url: { type: "string", description: "URL HTTPS publique de connexion ou de vérification." },
        userCode: { type: "string", description: "Code à saisir si flux Device Code (ex: 'WDJB-MJHT')." },
        mode: {
          type: "string",
          enum: ["auto", "mobile_oauth", "device_code", "vm_browser"],
          description: "'auto' détecte automatiquement si un redirect_uri localhost impose le navigateur VM.",
        },
        threadId: { type: "string" },
      },
      required: ["service"],
      additionalProperties: false,
    },
  },
  {
    name: "acp_delegate",
    description:
      "Routage Multi-ACP : délègue une sous-tâche précise à un autre moteur ACP installé sur la VM (ex: claude, codex, opencode, agy) afin d'exploiter un plugin cloud exclusif de cet agent ou un second avis spécialisé. Profondeur max = 1 (pas de récursion).",
    inputSchema: {
      type: "object",
      properties: {
        targetEngine: { type: "string", enum: ["agy", "claude", "codex", "opencode"] },
        task: { type: "string", description: "Consigne claire et autonome pour l'agent cible." },
        context: { type: "string", description: "Contexte factuel utile (optionnel)." },
        threadId: { type: "string" },
      },
      required: ["targetEngine", "task"],
      additionalProperties: false,
    },
  },
];

interface PendingMcpOAuth {
  state: string;
  codeVerifier: string;
  displayName: string;
  mcpUrl: string;
  tokenEndpoint: string;
  clientId: string;
  clientSecret?: string;
  redirectUri: string;
  autonomy: ConnectorAutonomy;
  createdAt: number;
}

export interface ActiveSentinelSession {
  connectorId: string;
  displayName: string;
  expiresAt: number;
  remainingSeconds: number;
}

export interface ConnectorManagerHooks {
  onMemoriesChanged?: () => void;
  onProfileChanged?: () => void;
  onRoutinesChanged?: () => void;
  onActivity?: () => void;
  onSentinelSessionsChanged?: () => void;
  onRichBlockCreated?: (threadId: string, block: RichBlock) => void;
  captureBrowserImage?: () => Promise<Buffer | null>;
  openUrlInVmBrowser?: (url: string) => Promise<boolean>;
  getPublicVmUrl?: () => string | null;
  getActiveEngineId?: () => AcpEngineId;
  gateway?: AcpConnectorGateway;
  multiAcpRouter?: MultiAcpRouter;
  artifacts?: ArtifactManager;
  remoteMcpOptions?: RemoteMcpClientOptions;
  sessionApprovalTtlMs?: number;
}

const DEFAULT_SESSION_APPROVAL_TTL_MS = 30 * 60_000;

export class ConnectorManager {
  private readonly cipher: ConnectorSecretCipher;
  private readonly pendingGoogleOAuth = new Map<string, PendingGoogleOAuth>();
  private readonly pendingMcpOAuth = new Map<string, PendingMcpOAuth>();
  private readonly sessionApprovals = new Map<string, number>();
  private readonly sessionApprovalTtlMs: number;

  constructor(
    private readonly db: HubDatabase,
    private readonly vault: VaultManager,
    dataDir: string,
    private readonly onChanged?: () => void,
    private readonly hooks?: ConnectorManagerHooks
  ) {
    this.cipher = new ConnectorSecretCipher(dataDir);
    this.sessionApprovalTtlMs = hooks?.sessionApprovalTtlMs ?? DEFAULT_SESSION_APPROVAL_TTL_MS;
    this.ensureDefaults();
  }

  private recordActivity(
    category: ActivityCategory,
    toolName: string,
    title: string,
    detail = "",
    status: ActivityStatus = "ok"
  ): void {
    try {
      this.db.addActivity({ category, toolName, title, detail, status });
      this.hooks?.onActivity?.();
    } catch {
      // Never block tool execution on audit persistence
    }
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
    if (rec.kind === "web_fetch" || rec.kind === "remote_mcp") return true;
    return Boolean(rec.secretsEnc);
  }

  private parseRemoteConfig(rec: StoredConnectorRecord): RemoteMcpConfig {
    try {
      const parsed = JSON.parse(rec.configJson || "{}") as Partial<RemoteMcpConfig>;
      return {
        url: typeof parsed.url === "string" ? parsed.url : "",
        headerName: typeof parsed.headerName === "string" ? parsed.headerName : "Authorization",
        authType:
          parsed.authType === "oauth" || parsed.authType === "bearer" || parsed.authType === "none"
            ? parsed.authType
            : undefined,
        tools: Array.isArray(parsed.tools) ? (parsed.tools as RemoteMcpToolDefinition[]) : [],
      };
    } catch {
      return { url: "", headerName: "Authorization", tools: [] };
    }
  }

  private async resolveRemoteMcpAuthToken(rec: StoredConnectorRecord): Promise<{
    authToken?: string;
    headerName?: string;
  }> {
    const cfg = this.parseRemoteConfig(rec);
    const secrets = rec.secretsEnc ? this.cipher.decryptJson<RemoteMcpSecrets>(rec.secretsEnc) : null;
    if (!secrets) {
      return { headerName: cfg.headerName };
    }
    if (secrets.authType !== "oauth") {
      return {
        authToken: secrets.authToken || secrets.accessToken,
        headerName: secrets.headerName || cfg.headerName,
      };
    }

    const now = Date.now();
    const currentAccess = secrets.accessToken || secrets.authToken;
    const needsRefresh = Boolean(
      secrets.refreshToken &&
        secrets.tokenEndpoint &&
        secrets.clientId &&
        (!currentAccess || (typeof secrets.expiresAt === "number" && secrets.expiresAt - now < 60_000))
    );
    if (!needsRefresh) {
      return { authToken: currentAccess, headerName: "Authorization" };
    }

    const refreshed = await refreshMcpOAuthToken(
      {
        tokenEndpoint: secrets.tokenEndpoint!,
        refreshToken: secrets.refreshToken!,
        clientId: secrets.clientId!,
        clientSecret: secrets.clientSecret,
        resourceUrl: secrets.resourceUrl || cfg.url,
      },
      this.hooks?.remoteMcpOptions
    );
    const updatedSecrets: RemoteMcpSecrets = {
      ...secrets,
      authType: "oauth",
      accessToken: refreshed.accessToken,
      authToken: refreshed.accessToken,
      refreshToken: refreshed.refreshToken || secrets.refreshToken,
      expiresAt: refreshed.expiresAt ?? secrets.expiresAt,
      scope: refreshed.scope ?? secrets.scope,
    };
    this.db.upsertConnector({
      id: rec.id,
      kind: rec.kind,
      displayName: rec.displayName,
      enabled: rec.enabled,
      autonomy: rec.autonomy,
      accountLabel: rec.accountLabel,
      configJson: rec.configJson,
      secretsEnc: this.cipher.encryptJson(updatedSecrets as unknown as Record<string, unknown>),
    });
    return { authToken: refreshed.accessToken, headerName: "Authorization" };
  }

  listPublicConnectors(): PublicConnectorView[] {
    const allRecords = this.db.listConnectors();
    const byId = new Map(allRecords.map((r) => [r.id, r]));

    const google = byId.get("google_workspace") ?? null;
    const googleCfg = google ? (JSON.parse(google.configJson || "{}") as { mode?: "byo" | "relay" }) : {};
    const email = byId.get("email_imap") ?? null;
    const webFetch = byId.get("web_fetch") ?? null;

    const list: PublicConnectorView[] = [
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
        remoteUrl: null,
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
        remoteUrl: null,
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
        remoteUrl: null,
        capabilities: ["HTML → Texte", "JSON", "Anti-SSRF"],
        toolsCount: WEB_FETCH_TOOLS.length,
        updatedAt: webFetch?.updatedAt ?? 0,
      },
    ];

    for (const rec of allRecords) {
      if (rec.kind !== "remote_mcp") continue;
      const cfg = this.parseRemoteConfig(rec);
      let hostLabel = rec.accountLabel;
      if (!hostLabel && cfg.url) {
        try {
          hostLabel = new URL(cfg.url).hostname;
        } catch {
          hostLabel = cfg.url;
        }
      }
      list.push({
        id: rec.id,
        kind: "remote_mcp",
        displayName: rec.displayName,
        description: `Serveur MCP distant · ${hostLabel || cfg.url}`,
        connected: true,
        enabled: rec.enabled,
        autonomy: rec.autonomy,
        accountLabel: hostLabel,
        authMode: cfg.authType === "oauth" ? "oauth_mcp" : "remote_mcp",
        remoteUrl: cfg.url || null,
        capabilities: cfg.tools.map((t) => t.name),
        toolsCount: cfg.tools.length,
        updatedAt: rec.updatedAt,
      });
    }

    return list;
  }

  getEmailPresets() {
    return Object.values(EMAIL_PRESETS);
  }

  getRemoteMcpPresets(): RemoteMcpPreset[] {
    return REMOTE_MCP_PRESETS;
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
    // Clear any cached 30-min session approval if autonomy changed or connector disabled
    const hadSession = this.sessionApprovals.has(id);
    if (patch.autonomy !== undefined || enabled === false) {
      this.sessionApprovals.delete(id);
    }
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
    if (hadSession && !this.sessionApprovals.has(id)) {
      this.hooks?.onSentinelSessionsChanged?.();
    }
    this.onChanged?.();
    return this.listPublicConnectors().find((c) => c.id === id) ?? null;
  }

  disconnectConnector(id: string): boolean {
    const hadSession = this.sessionApprovals.delete(id);
    if (hadSession) {
      this.hooks?.onSentinelSessionsChanged?.();
    }
    if (id === "web_fetch") {
      this.updateConnector("web_fetch", { enabled: false });
      return true;
    }
    const ok = this.db.deleteConnector(id);
    if (ok) this.onChanged?.();
    return ok;
  }

  listActiveSentinelSessions(): ActiveSentinelSession[] {
    const now = Date.now();
    const active: ActiveSentinelSession[] = [];
    for (const [connectorId, expiresAt] of this.sessionApprovals.entries()) {
      if (expiresAt <= now) {
        this.sessionApprovals.delete(connectorId);
        continue;
      }
      const rec = this.db.getConnector(connectorId);
      const displayName = rec?.displayName || connectorId;
      active.push({
        connectorId,
        displayName,
        expiresAt,
        remainingSeconds: Math.max(0, Math.ceil((expiresAt - now) / 1000)),
      });
    }
    active.sort((a, b) => a.expiresAt - b.expiresAt);
    return active;
  }

  revokeSentinelSession(connectorId: string): boolean {
    const cleanId = (connectorId || "").trim();
    if (!cleanId) return false;
    const existed = this.sessionApprovals.delete(cleanId);
    if (!existed) return false;
    const rec = this.db.getConnector(cleanId);
    const displayName = rec?.displayName || cleanId;
    this.recordActivity(
      "sentinel",
      "sentinel_session_revoke",
      `Session Sentinel révoquée · ${displayName}`,
      "Autorisation temporaire 30 min annulée par l'utilisateur.",
      "ok"
    );
    this.hooks?.onSentinelSessionsChanged?.();
    return true;
  }

  // ---- Remote MCP Connectors (Streamable HTTP JSON-RPC 2.0 + SSRF Protection) ----

  async addRemoteMcpConnector(input: {
    name: string;
    url: string;
    authToken?: string;
    headerName?: string;
    autonomy?: ConnectorAutonomy;
    skipVerify?: boolean;
    tools?: RemoteMcpToolDefinition[];
  }): Promise<PublicConnectorView> {
    const displayName = (input.name || "").trim().slice(0, 80);
    const rawUrl = (input.url || "").trim();
    if (!displayName) {
      throw new Error("Nom du serveur MCP requis.");
    }
    if (!rawUrl) {
      throw new Error("URL du serveur MCP requise.");
    }

    // ALWAYS enforce SSRF protection before storing or connecting (even when skipVerify is true)
    const assertUrl = this.hooks?.remoteMcpOptions?.assertUrl ?? assertSafePublicUrl;
    const parsedUrl = await assertUrl(rawUrl);
    const headerName = sanitizeHeaderName(input.headerName);
    const authToken = typeof input.authToken === "string" ? input.authToken.trim() : "";

    let discoveredTools: RemoteMcpToolDefinition[] = Array.isArray(input.tools) ? input.tools : [];
    if (!input.skipVerify) {
      discoveredTools = await discoverRemoteMcpTools(
        { url: parsedUrl.toString(), authToken: authToken || undefined, headerName },
        this.hooks?.remoteMcpOptions
      );
    }

    const baseSlug = slugifyRemoteMcpName(displayName);
    let id = `mcp_${baseSlug}`;
    if (this.db.getConnector(id)) {
      id = `mcp_${baseSlug}-${crypto.randomBytes(2).toString("hex")}`;
    }

    const autonomy: ConnectorAutonomy =
      input.autonomy === "readonly" || input.autonomy === "autonomous"
        ? input.autonomy
        : "ask_before_write";

    const secretsEnc = authToken
      ? this.cipher.encryptJson({ authToken, headerName } satisfies RemoteMcpSecrets as unknown as Record<string, unknown>)
      : null;

    const config: RemoteMcpConfig = {
      url: parsedUrl.toString(),
      headerName,
      tools: discoveredTools,
    };

    this.db.upsertConnector({
      id,
      kind: "remote_mcp",
      displayName,
      enabled: true,
      autonomy,
      accountLabel: parsedUrl.hostname,
      configJson: JSON.stringify(config),
      secretsEnc,
    });

    this.recordActivity(
      "connector",
      "remote_mcp_connect",
      `MCP connecté · ${displayName}`,
      `${parsedUrl.hostname} (${discoveredTools.length} outil(s))`,
      "ok"
    );
    this.onChanged?.();
    return this.listPublicConnectors().find((c) => c.id === id)!;
  }

  async refreshRemoteMcpConnector(id: string): Promise<PublicConnectorView | null> {
    const rec = this.db.getConnector(id);
    if (!rec || rec.kind !== "remote_mcp") {
      return null;
    }
    const cfg = this.parseRemoteConfig(rec);
    if (!cfg.url) {
      throw new Error("URL du serveur MCP manquante.");
    }
    const resolvedAuth = await this.resolveRemoteMcpAuthToken(rec);
    const tools = await discoverRemoteMcpTools(
      {
        url: cfg.url,
        authToken: resolvedAuth.authToken,
        headerName: resolvedAuth.headerName || cfg.headerName,
      },
      this.hooks?.remoteMcpOptions
    );
    const updatedCfg: RemoteMcpConfig = {
      url: cfg.url,
      headerName: cfg.headerName,
      authType: cfg.authType,
      tools,
    };
    const latestRec = this.db.getConnector(rec.id) || rec;
    this.db.upsertConnector({
      id: latestRec.id,
      kind: latestRec.kind,
      displayName: latestRec.displayName,
      enabled: latestRec.enabled,
      autonomy: latestRec.autonomy,
      accountLabel: latestRec.accountLabel,
      configJson: JSON.stringify(updatedCfg),
      secretsEnc: latestRec.secretsEnc,
    });
    this.recordActivity(
      "connector",
      "remote_mcp_refresh",
      `MCP synchronisé · ${rec.displayName}`,
      `${tools.length} outil(s) découvert(s)`,
      "ok"
    );
    this.onChanged?.();
    return this.listPublicConnectors().find((c) => c.id === id) ?? null;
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

  // ---- Universal MCP OAuth 2.1 (RFC 9728 + RFC 8414 + DCR + PKCE) ----

  async startMcpOAuth(input: {
    preset?: string;
    name?: string;
    url?: string;
    scope?: string;
    clientId?: string;
    clientSecret?: string;
    autonomy?: ConnectorAutonomy;
    publicVmUrl?: string | null;
    useRelayFallback?: boolean;
  }): Promise<{
    authorizeUrl: string;
    state: string;
    mode: "direct_vm" | "relay";
    displayName: string;
    mcpUrl: string;
    redirectUri: string;
  }> {
    const presetObj = input.preset
      ? REMOTE_MCP_PRESETS.find((p) => p.id.toLowerCase() === input.preset!.trim().toLowerCase())
      : undefined;
    const rawUrl = (input.url || presetObj?.defaultUrl || "").trim();
    if (!rawUrl) {
      throw new Error("URL du serveur MCP requise (ou preset valide : notion, linear, figma, github, slack, etc.).");
    }
    const assertUrl = this.hooks?.remoteMcpOptions?.assertUrl ?? assertSafePublicUrl;
    const parsedMcp = await assertUrl(rawUrl);
    const displayName = (input.name || presetObj?.name || parsedMcp.hostname).trim().slice(0, 80);

    const meta = await discoverMcpOAuthMetadata(parsedMcp.toString(), this.hooks?.remoteMcpOptions);

    const cleanVmUrl = (input.publicVmUrl || this.hooks?.getPublicVmUrl?.() || "").trim().replace(/\/+$/, "");
    const relayBase = (process.env.RUZU_AUTH_RELAY_URL || "https://auth.ruzu.me").trim().replace(/\/+$/, "");
    const useDirectVm = Boolean(cleanVmUrl && /^https:\/\//i.test(cleanVmUrl) && !input.useRelayFallback);
    const redirectUri = useDirectVm
      ? `${cleanVmUrl}/api/connectors/mcp-oauth/callback`
      : `${relayBase}/mcp/callback`;

    let clientId = (input.clientId || "").trim();
    let clientSecret = (input.clientSecret || "").trim() || undefined;
    if (!clientId) {
      if (!meta.registrationEndpoint) {
        throw new Error(
          `Le serveur OAuth de ${displayName} ne supporte pas l'enregistrement dynamique (DCR). Fournis un Client ID ou connecte-le en mode Clé API / Bearer.`
        );
      }
      const reg = await registerMcpOAuthClient(
        meta.registrationEndpoint,
        redirectUri,
        this.hooks?.remoteMcpOptions
      );
      clientId = reg.clientId;
      clientSecret = reg.clientSecret;
    }

    const { codeVerifier, codeChallenge } = generateMcpPkcePair();
    const state = crypto.randomBytes(24).toString("hex");
    const effectiveScope = (input.scope || "").trim() || (meta.scopesSupported.length > 0 ? meta.scopesSupported.slice(0, 12).join(" ") : undefined);
    const authorizeUrl = buildMcpAuthorizeUrl({
      authorizationEndpoint: meta.authorizationEndpoint,
      clientId,
      redirectUri,
      state,
      codeChallenge,
      resourceUrl: meta.resourceUrl,
      scope: effectiveScope,
    });

    // Expire pending OAuth states older than 10 min
    const cutoff = Date.now() - 10 * 60_000;
    for (const [k, v] of this.pendingMcpOAuth.entries()) {
      if (v.createdAt < cutoff) this.pendingMcpOAuth.delete(k);
    }

    this.pendingMcpOAuth.set(state, {
      state,
      codeVerifier,
      displayName,
      mcpUrl: meta.resourceUrl,
      tokenEndpoint: meta.tokenEndpoint,
      clientId,
      clientSecret,
      redirectUri,
      autonomy: input.autonomy === "readonly" || input.autonomy === "autonomous" ? input.autonomy : "ask_before_write",
      createdAt: Date.now(),
    });

    return {
      authorizeUrl,
      state,
      mode: useDirectVm ? "direct_vm" : "relay",
      displayName,
      mcpUrl: meta.resourceUrl,
      redirectUri,
    };
  }

  async completeMcpOAuth(input: { state: string; code: string; skipVerify?: boolean }): Promise<PublicConnectorView> {
    const pending = this.pendingMcpOAuth.get(input.state);
    if (!pending) {
      throw new Error("Session OAuth MCP expirée ou introuvable. Relance la connexion.");
    }
    this.pendingMcpOAuth.delete(input.state);

    const tokens = await exchangeMcpOAuthCode(
      {
        tokenEndpoint: pending.tokenEndpoint,
        code: input.code,
        codeVerifier: pending.codeVerifier,
        redirectUri: pending.redirectUri,
        clientId: pending.clientId,
        clientSecret: pending.clientSecret,
        resourceUrl: pending.mcpUrl,
      },
      this.hooks?.remoteMcpOptions
    );

    let discoveredTools: RemoteMcpToolDefinition[] = [];
    if (!input.skipVerify) {
      discoveredTools = await discoverRemoteMcpTools(
        {
          url: pending.mcpUrl,
          authToken: tokens.accessToken,
          headerName: "Authorization",
        },
        this.hooks?.remoteMcpOptions
      );
    }

    const hostLabel = (() => {
      try {
        return new URL(pending.mcpUrl).hostname;
      } catch {
        return pending.mcpUrl;
      }
    })();

    // Reuse existing connector ID if same URL already connected
    const normUrl = pending.mcpUrl.replace(/\/+$/, "").toLowerCase();
    const existingSame = this.db
      .listConnectors()
      .find((c) => c.kind === "remote_mcp" && this.parseRemoteConfig(c).url.replace(/\/+$/, "").toLowerCase() === normUrl);

    const baseSlug = slugifyRemoteMcpName(pending.displayName);
    let id = existingSame?.id || `mcp_${baseSlug}`;
    if (!existingSame && this.db.getConnector(id)) {
      id = `mcp_${baseSlug}-${crypto.randomBytes(2).toString("hex")}`;
    }

    const secrets: RemoteMcpSecrets = {
      authType: "oauth",
      authToken: tokens.accessToken,
      accessToken: tokens.accessToken,
      refreshToken: tokens.refreshToken,
      expiresAt: tokens.expiresAt,
      tokenEndpoint: pending.tokenEndpoint,
      clientId: pending.clientId,
      clientSecret: pending.clientSecret,
      scope: tokens.scope,
      resourceUrl: pending.mcpUrl,
      headerName: "Authorization",
    };

    const config: RemoteMcpConfig = {
      url: pending.mcpUrl,
      headerName: "Authorization",
      authType: "oauth",
      tools: discoveredTools,
    };

    this.db.upsertConnector({
      id,
      kind: "remote_mcp",
      displayName: pending.displayName,
      enabled: true,
      autonomy: existingSame?.autonomy ?? pending.autonomy,
      accountLabel: `${hostLabel} · OAuth`,
      configJson: JSON.stringify(config),
      secretsEnc: this.cipher.encryptJson(secrets as unknown as Record<string, unknown>),
    });

    this.recordActivity(
      "connector",
      "mcp_oauth_connect",
      `MCP OAuth connecté · ${pending.displayName}`,
      `${hostLabel} (${discoveredTools.length} outil(s), partagé sur tous les agents ACP)`,
      "ok"
    );
    this.onChanged?.();
    return this.listPublicConnectors().find((c) => c.id === id)!;
  }

  // ---- ACP Connector Gateway & Multi-ACP Helpers ----

  async getGatewayOverview(): Promise<{
    activeEngineId: AcpEngineId;
    sharedConnectors: PublicConnectorView[];
    engines: EngineGatewayInventory[];
    bridgedStdio: BridgedStdioRecord[];
    multiAcpActiveWorkers: AcpEngineId[];
  }> {
    const sharedConnectors = this.listPublicConnectors();
    const sharedUrls = new Map<string, string>();
    for (const c of sharedConnectors) {
      if (c.kind === "remote_mcp" && c.remoteUrl) {
        sharedUrls.set(c.id, c.remoteUrl);
      }
    }
    const discovered = this.hooks?.gateway
      ? await this.hooks.gateway.discoverAllEngines(sharedUrls)
      : {
          activeEngineId: (this.hooks?.getActiveEngineId?.() ?? "agy") as AcpEngineId,
          engines: [],
          bridgedStdio: [],
        };
    return {
      activeEngineId: discovered.activeEngineId,
      sharedConnectors,
      engines: discovered.engines,
      bridgedStdio: discovered.bridgedStdio,
      multiAcpActiveWorkers: this.hooks?.multiAcpRouter?.activeWorkerEngines ?? [],
    };
  }

  async manageGatewayPlugin(input: {
    engineId?: AcpEngineId;
    action: "install" | "enable" | "disable" | "uninstall";
    target: string;
    requireSentinel?: boolean;
    threadId?: string;
  }) {
    if (!this.hooks?.gateway) {
      throw new Error("Passerelle ACP non initialisée sur ce serveur.");
    }
    const engineId = input.engineId || this.hooks.getActiveEngineId?.() || "agy";
    if (input.requireSentinel && (input.action === "install" || input.action === "uninstall")) {
      const approval = await this.vault.requestActionApproval({
        title: input.action === "install" ? `Installer le plugin ${input.target} ?` : `Désinstaller ${input.target} ?`,
        message: `Moteur ACP : ${engineId}`,
        previewFields: [
          { label: "Moteur", value: engineId },
          { label: "Action", value: input.action },
          { label: "Plugin", value: input.target },
        ],
        options: [
          { id: "approve", label: input.action === "install" ? "Installer" : "Désinstaller" },
        ],
        allowCancel: true,
      });
      if (!approval.ok || approval.status !== "choice_selected") {
        this.recordActivity("sentinel", "gateway_plugin_manage", `Plugin ${input.action} refusé`, `${engineId}:${input.target}`, "denied");
        return { ok: false, blocked: true, reason: "Action refusée par l'utilisateur." };
      }
    }

    const res = await this.hooks.gateway.manageEnginePlugin({
      engineId,
      action: input.action,
      target: input.target,
    });
    this.recordActivity(
      "connector",
      "gateway_plugin_manage",
      `Plugin ${input.action} · ${input.target}`,
      `Moteur ${engineId}`,
      "ok"
    );
    this.onChanged?.();

    if (res.detectedAuthUrl && input.threadId) {
      await this.relayExternalAuth({
        service: input.target,
        url: res.detectedAuthUrl,
        mode: res.detectedLocalhostAuth ? "vm_browser" : "auto",
        threadId: input.threadId,
      }).catch(() => {});
    }
    return res;
  }

  async bridgeGatewayMcp(input: {
    engineId: AcpEngineId;
    mcpName: string;
    skipVerify?: boolean;
  }) {
    if (!this.hooks?.gateway) {
      throw new Error("Passerelle ACP non initialisée sur ce serveur.");
    }
    const bridged = this.hooks.gateway.bridgeDiscoveredMcp({
      engineId: input.engineId,
      mcpName: input.mcpName,
    });
    if (bridged.kind === "http") {
      const connector = await this.addRemoteMcpConnector({
        name: bridged.name,
        url: bridged.url,
        skipVerify: Boolean(input.skipVerify),
      });
      this.recordActivity(
        "connector",
        "gateway_bridge_mcp",
        `MCP partagé · ${bridged.name}`,
        `Source ${input.engineId} → tous les agents ACP`,
        "ok"
      );
      return { ok: true, kind: "http" as const, connector };
    }
    this.recordActivity(
      "connector",
      "gateway_bridge_mcp",
      `MCP stdio partagé · ${bridged.record.name}`,
      `Source ${input.engineId} → projeté sur tous les agents ACP`,
      "ok"
    );
    this.onChanged?.();
    return { ok: true, kind: "stdio" as const, record: bridged.record };
  }

  removeBridgedStdio(id: string): boolean {
    if (!this.hooks?.gateway) return false;
    const removed = this.hooks.gateway.removeBridgedStdio(id);
    if (removed) {
      this.recordActivity("connector", "gateway_bridge_remove", `MCP partagé retiré`, id, "ok");
      this.onChanged?.();
    }
    return removed;
  }

  async relayExternalAuth(input: {
    service: string;
    url?: string;
    userCode?: string;
    mode?: "auto" | "mobile_oauth" | "device_code" | "vm_browser";
    threadId?: string;
  }) {
    if (!this.hooks?.gateway) {
      throw new Error("Passerelle ACP non initialisée sur ce serveur.");
    }
    const plan = await this.hooks.gateway.classifyAuthRelay(input);
    const tid = (input.threadId || "main").trim() || "main";
    let openedInVmBrowser = false;
    if (plan.needsVmBrowser && plan.safeUrl && this.hooks.openUrlInVmBrowser) {
      openedInVmBrowser = await this.hooks.openUrlInVmBrowser(plan.safeUrl).catch(() => false);
    }

    const items: RichBlockCardItem[] = [];
    if (plan.userCode) {
      items.push({ label: "Code à saisir", value: plan.userCode, badge: "Device Code" });
    }
    items.push({
      label: "Mode",
      value:
        plan.mode === "vm_browser"
          ? "Navigateur VM (callback localhost)"
          : plan.mode === "device_code"
            ? "Code d'appareil"
            : "OAuth mobile",
    });

    const block: RichBlock = {
      id: `rb_${crypto.randomBytes(6).toString("hex")}`,
      kind: "card",
      title: `Connexion requise · ${plan.service}`,
      subtitle:
        plan.mode === "vm_browser"
          ? "Ce plugin utilise un callback local sur ta VM : valide directement dans le navigateur intégré."
          : plan.mode === "device_code"
            ? "Ouvre le lien ci-dessous et saisis le code affiché."
            : "Autorise l'accès sur ton téléphone ; Ruzu reprendra automatiquement.",
      badge: plan.mode === "vm_browser" ? "Navigateur VM" : "OAuth",
      items,
      actionLabel:
        plan.mode === "vm_browser"
          ? "Ouvrir le navigateur Ruzu"
          : plan.mode === "device_code"
            ? "Ouvrir la page de validation"
            : `Autoriser ${plan.service}`,
      ...(plan.safeUrl && !plan.needsVmBrowser ? { actionUrl: plan.safeUrl } : {}),
      ...(plan.needsVmBrowser ? { openBrowser: true } : {}),
      createdAt: Date.now(),
    };
    const saved = this.db.addRichBlock(tid, block);
    this.hooks.onRichBlockCreated?.(tid, saved);
    this.recordActivity("connector", "gateway_auth_relay", `Relais auth · ${plan.service}`, plan.mode, "ok");
    return {
      ok: true,
      mode: plan.mode,
      service: plan.service,
      openedInVmBrowser,
      block: saved,
    };
  }

  // ---- Dynamic MCP Tools Exposure (Zero Context Bloat) ----

  listActiveMcpTools(): McpToolSpec[] {
    const tools: McpToolSpec[] = [
      ...MEMORY_TOOLS,
      ...ROUTINE_TOOLS,
      ...ARTIFACT_TOOLS,
      ...VISUAL_TOOLS,
      ...GATEWAY_TOOLS,
    ];
    const allRecords = this.db.listConnectors();
    const byId = new Map(allRecords.map((r) => [r.id, r]));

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

    for (const rec of allRecords) {
      if (rec.kind !== "remote_mcp" || !rec.enabled) continue;
      const cfg = this.parseRemoteConfig(rec);
      for (const remoteTool of cfg.tools) {
        tools.push({
          name: `${rec.id}__${remoteTool.name}`,
          description: `[${rec.displayName}] ${remoteTool.description || remoteTool.name}`,
          inputSchema: remoteTool.inputSchema || { type: "object", properties: {} },
        });
      }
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

    // Check active 30-min task-scoped session approval grant for this connector
    const grantedUntil = this.sessionApprovals.get(input.connector.id);
    if (grantedUntil !== undefined) {
      if (grantedUntil > Date.now()) {
        return "proceed";
      }
      this.sessionApprovals.delete(input.connector.id);
    }

    const options = [
      {
        id: "approve",
        label: input.primaryLabel,
        description: input.primaryDescription,
      },
      {
        id: "approve_session",
        label: "Autoriser pour cette tâche (30 min)",
        description: "Ne plus redemander pendant 30 min",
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
    if (decision.selectedId === "approve_session") {
      this.sessionApprovals.set(input.connector.id, Date.now() + this.sessionApprovalTtlMs);
      this.hooks?.onSentinelSessionsChanged?.();
      return "proceed";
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
    // ---- Persistent Memory, Profile & Episodic History Tools (Always Available) ----
    if (name === "memory_list") {
      return { ok: true, memories: this.db.listMemories(100) };
    }
    if (name === "memory_search") {
      const query = String(args.query || "").trim();
      if (!query) throw new Error("Requête de recherche mémoire requise.");
      const category = typeof args.category === "string" ? args.category : undefined;
      const limit = typeof args.limit === "number" && Number.isFinite(args.limit) ? args.limit : 15;
      const memories = this.db.searchMemories({ query, category, limit });
      return { ok: true, memories };
    }
    if (name === "memory_save") {
      const content = String(args.content || "").trim();
      if (!content) throw new Error("Le contenu à mémoriser est requis.");
      const category = typeof args.category === "string" ? (args.category as MemoryCategory) : "fact";
      const pinned = typeof args.pinned === "boolean" ? args.pinned : undefined;
      const memory = this.db.addMemory({ content, category, source: "agent", pinned });
      this.hooks?.onMemoriesChanged?.();
      this.recordActivity("memory", "memory_save", "Mémoire enregistrée", content, "ok");
      return { ok: true, memory };
    }
    if (name === "memory_update") {
      const id = String(args.id || "").trim();
      if (!id) throw new Error("Identifiant mémoire requis.");
      const updated = this.db.updateMemory(id, {
        content: typeof args.content === "string" ? args.content : undefined,
        category: typeof args.category === "string" ? (args.category as MemoryCategory) : undefined,
        pinned: typeof args.pinned === "boolean" ? args.pinned : undefined,
      });
      if (!updated) throw new Error(`Souvenir introuvable : ${id}`);
      this.hooks?.onMemoriesChanged?.();
      this.recordActivity("memory", "memory_update", "Mémoire mise à jour", updated.content, "ok");
      return { ok: true, memory: updated };
    }
    if (name === "memory_delete") {
      const id = String(args.id || "").trim();
      if (!id) throw new Error("Identifiant mémoire requis.");
      const deleted = this.db.deleteMemory(id);
      if (deleted) {
        this.hooks?.onMemoriesChanged?.();
        this.recordActivity("memory", "memory_delete", "Mémoire effacée", id, "ok");
      }
      return { ok: deleted, id };
    }
    if (name === "history_search") {
      const query = String(args.query || "").trim();
      if (!query) throw new Error("Requête de recherche historique requise.");
      const threadId = typeof args.threadId === "string" && args.threadId.trim() ? args.threadId.trim() : undefined;
      const limit = typeof args.limit === "number" && Number.isFinite(args.limit) ? args.limit : 10;
      const results = this.db.searchMessagesCrossThread({ query, threadId, limit });
      return { ok: true, results };
    }
    if (name === "profile_get") {
      return { ok: true, profile: this.db.getUserProfile() };
    }
    if (name === "profile_update") {
      const profile = this.db.updateUserProfile({
        displayName: typeof args.displayName === "string" ? args.displayName : undefined,
        tone: typeof args.tone === "string" ? args.tone : undefined,
        language: typeof args.language === "string" ? args.language : undefined,
        timezone: typeof args.timezone === "string" ? args.timezone : undefined,
        emailSignature: typeof args.emailSignature === "string" ? args.emailSignature : undefined,
        workContext: typeof args.workContext === "string" ? args.workContext : undefined,
        preferencesSummary: typeof args.preferencesSummary === "string" ? args.preferencesSummary : undefined,
      });
      this.hooks?.onProfileChanged?.();
      this.recordActivity("memory", "profile_update", "Profil utilisateur mis à jour", profile.displayName || profile.tone || "Profil", "ok");
      return { ok: true, profile };
    }

    // ---- Routine Scheduler Tools (Always Available) ----
    if (name === "routine_list") {
      return { ok: true, routines: this.db.listRoutines() };
    }
    if (name === "routine_create") {
      const rName = String(args.name || "").trim();
      const rCron = String(args.cron || "").trim();
      const rPrompt = String(args.prompt || "").trim();
      if (!rName || !rCron || !rPrompt) {
        throw new Error("Nom, expression cron et instruction requis.");
      }
      if (!cron.validate(rCron)) {
        throw new Error(`Expression cron invalide : ${rCron}`);
      }
      const routine = this.db.createRoutine({
        id: crypto.randomUUID(),
        name: rName,
        cron: rCron,
        prompt: rPrompt,
      });
      this.hooks?.onRoutinesChanged?.();
      this.recordActivity("routine", "routine_create", `Routine créée · ${rName}`, rCron, "ok");
      return { ok: true, routine };
    }
    if (name === "routine_toggle") {
      const id = String(args.id || "").trim();
      const enabled = Boolean(args.enabled);
      const updated = this.db.updateRoutine(id, { enabled });
      if (!updated) throw new Error(`Routine introuvable : ${id}`);
      this.hooks?.onRoutinesChanged?.();
      this.recordActivity(
        "routine",
        "routine_toggle",
        enabled ? `Routine activée · ${updated.name}` : `Routine en pause · ${updated.name}`,
        updated.cron,
        "ok"
      );
      return { ok: true, routine: updated };
    }
    if (name === "routine_delete") {
      const id = String(args.id || "").trim();
      const existing = this.db.getRoutine(id);
      const deleted = this.db.deleteRoutine(id);
      if (deleted) {
        this.hooks?.onRoutinesChanged?.();
        this.recordActivity("routine", "routine_delete", `Routine supprimée · ${existing?.name || id}`, "", "ok");
      }
      return { ok: deleted, id };
    }
    if (name === "reminder_create") {
      const rName = String(args.name || "").trim();
      const runAtIso = String(args.runAtIso || "").trim();
      const rPrompt = String(args.prompt || "").trim();
      const threadId = typeof args.threadId === "string" && args.threadId.trim() ? args.threadId.trim() : "main";
      if (!rName || !runAtIso || !rPrompt) {
        throw new Error("Nom, date ISO (runAtIso) et instruction requis.");
      }
      const runAt = Date.parse(runAtIso);
      if (!Number.isFinite(runAt)) {
        throw new Error(`Date ISO invalide : ${runAtIso}`);
      }
      const routine = this.db.createRoutine({
        id: crypto.randomUUID(),
        name: rName,
        cron: "",
        prompt: rPrompt,
        enabled: true,
        kind: "once",
        run_at: runAt,
        notify_only_if_relevant: false,
        thread_id: threadId,
      });
      this.hooks?.onRoutinesChanged?.();
      this.recordActivity("routine", "reminder_create", `Rappel programmé · ${rName}`, runAtIso, "ok");
      return { ok: true, routine };
    }
    if (name === "watcher_create") {
      const rName = String(args.name || "").trim();
      const rCron = String(args.cron || "").trim();
      const rPrompt = String(args.prompt || "").trim();
      const threadId = typeof args.threadId === "string" && args.threadId.trim() ? args.threadId.trim() : "main";
      if (!rName || !rCron || !rPrompt) {
        throw new Error("Nom, expression cron et instruction requis.");
      }
      if (!cron.validate(rCron)) {
        throw new Error(`Expression cron invalide : ${rCron}`);
      }
      const routine = this.db.createRoutine({
        id: crypto.randomUUID(),
        name: rName,
        cron: rCron,
        prompt: rPrompt,
        enabled: true,
        kind: "watcher",
        notify_only_if_relevant: true,
        thread_id: threadId,
      });
      this.hooks?.onRoutinesChanged?.();
      this.recordActivity("routine", "watcher_create", `Veille créée · ${rName}`, rCron, "ok");
      return { ok: true, routine };
    }
    if (name === "watcher_get_state") {
      const routineId = String(args.routineId || "").trim();
      if (!routineId) throw new Error("routineId requis.");
      const routine = this.db.getRoutine(routineId);
      if (!routine) throw new Error(`Veille introuvable : ${routineId}`);
      return { ok: true, routineId, state: this.db.getRoutineState(routineId) };
    }
    if (name === "watcher_save_state") {
      const routineId = String(args.routineId || "").trim();
      if (!routineId) throw new Error("routineId requis.");
      const state =
        args.state && typeof args.state === "object" && !Array.isArray(args.state)
          ? (args.state as Record<string, unknown>)
          : {};
      const updated = this.db.setRoutineState(routineId, state);
      if (!updated) throw new Error(`Veille introuvable : ${routineId}`);
      return { ok: true, routineId, state };
    }

    // ---- Artifacts & Deliverables Tool (Always Available) ----
    if (name === "artifact_publish") {
      if (!this.hooks?.artifacts) {
        throw new Error("Le gestionnaire de fichiers n'est pas configuré.");
      }
      const filePath = String(args.filePath || "").trim();
      const title = typeof args.title === "string" ? args.title : undefined;
      const threadId = typeof args.threadId === "string" && args.threadId.trim() ? args.threadId.trim() : "main";
      const artifact = this.hooks.artifacts.publish({ filePath, title, threadId });
      this.recordActivity(
        "connector",
        "artifact_publish",
        `Fichier publié · ${artifact.title}`,
        `${artifact.filename} (${artifact.sizeBytes} o)`,
        "ok"
      );
      return { ok: true, artifact };
    }

    // ---- Rich Inline Media & Visual Output Tools (Always Available) ----
    if (name === "ui_show_image") {
      if (!this.hooks?.artifacts) {
        throw new Error("Le gestionnaire de médias n'est pas configuré.");
      }
      const threadId = typeof args.threadId === "string" && args.threadId.trim() ? args.threadId.trim() : "main";
      const title = typeof args.title === "string" ? args.title.trim().slice(0, 120) : undefined;
      const caption = typeof args.caption === "string" ? args.caption.trim().slice(0, 280) : undefined;
      const openBrowser = args.openBrowser === true;
      const filePath = typeof args.filePath === "string" ? args.filePath.trim() : "";
      const rawUrl = typeof args.url === "string" ? args.url.trim() : "";
      const captureBrowser = args.captureBrowser === true;

      let artifact;
      if (captureBrowser) {
        if (!this.hooks.captureBrowserImage) {
          throw new Error("La capture du navigateur n'est pas disponible.");
        }
        const jpeg = await this.hooks.captureBrowserImage();
        if (!jpeg || jpeg.length === 0) {
          throw new Error("Impossible de capturer le navigateur (aucune page active ou coffre-fort actif).");
        }
        artifact = this.hooks.artifacts.publishBuffer({
          bytes: jpeg,
          filename: "browser-capture.jpg",
          title: title || "Capture du navigateur",
          threadId,
        });
      } else if (filePath) {
        artifact = this.hooks.artifacts.publish({ filePath, title, threadId });
        if (!/^image\/(png|jpeg|webp|gif|svg\+xml)$/i.test(artifact.mimeType)) {
          throw new Error(`Type de fichier non image (${artifact.mimeType}). Utilise artifact_publish pour les documents.`);
        }
      } else if (rawUrl) {
        const parsed = await assertSafePublicUrl(rawUrl);
        const fetchFn = this.hooks.remoteMcpOptions?.fetchImpl ?? fetch;
        const controller = new AbortController();
        const timer = setTimeout(() => controller.abort(), 12_000);
        try {
          const resp = await fetchFn(parsed.toString(), {
            headers: { Accept: "image/*" },
            signal: controller.signal,
          });
          if (!resp.ok) {
            throw new Error(`Téléchargement image refusé (HTTP ${resp.status}).`);
          }
          const ct = (resp.headers.get("content-type") || "").split(";")[0].trim().toLowerCase();
          const extMap: Record<string, string> = {
            "image/png": ".png",
            "image/jpeg": ".jpg",
            "image/jpg": ".jpg",
            "image/webp": ".webp",
            "image/gif": ".gif",
          };
          const ext = extMap[ct];
          if (!ext) {
            throw new Error(`Le lien ne renvoie pas une image supportée (${ct || "inconnu"}).`);
          }
          const buf = Buffer.from(await resp.arrayBuffer());
          if (buf.length === 0 || buf.length > 4 * 1024 * 1024) {
            throw new Error("Image vide ou supérieure à 4 Mo.");
          }
          artifact = this.hooks.artifacts.publishBuffer({
            bytes: buf,
            filename: `image${ext}`,
            title: title || parsed.hostname,
            threadId,
          });
        } finally {
          clearTimeout(timer);
        }
      } else {
        throw new Error("Indique filePath, url ou captureBrowser: true.");
      }

      const block: RichBlock = this.db.addRichBlock(threadId, {
        id: `vis_${crypto.randomBytes(6).toString("hex")}`,
        kind: "image",
        ...(title ? { title } : {}),
        ...(caption ? { caption } : {}),
        imageUrl: artifact.downloadUrl,
        mimeType: artifact.mimeType,
        artifactId: artifact.id,
        ...(openBrowser || captureBrowser ? { openBrowser: true, actionLabel: "Ouvrir le navigateur" } : {}),
      });
      this.hooks.onRichBlockCreated?.(threadId, block);
      this.recordActivity("connector", "ui_show_image", `Image affichée · ${title || artifact.filename}`, artifact.mimeType, "ok");
      return { ok: true, block };
    }

    if (name === "ui_show_card") {
      const threadId = typeof args.threadId === "string" && args.threadId.trim() ? args.threadId.trim() : "main";
      const rawKind = String(args.kind || "").trim().toLowerCase();
      const validKinds = new Set<RichBlockKind>(["metrics", "table", "chart", "card", "html"]);
      if (!validKinds.has(rawKind as RichBlockKind)) {
        throw new Error("Type de carte invalide (attendu : metrics, table, chart, card ou html).");
      }
      const kind = rawKind as RichBlockKind;
      const title = typeof args.title === "string" ? args.title.trim().slice(0, 140) : undefined;
      const subtitle = typeof args.subtitle === "string" ? args.subtitle.trim().slice(0, 220) : undefined;
      const badge = typeof args.badge === "string" ? args.badge.trim().slice(0, 48) : undefined;
      const caption = typeof args.caption === "string" ? args.caption.trim().slice(0, 280) : undefined;
      const actionLabel = typeof args.actionLabel === "string" ? args.actionLabel.trim().slice(0, 64) : undefined;
      const openBrowser = args.openBrowser === true;

      let safeActionUrl: string | undefined;
      if (typeof args.actionUrl === "string" && args.actionUrl.trim()) {
        const u = args.actionUrl.trim();
        if (/^https?:\/\//i.test(u)) {
          safeActionUrl = u.slice(0, 512);
        }
      }

      const blockData: RichBlock = {
        id: `vis_${crypto.randomBytes(6).toString("hex")}`,
        kind,
        ...(title ? { title } : {}),
        ...(subtitle ? { subtitle } : {}),
        ...(badge ? { badge } : {}),
        ...(caption ? { caption } : {}),
        ...(actionLabel ? { actionLabel } : {}),
        ...(safeActionUrl ? { actionUrl: safeActionUrl } : {}),
        ...(openBrowser ? { openBrowser: true } : {}),
      };

      if (kind === "metrics" && Array.isArray(args.metrics)) {
        const metrics: RichBlockMetric[] = args.metrics
          .slice(0, 6)
          .filter((m): m is Record<string, unknown> => Boolean(m && typeof m === "object"))
          .map((m) => ({
            label: String(m.label || "").trim().slice(0, 60),
            value: String(m.value || "").trim().slice(0, 60),
            ...(typeof m.delta === "string" && m.delta.trim() ? { delta: m.delta.trim().slice(0, 32) } : {}),
            tone: (
              m.tone === "positive" || m.tone === "accent" || m.tone === "neutral"
                ? m.tone
                : "neutral"
            ) as "positive" | "accent" | "neutral",
          }))
          .filter((m) => m.label && m.value);
        if (metrics.length === 0) throw new Error("metrics doit contenir au moins un indicateur.");
        blockData.metrics = metrics;
      } else if (kind === "table") {
        const headers = Array.isArray(args.headers)
          ? args.headers.slice(0, 10).map((h) => String(h ?? "").trim().slice(0, 60))
          : [];
        const rows = Array.isArray(args.rows)
          ? args.rows
              .slice(0, 50)
              .filter(Array.isArray)
              .map((row) => row.slice(0, 10).map((c) => String(c ?? "").trim().slice(0, 160)))
          : [];
        if (headers.length === 0 && rows.length === 0) {
          throw new Error("table requiert headers ou rows.");
        }
        blockData.headers = headers;
        blockData.rows = rows;
      } else if (kind === "chart" && Array.isArray(args.series)) {
        const series: RichBlockChartPoint[] = args.series
          .slice(0, 24)
          .filter((pt): pt is Record<string, unknown> => Boolean(pt && typeof pt === "object"))
          .map((pt) => ({
            label: String(pt.label || "").trim().slice(0, 40),
            value: Number(pt.value),
            color: (
              pt.color === "positive" || pt.color === "accent" || pt.color === "neutral"
                ? pt.color
                : "positive"
            ) as "positive" | "accent" | "neutral",
          }))
          .filter((pt) => pt.label && Number.isFinite(pt.value));
        if (series.length === 0) throw new Error("chart requiert au moins un point dans series.");
        blockData.chartType =
          args.chartType === "line" || args.chartType === "progress" ? args.chartType : "bar";
        if (typeof args.unit === "string" && args.unit.trim()) {
          blockData.unit = args.unit.trim().slice(0, 16);
        }
        blockData.series = series;
      } else if (kind === "card") {
        const items: RichBlockCardItem[] = Array.isArray(args.items)
          ? args.items
              .slice(0, 24)
              .filter((it): it is Record<string, unknown> => Boolean(it && typeof it === "object"))
              .map((it) => ({
                label: String(it.label || "").trim().slice(0, 120),
                ...(typeof it.value === "string" && it.value.trim() ? { value: it.value.trim().slice(0, 120) } : {}),
                ...(typeof it.detail === "string" && it.detail.trim() ? { detail: it.detail.trim().slice(0, 240) } : {}),
                ...(typeof it.badge === "string" && it.badge.trim() ? { badge: it.badge.trim().slice(0, 32) } : {}),
                ...(typeof it.checked === "boolean" ? { checked: it.checked } : {}),
              }))
              .filter((it) => it.label)
          : [];
        if (items.length === 0 && !title && !subtitle && !openBrowser && !safeActionUrl) {
          throw new Error("card requiert au moins un titre, des items ou une action.");
        }
        if (items.length > 0) blockData.items = items;
      } else if (kind === "html") {
        const rawHtml = typeof args.html === "string" ? args.html.trim() : "";
        if (!rawHtml) throw new Error("html requis pour kind='html'.");
        if (rawHtml.length > 65_536) {
          throw new Error("Le widget HTML dépasse la limite de 64 Ko.");
        }
        blockData.html = rawHtml;
        const h = Number(args.height);
        blockData.height = Number.isFinite(h) ? Math.max(140, Math.min(520, Math.round(h))) : 280;
      }

      const saved = this.db.addRichBlock(threadId, blockData);
      this.hooks?.onRichBlockCreated?.(threadId, saved);
      this.recordActivity("connector", "ui_show_card", `Visuel affiché · ${title || kind}`, kind, "ok");
      return { ok: true, block: saved };
    }

    if (name === "web_fetch") {
      const wf = this.db.getConnector("web_fetch");
      if (wf && !wf.enabled) throw new Error("Le connecteur Lecture Web rapide est désactivé.");
      const url = String(args.url || "");
      const res = await runWebFetch({
        url,
        maxChars: typeof args.maxChars === "number" ? args.maxChars : undefined,
      });
      this.recordActivity("connector", "web_fetch", "Lecture web", url, "ok");
      return res;
    }

    // ---- Google Workspace Tools ----
    if (name.startsWith("gmail_") || name.startsWith("gcal_") || name.startsWith("gdrive_") || name.startsWith("gdocs_") || name.startsWith("gsheets_")) {
      const { token, rec } = await this.getFreshGoogleToken();

      if (name === "gmail_search") {
        const q = String(args.query || "");
        const res = await gmailSearch(token, q, Number(args.maxResults || 10));
        this.recordActivity("connector", name, "Recherche Gmail", q || "boîte de réception", "ok");
        return res;
      }
      if (name === "gmail_read") {
        const res = await gmailRead(token, String(args.messageId || ""));
        this.recordActivity("connector", name, "Lecture d'un email Gmail", String(args.messageId || ""), "ok");
        return res;
      }
      if (name === "gmail_create_draft") {
        if (rec.autonomy === "readonly") {
          this.recordActivity("sentinel", name, "Brouillon Gmail bloqué", "Mode lecture seule", "blocked");
          return { ok: false, blocked: true, reason: "Connecteur Google Workspace en mode Lecture seule." };
        }
        const res = await gmailCreateDraft(token, {
          to: String(args.to || ""),
          subject: String(args.subject || ""),
          body: String(args.body || ""),
          cc: args.cc ? String(args.cc) : undefined,
        });
        this.recordActivity("connector", name, "Brouillon Gmail créé", `${args.to} · ${args.subject}`, "draft");
        return res;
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
          this.recordActivity(
            "sentinel",
            name,
            "Envoi Gmail refusé",
            `${to} · ${subject}`,
            rec.autonomy === "readonly" ? "blocked" : "denied"
          );
          return { ok: false, blocked: true, reason: "Envoi refusé par l'utilisateur ou bloqué en mode lecture seule." };
        }
        if (decision === "draft") {
          const draft = await gmailCreateDraft(token, { to, subject, body, cc });
          this.recordActivity("sentinel", name, "Enregistré en brouillon Gmail", `${to} · ${subject}`, "draft");
          return { ...draft, savedAsDraftInsteadOfSending: true };
        }
        const sent = await gmailSend(token, { to, subject, body, cc });
        this.recordActivity(
          "sentinel",
          name,
          "Email envoyé via Gmail",
          `${to} · ${subject}`,
          rec.autonomy === "autonomous" ? "ok" : "approved"
        );
        return sent;
      }

      if (name === "gcal_list_events") {
        const res = await gcalListEvents(token, {
          timeMin: args.timeMin ? String(args.timeMin) : undefined,
          timeMax: args.timeMax ? String(args.timeMax) : undefined,
          query: args.query ? String(args.query) : undefined,
          maxResults: typeof args.maxResults === "number" ? args.maxResults : undefined,
        });
        this.recordActivity("connector", name, "Consultation Google Calendar", String(args.query || "prochains événements"), "ok");
        return res;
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
          this.recordActivity(
            "sentinel",
            name,
            "Événement Calendar refusé",
            summary,
            rec.autonomy === "readonly" ? "blocked" : "denied"
          );
          return { ok: false, blocked: true, reason: "Création d'événement refusée par l'utilisateur ou mode lecture seule." };
        }
        const created = await gcalCreateEvent(token, {
          summary,
          startIso,
          endIso,
          description: args.description ? String(args.description) : undefined,
          location: args.location ? String(args.location) : undefined,
          attendees,
        });
        this.recordActivity(
          "sentinel",
          name,
          "Événement ajouté à l'agenda",
          `${summary} (${startIso})`,
          rec.autonomy === "autonomous" ? "ok" : "approved"
        );
        return created;
      }

      if (name === "gdrive_search") {
        const q = String(args.query || "");
        const res = await gdriveSearch(token, q, Number(args.maxResults || 15));
        this.recordActivity("connector", name, "Recherche Google Drive", q || "fichiers récents", "ok");
        return res;
      }
      if (name === "gdocs_read") {
        const res = await gdocsRead(token, String(args.documentId || ""));
        this.recordActivity("connector", name, "Lecture Google Doc", String(args.documentId || ""), "ok");
        return res;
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
          this.recordActivity("sentinel", name, "Création Google Doc refusée", title, rec.autonomy === "readonly" ? "blocked" : "denied");
          return { ok: false, blocked: true, reason: "Création refusée par l'utilisateur ou mode lecture seule." };
        }
        const created = await gdocsCreate(token, title, content || undefined);
        this.recordActivity("sentinel", name, "Google Doc créé", title, rec.autonomy === "autonomous" ? "ok" : "approved");
        return created;
      }
      if (name === "gsheets_read") {
        const res = await gsheetsRead(token, String(args.spreadsheetId || ""), String(args.range || "A1:Z50"));
        this.recordActivity("connector", name, "Lecture Google Sheets", String(args.range || "A1:Z50"), "ok");
        return res;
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
          this.recordActivity("sentinel", name, "Modification Sheets refusée", range, rec.autonomy === "readonly" ? "blocked" : "denied");
          return { ok: false, blocked: true, reason: "Modification refusée par l'utilisateur ou mode lecture seule." };
        }
        const appended = await gsheetsAppendRows(token, spreadsheetId, range, rows);
        this.recordActivity("sentinel", name, "Lignes ajoutées dans Sheets", `${rows.length} ligne(s) · ${range}`, rec.autonomy === "autonomous" ? "ok" : "approved");
        return appended;
      }
    }

    // ---- Universal Email (IMAP / SMTP) ----
    if (name.startsWith("email_")) {
      const { secrets, rec } = this.getEmailImapSecrets();
      if (name === "email_search") {
        const res = await emailSearch(secrets, {
          query: args.query ? String(args.query) : undefined,
          mailbox: args.mailbox ? String(args.mailbox) : undefined,
          maxResults: typeof args.maxResults === "number" ? args.maxResults : undefined,
        });
        this.recordActivity("connector", name, "Recherche emails IMAP", String(args.query || "INBOX"), "ok");
        return res;
      }
      if (name === "email_read") {
        const res = await emailRead(secrets, {
          uid: Number(args.uid),
          mailbox: args.mailbox ? String(args.mailbox) : undefined,
        });
        this.recordActivity("connector", name, "Lecture d'un email IMAP", `UID ${args.uid}`, "ok");
        return res;
      }
      if (name === "email_create_draft") {
        if (rec.autonomy === "readonly") {
          this.recordActivity("sentinel", name, "Brouillon IMAP bloqué", "Mode lecture seule", "blocked");
          return { ok: false, blocked: true, reason: "Connecteur Email en mode Lecture seule." };
        }
        const res = await emailSaveDraft(secrets, {
          to: String(args.to || ""),
          subject: String(args.subject || ""),
          body: String(args.body || ""),
          cc: args.cc ? String(args.cc) : undefined,
        });
        this.recordActivity("connector", name, "Brouillon email créé", `${args.to} · ${args.subject}`, "draft");
        return res;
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
          this.recordActivity("sentinel", name, "Envoi email refusé", `${to} · ${subject}`, rec.autonomy === "readonly" ? "blocked" : "denied");
          return { ok: false, blocked: true, reason: "Envoi refusé par l'utilisateur ou bloqué en mode lecture seule." };
        }
        if (decision === "draft") {
          const draft = await emailSaveDraft(secrets, { to, subject, body, cc });
          this.recordActivity("sentinel", name, "Enregistré en brouillon", `${to} · ${subject}`, "draft");
          return { ...draft, savedAsDraftInsteadOfSending: true };
        }
        const sent = await emailSend(secrets, { to, subject, body, cc });
        this.recordActivity("sentinel", name, "Email envoyé (SMTP)", `${to} · ${subject}`, rec.autonomy === "autonomous" ? "ok" : "approved");
        return sent;
      }
    }

    // ---- ACP Connector Gateway & Multi-ACP Router Tools ----
    if (name === "gateway_connectors_list") {
      const includeUninstalled = Boolean(args.includeUninstalled);
      const overview = await this.getGatewayOverview();
      const activeEngine =
        overview.engines.find((e) => e.engineId === overview.activeEngineId) ??
        overview.engines.find((e) => e.active) ??
        null;
      const otherInstalledEngines = overview.engines.filter(
        (e) => e.engineId !== overview.activeEngineId && e.installed
      );
      const installableEngines = includeUninstalled
        ? overview.engines
            .filter((e) => !e.installed)
            .map((e) => ({ engineId: e.engineId, engineName: e.engineName, installed: false }))
        : undefined;
      return {
        ok: true,
        activeEngineId: overview.activeEngineId,
        activeEngine,
        otherInstalledEngines,
        ...(installableEngines ? { installableEngines } : {}),
        sharedConnectors: overview.sharedConnectors.map((c) => ({
          id: c.id,
          kind: c.kind,
          displayName: c.displayName,
          connected: c.connected,
          enabled: c.enabled,
          autonomy: c.autonomy,
          accountLabel: c.accountLabel,
          toolsCount: c.toolsCount,
        })),
        bridgedStdio: overview.bridgedStdio,
        multiAcpActiveWorkers: overview.multiAcpActiveWorkers,
        oauthPresets: REMOTE_MCP_PRESETS.filter((p) => p.supportsOAuth).map((p) => ({
          id: p.id,
          name: p.name,
          url: p.defaultUrl,
        })),
      };
    }

    if (name === "gateway_connect_mcp_oauth") {
      const threadId = typeof args.threadId === "string" && args.threadId.trim() ? args.threadId.trim() : "main";
      const started = await this.startMcpOAuth({
        preset: typeof args.preset === "string" ? args.preset : undefined,
        name: typeof args.name === "string" ? args.name : undefined,
        url: typeof args.url === "string" ? args.url : undefined,
        scope: typeof args.scope === "string" ? args.scope : undefined,
        clientId: typeof args.clientId === "string" ? args.clientId : undefined,
      });
      const block: RichBlock = {
        id: `rb_${crypto.randomBytes(6).toString("hex")}`,
        kind: "card",
        title: `Connecter ${started.displayName}`,
        subtitle: "Connexion OAuth 2.1 partagée automatiquement entre tous tes moteurs ACP (AGY, Claude, Codex, OpenCode).",
        badge: "OAuth 2.1",
        items: [
          { label: "Service", value: started.displayName },
          { label: "Serveur MCP", value: new URL(started.mcpUrl).hostname },
          { label: "Mode", value: started.mode === "direct_vm" ? "Direct vers ta VM" : "Relais sans stockage" },
        ],
        actionLabel: `Autoriser ${started.displayName}`,
        actionUrl: started.authorizeUrl,
        createdAt: Date.now(),
      };
      const saved = this.db.addRichBlock(threadId, block);
      this.hooks?.onRichBlockCreated?.(threadId, saved);
      this.recordActivity("connector", name, `OAuth MCP prêt · ${started.displayName}`, started.mcpUrl, "ok");
      return {
        ok: true,
        displayName: started.displayName,
        authorizeUrl: started.authorizeUrl,
        mode: started.mode,
        cardShownInChat: true,
      };
    }

    if (name === "gateway_plugin_manage") {
      const action = String(args.action || "").trim() as "install" | "enable" | "disable" | "uninstall";
      if (!["install", "enable", "disable", "uninstall"].includes(action)) {
        throw new Error("Action invalide (install, enable, disable, uninstall).");
      }
      const target = String(args.target || "").trim();
      const engineId = typeof args.engineId === "string" && args.engineId.trim()
        ? (args.engineId.trim() as AcpEngineId)
        : undefined;
      const threadId = typeof args.threadId === "string" && args.threadId.trim() ? args.threadId.trim() : "main";
      return await this.manageGatewayPlugin({
        engineId,
        action,
        target,
        requireSentinel: true,
        threadId,
      });
    }

    if (name === "gateway_bridge_mcp") {
      const engineId = String(args.engineId || "").trim() as AcpEngineId;
      const mcpName = String(args.mcpName || "").trim();
      return await this.bridgeGatewayMcp({ engineId, mcpName });
    }

    if (name === "gateway_auth_relay") {
      return await this.relayExternalAuth({
        service: String(args.service || "Service"),
        url: typeof args.url === "string" ? args.url : undefined,
        userCode: typeof args.userCode === "string" ? args.userCode : undefined,
        mode: typeof args.mode === "string" ? (args.mode as "auto" | "mobile_oauth" | "device_code" | "vm_browser") : "auto",
        threadId: typeof args.threadId === "string" && args.threadId.trim() ? args.threadId.trim() : "main",
      });
    }

    if (name === "acp_delegate") {
      if (!this.hooks?.multiAcpRouter) {
        throw new Error("Le routeur Multi-ACP n'est pas actif sur ce serveur.");
      }
      const targetEngine = String(args.targetEngine || "").trim() as AcpEngineId;
      const task = String(args.task || "").trim();
      const context = typeof args.context === "string" ? args.context : undefined;
      const threadId = typeof args.threadId === "string" && args.threadId.trim() ? args.threadId.trim() : "main";
      const activeEngineId = this.hooks.getActiveEngineId?.() ?? "agy";
      return await this.hooks.multiAcpRouter.delegate({
        targetEngine,
        task,
        context,
        threadId,
        activeEngineId,
      });
    }

    // ---- Remote MCP Connectors (`mcp_<slug>__<toolName>`) ----
    if (name.startsWith("mcp_") && name.includes("__")) {
      const sepIdx = name.indexOf("__");
      const connectorId = name.slice(0, sepIdx);
      const remoteToolName = name.slice(sepIdx + 2);
      const rec = this.db.getConnector(connectorId);
      if (!rec || rec.kind !== "remote_mcp" || !rec.enabled) {
        throw new Error(`Le connecteur distant '${connectorId}' n'est pas actif.`);
      }
      const cfg = this.parseRemoteConfig(rec);
      if (!cfg.url) {
        throw new Error(`URL manquante pour le connecteur '${rec.displayName}'.`);
      }

      const mutating = isMutatingRemoteTool(remoteToolName);
      const argSummary = Object.entries(args || {})
        .slice(0, 3)
        .map(([k, v]) => `${k}=${typeof v === "string" ? v.slice(0, 80) : JSON.stringify(v).slice(0, 80)}`)
        .join(" · ");

      if (mutating) {
        const previewFields: PreviewField[] = [
          { label: "Service", value: rec.displayName },
          { label: "Action", value: remoteToolName },
          ...Object.entries(args || {})
            .slice(0, 4)
            .map(([k, v]) => ({
              label: k.slice(0, 36),
              value: (typeof v === "string" ? v : JSON.stringify(v)).slice(0, 300),
            })),
        ];
        const decision = await this.enforceWritePolicy({
          connector: rec,
          title: `Autoriser ${rec.displayName} ?`,
          message: `Action externe : ${remoteToolName}`,
          previewFields,
          primaryLabel: "Autoriser l'action",
          primaryDescription: `Via ${rec.displayName}`,
        });
        if (decision === "blocked") {
          this.recordActivity(
            "sentinel",
            name,
            `${rec.displayName} · ${remoteToolName} refusé`,
            argSummary || "Bloqué par Sentinel",
            rec.autonomy === "readonly" ? "blocked" : "denied"
          );
          return {
            ok: false,
            blocked: true,
            reason: "Action refusée par l'utilisateur ou connecteur en mode Lecture seule.",
          };
        }
      }

      const resolvedAuth = await this.resolveRemoteMcpAuthToken(rec);
      try {
        const result = await callRemoteMcpTool(
          {
            url: cfg.url,
            authToken: resolvedAuth.authToken,
            headerName: resolvedAuth.headerName || cfg.headerName,
            toolName: remoteToolName,
            args,
          },
          this.hooks?.remoteMcpOptions
        );
        this.recordActivity(
          mutating ? "sentinel" : "connector",
          name,
          `${rec.displayName} · ${remoteToolName}`,
          argSummary,
          mutating ? (rec.autonomy === "autonomous" ? "ok" : "approved") : "ok"
        );
        return { ok: true, connector: rec.id, tool: remoteToolName, result };
      } catch (err) {
        const errMsg = err instanceof Error ? err.message : String(err);
        this.recordActivity(
          mutating ? "sentinel" : "connector",
          name,
          `Erreur ${rec.displayName} · ${remoteToolName}`,
          errMsg.slice(0, 240),
          "error"
        );
        throw err;
      }
    }

    throw new Error(`Outil connecteur inconnu: ${name}`);
  }
}
