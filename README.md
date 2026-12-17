<div align="center">

<img src="brand/ruzu-icon-squircle.svg" alt="Ruzu" width="84" height="84" />

# ruzu

**Your sovereign, autonomous personal assistant — running on your own VM.**  
*Zero friction on mobile, zero shared passwords, powered by your own Gemini subscription.*

[![Website](https://img.shields.io/badge/web-ruzu.me-B83A24?style=flat-square)](https://ruzu.me)
[![Android](https://img.shields.io/badge/Android-Kotlin%20%2B%20Compose-18241B?style=flat-square&logo=android&logoColor=A8C69C)](android/)
[![iOS](https://img.shields.io/badge/iOS-Swift%20%2B%20SwiftUI-18241B?style=flat-square&logo=apple&logoColor=EEF0E6)](ios/)
[![Self-Hosted](https://img.shields.io/badge/HTTPS-Auto%20TLS%20(sslip.io%20%7C%20Tailscale)-18241B?style=flat-square)](iac/)

<br />

<img src="docs/images/ruzu-mobile-showcase.jpg" alt="Ruzu — Native mobile screens (QR Onboarding, 1-Tap Login Choice, Vaults & Connected Sites)" width="100%" />

</div>

---

## How It Works (3 Minutes End-to-End)

| Step | What you do | Time |
| :---: | :--- | :---: |
| **1** | **Deploy your VM** — paste 1 prompt into your AI agent (or 3 clicks on any Ubuntu `x86_64` VPS) | ~3 min |
| **2** | **Install the native Ruzu mobile app** (Android / iOS) | 15 s |
| **3** | **Scan the one-time QR code** printed by your VM (`sudo ruzu-pair`) → **Done.** | 10 s |

- **No domain to buy:** Automatic Let's Encrypt HTTPS on `https://<your-ip>.sslip.io` (or zero open ports via Tailscale Serve).
- **Zero friction:** Ruzu browses in the background, handles 1-tap logins via **Google Password Manager** or biometric E2EE handoff, and never makes you open a browser unless a CAPTCHA or 3D Secure check appears.
- **100% sovereign:** Your browser sessions, history, and vaults live strictly on **your** VM.

---

## Deploy Your VM

### Option 1 · With Your AI Agent — Copy-Paste 1 Prompt *(Recommended)*

Works out of the box with **Antigravity, Claude Code, Codex, Cursor, and Gemini CLI**. Just paste this prompt:

```text
Clone https://github.com/EtienneLescot/ruzu and follow the skill at .agents/skills/ruzu-deploy/SKILL.md to deploy my personal Ruzu assistant on a VM.
```

The provider-agnostic **[`ruzu-deploy`](.agents/skills/ruzu-deploy/SKILL.md)** skill handles everything end-to-end:
1. Detects your local tools (`ssh`, `hcloud`, `scw`, `doctl`, `gcloud`, `aws`, `terraform`, SSH keys) and asks for your provider (**OVHcloud**, **Hetzner**, **Scaleway**, **DigitalOcean**, **GCP/AWS**, or any **existing Linux VPS**).
2. Loads the matching provider playbook ([OVHcloud](.agents/skills/ruzu-deploy/references/ovhcloud.md), [Hetzner](.agents/skills/ruzu-deploy/references/hetzner.md), [Scaleway](.agents/skills/ruzu-deploy/references/scaleway.md), [DigitalOcean](.agents/skills/ruzu-deploy/references/digitalocean.md), [GCP/AWS](.agents/skills/ruzu-deploy/references/gcp-aws.md), [Existing VPS](.agents/skills/ruzu-deploy/references/existing-vps.md)), checks live availability & pricing before creating any billable server, installs Docker + Chrome/CUA + Caddy HTTPS, verifies strict TLS, and walks you through `sudo ruzu-auth` and the QR code (`sudo ruzu-pair`).

---

### Option 2 · Cloud-Init in 3 Clicks *(No Local Tools)*

100% provider-agnostic — works on **any `x86_64` Ubuntu 24.04 / 26.04 VM (4 vCPU / 8 GB RAM recommended)**:

1. Create an **Ubuntu 24.04 / 26.04 `x86_64`** server *(4 vCPU / 8 GB RAM recommended — e.g. OVHcloud `VPS-2` / `d2-8`, Hetzner `CX33` / `CPX32`, Scaleway, DigitalOcean, etc.)*.
2. If your provider supports **Cloud-Init / User Data**, paste **[`iac/cloud-init.yaml`](iac/cloud-init.yaml)** *(otherwise use Option 3 below over SSH)*:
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
3. Boot the server, wait ~3 minutes, then SSH in for the **only 2 commands**:
   ```bash
   sudo ruzu-auth   # 1. Sign in to Gemini once (headless OAuth URL + code)
   sudo ruzu-pair   # 2. Print the one-time QR code to scan in the Ruzu app
   ```

> **Maximum privacy tip:** If you prefer **zero open public web ports** (access exclusively over your private Tailscale tailnet), set `RUZU_HTTPS_MODE="tailscale"` instead of `"sslip"` (then run `sudo tailscale up` after boot).

---

### Option 3 · On Any Existing Ubuntu / Debian `x86_64` VPS (1 Command)

```bash
git clone https://github.com/EtienneLescot/ruzu.git /opt/ruzu && sudo bash /opt/ruzu/iac/install.sh
```

The installer asks **one question** (automatic `sslip.io` HTTPS, private `Tailscale`, or your own domain), sets up Docker + UFW + TLS, and prints your pairing QR code.

---

### Option 4 · Terraform (Hetzner Cloud or OVHcloud Public Cloud)

<details>
<summary><strong>Hetzner Cloud</strong></summary>

```bash
cd iac/terraform/hetzner
cp terraform.tfvars.example terraform.tfvars   # Add your Hetzner API token + SSH key
terraform init && terraform apply
```

</details>

<details>
<summary><strong>OVHcloud Public Cloud</strong></summary>

```bash
cd iac/terraform/ovh
cp terraform.tfvars.example terraform.tfvars
source openrc.sh
terraform init && terraform apply
```

</details>

→ Full deployment guide, custom domain setup, and troubleshooting in **[`iac/README.md`](iac/README.md)**.

---

## Pair Your Phone

1. Open the **Ruzu** app on Android or iOS.
2. Tap **Scan QR code** and point at the QR code printed by `sudo ruzu-pair`.
   - *(You can also enter your VM HTTPS URL manually, or tap **Try demo** before setting up a VM.)*
3. **Done.** Your phone exchanges a revocable device token encrypted in Android Keystore / iOS Keychain.

---

## Native API Connectors & Sentinel (Agent-Agnostic)

Ruzu pairs its background VM browser with **fast native API connectors** owned directly by your hub (`ruzu-hub`) and exposed over standard **MCP** (`mcpServers` via ACP) — so every connector works identically across **AGY**, **Claude**, **Codex**, **OpenCode**, or any future ACP agent:

- **Google Workspace** *(Gmail, Calendar, Drive, Docs, Sheets)* — supports **both** sovereign per-user OAuth (**BYO Google Client ID** with direct `https://<your-vm>/api/connectors/google/callback`, zero shared limits) **and** zero-config 1-tap OAuth via the stateless relay [`auth.ruzu.me`](auth-relay/).
- **Universal Email (IMAP / SMTP)** — Gmail (App Password), iCloud Mail, Outlook/Office 365, OVHcloud Mail, Fastmail, or any custom IMAP/SMTP server, with zero Google OAuth limits.
- **Fast Web Fetch (`web_fetch`)** — SSRF-hardened HTML/JSON reader (< 1 s without spawning Chrome).
- **Sentinel 1-Tap Approvals** — every connector supports per-connector autonomy (`Read-only`, `Ask before write` [default], `Autonomous`). Write actions (sending email, creating events, appending spreadsheet rows) push a native mobile preview card (`Send`, `Save as draft`, `Cancel`) while keeping all tokens encrypted at rest (`AES-256-GCM`) exclusively on your VM.

---

## FAQ

- **Do I need to buy a domain name?**  
  No. By default, Ruzu provisions a valid Let's Encrypt TLS certificate on `<your-ip>.sslip.io` (or `*.ts.net` with Tailscale Serve).
- **Who can see my passwords?**  
  Nobody — not even the AI model. Credentials travel through an end-to-end encrypted biometric channel (ECDH P-256 + AES-256-GCM) or stay inside your synced Google Password Manager on your private VM browser.
- **Can I revoke a lost phone?**  
  Yes — in a single command on your VM (`DELETE /api/pair/devices/:id`), without affecting your other devices.
- **Why `x86_64` and 8 GB RAM?**  
  Ruzu runs official Linux Google Chrome (`lscr.io/linuxserver/chrome`, `amd64`-only) with persistent Google Password Manager sync alongside `cua-driver`, `agy acp`, `@playwright/mcp`, and Caddy.
- **How much does hosting cost?**  
  Typically **~€8–12/month** on a European 4 vCPU / 8 GB RAM `x86_64` VPS (e.g. OVHcloud `VPS-2`, Hetzner `CX33`, Netcup `VPS 1000`). The Ruzu app itself is free.

---

## For Developers

| Directory | Contents |
| :--- | :--- |
| [`.agents/skills/ruzu-deploy/`](.agents/skills/ruzu-deploy/) | Provider-agnostic AI deployment skill + playbooks (OVHcloud, Hetzner, Scaleway, DigitalOcean, GCP/AWS, generic VPS) |
| [`android/`](android/) | 100% native Android app (`me.ruzu.app` · Kotlin, Jetpack Compose, Google Code Scanner, Biometric, Keystore) |
| [`ios/`](ios/) | 100% native iOS app (`me.ruzu.app` · Swift 5.10, SwiftUI, AVFoundation QR, strict ATS, XcodeGen) |
| [`server/`](server/) | Node 24 / TypeScript hub (`agy-hub`), `ruzu://pair` QR pairing, blind vault MCP & WebSocket |
| [`docker/`](docker/) | Chrome/CUA browser container + CDP proxy |
| [`iac/`](iac/) | 3-click Cloud-Init, `install.sh`, Caddy HTTPS overlay, and Terraform modules |
| [`auth-relay/`](auth-relay/) | Stateless zero-storage Cloudflare Worker Google OAuth relay (`auth.ruzu.me`) |
| [`push-relay/`](push-relay/) | Stateless zero-knowledge Cloudflare Worker push relay (`push.ruzu.me`) |
| [`site/`](site/) | Public landing page, Privacy Policy & Support site for `ruzu.me` |
| [`store/`](store/) | Google Play & App Store listings, assets, and review checklists |

<details>
<summary><strong>Run locally (Docker Compose) & build native apps</strong></summary>

```bash
# Local stack
docker compose up -d --build
docker compose exec agy-hub node /app/dist/pair-cli.js https://<your-url>

# Server tests
cd server && npm ci && npm run typecheck && npm test

# Android build (debug APK & signed Play Store AAB)
cd android && ./gradlew testDebugUnitTest assembleDebug
# Release AAB for Google Play: ./gradlew bundleRelease

# iOS project (macOS + XcodeGen)
cd ios && brew install xcodegen && xcodegen generate && open Ruzu.xcodeproj
```

</details>
