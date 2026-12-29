package com.inkleaf.app.ui.reader

import com.inkleaf.app.eink.HardwareButtonBus
import com.inkleaf.domain.eink.ButtonEvent
import com.inkleaf.domain.eink.HardwareButton
import androidx.lifecycle.ViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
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
 * the screen is active) plus chrome and the host delegation of the [Viewer] contract.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class WebtoonReaderViewModelTest {

    @Test
    fun `frame steps are emitted only while listening`() = runTest {
        Dispatchers.setMain(UnconfinedTestDispatcher(testScheduler))
        val bus = HardwareButtonBus()
        val vm = WebtoonReaderViewModel(bus)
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
            // Cancel the VM scope BEFORE resetMain: its bus collector runs on Dispatchers.Main
            // and would otherwise touch Main after reset and fail the NEXT test.
            clearViewModel(vm)
            Dispatchers.resetMain()
        }
    }

    @Test
    fun `chrome starts hidden and toggles`() = runTest {
        Dispatchers.setMain(UnconfinedTestDispatcher(testScheduler))
        val vm = WebtoonReaderViewModel(HardwareButtonBus())
        try {
            assertFalse(vm.chromeVisible.value)
            vm.toggleChrome()
            assertTrue(vm.chromeVisible.value)
        } finally {
            // Cancel the VM scope BEFORE resetMain: its bus collector runs on Dispatchers.Main
            // and would otherwise touch Main after reset and fail the NEXT test.
            clearViewModel(vm)
            Dispatchers.resetMain()
        }
    }

    @Test
    fun `settle delegates to the host viewer`() = runTest {
        Dispatchers.setMain(UnconfinedTestDispatcher(testScheduler))
        val vm = WebtoonReaderViewModel(HardwareButtonBus())
        try {
            val settled = mutableListOf<Int>()
            vm.host = object : ReaderHost {
                override fun navigateTo(page: Int) {}
                override fun onPageSettled(page: Int) { settled.add(page) }
            }

            vm.onPageSettled(42)
            assertEquals(listOf(42), settled)
        } finally {
            // Cancel the VM scope BEFORE resetMain: its bus collector runs on Dispatchers.Main
            // and would otherwise touch Main after reset and fail the NEXT test.
            clearViewModel(vm)
            Dispatchers.resetMain()
        }
    }
}
