package com.inkleaf.app.ui.reader

import com.inkleaf.domain.model.ImageReaderMode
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
 * ViewModel of the **webtoon reader** (ImageReaderMode.WEBTOON) — the type-specific state that used
 * to live in the god-[ReaderViewModel]: frame steps (hardware/volume buttons) and the screen's
 * chrome visibility.
 *
 * It fulfills the [Viewer] contract so the screen can pass it directly as `chrome` to the shared
 * [ReaderScaffold]. Like [MangaReaderViewModel], it delegates navigation/settle to [host]
 * (host tasks: progress within the strip, book change).
 *
 * The hardware buttons are collected here itself (as in [ComicReaderViewModel]): only while the
 * webtoon screen is composed ([startListening]/[stopListening]) does a button count as a frame
 * step — otherwise the buffer would replay old button presses as phantom jumps on mode switches.
 */
@HiltViewModel
class WebtoonReaderViewModel @Inject constructor(
    private val bus: HardwareButtonBus,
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

    /**
     * Frame steps in webtoon mode (hardware/volume buttons): +1 = forward,
     * -1 = backward. The WebtoonReaderScreen scrolls by ~1 screen height in response.
     */
    private val _frameStep = MutableSharedFlow<Int>(extraBufferCapacity = 8)
    val frameStep: SharedFlow<Int> = _frameStep.asSharedFlow()

    /** true while the webtoon screen is composed — only then do buttons count as frame steps. */
    private var listening = false

    /** Set by the webtoon screen when composing: buttons count as frame steps from now on. */
    fun startListening() {
        listening = true
    }

    /** Set by the webtoon screen when leaving: buttons are no longer frame steps. */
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

    /** In webtoon there is no page navigation (frame steps instead of a pager) — delegated to the host. */
    override fun navigateTo(page: Int) {
        host?.navigateTo(page)
    }

    /** Settle of the visible page: delegated to the host (chapter-accurate progress lives there). */
    override fun onPageSettled(page: Int) {
        host?.onPageSettled(page)
    }
}
