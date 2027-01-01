# Roadmap & working invariants

So future features don't get lost: the phase roadmap (Spec §11) is the map. Each phase = its own
spec→plan→build round, each runnable on its own. **While building, always check whether a decision
blocks a later phase** — if so, dodge behind the seam.

## Phases

- **Phase 1 / MVP — ✅ done:** connect Komga → library → stream PagedViewer → Boox buttons +
  basic refresh → progress sync. Proves the whole pipeline.
- **Phase 2 — ✅ done:** WebtoonViewer + EpubViewer · download/offline · shelf management
  (multiple sources, type tag) · OPDS source · guided comic reader incl. panel detection (today
  via the external lib **comic-cutter**; the former in-tree module `guided-view` has been removed).
- **Phase 3 — open:** cover color filter (Kaleido saturation/contrast before display) · per-region
  refresh fine-tuning · advanced E-Ink settings · **another server: Kavita** (`source-kavita`
  behind seam A).
  **Partially done (2026-06-17): OPDS-PSE built** — `OpdsSource` streams PSE-capable entries page
  by page (instead of whole-file only). With *one* codebase this covers the whole class-1 OPDS
  family (Stump/Ubooquity/Calibre); Kavita-native remains only for non-OPDS features. See
  `big-picture-and-goals.md` → "Source classes".
- **Phase 4 — open:** **runtime plugin loader** (user-installable online sources, Mihon model) ·
  optional crengine as EPUB engine behind `Document`.
  **Open question (brainstorm):** online aggregators (Suwayomi/Tachidesk) = source **class 2**
  (streamed/scraped, "work ≠ file") → keep them out of the core as an **isolated plugin**, plus
  license/legal clarification. Architectural classification in `big-picture-and-goals.md` →
  "Source classes".

## Still open / not to forget (also outside the phases)

- **Guided comic reader — built (current state):** `ComicReaderScreen`/`ComicReaderViewModel` (tap →
  panel zoom → next, behind the `Viewer` seam). Panel detection is provided by the external lib
  **comic-cutter** via `PanelSourceProvider` — geometric by default, **ML via ONNX** when the
  `PANEL_MODEL` plugin is installed + `useMlDetection`. (The former "UI still missing" item is
  thus resolved — the UI has long been there.)
- **Reading statistics — built (current state, 2026-06-15):** local time tracking per reader type
  (`ReaderKind{PAGED,WEBTOON,COMIC,NOVEL}`), capped per-page deltas (no background timer — E-Ink
  battery), started/finished counters derived from existing progress tables (no new tracking).
  Domain models `ReadingSession`/`ReadingStats`/`ReadingTimeCaps`/`ReadingStatsAggregator`
  (pure, unit-tested); Room table `reading_session` (`MIGRATION_17_18`, schema v18);
  `ReadingSessionTracker` (@Singleton, app/data); `ReadingSessionEffect` in every reader screen;
  Settings → Statistics (`SettingsSectionId.STATISTICS`). No server sync — purely local.
- **Novel word bookmarks — built (current state, 2026-06-15; runtime device-dependent open):**
  tap-on-word sets/removes a numbered bookmark in the novel reader (list/rename/delete/jump,
  marker on the page). Render seam extension `ReflowableDocument.wordAt`/`rectsFor` (+ two new
  JNI), local-only Room table `novel_bookmark` (`MIGRATION_18_19`, schema v19, **not**
  synchronized). Compile- + unit-verified, `:app:assembleDebug` green; the **runtime word-tap /
  marker behavior** can, due to the missing arm64 crengine `.so` on the emulator, only be
  verified **on a real Boox** (still pending).
  **Wide-panel sheet redesign (current state, 2026-06-16, pure UI/UX):** marker style + **color**
  now **per bookmark** (`NovelBookmark.markerStyle`/`.color`, `AppDatabase` v20/`MIGRATION_19_20`,
  default marker FLAG); bookmark tab with multi-select (color/mode/delete) + `EinkColorPicker`;
  typography as a discrete `EinkSliderRow` (edge landmarks + X-width), alignment as buttons,
  separation off/auto/language. Build green; runtime device-dependent. Details:
  `architecture-seams.md` (seam B).
- **External book file handler ("open with") — built (current state, 2026-06-15; runtime
  device-dependent open):**
  The app is the system handler for `.epub`/`.cbz`/`.cbr`/`.pdf` (VIEW-`<intent-filter>` in
  `MainActivity`, content scheme + book MIME types + `application/octet-stream`). An external file
  opens **ephemerally** via a **transient** download row under `SourceId.EXTERNAL = 1L`
  (`ExternalBookOpener.prepareEphemeral`) — no reader rework, no new `MediaSource`;
  `importToFolder` copies into the local(=download) SAF folder;
  `purgeTransient` cleans up at `SyncCoordinator.onAppStart`. Behavior noticeable/editable
  (`SettingsRepository.externalOpenBehavior`, `ExternalOpenBehavior{ASK,IMPORT,READ_ONLY}`) in
  Settings → Downloads; the download folder picker now also sets the local folder at the same time
  (`setBothFolders` default). Compile- + unit-verified (`detectBookFormat` tests),
  `:app:assembleDebug` green, `DownloadDaoSourceIdTest` androidTest green. **Not yet verified on a
  real arm64 Boox** (target): EPUB ephemeral open (crengine `.so` arm64-only) and the actual
  "open with" listing in the Boox file manager. Details:
  `source-extensibility.md` (recipe C), `architecture-seams.md` (seam A).
- **Known minor issues** (see [[project-komga-eink-reader]]): the reader intercepts volume buttons
  globally (should only do so inside the reader); streaming PagedViewer uses Komga-ready page
  images via Coil, not MuPDF.
- **Keep plugin readiness:** don't bake source-specific assumptions into the `MediaSource`
  interface (Phase 4 hooks in there). See `source-extensibility.md`.

## Working invariants

- **TDD:** domain/mappers are pure functions → unit test first (populated **and** empty/null).
  Red-green-refactor.
- **E2E per feature:** small script against the local test Komga (Docker, [[local-test-komga]]) OR
  emulator/Boox screenshot. Claiming "done" only with shown proof (green build + visible behavior).
- **Device verification ledger:** whoever writes "device-dependent open / not yet verified on a
  real Boox" (or similar) into a rule or a commit must, in the **same** change, add a line to
  `docs/DEVICE-VERIFICATION.md` (feature · what exactly is open · how to verify · since when); a
  real device session checks lines off and moves them to "Verified". Same `docs-match-code`
  discipline — the ledger is the one place that answers "what is currently untested on the
  device?".
- **Work through autonomously:** carry out phases/plans without asking back, only ask at real
  design forks (see [[autonomous-execution-directive]]). Handle environment setup
  (Gradle/SDK/NDK, Docker, AVD) yourself.
- **Verification setup:** local test Komga + emulator `eink_test` (set to Boox dimensions
  1264×1680@300) are documented in [[local-test-komga]]; real Boox via USB for Onyx/refresh
  behavior.
- **Source provenance & license:** app is **AGPL-3.0-or-later** (MuPDF). Third-party software in
  `NOTICE`.

Belongs to [[project-komga-eink-reader]].
