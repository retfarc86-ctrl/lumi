package com.example.ui.sanctuary

import kotlin.math.abs

/**
 * Pure Kotlin controller for keepsake shelf glissando ("wind-chime / xylophone") playback.
 * - Prevents duplicate re-triggering while the finger jitters within the same fragment.
 * - Enforces a minimum inter-note interval (default 75ms) so fast sweeps stay musical.
 */
internal class KeepsakeShelfGlissandoController(
    val minIntervalMs: Long = DEFAULT_MIN_INTERVAL_MS
) {
    var currentItemKey: String? = null
        private set

    private var lastTriggerMs: Long = Long.MIN_VALUE

    fun resetPointer() {
        currentItemKey = null
    }

    fun evaluateMove(hoveredItemKey: String?, nowMs: Long): Boolean {
        if (hoveredItemKey == null) {
            currentItemKey = null
            return false
        }
        if (hoveredItemKey == currentItemKey) {
            return false
        }
        if (lastTriggerMs != Long.MIN_VALUE && (nowMs - lastTriggerMs) < minIntervalMs) {
            // Keep currentItemKey unchanged so if the finger lingers until the interval elapses
            // it can still ring cleanly on the next move event.
            return false
        }
        currentItemKey = hoveredItemKey
        lastTriggerMs = nowMs
        return true
    }

    companion object {
        const val DEFAULT_MIN_INTERVAL_MS = 75L
    }
}

/**
 * Resolves whether a drag crossing touch slop on the keepsake shelf should enter glissando mode
 * or yield to vertical scrolling.
 */
internal fun shouldCaptureShelfGlissando(
    dx: Float,
    dy: Float,
    canVerticallyScroll: Boolean
): Boolean {
    if (!canVerticallyScroll) return true
    return abs(dx) * 1.45f >= abs(dy)
}
