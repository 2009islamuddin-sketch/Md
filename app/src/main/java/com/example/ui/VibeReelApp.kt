package com.example.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddBox
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.outlined.AddBox
import androidx.compose.material.icons.outlined.Explore
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.R
import com.example.auth.authStateFlow
import com.example.auth.signOut
import com.example.data.UiState
import com.example.data.VibeReelRepository
import com.example.ui.auth.AuthScreen
import com.example.ui.create.CreateScreen
import com.example.ui.discover.DiscoverScreen
import com.example.ui.feed.FeedScreen
import com.example.ui.profile.ProfileScreen
import com.example.ui.theme.NeonCrimson
import com.example.ui.theme.NeonCyan
import com.example.ui.theme.ObsidianBlack
import com.example.ui.theme.SurfaceDark
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore

const val ROUTE_FEED = "feed"
const val ROUTE_DISCOVER = "discover"
const val ROUTE_CREATE = "create"
const val ROUTE_PROFILE = "profile"

private data class VibeNavItem(
    val route: String,
    val labelResId: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String,
)

private val vibeNavItems = listOf(
    VibeNavItem(ROUTE_FEED, R.string.nav_feed, Icons.Filled.Home, Icons.Outlined.Home, "nav_feed"),
    VibeNavItem(ROUTE_DISCOVER, R.string.nav_discover, Icons.Filled.Explore, Icons.Outlined.Explore, "nav_discover"),
    VibeNavItem(ROUTE_CREATE, R.string.nav_create, Icons.Filled.AddBox, Icons.Outlined.AddBox, "nav_create"),
    VibeNavItem(ROUTE_PROFILE, R.string.nav_profile, Icons.Filled.Person, Icons.Outlined.Person, "nav_profile"),
)

@Composable
fun AppContent(auth: FirebaseAuth = Firebase.auth) {
    val currentUser by auth.authStateFlow().collectAsStateWithLifecycle(initialValue = auth.currentUser)

    val user = currentUser
    if (user == null) {
        AuthScreen(onAuthSuccess = { /* AuthStateListener updates currentUser reactively */ })
    } else {
        key(user.uid) {
            VibeReelAuthenticatedHost(user = user)
        }
    }
}

@Composable
private fun VibeReelAuthenticatedHost(user: FirebaseUser) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }

    val viewModel: VibeReelViewModel = viewModel(
        key = user.uid,
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY]) {
                    "APPLICATION_KEY missing from CreationExtras"
                }
                val databaseId = app.getString(R.string.firestore_database_id)
                val db = FirebaseFirestore.getInstance(databaseId)
                val fallbackName = user.displayName?.takeIf { it.isNotBlank() }
                    ?: user.email?.substringBefore("@")?.takeIf { it.isNotBlank() }
                    ?: user.phoneNumber?.takeLast(4)?.takeIf { it.isNotBlank() }?.let { "Creator $it" }
                VibeReelViewModel(
                    repository = VibeReelRepository(db),
                    currentUserId = user.uid,
                    initialDisplayName = fallbackName,
                    initialEmail = user.email,
                    initialAvatarUrl = user.photoUrl?.toString(),
                )
            }
        },
    )

    val dashboardState by viewModel.dashboardState.collectAsStateWithLifecycle()
    val selectedFeedTab by viewModel.selectedFeedTab.collectAsStateWithLifecycle()
    val selectedCategory by viewModel.selectedCategory.collectAsStateWithLifecycle()
    val searchQuery by viewModel.searchQuery.collectAsStateWithLifecycle()
    val isMuted by viewModel.isMuted.collectAsStateWithLifecycle()

    val snackbarHostState = remember { SnackbarHostState() }
    LaunchedEffect(viewModel) {
        viewModel.toastEvents.collect { msg ->
            snackbarHostState.showSnackbar(msg)
        }
    }

    val navController = rememberNavController()
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = navBackStackEntry?.destination?.route ?: ROUTE_FEED

    var focusedReelId by remember { mutableStateOf<String?>(null) }

    fun navigateToTab(route: String) {
        navController.navigate(route) {
            popUpTo(navController.graph.findStartDestination().id) {
                saveState = true
            }
            launchSingleTop = true
            restoreState = true
        }
    }

    if (currentRoute != ROUTE_FEED) {
        BackHandler {
            navigateToTab(ROUTE_FEED)
        }
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianBlack)
    ) {
        val useNavigationRail = maxWidth >= 600.dp

        Scaffold(
            containerColor = ObsidianBlack,
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
            contentWindowInsets = if (useNavigationRail) WindowInsets(0, 0, 0, 0) else WindowInsets.navigationBars,
            bottomBar = {
                if (!useNavigationRail) {
                    NavigationBar(
                        containerColor = Color(0xF00D0D14),
                        contentColor = TextPrimary,
                        windowInsets = WindowInsets.navigationBars,
                    ) {
                        vibeNavItems.forEach { item ->
                            val selected = navBackStackEntry?.destination?.hierarchy?.any { it.route == item.route } == true
                            NavigationBarItem(
                                selected = selected,
                                onClick = { navigateToTab(item.route) },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) item.selectedIcon else item.unselectedIcon,
                                        contentDescription = stringResource(item.labelResId),
                                    )
                                },
                                label = {
                                    Text(
                                        text = stringResource(item.labelResId),
                                        style = MaterialTheme.typography.labelSmall,
                                    )
                                },
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = if (item.route == ROUTE_CREATE) NeonCyan else NeonCrimson,
                                    selectedTextColor = TextPrimary,
                                    unselectedIconColor = TextSecondary,
                                    unselectedTextColor = TextSecondary,
                                    indicatorColor = Color(0x26FF2D55),
                                ),
                                modifier = Modifier.testTag(item.testTag),
                            )
                        }
                    }
                }
            },
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(bottom = innerPadding.calculateBottomPadding()),
            ) {
                if (useNavigationRail) {
                    NavigationRail(
                        containerColor = SurfaceDark,
                        contentColor = TextPrimary,
                        modifier = Modifier.fillMaxHeight(),
                    ) {
                        Spacer(modifier = Modifier.height(24.dp))
                        vibeNavItems.forEach { item ->
                            val selected = navBackStackEntry?.destination?.hierarchy?.any { it.route == item.route } == true
                            NavigationRailItem(
                                selected = selected,
                                onClick = { navigateToTab(item.route) },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) item.selectedIcon else item.unselectedIcon,
                                        contentDescription = stringResource(item.labelResId),
                                    )
                                },
                                label = { Text(stringResource(item.labelResId)) },
                                colors = NavigationRailItemDefaults.colors(
                                    selectedIconColor = NeonCrimson,
                                    selectedTextColor = TextPrimary,
                                    unselectedIconColor = TextSecondary,
                                    unselectedTextColor = TextSecondary,
                                    indicatorColor = Color(0x26FF2D55),
                                ),
                                modifier = Modifier.testTag(item.testTag),
                            )
                        }
                    }
                }

                Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                    when (val state = dashboardState) {
                        is UiState.Loading -> {
                            Box(
                                modifier = Modifier.fillMaxSize(),
                                contentAlignment = Alignment.Center,
                            ) {
                                CircularProgressIndicator(color = NeonCyan, modifier = Modifier.size(44.dp))
                            }
                        }

                        is UiState.Error -> {
                            Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(24.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center,
                            ) {
                                Text(
                                    text = "Unable to load feed",
                                    style = MaterialTheme.typography.titleLarge,
                                    color = TextPrimary,
                                )
                                Spacer(modifier = Modifier.height(8.dp))
                                Text(
                                    text = state.message,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = TextSecondary,
                                )
                                Spacer(modifier = Modifier.height(16.dp))
                                Button(
                                    onClick = { signOut(credentialManager, scope) },
                                    colors = ButtonDefaults.buttonColors(containerColor = NeonCrimson),
                                    shape = RoundedCornerShape(12.dp),
                                ) {
                                    Text("Switch Account")
                                }
                            }
                        }

                        is UiState.Success -> {
                            val data = state.data
                            NavHost(
                                navController = navController,
                                startDestination = ROUTE_FEED,
                                modifier = Modifier.fillMaxSize(),
                            ) {
                                composable(ROUTE_FEED) {
                                    FeedScreen(
                                        allReels = data.allReels,
                                        followingIds = data.followingIds,
                                        selectedTab = selectedFeedTab,
                                        isMuted = isMuted,
                                        focusedReelId = focusedReelId,
                                        onFocusedReelConsumed = { focusedReelId = null },
                                        onSelectTab = viewModel::selectFeedTab,
                                        onToggleMute = viewModel::toggleMute,
                                        onNavigateDiscover = { navigateToTab(ROUTE_DISCOVER) },
                                        onToggleLike = viewModel::toggleLike,
                                        onToggleSave = viewModel::toggleSave,
                                        onToggleFollow = viewModel::toggleFollow,
                                        onAddComment = viewModel::addComment,
                                        onDeleteComment = viewModel::deleteComment,
                                        onDeleteOwnReel = viewModel::deleteOwnReel,
                                    )
                                }

                                composable(ROUTE_DISCOVER) {
                                    DiscoverScreen(
                                        allReels = data.allReels,
                                        searchQuery = searchQuery,
                                        selectedCategory = selectedCategory,
                                        onSearchQueryChange = viewModel::updateSearchQuery,
                                        onSelectCategory = viewModel::selectCategory,
                                        onOpenReel = { reelId ->
                                            focusedReelId = reelId
                                            navigateToTab(ROUTE_FEED)
                                        },
                                    )
                                }

                                composable(ROUTE_CREATE) {
                                    CreateScreen(
                                        onPublishReel = { caption, hashtags, videoUri, soundTitle, category, onDone ->
                                            viewModel.publishReel(
                                                caption = caption,
                                                hashtags = hashtags,
                                                videoUri = videoUri,
                                                soundTitle = soundTitle,
                                                category = category,
                                            ) {
                                                onDone()
                                                navigateToTab(ROUTE_FEED)
                                            }
                                        },
                                    )
                                }

                                composable(ROUTE_PROFILE) {
                                    ProfileScreen(
                                        profile = data.profile,
                                        myReels = data.userCreatedReels,
                                        likedReels = data.likedReels,
                                        savedReels = data.savedReels,
                                        followingCount = data.followingIds.size,
                                        onOpenReel = { reelId ->
                                            focusedReelId = reelId
                                            navigateToTab(ROUTE_FEED)
                                        },
                                        onDeleteOwnReel = viewModel::deleteOwnReel,
                                        onUpdateProfile = viewModel::updateProfile,
                                        onSignOut = { signOut(credentialManager, scope) },
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
