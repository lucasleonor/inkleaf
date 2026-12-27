# Module: sources/local

**Gradle path:** `:sources:local`
**Namespace:** `com.inkleaf.source.local`

SAF-based local folder media source (Android-only). Reads files from user-chosen directories via Storage Access Framework (SAF) and maps them to books/series.

## What it provides

- Android-only `MediaSource` implementation backed by SAF `DocumentFile` and `ContentResolver`.
- Folder scanning (recursive async) with format detection (CBZ/CBR/EPUB/RAR/PDF).
- Metadata parsing from filenames and internal manifests (e.g., CBZ info.txt).
- Local cache of metadata and thumbnails; allows offline browsing.

## Dependencies

- `:sources:api` (contracts; `MediaSource`, `BrowsableSource`)
- `:domain` (models; no UI/A
- Android platform APIs (SAF, ContentResolver, WorkManager)
- Third-party ZIP/RAR/PDF libraries (JitPack snapshots)

## Key classes/packages

- `com.inkleaf.source.local.LocalSource` – factory and instance
- `LocalFolderScanner` – Dir traversal and format detection
- `LocalLibraryMapper` – map SAF Uri → internal Library object
- `EpubCover` – local EPUB cover extraction without external engine
- `CbzArchive` – internal ZIP handler for CBZ/CBR

## Build

```bash
./gradlew :sources:local:build
```

Tests require SAF permissions or mock content resolver.

## Usage

- Chrome custom tabs on Android to select a folder.
- Registered under `local://<sha256-of-folder>` source ID.
- Thumbnail generation runs in WorkManager; user can force rescan in settings.

## Notes

- Not a syncing source; changes on disk detected by periodic WorkManager scan.
- Avoid high-res images; thumbnails are computed at small size.

See also: parent [sources/README.md](../../sources/README.md).
