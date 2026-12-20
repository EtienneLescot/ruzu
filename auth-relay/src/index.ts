/**
 * Ruzu Stateless OAuth Relay (auth.ruzu.me)
 *
 * Zero database, zero KV, zero token storage, zero payload logging.
 * Allows Ruzu mobile users to connect Google Workspace in 1 tap without creating
 * their own GCP project (or users can supply their own BYO Client ID directly on
 * their VM and bypass this relay entirely).
 */

export interface Env {
  GOOGLE_CLIENT_ID?: string;
  GOOGLE_CLIENT_SECRET?: string;
  PUBLIC_ORIGIN?: string;
}

function jsonResponse(body: unknown, status = 200): Response {
  return new Response(JSON.stringify(body), {
    status,
    headers: { "Content-Type": "application/json", "Cache-Control": "no-store" },
  });
}

function escHtml(s: string): string {
  return s.replace(/&/g, "&amp;").replace(/</g, "&lt;").replace(/>/g, "&gt;").replace(/"/g, "&quot;");
}

function htmlPage(title: string, heading: string, body: string, ctaHref?: string, ctaLabel?: string, redirectHref?: string): Response {
  const refresh = redirectHref ? `<meta http-equiv="refresh" content="0;url=${escHtml(redirectHref)}">` : "";
  const cta =
    ctaHref && ctaLabel
      ? `<a href="${escHtml(ctaHref)}" style="display:inline-block;margin-top:16px;padding:12px 20px;border-radius:12px;background:#eef0e6;color:#101a12;text-decoration:none;font-weight:600">${escHtml(ctaLabel)}</a>`
      : "";
  return new Response(
    `<!doctype html><html lang="fr"><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">${refresh}<title>${escHtml(title)}</title><body style="margin:0;background:#101a12;color:#eef0e6;font-family:system-ui,-apple-system,sans-serif;display:grid;place-items:center;min-height:100vh;padding:24px"><div style="max-width:440px;background:#18241b;border:1px solid rgba(236,240,228,.12);border-radius:18px;padding:24px;text-align:center"><h2 style="margin:0 0 10px">${escHtml(heading)}</h2><p style="margin:0;color:#acb5a6;line-height:1.5">${escHtml(body)}</p>${cta}</div></body></html>`,
    { status: 200, headers: { "Content-Type": "text/html; charset=utf-8", "Cache-Control": "no-store" } }
  );
}

export default {
  async fetch(request: Request, env: Env): Promise<Response> {
    const url = new URL(request.url);
    const origin = (env.PUBLIC_ORIGIN || url.origin).replace(/\/+$/, "");

    if (request.method === "GET" && (url.pathname === "/" || url.pathname === "/health")) {
      return jsonResponse({
        ok: true,
        service: "ruzu-auth-relay",
        zeroStorage: true,
        googleConfigured: Boolean(env.GOOGLE_CLIENT_ID && env.GOOGLE_CLIENT_SECRET),
        mcpCallbackEnabled: true,
      });
    }

    if (request.method === "GET" && url.pathname === "/google/start") {
      if (!env.GOOGLE_CLIENT_ID) {
        return htmlPage(
          "Ruzu · OAuth non configuré",
          "Relais Google OAuth en attente de configuration",
          "Le relais partagé auth.ruzu.me n'a pas encore de Client ID Google configuré. Tu peux déjà renseigner ton propre Client ID Google dans Ruzu (mode souverain BYO) ou utiliser le connecteur Email IMAP/SMTP."
        );
      }
      const state = url.searchParams.get("state")?.trim() || "";
      const codeChallenge = url.searchParams.get("code_challenge")?.trim() || "";
      const scopes = url.searchParams.get("scopes")?.trim() || "openid email";
      if (!state || !codeChallenge || state.length > 128 || codeChallenge.length > 128) {
        return jsonResponse({ error: "Valid state and PKCE code_challenge required" }, 400);
      }
      const params = new URLSearchParams({
        client_id: env.GOOGLE_CLIENT_ID,
        redirect_uri: `${origin}/google/callback`,
        response_type: "code",
        scope: scopes,
        access_type: "offline",
        prompt: "consent",
        include_granted_scopes: "true",
        state,
        code_challenge: codeChallenge,
        code_challenge_method: "S256",
      });
      return Response.redirect(`https://accounts.google.com/o/oauth2/v2/auth?${params.toString()}`, 302);
    }

    if (request.method === "GET" && url.pathname === "/google/callback") {
      const code = url.searchParams.get("code")?.trim() || "";
      const state = url.searchParams.get("state")?.trim() || "";
      const err = url.searchParams.get("error")?.trim() || "";
      if (err || !code || !state) {
        const deepLink = `ruzu://oauth-callback?provider=google&status=error&error=${encodeURIComponent(err || "cancelled")}`;
        return htmlPage(
          "Ruzu · Connexion annulée",
          "Connexion annulée",
          "Aucune autorisation n'a été enregistrée.",
          deepLink,
          "Retourner dans Ruzu"
        );
      }
      const deepLink = `ruzu://oauth-callback?provider=google&code=${encodeURIComponent(code)}&state=${encodeURIComponent(state)}`;
      return htmlPage(
        "Ruzu · Retour vers l'application",
        "Autorisation reçue",
        "Ruzu transmet maintenant le code directement à ta VM (auth.ruzu.me ne stocke aucun jeton).",
        deepLink,
        "Ouvrir Ruzu",
        deepLink
      );
    }

    // Stateless MCP OAuth 2.1 callback relay (for private/Tailscale VMs without public HTTPS)
    if (request.method === "GET" && url.pathname === "/mcp/callback") {
      const code = url.searchParams.get("code")?.trim() || "";
      const state = url.searchParams.get("state")?.trim() || "";
      const err = url.searchParams.get("error")?.trim() || "";
      const errDesc = url.searchParams.get("error_description")?.trim() || "";
      if (err || !code || !state) {
        const deepLink = `ruzu://oauth-callback?provider=mcp&status=error&error=${encodeURIComponent(err || "cancelled")}`;
        return htmlPage(
          "Ruzu · Connexion MCP annulée",
          "Connexion annulée",
          errDesc || "Aucune autorisation n'a été enregistrée.",
          deepLink,
          "Retourner dans Ruzu"
        );
      }
      const deepLink = `ruzu://oauth-callback?provider=mcp&code=${encodeURIComponent(code)}&state=${encodeURIComponent(state)}`;
      return htmlPage(
        "Ruzu · Retour vers l'application",
        "Connecteur autorisé",
        "Ruzu transmet maintenant le code d'autorisation directement à ta VM (auth.ruzu.me ne stocke aucun jeton).",
        deepLink,
        "Ouvrir Ruzu",
        deepLink
      );
    }

    if (request.method === "POST" && (url.pathname === "/google/exchange" || url.pathname === "/google/refresh")) {
      if (!env.GOOGLE_CLIENT_ID || !env.GOOGLE_CLIENT_SECRET) {
        return jsonResponse({ error: "Google OAuth client not configured on relay" }, 503);
      }
      const contentLength = Number(request.headers.get("content-length") || "0");
      if (Number.isFinite(contentLength) && contentLength > 4096) {
        return jsonResponse({ error: "Payload too large" }, 413);
      }
      const raw = await request.text();
      if (raw.length > 4096) {
        return jsonResponse({ error: "Payload too large" }, 413);
      }
      let body: { code?: string; code_verifier?: string; refresh_token?: string };
      try {
        body = JSON.parse(raw);
      } catch {
        return jsonResponse({ error: "Invalid JSON" }, 400);
      }

      const form = new URLSearchParams({
        client_id: env.GOOGLE_CLIENT_ID,
        client_secret: env.GOOGLE_CLIENT_SECRET,
      });
      if (url.pathname === "/google/exchange") {
        if (!body.code || !body.code_verifier) {
          return jsonResponse({ error: "code and code_verifier required" }, 400);
        }
        form.set("grant_type", "authorization_code");
        form.set("code", body.code);
        form.set("code_verifier", body.code_verifier);
        form.set("redirect_uri", `${origin}/google/callback`);
      } else {
        if (!body.refresh_token) {
          return jsonResponse({ error: "refresh_token required" }, 400);
        }
        form.set("grant_type", "refresh_token");
        form.set("refresh_token", body.refresh_token);
      }

      const tokenRes = await fetch("https://oauth2.googleapis.com/token", {
        method: "POST",
        headers: { "Content-Type": "application/x-www-form-urlencoded" },
        body: form.toString(),
      });
      const text = await tokenRes.text();
      return new Response(text, {
        status: tokenRes.status,
        headers: { "Content-Type": "application/json", "Cache-Control": "no-store" },
      });
    }

    return jsonResponse({ error: "Not found" }, 404);
  },
};
