#!/usr/bin/env node
/**
 * Syncs Google Play Store listing texts, contact details, and localized FR + EN
 * visual assets (icon, feature graphics, 4 phone screenshots per language) for
 * me.ruzu.app via the official Google Play Android Publisher v3 REST API.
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
    title: "Ruzu — Ton gardien IA",
    shortDescription:
      "Ta maison numérique privée : branche l’IA de ton choix, Ruzu veille et agit.",
    fullDescription: `Ruzu est ton gardien IA — ta maison numérique privée qui veille sur tes outils et agit pour toi pendant que tu vis.

Contrairement aux assistants cloud qui gardent tes mails, tes cookies et ta mémoire sur leurs serveurs, Ruzu reste chez toi et te laisse brancher l’IA de ton choix.

POURQUOI RUZU EST DIFFÉRENT
• Libre de ton IA : utilise l’IA que tu connais déjà (Gemini, Claude, ChatGPT et autres moteurs compatibles) et change-en quand tu veux — tu gardes ta mémoire, ton fil et toutes tes connexions.
• Un seul fil simple qui agit vraiment : écris, dicte à la voix, envoie des captures d’écran et reçois des réponses visuelles claires (tableaux, chiffres clés, graphiques) directement dans la conversation.
• Tes vrais outils connectés en 1 tap : Gmail, Agenda, Drive, Docs, Sheets, e-mails IMAP/SMTP, Notion, Linear, Figma, GitHub, Slack, Stripe… Ruzu consulte, prépare, organise et agit en arrière-plan.
• Veilles proactives & rappels : demande en une phrase un brief quotidien ou une alerte silencieuse dès qu’un message important arrive.
• Mots de passe protégés : Ruzu se connecte avec Google Password Manager ou via validation biométrique chiffrée de bout en bout — l’IA ne voit jamais tes mots de passe.
• Essai immédiat sans rien configurer : touche « Essayer la démo » dès l’ouverture pour explorer toute l’application.

PRIVÉ PAR CONCEPTION
• Tes conversations, fichiers et sessions restent dans ton espace privé (serveur personnel déployé en 3 minutes).
• Jetons chiffrés sur ton téléphone (Android Keystore) et révocables en 1 tap.
• Zéro publicité, zéro traceur, zéro revente de données.

Pour les profils techniques : compatible avec tout VPS Ubuntu, connecteurs MCP et agents ACP (AGY, Claude Code, Codex, OpenCode). Guide : https://ruzu.me`,
    graphics: {
      icon: ["play-icon-512.png"],
      featureGraphic: ["play-feature-1024x500.png"],
      phoneScreenshots: [
        "screenshot-1-onboarding.png",
        "screenshot-4-visuals.png",
        "screenshot-2-choice.png",
        "screenshot-3-shield.png",
      ],
    },
  },
  "en-US": {
    title: "Ruzu — Your AI Keeper",
    shortDescription:
      "Your private digital home: plug in your AI of choice, Ruzu watches and acts.",
    fullDescription: `Ruzu is your AI Keeper — your private digital home that watches over your tools and gets things done while you live your life.

Unlike cloud assistants that keep your emails, sessions, and memory on their servers, Ruzu stays yours and lets you plug in the AI you already love.

WHAT MAKES RUZU DIFFERENT
• Powered by the AI you choose: bring your favorite AI (Gemini, Claude, ChatGPT, and other compatible engines) and switch anytime without losing your memory, chat history, or connected apps.
• One calm thread that actually takes action: type, speak, share screenshots, and get rich inline visuals (KPI cards, tables, native charts) right inside your conversation.
• 1-tap connections to your real tools: Gmail, Calendar, Drive, Docs, Sheets, IMAP/SMTP email, Notion, Linear, Figma, GitHub, Slack, Stripe, and more — working together in one place.
• Proactive watchers & gentle alerts: ask in plain language for daily briefs or quiet notifications whenever something important arrives.
• Zero-exposure logins: Ruzu signs in with Google Password Manager or biometric end-to-end encrypted handoff — the AI never sees your passwords.
• Try it right away: tap "Try the demo" on launch to explore the full experience with zero setup.

PRIVATE BY DESIGN
• Your conversations, files, and sessions stay in your own private space (3-minute personal server setup).
• Per-device tokens encrypted in Android Keystore and revocable in 1 tap.
• No ads, no trackers, no data resale.

For power users: runs on any Ubuntu VPS and bridges MCP connectors and ACP agents (AGY, Claude Code, Codex, OpenCode). Setup guide: https://ruzu.me`,
    graphics: {
      icon: ["play-icon-512.png"],
      featureGraphic: ["play-feature-en-1024x500.png"],
      phoneScreenshots: [
        "en/screenshot-1-onboarding.png",
        "en/screenshot-2-visuals.png",
        "en/screenshot-3-choice.png",
        "en/screenshot-4-shield.png",
      ],
    },
  },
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

  // 1. Update app details (default language + support email + website)
  await apiJson(token, "PUT", `${base}/edits/${editId}/details`, {
    defaultLanguage: "fr-FR",
    contactEmail: "support@ruzu.me",
    contactWebsite: "https://ruzu.me",
  });
  console.log("Updated app details (fr-FR, support@ruzu.me, https://ruzu.me)");

  // 2. Update localized listings + localized images for fr-FR and en-US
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
    console.log(`Updated listing text for ${lang} (${listing.title})`);

    for (const [imageType, files] of Object.entries(listing.graphics)) {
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

      for (const relPath of files) {
        const fullPath = path.join(ASSETS_DIR, relPath);
        if (!fs.existsSync(fullPath)) {
          throw new Error(`Missing asset file: ${fullPath}`);
        }
        const uploaded = await uploadPng(
          token,
          `${uploadBase}/edits/${editId}/listings/${encodeURIComponent(lang)}/${imageType}?uploadType=media`,
          fullPath
        );
        console.log(
          `Uploaded ${lang}/${imageType}: ${relPath} (id=${uploaded?.image?.id || "ok"})`
        );
      }
    }
  }

  // 3. Optionally promote existing versionCode to Closed Testing (alpha)
  if (PROMOTE_CLOSED_VERSION && Number.isFinite(PROMOTE_CLOSED_VERSION)) {
    let versionName = "1.7.2";
    try {
      const gradle = fs.readFileSync(
        path.resolve(__dirname, "..", "..", "android", "app", "build.gradle.kts"),
        "utf8"
      );
      const m = gradle.match(/versionName\s*=\s*"([^"]+)"/);
      if (m?.[1]) versionName = m[1];
    } catch {
      // Fallback to default versionName
    }
    await apiJson(token, "PUT", `${base}/edits/${editId}/tracks/alpha`, {
      track: "alpha",
      releases: [
        {
          name: `${versionName} (${PROMOTE_CLOSED_VERSION})`,
          versionCodes: [String(PROMOTE_CLOSED_VERSION)],
          status: "completed",
          releaseNotes: [
            {
              language: "fr-FR",
              text: "Messagerie continue sans blocage (file d'attente, réorientation en cours de réponse, priorisation en 1 tap), autofill Google Password Manager en 2 étapes et correctif notifications push Android.",
            },
            {
              language: "en-US",
              text: "Continuous non-blocking messaging (live steering, smart queue, 1-tap prioritize), 2-step Google Password Manager autofill, and Android push notification delivery fix.",
            },
          ],
        },
      ],
    });
    console.log(`Assigned ${versionName} (${PROMOTE_CLOSED_VERSION}) to alpha track`);
  }

  // 4. Commit edit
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
