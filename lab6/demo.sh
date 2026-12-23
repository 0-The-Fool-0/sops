#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"
scripts/build.sh
docker compose up -d --no-build
scripts/seed.sh http://127.0.0.1:15600
