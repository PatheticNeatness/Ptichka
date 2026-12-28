package com.ptichka.client.backend

import org.json.JSONObject

/**
 * JavaScript injected into the live https://x.com WebView session.
 *
 * Strategy:
 * 1. Passively intercept X's own authenticated GraphQL fetch/XHR responses for timelines,
 *    tweet details, search results, and mutations (zero hardcoded queryId breakage).
 * 2. Harvest live GraphQL operation queryIds directly from X's own loaded webpack chunks
 *    and outgoing requests.
 * 3. Provide DOM-first + live-GraphQL-fallback actions for Like, Repost, Quote/Compose,
 *    Tab switching, and Infinite Scroll.
 */
object XWebScripts {

    private const val X_WEB_BEARER =
        "Bearer AAAAAAAAAAAAAAAAAAAAANRILgAAAAAAnNwIzUejRCOuH5E6I8xnZz4puTs%3D1Zv7ttfk8LF81IUq16cHjhLTvJu4FA33AGWWjCpTnA"

    val INSTALL_HOOK_SCRIPT: String = """
        (function() {
            if (window.__ptichkaInstalled) {
                if (window.__ptichkaHarvestOps) window.__ptichkaHarvestOps();
                return;
            }
            window.__ptichkaInstalled = true;
            window.__ptichkaOps = window.__ptichkaOps || {};
            window.__ptichkaFeatures = window.__ptichkaFeatures || {};
            window.__ptichkaBearer = "$X_WEB_BEARER";

            function notifyBridge(method, a, b) {
                try {
                    if (window.PtichkaBridge && typeof window.PtichkaBridge[method] === 'function') {
                        if (b !== undefined) window.PtichkaBridge[method](a, b);
                        else window.PtichkaBridge[method](a);
                    }
                } catch (e) {}
            }

            function getCookie(name) {
                var match = document.cookie.match(new RegExp('(?:^|; )' + name + '=([^;]*)'));
                return match ? decodeURIComponent(match[1]) : '';
            }
            window.__ptichkaGetCookie = getCookie;

            function recordOpFromUrl(url) {
                try {
                    var m = String(url).match(/\/i\/api\/graphql\/([^\/?]+)\/([^\/?]+)/);
                    if (m && m[1] && m[2]) {
                        window.__ptichkaOps[m[2]] = m[1];
                        notifyBridge('onOpCountChanged', Object.keys(window.__ptichkaOps).length);
                    }
                } catch (e) {}
            }

            function shouldForwardOp(opName) {
                return [
                    'HomeTimeline',
                    'HomeLatestTimeline',
                    'TweetDetail',
                    'SearchTimeline',
                    'UserTweets',
                    'UserTweetsAndReplies',
                    'FavoriteTweet',
                    'UnfavoriteTweet',
                    'CreateTweet',
                    'CreateRetweet',
                    'DeleteRetweet'
                ].indexOf(opName) !== -1;
            }

            function inspectGraphQlUrl(url) {
                var m = String(url || '').match(/\/i\/api\/graphql\/([^\/?]+)\/([^\/?]+)/);
                return m ? { queryId: m[1], opName: m[2] } : null;
            }

            // 1. Patch fetch()
            var origFetch = window.fetch;
            if (origFetch) {
                window.fetch = function(input, init) {
                    var url = (typeof input === 'string') ? input : (input && input.url ? input.url : '');
                    var info = inspectGraphQlUrl(url);
                    if (info) {
                        recordOpFromUrl(url);
                    }
                    try {
                        var headers = init && init.headers;
                        if (headers) {
                            var auth = (typeof headers.get === 'function') ? headers.get('authorization') : (headers.authorization || headers.Authorization);
                            if (auth && String(auth).indexOf('Bearer ') === 0) {
                                window.__ptichkaBearer = auth;
                            }
                        }
                    } catch (e) {}

                    var promise = origFetch.apply(this, arguments);
                    if (info && shouldForwardOp(info.opName)) {
                        promise.then(function(resp) {
                            try {
                                resp.clone().text().then(function(bodyText) {
                                    if (bodyText && bodyText.length > 2) {
                                        notifyBridge('onGraphQlPayload', info.opName, bodyText);
                                    }
                                }).catch(function(){});
                            } catch (e) {}
                        }).catch(function(){});
                    }
                    return promise;
                };
            }

            // 2. Patch XMLHttpRequest
            var origOpen = XMLHttpRequest.prototype.open;
            var origSend = XMLHttpRequest.prototype.send;
            var origSetHeader = XMLHttpRequest.prototype.setRequestHeader;

            XMLHttpRequest.prototype.open = function(method, url) {
                this.__ptichkaUrl = url;
                if (url) recordOpFromUrl(url);
                return origOpen.apply(this, arguments);
            };

            XMLHttpRequest.prototype.setRequestHeader = function(name, value) {
                try {
                    if (String(name).toLowerCase() === 'authorization' && String(value).indexOf('Bearer ') === 0) {
                        window.__ptichkaBearer = value;
                    }
                } catch (e) {}
                return origSetHeader.apply(this, arguments);
            };

            XMLHttpRequest.prototype.send = function() {
                var url = this.__ptichkaUrl || '';
                var info = inspectGraphQlUrl(url);
                if (info && shouldForwardOp(info.opName)) {
                    this.addEventListener('load', function() {
                        try {
                            if (this.status >= 200 && this.status < 300 && this.responseText) {
                                notifyBridge('onGraphQlPayload', info.opName, this.responseText);
                            }
                        } catch (e) {}
                    });
                }
                return origSend.apply(this, arguments);
            };

            // 3. Harvest queryIds from X's loaded webpack chunks (non-invasive scan)
            window.__ptichkaHarvestOps = function() {
                try {
                    var chunks = window.webpackChunk_twitter_responsive_web;
                    if (!Array.isArray(chunks)) return;
                    for (var i = 0; i < chunks.length; i++) {
                        var modMap = chunks[i] && chunks[i][1];
                        if (!modMap || typeof modMap !== 'object') continue;
                        var keys = Object.keys(modMap);
                        for (var k = 0; k < keys.length; k++) {
                            var fn = modMap[keys[k]];
                            if (typeof fn !== 'function') continue;
                            var src = Function.prototype.toString.call(fn);
                            if (src.indexOf('operationName') === -1 || src.indexOf('queryId') === -1) continue;
                            var rx = /queryId\s*:\s*["']([^"']+)["'][^}]{0,140}?operationName\s*:\s*["']([^"']+)["']/g;
                            var match;
                            while ((match = rx.exec(src)) !== null) {
                                window.__ptichkaOps[match[2]] = match[1];
                            }
                        }
                    }
                    notifyBridge('onOpCountChanged', Object.keys(window.__ptichkaOps).length);
                } catch (e) {}
            };

            // 4. Detect active signed-in handle from DOM
            window.__ptichkaDetectProfile = function() {
                try {
                    var profileLink = document.querySelector('a[data-testid="AppTabBar_Profile_Link"]');
                    if (profileLink) {
                        var href = profileLink.getAttribute('href') || '';
                        var clean = href.replace(/^\//, '').split('/')[0];
                        if (clean && clean !== 'home' && clean !== 'explore') {
                            notifyBridge('onProfileDetected', clean);
                            return clean;
                        }
                    }
                    var switcher = document.querySelector('[data-testid="SideNav_AccountSwitcher_Button"]');
                    if (switcher) {
                        var text = switcher.innerText || '';
                        var handleMatch = text.match(/@([A-Za-z0-9_]{1,20})/);
                        if (handleMatch && handleMatch[1]) {
                            notifyBridge('onProfileDetected', handleMatch[1]);
                            return handleMatch[1];
                        }
                    }
                } catch (e) {}
                return '';
            };

            setTimeout(function() {
                window.__ptichkaHarvestOps();
                window.__ptichkaDetectProfile();
            }, 1500);
            setTimeout(function() {
                window.__ptichkaHarvestOps();
                window.__ptichkaDetectProfile();
            }, 4000);
        })();
    """.trimIndent()

    val SCRAPE_DOM_TWEETS_SCRIPT: String = """
        (function() {
            try {
                if (window.__ptichkaHarvestOps) window.__ptichkaHarvestOps();
                if (window.__ptichkaDetectProfile) window.__ptichkaDetectProfile();
                var articles = document.querySelectorAll('article[data-testid="tweet"]');
                var results = [];
                var seen = {};
                for (var i = 0; i < articles.length; i++) {
                    var art = articles[i];
                    var statusLink = art.querySelector('a[href*="/status/"]');
                    if (!statusLink) continue;
                    var href = statusLink.getAttribute('href') || '';
                    var idMatch = href.match(/\/([^\/]+)\/status\/(\d+)/);
                    if (!idMatch) continue;
                    var handle = idMatch[1];
                    var id = idMatch[2];
                    if (seen[id]) continue;
                    seen[id] = true;

                    var userNameEl = art.querySelector('[data-testid="User-Name"]');
                    var name = handle;
                    if (userNameEl) {
                        var spans = userNameEl.querySelectorAll('span');
                        for (var s = 0; s < spans.length; s++) {
                            var st = (spans[s].innerText || '').trim();
                            if (st && st.indexOf('@') !== 0 && st !== '·') {
                                name = st;
                                break;
                            }
                        }
                    }

                    var avatarImg = art.querySelector('[data-testid="Tweet-User-Avatar"] img');
                    var avatarUrl = avatarImg ? (avatarImg.getAttribute('src') || '') : '';
                    var textEl = art.querySelector('[data-testid="tweetText"]');
                    var text = textEl ? (textEl.innerText || '').trim() : '';
                    var timeEl = art.querySelector('time');
                    var relTime = timeEl ? (timeEl.innerText || '').trim() : '';
                    var isoTime = timeEl ? (timeEl.getAttribute('datetime') || '') : '';

                    var likeBtn = art.querySelector('[data-testid="like"], [data-testid="unlike"]');
                    var isLiked = likeBtn ? likeBtn.getAttribute('data-testid') === 'unlike' : false;
                    var rtBtn = art.querySelector('[data-testid="retweet"], [data-testid="unretweet"]');
                    var isRetweeted = rtBtn ? rtBtn.getAttribute('data-testid') === 'unretweet' : false;
                    var replyBtn = art.querySelector('[data-testid="reply"]');

                    function parseCount(el) {
                        if (!el) return 0;
                        var label = el.getAttribute('aria-label') || el.innerText || '';
                        var m = label.match(/([\d,.]+)\s*([KMB])?/i);
                        if (!m) return 0;
                        var num = parseFloat(m[1].replace(/,/g, ''));
                        if (isNaN(num)) return 0;
                        var mult = (m[2] || '').toUpperCase();
                        if (mult === 'K') num *= 1000;
                        else if (mult === 'M') num *= 1000000;
                        else if (mult === 'B') num *= 1000000000;
                        return Math.round(num);
                    }

                    var media = [];
                    var imgs = art.querySelectorAll('[data-testid="tweetPhoto"] img');
                    for (var j = 0; j < imgs.length; j++) {
                        var src = imgs[j].getAttribute('src');
                        if (src && src.indexOf('pbs.twimg.com') !== -1) {
                            media.push({
                                type: 'photo',
                                url: src,
                                thumbnailUrl: src,
                                alt: imgs[j].getAttribute('alt') || ''
                            });
                        }
                    }
                    var videos = art.querySelectorAll('video');
                    for (var v = 0; v < videos.length; v++) {
                        var vSrc = videos[v].currentSrc || videos[v].getAttribute('src') || '';
                        var poster = videos[v].getAttribute('poster') || '';
                        if (vSrc && vSrc.indexOf('blob:') !== 0) {
                            media.push({
                                type: 'video',
                                url: vSrc,
                                thumbnailUrl: poster || vSrc
                            });
                        } else if (poster) {
                            media.push({
                                type: 'video',
                                url: poster,
                                thumbnailUrl: poster
                            });
                        }
                    }

                    var socialCtx = art.querySelector('[data-testid="socialContext"]');
                    var repostedBy = socialCtx ? (socialCtx.innerText || '').replace(/reposted/i, '').trim() : '';

                    results.push({
                        id: id,
                        name: name,
                        handle: handle,
                        avatarUrl: avatarUrl,
                        text: text,
                        createdAt: isoTime,
                        relativeTime: relTime,
                        likeCount: parseCount(likeBtn),
                        retweetCount: parseCount(rtBtn),
                        replyCount: parseCount(replyBtn),
                        quoteCount: 0,
                        isLiked: isLiked,
                        isRetweeted: isRetweeted,
                        isVerified: !!art.querySelector('[data-testid="icon-verified"]'),
                        media: media,
                        repostedBy: repostedBy,
                        permalink: 'https://x.com' + href
                    });
                }
                if (results.length > 0 && window.PtichkaBridge && window.PtichkaBridge.onDomTweets) {
                    window.PtichkaBridge.onDomTweets(JSON.stringify(results));
                }
            } catch (e) {}
        })();
    """.trimIndent()

    fun toggleLikeScript(tweetId: String, currentlyLiked: Boolean): String {
        val safeId = JSONObject.quote(tweetId)
        val wantLike = !currentlyLiked
        return """
            (async function() {
                var tweetId = $safeId;
                var wantLike = $wantLike;
                function report(ok, method, err) {
                    try {
                        window.PtichkaBridge.onActionResult(JSON.stringify({
                            action: 'like',
                            tweetId: tweetId,
                            liked: wantLike,
                            ok: ok,
                            method: method || '',
                            error: err || ''
                        }));
                    } catch (e) {}
                }

                // Strategy 1: Click real DOM like/unlike button if tweet is mounted
                try {
                    var link = document.querySelector('article[data-testid="tweet"] a[href*="/status/' + tweetId + '"]');
                    var art = link ? link.closest('article[data-testid="tweet"]') : null;
                    if (art) {
                        var selector = wantLike ? '[data-testid="like"]' : '[data-testid="unlike"]';
                        var btn = art.querySelector(selector);
                        if (btn) {
                            btn.click();
                            report(true, 'dom');
                            return;
                        }
                    }
                } catch (e) {}

                // Strategy 2: Execute authenticated GraphQL mutation inside X's origin
                try {
                    if (window.__ptichkaHarvestOps) window.__ptichkaHarvestOps();
                    var opName = wantLike ? 'FavoriteTweet' : 'UnfavoriteTweet';
                    var queryId = (window.__ptichkaOps && window.__ptichkaOps[opName]) ||
                        (wantLike ? 'lI07N6Otwv1PhnEgXILM7A' : 'ZYKSe-w7KEslx3JhSIk5LA');
                    var ct0 = window.__ptichkaGetCookie ? window.__ptichkaGetCookie('ct0') : '';
                    if (!ct0) {
                        report(false, 'graphql', 'Not signed in to X (missing ct0 token)');
                        return;
                    }
                    var resp = await fetch('https://x.com/i/api/graphql/' + queryId + '/' + opName, {
                        method: 'POST',
                        credentials: 'include',
                        headers: {
                            'content-type': 'application/json',
                            'authorization': window.__ptichkaBearer || "$X_WEB_BEARER",
                            'x-csrf-token': ct0,
                            'x-twitter-active-user': 'yes',
                            'x-twitter-auth-type': 'OAuth2Session',
                            'x-twitter-client-language': 'en'
                        },
                        body: JSON.stringify({
                            variables: { tweet_id: tweetId },
                            queryId: queryId
                        })
                    });
                    if (resp.ok) {
                        report(true, 'graphql');
                    } else {
                        report(false, 'graphql', 'HTTP ' + resp.status);
                    }
                } catch (e) {
                    report(false, 'graphql', String(e));
                }
            })();
        """.trimIndent()
    }

    fun toggleRetweetScript(tweetId: String, currentlyRetweeted: Boolean): String {
        val safeId = JSONObject.quote(tweetId)
        val wantRt = !currentlyRetweeted
        return """
            (async function() {
                var tweetId = $safeId;
                var wantRt = $wantRt;
                function report(ok, method, err) {
                    try {
                        window.PtichkaBridge.onActionResult(JSON.stringify({
                            action: 'retweet',
                            tweetId: tweetId,
                            retweeted: wantRt,
                            ok: ok,
                            method: method || '',
                            error: err || ''
                        }));
                    } catch (e) {}
                }

                try {
                    if (window.__ptichkaHarvestOps) window.__ptichkaHarvestOps();
                    var opName = wantRt ? 'CreateRetweet' : 'DeleteRetweet';
                    var queryId = (window.__ptichkaOps && window.__ptichkaOps[opName]) ||
                        (wantRt ? 'ojPdsZsimiJrUGLR1sjUtA' : 'iQtK4dl5hBmXewYZuEOKVw');
                    var ct0 = window.__ptichkaGetCookie ? window.__ptichkaGetCookie('ct0') : '';
                    if (!ct0) {
                        report(false, 'graphql', 'Not signed in');
                        return;
                    }
                    var variables = wantRt ? { tweet_id: tweetId, dark_request: false } : { source_tweet_id: tweetId, dark_request: false };
                    var resp = await fetch('https://x.com/i/api/graphql/' + queryId + '/' + opName, {
                        method: 'POST',
                        credentials: 'include',
                        headers: {
                            'content-type': 'application/json',
                            'authorization': window.__ptichkaBearer || "$X_WEB_BEARER",
                            'x-csrf-token': ct0,
                            'x-twitter-active-user': 'yes',
                            'x-twitter-auth-type': 'OAuth2Session',
                            'x-twitter-client-language': 'en'
                        },
                        body: JSON.stringify({ variables: variables, queryId: queryId })
                    });
                    report(resp.ok, 'graphql', resp.ok ? '' : 'HTTP ' + resp.status);
                } catch (e) {
                    report(false, 'graphql', String(e));
                }
            })();
        """.trimIndent()
    }

    fun createTweetScript(text: String, quoteUrl: String?, replyToId: String?): String {
        val safeText = JSONObject.quote(text)
        val safeQuote = if (quoteUrl != null) JSONObject.quote(quoteUrl) else "null"
        val safeReply = if (replyToId != null) JSONObject.quote(replyToId) else "null"
        return """
            (async function() {
                var tweetText = $safeText;
                var quoteUrl = $safeQuote;
                var replyToId = $safeReply;

                function report(ok, method, err) {
                    try {
                        window.PtichkaBridge.onActionResult(JSON.stringify({
                            action: quoteUrl ? 'quote' : (replyToId ? 'reply' : 'post'),
                            ok: ok,
                            method: method || '',
                            error: err || ''
                        }));
                    } catch (e) {}
                }

                // Strategy 1: Same-origin CreateTweet GraphQL with harvested live queryId
                try {
                    if (window.__ptichkaHarvestOps) window.__ptichkaHarvestOps();
                    var queryId = (window.__ptichkaOps && window.__ptichkaOps['CreateTweet']) || '';
                    var ct0 = window.__ptichkaGetCookie ? window.__ptichkaGetCookie('ct0') : '';
                    if (queryId && ct0) {
                        var variables = {
                            tweet_text: tweetText,
                            dark_request: false,
                            media: { media_entities: [], possibly_sensitive: false },
                            semantic_annotation_ids: []
                        };
                        if (quoteUrl) {
                            variables.attachment_url = quoteUrl;
                        }
                        if (replyToId) {
                            variables.reply = {
                                in_reply_to_tweet_id: replyToId,
                                exclude_reply_user_ids: []
                            };
                        }
                        var features = {
                            communities_web_enable_tweet_community_results_fetch: true,
                            c9s_tweet_anatomy_moderator_badge_enabled: true,
                            tweetypie_unmention_optimization_enabled: true,
                            responsive_web_edit_tweet_api_enabled: true,
                            graphql_is_translatable_rweb_tweet_is_translatable_enabled: true,
                            view_counts_everywhere_api_enabled: true,
                            longform_notetweets_consumption_enabled: true,
                            responsive_web_twitter_article_tweet_consumption_enabled: true,
                            tweet_awards_web_tipping_enabled: false,
                            creator_subscriptions_quote_tweet_preview_enabled: false,
                            longform_notetweets_rich_text_read_enabled: true,
                            longform_notetweets_inline_media_enabled: true,
                            articles_preview_enabled: true,
                            rweb_video_timestamps_enabled: true,
                            rweb_tipjar_consumption_enabled: true,
                            responsive_web_graphql_exclude_directive_enabled: true,
                            verified_phone_label_enabled: false,
                            freedom_of_speech_not_reach_fetch_enabled: true,
                            standardized_nudges_misinfo: true,
                            tweet_with_visibility_results_prefer_gql_limited_actions_policy_enabled: true,
                            responsive_web_graphql_skip_user_profile_image_extensions_enabled: false,
                            responsive_web_graphql_timeline_navigation_enabled: true,
                            responsive_web_enhance_cards_enabled: false
                        };

                        var resp = await fetch('https://x.com/i/api/graphql/' + queryId + '/CreateTweet', {
                            method: 'POST',
                            credentials: 'include',
                            headers: {
                                'content-type': 'application/json',
                                'authorization': window.__ptichkaBearer || "$X_WEB_BEARER",
                                'x-csrf-token': ct0,
                                'x-twitter-active-user': 'yes',
                                'x-twitter-auth-type': 'OAuth2Session',
                                'x-twitter-client-language': 'en'
                            },
                            body: JSON.stringify({
                                variables: variables,
                                features: features,
                                queryId: queryId
                            })
                        });
                        if (resp.ok) {
                            report(true, 'graphql');
                            return;
                        }
                    }
                } catch (e) {}

                // Strategy 2: Tell Kotlin backend to use X's native web compose box fallback
                report(false, 'needs_intent_fallback', 'Falling back to X web compose');
            })();
        """.trimIndent()
    }

    /**
     * Used after navigating the WebView to X's native web compose intent URL
     * so X's own React/DraftJS compose button submits the tweet cleanly.
     */
    val AUTO_SUBMIT_WEB_COMPOSER_SCRIPT: String = """
        (function() {
            var attempts = 0;
            var timer = setInterval(function() {
                attempts++;
                var btn = document.querySelector('[data-testid="tweetButton"], [data-testid="tweetButtonInline"]');
                if (btn && !btn.disabled && btn.getAttribute('aria-disabled') !== 'true') {
                    clearInterval(timer);
                    btn.click();
                    try {
                        window.PtichkaBridge.onActionResult(JSON.stringify({
                            action: 'compose_intent',
                            ok: true,
                            method: 'dom_intent'
                        }));
                    } catch (e) {}
                } else if (attempts > 25) {
                    clearInterval(timer);
                    try {
                        window.PtichkaBridge.onActionResult(JSON.stringify({
                            action: 'compose_intent',
                            ok: false,
                            method: 'dom_intent',
                            error: 'Compose button not ready; you can finish posting in Web View.'
                        }));
                    } catch (e) {}
                }
            }, 300);
        })();
    """.trimIndent()

    fun switchHomeTabScript(tabLabel: String): String {
        val safeLabel = JSONObject.quote(tabLabel)
        return """
            (function() {
                var target = $safeLabel.toLowerCase();
                var tabs = document.querySelectorAll('[role="tablist"] [role="tab"]');
                for (var i = 0; i < tabs.length; i++) {
                    var txt = (tabs[i].innerText || '').trim().toLowerCase();
                    if (txt.indexOf(target) !== -1) {
                        tabs[i].click();
                        return true;
                    }
                }
                return false;
            })();
        """.trimIndent()
    }

    val SCROLL_FEED_SCRIPT: String = """
        (function() {
            window.scrollBy({ top: 2200, behavior: 'smooth' });
        })();
    """.trimIndent()
}
