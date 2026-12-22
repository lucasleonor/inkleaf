# Inkleaf roadmap — prioritized backlog

Source of truth: research canvas (feature research + user requirements). The backlog is tracked in GitHub issues (e.g. #1 "P1 Manga: double-page spread mode in PAGED viewer"); this file mirrors the prioritized view. Priority order = top first.

## P1 — Manga reading (biggest gap on a 13.3" e-ink)
- [ ] Double-page spread mode in PAGED viewer (landscape, wide-page detection, offset toggle, per-series config)
- [ ] RTL with swapped next/prev, auto-rotate spreads, blank-page skip
- [ ] Page preloading + downscale to panel resolution; no animations; Onyx refresh-mode aware

## P2 — Book (EPUB) typography depth
- [ ] Margins as % of screen (replace fixed px presets), all 4 sides
- [ ] Word/letter spacing, paragraph indent vs margin, widow/orphan, drop caps, per-book settings
- [ ] Themes for reader content: light/sepia/gray/dark/true-black, per-book memory, contrast slider
- [ ] Publisher-override toggle + custom CSS (style tweaks)
- [ ] Custom font installation (runtime, SPDX-checked packs already exist)

## P3 — Reader features (parity with KOReader-class readers)
- [ ] Status bar/footer: %, page, chapter, time-left, clock, battery, chapter-tick progress bar
- [ ] TOC sidebar, jump to %/page/chapter; prev/next chapter buttons
- [ ] Progress as EPUB CFI; verify auto bidirectional sync to Komga for books AND manga
- [ ] Highlights + notes (CFI-anchored, Komga-synced, exportable); bookmarks as references only
- [ ] In-book search, dictionary/translation lookup, copy text
- [ ] TTS with word highlight, speed, sleep timer
- [ ] PDF: auto margin-crop, reflow, column detect, standard annotations
- [ ] Fixed-layout EPUB: fit modes, spreads, zoom

## P4 — Home & system integration (Boox)
- [ ] Home = unified shelf (selected books + manga, both formats, Kindle-style)
- [ ] Companion launcher APK: Boox home button lands in Inkleaf library; easy exit to real launcher
- [ ] Lockscreen: current book cover, always portrait, auto-restore after session, configurable (device-verify on Boox)

## P5 — Server scope
- [ ] Kavita source behind the MediaSource seam (same as Komga), then OPDS/Calibre-Web

## Principles (apply to everything)
No Play Store (FOSS channels only), no telemetry, no lock-in, FOSS/self-hosted. E-ink UI rules: high-contrast B/W shell, zero animations, 48dp targets, full-refresh every N pages.
