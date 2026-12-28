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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.ChatBubbleOutline
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.FormatQuote
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.ptichka.client.model.MediaItem
import com.ptichka.client.model.QuotedTweet
import com.ptichka.client.model.Tweet
import com.ptichka.client.model.TweetAuthor
import com.ptichka.client.model.TweetTranslation
import com.ptichka.client.ui.components.ShareHelper
import com.ptichka.client.ui.components.TweetCard

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun TweetDetailScreen(
    focalTweet: Tweet,
    replies: List<Tweet>,
    translations: Map<String, TweetTranslation>,
    targetLanguageCode: String,
    isLoading: Boolean,
    statusMessage: String = "",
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
        bottomBar = {
            Surface(
                tonalElevation = 4.dp,
                color = MaterialTheme.colorScheme.surfaceContainer,
                shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(horizontal = 16.dp, vertical = 12.dp)
                ) {
                    FilledTonalButton(
                        onClick = { onReplyClick(focalTweet) },
                        shape = RoundedCornerShape(20.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Rounded.ChatBubbleOutline, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("Reply")
                    }
                    Button(
                        onClick = { onQuoteClick(focalTweet) },
                        shape = RoundedCornerShape(20.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Rounded.FormatQuote, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("Quote")
                    }
                }
            }
        },
        modifier = modifier.fillMaxSize()
    ) { innerPadding ->
        LazyColumn(
            contentPadding = PaddingValues(
                start = 14.dp,
                end = 14.dp,
                top = innerPadding.calculateTopPadding() + 8.dp,
                bottom = innerPadding.calculateBottomPadding() + 18.dp
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            item(key = "focal_${focalTweet.id}") {
                TweetCard(
                    tweet = focalTweet,
                    isFocal = true,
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
                    onFeedback = onFeedback
                )
            }

            item(key = "replies_header") {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 4.dp, vertical = 4.dp)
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
                            text = replies.size.toString(),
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
                            text = "No replies loaded yet",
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
                items(items = replies, key = { it.id }) { reply ->
                    TweetCard(
                        tweet = reply,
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
                        onMediaClick = { items, idx -> onMediaClick(reply, items, idx) },
                        onFeedback = onFeedback
                    )
                }

                item(key = "replies_load_more") {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 8.dp)
                    ) {
                        FilledTonalButton(
                            onClick = onLoadMoreReplies,
                            shape = RoundedCornerShape(18.dp)
                        ) {
                            Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Load more replies")
                        }
                    }
                }
            }
        }
    }
}
