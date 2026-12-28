package com.ptichka.client

import com.ptichka.client.model.AppLanguage
import com.ptichka.client.model.ColorSeed
import com.ptichka.client.model.FeedTab
import com.ptichka.client.model.ProfileSection
import com.ptichka.client.model.ThemeMode
import com.ptichka.client.model.TranslationEngine
import com.ptichka.client.ui.i18n.EnglishStrings
import com.ptichka.client.ui.i18n.RussianStrings
import com.ptichka.client.ui.i18n.resolveAppStrings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

class AppStringsTest {

    @Test
    fun resolvesSystemAndExplicitLanguages() {
        val ruSys = resolveAppStrings(AppLanguage.SYSTEM, Locale("ru", "RU"))
        assertTrue(ruSys.isRussian)
        assertEquals("Для вас", ruSys.feedTabLabel(FeedTab.FOR_YOU))
        assertEquals("Подписки", ruSys.feedTabLabel(FeedTab.FOLLOWING))

        val enSys = resolveAppStrings(AppLanguage.SYSTEM, Locale.US)
        assertFalse(enSys.isRussian)
        assertEquals("For you", enSys.feedTabLabel(FeedTab.FOR_YOU))

        val forcedRu = resolveAppStrings(AppLanguage.RUSSIAN, Locale.US)
        assertTrue(forcedRu.isRussian)
        assertEquals("Настройки Ptichka", forcedRu.settingsTitle)

        val forcedEn = resolveAppStrings(AppLanguage.ENGLISH, Locale("ru", "RU"))
        assertFalse(forcedEn.isRussian)
        assertEquals("Ptichka Settings", forcedEn.settingsTitle)
    }

    @Test
    fun localizedEnumLabelsAndLanguageNamesAreComplete() {
        for (strings in listOf(EnglishStrings, RussianStrings)) {
            for (tab in FeedTab.entries) assertTrue(strings.feedTabLabel(tab).isNotBlank())
            for (mode in ThemeMode.entries) assertTrue(strings.themeModeLabel(mode).isNotBlank())
            for (sec in ProfileSection.entries) assertTrue(strings.profileSectionLabel(sec).isNotBlank())
            for (lang in AppLanguage.entries) assertTrue(strings.appLanguageLabel(lang).isNotBlank())
            for (eng in TranslationEngine.entries) {
                assertTrue(strings.translationEngineLabel(eng).isNotBlank())
                assertTrue(strings.translationEngineSubtitle(eng).isNotBlank())
            }
            for (seed in ColorSeed.entries) {
                assertTrue(strings.colorSeedLabel(seed).isNotBlank())
                assertTrue(strings.colorSeedSubtitle(seed).isNotBlank())
            }
        }
        assertEquals("Перевести с английского", RussianStrings.translateFrom(RussianStrings.languageDisplayName("en")))
        assertEquals("Английский", RussianStrings.languageNominativeName("en"))
        assertEquals("Русский", RussianStrings.languageNominativeName("ru"))
    }
}
