package com.example.data

import com.google.firebase.Timestamp
import java.util.UUID
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * In-memory-only [CompanionStore] used exclusively in `BuildConfig.DEBUG` builds
 * when launching the terrarium as a local guest via the hidden logo long-press.
 *
 * Performs zero Firestore reads or writes and discards all state on sign-out or app restart.
 */
class DebugGuestCompanionRepository(
    guestUserId: String = DEBUG_GUEST_USER_ID
) : CompanionStore {

    private val initialTimestamp = Timestamp.now()

    private val companionFlow = MutableStateFlow<CompanionProfile?>(
        CompanionProfile(
            id = CompanionRepository.MAIN_COMPANION_DOC_ID,
            userId = guestUserId,
            name = CompanionRepository.DEFAULT_COMPANION_NAME,
            auraColor = AuraColor.MOONBEAM.name,
            fullness = 85L,
            happiness = 88L,
            bondExp = 10L,
            bondLevel = 1L,
            petCount = 0L,
            feedCount = 0L,
            playCount = 0L,
            affectionTrait = 20L,
            curiosityTrait = 20L,
            calmTrait = 20L,
            favoriteTreat = "",
            equippedCharm = LightCharm.NONE.name,
            usualVisitPhase = "",
            createdAt = initialTimestamp,
            lastInteractionAt = initialTimestamp,
            updatedAt = initialTimestamp
        )
    )

    private val memoriesFlow = MutableStateFlow<List<MemoryEntry>>(emptyList())
    private val keepsakesFlow = MutableStateFlow<List<KeepsakeEntry>>(emptyList())

    override fun observeCompanion(userId: String): Flow<CompanionProfile?> =
        companionFlow.asStateFlow()

    override fun observeMemories(userId: String): Flow<List<MemoryEntry>> =
        memoriesFlow.asStateFlow()

    override fun observeKeepsakes(userId: String): Flow<List<KeepsakeEntry>> =
        keepsakesFlow.asStateFlow()

    override fun allocateKeepsakeId(userId: String): String =
        "guest_ks_${UUID.randomUUID().toString().replace("-", "").take(12)}"

    override suspend fun ensureCompanionExists(userId: String): Result<Unit> =
        Result.success(Unit)

    override suspend fun recordCareAction(
        userId: String,
        newFullness: Int,
        newHappiness: Int,
        newBondExp: Long,
        newBondLevel: Long,
        newPetCount: Long,
        newFeedCount: Long,
        newPlayCount: Long,
        newAffectionTrait: Long?,
        newCuriosityTrait: Long?,
        newCalmTrait: Long?,
        newFavoriteTreat: String?,
        newUsualVisitPhase: String?
    ): Result<Unit> {
        val now = Timestamp.now()
        companionFlow.update { current ->
            current?.copy(
                fullness = newFullness.coerceIn(0, 100).toLong(),
                happiness = newHappiness.coerceIn(0, 100).toLong(),
                bondExp = newBondExp.coerceIn(0L, 1_000_000L),
                bondLevel = newBondLevel.coerceIn(1L, 999L),
                petCount = newPetCount.coerceIn(0L, 1_000_000L),
                feedCount = newFeedCount.coerceIn(0L, 1_000_000L),
                playCount = newPlayCount.coerceIn(0L, 1_000_000L),
                affectionTrait = newAffectionTrait?.coerceIn(0L, 100L) ?: current.affectionTrait,
                curiosityTrait = newCuriosityTrait?.coerceIn(0L, 100L) ?: current.curiosityTrait,
                calmTrait = newCalmTrait?.coerceIn(0L, 100L) ?: current.calmTrait,
                favoriteTreat = if (newFavoriteTreat != null && (newFavoriteTreat.isEmpty() || TreatItem.entries.any { it.name == newFavoriteTreat })) {
                    newFavoriteTreat
                } else {
                    current.favoriteTreat
                },
                usualVisitPhase = if (newUsualVisitPhase != null && (newUsualVisitPhase.isEmpty() || TimeOfDayPhase.entries.any { it.name == newUsualVisitPhase })) {
                    newUsualVisitPhase
                } else {
                    current.usualVisitPhase
                },
                lastInteractionAt = now,
                updatedAt = now
            )
        }
        return Result.success(Unit)
    }

    override suspend fun updateProfile(
        userId: String,
        name: String,
        auraColor: AuraColor
    ): Result<Unit> {
        val trimmed = name.trim()
        if (trimmed.length !in 1..20) {
            return Result.failure(IllegalArgumentException("名前は1〜20文字にしてください。"))
        }
        val now = Timestamp.now()
        companionFlow.update { current ->
            current?.copy(
                name = trimmed,
                auraColor = auraColor.name,
                updatedAt = now
            )
        }
        return Result.success(Unit)
    }

    override suspend fun updateCharm(
        userId: String,
        charm: LightCharm
    ): Result<Unit> {
        val now = Timestamp.now()
        companionFlow.update { current ->
            current?.copy(
                equippedCharm = charm.name,
                updatedAt = now
            )
        }
        return Result.success(Unit)
    }

    override suspend fun addMemory(
        userId: String,
        category: MemoryCategory,
        message: String
    ): Result<Unit> {
        val trimmed = message.trim()
        if (trimmed.length !in 1..140) {
            return Result.failure(IllegalArgumentException("思い出は1〜140文字にしてください。"))
        }
        val entry = MemoryEntry(
            id = "guest_mem_${UUID.randomUUID().toString().replace("-", "").take(12)}",
            userId = userId,
            category = category.name,
            message = trimmed,
            createdAt = Timestamp.now()
        )
        memoriesFlow.update { list -> (listOf(entry) + list).take(40) }
        return Result.success(Unit)
    }

    override suspend fun deleteMemory(userId: String, memoryId: String): Result<Unit> {
        memoriesFlow.update { list -> list.filterNot { it.id == memoryId } }
        return Result.success(Unit)
    }

    override suspend fun addKeepsake(
        userId: String,
        kind: KeepsakeKind,
        seed: Long,
        tonePitchIndex: Long,
        documentId: String?
    ): Result<String> {
        val docId = documentId?.takeIf { it.isNotBlank() } ?: allocateKeepsakeId(userId)
        val entry = KeepsakeEntry(
            id = docId,
            userId = userId,
            kind = kind.name,
            seed = seed.coerceIn(0L, 999_999L),
            tonePitchIndex = tonePitchIndex.coerceIn(0L, 7L),
            collectedAt = Timestamp.now()
        )
        keepsakesFlow.update { list -> (listOf(entry) + list.filterNot { it.id == docId }).take(80) }
        return Result.success(docId)
    }

    override suspend fun deleteKeepsake(userId: String, keepsakeId: String): Result<Unit> {
        keepsakesFlow.update { list -> list.filterNot { it.id == keepsakeId } }
        return Result.success(Unit)
    }

    companion object {
        const val DEBUG_GUEST_USER_ID = "debug_guest_local"
    }
}
