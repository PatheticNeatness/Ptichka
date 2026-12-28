package com.ptichka.client.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Login
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.ContainedLoadingIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.unit.dp
import com.ptichka.client.model.BackendStatus
import com.ptichka.client.model.FeedTab
import com.ptichka.client.model.MediaItem
import com.ptichka.client.model.QuotedTweet
import com.ptichka.client.model.Tweet
import com.ptichka.client.model.TweetAuthor
import com.ptichka.client.model.TweetTranslation
import com.ptichka.client.ui.components.TweetCard
import kotlinx.coroutines.delay

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun FeedScreen(
    tweets: List<Tweet>,
    translations: Map<String, TweetTranslation>,
    targetLanguageCode: String,
    selectedFeedTab: FeedTab,
    backendStatus: BackendStatus,
    isRefreshing: Boolean,
    chromeVisible: Boolean,
    autoHideBars: Boolean,
    onChromeVisibilityChanged: (Boolean) -> Unit,
    onSelectFeedTab: (FeedTab) -> Unit,
    onRefresh: () -> Unit,
    onLoadMore: () -> Unit,
    onTweetClick: (Tweet) -> Unit,
    onAuthorClick: (TweetAuthor) -> Unit,
    onQuotedTweetClick: (QuotedTweet) -> Unit = {},
    ownHandle: String = "",
    onDeleteTweet: (Tweet) -> Unit = {},
    onLikeClick: (Tweet) -> Unit,
    onRepostClick: (Tweet) -> Unit,
    onQuoteClick: (Tweet) -> Unit,
    onReplyClick: (Tweet) -> Unit,
    onTranslateClick: (Tweet) -> Unit,
    onToggleTranslationOriginal: (String) -> Unit,
    onMediaClick: (Tweet, List<MediaItem>, Int) -> Unit,
    onOpenSettingsSheet: () -> Unit,
    onSignInClick: () -> Unit,
    onSignOutClick: () -> Unit,
    onOpenWebBackend: () -> Unit,
    onFeedback: (String) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val pullState = rememberPullToRefreshState()
    val listState = rememberLazyListState()
    val statusBarTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()

    // Scroll back to top smoothly when switching between For you and Following
    LaunchedEffect(selectedFeedTab) {
        onChromeVisibilityChanged(true)
        if (listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 0) {
            listState.scrollToItem(0)
        }
    }

    // Automatic infinite scroll when nearing the end of the timeline
    var lastAutoLoadMs by remember { mutableLongStateOf(0L) }
    val shouldAutoLoadMore by remember(tweets.size, backendStatus.isLoading) {
        derivedStateOf {
            if (tweets.size < 4 || backendStatus.isLoading) return@derivedStateOf false
            val lastVisible = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            lastVisible >= tweets.size - 3
        }
    }
    LaunchedEffect(shouldAutoLoadMore, tweets.size) {
        if (shouldAutoLoadMore) {
            val now = System.currentTimeMillis()
            if (now - lastAutoLoadMs >= 3200L) {
                lastAutoLoadMs = now
                onLoadMore()
            }
        }
    }

    // Hide top & bottom bars while actively scrolling; return snappily once scrolling stops
    LaunchedEffect(listState.isScrollInProgress, autoHideBars) {
        if (!autoHideBars) {
            onChromeVisibilityChanged(true)
            return@LaunchedEffect
        }
        if (listState.isScrollInProgress) {
            if (tweets.isNotEmpty()) {
                onChromeVisibilityChanged(false)
            }
        } else {
            delay(75L)
            onChromeVisibilityChanged(true)
        }
    }

    val hideOnDragConnection = remember(tweets.size, autoHideBars) {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (!autoHideBars) return Offset.Zero
                if (source == NestedScrollSource.UserInput && tweets.isNotEmpty()) {
                    if (available.y < -6f || (available.y > 6f && listState.firstVisibleItemIndex > 0)) {
                        onChromeVisibilityChanged(false)
                    } else if (available.y > 4f && listState.firstVisibleItemIndex == 0 && listState.firstVisibleItemScrollOffset < 24) {
                        onChromeVisibilityChanged(true)
                    }
                }
                return Offset.Zero
            }
        }
    }

    val bg = MaterialTheme.colorScheme.background
    val topBarGradient = Brush.verticalGradient(
        colorStops = arrayOf(
            0.00f to bg,
            0.74f to bg.copy(alpha = 0.96f),
            0.88f to bg.copy(alpha = 0.60f),
            1.00f to Color.Transparent
        )
    )

    Box(modifier = modifier.fillMaxSize()) {
        PullToRefreshBox(
            isRefreshing = isRefreshing,
            onRefresh = onRefresh,
            state = pullState,
            indicator = {
                PullToRefreshDefaults.LoadingIndicator(
                    state = pullState,
                    isRefreshing = isRefreshing,
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = statusBarTop + 124.dp)
                )
            },
            modifier = Modifier
                .fillMaxSize()
                .nestedScroll(hideOnDragConnection)
        ) {
            if (tweets.isEmpty()) {
                EmptyOrSyncingFeedState(
                    isLoading = backendStatus.isLoading,
                    feedTab = selectedFeedTab,
                    statusMessage = backendStatus.lastSyncMessage,
                    currentUrl = backendStatus.currentUrl,
                    capturedOps = backendStatus.capturedGraphQlOps,
                    onRefresh = onRefresh,
                    onOpenWebBackend = onOpenWebBackend,
                    modifier = Modifier.padding(top = statusBarTop + 112.dp)
                )
            } else {
                LazyColumn(
                    state = listState,
                    contentPadding = PaddingValues(
                        start = 14.dp,
                        end = 14.dp,
                        top = statusBarTop + 134.dp,
                        bottom = 114.dp
                    ),
                    verticalArrangement = Arrangement.spacedBy(0.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    itemsIndexed(items = tweets, key = { _, t -> t.id }) { index, tweet ->
                        val prev = tweets.getOrNull(index - 1)
                        val next = tweets.getOrNull(index + 1)
                        val connectTop = prev != null && isChainedThreadPair(prev, tweet)
                        val connectBottom = next != null && isChainedThreadPair(tweet, next)
                        val canDelete = ownHandle.isNotBlank() &&
                            tweet.repostedBy == null &&
                            tweet.author.handle.equals(ownHandle, ignoreCase = true)
                        TweetCard(
                            tweet = tweet,
                            connectTop = connectTop,
                            connectBottom = connectBottom,
                            translation = translations[tweet.id],
                            targetLanguageCode = targetLanguageCode,
                            canDelete = canDelete,
                            onDeleteClick = { onDeleteTweet(tweet) },
                            onCardClick = { onTweetClick(tweet) },
                            onAuthorClick = onAuthorClick,
                            onQuotedTweetClick = onQuotedTweetClick,
                            onLikeClick = { onLikeClick(tweet) },
                            onRepostClick = { onRepostClick(tweet) },
                            onQuoteClick = { onQuoteClick(tweet) },
                            onReplyClick = { onReplyClick(tweet) },
                            onTranslateClick = { onTranslateClick(tweet) },
                            onToggleTranslationOriginal = { onToggleTranslationOriginal(tweet.id) },
                            onMediaClick = { items, idx -> onMediaClick(tweet, items, idx) },
                            onFeedback = onFeedback,
                            modifier = Modifier.padding(bottom = if (connectBottom) 0.dp else 12.dp)
                        )
                    }

                    item(key = "load_more_footer") {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 12.dp)
                        ) {
                            if (backendStatus.isLoading) {
                                ContainedLoadingIndicator()
                            } else {
                                FilledTonalButton(
                                    onClick = onLoadMore,
                                    shape = RoundedCornerShape(22.dp)
                                ) {
                                    Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(8.dp))
                                    Text("Load more posts")
                                }
                            }
                        }
                    }
                }
            }
        }

        // Floating Expressive Top Bar with bottom gradient into transparency
        AnimatedVisibility(
            visible = chromeVisible,
            enter = slideInVertically(
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioNoBouncy,
                    stiffness = Spring.StiffnessHigh
                )
            ) { -it } + fadeIn(tween(130)),
            exit = slideOutVertically(
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioNoBouncy,
                    stiffness = Spring.StiffnessMedium
                )
            ) { -it } + fadeOut(tween(130)),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(topBarGradient)
                    .statusBarsPadding()
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 10.dp)
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Ptichka",
                            style = MaterialTheme.typography.headlineMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        val subtitle = when {
                            backendStatus.isDemoMode -> "Demo Preview · Tap Sign in for live X"
                            !backendStatus.activeUserHandle.isNullOrBlank() -> "@${backendStatus.activeUserHandle} · ${backendStatus.lastSyncMessage}"
                            else -> backendStatus.lastSyncMessage
                        }
                        Text(
                            text = subtitle,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1
                        )
                    }

                    FilledTonalIconButton(onClick = onOpenSettingsSheet) {
                        Icon(Icons.Rounded.Settings, contentDescription = "Settings & updates")
                    }

                    Spacer(Modifier.width(6.dp))

                    if (backendStatus.isDemoMode) {
                        FilledTonalIconButton(onClick = onSignInClick) {
                            Icon(Icons.AutoMirrored.Rounded.Login, contentDescription = "Sign in with X")
                        }
                    } else {
                        FilledTonalIconButton(onClick = onSignOutClick) {
                            Icon(Icons.AutoMirrored.Rounded.Logout, contentDescription = "Sign out")
                        }
                    }
                }

                // Expressive ToggleButton feed switcher (For you / Following)
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp)
                ) {
                    FeedTab.entries.forEach { tab ->
                        val checked = selectedFeedTab == tab
                        ToggleButton(
                            checked = checked,
                            onCheckedChange = { if (it) onSelectFeedTab(tab) },
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(
                                text = tab.label,
                                style = MaterialTheme.typography.labelLarge
                            )
                        }
                    }
                }

                // Soft transparent fade apron below the top bar
                Spacer(Modifier.height(22.dp))
            }
        }
    }
}

private fun isChainedThreadPair(prev: Tweet, next: Tweet): Boolean {
    if (!next.inReplyToTweetId.isNullOrBlank() && next.inReplyToTweetId == prev.id) {
        return true
    }
    if (!prev.conversationId.isNullOrBlank() &&
        prev.conversationId == next.conversationId &&
        prev.author.handle.equals(next.author.handle, ignoreCase = true)
    ) {
        return true
    }
    return false
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun EmptyOrSyncingFeedState(
    isLoading: Boolean,
    feedTab: FeedTab,
    statusMessage: String,
    currentUrl: String,
    capturedOps: Int,
    onRefresh: () -> Unit,
    onOpenWebBackend: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .fillMaxSize()
            .padding(28.dp)
    ) {
        Surface(
            shape = RoundedCornerShape(28.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.padding(28.dp)
            ) {
                ContainedLoadingIndicator()
                Spacer(Modifier.height(18.dp))
                Text(
                    text = if (isLoading) "Syncing ${feedTab.label}…" else "Waiting for ${feedTab.label} feed",
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = statusMessage.ifBlank { "X's web session is loading in the background." },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "${currentUrl.removePrefix("https://")} · $capturedOps API ops detected",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
                    maxLines = 1
                )
                Spacer(Modifier.height(18.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    FilledTonalButton(
                        onClick = onRefresh,
                        shape = RoundedCornerShape(20.dp)
                    ) {
                        Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Retry Sync")
                    }
                    FilledTonalButton(
                        onClick = onOpenWebBackend,
                        shape = RoundedCornerShape(20.dp)
                    ) {
                        Icon(Icons.Rounded.Public, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Open X Web")
                    }
                }
            }
        }
    }
}
