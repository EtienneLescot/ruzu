# Ruzu Stateless OAuth Relay (`auth.ruzu.me`)

Stateless Cloudflare Worker (zero database, zero KV, zero token storage) enabling 1-tap Google Workspace OAuth from the Ruzu mobile app without requiring every consumer to create a Google Cloud project.

Users who prefer full per-VM sovereignty (and zero Google CASA user caps) can also enter their own Google OAuth `clientId` + `clientSecret` directly on their VM — in that mode the VM authenticates directly with Google and never contacts `auth.ruzu.me`.

## Configure Secrets & Deploy

```bash
cd auth-relay
npx wrangler secret put GOOGLE_CLIENT_ID
npx wrangler secret put GOOGLE_CLIENT_SECRET
npx wrangler deploy
```

Health check: `GET https://auth.ruzu.me/health`.
