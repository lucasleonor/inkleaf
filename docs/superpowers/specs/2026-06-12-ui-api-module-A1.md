# A1: `ui-api` module — freeze the UI-pack/slot contracts — Design Spec

**As of:** 2026-06-12 · **Status:** Design (not yet built) · **Sub-project A1** (part 1) of the
roadmap `docs/superpowers/specs/2026-06-12-complete-ui-modularity-roadmap.md`.

> **Self-contained:** A fresh session without conversation context can implement this. Before building, read:
> `.claude/rules/architecture-seams.md` (the seams, module boundaries, docs-match-code), `big-picture-and-goals.md`
> (ui-modularity → the three layers + ui-api as target), `komga-plugins` skill (capability/pack philosophy).
> **Model module:** `source-api` (seam-A contract) — A1 is its UI counterpart.

## 1. Goal & scope (user decision 2026-06-12)

Move the already-built in-tree UI contracts (region slots, shell pack, theme pack, icon pack) into an **own
Gradle module `:ui-api`** — **mirrored after `source-api`/`plugin-api`**: a thin contract module that the app
**and** future UI packs both know. That is the "own API module, additively extensible, not frozen until L1/L2"
from the roadmap, pulled forward as a pure **module extraction** (refactor, no behavior change).

**In scope (only this):**
- New `android-library` module `:ui-api` (Compose+Material3) in the DAG **`domain → ui-api → app`**.
- The **contract types** (capability surfaces, slot typealiases, pack interfaces, pure value/resolve types,
  CompositionLocal declarations) + the **decoupled built-ins** (theme packs, icon stack) move there.
- Rewrite consumer imports. Behavior **pixel-/behavior-identical**.

**NOT in scope (own follow-up sub-projects):**
- **A1b** — the *declarative* reader-chrome form (tap-zone→action descriptor instead of bespoke `tapModifier`,
  UI plugin form (b)). Stays its own sub-project, closer to L1/L2.
- **L1/L2** — `DeclarativeShell`, external APK pack loader (TOFU/ABI). The contract is **not yet
  frozen/versioned** here (no ABI gate) — only cleanly isolated as a module, additively. Freezing/the counterpart
  to `plugin-api` (ABI, re-export via `api()`) comes with the loader.

## 2. Mirror principle & the decoupling rule (central design decision)

`source-api` contains the **contract** (`MediaSource` & co.) **plus** the trivial decoupled fallback
`StubSource` — but **never** a concrete source (`KomgaSource`). `ui-api` does the same:

> **Decoupling rule:** A type belongs in `ui-api` if it references **no** `:app` types
> (no i18n `LocalStrings`/`Strings`, no app components like `EinkModal`/`StandardTopAppBar`/
> `EinkBottomBar`, no Coil `SourceCover`, no ViewModel, no `BuildConfig`). This applies to **contracts**
> (always decoupled) **and** to **decoupled built-ins** (theme packs, icon glyphs — they bundle with the contract
> like `StubSource`). **Coupled default renderers stay in `:app`** (they are the `KomgaSource`
> equivalent: the concrete Onyx look, which depends on app i18n/components).

Concretely:
- **Theme packs** (`MonoEinkPack`/`KaleidoPack`/`LcdPack`) + `packFor`/`UiPackRegistry` + `DesignTokens`/
  `EinkTokens`/`designTokensFor`/`DepthSurface`: pure color/dimension data, **no** app coupling → **ui-api**.
  (So `LocalUiPack`/`LocalDesignTokens` keep their real default values.)
- **Icon stack** (`IconKey`/`IconPack`/`DefaultIconPack`/`ActiveIconPack`/`AppIcons`/`LucideIcons`): zero
  app coupling, and must additionally be resolvable **before app start** (process-global, read in data-class
  fields) → the whole stack goes to **ui-api** (glyph default = `StubSource` analog).
- **Slot default renderers** (`DefaultHeader` + `DefaultSlots` + `DefaultDialog`/`DefaultSettings`/
  `DefaultSeriesTile`/`DefaultReaderOverlay`/`DefaultDetailScaffold`/`DefaultReaderScaffold`/
  `DefaultHomeHeader`) and **`DefaultShell`/`PhoneShell`/`ShellPackRegistry`**: couple to `LocalStrings`,
  app components, Coil → **stay in `:app`**.

**Consequence for `LocalResolvedSlots`:** its default needs `DefaultSlots` (app) → the default can **no
longer** be resolved in `ui-api`. Solution: `UiSlots.resolve` becomes **2-arg** (`resolve(pack, defaults)`,
pure), and `LocalResolvedSlots` gets an **error default** (`error("…")`, standard Compose pattern, since
the host always provides it). The app supplies `defaults` from `DefaultSlots`. That is the **only**
signature change. All other Locals (`LocalUiPack`, `LocalDesignTokens`, `LocalDisplayBehavior`,
`LocalEinkMode`) keep their real defaults (either located in ui-api or app-local in
`LoadingIndicator.kt`).

## 3. Module setup

### 3.1 `settings.gradle.kts`
Add `include(":ui-api")` (order irrelevant; after `:domain`).

### 3.2 `ui-api/build.gradle.kts` (new) — **first android-library Compose module in the repo**
```kotlin
plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "com.komgareader.ui"
    compileSdk = 34
    defaultConfig { minSdk = 28 }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    buildFeatures { compose = true }
}

dependencies {
    api(project(":domain"))                       // re-exports Series, DisplayBehavior, ShellLayoutMode
    implementation(platform(libs.compose.bom))
    api(libs.compose.ui)                          // @Composable, Modifier, Color, ImageVector, BoxScope …
    api(libs.compose.material3)                   // ColorScheme, Shapes, Typography (UiPack contract)
    implementation("androidx.compose.foundation:foundation")

    testImplementation(libs.junit.jupiter)
    testImplementation(kotlin("test"))
}
// JUnit5 for the pure contract tests (SlotFallback/ShellSelection/IconPack):
tasks.withType<Test> { useJUnitPlatform() }
```
> All `libs.*` aliases already exist (`gradle/libs.versions.toml`). `api(...)` for domain/compose-ui/
> material3, so `:app` sees the contract types transitively (like source-api's `api(project(":domain"))`).

### 3.3 `app/build.gradle.kts`
Add `implementation(project(":ui-api"))` (with the other `project(...)` deps). The direct
`compose.bom`/`compose.ui`/`material3` deps of app **stay** (app keeps rendering itself).

## 4. Package layout in `ui-api`

Own root namespace `com.komgareader.ui.*` (analogous to `source-api` living under `com.komgareader.domain.*`
and **not** under `…app…` — the contract module owns its root, not the app's):

| ui-api package | Contents |
|---|---|
| `com.komgareader.ui.slots` | all capability surfaces + slot typealiases + `UiSlotPack`/`ResolvedSlots`/`UiSlots`/`LocalResolvedSlots` + `ResolvedSlots.header` ext + `HomeHeaderState`/`HomeHeaderSearch`/`HomeHeaderFilter` |
| `com.komgareader.ui.shell` | `AppShellState`/`ShellDestination`/`ShellDestinationId` + `ShellPack` interface + `ShellFormFactor` + `formFactorFor`/`resolveFormFactor` |
| `com.komgareader.ui.theme` | `UiPack` interface + `MonoEinkPack`/`KaleidoPack`/`LcdPack` + `packFor`/`UiPackRegistry` + `LocalUiPack` + `DesignTokens`/`LocalDesignTokens`/`designTokensFor` + `EinkTokens` + `DepthSurface` |
| `com.komgareader.ui.icons` | `IconKey` + `IconPack` + `DefaultIconPack` + `ActiveIconPack` + `AppIcons` + `LucideIcons` |

## 5. Type-by-type inventory (current → target)

### 5.1 → `com.komgareader.ui.slots`
**From `app/ui/slots/UiSlots.kt`** (split the file):
- **Move (contract):** `HeaderSearch`, `HeaderState`, `HeaderSlot`, `HomeHeaderSlot`, `DialogSlot`,
  `SettingsSlot`, `TilesSlot`, `OverlaySlot`, `DetailSlot`, `ReaderChromeSlot`, `UiSlotPack`, `ResolvedSlots`,
  `UiSlots` (with the **new** 2-arg `resolve`), `LocalResolvedSlots` (**error default**), `ResolvedSlots.header` ext.
- **Leave in `:app`** (coupled, new file `app/ui/slots/DefaultSlots.kt`): `DefaultSlots`,
  `DefaultHeader` (uses `LocalStrings`/`AppIcons`/`EinkSearchBar`/`StandardTopAppBar`).

**Surfaces from scattered files** (only move the `*State` surface; default renderer + wrapper
stay in their app file):
| Surface | Current file (`:app`) | Stays there (renderer/wrapper) |
|---|---|---|
| `DialogState` | `ui/components/EinkModal.kt` | `EinkModal`, `DefaultDialog`, `EinkInfoDialog` |
| `TileState` | `ui/components/SeriesTile.kt` | `SeriesTile` wrapper, `DefaultSeriesTile` |
| `ReaderOverlayState` | `ui/reader/ReaderChrome.kt` | `DefaultReaderOverlay`, `ReaderStatusBar`, hints |
| `ReaderScaffoldState` | `ui/reader/ReaderScaffold.kt` | `ReaderScaffold` wrapper, `DefaultReaderScaffold` |
| `DetailScaffoldState` | `ui/detail/DetailScaffold.kt` | `DefaultDetailScaffold` |
| `SettingsState` | `ui/settings/SettingsScreen.kt` | `SettingsScreen` wrapper, `DefaultSettings` |
| `SettingsSection`, `SettingsSectionId` | `ui/settings/SettingsSections.kt` | `buildSettingsSections()` (uses `BuildConfig`/`SettingsViewModel`) |
| `HomeHeaderState`, `HomeHeaderSearch`, `HomeHeaderFilter` | `ui/home/HomeHeader.kt` | `DefaultHomeHeader` renderer |

> `TileState.series: com.komgareader.domain.model.Series` — domain is visible via `api(project(":domain"))`.
> `DialogState`/`ReaderOverlayState`/`ReaderScaffoldState`/`DetailScaffoldState` are pure
> Compose primitives (clean). `DetailScaffoldState.search: HeaderSearch?` — `HeaderSearch` lives in the same
> ui-api package. `SettingsSection` is clean (`ImageVector`+`@Composable`), only `buildSettingsSections()`
> is coupled → stays.

### 5.2 → `com.komgareader.ui.shell`
**From `app/ui/shell/`:**
- **Move:** `AppShellState.kt` (`AppShellState`, `ShellDestination`, `ShellDestinationId`) — references
  `HomeHeaderState` (now `com.komgareader.ui.slots`) + `ImageVector`. `ShellPack` interface + `ShellFormFactor`
  + `formFactorFor` + `resolveFormFactor` (from `ShellPack.kt`; `resolveFormFactor` uses `domain.ShellLayoutMode`).
- **Stays in `:app`** (coupled): `ShellPackRegistry` (references `DefaultShell`/`PhoneShell`), `DefaultShell.kt`,
  `PhoneShell.kt`.
> Split `ShellPack.kt`: interface + form-factor functions → ui-api; `ShellPackRegistry` → app
> (own file `app/ui/shell/ShellPackRegistry.kt`).

### 5.3 → `com.komgareader.ui.theme`
**Move (whole files, decoupled):** `UiPack.kt` (interface + the three packs + `packFor` +
`LocalUiPack`), `UiPackRegistry.kt`, `DesignTokens.kt` (incl. `internal AccentVivid*`/`AccentMuted` — stay
`internal`, now visible in the ui-api module), `EinkTokens.kt`, `DepthSurface.kt`.
**Stays in `:app`:** `Theme.kt` (`KomgaReaderTheme` host, `ThemeMode`) — the provider that sets the Locals
and feeds app `DefaultSlots`.

### 5.4 → `com.komgareader.ui.icons`
**Move (whole stack, decoupled):** `IconPack.kt` (`IconKey`, `IconPack`, `DefaultIconPack`,
`ActiveIconPack`), `AppIcons.kt`, `LucideIcons.kt`. **Nothing** stays app-side. `tools/icons` (generator)
**unchanged** — it will generate into `ui-api/src/main/kotlin/com/komgareader/ui/icons/LucideIcons.kt`
(adjust the generator output path if hardcoded — check, otherwise note in `tools/icons`).

## 6. The one signature change (`resolve` + `LocalResolvedSlots`)

**ui-api** `UiSlots.kt`:
```kotlin
object UiSlots {
    /** Pure: per region "pack slot or default". [defaults] is supplied by the host (app `DefaultSlots`),
     *  because the Onyx look couples to app i18n/components and therefore does not live in ui-api. */
    fun resolve(pack: UiSlotPack, defaults: ResolvedSlots): ResolvedSlots = ResolvedSlots(
        headerSlot = pack.header ?: defaults.headerSlot,
        homeHeader = pack.homeHeader ?: defaults.homeHeader,
        dialog = pack.dialog ?: defaults.dialog,
        settings = pack.settings ?: defaults.settings,
        tiles = pack.tiles ?: defaults.tiles,
        overlay = pack.overlay ?: defaults.overlay,
        detail = pack.detail ?: defaults.detail,
        readerChrome = pack.readerChrome ?: defaults.readerChrome,
    )
}

val LocalResolvedSlots = staticCompositionLocalOf<ResolvedSlots> {
    error("No ResolvedSlots provided — wrap in KomgaReaderTheme.")
}
```

**app** new file `app/ui/slots/DefaultSlots.kt`:
```kotlin
object DefaultSlots {
    val header: HeaderSlot = { state -> DefaultHeader(state) }
    // … homeHeader/dialog/settings/tiles/overlay/detail/readerChrome as before …
    /** The bundled slots as a resolved pack — default argument for [UiSlots.resolve]. */
    val resolved: ResolvedSlots = ResolvedSlots(header, homeHeader, dialog, settings, tiles, overlay, detail, readerChrome)
}
/** App convenience: resolve against the bundled default pack. */
fun resolveSlots(pack: UiSlotPack): ResolvedSlots = UiSlots.resolve(pack, DefaultSlots.resolved)
```
> `DefaultHeader` moves along to `DefaultSlots.kt` (or stays in an app `slots` file) — the point is
> out of the ui-api `UiSlots.kt` because of `LocalStrings`.

**`Theme.kt`** (app): `LocalResolvedSlots provides UiSlots.resolve(slotPack)` → `… provides resolveSlots(slotPack)`.

**Debug previews (7):** `UiSlots.resolve(UiSlotPack(dialog = …))` → `resolveSlots(UiSlotPack(dialog = …))`
(one line each; import `com.komgareader.app.ui.slots.resolveSlots`).

## 7. Import rewrite (blast radius, deterministic)

After the move, consumer imports change **only for moved types**. Old→new prefixes:
- `com.komgareader.app.ui.slots.{moved types}` → `com.komgareader.ui.slots.…`
  (⚠ **`DefaultSlots`/`DefaultHeader`/`resolveSlots` stay `com.komgareader.app.ui.slots`** — do not
  rewrite.)
- `com.komgareader.app.ui.icons.*` → `com.komgareader.ui.icons.*` (**everything**, ~36 files)
- `com.komgareader.app.ui.theme.{UiPack,MonoEinkPack,KaleidoPack,LcdPack,packFor,UiPackRegistry,LocalUiPack,DesignTokens,LocalDesignTokens,designTokensFor,EinkTokens,depthSurface}` → `com.komgareader.ui.theme.…`
  (⚠ **`KomgaReaderTheme`/`ThemeMode` stay `com.komgareader.app.ui.theme`**.)
- `com.komgareader.app.ui.shell.{AppShellState,ShellDestination,ShellDestinationId,ShellPack,ShellFormFactor,formFactorFor,resolveFormFactor}` → `com.komgareader.ui.shell.…`
  (⚠ **`DefaultShell`/`PhoneShell`/`ShellPackRegistry` stay `com.komgareader.app.ui.shell`**.)
- Scattered surfaces: `DialogState`/`TileState`/`ReaderOverlayState`/`ReaderScaffoldState`/`DetailScaffoldState`/
  `SettingsState`/`SettingsSection`/`SettingsSectionId`/`HomeHeaderState`/`HomeHeaderSearch`/`HomeHeaderFilter`
  move from their old `app.ui.{components,reader,detail,settings,home}` packages into `com.komgareader.ui.slots`
  → consumers import anew. The **renderers/wrappers** in the same old files will reference the surface
  via a ui-api import from now on.

**Procedure:** per moved type, rewrite exactly by FQN (no blanket package replace — the packages are
split). `./gradlew :app:compileDebugKotlin` iteratively until green; every "unresolved reference" shows a
forgotten import line.

## 8. Move tests

Pure JVM contract tests move to `ui-api/src/test/kotlin/…` (the module uses JUnit5):
- `SlotFallbackTest` (16 tests) → tests `UiSlots.resolve` — **adapt** to 2-arg (`resolve(pack, fakeDefaults)`
  with trivial fake slots instead of `DefaultSlots`; still tests "pack slot overrides, otherwise default reference").
- `ShellSelectionTest` (8 tests, `formFactorFor`/`resolveFormFactor`) → ui-api (`ShellPackRegistry` tests that
  reference `DefaultShell`/`PhoneShell` **stay in app** — the built-ins are app-side; split the test if needed:
  pure `resolveFormFactor` tests → ui-api, registry tests → app).
- `IconPackTest` (3 tests) → ui-api.
> Real umlauts in all test names. Tests must pass in the new module (`./gradlew :ui-api:test`).

## 9. Debug previews

The 7 swap-proof previews **stay in `:app`** (`app/src/debug/…`) — they reference both contract
(ui-api) and default renderers/components (app). Only adjust imports + the `resolveSlots` call (§6/§7).
`IconPackPreview` references `AppIcons`/`ActiveIconPack` (now ui-api) → adjust import.

## 10. Acceptance

- `:ui-api` exists (android-library, Compose, `api(project(":domain"))`), `domain → ui-api → app` cycle-free.
- All contract types + decoupled built-ins (theme packs, icon stack) live in `com.komgareader.ui.*`;
  all coupled default renderers (`DefaultSlots`/`DefaultHeader`/`DefaultShell`/`PhoneShell`/`ShellPackRegistry`/
  `buildSettingsSections`) + the `Theme.kt` host stay in `:app`.
- `UiSlots.resolve` is 2-arg; `LocalResolvedSlots` has an error default; app `resolveSlots`/`DefaultSlots.resolved`
  feed the host + the previews. **No** other behavior/signature change.
- `./gradlew :ui-api:test :app:assembleDebug` green. `:ui-api:test` contains the migrated pure tests.
- **E2E:** app starts on the emulator (`eink_test`, Boox dimensions); library/detail/reader/settings/plugins
  show **pixel-/behavior-identical** icons, theme, slots as before the extraction (pure refactor).
- **docs-match-code (same commit):** `architecture-seams.md` (shell/slot/theme seam: contract now in module
  `:ui-api`, no longer in-tree `app/ui/...`; add `ui-api` to the module table in `CLAUDE.md`),
  `big-picture-and-goals.md` (ui-modularity: "`ui-api` module" from target → actual; still target: ABI freezing with
  L1/L2), memory roadmap [[ui-modularity-roadmap]] (A1 part 1 built, A1b declarative remains open).

## 11. Not in A1 (YAGNI)

**No** ABI gate/versioning (comes with the L1/L2 loader, then the loader module re-exports `ui-api` via `api()`
like `plugin-api`→`source-api`). **No** `DeclarativeShell`, **no** external pack loader, **no** declarative
reader-chrome descriptor (A1b). **No** new slot region. **No** behavior change — moved types
stay byte-for-byte identical (only the package). `tools/icons` generator logic unchanged (only possibly the output path).

## References

Roadmap `…complete-ui-modularity-roadmap.md` · model `source-api` (seam A) · `architecture-seams.md` ·
`big-picture-and-goals.md` (ui-modularity, the three layers). Successors: **A1b** (declarative
reader chrome), **L1/L2** (external loader + ABI freezing).
