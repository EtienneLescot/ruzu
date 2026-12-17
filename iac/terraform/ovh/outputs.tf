locals {
  computed_url = (
    var.https_mode == "sslip"
    ? "https://${replace(openstack_compute_instance_v2.ruzu.access_ip_v4, ".", "-")}.sslip.io"
    : var.https_mode == "domain"
    ? "https://${var.custom_domain}"
    : "https://<host>.<tailnet>.ts.net (lance 'sudo tailscale up' puis 'sudo tailscale serve --bg --https=443 http://127.0.0.1:8787')"
  )
}

output "server_ipv4" {
  description = "Public IPv4 of your OVHcloud Ruzu VM"
  value       = openstack_compute_instance_v2.ruzu.access_ip_v4
}

output "ruzu_url" {
  description = "HTTPS URL of your Ruzu assistant"
  value       = local.computed_url
}

output "next_steps" {
  description = "Commands to finish Gemini login and display the Ruzu QR pairing code"
  value       = <<-EOT
    1. Attends ~3 min la fin de cloud-init : ssh ubuntu@${openstack_compute_instance_v2.ruzu.access_ip_v4} 'cloud-init status --wait'
    2. Connecte ton abonnement Gemini : ssh -t ubuntu@${openstack_compute_instance_v2.ruzu.access_ip_v4} 'sudo ruzu-auth'
    3. Affiche le QR code pour ton téléphone : ssh ubuntu@${openstack_compute_instance_v2.ruzu.access_ip_v4} 'sudo ruzu-pair'
  EOT
}
