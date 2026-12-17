# Fiche App Store Connect — **Ruzu** (`me.ruzu.app`)

Tout est prêt pour **App Store Connect** (`https://appstoreconnect.apple.com`) + build depuis ton Mac dans le cloud (ou GitHub Actions `ios-testflight.yml`).

---

## 1. Métadonnées App Store

- **Bundle ID :** `me.ruzu.app`
- **SKU :** `ME_RUZU_APP_IOS`
- **Nom (≤ 30 car.) :** `Ruzu — Assistant IA Souverain`
- **Sous-titre (≤ 30 car.) :** `Assistant privé sur ta VM`
- **Catégorie principale :** Productivité (`Productivity`) · **Secondaire :** Utilitaires (`Utilities`)
- **Mots-clés (≤ 100 car.) :** `assistant,ia,souverain,self-hosted,vm,automatisation,mots de passe,productivité,tailscale,gemini`
- **URL de support :** `https://ruzu.me/support/`
- **URL Politique de confidentialité :** `https://ruzu.me/privacy/`
- **URL Marketing :** `https://ruzu.me`
- **Prix :** Gratuit (0 €, aucun achat intégré — 100 % conforme Guideline 3.1.1).

---

## 2. Notes de révision Apple (App Review Notes — Guideline 2.1 & 4.2)

Copie-colle ce texte en anglais dans **App Review Information → Notes** :

```text
Ruzu is a free, 100% native SwiftUI self-hosted companion app (similar to Home Assistant Companion or Immich) allowing users to connect to their own personal VM over strict HTTPS (ATS enabled).

HOW TO TEST WITHOUT SETTING UP A VM (NO LOGIN / NO 2FA REQUIRED):
1. Launch Ruzu.
2. On the welcome screen ("Connecte ton Ruzu"), tap "Essayer la démo" at the bottom.
3. This opens the built-in interactive demo thread immediately.
4. Send "Connecte-moi à ElevenLabs" (or tap the starter prompt) to test the native 1-tap choice sheet with collapsible options.
5. Tap the top-right Shield icon to inspect the native Vaults & Connected Sites screen and test disconnecting a site.
6. Tap "Connecter ma VM →" at the top to return to the QR code scanner (AVFoundation) and manual HTTPS URL onboarding screen.

NATIVE CAPABILITIES (GUIDELINE 4.2):
- 100% native SwiftUI UI, Keychain encrypted token storage, AVFoundation QR pairing (ruzu://pair), Face ID biometric authorization, CryptoKit P-256 / AES-GCM blind credential handoff, native Speech transcription, PhotosUI, and APNs remote notifications.
- Free app with zero in-app purchases, zero subscription sales, and zero links to external purchasing flows.
```

---

## 3. Build & Upload depuis ton Mac dans le cloud

```bash
git clone https://github.com/EtienneLescot/ruzu.git
cd ruzu/ios
brew install xcodegen
xcodegen generate
open Ruzu.xcodeproj
```

1. Sélectionne le target **Dot** (Bundle ID `me.ruzu.app`, Display Name **Ruzu**) → onglet **Signing & Capabilities** → choisis ta Team Apple Developer.
2. Menu **Product → Archive** → **Distribute App → App Store Connect → Upload**.
3. L’icône **1024 × 1024** est déjà incluse dans `ios/Dot/Assets.xcassets/AppIcon.appiconset/`.
