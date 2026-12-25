# Icon generator

Generates `app/src/main/kotlin/com/komgareader/app/ui/icons/LucideIcons.kt` from Lucide SVGs
with an e-ink-suitable stroke. The app **never** uses Material icons anymore — only `AppIcons` (SSOT).

## Source (provenance)

| Field | Value |
|------|------|
| **Name** | Lucide (`lucide-static`) |
| **URL** | https://github.com/lucide-icons/lucide |
| **License** | ISC (SPDX: `ISC`) — permissive, attribution in `NOTICE` |
| **Version** | v0.460.0 (see `package.json`) |
| **Capture date** | 2026-06-07 |
| **Cap / filter** | only the 36 glyphs listed in `icon-set.mjs`, not the full set (~1600) |
| **Risk** | none — ISC without ShareAlike/NC |

## Regenerate

```bash
cd tools/icons && npm install && npm test && npm run generate
```

## Change stroke

The stroke width is **not** set here, but centrally in the generated
`LucideIcons.kt` (constant `STROKE`, currently `2.5f`). Only change the value — **no**
re-generation needed, since the `d` path is stroke-independent.

## Architecture

- `icon-set.mjs` — which glyphs (kebab → Kotlin property).
- `lib/svg-to-pathdata.mjs` — pure functions: SVG primitives (`line`/`rect`/`circle`/
  `polyline`/`polygon`/`ellipse`) → path `d`; whole SVG → concatenated `d`.
- `generate.mjs` — reads the set, calls the converter, emits Kotlin.

Lucide icons are pure stroke paths (no fill), 24×24 viewBox, round caps/joins.
