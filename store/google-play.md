# Fiche Google Play Console — **Ruzu** (`me.ruzu.app`)

Tout est prêt à copier-coller directement dans **Google Play Console** (`https://play.google.com/console`).

---

## 1. Informations principales (Français — `fr-FR`)

- **Nom de l’application (≤ 30 car.) :** `Ruzu — Assistant IA Souverain` *(29 car.)*
- **Brève description (≤ 80 car.) :** `Connecte ta propre VM et pilote ton assistant personnel autonome en 1 tap.` *(74 car.)*
- **Description complète (≤ 4000 car.) :**

```text
Ruzu est ton assistant personnel autonome, souverain et sans friction — hébergé directement sur ta propre VM.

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

Guide de déploiement VM en 3 clics : https://ruzu.me
```

## 2. Informations principales (English — `en-US`)

- **App name (≤ 30 chars):** `Ruzu — Self-Hosted AI` *(21 chars)*
- **Short description (≤ 80 chars):** `Connect your own VM and run your private autonomous personal assistant in 1 tap.` *(80 chars)*
- **Full description:**

```text
Ruzu is your private, zero-friction autonomous personal assistant — running entirely on your own VM.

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

Setup guide: https://ruzu.me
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
| **Sécurité des données (Data Safety)** | **L’application collecte-t-elle ou partage-t-elle des données utilisateur ?** → **Non** (client auto-hébergé vers le serveur propre de l’utilisateur ; aucune donnée envoyée à l’éditeur ; toutes les communications sont chiffrées en transit HTTPS/WSS). |
| **Applications gouvernementales / Finance / Santé** | **Non** à toutes. |
| **Fonctionnalités IA générative** | Mentionner que le modèle IA tourne sur l’infrastructure propre de l’utilisateur (client compagnon BYO-server) et inclut le contrôle humain explicite sur toute action sensible. |

---

## 5. Assets visuels prêts dans `store/assets/`

- **Icône Play Store (512 × 512 PNG) :** `store/assets/play-icon-512.png`
- **Image de présentation / Feature Graphic (1024 × 500 PNG) :** `store/assets/play-feature-1024x500.png`
- **Captures téléphone (1080 × 1920 PNG) :** `store/assets/screenshot-1-onboarding.png`, `screenshot-2-choice.png`, `screenshot-3-shield.png`, `screenshot-4-visuals.png`
- **Bundle signé Google Play (`.aab`) :** `android/app/build/outputs/bundle/release/app-release.aab`
