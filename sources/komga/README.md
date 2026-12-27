# Module: sources/komga

**Gradle path:** `:sources:komga`
**Namespace:** `com.inkleaf.source.komga`

Komga REST API client implementation. Provides a syncing `MediaSource` for your Komga server with full bookmark and metadata sync.

## What it provides

- Kotlin client for Komga HTTP API (server version >= 1.x).
- `MediaSource` with browse tree (libraries → series → books → reading progress recording).
- Synchronization for bookmarks, progress, and metadata (auto-push and real-time polling).
- SSL pinning support for self-hosted instances.

## Dependencies

- `:sources:api` (contracts; `MediaSource`, `SyncingSource`)
- `:domain` (state/interfaces; no UI)
- KotlinX Coroutines, Ktor client (platform-agnostic; chosen for multiplatform readiness)

## Key classes/packages

- `com.inkleaf.source.komga.KomgaMediaSource` – factory and runtime instance
- `KomgaSourceFeedProvider` – exposes series/books async
- `KomgaSyncWorker` / `KomgaSyncService` – background sync via WorkManager
- `KomgaApiClient` – raw HTTP calls with auth helpers

## Build

```bash
./gradlew :sources:komga:build
```

Tests require a running Komga instance at `KOMGA_TEST_BASE_URL` with a configured API key.

## Usage

- Registered by Dagger in `app` using the presence of Komga server configuration.
- Consumed by `:app` for library browsing and syncing.
- Toggle sync frequency via user settings (settings keys defined in `:data`).

## Server compatibility

- Officially supports Komga 1.x; may work with older/newer.
- Advertises source ID as `komga://<server>/<libraryId>`.

See also: parent [sources/README.md](../../sources/README.md).
