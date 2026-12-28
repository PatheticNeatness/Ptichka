package com.ptichka.client.ui.state

import android.app.Application
import android.webkit.WebView
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.ptichka.client.backend.BackendEvent
import com.ptichka.client.backend.XWebBackend
import com.ptichka.client.data.AppReleaseInfo
import com.ptichka.client.data.DemoFeedData
import com.ptichka.client.data.InstallLaunchResult
import com.ptichka.client.data.ThemePreferences
import com.ptichka.client.data.UpdateCheckState
import com.ptichka.client.data.UpdateChecker
import com.ptichka.client.data.UpdateInstaller
import com.ptichka.client.model.AppSettings
import com.ptichka.client.model.AppTab
import com.ptichka.client.model.BackendStatus
import com.ptichka.client.model.ColorSeed
import com.ptichka.client.model.ComposerRequest
import com.ptichka.client.model.FeedTab
import com.ptichka.client.model.MediaItem
import com.ptichka.client.model.MediaViewerPayload
import com.ptichka.client.model.QuotedTweet
import com.ptichka.client.model.ThemeMode
import com.ptichka.client.model.ThemeSettings
import com.ptichka.client.model.Tweet
import com.ptichka.client.model.TweetAuthor
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File

data class PtichkaUiState(
    val themeSettings: ThemeSettings = ThemeSettings(),
    val appSettings: AppSettings = AppSettings(),
    val backendStatus: BackendStatus = BackendStatus(),
    val isInSignInWebView: Boolean = false,
    val selectedAppTab: AppTab = AppTab.HOME,
    val selectedFeedTab: FeedTab = FeedTab.FOR_YOU,
    val homeTweets: List<Tweet> = emptyList(),
    val searchQuery: String = "",
    val searchTweets: List<Tweet> = emptyList(),
    val selectedDetailTweet: Tweet? = null,
    val detailReplies: List<Tweet> = emptyList(),
    val composerRequest: ComposerRequest? = null,
    val mediaViewer: MediaViewerPayload? = null,
    val showSettingsSheet: Boolean = false,
    val updateCheckState: UpdateCheckState = UpdateCheckState.Idle,
    val isRefreshing: Boolean = false
)

class PtichkaViewModel(application: Application) : AndroidViewModel(application) {

    private val themePrefs = ThemePreferences(application)
    val backend = XWebBackend(application)

    private val _uiState = MutableStateFlow(
        PtichkaUiState(
            themeSettings = themePrefs.load(),
            appSettings = themePrefs.loadAppSettings()
        )
    )
    val uiState: StateFlow<PtichkaUiState> = _uiState.asStateFlow()

    private val _snackbarMessages = MutableSharedFlow<String>(extraBufferCapacity = 16)
    val snackbarMessages: SharedFlow<String> = _snackbarMessages.asSharedFlow()

    private val selectedFeedTabFlow = MutableStateFlow(FeedTab.FOR_YOU)
    private val localLikesOverride = MutableStateFlow<Map<String, Pair<Boolean, Int>>>(emptyMap())
    private val localRetweetsOverride = MutableStateFlow<Map<String, Pair<Boolean, Int>>>(emptyMap())
    private val localDemoPosts = MutableStateFlow<List<Tweet>>(emptyList())

    init {
        val initialAppSettings = _uiState.value.appSettings
        backend.hidePromotedPosts = initialAppSettings.hidePromotedPosts
        backend.hideInlineRepliesInFeed = initialAppSettings.hideInlineRepliesInFeed

        val signedIn = backend.checkAuthCookies()
        if (signedIn) {
            backend.loadHome(forceReload = true)
        }

        // Separate For You & Following streams + optimistic overlay
        val rawHomeFeedFlow = combine(
            backend.status,
            selectedFeedTabFlow,
            backend.forYouTweets,
            backend.followingTweets,
            localDemoPosts
        ) { status, tab, forYou, following, extraPosts ->
            val baseList = if (status.isDemoMode) {
                val samples = DemoFeedData.sampleTweets()
                val tabSamples = if (tab == FeedTab.FOLLOWING) samples.reversed() else samples
                extraPosts + tabSamples
            } else {
                val activeList = if (tab == FeedTab.FOLLOWING) following else forYou
                extraPosts + activeList
            }
            Triple(status, tab, baseList)
        }

        viewModelScope.launch {
            combine(
                rawHomeFeedFlow,
                localLikesOverride,
                localRetweetsOverride
            ) { (status, tab, baseList), likeMap, rtMap ->
                Triple(status, tab, baseList.map { applyOptimistic(it, likeMap, rtMap) })
            }.collect { (status, tab, mergedHome) ->
                _uiState.update { state ->
                    state.copy(
                        backendStatus = status,
                        selectedFeedTab = tab,
                        homeTweets = mergedHome,
                        isRefreshing = if (!status.isLoading) false else state.isRefreshing
                    )
                }
            }
        }

        viewModelScope.launch {
            combine(
                backend.searchTweets,
                localLikesOverride,
                localRetweetsOverride
            ) { tweets, likeMap, rtMap ->
                tweets.map { applyOptimistic(it, likeMap, rtMap) }
            }.collect { mergedSearch ->
                _uiState.update { it.copy(searchTweets = mergedSearch) }
            }
        }

        viewModelScope.launch {
            combine(
                backend.detailTweets,
                localLikesOverride,
                localRetweetsOverride
            ) { tweets, likeMap, rtMap ->
                tweets.map { applyOptimistic(it, likeMap, rtMap) }
            }.collect { mergedDetail ->
                _uiState.update { state ->
                    val focal = state.selectedDetailTweet ?: return@update state
                    if (state.backendStatus.isDemoMode) {
                        val updatedFocal = applyOptimistic(focal, localLikesOverride.value, localRetweetsOverride.value)
                        val demoReplies = DemoFeedData.sampleRepliesFor(updatedFocal)
                            .map { applyOptimistic(it, localLikesOverride.value, localRetweetsOverride.value) }
                        state.copy(selectedDetailTweet = updatedFocal, detailReplies = demoReplies)
                    } else {
                        val updatedFocal = mergedDetail.find { it.id == focal.id }
                            ?: applyOptimistic(focal, localLikesOverride.value, localRetweetsOverride.value)
                        val replies = mergedDetail.filter { it.id != focal.id }
                        state.copy(selectedDetailTweet = updatedFocal, detailReplies = replies)
                    }
                }
            }
        }

        viewModelScope.launch {
            backend.events.collect { event ->
                when (event) {
                    is BackendEvent.ActionFeedback -> {
                        _snackbarMessages.tryEmit(event.message)
                    }

                    is BackendEvent.LikeReverted -> {
                        localLikesOverride.update { it - event.tweetId }
                    }

                    is BackendEvent.RetweetReverted -> {
                        localRetweetsOverride.update { it - event.tweetId }
                    }

                    BackendEvent.SignedInDetected -> {
                        _uiState.update {
                            it.copy(
                                isInSignInWebView = false,
                                selectedAppTab = AppTab.HOME
                            )
                        }
                        _snackbarMessages.tryEmit("Signed in to X! Syncing your timeline…")
                        backend.loadHome(forceReload = false)
                    }
                }
            }
        }
    }

    fun getWebView(): WebView = backend.getOrCreateWebView()

    // ---- Auth & Session ----

    fun startSignIn() {
        _uiState.update {
            it.copy(
                isInSignInWebView = true,
                backendStatus = it.backendStatus.copy(isDemoMode = false)
            )
        }
        backend.loadLogin()
    }

    fun cancelSignIn() {
        _uiState.update { it.copy(isInSignInWebView = false) }
    }

    fun enterDemoMode() {
        _uiState.update { state ->
            state.copy(
                isInSignInWebView = false,
                selectedAppTab = AppTab.HOME,
                backendStatus = state.backendStatus.copy(
                    isDemoMode = true,
                    activeUserHandle = "ptichka_preview",
                    lastSyncMessage = "Previewing expressive demo feed"
                ),
                homeTweets = localDemoPosts.value + DemoFeedData.sampleTweets()
            )
        }
        _snackbarMessages.tryEmit("Demo mode active — sign in anytime from top bar")
    }

    fun signOut() {
        localLikesOverride.value = emptyMap()
        localRetweetsOverride.value = emptyMap()
        localDemoPosts.value = emptyList()
        selectedFeedTabFlow.value = FeedTab.FOR_YOU
        backend.signOut()
        _uiState.update {
            it.copy(
                isInSignInWebView = false,
                selectedDetailTweet = null,
                composerRequest = null,
                mediaViewer = null,
                selectedAppTab = AppTab.HOME,
                selectedFeedTab = FeedTab.FOR_YOU
            )
        }
        _snackbarMessages.tryEmit("Signed out of X")
    }

    // ---- Navigation ----

    fun selectAppTab(tab: AppTab) {
        _uiState.update {
            it.copy(
                selectedAppTab = tab,
                selectedDetailTweet = null
            )
        }
    }

    fun selectFeedTab(tab: FeedTab) {
        if (selectedFeedTabFlow.value == tab) return
        selectedFeedTabFlow.value = tab
        _uiState.update { it.copy(selectedFeedTab = tab) }
        if (!_uiState.value.backendStatus.isDemoMode && _uiState.value.backendStatus.isSignedIn) {
            backend.switchFeedTab(tab)
        }
    }

    fun refreshFeed() {
        _uiState.update { it.copy(isRefreshing = true) }
        if (_uiState.value.backendStatus.isDemoMode) {
            viewModelScope.launch {
                delay(700L)
                _uiState.update { it.copy(isRefreshing = false) }
                _snackbarMessages.tryEmit("Demo feed up to date")
            }
        } else {
            backend.loadHome(forceReload = true)
            viewModelScope.launch {
                delay(4000L)
                _uiState.update { it.copy(isRefreshing = false) }
            }
        }
    }

    fun loadMoreHome() {
        if (_uiState.value.backendStatus.isDemoMode) {
            _snackbarMessages.tryEmit("Sign in to X to load infinite live timeline")
            return
        }
        backend.loadMoreHome()
    }

    // ---- Search ----

    fun updateSearchQuery(query: String) {
        _uiState.update { it.copy(searchQuery = query) }
    }

    fun submitSearch(query: String = _uiState.value.searchQuery) {
        val q = query.trim()
        if (q.isEmpty()) return
        _uiState.update { it.copy(searchQuery = q) }
        if (_uiState.value.backendStatus.isDemoMode) {
            val filtered = (localDemoPosts.value + DemoFeedData.sampleTweets()).filter {
                it.text.contains(q, ignoreCase = true) ||
                    it.author.name.contains(q, ignoreCase = true) ||
                    it.author.handle.contains(q, ignoreCase = true)
            }
            _uiState.update { it.copy(searchTweets = filtered) }
        } else {
            backend.search(q)
        }
    }

    // ---- Tweet Detail ----

    fun openTweetDetail(tweet: Tweet) {
        _uiState.update {
            it.copy(
                selectedDetailTweet = tweet,
                detailReplies = if (it.backendStatus.isDemoMode) DemoFeedData.sampleRepliesFor(tweet) else emptyList()
            )
        }
        if (!_uiState.value.backendStatus.isDemoMode && _uiState.value.backendStatus.isSignedIn) {
            backend.loadTweetDetail(tweet)
        }
    }

    fun closeTweetDetail() {
        _uiState.update { it.copy(selectedDetailTweet = null, detailReplies = emptyList()) }
    }

    // ---- Actions: Like, Repost, Quote, Reply, New Post ----

    fun toggleLike(tweet: Tweet) {
        val nextLiked = !tweet.isLiked
        val nextCount = (tweet.likeCount + if (nextLiked) 1 else -1).coerceAtLeast(0)
        localLikesOverride.update { it + (tweet.id to (nextLiked to nextCount)) }

        if (_uiState.value.backendStatus.isDemoMode) {
            _uiState.update { state ->
                if (state.selectedDetailTweet?.id == tweet.id) {
                    state.copy(selectedDetailTweet = tweet.copy(isLiked = nextLiked, likeCount = nextCount))
                } else {
                    state
                }
            }
        } else {
            backend.toggleLike(tweet.id, tweet.isLiked)
        }
    }

    fun toggleRetweet(tweet: Tweet) {
        val nextRt = !tweet.isRetweeted
        val nextCount = (tweet.retweetCount + if (nextRt) 1 else -1).coerceAtLeast(0)
        localRetweetsOverride.update { it + (tweet.id to (nextRt to nextCount)) }

        if (!_uiState.value.backendStatus.isDemoMode) {
            backend.toggleRetweet(tweet.id, tweet.isRetweeted)
        }
    }

    fun openComposer(request: ComposerRequest) {
        _uiState.update { it.copy(composerRequest = request) }
    }

    fun closeComposer() {
        _uiState.update { it.copy(composerRequest = null) }
    }

    fun submitComposer(text: String) {
        val clean = text.trim()
        val request = _uiState.value.composerRequest ?: return
        if (clean.isEmpty()) return

        closeComposer()

        val activeHandle = _uiState.value.backendStatus.activeUserHandle ?: "you"
        val nowId = "local_${System.currentTimeMillis()}"

        if (_uiState.value.backendStatus.isDemoMode) {
            val newTweet = when (request) {
                ComposerRequest.NewPost -> Tweet(
                    id = nowId,
                    author = TweetAuthor(name = "You", handle = activeHandle),
                    text = clean,
                    createdAt = "now",
                    relativeTime = "now",
                    isDemo = true
                )

                is ComposerRequest.Quote -> Tweet(
                    id = nowId,
                    author = TweetAuthor(name = "You", handle = activeHandle),
                    text = clean,
                    createdAt = "now",
                    relativeTime = "now",
                    quotedTweet = QuotedTweet(
                        id = request.tweet.id,
                        author = request.tweet.author,
                        text = request.tweet.text,
                        createdAt = request.tweet.relativeTime,
                        media = request.tweet.media,
                        url = request.tweet.statusUrl
                    ),
                    isDemo = true
                )

                is ComposerRequest.Reply -> Tweet(
                    id = nowId,
                    author = TweetAuthor(name = "You", handle = activeHandle),
                    text = clean,
                    createdAt = "now",
                    relativeTime = "now",
                    replyingTo = request.tweet.author.handle,
                    isDemo = true
                )
            }

            if (request is ComposerRequest.Reply && _uiState.value.selectedDetailTweet?.id == request.tweet.id) {
                _uiState.update { it.copy(detailReplies = listOf(newTweet) + it.detailReplies) }
                _snackbarMessages.tryEmit("Reply added (Demo Mode)")
            } else {
                localDemoPosts.update { listOf(newTweet) + it }
                val label = if (request is ComposerRequest.Quote) "Quote posted (Demo Mode)" else "Post published (Demo Mode)"
                _snackbarMessages.tryEmit(label)
            }
            return
        }

        when (request) {
            ComposerRequest.NewPost -> backend.publishTweet(text = clean)
            is ComposerRequest.Quote -> backend.publishTweet(
                text = clean,
                quoteUrl = request.tweet.statusUrl
            )
            is ComposerRequest.Reply -> backend.publishTweet(
                text = clean,
                replyToId = request.tweet.id
            )
        }
        _snackbarMessages.tryEmit("Sending to X…")
    }

    // ---- Media Viewer ----

    fun openMediaViewer(items: List<MediaItem>, initialIndex: Int, tweet: Tweet) {
        if (items.isEmpty()) return
        _uiState.update {
            it.copy(
                mediaViewer = MediaViewerPayload(
                    items = items,
                    initialIndex = initialIndex.coerceIn(0, items.lastIndex),
                    tweetAuthor = "${tweet.author.name} @${tweet.author.handle}",
                    tweetText = tweet.text
                )
            )
        }
    }

    fun closeMediaViewer() {
        _uiState.update { it.copy(mediaViewer = null) }
    }

    // ---- Settings, Theme & In-App Updates ----

    fun setShowSettingsSheet(show: Boolean) {
        _uiState.update { it.copy(showSettingsSheet = show) }
    }

    fun checkForUpdates() {
        val current = _uiState.value.updateCheckState
        if (current is UpdateCheckState.Checking || current is UpdateCheckState.Downloading) return
        _uiState.update { it.copy(updateCheckState = UpdateCheckState.Checking) }
        viewModelScope.launch {
            val result = UpdateChecker.checkForUpdates()
            _uiState.update { it.copy(updateCheckState = result) }
            when (result) {
                is UpdateCheckState.UpdateAvailable -> {
                    _snackbarMessages.tryEmit("Update ${result.release.tagName} is available!")
                }
                is UpdateCheckState.UpToDate -> {
                    _snackbarMessages.tryEmit("Ptichka v${result.currentVersion} is up to date")
                }
                is UpdateCheckState.Error -> {
                    _snackbarMessages.tryEmit("Update check failed: ${result.message}")
                }
                else -> Unit
            }
        }
    }

    fun downloadAndInstallUpdate(release: AppReleaseInfo) {
        if (_uiState.value.updateCheckState is UpdateCheckState.Downloading) return
        _uiState.update {
            it.copy(
                updateCheckState = UpdateCheckState.Downloading(
                    release = release,
                    downloadedBytes = 0L,
                    totalBytes = release.apkSizeBytes ?: -1L
                )
            )
        }

        viewModelScope.launch {
            val result = UpdateInstaller.downloadApk(
                context = getApplication(),
                release = release
            ) { downloaded, total ->
                _uiState.update {
                    it.copy(
                        updateCheckState = UpdateCheckState.Downloading(
                            release = release,
                            downloadedBytes = downloaded,
                            totalBytes = total
                        )
                    )
                }
            }

            result.fold(
                onSuccess = { apkFile ->
                    launchInstallerFor(release, apkFile)
                },
                onFailure = { err ->
                    val msg = err.localizedMessage ?: "Download failed"
                    _uiState.update { it.copy(updateCheckState = UpdateCheckState.Error(msg)) }
                    _snackbarMessages.tryEmit("Update download failed: $msg")
                }
            )
        }
    }

    fun installDownloadedUpdate() {
        val ready = _uiState.value.updateCheckState as? UpdateCheckState.ReadyToInstall ?: return
        launchInstallerFor(ready.release, File(ready.apkPath))
    }

    private fun launchInstallerFor(release: AppReleaseInfo, apkFile: File) {
        when (val launch = UpdateInstaller.launchApkInstall(getApplication(), apkFile)) {
            InstallLaunchResult.LaunchedInstaller -> {
                _uiState.update {
                    it.copy(
                        updateCheckState = UpdateCheckState.ReadyToInstall(
                            release = release,
                            apkPath = apkFile.absolutePath,
                            needsPermissionHint = false
                        )
                    )
                }
            }

            InstallLaunchResult.NeedsInstallPermission -> {
                _uiState.update {
                    it.copy(
                        updateCheckState = UpdateCheckState.ReadyToInstall(
                            release = release,
                            apkPath = apkFile.absolutePath,
                            needsPermissionHint = true
                        )
                    )
                }
                _snackbarMessages.tryEmit("Allow installing updates from Ptichka, then tap Install")
            }

            is InstallLaunchResult.Failed -> {
                _uiState.update {
                    it.copy(updateCheckState = UpdateCheckState.Error(launch.reason))
                }
                _snackbarMessages.tryEmit(launch.reason)
            }
        }
    }

    fun updateAppSettings(next: AppSettings) {
        val prev = _uiState.value.appSettings
        themePrefs.saveAppSettings(next)
        backend.hidePromotedPosts = next.hidePromotedPosts
        backend.hideInlineRepliesInFeed = next.hideInlineRepliesInFeed
        _uiState.update { it.copy(appSettings = next) }
        if ((prev.hidePromotedPosts != next.hidePromotedPosts ||
                prev.hideInlineRepliesInFeed != next.hideInlineRepliesInFeed) &&
            !_uiState.value.backendStatus.isDemoMode &&
            _uiState.value.backendStatus.isSignedIn
        ) {
            backend.loadHome(forceReload = true)
        }
    }

    fun clearWebCacheAndResync() {
        backend.clearWebCacheAndResync()
        _snackbarMessages.tryEmit("Cleared X web cache — resyncing feed…")
    }

    fun updateThemeMode(mode: ThemeMode) {
        val next = _uiState.value.themeSettings.copy(themeMode = mode)
        themePrefs.save(next)
        _uiState.update { it.copy(themeSettings = next) }
    }

    fun updateColorSeed(seed: ColorSeed) {
        val next = _uiState.value.themeSettings.copy(colorSeed = seed, useDynamicColor = false)
        themePrefs.save(next)
        _uiState.update { it.copy(themeSettings = next) }
    }

    fun updateDynamicColor(enabled: Boolean) {
        val next = _uiState.value.themeSettings.copy(useDynamicColor = enabled)
        themePrefs.save(next)
        _uiState.update { it.copy(themeSettings = next) }
    }

    private fun applyOptimistic(
        tweet: Tweet,
        likeMap: Map<String, Pair<Boolean, Int>>,
        rtMap: Map<String, Pair<Boolean, Int>>
    ): Tweet {
        var result = tweet
        likeMap[tweet.id]?.let { (liked, count) ->
            result = result.copy(isLiked = liked, likeCount = count)
        }
        rtMap[tweet.id]?.let { (rt, count) ->
            result = result.copy(isRetweeted = rt, retweetCount = count)
        }
        return result
    }
}
