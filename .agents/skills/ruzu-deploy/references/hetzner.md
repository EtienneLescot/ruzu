# Provider Playbook — Hetzner Cloud

Hetzner Cloud is the fastest provider to automate from an agent (1 API token, hourly billing, native Cloud-Init, and native Cloud Firewall).

---

## 1. Check Live Stock & Pricing First (Critical!)

**Never assume legacy SKUs exist or are in stock:**
- Legacy `cx32` and `cpx31` are deprecated.
- The budget **`cx33`** (`4 vCPU x86 · 8 GB RAM · 80 GB NVMe`, ~€8.99 excl. VAT/mo) can be **temporarily out of stock** in EU locations (`fsn1`, `nbg1`, `hel1`).
- Regular Performance **`cpx32`** (`4 vCPU x86 AMD · 8 GB RAM · 160 GB SSD`) is typically available at a significantly higher monthly cap (~€30–43 incl. VAT/mo, ~€0.068/h — great for a ~€0.15 disposable E2E test, but always confirm explicitly before ordering for 24/7 use!).
- **Never pick `cax*` (ARM64 Ampere)**: incompatible with `lscr.io/linuxserver/chrome`.

---

## 2. Authentication (`hcloud` CLI or REST API)

1. Ask the user for a **Read & Write** API token from `https://console.hetzner.com` → Project → **Security → API Tokens → Generate API Token** *(never print or commit it)*.
2. If `hcloud` CLI is installed:
   ```bash
   export HCLOUD_TOKEN="<token>"
   hcloud datacenter list
   hcloud server-type list -o columns=name,cores,memory,disk,architecture,deprecated
   ```
3. Without `hcloud` CLI, you can:
   - Query the live REST API (`https://api.hetzner.cloud/v1/server_types` and `/v1/datacenters` with `Authorization: Bearer $HCLOUD_TOKEN`) to verify live EU availability & pricing;
   - Use Terraform in [`iac/terraform/hetzner/`](../../../../iac/terraform/hetzner/) (`terraform init && terraform plan`, confirm live price before `terraform apply`);
   - Or pre-fill **Create Server** in the Hetzner Console (`Ubuntu 24.04`, local SSH key, `iac/cloud-init.yaml`) and let the user click **Create & Buy now** themselves.

---

## 3. Provision via `hcloud` CLI (After Price Confirmation)

```bash
# 1. Register local SSH public key
hcloud ssh-key create --name ruzu-local --public-key-from-file ~/.ssh/id_ed25519.pub || true

# 2. Create Cloud Firewall (22, 80, 443 TCP + 443 UDP)
hcloud firewall create --name ruzu-fw || true
hcloud firewall add-rule ruzu-fw --direction in --protocol tcp --port 22 --source-ips 0.0.0.0/0 --source-ips ::/0
hcloud firewall add-rule ruzu-fw --direction in --protocol tcp --port 80 --source-ips 0.0.0.0/0 --source-ips ::/0
hcloud firewall add-rule ruzu-fw --direction in --protocol tcp --port 443 --source-ips 0.0.0.0/0 --source-ips ::/0
hcloud firewall add-rule ruzu-fw --direction in --protocol udp --port 443 --source-ips 0.0.0.0/0 --source-ips ::/0

# 3. Create Ubuntu 24.04 x86_64 VM with Cloud-Init (replace <TYPE> with cx33 or approved SKU)
hcloud server create \
  --name ruzu-vm \
  --type <TYPE> \
  --image ubuntu-24.04 \
  --location fsn1 \
  --ssh-key ruzu-local \
  --firewall ruzu-fw \
  --user-data-from-file iac/cloud-init.yaml
```

---

## 4. Verification & Cleanup

1. Get IPv4: `hcloud server ip ruzu-vm`
2. Wait for Cloud-Init: `ssh root@<VM_IP> "cloud-init status --wait"`
3. Run all mandatory checks in **Step 5** of `SKILL.md` (`docker compose ps`, `curl https://<dashed-ip>.sslip.io/api/health`, `sudo ruzu-auth`, `sudo ruzu-pair`).
4. For disposable E2E tests, remind the user of the teardown command: `hcloud server delete ruzu-vm`.
