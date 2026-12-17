# Playbook — Any Existing Linux VPS / Server (100% Provider-Agnostic)

Works on **any already-provisioned `x86_64` Ubuntu 24.04 / 26.04 / 22.04 or Debian 12 server** (OVHcloud VPS, Netcup, Contabo, Infomaniak, Hetzner, Scaleway, home server, etc.).

---

## 1. Minimum Details Needed from the User

- **Public IPv4** (or hostname) of the VM
- **SSH user** (`root`, `ubuntu`, or `debian`) and access method (SSH key already installed, or initial password)
- **Desired HTTPS mode** *(default: `sslip`)*:
  - `sslip` → `https://<dashed-ip>.sslip.io` *(zero domain, automatic Let's Encrypt)*
  - `tailscale` → `https://<vm>.<tailnet>.ts.net` *(zero public web ports)*
  - `domain` → custom domain *(user points a DNS `A` record to the VM's IP)*

---

## 2. SSH Preflight & Hardware Check

1. If the user's local SSH public key (`~/.ssh/id_ed25519.pub`) is not installed yet, print the exact command with the **real IP** filled in so the user installs it safely (never log or echo passwords).
2. Verify architecture, OS, RAM, and disk:
   ```bash
   ssh <user>@<VM_IP> "uname -m && cat /etc/os-release | grep PRETTY_NAME && free -h && df -h /"
   ```
   - **Hard stop:** if `uname -m` is not `x86_64`, inform the user that `lscr.io/linuxserver/chrome` requires `x86_64`.
   - **Low-RAM safeguard:** if RAM < 6 GB, add a 4 GB swapfile before the initial Docker build to avoid OOM:
     ```bash
     ssh <user>@<VM_IP> "sudo fallocate -l 4G /swapfile && sudo chmod 600 /swapfile && sudo mkswap /swapfile && sudo swapon /swapfile && echo '/swapfile none swap sw 0 0' | sudo tee -a /etc/fstab"
     ```

---

## 3. One-Command Non-Interactive Ruzu Install

*(Single-line safe on both POSIX shells and Windows PowerShell)*:
```bash
ssh <user>@<VM_IP> "set -euo pipefail; sudo DEBIAN_FRONTEND=noninteractive NEEDRESTART_MODE=l apt-get update -qq && sudo DEBIAN_FRONTEND=noninteractive NEEDRESTART_MODE=l apt-get install -y -qq git curl ca-certificates && (if [ -d /opt/ruzu/.git ]; then sudo git -C /opt/ruzu pull --ff-only; else sudo git clone https://github.com/EtienneLescot/ruzu.git /opt/ruzu; fi) && cd /opt/ruzu && sudo RUZU_NONINTERACTIVE=1 RUZU_HTTPS_MODE=sslip TZ=Europe/Paris bash /opt/ruzu/iac/install.sh"
```
*(For `domain` mode, add `RUZU_CUSTOM_DOMAIN="ruzu.example.com"`. For `tailscale` mode, use `RUZU_HTTPS_MODE="tailscale"` and then run `sudo tailscale up` + `sudo tailscale serve --bg --https=443 http://127.0.0.1:8787`.)*

---

## 4. Fast Troubleshooting

- **Let's Encrypt fails on `sslip.io`:**
  1. Check Caddy logs: `sudo docker compose -f /opt/ruzu/docker-compose.yml -f /opt/ruzu/iac/docker-compose.prod.yml --profile caddy logs --tail=80 caddy`
  2. Verify no external cloud firewall blocks TCP `80` or `443`.
  3. Verify DNS: `curl -fsS "https://dns.google/resolve?name=<dashed-ip>.sslip.io&type=A"`.
- **`browser` container takes a moment to turn `healthy`:** normal on first boot (20–45 s while initializing the Chrome profile and `cua-driver`). Inspect with `sudo docker logs --tail=50 ruzu-browser-1` (or `agy-dots-browser-1`).
- Finish with all mandatory checks in **Step 5** of `SKILL.md` (`docker compose ps`, `curl https://<domain>/api/health`, `sudo ruzu-auth`, `sudo ruzu-pair`).
