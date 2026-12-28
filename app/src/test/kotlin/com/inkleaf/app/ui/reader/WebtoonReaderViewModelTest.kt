package com.inkleaf.app.ui.reader

import com.inkleaf.app.eink.HardwareButtonBus
import com.inkleaf.domain.eink.ButtonEvent
import com.inkleaf.domain.eink.HardwareButton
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

/**
 * Tests for [WebtoonReaderViewModel]: frame jumps from the hardware buttons (only while
 * the screen is active) plus chrome and the host delegation of the [Viewer] contract.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class WebtoonReaderViewModelTest {

    @Test
    fun `frame steps are emitted only while listening`() = runTest {
        Dispatchers.setMain(UnconfinedTestDispatcher(testScheduler))
        try {
            val bus = HardwareButtonBus()
            val vm = WebtoonReaderViewModel(bus)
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
            Dispatchers.resetMain()
        }
    }

    @Test
    fun `chrome starts hidden and toggles`() = runTest {
        Dispatchers.setMain(UnconfinedTestDispatcher(testScheduler))
        try {
            val vm = WebtoonReaderViewModel(HardwareButtonBus())
            assertFalse(vm.chromeVisible.value)
            vm.toggleChrome()
            assertTrue(vm.chromeVisible.value)
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun `settle delegates to the host viewer`() = runTest {
        Dispatchers.setMain(UnconfinedTestDispatcher(testScheduler))
        try {
            val vm = WebtoonReaderViewModel(HardwareButtonBus())
            val settled = mutableListOf<Int>()
            vm.host = object : ReaderHost {
                override fun navigateTo(page: Int) {}
                override fun onPageSettled(page: Int) { settled.add(page) }
            }

            vm.onPageSettled(42)
            assertEquals(listOf(42), settled)
        } finally {
            Dispatchers.resetMain()
        }
    }
}
