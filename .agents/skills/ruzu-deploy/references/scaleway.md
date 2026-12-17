# Playbook Fournisseur — Scaleway

Scaleway offre des datacenters en France (`fr-par-1`, `fr-par-2`) et aux Pays-Bas (`nl-ams-1`) avec une CLI officielle très propre (`scw`), facturation à l’heure et Cloud-Init natif.

---

## 1. Vérifier les instances `x86_64` 8 Go RAM en direct

- **Attention :** ne pas prendre `STARDUST` (1 Go RAM) ni les instances ARM64 (`COPARM1` / `AMP`).
- Chercher un modèle **`x86_64` ≥ 4 vCPU / 8 Go RAM** (ex. `DEV1-L`, `PLAY2-MICRO`/`PLAY2-PICO` → vérifier RAM, ou `POP2-4C-16G` / `PRO2-XS`) et **confirmer le prix horaire/mensuel en direct avec l’utilisateur** avant de créer.

---

## 2. Authentification (`scw` CLI)

1. Vérifier si `scw` est déjà configuré :
   ```bash
   scw info
   ```
2. Sinon, guider l’utilisateur :
   - Générer une clé API sur `https://console.scaleway.com/iam/api-keys` (avec un `Project ID`).
   - Configurer via `scw init` (ou `SCW_ACCESS_KEY`, `SCW_SECRET_KEY`, `SCW_DEFAULT_PROJECT_ID`, `SCW_DEFAULT_ZONE=fr-par-1`).
3. Lister les types x86_64 disponibles et leurs prix :
   ```bash
   scw instance server-type list zone=fr-par-1
   ```

---

## 3. Provisionnement avec Cloud-Init (après accord sur le prix)

```bash
# 1. Créer un security group ouvrant 22, 80, 443 TCP et 443 UDP
SG_ID=$(scw instance security-group create name=ruzu-sg zone=fr-par-1 -o json | jq -r .id)
scw instance security-group-rule create security-group-id="$SG_ID" direction=inbound action=accept protocol=TCP dest-port-from=22 zone=fr-par-1
scw instance security-group-rule create security-group-id="$SG_ID" direction=inbound action=accept protocol=TCP dest-port-from=80 zone=fr-par-1
scw instance security-group-rule create security-group-id="$SG_ID" direction=inbound action=accept protocol=TCP dest-port-from=443 zone=fr-par-1
scw instance security-group-rule create security-group-id="$SG_ID" direction=inbound action=accept protocol=UDP dest-port-from=443 zone=fr-par-1

# 2. Créer l'instance Ubuntu 24.04 x86_64 avec Cloud-Init (remplacer <TYPE>)
scw instance server create \
  name=ruzu-vm \
  type=<TYPE> \
  image=ubuntu_noble \
  zone=fr-par-1 \
  ip=new \
  security-group-id="$SG_ID" \
  cloud-init=@iac/cloud-init.yaml
```
*(Assure-toi que la clé SSH publique locale est enregistrée dans Scaleway IAM → SSH Keys avant la création.)*

---

## 4. Finalisation & Vérification

1. Récupérer l’IPv4 publique de l’instance.
2. Attendre `ssh root@<VM_IP> "cloud-init status --wait"`.
3. Enchaîner sur l’**Étape 5** du `SKILL.md` (`docker compose ps`, `curl https://<ip-tirets>.sslip.io/api/health`, `sudo ruzu-auth`, `sudo ruzu-pair`).
