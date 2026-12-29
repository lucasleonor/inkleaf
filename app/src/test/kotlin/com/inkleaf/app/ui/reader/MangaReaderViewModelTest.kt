package com.inkleaf.app.ui.reader

import com.inkleaf.domain.repository.SettingsRepository
import io.mockk.every
import io.mockk.mockk
import androidx.lifecycle.ViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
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
 * Tests for [MangaReaderViewModel]: the paged-specific state (spread mode +
 * session override) that previously lived in the god-[ReaderViewModel], plus chrome and the
 * host delegation of the [Viewer] contract.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class MangaReaderViewModelTest {

    private fun settings(spreadMode: String = "AUTO", offset: Boolean = true) = mockk<SettingsRepository> {
        every { pagedSpreadMode } returns flowOf(spreadMode)
        every { pagedSpreadOffset } returns flowOf(offset)
    }

    private fun vm(spreadMode: String = "AUTO", offset: Boolean = true) =
        MangaReaderViewModel(settings(spreadMode, offset))

    @Test
    fun `spread mode and offset come from settings`() = runTest {
        Dispatchers.setMain(UnconfinedTestDispatcher(testScheduler))
        val vm = vm(spreadMode = "ON", offset = false)
        try {
            assertEquals("ON", vm.pagedSpreadMode.value)
            assertEquals(false, vm.pagedSpreadOffset.value)
            assertNull(vm.spreadModeOverride.value)
        } finally {
            clearViewModel(vm)
            Dispatchers.resetMain()
        }
    }

    @Test
    fun `spread cycle derives from the effective mode - AUTO+portrait first tap turns spreads ON`() = runTest {
        Dispatchers.setMain(UnconfinedTestDispatcher(testScheduler))
        val vm = vm()
        try {

            // Default AUTO in portrait: spreads are currently OFF (only the screen knows the
            // orientation) → the first tap must advance AUTO → ON, not stay dead.
            assertEquals(null, vm.spreadModeOverride.value)
            vm.cycleSpreadMode(currentEffective = "AUTO")
            assertEquals("ON", vm.spreadModeOverride.value)
        } finally {
            clearViewModel(vm)
            Dispatchers.resetMain()
        }
    }

    @Test
    fun `spread button cycles ON → OFF → AUTO → ON`() = runTest {
        Dispatchers.setMain(UnconfinedTestDispatcher(testScheduler))
        val vm = vm()
        try {

            assertEquals(null, vm.spreadModeOverride.value)
            vm.cycleSpreadMode(currentEffective = "ON")
            assertEquals("OFF", vm.spreadModeOverride.value)
            vm.cycleSpreadMode(currentEffective = "ON") // override wins over the passed effective mode
            assertEquals("AUTO", vm.spreadModeOverride.value)
            vm.cycleSpreadMode(currentEffective = "ON")
            assertEquals("ON", vm.spreadModeOverride.value)
        } finally {
            clearViewModel(vm)
            Dispatchers.resetMain()
        }
    }

    @Test
    fun `chrome starts hidden and toggles`() = runTest {
        Dispatchers.setMain(UnconfinedTestDispatcher(testScheduler))
        val vm = vm()
        try {
            assertFalse(vm.chromeVisible.value)
            vm.toggleChrome()
            assertTrue(vm.chromeVisible.value)
            vm.toggleChrome()
            assertFalse(vm.chromeVisible.value)
        } finally {
            clearViewModel(vm)
            Dispatchers.resetMain()
        }
    }

    @Test
    fun `navigation and settle delegate to the host viewer`() = runTest {
        Dispatchers.setMain(UnconfinedTestDispatcher(testScheduler))
        val vm = vm()
        try {
            val navigated = mutableListOf<Int>()
            val settled = mutableListOf<Int>()
            vm.host = object : ReaderHost {
                override fun navigateTo(page: Int) { navigated.add(page) }
                override fun onPageSettled(page: Int) { settled.add(page) }
            }

            vm.navigateTo(7)
            vm.onPageSettled(3)
            assertEquals(listOf(7), navigated)
            assertEquals(listOf(3), settled)
        } finally {
            clearViewModel(vm)
            Dispatchers.resetMain()
        }
    }
}
