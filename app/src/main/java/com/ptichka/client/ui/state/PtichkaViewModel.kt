package com.ptichka.client.ui.state

import android.app.Application
import android.webkit.WebView
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.ptichka.client.backend.BackendEvent
import com.ptichka.client.backend.XWebBackend
import com.ptichka.client.data.AppReleaseInfo
import com.ptichka.client.data.DemoFeedData
import com.ptichka.client.data.FxTwitterFallback
import com.ptichka.client.data.InstallLaunchResult
import com.ptichka.client.data.SessionInstallEvent
import com.ptichka.client.data.ThemePreferences
import com.ptichka.client.data.TweetTranslator
import com.ptichka.client.data.UpdateCheckState
import com.ptichka.client.data.UpdateChecker
import com.ptichka.client.data.UpdateInstallReceiver
import com.ptichka.client.data.UpdateInstaller
import com.ptichka.client.model.AppSettings
import com.ptichka.client.model.AppTab
import com.ptichka.client.model.BackendStatus
import com.ptichka.client.model.ColorSeed
import com.ptichka.client.model.ComposerRequest
import com.ptichka.client.model.CurrentUserProfile
import com.ptichka.client.model.FeedTab
import com.ptichka.client.model.MediaItem
import com.ptichka.client.model.MediaViewerPayload
import com.ptichka.client.model.ProfileSection
import com.ptichka.client.model.QuotedTweet
import com.ptichka.client.model.ThemeMode
import com.ptichka.client.model.ThemeSettings
import com.ptichka.client.model.TranslationSettings
import com.ptichka.client.model.Tweet
import com.ptichka.client.model.TweetAuthor
import com.ptichka.client.model.TweetTranslation
import com.ptichka.client.model.UserProfile
import com.ptichka.client.ui.i18n.PtichkaStrings
import com.ptichka.client.ui.i18n.resolveAppStrings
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
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.io.File
import java.util.concurrent.ConcurrentHashMap

data class PtichkaUiState(
    val themeSettings: ThemeSettings = ThemeSettings(),
    val appSettings: AppSettings = AppSettings(),
    val translationSettings: TranslationSettings = TranslationSettings(),
    val backendStatus: BackendStatus = BackendStatus(),
    val currentUserProfile: CurrentUserProfile? = null,
    val isInSignInWebView: Boolean = false,
    val isInternalWebViewOpen: Boolean = false,
    val selectedAppTab: AppTab = AppTab.HOME,
    val selectedFeedTab: FeedTab = FeedTab.FOR_YOU,
    val homeTweets: List<Tweet> = emptyList(),
    val searchQuery: String = "",
    val searchTweets: List<Tweet> = emptyList(),
    val selectedDetailTweet: Tweet? = null,
    val detailAncestors: List<Tweet> = emptyList(),
    val detailThreadContinuations: List<Tweet> = emptyList(),
    val detailReplies: List<Tweet> = emptyList(),
    val viewedProfile: UserProfile? = null,
    val selectedProfileSection: ProfileSection = ProfileSection.POSTS,
    val profileTweets: List<Tweet> = emptyList(),
    val manualHandle: String = "",
    val translations: Map<String, TweetTranslation> = emptyMap(),
    val composerRequest: ComposerRequest? = null,
    val mediaViewer: MediaViewerPayload? = null,
    val showSettingsSheet: Boolean = false,
    val updateCheckState: UpdateCheckState = UpdateCheckState.Idle,
    val recentReleases: List<AppReleaseInfo> = emptyList(),
    val isLoadingRecentReleases: Boolean = false,
    val isRefreshing: Boolean = false,
    val isRefreshingDetail: Boolean = false
)

class PtichkaViewModel(application: Application) : AndroidViewModel(application) {

    private val themePrefs = ThemePreferences(application)
    val backend = XWebBackend(application)

    private val _uiState = MutableStateFlow(
        PtichkaUiState(
            themeSettings = themePrefs.load(),
            appSettings = themePrefs.loadAppSettings(),
            translationSettings = themePrefs.loadTranslationSettings(),
            manualHandle = themePrefs.loadManualHandle()
        )
    )
    val uiState: StateFlow<PtichkaUiState> = _uiState.asStateFlow()

    private val _snackbarMessages = MutableSharedFlow<String>(extraBufferCapacity = 16)
    val snackbarMessages: SharedFlow<String> = _snackbarMessages.asSharedFlow()

    private fun strings(): PtichkaStrings = resolveAppStrings(_uiState.value.appSettings.appLanguage)

    private val selectedFeedTabFlow = MutableStateFlow(FeedTab.FOR_YOU)
    private val selectedProfileSectionFlow = MutableStateFlow(ProfileSection.POSTS)
    private val localLikesOverride = MutableStateFlow<Map<String, Pair<Boolean, Int>>>(emptyMap())
    private val localRetweetsOverride = MutableStateFlow<Map<String, Pair<Boolean, Int>>>(emptyMap())
    private val localDemoPosts = MutableStateFlow<List<Tweet>>(emptyList())
    private val hydratedMetricTweetIds = ConcurrentHashMap.newKeySet<String>()
    private val hydrationSemaphore = Semaphore(4)
    private var lastDownloadedApkPath: String? = null
    private var lastDownloadedRelease: AppReleaseInfo? = null

    init {
        val initialAppSettings = _uiState.value.appSettings
        backend.hidePromotedPosts = initialAppSettings.hidePromotedPosts
        backend.hideInlineRepliesInFeed = initialAppSettings.hideInlineRepliesInFeed

        val signedIn = backend.checkAuthCookies()
        if (signedIn) {
            backend.loadHome(forceReload = true)
            backend.fetchCurrentUserProfile()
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
                val shouldAutoLoadMyPage = _uiState.value.selectedAppTab == AppTab.MY_PAGE &&
                    _uiState.value.viewedProfile == null &&
                    !status.activeUserHandle.isNullOrBlank()
                _uiState.update { state ->
                    state.copy(
                        backendStatus = status,
                        selectedFeedTab = tab,
                        homeTweets = mergedHome,
                        isRefreshing = if (!status.isLoading) false else state.isRefreshing
                    )
                }
                if (shouldAutoLoadMyPage) {
                    loadOwnPage(_uiState.value.selectedProfileSection)
                }
                maybeAutoTranslate(mergedHome)
                maybeHydrateMissingMetrics(mergedHome)
            }
        }

        viewModelScope.launch {
            backend.currentUserProfile.collect { profile ->
                val shouldAutoLoadMyPage = _uiState.value.selectedAppTab == AppTab.MY_PAGE &&
                    _uiState.value.viewedProfile == null &&
                    !profile?.handle.isNullOrBlank()
                _uiState.update { it.copy(currentUserProfile = profile) }
                if (shouldAutoLoadMyPage) {
                    loadOwnPage(_uiState.value.selectedProfileSection)
                }
            }
        }

        viewModelScope.launch {
            val rawProfileTweetsFlow = combine(
                backend.viewedProfile,
                selectedProfileSectionFlow,
                backend.profileTweets,
                backend.profileReplies,
                backend.profileLikes
            ) { profile, section, posts, replies, likes ->
                val list = when (section) {
                    ProfileSection.REPLIES -> replies
                    ProfileSection.LIKES -> likes
                    ProfileSection.POSTS, ProfileSection.MEDIA -> posts
                }
                Triple(profile, section, list)
            }

            combine(
                rawProfileTweetsFlow,
                localLikesOverride,
                localRetweetsOverride
            ) { (profile, section, tweets), likeMap, rtMap ->
                Triple(profile, section, tweets.map { applyOptimistic(it, likeMap, rtMap) })
            }.collect { (profile, section, mergedProfileTweets) ->
                _uiState.update { state ->
                    if (state.backendStatus.isDemoMode) state
                    else state.copy(
                        viewedProfile = profile,
                        selectedProfileSection = section,
                        profileTweets = mergedProfileTweets
                    )
                }
                maybeAutoTranslate(mergedProfileTweets)
                maybeHydrateMissingMetrics(mergedProfileTweets)
            }
        }

        viewModelScope.launch {
            UpdateInstallReceiver.events.collect { event ->
                val rel = lastDownloadedRelease
                val apkPath = lastDownloadedApkPath
                when (event) {
                    SessionInstallEvent.PendingUserAction -> {
                        if (rel != null && apkPath != null) {
                            _uiState.update {
                                it.copy(
                                    updateCheckState = UpdateCheckState.ReadyToInstall(
                                        release = rel,
                                        apkPath = apkPath,
                                        needsPermissionHint = false
                                    )
                                )
                            }
                        }
                    }

                    SessionInstallEvent.Succeeded -> {
                        _snackbarMessages.tryEmit(strings().updateInstalledRelaunching)
                    }

                    is SessionInstallEvent.Failed -> {
                        _uiState.update { it.copy(updateCheckState = UpdateCheckState.Error(event.message)) }
                        _snackbarMessages.tryEmit(strings().updateInstallFailed(event.message))
                    }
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
                maybeHydrateMissingMetrics(mergedSearch)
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
                        state.copy(
                            selectedDetailTweet = updatedFocal,
                            detailAncestors = emptyList(),
                            detailThreadContinuations = emptyList(),
                            detailReplies = demoReplies
                        )
                    } else {
                        val updatedFocal = mergedDetail.find { it.id == focal.id }
                            ?: applyOptimistic(focal, localLikesOverride.value, localRetweetsOverride.value)
                        val split = splitThreadDetail(updatedFocal, mergedDetail)
                        state.copy(
                            selectedDetailTweet = updatedFocal,
                            detailAncestors = split.ancestors,
                            detailThreadContinuations = split.continuations,
                            detailReplies = split.replies,
                            isRefreshingDetail = if (!state.backendStatus.isLoading) false else state.isRefreshingDetail
                        )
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
                        _snackbarMessages.tryEmit(strings().signedInSyncing)
                        backend.loadHome(forceReload = false)
                        backend.fetchCurrentUserProfile()
                    }
                }
            }
        }
    }

    fun getWebView(): WebView = backend.getOrCreateWebView()

    fun showMessage(message: String) {
        _snackbarMessages.tryEmit(message)
    }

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
        _snackbarMessages.tryEmit(strings().demoModeActive)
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
                isInternalWebViewOpen = false,
                selectedDetailTweet = null,
                composerRequest = null,
                mediaViewer = null,
                selectedAppTab = AppTab.HOME,
                selectedFeedTab = FeedTab.FOR_YOU
            )
        }
        _snackbarMessages.tryEmit(strings().signedOutToast)
    }

    fun currentContextXUrl(): String {
        val state = _uiState.value
        val detail = state.selectedDetailTweet
        if (detail != null) {
            val cleanHandle = detail.author.handle.trim().removePrefix("@").ifBlank { "i" }
            return "https://x.com/$cleanHandle/status/${detail.id}"
        }
        val profile = state.viewedProfile
        if (profile != null || state.selectedAppTab == AppTab.MY_PAGE) {
            val handle = (profile?.handle?.takeIf { it.isNotBlank() } ?: effectiveOwnHandle())
                .trim()
                .removePrefix("@")
            if (handle.isNotBlank()) {
                return when (state.selectedProfileSection) {
                    ProfileSection.REPLIES -> "https://x.com/$handle/with_replies"
                    ProfileSection.LIKES -> "https://x.com/$handle/likes"
                    ProfileSection.MEDIA -> "https://x.com/$handle/media"
                    ProfileSection.POSTS -> "https://x.com/$handle"
                }
            }
        }
        if (state.selectedAppTab == AppTab.SEARCH && state.searchQuery.isNotBlank()) {
            return "https://x.com/search?q=${android.net.Uri.encode(state.searchQuery.trim())}&src=typed_query"
        }
        return "https://x.com/home"
    }

    fun openInternalWebView(url: String = currentContextXUrl()) {
        backend.openUrlInWebView(url)
        _uiState.update { it.copy(isInternalWebViewOpen = true) }
    }

    fun closeInternalWebView() {
        _uiState.update { it.copy(isInternalWebViewOpen = false) }
    }

    // ---- Navigation ----

    fun selectAppTab(tab: AppTab) {
        backend.clearTweetDetail()
        if (tab == AppTab.MY_PAGE) {
            _uiState.update {
                it.copy(
                    selectedAppTab = tab,
                    selectedDetailTweet = null
                )
            }
            loadOwnPage(ProfileSection.POSTS)
            return
        }
        backend.clearViewedProfile()
        _uiState.update {
            it.copy(
                selectedAppTab = tab,
                selectedDetailTweet = null,
                viewedProfile = null,
                profileTweets = emptyList()
            )
        }
    }

    fun effectiveOwnHandle(): String {
        val state = _uiState.value
        return state.currentUserProfile?.handle?.takeIf { it.isNotBlank() }
            ?: state.backendStatus.activeUserHandle?.takeIf { it.isNotBlank() }
            ?: state.manualHandle.takeIf { it.isNotBlank() }
            ?: if (state.backendStatus.isDemoMode) "ptichka_preview" else ""
    }

    fun setManualHandle(rawHandle: String) {
        val clean = rawHandle.trim().removePrefix("@")
        if (clean.isBlank()) return
        themePrefs.saveManualHandle(clean)
        _uiState.update { it.copy(manualHandle = clean) }
        if (_uiState.value.selectedAppTab == AppTab.MY_PAGE) {
            loadOwnPage(ProfileSection.POSTS)
        }
    }

    private fun loadOwnPage(section: ProfileSection) {
        selectedProfileSectionFlow.value = section
        val handle = effectiveOwnHandle()
        if (handle.isBlank()) {
            backend.resolveOwnProfileAutomatically()
            _uiState.update { it.copy(viewedProfile = null, profileTweets = emptyList(), selectedProfileSection = section) }
            return
        }
        val cur = _uiState.value.currentUserProfile
        val fallback = TweetAuthor(
            id = cur?.id.orEmpty(),
            name = cur?.name?.ifBlank { handle } ?: handle,
            handle = handle,
            avatarUrl = cur?.avatarUrl.orEmpty(),
            isVerified = cur?.isVerified == true
        )
        openUserProfileByHandle(handle, fallback, section = section, keepAsTab = true)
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
                _snackbarMessages.tryEmit(strings().demoFeedUpToDate)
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
            _snackbarMessages.tryEmit(strings().signInForInfiniteFeed)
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
                detailAncestors = emptyList(),
                detailThreadContinuations = emptyList(),
                detailReplies = if (it.backendStatus.isDemoMode) DemoFeedData.sampleRepliesFor(tweet) else emptyList()
            )
        }
        if (!_uiState.value.backendStatus.isDemoMode && _uiState.value.backendStatus.isSignedIn) {
            backend.loadTweetDetail(tweet)
        }
    }

    fun closeTweetDetail() {
        backend.clearTweetDetail()
        _uiState.update {
            it.copy(
                selectedDetailTweet = null,
                detailAncestors = emptyList(),
                detailThreadContinuations = emptyList(),
                detailReplies = emptyList()
            )
        }
    }

    fun loadMoreReplies() {
        if (_uiState.value.backendStatus.isDemoMode) return
        backend.loadMoreReplies()
    }

    fun refreshTweetDetail() {
        val focal = _uiState.value.selectedDetailTweet ?: return
        _uiState.update { it.copy(isRefreshingDetail = true) }
        if (_uiState.value.backendStatus.isDemoMode) {
            viewModelScope.launch {
                delay(600L)
                _uiState.update { it.copy(isRefreshingDetail = false) }
                _snackbarMessages.tryEmit(strings().postUpToDate)
            }
            return
        }
        backend.refreshTweetDetail(focal)
        viewModelScope.launch {
            delay(4000L)
            _uiState.update { it.copy(isRefreshingDetail = false) }
        }
    }

    fun openQuotedTweet(quoted: QuotedTweet) {
        if (quoted.id.isBlank()) {
            openUserProfile(quoted.author)
            return
        }
        val asTweet = Tweet(
            id = quoted.id,
            author = quoted.author,
            text = quoted.text,
            createdAt = quoted.createdAt,
            relativeTime = quoted.createdAt,
            lang = quoted.lang,
            media = quoted.media,
            permalink = quoted.url,
            isDemo = _uiState.value.backendStatus.isDemoMode
        )
        openTweetDetail(asTweet)
    }

    fun deleteTweet(tweet: Tweet) {
        if (_uiState.value.backendStatus.isDemoMode) {
            localDemoPosts.update { it.filterNot { t -> t.id == tweet.id } }
            _uiState.update { state ->
                state.copy(
                    profileTweets = state.profileTweets.filterNot { it.id == tweet.id },
                    detailReplies = state.detailReplies.filterNot { it.id == tweet.id },
                    selectedDetailTweet = if (state.selectedDetailTweet?.id == tweet.id) null else state.selectedDetailTweet
                )
            }
            _snackbarMessages.tryEmit(strings().postDeletedDemo)
            return
        }

        if (_uiState.value.selectedDetailTweet?.id == tweet.id) {
            closeTweetDetail()
        }
        backend.deleteTweet(tweet.id)
    }

    // ---- User Profiles ----

    fun openUserProfile(author: TweetAuthor) {
        openUserProfileByHandle(author.handle, author)
    }

    fun openUserProfileByHandle(
        handle: String,
        fallbackAuthor: TweetAuthor? = null,
        section: ProfileSection = ProfileSection.POSTS,
        keepAsTab: Boolean = false
    ) {
        val clean = handle.trim().removePrefix("@")
        if (clean.isBlank()) return
        selectedProfileSectionFlow.value = section

        if (_uiState.value.backendStatus.isDemoMode) {
            val allDemo = localDemoPosts.value + DemoFeedData.sampleTweets()
            val authored = allDemo.filter { it.author.handle.equals(clean, ignoreCase = true) }
            val a = fallbackAuthor ?: authored.firstOrNull()?.author ?: TweetAuthor(name = clean, handle = clean)
            _uiState.update {
                it.copy(
                    selectedDetailTweet = null,
                    selectedProfileSection = section,
                    viewedProfile = UserProfile(
                        id = a.id,
                        name = a.name,
                        handle = a.handle,
                        avatarUrl = a.avatarUrl,
                        bio = "Demo profile for @${a.handle}. Sign in with X to browse live profiles and manage your posts.",
                        followersCount = 12400,
                        followingCount = 342,
                        postsCount = authored.size.coerceAtLeast(1),
                        joinedDate = "March 2024",
                        isVerified = a.isVerified
                    ),
                    profileTweets = authored
                )
            }
            return
        }

        val existing = _uiState.value.viewedProfile
        val keepProfile = existing != null && existing.handle.equals(clean, ignoreCase = true)
        _uiState.update {
            it.copy(
                selectedDetailTweet = null,
                detailReplies = emptyList(),
                selectedProfileSection = section,
                viewedProfile = if (keepProfile) existing else UserProfile(
                    id = fallbackAuthor?.id.orEmpty(),
                    name = fallbackAuthor?.name?.ifBlank { clean } ?: clean,
                    handle = clean,
                    avatarUrl = fallbackAuthor?.avatarUrl.orEmpty(),
                    isVerified = fallbackAuthor?.isVerified == true
                ),
                profileTweets = if (keepProfile) it.profileTweets else emptyList()
            )
        }
        backend.loadUserProfile(clean, fallbackAuthor, section = section.key)
    }

    fun selectProfileSection(section: ProfileSection) {
        val profile = _uiState.value.viewedProfile ?: return
        selectedProfileSectionFlow.value = section
        _uiState.update { it.copy(selectedProfileSection = section) }
        if (!_uiState.value.backendStatus.isDemoMode && section != ProfileSection.MEDIA) {
            backend.loadUserProfile(profile.handle, section = section.key)
        }
    }

    fun closeUserProfile() {
        backend.clearViewedProfile()
        _uiState.update { it.copy(viewedProfile = null, profileTweets = emptyList()) }
    }

    fun toggleFollowOnViewedProfile() {
        if (_uiState.value.backendStatus.isDemoMode) {
            _uiState.update { state ->
                val p = state.viewedProfile ?: return@update state
                state.copy(viewedProfile = p.copy(isFollowing = !p.isFollowing))
            }
            return
        }
        backend.toggleFollowOnCurrentProfile()
    }

    fun loadMoreProfileTweets() {
        if (_uiState.value.backendStatus.isDemoMode) return
        backend.loadMoreProfileTweets()
    }

    // ---- Translation ----

    fun translateTweet(tweet: Tweet) {
        if (tweet.text.isBlank()) return
        val existing = _uiState.value.translations[tweet.id]
        if (existing?.isLoading == true) return

        val settings = _uiState.value.translationSettings
        _uiState.update { state ->
            state.copy(
                translations = state.translations + (
                    tweet.id to TweetTranslation(
                        translatedText = "",
                        sourceLanguageCode = tweet.lang,
                        sourceLanguageName = TweetTranslator.languageDisplayName(tweet.lang),
                        providerLabel = settings.engine.label,
                        isLoading = true
                    )
                )
            )
        }

        viewModelScope.launch {
            val result = TweetTranslator.translate(
                text = tweet.text,
                sourceLangHint = tweet.lang,
                settings = settings
            )
            result.fold(
                onSuccess = { translation ->
                    _uiState.update { state ->
                        state.copy(translations = state.translations + (tweet.id to translation))
                    }
                },
                onFailure = { err ->
                    val msg = err.localizedMessage ?: "Translation failed"
                    _uiState.update { state ->
                        state.copy(
                            translations = state.translations + (
                                tweet.id to TweetTranslation(
                                    translatedText = "",
                                    sourceLanguageCode = tweet.lang,
                                    sourceLanguageName = TweetTranslator.languageDisplayName(tweet.lang),
                                    providerLabel = settings.engine.label,
                                    isLoading = false,
                                    error = msg
                                )
                            )
                        )
                    }
                }
            )
        }
    }

    fun toggleTranslationOriginal(tweetId: String) {
        _uiState.update { state ->
            val current = state.translations[tweetId] ?: return@update state
            state.copy(
                translations = state.translations + (tweetId to current.copy(showOriginal = !current.showOriginal))
            )
        }
    }

    private fun maybeHydrateMissingMetrics(tweets: List<Tweet>) {
        if (_uiState.value.backendStatus.isDemoMode) return
        val candidates = tweets.filter { t ->
            !t.isDemo &&
                !t.id.startsWith("local_") &&
                t.likeCount == 0 &&
                t.retweetCount == 0 &&
                t.replyCount == 0 &&
                t.quoteCount == 0 &&
                hydratedMetricTweetIds.add(t.id)
        }.take(24)

        for (tweet in candidates) {
            viewModelScope.launch {
                hydrationSemaphore.withPermit {
                    val hydrated = FxTwitterFallback.fetchSingleTweet(tweet.author.handle, tweet.id)
                    if (hydrated != null && (
                            hydrated.likeCount > 0 ||
                            hydrated.replyCount > 0 ||
                            hydrated.retweetCount > 0 ||
                            hydrated.quoteCount > 0 ||
                            hydrated.media.isNotEmpty() ||
                            hydrated.quotedTweet != null ||
                            hydrated.inReplyToTweetId != null
                        )
                    ) {
                        backend.applyFxHydrationToFeed(hydrated)
                    }
                }
            }
        }
    }

    private fun maybeAutoTranslate(tweets: List<Tweet>) {
        val tSettings = _uiState.value.translationSettings
        if (!tSettings.autoTranslateForeignPosts) return
        var started = 0
        for (tweet in tweets) {
            if (started >= 4) break
            if (tweet.text.isBlank()) continue
            if (_uiState.value.translations.containsKey(tweet.id)) continue
            if (TweetTranslator.isForeignLanguage(tweet.lang, tSettings.targetLanguageCode)) {
                started++
                translateTweet(tweet)
            }
        }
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

    fun retryAutoDetectOwnProfile() {
        backend.resolveOwnProfileAutomatically()
    }

    fun toggleRetweet(tweet: Tweet) {
        val nextRt = !tweet.isRetweeted
        val nextCount = (tweet.retweetCount + if (nextRt) 1 else -1).coerceAtLeast(0)
        localRetweetsOverride.update { it + (tweet.id to (nextRt to nextCount)) }

        if (!_uiState.value.backendStatus.isDemoMode) {
            backend.toggleRetweet(tweet.id, tweet.isRetweeted, tweet.statusUrl)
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
                _snackbarMessages.tryEmit(strings().replyAddedDemo)
            } else {
                localDemoPosts.update { listOf(newTweet) + it }
                val label = if (request is ComposerRequest.Quote) strings().quotePostedDemo else strings().postPublishedDemo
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
        _snackbarMessages.tryEmit(strings().sendingToX)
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
        if (show) {
            if (_uiState.value.backendStatus.isSignedIn) {
                backend.fetchCurrentUserProfile()
            }
            if (_uiState.value.recentReleases.isEmpty() && !_uiState.value.isLoadingRecentReleases) {
                loadRecentReleases()
            }
        }
    }

    fun loadRecentReleases() {
        if (_uiState.value.isLoadingRecentReleases) return
        _uiState.update { it.copy(isLoadingRecentReleases = true) }
        viewModelScope.launch {
            val result = UpdateChecker.fetchRecentReleases(limit = 5)
            _uiState.update { state ->
                state.copy(
                    isLoadingRecentReleases = false,
                    recentReleases = result.getOrNull()?.takeIf { it.isNotEmpty() } ?: state.recentReleases
                )
            }
        }
    }

    fun refreshCurrentUserProfile() {
        if (_uiState.value.backendStatus.isSignedIn) {
            backend.fetchCurrentUserProfile()
            _snackbarMessages.tryEmit(strings().refreshingAccountProfile)
        }
    }

    fun updateTranslationSettings(next: TranslationSettings) {
        val prev = _uiState.value.translationSettings
        themePrefs.saveTranslationSettings(next)
        val clearCache = prev.engine != next.engine ||
            prev.targetLanguageCode != next.targetLanguageCode ||
            prev.aiModel != next.aiModel
        _uiState.update { state ->
            state.copy(
                translationSettings = next,
                translations = if (clearCache) emptyMap() else state.translations
            )
        }
        if (next.autoTranslateForeignPosts) {
            maybeAutoTranslate(_uiState.value.homeTweets)
        }
    }

    fun checkForUpdates() {
        val current = _uiState.value.updateCheckState
        if (current is UpdateCheckState.Checking || current is UpdateCheckState.Downloading) return
        _uiState.update {
            it.copy(
                updateCheckState = UpdateCheckState.Checking,
                isLoadingRecentReleases = true
            )
        }
        viewModelScope.launch {
            val checkResult = UpdateChecker.checkForUpdatesWithHistory(limit = 5)
            val result = checkResult.state
            _uiState.update { state ->
                state.copy(
                    updateCheckState = result,
                    isLoadingRecentReleases = false,
                    recentReleases = checkResult.recentReleases.ifEmpty { state.recentReleases }
                )
            }
            when (result) {
                is UpdateCheckState.UpdateAvailable -> {
                    _snackbarMessages.tryEmit(strings().updateAvailableToast(result.release.tagName))
                }
                is UpdateCheckState.UpToDate -> {
                    _snackbarMessages.tryEmit(strings().upToDateToast(result.currentVersion))
                }
                is UpdateCheckState.Error -> {
                    _snackbarMessages.tryEmit(strings().checkUpdatesFailed(result.message))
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
                    _snackbarMessages.tryEmit(strings().updateDownloadFailed(msg))
                }
            )
        }
    }

    fun installDownloadedUpdate() {
        val ready = _uiState.value.updateCheckState as? UpdateCheckState.ReadyToInstall ?: return
        viewModelScope.launch {
            launchInstallerFor(ready.release, File(ready.apkPath))
        }
    }

    private suspend fun launchInstallerFor(release: AppReleaseInfo, apkFile: File) {
        lastDownloadedRelease = release
        lastDownloadedApkPath = apkFile.absolutePath
        _uiState.update { it.copy(updateCheckState = UpdateCheckState.Installing(release)) }

        when (val launch = UpdateInstaller.installViaPackageSession(getApplication(), apkFile)) {
            InstallLaunchResult.CommittedSession -> {
                // Keep Installing state while PackageInstaller commits (or UpdateInstallReceiver emits)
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
                _snackbarMessages.tryEmit(strings().allowInstallThenTap)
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
        _snackbarMessages.tryEmit(strings().cacheClearedResyncing)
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

    internal data class ThreadDetailSplit(
        val ancestors: List<Tweet>,
        val continuations: List<Tweet>,
        val replies: List<Tweet>
    )

    companion object {
        internal fun splitThreadDetail(focal: Tweet, allTweets: List<Tweet>): ThreadDetailSplit {
            val byId = allTweets.associateBy { it.id }
            val focalSnowflake = focal.id.toLongOrNull()
            val threadConvId = focal.conversationId?.takeIf { it.isNotBlank() } ?: focal.id

            // 1. Walk strict parent chain backwards via inReplyToTweetId
            val ancestorReversed = mutableListOf<Tweet>()
            val ancestorIds = HashSet<String>()
            var parentId = focal.inReplyToTweetId
            while (!parentId.isNullOrBlank() && parentId != focal.id && ancestorIds.add(parentId)) {
                val parent = byId[parentId] ?: break
                ancestorReversed.add(parent)
                parentId = parent.inReplyToTweetId
            }
            val ancestors = ancestorReversed.reversed().toMutableList()

            // Only include additional pre-focal tweets as ancestors when they are genuinely
            // connected to this thread (never leak unrelated Home/Discover tweets between chained posts!)
            val focalIdx = allTweets.indexOfFirst { it.id == focal.id }
            if (focalIdx > 0) {
                for (i in 0 until focalIdx) {
                    val t = allTweets[i]
                    if (t.id == focal.id || t.id in ancestorIds) continue
                    if (!t.repostedBy.isNullOrBlank()) continue
                    val tSnow = t.id.toLongOrNull()
                    val isOlder = focalSnowflake == null || tSnow == null || tSnow < focalSnowflake
                    if (!isOlder) continue

                    val sameConversation = !t.conversationId.isNullOrBlank() &&
                        (t.conversationId == threadConvId || t.conversationId == focal.conversationId)
                    val matchesReplyingTo = !focal.replyingTo.isNullOrBlank() &&
                        t.author.handle.equals(focal.replyingTo, ignoreCase = true)
                    val isRootOfThread = t.id == threadConvId
                    val isSameAuthorPreChain = t.author.handle.equals(focal.author.handle, ignoreCase = true) &&
                        (sameConversation || isRootOfThread || !focal.inReplyToTweetId.isNullOrBlank())

                    if (sameConversation || matchesReplyingTo || isRootOfThread || isSameAuthorPreChain) {
                        if (ancestorIds.add(t.id)) {
                            ancestors.add(t)
                        }
                    }
                }
            }
            // Keep ancestors strictly chronological so chained posts are never out of order
            ancestors.sortWith(compareBy<Tweet> { it.id.toLongOrNull() ?: Long.MAX_VALUE })

            // 2. Walk author's own self-thread continuations forward from focal
            val continuations = mutableListOf<Tweet>()
            val continuationIds = HashSet<String>()
            var tailId = focal.id
            var tailSnowflake = focalSnowflake
            while (true) {
                val nextSelf = allTweets.firstOrNull { candidate ->
                    if (candidate.id == focal.id ||
                        candidate.id in ancestorIds ||
                        candidate.id in continuationIds ||
                        !candidate.repostedBy.isNullOrBlank()
                    ) return@firstOrNull false

                    if (!candidate.author.handle.equals(focal.author.handle, ignoreCase = true)) {
                        return@firstOrNull false
                    }
                    val cSnow = candidate.id.toLongOrNull()
                    if (tailSnowflake != null && cSnow != null && cSnow <= tailSnowflake) {
                        return@firstOrNull false
                    }
                    candidate.inReplyToTweetId == tailId ||
                        (candidate.inReplyToTweetId == null &&
                            !focal.conversationId.isNullOrBlank() &&
                            candidate.conversationId == focal.conversationId)
                } ?: break
                continuations.add(nextSelf)
                continuationIds.add(nextSelf.id)
                tailId = nextSelf.id
                tailSnowflake = nextSelf.id.toLongOrNull() ?: tailSnowflake
            }

            // 3. Strictly filter remaining tweets so unrelated Discover More / Home posts NEVER appear in replies
            val threadAnchorIds = HashSet<String>().apply {
                add(focal.id)
                addAll(ancestorIds)
                addAll(continuationIds)
            }
            val acceptedReplyIds = HashSet<String>()
            val candidates = allTweets.filter {
                it.id != focal.id && it.id !in ancestorIds && it.id !in continuationIds
            }

            // Pass 1: identify definitely-valid replies + DOM replies without conflicting metadata
            val replies = mutableListOf<Tweet>()
            for (t in candidates) {
                // Replies on a post page are never reposts
                if (!t.repostedBy.isNullOrBlank()) continue

                // Chronological Twitter Snowflake invariant: a reply CANNOT have an older ID than the focal post
                val tSnow = t.id.toLongOrNull()
                if (focalSnowflake != null && tSnow != null && tSnow <= focalSnowflake) continue

                val hasConv = !t.conversationId.isNullOrBlank()
                val convMatches = hasConv && (t.conversationId == threadConvId || t.conversationId == focal.id)
                val parentMatchesThread = !t.inReplyToTweetId.isNullOrBlank() &&
                    (t.inReplyToTweetId in threadAnchorIds || t.inReplyToTweetId in acceptedReplyIds)

                // If conversationId is known and does NOT match this thread (and doesn't reply to thread), drop it!
                if (hasConv && !convMatches && !parentMatchesThread) continue

                // If inReplyToTweetId is known, it must belong to this thread or conversation
                if (!t.inReplyToTweetId.isNullOrBlank() && !parentMatchesThread && !convMatches) continue

                acceptedReplyIds.add(t.id)
                replies.add(t)
            }

            return ThreadDetailSplit(
                ancestors = ancestors,
                continuations = continuations,
                replies = replies
            )
        }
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
