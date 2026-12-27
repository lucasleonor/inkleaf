# UI Group

This group provides UI contracts and future generic UI element catalog. Today it holds the contract layer and will later host reusable UI primitives with E-Ink vs. Smartphone branching.

| Module | Responsibility | Gradle path |
|--------|----------------|-------------|
| [`api/`](api) | UI contracts: slots, shell, theme/icon packs, dialog contracts, and `ui-api` publication; `UiSlots` and `LocalResolvedSlots` design | `:ui:api` |
| [`catalog/`]() | (T1) Generic UI elements with form-factor branching (E-Ink / Smartphone); public generic API + internal platform-specific impls | `:ui:catalog` |

## Dependency rules

- `ui:api` depends only on `:domain` (contracts).
- `ui:catalog` (future) depends on `ui:api` + Compose + Kotlin.

## Adding a new contract module

- Create a new subdirectory in `ui/` with `build.gradle.kts`.
- Only extract contracts. Keep implementations in `app/` unless a future primitive becomes widely reusable.
- Ensure `@Composable` APIs accept `LocalResolvedSlots` and themes explicitly, do not hardcode E-Ink vs. smartphone differences at call-sites.

See also [parent module README](../README.md) and [ADR-0001](docs/parent-module-groups.md).
