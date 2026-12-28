# Ptichka

A **Material 3 Expressive** Android client for **X (Twitter)** built with Kotlin & Jetpack Compose, powered by an embedded `x.com` web interface backend.

## Features

- **Material 3 Expressive Design (`material3:1.5.0`)**
  - `MaterialExpressiveTheme` with spring-physics `MotionScheme.expressive()`
  - `HorizontalFloatingToolbar`, `PullToRefreshDefaults.LoadingIndicator`, `ContainedLoadingIndicator`, and `ToggleButton`
  - **4 switchable color seeds** (Vibrant Violet, Ocean Teal, Warm Coral, Monochrome) + Light/Dark/System modes + Android 12+ Dynamic Color
- **Embedded X.com Web Interface Backend**
  - Real `https://x.com/i/flow/login` WebView sign-in (cookies and credentials stay directly between you and X)
  - Passive GraphQL interception (`HomeTimeline`, `HomeLatestTimeline`, `TweetDetail`, `SearchTimeline`) + live `queryId` harvesting + DOM fallback
  - Dedicated **X Web** tab to inspect or interact directly with the live web session anytime
- **Core X Functionality**
  - View **For you** & **Following** timelines, tweet threads/replies, and search results
  - **Like** and **Repost** with optimistic spring animations
  - **Quote**, **Reply**, and **Compose** posts in an expressive bottom sheet
  - **Watch Media** — multi-photo zoomable gallery + native **AndroidX Media3 ExoPlayer** HD video & looping GIF playback
- **In-App Update Checker**
  - Settings → **Check for updates** checks the latest release directly from `PatheticNeatness/Ptichka` on GitHub and links to the latest APK download.

## Building from Source

```bash
./gradlew testDebugUnitTest assembleDebug
```

## License

MIT
