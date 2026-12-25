# S0: Shell leftovers — form-factor override + drawer accent (+ verify compact header) — Design-Spec

**State:** 2026-06-12 · **Status:** Design (not built yet) · **Sub-project S0** of the
Roadmap `docs/superpowers/specs/2026-06-12-complete-ui-modularity-roadmap.md`

> **Self-contained:** A fresh session without conversation context can implement this. Before building, read:
> `architecture-seams.md` (shell pack seam), `eink-design-language.md` + `animation-gating.md` (E-Ink),
> the shell pack spec `2026-06-12-modular-ui-shell-pack-design.md`. Template for the new setting is
> the existing **`displayMode`** setting (same layers domain→data→app→UI).

## 1. Goal & scope

Three shell pack leftovers. The two with clear value get built; the third is **empirically
verified** (not speculatively polished):

- **S0.1 — Form-factor user override (BUILD):** The shell form factor is today derived hard from
  `formFactorFor(screenWidthDp)` (<600dp=compact). The user should be able to override it:
  **Auto / Compact / Tablet**. Pattern 1:1 like `displayMode`.
- **S0.3 — PhoneShell drawer accent (BUILD):** The selected drawer row today uses Material3
  default colors instead of the host mono tokens. It should use `LocalDesignTokens.current.accent`/`onAccent`
  — as `EinkBottomBar` already does (consistency).
- **S0.2 — compact header (VERIFY, only fix if really broken):** No verified problem.
  First look at it on the emulator in forced Compact mode (via S0.1); only fix if the header
  visibly breaks/overflows. Otherwise document "verified ok, no fix" (YAGNI).

## 2. Starting point (current, verified)

- **`app/.../ui/shell/ShellPack.kt`:** `formFactorFor(widthDp) = if (widthDp < 600) COMPACT else EXPANDED`;
  `ShellPackRegistry.forFormFactor(ff) = COMPACT→PhoneShell / EXPANDED→DefaultShell`.
- **Selection in the host** (`app/.../ui/home/HomeScreen.kt`, ~lines 342-352):
  ```kotlin
  val configuration = LocalConfiguration.current
  val pack = ShellPackRegistry.forFormFactor(formFactorFor(configuration.screenWidthDp))
  pack.Render(AppShellState(destinations, selectedId, onSelect))
  ```
- **`app/.../ui/shell/PhoneShell.kt`:** Drawer via `ModalNavigationDrawer`; per destination a
  `NavigationDrawerItem(icon, label, selected = d.id == state.selectedId, onClick = …)` — **without**
  a `colors` argument → Material3 default selection color (not token-driven).
- **`EinkBottomBar.kt`** (DefaultShell nav, comparison): the active cell uses `LocalDesignTokens.current.accent`
  as `tint`/bar — **that is how the drawer should be too**.
- **Settings persistence pattern (`displayMode` as template):**
  - `domain/.../repository/SettingsRepository.kt`: `val displayMode: Flow<String>` + `suspend fun
    setDisplayMode(value: String)`.
  - `data/.../repository/RoomSettingsRepository.kt`: `override val displayMode = dao.observe(KEY_DISPLAY)
    .map { it ?: "EINK" }`; `override suspend fun setDisplayMode(v) = dao.put(SettingEntity(KEY_DISPLAY, v))`;
    key constant in the `private companion object`.
  - `app/.../ui/settings/SettingsViewModel.kt`: `val displayMode = settings.displayMode.stateIn(…, "EINK")`
    + `fun setDisplayMode(v) = viewModelScope.launch { settings.setDisplayMode(v) }`; wired into the state object.
  - `app/.../ui/settings/SettingsContent.kt` (`AppearanceSettingsContent`, ~lines 534-591): `PickerRow` +
    `PickerModal` over a domain enum (`DisplayMode.entries`), labels via `LocalStrings`.
  - i18n: type-safe `Strings` (de+en, compile-time parity).

## 3. Design — S0.1 (form-factor override)

### 3.1 Domain: preference enum + repository field
- New domain enum `domain/.../model/ShellLayoutMode.kt`: `enum class ShellLayoutMode { AUTO, COMPACT, EXPANDED }`
  (analogous to `DisplayMode`). `AUTO` = today's behavior (derive from width).
- `SettingsRepository`: `val shellLayoutMode: Flow<String>` + `suspend fun setShellLayoutMode(value: String)`.

### 3.2 Data: Room persistence
- `RoomSettingsRepository`: `KEY_SHELL_LAYOUT = "shell_layout_mode"` (companion); `override val shellLayoutMode
  = dao.observe(KEY_SHELL_LAYOUT).map { it ?: ShellLayoutMode.AUTO.name }`; `override suspend fun
  setShellLayoutMode(v) = dao.put(SettingEntity(KEY_SHELL_LAYOUT, v))`. **No schema change** (the key-value
  `SettingEntity` table exists, a new key needs no migration).

### 3.3 ViewModel
- `SettingsViewModel`: `val shellLayoutMode = settings.shellLayoutMode.stateIn(…, ShellLayoutMode.AUTO.name)`
  + `fun setShellLayoutMode(v: String) = viewModelScope.launch { settings.setShellLayoutMode(v) }`; wire into the
  state object (the one consumed by `buildSettingsSections`/`AppearanceSettingsContent`).

### 3.4 Host selection (HomeScreen) — override beats auto
Read the override in `HomeShellHost` (via the existing settings source/the VM that `HomeScreen`
uses — find via `grep` how `HomeScreen` gets settings; if needed `collectAsState` the `shellLayoutMode` flow there).
Selection:
```kotlin
val layoutMode = runCatching { ShellLayoutMode.valueOf(shellLayoutModeStr) }.getOrDefault(ShellLayoutMode.AUTO)
val formFactor = when (layoutMode) {
    ShellLayoutMode.AUTO -> formFactorFor(configuration.screenWidthDp)
    ShellLayoutMode.COMPACT -> ShellFormFactor.COMPACT
    ShellLayoutMode.EXPANDED -> ShellFormFactor.EXPANDED
}
val pack = ShellPackRegistry.forFormFactor(formFactor)
```
`ShellLayoutMode` (domain) → `ShellFormFactor` (app) is mapped **here** (app) — domain does not know
`ShellFormFactor`.

### 3.5 Settings UI
In `AppearanceSettingsContent` (near the `displayMode` picker) a `PickerRow` + `PickerModal` over
`ShellLayoutMode.entries`, labels via new i18n keys. **i18n (de+en, maintain both languages, real
umlauts):** one setting label (e.g. `settingsShellLayout` = "layout mode" / "Layout mode") + three
option labels (`shellLayoutAuto` = "Automatic"/"Automatic", `shellLayoutCompact` = "Compact
(phone)"/"Compact (phone)", `shellLayoutExpanded` = "Wide (tablet)"/"Wide (tablet)"). Add the new labels to the
section's search terms (`searchTerms`) if the section maintains any.

### 3.6 Tests (S0.1)
- **Pure** (`domain` or `app` unit, Compose-free): `formFactorFor` stays tested unchanged; new
  test of the override resolution — extract a small pure function `resolveFormFactor(mode: ShellLayoutMode, widthDp:
  Int): ShellFormFactor` (in `ShellPack.kt`, next to `formFactorFor`) and test: AUTO→width-
  dependent, COMPACT→COMPACT, EXPANDED→EXPANDED. (This keeps the host selection thin + unit-testable.) Real umlauts.

## 4. Design — S0.3 (PhoneShell drawer accent)

In `PhoneShell.Render`, on the `NavigationDrawerItem`, set `colors`:
```kotlin
val tokens = LocalDesignTokens.current
…
NavigationDrawerItem(
    …,
    colors = NavigationDrawerItemDefaults.colors(
        selectedContainerColor = tokens.accent,
        selectedIconColor = tokens.onAccent,
        selectedTextColor = tokens.onAccent,
    ),
)
```
Import `androidx.compose.material3.NavigationDrawerItemDefaults` + `com.komgareader.app.ui.theme.LocalDesignTokens`.
The active drawer row then follows the host mono tokens (E-Ink: black background/white text; Kaleido/LCD:
accent) — **consistent with `EinkBottomBar`**. No custom control needed (`NavigationDrawerItem` has the
`colors` hook). E-Ink gating (`snapTo`) stays untouched.

## 5. S0.2 — verify compact header (no speculative build)

**After** S0.1: via the new override on the `eink_test` emulator (1264×1680 = expanded) **force
Compact** → `PhoneShell` renders with the `homeHeader` slot (`DefaultHomeHeader`) in a narrow column.
Look at the screenshot:
- Does the search field break / do the actions overflow / is the status cluster squeezed? → **then** a
  minimal fix (e.g. fewer/more compact header elements in the compact path) — document as a small addition.
- Does it look ok? → **build nothing**, note in the commit/docs "compact header verified on emulator,
  no fix needed" (YAGNI — no optimization theater without a visible problem).

> Note: the emulator is physically 1264dp wide (always expanded), but the **override** forces
> `PhoneShell` regardless of width — that is exactly why S0.1 also serves as the test vehicle for S0.2/S0.3.

## 6. Acceptance

- **S0.1:** `ShellLayoutMode` enum (domain) + `shellLayoutMode` flow/setter (SettingsRepository +
  RoomSettingsRepository, key, no migration) + VM StateFlow/setter + `AppearanceSettingsContent` picker
  (i18n de+en) + host selection uses the override (`resolveFormFactor`, pure + tested). Default `AUTO` =
  behavior-identical to today.
- **S0.3:** PhoneShell drawer selection via `LocalDesignTokens` (accent/onAccent); E-Ink gating untouched.
- **S0.2:** verified on the emulator (forced compact); result documented (fix only on real breakage).
- Compile green, pure tests green. **E2E (emulator):** Settings → "Layout mode" to "Compact" → the app
  switches to the PhoneShell drawer; open the drawer → active row in mono accent (black/white); back to
  "Automatic" → bottom bar (DefaultShell) as before.
- `architecture-seams.md` (shell pack: form factor now user-overridable; drawer accent token-driven)
  + `big-picture-and-goals.md` (S0 leftovers: 1+3 done, 2 verified) + memory roadmap updated in the same
  commit.

## 7. Not in S0 (YAGNI)

No `DeclarativeShell` (L1), no external loader (L2), no `ui-api` (A1). No new shell variant (only an
override between the two existing built-ins). S0.2 only on a verified problem. Form factor (shell)
stays orthogonal to the device class (theme/`displayMode`) — the new override is its **own** axis,
not coupled to `displayMode`.

## References

Roadmap `…complete-ui-modularity-roadmap.md` · shell pack spec `2026-06-12-modular-ui-shell-pack-design.md` ·
`architecture-seams.md` (shell pack seam) · `eink-design-language.md`/`animation-gating.md`. Template:
the `displayMode` setting. Next shell stage: **L1** (`DeclarativeShell`) → **L2** (external pack loader).
