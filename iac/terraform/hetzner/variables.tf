variable "hcloud_token" {
  description = "Hetzner Cloud API token (Read & Write)"
  type        = string
  sensitive   = true
}

variable "ssh_public_key_path" {
  description = "Path to your local SSH public key"
  type        = string
  default     = "~/.ssh/id_ed25519.pub"
}

variable "ssh_allowed_cidrs" {
  description = "CIDRs allowed to SSH into the VM (restrict to your IP if desired)"
  type        = list(string)
  default     = ["0.0.0.0/0", "::/0"]
}

variable "server_name" {
  description = "Name of the Ruzu VM"
  type        = string
  default     = "ruzu-vm"
}

variable "server_type" {
  description = "Hetzner x86_64 server type (4 vCPU / 8 Go RAM recommended for Chrome + Docker, e.g. cx33 or cpx32 if cx33 is out of stock)"
  type        = string
  default     = "cx33"
}

variable "location" {
  description = "Hetzner EU datacenter (fsn1 = Falkenstein, nbg1 = Nuremberg, hel1 = Helsinki)"
  type        = string
  default     = "fsn1"
}

variable "https_mode" {
  description = "HTTPS exposure mode: sslip (zero domain, auto TLS), tailscale (private zero open ports), or domain (custom DNS)"
  type        = string
  default     = "sslip"

  validation {
    condition     = contains(["sslip", "tailscale", "domain"], var.https_mode)
    error_message = "https_mode must be one of: sslip, tailscale, domain."
  }
}

variable "custom_domain" {
  description = "Custom domain when https_mode = domain (e.g. ruzu.yourdomain.com)"
  type        = string
  default     = ""
}

variable "repo_url" {
  description = "Git URL of your Ruzu repository cloned during cloud-init"
  type        = string
}

variable "timezone" {
  description = "Timezone for Chromium & routines"
  type        = string
  default     = "Europe/Paris"
}
