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
        special(input.trim())?.let { return it }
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

    /** YouTube kanalı/oynatma listesi ve Reddit için doğrudan akış adresi. */
    private fun special(t: String): List<FeedCandidate>? {
        Regex("^(?:https?://)?(?:www\\.|old\\.)?(?:reddit\\.com/)?r/([A-Za-z0-9_]+)", RegexOption.IGNORE_CASE).find(t)?.let { m ->
            val url = "https://www.reddit.com/r/${m.groupValues[1]}/.rss"
            return listOfNotNull(tryParse(Net.get(url)))
        }
        if (!t.contains("youtube.com", true) && !t.contains("youtu.be", true)) return null
        Regex("[?&]list=([\\w-]+)").find(t)?.let { m ->
            return listOfNotNull(tryParse(Net.get("https://www.youtube.com/feeds/videos.xml?playlist_id=${m.groupValues[1]}")))
        }
        val id = Regex("channel/(UC[\\w-]{22})").find(t)?.groupValues?.get(1) ?: run {
            // @kanal adı: sayfadan kanal kimliğini bul (AB çerez onay sayfasını atlamak için SOCS çerezi)
            val page = Net.get(Net.normalize(t), "text/html", mapOf("Cookie" to "SOCS=CAI; CONSENT=YES+"))
            val html = String(page.bytes)
            listOf("channel_id=(UC[\\w-]{22})", "\"externalId\":\"(UC[\\w-]{22})\"", "\"channelId\":\"(UC[\\w-]{22})\"", "/channel/(UC[\\w-]{22})")
                .firstNotNullOfOrNull { Regex(it).find(html)?.groupValues?.get(1) }
        } ?: return emptyList()
        val feed = "https://www.youtube.com/feeds/videos.xml?channel_id=$id"
        return listOfNotNull(tryParse(Net.get(feed)))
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
