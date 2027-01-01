package com.inkleaf.app.ui.reader.webtoon

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.inkleaf.app.eink.HardwareButtonBus
import com.inkleaf.app.ui.reader.ReaderScaffold
import com.inkleaf.app.ui.reader.ReaderViewModel
import com.inkleaf.app.ui.reader.Viewer
import com.inkleaf.domain.eink.HardwareButton
import com.inkleaf.domain.model.ImageReaderMode
import com.inkleaf.domain.model.WebtoonNavMode
import com.inkleaf.domain.repository.SettingsRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * ViewModel of the **webtoon reader** (ImageReaderMode.WEBTOON) — the type-specific state that used
 * to live in the god-[ReaderViewModel]: frame steps (hardware/volume buttons) and the screen's
 * chrome visibility.
 *
 * It fulfills the [Viewer] chrome contract so the screen can pass it directly as `chrome` to the
 * shared [ReaderScaffold]. Page settle (progress within the strip) is a host task — the
 * WebtoonReaderScreen calls it on the host [ReaderViewModel] directly.
 *
 * The hardware buttons are collected here itself (as in [ComicReaderViewModel]): only while the
 * webtoon screen is composed ([startListening]/[stopListening]) does a button count as a frame
 * step — otherwise the buffer would replay old button presses as phantom jumps on mode switches.
 */
@HiltViewModel
class WebtoonReaderViewModel @Inject constructor(
    private val bus: HardwareButtonBus,
    private val settings: SettingsRepository,
) : ViewModel(), Viewer {

    /** Stored webtoon navigation mode: null = device default. */
    val navMode: StateFlow<WebtoonNavMode?> =
        settings.webtoonNavMode.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    /** Persists the opposite of [current]. */
    fun toggleNavMode(current: WebtoonNavMode) {
        viewModelScope.launch {
            settings.setWebtoonNavMode(
                if (current == WebtoonNavMode.PAGED) WebtoonNavMode.SCROLL else WebtoonNavMode.PAGED,
            )
        }
    }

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
}
