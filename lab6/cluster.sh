#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"
source scripts/env.sh
nodes=(docker compose -f k8s/cluster.yaml)
case ${1:-up} in
  stop) "${nodes[@]}" stop; exit ;;
  up) ;;
  *) echo "Использование: ./cluster.sh [up|stop]" >&2; exit 2 ;;
esac
scripts/build.sh
"${nodes[@]}" up -d
for i in {1..90}; do
  if ./k get node sops6-server sops6-worker >/dev/null 2>&1; then break; fi
  sleep 2
done
./k wait --for=condition=Ready nodes/sops6-server nodes/sops6-worker --timeout=180s
./k -n kube-system rollout status deployment/coredns --timeout=240s
# Import locally built images into both containerd stores. No registry required.
for node in server worker; do
  images=(sops6-auction:local sops6-journal:local sops6-web:local)
  for image in postgres:16-alpine redis:7-alpine; do
    if ! "${nodes[@]}" exec -T "$node" ctr images ls -q | grep -Fx "docker.io/library/$image" >/dev/null; then
      docker image inspect "$image" >/dev/null 2>&1 || docker pull "$image"
      images+=("$image")
    fi
  done
  docker save --platform "linux/$(go env GOARCH)" "${images[@]}" | "${nodes[@]}" exec -T "$node" ctr images import --local -
done
./k create namespace auction --dry-run=client -o yaml | ./k apply -f -
./k create secret generic database --from-literal=password="$POSTGRES_PASSWORD" \
  --from-literal=url="postgres://auction:$POSTGRES_PASSWORD@postgres:5432/auction?sslmode=disable&connect_timeout=3" \
  --dry-run=client -o yaml | ./k apply -f -
./k apply -f - < k8s/storage.yaml
for app in postgres redis; do
  ./k rollout status deployment/"$app" --timeout=300s
done
# A new binary changes the deployment's pod template, even with the local tag.
revision=$(sha256sum out/{auction,journal,web} | sha256sum | cut -c1-16)
sed "s/metadata: {labels: {app: /metadata: {annotations: {revision: \"$revision\"}, labels: {app: /" k8s/apps.yaml | ./k apply -f -
for app in auction journal web; do
  ./k rollout status deployment/"$app" --timeout=180s
done
./k apply -f - < k8s/hpa.yaml
./k get pods -o wide
scripts/seed.sh http://127.0.0.1:15601
