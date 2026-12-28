package com.ptichka.client.model

import androidx.compose.runtime.Immutable

@Immutable
data class TweetAuthor(
    val id: String = "",
    val name: String,
    val handle: String,
    val avatarUrl: String = "",
    val isVerified: Boolean = false,
    val verifiedType: String? = null
)

enum class MediaType {
    PHOTO,
    VIDEO,
    GIF
}

@Immutable
data class MediaItem(
    val id: String,
    val type: MediaType,
    val thumbnailUrl: String,
    val mediaUrl: String,
    val hlsUrl: String? = null,
    val width: Int = 16,
    val height: Int = 9,
    val durationMs: Long? = null,
    val altText: String? = null
) {
    val aspectRatio: Float
        get() = if (width > 0 && height > 0) {
            (width.toFloat() / height.toFloat()).coerceIn(0.65f, 2.2f)
        } else {
            16f / 9f
        }
}

@Immutable
data class QuotedTweet(
    val id: String,
    val author: TweetAuthor,
    val text: String,
    val createdAt: String,
    val lang: String = "",
    val media: List<MediaItem> = emptyList(),
    val url: String = ""
)

@Immutable
data class Tweet(
    val id: String,
    val author: TweetAuthor,
    val text: String,
    val createdAt: String,
    val relativeTime: String = "",
    val lang: String = "",
    val likeCount: Int = 0,
    val retweetCount: Int = 0,
    val replyCount: Int = 0,
    val quoteCount: Int = 0,
    val viewCount: Long? = null,
    val isLiked: Boolean = false,
    val isRetweeted: Boolean = false,
    val isBookmarked: Boolean = false,
    val media: List<MediaItem> = emptyList(),
    val quotedTweet: QuotedTweet? = null,
    val repostedBy: String? = null,
    val replyingTo: String? = null,
    val inReplyToTweetId: String? = null,
    val conversationId: String? = null,
    val permalink: String = "",
    val isDemo: Boolean = false
) {
    val statusUrl: String
        get() = permalink.ifBlank {
            val cleanHandle = author.handle.removePrefix("@").ifBlank { "i" }
            "https://x.com/$cleanHandle/status/$id"
        }
}

enum class FeedTab(val label: String) {
    FOR_YOU("For you"),
    FOLLOWING("Following")
}

enum class ThemeMode(val label: String) {
    SYSTEM("System"),
    LIGHT("Light"),
    DARK("Dark")
}

enum class ColorSeed(
    val label: String,
    val subtitle: String,
    val previewPrimaryHex: Long,
    val previewSecondaryHex: Long,
    val previewTertiaryHex: Long
) {
    VIBRANT_VIOLET(
        label = "Vibrant Violet",
        subtitle = "Expressive indigo & electric orchid",
        previewPrimaryHex = 0xFF6344F5,
        previewSecondaryHex = 0xFF9C5CFF,
        previewTertiaryHex = 0xFFE64980
    ),
    OCEAN_TEAL(
        label = "Ocean Teal",
        subtitle = "Deep marine teal & warm amber",
        previewPrimaryHex = 0xFF006B68,
        previewSecondaryHex = 0xFF1F9D8B,
        previewTertiaryHex = 0xFFD97706
    ),
    WARM_CORAL(
        label = "Warm Coral",
        subtitle = "Sunlit coral & berry plum",
        previewPrimaryHex = 0xFFD9483B,
        previewSecondaryHex = 0xFFF28544,
        previewTertiaryHex = 0xFF8F3D8A
    ),
    MONOCHROME(
        label = "Monochrome",
        subtitle = "Editorial X ink & crisp tonal contrast",
        previewPrimaryHex = 0xFF14171A,
        previewSecondaryHex = 0xFF536471,
        previewTertiaryHex = 0xFF1D9BF0
    )
}

@Immutable
data class ThemeSettings(
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val colorSeed: ColorSeed = ColorSeed.VIBRANT_VIOLET,
    val useDynamicColor: Boolean = false
)

@Immutable
data class CurrentUserProfile(
    val id: String = "",
    val name: String = "",
    val handle: String = "",
    val email: String = "",
    val avatarUrl: String = "",
    val bio: String = "",
    val followersCount: Int? = null,
    val followingCount: Int? = null,
    val postsCount: Int? = null,
    val language: String = "",
    val isProtected: Boolean = false,
    val isVerified: Boolean = false,
    val joinedDate: String = ""
)

@Immutable
data class UserProfile(
    val id: String = "",
    val name: String,
    val handle: String,
    val avatarUrl: String = "",
    val bannerUrl: String = "",
    val bio: String = "",
    val location: String = "",
    val website: String = "",
    val joinedDate: String = "",
    val followersCount: Int? = null,
    val followingCount: Int? = null,
    val postsCount: Int? = null,
    val isVerified: Boolean = false,
    val isFollowing: Boolean = false,
    val isProtected: Boolean = false
)

enum class TranslationEngine(val label: String, val subtitle: String) {
    BUILT_IN("Built-in Translate", "Fast automatic translation (no API key needed)"),
    GEMINI_AI("Gemini AI", "Natural AI translation via Google Gemini API"),
    OPENAI_COMPATIBLE("OpenAI / Custom AI", "OpenAI, OpenRouter, DeepSeek, or custom endpoint")
}

@Immutable
data class TranslationSettings(
    val engine: TranslationEngine = TranslationEngine.BUILT_IN,
    val targetLanguageCode: String = "en",
    val autoTranslateForeignPosts: Boolean = false,
    val aiApiKey: String = "",
    val aiModel: String = "gemini-2.5-flash",
    val aiBaseUrl: String = "https://api.openai.com/v1"
)

@Immutable
data class TweetTranslation(
    val translatedText: String,
    val sourceLanguageCode: String,
    val sourceLanguageName: String,
    val providerLabel: String,
    val isLoading: Boolean = false,
    val error: String? = null,
    val showOriginal: Boolean = false
)

enum class AppLanguage {
    SYSTEM,
    ENGLISH,
    RUSSIAN
}

@Immutable
data class AppSettings(
    val hidePromotedPosts: Boolean = true,
    val hideInlineRepliesInFeed: Boolean = true,
    val autoHideBarsOnScroll: Boolean = true,
    val startVideosMuted: Boolean = false,
    val openXWebInExternalBrowser: Boolean = false,
    val appLanguage: AppLanguage = AppLanguage.SYSTEM
)

enum class AppTab {
    HOME,
    SEARCH,
    MY_PAGE
}

enum class ProfileSection(val key: String, val label: String) {
    POSTS("posts", "Posts"),
    REPLIES("replies", "Replies"),
    LIKES("likes", "Likes"),
    MEDIA("media", "Media")
}

sealed interface ComposerRequest {
    data object NewPost : ComposerRequest
    data class Quote(val tweet: Tweet) : ComposerRequest
    data class Reply(val tweet: Tweet) : ComposerRequest
}

@Immutable
data class MediaViewerPayload(
    val items: List<MediaItem>,
    val initialIndex: Int = 0,
    val tweetAuthor: String = "",
    val tweetText: String = ""
)

@Immutable
data class BackendStatus(
    val isSignedIn: Boolean = false,
    val isDemoMode: Boolean = false,
    val isLoading: Boolean = false,
    val currentUrl: String = "https://x.com/home",
    val activeUserHandle: String? = null,
    val capturedGraphQlOps: Int = 0,
    val lastSyncMessage: String = "Ready"
)
