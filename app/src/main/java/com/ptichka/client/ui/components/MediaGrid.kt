package com.ptichka.client.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BrokenImage
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import coil.compose.SubcomposeAsyncImage
import coil.request.ImageRequest
import com.ptichka.client.model.MediaItem
import com.ptichka.client.model.MediaType

@Composable
fun MediaGrid(
    media: List<MediaItem>,
    onMediaClick: (index: Int) -> Unit,
    modifier: Modifier = Modifier
) {
    if (media.isEmpty()) return

    val outerShape = RoundedCornerShape(22.dp)
    val gap = 4.dp

    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(outerShape)
            .background(MaterialTheme.colorScheme.surfaceContainerHighest)
    ) {
        when (media.size) {
            1 -> {
                val item = media[0]
                MediaTile(
                    item = item,
                    onClick = { onMediaClick(0) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(item.aspectRatio)
                )
            }

            2 -> {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(210.dp),
                    horizontalArrangement = Arrangement.spacedBy(gap)
                ) {
                    MediaTile(
                        item = media[0],
                        onClick = { onMediaClick(0) },
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                    )
                    MediaTile(
                        item = media[1],
                        onClick = { onMediaClick(1) },
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                    )
                }
            }

            3 -> {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(230.dp),
                    horizontalArrangement = Arrangement.spacedBy(gap)
                ) {
                    MediaTile(
                        item = media[0],
                        onClick = { onMediaClick(0) },
                        modifier = Modifier
                            .weight(1.15f)
                            .fillMaxHeight()
                    )
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight(),
                        verticalArrangement = Arrangement.spacedBy(gap)
                    ) {
                        MediaTile(
                            item = media[1],
                            onClick = { onMediaClick(1) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f)
                        )
                        MediaTile(
                            item = media[2],
                            onClick = { onMediaClick(2) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f)
                        )
                    }
                }
            }

            else -> {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(250.dp),
                    verticalArrangement = Arrangement.spacedBy(gap)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        horizontalArrangement = Arrangement.spacedBy(gap)
                    ) {
                        MediaTile(
                            item = media[0],
                            onClick = { onMediaClick(0) },
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                        )
                        MediaTile(
                            item = media[1],
                            onClick = { onMediaClick(1) },
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                        )
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        horizontalArrangement = Arrangement.spacedBy(gap)
                    ) {
                        MediaTile(
                            item = media[2],
                            onClick = { onMediaClick(2) },
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                        )
                        MediaTile(
                            item = media[3],
                            onClick = { onMediaClick(3) },
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun MediaTile(
    item: MediaItem,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val candidateUrls = remember(item.id, item.thumbnailUrl, item.mediaUrl) {
        buildList {
            if (item.thumbnailUrl.isNotBlank()) add(item.thumbnailUrl)
            val strippedThumb = item.thumbnailUrl.substringBefore("?")
            if (strippedThumb.isNotBlank() && strippedThumb != item.thumbnailUrl) add(strippedThumb)
            if (item.type == MediaType.PHOTO && item.mediaUrl.isNotBlank() && item.mediaUrl !in this) {
                add(item.mediaUrl)
            }
            val strippedMedia = item.mediaUrl.substringBefore("?")
            if (item.type == MediaType.PHOTO && strippedMedia.isNotBlank() && strippedMedia !in this) {
                add(strippedMedia)
            }
        }
    }
    var urlIndex by remember(item.id) { mutableIntStateOf(0) }
    var retryNonce by remember(item.id) { mutableIntStateOf(0) }
    val activeUrl = candidateUrls.getOrElse(urlIndex) { item.thumbnailUrl }

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .clickable(onClick = onClick)
    ) {
        SubcomposeAsyncImage(
            model = ImageRequest.Builder(context)
                .data(activeUrl)
                .setParameter("retry", retryNonce, memoryCacheKey = null)
                .crossfade(true)
                .build(),
            contentDescription = item.altText ?: "Post media",
            contentScale = ContentScale.Crop,
            onError = {
                if (urlIndex + 1 < candidateUrls.size) {
                    urlIndex++
                }
            },
            loading = {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .fillMaxSize()
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                ) {
                    LoadingIndicator(modifier = Modifier.size(28.dp))
                }
            },
            error = {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .fillMaxSize()
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                        .clickable {
                            urlIndex = 0
                            retryNonce++
                        }
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.BrokenImage,
                            contentDescription = "Failed to load image",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(26.dp)
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = "Tap to retry",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }
            },
            modifier = Modifier.fillMaxSize()
        )

        if (item.type == MediaType.VIDEO || item.type == MediaType.GIF) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                Color.Black.copy(alpha = 0.05f),
                                Color.Black.copy(alpha = 0.42f)
                            )
                        )
                    )
            )

            // Expressive circular play emblem
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.94f),
                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                shadowElevation = 6.dp,
                modifier = Modifier
                    .align(Alignment.Center)
                    .size(56.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Rounded.PlayArrow,
                        contentDescription = "Play media",
                        modifier = Modifier.size(34.dp)
                    )
                }
            }

            // Duration or GIF pill badge
            val badgeText = when {
                item.type == MediaType.GIF -> "GIF"
                item.durationMs != null -> formatDuration(item.durationMs)
                else -> "VIDEO"
            }

            Surface(
                shape = RoundedCornerShape(10.dp),
                color = Color.Black.copy(alpha = 0.72f),
                contentColor = Color.White,
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(10.dp)
            ) {
                Text(
                    text = badgeText,
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                )
            }
        }
    }
}

fun formatDuration(ms: Long): String {
    val totalSec = (ms / 1000L).coerceAtLeast(0L)
    val min = totalSec / 60L
    val sec = totalSec % 60L
    return "$min:${sec.toString().padStart(2, '0')}"
}
