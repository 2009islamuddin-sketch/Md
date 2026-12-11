package com.example.data

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

enum class ReelCategory(val label: String) {
    FOR_YOU("For You"),
    DANCE("Dance"),
    MUSIC("Music"),
    TRAVEL("Travel"),
    TECH("Tech"),
    ART("Art"),
    COMEDY("Comedy");

    companion object {
        fun fromLabel(raw: String?): ReelCategory =
            entries.firstOrNull { it.label.equals(raw, ignoreCase = true) || it.name.equals(raw, ignoreCase = true) }
                ?: FOR_YOU
    }
}

enum class FeedTab(val label: String) {
    FOLLOWING("Following"),
    FOR_YOU("For You"),
}

@Keep
@IgnoreExtraProperties
data class UserProfile(
    @DocumentId val id: String = "",
    val userId: String = "",
    val displayName: String = "",
    val handle: String = "",
    val email: String = "",
    val bio: String = "",
    val avatarUrl: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class UserReel(
    @DocumentId val id: String = "",
    val userId: String = "",
    val caption: String = "",
    val hashtags: String = "",
    val videoUri: String = "",
    val soundTitle: String = "",
    val category: String = ReelCategory.FOR_YOU.label,
    val likesCount: Long = 0L,
    val commentsCount: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class ReelInteraction(
    @DocumentId val id: String = "",
    val userId: String = "",
    val reelId: String = "",
    val liked: Boolean = false,
    val saved: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class ReelComment(
    @DocumentId val id: String = "",
    val userId: String = "",
    val reelId: String = "",
    val authorName: String = "",
    val authorHandle: String = "",
    val text: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class FollowRecord(
    @DocumentId val id: String = "",
    val userId: String = "",
    val creatorId: String = "",
    val creatorHandle: String = "",
    val creatorName: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
)

data class UiComment(
    val id: String,
    val authorName: String,
    val authorHandle: String,
    val text: String,
    val timeLabel: String,
    val isOwn: Boolean,
)

data class FeedReel(
    val id: String,
    val creatorId: String,
    val creatorName: String,
    val creatorHandle: String,
    val avatarResId: Int? = null,
    val avatarUrl: String = "",
    val caption: String,
    val hashtags: String,
    val videoUri: String,
    val soundTitle: String,
    val category: ReelCategory,
    val likesCount: Long,
    val commentsCount: Long,
    val sharesCount: Long,
    val viewsLabel: String,
    val liked: Boolean = false,
    val saved: Boolean = false,
    val following: Boolean = false,
    val isOwnReel: Boolean = false,
    val comments: List<UiComment> = emptyList(),
    val backdropTopHex: Long = 0xFF1D102A,
    val backdropBottomHex: Long = 0xFF0A0A0F,
)

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}
