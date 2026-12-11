package com.example.ui.feed

import android.content.Intent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.BookmarkBorder
import androidx.compose.material.icons.rounded.ChatBubble
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.VideocamOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.R
import com.example.data.FeedReel
import com.example.data.FeedTab
import com.example.ui.components.CommentsBottomSheet
import com.example.ui.components.ReelVideoPlayer
import com.example.ui.components.formatCompactCount
import com.example.ui.theme.NeonCrimson
import com.example.ui.theme.NeonCyan
import com.example.ui.theme.ObsidianBlack
import com.example.ui.theme.SurfaceDark
import com.example.ui.theme.SurfaceElevated
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

@Composable
fun FeedScreen(
    allReels: List<FeedReel>,
    followingIds: Set<String>,
    selectedTab: FeedTab,
    isMuted: Boolean,
    focusedReelId: String?,
    onFocusedReelConsumed: () -> Unit,
    onSelectTab: (FeedTab) -> Unit,
    onToggleMute: () -> Unit,
    onNavigateDiscover: () -> Unit,
    onToggleLike: (FeedReel, Boolean) -> Unit,
    onToggleSave: (FeedReel) -> Unit,
    onToggleFollow: (FeedReel) -> Unit,
    onAddComment: (FeedReel, String) -> Unit,
    onDeleteComment: (FeedReel, String) -> Unit,
    onDeleteOwnReel: (String) -> Unit,
) {
    val visibleReels = remember(allReels, followingIds, selectedTab) {
        if (selectedTab == FeedTab.FOLLOWING) {
            allReels.filter { it.creatorId in followingIds || it.isOwnReel }
        } else {
            allReels
        }
    }

    var activeCommentReelId by remember { mutableStateOf<String?>(null) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianBlack)
    ) {
        if (visibleReels.isEmpty()) {
            EmptyFollowingFeed(
                onExploreForYou = { onSelectTab(FeedTab.FOR_YOU) },
            )
        } else {
            val pagerState = rememberPagerState(pageCount = { visibleReels.size })

            LaunchedEffect(focusedReelId, visibleReels) {
                if (!focusedReelId.isNullOrBlank()) {
                    val idx = visibleReels.indexOfFirst { it.id == focusedReelId }
                    if (idx >= 0) {
                        pagerState.scrollToPage(idx)
                        onFocusedReelConsumed()
                    }
                }
            }

            VerticalPager(
                state = pagerState,
                beyondViewportPageCount = 1,
                key = { idx -> visibleReels[idx].id },
                modifier = Modifier
                    .fillMaxSize()
                    .testTag("feed_vertical_pager"),
            ) { pageIndex ->
                val reel = visibleReels[pageIndex]
                val isCurrentPage = pagerState.currentPage == pageIndex

                ReelFeedPage(
                    reel = reel,
                    isActive = isCurrentPage && activeCommentReelId == null,
                    isMuted = isMuted,
                    onToggleLike = { forceLike -> onToggleLike(reel, forceLike) },
                    onToggleSave = { onToggleSave(reel) },
                    onToggleFollow = { onToggleFollow(reel) },
                    onOpenComments = { activeCommentReelId = reel.id },
                    onDeleteOwnReel = { onDeleteOwnReel(reel.id) },
                )
            }
        }

        // Top floating overlay: Following | For You + Mute + Search
        TopFeedHeader(
            selectedTab = selectedTab,
            isMuted = isMuted,
            onSelectTab = onSelectTab,
            onToggleMute = onToggleMute,
            onSearchClick = onNavigateDiscover,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .windowInsetsPadding(WindowInsets.statusBars),
        )
    }

    val commentTargetReel = activeCommentReelId?.let { id ->
        allReels.firstOrNull { it.id == id }
    }
    if (commentTargetReel != null) {
        CommentsBottomSheet(
            reel = commentTargetReel,
            onDismiss = { activeCommentReelId = null },
            onSubmitComment = { text -> onAddComment(commentTargetReel, text) },
            onDeleteComment = { commentId -> onDeleteComment(commentTargetReel, commentId) },
        )
    }
}

@Composable
private fun TopFeedHeader(
    selectedTab: FeedTab,
    isMuted: Boolean,
    onSelectTab: (FeedTab) -> Unit,
    onToggleMute: () -> Unit,
    onSearchClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .background(
                Brush.verticalGradient(
                    colors = listOf(Color(0x990A0A0F), Color.Transparent)
                )
            )
            .padding(horizontal = 12.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(
            onClick = onToggleMute,
            modifier = Modifier
                .size(48.dp)
                .testTag("feed_mute_button"),
        ) {
            Icon(
                imageVector = if (isMuted) Icons.AutoMirrored.Rounded.VolumeOff else Icons.AutoMirrored.Rounded.VolumeUp,
                contentDescription = stringResource(R.string.cd_mute),
                tint = TextPrimary,
            )
        }

        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(24.dp))
                .background(Color(0x6614141D))
                .padding(horizontal = 6.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            FeedTab.entries.forEach { tab ->
                val isSelected = tab == selectedTab
                Column(
                    modifier = Modifier
                        .clip(RoundedCornerShape(18.dp))
                        .clickable { onSelectTab(tab) }
                        .padding(horizontal = 14.dp, vertical = 6.dp)
                        .testTag("feed_tab_${tab.name.lowercase()}"),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        text = tab.label,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                        color = if (isSelected) TextPrimary else TextSecondary,
                    )
                    Spacer(modifier = Modifier.height(3.dp))
                    Box(
                        modifier = Modifier
                            .width(if (isSelected) 22.dp else 0.dp)
                            .height(2.5.dp)
                            .clip(CircleShape)
                            .background(if (tab == FeedTab.FOR_YOU) NeonCrimson else NeonCyan)
                    )
                }
            }
        }

        IconButton(
            onClick = onSearchClick,
            modifier = Modifier
                .size(48.dp)
                .testTag("feed_search_button"),
        ) {
            Icon(
                imageVector = Icons.Rounded.Search,
                contentDescription = stringResource(R.string.cd_search),
                tint = TextPrimary,
            )
        }
    }
}

@Composable
private fun ReelFeedPage(
    reel: FeedReel,
    isActive: Boolean,
    isMuted: Boolean,
    onToggleLike: (Boolean) -> Unit,
    onToggleSave: () -> Unit,
    onToggleFollow: () -> Unit,
    onOpenComments: () -> Unit,
    onDeleteOwnReel: () -> Unit,
) {
    val context = LocalContext.current
    var isPausedByUser by remember(reel.id) { mutableStateOf(false) }
    var captionExpanded by remember(reel.id) { mutableStateOf(false) }
    var burstOffset by remember { mutableStateOf<Offset?>(null) }

    LaunchedEffect(burstOffset) {
        if (burstOffset != null) {
            delay(650L)
            burstOffset = null
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(reel.id) {
                detectTapGestures(
                    onTap = {
                        isPausedByUser = !isPausedByUser
                    },
                    onDoubleTap = { tapOffset ->
                        burstOffset = tapOffset
                        onToggleLike(true)
                    },
                )
            }
    ) {
        ReelVideoPlayer(
            videoUri = reel.videoUri,
            isActive = isActive,
            isPausedByUser = isPausedByUser,
            isMuted = isMuted,
            backdropTopHex = reel.backdropTopHex,
            backdropBottomHex = reel.backdropBottomHex,
            modifier = Modifier.fillMaxSize(),
        )

        // Bottom contrast gradient scrim
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(260.dp)
                .align(Alignment.BottomCenter)
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            Color.Transparent,
                            Color(0xAA0A0A0F),
                            Color(0xE60A0A0F),
                        )
                    )
                )
        )

        // Double-tap heart burst
        val density = LocalDensity.current
        AnimatedVisibility(
            visible = burstOffset != null,
            enter = scaleIn(initialScale = 0.4f, animationSpec = spring(dampingRatio = 0.55f)) + fadeIn(),
            exit = scaleOut(targetScale = 1.4f) + fadeOut(),
        ) {
            val offset = burstOffset ?: Offset.Zero
            val halfSizePx = with(density) { 44.dp.toPx() }
            Icon(
                imageVector = Icons.Rounded.Favorite,
                contentDescription = null,
                tint = NeonCrimson,
                modifier = Modifier
                    .offset {
                        IntOffset(
                            (offset.x - halfSizePx).roundToInt(),
                            (offset.y - halfSizePx).roundToInt(),
                        )
                    }
                    .size(88.dp),
            )
        }

        // Right-side engagement action rail
        Column(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 12.dp, bottom = 22.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            CreatorAvatarFollowBadge(
                reel = reel,
                onFollowClick = onToggleFollow,
            )

            val likeScale by animateFloatAsState(
                targetValue = if (reel.liked) 1.15f else 1f,
                animationSpec = spring(dampingRatio = 0.45f),
                label = "likeScale",
            )
            ReelActionIcon(
                icon = if (reel.liked) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                label = formatCompactCount(reel.likesCount),
                tint = if (reel.liked) NeonCrimson else TextPrimary,
                contentDescription = stringResource(R.string.cd_like),
                onClick = { onToggleLike(false) },
                iconModifier = Modifier.scale(likeScale),
                testTag = "like_button_${reel.id}",
            )

            ReelActionIcon(
                icon = Icons.Rounded.ChatBubble,
                label = formatCompactCount(reel.commentsCount),
                tint = TextPrimary,
                contentDescription = stringResource(R.string.cd_comment),
                onClick = onOpenComments,
                testTag = "comment_button_${reel.id}",
            )

            ReelActionIcon(
                icon = if (reel.saved) Icons.Rounded.Bookmark else Icons.Rounded.BookmarkBorder,
                label = if (reel.saved) "Saved" else "Save",
                tint = if (reel.saved) NeonCyan else TextPrimary,
                contentDescription = stringResource(R.string.cd_save),
                onClick = onToggleSave,
                testTag = "save_button_${reel.id}",
            )

            ReelActionIcon(
                icon = Icons.Rounded.Share,
                label = if (reel.sharesCount > 0) formatCompactCount(reel.sharesCount) else "Share",
                tint = TextPrimary,
                contentDescription = stringResource(R.string.cd_share),
                onClick = {
                    val shareIntent = Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(
                            Intent.EXTRA_TEXT,
                            "Watch ${reel.creatorHandle}'s reel on VibeReel: \"${reel.caption}\" ${reel.hashtags}"
                        )
                    }
                    context.startActivity(Intent.createChooser(shareIntent, "Share Reel"))
                },
                testTag = "share_button_${reel.id}",
            )

            if (reel.isOwnReel) {
                ReelActionIcon(
                    icon = Icons.Rounded.DeleteOutline,
                    label = "Delete",
                    tint = Color(0xFFFF8FA3),
                    contentDescription = stringResource(R.string.cd_delete_reel),
                    onClick = onDeleteOwnReel,
                    testTag = "delete_reel_button_${reel.id}",
                )
            }

            SpinningVinylDisc(isSpinning = isActive && !isPausedByUser)
        }

        // Bottom-left creator metadata & caption
        Column(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth(0.76f)
                .padding(start = 16.dp, bottom = 22.dp, end = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = reel.creatorHandle,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = TextPrimary,
                )
                if (reel.isOwnReel) {
                    Surface(
                        color = NeonCyan.copy(alpha = 0.18f),
                        shape = RoundedCornerShape(8.dp),
                    ) {
                        Text(
                            text = "You",
                            style = MaterialTheme.typography.labelSmall,
                            color = NeonCyan,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                        )
                    }
                }
            }

            Text(
                text = reel.caption,
                style = MaterialTheme.typography.bodyMedium,
                color = TextPrimary,
                maxLines = if (captionExpanded) 5 else 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.clickable { captionExpanded = !captionExpanded },
            )

            if (reel.hashtags.isNotBlank()) {
                Text(
                    text = reel.hashtags,
                    style = MaterialTheme.typography.labelMedium,
                    color = NeonCyan,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color(0x5514141D))
                    .padding(horizontal = 10.dp, vertical = 5.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.MusicNote,
                    contentDescription = null,
                    tint = NeonCrimson,
                    modifier = Modifier.size(16.dp),
                )
                Text(
                    text = reel.soundTitle,
                    style = MaterialTheme.typography.labelMedium,
                    color = TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun CreatorAvatarFollowBadge(
    reel: FeedReel,
    onFollowClick: () -> Unit,
) {
    Box(
        modifier = Modifier.size(width = 52.dp, height = 60.dp),
        contentAlignment = Alignment.TopCenter,
    ) {
        Box(
            modifier = Modifier
                .size(48.dp)
                .clip(CircleShape)
                .border(1.5.dp, TextPrimary, CircleShape)
                .background(SurfaceElevated),
            contentAlignment = Alignment.Center,
        ) {
            when {
                reel.avatarResId != null -> {
                    Image(
                        painter = painterResource(id = reel.avatarResId),
                        contentDescription = reel.creatorName,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
                reel.avatarUrl.isNotBlank() -> {
                    AsyncImage(
                        model = reel.avatarUrl,
                        contentDescription = reel.creatorName,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
                else -> {
                    Text(
                        text = reel.creatorName.take(1).uppercase(),
                        style = MaterialTheme.typography.titleMedium,
                        color = NeonCyan,
                    )
                }
            }
        }

        if (!reel.isOwnReel) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .size(24.dp)
                    .clip(CircleShape)
                    .background(if (reel.following) NeonCyan else NeonCrimson)
                    .clickable(onClick = onFollowClick)
                    .testTag("follow_button_${reel.creatorId}"),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = if (reel.following) Icons.Rounded.Check else Icons.Rounded.Add,
                    contentDescription = stringResource(R.string.cd_follow),
                    tint = if (reel.following) ObsidianBlack else TextPrimary,
                    modifier = Modifier.size(15.dp),
                )
            }
        }
    }
}

@Composable
private fun ReelActionIcon(
    icon: ImageVector,
    label: String,
    tint: Color,
    contentDescription: String,
    onClick: () -> Unit,
    testTag: String,
    iconModifier: Modifier = Modifier,
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp),
        modifier = Modifier
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 6.dp, vertical = 4.dp)
            .testTag(testTag),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = tint,
            modifier = iconModifier.size(32.dp),
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = TextPrimary,
            fontWeight = FontWeight.SemiBold,
        )
    }
}

@Composable
private fun SpinningVinylDisc(isSpinning: Boolean) {
    val infiniteTransition = rememberInfiniteTransition(label = "vinylSpin")
    val angle by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 4200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "vinylAngle",
    )

    Box(
        modifier = Modifier
            .size(42.dp)
            .rotate(if (isSpinning) angle else 0f)
            .clip(CircleShape)
            .background(
                Brush.sweepGradient(
                    colors = listOf(Color(0xFF2B2B38), Color(0xFF101018), Color(0xFF3A3A4A), Color(0xFF101018))
                )
            )
            .border(1.dp, Color(0xFF4A4A5E), CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(14.dp)
                .clip(CircleShape)
                .background(NeonCrimson)
        )
    }
}

@Composable
private fun EmptyFollowingFeed(
    onExploreForYou: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Box(
            modifier = Modifier
                .size(72.dp)
                .clip(CircleShape)
                .background(SurfaceDark),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Rounded.VideocamOff,
                contentDescription = null,
                tint = NeonCyan,
                modifier = Modifier.size(34.dp),
            )
        }
        Spacer(modifier = Modifier.height(16.dp))
        Text(
            text = "Follow creators to fill this feed",
            style = MaterialTheme.typography.titleLarge,
            color = TextPrimary,
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = "Tap the + badge on any creator in For You to see their reels here.",
            style = MaterialTheme.typography.bodyMedium,
            color = TextSecondary,
        )
        Spacer(modifier = Modifier.height(20.dp))
        Button(
            onClick = onExploreForYou,
            colors = ButtonDefaults.buttonColors(containerColor = NeonCrimson, contentColor = TextPrimary),
            shape = RoundedCornerShape(14.dp),
        ) {
            Text("Explore For You")
        }
    }
}
