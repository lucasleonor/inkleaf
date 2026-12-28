package com.inkleaf.app.ui.reader

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.inkleaf.app.eink.HardwareButtonBus
import com.inkleaf.domain.eink.HardwareButton
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * ViewModel des **Webtoon-Readers** (ViewerMode.WEBTOON) — der typ-spezifische Zustand, der
 * früher im God-[ReaderViewModel] lag: Frame-Sprünge (Hardware-/Lautstärke-Tasten) und die
 * Chrome-Sichtbarkeit des Screens.
 *
 * Er erfüllt den [Viewer]-Vertrag, damit der Screen ihn direkt als `chrome` an das geteilte
 * [ReaderScaffold] geben kann. Wie [MangaReaderViewModel] delegiert er Navigation/Settle an
 * [host] (Host-Aufgaben: Fortschritt im Strip, Buch-Wechsel).
 *
 * Die Hardware-Tasten werden hier selbst collected (wie beim [ComicReaderViewModel]): nur
 * während der Webtoon-Screen komponiert ist ([startListening]/[stopListening]), ist eine
 * Taste ein Frame-Sprung — sonst würde der Puffer beim Modus-Wechsel alte Tastendrücke als
 * Phantom-Sprünge ausspielen.
 */
@HiltViewModel
class WebtoonReaderViewModel @Inject constructor(
    private val bus: HardwareButtonBus,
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

    /**
     * Frame-Sprünge im Webtoon-Modus (Hardware-/Lautstärke-Tasten): +1 = vorwärts,
     * -1 = rückwärts. Der WebtoonReaderScreen scrollt darauf um ~1 Bildschirmhöhe.
     */
    private val _frameStep = MutableSharedFlow<Int>(extraBufferCapacity = 8)
    val frameStep: SharedFlow<Int> = _frameStep.asSharedFlow()

    /** true während der Webtoon-Screen komponiert ist — nur dann sind Tasten Frame-Sprünge. */
    private var listening = false

    /** Vom Webtoon-Screen beim Komponieren gesetzt: Tasten zählen ab jetzt als Frame-Sprünge. */
    fun startListening() {
        listening = true
    }

    /** Vom Webtoon-Screen beim Verlassen gesetzt: Tasten sind keine Frame-Sprünge mehr. */
    fun stopListening() {
        listening = false
    }

    init {
        viewModelScope.launch {
            bus.events.collect { event ->
                if (!listening) return@collect
                val dir = when (event.button) {
                    HardwareButton.PAGE_NEXT -> 1
                    HardwareButton.PAGE_PREV -> -1
                }
                _frameStep.tryEmit(dir)
            }
        }
    }

    /** Im Webtoon gibt es keine Seiten-Navigation (Frame-Sprünge statt Pager) — an Host delegiert. */
    override fun navigateTo(page: Int) {
        host?.navigateTo(page)
    }

    /** Settle der sichtbaren Seite: an den Host delegiert (chapter-genauer Progress liegt dort). */
    override fun onPageSettled(page: Int) {
        host?.onPageSettled(page)
    }
}
