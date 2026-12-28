package com.ptichka.client.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.ChatBubbleOutline
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.FormatQuote
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.FloatingActionButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.ptichka.client.model.MediaItem
import com.ptichka.client.model.QuotedTweet
import com.ptichka.client.model.Tweet
import com.ptichka.client.model.TweetAuthor
import com.ptichka.client.model.TweetTranslation
import com.ptichka.client.ui.components.ReplyPosition
import com.ptichka.client.ui.components.ShareHelper
import com.ptichka.client.ui.components.TweetCard
import com.ptichka.client.ui.components.formatCompactCount
import kotlinx.coroutines.delay

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun TweetDetailScreen(
    focalTweet: Tweet,
    ancestors: List<Tweet> = emptyList(),
    threadContinuations: List<Tweet> = emptyList(),
    replies: List<Tweet>,
    translations: Map<String, TweetTranslation>,
    targetLanguageCode: String,
    isLoading: Boolean,
    isRefreshing: Boolean = false,
    statusMessage: String = "",
    chromeVisible: Boolean = true,
    autoHideBars: Boolean = true,
    useExternalBrowser: Boolean = false,
    onChromeVisibilityChanged: (Boolean) -> Unit = {},
    onOpenXWeb: () -> Unit = {},
    onRefresh: () -> Unit = {},
    onBack: () -> Unit,
    onLoadMoreReplies: () -> Unit,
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
    onOpenReplyDetail: (Tweet) -> Unit,
    onFeedback: (String) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val listState = rememberLazyListState()
    val pullState = rememberPullToRefreshState()
    val currentRepliesCount by rememberUpdatedState(replies.size)
    val currentIsLoading by rememberUpdatedState(isLoading)
    val currentOnLoadMore by rememberUpdatedState(onLoadMoreReplies)

    // Automatic infinite scroll for replies: load next batch as the user scrolls near the bottom
    LaunchedEffect(listState, focalTweet.id) {
        var lastAutoLoadMs = 0L
        var lastAutoLoadSize = -1
        snapshotFlow {
            val info = listState.layoutInfo
            val lastVisible = info.visibleItemsInfo.lastOrNull()?.index ?: -1
            lastVisible to info.totalItemsCount
        }.collect { (lastVisible, totalItems) ->
            val count = currentRepliesCount
            if (count > 0 && !currentIsLoading && totalItems > 0 && lastVisible >= totalItems - 3) {
                val now = System.currentTimeMillis()
                val grewSinceLast = count != lastAutoLoadSize
                val cooldownMs = if (grewSinceLast) 1800L else 5500L
                if (now - lastAutoLoadMs >= cooldownMs) {
                    lastAutoLoadMs = now
                    lastAutoLoadSize = count
                    currentOnLoadMore()
                }
            }
        }
    }

    LaunchedEffect(listState.isScrollInProgress, autoHideBars) {
        if (!autoHideBars) {
            onChromeVisibilityChanged(true)
            return@LaunchedEffect
        }
        if (listState.isScrollInProgress) {
            onChromeVisibilityChanged(false)
        } else {
            delay(75L)
            onChromeVisibilityChanged(true)
        }
    }

    val hideOnDragConnection = remember(autoHideBars) {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (!autoHideBars) return Offset.Zero
                if (source == NestedScrollSource.UserInput) {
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

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Post", style = MaterialTheme.typography.titleLarge) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    IconButton(
                        onClick = {
                            ShareHelper.copyToClipboard(context, focalTweet.statusUrl, "Post link")
                            onFeedback("Link copied to clipboard")
                        }
                    ) {
                        Icon(Icons.Rounded.ContentCopy, contentDescription = "Copy link")
                    }
                    IconButton(
                        onClick = {
                            ShareHelper.shareText(context, focalTweet.statusUrl, "Share post")
                        }
                    ) {
                        Icon(Icons.Rounded.Share, contentDescription = "Share post")
                    }
                }
            )
        },
        modifier = modifier.fillMaxSize()
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .nestedScroll(hideOnDragConnection)
        ) {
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
                        .padding(top = innerPadding.calculateTopPadding() + 8.dp)
                )
            },
            modifier = Modifier.fillMaxSize()
        ) {
        LazyColumn(
            state = listState,
            contentPadding = PaddingValues(
                start = 14.dp,
                end = 14.dp,
                top = innerPadding.calculateTopPadding() + 8.dp,
                bottom = innerPadding.calculateBottomPadding() + 104.dp
            ),
            verticalArrangement = Arrangement.spacedBy(0.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            if (ancestors.isNotEmpty() || threadContinuations.isNotEmpty()) {
                item(key = "thread_badge") {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp)
                    ) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.primaryContainer
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Forum,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier.size(15.dp)
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = "Thread (${ancestors.size + 1 + threadContinuations.size} posts)",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                            }
                        }
                    }
                }
            }

            if (ancestors.isNotEmpty()) {
                itemsIndexed(items = ancestors, key = { _, t -> "anc_${t.id}" }) { idx, ancestor ->
                    TweetCard(
                        tweet = ancestor,
                        connectTop = idx > 0,
                        connectBottom = true,
                        translation = translations[ancestor.id],
                        targetLanguageCode = targetLanguageCode,
                        canDelete = ownHandle.isNotBlank() && ancestor.author.handle.equals(ownHandle, ignoreCase = true),
                        onDeleteClick = { onDeleteTweet(ancestor) },
                        onCardClick = { onOpenReplyDetail(ancestor) },
                        onAuthorClick = onAuthorClick,
                        onQuotedTweetClick = onQuotedTweetClick,
                        onLikeClick = { onLikeClick(ancestor) },
                        onRepostClick = { onRepostClick(ancestor) },
                        onQuoteClick = { onQuoteClick(ancestor) },
                        onReplyClick = { onReplyClick(ancestor) },
                        onTranslateClick = { onTranslateClick(ancestor) },
                        onToggleTranslationOriginal = { onToggleTranslationOriginal(ancestor.id) },
                        onMediaClick = { items, mIdx -> onMediaClick(ancestor, items, mIdx) },
                        onFeedback = onFeedback
                    )
                }
            }

            item(key = "focal_${focalTweet.id}") {
                val hasContinuations = threadContinuations.isNotEmpty()
                TweetCard(
                    tweet = focalTweet,
                    isFocal = true,
                    connectTop = ancestors.isNotEmpty(),
                    connectBottom = hasContinuations,
                    translation = translations[focalTweet.id],
                    targetLanguageCode = targetLanguageCode,
                    canDelete = ownHandle.isNotBlank() && focalTweet.author.handle.equals(ownHandle, ignoreCase = true),
                    onDeleteClick = { onDeleteTweet(focalTweet) },
                    onCardClick = {},
                    onAuthorClick = onAuthorClick,
                    onQuotedTweetClick = onQuotedTweetClick,
                    onLikeClick = { onLikeClick(focalTweet) },
                    onRepostClick = { onRepostClick(focalTweet) },
                    onQuoteClick = { onQuoteClick(focalTweet) },
                    onReplyClick = { onReplyClick(focalTweet) },
                    onTranslateClick = { onTranslateClick(focalTweet) },
                    onToggleTranslationOriginal = { onToggleTranslationOriginal(focalTweet.id) },
                    onMediaClick = { items, idx -> onMediaClick(focalTweet, items, idx) },
                    onFeedback = onFeedback,
                    modifier = Modifier.padding(bottom = if (hasContinuations) 0.dp else 12.dp)
                )
            }

            if (threadContinuations.isNotEmpty()) {
                itemsIndexed(items = threadContinuations, key = { _, t -> "cont_${t.id}" }) { idx, cont ->
                    val hasNext = idx < threadContinuations.lastIndex
                    TweetCard(
                        tweet = cont,
                        isFocal = true,
                        connectTop = true,
                        connectBottom = hasNext,
                        translation = translations[cont.id],
                        targetLanguageCode = targetLanguageCode,
                        canDelete = ownHandle.isNotBlank() && cont.author.handle.equals(ownHandle, ignoreCase = true),
                        onDeleteClick = { onDeleteTweet(cont) },
                        onCardClick = { onOpenReplyDetail(cont) },
                        onAuthorClick = onAuthorClick,
                        onQuotedTweetClick = onQuotedTweetClick,
                        onLikeClick = { onLikeClick(cont) },
                        onRepostClick = { onRepostClick(cont) },
                        onQuoteClick = { onQuoteClick(cont) },
                        onReplyClick = { onReplyClick(cont) },
                        onTranslateClick = { onTranslateClick(cont) },
                        onToggleTranslationOriginal = { onToggleTranslationOriginal(cont.id) },
                        onMediaClick = { items, mIdx -> onMediaClick(cont, items, mIdx) },
                        onFeedback = onFeedback,
                        modifier = Modifier.padding(bottom = if (hasNext) 0.dp else 12.dp)
                    )
                }
            }

            item(key = "replies_header") {
                val reportedTotal = focalTweet.replyCount
                val countBadgeText = when {
                    reportedTotal > replies.size && replies.isNotEmpty() ->
                        "${replies.size} / ${formatCompactCount(reportedTotal)}"
                    reportedTotal > 0 -> formatCompactCount(reportedTotal)
                    else -> replies.size.toString()
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 4.dp, vertical = 8.dp)
                ) {
                    Text(
                        text = "Replies",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Spacer(Modifier.width(8.dp))
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.secondaryContainer
                    ) {
                        Text(
                            text = countBadgeText,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                        )
                    }
                }
            }

            if (isLoading && replies.isEmpty()) {
                item(key = "replies_loading") {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 24.dp)
                    ) {
                        LoadingIndicator()
                    }
                }
            } else if (replies.isEmpty()) {
                item(key = "replies_empty") {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 20.dp)
                    ) {
                        Text(
                            text = if (focalTweet.replyCount > 0) {
                                "No visible replies loaded yet (some replies on X may be hidden, from protected accounts, or deleted)"
                            } else {
                                "No replies loaded yet"
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (statusMessage.isNotBlank()) {
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = statusMessage,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f)
                            )
                        }
                        Spacer(Modifier.height(10.dp))
                        FilledTonalButton(
                            onClick = onLoadMoreReplies,
                            shape = RoundedCornerShape(18.dp)
                        ) {
                            Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Fetch replies")
                        }
                    }
                }
            } else {
                itemsIndexed(items = replies, key = { _, reply -> reply.id }) { idx, reply ->
                    val pos = when {
                        replies.size == 1 -> ReplyPosition.SINGLE
                        idx == 0 -> ReplyPosition.FIRST
                        idx == replies.lastIndex -> ReplyPosition.LAST
                        else -> ReplyPosition.MIDDLE
                    }
                    TweetCard(
                        tweet = reply,
                        isReply = true,
                        replyPosition = pos,
                        focalAuthorHandle = focalTweet.author.handle,
                        translation = translations[reply.id],
                        targetLanguageCode = targetLanguageCode,
                        canDelete = ownHandle.isNotBlank() && reply.author.handle.equals(ownHandle, ignoreCase = true),
                        onDeleteClick = { onDeleteTweet(reply) },
                        onCardClick = { onOpenReplyDetail(reply) },
                        onAuthorClick = onAuthorClick,
                        onQuotedTweetClick = onQuotedTweetClick,
                        onLikeClick = { onLikeClick(reply) },
                        onRepostClick = { onRepostClick(reply) },
                        onQuoteClick = { onQuoteClick(reply) },
                        onReplyClick = { onReplyClick(reply) },
                        onTranslateClick = { onTranslateClick(reply) },
                        onToggleTranslationOriginal = { onToggleTranslationOriginal(reply.id) },
                        onMediaClick = { items, mIdx -> onMediaClick(reply, items, mIdx) },
                        onFeedback = onFeedback,
                        modifier = Modifier.padding(bottom = if (idx == replies.lastIndex) 6.dp else 3.dp)
                    )
                }

                item(key = "replies_load_more") {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 8.dp)
                    ) {
                        if (isLoading) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.padding(vertical = 6.dp)
                            ) {
                                LoadingIndicator(modifier = Modifier.size(22.dp))
                                Text(
                                    text = "Loading more replies…",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        } else {
                            TextButton(
                                onClick = onLoadMoreReplies,
                                shape = RoundedCornerShape(18.dp)
                            ) {
                                Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Load more replies")
                            }
                        }
                    }
                }
            }
        }
        }

        // Floating Reply & Quote pill + Open X Web button aligned on the exact same row —
        // both disappear and return smoothly together with scrolling.
        AnimatedVisibility(
            visible = chromeVisible,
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
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(start = 16.dp, end = 16.dp, bottom = 14.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Surface(
                    shape = RoundedCornerShape(28.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    tonalElevation = 6.dp,
                    shadowElevation = 10.dp
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                    ) {
                        FilledTonalButton(
                            onClick = { onReplyClick(focalTweet) },
                            shape = RoundedCornerShape(20.dp),
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)
                        ) {
                            Icon(Icons.Rounded.ChatBubbleOutline, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Reply")
                        }
                        Button(
                            onClick = { onQuoteClick(focalTweet) },
                            shape = RoundedCornerShape(20.dp),
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)
                        ) {
                            Icon(Icons.Rounded.FormatQuote, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Quote")
                        }
                    }
                }

                Spacer(Modifier.width(10.dp))

                FloatingActionButton(
                    onClick = onOpenXWeb,
                    shape = CircleShape,
                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                    elevation = FloatingActionButtonDefaults.elevation(defaultElevation = 8.dp),
                    modifier = Modifier.size(56.dp)
                ) {
                    Icon(
                        imageVector = if (useExternalBrowser) Icons.AutoMirrored.Rounded.OpenInNew else Icons.Rounded.Public,
                        contentDescription = "Open post in X Web"
                    )
                }
            }
        }
        }
    }
}
