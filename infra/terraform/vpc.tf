data "aws_availability_zones" "available" {
  state = "available"
}

locals {
  azs = slice(data.aws_availability_zones.available.names, 0, 2)
}

module "vpc" {
  source  = "terraform-aws-modules/vpc/aws"
  version = "~> 6.0"

  name = var.name
  cidr = var.vpc_cidr
  azs  = local.azs

  # /24s carved out of vpc_cidr: .1 and .2 private, .101 and .102 public (10.42.1.0/24 and so on by default).
  private_subnets = [for i in range(2) : cidrsubnet(var.vpc_cidr, 8, i + 1)]
  public_subnets  = [for i in range(2) : cidrsubnet(var.vpc_cidr, 8, i + 101)]

  # One NAT gateway keeps cost down; the nodes live in the private subnets.
  enable_nat_gateway = true
  single_nat_gateway = true

  # Lets Kubernetes find the subnets for the LoadBalancer Service.
  public_subnet_tags  = { "kubernetes.io/role/elb" = 1 }
  private_subnet_tags = { "kubernetes.io/role/internal-elb" = 1 }
}
