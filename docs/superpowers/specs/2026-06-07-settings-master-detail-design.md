# Settings Master-Detail + Search Highlight — Design

**Date:** 2026-06-07
**Module:** `app` (UI), no domain/source changes
**Status:** Approved (brainstorming), ready for plan

## Goal

Migrate the settings from today's **tile landing + drill-in onto own NavHost pages**
to an **adaptive master-detail**:

- **Tablet / large E-Ink:** vertical section sidebar on the left, content of the selected
  section on the right (no more page switch).
- **Smartphone (narrow):** one continuous scroll page with **accordion sections**
  (header tappable, content expands inline).
- **Search** filters to matching sections, auto-jumps to the first one, and
  **highlights the matched text** down to the individual setting — the user sees
  *why* a setting was found.
- **Tab icons + text larger** than today; everything scales with screen size.

Stays fully within the E-Ink design language (flat, monochrome, hairline borders,
no animation, no accent colour) — see `.claude/rules/eink-design-language.md` and
skill `komga-eink-ui`.

## Current state (before the rework)

- `HomeScreen` holds bottom bar + top-bar search. The settings tab renders `SettingsLandingScreen`
  (2-column `SettingsTile` grid). Tap → `onOpenSettingsPage(page)` → NavHost route
  `settings/<page>`.
- 6 single screens (`ConnectionSettingsScreen`, `AppearanceSettingsScreen`,
  `ReaderSettingsScreen`, `DownloadsSettingsScreen`, `LanguageSettingsScreen`,
  `AboutScreen`), each with `SubPageScaffold` (own top bar + back arrow), all via
  the shared `SettingsViewModel` (`hiltViewModel`).
- Search: top bar passes `submitted` to `SettingsLandingScreen.query` → filters whole tiles
  via a concatenated `keywords` blob. **No** text highlight, **no** live search.
- Routing in `MainActivity` via `settingsRoute(page)` + 6 `composable("settings/...")`.
- No external deep link to a settings page (only `HomeScreen`/`MainActivity`
  reference `SettingsPage`).

## Architecture

### Section registry (single source of truth)

Each section describes itself as data instead of its own screen:

```kotlin
enum class SettingsSectionId { CONNECTION, APPEARANCE, READER, DOWNLOADS, LANGUAGE, ABOUT }

data class SettingsSection(
    val id: SettingsSectionId,
    val icon: ImageVector,                 // Outlined, from eink-ui icon mapping
    val title: String,                     // localized
    val searchTerms: List<String>,         // sidebar filter + "why found"
    val content: @Composable (query: String) -> Unit,  // the settings rows
)
```

A `buildSettingsSections(strings, viewModel)` function (in the `settings` package) builds the
list. `searchTerms` are real i18n strings (title + row labels + helper texts), no
Komga-specific raw values.

### Content composables (extracted from the old screens)

The bodies of the 6 screens become content composables **without** `SubPageScaffold` —
the master-detail host or the accordion section provides the frame. Each takes the
shared `SettingsViewModel` and the active `query` (for highlight):

- `ConnectionSettingsContent(vm, query)` — server form (name/URL/API key — or —
  user/password), status, connect/disconnect, autofill preserved.
- `AppearanceSettingsContent(vm, query)` — theme `ChoiceRow`s.
- `ReaderSettingsContent(vm, query)` — webtoon `StepperRow` + display-mode `ChoiceRow`s.
- `DownloadsSettingsContent(vm, query)` — SAF folder picker.
- `LanguageSettingsContent(vm, query)` — DE/EN `ChoiceRow`s.
- `AboutContent(query)` — app name, version, device note.

The old `*SettingsScreen.kt` / `SettingsLandingScreen.kt` are dropped (replaced by the contents).
`SubPageScaffold` stays as a component (other screens may use it), but is no longer used here.

### Host: `SettingsScreen`

Replaces `SettingsLandingScreen` in the settings tab of `HomeScreen`. Signature:

```kotlin
@Composable
fun SettingsScreen(query: String, modifier: Modifier = Modifier,
                   viewModel: SettingsViewModel = hiltViewModel())
```

`BoxWithConstraints` picks the layout based on `maxWidth`:

| Width | Layout | Sizing class |
|---|---|---|
| `< 600.dp` | **Accordion** (`SettingsAccordion`) | `Compact` |
| `600.dp ..< 900.dp` | **Master-Detail** (`SettingsMasterDetail`) | `Medium` |
| `>= 900.dp` | **Master-Detail** | `Expanded` (larger) |

Sizing class is a small `data class SettingsSizing(sidebarWidth, iconSize,
labelStyle, rowPadding)` — no magic dp scattered around.

- **Sidebar (`SettingsSidebar`):** vertical list of the (visible) sections. Item =
  icon (28 dp Medium / 32 dp Expanded) **above/beside** label (`titleMedium`/`titleLarge`).
  Active item: **black accent bar on the left (3 dp)** + bold label (vertical variant
  of the `EinkBottomBar` language). Hairline divider between items, no shadow.
- **Detail:** renders `section.content(query)` of the selected section with `screenPadding`,
  scrollable.
- **Accordion (`SettingsAccordion`):** `LazyColumn`; per section a tappable header
  (icon + label + chevron `▸/▾`), below it `AnimatedVisibility` (simple expand/collapse
  is allowed per the E-Ink rule) with `section.content(query)`.

### Search + highlight

Pure, testable core in `app` (`ui/settings/SettingsSearch.kt`), Compose-free:

```kotlin
/** All occurrences of query in text, case-insensitive. Empty query/hits → []. */
fun matchRanges(text: String, query: String): List<IntRange>

/** A section matches if any searchTerm contains the (trimmed) query. */
fun sectionMatches(section: SettingsSection, query: String): Boolean
```

Behavior (user's choice: *filter + auto-jump + highlight everywhere*):

- `query.isBlank()` → all sections visible, no highlight, no auto-jump.
- otherwise → visible sections = `sections.filter { sectionMatches(it, query) }`.
  - **Master-Detail:** sidebar shows only visible sections. `LaunchedEffect(query)`:
    if the selected section is no longer visible, switch to the first visible one.
  - **Accordion:** only visible sections, these **auto-expanded**.
  - No visible section → centered `searchNoResults` (existing key).

Highlight composable (`app`, thin wrapper over `matchRanges`):

```kotlin
@Composable
fun HighlightText(text: String, query: String, style: TextStyle,
                  color: Color = LocalContentColor.current, modifier: Modifier = Modifier)
```

Builds an `AnnotatedString`: matched ranges get `SpanStyle(fontWeight = Bold,
background = colorScheme.outlineVariant)` — **monochrome, E-Ink-conformant, no accent colour**.
Used in: sidebar label, accordion header, `SectionHeader`, helper/status/value texts
and in `ChoiceRow` (gets an optional `query: String = ""` param → highlights its label).
This carries the highlight down to the individual setting (e.g. "Dark", "Webtoon overlap").

`ChoiceRow` is the only shared component getting a new optional param;
existing callers stay unchanged (default `""`).

### Live search on the settings tab

In `HomeScreen`, the **live** `query` (not `submitted`) is passed to
`SettingsScreen` on the settings tab → highlight while typing. Media search stays submit-based.
Small top-bar fix: the search pill uses adaptive width (cap instead of fixed `360.dp`) so it
does not overflow on narrow screens.

### Migration / cleanup in `MainActivity`

- The 6 `composable("settings/...")` routes, `settingsRoute(page)` and the
  `onOpenSettingsPage` parameter of `HomeScreen` are dropped.
- Imports of the old settings screens go away; `SettingsScreen` is self-contained.

### Skill follow-up

`komga-eink-ui` skill, section "Settings architecture": update from "tile landing → sub-pages" to
"adaptive master-detail (tablet/E-Ink) or accordion (phone) + search highlight".
The skill is the binding short form of the spec and must stay consistent.

## Data flow

```
HomeScreen (tab=Settings)
  └─ query (live) ─▶ SettingsScreen(query)
       BoxWithConstraints → layout + sizing
       sections = buildSettingsSections(strings, vm)
       visible  = if (query.blank) sections else sections.filter { sectionMatches(it,query) }
         ├─ Master-Detail: Sidebar(visible, selected) | Detail(selected.content(query))
         └─ Accordion: visible.forEach { header + (expanded||query) → content(query) }
                content(query) ─▶ HighlightText / ChoiceRow(query=…) highlights hits
```

## Error handling / edge cases

- Empty search: full functionality, no highlight.
- No hits: `searchNoResults`.
- Master-detail auto-jump only triggers when the current selection is filtered out
  (otherwise keep the selection — no unwanted jumps while typing on).
- `matchRanges` with overlapping/empty patterns: empty query → empty list (no
  endless match).

## Tests

**Unit (pure, test-driven first):** `SettingsSearchTest`
- `matchRanges`: no occurrence → []; single; multiple (two ranges);
  case-insensitive; empty query → []; query longer than text → [].
- `sectionMatches`: term contains query (true); no term (false); empty query
  (convention: false → caller handles blank separately); case-insensitive.

**E2E / emulator (proof mandatory):**
- `eink_test` (1264×1680): master-detail visible, sidebar left + detail right,
  section switch without page change. Screenshot.
- Narrow AVD / resize: accordion, header expand/collapse. Screenshot.
- Search "dark" (or similar): filter + auto-jump + visible marker on the label.
  Screenshot.
- Build green (`./gradlew :app:assembleDebug` + unit tests).

## Out of scope (YAGNI)

- No domain/source/data changes.
- No new settings content/options.
- No deep-link mechanism to individual sections (no existing caller needs it).
- No new i18n keys (existing ones suffice).
