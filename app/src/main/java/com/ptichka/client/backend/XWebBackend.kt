package com.ptichka.client.backend

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.ServiceWorkerClient
import android.webkit.ServiceWorkerController
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import com.ptichka.client.data.FxTwitterFallback
import com.ptichka.client.data.XGraphQlParser
import com.ptichka.client.model.BackendStatus
import com.ptichka.client.model.CurrentUserProfile
import com.ptichka.client.model.FeedTab
import com.ptichka.client.model.Tweet
import com.ptichka.client.model.TweetAuthor
import com.ptichka.client.model.UserProfile
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

sealed interface BackendEvent {
    data class ActionFeedback(val message: String, val isError: Boolean = false) : BackendEvent
    data class LikeReverted(val tweetId: String, val revertToLiked: Boolean) : BackendEvent
    data class RetweetReverted(val tweetId: String, val revertToRetweeted: Boolean) : BackendEvent
    data object SignedInDetected : BackendEvent
}

/**
 * Persistent X.com WebView backend controller.
 *
 * Uses WebViewCompat.addDocumentStartJavaScript so fetch/XHR interception hooks run
 * BEFORE X's React bundle initializes, paired with SPA history tracking (doUpdateVisitedHistory)
 * and a continuous MutationObserver DOM scraper fallback.
 */
class XWebBackend(private val appContext: Context) {

    private val mainHandler = Handler(Looper.getMainLooper())

    // CRITICAL: Single-threaded FIFO dispatcher guarantees chunked GraphQL payloads
    // (Chunk 0 with TimelineClearCache -> Chunk 1..N) NEVER race or wipe each other out.
    @OptIn(ExperimentalCoroutinesApi::class)
    private val sequentialDispatcher = Dispatchers.Default.limitedParallelism(1)
    private val scope = CoroutineScope(SupervisorJob() + sequentialDispatcher)

    private data class GraphQlReqMeta(
        val opName: String,
        val queryId: String,
        val baseUrl: String,
        val method: String,
        val features: String,
        val fieldToggles: String
    )

    private val capturedReqMeta = ConcurrentHashMap<String, GraphQlReqMeta>()
    private val timelineCursors = ConcurrentHashMap<String, String>()

    @Volatile
    private var isPaginatingHome: Boolean = false

    @Volatile
    private var hasGraphQlForYou: Boolean = false

    @Volatile
    private var hasGraphQlFollowing: Boolean = false

    @Volatile
    private var detailUrlFallbackTriggered: Boolean = false

    @Volatile
    private var activeDetailTweetUrl: String = ""

    @Volatile
    private var detailNetworkRepliesReceived: Boolean = false

    @Volatile
    private var homeStartupKickDone: Boolean = false

    @Volatile
    private var isHomeStartupKickInProgress: Boolean = false

    private val nativeInterceptHits = AtomicInteger(0)
    private val jsGqlHits = AtomicInteger(0)
    private val domScrapeHits = AtomicInteger(0)

    @Volatile
    private var lastNetTrace: String = ""

    @Volatile
    private var lastDetailTrace: String = ""

    @Volatile
    private var lastDomDebug: String = ""

    @Volatile
    private var lastLoadMoreRepliesMs: Long = 0L

    @Volatile
    private var pendingOwnProfileResolve: Boolean = false

    private val reservedXPaths = setOf(
        "home", "explore", "notifications", "messages", "i", "compose", "search",
        "settings", "grok", "jobs", "lists", "bookmarks", "communities", "premium",
        "login", "logout", "signup", "tos", "privacy", "help", "intent", "hashtag"
    )

    private val graphQlOpRegex = Regex("/graphql/[^/?]+/([^/?]+)")

    private val interceptableGetOps = setOf(
        "TweetDetail",
        "TweetResultByRestId",
        "HomeTimeline",
        "HomeLatestTimeline",
        "UserTweets",
        "UserTweetsAndReplies",
        "UserMedia",
        "Likes",
        "SearchTimeline"
    )

    private val _status = MutableStateFlow(BackendStatus())
    val status: StateFlow<BackendStatus> = _status.asStateFlow()

    private val _forYouTweets = MutableStateFlow<List<Tweet>>(emptyList())
    val forYouTweets: StateFlow<List<Tweet>> = _forYouTweets.asStateFlow()

    private val _followingTweets = MutableStateFlow<List<Tweet>>(emptyList())
    val followingTweets: StateFlow<List<Tweet>> = _followingTweets.asStateFlow()

    @Volatile
    private var activeFeedTab: FeedTab = FeedTab.FOR_YOU

    @Volatile
    var hidePromotedPosts: Boolean = true

    @Volatile
    var hideInlineRepliesInFeed: Boolean = true

    private val _searchTweets = MutableStateFlow<List<Tweet>>(emptyList())
    val searchTweets: StateFlow<List<Tweet>> = _searchTweets.asStateFlow()

    private val _detailTweets = MutableStateFlow<List<Tweet>>(emptyList())
    val detailTweets: StateFlow<List<Tweet>> = _detailTweets.asStateFlow()

    private val _currentUserProfile = MutableStateFlow<CurrentUserProfile?>(null)
    val currentUserProfile: StateFlow<CurrentUserProfile?> = _currentUserProfile.asStateFlow()

    private val _viewedProfile = MutableStateFlow<UserProfile?>(null)
    val viewedProfile: StateFlow<UserProfile?> = _viewedProfile.asStateFlow()

    private val _profileTweets = MutableStateFlow<List<Tweet>>(emptyList())
    val profileTweets: StateFlow<List<Tweet>> = _profileTweets.asStateFlow()

    private val _profileReplies = MutableStateFlow<List<Tweet>>(emptyList())
    val profileReplies: StateFlow<List<Tweet>> = _profileReplies.asStateFlow()

    private val _profileLikes = MutableStateFlow<List<Tweet>>(emptyList())
    val profileLikes: StateFlow<List<Tweet>> = _profileLikes.asStateFlow()

    @Volatile
    private var activeDetailTweetId: String? = null

    @Volatile
    private var activeProfileHandle: String? = null

    @Volatile
    private var activeProfileSection: String = "posts"

    private val _events = MutableSharedFlow<BackendEvent>(extraBufferCapacity = 32)
    val events: SharedFlow<BackendEvent> = _events.asSharedFlow()

    private var webView: WebView? = null
    private var pendingIntentCompose: PendingCompose? = null
    private var pendingIntentRetweetId: String? = null
    private var pendingUnretweetStatusId: String? = null
    private var pendingUnretweetStatusUrl: String? = null
    private var pendingDeleteStatusId: String? = null

    private data class PendingCompose(
        val text: String,
        val quoteUrl: String?,
        val replyToId: String?
    )

    @SuppressLint("SetJavaScriptEnabled")
    fun getOrCreateWebView(): WebView {
        webView?.let { return it }

        val wv = WebView(appContext).apply {
            settings.apply {
                javaScriptEnabled = true
                domStorageEnabled = true
                mediaPlaybackRequiresUserGesture = false
                loadWithOverviewMode = true
                useWideViewPort = true
                builtInZoomControls = false
                displayZoomControls = false
                mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                userAgentString =
                    "Mozilla/5.0 (Linux; Android 15; Pixel 9 Pro) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/136.0.0.0 Mobile Safari/537.36"
            }

            val currentWebView = this
            CookieManager.getInstance().apply {
                setAcceptCookie(true)
                setAcceptThirdPartyCookies(currentWebView, true)
            }

            addJavascriptInterface(JsBridge(), "PtichkaBridge")

            // CRITICAL: Inject fetch/XHR/Response/MutationObserver hooks BEFORE any x.com JS runs
            if (WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) {
                runCatching {
                    WebViewCompat.addDocumentStartJavaScript(
                        currentWebView,
                        XWebScripts.INSTALL_HOOK_SCRIPT,
                        setOf("*")
                    )
                }
            }

            // CRITICAL: Also hook Service Worker GET GraphQL traffic (cannot be bypassed by sw.js!)
            runCatching {
                ServiceWorkerController.getInstance().setServiceWorkerClient(
                    object : ServiceWorkerClient() {
                        override fun shouldInterceptRequest(request: WebResourceRequest): WebResourceResponse? {
                            return interceptGraphQlGetRequest(request)
                        }
                    }
                )
            }

            webChromeClient = WebChromeClient()
            webViewClient = object : WebViewClient() {
                override fun shouldInterceptRequest(
                    view: WebView,
                    request: WebResourceRequest
                ): WebResourceResponse? {
                    return interceptGraphQlGetRequest(request)
                }
                override fun onPageStarted(view: WebView, url: String?, favicon: Bitmap?) {
                    super.onPageStarted(view, url, favicon)
                    _status.update {
                        it.copy(
                            isLoading = true,
                            currentUrl = url ?: it.currentUrl
                        )
                    }
                    view.evaluateJavascript(XWebScripts.INSTALL_HOOK_SCRIPT, null)
                    checkAuthCookies(url)
                }

                override fun doUpdateVisitedHistory(view: WebView, url: String?, isReload: Boolean) {
                    super.doUpdateVisitedHistory(view, url, isReload)
                    // Fires on X's SPA history.pushState transitions (e.g. /i/flow/login -> /home)
                    if (!url.isNullOrBlank()) {
                        _status.update { it.copy(currentUrl = url) }
                        checkAuthCookies(url)
                        tryCaptureOwnHandleFromRedirect(url, view)
                        if (url.contains("x.com/home") || url.contains("x.com/search") || url.contains("/status/")) {
                            scheduleDomScrapes(view)
                        }
                    }
                }

                override fun onPageFinished(view: WebView, url: String?) {
                    super.onPageFinished(view, url)
                    val stillWaitingForDetailReplies = url != null &&
                        url.contains("/status/") &&
                        activeDetailTweetId != null &&
                        _detailTweets.value.size <= 1
                    _status.update {
                        it.copy(
                            isLoading = stillWaitingForDetailReplies,
                            currentUrl = url ?: it.currentUrl
                        )
                    }
                    view.evaluateJavascript(XWebScripts.INSTALL_HOOK_SCRIPT, null)
                    injectNativeTwid(view)
                    checkAuthCookies(url)
                    if (!url.isNullOrBlank()) {
                        tryCaptureOwnHandleFromRedirect(url, view)
                    }

                    if (url != null && url.contains("/intent/tweet") && pendingIntentCompose != null) {
                        pendingIntentCompose = null
                        view.evaluateJavascript(XWebScripts.AUTO_SUBMIT_WEB_COMPOSER_SCRIPT, null)
                    } else if (url != null && url.contains("/intent/retweet") && pendingIntentRetweetId != null) {
                        pendingIntentRetweetId = null
                        view.evaluateJavascript(XWebScripts.AUTO_CONFIRM_RETWEET_INTENT_SCRIPT, null)
                    } else if (url != null && pendingUnretweetStatusId != null && url.contains("/status/")) {
                        pendingUnretweetStatusId = null
                        view.evaluateJavascript(XWebScripts.AUTO_UNRETWEET_ON_STATUS_SCRIPT, null)
                    } else if (url != null && pendingDeleteStatusId != null && url.contains("/status/")) {
                        pendingDeleteStatusId = null
                        view.evaluateJavascript(XWebScripts.AUTO_DELETE_ON_STATUS_SCRIPT, null)
                    } else if (url != null && url.contains("/status/")) {
                        scheduleDomScrapes(view)
                        view.evaluateJavascript(XWebScripts.SCROLL_TO_REPLIES_SCRIPT, null)
                        mainHandler.postDelayed({
                            if (activeDetailTweetId != null && _status.value.isLoading) {
                                _status.update { it.copy(isLoading = false) }
                            }
                        }, 7000L)
                    } else if (url != null && activeProfileHandle != null && url.contains("/${activeProfileHandle}", ignoreCase = true)) {
                        scheduleProfileScrapes(view)
                    } else if (url != null && (url.contains("x.com/home") || url.contains("x.com/search"))) {
                        scheduleDomScrapes(view)
                        if (_currentUserProfile.value == null) {
                            mainHandler.postDelayed({ fetchCurrentUserProfile() }, 1600L)
                        }
                        if (url.contains("x.com/home") && activeFeedTab == FeedTab.FOR_YOU && !homeStartupKickDone) {
                            scheduleHomeForYouStartupKick(view)
                        }
                    }
                }

                override fun shouldOverrideUrlLoading(
                    view: WebView,
                    request: WebResourceRequest
                ): Boolean {
                    val host = request.url.host.orEmpty().lowercase()
                    val allowed = host.endsWith("x.com") ||
                        host.endsWith("twitter.com") ||
                        host.endsWith("twimg.com") ||
                        host.endsWith("google.com") ||
                        host.endsWith("googleusercontent.com") ||
                        host.endsWith("apple.com") ||
                        host.endsWith("arkoselabs.com") ||
                        host.endsWith("funcaptcha.com") ||
                        host.endsWith("cloudflare.com")
                    return !allowed
                }
            }
        }

        webView = wv
        checkAuthCookies(null)
        return wv
    }

    private fun scheduleHomeForYouStartupKick(view: WebView, attempt: Int = 0) {
        // On X's 2026 TanStack Start SSR /home load, For You is sometimes SSR-hydrated without firing a
        // client-side POST HomeTimeline until tabs switch. If For You is still empty after /home loads,
        // automatically toggle Following -> For You once so Relay fires HomeTimeline without user intervention.
        val delayMs = if (attempt == 0) 2800L else 3000L
        mainHandler.postDelayed({
            if (homeStartupKickDone ||
                activeFeedTab != FeedTab.FOR_YOU ||
                activeDetailTweetId != null ||
                activeProfileHandle != null ||
                _forYouTweets.value.isNotEmpty()
            ) return@postDelayed

            view.evaluateJavascript(XWebScripts.switchHomeTabScript(1, FeedTab.FOLLOWING.label)) { res ->
                if (res == "true") {
                    homeStartupKickDone = true
                    isHomeStartupKickInProgress = true
                    mainHandler.postDelayed({
                        if (activeFeedTab == FeedTab.FOR_YOU) {
                            view.evaluateJavascript(XWebScripts.switchHomeTabScript(0, FeedTab.FOR_YOU.label)) {
                                scheduleDomScrapes(view)
                            }
                        }
                        mainHandler.postDelayed({
                            isHomeStartupKickInProgress = false
                            if (_forYouTweets.value.isNotEmpty()) {
                                _status.update { it.copy(isLoading = false) }
                            }
                        }, 1800L)
                    }, 900L)
                } else if (attempt < 2) {
                    scheduleHomeForYouStartupKick(view, attempt + 1)
                }
            }
        }, delayMs)
    }

    private fun scheduleDomScrapes(view: WebView) {
        val delays = longArrayOf(600L, 1800L, 3800L)
        for (d in delays) {
            mainHandler.postDelayed({
                view.evaluateJavascript(XWebScripts.INSTALL_HOOK_SCRIPT, null)
                view.evaluateJavascript(XWebScripts.SCRAPE_DOM_TWEETS_SCRIPT, null)
            }, d)
        }
    }

    private fun scheduleProfileScrapes(view: WebView) {
        val delays = longArrayOf(700L, 1900L, 3600L)
        for (d in delays) {
            mainHandler.postDelayed({
                view.evaluateJavascript(XWebScripts.INSTALL_HOOK_SCRIPT, null)
                view.evaluateJavascript(XWebScripts.SCRAPE_DOM_PROFILE_SCRIPT, null)
                view.evaluateJavascript(XWebScripts.SCRAPE_DOM_TWEETS_SCRIPT, null)
            }, d)
        }
    }

    private fun extractTwidUserIdFromCookies(): String {
        val cm = CookieManager.getInstance()
        val raw = cm.getCookie("https://x.com").orEmpty() + ";" +
            cm.getCookie("https://twitter.com").orEmpty()
        val decoded = runCatching { Uri.decode(raw) }.getOrDefault(raw)
        val match = Regex("""twid=[^;]*u=(\d+)""").find(decoded)
        return match?.groupValues?.getOrNull(1).orEmpty()
    }

    private fun injectNativeTwid(view: WebView) {
        val twid = extractTwidUserIdFromCookies()
        if (twid.isNotBlank()) {
            view.evaluateJavascript("window.__ptichkaTwid = ${JSONObject.quote(twid)};", null)
        }
    }

    private fun tryCaptureOwnHandleFromRedirect(url: String, view: WebView) {
        if (!pendingOwnProfileResolve) return
        val uri = runCatching { Uri.parse(url) }.getOrNull() ?: return
        val host = uri.host.orEmpty().lowercase()
        if (!host.endsWith("x.com") && !host.endsWith("twitter.com")) return
        val segments = uri.pathSegments.orEmpty()
        if (segments.isEmpty()) return
        val first = segments[0].trim()
        if (first.isBlank() ||
            first.lowercase() in reservedXPaths ||
            !first.matches(Regex("""^[A-Za-z0-9_]{1,20}$"""))
        ) return

        pendingOwnProfileResolve = false
        _status.update { it.copy(activeUserHandle = first) }
        mergeCurrentUser(CurrentUserProfile(id = extractTwidUserIdFromCookies(), name = first, handle = first))
        activeProfileHandle = first
        scheduleProfileScrapes(view)
    }

    fun fetchCurrentUserProfile() {
        mainHandler.post {
            val wv = getOrCreateWebView()
            injectNativeTwid(wv)
            wv.evaluateJavascript(XWebScripts.FETCH_CURRENT_USER_PROFILE_SCRIPT, null)
        }
    }

    /**
     * Resolves the signed-in user's @handle automatically for My Page:
     * 1. Runs Relay Store / XDS Nav / SSR script / REST detection immediately.
     * 2. If still unresolved after 900ms, uses the native twid cookie user ID to navigate to
     *    https://x.com/i/user/<id> which X redirects directly to https://x.com/<your_handle>.
     */
    fun resolveOwnProfileAutomatically() {
        mainHandler.post {
            val wv = getOrCreateWebView()
            _status.update { it.copy(isLoading = true, lastSyncMessage = "Finding your X profile…") }
            injectNativeTwid(wv)
            wv.evaluateJavascript(XWebScripts.FETCH_CURRENT_USER_PROFILE_SCRIPT, null)
            wv.evaluateJavascript("if (window.__ptichkaDetectProfile) window.__ptichkaDetectProfile();", null)

            mainHandler.postDelayed({
                val alreadyHaveHandle = !_status.value.activeUserHandle.isNullOrBlank() ||
                    !_currentUserProfile.value?.handle.isNullOrBlank()
                if (alreadyHaveHandle) return@postDelayed

                val twid = extractTwidUserIdFromCookies()
                if (twid.isNotBlank()) {
                    pendingOwnProfileResolve = true
                    wv.loadUrl("https://x.com/i/user/$twid")
                }
            }, 900L)
        }
    }

    fun checkAuthCookies(currentUrl: String? = null): Boolean {
        val cm = CookieManager.getInstance()
        val cookies = cm.getCookie("https://x.com").orEmpty() + ";" +
            cm.getCookie("https://twitter.com").orEmpty()
        val hasAuth = cookies.contains("auth_token=") && cookies.contains("ct0=")
        val wasSignedIn = _status.value.isSignedIn
        val urlToCheck = currentUrl ?: _status.value.currentUrl
        val onLoginPage = urlToCheck.contains("/i/flow/login") ||
            urlToCheck.contains("/login") ||
            urlToCheck.contains("/i/flow/signup")

        if (hasAuth && !onLoginPage) {
            cm.flush()
            if (!wasSignedIn) {
                _status.update {
                    it.copy(
                        isSignedIn = true,
                        isDemoMode = false,
                        lastSyncMessage = "Signed in — syncing X timeline…"
                    )
                }
                _events.tryEmit(BackendEvent.SignedInDetected)
            }
            return true
        } else if (!hasAuth && wasSignedIn) {
            _status.update { it.copy(isSignedIn = false) }
        }
        return hasAuth
    }

    fun loadLogin() {
        mainHandler.post {
            getOrCreateWebView().loadUrl("https://x.com/i/flow/login")
        }
    }

    fun loadHome(forceReload: Boolean = false) {
        mainHandler.post {
            val wv = getOrCreateWebView()
            val curUrl = wv.url.orEmpty()
            val alreadyOnHome = curUrl.contains("x.com/home") || curUrl.contains("twitter.com/home")
            _status.update { it.copy(isLoading = true, lastSyncMessage = "Syncing X timeline…") }
            if (!alreadyOnHome) {
                wv.loadUrl("https://x.com/home")
            } else if (forceReload) {
                isPaginatingHome = false
                if (activeFeedTab == FeedTab.FOLLOWING) {
                    _followingTweets.value = emptyList()
                    hasGraphQlFollowing = false
                    timelineCursors.remove("HomeLatestTimeline")
                } else {
                    _forYouTweets.value = emptyList()
                    hasGraphQlForYou = false
                    timelineCursors.remove("HomeTimeline")
                }
                wv.reload()
                if (activeFeedTab == FeedTab.FOLLOWING) {
                    mainHandler.postDelayed({
                        wv.evaluateJavascript(
                            XWebScripts.switchHomeTabScript(1, FeedTab.FOLLOWING.label),
                            null
                        )
                    }, 2200L)
                }
            } else {
                // Already on /home right after SPA login — scrape immediately without wiping React state
                scheduleDomScrapes(wv)
                mainHandler.postDelayed({
                    val curList = if (activeFeedTab == FeedTab.FOLLOWING) {
                        _followingTweets.value
                    } else {
                        _forYouTweets.value
                    }
                    if (curList.isEmpty()) {
                        wv.reload()
                    } else {
                        _status.update { it.copy(isLoading = false) }
                    }
                }, 2600L)
            }
        }
    }

    fun switchFeedTab(tab: FeedTab) {
        activeFeedTab = tab
        val tabIndex = if (tab == FeedTab.FOLLOWING) 1 else 0
        mainHandler.post {
            val wv = getOrCreateWebView()
            _status.update { it.copy(isLoading = true, lastSyncMessage = "Switching to ${tab.label}…") }
            val curUrl = wv.url.orEmpty()
            if (!curUrl.contains("x.com/home") && !curUrl.contains("twitter.com/home")) {
                wv.loadUrl("https://x.com/home")
                mainHandler.postDelayed({
                    wv.evaluateJavascript(XWebScripts.switchHomeTabScript(tabIndex, tab.label), null)
                    scheduleDomScrapes(wv)
                }, 2200L)
                return@post
            }
            wv.evaluateJavascript(XWebScripts.switchHomeTabScript(tabIndex, tab.label)) { res ->
                if (res != "true") {
                    wv.loadUrl("https://x.com/home")
                    mainHandler.postDelayed({
                        wv.evaluateJavascript(XWebScripts.switchHomeTabScript(tabIndex, tab.label), null)
                        scheduleDomScrapes(wv)
                    }, 2200L)
                } else {
                    scheduleDomScrapes(wv)
                }
                mainHandler.postDelayed({
                    _status.update { it.copy(isLoading = false) }
                }, 2400L)
            }
        }
    }

    fun loadMoreHome() {
        isPaginatingHome = true
        mainHandler.post {
            val wv = getOrCreateWebView()
            _status.update { it.copy(isLoading = true, lastSyncMessage = "Loading more posts…") }
            val opName = if (activeFeedTab == FeedTab.FOLLOWING) "HomeLatestTimeline" else "HomeTimeline"
            val meta = capturedReqMeta[opName]
            val cursor = timelineCursors[opName].orEmpty()

            if (cursor.isNotBlank() && meta != null) {
                wv.evaluateJavascript(
                    XWebScripts.fetchTimelinePageScript(
                        opName = opName,
                        fallbackQueryId = meta.queryId,
                        method = meta.method,
                        featuresJson = meta.features,
                        fieldTogglesJson = meta.fieldToggles,
                        cursor = cursor,
                        count = 25
                    ),
                    null
                )
            } else {
                val curUrl = wv.url.orEmpty()
                if (!curUrl.contains("x.com/home") && !curUrl.contains("twitter.com/home")) {
                    wv.loadUrl("https://x.com/home")
                    mainHandler.postDelayed({
                        wv.evaluateJavascript(XWebScripts.SCROLL_FEED_SCRIPT, null)
                        scheduleDomScrapes(wv)
                    }, 2200L)
                } else {
                    wv.evaluateJavascript(XWebScripts.SCROLL_FEED_SCRIPT, null)
                    scheduleDomScrapes(wv)
                }
            }
            mainHandler.postDelayed({
                isPaginatingHome = false
                _status.update { it.copy(isLoading = false) }
            }, 3500L)
        }
    }

    fun search(query: String) {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return
        _searchTweets.value = emptyList()
        val encoded = Uri.encode(trimmed)
        mainHandler.post {
            val wv = getOrCreateWebView()
            _status.update { it.copy(isLoading = true, lastSyncMessage = "Searching X for \"$trimmed\"…") }
            wv.loadUrl("https://x.com/search?q=$encoded&src=typed_query")
        }
    }

    private fun canonicalStatusUrl(tweet: Tweet): String {
        val cleanHandle = tweet.author.handle.trim().removePrefix("@").ifBlank { "i" }
        return "https://x.com/$cleanHandle/status/${tweet.id}"
    }

    fun loadTweetDetail(tweet: Tweet) {
        val statusUrl = canonicalStatusUrl(tweet)
        activeDetailTweetId = tweet.id
        activeDetailTweetUrl = statusUrl
        detailUrlFallbackTriggered = false
        detailNetworkRepliesReceived = false
        lastDetailTrace = ""
        lastDomDebug = ""
        activeProfileHandle = null
        timelineCursors.remove("TweetDetail")
        _detailTweets.value = listOf(tweet)

        // 1. Instant parallel hydration of exact counts, media, quote & parent thread chain
        scope.launch {
            val fxChain = FxTwitterFallback.fetchTweetWithParentChain(tweet.author.handle, tweet.id)
            if (fxChain.isNotEmpty() && activeDetailTweetId == tweet.id) {
                _detailTweets.update { existing -> mergeDetailWithChain(existing, fxChain, tweet.id) }
            }
        }

        mainHandler.post {
            val wv = getOrCreateWebView()
            _status.update { it.copy(isLoading = true, lastSyncMessage = "Loading thread & replies…") }
            val curUrl = wv.url.orEmpty()
            val onXOrigin = curUrl.startsWith("https://x.com") || curUrl.startsWith("https://twitter.com")

            if (onXOrigin) {
                // 2. Try clicking a REAL live link inside X's SPA first (no fake pushState!)
                wv.evaluateJavascript(
                    XWebScripts.navigateToTweetInSpaScript(tweet.id, tweet.author.handle)
                ) { navResult ->
                    val cleanRes = navResult?.trim('"')
                    if (cleanRes == "clicked") {
                        mainHandler.postDelayed({
                            if (activeDetailTweetId == tweet.id) {
                                wv.evaluateJavascript(XWebScripts.SCROLL_TO_REPLIES_SCRIPT, null)
                                scheduleDomScrapes(wv)
                            }
                        }, 800L)
                        // If live click did not produce TweetDetail network/replies within 2.5s, force real page load
                        mainHandler.postDelayed({
                            if (activeDetailTweetId == tweet.id &&
                                !detailNetworkRepliesReceived &&
                                !detailUrlFallbackTriggered
                            ) {
                                triggerDetailUrlFallback(tweet.id, statusUrl)
                            }
                        }, 2500L)
                    } else {
                        // Link not currently in DOM -> immediately load canonical status URL so Chromium fetches TweetDetail!
                        triggerDetailUrlFallback(tweet.id, statusUrl)
                    }
                }
            } else {
                triggerDetailUrlFallback(tweet.id, statusUrl)
            }
        }
    }

    fun openUrlInWebView(url: String) {
        if (url.isBlank()) return
        mainHandler.post {
            val wv = getOrCreateWebView()
            if (wv.url.orEmpty() != url) {
                wv.loadUrl(url)
            }
        }
    }

    fun openTweetInWebView(tweet: Tweet) {
        openUrlInWebView(canonicalStatusUrl(tweet))
    }

    private fun triggerDetailUrlFallback(tweetId: String, statusUrl: String) {
        if (detailUrlFallbackTriggered || activeDetailTweetId != tweetId) return
        detailUrlFallbackTriggered = true
        mainHandler.post {
            if (activeDetailTweetId != tweetId) return@post
            val wv = getOrCreateWebView()
            wv.loadUrl(statusUrl)
            mainHandler.postDelayed({
                if (activeDetailTweetId == tweetId) {
                    wv.evaluateJavascript(XWebScripts.SCROLL_TO_REPLIES_SCRIPT, null)
                }
            }, 1500L)
        }
    }

    fun refreshTweetDetail(tweet: Tweet) {
        val statusUrl = canonicalStatusUrl(tweet)
        activeDetailTweetId = tweet.id
        activeDetailTweetUrl = statusUrl
        detailUrlFallbackTriggered = true
        detailNetworkRepliesReceived = false
        lastDetailTrace = ""
        lastDomDebug = ""
        lastLoadMoreRepliesMs = 0L
        timelineCursors.remove("TweetDetail")
        _detailTweets.value = listOf(tweet)

        scope.launch {
            val fxChain = FxTwitterFallback.fetchTweetWithParentChain(tweet.author.handle, tweet.id)
            if (fxChain.isNotEmpty() && activeDetailTweetId == tweet.id) {
                _detailTweets.update { existing -> mergeDetailWithChain(existing, fxChain, tweet.id) }
            }
        }

        mainHandler.post {
            val wv = getOrCreateWebView()
            _status.update { it.copy(isLoading = true, lastSyncMessage = "Refreshing post & replies…") }
            wv.loadUrl(statusUrl)
            mainHandler.postDelayed({
                if (activeDetailTweetId == tweet.id) {
                    wv.evaluateJavascript(XWebScripts.SCROLL_TO_REPLIES_SCRIPT, null)
                    scheduleDomScrapes(wv)
                }
            }, 1400L)
            mainHandler.postDelayed({
                if (activeDetailTweetId == tweet.id && _status.value.isLoading) {
                    _status.update { it.copy(isLoading = false) }
                }
            }, 5500L)
        }
    }

    fun clearTweetDetail() {
        activeDetailTweetId = null
        activeDetailTweetUrl = ""
        detailUrlFallbackTriggered = false
        timelineCursors.remove("TweetDetail")
        _detailTweets.value = emptyList()
    }

    fun loadMoreReplies() {
        val now = System.currentTimeMillis()
        if (now - lastLoadMoreRepliesMs < 1500L) return
        lastLoadMoreRepliesMs = now

        val tid = activeDetailTweetId
        mainHandler.post {
            val wv = getOrCreateWebView()
            val alreadyHasReplies = _detailTweets.value.size > 1 || detailNetworkRepliesReceived
            _status.update {
                it.copy(
                    isLoading = true,
                    lastSyncMessage = if (alreadyHasReplies) "Loading more replies…" else "Fetching replies…"
                )
            }
            if (tid != null && !alreadyHasReplies && activeDetailTweetUrl.isNotBlank()) {
                detailUrlFallbackTriggered = true
                wv.loadUrl(activeDetailTweetUrl)
                mainHandler.postDelayed({
                    if (activeDetailTweetId == tid) {
                        wv.evaluateJavascript(XWebScripts.SCROLL_TO_REPLIES_SCRIPT, null)
                        scheduleDomScrapes(wv)
                    }
                }, 1400L)
                mainHandler.postDelayed({
                    val pathHint = _status.value.currentUrl.removePrefix("https://x.com").take(26)
                    val diagParts = buildList {
                        add("net=${nativeInterceptHits.get()}${if (lastNetTrace.isNotBlank()) "($lastNetTrace)" else ""}")
                        add("gql=${jsGqlHits.get()}")
                        if (lastDetailTrace.isNotBlank()) add("tr=$lastDetailTrace")
                        add("dom=${domScrapeHits.get()}${if (lastDomDebug.isNotBlank()) "($lastDomDebug)" else ""}")
                        if (pathHint.isNotBlank()) add("u=$pathHint")
                    }
                    _status.update {
                        it.copy(
                            isLoading = false,
                            lastSyncMessage = diagParts.joinToString(" ")
                        )
                    }
                }, 4500L)
            } else {
                // True incremental scroll downward through replies (never resets to top!)
                wv.evaluateJavascript(XWebScripts.LOAD_MORE_REPLIES_SCRIPT, null)
                scheduleDomScrapes(wv)
                mainHandler.postDelayed({
                    _status.update {
                        it.copy(
                            isLoading = false,
                            lastSyncMessage = "Loaded ${_detailTweets.value.size} posts in thread"
                        )
                    }
                }, 3000L)
            }
        }
    }

    /**
     * Passive Chromium network-layer observer for X's GraphQL requests.
     *
     * IMPORTANT: Always returns null so Chromium executes every GraphQL call with its own
     * genuine BoringSSL TLS stack, cookies, CORS, and x-client-transaction-id header (never
     * replacing the response with a separate OkHttp call that X/Cloudflare can reject or strip).
     * Actual response bodies are captured by document-start fetch/XHR/Response hooks and DOM.
     */
    private fun interceptGraphQlGetRequest(request: WebResourceRequest): WebResourceResponse? {
        val url = request.url?.toString() ?: return null
        val host = request.url.host.orEmpty().lowercase()
        if (!host.endsWith("x.com") && !host.endsWith("twitter.com")) return null

        val opName = graphQlOpRegex.find(url)?.groupValues?.getOrNull(1)
            ?: when {
                url.contains("/2/timeline/conversation/") -> "TweetDetail"
                url.contains("/_serverFn") -> "ServerFn"
                url.contains("/graphql") -> "RelayGQL"
                else -> return null
            }
        val opLower = opName.lowercase()
        val isNoisy = opLower.contains("grok") ||
            opLower.contains("badge") ||
            opLower.contains("education") ||
            opLower.contains("sidebar") ||
            opLower.contains("impression") ||
            opLower.contains("viewer")
        val isTrackedOp = interceptableGetOps.any { it.equals(opName, ignoreCase = true) } ||
            opLower.contains("tweetdetail") ||
            opLower.contains("postdetail") ||
            opLower.contains("statusdetail") ||
            opLower.contains("hometimeline") ||
            opLower.contains("homelatest") ||
            opLower.contains("conversation") ||
            opLower.contains("reply") ||
            opLower.contains("replies") ||
            opLower.contains("serverfn") ||
            opLower.contains("relaygql") ||
            (activeDetailTweetId != null && !isNoisy)
        if (isTrackedOp) {
            nativeInterceptHits.incrementAndGet()
            val isDetailOp = opLower.contains("tweetdetail") ||
                opLower.contains("postdetail") ||
                opLower.contains("statusdetail") ||
                opLower.contains("conversation") ||
                opLower.contains("reply") ||
                opLower.contains("serverfn") ||
                opLower.contains("relaygql") ||
                (activeDetailTweetId != null && !isNoisy)
            if (isDetailOp || lastNetTrace.isBlank()) {
                lastNetTrace = "${opName.take(12)}:${request.method}"
            }
        }
        return null
    }

    private fun processGraphQlPayload(opName: String, body: String, fromNativeNet: Boolean = false) {
        scope.launch {
            val lower = opName.lowercase()
            val curUrl = _status.value.currentUrl
            val detailId = activeDetailTweetId
            val isExplicitHome = lower.contains("hometimeline") ||
                lower.contains("homelatest") ||
                lower.contains("following")
            val isExplicitSearch = lower.contains("search")
            val isExplicitProfile = lower.contains("usertweets") ||
                lower.contains("usermedia") ||
                lower.contains("likes")
            val isExplicitDetailOp = lower.contains("tweetdetail") ||
                lower.contains("conversation") ||
                lower.contains("tweetresultbyrestid")
            val isOnActiveDetailUrl = detailId != null && curUrl.contains("/status/$detailId")
            val isDetail = !isExplicitHome && !isExplicitSearch && !isExplicitProfile && (
                isExplicitDetailOp || isOnActiveDetailUrl
                )
            val isSearch = !isDetail && (isExplicitSearch || curUrl.contains("/search"))
            val isUserProfile = !isDetail && !isSearch && (
                isExplicitProfile ||
                    activeProfileHandle != null
                )
            val isHomeTimeline = !isSearch && !isDetail && !isUserProfile

            val parsed = XGraphQlParser.parseTweetsFromGraphQl(
                rawJson = body,
                hidePromoted = hidePromotedPosts,
                primaryEntryOnlyForModules = isHomeTimeline && hideInlineRepliesInFeed
            )
            if (parsed.isEmpty()) return@launch
            val shouldReset = XGraphQlParser.hasClearCacheInstruction(body) && !isPaginatingHome
            XGraphQlParser.extractBottomCursor(body)?.let { c ->
                val cursorKey = when {
                    lower.contains("homelatest") -> "HomeLatestTimeline"
                    lower.contains("hometimeline") -> "HomeTimeline"
                    isDetail -> "TweetDetail"
                    else -> opName
                }
                timelineCursors[cursorKey] = c
            }

            when {
                isSearch -> {
                    _searchTweets.update { existing -> mergeTweets(existing, parsed) }
                    _status.update {
                        it.copy(
                            isLoading = false,
                            lastSyncMessage = "Found ${_searchTweets.value.size} search results"
                        )
                    }
                }

                isDetail -> {
                    if (detailId != null) {
                        // Only accept detail payloads that actually match the active detail URL or contain the active tweet/thread
                        val matchesThread = isOnActiveDetailUrl ||
                            parsed.any {
                                it.id == detailId ||
                                    it.inReplyToTweetId == detailId ||
                                    it.conversationId == detailId
                            }
                        if (!matchesThread) return@launch
                    }
                    if (parsed.size > 1) detailNetworkRepliesReceived = true
                    _detailTweets.update { existing -> mergeTweets(existing, parsed) }
                    _status.update {
                        it.copy(
                            isLoading = false,
                            lastSyncMessage = "Loaded ${_detailTweets.value.size} posts in thread"
                        )
                    }
                }

                isUserProfile -> {
                    val isLikes = lower.contains("likes") || activeProfileSection == "likes" || curUrl.endsWith("/likes")
                    val isReplies = lower.contains("andreplies") || activeProfileSection == "replies" || curUrl.endsWith("/with_replies")
                    val target = when {
                        isLikes -> _profileLikes
                        isReplies -> _profileReplies
                        else -> _profileTweets
                    }
                    target.update { existing ->
                        if (shouldReset) parsed else mergeTweets(existing, parsed)
                    }
                    _status.update {
                        it.copy(
                            isLoading = false,
                            lastSyncMessage = "Loaded ${target.value.size} profile posts"
                        )
                    }
                }

                lower.contains("homelatest") || lower.contains("following") -> {
                    hasGraphQlFollowing = true
                    _followingTweets.update { existing ->
                        if (shouldReset) parsed else mergeTweets(existing, parsed)
                    }
                    if (!isHomeStartupKickInProgress) {
                        _status.update {
                            it.copy(
                                isLoading = false,
                                lastSyncMessage = "Synced ${_followingTweets.value.size} Following posts"
                            )
                        }
                    }
                }

                lower.contains("hometimeline") || lower == "resttimeline" || lower == "relaygraphql" || lower == "serverfn" -> {
                    hasGraphQlForYou = true
                    _forYouTweets.update { existing ->
                        if (shouldReset) parsed else mergeTweets(existing, parsed)
                    }
                    _status.update {
                        it.copy(
                            isLoading = false,
                            lastSyncMessage = "Synced ${_forYouTweets.value.size} For you posts"
                        )
                    }
                }
            }
        }
    }

    fun applyFxHydrationToFeed(hydrated: Tweet) {
        scope.launch {
            fun patchList(list: List<Tweet>): List<Tweet> {
                var changed = false
                val next = list.map { t ->
                    if (t.id != hydrated.id) t
                    else {
                        changed = true
                        t.copy(
                            likeCount = maxOf(t.likeCount, hydrated.likeCount),
                            retweetCount = maxOf(t.retweetCount, hydrated.retweetCount),
                            replyCount = maxOf(t.replyCount, hydrated.replyCount),
                            quoteCount = maxOf(t.quoteCount, hydrated.quoteCount),
                            viewCount = t.viewCount ?: hydrated.viewCount,
                            lang = t.lang.ifBlank { hydrated.lang },
                            media = if (t.media.isEmpty() && hydrated.media.isNotEmpty()) hydrated.media else t.media,
                            quotedTweet = t.quotedTweet ?: hydrated.quotedTweet,
                            replyingTo = t.replyingTo ?: hydrated.replyingTo,
                            inReplyToTweetId = t.inReplyToTweetId ?: hydrated.inReplyToTweetId,
                            conversationId = t.conversationId ?: hydrated.conversationId
                        )
                    }
                }
                return if (changed) next else list
            }
            _forYouTweets.update(::patchList)
            _followingTweets.update(::patchList)
            _profileTweets.update(::patchList)
            _profileReplies.update(::patchList)
            _profileLikes.update(::patchList)
            _searchTweets.update(::patchList)
        }
    }

    fun loadUserProfile(handle: String, fallbackAuthor: TweetAuthor? = null, section: String = "posts") {
        val cleanHandle = handle.trim().removePrefix("@")
        if (cleanHandle.isBlank()) return
        val changingUser = !cleanHandle.equals(activeProfileHandle, ignoreCase = true)
        activeProfileHandle = cleanHandle
        activeProfileSection = section
        activeDetailTweetId = null
        if (changingUser) {
            _profileTweets.value = emptyList()
            _profileReplies.value = emptyList()
            _profileLikes.value = emptyList()
            _viewedProfile.value = UserProfile(
                id = fallbackAuthor?.id.orEmpty(),
                name = fallbackAuthor?.name?.ifBlank { cleanHandle } ?: cleanHandle,
                handle = cleanHandle,
                avatarUrl = fallbackAuthor?.avatarUrl.orEmpty(),
                isVerified = fallbackAuthor?.isVerified == true
            )
        }
        val url = when (section) {
            "replies" -> "https://x.com/$cleanHandle/with_replies"
            "likes" -> "https://x.com/$cleanHandle/likes"
            else -> "https://x.com/$cleanHandle"
        }
        mainHandler.post {
            val wv = getOrCreateWebView()
            _status.update { it.copy(isLoading = true, lastSyncMessage = "Loading @$cleanHandle ($section)…") }
            wv.loadUrl(url)
        }
    }

    fun deleteTweet(tweetId: String) {
        // Optimistically remove immediately from all timelines
        removeTweetLocally(tweetId)
        mainHandler.post {
            getOrCreateWebView().evaluateJavascript(
                XWebScripts.deleteTweetScript(tweetId),
                null
            )
        }
    }

    private fun removeTweetLocally(tweetId: String) {
        _forYouTweets.update { it.filterNot { t -> t.id == tweetId } }
        _followingTweets.update { it.filterNot { t -> t.id == tweetId } }
        _profileTweets.update { it.filterNot { t -> t.id == tweetId } }
        _profileReplies.update { it.filterNot { t -> t.id == tweetId } }
        _profileLikes.update { it.filterNot { t -> t.id == tweetId } }
        _searchTweets.update { it.filterNot { t -> t.id == tweetId } }
        _detailTweets.update { it.filterNot { t -> t.id == tweetId } }
    }

    fun loadMoreProfileTweets() {
        mainHandler.post {
            val wv = getOrCreateWebView()
            _status.update { it.copy(isLoading = true, lastSyncMessage = "Loading more posts…") }
            wv.evaluateJavascript(XWebScripts.SCROLL_FEED_SCRIPT, null)
            scheduleProfileScrapes(wv)
            mainHandler.postDelayed({
                _status.update { it.copy(isLoading = false) }
            }, 2200L)
        }
    }

    fun toggleFollowOnCurrentProfile() {
        mainHandler.post {
            getOrCreateWebView().evaluateJavascript(XWebScripts.TOGGLE_FOLLOW_ON_PROFILE_SCRIPT, null)
        }
    }

    fun clearViewedProfile() {
        activeProfileHandle = null
        activeProfileSection = "posts"
        _viewedProfile.value = null
        _profileTweets.value = emptyList()
        _profileReplies.value = emptyList()
        _profileLikes.value = emptyList()
    }

    fun toggleLike(tweetId: String, currentlyLiked: Boolean) {
        mainHandler.post {
            getOrCreateWebView().evaluateJavascript(
                XWebScripts.toggleLikeScript(tweetId, currentlyLiked),
                null
            )
        }
    }

    fun toggleRetweet(tweetId: String, currentlyRetweeted: Boolean, statusUrl: String = "") {
        if (currentlyRetweeted && statusUrl.isNotBlank()) {
            pendingUnretweetStatusUrl = statusUrl
        }
        mainHandler.post {
            getOrCreateWebView().evaluateJavascript(
                XWebScripts.toggleRetweetScript(tweetId, currentlyRetweeted),
                null
            )
        }
    }

    fun publishTweet(text: String, quoteUrl: String? = null, replyToId: String? = null) {
        pendingIntentCompose = PendingCompose(text, quoteUrl, replyToId)
        mainHandler.post {
            getOrCreateWebView().evaluateJavascript(
                XWebScripts.createTweetScript(text, quoteUrl, replyToId),
                null
            )
        }
    }

    private fun launchComposeIntentFallback(compose: PendingCompose) {
        val uriBuilder = Uri.parse("https://x.com/intent/tweet").buildUpon()
            .appendQueryParameter("text", compose.text)
        if (!compose.quoteUrl.isNullOrBlank()) {
            uriBuilder.appendQueryParameter("url", compose.quoteUrl)
        }
        if (!compose.replyToId.isNullOrBlank()) {
            uriBuilder.appendQueryParameter("in_reply_to", compose.replyToId)
        }
        mainHandler.post {
            getOrCreateWebView().loadUrl(uriBuilder.build().toString())
        }
    }

    fun goBackInWebView(): Boolean {
        val wv = webView ?: return false
        return if (wv.canGoBack()) {
            wv.goBack()
            true
        } else {
            false
        }
    }

    fun reloadWebView() {
        mainHandler.post {
            webView?.reload()
        }
    }

    fun clearWebCacheAndResync() {
        mainHandler.post {
            _forYouTweets.value = emptyList()
            _followingTweets.value = emptyList()
            _searchTweets.value = emptyList()
            _detailTweets.value = emptyList()
            _profileTweets.value = emptyList()
            _viewedProfile.value = null
            _currentUserProfile.value = null
            activeDetailTweetId = null
            activeProfileHandle = null
            pendingOwnProfileResolve = false
            pendingUnretweetStatusUrl = null
            hasGraphQlForYou = false
            hasGraphQlFollowing = false
            homeStartupKickDone = false
            isHomeStartupKickInProgress = false
            isPaginatingHome = false
            timelineCursors.clear()
            capturedReqMeta.clear()
            webView?.clearCache(true)
            loadHome(forceReload = true)
        }
    }

    fun signOut() {
        mainHandler.post {
            CookieManager.getInstance().removeAllCookies(null)
            CookieManager.getInstance().flush()
            webView?.clearCache(true)
            webView?.clearHistory()
            _forYouTweets.value = emptyList()
            _followingTweets.value = emptyList()
            _searchTweets.value = emptyList()
            _detailTweets.value = emptyList()
            _profileTweets.value = emptyList()
            _viewedProfile.value = null
            _currentUserProfile.value = null
            activeDetailTweetId = null
            activeProfileHandle = null
            pendingOwnProfileResolve = false
            pendingUnretweetStatusUrl = null
            hasGraphQlForYou = false
            hasGraphQlFollowing = false
            homeStartupKickDone = false
            isHomeStartupKickInProgress = false
            isPaginatingHome = false
            timelineCursors.clear()
            capturedReqMeta.clear()
            _status.value = BackendStatus(
                isSignedIn = false,
                isDemoMode = false,
                lastSyncMessage = "Signed out"
            )
        }
    }

    fun getCookieHeaderForUrl(url: String): String {
        return CookieManager.getInstance().getCookie(url).orEmpty()
    }

    private inner class JsBridge {
        @JavascriptInterface
        fun onUrlChanged(newUrl: String) {
            mainHandler.post {
                if (newUrl.isNotBlank()) {
                    _status.update { it.copy(currentUrl = newUrl) }
                    checkAuthCookies(newUrl)
                }
            }
        }

        @JavascriptInterface
        fun onCurrentUserProfile(jsonPayload: String) {
            scope.launch {
                val parsed = XGraphQlParser.parseCurrentUserProfileJson(jsonPayload) ?: return@launch
                _currentUserProfile.update { prev ->
                    if (prev == null) parsed
                    else prev.copy(
                        id = parsed.id.ifBlank { prev.id },
                        name = parsed.name.ifBlank { prev.name },
                        handle = parsed.handle.ifBlank { prev.handle },
                        email = parsed.email.ifBlank { prev.email },
                        avatarUrl = parsed.avatarUrl.ifBlank { prev.avatarUrl },
                        bio = parsed.bio.ifBlank { prev.bio },
                        followersCount = parsed.followersCount ?: prev.followersCount,
                        followingCount = parsed.followingCount ?: prev.followingCount,
                        postsCount = parsed.postsCount ?: prev.postsCount,
                        language = parsed.language.ifBlank { prev.language },
                        isProtected = parsed.isProtected,
                        isVerified = parsed.isVerified || prev.isVerified,
                        joinedDate = parsed.joinedDate.ifBlank { prev.joinedDate }
                    )
                }
                if (parsed.handle.isNotBlank()) {
                    _status.update { it.copy(activeUserHandle = parsed.handle) }
                }
            }
        }

        @JavascriptInterface
        fun onAccountPayload(opName: String, body: String) {
            scope.launch {
                val lower = opName.lowercase()
                when {
                    lower == "accountsettings" -> {
                        val parsed = XGraphQlParser.parseAccountSettingsJson(body)
                        if (parsed != null) {
                            mergeCurrentUser(parsed)
                        }
                    }

                    lower == "emailphoneinfo" -> {
                        val email = XGraphQlParser.parseEmailPhoneInfoJson(body)
                        if (email.isNotBlank()) {
                            _currentUserProfile.update { prev ->
                                (prev ?: CurrentUserProfile()).copy(email = email)
                            }
                        }
                    }

                    lower.contains("viewer") -> {
                        val prof = XGraphQlParser.parseUserProfileFromGraphQl(body)
                        if (prof != null) {
                            mergeCurrentUser(
                                CurrentUserProfile(
                                    id = prof.id,
                                    name = prof.name,
                                    handle = prof.handle,
                                    avatarUrl = prof.avatarUrl,
                                    bio = prof.bio,
                                    followersCount = prof.followersCount,
                                    followingCount = prof.followingCount,
                                    postsCount = prof.postsCount,
                                    isProtected = prof.isProtected,
                                    isVerified = prof.isVerified,
                                    joinedDate = prof.joinedDate
                                )
                            )
                        }
                    }

                    else -> {
                        fetchCurrentUserProfile()
                    }
                }
            }
        }

        @JavascriptInterface
        fun onProfilePayload(opName: String, body: String) {
            scope.launch {
                val parsed = XGraphQlParser.parseUserProfileFromGraphQl(body) ?: return@launch
                val expected = activeProfileHandle
                if (expected != null && parsed.handle.equals(expected, ignoreCase = true)) {
                    _viewedProfile.value = parsed
                }
            }
        }

        @JavascriptInterface
        fun onDomProfile(jsonPayload: String) {
            scope.launch {
                val parsed = XGraphQlParser.parseDomProfileJson(jsonPayload) ?: return@launch
                val expected = activeProfileHandle
                if (expected != null && parsed.handle.equals(expected, ignoreCase = true)) {
                    _viewedProfile.update { prev ->
                        if (prev == null) parsed
                        else prev.copy(
                            name = prev.name.ifBlank { parsed.name },
                            avatarUrl = prev.avatarUrl.ifBlank { parsed.avatarUrl },
                            bannerUrl = prev.bannerUrl.ifBlank { parsed.bannerUrl },
                            bio = prev.bio.ifBlank { parsed.bio },
                            location = prev.location.ifBlank { parsed.location },
                            website = prev.website.ifBlank { parsed.website },
                            joinedDate = prev.joinedDate.ifBlank { parsed.joinedDate },
                            followersCount = prev.followersCount ?: parsed.followersCount,
                            followingCount = prev.followingCount ?: parsed.followingCount,
                            isVerified = prev.isVerified || parsed.isVerified,
                            isFollowing = parsed.isFollowing
                        )
                    }
                }
            }
        }

        @JavascriptInterface
        fun onGraphQlRequestMeta(opName: String, metaJson: String) {
            val obj = runCatching { JSONObject(metaJson) }.getOrNull() ?: return
            val queryId = obj.optString("queryId")
            if (opName.isBlank() || queryId.isBlank()) return
            val existing = capturedReqMeta[opName]
            val incomingFeatures = obj.optString("features")
            val incomingFieldToggles = obj.optString("fieldToggles")
            capturedReqMeta[opName] = GraphQlReqMeta(
                opName = opName,
                queryId = queryId,
                baseUrl = obj.optString("baseUrl").ifBlank { existing?.baseUrl ?: "https://x.com/i/api/graphql" },
                method = obj.optString("method").ifBlank { existing?.method ?: "GET" },
                features = incomingFeatures.ifBlank { existing?.features.orEmpty() },
                fieldToggles = incomingFieldToggles.ifBlank { existing?.fieldToggles.orEmpty() }
            )
        }

        @JavascriptInterface
        fun onTimelineCursor(opName: String, cursor: String) {
            if (opName.isBlank() || cursor.isBlank()) return
            val key = when {
                opName.contains("HomeLatest", ignoreCase = true) -> "HomeLatestTimeline"
                opName.contains("HomeTimeline", ignoreCase = true) -> "HomeTimeline"
                opName.contains("TweetDetail", ignoreCase = true) -> "TweetDetail"
                else -> opName
            }
            timelineCursors[key] = cursor
        }

        @JavascriptInterface
        fun onDetailFetchResult(tweetId: String, ok: Boolean, status: Int) {
            if (!ok && activeDetailTweetId == tweetId && !detailUrlFallbackTriggered) {
                val url = activeDetailTweetUrl
                if (url.isNotBlank()) {
                    triggerDetailUrlFallback(tweetId, url)
                }
            }
        }

        @JavascriptInterface
        fun onPaginationResult(opName: String, ok: Boolean, status: Int) {
            if (!ok) {
                mainHandler.post {
                    val wv = getOrCreateWebView()
                    wv.evaluateJavascript(XWebScripts.SCROLL_FEED_SCRIPT, null)
                    scheduleDomScrapes(wv)
                }
            }
        }

        @JavascriptInterface
        fun onDetailTrace(trace: String) {
            if (trace.isNotBlank()) {
                val lower = trace.lowercase()
                val isNoisy = lower.contains("grok") || lower.contains("education") || lower.contains("badge")
                if (isNoisy && lastDetailTrace.isNotBlank()) return
                val isHighPriority = lower.contains("tweetdetail") ||
                    lower.contains("postdetail") ||
                    lower.contains("conversation") ||
                    lower.contains("serverfn") ||
                    lower.contains("relay") ||
                    lower.contains(":thr") ||
                    lower.contains(":tw") ||
                    lower.contains(":http")
                val existingHighPriority = lastDetailTrace.contains("TweetDetail", ignoreCase = true) ||
                    lastDetailTrace.contains(":thr") ||
                    lastDetailTrace.contains(":tw")
                if (isHighPriority || !existingHighPriority) {
                    lastDetailTrace = trace.take(44)
                }
            }
        }

        @JavascriptInterface
        fun onDomDebug(info: String) {
            if (info.isNotBlank()) {
                lastDomDebug = info.take(48)
            }
        }

        @JavascriptInterface
        fun onGraphQlPayload(opName: String, body: String) {
            jsGqlHits.incrementAndGet()
            processGraphQlPayload(opName, body, fromNativeNet = false)
        }

        @JavascriptInterface
        fun onDomTweets(detectedTab: String, jsonArrayString: String) {
            onDomTweets(detectedTab, jsonArrayString, "")
        }

        @JavascriptInterface
        fun onDomTweets(detectedTab: String, jsonArrayString: String, pageUrl: String) {
            domScrapeHits.incrementAndGet()
            scope.launch {
                val parsed = XGraphQlParser.parseDomFallbackTweets(jsonArrayString)
                if (parsed.isEmpty()) return@launch
                val url = pageUrl.ifBlank { _status.value.currentUrl }
                val detailId = activeDetailTweetId
                // STRICT: Only route DOM scrapes to TweetDetail when WebView is actually on that exact /status/<id> URL
                // (never leak Home feed posts into _detailTweets before navigation completes!)
                val matchesActiveDetail = detailId != null && url.contains("/status/$detailId")
                when {
                    url.contains("/search") && !matchesActiveDetail -> {
                        _searchTweets.update { existing -> mergeDomFallback(existing, parsed) }
                        _status.update {
                            it.copy(isLoading = false, lastSyncMessage = "Loaded ${_searchTweets.value.size} search posts")
                        }
                    }
                    matchesActiveDetail -> {
                        if (parsed.size > 1) detailNetworkRepliesReceived = true
                        _detailTweets.update { existing -> mergeDomFallback(existing, parsed) }
                        _status.update {
                            it.copy(
                                isLoading = false,
                                lastSyncMessage = "Loaded ${_detailTweets.value.size} posts in thread"
                            )
                        }
                    }
                    activeProfileHandle != null && url.contains("/${activeProfileHandle}", ignoreCase = true) -> {
                        val target = when {
                            url.endsWith("/likes") || activeProfileSection == "likes" -> _profileLikes
                            url.endsWith("/with_replies") || activeProfileSection == "replies" -> _profileReplies
                            else -> _profileTweets
                        }
                        target.update { existing -> mergeDomFallback(existing, parsed) }
                        _status.update {
                            it.copy(isLoading = false, lastSyncMessage = "Loaded ${parsed.size} profile posts")
                        }
                    }
                    else -> {
                        val targetTab = when (detectedTab) {
                            "following" -> FeedTab.FOLLOWING
                            "for_you" -> FeedTab.FOR_YOU
                            else -> activeFeedTab
                        }
                        val targetFlow = if (targetTab == FeedTab.FOLLOWING) {
                            _followingTweets
                        } else {
                            _forYouTweets
                        }
                        val graphQlLoaded = if (targetTab == FeedTab.FOLLOWING) hasGraphQlFollowing else hasGraphQlForYou
                        if (!graphQlLoaded || isPaginatingHome) {
                            targetFlow.update { existing -> mergeDomFallback(existing, parsed) }
                            _status.update {
                                it.copy(
                                    isLoading = false,
                                    lastSyncMessage = "Synced ${targetFlow.value.size} ${targetTab.label} posts"
                                )
                            }
                        } else {
                            // Even when GraphQL populated the feed, backfill any missing media/quotes from DOM
                            targetFlow.update { existing -> enrichExistingFromDom(existing, parsed) }
                        }
                    }
                }
            }
        }

        @JavascriptInterface
        fun onOpCountChanged(count: Int) {
            _status.update { it.copy(capturedGraphQlOps = count) }
        }

        @JavascriptInterface
        fun onProfileDetected(handle: String) {
            if (handle.isNotBlank()) {
                _status.update { it.copy(activeUserHandle = handle) }
            }
        }

        @JavascriptInterface
        fun onActionResult(jsonPayload: String) {
            val obj = runCatching { JSONObject(jsonPayload) }.getOrNull() ?: return
            val action = obj.optString("action")
            val ok = obj.optBoolean("ok", false)
            val method = obj.optString("method")
            val error = obj.optString("error")

            when (action) {
                "like" -> {
                    val tweetId = obj.optString("tweetId")
                    val liked = obj.optBoolean("liked")
                    if (!ok && tweetId.isNotBlank()) {
                        _events.tryEmit(BackendEvent.LikeReverted(tweetId, !liked))
                        _events.tryEmit(
                            BackendEvent.ActionFeedback(
                                message = "Could not sync like ($error)",
                                isError = true
                            )
                        )
                    }
                }

                "retweet" -> {
                    val tweetId = obj.optString("tweetId")
                    val retweeted = obj.optBoolean("retweeted")
                    if (!ok && method == "needs_retweet_intent" && tweetId.isNotBlank()) {
                        pendingIntentRetweetId = tweetId
                        mainHandler.post {
                            getOrCreateWebView().loadUrl("https://x.com/intent/retweet?tweet_id=${Uri.encode(tweetId)}")
                        }
                    } else if (!ok && method == "needs_unretweet_status" && tweetId.isNotBlank()) {
                        pendingUnretweetStatusId = tweetId
                        val targetUrl = pendingUnretweetStatusUrl
                            ?.takeIf { it.contains("/status/$tweetId") }
                            ?: "https://x.com/i/status/${Uri.encode(tweetId)}"
                        pendingUnretweetStatusUrl = null
                        mainHandler.post {
                            getOrCreateWebView().loadUrl(targetUrl)
                        }
                    } else if (!ok && tweetId.isNotBlank()) {
                        _events.tryEmit(BackendEvent.RetweetReverted(tweetId, !retweeted))
                        _events.tryEmit(
                            BackendEvent.ActionFeedback(
                                message = "Could not sync repost ($error)",
                                isError = true
                            )
                        )
                    }
                }

                "unretweet_status" -> {
                    if (ok) {
                        _events.tryEmit(BackendEvent.ActionFeedback("Repost removed"))
                    } else {
                        _events.tryEmit(
                            BackendEvent.ActionFeedback(
                                message = "Could not undo repost ($error)",
                                isError = true
                            )
                        )
                    }
                }

                "delete" -> {
                    val tweetId = obj.optString("tweetId")
                    if (ok) {
                        _events.tryEmit(BackendEvent.ActionFeedback("Post deleted"))
                    } else if (method == "needs_delete_status" && tweetId.isNotBlank()) {
                        pendingDeleteStatusId = tweetId
                        mainHandler.post {
                            getOrCreateWebView().loadUrl("https://x.com/i/status/${Uri.encode(tweetId)}")
                        }
                    } else {
                        _events.tryEmit(BackendEvent.ActionFeedback("Could not delete post ($error)", isError = true))
                    }
                }

                "delete_status" -> {
                    if (ok) {
                        _events.tryEmit(BackendEvent.ActionFeedback("Post deleted"))
                    } else {
                        _events.tryEmit(BackendEvent.ActionFeedback("Open X Web to delete this post", isError = true))
                    }
                }

                "retweet_intent" -> {
                    if (ok) {
                        _events.tryEmit(BackendEvent.ActionFeedback("Reposted!"))
                        if (activeDetailTweetId == null && activeProfileHandle == null) {
                            mainHandler.postDelayed({ loadHome(forceReload = false) }, 1200L)
                        }
                    } else {
                        _events.tryEmit(
                            BackendEvent.ActionFeedback(
                                message = "Could not sync repost ($error)",
                                isError = true
                            )
                        )
                    }
                }

                "quote", "reply", "post" -> {
                    if (ok) {
                        pendingIntentCompose = null
                        val label = when (action) {
                            "quote" -> "Quote posted to X!"
                            "reply" -> "Reply posted to X!"
                            else -> "Post published to X!"
                        }
                        _events.tryEmit(BackendEvent.ActionFeedback(label))
                    } else if (method == "needs_intent_fallback") {
                        val pending = pendingIntentCompose
                        if (pending != null) {
                            launchComposeIntentFallback(pending)
                        }
                    } else {
                        pendingIntentCompose = null
                        _events.tryEmit(
                            BackendEvent.ActionFeedback(
                                message = "Post failed: $error",
                                isError = true
                            )
                        )
                    }
                }

                "compose_intent" -> {
                    if (ok) {
                        _events.tryEmit(BackendEvent.ActionFeedback("Posted via X web composer!"))
                        mainHandler.postDelayed({ loadHome(forceReload = true) }, 1600L)
                    } else {
                        _events.tryEmit(
                            BackendEvent.ActionFeedback(
                                message = error.ifBlank { "Open Web Backend tab to finish posting" },
                                isError = true
                            )
                        )
                    }
                }

                "follow" -> {
                    if (ok) {
                        val following = obj.optBoolean("following", false)
                        _viewedProfile.update { it?.copy(isFollowing = following) }
                        _events.tryEmit(
                            BackendEvent.ActionFeedback(if (following) "Following" else "Unfollowed")
                        )
                    } else {
                        _events.tryEmit(
                            BackendEvent.ActionFeedback(
                                message = error.ifBlank { "Could not toggle follow" },
                                isError = true
                            )
                        )
                    }
                }
            }
        }
    }

    private fun mergeCurrentUser(incoming: CurrentUserProfile) {
        _currentUserProfile.update { prev ->
            if (prev == null) incoming
            else prev.copy(
                id = incoming.id.ifBlank { prev.id },
                name = incoming.name.ifBlank { prev.name },
                handle = incoming.handle.ifBlank { prev.handle },
                email = incoming.email.ifBlank { prev.email },
                avatarUrl = incoming.avatarUrl.ifBlank { prev.avatarUrl },
                bio = incoming.bio.ifBlank { prev.bio },
                followersCount = incoming.followersCount ?: prev.followersCount,
                followingCount = incoming.followingCount ?: prev.followingCount,
                postsCount = incoming.postsCount ?: prev.postsCount,
                language = incoming.language.ifBlank { prev.language },
                isProtected = incoming.isProtected || prev.isProtected,
                isVerified = incoming.isVerified || prev.isVerified,
                joinedDate = incoming.joinedDate.ifBlank { prev.joinedDate }
            )
        }
        if (incoming.handle.isNotBlank()) {
            _status.update { it.copy(activeUserHandle = incoming.handle) }
        }
    }

    private fun mergeTweets(existing: List<Tweet>, incoming: List<Tweet>): List<Tweet> {
        val map = LinkedHashMap<String, Tweet>()
        for (t in existing) {
            map[t.id] = t
        }
        for (t in incoming) {
            val prev = map[t.id]
            map[t.id] = if (prev != null) {
                t.copy(
                    media = if (prev.media.size > t.media.size) prev.media else t.media,
                    quotedTweet = t.quotedTweet ?: prev.quotedTweet,
                    inReplyToTweetId = t.inReplyToTweetId ?: prev.inReplyToTweetId,
                    conversationId = t.conversationId ?: prev.conversationId,
                    replyingTo = t.replyingTo ?: prev.replyingTo,
                    likeCount = maxOf(prev.likeCount, t.likeCount),
                    retweetCount = maxOf(prev.retweetCount, t.retweetCount),
                    replyCount = maxOf(prev.replyCount, t.replyCount),
                    quoteCount = maxOf(prev.quoteCount, t.quoteCount),
                    viewCount = t.viewCount ?: prev.viewCount
                )
            } else {
                t
            }
        }
        return map.values.toList()
    }

    private fun mergeDetailWithChain(
        existing: List<Tweet>,
        fxChain: List<Tweet>,
        focalId: String
    ): List<Tweet> {
        val existingById = existing.associateBy { it.id }
        val map = LinkedHashMap<String, Tweet>()
        // Put parent chain tweets FIRST so chronological ancestor order is preserved
        for (fx in fxChain) {
            val prev = existingById[fx.id]
            map[fx.id] = if (prev != null) {
                prev.copy(
                    text = if (fx.text.length > prev.text.length) fx.text else prev.text,
                    lang = prev.lang.ifBlank { fx.lang },
                    likeCount = maxOf(prev.likeCount, fx.likeCount),
                    retweetCount = maxOf(prev.retweetCount, fx.retweetCount),
                    replyCount = maxOf(prev.replyCount, fx.replyCount),
                    quoteCount = maxOf(prev.quoteCount, fx.quoteCount),
                    viewCount = prev.viewCount ?: fx.viewCount,
                    media = if (prev.media.isEmpty() && fx.media.isNotEmpty()) fx.media else prev.media,
                    quotedTweet = prev.quotedTweet ?: fx.quotedTweet,
                    replyingTo = prev.replyingTo ?: fx.replyingTo,
                    inReplyToTweetId = prev.inReplyToTweetId ?: fx.inReplyToTweetId,
                    conversationId = prev.conversationId ?: fx.conversationId
                )
            } else {
                fx
            }
        }
        for (t in existing) {
            if (!map.containsKey(t.id)) {
                map[t.id] = t
            }
        }
        // Keep focal tweet present even if fxChain somehow differed
        if (!map.containsKey(focalId) && existingById.containsKey(focalId)) {
            map[focalId] = existingById.getValue(focalId)
        }
        return map.values.toList()
    }

    private fun mergeDomFallback(existing: List<Tweet>, domTweets: List<Tweet>): List<Tweet> {
        val map = LinkedHashMap<String, Tweet>()
        for (t in existing) {
            map[t.id] = t
        }
        for (t in domTweets) {
            val prev = map[t.id]
            if (prev == null) {
                map[t.id] = t
            } else {
                map[t.id] = prev.copy(
                    media = if (prev.media.isEmpty() && t.media.isNotEmpty()) t.media else prev.media,
                    quotedTweet = prev.quotedTweet ?: t.quotedTweet,
                    replyingTo = prev.replyingTo ?: t.replyingTo,
                    inReplyToTweetId = prev.inReplyToTweetId ?: t.inReplyToTweetId,
                    conversationId = prev.conversationId ?: t.conversationId,
                    lang = prev.lang.ifBlank { t.lang },
                    likeCount = maxOf(prev.likeCount, t.likeCount),
                    retweetCount = maxOf(prev.retweetCount, t.retweetCount),
                    replyCount = maxOf(prev.replyCount, t.replyCount),
                    quoteCount = maxOf(prev.quoteCount, t.quoteCount),
                    viewCount = prev.viewCount ?: t.viewCount
                )
            }
        }
        return map.values.toList()
    }

    private fun enrichExistingFromDom(existing: List<Tweet>, domTweets: List<Tweet>): List<Tweet> {
        if (existing.isEmpty()) return existing
        val domById = domTweets.associateBy { it.id }
        var changed = false
        val updated = existing.map { t ->
            val d = domById[t.id] ?: return@map t
            val nextMedia = if (t.media.isEmpty() && d.media.isNotEmpty()) d.media else t.media
            val nextQuote = t.quotedTweet ?: d.quotedTweet
            val nextLikes = maxOf(t.likeCount, d.likeCount)
            val nextReplies = maxOf(t.replyCount, d.replyCount)
            val nextRts = maxOf(t.retweetCount, d.retweetCount)
            val nextParent = t.inReplyToTweetId ?: d.inReplyToTweetId
            val nextConv = t.conversationId ?: d.conversationId
            if (nextMedia !== t.media || nextQuote !== t.quotedTweet ||
                nextLikes != t.likeCount || nextReplies != t.replyCount ||
                nextRts != t.retweetCount || nextParent != t.inReplyToTweetId || nextConv != t.conversationId
            ) {
                changed = true
                t.copy(
                    media = nextMedia,
                    quotedTweet = nextQuote,
                    likeCount = nextLikes,
                    replyCount = nextReplies,
                    retweetCount = nextRts,
                    inReplyToTweetId = nextParent,
                    conversationId = nextConv
                )
            } else {
                t
            }
        }
        return if (changed) updated else existing
    }
}
