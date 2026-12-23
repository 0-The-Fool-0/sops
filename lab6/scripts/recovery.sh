#!/usr/bin/env bash
# Isolated fault injection on the Compose stand only. Run after ./demo.sh.
set -euo pipefail
cd "$(dirname "$0")/.."
url=http://127.0.0.1:15600/api
post() {
  curl -fsS -H 'Content-Type: application/json' -d "$2" "$url/$1"
}
id=$(post lots '{"title":"Проверка доставки","starting":100,"step":10,"seconds":180}' | jq -er '.id')
events(){
  curl -fsS "$url/events?lot=$id" | jq -c '[reverse[].kind]'
}
pending(){
  docker compose exec -T postgres psql -U auction -Atc "SELECT count(*) FROM outbox WHERE lot_id=$id"
}
for i in {1..40}; do
  if [[ $(events) == '["LotCreated"]' ]]; then break; fi
  sleep 0.25
done
[[ $(events) == '["LotCreated"]' ]]
echo "Лот № $id. До отключения Redis: $(events)"
trap 'docker compose start redis' EXIT
docker compose stop redis
post "lots/$id/bids" '{"bidder":"Ольга","amount":120}' | jq -e '{price,leader,bids}'
post "lots/$id/close" '{}' | jq -e '.closed == true' >/dev/null
echo "При отключённом Redis. В outbox: $(pending), журнал: $(events)"
[[ $(pending) == 2 && $(events) == '["LotCreated"]' ]]
docker compose start redis
trap - EXIT
for i in {1..60}; do
  if [[ $(events) == '["LotCreated","BidPlaced","LotClosed"]' ]]; then break; fi
  sleep 0.25
done
echo "После запуска Redis. В outbox: $(pending), журнал: $(events)"
[[ $(pending) == 0 && $(events) == '["LotCreated","BidPlaced","LotClosed"]' ]]
