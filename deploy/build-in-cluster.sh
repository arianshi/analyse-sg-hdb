#!/usr/bin/env bash
# Builds and tests the app on the EKS cluster, then pushes the image to ECR. Nothing is built on this Mac.
#
#   deploy/build-in-cluster.sh
#
# Needs: kubectl pointed at the analyse-sg-hdb cluster, aws credentials, terraform outputs in infra/terraform.
# Steps: refuse uncommitted changes; archive HEAD to S3; run the tests as a Job; if they pass, build and push the image
# with Kaniko; print the image digest. ECR tags are immutable, so every run gets a fresh tag.
set -euo pipefail

ROOT=$(cd "$(dirname "$0")/.." && pwd)
cd "$ROOT"

if [ -n "$(git status --porcelain)" ]; then
  echo "Commit or stash your changes first: the build uses HEAD." >&2
  exit 1
fi

TF=infra/terraform
out() { terraform -chdir="$TF" output -raw "$1"; }
BUCKET=$(out source_bucket)
ECR=$(out ecr_repository_url)
ROLE=$(out builder_role_arn)
REGION=$(out region)
CONTEXT=$(kubectl config current-context)
case "$CONTEXT" in
  *analyse-sg-hdb*) ;;
  *) echo "kubectl points at '$CONTEXT', not the analyse-sg-hdb cluster. Refusing to build there." >&2; exit 1 ;;
esac

SHORT=$(git rev-parse --short=7 HEAD)
TAG="${SHORT}-$(date -u +%Y%m%d%H%M%S)"
echo "Building tag $TAG from $(git rev-parse --short HEAD)"

WORK=$(mktemp -d)
trap 'rm -rf "$WORK"' EXIT
git archive --format=tar.gz -o "$WORK/source.tar.gz" HEAD
aws s3 cp "$WORK/source.tar.gz" "s3://$BUCKET/source/$TAG.tar.gz" --region "$REGION" >/dev/null

render() { sed -e "s|__TAG__|$TAG|g" -e "s|__BUCKET__|$BUCKET|g" -e "s|__ECR__|$ECR|g" "$1"; }

render deploy/k8s/build/builder.yaml | kubectl apply -f -
kubectl -n analyse-sg-hdb-build annotate serviceaccount builder "eks.amazonaws.com/role-arn=$ROLE" --overwrite >/dev/null

wait_job() {
  local name=$1
  if ! kubectl -n analyse-sg-hdb-build wait --for=condition=complete "job/$name" --timeout=45m 2>/dev/null; then
    echo "--- $name failed; logs follow" >&2
    kubectl -n analyse-sg-hdb-build logs "job/$name" --all-containers --tail=200 >&2 || true
    return 1
  fi
}

render deploy/k8s/build/test-job.yaml | kubectl apply -f -
wait_job "test-$TAG"
echo "Tests passed."

render deploy/k8s/build/image-job.yaml | kubectl apply -f -
wait_job "image-$TAG"

REPO_NAME=${ECR##*amazonaws.com/}
DIGEST=$(aws ecr describe-images --repository-name "$REPO_NAME" --image-ids "imageTag=$TAG" \
  --region "$REGION" --query 'imageDetails[0].imageDigest' --output text)
echo "Pushed: $ECR@$DIGEST"
