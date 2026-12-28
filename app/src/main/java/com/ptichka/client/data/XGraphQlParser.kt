package com.ptichka.client.data

import com.ptichka.client.model.CurrentUserProfile
import com.ptichka.client.model.MediaItem
import com.ptichka.client.model.MediaType
import com.ptichka.client.model.QuotedTweet
import com.ptichka.client.model.Tweet
import com.ptichka.client.model.TweetAuthor
import com.ptichka.client.model.UserProfile
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit

object XGraphQlParser {
    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    private val twitterDateFormat = SimpleDateFormat("EEE MMM dd HH:mm:ss Z yyyy", Locale.ENGLISH)
    private val shortDateFormat = SimpleDateFormat("MMM d", Locale.ENGLISH)

    fun parseTweetsFromGraphQl(
        rawJson: String,
        hidePromoted: Boolean = true,
        primaryEntryOnlyForModules: Boolean = false,
        nowMs: Long = System.currentTimeMillis()
    ): List<Tweet> {
        val root = runCatching { json.parseToJsonElement(rawJson) }.getOrNull() ?: return emptyList()
        val collected = LinkedHashMap<String, Tweet>()
        collectTweetResults(
            element = root,
            out = collected,
            hidePromoted = hidePromoted,
            primaryEntryOnlyForModules = primaryEntryOnlyForModules,
            nowMs = nowMs
        )
        return collected.values.toList()
    }

    fun hasClearCacheInstruction(rawJson: String): Boolean {
        return rawJson.contains("\"TimelineClearCache\"")
    }

    fun extractBottomCursor(rawJson: String): String? {
        val root = runCatching { json.parseToJsonElement(rawJson) }.getOrNull() ?: return null
        return findCursorByType(root, setOf("Bottom", "ShowMoreThreads", "ShowMore"))
    }

    private fun findCursorByType(element: JsonElement, types: Set<String>): String? {
        when (element) {
            is JsonObject -> {
                val cursorType = element.str("cursorType")
                if (cursorType != null && cursorType in types) {
                    val v = element.str("value")
                    if (!v.isNullOrBlank()) return v
                }
                val entryId = element.str("entryId").orEmpty().lowercase()
                if (entryId.startsWith("cursor-bottom-")) {
                    val v = element.obj("content")?.str("value")
                        ?: element.obj("content")?.obj("itemContent")?.str("value")
                    if (!v.isNullOrBlank()) return v
                }
                for ((_, value) in element) {
                    val found = findCursorByType(value, types)
                    if (found != null) return found
                }
            }
            is JsonArray -> {
                for (child in element) {
                    val found = findCursorByType(child, types)
                    if (found != null) return found
                }
            }
            else -> Unit
        }
        return null
    }

    fun parseDomFallbackTweets(rawJson: String): List<Tweet> {
        val root = runCatching { json.parseToJsonElement(rawJson) }.getOrNull() ?: return emptyList()
        val array = root as? JsonArray ?: return emptyList()
        return array.mapNotNull { el ->
            val obj = el as? JsonObject ?: return@mapNotNull null
            val id = obj.str("id") ?: return@mapNotNull null
            val text = obj.str("text").orEmpty()
            val handle = obj.str("handle").orEmpty().removePrefix("@")
            val name = obj.str("name").orEmpty().ifBlank { handle.ifBlank { "X User" } }
            val avatar = obj.str("avatarUrl").orEmpty()
            val mediaArr = obj["media"] as? JsonArray ?: JsonArray(emptyList())
            val mediaItems = mediaArr.mapIndexedNotNull { idx, mEl ->
                val mObj = mEl as? JsonObject ?: return@mapIndexedNotNull null
                val url = mObj.str("url") ?: return@mapIndexedNotNull null
                val typeStr = mObj.str("type") ?: "photo"
                val type = when (typeStr.lowercase()) {
                    "video" -> MediaType.VIDEO
                    "gif", "animated_gif" -> MediaType.GIF
                    else -> MediaType.PHOTO
                }
                MediaItem(
                    id = "${id}_dom_$idx",
                    type = type,
                    thumbnailUrl = mObj.str("thumbnailUrl") ?: url,
                    mediaUrl = url,
                    altText = mObj.str("alt")
                )
            }

            val quotedObj = obj["quotedTweet"] as? JsonObject
            val domQuoted = if (quotedObj != null) {
                val qText = quotedObj.str("text").orEmpty()
                val qHandle = quotedObj.str("handle").orEmpty().removePrefix("@")
                val qName = quotedObj.str("name").orEmpty().ifBlank { qHandle.ifBlank { "X User" } }
                val qThumb = quotedObj.str("thumbnailUrl").orEmpty()
                val qMedia = if (qThumb.isNotBlank()) {
                    listOf(
                        MediaItem(
                            id = "${id}_dom_q_0",
                            type = MediaType.PHOTO,
                            thumbnailUrl = qThumb,
                            mediaUrl = qThumb
                        )
                    )
                } else {
                    emptyList()
                }
                if (qText.isNotBlank() || qMedia.isNotEmpty()) {
                    QuotedTweet(
                        id = quotedObj.str("id").orEmpty(),
                        author = TweetAuthor(
                            name = qName,
                            handle = qHandle.ifBlank { "x" },
                            avatarUrl = quotedObj.str("avatarUrl").orEmpty(),
                            isVerified = quotedObj.bool("isVerified") == true
                        ),
                        text = qText,
                        createdAt = quotedObj.str("relativeTime").orEmpty(),
                        media = qMedia,
                        url = quotedObj.str("url").orEmpty()
                    )
                } else null
            } else null

            if (text.isBlank() && mediaItems.isEmpty() && domQuoted == null) return@mapNotNull null

            Tweet(
                id = id,
                author = TweetAuthor(
                    name = name,
                    handle = handle.ifBlank { "unknown" },
                    avatarUrl = avatar,
                    isVerified = obj.bool("isVerified") == true
                ),
                text = text,
                createdAt = obj.str("createdAt").orEmpty(),
                relativeTime = obj.str("relativeTime").orEmpty().ifBlank { "now" },
                lang = obj.str("lang").orEmpty(),
                likeCount = obj.int("likeCount") ?: 0,
                retweetCount = obj.int("retweetCount") ?: 0,
                replyCount = obj.int("replyCount") ?: 0,
                quoteCount = obj.int("quoteCount") ?: 0,
                viewCount = obj.long("viewCount")?.takeIf { it > 0L },
                isLiked = obj.bool("isLiked") == true,
                isRetweeted = obj.bool("isRetweeted") == true,
                media = mediaItems,
                quotedTweet = domQuoted,
                repostedBy = obj.str("repostedBy")?.takeIf { it.isNotBlank() },
                replyingTo = obj.str("replyingTo")?.takeIf { it.isNotBlank() },
                inReplyToTweetId = obj.str("inReplyToTweetId")?.takeIf { it.isNotBlank() },
                conversationId = obj.str("conversationId")?.takeIf { it.isNotBlank() },
                permalink = obj.str("permalink").orEmpty()
            )
        }
    }

    private fun collectTweetResults(
        element: JsonElement,
        out: LinkedHashMap<String, Tweet>,
        hidePromoted: Boolean,
        primaryEntryOnlyForModules: Boolean,
        nowMs: Long
    ) {
        when (element) {
            is JsonObject -> {
                val entryId = element.str("entryId").orEmpty().lowercase()
                if (entryId.startsWith("who-to-follow") ||
                    entryId.startsWith("cursor-") ||
                    entryId.startsWith("messageprompt") ||
                    entryId.startsWith("verticalgrid") ||
                    entryId.contains("relatedtweets") ||
                    entryId.contains("discover") ||
                    entryId.contains("moretweets") ||
                    entryId.contains("recommended") ||
                    entryId.contains("semantic_core")
                ) {
                    return
                }
                if (hidePromoted && (
                        entryId.startsWith("promoted-") ||
                        element.containsKey("promotedMetadata") ||
                        element.containsKey("tweetPromotedMetadata")
                    )
                ) {
                    return
                }

                // For Home timelines (For you / Following), keep the root post AND any
                // consecutive self-thread chain posts by the SAME author (e.g. 1/2 -> 2/2),
                // while filtering out unrelated third-party sub-replies.
                val entryType = element.str("entryType")
                val typeName = element.str("__typename")
                val isModule = entryType == "TimelineTimelineModule" || typeName == "TimelineTimelineModule"
                if (primaryEntryOnlyForModules && isModule) {
                    val items = element.arr("items") ?: return
                    val moduleCollected = LinkedHashMap<String, Tweet>()
                    for (modItem in items) {
                        collectTweetResults(
                            element = modItem,
                            out = moduleCollected,
                            hidePromoted = hidePromoted,
                            primaryEntryOnlyForModules = false,
                            nowMs = nowMs
                        )
                    }
                    val moduleList = moduleCollected.values.toList()
                    if (moduleList.isEmpty()) return
                    val rootTweet = moduleList.first()
                    if (!out.containsKey(rootTweet.id)) {
                        out[rootTweet.id] = rootTweet
                    }
                    var lastAuthorHandle = rootTweet.author.handle
                    var lastId = rootTweet.id
                    for (idx in 1 until moduleList.size) {
                        val candidate = moduleList[idx]
                        val isSameAuthor = candidate.author.handle.equals(lastAuthorHandle, ignoreCase = true)
                        val isChainedReply = candidate.inReplyToTweetId == lastId ||
                            (candidate.conversationId != null && candidate.conversationId == rootTweet.conversationId) ||
                            candidate.replyingTo.equals(lastAuthorHandle, ignoreCase = true)
                        if (isSameAuthor && isChainedReply) {
                            if (!out.containsKey(candidate.id)) {
                                out[candidate.id] = candidate
                            }
                            lastId = candidate.id
                            lastAuthorHandle = candidate.author.handle
                        } else if (!isSameAuthor) {
                            break
                        }
                    }
                    return
                }

                val tweetResults = (element["tweet_results"] as? JsonObject)
                    ?: (element["tweetResult"] as? JsonObject)
                if (tweetResults != null) {
                    val result = tweetResults["result"] as? JsonObject
                    if (result != null) {
                        parseTweetResult(result, nowMs)?.let { tweet ->
                            if (!out.containsKey(tweet.id)) {
                                out[tweet.id] = tweet
                            }
                        }
                    }
                    // Do not recurse into quoted/retweeted child tweet_results as top-level feed items
                    return
                }
                val tn = element.str("__typename")
                if ((tn == "Tweet" || tn == "TweetWithVisibilityResults") &&
                    (element.containsKey("rest_id") || element.containsKey("restId") || element.containsKey("tweet"))
                ) {
                    parseTweetResult(element, nowMs)?.let { tweet ->
                        if (!out.containsKey(tweet.id)) {
                            out[tweet.id] = tweet
                        }
                    }
                    return
                }
                for ((key, value) in element) {
                    if (key == "quoted_status_result" || key == "retweeted_status_result") continue
                    collectTweetResults(
                        element = value,
                        out = out,
                        hidePromoted = hidePromoted,
                        primaryEntryOnlyForModules = primaryEntryOnlyForModules,
                        nowMs = nowMs
                    )
                }
            }

            is JsonArray -> {
                for (child in element) {
                    collectTweetResults(
                        element = child,
                        out = out,
                        hidePromoted = hidePromoted,
                        primaryEntryOnlyForModules = primaryEntryOnlyForModules,
                        nowMs = nowMs
                    )
                }
            }

            else -> Unit
        }
    }

    private fun unwrapTweetObject(result: JsonObject): JsonObject? {
        val typeName = result.str("__typename")
        if (typeName == "TweetTombstone" || typeName == "TweetUnavailable") return null
        if (typeName == "TweetWithVisibilityResults") {
            return result["tweet"] as? JsonObject
        }
        return if (result.containsKey("legacy") ||
            result.containsKey("rest_id") ||
            result.containsKey("restId") ||
            result.containsKey("full_text") ||
            result.containsKey("fullText")
        ) {
            result
        } else {
            result["tweet"] as? JsonObject
        }
    }

    private fun parseTweetResult(rawResult: JsonObject, nowMs: Long): Tweet? {
        val tweetObj = unwrapTweetObject(rawResult) ?: return null
        val legacy = tweetObj["legacy"] as? JsonObject ?: tweetObj

        // Handle Retweet wrapper: show original tweet with repostedBy banner
        val retweetedResult = ((legacy["retweeted_status_result"] as? JsonObject)
            ?: (tweetObj["retweeted_status_result"] as? JsonObject))
            ?.get("result") as? JsonObject
        if (retweetedResult != null) {
            val reposter = extractAuthor(tweetObj)
            val inner = parseTweetResult(retweetedResult, nowMs)
            if (inner != null) {
                return inner.copy(
                    repostedBy = reposter.name.ifBlank { "@${reposter.handle}" },
                    isRetweeted = legacy.bool("retweeted") ?: inner.isRetweeted
                )
            }
        }

        val id = tweetObj.str("rest_id")
            ?: tweetObj.str("restId")
            ?: legacy.str("id_str")
            ?: legacy.str("idStr")
            ?: tweetObj.str("id_str")
            ?: tweetObj.str("id")?.takeIf { it.all(Char::isDigit) && it.length >= 5 }
            ?: return null
        val author = extractAuthor(tweetObj)

        val noteText = tweetObj.obj("note_tweet")
            ?.obj("note_tweet_results")
            ?.obj("result")
            ?.str("text")
            ?: tweetObj.obj("noteTweet")
                ?.obj("noteTweetResults")
                ?.obj("result")
                ?.str("text")

        val rawFullText = noteText
            ?: legacy.str("full_text")
            ?: legacy.str("fullText")
            ?: tweetObj.str("full_text")
            ?: tweetObj.str("fullText")
            ?: tweetObj.str("text")
            ?: ""
        val nativeMedia = extractMedia(legacy) + extractArticleCoverMedia(tweetObj, id)
        val media = nativeMedia.ifEmpty { extractCardMedia(tweetObj, id) }
        val quotedTweet = extractQuotedTweet(tweetObj, legacy, nowMs)
        val articleText = extractArticleText(tweetObj)

        val baseClean = cleanTweetText(
            rawText = rawFullText,
            legacy = legacy,
            hasMedia = media.isNotEmpty(),
            hasQuote = quotedTweet != null,
            hasArticle = articleText.isNotBlank()
        )
        val cleanedText = when {
            articleText.isNotBlank() && (baseClean.isBlank() || isBareArticleOrShortLink(baseClean)) -> articleText
            articleText.isNotBlank() -> "$baseClean\n\n$articleText"
            baseClean.isNotBlank() -> baseClean
            else -> extractCardFallbackText(tweetObj)
        }

        // Drop empty/stub tweets that have no text, no media, and no quoted tweet
        if (cleanedText.isBlank() && media.isEmpty() && quotedTweet == null) {
            return null
        }

        val createdAt = legacy.str("created_at")
            ?: legacy.str("createdAt")
            ?: tweetObj.str("created_at")
            ?: tweetObj.str("createdAt").orEmpty()
        val viewsCount = tweetObj.obj("views")?.str("count")?.toLongOrNull()
            ?: tweetObj.obj("views")?.long("count")
            ?: tweetObj.long("views_count")
            ?: tweetObj.long("viewCount")

        return Tweet(
            id = id,
            author = author,
            text = cleanedText,
            createdAt = createdAt,
            relativeTime = formatRelativeTime(createdAt, nowMs),
            lang = legacy.str("lang") ?: tweetObj.str("lang").orEmpty(),
            likeCount = extractMetric(tweetObj, legacy, "favorite_count", "favoriteCount", "favorites_count", "like_count", "likeCount"),
            retweetCount = extractMetric(tweetObj, legacy, "retweet_count", "retweetCount", "retweets_count", "repost_count", "repostCount"),
            replyCount = extractMetric(tweetObj, legacy, "reply_count", "replyCount", "replies_count"),
            quoteCount = extractMetric(tweetObj, legacy, "quote_count", "quoteCount", "quotes_count"),
            viewCount = viewsCount,
            isLiked = legacy.bool("favorited") == true || tweetObj.bool("favorited") == true,
            isRetweeted = legacy.bool("retweeted") == true || tweetObj.bool("retweeted") == true,
            isBookmarked = legacy.bool("bookmarked") == true || tweetObj.bool("bookmarked") == true,
            media = media,
            quotedTweet = quotedTweet,
            replyingTo = legacy.str("in_reply_to_screen_name")
                ?: legacy.str("inReplyToScreenName")
                ?: tweetObj.str("in_reply_to_screen_name")
                ?: tweetObj.str("inReplyToScreenName"),
            inReplyToTweetId = legacy.str("in_reply_to_status_id_str")
                ?: legacy.str("inReplyToStatusIdStr")
                ?: tweetObj.str("in_reply_to_status_id_str")
                ?: tweetObj.str("inReplyToStatusIdStr"),
            conversationId = legacy.str("conversation_id_str")
                ?: legacy.str("conversationIdStr")
                ?: tweetObj.str("conversation_id_str")
                ?: tweetObj.str("conversationIdStr"),
            permalink = "https://x.com/${author.handle}/status/$id"
        )
    }

    private fun extractMetric(tweetObj: JsonObject, legacy: JsonObject, vararg keys: String): Int {
        val containers = listOfNotNull(
            legacy,
            tweetObj,
            tweetObj.obj("metrics"),
            tweetObj.obj("public_metrics"),
            tweetObj.obj("counts"),
            tweetObj.obj("legacy_counts")
        )
        for (c in containers) {
            for (k in keys) {
                val v = c.int(k)
                if (v != null) return v
            }
        }
        return 0
    }

    private fun extractArticleText(tweetObj: JsonObject): String {
        val articleResult = tweetObj.obj("article")
            ?.obj("article_results")
            ?.obj("result")
            ?: tweetObj.obj("article")
            ?: return ""
        val articleTitle = articleResult.str("title").orEmpty().trim()
        val articlePreview = articleResult.str("preview_text").orEmpty().trim()
        return when {
            articleTitle.isNotBlank() && articlePreview.isNotBlank() -> "$articleTitle\n\n$articlePreview"
            articleTitle.isNotBlank() -> articleTitle
            else -> articlePreview
        }
    }

    private fun isBareArticleOrShortLink(text: String): Boolean {
        val trimmed = text.trim()
        return trimmed.matches(Regex("^(https?://)?(t\\.co/\\S+|(x|twitter)\\.com/i/article/\\S+)$", RegexOption.IGNORE_CASE))
    }

    private fun extractCardFallbackText(tweetObj: JsonObject): String {
        val articleText = extractArticleText(tweetObj)
        if (articleText.isNotBlank()) return articleText

        val bindingValues = tweetObj.obj("card")
            ?.obj("legacy")
            ?.arr("binding_values")
            ?: return ""

        var title = ""
        var description = ""
        for (el in bindingValues) {
            val item = el as? JsonObject ?: continue
            val key = item.str("key").orEmpty()
            val strVal = item.obj("value")?.str("string_value").orEmpty()
            if (key == "title" && strVal.isNotBlank()) title = strVal
            if (key == "description" && strVal.isNotBlank()) description = strVal
        }
        return when {
            title.isNotBlank() && description.isNotBlank() -> "$title — $description"
            title.isNotBlank() -> title
            else -> description
        }
    }

    private fun extractArticleCoverMedia(tweetObj: JsonObject, tweetId: String): List<MediaItem> {
        val articleResult = tweetObj.obj("article")
            ?.obj("article_results")
            ?.obj("result")
            ?: tweetObj.obj("article")
            ?: return emptyList()
        val coverInfo = articleResult.obj("cover_media")?.obj("media_info") ?: return emptyList()
        val url = coverInfo.str("original_img_url") ?: return emptyList()
        val w = coverInfo.int("original_img_width") ?: 1200
        val h = coverInfo.int("original_img_height") ?: 480
        return listOf(
            MediaItem(
                id = "${tweetId}_article_cover",
                type = MediaType.PHOTO,
                thumbnailUrl = normalizeTwitterPhotoUrl(url),
                mediaUrl = normalizeTwitterPhotoUrl(url),
                width = w,
                height = h,
                altText = articleResult.str("title")
            )
        )
    }

    private fun extractCardMedia(tweetObj: JsonObject, tweetId: String): List<MediaItem> {
        val bindingValues = tweetObj.obj("card")
            ?.obj("legacy")
            ?.arr("binding_values")
            ?: return emptyList()

        // 1. Check unified_card embedded JSON media_entities
        for (el in bindingValues) {
            val item = el as? JsonObject ?: continue
            if (item.str("key") == "unified_card") {
                val rawUnified = item.obj("value")?.str("string_value") ?: continue
                val uRoot = runCatching { json.parseToJsonElement(rawUnified) as? JsonObject }.getOrNull() ?: continue
                val mediaEntities = uRoot.obj("media_entities") ?: continue
                val found = mediaEntities.values.mapIndexedNotNull { idx, mEl ->
                    val m = mEl as? JsonObject ?: return@mapIndexedNotNull null
                    val url = m.str("media_url_https") ?: return@mapIndexedNotNull null
                    val normalized = normalizeTwitterPhotoUrl(url)
                    val origInfo = m.obj("original_info")
                    MediaItem(
                        id = "${tweetId}_ucard_$idx",
                        type = MediaType.PHOTO,
                        thumbnailUrl = normalized,
                        mediaUrl = normalized,
                        width = origInfo?.int("width") ?: 16,
                        height = origInfo?.int("height") ?: 9
                    )
                }
                if (found.isNotEmpty()) return found
            }
        }

        // 2. Fallback to standard Twitter Card photo keys (large first)
        val preferredKeys = listOf(
            "photo_image_full_size_large",
            "summary_photo_image_large",
            "thumbnail_image_large",
            "player_image_large",
            "photo_image_full_size",
            "summary_photo_image",
            "thumbnail_image"
        )
        val byKey = LinkedHashMap<String, JsonObject>()
        for (el in bindingValues) {
            val item = el as? JsonObject ?: continue
            val k = item.str("key") ?: continue
            val imgVal = item.obj("value")?.obj("image_value") ?: continue
            byKey[k] = imgVal
        }
        for (k in preferredKeys) {
            val img = byKey[k] ?: continue
            val url = img.str("url") ?: continue
            if (!url.startsWith("http")) continue
            val normalized = normalizeTwitterPhotoUrl(url)
            return listOf(
                MediaItem(
                    id = "${tweetId}_card_0",
                    type = MediaType.PHOTO,
                    thumbnailUrl = normalized,
                    mediaUrl = normalized,
                    width = img.int("width") ?: 16,
                    height = img.int("height") ?: 9
                )
            )
        }
        return emptyList()
    }

    fun normalizeTwitterPhotoUrl(rawUrl: String): String {
        val url = rawUrl.trim()
        if (url.isBlank()) return url
        if (!url.contains("pbs.twimg.com/media/")) return url
        if (url.contains("name=")) return url
        return when {
            url.contains("?") -> "$url&name=large"
            url.endsWith(".jpg", ignoreCase = true) ||
                url.endsWith(".jpeg", ignoreCase = true) ||
                url.endsWith(".png", ignoreCase = true) ||
                url.endsWith(".webp", ignoreCase = true) -> "$url?name=large"
            else -> "$url?format=jpg&name=large"
        }
    }

    private fun extractAuthor(tweetObj: JsonObject): TweetAuthor {
        val userResult = tweetObj.obj("core")
            ?.obj("user_results")
            ?.obj("result")
            ?: tweetObj.obj("core")
                ?.obj("userResults")
                ?.obj("result")
            ?: tweetObj.obj("author")
            ?: tweetObj.obj("user")
        val userLegacy = userResult?.obj("legacy")
        val userCore = userResult?.obj("core")

        val name = userCore?.str("name")
            ?: userLegacy?.str("name")
            ?: userResult?.str("name")
            ?: "X User"
        val handle = userCore?.str("screen_name")
            ?: userCore?.str("screenName")
            ?: userLegacy?.str("screen_name")
            ?: userLegacy?.str("screenName")
            ?: userResult?.str("screen_name")
            ?: userResult?.str("screenName")
            ?: userResult?.str("username")
            ?: "unknown"
        val rawAvatar = userResult?.obj("avatar")?.str("image_url")
            ?: userResult?.obj("avatar")?.str("imageUrl")
            ?: userLegacy?.str("profile_image_url_https")
            ?: userLegacy?.str("profileImageUrlHttps")
            ?: userResult?.str("profile_image_url_https")
            ?: userResult?.str("avatarUrl")
            ?: ""
        val highResAvatar = rawAvatar.replace("_normal.", "_400x400.")
        val isBlueVerified = userResult?.bool("is_blue_verified") == true ||
            userResult?.bool("isBlueVerified") == true ||
            userLegacy?.bool("verified") == true
        val verifiedType = userLegacy?.str("verified_type") ?: userResult?.str("verifiedType")

        return TweetAuthor(
            id = userResult?.str("rest_id") ?: userResult?.str("restId").orEmpty(),
            name = name,
            handle = handle,
            avatarUrl = highResAvatar,
            isVerified = isBlueVerified,
            verifiedType = verifiedType
        )
    }

    private fun extractQuotedTweet(tweetObj: JsonObject, outerLegacy: JsonObject, nowMs: Long): QuotedTweet? {
        val quotedRaw = tweetObj.obj("quoted_status_result")?.obj("result")
            ?: outerLegacy.obj("quoted_status_result")?.obj("result")
            ?: return null
        val qObj = unwrapTweetObject(quotedRaw) ?: return null
        val qLegacy = qObj["legacy"] as? JsonObject ?: return null
        val qId = qObj.str("rest_id") ?: qLegacy.str("id_str") ?: return null
        val qAuthor = extractAuthor(qObj)
        val qMedia = extractMedia(qLegacy) + extractArticleCoverMedia(qObj, qId)
        val qArticleText = extractArticleText(qObj)
        val rawText = qObj.obj("note_tweet")
            ?.obj("note_tweet_results")
            ?.obj("result")
            ?.str("text")
            ?: qLegacy.str("full_text").orEmpty()
        val qBaseClean = cleanTweetText(
            rawText = rawText,
            legacy = qLegacy,
            hasMedia = qMedia.isNotEmpty(),
            hasQuote = false,
            hasArticle = qArticleText.isNotBlank()
        )
        val cleanText = when {
            qArticleText.isNotBlank() && (qBaseClean.isBlank() || isBareArticleOrShortLink(qBaseClean)) -> qArticleText
            qArticleText.isNotBlank() -> "$qBaseClean\n\n$qArticleText"
            qBaseClean.isNotBlank() -> qBaseClean
            else -> extractCardFallbackText(qObj)
        }
        val createdAt = qLegacy.str("created_at").orEmpty()

        return QuotedTweet(
            id = qId,
            author = qAuthor,
            text = cleanText,
            createdAt = formatRelativeTime(createdAt, nowMs),
            lang = qLegacy.str("lang").orEmpty(),
            media = qMedia,
            url = "https://x.com/${qAuthor.handle}/status/$qId"
        )
    }

    fun parseUserProfileFromGraphQl(rawJson: String): UserProfile? {
        val root = runCatching { json.parseToJsonElement(rawJson) as? JsonObject }.getOrNull() ?: return null
        val userResult = findUserResultObject(root) ?: return null
        val legacy = userResult.obj("legacy")
        val core = userResult.obj("core")

        val handle = core?.str("screen_name") ?: legacy?.str("screen_name") ?: return null
        val name = core?.str("name") ?: legacy?.str("name") ?: handle
        val rawAvatar = userResult.obj("avatar")?.str("image_url")
            ?: legacy?.str("profile_image_url_https")
            ?: ""
        val banner = legacy?.str("profile_banner_url").orEmpty()
        val bio = legacy?.str("description").orEmpty()
        val location = userResult.obj("location")?.str("location")
            ?: legacy?.str("location")
            ?: ""
        val website = legacy?.obj("entities")?.obj("url")?.arr("urls")
            ?.firstOrNull()?.let { (it as? JsonObject)?.str("expanded_url") ?: (it as? JsonObject)?.str("display_url") }
            ?: legacy?.str("url")
            ?: ""
        val createdRaw = core?.str("created_at") ?: legacy?.str("created_at").orEmpty()
        val joined = formatJoinedDate(createdRaw)

        val isFollowing = userResult.obj("relationship_perspectives")?.bool("following")
            ?: legacy?.bool("following")
            ?: false

        return UserProfile(
            id = userResult.str("rest_id").orEmpty(),
            name = name,
            handle = handle,
            avatarUrl = rawAvatar.replace("_normal.", "_400x400."),
            bannerUrl = banner,
            bio = bio,
            location = location,
            website = website,
            joinedDate = joined,
            followersCount = legacy?.int("followers_count"),
            followingCount = legacy?.int("friends_count"),
            postsCount = legacy?.int("statuses_count"),
            isVerified = userResult.bool("is_blue_verified") == true || legacy?.bool("verified") == true,
            isFollowing = isFollowing,
            isProtected = userResult.obj("privacy")?.bool("protected") ?: (legacy?.bool("protected") == true)
        )
    }

    fun parseAccountSettingsJson(rawJson: String): CurrentUserProfile? {
        val obj = runCatching { json.parseToJsonElement(rawJson) as? JsonObject }.getOrNull() ?: return null
        val screenName = obj.str("screen_name").orEmpty().removePrefix("@")
        val language = obj.str("language").orEmpty()
        val isProtected = obj.bool("protected") == true
        if (screenName.isBlank() && language.isBlank()) return null
        return CurrentUserProfile(
            name = screenName,
            handle = screenName,
            language = language,
            isProtected = isProtected
        )
    }

    fun parseEmailPhoneInfoJson(rawJson: String): String {
        val obj = runCatching { json.parseToJsonElement(rawJson) as? JsonObject }.getOrNull() ?: return ""
        val emails = obj.arr("emails") ?: return ""
        for (el in emails) {
            val e = (el as? JsonObject)?.str("email")
            if (!e.isNullOrBlank()) return e
        }
        return ""
    }

    fun parseCurrentUserProfileJson(rawJson: String): CurrentUserProfile? {
        val obj = runCatching { json.parseToJsonElement(rawJson) as? JsonObject }.getOrNull() ?: return null
        val handle = obj.str("handle").orEmpty().removePrefix("@")
        val name = obj.str("name").orEmpty()
        val email = obj.str("email").orEmpty()
        if (handle.isBlank() && name.isBlank() && email.isBlank()) return null

        return CurrentUserProfile(
            id = obj.str("id").orEmpty(),
            name = name.ifBlank { handle },
            handle = handle,
            email = email,
            avatarUrl = obj.str("avatarUrl").orEmpty().replace("_normal.", "_400x400."),
            bio = obj.str("bio").orEmpty(),
            followersCount = obj.int("followersCount"),
            followingCount = obj.int("followingCount"),
            postsCount = obj.int("postsCount"),
            language = obj.str("language").orEmpty(),
            isProtected = obj.bool("isProtected") == true,
            isVerified = obj.bool("isVerified") == true,
            joinedDate = formatJoinedDate(obj.str("joinedDate").orEmpty())
        )
    }

    fun parseDomProfileJson(rawJson: String): UserProfile? {
        val obj = runCatching { json.parseToJsonElement(rawJson) as? JsonObject }.getOrNull() ?: return null
        val handle = obj.str("handle").orEmpty().removePrefix("@")
        if (handle.isBlank()) return null
        return UserProfile(
            name = obj.str("name").orEmpty().ifBlank { handle },
            handle = handle,
            avatarUrl = obj.str("avatarUrl").orEmpty().replace("_normal.", "_400x400."),
            bannerUrl = obj.str("bannerUrl").orEmpty(),
            bio = obj.str("bio").orEmpty(),
            location = obj.str("location").orEmpty(),
            website = obj.str("website").orEmpty(),
            joinedDate = obj.str("joinedDate").orEmpty(),
            followersCount = obj.int("followersCount"),
            followingCount = obj.int("followingCount"),
            isVerified = obj.bool("isVerified") == true,
            isFollowing = obj.bool("isFollowing") == true
        )
    }

    private fun findUserResultObject(element: JsonElement): JsonObject? {
        when (element) {
            is JsonObject -> {
                val typename = element.str("__typename")
                if (typename == "User" && (element.containsKey("legacy") || element.containsKey("core"))) {
                    return element
                }
                val viewerNode = element.obj("viewer")?.obj("user_results")?.obj("result")
                if (viewerNode != null && (viewerNode.containsKey("legacy") || viewerNode.containsKey("core"))) {
                    return viewerNode
                }
                val userNode = element.obj("user")?.obj("result")
                if (userNode != null && (userNode.containsKey("legacy") || userNode.containsKey("core"))) {
                    return userNode
                }
                for ((_, value) in element) {
                    val found = findUserResultObject(value)
                    if (found != null) return found
                }
            }
            is JsonArray -> {
                for (child in element) {
                    val found = findUserResultObject(child)
                    if (found != null) return found
                }
            }
            else -> Unit
        }
        return null
    }

    private fun formatJoinedDate(raw: String): String {
        if (raw.isBlank()) return ""
        val parsed = runCatching { synchronized(twitterDateFormat) { twitterDateFormat.parse(raw) } }.getOrNull()
            ?: return raw
        val fmt = SimpleDateFormat("MMMM yyyy", Locale.ENGLISH)
        return fmt.format(Date(parsed.time))
    }

    private fun extractMedia(legacy: JsonObject): List<MediaItem> {
        val mediaArr = legacy.obj("extended_entities")?.arr("media")
            ?: legacy.obj("entities")?.arr("media")
            ?: return emptyList()

        return mediaArr.mapIndexedNotNull { index, el ->
            val m = el as? JsonObject ?: return@mapIndexedNotNull null
            val id = m.str("id_str") ?: "media_$index"
            val typeStr = m.str("type") ?: "photo"
            val thumbUrl = m.str("media_url_https") ?: return@mapIndexedNotNull null
            val origInfo = m.obj("original_info")
            val width = origInfo?.int("width") ?: 16
            val height = origInfo?.int("height") ?: 9
            val altText = m.str("ext_alt_text")

            when (typeStr) {
                "video", "animated_gif" -> {
                    val videoInfo = m.obj("video_info")
                    val durationMs = videoInfo?.long("duration_millis")
                    val variants = videoInfo?.arr("variants") ?: JsonArray(emptyList())

                    var bestMp4Url: String? = null
                    var bestBitrate = -1L
                    var hlsUrl: String? = null

                    for (vEl in variants) {
                        val v = vEl as? JsonObject ?: continue
                        val contentType = v.str("content_type").orEmpty()
                        val url = v.str("url") ?: continue
                        if (contentType == "application/x-mpegURL") {
                            hlsUrl = url
                        } else if (contentType == "video/mp4") {
                            val bitrate = v.long("bitrate") ?: 0L
                            if (bitrate >= bestBitrate) {
                                bestBitrate = bitrate
                                bestMp4Url = url
                            }
                        }
                    }

                    val playableUrl = bestMp4Url ?: hlsUrl ?: thumbUrl
                    MediaItem(
                        id = id,
                        type = if (typeStr == "animated_gif") MediaType.GIF else MediaType.VIDEO,
                        thumbnailUrl = thumbUrl,
                        mediaUrl = playableUrl,
                        hlsUrl = hlsUrl,
                        width = width,
                        height = height,
                        durationMs = durationMs,
                        altText = altText
                    )
                }

                else -> {
                    val largePhotoUrl = normalizeTwitterPhotoUrl(thumbUrl)
                    MediaItem(
                        id = id,
                        type = MediaType.PHOTO,
                        thumbnailUrl = largePhotoUrl,
                        mediaUrl = largePhotoUrl,
                        width = width,
                        height = height,
                        altText = altText
                    )
                }
            }
        }
    }

    private fun cleanTweetText(
        rawText: String,
        legacy: JsonObject,
        hasMedia: Boolean,
        hasQuote: Boolean,
        hasArticle: Boolean = false
    ): String {
        var text = rawText
            .replace("&amp;", "&")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&quot;", "\"")

        val entities = legacy.obj("entities")
        val urls = entities?.arr("urls").orEmpty()
        for (uEl in urls) {
            val u = uEl as? JsonObject ?: continue
            val shortUrl = u.str("url") ?: continue
            val expanded = u.str("expanded_url").orEmpty()
            val display = u.str("display_url").orEmpty()
            if (hasQuote && (expanded.contains("/status/") && (expanded.contains("x.com") || expanded.contains("twitter.com")))) {
                text = text.replace(shortUrl, "")
            } else if (hasArticle && expanded.contains("/i/article/")) {
                text = text.replace(shortUrl, "")
            } else if (display.isNotBlank()) {
                text = text.replace(shortUrl, display)
            }
        }

        if (hasMedia) {
            val mediaUrls = (legacy.obj("extended_entities")?.arr("media")
                ?: entities?.arr("media")).orEmpty()
            for (mEl in mediaUrls) {
                val shortUrl = (mEl as? JsonObject)?.str("url") ?: continue
                text = text.replace(shortUrl, "")
            }
        }

        return text.trim()
    }

    fun formatRelativeTime(createdAt: String, nowMs: Long = System.currentTimeMillis()): String {
        if (createdAt.isBlank()) return ""
        val parsed = runCatching { synchronized(twitterDateFormat) { twitterDateFormat.parse(createdAt) } }.getOrNull()
            ?: return createdAt
        val diffMs = (nowMs - parsed.time).coerceAtLeast(0L)
        val minutes = TimeUnit.MILLISECONDS.toMinutes(diffMs)
        val hours = TimeUnit.MILLISECONDS.toHours(diffMs)
        val days = TimeUnit.MILLISECONDS.toDays(diffMs)
        return when {
            minutes < 1 -> "now"
            minutes < 60 -> "${minutes}m"
            hours < 24 -> "${hours}h"
            days < 7 -> "${days}d"
            else -> synchronized(shortDateFormat) { shortDateFormat.format(Date(parsed.time)) }
        }
    }

    private fun JsonObject.obj(key: String): JsonObject? = this[key] as? JsonObject
    private fun JsonObject.arr(key: String): JsonArray? = this[key] as? JsonArray
    private fun JsonObject.str(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNull
    private fun JsonObject.int(key: String): Int? = (this[key] as? JsonPrimitive)?.intOrNull
    private fun JsonObject.long(key: String): Long? = (this[key] as? JsonPrimitive)?.longOrNull
    private fun JsonObject.bool(key: String): Boolean? = (this[key] as? JsonPrimitive)?.booleanOrNull
}
