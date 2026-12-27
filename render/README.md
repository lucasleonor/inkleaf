# Render Group

This group contains **document rendering engines** for different formats.

| Module | Responsibility | Gradle path |
|--------|----------------|-------------|
| [`mupdf/`](mupdf) | MuPDF-based image and PDF rendering (JNI-backed) | `:render:mupdf` |
| [`crengine/`](crengine) | CR engine NG (reflowable documents, EPUB; JNI-backed) | `:render:crengine` |

## Dependency rules

- Render engines depend only on `:domain` (no app or other engines).
- They produce platform-specific artifacts (JNI .so/.aar) that are consumed by `:app` and others.

## Adding a new engine

- Create a new subdirectory in `render/` with `build.gradle.kts`.
- Implement Document / Renderers defined in `domain/render`.
- Build native libraries separately; integrate with Gradle via `jniLibs` task.
- Provide concise README focusing on:
  - What formats it supports.
  - Key classes and entry points.
  - Native libs required (and how to build them).
- Add `.claude/` rules for build, native dev, and testing patterns.

See also [parent module README](../README.md) and [ADR-0001](docs/parent-module-groups.md).
