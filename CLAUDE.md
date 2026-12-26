# InkLeaf — Project Guide

Native Android reader app (Kotlin/Compose) for the **Onyx Boox Go Color 7 Gen2** (E-Ink),
combining three reading modes (paged comic, webtoon scroll, EPUB reflow) + native Komga +
E-Ink optimization + Boox hardware buttons in **one** app — source-agnostic from day one.

**Authoritative sources — read before any change:**
- Design spec: `docs/superpowers/specs/2026-06-06-komga-eink-reader-design.md` (the whole architecture)
- Plans: `docs/superpowers/plans/`

## CodeGraph first — mandatory (this repo is indexed)

`.codegraph/` exists in the repo root. For **every** code question — "where is X",
"what calls Y", "how is Z wired", seam/DI/call-path questions — use
**CodeGraph first**, before `grep`/`find`/`Read`:
- MCP: `codegraph_explore "<question or symbols>"` (one answer = verbatim source +
  call paths), `codegraph_node <symbol|file>`. Deferred → load via ToolSearch.
- Shell fallback (always available): `codegraph explore "<…>"`, `codegraph node <…>`.

Use `grep`/`find`/`Read` only to confirm a specific detail CodeGraph doesn't cover —
typically **build/native/non-code files** (`build.gradle.kts`, `CMakeLists.txt`, `*.md`,
assets). Even then, the symbol/wiring half of the question starts at CodeGraph. Jumping
straight into `grep`/`find` when CodeGraph covers it is a rule violation (actually happened
with the crengine integration question on 2026-06-17).

## Language

Code-facing artifacts are **always English**: identifiers (variables, properties, types, classes, functions, test names incl. back-tick names in Kotlin tests, constants/enums), **code comments + KDoc**, project docs (`docs/`, `README`, this file and `.claude/rules/*` going forward), GitHub **release notes**, and **commit messages**. Conversation with the user stays in the user's language. User-visible UI text is the one exception — it always goes through i18n (`app/.../i18n`) with both target-language values; those translations are localized content, not authored docs.

→ `@.claude/rules/english-only-code.md`

Boy-scout policy: whenever you touch a file/class, make **everything** in it English before you finish — not just the lines you changed.

## The non-negotiable invariants

These five points carry the whole project. Anyone violating them is building around the core:

1. **Two seams encapsulate all variability.** Seam A = sources (`MediaSource`), Seam B = render/E-Ink
   (`Document`/`EinkController`; a shared `Viewer` interface is the goal, not yet built).
   New source or new device = new impl **behind** the interface, **never** a core rewrite.
   → `@.claude/rules/architecture-seams.md`
2. **Everything above the seams is source- and device-agnostic — including the wiring.** No
   `KomgaSource`/`*SourceProvider` knowledge in `domain` or `app` (ViewModels via `SourceManager`/
   `MediaSource`, reading via `openPage`). Metadata flows through the domain model, each source
   fills what it can. → `@.claude/rules/source-agnostic-integration.md`, `@.claude/rules/source-extensibility.md`
3. **The E-Ink design language is mandatory, not a matter of taste.** Flat, 1.5px border instead of
   shadows, no animations, strongly monochrome, Lucide icons via the `AppIcons` registry,
   `BaseDialog`. → `@.claude/rules/eink-design-language.md`
4. **Viewer resolution is deterministic:** `Series.contentTypeOverride ?: Shelf.contentType → ViewerType`.
   No fragile auto-detection **in the reading path**. Content-type auto-detection exists only as a
   **pre-persisted suggestion** in its own low layer 5 (`series_auto_types`/`SuggestContentType`,
   pixel heuristic) — manual override, server `readingDirection` and library default all beat it.
   → `@.claude/skills/komga-viewer-type-resolution/SKILL.md`
5. **Offline-first + TDD + E2E.** Reading progress stored locally (`dirty`) → sync queue. Verify
   every feature with unit tests (domain/mapper pure) **and** a small E2E against the local test
   Komga. → `@.claude/rules/roadmap-and-invariants.md`

## Modules (structure = architecture)

| Module | Contents | Must NOT depend on |
|---|---|---|
| `domain` | Models, use cases, repo/render/E-Ink **interfaces** | Android, network, any source, `source-api` |
| `source-api` | Seam-A source contract (`MediaSource` & co., `SourceManager`, `SourceId`) — re-exported by `plugin-api`, **not yet frozen** | Android, network, UI; depends only on `domain` |
| `source-komga` · `source-opds` | concrete `MediaSource` impls | UI, other sources |
| `source-local` | `LocalSource` (`SourceKind.LOCAL`, id 0): reads a user-picked SAF device folder as `BrowsableSource`. **Android library** (needs `Context`/SAF), **renderer-free** — CBZ pages via `openPage` (raw zip entry, `java.util.zip`), PDF/CBR/EPUB whole-file via `downloadFile`. Pure logic (naming/ComicInfo parser/CBZ/mapper) JVM-unit-tested | UI, other sources, **`render-core`** |
| `plugin-api` | Plugin ABI contract (`SourcePlugin`, `ConfigSchema`, `PluginAbi`, `PluginMetadata`); re-exports `source-api` via `api()` | Android, network, UI; depends only on `source-api`/`domain` |
| `plugin-sdk` | shaded single jar (plugin-api+source-api+domain, no relocation) — the **one** `compileOnly` artifact for external plugins (`com.inkleaf:plugin-sdk`) | — (build aggregate only) |
| `plugin-host` | Runtime loader (`PluginHost`, `AbiGate`, `DiscoveredPlugin`, TOFU pinning, `PathClassLoader`) | `app` layer (UI); provided by Hilt in `app` |
| `render-core` | `Document`/`DocumentFactory` + MuPDF JNI (Seam B) | UI |
| `eink-onyx` | `OnyxEinkController` (Onyx SDK, HW-gated) | UI, sources |
| ~~`guided-view`~~ | **removed** — panel detection is now the external **comic-cutter** library (`io.github.gabriel-graf:comic-cutter-jvm` + `comic-cutter-onnx-jvm`, package `com.panela.comiccutter.*`), wired via `PanelSourceProvider` (`app`). Geometric (`GeometricPanelSource`) by default, ML (`MlPanelSource`+ONNX) with the `PANEL_MODEL` plugin (Seam B) | — |
| `ui-api` | UI pack/slot/shell/theme/icon **contracts** (capability surfaces, slot typealias, `UiSlotPack`/`ResolvedSlots`/`UiSlots`, `AppShellState`/`ShellPack`, `UiPack` + theme packs + `DesignTokens`, icon stack) + the **decoupled built-ins** (theme packs, icon glyphs). DAG `domain → ui-api → app` (A1) | ViewModels, network, sources; depends only on `domain` + Compose |
| `data` | Room impls, sync queue, download manager | UI |
| `app` | Compose UI, ViewModels, DI, reader host, **coupled default renderers** (`DefaultSlots`/`DefaultHeader`/`DefaultShell`/`PhoneShell`/`buildSettingsSections`, `Theme.kt` host) | — (top layer) |

## Detail rules

- `@.claude/rules/big-picture-and-goals.md` — vision, long-term goals, dos/don'ts; check every feature against it, not just against today's code
- `@.claude/rules/architecture-seams.md` — the two seams (target vs. actual), module boundaries, what is never bypassed
- `@.claude/rules/source-agnostic-integration.md` — enforce Seam A in the wiring: VMs via `SourceManager`, reading via `openPage`, never a concrete source/provider
- `@.claude/rules/source-extensibility.md` — add new servers/metadata source-agnostically (step by step)
- `@.claude/rules/eink-design-language.md` — the E-Ink design language verbatim
- `@.claude/rules/roadmap-and-invariants.md` — phases P1–P4, what's still coming, what must not be lost sight of
- `@.claude/rules/english-only-code.md` — source code identifiers and comments must be English; Boy Scout clause included
- `@.claude/rules/shared-structure-before-variants.md` — extract the shared structure before the N-th variant (think about it already while planning)

> License: **AGPL-3.0-or-later** (MuPDF is AGPL; comic-cutter is AGPL-3.0 too). Every distribution
> discloses the source code. `LICENSE`/`NOTICE` in the root.
