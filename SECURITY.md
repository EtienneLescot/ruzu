# Security Policy — Ruzu (`ruzu.me`)

## Defense-in-Depth Architecture

Ruzu is designed as a 100% self-hosted (*Bring Your Own Server*) personal assistant:

- **Zero central database:** Your chat history, browser profile, cookies, and sessions stay strictly on your own VM.
- **Zero-knowledge credential handoff:** Passwords and 2FA codes sent from Android/iOS travel inside an **ECDH P-256 + AES-256-GCM** encrypted envelope authorized by device biometrics and are injected directly into Chrome via CDP — the LLM never sees plaintext credentials.
- **Revocable device tokens:** QR pairing (`ruzu://pair`) uses single-use, 5-minute SHA-256 bootstrap codes to mint per-device tokens stored in Android Keystore / iOS Keychain and revocable individually (`DELETE /api/pair/devices/:id`).
- **Strict Live Browser isolation:** Both HTTP and WebSocket `/live-browser` upgrades require either a valid Bearer/query token (using constant-time verification) or a short-lived HMAC-SHA256 signed `HttpOnly; SameSite=Lax; Secure` session cookie; tokens are stripped before proxying upstream.
- **Zero-friction auth & pairing rate limiting:** `agy-hub` enforces a zero-dependency, bounded-memory (10,000-entry TTL-evicted) IP rate limiter with proxy-spoofing protection (honoring the rightmost `X-Forwarded-For` / `X-Real-IP` only from trusted loopback or RFC 1918 Docker proxy peers):
  - `POST /api/pair/exchange` is limited to **10 requests per 15 minutes per IP** (`HTTP 429` + `Retry-After`).
  - Failed authentication attempts (`401`) on `/api/*`, `/live-browser`, and `/ws` trigger a **10-minute IP lockout (`HTTP 429` + `Retry-After`) after 30 failures within 10 minutes**; legitimate authenticated requests never increment or trigger the counter.
- **Upstream Cloud Firewalls (5/5 providers):** All supported deployment playbooks enforce upstream cloud perimeter filtering (inbound strictly TCP `22`, TCP `80`, TCP `443`, and UDP `443`, or TCP `22` only in `tailscale` mode) ahead of host UFW — **Hetzner** (`hcloud firewall`), **Scaleway** (`scw instance security-group`), **DigitalOcean** (`doctl compute firewall`), **GCP & AWS** (`gcloud compute firewall-rules` / EC2 Security Group), and **OVHcloud** (automatic `openstack_networking_secgroup_v2` via `iac/terraform/ovh` on Public Cloud, plus Edge Network Firewall configuration for Classic VPS).
- **Container & host hardening:**
  - `agy-hub` runs non-root (`USER node`) with `no-new-privileges:true`, `cap_drop: [ALL]`, and memory/PID limits.
  - `cdp-proxy` and `caddy` run with `no-new-privileges:true`, `cap_drop: [ALL]` (+ minimal capabilities), and resource limits; Chrome CDP (`9222`/`9223`) and KasmVNC (`3001`) are never bound to `0.0.0.0`.
  - `iac/install.sh` configures UFW (`22`, `80`, `443`), **Fail2Ban** on SSH, automatic **unattended-upgrades**, and key-only SSH (`PasswordAuthentication no`) whenever an authorized SSH public key is present.
  - For zero open public web ports, deploy with `RUZU_HTTPS_MODE=tailscale`.

## Automated Open-Source Security Scanning (CI)

Every push, pull request, and weekly scheduled run executes [`.github/workflows/security.yml`](.github/workflows/security.yml) and uploads SARIF reports to GitHub **Security → Code Scanning**:

- **CodeQL** (SAST for TypeScript/JavaScript)
- **Semgrep CE** (open-source SAST across TypeScript, Kotlin, Swift, Dockerfiles, Terraform)
- **Trivy** (SCA dependency CVEs, IaC misconfigurations, and built `agy-hub` container image CVEs)
- **Gitleaks** (secret detection across Git history)
- **ShellCheck + Hadolint + `npm audit`** (shell, Dockerfile, and Node dependency hygiene)
- **Dependabot** ([`.github/dependabot.yml`](.github/dependabot.yml)) for automated weekly dependency updates

## Reporting a Vulnerability

Please report suspected vulnerabilities privately via GitHub Security Advisories (`Security → Advisories → Report a vulnerability`) or by emailing `security@ruzu.me`. Do not open public issues for unpatched security bugs.
