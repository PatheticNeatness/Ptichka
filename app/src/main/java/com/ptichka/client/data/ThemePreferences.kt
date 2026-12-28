package com.ptichka.client.data

import android.content.Context
import com.ptichka.client.model.AppLanguage
import com.ptichka.client.model.AppSettings
import com.ptichka.client.model.ColorSeed
import com.ptichka.client.model.ThemeMode
import com.ptichka.client.model.ThemeSettings
import com.ptichka.client.model.TranslationEngine
import com.ptichka.client.model.TranslationSettings
import java.util.Locale

class ThemePreferences(context: Context) {
    private val prefs = context.getSharedPreferences("ptichka_theme_prefs", Context.MODE_PRIVATE)

    fun load(): ThemeSettings {
        val modeName = prefs.getString(KEY_THEME_MODE, ThemeMode.SYSTEM.name)
        val seedName = prefs.getString(KEY_COLOR_SEED, ColorSeed.VIBRANT_VIOLET.name)
        val dynamic = prefs.getBoolean(KEY_DYNAMIC_COLOR, false)

        return ThemeSettings(
            themeMode = ThemeMode.entries.find { it.name == modeName } ?: ThemeMode.SYSTEM,
            colorSeed = ColorSeed.entries.find { it.name == seedName } ?: ColorSeed.VIBRANT_VIOLET,
            useDynamicColor = dynamic
        )
    }

    fun save(settings: ThemeSettings) {
        prefs.edit()
            .putString(KEY_THEME_MODE, settings.themeMode.name)
            .putString(KEY_COLOR_SEED, settings.colorSeed.name)
            .putBoolean(KEY_DYNAMIC_COLOR, settings.useDynamicColor)
            .apply()
    }

    fun loadAppSettings(): AppSettings {
        val langName = prefs.getString(KEY_APP_LANGUAGE, AppLanguage.SYSTEM.name)
        return AppSettings(
            hidePromotedPosts = prefs.getBoolean(KEY_HIDE_PROMOTED, true),
            hideInlineRepliesInFeed = prefs.getBoolean(KEY_HIDE_INLINE_REPLIES, true),
            autoHideBarsOnScroll = prefs.getBoolean(KEY_AUTO_HIDE_BARS, true),
            startVideosMuted = prefs.getBoolean(KEY_START_VIDEOS_MUTED, false),
            openXWebInExternalBrowser = prefs.getBoolean(KEY_OPEN_X_WEB_EXTERNAL, false),
            appLanguage = AppLanguage.entries.find { it.name == langName } ?: AppLanguage.SYSTEM
        )
    }

    fun saveAppSettings(settings: AppSettings) {
        prefs.edit()
            .putBoolean(KEY_HIDE_PROMOTED, settings.hidePromotedPosts)
            .putBoolean(KEY_HIDE_INLINE_REPLIES, settings.hideInlineRepliesInFeed)
            .putBoolean(KEY_AUTO_HIDE_BARS, settings.autoHideBarsOnScroll)
            .putBoolean(KEY_START_VIDEOS_MUTED, settings.startVideosMuted)
            .putBoolean(KEY_OPEN_X_WEB_EXTERNAL, settings.openXWebInExternalBrowser)
            .putString(KEY_APP_LANGUAGE, settings.appLanguage.name)
            .apply()
    }

    fun loadTranslationSettings(): TranslationSettings {
        val defaultLang = Locale.getDefault().language.lowercase().ifBlank { "en" }
        val engineName = prefs.getString(KEY_TRANS_ENGINE, TranslationEngine.BUILT_IN.name)
        return TranslationSettings(
            engine = TranslationEngine.entries.find { it.name == engineName } ?: TranslationEngine.BUILT_IN,
            targetLanguageCode = prefs.getString(KEY_TRANS_TARGET_LANG, defaultLang) ?: defaultLang,
            autoTranslateForeignPosts = prefs.getBoolean(KEY_TRANS_AUTO, false),
            aiApiKey = prefs.getString(KEY_TRANS_API_KEY, "") ?: "",
            aiModel = prefs.getString(KEY_TRANS_MODEL, "gemini-2.5-flash") ?: "gemini-2.5-flash",
            aiBaseUrl = prefs.getString(KEY_TRANS_BASE_URL, "https://api.openai.com/v1") ?: "https://api.openai.com/v1"
        )
    }

    fun saveTranslationSettings(settings: TranslationSettings) {
        prefs.edit()
            .putString(KEY_TRANS_ENGINE, settings.engine.name)
            .putString(KEY_TRANS_TARGET_LANG, settings.targetLanguageCode)
            .putBoolean(KEY_TRANS_AUTO, settings.autoTranslateForeignPosts)
            .putString(KEY_TRANS_API_KEY, settings.aiApiKey)
            .putString(KEY_TRANS_MODEL, settings.aiModel)
            .putString(KEY_TRANS_BASE_URL, settings.aiBaseUrl)
            .apply()
    }

    fun loadManualHandle(): String {
        return prefs.getString(KEY_MANUAL_HANDLE, "") ?: ""
    }

    fun saveManualHandle(handle: String) {
        prefs.edit()
            .putString(KEY_MANUAL_HANDLE, handle.trim().removePrefix("@"))
            .apply()
    }

    private companion object {
        const val KEY_THEME_MODE = "theme_mode"
        const val KEY_COLOR_SEED = "color_seed"
        const val KEY_DYNAMIC_COLOR = "dynamic_color"
        const val KEY_HIDE_PROMOTED = "hide_promoted_posts"
        const val KEY_HIDE_INLINE_REPLIES = "hide_inline_replies"
        const val KEY_AUTO_HIDE_BARS = "auto_hide_bars"
        const val KEY_START_VIDEOS_MUTED = "start_videos_muted"
        const val KEY_OPEN_X_WEB_EXTERNAL = "open_x_web_external"
        const val KEY_APP_LANGUAGE = "app_language"
        const val KEY_TRANS_ENGINE = "trans_engine"
        const val KEY_TRANS_TARGET_LANG = "trans_target_lang"
        const val KEY_TRANS_AUTO = "trans_auto"
        const val KEY_TRANS_API_KEY = "trans_api_key"
        const val KEY_TRANS_MODEL = "trans_model"
        const val KEY_TRANS_BASE_URL = "trans_base_url"
        const val KEY_MANUAL_HANDLE = "manual_user_handle"
    }
}
