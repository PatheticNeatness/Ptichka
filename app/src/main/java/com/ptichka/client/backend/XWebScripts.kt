package com.ptichka.client.backend

import org.json.JSONObject

/**
 * JavaScript injected at document-start into https://x.com (via WebViewCompat.addDocumentStartJavaScript).
 *
 * Captures tweets reliably via two complementary channels:
 * 1. Document-start fetch() and XMLHttpRequest hooks that intercept BOTH x.com/i/api/graphql/...
 *    and api.x.com/graphql/... responses before X's React bundle caches window.fetch.
 * 2. A lightweight MutationObserver + throttled DOM extractor that reads rendered
 *    article[data-testid="tweet"] nodes as a zero-failure fallback (works even with Service Worker
 *    caches or obfuscated transports).
 */
object XWebScripts {

    private const val X_WEB_BEARER =
        "Bearer AAAAAAAAAAAAAAAAAAAAANRILgAAAAAAnNwIzUejRCOuH5E6I8xnZz4puTs%3D1Zv7ttfk8LF81IUq16cHjhLTvJu4FA33AGWWjCpTnA"

    val INSTALL_HOOK_SCRIPT: String = """
        (function() {
            if (window.__ptichkaInstalled) {
                if (window.__ptichkaHarvestOps) window.__ptichkaHarvestOps();
                if (window.__ptichkaScrapeNow) window.__ptichkaScrapeNow();
                return;
            }
            window.__ptichkaInstalled = true;
            window.__ptichkaOps = window.__ptichkaOps || {};
            window.__ptichkaBearer = "$X_WEB_BEARER";
            window.__ptichkaGraphQlBase = 'https://x.com/i/api/graphql';
            window.__ptichkaLastUrl = String(window.location ? window.location.href : '');
            window.__ptichkaLastScrapeMs = 0;

            function notifyBridge(method, a, b) {
                try {
                    if (window.PtichkaBridge && typeof window.PtichkaBridge[method] === 'function') {
                        if (b !== undefined) window.PtichkaBridge[method](a, b);
                        else window.PtichkaBridge[method](a);
                    }
                } catch (e) {}
            }

            function getCookie(name) {
                try {
                    var match = document.cookie.match(new RegExp('(?:^|; )' + name + '=([^;]*)'));
                    return match ? decodeURIComponent(match[1]) : '';
                } catch (e) {
                    return '';
                }
            }
            window.__ptichkaGetCookie = getCookie;

            // Match both x.com/i/api/graphql/<qid>/<op> and api.x.com/graphql/<qid>/<op>
            function inspectGraphQlUrl(url) {
                var s = String(url || '');
                var m = s.match(/(https?:\/\/[^\/]+(?:\/i\/api)?\/graphql)\/([^\/?]+)\/([^\/?]+)/);
                if (m && m[2] && m[3]) {
                    window.__ptichkaGraphQlBase = m[1];
                    return { queryId: m[2], opName: m[3] };
                }
                var rel = s.match(/((?:\/i\/api)?\/graphql)\/([^\/?]+)\/([^\/?]+)/);
                if (rel && rel[2] && rel[3]) {
                    return { queryId: rel[2], opName: rel[3] };
                }
                if (s.indexOf('/2/timeline/') !== -1 || s.indexOf('/1.1/statuses/') !== -1) {
                    return { queryId: '', opName: 'RestTimeline' };
                }
                if (s.indexOf('/1.1/account/settings.json') !== -1) {
                    return { queryId: '', opName: 'AccountSettings' };
                }
                if (s.indexOf('/1.1/account/verify_credentials.json') !== -1) {
                    return { queryId: '', opName: 'AccountCredentials' };
                }
                return null;
            }

            function recordOp(info) {
                if (!info || !info.opName) return;
                if (info.queryId) {
                    window.__ptichkaOps[info.opName] = info.queryId;
                    notifyBridge('onOpCountChanged', Object.keys(window.__ptichkaOps).length);
                }
            }

            function maybeForwardPayload(opName, bodyText) {
                if (!bodyText || bodyText.length < 20) return;
                var opLower = String(opName || '').toLowerCase();

                if (opLower === 'accountsettings' || opLower === 'accountcredentials' || opLower === 'viewer') {
                    notifyBridge('onAccountPayload', opName, bodyText);
                    return;
                }

                if (opLower === 'userbyscreenname' || opLower === 'userbyrestid') {
                    notifyBridge('onProfilePayload', opName, bodyText);
                    return;
                }

                var isFeedOrThreadOrProfileOp =
                    opLower === 'hometimeline' ||
                    opLower === 'homelatesttimeline' ||
                    opLower === 'searchtimeline' ||
                    opLower === 'tweetdetail' ||
                    opLower === 'tweetresultbyrestid' ||
                    opLower === 'usertweets' ||
                    opLower === 'usertweetsandreplies' ||
                    opLower === 'usermedia' ||
                    opLower === 'resttimeline' ||
                    opLower.indexOf('hometimeline') !== -1 ||
                    opLower.indexOf('homelatest') !== -1 ||
                    opLower.indexOf('followingtimeline') !== -1 ||
                    opLower.indexOf('tweetdetail') !== -1 ||
                    opLower.indexOf('conversation') !== -1 ||
                    opLower.indexOf('usertweets') !== -1;

                if (isFeedOrThreadOrProfileOp && bodyText.indexOf('"tweet_results"') !== -1) {
                    notifyBridge('onGraphQlPayload', opName || 'Timeline', bodyText);
                }
            }

            // 1. Patch window.fetch BEFORE X's bundles execute
            var origFetch = window.fetch;
            if (typeof origFetch === 'function') {
                window.fetch = function(input, init) {
                    var url = '';
                    try {
                        url = (typeof input === 'string') ? input : (input && input.url ? input.url : String(input || ''));
                    } catch (e) {}

                    var info = inspectGraphQlUrl(url);
                    if (info) recordOp(info);

                    try {
                        var headers = (init && init.headers) || (input && input.headers);
                        if (headers) {
                            var auth = (typeof headers.get === 'function')
                                ? headers.get('authorization')
                                : (headers.authorization || headers.Authorization);
                            if (auth && String(auth).indexOf('Bearer ') === 0) {
                                window.__ptichkaBearer = auth;
                            }
                        }
                    } catch (e) {}

                    var promise = origFetch.apply(this, arguments);
                    if (info) {
                        promise.then(function(resp) {
                            try {
                                if (resp && resp.ok) {
                                    resp.clone().text().then(function(bodyText) {
                                        maybeForwardPayload(info.opName, bodyText);
                                    }).catch(function() {});
                                }
                            } catch (e) {}
                        }).catch(function() {});
                    }
                    return promise;
                };
            }

            // 2. Patch XMLHttpRequest safely across all responseTypes
            var origOpen = XMLHttpRequest.prototype.open;
            var origSend = XMLHttpRequest.prototype.send;
            var origSetHeader = XMLHttpRequest.prototype.setRequestHeader;

            XMLHttpRequest.prototype.open = function(method, url) {
                this.__ptichkaUrl = String(url || '');
                var info = inspectGraphQlUrl(this.__ptichkaUrl);
                if (info) recordOp(info);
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
                var xhr = this;
                var info = inspectGraphQlUrl(xhr.__ptichkaUrl || '');
                if (info) {
                    xhr.addEventListener('load', function() {
                        try {
                            if (xhr.status < 200 || xhr.status >= 300) return;
                            var rt = xhr.responseType || '';
                            if (rt === '' || rt === 'text') {
                                maybeForwardPayload(info.opName, xhr.responseText);
                            } else if (rt === 'json' && xhr.response) {
                                maybeForwardPayload(info.opName, JSON.stringify(xhr.response));
                            } else if (rt === 'arraybuffer' && xhr.response && typeof TextDecoder !== 'undefined') {
                                var decoded = new TextDecoder('utf-8').decode(xhr.response);
                                maybeForwardPayload(info.opName, decoded);
                            } else if (rt === 'blob' && xhr.response && typeof xhr.response.text === 'function') {
                                xhr.response.text().then(function(t) {
                                    maybeForwardPayload(info.opName, t);
                                }).catch(function() {});
                            }
                        } catch (e) {}
                    });
                }
                return origSend.apply(this, arguments);
            };

            // 3. Harvest queryIds from ALL loaded webpack chunk arrays (both key orders)
            window.__ptichkaHarvestOps = function() {
                try {
                    var chunkNames = Object.keys(window).filter(function(k) {
                        return k.indexOf('webpackChunk') === 0 && Array.isArray(window[k]);
                    });
                    if (Array.isArray(window.webpackChunk_twitter_responsive_web) &&
                        chunkNames.indexOf('webpackChunk_twitter_responsive_web') === -1) {
                        chunkNames.push('webpackChunk_twitter_responsive_web');
                    }
                    var rxForward = /queryId\s*:\s*["']([^"']+)["'][^}]{0,180}?operationName\s*:\s*["']([^"']+)["']/g;
                    var rxReverse = /operationName\s*:\s*["']([^"']+)["'][^}]{0,180}?queryId\s*:\s*["']([^"']+)["']/g;

                    for (var c = 0; c < chunkNames.length; c++) {
                        var chunks = window[chunkNames[c]];
                        if (!Array.isArray(chunks)) continue;
                        for (var i = 0; i < chunks.length; i++) {
                            var modMap = chunks[i] && chunks[i][1];
                            if (!modMap || typeof modMap !== 'object') continue;
                            var keys = Object.keys(modMap);
                            for (var k = 0; k < keys.length; k++) {
                                var fn = modMap[keys[k]];
                                if (typeof fn !== 'function') continue;
                                var src = Function.prototype.toString.call(fn);
                                if (src.indexOf('operationName') === -1 || src.indexOf('queryId') === -1) continue;
                                rxForward.lastIndex = 0;
                                var match;
                                while ((match = rxForward.exec(src)) !== null) {
                                    window.__ptichkaOps[match[2]] = match[1];
                                }
                                rxReverse.lastIndex = 0;
                                while ((match = rxReverse.exec(src)) !== null) {
                                    window.__ptichkaOps[match[1]] = match[2];
                                }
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

            window.__ptichkaDetectActiveTab = function() {
                try {
                    var tablist = document.querySelector('[data-testid="primaryColumn"] [role="tablist"]') ||
                        document.querySelector('main [role="tablist"]');
                    if (!tablist) return 'unknown';
                    var tabs = tablist.querySelectorAll('[role="tab"]');
                    for (var i = 0; i < tabs.length; i++) {
                        if (tabs[i].getAttribute('aria-selected') === 'true') {
                            return i === 1 ? 'following' : 'for_you';
                        }
                    }
                } catch (e) {}
                return 'unknown';
            };

            // 5. Continuous throttled DOM scraper (guarantees feed populates even if SW cached API)
            window.__ptichkaScrapeNow = function() {
                try {
                    var articles = document.querySelectorAll('article[data-testid="tweet"]');
                    if (!articles || articles.length === 0) return 0;

                    var results = [];
                    var seen = {};
                    for (var i = 0; i < articles.length; i++) {
                        var art = articles[i];
                        var statusLinks = art.querySelectorAll('a[href*="/status/"]');
                        var statusLink = null;
                        var idMatch = null;
                        for (var sl = 0; sl < statusLinks.length; sl++) {
                            var h = statusLinks[sl].getAttribute('href') || '';
                            var m = h.match(/\/([^\/]+)\/status\/(\d+)/);
                            if (m) {
                                statusLink = statusLinks[sl];
                                idMatch = m;
                                break;
                            }
                        }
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
                                if (st && st.indexOf('@') !== 0 && st !== '·' && st !== '•') {
                                    name = st;
                                    break;
                                }
                            }
                        }

                        var avatarImg = art.querySelector('[data-testid="Tweet-User-Avatar"] img');
                        var avatarUrl = avatarImg ? (avatarImg.getAttribute('src') || '').replace('_normal.', '_400x400.') : '';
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
                            var cm = label.match(/([\d,.]+)\s*([KMB])?/i);
                            if (!cm) return 0;
                            var num = parseFloat(cm[1].replace(/,/g, ''));
                            if (isNaN(num)) return 0;
                            var mult = (cm[2] || '').toUpperCase();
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

                        // Skip empty/skeleton/card-stub DOM articles with no content or promoted ads
                        if (!text && media.length === 0) continue;
                        if (art.querySelector('[data-testid="placementTracking"]')) continue;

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
                            permalink: 'https://x.com' + (statusLink ? statusLink.getAttribute('href') : ('/' + handle + '/status/' + id))
                        });
                    }

                    if (results.length > 0) {
                        var activeTab = window.__ptichkaDetectActiveTab ? window.__ptichkaDetectActiveTab() : 'unknown';
                        notifyBridge('onDomTweets', activeTab, JSON.stringify(results));
                    }
                    return results.length;
                } catch (e) {
                    return 0;
                }
            };

            function scheduleScrape() {
                var now = Date.now();
                if (now - window.__ptichkaLastScrapeMs < 900) return;
                window.__ptichkaLastScrapeMs = now;
                window.__ptichkaScrapeNow();
            }

            // Watch SPA URL changes + DOM tweet renders once DOM is ready
            function startObservers() {
                try {
                    if (window.__ptichkaObserverStarted) return;
                    window.__ptichkaObserverStarted = true;

                    var root = document.body || document.documentElement;
                    if (root && typeof MutationObserver !== 'undefined') {
                        var obs = new MutationObserver(function() {
                            var href = String(window.location ? window.location.href : '');
                            if (href !== window.__ptichkaLastUrl) {
                                window.__ptichkaLastUrl = href;
                                notifyBridge('onUrlChanged', href);
                            }
                            if (document.querySelector('article[data-testid="tweet"]')) {
                                scheduleScrape();
                            }
                        });
                        obs.observe(root, { childList: true, subtree: true });
                    }

                    // Periodic health & auth/scrape pulse
                    setInterval(function() {
                        var href = String(window.location ? window.location.href : '');
                        if (href !== window.__ptichkaLastUrl) {
                            window.__ptichkaLastUrl = href;
                            notifyBridge('onUrlChanged', href);
                        }
                        window.__ptichkaHarvestOps();
                        window.__ptichkaDetectProfile();
                        window.__ptichkaScrapeNow();
                    }, 3000);
                } catch (e) {}
            }

            if (document.readyState === 'loading') {
                document.addEventListener('DOMContentLoaded', startObservers);
            } else {
                startObservers();
            }
            setTimeout(startObservers, 800);
        })();
    """.trimIndent()

    val SCRAPE_DOM_TWEETS_SCRIPT: String = """
        (function() {
            if (window.__ptichkaHarvestOps) window.__ptichkaHarvestOps();
            if (window.__ptichkaDetectProfile) window.__ptichkaDetectProfile();
            if (window.__ptichkaScrapeNow) return window.__ptichkaScrapeNow();
            return 0;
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

                // Strategy 2: Execute authenticated GraphQL mutation using live harvested queryId
                try {
                    if (window.__ptichkaHarvestOps) window.__ptichkaHarvestOps();
                    var ct0 = window.__ptichkaGetCookie ? window.__ptichkaGetCookie('ct0') : '';
                    if (!ct0) {
                        report(false, 'graphql', 'Not signed in to X (missing ct0 token)');
                        return;
                    }
                    var headers = {
                        'content-type': 'application/json',
                        'authorization': window.__ptichkaBearer || "$X_WEB_BEARER",
                        'x-csrf-token': ct0,
                        'x-twitter-active-user': 'yes',
                        'x-twitter-auth-type': 'OAuth2Session',
                        'x-twitter-client-language': 'en'
                    };
                    var opName = wantLike ? 'FavoriteTweet' : 'UnfavoriteTweet';
                    var queryId = window.__ptichkaOps && window.__ptichkaOps[opName];
                    var gqlBase = window.__ptichkaGraphQlBase || 'https://x.com/i/api/graphql';
                    if (queryId) {
                        var resp = await fetch(gqlBase + '/' + queryId + '/' + opName, {
                            method: 'POST',
                            credentials: 'include',
                            headers: headers,
                            body: JSON.stringify({
                                variables: { tweet_id: tweetId },
                                queryId: queryId
                            })
                        });
                        if (resp.ok) {
                            report(true, 'graphql');
                            return;
                        }
                    }

                    // Strategy 3: Static v1.1 REST fallback (immune to GraphQL queryId rotation)
                    var restPath = wantLike
                        ? 'https://x.com/i/api/1.1/favorites/create.json'
                        : 'https://x.com/i/api/1.1/favorites/destroy.json';
                    var restResp = await fetch(restPath, {
                        method: 'POST',
                        credentials: 'include',
                        headers: {
                            'content-type': 'application/x-www-form-urlencoded',
                            'authorization': window.__ptichkaBearer || "$X_WEB_BEARER",
                            'x-csrf-token': ct0,
                            'x-twitter-active-user': 'yes',
                            'x-twitter-auth-type': 'OAuth2Session'
                        },
                        body: 'id=' + encodeURIComponent(tweetId)
                    });
                    if (restResp.ok || restResp.status === 139) {
                        report(true, 'rest');
                    } else {
                        report(false, 'rest', 'HTTP ' + restResp.status);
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

                // Strategy 1: Click real DOM retweet/unretweet button + confirm menu item
                try {
                    var link = document.querySelector('article[data-testid="tweet"] a[href*="/status/' + tweetId + '"]');
                    var art = link ? link.closest('article[data-testid="tweet"]') : null;
                    if (art) {
                        var selector = wantRt ? '[data-testid="retweet"]' : '[data-testid="unretweet"]';
                        var btn = art.querySelector(selector);
                        if (btn) {
                            btn.click();
                            var confirmSel = wantRt ? '[data-testid="retweetConfirm"]' : '[data-testid="unretweetConfirm"]';
                            var clickedConfirm = await new Promise(function(resolve) {
                                var tries = 0;
                                var t = setInterval(function() {
                                    tries++;
                                    var confirmBtn = document.querySelector(confirmSel);
                                    if (confirmBtn) {
                                        clearInterval(t);
                                        confirmBtn.click();
                                        resolve(true);
                                    } else if (tries >= 12) {
                                        clearInterval(t);
                                        resolve(false);
                                    }
                                }, 80);
                            });
                            if (clickedConfirm) {
                                report(true, 'dom');
                                return;
                            }
                        }
                    }
                } catch (e) {}

                // Strategy 2: Execute GraphQL mutation using live harvested queryId
                try {
                    if (window.__ptichkaHarvestOps) window.__ptichkaHarvestOps();
                    var ct0 = window.__ptichkaGetCookie ? window.__ptichkaGetCookie('ct0') : '';
                    if (!ct0) {
                        report(false, 'graphql', 'Not signed in');
                        return;
                    }
                    var opName = wantRt ? 'CreateRetweet' : 'DeleteRetweet';
                    var queryId = window.__ptichkaOps && window.__ptichkaOps[opName];
                    var gqlBase = window.__ptichkaGraphQlBase || 'https://x.com/i/api/graphql';
                    var variables = wantRt
                        ? { tweet_id: tweetId, dark_request: false }
                        : { source_tweet_id: tweetId, dark_request: false };

                    if (queryId) {
                        var gqlResp = await fetch(gqlBase + '/' + queryId + '/' + opName, {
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
                        if (gqlResp.ok) {
                            report(true, 'graphql');
                            return;
                        }
                    }

                    // Strategy 3: Static v1.1 REST endpoint fallback (no rotating queryId hash)
                    var restUrl = wantRt
                        ? ('https://x.com/i/api/1.1/statuses/retweet/' + encodeURIComponent(tweetId) + '.json')
                        : ('https://x.com/i/api/1.1/statuses/unretweet/' + encodeURIComponent(tweetId) + '.json');
                    var restResp = await fetch(restUrl, {
                        method: 'POST',
                        credentials: 'include',
                        headers: {
                            'content-type': 'application/x-www-form-urlencoded',
                            'authorization': window.__ptichkaBearer || "$X_WEB_BEARER",
                            'x-csrf-token': ct0,
                            'x-twitter-active-user': 'yes',
                            'x-twitter-auth-type': 'OAuth2Session'
                        },
                        body: 'id=' + encodeURIComponent(tweetId)
                    });
                    if (restResp.ok) {
                        report(true, 'rest');
                    } else if (wantRt) {
                        report(false, 'needs_retweet_intent', 'HTTP ' + restResp.status);
                    } else {
                        report(false, 'rest', 'HTTP ' + restResp.status);
                    }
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

                        var gqlBase = window.__ptichkaGraphQlBase || 'https://x.com/i/api/graphql';
                        var resp = await fetch(gqlBase + '/' + queryId + '/CreateTweet', {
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

    val AUTO_CONFIRM_RETWEET_INTENT_SCRIPT: String = """
        (function() {
            var attempts = 0;
            var timer = setInterval(function() {
                attempts++;
                var btn = document.querySelector('[data-testid="confirmationSheetConfirm"], [data-testid="retweetConfirm"]');
                if (btn) {
                    clearInterval(timer);
                    btn.click();
                    try {
                        window.PtichkaBridge.onActionResult(JSON.stringify({
                            action: 'retweet_intent',
                            ok: true,
                            method: 'dom_intent'
                        }));
                    } catch (e) {}
                } else if (attempts > 25) {
                    clearInterval(timer);
                    try {
                        window.PtichkaBridge.onActionResult(JSON.stringify({
                            action: 'retweet_intent',
                            ok: false,
                            method: 'dom_intent',
                            error: 'Repost confirm button not found'
                        }));
                    } catch (e) {}
                }
            }, 250);
        })();
    """.trimIndent()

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

    fun switchHomeTabScript(tabIndex: Int, tabLabel: String): String {
        val safeLabel = JSONObject.quote(tabLabel)
        return """
            (function() {
                window.scrollTo(0, 0);
                var targetIdx = $tabIndex;
                var target = $safeLabel.toLowerCase();
                var synonyms = targetIdx === 1
                    ? ['following', 'подписки', 'siguiendo', 'abonnements', 'folgend', 'seguendo', 'フォロー中']
                    : ['for you', 'для вас', 'para ti', 'pour vous', 'für dich', 'per te', 'おすすめ'];

                // Prefer the timeline header tablist inside <main> or primaryColumn
                var containers = [
                    document.querySelector('[data-testid="primaryColumn"] [role="tablist"]'),
                    document.querySelector('main [role="tablist"]'),
                    document.querySelector('[role="tablist"]')
                ];
                var tablist = null;
                for (var c = 0; c < containers.length; c++) {
                    if (containers[c]) {
                        tablist = containers[c];
                        break;
                    }
                }
                if (!tablist) return false;

                var tabs = tablist.querySelectorAll('[role="tab"]');
                if (!tabs || tabs.length === 0) return false;

                // 1. Try matching by localized label
                for (var i = 0; i < tabs.length; i++) {
                    var txt = (tabs[i].innerText || '').trim().toLowerCase();
                    if (txt.indexOf(target) !== -1) {
                        tabs[i].click();
                        return true;
                    }
                    for (var s = 0; s < synonyms.length; s++) {
                        if (txt.indexOf(synonyms[s]) !== -1) {
                            tabs[i].click();
                            return true;
                        }
                    }
                }

                // 2. Fallback to exact tab index (0 = For you, 1 = Following)
                if (tabs.length > targetIdx) {
                    tabs[targetIdx].click();
                    return true;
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

    val SCROLL_TO_REPLIES_SCRIPT: String = """
        (function() {
            try {
                window.scrollBy({ top: 680, behavior: 'instant' });
                if (window.__ptichkaScrapeNow) {
                    setTimeout(function() { window.__ptichkaScrapeNow(); }, 600);
                }
            } catch (e) {}
        })();
    """.trimIndent()

    val FETCH_CURRENT_USER_PROFILE_SCRIPT: String = """
        (async function() {
            try {
                var merged = {
                    id: '',
                    name: '',
                    handle: '',
                    email: '',
                    avatarUrl: '',
                    bio: '',
                    followersCount: null,
                    followingCount: null,
                    postsCount: null,
                    language: '',
                    isProtected: false,
                    isVerified: false,
                    joinedDate: ''
                };

                // 1. Read X's embedded __INITIAL_STATE__ if present
                try {
                    var st = window.__INITIAL_STATE__;
                    if (st && st.session && st.session.user_id) {
                        var uid = st.session.user_id;
                        var u = st.entities && st.entities.users && st.entities.users.entities && st.entities.users.entities[uid];
                        if (u) {
                            merged.id = String(uid);
                            merged.name = u.name || merged.name;
                            merged.handle = u.screen_name || merged.handle;
                            merged.avatarUrl = u.profile_image_url_https || merged.avatarUrl;
                            merged.bio = u.description || merged.bio;
                            if (typeof u.followers_count === 'number') merged.followersCount = u.followers_count;
                            if (typeof u.friends_count === 'number') merged.followingCount = u.friends_count;
                            if (typeof u.statuses_count === 'number') merged.postsCount = u.statuses_count;
                            merged.isProtected = !!u.protected;
                            merged.isVerified = !!(u.verified || u.is_blue_verified);
                            merged.joinedDate = u.created_at || merged.joinedDate;
                        }
                    }
                } catch (e) {}

                var ct0 = window.__ptichkaGetCookie ? window.__ptichkaGetCookie('ct0') : '';
                if (ct0) {
                    var headers = {
                        'authorization': window.__ptichkaBearer || "$X_WEB_BEARER",
                        'x-csrf-token': ct0,
                        'x-twitter-active-user': 'yes',
                        'x-twitter-auth-type': 'OAuth2Session'
                    };

                    // 2. Fetch verify_credentials (name, handle, email, bio, counts, avatar, joined)
                    try {
                        var credResp = await fetch('https://x.com/i/api/1.1/account/verify_credentials.json?include_email=true&skip_status=true', {
                            credentials: 'include',
                            headers: headers
                        });
                        if (credResp.ok) {
                            var c = await credResp.json();
                            if (c) {
                                merged.id = c.id_str || merged.id;
                                merged.name = c.name || merged.name;
                                merged.handle = c.screen_name || merged.handle;
                                if (c.email) merged.email = c.email;
                                merged.avatarUrl = c.profile_image_url_https || merged.avatarUrl;
                                merged.bio = c.description || merged.bio;
                                if (typeof c.followers_count === 'number') merged.followersCount = c.followers_count;
                                if (typeof c.friends_count === 'number') merged.followingCount = c.friends_count;
                                if (typeof c.statuses_count === 'number') merged.postsCount = c.statuses_count;
                                merged.isProtected = !!c.protected;
                                merged.isVerified = !!c.verified;
                                merged.joinedDate = c.created_at || merged.joinedDate;
                            }
                        }
                    } catch (e) {}

                    // 3. Fetch account/settings.json (screen_name, language, protected, email/phone hints)
                    try {
                        var setResp = await fetch('https://x.com/i/api/1.1/account/settings.json', {
                            credentials: 'include',
                            headers: headers
                        });
                        if (setResp.ok) {
                            var s = await setResp.json();
                            if (s) {
                                merged.handle = s.screen_name || merged.handle;
                                merged.language = s.language || merged.language;
                                if (typeof s.protected === 'boolean') merged.isProtected = s.protected;
                            }
                        }
                    } catch (e) {}
                }

                // 4. DOM fallback for handle if API didn't return one
                if (!merged.handle && window.__ptichkaDetectProfile) {
                    merged.handle = window.__ptichkaDetectProfile() || '';
                }

                if (merged.handle || merged.name || merged.email) {
                    if (window.PtichkaBridge && window.PtichkaBridge.onCurrentUserProfile) {
                        window.PtichkaBridge.onCurrentUserProfile(JSON.stringify(merged));
                    }
                }
            } catch (e) {}
        })();
    """.trimIndent()

    val SCRAPE_DOM_PROFILE_SCRIPT: String = """
        (function() {
            try {
                var userNameEl = document.querySelector('[data-testid="UserName"]');
                if (!userNameEl) return;
                var rawText = (userNameEl.innerText || '').trim();
                var lines = rawText.split('\n').map(function(l) { return l.trim(); }).filter(Boolean);
                var name = lines[0] || '';
                var handle = '';
                for (var i = 0; i < lines.length; i++) {
                    if (lines[i].indexOf('@') === 0) {
                        handle = lines[i].substring(1);
                        break;
                    }
                }
                if (!handle) {
                    var pathParts = window.location.pathname.split('/').filter(Boolean);
                    if (pathParts.length > 0) handle = pathParts[0];
                }
                if (!handle) return;

                var bioEl = document.querySelector('[data-testid="UserDescription"]');
                var locEl = document.querySelector('[data-testid="UserLocation"]');
                var urlEl = document.querySelector('[data-testid="UserUrl"]');
                var joinEl = document.querySelector('[data-testid="UserJoinDate"]');
                var bannerImg = document.querySelector('a[href$="/header_photo"] img');
                var avatarImg = document.querySelector('a[href$="/photo"] img, [data-testid="UserAvatar-Container-' + handle + '"] img');

                function parseCountFromLink(selector) {
                    var el = document.querySelector(selector);
                    if (!el) return null;
                    var t = (el.innerText || '').trim();
                    var m = t.match(/([\d,.]+)\s*([KMB])?/i);
                    if (!m) return null;
                    var num = parseFloat(m[1].replace(/,/g, ''));
                    if (isNaN(num)) return null;
                    var mult = (m[2] || '').toUpperCase();
                    if (mult === 'K') num *= 1000;
                    else if (mult === 'M') num *= 1000000;
                    else if (mult === 'B') num *= 1000000000;
                    return Math.round(num);
                }

                var unfollowBtn = document.querySelector('[data-testid$="-unfollow"]');
                var result = {
                    name: name || handle,
                    handle: handle,
                    avatarUrl: avatarImg ? (avatarImg.getAttribute('src') || '') : '',
                    bannerUrl: bannerImg ? (bannerImg.getAttribute('src') || '') : '',
                    bio: bioEl ? (bioEl.innerText || '').trim() : '',
                    location: locEl ? (locEl.innerText || '').trim() : '',
                    website: urlEl ? (urlEl.innerText || '').trim() : '',
                    joinedDate: joinEl ? (joinEl.innerText || '').replace(/^Joined\s+/i, '').trim() : '',
                    followersCount: parseCountFromLink('a[href$="/verified_followers"], a[href$="/followers"]'),
                    followingCount: parseCountFromLink('a[href$="/following"]'),
                    isVerified: !!userNameEl.querySelector('[data-testid="icon-verified"]'),
                    isFollowing: !!unfollowBtn
                };

                if (window.PtichkaBridge && window.PtichkaBridge.onDomProfile) {
                    window.PtichkaBridge.onDomProfile(JSON.stringify(result));
                }
            } catch (e) {}
        })();
    """.trimIndent()

    val TOGGLE_FOLLOW_ON_PROFILE_SCRIPT: String = """
        (function() {
            try {
                var followBtn = document.querySelector('[data-testid$="-follow"]');
                if (followBtn) {
                    followBtn.click();
                    if (window.PtichkaBridge && window.PtichkaBridge.onActionResult) {
                        window.PtichkaBridge.onActionResult(JSON.stringify({ action: 'follow', following: true, ok: true }));
                    }
                    return;
                }
                var unfollowBtn = document.querySelector('[data-testid$="-unfollow"]');
                if (unfollowBtn) {
                    unfollowBtn.click();
                    setTimeout(function() {
                        var confirm = document.querySelector('[data-testid="confirmationSheetConfirm"]');
                        if (confirm) confirm.click();
                        if (window.PtichkaBridge && window.PtichkaBridge.onActionResult) {
                            window.PtichkaBridge.onActionResult(JSON.stringify({ action: 'follow', following: false, ok: true }));
                        }
                    }, 350);
                    return;
                }
                if (window.PtichkaBridge && window.PtichkaBridge.onActionResult) {
                    window.PtichkaBridge.onActionResult(JSON.stringify({ action: 'follow', ok: false, error: 'Follow button not ready' }));
                }
            } catch (e) {}
        })();
    """.trimIndent()
}
