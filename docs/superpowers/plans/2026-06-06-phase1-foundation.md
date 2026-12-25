# Phase 1 · Plan 1/4 — Foundation implementation plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Multi-module Gradle scaffold + pure domain model + both interface seams (`MediaSource`, `Document`, `EinkController`), fully test-driven, without Android dependencies.

**Architecture:** Clean Architecture. The `:domain` module is a pure Kotlin/JVM module without Android/network dependencies — the testable, framework-free core. It defines the models, the use cases and the two load-bearing interface seams that all later plans (MuPDF render, KomgaSource, reader/UI) implement against.

**Tech Stack:** Kotlin/JVM · Gradle KTS + Version-Catalog · JUnit5 · kotlin.test · MockK · Turbine (Flow-Tests) · kotlinx.coroutines.

---

## reference spec
`docs/superpowers/specs/2026-06-06-komga-eink-reader-design.md` — §3 Module, §4 Domain-model, §5 seam A, §6 seam B, §7 sync conflict rule.

## File structure (created in this plan)

```
settings.gradle.kts                  # module-Includes
build.gradle.kts                     # Root, plugin versions
gradle/libs.versions.toml            # Version-Catalog
domain/build.gradle.kts              # kotlin("jvm"), JUnit5
domain/src/main/kotlin/com/komgareader/domain/
  model/ContentType.kt               # COMIC | NOVEL | WEBTOON
  model/ViewerType.kt                # PAGED | WEBTOON | EPUB
  model/SourceKind.kt                # KOMGA | LOCAL | OPDS | PLUGIN
  model/BookFormat.kt                # CBZ | CBR | PDF | EPUB
  model/DownloadState.kt             # REMOTE | DOWNLOADING | LOCAL
  model/Shelf.kt                     # shelf: source bundle + type tag
  model/Series.kt                    # with contentTypeOverride
  model/Book.kt
  model/ReadProgress.kt
  source/MediaSource.kt              # Seam A: MediaSource/Browsable/Syncing + DTOs
  source/SourceId.kt                 # deterministic 64-bit-ID
  source/StubSource.kt               # fallback for a missing source
  source/SourceManager.kt            # reactive id→Source-Map
  render/Document.kt                 # Seam B: render interface
  eink/EinkController.kt             # Seam B: E-Ink device interface
  usecase/ResolveViewerType.kt       # Series+Shelf → ViewerType
  usecase/ResolveProgressConflict.kt # Offline-first conflict rule
domain/src/test/kotlin/com/komgareader/domain/
  source/SourceIdTest.kt
  source/SourceManagerTest.kt
  usecase/ResolveViewerTypeTest.kt
  usecase/ResolveProgressConflictTest.kt
```

---

### Task 0: Gradle multi-module scaffold with `:domain`

**Files:**
- Create: `settings.gradle.kts`
- Create: `build.gradle.kts`
- Create: `gradle/libs.versions.toml`
- Create: `domain/build.gradle.kts`

- [ ] **Step 1: Create the version catalog**

Create `gradle/libs.versions.toml`:

```toml
[versions]
kotlin = "2.0.21"
coroutines = "1.9.0"
junit5 = "5.11.3"
mockk = "1.13.13"
turbine = "1.2.0"

[libraries]
kotlinx-coroutines-core = { module = "org.jetbrains.kotlinx:kotlinx-coroutines-core", version.ref = "coroutines" }
kotlinx-coroutines-test = { module = "org.jetbrains.kotlinx:kotlinx-coroutines-test", version.ref = "coroutines" }
junit-jupiter = { module = "org.junit.jupiter:junit-jupiter", version.ref = "junit5" }
mockk = { module = "io.mockk:mockk", version.ref = "mockk" }
turbine = { module = "app.cash.turbine:turbine", version.ref = "turbine" }

[plugins]
kotlin-jvm = { id = "org.jetbrains.kotlin.jvm", version.ref = "kotlin" }
```

- [ ] **Step 2: Create root build + settings**

Create `settings.gradle.kts`:

```kotlin
pluginManagement {
    repositories { google(); mavenCentral(); gradlePluginPortal() }
}
dependencyResolutionManagement {
    repositories { google(); mavenCentral() }
}
rootProject.name = "komga-reader"
include(":domain")
```

Create `build.gradle.kts`:

```kotlin
plugins {
    alias(libs.plugins.kotlin.jvm) apply false
}
```

- [ ] **Step 3: Create the `:domain` module build**

Create `domain/build.gradle.kts`:

```kotlin
plugins {
    alias(libs.plugins.kotlin.jvm)
}
dependencies {
    implementation(libs.kotlinx.coroutines.core)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.junit.jupiter)
    testImplementation(libs.mockk)
    testImplementation(libs.turbine)
}
tasks.test { useJUnitPlatform() }
kotlin { jvmToolchain(21) }
```

- [ ] **Step 4: Verify the build**

The Gradle wrapper (8.10.2) is already in the repo (`./gradlew`, `gradle/wrapper/`). System JDK is 21 → `jvmToolchain(21)` needs no toolchain download.

Run: `./gradlew :domain:build`
Expected: BUILD SUCCESSFUL (empty module compiles, no tests).

- [ ] **Step 5: Commit**

```bash
git add settings.gradle.kts build.gradle.kts gradle/libs.versions.toml domain/build.gradle.kts gradlew gradlew.bat gradle/wrapper
git commit -m "build: Gradle multi-module scaffold with :domain module"
```

---

### Task 1: Domain enums (value types without logic)

**Files:**
- Create: `domain/src/main/kotlin/com/komgareader/domain/model/ContentType.kt`
- Create: `domain/src/main/kotlin/com/komgareader/domain/model/ViewerType.kt`
- Create: `domain/src/main/kotlin/com/komgareader/domain/model/SourceKind.kt`
- Create: `domain/src/main/kotlin/com/komgareader/domain/model/BookFormat.kt`
- Create: `domain/src/main/kotlin/com/komgareader/domain/model/DownloadState.kt`

- [ ] **Step 1: Create the enums**

Create `ContentType.kt`:

```kotlin
package com.komgareader.domain.model

/** Content type of a shelf/series. Determines the default viewer. */
enum class ContentType { COMIC, NOVEL, WEBTOON }
```

Create `ViewerType.kt`:

```kotlin
package com.komgareader.domain.model

/** Concrete reading mode that the reader loads. */
enum class ViewerType { PAGED, WEBTOON, EPUB }
```

Create `SourceKind.kt`:

```kotlin
package com.komgareader.domain.model

/** Kind of backend source. */
enum class SourceKind { KOMGA, LOCAL, OPDS, PLUGIN }
```

Create `BookFormat.kt`:

```kotlin
package com.komgareader.domain.model

enum class BookFormat { CBZ, CBR, PDF, EPUB }
```

Create `DownloadState.kt`:

```kotlin
package com.komgareader.domain.model

enum class DownloadState { REMOTE, DOWNLOADING, LOCAL }
```

- [ ] **Step 2: Compile**

Run: `./gradlew :domain:compileKotlin`
Expected: BUILD SUCCESSFUL.

- [ ] **Step 3: Commit**

```bash
git add domain/src/main/kotlin/com/komgareader/domain/model/
git commit -m "feat(domain): content/viewer/source enums"
```

---

### Task 2: Data models Shelf, Series, Book, ReadProgress

**Files:**
- Create: `domain/src/main/kotlin/com/komgareader/domain/model/Shelf.kt`
- Create: `domain/src/main/kotlin/com/komgareader/domain/model/Series.kt`
- Create: `domain/src/main/kotlin/com/komgareader/domain/model/Book.kt`
- Create: `domain/src/main/kotlin/com/komgareader/domain/model/ReadProgress.kt`

- [ ] **Step 1: Create the models**

Create `Shelf.kt`:

```kotlin
package com.komgareader.domain.model

/**
 * User-defined shelf. Bundles one or more sources and declares via
 * [contentType] the default viewer for all contained series.
 */
data class Shelf(
    val id: Long,
    val name: String,
    val contentType: ContentType,
    val sourceIds: List<Long>,
)
```

Create `Series.kt`:

```kotlin
package com.komgareader.domain.model

/**
 * A series from a source. [contentTypeOverride] allows overriding the type
 * given by the shelf per series.
 */
data class Series(
    val id: Long,
    val sourceId: Long,
    val remoteId: String,
    val title: String,
    val coverUrl: String? = null,
    val contentTypeOverride: ContentType? = null,
)
```

Create `Book.kt`:

```kotlin
package com.komgareader.domain.model

data class Book(
    val id: Long,
    val sourceId: Long,
    val seriesId: Long,
    val remoteId: String,
    val title: String,
    val format: BookFormat,
    val pageCount: Int,
    val downloadState: DownloadState = DownloadState.REMOTE,
)
```

Create `ReadProgress.kt`:

```kotlin
package com.komgareader.domain.model

/**
 * Reading progress of a book. [dirty] marks a locally changed state not yet
 * pushed to the server. [locator] holds the EPUB position resp. comic page index.
 */
data class ReadProgress(
    val bookId: Long,
    val page: Int,
    val totalPages: Int,
    val completed: Boolean = false,
    val locator: String? = null,
    val dirty: Boolean = false,
    val updatedAt: Long,
)
```

- [ ] **Step 2: Compile**

Run: `./gradlew :domain:compileKotlin`
Expected: BUILD SUCCESSFUL.

- [ ] **Step 3: Commit**

```bash
git add domain/src/main/kotlin/com/komgareader/domain/model/
git commit -m "feat(domain): models Shelf, Series, Book, ReadProgress"
```

---

### Task 3: Deterministic source ID (`SourceId`)

**Files:**
- Create: `domain/src/main/kotlin/com/komgareader/domain/source/SourceId.kt`
- Test: `domain/src/test/kotlin/com/komgareader/domain/source/SourceIdTest.kt`

- [ ] **Step 1: Write the failing test**

Create `SourceIdTest.kt`:

```kotlin
package com.komgareader.domain.source

import com.komgareader.domain.model.SourceKind
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class SourceIdTest {

    @Test
    fun `same input yields the same stable ID`() {
        val a = SourceId.of("My Komga", SourceKind.KOMGA, "https://nas.local:25600")
        val b = SourceId.of("My Komga", SourceKind.KOMGA, "https://nas.local:25600")
        assertEquals(a, b)
    }

    @Test
    fun `different input yields a different ID`() {
        val a = SourceId.of("My Komga", SourceKind.KOMGA, "https://nas.local:25600")
        val b = SourceId.of("My Komga", SourceKind.KOMGA, "https://other.local:25600")
        assertNotEquals(a, b)
    }

    @Test
    fun `ID is never negative (sign bit cleared)`() {
        val id = SourceId.of("x", SourceKind.PLUGIN, "y")
        assertTrue(id >= 0L)
    }

    @Test
    fun `local source has reserved ID 0`() {
        assertEquals(0L, SourceId.LOCAL)
    }
}
```

- [ ] **Step 2: Run the test, check the failure**

Run: `./gradlew :domain:test --tests "com.komgareader.domain.source.SourceIdTest"`
Expected: FAIL (compile error: `SourceId` unknown).

- [ ] **Step 3: Minimal implementation**

Create `SourceId.kt`:

```kotlin
package com.komgareader.domain.source

import com.komgareader.domain.model.SourceKind
import java.security.MessageDigest

/**
 * Generates globally unique, deterministic 64-bit source IDs without a central
 * registry — analogous to Mihon's source ID. This way multiple servers/sources
 * coexist stably. ID 0 is reserved for the local source.
 */
object SourceId {

    const val LOCAL: Long = 0L

    fun of(name: String, kind: SourceKind, config: String): Long {
        val key = "${name.lowercase()}/${kind.name}/$config"
        val digest = MessageDigest.getInstance("SHA-256").digest(key.toByteArray())
        var id = 0L
        for (i in 0 until 8) {
            id = (id shl 8) or (digest[i].toLong() and 0xff)
        }
        return id and Long.MAX_VALUE // clear sign bit → always >= 0
    }
}
```

- [ ] **Step 4: Run the test, check success**

Run: `./gradlew :domain:test --tests "com.komgareader.domain.source.SourceIdTest"`
Expected: PASS (4 tests green).

- [ ] **Step 5: Commit**

```bash
git add domain/src/main/kotlin/com/komgareader/domain/source/SourceId.kt domain/src/test/kotlin/com/komgareader/domain/source/SourceIdTest.kt
git commit -m "feat(domain): deterministic SourceId with reserved LOCAL id"
```

---

### Task 4: Viewer resolution (`ResolveViewerType`)

**Files:**
- Create: `domain/src/main/kotlin/com/komgareader/domain/usecase/ResolveViewerType.kt`
- Test: `domain/src/test/kotlin/com/komgareader/domain/usecase/ResolveViewerTypeTest.kt`

- [ ] **Step 1: Write the failing test**

Create `ResolveViewerTypeTest.kt`:

```kotlin
package com.komgareader.domain.usecase

import com.komgareader.domain.model.ContentType
import com.komgareader.domain.model.Series
import com.komgareader.domain.model.Shelf
import com.komgareader.domain.model.ViewerType
import kotlin.test.Test
import kotlin.test.assertEquals

class ResolveViewerTypeTest {

    private val resolve = ResolveViewerType()
    private val shelf = Shelf(id = 1, name = "R", contentType = ContentType.COMIC, sourceIds = listOf(5))
    private fun series(override: ContentType? = null) =
        Series(id = 9, sourceId = 5, remoteId = "r", title = "T", contentTypeOverride = override)

    @Test
    fun `comic shelf without override yields PAGED`() {
        assertEquals(ViewerType.PAGED, resolve(series(), shelf))
    }

    @Test
    fun `webtoon shelf yields WEBTOON`() {
        val webtoonShelf = shelf.copy(contentType = ContentType.WEBTOON)
        assertEquals(ViewerType.WEBTOON, resolve(series(), webtoonShelf))
    }

    @Test
    fun `novel shelf yields EPUB`() {
        val novelShelf = shelf.copy(contentType = ContentType.NOVEL)
        assertEquals(ViewerType.EPUB, resolve(series(), novelShelf))
    }

    @Test
    fun `series override beats the shelf type`() {
        // comic shelf, but this series is marked as webtoon
        assertEquals(ViewerType.WEBTOON, resolve(series(ContentType.WEBTOON), shelf))
    }
}
```

- [ ] **Step 2: Run the test, check the failure**

Run: `./gradlew :domain:test --tests "com.komgareader.domain.usecase.ResolveViewerTypeTest"`
Expected: FAIL (`ResolveViewerType` unknown).

- [ ] **Step 3: Minimal implementation**

Create `ResolveViewerType.kt`:

```kotlin
package com.komgareader.domain.usecase

import com.komgareader.domain.model.ContentType
import com.komgareader.domain.model.Series
import com.komgareader.domain.model.Shelf
import com.komgareader.domain.model.ViewerType

/**
 * Deterministically determines the reading mode: the series override takes precedence
 * over the shelf type. No auto-detection — the type is always declared explicitly.
 */
class ResolveViewerType {

    operator fun invoke(series: Series, shelf: Shelf): ViewerType =
        when (series.contentTypeOverride ?: shelf.contentType) {
            ContentType.COMIC -> ViewerType.PAGED
            ContentType.WEBTOON -> ViewerType.WEBTOON
            ContentType.NOVEL -> ViewerType.EPUB
        }
}
```

- [ ] **Step 4: Run the test, check success**

Run: `./gradlew :domain:test --tests "com.komgareader.domain.usecase.ResolveViewerTypeTest"`
Expected: PASS (4 tests green).

- [ ] **Step 5: Commit**

```bash
git add domain/src/main/kotlin/com/komgareader/domain/usecase/ResolveViewerType.kt domain/src/test/kotlin/com/komgareader/domain/usecase/ResolveViewerTypeTest.kt
git commit -m "feat(domain): ResolveViewerType (override beats shelf type)"
```

---

### Task 5: Sync conflict rule (`ResolveProgressConflict`)

**Files:**
- Create: `domain/src/main/kotlin/com/komgareader/domain/usecase/ResolveProgressConflict.kt`
- Test: `domain/src/test/kotlin/com/komgareader/domain/usecase/ResolveProgressConflictTest.kt`

- [ ] **Step 1: Write the failing test**

Create `ResolveProgressConflictTest.kt`:

```kotlin
package com.komgareader.domain.usecase

import com.komgareader.domain.model.ReadProgress
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertSame

class ResolveProgressConflictTest {

    private val resolve = ResolveProgressConflict()
    private fun progress(page: Int, updatedAt: Long, dirty: Boolean = false) =
        ReadProgress(bookId = 1, page = page, totalPages = 100, dirty = dirty, updatedAt = updatedAt)

    @Test
    fun `newest state wins — local newer`() {
        val local = progress(page = 50, updatedAt = 2000)
        val remote = progress(page = 30, updatedAt = 1000)
        assertSame(local, resolve(local, remote))
    }

    @Test
    fun `newest state wins — remote newer`() {
        val local = progress(page = 50, updatedAt = 1000)
        val remote = progress(page = 70, updatedAt = 3000)
        assertSame(remote, resolve(local, remote))
    }

    @Test
    fun `missing remote state — local wins`() {
        val local = progress(page = 50, updatedAt = 1000)
        assertSame(local, resolve(local, null))
    }

    @Test
    fun `same timestamp — local state wins`() {
        val local = progress(page = 50, updatedAt = 1000, dirty = true)
        val remote = progress(page = 40, updatedAt = 1000)
        assertSame(local, resolve(local, remote))
    }
}
```

- [ ] **Step 2: Run the test, check the failure**

Run: `./gradlew :domain:test --tests "com.komgareader.domain.usecase.ResolveProgressConflictTest"`
Expected: FAIL (`ResolveProgressConflict` unknown).

- [ ] **Step 3: Minimal implementation**

Create `ResolveProgressConflict.kt`:

```kotlin
package com.komgareader.domain.usecase

import com.komgareader.domain.model.ReadProgress

/**
 * Offline-first conflict rule on sync: the newest state (highest updatedAt)
 * wins. On a tie the local state wins. If the remote state is missing,
 * the local one is kept.
 */
class ResolveProgressConflict {

    operator fun invoke(local: ReadProgress, remote: ReadProgress?): ReadProgress {
        if (remote == null) return local
        return if (remote.updatedAt > local.updatedAt) remote else local
    }
}
```

- [ ] **Step 4: Run the test, check success**

Run: `./gradlew :domain:test --tests "com.komgareader.domain.usecase.ResolveProgressConflictTest"`
Expected: PASS (4 tests green).

- [ ] **Step 5: Commit**

```bash
git add domain/src/main/kotlin/com/komgareader/domain/usecase/ResolveProgressConflict.kt domain/src/test/kotlin/com/komgareader/domain/usecase/ResolveProgressConflictTest.kt
git commit -m "feat(domain): ResolveProgressConflict (newest state wins)"
```

---

### Task 6: Seam A — `MediaSource` interfaces + DTOs

**Files:**
- Create: `domain/src/main/kotlin/com/komgareader/domain/source/MediaSource.kt`

- [ ] **Step 1: Create interfaces + transport types**

Create `MediaSource.kt`:

```kotlin
package com.komgareader.domain.source

import com.komgareader.domain.model.Book
import com.komgareader.domain.model.ReadProgress
import com.komgareader.domain.model.Series
import com.komgareader.domain.model.SourceKind

/** Seam A: every backend source (Komga, local, online plugin) implements this. */
interface MediaSource {
    val id: Long
    val name: String
    val kind: SourceKind
}

/** One page of results with a cursor flag. */
data class PagedResult<T>(val items: List<T>, val hasNextPage: Boolean)

/** Filter for [BrowsableSource.browse]. Grows in later plans. */
data class SourceFilter(val seriesId: String? = null)

/** Reference to a single page (image) of a book. */
data class PageRef(val index: Int, val url: String)

/** Source that can be browsed and read. */
interface BrowsableSource : MediaSource {
    suspend fun browse(page: Int, filter: SourceFilter): PagedResult<Series>
    suspend fun search(query: String, page: Int): PagedResult<Series>
    suspend fun books(seriesRemoteId: String): List<Book>
    suspend fun pages(bookRemoteId: String): List<PageRef>
    /** Returns the raw bytes of a page (stream) or of the book (download). */
    suspend fun openPage(ref: PageRef): ByteArray
}

/** Source that can sync reading progress server-side (e.g. Komga). */
interface SyncingSource : MediaSource {
    suspend fun pushProgress(bookRemoteId: String, progress: ReadProgress)
    suspend fun pullProgress(bookRemoteId: String): ReadProgress?
}
```

- [ ] **Step 2: Compile**

Run: `./gradlew :domain:compileKotlin`
Expected: BUILD SUCCESSFUL.

- [ ] **Step 3: Commit**

```bash
git add domain/src/main/kotlin/com/komgareader/domain/source/MediaSource.kt
git commit -m "feat(domain): Seam A — MediaSource/Browsable/Syncing + DTOs"
```

---

### Task 7: `StubSource` + `SourceManager` (reactive registry)

**Files:**
- Create: `domain/src/main/kotlin/com/komgareader/domain/source/StubSource.kt`
- Create: `domain/src/main/kotlin/com/komgareader/domain/source/SourceManager.kt`
- Test: `domain/src/test/kotlin/com/komgareader/domain/source/SourceManagerTest.kt`

- [ ] **Step 1: Write the failing test**

Create `SourceManagerTest.kt`:

```kotlin
package com.komgareader.domain.source

import com.komgareader.domain.model.SourceKind
import app.cash.turbine.test
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

private class FakeSource(
    override val id: Long,
    override val name: String,
    override val kind: SourceKind = SourceKind.KOMGA,
) : MediaSource

class SourceManagerTest {

    @Test
    fun `get returns the registered source`() {
        val manager = SourceManager()
        val source = FakeSource(id = 42, name = "Komga")
        manager.register(source)
        assertEquals(source, manager.get(42))
    }

    @Test
    fun `get returns null for an unknown source`() {
        val manager = SourceManager()
        assertNull(manager.get(99))
    }

    @Test
    fun `getOrStub returns a stub for a missing source instead of null`() {
        val manager = SourceManager()
        val stub = manager.getOrStub(id = 7, name = "Gone")
        assertTrue(stub is StubSource)
        assertEquals(7, stub.id)
        assertEquals("Gone", stub.name)
    }

    @Test
    fun `sources flow emits after registration`() = runTest {
        val manager = SourceManager()
        manager.sources.test {
            assertEquals(emptyList(), awaitItem())
            manager.register(FakeSource(id = 1, name = "A"))
            assertEquals(listOf(1L), awaitItem().map { it.id })
            cancelAndIgnoreRemainingEvents()
        }
    }
}
```

- [ ] **Step 2: Run the test, check the failure**

Run: `./gradlew :domain:test --tests "com.komgareader.domain.source.SourceManagerTest"`
Expected: FAIL (`StubSource`/`SourceManager` unknown).

- [ ] **Step 3: Implement `StubSource`**

Create `StubSource.kt`:

```kotlin
package com.komgareader.domain.source

import com.komgareader.domain.model.SourceKind

/**
 * Placeholder source for library entries whose real source is (no longer)
 * available (removed server, uninstalled plugin). Keeps title/ID so the
 * library never breaks. Browsing/sync deliberately fail.
 */
data class StubSource(
    override val id: Long,
    override val name: String,
) : MediaSource {
    override val kind: SourceKind = SourceKind.PLUGIN
}
```

- [ ] **Step 4: Implement `SourceManager`**

Create `SourceManager.kt`:

```kotlin
package com.komgareader.domain.source

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update

/**
 * Reactive registry of all active sources (id → source). Library, reader and
 * sync access sources exclusively through this and stay source-agnostic.
 * [getOrStub] guarantees that a missing backend does not break the library.
 */
class SourceManager {

    private val registry = MutableStateFlow<Map<Long, MediaSource>>(emptyMap())

    /** Observable list of all registered sources. */
    val sources: StateFlow<List<MediaSource>> =
        registry
            .map { it.values.toList() }
            .stateIn(
                scope = CoroutineScope(Dispatchers.Unconfined),
                started = SharingStarted.Eagerly,
                initialValue = emptyList(),
            )

    fun register(source: MediaSource) {
        registry.update { it + (source.id to source) }
    }

    fun unregister(id: Long) {
        registry.update { it - id }
    }

    fun get(id: Long): MediaSource? = registry.value[id]

    fun getOrStub(id: Long, name: String): MediaSource =
        registry.value[id] ?: StubSource(id, name)
}
```

- [ ] **Step 5: Run the test, check success**

Run: `./gradlew :domain:test --tests "com.komgareader.domain.source.SourceManagerTest"`
Expected: PASS (4 tests green).

- [ ] **Step 6: Commit**

```bash
git add domain/src/main/kotlin/com/komgareader/domain/source/StubSource.kt domain/src/main/kotlin/com/komgareader/domain/source/SourceManager.kt domain/src/test/kotlin/com/komgareader/domain/source/SourceManagerTest.kt
git commit -m "feat(domain): SourceManager (reactive registry) + StubSource fallback"
```

---

### Task 8: Seam B — `Document` render interface

**Files:**
- Create: `domain/src/main/kotlin/com/komgareader/domain/render/Document.kt`

- [ ] **Step 1: Create interface + value types**

Create `Document.kt`:

```kotlin
package com.komgareader.domain.render

/** pixels dimensions of a page at native resolution. */
data class PageSize(val width: Int, val height: Int)

/**
 * A rendered page image: raw ARGB_8888 pixels + dimensions. Deliberately Android-free
 * (no android.graphics.Bitmap), so the domain module stays pure. The
 * MuPDF wrapper in :render-core (plan 2) fills this and converts to Bitmap.
 */
data class RenderedPage(val width: Int, val height: Int, val pixels: IntArray) {
    override fun equals(other: Any?): Boolean =
        this === other || (other is RenderedPage &&
            width == other.width && height == other.height && pixels.contentEquals(other.pixels))

    override fun hashCode(): Int =
        (width * 31 + height) * 31 + pixels.contentHashCode()
}

/**
 * Seam B: common render abstraction across all formats. MuPDF covers
 * cbz/cbr/pdf and EPUB reflow; an alternative engine (e.g. crengine for
 * EPUB) can later sit behind it without touching reader/UI.
 */
interface Document : AutoCloseable {
    fun pageCount(): Int
    fun pageSize(index: Int): PageSize
    /** Renders page [index] scaled by [zoom], rotated by [rotation]° (0/90/180/270). */
    fun renderPage(index: Int, zoom: Float, rotation: Int): RenderedPage
}

/** Opens a document from raw bytes. Implementation in :render-core (plan 2). */
interface DocumentFactory {
    fun open(bytes: ByteArray): Document
}
```

- [ ] **Step 2: Compile**

Run: `./gradlew :domain:compileKotlin`
Expected: BUILD SUCCESSFUL.

- [ ] **Step 3: Commit**

```bash
git add domain/src/main/kotlin/com/komgareader/domain/render/Document.kt
git commit -m "feat(domain): Seam B — Document render interface (Android-free)"
```

---

### Task 9: Seam B — `EinkController` device interface

**Files:**
- Create: `domain/src/main/kotlin/com/komgareader/domain/eink/EinkController.kt`

- [ ] **Step 1: Interface + types create**

Create `EinkController.kt`:

```kotlin
package com.komgareader.domain.eink

import kotlinx.coroutines.flow.Flow

/** E-Ink refresh mode, by increasing quality / decreasing speed. */
enum class RefreshMode { A2, FAST, PARTIAL, FULL }

/** Rectangle region of a refresh (pixels). */
data class Region(val x: Int, val y: Int, val width: Int, val height: Int)

/** Physical device button. */
enum class HardwareButton { PAGE_NEXT, PAGE_PREV, VOLUME_UP, VOLUME_DOWN }

data class ButtonEvent(val button: HardwareButton)

/** Device capabilities at runtime (Boox vs. generic tablet). */
data class EinkCapabilities(
    val hasEink: Boolean,
    val canColor: Boolean,
    val canInvert: Boolean,
)

/**
 * Seam B (device side): encapsulates E-Ink specifics. The Boox implementation uses
 * the Onyx SDK; on non-Boox a no-op implementation kicks in (standard invalidate,
 * buttons as normal key events), so development/tests run everywhere.
 */
interface EinkController {
    val capabilities: EinkCapabilities
    val buttonEvents: Flow<ButtonEvent>
    fun refresh(region: Region, mode: RefreshMode)
    fun setContrast(level: Int)
    fun setInverted(inverted: Boolean)
}
```

- [ ] **Step 2: Compile**

Run: `./gradlew :domain:compileKotlin`
Expected: BUILD SUCCESSFUL.

- [ ] **Step 3: Commit**

```bash
git add domain/src/main/kotlin/com/komgareader/domain/eink/EinkController.kt
git commit -m "feat(domain): Seam B — EinkController device interface"
```

---

### Task 10: Full test run + plan completion

- [ ] **Step 1: Full module test**

Run: `./gradlew :domain:test`
Expected: BUILD SUCCESSFUL, all tests green (SourceId 4 · ResolveViewerType 4 · ResolveProgressConflict 4 · SourceManager 4 = 16 tests).

- [ ] **Step 2: Full build**

Run: `./gradlew :domain:build`
Expected: BUILD SUCCESSFUL.

- [ ] **Step 3: Completion commit (if open changes)**

```bash
git add -A
git commit -m "chore(domain): foundation plan completed — model + both seam interfaces"
```

---

## Self-review note (author)
- **Spec coverage:** §4 domain model → tasks 1–2; §5 Seam A (MediaSource, deterministic ID, SourceManager+Stub) → tasks 3, 6, 7; §6 Seam B (Document, EinkController) → tasks 8, 9; §6 viewer resolution → task 4; §7 sync conflict rule → task 5. i18n/theme/UI/MuPDF/KomgaSource are **deliberately** in plans 2–4 (see roadmap), not in this plan.
- **Deliberately deferred:** `BrowsableSource.openPage` returns `ByteArray` here (simplest testable form); streaming/range optimization comes with KomgaSource (plan 3). The reader `Viewer` interface lives in the `:app` module (plan 4), not in domain.
- **Type consistency:** `ContentType`/`ViewerType`/`SourceKind`/`BookFormat`/`DownloadState` used uniformly; `MediaSource.id: Long` matches `SourceId`/`SourceManager`/`StubSource`.
