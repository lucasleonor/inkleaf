# Module: render/mupdf

**Gradle path:** `:render:mupdf`
**Android Library + JNI artifacts**
**Namespace:** `com.inkleaf.render.mupdf` (Kotlin) / `com.artifex.mupdf` (upstream JNI)

MuPDF-based rendering engine (images, PDF). Provides `MupdfDocument`, page rasterization, and core MuPDF JNI bindings.

## What it provides

- Classes implementing `domain.render.Document` and `Renderable` interfaces.
- JNI calls to MuPDF for page bitmap generation, PDF metadata, and internal link handling.
- Prebuilt Android-native libraries (armeabi-v7a, arm64-v8a) consumed via `jniLibs`.
- `MupdfDocument` – the entry point in Kotlin.

## Dependencies

- `:domain` (pure Kotlin types like `ContentType`, `BookFormat`, `domain.render.Document`)
- Upstream AARs via Maven {ghostscript repo}` grouped to `com.artifex.mupdf`.

## Key classes/packages

- `com.inkleaf.render.mupdf.MupdfDocument` (Kotlin facade over MuPDF C API)
- `com.inkleaf.render.mupdf.MupdfPage` (page-level operations)
- `com.inkleaf.render.mupdf.MupdfPreferences` (user preferences mapped to MuPDF flags)

## Build

The module only compiles Kotlin/JNI bindings; native libs are fetched as dependencies. No JNI compile step in-tree.

```bash
./gradlew :render:mupdf:build
```

Artifact AAR will include prebuilt `.so` for supported ABIs.

## Usage

- Consumed by `:app` when rendering CBZ/CBR/PDF files.
- Consume only public Kotlin APIs; avoid reflecting into JNI internals.

See also: parent [render/README.md](../../render/README.md).
