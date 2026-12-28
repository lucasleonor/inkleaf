package com.inkleaf.app.ui.reader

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
 * ViewModel des **Paged/Manga-Readers** (ViewerMode.PAGED) — der typ-spezifische Zustand, der
 * früher im God-[ReaderViewModel] lag: Spread-Modus (Doppelseiten) samt Session-Override und
 * die Chrome-Sichtbarkeit des Screens.
 *
 * Er erfüllt den [Viewer]-Vertrag, damit der Screen ihn direkt als `chrome` an das geteilte
 * [ReaderScaffold] geben kann. Navigation ([navigateTo]) und Settle ([onPageSettled]) sind
 * weiterhin Host-Aufgaben (Pager-Zustand + Progress-Push leben im [ReaderViewModel]) und werden
 * an [host] delegiert — die Brücke fällt in T8 weg, sobald die Navigation in die typ-spezifischen
 * VMs wandert.
 */
@HiltViewModel
class MangaReaderViewModel @Inject constructor(
    settings: SettingsRepository,
) : ViewModel(), Viewer {

    /** Host-Brücke für Navigation/Settle (siehe KDoc). */
    var host: ReaderHost? = null

    private val _chromeVisible = MutableStateFlow(false)

    /** Sichtbarkeit des durchscheinenden Reader-Overlays (Bars ein/aus). */
    override val chromeVisible: StateFlow<Boolean> = _chromeVisible.asStateFlow()

    /** Mitte-Tap: Overlay ein-/ausblenden. */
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

    /** Tap-Zonen-Navigation: an den Host delegiert (Pager-Zustand liegt dort). */
    override fun navigateTo(page: Int) {
        host?.navigateTo(page)
    }

    /** Seiten-Settle: an den Host delegiert (Progress-Push liegt dort). */
    override fun onPageSettled(page: Int) {
        host?.onPageSettled(page)
    }
}
