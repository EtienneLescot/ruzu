# Fiche Google Play Console — **Ruzu** (`me.ruzu.app`)

Tout est prêt et synchronisé automatiquement via `.github/workflows/android-play-store-listing.yml` (`store/scripts/sync-play-listing.mjs`).

---

## 1. Informations principales (Français — `fr-FR`)

- **Nom de l’application (≤ 30 car.) :** `Ruzu — Ton gardien IA` *(21 car.)*
- **Brève description (≤ 80 car.) :** `Ta maison numérique privée : branche l’IA de ton choix, Ruzu veille et agit.` *(76 car.)*
- **Description complète (≤ 4000 car.) :**

```text
Ruzu est ton gardien IA — ta maison numérique privée qui veille sur tes outils et agit pour toi pendant que tu vis.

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

Pour les profils techniques : compatible avec tout VPS Ubuntu, connecteurs MCP et agents ACP (AGY, Claude Code, Codex, OpenCode). Guide : https://ruzu.me
```

## 2. Informations principales (English — `en-US`)

- **App name (≤ 30 chars):** `Ruzu — Your AI Keeper` *(21 chars)*
- **Short description (≤ 80 chars):** `Your private digital home: plug in your AI of choice, Ruzu watches and acts.` *(76 chars)*
- **Full description:**

```text
Ruzu is your AI Keeper — your private digital home that watches over your tools and gets things done while you live your life.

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

For power users: runs on any Ubuntu VPS and bridges MCP connectors and ACP agents (AGY, Claude Code, Codex, OpenCode). Setup guide: https://ruzu.me
```

---

## 3. Catégorie, Contacts & URLs obligatoires

- **Type :** Application · **Gratuite**
- **Catégorie :** Productivité (`Productivity`)
- **Email de contact :** `support@ruzu.me`
- **Site web :** `https://ruzu.me`
- **Politique de confidentialité :** `https://ruzu.me/privacy/`

---

## 4. Déclarations Console (Réponses exactes)

| Section Google Play Console | Réponse à cocher |
| :--- | :--- |
| **Accès à l’application (App Access)** | *Une partie ou la totalité des fonctionnalités est soumise à des restrictions* → Ajouter une instruction **« Mode Démo intégré »** : *« Sur l’écran d’accueil « Connecte ton Ruzu », appuyez sur « Essayer la démo » en bas de l’écran. Aucune VM, aucun compte et aucun code 2FA requis. Une fois dans le fil, envoyez « Connecte-moi à ElevenLabs » pour tester la modale native 1-Tap, ou ouvrez l’icône Paramètres (en haut à droite) puis l’onglet « Comptes & Coffre » pour explorer les connecteurs et le coffre-fort. »* |
| **Annonces (Ads)** | **Non**, mon application ne contient pas d’annonces. |
| **Classification du contenu (IARC)** | Utilitaire / Productivité — aucune violence, aucun contenu sexuel, aucun jeu d’argent, aucun achat intégré → **PEGI 3 / Everyone**. |
| **Public cible** | **18 ans et plus** (évite les exigences Familles / COPPA). |
| **Sécurité des données (Data Safety)** | **Non** (client auto-hébergé vers le serveur propre de l’utilisateur ; aucune donnée envoyée à l’éditeur ; toutes les communications chiffrées HTTPS/WSS). |
| **Applications gouvernementales / Finance / Santé** | **Non** à toutes. |

---

## 5. Assets visuels dans `store/assets/`

- **Icône Play Store (512 × 512 PNG) :** `store/assets/play-icon-512.png`
- **Bannières / Feature Graphics (1024 × 500 PNG) :**
  - `fr-FR` : `store/assets/play-feature-1024x500.png`
  - `en-US` : `store/assets/play-feature-en-1024x500.png`
- **Captures téléphone FR (1080 × 1920 PNG) :** `screenshot-1-onboarding.png`, `screenshot-4-visuals.png`, `screenshot-2-choice.png`, `screenshot-3-shield.png`
- **Captures téléphone EN (1080 × 1920 PNG) :** `en/screenshot-1-onboarding.png`, `en/screenshot-2-visuals.png`, `en/screenshot-3-choice.png`, `en/screenshot-4-shield.png`
