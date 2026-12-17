#!/usr/bin/env bash
set -euo pipefail

# Ruzu — Turnkey VM Setup Script (Ubuntu 22.04/24.04/26.04 & Debian 12)
# Supports 3 automatic HTTPS modes (100% iOS ATS strict compliant):
#   1. sslip     (default): Caddy + <ip-dashed>.sslip.io (zero domain, zero VPN app)
#   2. tailscale           : Tailscale Serve (*.ts.net, zero open public ports)
#   3. domain              : Caddy + your own DNS A record

RUZU_DIR="${RUZU_DIR:-$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)}"
RUZU_HTTPS_MODE="${RUZU_HTTPS_MODE:-}"
RUZU_CUSTOM_DOMAIN="${RUZU_CUSTOM_DOMAIN:-}"
RUZU_TZ="${TZ:-Europe/Paris}"
NONINTERACTIVE="${RUZU_NONINTERACTIVE:-0}"

log() { echo -e "\033[1;32m[ruzu]\033[0m $*"; }
warn() { echo -e "\033[1;33m[ruzu]\033[0m $*"; }
err() { echo -e "\033[1;31m[ruzu]\033[0m $*" >&2; }

if [[ "${EUID}" -ne 0 ]]; then
  err "Lance ce script en root (sudo bash iac/install.sh)."
  exit 1
fi

log "Installation de Ruzu dans ${RUZU_DIR}…"

# 1. Base packages, host security & Docker
export DEBIAN_FRONTEND=noninteractive
export NEEDRESTART_MODE=l
export NEEDRESTART_SUSPEND=1
apt-get update -qq
apt-get install -y -qq curl ca-certificates jq gnupg ufw openssl fail2ban unattended-upgrades >/dev/null

if ! command -v docker >/dev/null 2>&1; then
  log "Installation de Docker Engine + Compose…"
  curl -fsSL https://get.docker.com | sh >/dev/null
  systemctl enable --now docker
fi

# 2. Choose HTTPS mode
if [[ -z "${RUZU_HTTPS_MODE}" ]]; then
  if [[ "${NONINTERACTIVE}" == "1" ]]; then
    RUZU_HTTPS_MODE="sslip"
  else
    echo ""
    echo "Choisis comment ton téléphone se connecte en HTTPS à cette VM :"
    echo "  1) Automatique sans domaine (Caddy + sslip.io — recommandé, zéro app tierce)"
    echo "  2) Privé via Tailscale Serve (*.ts.net — zéro port public ouvert)"
    echo "  3) Ton propre nom de domaine (Caddy + Let's Encrypt)"
    read -r -p "Choix [1-3, défaut=1] : " choice
    case "${choice:-1}" in
      2) RUZU_HTTPS_MODE="tailscale" ;;
      3) RUZU_HTTPS_MODE="domain" ;;
      *) RUZU_HTTPS_MODE="sslip" ;;
    esac
  fi
fi

PUBLIC_IP="$(curl -4 -fsS https://api.ipify.org || hostname -I | awk '{print $1}')"
RUZU_DOMAIN=""
RUZU_PUBLIC_URL=""
AUTH_MODE="token"
COMPOSE_PROFILE_ARGS=()

case "${RUZU_HTTPS_MODE}" in
  sslip)
    DASHED_IP="${PUBLIC_IP//./-}"
    RUZU_DOMAIN="${DASHED_IP}.sslip.io"
    RUZU_PUBLIC_URL="https://${RUZU_DOMAIN}"
    AUTH_MODE="token"
    COMPOSE_PROFILE_ARGS=(--profile caddy)
    log "Mode HTTPS : Caddy + Let's Encrypt automatique sur ${RUZU_PUBLIC_URL}"
    ;;

  domain)
    if [[ -z "${RUZU_CUSTOM_DOMAIN}" && "${NONINTERACTIVE}" != "1" ]]; then
      read -r -p "Ton nom de domaine (ex. ruzu.mondomaine.fr) : " RUZU_CUSTOM_DOMAIN
    fi
    if [[ -z "${RUZU_CUSTOM_DOMAIN}" ]]; then
      err "RUZU_CUSTOM_DOMAIN est requis en mode 'domain'."
      exit 1
    fi
    RUZU_DOMAIN="${RUZU_CUSTOM_DOMAIN}"
    RUZU_PUBLIC_URL="https://${RUZU_DOMAIN}"
    AUTH_MODE="token"
    COMPOSE_PROFILE_ARGS=(--profile caddy)
    log "Mode HTTPS : Caddy + Let's Encrypt sur ${RUZU_PUBLIC_URL}"
    ;;

  tailscale)
    AUTH_MODE="token"
    if ! command -v tailscale >/dev/null 2>&1; then
      log "Installation de Tailscale…"
      curl -fsSL https://tailscale.com/install.sh | sh >/dev/null
    fi
    TS_DNS="$(tailscale status --json 2>/dev/null | jq -r '.Self.DNSName // empty' | sed 's/\.$//')"
    if [[ -z "${TS_DNS}" ]]; then
      warn "Tailscale n'est pas encore connecté. Lance 'sudo tailscale up' puis 'sudo tailscale serve --bg --https=443 http://127.0.0.1:8787'."
      RUZU_PUBLIC_URL=""
    else
      tailscale serve --bg --https=443 http://127.0.0.1:8787 >/dev/null 2>&1 || true
      RUZU_PUBLIC_URL="https://${TS_DNS}"
      log "Mode HTTPS : Tailscale Serve actif sur ${RUZU_PUBLIC_URL}"
    fi
    ;;

  *)
    err "Mode HTTPS inconnu: ${RUZU_HTTPS_MODE} (attendu: sslip, tailscale ou domain)"
    exit 1
    ;;
esac

# 3. Generate .env if missing (preserving existing secrets on re-run)
ENV_FILE="${RUZU_DIR}/.env"
if [[ ! -f "${ENV_FILE}" ]]; then
  ADMIN_TOKEN="$(openssl rand -hex 32)"
  cat > "${ENV_FILE}" <<EOF
AGY_HUB_PORT=8787
KASMVNC_PORT=3001
AGY_DOTS_AUTH_MODE=${AUTH_MODE}
AGY_DOTS_TOKEN=${ADMIN_TOKEN}
RUZU_PUBLIC_URL=${RUZU_PUBLIC_URL}
RUZU_PUSH_RELAY_URL=https://push.ruzu.me
TZ=${RUZU_TZ}
APNS_BUNDLE_ID=me.ruzu.app
EOF
  chmod 0600 "${ENV_FILE}"
  log "Fichier .env créé avec jeton 256 bits sécurisé."
else
  if [[ -n "${RUZU_PUBLIC_URL}" ]]; then
    if grep -q '^RUZU_PUBLIC_URL=' "${ENV_FILE}"; then
      sed -i "s|^RUZU_PUBLIC_URL=.*|RUZU_PUBLIC_URL=${RUZU_PUBLIC_URL}|" "${ENV_FILE}"
    else
      echo "RUZU_PUBLIC_URL=${RUZU_PUBLIC_URL}" >> "${ENV_FILE}"
    fi
  fi
fi

# 4. Render Caddyfile for sslip/domain modes
if [[ "${RUZU_HTTPS_MODE}" == "sslip" || "${RUZU_HTTPS_MODE}" == "domain" ]]; then
  sed "s|\${RUZU_DOMAIN}|${RUZU_DOMAIN}|g" "${RUZU_DIR}/iac/Caddyfile.tmpl" > "${RUZU_DIR}/iac/Caddyfile"
fi

# 5. Firewall (UFW), Fail2Ban, automatic security updates & SSH key-only hardening
log "Configuration du pare-feu UFW…"
ufw allow OpenSSH >/dev/null 2>&1 || ufw allow 22/tcp >/dev/null 2>&1 || true
if [[ "${RUZU_HTTPS_MODE}" == "sslip" || "${RUZU_HTTPS_MODE}" == "domain" ]]; then
  ufw allow 80/tcp >/dev/null 2>&1 || true
  ufw allow 443/tcp >/dev/null 2>&1 || true
  ufw allow 443/udp >/dev/null 2>&1 || true
fi
ufw --force enable >/dev/null 2>&1 || true

log "Activation de Fail2Ban (SSH) et des mises à jour de sécurité automatiques…"
cat > /etc/fail2ban/jail.d/ruzu-sshd.local <<'EOF'
[sshd]
enabled = true
backend = systemd
maxretry = 5
findtime = 10m
bantime = 1h
EOF
systemctl enable --now fail2ban >/dev/null 2>&1 || true
systemctl reload-or-restart fail2ban >/dev/null 2>&1 || true

cat > /etc/apt/apt.conf.d/20auto-upgrades <<'EOF'
APT::Periodic::Update-Package-Lists "1";
APT::Periodic::Unattended-Upgrade "1";
EOF
systemctl enable --now unattended-upgrades >/dev/null 2>&1 || true

# Disable SSH password login automatically ONLY if an SSH public key is already authorized
HAS_SSH_KEY=0
for auth_file in /root/.ssh/authorized_keys /home/ubuntu/.ssh/authorized_keys /home/debian/.ssh/authorized_keys; do
  if [[ -s "${auth_file}" ]] && grep -qE '^(ssh-(ed25519|rsa)|ecdsa-sha2-)' "${auth_file}"; then
    HAS_SSH_KEY=1
    break
  fi
done
if [[ "${HAS_SSH_KEY}" == "1" ]]; then
  mkdir -p /etc/ssh/sshd_config.d
  rm -f /etc/ssh/sshd_config.d/99-ruzu-hardening.conf
  # OpenSSH uses first-match-wins: 00-* overrides 50-cloud-init.conf cleanly
  cat > /etc/ssh/sshd_config.d/00-ruzu-hardening.conf <<'EOF'
PasswordAuthentication no
KbdInteractiveAuthentication no
PermitRootLogin prohibit-password
EOF
  if sshd -t >/dev/null 2>&1; then
    systemctl reload ssh >/dev/null 2>&1 || systemctl reload sshd >/dev/null 2>&1 || true
    log "SSH durci : authentification par clé uniquement activée."
  else
    rm -f /etc/ssh/sshd_config.d/00-ruzu-hardening.conf
  fi
fi

# 6. Install handy CLI shortcuts (/usr/local/bin/ruzu-pair and /usr/local/bin/ruzu-auth)
cat > /usr/local/bin/ruzu-pair <<EOF
#!/usr/bin/env bash
set -euo pipefail
cd "${RUZU_DIR}"
docker compose -f docker-compose.yml -f iac/docker-compose.prod.yml exec -T agy-hub node /app/dist/pair-cli.js "\${1:-}"
EOF
chmod 0755 /usr/local/bin/ruzu-pair

cat > /usr/local/bin/ruzu-auth <<EOF
#!/usr/bin/env bash
set -euo pipefail
cd "${RUZU_DIR}"
if [[ "\${1:-}" == "--status" ]]; then
  if ! docker compose -f docker-compose.yml -f iac/docker-compose.prod.yml exec -T agy-hub agy login --status; then
    echo "[ruzu] Not signed in yet. Run: sudo ruzu-auth" >&2
    exit 1
  fi
  exit 0
fi
docker compose -f docker-compose.yml -f iac/docker-compose.prod.yml exec agy-hub agy login --no-browser
docker compose -f docker-compose.yml -f iac/docker-compose.prod.yml restart agy-hub >/dev/null
echo "[ruzu] Gemini authentication saved and agy-hub restarted."
EOF
chmod 0755 /usr/local/bin/ruzu-auth

# 7. Launch Docker stack
log "Construction et démarrage des conteneurs Ruzu…"
cd "${RUZU_DIR}"
docker compose -f docker-compose.yml -f iac/docker-compose.prod.yml ${COMPOSE_PROFILE_ARGS[@]+"${COMPOSE_PROFILE_ARGS[@]}"} up -d --build

log "Attente du démarrage de Ruzu…"
for i in $(seq 1 60); do
  if curl -fsS http://127.0.0.1:8787/api/health >/dev/null 2>&1; then
    break
  fi
  sleep 2
done

echo ""
log "Ruzu est en ligne !"
if [[ -n "${RUZU_PUBLIC_URL}" ]]; then
  log "URL HTTPS : ${RUZU_PUBLIC_URL}"
fi
echo ""
echo "  Étape suivante 1 : Connecte ton compte Gemini (1 seule fois) :"
echo "      sudo ruzu-auth"
echo ""
echo "  Étape suivante 2 : Scanne le QR code dans l'app mobile Ruzu :"
echo "      sudo ruzu-pair"
echo ""

if [[ "${NONINTERACTIVE}" != "1" && -n "${RUZU_PUBLIC_URL}" ]]; then
  /usr/local/bin/ruzu-pair "${RUZU_PUBLIC_URL}" || true
fi
