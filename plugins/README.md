# Plugins Group

This group contains the **plugin system** implementation and the plugin SDK published to external authors.

| Module | Responsibility | Gradle path |
|--------|----------------|-------------|
| [`api/`](api) | Public plugin API (`SourcePlugin`, `ConfigSchema`, `PluginCategory`) — gradle-module-level publishing | `:plugins:api` |
| [`sdk/`](sdk) | Shadow JAR bundling `:domain`, `:sources:api`, and `:plugins:api` into `com.inkleaf:plugin-sdk` for plugins to compile against | `:plugins:sdk` |
| [`host/`](host) | Plugin discovery and loading: detects TOFU certificates, validates ABI gate, loads `SourcePlugin`s via `PathClassLoader` into `SourceManager` | `:plugins:host` |

## Dependency rules

- `plugins:api` depends only on `:domain`.
- `plugins:sdk` depends on `:domain`, `:sources:api`, and `plugins:api`.
- `plugins:host` depends on `:plugins:api` and Android APIs (for APK discovery).

## Plugin lifecycle

1. An external plugin APK or AAR declares `SourcePlugin` implementation and registers via Android `meta-data`.
2. `@plugins:host` discovers it, validates signature/ABI/zones, and registers the plugin instance into `SourceManager`.
3. Plugins consume `:plugins:sdk` to author sources.

## Adding a new plugin-related module

- New leaf under `plugins/` should be added only if it falls outside the three responsibilities above.
- Otherwise extend an existing module, bump its version, and republish.
- If adding a docset (design docs, threat model, licensing), add under `plugins/docs/`.

See also [parent module README](../README.md) and [ADR-0001](docs/parent-module-groups.md).
