package com.ptichka.client.data

import com.ptichka.client.model.MediaItem
import com.ptichka.client.model.MediaType
import com.ptichka.client.model.QuotedTweet
import com.ptichka.client.model.Tweet
import com.ptichka.client.model.TweetAuthor

object DemoFeedData {

    fun sampleTweets(): List<Tweet> = listOf(
        Tweet(
            id = "demo_1001",
            author = TweetAuthor(
                id = "u_m3",
                name = "Material Design",
                handle = "materialdesign",
                avatarUrl = "https://images.unsplash.com/photo-1618005182384-a83a8bd57fbe?w=240&q=80",
                isVerified = true
            ),
            text = "Material 3 Expressive brings spring physics, playful morphing shapes, floating toolbars, and bolder color hierarchy to Android. Try switching between Vibrant Violet, Ocean Teal, Warm Coral, and Monochrome in the palette button above!",
            createdAt = "Mon Dec 28 09:42:00 +0000 2026",
            relativeTime = "14m",
            likeCount = 4820,
            retweetCount = 912,
            replyCount = 184,
            quoteCount = 246,
            viewCount = 198400,
            media = listOf(
                MediaItem(
                    id = "m_1001_1",
                    type = MediaType.PHOTO,
                    thumbnailUrl = "https://images.unsplash.com/photo-1618005182384-a83a8bd57fbe?w=1200&q=85",
                    mediaUrl = "https://images.unsplash.com/photo-1618005182384-a83a8bd57fbe?w=1600&q=90",
                    width = 1600,
                    height = 1000,
                    altText = "Abstract vibrant color waves representing Material 3 Expressive"
                )
            ),
            isDemo = true
        ),
        Tweet(
            id = "demo_1002",
            author = TweetAuthor(
                id = "u_cine",
                name = "Motion Reel",
                handle = "motionreel",
                avatarUrl = "https://images.unsplash.com/photo-1535713875002-d1d0cf377fde?w=240&q=80",
                isVerified = true
            ),
            text = "Native Media3 ExoPlayer video playback right inside Ptichka. Tap the video below to open the theatrical fullscreen media viewer with scrubbing, mute, and playback controls.",
            createdAt = "Mon Dec 28 08:15:00 +0000 2026",
            relativeTime = "1h",
            likeCount = 1930,
            retweetCount = 340,
            replyCount = 67,
            quoteCount = 89,
            viewCount = 84200,
            media = listOf(
                MediaItem(
                    id = "m_1002_v",
                    type = MediaType.VIDEO,
                    thumbnailUrl = "https://images.unsplash.com/photo-1518709268805-4e9042af9f23?w=1200&q=80",
                    mediaUrl = "https://commondatastorage.googleapis.com/gtv-videos-bucket/sample/ForBiggerBlazes.mp4",
                    width = 1280,
                    height = 720,
                    durationMs = 15000L,
                    altText = "Sample HD video clip"
                )
            ),
            isDemo = true
        ),
        Tweet(
            id = "demo_1003",
            author = TweetAuthor(
                id = "u_arch",
                name = "Elena Vance",
                handle = "elenavance_dev",
                avatarUrl = "https://images.unsplash.com/photo-1580489944761-15a19d654956?w=240&q=80",
                isVerified = false
            ),
            text = "Quoting tweets feels so much cleaner when the embedded card has its own tonal container and expressive rounded corners. Tap Quote on any post to test composing a quote tweet!",
            createdAt = "Mon Dec 28 06:50:00 +0000 2026",
            relativeTime = "3h",
            likeCount = 642,
            retweetCount = 88,
            replyCount = 31,
            quoteCount = 19,
            viewCount = 24900,
            quotedTweet = QuotedTweet(
                id = "demo_q_900",
                author = TweetAuthor(
                    id = "u_compose",
                    name = "Android Developers",
                    handle = "AndroidDev",
                    avatarUrl = "https://images.unsplash.com/photo-1519389950473-47ba0277781c?w=240&q=80",
                    isVerified = true
                ),
                text = "Jetpack Compose + Material 3 Expressive lets you build tactile, spring-driven interfaces with HorizontalFloatingToolbar, LoadingIndicator, and ToggleButton out of the box.",
                createdAt = "5h",
                url = "https://x.com/AndroidDev/status/demo_q_900"
            ),
            isDemo = true
        ),
        Tweet(
            id = "demo_1004",
            author = TweetAuthor(
                id = "u_photo",
                name = "Kyoto Frames",
                handle = "kyotoframes",
                avatarUrl = "https://images.unsplash.com/photo-1507003211169-0a1dd7228f2d?w=240&q=80",
                isVerified = true
            ),
            text = "Golden hour architecture study across 3 frames. Tap any photo to swipe through the pinch-to-zoom gallery.",
            createdAt = "Mon Dec 28 04:10:00 +0000 2026",
            relativeTime = "6h",
            likeCount = 8240,
            retweetCount = 1420,
            replyCount = 112,
            quoteCount = 95,
            viewCount = 310500,
            repostedBy = "Design Weekly",
            media = listOf(
                MediaItem(
                    id = "m_1004_1",
                    type = MediaType.PHOTO,
                    thumbnailUrl = "https://images.unsplash.com/photo-1493976040374-85c8e12f0c0e?w=1000&q=80",
                    mediaUrl = "https://images.unsplash.com/photo-1493976040374-85c8e12f0c0e?w=1600&q=90",
                    width = 1600,
                    height = 1067,
                    altText = "Kyoto street at sunset"
                ),
                MediaItem(
                    id = "m_1004_2",
                    type = MediaType.PHOTO,
                    thumbnailUrl = "https://images.unsplash.com/photo-1545569341-9eb8b30979d9?w=1000&q=80",
                    mediaUrl = "https://images.unsplash.com/photo-1545569341-9eb8b30979d9?w=1600&q=90",
                    width = 1600,
                    height = 1067,
                    altText = "Traditional wooden temple roof"
                ),
                MediaItem(
                    id = "m_1004_3",
                    type = MediaType.PHOTO,
                    thumbnailUrl = "https://images.unsplash.com/photo-1528360983277-13d401cdc186?w=1000&q=80",
                    mediaUrl = "https://images.unsplash.com/photo-1528360983277-13d401cdc186?w=1600&q=90",
                    width = 1600,
                    height = 1067,
                    altText = "Lantern-lit evening alleyway"
                )
            ),
            isDemo = true
        )
    )

    fun sampleRepliesFor(tweet: Tweet): List<Tweet> = listOf(
        Tweet(
            id = "${tweet.id}_reply_1",
            author = TweetAuthor(
                id = "u_r1",
                name = "Marcus Lin",
                handle = "marcuslin",
                avatarUrl = "https://images.unsplash.com/photo-1500648767791-00dcc994a43e?w=200&q=80",
                isVerified = false
            ),
            text = "The spring motion when toggling like and switching color palettes feels super snappy on Android 16!",
            createdAt = "Mon Dec 28 10:12:00 +0000 2026",
            relativeTime = "8m",
            likeCount = 41,
            replyCount = 2,
            replyingTo = tweet.author.handle,
            isDemo = true
        ),
        Tweet(
            id = "${tweet.id}_reply_2",
            author = TweetAuthor(
                id = "u_r2",
                name = "Sora Takahashi",
                handle = "sora_ui",
                avatarUrl = "https://images.unsplash.com/photo-1544005313-94ddf0286df2?w=200&q=80",
                isVerified = true
            ),
            text = "Love that the real X.com web interface runs in the backend while the entire reading and media experience stays native Compose.",
            createdAt = "Mon Dec 28 10:18:00 +0000 2026",
            relativeTime = "3m",
            likeCount = 29,
            replyCount = 1,
            replyingTo = tweet.author.handle,
            isDemo = true
        )
    )
}
