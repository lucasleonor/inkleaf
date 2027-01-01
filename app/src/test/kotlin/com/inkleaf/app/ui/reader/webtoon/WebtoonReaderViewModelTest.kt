package com.inkleaf.app.ui.reader.webtoon

import androidx.lifecycle.ViewModel
import com.inkleaf.app.eink.HardwareButtonBus
import com.inkleaf.app.ui.reader.Viewer
import com.inkleaf.domain.eink.ButtonEvent
import com.inkleaf.domain.eink.HardwareButton
import com.inkleaf.domain.model.WebtoonNavMode
import com.inkleaf.domain.repository.SettingsRepository
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.Runs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test


/** Cancels the VM's scope via onCleared (protected) so no coroutine touches Main after resetMain. */
private fun clearViewModel(vm: ViewModel) {
    // lifecycle 2.9+: clear$lifecycle_viewmodel_release() cancels viewModelScope (onCleared()
    // alone is an empty stub there). Fall back to onCleared() on older lifecycle versions.
    val clear = runCatching { ViewModel::class.java.getDeclaredMethod("clear\$lifecycle_viewmodel_release") }.getOrNull()
    if (clear != null) clear.invoke(vm)
    else ViewModel::class.java.getDeclaredMethod("onCleared").apply { isAccessible = true }.invoke(vm)
}

/**
 * Tests for [WebtoonReaderViewModel]: frame jumps from the hardware buttons (only while
 * the screen is active) plus chrome (the [Viewer] contract).
 */
@OptIn(ExperimentalCoroutinesApi::class)
class WebtoonReaderViewModelTest {

    private fun navModeSettings(): SettingsRepository = mockk {
        every { webtoonNavMode } returns MutableStateFlow<WebtoonNavMode?>(null)
        coEvery { setWebtoonNavMode(any()) } just Runs
    }

    @Test
    fun `frame steps are emitted only while listening`() = runTest {
        Dispatchers.setMain(UnconfinedTestDispatcher(testScheduler))
        val bus = HardwareButtonBus()
        val vm = WebtoonReaderViewModel(bus, navModeSettings())
        try {
            val steps = mutableListOf<Int>()
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
                vm.frameStep.collect { steps.add(it) }
            }
            testScheduler.advanceUntilIdle() // Collector subscribes BEFORE an event fires

            // Not active yet (screen not composed): the button must not buffer a frame step.
            bus.emit(ButtonEvent(HardwareButton.PAGE_NEXT))
            testScheduler.advanceUntilIdle()
            assertEquals(emptyList<Int>(), steps)

            vm.startListening()
            bus.emit(ButtonEvent(HardwareButton.PAGE_NEXT))
            bus.emit(ButtonEvent(HardwareButton.PAGE_PREV))
            testScheduler.advanceUntilIdle()
            assertEquals(listOf(1, -1), steps)

            vm.stopListening()
            bus.emit(ButtonEvent(HardwareButton.PAGE_NEXT))
            testScheduler.advanceUntilIdle()
            assertEquals(listOf(1, -1), steps, "after stopListening no more frame steps may be buffered")
        } finally {
            clearViewModel(vm)
            Dispatchers.resetMain()
        }
    }

    @Test
    fun `chrome starts hidden and toggles`() = runTest {
        Dispatchers.setMain(UnconfinedTestDispatcher(testScheduler))
        val vm = WebtoonReaderViewModel(HardwareButtonBus(), navModeSettings())
        try {
            assertFalse(vm.chromeVisible.value)
            vm.toggleChrome()
            assertTrue(vm.chromeVisible.value)
        } finally {
            clearViewModel(vm)
            Dispatchers.resetMain()
        }
    }

    @Test
    fun `toggleNavMode persists the opposite mode`() = runTest {
        Dispatchers.setMain(UnconfinedTestDispatcher(testScheduler))
        val settings = navModeSettings()
        val stored = MutableStateFlow<WebtoonNavMode?>(null)
        every { settings.webtoonNavMode } returns stored
        val vm = WebtoonReaderViewModel(HardwareButtonBus(), settings)
        try {
            vm.toggleNavMode(WebtoonNavMode.PAGED)
            testScheduler.advanceUntilIdle()
            coVerify { settings.setWebtoonNavMode(WebtoonNavMode.SCROLL) }
            vm.toggleNavMode(WebtoonNavMode.SCROLL)
            testScheduler.advanceUntilIdle()
            coVerify { settings.setWebtoonNavMode(WebtoonNavMode.PAGED) }
        } finally {
            clearViewModel(vm)
            Dispatchers.resetMain()
        }
    }
}
