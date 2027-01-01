package com.inkleaf.app.ui.reader.manga

import androidx.lifecycle.ViewModel
import com.inkleaf.app.ui.reader.ReaderViewModel
import com.inkleaf.app.ui.reader.Viewer
import com.inkleaf.domain.repository.SettingsRepository
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.test.UnconfinedTestDispatcher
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
 * chrome (the [Viewer] contract).
 */
@OptIn(ExperimentalCoroutinesApi::class)
class MangaReaderViewModelTest {

    private fun settings(spreadMode: String = "AUTO", offset: Boolean = true) = mockk<SettingsRepository> {
        every { mangaSpreadMode } returns flowOf(spreadMode)
        every { mangaSpreadOffset } returns flowOf(offset)
    }

    private fun vm(spreadMode: String = "AUTO", offset: Boolean = true) =
        MangaReaderViewModel(settings(spreadMode, offset))

    @Test
    fun `spread mode and offset come from settings`() = runTest {
        Dispatchers.setMain(UnconfinedTestDispatcher(testScheduler))
        val vm = vm(spreadMode = "ON", offset = false)
        try {
            assertEquals("ON", vm.spreadMode.value)
            assertEquals(false, vm.spreadOffset.value)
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
}
