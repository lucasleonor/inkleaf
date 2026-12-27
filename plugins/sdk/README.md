# Module: plugins/sdk

**Gradle path:** `:plugins:sdk`
**JVM Library (Shadow JAR)**
**Group coordinate:** `com.inkleaf` / artifact `plugin-sdk`

Shadow JAR bundling `:domain`, `:sources:api`, and `:plugins:api` into a single JAR for plugin authors to compile against. No external libraries included.

## What it provides

- A single artifact `com.inkleaf:plugin-sdk:0.1.0` (shadow JAR) published to GitHub Packages.
- Excludes all third-party libraries; Kotlin stdlib deliberately excluded (gradle handles it).
- Allows plugin authors to write:
  ```kotlin
  compileOnly("com.inkleaf:plugin-sdk:0.1.0")
  ```
  and then implement `SourcePlugin` inside an Android APK.

## How the bundling works

The `shadowJar` task includes:
- `project(":domain")` classes
- `project(":sources:api")` classes
- `project(":plugins:api")` classes

All other dependencies are excluded. The resulting JAR is stripped of debug info and module-info to reduce size.

## Dependencies

- Implementation: `plugins:api`
- This shadow JAR aggregates `:domain` and `sources:api`, which you don’t need to list separately.

## Publish

Published from CI on every tagged commit:
```bash
./gradlew :plugins:sdk:publish
```
Version matches `:plugins:api` and `:sources:api` combined versioning.

## For Plugin Authors

- Add the compile-only dependency above.
- Implement a custom `SourcePlugin` subclass that returns your sources in `createSource()` from the provided config.
- Build an Android APK and sign it with a certificate trusted by the host device (TOFU).

See also: parent [plugins/README.md](../../plugins/README.md).
