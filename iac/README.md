# Ruzu VM Deployment Guide (`ruzu.me`)

Pick the path with the lowest friction for you: **1 AI agent prompt**, **3-click Cloud-Init**, **1 SSH command**, or **Terraform**.

**Hardware requirements (all providers):**
- **Architecture:** `x86_64` (`amd64`) mandatory (`lscr.io/linuxserver/chrome` is `amd64`-only)
- **OS:** Ubuntu 24.04 / 26.04 LTS or Debian 12 *(Linux only — do not use Windows Server)*
- **Recommended size:** 4 vCPU / 8 GB RAM / ≥ 60–80 GB NVMe SSD

---

## Method 0 · With Your AI Agent *(Recommended)*

Paste this prompt into Antigravity, Claude Code, Codex, Cursor, or Gemini CLI:

```text
Clone https://github.com/EtienneLescot/ruzu and follow the skill at .agents/skills/ruzu-deploy/SKILL.md to deploy my personal Ruzu assistant on a VM.
```

See [`.agents/skills/ruzu-deploy/SKILL.md`](../.agents/skills/ruzu-deploy/SKILL.md) for the full provider-agnostic workflow and per-provider playbooks.

---

## Method 1 · 3 Clicks on Any Cloud-Init Provider *(No Local Tools)*

- **Hetzner Cloud:** **Add Server** → EU region (`fsn1`/`nbg1`/`hel1`) → **Ubuntu 24.04** → `x86_64` 8 GB (`cx33`, or `cpx32` if `cx33` is temporarily out of stock) → paste [`cloud-init.yaml`](cloud-init.yaml) into **Cloud config**.
- **OVHcloud Public Cloud (`GRA11` / `SBG5`):** **Instances → Create** → **Ubuntu 24.04** → `d2-8` (`4 vCPU / 8 GB RAM`) → paste [`cloud-init.yaml`](cloud-init.yaml) into **Post-installation script (User Data)**.
- **Scaleway / DigitalOcean / GCP / AWS:** select an `x86_64` 8 GB RAM Ubuntu 24.04 instance and attach [`cloud-init.yaml`](cloud-init.yaml) as User Data (open TCP `22`, `80`, `443` and UDP `443`).
- **OVHcloud Classic VPS (`VPS-2`) or any VPS without Cloud-Init:** boot Ubuntu 24.04 / 26.04 and use **Method 2** below.

### Finalize in 2 SSH Commands (All Providers)

```bash
ssh root@<VM_IP>   # (or ssh ubuntu@<VM_IP> on OVH/AWS/GCP)
sudo ruzu-auth     # Sign in to Gemini once (headless OAuth URL + code)
sudo ruzu-pair     # Print the one-time QR code to scan in the Ruzu app
```

---

## Method 2 · 1 Command on Any Existing Ubuntu / Debian VPS

```bash
git clone https://github.com/EtienneLescot/ruzu.git /opt/ruzu
sudo bash /opt/ruzu/iac/install.sh
```

The installer lets you choose your HTTPS exposure mode:

| Mode | Public URL | Prerequisites | Open Public Ports |
| :--- | :--- | :--- | :---: |
| **`sslip`** *(Default — zero friction)* | `https://<ip-dashed>.sslip.io` | **None** (no domain, no VPN) | `22, 80, 443` |
| **`tailscale`** *(Maximum privacy)* | `https://<vm>.<tailnet>.ts.net` | Free Tailscale app | `22` only |
| **`domain`** *(Custom domain)* | `https://ruzu.yourdomain.com` | 1 DNS `A` record | `22, 80, 443` |

---

## Method 3 · Terraform (Infrastructure as Code)

### Hetzner Cloud
```bash
cd iac/terraform/hetzner
cp terraform.tfvars.example terraform.tfvars
# Set hcloud_token, ssh_public_key_path, and verify server_type availability
terraform init && terraform apply
```

### OVHcloud Public Cloud
```bash
cd iac/terraform/ovh
cp terraform.tfvars.example terraform.tfvars
source openrc.sh
terraform init && terraform apply
```

Terraform outputs your HTTPS URL along with the exact `ruzu-auth` and `ruzu-pair` commands.

---

## Day-2 Management Commands on Your VM

- **Pair a new phone (one-time QR code, valid 5 min):** `sudo ruzu-pair`
- **Check Gemini auth status:** `sudo ruzu-auth --status`
- **Sign in / refresh Gemini auth:** `sudo ruzu-auth`
- **Watch Cloud-Init progress:** `cloud-init status --wait` or `sudo tail -f /var/log/cloud-init-output.log`
- **Update Ruzu:**
  ```bash
  cd /opt/ruzu && sudo git pull --ff-only
  sudo docker compose -f docker-compose.yml -f iac/docker-compose.prod.yml --profile caddy up -d --build
  ```
