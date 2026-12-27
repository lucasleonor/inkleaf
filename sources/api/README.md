# Module: sources/api

**Gradle path:** `:sources:api` (JVM library)
**Namespace:** `com.inkleaf.source`

The **source contract module**.

## Responsibilities

- Defines the core source API as part of Seam A (`MediaSource`, `BrowsableSource`, `SyncingSource`, `SourceId`, page/range modeling).
- Re-exports `:domain` transitively to downstream sources and plugins via `api(project(":domain"))`.
- Intended to be referenced by:
  - All source implementations (`:sources:*`)
  - Plugin host and plugin SDK

## Key classes/packages

- `com.inkleaf.source.MediaSource` (top-level capability interface)
- `com.inkleaf.source.BrowsableSource` (browseable sources like Komga, OPDS)
- `com.inkleaf.source.SyncingSource` (auto-syncing sources)
- `com.inkleaf.source.SourceId` (URI scheme-based source identity)
- `com.inkleaf.source.PageRef` / `PageRefs` (pagination/URL) (implementation detail)

## Dependencies

- `:domain` (JVM)
- Kotlin/JVM, KotlinX Coroutines

## For Plugin Authors

- Published only implicitly within the shadow JAR of `:plugins:sdk` (no direct publication).
- Plugins can implement `SourcePlugin` and refer to this API solely transitively.

## Build

```bash
./gradlew :sources:api:build
```

See also [parent module README](../README.md).
