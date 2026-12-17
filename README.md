<div align="center">

<img src="brand/ruzu-icon-squircle.svg" alt="Ruzu" width="84" height="84" />

# ruzu

**Ton assistant personnel autonome — souverain sur ta propre VM.**  
*Zéro friction sur mobile, zéro mot de passe partagé, propulsé par ton propre abonnement Gemini.*

[![Site](https://img.shields.io/badge/web-ruzu.me-B83A24?style=flat-square)](https://ruzu.me)
[![Android](https://img.shields.io/badge/Android-Kotlin%20%2B%20Compose-18241B?style=flat-square&logo=android&logoColor=A8C69C)](android/)
[![iOS](https://img.shields.io/badge/iOS-Swift%20%2B%20SwiftUI-18241B?style=flat-square&logo=apple&logoColor=EEF0E6)](ios/)
[![Self-Hosted](https://img.shields.io/badge/HTTPS-Auto%20TLS%20(sslip.io%20%7C%20Tailscale)-18241B?style=flat-square)](iac/)

<br />

<img src="docs/images/ruzu-mobile-showcase.jpg" alt="Ruzu — Écrans mobiles natifs (Onboarding QR, Fil, Modale 1-Tap Recommandé, Coffres & Connexions)" width="100%" />

</div>

---

## Comment ça marche (3 minutes chrono)

| Étape | Ce que tu fais | Temps |
| :---: | :--- | :---: |
| **1** | **Tu crées ta VM** (Hetzner, OVH, Scaleway ou VPS Ubuntu) en collant le bloc Cloud-Init ci-dessous | ~2 min |
| **2** | **Tu télécharges l’app mobile Ruzu** (Google Play / App Store) | 15 s |
| **3** | **Tu scannes le QR code** affiché par ta VM (`sudo ruzu-pair`) → **C’est prêt.** | 10 s |

- **Zéro nom de domaine à acheter :** HTTPS Let’s Encrypt automatique sur `https://<ton-ip>.sslip.io` (ou privé sans port ouvert via Tailscale).
- **Zéro friction :** Ruzu navigue pour toi, gère les connexions en 1 tap avec **Google Password Manager**, et ne te demande jamais d’ouvrir un navigateur (sauf CAPTCHA ou 3D Secure).
- **100 % souverain :** tes sessions, ton historique et tes coffres restent exclusivement sur **ta** VM.

---

## Déployer ta VM en quelques clics

### Option 1 · Avec ton agent IA — 1 seul prompt à coller *(Recommandé)*

Compatible **Antigravity, Claude Code, Codex, Cursor, Gemini CLI**. Colle simplement ce prompt dans ton agent :

```text
Clone https://github.com/EtienneLescot/ruzu et suis la skill .agents/skills/ruzu-deploy/SKILL.md pour déployer mon assistant personnel Ruzu sur ma VM.
```

La skill **[`ruzu-deploy`](.agents/skills/ruzu-deploy/SKILL.md)** s’occupe de tout de manière 100 % agnostique :
1. Elle détecte tes outils locaux (`ssh`, `hcloud`, `scw`, `doctl`, `gcloud`, `aws`, `terraform`, clé SSH) et te demande simplement ton fournisseur (**OVHcloud**, **Hetzner**, **Scaleway**, **DigitalOcean**, **GCP/AWS** ou **VPS déjà existant**).
2. Elle charge le playbook dédié ([OVHcloud](.agents/skills/ruzu-deploy/references/ovhcloud.md), [Hetzner](.agents/skills/ruzu-deploy/references/hetzner.md), [Scaleway](.agents/skills/ruzu-deploy/references/scaleway.md), [DigitalOcean](.agents/skills/ruzu-deploy/references/digitalocean.md), [GCP/AWS](.agents/skills/ruzu-deploy/references/gcp-aws.md), [VPS existant](.agents/skills/ruzu-deploy/references/existing-vps.md)), vérifie les stocks/prix en direct avant tout achat, installe Ruzu + HTTPS automatique, puis t’accompagne jusqu’au `sudo ruzu-auth` et au QR code `sudo ruzu-pair`.

---

### Option 2 · Manuellement en 3 clics chez ton hébergeur *(Cloud-Init)*

100 % agnostique : fonctionne sur **n’importe quelle VM Ubuntu 24.04 `x86_64` (4 vCPU / 8 Go RAM)** — **OVHcloud**, **Hetzner**, **Scaleway**, **DigitalOcean** ou tout VPS Linux :

1. Crée un serveur **Ubuntu 24.04 `x86_64`** *(recommandé : 4 vCPU / 8 Go RAM — ex. OVH `VPS-2` / `d2-8`, Hetzner `CX33` / `CPX32`, etc.)*.
2. Si ton hébergeur supporte **Cloud-Init / User Data**, colle simplement **[`iac/cloud-init.yaml`](iac/cloud-init.yaml)** *(sinon passe directement à l’Option 3 en 1 commande SSH)* :
   ```yaml
   #cloud-config
   package_update: true
   packages: [git, curl, jq, ca-certificates]
   runcmd:
     - |
       set -euo pipefail
       git clone https://github.com/EtienneLescot/ruzu.git /opt/ruzu
       RUZU_NONINTERACTIVE=1 RUZU_HTTPS_MODE="sslip" TZ="Europe/Paris" bash /opt/ruzu/iac/install.sh
   ```
3. Clique sur **Créer le serveur**, attends ~3 minutes, puis connecte-toi en SSH pour les **2 seules commandes** :
   ```bash
   sudo ruzu-auth   # 1. Connecte ton abonnement Gemini (une seule fois)
   sudo ruzu-pair   # 2. Affiche le QR code à scanner dans l'app mobile Ruzu
   ```

> **Astuce confidentialité maximale :** si tu préfères **zéro port public ouvert** (accès uniquement via ton réseau privé Tailscale), remplace simplement `RUZU_HTTPS_MODE="sslip"` par `RUZU_HTTPS_MODE="tailscale"` (puis lance `sudo tailscale up` après le boot).

---

### Option 3 · Sur un VPS Ubuntu / Debian déjà existant (1 commande)

```bash
git clone https://github.com/EtienneLescot/ruzu.git /opt/ruzu && sudo bash /opt/ruzu/iac/install.sh
```

Le script te pose **une seule question** (HTTPS automatique `sslip.io`, privé `Tailscale`, ou ton propre domaine), configure Docker + pare-feu + TLS, et affiche directement le QR code à scanner.

---

### Option 4 · Terraform 1-commande (Hetzner Cloud ou OVHcloud)

Pour provisionner la VM, le pare-feu et Ruzu en Infrastructure-as-Code :

<details>
<summary><strong>Hetzner Cloud (Europe · Falkenstein / Nuremberg)</strong></summary>

```bash
cd iac/terraform/hetzner
cp terraform.tfvars.example terraform.tfvars   # Ajoute ton token API Hetzner + clé SSH
terraform init && terraform apply
```

</details>

<details>
<summary><strong>OVHcloud Public Cloud (France · GRA11 / SBG5)</strong></summary>

```bash
cd iac/terraform/ovh
cp terraform.tfvars.example terraform.tfvars
source openrc.sh
terraform init && terraform apply
```

</details>

→ Guide détaillé, options de domaine personnalisé et dépannage dans **[`iac/README.md`](iac/README.md)**.

---

## Connecter ton téléphone

1. Ouvre l’application **Ruzu** sur Android ou iOS.
2. Appuie sur **Scanner le QR code** et vise le QR affiché par `sudo ruzu-pair`.
   - *(Tu peux aussi appuyer sur **Entrer l’URL de ma VM**, ou **Essayer la démo** avant même de créer une VM.)*
3. **C’est fait.** Le téléphone échange un jeton révocable chiffré dans Android Keystore / iOS Keychain.

---

## Questions rapides

- **Ai-je besoin d’acheter un nom de domaine ?**  
  Non. Par défaut, Ruzu configure un certificat HTTPS Let’s Encrypt valide sur `<ton-ip>.sslip.io` (ou sur `*.ts.net` avec Tailscale).
- **Qui a accès à mes mots de passe ?**  
  Personne — pas même le modèle IA. Tes identifiants transitent par un tunnel chiffré de bout en bout (ECDH P-256 + AES-256-GCM) validé par biométrie, ou via ton Google Password Manager synchronisé dans ton navigateur privé.
- **Puis-je révoquer un téléphone perdu ?**  
  Oui, en un appel sur ta VM (`DELETE /api/pair/devices/:id`), sans changer le mot de passe des autres appareils.
- **Combien coûte l’hébergement ?**  
  Environ **6 à 10 €/mois** sur un petit VPS européen (Hetzner `CPX31`, OVH `d2-8` ou Scaleway). L’application Ruzu elle-même est gratuite.

---

## Pour les développeurs

| Dossier | Contenu |
| :--- | :--- |
| [`android/`](android/) | App Android 100 % native (`me.ruzu.app` · Kotlin, Jetpack Compose, Google Code Scanner, Biometric, Keystore) |
| [`ios/`](ios/) | App iOS 100 % native (`me.ruzu.app` · Swift 5.10, SwiftUI, AVFoundation QR, ATS strict, XcodeGen) |
| [`server/`](server/) | Hub Node 24 / TypeScript (`agy-hub`), appairage QR `ruzu://pair`, blind vault MCP & WebSocket |
| [`docker/`](docker/) | Conteneur navigateur Chromium/CUA + proxy CDP |
| [`iac/`](iac/) | Cloud-Init 3 clics, `install.sh`, overlay Caddy HTTPS et modules Terraform Hetzner / OVH |
| [`site/`](site/) | Page vitrine & Politique de confidentialité pour `ruzu.me` |
| [`store/`](store/) | Fiches, captures et checklists Google Play & App Store |

<details>
<summary><strong>Lancer en local (Docker Compose) & compiler les apps</strong></summary>

```bash
# Stack locale
docker compose up -d --build
docker compose exec agy-hub node /app/dist/pair-cli.js https://<ton-url-tailscale>

# Tests serveur
cd server && npm ci && npm run typecheck && npm test

# Build Android (APK debug & AAB release Play Store)
cd android && ./gradlew testDebugUnitTest assembleDebug
# Pour Google Play (.aab signé) : ./gradlew bundleRelease

# Projet iOS (Mac + XcodeGen)
cd ios && brew install xcodegen && xcodegen generate && open Ruzu.xcodeproj
```

> ⚠️ Ne lance jamais `docker compose down -v` : les volumes `agy_state` (session Gemini), `browser_profile` (Chrome) et `hub_data` (historique SQLite) sont persistants.

</details>
