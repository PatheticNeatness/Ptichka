package com.ptichka.client.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FormatQuote
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.ptichka.client.data.TweetTranslator
import com.ptichka.client.model.MediaItem
import com.ptichka.client.model.QuotedTweet
import com.ptichka.client.model.Tweet
import com.ptichka.client.model.TweetAuthor
import com.ptichka.client.model.TweetTranslation
import com.ptichka.client.ui.i18n.LocalAppStrings
import java.util.Locale

enum class ReplyPosition {
    SINGLE,
    FIRST,
    MIDDLE,
    LAST
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun TweetCard(
    tweet: Tweet,
    onCardClick: () -> Unit,
    onLikeClick: () -> Unit,
    onRepostClick: () -> Unit,
    onQuoteClick: () -> Unit,
    onReplyClick: () -> Unit,
    onMediaClick: (List<MediaItem>, Int) -> Unit,
    modifier: Modifier = Modifier,
    isFocal: Boolean = false,
    isReply: Boolean = false,
    replyPosition: ReplyPosition = ReplyPosition.SINGLE,
    focalAuthorHandle: String = "",
    connectTop: Boolean = false,
    connectBottom: Boolean = false,
    translation: TweetTranslation? = null,
    targetLanguageCode: String = "en",
    onAuthorClick: (TweetAuthor) -> Unit = {},
    onQuotedTweetClick: (QuotedTweet) -> Unit = {},
    onTranslateClick: () -> Unit = {},
    onToggleTranslationOriginal: () -> Unit = {},
    canDelete: Boolean = false,
    onDeleteClick: () -> Unit = {},
    onFeedback: (String) -> Unit = {}
) {
    val context = LocalContext.current
    val s = LocalAppStrings.current
    var showShareMenu by remember(tweet.id) { mutableStateOf(false) }
    var showDeleteConfirm by remember(tweet.id) { mutableStateOf(false) }
    var isTextExpanded by remember(tweet.id, isFocal) { mutableStateOf(isFocal) }
    var hasTextOverflow by remember(tweet.id, tweet.text) { mutableStateOf(false) }
    val isLongTextCandidate = !isFocal && (
        tweet.text.length > 320 || tweet.text.count { it == '\n' } >= 6
    )

    if (showDeleteConfirm) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            title = { Text(s.deletePostTitle) },
            text = { Text(s.deletePostConfirmBody) },
            confirmButton = {
                TextButton(
                    onClick = {
                        showDeleteConfirm = false
                        onDeleteClick()
                    },
                    colors = ButtonDefaults.textButtonColors(
                        contentColor = MaterialTheme.colorScheme.error
                    )
                ) {
                    Text(s.delete)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirm = false }) {
                    Text(s.cancel)
                }
            }
        )
    }
    val cardColor = when {
        isFocal -> MaterialTheme.colorScheme.surfaceContainerHigh
        isReply -> MaterialTheme.colorScheme.surfaceContainerLowest
        else -> MaterialTheme.colorScheme.surfaceContainerLow
    }

    val isForeign = TweetTranslator.isForeignLanguage(tweet.lang, targetLanguageCode)
    val showTranslateTrigger = tweet.text.isNotBlank() && (isForeign || isFocal || translation != null)
    val topRadius = when {
        isReply && (replyPosition == ReplyPosition.MIDDLE || replyPosition == ReplyPosition.LAST) -> 6.dp
        isReply -> 20.dp
        connectTop -> 14.dp
        else -> 26.dp
    }
    val bottomRadius = when {
        isReply && (replyPosition == ReplyPosition.FIRST || replyPosition == ReplyPosition.MIDDLE) -> 6.dp
        isReply -> 20.dp
        connectBottom -> 14.dp
        else -> 26.dp
    }
    val connectorColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)

    Column(
        modifier = modifier
            .fillMaxWidth()
            .then(if (isReply) Modifier.padding(start = 6.dp) else Modifier)
    ) {
        if (connectTop) {
            Box(
                modifier = Modifier
                    .padding(start = 36.dp)
                    .width(3.dp)
                    .height(10.dp)
                    .background(connectorColor, RoundedCornerShape(2.dp))
            )
        }

        Surface(
            onClick = onCardClick,
            shape = RoundedCornerShape(
                topStart = topRadius,
                topEnd = topRadius,
                bottomStart = bottomRadius,
                bottomEnd = bottomRadius
            ),
            color = cardColor,
            tonalElevation = if (isFocal) 2.dp else 0.dp,
            border = BorderStroke(
                width = if (isReply) 0.75.dp else 1.dp,
                color = when {
                    connectTop || connectBottom -> MaterialTheme.colorScheme.primary.copy(alpha = 0.30f)
                    isReply -> MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)
                    else -> MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
                }
            ),
            modifier = Modifier
                .fillMaxWidth()
                .animateContentSize(
                    animationSpec = spring(
                        dampingRatio = Spring.DampingRatioNoBouncy,
                        stiffness = Spring.StiffnessMediumLow
                    )
                )
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(
                        horizontal = if (isReply) 12.dp else 16.dp,
                        vertical = if (isReply) 9.dp else 14.dp
                    )
            ) {
            if (!tweet.repostedBy.isNullOrBlank()) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(bottom = 8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Repeat,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.secondary,
                        modifier = Modifier.size(15.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = s.repostedBy(tweet.repostedBy),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.secondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            // Clickable author header -> opens UserProfileScreen
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(if (isReply) 12.dp else 16.dp))
                    .clickable { onAuthorClick(tweet.author) }
                    .padding(vertical = if (isReply) 0.dp else 2.dp)
            ) {
                AvatarBadge(
                    url = tweet.author.avatarUrl,
                    name = tweet.author.name,
                    sizeDp = when {
                        isFocal -> 48
                        isReply -> 32
                        else -> 42
                    }
                )
                Spacer(Modifier.width(if (isReply) 9.dp else 12.dp))
                if (isReply) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(
                            text = tweet.author.name,
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        if (tweet.author.isVerified) {
                            Spacer(Modifier.width(3.dp))
                            Icon(
                                imageVector = Icons.Rounded.Verified,
                                contentDescription = "Verified",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(14.dp)
                            )
                        }
                        Spacer(Modifier.width(5.dp))
                        Text(
                            text = "@${tweet.author.handle}",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        if (tweet.relativeTime.isNotBlank()) {
                            Text(
                                text = " · ${tweet.relativeTime}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                } else {
                    Column(modifier = Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = tweet.author.name,
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false)
                            )
                            if (tweet.author.isVerified) {
                                Spacer(Modifier.width(4.dp))
                                Icon(
                                    imageVector = Icons.Rounded.Verified,
                                    contentDescription = "Verified",
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = "@${tweet.author.handle}",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false)
                            )
                            if (tweet.relativeTime.isNotBlank()) {
                                Text(
                                    text = " · ${tweet.relativeTime}",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }

            val showReplyingToLabel = !tweet.replyingTo.isNullOrBlank() &&
                !(isReply && focalAuthorHandle.isNotBlank() && tweet.replyingTo.equals(focalAuthorHandle, ignoreCase = true))
            if (showReplyingToLabel) {
                Spacer(Modifier.height(if (isReply) 3.dp else 6.dp))
                Text(
                    text = s.replyingTo(tweet.replyingTo),
                    style = if (isReply) MaterialTheme.typography.labelSmall else MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary
                )
            }

            if (tweet.text.isNotBlank()) {
                Spacer(Modifier.height(if (isReply) 6.dp else 10.dp))
                Text(
                    text = formatTweetText(
                        text = tweet.text,
                        highlightColor = MaterialTheme.colorScheme.primary
                    ),
                    style = when {
                        isFocal -> MaterialTheme.typography.bodyLarge.copy(
                            fontSize = MaterialTheme.typography.bodyLarge.fontSize * 1.06f
                        )
                        isReply -> MaterialTheme.typography.bodyMedium
                        else -> MaterialTheme.typography.bodyLarge
                    },
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = if (isTextExpanded) Int.MAX_VALUE else if (isReply) 6 else 8,
                    overflow = if (isTextExpanded) TextOverflow.Clip else TextOverflow.Ellipsis,
                    onTextLayout = { layoutResult ->
                        if (!isTextExpanded) {
                            hasTextOverflow = layoutResult.hasVisualOverflow || layoutResult.didOverflowHeight
                        }
                    }
                )

                if (!isFocal && (hasTextOverflow || (isLongTextCandidate && isTextExpanded))) {
                    Spacer(Modifier.height(6.dp))
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f),
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier
                            .clip(RoundedCornerShape(14.dp))
                            .clickable { isTextExpanded = !isTextExpanded }
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                        ) {
                            Text(
                                text = if (isTextExpanded) s.showLess else s.showMore,
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold)
                            )
                            Spacer(Modifier.width(4.dp))
                            Icon(
                                imageVector = if (isTextExpanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }
            }

            // Translation trigger / inline translation card
            if (showTranslateTrigger) {
                Spacer(Modifier.height(8.dp))
                when {
                    translation == null -> {
                        val langLabel = if (isForeign) {
                            s.translateFrom(s.languageDisplayName(tweet.lang))
                        } else {
                            s.translatePost
                        }
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.65f),
                            contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier
                                .clip(RoundedCornerShape(14.dp))
                                .clickable(onClick = onTranslateClick)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Translate,
                                    contentDescription = null,
                                    modifier = Modifier.size(15.dp)
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = langLabel,
                                    style = MaterialTheme.typography.labelMedium
                                )
                            }
                        }
                    }

                    translation.isLoading -> {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(vertical = 4.dp)
                        ) {
                            LoadingIndicator(modifier = Modifier.size(20.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = s.translating,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }

                    translation.error != null -> {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.errorContainer,
                            contentColor = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier
                                .clip(RoundedCornerShape(14.dp))
                                .clickable(onClick = onTranslateClick)
                        ) {
                            Text(
                                text = s.tapToRetry(translation.error),
                                style = MaterialTheme.typography.labelMedium,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                            )
                        }
                    }

                    else -> {
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.42f),
                            border = BorderStroke(
                                1.dp,
                                MaterialTheme.colorScheme.primary.copy(alpha = 0.25f)
                            ),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Translate,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(15.dp)
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    val fromLabel = if (translation.sourceLanguageCode.isNotBlank() &&
                                        translation.sourceLanguageName != "Unknown"
                                    ) {
                                        s.translatedFrom(s.languageDisplayName(translation.sourceLanguageCode))
                                    } else {
                                        s.translated
                                    }
                                    Text(
                                        text = "$fromLabel · ${translation.providerLabel}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Text(
                                        text = if (translation.showOriginal) s.showTranslation else s.hideTranslation,
                                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(8.dp))
                                            .clickable(onClick = onToggleTranslationOriginal)
                                            .padding(horizontal = 4.dp, vertical = 2.dp)
                                    )
                                }
                                if (!translation.showOriginal) {
                                    Spacer(Modifier.height(6.dp))
                                    Text(
                                        text = formatTweetText(
                                            text = translation.translatedText,
                                            highlightColor = MaterialTheme.colorScheme.primary
                                        ),
                                        style = MaterialTheme.typography.bodyLarge,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                            }
                        }
                    }
                }
            }

            if (tweet.media.isNotEmpty()) {
                Spacer(Modifier.height(12.dp))
                MediaGrid(
                    media = tweet.media,
                    onMediaClick = { index -> onMediaClick(tweet.media, index) }
                )
            }

            tweet.quotedTweet?.let { quoted ->
                Spacer(Modifier.height(12.dp))
                QuotedTweetCard(
                    quoted = quoted,
                    onCardClick = { onQuotedTweetClick(quoted) },
                    onAuthorClick = onAuthorClick,
                    onMediaClick = { index -> onMediaClick(quoted.media, index) }
                )
            }

            Spacer(Modifier.height(if (isReply) 7.dp else 12.dp))

            // Expressive Pill Action Bar (compact spacing so all counts stay visible on every screen)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(if (isReply) 4.dp else 5.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                ExpressiveActionPill(
                    icon = if (tweet.isLiked) Icons.Rounded.Favorite else Icons.Outlined.FavoriteBorder,
                    label = formatCompactCount(tweet.likeCount),
                    contentDescription = if (tweet.isLiked) s.unlike else s.like,
                    active = tweet.isLiked,
                    activeContainer = MaterialTheme.colorScheme.tertiaryContainer,
                    activeContent = MaterialTheme.colorScheme.onTertiaryContainer,
                    compact = isReply,
                    onClick = onLikeClick
                )

                ExpressiveActionPill(
                    icon = Icons.Outlined.ChatBubbleOutline,
                    label = formatCompactCount(tweet.replyCount),
                    contentDescription = s.reply,
                    active = false,
                    activeContainer = MaterialTheme.colorScheme.primaryContainer,
                    activeContent = MaterialTheme.colorScheme.onPrimaryContainer,
                    compact = isReply,
                    onClick = onReplyClick
                )

                ExpressiveActionPill(
                    icon = Icons.Rounded.Repeat,
                    label = formatCompactCount(tweet.retweetCount),
                    contentDescription = s.repost,
                    active = tweet.isRetweeted,
                    activeContainer = MaterialTheme.colorScheme.secondaryContainer,
                    activeContent = MaterialTheme.colorScheme.onSecondaryContainer,
                    compact = isReply,
                    onClick = onRepostClick
                )

                ExpressiveActionPill(
                    icon = Icons.Rounded.FormatQuote,
                    label = if (tweet.quoteCount > 0) formatCompactCount(tweet.quoteCount) else "",
                    contentDescription = s.quote,
                    active = false,
                    activeContainer = MaterialTheme.colorScheme.primaryContainer,
                    activeContent = MaterialTheme.colorScheme.onPrimaryContainer,
                    compact = isReply,
                    onClick = onQuoteClick
                )

                Spacer(Modifier.weight(1f))

                tweet.viewCount?.let { views ->
                    if (views > 0) {
                        Text(
                            text = formatCompactCount(views.toInt()),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }

                // Share & Copy Link pill with instant expressive menu
                Box {
                    ExpressiveActionPill(
                        icon = Icons.Rounded.Share,
                        label = "",
                        contentDescription = s.shareOrCopy,
                        active = showShareMenu,
                        activeContainer = MaterialTheme.colorScheme.primaryContainer,
                        activeContent = MaterialTheme.colorScheme.onPrimaryContainer,
                        compact = isReply,
                        onClick = { showShareMenu = true }
                    )

                    DropdownMenu(
                        expanded = showShareMenu,
                        onDismissRequest = { showShareMenu = false },
                        shape = RoundedCornerShape(20.dp)
                    ) {
                        DropdownMenuItem(
                            text = { Text(s.copyLink) },
                            leadingIcon = {
                                Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(18.dp))
                            },
                            onClick = {
                                showShareMenu = false
                                ShareHelper.copyToClipboard(context, tweet.statusUrl, s.copyLink)
                                onFeedback(s.linkCopied)
                            }
                        )
                        DropdownMenuItem(
                            text = { Text(s.copyEmbedLink) },
                            leadingIcon = {
                                Icon(Icons.Rounded.Link, contentDescription = null, modifier = Modifier.size(18.dp))
                            },
                            onClick = {
                                showShareMenu = false
                                ShareHelper.copyToClipboard(context, ShareHelper.fxTwitterUrl(tweet), s.copyEmbedLink)
                                onFeedback(s.embedLinkCopied)
                            }
                        )
                        DropdownMenuItem(
                            text = { Text(s.shareVia) },
                            leadingIcon = {
                                Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                            },
                            onClick = {
                                showShareMenu = false
                                ShareHelper.shareText(context, tweet.statusUrl, s.sharePostChooser)
                            }
                        )
                        if (canDelete) {
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        text = s.deletePost,
                                        color = MaterialTheme.colorScheme.error
                                    )
                                },
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.Rounded.DeleteOutline,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.error,
                                        modifier = Modifier.size(18.dp)
                                    )
                                },
                                onClick = {
                                    showShareMenu = false
                                    showDeleteConfirm = true
                                }
                            )
                        }
                    }
                }
            }
            }
        }

        if (connectBottom) {
            Box(
                modifier = Modifier
                    .padding(start = 36.dp)
                    .width(3.dp)
                    .height(10.dp)
                    .background(connectorColor, RoundedCornerShape(2.dp))
            )
        }
    }
}

@Composable
fun AvatarBadge(
    url: String,
    name: String,
    sizeDp: Int = 42
) {
    val shape = RoundedCornerShape(if (sizeDp <= 34) 11.dp else 15.dp)
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(sizeDp.dp)
            .clip(shape)
            .background(MaterialTheme.colorScheme.primaryContainer)
    ) {
        if (url.isNotBlank()) {
            AsyncImage(
                model = url,
                contentDescription = "$name avatar",
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Text(
                text = name.firstOrNull()?.uppercase() ?: "P",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onPrimaryContainer
            )
        }
    }
}

@Composable
fun QuotedTweetCard(
    quoted: QuotedTweet,
    onCardClick: () -> Unit = {},
    onAuthorClick: (TweetAuthor) -> Unit = {},
    onMediaClick: (Int) -> Unit = {},
    modifier: Modifier = Modifier
) {
    Surface(
        onClick = onCardClick,
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.72f),
        border = BorderStroke(
            1.dp,
            MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f)
        ),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .clickable { onAuthorClick(quoted.author) }
            ) {
                AvatarBadge(
                    url = quoted.author.avatarUrl,
                    name = quoted.author.name,
                    sizeDp = 24
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = quoted.author.name,
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                if (quoted.author.isVerified) {
                    Spacer(Modifier.width(3.dp))
                    Icon(
                        imageVector = Icons.Rounded.Verified,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(14.dp)
                    )
                }
                Spacer(Modifier.width(6.dp))
                Text(
                    text = "@${quoted.author.handle}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (quoted.createdAt.isNotBlank()) {
                    Text(
                        text = " · ${quoted.createdAt}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            if (quoted.text.isNotBlank()) {
                Spacer(Modifier.height(6.dp))
                Text(
                    text = quoted.text,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 5,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (quoted.media.isNotEmpty()) {
                Spacer(Modifier.height(8.dp))
                MediaGrid(
                    media = quoted.media,
                    onMediaClick = onMediaClick
                )
            }
        }
    }
}

@Composable
private fun ExpressiveActionPill(
    icon: ImageVector,
    label: String,
    contentDescription: String,
    active: Boolean,
    activeContainer: Color,
    activeContent: Color,
    compact: Boolean = false,
    onClick: () -> Unit
) {
    val inactiveContainer = if (compact) {
        MaterialTheme.colorScheme.surfaceContainerLow
    } else {
        MaterialTheme.colorScheme.surfaceContainerHigh
    }
    val containerColor by animateColorAsState(
        targetValue = if (active) activeContainer else inactiveContainer,
        label = "pillContainer"
    )
    val contentColor by animateColorAsState(
        targetValue = if (active) activeContent else MaterialTheme.colorScheme.onSurfaceVariant,
        label = "pillContent"
    )
    val cornerRadius by animateDpAsState(
        targetValue = if (active) 10.dp else if (compact) 14.dp else 20.dp,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium
        ),
        label = "pillCorner"
    )
    val iconScale by animateFloatAsState(
        targetValue = if (active) 1.16f else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioLowBouncy,
            stiffness = Spring.StiffnessMedium
        ),
        label = "iconScale"
    )

    Surface(
        shape = RoundedCornerShape(cornerRadius),
        color = containerColor,
        contentColor = contentColor,
        modifier = Modifier
            .clip(RoundedCornerShape(cornerRadius))
            .clickable(onClick = onClick)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(
                horizontal = if (compact) 6.dp else 8.dp,
                vertical = if (compact) 4.dp else 6.dp
            )
        ) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                modifier = Modifier
                    .size(if (compact) 15.dp else 17.dp)
                    .scale(iconScale)
            )
            if (label.isNotBlank()) {
                Spacer(Modifier.width(3.dp))
                Text(
                    text = label,
                    style = (if (compact) MaterialTheme.typography.labelSmall else MaterialTheme.typography.labelMedium).copy(
                        fontWeight = if (active) FontWeight.Bold else FontWeight.SemiBold
                    ),
                    maxLines = 1,
                    softWrap = false
                )
            }
        }
    }
}

fun formatTweetText(text: String, highlightColor: Color): AnnotatedString {
    val regex = Regex("""([@#][A-Za-z0-9_]+|https?://\S+)""")
    return buildAnnotatedString {
        append(text)
        regex.findAll(text).forEach { match ->
            addStyle(
                style = SpanStyle(
                    color = highlightColor,
                    fontWeight = FontWeight.SemiBold
                ),
                start = match.range.first,
                end = match.range.last + 1
            )
        }
    }
}

fun formatCompactCount(count: Int): String = when {
    count <= 0 -> ""
    count < 1_000 -> count.toString()
    count < 10_000 -> String.format(Locale.US, "%.1fK", count / 1_000f).removeSuffix(".0K").let {
        if (it.endsWith("K")) it else "${it}K"
    }
    count < 1_000_000 -> "${count / 1_000}K"
    else -> String.format(Locale.US, "%.1fM", count / 1_000_000f)
}
