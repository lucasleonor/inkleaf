# Module: eink/onyx

**Gradle path:** `:eink:onyx`
**Android Library**
**Namespace:** `com.inkleaf.eink.onyx`

Onyx Boox EPD controller and E-Ink refresh strategy implementations.

## What it provides

- `OnyxEinkController` – implementation of `domain.eink.EinkController` for Boox devices.
- Refresh modes mapping (FULL, PARTIAL, FAST, region-level) and timing tables.
- Integration with `android.hardware.display` and `com.onyx.android.sdk` APIs (tightly vendor-specific).
- Performance-safe refresh zone logic to minimize burn-in and delay refreshing text vs images.

## Dependencies

- `:domain` (especially `domain.eink.*` interfaces)
- Onyx SDK (distributed via insecure HTTP Maven repo; signature pinned in verification metadata)

## Key classes/packages

- `com.inkleaf.eink.onyx.OnyxEinkController` – the only public class in this module
- `OnyxRefreshModes` (companion object) – refresh layer, zone builder, and timing constants
- `OnyxZoneStrategy` – decide region size (optimal for text vs images vs mixed)

## Build

Requires Onyx SDK JAR/AAR available via `http://repo.boox.com/repository/maven-public/` under group `com.onyx.android.sdk`.

```bash
./gradlew :eink:onyx:build
```

Optional: override SDK coordinates for local testing by adding `mavenLocal()` to `settings.gradle.kts` before the Boox repo and placing the vendor JAR in your local Maven.

## Usage

- Selected by `EinkControllerFactory` via feature detection at runtime if running on a Boox device.
- Users should never instantiate directly; use the `EinkContext` dependency from `:app`.
- Test only on real Boox hardware or vendor-provided emulator (no faithful emulator available).

See also: parent [eink/README.md](../../eink/README.md).
