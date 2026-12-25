# Region slot R1: `dialog` (EinkModal) — design spec

**Date:** 2026-06-12 · **Status:** Design (not yet built) · **Sub-project R1** of the
roadmap `docs/superpowers/specs/2026-06-12-complete-ui-modularity-roadmap.md`

> **Self-contained:** this spec is written so that a **fresh session without this
> conversation context** can implement it. Before building, read: the `komga-plugins` skill (capability
> recipe, pillar 3) and `architecture-seams.md` (UI slot seam). Models in code: the already built
> **header** + **homeHeader** regions in `app/src/main/kotlin/com/komgareader/app/ui/slots/UiSlots.kt`
> — R1 is exactly the same pattern for a third region.

## 1. Goal

Make the **dialog look** replaceable: the single Onyx dialog frame (`EinkModal`) is placed behind a
named, addressable **`dialog` region**. A UI pack can render the dialog differently without the
~9 call sites changing. First of the four remaining region slots (overlay/tiles/settings/
**dialog**), deliberately the **most isolated, lowest-risk** one first.

## 2. Starting point (as-is)

- **`app/src/main/kotlin/com/komgareader/app/ui/components/EinkModal.kt`** — the single dialog component
  (what `eink-design-language.md` conceptually calls "BaseDialog"). Signature **today**:
  ```kotlin
  @Composable
  fun EinkModal(
      title: String,
      onDismiss: () -> Unit,
      confirmLabel: String,
      onConfirm: () -> Unit,
      dismissLabel: String,
      modifier: Modifier = Modifier,
      confirmEnabled: Boolean = true,
      headerAction: (@Composable () -> Unit)? = null,
      content: @Composable ColumnScope.() -> Unit,
  )
  ```
  Body: `Dialog { Surface(border=strongBorder, shape=large) { Column(padding=20) { title · body
  (scrollable) · actions (cancel left / confirm right) } } }`. No animation (host-enforced).
  ~9 call sites in `app/ui/**` call `EinkModal(...)` directly.
- **`app/.../ui/slots/UiSlots.kt`** — the slot seam. Today carries `header` + `homeHeader`:
  `UiSlotPack(header, homeHeader)`, `ResolvedSlots(header, homeHeader)`, `DefaultSlots` with both
  default impls, the **pure** resolver `UiSlots.resolve(pack)` (missing region → `DefaultSlots`, never
  `null`), `LocalResolvedSlots` (provided by the host `KomgaReaderTheme`).
- **`app/src/test/.../ui/slots/SlotFallbackTest.kt`** — pure tests of the resolver (fallback + override)
  via referential identity (`assertSame`).

## 3. Design

### 3.1 Capability surface `DialogState`

A **named set** of the dialog capabilities — mirrors the real `EinkModal` parameters, **no**
loss of function. Lives in `EinkModal.kt` (just as `HomeHeaderState` lives in `HomeHeader.kt`).

```kotlin
/** Capability surface of the dialog: named pieces that a [DialogSlot] pack arranges. Mirrors the
 *  EinkModal parameters 1:1 (no loss of function). E-Ink invariants host-enforced, not part of this. */
data class DialogState(
    val title: String,
    val onDismiss: () -> Unit,
    val confirmLabel: String,
    val onConfirm: () -> Unit,
    val dismissLabel: String,
    val confirmEnabled: Boolean = true,
    val headerAction: (@Composable () -> Unit)? = null,
    val content: @Composable ColumnScope.() -> Unit,
)
```

> **Scoped-lambda gotcha (from the recipe):** `content` is `@Composable ColumnScope.() -> Unit`. The
> default layout must call it with an **explicit receiver** — `state.content(this)` from inside a `Column`,
> **not** just `state.content()`.

### 3.2 Host delegation — the ~9 call sites stay unchanged

`EinkModal(...)` becomes a **thin host wrapper**: it builds `DialogState` from its parameters and calls
`LocalResolvedSlots.current.dialog(state)`. Today's render body moves **verbatim** into the default
slot composable. Thus **no** call site changes (DRY, like `DefaultHomeHeader` to `HomeHeaderState`).

```kotlin
@Composable
fun EinkModal(
    title: String, onDismiss: () -> Unit, confirmLabel: String, onConfirm: () -> Unit,
    dismissLabel: String, modifier: Modifier = Modifier, confirmEnabled: Boolean = true,
    headerAction: (@Composable () -> Unit)? = null, content: @Composable ColumnScope.() -> Unit,
) {
    // Note: the `modifier` argument was a local layout parameter of the default modal. It is NOT
    // part of the capability surface (an alternative pack decides its own layout). The default slot
    // composable keeps it as an optional parameter with today's behavior; the host passes it through
    // OR (simpler) the default reads Local... — see implementation note in the plan.
    val state = DialogState(title, onDismiss, confirmLabel, onConfirm, dismissLabel, confirmEnabled, headerAction, content)
    LocalResolvedSlots.current.dialog(state)
}
```

> **`modifier` decision:** the previous `modifier` parameter is a layout detail of the default modal,
> not a capability. Pragmatics (the plan decides concretely): either keep it in `DefaultDialog` as an
> optional parameter and have the host pass it only to the default, **or** — if no call site passes a
> non-trivial `modifier` — move it into the default without replacement. Check via `grep` which
> call sites pass `modifier =` to an `EinkModal`; the surface is unaffected by this.

### 3.3 Slot contract in `UiSlots.kt`

```kotlin
/** Contract of the dialog region. A pack renders the dialog from the [DialogState] surface. */
typealias DialogSlot = @Composable (state: DialogState) -> Unit
```

Extend additively (existing fields untouched):
- `UiSlotPack(header, homeHeader, dialog: DialogSlot? = null)`
- `ResolvedSlots(header, homeHeader, dialog: DialogSlot)`
- `UiSlots.resolve`: `dialog = pack.dialog ?: DefaultSlots.dialog`
- `DefaultSlots.dialog: DialogSlot = { state -> DefaultDialog(state) }` — where `DefaultDialog` is the
  **verbatim** Onyx renderer extracted from today's `EinkModal` body (in `EinkModal.kt`).
- `LocalResolvedSlots` default (`UiSlots.resolve(UiSlotPack())`) covers the new region automatically.

### 3.4 E-Ink invariants (host-enforced)

No animation (the `Dialog` appears instantly — keep today's behavior). Accent/motion via
`LocalDisplayBehavior`/`LocalDesignTokens`/`LocalEinkMode`, **never** in the pack. The slot supplies only
content/structure. "Exactly one modal at a time" remains a host/call-site property, not a pack concern.

### 3.5 Swap proof (debug preview, no user setting)

`app/src/debug/kotlin/com/komgareader/app/ui/components/DialogSlotPreview.kt`: an `AlternativeDialog`
(`DialogSlot`) with a **different arrangement** (e.g. title centered, actions stacked vertically) + a
`@Preview` that shows `LocalResolvedSlots provides UiSlots.resolve(UiSlotPack(dialog = AlternativeDialog))`
via an `EinkModal` call. Proves: same surface, different dialog, call site unchanged.
Analogous to `HomeHeaderSlotPreview.kt`/`HeaderSlotPreview.kt`.

## 4. Tests

- **Pure (`SlotFallbackTest.kt` extended):** two tests analogous to header/homeHeader — a missing
  `dialog` slot falls back to `DefaultSlots.dialog` (`assertSame`); a supplied slot overrides. Compose-free.
- **E2E (emulator `eink_test`):** open an existing dialog call site (e.g. "new collection"/
  "new library" `+` dialog) → the default Onyx dialog appears **unchanged** (black border,
  title/body/actions, confirm/cancel work). Behavior/pixel-identical to before.

## 5. Acceptance

- `EinkModal` renders via `LocalResolvedSlots.current.dialog(...)`; **none** of the ~9 call sites changed.
- `UiSlotPack`/`ResolvedSlots`/`DefaultSlots`/`UiSlots.resolve` carry the `dialog` region additively.
- Default dialog behavior/pixel-identical (shown in E2E). Pure fallback tests green. Swap preview compiles.
- `architecture-seams.md` (UI slot seam: "three regions built") + `big-picture` roadmap updated in the same commit
  (docs-match-code). Memory pointer optional.

## 6. Not in R1 (YAGNI)

No user dialog override, no `ui-api` module (contract stays in-tree), no touching overlay/tiles/
settings — those are their own sub-projects (R2–R4). Only the `dialog` region.

## References

Roadmap `2026-06-12-complete-ui-modularity-roadmap.md` · `architecture-seams.md` (UI slot seam) ·
`komga-plugins` skill (capability recipe pillar 3) · `eink-design-language.md` (BaseDialog/EinkModal) ·
model builds `2026-06-12-modular-home-header` + `2026-06-12-modular-ui-shell-pack`.
