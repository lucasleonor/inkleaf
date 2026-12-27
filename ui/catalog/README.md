# Module: ui/catalog

**Gradle path:** `:ui:catalog`
**Android Library with Compose**
**Namespace:** `com.inkleaf.ui.catalog`

Generic UI elements that branch by UI form-factor (E-Ink vs. Smartphone).
Public API is one generic composable per primitive; internal implementations for each platform live in the same module and are `internal` (Kotlin `internal` is module-scoped, so the platform impls are invisible to consumers).

## What it provides

- **`UiType { EINK, SMARTPHONE }`** – app-wide UI form-factor.
- **`LocalUiType`** – CompositionLocal providing the current `UiType`; set once at the root composition via `ProvideUiType`. Defaults to `UiType.EINK`.
- Future: dialog primitives (`AdaptiveDialog`, `DialogElement`, `EinkDialogElement`, `SmartphoneDialogElement`), sheet/picker primitives, etc.

## Dependencies

- `:ui:api` – re-exports UI contracts (slots, themes, icons)
- `:domain` – `DisplayMode` used to derive `UiType`
- Compose stable API surface

## Key classes/packages

- `com.inkleaf.ui.catalog.UiType` – the enum, plus `fromDisplayMode()`.
- `com.inkleaf.ui.catalog.LocalUiType` / `ProvideUiType()` – holder + root provider.

## Build

```bash
./gradlew :ui:catalog:build
```

See also: parent [ui/README.md](../../ui/README.md).
