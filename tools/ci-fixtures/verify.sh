#!/bin/bash
# Asserts the seeded topology against manifest.json. Exit 0 = all asserts green.
# Checks per instance: reachable, expected libraries present, series total matches.
set -euo pipefail
cd "$(dirname "$0")"

readonly ADMIN_EMAIL="admin@ci.local"
readonly ADMIN_PASS="ci-testpass-123"
fail=0
err() { echo "[verify] $*" >&2; }
ok()  { echo "[verify] OK: $*"; }

url() { echo "http://localhost:$(jq -r ".instances.\"$1\".port" manifest.json)"; }

# Compute the expected series sum of an instance from the manifest.
want_series() {
  local inst="$1"
  jq -r "[.instances.\"${inst}\".libraries[] as \$l | .tier1[\$l].seriesCount] | add" manifest.json
}

assert_instance() {
  local inst="$1" base want got libname libkey
  base="$(url "${inst}")"
  want="$(want_series "${inst}")"
  if ! got="$(curl -fsS "${base}/api/v1/series?size=0" -u "${ADMIN_EMAIL}:${ADMIN_PASS}" 2>/dev/null | jq -r '.totalElements')"; then
    err "${inst}: not reachable (${base})"; fail=1; return 0
  fi
  if [[ "${got}" == "${want}" ]]; then ok "${inst}: ${got} series"; else err "${inst}: ${got} != ${want} series"; fail=1; fi
  # Every expected library must exist.
  for libkey in $(jq -r ".instances.\"${inst}\".libraries[]" manifest.json); do
    libname="$(jq -r ".tier1.\"${libkey}\".library" manifest.json)"
    if curl -fsS "${base}/api/v1/libraries" -u "${ADMIN_EMAIL}:${ADMIN_PASS}" \
         | jq -e --arg n "${libname}" 'any(.[]; .name == $n)' >/dev/null; then
      ok "${inst}: library '${libname}'"
    else
      err "${inst}: library '${libname}' missing"; fail=1
    fi
  done
}

for inst in $(jq -r '.instances | keys[]' manifest.json); do
  assert_instance "${inst}"
done

if [[ "${fail}" -ne 0 ]]; then err "FAILED"; exit 1; fi
ok "Topology complete — all asserts green"
