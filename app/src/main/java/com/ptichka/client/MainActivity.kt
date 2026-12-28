package com.ptichka.client

import android.os.Bundle
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.zIndex
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.ptichka.client.model.AppTab
import com.ptichka.client.model.ComposerRequest
import com.ptichka.client.ui.components.ExpressiveFloatingNavBar
import com.ptichka.client.ui.components.QuoteComposeSheet
import com.ptichka.client.ui.screens.FeedScreen
import com.ptichka.client.ui.screens.MediaViewerScreen
import com.ptichka.client.ui.screens.SearchScreen
import com.ptichka.client.ui.screens.SettingsSheet
import com.ptichka.client.ui.screens.SignInScreen
import com.ptichka.client.ui.screens.TweetDetailScreen
import com.ptichka.client.ui.screens.UserProfileScreen
import com.ptichka.client.ui.screens.WebBackendHeader
import com.ptichka.client.ui.state.PtichkaViewModel
import com.ptichka.client.ui.theme.PtichkaTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            PtichkaRoot()
        }
    }
}

@Composable
private fun PtichkaRoot(
    viewModel: PtichkaViewModel = viewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    var chromeVisible by remember { mutableStateOf(true) }

    LaunchedEffect(state.selectedAppTab, state.selectedDetailTweet, state.isInSignInWebView) {
        chromeVisible = true
    }

    LaunchedEffect(Unit) {
        viewModel.snackbarMessages.collect { msg ->
            snackbarHostState.showSnackbar(msg)
        }
    }

    val isAuthenticatedOrDemo = state.backendStatus.isSignedIn || state.backendStatus.isDemoMode
    val isViewingExternalProfile = state.viewedProfile != null && state.selectedAppTab != AppTab.MY_PAGE
    val showWebViewFullScreen = state.isInSignInWebView ||
        (isAuthenticatedOrDemo && state.selectedAppTab == AppTab.WEB_BACKEND && state.selectedDetailTweet == null && !isViewingExternalProfile)

    BackHandler(
        enabled = state.mediaViewer != null ||
            state.composerRequest != null ||
            state.selectedDetailTweet != null ||
            isViewingExternalProfile ||
            state.isInSignInWebView ||
            state.selectedAppTab != AppTab.HOME
    ) {
        when {
            state.mediaViewer != null -> viewModel.closeMediaViewer()
            state.composerRequest != null -> viewModel.closeComposer()
            state.selectedDetailTweet != null -> viewModel.closeTweetDetail()
            isViewingExternalProfile -> viewModel.closeUserProfile()
            state.isInSignInWebView -> {
                if (!viewModel.backend.goBackInWebView()) {
                    viewModel.cancelSignIn()
                }
            }
            state.selectedAppTab == AppTab.WEB_BACKEND -> {
                if (!viewModel.backend.goBackInWebView()) {
                    viewModel.selectAppTab(AppTab.HOME)
                }
            }
            state.selectedAppTab != AppTab.HOME -> viewModel.selectAppTab(AppTab.HOME)
        }
    }

    PtichkaTheme(settings = state.themeSettings) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
        ) {
            // 1. Single Persistent X.com WebView Host
            // ALWAYS kept at full viewport size (fillMaxSize) so X's React virtualized timeline
            // renders real tweets and triggers HomeTimeline GraphQL requests.
            // When not in Sign-In or Web Backend tab, sits cleanly behind the opaque Compose UI
            // at zIndex(0f) with alpha(0f) so it never intercepts touches or shows through.
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.background)
                    .zIndex(if (showWebViewFullScreen) 5f else 0f)
                    .alpha(if (showWebViewFullScreen) 1f else 0.01f)
            ) {
                if (showWebViewFullScreen) {
                    WebBackendHeader(
                        isSignInMode = state.isInSignInWebView,
                        status = state.backendStatus,
                        onBackClick = {
                            if (!viewModel.backend.goBackInWebView()) {
                                if (state.isInSignInWebView) viewModel.cancelSignIn()
                                else viewModel.selectAppTab(AppTab.HOME)
                            }
                        },
                        onReloadClick = { viewModel.backend.reloadWebView() },
                        onDoneClick = {
                            if (viewModel.backend.checkAuthCookies()) {
                                viewModel.cancelSignIn()
                                viewModel.backend.loadHome(forceReload = false)
                            } else {
                                viewModel.cancelSignIn()
                            }
                        }
                    )
                }

                AndroidView(
                    factory = {
                        val wv = viewModel.getWebView()
                        (wv.parent as? ViewGroup)?.removeView(wv)
                        wv.layoutParams = FrameLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.MATCH_PARENT
                        )
                        wv
                    },
                    update = { wv ->
                        wv.isEnabled = showWebViewFullScreen
                        wv.isFocusable = showWebViewFullScreen
                        wv.isFocusableInTouchMode = showWebViewFullScreen
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .padding(bottom = if (!state.isInSignInWebView && showWebViewFullScreen) 84.dp else 0.dp)
                )
            }

            // 2. Native Material 3 Expressive Screens (opaque foreground surface above hidden WebView)
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.background)
                    .zIndex(2f)
            ) {
            if (!isAuthenticatedOrDemo && !state.isInSignInWebView) {
                SignInScreen(
                    onSignInClick = viewModel::startSignIn,
                    onDemoClick = viewModel::enterDemoMode,
                    onSettingsClick = { viewModel.setShowSettingsSheet(true) }
                )
            } else if (isAuthenticatedOrDemo && !state.isInSignInWebView) {
                val ownHandle = viewModel.effectiveOwnHandle()
                val detailTweet = state.selectedDetailTweet
                val viewedProfile = state.viewedProfile
                if (detailTweet != null) {
                    TweetDetailScreen(
                        focalTweet = detailTweet,
                        ancestors = state.detailAncestors,
                        threadContinuations = state.detailThreadContinuations,
                        replies = state.detailReplies,
                        translations = state.translations,
                        targetLanguageCode = state.translationSettings.targetLanguageCode,
                        isLoading = state.backendStatus.isLoading,
                        statusMessage = state.backendStatus.lastSyncMessage,
                        ownHandle = ownHandle,
                        onBack = viewModel::closeTweetDetail,
                        onLoadMoreReplies = viewModel::loadMoreReplies,
                        onAuthorClick = viewModel::openUserProfile,
                        onQuotedTweetClick = viewModel::openQuotedTweet,
                        onDeleteTweet = viewModel::deleteTweet,
                        onLikeClick = viewModel::toggleLike,
                        onRepostClick = viewModel::toggleRetweet,
                        onQuoteClick = { viewModel.openComposer(ComposerRequest.Quote(it)) },
                        onReplyClick = { viewModel.openComposer(ComposerRequest.Reply(it)) },
                        onTranslateClick = viewModel::translateTweet,
                        onToggleTranslationOriginal = viewModel::toggleTranslationOriginal,
                        onMediaClick = { tweet, items, idx -> viewModel.openMediaViewer(items, idx, tweet) },
                        onOpenReplyDetail = viewModel::openTweetDetail,
                        onOpenInXWeb = viewModel::openTweetInWebBackend,
                        onFeedback = viewModel::showMessage
                    )
                } else if (isViewingExternalProfile && viewedProfile != null) {
                    UserProfileScreen(
                        profile = viewedProfile,
                        tweets = state.profileTweets,
                        selectedSection = state.selectedProfileSection,
                        translations = state.translations,
                        targetLanguageCode = state.translationSettings.targetLanguageCode,
                        isLoading = state.backendStatus.isLoading,
                        isOwnProfile = ownHandle.isNotBlank() && ownHandle.equals(viewedProfile.handle, ignoreCase = true),
                        showBackButton = true,
                        ownHandle = ownHandle,
                        onBack = viewModel::closeUserProfile,
                        onSelectSection = viewModel::selectProfileSection,
                        onToggleFollow = viewModel::toggleFollowOnViewedProfile,
                        onLoadMore = viewModel::loadMoreProfileTweets,
                        onTweetClick = viewModel::openTweetDetail,
                        onAuthorClick = viewModel::openUserProfile,
                        onQuotedTweetClick = viewModel::openQuotedTweet,
                        onDeleteTweet = viewModel::deleteTweet,
                        onLikeClick = viewModel::toggleLike,
                        onRepostClick = viewModel::toggleRetweet,
                        onQuoteClick = { viewModel.openComposer(ComposerRequest.Quote(it)) },
                        onReplyClick = { viewModel.openComposer(ComposerRequest.Reply(it)) },
                        onTranslateClick = viewModel::translateTweet,
                        onToggleTranslationOriginal = viewModel::toggleTranslationOriginal,
                        onMediaClick = { tweet, items, idx -> viewModel.openMediaViewer(items, idx, tweet) },
                        onFeedback = viewModel::showMessage
                    )
                } else {
                    when (state.selectedAppTab) {
                        AppTab.HOME -> FeedScreen(
                            tweets = state.homeTweets,
                            translations = state.translations,
                            targetLanguageCode = state.translationSettings.targetLanguageCode,
                            selectedFeedTab = state.selectedFeedTab,
                            backendStatus = state.backendStatus,
                            isRefreshing = state.isRefreshing,
                            chromeVisible = chromeVisible,
                            autoHideBars = state.appSettings.autoHideBarsOnScroll,
                            ownHandle = ownHandle,
                            onChromeVisibilityChanged = { chromeVisible = it },
                            onSelectFeedTab = viewModel::selectFeedTab,
                            onRefresh = viewModel::refreshFeed,
                            onLoadMore = viewModel::loadMoreHome,
                            onTweetClick = viewModel::openTweetDetail,
                            onAuthorClick = viewModel::openUserProfile,
                            onQuotedTweetClick = viewModel::openQuotedTweet,
                            onDeleteTweet = viewModel::deleteTweet,
                            onLikeClick = viewModel::toggleLike,
                            onRepostClick = viewModel::toggleRetweet,
                            onQuoteClick = { viewModel.openComposer(ComposerRequest.Quote(it)) },
                            onReplyClick = { viewModel.openComposer(ComposerRequest.Reply(it)) },
                            onTranslateClick = viewModel::translateTweet,
                            onToggleTranslationOriginal = viewModel::toggleTranslationOriginal,
                            onMediaClick = { tweet, items, idx -> viewModel.openMediaViewer(items, idx, tweet) },
                            onOpenSettingsSheet = { viewModel.setShowSettingsSheet(true) },
                            onSignInClick = viewModel::startSignIn,
                            onSignOutClick = viewModel::signOut,
                            onOpenWebBackend = { viewModel.selectAppTab(AppTab.WEB_BACKEND) },
                            onFeedback = viewModel::showMessage
                        )

                        AppTab.SEARCH -> SearchScreen(
                            query = state.searchQuery,
                            results = state.searchTweets,
                            translations = state.translations,
                            targetLanguageCode = state.translationSettings.targetLanguageCode,
                            isLoading = state.backendStatus.isLoading,
                            chromeVisible = chromeVisible,
                            autoHideBars = state.appSettings.autoHideBarsOnScroll,
                            ownHandle = ownHandle,
                            onChromeVisibilityChanged = { chromeVisible = it },
                            onQueryChange = viewModel::updateSearchQuery,
                            onSubmitSearch = viewModel::submitSearch,
                            onTweetClick = viewModel::openTweetDetail,
                            onAuthorClick = viewModel::openUserProfile,
                            onQuotedTweetClick = viewModel::openQuotedTweet,
                            onDeleteTweet = viewModel::deleteTweet,
                            onLikeClick = viewModel::toggleLike,
                            onRepostClick = viewModel::toggleRetweet,
                            onQuoteClick = { viewModel.openComposer(ComposerRequest.Quote(it)) },
                            onReplyClick = { viewModel.openComposer(ComposerRequest.Reply(it)) },
                            onTranslateClick = viewModel::translateTweet,
                            onToggleTranslationOriginal = viewModel::toggleTranslationOriginal,
                            onMediaClick = { tweet, items, idx -> viewModel.openMediaViewer(items, idx, tweet) },
                            onFeedback = viewModel::showMessage
                        )

                        AppTab.MY_PAGE -> UserProfileScreen(
                            profile = viewedProfile,
                            tweets = state.profileTweets,
                            selectedSection = state.selectedProfileSection,
                            translations = state.translations,
                            targetLanguageCode = state.translationSettings.targetLanguageCode,
                            isLoading = state.backendStatus.isLoading,
                            isOwnProfile = true,
                            showBackButton = false,
                            ownHandle = ownHandle,
                            onBack = { viewModel.selectAppTab(AppTab.HOME) },
                            onSelectSection = viewModel::selectProfileSection,
                            onSetManualHandle = viewModel::setManualHandle,
                            onOpenSettings = { viewModel.setShowSettingsSheet(true) },
                            onToggleFollow = {},
                            onLoadMore = viewModel::loadMoreProfileTweets,
                            onTweetClick = viewModel::openTweetDetail,
                            onAuthorClick = { author ->
                                if (!author.handle.equals(ownHandle, ignoreCase = true)) {
                                    viewModel.selectAppTab(AppTab.HOME)
                                    viewModel.openUserProfile(author)
                                }
                            },
                            onQuotedTweetClick = viewModel::openQuotedTweet,
                            onDeleteTweet = viewModel::deleteTweet,
                            onLikeClick = viewModel::toggleLike,
                            onRepostClick = viewModel::toggleRetweet,
                            onQuoteClick = { viewModel.openComposer(ComposerRequest.Quote(it)) },
                            onReplyClick = { viewModel.openComposer(ComposerRequest.Reply(it)) },
                            onTranslateClick = viewModel::translateTweet,
                            onToggleTranslationOriginal = viewModel::toggleTranslationOriginal,
                            onMediaClick = { tweet, items, idx -> viewModel.openMediaViewer(items, idx, tweet) },
                            onFeedback = viewModel::showMessage
                        )

                        AppTab.WEB_BACKEND -> {
                            // Rendered by the persistent WebView layer at zIndex(5f)
                        }
                    }
                }
            }
            }

            // 3. Expressive Floating Navigation Toolbar (auto-hides on scroll and returns after)
            val showFloatingBar = isAuthenticatedOrDemo &&
                !state.isInSignInWebView &&
                state.selectedDetailTweet == null &&
                !isViewingExternalProfile &&
                state.mediaViewer == null
            AnimatedVisibility(
                visible = showFloatingBar && (chromeVisible || state.selectedAppTab == AppTab.WEB_BACKEND || state.selectedAppTab == AppTab.MY_PAGE),
                enter = slideInVertically(
                    animationSpec = spring(
                        dampingRatio = Spring.DampingRatioNoBouncy,
                        stiffness = Spring.StiffnessHigh
                    )
                ) { it } + fadeIn(tween(130)),
                exit = slideOutVertically(
                    animationSpec = spring(
                        dampingRatio = Spring.DampingRatioNoBouncy,
                        stiffness = Spring.StiffnessMedium
                    )
                ) { it } + fadeOut(tween(130)),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .zIndex(10f)
            ) {
                ExpressiveFloatingNavBar(
                    selectedTab = state.selectedAppTab,
                    onSelectTab = viewModel::selectAppTab,
                    onComposeClick = { viewModel.openComposer(ComposerRequest.NewPost) }
                )
            }

            // 4. Fullscreen Media Viewer overlay (Photos + ExoPlayer Video/GIF)
            AnimatedVisibility(
                visible = state.mediaViewer != null,
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier.zIndex(20f)
            ) {
                state.mediaViewer?.let { payload ->
                    MediaViewerScreen(
                        payload = payload,
                        cookieProvider = viewModel.backend::getCookieHeaderForUrl,
                        defaultMuted = state.appSettings.startVideosMuted,
                        onDismiss = viewModel::closeMediaViewer
                    )
                }
            }

            // 5. Snackbar feedback
            SnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 92.dp, start = 16.dp, end = 16.dp)
                    .zIndex(25f)
            )

            // 6. Quote / Reply / Compose ModalBottomSheet
            state.composerRequest?.let { req ->
                QuoteComposeSheet(
                    request = req,
                    onDismiss = viewModel::closeComposer,
                    onSubmit = viewModel::submitComposer
                )
            }

            // 7. Expressive Settings & Update Checker ModalBottomSheet
            if (state.showSettingsSheet) {
                SettingsSheet(
                    settings = state.themeSettings,
                    appSettings = state.appSettings,
                    translationSettings = state.translationSettings,
                    backendStatus = state.backendStatus,
                    currentUserProfile = state.currentUserProfile,
                    manualHandle = state.manualHandle,
                    updateState = state.updateCheckState,
                    recentReleases = state.recentReleases,
                    isLoadingRecentReleases = state.isLoadingRecentReleases,
                    onSelectMode = viewModel::updateThemeMode,
                    onSelectSeed = viewModel::updateColorSeed,
                    onToggleDynamicColor = viewModel::updateDynamicColor,
                    onUpdateAppSettings = viewModel::updateAppSettings,
                    onUpdateTranslationSettings = viewModel::updateTranslationSettings,
                    onRefreshCurrentUserProfile = viewModel::refreshCurrentUserProfile,
                    onOpenOwnProfile = { viewModel.selectAppTab(AppTab.MY_PAGE) },
                    onSignInClick = viewModel::startSignIn,
                    onSignOutClick = viewModel::signOut,
                    onOpenWebBackend = { viewModel.selectAppTab(AppTab.WEB_BACKEND) },
                    onClearWebCache = viewModel::clearWebCacheAndResync,
                    onCheckForUpdates = viewModel::checkForUpdates,
                    onDownloadAndInstallUpdate = viewModel::downloadAndInstallUpdate,
                    onInstallDownloadedUpdate = viewModel::installDownloadedUpdate,
                    onDismiss = { viewModel.setShowSettingsSheet(false) }
                )
            }
        }
    }
}
