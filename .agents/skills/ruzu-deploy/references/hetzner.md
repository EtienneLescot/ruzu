# Playbook Fournisseur — Hetzner Cloud

Hetzner Cloud est l’option la plus rapide à automatiser par un agent (1 seul token API, facturation à l’heure, Cloud-Init et pare-feu natifs).

---

## 1. Vérification stock & prix EN DIRECT (critique !)

**Ne jamais supposer qu’un ancien modèle existe encore ni qu’il est en stock :**
- Les anciens `cx32` et `cpx31` sont **dépréciés/legacy**.
- La gamme économique **`cx33`** (`4 vCPU x86 · 8 Go RAM · 80 Go NVMe`, ~8,99 € HT/mois) peut être **temporairement en rupture** en Europe (`fsn1`, `nbg1`, `hel1`).
- La gamme **`cpx32`** (`4 vCPU x86 AMD · 8 Go RAM · 160 Go SSD`) est disponible mais nettement plus chère (~30–43 € TTC/mois, ~0,068 €/h — pratique pour un test E2E jetable à l’heure, mais trop chère au mois sans accord explicite !).
- **Ne jamais sélectionner `cax*` (ARM64 Ampere)** : incompatible avec `lscr.io/linuxserver/chrome`.

---

## 2. Authentification (`hcloud` CLI ou API REST)

1. Demander à l’utilisateur un token API **Read & Write** depuis `https://console.hetzner.com` → son projet → **Security → API Tokens → Generate API Token** *(ne jamais afficher ni committer ce token)*.
2. Si `hcloud` CLI est installé :
   ```bash
   export HCLOUD_TOKEN="<token>"
   hcloud datacenter list
   hcloud server-type list -o columns=name,cores,memory,disk,architecture,deprecated
   ```
3. Si `hcloud` CLI n’est pas installé, tu peux utiliser :
   - **API REST directe** (`https://api.hetzner.cloud/v1/server_types` et `/v1/locations` avec `Authorization: Bearer $HCLOUD_TOKEN`) pour vérifier le stock et le prix exact en direct ;
   - **Terraform** via [`iac/terraform/hetzner/`](../../../../iac/terraform/hetzner/) (`terraform init && terraform plan`, puis confirmer le prix exact avant `terraform apply`) ;
   - **Console web** : pré-remplir `Create Server` (`Ubuntu 24.04`, clé SSH locale, `iac/cloud-init.yaml` dans *Cloud config*) et laisser l’utilisateur cliquer lui-même sur **Create & Buy now**.

---

## 3. Provisionnement via `hcloud` CLI (après accord sur le prix exact)

```bash
# 1. Enregistrer la clé SSH locale (si pas déjà présente)
hcloud ssh-key create --name ruzu-local --public-key-from-file ~/.ssh/id_ed25519.pub || true

# 2. Créer le pare-feu (22, 80, 443 TCP + 443 UDP)
hcloud firewall create --name ruzu-fw || true
hcloud firewall add-rule ruzu-fw --direction in --protocol tcp --port 22 --source-ips 0.0.0.0/0 --source-ips ::/0
hcloud firewall add-rule ruzu-fw --direction in --protocol tcp --port 80 --source-ips 0.0.0.0/0 --source-ips ::/0
hcloud firewall add-rule ruzu-fw --direction in --protocol tcp --port 443 --source-ips 0.0.0.0/0 --source-ips ::/0
hcloud firewall add-rule ruzu-fw --direction in --protocol udp --port 443 --source-ips 0.0.0.0/0 --source-ips ::/0

# 3. Créer la VM Ubuntu 24.04 avec Cloud-Init (remplacer <TYPE> par cx33 ou le type validé)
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

## 4. Finalisation & Vérification

1. Récupérer l’IPv4 : `hcloud server ip ruzu-vm`
2. Attendre la fin de Cloud-Init : `ssh root@<VM_IP> "cloud-init status --wait"`
3. Exécuter toutes les vérifications de l’**Étape 5** du `SKILL.md` (`docker compose ps`, `curl https://<ip-tirets>.sslip.io/api/health`, `sudo ruzu-auth`, `sudo ruzu-pair`).
4. Si c’était un test E2E jetable, rappeler la commande de nettoyage : `hcloud server delete ruzu-vm`.
