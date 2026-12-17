---
name: ruzu-deploy
description: >-
  End-to-end, provider-agnostic deployment skill for Ruzu (ruzu.me). Guides any
  coding agent to provision or connect to an x86_64 Ubuntu 24.04/26.04 VM
  (OVHcloud, Hetzner, Scaleway, DigitalOcean, GCP/AWS, or any existing Linux
  VPS), install the Docker + Chrome/CUA + Caddy HTTPS stack, verify live strict
  TLS, sign in to Gemini (`sudo ruzu-auth`), and print the one-time mobile QR
  code (`sudo ruzu-pair`).
---

# Ruzu — Zero-Friction VM Deployment Skill (`ruzu-deploy`)

You are deploying **Ruzu** (`https://ruzu.me`), a 100% self-hosted autonomous personal assistant.
Your goal is to take the user **from zero to scanning the one-time pairing QR code in the Ruzu mobile app**, with minimal friction, regardless of which cloud or VPS provider they choose.

---

## 0. Non-Negotiable Hardware & OS Requirements (All Providers)

- **CPU architecture: `x86_64` (`amd64`) MANDATORY.** Never select ARM64 (`CAX`, `Ampere`, `t4g`, etc.): `lscr.io/linuxserver/chrome` (official Linux Google Chrome with Google Password Manager sync) is `amd64`-only.
- **OS: Ubuntu 24.04 / 26.04 LTS** or **Debian 12**. **Never select Windows Server** (adds licensing cost and lacks lightweight native Linux Docker/socket support).
- **Recommended size: 4 vCPU / 8 GB RAM / ≥ 60–80 GB NVMe SSD.** *(4 GB RAM is tight during initial Docker builds and multi-tab Chrome browsing.)*
- **Inbound network ports:**
  - `sslip` *(default — automatic Let's Encrypt HTTPS with zero domain needed)* or `domain` mode: TCP `22`, `80`, `443` + UDP `443`.
  - `tailscale` mode *(zero public web ports)*: TCP `22` only.

---

## 1. Step 1 — Silent Local Discovery (Before Asking Anything)

Run a single quick local check to see what tools and SSH keys already exist:

- **Public SSH key:** `~/.ssh/id_ed25519.pub` (or `~/.ssh/id_rsa.pub`). If missing, offer to generate one (`ssh-keygen -t ed25519`).
- **Installed CLIs:** `ssh`, `terraform`, `hcloud` (Hetzner), `ovhcloud` / `openstack` (OVH), `scw` (Scaleway), `doctl` (DigitalOcean), `gcloud` (GCP), `aws` (AWS).

Never print private keys, passwords, or API tokens.

---

## 2. Step 2 — One Short Routing Question

If the user has not already told you, ask **one concise question**:

1. **Do you already have a Linux VM ready** *(IP + SSH access)*, **or should we provision a new one?**
2. **Which provider?** (`OVHcloud`, `Hetzner`, `Scaleway`, `DigitalOcean`, `GCP / AWS`, or `Existing VPS`)
3. *(Optional, default recommended: `sslip`)* HTTPS mode: automatic zero-domain `<ip>.sslip.io` *(default)*, private `Tailscale`, or your own domain?

---

## 3. Step 3 — Read the Matching Provider Playbook

Read **only** the reference matching the user's provider before acting:

| Provider / Scenario | Playbook |
| :--- | :--- |
| **OVHcloud** (Classic VPS `VPS-2`/`VPS-3` or Public Cloud `d2-8`) | [references/ovhcloud.md](references/ovhcloud.md) |
| **Hetzner Cloud** (`hcloud` CLI, Terraform, or Console Cloud-Init) | [references/hetzner.md](references/hetzner.md) |
| **Scaleway** (`scw` CLI or Console Cloud-Init) | [references/scaleway.md](references/scaleway.md) |
| **DigitalOcean** (`doctl` CLI or Console Cloud-Init) | [references/digitalocean.md](references/digitalocean.md) |
| **Google Cloud / AWS** (`gcloud` / `aws` CLI) | [references/gcp-aws.md](references/gcp-aws.md) |
| **Any existing VPS / other provider** (Netcup, Contabo, bare metal…) | [references/existing-vps.md](references/existing-vps.md) |

---

## 4. Step 4 — Golden Rules During Provisioning

1. **Always check live stock and exact live pricing before creating any billable VM.** Budget EU `x86_64` 8 GB SKUs (such as Hetzner `cx33` or OVHcloud France `VPS-2` Linux) can be temporarily out of stock. Never assume a legacy SKU exists and never click Buy/Pay without explicit user approval.
2. **Always prefer the lowest-friction path:**
   - VM already exists → direct SSH + `iac/install.sh` ([references/existing-vps.md](references/existing-vps.md)).
   - Provider CLI already authenticated → direct creation with `iac/cloud-init.yaml` + local SSH public key.
   - Otherwise → offer API token / CLI, Terraform (`iac/terraform/`), or pasting `iac/cloud-init.yaml` in the provider console.
3. **Never give copy-paste commands with raw placeholders like `<VM_IP>` when you can fill in the real IP!** Once you know the VM's IP, print exact ready-to-run commands.
4. **Never bypass** logins, 2FA, CAPTCHAs, or payment screens; pause cleanly and ask the user to complete those steps directly.

---

## 5. Step 5 — Mandatory End-to-End Verification (Do Not Stop Early!)

Once installation completes (via `cloud-init.yaml` or `iac/install.sh`), run **all** checks below:

1. **If Cloud-Init was used**, wait for clean completion:
   ```bash
   ssh <user>@<VM_IP> "cloud-init status --wait"
   ```
   *(On failure, inspect `sudo tail -n 100 /var/log/cloud-init-output.log` and fix.)*
2. **Verify all 4 containers are up and healthy:**
   ```bash
   ssh <user>@<VM_IP> "cd /opt/ruzu && sudo docker compose -f docker-compose.yml -f iac/docker-compose.prod.yml --profile caddy ps"
   ```
   Expected: `browser` (`healthy`), `cdp-proxy` (`healthy`), `agy-hub` (`healthy`), `caddy` (`Up` in `sslip`/`domain` mode).
3. **Verify public HTTPS with strict TLS (never `-k`; on Windows PowerShell use `curl.exe` instead of `curl`):**
   ```bash
   curl -fsS "https://<DASHED_IP>.sslip.io/api/health"
   ```
   *(Wait 15–30 s if Caddy is still issuing the first Let's Encrypt certificate. On timeout, check both cloud firewall and UFW on TCP 80/443.)*
   Response must include `"ok":true`.
4. **Check Gemini (`agy`) authentication:**
   ```bash
   ssh <user>@<VM_IP> "sudo ruzu-auth --status"
   ```
   - If non-zero exit, guide the user to run the one-time headless OAuth command:
     ```bash
     ssh -t <user>@<VM_IP> "sudo ruzu-auth"
     ```
     This runs `agy login --no-browser`, prints a Google OAuth URL, accepts the pasted code, and automatically restarts `agy-hub`.
5. **Generate the one-time mobile pairing QR code:**
   ```bash
   ssh <user>@<VM_IP> "sudo ruzu-pair"
   ```
   Show the user:
   - The terminal **QR code** and `ruzu://pair?...` URI (single-use, valid 5 min)
   - Their VM's **HTTPS URL** (`https://<dashed-ip>.sslip.io`)
   - Clear instruction: *"Open the Ruzu mobile app → Scan QR code."*

---

## 6. Security & Hygiene

- **Never** run `docker compose down -v` (wipes persistent Chrome profile, Gemini auth, and SQLite history).
- **Never** print, log, or commit `.env`, `AGY_DOTS_TOKEN`, cloud API tokens, or temporary VPS passwords.
- If the VPS was delivered with an initial SSH password (e.g., OVHcloud classic VPS), **install the user's local SSH public key (`~/.ssh/id_ed25519.pub`) immediately on first login** and offer to disable `PasswordAuthentication` in `/etc/ssh/sshd_config` once key-only login is verified.
