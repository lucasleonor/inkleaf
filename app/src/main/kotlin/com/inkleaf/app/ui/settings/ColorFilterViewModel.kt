package com.inkleaf.app.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.inkleaf.app.data.ActiveSource
import com.inkleaf.app.data.coil.SourceCover
import com.inkleaf.domain.model.ColorProfile
import com.inkleaf.domain.model.DitherMode
import com.inkleaf.domain.repository.ColorProfileRepository
import com.inkleaf.domain.source.SourceFilter
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject


/** Editor-Values (live, still not persisted). */
data class EditState(
    val baseProfileId: Long,
    val name: String,
    val saturation: Float,
    val contrast: Float,
    val brightness: Float,
    val blackPoint: Float,
    val whitePoint: Float,
    val gamma: Float,
    val sharpenAmount: Float,
    val sharpenRadius: Int,
    val ditherMode: DitherMode,
    val ditherLevels: Int,
    val builtIn: Boolean,
)

@HiltViewModel
class ColorFilterViewModel @Inject constructor(
    private val colorProfiles: ColorProfileRepository,
    private val activeSource: ActiveSource,
) : ViewModel() {

    val profiles = colorProfiles.observeAll()
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val active = colorProfiles.observeActive()
        .stateIn(viewModelScope, SharingStarted.Eagerly, ColorProfile.OFF)

    private val _edit = MutableStateFlow<EditState?>(null)
    val edit: StateFlow<EditState?> = _edit

    private val _preview = MutableStateFlow<SourceCover?>(null)
    val preview: StateFlow<SourceCover?> = _preview

    // True, as a History exists (controls the Visibility the "Previous"-Buttons).
    private val _canGoBack = MutableStateFlow(false)
    val canGoBack: StateFlow<Boolean> = _canGoBack

    // Candidates-Cover for the Preview; History the before shown Bilder. Both only
    // in Speicher  -  at Close the Settings (ViewModel way) aware discarded.
    private var candidates: List<SourceCover> = emptyList()
    private val history = ArrayDeque<SourceCover>()

    init { loadPreviewCover() }

    // Cosmetic: a arbitrary Cover as Filter-Preview. Over all Sources (Seam A) go and
    // the first reachable with Hits take  -  not an "the first Source" bound.
    private fun loadPreviewCover() = viewModelScope.launch {
        for (source in activeSource.all()) {
            val items = runCatching { source.browse(0, SourceFilter()).items }.getOrNull().orEmpty()
            if (items.isNotEmpty()) {
                candidates = items.map { SourceCover(it.sourceId, it.remoteId, isSeries = true) }
                candidates.randomOrNull()?.let { _preview.value = it }
                return@launch
            }
        }
    }

    /** Next, random other Preview-Cover; the current migrates in the History. */
    fun nextPreview() {
        val current = _preview.value
        val next = candidates.filter { it != current }.randomOrNull() ?: return
        if (current != null) history.addLast(current)
        _canGoBack.value = history.isNotEmpty()
        _preview.value = next
    }

    /** Previous Preview-Cover out the History (no-op, if none present). */
    fun previousPreview() {
        val prev = history.removeLastOrNull() ?: return
        _canGoBack.value = history.isNotEmpty()
        _preview.value = prev
    }

    fun setActive(id: Long) = viewModelScope.launch { colorProfiles.setActive(id) }

    /** Editor with the Values from [profile] open. */
    fun beginEdit(profile: ColorProfile) {
        _edit.value = EditState(
            baseProfileId = profile.id, name = profile.name,
            saturation = profile.saturation, contrast = profile.contrast, brightness = profile.brightness,
            blackPoint = profile.blackPoint, whitePoint = profile.whitePoint, gamma = profile.gamma,
            sharpenAmount = profile.sharpenAmount, sharpenRadius = profile.sharpenRadius,
            ditherMode = profile.ditherMode, ditherLevels = profile.ditherLevels, builtIn = profile.builtIn,
        )
    }

    /**
     * New, editable Profile-Draft open (still not saved, `baseProfileId = 0`).
     * Values from active Profile pre-filled, so man from the current Appearance (e.g. Go-7)
     * out continues. `builtIn = false` → Slider are active.
     */
    fun beginNewProfile() {
        val base = active.value
        _edit.value = EditState(
            baseProfileId = 0L, name = "",
            saturation = base.saturation, contrast = base.contrast, brightness = base.brightness,
            blackPoint = base.blackPoint, whitePoint = base.whitePoint, gamma = base.gamma,
            sharpenAmount = base.sharpenAmount, sharpenRadius = base.sharpenRadius,
            ditherMode = base.ditherMode, ditherLevels = base.ditherLevels, builtIn = false,
        )
    }

    fun cancelEdit() { _edit.value = null }

    fun updateSaturation(delta: Float) = mutate { it.copy(saturation = clamp(it.saturation + delta, ColorProfile.SATURATION_MIN, ColorProfile.SATURATION_MAX)) }
    fun updateContrast(delta: Float) = mutate { it.copy(contrast = clamp(it.contrast + delta, ColorProfile.CONTRAST_MIN, ColorProfile.CONTRAST_MAX)) }
    fun updateBrightness(delta: Float) = mutate { it.copy(brightness = clamp(it.brightness + delta, ColorProfile.BRIGHTNESS_MIN, ColorProfile.BRIGHTNESS_MAX)) }
    fun updateBlackPoint(delta: Float) = mutate { it.copy(blackPoint = clamp(it.blackPoint + delta, 0f, 0.4f)) }
    fun updateWhitePoint(delta: Float) = mutate { it.copy(whitePoint = clamp(it.whitePoint + delta, 0.6f, 1f)) }
    fun updateGamma(delta: Float) = mutate { it.copy(gamma = clamp(it.gamma + delta, 0.4f, 2.5f)) }
    fun updateSharpen(delta: Float) = mutate { it.copy(sharpenAmount = clamp(it.sharpenAmount + delta, 0f, 2f)) }
    fun updateSharpenRadius(delta: Int) = mutate { it.copy(sharpenRadius = (it.sharpenRadius + delta).coerceIn(1, 3)) }
    fun setDitherMode(mode: DitherMode) = mutate { it.copy(ditherMode = mode) }
    fun updateDitherLevels(delta: Int) = mutate { it.copy(ditherLevels = (it.ditherLevels + delta).coerceIn(2, 64)) }

    /** Current Editor-Values as new Custom-Profile save and active set. */
    fun saveAsNew(name: String) = viewModelScope.launch {
        val e = _edit.value ?: return@launch
        val id = colorProfiles.upsert(e.toProfile(id = 0L, name = name.ifBlank { "Profile" }))
        colorProfiles.setActive(id)
        _edit.value = null
    }

    /** Existing Custom-Profile update. */
    fun updateExisting() = viewModelScope.launch {
        val e = _edit.value ?: return@launch
        if (e.builtIn) return@launch
        colorProfiles.upsert(e.toProfile(id = e.baseProfileId, name = e.name))
        _edit.value = null
    }

    private fun EditState.toProfile(id: Long, name: String) = ColorProfile(
        id = id, name = name, saturation = saturation, contrast = contrast, brightness = brightness,
        blackPoint = blackPoint, whitePoint = whitePoint, gamma = gamma,
        sharpenAmount = sharpenAmount, sharpenRadius = sharpenRadius,
        ditherMode = ditherMode, ditherLevels = ditherLevels, builtIn = false,
    )

    fun delete(id: Long) = viewModelScope.launch {
        colorProfiles.delete(id)
        if (_edit.value?.baseProfileId == id) _edit.value = null
    }

    private fun mutate(f: (EditState) -> EditState) { _edit.value = _edit.value?.let(f) }
    private fun clamp(v: Float, lo: Float, hi: Float) = v.coerceIn(lo, hi)
}
