#!/usr/bin/env node
/**
 * Syncs Google Play Store listing texts, contact details, and visual assets
 * (icon, feature graphic, 4 phone screenshots) for me.ruzu.app via the
 * official Google Play Android Publisher v3 REST API.
 *
 * Zero external dependencies — uses Node 20+ built-in node:crypto and fetch.
 */

import crypto from "node:crypto";
import fs from "node:fs";
import path from "node:path";
import { fileURLToPath } from "node:url";

const __dirname = path.dirname(fileURLToPath(import.meta.url));
const ASSETS_DIR = path.resolve(__dirname, "..", "assets");

const PACKAGE_NAME = process.env.PLAY_PACKAGE_NAME || "me.ruzu.app";
const PROMOTE_CLOSED_VERSION = process.env.PROMOTE_CLOSED_VERSION
  ? Number(process.env.PROMOTE_CLOSED_VERSION)
  : null;

const LISTINGS = {
  "fr-FR": {
    title: "Ruzu — Assistant IA Souverain",
    shortDescription:
      "Connecte ta propre VM et pilote ton assistant personnel autonome en 1 tap.",
    fullDescription: `Ruzu est ton assistant personnel autonome, souverain et sans friction — hébergé directement sur ta propre VM.

Contrairement aux assistants cloud classiques, Ruzu ne stocke ni tes conversations, ni tes sessions web, ni tes mots de passe sur un serveur tiers. Tu déploies ton serveur privé en 3 minutes (Hetzner, OVH, Scaleway ou tout VPS Ubuntu), tu scannes ton QR code dans l’application, et ton assistant est prêt.

CE QUE RUZU FAIT POUR TOI
• Un seul fil conversationnel continu : pose tes questions, dicte à la voix, envoie des captures d’écran et reçois des réponses enrichies (tableaux, indicateurs clés, graphiques et captures interactives) directement dans la conversation.
• Connecteurs natifs & OAuth 2.1 en 1 clic : Google Workspace (Gmail, Agenda, Drive, Docs, Sheets), Email IMAP/SMTP, Notion, Linear, Figma, GitHub, Slack, Stripe, Supabase, Cloudflare ou tout serveur MCP HTTPS — partagés entre tous tes moteurs d’agent (AGY, Claude Code, Codex, OpenCode).
• Navigation autonome & coffre chiffré : Ruzu navigue pour toi en arrière-plan, remplit tes accès via Google Password Manager ou un tunnel biométrique chiffré de bout en bout (ECDH P-256 + AES-256-GCM) — l’IA ne voit jamais tes mots de passe.
• Veilles proactives & rappels : programme en une phrase des briefs quotidiens ou des alertes silencieuses (notifications chiffrées de bout en bout).
• Essai immédiat sans serveur : appuie sur « Essayer la démo » dès l’ouverture pour explorer l’interface complète.

CONFIDENTIALITÉ & SOUVERAINETÉ
• 100 % auto-hébergé (Bring Your Own Server).
• Jetons chiffrés localement dans Android Keystore et révocables individuellement.
• Zéro publicité, zéro traceur, zéro revente de données.

Guide de déploiement VM en 3 clics : https://ruzu.me`,
  },
  "en-US": {
    title: "Ruzu — Self-Hosted AI",
    shortDescription:
      "Connect your own VM and run your private autonomous personal assistant in 1 tap.",
    fullDescription: `Ruzu is your private, zero-friction autonomous personal assistant — running entirely on your own VM.

Deploy your personal server in 3 minutes on Hetzner, OVHcloud, Scaleway, or any Ubuntu VPS, scan your one-time QR pairing code in the Ruzu app, and start delegating web tasks, connectors, and routines from your phone.

KEY FEATURES
• One continuous minimalist chat thread with rich inline visuals (KPI cards, tables, native charts, images, and contextual live browser access).
• 1-tap OAuth 2.1 & native connectors: Google Workspace (Gmail, Calendar, Drive, Docs, Sheets), IMAP/SMTP email, Notion, Linear, Figma, GitHub, Slack, Stripe, Supabase, Cloudflare, or any HTTPS MCP server — bridged across all your ACP engines (AGY, Claude Code, Codex, OpenCode).
• Autonomous web tasks & zero-exposure logins with Google Password Manager and end-to-end encrypted biometric credential handoff (ECDH P-256 + AES-256-GCM) — the AI never sees your passwords.
• Proactive silent watchers, reminders, voice dictation, and adaptive Light/Dark theme.
• Built-in interactive Demo Mode ("Essayer la démo") to explore the full app immediately without a server.

PRIVACY FIRST
• Bring Your Own Server — no central cloud storing your history or credentials.
• Revocable per-device tokens encrypted in Android Keystore.
• No ads, no analytics trackers.

Setup guide: https://ruzu.me`,
  },
};

const GRAPHICS = {
  icon: ["play-icon-512.png"],
  featureGraphic: ["play-feature-1024x500.png"],
  phoneScreenshots: [
    "screenshot-1-onboarding.png",
    "screenshot-4-visuals.png",
    "screenshot-2-choice.png",
    "screenshot-3-shield.png",
  ],
};

function base64url(input) {
  return Buffer.from(input)
    .toString("base64")
    .replace(/=/g, "")
    .replace(/\+/g, "-")
    .replace(/\//g, "_");
}

async function getAccessToken(serviceAccount) {
  const now = Math.floor(Date.now() / 1000);
  const header = base64url(JSON.stringify({ alg: "RS256", typ: "JWT" }));
  const payload = base64url(
    JSON.stringify({
      iss: serviceAccount.client_email,
      scope: "https://www.googleapis.com/auth/androidpublisher",
      aud: serviceAccount.token_uri || "https://oauth2.googleapis.com/token",
      iat: now,
      exp: now + 3600,
    })
  );
  const signingInput = `${header}.${payload}`;
  const sign = crypto.createSign("RSA-SHA256");
  sign.update(signingInput);
  sign.end();
  const signature = sign
    .sign(serviceAccount.private_key, "base64")
    .replace(/=/g, "")
    .replace(/\+/g, "-")
    .replace(/\//g, "_");

  const tokenUri =
    serviceAccount.token_uri || "https://oauth2.googleapis.com/token";
  const body = new URLSearchParams({
    grant_type: "urn:ietf:params:oauth:grant-type:jwt-bearer",
    assertion: `${signingInput}.${signature}`,
  });

  const res = await fetch(tokenUri, {
    method: "POST",
    headers: { "Content-Type": "application/x-www-form-urlencoded" },
    body,
  });
  const text = await res.text();
  if (!res.ok) {
    throw new Error(`OAuth token exchange failed (${res.status}): ${text}`);
  }
  const parsed = JSON.parse(text);
  return parsed.access_token;
}

async function apiJson(token, method, url, body) {
  const res = await fetch(url, {
    method,
    headers: {
      Authorization: `Bearer ${token}`,
      ...(body !== undefined ? { "Content-Type": "application/json" } : {}),
    },
    body: body !== undefined ? JSON.stringify(body) : undefined,
  });
  const text = await res.text();
  if (!res.ok) {
    const err = new Error(`HTTP ${res.status} ${method} ${url}: ${text}`);
    err.status = res.status;
    err.body = text;
    throw err;
  }
  return text ? JSON.parse(text) : {};
}

async function uploadPng(token, url, filePath) {
  const bytes = fs.readFileSync(filePath);
  const res = await fetch(url, {
    method: "POST",
    headers: {
      Authorization: `Bearer ${token}`,
      "Content-Type": "image/png",
      "Content-Length": String(bytes.length),
    },
    body: bytes,
  });
  const text = await res.text();
  if (!res.ok) {
    const err = new Error(
      `HTTP ${res.status} upload ${path.basename(filePath)} -> ${url}: ${text}`
    );
    err.status = res.status;
    err.body = text;
    throw err;
  }
  return JSON.parse(text);
}

async function main() {
  const rawSa = process.env.GOOGLE_PLAY_SERVICE_ACCOUNT_JSON;
  if (!rawSa) {
    throw new Error("Missing GOOGLE_PLAY_SERVICE_ACCOUNT_JSON env var");
  }
  const sa = JSON.parse(rawSa);
  const token = await getAccessToken(sa);
  console.log(`Authenticated with Google Play API as ${sa.client_email}`);

  const base = `https://androidpublisher.googleapis.com/androidpublisher/v3/applications/${encodeURIComponent(PACKAGE_NAME)}`;
  const uploadBase = `https://androidpublisher.googleapis.com/upload/androidpublisher/v3/applications/${encodeURIComponent(PACKAGE_NAME)}`;

  const edit = await apiJson(token, "POST", `${base}/edits`, {});
  const editId = edit.id;
  console.log(`Opened edit ${editId}`);

  // 1. Inspect current tracks
  try {
    const tracks = await apiJson(
      token,
      "GET",
      `${base}/edits/${editId}/tracks`
    );
    console.log(
      "Current tracks:",
      JSON.stringify(
        (tracks.tracks || []).map((t) => ({
          track: t.track,
          releases: (t.releases || []).map((r) => ({
            name: r.name,
            status: r.status,
            versionCodes: r.versionCodes,
          })),
        })),
        null,
        2
      )
    );
  } catch (e) {
    console.warn("Could not list tracks:", e.message);
  }

  // 2. Update app details (default language + support email + website)
  await apiJson(token, "PUT", `${base}/edits/${editId}/details`, {
    defaultLanguage: "fr-FR",
    contactEmail: "support@ruzu.me",
    contactWebsite: "https://ruzu.me",
  });
  console.log("Updated app details (fr-FR, support@ruzu.me, https://ruzu.me)");

  // 3. Update listings + upload images for fr-FR and en-US
  for (const [lang, listing] of Object.entries(LISTINGS)) {
    await apiJson(
      token,
      "PUT",
      `${base}/edits/${editId}/listings/${encodeURIComponent(lang)}`,
      {
        language: lang,
        title: listing.title,
        shortDescription: listing.shortDescription,
        fullDescription: listing.fullDescription,
      }
    );
    console.log(`Updated listing text for ${lang}`);

    for (const [imageType, files] of Object.entries(GRAPHICS)) {
      // Clear existing images of this type to avoid duplicates
      try {
        await apiJson(
          token,
          "DELETE",
          `${base}/edits/${editId}/listings/${encodeURIComponent(lang)}/${imageType}`
        );
      } catch (e) {
        if (e.status !== 404) {
          console.warn(
            `Non-fatal deleteall warning (${lang}/${imageType}): ${e.message}`
          );
        }
      }

      for (const fileName of files) {
        const fullPath = path.join(ASSETS_DIR, fileName);
        if (!fs.existsSync(fullPath)) {
          throw new Error(`Missing asset file: ${fullPath}`);
        }
        const uploaded = await uploadPng(
          token,
          `${uploadBase}/edits/${editId}/listings/${encodeURIComponent(lang)}/${imageType}?uploadType=media`,
          fullPath
        );
        console.log(
          `Uploaded ${lang}/${imageType}: ${fileName} (id=${uploaded?.image?.id || "ok"})`
        );
      }
    }
  }

  // 4. Optionally promote existing versionCode to Closed Testing (alpha)
  if (PROMOTE_CLOSED_VERSION && Number.isFinite(PROMOTE_CLOSED_VERSION)) {
    console.log(
      `Promoting versionCode ${PROMOTE_CLOSED_VERSION} to Closed Testing (alpha)...`
    );
    await apiJson(
      token,
      "PUT",
      `${base}/edits/${editId}/tracks/alpha`,
      {
        track: "alpha",
        releases: [
          {
            name: `1.7.0 (${PROMOTE_CLOSED_VERSION})`,
            versionCodes: [String(PROMOTE_CLOSED_VERSION)],
            status: "completed",
            releaseNotes: [
              {
                language: "fr-FR",
                text: "Première version bêta fermée de Ruzu : fil unique avec visuels riches, connecteurs OAuth 2.1 (Google Workspace, Notion, Linear, GitHub, Slack…), veille proactive et mode Démo intégré.",
              },
              {
                language: "en-US",
                text: "First closed beta release of Ruzu: unified minimalist thread with rich inline visuals, 1-tap OAuth 2.1 connectors, proactive watchers, and built-in Demo Mode.",
              },
            ],
          },
        ],
      }
    );
    console.log(`Assigned versionCode ${PROMOTE_CLOSED_VERSION} to alpha track`);
  }

  // 5. Commit edit (fallback to changesNotSentForReview=true if Play requires it)
  try {
    const committed = await apiJson(
      token,
      "POST",
      `${base}/edits/${editId}:commit`
    );
    console.log("Committed edit (sent for review):", JSON.stringify(committed));
  } catch (e) {
    if (
      e.status === 400 &&
      String(e.body || "").includes("changesNotSentForReview")
    ) {
      console.log(
        "Play Console requires changesNotSentForReview=true; retrying commit..."
      );
      const committed = await apiJson(
        token,
        "POST",
        `${base}/edits/${editId}:commit?changesNotSentForReview=true`
      );
      console.log(
        "Committed edit (changesNotSentForReview=true):",
        JSON.stringify(committed)
      );
    } else {
      throw e;
    }
  }
}

main().catch((err) => {
  console.error(err);
  process.exit(1);
});
