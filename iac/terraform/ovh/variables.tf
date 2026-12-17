variable "region" {
  description = "OVHcloud Public Cloud region (e.g. GRA11, SBG5, BHS5)"
  type        = string
  default     = "GRA11"
}

variable "ssh_public_key_path" {
  description = "Path to your local SSH public key"
  type        = string
  default     = "~/.ssh/id_ed25519.pub"
}

variable "ssh_allowed_cidr" {
  description = "CIDR allowed for SSH access"
  type        = string
  default     = "0.0.0.0/0"
}

variable "server_name" {
  description = "Name of the Ruzu VM instance"
  type        = string
  default     = "ruzu-vm"
}

variable "flavor_name" {
  description = "OVHcloud flavor (d2-8 = 4 vCPU / 8 Go RAM recommended for Chrome + Docker)"
  type        = string
  default     = "d2-8"
}

variable "image_name" {
  description = "OVHcloud Ubuntu image name"
  type        = string
  default     = "Ubuntu 24.04"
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
