#!/usr/bin/env bash
set -euo pipefail

# Giới hạn số lần thử của wget trong từng lần gọi Maven Wrapper.
wget_config=$(mktemp)
trap 'rm -f "$wget_config"' EXIT
printf 'tries = 1\ntimeout = 30\n' > "$wget_config"
export WGETRC="$wget_config"

if output=$(bash mvnw --version 2>&1); then
  printf '%s\n' "$output"
  exit 0
else
  status=$?
  printf '%s\n' "$output" >&2
fi

case "$output" in
  *"wget: Failed to fetch "*|*"curl: Failed to fetch "*)
    echo '::warning::Maven download failed. Retrying once in 10 seconds.'
    sleep 10
    bash mvnw --version
    ;;
  *)
    exit "$status"
    ;;
esac
