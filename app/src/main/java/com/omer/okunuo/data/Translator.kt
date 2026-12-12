package com.omer.okunuo.data

import com.google.mlkit.common.model.DownloadConditions
import com.google.mlkit.nl.languageid.LanguageIdentification
import com.google.mlkit.nl.translate.TranslateLanguage
import com.google.mlkit.nl.translate.Translation
import com.google.mlkit.nl.translate.TranslatorOptions
import kotlinx.coroutines.tasks.await
import java.util.Locale

/**
 * Cihaz üzerinde çeviri (Google ML Kit). İnternet yalnızca dil paketini ilk kez indirmek için gerekir
 * (dil başına ~30 MB); sonrasında çeviri çevrimdışı çalışır.
 */
object Translate {
    const val TARGET = TranslateLanguage.TURKISH
    private val clients = mutableMapOf<String, com.google.mlkit.nl.translate.Translator>()

    /** Metnin dilini bulur (ör. "en"). Bulamazsa null. */
    suspend fun detect(sample: String): String? {
        val code = LanguageIdentification.getClient().identifyLanguage(sample.take(1500)).await()
        return code.takeIf { it != "und" }
    }

    fun supported(code: String): Boolean = TranslateLanguage.fromLanguageTag(code) != null

    fun languageName(code: String): String =
        Locale.forLanguageTag(code).getDisplayLanguage(Locale("tr")).replaceFirstChar { it.uppercase() }

    private fun client(source: String): com.google.mlkit.nl.translate.Translator = synchronized(clients) {
        clients.getOrPut(source) {
            Translation.getClient(
                TranslatorOptions.Builder()
                    .setSourceLanguage(TranslateLanguage.fromLanguageTag(source)!!)
                    .setTargetLanguage(TARGET)
                    .build()
            )
        }
    }

    /** Dil paketini (gerekirse) indirir. */
    suspend fun prepare(source: String) {
        client(source).downloadModelIfNeeded(DownloadConditions.Builder().build()).await()
    }

    /** Uzun metni cümle sınırlarından bölerek çevirir. */
    suspend fun translate(source: String, text: String): String {
        if (text.isBlank()) return text
        val c = client(source)
        if (text.length <= 1200) return c.translate(text).await()
        val parts = mutableListOf<String>()
        val sb = StringBuilder()
        Regex("(?<=[.!?…])\\s+").split(text).forEach { s ->
            if (sb.length + s.length > 1000 && sb.isNotEmpty()) {
                parts += sb.toString(); sb.clear()
            }
            if (sb.isNotEmpty()) sb.append(' ')
            sb.append(s)
        }
        if (sb.isNotEmpty()) parts += sb.toString()
        return parts.map { c.translate(it).await() }.joinToString(" ")
    }
}
