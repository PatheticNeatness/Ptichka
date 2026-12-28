package com.ptichka.client.ui.i18n

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import com.ptichka.client.model.AppLanguage
import com.ptichka.client.model.ColorSeed
import com.ptichka.client.model.FeedTab
import com.ptichka.client.model.ProfileSection
import com.ptichka.client.model.ThemeMode
import com.ptichka.client.model.TranslationEngine
import java.util.Locale

@Immutable
data class PtichkaStrings(
    val isRussian: Boolean,

    // General & Navigation
    val appName: String,
    val navHome: String,
    val navSearch: String,
    val navMyPage: String,
    val navNewPost: String,
    val navOpenXWeb: String,
    val back: String,
    val close: String,
    val reload: String,
    val done: String,
    val refresh: String,
    val settings: String,
    val cancel: String,
    val delete: String,
    val verified: String,
    val protectedAccount: String,
    val loadMore: String,

    // Sign-in Screen
    val signInTagline: String,
    val signInChipBackend: String,
    val signInChipVideo: String,
    val signInChipMotion: String,
    val signInHowItWorksTitle: String,
    val signInHowItWorksBody: String,
    val signInWithX: String,
    val exploreDemoFeed: String,
    val signOut: String,

    // Feed Screen
    val feedForYou: String,
    val feedFollowing: String,
    val feedDemoSubtitle: String,
    val feedLoadMorePosts: String,
    val feedSyncing: (String) -> String,
    val feedWaiting: (String) -> String,
    val feedWebSessionLoading: String,
    val feedOpsDetected: (Int) -> String,
    val feedRetrySync: String,

    // Search Screen
    val searchTitle: String,
    val searchPlaceholder: String,
    val searchClear: String,
    val searchPromptEmpty: String,
    val searchNoMatches: String,

    // Tweet Card
    val deletePostTitle: String,
    val deletePostConfirmBody: String,
    val repostedBy: (String) -> String,
    val replyingTo: (String) -> String,
    val showMore: String,
    val showLess: String,
    val translateFrom: (String) -> String,
    val translatePost: String,
    val translating: String,
    val tapToRetry: (String) -> String,
    val translatedFrom: (String) -> String,
    val translated: String,
    val showTranslation: String,
    val hideTranslation: String,
    val like: String,
    val unlike: String,
    val reply: String,
    val repost: String,
    val quote: String,
    val shareOrCopy: String,
    val copyLink: String,
    val copyEmbedLink: String,
    val shareVia: String,
    val deletePost: String,
    val linkCopied: String,
    val embedLinkCopied: String,
    val sharePostChooser: String,

    // Tweet Detail Screen
    val postTitle: String,
    val threadBadge: (Int) -> String,
    val repliesHeader: String,
    val loadingMoreReplies: String,
    val loadMoreReplies: String,
    val noRepliesYet: String,
    val noVisibleRepliesHint: String,
    val fetchReplies: String,
    val openPostInXWeb: String,

    // User Profile / My Page
    val myPage: String,
    val loadingMyPage: String,
    val detectingAccountAuto: String,
    val manualHandleHint: String,
    val retryAutoDetect: String,
    val enterUsernameLabel: String,
    val enterUsernamePlaceholder: String,
    val loadMyPage: String,
    val profileLinkCopied: String,
    val copyProfileLink: String,
    val shareProfile: String,
    val follow: String,
    val following: String,
    val followers: String,
    val posts: String,
    val joinedPrefix: (String) -> String,
    val profileSectionPosts: String,
    val profileSectionReplies: String,
    val profileSectionLikes: String,
    val profileSectionMedia: String,
    val profileEmptySection: (String, String) -> String,

    // Composer Sheet
    val composerNewPost: String,
    val composerQuotePost: String,
    val composerReplyTo: (String) -> String,
    val composerPlaceholderPost: String,
    val composerPlaceholderQuote: String,
    val composerPlaceholderReply: String,
    val composerSubmitPost: String,
    val composerSubmitQuote: String,
    val composerSubmitReply: String,
    val closeComposer: String,

    // Internal Web Browser Header
    val webSignInTitle: String,
    val webBrowserTitle: String,
    val closeXWeb: String,

    // Media Viewer
    val closeMediaViewer: String,
    val fullScreenPhoto: String,

    // Settings Sheet
    val settingsTitle: String,
    val settingsSubtitle: String,
    val sectionAccount: String,
    val refreshAccountInfo: String,
    val signedInToX: String,
    val demoPreview: String,
    val notSignedIn: String,
    val offlineSampleFeed: String,
    val signInWithYourXAccount: String,
    val badgeSignedIn: String,
    val badgeDemo: String,
    val badgeSignedOut: String,
    val fieldLogin: String,
    val fieldEmail: String,
    val emailNotExposed: String,
    val fieldAccountLang: String,
    val fieldJoined: String,
    val fieldPrivacy: String,
    val privacyProtected: String,
    val privacyPublic: String,
    val viewMyProfile: (String) -> String,
    val logOut: String,
    val clearWebCacheAndResync: String,

    // App Language Section
    val sectionAppLanguage: String,
    val appLanguageSubtitle: String,
    val langSystem: String,
    val langEnglish: String,
    val langRussian: String,

    // Translation & AI Section
    val sectionTranslation: String,
    val autoTranslateTitle: String,
    val autoTranslateSubtitle: String,
    val translateInto: String,
    val translationProvider: String,
    val apiBaseUrl: String,
    val modelName: String,
    val apiKeyLocal: String,

    // Feed & Experience Section
    val sectionFeedExperience: String,
    val hidePromotedTitle: String,
    val hidePromotedSubtitle: String,
    val keepForYouFocusedTitle: String,
    val keepForYouFocusedSubtitle: String,
    val autoHideBarsTitle: String,
    val autoHideBarsSubtitle: String,
    val startVideosMutedTitle: String,
    val startVideosMutedSubtitle: String,
    val openExternalBrowserTitle: String,
    val openExternalBrowserOnSub: String,
    val openExternalBrowserOffSub: String,

    // Appearance Section
    val sectionAppearance: String,
    val themeSystem: String,
    val themeLight: String,
    val themeDark: String,
    val dynamicColorTitle: String,
    val dynamicColorSubtitle: String,
    val colorSeedTitle: String,

    // App Updates Section
    val sectionAppUpdates: String,
    val checkButton: String,
    val checkingReleases: String,
    val upToDate: (String) -> String,
    val updateAvailable: (String) -> String,
    val downloadAndInstall: String,
    val downloadingRelease: (String, String) -> String,
    val installingRelease: (String) -> String,
    val relaunchNotice: String,
    val readyToInstall: (String) -> String,
    val allowInstallPermissionHint: String,
    val installTag: (String) -> String,
    val changelogHeader: String,
    val expandChangelog: String,
    val collapseChangelog: String,
    val loadingRecentReleases: String,
    val tapCheckForChangelog: String,
    val badgeInstalled: String,
    val noReleaseNotes: String,

    // Snackbars / Feedback
    val couldNotOpenExternalBrowser: String,
    val signedInSyncing: String,
    val demoModeActive: String,
    val signedOutToast: String,
    val demoFeedUpToDate: String,
    val signInForInfiniteFeed: String,
    val sendingToX: String,
    val refreshingAccountProfile: String,
    val postDeletedDemo: String,
    val replyAddedDemo: String,
    val quotePostedDemo: String,
    val postPublishedDemo: String,
    val postUpToDate: String,
    val cacheClearedResyncing: String,
    val updateInstalledRelaunching: String,
    val updateDownloadFailed: (String) -> String,
    val updateInstallFailed: (String) -> String,
    val allowInstallThenTap: String,
    val checkUpdatesFailed: (String) -> String,
    val upToDateToast: (String) -> String,
    val updateAvailableToast: (String) -> String
) {
    fun feedTabLabel(tab: FeedTab): String = when (tab) {
        FeedTab.FOR_YOU -> feedForYou
        FeedTab.FOLLOWING -> feedFollowing
    }

    fun themeModeLabel(mode: ThemeMode): String = when (mode) {
        ThemeMode.SYSTEM -> themeSystem
        ThemeMode.LIGHT -> themeLight
        ThemeMode.DARK -> themeDark
    }

    fun profileSectionLabel(section: ProfileSection): String = when (section) {
        ProfileSection.POSTS -> profileSectionPosts
        ProfileSection.REPLIES -> profileSectionReplies
        ProfileSection.LIKES -> profileSectionLikes
        ProfileSection.MEDIA -> profileSectionMedia
    }

    fun appLanguageLabel(lang: AppLanguage): String = when (lang) {
        AppLanguage.SYSTEM -> langSystem
        AppLanguage.ENGLISH -> langEnglish
        AppLanguage.RUSSIAN -> langRussian
    }

    fun translationEngineLabel(engine: TranslationEngine): String = if (isRussian) {
        when (engine) {
            TranslationEngine.BUILT_IN -> "Встроенный переводчик"
            TranslationEngine.GEMINI_AI -> "Gemini AI"
            TranslationEngine.OPENAI_COMPATIBLE -> "OpenAI / свой ИИ"
        }
    } else {
        engine.label
    }

    fun translationEngineSubtitle(engine: TranslationEngine): String = if (isRussian) {
        when (engine) {
            TranslationEngine.BUILT_IN -> "Быстрый автоперевод без API-ключа"
            TranslationEngine.GEMINI_AI -> "Естественный перевод через Google Gemini API"
            TranslationEngine.OPENAI_COMPATIBLE -> "OpenAI, OpenRouter, DeepSeek или свой сервер"
        }
    } else {
        engine.subtitle
    }

    fun colorSeedLabel(seed: ColorSeed): String = if (isRussian) {
        when (seed) {
            ColorSeed.VIBRANT_VIOLET -> "Яркий фиолетовый"
            ColorSeed.OCEAN_TEAL -> "Океанская бирюза"
            ColorSeed.WARM_CORAL -> "Тёплый коралл"
            ColorSeed.MONOCHROME -> "Монохром"
        }
    } else {
        seed.label
    }

    fun colorSeedSubtitle(seed: ColorSeed): String = if (isRussian) {
        when (seed) {
            ColorSeed.VIBRANT_VIOLET -> "Выразительный индиго и электрическая орхидея"
            ColorSeed.OCEAN_TEAL -> "Глубокая морская бирюза и тёплый янтарь"
            ColorSeed.WARM_CORAL -> "Солнечный коралл и ягодная слива"
            ColorSeed.MONOCHROME -> "Контрастный чёрно-белый стиль X"
        }
    } else {
        seed.subtitle
    }

    fun languageDisplayName(code: String): String {
        val clean = code.trim().lowercase().substringBefore("-")
        if (!isRussian) {
            return when (clean) {
                "en" -> "English"
                "ru" -> "Russian"
                "es" -> "Spanish"
                "fr" -> "French"
                "de" -> "German"
                "ja" -> "Japanese"
                "ko" -> "Korean"
                "zh" -> "Chinese"
                "uk" -> "Ukrainian"
                "pt" -> "Portuguese"
                "it" -> "Italian"
                "tr" -> "Turkish"
                "ar" -> "Arabic"
                "pl" -> "Polish"
                "hi" -> "Hindi"
                "" , "und", "zxx" -> "Unknown"
                else -> Locale.forLanguageTag(clean).getDisplayLanguage(Locale.ENGLISH).ifBlank { clean.uppercase() }
            }
        }
        return when (clean) {
            "en" -> "английского"
            "ru" -> "русского"
            "es" -> "испанского"
            "fr" -> "французского"
            "de" -> "немецкого"
            "ja" -> "японского"
            "ko" -> "корейского"
            "zh" -> "китайского"
            "uk" -> "украинского"
            "pt" -> "португальского"
            "it" -> "итальянского"
            "tr" -> "турецкого"
            "ar" -> "арабского"
            "pl" -> "польского"
            "hi" -> "хинди"
            "", "und", "zxx" -> "неизвестного языка"
            else -> clean.uppercase()
        }
    }

    fun languageNominativeName(code: String): String {
        val clean = code.trim().lowercase().substringBefore("-")
        if (!isRussian) return languageDisplayName(code)
        return when (clean) {
            "en" -> "Английский"
            "ru" -> "Русский"
            "es" -> "Испанский"
            "fr" -> "Французский"
            "de" -> "Немецкий"
            "ja" -> "Японский"
            "ko" -> "Корейский"
            "zh" -> "Китайский"
            "uk" -> "Украинский"
            "pt" -> "Португальский"
            "it" -> "Итальянский"
            "tr" -> "Турецкий"
            "ar" -> "Арабский"
            "pl" -> "Польский"
            "hi" -> "Хинди"
            "", "und", "zxx" -> "Неизвестно"
            else -> clean.uppercase()
        }
    }
}

val EnglishStrings = PtichkaStrings(
    isRussian = false,
    appName = "Ptichka",
    navHome = "Home timeline",
    navSearch = "Search X",
    navMyPage = "My Page",
    navNewPost = "New post",
    navOpenXWeb = "Open current page in X Web",
    back = "Back",
    close = "Close",
    reload = "Reload page",
    done = "Done",
    refresh = "Refresh",
    settings = "Settings & updates",
    cancel = "Cancel",
    delete = "Delete",
    verified = "Verified",
    protectedAccount = "Protected account",
    loadMore = "Load more",

    signInTagline = "A Material 3 Expressive client for X, powered directly by X's web interface in an embedded session.",
    signInChipBackend = "X Web Backend",
    signInChipVideo = "HD Media3 Video",
    signInChipMotion = "M3 Expressive Motion",
    signInHowItWorksTitle = "How sign-in works",
    signInHowItWorksBody = "Tapping Sign in opens the official x.com login page directly inside the app's WebView. Your credentials stay between you and X — Ptichka reads your authenticated timeline and executes likes & quotes locally.",
    signInWithX = "Sign in with X",
    exploreDemoFeed = "Explore Demo Feed First",
    signOut = "Sign out",

    feedForYou = "For you",
    feedFollowing = "Following",
    feedDemoSubtitle = "Demo Preview · Tap Sign in for live X",
    feedLoadMorePosts = "Load more posts",
    feedSyncing = { tab -> "Syncing $tab…" },
    feedWaiting = { tab -> "Waiting for $tab feed" },
    feedWebSessionLoading = "X's web session is loading in the background.",
    feedOpsDetected = { n -> "$n API ops detected" },
    feedRetrySync = "Retry Sync",

    searchTitle = "Explore X",
    searchPlaceholder = "Search posts, people, or #tags",
    searchClear = "Clear search",
    searchPromptEmpty = "Search X via your live web session",
    searchNoMatches = "No matching posts found yet",

    deletePostTitle = "Delete post?",
    deletePostConfirmBody = "This will permanently remove your post from X.",
    repostedBy = { who -> "$who reposted" },
    replyingTo = { handle -> "Replying to @$handle" },
    showMore = "Load more",
    showLess = "Show less",
    translateFrom = { lang -> "Translate from $lang" },
    translatePost = "Translate post",
    translating = "Translating…",
    tapToRetry = { err -> "$err · Tap to retry" },
    translatedFrom = { lang -> "Translated from $lang" },
    translated = "Translated",
    showTranslation = "Show translation",
    hideTranslation = "Hide",
    like = "Like",
    unlike = "Unlike",
    reply = "Reply",
    repost = "Repost",
    quote = "Quote",
    shareOrCopy = "Share or copy link",
    copyLink = "Copy link",
    copyEmbedLink = "Copy embed link (fxtwitter)",
    shareVia = "Share via…",
    deletePost = "Delete post",
    linkCopied = "Link copied to clipboard",
    embedLinkCopied = "Embed link copied to clipboard",
    sharePostChooser = "Share post",

    postTitle = "Post",
    threadBadge = { count -> "Thread ($count posts)" },
    repliesHeader = "Replies",
    loadingMoreReplies = "Loading more replies…",
    loadMoreReplies = "Load more replies",
    noRepliesYet = "No replies loaded yet",
    noVisibleRepliesHint = "No visible replies loaded yet (some replies on X may be hidden, from protected accounts, or deleted)",
    fetchReplies = "Fetch replies",
    openPostInXWeb = "Open post in X Web",

    myPage = "My Page",
    loadingMyPage = "Loading My Page…",
    detectingAccountAuto = "Detecting your signed-in X account automatically…",
    manualHandleHint = "Still waiting for X to return your @username. You can retry auto-detect or enter it once below.",
    retryAutoDetect = "Retry auto-detect",
    enterUsernameLabel = "Or enter your X @username",
    enterUsernamePlaceholder = "e.g. elonmusk",
    loadMyPage = "Load My Page",
    profileLinkCopied = "Profile link copied",
    copyProfileLink = "Copy profile link",
    shareProfile = "Share profile",
    follow = "Follow",
    following = "Following",
    followers = "Followers",
    posts = "Posts",
    joinedPrefix = { date -> "Joined $date" },
    profileSectionPosts = "Posts",
    profileSectionReplies = "Replies",
    profileSectionLikes = "Likes",
    profileSectionMedia = "Media",
    profileEmptySection = { sec, handle -> "No ${sec.lowercase()} loaded for @$handle yet" },

    composerNewPost = "New post",
    composerQuotePost = "Quote post",
    composerReplyTo = { handle -> "Reply to @$handle" },
    composerPlaceholderPost = "What's happening?",
    composerPlaceholderQuote = "Add your commentary…",
    composerPlaceholderReply = "Post your reply…",
    composerSubmitPost = "Post",
    composerSubmitQuote = "Post Quote",
    composerSubmitReply = "Reply",
    closeComposer = "Close composer",

    webSignInTitle = "Sign in to X",
    webBrowserTitle = "X Web",
    closeXWeb = "Close X Web",

    closeMediaViewer = "Close media viewer",
    fullScreenPhoto = "Full screen photo",

    settingsTitle = "Ptichka Settings",
    settingsSubtitle = "Manage your X profile, language, translation engine, feed behavior, appearance, and updates.",
    sectionAccount = "Account",
    refreshAccountInfo = "Refresh account info",
    signedInToX = "Signed in to X",
    demoPreview = "Demo Preview",
    notSignedIn = "Not signed in",
    offlineSampleFeed = "Offline sample feed",
    signInWithYourXAccount = "Sign in with your X account",
    badgeSignedIn = "Signed in",
    badgeDemo = "Demo",
    badgeSignedOut = "Signed out",
    fieldLogin = "Login",
    fieldEmail = "Email",
    emailNotExposed = "Not exposed by X web session",
    fieldAccountLang = "Account language",
    fieldJoined = "Joined",
    fieldPrivacy = "Privacy",
    privacyProtected = "Protected",
    privacyPublic = "Public",
    viewMyProfile = { handle -> "View my profile (@$handle)" },
    logOut = "Log out",
    clearWebCacheAndResync = "Clear X web cache & resync feed",

    sectionAppLanguage = "App language",
    appLanguageSubtitle = "Switch interface language instantly without reloading X",
    langSystem = "System",
    langEnglish = "English",
    langRussian = "Русский",

    sectionTranslation = "Translation & AI",
    autoTranslateTitle = "Auto-translate foreign posts",
    autoTranslateSubtitle = "Automatically translate posts in other languages with source language badge",
    translateInto = "Translate into",
    translationProvider = "Translation provider",
    apiBaseUrl = "API Base URL",
    modelName = "Model name",
    apiKeyLocal = "API Key (stored locally on device)",

    sectionFeedExperience = "Feed & experience",
    hidePromotedTitle = "Hide promoted posts",
    hidePromotedSubtitle = "Filter ads and promoted items from timelines",
    keepForYouFocusedTitle = "Keep For You focused",
    keepForYouFocusedSubtitle = "Hide nested conversation sub-replies in main feed",
    autoHideBarsTitle = "Auto-hide bars on scroll",
    autoHideBarsSubtitle = "Temporarily hide top & bottom bars while scrolling",
    startVideosMutedTitle = "Start videos muted",
    startVideosMutedSubtitle = "Open video viewer with audio muted by default",
    openExternalBrowserTitle = "Open X Web in external browser",
    openExternalBrowserOnSub = "Opens current page in your phone's external browser",
    openExternalBrowserOffSub = "Opens current page in Ptichka's internal X web view",

    sectionAppearance = "Appearance",
    themeSystem = "System",
    themeLight = "Light",
    themeDark = "Dark",
    dynamicColorTitle = "Android Dynamic Color",
    dynamicColorSubtitle = "Match your system wallpaper palette",
    colorSeedTitle = "Color seed",

    sectionAppUpdates = "App updates",
    checkButton = "Check",
    checkingReleases = "Checking GitHub Releases…",
    upToDate = { v -> "You're up to date (v$v)" },
    updateAvailable = { tag -> "Update available: $tag" },
    downloadAndInstall = "Download & Install",
    downloadingRelease = { tag, sz -> "Downloading $tag… ($sz)" },
    installingRelease = { tag -> "Installing $tag…" },
    relaunchNotice = "Ptichka will relaunch automatically once installed",
    readyToInstall = { tag -> "$tag ready to install" },
    allowInstallPermissionHint = "Enable 'Allow from this source' for Ptichka in Android Settings, then tap Install below.",
    installTag = { tag -> "Install $tag" },
    changelogHeader = "Changelog (last 5 versions)",
    expandChangelog = "Expand changelog",
    collapseChangelog = "Collapse changelog",
    loadingRecentReleases = "Loading recent release notes…",
    tapCheckForChangelog = "Tap Check to load changelog history from GitHub.",
    badgeInstalled = "Installed",
    noReleaseNotes = "No release notes provided.",

    couldNotOpenExternalBrowser = "Could not open external browser",
    signedInSyncing = "Signed in to X! Syncing your timeline…",
    demoModeActive = "Demo mode active — sign in anytime from top bar",
    signedOutToast = "Signed out of X",
    demoFeedUpToDate = "Demo feed up to date",
    signInForInfiniteFeed = "Sign in to X to load infinite live timeline",
    sendingToX = "Sending to X…",
    refreshingAccountProfile = "Refreshing account profile…",
    postDeletedDemo = "Post deleted (Demo Mode)",
    replyAddedDemo = "Reply added (Demo Mode)",
    quotePostedDemo = "Quote posted (Demo Mode)",
    postPublishedDemo = "Post published (Demo Mode)",
    postUpToDate = "Post up to date",
    cacheClearedResyncing = "Cleared X web cache — resyncing feed…",
    updateInstalledRelaunching = "Update installed! Relaunching Ptichka…",
    updateDownloadFailed = { msg -> "Update download failed: $msg" },
    updateInstallFailed = { msg -> "Update install failed: $msg" },
    allowInstallThenTap = "Allow installing updates from Ptichka, then tap Install",
    checkUpdatesFailed = { msg -> "Could not check updates: $msg" },
    upToDateToast = { v -> "You're on the latest Ptichka (v$v)" },
    updateAvailableToast = { tag -> "Update available: $tag" }
)

val RussianStrings = PtichkaStrings(
    isRussian = true,
    appName = "Ptichka",
    navHome = "Лента",
    navSearch = "Поиск в X",
    navMyPage = "Моя страница",
    navNewPost = "Новый пост",
    navOpenXWeb = "Открыть текущую страницу в X Веб",
    back = "Назад",
    close = "Закрыть",
    reload = "Обновить страницу",
    done = "Готово",
    refresh = "Обновить",
    settings = "Настройки и обновления",
    cancel = "Отмена",
    delete = "Удалить",
    verified = "Подтверждённый аккаунт",
    protectedAccount = "Закрытый аккаунт",
    loadMore = "Загрузить ещё",

    signInTagline = "Клиент X в стиле Material 3 Expressive на базе встроенной веб-сессии x.com.",
    signInChipBackend = "Веб-бэкенд X",
    signInChipVideo = "HD-видео Media3",
    signInChipMotion = "Анимации M3 Expressive",
    signInHowItWorksTitle = "Как работает вход",
    signInHowItWorksBody = "Нажатие «Войти через X» открывает официальную страницу входа x.com прямо в приложении. Ваши данные остаются только между вами и X — Ptichka локально читает вашу ленту и выполняет лайки, репосты и цитаты.",
    signInWithX = "Войти через X",
    exploreDemoFeed = "Открыть демо-ленту",
    signOut = "Выйти",

    feedForYou = "Для вас",
    feedFollowing = "Подписки",
    feedDemoSubtitle = "Демо-режим · Нажмите «Войти» для живой ленты X",
    feedLoadMorePosts = "Загрузить ещё посты",
    feedSyncing = { tab -> "Синхронизация «$tab»…" },
    feedWaiting = { tab -> "Ожидание ленты «$tab»" },
    feedWebSessionLoading = "Веб-сессия X загружается в фоне.",
    feedOpsDetected = { n -> "Обнаружено $n API-операций" },
    feedRetrySync = "Повторить",

    searchTitle = "Поиск в X",
    searchPlaceholder = "Поиск постов, людей или #тегов",
    searchClear = "Очистить поиск",
    searchPromptEmpty = "Ищите в X через вашу активную веб-сессию",
    searchNoMatches = "Подходящих постов пока не найдено",

    deletePostTitle = "Удалить пост?",
    deletePostConfirmBody = "Пост будет навсегда удалён из X.",
    repostedBy = { who -> "$who сделал(а) репост" },
    replyingTo = { handle -> "В ответ @$handle" },
    showMore = "Показать полностью",
    showLess = "Свернуть",
    translateFrom = { lang -> "Перевести с $lang" },
    translatePost = "Перевести пост",
    translating = "Перевод…",
    tapToRetry = { err -> "$err · Нажмите для повтора" },
    translatedFrom = { lang -> "Переведено с $lang" },
    translated = "Переведено",
    showTranslation = "Показать перевод",
    hideTranslation = "Скрыть",
    like = "Нравится",
    unlike = "Убрать лайк",
    reply = "Ответить",
    repost = "Репост",
    quote = "Цитата",
    shareOrCopy = "Поделиться или скопировать ссылку",
    copyLink = "Скопировать ссылку",
    copyEmbedLink = "Скопировать embed-ссылку (fxtwitter)",
    shareVia = "Поделиться…",
    deletePost = "Удалить пост",
    linkCopied = "Ссылка скопирована в буфер обмена",
    embedLinkCopied = "Embed-ссылка скопирована в буфер обмена",
    sharePostChooser = "Поделиться постом",

    postTitle = "Пост",
    threadBadge = { count -> "Ветка ($count)" },
    repliesHeader = "Ответы",
    loadingMoreReplies = "Загрузка ответов…",
    loadMoreReplies = "Загрузить ещё ответы",
    noRepliesYet = "Ответов пока нет",
    noVisibleRepliesHint = "Видимых ответов пока нет (часть ответов в X может быть скрыта, удалена или от закрытых аккаунтов)",
    fetchReplies = "Загрузить ответы",
    openPostInXWeb = "Открыть пост в X Веб",

    myPage = "Моя страница",
    loadingMyPage = "Загрузка профиля…",
    detectingAccountAuto = "Определяем ваш аккаунт X автоматически…",
    manualHandleHint = "X всё ещё не вернул ваш @логин. Повторите автоопределение или введите его один раз ниже.",
    retryAutoDetect = "Повторить автоопределение",
    enterUsernameLabel = "Или введите ваш @логин в X",
    enterUsernamePlaceholder = "например, elonmusk",
    loadMyPage = "Открыть мою страницу",
    profileLinkCopied = "Ссылка на профиль скопирована",
    copyProfileLink = "Скопировать ссылку на профиль",
    shareProfile = "Поделиться профилем",
    follow = "Читать",
    following = "Читаете",
    followers = "Читатели",
    posts = "Посты",
    joinedPrefix = { date -> "Регистрация: $date" },
    profileSectionPosts = "Посты",
    profileSectionReplies = "Ответы",
    profileSectionLikes = "Нравится",
    profileSectionMedia = "Медиа",
    profileEmptySection = { sec, handle -> "В разделе «${sec.lowercase()}» для @$handle пока нет записей" },

    composerNewPost = "Новый пост",
    composerQuotePost = "Цитата",
    composerReplyTo = { handle -> "Ответ @$handle" },
    composerPlaceholderPost = "Что происходит?",
    composerPlaceholderQuote = "Добавьте комментарий…",
    composerPlaceholderReply = "Напишите ответ…",
    composerSubmitPost = "Опубликовать",
    composerSubmitQuote = "Цитировать",
    composerSubmitReply = "Ответить",
    closeComposer = "Закрыть редактор",

    webSignInTitle = "Вход в X",
    webBrowserTitle = "X Веб",
    closeXWeb = "Закрыть X Веб",

    closeMediaViewer = "Закрыть просмотр медиа",
    fullScreenPhoto = "Фото на весь экран",

    settingsTitle = "Настройки Ptichka",
    settingsSubtitle = "Профиль X, язык приложения, переводчик, лента, оформление и обновления.",
    sectionAccount = "Аккаунт",
    refreshAccountInfo = "Обновить данные аккаунта",
    signedInToX = "Вход в X выполнен",
    demoPreview = "Демо-режим",
    notSignedIn = "Вход не выполнен",
    offlineSampleFeed = "Офлайн демо-лента",
    signInWithYourXAccount = "Войдите в свой аккаунт X",
    badgeSignedIn = "В сети",
    badgeDemo = "Демо",
    badgeSignedOut = "Не в сети",
    fieldLogin = "Логин",
    fieldEmail = "Эл. почта",
    emailNotExposed = "Не передаётся веб-сессией X",
    fieldAccountLang = "Язык аккаунта",
    fieldJoined = "Регистрация",
    fieldPrivacy = "Приватность",
    privacyProtected = "Закрытый",
    privacyPublic = "Открытый",
    viewMyProfile = { handle -> "Открыть мой профиль (@$handle)" },
    logOut = "Выйти из аккаунта",
    clearWebCacheAndResync = "Очистить кэш X и обновить ленту",

    sectionAppLanguage = "Язык приложения",
    appLanguageSubtitle = "Мгновенно меняет язык интерфейса без перезагрузки X",
    langSystem = "Системный",
    langEnglish = "English",
    langRussian = "Русский",

    sectionTranslation = "Перевод и ИИ",
    autoTranslateTitle = "Автоперевод иностранных постов",
    autoTranslateSubtitle = "Автоматически переводить посты на других языках с указанием языка оригинала",
    translateInto = "Переводить на",
    translationProvider = "Провайдер перевода",
    apiBaseUrl = "Базовый URL API",
    modelName = "Название модели",
    apiKeyLocal = "API-ключ (хранится локально на устройстве)",

    sectionFeedExperience = "Лента и интерфейс",
    hidePromotedTitle = "Скрывать рекламу",
    hidePromotedSubtitle = "Убирать рекламные и продвигаемые посты из ленты",
    keepForYouFocusedTitle = "Фокус в «Для вас»",
    keepForYouFocusedSubtitle = "Скрывать сторонние ответы внутри основной ленты",
    autoHideBarsTitle = "Скрывать панели при прокрутке",
    autoHideBarsSubtitle = "Временно скрывать верхнюю и нижнюю панели во время скролла",
    startVideosMutedTitle = "Запускать видео без звука",
    startVideosMutedSubtitle = "Открывать просмотр видео с выключенным звуком по умолчанию",
    openExternalBrowserTitle = "Открывать X Веб во внешнем браузере",
    openExternalBrowserOnSub = "Открывает текущую страницу во внешнем браузере телефона",
    openExternalBrowserOffSub = "Открывает текущую страницу во встроенном браузере Ptichka",

    sectionAppearance = "Оформление",
    themeSystem = "Системная",
    themeLight = "Светлая",
    themeDark = "Тёмная",
    dynamicColorTitle = "Динамические цвета Android",
    dynamicColorSubtitle = "Подстраивать палитру под обои системы",
    colorSeedTitle = "Цветовая палитра",

    sectionAppUpdates = "Обновления приложения",
    checkButton = "Проверить",
    checkingReleases = "Проверка релизов на GitHub…",
    upToDate = { v -> "Установлена последняя версия (v$v)" },
    updateAvailable = { tag -> "Доступно обновление: $tag" },
    downloadAndInstall = "Скачать и установить",
    downloadingRelease = { tag, sz -> "Загрузка $tag… ($sz)" },
    installingRelease = { tag -> "Установка $tag…" },
    relaunchNotice = "Ptichka перезапустится автоматически после установки",
    readyToInstall = { tag -> "$tag готово к установке" },
    allowInstallPermissionHint = "Включите «Установка из неизвестных источников» для Ptichka в настройках Android, затем нажмите «Установить» ниже.",
    installTag = { tag -> "Установить $tag" },
    changelogHeader = "Список изменений (последние 5 версий)",
    expandChangelog = "Развернуть список изменений",
    collapseChangelog = "Свернуть список изменений",
    loadingRecentReleases = "Загрузка истории изменений…",
    tapCheckForChangelog = "Нажмите «Проверить», чтобы загрузить историю изменений с GitHub.",
    badgeInstalled = "Установлена",
    noReleaseNotes = "Описание релиза отсутствует.",

    couldNotOpenExternalBrowser = "Не удалось открыть внешний браузер",
    signedInSyncing = "Вход в X выполнен! Синхронизация ленты…",
    demoModeActive = "Демо-режим активен — войдите в любое время вверху",
    signedOutToast = "Вы вышли из аккаунта X",
    demoFeedUpToDate = "Демо-лента обновлена",
    signInForInfiniteFeed = "Войдите в X для загрузки бесконечной ленты",
    sendingToX = "Отправка в X…",
    refreshingAccountProfile = "Обновление данных аккаунта…",
    postDeletedDemo = "Пост удалён (демо-режим)",
    replyAddedDemo = "Ответ добавлен (демо-режим)",
    quotePostedDemo = "Цитата опубликована (демо-режим)",
    postPublishedDemo = "Пост опубликован (демо-режим)",
    postUpToDate = "Пост обновлён",
    cacheClearedResyncing = "Кэш X очищен — синхронизация ленты…",
    updateInstalledRelaunching = "Обновление установлено! Перезапуск Ptichka…",
    updateDownloadFailed = { msg -> "Ошибка загрузки обновления: $msg" },
    updateInstallFailed = { msg -> "Ошибка установки обновления: $msg" },
    allowInstallThenTap = "Разрешите установку обновлений из Ptichka, затем нажмите «Установить»",
    checkUpdatesFailed = { msg -> "Не удалось проверить обновления: $msg" },
    upToDateToast = { v -> "У вас последняя версия Ptichka (v$v)" },
    updateAvailableToast = { tag -> "Доступно обновление: $tag" }
)

fun resolveAppStrings(
    language: AppLanguage,
    systemLocale: Locale = Locale.getDefault()
): PtichkaStrings {
    return when (language) {
        AppLanguage.ENGLISH -> EnglishStrings
        AppLanguage.RUSSIAN -> RussianStrings
        AppLanguage.SYSTEM -> {
            if (systemLocale.language.equals("ru", ignoreCase = true)) RussianStrings else EnglishStrings
        }
    }
}

val LocalAppStrings = staticCompositionLocalOf<PtichkaStrings> { EnglishStrings }
