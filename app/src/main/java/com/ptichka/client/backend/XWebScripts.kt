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
            window.__ptichkaLastReq = window.__ptichkaLastReq || {};
            window.__ptichkaCursors = window.__ptichkaCursors || {};
            window.__ptichkaBearer = "$X_WEB_BEARER";
            window.__ptichkaGraphQlBase = 'https://x.com/i/api/graphql';
            window.__ptichkaLastFeatures = '';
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
                try {
                    var fIdx = s.indexOf('features=');
                    if (fIdx !== -1) {
                        var fPart = s.substring(fIdx + 9).split('&')[0];
                        if (fPart && fPart.length > 20) {
                            window.__ptichkaLastFeatures = decodeURIComponent(fPart);
                        }
                    }
                } catch (e) {}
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
                if (s.indexOf('/1.1/users/email_phone_info.json') !== -1) {
                    return { queryId: '', opName: 'EmailPhoneInfo' };
                }
                if (s.indexOf('/1.1/account/multi/list.json') !== -1) {
                    return { queryId: '', opName: 'AccountMultiList' };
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

            // Capture live GraphQL request parameters from BOTH GET query strings and POST JSON bodies
            // so pagination and TweetDetail can replay X's exact current queryId + features.
            function captureGraphQlRequest(url, method, bodyInput) {
                try {
                    var s = String(url || '');
                    var info = inspectGraphQlUrl(s);
                    if (!info || !info.opName || !info.queryId) return;
                    recordOp(info);

                    var featuresStr = '';
                    var fieldTogglesStr = '';
                    var m = s.match(/(https?:\/\/[^\/]+(?:\/i\/api)?\/graphql)\/([^\/?]+)\/([^\/?]+)/);
                    var baseUrl = (m && m[1]) ? m[1] : (window.__ptichkaGraphQlBase || 'https://x.com/i/api/graphql');

                    var qIdx = s.indexOf('?');
                    if (qIdx !== -1) {
                        var qs = s.substring(qIdx + 1).split('&');
                        for (var i = 0; i < qs.length; i++) {
                            var kv = qs[i].split('=');
                            if (kv[0] === 'features' && kv[1]) {
                                featuresStr = decodeURIComponent(kv[1]);
                            } else if (kv[0] === 'fieldToggles' && kv[1]) {
                                fieldTogglesStr = decodeURIComponent(kv[1]);
                            }
                        }
                    }

                    if (typeof bodyInput === 'string' && bodyInput.length > 2 && bodyInput.charAt(0) === '{') {
                        try {
                            var parsedBody = JSON.parse(bodyInput);
                            if (parsedBody.features) {
                                featuresStr = typeof parsedBody.features === 'string'
                                    ? parsedBody.features
                                    : JSON.stringify(parsedBody.features);
                            }
                            if (parsedBody.fieldToggles) {
                                fieldTogglesStr = typeof parsedBody.fieldToggles === 'string'
                                    ? parsedBody.fieldToggles
                                    : JSON.stringify(parsedBody.fieldToggles);
                            }
                        } catch (e) {}
                    }

                    if (featuresStr && featuresStr.length > 20) {
                        window.__ptichkaLastFeatures = featuresStr;
                    }

                    var meta = {
                        opName: info.opName,
                        queryId: info.queryId,
                        baseUrl: baseUrl,
                        method: String(method || 'GET').toUpperCase(),
                        features: featuresStr || '',
                        fieldToggles: fieldTogglesStr || ''
                    };
                    window.__ptichkaLastReq[info.opName] = meta;
                    notifyBridge('onGraphQlRequestMeta', info.opName, JSON.stringify(meta));
                } catch (e) {}
            }

            function extractBottomCursorFromObj(rootObj) {
                var bottom = '';
                var showMore = '';
                function walk(node) {
                    if (!node || typeof node !== 'object' || bottom) return;
                    if (Array.isArray(node)) {
                        for (var i = 0; i < node.length; i++) walk(node[i]);
                        return;
                    }
                    if (node.cursorType === 'Bottom' && typeof node.value === 'string' && node.value) {
                        bottom = node.value;
                        return;
                    }
                    if ((node.cursorType === 'ShowMoreThreads' || node.cursorType === 'ShowMore') &&
                        typeof node.value === 'string' && node.value && !showMore) {
                        showMore = node.value;
                    }
                    if (typeof node.entryId === 'string' && node.entryId.indexOf('cursor-bottom-') === 0) {
                        var v = (node.content && node.content.value) ||
                            (node.content && node.content.itemContent && node.content.itemContent.value) || '';
                        if (v) {
                            bottom = v;
                            return;
                        }
                    }
                    var keys = Object.keys(node);
                    for (var k = 0; k < keys.length; k++) {
                        walk(node[keys[k]]);
                    }
                }
                walk(rootObj);
                return bottom || showMore || '';
            }

            // Strip bloated article DraftJS bodies & tracking fields so even X Article
            // quotes and viral TweetDetail threads stay tiny (< 30 KB per chunk) over Android Binder.
            function slimTweetNode(obj) {
                if (!obj || typeof obj !== 'object') return obj;
                try {
                    var clone = JSON.parse(JSON.stringify(obj));
                    function prune(t) {
                        if (!t || typeof t !== 'object') return;
                        delete t.birdwatch_pivot;
                        delete t.grok_analysis_button;
                        delete t.grok_share_attachment;
                        delete t.edit_control;
                        delete t.quick_promote_eligibility;
                        if (t.article && t.article.article_results && t.article.article_results.result) {
                            var ar = t.article.article_results.result;
                            delete ar.content_state;
                            delete ar.content;
                            delete ar.media_entities;
                        }
                        if (t.tweet) prune(t.tweet);
                        if (t.quoted_status_result && t.quoted_status_result.result) {
                            prune(t.quoted_status_result.result);
                        }
                        if (t.legacy && t.legacy.retweeted_status_result && t.legacy.retweeted_status_result.result) {
                            prune(t.legacy.retweeted_status_result.result);
                        }
                    }
                    prune(clone);
                    return clone;
                } catch (e) {
                    return obj;
                }
            }

            function compactGraphQlPayload(rawText, opName) {
                try {
                    var parsed = JSON.parse(rawText);
                    var items = [];
                    var seen = {};
                    var clearCache = rawText.indexOf('"TimelineClearCache"') !== -1;
                    var opLower = String(opName || '').toLowerCase();
                    var isHomeOp = opLower.indexOf('hometimeline') !== -1 ||
                        opLower.indexOf('homelatest') !== -1 ||
                        opLower.indexOf('following') !== -1;

                    // Capture pagination Bottom cursor before trimming payload
                    var bottomCursor = extractBottomCursorFromObj(parsed);
                    if (bottomCursor && opName) {
                        window.__ptichkaCursors[opName] = bottomCursor;
                        notifyBridge('onTimelineCursor', opName, bottomCursor);
                    }

                    function collectModuleTweets(modNode, maxItems) {
                        var modTweets = [];
                        function innerWalk(n) {
                            if (!n || typeof n !== 'object' || modTweets.length >= maxItems) return;
                            if (Array.isArray(n)) {
                                for (var i = 0; i < n.length; i++) innerWalk(n[i]);
                                return;
                            }
                            if (n.promotedMetadata || n.tweetPromotedMetadata) return;
                            if (typeof n.entryId === 'string' && n.entryId.indexOf('promoted-') === 0) return;
                            if (n.tweet_results && n.tweet_results.result) {
                                var r = n.tweet_results.result;
                                var tw = (r.__typename === 'TweetWithVisibilityResults' && r.tweet) ? r.tweet : r;
                                var tid = (tw && (tw.rest_id || (tw.legacy && tw.legacy.id_str))) || '';
                                if (tid && !seen[tid]) {
                                    seen[tid] = true;
                                    modTweets.push({ item: { itemContent: { tweet_results: { result: slimTweetNode(r) } } } });
                                }
                                return;
                            }
                            var ks = Object.keys(n);
                            for (var j = 0; j < ks.length; j++) {
                                if (ks[j] === 'quoted_status_result' || ks[j] === 'retweeted_status_result') continue;
                                innerWalk(n[ks[j]]);
                            }
                        }
                        innerWalk(modNode.items || []);
                        return modTweets;
                    }

                    function walk(node) {
                        if (!node || typeof node !== 'object') return;
                        if (Array.isArray(node)) {
                            for (var i = 0; i < node.length; i++) walk(node[i]);
                            return;
                        }
                        if (node.promotedMetadata || node.tweetPromotedMetadata) return;
                        if (typeof node.entryId === 'string' && node.entryId.indexOf('promoted-') === 0) return;

                        // Preserve TimelineTimelineModule grouping on Home timelines so self-thread
                        // chains (e.g. 1/2 -> 2/2 by the same author) stay linked while 3rd-party replies filter out.
                        if (isHomeOp && node.entryType === 'TimelineTimelineModule' && Array.isArray(node.items)) {
                            var modItems = collectModuleTweets(node, 6);
                            if (modItems.length > 0) {
                                items.push({
                                    entryType: 'TimelineTimelineModule',
                                    items: modItems
                                });
                            }
                            return;
                        }

                        if (node.tweet_results && node.tweet_results.result) {
                            var r = node.tweet_results.result;
                            var tw = (r.__typename === 'TweetWithVisibilityResults' && r.tweet) ? r.tweet : r;
                            var tid = (tw && (tw.rest_id || (tw.legacy && tw.legacy.id_str))) || '';
                            if (tid && !seen[tid]) {
                                seen[tid] = true;
                                items.push({ tweet_results: { result: slimTweetNode(r) } });
                            }
                            return;
                        }
                        var keys = Object.keys(node);
                        for (var k = 0; k < keys.length; k++) {
                            var key = keys[k];
                            if (key === 'quoted_status_result' || key === 'retweeted_status_result') continue;
                            walk(node[key]);
                        }
                    }

                    walk(parsed);
                    if (items.length === 0) return null;
                    return JSON.stringify({
                        clearCache: clearCache,
                        entries: items
                    });
                } catch (e) {
                    return null;
                }
            }

            function maybeForwardPayload(opName, bodyText) {
                if (!bodyText || bodyText.length < 20) return;
                var opLower = String(opName || '').toLowerCase();

                if (opLower === 'accountsettings' ||
                    opLower === 'accountcredentials' ||
                    opLower === 'emailphoneinfo' ||
                    opLower === 'accountmultilist' ||
                    opLower === 'viewer' ||
                    opLower.indexOf('viewer') !== -1) {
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
                    opLower === 'likes' ||
                    opLower === 'resttimeline' ||
                    opLower.indexOf('hometimeline') !== -1 ||
                    opLower.indexOf('homelatest') !== -1 ||
                    opLower.indexOf('followingtimeline') !== -1 ||
                    opLower.indexOf('tweetdetail') !== -1 ||
                    opLower.indexOf('conversation') !== -1 ||
                    opLower.indexOf('usertweets') !== -1 ||
                    opLower.indexOf('likes') !== -1;

                var onStatusPage = false;
                try {
                    onStatusPage = String(window.location ? window.location.pathname : '').indexOf('/status/') !== -1;
                } catch (e) {}

                if ((isFeedOrThreadOrProfileOp || onStatusPage) && bodyText.indexOf('"tweet_results"') !== -1) {
                    var forwardOp = opName || (onStatusPage ? 'TweetDetail' : 'Timeline');
                    // Always compact & stream in slim 10-entry chunks when > 70 KB (also extracts bottom cursor!)
                    if (bodyText.length > 70000) {
                        var compacted = compactGraphQlPayload(bodyText, forwardOp);
                        if (compacted) {
                            try {
                                var obj = JSON.parse(compacted);
                                var list = obj.entries || [];
                                for (var idx = 0; idx < list.length; idx += 10) {
                                    var sliceObj = { entries: list.slice(idx, idx + 10) };
                                    if (idx === 0 && obj.clearCache) {
                                        sliceObj.type = 'TimelineClearCache';
                                    }
                                    notifyBridge('onGraphQlPayload', forwardOp, JSON.stringify(sliceObj));
                                }
                                return;
                            } catch (e) {}
                        }
                    } else {
                        try {
                            var smallParsed = JSON.parse(bodyText);
                            var smallCursor = extractBottomCursorFromObj(smallParsed);
                            if (smallCursor) {
                                window.__ptichkaCursors[forwardOp] = smallCursor;
                                notifyBridge('onTimelineCursor', forwardOp, smallCursor);
                            }
                        } catch (e) {}
                    }
                    notifyBridge('onGraphQlPayload', forwardOp, bodyText);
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
                    if (info) {
                        var method = (init && init.method) || (input && input.method) || 'GET';
                        var bodyArg = (init && typeof init.body === 'string') ? init.body : '';
                        captureGraphQlRequest(url, method, bodyArg);
                    }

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
                this.__ptichkaMethod = String(method || 'GET').toUpperCase();
                this.__ptichkaUrl = String(url || '');
                var info = inspectGraphQlUrl(this.__ptichkaUrl);
                if (info) captureGraphQlRequest(this.__ptichkaUrl, this.__ptichkaMethod, '');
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

            XMLHttpRequest.prototype.send = function(body) {
                var xhr = this;
                var info = inspectGraphQlUrl(xhr.__ptichkaUrl || '');
                if (info) {
                    if (typeof body === 'string' && body.length > 2) {
                        captureGraphQlRequest(xhr.__ptichkaUrl || '', xhr.__ptichkaMethod || 'POST', body);
                    }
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
                        // Prefer the tweet's OWN timestamp status link so replies quoting another post
                        // never accidentally match the quoted post's status ID.
                        var timeEl = art.querySelector('time');
                        var statusLink = timeEl ? timeEl.closest('a[href*="/status/"]') : null;
                        var idMatch = null;
                        if (statusLink) {
                            var h0 = statusLink.getAttribute('href') || '';
                            idMatch = h0.match(/\/([^\/]+)\/status\/(\d+)/);
                        }
                        if (!idMatch) {
                            var statusLinks = art.querySelectorAll('a[href*="/status/"]');
                            for (var sl = 0; sl < statusLinks.length; sl++) {
                                if (statusLinks[sl].closest('div[role="link"][tabindex="0"]')) continue;
                                var h = statusLinks[sl].getAttribute('href') || '';
                                var m = h.match(/\/([^\/]+)\/status\/(\d+)/);
                                if (m) {
                                    statusLink = statusLinks[sl];
                                    idMatch = m;
                                    break;
                                }
                            }
                        }
                        if (!idMatch) continue;

                        var handle = idMatch[1];
                        var id = idMatch[2];
                        if (seen[id]) continue;
                        seen[id] = true;

                        var quoteBox = art.querySelector('div[role="link"][tabindex="0"]');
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
                        var textEls = art.querySelectorAll('[data-testid="tweetText"]');
                        var text = '';
                        for (var te = 0; te < textEls.length; te++) {
                            if (quoteBox && quoteBox.contains(textEls[te])) continue;
                            text = (textEls[te].innerText || '').trim();
                            break;
                        }
                        var relTime = timeEl ? (timeEl.innerText || '').trim() : '';
                        var isoTime = timeEl ? (timeEl.getAttribute('datetime') || '') : '';

                        var likeBtn = art.querySelector('[data-testid="like"], [data-testid="unlike"]');
                        var isLiked = likeBtn ? likeBtn.getAttribute('data-testid') === 'unlike' : false;
                        var rtBtn = art.querySelector('[data-testid="retweet"], [data-testid="unretweet"]');
                        var isRetweeted = rtBtn ? rtBtn.getAttribute('data-testid') === 'unretweet' : false;
                        var replyBtn = art.querySelector('[data-testid="reply"]');

                        function parseCount(el) {
                            if (!el) return 0;
                            var txt = (el.innerText || '').trim();
                            if (txt) {
                                var tm = txt.match(/^([\d,.]+)\s*([KMB])?$/i);
                                if (tm) {
                                    var n = parseFloat(tm[1].replace(/,/g, ''));
                                    if (!isNaN(n)) {
                                        var mu = (tm[2] || '').toUpperCase();
                                        if (mu === 'K') n *= 1000;
                                        else if (mu === 'M') n *= 1000000;
                                        else if (mu === 'B') n *= 1000000000;
                                        return Math.round(n);
                                    }
                                }
                            }
                            var label = el.getAttribute('aria-label') || '';
                            var cm = label.match(/([\d,.]+)\s*([KMB])(?![A-Za-z])/i) || label.match(/([\d,.]+)/);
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
                        var seenMedia = {};
                        function addDomPhoto(src, alt) {
                            if (!src || src.indexOf('pbs.twimg.com') === -1) return;
                            if (src.indexOf('profile_images') !== -1 || src.indexOf('/emoji/') !== -1) return;
                            var key = src.split('?')[0];
                            if (seenMedia[key]) return;
                            seenMedia[key] = true;
                            media.push({
                                type: 'photo',
                                url: src,
                                thumbnailUrl: src,
                                alt: alt || ''
                            });
                        }
                        var imgs = art.querySelectorAll('[data-testid="tweetPhoto"] img, a[href*="/photo/"] img, [data-testid="card.layoutLarge.media"] img, img[src*="pbs.twimg.com/media/"]');
                        for (var j = 0; j < imgs.length; j++) {
                            if (quoteBox && quoteBox.contains(imgs[j])) continue;
                            addDomPhoto(imgs[j].getAttribute('src'), imgs[j].getAttribute('alt') || '');
                        }
                        if (media.length === 0) {
                            var bgDivs = art.querySelectorAll('div[style*="pbs.twimg.com/media/"]');
                            for (var bd = 0; bd < bgDivs.length; bd++) {
                                if (quoteBox && quoteBox.contains(bgDivs[bd])) continue;
                                var st = bgDivs[bd].getAttribute('style') || '';
                                var bm = st.match(/url\(["']?(https:\/\/pbs\.twimg\.com\/media\/[^"')]+)["']?\)/);
                                if (bm && bm[1]) addDomPhoto(bm[1], '');
                            }
                        }
                        var videos = art.querySelectorAll('video');
                        for (var v = 0; v < videos.length; v++) {
                            if (quoteBox && quoteBox.contains(videos[v])) continue;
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

                        // Extract nested Quoted Tweet (including X Articles) from DOM
                        var quotedTweet = null;
                        if (quoteBox) {
                            var qUserEl = quoteBox.querySelector('[data-testid="User-Name"]');
                            var qTextEl = quoteBox.querySelector('[data-testid="tweetText"]');
                            var qImg = quoteBox.querySelector('img[src*="pbs.twimg.com/media/"]');
                            var qAv = quoteBox.querySelector('img[src*="profile_images"]');
                            var qName = '';
                            var qHandle = '';
                            if (qUserEl) {
                                var qRaw = (qUserEl.innerText || '').trim();
                                var qParts = qRaw.split('\n').map(function(x){return x.trim();}).filter(Boolean);
                                qName = qParts[0] || '';
                                for (var qp = 0; qp < qParts.length; qp++) {
                                    if (qParts[qp].indexOf('@') === 0) { qHandle = qParts[qp].substring(1); break; }
                                }
                            }
                            var qText = qTextEl ? (qTextEl.innerText || '').trim() : '';
                            if (!qText) {
                                // Fallback for quoted X Articles / link cards inside quoteBox
                                var qAll = (quoteBox.innerText || '').trim();
                                if (qUserEl) qAll = qAll.replace((qUserEl.innerText || '').trim(), '').trim();
                                qText = qAll.substring(0, 280);
                            }
                            if (qHandle || qText || qImg) {
                                quotedTweet = {
                                    id: '',
                                    name: qName || qHandle || 'Quoted post',
                                    handle: qHandle || 'x',
                                    avatarUrl: qAv ? (qAv.getAttribute('src') || '') : '',
                                    text: qText,
                                    thumbnailUrl: qImg ? (qImg.getAttribute('src') || '') : '',
                                    isVerified: !!quoteBox.querySelector('[data-testid="icon-verified"]')
                                };
                            }
                        }

                        var socialCtx = art.querySelector('[data-testid="socialContext"]');
                        var repostedBy = socialCtx ? (socialCtx.innerText || '').replace(/reposted/i, '').trim() : '';

                        if (!text && media.length === 0 && !quotedTweet) continue;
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
                            quotedTweet: quotedTweet,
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
                                    var confirmBtn = document.querySelector(confirmSel) ||
                                        document.querySelector('[role="menuitem"]');
                                    if (confirmBtn) {
                                        clearInterval(t);
                                        confirmBtn.click();
                                        resolve(true);
                                    } else if (tries >= 14) {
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

                // Strategy 2: Execute GraphQL mutation using live harvested queryId across both X hosts
                try {
                    if (window.__ptichkaHarvestOps) window.__ptichkaHarvestOps();
                    var ct0 = window.__ptichkaGetCookie ? window.__ptichkaGetCookie('ct0') : '';
                    if (!ct0) {
                        report(false, 'graphql', 'Not signed in');
                        return;
                    }
                    var opName = wantRt ? 'CreateRetweet' : 'DeleteRetweet';
                    var queryId = window.__ptichkaOps && window.__ptichkaOps[opName];
                    var bases = [
                        window.__ptichkaGraphQlBase || 'https://x.com/i/api/graphql',
                        'https://x.com/i/api/graphql',
                        'https://api.x.com/graphql'
                    ];
                    var variables = wantRt
                        ? { tweet_id: tweetId, dark_request: false }
                        : { source_tweet_id: tweetId, dark_request: false };

                    if (queryId) {
                        var tried = {};
                        for (var b = 0; b < bases.length; b++) {
                            var base = bases[b];
                            if (tried[base]) continue;
                            tried[base] = true;
                            try {
                                var gqlResp = await fetch(base + '/' + queryId + '/' + opName, {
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
                            } catch (e) {}
                        }
                    }

                    // Strategy 3: Delegate to X's native web intent / status DOM confirm (zero rotating queryId)
                    report(false, wantRt ? 'needs_retweet_intent' : 'needs_unretweet_status', '');
                } catch (e) {
                    report(false, wantRt ? 'needs_retweet_intent' : 'needs_unretweet_status', String(e));
                }
            })();
        """.trimIndent()
    }

    fun deleteTweetScript(tweetId: String): String {
        val safeId = JSONObject.quote(tweetId)
        return """
            (async function() {
                var tweetId = $safeId;
                function report(ok, method, err) {
                    try {
                        window.PtichkaBridge.onActionResult(JSON.stringify({
                            action: 'delete',
                            tweetId: tweetId,
                            ok: ok,
                            method: method || '',
                            error: err || ''
                        }));
                    } catch (e) {}
                }

                // Strategy 1: Live harvested DeleteTweet GraphQL mutation
                try {
                    if (window.__ptichkaHarvestOps) window.__ptichkaHarvestOps();
                    var ct0 = window.__ptichkaGetCookie ? window.__ptichkaGetCookie('ct0') : '';
                    var queryId = window.__ptichkaOps && window.__ptichkaOps['DeleteTweet'];
                    if (ct0 && queryId) {
                        var bases = [
                            window.__ptichkaGraphQlBase || 'https://x.com/i/api/graphql',
                            'https://x.com/i/api/graphql',
                            'https://api.x.com/graphql'
                        ];
                        var tried = {};
                        for (var b = 0; b < bases.length; b++) {
                            var base = bases[b];
                            if (tried[base]) continue;
                            tried[base] = true;
                            try {
                                var resp = await fetch(base + '/' + queryId + '/DeleteTweet', {
                                    method: 'POST',
                                    credentials: 'include',
                                    headers: {
                                        'content-type': 'application/json',
                                        'authorization': window.__ptichkaBearer || "$X_WEB_BEARER",
                                        'x-csrf-token': ct0,
                                        'x-twitter-active-user': 'yes',
                                        'x-twitter-auth-type': 'OAuth2Session'
                                    },
                                    body: JSON.stringify({
                                        variables: { tweet_id: tweetId, dark_request: false },
                                        queryId: queryId
                                    })
                                });
                                if (resp.ok) {
                                    report(true, 'graphql');
                                    return;
                                }
                            } catch (e) {}
                        }
                    }
                } catch (e) {}

                // Strategy 2: DOM caret -> Delete -> Confirm on mounted article
                try {
                    var link = document.querySelector('article[data-testid="tweet"] a[href*="/status/' + tweetId + '"]');
                    var art = link ? link.closest('article[data-testid="tweet"]') : null;
                    var caret = art ? art.querySelector('[data-testid="caret"]') : null;
                    if (caret) {
                        caret.click();
                        var deleted = await new Promise(function(resolve) {
                            var tries = 0;
                            var t = setInterval(function() {
                                tries++;
                                var items = document.querySelectorAll('[role="menuitem"]');
                                for (var i = 0; i < items.length; i++) {
                                    var txt = (items[i].innerText || '').toLowerCase();
                                    if (txt.indexOf('delete') !== -1 || txt.indexOf('удалить') !== -1 || txt.indexOf('eliminar') !== -1 || txt.indexOf('supprimer') !== -1) {
                                        clearInterval(t);
                                        items[i].click();
                                        setTimeout(function() {
                                            var confirm = document.querySelector('[data-testid="confirmationSheetConfirm"]');
                                            if (confirm) confirm.click();
                                            resolve(!!confirm);
                                        }, 300);
                                        return;
                                    }
                                }
                                if (tries >= 14) {
                                    clearInterval(t);
                                    resolve(false);
                                }
                            }, 90);
                        });
                        if (deleted) {
                            report(true, 'dom');
                            return;
                        }
                    }
                } catch (e) {}

                // Strategy 3: Navigate to status page & delete via DOM
                report(false, 'needs_delete_status', '');
            })();
        """.trimIndent()
    }

    fun fetchTimelinePageScript(
        opName: String,
        fallbackQueryId: String,
        method: String,
        featuresJson: String,
        fieldTogglesJson: String,
        cursor: String,
        count: Int = 25
    ): String {
        val safeOp = JSONObject.quote(opName)
        val safeQid = JSONObject.quote(fallbackQueryId)
        val safeMethod = JSONObject.quote(method.uppercase())
        val safeFeatures = JSONObject.quote(featuresJson)
        val safeFieldToggles = JSONObject.quote(fieldTogglesJson)
        val safeCursor = JSONObject.quote(cursor)
        return """
            (async function() {
                var opName = $safeOp;
                function report(ok, status) {
                    try {
                        if (window.PtichkaBridge && window.PtichkaBridge.onPaginationResult) {
                            window.PtichkaBridge.onPaginationResult(opName, !!ok, status || 0);
                        }
                    } catch (e) {}
                }
                try {
                    if (window.__ptichkaHarvestOps) window.__ptichkaHarvestOps();
                    var ct0 = window.__ptichkaGetCookie ? window.__ptichkaGetCookie('ct0') : '';
                    var saved = (window.__ptichkaLastReq && window.__ptichkaLastReq[opName]) || null;
                    var queryId = (saved && saved.queryId) ||
                        (window.__ptichkaOps && window.__ptichkaOps[opName]) ||
                        $safeQid;
                    var cursorVal = $safeCursor || (window.__ptichkaCursors && window.__ptichkaCursors[opName]) || '';
                    if (!ct0 || !queryId || !cursorVal) {
                        report(false, 0);
                        return;
                    }

                    var featuresStr = (saved && saved.features) || $safeFeatures || window.__ptichkaLastFeatures || '';
                    var featuresObj = {};
                    if (featuresStr) {
                        try { featuresObj = JSON.parse(featuresStr); } catch (e) {}
                    }
                    var variablesObj = {
                        count: $count,
                        cursor: cursorVal,
                        includePromotedContent: false,
                        latestControlAvailable: true,
                        requestContext: 'ptr',
                        seenTweetIds: []
                    };
                    var reqMethod = (saved && saved.method) || $safeMethod || 'POST';
                    var base = (saved && saved.baseUrl) || window.__ptichkaGraphQlBase || 'https://x.com/i/api/graphql';
                    var headers = {
                        'authorization': window.__ptichkaBearer || "$X_WEB_BEARER",
                        'x-csrf-token': ct0,
                        'x-twitter-active-user': 'yes',
                        'x-twitter-auth-type': 'OAuth2Session',
                        'x-twitter-client-language': 'en'
                    };

                    var resp;
                    if (reqMethod === 'POST') {
                        headers['content-type'] = 'application/json';
                        var bodyObj = {
                            variables: variablesObj,
                            features: featuresObj,
                            queryId: queryId
                        };
                        var ftStr = (saved && saved.fieldToggles) || $safeFieldToggles || '';
                        if (ftStr) {
                            try { bodyObj.fieldToggles = JSON.parse(ftStr); } catch (e) {}
                        }
                        resp = await fetch(base + '/' + queryId + '/' + opName, {
                            method: 'POST',
                            credentials: 'include',
                            headers: headers,
                            body: JSON.stringify(bodyObj)
                        });
                    } else {
                        var url = base + '/' + queryId + '/' + opName +
                            '?variables=' + encodeURIComponent(JSON.stringify(variablesObj)) +
                            '&features=' + encodeURIComponent(JSON.stringify(featuresObj));
                        resp = await fetch(url, {
                            method: 'GET',
                            credentials: 'include',
                            headers: headers
                        });
                    }
                    report(resp && resp.ok, resp ? resp.status : 0);
                } catch (e) {
                    report(false, 0);
                }
            })();
        """.trimIndent()
    }

    fun fetchTweetDetailDirectScript(
        tweetId: String,
        fallbackQueryId: String = "",
        featuresJson: String = "",
        fieldTogglesJson: String = "",
        cursor: String = ""
    ): String {
        val safeId = JSONObject.quote(tweetId)
        val safeQid = JSONObject.quote(fallbackQueryId)
        val safeFeatures = JSONObject.quote(featuresJson)
        val safeFieldToggles = JSONObject.quote(fieldTogglesJson)
        val safeCursor = JSONObject.quote(cursor)
        return """
            (async function() {
                var tweetId = $safeId;
                function report(ok, status) {
                    try {
                        if (window.PtichkaBridge && window.PtichkaBridge.onDetailFetchResult) {
                            window.PtichkaBridge.onDetailFetchResult(tweetId, !!ok, status || 0);
                        }
                    } catch (e) {}
                }
                try {
                    if (window.__ptichkaHarvestOps) window.__ptichkaHarvestOps();
                    var ct0 = window.__ptichkaGetCookie ? window.__ptichkaGetCookie('ct0') : '';
                    var saved = (window.__ptichkaLastReq && window.__ptichkaLastReq['TweetDetail']) || null;
                    var queryId = (saved && saved.queryId) ||
                        (window.__ptichkaOps && window.__ptichkaOps['TweetDetail']) ||
                        $safeQid;
                    if (!ct0 || !queryId) {
                        report(false, 0);
                        return;
                    }

                    var variablesObj = {
                        focalTweetId: tweetId,
                        with_rux_injections: false,
                        rankingMode: 'Relevance',
                        includePromotedContent: false,
                        withCommunity: true,
                        withQuickPromoteEligibilityTweetFields: true,
                        withBirdwatchNotes: true,
                        withVoice: true
                    };
                    var cursorVal = $safeCursor;
                    if (cursorVal) {
                        variablesObj.cursor = cursorVal;
                    }
                    var variables = JSON.stringify(variablesObj);

                    // Prefer X's exact captured TweetDetail features, else merge live feature switches + defaults
                    var features = (saved && saved.features) || $safeFeatures || '';
                    if (!features || features.length < 20) {
                        var defaults = {
                            rweb_video_screen_enabled: false,
                            profile_label_improvements_pcf_label_in_post_enabled: true,
                            rweb_tipjar_consumption_enabled: true,
                            responsive_web_graphql_exclude_directive_enabled: true,
                            verified_phone_label_enabled: false,
                            creator_subscriptions_tweet_preview_api_enabled: true,
                            responsive_web_graphql_timeline_navigation_enabled: true,
                            responsive_web_graphql_skip_user_profile_image_extensions_enabled: false,
                            premium_content_api_read_enabled: false,
                            communities_web_enable_tweet_community_results_fetch: true,
                            c9s_tweet_anatomy_moderator_badge_enabled: true,
                            responsive_web_grok_analyze_button_fetch_trends_enabled: false,
                            responsive_web_grok_analyze_post_followups_enabled: false,
                            responsive_web_jetfuel_frame: false,
                            responsive_web_grok_share_attachment_enabled: true,
                            articles_preview_enabled: true,
                            responsive_web_edit_tweet_api_enabled: true,
                            graphql_is_translatable_rweb_tweet_is_translatable_enabled: true,
                            view_counts_everywhere_api_enabled: true,
                            longform_notetweets_consumption_enabled: true,
                            responsive_web_twitter_article_tweet_consumption_enabled: true,
                            tweet_awards_web_tipping_enabled: false,
                            responsive_web_grok_show_grok_translated_post: false,
                            responsive_web_grok_analysis_button_from_backend: false,
                            creator_subscriptions_quote_tweet_preview_enabled: false,
                            freedom_of_speech_not_reach_fetch_enabled: true,
                            standardized_nudges_misinfo: true,
                            tweet_with_visibility_results_prefer_gql_limited_actions_policy_enabled: true,
                            longform_notetweets_rich_text_read_enabled: true,
                            longform_notetweets_inline_media_enabled: true,
                            responsive_web_grok_image_annotation_enabled: false,
                            rweb_video_timestamps_enabled: true,
                            responsive_web_enhance_cards_enabled: false
                        };
                        if (window.__ptichkaLastFeatures) {
                            try {
                                var live = JSON.parse(window.__ptichkaLastFeatures);
                                var ks = Object.keys(live);
                                for (var i = 0; i < ks.length; i++) defaults[ks[i]] = live[ks[i]];
                            } catch (e) {}
                        }
                        features = JSON.stringify(defaults);
                    }
                    var fieldToggles = (saved && saved.fieldToggles) || $safeFieldToggles || JSON.stringify({
                        withArticleRichContentState: false,
                        withArticlePlainText: false,
                        withGrokAnalyze: false,
                        withDisallowedReplyControls: false
                    });

                    var bases = [
                        (saved && saved.baseUrl) || window.__ptichkaGraphQlBase || 'https://x.com/i/api/graphql',
                        'https://x.com/i/api/graphql',
                        'https://api.x.com/graphql'
                    ];
                    var tried = {};
                    var lastStatus = 0;
                    for (var b = 0; b < bases.length; b++) {
                        var base = bases[b];
                        if (tried[base]) continue;
                        tried[base] = true;
                        try {
                            var url = base + '/' + queryId + '/TweetDetail?variables=' +
                                encodeURIComponent(variables) + '&features=' +
                                encodeURIComponent(features) + '&fieldToggles=' +
                                encodeURIComponent(fieldToggles);
                            var resp = await fetch(url, {
                                method: 'GET',
                                credentials: 'include',
                                headers: {
                                    'authorization': window.__ptichkaBearer || "$X_WEB_BEARER",
                                    'x-csrf-token': ct0,
                                    'x-twitter-active-user': 'yes',
                                    'x-twitter-auth-type': 'OAuth2Session',
                                    'x-twitter-client-language': 'en'
                                }
                            });
                            lastStatus = resp ? resp.status : 0;
                            if (resp && resp.ok) {
                                report(true, lastStatus);
                                return;
                            }
                        } catch (e) {}
                    }
                    report(false, lastStatus);
                } catch (e) {
                    report(false, 0);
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
                var btn = document.querySelector('[data-testid="confirmationSheetConfirm"], [data-testid="retweetConfirm"], [role="dialog"] button[role="button"]');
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
                } else if (attempts > 30) {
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

    val AUTO_UNRETWEET_ON_STATUS_SCRIPT: String = """
        (function() {
            var attempts = 0;
            var timer = setInterval(function() {
                attempts++;
                var btn = document.querySelector('[data-testid="unretweet"]');
                if (btn) {
                    clearInterval(timer);
                    btn.click();
                    setTimeout(function() {
                        var confirm = document.querySelector('[data-testid="unretweetConfirm"], [role="menuitem"]');
                        if (confirm) confirm.click();
                        try {
                            window.PtichkaBridge.onActionResult(JSON.stringify({
                                action: 'retweet_intent',
                                ok: !!confirm,
                                method: 'dom_status'
                            }));
                        } catch (e) {}
                    }, 300);
                } else if (attempts > 25) {
                    clearInterval(timer);
                    try {
                        window.PtichkaBridge.onActionResult(JSON.stringify({
                            action: 'retweet_intent',
                            ok: false,
                            method: 'dom_status',
                            error: 'Unrepost button not found'
                        }));
                    } catch (e) {}
                }
            }, 250);
        })();
    """.trimIndent()

    val AUTO_DELETE_ON_STATUS_SCRIPT: String = """
        (function() {
            var attempts = 0;
            var timer = setInterval(function() {
                attempts++;
                var caret = document.querySelector('article[data-testid="tweet"] [data-testid="caret"]');
                if (caret) {
                    clearInterval(timer);
                    caret.click();
                    setTimeout(function() {
                        var items = document.querySelectorAll('[role="menuitem"]');
                        for (var i = 0; i < items.length; i++) {
                            var txt = (items[i].innerText || '').toLowerCase();
                            if (txt.indexOf('delete') !== -1 || txt.indexOf('удалить') !== -1 || txt.indexOf('eliminar') !== -1 || txt.indexOf('supprimer') !== -1) {
                                items[i].click();
                                setTimeout(function() {
                                    var confirm = document.querySelector('[data-testid="confirmationSheetConfirm"]');
                                    if (confirm) confirm.click();
                                    try {
                                        window.PtichkaBridge.onActionResult(JSON.stringify({
                                            action: 'delete_status',
                                            ok: !!confirm,
                                            method: 'dom_status'
                                        }));
                                    } catch (e) {}
                                }, 350);
                                return;
                            }
                        }
                    }, 350);
                } else if (attempts > 25) {
                    clearInterval(timer);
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
            try {
                var step = 0;
                var timer = setInterval(function() {
                    step++;
                    var docHeight = Math.max(
                        document.body ? document.body.scrollHeight : 0,
                        document.documentElement ? document.documentElement.scrollHeight : 0,
                        3000
                    );
                    if (step === 1) {
                        window.scrollTo(0, Math.max(window.scrollY + 2400, docHeight - 900));
                    } else {
                        window.scrollTo(0, docHeight);
                    }
                    if (window.__ptichkaScrapeNow) window.__ptichkaScrapeNow();
                    if (step >= 3) clearInterval(timer);
                }, 420);
            } catch (e) {}
        })();
    """.trimIndent()

    val SCROLL_TO_REPLIES_SCRIPT: String = """
        (function() {
            try {
                var step = 0;
                var timer = setInterval(function() {
                    step++;
                    var articles = document.querySelectorAll('article[data-testid="tweet"]');
                    if (articles.length >= 1) {
                        var maxScroll = Math.min(Math.max(document.body.scrollHeight, 2600), 3800);
                        var targetY = Math.min(step * 680, maxScroll);
                        window.scrollTo(0, targetY);
                        if (window.__ptichkaScrapeNow) window.__ptichkaScrapeNow();
                        if (articles.length >= 4 || step >= 7) {
                            clearInterval(timer);
                            setTimeout(function() {
                                if (window.__ptichkaScrapeNow) window.__ptichkaScrapeNow();
                            }, 700);
                        }
                    } else if (step >= 18) {
                        clearInterval(timer);
                    }
                }, 480);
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

                // 0. Extract numeric user id from twid cookie (u=123456)
                try {
                    var twid = window.__ptichkaGetCookie ? window.__ptichkaGetCookie('twid') : '';
                    var twMatch = twid.match(/u=(\d+)/);
                    if (twMatch && twMatch[1]) {
                        merged.id = twMatch[1];
                    }
                } catch (e) {}

                // 1. Read X's __INITIAL_STATE__ (live or embedded inline <script> tag before React deleted it)
                try {
                    var st = window.__INITIAL_STATE__;
                    if (st && st.session && st.session.user_id) {
                        var uid = String(st.session.user_id);
                        merged.id = uid;
                        var u = st.entities && st.entities.users && st.entities.users.entities && st.entities.users.entities[uid];
                        if (u) {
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
                    if (!merged.handle) {
                        var scripts = document.querySelectorAll('script');
                        for (var si = 0; si < scripts.length; si++) {
                            var sc = scripts[si].textContent || '';
                            if (sc.indexOf('__INITIAL_STATE__') === -1) continue;
                            if (merged.id) {
                                var uidIdx = sc.indexOf('"' + merged.id + '":{');
                                if (uidIdx !== -1) {
                                    var snippet = sc.substring(uidIdx, uidIdx + 2400);
                                    var snM = snippet.match(/"screen_name"\s*:\s*"([^"]+)"/);
                                    var nmM = snippet.match(/"name"\s*:\s*"([^"]+)"/);
                                    var avM = snippet.match(/"profile_image_url_https"\s*:\s*"([^"]+)"/);
                                    var fcM = snippet.match(/"followers_count"\s*:\s*(\d+)/);
                                    var frM = snippet.match(/"friends_count"\s*:\s*(\d+)/);
                                    var stM = snippet.match(/"statuses_count"\s*:\s*(\d+)/);
                                    if (snM) merged.handle = snM[1];
                                    if (nmM) merged.name = nmM[1];
                                    if (avM) merged.avatarUrl = avM[1].replace(/\\\//g, '/');
                                    if (fcM) merged.followersCount = parseInt(fcM[1], 10);
                                    if (frM) merged.followingCount = parseInt(frM[1], 10);
                                    if (stM) merged.postsCount = parseInt(stM[1], 10);
                                }
                            }
                            if (!merged.handle) {
                                var anySn = sc.match(/"screen_name"\s*:\s*"([A-Za-z0-9_]{1,20})"/);
                                if (anySn) merged.handle = anySn[1];
                            }
                        }
                    }
                } catch (e) {}

                var ct0 = window.__ptichkaGetCookie ? window.__ptichkaGetCookie('ct0') : '';
                if (ct0) {
                    var headers = {
                        'authorization': window.__ptichkaBearer || "$X_WEB_BEARER",
                        'x-csrf-token': ct0,
                        'x-twitter-active-user': 'yes',
                        'x-twitter-auth-type': 'OAuth2Session',
                        'x-twitter-client-language': 'en'
                    };

                    async function tryJson(urls) {
                        for (var i = 0; i < urls.length; i++) {
                            try {
                                var r = await fetch(urls[i], { credentials: 'include', headers: headers });
                                if (r.ok) return await r.json();
                            } catch (e) {}
                        }
                        return null;
                    }

                    // 2. Fetch account/settings.json (reliable screen_name, language, protected)
                    var settings = await tryJson([
                        'https://x.com/i/api/1.1/account/settings.json',
                        'https://api.x.com/1.1/account/settings.json'
                    ]);
                    if (settings) {
                        if (settings.screen_name) merged.handle = settings.screen_name;
                        if (settings.language) merged.language = settings.language;
                        if (typeof settings.protected === 'boolean') merged.isProtected = settings.protected;
                    }

                    // 3. Fetch email_phone_info.json (real account email on X web!)
                    var emailInfo = await tryJson([
                        'https://x.com/i/api/1.1/users/email_phone_info.json',
                        'https://api.x.com/1.1/users/email_phone_info.json'
                    ]);
                    if (emailInfo && Array.isArray(emailInfo.emails) && emailInfo.emails.length > 0) {
                        merged.email = emailInfo.emails[0].email || merged.email;
                    }

                    // 4. Fetch account/multi/list.json (returns logged-in account name, screen_name, avatar!)
                    var multi = await tryJson([
                        'https://x.com/i/api/1.1/account/multi/list.json',
                        'https://api.x.com/1.1/account/multi/list.json'
                    ]);
                    if (multi && Array.isArray(multi.users) && multi.users.length > 0) {
                        var activeU = multi.users[0];
                        for (var mi = 0; mi < multi.users.length; mi++) {
                            if (merged.id && String(multi.users[mi].user_id) === merged.id) {
                                activeU = multi.users[mi];
                                break;
                            }
                        }
                        if (activeU) {
                            merged.id = String(activeU.user_id || merged.id);
                            merged.name = activeU.name || merged.name;
                            merged.handle = activeU.screen_name || merged.handle;
                            merged.avatarUrl = activeU.avatar_image_url || merged.avatarUrl;
                        }
                    }

                    // 5. Fetch verify_credentials as bonus source
                    var cred = await tryJson([
                        'https://x.com/i/api/1.1/account/verify_credentials.json?include_email=true&skip_status=true'
                    ]);
                    if (cred) {
                        merged.id = cred.id_str || merged.id;
                        merged.name = cred.name || merged.name;
                        merged.handle = cred.screen_name || merged.handle;
                        if (cred.email) merged.email = cred.email;
                        merged.avatarUrl = cred.profile_image_url_https || merged.avatarUrl;
                        merged.bio = cred.description || merged.bio;
                        if (typeof cred.followers_count === 'number') merged.followersCount = cred.followers_count;
                        if (typeof cred.friends_count === 'number') merged.followingCount = cred.friends_count;
                        if (typeof cred.statuses_count === 'number') merged.postsCount = cred.statuses_count;
                        merged.isProtected = !!cred.protected;
                        merged.isVerified = !!cred.verified;
                        merged.joinedDate = cred.created_at || merged.joinedDate;
                    }

                    // 6. If we have screen_name (or id) but still lack bio/followers, query live GraphQL UserByScreenName
                    if (merged.handle && merged.followersCount === null) {
                        if (window.__ptichkaHarvestOps) window.__ptichkaHarvestOps();
                        var qid = window.__ptichkaOps && window.__ptichkaOps['UserByScreenName'];
                        if (qid) {
                            var gqlBase = window.__ptichkaGraphQlBase || 'https://x.com/i/api/graphql';
                            var vars = encodeURIComponent(JSON.stringify({ screen_name: merged.handle, withSafetyModeUserFields: true }));
                            var feats = encodeURIComponent(JSON.stringify({
                                hidden_profile_subscriptions_enabled: true,
                                responsive_web_graphql_exclude_directive_enabled: true,
                                verified_phone_label_enabled: false,
                                subscriptions_verification_info_is_identity_verified_enabled: true,
                                subscriptions_verification_info_verified_since_enabled: true,
                                highlights_tweets_tab_ui_enabled: true,
                                responsive_web_twitter_article_notes_tab_enabled: true,
                                creator_subscriptions_tweet_preview_api_enabled: true,
                                responsive_web_graphql_skip_user_profile_image_extensions_enabled: false,
                                responsive_web_graphql_timeline_navigation_enabled: true
                            }));
                            var profResp = await tryJson([gqlBase + '/' + qid + '/UserByScreenName?variables=' + vars + '&features=' + feats]);
                            var uRes = profResp && profResp.data && profResp.data.user && profResp.data.user.result;
                            if (uRes) {
                                var leg = uRes.legacy || {};
                                var core = uRes.core || {};
                                merged.id = uRes.rest_id || merged.id;
                                merged.name = core.name || leg.name || merged.name;
                                merged.handle = core.screen_name || leg.screen_name || merged.handle;
                                merged.avatarUrl = (uRes.avatar && uRes.avatar.image_url) || leg.profile_image_url_https || merged.avatarUrl;
                                merged.bio = leg.description || merged.bio;
                                if (typeof leg.followers_count === 'number') merged.followersCount = leg.followers_count;
                                if (typeof leg.friends_count === 'number') merged.followingCount = leg.friends_count;
                                if (typeof leg.statuses_count === 'number') merged.postsCount = leg.statuses_count;
                                merged.isVerified = !!(uRes.is_blue_verified || leg.verified);
                                merged.joinedDate = core.created_at || leg.created_at || merged.joinedDate;
                            }
                        }
                    }
                }

                // 7. DOM fallback (mobile & desktop)
                if (!merged.handle && window.__ptichkaDetectProfile) {
                    merged.handle = window.__ptichkaDetectProfile() || '';
                }
                if (!merged.avatarUrl) {
                    var mobAv = document.querySelector('[data-testid="DashButton_ProfileIcon_Link"] img');
                    if (mobAv) merged.avatarUrl = mobAv.getAttribute('src') || '';
                }

                if (merged.handle || merged.name || merged.email || merged.id) {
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
