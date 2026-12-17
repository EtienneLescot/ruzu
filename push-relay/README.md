# Ruzu Zero-Knowledge Push Relay (`push.ruzu.me`)

Micro-relais stateless (~0 €/mois sur Cloudflare Workers Free Tier) permettant aux VM auto-hébergées des utilisateurs de réveiller l’app iOS/Android sans jamais exposer tes clés privées APNs (`.p8`) ou FCM dans l’IaC public.

- **Zéro base de données, zéro log, zéro texte en clair :** les VM chiffrent `{ title, body, data }` localement en AES-256-GCM avec la clé `pushE2eKey` échangée au QR Pairing.

## Déploiement en 3 commandes

```bash
cd push-relay
npx wrangler login

# Secrets APNs (Apple Developer)
npx wrangler secret put APNS_KEY_ID
npx wrangler secret put APNS_TEAM_ID
npx wrangler secret put APNS_PRIVATE_KEY_P8

# Secret FCM (Firebase Service Account JSON)
npx wrangler secret put FCM_SERVICE_ACCOUNT_JSON

# Déployer sur Cloudflare Workers
npx wrangler deploy
```

Puis décommente `routes = [{ pattern = "push.ruzu.me", custom_domain = true }]` dans `wrangler.toml` et relance `npx wrangler deploy`.
