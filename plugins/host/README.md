# Module: plugins/host

**Gradle path:** `:plugins:host`
**Android Library**
**Namespace:** `com.inkleaf.plugin.host`

Plugin discovery and runtime loading layer. Discovers signed APK plugins, validates their ABI/TOFU/zone capabilities, and registers `SourcePlugin` instances with the `SourceManager`.

## What it provides

- `PluginHost` – singleton service locating and loading plugins.
- `DiscoveredPlugin` / `DiscoveredDataPlugin` models – parsed plugin manifest instances.
- ABI gate (`AbiGate`) – validates native libraries for the device ABI.
- TOFU certificate pinning for plugin signatures.
- `PathClassLoader` strategy to isolate plugin code from the host.

## Dependencies

- `:plugins:api` (contracts)
- Android platform (APK parsing, PackageManager, certificate pinning)

## Key classes/packages

- `com.inkleaf.plugin.host.PluginHost` (entry point: `scan()` / `load()`)
- `com.inkleaf.plugin.host.PluginSignature` (simple public-key pinning)
- `com.inkleaf.plugin.host.DataPluginManifest` / `DiscoveredDataPlugin` – manifest and parsed data.
- `AbiGate` – validation for `libfoo.so` vs device ABI.
- `PluginConfigHash` – stable hash for plugin configuration.

## Build/manifest

- Standard Android `build.gradle.kts` library.
- Declares no components; registers not exported.

## Usage

- Invoked at app start (via `contentProvider` or `Application.onCreate` hook) to scan for plugins.
- On plugin install, re-scan and register if validated.

See also: parent [plugins/README.md](../../plugins/README.md).
