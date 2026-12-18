#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"
umask 077
if [[ -x /usr/lib/jvm/java-17-openjdk/bin/javac ]]; then
    export JAVA_HOME=/usr/lib/jvm/java-17-openjdk
    export PATH="$JAVA_HOME/bin:$PATH"
fi
cache="${XDG_CACHE_HOME:-$HOME/.cache}/sops-lab3"
mkdir -p "$cache" tender-service/data
run="$cache/stand"
mkdir -p "$run"
exec 9>"$run/lock"
flock -n 9 || { echo "Стенд уже запущен." >&2; exit 1; }
pids=()
cleanup() {
    for pid in "${pids[@]}"; do kill "$pid" 2>/dev/null || true; done
    wait || true
}
trap cleanup EXIT
trap 'exit 130' INT TERM
for port in {18080..18083}; do
    if (: > /dev/tcp/127.0.0.1/"$port") 2>/dev/null; then
        echo "Порт $port занят. Остановите предыдущий запуск." >&2
        exit 1
    fi
done
for project in tender-service tender-web; do
    mvn -q -o -f "$project/pom.xml" -DskipTests package ||
        mvn -q -f "$project/pom.xml" -DskipTests package
done
unzip -oqj tender-service/target/tender-service-1.0.0.jar 'BOOT-INF/lib/*.jar' -d "$run/lib"
compile() {
    local repo="$cache/$1"
    if [[ ! -d "$repo/.git" ]]; then git clone -q --no-checkout "https://github.com/$2.git" "$repo"; fi
    if ! git -C "$repo" cat-file -e "$3^{commit}"; then git -C "$repo" fetch origin "$3"; fi
    mkdir -p "$run/$1"
    git -C "$repo" archive "$3" src/main/java | tar -x -C "$run/$1"
    find "$run/$1/src" -name '*.java' -print0 | xargs -0 javac -encoding UTF-8 -parameters -cp "$run/lib/*" -d "$run/$1"
}
compile registry cin-tie/service-registry eeaab7bf0d8550a2e28254a0506524239c9e3a2b
compile payment tatttti/payment-service 2493bac5317835673797bc7d3a9a67b67ec6d612

start() {
    local name=$1 port=$2
    shift 2
    java -Xmx220m -Duser.timezone=UTC "$@" --server.address=127.0.0.1 --server.port="$port" >"$run/$name.log" 2>&1 &
    pids+=("$!")
}
ready() {
    for i in {1..100}; do
        if curl --noproxy '*' -fs --max-time 2 "$1" >/dev/null; then return; fi
        sleep 0.5
    done
    echo "Нет ответа от $1. Журналы в $run" >&2
    exit 1
}
registry=http://127.0.0.1:18082
payment=http://127.0.0.1:18083
api=http://127.0.0.1:18081
start registry 18082 -cp "$run/registry:$run/lib/*" by.lab.registry.RegistryApplication \
    --spring.datasource.url=jdbc:h2:mem:registry --registry.admin-key="$(openssl rand -hex 32)"
start payment 18083 -cp "$run/payment:$run/lib/*" by.lab.payment_service.PaymentServiceApplication \
    --spring.datasource.url=jdbc:h2:mem:payments --registry.url="$registry" --service.base-url="$payment"
export PAYMENT_CONFIRMATION_SECRET=$(openssl rand -hex 32)
start service 18081 -jar tender-service/target/tender-service-1.0.0.jar \
    --spring.datasource.url=jdbc:h2:file:./tender-service/data/local-demo --payment.zone=UTC
ready "$registry/api/health"
ready "$payment/api/payment/status"
ready "$api/api/tenders"
jq --arg url "$api" '.baseUrl=$url' registration.json | curl --noproxy '*' -fsS -H 'Content-Type: application/json' \
    --data-binary @- "$registry/api/services" >/dev/null
start web 18080 -jar tender-web/target/tender-web-1.0.0.jar \
    --tender.service.url="$api" --service.registry.url="$registry" --payment.service.url="$payment"
ready 'http://127.0.0.1:18080/?catalog=true'
echo 'Тендеры http://127.0.0.1:18080/?catalog=true   Остановка Ctrl+C'
wait -n
