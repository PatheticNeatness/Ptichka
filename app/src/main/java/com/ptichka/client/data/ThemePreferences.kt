package com.ptichka.client.data

import android.content.Context
import com.ptichka.client.model.AppSettings
import com.ptichka.client.model.ColorSeed
import com.ptichka.client.model.ThemeMode
import com.ptichka.client.model.ThemeSettings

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
        return AppSettings(
            hidePromotedPosts = prefs.getBoolean(KEY_HIDE_PROMOTED, true),
            hideInlineRepliesInFeed = prefs.getBoolean(KEY_HIDE_INLINE_REPLIES, true),
            autoHideBarsOnScroll = prefs.getBoolean(KEY_AUTO_HIDE_BARS, true),
            startVideosMuted = prefs.getBoolean(KEY_START_VIDEOS_MUTED, false)
        )
    }

    fun saveAppSettings(settings: AppSettings) {
        prefs.edit()
            .putBoolean(KEY_HIDE_PROMOTED, settings.hidePromotedPosts)
            .putBoolean(KEY_HIDE_INLINE_REPLIES, settings.hideInlineRepliesInFeed)
            .putBoolean(KEY_AUTO_HIDE_BARS, settings.autoHideBarsOnScroll)
            .putBoolean(KEY_START_VIDEOS_MUTED, settings.startVideosMuted)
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
    }
}
