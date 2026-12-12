package com.omer.okunuo.data

import org.jsoup.Jsoup
import org.jsoup.nodes.Element
import java.net.URL

/**
 * RSS'i olmayan siteler için sayfa takibi: sayfadaki yazı bağlantılarını bulur ve akış gibi sunar.
 * Yazı tarihi sayfada yoksa ilk görüldüğü an kullanılır. JavaScript ile yüklenen sitelerde boş dönebilir.
 */
object PageScraper {
    private val skip = Regex(
        "(/tag/|/tags/|/etiket/|/category/|/kategori/|/author/|/yazar/|/page/\\d|/sayfa/|/login|/giris|/uye|/register|" +
            "/iletisim|/contact|/about|/hakkimizda|/kunye|/privacy|/gizlilik|/kvkk|/cerez|/cookie|/search|/arama|" +
            "/abone|/subscribe|/reklam|/advertise|/rss|/feed|\\.(pdf|jpe?g|png|gif|webp|zip|mp3|mp4)$)",
        RegexOption.IGNORE_CASE
    )

    fun parse(bytes: ByteArray, pageUrl: String): ParsedFeed {
        val doc = Jsoup.parse(bytes.inputStream(), null, pageUrl)
        val host = Net.host(pageUrl)
        val title = doc.selectFirst("meta[property=og:site_name]")?.attr("content")?.takeIf { it.isNotBlank() }
            ?: doc.title().substringBefore(" | ").substringBefore(" - ").trim().ifBlank { host ?: pageUrl }
        val page = pageUrl.trimEnd('/')
        val now = System.currentTimeMillis()

        val seen = LinkedHashMap<String, ParsedItem>()
        for (a in doc.select("a[href]")) {
            val href = a.absUrl("href").substringBefore('#').trimEnd('/')
            if (!href.startsWith("http") || href == page || href in seen) continue
            val u = runCatching { URL(href) }.getOrNull() ?: continue
            if (u.host.removePrefix("www.") != host) continue
            val path = u.path.orEmpty()
            if (path.length < 8 || skip.containsMatchIn(path)) continue
            if (a.parents().any { it.tagName() in setOf("nav", "footer", "header") }) continue

            val text = (a.text().ifBlank { a.attr("title") }.ifBlank { a.selectFirst("img[alt]")?.attr("alt") ?: "" }).trim()
            // Yazı başlığına benzemeyen kısa bağlantıları ("Devamı", "Spor") atla
            if (text.length < 25 || text.split(' ').size < 4) continue

            seen[href] = ParsedItem(
                guid = href,
                title = text.take(200),
                link = href,
                summary = "",
                contentHtml = null,
                imageUrl = nearbyImage(a),
                author = null,
                // Sayfada üstteki yazı daha yeni kabul edilir
                publishedAt = now - seen.size * 60_000L,
            )
            if (seen.size >= 40) break
        }
        return ParsedFeed(title, pageUrl, seen.values.toList())
    }

    private fun nearbyImage(a: Element): String? {
        var el: Element? = a
        repeat(3) {
            val img = el?.selectFirst("img")
            if (img != null) {
                val src = listOf("data-src", "data-lazy-src", "data-original", "src").map { img.absUrl(it) }
                    .firstOrNull { it.startsWith("http") }
                if (src != null) return src
            }
            el = el?.parent()
        }
        return null
    }
}
