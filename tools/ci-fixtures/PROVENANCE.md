# CI-Fixtures — data provenance

## Tier 1 — committed test content

| Field | Value |
|------|------|
| **Name** | Sample-Manga / Sample-Webtoon / Alpha/Beta/Gamma-Novel |
| **URL** | Self-generated via `gen-fixtures.py` (no external source) |
| **License** | CC0-1.0 (public domain, own work) |
| **Cap / volume** | 4 libraries, 5 series, 6 books; a few KB per file |
| **Filter** | none — generated programmatically |
| **Capture date** | 2026-06-10 |
| **Risk note** | none — CC0, committable, freely distributable |

## Tier 2 — runner-local NAS subset (NEVER committed)

| Field | Value |
|------|------|
| **Name** | curated subset of `/mnt/nas/Manga` (see `freeze-from-nas.sh` selection) |
| **URL** | local NAS `192.168.178.22:/data` → `/mnt/nas/Manga` |
| **License** | **copyrighted** — runner-local only, **never distributed/committed** |
| **Cap / volume** | 1 manga + 1 webtoon + 2 novels (fixed in the freeze manifest) |
| **Filter** | manual curation, frozen (no re-sync) |
| **Capture date** | (set by `freeze-from-nas.sh` when freezing) |
| **Risk note** | ToS/copyright: raw data never leaves the runner; `.gitignore` protects `/tier2/`. |

## Deferred: real CC/PD works for tier 1

Planned (spec §3): extend tier 1 with real free comics — Pepper&Carrot (CC-BY 4.0),
Sintel comic, comics on Wikimedia Commons, PD works from before ~1929. When adding one, record
name, direct permalink, SPDX license and capture date here. ⚠️ Original 1939 Batman etc.
are still protected — do not include.

Last full revision: 2026-06-10 (gabriel)
