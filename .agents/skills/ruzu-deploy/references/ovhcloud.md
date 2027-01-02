# Provider Playbook — OVHcloud

OVHcloud offers two distinct paths for Ruzu: **Classic VPS** (lowest monthly price, month-to-month option) and **Public Cloud** (OpenStack API + Cloud-Init + hourly billing).

---

## 1. Option A · OVHcloud Classic VPS *(Best Monthly Value)*

- **Target plan:** **`VPS-2`** (`4 vCores x86 · 8 GB RAM · 75 GB NVMe SSD · unlimited traffic`, ~€8.49 excl. VAT / month with no commitment, or ~€7.21 excl. VAT on 12-month commitment).
- **Required OS:** **Ubuntu 24.04 / 26.04 LTS** *(free)*. **Never pick Windows Server** (+€8/mo license fee and incompatible with lightweight native Linux containers).
- **Live stock warning:** French datacenters (`Gravelines`, `Roubaix`, `Strasbourg`) can be temporarily out of stock for Linux images; always check live availability in the configurator and confirm any alternative region (e.g. `Singapore` or `VPS-3`) with the user before ordering.
- **No native Cloud-Init** on Classic VPS: deployment runs over SSH right after delivery.

### Retrieve SSH Access & Install Your Local Key
1. OVH emails the delivery details (also visible in **OVHcloud Control Panel → Bare Metal Cloud → VPS**):
   - **Public IPv4** (e.g. `207.11.160.24`)
   - **SSH user:** `ubuntu` (Ubuntu) or `debian` (Debian)
   - **Temporary password** (sent by email; KVM console is also available in the VPS `...` menu)
2. **First interactive login (OVH forces an immediate password change!):**
   OVH expires the initial temporary password on first login (`Password change required but no TTY available` if you pipe `ssh` directly!). Have the user run ONE interactive SSH login first:
   ```bash
   ssh ubuntu@<REAL_VM_IP>
   ```
   (Enter temporary OVH password → re-enter `Current password:` → set a new password twice → type `exit`.)
3. **Install the user's local SSH public key** (`~/.ssh/id_ed25519.pub`) using the real IP and the new password (never log or echo the password):
   - Linux/macOS/WSL:
     ```bash
     ssh-copy-id -i ~/.ssh/id_ed25519.pub ubuntu@<REAL_VM_IP>
     ```
   - Windows PowerShell:
     ```powershell
     Get-Content "$env:USERPROFILE\.ssh\id_ed25519.pub" | ssh ubuntu@<REAL_VM_IP> "mkdir -p ~/.ssh && chmod 700 ~/.ssh && cat >> ~/.ssh/authorized_keys && chmod 600 ~/.ssh/authorized_keys"
     ```
4. Verify passwordless key login and hardware:
   ```bash
   ssh -o BatchMode=yes ubuntu@<REAL_VM_IP> "uname -m && cat /etc/os-release | grep PRETTY_NAME && free -h"
   ```
   Confirm `x86_64` and ~8 GB RAM.

### Install Ruzu on the OVH VPS
*(Single-line safe on both POSIX shells and Windows PowerShell)*:
```bash
ssh ubuntu@<REAL_VM_IP> "set -euo pipefail; sudo DEBIAN_FRONTEND=noninteractive NEEDRESTART_MODE=l apt-get update -qq && sudo DEBIAN_FRONTEND=noninteractive NEEDRESTART_MODE=l apt-get install -y -qq git curl ca-certificates && ([ -d /opt/ruzu/.git ] || sudo git clone https://github.com/EtienneLescot/ruzu.git /opt/ruzu) && cd /opt/ruzu && sudo RUZU_NONINTERACTIVE=1 RUZU_HTTPS_MODE=sslip TZ=Europe/Paris bash /opt/ruzu/iac/install.sh"
```

### Upstream Edge Network Firewall (Recommended Defense-in-Depth)
OVH's **Edge Network Firewall** is off by default on Classic VPS (host-level UFW is already configured by `install.sh`), and can be enabled upstream at OVH's network edge in **OVHcloud Control Panel → Bare Metal Cloud → Network → IP** (`...` on the VPS IPv4 → **Configure the Edge Network Firewall**):
- **Priority 0:** `PERMIT` **TCP** with flag **`ESTABLISHED`** *(required — OVH's Edge Network Firewall is stateless, so this allows return packets for outbound connections from the VM)*
- **Priorities 1–4:** `PERMIT` inbound strictly on **TCP `22`** (SSH), **TCP `80`** (ACME/redirect), **TCP `443`** (HTTPS), and **UDP `443`** (HTTP/3 QUIC) *(for `RUZU_HTTPS_MODE=tailscale`, permit only TCP `22`)*; also permit UDP return traffic for DNS/NTP (source ports `53`, `123`) if blocking all other UDP
- **Priority 19:** `DENY` **IPv4** (catch-all), then toggle the firewall status to **Enabled**

### Optional SSH Hardening (After Key Login Is Confirmed)
```bash
ssh ubuntu@<REAL_VM_IP> "sudo sed -i 's/^#\?PasswordAuthentication.*/PasswordAuthentication no/' /etc/ssh/sshd_config && sudo rm -f /etc/ssh/sshd_config.d/*cloud-init*.conf && sudo systemctl reload ssh"
```

---

## 2. Option B · OVHcloud Public Cloud (`GRA11` / `SBG5`)

Best if the user wants **Cloud-Init + Terraform + hourly billing** with a French IP.

- **Recommended flavor:** `d2-8` (`4 vCPU x86 · 8 GB RAM`, verify live hourly/monthly price before creating).
- **Image:** `Ubuntu 24.04`
- **CLI / Terraform auth:**
  1. Download `openrc.sh` from OVH Manager → Public Cloud → **Users & Roles** → *Download OpenStack RC file* (`GRA11` or `SBG5`).
  2. Load credentials: `source openrc.sh`
  3. Inspect flavors with `openstack flavor list` or deploy directly with [`iac/terraform/ovh/`](../../../../iac/terraform/ovh/):
     ```bash
     cd iac/terraform/ovh
     cp terraform.tfvars.example terraform.tfvars
     terraform init && terraform plan
     # Show plan + live price to the user before terraform apply
     ```
- **Upstream Cloud Firewall (automatic):** Deploying with [`iac/terraform/ovh/`](../../../../iac/terraform/ovh/) automatically provisions and attaches an OpenStack Security Group (`openstack_networking_secgroup_v2`) restricting ingress strictly to TCP `22`, TCP `80`, TCP `443`, and UDP `443` (or TCP `22` only when `https_mode = "tailscale"`).
- Then execute **Step 5** of `SKILL.md` (`cloud-init status --wait`, `docker compose ps`, `curl https://<dashed-ip>.sslip.io/api/health`, `sudo ruzu-auth`, `sudo ruzu-pair`).
