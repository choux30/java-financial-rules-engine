#!/bin/sh
set -eu
cd "$(dirname "$0")"
if [ -e .env ]; then
  echo 'Using the existing .env file.'
  exit 0
fi
umask 077
pw=$(openssl rand -hex 24)
key=$(openssl rand -hex 32)
printf 'DB_PASSWORD=%s\nWRITER_KEY=%s\n' "$pw" "$key" > .env
echo 'Local credentials generated in .env. Keep this file private.'
