# Ruzu Zero-Knowledge Push Relay (`push.ruzu.me`)

Stateless Cloudflare Worker micro-relay (~€0/month on Cloudflare Workers Free Tier) allowing self-hosted Ruzu VMs to wake the native iOS/Android apps without ever shipping private APNs (`.p8`) or FCM credentials in the public IaC repository.

- **Zero database, zero payload logging, zero plaintext access:** VMs encrypt `{ title, body, data }` locally with AES-256-GCM using the per-device `pushE2eKey` exchanged during QR pairing (`ruzu://pair`).

## Deploy & Configure Secrets

```bash
cd push-relay
npx wrangler login

# APNs secrets (Apple Developer)
npx wrangler secret put APNS_KEY_ID
npx wrangler secret put APNS_TEAM_ID
npx wrangler secret put APNS_PRIVATE_KEY_P8

# FCM secret (Firebase Service Account JSON)
npx wrangler secret put FCM_SERVICE_ACCOUNT_JSON

# Deploy to Cloudflare Workers (bound to push.ruzu.me in wrangler.toml)
npx wrangler deploy
```

Health check endpoint: `GET https://push.ruzu.me/health`.
