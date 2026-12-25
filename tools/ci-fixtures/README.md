# CI-Fixtures — Komga integration-test backends

Brings up 3 Komga instances reproducibly with deterministic test content.

## Quick start (local)

    ./up.sh        # compose up + seed + verify; prints baseUrl + API key per instance
    ./down.sh      # stops (config volumes remain; -v to wipe)

## Topology

| Instanz | Port  | Libraries                     |
|---------|-------|-------------------------------|
| komga-a | 25701 | Manga (cbz) + Novels-A (epub) |
| komga-b | 25702 | Webtoon (cbz) + Novels-B (epub, disjunkt) |
| komga-c | 25703 | Mirror of A (same-server-count test) |

Reachable from the Android emulator via `http://10.0.2.2:<port>/api/v1/`.

## Content tiers

- **Tier 1** (`content/`, committed, CC0): self-generated via `gen-fixtures.py`.
  Carries the bulk of the tests, CI-portable without a NAS.
- **Tier 2** (runner-local, NEVER committed): real NAS subset via `freeze-from-nas.sh`,
  only for render smoke tests. See `PROVENANCE.md`.

## Determinism

`manifest.json` holds expected series/counts/types + SHAs. `verify.sh` asserts against it.
Tier-1 content is committed → every run is identical.

## CI

The GitLab pipeline (`.gitlab-ci.yml` in the repo root) brings these fixtures up automatically
in the `integration` stage (`up.sh`) and back down after the tests (`down.sh`). It needs a
shell-executor runner with the tag `android-kvm` (Docker + /dev/kvm + Android SDK + AVD `eink_test`).
See `docs/superpowers/plans/2026-06-10-integration-ci-pipeline.md`.
