---
name: ruzu-deploy
description: >-
  End-to-end, provider-agnostic deployment skill for Ruzu (ruzu.me). Guides any
  coding agent to provision or connect to an x86_64 Ubuntu 24.04 VM (OVHcloud,
  Hetzner, Scaleway, DigitalOcean, GCP/AWS, or any existing Linux VPS), install
  the Docker + Chrome/CUA + Caddy HTTPS stack, verify live strict TLS, connect
  Gemini (`sudo ruzu-auth`), and emit the one-time mobile QR code (`sudo ruzu-pair`).
---

# Ruzu — Skill de déploiement VM sans friction (`ruzu-deploy`)

Tu déploies **Ruzu** (`https://ruzu.me`), un assistant personnel autonome 100 % auto-hébergé.
Ton objectif : amener l’utilisateur **de zéro jusqu’au scan du QR code dans son app mobile Ruzu**, avec le moins de friction possible, quel que soit son hébergeur.

---

## 0. Prérequis techniques non négociables (tous fournisseurs)

- **Architecture CPU : `x86_64` (`amd64`) OBLIGATOIRE.** Ne jamais choisir ARM64 (`CAX`, `Ampere`, `t4g`, etc.) : l’image `lscr.io/linuxserver/chrome` (vrai Google Chrome Linux + synchro Google Password Manager) est exclusivement `amd64`.
- **OS : Ubuntu 24.04 LTS** (ou Debian 12). **Jamais Windows Server** (conteneurs Linux natifs + surcoût licence).
- **Taille recommandée : 4 vCPU / 8 Go RAM / ≥ 60–80 Go NVMe SSD.** *(4 Go RAM est juste pendant le build Docker initial et la navigation multi-onglets Chrome.)*
- **Ports réseau entrants :**
  - Mode `sslip` *(défaut — HTTPS automatique Let's Encrypt sans nom de domaine)* ou `domain` : TCP `22`, `80`, `443` + UDP `443`.
  - Mode `tailscale` *(zéro port web public)* : TCP `22` uniquement.

---

## 1. Étape 1 — Diagnostic local silencieux (avant de poser des questions)

Vérifie en une commande quels outils et clés SSH existent déjà sur la machine de l’utilisateur :

- **Clé SSH publique :** `~/.ssh/id_ed25519.pub` (ou `~/.ssh/id_rsa.pub`). Si absente, tu proposeras d’en générer une (`ssh-keygen -t ed25519`).
- **CLI disponibles :** `ssh`, `terraform`, `hcloud` (Hetzner), `ovhcloud` / `openstack` (OVH), `scw` (Scaleway), `doctl` (DigitalOcean), `gcloud` (GCP), `aws` (AWS).

Ne jamais afficher le contenu des clés privées ni des tokens.

---

## 2. Étape 2 — Question unique d’orientation

Si l’utilisateur ne l’a pas déjà précisé dans son prompt, pose **une seule question courte** :

1. **As-tu déjà une VM Linux prête** *(IP + accès SSH)*, **ou veux-tu qu’on en crée une** ?
2. **Chez quel fournisseur ?** (`OVHcloud`, `Hetzner`, `Scaleway`, `DigitalOcean`, `GCP / AWS`, ou `Autre VPS déjà existant`)
3. *(Optionnel, défaut recommandé : `sslip`)* Mode HTTPS : automatique gratuit `<ip>.sslip.io` *(défaut)*, privé `Tailscale`, ou ton propre domaine ?

---

## 3. Étape 3 — Charger le playbook du fournisseur choisi

Lis **uniquement** la référence correspondant au choix de l’utilisateur avant d’agir :

| Fournisseur / Scénario | Playbook à lire |
| :--- | :--- |
| **OVHcloud** (VPS classique `VPS-2`/`VPS-3` ou Public Cloud `d2-8`) | [references/ovhcloud.md](references/ovhcloud.md) |
| **Hetzner Cloud** (`hcloud` CLI, Terraform ou Console Cloud-Init) | [references/hetzner.md](references/hetzner.md) |
| **Scaleway** (`scw` CLI ou Console Cloud-Init) | [references/scaleway.md](references/scaleway.md) |
| **DigitalOcean** (`doctl` CLI ou Console Cloud-Init) | [references/digitalocean.md](references/digitalocean.md) |
| **Google Cloud / AWS** (`gcloud` / `aws` CLI) | [references/gcp-aws.md](references/gcp-aws.md) |
| **VPS déjà existant / autre hébergeur** (Netcup, Contabo, serveur perso…) | [references/existing-vps.md](references/existing-vps.md) |

---

## 4. Étape 4 — Règles d’or pendant le provisionnement

1. **Vérifier le stock et le prix EN DIRECT avant toute création facturable.** Les gammes d’entrée x86 8 Go (ex. Hetzner `cx33`, OVH `VPS-2` France Linux) peuvent être temporairement en rupture. Ne jamais supposer qu’un vieux SKU existe encore ni cliquer sur un bouton de paiement sans accord explicite de l’utilisateur.
2. **Utiliser la voie la moins coûteuse en friction :**
   - VM déjà livrée → SSH direct + `iac/install.sh` (voir [references/existing-vps.md](references/existing-vps.md)).
   - CLI cloud déjà authentifiée → provisionnement direct avec `iac/cloud-init.yaml` + clé SSH locale.
   - Sinon → proposer au choix la CLI/token API, Terraform (`iac/terraform/`), ou le copier-coller de `iac/cloud-init.yaml` dans la console web.
3. **Ne jamais contourner** un login, un 2FA, un CAPTCHA ou une page de paiement : demander à l’utilisateur de valider cette étape lui-même.

---

## 5. Étape 5 — Vérification obligatoire de bout en bout (ne pas s’arrêter avant !)

Une fois l’installation lancée (via `cloud-init.yaml` ou `iac/install.sh`), exécute **toutes** ces vérifications :

1. **Si Cloud-Init a été utilisé :** attendre la fin propre :
   ```bash
   ssh <user>@<VM_IP> "cloud-init status --wait"
   ```
   *(En cas d’erreur, inspecter `sudo tail -n 100 /var/log/cloud-init-output.log` et corriger.)*
2. **Vérifier les 4 conteneurs Docker :**
   ```bash
   ssh <user>@<VM_IP> "cd /opt/ruzu && sudo docker compose -f docker-compose.yml -f iac/docker-compose.prod.yml --profile caddy ps"
   ```
   Attendu : `browser` (`healthy`), `cdp-proxy` (`healthy`), `agy-hub` (`healthy`), `caddy` (`Up` en mode `sslip`/`domain`).
3. **Vérifier le HTTPS public en TLS strict (jamais `curl -k`) :**
   ```bash
   curl -fsS "https://<IP_TIRETS>.sslip.io/api/health"
   ```
   *(Attendre 15–30 s si Caddy émet encore le certificat Let's Encrypt au premier démarrage. Si timeout, vérifier le pare-feu cloud + UFW sur TCP 80/443.)*
   Attendu : JSON contenant `"ok":true`.
4. **Vérifier la connexion Gemini (`agy`) :**
   ```bash
   ssh <user>@<VM_IP> "sudo ruzu-auth --status"
   ```
   - Si non connecté (code de sortie ≠ 0), donner la commande exacte à l’utilisateur (ou la lancer en session interactive) :
     ```bash
     ssh -t <user>@<VM_IP> "sudo ruzu-auth"
     ```
     Cela exécute `agy login --no-browser`, affiche l’URL Google OAuth à ouvrir sur PC/téléphone, demande le code d’autorisation, puis redémarre automatiquement `agy-hub`.
5. **Générer le QR code d’appairage mobile :**
   ```bash
   ssh <user>@<VM_IP> "sudo ruzu-pair"
   ```
   Afficher à l’utilisateur :
   - Le **QR code** (ou le lien `ruzu://pair?...` valable 5 min, usage unique)
   - L’**URL HTTPS** de sa VM (`https://<ip-tirets>.sslip.io`)
   - L’instruction : *« Ouvre l’app Ruzu sur ton téléphone → Scanner le QR code. »*

---

## 6. Sécurité & Hygiène

- Ne **jamais** exécuter `docker compose down -v` (supprime le profil Chrome, l’auth Gemini et la base SQLite).
- Ne **jamais** afficher, logguer ou committer `.env`, `AGY_DOTS_TOKEN`, tokens API cloud ou mots de passe initiaux de VPS.
- Si la VM a été livrée avec un mot de passe SSH initial (ex. OVH VPS), **installer la clé publique SSH locale (`~/.ssh/id_ed25519.pub`) dès la première connexion** et proposer de désactiver `PasswordAuthentication` dans `/etc/ssh/sshd_config` une fois la connexion par clé vérifiée.
