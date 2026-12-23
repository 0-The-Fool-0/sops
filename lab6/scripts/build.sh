#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
source scripts/env.sh
mkdir -p out
CGO_ENABLED=0 GOOS=linux go build -trimpath -ldflags="-s -w" -o out/ ./cmd/auction ./cmd/journal ./cmd/web
docker compose build --quiet
