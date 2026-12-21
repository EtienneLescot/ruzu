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

function buildAppleAppSiteAssociation(env) {
  const rawTeam = typeof env?.APPLE_TEAM_ID === "string" ? env.APPLE_TEAM_ID.trim() : "";
  const teamId = /^[A-Z0-9]{10}$/.test(rawTeam) ? rawTeam : "M4LK7C6S84";
  return {
    applinks: {
      details: [
        {
          appIDs: [`${teamId}.me.ruzu.app`],
          components: [
            { "/": "/pair", comment: "Ruzu VM QR pairing" },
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

function resolveFallbackRoute(url) {
  const pathname = url.pathname.replace(/\/+$/, "") || "/";
  const search = url.search.replace(/[\r\n\0<>`"']/g, "").slice(0, 1024);

  if (pathname === "/pair") {
    return {
      title: "Appairer ta VM Ruzu",
      subtitle: "Ouvre ce lien directement sur ton téléphone avec l'app Ruzu pour finaliser l'appairage chiffré.",
      badge: "Appairage sécurisé",
      deepLink: `ruzu://pair${search}`,
    };
  }

  if (pathname === "/oauth-callback") {
    return {
      title: "Retour vers Ruzu",
      subtitle: "La connexion est terminée. Reviens dans ton application Ruzu pour continuer.",
      badge: "Connexion OAuth",
      deepLink: `ruzu://oauth-callback${search}`,
    };
  }

  if (pathname === "/share") {
    return {
      title: "Partager avec Ruzu",
      subtitle: "Envoie ce contenu directement dans le compositeur de ton assistant personnel Ruzu.",
      badge: "Partage rapide",
      deepLink: `ruzu://share${search}`,
    };
  }

  if (pathname === "/open" || pathname.startsWith("/open/")) {
    const rest = sanitizeDeepLinkPath(pathname.slice("/open".length));
    const target = rest || "settings";
    const sectionLabels = {
      browser: "Navigateur en direct",
      takeover: "Reprise en main",
      routines: "Routines & Veille proactive",
      watchers: "Veille proactive",
      extensions: "Connecteurs & Canaux",
      connectors: "Connecteurs",
      channels: "Canaux externes",
      memory: "Mémoire persistante",
      activity: "Journal d'activité",
      artifacts: "Fichiers & Livrables",
      settings: "Réglages Ruzu",
      engines: "Moteurs d'agent (ACP)",
      permissions: "Autorisations & Liens natifs",
    };
    const head = target.split("/")[0] || "";
    const label = sectionLabels[head] || "Lien direct Ruzu";
    return {
      title: "Ouvrir dans Ruzu",
      subtitle: `Ce lien pointe vers « ${label} » dans ton application Ruzu.`,
      badge: label,
      deepLink: `ruzu://${target}${search}`,
    };
  }

  return null;
}

function renderSmartFallbackHtml(route) {
  const safeTitle = escapeHtml(route.title);
  const safeSubtitle = escapeHtml(route.subtitle);
  const safeBadge = escapeHtml(route.badge);
  const safeDeepLink = escapeHtml(route.deepLink);

  return `<!DOCTYPE html>
<html lang="fr">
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
    .actions {
      display: flex;
      flex-direction: column;
      gap: 10px;
    }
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
    .btn-primary {
      background: var(--ink);
      color: #101A12;
    }
    .btn-secondary {
      background: var(--surface-raised);
      color: var(--ink);
      border: 1px solid var(--line);
      font-weight: 500;
    }
    .hint {
      margin-top: 18px;
      font-size: 0.8rem;
      color: var(--ink-muted);
      opacity: 0.8;
    }
  </style>
</head>
<body>
  <main class="card">
    <div class="brand"><span class="seal" aria-hidden="true"></span>Ruzu</div>
    <div><span class="badge">${safeBadge}</span></div>
    <h1>${safeTitle}</h1>
    <p>${safeSubtitle}</p>
    <div class="actions">
      <a class="btn btn-primary" href="${safeDeepLink}">Ouvrir dans Ruzu</a>
      <a class="btn btn-secondary" href="https://ruzu.me/">Installer Ruzu sur Android / iOS</a>
    </div>
    <p class="hint">100 % souverain · tes données restent exclusivement sur ta VM.</p>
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

    const fallbackRoute = resolveFallbackRoute(url);
    if (fallbackRoute) {
      return new Response(renderSmartFallbackHtml(fallbackRoute), {
        status: 200,
        headers: {
          "Content-Type": "text/html; charset=utf-8",
          "Cache-Control": "no-store",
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
