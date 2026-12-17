# Playbook — VPS ou Serveur Linux déjà existant (100 % agnostique)

Fonctionne sur **n’importe quel VPS Ubuntu 24.04 / 22.04 ou Debian 12 `x86_64`** déjà livré (OVH VPS, Netcup, Contabo, Infomaniak, Hetzner, Scaleway, serveur maison, etc.).

---

## 1. Informations minimales à demander à l’utilisateur

- **Adresse IP** (ou hostname) de la VM
- **Utilisateur SSH** (`root`, `ubuntu` ou `debian`) et méthode d’accès (clé SSH déjà en place, ou mot de passe initial)
- **Mode HTTPS souhaité** *(défaut : `sslip`)* :
  - `sslip` → `https://<ip-tirets>.sslip.io` *(zéro domaine, Let's Encrypt automatique)*
  - `tailscale` → `https://<vm>.<tailnet>.ts.net` *(zéro port public ouvert)*
  - `domain` → nom de domaine personnel *(l’utilisateur doit pointer un enregistrement DNS `A` vers l’IP de la VM)*

---

## 2. Préflight SSH & Vérification matérielle

1. Si la clé publique locale (`~/.ssh/id_ed25519.pub`) n’est pas encore autorisée sur la VM, l’installer en priorité (sans jamais afficher/logguer de mot de passe).
2. Vérifier architecture, RAM, disque et OS :
   ```bash
   ssh <user>@<VM_IP> "uname -m && cat /etc/os-release | grep PRETTY_NAME && free -h && df -h /"
   ```
   - **Bloquant :** si `uname -m` ≠ `x86_64`, prévenir l’utilisateur que `lscr.io/linuxserver/chrome` requiert `x86_64`.
   - **Avertissement :** si RAM < 6 Go, ajouter un fichier swap de 4 Go avant le `docker build` pour éviter tout OOM :
     ```bash
     ssh <user>@<VM_IP> "sudo fallocate -l 4G /swapfile && sudo chmod 600 /swapfile && sudo mkswap /swapfile && sudo swapon /swapfile && echo '/swapfile none swap sw 0 0' | sudo tee -a /etc/fstab"
     ```

---

## 3. Installation Ruzu en 1 commande (non-interactive)

```bash
ssh <user>@<VM_IP> '
  set -euo pipefail
  sudo apt-get update -qq && sudo apt-get install -y -qq git curl ca-certificates
  if [ -d /opt/ruzu/.git ]; then
    sudo git -C /opt/ruzu pull --ff-only
  else
    sudo git clone https://github.com/EtienneLescot/ruzu.git /opt/ruzu
  fi
  cd /opt/ruzu
  sudo RUZU_NONINTERACTIVE=1 \
       RUZU_HTTPS_MODE="sslip" \
       TZ="Europe/Paris" \
       bash /opt/ruzu/iac/install.sh
'
```
*(En mode `domain`, ajouter `RUZU_CUSTOM_DOMAIN="ruzu.exemple.fr"`. En mode `tailscale`, remplacer par `RUZU_HTTPS_MODE="tailscale"` puis accompagner `sudo tailscale up` et `sudo tailscale serve --bg --https=443 http://127.0.0.1:8787`.)*

---

## 4. Dépannage rapide

- **Le certificat Let's Encrypt échoue sur `sslip.io` :**
  1. Vérifier les logs Caddy : `sudo docker compose -f /opt/ruzu/docker-compose.yml -f /opt/ruzu/iac/docker-compose.prod.yml --profile caddy logs --tail=80 caddy`
  2. Vérifier qu’aucun pare-feu externe chez l’hébergeur ne bloque les ports `80/tcp` et `443/tcp`.
  3. Vérifier la résolution DNS : `curl -fsS "https://dns.google/resolve?name=<ip-tirets>.sslip.io&type=A"`.
- **Le conteneur `browser` met du temps à passer `healthy` :** normal au 1er démarrage (20–45 s le temps d’initialiser le profil Chrome et `cua-driver`). Inspecter avec `sudo docker logs --tail=50 agy-dots-browser-1` (ou `ruzu-browser-1`).
- Ensuite, exécuter toutes les vérifications obligatoires de l’**Étape 5** du `SKILL.md` (`docker compose ps`, `curl https://<domain>/api/health`, `sudo ruzu-auth`, `sudo ruzu-pair`).
