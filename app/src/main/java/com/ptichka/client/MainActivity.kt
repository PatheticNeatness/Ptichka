package com.ptichka.client

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.View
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.FloatingActionButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.zIndex
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.ptichka.client.model.AppTab
import com.ptichka.client.model.ComposerRequest
import com.ptichka.client.ui.components.ExpressiveFloatingNavBar
import com.ptichka.client.ui.components.QuoteComposeSheet
import com.ptichka.client.ui.i18n.LocalAppStrings
import com.ptichka.client.ui.i18n.resolveAppStrings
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
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }
    var chromeVisible by remember { mutableStateOf(true) }

    LaunchedEffect(
        state.selectedAppTab,
        state.selectedDetailTweet,
        state.viewedProfile,
        state.isInSignInWebView,
        state.isInternalWebViewOpen
    ) {
        chromeVisible = true
    }

    LaunchedEffect(Unit) {
        viewModel.snackbarMessages.collect { msg ->
            snackbarHostState.showSnackbar(msg)
        }
    }

    val isAuthenticatedOrDemo = state.backendStatus.isSignedIn || state.backendStatus.isDemoMode
    val isViewingExternalProfile = state.viewedProfile != null && state.selectedAppTab != AppTab.MY_PAGE
    val showWebViewFullScreen = state.isInSignInWebView || state.isInternalWebViewOpen
    val appStrings = remember(state.appSettings.appLanguage) {
        resolveAppStrings(state.appSettings.appLanguage)
    }
    val openCurrentPageInXWeb: () -> Unit = {
        val targetUrl = viewModel.currentContextXUrl()
        if (state.appSettings.openXWebInExternalBrowser) {
            runCatching {
                val intent = Intent(Intent.ACTION_VIEW, Uri.parse(targetUrl)).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(intent)
            }.onFailure {
                viewModel.showMessage(appStrings.couldNotOpenExternalBrowser)
            }
        } else {
            viewModel.openInternalWebView(targetUrl)
        }
    }

    BackHandler(
        enabled = state.mediaViewer != null ||
            state.composerRequest != null ||
            state.isInternalWebViewOpen ||
            state.selectedDetailTweet != null ||
            isViewingExternalProfile ||
            state.isInSignInWebView ||
            state.selectedAppTab != AppTab.HOME
    ) {
        when {
            state.mediaViewer != null -> viewModel.closeMediaViewer()
            state.composerRequest != null -> viewModel.closeComposer()
            state.isInternalWebViewOpen -> {
                if (!viewModel.backend.goBackInWebView()) {
                    viewModel.closeInternalWebView()
                }
            }
            state.selectedDetailTweet != null -> viewModel.closeTweetDetail()
            isViewingExternalProfile -> viewModel.closeUserProfile()
            state.isInSignInWebView -> {
                if (!viewModel.backend.goBackInWebView()) {
                    viewModel.cancelSignIn()
                }
            }
            state.selectedAppTab != AppTab.HOME -> viewModel.selectAppTab(AppTab.HOME)
        }
    }

    CompositionLocalProvider(LocalAppStrings provides appStrings) {
    PtichkaTheme(settings = state.themeSettings) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
        ) {
            // 1. Single Persistent X.com WebView Host
            // Kept at full viewport size and full alpha(1f) behind the opaque Compose surface so
            // Chromium never suspends React virtualizer / IntersectionObserver reply loading.
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.background)
                    .zIndex(if (showWebViewFullScreen) 15f else 0f)
            ) {
                if (showWebViewFullScreen) {
                    WebBackendHeader(
                        isSignInMode = state.isInSignInWebView,
                        status = state.backendStatus,
                        onBackClick = {
                            if (!viewModel.backend.goBackInWebView()) {
                                if (state.isInSignInWebView) viewModel.cancelSignIn()
                                else viewModel.closeInternalWebView()
                            }
                        },
                        onReloadClick = { viewModel.backend.reloadWebView() },
                        onDoneClick = {
                            if (state.isInSignInWebView) {
                                if (viewModel.backend.checkAuthCookies()) {
                                    viewModel.cancelSignIn()
                                    viewModel.backend.loadHome(forceReload = false)
                                } else {
                                    viewModel.cancelSignIn()
                                }
                            } else {
                                viewModel.closeInternalWebView()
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
                        wv.isFocusable = showWebViewFullScreen
                        wv.isFocusableInTouchMode = showWebViewFullScreen
                        wv.importantForAccessibility = if (showWebViewFullScreen) {
                            View.IMPORTANT_FOR_ACCESSIBILITY_YES
                        } else {
                            View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                )
            }

            // 2. Native Material 3 Expressive Screens (opaque Surface above live WebView blocks touch leak)
            Surface(
                color = MaterialTheme.colorScheme.background,
                modifier = Modifier
                    .fillMaxSize()
                    .zIndex(2f)
            ) {
            Box(modifier = Modifier.fillMaxSize()) {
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
                        isRefreshing = state.isRefreshingDetail,
                        statusMessage = state.backendStatus.lastSyncMessage,
                        chromeVisible = chromeVisible,
                        autoHideBars = state.appSettings.autoHideBarsOnScroll,
                        useExternalBrowser = state.appSettings.openXWebInExternalBrowser,
                        onChromeVisibilityChanged = { chromeVisible = it },
                        onOpenXWeb = openCurrentPageInXWeb,
                        onRefresh = viewModel::refreshTweetDetail,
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
                        autoHideBars = state.appSettings.autoHideBarsOnScroll,
                        onChromeVisibilityChanged = { chromeVisible = it },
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
                            autoHideBars = state.appSettings.autoHideBarsOnScroll,
                            onChromeVisibilityChanged = { chromeVisible = it },
                            ownHandle = ownHandle,
                            onBack = { viewModel.selectAppTab(AppTab.HOME) },
                            onSelectSection = viewModel::selectProfileSection,
                            onSetManualHandle = viewModel::setManualHandle,
                            onRetryAutoDetectProfile = viewModel::retryAutoDetectOwnProfile,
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
                    }
                }
            }
            }
            }

            // 3. Expressive Floating Navigation Toolbar (auto-hides on scroll and returns after)
            val showFloatingBar = isAuthenticatedOrDemo &&
                !showWebViewFullScreen &&
                state.selectedDetailTweet == null &&
                !isViewingExternalProfile &&
                state.mediaViewer == null
            AnimatedVisibility(
                visible = showFloatingBar && chromeVisible,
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
                    useExternalBrowser = state.appSettings.openXWebInExternalBrowser,
                    onSelectTab = viewModel::selectAppTab,
                    onComposeClick = { viewModel.openComposer(ComposerRequest.NewPost) },
                    onOpenXWebClick = openCurrentPageInXWeb
                )
            }

            // 3b. Standalone Floating "Open X Web" Button on external profile screens
            // (On main tabs it sits on the same row as the bottom floating bar + New Tweet;
            // on TweetDetail it sits on the same row as the Reply & Quote pill.)
            val showStandaloneOpenXWebFab = isAuthenticatedOrDemo &&
                !showWebViewFullScreen &&
                isViewingExternalProfile &&
                state.selectedDetailTweet == null &&
                state.mediaViewer == null &&
                state.composerRequest == null
            AnimatedVisibility(
                visible = showStandaloneOpenXWebFab && chromeVisible,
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
                    .align(Alignment.BottomEnd)
                    .navigationBarsPadding()
                    .padding(end = 16.dp, bottom = 14.dp)
                    .zIndex(12f)
            ) {
                val useExternal = state.appSettings.openXWebInExternalBrowser
                FloatingActionButton(
                    onClick = openCurrentPageInXWeb,
                    shape = CircleShape,
                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                    elevation = FloatingActionButtonDefaults.elevation(defaultElevation = 6.dp),
                    modifier = Modifier.size(56.dp)
                ) {
                    Icon(
                        imageVector = if (useExternal) Icons.AutoMirrored.Rounded.OpenInNew else Icons.Rounded.Public,
                        contentDescription = appStrings.navOpenXWeb
                    )
                }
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
}
