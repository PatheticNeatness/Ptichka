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
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AssistChip
import androidx.compose.material3.ContainedLoadingIndicator
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.ptichka.client.model.MediaItem
import com.ptichka.client.model.QuotedTweet
import com.ptichka.client.model.Tweet
import com.ptichka.client.model.TweetAuthor
import com.ptichka.client.model.TweetTranslation
import com.ptichka.client.ui.components.TweetCard
import com.ptichka.client.ui.i18n.LocalAppStrings
import kotlinx.coroutines.delay

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun SearchScreen(
    query: String,
    results: List<Tweet>,
    translations: Map<String, TweetTranslation>,
    targetLanguageCode: String,
    isLoading: Boolean,
    chromeVisible: Boolean,
    autoHideBars: Boolean,
    onChromeVisibilityChanged: (Boolean) -> Unit,
    onQueryChange: (String) -> Unit,
    onSubmitSearch: (String) -> Unit,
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
    onFeedback: (String) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val s = LocalAppStrings.current
    val quickTopics = listOf("Material 3", "Android", "Jetpack Compose", "Design", "Photography")
    val listState = rememberLazyListState()
    val statusBarTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()

    LaunchedEffect(listState.isScrollInProgress, autoHideBars) {
        if (!autoHideBars) {
            onChromeVisibilityChanged(true)
            return@LaunchedEffect
        }
        if (listState.isScrollInProgress) {
            if (results.isNotEmpty()) {
                onChromeVisibilityChanged(false)
            }
        } else {
            delay(75L)
            onChromeVisibilityChanged(true)
        }
    }

    val bg = MaterialTheme.colorScheme.background
    val topBarGradient = Brush.verticalGradient(
        colorStops = arrayOf(
            0.00f to bg,
            0.78f to bg.copy(alpha = 0.96f),
            0.90f to bg.copy(alpha = 0.55f),
            1.00f to Color.Transparent
        )
    )

    Box(modifier = modifier.fillMaxSize()) {
        if (isLoading && results.isEmpty()) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(top = statusBarTop + 180.dp)
            ) {
                ContainedLoadingIndicator()
            }
        } else if (results.isEmpty()) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(top = statusBarTop + 180.dp, start = 24.dp, end = 24.dp)
            ) {
                Text(
                    text = if (query.isBlank()) s.searchPromptEmpty else s.searchNoMatches,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        } else {
            LazyColumn(
                state = listState,
                contentPadding = PaddingValues(
                    start = 14.dp,
                    end = 14.dp,
                    top = statusBarTop + 210.dp,
                    bottom = 114.dp
                ),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                items(items = results, key = { it.id }) { tweet ->
                    val canDelete = ownHandle.isNotBlank() &&
                        tweet.repostedBy == null &&
                        tweet.author.handle.equals(ownHandle, ignoreCase = true)
                    TweetCard(
                        tweet = tweet,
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
                        onFeedback = onFeedback
                    )
                }
            }
        }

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
                    .padding(horizontal = 16.dp)
            ) {
                Spacer(Modifier.height(10.dp))
                Text(
                    text = s.searchTitle,
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(Modifier.height(10.dp))

                OutlinedTextField(
                    value = query,
                    onValueChange = onQueryChange,
                    placeholder = { Text(s.searchPlaceholder) },
                    singleLine = true,
                    shape = RoundedCornerShape(28.dp),
                    leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                    trailingIcon = {
                        if (query.isNotEmpty()) {
                            IconButton(onClick = { onQueryChange("") }) {
                                Icon(Icons.Rounded.Close, contentDescription = s.searchClear)
                            }
                        }
                    },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { onSubmitSearch(query) }),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                        unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow
                    ),
                    modifier = Modifier.fillMaxWidth()
                )

                Spacer(Modifier.height(8.dp))

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    quickTopics.forEach { topic ->
                        AssistChip(
                            onClick = { onSubmitSearch(topic) },
                            label = { Text(topic) },
                            shape = RoundedCornerShape(16.dp)
                        )
                    }
                }

                Spacer(Modifier.height(22.dp))
            }
        }
    }
}
