package com.inkleaf.app.ui.components

import androidx.compose.animation.core.snap
import androidx.compose.foundation.gestures.TargetedFlingBehavior
import androidx.compose.foundation.pager.PagerDefaults
import androidx.compose.foundation.pager.PagerState
import androidx.compose.runtime.Composable

/**
 * Fling-Verhalten eines Pagers, E-Ink-bewusst: auf E-Ink snappen Seiten nach dem Wischen sofort
 * (`snap()` statt Spring-Settle) — kein animiertes Nachlaufen/Ghosting beim Blättern; auf LCD
 * das normale [PagerDefaults.flingBehavior]. Ruft mit `eink = true` nur, wenn die umgebende
 * Ansicht tatsächlich im E-Ink-Modus läuft (z.B. `LocalEinkMode.current` bzw. das Bibliotheks-`eink`).
 */
@Composable
fun pagerFlingBehavior(state: PagerState, eink: Boolean): TargetedFlingBehavior =
    if (eink) {
        PagerDefaults.flingBehavior(state = state, snapAnimationSpec = snap())
    } else {
        PagerDefaults.flingBehavior(state = state)
    }

/**
 * Programmatischer Seitenwechsel: auf E-Ink ohne Animation ([PagerState.scrollToPage], sofortiger
 * Neuaufbau — wichtig für E-Ink-Displays mit Full-Refresh), auf LCD animiert ([PagerState.animateScrollToPage]).
 */
suspend fun PagerState.goToPage(page: Int, eink: Boolean) {
    if (eink) scrollToPage(page) else animateScrollToPage(page)
}
