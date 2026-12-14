module "eks" {
  source  = "terraform-aws-modules/eks/aws"
  version = "~> 21.0"

  name               = var.name
  kubernetes_version = var.kubernetes_version

  endpoint_public_access                   = true
  enable_cluster_creator_admin_permissions = true

  # The secrets key cannot be deleted at once: it waits out this window after `terraform destroy`.
  # 7 days is the shortest KMS allows (the module default is 30).
  kms_key_deletion_window_in_days = 7

  vpc_id     = module.vpc.vpc_id
  subnet_ids = module.vpc.private_subnets

  # No EBS CSI driver: the app keeps its one DuckDB file on an emptyDir, so there are no persistent volumes.
  addons = {
    coredns    = {}
    kube-proxy = {}
    vpc-cni = {
      before_compute = true
    }
  }

  # Keyed by the project name so the node group, its IAM role and its launch template all start with
  # analyse-sg-hdb (the module names them after the key, and "default" would look like any other cluster's).
  eks_managed_node_groups = {
    (var.name) = {
      instance_types = [var.node_instance_type]
      min_size       = var.node_count
      max_size       = var.node_count
      desired_size   = var.node_count
    }
  }
}
