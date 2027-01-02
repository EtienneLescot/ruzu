// ============================================================================
// Ruzu Web Companion SPA — Sovereign Vanilla ES Module (Zero Build Toolchain)
// ============================================================================

const TOKEN_KEY = "ruzu_access_token";
const THEME_KEY = "ruzu_web_theme";
const AUTOTTS_KEY = "ruzu_web_auto_tts";

const DEFAULT_REMOTE_MCP_PRESETS = [
  {
    id: "notion",
    name: "Notion",
    description: "Pages, bases de données et recherche Notion.",
    defaultUrl: "https://mcp.notion.com/mcp",
    authHint: "Jeton d'intégration interne Notion (ntn_…)",
  },
  {
    id: "github",
    name: "GitHub",
    description: "Dépôts, issues, pull requests et recherche de code.",
    defaultUrl: "https://api.githubcopilot.com/mcp/",
    authHint: "Personal Access Token GitHub (ghp_… ou github_pat_…)",
  },
  {
    id: "linear",
    name: "Linear",
    description: "Tickets, projets et cycles Linear.",
    defaultUrl: "https://mcp.linear.app/mcp",
    authHint: "Clé API personnelle Linear (lin_api_…)",
  },
  {
    id: "slack",
    name: "Slack",
    description: "Canaux, messages et recherche Slack.",
    defaultUrl: "https://mcp.slack.com/mcp",
    authHint: "Jeton Bot / User OAuth Slack (xoxb-… ou xoxp-…)",
  },
  {
    id: "zapier",
    name: "Zapier",
    description: "Des milliers d'actions SaaS via Zapier MCP.",
    defaultUrl: "https://mcp.zapier.com/api/mcp/mcp",
    authHint: "Clé Bearer depuis ton tableau de bord Zapier MCP",
  },
  {
    id: "custom",
    name: "Personnalisé",
    description: "Tout serveur MCP Streamable HTTP (JSON-RPC 2.0).",
    defaultUrl: "",
    authHint: "Jeton Bearer optionnel si ton serveur l'exige.",
  },
];

const DEFAULT_ROUTINE_PRESETS = [
  {
    id: "proactive_inbox",
    name: "Veille Emails importants",
    description: "Vérifie tes emails non lus toutes les 15 min et t'alerte uniquement en cas d'urgence.",
    kind: "watcher",
    cron: "*/15 * * * *",
    notifyOnlyIfRelevant: true,
    prompt: "Vérifie mes emails non lus récents. S'il y a un email urgent ou actionnable, résume-le et propose une réponse. Sinon réponds uniquement [NOTHING_NEW].",
  },
  {
    id: "calendar_heads_up",
    name: "Rappel Agenda imminent",
    description: "Vérifie ton agenda des 60 prochaines minutes et prépare un brief express.",
    kind: "watcher",
    cron: "*/15 * * * *",
    notifyOnlyIfRelevant: true,
    prompt: "Vérifie mes événements Google Calendar dans les 60 prochaines minutes. S'il y a un rendez-vous imminent non encore signalé, prépare un brief rapide. Sinon réponds [NOTHING_NEW].",
  },
  {
    id: "morning_brief",
    name: "Brief matinal",
    description: "Synthèse chaque matin (lun–ven à 8h) de ton agenda et de tes priorités.",
    kind: "recurring",
    cron: "0 8 * * 1-5",
    notifyOnlyIfRelevant: false,
    prompt: "Prépare mon brief matinal : agenda du jour, emails prioritaires et tâches en cours.",
  },
  {
    id: "web_watcher",
    name: "Veille page web / prix",
    description: "Surveille une URL toutes les 4h et alerte uniquement si le contenu ou le prix change.",
    kind: "watcher",
    cron: "0 */4 * * *",
    notifyOnlyIfRelevant: true,
    prompt: "Surveille la page web suivante avec web_fetch et alerte-moi uniquement si un changement important ou une baisse de prix apparaît, sinon réponds [NOTHING_NEW] : ",
  },
];

const MEMORY_CATEGORY_LABELS = {
  preference: "Préférence",
  fact: "Fait",
  contact: "Contact",
  goal: "Objectif",
  instruction: "Instruction",
};

const ACTIVITY_CATEGORY_LABELS = {
  connector: "Connecteur",
  sentinel: "Sentinel",
  memory: "Mémoire",
  routine: "Routine",
  vault: "Coffre",
  browser: "Navigateur",
  workspace: "Fichiers",
  channel: "Canal",
};

const ACTIVITY_STATUS_LABELS = {
  ok: { label: "OK", cls: "positive" },
  approved: { label: "Approuvé", cls: "positive" },
  draft: { label: "Brouillon", cls: "accent" },
  denied: { label: "Refusé", cls: "err" },
  blocked: { label: "Bloqué", cls: "err" },
  error: { label: "Erreur", cls: "err" },
};

// ============================================================================
// Application State
// ============================================================================

const state = {
  token: "",
  authRequired: false,
  currentView: "chat",
  activeThreadId: "main",
  showArchivedThreads: false,
  health: null,
  wsState: "disconnected", // connecting | connected | disconnected
  ws: null,
  wsRetryTimer: null,
  wsRetryDelay: 1200,

  threads: [],
  messagesByThread: new Map(), // threadId -> ChatMessage[]
  streamingByThread: new Map(), // threadId -> { runId, text, thought, tools: [] }
  queuedByThread: new Map(), // threadId -> QueuedMessageItem[]
  steeringCapability: "none",
  pendingImages: [], // { data, mimeType, previewUrl }
  sidebarSearchQuery: "",
  sidebarSearchResults: [],
  sidebarSearchLoading: false,
  sidebarSearchTimer: null,
  sidebarSearchSeq: 0,

  streamingTimelineOpen: true,
  streamingThoughtOpen: false,
  browserPreviewBlobUrl: null,
  browserPreviewStatus: "idle", // idle | loading | image | redacted | empty | error
  browserPreviewPollTimer: null,
  browserPreviewInFlight: false,

  sentinelSessions: [],
  sentinelSessionsTimer: null,

  connectors: [],
  emailPresets: [],
  remoteMcpPresets: [...DEFAULT_REMOTE_MCP_PRESETS],
  pendingGoogleOAuthState: "",

  channels: [],
  telegramPairing: null, // { channelId, code, expiresAt }
  webhookSecretReveal: null, // { displayName, inboundPath, signingSecret }

  routinePresets: [],
  routines: [],
  routineFormKind: "watcher",
  editingRoutineId: null,
  editRoutineKind: "watcher",
  routineRunsById: new Map(), // routineId -> { loading, error, runs, stats }
  openRoutineRuns: new Set(),
  notificationPrefs: null,

  profile: null,
  memories: [],
  memoriesTotal: 0,
  memoryFilter: "all",
  memorySearchQuery: "",
  memorySearchTimer: null,
  editingMemoryId: null,

  activity: [],
  activityTotal: 0,
  activityCategoryFilter: "all",
  activityStatusFilter: "all",
  activitySearchQuery: "",
  activitySearchTimer: null,
  memorySubTab: "memories",

  artifacts: [],
  filesThreadFilter: "all",
  previewArtifact: null,
  previewBlobUrl: null,

  engines: [],
  activeEngine: "agy",
  settingsTab: "ai", // ai | permissions | server
  installingEngines: new Set(),
  openEngineCreds: new Set(),
  engineAuthRequired: null, // { engineId, engineName, supportsOAuth, oauthLabel, envKeyName }
  engineAuthModal: null, // { engineId, sessionId, authUrl, status, instructions, openedInBrowser, browserAvailable, pollTimer, error, busy }
  pairedDevices: [],

  webPushSubscribed: false,
  webPushEndpoint: "",
  micPermission: "unknown",
  micPermissionBound: false,
  pendingDeepLink: null,

  pendingApprovals: [],
  activeApproval: null,
  approvalTimerInterval: null,
  approvalPushPollInterval: null,

  browserSessionPrimed: false,
  browserTabs: [],

  autoTts: localStorage.getItem(AUTOTTS_KEY) === "1",
  speakingMsgId: null,
  recognition: null,
  isDictating: false,

  editingThreadId: null,
  threadModalKind: "chat",
};

// ============================================================================
// DOM Helpers & Safe Escaping (ZERO XSS)
// ============================================================================

const $ = (id) => document.getElementById(id);

function escapeHtml(str) {
  return String(str ?? "")
    .replace(/&/g, "&amp;")
    .replace(/</g, "&lt;")
    .replace(/>/g, "&gt;")
    .replace(/"/g, "&quot;")
    .replace(/'/g, "&#39;");
}

function safeHref(rawUrl) {
  const trimmed = String(rawUrl || "").trim();
  if (!trimmed) return null;
  try {
    const parsed = new URL(trimmed);
    if (parsed.protocol === "https:" || parsed.protocol === "http:" || parsed.protocol === "mailto:") {
      return parsed.href;
    }
  } catch {
    return null;
  }
  return null;
}

function formatTime(ts) {
  if (!ts) return "";
  try {
    return new Date(ts).toLocaleTimeString("fr-FR", { hour: "2-digit", minute: "2-digit" });
  } catch {
    return "";
  }
}

function formatDateTime(ts) {
  if (!ts) return "";
  try {
    return new Date(ts).toLocaleString("fr-FR", {
      day: "2-digit",
      month: "short",
      hour: "2-digit",
      minute: "2-digit",
    });
  } catch {
    return "";
  }
}

function formatBytes(bytes) {
  const n = Number(bytes) || 0;
  if (n < 1024) return `${n} o`;
  if (n < 1024 * 1024) return `${(n / 1024).toFixed(1)} Ko`;
  return `${(n / (1024 * 1024)).toFixed(2)} Mo`;
}

function formatDurationMs(ms) {
  if (ms === null || ms === undefined || ms === "") return "";
  const n = Number(ms);
  if (!Number.isFinite(n) || n < 0) return "";
  if (n < 1000) return `${Math.round(n)} ms`;
  if (n < 60_000) return `${(n / 1000).toFixed(1).replace(".", ",")} s`;
  const mins = Math.floor(n / 60_000);
  const secs = Math.round((n % 60_000) / 1000);
  return `${mins} min ${secs} s`;
}

function formatCountdownSeconds(totalSec) {
  const s = Math.max(0, Math.floor(Number(totalSec) || 0));
  const m = Math.floor(s / 60);
  const rem = s % 60;
  return `${m}:${String(rem).padStart(2, "0")}`;
}

function isBrowserToolName(name) {
  const n = String(name || "").toLowerCase();
  return (
    n.startsWith("browser_") ||
    n.includes("browser") ||
    n.includes("playwright") ||
    n.includes("navigate") ||
    n.includes("cua")
  );
}

function parseContentDispositionFilename(header, fallback) {
  const raw = String(header || "");
  const utf8Match = raw.match(/filename\*=UTF-8''([^;\r\n]+)/i);
  if (utf8Match && utf8Match[1]) {
    try {
      return decodeURIComponent(utf8Match[1].trim().replace(/^["']|["']$/g, ""));
    } catch {
      return utf8Match[1].trim();
    }
  }
  const plainMatch = raw.match(/filename="?([^";\r\n]+)"?/i);
  if (plainMatch && plainMatch[1]) {
    return plainMatch[1].trim();
  }
  return fallback;
}

async function authenticatedDownload(url, fallbackFilename) {
  const res = await fetch(url, {
    headers: authHeaders(),
    cache: "no-store",
  });
  if (res.status === 401) {
    handleUnauthorized("Session expirée.");
    throw new Error("Non autorisé (401)");
  }
  if (!res.ok) {
    let msg = `Export impossible (HTTP ${res.status})`;
    try {
      const errJson = await res.json();
      if (errJson?.error) msg = errJson.error;
    } catch {}
    throw new Error(msg);
  }
  const blob = await res.blob();
  const filename = parseContentDispositionFilename(res.headers.get("Content-Disposition"), fallbackFilename);
  const blobUrl = URL.createObjectURL(blob);
  const a = document.createElement("a");
  a.href = blobUrl;
  a.download = filename;
  document.body.appendChild(a);
  a.click();
  a.remove();
  setTimeout(() => URL.revokeObjectURL(blobUrl), 2500);
  return filename;
}

function showToast(message, variant = "default") {
  const container = $("toast-container");
  if (!container) return;
  const el = document.createElement("div");
  el.className = `toast ${variant === "positive" ? "positive" : variant === "err" ? "err" : ""}`;
  el.textContent = message;
  container.appendChild(el);
  setTimeout(() => {
    el.style.opacity = "0";
    el.style.transition = "opacity 0.25s ease";
    setTimeout(() => el.remove(), 260);
  }, 3400);
}

// ============================================================================
// Safe Markdown Renderer (Escapes ALL HTML first — Zero XSS)
// ============================================================================

function applyInlineEmphasis(escapedText) {
  let s = escapedText;
  s = s.replace(/\*\*([^*\n]+)\*\*/g, "<strong>$1</strong>");
  s = s.replace(/__([^_\n]+)__/g, "<strong>$1</strong>");
  s = s.replace(/~~([^~\n]+)~~/g, "<del>$1</del>");
  s = s.replace(/(?<!\*)\*([^*\n]+)\*(?!\*)/g, "<em>$1</em>");
  return s;
}

function renderInlineMarkdown(escapedLine) {
  // Inline code spans first so inner formatting isn't touched
  const codeSlots = [];
  let s = escapedLine.replace(/`([^`\n]+)`/g, (_m, code) => {
    const idx = codeSlots.length;
    codeSlots.push(`<code>${code}</code>`);
    return `\u0000CODE${idx}\u0000`;
  });

  // Protect rendered <a> tags in slots so __ / * / ~~ inside URLs are never corrupted
  const linkSlots = [];

  // Links [label](url) — strictly allow https/http/mailto only
  s = s.replace(/\[([^\]]+)\]\(([^)\s]+)\)/g, (_m, label, rawUrl) => {
    const unescapedUrl = rawUrl.replace(/&amp;/g, "&");
    const href = safeHref(unescapedUrl);
    if (!href) return label;
    const idx = linkSlots.length;
    linkSlots.push(
      `<a href="${escapeHtml(href)}" target="_blank" rel="noopener noreferrer">${applyInlineEmphasis(label)}</a>`
    );
    return `\u0000LINK${idx}\u0000`;
  });

  // Bare https:// URLs not already inside href="..."
  s = s.replace(/(^|[\s(])(https?:\/\/[^\s<)]+)/g, (_m, lead, rawUrl) => {
    const clean = rawUrl.replace(/[.,;!?]+$/, "");
    const trail = rawUrl.slice(clean.length);
    const href = safeHref(clean.replace(/&amp;/g, "&"));
    if (!href) return lead + rawUrl;
    const idx = linkSlots.length;
    linkSlots.push(
      `<a href="${escapeHtml(href)}" target="_blank" rel="noopener noreferrer">${clean}</a>`
    );
    return `${lead}\u0000LINK${idx}\u0000${trail}`;
  });

  // Bold, Italic, Strikethrough on remaining non-code, non-link text
  s = applyInlineEmphasis(s);

  // Restore links then inline code spans (code inside link labels restores cleanly too)
  s = s.replace(/\u0000LINK(\d+)\u0000/g, (_m, i) => linkSlots[Number(i)] || "");
  s = s.replace(/\u0000CODE(\d+)\u0000/g, (_m, i) => codeSlots[Number(i)] || "");
  return s;
}

function renderSafeMarkdown(rawText) {
  const src = String(rawText ?? "").replace(/\r\n/g, "\n");
  if (!src.trim()) return "";

  // Extract fenced code blocks before escaping line-by-line
  const fenceSlots = [];
  const withPlaceholders = src.replace(/```([a-zA-Z0-9_-]*)\n([\s\S]*?)```/g, (_m, lang, code) => {
    const idx = fenceSlots.length;
    const cleanLang = escapeHtml((lang || "texte").trim());
    const escapedCode = escapeHtml(code.replace(/\n$/, ""));
    fenceSlots.push(
      `<div class="md-code-block">` +
        `<div class="md-code-head"><span>${cleanLang}</span><button type="button" class="btn-tiny" data-copy-code="${idx}">Copier</button></div>` +
        `<pre><code>${escapedCode}</code></pre>` +
      `</div>`
    );
    return `\n\u0000FENCE${idx}\u0000\n`;
  });

  const lines = withPlaceholders.split("\n");
  const out = [];
  let i = 0;

  while (i < lines.length) {
    const rawLine = lines[i];
    const trimmed = rawLine.trim();

    if (!trimmed) {
      i++;
      continue;
    }

    const fenceMatch = trimmed.match(/^\u0000FENCE(\d+)\u0000$/);
    if (fenceMatch) {
      out.push(fenceSlots[Number(fenceMatch[1])] || "");
      i++;
      continue;
    }

    // Horizontal rule
    if (/^(-{3,}|\*{3,}|_{3,})$/.test(trimmed)) {
      out.push("<hr />");
      i++;
      continue;
    }

    // Headings
    const hMatch = trimmed.match(/^(#{1,4})\s+(.+)$/);
    if (hMatch) {
      const level = hMatch[1].length;
      out.push(`<h${level}>${renderInlineMarkdown(escapeHtml(hMatch[2]))}</h${level}>`);
      i++;
      continue;
    }

    // Blockquote
    if (trimmed.startsWith(">")) {
      const quoteLines = [];
      while (i < lines.length && lines[i].trim().startsWith(">")) {
        quoteLines.push(renderInlineMarkdown(escapeHtml(lines[i].trim().replace(/^>\s?/, ""))));
        i++;
      }
      out.push(`<blockquote>${quoteLines.join("<br />")}</blockquote>`);
      continue;
    }

    // Markdown table (header | separator | rows)
    if (
      trimmed.includes("|") &&
      i + 1 < lines.length &&
      /^\s*\|?(\s*:?-{3,}:?\s*\|)+\s*:?-{3,}:?\s*\|?\s*$/.test(lines[i + 1])
    ) {
      const parseCells = (row) =>
        row
          .trim()
          .replace(/^\|/, "")
          .replace(/\|$/, "")
          .split("|")
          .map((c) => renderInlineMarkdown(escapeHtml(c.trim())));
      const headers = parseCells(lines[i]);
      i += 2;
      const rows = [];
      while (i < lines.length && lines[i].trim().includes("|") && !lines[i].trim().startsWith("\u0000FENCE")) {
        rows.push(parseCells(lines[i]));
        i++;
      }
      const thead = `<thead><tr>${headers.map((h) => `<th>${h}</th>`).join("")}</tr></thead>`;
      const tbody = `<tbody>${rows
        .map((r) => `<tr>${headers.map((_h, colIdx) => `<td>${r[colIdx] ?? ""}</td>`).join("")}</tr>`)
        .join("")}</tbody>`;
      out.push(`<div class="md-table-wrap"><table>${thead}${tbody}</table></div>`);
      continue;
    }

    // Unordered list
    if (/^[-*+]\s+/.test(trimmed)) {
      const items = [];
      while (i < lines.length && /^[-*+]\s+/.test(lines[i].trim())) {
        items.push(`<li>${renderInlineMarkdown(escapeHtml(lines[i].trim().replace(/^[-*+]\s+/, "")))}</li>`);
        i++;
      }
      out.push(`<ul>${items.join("")}</ul>`);
      continue;
    }

    // Ordered list
    if (/^\d+\.\s+/.test(trimmed)) {
      const items = [];
      while (i < lines.length && /^\d+\.\s+/.test(lines[i].trim())) {
        items.push(`<li>${renderInlineMarkdown(escapeHtml(lines[i].trim().replace(/^\d+\.\s+/, "")))}</li>`);
        i++;
      }
      out.push(`<ol>${items.join("")}</ol>`);
      continue;
    }

    // Paragraph (collect consecutive plain lines)
    const paraLines = [];
    while (
      i < lines.length &&
      lines[i].trim() &&
      !/^\u0000FENCE\d+\u0000$/.test(lines[i].trim()) &&
      !/^(#{1,4})\s+/.test(lines[i].trim()) &&
      !/^[-*+]\s+/.test(lines[i].trim()) &&
      !/^\d+\.\s+/.test(lines[i].trim()) &&
      !lines[i].trim().startsWith(">") &&
      !/^(-{3,}|\*{3,}|_{3,})$/.test(lines[i].trim())
    ) {
      paraLines.push(renderInlineMarkdown(escapeHtml(lines[i])));
      i++;
    }
    out.push(`<p>${paraLines.join("<br />")}</p>`);
  }

  return out.join("");
}

function stripMarkdownForSpeech(text) {
  return String(text || "")
    .replace(/```[\s\S]*?```/g, " bloc de code. ")
    .replace(/`([^`]+)`/g, "$1")
    .replace(/\[([^\]]+)\]\([^)]+\)/g, "$1")
    .replace(/[#*_~>`]/g, "")
    .replace(/\s+/g, " ")
    .trim();
}

// ============================================================================
// Human-Readable Tool Action Labels (Zero Technical Jargon)
// ============================================================================

function humanToolAction(tool, finished = false) {
  const n = String(tool?.name || "").toLowerCase();
  let host = "";
  if (tool?.url) {
    try {
      host = new URL(tool.url).hostname.replace(/^www\./, "");
    } catch {
      host = "";
    }
  }

  if (n.includes("web_fetch")) {
    return finished ? `Page web lue${host ? ` (${host})` : ""}` : `Lecture de ${host || "la page web"}…`;
  }
  if (n.includes("gmail_send") || n.includes("email_send")) {
    return finished ? "Envoi d'email traité" : "Préparation de l'envoi d'email…";
  }
  if (n.includes("gmail_create_draft") || n.includes("email_create_draft")) {
    return finished ? "Brouillon enregistré" : "Enregistrement du brouillon…";
  }
  if (n.includes("gmail_") || n.includes("email_")) {
    return finished ? "Emails consultés" : "Consultation de tes emails…";
  }
  if (n.includes("gcal_create")) {
    return finished ? "Événement ajouté à l'agenda" : "Ajout à ton agenda…";
  }
  if (n.includes("gcal_")) {
    return finished ? "Agenda consulté" : "Vérification de ton agenda…";
  }
  if (n.includes("gdrive_")) {
    return finished ? "Google Drive consulté" : "Recherche dans Google Drive…";
  }
  if (n.includes("gdocs_")) {
    return finished ? "Google Doc traité" : "Lecture / écriture Google Doc…";
  }
  if (n.includes("gsheets_")) {
    return finished ? "Google Sheets mis à jour" : "Consultation de Google Sheets…";
  }
  if (n.includes("artifact_publish")) {
    return finished ? "Fichier livrable publié" : "Publication d'un fichier livrable…";
  }
  if (n.includes("reminder_")) {
    return finished ? "Rappel programmé" : "Programmation d'un rappel…";
  }
  if (n.includes("watcher_")) {
    return finished ? "Veille proactive mise à jour" : "Vérification de la veille…";
  }
  if (n.includes("memory_save")) {
    return finished ? "Mémoire mise à jour" : "Mise à jour de ta mémoire…";
  }
  if (n.includes("memory_update")) {
    return finished ? "Souvenir mis à jour" : "Mise à jour d'un souvenir…";
  }
  if (n.includes("memory_search")) {
    return finished ? "Recherche en mémoire effectuée" : "Recherche dans ta mémoire…";
  }
  if (n.includes("memory_delete")) {
    return finished ? "Souvenir oublié" : "Mise à jour de ta mémoire…";
  }
  if (n.includes("memory_")) {
    return finished ? "Mémoire consultée" : "Consultation de ta mémoire…";
  }
  if (n.includes("history_search")) {
    return finished ? "Historique consulté" : "Recherche dans tes conversations…";
  }
  if (n.includes("profile_update")) {
    return finished ? "Profil mis à jour" : "Mise à jour de ton profil…";
  }
  if (n.includes("profile_")) {
    return finished ? "Profil consulté" : "Consultation de ton profil…";
  }
  if (n.includes("routine_")) {
    return finished ? "Routine mise à jour" : "Planification de routine…";
  }
  if (n.includes("vault_") || n.includes("gpm_") || n.includes("ask_user_choice")) {
    return finished ? "Validation sécurisée" : "Vérification sécurisée…";
  }
  if (n.startsWith("mcp_")) {
    const parts = n.split("__");
    const serverName = (parts[0] || "").replace(/^mcp_/, "").replace(/[_-]+/g, " ");
    const cap = serverName ? serverName.charAt(0).toUpperCase() + serverName.slice(1) : "connecteur";
    return finished ? `Action ${cap} effectuée` : `Interaction avec ${cap}…`;
  }
  if (n.includes("browser") || n.includes("playwright") || n.includes("navigate") || n.includes("cua")) {
    return finished
      ? `Navigation web${host ? ` (${host})` : ""}`
      : `Navigation${host ? ` sur ${host}` : " sur le web"}…`;
  }
  return finished ? "Action effectuée" : "Ruzu travaille…";
}

function bareHouseMascotSvg(size = 46, mode = true) {
  const stateMode = mode === true ? "thinking" : mode === false ? "idle" : String(mode || "idle");
  const isThinking = stateMode === "thinking";
  const isBrowsing = stateMode === "browsing";
  const cls = isBrowsing ? "browsing" : isThinking ? "thinking" : "idle";

  let faceHtml = "";
  if (isThinking) {
    // Thinking: eyes shifted clearly up-right, slight curious left squint + raised right brow + pensive "o" mouth
    faceHtml =
      `<ellipse class="ruzu-eye ruzu-feature" cx="403" cy="462" rx="44" ry="40" fill="#B83A24" />` +
      `<circle class="ruzu-eye-glint ruzu-glint" cx="394" cy="444" r="13" fill="#F5F2E9" />` +
      `<ellipse class="ruzu-eye ruzu-feature" cx="645" cy="458" rx="44" ry="48" fill="#B83A24" />` +
      `<circle class="ruzu-eye-glint ruzu-glint" cx="635" cy="436" r="14" fill="#F5F2E9" />` +
      `<path class="ruzu-feature-stroke" d="M 604 392 C 626 374 662 374 684 390" fill="none" stroke="#B83A24" stroke-width="18" stroke-linecap="round" />` +
      `<ellipse class="ruzu-feature-stroke" cx="506" cy="548" rx="22" ry="18" fill="none" stroke="#B83A24" stroke-width="24" />`;
  } else if (isBrowsing) {
    // Browsing: wide alert eyes scanning horizontally + small curious "o" mouth
    faceHtml =
      `<g class="ruzu-eyes-scan">` +
        `<ellipse class="ruzu-eye ruzu-feature" cx="379" cy="474" rx="46" ry="50" fill="#B83A24" />` +
        `<circle class="ruzu-eye-glint ruzu-glint" cx="368" cy="452" r="15" fill="#F5F2E9" />` +
        `<circle class="ruzu-eye-glint ruzu-glint" cx="392" cy="488" r="6" fill="#F5F2E9" />` +
        `<ellipse class="ruzu-eye ruzu-feature" cx="621" cy="474" rx="46" ry="50" fill="#B83A24" />` +
        `<circle class="ruzu-eye-glint ruzu-glint" cx="610" cy="452" r="15" fill="#F5F2E9" />` +
        `<circle class="ruzu-eye-glint ruzu-glint" cx="634" cy="488" r="6" fill="#F5F2E9" />` +
      `</g>` +
      `<ellipse class="ruzu-feature-stroke" cx="500" cy="552" rx="20" ry="17" fill="none" stroke="#B83A24" stroke-width="24" />`;
  } else {
    // Idle: big sparkling eyes (double glint), warm generous smile, soft rosy cheeks
    faceHtml =
      `<ellipse class="ruzu-eye ruzu-feature" cx="379" cy="476" rx="44" ry="48" fill="#B83A24" />` +
      `<circle class="ruzu-eye-glint ruzu-glint" cx="368" cy="454" r="14.5" fill="#F5F2E9" />` +
      `<circle class="ruzu-eye-glint ruzu-glint" cx="392" cy="490" r="6" fill="#F5F2E9" />` +
      `<ellipse class="ruzu-eye ruzu-feature" cx="621" cy="476" rx="44" ry="48" fill="#B83A24" />` +
      `<circle class="ruzu-eye-glint ruzu-glint" cx="610" cy="454" r="14.5" fill="#F5F2E9" />` +
      `<circle class="ruzu-eye-glint ruzu-glint" cx="634" cy="490" r="6" fill="#F5F2E9" />` +
      `<path class="ruzu-feature-stroke" d="M 446 532 C 470 564 530 564 554 532" fill="none" stroke="#B83A24" stroke-width="26" stroke-linecap="round" />`;
  }

  return (
    `<svg class="ruzu-house-svg ${cls}" viewBox="205 220 590 540" width="${size}" height="${size}" aria-hidden="true">` +
      `<path class="ruzu-body" fill="#F5F2E9" d="M 474 250 C 492 234 508 234 526 250 C 580 292 688 374 742 434 C 765 460 776 485 776 518 C 776 628 672 738 500 738 C 328 738 224 628 224 518 C 224 485 235 460 258 434 C 312 374 420 292 474 250 Z" />` +
      `<ellipse class="ruzu-cheek" cx="316" cy="542" rx="46" ry="24" fill="#F29E8E" opacity="0.55" />` +
      `<ellipse class="ruzu-cheek" cx="684" cy="542" rx="46" ry="24" fill="#F29E8E" opacity="0.55" />` +
      faceHtml +
    `</svg>`
  );
}

// ============================================================================
// Authenticated API Client (Bearer via sessionStorage — never leaked in URLs)
// ============================================================================

function authHeaders(extra = {}) {
  const h = { ...extra };
  if (state.token) {
    h.Authorization = `Bearer ${state.token}`;
  }
  return h;
}

async function apiFetch(url, opts = {}) {
  const headers = authHeaders(opts.headers || {});
  if (opts.body !== undefined && typeof opts.body === "object" && !(opts.body instanceof FormData)) {
    headers["Content-Type"] = "application/json";
  }
  const res = await fetch(url, {
    ...opts,
    headers,
    body:
      opts.body !== undefined && typeof opts.body === "object" && !(opts.body instanceof FormData)
        ? JSON.stringify(opts.body)
        : opts.body,
    cache: "no-store",
  });

  if (res.status === 401 && !opts.allowUnauthorized) {
    handleUnauthorized("Session expirée ou jeton invalide.");
    throw new Error("Non autorisé (401)");
  }

  const text = await res.text();
  let data = null;
  try {
    data = text ? JSON.parse(text) : {};
  } catch {
    data = { raw: text };
  }

  if (!res.ok) {
    const err = new Error(data?.error || `Erreur HTTP ${res.status}`);
    err.status = res.status;
    err.data = data;
    throw err;
  }
  return data;
}

function handleUnauthorized(msg = "") {
  state.token = "";
  state.authRequired = true;
  sessionStorage.removeItem(TOKEN_KEY);
  stopBrowserPreviewPolling();
  if (state.sentinelSessionsTimer) {
    clearInterval(state.sentinelSessionsTimer);
    state.sentinelSessionsTimer = null;
  }
  state.sentinelSessions = [];
  disconnectWs();
  $("app-shell").classList.add("hidden");
  $("boot-screen").classList.add("hidden");
  $("auth-gate").classList.remove("hidden");
  const errEl = $("auth-error");
  if (msg) {
    errEl.textContent = msg;
    errEl.classList.remove("hidden");
  } else {
    errEl.classList.add("hidden");
  }
  setTimeout(() => $("auth-token-input")?.focus(), 60);
}

// ============================================================================
// WebCrypto End-to-End Vault Sealing (P-256 ECDH + HKDF-SHA256 + AES-256-GCM)
// Matches server/src/vault-crypto.ts 1:1
// ============================================================================

function b64ToBytes(b64) {
  const bin = atob(b64);
  const bytes = new Uint8Array(bin.length);
  for (let i = 0; i < bin.length; i++) bytes[i] = bin.charCodeAt(i);
  return bytes;
}

function bytesToB64(bytes) {
  const arr = bytes instanceof Uint8Array ? bytes : new Uint8Array(bytes);
  let bin = "";
  for (let i = 0; i < arr.length; i++) bin += String.fromCharCode(arr[i]);
  return btoa(bin);
}

function normalizeDomainClient(input) {
  const trimmed = String(input || "").trim().toLowerCase();
  if (!trimmed) return "";
  try {
    const withScheme = /^[a-z][a-z0-9+.-]*:\/\//i.test(trimmed) ? trimmed : `https://${trimmed}`;
    return new URL(withScheme).hostname.toLowerCase().replace(/^www\./, "");
  } catch {
    return trimmed.replace(/^https?:\/\//i, "").split(/[/?#:]/)[0].replace(/^www\./, "");
  }
}

async function sealVaultPayloadWeb(approval, secretPayload) {
  if (!window.crypto?.subtle) {
    throw new Error("Le chiffrement WebCrypto exige HTTPS (ou localhost).");
  }
  const encoder = new TextEncoder();
  const domain = normalizeDomainClient(approval.domain);

  const clientPair = await crypto.subtle.generateKey(
    { name: "ECDH", namedCurve: "P-256" },
    true,
    ["deriveBits"]
  );

  let hubKey;
  if (approval.hubPublicKeyRawB64) {
    hubKey = await crypto.subtle.importKey(
      "raw",
      b64ToBytes(approval.hubPublicKeyRawB64),
      { name: "ECDH", namedCurve: "P-256" },
      false,
      []
    );
  } else if (approval.hubPublicKeySpkiB64) {
    hubKey = await crypto.subtle.importKey(
      "spki",
      b64ToBytes(approval.hubPublicKeySpkiB64),
      { name: "ECDH", namedCurve: "P-256" },
      false,
      []
    );
  } else {
    throw new Error("Clé publique éphémère de la VM manquante.");
  }

  const sharedBits = await crypto.subtle.deriveBits(
    { name: "ECDH", public: hubKey },
    clientPair.privateKey,
    256
  );

  const hkdfKey = await crypto.subtle.importKey("raw", sharedBits, "HKDF", false, ["deriveKey"]);
  const aesKey = await crypto.subtle.deriveKey(
    {
      name: "HKDF",
      hash: "SHA-256",
      salt: encoder.encode(approval.id),
      info: encoder.encode(`dot-vault-v1|${domain}`),
    },
    hkdfKey,
    { name: "AES-GCM", length: 256 },
    false,
    ["encrypt"]
  );

  const iv = crypto.getRandomValues(new Uint8Array(12));
  const aad = encoder.encode(`${approval.id}|${domain}`);
  const plain = encoder.encode(JSON.stringify(secretPayload));
  const cipherBuf = await crypto.subtle.encrypt(
    { name: "AES-GCM", iv, additionalData: aad, tagLength: 128 },
    aesKey,
    plain
  );

  const clientRawPub = await crypto.subtle.exportKey("raw", clientPair.publicKey);
  return {
    clientPublicKeyRawB64: bytesToB64(clientRawPub),
    ivB64: bytesToB64(iv),
    ciphertextB64: bytesToB64(cipherBuf),
    approvedDomain: domain,
  };
}

// ============================================================================
// WebSocket Live Stream
// ============================================================================

function disconnectWs() {
  if (state.wsRetryTimer) {
    clearTimeout(state.wsRetryTimer);
    state.wsRetryTimer = null;
  }
  if (state.ws) {
    try {
      state.ws.onclose = null;
      state.ws.close();
    } catch {}
    state.ws = null;
  }
  state.wsState = "disconnected";
  updateConnectionIndicators();
}

function connectWs() {
  disconnectWs();
  const proto = location.protocol === "https:" ? "wss:" : "ws:";
  const qs = state.token ? `?token=${encodeURIComponent(state.token)}` : "";
  const url = `${proto}//${location.host}/ws${qs}`;

  state.wsState = "connecting";
  updateConnectionIndicators();

  const ws = new WebSocket(url);
  state.ws = ws;

  ws.onopen = () => {
    state.wsState = "connected";
    state.wsRetryDelay = 1200;
    updateConnectionIndicators();
    void fetchPendingApprovals();
    void loadSentinelSessions();
  };

  ws.onmessage = (evt) => {
    let data;
    try {
      data = JSON.parse(evt.data);
    } catch {
      return;
    }
    handleWsEvent(data);
  };

  ws.onerror = () => {
    // Handled in onclose
  };

  ws.onclose = () => {
    if (state.ws !== ws) return;
    state.ws = null;
    state.wsState = "disconnected";
    updateConnectionIndicators();
    if (!$("app-shell").classList.contains("hidden")) {
      state.wsRetryTimer = setTimeout(() => {
        state.wsRetryDelay = Math.min(state.wsRetryDelay * 1.6, 12000);
        connectWs();
      }, state.wsRetryDelay);
    }
  };
}

function updateConnectionIndicators() {
  const dot = $("sidebar-conn-dot");
  const txt = $("sidebar-conn-text");
  if (!dot || !txt) return;
  if (state.wsState === "connected" && state.health?.acpReady) {
    dot.className = "status-dot ok";
    txt.textContent = "En ligne";
  } else if (state.wsState === "connected") {
    dot.className = "status-dot warn";
    txt.textContent = "Initialisation…";
  } else if (state.wsState === "connecting") {
    dot.className = "status-dot warn";
    txt.textContent = "Connexion…";
  } else {
    dot.className = "status-dot err";
    txt.textContent = "Hors ligne";
  }
  renderHealthCards();
}

function generateClientMessageId() {
  if (typeof crypto !== "undefined" && typeof crypto.randomUUID === "function") {
    return crypto.randomUUID();
  }
  return `web_${Date.now()}_${Math.random().toString(36).slice(2, 10)}`;
}

function upsertMessage(threadId, msg) {
  if (!msg) return;
  const tid = threadId || msg.thread_id || msg.threadId || "main";
  const list = state.messagesByThread.get(tid) || [];
  let idx = list.findIndex((m) => m.id === msg.id);
  if (idx < 0 && msg.client_message_id) {
    idx = list.findIndex((m) => m.client_message_id && m.client_message_id === msg.client_message_id);
  }
  if (idx >= 0) {
    list[idx] = { ...list[idx], ...msg };
  } else {
    list.push(msg);
  }
  state.messagesByThread.set(tid, list);
}

function updateMessageDelivery(threadId, messageId, clientMessageId, delivery) {
  const tid = threadId || state.activeThreadId || "main";
  const list = state.messagesByThread.get(tid) || [];
  const idx = list.findIndex(
    (m) =>
      (messageId !== undefined && messageId !== null && m.id === messageId) ||
      (clientMessageId && m.client_message_id === clientMessageId)
  );
  if (idx >= 0) {
    list[idx] = { ...list[idx], delivery_status: delivery };
    state.messagesByThread.set(tid, list);
    return true;
  }
  return false;
}

function handleWsEvent(evt) {
  const type = evt?.type;
  if (!type) return;

  if (type === "ready") {
    state.health = { ...(state.health || {}), acpReady: Boolean(evt.acpReady) };
    if (evt.steeringCapability) state.steeringCapability = String(evt.steeringCapability);
    updateConnectionIndicators();
    return;
  }

  if (type === "chat:user_message") {
    const msg = evt.message;
    const tid = evt.threadId || msg?.thread_id || state.activeThreadId || "main";
    if (msg) upsertMessage(tid, msg);
    if (tid === state.activeThreadId) {
      renderChat(true);
      syncComposerState();
    }
    return;
  }

  if (type === "chat:delivery") {
    const tid = evt.threadId || state.activeThreadId || "main";
    if (updateMessageDelivery(tid, evt.messageId, evt.clientMessageId, evt.delivery)) {
      if (tid === state.activeThreadId) renderChat();
    }
    return;
  }

  if (type === "chat:queue_updated") {
    const tid = evt.threadId || state.activeThreadId || "main";
    state.queuedByThread.set(tid, Array.isArray(evt.items) ? evt.items : []);
    if (tid === state.activeThreadId) {
      renderChat();
      syncComposerState();
    }
    return;
  }

  if (type === "chat:cancelled") {
    const tid = evt.threadId || state.activeThreadId || "main";
    state.streamingByThread.delete(tid);
    if (tid === state.activeThreadId) {
      stopBrowserPreviewPolling();
      renderChat();
      syncComposerState();
    }
    return;
  }

  if (type === "chat:start") {
    const tid = evt.threadId || evt.userMessage?.thread_id || state.activeThreadId || "main";
    if (evt.userMessage) upsertMessage(tid, evt.userMessage);
    state.streamingByThread.set(tid, {
      runId: evt.runId || "",
      text: "",
      thought: "",
      tools: [],
    });
    if (tid === state.activeThreadId) {
      state.streamingTimelineOpen = true;
      state.streamingThoughtOpen = false;
      stopBrowserPreviewPolling();
      renderChat();
      syncComposerState();
    }
    return;
  }

  if (type === "chat:delta") {
    const tid = evt.threadId || state.activeThreadId || "main";
    const stream = state.streamingByThread.get(tid) || {
      runId: evt.runId || "",
      text: "",
      thought: "",
      tools: [],
    };
    stream.text += String(evt.delta || "");
    state.streamingByThread.set(tid, stream);
    if (tid === state.activeThreadId) {
      updateStreamingCardDom("delta");
    }
    return;
  }

  if (type === "chat:thought") {
    const tid = evt.threadId || state.activeThreadId || "main";
    const stream = state.streamingByThread.get(tid) || {
      runId: evt.runId || "",
      text: "",
      thought: "",
      tools: [],
    };
    stream.thought += String(evt.delta || "");
    state.streamingByThread.set(tid, stream);
    if (tid === state.activeThreadId) {
      updateStreamingCardDom("thought");
    }
    return;
  }

  if (type === "chat:tool") {
    const tid = evt.threadId || state.activeThreadId || "main";
    const stream = state.streamingByThread.get(tid) || {
      runId: evt.runId || "",
      text: "",
      thought: "",
      tools: [],
    };
    const tool = evt.tool;
    if (tool) {
      const idx = stream.tools.findIndex((t) => t.id === tool.id);
      if (idx >= 0) stream.tools[idx] = tool;
      else stream.tools.push(tool);
    }
    state.streamingByThread.set(tid, stream);
    if (tid === state.activeThreadId) {
      updateStreamingCardDom("tool");
    }
    return;
  }

  if (type === "chat:done") {
    const tid = evt.threadId || evt.message?.thread_id || state.activeThreadId || "main";
    state.streamingByThread.delete(tid);
    if (evt.message) upsertMessage(tid, evt.message);
    if (tid === state.activeThreadId) {
      stopBrowserPreviewPolling();
      renderChat();
      syncComposerState();
      if (state.autoTts && evt.message?.text && state.currentView === "chat") {
        speakMessage(evt.message.id, evt.message.text);
      }
    }
    void loadThreads();
    return;
  }

  if (type === "chat:error") {
    const tid = evt.threadId || state.activeThreadId || "main";
    state.streamingByThread.delete(tid);
    if (tid === state.activeThreadId) {
      stopBrowserPreviewPolling();
      renderChat();
      syncComposerState();
    }
    if (evt.error) showToast(evt.error, "err");
    return;
  }

  if (type === "thread:reset") {
    const tid = evt.threadId || "main";
    state.messagesByThread.set(tid, []);
    state.streamingByThread.delete(tid);
    state.queuedByThread.set(tid, []);
    if (tid === state.activeThreadId) {
      stopBrowserPreviewPolling();
      renderChat();
      syncComposerState();
    }
    void loadThreads();
    return;
  }

  if (type === "routine:done") {
    const msg = evt.message;
    const tid = msg?.thread_id || evt.routine?.thread_id || evt.routine?.threadId || "main";
    if (msg) {
      upsertMessage(tid, msg);
      if (tid === state.activeThreadId) renderChat();
      showToast(`Veille / Routine exécutée : ${evt.routine?.name || "Ruzu"}`, "positive");
    }
    void loadRoutines();
    return;
  }

  if (type === "threads:updated") {
    if (Array.isArray(evt.threads)) {
      state.threads = evt.threads;
      renderThreadsList();
      syncThreadSelects();
      updateTopbar();
    } else {
      void loadThreads();
    }
    return;
  }

  if (type === "connectors:updated") {
    if (Array.isArray(evt.connectors)) {
      state.connectors = evt.connectors;
      renderConnectors();
      updateNavBadges();
    } else {
      void loadConnectors();
    }
    return;
  }

  if (type === "channels:updated") {
    if (Array.isArray(evt.channels)) {
      state.channels = evt.channels;
      renderExternalChannels();
      updateNavBadges();
    } else {
      void loadChannels();
    }
    return;
  }

  if (type === "routines:updated") {
    if (Array.isArray(evt.routines)) {
      state.routines = evt.routines;
      renderRoutines();
      updateNavBadges();
    } else {
      void loadRoutines();
    }
    return;
  }

  if (type === "memories:updated") {
    if (state.memorySearchQuery.trim() || state.memoryFilter !== "all") {
      void loadMemories();
    } else if (Array.isArray(evt.memories)) {
      state.memories = evt.memories;
      state.memoriesTotal = evt.memories.length;
      renderMemories();
    } else {
      void loadMemories();
    }
    return;
  }

  if (type === "profile:updated") {
    if (evt.profile && typeof evt.profile === "object") {
      state.profile = evt.profile;
      renderProfileCard(false);
    } else {
      void loadProfile();
    }
    return;
  }

  if (type === "sentinel:sessions") {
    if (Array.isArray(evt.sessions)) {
      state.sentinelSessions = evt.sessions;
      renderSentinelSessionsBanner();
    } else {
      void loadSentinelSessions();
    }
    return;
  }

  if (type === "notifications:prefs_updated") {
    if (evt.preferences && typeof evt.preferences === "object") {
      state.notificationPrefs = evt.preferences;
      renderQuietHoursCard();
    } else {
      void loadNotificationPreferences();
    }
    return;
  }

  if (type === "activity:updated") {
    const hasActivityFilter =
      state.activityCategoryFilter !== "all" ||
      state.activityStatusFilter !== "all" ||
      Boolean(state.activitySearchQuery.trim());
    if (hasActivityFilter) {
      void loadActivity();
    } else if (Array.isArray(evt.items)) {
      state.activity = evt.items;
      state.activityTotal = typeof evt.total === "number" ? evt.total : evt.items.length;
      renderActivity();
    } else {
      void loadActivity();
    }
    return;
  }

  if (type === "artifacts:updated") {
    if (Array.isArray(evt.artifacts)) {
      state.artifacts = evt.artifacts;
      renderArtifacts();
      updateNavBadges();
    } else {
      void loadArtifacts();
    }
    return;
  }

  if (type === "engines:updated") {
    if (typeof evt.active === "string") state.activeEngine = evt.active;
    if (Array.isArray(evt.engines)) {
      state.engines = evt.engines;
      for (const eng of state.engines) {
        if (eng.installing) state.installingEngines.add(eng.id);
        else state.installingEngines.delete(eng.id);
      }
    }
    const activeInfo = state.engines.find((e) => e.id === state.activeEngine);
    if (state.engineAuthRequired && activeInfo?.hasCredentials) {
      state.engineAuthRequired = null;
      renderEngineAuthBanner();
    }
    renderEngines();
    updateSidebarEnginePill();
    updateTopbar();
    return;
  }

  if (type === "engine:auth_required") {
    state.engineAuthRequired = {
      engineId: String(evt.engineId || state.activeEngine || "codex"),
      engineName: String(evt.engineName || evt.engineId || "Moteur IA"),
      supportsOAuth: Boolean(evt.supportsOAuth),
      oauthLabel: evt.oauthLabel ? String(evt.oauthLabel) : null,
      envKeyName: evt.envKeyName ? String(evt.envKeyName) : null,
    };
    renderEngineAuthBanner();
    return;
  }

  if (type === "engine:auth_completed") {
    if (typeof evt.active === "string") state.activeEngine = evt.active;
    if (Array.isArray(evt.engines)) state.engines = evt.engines;
    if (state.engineAuthRequired?.engineId === evt.engineId) {
      state.engineAuthRequired = null;
      renderEngineAuthBanner();
    }
    if (state.engineAuthModal?.engineId === evt.engineId) {
      closeEngineAuthModal(false);
      if (state.currentView === "browser") navigateTo("settings", { settingsTab: "ai" });
    }
    renderEngines();
    updateSidebarEnginePill();
    updateTopbar();
    showToast(`${evt.engine?.name || evt.engineId} connecté et activé !`, "positive");
    return;
  }

  if (type === "vault:approval_request" && evt.approval) {
    enqueueApproval(evt.approval);
    if (isVaultRedactionActive() && state.browserPreviewPollTimer) {
      revokeBrowserPreviewUrl();
      state.browserPreviewStatus = "redacted";
      renderBrowserPreviewDom();
    }
    return;
  }

  if (type === "vault:approval_resolved" && evt.approvalId) {
    removeApproval(evt.approvalId);
    if (!isVaultRedactionActive() && state.browserPreviewPollTimer) {
      void fetchBrowserPreviewOnce();
    }
  }
}

// ============================================================================
// Data Loaders
// ============================================================================

async function loadHealth() {
  try {
    state.health = await apiFetch("/api/health");
    updateConnectionIndicators();
    renderHealthCards();
    updatePermissionsServerSummary();
    updateBrowserStatusIndicator();
  } catch {
    state.health = null;
    updateConnectionIndicators();
  }
}

async function loadThreads() {
  try {
    const data = await apiFetch("/api/threads");
    state.threads = Array.isArray(data?.threads) ? data.threads : [];
  } catch {
    // Graceful fallback if older server without /api/threads
    if (state.threads.length === 0) {
      state.threads = [
        {
          id: "main",
          title: "Fil principal",
          kind: "chat",
          status: "active",
          goalSummary: "",
          pinned: true,
          messageCount: (state.messagesByThread.get("main") || []).length,
          lastMessagePreview: "",
          createdAt: Date.now(),
          updatedAt: Date.now(),
        },
      ];
    }
  }
  if (!state.threads.some((t) => t.id === state.activeThreadId)) {
    state.activeThreadId = state.threads[0]?.id || "main";
  }
  renderThreadsList();
  syncThreadSelects();
  updateTopbar();
}

async function loadMessages(threadId = state.activeThreadId) {
  const data = await apiFetch(`/api/messages?threadId=${encodeURIComponent(threadId)}`);
  state.messagesByThread.set(threadId, Array.isArray(data?.messages) ? data.messages : []);
  if (data?.steeringCapability) {
    state.steeringCapability = String(data.steeringCapability);
  }
  state.queuedByThread.set(threadId, Array.isArray(data?.queuedMessages) ? data.queuedMessages : []);
  if (data?.activeRun && data.activeRun.runId) {
    state.streamingByThread.set(threadId, {
      runId: data.activeRun.runId,
      text: data.activeRun.text || "",
      thought: data.activeRun.thought || "",
      tools: Array.isArray(data.activeRun.tools) ? data.activeRun.tools : [],
    });
  } else {
    state.streamingByThread.delete(threadId);
  }
  if (threadId === state.activeThreadId) {
    renderChat(true);
    syncComposerState();
  }
}

async function loadConnectors() {
  try {
    const data = await apiFetch("/api/connectors");
    state.connectors = Array.isArray(data?.connectors) ? data.connectors : [];
    state.emailPresets = Array.isArray(data?.emailPresets) ? data.emailPresets : [];
    if (Array.isArray(data?.remoteMcpPresets) && data.remoteMcpPresets.length > 0) {
      state.remoteMcpPresets = data.remoteMcpPresets;
    }
    renderConnectors();
    updateNavBadges();
  } catch (err) {
    showToast(`Connecteurs : ${err.message}`, "err");
  }
}

async function loadChannels() {
  try {
    const data = await apiFetch("/api/channels");
    state.channels = Array.isArray(data?.channels) ? data.channels : [];
    renderExternalChannels();
    updateNavBadges();
  } catch {
    state.channels = [];
    renderExternalChannels();
  }
}

async function loadRoutines() {
  try {
    const [rData, pData] = await Promise.all([
      apiFetch("/api/routines"),
      apiFetch("/api/routines/presets").catch(() => ({ presets: [] })),
    ]);
    state.routines = Array.isArray(rData?.routines) ? rData.routines : [];
    state.routinePresets = Array.isArray(pData?.presets)
      ? pData.presets
      : Array.isArray(pData)
      ? pData
      : [];
    renderRoutinePresets();
    renderRoutines();
    updateNavBadges();
  } catch (err) {
    showToast(`Routines : ${err.message}`, "err");
  }
}

async function loadProfile() {
  try {
    const data = await apiFetch("/api/profile");
    state.profile = data?.profile || null;
    renderProfileCard(false);
  } catch {
    // Graceful fallback if older server
    renderProfileCard(false);
  }
}

async function loadSentinelSessions() {
  try {
    const data = await apiFetch("/api/sentinel/sessions");
    state.sentinelSessions = Array.isArray(data?.sessions) ? data.sessions : [];
    renderSentinelSessionsBanner();
  } catch {
    state.sentinelSessions = [];
    renderSentinelSessionsBanner();
  }
}

async function loadNotificationPreferences() {
  try {
    const data = await apiFetch("/api/notifications/preferences");
    state.notificationPrefs = data?.preferences || null;
    renderQuietHoursCard();
  } catch {
    renderQuietHoursCard();
  }
}

async function loadMemories() {
  try {
    const params = new URLSearchParams();
    params.set("limit", "200");
    if (state.memorySearchQuery.trim()) {
      params.set("q", state.memorySearchQuery.trim());
    }
    if (state.memoryFilter && state.memoryFilter !== "all") {
      params.set("category", state.memoryFilter);
    }
    const data = await apiFetch(`/api/memories?${params.toString()}`);
    state.memories = Array.isArray(data?.memories) ? data.memories : [];
    state.memoriesTotal = typeof data?.total === "number" ? data.total : state.memories.length;
    renderMemories();
  } catch (err) {
    showToast(`Mémoire : ${err.message}`, "err");
  }
}

async function loadActivity() {
  try {
    const params = new URLSearchParams();
    params.set("limit", "100");
    if (state.activityCategoryFilter && state.activityCategoryFilter !== "all") {
      params.set("category", state.activityCategoryFilter);
    }
    if (state.activityStatusFilter && state.activityStatusFilter !== "all") {
      params.set("status", state.activityStatusFilter);
    }
    if (state.activitySearchQuery.trim()) {
      params.set("q", state.activitySearchQuery.trim());
    }
    const data = await apiFetch(`/api/activity?${params.toString()}`);
    state.activity = Array.isArray(data?.items) ? data.items : [];
    state.activityTotal = typeof data?.total === "number" ? data.total : state.activity.length;
    renderActivity();
  } catch (err) {
    showToast(`Activité : ${err.message}`, "err");
  }
}

async function loadRoutineRuns(routineId) {
  if (!routineId) return;
  const prev = state.routineRunsById.get(routineId);
  state.routineRunsById.set(routineId, {
    loading: true,
    error: "",
    runs: prev?.runs || [],
    stats: prev?.stats || null,
  });
  renderRoutines();
  try {
    const data = await apiFetch(`/api/routines/${encodeURIComponent(routineId)}/runs?limit=20`);
    state.routineRunsById.set(routineId, {
      loading: false,
      error: "",
      runs: Array.isArray(data?.runs) ? data.runs : [],
      stats: data?.stats || { total: 0, alerts: 0, silent: 0 },
    });
  } catch (err) {
    state.routineRunsById.set(routineId, {
      loading: false,
      error: err.message || "Impossible de charger l'historique.",
      runs: prev?.runs || [],
      stats: prev?.stats || null,
    });
  }
  renderRoutines();
}

async function searchMessagesCrossThread(query) {
  const trimmed = String(query || "").trim();
  state.sidebarSearchQuery = trimmed;
  const seq = ++state.sidebarSearchSeq;

  const clearBtn = $("btn-clear-sidebar-search");
  if (clearBtn) clearBtn.classList.toggle("hidden", !trimmed);

  if (!trimmed) {
    state.sidebarSearchResults = [];
    state.sidebarSearchLoading = false;
    renderSidebarSearchResults();
    return;
  }

  state.sidebarSearchLoading = true;
  renderSidebarSearchResults();

  try {
    const data = await apiFetch(`/api/messages/search?q=${encodeURIComponent(trimmed)}&limit=20`);
    if (seq !== state.sidebarSearchSeq) return;
    state.sidebarSearchResults = Array.isArray(data?.results) ? data.results : [];
  } catch (err) {
    if (seq !== state.sidebarSearchSeq) return;
    state.sidebarSearchResults = [];
    showToast(`Recherche : ${err.message}`, "err");
  } finally {
    if (seq === state.sidebarSearchSeq) {
      state.sidebarSearchLoading = false;
      renderSidebarSearchResults();
    }
  }
}

async function loadArtifacts() {
  try {
    const qs =
      state.filesThreadFilter && state.filesThreadFilter !== "all"
        ? `?threadId=${encodeURIComponent(state.filesThreadFilter)}`
        : "";
    const data = await apiFetch(`/api/artifacts${qs}`);
    state.artifacts = Array.isArray(data?.artifacts) ? data.artifacts : [];
    renderArtifacts();
    updateNavBadges();
  } catch {
    state.artifacts = [];
    renderArtifacts();
  }
}

async function loadEngines() {
  try {
    const data = await apiFetch("/api/engines");
    state.activeEngine = data?.active || "agy";
    state.engines = Array.isArray(data?.engines) ? data.engines : [];
    for (const eng of state.engines) {
      if (eng.installing) state.installingEngines.add(eng.id);
      else state.installingEngines.delete(eng.id);
    }
    renderEngines();
    updateSidebarEnginePill();
  } catch {
    state.engines = [
      { id: "agy", name: "Antigravity (AGY)", command: "agy", installed: true, description: "Moteur ACP natif par défaut." },
    ];
    renderEngines();
    updateSidebarEnginePill();
  }
}

async function loadPairedDevices() {
  try {
    const data = await apiFetch("/api/pair/devices");
    state.pairedDevices = Array.isArray(data?.devices) ? data.devices : [];
    renderPairedDevices();
  } catch {
    state.pairedDevices = [];
    renderPairedDevices();
  }
}

async function fetchPendingApprovals() {
  try {
    const data = await apiFetch("/api/vault/approvals");
    const list = Array.isArray(data?.approvals) ? data.approvals : [];
    for (const approval of list) {
      enqueueApproval(approval);
    }
  } catch {}
}

async function loadBrowserTabs() {
  try {
    const data = await apiFetch("/api/browser/tabs");
    state.browserTabs = Array.isArray(data?.tabs) ? data.tabs : [];
    renderBrowserTabs();
  } catch {
    state.browserTabs = [];
    renderBrowserTabs();
  }
}

function updateNavBadges() {
  const activeConn = state.connectors.filter((c) => c.id !== "web_fetch" && c.connected && c.enabled).length;
  const connBadge = $("badge-connectors");
  if (connBadge) {
    connBadge.textContent = String(activeConn);
    connBadge.classList.toggle("hidden", activeConn === 0);
  }

  const activeRoutines = state.routines.filter((r) => r.enabled).length;
  const rtBadge = $("badge-routines");
  if (rtBadge) {
    rtBadge.textContent = String(activeRoutines);
    rtBadge.classList.toggle("hidden", activeRoutines === 0);
  }

  const filesCount = state.artifacts.length;
  const fBadge = $("badge-files");
  if (fBadge) {
    fBadge.textContent = String(filesCount);
    fBadge.classList.toggle("hidden", filesCount === 0);
  }
}

// ============================================================================
// Navigation & Responsive Sidebar
// ============================================================================

const VIEW_META = {
  chat: { title: "Fil principal", subtitle: "Assistant autonome souverain" },
  connectors: { title: "Plugins", subtitle: "Services connectés et serveurs MCP protégés par Sentinel" },
  files: { title: "Fichiers & Livrables", subtitle: "Documents et exports générés sur ta VM" },
  browser: { title: "Navigateur Live", subtitle: "Chrome isolé de ta VM · Reprise en main directe" },
  settings: { title: "Réglages", subtitle: "Mon IA, préférences de l'app et serveur privé" },
};

function setSettingsTab(tab) {
  const normalized = tab === "permissions" ? "app" : tab;
  const clean = normalized === "app" || normalized === "server" ? normalized : "ai";
  state.settingsTab = clean;
  $("settings-tabs")?.querySelectorAll("[data-stab]").forEach((btn) => {
    const active = btn.dataset.stab === clean;
    btn.classList.toggle("active", active);
    btn.setAttribute("aria-selected", active ? "true" : "false");
  });
  $("settings-panel-ai")?.classList.toggle("hidden", clean !== "ai");
  $("settings-panel-app")?.classList.toggle("hidden", clean !== "app");
  $("settings-panel-server")?.classList.toggle("hidden", clean !== "server");
}

function navigateTo(view, opts = {}) {
  const valid = VIEW_META[view] ? view : "chat";
  state.currentView = valid;

  document.querySelectorAll(".nav-item").forEach((btn) => {
    btn.classList.toggle("active", btn.dataset.nav === valid);
  });
  document.querySelectorAll(".view").forEach((sec) => {
    sec.classList.toggle("active", sec.id === `view-${valid}`);
  });

  if (!opts.skipHash && location.hash !== `#${valid}`) {
    history.replaceState(null, "", `#${valid}`);
  }

  closeMobileSidebar();
  updateTopbar();

  if (valid !== "chat") {
    stopBrowserPreviewPolling();
  }

  if (valid === "chat") {
    renderSentinelSessionsBanner();
    renderChat(false);
    ensureBrowserPreviewPolling();
  } else if (valid === "connectors") {
    void loadConnectors();
  } else if (valid === "files") {
    void loadArtifacts();
  } else if (valid === "browser") {
    void ensureLiveBrowserLoaded();
    void loadBrowserTabs();
  } else if (valid === "settings") {
    if (opts.settingsTab) {
      setSettingsTab(opts.settingsTab);
    }
    void loadEngines();
    void loadHealth();
    void loadPairedDevices();
    void refreshPermissionsUi();
  }
}

function setMemorySubTab(tab) {
  const clean = tab === "activity" ? "activity" : "memories";
  state.memorySubTab = clean;
  $("memory-subtabs")?.querySelectorAll(".seg-btn").forEach((b) => {
    b.classList.toggle("active", b.dataset.memtab === clean);
  });
  $("panel-memories")?.classList.toggle("hidden", clean !== "memories");
  $("panel-activity")?.classList.toggle("hidden", clean !== "activity");
}

function highlightSectionById(sectionId) {
  const el = $(sectionId);
  if (!el) return;
  requestAnimationFrame(() => {
    el.scrollIntoView({ behavior: "smooth", block: "start" });
    const card = el.querySelector(".card") || el;
    card.classList.remove("section-highlight");
    void card.offsetWidth;
    card.classList.add("section-highlight");
    setTimeout(() => card.classList.remove("section-highlight"), 1600);
  });
}

// ============================================================================
// Unified Deep-Link Routing (#route, ?deepLink=..., https://ruzu.me/open/..., ruzu://...)
// ============================================================================

function parseDeepLink(rawInput) {
  if (!rawInput) return null;

  // Handle Service Worker postMessage object
  if (typeof rawInput === "object") {
    const candidate = String(rawInput.deepLink || rawInput.hash || "").trim();
    if (candidate) {
      const parsed = parseDeepLink(candidate);
      if (parsed) return parsed;
    }
    if (rawInput.approvalId) {
      const id = String(rawInput.approvalId).trim();
      return { kind: "approval", id, canonicalHash: `#approval/${encodeURIComponent(id)}` };
    }
    if (rawInput.threadId) {
      const id = String(rawInput.threadId).trim();
      return { kind: "thread", id, canonicalHash: `#thread/${encodeURIComponent(id)}` };
    }
    if (rawInput.channel === "watchers" || rawInput.channel === "routines") {
      return { kind: "view", view: "chat", canonicalHash: "#chat" };
    }
    return null;
  }

  let s = String(rawInput).trim();
  if (!s) return null;

  // Query-string extraction (?deepLink=... / ?route=... / ?threadId=... / ?approvalId=... / ?tab=...)
  // Never reads tokens or secrets from URL parameters!
  if (s.startsWith("?")) {
    const qs = new URLSearchParams(s);
    const dl = qs.get("deepLink") || qs.get("deeplink") || qs.get("route") || qs.get("open") || qs.get("tab");
    if (dl) return parseDeepLink(dl);
    const approvalId = qs.get("approvalId") || qs.get("approval");
    if (approvalId) {
      return { kind: "approval", id: approvalId.trim(), canonicalHash: `#approval/${encodeURIComponent(approvalId.trim())}` };
    }
    const threadId = qs.get("threadId") || qs.get("thread");
    if (threadId) {
      return { kind: "thread", id: threadId.trim(), canonicalHash: `#thread/${encodeURIComponent(threadId.trim())}` };
    }
    return null;
  }

  // Strip known prefixes: ruzu://, https://ruzu.me/open/, /app/#, #
  if (/^ruzu:\/\//i.test(s)) {
    s = s.replace(/^ruzu:\/\//i, "").replace(/^open\//i, "");
  } else if (/^https?:\/\/[^/]+\/open\//i.test(s)) {
    s = s.replace(/^https?:\/\/[^/]+\/open\//i, "");
  } else if (/^https?:\/\/[^/]+\/app\/#/i.test(s)) {
    s = s.replace(/^https?:\/\/[^/]+\/app\/#/i, "");
  } else if (s.startsWith("/app/#")) {
    s = s.slice("/app/#".length);
  } else if (s.startsWith("#")) {
    s = s.slice(1);
  }
  s = s.replace(/^\/+/, "");
  if (!s) return null;

  const qIdx = s.indexOf("?");
  const pathPart = qIdx >= 0 ? s.slice(0, qIdx) : s;
  const queryPart = qIdx >= 0 ? s.slice(qIdx + 1) : "";
  const segments = pathPart.split("/").filter(Boolean);
  const head = (segments[0] || "").toLowerCase();
  const tail = segments.slice(1).join("/");
  let decodedTail = tail;
  try {
    decodedTail = decodeURIComponent(tail);
  } catch {
    decodedTail = tail;
  }

  if (head === "thread" && decodedTail) {
    return { kind: "thread", id: decodedTail, canonicalHash: `#thread/${encodeURIComponent(decodedTail)}` };
  }
  if ((head === "approval" || head === "approvals" || head === "sentinel") && decodedTail) {
    return { kind: "approval", id: decodedTail, canonicalHash: `#approval/${encodeURIComponent(decodedTail)}` };
  }
  if (head === "share") {
    const params = new URLSearchParams(queryPart);
    return {
      kind: "share",
      text: params.get("text") || "",
      url: params.get("url") || "",
      canonicalHash: "#chat",
    };
  }
  if (head === "browser") return { kind: "view", view: "browser", canonicalHash: "#browser" };
  if (head === "routines" || head === "watchers" || head === "quiet-hours" || head === "profile" || head === "memory" || head === "activity") {
    return { kind: "view", view: "chat", canonicalHash: "#chat" };
  }
  if (head === "extensions" || head === "connectors" || head === "channels") {
    return { kind: "view", view: "connectors", canonicalHash: "#extensions" };
  }
  if (head === "artifacts" || head === "files") return { kind: "view", view: "files", canonicalHash: "#artifacts" };
  if (head === "settings") return { kind: "view", view: "settings", canonicalHash: "#settings" };
  if (head === "permissions") {
    return { kind: "view", view: "settings", settingsTab: "app", scrollTarget: "permissions-section", canonicalHash: "#permissions" };
  }
  if (head === "voice") return { kind: "view", view: "chat", canonicalHash: "#chat" };
  if (head === "chat" || head === "home") return { kind: "view", view: "chat", canonicalHash: "#chat" };
  return null;
}

async function handleDeepLink(rawTarget, opts = {}) {
  const parsed = parseDeepLink(rawTarget);
  if (!parsed) return false;

  // Defer until authenticated if still on boot screen or auth gate
  if ($("app-shell")?.classList.contains("hidden")) {
    state.pendingDeepLink = rawTarget;
    return true;
  }

  if (parsed.kind === "thread") {
    if (!state.threads.some((t) => t.id === parsed.id)) {
      await loadThreads();
    }
    if (state.threads.some((t) => t.id === parsed.id)) {
      await selectThread(parsed.id, { skipHash: opts.skipHash });
    } else {
      navigateTo("chat", { skipHash: true });
      showToast("Fil introuvable ou archivé.", "err");
    }
    if (!opts.skipHash && parsed.canonicalHash && location.hash !== parsed.canonicalHash) {
      history.replaceState(null, "", parsed.canonicalHash);
    }
    return true;
  }

  if (parsed.kind === "approval") {
    if (!opts.skipHash && parsed.canonicalHash && location.hash !== parsed.canonicalHash) {
      history.replaceState(null, "", parsed.canonicalHash);
    }
    if (state.currentView !== "chat") {
      navigateTo("chat", { skipHash: true });
    }
    let found = state.pendingApprovals.find((a) => a.id === parsed.id);
    if (!found) {
      await fetchPendingApprovals();
      found = state.pendingApprovals.find((a) => a.id === parsed.id);
    }
    if (found) {
      showApprovalModal(found);
    } else {
      showToast("Cette validation Sentinel a déjà été traitée ou a expiré.");
    }
    return true;
  }

  if (parsed.kind === "share") {
    navigateTo("chat", { skipHash: true });
    const draft = [parsed.text.trim(), parsed.url.trim()].filter(Boolean).join("\n");
    if (draft) {
      const input = $("composer-input");
      if (input) {
        input.value = draft;
        autoResizeComposer();
        input.focus();
      }
      showToast("Contenu partagé prêt dans le compositeur.", "positive");
    }
    if (!opts.skipHash) {
      history.replaceState(null, "", "#chat");
    }
    return true;
  }

  if (parsed.kind === "view") {
    navigateTo(parsed.view, { skipHash: true, subtab: parsed.subtab, settingsTab: parsed.settingsTab });
    if (!opts.skipHash && parsed.canonicalHash && location.hash !== parsed.canonicalHash) {
      history.replaceState(null, "", parsed.canonicalHash);
    }
    if (parsed.scrollTarget) {
      if (parsed.scrollTarget === "profile-card-details") {
        const det = $("profile-card-details");
        if (det) det.open = true;
      }
      highlightSectionById(parsed.scrollTarget);
    }
    return true;
  }

  return false;
}

function updateTopbar() {
  const titleEl = $("topbar-title");
  const subEl = $("topbar-subtitle");
  const badgeEl = $("topbar-kind-badge");
  const resetBtn = $("btn-reset-thread");

  if (state.currentView === "chat") {
    const active = state.threads.find((t) => t.id === state.activeThreadId);
    titleEl.textContent = active?.title || "Fil principal";
    if (active?.kind === "goal") {
      badgeEl.textContent = active.status === "archived" ? "Objectif archivé" : "Objectif";
      badgeEl.className = "pill-badge accent";
      badgeEl.classList.remove("hidden");
      subEl.textContent = active.goalSummary || "Objectif autonome suivi par Ruzu";
    } else {
      badgeEl.classList.add("hidden");
      const eng = state.engines.find((e) => e.id === state.activeEngine);
      subEl.textContent = eng ? `Moteur : ${eng.name}` : "Assistant autonome souverain";
    }
    resetBtn.classList.remove("hidden");
  } else {
    const meta = VIEW_META[state.currentView] || VIEW_META.chat;
    titleEl.textContent = meta.title;
    subEl.textContent = meta.subtitle;
    badgeEl.classList.add("hidden");
    resetBtn.classList.add("hidden");
  }
}

function closeMobileSidebar() {
  $("app-shell").classList.remove("sidebar-open");
  $("sidebar-backdrop").classList.add("hidden");
}

function toggleSidebar() {
  const shell = $("app-shell");
  if (window.innerWidth <= 900) {
    const opening = !shell.classList.contains("sidebar-open");
    shell.classList.toggle("sidebar-open", opening);
    $("sidebar-backdrop").classList.toggle("hidden", !opening);
  } else {
    shell.classList.toggle("sidebar-collapsed");
  }
}

// ============================================================================
// Threads & Autonomous Goals
// ============================================================================

function renderThreadsList() {
  const container = $("threads-list");
  if (!container) return;

  const visible = state.threads.filter((t) =>
    state.showArchivedThreads ? true : t.status !== "archived"
  );

  // Sort: main first, then pinned, then most recently updated
  visible.sort((a, b) => {
    if (a.id === "main") return -1;
    if (b.id === "main") return 1;
    if (Boolean(a.pinned) !== Boolean(b.pinned)) return a.pinned ? -1 : 1;
    return (b.updatedAt || 0) - (a.updatedAt || 0);
  });

  if (visible.length === 0) {
    container.innerHTML = `<div class="muted small" style="padding:10px 6px">Aucun fil actif.</div>`;
    return;
  }

  container.innerHTML = visible
    .map((t) => {
      const isActive = t.id === state.activeThreadId;
      const isGoal = t.kind === "goal";
      const isArchived = t.status === "archived";
      const iconSvg = isGoal
        ? `<svg class="thread-icon" viewBox="0 0 24 24" width="15" height="15" fill="none" stroke="currentColor" stroke-width="2"><circle cx="12" cy="12" r="9"/><circle cx="12" cy="12" r="4"/><circle cx="12" cy="12" r="1" fill="currentColor"/></svg>`
        : `<svg class="thread-icon" viewBox="0 0 24 24" width="15" height="15" fill="none" stroke="currentColor" stroke-width="2"><path d="M21 15a2 2 0 0 1-2 2H7l-4 4V5a2 2 0 0 1 2-2h14a2 2 0 0 1 2 2z"/></svg>`;
      const preview = t.lastMessagePreview || t.goalSummary || (isGoal ? "Objectif autonome" : "Fil de discussion");
      const count = Number(t.messageCount || 0);
      const actionsHtml =
        t.id === "main"
          ? `<button type="button" class="thread-act-btn" data-thread-act="reset" data-tid="main" title="Réinitialiser le fil principal">↺</button>`
          : `<button type="button" class="thread-act-btn" data-thread-act="pin" data-tid="${escapeHtml(t.id)}" title="${t.pinned ? "Désépingler" : "Épingler"}">${t.pinned ? "★" : "☆"}</button>` +
            `<button type="button" class="thread-act-btn" data-thread-act="edit" data-tid="${escapeHtml(t.id)}" title="Modifier">✎</button>` +
            `<button type="button" class="thread-act-btn" data-thread-act="archive" data-tid="${escapeHtml(t.id)}" title="${isArchived ? "Restaurer" : "Archiver"}">${isArchived ? "↩" : "⤓"}</button>` +
            `<button type="button" class="thread-act-btn danger" data-thread-act="delete" data-tid="${escapeHtml(t.id)}" title="Supprimer">✕</button>`;

      return (
        `<div class="thread-item ${isActive ? "active" : ""} ${isGoal ? "goal" : ""} ${isArchived ? "archived" : ""}" data-select-thread="${escapeHtml(t.id)}" role="listitem" tabindex="0">` +
          iconSvg +
          `<div class="thread-body">` +
            `<div class="thread-title-row">` +
              `<span class="thread-title">${t.pinned && t.id !== "main" ? "★ " : ""}${escapeHtml(t.title)}</span>` +
              (count > 0 ? `<span class="thread-count">${count}</span>` : "") +
            `</div>` +
            `<div class="thread-preview">${escapeHtml(preview)}</div>` +
          `</div>` +
          `<div class="thread-actions">${actionsHtml}</div>` +
        `</div>`
      );
    })
    .join("");
}

function renderSidebarSearchResults() {
  const resultsEl = $("sidebar-search-results");
  const threadsEl = $("threads-list");
  if (!resultsEl || !threadsEl) return;

  const q = state.sidebarSearchQuery.trim();
  if (!q) {
    resultsEl.classList.add("hidden");
    resultsEl.innerHTML = "";
    threadsEl.classList.remove("hidden");
    return;
  }

  threadsEl.classList.add("hidden");
  resultsEl.classList.remove("hidden");

  if (state.sidebarSearchLoading) {
    resultsEl.innerHTML = `<div class="muted small" style="padding:10px 6px">Recherche dans tous les fils…</div>`;
    return;
  }

  if (state.sidebarSearchResults.length === 0) {
    resultsEl.innerHTML = `<div class="muted small" style="padding:10px 6px">Aucun message trouvé pour « ${escapeHtml(q)} ».</div>`;
    return;
  }

  resultsEl.innerHTML = state.sidebarSearchResults
    .map((r) => {
      const tid = r.threadId || r.thread_id || "main";
      const mid = r.messageId ?? r.message_id ?? "";
      const threadTitle =
        r.threadTitle ||
        r.thread_title ||
        state.threads.find((t) => t.id === tid)?.title ||
        "Fil principal";
      const roleLabel = r.role === "user" ? "Toi" : r.role === "routine" ? "Veille" : "Ruzu";
      const created = r.createdAt || r.created_at;
      const snippet = String(r.snippet || "").replace(/<\/?mark>/gi, "").replace(/<\/?b>/gi, "");
      return (
        `<button type="button" class="search-result-item" role="listitem" data-search-jump-thread="${escapeHtml(tid)}" data-search-jump-msg="${escapeHtml(String(mid))}">` +
          `<div class="search-result-head">` +
            `<span class="search-result-thread">${escapeHtml(threadTitle)}</span>` +
            `<span class="muted">${escapeHtml(roleLabel)}${created ? ` · ${escapeHtml(formatDateTime(created))}` : ""}</span>` +
          `</div>` +
          `<div class="search-result-snippet">${escapeHtml(snippet)}</div>` +
        `</button>`
      );
    })
    .join("");
}

function syncThreadSelects() {
  const rtSelect = $("rt-thread");
  const ertSelect = $("ert-thread");
  const fileSelect = $("files-thread-filter");
  const activeThreads = state.threads.filter((t) => t.status !== "archived");

  for (const sel of [rtSelect, ertSelect]) {
    if (!sel) continue;
    const prev = sel.value || "main";
    sel.innerHTML = activeThreads
      .map((t) => `<option value="${escapeHtml(t.id)}">${escapeHtml(t.title)}${t.kind === "goal" ? " (Objectif)" : ""}</option>`)
      .join("");
    if (activeThreads.some((t) => t.id === prev)) sel.value = prev;
  }

  if (fileSelect) {
    const prev = state.filesThreadFilter || "all";
    fileSelect.innerHTML =
      `<option value="all">Tous les fils</option>` +
      state.threads
        .map((t) => `<option value="${escapeHtml(t.id)}">${escapeHtml(t.title)}</option>`)
        .join("");
    fileSelect.value = prev;
  }
}

async function selectThread(threadId, opts = {}) {
  if (state.activeThreadId !== threadId) {
    stopBrowserPreviewPolling();
  }
  state.activeThreadId = threadId;
  renderThreadsList();
  navigateTo("chat", { skipHash: true });
  if (!opts.skipHash) {
    const nextHash = threadId === "main" ? "#chat" : `#thread/${encodeURIComponent(threadId)}`;
    if (location.hash !== nextHash) {
      history.replaceState(null, "", nextHash);
    }
  }
  try {
    await loadMessages(threadId);
    if (opts.highlightMessageId) {
      requestAnimationFrame(() => {
        const targetEl = document.querySelector(
          `#chat-messages [data-msg-id="${CSS.escape(String(opts.highlightMessageId))}"]`
        );
        if (targetEl) {
          targetEl.scrollIntoView({ behavior: "smooth", block: "center" });
          targetEl.classList.remove("msg-highlight");
          void targetEl.offsetWidth;
          targetEl.classList.add("msg-highlight");
          setTimeout(() => targetEl.classList.remove("msg-highlight"), 2000);
        }
      });
    }
  } catch (err) {
    showToast(`Impossible de charger ce fil : ${err.message}`, "err");
  }
}

function openThreadModal(editThread = null) {
  state.editingThreadId = editThread?.id || null;
  state.threadModalKind = editThread?.kind || "chat";
  $("thread-modal-title").textContent = editThread ? "Modifier le fil" : "Nouveau fil ou objectif";
  $("btn-submit-thread-modal").textContent = editThread ? "Enregistrer" : "Créer";
  $("tm-title").value = editThread?.title || "";
  $("tm-goal-summary").value = editThread?.goalSummary || "";

  const seg = $("thread-kind-segmented");
  seg.classList.toggle("hidden", Boolean(editThread));
  seg.querySelectorAll(".seg-btn").forEach((b) => {
    b.classList.toggle("active", b.dataset.tkind === state.threadModalKind);
  });
  $("tm-goal-wrap").classList.toggle("hidden", state.threadModalKind !== "goal");
  $("thread-modal").classList.remove("hidden");
  setTimeout(() => $("tm-title").focus(), 40);
}

function closeThreadModal() {
  $("thread-modal").classList.add("hidden");
  state.editingThreadId = null;
}

async function submitThreadModal(e) {
  e.preventDefault();
  const title = $("tm-title").value.trim();
  const goalSummary = $("tm-goal-summary").value.trim();
  if (!title) return;

  const btn = $("btn-submit-thread-modal");
  btn.disabled = true;
  try {
    if (state.editingThreadId) {
      const data = await apiFetch(`/api/threads/${encodeURIComponent(state.editingThreadId)}`, {
        method: "PATCH",
        body: { title, goalSummary },
      });
      if (Array.isArray(data?.threads)) state.threads = data.threads;
      renderThreadsList();
      syncThreadSelects();
      updateTopbar();
      showToast("Fil mis à jour.", "positive");
    } else {
      const data = await apiFetch("/api/threads", {
        method: "POST",
        body: { title, kind: state.threadModalKind, goalSummary },
      });
      if (Array.isArray(data?.threads)) state.threads = data.threads;
      renderThreadsList();
      syncThreadSelects();
      if (data?.thread?.id) {
        await selectThread(data.thread.id);
      }
      showToast(state.threadModalKind === "goal" ? "Objectif créé." : "Fil créé.", "positive");
    }
    closeThreadModal();
  } catch (err) {
    showToast(err.message, "err");
  } finally {
    btn.disabled = false;
  }
}

async function handleThreadAction(action, tid) {
  const thread = state.threads.find((t) => t.id === tid);
  if (!thread) return;

  try {
    if (action === "reset") {
      if (!confirm(`Réinitialiser tous les messages de « ${thread.title} » ?`)) return;
      await apiFetch(`/api/messages?threadId=${encodeURIComponent(tid)}`, { method: "DELETE" });
      state.messagesByThread.set(tid, []);
      if (tid === state.activeThreadId) renderChat();
      await loadThreads();
      showToast("Fil réinitialisé.", "positive");
      return;
    }
    if (action === "edit") {
      openThreadModal(thread);
      return;
    }
    if (action === "pin") {
      const data = await apiFetch(`/api/threads/${encodeURIComponent(tid)}`, {
        method: "PATCH",
        body: { pinned: !thread.pinned },
      });
      if (Array.isArray(data?.threads)) state.threads = data.threads;
      renderThreadsList();
      return;
    }
    if (action === "archive") {
      const nextStatus = thread.status === "archived" ? "active" : "archived";
      const data = await apiFetch(`/api/threads/${encodeURIComponent(tid)}`, {
        method: "PATCH",
        body: { status: nextStatus },
      });
      if (Array.isArray(data?.threads)) state.threads = data.threads;
      if (nextStatus === "archived" && state.activeThreadId === tid) {
        await selectThread("main");
      }
      renderThreadsList();
      syncThreadSelects();
      showToast(nextStatus === "archived" ? "Fil archivé." : "Fil restauré.", "positive");
      return;
    }
    if (action === "delete") {
      if (!confirm(`Supprimer définitivement « ${thread.title} » et son historique ?`)) return;
      const data = await apiFetch(`/api/threads/${encodeURIComponent(tid)}`, { method: "DELETE" });
      state.messagesByThread.delete(tid);
      if (Array.isArray(data?.threads)) state.threads = data.threads;
      if (state.activeThreadId === tid) {
        await selectThread("main");
      }
      renderThreadsList();
      syncThreadSelects();
      showToast("Fil supprimé.", "positive");
    }
  } catch (err) {
    showToast(err.message, "err");
  }
}

// ============================================================================
// Chat Rendering, Live Streaming, Images, Voice Dictation & Read-Aloud TTS
// ============================================================================

function renderChat(forceScrollBottom = false) {
  const container = $("chat-messages");
  if (!container) return;

  const scrollEl = $("chat-scroll");
  const wasNearBottom =
    forceScrollBottom || scrollEl.scrollHeight - scrollEl.scrollTop - scrollEl.clientHeight < 140;

  const messages = state.messagesByThread.get(state.activeThreadId) || [];
  const streaming = state.streamingByThread.get(state.activeThreadId) || null;

  if (messages.length === 0 && !streaming) {
    const active = state.threads.find((t) => t.id === state.activeThreadId);
    const headline =
      active?.kind === "goal"
        ? `Objectif : ${active.title}`
        : "Bonjour, comment puis-je t'aider ?";
    const sub =
      active?.kind === "goal" && active.goalSummary
        ? active.goalSummary
        : "Je peux consulter tes emails, ton agenda, naviguer sur le web, surveiller des pages et préparer tes documents.";

    container.innerHTML =
      `<div class="chat-empty">` +
        bareHouseMascotSvg(68, false) +
        `<h2>${escapeHtml(headline)}</h2>` +
        `<p>${escapeHtml(sub)}</p>` +
        `<div class="starter-grid">` +
          `<button type="button" class="starter-card" data-prompt="Résume mes emails non lus importants et propose-moi les réponses prioritaires.">` +
            `<strong>Trier mes emails importants</strong><span>Synthèse rapide + suggestions de réponses</span>` +
          `</button>` +
          `<button type="button" class="starter-card" data-prompt="Qu'ai-je prévu dans mon agenda aujourd'hui et demain ? Prépare-moi un bref récapitulatif.">` +
            `<strong>Brief de mon agenda</strong><span>Prochains rendez-vous et points clés</span>` +
          `</button>` +
          `<button type="button" class="starter-card" data-prompt="Aide-moi à mettre en place une veille silencieuse sur une page web ou un sujet important.">` +
            `<strong>Créer une veille proactive</strong><span>Alerte uniquement en cas de nouveauté</span>` +
          `</button>` +
          `<button type="button" class="starter-card" data-prompt="Liste ce que tu sais sur mes préférences en mémoire et ce que tu peux faire avec mes connecteurs actifs.">` +
            `<strong>Explorer mes outils &amp; mémoire</strong><span>Connecteurs actifs, MCP et souvenirs</span>` +
          `</button>` +
        `</div>` +
      `</div>`;
    return;
  }

  const parts = messages.map((msg) => renderMessageHtml(msg));
  if (streaming) {
    parts.push(renderStreamingHtml(streaming));
  }
  container.innerHTML = parts.join("");

  if (streaming) {
    ensureBrowserPreviewPolling();
  } else {
    stopBrowserPreviewPolling();
  }

  if (wasNearBottom) {
    requestAnimationFrame(() => {
      scrollEl.scrollTop = scrollEl.scrollHeight;
    });
  }
}

function renderMessageHtml(msg) {
  const role = msg.role || "assistant";
  const timeStr = formatTime(msg.created_at || msg.createdAt);

  if (role === "user") {
    const imgsHtml =
      Array.isArray(msg.images) && msg.images.length > 0
        ? `<div class="msg-images">${msg.images
            .map((img) => {
              const mime = /^image\/(png|jpeg|jpg|webp|gif)$/i.test(img.mimeType || "")
                ? img.mimeType
                : "image/jpeg";
              return `<img class="msg-image-thumb" src="data:${escapeHtml(mime)};base64,${escapeHtml(img.data)}" alt="Image envoyée" />`;
            })
            .join("")}</div>`
        : "";
    const queuedItems = state.queuedByThread.get(msg.thread_id || state.activeThreadId) || [];
    const queueEntry = queuedItems.find(
      (q) => q.messageId === msg.id || (msg.client_message_id && q.clientMessageId === msg.client_message_id)
    );
    const delivery = queueEntry?.status || msg.delivery_status || "";
    let deliveryHtml = "";
    if (delivery === "sending") {
      deliveryHtml = `<div class="msg-delivery-row"><span class="msg-delivery-pill">Envoi…</span></div>`;
    } else if (delivery === "steered") {
      deliveryHtml = `<div class="msg-delivery-row"><span class="msg-delivery-pill positive">⚡ Transmis en direct</span></div>`;
    } else if (delivery === "queued") {
      const qIdAttr = queueEntry?.id ? escapeHtml(queueEntry.id) : "";
      const actions = qIdAttr
        ? `<button type="button" class="msg-delivery-action" data-prioritize-queue="${qIdAttr}">Prioriser</button>` +
          `<button type="button" class="msg-delivery-action muted" data-cancel-queue="${qIdAttr}" title="Retirer de la file">×</button>`
        : "";
      deliveryHtml =
        `<div class="msg-delivery-row">` +
          `<span class="msg-delivery-pill accent">En file · au tour suivant</span>` +
          actions +
        `</div>`;
    } else if (delivery === "held_approval") {
      deliveryHtml = `<div class="msg-delivery-row"><span class="msg-delivery-pill accent">En attente de ta validation Sentinel</span></div>`;
    } else if (delivery === "cancelled") {
      deliveryHtml = `<div class="msg-delivery-row"><span class="msg-delivery-pill muted">Annulé</span></div>`;
    }
    return (
      `<div class="msg-row user">` +
        `<div class="msg-bubble-user">${imgsHtml}<div>${escapeHtml(msg.text || "")}</div></div>` +
        deliveryHtml +
        `<span class="msg-time">${escapeHtml(timeStr)}</span>` +
      `</div>`
    );
  }

  const tools = Array.isArray(msg.tool_events) ? msg.tool_events : [];
  const toolsHtml =
    tools.length > 0
      ? renderToolsTimelineHtml(tools, { live: false, open: false })
      : "";

  const takeoverHtml = msg.takeover_requested
    ? `<div class="takeover-card">` +
        `<span>${escapeHtml(msg.browser_url && msg.browser_url !== "live" ? `Action requise sur ${msg.browser_url}` : "Ruzu a besoin que tu prennes la main dans le navigateur.")}</span>` +
        `<button type="button" class="btn btn-seal btn-sm" data-open-browser="1">Prendre la main</button>` +
      `</div>`
    : "";

  const artifactsHtml =
    Array.isArray(msg.artifacts) && msg.artifacts.length > 0
      ? `<div class="chips-row">${msg.artifacts
          .map(
            (a) =>
              `<button type="button" class="chip" data-download-artifact="${escapeHtml(a.id)}">📄 ${escapeHtml(a.title || a.filename)}</button>`
          )
          .join("")}</div>`
      : "";

  const isSpeaking = state.speakingMsgId === String(msg.id);
  const headHtml =
    role === "routine"
      ? `<div class="msg-head-meta"><span class="pill-badge positive">Veille / Routine</span></div>`
      : "";

  return (
    `<div class="msg-row ${escapeHtml(role)}" data-msg-id="${escapeHtml(String(msg.id))}">` +
      `<div class="msg-card-assistant ${role === "routine" ? "routine" : ""}">` +
        headHtml +
        toolsHtml +
        `<div class="md-prose">${renderSafeMarkdown(msg.text || "")}</div>` +
        artifactsHtml +
        takeoverHtml +
        `<div class="msg-actions">` +
          `<span class="msg-time">${escapeHtml(timeStr)}</span>` +
          `<div class="row-xs">` +
            `<button type="button" class="msg-action-btn ${isSpeaking ? "active" : ""}" data-speak-msg="${escapeHtml(String(msg.id))}" title="Lire à voix haute (fr-FR)">` +
              `<span>${isSpeaking ? "■ Arrêter" : "🔊 Écouter"}</span>` +
            `</button>` +
            `<button type="button" class="msg-action-btn" data-copy-msg="${escapeHtml(String(msg.id))}" title="Copier la réponse">` +
              `<span>Copier</span>` +
            `</button>` +
          `</div>` +
        `</div>` +
      `</div>` +
    `</div>`
  );
}

function normalizeToolStatus(tool) {
  const raw = String(tool?.status || "").toLowerCase();
  if (raw === "waiting_sentinel" || raw === "waiting_approval" || raw === "sentinel") {
    return "waiting_sentinel";
  }
  if (raw === "running" || raw === "pending" || raw === "in_progress") {
    return "running";
  }
  if (raw === "error" || raw === "failed" || raw === "denied" || raw === "blocked") {
    return "error";
  }
  return "done";
}

function renderToolStepLi(tool) {
  const st = normalizeToolStatus(tool);
  const icon =
    st === "waiting_sentinel"
      ? "🛡️"
      : st === "running"
      ? "⏳"
      : st === "error"
      ? "✕"
      : "✓";
  const cls =
    st === "waiting_sentinel"
      ? "step-sentinel"
      : st === "running"
      ? "step-running"
      : st === "error"
      ? "step-error"
      : "step-done";

  const actionTitle = humanToolAction(tool, st === "done");
  const rawSummary = String(tool?.summary || "").trim();
  const showSummary = rawSummary && rawSummary.toLowerCase() !== actionTitle.toLowerCase();
  const durRaw = tool?.durationMs ?? tool?.duration_ms ?? null;
  const durText = formatDurationMs(durRaw);

  return (
    `<li class="timeline-step ${cls}">` +
      `<div class="step-left">` +
        `<span class="step-icon" aria-hidden="true">${icon}</span>` +
        `<div class="step-body">` +
          `<span class="step-title">${escapeHtml(actionTitle)}</span>` +
          (showSummary ? `<span class="step-summary">${escapeHtml(rawSummary)}</span>` : "") +
        `</div>` +
      `</div>` +
      (durText ? `<span class="step-duration">${escapeHtml(durText)}</span>` : "") +
    `</li>`
  );
}

function renderToolsTimelineHtml(tools, { live = false, open = false } = {}) {
  if (!Array.isArray(tools) || tools.length === 0) return "";
  const count = tools.length;
  const hasWaiting = tools.some((t) => normalizeToolStatus(t) === "waiting_sentinel");
  const hasRunning = tools.some((t) => normalizeToolStatus(t) === "running");
  const totalMs = tools.reduce((acc, t) => {
    const d = Number(t?.durationMs ?? t?.duration_ms ?? 0);
    return Number.isFinite(d) && d > 0 ? acc + d : acc;
  }, 0);
  const totalText = totalMs > 0 ? ` · ${formatDurationMs(totalMs)}` : "";

  let summaryText = "";
  if (live) {
    if (hasWaiting) {
      summaryText = `🛡️ ${count} étape${count > 1 ? "s" : ""} · En attente Sentinel`;
    } else if (hasRunning) {
      summaryText = `⏳ ${count} étape${count > 1 ? "s" : ""} en cours…`;
    } else {
      summaryText = `✓ ${count} étape${count > 1 ? "s" : ""} effectuée${count > 1 ? "s" : ""}${totalText}`;
    }
  } else {
    summaryText = `✓ ${count} étape${count > 1 ? "s" : ""} effectuée${count > 1 ? "s" : ""}${totalText}`;
  }

  return (
    `<details class="live-timeline" data-live-timeline="${live ? "1" : "0"}" ${open ? "open" : ""}>` +
      `<summary><span>${escapeHtml(summaryText)}</span></summary>` +
      `<ul class="timeline-steps">${tools.map((t) => renderToolStepLi(t)).join("")}</ul>` +
    `</details>`
  );
}

function getLiveStatusLabel(tools) {
  if (!Array.isArray(tools) || tools.length === 0) return "Ruzu réfléchit…";
  const waiting = [...tools].reverse().find((t) => normalizeToolStatus(t) === "waiting_sentinel");
  if (waiting) return waiting.summary || "Validation Sentinel requise…";
  const running = [...tools].reverse().find((t) => normalizeToolStatus(t) === "running");
  const target = running || tools[tools.length - 1];
  return target.summary || humanToolAction(target, false);
}

// --- Live Browser Mini-Preview (Authenticated fetch -> Blob -> ObjectURL) ---

function isVaultRedactionActive() {
  return state.pendingApprovals.length > 0;
}

function hasActiveBrowserTool(streaming) {
  return Boolean(
    streaming &&
      Array.isArray(streaming.tools) &&
      streaming.tools.some((t) => isBrowserToolName(t?.name))
  );
}

function revokeBrowserPreviewUrl() {
  if (state.browserPreviewBlobUrl) {
    try {
      URL.revokeObjectURL(state.browserPreviewBlobUrl);
    } catch {}
    state.browserPreviewBlobUrl = null;
  }
}

function stopBrowserPreviewPolling({ clearUrl = true } = {}) {
  if (state.browserPreviewPollTimer) {
    clearInterval(state.browserPreviewPollTimer);
    state.browserPreviewPollTimer = null;
  }
  state.browserPreviewInFlight = false;
  state.browserPreviewStatus = "idle";
  if (clearUrl) {
    revokeBrowserPreviewUrl();
  }
}

function renderBrowserPreviewDom() {
  const frame = $("streaming-browser-preview-frame");
  if (!frame) return;

  const status = state.browserPreviewStatus;
  if (status === "redacted") {
    frame.innerHTML =
      `<div class="browser-mini-redacted">` +
        `<span style="font-size:1.35rem" aria-hidden="true">🛡️</span>` +
        `<strong>Masqué · Coffre-fort actif</strong>` +
        `<span>Capture suspendue pendant la saisie protégée de tes identifiants.</span>` +
      `</div>`;
    return;
  }

  if (status === "image" && state.browserPreviewBlobUrl) {
    let img = frame.querySelector("img.browser-mini-img");
    if (!img) {
      frame.innerHTML = "";
      img = document.createElement("img");
      img.className = "browser-mini-img";
      img.alt = "Aperçu en direct du navigateur de ta VM Ruzu";
      frame.appendChild(img);
    }
    if (img.src !== state.browserPreviewBlobUrl) {
      img.src = state.browserPreviewBlobUrl;
    }
    return;
  }

  if (status === "empty") {
    frame.innerHTML = `<div class="browser-mini-empty"><span>Aucune page web active pour le moment.</span></div>`;
    return;
  }

  if (status === "error") {
    frame.innerHTML = `<div class="browser-mini-empty"><span>Aperçu du navigateur temporairement indisponible.</span></div>`;
    return;
  }

  frame.innerHTML = `<div class="browser-mini-empty"><span>Capture en direct du navigateur VM…</span></div>`;
}

async function fetchBrowserPreviewOnce() {
  if (state.browserPreviewInFlight) return;
  const streaming = state.streamingByThread.get(state.activeThreadId);
  if (state.currentView !== "chat" || !hasActiveBrowserTool(streaming)) {
    stopBrowserPreviewPolling();
    return;
  }

  if (isVaultRedactionActive()) {
    revokeBrowserPreviewUrl();
    state.browserPreviewStatus = "redacted";
    renderBrowserPreviewDom();
    return;
  }

  state.browserPreviewInFlight = true;
  try {
    const res = await fetch("/api/browser/screenshot", {
      method: "GET",
      headers: authHeaders(),
      cache: "no-store",
    });

    if (res.status === 401) {
      stopBrowserPreviewPolling();
      handleUnauthorized("Session expirée.");
      return;
    }

    // Re-check stream is still active before updating DOM or creating ObjectURL
    const currentStream = state.streamingByThread.get(state.activeThreadId);
    if (state.currentView !== "chat" || !hasActiveBrowserTool(currentStream)) {
      stopBrowserPreviewPolling();
      return;
    }

    if (res.status === 423) {
      revokeBrowserPreviewUrl();
      state.browserPreviewStatus = "redacted";
      renderBrowserPreviewDom();
      return;
    }

    if (res.status === 204) {
      revokeBrowserPreviewUrl();
      state.browserPreviewStatus = "empty";
      renderBrowserPreviewDom();
      return;
    }

    if (!res.ok) {
      state.browserPreviewStatus = "error";
      renderBrowserPreviewDom();
      return;
    }

    const blob = await res.blob();
    // Final guard against race with chat:done
    if (state.currentView !== "chat" || !hasActiveBrowserTool(state.streamingByThread.get(state.activeThreadId))) {
      stopBrowserPreviewPolling();
      return;
    }

    const nextUrl = URL.createObjectURL(blob);
    const prevUrl = state.browserPreviewBlobUrl;
    state.browserPreviewBlobUrl = nextUrl;
    state.browserPreviewStatus = "image";
    renderBrowserPreviewDom();
    if (prevUrl) {
      try {
        URL.revokeObjectURL(prevUrl);
      } catch {}
    }
  } catch {
    if (state.browserPreviewStatus !== "image") {
      state.browserPreviewStatus = "error";
      renderBrowserPreviewDom();
    }
  } finally {
    state.browserPreviewInFlight = false;
  }
}

function ensureBrowserPreviewPolling() {
  const streaming = state.streamingByThread.get(state.activeThreadId);
  const active = state.currentView === "chat" && hasActiveBrowserTool(streaming);
  if (!active) {
    stopBrowserPreviewPolling();
    return;
  }
  if (!state.browserPreviewPollTimer) {
    state.browserPreviewStatus = state.browserPreviewBlobUrl ? "image" : "loading";
    renderBrowserPreviewDom();
    void fetchBrowserPreviewOnce();
    state.browserPreviewPollTimer = setInterval(() => {
      void fetchBrowserPreviewOnce();
    }, 2500);
  } else {
    renderBrowserPreviewDom();
  }
}

// --- Active Sentinel 30-min Sessions Banner ---

function getSessionRemainingSeconds(session) {
  if (session?.expiresAt) {
    return Math.max(0, Math.ceil((Number(session.expiresAt) - Date.now()) / 1000));
  }
  return Math.max(0, Math.floor(Number(session?.remainingSeconds || 0)));
}

function renderSentinelSessionsBanner() {
  const banner = $("sentinel-sessions-banner");
  if (!banner) return;

  const active = (state.sentinelSessions || []).filter((s) => getSessionRemainingSeconds(s) > 0);
  state.sentinelSessions = active;

  if (active.length === 0) {
    banner.classList.add("hidden");
    banner.innerHTML = "";
    if (state.sentinelSessionsTimer) {
      clearInterval(state.sentinelSessionsTimer);
      state.sentinelSessionsTimer = null;
    }
    return;
  }

  banner.classList.remove("hidden");
  banner.innerHTML =
    `<div class="sentinel-sessions-inner">` +
      `<span class="sentinel-sessions-label"><span aria-hidden="true">🛡️</span><span>Autorisation Sentinel active (30 min)</span></span>` +
      `<div class="sentinel-sessions-pills">${active
        .map((s) => {
          const cid = s.connectorId || s.connector_id || "";
          const name = s.displayName || s.display_name || cid;
          const rem = getSessionRemainingSeconds(s);
          return (
            `<span class="sentinel-session-pill">` +
              `<strong>${escapeHtml(name)}</strong>` +
              `<span class="sentinel-session-timer" data-sentinel-timer="${escapeHtml(cid)}">${escapeHtml(formatCountdownSeconds(rem))}</span>` +
              `<button type="button" class="sentinel-revoke-btn" data-revoke-sentinel-session="${escapeHtml(cid)}">Révoquer</button>` +
            `</span>`
          );
        })
        .join("")}</div>` +
    `</div>`;

  if (!state.sentinelSessionsTimer) {
    state.sentinelSessionsTimer = setInterval(() => {
      let anyExpired = false;
      for (const s of state.sentinelSessions) {
        const cid = s.connectorId || s.connector_id || "";
        const rem = getSessionRemainingSeconds(s);
        if (rem <= 0) {
          anyExpired = true;
        } else {
          const el = document.querySelector(
            `#sentinel-sessions-banner [data-sentinel-timer="${CSS.escape(cid)}"]`
          );
          if (el) el.textContent = formatCountdownSeconds(rem);
        }
      }
      if (anyExpired) {
        renderSentinelSessionsBanner();
      }
    }, 1000);
  }
}

async function revokeSentinelSession(connectorId, btn) {
  if (!connectorId) return;
  if (btn) btn.disabled = true;
  try {
    const data = await apiFetch(`/api/sentinel/sessions/${encodeURIComponent(connectorId)}`, {
      method: "DELETE",
    });
    state.sentinelSessions = Array.isArray(data?.sessions)
      ? data.sessions
      : state.sentinelSessions.filter((s) => (s.connectorId || s.connector_id) !== connectorId);
    renderSentinelSessionsBanner();
    showToast("Session Sentinel révoquée.", "positive");
  } catch (err) {
    showToast(`Révocation impossible : ${err.message}`, "err");
    if (btn) btn.disabled = false;
  }
}

function renderStreamingHtml(streaming) {
  const statusLabel = getLiveStatusLabel(streaming.tools);
  const timelineHtml = renderToolsTimelineHtml(streaming.tools, {
    live: true,
    open: state.streamingTimelineOpen,
  });
  const showBrowserPreview = hasActiveBrowserTool(streaming);
  const thoughtHtml = streaming.thought?.trim()
    ? `<details class="thought-box" data-streaming-thought="1" ${state.streamingThoughtOpen ? "open" : ""}><summary>Réflexion en cours</summary><pre>${escapeHtml(streaming.thought.trim())}</pre></details>`
    : "";
  const textHtml = streaming.text
    ? `<div class="md-prose">${renderSafeMarkdown(streaming.text)}</div>`
    : "";

  return (
    `<div id="streaming-card" class="streaming-card">` +
      `<div class="thinking-header">` +
        bareHouseMascotSvg(46, showBrowserPreview ? "browsing" : "thinking") +
        `<span id="streaming-header-label" class="thinking-label">${escapeHtml(statusLabel)}</span>` +
      `</div>` +
      `<div id="streaming-timeline-slot">${timelineHtml}</div>` +
      `<div id="streaming-browser-preview-wrap" class="browser-mini-preview ${showBrowserPreview ? "" : "hidden"}">` +
        `<div class="browser-mini-head">` +
          `<span class="browser-mini-title"><span class="status-dot ok"></span><span>Navigateur VM en direct</span></span>` +
          `<div class="row-xs">` +
            `<button type="button" class="btn btn-secondary btn-sm" data-refresh-browser-preview="1" title="Actualiser l'aperçu">↻</button>` +
            `<button type="button" class="btn btn-seal btn-sm" data-open-browser="1">Prendre la main</button>` +
          `</div>` +
        `</div>` +
        `<div id="streaming-browser-preview-frame" class="browser-mini-frame"></div>` +
      `</div>` +
      `<div id="streaming-thought-slot">${thoughtHtml}</div>` +
      `<div id="streaming-prose-slot">${textHtml}</div>` +
    `</div>`
  );
}

function updateStreamingCardDom(changed = "all") {
  const streaming = state.streamingByThread.get(state.activeThreadId);
  const existing = $("streaming-card");
  if (!streaming) {
    stopBrowserPreviewPolling();
    renderChat();
    return;
  }
  if (!existing) {
    renderChat(true);
    ensureBrowserPreviewPolling();
    return;
  }
  const scrollEl = $("chat-scroll");
  const nearBottom = scrollEl.scrollHeight - scrollEl.scrollTop - scrollEl.clientHeight < 150;

  if (changed === "all" || changed === "tool") {
    const labelEl = $("streaming-header-label");
    if (labelEl) labelEl.textContent = getLiveStatusLabel(streaming.tools);

    const timelineSlot = $("streaming-timeline-slot");
    if (timelineSlot) {
      timelineSlot.innerHTML = renderToolsTimelineHtml(streaming.tools, {
        live: true,
        open: state.streamingTimelineOpen,
      });
    }

    const previewWrap = $("streaming-browser-preview-wrap");
    const showBrowserPreview = hasActiveBrowserTool(streaming);
    if (previewWrap) {
      previewWrap.classList.toggle("hidden", !showBrowserPreview);
    }
    ensureBrowserPreviewPolling();
  }

  if (changed === "all" || changed === "thought") {
    const thoughtSlot = $("streaming-thought-slot");
    if (thoughtSlot) {
      thoughtSlot.innerHTML = streaming.thought?.trim()
        ? `<details class="thought-box" data-streaming-thought="1" ${state.streamingThoughtOpen ? "open" : ""}><summary>Réflexion en cours</summary><pre>${escapeHtml(streaming.thought.trim())}</pre></details>`
        : "";
    }
  }

  if (changed === "all" || changed === "delta") {
    const proseSlot = $("streaming-prose-slot");
    if (proseSlot) {
      proseSlot.innerHTML = streaming.text
        ? `<div class="md-prose">${renderSafeMarkdown(streaming.text)}</div>`
        : "";
    }
  }

  if (nearBottom) {
    scrollEl.scrollTop = scrollEl.scrollHeight;
  }
}

function syncComposerState() {
  const input = $("composer-input");
  const sendBtn = $("btn-send-msg");
  const hasContent = Boolean(input.value.trim() || state.pendingImages.length > 0);

  // Continuous messaging: composer stays always open and sendable while Ruzu is running
  sendBtn.disabled = !hasContent;
}

function autoResizeComposer() {
  const input = $("composer-input");
  input.style.height = "auto";
  input.style.height = `${Math.min(input.scrollHeight, 170)}px`;
  syncComposerState();
}

async function sendMessage(overrideText = null) {
  const input = $("composer-input");
  const text = (overrideText !== null ? overrideText : input.value).trim();
  const images = state.pendingImages.map(({ data, mimeType }) => ({ data, mimeType }));
  const threadId = state.activeThreadId;

  if (!text && images.length === 0) return;

  if (overrideText === null) {
    input.value = "";
    autoResizeComposer();
  }
  state.pendingImages = [];
  renderPendingImages();

  const clientMessageId = generateClientMessageId();
  const wasStreaming = state.streamingByThread.has(threadId);
  const optimisticMsg = {
    id: -Date.now() - Math.floor(Math.random() * 1000),
    thread_id: threadId,
    role: "user",
    text: text || "(Image envoyée)",
    images,
    client_message_id: clientMessageId,
    delivery_status: "sending",
    created_at: Date.now(),
  };
  upsertMessage(threadId, optimisticMsg);

  if (!wasStreaming) {
    state.streamingByThread.set(threadId, {
      runId: "pending",
      text: "",
      thought: "",
      tools: [],
    });
  }
  renderChat(true);
  syncComposerState();

  try {
    const res = await apiFetch("/api/messages", {
      method: "POST",
      body: { text, images, threadId, clientMessageId, async: true },
    });
    if (res?.steeringCapability) {
      state.steeringCapability = String(res.steeringCapability);
    }
    if (res?.userMessage) {
      const normalizedStatus =
        res.delivery && res.delivery !== "started" ? res.delivery : res.userMessage.delivery_status || "sent";
      upsertMessage(threadId, { ...res.userMessage, delivery_status: normalizedStatus });
    }
    if (res?.delivery === "cancelled") {
      state.streamingByThread.delete(threadId);
    } else if (res?.delivery === "started" && res.runId && !state.streamingByThread.has(threadId)) {
      state.streamingByThread.set(threadId, {
        runId: res.runId,
        text: "",
        thought: "",
        tools: [],
      });
    }
    if (threadId === state.activeThreadId) {
      renderChat(true);
      syncComposerState();
    }
  } catch (err) {
    if (!wasStreaming) {
      state.streamingByThread.delete(threadId);
    }
    updateMessageDelivery(threadId, optimisticMsg.id, clientMessageId, "cancelled");
    if (threadId === state.activeThreadId) {
      renderChat();
      syncComposerState();
    }
    showToast(`Envoi échoué : ${err.message}`, "err");
  }
}

async function prioritizeQueuedMessage(queueId) {
  if (!queueId) return;
  try {
    await apiFetch(`/api/messages/queue/${encodeURIComponent(queueId)}/prioritize`, { method: "POST" });
    showToast("Message priorisé — interruption de l'étape en cours…");
  } catch (err) {
    showToast(err.message, "err");
  }
}

async function cancelQueuedMessage(queueId) {
  if (!queueId) return;
  try {
    await apiFetch(`/api/messages/queue/${encodeURIComponent(queueId)}`, { method: "DELETE" });
    showToast("Message retiré de la file.");
  } catch (err) {
    showToast(err.message, "err");
  }
}

function addImageFiles(fileList) {
  const files = Array.from(fileList || []).filter((f) => f.type.startsWith("image/"));
  if (files.length === 0) return;

  for (const file of files.slice(0, 4 - state.pendingImages.length)) {
    const reader = new FileReader();
    reader.onload = () => {
      const dataUrl = String(reader.result || "");
      const comma = dataUrl.indexOf(",");
      if (comma < 0) return;
      const base64 = dataUrl.slice(comma + 1);
      state.pendingImages.push({
        data: base64,
        mimeType: file.type || "image/png",
        previewUrl: dataUrl,
      });
      renderPendingImages();
      syncComposerState();
    };
    reader.readAsDataURL(file);
  }
}

function renderPendingImages() {
  const wrap = $("composer-images");
  if (!wrap) return;
  if (state.pendingImages.length === 0) {
    wrap.classList.add("hidden");
    wrap.innerHTML = "";
    return;
  }
  wrap.classList.remove("hidden");
  wrap.innerHTML = state.pendingImages
    .map(
      (img, idx) =>
        `<div class="composer-img-chip">` +
          `<img src="${escapeHtml(img.previewUrl)}" alt="Image jointe" />` +
          `<button type="button" class="composer-img-remove" data-remove-img="${idx}" aria-label="Retirer">✕</button>` +
        `</div>`
    )
    .join("");
}

// --- Voice Dictation (Web Speech API) ---

function toggleDictation() {
  if (state.isDictating) {
    stopDictation();
    return;
  }
  const SpeechRec = window.SpeechRecognition || window.webkitSpeechRecognition;
  if (!SpeechRec) {
    showToast("La dictée vocale n'est pas prise en charge par ce navigateur.", "err");
    return;
  }
  const rec = new SpeechRec();
  rec.lang = "fr-FR";
  rec.interimResults = true;
  rec.continuous = true;

  const input = $("composer-input");
  const baseText = input.value ? `${input.value.trimEnd()} ` : "";
  let finalTranscript = "";

  rec.onstart = () => {
    state.isDictating = true;
    $("btn-voice-dictate").classList.add("listening");
    $("voice-status-bar").classList.remove("hidden");
    $("voice-status-text").textContent = "Écoute en cours (fr-FR)… Parle librement.";
  };

  rec.onresult = (event) => {
    let interim = "";
    for (let i = event.resultIndex; i < event.results.length; i++) {
      const chunk = event.results[i][0]?.transcript || "";
      if (event.results[i].isFinal) finalTranscript += `${chunk} `;
      else interim += chunk;
    }
    input.value = (baseText + finalTranscript + interim).trimStart();
    autoResizeComposer();
  };

  rec.onerror = (event) => {
    if (event.error !== "aborted") {
      showToast(`Dictée vocale : ${event.error}`, "err");
    }
    stopDictation();
  };

  rec.onend = () => {
    stopDictation();
  };

  state.recognition = rec;
  try {
    rec.start();
  } catch (err) {
    showToast(`Impossible de démarrer le micro : ${err.message}`, "err");
    stopDictation();
  }
}

function stopDictation() {
  state.isDictating = false;
  if (state.recognition) {
    try {
      state.recognition.onend = null;
      state.recognition.stop();
    } catch {}
    state.recognition = null;
  }
  $("btn-voice-dictate")?.classList.remove("listening");
  $("voice-status-bar")?.classList.add("hidden");
}

// --- Hands-Free Read-Aloud TTS (speechSynthesis fr-FR) ---

function stopSpeech() {
  if ("speechSynthesis" in window) {
    window.speechSynthesis.cancel();
  }
  state.speakingMsgId = null;
  document.querySelectorAll("[data-speak-msg]").forEach((btn) => {
    btn.classList.remove("active");
    btn.innerHTML = "<span>🔊 Écouter</span>";
  });
}

function speakMessage(msgId, rawText) {
  if (!("speechSynthesis" in window)) {
    showToast("La synthèse vocale n'est pas disponible sur ce navigateur.", "err");
    return;
  }
  const idStr = String(msgId);
  if (state.speakingMsgId === idStr) {
    stopSpeech();
    return;
  }
  stopSpeech();

  const clean = stripMarkdownForSpeech(rawText);
  if (!clean) return;

  const utter = new SpeechSynthesisUtterance(clean);
  utter.lang = "fr-FR";
  utter.rate = 1.04;
  const voices = window.speechSynthesis.getVoices();
  const frVoice = voices.find((v) => /^fr(-|_|$)/i.test(v.lang));
  if (frVoice) utter.voice = frVoice;

  state.speakingMsgId = idStr;
  const btn = document.querySelector(`[data-speak-msg="${CSS.escape(idStr)}"]`);
  if (btn) {
    btn.classList.add("active");
    btn.innerHTML = "<span>■ Arrêter</span>";
  }

  utter.onend = () => stopSpeech();
  utter.onerror = () => stopSpeech();
  window.speechSynthesis.speak(utter);
}

function setAutoTts(enabled) {
  state.autoTts = Boolean(enabled);
  localStorage.setItem(AUTOTTS_KEY, state.autoTts ? "1" : "0");
  const btn = $("btn-topbar-tts");
  if (btn) btn.setAttribute("aria-pressed", state.autoTts ? "true" : "false");
  const chk = $("pref-auto-tts");
  if (chk) chk.checked = state.autoTts;
  if (!state.autoTts) stopSpeech();
}

// ============================================================================
// Sentinel 1-Tap Approval Modal (Choice, 30-min Scope, Draft, 2FA OTP & Push)
// ============================================================================

function enqueueApproval(approval) {
  if (!approval?.id) return;
  if (!state.pendingApprovals.some((a) => a.id === approval.id)) {
    state.pendingApprovals.push(approval);
  }
  if (!state.activeApproval) {
    showApprovalModal(state.pendingApprovals[0]);
  }
  updatePendingApprovalBadge();
}

function removeApproval(approvalId) {
  state.pendingApprovals = state.pendingApprovals.filter((a) => a.id !== approvalId);
  if (state.activeApproval?.id === approvalId) {
    clearApprovalTimers();
    state.activeApproval = null;
    $("sentinel-modal").classList.add("hidden");
    if (state.pendingApprovals.length > 0) {
      showApprovalModal(state.pendingApprovals[0]);
    }
  }
  updatePendingApprovalBadge();
}

function updatePendingApprovalBadge() {
  const btn = $("btn-pending-approval");
  if (!btn) return;
  const count = state.pendingApprovals.length;
  btn.classList.toggle("hidden", count === 0);
}

function clearApprovalTimers() {
  if (state.approvalTimerInterval) {
    clearInterval(state.approvalTimerInterval);
    state.approvalTimerInterval = null;
  }
  if (state.approvalPushPollInterval) {
    clearInterval(state.approvalPushPollInterval);
    state.approvalPushPollInterval = null;
  }
}

function showApprovalModal(approval) {
  clearApprovalTimers();
  state.activeApproval = approval;

  const eyebrow = $("sentinel-eyebrow");
  const title = $("sentinel-title");
  const reason = $("sentinel-reason");
  const previewEl = $("sentinel-preview");
  const bodyEl = $("sentinel-body");
  const actionsEl = $("sentinel-actions");
  const errEl = $("sentinel-error");

  errEl.classList.add("hidden");
  errEl.textContent = "";
  bodyEl.innerHTML = "";
  actionsEl.innerHTML = "";

  const isSentinel = approval.domain === "sentinel";
  eyebrow.textContent =
    approval.kind === "otp"
      ? `Double authentification · ${approval.domain}`
      : approval.kind === "push"
      ? `Validation Push · ${approval.domain}`
      : isSentinel
      ? "Validation Sentinel"
      : approval.domain && approval.domain !== "choice"
      ? `Coffre sécurisé · ${approval.domain}`
      : "Choix requis";

  title.textContent =
    approval.title ||
    (approval.kind === "otp"
      ? "Code de vérification (2FA)"
      : approval.kind === "push"
      ? "Validation sur ton téléphone"
      : `Connexion à ${approval.domain || "ce service"}`);

  reason.textContent = approval.reason || approval.promptHint || "Confirme cette action pour que Ruzu puisse continuer.";

  // Structured Preview Fields (Sentinel email / calendar / remote MCP)
  if (Array.isArray(approval.previewFields) && approval.previewFields.length > 0) {
    previewEl.classList.remove("hidden");
    previewEl.innerHTML = approval.previewFields
      .map(
        (f) =>
          `<div class="preview-row">` +
            `<span class="preview-row-label">${escapeHtml(f.label)}</span>` +
            `<span class="preview-row-value">${escapeHtml(f.value)}</span>` +
          `</div>`
      )
      .join("");
  } else {
    previewEl.classList.add("hidden");
    previewEl.innerHTML = "";
  }

  // Countdown timer
  const updateTimer = () => {
    const remainingSec = Math.max(0, Math.ceil(((approval.expiresAt || Date.now() + 300_000) - Date.now()) / 1000));
    const m = Math.floor(remainingSec / 60);
    const s = remainingSec % 60;
    $("sentinel-timer").textContent = `${m}:${String(s).padStart(2, "0")}`;
    if (remainingSec <= 0) {
      removeApproval(approval.id);
    }
  };
  updateTimer();
  state.approvalTimerInterval = setInterval(updateTimer, 1000);

  // Kind-specific UI
  if (approval.kind === "choice") {
    const choices = Array.isArray(approval.choices) ? approval.choices : [];
    const primaryChoices = choices.filter((c) => !c.secondary);
    const secondaryChoices = choices.filter((c) => c.secondary);

    const renderChoiceBtn = (c, idx) => {
      const cls =
        c.id === "approve_session"
          ? "choice-btn session"
          : c.id === "approve" || idx === 0
          ? "choice-btn primary"
          : "choice-btn";
      return (
        `<button type="button" class="${cls}" data-approval-choice="${escapeHtml(c.id)}">` +
          `<strong>${escapeHtml(c.label)}</strong>` +
          (c.description ? `<span>${escapeHtml(c.description)}</span>` : "") +
        `</button>`
      );
    };

    let html = primaryChoices.map((c, idx) => renderChoiceBtn(c, idx)).join("");
    if (secondaryChoices.length > 0) {
      html +=
        `<details class="details-subtle" style="margin-top:4px">` +
          `<summary>${escapeHtml(approval.secondaryLabel || "Autres options")}</summary>` +
          `<div class="stack-sm" style="margin-top:8px">${secondaryChoices.map((c) => renderChoiceBtn(c, 99)).join("")}</div>` +
        `</details>`;
    }
    if (approval.allowCancel !== false) {
      html += `<button type="button" class="btn btn-secondary btn-block" data-approval-reject="1">Annuler</button>`;
    }
    actionsEl.innerHTML = html;
  } else if (approval.kind === "otp") {
    const maxDigits = approval.digits || 8;
    bodyEl.innerHTML =
      `<form id="sentinel-otp-form" class="stack-md">` +
        `<div class="field">` +
          `<label for="sentinel-otp-input">Code de vérification (chiffré de bout en bout)</label>` +
          `<input id="sentinel-otp-input" class="otp-input" type="text" inputmode="numeric" autocomplete="one-time-code" maxlength="${escapeHtml(String(Math.max(maxDigits, 12)))}" placeholder="••••••" required />` +
        `</div>` +
        `<button type="submit" class="btn btn-seal btn-block">Envoyer le code (E2EE)</button>` +
      `</form>`;
    actionsEl.innerHTML = `<button type="button" class="btn btn-secondary btn-block" data-approval-reject="1">Annuler</button>`;
    setTimeout(() => $("sentinel-otp-input")?.focus(), 50);
  } else if (approval.kind === "push") {
    bodyEl.innerHTML = approval.matchCode
      ? `<div class="match-code-box"><div class="muted small" style="margin-bottom:4px">Nombre à sélectionner</div><div class="match-code-num">${escapeHtml(approval.matchCode)}</div></div>`
      : "";
    actionsEl.innerHTML =
      `<button type="button" class="btn btn-seal btn-block" data-approval-confirm-push="1">J'ai validé sur mon téléphone</button>` +
      `<button type="button" class="btn btn-secondary btn-block" data-approval-reject="1">Annuler</button>`;

    state.approvalPushPollInterval = setInterval(async () => {
      if (!state.activeApproval || state.activeApproval.id !== approval.id) return;
      try {
        const st = await apiFetch(`/api/vault/approvals/${encodeURIComponent(approval.id)}/status`);
        if (st?.nextStep === "done") {
          removeApproval(approval.id);
          showToast("Validation confirmée.", "positive");
        } else if (st?.ok === false && st?.nextStep === "error") {
          removeApproval(approval.id);
          void fetchPendingApprovals();
        } else if (st?.promptHint && $("sentinel-reason")) {
          $("sentinel-reason").textContent = st.promptHint;
        }
      } catch {}
    }, 2500);
  } else {
    // credentials / login / signup
    const gpmBtn = approval.gpmEnabled
      ? `<button type="button" class="btn btn-positive btn-block" data-approval-gpm="1">Remplir via Google Password Manager</button>`
      : "";
    bodyEl.innerHTML =
      `<form id="sentinel-creds-form" class="stack-md">` +
        gpmBtn +
        `<div class="field">` +
          `<label for="sentinel-cred-user">Email / Identifiant</label>` +
          `<input id="sentinel-cred-user" type="text" value="${escapeHtml(approval.suggestedEmail || "")}" autocomplete="username" required />` +
        `</div>` +
        `<div class="field">` +
          `<label for="sentinel-cred-pass">Mot de passe (chiffré E2EE, jamais visible par l'IA)</label>` +
          `<input id="sentinel-cred-pass" type="password" autocomplete="current-password" required />` +
        `</div>` +
        `<button type="submit" class="btn btn-seal btn-block">Injecter à l'aveugle (E2EE)</button>` +
      `</form>`;
    actionsEl.innerHTML = `<button type="button" class="btn btn-secondary btn-block" data-approval-reject="1">Annuler</button>`;
  }

  $("sentinel-modal").classList.remove("hidden");
}

function showSentinelError(msg) {
  const errEl = $("sentinel-error");
  errEl.textContent = msg;
  errEl.classList.remove("hidden");
}

async function submitApprovalChoice(choiceId) {
  const ap = state.activeApproval;
  if (!ap) return;
  try {
    await apiFetch(`/api/vault/approvals/${encodeURIComponent(ap.id)}/choose`, {
      method: "POST",
      body: { choiceId },
    });
    removeApproval(ap.id);
    showToast("Décision transmise à Sentinel.", "positive");
  } catch (err) {
    showSentinelError(err.message);
  }
}

async function submitApprovalReject() {
  const ap = state.activeApproval;
  if (!ap) return;
  try {
    await apiFetch(`/api/vault/approvals/${encodeURIComponent(ap.id)}/reject`, {
      method: "POST",
      body: { reason: "Annulé depuis le compagnon Web" },
    });
  } catch {}
  removeApproval(ap.id);
}

async function submitApprovalPushConfirm() {
  const ap = state.activeApproval;
  if (!ap) return;
  try {
    await apiFetch(`/api/vault/approvals/${encodeURIComponent(ap.id)}/confirm-push`, {
      method: "POST",
    });
    removeApproval(ap.id);
    showToast("Validation confirmée.", "positive");
  } catch (err) {
    showSentinelError(err.message);
  }
}

async function submitApprovalGpm() {
  const ap = state.activeApproval;
  if (!ap) return;
  try {
    await apiFetch(`/api/vault/approvals/${encodeURIComponent(ap.id)}/approve-gpm`, {
      method: "POST",
      body: {},
    });
    removeApproval(ap.id);
    showToast("Rempli via Google Password Manager.", "positive");
  } catch (err) {
    showSentinelError(err.message);
  }
}

async function submitApprovalOtp(code) {
  const ap = state.activeApproval;
  if (!ap) return;
  try {
    const envelope = await sealVaultPayloadWeb(ap, {
      mode: "otp",
      username: "",
      password: "",
      otpCode: code.trim(),
    });
    await apiFetch(`/api/vault/approvals/${encodeURIComponent(ap.id)}/fulfill`, {
      method: "POST",
      body: envelope,
    });
    removeApproval(ap.id);
    showToast("Code 2FA injecté à l'aveugle.", "positive");
  } catch (err) {
    showSentinelError(err.message);
  }
}

async function submitApprovalCredentials(username, password) {
  const ap = state.activeApproval;
  if (!ap) return;
  try {
    const envelope = await sealVaultPayloadWeb(ap, {
      mode: "credentials",
      username,
      password,
    });
    const res = await apiFetch(`/api/vault/approvals/${encodeURIComponent(ap.id)}/fulfill`, {
      method: "POST",
      body: envelope,
    });
    removeApproval(ap.id);
    if (res?.nextApproval) {
      enqueueApproval(res.nextApproval);
    } else {
      showToast("Identifiants injectés à l'aveugle.", "positive");
    }
  } catch (err) {
    showSentinelError(err.message);
  }
}

// ============================================================================
// Connectors & Remote MCP View
// ============================================================================

function renderAutonomySelector(connectorId, current, disabled = false) {
  const opts = [
    { id: "readonly", label: "Lecture seule" },
    { id: "ask_before_write", label: "Valider" },
    { id: "autonomous", label: "Autonome" },
  ];
  return (
    `<div class="autonomy-group">` +
      `<span class="autonomy-label">Sentinel · Autonomie</span>` +
      `<div class="autonomy-seg">${opts
        .map(
          (o) =>
            `<button type="button" class="${current === o.id ? "active" : ""}" data-conn-autonomy="${escapeHtml(connectorId)}" data-autonomy="${o.id}" ${disabled ? "disabled" : ""}>${o.label}</button>`
        )
        .join("")}</div>` +
    `</div>`
  );
}

function renderConnectors() {
  const nativeGrid = $("native-connectors-grid");
  const remoteList = $("remote-mcp-list");
  const mcpPresetsRow = $("mcp-presets-row");
  if (!nativeGrid || !remoteList) return;

  const natives = state.connectors.filter((c) => c.kind !== "remote_mcp");
  const remotes = state.connectors.filter((c) => c.kind === "remote_mcp");
  const mcpCountEl = $("mcp-advanced-count");
  if (mcpCountEl) {
    mcpCountEl.textContent = remotes.length > 0 ? `(${remotes.length})` : "";
  }

  nativeGrid.innerHTML = natives
    .map((c) => {
      const statusPill = c.connected
        ? c.enabled
          ? `<span class="pill-badge positive">Actif</span>`
          : `<span class="pill-badge">En pause</span>`
        : `<span class="pill-badge">Non connecté</span>`;
      const caps = (c.capabilities || []).map((cap) => `<span class="cap-tag">${escapeHtml(cap)}</span>`).join("");

      let actionButtons = "";
      if (c.id === "google_workspace") {
        actionButtons = c.connected
          ? `<button type="button" class="btn btn-secondary btn-sm" data-open-google-cfg="1">Reconnecter</button>` +
            `<button type="button" class="btn btn-danger btn-sm" data-disconnect-conn="google_workspace">Déconnecter</button>`
          : `<button type="button" class="btn btn-primary btn-sm" data-open-google-cfg="1">Connecter Google Workspace</button>`;
      } else if (c.id === "email_imap") {
        actionButtons = c.connected
          ? `<button type="button" class="btn btn-secondary btn-sm" data-open-email-cfg="1">Modifier</button>` +
            `<button type="button" class="btn btn-danger btn-sm" data-disconnect-conn="email_imap">Déconnecter</button>`
          : `<button type="button" class="btn btn-primary btn-sm" data-open-email-cfg="1">Configurer IMAP / SMTP</button>`;
      }

      const toggleDisabled = !c.connected && c.id !== "web_fetch";
      return (
        `<article class="connector-card">` +
          `<div class="card-head">` +
            `<div><h3>${escapeHtml(c.displayName)}</h3><div class="row-xs" style="margin-top:4px">${statusPill}<span class="muted small">${escapeHtml(c.accountLabel || `${c.toolsCount || 0} outils`)}</span></div></div>` +
            `<label class="switch" title="Activer / désactiver">` +
              `<input type="checkbox" data-toggle-conn="${escapeHtml(c.id)}" ${c.enabled ? "checked" : ""} ${toggleDisabled ? "disabled" : ""} />` +
              `<span class="slider"></span>` +
            `</label>` +
          `</div>` +
          `<p class="connector-desc">${escapeHtml(c.description || "")}</p>` +
          `<div class="cap-list">${caps}</div>` +
          (c.id !== "web_fetch" ? renderAutonomySelector(c.id, c.autonomy, !c.connected) : "") +
          (actionButtons ? `<div class="row-sm" style="margin-top:auto">${actionButtons}</div>` : "") +
        `</article>`
      );
    })
    .join("");

  if (remotes.length === 0) {
    remoteList.innerHTML = `<div class="empty-box" style="grid-column:1/-1">Aucun serveur MCP distant connecté. Choisis un preset ci-dessous (Notion, GitHub, Linear, Slack, Zapier ou URL personnalisée).</div>`;
  } else {
    remoteList.innerHTML = remotes
      .map((c) => {
        const caps = (c.capabilities || [])
          .slice(0, 8)
          .map((cap) => `<span class="cap-tag">${escapeHtml(cap)}</span>`)
          .join("");
        const more = (c.capabilities || []).length > 8 ? `<span class="cap-tag">+${c.capabilities.length - 8}</span>` : "";
        return (
          `<article class="connector-card">` +
            `<div class="card-head">` +
              `<div style="min-width:0">` +
                `<h3>${escapeHtml(c.displayName)}</h3>` +
                `<div class="row-xs" style="margin-top:4px">` +
                  `<span class="pill-badge ${c.enabled ? "positive" : ""}">${c.enabled ? "Actif" : "En pause"}</span>` +
                  `<span class="muted small">${c.toolsCount || (c.capabilities || []).length} outils</span>` +
                `</div>` +
              `</div>` +
              `<label class="switch">` +
                `<input type="checkbox" data-toggle-conn="${escapeHtml(c.id)}" ${c.enabled ? "checked" : ""} />` +
                `<span class="slider"></span>` +
              `</label>` +
            `</div>` +
            `<p class="connector-desc" style="word-break:break-all">${escapeHtml(c.remoteUrl || c.accountLabel || "")}</p>` +
            `<div class="cap-list">${caps}${more}</div>` +
            renderAutonomySelector(c.id, c.autonomy, false) +
            `<div class="row-sm" style="margin-top:auto">` +
              `<button type="button" class="btn btn-secondary btn-sm" data-refresh-mcp="${escapeHtml(c.id)}">Actualiser les outils</button>` +
              `<button type="button" class="btn btn-danger btn-sm" data-disconnect-conn="${escapeHtml(c.id)}">Déconnecter</button>` +
            `</div>` +
          `</article>`
        );
      })
      .join("");
  }

  // Render Remote MCP Catalog Presets
  if (mcpPresetsRow) {
    mcpPresetsRow.innerHTML = state.remoteMcpPresets
      .map(
        (p) =>
          `<button type="button" class="chip" data-mcp-preset="${escapeHtml(p.id)}">${escapeHtml(p.name)}</button>`
      )
      .join("");
  }

  // Render Email Presets
  const emailChips = $("email-preset-chips");
  if (emailChips && state.emailPresets.length > 0) {
    emailChips.innerHTML = state.emailPresets
      .map((p) => `<button type="button" class="chip" data-email-preset="${escapeHtml(p.id)}">${escapeHtml(p.label)}</button>`)
      .join("");
  }
}

// ============================================================================
// Omnichannel External Channels (Telegram Zero-Trust & Webhook / WhatsApp / Slack)
// ============================================================================

function extractChannelMeta(ch) {
  const cfg = ch?.config && typeof ch.config === "object" ? ch.config : {};
  const rawPairedCount = Number(
    ch.pairedChatCount ??
      ch.pairedChatsCount ??
      (Array.isArray(ch.pairedChats) ? ch.pairedChats.length : undefined) ??
      (Array.isArray(ch.pairedChatIds) ? ch.pairedChatIds.length : undefined) ??
      (Array.isArray(cfg.pairedChatIds) ? cfg.pairedChatIds.length : undefined) ??
      (Array.isArray(cfg.allowedChatIds) ? cfg.allowedChatIds.length : undefined) ??
      0
  );
  const pairedChatsCount = Number.isFinite(rawPairedCount) && rawPairedCount > 0 ? Math.floor(rawPairedCount) : 0;
  const botUsername = String(ch.botUsername ?? cfg.botUsername ?? "").replace(/^@/, "");
  const hasServerPairingField = Object.prototype.hasOwnProperty.call(ch, "pairingCode");
  const serverPairingCode = ch.pairingCode ?? cfg.pairingCode ?? null;
  const serverPairingExpiresAt = ch.pairingExpiresAt ?? cfg.pairingExpiresAt ?? null;
  const localPairing =
    !hasServerPairingField &&
    state.telegramPairing &&
    (!state.telegramPairing.channelId || state.telegramPairing.channelId === ch.id)
      ? state.telegramPairing
      : null;

  let pairingCode = hasServerPairingField ? serverPairingCode : serverPairingCode || localPairing?.code || null;
  let pairingExpiresAt = hasServerPairingField
    ? serverPairingExpiresAt
    : serverPairingExpiresAt || localPairing?.expiresAt || null;
  if (pairingExpiresAt && Number(pairingExpiresAt) < Date.now()) {
    pairingCode = null;
    pairingExpiresAt = null;
  }

  const webhookUrl = String(ch.webhookUrl ?? cfg.webhookUrl ?? "");
  const inboundPath = String(
    ch.inboundPath ??
      cfg.inboundPath ??
      (ch.kind === "webhook" && ch.id ? `/api/channels/webhook/${ch.id}/inbound` : "")
  );

  return {
    pairedChatsCount,
    botUsername,
    pairingCode,
    pairingExpiresAt,
    webhookUrl,
    inboundPath,
  };
}

function renderWebhookSecretBanner() {
  const banner = $("webhook-secret-banner");
  if (!banner) return;
  const reveal = state.webhookSecretReveal;
  if (!reveal) {
    banner.classList.add("hidden");
    return;
  }
  const fullInbound = reveal.inboundPath.startsWith("http")
    ? reveal.inboundPath
    : `${location.origin}${reveal.inboundPath.startsWith("/") ? "" : "/"}${reveal.inboundPath}`;
  $("wh-reveal-inbound").textContent = fullInbound;
  $("wh-reveal-secret").textContent = reveal.signingSecret || "";
  banner.classList.remove("hidden");
}

function renderExternalChannels() {
  const list = $("external-channels-list");
  if (!list) return;
  renderWebhookSecretBanner();

  if (state.channels.length === 0) {
    list.innerHTML = `<div class="empty-box" style="grid-column:1/-1">Aucun canal externe configuré. Connecte un bot Telegram ou un pont Webhook / WhatsApp ci-dessous.</div>`;
    return;
  }

  list.innerHTML = state.channels
    .map((ch) => {
      const kind = String(ch.kind || "webhook").toLowerCase();
      const isTelegram = kind === "telegram";
      const meta = extractChannelMeta(ch);
      const statusBadge = ch.enabled
        ? `<span class="pill-badge positive">Actif</span>`
        : `<span class="pill-badge">En pause</span>`;
      const kindBadge = isTelegram
        ? `<span class="pill-badge accent">Telegram</span>`
        : `<span class="pill-badge">Webhook / Pont</span>`;

      const lastErr = ch.lastError ?? ch.last_error;
      const errorHtml = lastErr
        ? `<div class="alert-error">${escapeHtml(lastErr)}</div>`
        : "";

      let detailHtml = "";
      if (isTelegram) {
        const pairedBadge =
          meta.pairedChatsCount > 0
            ? `<span class="pill-badge positive">${meta.pairedChatsCount} chat${meta.pairedChatsCount > 1 ? "s" : ""} appairé${meta.pairedChatsCount > 1 ? "s" : ""}</span>`
            : `<span class="pill-badge accent">Aucun chat appairé</span>`;
        const botTag = meta.botUsername ? `<span class="cap-tag">@${escapeHtml(meta.botUsername)}</span>` : "";

        const pairingBoxHtml = meta.pairingCode
          ? `<div class="pairing-code-box">` +
              `<div class="pairing-code-head">` +
                `<span class="muted small">Code d'appairage Zero-Trust</span>` +
                (meta.pairingExpiresAt
                  ? `<span class="muted small">Expire à ${escapeHtml(formatTime(meta.pairingExpiresAt))}</span>`
                  : "") +
              `</div>` +
              `<div class="pairing-code-val">${escapeHtml(meta.pairingCode)}</div>` +
              `<p class="muted small" style="margin:0">Envoie <code>/pair ${escapeHtml(meta.pairingCode)}</code> à ton bot sur Telegram pour t'autoriser.</p>` +
              `<div class="row-sm">` +
                `<button type="button" class="btn btn-primary btn-sm" data-copy-text="${escapeHtml(`/pair ${meta.pairingCode}`)}">Copier /pair</button>` +
                `<button type="button" class="btn btn-secondary btn-sm" data-regen-tg-code="${escapeHtml(ch.id)}">Régénérer</button>` +
              `</div>` +
            `</div>`
          : `<div class="row-sm">` +
              `<button type="button" class="btn btn-secondary btn-sm" data-regen-tg-code="${escapeHtml(ch.id)}">Générer un code RUZU-XXXXXX</button>` +
            `</div>`;

        detailHtml = `<div class="row-sm">${pairedBadge}${botTag}</div>${pairingBoxHtml}`;
      } else {
        const fullInbound = meta.inboundPath
          ? `${location.origin}${meta.inboundPath.startsWith("/") ? "" : "/"}${meta.inboundPath}`
          : "";
        detailHtml =
          (meta.webhookUrl
            ? `<p class="connector-desc" style="word-break:break-all">Sortant : <code>${escapeHtml(meta.webhookUrl)}</code></p>`
            : "") +
          (fullInbound
            ? `<div class="secret-kv-row">` +
                `<span class="secret-kv-label">Endpoint entrant (HMAC-SHA256)</span>` +
                `<div class="secret-kv-val">` +
                  `<code>${escapeHtml(fullInbound)}</code>` +
                  `<button type="button" class="btn btn-secondary btn-sm" data-copy-text="${escapeHtml(fullInbound)}">Copier</button>` +
                `</div>` +
              `</div>`
            : "");
      }

      const fwChecked = Boolean(ch.forwardWatchers ?? ch.forward_watchers);
      const fsChecked = Boolean(ch.forwardSentinel ?? ch.forward_sentinel);
      const lastAct = ch.lastActivityAt ?? ch.last_activity_at;

      return (
        `<article class="channel-card ${ch.enabled ? "enabled" : ""}">` +
          `<div class="card-head">` +
            `<div style="min-width:0">` +
              `<h3>${escapeHtml(ch.displayName || ch.display_name || (isTelegram ? "Bot Telegram" : "Pont Webhook"))}</h3>` +
              `<div class="row-xs" style="margin-top:4px">${kindBadge}${statusBadge}</div>` +
            `</div>` +
            `<label class="switch" title="Activer / mettre en pause">` +
              `<input type="checkbox" data-channel-enabled="${escapeHtml(ch.id)}" ${ch.enabled ? "checked" : ""} />` +
              `<span class="slider"></span>` +
            `</label>` +
          `</div>` +
          errorHtml +
          detailHtml +
          `<div class="channel-toggles">` +
            `<label class="checkbox-label">` +
              `<input type="checkbox" data-channel-fw="${escapeHtml(ch.id)}" ${fwChecked ? "checked" : ""} />` +
              `<span>Transférer la veille proactive</span>` +
            `</label>` +
            `<label class="checkbox-label">` +
              `<input type="checkbox" data-channel-fs="${escapeHtml(ch.id)}" ${fsChecked ? "checked" : ""} />` +
              `<span>${isTelegram ? "Validations Sentinel sur Telegram" : "Transférer les validations Sentinel"}</span>` +
            `</label>` +
          `</div>` +
          `<div class="row-sm" style="margin-top:auto;justify-content:space-between">` +
            `<span class="muted small">${lastAct ? `Dernière activité : ${escapeHtml(formatDateTime(lastAct))}` : "En attente d'activité"}</span>` +
            `<button type="button" class="btn btn-danger btn-sm" data-delete-channel="${escapeHtml(ch.id)}">Supprimer</button>` +
          `</div>` +
        `</article>`
      );
    })
    .join("");
}

// ============================================================================
// Proactive Watchers & Routines View
// ============================================================================

function describeSchedule(r) {
  const kind = r.kind || "recurring";
  const runAt = r.run_at ?? r.runAt ?? null;
  if (kind === "once" && runAt) {
    return `Le ${formatDateTime(runAt)}`;
  }
  const c = String(r.cron || "").trim();
  const map = {
    "*/15 * * * *": "Toutes les 15 min",
    "0 * * * *": "Toutes les heures",
    "0 */4 * * *": "Toutes les 4 heures",
    "0 8 * * 1-5": "Lun–Ven à 8h00",
    "0 8 * * *": "Tous les jours à 8h00",
  };
  return map[c] || c || "Planifié";
}

function renderRoutinePresets() {
  const grid = $("routine-presets-grid");
  if (!grid) return;

  const presets = state.routinePresets.length > 0 ? state.routinePresets : DEFAULT_ROUTINE_PRESETS;
  grid.innerHTML = presets
    .map((p) => {
      const isWatcher = p.kind === "watcher" || p.notifyOnlyIfRelevant;
      const alreadyExists = state.routines.some(
        (r) => r.name.toLowerCase() === String(p.name || "").toLowerCase()
      );
      return (
        `<article class="preset-card">` +
          `<div class="row-sm">` +
            `<span class="pill-badge ${isWatcher ? "positive" : "accent"}">${isWatcher ? "Veille silencieuse" : "Récurrent"}</span>` +
            `<span class="muted small">${escapeHtml(describeSchedule(p))}</span>` +
          `</div>` +
          `<h4 style="margin:0;font-size:0.95rem">${escapeHtml(p.name)}</h4>` +
          `<p class="preset-desc">${escapeHtml(p.description || "")}</p>` +
          `<div style="margin-top:auto">` +
            `<button type="button" class="btn ${alreadyExists ? "btn-secondary" : "btn-primary"} btn-sm btn-block" data-activate-preset="${escapeHtml(p.id)}">` +
              `${p.id === "web_watcher" ? "Configurer l'URL →" : alreadyExists ? "Activer un autre" : "Activer en 1 tap"}` +
            `</button>` +
          `</div>` +
        `</article>`
      );
    })
    .join("");
}

function pad2(n) {
  return String(Math.max(0, Math.floor(Number(n) || 0))).padStart(2, "0");
}

function formatHm(hour, minute) {
  return `${pad2(hour)}:${pad2(minute)}`;
}

function parseHm(str, fallbackHour, fallbackMinute) {
  const m = String(str || "").match(/^(\d{1,2}):(\d{2})$/);
  if (!m) return { hour: fallbackHour, minute: fallbackMinute };
  const hour = Math.min(23, Math.max(0, Number(m[1])));
  const minute = Math.min(59, Math.max(0, Number(m[2])));
  return { hour, minute };
}

function renderQuietHoursCard() {
  const p = state.notificationPrefs || {
    enabled: false,
    startHour: 22,
    startMinute: 30,
    endHour: 7,
    endMinute: 30,
    timezone: "Europe/Paris",
    allowSentinelUrgent: true,
    digestPendingCount: 0,
  };

  const enabled = Boolean(p.enabled);
  const startStr = formatHm(p.startHour ?? 22, p.startMinute ?? 30);
  const endStr = formatHm(p.endHour ?? 7, p.endMinute ?? 30);
  const tz = p.timezone || "Europe/Paris";
  const allowSentinel = p.allowSentinelUrgent !== false;
  const pending = Math.max(0, Number(p.digestPendingCount || 0));

  const qhEnabled = $("qh-enabled");
  const qhStart = $("qh-start");
  const qhEnd = $("qh-end");
  const qhTz = $("qh-timezone");
  const qhAllow = $("qh-allow-sentinel");
  const qhStatus = $("qh-status-badge");
  const qhDigest = $("qh-digest-badge");

  if (qhEnabled) qhEnabled.checked = enabled;
  if (qhStart && document.activeElement !== qhStart) qhStart.value = startStr;
  if (qhEnd && document.activeElement !== qhEnd) qhEnd.value = endStr;
  if (qhTz && document.activeElement !== qhTz) qhTz.value = tz;
  if (qhAllow) qhAllow.checked = allowSentinel;

  if (qhStatus) {
    qhStatus.textContent = enabled ? `Actif · ${startStr} → ${endStr}` : "Désactivé";
    qhStatus.className = `pill-badge ${enabled ? "positive" : ""}`;
  }
  if (qhDigest) {
    if (pending > 0) {
      qhDigest.textContent = `${pending} alerte${pending > 1 ? "s" : ""} en attente de digest`;
      qhDigest.className = "pill-badge accent";
      qhDigest.classList.remove("hidden");
    } else if (enabled) {
      qhDigest.textContent = "Aucun digest en attente";
      qhDigest.className = "pill-badge";
      qhDigest.classList.remove("hidden");
    } else {
      qhDigest.classList.add("hidden");
    }
  }

  // Sync compact summary in Settings view
  const setBadge = $("settings-qh-badge");
  const setSummary = $("settings-qh-summary");
  if (setBadge) {
    setBadge.textContent = enabled ? `${startStr}–${endStr}` : "Désactivé";
    setBadge.className = `pill-badge ${enabled ? "positive" : ""}`;
  }
  if (setSummary) {
    setSummary.textContent = enabled
      ? `Actif (${startStr} → ${endStr}, ${tz})${pending > 0 ? ` · ${pending} en attente de digest` : ""}.`
      : "Mets en pause les alertes nocturnes et reçois un seul résumé au réveil.";
  }
}

async function saveQuietHours() {
  const start = parseHm($("qh-start")?.value, 22, 30);
  const end = parseHm($("qh-end")?.value, 7, 30);
  const body = {
    enabled: Boolean($("qh-enabled")?.checked),
    startHour: start.hour,
    startMinute: start.minute,
    endHour: end.hour,
    endMinute: end.minute,
    timezone: ($("qh-timezone")?.value || "Europe/Paris").trim() || "Europe/Paris",
    allowSentinelUrgent: Boolean($("qh-allow-sentinel")?.checked),
  };

  const btn = $("btn-save-quiet-hours");
  if (btn) btn.disabled = true;
  try {
    const data = await apiFetch("/api/notifications/preferences", {
      method: "PATCH",
      body,
    });
    state.notificationPrefs = data?.preferences || { ...body, digestPendingCount: state.notificationPrefs?.digestPendingCount || 0 };
    renderQuietHoursCard();
    showToast(body.enabled ? "Heures calmes enregistrées." : "Heures calmes désactivées.", "positive");
  } catch (err) {
    showToast(`Heures calmes : ${err.message}`, "err");
  } finally {
    if (btn) btn.disabled = false;
  }
}

function renderRoutineRunsSectionHtml(routineId) {
  const entry = state.routineRunsById.get(routineId);
  const isOpen = state.openRoutineRuns.has(routineId);

  let summaryStatsHtml = "";
  if (entry?.stats) {
    const s = entry.stats;
    summaryStatsHtml =
      `<span class="row-xs">` +
        `<span class="pill-badge">${Number(s.total || 0)} total</span>` +
        `<span class="pill-badge positive">${Number(s.alerts || 0)} alerte${Number(s.alerts || 0) > 1 ? "s" : ""}</span>` +
        `<span class="pill-badge">${Number(s.silent || 0)} silencieuse${Number(s.silent || 0) > 1 ? "s" : ""}</span>` +
      `</span>`;
  }

  let bodyHtml = "";
  if (!entry || (entry.loading && (!entry.runs || entry.runs.length === 0))) {
    bodyHtml = `<p class="muted small" style="margin:0">Chargement de l'historique…</p>`;
  } else if (entry.error) {
    bodyHtml = `<div class="alert-error">${escapeHtml(entry.error)}</div>`;
  } else {
    const stats = entry.stats || { total: 0, alerts: 0, silent: 0 };
    const runs = Array.isArray(entry.runs) ? entry.runs : [];
    const statsBar =
      `<div class="routine-runs-stats">` +
        `<div class="row-xs">` +
          `<span class="pill-badge">Total : ${Number(stats.total || 0)}</span>` +
          `<span class="pill-badge positive">Alertes : ${Number(stats.alerts || 0)}</span>` +
          `<span class="pill-badge">Silencieuses : ${Number(stats.silent || 0)}</span>` +
        `</div>` +
        `<button type="button" class="btn-tiny" data-refresh-routine-runs="${escapeHtml(routineId)}">${entry.loading ? "…" : "Actualiser"}</button>` +
      `</div>`;

    if (runs.length === 0) {
      bodyHtml = `${statsBar}<p class="muted small" style="margin:0">Aucune vérification enregistrée pour l'instant.</p>`;
    } else {
      const itemsHtml = runs
        .map((run) => {
          const suppressed = Boolean(run.suppressed);
          const status = String(run.status || (suppressed ? "silent" : "ok")).toLowerCase();
          const stBadge =
            status === "error"
              ? `<span class="pill-badge err">Erreur</span>`
              : suppressed || status === "silent"
              ? `<span class="pill-badge">Silencieux</span>`
              : `<span class="pill-badge positive">Alerte</span>`;
          const durText = formatDurationMs(run.durationMs ?? run.duration_ms);
          const ts = run.createdAt ?? run.created_at;
          return (
            `<div class="routine-run-item">` +
              `<div style="min-width:0;flex:1">` +
                `<div class="row-xs">` +
                  stBadge +
                  (durText ? `<span class="step-duration">${escapeHtml(durText)}</span>` : "") +
                `</div>` +
                (run.summary ? `<p class="routine-run-summary">${escapeHtml(run.summary)}</p>` : "") +
              `</div>` +
              `<span class="muted small" style="white-space:nowrap">${escapeHtml(formatDateTime(ts))}</span>` +
            `</div>`
          );
        })
        .join("");
      bodyHtml = `${statsBar}<div class="routine-runs-list">${itemsHtml}</div>`;
    }
  }

  return (
    `<details class="routine-runs-details" data-routine-runs-details="${escapeHtml(routineId)}" ${isOpen ? "open" : ""}>` +
      `<summary><span>Historique des vérifications</span>${summaryStatsHtml}</summary>` +
      `<div class="routine-runs-body">${bodyHtml}</div>` +
    `</details>`
  );
}

function renderRoutines() {
  const list = $("routines-list");
  if (!list) return;

  if (state.routines.length === 0) {
    list.innerHTML = `<div class="empty-box">Aucune veille ni routine active pour le moment. Active un modèle en 1 tap ci-dessus ou crée la tienne ci-dessous.</div>`;
    return;
  }

  list.innerHTML = state.routines
    .map((r) => {
      const kind = r.kind || "recurring";
      const silent = Boolean(r.notify_only_if_relevant ?? r.notifyOnlyIfRelevant);
      const tid = r.thread_id || r.threadId || "main";
      const threadTitle = state.threads.find((t) => t.id === tid)?.title || "Fil principal";

      const badge =
        kind === "once"
          ? `<span class="pill-badge accent">Rappel ponctuel</span>`
          : kind === "watcher" || silent
          ? `<span class="pill-badge positive">Veille silencieuse</span>`
          : `<span class="pill-badge">Récurrent</span>`;

      const rawLastStatus = r.last_status ?? r.lastStatus ?? "";
      const rawLastRunAt = r.last_run_at ?? r.lastRunAt ?? null;
      const lastStatus =
        rawLastStatus === "silent"
          ? "Dernier contrôle : rien à signaler"
          : rawLastStatus === "ok"
          ? "Dernière exécution : OK"
          : rawLastStatus
          ? `Statut : ${rawLastStatus}`
          : "Jamais exécutée";

      return (
        `<article class="routine-row routine-card-v2">` +
          `<div class="routine-top-row">` +
            `<div class="routine-main">` +
              `<div class="row-sm">` +
                `<strong>${escapeHtml(r.name)}</strong>` +
                badge +
                `<span class="pill-badge">${escapeHtml(describeSchedule(r))}</span>` +
              `</div>` +
              `<p class="routine-prompt">${escapeHtml(r.prompt)}</p>` +
              `<div class="routine-meta">` +
                `<span>Fil : ${escapeHtml(threadTitle)}</span>` +
                `<span>·</span>` +
                `<span>${escapeHtml(lastStatus)}${rawLastRunAt ? ` (${escapeHtml(formatDateTime(rawLastRunAt))})` : ""}</span>` +
              `</div>` +
            `</div>` +
            `<div class="row-sm">` +
              `<label class="switch" title="Activer / mettre en pause">` +
                `<input type="checkbox" data-toggle-routine="${escapeHtml(r.id)}" ${r.enabled ? "checked" : ""} />` +
                `<span class="slider"></span>` +
              `</label>` +
              `<button type="button" class="btn btn-secondary btn-sm" data-edit-routine="${escapeHtml(r.id)}">Modifier</button>` +
              `<button type="button" class="btn btn-secondary btn-sm" data-run-routine="${escapeHtml(r.id)}">Exécuter</button>` +
              `<button type="button" class="btn btn-danger btn-sm" data-delete-routine="${escapeHtml(r.id)}">Supprimer</button>` +
            `</div>` +
          `</div>` +
          `<div class="routine-snooze-row">` +
            `<span class="routine-snooze-label">⏱ Reporter :</span>` +
            `<button type="button" class="chip" data-snooze-routine="${escapeHtml(r.id)}" data-snooze-mode="15">+15 min</button>` +
            `<button type="button" class="chip" data-snooze-routine="${escapeHtml(r.id)}" data-snooze-mode="60">+1 h</button>` +
            `<button type="button" class="chip" data-snooze-routine="${escapeHtml(r.id)}" data-snooze-mode="tomorrow">Demain 9h</button>` +
          `</div>` +
          renderRoutineRunsSectionHtml(r.id) +
        `</article>`
      );
    })
    .join("");
}

function setEditRoutineKind(kind) {
  state.editRoutineKind = kind;
  $("edit-routine-kind-segmented")?.querySelectorAll(".seg-btn").forEach((b) => {
    b.classList.toggle("active", b.dataset.eround === kind);
  });
  const isOnce = kind === "once";
  $("ert-cron-group")?.classList.toggle("hidden", isOnce);
  $("ert-once-group")?.classList.toggle("hidden", !isOnce);
  $("ert-silent-row")?.classList.toggle("hidden", isOnce);
  if (kind === "watcher" && $("ert-silent")) {
    $("ert-silent").checked = true;
  } else if (kind === "once" && $("ert-run-at") && !$("ert-run-at").value) {
    $("ert-run-at").value = toDatetimeLocalValue(new Date(Date.now() + 60 * 60_000));
  }
}

function openRoutineEditModal(routine) {
  if (!routine) return;
  syncThreadSelects();
  state.editingRoutineId = routine.id;
  const kind = routine.kind || "recurring";
  const silent = Boolean(routine.notify_only_if_relevant ?? routine.notifyOnlyIfRelevant);
  const tid = routine.thread_id || routine.threadId || "main";
  const runAt = routine.run_at ?? routine.runAt ?? null;

  $("ert-name").value = routine.name || "";
  $("ert-prompt").value = routine.prompt || "";
  $("ert-cron").value = routine.cron || "*/15 * * * *";
  $("ert-run-at").value = runAt ? toDatetimeLocalValue(new Date(runAt)) : "";
  $("ert-silent").checked = silent;
  $("ert-enabled").checked = Boolean(routine.enabled);
  const thrSelect = $("ert-thread");
  if (thrSelect && Array.from(thrSelect.options).some((o) => o.value === tid)) {
    thrSelect.value = tid;
  }

  setEditRoutineKind(kind);
  $("routine-edit-modal").classList.remove("hidden");
  setTimeout(() => $("ert-name")?.focus(), 40);
}

function closeRoutineEditModal() {
  $("routine-edit-modal")?.classList.add("hidden");
  state.editingRoutineId = null;
}

async function submitRoutineEditModal(e) {
  e.preventDefault();
  if (!state.editingRoutineId) return;
  const kind = state.editRoutineKind;
  const name = $("ert-name").value.trim();
  const prompt = $("ert-prompt").value.trim();
  if (!name || !prompt) return;

  const payload = {
    name,
    kind,
    prompt,
    threadId: $("ert-thread").value || "main",
    enabled: Boolean($("ert-enabled").checked),
  };

  if (kind === "once") {
    const dtVal = $("ert-run-at").value;
    const ms = dtVal ? new Date(dtVal).getTime() : NaN;
    if (!Number.isFinite(ms)) {
      showToast("Choisis une date et une heure valides.", "err");
      return;
    }
    payload.runAt = ms;
    payload.notifyOnlyIfRelevant = false;
  } else {
    payload.cron = $("ert-cron").value.trim();
    payload.notifyOnlyIfRelevant = Boolean($("ert-silent").checked);
  }

  const btn = $("btn-submit-routine-edit");
  btn.disabled = true;
  try {
    const data = await apiFetch(`/api/routines/${encodeURIComponent(state.editingRoutineId)}`, {
      method: "PATCH",
      body: payload,
    });
    if (Array.isArray(data?.routines)) {
      state.routines = data.routines;
      renderRoutines();
      updateNavBadges();
    } else {
      await loadRoutines();
    }
    closeRoutineEditModal();
    showToast("Routine mise à jour.", "positive");
  } catch (err) {
    showToast(err.message, "err");
  } finally {
    btn.disabled = false;
  }
}

async function snoozeRoutine(routineId, mode, btn) {
  if (!routineId) return;
  if (btn) btn.disabled = true;
  const body =
    mode === "tomorrow"
      ? { untilTomorrowMorning: true }
      : { minutes: Number(mode) || 15 };
  try {
    const data = await apiFetch(`/api/routines/${encodeURIComponent(routineId)}/snooze`, {
      method: "POST",
      body,
    });
    if (Array.isArray(data?.routines)) {
      state.routines = data.routines;
      renderRoutines();
      updateNavBadges();
    } else {
      await loadRoutines();
    }
    const label =
      mode === "tomorrow" ? "demain à 9h00" : mode === "60" ? "+1 heure" : "+15 min";
    showToast(`Rappel reporté (${label}).`, "positive");
  } catch (err) {
    showToast(`Report impossible : ${err.message}`, "err");
  } finally {
    if (btn) btn.disabled = false;
  }
}

function setRoutineFormKind(kind) {
  state.routineFormKind = kind;
  $("routine-kind-segmented").querySelectorAll(".seg-btn").forEach((b) => {
    b.classList.toggle("active", b.dataset.rkind === kind);
  });
  const isOnce = kind === "once";
  $("rt-cron-group").classList.toggle("hidden", isOnce);
  $("rt-once-group").classList.toggle("hidden", !isOnce);
  $("rt-silent-row").classList.toggle("hidden", isOnce);
  $("rt-silent").checked = kind === "watcher";
  if (isOnce && !$("rt-run-at").value) {
    applyDelayPreset("1h");
  }
}

function toDatetimeLocalValue(date) {
  const pad = (n) => String(n).padStart(2, "0");
  return `${date.getFullYear()}-${pad(date.getMonth() + 1)}-${pad(date.getDate())}T${pad(date.getHours())}:${pad(date.getMinutes())}`;
}

function applyDelayPreset(preset) {
  const now = new Date();
  let target = new Date(now.getTime() + 60 * 60_000);
  if (preset === "tonight") {
    target = new Date(now);
    target.setHours(19, 0, 0, 0);
    if (target.getTime() <= now.getTime()) target.setDate(target.getDate() + 1);
  } else if (preset === "tomorrow9") {
    target = new Date(now);
    target.setDate(target.getDate() + 1);
    target.setHours(9, 0, 0, 0);
  }
  $("rt-run-at").value = toDatetimeLocalValue(target);
}

// ============================================================================
// Memory & Activity View (Profile & Style, FTS5 Search, Pin/Edit, Consolidate,
// Export/Import, Audit Trail v2 + CSV Export + Thread Jump)
// ============================================================================

function renderProfileCard(forceInputs = false) {
  const p = state.profile || {};
  const displayName = String(p.displayName || "").trim();
  const tone = String(p.tone || "").trim();
  const language = String(p.language || "fr").trim() || "fr";
  const timezone = String(p.timezone || "Europe/Paris").trim() || "Europe/Paris";
  const emailSignature = String(p.emailSignature || "");
  const workContext = String(p.workContext || "");
  const preferencesSummary = String(p.preferencesSummary || "");
  const updatedAt = p.updatedAt || null;

  const isConfigured = Boolean(
    displayName || tone || emailSignature.trim() || workContext.trim() || preferencesSummary.trim()
  );

  const previewEl = $("profile-summary-preview");
  const statusPill = $("profile-status-pill");
  const updatedEl = $("profile-updated-at");

  if (statusPill) {
    statusPill.textContent = isConfigured ? "Configuré" : "Non configuré";
    statusPill.className = `pill-badge ${isConfigured ? "positive" : ""}`;
  }
  if (previewEl) {
    const bits = [displayName, tone, timezone].filter(Boolean);
    previewEl.textContent = isConfigured
      ? bits.join(" · ")
      : "Personnalise le ton, la langue, ta signature et ton contexte pro.";
  }
  if (updatedEl) {
    updatedEl.textContent = updatedAt ? `Mis à jour le ${formatDateTime(updatedAt)}` : "";
  }

  const form = $("profile-form");
  if (!form) return;
  const userEditing = !forceInputs && form.contains(document.activeElement);
  if (userEditing) return;

  if ($("prof-display-name")) $("prof-display-name").value = displayName;
  if ($("prof-tone")) $("prof-tone").value = tone;
  if ($("prof-timezone")) $("prof-timezone").value = timezone;
  if ($("prof-email-signature")) $("prof-email-signature").value = emailSignature;
  if ($("prof-work-context")) $("prof-work-context").value = workContext;
  if ($("prof-preferences-summary")) $("prof-preferences-summary").value = preferencesSummary;

  const langSel = $("prof-language");
  if (langSel) {
    if (!Array.from(langSel.options).some((o) => o.value === language)) {
      const opt = document.createElement("option");
      opt.value = language;
      opt.textContent = language;
      langSel.appendChild(opt);
    }
    langSel.value = language;
  }
}

async function saveProfile(e) {
  e.preventDefault();
  const btn = $("btn-save-profile");
  if (btn) btn.disabled = true;
  try {
    const payload = {
      displayName: ($("prof-display-name")?.value || "").trim(),
      tone: ($("prof-tone")?.value || "").trim(),
      language: ($("prof-language")?.value || "fr").trim() || "fr",
      timezone: ($("prof-timezone")?.value || "Europe/Paris").trim() || "Europe/Paris",
      emailSignature: $("prof-email-signature")?.value || "",
      workContext: $("prof-work-context")?.value || "",
      preferencesSummary: $("prof-preferences-summary")?.value || "",
    };
    const data = await apiFetch("/api/profile", {
      method: "PATCH",
      body: payload,
    });
    state.profile = data?.profile || { ...payload, updatedAt: Date.now() };
    renderProfileCard(true);
    showToast("Profil & style enregistrés sur ta VM.", "positive");
  } catch (err) {
    showToast(`Profil : ${err.message}`, "err");
  } finally {
    if (btn) btn.disabled = false;
  }
}

function renderMemories() {
  const list = $("memories-list");
  const countEl = $("count-memories");
  const totalDisplay = state.memoriesTotal || state.memories.length;
  if (countEl) {
    countEl.textContent =
      totalDisplay > state.memories.length
        ? `${state.memories.length}/${totalDisplay}`
        : String(state.memories.length);
  }
  if (!list) return;

  const items = state.memories;

  if (items.length === 0) {
    const emptyMsg = state.memorySearchQuery.trim()
      ? `Aucun souvenir trouvé pour « ${escapeHtml(state.memorySearchQuery.trim())} ».`
      : "Aucun souvenir dans cette catégorie. Ajoute-en un ci-dessus ou demande à Ruzu de retenir tes préférences.";
    list.innerHTML = `<div class="empty-box">${emptyMsg}</div>`;
    return;
  }

  list.innerHTML = items
    .map((m) => {
      const isPinned = Boolean(m.pinned);
      const isEditing = state.editingMemoryId === m.id;
      const catLabel = MEMORY_CATEGORY_LABELS[m.category] || m.category || "Fait";

      if (isEditing) {
        const catOptions = Object.entries(MEMORY_CATEGORY_LABELS)
          .map(
            ([val, lbl]) =>
              `<option value="${escapeHtml(val)}" ${m.category === val ? "selected" : ""}>${escapeHtml(lbl)}</option>`
          )
          .join("");
        return (
          `<article class="memory-row ${isPinned ? "pinned" : ""}">` +
            `<form class="memory-inline-edit" data-memory-edit-form="${escapeHtml(m.id)}">` +
              `<textarea name="content" rows="2" maxlength="600" required>${escapeHtml(m.content || "")}</textarea>` +
              `<div class="memory-inline-edit-row">` +
                `<div class="row-sm">` +
                  `<select name="category" class="select-sm">${catOptions}</select>` +
                  `<label class="checkbox-label"><input type="checkbox" name="pinned" ${isPinned ? "checked" : ""} /><span>Épingler</span></label>` +
                `</div>` +
                `<div class="row-xs">` +
                  `<button type="button" class="btn btn-secondary btn-sm" data-cancel-edit-memory="1">Annuler</button>` +
                  `<button type="submit" class="btn btn-primary btn-sm">Enregistrer</button>` +
                `</div>` +
              `</div>` +
            `</form>` +
          `</article>`
        );
      }

      return (
        `<article class="memory-row ${isPinned ? "pinned" : ""}">` +
          `<div class="routine-main">` +
            `<div class="row-sm">` +
              (isPinned ? `<span class="pill-badge accent">📌 Épinglé</span>` : "") +
              `<span class="pill-badge positive">${escapeHtml(catLabel)}</span>` +
              `<span class="pill-badge">${m.source === "user" ? "Ajouté par toi" : m.source === "import" ? "Importé" : "Appris par Ruzu"}</span>` +
              `<span class="muted small">${escapeHtml(formatDateTime(m.updatedAt || m.createdAt))}</span>` +
            `</div>` +
            `<div style="margin-top:4px">${escapeHtml(m.content)}</div>` +
          `</div>` +
          `<div class="memory-actions">` +
            `<button type="button" class="btn ${isPinned ? "btn-positive" : "btn-secondary"} btn-sm" data-pin-memory="${escapeHtml(m.id)}" data-pinned="${isPinned ? "1" : "0"}" title="${isPinned ? "Désépingler" : "Épingler en priorité"}">${isPinned ? "📌 Épinglé" : "☆ Épingler"}</button>` +
            `<button type="button" class="btn btn-secondary btn-sm" data-edit-memory="${escapeHtml(m.id)}">Modifier</button>` +
            `<button type="button" class="btn btn-danger btn-sm" data-delete-memory="${escapeHtml(m.id)}">Oublier</button>` +
          `</div>` +
        `</article>`
      );
    })
    .join("");
}

async function consolidateMemories() {
  const btn = $("btn-consolidate-memories");
  if (btn) btn.disabled = true;
  try {
    const data = await apiFetch("/api/memories/consolidate", { method: "POST" });
    const merged = Number(data?.mergedCount || 0);
    if (state.memorySearchQuery.trim() || state.memoryFilter !== "all") {
      await loadMemories();
    } else if (Array.isArray(data?.memories)) {
      state.memories = data.memories;
      state.memoriesTotal = data.memories.length;
      renderMemories();
    } else {
      await loadMemories();
    }
    showToast(
      merged > 0
        ? `${merged} souvenir${merged > 1 ? "s" : ""} fusionné${merged > 1 ? "s" : ""} / dédupliqué${merged > 1 ? "s" : ""}.`
        : "Mémoire déjà propre : aucun doublon détecté.",
      "positive"
    );
  } catch (err) {
    showToast(`Consolidation : ${err.message}`, "err");
  } finally {
    if (btn) btn.disabled = false;
  }
}

async function exportMemories(format) {
  const cleanFmt = format === "md" ? "md" : "json";
  try {
    const filename = await authenticatedDownload(
      `/api/memories/export?format=${encodeURIComponent(cleanFmt)}`,
      `ruzu-memoire.${cleanFmt}`
    );
    showToast(`Export téléchargé : ${filename}`, "positive");
  } catch (err) {
    showToast(err.message, "err");
  }
}

async function importMemoriesFromFile(file) {
  if (!file) return;
  try {
    const rawText = await file.text();
    const parsed = JSON.parse(rawText);
    let payload = null;
    if (Array.isArray(parsed)) {
      payload = { memories: parsed };
    } else if (parsed && typeof parsed === "object") {
      payload = {
        memories: Array.isArray(parsed.memories) ? parsed.memories : undefined,
        profile: parsed.profile && typeof parsed.profile === "object" ? parsed.profile : undefined,
      };
    }
    if (!payload || (!payload.memories && !payload.profile)) {
      throw new Error("Format JSON invalide (attendu : { memories, profile } ou un tableau de souvenirs).");
    }
    const data = await apiFetch("/api/memories/import", {
      method: "POST",
      body: payload,
    });
    if (data?.profile) {
      state.profile = data.profile;
      renderProfileCard(true);
    }
    if (state.memorySearchQuery.trim() || state.memoryFilter !== "all") {
      await loadMemories();
    } else if (Array.isArray(data?.memories)) {
      state.memories = data.memories;
      state.memoriesTotal = data.memories.length;
      renderMemories();
    } else {
      await loadMemories();
    }
    const count = Number(data?.importedCount || 0);
    showToast(`Import réussi (${count} souvenir${count > 1 ? "s" : ""} ajouté${count > 1 ? "s" : ""}).`, "positive");
  } catch (err) {
    showToast(`Import impossible : ${err.message}`, "err");
  }
}

function renderActivity() {
  const list = $("activity-list");
  const countEl = $("count-activity");
  const totalDisplay = state.activityTotal || state.activity.length;
  const hasFilter =
    state.activityCategoryFilter !== "all" ||
    state.activityStatusFilter !== "all" ||
    Boolean(state.activitySearchQuery.trim());
  if (countEl) {
    countEl.textContent =
      totalDisplay > state.activity.length
        ? `${state.activity.length}/${totalDisplay}`
        : String(state.activity.length);
  }
  if (!list) return;

  if (state.activity.length === 0) {
    list.innerHTML = `<div class="empty-box">${hasFilter ? "Aucune action ne correspond à ces filtres." : "Aucune action enregistrée dans le journal Sentinel pour l'instant."}</div>`;
    return;
  }

  list.innerHTML = state.activity
    .map((item) => {
      const st = ACTIVITY_STATUS_LABELS[item.status] || { label: item.status || "OK", cls: "" };
      const catLabel = ACTIVITY_CATEGORY_LABELS[item.category] || item.category || "action";
      const durText = formatDurationMs(item.durationMs ?? item.duration_ms);
      const engineId = item.engineId ?? item.engine_id ?? "";
      const threadId = item.threadId ?? item.thread_id ?? "";
      const threadTitle = threadId
        ? state.threads.find((t) => t.id === threadId)?.title || "Ouvrir le fil"
        : "";

      return (
        `<article class="activity-row">` +
          `<div style="min-width:0;flex:1">` +
            `<div class="row-sm">` +
              `<span class="pill-badge ${st.cls}">${escapeHtml(st.label)}</span>` +
              `<span class="pill-badge">${escapeHtml(catLabel)}</span>` +
              (durText ? `<span class="step-duration">${escapeHtml(durText)}</span>` : "") +
              (engineId ? `<span class="cap-tag">${escapeHtml(engineId)}</span>` : "") +
              `<strong>${escapeHtml(item.title)}</strong>` +
            `</div>` +
            (item.detail ? `<p class="activity-detail">${escapeHtml(item.detail)}</p>` : "") +
          `</div>` +
          `<div class="activity-row-right">` +
            `<span class="muted small" style="white-space:nowrap">${escapeHtml(formatDateTime(item.createdAt || item.created_at))}</span>` +
            (threadId
              ? `<button type="button" class="activity-jump-btn" data-jump-thread="${escapeHtml(threadId)}" title="Ouvrir le fil associé">💬 ${escapeHtml(threadTitle)} →</button>`
              : "") +
          `</div>` +
        `</article>`
      );
    })
    .join("");
}

async function exportActivityCsv() {
  const btn = $("btn-export-activity-csv");
  if (btn) btn.disabled = true;
  try {
    const params = new URLSearchParams();
    params.set("format", "csv");
    if (state.activityCategoryFilter && state.activityCategoryFilter !== "all") {
      params.set("category", state.activityCategoryFilter);
    }
    if (state.activityStatusFilter && state.activityStatusFilter !== "all") {
      params.set("status", state.activityStatusFilter);
    }
    if (state.activitySearchQuery.trim()) {
      params.set("q", state.activitySearchQuery.trim());
    }
    const filename = await authenticatedDownload(`/api/activity/export?${params.toString()}`, "ruzu-audit.csv");
    showToast(`Journal exporté : ${filename}`, "positive");
  } catch (err) {
    showToast(err.message, "err");
  } finally {
    if (btn) btn.disabled = false;
  }
}

// ============================================================================
// Files / Artifacts View (Authenticated Fetch -> Blob Download, Zero Token Leak)
// ============================================================================

function artifactExtBadge(filename, mimeType) {
  const ext = String(filename || "").split(".").pop()?.toUpperCase() || "";
  if (ext && ext.length <= 4 && ext !== filename?.toUpperCase()) return ext;
  if (String(mimeType || "").startsWith("image/")) return "IMG";
  if (String(mimeType || "").includes("pdf")) return "PDF";
  return "DOC";
}

function renderArtifacts() {
  const container = $("artifacts-list");
  if (!container) return;

  if (state.artifacts.length === 0) {
    container.innerHTML = `<div class="empty-box" style="grid-column:1/-1">Aucun fichier livrable généré pour l'instant. Quand Ruzu crée un rapport, un tableau CSV ou un document, il apparaît ici.</div>`;
    return;
  }

  container.innerHTML = state.artifacts
    .map((a) => {
      const badge = artifactExtBadge(a.filename, a.mimeType);
      const threadTitle = state.threads.find((t) => t.id === a.threadId)?.title || "Fil principal";
      const previewable =
        /^text\/|^application\/json|markdown|csv/i.test(a.mimeType || "") ||
        /^image\/(png|jpeg|jpg|webp|gif)$/i.test(a.mimeType || "") ||
        /\.(md|txt|csv|json|log)$/i.test(a.filename || "");

      return (
        `<article class="artifact-card">` +
          `<div class="artifact-head">` +
            `<div class="artifact-icon">${escapeHtml(badge)}</div>` +
            `<div class="artifact-info">` +
              `<div class="artifact-title" title="${escapeHtml(a.title || a.filename)}">${escapeHtml(a.title || a.filename)}</div>` +
              `<div class="artifact-sub">${escapeHtml(a.filename)} · ${escapeHtml(formatBytes(a.sizeBytes))}</div>` +
            `</div>` +
          `</div>` +
          `<div class="row-sm">` +
            `<span class="pill-badge">${escapeHtml(threadTitle)}</span>` +
            `<span class="muted small">${escapeHtml(formatDateTime(a.createdAt))}</span>` +
          `</div>` +
          `<div class="row-sm" style="margin-top:auto">` +
            `<button type="button" class="btn btn-primary btn-sm" data-download-artifact="${escapeHtml(a.id)}">Télécharger</button>` +
            (previewable
              ? `<button type="button" class="btn btn-secondary btn-sm" data-preview-artifact="${escapeHtml(a.id)}">Aperçu</button>`
              : "") +
            `<button type="button" class="btn btn-danger btn-sm" data-delete-artifact="${escapeHtml(a.id)}">Supprimer</button>` +
          `</div>` +
        `</article>`
      );
    })
    .join("");
}

async function fetchArtifactBlob(artifact) {
  const url = artifact.downloadUrl || `/api/artifacts/${encodeURIComponent(artifact.id)}/download`;
  const res = await fetch(url, {
    headers: authHeaders(),
    cache: "no-store",
  });
  if (res.status === 401) {
    handleUnauthorized("Session expirée.");
    throw new Error("Non autorisé");
  }
  if (!res.ok) {
    throw new Error(`Téléchargement impossible (HTTP ${res.status})`);
  }
  return await res.blob();
}

async function downloadArtifactById(id) {
  let artifact = state.artifacts.find((a) => a.id === id);
  if (!artifact) {
    for (const msgs of state.messagesByThread.values()) {
      for (const m of msgs) {
        const hit = Array.isArray(m.artifacts) ? m.artifacts.find((a) => a.id === id) : null;
        if (hit) {
          artifact = hit;
          break;
        }
      }
      if (artifact) break;
    }
  }
  if (!artifact) {
    artifact = { id, filename: "fichier-ruzu", downloadUrl: `/api/artifacts/${encodeURIComponent(id)}/download` };
  }
  try {
    const blob = await fetchArtifactBlob(artifact);
    const blobUrl = URL.createObjectURL(blob);
    const a = document.createElement("a");
    a.href = blobUrl;
    a.download = artifact.filename || "fichier-ruzu";
    document.body.appendChild(a);
    a.click();
    a.remove();
    setTimeout(() => URL.revokeObjectURL(blobUrl), 2500);
    showToast(`Téléchargement : ${artifact.filename}`, "positive");
  } catch (err) {
    showToast(err.message, "err");
  }
}

async function previewArtifactById(id) {
  const artifact = state.artifacts.find((a) => a.id === id);
  if (!artifact) return;
  closePreviewModal();
  state.previewArtifact = artifact;
  $("preview-modal-title").textContent = artifact.title || artifact.filename;
  $("preview-modal-body").innerHTML = `<p class="muted">Chargement…</p>`;
  $("preview-modal").classList.remove("hidden");

  try {
    const blob = await fetchArtifactBlob(artifact);
    const body = $("preview-modal-body");
    if (/^image\/(png|jpeg|jpg|webp|gif)$/i.test(artifact.mimeType || "")) {
      const blobUrl = URL.createObjectURL(blob);
      state.previewBlobUrl = blobUrl;
      body.innerHTML = "";
      const img = document.createElement("img");
      img.src = blobUrl;
      img.alt = artifact.title || artifact.filename;
      body.appendChild(img);
    } else {
      const text = await blob.text();
      if (/markdown/i.test(artifact.mimeType || "") || /\.md$/i.test(artifact.filename || "")) {
        body.innerHTML = `<div class="md-prose">${renderSafeMarkdown(text)}</div>`;
      } else {
        body.innerHTML = "";
        const pre = document.createElement("pre");
        pre.textContent = text;
        body.appendChild(pre);
      }
    }
  } catch (err) {
    $("preview-modal-body").innerHTML = `<div class="alert-error">${escapeHtml(err.message)}</div>`;
  }
}

function closePreviewModal() {
  $("preview-modal").classList.add("hidden");
  if (state.previewBlobUrl) {
    URL.revokeObjectURL(state.previewBlobUrl);
    state.previewBlobUrl = null;
  }
  state.previewArtifact = null;
}

// ============================================================================
// Live Browser Panel (HttpOnly Cookie Pre-Auth — Zero Token in iframe URL)
// ============================================================================

function updateBrowserStatusIndicator() {
  const dot = $("browser-live-dot");
  const txt = $("browser-live-status");
  if (!dot || !txt) return;
  if (state.health?.browserReady) {
    dot.className = "status-dot ok";
    txt.textContent = "Navigateur Chrome prêt";
  } else {
    dot.className = "status-dot err";
    txt.textContent = "Navigateur hors ligne";
  }
}

function renderBrowserTabs() {
  const strip = $("browser-tabs-strip");
  if (!strip) return;
  strip.innerHTML = state.browserTabs
    .slice(0, 4)
    .map((t) => `<span class="browser-tab-pill" title="${escapeHtml(t.url)}">${escapeHtml(t.title || t.url)}</span>`)
    .join("");
}

async function primeLiveBrowserCookie() {
  if (!state.token) {
    state.browserSessionPrimed = true;
    return;
  }
  try {
    await fetch("/live-browser/", {
      method: "GET",
      headers: authHeaders(),
      credentials: "same-origin",
      cache: "no-store",
    });
    state.browserSessionPrimed = true;
  } catch {
    state.browserSessionPrimed = false;
  }
}

async function ensureLiveBrowserLoaded(forceReload = false) {
  const iframe = $("live-browser-iframe");
  const placeholder = $("browser-placeholder");
  if (!iframe || !placeholder) return;

  if (!state.browserSessionPrimed || forceReload) {
    await primeLiveBrowserCookie();
  }
  if (!iframe.src || forceReload) {
    iframe.src = "/live-browser/";
  }
  placeholder.classList.add("hidden");
}

// ============================================================================
// Settings View (Multi-ACP Engines, Health, Theme, Paired Devices, Logout)
// ============================================================================

function updateSidebarEnginePill() {
  const el = $("sidebar-engine-name");
  if (!el) return;
  const eng = state.engines.find((e) => e.id === state.activeEngine);
  el.textContent = eng?.name || state.activeEngine.toUpperCase();
}

function renderEngineAuthBanner() {
  const banner = $("engine-auth-banner");
  if (!banner) return;
  const info = state.engineAuthRequired;
  if (!info) {
    banner.classList.add("hidden");
    banner.innerHTML = "";
    return;
  }
  const showFallbackAgy = info.engineId !== "agy";
  banner.classList.remove("hidden");
  banner.innerHTML =
    `<div class="engine-auth-banner-inner">` +
      `<div class="engine-auth-banner-text">` +
        `<span class="pill-badge warn">Connexion requise</span>` +
        `<span><strong>${escapeHtml(info.engineName)}</strong> nécessite une connexion avant de répondre.</span>` +
      `</div>` +
      `<div class="engine-auth-banner-actions">` +
        `<button type="button" class="btn btn-primary btn-sm" data-banner-connect-engine="${escapeHtml(info.engineId)}">Connecter ${escapeHtml(info.engineName)}</button>` +
        (showFallbackAgy
          ? `<button type="button" class="btn btn-secondary btn-sm" data-banner-fallback-agy="1">Revenir sur AGY</button>`
          : "") +
      `</div>` +
    `</div>`;
}

function renderBrowserEngineAuthBar() {
  const bar = $("browser-engine-auth-bar");
  if (!bar) return;
  const flow = state.engineAuthModal;
  if (!flow || flow.status !== "pending" || !flow.openedInBrowser) {
    bar.classList.add("hidden");
    bar.innerHTML = "";
    return;
  }
  const eng = state.engines.find((e) => e.id === flow.engineId);
  const name = eng?.name || flow.engineId.toUpperCase();
  bar.classList.remove("hidden");
  bar.innerHTML =
    `<div class="engine-auth-banner-inner">` +
      `<div class="engine-auth-banner-text">` +
        `<span class="spinner-inline"></span>` +
        `<span>Connexion <strong>${escapeHtml(name)}</strong> en cours — connecte-toi ci-dessous, Ruzu finalise automatiquement.</span>` +
      `</div>` +
      `<div class="engine-auth-banner-actions">` +
        `<button type="button" class="btn btn-secondary btn-sm" data-browser-auth-resume="1">Options / Coller URL</button>` +
        `<button type="button" class="btn btn-danger btn-sm" data-browser-auth-cancel="1">Annuler</button>` +
      `</div>` +
    `</div>`;
}

function hideEngineAuthModalKeepPolling() {
  $("engine-auth-modal")?.classList.add("hidden");
  renderBrowserEngineAuthBar();
}

function stopEngineAuthPolling() {
  if (state.engineAuthModal?.pollTimer) {
    clearInterval(state.engineAuthModal.pollTimer);
    state.engineAuthModal.pollTimer = null;
  }
}

function closeEngineAuthModal(cancelRemote = true) {
  const flow = state.engineAuthModal;
  stopEngineAuthPolling();
  if (cancelRemote && flow?.sessionId && flow.status === "pending") {
    void apiFetch(`/api/engines/${encodeURIComponent(flow.engineId)}/auth/cancel`, {
      method: "POST",
      body: { sessionId: flow.sessionId },
    }).catch(() => undefined);
  }
  state.engineAuthModal = null;
  $("engine-auth-modal")?.classList.add("hidden");
  renderBrowserEngineAuthBar();
}

function openEngineAuthModal(engineId) {
  const prev = state.engineAuthModal;
  if (prev && prev.engineId === engineId && prev.status === "pending") {
    // Preserve active pending session & pollTimer cleanly (e.g., resuming from Live Browser)
    $("engine-auth-modal")?.classList.remove("hidden");
    renderEngineAuthModal();
    return;
  }
  if (prev) {
    closeEngineAuthModal(true);
  }
  state.engineAuthModal = {
    engineId,
    sessionId: null,
    authUrl: null,
    status: "idle",
    instructions: "",
    openedInBrowser: false,
    browserAvailable: true,
    pollTimer: null,
    error: "",
    busy: false,
  };
  $("engine-auth-modal")?.classList.remove("hidden");
  renderEngineAuthModal();
}

function renderEngineAuthModal() {
  const flow = state.engineAuthModal;
  const titleEl = $("engine-auth-modal-title");
  const subEl = $("engine-auth-modal-sub");
  const bodyEl = $("engine-auth-modal-body");
  if (!flow || !bodyEl) return;

  const eng = state.engines.find((e) => e.id === flow.engineId) || {
    id: flow.engineId,
    name: flow.engineId.toUpperCase(),
    supportsOAuth: flow.engineId !== "opencode",
    oauthLabel: flow.engineId === "codex" ? "ChatGPT (Plus / Pro)" : null,
    envKeyName: flow.engineId === "codex" ? "OPENAI_API_KEY" : flow.engineId === "claude" ? "ANTHROPIC_API_KEY" : flow.engineId === "opencode" ? "OPENROUTER_API_KEY" : null,
    hasCredentials: false,
    credentialHint: null,
  };

  if (titleEl) titleEl.textContent = `Connecter ${eng.name}`;
  if (subEl) {
    subEl.textContent = eng.supportsOAuth
      ? "Connecte ton abonnement (OAuth) ou une clé API chiffrée sur ta VM."
      : "Configure ta clé API chiffrée (AES-256-GCM) sur ta VM.";
  }

  const parts = [];

  if (flow.error) {
    parts.push(`<div class="alert-error" role="alert">${escapeHtml(flow.error)}</div>`);
  }

  if (eng.supportsOAuth) {
    const label = eng.oauthLabel || "Compte";
    let oauthContent = "";
    if (flow.status === "pending" && flow.sessionId) {
      const safeUrl = safeHref(flow.authUrl || "");
      oauthContent =
        `<p class="muted small" style="margin:0">${escapeHtml(flow.instructions || "Termine la connexion puis valide ci-dessous.")}</p>` +
        (flow.openedInBrowser
          ? `<div class="engine-auth-status-row"><span class="spinner-inline"></span><span>En attente de connexion dans le Navigateur Live Ruzu (validation automatique)…</span></div>` +
            `<div class="row-sm">` +
              `<button type="button" class="btn btn-primary btn-sm" data-modal-open-live-browser="1">Ouvrir le Navigateur Live</button>` +
              (safeUrl ? `<a class="btn btn-secondary btn-sm" href="${escapeHtml(safeUrl)}" target="_blank" rel="noopener noreferrer">Ouvrir dans un onglet ↗</a>` : "") +
            `</div>`
          : (safeUrl
              ? `<div class="row-sm"><a class="btn btn-secondary btn-sm" href="${escapeHtml(safeUrl)}" target="_blank" rel="noopener noreferrer">Rouvrir la page de connexion ↗</a></div>`
              : "")) +
        `<form id="engine-auth-complete-form" class="stack-sm" autocomplete="off">` +
          `<div class="field">` +
            `<label for="engine-auth-callback-input">${eng.id === "agy" ? "Code d'autorisation ou URL de retour" : "URL de retour (http://localhost:1455/…)"}</label>` +
            `<input id="engine-auth-callback-input" type="text" placeholder="${eng.id === "agy" ? "Colle le code ou l'URL…" : "http://localhost:1455/auth/callback?code=…"}" autocomplete="off" spellcheck="false" required />` +
          `</div>` +
          `<div class="row-end">` +
            `<button type="button" class="btn btn-secondary btn-sm" data-modal-cancel-oauth="1">Annuler</button>` +
            `<button type="submit" class="btn btn-primary btn-sm" ${flow.busy ? "disabled" : ""}>Valider et activer</button>` +
          `</div>` +
        `</form>`;
    } else {
      oauthContent =
        `<p class="muted small" style="margin:0">Utilise ton abonnement <strong>${escapeHtml(label)}</strong> sans frais API supplémentaires.</p>` +
        `<div class="stack-sm">` +
          `<button type="button" class="btn btn-primary btn-block" data-modal-start-oauth="browser" ${flow.busy ? "disabled" : ""}>` +
            (flow.busy ? `<span class="spinner-inline"></span><span>Préparation…</span>` : `Connecter automatiquement (Navigateur sécurisé)`) +
          `</button>` +
          `<button type="button" class="btn btn-secondary btn-sm btn-block" data-modal-start-oauth="external" ${flow.busy ? "disabled" : ""}>` +
            `Ouvrir dans un nouvel onglet (manuel — copier l'URL localhost)` +
          `</button>` +
        `</div>` +
        `<p class="muted small" style="margin:0">Le navigateur sécurisé s'exécute directement sur ta VM (retour automatique). En onglet manuel, l'erreur <code>localhost</code> finale est normale : copie simplement l'URL affichée et colle-la ici.</p>`;
    }
    parts.push(
      `<div class="engine-auth-section">` +
        `<h4>Abonnement · ${escapeHtml(label)}</h4>` +
        oauthContent +
      `</div>`
    );
  }

  if (eng.envKeyName) {
    parts.push(
      `<div class="engine-auth-section">` +
        `<h4>${eng.supportsOAuth ? "Ou par clé API" : "Clé API"} (${escapeHtml(eng.envKeyName)})</h4>` +
        `<p class="muted small" style="margin:0">Stockée chiffrée (AES-256-GCM) uniquement sur ta VM.</p>` +
        `<form id="engine-auth-apikey-form" class="engine-cred-form" autocomplete="off">` +
          `<input id="engine-auth-apikey-input" type="password" placeholder="Coller ${escapeHtml(eng.envKeyName)}…" autocomplete="off" spellcheck="false" required />` +
          `<button type="submit" class="btn btn-secondary btn-sm" ${flow.busy ? "disabled" : ""}>Enregistrer et activer</button>` +
        `</form>` +
      `</div>`
    );
  }

  bodyEl.innerHTML = parts.join("");
}

async function startEngineOAuthFlow(openInBrowser) {
  const flow = state.engineAuthModal;
  if (!flow || flow.busy) return;
  flow.busy = true;
  flow.error = "";
  renderEngineAuthModal();

  try {
    const data = await apiFetch(`/api/engines/${encodeURIComponent(flow.engineId)}/auth/start`, {
      method: "POST",
      body: { openInBrowser: Boolean(openInBrowser) },
    });
    if (!state.engineAuthModal || state.engineAuthModal.engineId !== flow.engineId) return;
    flow.sessionId = data.sessionId;
    flow.authUrl = data.authUrl;
    flow.status = data.status || "pending";
    flow.instructions = data.instructions || "";
    flow.openedInBrowser = Boolean(data.openedInBrowser);
    flow.browserAvailable = Boolean(data.browserAvailable);
    flow.busy = false;
    renderEngineAuthModal();

    if (openInBrowser && data.openedInBrowser) {
      hideEngineAuthModalKeepPolling();
      navigateTo("browser");
      showToast("Connecte-toi dans le Navigateur Live — Ruzu finalise automatiquement.");
    } else if (data.authUrl) {
      const safeUrl = safeHref(data.authUrl);
      if (safeUrl) window.open(safeUrl, "_blank", "noopener,noreferrer");
    }

    stopEngineAuthPolling();
    flow.pollTimer = setInterval(() => {
      void pollEngineAuthStatus();
    }, 1500);
  } catch (err) {
    if (!state.engineAuthModal) return;
    flow.busy = false;
    flow.error = err.message || "Impossible de démarrer la connexion.";
    renderEngineAuthModal();
  }
}

async function pollEngineAuthStatus() {
  const flow = state.engineAuthModal;
  if (!flow || !flow.sessionId || flow.status !== "pending") {
    stopEngineAuthPolling();
    return;
  }
  try {
    const data = await apiFetch(
      `/api/engines/${encodeURIComponent(flow.engineId)}/auth/status?sessionId=${encodeURIComponent(flow.sessionId)}`
    );
    if (!state.engineAuthModal || state.engineAuthModal.sessionId !== flow.sessionId) return;
    if (data.status === "completed") {
      if (typeof data.active === "string") state.activeEngine = data.active;
      if (Array.isArray(data.engines)) state.engines = data.engines;
      if (state.engineAuthRequired?.engineId === flow.engineId) {
        state.engineAuthRequired = null;
        renderEngineAuthBanner();
      }
      closeEngineAuthModal(false);
      renderEngines();
      updateSidebarEnginePill();
      updateTopbar();
      if (state.currentView === "browser") navigateTo("settings", { settingsTab: "ai" });
      showToast(`${data.engine?.name || flow.engineId} connecté et activé !`, "positive");
    } else if (data.status === "failed" || data.status === "expired") {
      stopEngineAuthPolling();
      flow.status = data.status;
      flow.error = data.error || "La session de connexion a expiré.";
      renderBrowserEngineAuthBar();
      $("engine-auth-modal")?.classList.remove("hidden");
      renderEngineAuthModal();
    }
  } catch {
    // Non-fatal transient poll error
  }
}

async function completeEngineOAuthFlow(callbackUrlOrCode) {
  const flow = state.engineAuthModal;
  if (!flow || !flow.sessionId || flow.busy) return;
  flow.busy = true;
  flow.error = "";
  renderEngineAuthModal();

  try {
    const data = await apiFetch(`/api/engines/${encodeURIComponent(flow.engineId)}/auth/complete`, {
      method: "POST",
      body: {
        sessionId: flow.sessionId,
        callbackUrlOrCode,
        activate: true,
      },
    });
    if (typeof data.active === "string") state.activeEngine = data.active;
    if (Array.isArray(data.engines)) state.engines = data.engines;
    if (state.engineAuthRequired?.engineId === flow.engineId) {
      state.engineAuthRequired = null;
      renderEngineAuthBanner();
    }
    closeEngineAuthModal(false);
    renderEngines();
    updateSidebarEnginePill();
    updateTopbar();
    showToast(`${data.engine?.name || flow.engineId} connecté et activé !`, "positive");
  } catch (err) {
    if (!state.engineAuthModal) return;
    flow.busy = false;
    flow.error = err.message || "Validation OAuth impossible.";
    renderEngineAuthModal();
  }
}

function renderEngines() {
  const grid = $("engines-grid");
  if (!grid) return;

  if (state.engines.length === 0) {
    grid.innerHTML = `<div class="empty-box" style="grid-column:1/-1">Aucun moteur ACP détecté.</div>`;
    return;
  }

  grid.innerHTML = state.engines
    .map((e) => {
      const isActive = e.id === state.activeEngine;
      const isInstalling = Boolean(e.installing || state.installingEngines.has(e.id));
      const canActivate = Boolean(e.installed || e.id === "agy");
      const canInstall = Boolean(!e.installed && e.installable);
      const needsAuth = Boolean(canActivate && !e.hasCredentials);
      const showCredSection = Boolean(e.envKeyName || e.hasCredentials || e.id !== "agy");
      const isCredOpen = state.openEngineCreds.has(e.id);
      const envLabel = e.envKeyName || "Clé API";

      const installBadge = isInstalling
        ? `<span class="pill-badge accent"><span class="spinner-inline"></span> Installation…</span>`
        : !e.installed
        ? `<span class="pill-badge">Non installé</span>`
        : "";

      const credBadge = e.hasCredentials
        ? `<span class="pill-badge positive" title="Authentification configurée sur ta VM">${
            e.authMethod === "oauth"
              ? escapeHtml(e.credentialHint || "Connecté ✓")
              : `Clé · ${escapeHtml(e.credentialHint || "configurée")}`
          }</span>`
        : needsAuth
        ? `<span class="pill-badge warn">Connexion requise</span>`
        : "";

      const credDetailsHtml = showCredSection
        ? `<details class="engine-cred-details" data-engine-cred-details="${escapeHtml(e.id)}" ${isCredOpen ? "open" : ""}>` +
            `<summary>${e.hasCredentials ? `Connexion · ${escapeHtml(e.credentialHint || "Configurée")}` : `Clé API (${escapeHtml(envLabel)})`}</summary>` +
            `<div class="engine-cred-body">` +
              (e.hasCredentials
                ? `<div class="engine-cred-hint-row">` +
                    `<span>Actif : <code>${escapeHtml(e.credentialHint || "••••")}</code></span>` +
                    `<button type="button" class="btn btn-danger btn-sm" data-delete-engine-cred="${escapeHtml(e.id)}">Déconnecter</button>` +
                  `</div>`
                : `<p class="muted small" style="margin:0">Stockée chiffrée (AES-256-GCM) sur ta VM, jamais exposée en clair.</p>`) +
              (e.envKeyName
                ? `<form class="engine-cred-form" data-engine-cred-form="${escapeHtml(e.id)}" autocomplete="off">` +
                    `<input type="password" name="apiKey" placeholder="Coller ${escapeHtml(envLabel)}…" autocomplete="off" spellcheck="false" required />` +
                    `<button type="submit" class="btn btn-secondary btn-sm">Enregistrer</button>` +
                  `</form>`
                : "") +
            `</div>` +
          `</details>`
        : "";

      let primaryBtnHtml = "";
      if (canInstall) {
        primaryBtnHtml =
          `<button type="button" class="btn btn-seal btn-sm btn-block" data-install-engine="${escapeHtml(e.id)}" ${isInstalling ? "disabled" : ""}>` +
            (isInstalling
              ? `<span class="spinner-inline"></span><span>Installation sur ma VM…</span>`
              : `Installer sur ma VM`) +
          `</button>`;
      } else if (needsAuth) {
        primaryBtnHtml =
          `<button type="button" class="btn btn-primary btn-sm btn-block" data-connect-engine="${escapeHtml(e.id)}" ${isInstalling ? "disabled" : ""}>` +
            `Connecter ${escapeHtml(e.name)}` +
          `</button>`;
      } else {
        primaryBtnHtml =
          `<button type="button" class="btn ${isActive ? "btn-positive" : "btn-primary"} btn-sm btn-block" data-select-engine="${escapeHtml(e.id)}" ${isActive || !canActivate || isInstalling ? "disabled" : ""}>` +
            `${isActive ? "Moteur actif" : canActivate ? "Activer ce moteur" : "Binaire absent sur la VM"}` +
          `</button>`;
      }

      return (
        `<article class="engine-card ${isActive && e.hasCredentials ? "active" : ""}">` +
          `<div class="card-head">` +
            `<div>` +
              `<h3>${escapeHtml(e.name)}</h3>` +
              `<div class="row-xs" style="margin-top:4px;flex-wrap:wrap">` +
                (isActive && e.hasCredentials ? `<span class="pill-badge positive">Actif ✓</span>` : "") +
                installBadge +
                credBadge +
              `</div>` +
            `</div>` +
          `</div>` +
          `<p class="connector-desc">${escapeHtml(e.description || "")}</p>` +
          credDetailsHtml +
          `<div class="engine-actions">${primaryBtnHtml}</div>` +
        `</article>`
      );
    })
    .join("");
}

// ============================================================================
// Sovereign Web Push (VAPID) & Browser Permissions Card
// ============================================================================

function urlBase64ToUint8Array(base64String) {
  const padding = "=".repeat((4 - (base64String.length % 4)) % 4);
  const base64 = (base64String + padding).replace(/-/g, "+").replace(/_/g, "/");
  const rawData = atob(base64);
  const outputArray = new Uint8Array(rawData.length);
  for (let i = 0; i < rawData.length; i++) {
    outputArray[i] = rawData.charCodeAt(i);
  }
  return outputArray;
}

async function getExistingPushSubscription() {
  if (!("serviceWorker" in navigator) || !("PushManager" in window)) return null;
  try {
    const reg = await navigator.serviceWorker.getRegistration("/app/");
    if (!reg) return null;
    return await reg.pushManager.getSubscription();
  } catch {
    return null;
  }
}

function updatePermissionsServerSummary() {
  const el = $("perm-server-summary");
  if (!el) return;
  const p = state.health?.push;
  if (!p) {
    el.textContent = "";
    return;
  }
  const parts = [];
  if (typeof p.webSubscriptions === "number") {
    parts.push(`${p.webSubscriptions} navigateur${p.webSubscriptions > 1 ? "s" : ""} Web Push`);
  }
  if (typeof p.registeredDevices === "number") {
    parts.push(`${p.registeredDevices} mobile${p.registeredDevices > 1 ? "s" : ""}`);
  }
  if (p.relayConfigured) parts.push("Relais E2EE actif");
  el.textContent = parts.length > 0 ? `VM : ${parts.join(" · ")}` : "";
}

async function refreshPermissionsUi() {
  const notifBadge = $("perm-notif-badge");
  const pushBadge = $("perm-push-badge");
  const pushSubtext = $("perm-push-subtext");
  const micBadge = $("perm-mic-badge");
  const micBtn = $("btn-request-mic");
  const enableBtn = $("btn-enable-web-push");
  const disableBtn = $("btn-disable-web-push");

  if (!notifBadge || !pushBadge || !micBadge) return;

  // 1. Browser Notification.permission
  if (!("Notification" in window)) {
    notifBadge.className = "pill-badge err";
    notifBadge.textContent = "Non supportées";
  } else {
    const perm = Notification.permission;
    if (perm === "granted") {
      notifBadge.className = "pill-badge positive";
      notifBadge.textContent = "Accordée";
    } else if (perm === "denied") {
      notifBadge.className = "pill-badge err";
      notifBadge.textContent = "Bloquée";
    } else {
      notifBadge.className = "pill-badge accent";
      notifBadge.textContent = "Non demandée";
    }
  }

  // 2. Microphone permission (navigator.permissions)
  if (navigator.permissions?.query) {
    try {
      const status = await navigator.permissions.query({ name: "microphone" });
      state.micPermission = status.state;
      if (!state.micPermissionBound) {
        state.micPermissionBound = true;
        status.onchange = () => void refreshPermissionsUi();
      }
    } catch {
      state.micPermission = "unsupported";
    }
  } else {
    state.micPermission = "unsupported";
  }

  if (state.micPermission === "granted") {
    micBadge.className = "pill-badge positive";
    micBadge.textContent = "Accordée";
    micBtn?.classList.add("hidden");
  } else if (state.micPermission === "denied") {
    micBadge.className = "pill-badge err";
    micBadge.textContent = "Bloquée";
    micBtn?.classList.add("hidden");
  } else if (state.micPermission === "prompt") {
    micBadge.className = "pill-badge accent";
    micBadge.textContent = "Non demandée";
    micBtn?.classList.toggle("hidden", !navigator.mediaDevices?.getUserMedia);
  } else {
    micBadge.className = "pill-badge";
    micBadge.textContent = "À la demande";
    micBtn?.classList.toggle("hidden", !navigator.mediaDevices?.getUserMedia);
  }

  // 3. Web Push VAPID Subscription state
  const pushSupported =
    window.isSecureContext &&
    "serviceWorker" in navigator &&
    "PushManager" in window &&
    "Notification" in window;

  if (!pushSupported) {
    state.webPushSubscribed = false;
    state.webPushEndpoint = "";
    pushBadge.className = "pill-badge";
    pushBadge.textContent = window.isSecureContext ? "Non supporté" : "HTTPS requis";
    if (pushSubtext) {
      pushSubtext.textContent = window.isSecureContext
        ? "Ce navigateur ne prend pas en charge l'API PushManager (sur iOS, ajoute Ruzu à l'écran d'accueil)."
        : "Ouvre Ruzu en HTTPS (ou localhost) pour activer les notifications Web Push VAPID.";
    }
    enableBtn?.classList.remove("hidden");
    disableBtn?.classList.add("hidden");
  } else {
    const sub = await getExistingPushSubscription();
    state.webPushSubscribed = Boolean(sub);
    state.webPushEndpoint = sub?.endpoint || "";
    if (sub) {
      pushBadge.className = "pill-badge positive";
      pushBadge.textContent = "Actif (VAPID)";
      if (pushSubtext) {
        pushSubtext.textContent = "Abonnement Web Push chiffré RFC 8291 enregistré sur ta VM.";
      }
      if (enableBtn) enableBtn.textContent = "Resynchroniser le push";
      disableBtn?.classList.remove("hidden");
    } else {
      pushBadge.className = "pill-badge";
      pushBadge.textContent = "Inactif";
      if (pushSubtext) {
        pushSubtext.textContent = "Notifications chiffrées RFC 8291 livrées même onglet fermé.";
      }
      if (enableBtn) enableBtn.textContent = "Activer les notifications push";
      disableBtn?.classList.add("hidden");
    }
  }

  updatePermissionsServerSummary();
}

async function enableWebPush() {
  if (!window.isSecureContext || !("serviceWorker" in navigator) || !("PushManager" in window) || !("Notification" in window)) {
    showToast("Web Push exige HTTPS (ou localhost) et un navigateur compatible PWA.", "err");
    return;
  }

  const btn = $("btn-enable-web-push");
  if (btn) btn.disabled = true;
  try {
    const permission = await Notification.requestPermission();
    if (permission !== "granted") {
      await refreshPermissionsUi();
      showToast(
        permission === "denied"
          ? "Notifications bloquées dans les réglages du navigateur."
          : "Permission de notification non accordée.",
        "err"
      );
      return;
    }

    const reg = await navigator.serviceWorker.register("/app/sw.js", { scope: "/app/" });
    const readyReg = (await navigator.serviceWorker.ready) || reg;
    const vapid = await apiFetch("/api/push/web/vapid-key");
    if (!vapid?.publicKey) {
      throw new Error("Clé publique VAPID introuvable sur la VM.");
    }
    const applicationServerKey = urlBase64ToUint8Array(vapid.publicKey);

    let sub = await readyReg.pushManager.getSubscription();
    if (!sub) {
      sub = await readyReg.pushManager.subscribe({
        userVisibleOnly: true,
        applicationServerKey,
      });
    } else {
      // Re-subscribe cleanly if VAPID key rotated on the VM
      try {
        const existingKey = sub.options?.applicationServerKey
          ? new Uint8Array(sub.options.applicationServerKey)
          : null;
        const mismatch =
          existingKey &&
          (existingKey.length !== applicationServerKey.length ||
            existingKey.some((b, idx) => b !== applicationServerKey[idx]));
        if (mismatch) {
          await sub.unsubscribe();
          sub = await readyReg.pushManager.subscribe({
            userVisibleOnly: true,
            applicationServerKey,
          });
        }
      } catch {
        // Keep existing valid subscription
      }
    }

    const subJson = sub.toJSON();
    if (!subJson?.endpoint || !subJson?.keys?.p256dh || !subJson?.keys?.auth) {
      throw new Error("Abonnement Web Push incomplet (clés p256dh/auth manquantes).");
    }

    await apiFetch("/api/push/web/subscribe", {
      method: "POST",
      body: {
        endpoint: subJson.endpoint,
        keys: {
          p256dh: subJson.keys.p256dh,
          auth: subJson.keys.auth,
        },
      },
    });

    await Promise.all([refreshPermissionsUi(), loadHealth()]);
    showToast("Notifications Web Push activées sur cet appareil.", "positive");
  } catch (err) {
    showToast(`Web Push : ${err.message}`, "err");
  } finally {
    if (btn) btn.disabled = false;
  }
}

async function disableWebPush() {
  const btn = $("btn-disable-web-push");
  if (btn) btn.disabled = true;
  try {
    const sub = await getExistingPushSubscription();
    if (sub) {
      await apiFetch("/api/push/web/subscribe", {
        method: "DELETE",
        body: { endpoint: sub.endpoint },
      }).catch(() => {});
      await sub.unsubscribe().catch(() => {});
    }
    await Promise.all([refreshPermissionsUi(), loadHealth()]);
    showToast("Notifications Web Push désactivées sur cet appareil.");
  } catch (err) {
    showToast(err.message, "err");
  } finally {
    if (btn) btn.disabled = false;
  }
}

async function sendTestPushNotification() {
  const btn = $("btn-test-push");
  if (btn) btn.disabled = true;
  try {
    const res = await apiFetch("/api/push/test", { method: "POST" });
    const sent = res?.sent || {};
    const web = Number(sent.web || 0);
    const mobile = Number(sent.fcm || 0) + Number(sent.apns || 0);
    const tg = Number(sent.telegram || 0);
    const wh = Number(sent.webhook || 0);
    const total = web + mobile + tg + wh;
    if (total === 0) {
      showToast("Test envoyé, mais aucun appareil ou canal externe n'est abonné.", "default");
    } else {
      const summary = [
        web > 0 ? `Web: ${web}` : null,
        mobile > 0 ? `Mobile: ${mobile}` : null,
        tg > 0 ? `Telegram: ${tg}` : null,
        wh > 0 ? `Webhook: ${wh}` : null,
      ]
        .filter(Boolean)
        .join(" · ");
      showToast(`Notification test envoyée (${summary}).`, "positive");
    }
  } catch (err) {
    showToast(`Test notification : ${err.message}`, "err");
  } finally {
    if (btn) btn.disabled = false;
  }
}

async function requestMicPermission() {
  if (!navigator.mediaDevices?.getUserMedia) {
    showToast("L'accès au microphone n'est pas disponible dans ce navigateur.", "err");
    return;
  }
  try {
    const stream = await navigator.mediaDevices.getUserMedia({ audio: true });
    stream.getTracks().forEach((t) => t.stop());
    await refreshPermissionsUi();
    showToast("Microphone autorisé pour la dictée vocale.", "positive");
  } catch (err) {
    await refreshPermissionsUi();
    showToast(`Microphone refusé : ${err.message || "permission refusée"}`, "err");
  }
}

function renderHealthCards() {
  const h = state.health;
  const isReady = Boolean(state.wsState === "connected" && h?.acpReady);
  const isOnline = state.wsState === "connected";

  const sumDot = $("server-summary-dot");
  const sumHost = $("server-summary-host");
  const sumText = $("server-summary-text");
  const sumBadge = $("server-summary-badge");
  if (sumHost) sumHost.textContent = location.host || "Serveur Ruzu";
  if (sumDot) sumDot.className = `status-dot ${isReady ? "ok" : isOnline ? "warn" : "err"}`;
  if (sumText) {
    sumText.textContent = isReady
      ? "Serveur connecté · Prêt"
      : isOnline
      ? "Serveur connecté · Initialisation…"
      : "Reconnexion au serveur…";
  }
  if (sumBadge) {
    sumBadge.textContent = isReady ? "Prêt" : isOnline ? "Initialisation…" : "Hors ligne";
    sumBadge.className = `pill-badge ${isReady ? "positive" : isOnline ? "accent" : "err"}`;
  }

  const grid = $("health-grid");
  if (!grid) return;
  const pushParts = [];
  if (h?.push?.apnsConfigured) pushParts.push("APNs");
  if (h?.push?.fcmConfigured) pushParts.push("FCM");
  if (h?.push?.relayConfigured) pushParts.push("Relais E2EE");
  if (h?.push?.webPushConfigured) {
    const n = typeof h?.push?.webSubscriptions === "number" ? ` (${h.push.webSubscriptions})` : "";
    pushParts.push(`Web Push${n}`);
  }

  const items = [
    {
      dot: h?.acpReady ? "ok" : "warn",
      label: "Assistant ACP",
      val: h?.acpReady ? "Prêt" : "Initialisation…",
    },
    {
      dot: h?.browserReady ? "ok" : "err",
      label: "Navigateur Chrome",
      val: h?.browserReady ? "Prêt" : "Hors ligne",
    },
    {
      dot: state.wsState === "connected" ? "ok" : "warn",
      label: "Flux temps réel",
      val: state.wsState === "connected" ? "WebSocket actif" : "Reconnexion…",
    },
    {
      dot: pushParts.length ? "ok" : "warn",
      label: "Notifications Push",
      val: pushParts.length ? pushParts.join(" + ") : "WebSocket local",
    },
    {
      dot: "ok",
      label: "Mode d'accès",
      val: h?.authMode === "token" ? "Jeton Bearer" : "Tailscale / Privé",
    },
  ];

  grid.innerHTML = items
    .map(
      (it) =>
        `<div class="health-pill">` +
          `<span class="status-dot ${it.dot}"></span>` +
          `<div><div class="muted small">${escapeHtml(it.label)}</div><strong>${escapeHtml(it.val)}</strong></div>` +
        `</div>`
    )
    .join("");

  const sessionInfo = $("session-auth-info");
  if (sessionInfo) {
    sessionInfo.textContent = state.token
      ? "Jeton Bearer conservé uniquement dans sessionStorage (effacé à la fermeture de l'onglet)."
      : "Accès direct via réseau privé Tailscale (aucun jeton requis).";
  }
}

function renderPairedDevices() {
  const container = $("paired-devices-list");
  if (!container) return;
  if (state.pairedDevices.length === 0) {
    container.innerHTML = `<p class="muted small" style="margin:0">Aucun appareil mobile appairé via QR code.</p>`;
    return;
  }
  container.innerHTML = state.pairedDevices
    .map(
      (d) =>
        `<div class="device-row">` +
          `<div>` +
            `<strong>${escapeHtml(d.name)}</strong>` +
            `<div class="muted small">${escapeHtml(d.platform || "Mobile")} · Vu le ${escapeHtml(formatDateTime(d.lastSeenAt))}</div>` +
          `</div>` +
          `<button type="button" class="btn btn-danger btn-sm" data-revoke-device="${escapeHtml(d.id)}">Révoquer</button>` +
        `</div>`
    )
    .join("");
}

function applyTheme(theme) {
  const clean = theme === "paper" ? "paper" : "matsu";
  document.documentElement.setAttribute("data-theme", clean);
  localStorage.setItem(THEME_KEY, clean);
  const metaTheme = document.querySelector('meta[name="theme-color"]');
  if (metaTheme) metaTheme.setAttribute("content", clean === "paper" ? "#FBFBFA" : "#101A12");
  $("theme-segmented")?.querySelectorAll(".seg-btn").forEach((b) => {
    b.classList.toggle("active", b.dataset.themeChoice === clean);
  });
}

// ============================================================================
// Global Event Delegation & Wiring
// ============================================================================

function bindEvents() {
  // Auth form
  $("auth-toggle-vis").addEventListener("click", () => {
    const inp = $("auth-token-input");
    inp.type = inp.type === "password" ? "text" : "password";
  });

  $("auth-form").addEventListener("submit", async (e) => {
    e.preventDefault();
    const candidate = $("auth-token-input").value.trim();
    if (!candidate) return;
    const btn = $("auth-submit-btn");
    const errEl = $("auth-error");
    btn.disabled = true;
    errEl.classList.add("hidden");

    state.token = candidate;
    try {
      await apiFetch("/api/messages?threadId=main", { allowUnauthorized: true });
      sessionStorage.setItem(TOKEN_KEY, candidate);
      $("auth-token-input").value = "";
      await enterApp();
    } catch {
      state.token = "";
      errEl.textContent = "Jeton refusé par ta VM. Vérifie ton AGY_DOTS_TOKEN ou un jeton d'appareil appairé.";
      errEl.classList.remove("hidden");
    } finally {
      btn.disabled = false;
    }
  });

  // Sidebar & Navigation
  $("btn-menu-toggle").addEventListener("click", toggleSidebar);
  $("btn-sidebar-close").addEventListener("click", closeMobileSidebar);
  $("sidebar-backdrop").addEventListener("click", closeMobileSidebar);
  $("sidebar-engine-pill").addEventListener("click", () => navigateTo("settings"));

  document.querySelectorAll(".nav-item").forEach((btn) => {
    btn.addEventListener("click", () => navigateTo(btn.dataset.nav));
  });

  window.addEventListener("hashchange", () => {
    void handleDeepLink(location.hash, { skipHash: true });
  });

  if ("serviceWorker" in navigator) {
    navigator.serviceWorker.addEventListener("message", (event) => {
      const msg = event.data;
      if (msg && msg.type === "ruzu:deeplink") {
        void handleDeepLink(msg);
      }
    });
  }

  // Threads sidebar controls & cross-thread search
  $("btn-new-thread").addEventListener("click", () => openThreadModal(null));
  $("btn-toggle-archived").addEventListener("click", () => {
    state.showArchivedThreads = !state.showArchivedThreads;
    $("btn-toggle-archived").classList.toggle("active", state.showArchivedThreads);
    renderThreadsList();
  });

  $("sidebar-msg-search")?.addEventListener("input", (e) => {
    const val = e.target.value;
    $("btn-clear-sidebar-search")?.classList.toggle("hidden", !val.trim());
    if (state.sidebarSearchTimer) clearTimeout(state.sidebarSearchTimer);
    if (!val.trim()) {
      void searchMessagesCrossThread("");
      return;
    }
    state.sidebarSearchTimer = setTimeout(() => {
      void searchMessagesCrossThread(val);
    }, 220);
  });

  $("sidebar-msg-search")?.addEventListener("keydown", (e) => {
    if (e.key === "Escape") {
      e.target.value = "";
      void searchMessagesCrossThread("");
    }
  });

  $("btn-clear-sidebar-search")?.addEventListener("click", () => {
    const inp = $("sidebar-msg-search");
    if (inp) {
      inp.value = "";
      inp.focus();
    }
    void searchMessagesCrossThread("");
  });

  $("sidebar-search-results")?.addEventListener("click", (e) => {
    const item = e.target.closest("[data-search-jump-thread]");
    if (!item) return;
    const tid = item.dataset.searchJumpThread;
    const mid = item.dataset.searchJumpMsg || "";
    void selectThread(tid, { highlightMessageId: mid || undefined });
  });

  // Active Sentinel 30-min sessions banner
  $("sentinel-sessions-banner")?.addEventListener("click", (e) => {
    const btn = e.target.closest("[data-revoke-sentinel-session]");
    if (!btn) return;
    void revokeSentinelSession(btn.dataset.revokeSentinelSession, btn);
  });

  // Engine auth recovery banner in Chat view
  $("engine-auth-banner")?.addEventListener("click", async (e) => {
    const connectBtn = e.target.closest("[data-banner-connect-engine]");
    if (connectBtn) {
      const id = connectBtn.dataset.bannerConnectEngine;
      await loadEngines();
      openEngineAuthModal(id);
      return;
    }
    const agyBtn = e.target.closest("[data-banner-fallback-agy]");
    if (agyBtn) {
      agyBtn.disabled = true;
      try {
        const data = await apiFetch("/api/engines/active", {
          method: "PATCH",
          body: { id: "agy" },
        });
        state.activeEngine = data?.active || "agy";
        if (Array.isArray(data?.engines)) state.engines = data.engines;
        state.engineAuthRequired = null;
        renderEngineAuthBanner();
        renderEngines();
        updateSidebarEnginePill();
        updateTopbar();
        showToast("Moteur AGY réactivé.", "positive");
      } catch (err) {
        agyBtn.disabled = false;
        showToast(err.message || "Impossible de revenir sur AGY.", "err");
      }
    }
  });

  // Guided Engine Auth modal
  $("btn-close-engine-auth-modal")?.addEventListener("click", () => closeEngineAuthModal(true));
  $("engine-auth-modal")?.addEventListener("click", (e) => {
    if (e.target === $("engine-auth-modal")) {
      closeEngineAuthModal(true);
      return;
    }
    const startBtn = e.target.closest("[data-modal-start-oauth]");
    if (startBtn) {
      void startEngineOAuthFlow(startBtn.dataset.modalStartOauth === "browser");
      return;
    }
    const cancelBtn = e.target.closest("[data-modal-cancel-oauth]");
    if (cancelBtn) {
      const id = state.engineAuthModal?.engineId;
      closeEngineAuthModal(true);
      if (id) openEngineAuthModal(id);
      return;
    }
    const openBrowserBtn = e.target.closest("[data-modal-open-live-browser]");
    if (openBrowserBtn) {
      hideEngineAuthModalKeepPolling();
      navigateTo("browser");
    }
  });

  // Non-blocking Live Browser auth progress bar
  $("browser-engine-auth-bar")?.addEventListener("click", (e) => {
    if (e.target.closest("[data-browser-auth-resume]")) {
      const id = state.engineAuthModal?.engineId;
      if (id) openEngineAuthModal(id);
      return;
    }
    if (e.target.closest("[data-browser-auth-cancel]")) {
      closeEngineAuthModal(true);
      showToast("Connexion annulée.");
    }
  });

  $("engine-auth-modal")?.addEventListener("submit", async (e) => {
    const completeForm = e.target.closest("#engine-auth-complete-form");
    if (completeForm) {
      e.preventDefault();
      const val = $("engine-auth-callback-input")?.value.trim() || "";
      if (val) void completeEngineOAuthFlow(val);
      return;
    }
    const apiKeyForm = e.target.closest("#engine-auth-apikey-form");
    if (apiKeyForm && state.engineAuthModal) {
      e.preventDefault();
      const flow = state.engineAuthModal;
      const key = $("engine-auth-apikey-input")?.value.trim() || "";
      if (!key) return;
      flow.busy = true;
      flow.error = "";
      renderEngineAuthModal();
      try {
        const data = await apiFetch(`/api/engines/${encodeURIComponent(flow.engineId)}/credentials`, {
          method: "POST",
          body: { apiKey: key, activate: true },
        });
        if (typeof data?.active === "string") state.activeEngine = data.active;
        if (Array.isArray(data?.engines)) state.engines = data.engines;
        else await loadEngines();
        if (state.engineAuthRequired?.engineId === flow.engineId) {
          state.engineAuthRequired = null;
          renderEngineAuthBanner();
        }
        closeEngineAuthModal(true);
        renderEngines();
        updateSidebarEnginePill();
        updateTopbar();
        showToast(`Clé API enregistrée (${data?.credentialHint || "chiffrée"}) et moteur activé.`, "positive");
      } catch (err) {
        if (!state.engineAuthModal) return;
        flow.busy = false;
        flow.error = err.message || "Clé API invalide.";
        renderEngineAuthModal();
      }
    }
  });

  $("threads-list").addEventListener("click", (e) => {
    const actBtn = e.target.closest("[data-thread-act]");
    if (actBtn) {
      e.stopPropagation();
      void handleThreadAction(actBtn.dataset.threadAct, actBtn.dataset.tid);
      return;
    }
    const row = e.target.closest("[data-select-thread]");
    if (row) {
      void selectThread(row.dataset.selectThread);
    }
  });

  $("threads-list").addEventListener("keydown", (e) => {
    if (e.key !== "Enter" && e.key !== " ") return;
    const row = e.target.closest("[data-select-thread]");
    if (row && e.target === row) {
      e.preventDefault();
      void selectThread(row.dataset.selectThread);
    }
  });

  // Thread modal
  $("btn-close-thread-modal").addEventListener("click", closeThreadModal);
  $("btn-cancel-thread-modal").addEventListener("click", closeThreadModal);
  $("thread-modal-form").addEventListener("submit", submitThreadModal);
  $("thread-kind-segmented").addEventListener("click", (e) => {
    const btn = e.target.closest("[data-tkind]");
    if (!btn) return;
    state.threadModalKind = btn.dataset.tkind;
    $("thread-kind-segmented").querySelectorAll(".seg-btn").forEach((b) => {
      b.classList.toggle("active", b === btn);
    });
    $("tm-goal-wrap").classList.toggle("hidden", state.threadModalKind !== "goal");
  });

  // Topbar controls
  $("btn-topbar-tts").addEventListener("click", () => {
    setAutoTts(!state.autoTts);
    showToast(state.autoTts ? "Mode Voix activé (lecture auto fr-FR)." : "Mode Voix désactivé.");
  });
  $("btn-reset-thread").addEventListener("click", () => {
    void handleThreadAction("reset", state.activeThreadId);
  });
  $("btn-pending-approval").addEventListener("click", () => {
    if (state.pendingApprovals.length > 0) {
      showApprovalModal(state.pendingApprovals[0]);
    }
  });

  // Chat messages delegated events
  $("chat-messages").addEventListener("click", async (e) => {
    const starter = e.target.closest("[data-prompt]");
    if (starter) {
      void sendMessage(starter.dataset.prompt);
      return;
    }
    const copyMsgBtn = e.target.closest("[data-copy-msg]");
    if (copyMsgBtn) {
      const id = copyMsgBtn.dataset.copyMsg;
      const msg = (state.messagesByThread.get(state.activeThreadId) || []).find((m) => String(m.id) === id);
      if (msg?.text) {
        await navigator.clipboard.writeText(msg.text).catch(() => {});
        copyMsgBtn.innerHTML = "<span>✓ Copié</span>";
        copyMsgBtn.classList.add("active");
        setTimeout(() => {
          copyMsgBtn.innerHTML = "<span>Copier</span>";
          copyMsgBtn.classList.remove("active");
        }, 1600);
      }
      return;
    }
    const speakBtn = e.target.closest("[data-speak-msg]");
    if (speakBtn) {
      const id = speakBtn.dataset.speakMsg;
      const msg = (state.messagesByThread.get(state.activeThreadId) || []).find((m) => String(m.id) === id);
      if (msg?.text) speakMessage(msg.id, msg.text);
      return;
    }
    const copyCodeBtn = e.target.closest("[data-copy-code]");
    if (copyCodeBtn) {
      const pre = copyCodeBtn.closest(".md-code-block")?.querySelector("pre code");
      if (pre) {
        await navigator.clipboard.writeText(pre.textContent || "").catch(() => {});
        copyCodeBtn.textContent = "Copié ✓";
        setTimeout(() => {
          copyCodeBtn.textContent = "Copier";
        }, 1400);
      }
      return;
    }
    if (e.target.closest("[data-open-browser]")) {
      navigateTo("browser");
      return;
    }
    if (e.target.closest("[data-refresh-browser-preview]")) {
      void fetchBrowserPreviewOnce();
      return;
    }
    const dlArt = e.target.closest("[data-download-artifact]");
    if (dlArt) {
      void downloadArtifactById(dlArt.dataset.downloadArtifact);
      return;
    }
    const prioBtn = e.target.closest("[data-prioritize-queue]");
    if (prioBtn) {
      void prioritizeQueuedMessage(prioBtn.dataset.prioritizeQueue);
      return;
    }
    const cancelQBtn = e.target.closest("[data-cancel-queue]");
    if (cancelQBtn) {
      void cancelQueuedMessage(cancelQBtn.dataset.cancelQueue);
    }
  });

  $("chat-messages").addEventListener(
    "toggle",
    (e) => {
      const tl = e.target.closest('[data-live-timeline="1"]');
      if (tl) {
        state.streamingTimelineOpen = Boolean(tl.open);
        return;
      }
      const th = e.target.closest('[data-streaming-thought="1"]');
      if (th) {
        state.streamingThoughtOpen = Boolean(th.open);
      }
    },
    true
  );

  // Scroll to bottom indicator
  const chatScroll = $("chat-scroll");
  chatScroll.addEventListener("scroll", () => {
    const farUp = chatScroll.scrollHeight - chatScroll.scrollTop - chatScroll.clientHeight > 260;
    $("btn-scroll-bottom").classList.toggle("hidden", !farUp);
  });
  $("btn-scroll-bottom").addEventListener("click", () => {
    chatScroll.scrollTo({ top: chatScroll.scrollHeight, behavior: "smooth" });
  });

  // Composer input, send, stop, image upload, paste, drag & drop, dictation
  const composerInput = $("composer-input");
  composerInput.addEventListener("input", autoResizeComposer);
  composerInput.addEventListener("keydown", (e) => {
    if (e.key === "Enter" && !e.shiftKey) {
      e.preventDefault();
      void sendMessage();
    }
  });
  composerInput.addEventListener("paste", (e) => {
    const items = e.clipboardData?.items;
    if (!items) return;
    const files = [];
    for (const item of items) {
      if (item.kind === "file" && item.type.startsWith("image/")) {
        const f = item.getAsFile();
        if (f) files.push(f);
      }
    }
    if (files.length > 0) addImageFiles(files);
  });

  $("btn-send-msg").addEventListener("click", () => void sendMessage());
  $("btn-attach-image").addEventListener("click", () => $("image-file-input").click());
  $("image-file-input").addEventListener("change", (e) => {
    addImageFiles(e.target.files);
    e.target.value = "";
  });
  $("composer-images").addEventListener("click", (e) => {
    const btn = e.target.closest("[data-remove-img]");
    if (!btn) return;
    state.pendingImages.splice(Number(btn.dataset.removeImg), 1);
    renderPendingImages();
    syncComposerState();
  });

  $("btn-voice-dictate").addEventListener("click", toggleDictation);
  $("btn-stop-dictation").addEventListener("click", stopDictation);

  const chatView = $("view-chat");
  chatView.addEventListener("dragover", (e) => {
    e.preventDefault();
    $("chat-dropzone").classList.remove("hidden");
  });
  chatView.addEventListener("dragleave", (e) => {
    if (!chatView.contains(e.relatedTarget)) {
      $("chat-dropzone").classList.add("hidden");
    }
  });
  chatView.addEventListener("drop", (e) => {
    e.preventDefault();
    $("chat-dropzone").classList.add("hidden");
    if (e.dataTransfer?.files?.length) addImageFiles(e.dataTransfer.files);
  });

  // Sentinel Modal delegated events
  $("sentinel-modal").addEventListener("click", (e) => {
    const choice = e.target.closest("[data-approval-choice]");
    if (choice) {
      void submitApprovalChoice(choice.dataset.approvalChoice);
      return;
    }
    if (e.target.closest("[data-approval-reject]")) {
      void submitApprovalReject();
      return;
    }
    if (e.target.closest("[data-approval-confirm-push]")) {
      void submitApprovalPushConfirm();
      return;
    }
    if (e.target.closest("[data-approval-gpm]")) {
      void submitApprovalGpm();
    }
  });

  $("sentinel-modal").addEventListener("submit", (e) => {
    e.preventDefault();
    if (e.target.id === "sentinel-otp-form") {
      const code = $("sentinel-otp-input")?.value || "";
      if (code.trim()) void submitApprovalOtp(code);
    } else if (e.target.id === "sentinel-creds-form") {
      const u = $("sentinel-cred-user")?.value || "";
      const p = $("sentinel-cred-pass")?.value || "";
      if (u && p) void submitApprovalCredentials(u, p);
    }
  });

  // Connectors & External Channels view delegated events
  $("btn-refresh-connectors").addEventListener("click", () => {
    void loadConnectors();
    void loadChannels();
  });

  $("view-connectors").addEventListener("change", async (e) => {
    const toggle = e.target.closest("[data-toggle-conn]");
    if (toggle) {
      const id = toggle.dataset.toggleConn;
      try {
        const data = await apiFetch(`/api/connectors/${encodeURIComponent(id)}`, {
          method: "PATCH",
          body: { enabled: toggle.checked },
        });
        if (Array.isArray(data?.connectors)) state.connectors = data.connectors;
        renderConnectors();
        updateNavBadges();
      } catch (err) {
        toggle.checked = !toggle.checked;
        showToast(err.message, "err");
      }
      return;
    }

    const chEnabled = e.target.closest("[data-channel-enabled]");
    if (chEnabled) {
      const id = chEnabled.dataset.channelEnabled;
      try {
        const data = await apiFetch(`/api/channels/${encodeURIComponent(id)}`, {
          method: "PATCH",
          body: { enabled: chEnabled.checked },
        });
        if (Array.isArray(data?.channels)) state.channels = data.channels;
        renderExternalChannels();
        updateNavBadges();
      } catch (err) {
        chEnabled.checked = !chEnabled.checked;
        showToast(err.message, "err");
      }
      return;
    }

    const chFw = e.target.closest("[data-channel-fw]");
    if (chFw) {
      const id = chFw.dataset.channelFw;
      try {
        const data = await apiFetch(`/api/channels/${encodeURIComponent(id)}`, {
          method: "PATCH",
          body: { forwardWatchers: chFw.checked },
        });
        if (Array.isArray(data?.channels)) state.channels = data.channels;
        renderExternalChannels();
        showToast("Transfert de la veille mis à jour.", "positive");
      } catch (err) {
        chFw.checked = !chFw.checked;
        showToast(err.message, "err");
      }
      return;
    }

    const chFs = e.target.closest("[data-channel-fs]");
    if (chFs) {
      const id = chFs.dataset.channelFs;
      try {
        const data = await apiFetch(`/api/channels/${encodeURIComponent(id)}`, {
          method: "PATCH",
          body: { forwardSentinel: chFs.checked },
        });
        if (Array.isArray(data?.channels)) state.channels = data.channels;
        renderExternalChannels();
        showToast("Transfert Sentinel mis à jour.", "positive");
      } catch (err) {
        chFs.checked = !chFs.checked;
        showToast(err.message, "err");
      }
    }
  });

  $("view-connectors").addEventListener("click", async (e) => {
    const autBtn = e.target.closest("[data-conn-autonomy]");
    if (autBtn) {
      const id = autBtn.dataset.connAutonomy;
      const autonomy = autBtn.dataset.autonomy;
      try {
        const data = await apiFetch(`/api/connectors/${encodeURIComponent(id)}`, {
          method: "PATCH",
          body: { autonomy },
        });
        if (Array.isArray(data?.connectors)) state.connectors = data.connectors;
        renderConnectors();
        showToast("Autonomie Sentinel mise à jour.", "positive");
      } catch (err) {
        showToast(err.message, "err");
      }
      return;
    }

    const discBtn = e.target.closest("[data-disconnect-conn]");
    if (discBtn) {
      const id = discBtn.dataset.disconnectConn;
      if (!confirm("Déconnecter ce connecteur ? Ses jetons chiffrés seront supprimés de la VM.")) return;
      try {
        const data = await apiFetch(`/api/connectors/${encodeURIComponent(id)}`, { method: "DELETE" });
        if (Array.isArray(data?.connectors)) state.connectors = data.connectors;
        renderConnectors();
        updateNavBadges();
        showToast("Connecteur déconnecté.", "positive");
      } catch (err) {
        showToast(err.message, "err");
      }
      return;
    }

    const refMcp = e.target.closest("[data-refresh-mcp]");
    if (refMcp) {
      const id = refMcp.dataset.refreshMcp;
      refMcp.disabled = true;
      try {
        const data = await apiFetch(`/api/connectors/remote-mcp/${encodeURIComponent(id)}/refresh`, {
          method: "POST",
        });
        if (Array.isArray(data?.connectors)) state.connectors = data.connectors;
        renderConnectors();
        showToast("Outils MCP actualisés.", "positive");
      } catch (err) {
        showToast(err.message, "err");
      } finally {
        refMcp.disabled = false;
      }
      return;
    }

    const mcpPresetBtn = e.target.closest("[data-mcp-preset]");
    if (mcpPresetBtn) {
      const p = state.remoteMcpPresets.find((x) => x.id === mcpPresetBtn.dataset.mcpPreset);
      if (p) {
        $("mcp-presets-row").querySelectorAll(".chip").forEach((c) => c.classList.toggle("active", c === mcpPresetBtn));
        $("mcp-name").value = p.id === "custom" ? "" : p.name;
        $("mcp-url").value = p.defaultUrl || "";
        const hintEl = $("mcp-preset-hint");
        if (p.authHint || p.description) {
          const docs = safeHref(p.docsUrl);
          hintEl.innerHTML =
            `${escapeHtml(`${p.description || ""}${p.authHint ? ` · ${p.authHint}` : ""}`.trim())}` +
            (docs ? ` · <a href="${escapeHtml(docs)}" target="_blank" rel="noopener noreferrer" class="link-muted">Documentation ↗</a>` : "");
          hintEl.classList.remove("hidden");
        } else {
          hintEl.classList.add("hidden");
        }
        if (p.id === "custom") $("mcp-name").focus();
        else $("mcp-token").focus();
      }
      return;
    }

    const emPresetBtn = e.target.closest("[data-email-preset]");
    if (emPresetBtn) {
      const p = state.emailPresets.find((x) => x.id === emPresetBtn.dataset.emailPreset);
      if (p) {
        $("email-preset-chips").querySelectorAll(".chip").forEach((c) => c.classList.toggle("active", c === emPresetBtn));
        $("em-imap-host").value = p.imapHost || "";
        $("em-imap-port").value = p.imapPort || 993;
        $("em-imap-secure").checked = p.imapSecure !== false;
        $("em-smtp-host").value = p.smtpHost || "";
        $("em-smtp-port").value = p.smtpPort || 465;
        $("em-smtp-secure").checked = p.smtpSecure !== false;
      }
      return;
    }

    if (e.target.closest("[data-open-email-cfg]")) {
      $("email-config-card").classList.remove("hidden");
      $("email-config-card").scrollIntoView({ behavior: "smooth", block: "nearest" });
      return;
    }
    if (e.target.closest("[data-open-google-cfg]")) {
      $("google-oauth-card").classList.remove("hidden");
      $("google-oauth-card").scrollIntoView({ behavior: "smooth", block: "nearest" });
      return;
    }

    const copyBtn = e.target.closest("[data-copy-text]");
    if (copyBtn) {
      const val = copyBtn.dataset.copyText || "";
      if (val) {
        await navigator.clipboard.writeText(val).catch(() => {});
        const prev = copyBtn.textContent;
        copyBtn.textContent = "Copié ✓";
        setTimeout(() => {
          copyBtn.textContent = prev;
        }, 1500);
        showToast("Copié dans le presse-papiers.", "positive");
      }
      return;
    }

    const regenBtn = e.target.closest("[data-regen-tg-code]");
    if (regenBtn) {
      const channelId = regenBtn.dataset.regenTgCode;
      regenBtn.disabled = true;
      try {
        const data = await apiFetch("/api/channels/telegram/pairing-code", {
          method: "POST",
          body: channelId ? { channelId } : {},
        });
        state.telegramPairing = {
          channelId: channelId || null,
          code: data?.pairingCode || "",
          expiresAt: data?.pairingExpiresAt || Date.now() + 10 * 60_000,
        };
        if (Array.isArray(data?.channels)) state.channels = data.channels;
        renderExternalChannels();
        showToast("Nouveau code d'appairage Zero-Trust généré.", "positive");
      } catch (err) {
        showToast(err.message, "err");
      } finally {
        regenBtn.disabled = false;
      }
      return;
    }

    const delChannelBtn = e.target.closest("[data-delete-channel]");
    if (delChannelBtn) {
      const id = delChannelBtn.dataset.deleteChannel;
      if (!confirm("Supprimer ce canal externe ? Ses jetons chiffrés seront effacés de ta VM.")) return;
      try {
        const data = await apiFetch(`/api/channels/${encodeURIComponent(id)}`, { method: "DELETE" });
        if (state.telegramPairing?.channelId === id) state.telegramPairing = null;
        if (Array.isArray(data?.channels)) state.channels = data.channels;
        else await loadChannels();
        renderExternalChannels();
        updateNavBadges();
        showToast("Canal externe supprimé.", "positive");
      } catch (err) {
        showToast(err.message, "err");
      }
    }
  });

  $("btn-close-email-cfg").addEventListener("click", () => $("email-config-card").classList.add("hidden"));
  $("btn-cancel-email-cfg").addEventListener("click", () => $("email-config-card").classList.add("hidden"));
  $("btn-close-google-cfg").addEventListener("click", () => $("google-oauth-card").classList.add("hidden"));

  $("email-config-form").addEventListener("submit", async (e) => {
    e.preventDefault();
    const btn = $("btn-save-email-cfg");
    btn.disabled = true;
    try {
      const data = await apiFetch("/api/connectors/email/configure", {
        method: "POST",
        body: {
          email: $("em-email").value.trim(),
          password: $("em-password").value,
          imapHost: $("em-imap-host").value.trim(),
          imapPort: Number($("em-imap-port").value) || 993,
          imapSecure: $("em-imap-secure").checked,
          smtpHost: $("em-smtp-host").value.trim(),
          smtpPort: Number($("em-smtp-port").value) || 465,
          smtpSecure: $("em-smtp-secure").checked,
        },
      });
      if (Array.isArray(data?.connectors)) state.connectors = data.connectors;
      $("em-password").value = "";
      $("email-config-card").classList.add("hidden");
      renderConnectors();
      updateNavBadges();
      showToast("Boîte email IMAP/SMTP connectée.", "positive");
    } catch (err) {
      showToast(err.message, "err");
    } finally {
      btn.disabled = false;
    }
  });

  $("btn-start-google-oauth").addEventListener("click", async () => {
    try {
      const data = await apiFetch("/api/connectors/google/start", {
        method: "POST",
        body: {
          clientId: $("g-client-id").value.trim() || undefined,
          clientSecret: $("g-client-secret").value.trim() || undefined,
        },
      });
      state.pendingGoogleOAuthState = data.state || "";
      $("google-code-form").classList.remove("hidden");
      const safeUrl = safeHref(data.authUrl);
      if (safeUrl) window.open(safeUrl, "_blank", "noopener,noreferrer");
      $("google-oauth-status").textContent = "Fenêtre Google ouverte. Si la redirection n'est pas automatique, colle le code ci-dessous.";
    } catch (err) {
      showToast(err.message, "err");
    }
  });

  $("google-code-form").addEventListener("submit", async (e) => {
    e.preventDefault();
    const code = $("g-oauth-code").value.trim();
    if (!code || !state.pendingGoogleOAuthState) return;
    try {
      const data = await apiFetch("/api/connectors/google/exchange", {
        method: "POST",
        body: { state: state.pendingGoogleOAuthState, code },
      });
      if (Array.isArray(data?.connectors)) state.connectors = data.connectors;
      $("g-oauth-code").value = "";
      $("google-oauth-card").classList.add("hidden");
      renderConnectors();
      updateNavBadges();
      showToast("Google Workspace connecté.", "positive");
    } catch (err) {
      showToast(err.message, "err");
    }
  });

  $("remote-mcp-form").addEventListener("submit", async (e) => {
    e.preventDefault();
    const btn = $("btn-add-mcp");
    btn.disabled = true;
    try {
      const data = await apiFetch("/api/connectors/remote-mcp", {
        method: "POST",
        body: {
          name: $("mcp-name").value.trim(),
          url: $("mcp-url").value.trim(),
          authToken: $("mcp-token").value.trim() || undefined,
          autonomy: $("mcp-autonomy").value,
        },
      });
      if (Array.isArray(data?.connectors)) state.connectors = data.connectors;
      $("mcp-name").value = "";
      $("mcp-url").value = "";
      $("mcp-token").value = "";
      renderConnectors();
      updateNavBadges();
      showToast("Serveur MCP connecté avec succès.", "positive");
    } catch (err) {
      showToast(err.message, "err");
    } finally {
      btn.disabled = false;
    }
  });

  // External Channels UI removed from Web Companion (kept null-safe for backward compatibility)
  $("btn-dismiss-webhook-secret")?.addEventListener("click", () => {
    state.webhookSecretReveal = null;
    renderWebhookSecretBanner();
  });

  $("btn-copy-wh-inbound")?.addEventListener("click", async () => {
    const val = $("wh-reveal-inbound")?.textContent || "";
    if (!val) return;
    await navigator.clipboard.writeText(val).catch(() => {});
    showToast("URL entrante copiée.", "positive");
  });

  $("btn-copy-wh-secret")?.addEventListener("click", async () => {
    const val = $("wh-reveal-secret")?.textContent || "";
    if (!val) return;
    await navigator.clipboard.writeText(val).catch(() => {});
    showToast("Secret HMAC copié.", "positive");
  });

  $("telegram-channel-form")?.addEventListener("submit", async (e) => {
    e.preventDefault();
  });

  $("webhook-channel-form")?.addEventListener("submit", async (e) => {
    e.preventDefault();
  });

  // Routines, Proactive Watchers & Quiet Hours events
  $("btn-refresh-routines").addEventListener("click", () => {
    void loadRoutines();
    void loadNotificationPreferences();
  });

  $("quiet-hours-form")?.addEventListener("submit", (e) => {
    e.preventDefault();
    void saveQuietHours();
  });
  $("qh-enabled")?.addEventListener("change", () => {
    void saveQuietHours();
  });
  $("btn-qh-detect-tz")?.addEventListener("click", () => {
    try {
      const tz = Intl.DateTimeFormat().resolvedOptions().timeZone;
      if (tz && $("qh-timezone")) {
        $("qh-timezone").value = tz;
        showToast(`Fuseau détecté : ${tz}`, "positive");
      }
    } catch {}
  });

  $("btn-close-routine-edit")?.addEventListener("click", closeRoutineEditModal);
  $("btn-cancel-routine-edit")?.addEventListener("click", closeRoutineEditModal);
  $("routine-edit-form")?.addEventListener("submit", submitRoutineEditModal);
  $("edit-routine-kind-segmented")?.addEventListener("click", (e) => {
    const btn = e.target.closest("[data-eround]");
    if (btn) setEditRoutineKind(btn.dataset.eround);
  });
  $("ert-cron-chips")?.addEventListener("click", (e) => {
    const chip = e.target.closest("[data-ecron]");
    if (chip && $("ert-cron")) $("ert-cron").value = chip.dataset.ecron;
  });

  $("routine-kind-segmented").addEventListener("click", (e) => {
    const btn = e.target.closest("[data-rkind]");
    if (btn) setRoutineFormKind(btn.dataset.rkind);
  });

  $("rt-cron-chips").addEventListener("click", (e) => {
    const chip = e.target.closest("[data-cron]");
    if (chip) $("rt-cron").value = chip.dataset.cron;
  });

  $("rt-delay-chips").addEventListener("click", (e) => {
    const chip = e.target.closest("[data-delay]");
    if (chip) applyDelayPreset(chip.dataset.delay);
  });

  $("routine-presets-grid").addEventListener("click", async (e) => {
    const btn = e.target.closest("[data-activate-preset]");
    if (!btn) return;
    const pid = btn.dataset.activatePreset;
    const preset =
      state.routinePresets.find((p) => p.id === pid) ||
      DEFAULT_ROUTINE_PRESETS.find((p) => p.id === pid);
    if (!preset) return;

    if (pid === "web_watcher") {
      setRoutineFormKind("watcher");
      $("rt-name").value = preset.name;
      $("rt-cron").value = preset.cron || "0 */4 * * *";
      $("rt-prompt").value = preset.prompt;
      $("rt-silent").checked = true;
      $("rt-prompt").scrollIntoView({ behavior: "smooth", block: "center" });
      $("rt-prompt").focus();
      showToast("Ajoute l'URL à surveiller puis clique sur Enregistrer.");
      return;
    }

    btn.disabled = true;
    try {
      await apiFetch("/api/routines", {
        method: "POST",
        body: {
          name: preset.name,
          kind: preset.kind || "watcher",
          cron: preset.cron || "*/15 * * * *",
          prompt: preset.prompt,
          notify_only_if_relevant: Boolean(preset.notifyOnlyIfRelevant),
          thread_id: state.activeThreadId || "main",
          enabled: true,
        },
      });
      await loadRoutines();
      showToast(`« ${preset.name} » activée.`, "positive");
    } catch (err) {
      showToast(err.message, "err");
    } finally {
      btn.disabled = false;
    }
  });

  $("routines-list").addEventListener("change", async (e) => {
    const toggle = e.target.closest("[data-toggle-routine]");
    if (!toggle) return;
    try {
      await apiFetch(`/api/routines/${encodeURIComponent(toggle.dataset.toggleRoutine)}`, {
        method: "PATCH",
        body: { enabled: toggle.checked },
      });
      await loadRoutines();
    } catch (err) {
      toggle.checked = !toggle.checked;
      showToast(err.message, "err");
    }
  });

  $("routines-list").addEventListener(
    "toggle",
    (e) => {
      const det = e.target.closest("[data-routine-runs-details]");
      if (!det) return;
      const rid = det.dataset.routineRunsDetails;
      if (det.open) {
        state.openRoutineRuns.add(rid);
        if (!state.routineRunsById.has(rid)) {
          void loadRoutineRuns(rid);
        }
      } else {
        state.openRoutineRuns.delete(rid);
      }
    },
    true
  );

  $("routines-list").addEventListener("click", async (e) => {
    const editBtn = e.target.closest("[data-edit-routine]");
    if (editBtn) {
      const routine = state.routines.find((r) => r.id === editBtn.dataset.editRoutine);
      if (routine) openRoutineEditModal(routine);
      return;
    }

    const snoozeBtn = e.target.closest("[data-snooze-routine]");
    if (snoozeBtn) {
      void snoozeRoutine(snoozeBtn.dataset.snoozeRoutine, snoozeBtn.dataset.snoozeMode, snoozeBtn);
      return;
    }

    const refreshRunsBtn = e.target.closest("[data-refresh-routine-runs]");
    if (refreshRunsBtn) {
      void loadRoutineRuns(refreshRunsBtn.dataset.refreshRoutineRuns);
      return;
    }

    const runBtn = e.target.closest("[data-run-routine]");
    if (runBtn) {
      const rid = runBtn.dataset.runRoutine;
      runBtn.disabled = true;
      try {
        const res = await apiFetch(`/api/routines/${encodeURIComponent(rid)}/run`, {
          method: "POST",
        });
        await loadRoutines();
        if (state.openRoutineRuns.has(rid)) {
          void loadRoutineRuns(rid);
        }
        showToast(res?.silent ? "Contrôle terminé : rien à signaler." : "Exécution terminée.", "positive");
      } catch (err) {
        showToast(err.message, "err");
      } finally {
        runBtn.disabled = false;
      }
      return;
    }
    const delBtn = e.target.closest("[data-delete-routine]");
    if (delBtn) {
      const rid = delBtn.dataset.deleteRoutine;
      if (!confirm("Supprimer cette routine / veille ?")) return;
      try {
        await apiFetch(`/api/routines/${encodeURIComponent(rid)}`, { method: "DELETE" });
        state.openRoutineRuns.delete(rid);
        state.routineRunsById.delete(rid);
        await loadRoutines();
        showToast("Supprimée.", "positive");
      } catch (err) {
        showToast(err.message, "err");
      }
    }
  });

  $("routine-create-form").addEventListener("submit", async (e) => {
    e.preventDefault();
    const btn = $("btn-create-routine");
    const kind = state.routineFormKind;
    const payload = {
      name: $("rt-name").value.trim(),
      kind,
      prompt: $("rt-prompt").value.trim(),
      thread_id: $("rt-thread").value || "main",
      enabled: true,
    };

    if (kind === "once") {
      const dtVal = $("rt-run-at").value;
      const ms = dtVal ? new Date(dtVal).getTime() : NaN;
      if (!Number.isFinite(ms)) {
        showToast("Choisis une date et une heure valides.", "err");
        return;
      }
      payload.run_at = ms;
      payload.notify_only_if_relevant = false;
    } else {
      payload.cron = $("rt-cron").value.trim();
      payload.notify_only_if_relevant = $("rt-silent").checked;
    }

    btn.disabled = true;
    try {
      await apiFetch("/api/routines", { method: "POST", body: payload });
      $("rt-name").value = "";
      $("rt-prompt").value = "";
      await loadRoutines();
      showToast(kind === "once" ? "Rappel ponctuel programmé." : "Veille / routine créée.", "positive");
    } catch (err) {
      showToast(err.message, "err");
    } finally {
      btn.disabled = false;
    }
  });

  // Memory v2, Profile & Audit Trail v2 events
  $("btn-refresh-memory").addEventListener("click", () => {
    void loadProfile();
    void loadMemories();
    void loadActivity();
  });

  $("memory-subtabs").addEventListener("click", (e) => {
    const btn = e.target.closest("[data-memtab]");
    if (!btn) return;
    setMemorySubTab(btn.dataset.memtab);
  });

  $("profile-form")?.addEventListener("submit", saveProfile);
  $("profile-tone-chips")?.addEventListener("click", (e) => {
    const chip = e.target.closest("[data-tone-preset]");
    if (chip && $("prof-tone")) {
      $("prof-tone").value = chip.dataset.tonePreset || "";
      $("prof-tone").focus();
    }
  });
  $("btn-prof-detect-tz")?.addEventListener("click", () => {
    try {
      const tz = Intl.DateTimeFormat().resolvedOptions().timeZone;
      if (tz && $("prof-timezone")) {
        $("prof-timezone").value = tz;
        showToast(`Fuseau détecté : ${tz}`, "positive");
      }
    } catch {}
  });

  $("memory-search-input")?.addEventListener("input", (e) => {
    const val = e.target.value;
    state.memorySearchQuery = val;
    $("btn-clear-memory-search")?.classList.toggle("hidden", !val.trim());
    if (state.memorySearchTimer) clearTimeout(state.memorySearchTimer);
    state.memorySearchTimer = setTimeout(() => {
      void loadMemories();
    }, 220);
  });

  $("btn-clear-memory-search")?.addEventListener("click", () => {
    const inp = $("memory-search-input");
    if (inp) {
      inp.value = "";
      inp.focus();
    }
    state.memorySearchQuery = "";
    $("btn-clear-memory-search")?.classList.add("hidden");
    void loadMemories();
  });

  $("btn-consolidate-memories")?.addEventListener("click", () => void consolidateMemories());
  $("btn-export-memories-json")?.addEventListener("click", () => void exportMemories("json"));
  $("btn-export-memories-md")?.addEventListener("click", () => void exportMemories("md"));
  $("btn-import-memories")?.addEventListener("click", () => $("memory-import-file")?.click());
  $("memory-import-file")?.addEventListener("change", (e) => {
    const file = e.target.files?.[0];
    if (file) void importMemoriesFromFile(file);
    e.target.value = "";
  });

  $("memory-filter-chips").addEventListener("click", (e) => {
    const chip = e.target.closest("[data-mcat]");
    if (!chip) return;
    state.memoryFilter = chip.dataset.mcat;
    $("memory-filter-chips").querySelectorAll(".chip").forEach((c) => c.classList.toggle("active", c === chip));
    void loadMemories();
  });

  $("memory-add-form").addEventListener("submit", async (e) => {
    e.preventDefault();
    const content = $("mem-content").value.trim();
    const category = $("mem-category").value;
    if (!content) return;
    try {
      const data = await apiFetch("/api/memories", {
        method: "POST",
        body: { content, category },
      });
      $("mem-content").value = "";
      if (state.memorySearchQuery.trim() || state.memoryFilter !== "all") {
        await loadMemories();
      } else if (Array.isArray(data?.memories)) {
        state.memories = data.memories;
        state.memoriesTotal = data.memories.length;
        renderMemories();
      } else {
        await loadMemories();
      }
      showToast("Souvenir enregistré.", "positive");
    } catch (err) {
      showToast(err.message, "err");
    }
  });

  $("memories-list").addEventListener("click", async (e) => {
    const pinBtn = e.target.closest("[data-pin-memory]");
    if (pinBtn) {
      const id = pinBtn.dataset.pinMemory;
      const nextPinned = pinBtn.dataset.pinned !== "1";
      pinBtn.disabled = true;
      try {
        const data = await apiFetch(`/api/memories/${encodeURIComponent(id)}`, {
          method: "PATCH",
          body: { pinned: nextPinned },
        });
        if (state.memorySearchQuery.trim() || state.memoryFilter !== "all") {
          await loadMemories();
        } else if (Array.isArray(data?.memories)) {
          state.memories = data.memories;
          state.memoriesTotal = data.memories.length;
          renderMemories();
        } else {
          await loadMemories();
        }
        showToast(nextPinned ? "Souvenir épinglé en priorité." : "Souvenir désépinglé.", "positive");
      } catch (err) {
        showToast(err.message, "err");
        pinBtn.disabled = false;
      }
      return;
    }

    const editBtn = e.target.closest("[data-edit-memory]");
    if (editBtn) {
      state.editingMemoryId = editBtn.dataset.editMemory;
      renderMemories();
      const ta = $("memories-list")?.querySelector("textarea[name='content']");
      if (ta) {
        ta.focus();
        ta.setSelectionRange(ta.value.length, ta.value.length);
      }
      return;
    }

    if (e.target.closest("[data-cancel-edit-memory]")) {
      state.editingMemoryId = null;
      renderMemories();
      return;
    }

    const btn = e.target.closest("[data-delete-memory]");
    if (!btn) return;
    const id = btn.dataset.deleteMemory;
    try {
      const data = await apiFetch(`/api/memories/${encodeURIComponent(id)}`, { method: "DELETE" });
      if (state.editingMemoryId === id) state.editingMemoryId = null;
      if (state.memorySearchQuery.trim() || state.memoryFilter !== "all") {
        await loadMemories();
      } else if (Array.isArray(data?.memories)) {
        state.memories = data.memories;
        state.memoriesTotal = data.memories.length;
        renderMemories();
      } else {
        await loadMemories();
      }
      showToast("Souvenir effacé.", "positive");
    } catch (err) {
      showToast(err.message, "err");
    }
  });

  $("memories-list").addEventListener("submit", async (e) => {
    const form = e.target.closest("[data-memory-edit-form]");
    if (!form) return;
    e.preventDefault();
    const id = form.dataset.memoryEditForm;
    const content = (form.querySelector('textarea[name="content"]')?.value || "").trim();
    const category = form.querySelector('select[name="category"]')?.value || "fact";
    const pinned = Boolean(form.querySelector('input[name="pinned"]')?.checked);
    if (!content) return;

    const submitBtn = form.querySelector('button[type="submit"]');
    if (submitBtn) submitBtn.disabled = true;
    try {
      const data = await apiFetch(`/api/memories/${encodeURIComponent(id)}`, {
        method: "PATCH",
        body: { content, category, pinned },
      });
      state.editingMemoryId = null;
      if (state.memorySearchQuery.trim() || state.memoryFilter !== "all") {
        await loadMemories();
      } else if (Array.isArray(data?.memories)) {
        state.memories = data.memories;
        state.memoriesTotal = data.memories.length;
        renderMemories();
      } else {
        await loadMemories();
      }
      showToast("Souvenir mis à jour.", "positive");
    } catch (err) {
      showToast(err.message, "err");
      if (submitBtn) submitBtn.disabled = false;
    }
  });

  // Audit Trail v2 search, filters, CSV export & thread jump
  $("activity-search-input")?.addEventListener("input", (e) => {
    const val = e.target.value;
    state.activitySearchQuery = val;
    $("btn-clear-activity-search")?.classList.toggle("hidden", !val.trim());
    if (state.activitySearchTimer) clearTimeout(state.activitySearchTimer);
    state.activitySearchTimer = setTimeout(() => {
      void loadActivity();
    }, 220);
  });

  $("btn-clear-activity-search")?.addEventListener("click", () => {
    const inp = $("activity-search-input");
    if (inp) {
      inp.value = "";
      inp.focus();
    }
    state.activitySearchQuery = "";
    $("btn-clear-activity-search")?.classList.add("hidden");
    void loadActivity();
  });

  $("activity-category-chips")?.addEventListener("click", (e) => {
    const chip = e.target.closest("[data-acat]");
    if (!chip) return;
    state.activityCategoryFilter = chip.dataset.acat;
    $("activity-category-chips").querySelectorAll(".chip").forEach((c) => c.classList.toggle("active", c === chip));
    void loadActivity();
  });

  $("activity-status-chips")?.addEventListener("click", (e) => {
    const chip = e.target.closest("[data-astatus]");
    if (!chip) return;
    state.activityStatusFilter = chip.dataset.astatus;
    $("activity-status-chips").querySelectorAll(".chip").forEach((c) => c.classList.toggle("active", c === chip));
    void loadActivity();
  });

  $("btn-export-activity-csv")?.addEventListener("click", () => void exportActivityCsv());

  $("activity-list")?.addEventListener("click", (e) => {
    const btn = e.target.closest("[data-jump-thread]");
    if (!btn) return;
    const tid = btn.dataset.jumpThread;
    if (tid) {
      void handleDeepLink(`#thread/${encodeURIComponent(tid)}`);
    }
  });

  // Files / Artifacts events
  $("btn-refresh-files").addEventListener("click", () => void loadArtifacts());
  $("files-thread-filter").addEventListener("change", (e) => {
    state.filesThreadFilter = e.target.value;
    void loadArtifacts();
  });

  $("artifacts-list").addEventListener("click", async (e) => {
    const dl = e.target.closest("[data-download-artifact]");
    if (dl) {
      void downloadArtifactById(dl.dataset.downloadArtifact);
      return;
    }
    const pv = e.target.closest("[data-preview-artifact]");
    if (pv) {
      void previewArtifactById(pv.dataset.previewArtifact);
      return;
    }
    const del = e.target.closest("[data-delete-artifact]");
    if (del) {
      if (!confirm("Supprimer ce fichier de la liste ?")) return;
      try {
        const data = await apiFetch(`/api/artifacts/${encodeURIComponent(del.dataset.deleteArtifact)}`, {
          method: "DELETE",
        });
        if (Array.isArray(data?.artifacts)) state.artifacts = data.artifacts;
        renderArtifacts();
        updateNavBadges();
        showToast("Fichier supprimé.", "positive");
      } catch (err) {
        showToast(err.message, "err");
      }
    }
  });

  $("btn-close-preview-modal").addEventListener("click", closePreviewModal);
  $("btn-preview-download").addEventListener("click", () => {
    if (state.previewArtifact) void downloadArtifactById(state.previewArtifact.id);
  });

  // Live Browser events
  $("btn-browser-connect").addEventListener("click", () => void ensureLiveBrowserLoaded(true));
  $("btn-browser-reload").addEventListener("click", () => {
    void ensureLiveBrowserLoaded(true);
    void loadBrowserTabs();
  });
  $("btn-browser-popout").addEventListener("click", async () => {
    await primeLiveBrowserCookie();
    window.open("/live-browser/", "_blank", "noopener,noreferrer");
  });
  $("btn-takeover-done").addEventListener("click", async () => {
    const btn = $("btn-takeover-done");
    btn.disabled = true;
    try {
      navigateTo("chat");
      await apiFetch("/api/takeover/done", {
        method: "POST",
        body: { threadId: state.activeThreadId },
      });
      showToast("Ruzu reprend la main.", "positive");
    } catch (err) {
      showToast(err.message, "err");
    } finally {
      btn.disabled = false;
    }
  });

  // Settings events
  $("settings-tabs")?.addEventListener("click", (e) => {
    const btn = e.target.closest("[data-stab]");
    if (!btn) return;
    setSettingsTab(btn.dataset.stab);
  });

  $("btn-refresh-settings")?.addEventListener("click", () => {
    void loadEngines();
    void loadHealth();
    void loadPairedDevices();
    void refreshPermissionsUi();
  });

  $("btn-enable-web-push")?.addEventListener("click", () => void enableWebPush());
  $("btn-disable-web-push")?.addEventListener("click", () => void disableWebPush());
  $("btn-test-push")?.addEventListener("click", () => void sendTestPushNotification());
  $("btn-request-mic")?.addEventListener("click", () => void requestMicPermission());

  $("engines-grid").addEventListener(
    "toggle",
    (e) => {
      const det = e.target.closest("[data-engine-cred-details]");
      if (!det) return;
      const id = det.dataset.engineCredDetails;
      if (det.open) state.openEngineCreds.add(id);
      else state.openEngineCreds.delete(id);
    },
    true
  );

  $("engines-grid").addEventListener("click", async (e) => {
    const installBtn = e.target.closest("[data-install-engine]");
    if (installBtn) {
      const id = installBtn.dataset.installEngine;
      state.installingEngines.add(id);
      renderEngines();
      showToast(`Installation de ${id} sur ta VM en cours…`);
      try {
        const data = await apiFetch(`/api/engines/${encodeURIComponent(id)}/install`, {
          method: "POST",
        });
        if (Array.isArray(data?.engines)) {
          state.engines = data.engines;
        } else {
          await loadEngines();
        }
        const updated = state.engines.find((eng) => eng.id === id);
        if (!updated?.installing) {
          state.installingEngines.delete(id);
        }
        renderEngines();
        updateSidebarEnginePill();
        if (updated?.installed) {
          showToast(`${updated.name} installé sur ta VM !`, "positive");
          if (!updated.hasCredentials) {
            openEngineAuthModal(updated.id);
          }
        } else if (data?.installing) {
          showToast(`Installation de ${id} lancée en arrière-plan…`, "positive");
        } else {
          showToast(`Installation de ${id} terminée.`, "positive");
        }
      } catch (err) {
        state.installingEngines.delete(id);
        renderEngines();
        showToast(`Installation échouée : ${err.message}`, "err");
      }
      return;
    }

    const connectBtn = e.target.closest("[data-connect-engine]");
    if (connectBtn) {
      openEngineAuthModal(connectBtn.dataset.connectEngine);
      return;
    }

    const delCredBtn = e.target.closest("[data-delete-engine-cred]");
    if (delCredBtn) {
      const id = delCredBtn.dataset.deleteEngineCred;
      if (!confirm("Déconnecter ce moteur et supprimer ses identifiants enregistrés ?")) return;
      delCredBtn.disabled = true;
      try {
        const data = await apiFetch(`/api/engines/${encodeURIComponent(id)}/credentials`, {
          method: "DELETE",
        });
        if (typeof data?.active === "string") state.activeEngine = data.active;
        if (Array.isArray(data?.engines)) state.engines = data.engines;
        else await loadEngines();
        renderEngines();
        updateSidebarEnginePill();
        updateTopbar();
        showToast("Moteur déconnecté.", "positive");
      } catch (err) {
        showToast(err.message, "err");
        renderEngines();
      }
      return;
    }

    const btn = e.target.closest("[data-select-engine]");
    if (!btn) return;
    const id = btn.dataset.selectEngine;
    btn.disabled = true;
    try {
      const data = await apiFetch("/api/engines/active", {
        method: "PATCH",
        body: { id },
      });
      state.activeEngine = data?.active || id;
      if (Array.isArray(data?.engines)) state.engines = data.engines;
      if (state.engineAuthRequired?.engineId === state.activeEngine) {
        state.engineAuthRequired = null;
        renderEngineAuthBanner();
      }
      renderEngines();
      updateSidebarEnginePill();
      updateTopbar();
      showToast(`Moteur ${state.activeEngine} activé.`, "positive");
    } catch (err) {
      if (err.status === 409 && err.data?.code === "AUTH_REQUIRED") {
        if (Array.isArray(err.data?.engines)) state.engines = err.data.engines;
        renderEngines();
        openEngineAuthModal(err.data.engineId || id);
        return;
      }
      showToast(err.message, "err");
      renderEngines();
    }
  });

  $("engines-grid").addEventListener("submit", async (e) => {
    const form = e.target.closest("[data-engine-cred-form]");
    if (!form) return;
    e.preventDefault();
    const id = form.dataset.engineCredForm;
    const input = form.querySelector('input[name="apiKey"]');
    const submitBtn = form.querySelector('button[type="submit"]');
    const apiKey = input?.value.trim() || "";
    if (!apiKey) return;
    if (submitBtn) submitBtn.disabled = true;
    try {
      const data = await apiFetch(`/api/engines/${encodeURIComponent(id)}/credentials`, {
        method: "POST",
        body: { apiKey, activate: true },
      });
      if (input) input.value = "";
      if (typeof data?.active === "string") state.activeEngine = data.active;
      if (Array.isArray(data?.engines)) state.engines = data.engines;
      else await loadEngines();
      renderEngines();
      updateSidebarEnginePill();
      updateTopbar();
      showToast(`Clé API enregistrée (${data?.credentialHint || "chiffrée"}).`, "positive");
    } catch (err) {
      showToast(err.message, "err");
    } finally {
      if (submitBtn) submitBtn.disabled = false;
    }
  });

  $("theme-segmented").addEventListener("click", (e) => {
    const btn = e.target.closest("[data-theme-choice]");
    if (btn) applyTheme(btn.dataset.themeChoice);
  });

  $("pref-auto-tts").addEventListener("change", (e) => {
    setAutoTts(e.target.checked);
  });

  $("paired-devices-list").addEventListener("click", async (e) => {
    const btn = e.target.closest("[data-revoke-device]");
    if (!btn) return;
    if (!confirm("Révoquer l'accès de cet appareil ?")) return;
    try {
      const data = await apiFetch(`/api/pair/devices/${encodeURIComponent(btn.dataset.revokeDevice)}`, {
        method: "DELETE",
      });
      if (Array.isArray(data?.devices)) state.pairedDevices = data.devices;
      renderPairedDevices();
      showToast("Appareil révoqué.", "positive");
    } catch (err) {
      showToast(err.message, "err");
    }
  });

  $("btn-logout").addEventListener("click", () => {
    stopSpeech();
    stopDictation();
    handleUnauthorized("");
    showToast("Déconnecté.");
  });

  // Keyboard Escape closes non-critical modals
  document.addEventListener("keydown", (e) => {
    if (e.key === "Escape") {
      if (!$("thread-modal").classList.contains("hidden")) closeThreadModal();
      if (!$("preview-modal").classList.contains("hidden")) closePreviewModal();
      if ($("routine-edit-modal") && !$("routine-edit-modal").classList.contains("hidden")) {
        closeRoutineEditModal();
      }
    }
  });

  window.addEventListener("beforeunload", () => {
    stopBrowserPreviewPolling();
    if (state.sentinelSessionsTimer) {
      clearInterval(state.sentinelSessionsTimer);
      state.sentinelSessionsTimer = null;
    }
  });
}

// ============================================================================
// Boot Sequence (Auto-enter on Tailscale or Stored sessionStorage Token)
// ============================================================================

async function enterApp() {
  $("boot-screen").classList.add("hidden");
  $("auth-gate").classList.add("hidden");
  $("app-shell").classList.remove("hidden");

  connectWs();

  await Promise.all([
    loadHealth(),
    loadThreads(),
    loadMessages(state.activeThreadId),
    loadEngines(),
    loadConnectors(),
    loadChannels(),
    loadRoutines(),
    loadNotificationPreferences(),
    loadSentinelSessions(),
    loadArtifacts(),
    fetchPendingApprovals(),
  ]);

  const initialTarget = state.pendingDeepLink || location.hash || location.search;
  state.pendingDeepLink = null;
  const handled = initialTarget ? await handleDeepLink(initialTarget) : false;
  if (location.search && handled) {
    history.replaceState(null, "", `/app/${location.hash || "#chat"}`);
  }
  if (!handled) {
    updateTopbar();
    syncComposerState();
  }
  void refreshPermissionsUi();
}

async function bootstrap() {
  applyTheme(localStorage.getItem(THEME_KEY) || "matsu");
  setAutoTts(state.autoTts);
  bindEvents();

  state.token = sessionStorage.getItem(TOKEN_KEY) || "";

  try {
    // Check /api/health + /api/messages (succeeds without token on Tailscale / open mode)
    const [healthRes, msgRes] = await Promise.all([
      fetch("/api/health", { headers: authHeaders(), cache: "no-store" }),
      fetch("/api/messages?threadId=main", { headers: authHeaders(), cache: "no-store" }),
    ]);

    if (healthRes.ok) {
      state.health = await healthRes.json().catch(() => null);
    }

    if (msgRes.ok) {
      const msgData = await msgRes.json().catch(() => ({ messages: [] }));
      state.messagesByThread.set("main", Array.isArray(msgData?.messages) ? msgData.messages : []);
      await enterApp();
      return;
    }

    // 401 -> Prompt once in Auth Gate
    state.authRequired = true;
    sessionStorage.removeItem(TOKEN_KEY);
    state.token = "";
    $("boot-screen").classList.add("hidden");
    $("auth-gate").classList.remove("hidden");
    setTimeout(() => $("auth-token-input")?.focus(), 50);
  } catch {
    $("boot-screen").classList.add("hidden");
    $("auth-gate").classList.remove("hidden");
    $("auth-error").textContent = "Impossible de joindre ta VM Ruzu pour le moment. Réessaie dans un instant.";
    $("auth-error").classList.remove("hidden");
  }
}

void bootstrap();
