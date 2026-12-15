# Deployment

## Status

**Not deployed.** The application runs locally from the same jar that the image contains. The AWS infrastructure
(Terraform in `infra/terraform`) has been validated and planned against the account, and the deploy job is written, but
nothing has been applied. The plan is to deploy, verify and destroy, and to record the results here with the date. That
step needs an explicit go-ahead because it costs money.

## What gets built

- One container image built on the cluster (Kaniko), from the committed source. No Docker daemon is needed on the
  development machine.
- The image contains the Spring Boot jar, with the Next.js explorer, insights and Ask pages inside it (the static export
  is served by the same process as the API).

## Steps (when approved)

1. `terraform -chdir=infra/terraform apply` with the plan reviewed. Creates a VPC with one NAT gateway, an EKS cluster,
   an ECR repository, the source bucket for the build, the builder IAM role, and the CloudFront distribution.
2. `deploy/build-in-cluster.sh`: refuses uncommitted changes, uploads `HEAD` to S3, runs the test Job (every backend and
   frontend test), then the image Job, and prints `Pushed: <repo>@<digest>`.
3. `kubectl apply -k deploy/k8s`, then `kubectl set image` to that digest. Secrets (`APP_REFRESH_API_KEY`,
   `APP_SECURITY_ORIGIN_SECRET`, optionally `ANTHROPIC_API_KEY`) are created out of band, never committed.
4. Smoke test: `scripts/smoke.sh https://<cloudfront-domain>`.
5. Teardown: delete the Service first (releases the load balancer), then `terraform destroy`, then check for leftovers.

## Guard rails

- The build script and the Kubernetes manifests refuse any kubectl context that is not the analyse-sg-hdb cluster. The
  other cluster in this account (`workflow-tracker`) is never touched.
- Every resource is prefixed `analyse-sg-hdb` and tagged `project=analyse-sg-hdb`.

## Traffic and encryption

- Browsers reach the app only over HTTPS through CloudFront's default certificate. HTTP is redirected to HTTPS.
- CloudFront adds a secret header (`X-Origin-Verify`). The application rejects requests without it, so the load
  balancer's plain-HTTP address serves nothing directly. Health probes are exempt.
- The hop from CloudFront to the load balancer is plain HTTP inside AWS. This is an accepted trade-off, stated in the
  README.
- Locally, `make run-https` serves the app on `https://localhost:8443` with a self-signed certificate.

## Cost (estimate, to be confirmed before apply)

About US$0.30 an hour while the cluster is up, plus a few cents for CloudFront. The plan is to destroy the stack after
verification.
