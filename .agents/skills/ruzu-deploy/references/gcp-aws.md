# Provider Playbook — Google Cloud (GCP) & AWS

Use this playbook when the user wants Ruzu on their existing GCP or AWS account (e.g., cloud credits or enterprise billing). **Always confirm the estimated monthly cost before creating** (8 GB `x86_64` VMs on GCP/AWS typically run €30–60/month without credits).

---

## 1. Google Cloud Platform (`gcloud` CLI)

- **Recommended machine:** `e2-standard-2` (`2 vCPU x86 / 8 GB RAM`) or `e2-standard-4` (`4 vCPU x86 / 16 GB RAM`), `60GB` `pd-balanced` disk, zone `europe-west9-a` (Paris) or `europe-west1-b` (Belgium).
- **Auth & project discovery:**
  ```bash
  gcloud projects list --limit=10 --format="table(projectId,name)"
  ```
- **Firewall rule (TCP 80/443 + UDP 443):**
  ```bash
  gcloud compute firewall-rules create ruzu-web \
    --project=<PROJECT_ID> \
    --allow=tcp:80,tcp:443,udp:443 \
    --target-tags=ruzu-vm \
    --quiet
  ```
- **Create Ubuntu 24.04 `x86_64` VM with Cloud-Init:**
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
- **Connect & verify:** `gcloud compute ssh ruzu-vm --zone=europe-west9-a --project=<PROJECT_ID>`, then execute **Step 5** of `SKILL.md`.

---

## 2. Amazon Web Services (`aws` CLI)

- **Recommended instance:** `t3.large` (`2 vCPU x86 / 8 GB RAM`) or `t3.xlarge` (`4 vCPU x86 / 16 GB RAM`), `60 GB gp3` EBS root volume, region `eu-west-3` (Paris).
- **Verify auth:** `aws sts get-caller-identity`
- **Security Group:** allow inbound TCP `22`, TCP `80`, TCP `443`, UDP `443`.
- **Launch EC2 Ubuntu 24.04 `x86_64`:** resolve Canonical's official Ubuntu 24.04 AMI (`owner 099720109477`) via `aws ec2 describe-images`, then run `aws ec2 run-instances --instance-type t3.large --user-data file://iac/cloud-init.yaml ...` with a 60 GB root disk.
- **Connect & verify:** `ssh ubuntu@<PUBLIC_IP>`, then execute **Step 5** of `SKILL.md`.
