# Security Policy — Ruzu (`ruzu.me`)

## Defense-in-Depth Architecture

Ruzu is designed as a 100% self-hosted (*Bring Your Own Server*) personal assistant:

- **Zero central database:** Your chat history, browser profile, cookies, and sessions stay strictly on your own VM.
- **Zero-knowledge credential handoff:** Passwords and 2FA codes sent from Android/iOS travel inside an **ECDH P-256 + AES-256-GCM** encrypted envelope authorized by device biometrics and are injected directly into Chrome via CDP — the LLM never sees plaintext credentials.
- **Revocable device tokens:** QR pairing (`ruzu://pair`) uses single-use, 5-minute SHA-256 bootstrap codes to mint per-device tokens stored in Android Keystore / iOS Keychain and revocable individually (`DELETE /api/pair/devices/:id`).
- **Strict Live Browser isolation:** Both HTTP and WebSocket `/live-browser` upgrades require either a valid Bearer/query token (using constant-time verification) or a short-lived HMAC-SHA256 signed `HttpOnly; SameSite=Lax; Secure` session cookie; tokens are stripped before proxying upstream.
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
