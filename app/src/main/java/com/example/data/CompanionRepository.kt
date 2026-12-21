package com.example.data

import android.content.Context
import com.example.R
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

interface CompanionStore {
    fun observeCompanion(userId: String): Flow<CompanionProfile?>
    fun observeMemories(userId: String): Flow<List<MemoryEntry>>
    fun observeKeepsakes(userId: String): Flow<List<KeepsakeEntry>>
    fun allocateKeepsakeId(userId: String): String
    suspend fun ensureCompanionExists(userId: String): Result<Unit>
    suspend fun recordCareAction(
        userId: String,
        newFullness: Int,
        newHappiness: Int,
        newBondExp: Long,
        newBondLevel: Long,
        newPetCount: Long,
        newFeedCount: Long,
        newPlayCount: Long,
        newAffectionTrait: Long? = null,
        newCuriosityTrait: Long? = null,
        newCalmTrait: Long? = null,
        newFavoriteTreat: String? = null,
        newUsualVisitPhase: String? = null
    ): Result<Unit>
    suspend fun updateProfile(
        userId: String,
        name: String,
        auraColor: AuraColor
    ): Result<Unit>
    suspend fun updateCharm(
        userId: String,
        charm: LightCharm
    ): Result<Unit>
    suspend fun addMemory(
        userId: String,
        category: MemoryCategory,
        message: String
    ): Result<Unit>
    suspend fun deleteMemory(userId: String, memoryId: String): Result<Unit>
    suspend fun addKeepsake(
        userId: String,
        kind: KeepsakeKind,
        seed: Long,
        tonePitchIndex: Long,
        documentId: String? = null
    ): Result<String>
    suspend fun deleteKeepsake(userId: String, keepsakeId: String): Result<Unit>
}

class CompanionRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) : CompanionStore {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private fun requireSignedInOwner(expectedUserId: String): String {
        val uid = auth.currentUser?.uid
            ?: throw IllegalStateException("Googleアカウントでのサインインが必要です。")
        check(uid == expectedUserId) { "アカウントが切り替わったため操作を中断しました。" }
        return uid
    }

    private fun companionDocRef(userId: String) =
        db.collection("users").document(userId)
            .collection("companions").document(MAIN_COMPANION_DOC_ID)

    private fun memoriesCollection(userId: String) =
        db.collection("users").document(userId)
            .collection("memories")

    private fun keepsakesCollection(userId: String) =
        db.collection("users").document(userId)
            .collection("keepsakes")

    override fun observeCompanion(userId: String): Flow<CompanionProfile?> = flow {
        val uid = requireSignedInOwner(userId)
        val path = "users/$uid/companions/$MAIN_COMPANION_DOC_ID"
        emitAll(
            companionDocRef(uid)
                .snapshots()
                .map { snapshot ->
                    if (!snapshot.exists()) null
                    else snapshot.toObject(
                        CompanionProfile::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(exceptionToLog, OperationType.GET, path)
                    }
                    throw error
                }
        )
    }

    override fun observeMemories(userId: String): Flow<List<MemoryEntry>> = flow {
        val uid = requireSignedInOwner(userId)
        val path = "users/$uid/memories"
        emitAll(
            memoriesCollection(uid)
                .orderBy("createdAt", Query.Direction.DESCENDING)
                .limit(40)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        MemoryEntry::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(exceptionToLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    override fun observeKeepsakes(userId: String): Flow<List<KeepsakeEntry>> = flow {
        val uid = requireSignedInOwner(userId)
        val path = "users/$uid/keepsakes"
        emitAll(
            keepsakesCollection(uid)
                .orderBy("collectedAt", Query.Direction.DESCENDING)
                .limit(80)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        KeepsakeEntry::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(exceptionToLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    override fun allocateKeepsakeId(userId: String): String =
        keepsakesCollection(userId).document().id

    override suspend fun ensureCompanionExists(userId: String): Result<Unit> {
        val docPath = "users/$userId/companions/$MAIN_COMPANION_DOC_ID"
        return try {
            val uid = requireSignedInOwner(userId)
            val docRef = companionDocRef(uid)
            val existing = docRef.get().await()
            if (!existing.exists()) {
                val initialPayload = mapOf(
                    "userId" to uid,
                    "name" to DEFAULT_COMPANION_NAME,
                    "auraColor" to AuraColor.MOONBEAM.name,
                    "fullness" to 85L,
                    "happiness" to 88L,
                    "bondExp" to 10L,
                    "bondLevel" to 1L,
                    "petCount" to 0L,
                    "feedCount" to 0L,
                    "playCount" to 0L,
                    "affectionTrait" to 20L,
                    "curiosityTrait" to 20L,
                    "calmTrait" to 20L,
                    "favoriteTreat" to "",
                    "equippedCharm" to LightCharm.NONE.name,
                    "usualVisitPhase" to "",
                    "createdAt" to FieldValue.serverTimestamp(),
                    "lastInteractionAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                val firstMemoryRef = memoriesCollection(uid).document()
                val firstMemoryPayload = mapOf(
                    "userId" to uid,
                    "category" to MemoryCategory.MILESTONE.name,
                    "message" to "スマホの中に${DEFAULT_COMPANION_NAME}が住みはじめたよ",
                    "createdAt" to FieldValue.serverTimestamp()
                )
                db.batch()
                    .set(docRef, initialPayload)
                    .set(firstMemoryRef, firstMemoryPayload)
                    .commit()
                    .await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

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
        val docPath = "users/$userId/companions/$MAIN_COMPANION_DOC_ID"
        return try {
            val uid = requireSignedInOwner(userId)
            val safeFullness = newFullness.coerceIn(0, 100).toLong()
            val safeHappiness = newHappiness.coerceIn(0, 100).toLong()
            val safeExp = newBondExp.coerceIn(0L, 1_000_000L)
            val safeLevel = newBondLevel.coerceIn(1L, 999L)
            val safePet = newPetCount.coerceIn(0L, 1_000_000L)
            val safeFeed = newFeedCount.coerceIn(0L, 1_000_000L)
            val safePlay = newPlayCount.coerceIn(0L, 1_000_000L)

            val payload = mutableMapOf<String, Any>(
                "fullness" to safeFullness,
                "happiness" to safeHappiness,
                "bondExp" to safeExp,
                "bondLevel" to safeLevel,
                "petCount" to safePet,
                "feedCount" to safeFeed,
                "playCount" to safePlay,
                "lastInteractionAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (newAffectionTrait != null) {
                payload["affectionTrait"] = newAffectionTrait.coerceIn(0L, 100L)
            }
            if (newCuriosityTrait != null) {
                payload["curiosityTrait"] = newCuriosityTrait.coerceIn(0L, 100L)
            }
            if (newCalmTrait != null) {
                payload["calmTrait"] = newCalmTrait.coerceIn(0L, 100L)
            }
            if (newFavoriteTreat != null && (newFavoriteTreat.isEmpty() || TreatItem.entries.any { it.name == newFavoriteTreat })) {
                payload["favoriteTreat"] = newFavoriteTreat
            }
            if (newUsualVisitPhase != null && (newUsualVisitPhase.isEmpty() || TimeOfDayPhase.entries.any { it.name == newUsualVisitPhase })) {
                payload["usualVisitPhase"] = newUsualVisitPhase
            }

            companionDocRef(uid).update(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    override suspend fun updateProfile(
        userId: String,
        name: String,
        auraColor: AuraColor
    ): Result<Unit> {
        val docPath = "users/$userId/companions/$MAIN_COMPANION_DOC_ID"
        return try {
            val uid = requireSignedInOwner(userId)
            val trimmed = name.trim()
            require(trimmed.length in 1..20) { "名前は1〜20文字にしてください。" }
            companionDocRef(uid).update(
                mapOf(
                    "name" to trimmed,
                    "auraColor" to auraColor.name,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    override suspend fun updateCharm(
        userId: String,
        charm: LightCharm
    ): Result<Unit> {
        val docPath = "users/$userId/companions/$MAIN_COMPANION_DOC_ID"
        return try {
            val uid = requireSignedInOwner(userId)
            companionDocRef(uid).update(
                mapOf(
                    "equippedCharm" to charm.name,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    override suspend fun addMemory(
        userId: String,
        category: MemoryCategory,
        message: String
    ): Result<Unit> {
        val colPath = "users/$userId/memories"
        return try {
            val uid = requireSignedInOwner(userId)
            val trimmed = message.trim()
            require(trimmed.length in 1..140) { "思い出は1〜140文字にしてください。" }
            val docRef = memoriesCollection(uid).document()
            val payload = mapOf(
                "userId" to uid,
                "category" to category.name,
                "message" to trimmed,
                "createdAt" to FieldValue.serverTimestamp()
            )
            docRef.set(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, colPath)
            Result.failure(e)
        }
    }

    override suspend fun deleteMemory(userId: String, memoryId: String): Result<Unit> {
        val docPath = "users/$userId/memories/$memoryId"
        return try {
            val uid = requireSignedInOwner(userId)
            require(memoryId.isNotBlank()) { "削除対象のIDが不正です。" }
            memoriesCollection(uid).document(memoryId).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    override suspend fun addKeepsake(
        userId: String,
        kind: KeepsakeKind,
        seed: Long,
        tonePitchIndex: Long,
        documentId: String?
    ): Result<String> {
        val colPath = "users/$userId/keepsakes"
        return try {
            val uid = requireSignedInOwner(userId)
            val docRef = if (!documentId.isNullOrBlank()) {
                keepsakesCollection(uid).document(documentId)
            } else {
                keepsakesCollection(uid).document()
            }
            val safeSeed = seed.coerceIn(0L, 999_999L)
            val safePitch = tonePitchIndex.coerceIn(0L, 7L)
            val payload = mapOf(
                "userId" to uid,
                "kind" to kind.name,
                "seed" to safeSeed,
                "tonePitchIndex" to safePitch,
                "collectedAt" to FieldValue.serverTimestamp()
            )
            docRef.set(payload).await()
            Result.success(docRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, colPath)
            Result.failure(e)
        }
    }

    override suspend fun deleteKeepsake(userId: String, keepsakeId: String): Result<Unit> {
        val docPath = "users/$userId/keepsakes/$keepsakeId"
        return try {
            val uid = requireSignedInOwner(userId)
            require(keepsakeId.isNotBlank()) { "削除対象のIDが不正です。" }
            keepsakesCollection(uid).document(keepsakeId).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    companion object {
        const val MAIN_COMPANION_DOC_ID = "main"
        const val DEFAULT_COMPANION_NAME = "ルミ"
    }
}
