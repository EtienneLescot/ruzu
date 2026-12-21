# Fiche App Store Connect — **Ruzu** (`me.ruzu.app`)

Tout est prêt pour **App Store Connect** (`https://appstoreconnect.apple.com`) et le déploiement automatisé TestFlight / App Store via GitHub Actions (`.github/workflows/ios-testflight.yml`).

---

## 1. Métadonnées App Store (Français — `fr-FR`)

- **Bundle ID :** `me.ruzu.app` *(Team ID `M4LK7C6S84`)*
- **SKU :** `ME_RUZU_APP_IOS`
- **Nom (≤ 30 car.) :** `Ruzu — Ton gardien IA` *(21 car.)*
- **Sous-titre (≤ 30 car.) :** `Ta maison numérique privée` *(26 car.)*
- **Texte promotionnel (≤ 170 car.) :** `Branche l’IA de ton choix (Gemini, Claude, ChatGPT…), connecte tes outils en 1 tap et laisse Ruzu veiller et agir pour toi — chez toi.`
- **Catégorie principale :** Productivité (`Productivity`) · **Secondaire :** Utilitaires (`Utilities`)
- **Mots-clés (≤ 100 car.) :** `assistant,ia,gardien,privé,gemini,claude,chatgpt,automatisation,productivité,mails,agenda`
- **Description complète :**

```text
Ruzu est ton gardien IA — ta maison numérique privée qui veille sur tes outils et agit pour toi pendant que tu vis.

Contrairement aux assistants cloud qui gardent tes mails, tes cookies et ta mémoire sur leurs serveurs, Ruzu reste chez toi et te laisse brancher l’IA de ton choix.

POURQUOI RUZU EST DIFFÉRENT
• Libre de ton IA : utilise l’IA que tu connais déjà (Gemini, Claude, ChatGPT et autres moteurs compatibles) et change-en quand tu veux — tu gardes ta mémoire, ton fil et toutes tes connexions.
• Un seul fil simple qui agit vraiment : écris, dicte à la voix, envoie des captures d’écran et reçois des réponses visuelles claires (tableaux, chiffres clés, graphiques) directement dans la conversation.
• Tes vrais outils connectés en 1 tap : Gmail, Agenda, Drive, Docs, Sheets, e-mails IMAP/SMTP, Notion, Linear, Figma, GitHub, Slack, Stripe… Ruzu consulte, prépare, organise et agit en arrière-plan.
• Veilles proactives & rappels : demande en une phrase un brief quotidien ou une alerte silencieuse dès qu’un message important arrive.
• Mots de passe protégés : Ruzu se connecte via Face ID et chiffrement de bout en bout — l’IA ne voit jamais tes mots de passe.
• Essai immédiat sans rien configurer : touche « Essayer la démo » dès l’ouverture pour explorer toute l’application.

PRIVÉ PAR CONCEPTION
• Tes conversations, fichiers et sessions restent dans ton espace privé (serveur personnel déployé en 3 minutes).
• Jetons chiffrés dans le Trousseau iOS (Keychain) et révocables en 1 tap.
• Zéro publicité, zéro traceur, zéro revente de données.

Pour les profils techniques : compatible avec tout serveur Ubuntu, connecteurs MCP et agents ACP (AGY, Claude Code, Codex, OpenCode). Guide : https://ruzu.me
```

---

## 2. App Store Metadata (English — `en-US`)

- **Name (≤ 30 chars):** `Ruzu — Your AI Keeper` *(21 chars)*
- **Subtitle (≤ 30 chars):** `Your private digital home` *(25 chars)*
- **Promotional Text (≤ 170 chars):** `Plug in your AI of choice (Gemini, Claude, ChatGPT…), connect your real apps in 1 tap, and let Ruzu watch and act for you — privately.`
- **Keywords (≤ 100 chars):** `ai,assistant,keeper,private,gemini,claude,chatgpt,automation,productivity,email,calendar,vault`
- **Full Description:**

```text
Ruzu is your AI Keeper — your private digital home that watches over your tools and gets things done while you live your life.

Unlike cloud assistants that keep your emails, sessions, and memory on their servers, Ruzu stays yours and lets you plug in the AI you already love.

WHAT MAKES RUZU DIFFERENT
• Powered by the AI you choose: bring your favorite AI (Gemini, Claude, ChatGPT, and other compatible engines) and switch anytime without losing your memory, chat history, or connected apps.
• One calm thread that actually takes action: type, speak, share screenshots, and get rich inline visuals (KPI cards, tables, native charts) right inside your conversation.
• 1-tap connections to your real tools: Gmail, Calendar, Drive, Docs, Sheets, IMAP/SMTP email, Notion, Linear, Figma, GitHub, Slack, Stripe, and more — working together in one place.
• Proactive watchers & gentle alerts: ask in plain language for daily briefs or quiet notifications whenever something important arrives.
• Zero-exposure logins: Ruzu signs in with Face ID and end-to-end encrypted handoff — the AI never sees your passwords.
• Try it right away: tap "Try the demo" on launch to explore the full experience with zero setup.

PRIVATE BY DESIGN
• Your conversations, files, and sessions stay in your own private space (3-minute personal server setup).
• Per-device tokens encrypted in iOS Keychain and revocable in 1 tap.
• No ads, no trackers, no data resale.

For power users: runs on any Ubuntu server and bridges MCP connectors and ACP agents (AGY, Claude Code, Codex, OpenCode). Setup guide: https://ruzu.me
```

---

## 3. URLs, Prix & Confidentialité App Store

- **Support URL :** `https://ruzu.me/support/`
- **Privacy Policy URL :** `https://ruzu.me/privacy/`
- **Marketing URL :** `https://ruzu.me`
- **Prix :** Gratuit (0 €, aucun achat intégré — 100 % conforme Guideline 3.1.1).
- **App Privacy (Nutrition Label) :** **Data Not Collected** (*Données non collectées* — client auto-hébergé vers le serveur privé de l’utilisateur ; aucune télémétrie ni donnée envoyée à l’éditeur).
- **Export Compliance (ITSAppUsesNonExemptEncryption) :** Utilise uniquement TLS/HTTPS standard et le chiffrement OS standard (CryptoKit / Keychain).

---

## 4. Notes de révision Apple (App Review Notes — Guideline 2.1 & 4.2)

Copie-colle ce texte en anglais dans **App Review Information → Notes** :

```text
Ruzu is a free, 100% native SwiftUI private companion app (similar to Home Assistant Companion or Immich) allowing users to connect to their own personal server over strict HTTPS (ATS enabled). Both English and French localizations are supported automatically based on iOS system language.

HOW TO TEST WITHOUT SETTING UP A SERVER (NO LOGIN / NO 2FA REQUIRED):
1. Launch Ruzu.
2. On the welcome screen ("Connect your Ruzu" / "Connecte ton Ruzu"), tap "Try the demo" ("Essayer la démo") at the bottom.
3. This opens the built-in interactive demo thread immediately with rich inline visual cards and sample prompts.
4. Send "Connect me to ElevenLabs" (or tap the starter prompt) to test the native 1-tap sign-in sheet with collapsible options.
5. Tap the top-right Settings gear icon, then open the "Accounts & Vault" ("Comptes & Coffre") tab to inspect connected accounts, vault settings, and test disconnecting a site.
6. Tap "Switch server" ("Changer de serveur") in Settings → General to return to the AVFoundation QR code scanner and manual HTTPS URL onboarding screen.

NATIVE CAPABILITIES (GUIDELINE 4.2):
- 100% native SwiftUI UI, Keychain encrypted token storage, AVFoundation QR pairing (ruzu://pair), Face ID biometric authorization, CryptoKit P-256 / AES-GCM blind credential handoff, native Speech transcription, PhotosUI, WidgetKit, Share Extension, AppIntents / Siri Shortcuts, and APNs remote notifications.
- Free app with zero in-app purchases, zero subscription sales, and zero links to external purchasing flows.
```

---

## 5. Assets visuels iOS prêts dans `store/assets/`

- **Icône App Store (1024 × 1024 PNG) :** `store/assets/appstore-icon-1024.png` (déjà intégrée dans `ios/Dot/Assets.xcassets/AppIcon.appiconset/`).
- **Captures iPhone 6.7" (`1290 × 2796` PNG) — FR :**
  1. `store/assets/ios-screenshot-1-onboarding.png`
  2. `store/assets/ios-screenshot-2-visuals.png`
  3. `store/assets/ios-screenshot-3-choice.png`
  4. `store/assets/ios-screenshot-4-shield.png`
- **Captures iPhone 6.7" (`1290 × 2796` PNG) — EN :**
  1. `store/assets/en/ios-screenshot-1-onboarding.png`
  2. `store/assets/en/ios-screenshot-2-visuals.png`
  3. `store/assets/en/ios-screenshot-3-choice.png`
  4. `store/assets/en/ios-screenshot-4-shield.png`

---

## 6. Déploiement automatisé TestFlight / App Store via GitHub Actions

Le workflow `.github/workflows/ios-testflight.yml` utilise la **signature cloud automatique Xcode** via la clé API App Store Connect (il signe automatiquement les 3 targets : `Dot`, `RuzuShareExtension` et `RuzuWidget`).

### Secrets GitHub requis (`Settings → Secrets → Actions`)
| Secret | Statut | Comment l’obtenir |
| :--- | :--- | :--- |
| `APPLE_TEAM_ID` | Configuré (`M4LK7C6S84`) | Déjà en place |
| `APP_STORE_CONNECT_API_KEY_ID` | À ajouter | App Store Connect → *Utilisateurs et accès → Intégrations → Clés* (rôle **App Manager**) |
| `APP_STORE_CONNECT_ISSUER_ID` | À ajouter | Affiché en haut de la page *Intégrations → Clés* |
| `APP_STORE_CONNECT_API_KEY_B64` | À ajouter | Contenu base64 du fichier `AuthKey_XXXX.p8` téléchargé |
| `APPLE_CERT_P12_B64` | À ajouter | Certificat **Apple Distribution** converti en `.p12` base64 (CSR généré localement) |
| `APPLE_CERT_PASSWORD` | À ajouter | Mot de passe choisi lors de l’export `.p12` |

Une fois ces secrets ajoutés :
```bash
gh workflow run ios-testflight.yml -f deploy_testflight=true
```
L’IPA signé (`Dot` + `RuzuShareExtension` + `RuzuWidget`) arrive automatiquement dans **App Store Connect → TestFlight** en ~8 minutes, prêt pour un lien public TestFlight ou une soumission directe à l’App Store.
