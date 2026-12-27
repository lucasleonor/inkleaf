# Module: render/crengine

**Gradle path:** `:render:crengine`
**Namespace:** `com.inkleaf.render.crengine`

CR engine NG reflowable document engine (EPUB and other formats). Provides `ReflowableDocument` and related helpers for EPUB text rendering.

## What it provides

- Thin Kotlin wrappers over CR engine NG C API (compiled to Android AAR).
- Implementations of `domain.render.Document` and `Renderable` for reflowable content.
- Serialization of user preferences (font size, margins, background color) to C engine.

## Dependencies

- `:domain` (models, `ContentType`, `BookFormat`)
- JNI library distributed via CR engine NG AAR (see build).

## Key classes/packages

- `com.inkleaf.render.crengine.CrengineDocument` – Kotlin facade for CR engine
- `com.inkleaf.render.crengine.CrengineReflowSpec` – spec representing font, margins, theming
- `com.inkleaf.render.crengine.Cr3bridge` – low-level JNI bridge (internal; shouldn’t be used outside module)

## Build

The module downloads a prebuilt CR engine NG Android AAR (via custom Maven) that includes JNI `.so`s.

```bash
./gradlew :render:crengine:build
```

Optional: customize engine via `crotech` toggle flags in `build.gradle.kts` (today defaults are acceptable).

## Usage

- Consumed by `:app` solely for EPUB files (`BookFormat.EPUB`).
- Prefer public Kotlin facade `CrengineDocument`; avoid direct C struct manipulation.

See also: parent [render/README.md](../../render/README.md).
