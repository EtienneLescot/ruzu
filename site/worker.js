const ANDROID_ASSETLINKS = [
  {
    relation: ["delegate_permission/common.handle_all_urls"],
    target: {
      namespace: "android_app",
      package_name: "me.ruzu.app",
      sha256_cert_fingerprints: [
        "F6:C8:49:35:80:B3:88:BB:3F:54:04:88:7E:4E:08:CD:41:02:D2:5C:78:EB:0C:65:F7:F1:E6:3A:5F:F8:C7:02",
        "83:46:E7:DB:B9:5D:C8:30:EF:83:98:0F:EF:A2:C9:D3:8B:DF:45:D3:AA:32:E1:8C:8F:26:E8:86:FB:C3:6B:40",
      ],
    },
  },
];

const EMAIL_RE = /^[^\s@]+@[^\s@]+\.[^\s@]{2,}$/;
const VALID_PLATFORMS = new Set(["android", "ios", "both"]);
const VALID_PROVIDERS = new Set(["gemini", "claude", "chatgpt", "other"]);

function buildAppleAppSiteAssociation(env) {
  const rawTeam = typeof env?.APPLE_TEAM_ID === "string" ? env.APPLE_TEAM_ID.trim() : "";
  const teamId = /^[A-Z0-9]{10}$/.test(rawTeam) ? rawTeam : "M4LK7C6S84";
  return {
    applinks: {
      details: [
        {
          appIDs: [`${teamId}.me.ruzu.app`],
          components: [
            { "/": "/pair", comment: "Ruzu QR pairing" },
            { "/": "/open/*", comment: "Ruzu deep links (threads, approvals, browser, routines, settings, permissions)" },
            { "/": "/oauth-callback", comment: "Ruzu OAuth callback" },
            { "/": "/share", comment: "Ruzu share sheet" },
          ],
        },
      ],
    },
  };
}

function escapeHtml(value) {
  return String(value ?? "")
    .replace(/&/g, "&amp;")
    .replace(/</g, "&lt;")
    .replace(/>/g, "&gt;")
    .replace(/"/g, "&quot;")
    .replace(/'/g, "&#39;");
}

function sanitizeDeepLinkPath(raw) {
  return String(raw || "")
    .replace(/^\/+/, "")
    .replace(/[\r\n\0<>`"']/g, "")
    .slice(0, 240);
}

function detectRequestLang(request) {
  const accept = (request.headers.get("Accept-Language") || "").toLowerCase();
  const primary = accept.split(",")[0] || "";
  return primary.startsWith("fr") ? "fr" : "en";
}

function jsonResponse(payload, status = 200, extraHeaders = {}) {
  return new Response(JSON.stringify(payload), {
    status,
    headers: {
      "Content-Type": "application/json; charset=utf-8",
      "Cache-Control": "no-store",
      "X-Content-Type-Options": "nosniff",
      ...extraHeaders,
    },
  });
}

function constantTimeEqual(a, b) {
  const sa = String(a || "");
  const sb = String(b || "");
  if (sa.length !== sb.length || sa.length === 0) return false;
  let diff = 0;
  for (let i = 0; i < sa.length; i++) {
    diff |= sa.charCodeAt(i) ^ sb.charCodeAt(i);
  }
  return diff === 0;
}

async function listWaitlistEntries(kv) {
  const entries = [];
  let cursor;
  for (let page = 0; page < 20; page++) {
    const listed = await kv.list({ prefix: "lead:", limit: 1000, cursor });
    for (const key of listed.keys) {
      const raw = await kv.get(key.name);
      if (raw) {
        try {
          entries.push(JSON.parse(raw));
        } catch {
          // ignore corrupted record
        }
      }
    }
    if (listed.list_complete || !listed.cursor) break;
    cursor = listed.cursor;
  }
  entries.sort((a, b) => String(b.createdAt || "").localeCompare(String(a.createdAt || "")));
  return entries;
}

async function countWaitlistEntries(kv) {
  let total = 0;
  let cursor;
  for (let page = 0; page < 20; page++) {
    const listed = await kv.list({ prefix: "lead:", limit: 1000, cursor });
    total += listed.keys.length;
    if (listed.list_complete || !listed.cursor) break;
    cursor = listed.cursor;
  }
  return total;
}

async function handleWaitlistApi(request, env, url) {
  const kv = env?.RUZU_WAITLIST;
  const androidBetaUrl =
    (typeof env?.ANDROID_BETA_URL === "string" && env.ANDROID_BETA_URL.trim()) ||
    "https://play.google.com/apps/testing/me.ruzu.app";
  const androidGroupUrl =
    (typeof env?.ANDROID_GROUP_URL === "string" && env.ANDROID_GROUP_URL.trim()) || "";

  if (url.pathname === "/api/waitlist/count" && request.method === "GET") {
    const count = kv ? await countWaitlistEntries(kv) : 0;
    return jsonResponse({ ok: true, count, androidBetaUrl, androidGroupUrl });
  }

  if (url.pathname === "/api/waitlist/export" && request.method === "GET") {
    const adminToken = typeof env?.WAITLIST_ADMIN_TOKEN === "string" ? env.WAITLIST_ADMIN_TOKEN.trim() : "";
    const auth = request.headers.get("Authorization") || "";
    const provided = auth.startsWith("Bearer ") ? auth.slice(7).trim() : "";
    if (!adminToken || !constantTimeEqual(provided, adminToken)) {
      return jsonResponse({ ok: false, error: "unauthorized" }, 401);
    }
    if (!kv) {
      return jsonResponse({ ok: false, error: "storage_unavailable" }, 503);
    }
    const entries = await listWaitlistEntries(kv);
    if (url.searchParams.get("format") === "csv") {
      const header = "email,platform,provider,lang,source,createdAt";
      const rows = entries.map((e) =>
        [e.email, e.platform, e.provider, e.lang, e.source || "", e.createdAt || ""]
          .map((v) => `"${String(v ?? "").replace(/"/g, '""')}"`)
          .join(",")
      );
      return new Response([header, ...rows].join("\n"), {
        status: 200,
        headers: {
          "Content-Type": "text/csv; charset=utf-8",
          "Content-Disposition": 'attachment; filename="ruzu-waitlist.csv"',
          "Cache-Control": "no-store",
        },
      });
    }
    const androidEmails = entries
      .filter((e) => e.platform === "android" || e.platform === "both")
      .map((e) => e.email);
    const iosEmails = entries
      .filter((e) => e.platform === "ios" || e.platform === "both")
      .map((e) => e.email);
    return jsonResponse({
      ok: true,
      count: entries.length,
      androidEmails,
      iosEmails,
      entries,
    });
  }

  if (url.pathname === "/api/waitlist" && request.method === "POST") {
    let body;
    try {
      body = await request.json();
    } catch {
      return jsonResponse({ ok: false, error: "invalid_json" }, 400);
    }

    // Silent honeypot check for automated bots
    if (typeof body?.company === "string" && body.company.trim().length > 0) {
      return jsonResponse({ ok: true, alreadyJoined: false, androidBetaUrl, androidGroupUrl });
    }

    const email = String(body?.email || "").trim().toLowerCase().slice(0, 254);
    if (!EMAIL_RE.test(email)) {
      return jsonResponse({ ok: false, error: "invalid_email" }, 400);
    }

    const platform = VALID_PLATFORMS.has(body?.platform) ? body.platform : "android";
    const provider = VALID_PROVIDERS.has(body?.provider) ? body.provider : "gemini";
    const lang = body?.lang === "fr" || body?.lang === "en" ? body.lang : detectRequestLang(request);
    const source = String(body?.source || "ruzu.me").trim().slice(0, 64);

    if (!kv) {
      return jsonResponse({ ok: false, error: "storage_unavailable" }, 503);
    }

    // Lightweight per-IP rate limit (10 submissions / hour)
    const ip = request.headers.get("CF-Connecting-IP") || "unknown";
    const rlKey = `rl:${ip}`;
    const prevHits = Number((await kv.get(rlKey)) || "0");
    if (prevHits >= 10) {
      return jsonResponse({ ok: false, error: "rate_limited" }, 429);
    }
    await kv.put(rlKey, String(prevHits + 1), { expirationTtl: 3600 });

    const leadKey = `lead:${email}`;
    const existing = await kv.get(leadKey);
    const record = {
      email,
      platform,
      provider,
      lang,
      source,
      createdAt: existing ? JSON.parse(existing).createdAt : new Date().toISOString(),
      updatedAt: new Date().toISOString(),
    };
    await kv.put(leadKey, JSON.stringify(record));
    const count = await countWaitlistEntries(kv);

    return jsonResponse({
      ok: true,
      alreadyJoined: Boolean(existing),
      count,
      androidBetaUrl,
      androidGroupUrl,
    });
  }

  return jsonResponse({ ok: false, error: "not_found" }, 404);
}

function resolveFallbackRoute(url, lang) {
  const isFr = lang === "fr";
  const pathname = url.pathname.replace(/\/+$/, "") || "/";
  const search = url.search.replace(/[\r\n\0<>`"']/g, "").slice(0, 1024);

  if (pathname === "/pair") {
    return {
      title: isFr ? "Connecter ton Ruzu" : "Connect your Ruzu",
      subtitle: isFr
        ? "Ouvre ce lien sur ton téléphone avec l’app Ruzu pour finaliser l’appairage chiffré."
        : "Open this link on your phone with the Ruzu app to finish encrypted pairing.",
      badge: isFr ? "Appairage sécurisé" : "Secure pairing",
      deepLink: `ruzu://pair${search}`,
    };
  }

  if (pathname === "/oauth-callback") {
    return {
      title: isFr ? "Retour vers Ruzu" : "Return to Ruzu",
      subtitle: isFr
        ? "La connexion est terminée. Reviens dans ton application Ruzu pour continuer."
        : "Connection complete. Head back to the Ruzu app to continue.",
      badge: isFr ? "Connexion terminée" : "Sign-in complete",
      deepLink: `ruzu://oauth-callback${search}`,
    };
  }

  if (pathname === "/share") {
    return {
      title: isFr ? "Partager avec Ruzu" : "Share with Ruzu",
      subtitle: isFr
        ? "Envoie ce contenu directement dans le fil de ton gardien IA Ruzu."
        : "Send this item directly to your Ruzu AI Keeper thread.",
      badge: isFr ? "Partage rapide" : "Quick share",
      deepLink: `ruzu://share${search}`,
    };
  }

  if (pathname === "/open" || pathname.startsWith("/open/")) {
    const rest = sanitizeDeepLinkPath(pathname.slice("/open".length));
    const target = rest || "settings";
    const sectionLabelsFr = {
      browser: "Navigateur en direct",
      takeover: "Reprise en main",
      routines: "Veilles & rappels",
      watchers: "Veille proactive",
      extensions: "Comptes & outils",
      connectors: "Comptes connectés",
      channels: "Canaux externes",
      memory: "Mémoire",
      activity: "Journal d’activité",
      artifacts: "Fichiers & livrables",
      settings: "Paramètres Ruzu",
      engines: "Ton IA",
      permissions: "Autorisations",
    };
    const sectionLabelsEn = {
      browser: "Live Browser",
      takeover: "Take Over",
      routines: "Watchers & Reminders",
      watchers: "Proactive Watchers",
      extensions: "Accounts & Tools",
      connectors: "Connected Accounts",
      channels: "External Channels",
      memory: "Memory",
      activity: "Activity Log",
      artifacts: "Files & Deliverables",
      settings: "Ruzu Settings",
      engines: "Your AI",
      permissions: "Permissions",
    };
    const head = target.split("/")[0] || "";
    const labels = isFr ? sectionLabelsFr : sectionLabelsEn;
    const label = labels[head] || (isFr ? "Lien direct Ruzu" : "Ruzu Direct Link");
    return {
      title: isFr ? "Ouvrir dans Ruzu" : "Open in Ruzu",
      subtitle: isFr
        ? `Ce lien pointe vers « ${label} » dans ton application Ruzu.`
        : `This link opens "${label}" in your Ruzu app.`,
      badge: label,
      deepLink: `ruzu://${target}${search}`,
    };
  }

  return null;
}

function renderSmartFallbackHtml(route, lang) {
  const isFr = lang === "fr";
  const safeTitle = escapeHtml(route.title);
  const safeSubtitle = escapeHtml(route.subtitle);
  const safeBadge = escapeHtml(route.badge);
  const safeDeepLink = escapeHtml(route.deepLink);
  const openBtn = isFr ? "Ouvrir dans Ruzu" : "Open in Ruzu";
  const installBtn = isFr ? "Installer Ruzu sur Android / iOS" : "Install Ruzu on Android / iOS";
  const hint = isFr
    ? "Ton gardien IA · tes données restent exclusivement chez toi."
    : "Your AI Keeper · your data stays exclusively in your private space.";

  return `<!DOCTYPE html>
<html lang="${lang}">
<head>
  <meta charset="utf-8" />
  <meta name="viewport" content="width=device-width, initial-scale=1" />
  <meta name="theme-color" content="#101A12" />
  <title>${safeTitle} — Ruzu</title>
  <link rel="icon" type="image/svg+xml" href="/favicon.svg" />
  <style>
    :root {
      color-scheme: dark;
      --page: #101A12;
      --surface: #18241B;
      --surface-raised: #202E23;
      --ink: #EEF0E6;
      --ink-muted: #ACB5A6;
      --seal: #B83A24;
      --line: rgba(236, 240, 228, 0.12);
    }
    * { box-sizing: border-box; }
    body {
      margin: 0;
      min-height: 100vh;
      display: grid;
      place-items: center;
      padding: 24px;
      background: radial-gradient(circle at top, #18271C 0%, var(--page) 68%);
      color: var(--ink);
      font-family: Inter, system-ui, -apple-system, "Segoe UI", Roboto, sans-serif;
      -webkit-font-smoothing: antialiased;
    }
    .card {
      width: 100%;
      max-width: 440px;
      background: var(--surface);
      border: 1px solid var(--line);
      border-radius: 20px;
      padding: 28px 24px;
      text-align: center;
      box-shadow: 0 24px 60px rgba(0, 0, 0, 0.42);
    }
    .brand {
      display: inline-flex;
      align-items: center;
      gap: 10px;
      font-weight: 600;
      font-size: 1.05rem;
      letter-spacing: -0.02em;
      margin-bottom: 18px;
    }
    .seal {
      width: 12px;
      height: 12px;
      border-radius: 999px;
      background: var(--seal);
      box-shadow: 0 0 0 4px rgba(184, 58, 36, 0.22);
    }
    .badge {
      display: inline-block;
      padding: 4px 11px;
      border-radius: 999px;
      background: var(--surface-raised);
      border: 1px solid var(--line);
      color: var(--ink-muted);
      font-size: 0.78rem;
      font-weight: 500;
      margin-bottom: 14px;
    }
    h1 {
      margin: 0 0 10px;
      font-size: 1.45rem;
      font-weight: 600;
      letter-spacing: -0.025em;
      line-height: 1.25;
    }
    p {
      margin: 0 0 24px;
      color: var(--ink-muted);
      font-size: 0.95rem;
      line-height: 1.55;
    }
    .actions { display: flex; flex-direction: column; gap: 10px; }
    .btn {
      display: inline-flex;
      align-items: center;
      justify-content: center;
      width: 100%;
      padding: 13px 18px;
      border-radius: 12px;
      font-weight: 600;
      font-size: 0.95rem;
      text-decoration: none;
      transition: opacity 0.15s ease;
    }
    .btn:hover { opacity: 0.92; }
    .btn-primary { background: var(--ink); color: #101A12; }
    .btn-secondary {
      background: var(--surface-raised);
      color: var(--ink);
      border: 1px solid var(--line);
      font-weight: 500;
    }
    .hint { margin-top: 18px; font-size: 0.8rem; color: var(--ink-muted); opacity: 0.8; }
  </style>
</head>
<body>
  <main class="card">
    <div class="brand"><span class="seal" aria-hidden="true"></span>Ruzu</div>
    <div><span class="badge">${safeBadge}</span></div>
    <h1>${safeTitle}</h1>
    <p>${safeSubtitle}</p>
    <div class="actions">
      <a class="btn btn-primary" href="${safeDeepLink}">${openBtn}</a>
      <a class="btn btn-secondary" href="https://ruzu.me/">${installBtn}</a>
    </div>
    <p class="hint">${hint}</p>
  </main>
</body>
</html>`;
}

export default {
  async fetch(request, env) {
    const url = new URL(request.url);
    if (url.hostname === "www.ruzu.me") {
      url.hostname = "ruzu.me";
      return Response.redirect(url.toString(), 301);
    }

    if (url.pathname.startsWith("/api/waitlist")) {
      return handleWaitlistApi(request, env, url);
    }

    if (url.pathname === "/.well-known/assetlinks.json") {
      return new Response(JSON.stringify(ANDROID_ASSETLINKS, null, 2), {
        status: 200,
        headers: {
          "Content-Type": "application/json; charset=utf-8",
          "Cache-Control": "public, max-age=3600",
          "X-Content-Type-Options": "nosniff",
        },
      });
    }

    if (
      url.pathname === "/.well-known/apple-app-site-association" ||
      url.pathname === "/apple-app-site-association"
    ) {
      return new Response(JSON.stringify(buildAppleAppSiteAssociation(env), null, 2), {
        status: 200,
        headers: {
          "Content-Type": "application/json; charset=utf-8",
          "Cache-Control": "public, max-age=3600",
          "X-Content-Type-Options": "nosniff",
        },
      });
    }

    const lang = detectRequestLang(request);
    const fallbackRoute = resolveFallbackRoute(url, lang);
    if (fallbackRoute) {
      return new Response(renderSmartFallbackHtml(fallbackRoute, lang), {
        status: 200,
        headers: {
          "Content-Type": "text/html; charset=utf-8",
          "Cache-Control": "no-store",
          "Vary": "Accept-Language",
          "X-Content-Type-Options": "nosniff",
          "Referrer-Policy": "no-referrer",
          "Content-Security-Policy":
            "default-src 'none'; style-src 'unsafe-inline'; img-src 'self' data:; base-uri 'none'; form-action 'none'",
        },
      });
    }

    return env.ASSETS.fetch(request);
  },
};
