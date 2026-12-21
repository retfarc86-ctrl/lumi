package com.example.data

import kotlin.random.Random

/**
 * Pure Kotlin phases for the 25-minute non-verbal "Incense of Light" ritual.
 */
enum class IncensePhase {
    OFF,
    PREPARING,
    AWAITING_IGNITION,
    BURNING,
    COMPLETED
}

/**
 * One-shot lifecycle events emitted by [IncenseOfLightStateMachine].
 */
enum class IncenseTransitionEvent {
    NONE,
    STARTED_PREPARING,
    PLANTED,
    READY_FOR_IGNITION,
    IGNITED,
    SWAPPED_KEEPSAKE,
    EXTINGUISHED,
    COMPLETED,
    CANCELLED,
    TIMED_OUT,
    FINISHED_TO_OFF
}

/**
 * Immutable state snapshot for the Incense of Light state machine.
 * Uses real elapsed-realtime timestamps while burning so progress stays exact
 * even when the app moves temporarily to the background.
 */
data class IncenseOfLightState(
    val phase: IncensePhase = IncensePhase.OFF,
    val keepsake: KeepsakeEntry? = null,
    val keepsakeCollectedMillis: Long = 0L,
    val preparingElapsedMs: Long = 0L,
    val preparingPlantedEmitted: Boolean = false,
    val awaitingStartedAtMs: Long = 0L,
    val startedAtElapsedRealtimeMs: Long = 0L,
    val burningProgress: Float = 0f,
    val completedStartedAtMs: Long = 0L,
    val completedRemainingFraction: Float = 1f,
    val lastKeepsakeId: String? = null,
    val swapNonce: Long = 0L
) {
    val isSessionActive: Boolean
        get() = phase != IncensePhase.OFF

    val isBurning: Boolean
        get() = phase == IncensePhase.BURNING

    val isLampAtmosphereActive: Boolean
        get() = phase == IncensePhase.BURNING || phase == IncensePhase.COMPLETED

    val preparingProgress: Float
        get() = (preparingElapsedMs.toFloat() / IncenseOfLightStateMachine.PREPARING_DURATION_MS.toFloat())
            .coerceIn(0f, 1f)
}

data class IncenseTransitionResult(
    val state: IncenseOfLightState,
    val events: List<IncenseTransitionEvent> = emptyList()
)

/**
 * Pure Kotlin state machine for the "Incense of Light" collaborative ritual:
 * OFF -> PREPARING (2.2s) -> AWAITING_IGNITION (50s timeout) -> BURNING (25m exact) -> COMPLETED (4.5s linger) -> OFF
 */
object IncenseOfLightStateMachine {
    const val PREPARING_DURATION_MS = 2_200L
    const val PLANT_MOMENT_MS = 1_500L
    const val AWAITING_IGNITION_TIMEOUT_MS = 50_000L
    const val BURNING_DURATION_MS = 1_500_000L // 25 minutes fixed
    const val COMPLETED_LINGER_MS = 4_500L
    const val IGNITION_HOLD_DURATION_SEC = 0.95f

    fun startPreparing(
        current: IncenseOfLightState,
        chosenKeepsake: KeepsakeEntry?,
        collectedMillis: Long
    ): IncenseTransitionResult {
        if (current.phase != IncensePhase.OFF) {
            return IncenseTransitionResult(current)
        }
        val next = IncenseOfLightState(
            phase = IncensePhase.PREPARING,
            keepsake = chosenKeepsake,
            keepsakeCollectedMillis = if (chosenKeepsake != null) collectedMillis else 0L,
            preparingElapsedMs = 0L,
            preparingPlantedEmitted = false,
            awaitingStartedAtMs = 0L,
            startedAtElapsedRealtimeMs = 0L,
            burningProgress = 0f,
            completedStartedAtMs = 0L,
            completedRemainingFraction = 1f,
            lastKeepsakeId = chosenKeepsake?.id?.takeIf { it.isNotBlank() } ?: current.lastKeepsakeId,
            swapNonce = current.swapNonce
        )
        return IncenseTransitionResult(
            state = next,
            events = listOf(IncenseTransitionEvent.STARTED_PREPARING)
        )
    }

    fun tick(
        current: IncenseOfLightState,
        deltaMs: Long,
        nowElapsedRealtimeMs: Long,
        isForeground: Boolean = true
    ): IncenseTransitionResult {
        return when (current.phase) {
            IncensePhase.OFF -> IncenseTransitionResult(current)

            IncensePhase.PREPARING -> {
                val safeDelta = deltaMs.coerceAtLeast(0L)
                val nextElapsed = current.preparingElapsedMs + safeDelta
                val emittedEvents = mutableListOf<IncenseTransitionEvent>()
                var plantedEmitted = current.preparingPlantedEmitted
                if (!plantedEmitted && nextElapsed >= PLANT_MOMENT_MS) {
                    plantedEmitted = true
                    emittedEvents.add(IncenseTransitionEvent.PLANTED)
                }
                if (nextElapsed >= PREPARING_DURATION_MS) {
                    emittedEvents.add(IncenseTransitionEvent.READY_FOR_IGNITION)
                    IncenseTransitionResult(
                        state = current.copy(
                            phase = IncensePhase.AWAITING_IGNITION,
                            preparingElapsedMs = PREPARING_DURATION_MS,
                            preparingPlantedEmitted = plantedEmitted,
                            awaitingStartedAtMs = nowElapsedRealtimeMs
                        ),
                        events = emittedEvents
                    )
                } else {
                    IncenseTransitionResult(
                        state = current.copy(
                            preparingElapsedMs = nextElapsed,
                            preparingPlantedEmitted = plantedEmitted
                        ),
                        events = emittedEvents
                    )
                }
            }

            IncensePhase.AWAITING_IGNITION -> {
                val elapsed = (nowElapsedRealtimeMs - current.awaitingStartedAtMs).coerceAtLeast(0L)
                if (elapsed >= AWAITING_IGNITION_TIMEOUT_MS) {
                    IncenseTransitionResult(
                        state = IncenseOfLightState(lastKeepsakeId = current.lastKeepsakeId),
                        events = listOf(IncenseTransitionEvent.TIMED_OUT)
                    )
                } else {
                    IncenseTransitionResult(current)
                }
            }

            IncensePhase.BURNING -> {
                val elapsed = (nowElapsedRealtimeMs - current.startedAtElapsedRealtimeMs).coerceAtLeast(0L)
                val progress = (elapsed.toFloat() / BURNING_DURATION_MS.toFloat()).coerceIn(0f, 1f)
                if (elapsed >= BURNING_DURATION_MS) {
                    if (isForeground) {
                        IncenseTransitionResult(
                            state = current.copy(
                                phase = IncensePhase.COMPLETED,
                                burningProgress = 1f,
                                completedStartedAtMs = nowElapsedRealtimeMs,
                                completedRemainingFraction = 1f
                            ),
                            events = listOf(IncenseTransitionEvent.COMPLETED)
                        )
                    } else {
                        // Hold at full progress while backgrounded so resume plays completion cleanly
                        IncenseTransitionResult(
                            state = current.copy(burningProgress = 1f)
                        )
                    }
                } else {
                    IncenseTransitionResult(
                        state = current.copy(burningProgress = progress)
                    )
                }
            }

            IncensePhase.COMPLETED -> {
                val elapsed = (nowElapsedRealtimeMs - current.completedStartedAtMs).coerceAtLeast(0L)
                if (elapsed >= COMPLETED_LINGER_MS) {
                    IncenseTransitionResult(
                        state = IncenseOfLightState(lastKeepsakeId = current.lastKeepsakeId),
                        events = listOf(IncenseTransitionEvent.FINISHED_TO_OFF)
                    )
                } else {
                    val remaining = (1f - elapsed.toFloat() / COMPLETED_LINGER_MS.toFloat()).coerceIn(0f, 1f)
                    IncenseTransitionResult(
                        state = current.copy(
                            burningProgress = 1f,
                            completedRemainingFraction = remaining
                        )
                    )
                }
            }
        }
    }

    fun ignite(
        current: IncenseOfLightState,
        nowElapsedRealtimeMs: Long
    ): IncenseTransitionResult {
        if (current.phase != IncensePhase.AWAITING_IGNITION) {
            return IncenseTransitionResult(current)
        }
        return IncenseTransitionResult(
            state = current.copy(
                phase = IncensePhase.BURNING,
                startedAtElapsedRealtimeMs = nowElapsedRealtimeMs,
                burningProgress = 0f
            ),
            events = listOf(IncenseTransitionEvent.IGNITED)
        )
    }

    fun extinguishOrCancel(current: IncenseOfLightState): IncenseTransitionResult {
        val next = IncenseOfLightState(lastKeepsakeId = current.lastKeepsakeId)
        return when (current.phase) {
            IncensePhase.BURNING -> IncenseTransitionResult(next, listOf(IncenseTransitionEvent.EXTINGUISHED))
            IncensePhase.PREPARING,
            IncensePhase.AWAITING_IGNITION -> IncenseTransitionResult(next, listOf(IncenseTransitionEvent.CANCELLED))
            IncensePhase.COMPLETED -> IncenseTransitionResult(next, listOf(IncenseTransitionEvent.FINISHED_TO_OFF))
            IncensePhase.OFF -> IncenseTransitionResult(current)
        }
    }

    fun swapKeepsake(
        current: IncenseOfLightState,
        replacement: KeepsakeEntry?,
        collectedMillis: Long,
        nonce: Long
    ): IncenseTransitionResult {
        if (current.phase != IncensePhase.AWAITING_IGNITION && current.phase != IncensePhase.BURNING) {
            return IncenseTransitionResult(current)
        }
        if (replacement == null) {
            return IncenseTransitionResult(current)
        }
        val currentKey = current.keepsake?.id?.takeIf { it.isNotBlank() }
        val replacementKey = replacement.id.takeIf { it.isNotBlank() }
        if (currentKey != null && replacementKey != null && currentKey == replacementKey) {
            return IncenseTransitionResult(current)
        }
        return IncenseTransitionResult(
            state = current.copy(
                keepsake = replacement,
                keepsakeCollectedMillis = collectedMillis,
                lastKeepsakeId = replacementKey ?: current.lastKeepsakeId,
                swapNonce = nonce
            ),
            events = listOf(IncenseTransitionEvent.SWAPPED_KEEPSAKE)
        )
    }
}

/**
 * Autonomously selects a single keepsake from the shelf for Lumi to borrow beside the incense.
 * Never removes or consumes the entry. Returns null if the shelf is empty or if [excludeId]
 * filters out the only available keepsake.
 */
fun selectWeightedIncenseKeepsake(
    keepsakes: List<KeepsakeEntry>,
    phase: TimeOfDayPhase,
    weather: WeatherAmbience,
    mood: CompanionMood,
    innerMood: InnerMoodState = InnerMoodState(),
    isCharging: Boolean = false,
    previousId: String? = null,
    excludeId: String? = null,
    randomRoll: () -> Float = { Random.nextFloat() }
): KeepsakeEntry? {
    if (keepsakes.isEmpty()) return null
    val candidates = if (excludeId != null) {
        keepsakes.filter { it.id != excludeId }
    } else {
        keepsakes
    }
    if (candidates.isEmpty()) return null

    val weights = FloatArray(candidates.size)
    var totalWeight = 0f

    for (i in candidates.indices) {
        val entry = candidates[i]
        val kind = entry.resolvedKind()
        var w = if (kind == KeepsakeKind.SEASON_CRYSTAL) 14f else 12f

        when (phase) {
            TimeOfDayPhase.MORNING -> when (kind) {
                KeepsakeKind.DAWN_DEW -> w += 26f
                KeepsakeKind.NOON_PRISM -> w += 6f
                else -> Unit
            }
            TimeOfDayPhase.DAY -> when (kind) {
                KeepsakeKind.NOON_PRISM -> w += 26f
                KeepsakeKind.DAWN_DEW -> w += 6f
                else -> Unit
            }
            TimeOfDayPhase.DUSK -> when (kind) {
                KeepsakeKind.DUSK_PETAL -> w += 26f
                KeepsakeKind.LAMP_EMBER -> w += 10f
                else -> Unit
            }
            TimeOfDayPhase.NIGHT -> when (kind) {
                KeepsakeKind.MIDNIGHT_STAR -> w += 24f
                KeepsakeKind.LAMP_EMBER -> w += 22f
                else -> Unit
            }
        }

        when (weather) {
            WeatherAmbience.GENTLE_RAIN -> when (kind) {
                KeepsakeKind.DAWN_DEW -> w += 18f
                KeepsakeKind.LAMP_EMBER -> w += 16f
                KeepsakeKind.SEASON_CRYSTAL -> w += 12f
                else -> Unit
            }
            WeatherAmbience.WINTER_SNOW -> when (kind) {
                KeepsakeKind.SEASON_CRYSTAL -> w += 20f
                KeepsakeKind.LAMP_EMBER -> w += 16f
                KeepsakeKind.DAWN_DEW -> w += 10f
                else -> Unit
            }
            WeatherAmbience.SAKURA,
            WeatherAmbience.FIREFLY_BREEZE,
            WeatherAmbience.AUTUMN_LEAVES -> if (kind == KeepsakeKind.SEASON_CRYSTAL) w += 16f
            WeatherAmbience.CLEAR -> when (kind) {
                KeepsakeKind.NOON_PRISM, KeepsakeKind.MIDNIGHT_STAR -> w += 6f
                else -> Unit
            }
        }

        if (isCharging && kind == KeepsakeKind.CHARGE_AMBER) {
            w += 24f
        }

        if (mood == CompanionMood.SLEEPY || innerMood.serenity >= 0.65f) {
            when (kind) {
                KeepsakeKind.LAMP_EMBER -> w += 12f
                KeepsakeKind.MIDNIGHT_STAR -> w += 10f
                else -> Unit
            }
        }
        if (mood == CompanionMood.PLAYFUL || mood == CompanionMood.BLISSFUL || innerMood.playfulness >= 0.65f) {
            when (kind) {
                KeepsakeKind.NOON_PRISM, KeepsakeKind.SEASON_CRYSTAL -> w += 10f
                else -> Unit
            }
        }
        if (mood == CompanionMood.CALM || innerMood.clinginess >= 0.62f) {
            when (kind) {
                KeepsakeKind.DUSK_PETAL -> w += 10f
                KeepsakeKind.LAMP_EMBER -> w += 8f
                else -> Unit
            }
        }

        if (previousId != null && entry.id == previousId) {
            w *= 0.28f
        }

        weights[i] = w.coerceAtLeast(0.5f)
        totalWeight += weights[i]
    }

    var cursor = randomRoll().coerceIn(0f, 1f) * totalWeight.coerceAtLeast(1f)
    for (i in candidates.indices) {
        cursor -= weights[i]
        if (cursor <= 0f) return candidates[i]
    }
    return candidates.last()
}
