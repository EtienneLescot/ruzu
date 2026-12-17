# Reverse Engineering & Matrice de Parité Zéro Friction (`agy-dots` vs Dots / Meta Muse / Grokbot)

Objectif directeur : reproduire — et dépasser sur l'écosystème Google / Gemini Pro Ultra — l'expérience **zéro friction** de **OpenAI Dots**, **Meta Muse** et **Grokbot**, avec une architecture 100 % souveraine (Docker + Tailscale + apps natives Kotlin/Compose & Swift/SwiftUI).

---

## 1. Matrice fonctionnelle (État actuel vs Cibles)

| Capacité | OpenAI Dots | Meta Muse | Grokbot (xAI) | `agy-dots` (Actuel) | Prochaine étape zéro friction |
| :--- | :--- | :--- | :--- | :--- | :--- |
| **App Mobile 100 % Native** | iOS / Android | iOS / Android / Messenger / WA | iOS / Android / Desktop | **Fait** (Kotlin Compose + SwiftUI) | Widgets écran d'accueil + Share Sheet natif |
| **VM & Navigateur persistant** | Cloud VM + Browser | Muse Secure VM + Browser | Persistent Cloud Computer | **Fait** (Docker Chromium/Selkies + Playwright MCP + CUA X11) | Multi-profils & snapshots de session |
| **Reprise de main Live Browser** | In-app take control | In-app take control | In-app remote view | **Fait** (`WebView` / `WKWebView` + bouton *C'est bon*) | Mini-preview live en temps réel dans la carte chat |
| **Coffre-fort Zero-Knowledge & Login 2FA Mobile** | 1Password for Agents (payant) | Secure Store + Sentinel + 1Password | Shared VM Vault | **Fait** (Login + 2FA + Passkey 100 % sur le téléphone via `WebView`/`WKWebView` + transfert de session chiffré ECDH-P256 → CDP `Network.setCookie` + Biométrie, **zéro copie locale**) | Audit log détaillé + Sentinel paiements/emails |
| **Intégration Google Password Manager** | Non | Non | Non | **Fait (Synchro live · Zéro doublon)** : Extension Google Password Manager dans le Chrome officiel de la VM (`google-chrome-stable` + Chrome Sync + `URLBlocklist` anti-dump) avec `gpm_login` & `gpm_signup` (création de compte + mot de passe fort sauvé en live dans GPM) | Extensions futures Microsoft, Apple Passwords, 1Password, Bitwarden |
| **Garde-fous d'actions sensibles (Sentinel)** | Confirmation paiement / envoi | Sentinel network boundary | Confirmation par outil | **Partiel** (approbation biométrique sur login) | **Priorité S2** : Approbations biométriques pour achats, emails sortants, suppressions et commandes shell sensibles |
| **Mémoire longue & Règles persistantes** | Dot Memory + Custom Rules | Personal Memory | Per-bot memory | **À faire** | **Priorité S2** : Mémoire structurée éditable dans l'app native (`Préférences`, `Identité`, `Règles`) injectée dans le contexte ACP |
| **Routines planifiées (Cron)** | Scheduled tasks | Background tasks | Scheduled triggers | **Fait** (CRUD + exécution manuelle + push) | Création de routines en langage naturel par l'agent + historique d'exécution détaillé |
| **Routines apprises ("Show Once")** | Non | Partiel | **Learned Routines** | **À faire** | **Priorité S3** : Enregistreur d'actions dans le Live Browser → rejouable comme skill ACP |
| **Espaces / Agents nommés** | Multi-Dots | Spaces (Famille, Voyage…) | Roster d'équipiers nommés | Fil unique (`main`) | **Priorité S3** : Multi-espaces / multi-sessions ACP parallèles (`Perso`, `Travail`, `Voyages`, `Veille`) |
| **Connecteurs natifs (Google Workspace)** | 4 000+ apps | Meta + connecteurs | Slack / Teams | Playwright + CUA uniquement | **Priorité S4** : MCP Gmail / Calendar / Drive OAuth zéro friction (lecture + brouillons validés par biométrie) |
| **Voix temps réel bidirectionnelle** | Voice mode | Voice | Voice | Dictée vocale native (`fr-FR`) | **Priorité S4** : Mode vocal continu mains libres (Gemini Live / STT+TTS streaming faible latence) |
| **Push natifs mobiles** | APNs / FCM | APNs / FCM | APNs / FCM | **Fait côté hub** (APNs HTTP/2 ES256 + FCM HTTP v1) | Activation clés `.p8` Apple + `google-services.json` Firebase |

---

## 2. Zoom Sécurité : Pourquoi notre tunnel d'authentification bat l'existant

1. **Zéro stockage serveur et zéro doublon** : Contrairement aux vaults tiers, `agy-hub` ne stocke **jamais** aucun mot de passe ni cookie de session dans SQLite ou sur le disque de la VM, et l'app mobile ne duplique pas tes coffres.
2. **Zéro visibilité pour le LLM (`agy acp`)** :
   - Le serveur MCP `vault` ([vault-mcp.ts](../server/src/vault-mcp.ts)) n'expose que `gpm_status`, `gpm_login` et `gpm_signup`.
   - Aucune route interne ni outil MCP ne renvoie de mot de passe, de cookie ou de jeton en clair.
3. **Login + 2FA 100 % sur le téléphone & transfert de session chiffré** :
   - Pour tout site web (y compris avec 2FA SMS, Authenticator ou Passkey), Dot ouvre la vraie page de connexion dans un `WebView` / `WKWebView` natif sur le téléphone (Google Password Manager, auto-remplissage SMS et WebAuthn/Passkey natifs — sans jamais ouvrir le navigateur de la VM).
   - Après validation biométrique (**BiometricPrompt / Face ID**), les cookies de session (y compris `HttpOnly`) et le WebStorage strictement bornés au domaine approuvé sont chiffrés par une clé **ECDH P-256** jetable (HKDF-SHA256 + AES-256-GCM + AAD `approvalId|approvedDomain`), injectés dans Chrome VM via CDP `Network.setCookie`, puis effacés de la RAM et du téléphone.
4. **Intégration Google Password Manager en direct (Chrome officiel)** :
   - Pour la connexion sans friction et la création de comptes (`gpm_signup`), le profil Chrome officiel persistant de la VM synchronise en direct avec Google Password Manager (avec `URLBlocklist` bloquant `chrome://password-manager/*` et `passwords.google.com/*`).

---

## 3. Reverse Engineering continu avec `morluto/rea`

`rea-agents@7.1.0` est installé et opérationnel côté hôte (`285` outils MCP disponibles) pour inspecter des apps Android/iOS/Web cibles (protocoles d'approbation, schémas de cartes UI, stratégies de streaming, gestionnaires de sessions, connecteurs) afin d'affiner chaque sprint ci-dessous :

- **Sprint 2 (Mémoire + Sentinel étendu)** : Écran natif **Mémoire & Règles** + garde-fous biométriques généralisés (paiements, envoi d'emails, suppressions).
- **Sprint 3 (Multi-Spaces + Learned Routines)** : Sessions ACP multiples par espace + enregistrement d'une démonstration navigateur rejouable en routine.
- **Sprint 4 (Connecteurs Google + Voix Live + Nouveaux gestionnaires)** : MCP Gmail/Calendar/Drive, mode voix continu, et connecteurs dédiés Microsoft / Apple Passwords / 1Password / Bitwarden.
