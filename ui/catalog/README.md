# Module: ui/catalog

**Gradle path:** `:ui:catalog`
**Android Library with Compose**
**Namespace:** `com.inkleaf.ui.catalog`

Generic UI elements that branch by UI form-factor (E-Ink vs. Smartphone).
Public API is one generic composable per primitive; internal implementations for each platform live in the same module and are `internal` (Kotlin `internal` is module-scoped, so the platform impls are invisible to consumers).

## What it provides

- **`UiType { EINK, SMARTPHONE }`** – app-wide UI form-factor.
- **`LocalUiType`** – CompositionLocal providing the current `UiType`; set once at the root composition via `ProvideUiType`. Defaults to `UiType.EINK`.
- **`AdaptiveDialog(spec: AdaptiveDialogSpec)`** – generic dialog primitive. The spec is a sealed class (`Info` / `Choice` / `ForcedChoice`, each a data class) carrying title, buttons (`DialogButtonSpec(label, onClick)`, both required) and the fully custom body; the kind also fixes the system-dismiss behavior at compile time. Reads `LocalUiType` and delegates rendering to the internal platform element. Feature-specific dialogs in `app` are wrappers over this, never parallel dialog types.
- Future: sheet/picker primitives, etc.

## Dependencies

- `:ui:api` – re-exports UI contracts (slots, themes, icons)
- `:domain` – `DisplayMode` used to derive `UiType`
- Compose stable API surface

## Package structure

One package per element, directly under the namespace: `com.inkleaf.ui.catalog.<element>/`.
Shared form-factor plumbing lives in `com.inkleaf.ui.catalog.uitype/`. Each element package holds
exactly one public `Adaptive<Name>` composable plus the `internal` contract and per-form-factor
implementations, one file each:

```
com.inkleaf.ui.catalog
├── uitype/    UiType, LocalUiType, ProvideUiType (shared plumbing, not an element)
└── dialog/    AdaptiveDialog (public) + DialogElement, EinkDialogElement,
               SmartphoneDialogElement (internal, separate files)
```

New elements follow the same layout: `catalog/<element>/Adaptive<Name>.kt` (public),
`<Name>Element.kt`, `Eink<Name>Element.kt`, `Smartphone<Name>Element.kt` (all internal).

## Key classes/packages

- `com.inkleaf.ui.catalog.uitype.UiType` – the enum, plus `fromDisplayMode()`.
- `com.inkleaf.ui.catalog.uitype.LocalUiType` / `ProvideUiType()` – holder + root provider.
- `com.inkleaf.ui.catalog.dialog.AdaptiveDialog` – public generic dialog; `DialogElement` + `EinkDialogElement` / `SmartphoneDialogElement` are `internal` to this module (package `com.inkleaf.ui.catalog.dialog`, one file each).

## Build

```bash
./gradlew :ui:catalog:build
```

See also: parent [ui/README.md](../../ui/README.md).
