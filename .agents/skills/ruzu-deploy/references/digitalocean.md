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

## 3. Provision with Cloud-Init & Upstream Cloud Firewall (After Price Confirmation)

```bash
# 1. Register local SSH public key
SSH_ID=$(doctl compute ssh-key import ruzu-local --public-key-file ~/.ssh/id_ed25519.pub --format ID --no-header)

# 2. Launch Ubuntu 24.04 x86_64 Droplet with iac/cloud-init.yaml and capture its ID
DROPLET_ID=$(doctl compute droplet create ruzu-vm \
  --region fra1 \
  --image ubuntu-24-04-x64 \
  --size s-4vcpu-8gb \
  --ssh-keys "$SSH_ID" \
  --user-data-file iac/cloud-init.yaml \
  --format ID \
  --no-header \
  --wait)

# 3. Create (or reuse) upstream Cloud Firewall `ruzu-fw` and attach it to the Droplet
#    Inbound: strictly TCP 22, TCP 80, TCP 443, UDP 443 (HTTP/3 QUIC)
#    Outbound: standard tcp:all, udp:all, icmp
FW_ID=$(doctl compute firewall list --format ID,Name --no-header | awk '$2=="ruzu-fw"{print $1; exit}')
if [ -n "$FW_ID" ]; then
  doctl compute firewall add-droplets "$FW_ID" --droplet-ids "$DROPLET_ID"
else
  doctl compute firewall create \
    --name ruzu-fw \
    --droplet-ids "$DROPLET_ID" \
    --inbound-rules "protocol:tcp,ports:22,address:0.0.0.0/0,address:::/0 protocol:tcp,ports:80,address:0.0.0.0/0,address:::/0 protocol:tcp,ports:443,address:0.0.0.0/0,address:::/0 protocol:udp,ports:443,address:0.0.0.0/0,address:::/0" \
    --outbound-rules "protocol:tcp,ports:all,address:0.0.0.0/0,address:::/0 protocol:udp,ports:all,address:0.0.0.0/0,address:::/0 protocol:icmp,address:0.0.0.0/0,address:::/0"
fi
```
*(**Tailscale variant (`RUZU_HTTPS_MODE=tailscale`):** restrict `--inbound-rules` strictly to SSH only — `"protocol:tcp,ports:22,address:0.0.0.0/0,address:::/0"` — while keeping the same full outbound rules `tcp:all`, `udp:all`, `icmp`. Host-level UFW is also configured automatically by `iac/install.sh` for defense-in-depth.)*

---

## 4. Verification

1. Get IPv4: `doctl compute droplet get ruzu-vm --format PublicIPv4 --no-header`
2. Wait for Cloud-Init: `ssh root@<VM_IP> "cloud-init status --wait"`.
3. Complete **Step 5** of `SKILL.md` (`docker compose ps`, `curl https://<dashed-ip>.sslip.io/api/health`, `sudo ruzu-auth`, `sudo ruzu-pair`).
