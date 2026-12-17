# Provider Playbook — Scaleway

Scaleway provides French (`fr-par-1`, `fr-par-2`) and Dutch (`nl-ams-1`) datacenters with the official `scw` CLI, hourly billing, and native Cloud-Init.

---

## 1. Check Live `x86_64` 8 GB RAM Instances

- **Avoid** `STARDUST` (1 GB RAM) and ARM64 instances (`COPARM1` / `AMP`).
- Look up an available **`x86_64` ≥ 4 vCPU / 8 GB RAM** type (e.g., `DEV1-L`, `POP2-4C-16G`, `PRO2-XS`) and **confirm live hourly/monthly pricing with the user** before creating.

---

## 2. Authentication (`scw` CLI)

1. Check existing session:
   ```bash
   scw info
   ```
2. If not configured, have the user generate an API key at `https://console.scaleway.com/iam/api-keys` (with a `Project ID`) and run `scw init` (or export `SCW_ACCESS_KEY`, `SCW_SECRET_KEY`, `SCW_DEFAULT_PROJECT_ID`, `SCW_DEFAULT_ZONE=fr-par-1`).
3. Inspect live `x86_64` types and prices:
   ```bash
   scw instance server-type list zone=fr-par-1
   ```

---

## 3. Provision with Cloud-Init (After Price Confirmation)

```bash
# 1. Create security group allowing 22, 80, 443 TCP and 443 UDP
SG_ID=$(scw instance security-group create name=ruzu-sg zone=fr-par-1 -o json | jq -r .id)
scw instance security-group-rule create security-group-id="$SG_ID" direction=inbound action=accept protocol=TCP dest-port-from=22 zone=fr-par-1
scw instance security-group-rule create security-group-id="$SG_ID" direction=inbound action=accept protocol=TCP dest-port-from=80 zone=fr-par-1
scw instance security-group-rule create security-group-id="$SG_ID" direction=inbound action=accept protocol=TCP dest-port-from=443 zone=fr-par-1
scw instance security-group-rule create security-group-id="$SG_ID" direction=inbound action=accept protocol=UDP dest-port-from=443 zone=fr-par-1

# 2. Launch Ubuntu 24.04 x86_64 instance with Cloud-Init (replace <TYPE>)
scw instance server create \
  name=ruzu-vm \
  type=<TYPE> \
  image=ubuntu_noble \
  zone=fr-par-1 \
  ip=new \
  security-group-id="$SG_ID" \
  cloud-init=@iac/cloud-init.yaml
```
*(Ensure the user's local SSH public key is registered under Scaleway IAM → SSH Keys before creating.)*

---

## 4. Verification

1. Get the instance's public IPv4.
2. Wait for Cloud-Init: `ssh root@<VM_IP> "cloud-init status --wait"`.
3. Complete **Step 5** of `SKILL.md` (`docker compose ps`, `curl https://<dashed-ip>.sslip.io/api/health`, `sudo ruzu-auth`, `sudo ruzu-pair`).
