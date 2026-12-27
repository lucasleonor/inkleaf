# Module: ui/api

**Gradle path:** `:ui:api`
**JVM Library**
**Namespace:** `com.inkleaf.ui`

UI contracts, slot system, themes, and icon packs.

## What it provides

- `UiSlots` – interface for slot-based UI composition (home header, detail scaffold, dialogs, settings).
- `LocalResolvedSlots` – CompositionLocal providing resolved slot content at runtime.
- Contracts for `AppShell`, `ShellPack`, `ShellDescriptor`, and theme/icon packs (`DesignTokens`, `EinkTokens`, `AuroraPack`).
- `DialogState` and UI event contracts.
- **Icons & Themes:** `IconPack`, `ThemePack`; rendering code lives in Compose libraries.

## Dependencies

- `:domain`
- Kotlin/JVM (no Android unless `:ui:catalog` later refines to platform-specific impls)

## Key classes/packages

- `com.inkleaf.ui.slots.*` – slot types and state holders
- `com.inkleaf.ui.theme.*` – theme and token contracts (slots use them, not the reverse)
- `com.inkleaf.ui.shell.*` – shell contracts
- `com.inkleaf.ui.icons.*` – icon pack contracts (`IconPack`, `AppIcon`, `appIcon()`)

## Why not generic elements?

Slottable, theme-driven UI composables are already cross-platform; they do not branch on E-Ink vs smartphone. Generic branching elements belong in future `:ui:catalog`.

## Build

```bash
./gradlew :ui:api:build
```

See also: parent [ui/README.md](../../ui/README.md).
