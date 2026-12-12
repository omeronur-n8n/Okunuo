package com.omer.okunuo.data

import java.net.HttpURLConnection
import java.net.URL

class Response(val bytes: ByteArray, val finalUrl: String, val contentType: String?) {
    /** Baştaki boşluklar atlanarak ilk karakterler: XML mi HTML mi anlamak için. */
    fun head(n: Int = 1500): String = String(bytes, 0, minOf(n, bytes.size), Charsets.UTF_8).trimStart('﻿', ' ', '\n', '\r', '\t')

    fun looksLikeFeed(): Boolean {
        val h = head().lowercase()
        return h.contains("<rss") || h.contains("<feed") || h.contains("<rdf:rdf")
    }
}

object Net {
    private const val UA =
        "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0 Mobile Safari/537.36 Okunuo/1.0"

    /** GET; http↔https dahil en fazla 6 yönlendirmeyi izler. */
    fun get(url: String, accept: String = "*/*", headers: Map<String, String> = emptyMap()): Response {
        var current = url
        repeat(6) {
            val c = URL(current).openConnection() as HttpURLConnection
            c.instanceFollowRedirects = false
            c.connectTimeout = 10_000
            c.readTimeout = 15_000
            c.setRequestProperty("User-Agent", UA)
            c.setRequestProperty("Accept", accept)
            c.setRequestProperty("Accept-Language", "tr-TR,tr;q=0.9,en;q=0.8")
            headers.forEach { (k, v) -> c.setRequestProperty(k, v) }
            try {
                val code = c.responseCode
                if (code in 300..399) {
                    val loc = c.getHeaderField("Location") ?: error("Yönlendirme adresi yok")
                    current = URL(URL(current), loc).toString()
                    return@repeat
                }
                if (code !in 200..299) error("Sunucu yanıtı: HTTP $code")
                val bytes = c.inputStream.use { it.readBytes() }
                return Response(bytes, current, c.contentType)
            } finally {
                c.disconnect()
            }
        }
        error("Çok fazla yönlendirme")
    }

    fun normalize(input: String): String {
        val t = input.trim()
        return if (t.startsWith("http://") || t.startsWith("https://")) t else "https://$t"
    }

    fun host(url: String): String? = runCatching { URL(url).host.removePrefix("www.") }.getOrNull()

    fun favicon(url: String?): String? =
        url?.let { host(it) }?.let { "https://www.google.com/s2/favicons?domain=$it&sz=128" }
}
