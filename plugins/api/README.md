# Module: plugins/api

**Gradle path:** `:plugins:api`
**JVM Library** (published artifact: `com.inkleaf:plugin-api:0.1.0`)
**Namespace:** `com.inkleaf.plugin`

Public plugin API: contracts for plugin authors to implement `SourcePlugin`, declare configuration, and register capabilities.

## What it provides

- `SourcePlugin` – interface for plugin authors to provide custom `MediaSource` implementations.
- `ConfigSchema` – declarative UI schema for plugin configuration (fields, validations, defaults).
- `PluginCategory` – enum of plugin types (`SOURCE`, `RENDER`, `EINK`, or future categories).
- `PluginConfig` (de)serialization utilities (protobuf JSON).

Re-exported by `:plugins:sdk` shadow JAR so plugins only take a compile-only dependency on `com.inkleaf:plugin-sdk`.

## Dependencies

- `:domain`
- Kotlin/JVM

## Key classes/packages

- `com.inkleaf.plugin.SourcePlugin` (`initialize()`, `createSource(Config)`)
- `com.inkleaf.plugin.ConfigSchema` (schema for UI + validation)
- `com.inkleaf.plugin.PluginCategory` (plugin type classification)
- `com.inkleaf.plugin.ColorPresetSpec` (optional spectral color presets for UI)

## Publish flow

- Module publishes a small JAR via Maven Central (hosted by GitHub Packages).
- Versioning follows `0.1.x` semver until public v1.0.0.
- If breaking change is needed, bump major and release `2.0.0`; keep `1.x.y` as LTS if required.

## For Plugin Authors

- Write your source implementing `SourcePlugin` and register via `src/main/AndroidManifest.xml meta-data`.
- Consume ONLY the published Maven coordinates when compiling:
  ```kotlin
  compileOnly("com.inkleaf:plugin-sdk:0.1.0")
  ```

See also: parent [plugins/README.md](../../plugins/README.md).
