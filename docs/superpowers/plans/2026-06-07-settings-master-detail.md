# Settings Master-Detail + Search-Highlight Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Switch settings from tile landing + drill-in pages to adaptive master-detail (tablet/E-Ink) resp. accordion (phone), with search highlight down to the individual setting.

**Architecture:** A section registry (data + `@Composable content(query)`) replaces 6 NavHost pages. A `SettingsScreen` host picks between master-detail and accordion via `BoxWithConstraints`. Pure, tested search functions (`matchRanges`/`sectionMatches`) drive filter + auto-jump; a `HighlightText` composable marks hits monochrome (bold + `outlineVariant` background).

**Tech Stack:** Kotlin, Jetpack Compose (Material3), Hilt (`hiltViewModel`), JUnit (pure unit tests). `app` module. No domain/source/data change.

---

## File Structure

- Create `app/src/main/kotlin/com/komgareader/app/ui/settings/SettingsSearch.kt` — pure: `matchRanges`, `sectionMatches`.
- Create `app/src/test/kotlin/com/komgareader/app/ui/settings/SettingsSearchTest.kt` — unit tests.
- Create `app/src/main/kotlin/com/komgareader/app/ui/components/HighlightText.kt` — `HighlightText`.
- Modify `app/src/main/kotlin/com/komgareader/app/ui/components/EinkComponents.kt` — `ChoiceRow` gets optional `query`.
- Create `app/src/main/kotlin/com/komgareader/app/ui/settings/SettingsContent.kt` — the 6 content composables + `SettingsSectionId`.
- Create `app/src/main/kotlin/com/komgareader/app/ui/settings/SettingsSections.kt` — `SettingsSection`, `buildSettingsSections`.
- Create `app/src/main/kotlin/com/komgareader/app/ui/settings/SettingsScreen.kt` — host (`BoxWithConstraints`, sizing, sidebar, master-detail, accordion).
- Modify `app/src/main/kotlin/com/komgareader/app/ui/home/HomeScreen.kt` — `SettingsScreen` instead of landing, live query on the settings tab, adaptive search width, `onOpenSettingsPage` removed.
- Modify `app/src/main/kotlin/com/komgareader/app/MainActivity.kt` — remove 6 settings routes + `settingsRoute` + `onOpenSettingsPage`.
- Delete `SettingsLandingScreen.kt`, `ConnectionSettingsScreen.kt`, `AppearanceSettingsScreen.kt`, `ReaderSettingsScreen.kt`, `DownloadsSettingsScreen.kt`, `LanguageSettingsScreen.kt`, `AboutScreen.kt`.
- Modify `.claude/skills/komga-eink-ui/SKILL.md` — "Settings architecture" section.

---

## Task 1: Pure search functions (matchRanges, sectionMatches)

**Files:**
- Create: `app/src/main/kotlin/com/komgareader/app/ui/settings/SettingsSearch.kt`
- Test: `app/src/test/kotlin/com/komgareader/app/ui/settings/SettingsSearchTest.kt`

- [ ] **Step 1: Write the failing test**

```kotlin
package com.komgareader.app.ui.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsSearchTest {

    @Test fun `matchRanges returns empty when no occurrence`() {
        assertEquals(emptyList<IntRange>(), matchRanges("Hello world", "xyz"))
    }

    @Test fun `matchRanges finds single occurrence`() {
        assertEquals(listOf(6..10), matchRanges("Hello world", "world"))
    }

    @Test fun `matchRanges finds multiple occurrences`() {
        assertEquals(listOf(0..1, 5..6), matchRanges("abxxxab", "ab"))
    }

    @Test fun `matchRanges is case insensitive`() {
        assertEquals(listOf(0..3), matchRanges("Dark", "dark"))
    }

    @Test fun `matchRanges blank query returns empty`() {
        assertEquals(emptyList<IntRange>(), matchRanges("Hello", ""))
        assertEquals(emptyList<IntRange>(), matchRanges("Hello", "   "))
    }

    @Test fun `matchRanges query longer than text returns empty`() {
        assertEquals(emptyList<IntRange>(), matchRanges("ab", "abc"))
    }

    @Test fun `sectionMatches true when a term contains query`() {
        assertTrue(sectionMatches(listOf("Appearance", "Theme Light Dark"), "dark"))
    }

    @Test fun `sectionMatches false when no term contains query`() {
        assertFalse(sectionMatches(listOf("Language", "Deutsch English"), "theme"))
    }

    @Test fun `sectionMatches blank query is false`() {
        assertFalse(sectionMatches(listOf("Anything"), "  "))
    }
}
```

- [ ] **Step 2: Run test to verify it fails**

Run: `./gradlew :app:testDebugUnitTest --tests 'com.komgareader.app.ui.settings.SettingsSearchTest'`
Expected: FAIL — `matchRanges`/`sectionMatches` unresolved reference.

- [ ] **Step 3: Write minimal implementation**

```kotlin
package com.komgareader.app.ui.settings

/**
 * All occurrences of [query] in [text], case-insensitive, as inclusive IntRanges.
 * Empty/blank [query] or no hit → empty list. Pure function (testable).
 */
fun matchRanges(text: String, query: String): List<IntRange> {
    val needle = query.trim()
    if (needle.isEmpty() || needle.length > text.length) return emptyList()
    val haystack = text.lowercase()
    val lowered = needle.lowercase()
    val ranges = mutableListOf<IntRange>()
    var from = haystack.indexOf(lowered)
    while (from >= 0) {
        ranges += from..(from + lowered.length - 1)
        from = haystack.indexOf(lowered, from + lowered.length)
    }
    return ranges
}

/** A section matches when any term contains the (trimmed) [query]. Blank → false. */
fun sectionMatches(searchTerms: List<String>, query: String): Boolean {
    val needle = query.trim()
    if (needle.isEmpty()) return false
    return searchTerms.any { it.contains(needle, ignoreCase = true) }
}
```

- [ ] **Step 4: Run test to verify it passes**

Run: `./gradlew :app:testDebugUnitTest --tests 'com.komgareader.app.ui.settings.SettingsSearchTest'`
Expected: PASS (9 tests).

- [ ] **Step 5: Commit**

```bash
git add app/src/main/kotlin/com/komgareader/app/ui/settings/SettingsSearch.kt app/src/test/kotlin/com/komgareader/app/ui/settings/SettingsSearchTest.kt
git commit -m "feat(settings): pure matchRanges + sectionMatches with tests"
```

---

## Task 2: HighlightText composable + ChoiceRow query

**Files:**
- Create: `app/src/main/kotlin/com/komgareader/app/ui/components/HighlightText.kt`
- Modify: `app/src/main/kotlin/com/komgareader/app/ui/components/EinkComponents.kt` (`ChoiceRow`)

- [ ] **Step 1: Create HighlightText**

```kotlin
package com.komgareader.app.ui.components

import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.graphics.Color
import com.komgareader.app.ui.settings.matchRanges

/**
 * Text that marks the hits of [query]: bold + `outlineVariant` background —
 * monochrome, E-Ink-conform (no accent color). No hits = normal text.
 */
@Composable
fun HighlightText(
    text: String,
    query: String,
    style: TextStyle,
    modifier: Modifier = Modifier,
    color: Color = LocalContentColor.current,
) {
    val ranges = matchRanges(text, query)
    if (ranges.isEmpty()) {
        Text(text, modifier = modifier, style = style, color = color)
        return
    }
    val markBg = MaterialTheme.colorScheme.outlineVariant
    val annotated: AnnotatedString = buildAnnotatedString {
        append(text)
        ranges.forEach { r ->
            addStyle(SpanStyle(fontWeight = FontWeight.Bold, background = markBg), r.first, r.last + 1)
        }
    }
    Text(annotated, modifier = modifier, style = style, color = color)
}
```

- [ ] **Step 2: Add optional `query` to ChoiceRow**

In `EinkComponents.kt`, change `ChoiceRow` so the label gets highlighted. Replace the existing `ChoiceRow` function (currently lines ~112-136) with:

```kotlin
@Composable
fun ChoiceRow(
    label: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    query: String = "",
    onSelect: () -> Unit,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .selectable(selected = selected, onClick = onSelect)
            .padding(vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        HighlightText(
            text = label,
            query = query,
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.weight(1f),
        )
        if (selected) {
            Icon(
                Icons.Outlined.Check,
                contentDescription = null,
                modifier = Modifier.size(22.dp),
                tint = MaterialTheme.colorScheme.onSurface,
            )
        }
    }
}
```

(`HighlightText` is in the same `ui.components` package → no import needed.)

- [ ] **Step 3: Build to verify it compiles**

Run: `./gradlew :app:compileDebugKotlin`
Expected: BUILD SUCCESSFUL. Existing `ChoiceRow(label, selected) { … }` callers stay valid (new param has a default).

- [ ] **Step 4: Commit**

```bash
git add app/src/main/kotlin/com/komgareader/app/ui/components/HighlightText.kt app/src/main/kotlin/com/komgareader/app/ui/components/EinkComponents.kt
git commit -m "feat(settings): HighlightText + ChoiceRow query highlight"
```

---

## Task 3: Content composables (extraction from the 6 screens)

**Files:**
- Create: `app/src/main/kotlin/com/komgareader/app/ui/settings/SettingsContent.kt`

Contains `SettingsSectionId` and the 6 content composables (bodies of the old screens without `SubPageScaffold`, helper/section texts via `HighlightText`). The old screen files are only deleted in Task 7.

- [ ] **Step 1: Create SettingsContent.kt**

```kotlin
package com.komgareader.app.ui.settings

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.autofill.AutofillNode
import androidx.compose.ui.autofill.AutofillType
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalAutofill
import androidx.compose.ui.platform.LocalAutofillTree
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.komgareader.app.BuildConfig
import com.komgareader.app.i18n.Language
import com.komgareader.app.i18n.LocalStrings
import com.komgareader.app.ui.components.ChoiceRow
import com.komgareader.app.ui.components.HighlightText
import com.komgareader.app.ui.components.SectionHeader
import com.komgareader.app.ui.components.StepperRow
import com.komgareader.app.ui.theme.EinkTokens
import com.komgareader.app.ui.theme.ThemeMode
import com.komgareader.domain.model.DisplayMode

/** The individual settings sections. Order = sidebar/accordion order. */
enum class SettingsSectionId { CONNECTION, APPEARANCE, READER, DOWNLOADS, LANGUAGE, ABOUT }

/** Step size and bounds of the webtoon overlap (in percent). */
private const val OVERLAP_STEP = 5
private const val OVERLAP_MIN = 0
private const val OVERLAP_MAX = 50

@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun ConnectionSettingsContent(viewModel: SettingsViewModel, query: String) {
    val s = LocalStrings.current
    val server by viewModel.server.collectAsState()

    var nameInput by remember { mutableStateOf("") }
    var urlInput by remember { mutableStateOf("") }
    var apiKeyInput by remember { mutableStateOf("") }
    var usernameInput by remember { mutableStateOf("") }
    var passwordInput by remember { mutableStateOf("") }

    Column(verticalArrangement = Arrangement.spacedBy(EinkTokens.sectionGap)) {
        val statusText = if (server != null) "${s.connected}: ${server!!.name}" else s.notConnected
        HighlightText(statusText, query, MaterialTheme.typography.bodyLarge)

        OutlinedTextField(
            value = nameInput,
            onValueChange = { nameInput = it },
            label = { Text(s.serverDisplayName) },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
        )
        OutlinedTextField(
            value = urlInput,
            onValueChange = { urlInput = it },
            label = { Text(s.serverUrl) },
            placeholder = { Text(s.serverUrlHint) },
            supportingText = { Text(s.serverUrlHelper) },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
        )
        OutlinedTextField(
            value = apiKeyInput,
            onValueChange = { apiKeyInput = it },
            label = { Text(s.serverApiKeyOptional) },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
        )

        HorizontalDivider()
        Text(
            text = s.orSeparator,
            style = MaterialTheme.typography.labelMedium,
            modifier = Modifier.align(Alignment.CenterHorizontally),
        )
        HorizontalDivider()

        val autofill = LocalAutofill.current
        val autofillTree = LocalAutofillTree.current

        val usernameNode = remember {
            AutofillNode(autofillTypes = listOf(AutofillType.Username), onFill = { usernameInput = it })
        }
        autofillTree += usernameNode
        OutlinedTextField(
            value = usernameInput,
            onValueChange = { usernameInput = it },
            label = { Text(s.serverUsername) },
            modifier = Modifier
                .fillMaxWidth()
                .onGloballyPositioned { usernameNode.boundingBox = it.boundsInWindow() }
                .onFocusChanged { focus ->
                    autofill?.run {
                        if (focus.isFocused) requestAutofillForNode(usernameNode)
                        else cancelAutofillForNode(usernameNode)
                    }
                },
            singleLine = true,
        )

        val passwordNode = remember {
            AutofillNode(autofillTypes = listOf(AutofillType.Password), onFill = { passwordInput = it })
        }
        autofillTree += passwordNode
        OutlinedTextField(
            value = passwordInput,
            onValueChange = { passwordInput = it },
            label = { Text(s.serverPassword) },
            modifier = Modifier
                .fillMaxWidth()
                .onGloballyPositioned { passwordNode.boundingBox = it.boundsInWindow() }
                .onFocusChanged { focus ->
                    autofill?.run {
                        if (focus.isFocused) requestAutofillForNode(passwordNode)
                        else cancelAutofillForNode(passwordNode)
                    }
                },
            singleLine = true,
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
        )
        Row {
            Button(onClick = {
                viewModel.saveServer(nameInput, urlInput, apiKeyInput, usernameInput, passwordInput)
                nameInput = ""; urlInput = ""; apiKeyInput = ""; usernameInput = ""; passwordInput = ""
            }) { Text(s.connect) }
            if (server != null) {
                Spacer(Modifier.width(8.dp))
                OutlinedButton(onClick = { viewModel.disconnect() }) { Text(s.disconnect) }
            }
        }
    }
}

@Composable
fun AppearanceSettingsContent(viewModel: SettingsViewModel, query: String) {
    val s = LocalStrings.current
    val themeModeStr by viewModel.themeMode.collectAsState()
    val themeMode = runCatching { ThemeMode.valueOf(themeModeStr) }.getOrDefault(ThemeMode.SYSTEM)

    Column {
        SectionHeader(s.settingsTheme)
        ThemeMode.entries.forEach { mode ->
            val label = when (mode) {
                ThemeMode.LIGHT -> s.themeLight
                ThemeMode.DARK -> s.themeDark
                ThemeMode.SYSTEM -> s.themeSystem
            }
            ChoiceRow(label, selected = mode == themeMode, query = query) { viewModel.setTheme(mode.name) }
        }
    }
}

@Composable
fun ReaderSettingsContent(viewModel: SettingsViewModel, query: String) {
    val s = LocalStrings.current
    val displayModeStr by viewModel.displayMode.collectAsState()
    val displayMode = runCatching { DisplayMode.valueOf(displayModeStr) }.getOrDefault(DisplayMode.EINK)
    val overlap by viewModel.webtoonOverlapPercent.collectAsState()

    Column(verticalArrangement = Arrangement.spacedBy(EinkTokens.sectionGap)) {
        Column {
            SectionHeader(s.settingsWebtoon)
            HighlightText(
                s.webtoonOverlapHelper, query, MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(bottom = 4.dp),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            StepperRow(
                label = s.webtoonOverlap,
                value = overlap,
                canDecrement = overlap > OVERLAP_MIN,
                canIncrement = overlap < OVERLAP_MAX,
                onDecrement = { viewModel.setWebtoonOverlap(overlap - OVERLAP_STEP) },
                onIncrement = { viewModel.setWebtoonOverlap(overlap + OVERLAP_STEP) },
                display = { "$it %" },
            )
        }
        Column {
            SectionHeader(s.settingsDisplayMode)
            HighlightText(
                s.displayModeHelper, query, MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(bottom = 4.dp),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            DisplayMode.entries.forEach { dm ->
                val label = when (dm) {
                    DisplayMode.EINK -> s.displayEink
                    DisplayMode.SMARTPHONE -> s.displaySmartphone
                }
                ChoiceRow(label, selected = dm == displayMode, query = query) { viewModel.setDisplayMode(dm.name) }
            }
        }
    }
}

@Composable
fun DownloadsSettingsContent(viewModel: SettingsViewModel, query: String) {
    val s = LocalStrings.current
    val ctx = LocalContext.current
    val downloadDir by viewModel.downloadDir.collectAsState()

    val folderPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree(),
    ) { uri: Uri? ->
        if (uri != null) {
            ctx.contentResolver.takePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
            )
            viewModel.setDownloadDir(uri.toString())
        }
    }

    Column {
        SectionHeader(s.downloadFolder)
        val folderLabel = downloadDir?.let { dir ->
            runCatching { Uri.parse(dir).lastPathSegment ?: dir }.getOrElse { dir }
        } ?: s.defaultFolder
        HighlightText(
            folderLabel, query, MaterialTheme.typography.bodyMedium,
            modifier = Modifier.padding(bottom = 12.dp),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row {
            Button(onClick = { folderPicker.launch(null) }) { Text(s.chooseFolder) }
            if (downloadDir != null) {
                Spacer(Modifier.width(8.dp))
                OutlinedButton(onClick = { viewModel.setDownloadDir(null) }) { Text(s.resetFolder) }
            }
        }
    }
}

@Composable
fun LanguageSettingsContent(viewModel: SettingsViewModel, query: String) {
    val languageStr by viewModel.language.collectAsState()
    Column {
        Language.entries.forEach { lang ->
            val label = when (lang) {
                Language.DE -> "Deutsch"
                Language.EN -> "English"
            }
            ChoiceRow(label, selected = lang.code == languageStr, query = query) { viewModel.setLanguage(lang.code) }
        }
    }
}

@Composable
fun AboutContent(query: String) {
    val s = LocalStrings.current
    Column(verticalArrangement = Arrangement.spacedBy(EinkTokens.sectionGap)) {
        Column {
            HighlightText(s.appName, query, MaterialTheme.typography.titleLarge)
            HighlightText(
                s.aboutDevice, query, MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Row(Modifier.fillMaxWidth()) {
            Text("${s.versionLabel}: ", style = MaterialTheme.typography.bodyMedium)
            HighlightText(BuildConfig.VERSION_NAME, query, MaterialTheme.typography.bodyMedium)
        }
    }
}
```

- [ ] **Step 2: Build to verify it compiles**

Run: `./gradlew :app:compileDebugKotlin`
Expected: BUILD SUCCESSFUL (old screens still exist, keep compiling).

- [ ] **Step 3: Commit**

```bash
git add app/src/main/kotlin/com/komgareader/app/ui/settings/SettingsContent.kt
git commit -m "feat(settings): content composables extracted from screens"
```

---

## Task 4: Section registry (SettingsSection, buildSettingsSections)

**Files:**
- Create: `app/src/main/kotlin/com/komgareader/app/ui/settings/SettingsSections.kt`

- [ ] **Step 1: Create SettingsSections.kt**

```kotlin
package com.komgareader.app.ui.settings

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ChromeReaderMode
import androidx.compose.material.icons.outlined.Cloud
import androidx.compose.material.icons.outlined.Contrast
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Language
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.vector.ImageVector
import com.komgareader.app.BuildConfig
import com.komgareader.app.i18n.Strings

/** A settings section: metadata + search terms + its content. */
data class SettingsSection(
    val id: SettingsSectionId,
    val icon: ImageVector,
    val title: String,
    val searchTerms: List<String>,
    val content: @Composable (query: String) -> Unit,
)

/**
 * Builds the section list (order = UI order). [searchTerms] are localized
 * strings (title + row labels + helpers) — basis for the filter + "why found".
 */
@Composable
fun buildSettingsSections(s: Strings, viewModel: SettingsViewModel): List<SettingsSection> = listOf(
    SettingsSection(
        id = SettingsSectionId.CONNECTION,
        icon = Icons.Outlined.Cloud,
        title = s.settingsConnection,
        searchTerms = listOf(
            s.settingsConnection, s.settingsServer, s.serverDisplayName, s.serverUrl, s.serverUrlHelper,
            s.serverApiKeyOptional, s.serverUsername, s.serverPassword, s.connect, s.disconnect,
        ),
        content = { q -> ConnectionSettingsContent(viewModel, q) },
    ),
    SettingsSection(
        id = SettingsSectionId.APPEARANCE,
        icon = Icons.Outlined.Contrast,
        title = s.settingsAppearance,
        searchTerms = listOf(s.settingsAppearance, s.settingsTheme, s.themeLight, s.themeDark, s.themeSystem),
        content = { q -> AppearanceSettingsContent(viewModel, q) },
    ),
    SettingsSection(
        id = SettingsSectionId.READER,
        icon = Icons.Outlined.ChromeReaderMode,
        title = s.settingsReader,
        searchTerms = listOf(
            s.settingsReader, s.settingsWebtoon, s.webtoonOverlap, s.webtoonOverlapHelper,
            s.settingsDisplayMode, s.displayModeHelper, s.displayEink, s.displaySmartphone,
        ),
        content = { q -> ReaderSettingsContent(viewModel, q) },
    ),
    SettingsSection(
        id = SettingsSectionId.DOWNLOADS,
        icon = Icons.Outlined.Download,
        title = s.settingsDownloads,
        searchTerms = listOf(s.settingsDownloads, s.downloadFolder, s.chooseFolder, s.resetFolder, s.defaultFolder),
        content = { q -> DownloadsSettingsContent(viewModel, q) },
    ),
    SettingsSection(
        id = SettingsSectionId.LANGUAGE,
        icon = Icons.Outlined.Language,
        title = s.settingsLanguage,
        searchTerms = listOf(s.settingsLanguage, "Deutsch", "English"),
        content = { q -> LanguageSettingsContent(viewModel, q) },
    ),
    SettingsSection(
        id = SettingsSectionId.ABOUT,
        icon = Icons.Outlined.Info,
        title = s.settingsAbout,
        searchTerms = listOf(s.settingsAbout, s.appName, s.aboutDevice, s.versionLabel, BuildConfig.VERSION_NAME),
        content = { q -> AboutContent(q) },
    ),
)
```

- [ ] **Step 2: Verify Strings keys exist**

Run: `grep -E 'val (settingsServer|serverDisplayName|resetFolder|settingsTheme) ' app/src/main/kotlin/com/komgareader/app/i18n/Strings.kt`
Expected: all four keys found. If a key in the listing does not exist, check `Strings.kt` and use the real name (do not create new keys). Known existing keys per the current code: `settingsConnection, settingsServer, serverUrl, serverUrlHelper, serverApiKeyOptional, serverUsername, serverPassword, connect, disconnect, settingsAppearance, settingsTheme, themeLight, themeDark, themeSystem, settingsReader, settingsWebtoon, webtoonOverlap, webtoonOverlapHelper, settingsDisplayMode, displayModeHelper, displayEink, displaySmartphone, settingsDownloads, downloadFolder, chooseFolder, resetFolder, defaultFolder, settingsLanguage, settingsAbout, appName, aboutDevice, versionLabel, serverDisplayName`.

- [ ] **Step 3: Build to verify it compiles**

Run: `./gradlew :app:compileDebugKotlin`
Expected: BUILD SUCCESSFUL.

- [ ] **Step 4: Commit**

```bash
git add app/src/main/kotlin/com/komgareader/app/ui/settings/SettingsSections.kt
git commit -m "feat(settings): section registry with search terms"
```

---

## Task 5: SettingsScreen host (sizing, sidebar, master-detail, accordion)

**Files:**
- Create: `app/src/main/kotlin/com/komgareader/app/ui/settings/SettingsScreen.kt`

- [ ] **Step 1: Create SettingsScreen.kt**

```kotlin
package com.komgareader.app.ui.settings

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import com.komgareader.app.i18n.LocalStrings
import com.komgareader.app.ui.components.HighlightText
import com.komgareader.app.ui.theme.EinkTokens

/** Size class depending on the available width — no magic dp scattered around. */
private data class SettingsSizing(
    val sidebarWidth: Dp,
    val iconSize: Dp,
    val labelSize: TextUnit,
    val contentPadding: Dp,
)

private val SizingMedium = SettingsSizing(220.dp, 28.dp, 16.sp, EinkTokens.screenPadding)
private val SizingExpanded = SettingsSizing(280.dp, 32.dp, 20.sp, 24.dp)

/**
 * Adaptive settings host. < 600 dp → accordion (phone), otherwise master-detail
 * (tablet/E-Ink), larger from 900 dp. [query] (live) filters to hit sections,
 * auto-jumps to the first and marks hits (see HighlightText).
 */
@Composable
fun SettingsScreen(
    query: String,
    modifier: Modifier = Modifier,
    viewModel: SettingsViewModel = hiltViewModel(),
) {
    val s = LocalStrings.current
    val sections = buildSettingsSections(s, viewModel)
    val visible = if (query.isBlank()) sections else sections.filter { sectionMatches(it.searchTerms, query) }

    BoxWithConstraints(modifier.fillMaxSize()) {
        if (visible.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(s.searchNoResults, textAlign = TextAlign.Center, modifier = Modifier.padding(32.dp))
            }
            return@BoxWithConstraints
        }
        if (maxWidth < 600.dp) {
            SettingsAccordion(visible, query, SizingMedium)
        } else {
            val sizing = if (maxWidth >= 900.dp) SizingExpanded else SizingMedium
            SettingsMasterDetail(visible, query, sizing)
        }
    }
}

@Composable
private fun SettingsMasterDetail(visible: List<SettingsSection>, query: String, sizing: SettingsSizing) {
    var selectedId by rememberSaveable { mutableStateOf(visible.first().id) }
    // Auto-jump: if the selection is filtered out, switch to the first visible one.
    LaunchedEffect(visible) {
        if (visible.none { it.id == selectedId }) selectedId = visible.first().id
    }
    val selected = visible.firstOrNull { it.id == selectedId } ?: visible.first()

    Row(Modifier.fillMaxSize()) {
        SettingsSidebar(
            visible = visible,
            selectedId = selectedId,
            query = query,
            sizing = sizing,
            onSelect = { selectedId = it },
            modifier = Modifier.width(sizing.sidebarWidth).fillMaxHeight(),
        )
        Box(
            Modifier
                .weight(1f)
                .fillMaxHeight()
                .verticalScroll(rememberScrollState())
                .padding(sizing.contentPadding),
        ) {
            selected.content(query)
        }
    }
}

@Composable
private fun SettingsSidebar(
    visible: List<SettingsSection>,
    selectedId: SettingsSectionId,
    query: String,
    sizing: SettingsSizing,
    onSelect: (SettingsSectionId) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier
            .border(EinkTokens.hairline, MaterialTheme.colorScheme.outlineVariant)
            .verticalScroll(rememberScrollState()),
    ) {
        visible.forEach { section ->
            val active = section.id == selectedId
            Row(
                Modifier
                    .fillMaxWidth()
                    .clickable { onSelect(section.id) }
                    .padding(horizontal = 12.dp, vertical = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // Active: black accent bar on the left (E-Ink bottom-bar language, vertical).
                Box(
                    Modifier
                        .width(3.dp)
                        .size(width = 3.dp, height = sizing.iconSize)
                        .background(if (active) MaterialTheme.colorScheme.onSurface else androidx.compose.ui.graphics.Color.Transparent),
                )
                Spacer(Modifier.width(10.dp))
                Icon(
                    section.icon,
                    contentDescription = null,
                    modifier = Modifier.size(sizing.iconSize),
                    tint = MaterialTheme.colorScheme.onSurface,
                )
                Spacer(Modifier.width(12.dp))
                HighlightText(
                    text = section.title,
                    query = query,
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontSize = sizing.labelSize,
                        fontWeight = if (active) FontWeight.Bold else FontWeight.Normal,
                    ),
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun SettingsAccordion(visible: List<SettingsSection>, query: String, sizing: SettingsSizing) {
    // With an active search, all hit sections are expanded; otherwise only the manually opened one (null = all closed).
    var openId by rememberSaveable { mutableStateOf<SettingsSectionId?>(visible.first().id) }
    val searching = query.isNotBlank()

    LazyColumn(
        Modifier.fillMaxSize().padding(EinkTokens.screenPadding),
        verticalArrangement = Arrangement.spacedBy(EinkTokens.tileGap),
    ) {
        items(visible, key = { it.id }) { section ->
            val expanded = searching || section.id == openId
            Column(
                Modifier
                    .fillMaxWidth()
                    .border(
                        EinkTokens.hairline,
                        MaterialTheme.colorScheme.outlineVariant,
                        RoundedCornerShape(EinkTokens.tileRadius),
                    ),
            ) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clickable(enabled = !searching) { openId = if (openId == section.id) null else section.id }
                        .padding(horizontal = 16.dp, vertical = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        section.icon,
                        contentDescription = null,
                        modifier = Modifier.size(sizing.iconSize),
                        tint = MaterialTheme.colorScheme.onSurface,
                    )
                    Spacer(Modifier.width(12.dp))
                    HighlightText(
                        text = section.title,
                        query = query,
                        style = MaterialTheme.typography.titleMedium.copy(fontSize = sizing.labelSize),
                        modifier = Modifier.weight(1f),
                    )
                    Icon(
                        if (expanded) Icons.Outlined.KeyboardArrowDown else Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                AnimatedVisibility(visible = expanded) {
                    Box(Modifier.padding(horizontal = 16.dp).padding(bottom = 16.dp)) {
                        section.content(query)
                    }
                }
            }
        }
    }
}
```

- [ ] **Step 2: Build to verify it compiles**

Run: `./gradlew :app:compileDebugKotlin`
Expected: BUILD SUCCESSFUL.

- [ ] **Step 3: Commit**

```bash
git add app/src/main/kotlin/com/komgareader/app/ui/settings/SettingsScreen.kt
git commit -m "feat(settings): adaptive master-detail/accordion host"
```

---

## Task 6: HomeScreen integration (live query, adaptive search width)

**Files:**
- Modify: `app/src/main/kotlin/com/komgareader/app/ui/home/HomeScreen.kt`

- [ ] **Step 1: Switch the settings tab to SettingsScreen + live query**

In `HomeScreen.kt`:

a) Replace import: `import com.komgareader.app.ui.settings.SettingsLandingScreen` → `import com.komgareader.app.ui.settings.SettingsScreen`. Remove the now-unused `import com.komgareader.app.ui.settings.SettingsPage`.

b) Remove the parameter `onOpenSettingsPage: (SettingsPage) -> Unit` from the `HomeScreen` signature.

c) In the `when (selected)` block (currently line ~135), replace the `else` line:

```kotlin
                else -> SettingsScreen(query = if (onSettingsTab) query else submitted)
```

(On the settings tab, live `query` → highlight while typing; `submitted` stays for media.)

- [ ] **Step 2: Adaptive search width**

Replace the fixed `Modifier.width(360.dp)` of the `EinkSearchBar` (line ~97) with a capped width, so it does not overflow on narrow screens:

```kotlin
                            modifier = Modifier.fillMaxWidth(0.6f).widthIn(max = 360.dp),
```

Add import: `import androidx.compose.foundation.layout.widthIn`.

- [ ] **Step 3: Build to verify it compiles**

Run: `./gradlew :app:compileDebugKotlin`
Expected: FAIL — `MainActivity` still calls `HomeScreen(onOpenSettingsPage = …)`. Fixed in Task 7. (If built alone: expected error only in MainActivity.)

- [ ] **Step 4: Commit**

```bash
git add app/src/main/kotlin/com/komgareader/app/ui/home/HomeScreen.kt
git commit -m "feat(settings): HomeScreen uses SettingsScreen + live search"
```

---

## Task 7: Clean up MainActivity + delete old screens

**Files:**
- Modify: `app/src/main/kotlin/com/komgareader/app/MainActivity.kt`
- Delete: `SettingsLandingScreen.kt`, `ConnectionSettingsScreen.kt`, `AppearanceSettingsScreen.kt`, `ReaderSettingsScreen.kt`, `DownloadsSettingsScreen.kt`, `LanguageSettingsScreen.kt`, `AboutScreen.kt`

- [ ] **Step 1: Slim down the HomeScreen call**

In `MainActivity.kt`, `composable("home")` (lines ~96-102), remove the `onOpenSettingsPage` parameter:

```kotlin
                        composable("home") {
                            HomeScreen(
                                onOpenSeries = { seriesId -> nav.navigate("series/$seriesId") },
                                onOpenGroup = { shelfId, _ -> nav.navigate("group/$shelfId") },
                            )
                        }
```

- [ ] **Step 2: Remove the 6 settings routes + settingsRoute**

Delete the six `composable("settings/...")` blocks (lines ~103-120) and the `settingsRoute(page)` function (lines ~189-197) at the end of the file completely.

- [ ] **Step 3: Remove dead imports**

Remove these imports from `MainActivity.kt`:

```
com.komgareader.app.ui.settings.AboutScreen
com.komgareader.app.ui.settings.AppearanceSettingsScreen
com.komgareader.app.ui.settings.ConnectionSettingsScreen
com.komgareader.app.ui.settings.DownloadsSettingsScreen
com.komgareader.app.ui.settings.LanguageSettingsScreen
com.komgareader.app.ui.settings.ReaderSettingsScreen
com.komgareader.app.ui.settings.SettingsPage
```

(`com.komgareader.app.ui.settings.SettingsViewModel` STAYS — used in `onCreate`.)

- [ ] **Step 4: Delete the old screen files**

```bash
git rm app/src/main/kotlin/com/komgareader/app/ui/settings/SettingsLandingScreen.kt \
       app/src/main/kotlin/com/komgareader/app/ui/settings/ConnectionSettingsScreen.kt \
       app/src/main/kotlin/com/komgareader/app/ui/settings/AppearanceSettingsScreen.kt \
       app/src/main/kotlin/com/komgareader/app/ui/settings/ReaderSettingsScreen.kt \
       app/src/main/kotlin/com/komgareader/app/ui/settings/DownloadsSettingsScreen.kt \
       app/src/main/kotlin/com/komgareader/app/ui/settings/LanguageSettingsScreen.kt \
       app/src/main/kotlin/com/komgareader/app/ui/settings/AboutScreen.kt
```

- [ ] **Step 5: Full build + unit tests**

Run: `./gradlew :app:assembleDebug :app:testDebugUnitTest`
Expected: BUILD SUCCESSFUL, all tests green. If an "unused import" etc. breaks the build via `allWarningsAsErrors`, remove the mentioned import.

- [ ] **Step 6: Commit**

```bash
git add -A
git commit -m "refactor(settings): NavHost settings routes + old screens removed"
```

---

## Task 8: Update the eink-ui skill + E2E verification

**Files:**
- Modify: `.claude/skills/komga-eink-ui/SKILL.md`

- [ ] **Step 1: Update the skill section "Settings architecture"**

In `.claude/skills/komga-eink-ui/SKILL.md`, replace the section "## settings architecture" with a description of the new pattern:

```markdown
## Settings architecture

**Adaptive master-detail.** A section registry (`SettingsSection`: id, icon, title,
`searchTerms`, `content(query)`) drives three layouts via `BoxWithConstraints`:

- **< 600 dp (phone):** Accordion — one scroll list, section header tappable, content expands
  inline.
- **600–900 dp (tablet):** Sidebar left (icon 28 dp + `titleMedium`, active black
  accent bar on the left) + detail right.
- **≥ 900 dp (large E-Ink):** like tablet, larger (icon 32 dp, larger label, more padding).

No more own NavHost pages per section. Sections:
Connection · Appearance · Reader · Downloads · Language · About.

**Search highlight.** The top-bar search passes live `query` to `SettingsScreen`. Pure
functions `matchRanges`/`sectionMatches` filter to hit sections, jump to the
first, and `HighlightText` marks the matched text (bold + `outlineVariant` background,
monochrome) down into `ChoiceRow` labels — the user sees *why* something was found.
```

- [ ] **Step 2: Run the setup script (skill sync)**

Run: `cd ~/Work/claude_settings 2>/dev/null && ./setup.sh; cd - >/dev/null` — if the eink-ui skill is a symlink from the claude_settings repo. Otherwise (project-local skill) this step is omitted. Check first: `ls -l .claude/skills/komga-eink-ui/SKILL.md` (symlink? → setup needed).

- [ ] **Step 3: Commit the skill update**

```bash
git add .claude/skills/komga-eink-ui/SKILL.md
git commit -m "docs(eink-ui): settings architecture updated to master-detail"
```

- [ ] **Step 4: E2E on the `eink_test` emulator (master-detail)**

Install/start the app on the `eink_test` AVD (1264×1680), go to the Settings tab. Expectation:
sidebar left + detail right, section switch without page change. Store the screenshot under
`docs/superpowers/plans/artifacts/settings-masterdetail.png`.

Run (example): `./gradlew :app:installDebug && adb shell at the start -n com.komgareader.app/.MainActivity && sleep 3 && adb exec-out screencap -p > docs/superpowers/plans/artifacts/settings-masterdetail.png`

- [ ] **Step 5: E2E accordion (narrow) + search highlight**

Narrow window/AVD (or `adb shell wm size 480x800` temporarily): Settings shows the accordion,
header expand/collapse. Then type "dark" in the search → only hit section(s), auto-jump,
visible marker on the "Dark" label. Screenshot
`docs/superpowers/plans/artifacts/settings-search-highlight.png`. Afterwards `adb shell wm size reset`.

- [ ] **Step 6: Final commit of the artifacts**

```bash
git add docs/superpowers/plans/artifacts/
git commit -m "test(settings): E2E screenshots master-detail + search highlight"
```

---

## Self-Review note (author)

- **Spec coverage:** master-detail (T5), accordion (T5), sidebar larger icons/text (T5 sizing),
  responsive breakpoints (T5), filter+auto-jump (T5/T1), highlight down to ChoiceRow (T2/T3),
  live search + adaptive search width (T6), registry instead of routes (T4/T7), skill update (T8),
  tests pure (T1) + E2E (T8). No open spec requirement.
- **Type consistency:** `SettingsSectionId` (T3) consistent throughout; `sectionMatches(List<String>, String)` (T1)
  matches `sectionMatches(it.searchTerms, query)` (T5); `HighlightText(text,query,style,modifier,color)`
  (T2) used consistently (T3/T5); `content: @Composable (query)->Unit` (T4) called consistently.
- **Note Task 5:** the nullable `openId` toggle is the binding variant (replace the listing no-op).
