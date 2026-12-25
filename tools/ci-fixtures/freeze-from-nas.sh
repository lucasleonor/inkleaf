#!/bin/bash
# Freezes a curated real NAS subset runner-locally (tier 2). NEVER commit.
# Adjust the selection below; paths relative to /mnt/nas/Manga. Idempotent (rsync).
set -euo pipefail
cd "$(dirname "$0")"

readonly NAS_ROOT="/mnt/nas/Manga"
readonly OUT="tier2"
err() { echo "[freeze] $*" >&2; }

# Curated selection: "<target-category>:<nas-relative-path>"
# Keep disjoint (manga != webtoon != novels). Examples — adapt to real NAS content.
readonly SELECTION=(
  "manga:Attack on Titan"
  "webtoon:Solo Leveling"
  "novels-a:Some Light Novel A"
  "novels-b:Some Light Novel B"
)

if [[ ! -d "${NAS_ROOT}" ]]; then err "NAS not mounted: ${NAS_ROOT} (mount /mnt/nas)"; exit 1; fi

for entry in "${SELECTION[@]}"; do
  cat="${entry%%:*}"; rel="${entry#*:}"
  src="${NAS_ROOT}/${rel}"
  dst="${OUT}/${cat}/$(basename "${rel}")"
  if [[ ! -e "${src}" ]]; then err "MISSING on NAS: ${src} — adjust the selection"; exit 1; fi
  mkdir -p "$(dirname "${dst}")"
  rsync -a --delete "${src}/" "${dst}/"
  err "frozen: ${cat} ← ${rel}"
done

date -u +"frozen-at=%Y-%m-%dT%H:%M:%SZ" > "${OUT}/FROZEN.txt"
err "Tier-2 subset frozen into ${OUT}/ (NEVER commit — see PROVENANCE.md)"
err "TODO operator: manually add tier-2 entries to manifest.json + PROVENANCE.md"
err "  (auto entry arrives with the first tier-2 render smoke test, plan 2+)"
