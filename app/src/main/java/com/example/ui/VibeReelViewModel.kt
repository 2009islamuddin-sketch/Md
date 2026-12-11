package com.example.ui

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.FeedReel
import com.example.data.FeedTab
import com.example.data.FollowRecord
import com.example.data.ReelCategory
import com.example.data.ReelComment
import com.example.data.ReelInteraction
import com.example.data.SampleFeedCatalog
import com.example.data.UiComment
import com.example.data.UiState
import com.example.data.UserProfile
import com.example.data.UserReel
import com.example.data.VibeReelRepository
import com.google.firebase.Timestamp
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Locale
import kotlin.coroutines.cancellation.CancellationException

data class VibeReelDashboardData(
    val profile: UserProfile,
    val allReels: List<FeedReel>,
    val userCreatedReels: List<FeedReel>,
    val likedReels: List<FeedReel>,
    val savedReels: List<FeedReel>,
    val followingIds: Set<String>,
)

class VibeReelViewModel(
    private val repository: VibeReelRepository,
    private val currentUserId: String,
    initialDisplayName: String?,
    initialEmail: String?,
    initialAvatarUrl: String?,
) : ViewModel() {

    private val _selectedFeedTab = MutableStateFlow(FeedTab.FOR_YOU)
    val selectedFeedTab: StateFlow<FeedTab> = _selectedFeedTab.asStateFlow()

    private val _selectedCategory = MutableStateFlow(ReelCategory.FOR_YOU)
    val selectedCategory: StateFlow<ReelCategory> = _selectedCategory.asStateFlow()

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _isMuted = MutableStateFlow(false)
    val isMuted: StateFlow<Boolean> = _isMuted.asStateFlow()

    private val _toastEvents = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val toastEvents: SharedFlow<String> = _toastEvents.asSharedFlow()

    init {
        viewModelScope.launch {
            repository.ensureUserProfile(initialDisplayName, initialEmail, initialAvatarUrl)
                .onFailure { error ->
                    _toastEvents.tryEmit(error.localizedMessage ?: "Could not initialize profile")
                }
        }
    }

    val dashboardState: StateFlow<UiState<VibeReelDashboardData>> = combine(
        repository.observeProfile(currentUserId),
        repository.observeUserReels(currentUserId),
        repository.observeInteractions(currentUserId),
        repository.observeComments(currentUserId),
        repository.observeFollowing(currentUserId),
    ) { profile, userReels, interactions, userComments, followingIds ->
        val resolvedProfile = profile ?: UserProfile(
            id = currentUserId,
            userId = currentUserId,
            displayName = initialDisplayName?.takeIf { it.isNotBlank() } ?: "VibeReel Creator",
            handle = "@creator",
            email = initialEmail.orEmpty(),
            bio = "Sharing short reels on VibeReel",
            avatarUrl = initialAvatarUrl.orEmpty(),
        )

        val commentsByReel = userComments.groupBy { it.reelId }

        val ownFeedReels = userReels.map { reel ->
            val interaction = interactions[reel.id]
            val liked = interaction?.liked == true
            val saved = interaction?.saved == true
            val ownComments = commentsByReel[reel.id].orEmpty().map { c ->
                UiComment(
                    id = c.id,
                    authorName = c.authorName,
                    authorHandle = c.authorHandle,
                    text = c.text,
                    timeLabel = formatCommentTime(c.createdAt),
                    isOwn = true,
                )
            }
            FeedReel(
                id = reel.id,
                creatorId = currentUserId,
                creatorName = resolvedProfile.displayName,
                creatorHandle = resolvedProfile.handle,
                avatarResId = null,
                avatarUrl = resolvedProfile.avatarUrl,
                caption = reel.caption,
                hashtags = reel.hashtags,
                videoUri = reel.videoUri,
                soundTitle = reel.soundTitle,
                category = ReelCategory.fromLabel(reel.category),
                likesCount = reel.likesCount,
                commentsCount = maxOf(reel.commentsCount, ownComments.size.toLong()),
                sharesCount = 0L,
                viewsLabel = "Just posted",
                liked = liked,
                saved = saved,
                following = false,
                isOwnReel = true,
                comments = ownComments,
                backdropTopHex = 0xFF28102A,
                backdropBottomHex = 0xFF0A0A0F,
            )
        }

        val curatedFeedReels = SampleFeedCatalog.curatedReels.map { seed ->
            val interaction = interactions[seed.id]
            val liked = interaction?.liked == true
            val saved = interaction?.saved == true
            val following = seed.creatorId in followingIds
            val userReelComments = commentsByReel[seed.id].orEmpty().map { c ->
                UiComment(
                    id = c.id,
                    authorName = c.authorName,
                    authorHandle = c.authorHandle,
                    text = c.text,
                    timeLabel = formatCommentTime(c.createdAt),
                    isOwn = true,
                )
            }
            val mergedComments = userReelComments + seed.seededComments
            FeedReel(
                id = seed.id,
                creatorId = seed.creatorId,
                creatorName = seed.creatorName,
                creatorHandle = seed.creatorHandle,
                avatarResId = seed.avatarResId,
                avatarUrl = "",
                caption = seed.caption,
                hashtags = seed.hashtags,
                videoUri = seed.videoUri,
                soundTitle = seed.soundTitle,
                category = seed.category,
                likesCount = seed.baseLikes + if (liked) 1L else 0L,
                commentsCount = seed.baseComments + userReelComments.size.toLong(),
                sharesCount = seed.sharesCount,
                viewsLabel = seed.viewsLabel,
                liked = liked,
                saved = saved,
                following = following,
                isOwnReel = false,
                comments = mergedComments,
                backdropTopHex = seed.backdropTopHex,
                backdropBottomHex = seed.backdropBottomHex,
            )
        }

        val allReels = ownFeedReels + curatedFeedReels
        VibeReelDashboardData(
            profile = resolvedProfile,
            allReels = allReels,
            userCreatedReels = ownFeedReels,
            likedReels = allReels.filter { it.liked },
            savedReels = allReels.filter { it.saved },
            followingIds = followingIds,
        )
    }
        .map<VibeReelDashboardData, UiState<VibeReelDashboardData>> { UiState.Success(it) }
        .catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            val rootError = firestoreError ?: error
            Log.w(TAG, "Error observing VibeReel feed", rootError)
            emit(UiState.Error(rootError.localizedMessage ?: "Failed to load VibeReel feed"))
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
            initialValue = UiState.Loading,
        )

    fun selectFeedTab(tab: FeedTab) {
        _selectedFeedTab.value = tab
    }

    fun selectCategory(category: ReelCategory) {
        _selectedCategory.value = category
    }

    fun updateSearchQuery(query: String) {
        _searchQuery.value = query
    }

    fun toggleMute() {
        _isMuted.value = !_isMuted.value
    }

    fun toggleLike(reel: FeedReel, forceLike: Boolean = false) {
        val targetLiked = if (forceLike) true else !reel.liked
        if (forceLike && reel.liked) return
        viewModelScope.launch {
            repository.toggleLike(
                reelId = reel.id,
                newLiked = targetLiked,
                currentSaved = reel.saved,
                isOwnReel = reel.isOwnReel,
                currentOwnLikes = reel.likesCount,
            ).onFailure { error ->
                _toastEvents.tryEmit(error.localizedMessage ?: "Could not update like")
            }
        }
    }

    fun toggleSave(reel: FeedReel) {
        viewModelScope.launch {
            val newSaved = !reel.saved
            repository.toggleSave(
                reelId = reel.id,
                currentLiked = reel.liked,
                newSaved = newSaved,
            ).onSuccess {
                _toastEvents.tryEmit(if (newSaved) "Saved to bookmarks" else "Removed from bookmarks")
            }.onFailure { error ->
                _toastEvents.tryEmit(error.localizedMessage ?: "Could not update bookmark")
            }
        }
    }

    fun toggleFollow(reel: FeedReel) {
        if (reel.isOwnReel) return
        viewModelScope.launch {
            val wasFollowing = reel.following
            repository.toggleFollow(
                creatorId = reel.creatorId,
                creatorHandle = reel.creatorHandle,
                creatorName = reel.creatorName,
                currentlyFollowing = wasFollowing,
            ).onSuccess {
                _toastEvents.tryEmit(
                    if (wasFollowing) "Unfollowed ${reel.creatorHandle}" else "Following ${reel.creatorHandle}"
                )
            }.onFailure { error ->
                _toastEvents.tryEmit(error.localizedMessage ?: "Could not update follow status")
            }
        }
    }

    fun addComment(reel: FeedReel, text: String) {
        val currentProfile = (dashboardState.value as? UiState.Success)?.data?.profile
        val authorName = currentProfile?.displayName ?: "Creator"
        val authorHandle = currentProfile?.handle ?: "@creator"
        viewModelScope.launch {
            repository.addComment(
                reelId = reel.id,
                authorName = authorName,
                authorHandle = authorHandle,
                text = text,
                isOwnReel = reel.isOwnReel,
                currentOwnComments = reel.commentsCount,
            ).onFailure { error ->
                _toastEvents.tryEmit(error.localizedMessage ?: "Could not post comment")
            }
        }
    }

    fun deleteComment(reel: FeedReel, commentId: String) {
        viewModelScope.launch {
            repository.deleteComment(
                commentId = commentId,
                reelId = reel.id,
                isOwnReel = reel.isOwnReel,
                currentOwnComments = reel.commentsCount,
            ).onFailure { error ->
                _toastEvents.tryEmit(error.localizedMessage ?: "Could not delete comment")
            }
        }
    }

    fun publishReel(
        caption: String,
        hashtags: String,
        videoUri: String,
        soundTitle: String,
        category: ReelCategory,
        onPublished: () -> Unit,
    ) {
        viewModelScope.launch {
            repository.publishReel(
                caption = caption,
                hashtags = hashtags,
                videoUri = videoUri,
                soundTitle = soundTitle,
                category = category,
            ).onSuccess {
                _toastEvents.tryEmit("Reel published to your feed!")
                onPublished()
            }.onFailure { error ->
                _toastEvents.tryEmit(error.localizedMessage ?: "Could not publish reel")
            }
        }
    }

    fun deleteOwnReel(reelId: String) {
        viewModelScope.launch {
            repository.deleteUserReel(reelId)
                .onSuccess { _toastEvents.tryEmit("Reel deleted") }
                .onFailure { error -> _toastEvents.tryEmit(error.localizedMessage ?: "Could not delete reel") }
        }
    }

    fun updateProfile(
        displayName: String,
        handle: String,
        bio: String,
        onUpdated: () -> Unit,
    ) {
        viewModelScope.launch {
            repository.updateProfile(displayName, handle, bio)
                .onSuccess {
                    _toastEvents.tryEmit("Profile updated")
                    onUpdated()
                }
                .onFailure { error ->
                    _toastEvents.tryEmit(error.localizedMessage ?: "Could not update profile")
                }
        }
    }

    private fun formatCommentTime(timestamp: Timestamp?): String {
        val date = timestamp?.toDate() ?: return "Just now"
        val formatter = SimpleDateFormat("MMM d", Locale.getDefault())
        return formatter.format(date)
    }

    private companion object {
        const val TAG = "VibeReelVM"
        const val STOP_TIMEOUT_MILLIS = 5000L
    }
}
