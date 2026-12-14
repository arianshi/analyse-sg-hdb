# HTTPS for the app. CloudFront terminates TLS on its default *.cloudfront.net certificate and forwards to the
# load balancer that the Kubernetes Service creates. That hostname exists only once the app is deployed, so
# Terraform runs twice: first with origin_domain_name empty (no distribution), then with the hostname set.

variable "origin_domain_name" {
  description = "Hostname of the load balancer the Kubernetes Service created. Empty on the first apply (no distribution is created); set it on the second."
  type        = string
  default     = ""

  validation {
    condition     = can(regex("^[A-Za-z0-9.-]*$", var.origin_domain_name))
    error_message = "origin_domain_name must be a bare hostname (no scheme, port or path), for example abc-123.ap-southeast-1.elb.amazonaws.com."
  }
}

# Shared secret: CloudFront sends it as X-Origin-Verify and the app answers 403 to requests without it.
# Always created, because the Kubernetes Secret needs it before the distribution exists.
resource "random_password" "origin_secret" {
  length  = 32
  special = false
}

data "aws_cloudfront_cache_policy" "caching_disabled" {
  name = "Managed-CachingDisabled"
}

data "aws_cloudfront_origin_request_policy" "all_viewer_except_host" {
  name = "Managed-AllViewerExceptHostHeader"
}

data "aws_cloudfront_response_headers_policy" "security_headers" {
  name = "Managed-SecurityHeadersPolicy"
}

resource "aws_cloudfront_distribution" "app" {
  count = var.origin_domain_name == "" ? 0 : 1

  enabled     = true
  comment     = var.name
  price_class = "PriceClass_200"

  origin {
    origin_id   = "load-balancer"
    domain_name = var.origin_domain_name

    custom_origin_config {
      http_port              = 80
      https_port             = 443
      origin_protocol_policy = "http-only"
      origin_ssl_protocols   = ["TLSv1.2"]
      origin_read_timeout    = 60
    }

    custom_header {
      name  = "X-Origin-Verify"
      value = random_password.origin_secret.result
    }
  }

  default_cache_behavior {
    target_origin_id       = "load-balancer"
    viewer_protocol_policy = "redirect-to-https"
    allowed_methods        = ["GET", "HEAD", "OPTIONS", "PUT", "POST", "PATCH", "DELETE"]
    cached_methods         = ["GET", "HEAD"]
    compress               = true

    cache_policy_id            = data.aws_cloudfront_cache_policy.caching_disabled.id
    origin_request_policy_id   = data.aws_cloudfront_origin_request_policy.all_viewer_except_host.id
    response_headers_policy_id = data.aws_cloudfront_response_headers_policy.security_headers.id
  }

  restrictions {
    geo_restriction {
      restriction_type = "none"
    }
  }

  viewer_certificate {
    cloudfront_default_certificate = true
  }
}
