#!/usr/bin/env bash
set -eu

client_id=${1:?Provide the public Google client ID}
[[ "$client_id" =~ ^[0-9]+-[a-z0-9]+\.apps\.googleusercontent\.com$ ]]
cd /opt/dcba
exec 9>deploy.lock
flock 9

export DCBA_RELEASE
DCBA_RELEASE=$(git -C repo rev-parse HEAD)
compose=(docker compose -p dcba --env-file /opt/dcba/.env -f repo/docker-compose.yml -f repo/docker-compose.ec2.yml)
if [[ -f postgres.enabled ]]; then
  export DCBA_REQUIRE_POSTGRES_IMPORT=1
  if [[ -s postgres.env ]]; then compose+=(--env-file /opt/dcba/postgres.env); fi
  compose+=(-f repo/docker-compose.postgres.yml)
fi
umask 077
updated=$(mktemp .env.google.XXXXXX)
trap 'rm -f "$updated"' EXIT
awk '!/^[[:space:]]*(export[[:space:]]+)?GOOGLE_CLIENT_ID[[:space:]]*=/' .env > "$updated"
printf 'GOOGLE_CLIENT_ID=%s\n' "$client_id" >> "$updated"
mv "$updated" .env

"${compose[@]}" up -d --no-deps --no-build dcba-app
"${compose[@]}" restart frontend
curl -fsS --retry 20 --retry-all-errors --retry-delay 2 https://dcba.duskink.com/api/auth/google |
  python3 -c 'import json,sys; data=json.load(sys.stdin); sys.exit(not (data.get("clientId")==sys.argv[1] and data.get("nonce")))' "$client_id"
