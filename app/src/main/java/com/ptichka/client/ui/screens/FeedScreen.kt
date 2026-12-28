package com.ptichka.client.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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
import androidx.compose.material3.ToggleButtonDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.ptichka.client.model.BackendStatus
import com.ptichka.client.model.FeedTab
import com.ptichka.client.model.MediaItem
import com.ptichka.client.model.Tweet
import com.ptichka.client.ui.components.TweetCard

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun FeedScreen(
    tweets: List<Tweet>,
    selectedFeedTab: FeedTab,
    backendStatus: BackendStatus,
    isRefreshing: Boolean,
    onSelectFeedTab: (FeedTab) -> Unit,
    onRefresh: () -> Unit,
    onLoadMore: () -> Unit,
    onTweetClick: (Tweet) -> Unit,
    onLikeClick: (Tweet) -> Unit,
    onRepostClick: (Tweet) -> Unit,
    onQuoteClick: (Tweet) -> Unit,
    onReplyClick: (Tweet) -> Unit,
    onMediaClick: (Tweet, List<MediaItem>, Int) -> Unit,
    onOpenSettingsSheet: () -> Unit,
    onSignInClick: () -> Unit,
    onSignOutClick: () -> Unit,
    onOpenWebBackend: () -> Unit,
    modifier: Modifier = Modifier
) {
    val pullState = rememberPullToRefreshState()

    Column(
        modifier = modifier
            .fillMaxSize()
            .statusBarsPadding()
    ) {
        // Expressive header bar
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

        Spacer(Modifier.height(6.dp))

        PullToRefreshBox(
            isRefreshing = isRefreshing,
            onRefresh = onRefresh,
            state = pullState,
            indicator = {
                PullToRefreshDefaults.LoadingIndicator(
                    state = pullState,
                    isRefreshing = isRefreshing,
                    modifier = Modifier.align(Alignment.TopCenter)
                )
            },
            modifier = Modifier
                .fillMaxSize()
                .weight(1f)
        ) {
            if (tweets.isEmpty()) {
                EmptyOrSyncingFeedState(
                    isLoading = backendStatus.isLoading,
                    statusMessage = backendStatus.lastSyncMessage,
                    currentUrl = backendStatus.currentUrl,
                    capturedOps = backendStatus.capturedGraphQlOps,
                    onRefresh = onRefresh,
                    onOpenWebBackend = onOpenWebBackend
                )
            } else {
                LazyColumn(
                    contentPadding = PaddingValues(
                        start = 14.dp,
                        end = 14.dp,
                        top = 6.dp,
                        bottom = 112.dp
                    ),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    items(items = tweets, key = { it.id }) { tweet ->
                        TweetCard(
                            tweet = tweet,
                            onCardClick = { onTweetClick(tweet) },
                            onLikeClick = { onLikeClick(tweet) },
                            onRepostClick = { onRepostClick(tweet) },
                            onQuoteClick = { onQuoteClick(tweet) },
                            onReplyClick = { onReplyClick(tweet) },
                            onMediaClick = { items, idx -> onMediaClick(tweet, items, idx) }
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
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun EmptyOrSyncingFeedState(
    isLoading: Boolean,
    statusMessage: String,
    currentUrl: String,
    capturedOps: Int,
    onRefresh: () -> Unit,
    onOpenWebBackend: () -> Unit
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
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
                    text = if (isLoading) "Syncing your X timeline…" else "Waiting for X web feed",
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
