#!/bin/bash
# Seeds a fresh Kavita instance: register admin (first user = admin), create a library,
# scan. Prints "KAVITA_URL=…" and "KAVITA_KEY=…" to STDOUT. Idempotent: an already
# registered admin is reused via login, an existing library is not created twice.
# API verified against jvmilazz0/kavita:latest (see local-test-kavita). Usage: seed-kavita.sh <base-url>
set -euo pipefail

readonly ADMIN_USER="ci-admin"
readonly ADMIN_PASS="Komga!Test123"
err() { echo "[seed-kavita] $*" >&2; }

wait_up() {
  local base="$1"
  for _i in $(seq 1 120); do
    if [[ "$(curl -fsS -m 3 -o /dev/null -w '%{http_code}' "${base}/api/health" 2>/dev/null)" == "200" ]]; then
      return 0
    fi
    sleep 2
  done
  err "Kavita at ${base} not reachable"; return 1
}

# Registers the admin (first user) or logs in if already present. Echo: JSON with token+apiKey.
auth() {
  local base="$1" resp
  resp="$(curl -fsS -m 15 -X POST "${base}/api/account/register" -H 'Content-Type: application/json' \
    -d "$(jq -n --arg u "${ADMIN_USER}" --arg p "${ADMIN_PASS}" \
      '{username:$u,password:$p,email:($u+"@ci.local")}')" 2>/dev/null || true)"
  if [[ -z "${resp}" || "$(echo "${resp}" | jq -r '.token // empty')" == "" ]]; then
    resp="$(curl -fsS -m 15 -X POST "${base}/api/account/login" -H 'Content-Type: application/json' \
      -d "$(jq -n --arg u "${ADMIN_USER}" --arg p "${ADMIN_PASS}" '{username:$u,password:$p}')")"
  fi
  echo "${resp}"
}

main() {
  local base="$1" auth_json token key libs
  wait_up "${base}"
  auth_json="$(auth "${base}")"
  token="$(echo "${auth_json}" | jq -r '.token')"
  key="$(echo "${auth_json}" | jq -r '.apiKey')"
  if [[ -z "${token}" || "${token}" == "null" ]]; then err "no token received"; return 1; fi

  libs="$(curl -fsS -m 15 "${base}/api/library/libraries" -H "Authorization: Bearer ${token}" 2>/dev/null || echo '[]')"
  if [[ "$(echo "${libs}" | jq 'length')" -eq 0 ]]; then
    curl -fsS -m 15 -X POST "${base}/api/library/create" \
      -H "Authorization: Bearer ${token}" -H 'Content-Type: application/json' \
      -d '{"name":"CI Manga","type":0,"folders":["/manga"],"fileGroupTypes":[1,2,3,4],"excludePatterns":[]}' >/dev/null
    err "Library 'CI Manga' created"
  else
    err "Library already exists"
  fi
  curl -fsS -m 15 -X POST "${base}/api/library/scan?libraryId=1&force=true" \
    -H "Authorization: Bearer ${token}" >/dev/null 2>&1 || true
  err "Scan triggered"

  echo "KAVITA_URL=${base}"
  echo "KAVITA_KEY=${key}"
}

main "$@"
