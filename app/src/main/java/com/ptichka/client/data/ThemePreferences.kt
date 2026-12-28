package com.ptichka.client.data

import android.content.Context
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

    private companion object {
        const val KEY_THEME_MODE = "theme_mode"
        const val KEY_COLOR_SEED = "color_seed"
        const val KEY_DYNAMIC_COLOR = "dynamic_color"
    }
}
