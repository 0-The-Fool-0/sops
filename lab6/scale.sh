#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"
mkdir -p out
go build -o out/load ./cmd/load
curl -fsS http://127.0.0.1:15601/api/lots | jq 'length' | xargs printf 'Лотов в каталоге: %s\n'
./k get nodes
./k get deploy auction
./k delete hpa auction --ignore-not-found
restore() {
  ./k scale deployment/auction --replicas=1
  ./k apply -f - < k8s/hpa.yaml
}
trap restore EXIT
: >out/scale.jsonl
for replicas in 1 3; do
  ./k scale deployment/auction --replicas="$replicas"
  ./k rollout status deployment/auction --timeout=120s
  ./k get pods -l app=auction -o wide
  # Allow endpoints to propagate, then warm the same HTTP path before every run.
  sleep 3
  out/load -duration 3s >/dev/null
  for run in 1 2 3; do
    echo "Реплик $replicas, опыт $run"
    out/load -duration 12s | tee -a out/scale.jsonl | jq .
    tail -1 out/scale.jsonl | jq -e --argjson count "$replicas" '(.replicas|length) == $count' >/dev/null
  done
done
jq -s '
  def mean: add/length;
  group_by(.replicas|length) | map({
    pods: (.[0].replicas|length), mean_rps: (map(.rps)|mean),
    mean_p95_ms: (map(.p95_ms)|mean), errors: (map(.errors)|add)
  }) | {series: ., speedup: (.[1].mean_rps / .[0].mean_rps)}
' out/scale.jsonl | tee out/summary.json
