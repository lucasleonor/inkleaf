# Sources

This group contains **media source** implementations. Each source provides one or more implementations of `MediaSource`, `BrowsableSource`, and/or `SyncingSource`, exposing content from various origins (Komga, OPDS, local folders).

The `sources/api` module defines the contracts (interfaces); the other modules implement them.

| Module | Responsibility | Gradle path |
|--------|----------------|-------------|
| [`api/`](api) | Source contracts; core source API | `:sources:api` |
| [`komga/`](komga) | [komga.io](https://komga.io) REST API client; syncing of metadata and bookmarks | `:sources:komga` |
| [`opds/`](opds) | Open Publication Distribution System (OPDS) 1.x/2.x feed parser/client | `:sources:opds` |
| [`local/`](local) | SAF-based local folder reading (Android-only media source) | `:sources:local` |

## Dependency rules

- Sources depend only on `:domain` and `:sources:api`.
- No source depends on another source (avoid tight coupling).

## Adding a new source

1. Create a new subdirectory in `sources/`. Use a short, descriptive name (e.g., ` calibre`).
2. Add a `build.gradle.kts` and implement `MediaSource`/`BrowsableSource`.
3. Register the source in `app/src/main/kotlin/com/inkleaf/app/di/SourceModule.kt`.
4. Update `sources/README.md` table and this README.
5. Generate a concise `.claude/` rules file in the new module for agents.

## See also

- [Module catalog / ADR-0001: parent module groups and UI catalog](docs/parent-module-groups.md)
