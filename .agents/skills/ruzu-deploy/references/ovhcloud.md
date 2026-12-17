# Playbook Fournisseur — OVHcloud

OVHcloud propose deux gammes distinctes pour Ruzu : **VPS classique** (le moins cher, forfait mensuel sans engagement) et **Public Cloud** (API OpenStack + Cloud-Init + facturation à l’heure).

---

## 1. Option A · OVHcloud VPS classique *(recommandé pour le prix)*

- **Modèle cible :** **`VPS-2`** (`4 vCores x86 · 8 Go RAM · 75 Go SSD NVMe · trafic illimité`, ~8,49 € HT/mois sans engagement ou ~7,21 € HT sur 12 mois).
- **OS obligatoire :** **Ubuntu 24.04** *(gratuit)*. **Refuser Windows Server** (+8 €/mois et incompatible conteneurs Linux natifs).
- **Point de vigilance stock :** les datacenters français (`Gravelines`, `Roubaix`, `Strasbourg`) peuvent être temporairement en rupture sous Linux ; vérifier la dispo en direct dans le configurateur et prévenir l’utilisateur avant de sélectionner une autre localisation (ex. `Singapour` ou `VPS-3`).
- **Pas de Cloud-Init natif** sur les VPS classiques : le déploiement se fait en SSH après livraison.

### Récupérer l’accès SSH après commande
1. OVH envoie un email de livraison (`Bienvenue / Livraison de votre VPS`) contenant :
   - **IPv4 publique** (ex. `51.xx.xx.xx`)
   - **Utilisateur :** `ubuntu` (Ubuntu 24.04) ou `debian` (Debian 12)
   - **Mot de passe temporaire** *(ou visible/réinitialisable dans l’espace client OVH → Bare Metal Cloud → VPS → onglet Accueil / KVM)*.
2. **Dès la 1re connexion SSH, installer la clé publique locale** (`~/.ssh/id_ed25519.pub`) dans `~/.ssh/authorized_keys` (sans jamais logguer le mot de passe en clair) :
   - Sur Linux/macOS/WSL : `ssh-copy-id -i ~/.ssh/id_ed25519.pub ubuntu@<VM_IP>`
   - Sur Windows PowerShell :
     ```powershell
     Get-Content "$env:USERPROFILE\.ssh\id_ed25519.pub" | ssh ubuntu@<VM_IP> "mkdir -p ~/.ssh && chmod 700 ~/.ssh && cat >> ~/.ssh/authorized_keys && chmod 600 ~/.ssh/authorized_keys"
     ```
3. Vérifier la connexion sans mot de passe :
   ```bash
   ssh -o BatchMode=yes ubuntu@<VM_IP> "uname -m && free -h"
   ```
   Confirmer `x86_64` et ~8 Go RAM.

### Installer Ruzu sur le VPS OVH
```bash
ssh ubuntu@<VM_IP> '
  set -euo pipefail
  sudo apt-get update -qq && sudo apt-get install -y -qq git curl ca-certificates
  [ -d /opt/ruzu/.git ] || sudo git clone https://github.com/EtienneLescot/ruzu.git /opt/ruzu
  cd /opt/ruzu
  sudo RUZU_NONINTERACTIVE=1 RUZU_HTTPS_MODE=sslip TZ=Europe/Paris bash /opt/ruzu/iac/install.sh
'
```
*(Note pare-feu OVH : par défaut le Firewall Network OVH est désactivé sur un VPS neuf, donc UFW géré par `install.sh` suffit. Si l’utilisateur a activé le pare-feu réseau OVH dans le Manager, rappeler d’ouvrir TCP `80`, TCP `443`, UDP `443` et TCP `22`.)*

### Durcissement recommandé après vérif SSH par clé
Une fois `ssh -o BatchMode=yes ubuntu@<VM_IP> true` validé :
```bash
ssh ubuntu@<VM_IP> "sudo sed -i 's/^#\?PasswordAuthentication.*/PasswordAuthentication no/' /etc/ssh/sshd_config && sudo rm -f /etc/ssh/sshd_config.d/*cloud-init*.conf && sudo systemctl reload ssh"
```

---

## 2. Option B · OVHcloud Public Cloud (`GRA11` / `SBG5`)

Utile si l’utilisateur veut **Cloud-Init + Terraform + facturation à l’heure** avec une IP française.

- **Flavor recommandé :** `d2-8` (`4 vCPU x86 · 8 Go RAM`, ~0,036 €/h ou ~20 € HT/mois) — vérifier le prix en direct avant création.
- **Image :** `Ubuntu 24.04`
- **Authentification CLI / Terraform :**
  1. L’utilisateur télécharge `openrc.sh` depuis OVH Manager → Public Cloud → **Users & Roles** → *Télécharger le fichier RC OpenStack* (région `GRA11` ou `SBG5`).
  2. Charger les variables : `source openrc.sh`
  3. Vérifier si `openstack` CLI est installé (`openstack flavor list` / `openstack image list`), ou utiliser directement le module Terraform prêt dans [`iac/terraform/ovh/`](../../../../iac/terraform/ovh/) :
     ```bash
     cd iac/terraform/ovh
     cp terraform.tfvars.example terraform.tfvars
     terraform init && terraform plan
     # Montrer le plan + prix à l'utilisateur avant terraform apply
     ```
- Ensuite, suivre l’**Étape 5** du `SKILL.md` (`cloud-init status --wait`, `docker compose ps`, `curl https://<ip-tirets>.sslip.io/api/health`, `sudo ruzu-auth`, `sudo ruzu-pair`).
