#!/usr/bin/env bash
# Linux: временная БД по умолчанию, удалённая с --remote.
set -euo pipefail
cd "$(dirname "$0")/.."
if [[ -x "$HOME/.cache/sops-lab2/sdk/dotnet" ]]; then
    export DOTNET_ROOT="$HOME/.cache/sops-lab2/sdk"
    export PATH="$DOTNET_ROOT:$PATH"
    export NUGET_PACKAGES="$HOME/.cache/sops-lab2/packages"
fi
export DOTNET_NOLOGO=1
host=127.0.0.1
remote=false
while (( $# )); do
    case "$1" in
        --remote) remote=true ;;
        --lan)
            host=$(ip -4 -o addr show dev "${2:?Укажите сетевой интерфейс}" scope global | awk 'NR==1 {split($4,a,"/"); print a[1]}')
            [[ -n "$host" ]] || { echo "Нет IPv4 на $2" >&2; exit 1; }
            shift ;;
        *) echo "Использование: $0 [--remote] [--lan интерфейс]" >&2; exit 1 ;;
    esac
    shift
done
if ss -H -ltn 'sport = :5080 or sport = :5081 or sport = :5082 or sport = :8091 or sport = :8092' | grep -q .; then
    echo "Порты стенда заняты. Сначала остановите предыдущий запуск." >&2
    exit 1
fi
# Задача кеширования C# Dev Kit требует .NET 10, стенд использует SDK 8.
for project in grpc client wcf-host soap; do
    dotnet build "$project" -c Release -p:NuGetAudit=false -p:EnableProjectDataOnBuild=false
done
db="roster-db-$$"
wcf="roster-wcf-$$"
pids=()
cleanup() {
    for pid in "${pids[@]}"; do kill "$pid" 2>/dev/null || true; done
    docker stop -t 2 "$wcf" >/dev/null 2>&1 || true
    if [[ -n "$db" ]]; then docker stop -t 2 "$db" >/dev/null 2>&1 || true; fi
}
trap cleanup EXIT
trap 'exit 130' INT TERM
if $remote; then
    db=""
    export DATABASE_URL
    DATABASE_URL=$(cat "$HOME/.config/sops-lab2/database-url")
    [[ -n "$DATABASE_URL" ]] || exit 1
else
    export POSTGRES_PASSWORD
    POSTGRES_PASSWORD=$(openssl rand -hex 16)
    docker run --rm -d --name "$db" -p 127.0.0.1::5432 -e POSTGRES_PASSWORD -e POSTGRES_DB=critters postgres:16-alpine
    for attempt in {1..40}; do
        if docker exec "$db" pg_isready -h 127.0.0.1 -U postgres -d critters >/dev/null; then break; fi
        sleep 1
    done
    for sql in shared/schema.sql shared/demo.sql; do
        docker exec -i "$db" psql -v ON_ERROR_STOP=1 -U postgres -d critters < "$sql"
    done
    port=$(docker port "$db" 5432/tcp)
    export DATABASE_URL="Host=127.0.0.1;Port=${port##*:};Database=critters;Username=postgres;Password=$POSTGRES_PASSWORD;SSL Mode=Disable"
    unset POSTGRES_PASSWORD
fi
docker run --rm -d --name "$wcf" --network host -v "$PWD/wcf-host/bin/Release/net481:/app:ro" -w /app -e DATABASE_URL mono:6.12 mono RosterHost.exe
ROSTER_LOCAL_ONLY=1 PORT=5080 dotnet grpc/bin/Release/net8.0/RosterGrpc.dll &
pids+=("$!")
unset DATABASE_URL ROSTER_WCF_URL
export ROSTER_GRPC_URL=http://localhost:5080
cd client
urls() {
    printf 'http://127.0.0.1:%s' "$1"
    if [[ $host != 127.0.0.1 ]]; then printf ';http://%s:%s' "$host" "$1"; fi
}
ASPNETCORE_URLS="$(urls 5081)" dotnet bin/Release/net8.0/RosterClient.dll &
pids+=("$!")
ROSTER_WCF_URL=http://localhost:8091/RosterService.svc ASPNETCORE_URLS="$(urls 5082)" dotnet bin/Release/net8.0/RosterClient.dll &
pids+=("$!")
for url in "http://$host":{5081,5082}/api/positions; do
    curl -fsS --retry 12 --retry-all-errors --retry-delay 1 "$url" -o /dev/null
done
dotnet ../soap/bin/Release/net8.0/RosterSoap.dll
echo "На этом ПК    http://127.0.0.1:5081   http://127.0.0.1:5082"
if [[ $host != 127.0.0.1 ]]; then
    echo "На втором ПК  http://$host:5081   http://$host:5082"
else
    echo "Для второго ПК добавьте --lan ИМЯ_ИНТЕРФЕЙСА"
fi
echo "Остановка Ctrl+C"
wait -n
