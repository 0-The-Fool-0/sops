#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"
if [[ ! -s .env ]]; then
  password=$(openssl rand -hex 24)
  (umask 077; printf 'LAB_PASSWORD=%s\n' "$password" > .env)
fi
if [[ -x "$HOME/.cache/sops-lab2/sdk/dotnet" ]]; then
  export DOTNET_ROOT="$HOME/.cache/sops-lab2/sdk"
  export PATH="$DOTNET_ROOT:$PATH"
  export NUGET_PACKAGES="$HOME/.cache/sops-lab2/packages"
fi
export DOTNET_NOLOGO=1
if [[ ${1:-} == --build || ! -f out/.ready ]]; then
  bash prepare.sh
  for project in Identity.API Catalog.API Basket.API Ordering.API OrderProcessor PaymentProcessor WebApp Admin; do
    path="eShop/src/$project"
    if [[ $project == Admin ]]; then path=Admin; fi
    dotnet publish "$path" -c Release -o "$PWD/out/$project" -v quiet \
      -p:LibraryRestore=false -p:EnableProjectDataOnBuild=false -p:NuGetAudit=false
  done
  touch out/.ready
  docker compose up -d postgres redis rabbit --wait
  docker compose up -d --force-recreate --no-deps identity catalog basket ordering orders payments shop admin
else
  docker compose up -d
fi
for endpoint in '15102/api/catalog/catalogbrands?api-version=1.0' '15101/.well-known/openid-configuration' '15100/' '15107/'; do
  for attempt in {1..60}; do
    if curl --noproxy '*' -fs --max-time 5 "http://localhost:$endpoint" >/dev/null; then break; fi
    if [[ $attempt == 60 ]]; then
      docker compose ps
      echo "Нет ответа от $endpoint. Проверьте docker compose logs." >&2
      exit 1
    fi
    sleep 1
  done
done
printf 'Администрирование  http://localhost:15107/\nМагазин            http://localhost:15100/\n'
