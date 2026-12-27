# E-ink Device Integration

This group contains **device-specific E-Ink refresh and controller implementations**.

| Module | Responsibility | Gradle path |
|--------|----------------|-------------|
| [`onyx/`](onyx) | Onyx Boox EPD controller and refresh logic (Android SDK-specific) | `:eink:onyx` |

## Dependency rules

- Only depends on `:domain` (especially `domain.eink` contracts).
- Android-specific: Only built/targeted for Android.

## Adding support for another device fleet

- Create a new subdirectory in `eink/` (e.g., `boox`, `supernote`).
- Implement `EinkController` interface defined in `domain/eink`.
- Include Android-specific JNI and SDK dependencies only here.
- Keep in-tree sources reputable (vendor-provided SDK/JAR).
- Provide concise README with:
  - Device list supported.
  - Capabilities table (refresh modes, zones, optimizations).
  - Build + sign requirements for production.
  - Per-model refresh strategy decision table.
- Add `.claude/` rules focusing on Android build quirks and device-specific behaviors.

See also [parent module README](../README.md) and [ADR-0001](docs/parent-module-groups.md).
