# UI elements own the E-Ink/Smartphone logic

Screens never branch on UI type themselves; the UI element does.

## Rule

- Generic, reusable UI elements live in the **`:ui:catalog`** module (one package per
  primitive, e.g. `catalog.dialog`). Shape per primitive: a **public generic**
  composable (e.g. `AdaptiveDialog`: title, optional dismiss, optional confirm, fully
  custom content body) that reads `LocalUiType` and delegates to an **`internal`
  interface + per-platform implementations** (`Eink…`, `Smartphone…`) in separate files of
  the same module (Kotlin `internal` is module-scoped, which is why they share the module).
- **One generic element, many specialized wrappers.** Two dialogs never mean two strict
  dialog elements. Hyper-specific wrappers (e.g. `ImageReaderModeDialog`,
  `LibraryGridSizeDialog`) live **next to the UI that uses them** and only build the
  generic element with their content; they are not reusable.
- **BoyScout:** when a screen is created or edited and needs a UI primitive, promote it
  into `:ui:catalog` instead of copy-pasting.
- UI type source: `UiType`/`LocalUiType` in `:ui:catalog`, provided once at the app root
  from `SettingsRepository.displayMode`. Call sites must not do their own
  `displayMode == DisplayMode.EINK` branching.

See `docs/superpowers/plans/2026-12-27-reader-type-split.md` ("UI element rule") and ADR-0001.
