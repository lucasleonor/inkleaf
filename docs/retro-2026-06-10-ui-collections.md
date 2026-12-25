# Retro: UI work (Settings/Tabs + Collections detail)

Date: 2026-06-10 · Branch `feat/reader-ui-polish`
Purpose: record **what** we built/fixed and **which patterns/anti-patterns** became
visible — as the basis for closing the gaps in the `komga-eink-ui-polish` skill, so that
such UI comes out **right the first time** instead of in many small correction steps.

---

## 1. What we did (from the git history)

| Commit | Content |
|---|---|
| `c469747` | Settings/Tabs fine-tuning: source type→`SegmentedChoiceRow`, ChoiceRow checkmark→accent, "About" rows; Material `Checkbox`/`FilterChip`→`ChoiceRow`, Library empty/error→i18n+`EinkOutlinedButton`, `TypeChip` 1dp→hairline, grid gutter→`tileGap`, `TileTitleBand` extracted |
| `beb2b52` | Merge `feat/ui-platform-skins` (Collections feature); home button fully wired (`LocalOnHome` — skins referenced it + `s.navHome` without defining them → did not even compile by itself) |
| `b8a2f66` | Novel margins 20/50/100 → 12/25/50 (WIDE silently collapsed to crengine default 8) |
| `d6c43ec` | Bookmark filled on collection membership (`lucideFilled`); `AddToCollectionSheet` staged + confirm/"+"; novel overlay order + page header/footer |
| `a4b6b6c` | 3-view toggle (list/tile/large tile) + DE "Collection"; `CollageTile`/`CompositeCover`/`EntityListRow` extracted as shared components |
| `b4c057a` | Toggle as rotating TopBar button + "+"; collection CRUD (rename/delete); detail works as cover grid |
| `fe2aeee` | Collection detail own TopBar (back/title/search/+/sync/delete) + "Add works" modal + sync context field |
| `cd7e136` | Detail polish: TopBar→`TopAppBar` DRY, **multi-add race fix** (`addMembers`), **search-on bug**, sync panel polish, 4-col grid + fixed height |
| `988e2f9` | Search fields in detail → shared `EinkSearchBar` (previously looked different from the rest of the app) |
| `d2ddb03` | Always-visible X in the header search field closes the search |
| `b969e57` | "Add works" modal more compact: title line removed, placeholder carries the message |

(Before that, from the merged `ui-platform-skins` branch: the whole Collections backend — `source-api` capability, Room v14, `CollectionSyncManager`, sync against real Komga, etc.)

---

## 2. Anti-patterns we repeatedly hit (honestly)

Each one the skill should have prevented; it did not.

**A — Duplicated first, extracted later.** `TileTitleBand`, `CollageTile`/`CompositeCover`,
`EntityListRow` were **retroactively** pulled out of duplicates. I built the search field and TopBar as
**raw custom builds** (`OutlinedTextField`, `Column`+`Box`+hairline) — even though `EinkSearchBar` and the
main screen's `TopAppBar` already existed. Symptom directly from the user: "the search fields look
different from the rest of the app", "the TopBar has an underline, should be DRY with the main TopBar".

**B — Raw Material controls** despite "never naked Material controls": `Checkbox`, `FilterChip`,
`Button`, `OutlinedTextField`-as-search.

**C — i18n leaks outside visible labels:** snackbar strings, "Retry" button, "source $id"
hardcoded inline.

**D — Mixed measures:** `TypeChip` border 1.0 dp vs. hairline 1.5 dp; grid gutter 4 dp (Library) vs.
8 dp (Groups).

**E — Inconsistent selection signal:** `ChoiceRow` checkmark black (`onSurface`), while
sidebar bar + segments already used the accent token.

**F — E-Ink layout stability ignored:** the "Add works" modal **grew when opening** (list
grows, covers load later) → visible movement/flash on E-Ink. Only fixed grid height + frame
placeholders calmed it. User: "when the modal loads there is too much animation/movement".

**G — Chrome ownership unclear (two TopBars):** the detail ran in the home tab → home TopBar **and**
its own `SubPageScaffold` TopBar at the same time. Only suppressing the host TopBar fixed it.

**H — Focus/search overlay gotchas:** the blur-close fired on the **initial** non-focus → search
closed immediately when opening. And: no always-visible close X (EinkSearchBar's clear X only appears on input).

**I — Concurrency in one UI action:** multi-select "Add works" called per work
`viewModelScope.launch { addMember() }` → `addMember` is read-modify-write → lost update, only the
last one remained. Visually all were marked. Fix: `addMembers()` in **one** coroutine sequentially.

**J — Too absolute skill rule:** "one variant per purpose (Outline), no Filled/Outlined mix" stands
against the legitimate wish to use a **filled** glyph as **active state** (bookmark
set). We needed `lucideFilled` — the rule forbids it across the board.

---

## 3. The patterns we converged on (target state)

1. **Shared chrome components first** — the same ones as the rest of the app:
   `EinkSearchBar`, the main screen's `TopAppBar` (same pattern), `CollageTile`,
   `EntityListRow`, `ChoiceRow`, `SegmentedChoiceRow`, `EinkModal`, `AnchoredMenuPopup`.
2. **Selection signal always `LocalDesignTokens.current.accent`** (checkmark, bar, segment, +/✓ overlay).
3. **One line weight (`hairline`), one grid gap (`tileGap`)** — even across two different grids.
4. **E-Ink layout stability:** modal/list opens at final size (fixed height), covers as fixed-frame
   placeholders (no title in the picker), `crossfade(false)` — no reflow when reloading.
5. **Staged selection → apply in one transaction** (don't `launch` per item).
6. **Search-as-overlay:** magnifier replaces the title with `EinkSearchBar`; X (always visible) closes;
   blur **with empty field** closes (guard: only after first focus); auto-focus.
7. **Sub-view in tab:** suppress host TopBar, supply the **same** `TopAppBar` yourself; title
   centered (`textAlign = Center`).
8. **Status context field** via `AnchoredMenuPopup` (outside tap = close).
9. **Compact modals:** title line optional — with an empty title the header is omitted; the placeholder carries
   the message.
10. **Filled glyph = legitimate active state** (`lucideFilled`), not a forbidden style mix.

---

## 4. Gaps in the `komga-eink-ui-polish` skill (what is missing / needs adding)

Mapping correction → missing rule:

1. **"Search the catalog first, never build raw" as a hard rule + Material→Eink replacement table.**
   The skill lists a component catalog but does not say "search first, never build raw", and does not
   even mention `Checkbox`/`FilterChip`/search-`OutlinedTextField`. → Anti-patterns A, B.

   | Material/raw | Eink replacement |
   |---|---|
   | `Checkbox` | `ChoiceRow` (checkmark) |
   | `FilterChip` / `RadioButton` | `SegmentedChoiceRow` resp. `ChoiceRow` |
   | `OutlinedTextField` as **search** | `EinkSearchBar` |
   | `Button` | `EinkOutlinedButton` |
   | own TopBar | the same `TopAppBar` as `HomeScreen` |
   | `AlertDialog` | `EinkModal` |
   | status dropdown | `AnchoredMenuPopup` |

2. **Section "E-Ink layout stability" (missing completely).** Open modals/lists at final size; fixed-
   frame placeholders instead of growing content; no reflow from loading images (= ghosting/
   flash). The counterpart exists in the web skill `polished-ui-integration`, not in the E-Ink skill. → F.

3. **"One selection signal".** ALL selection indicators read the same accent token. The skill has
   the 2-axis rule, but not "checkmark = bar = segment, one token". → E.

4. **Extend i18n reach:** explicitly include snackbars/events/error states/inline labels ("source $id"),
   not just visible captions. → C.

5. **Make token discipline checkable:** one line weight, one grid gap; "both cover grids share
   `tileGap`". → D.

6. **Document the "search-as-overlay" pattern** (magnifier↔title, always-close-X, blur-empty guard,
   auto-focus). → H.

7. **Pattern "chrome ownership / TopBar DRY"**: a sub-view in a tab suppresses the host TopBar and supplies
   the same `TopAppBar`; title centered. → A, G.

8. **Exception to the Filled/Outline rule:** filled glyph allowed as **active state** (`lucideFilled`).
   → J.

9. **Pattern "staged selection → one transaction"** (UI action concurrency: no per-item `launch` on
   read-modify-write). → I.

10. **Modal title optional** (compact modals; the placeholder can carry the message). → b969e57.

---

## 5. Honest self-criticism (not just the skill)

Independent of skill gaps: I repeatedly **built before consulting the catalog**
(raw search/TopBar), **duplicated instead of extracting first**, **introduced the
race** and did not anticipate the **reflow unrest** on E-Ink. The skill additions above are the safety net;
the discipline "search for the shared component first, then build" is the behaviour change.
