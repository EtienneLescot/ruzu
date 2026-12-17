terraform {
  required_version = ">= 1.6.0"

  required_providers {
    openstack = {
      source  = "terraform-provider-openstack/openstack"
      version = "~> 3.5"
    }
  }
}

# Authenticates via standard OVHcloud Public Cloud OpenStack env vars (`source openrc.sh`)
provider "openstack" {
  region = var.region
}

resource "openstack_compute_keypair_v2" "ruzu" {
  name       = "${var.server_name}-key"
  public_key = file(pathexpand(var.ssh_public_key_path))
}

resource "openstack_networking_secgroup_v2" "ruzu" {
  name        = "${var.server_name}-sg"
  description = "Ruzu VM firewall rules"
}

resource "openstack_networking_secgroup_rule_v2" "ssh" {
  direction         = "ingress"
  ethertype         = "IPv4"
  protocol          = "tcp"
  port_range_min    = 22
  port_range_max    = 22
  remote_ip_prefix  = var.ssh_allowed_cidr
  security_group_id = openstack_networking_secgroup_v2.ruzu.id
}

resource "openstack_networking_secgroup_rule_v2" "http" {
  count             = var.https_mode == "tailscale" ? 0 : 1
  direction         = "ingress"
  ethertype         = "IPv4"
  protocol          = "tcp"
  port_range_min    = 80
  port_range_max    = 80
  remote_ip_prefix  = "0.0.0.0/0"
  security_group_id = openstack_networking_secgroup_v2.ruzu.id
}

resource "openstack_networking_secgroup_rule_v2" "https_tcp" {
  count             = var.https_mode == "tailscale" ? 0 : 1
  direction         = "ingress"
  ethertype         = "IPv4"
  protocol          = "tcp"
  port_range_min    = 443
  port_range_max    = 443
  remote_ip_prefix  = "0.0.0.0/0"
  security_group_id = openstack_networking_secgroup_v2.ruzu.id
}

resource "openstack_networking_secgroup_rule_v2" "https_udp" {
  count             = var.https_mode == "tailscale" ? 0 : 1
  direction         = "ingress"
  ethertype         = "IPv4"
  protocol          = "udp"
  port_range_min    = 443
  port_range_max    = 443
  remote_ip_prefix  = "0.0.0.0/0"
  security_group_id = openstack_networking_secgroup_v2.ruzu.id
}

resource "openstack_compute_instance_v2" "ruzu" {
  name            = var.server_name
  image_name      = var.image_name
  flavor_name     = var.flavor_name
  key_pair        = openstack_compute_keypair_v2.ruzu.name
  security_groups = [openstack_networking_secgroup_v2.ruzu.name]

  network {
    name = "Ext-Net"
  }

  user_data = templatefile("${path.module}/cloud-init.yaml.tftpl", {
    repo_url      = var.repo_url
    https_mode    = var.https_mode
    custom_domain = var.custom_domain
    timezone      = var.timezone
  })
}
