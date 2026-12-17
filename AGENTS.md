# AGENTS.md — Deploying **Ruzu** (`ruzu.me`) from Scratch

When a user hands you this repository and asks to deploy their personal **Ruzu** assistant on a VM, **read and follow the full provider-agnostic skill at [`.agents/skills/ruzu-deploy/SKILL.md`](.agents/skills/ruzu-deploy/SKILL.md)** (which includes dedicated provider playbooks for OVHcloud, Hetzner, Scaleway, DigitalOcean, GCP/AWS, and any existing Linux VPS).

---

## 1. Strict Hardware & OS Requirements (Any Cloud / VPS)

- **Architecture:** **`x86_64` (`amd64`) MANDATORY** — ARM64 will fail because `lscr.io/linuxserver/chrome` (official Linux Google Chrome with Google Password Manager sync) is `amd64`-only.
- **OS:** **Ubuntu 24.04 LTS** (or Debian 12).
- **Recommended size:** **4 vCPU / 8 GB RAM / ≥ 60–80 GB NVMe SSD** (Chrome + KasmVNC `shm_size: 1 GB` + `cua-driver` + `agy acp` + `@playwright/mcp` + Caddy). 4 GB RAM is tight during Docker build and multi-tab browsing.
- **Firewall / Ports:**
  - Default `sslip` or `domain` HTTPS mode: open inbound TCP `22`, `80`, `443` and UDP `443` (HTTP/3).
  - Private `tailscale` mode: open inbound TCP `22` only (zero public web ports).

---

## 2. Deployment Paths (Stay Provider-Agnostic)

Ask or detect which path matches the user's setup, and **always confirm the exact live price with the user before creating any billable VM**.

### Path A · Existing Ubuntu 24.04 VPS / Server (OVH VPS-2, Hetzner, Scaleway, bare metal, etc.)
If the user gives you an IP + SSH access:
```bash
ssh root@<VM_IP> '
  set -euo pipefail
  apt-get update -qq && apt-get install -y -qq git curl ca-certificates
  [ -d /opt/ruzu/.git ] || git clone https://github.com/EtienneLescot/ruzu.git /opt/ruzu
  cd /opt/ruzu
  RUZU_NONINTERACTIVE=1 RUZU_HTTPS_MODE=sslip TZ=Europe/Paris bash /opt/ruzu/iac/install.sh
'
```
*(Use `sudo` when connecting as a non-root user such as `ubuntu` or `debian`.)*

### Path B · Provisioning a New VM via Cloud API / Terraform / Cloud-Init
- **Check live availability & pricing first** — cloud providers frequently change/retire SKUs (for example, Hetzner `cpx31` / `cx32` are legacy and `cx33` can be temporarily out of stock in some EU locations; pick the cheapest **available** `x86_64` 4 vCPU / 8 GB RAM tier in the user's chosen region, such as Hetzner `cx33` or fallback `cpx32`, OVH Public Cloud `d2-8`, etc.).
- Ensure an SSH key exists locally (`~/.ssh/id_ed25519.pub`) and attach it to the VM.
- Pass [`iac/cloud-init.yaml`](iac/cloud-init.yaml) as `user_data` (or use the optional Terraform modules in [`iac/terraform/hetzner/`](iac/terraform/hetzner/) or [`iac/terraform/ovh/`](iac/terraform/ovh/)).
- If Cloud-Init is not supported by the provider (e.g. standard OVH VPS), boot Ubuntu 24.04 with SSH access and run Path A.

---

## 3. Mandatory Verification Before Handing Back to the User

Run these checks over SSH once installation finishes:

1. **Wait for Cloud-Init (if used):**
   ```bash
   cloud-init status --wait
   ```
   *(If anything fails, inspect `/var/log/cloud-init-output.log`.)*
2. **Verify all containers are healthy:**
   ```bash
   cd /opt/ruzu && docker compose -f docker-compose.yml -f iac/docker-compose.prod.yml --profile caddy ps
   ```
   Expected healthy/running services: `browser`, `cdp-proxy`, `agy-hub`, and `caddy` (in `sslip`/`domain` mode).
3. **Verify public HTTPS with strict TLS (never `-k`):**
   ```bash
   curl -fsS "https://$(curl -4 -fsS https://api.ipify.org | tr '.' '-').sslip.io/api/health"
   ```
   Wait up to ~30 seconds if Caddy is still issuing the Let's Encrypt certificate on first boot. Response must include `"ok":true`.
4. **Check Gemini (`agy`) authentication:**
   ```bash
   sudo ruzu-auth --status
   ```
   If exit code is non-zero, tell the user to run **`sudo ruzu-auth`** once interactively over SSH (it runs `agy login --no-browser`, prints a Google OAuth URL, accepts the pasted authorization code, and restarts `agy-hub`).
5. **Generate the one-time mobile pairing QR code:**
   ```bash
   sudo ruzu-pair
   ```
   Present the generated `ruzu://pair?...` URI / QR code and HTTPS URL so the user can scan it in the **Ruzu** Android/iOS app.

---

## 4. Safety Rules

- **Never** run `docker compose down -v` (destroys persistent Chrome profile, Gemini auth state, and SQLite history).
- **Never** print, log, or commit `.env`, `AGY_DOTS_TOKEN`, cloud API tokens, `android/keystore.properties`, or `*.jks` files.
- **Never** bypass login/CAPTCHA/payment gates; pause and ask the user to confirm billing or complete interactive OAuth.
