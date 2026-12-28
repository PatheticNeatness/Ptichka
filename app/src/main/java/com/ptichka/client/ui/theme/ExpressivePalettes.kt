package com.ptichka.client.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import com.ptichka.client.model.ColorSeed

object ExpressivePalettes {

    fun colorSchemeFor(seed: ColorSeed, darkTheme: Boolean): ColorScheme = when (seed) {
        ColorSeed.VIBRANT_VIOLET -> if (darkTheme) VioletDark else VioletLight
        ColorSeed.OCEAN_TEAL -> if (darkTheme) TealDark else TealLight
        ColorSeed.WARM_CORAL -> if (darkTheme) CoralDark else CoralLight
        ColorSeed.MONOCHROME -> if (darkTheme) MonochromeDark else MonochromeLight
    }

    // 1. Vibrant Violet (Expressive Indigo / Electric Orchid / Rose)
    private val VioletLight = lightColorScheme(
        primary = Color(0xFF5A3EE0),
        onPrimary = Color(0xFFFFFFFF),
        primaryContainer = Color(0xFFE5DEFF),
        onPrimaryContainer = Color(0xFF1A0061),
        secondary = Color(0xFF6B5399),
        onSecondary = Color(0xFFFFFFFF),
        secondaryContainer = Color(0xFFEDE0FF),
        onSecondaryContainer = Color(0xFF250E52),
        tertiary = Color(0xFFB4235E),
        onTertiary = Color(0xFFFFFFFF),
        tertiaryContainer = Color(0xFFFFD9E3),
        onTertiaryContainer = Color(0xFF3E001C),
        background = Color(0xFFFCF8FF),
        onBackground = Color(0xFF1B1A23),
        surface = Color(0xFFFCF8FF),
        onSurface = Color(0xFF1B1A23),
        surfaceVariant = Color(0xFFE7E1F2),
        onSurfaceVariant = Color(0xFF494456),
        surfaceContainerLowest = Color(0xFFFFFFFF),
        surfaceContainerLow = Color(0xFFF6F1FD),
        surfaceContainer = Color(0xFFF0EAF9),
        surfaceContainerHigh = Color(0xFFEAE3F4),
        surfaceContainerHighest = Color(0xFFE4DCEE),
        outline = Color(0xFF7A7488),
        outlineVariant = Color(0xFFCBC4D8)
    )

    private val VioletDark = darkColorScheme(
        primary = Color(0xFFCBBFFF),
        onPrimary = Color(0xFF2E0B96),
        primaryContainer = Color(0xFF4424C2),
        onPrimaryContainer = Color(0xFFE5DEFF),
        secondary = Color(0xFFD5BEFF),
        onSecondary = Color(0xFF3B2268),
        secondaryContainer = Color(0xFF523A80),
        onSecondaryContainer = Color(0xFFEDE0FF),
        tertiary = Color(0xFFFFB0C9),
        onTertiary = Color(0xFF64002F),
        tertiaryContainer = Color(0xFF8F0B46),
        onTertiaryContainer = Color(0xFFFFD9E3),
        background = Color(0xFF12111A),
        onBackground = Color(0xFFE7E1EE),
        surface = Color(0xFF12111A),
        onSurface = Color(0xFFE7E1EE),
        surfaceVariant = Color(0xFF484356),
        onSurfaceVariant = Color(0xFFCAC3D8),
        surfaceContainerLowest = Color(0xFF0D0C14),
        surfaceContainerLow = Color(0xFF1A1923),
        surfaceContainer = Color(0xFF1F1D28),
        surfaceContainerHigh = Color(0xFF292734),
        surfaceContainerHighest = Color(0xFF343240),
        outline = Color(0xFF948EA2),
        outlineVariant = Color(0xFF484356)
    )

    // 2. Ocean Teal (Deep Marine Teal / Seafoam / Warm Amber)
    private val TealLight = lightColorScheme(
        primary = Color(0xFF006A66),
        onPrimary = Color(0xFFFFFFFF),
        primaryContainer = Color(0xFF8AF5EE),
        onPrimaryContainer = Color(0xFF00201E),
        secondary = Color(0xFF366762),
        onSecondary = Color(0xFFFFFFFF),
        secondaryContainer = Color(0xFFBAECE6),
        onSecondaryContainer = Color(0xFF00201D),
        tertiary = Color(0xFF9C5400),
        onTertiary = Color(0xFFFFFFFF),
        tertiaryContainer = Color(0xFFFFDDBD),
        onTertiaryContainer = Color(0xFF331800),
        background = Color(0xFFF4FBFA),
        onBackground = Color(0xFF161D1C),
        surface = Color(0xFFF4FBFA),
        onSurface = Color(0xFF161D1C),
        surfaceVariant = Color(0xFFD9E5E3),
        onSurfaceVariant = Color(0xFF3F4948),
        surfaceContainerLowest = Color(0xFFFFFFFF),
        surfaceContainerLow = Color(0xFFEEF5F4),
        surfaceContainer = Color(0xFFE8F0EE),
        surfaceContainerHigh = Color(0xFFE2EAE8),
        surfaceContainerHighest = Color(0xFFDCE4E2),
        outline = Color(0xFF6F7978),
        outlineVariant = Color(0xFFBEC9C7)
    )

    private val TealDark = darkColorScheme(
        primary = Color(0xFF6EDAD3),
        onPrimary = Color(0xFF003735),
        primaryContainer = Color(0xFF00504D),
        onPrimaryContainer = Color(0xFF8AF5EE),
        secondary = Color(0xFF9ED0CA),
        onSecondary = Color(0xFF003733),
        secondaryContainer = Color(0xFF1D4F4A),
        onSecondaryContainer = Color(0xFFBAECE6),
        tertiary = Color(0xFFFFB86E),
        onTertiary = Color(0xFF532A00),
        tertiaryContainer = Color(0xFF773E00),
        onTertiaryContainer = Color(0xFFFFDDBD),
        background = Color(0xFF0E1514),
        onBackground = Color(0xFFDDE4E3),
        surface = Color(0xFF0E1514),
        onSurface = Color(0xFFDDE4E3),
        surfaceVariant = Color(0xFF3E4948),
        onSurfaceVariant = Color(0xFFBEC9C7),
        surfaceContainerLowest = Color(0xFF090F0F),
        surfaceContainerLow = Color(0xFF161D1C),
        surfaceContainer = Color(0xFF1A2120),
        surfaceContainerHigh = Color(0xFF242C2B),
        surfaceContainerHighest = Color(0xFF2F3736),
        outline = Color(0xFF889391),
        outlineVariant = Color(0xFF3E4948)
    )

    // 3. Warm Coral (Terracotta Coral / Apricot / Berry Plum)
    private val CoralLight = lightColorScheme(
        primary = Color(0xFFC23C2C),
        onPrimary = Color(0xFFFFFFFF),
        primaryContainer = Color(0xFFFFDAD4),
        onPrimaryContainer = Color(0xFF410400),
        secondary = Color(0xFF8E4D31),
        onSecondary = Color(0xFFFFFFFF),
        secondaryContainer = Color(0xFFFFDBCC),
        onSecondaryContainer = Color(0xFF371100),
        tertiary = Color(0xFF843B7C),
        onTertiary = Color(0xFFFFFFFF),
        tertiaryContainer = Color(0xFFFFD7F5),
        onTertiaryContainer = Color(0xFF350032),
        background = Color(0xFFFFF8F6),
        onBackground = Color(0xFF231917),
        surface = Color(0xFFFFF8F6),
        onSurface = Color(0xFF231917),
        surfaceVariant = Color(0xFFF4DDD8),
        onSurfaceVariant = Color(0xFF534340),
        surfaceContainerLowest = Color(0xFFFFFFFF),
        surfaceContainerLow = Color(0xFFFFF1ED),
        surfaceContainer = Color(0xFFFCEAE5),
        surfaceContainerHigh = Color(0xFFF6E4DF),
        surfaceContainerHighest = Color(0xFFF0DED9),
        outline = Color(0xFF85736F),
        outlineVariant = Color(0xFFD8C2BD)
    )

    private val CoralDark = darkColorScheme(
        primary = Color(0xFFFFB4A8),
        onPrimary = Color(0xFF680F06),
        primaryContainer = Color(0xFF982518),
        onPrimaryContainer = Color(0xFFFFDAD4),
        secondary = Color(0xFFFFB695),
        onSecondary = Color(0xFF542109),
        secondaryContainer = Color(0xFF71361C),
        onSecondaryContainer = Color(0xFFFFDBCC),
        tertiary = Color(0xFFF6AEED),
        onTertiary = Color(0xFF500B4B),
        tertiaryContainer = Color(0xFF692363),
        onTertiaryContainer = Color(0xFFFFD7F5),
        background = Color(0xFF1A1110),
        onBackground = Color(0xFFF0DFDC),
        surface = Color(0xFF1A1110),
        onSurface = Color(0xFFF0DFDC),
        surfaceVariant = Color(0xFF534340),
        onSurfaceVariant = Color(0xFFD8C2BD),
        surfaceContainerLowest = Color(0xFF140C0B),
        surfaceContainerLow = Color(0xFF221917),
        surfaceContainer = Color(0xFF271D1B),
        surfaceContainerHigh = Color(0xFF322725),
        surfaceContainerHighest = Color(0xFF3D3230),
        outline = Color(0xFFA08C88),
        outlineVariant = Color(0xFF534340)
    )

    // 4. Monochrome (Editorial X Ink & Tonal Neutral Surfaces with crisp Blue accent tertiary)
    private val MonochromeLight = lightColorScheme(
        primary = Color(0xFF15181C),
        onPrimary = Color(0xFFFFFFFF),
        primaryContainer = Color(0xFFE2E6EA),
        onPrimaryContainer = Color(0xFF0F1419),
        secondary = Color(0xFF4B5864),
        onSecondary = Color(0xFFFFFFFF),
        secondaryContainer = Color(0xFFE7ECF0),
        onSecondaryContainer = Color(0xFF1D2730),
        tertiary = Color(0xFF1D9BF0),
        onTertiary = Color(0xFFFFFFFF),
        tertiaryContainer = Color(0xFFD6EEFF),
        onTertiaryContainer = Color(0xFF00243E),
        background = Color(0xFFFAFAFC),
        onBackground = Color(0xFF0F1419),
        surface = Color(0xFFFAFAFC),
        onSurface = Color(0xFF0F1419),
        surfaceVariant = Color(0xFFE6EAEE),
        onSurfaceVariant = Color(0xFF4C5762),
        surfaceContainerLowest = Color(0xFFFFFFFF),
        surfaceContainerLow = Color(0xFFF4F6F8),
        surfaceContainer = Color(0xFFEEF1F4),
        surfaceContainerHigh = Color(0xFFE7EBEE),
        surfaceContainerHighest = Color(0xFFE0E5E9),
        outline = Color(0xFF768390),
        outlineVariant = Color(0xFFCDD5DC)
    )

    private val MonochromeDark = darkColorScheme(
        primary = Color(0xFFF1F4F7),
        onPrimary = Color(0xFF0F1419),
        primaryContainer = Color(0xFF2A3138),
        onPrimaryContainer = Color(0xFFF1F4F7),
        secondary = Color(0xFFB8C4CE),
        onSecondary = Color(0xFF1F272E),
        secondaryContainer = Color(0xFF2E363E),
        onSecondaryContainer = Color(0xFFDDE5EC),
        tertiary = Color(0xFF66C2FF),
        onTertiary = Color(0xFF003252),
        tertiaryContainer = Color(0xFF004B7A),
        onTertiaryContainer = Color(0xFFD6EEFF),
        background = Color(0xFF0B0E11),
        onBackground = Color(0xFFECEFF2),
        surface = Color(0xFF0B0E11),
        onSurface = Color(0xFFECEFF2),
        surfaceVariant = Color(0xFF39424B),
        onSurfaceVariant = Color(0xFFB8C2CC),
        surfaceContainerLowest = Color(0xFF050709),
        surfaceContainerLow = Color(0xFF12161B),
        surfaceContainer = Color(0xFF171C22),
        surfaceContainerHigh = Color(0xFF20262E),
        surfaceContainerHighest = Color(0xFF2B323B),
        outline = Color(0xFF84909C),
        outlineVariant = Color(0xFF343D46)
    )
}
