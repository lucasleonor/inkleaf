# Module: sources/opds

**Gradle path:** `:sources:opds`
**Alias:** “Public Stream Exchange” / OPDS
**Namespace:** `com.inkleaf.source.opds`

OPDS (1.x/2.x) feed parser and client. Exposes catalogs of feeds as browsable sources and allows progressive discovery of books in a stateless, HTTP-first manner.

## What it provides

- `BrowsableSource` implementation for OPDS 1.x and 2.x feeds.
- Parsers for feed entries, navigation links, and acquisition feeds (CBZ/CBR/EPUB).
- Progressive e-tag and last-modified sync to avoid full re-fetch.
- Thumbnail/image proxying via Glide or custom loader.

## Dependencies

- `:sources:api` (contracts; `BrowsableSource`, `MediaSource`)
- `:domain` (interfaces like `ContentType` for type hinting)
- KotlinX DateTime, KotlinX Coroutines for async pagination
- Coil (optional, for image loading)

## Key classes/packages

- `com.inkleaf.source.opds.OpdsSource` – factory and source instance
- `OpdsFeedParser` – parses OPDS XML/JSON feeds with strict schema validation
- `OpdsAcquisitionHelper` – maps acquisition types to local book formats
- `OpdsSyncWorker` – periodic sync worker

## Build

```bash
./gradlew :sources:opds:build
```

Tests cover both XML and JSON feed examples under `src/test/resources/opds/`.

## Usage

- Registered dynamically if user adds an OPDS URL in settings.
- Catalog view shows collection entries; tap to browse series/books.
- May present an authentication sheet if feed requires credentials.

## Format philosophy

OPDS is considered a catalog, not a syncing source; book updates must be manual or re-browse.

See also: parent [sources/README.md](../../sources/README.md).
