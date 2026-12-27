# Parent group directories are real Gradle modules

**Date:** 2026-12-27
**Status:** Accepted
**Supersedes:** ADR-0001 (only the "parents are doc-only containers" clause)
**Related:** ADR-0001, `docs/superpowers/plans/2026-12-27-reader-type-split.md` (issue #71, PR #74)

## Context

ADR-0001 made parent dirs (`sources/`, `render/`, `eink/`, `ui/`, `plugins/`) doc-only
containers with no build file; leaf modules were the only real Gradle projects. Review
feedback on PR #74: parents should be real Gradle modules as well, so the group shows up
explicitly in the project list and can carry group-level configuration later.

## Options Considered

### Option A: parents get their own build.gradle.kts + explicit include (chosen)
Each parent is included in `settings.gradle.kts` (`:sources`, `:render`, `:eink`, `:ui`,
`:plugins`) and has a `build.gradle.kts` with the `base` plugin + a `description`. Children
keep their existing paths (`:sources:api` etc.) — no reference changes needed.
**Verdict:** chosen — explicit, visible in `gradlew projects`, leaves room for group-level
convention (e.g. dependency-rule enforcement) without touching leaves.

### Option B: keep parents doc-only (ADR-0001 original)
**Verdict:** rejected in review — Gradle already creates implicit parent projects for
`:a:b` paths; making them explicit with a build file costs nothing and documents intent.

## Decision

We will give every parent group a `build.gradle.kts` (`plugins { base }` + description)
and an explicit `include(":<group>")` in `settings.gradle.kts`, alongside the child
includes. Leaf modules and all `project(...)` references are unchanged.

## Consequences

**Positive:** parents appear as first-class projects in `gradlew projects`; group-level
build logic has a home; matches the user's mental model of the repo.
**Negative / accepted risks:** five extra build scripts to maintain (kept minimal).
**Follow-ups created:** none beyond PR #74 update.
