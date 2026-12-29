package com.inkleaf.app.ui.reader

import com.inkleaf.domain.model.ImageReaderMode
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.inkleaf.domain.repository.SettingsRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

/**
 * ViewModel of the **paged/manga reader** (ImageReaderMode.PAGED) — the type-specific state that
 * used to live in the god-[ReaderViewModel]: spread mode (double pages) including the session
 * override, and the screen's chrome visibility.
 *
 * It fulfills the [Viewer] contract so the screen can pass it directly as `chrome` to the shared
 * [ReaderScaffold]. Navigation ([navigateTo]) and settle ([onPageSettled]) remain host tasks
 * (pager state + progress push live in [ReaderViewModel]) and are delegated to [host] — the
 * bridge goes away in T8 once navigation moves into the type-specific VMs.
 */
@HiltViewModel
class MangaReaderViewModel @Inject constructor(
    settings: SettingsRepository,
) : ViewModel(), Viewer {

    /** Host bridge for navigation/settle (see KDoc). */
    var host: ReaderHost? = null

    private val _chromeVisible = MutableStateFlow(false)

    /** Visibility of the translucent reader overlay (bars on/off). */
    override val chromeVisible: StateFlow<Boolean> = _chromeVisible.asStateFlow()

    /** Center tap: toggle the overlay. */
    override fun toggleChrome() {
        _chromeVisible.value = !_chromeVisible.value
    }

    /** Spread mode in the PAGED reader: "OFF" | "AUTO" | "ON". */
    val pagedSpreadMode: StateFlow<String> = settings.pagedSpreadMode
        .stateIn(viewModelScope, SharingStarted.Eagerly, "AUTO")

    /** true = cover (page 0) stands alone, pairing starts at page 1. */
    val pagedSpreadOffset: StateFlow<Boolean> = settings.pagedSpreadOffset
        .stateIn(viewModelScope, SharingStarted.Eagerly, true)

    /** Session override for the paged spread mode: "OFF" | "AUTO" | "ON" (null = global mode applies). */
    private val _spreadModeOverride = MutableStateFlow<String?>(null)
    val spreadModeOverride: StateFlow<String?> = _spreadModeOverride.asStateFlow()

    /**
     * Cycles the session spread mode OFF → AUTO → ON → OFF.
     * [currentEffective] is passed by the screen, which knows the orientation: in AUTO
     * mode spreads are only active in landscape, so deriving the current mode here from
     * `pagedSpreadMode` alone would misplace the first tap in portrait (AUTO must
     * advance to ON, not toggle a boolean).
     */
    fun cycleSpreadMode(currentEffective: String) {
        val order = listOf("OFF", "AUTO", "ON")
        val current = _spreadModeOverride.value ?: currentEffective
        _spreadModeOverride.value = order[(order.indexOf(current).coerceAtLeast(0) + 1) % order.size]
    }

    /** Tap-zone navigation: delegated to the host (pager state lives there). */
    override fun navigateTo(page: Int) {
        host?.navigateTo(page)
    }

    /** Page settle: delegated to the host (progress push lives there). */
    override fun onPageSettled(page: Int) {
        host?.onPageSettled(page)
    }
}
