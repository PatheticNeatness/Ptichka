package com.ptichka.client

import com.ptichka.client.data.TweetTranslator
import com.ptichka.client.data.XGraphQlParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TweetTranslatorTest {

    @Test
    fun detectsForeignLanguagesCorrectly() {
        assertTrue(TweetTranslator.isForeignLanguage("ja", "en"))
        assertTrue(TweetTranslator.isForeignLanguage("ru", "en"))
        assertFalse(TweetTranslator.isForeignLanguage("en", "en"))
        assertFalse(TweetTranslator.isForeignLanguage("und", "en"))
        assertEquals("Japanese", TweetTranslator.languageDisplayName("ja"))
        assertEquals("Russian", TweetTranslator.languageDisplayName("ru"))
    }

    @Test
    fun parsesGoogleTranslateJsonWithSourceLanguage() {
        val sample = """
            [[["Golden hour in Kyoto!","夕暮れの京都！",null,null,10]],null,"ja"]
        """.trimIndent()

        val result = TweetTranslator.parseGoogleTranslateResponse(sample)
        assertNotNull(result)
        assertEquals("Golden hour in Kyoto!", result!!.translatedText)
        assertEquals("ja", result.sourceLanguageCode)
        assertEquals("Japanese", result.sourceLanguageName)
    }

    @Test
    fun parsesAiJsonTranslationOutput() {
        val sample = """
            ```json
            {"source_language": "Spanish", "translation": "Hello world from Madrid!"}
            ```
        """.trimIndent()

        val result = TweetTranslator.parseAiTranslationOutput(sample, "es", "Gemini (gemini-2.5-flash)")
        assertNotNull(result)
        assertEquals("Spanish", result!!.sourceLanguageName)
        assertEquals("Hello world from Madrid!", result.translatedText)
        assertEquals("Gemini (gemini-2.5-flash)", result.providerLabel)
    }

    @Test
    fun parsesUserProfileFromGraphQl() {
        val userJson = """
            {
              "data": {
                "user": {
                  "result": {
                    "__typename": "User",
                    "rest_id": "12345",
                    "is_blue_verified": true,
                    "legacy": {
                      "name": "Nikita",
                      "screen_name": "patheticneat",
                      "description": "Building Material 3 Expressive apps",
                      "location": "Earth",
                      "followers_count": 4200,
                      "friends_count": 180,
                      "statuses_count": 912,
                      "profile_image_url_https": "https://pbs.twimg.com/profile_images/1/a_normal.jpg",
                      "profile_banner_url": "https://pbs.twimg.com/profile_banners/1/banner",
                      "created_at": "Mon May 12 08:00:00 +0000 2020",
                      "following": true
                    }
                  }
                }
              }
            }
        """.trimIndent()

        val profile = XGraphQlParser.parseUserProfileFromGraphQl(userJson)
        assertNotNull(profile)
        assertEquals("patheticneat", profile!!.handle)
        assertEquals("Nikita", profile.name)
        assertEquals(4200, profile.followersCount)
        assertEquals(180, profile.followingCount)
        assertTrue(profile.isVerified)
        assertTrue(profile.isFollowing)
        assertTrue(profile.avatarUrl.contains("_400x400."))
    }

    @Test
    fun parsesAccountSettingsAndEmailPhoneInfo() {
        val settingsJson = """
            {"screen_name": "patheticneat", "language": "ru", "protected": false}
        """.trimIndent()
        val emailJson = """
            {"emails": [{"email": "user@example.com", "email_verified": true}], "phone_numbers": []}
        """.trimIndent()

        val account = XGraphQlParser.parseAccountSettingsJson(settingsJson)
        assertNotNull(account)
        assertEquals("patheticneat", account!!.handle)
        assertEquals("ru", account.language)
        assertFalse(account.isProtected)

        val email = XGraphQlParser.parseEmailPhoneInfoJson(emailJson)
        assertEquals("user@example.com", email)
    }
}
