#!/bin/bash
# Stops the instances. With -v the config volumes (scan cache) are removed too.
set -euo pipefail
cd "$(dirname "$0")"
if [[ "${1:-}" == "-v" ]]; then
  docker compose down -v
  rm -f .seeded-* .keys.env
  echo "[down] containers + volumes + markers removed" >&2
else
  docker compose down
  echo "[down] containers stopped (volumes remain)" >&2
fi
