package com.example.core.automation

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

data class OverlayBounds(
    val left: Int,
    val top: Int,
    val right: Int,
    val bottom: Int,
) {
    val width: Int get() = (right - left).coerceAtLeast(0)
    val height: Int get() = (bottom - top).coerceAtLeast(0)
    val centerX: Float get() = (left + right) / 2f
    val centerY: Float get() = (top + bottom) / 2f
    val isValid: Boolean get() = width > 8 && height > 8
}

data class OverlayNodeCandidate(
    val label: String,
    val bounds: OverlayBounds,
    val clickable: Boolean,
    val editable: Boolean,
)

data class OverlayMarkerItem(
    val number: Int,
    val label: String,
    val bounds: OverlayBounds,
    val isEditable: Boolean = false,
)

data class OverlayHighlightTarget(
    val bounds: OverlayBounds,
    val label: String,
    val stepInstruction: String,
)

data class SaraOverlayState(
    val isOverlayEnabled: Boolean = true,
    val showNumberedMarkers: Boolean = false,
    val showPersistentVoicePill: Boolean = false,
    val isAccessibilityConnected: Boolean = false,
    val activePackage: String = "",
    val isSecuredWindow: Boolean = false,
    val markers: List<OverlayMarkerItem> = emptyList(),
    val activeTarget: OverlayHighlightTarget? = null,
    val guidanceBanner: String = "",
    val lastVoiceInstruction: String = "",
    val isTaskActive: Boolean = false,
)

class SaraOverlayController {

    private val _state = MutableStateFlow(SaraOverlayState())
    val state: StateFlow<SaraOverlayState> = _state.asStateFlow()

    fun setOverlayEnabled(enabled: Boolean) {
        _state.update {
            it.copy(
                isOverlayEnabled = enabled,
                activeTarget = if (enabled) it.activeTarget else null,
                guidanceBanner = if (enabled) it.guidanceBanner else "",
            )
        }
    }

    fun setShowPersistentVoicePill(show: Boolean) {
        _state.update { it.copy(showPersistentVoicePill = show) }
    }

    fun setShowNumberedMarkers(show: Boolean) {
        _state.update {
            it.copy(
                showNumberedMarkers = show,
                guidanceBanner = if (show && it.guidanceBanner.isBlank()) {
                    "Screen Markers ON • Boliye: 'Number 1 dabao'"
                } else if (!show && !it.isTaskActive) {
                    ""
                } else {
                    it.guidanceBanner
                },
            )
        }
    }

    fun updateAccessibilityStatus(connected: Boolean, activePackage: String) {
        _state.update {
            it.copy(
                isAccessibilityConnected = connected,
                activePackage = activePackage,
                markers = if (connected) it.markers else emptyList(),
            )
        }
    }

    fun updateMarkersFromNodes(
        nodes: List<OverlayNodeCandidate>,
        isSecuredWindow: Boolean,
    ) {
        if (isSecuredWindow) {
            _state.update {
                it.copy(
                    isSecuredWindow = true,
                    markers = emptyList(),
                    activeTarget = null,
                    guidanceBanner = "Protected / Password screen — SARA Overlay paused",
                )
            }
            return
        }

        val interactive = nodes
            .filter { (it.clickable || it.editable) && it.bounds.isValid }
            .distinctBy { "${it.bounds.left / 14}_${it.bounds.top / 14}_${it.label.take(12)}" }
            .take(36)
            .mapIndexed { idx, candidate ->
                OverlayMarkerItem(
                    number = idx + 1,
                    label = candidate.label.ifBlank { if (candidate.editable) "Input Box" else "Item ${idx + 1}" },
                    bounds = candidate.bounds,
                    isEditable = candidate.editable,
                )
            }

        _state.update {
            it.copy(
                isSecuredWindow = false,
                markers = interactive,
            )
        }
    }

    fun findMarker(number: Int): OverlayMarkerItem? =
        _state.value.markers.firstOrNull { it.number == number }

    fun showTargetHighlight(
        bounds: OverlayBounds,
        label: String,
        stepInstruction: String,
    ) {
        if (!bounds.isValid) return
        _state.update {
            it.copy(
                activeTarget = OverlayHighlightTarget(bounds, label, stepInstruction),
                guidanceBanner = stepInstruction,
                isTaskActive = true,
            )
        }
    }

    fun showGuidance(
        banner: String,
        voiceInstruction: String = "",
        isTaskActive: Boolean = true,
    ) {
        _state.update {
            it.copy(
                guidanceBanner = banner,
                lastVoiceInstruction = voiceInstruction.ifBlank { it.lastVoiceInstruction },
                isTaskActive = isTaskActive,
            )
        }
    }

    fun clearTaskOverlay(clearMarkersToo: Boolean = false) {
        _state.update {
            it.copy(
                activeTarget = null,
                guidanceBanner = if (!clearMarkersToo && it.showNumberedMarkers) {
                    "Screen Markers ON • Boliye: 'Number 1 dabao'"
                } else {
                    ""
                },
                isTaskActive = false,
                showNumberedMarkers = if (clearMarkersToo) false else it.showNumberedMarkers,
            )
        }
    }
}
