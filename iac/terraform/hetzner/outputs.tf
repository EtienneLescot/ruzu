locals {
  computed_url = (
    var.https_mode == "sslip"
    ? "https://${replace(hcloud_server.ruzu.ipv4_address, ".", "-")}.sslip.io"
    : var.https_mode == "domain"
    ? "https://${var.custom_domain}"
    : "https://<host>.<tailnet>.ts.net (lance 'sudo tailscale up' puis 'sudo tailscale serve --bg --https=443 http://127.0.0.1:8787')"
  )
}

output "server_ipv4" {
  description = "Public IPv4 of your Ruzu VM"
  value       = hcloud_server.ruzu.ipv4_address
}

output "ruzu_url" {
  description = "HTTPS URL of your Ruzu assistant"
  value       = local.computed_url
}

output "next_steps" {
  description = "Commands to finish Gemini login and display the Ruzu QR pairing code"
  value       = <<-EOT
    1. Attends ~3 min la fin de cloud-init (vérifie avec : ssh root@${hcloud_server.ruzu.ipv4_address} 'cloud-init status --wait')
    2. Connecte ton abonnement Gemini : ssh -t root@${hcloud_server.ruzu.ipv4_address} 'ruzu-auth'
    3. Affiche le QR code pour ton téléphone : ssh root@${hcloud_server.ruzu.ipv4_address} 'ruzu-pair'
  EOT
}
