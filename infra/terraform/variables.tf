variable "region" {
  description = "AWS region for everything."
  type        = string
  default     = "ap-southeast-1"
}

variable "name" {
  description = "Name used for the EKS cluster, the VPC and as the prefix of every other resource."
  type        = string
  default     = "analyse-sg-hdb"
}

variable "kubernetes_version" {
  description = "EKS Kubernetes version. 1.37 was the newest EKS offered in ap-southeast-1 on 2026-12-14."
  type        = string
  default     = "1.37"
}

variable "node_instance_type" {
  description = "Instance type for the managed node group."
  type        = string
  default     = "t3.medium"
}

variable "node_count" {
  description = "Number of worker nodes."
  type        = number
  default     = 2
}

variable "vpc_cidr" {
  description = "CIDR block of the VPC. Two private and two public /24 subnets are carved out of it."
  type        = string
  default     = "10.42.0.0/16"
}
