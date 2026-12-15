# Deployment

## Status (2026-12-15)

- **Live:** https://hdb.sgpolicyanalytics.com serves the app over HTTPS.
- **Cluster:** EKS `analyse-sg-hdb`, two t3.medium nodes, in ap-southeast-1.
- **Image:** built and tested on the cluster from the committed source, pushed to ECR. The running image is the digest
  deployed at that time; the source commit is the one in `git log`.
- **Load balancer:** a classic load balancer for the app's Service, listening on **port 443 only**, terminating TLS with
  the ACM certificate `arn:aws:acm:ap-southeast-1:566817817397:certificate/86c5428a-e742-4c89-b65f-36f83fa4d9d6`.
  There is no port 80 listener, so nothing is served unencrypted.
- **Origin check:** off (`APP_SECURITY_ORIGIN_SECRET` is empty). It was designed for CloudFront, which is not in use.
- **CloudFront:** not created. AWS returned `AccessDenied: Your account must be verified before you can add new CloudFront
  resources`. The Terraform stage for it is `terraform apply -var origin_domain_name=<load balancer hostname>` once the
  account is verified.

## DNS (Vercel)

`sgpolicyanalytics.com` is hosted on Vercel's DNS. These records serve the app and the certificate:

| Name | Type | Value | Purpose |
|---|---|---|---|
| `hdb` | CNAME | the load balancer hostname | the app |
| `_947a535dd33f55c22b9ecf10f6b7ddf2.hdb` | CNAME | `_a4d72353bbb656a227f65b3764b8334f.wzccmgtwzk.acm-validations.aws.` | certificate validation |
| `@` and `*` | ALIAS | Vercel targets | the live root site |
| `@` | CAA | `pki.goog`, `sectigo.com`, `letsencrypt.org` | certificate authorities for the root |

The root CAA records have duplicates on Vercel (system-created and re-created on 2026-12-15). Identical values, harmless;
the duplicates can be deleted in the dashboard.

**Certificate renewal:** ACM renews automatically only if CAA allows `amazon.com`. The `hdb` subdomain has no CAA record
now, so it uses the root policy, which does not include Amazon. Renewal fails around 60 days before expiry. Fix: add
`0 issue "amazon.com"` at the domain root. This widens the domain's CA policy, so it needs a decision.

## What gets built

- One container image built on the cluster (Kaniko), from the committed source. No Docker daemon is needed on the
  development machine.
- The image contains the Spring Boot jar, with the Next.js explorer, insights and Ask pages inside it (the static export
  is served by the same process as the API).

## Steps (as run)

1. `terraform -chdir=infra/terraform apply` with the plan reviewed. Creates a VPC with one NAT gateway, an EKS cluster,
   an ECR repository, the source bucket for the build, the builder IAM role, and the CloudFront distribution.
2. `deploy/build-in-cluster.sh`: refuses uncommitted changes, uploads `HEAD` to S3, runs the test Job (every backend and
   frontend test), then the image Job, and prints `Pushed: <repo>@<digest>`.
3. `kubectl apply -k deploy/k8s`, then `kubectl set image` to that digest. Secrets (`APP_REFRESH_API_KEY`,
   `APP_SECURITY_ORIGIN_SECRET`, optionally `ANTHROPIC_API_KEY`) are created out of band, never committed.
4. Smoke test: `scripts/smoke.sh https://<cloudfront-domain>`.
5. Teardown: delete the Service first (releases the load balancer), then `terraform destroy`, then check for leftovers.

## Earlier issue

On 2026-12-15 the domain's DNS records were emptied in Vercel, and the domain briefly stopped being a DNS zone. The records
were restored from the list read before the change. The cause is not known; check the Vercel activity log.

## Guard rails

- The build script and the Kubernetes manifests refuse any kubectl context that is not the analyse-sg-hdb cluster. The
  other cluster in this account (`workflow-tracker`) is never touched.
- Every resource is prefixed `analyse-sg-hdb` and tagged `project=analyse-sg-hdb`.

## Traffic and encryption

- Browsers reach the app over HTTPS at `hdb.sgpolicyanalytics.com`. The load balancer terminates TLS and forwards plain
  HTTP to the app inside the cluster. There is no port 80 listener.
- The origin check (`X-Origin-Verify`) is off, so the load balancer serves the app directly. The app is the only process
  behind it.
- Locally, `make run-https` serves the app on `https://localhost:8443` with a self-signed certificate.

## Cost (estimate)

About US$0.30 an hour while the cluster is up, plus a few cents for CloudFront. The plan is to destroy the stack after
verification.
