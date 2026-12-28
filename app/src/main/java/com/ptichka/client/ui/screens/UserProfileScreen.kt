package com.ptichka.client.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material3.Button
import androidx.compose.material3.ContainedLoadingIndicator
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ToggleButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.ptichka.client.model.MediaItem
import com.ptichka.client.model.ProfileSection
import com.ptichka.client.model.QuotedTweet
import com.ptichka.client.model.Tweet
import com.ptichka.client.model.TweetAuthor
import com.ptichka.client.model.TweetTranslation
import com.ptichka.client.model.UserProfile
import com.ptichka.client.ui.components.AvatarBadge
import com.ptichka.client.ui.components.ShareHelper
import com.ptichka.client.ui.components.TweetCard
import com.ptichka.client.ui.components.formatCompactCount
import com.ptichka.client.ui.components.formatTweetText
import kotlinx.coroutines.delay

@OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalLayoutApi::class)
@Composable
fun UserProfileScreen(
    profile: UserProfile?,
    tweets: List<Tweet>,
    selectedSection: ProfileSection,
    translations: Map<String, TweetTranslation>,
    targetLanguageCode: String,
    isLoading: Boolean,
    isOwnProfile: Boolean,
    showBackButton: Boolean = true,
    autoHideBars: Boolean = true,
    onChromeVisibilityChanged: (Boolean) -> Unit = {},
    ownHandle: String = "",
    onBack: () -> Unit,
    onSelectSection: (ProfileSection) -> Unit,
    onSetManualHandle: (String) -> Unit = {},
    onRetryAutoDetectProfile: () -> Unit = {},
    onOpenSettings: () -> Unit = {},
    onToggleFollow: () -> Unit,
    onLoadMore: () -> Unit,
    onTweetClick: (Tweet) -> Unit,
    onAuthorClick: (TweetAuthor) -> Unit,
    onQuotedTweetClick: (QuotedTweet) -> Unit = {},
    onLikeClick: (Tweet) -> Unit,
    onRepostClick: (Tweet) -> Unit,
    onQuoteClick: (Tweet) -> Unit,
    onReplyClick: (Tweet) -> Unit,
    onDeleteTweet: (Tweet) -> Unit = {},
    onTranslateClick: (Tweet) -> Unit,
    onToggleTranslationOriginal: (String) -> Unit,
    onMediaClick: (Tweet, List<MediaItem>, Int) -> Unit,
    onFeedback: (String) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current

    if (profile == null) {
        // Automatically resolving signed-in user's X handle (Relay / XDS / /i/user/<twid> redirect).
        // Only reveal the optional manual fallback input if auto-resolution hasn't finished after 7s.
        var handleInput by rememberSaveable { mutableStateOf("") }
        var showManualFallback by remember { mutableStateOf(false) }
        LaunchedEffect(showManualFallback) {
            if (!showManualFallback) {
                delay(7000L)
                showManualFallback = true
            }
        }
        Box(
            contentAlignment = Alignment.Center,
            modifier = modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .statusBarsPadding()
                .padding(24.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(28.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.padding(24.dp)
                ) {
                    ContainedLoadingIndicator()
                    Spacer(Modifier.height(16.dp))
                    Text(
                        text = if (showManualFallback) "My Page" else "Loading My Page…",
                        style = MaterialTheme.typography.headlineSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = if (showManualFallback) {
                            "Still waiting for X to return your @username. You can retry auto-detect or enter it once below."
                        } else {
                            "Detecting your signed-in X account automatically…"
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (showManualFallback) {
                        Spacer(Modifier.height(14.dp))
                        FilledTonalButton(
                            onClick = {
                                showManualFallback = false
                                onRetryAutoDetectProfile()
                            },
                            shape = RoundedCornerShape(18.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Retry auto-detect")
                        }
                        Spacer(Modifier.height(12.dp))
                        OutlinedTextField(
                            value = handleInput,
                            onValueChange = { handleInput = it },
                            label = { Text("Or enter your X @username") },
                            placeholder = { Text("e.g. elonmusk") },
                            singleLine = true,
                            shape = RoundedCornerShape(18.dp),
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(Modifier.height(10.dp))
                        Button(
                            onClick = { onSetManualHandle(handleInput) },
                            enabled = handleInput.trim().removePrefix("@").isNotBlank(),
                            shape = RoundedCornerShape(18.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Load My Page")
                        }
                    }
                }
            }
        }
        return
    }

    val sections = if (isOwnProfile) {
        listOf(ProfileSection.POSTS, ProfileSection.REPLIES, ProfileSection.LIKES, ProfileSection.MEDIA)
    } else {
        listOf(ProfileSection.POSTS, ProfileSection.REPLIES, ProfileSection.MEDIA)
    }

    val displayedTweets = if (selectedSection == ProfileSection.MEDIA) {
        tweets.filter { it.media.isNotEmpty() }
    } else {
        tweets
    }
    val listState = rememberLazyListState()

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

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .nestedScroll(hideOnDragConnection)
    ) {
        LazyColumn(
            state = listState,
            contentPadding = PaddingValues(bottom = if (showBackButton) 92.dp else 116.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier
                .fillMaxSize()
                .navigationBarsPadding()
        ) {
            item(key = "profile_header_${profile.handle}") {
                Column(modifier = Modifier.fillMaxWidth()) {
                    // Banner + Back / Share / Settings buttons
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(172.dp)
                            .background(
                                Brush.linearGradient(
                                    listOf(
                                        MaterialTheme.colorScheme.primaryContainer,
                                        MaterialTheme.colorScheme.secondaryContainer
                                    )
                                )
                            )
                    ) {
                        if (profile.bannerUrl.isNotBlank()) {
                            AsyncImage(
                                model = profile.bannerUrl,
                                contentDescription = "${profile.name} banner",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(
                                    Brush.verticalGradient(
                                        listOf(
                                            Color.Black.copy(alpha = 0.45f),
                                            Color.Transparent,
                                            MaterialTheme.colorScheme.background.copy(alpha = 0.65f)
                                        )
                                    )
                                )
                        )

                        if (showBackButton) {
                            IconButton(
                                onClick = onBack,
                                colors = IconButtonDefaults.filledIconButtonColors(
                                    containerColor = Color.Black.copy(alpha = 0.45f),
                                    contentColor = Color.White
                                ),
                                modifier = Modifier
                                    .statusBarsPadding()
                                    .padding(12.dp)
                                    .align(Alignment.TopStart)
                            ) {
                                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                            }
                        } else {
                            IconButton(
                                onClick = onOpenSettings,
                                colors = IconButtonDefaults.filledIconButtonColors(
                                    containerColor = Color.Black.copy(alpha = 0.45f),
                                    contentColor = Color.White
                                ),
                                modifier = Modifier
                                    .statusBarsPadding()
                                    .padding(12.dp)
                                    .align(Alignment.TopStart)
                            ) {
                                Icon(Icons.Rounded.Settings, contentDescription = "Settings")
                            }
                        }

                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier
                                .statusBarsPadding()
                                .padding(12.dp)
                                .align(Alignment.TopEnd)
                        ) {
                            val profileUrl = "https://x.com/${profile.handle}"
                            IconButton(
                                onClick = {
                                    ShareHelper.copyToClipboard(context, profileUrl, "Profile link")
                                    onFeedback("Profile link copied")
                                },
                                colors = IconButtonDefaults.filledIconButtonColors(
                                    containerColor = Color.Black.copy(alpha = 0.45f),
                                    contentColor = Color.White
                                )
                            ) {
                                Icon(Icons.Rounded.ContentCopy, contentDescription = "Copy profile link")
                            }
                            IconButton(
                                onClick = {
                                    ShareHelper.shareText(context, profileUrl, "Share profile")
                                },
                                colors = IconButtonDefaults.filledIconButtonColors(
                                    containerColor = Color.Black.copy(alpha = 0.45f),
                                    contentColor = Color.White
                                )
                            ) {
                                Icon(Icons.Rounded.Share, contentDescription = "Share profile")
                            }
                        }
                    }

                    // Avatar + Follow/Refresh button row overlapping banner
                    Row(
                        verticalAlignment = Alignment.Bottom,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp)
                            .offset(y = (-34).dp)
                    ) {
                        Surface(
                            shape = RoundedCornerShape(22.dp),
                            color = MaterialTheme.colorScheme.background,
                            border = BorderStroke(3.dp, MaterialTheme.colorScheme.background),
                            shadowElevation = 4.dp
                        ) {
                            Box(modifier = Modifier.padding(3.dp)) {
                                AvatarBadge(
                                    url = profile.avatarUrl,
                                    name = profile.name,
                                    sizeDp = 76
                                )
                            }
                        }

                        if (isOwnProfile) {
                            FilledTonalButton(
                                onClick = { onSelectSection(selectedSection) },
                                shape = RoundedCornerShape(20.dp),
                                modifier = Modifier.padding(bottom = 4.dp)
                            ) {
                                Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Refresh")
                            }
                        } else {
                            if (profile.isFollowing) {
                                FilledTonalButton(
                                    onClick = onToggleFollow,
                                    shape = RoundedCornerShape(20.dp),
                                    modifier = Modifier.padding(bottom = 4.dp)
                                ) {
                                    Text("Following")
                                }
                            } else {
                                Button(
                                    onClick = onToggleFollow,
                                    shape = RoundedCornerShape(20.dp),
                                    modifier = Modifier.padding(bottom = 4.dp)
                                ) {
                                    Text("Follow")
                                }
                            }
                        }
                    }

                    // Profile identity, bio, metadata & stats
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .offset(y = (-20).dp)
                            .padding(horizontal = 16.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = profile.name,
                                style = MaterialTheme.typography.headlineSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false)
                            )
                            if (profile.isVerified) {
                                Spacer(Modifier.width(6.dp))
                                Icon(
                                    imageVector = Icons.Rounded.Verified,
                                    contentDescription = "Verified",
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                            if (profile.isProtected) {
                                Spacer(Modifier.width(6.dp))
                                Icon(
                                    imageVector = Icons.Rounded.Lock,
                                    contentDescription = "Protected account",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }

                        Text(
                            text = "@${profile.handle}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        if (profile.bio.isNotBlank()) {
                            Spacer(Modifier.height(10.dp))
                            Text(
                                text = formatTweetText(profile.bio, MaterialTheme.colorScheme.primary),
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }

                        val hasMeta = profile.location.isNotBlank() ||
                            profile.website.isNotBlank() ||
                            profile.joinedDate.isNotBlank()
                        if (hasMeta) {
                            Spacer(Modifier.height(10.dp))
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                if (profile.location.isNotBlank()) {
                                    ProfileMetaPill(Icons.Rounded.LocationOn, profile.location)
                                }
                                if (profile.website.isNotBlank()) {
                                    ProfileMetaPill(
                                        Icons.Rounded.Link,
                                        profile.website.removePrefix("https://").removePrefix("http://")
                                    )
                                }
                                if (profile.joinedDate.isNotBlank()) {
                                    ProfileMetaPill(Icons.Rounded.CalendarMonth, "Joined ${profile.joinedDate}")
                                }
                            }
                        }

                        if (profile.followingCount != null || profile.followersCount != null || profile.postsCount != null) {
                            Spacer(Modifier.height(14.dp))
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                profile.followingCount?.let {
                                    ProfileStatPill(
                                        value = formatCompactCount(it).ifBlank { "0" },
                                        label = "Following",
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                                profile.followersCount?.let {
                                    ProfileStatPill(
                                        value = formatCompactCount(it).ifBlank { "0" },
                                        label = "Followers",
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                                profile.postsCount?.let {
                                    ProfileStatPill(
                                        value = formatCompactCount(it).ifBlank { "0" },
                                        label = "Posts",
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                            }
                        }

                        Spacer(Modifier.height(14.dp))

                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState())
                        ) {
                            sections.forEach { sec ->
                                ToggleButton(
                                    checked = selectedSection == sec,
                                    onCheckedChange = { if (it) onSelectSection(sec) }
                                ) {
                                    Text(sec.label, style = MaterialTheme.typography.labelLarge)
                                }
                            }
                        }
                    }
                }
            }

            if (isLoading && displayedTweets.isEmpty()) {
                item(key = "profile_loading") {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 36.dp)
                    ) {
                        ContainedLoadingIndicator()
                    }
                }
            } else if (displayedTweets.isEmpty()) {
                item(key = "profile_empty") {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 32.dp, horizontal = 24.dp)
                    ) {
                        Text(
                            text = "No ${selectedSection.label.lowercase()} loaded for @${profile.handle} yet",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            } else {
                items(items = displayedTweets, key = { "${selectedSection.key}_${it.id}" }) { tweet ->
                    val isMine = (isOwnProfile && selectedSection != ProfileSection.LIKES && tweet.repostedBy == null) ||
                        (ownHandle.isNotBlank() && tweet.author.handle.equals(ownHandle, ignoreCase = true))
                    TweetCard(
                        tweet = tweet,
                        translation = translations[tweet.id],
                        targetLanguageCode = targetLanguageCode,
                        canDelete = isMine,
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
                        modifier = Modifier.padding(horizontal = 14.dp)
                    )
                }

                item(key = "profile_load_more") {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 10.dp)
                    ) {
                        if (isLoading) {
                            ContainedLoadingIndicator()
                        } else {
                            FilledTonalButton(
                                onClick = onLoadMore,
                                shape = RoundedCornerShape(20.dp)
                            ) {
                                Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Load more")
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ProfileMetaPill(icon: ImageVector, text: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(15.dp)
        )
        Spacer(Modifier.width(4.dp))
        Text(
            text = text,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun ProfileStatPill(
    value: String,
    label: String,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)),
        modifier = modifier
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.padding(vertical = 10.dp, horizontal = 8.dp)
        ) {
            Text(
                text = value,
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.ExtraBold),
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
