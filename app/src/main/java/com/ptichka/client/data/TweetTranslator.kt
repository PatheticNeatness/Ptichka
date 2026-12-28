package com.ptichka.client.data

import com.ptichka.client.model.TranslationEngine
import com.ptichka.client.model.TranslationSettings
import com.ptichka.client.model.TweetTranslation
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Locale

object TweetTranslator {

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    val SUPPORTED_TARGET_LANGUAGES: List<Pair<String, String>> = listOf(
        "en" to "English",
        "ru" to "Russian",
        "es" to "Spanish",
        "de" to "German",
        "fr" to "French",
        "ja" to "Japanese",
        "ko" to "Korean",
        "zh" to "Chinese",
        "pt" to "Portuguese",
        "uk" to "Ukrainian",
        "tr" to "Turkish",
        "ar" to "Arabic"
    )

    fun languageDisplayName(code: String): String {
        val norm = code.trim().lowercase().substringBefore("-").substringBefore("_")
        if (norm.isBlank() || norm == "und" || norm == "qme" || norm == "qht" || norm == "zxx" || norm == "art") {
            return "Unknown"
        }
        SUPPORTED_TARGET_LANGUAGES.firstOrNull { it.first == norm }?.let { return it.second }
        val loc = Locale(norm)
        val display = loc.getDisplayLanguage(Locale.ENGLISH)
        return display.ifBlank { norm.uppercase() }
    }

    fun isForeignLanguage(tweetLang: String, targetLang: String): Boolean {
        val src = tweetLang.trim().lowercase().substringBefore("-").substringBefore("_")
        val tgt = targetLang.trim().lowercase().substringBefore("-").substringBefore("_")
        if (src.isBlank() || src == "und" || src == "qme" || src == "qht" || src == "zxx" || src == "art") {
            return false
        }
        return src != tgt
    }

    suspend fun translate(
        text: String,
        sourceLangHint: String,
        settings: TranslationSettings
    ): Result<TweetTranslation> = withContext(Dispatchers.IO) {
        val clean = text.trim()
        if (clean.isEmpty()) {
            return@withContext Result.failure(IllegalArgumentException("Nothing to translate"))
        }

        when (settings.engine) {
            TranslationEngine.BUILT_IN -> translateWithGoogleFree(clean, sourceLangHint, settings.targetLanguageCode)
            TranslationEngine.GEMINI_AI -> {
                if (settings.aiApiKey.isBlank()) {
                    return@withContext Result.failure(IllegalStateException("Add your Gemini API key in Settings → Translation"))
                }
                translateWithGemini(clean, sourceLangHint, settings)
            }
            TranslationEngine.OPENAI_COMPATIBLE -> {
                if (settings.aiApiKey.isBlank()) {
                    return@withContext Result.failure(IllegalStateException("Add your AI API key in Settings → Translation"))
                }
                translateWithOpenAiCompatible(clean, sourceLangHint, settings)
            }
        }
    }

    private fun translateWithGoogleFree(
        text: String,
        sourceLangHint: String,
        targetLang: String
    ): Result<TweetTranslation> {
        var conn: HttpURLConnection? = null
        return try {
            val encodedText = URLEncoder.encode(text, "UTF-8")
            val encodedTarget = URLEncoder.encode(targetLang.ifBlank { "en" }, "UTF-8")
            val url = URL("https://translate.googleapis.com/translate_a/single?client=gtx&sl=auto&tl=$encodedTarget&dt=t&q=$encodedText")
            conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 10_000
                readTimeout = 12_000
                setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 15)")
            }
            if (conn.responseCode !in 200..299) {
                return Result.failure(IllegalStateException("Translator returned HTTP ${conn.responseCode}"))
            }
            val body = conn.inputStream.bufferedReader().use { it.readText() }
            val parsed = parseGoogleTranslateResponse(body, sourceLangHint)
                ?: return Result.failure(IllegalStateException("Could not parse translation response"))
            Result.success(parsed)
        } catch (e: Exception) {
            Result.failure(e)
        } finally {
            conn?.disconnect()
        }
    }

    fun parseGoogleTranslateResponse(rawJson: String, sourceLangHint: String = ""): TweetTranslation? {
        val root = runCatching { json.parseToJsonElement(rawJson) as? JsonArray }.getOrNull() ?: return null
        val sentences = root.getOrNull(0) as? JsonArray ?: return null
        val sb = StringBuilder()
        for (el in sentences) {
            val pair = el as? JsonArray ?: continue
            val chunk = (pair.getOrNull(0) as? JsonPrimitive)?.contentOrNull ?: continue
            sb.append(chunk)
        }
        val translated = sb.toString().trim()
        if (translated.isBlank()) return null

        val detectedCode = (root.getOrNull(2) as? JsonPrimitive)?.contentOrNull
            ?.takeIf { it.isNotBlank() }
            ?: sourceLangHint

        return TweetTranslation(
            translatedText = translated,
            sourceLanguageCode = detectedCode,
            sourceLanguageName = languageDisplayName(detectedCode),
            providerLabel = "Built-in Translate"
        )
    }

    private fun translateWithGemini(
        text: String,
        sourceLangHint: String,
        settings: TranslationSettings
    ): Result<TweetTranslation> {
        var conn: HttpURLConnection? = null
        return try {
            val model = settings.aiModel.trim().ifBlank { "gemini-2.5-flash" }
            val targetName = languageDisplayName(settings.targetLanguageCode)
            val endpoint = URL(
                "https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent?key=${URLEncoder.encode(settings.aiApiKey.trim(), "UTF-8")}"
            )

            val prompt = """
                Translate the following social media post naturally into $targetName, preserving tone, slang, mentions, and hashtags.
                Reply ONLY with a valid JSON object containing two string fields:
                {"source_language": "<English name of detected source language>", "translation": "<translated post>"}

                Post:
                $text
            """.trimIndent()

            val payload = JSONObject().apply {
                put(
                    "contents",
                    JSONArray().put(
                        JSONObject().put(
                            "parts",
                            JSONArray().put(JSONObject().put("text", prompt))
                        )
                    )
                )
                put(
                    "generationConfig",
                    JSONObject().put("responseMimeType", "application/json")
                )
            }

            conn = (endpoint.openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                doOutput = true
                connectTimeout = 15_000
                readTimeout = 25_000
                setRequestProperty("Content-Type", "application/json")
            }
            conn.outputStream.bufferedWriter().use { it.write(payload.toString()) }

            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val body = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
            if (code !in 200..299) {
                return Result.failure(IllegalStateException("Gemini API HTTP $code"))
            }

            val root = json.parseToJsonElement(body) as? JsonObject
            val candidateText = (((root?.get("candidates") as? JsonArray)
                ?.firstOrNull() as? JsonObject)
                ?.get("content") as? JsonObject)
                ?.get("parts")
                ?.let { it as? JsonArray }
                ?.firstOrNull()
                ?.let { (it as? JsonObject)?.get("text") as? JsonPrimitive }
                ?.contentOrNull
                .orEmpty()

            val parsed = parseAiTranslationOutput(
                rawOutput = candidateText,
                sourceLangHint = sourceLangHint,
                providerLabel = "Gemini ($model)"
            ) ?: return Result.failure(IllegalStateException("Empty Gemini translation response"))

            Result.success(parsed)
        } catch (e: Exception) {
            Result.failure(e)
        } finally {
            conn?.disconnect()
        }
    }

    private fun translateWithOpenAiCompatible(
        text: String,
        sourceLangHint: String,
        settings: TranslationSettings
    ): Result<TweetTranslation> {
        var conn: HttpURLConnection? = null
        return try {
            val base = settings.aiBaseUrl.trim().trimEnd('/').ifBlank { "https://api.openai.com/v1" }
            val model = settings.aiModel.trim().ifBlank { "gpt-4o-mini" }
            val targetName = languageDisplayName(settings.targetLanguageCode)
            val endpoint = URL("$base/chat/completions")

            val payload = JSONObject().apply {
                put("model", model)
                put("temperature", 0.2)
                put(
                    "messages",
                    JSONArray()
                        .put(
                            JSONObject()
                                .put("role", "system")
                                .put(
                                    "content",
                                    "You translate social media posts naturally into $targetName while preserving slang, tone, @mentions, and #hashtags. Reply ONLY with raw JSON: {\"source_language\": \"<English name>\", \"translation\": \"<text>\"}"
                                )
                        )
                        .put(
                            JSONObject()
                                .put("role", "user")
                                .put("content", text)
                        )
                )
            }

            conn = (endpoint.openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                doOutput = true
                connectTimeout = 15_000
                readTimeout = 25_000
                setRequestProperty("Content-Type", "application/json")
                setRequestProperty("Authorization", "Bearer ${settings.aiApiKey.trim()}")
            }
            conn.outputStream.bufferedWriter().use { it.write(payload.toString()) }

            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val body = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
            if (code !in 200..299) {
                return Result.failure(IllegalStateException("AI API HTTP $code"))
            }

            val root = json.parseToJsonElement(body) as? JsonObject
            val content = (((root?.get("choices") as? JsonArray)
                ?.firstOrNull() as? JsonObject)
                ?.get("message") as? JsonObject)
                ?.get("content")
                ?.let { (it as? JsonPrimitive)?.contentOrNull }
                .orEmpty()

            val parsed = parseAiTranslationOutput(
                rawOutput = content,
                sourceLangHint = sourceLangHint,
                providerLabel = "AI ($model)"
            ) ?: return Result.failure(IllegalStateException("Empty AI translation response"))

            Result.success(parsed)
        } catch (e: Exception) {
            Result.failure(e)
        } finally {
            conn?.disconnect()
        }
    }

    fun parseAiTranslationOutput(
        rawOutput: String,
        sourceLangHint: String,
        providerLabel: String
    ): TweetTranslation? {
        val cleaned = rawOutput.trim()
            .removePrefix("```json")
            .removePrefix("```")
            .removeSuffix("```")
            .trim()
        if (cleaned.isBlank()) return null

        val parsedObj = runCatching { json.parseToJsonElement(cleaned) as? JsonObject }.getOrNull()
        if (parsedObj != null) {
            val trans = (parsedObj["translation"] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
            val srcName = (parsedObj["source_language"] as? JsonPrimitive)?.contentOrNull?.trim()
                ?.takeIf { it.isNotBlank() }
                ?: languageDisplayName(sourceLangHint)
            if (trans.isNotBlank()) {
                return TweetTranslation(
                    translatedText = trans,
                    sourceLanguageCode = sourceLangHint,
                    sourceLanguageName = srcName,
                    providerLabel = providerLabel
                )
            }
        }

        // Plain-text fallback if an AI model ignored JSON formatting
        return TweetTranslation(
            translatedText = cleaned,
            sourceLanguageCode = sourceLangHint,
            sourceLanguageName = languageDisplayName(sourceLangHint),
            providerLabel = providerLabel
        )
    }
}
