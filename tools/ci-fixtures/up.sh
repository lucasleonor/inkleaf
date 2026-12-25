#!/bin/bash
# Brings up the 3 Komga instances and seeds them. Writes API keys + baseUrls to .keys.env.
# Volume cache: if .seeded-<manifest-hash> exists AND the config volumes exist, the seed is
# skipped (the scan result lives in the volume).
set -euo pipefail
cd "$(dirname "$0")"

err() { echo "[up] $*" >&2; }

HASH="$(sha256sum manifest.json | cut -c1-16)"
readonly HASH
readonly MARKER=".seeded-${HASH}"
readonly KEYS=".keys.env"

# Host URL (local/CI on the same host). The emulator uses 10.0.2.2:<port> — see README.
url() { echo "http://localhost:$(jq -r ".instances.\"$1\".port" manifest.json)"; }

# Waits until every instance serves its claim endpoint (Komga boot takes ~30–60s after each
# `compose up`). Must run BEFORE the cache/seed branch: on a cache hit seed.sh
# (which waits itself) is skipped, and verify.sh would otherwise run against containers
# that are not booted yet.
wait_ready() {
  local inst base i
  for inst in $(jq -r '.instances | keys[]' manifest.json); do
    base="$(url "${inst}")"
    for i in $(seq 1 60); do
      if curl -fsS -m 3 "${base}/api/v1/claim" >/dev/null 2>&1; then break; fi
      if [[ "${i}" -eq 60 ]]; then err "${inst} (${base}) not reachable"; return 1; fi
      sleep 2
    done
  done
  err "all instances ready"
}

docker compose up -d
err "containers started"
wait_ready

# Self-healing cache gate: do not check for volume existence (docker compose creates a
# missing named volume EMPTY at startup → would be falsely "present"), but check the
# actual content. If every instance's series counts match the manifest, the cache is really
# warm; otherwise (fresh/empty/wiped DB) up.sh falls through to the seed path.
# Admin creds mirrored from seed.sh (fixture constants).
content_ok() {
  local inst base want got
  for inst in $(jq -r '.instances | keys[]' manifest.json); do
    base="$(url "${inst}")"
    want="$(jq -r "[.instances.\"${inst}\".libraries[] as \$l | .tier1[\$l].seriesCount] | add" manifest.json)"
    got="$(curl -fsS -m 5 "${base}/api/v1/series?size=0" -u "admin@ci.local:ci-testpass-123" 2>/dev/null | jq -r '.totalElements' 2>/dev/null)" || return 1
    [[ "${got}" == "${want}" ]] || return 1
  done
}

if [[ -f "${MARKER}" && -f "${KEYS}" ]] && content_ok; then
  err "Cache hit (${MARKER}) — seed skipped"
else
  rm -f .seeded-* "${KEYS}"
  # komga-a: Manga (1 series/2 books) + Novels-A (2 series) = 3 series total
  KEY_A="$(./seed.sh "$(url komga-a)" 3 Manga /content/manga Novels-A /content/novels-a)"
  # komga-b: Webtoon (1) + Novels-B (1) = 2 series total
  KEY_B="$(./seed.sh "$(url komga-b)" 2 Webtoon /content/webtoon Novels-B /content/novels-b)"
  # komga-c: mirror of A = 3 series total
  KEY_C="$(./seed.sh "$(url komga-c)" 3 Manga /content/manga Novels-A /content/novels-a)"
  # kavita: second server type (source-plugin E2E). Seed emits KAVITA_URL/KAVITA_KEY lines.
  KAVITA_OUT="$(./seed-kavita.sh "http://localhost:25710")"
  {
    echo "KOMGA_A_URL=$(url komga-a)"; echo "KOMGA_A_KEY=${KEY_A}"
    echo "KOMGA_B_URL=$(url komga-b)"; echo "KOMGA_B_KEY=${KEY_B}"
    echo "KOMGA_C_URL=$(url komga-c)"; echo "KOMGA_C_KEY=${KEY_C}"
    echo "${KAVITA_OUT}"
  } > "${KEYS}"
  touch "${MARKER}"
  err "Seed complete → ${KEYS}"
fi

./verify.sh
err "Ready. Keys in ${KEYS}:"
cat "${KEYS}"
