package com.inkleaf.app.ui.reader

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.inkleaf.app.i18n.LocalStrings
import com.inkleaf.app.ui.components.EinkInfoDialog
import com.inkleaf.app.ui.components.EinkSearchBar
import com.inkleaf.ui.icons.AppIcons
import com.inkleaf.domain.render.SearchHit
import kotlinx.coroutines.launch

/** Target the "Jump to"-Field: a 1-based internal Page or a Percentage. */
internal sealed interface GoTarget {
    data class Page(val page: Int) : GoTarget
    data class Percent(val percent: Int) : GoTarget
}

/**
 * Parses the "Jump to"-Input: ends they on `%`, is it a Percentage (0-100),
 * otherwise a **internal** Page (1..[pageCount], clamped). Invalid → `null`.
 * Pure Function (unit-testable).
 */
internal fun parseGoTo(input: String, pageCount: Int): GoTarget? {
    val text = input.trim()
    if (text.isEmpty()) return null
    if (text.endsWith("%")) {
        val value = text.dropLast(1).trim().toIntOrNull() ?: return null
        return GoTarget.Percent(value.coerceIn(0, 100))
    }
    val page = text.toIntOrNull() ?: return null
    return GoTarget.Page(page.coerceIn(1, pageCount.coerceAtLeast(1)))
}

/**
 * Roman-Full-text + "Jump to" ([EinkInfoDialog]). **Search quite top**;
 * below a compact Feld, in the man a **internal Page or a Percentage**
 * taps (jumps on the formatted Reflow-Pages, not the Komga-Raw). No
 * "Search enter"-Hint and no oversized Button  -  both Inputs are
 * same big Pills with compact Confirm-Icon.
 *
 * **No Animation** (`animation-gating`); Texts over [LocalStrings] (DE+EN).
 */
@Composable
fun NovelSearchPanel(
    pageCount: Int,
    onSearch: suspend (String) -> List<SearchHit>,
    onHitSelected: (String) -> Unit,
    onGoToPage: (Int) -> Unit,
    onGoToProgress: (Float) -> Unit,
    onDismiss: () -> Unit,
) {
    val strings = LocalStrings.current
    val scope = rememberCoroutineScope()

    var query by remember { mutableStateOf("") }
    var results by remember { mutableStateOf<List<SearchHit>?>(null) }
    var goTo by remember { mutableStateOf("") }

    fun jump() {
        when (val target = parseGoTo(goTo, pageCount)) {
            is GoTarget.Page -> {
                onGoToPage(target.page - 1)
                onDismiss()
            }
            is GoTarget.Percent -> {
                onGoToProgress(target.percent / 100f)
                onDismiss()
            }
            null -> Unit
        }
    }

    EinkInfoDialog(
        title = strings.novelSearch,
        onDismiss = onDismiss,
        closeLabel = strings.close,
        contentSpacing = 8.dp,
    ) {
        EinkSearchBar(
            query = query,
            onQueryChange = { query = it },
            onSubmit = { scope.launch { results = onSearch(query) } },
            placeholder = strings.novelSearchPlaceholder,
            actionLabel = strings.novelSearch,
            modifier = Modifier.fillMaxWidth(),
            clearLabel = strings.close,
            onClear = {
                query = ""
                results = null
            },
        )
        EinkSearchBar(
            query = goTo,
            onQueryChange = { goTo = it },
            onSubmit = { jump() },
            placeholder = strings.novelGoToPlaceholder,
            actionLabel = strings.novelGoToAction,
            actionIcon = AppIcons.Forward,
            modifier = Modifier.fillMaxWidth(),
        )

        SearchResults(
            results = results,
            onHitSelected = { anchor ->
                onHitSelected(anchor)
                onDismiss()
            },
        )
    }
}

@Composable
private fun SearchResults(
    results: List<SearchHit>?,
    onHitSelected: (String) -> Unit,
) {
    val strings = LocalStrings.current
    when {
        // Before the first Search: nothing display (no "Search enter"-Fill).
        results == null -> Unit
        results.isEmpty() -> Text(
            strings.novelSearchNoResults,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        else -> results.forEach { hit ->
            Text(
                text = hit.snippet,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(enabled = hit.anchor.isNotEmpty()) { onHitSelected(hit.anchor) }
                    .padding(vertical = 10.dp),
            )
        }
    }
}
