output "region" {
  description = "AWS region everything lives in."
  value       = var.region
}

output "cluster_name" {
  description = "EKS cluster name."
  value       = module.eks.cluster_name
}

output "kubeconfig_command" {
  description = "Command that points kubectl at the cluster."
  value       = "aws eks update-kubeconfig --region ${var.region} --name ${module.eks.cluster_name}"
}

output "ecr_repository_url" {
  description = "ECR repository the in-cluster build pushes the image to."
  value       = aws_ecr_repository.app.repository_url
}

output "source_bucket" {
  description = "S3 bucket that receives the source tarball for the in-cluster build."
  value       = aws_s3_bucket.source.bucket
}

output "builder_role_arn" {
  description = "IAM role (IRSA) that the in-cluster builder's service account assumes to read the source and push to ECR."
  value       = aws_iam_role.builder.arn
}

output "cloudfront_domain" {
  description = "Domain of the CloudFront distribution; empty until origin_domain_name is set and applied."
  value       = join("", aws_cloudfront_distribution.app[*].domain_name)
}

output "origin_secret" {
  description = "Value CloudFront sends in X-Origin-Verify; goes into the app's APP_SECURITY_ORIGIN_SECRET."
  value       = random_password.origin_secret.result
  sensitive   = true
}
