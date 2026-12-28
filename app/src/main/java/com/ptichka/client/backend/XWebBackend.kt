package com.ptichka.client.backend

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import com.ptichka.client.data.XGraphQlParser
import com.ptichka.client.model.BackendStatus
import com.ptichka.client.model.FeedTab
import com.ptichka.client.model.Tweet
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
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
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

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

    private val _events = MutableSharedFlow<BackendEvent>(extraBufferCapacity = 32)
    val events: SharedFlow<BackendEvent> = _events.asSharedFlow()

    private var webView: WebView? = null
    private var pendingIntentCompose: PendingCompose? = null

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

            // CRITICAL: Inject fetch/XHR/MutationObserver hooks BEFORE any x.com JS runs
            if (WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) {
                runCatching {
                    WebViewCompat.addDocumentStartJavaScript(
                        currentWebView,
                        XWebScripts.INSTALL_HOOK_SCRIPT,
                        setOf(
                            "https://x.com",
                            "https://mobile.x.com",
                            "https://twitter.com",
                            "https://mobile.twitter.com"
                        )
                    )
                }
            }

            webChromeClient = WebChromeClient()
            webViewClient = object : WebViewClient() {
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
                        if (url.contains("x.com/home") || url.contains("x.com/search") || url.contains("/status/")) {
                            scheduleDomScrapes(view)
                        }
                    }
                }

                override fun onPageFinished(view: WebView, url: String?) {
                    super.onPageFinished(view, url)
                    _status.update {
                        it.copy(
                            isLoading = false,
                            currentUrl = url ?: it.currentUrl
                        )
                    }
                    view.evaluateJavascript(XWebScripts.INSTALL_HOOK_SCRIPT, null)
                    checkAuthCookies(url)

                    if (url != null && url.contains("/intent/tweet") && pendingIntentCompose != null) {
                        pendingIntentCompose = null
                        view.evaluateJavascript(XWebScripts.AUTO_SUBMIT_WEB_COMPOSER_SCRIPT, null)
                    } else if (url != null && (url.contains("x.com/home") || url.contains("x.com/search") || url.contains("/status/"))) {
                        scheduleDomScrapes(view)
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

    private fun scheduleDomScrapes(view: WebView) {
        val delays = longArrayOf(600L, 1800L, 3800L)
        for (d in delays) {
            mainHandler.postDelayed({
                view.evaluateJavascript(XWebScripts.INSTALL_HOOK_SCRIPT, null)
                view.evaluateJavascript(XWebScripts.SCRAPE_DOM_TWEETS_SCRIPT, null)
            }, d)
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
                if (activeFeedTab == FeedTab.FOLLOWING) {
                    _followingTweets.value = emptyList()
                } else {
                    _forYouTweets.value = emptyList()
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
        mainHandler.post {
            val wv = getOrCreateWebView()
            _status.update { it.copy(isLoading = true, lastSyncMessage = "Loading older posts…") }
            wv.evaluateJavascript(XWebScripts.SCROLL_FEED_SCRIPT, null)
            scheduleDomScrapes(wv)
            mainHandler.postDelayed({
                _status.update { it.copy(isLoading = false) }
            }, 2200L)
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

    fun loadTweetDetail(tweet: Tweet) {
        _detailTweets.value = listOf(tweet)
        mainHandler.post {
            val wv = getOrCreateWebView()
            _status.update { it.copy(isLoading = true, lastSyncMessage = "Loading thread…") }
            wv.loadUrl(tweet.statusUrl)
        }
    }

    fun toggleLike(tweetId: String, currentlyLiked: Boolean) {
        mainHandler.post {
            getOrCreateWebView().evaluateJavascript(
                XWebScripts.toggleLikeScript(tweetId, currentlyLiked),
                null
            )
        }
    }

    fun toggleRetweet(tweetId: String, currentlyRetweeted: Boolean) {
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
        fun onGraphQlPayload(opName: String, body: String) {
            scope.launch {
                val lower = opName.lowercase()
                val curUrl = _status.value.currentUrl
                val isSearch = lower.contains("search") || curUrl.contains("/search")
                val isDetail = lower.contains("tweetdetail") || curUrl.contains("/status/")
                val isHomeTimeline = !isSearch && !isDetail

                val parsed = XGraphQlParser.parseTweetsFromGraphQl(
                    rawJson = body,
                    hidePromoted = hidePromotedPosts,
                    primaryEntryOnlyForModules = isHomeTimeline && hideInlineRepliesInFeed
                )
                if (parsed.isEmpty()) return@launch
                val shouldReset = XGraphQlParser.hasClearCacheInstruction(body)

                when {
                    isSearch -> {
                        _searchTweets.update { existing -> mergeTweets(existing, parsed) }
                        _status.update {
                            it.copy(
                                isLoading = false,
                                lastSyncMessage = "Found ${parsed.size} search results"
                            )
                        }
                    }

                    isDetail -> {
                        _detailTweets.update { existing -> mergeTweets(existing, parsed) }
                        _status.update {
                            it.copy(
                                isLoading = false,
                                lastSyncMessage = "Loaded ${parsed.size} posts in thread"
                            )
                        }
                    }

                    lower.contains("homelatest") || lower.contains("following") -> {
                        _followingTweets.update { existing ->
                            if (shouldReset) parsed else mergeTweets(existing, parsed)
                        }
                        _status.update {
                            it.copy(
                                isLoading = false,
                                lastSyncMessage = "Synced ${parsed.size} Following posts"
                            )
                        }
                    }

                    lower.contains("hometimeline") || lower == "resttimeline" -> {
                        _forYouTweets.update { existing ->
                            if (shouldReset) parsed else mergeTweets(existing, parsed)
                        }
                        _status.update {
                            it.copy(
                                isLoading = false,
                                lastSyncMessage = "Synced ${parsed.size} For you posts"
                            )
                        }
                    }
                }
            }
        }

        @JavascriptInterface
        fun onDomTweets(detectedTab: String, jsonArrayString: String) {
            scope.launch {
                val parsed = XGraphQlParser.parseDomFallbackTweets(jsonArrayString)
                if (parsed.isEmpty()) return@launch
                val url = _status.value.currentUrl
                when {
                    url.contains("/search") -> {
                        _searchTweets.update { existing -> mergeDomFallback(existing, parsed) }
                        _status.update {
                            it.copy(isLoading = false, lastSyncMessage = "Loaded ${parsed.size} search posts")
                        }
                    }
                    url.contains("/status/") -> {
                        _detailTweets.update { existing -> mergeDomFallback(existing, parsed) }
                        _status.update {
                            it.copy(isLoading = false, lastSyncMessage = "Loaded ${parsed.size} thread posts")
                        }
                    }
                    else -> {
                        // Only merge DOM fallback into the tab that X Web actually has selected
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
                        // Only use DOM fallback when GraphQL hasn't already populated this tab
                        // so we don't append noisy DOM-scraped cards into a clean GraphQL feed
                        if (targetFlow.value.isEmpty()) {
                            targetFlow.update { existing -> mergeDomFallback(existing, parsed) }
                            _status.update {
                                it.copy(
                                    isLoading = false,
                                    lastSyncMessage = "Synced ${parsed.size} ${targetTab.label} posts"
                                )
                            }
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
                    if (!ok && tweetId.isNotBlank()) {
                        _events.tryEmit(BackendEvent.RetweetReverted(tweetId, !retweeted))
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
            }
        }
    }

    private fun mergeTweets(existing: List<Tweet>, incoming: List<Tweet>): List<Tweet> {
        val map = LinkedHashMap<String, Tweet>()
        for (t in existing) {
            map[t.id] = t
        }
        for (t in incoming) {
            val prev = map[t.id]
            map[t.id] = if (prev != null && prev.media.size > t.media.size) {
                t.copy(media = prev.media)
            } else {
                t
            }
        }
        return map.values.toList()
    }

    private fun mergeDomFallback(existing: List<Tweet>, domTweets: List<Tweet>): List<Tweet> {
        val map = LinkedHashMap<String, Tweet>()
        for (t in existing) {
            map[t.id] = t
        }
        for (t in domTweets) {
            if (!map.containsKey(t.id)) {
                map[t.id] = t
            }
        }
        return map.values.toList()
    }
}
