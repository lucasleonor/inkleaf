# Module structure standards

## Rule

- Sibling modules live under a **parent group directory** (`sources/`, `render/`, `eink/`,
  `ui/`, `plugins/`). Parents are **real Gradle modules**: explicit `include(":<group>")` in
  `settings.gradle.kts` plus a `build.gradle.kts` with the `base` plugin and a
  `description` (ADR-0002). Leaves keep Gradle paths `:group:name` (e.g. `:sources:api`).
- Every **leaf** module has a `README.md` (responsibilities, package structure, key
  classes) and a `.claude/` rules dir with rules specific to that module and its children.
- Every **parent** has a `README.md` + `docs/` explaining the group's responsibility and a
  high-level view of each direct submodule.
- Dependency rules (enforced by review): `sources:*` depend only on `:domain` +
  `:sources:api`; `render:*` and `eink:*` only on `:domain`; `ui:catalog` on `:ui:api` +
  `:domain`; contracts live in `:domain` (never extract them into `render/api`/`eink/api` —
  `domain` itself references them, which would create a cycle; plugins get them via the
  `plugin-sdk` shadow jar).
- Gradle-wide standards (convention plugins in `build-logic/`, full version catalog,
  test-fixtures on code modules) are tracked in issue #75; version bumps in #76.

See ADR-0001, ADR-0002, and `docs/superpowers/plans/2026-12-27-reader-type-split.md`.
