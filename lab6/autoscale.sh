#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"
mkdir -p out
go build -o out/load ./cmd/load
./k apply -f - < k8s/hpa.yaml
./k -n kube-system rollout status deployment/metrics-server --timeout=180s
snapshot(){
  date -Is
  ./k get hpa auction
  ./k get deploy auction
}
# A previous load test may still be visible in metrics-server.
idle() {
  [[ $(./k get deployment auction -o jsonpath='{.spec.replicas}/{.status.readyReplicas}') == 1/1 ]] &&
    ./k get hpa auction -o json | jq -e '(.status.currentReplicas == 1) and ((.status.currentMetrics[0].resource.current.averageUtilization // 100) < 70)' >/dev/null
}
echo "Ожидаю исходного состояния с одной репликой"
for i in {1..40}; do
  if idle; then break; fi
  sleep 5
done
if ! idle; then echo "Проверьте ./k describe hpa auction" >&2; exit 1; fi
snapshot
echo "Запускаю 32 клиента на 105 секунд"
out/load -duration 105s >out/auto.json &
pid=$!
trap 'kill "$pid" 2>/dev/null || true' EXIT
max=0
while kill -0 "$pid" 2>/dev/null; do
  sleep 10
  snapshot
  current=$(./k get deployment auction -o jsonpath='{.status.readyReplicas}')
  if ((current>max)); then max=$current; fi
done
wait "$pid"
trap - EXIT
jq . out/auto.json
echo "Нагрузка снята. Ожидаю возврата к одной реплике"
for i in {1..16}; do
  snapshot
  if idle; then
    if ((max<2)); then echo "Рост числа реплик не зарегистрирован" >&2; exit 1; fi
    echo "Максимум готовых реплик: $max. После снятия нагрузки: 1"
    exit 0
  fi
  sleep 10
done
echo "За время наблюдения число реплик не вернулось к 1" >&2
exit 1
