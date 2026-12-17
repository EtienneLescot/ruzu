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
• Navigation autonome en arrière-plan : Ruzu ouvre des sites, recherche, récupère des documents et exécute tes routines programmées.
• Connexions en 1 tap sans exposer tes mots de passe : intégration avec Google Password Manager et tunnel chiffré de bout en bout (ECDH P-256 + AES-256-GCM) validé par empreinte digitale.
• Zéro bruit technique : interface épurée conçue pour mobile, modales de choix 1-tap et codes 2FA qui survivent au multitâche.
• Dictée vocale et partage d’images : parle naturellement à Ruzu ou envoie une capture d’écran.
• Essai immédiat sans serveur : utilise le bouton « Essayer la démo » dès l’ouverture pour découvrir l’interface.

CONFIDENTIALITÉ & SOUVERAINETÉ
• 100 % auto-hébergé (Bring Your Own Server).
• Jetons d’appareil chiffrés localement dans Android Keystore et révocables individuellement.
• Zéro publicité, zéro traceur, zéro revente de données.

Guide de déploiement VM en 3 clics : https://ruzu.me
```

## 2. Informations principales (English — `en-US`)

- **App name (≤ 30 chars):** `Ruzu — Self-Hosted AI` *(21 chars)*
- **Short description (≤ 80 chars):** `Connect your own VM and run your private autonomous personal assistant in 1 tap.` *(80 chars)*
- **Full description:**

```text
Ruzu is your private, zero-friction autonomous personal assistant — running entirely on your own VM.

Deploy your personal server in 3 minutes on Hetzner, OVHcloud, Scaleway, or any Ubuntu VPS, scan your one-time QR pairing code in the Ruzu app, and start delegating web tasks, logins, and routines from your phone.

KEY FEATURES
• Autonomous web tasks & scheduled routines running on your own private VM.
• 1-tap secure logins with Google Password Manager and end-to-end encrypted biometric credential handoff (ECDH P-256 + AES-256-GCM) — the AI never sees your passwords.
• Clean, distraction-free native mobile UI with multitasking-safe 2FA & choice modals.
• Voice dictation and image attachments.
• Built-in interactive Demo Mode ("Essayer la démo") to explore the app right away without a server.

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
| **Accès à l’application (App Access)** | *Une partie ou la totalité des fonctionnalités est soumise à des restrictions* → Ajouter une instruction **« Mode Démo intégré »** : *« Sur l’écran d’accueil « Connecte ton Ruzu », appuyez sur « Essayer la démo » en bas de l’écran. Aucune VM, aucun compte et aucun code 2FA requis. Une fois dans le fil, envoyez « Connecte-moi à ElevenLabs » pour tester la modale native 1-Tap et ouvrez l’icône Bouclier pour tester la gestion des connexions. »* |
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
- **Captures téléphone (1080 × 1920 PNG) :** `store/assets/screenshot-1-onboarding.png`, `screenshot-2-choice.png`, `screenshot-3-shield.png`
- **Bundle signé Google Play (`.aab`) :** `android/app/build/outputs/bundle/release/app-release.aab`
