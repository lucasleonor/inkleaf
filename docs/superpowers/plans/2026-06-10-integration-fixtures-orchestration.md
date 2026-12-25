# Integration test — Plan 1: Fixture & orchestration infrastructure

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Reproducibly bring up N Komga instances with deterministic, license-clean test content and seed them, so the test topology (Komga-A=manga+novels-A, B=webtoon+novels-B, C=mirror of A) is verifiable via script.

**Architecture:** docker-compose runs 3 Komga containers (own ports + config volumes). Tier-1 content (CC0, self-generated, committable) lives in the repo under `tools/ci-fixtures/content/`; a generator produces valid cbz/epub deterministically. `seed.sh` claims the admin per instance, creates an API key, creates libraries and polls until the scan reports the expected series counts. `verify.sh` asserts the topology against `manifest.json`. Volume cache (marker = manifest hash) skips re-seed when the fixture is unchanged.

**Tech Stack:** Docker + docker-compose, `gotson/komga:latest`, Bash (`set -euo pipefail`, ShellCheck-clean), Python 3 + Pillow (only for one-off generation of the committed fixtures), `curl` + `jq` for REST.

**Reference:** Spec `docs/superpowers/specs/2026-06-10-integration-test-suite-design.md` §3–§5. Global rules: `shell-scripting.md`, `data-provenance.md`.

---

## File Structure

```
tools/ci-fixtures/
├── README.md                  # what this is, how to start it, determinism guarantee
├── gen-fixtures.py            # generator: produces content/ deterministically (CC0)
├── content/                   # COMMITTED tier-1 fixtures (output of gen-fixtures.py)
│   ├── manga/Sample-Manga/    # standard-ratio cbz (multiple volumes)
│   ├── webtoon/sample webtoon/# tall-page cbz
│   ├── novels-a/              # epub set 1
│   └── novels-b/              # epub set 2 (disjoint from A)
├── manifest.json             # expected series/counts/types + SHAs (asserted against)
├── PROVENANCE.md             # mandatory: origin/license per source (data-provenance rule)
├── docker-compose.yml        # komga-a/b/c, ports 25701/02/03, config volumes, content RO mounts
├── seed.sh                   # claim → api-key → libraries → scan-poll, per instance
├── verify.sh                 # asserts topology against manifest.json
├── up.sh                     # compose up → wait-healthy → (cache?) seed → verify; prints keys
├── down.sh                   # compose down (-v optional)
└── freeze-from-nas.sh        # tier-2: freeze a curated NAS subset runner-locally + manifest
```

**Determinism decision:** the **output** (`content/`) is committed, not just the generator — so CI needs no Python and the content is bit-stable. `gen-fixtures.py` is reproducible (fixed colors, fixed ZIP timestamps), so a re-gen yields the same bytes.

---

## Task 1: Directory skeleton + README

**Files:**
- Create: `tools/ci-fixtures/README.md`
- Create: `tools/ci-fixtures/.gitignore`

- [ ] **Step 1: Create the README**

Create `tools/ci-fixtures/README.md`:

```markdown
# CI fixtures — Komga integration-test backends

Reproducibly brings up 3 Komga instances with deterministic test content.

## Quick start (local)

    ./up.sh        # compose up + seed + verify; prints baseUrl + API key per instance
    ./down.sh      # stops (config volumes kept; -v to wipe)

## Topology

| Instance | Port  | Libraries                     |
|---------|-------|-------------------------------|
| komga-a | 25701 | Manga (cbz) + Novels-A (epub) |
| komga-b | 25702 | Webtoon (cbz) + Novels-B (epub, disjoint) |
| komga-c | 25703 | Mirror of A (n-equal-server test) |

Reachable from the Android emulator via `http://10.0.2.2:<port>/api/v1/`.

## Content tiers

- **Tier 1** (`content/`, committed, CC0): self-generated via `gen-fixtures.py`.
  Carries the bulk of the tests, CI-portable without NAS.
- **Tier 2** (runner-local, NEVER committed): real NAS subset via `freeze-from-nas.sh`,
  only for render smoke. See `PROVENANCE.md`.

## Determinism

`manifest.json` holds expected series/counts/types + SHAs. `verify.sh` asserts against it.
Tier-1 content is committed → every run identical.
```

- [ ] **Step 2: Create .gitignore for tier-2/runtime**

Create `tools/ci-fixtures/.gitignore`:

```gitignore
# Tier-2 NAS subset is runner-local, NEVER commit (copyright)
/tier2/
# runtime markers
/.seeded-*
/.keys.env
```

- [ ] **Step 3: Commit**

```bash
git add tools/ci-fixtures/README.md tools/ci-fixtures/.gitignore
git commit -m "chore(ci-fixtures): directory skeleton + README"
```

---

## Task 2: Fixture generator (tier-1, CC0)

**Files:**
- Create: `tools/ci-fixtures/gen-fixtures.py`

- [ ] **Step 1: Write the generator**

Create `tools/ci-fixtures/gen-fixtures.py`:

```python
#!/usr/bin/env python3
"""Generates deterministic, license-free (CC0) test fixtures: cbz (comic) + epub (novel).

Self-drawn colour pages with the series/volume/page number printed on them — enough for
Komga to recognise them as series/books and for MuPDF/crengine to render them. Output is
bit-deterministic (fixed colors, fixed ZIP timestamps), so the committed content/
stays stable on re-gen.

Dependency: Pillow (`pip install pillow`). Only needed for generation — CI uses the
committed content/.
"""
from __future__ import annotations
import sys, zipfile, io, pathlib
from PIL import Image, ImageDraw

ROOT = pathlib.Path(__file__).parent / "content"
FIXED_DATE = (2026, 1, 1, 0, 0, 0)  # fixed ZIP timestamps → deterministic

def _page(w: int, h: int, rgb: tuple[int, int, int], label: str) -> bytes:
    img = Image.new("RGB", (w, h), rgb)
    d = ImageDraw.Draw(img)
    d.text((20, 20), label, fill=(0, 0, 0))
    d.rectangle((5, 5, w - 6, h - 6), outline=(0, 0, 0), width=3)
    buf = io.BytesIO()
    img.save(buf, format="PNG")
    return buf.getvalue()

def _write_zip(path: pathlib.Path, entries: list[tuple[str, bytes]], mimetype: str | None = None) -> None:
    path.parent.mkdir(parents=True, exist_ok=True)
    with zipfile.ZipFile(path, "w", zipfile.ZIP_DEFLATED) as z:
        if mimetype is not None:  # epub: mimetype first, uncompressed
            zi = zipfile.ZipInfo("mimetype", FIXED_DATE)
            zi.compress_type = zipfile.ZIP_STORED
            z.writestr(zi, mimetype)
        for name, data in entries:
            zi = zipfile.ZipInfo(name, FIXED_DATE)
            z.writestr(zi, data)

def make_cbz(series_dir: pathlib.Path, volume: int, pages: int, size: tuple[int, int], hue: int) -> None:
    entries = []
    for p in range(1, pages + 1):
        rgb = ((hue + p * 10) % 256, (hue * 2) % 256, (200 - p * 5) % 256)
        entries.append((f"{p:03d}.png", _page(size[0], size[1], rgb, f"V{volume} P{p}")))
    _write_zip(series_dir / f"vol-{volume:02d}.cbz", entries)

def make_epub(path: pathlib.Path, title: str, chapters: int) -> None:
    container = (
        '<?xml version="1.0"?><container version="1.0" '
        'xmlns="urn:oasis:names:tc:opendocument:xmlns:container">'
        '<rootfiles><rootfile full-path="OEBPS/content.opf" '
        'media-type="application/oebps-package+xml"/></rootfiles></container>'
    )
    manifest_items, spine_items, chapter_files = [], [], []
    for c in range(1, chapters + 1):
        cid = f"ch{c}"
        html = (
            f'<?xml version="1.0" encoding="utf-8"?><!DOCTYPE html>'
            f'<html xmlns="http://www.w3.org/1999/xhtml"><head><title>{title} — Chapter {c}</title></head>'
            f"<body><h1>Chapter {c}</h1>" + ("<p>Lorem ipsum dolor sit amet. </p>" * 20) + "</body></html>"
        )
        chapter_files.append((f"OEBPS/{cid}.xhtml", html))
        manifest_items.append(f'<item id="{cid}" href="{cid}.xhtml" media-type="application/xhtml+xml"/>')
        spine_items.append(f'<itemref idref="{cid}"/>')
    opf = (
        '<?xml version="1.0" encoding="utf-8"?>'
        '<package xmlns="http://www.idpf.org/2007/opf" version="3.0" unique-identifier="bookid">'
        f'<metadata xmlns:dc="http://purl.org/dc/elements/1.1/">'
        f'<dc:identifier id="bookid">urn:uuid:fixture-{title}</dc:identifier>'
        f"<dc:title>{title}</dc:title><dc:language>de</dc:language></metadata>"
        f'<manifest>{"".join(manifest_items)}</manifest>'
        f'<spine>{"".join(spine_items)}</spine></package>'
    )
    entries = [("META-INF/container.xml", container.encode()), ("OEBPS/content.opf", opf.encode())]
    entries += [(n, h.encode()) for n, h in chapter_files]
    _write_zip(path, entries, mimetype="application/epub+zip")

def main() -> int:
    # Manga: standard ratio, 2 volumes
    make_cbz(ROOT / "manga" / "Sample-Manga", 1, pages=6, size=(800, 1200), hue=40)
    make_cbz(ROOT / "manga" / "Sample-Manga", 2, pages=5, size=(800, 1200), hue=90)
    # Webtoon: tall pages, 1 series
    make_cbz(ROOT / "webtoon" / "sample webtoon", 1, pages=4, size=(800, 3200), hue=140)
    # Novels A (disjoint from B) — each novel in its own subfolder (Komga: 1 series per directory;
    # flat epubs in the library root would be grouped into a single series)
    make_epub(ROOT / "novels-a" / "Alpha-Novel" / "Alpha-Novel.epub", "Alpha-Novel", chapters=3)
    make_epub(ROOT / "novels-a" / "Beta-Novel" / "Beta-Novel.epub", "Beta-Novel", chapters=2)
    # Novels B (disjoint from A)
    make_epub(ROOT / "novels-b" / "Gamma-Novel" / "Gamma-Novel.epub", "Gamma-Novel", chapters=3)
    print("Fixtures generated to", ROOT)
    return 0

if __name__ == "__main__":
    sys.exit(main())
```

- [ ] **Step 2: Run the generator**

Run: `cd tools/ci-fixtures && python3 -m pip install --quiet pillow && python3 gen-fixtures.py`
Expected: `Fixtures generated to .../content`

- [ ] **Step 3: Verify output (valid archives + determinism)**

Run: `cd tools/ci-fixtures && find content -type f | sort && unzip -l content/manga/Sample-Manga/vol-01.cbz | tail -3 && unzip -l content/novels-a/Alpha-Novel.epub | grep mimetype`
Expected: cbz lists `001.png`..`006.png`; epub contains `mimetype`. A second `python3 gen-fixtures.py` run changes no bytes (`git status` clean).

- [ ] **Step 4: Commit (generator + output)**

```bash
git add tools/ci-fixtures/gen-fixtures.py tools/ci-fixtures/content
git commit -m "feat(ci-fixtures): deterministic CC0 fixture generator + committed content (tier 1)"
```

---

## Task 3: Manifest (expected topology)

**Files:**
- Create: `tools/ci-fixtures/manifest.json`

- [ ] **Step 1: Write the manifest**

Create `tools/ci-fixtures/manifest.json`:

```json
{
  "schemaVersion": 1,
  "tier1": {
    "manga":    { "library": "Manga",    "contentType": "MANGA",   "series": ["Sample-Manga"],   "seriesCount": 1, "bookCount": 2 },
    "webtoon":  { "library": "Webtoon",  "contentType": "WEBTOON", "series": ["sample webtoon"], "seriesCount": 1, "bookCount": 1 },
    "novels-a": { "library": "Novels-A", "contentType": "NOVEL",   "series": ["Alpha-Novel", "Beta-Novel"], "seriesCount": 2, "bookCount": 2 },
    "novels-b": { "library": "Novels-B", "contentType": "NOVEL",   "series": ["Gamma-Novel"], "seriesCount": 1, "bookCount": 1 }
  },
  "instances": {
    "komga-a": { "port": 25701, "libraries": ["manga", "novels-a"] },
    "komga-b": { "port": 25702, "libraries": ["webtoon", "novels-b"] },
    "komga-c": { "port": 25703, "libraries": ["manga", "novels-a"], "mirrorOf": "komga-a" }
  }
}
```

- [ ] **Step 2: Cross-check the manifest against the real content**

Run: `cd tools/ci-fixtures && jq -r '.tier1.manga.bookCount' manifest.json && ls content/manga/Sample-Manga/*.cbz | wc -l`
Expected: both `2` (manifest bookCount matches the generated files). Check the other libraries analogously.

- [ ] **Step 3: Commit**

```bash
git add tools/ci-fixtures/manifest.json
git commit -m "feat(ci-fixtures): manifest.json — expected series/counts/topology"
```

---

## Task 4: PROVENANCE.md (mandatory)

**Files:**
- Create: `tools/ci-fixtures/PROVENANCE.md`

- [ ] **Step 1: Write the provenance**

Create `tools/ci-fixtures/PROVENANCE.md`:

```markdown
# CI fixtures — data provenance

## Tier 1 — committed test content

| Field | Value |
|------|------|
| **Name** | Sample-Manga / sample webtoon / Alpha/Beta/Gamma-Novel |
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
| **Capture date** | (set by `freeze-from-nas.sh` at freeze time) |
| **Risk note** | ToS/copyright: raw data never leaves the runner; `.gitignore` protects `/tier2/`. |

## Deferred: real CC/PD works for tier 1

Planned (spec §3): extend tier 1 with real free comics — Pepper&Carrot (CC-BY 4.0),
Sintel comic, comics on Wikimedia Commons, PD works from before ~1929. On inclusion, add name,
direct permalink, SPDX license and capture date here each time. ⚠️ Original 1939 Batman etc.
are still protected — do not include.

Last full revision: 2026-06-10 (gabriel)
```

- [ ] **Step 2: Commit**

```bash
git add tools/ci-fixtures/PROVENANCE.md
git commit -m "docs(ci-fixtures): PROVENANCE — tier-1 CC0, tier-2 runner-local, CC/PD deferred"
```

---

## Task 5: docker-compose (3 instances)

**Files:**
- Create: `tools/ci-fixtures/docker-compose.yml`

- [ ] **Step 1: Write the compose file**

Create `tools/ci-fixtures/docker-compose.yml`:

```yaml
# 3 Komga instances for integration tests. Content mounted read-only (protects repo fixtures),
# config volumes per instance (hold the scan result → volume cache).
services:
  komga-a:
    image: gotson/komga:latest
    ports: ["25701:25600"]
    environment:
      - KOMGA_LIBRARIES_SCAN_STARTUP=false
    volumes:
      - komga-a-config:/config
      - ./content/manga:/content/manga:ro
      - ./content/novels-a:/content/novels-a:ro
  komga-b:
    image: gotson/komga:latest
    ports: ["25702:25600"]
    environment:
      - KOMGA_LIBRARIES_SCAN_STARTUP=false
    volumes:
      - komga-b-config:/config
      - ./content/webtoon:/content/webtoon:ro
      - ./content/novels-b:/content/novels-b:ro
  komga-c:
    image: gotson/komga:latest
    ports: ["25703:25600"]
    environment:
      - KOMGA_LIBRARIES_SCAN_STARTUP=false
    volumes:
      - komga-c-config:/config
      - ./content/manga:/content/manga:ro
      - ./content/novels-a:/content/novels-a:ro
volumes:
  komga-a-config:
  komga-b-config:
  komga-c-config:
```

- [ ] **Step 2: Validate compose syntax**

Run: `cd tools/ci-fixtures && docker compose config -q && echo VALID`
Expected: `VALID` (no error output)

- [ ] **Step 3: Commit**

```bash
git add tools/ci-fixtures/docker-compose.yml
git commit -m "feat(ci-fixtures): docker-compose — komga-a/b/c with RO content mounts"
```

---

## Task 6: seed.sh (claim → key → libraries → scan-poll)

**Files:**
- Create: `tools/ci-fixtures/seed.sh`

- [ ] **Step 1: Write seed.sh**

Create `tools/ci-fixtures/seed.sh` (executable). Expected Komga REST shapes (verified against
`gotson/komga:latest`): `POST /api/v1/claim` with headers `X-Komga-Email`/`X-Komga-Password`;
`POST /api/v2/users/me/api-keys` body `{"comment":...}` → response contains `.key` (one-time);
`POST /api/v1/libraries` with full `LibraryCreationDto`; `GET /api/v1/series?library_id=&size=0`
returns `.totalElements`.

```bash
#!/bin/bash
# Seeds one Komga instance: claim admin, create API key, create libraries, wait for scan.
# Prints the API key on STDOUT. Idempotent: an already-claimed instance is skipped,
# existing libraries are not created twice.
set -euo pipefail

readonly ADMIN_EMAIL="admin@ci.local"
readonly ADMIN_PASS="ci-testpass-123"

err() { echo "[seed] $*" >&2; }

wait_up() {
  local base="$1" i
  for i in $(seq 1 60); do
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
  local base="$1"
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
  local base="$1" want="$2" i got
  for i in $(seq 1 60); do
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
```

- [ ] **Step 2: Make executable + ShellCheck**

Run: `cd tools/ci-fixtures && chmod +x seed.sh && shellcheck seed.sh && echo CLEAN`
Expected: `CLEAN` (no warnings)

- [ ] **Step 3: Commit**

```bash
git add tools/ci-fixtures/seed.sh
git commit -m "feat(ci-fixtures): seed.sh — claim/api-key/libraries/scan-poll, idempotent"
```

---

## Task 7: up.sh / down.sh (orchestrator + volume cache)

**Files:**
- Create: `tools/ci-fixtures/up.sh`
- Create: `tools/ci-fixtures/down.sh`

- [ ] **Step 1: Write up.sh**

Create `tools/ci-fixtures/up.sh` (executable):

```bash
#!/bin/bash
# Brings up the 3 Komga instances and seeds them. Writes API keys + baseUrls to .keys.env.
# Volume cache: if .seeded-<manifest-hash> exists AND the config volumes exist, the seed is
# skipped (scan result lives in the volume).
set -euo pipefail
cd "$(dirname "$0")"

err() { echo "[up] $*" >&2; }

readonly HASH="$(sha256sum manifest.json | cut -c1-16)"
readonly MARKER=".seeded-${HASH}"
readonly KEYS=".keys.env"

# Host URL (local/CI on the same host). Emulator uses 10.0.2.2:<port> — see README.
url() { echo "http://localhost:$(jq -r ".instances.\"$1\".port" manifest.json)"; }

# Waits until each instance serves its claim endpoint (Komga boot ~30–60s per compose up).
# Must run BEFORE the cache/seed branch: on a cache hit, seed.sh (which itself waits) is
# skipped, and verify.sh would otherwise run against not-yet-booted containers.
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
err "Containers started"
wait_ready

if [[ -f "${MARKER}" && -f "${KEYS}" ]]; then
  err "Cache hit (${MARKER}) — seed skipped"
else
  rm -f .seeded-* "${KEYS}"
  # komga-a: Manga (2) + Novels-A (2) = 3 series total
  KEY_A="$(./seed.sh "$(url komga-a)" 3 Manga /content/manga Novels-A /content/novels-a)"
  # komga-b: Webtoon (1) + Novels-B (1) = 2 series total
  KEY_B="$(./seed.sh "$(url komga-b)" 2 Webtoon /content/webtoon Novels-B /content/novels-b)"
  # komga-c: mirror of A = 3 series total
  KEY_C="$(./seed.sh "$(url komga-c)" 3 Manga /content/manga Novels-A /content/novels-a)"
  {
    echo "KOMGA_A_URL=$(url komga-a)"; echo "KOMGA_A_KEY=${KEY_A}"
    echo "KOMGA_B_URL=$(url komga-b)"; echo "KOMGA_B_KEY=${KEY_B}"
    echo "KOMGA_C_URL=$(url komga-c)"; echo "KOMGA_C_KEY=${KEY_C}"
  } > "${KEYS}"
  touch "${MARKER}"
  err "Seed done → ${KEYS}"
fi

./verify.sh
err "Ready. Keys in ${KEYS}:"
cat "${KEYS}"
```

- [ ] **Step 2: Write down.sh**

Create `tools/ci-fixtures/down.sh` (executable):

```bash
#!/bin/bash
# Stops the instances. With -v the config volumes (scan cache) are removed too.
set -euo pipefail
cd "$(dirname "$0")"
if [[ "${1:-}" == "-v" ]]; then
  docker compose down -v
  rm -f .seeded-* .keys.env
  echo "[down] Containers + volumes + markers removed" >&2
else
  docker compose down
  echo "[down] Containers stopped (volumes kept)" >&2
fi
```

- [ ] **Step 3: Executable + ShellCheck**

Run: `cd tools/ci-fixtures && chmod +x up.sh down.sh && shellcheck up.sh down.sh && echo CLEAN`
Expected: `CLEAN`

- [ ] **Step 4: Commit**

```bash
git add tools/ci-fixtures/up.sh tools/ci-fixtures/down.sh
git commit -m "feat(ci-fixtures): up.sh/down.sh — orchestrator with volume cache (manifest hash)"
```

---

## Task 8: verify.sh (assert topology against manifest = the test)

**Files:**
- Create: `tools/ci-fixtures/verify.sh`

- [ ] **Step 1: Write verify.sh (assertion first — assert first)**

Create `tools/ci-fixtures/verify.sh` (executable):

```bash
#!/bin/bash
# Asserts the seeded topology against manifest.json. Exit 0 = all asserts green.
# Per instance: reachable, expected libraries present, series total matches.
set -euo pipefail
cd "$(dirname "$0")"

readonly ADMIN_EMAIL="admin@ci.local"
readonly ADMIN_PASS="ci-testpass-123"
fail=0
err() { echo "[verify] $*" >&2; }
ok()  { echo "[verify] OK: $*"; }

url() { echo "http://localhost:$(jq -r ".instances.\"$1\".port" manifest.json)"; }

# Expected series sum of an instance, computed from the manifest.
want_series() {
  local inst="$1"
  jq -r "[.instances.\"${inst}\".libraries[] as \$l | .tier1[\$l].seriesCount] | add" manifest.json
}

assert_instance() {
  local inst="$1" base want got libname
  base="$(url "${inst}")"
  want="$(want_series "${inst}")"
  got="$(curl -fsS "${base}/api/v1/series?size=0" -u "${ADMIN_EMAIL}:${ADMIN_PASS}" | jq -r '.totalElements')"
  if [[ "${got}" == "${want}" ]]; then ok "${inst}: ${got} series"; else err "${inst}: ${got} != ${want} series"; fail=1; fi
  # Every expected library must exist.
  for libkey in $(jq -r ".instances.\"${inst}\".libraries[]" manifest.json); do
    libname="$(jq -r ".tier1.\"${libkey}\".library" manifest.json)"
    if curl -fsS "${base}/api/v1/libraries" -u "${ADMIN_EMAIL}:${ADMIN_PASS}" \
         | jq -e --arg n "${libname}" 'any(.[]; .name == $n)' >/dev/null; then
      ok "${inst}: Library '${libname}'"
    else
      err "${inst}: Library '${libname}' missing"; fail=1
    fi
  done
}

for inst in $(jq -r '.instances | keys[]' manifest.json); do
  assert_instance "${inst}"
done

if [[ "${fail}" -ne 0 ]]; then err "FAILED"; exit 1; fi
ok "Topology complete — all asserts green"
```

- [ ] **Step 2: Executable + ShellCheck**

Run: `cd tools/ci-fixtures && chmod +x verify.sh && shellcheck verify.sh && echo CLEAN`
Expected: `CLEAN`

- [ ] **Step 3: Verify against NOT-running instances → must fail (Red)**

Run: `cd tools/ci-fixtures && ./down.sh -v >/dev/null 2>&1; ./verify.sh; echo "exit=$?"`
Expected: `[verify] ... not reachable` errors, `exit=1` (assertion correctly fails when nothing runs).

- [ ] **Step 4: Full end-to-end run (Green)**

Run: `cd tools/ci-fixtures && ./up.sh`
Expected: containers up, seed runs, at the end `[verify] OK: Topology complete — all asserts green` and the 3 `KOMGA_*_URL`/`KOMGA_*_KEY` lines. (First run pulls the Komga image — can take a while.)

- [ ] **Step 5: Verify cache hit**

Run: `cd tools/ci-fixtures && ./down.sh && ./up.sh 2>&1 | grep -E 'Cache hit|Topology complete'`
Expected: `Cache hit` (re-seed skipped) **and** `Topology complete` (volume kept the scan result).

- [ ] **Step 6: Commit**

```bash
git add tools/ci-fixtures/verify.sh
git commit -m "feat(ci-fixtures): verify.sh — topology asserts against manifest.json"
```

---

## Task 9: freeze-from-nas.sh (tier-2, runner-local)

**Files:**
- Create: `tools/ci-fixtures/freeze-from-nas.sh`

- [ ] **Step 1: Write the script**

Create `tools/ci-fixtures/freeze-from-nas.sh` (executable). Copies a curated subset
deterministically to `tier2/` (excluded by `.gitignore`) and writes the capture date
to `tier2/FROZEN.txt`. The concrete series selection is maintained as an array at the top.

```bash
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
  if [[ ! -e "${src}" ]]; then err "MISSING on NAS: ${src} — adjust selection"; exit 1; fi
  mkdir -p "$(dirname "${dst}")"
  rsync -a --delete "${src}/" "${dst}/"
  err "frozen: ${cat} ← ${rel}"
done

date -u +"frozen-at=%Y-%m-%dT%H:%M:%SZ" > "${OUT}/FROZEN.txt"
err "Tier-2 subset frozen to ${OUT}/ (NEVER commit — see PROVENANCE.md)"
```

- [ ] **Step 2: Executable + ShellCheck**

Run: `cd tools/ci-fixtures && chmod +x freeze-from-nas.sh && shellcheck freeze-from-nas.sh && echo CLEAN`
Expected: `CLEAN`

- [ ] **Step 3: Verify .gitignore protection**

Run: `cd tools/ci-fixtures && mkdir -p tier2 && touch tier2/probe && git check-ignore tier2/probe && rm -rf tier2`
Expected: `tier2/probe` is printed (= ignored; tier-2 can never be committed accidentally).

- [ ] **Step 4: Commit**

```bash
git add tools/ci-fixtures/freeze-from-nas.sh
git commit -m "feat(ci-fixtures): freeze-from-nas.sh — curated tier-2 subset (runner-local)"
```

---

## Self-review result (by the plan author)

- **Spec coverage:** §3 tier-1 (Task 2/4), tier-2 (Task 9), manifest+provenance (Task 3/4); §4 topology A/B/C (Task 5, manifest); §5 compose+seed+volume cache (Task 5/6/7), scan poll (Task 6). CC/PD web search deliberately deferred (documented in PROVENANCE).
- **No phantoms:** Komga REST shapes (`claim` headers, `LibraryCreationDto` mandatory fields, `ApiKeyDto.key`, `series?size=0.totalElements`) verified against the running `gotson/komga:latest`.
- **Determinism:** committed content + fixed ZIP timestamps; verify.sh asserts against the manifest; cache key = manifest hash.

## Review findings (deliberately deferred, with rationale)

Branch review (spec + code-quality reviewer) + lifecycle test uncovered these. Fixed: novels
in subfolders, `up.sh` waits for boot, self-healing cache gate (`content_ok` instead of
volume existence), idempotent `make_api_key` (deletes old `ci` key before creating a new one).
Two spec findings remain **deliberately open**:

- **Manifest SHAs (spec §3 "SHA of the source files"):** redundant for tier-1 — the content
  is git-committed, i.e. bit-pinned; verify asserts series names+counts. A SHA manifest only
  becomes meaningful for **tier-2** (runner-local, not git-tracked) → add it at freeze time there.
- **`freeze-from-nas.sh` writes manifest/PROVENANCE entries (spec §5):** tier-2 is not used by
  **any** test today (only from Plan 2+) and the operator curates the `SELECTION` manually
  anyway. Auto-entry needs a scan roundtrip → implemented together with the first tier-2 test
  (render smoke), not in advance. Until then the operator adds manifest/PROVENANCE entries
  manually (noted in the script footer).

False positives of the code reviewer (verified): `.keys.env` is **not** tracked (gitignore
applies); shellcheck 0.10.0 reports **ALL CLEAN** (the alleged SC2044/SC2043 do not fire).

## Next plans (following Plan 1)

- **Plan 2** harness (`CiKomga` reads `.keys.env`/env, `CiFixtures` reads `manifest.json`) + seam tests A/B/C/D/E/F/G.
- **Plan 3** Compose UI test deps + UI tests A/C/D.
- **Plan 4** `.gitlab-ci.yml` + runner `devices=["/dev/kvm"]` + emulator job.
- **Plan 5** plugin/modular-UI tests (block H, `[pending]`).
