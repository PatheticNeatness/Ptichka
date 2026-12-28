package com.ptichka.client.data

import com.ptichka.client.model.MediaItem
import com.ptichka.client.model.MediaType
import com.ptichka.client.model.QuotedTweet
import com.ptichka.client.model.Tweet
import com.ptichka.client.model.TweetAuthor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.longOrNull
import java.net.HttpURLConnection
import java.net.URL

/**
 * Lightweight read-only public fallback using api.fxtwitter.com to instantly hydrate
 * exact tweet metrics (likes, replies, reposts, views), quoted X Articles, media, and
 * parent thread chains (e.g. Tweet 1 -> Tweet 2) while X's WebView loads replies.
 */
object FxTwitterFallback {
    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    suspend fun fetchTweetWithParentChain(
        handle: String,
        tweetId: String,
        maxParents: Int = 4
    ): List<Tweet> = withContext(Dispatchers.IO) {
        val cleanId = tweetId.trim()
        if (cleanId.isBlank() || cleanId.startsWith("local_")) return@withContext emptyList()
        val cleanHandle = handle.trim().removePrefix("@").ifBlank { "i" }

        val focal = fetchSingle(cleanHandle, cleanId) ?: return@withContext emptyList()
        val chainReversed = mutableListOf(focal)
        val visited = HashSet<String>().apply { add(focal.id) }

        var parentId = focal.inReplyToTweetId
        var parentHandle = focal.replyingTo ?: focal.author.handle
        var depth = 0
        while (!parentId.isNullOrBlank() && depth < maxParents && visited.add(parentId)) {
            val parent = fetchSingle(parentHandle.ifBlank { "i" }, parentId) ?: break
            chainReversed.add(parent)
            parentId = parent.inReplyToTweetId
            parentHandle = parent.replyingTo ?: parent.author.handle
            depth++
        }

        // Return chronological order: [root ancestor, ..., parent, focal]
        val chronological = chainReversed.reversed()
        val rootId = chronological.firstOrNull()?.id
        if (rootId != null && chronological.size > 1) {
            chronological.map { it.copy(conversationId = it.conversationId ?: rootId) }
        } else {
            chronological
        }
    }

    suspend fun fetchSingleTweet(handle: String, tweetId: String): Tweet? = withContext(Dispatchers.IO) {
        val cleanId = tweetId.trim()
        if (cleanId.isBlank() || cleanId.startsWith("local_")) return@withContext null
        val cleanHandle = handle.trim().removePrefix("@").ifBlank { "i" }
        fetchSingle(cleanHandle, cleanId)
    }

    private fun fetchSingle(handle: String, tweetId: String): Tweet? {
        var conn: HttpURLConnection? = null
        return try {
            val url = URL("https://api.fxtwitter.com/$handle/status/$tweetId")
            conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 6_000
                readTimeout = 6_000
                setRequestProperty("User-Agent", "Ptichka-Android")
                setRequestProperty("Accept", "application/json")
            }
            if (conn.responseCode !in 200..299) return null
            val body = conn.inputStream.bufferedReader().use { it.readText() }
            parseFxTweetJson(body)
        } catch (_: Exception) {
            null
        } finally {
            conn?.disconnect()
        }
    }

    fun parseFxTweetJson(
        rawJson: String,
        nowMs: Long = System.currentTimeMillis()
    ): Tweet? {
        val root = runCatching { json.parseToJsonElement(rawJson) as? JsonObject }.getOrNull() ?: return null
        val tObj = root.obj("tweet") ?: return null
        return parseFxTweetObject(tObj, nowMs)
    }

    private fun parseFxTweetObject(tObj: JsonObject, nowMs: Long): Tweet? {
        val id = tObj.str("id") ?: return null
        val authorObj = tObj.obj("author")
        val handle = authorObj?.str("screen_name").orEmpty().ifBlank { "x" }
        val name = authorObj?.str("name").orEmpty().ifBlank { handle }
        val avatar = authorObj?.str("avatar_url").orEmpty().replace("_200x200.", "_400x400.")
        val verified = authorObj?.obj("verification")?.bool("verified") == true

        val author = TweetAuthor(
            id = authorObj?.str("id").orEmpty(),
            name = name,
            handle = handle,
            avatarUrl = avatar,
            isVerified = verified
        )

        val media = extractFxMedia(tObj, id)
        val quoted = tObj.obj("quote")?.let { parseFxQuoted(it, nowMs) }
        val articleText = extractFxArticleText(tObj)
        val rawText = tObj.str("text").orEmpty().trim()
        val text = when {
            articleText.isNotBlank() && rawText.isBlank() -> articleText
            articleText.isNotBlank() && !rawText.contains(articleText.take(24)) -> "$rawText\n\n$articleText"
            else -> rawText
        }

        val createdAt = tObj.str("created_at").orEmpty()
        return Tweet(
            id = id,
            author = author,
            text = text,
            createdAt = createdAt,
            relativeTime = XGraphQlParser.formatRelativeTime(createdAt, nowMs),
            lang = tObj.str("lang").orEmpty(),
            likeCount = tObj.int("likes") ?: 0,
            retweetCount = tObj.int("retweets") ?: 0,
            replyCount = tObj.int("replies") ?: 0,
            quoteCount = tObj.int("quotes") ?: 0,
            viewCount = tObj.long("views"),
            media = media,
            quotedTweet = quoted,
            replyingTo = tObj.str("replying_to")?.takeIf { it.isNotBlank() },
            inReplyToTweetId = tObj.str("replying_to_status")?.takeIf { it.isNotBlank() },
            permalink = "https://x.com/$handle/status/$id"
        )
    }

    private fun parseFxQuoted(qObj: JsonObject, nowMs: Long): QuotedTweet? {
        val parsed = parseFxTweetObject(qObj, nowMs) ?: return null
        return QuotedTweet(
            id = parsed.id,
            author = parsed.author,
            text = parsed.text,
            createdAt = parsed.relativeTime,
            lang = parsed.lang,
            media = parsed.media,
            url = parsed.permalink
        )
    }

    private fun extractFxArticleText(tObj: JsonObject): String {
        val art = tObj.obj("article") ?: return ""
        val title = art.str("title").orEmpty().trim()
        val preview = art.str("preview_text").orEmpty().trim()
        return when {
            title.isNotBlank() && preview.isNotBlank() -> "$title\n\n$preview"
            title.isNotBlank() -> title
            else -> preview
        }
    }

    private fun extractFxMedia(tObj: JsonObject, tweetId: String): List<MediaItem> {
        val out = mutableListOf<MediaItem>()
        val mediaObj = tObj.obj("media")
        mediaObj?.arr("photos")?.forEachIndexed { idx, el ->
            val p = el as? JsonObject ?: return@forEachIndexed
            val url = p.str("url") ?: return@forEachIndexed
            val norm = XGraphQlParser.normalizeTwitterPhotoUrl(url)
            out.add(
                MediaItem(
                    id = "${tweetId}_fxp_$idx",
                    type = MediaType.PHOTO,
                    thumbnailUrl = norm,
                    mediaUrl = norm,
                    width = p.int("width") ?: 16,
                    height = p.int("height") ?: 9,
                    altText = p.str("altText")
                )
            )
        }
        mediaObj?.arr("videos")?.forEachIndexed { idx, el ->
            val v = el as? JsonObject ?: return@forEachIndexed
            val url = v.str("url") ?: return@forEachIndexed
            val thumb = v.str("thumbnail_url") ?: url
            val typeStr = v.str("type").orEmpty()
            val durationMs = v.double("duration")?.let { (it * 1000.0).toLong() }
            out.add(
                MediaItem(
                    id = "${tweetId}_fxv_$idx",
                    type = if (typeStr == "gif") MediaType.GIF else MediaType.VIDEO,
                    thumbnailUrl = thumb,
                    mediaUrl = url,
                    width = v.int("width") ?: 16,
                    height = v.int("height") ?: 9,
                    durationMs = durationMs
                )
            )
        }
        val coverInfo = tObj.obj("article")?.obj("cover_media")?.obj("media_info")
        val coverUrl = coverInfo?.str("original_img_url")
        if (!coverUrl.isNullOrBlank()) {
            val norm = XGraphQlParser.normalizeTwitterPhotoUrl(coverUrl)
            out.add(
                MediaItem(
                    id = "${tweetId}_fxa_cover",
                    type = MediaType.PHOTO,
                    thumbnailUrl = norm,
                    mediaUrl = norm,
                    width = coverInfo.int("original_img_width") ?: 1200,
                    height = coverInfo.int("original_img_height") ?: 675,
                    altText = tObj.obj("article")?.str("title")
                )
            )
        }
        return out
    }

    private fun JsonObject.obj(key: String): JsonObject? = this[key] as? JsonObject
    private fun JsonObject.arr(key: String): JsonArray? = this[key] as? JsonArray
    private fun JsonObject.str(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNull
    private fun JsonObject.int(key: String): Int? = (this[key] as? JsonPrimitive)?.intOrNull
    private fun JsonObject.long(key: String): Long? = (this[key] as? JsonPrimitive)?.longOrNull
    private fun JsonObject.double(key: String): Double? = (this[key] as? JsonPrimitive)?.contentOrNull?.toDoubleOrNull()
    private fun JsonObject.bool(key: String): Boolean? = (this[key] as? JsonPrimitive)?.booleanOrNull
}
