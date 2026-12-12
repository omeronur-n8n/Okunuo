package com.omer.okunuo.data

import org.jsoup.Jsoup
import java.net.URL

data class FeedCandidate(
    val url: String,
    val title: String,
    val siteUrl: String?,
    val itemCount: Int,
    /** "rss" ya da "page" (RSS'i olmayan site, sayfa takibi). */
    val kind: String = "rss",
)

/** Site adresinden RSS/Atom akışını bulur: sayfadaki <link rel="alternate">, yoksa yaygın yollar. */
object Discovery {
    private val commonPaths = listOf(
        "/feed", "/feed/", "/rss", "/rss.xml", "/feed.xml", "/atom.xml", "/index.xml", "/rss/", "/feeds/posts/default"
    )

    fun find(input: String): List<FeedCandidate> {
        val url = Net.normalize(input)
        val res = Net.get(url, "application/rss+xml, application/atom+xml, application/xml, text/xml, text/html;q=0.9, */*;q=0.8")
        if (res.looksLikeFeed()) {
            return listOfNotNull(tryParse(res))
        }
        val doc = Jsoup.parse(String(res.bytes, charset(res)), res.finalUrl)
        val links = doc.select("link[rel~=(?i)alternate][type~=(?i)(rss|atom|xml)], a[href~=(?i)(rss|feed|atom)(\\.xml)?/?$]")
            .map { it.absUrl("href") }
            .filter { it.startsWith("http") }
            .distinct()
            .take(6)
        val found = links.mapNotNull { l -> runCatching { tryParse(Net.get(l)) }.getOrNull() }
        if (found.isNotEmpty()) return found.distinctBy { it.url }

        val base = URL(res.finalUrl).let { "${it.protocol}://${it.host}" }
        for (path in commonPaths) {
            val r = runCatching { Net.get(base + path) }.getOrNull() ?: continue
            if (r.looksLikeFeed()) tryParse(r)?.let { return listOf(it) }
        }
        // RSS yok: sayfadaki yazı bağlantılarını takip et.
        val page = PageScraper.parse(res.bytes, res.finalUrl)
        if (page.items.isEmpty()) return emptyList()
        return listOf(FeedCandidate(res.finalUrl, page.title, res.finalUrl, page.items.size, kind = "page"))
    }

    private fun tryParse(r: Response): FeedCandidate? = runCatching {
        val f = FeedParser.parse(r.bytes, r.finalUrl)
        FeedCandidate(r.finalUrl, f.title, f.siteUrl, f.items.size)
    }.getOrNull()

    private fun charset(r: Response) = runCatching {
        Regex("charset=([\\w-]+)", RegexOption.IGNORE_CASE).find(r.contentType ?: "")?.groupValues?.get(1)
            ?.let { charset(it) }
    }.getOrNull() ?: Charsets.UTF_8
}
