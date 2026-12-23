#!/usr/bin/env bash
set -euo pipefail
base=$1
for endpoint in events lots; do
  curl -fsS --retry 45 --retry-all-errors --retry-delay 1 "$base/api/$endpoint" -o /dev/null
done
# Replenish an empty active list without deleting previous results.
if [[ $(curl -fsS "$base/api/lots" | jq '[.[]|select(.closed == false)]|length') == 0 ]]; then
  create(){
    curl -fsS -H 'Content-Type: application/json' -d "$1" "$base/api/lots" | jq -er '.id'
  }
  create '{"title":"Часы Восток","description":"Механические часы с ручным заводом. Стальной корпус и кожаный ремешок.","art":"watch","starting":190,"step":10,"seconds":172800}' >/dev/null
  create '{"title":"Лампа «Орбита»","description":"Настольная лампа из эмалированного металла с поворотным плафоном.","art":"lamp","starting":80,"step":5,"seconds":86400}' >/dev/null
  create '{"title":"Проигрыватель LP-60","description":"Виниловый проигрыватель с ременным приводом. В комплекте пластинка и запасная игла.","art":"record","starting":320,"step":20,"seconds":43200}' >/dev/null
  camera=$(create '{"title":"Камера Зенит-Е","description":"Плёночная зеркальная камера с объективом Гелиос-44-2. В комплекте кожаный чехол.","art":"camera","starting":150,"step":10,"seconds":21600}')
  for bid in '{"bidder":"Анна","amount":160}' '{"bidder":"Михаил","amount":180}' '{"bidder":"Вера","amount":190}'; do
    curl -fsS -H 'Content-Type: application/json' -d "$bid" "$base/api/lots/$camera/bids" -o /dev/null
  done
fi
printf '\nОткройте %s/\n' "$base"
