# Provider Playbook — DigitalOcean

DigitalOcean supports native Cloud-Init (`--user-data-file`) via `doctl` with European regions (`fra1` Frankfurt, `ams3` Amsterdam, `lon1` London).

---

## 1. Target Specs & Live Pricing

- **Recommended Droplet:** `s-4vcpu-8gb` (`4 vCPU x86_64 · 8 GB RAM · 160 GB SSD`) — check live pricing with `doctl compute size list` and confirm with the user before creating.
- **Image:** `ubuntu-24-04-x64`
- **Region:** `fra1` or `ams3`

---

## 2. Authentication (`doctl`)

1. Check session:
   ```bash
   doctl account get
   ```
2. Otherwise, the user creates a Personal Access Token at `https://cloud.digitalocean.com/account/api/tokens` and runs `doctl auth init` (or exports `DIGITALOCEAN_ACCESS_TOKEN`).

---

## 3. Provision with Cloud-Init (After Price Confirmation)

```bash
# 1. Register local SSH public key
SSH_ID=$(doctl compute ssh-key import ruzu-local --public-key-file ~/.ssh/id_ed25519.pub --format ID --no-header)

# 2. Launch Ubuntu 24.04 x86_64 Droplet with iac/cloud-init.yaml
doctl compute droplet create ruzu-vm \
  --region fra1 \
  --image ubuntu-24-04-x64 \
  --size s-4vcpu-8gb \
  --ssh-keys "$SSH_ID" \
  --user-data-file iac/cloud-init.yaml \
  --wait
```
*(DigitalOcean Droplets allow inbound traffic by default unless a Cloud Firewall is attached; UFW is configured automatically by `iac/install.sh`.)*

---

## 4. Verification

1. Get IPv4: `doctl compute droplet get ruzu-vm --format PublicIPv4 --no-header`
2. Wait for Cloud-Init: `ssh root@<VM_IP> "cloud-init status --wait"`.
3. Complete **Step 5** of `SKILL.md` (`docker compose ps`, `curl https://<dashed-ip>.sslip.io/api/health`, `sudo ruzu-auth`, `sudo ruzu-pair`).
