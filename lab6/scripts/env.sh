# Sourced from the lab6 directory.
if [[ ! -f .env ]]; then
  (umask 077; printf 'POSTGRES_PASSWORD=%s\nK3S_TOKEN=%s\n' "$(openssl rand -hex 24)" "$(openssl rand -hex 32)" > .env)
fi
set -a
source .env
set +a
