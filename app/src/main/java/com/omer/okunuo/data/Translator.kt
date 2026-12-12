package com.omer.okunuo.data

import android.content.Context
import com.google.mlkit.common.model.DownloadConditions
import com.google.mlkit.nl.languageid.LanguageIdentification
import com.google.mlkit.nl.translate.TranslateLanguage
import com.google.mlkit.nl.translate.Translation
import com.google.mlkit.nl.translate.TranslatorOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Locale

/**
 * Çeviri iki motorla çalışır:
 *  - Google Çeviri (çevrimiçi, varsayılan): Google Translate'in kendisi; doğal ve bağlamı koruyan çeviri.
 *  - Cihaz (ML Kit): internetsiz yedek; dil başına ~30 MB paket, kalitesi daha düşük.
 * Çevrimiçi çeviri başarısız olursa (internet yok, sınır) otomatik olarak cihaz motoruna düşer.
 */
object Translate {
    const val TARGET = TranslateLanguage.TURKISH
    private val clients = mutableMapOf<String, com.google.mlkit.nl.translate.Translator>()
    private lateinit var app: Context

    fun init(ctx: Context) { app = ctx.applicationContext }

    private fun online() = !::app.isInitialized || Prefs.onlineTranslate(app)

    /** Son çevirinin hangi motorla yapıldığı (okuma ekranındaki not için). */
    @Volatile var lastEngine: String = "Google Çeviri"
        private set

    /** Metnin dilini bulur (ör. "en"). Bulamazsa null. */
    suspend fun detect(sample: String): String? {
        val code = runCatching { LanguageIdentification.getClient().identifyLanguage(sample.take(1500)).await() }.getOrNull()
        return code?.takeIf { it != "und" }
    }

    fun supported(code: String): Boolean = online() || TranslateLanguage.fromLanguageTag(code) != null

    fun languageName(code: String): String =
        Locale.forLanguageTag(code).getDisplayLanguage(Locale("tr")).replaceFirstChar { it.uppercase() }

    // --- Google Çeviri (çevrimiçi) -------------------------------------------------------------

    private suspend fun gtx(text: String, source: String?): String = withContext(Dispatchers.IO) {
        val c = URL("https://translate.googleapis.com/translate_a/single?client=gtx&dt=t&tl=tr&sl=${source ?: "auto"}")
            .openConnection() as HttpURLConnection
        c.requestMethod = "POST"
        c.doOutput = true
        c.connectTimeout = 8000
        c.readTimeout = 15000
        c.setRequestProperty("Content-Type", "application/x-www-form-urlencoded;charset=UTF-8")
        c.setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/126.0 Mobile Safari/537.36")
        try {
            c.outputStream.use { it.write(("q=" + URLEncoder.encode(text, "UTF-8")).toByteArray()) }
            if (c.responseCode != 200) error("Çeviri servisi: HTTP ${c.responseCode}")
            val arr = JSONArray(c.inputStream.bufferedReader().use { it.readText() })
            val segs = arr.getJSONArray(0)
            buildString { for (i in 0 until segs.length()) segs.optJSONArray(i)?.optString(0)?.let { if (it != "null") append(it) } }
        } finally {
            c.disconnect()
        }
    }

    /** Uzun metni paragraf/cümle sınırlarından ~4500 karakterlik parçalara böler. */
    private fun chunks(text: String, max: Int = 4500): List<String> {
        if (text.length <= max) return listOf(text)
        val out = mutableListOf<String>()
        val sb = StringBuilder()
        Regex("(?<=[.!?…])\\s+").split(text).forEach { s ->
            if (sb.length + s.length + 1 > max && sb.isNotEmpty()) { out += sb.toString(); sb.clear() }
            if (sb.isNotEmpty()) sb.append(' ')
            sb.append(s)
        }
        if (sb.isNotEmpty()) out += sb.toString()
        return out
    }

    // --- Cihaz (ML Kit) -------------------------------------------------------------------------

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

    /** Cihaz motorunun dil paketini (gerekirse) indirir. Çevrimiçi modda bir şey yapmaz. */
    suspend fun prepare(source: String) {
        if (online()) return
        client(source).downloadModelIfNeeded(DownloadConditions.Builder().build()).await()
    }

    private suspend fun device(source: String, text: String): String {
        if (TranslateLanguage.fromLanguageTag(source) == null) error("${languageName(source)} cihazda çevrilemiyor")
        val c = client(source)
        c.downloadModelIfNeeded(DownloadConditions.Builder().build()).await()
        return chunks(text, 1000).map { c.translate(it).await() }.joinToString(" ")
    }

    // --- Ortak --------------------------------------------------------------------------------

    /** Tek metin: önce Google, olmazsa cihaz. */
    suspend fun translate(source: String?, text: String): String {
        if (text.isBlank()) return text
        if (online()) {
            val r = runCatching { chunks(text).map { gtx(it, source) }.joinToString(" ") }.getOrNull()
            if (!r.isNullOrBlank()) { lastEngine = "Google Çeviri"; return r }
        }
        lastEngine = "cihaz üzerinde çeviri"
        return device(source ?: error("Dil tanınamadı"), text)
    }

    /** Birçok metin (paragraflar): en fazla 4 istek aynı anda; her biri kendi bağlamıyla. */
    suspend fun translateAll(source: String?, texts: List<String>, onEach: (Int, String) -> Unit = { _, _ -> }): List<String> =
        coroutineScope {
            val gate = Semaphore(4)
            texts.mapIndexed { i, t ->
                async { gate.withPermit { translate(source, t).also { onEach(i, it) } } }
            }.awaitAll()
        }

    /**
     * Kısa, tek satırlık metinleri (başlıklar) tek istekte çevirir: satır satır gönderilir,
     * satır sayısı tutmazsa tek tek çevrilir.
     */
    suspend fun translateLines(source: String?, lines: List<String>): List<String> {
        if (lines.isEmpty()) return emptyList()
        val clean = lines.map { it.replace('\n', ' ').trim() }
        if (online()) {
            val joined = clean.joinToString("\n")
            val r = runCatching { gtx(joined, source).split('\n').map { it.trim() } }.getOrNull()
            if (r != null && r.size == clean.size) { lastEngine = "Google Çeviri"; return r }
        }
        return clean.map { translate(source, it) }
    }
}
