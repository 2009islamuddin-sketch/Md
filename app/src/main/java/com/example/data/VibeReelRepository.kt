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
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import java.util.UUID
import kotlin.coroutines.cancellation.CancellationException

class VibeReelRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth,
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private fun requireUserId(): String {
        return auth.currentUser?.uid?.takeIf { it.isNotBlank() }
            ?: throw IllegalStateException("User must be signed in with Google before accessing Firestore.")
    }

    fun observeProfile(userId: String): Flow<UserProfile?> {
        if (userId.isBlank()) return emptyFlow()
        val path = "users/$userId"
        return db.collection("users").document(userId)
            .snapshots()
            .map { snapshot ->
                if (snapshot.exists()) {
                    snapshot.toObject(UserProfile::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                } else {
                    null
                }
            }
            .catch { error ->
                logFlowErrorIfSignedIn(error, OperationType.GET, path, userId)
                throw error
            }
    }

    fun observeUserReels(userId: String): Flow<List<UserReel>> {
        if (userId.isBlank()) return emptyFlow()
        val path = "users/$userId/reels"
        return db.collection("users").document(userId).collection("reels")
            .orderBy("createdAt", Query.Direction.DESCENDING)
            .snapshots()
            .map { snapshot ->
                snapshot.toObjects(UserReel::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            }
            .catch { error ->
                logFlowErrorIfSignedIn(error, OperationType.LIST, path, userId)
                throw error
            }
    }

    fun observeInteractions(userId: String): Flow<Map<String, ReelInteraction>> {
        if (userId.isBlank()) return emptyFlow()
        val path = "users/$userId/interactions"
        return db.collection("users").document(userId).collection("interactions")
            .snapshots()
            .map { snapshot ->
                snapshot.toObjects(ReelInteraction::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    .associateBy { it.reelId }
            }
            .catch { error ->
                logFlowErrorIfSignedIn(error, OperationType.LIST, path, userId)
                throw error
            }
    }

    fun observeComments(userId: String): Flow<List<ReelComment>> {
        if (userId.isBlank()) return emptyFlow()
        val path = "users/$userId/comments"
        return db.collection("users").document(userId).collection("comments")
            .orderBy("createdAt", Query.Direction.DESCENDING)
            .snapshots()
            .map { snapshot ->
                snapshot.toObjects(ReelComment::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            }
            .catch { error ->
                logFlowErrorIfSignedIn(error, OperationType.LIST, path, userId)
                throw error
            }
    }

    fun observeFollowing(userId: String): Flow<Set<String>> {
        if (userId.isBlank()) return emptyFlow()
        val path = "users/$userId/following"
        return db.collection("users").document(userId).collection("following")
            .snapshots()
            .map { snapshot ->
                snapshot.toObjects(FollowRecord::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    .map { it.creatorId }
                    .toSet()
            }
            .catch { error ->
                logFlowErrorIfSignedIn(error, OperationType.LIST, path, userId)
                throw error
            }
    }

    private fun logFlowErrorIfSignedIn(
        error: Throwable,
        operationType: OperationType,
        path: String,
        expectedUid: String,
    ) {
        val firestoreError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (firestoreError == null && error is CancellationException) throw error
        val exceptionToLog = firestoreError ?: (error as? Exception)
        if (exceptionToLog != null && auth.currentUser?.uid == expectedUid) {
            handleFirestoreError(exceptionToLog, operationType, path)
        }
    }

    suspend fun ensureUserProfile(
        displayName: String?,
        email: String?,
        avatarUrl: String?,
    ): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}"
        return try {
            val uid = requireUserId()
            val docRef = db.collection("users").document(uid)
            docPath = docRef.path
            val existing = docRef.get().await()
            val safeName = displayName?.trim()?.takeIf { it.isNotEmpty() }?.take(50) ?: "VibeReel Creator"
            val safeEmail = email?.trim()?.takeIf { it.isNotEmpty() }?.take(320)
            val safeAvatar = avatarUrl?.trim()?.takeIf { it.isNotEmpty() }?.take(500)

            if (!existing.exists()) {
                val sanitizedHandleBody = safeName.lowercase()
                    .replace(Regex("[^a-z0-9_]"), "")
                    .ifEmpty { "creator" }
                    .take(22)
                val safeHandle = "@$sanitizedHandleBody"

                val payload = buildMap<String, Any> {
                    put("userId", uid)
                    put("displayName", safeName)
                    put("handle", safeHandle)
                    if (!safeEmail.isNullOrBlank()) {
                        put("email", safeEmail)
                    }
                    put("bio", "Sharing short reels on VibeReel")
                    if (!safeAvatar.isNullOrBlank()) {
                        put("avatarUrl", safeAvatar)
                    }
                    put("createdAt", FieldValue.serverTimestamp())
                    put("updatedAt", FieldValue.serverTimestamp())
                }
                docRef.set(payload).await()
            } else {
                val updates = mutableMapOf<String, Any>()
                val existingName = existing.getString("displayName").orEmpty()
                val existingEmail = existing.getString("email").orEmpty()
                val existingAvatar = existing.getString("avatarUrl").orEmpty()

                if ((existingName.isBlank() || existingName == "VibeReel Creator") && safeName != "VibeReel Creator") {
                    updates["displayName"] = safeName
                }
                if (existingEmail.isBlank() && !safeEmail.isNullOrBlank()) {
                    updates["email"] = safeEmail
                }
                if (existingAvatar.isBlank() && !safeAvatar.isNullOrBlank()) {
                    updates["avatarUrl"] = safeAvatar
                }
                if (updates.isNotEmpty()) {
                    updates["updatedAt"] = FieldValue.serverTimestamp()
                    docRef.update(updates).await()
                }
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun updateProfile(
        displayName: String,
        handle: String,
        bio: String,
    ): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}"
        return try {
            val uid = requireUserId()
            val trimmedName = displayName.trim()
            val normalizedHandle = handle.trim().let { if (it.startsWith("@")) it else "@$it" }
            val trimmedBio = bio.trim()

            require(trimmedName.length in 1..50) { "Display name must be 1 to 50 characters." }
            require(normalizedHandle.length in 2..30) { "Handle must be 2 to 30 characters." }
            require(trimmedBio.length <= 160) { "Bio must be 160 characters or fewer." }

            val docRef = db.collection("users").document(uid)
            docPath = docRef.path
            docRef.update(
                mapOf(
                    "displayName" to trimmedName,
                    "handle" to normalizedHandle,
                    "bio" to trimmedBio,
                    "updatedAt" to FieldValue.serverTimestamp(),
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

    suspend fun publishReel(
        caption: String,
        hashtags: String,
        videoUri: String,
        soundTitle: String,
        category: ReelCategory,
    ): Result<String> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/reels"
        return try {
            val uid = requireUserId()
            val trimmedCaption = caption.trim()
            val trimmedHashtags = hashtags.trim().take(120)
            val trimmedVideoUri = videoUri.trim()
            val trimmedSound = soundTitle.trim().ifEmpty { "Original Audio" }.take(80)

            require(trimmedCaption.length in 1..220) { "Caption must be 1 to 220 characters." }
            require(trimmedVideoUri.length in 1..500) { "Please select or record a valid video." }

            val reelId = "reel_${UUID.randomUUID().toString().replace("-", "").take(16)}"
            val docRef = db.collection("users").document(uid).collection("reels").document(reelId)
            docPath = docRef.path

            val payload = buildMap<String, Any> {
                put("userId", uid)
                put("caption", trimmedCaption)
                if (trimmedHashtags.isNotEmpty()) {
                    put("hashtags", trimmedHashtags)
                }
                put("videoUri", trimmedVideoUri)
                put("soundTitle", trimmedSound)
                put("category", category.label)
                put("likesCount", 0L)
                put("commentsCount", 0L)
                put("createdAt", FieldValue.serverTimestamp())
                put("updatedAt", FieldValue.serverTimestamp())
            }
            docRef.set(payload).await()
            Result.success(reelId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun deleteUserReel(reelId: String): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/reels/$reelId"
        return try {
            val uid = requireUserId()
            require(reelId.isNotBlank()) { "Reel ID cannot be blank." }
            val docRef = db.collection("users").document(uid).collection("reels").document(reelId)
            docPath = docRef.path
            docRef.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    suspend fun toggleLike(
        reelId: String,
        newLiked: Boolean,
        currentSaved: Boolean,
        isOwnReel: Boolean,
        currentOwnLikes: Long = 0L,
    ): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/interactions/$reelId"
        return try {
            val uid = requireUserId()
            require(reelId.isNotBlank() && reelId.length <= 128) { "Invalid reel ID." }
            val interactionRef = db.collection("users").document(uid)
                .collection("interactions").document(reelId)
            docPath = interactionRef.path

            val snapshot = interactionRef.get().await()
            if (snapshot.exists()) {
                interactionRef.update(
                    mapOf(
                        "liked" to newLiked,
                        "saved" to currentSaved,
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                ).await()
            } else {
                interactionRef.set(
                    mapOf(
                        "userId" to uid,
                        "reelId" to reelId,
                        "liked" to newLiked,
                        "saved" to currentSaved,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                ).await()
            }

            if (isOwnReel) {
                val ownReelRef = db.collection("users").document(uid)
                    .collection("reels").document(reelId)
                val updatedCount = if (newLiked) currentOwnLikes + 1L else maxOf(0L, currentOwnLikes - 1L)
                ownReelRef.update(
                    mapOf(
                        "likesCount" to updatedCount,
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docPath)
            Result.failure(e)
        }
    }

    suspend fun toggleSave(
        reelId: String,
        currentLiked: Boolean,
        newSaved: Boolean,
    ): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/interactions/$reelId"
        return try {
            val uid = requireUserId()
            require(reelId.isNotBlank() && reelId.length <= 128) { "Invalid reel ID." }
            val interactionRef = db.collection("users").document(uid)
                .collection("interactions").document(reelId)
            docPath = interactionRef.path

            val snapshot = interactionRef.get().await()
            if (snapshot.exists()) {
                interactionRef.update(
                    mapOf(
                        "liked" to currentLiked,
                        "saved" to newSaved,
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                ).await()
            } else {
                interactionRef.set(
                    mapOf(
                        "userId" to uid,
                        "reelId" to reelId,
                        "liked" to currentLiked,
                        "saved" to newSaved,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docPath)
            Result.failure(e)
        }
    }

    suspend fun toggleFollow(
        creatorId: String,
        creatorHandle: String,
        creatorName: String,
        currentlyFollowing: Boolean,
    ): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/following/$creatorId"
        return try {
            val uid = requireUserId()
            require(creatorId.isNotBlank() && creatorId.length <= 128) { "Invalid creator ID." }
            val followRef = db.collection("users").document(uid)
                .collection("following").document(creatorId)
            docPath = followRef.path

            if (currentlyFollowing) {
                followRef.delete().await()
            } else {
                val safeHandle = creatorHandle.trim().take(30).let {
                    if (it.length >= 2) it else "@creator"
                }
                val safeName = creatorName.trim().take(50).ifEmpty { "Creator" }
                followRef.set(
                    mapOf(
                        "userId" to uid,
                        "creatorId" to creatorId,
                        "creatorHandle" to safeHandle,
                        "creatorName" to safeName,
                        "createdAt" to FieldValue.serverTimestamp(),
                    )
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docPath)
            Result.failure(e)
        }
    }

    suspend fun addComment(
        reelId: String,
        authorName: String,
        authorHandle: String,
        text: String,
        isOwnReel: Boolean,
        currentOwnComments: Long = 0L,
    ): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/comments"
        return try {
            val uid = requireUserId()
            val trimmedText = text.trim()
            require(reelId.isNotBlank() && reelId.length <= 128) { "Invalid reel ID." }
            require(trimmedText.length in 1..280) { "Comment must be 1 to 280 characters." }

            val safeName = authorName.trim().take(50).ifEmpty { "Creator" }
            val safeHandle = authorHandle.trim().take(30).let {
                if (it.length >= 2) it else "@creator"
            }
            val commentId = "cmt_${UUID.randomUUID().toString().replace("-", "").take(16)}"
            val commentRef = db.collection("users").document(uid)
                .collection("comments").document(commentId)
            docPath = commentRef.path

            commentRef.set(
                mapOf(
                    "userId" to uid,
                    "reelId" to reelId,
                    "authorName" to safeName,
                    "authorHandle" to safeHandle,
                    "text" to trimmedText,
                    "createdAt" to FieldValue.serverTimestamp(),
                )
            ).await()

            if (isOwnReel) {
                val ownReelRef = db.collection("users").document(uid)
                    .collection("reels").document(reelId)
                ownReelRef.update(
                    mapOf(
                        "commentsCount" to currentOwnComments + 1L,
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun deleteComment(
        commentId: String,
        reelId: String,
        isOwnReel: Boolean,
        currentOwnComments: Long = 0L,
    ): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/comments/$commentId"
        return try {
            val uid = requireUserId()
            require(commentId.isNotBlank()) { "Comment ID cannot be blank." }
            val commentRef = db.collection("users").document(uid)
                .collection("comments").document(commentId)
            docPath = commentRef.path
            commentRef.delete().await()

            if (isOwnReel) {
                val ownReelRef = db.collection("users").document(uid)
                    .collection("reels").document(reelId)
                ownReelRef.update(
                    mapOf(
                        "commentsCount" to maxOf(0L, currentOwnComments - 1L),
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }
}
