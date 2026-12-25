#!/bin/bash
# Seeds a Komga instance: claim admin, create an API key, create libraries, wait for the scan.
# Prints the API key to STDOUT. Idempotent (re-seed safe): an already-claimed instance is
# skipped, existing libraries are not created twice, an existing "ci" API key is
# deleted before re-creating (Komga rejects duplicate key comments).
set -euo pipefail

readonly ADMIN_EMAIL="admin@ci.local"
readonly ADMIN_PASS="ci-testpass-123"

err() { echo "[seed] $*" >&2; }

wait_up() {
  local base="$1" _i
  for _i in $(seq 1 60); do
    if curl -fsS -m 3 "${base}/api/v1/claim" >/dev/null 2>&1; then return 0; fi
    sleep 2
  done
  err "Komga at ${base} not reachable"; return 1
}

claim_admin() {
  local base="$1"
  local claimed
  claimed="$(curl -fsS "${base}/api/v1/claim" | jq -r '.isClaimed')"
  if [[ "${claimed}" == "true" ]]; then err "already claimed: ${base}"; return 0; fi
  curl -fsS -X POST "${base}/api/v1/claim" \
    -H "X-Komga-Email: ${ADMIN_EMAIL}" \
    -H "X-Komga-Password: ${ADMIN_PASS}" >/dev/null
  err "Admin claimed: ${base}"
}

make_api_key() {
  local base="$1" id
  # Delete existing "ci" keys: Komga rejects a duplicate key comment with HTTP 400,
  # otherwise every re-seed of an already-seeded instance would break. This keeps make_api_key
  # idempotent and always returns a fresh, usable key (the value is only returned once at
  # creation — reusing an old key is not possible).
  while IFS= read -r id; do
    [[ -n "${id}" ]] || continue
    curl -fsS -X DELETE "${base}/api/v2/users/me/api-keys/${id}" \
      -u "${ADMIN_EMAIL}:${ADMIN_PASS}" >/dev/null
  done < <(curl -fsS "${base}/api/v2/users/me/api-keys" \
    -u "${ADMIN_EMAIL}:${ADMIN_PASS}" | jq -r '.[] | select(.comment == "ci") | .id')
  curl -fsS -X POST "${base}/api/v2/users/me/api-keys" \
    -u "${ADMIN_EMAIL}:${ADMIN_PASS}" \
    -H "Content-Type: application/json" \
    -d '{"comment":"ci"}' | jq -r '.key'
}

library_exists() {
  local base="$1" name="$2"
  curl -fsS "${base}/api/v1/libraries" -u "${ADMIN_EMAIL}:${ADMIN_PASS}" \
    | jq -e --arg n "${name}" 'any(.[]; .name == $n)' >/dev/null
}

create_library() {
  local base="$1" name="$2" root="$3"
  if library_exists "${base}" "${name}"; then err "Library '${name}' exists"; return 0; fi
  # LibraryCreationDto: all mandatory booleans must be set.
  curl -fsS -X POST "${base}/api/v1/libraries" \
    -u "${ADMIN_EMAIL}:${ADMIN_PASS}" \
    -H "Content-Type: application/json" \
    -d "$(jq -n --arg name "${name}" --arg root "${root}" '{
      name:$name, root:$root, scanInterval:"DISABLED", scanOnStartup:true, seriesCover:"FIRST",
      scanCbx:true, scanPdf:true, scanEpub:true, scanForceModifiedTime:false,
      importComicInfoBook:true, importComicInfoSeries:true, importComicInfoCollection:true,
      importComicInfoReadList:true, importComicInfoSeriesAppendVolume:true,
      importEpubBook:true, importEpubSeries:true, importMylarSeries:false,
      importLocalArtwork:true, importBarcodeIsbn:false, repairExtensions:false,
      convertToCbz:false, emptyTrashAfterScan:false, hashFiles:true, hashKoreader:false,
      hashPages:false, analyzeDimensions:true, scanDirectoryExclusions:[]
    }')" >/dev/null
  err "Library '${name}' created (${root})"
}

wait_series_count() {
  local base="$1" want="$2" _i got
  got=0
  for _i in $(seq 1 60); do
    got="$(curl -fsS "${base}/api/v1/series?size=0" -u "${ADMIN_EMAIL}:${ADMIN_PASS}" | jq -r '.totalElements')"
    if [[ "${got}" -ge "${want}" ]]; then return 0; fi
    sleep 2
  done
  err "Scan incomplete at ${base}: ${got}/${want} series"; return 1
}

# Usage: seed.sh <base-url> <want-series-total> <libName1> <libRoot1> [<libName2> <libRoot2> ...]
main() {
  local base="$1" want="$2"; shift 2
  wait_up "${base}"
  claim_admin "${base}"
  while [[ $# -ge 2 ]]; do
    create_library "${base}" "$1" "$2"; shift 2
  done
  wait_series_count "${base}" "${want}"
  make_api_key "${base}"   # API key to STDOUT
}

main "$@"
