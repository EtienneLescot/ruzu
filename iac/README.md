# Guide de déploiement rapide — VM **Ruzu** (`ruzu.me`)

Choisis la méthode la plus simple pour toi : **3 clics dans ton navigateur** (sans aucun outil à installer), **1 commande SSH**, ou **Terraform**.

---

## Méthode 1 · En 3 clics chez n’importe quel hébergeur Cloud-Init *(sans outil local)*

Prérequis commun à tous les fournisseurs : **Ubuntu 24.04 LTS · architecture `x86_64` (amd64) · 4 vCPU / 8 Go RAM / ≥ 60 Go NVMe**.

- **Hetzner Cloud :** **Add Server** → région EU (`fsn1`/`nbg1`/`hel1`) → **Ubuntu 24.04** → `x86_64` 8 Go (`cx33`, ou `cpx32` si `cx33` est temporairement indisponible) → colle [`cloud-init.yaml`](cloud-init.yaml) dans **Cloud config**.
- **OVHcloud Public Cloud (`GRA11` / `SBG5`) :** **Instances → Créer** → **Ubuntu 24.04** → `d2-8` (`4 vCPU / 8 Go RAM`) → colle [`cloud-init.yaml`](cloud-init.yaml) dans **Script de post-installation (User Data)**.
- **OVHcloud VPS (`VPS-2`, IP française) ou tout VPS Ubuntu sans Cloud-Init :** crée le VPS Ubuntu 24.04 puis utilise la **Méthode 2** ci-dessous en 1 commande SSH.
- **Avec ton agent IA (Antigravity, Claude Code, Codex, Cursor…) :** donne simplement ce dépôt à ton agent — le fichier [`AGENTS.md`](../AGENTS.md) à la racine lui fournit toute la procédure agnostique de bout en bout.

### Finalisation en 2 commandes SSH (commun à tous les hébergeurs)

```bash
ssh root@<IP_DE_TA_VM>   # (ou ssh ubuntu@... sur OVH)
sudo ruzu-auth           # Connecte ton abonnement Gemini (1 seule fois)
sudo ruzu-pair           # Affiche le QR code à scanner dans l'app Ruzu
```

---

## Méthode 2 · 1 commande sur un VPS Ubuntu / Debian déjà existant

```bash
git clone https://github.com/EtienneLescot/ruzu.git /opt/ruzu
sudo bash /opt/ruzu/iac/install.sh
```

Le script te laisse choisir ton mode HTTPS :

| Mode | URL générée | Prérequis | Ports publics |
| :--- | :--- | :--- | :---: |
| **`sslip`** *(Défaut — zéro friction)* | `https://<ip-tirets>.sslip.io` | **Aucun** (ni domaine, ni VPN) | `22, 80, 443` |
| **`tailscale`** *(Privé maximal)* | `https://<vm>.<tailnet>.ts.net` | App Tailscale gratuite | `22` uniquement |
| **`domain`** *(Ton domaine)* | `https://ruzu.mondomaine.fr` | 1 enregistrement DNS `A` | `22, 80, 443` |

---

## Méthode 3 · Terraform (Infrastructure as Code)

### Hetzner Cloud
```bash
cd iac/terraform/hetzner
cp terraform.tfvars.example terraform.tfvars
# Renseigne hcloud_token + ssh_public_key_path
terraform init
terraform apply
```

### OVHcloud Public Cloud
```bash
cd iac/terraform/ovh
cp terraform.tfvars.example terraform.tfvars
source openrc.sh
terraform init
terraform apply
```

Terraform affiche directement l’URL HTTPS de ta VM et les commandes `ruzu-auth` + `ruzu-pair` à copier-coller.

---

## Commandes de gestion sur ta VM

- **Coupler un nouvel appareil (QR code valable 5 min, usage unique) :** `sudo ruzu-pair`
- **Renouveler la connexion Gemini :** `sudo ruzu-auth`
- **Suivre l’installation Cloud-Init :** `cloud-init status --wait` ou `tail -f /var/log/cloud-init-output.log`
- **Mettre à jour Ruzu :**
  ```bash
  cd /opt/ruzu && git pull
  docker compose -f docker-compose.yml -f iac/docker-compose.prod.yml --profile caddy up -d --build
  ```
