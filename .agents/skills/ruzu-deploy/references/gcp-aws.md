# Playbook Fournisseurs — Google Cloud (GCP) & AWS

À utiliser si l’utilisateur préfère héberger Ruzu dans son compte GCP ou AWS existant (ex. crédits cloud ou entreprise). **Toujours confirmer le coût mensuel estimé avant création** (les VM x86 8 Go sur GCP/AWS coûtent généralement 30–60 €/mois hors crédits).

---

## 1. Google Cloud Platform (`gcloud` CLI)

- **Machine recommandée :** `e2-standard-2` (`2 vCPU x86 / 8 Go RAM`) ou `e2-standard-4` (`4 vCPU x86 / 16 Go RAM`), disque `60GB` `pd-balanced`, zone `europe-west9-a` (Paris) ou `europe-west1-b` (Belgique).
- **Auth & projet :**
  ```bash
  gcloud projects list --limit=10 --format="table(projectId,name)"
  ```
- **Pare-feu (ports 80/443 TCP + 443 UDP) :**
  ```bash
  gcloud compute firewall-rules create ruzu-web \
    --project=<PROJECT_ID> \
    --allow=tcp:80,tcp:443,udp:443 \
    --target-tags=ruzu-vm \
    --quiet
  ```
- **Création VM Ubuntu 24.04 avec Cloud-Init :**
  ```bash
  gcloud compute instances create ruzu-vm \
    --project=<PROJECT_ID> \
    --zone=europe-west9-a \
    --machine-type=e2-standard-2 \
    --image-family=ubuntu-2404-lts-amd64 \
    --image-project=ubuntu-os-cloud \
    --boot-disk-size=60GB \
    --tags=ruzu-vm \
    --metadata-from-file=user-data=iac/cloud-init.yaml \
    --quiet
  ```
- **Connexion & Vérif :** `gcloud compute ssh ruzu-vm --zone=europe-west9-a --project=<PROJECT_ID>` puis suivre l’**Étape 5** du `SKILL.md`.

---

## 2. Amazon Web Services (`aws` CLI)

- **Instance recommandée :** `t3.large` (`2 vCPU x86 / 8 Go RAM`) ou `t3.xlarge` (`4 vCPU x86 / 16 Go RAM`), volume EBS `60 Go gp3`, région `eu-west-3` (Paris).
- **Vérifier auth :** `aws sts get-caller-identity`
- **Security Group :** ouvrir inbound TCP `22`, TCP `80`, TCP `443`, UDP `443`.
- **Création EC2 Ubuntu 24.04 x86_64 :** récupérer l’AMI officielle Canonical Ubuntu 24.04 (`099720109477`) via `aws ec2 describe-images`, puis lancer `aws ec2 run-instances --instance-type t3.large --user-data file://iac/cloud-init.yaml ...` avec un disque racine de 60 Go.
- **Connexion & Vérif :** `ssh ubuntu@<PUBLIC_IP>` puis suivre l’**Étape 5** du `SKILL.md`.
