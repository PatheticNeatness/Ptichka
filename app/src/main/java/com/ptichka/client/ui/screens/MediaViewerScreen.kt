package com.ptichka.client.ui.screens

import android.net.Uri
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.annotation.OptIn
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.PlayerView
import coil.compose.SubcomposeAsyncImage
import coil.request.ImageRequest
import com.ptichka.client.model.MediaItem
import com.ptichka.client.model.MediaType
import com.ptichka.client.model.MediaViewerPayload
import com.ptichka.client.ui.i18n.LocalAppStrings
import androidx.media3.common.MediaItem as ExoMediaItem

@Composable
fun MediaViewerScreen(
    payload: MediaViewerPayload,
    cookieProvider: (String) -> String,
    defaultMuted: Boolean = false,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val s = LocalAppStrings.current
    val pagerState = rememberPagerState(
        initialPage = payload.initialIndex.coerceIn(0, (payload.items.size - 1).coerceAtLeast(0)),
        pageCount = { payload.items.size }
    )

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black)
    ) {
        HorizontalPager(
            state = pagerState,
            modifier = Modifier.fillMaxSize()
        ) { page ->
            val item = payload.items[page]
            when (item.type) {
                MediaType.PHOTO -> ZoomablePhotoPage(item = item)
                MediaType.VIDEO, MediaType.GIF -> VideoPlayerPage(
                    item = item,
                    isActivePage = pagerState.currentPage == page,
                    defaultMuted = defaultMuted,
                    cookieProvider = cookieProvider
                )
            }
        }

        // Top scrim + Close & page counter
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.TopCenter)
                .background(
                    Brush.verticalGradient(
                        listOf(Color.Black.copy(alpha = 0.72f), Color.Transparent)
                    )
                )
                .statusBarsPadding()
                .padding(horizontal = 14.dp, vertical = 12.dp)
        ) {
            IconButton(
                onClick = onDismiss,
                colors = IconButtonDefaults.filledIconButtonColors(
                    containerColor = Color.Black.copy(alpha = 0.55f),
                    contentColor = Color.White
                )
            ) {
                Icon(Icons.Rounded.Close, contentDescription = s.closeMediaViewer)
            }

            if (payload.items.size > 1) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = Color.Black.copy(alpha = 0.6f),
                    contentColor = Color.White
                ) {
                    Text(
                        text = "${pagerState.currentPage + 1} / ${payload.items.size}",
                        style = MaterialTheme.typography.labelLarge,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                    )
                }
            }
        }

        // Bottom caption & dots overlay
        if (payload.tweetAuthor.isNotBlank() || payload.tweetText.isNotBlank()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.BottomCenter)
                    .background(
                        Brush.verticalGradient(
                            listOf(Color.Transparent, Color.Black.copy(alpha = 0.78f))
                        )
                    )
                    .navigationBarsPadding()
                    .padding(horizontal = 18.dp, vertical = 16.dp)
            ) {
                if (payload.items.size > 1) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 10.dp)
                    ) {
                        repeat(payload.items.size) { i ->
                            val active = pagerState.currentPage == i
                            Box(
                                modifier = Modifier
                                    .size(if (active) 9.dp else 6.dp)
                                    .background(
                                        color = if (active) Color.White else Color.White.copy(alpha = 0.45f),
                                        shape = CircleShape
                                    )
                            )
                        }
                    }
                }

                if (payload.tweetAuthor.isNotBlank()) {
                    Text(
                        text = payload.tweetAuthor,
                        style = MaterialTheme.typography.labelLarge,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (payload.tweetText.isNotBlank()) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = payload.tweetText,
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color.White.copy(alpha = 0.88f),
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@kotlin.OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ZoomablePhotoPage(item: MediaItem) {
    val context = LocalContext.current
    val s = LocalAppStrings.current
    var scale by remember(item.id) { mutableFloatStateOf(1f) }
    var offset by remember(item.id) { mutableStateOf(Offset.Zero) }
    val candidates = remember(item.id, item.mediaUrl, item.thumbnailUrl) {
        buildList {
            if (item.mediaUrl.isNotBlank()) add(item.mediaUrl)
            val stripped = item.mediaUrl.substringBefore("?")
            if (stripped.isNotBlank() && stripped !in this) add(stripped)
            if (item.thumbnailUrl.isNotBlank() && item.thumbnailUrl !in this) add(item.thumbnailUrl)
        }
    }
    var urlIndex by remember(item.id) { mutableIntStateOf(0) }
    val activeUrl = candidates.getOrElse(urlIndex) { item.mediaUrl }

    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(item.id) {
                detectTapGestures(
                    onDoubleTap = {
                        if (scale > 1.1f) {
                            scale = 1f
                            offset = Offset.Zero
                        } else {
                            scale = 2.4f
                        }
                    }
                )
            }
            .pointerInput(item.id) {
                detectTransformGestures { _, pan, zoom, _ ->
                    val nextScale = (scale * zoom).coerceIn(1f, 4.5f)
                    scale = nextScale
                    offset = if (nextScale > 1f) {
                        Offset(
                            x = (offset.x + pan.x).coerceIn(-600f, 600f),
                            y = (offset.y + pan.y).coerceIn(-600f, 600f)
                        )
                    } else {
                        Offset.Zero
                    }
                }
            }
    ) {
        SubcomposeAsyncImage(
            model = ImageRequest.Builder(context)
                .data(activeUrl)
                .crossfade(true)
                .build(),
            contentDescription = item.altText ?: s.fullScreenPhoto,
            contentScale = ContentScale.Fit,
            onError = {
                if (urlIndex + 1 < candidates.size) urlIndex++
            },
            loading = {
                LoadingIndicator(color = Color.White)
            },
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer(
                    scaleX = scale,
                    scaleY = scale,
                    translationX = offset.x,
                    translationY = offset.y
                )
        )
    }
}

@OptIn(UnstableApi::class)
@kotlin.OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun VideoPlayerPage(
    item: MediaItem,
    isActivePage: Boolean,
    defaultMuted: Boolean,
    cookieProvider: (String) -> String
) {
    val context = LocalContext.current
    val s = LocalAppStrings.current
    var isBuffering by remember(item.id) { mutableStateOf(true) }
    var isMuted by remember(item.id) { mutableStateOf(item.type == MediaType.GIF || defaultMuted) }

    val exoPlayer = remember(item.id, item.mediaUrl) {
        val headers = buildMap {
            val cookie = cookieProvider(item.mediaUrl)
            if (cookie.isNotBlank()) put("Cookie", cookie)
            put("Referer", "https://x.com/")
        }
        val httpFactory = DefaultHttpDataSource.Factory()
            .setUserAgent("Mozilla/5.0 (Linux; Android 15; Pixel 9 Pro) AppleWebKit/537.36 Chrome/136.0.0.0 Mobile Safari/537.36")
            .setDefaultRequestProperties(headers)
            .setAllowCrossProtocolRedirects(true)

        ExoPlayer.Builder(context)
            .setMediaSourceFactory(DefaultMediaSourceFactory(httpFactory))
            .build()
            .apply {
                val targetUri = Uri.parse(item.mediaUrl)
                setMediaItem(ExoMediaItem.fromUri(targetUri))
                repeatMode = if (item.type == MediaType.GIF) Player.REPEAT_MODE_ONE else Player.REPEAT_MODE_OFF
                volume = if (item.type == MediaType.GIF) 0f else 1f
                prepare()
                playWhenReady = true
            }
    }

    LaunchedEffect(isActivePage) {
        if (isActivePage) {
            exoPlayer.playWhenReady = true
        } else {
            exoPlayer.pause()
        }
    }

    LaunchedEffect(isMuted) {
        exoPlayer.volume = if (isMuted) 0f else 1f
    }

    DisposableEffect(exoPlayer) {
        val listener = object : Player.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) {
                isBuffering = playbackState == Player.STATE_BUFFERING
            }
        }
        exoPlayer.addListener(listener)
        onDispose {
            exoPlayer.removeListener(listener)
            exoPlayer.release()
        }
    }

    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier.fillMaxSize()
    ) {
        AndroidView(
            factory = { ctx ->
                PlayerView(ctx).apply {
                    player = exoPlayer
                    useController = item.type != MediaType.GIF
                    layoutParams = FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                    )
                }
            },
            update = { view ->
                if (view.player !== exoPlayer) {
                    view.player = exoPlayer
                }
            },
            modifier = Modifier.fillMaxSize()
        )

        if (isBuffering) {
            LoadingIndicator(color = Color.White)
        }

        // Mute / Unmute floating pill
        IconButton(
            onClick = { isMuted = !isMuted },
            colors = IconButtonDefaults.filledIconButtonColors(
                containerColor = Color.Black.copy(alpha = 0.6f),
                contentColor = Color.White
            ),
            modifier = Modifier
                .align(Alignment.TopEnd)
                .statusBarsPadding()
                .padding(top = 12.dp, end = 16.dp)
        ) {
            Icon(
                imageVector = if (isMuted) Icons.AutoMirrored.Rounded.VolumeOff else Icons.AutoMirrored.Rounded.VolumeUp,
                contentDescription = if (isMuted) "Unmute" else "Mute"
            )
        }
    }
}
