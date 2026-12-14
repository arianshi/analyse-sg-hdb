# In-cluster build. CodeBuild is not used: every CodeBuild concurrency quota in this account is 0.
# deploy/build-in-cluster.sh uploads a tarball of HEAD to the bucket below, then runs the tests and a Kaniko
# image build as Jobs on the cluster. Those Jobs use the `builder` service account, which assumes the IRSA
# role at the bottom of this file.

data "aws_caller_identity" "current" {}

# Versioning stays off (the default): every upload goes to a fresh key.
resource "aws_s3_bucket" "source" {
  bucket        = "${var.name}-build-source-${data.aws_caller_identity.current.account_id}"
  force_destroy = true
}

resource "aws_s3_bucket_public_access_block" "source" {
  bucket                  = aws_s3_bucket.source.id
  block_public_acls       = true
  block_public_policy     = true
  ignore_public_acls      = true
  restrict_public_buckets = true
}

# Only the `builder` service account in the analyse-sg-hdb-build namespace can assume the role. The names
# in the subject must match deploy/k8s/build/builder.yaml.
data "aws_iam_policy_document" "builder_assume" {
  statement {
    actions = ["sts:AssumeRoleWithWebIdentity"]
    principals {
      type        = "Federated"
      identifiers = [module.eks.oidc_provider_arn]
    }
    condition {
      test     = "StringEquals"
      variable = "${module.eks.oidc_provider}:sub"
      values   = ["system:serviceaccount:analyse-sg-hdb-build:builder"]
    }
    condition {
      test     = "StringEquals"
      variable = "${module.eks.oidc_provider}:aud"
      values   = ["sts.amazonaws.com"]
    }
  }
}

resource "aws_iam_role" "builder" {
  name               = "${var.name}-builder"
  assume_role_policy = data.aws_iam_policy_document.builder_assume.json
}

data "aws_iam_policy_document" "builder" {
  statement {
    actions   = ["s3:GetObject"]
    resources = ["${aws_s3_bucket.source.arn}/source/*"]
  }
  statement {
    actions   = ["ecr:GetAuthorizationToken"]
    resources = ["*"]
  }
  statement {
    actions = [
      "ecr:BatchCheckLayerAvailability",
      "ecr:BatchGetImage",
      "ecr:GetDownloadUrlForLayer",
      "ecr:InitiateLayerUpload",
      "ecr:UploadLayerPart",
      "ecr:CompleteLayerUpload",
      "ecr:PutImage",
    ]
    resources = [aws_ecr_repository.app.arn]
  }
}

resource "aws_iam_role_policy" "builder" {
  role   = aws_iam_role.builder.id
  policy = data.aws_iam_policy_document.builder.json
}
