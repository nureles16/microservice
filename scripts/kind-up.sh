#!/usr/bin/env bash
# Creates a local kind cluster and deploys everything. Safe to run again after a code change.
set -euo pipefail
cd "$(dirname "$0")/.."

CLUSTER=exam-platform
# Always name the context, so this script can never change another cluster
kube() { kubectl --context "kind-$CLUSTER" "$@"; }

./scripts/generate-keys.sh
set -a; . ./.env; set +a

echo "== Building images"
docker compose build --quiet

if ! kind get clusters 2>/dev/null | grep -qx "$CLUSTER"; then
    echo "== Creating cluster $CLUSTER"
    kind create cluster --config k8s/kind-cluster.yaml --wait 180s
fi

echo "== Loading images into the cluster"
for service in auth-service exam-service attempt-service result-service api-gateway; do
    kind load docker-image "exam-platform/$service:local" --name "$CLUSTER"
done

echo "== Creating secrets from .env and keys/"
kube apply -f k8s/base/namespace.yaml
secret() { kube create secret generic "$@" -n exam-platform --dry-run=client -o yaml | kube apply -f -; }
secret database-passwords \
    --from-literal=POSTGRES_PASSWORD="$POSTGRES_PASSWORD" \
    --from-literal=AUTH_DB_PASSWORD="$AUTH_DB_PASSWORD" \
    --from-literal=EXAM_DB_PASSWORD="$EXAM_DB_PASSWORD" \
    --from-literal=ATTEMPT_DB_PASSWORD="$ATTEMPT_DB_PASSWORD" \
    --from-literal=RESULT_DB_PASSWORD="$RESULT_DB_PASSWORD"
secret first-admin --from-literal=ADMIN_EMAIL="$ADMIN_EMAIL" --from-literal=ADMIN_PASSWORD="$ADMIN_PASSWORD"
secret jwt-key --from-file=jwt-private.pem=keys/jwt-private.pem
secret grafana-admin --from-literal=GRAFANA_ADMIN_PASSWORD="$GRAFANA_ADMIN_PASSWORD"

echo "== Deploying"
kube apply -k k8s/metrics-server
kube apply -k k8s/overlays/kind
# The tag "local" stays the same after a new build, so ask for new pods
kube rollout restart deployment -n exam-platform -l app.kubernetes.io/component=service

echo "== Waiting until everything is ready (some restarts are normal while Kafka and PostgreSQL start)"
kube rollout status statefulset/postgres statefulset/kafka -n exam-platform --timeout=10m
kube rollout status deployment -n exam-platform --timeout=10m

echo
echo "Ready. Gateway: http://localhost:8088   Grafana: http://localhost:3001 (user admin, password in .env)"
echo "Test it:   BASE_URL=http://localhost:8088 ./scripts/demo.sh"
echo "Remove it: kind delete cluster --name $CLUSTER"
