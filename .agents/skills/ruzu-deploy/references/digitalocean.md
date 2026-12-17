# Playbook Fournisseur — DigitalOcean

DigitalOcean dispose de la CLI `doctl` avec Cloud-Init natif (`--user-data-file`) et des régions européennes (`fra1` Francfort, `ams3` Amsterdam, `lon1` Londres).

---

## 1. Spécifications & Prix à vérifier en direct

- **Droplet recommandé :** `s-4vcpu-8gb` (`4 vCPU x86_64 · 8 Go RAM · 160 Go SSD`, vérifier le tarif mensuel en direct avant création via `doctl compute size list`).
- **Image :** `ubuntu-24-04-x64`
- **Région :** `fra1` ou `ams3`

---

## 2. Authentification (`doctl`)

1. Vérifier la session :
   ```bash
   doctl account get
   ```
2. Sinon, l’utilisateur crée un Personal Access Token sur `https://cloud.digitalocean.com/account/api/tokens` et exécute `doctl auth init` (ou exporte `DIGITALOCEAN_ACCESS_TOKEN`).

---

## 3. Provisionnement avec Cloud-Init (après accord sur le prix)

```bash
# 1. Enregistrer la clé SSH locale
SSH_ID=$(doctl compute ssh-key import ruzu-local --public-key-file ~/.ssh/id_ed25519.pub --format ID --no-header)

# 2. Créer le Droplet Ubuntu 24.04 avec iac/cloud-init.yaml
doctl compute droplet create ruzu-vm \
  --region fra1 \
  --image ubuntu-24-04-x64 \
  --size s-4vcpu-8gb \
  --ssh-keys "$SSH_ID" \
  --user-data-file iac/cloud-init.yaml \
  --wait
```
*(Les Droplets DigitalOcean ouvrent par défaut les ports entrants sauf si un Cloud Firewall est attaché ; UFW est configuré automatiquement par `iac/install.sh`.)*

---

## 4. Finalisation & Vérification

1. Récupérer l’IPv4 : `doctl compute droplet get ruzu-vm --format PublicIPv4 --no-header`
2. Attendre `ssh root@<VM_IP> "cloud-init status --wait"`.
3. Enchaîner sur l’**Étape 5** du `SKILL.md` (`docker compose ps`, `curl https://<ip-tirets>.sslip.io/api/health`, `sudo ruzu-auth`, `sudo ruzu-pair`).
