package com.omer.okunuo.data

import org.jsoup.Jsoup
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.io.ByteArrayInputStream
import java.net.URL
import java.time.Instant
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

data class ParsedItem(
    val guid: String,
    val title: String,
    val link: String,
    val summary: String,
    val contentHtml: String?,
    val imageUrl: String?,
    val author: String?,
    val publishedAt: Long,
)

data class ParsedFeed(
    val title: String,
    val siteUrl: String?,
    val items: List<ParsedItem>,
)

/** RSS 2.0, RSS 1.0 (RDF) ve Atom okuyucu. Bozuk akışlarda mümkün olanı kurtarır. */
object FeedParser {

    fun parse(bytes: ByteArray, feedUrl: String): ParsedFeed {
        val p = XmlPullParserFactory.newInstance().apply { isNamespaceAware = false }.newPullParser()
        // Bazı akışlar &nbsp; gibi HTML varlıkları kullanır; tanımsız varlıkta çökmesin.
        runCatching { p.setFeature("http://xmlpull.org/v1/doc/features.html#relaxed", true) }
        p.setInput(ByteArrayInputStream(bytes), null)

        var feedTitle = ""
        var siteUrl: String? = null
        val items = mutableListOf<ParsedItem>()
        var cur: MutableMap<String, String>? = null
        var depthInItem = 0

        var ev = p.eventType
        while (ev != XmlPullParser.END_DOCUMENT) {
            if (ev == XmlPullParser.START_TAG) {
                val name = p.name.lowercase()
                if (cur == null && (name == "item" || name == "entry")) {
                    cur = mutableMapOf()
                    depthInItem = p.depth
                } else if (cur != null) {
                    readItemField(p, name, cur)
                } else {
                    when (name) {
                        "title" -> if (feedTitle.isEmpty()) feedTitle = readText(p).trim()
                        "link" -> {
                            val href = p.getAttributeValue(null, "href")
                            val rel = p.getAttributeValue(null, "rel")
                            if (href != null) {
                                if (siteUrl == null && (rel == null || rel == "alternate")) siteUrl = href
                            } else if (siteUrl == null) {
                                siteUrl = readText(p).trim().ifEmpty { null }
                            }
                        }
                    }
                }
            } else if (ev == XmlPullParser.END_TAG && cur != null && p.depth == depthInItem &&
                (p.name.equals("item", true) || p.name.equals("entry", true))
            ) {
                build(cur, feedUrl)?.let(items::add)
                cur = null
            }
            ev = try {
                p.next()
            } catch (e: Exception) {
                if (items.isEmpty() && cur == null) throw e else XmlPullParser.END_DOCUMENT
            }
        }
        if (feedTitle.isBlank()) feedTitle = Net.host(siteUrl ?: feedUrl) ?: feedUrl
        return ParsedFeed(Jsoup.parse(feedTitle).text(), siteUrl, items)
    }

    private fun readItemField(p: XmlPullParser, name: String, m: MutableMap<String, String>) {
        when (name) {
            "link" -> {
                val href = p.getAttributeValue(null, "href")
                val rel = p.getAttributeValue(null, "rel")
                if (href != null) {
                    if (rel == null || rel == "alternate") m.putIfAbsent("link", href)
                    if (rel == "enclosure" && p.getAttributeValue(null, "type")?.startsWith("image") == true) {
                        m.putIfAbsent("image", href)
                    }
                } else {
                    m.putIfAbsent("link", readText(p).trim())
                }
            }
            "enclosure", "media:content", "media:thumbnail" -> {
                val url = p.getAttributeValue(null, "url")
                val type = p.getAttributeValue(null, "type") ?: p.getAttributeValue(null, "medium")
                if (url != null && (type == null || type.startsWith("image"))) m.putIfAbsent("image", url)
            }
            "title" -> m.putIfAbsent("title", readText(p))
            "guid", "id" -> m.putIfAbsent("guid", readText(p).trim())
            "description", "summary", "media:description" -> m.putIfAbsent("summary", readText(p))
            "content:encoded", "content" -> m.putIfAbsent("content", readText(p))
            "pubdate", "published", "dc:date", "updated", "issued" -> m.putIfAbsent("date", readText(p).trim())
            "dc:creator", "author" -> {
                val t = readText(p).trim()
                if (t.isNotEmpty()) m.putIfAbsent("author", t)
            }
            "name" -> m.putIfAbsent("author", readText(p).trim()) // Atom <author><name>
        }
    }

    /** Bu etiketin bitişine kadar tüm metni (iç içe etiketler dahil, ör. Atom xhtml) toplar. */
    private fun readText(p: XmlPullParser): String {
        val sb = StringBuilder()
        val start = p.depth
        var ev = p.next()
        while (!(ev == XmlPullParser.END_TAG && p.depth == start)) {
            when (ev) {
                XmlPullParser.TEXT, XmlPullParser.CDSECT, XmlPullParser.ENTITY_REF -> sb.append(p.text ?: "")
                XmlPullParser.START_TAG -> {
                    sb.append('<').append(p.name)
                    for (i in 0 until p.attributeCount) {
                        sb.append(' ').append(p.getAttributeName(i)).append("=\"")
                            .append(p.getAttributeValue(i).replace("\"", "&quot;")).append('"')
                    }
                    sb.append('>')
                }
                XmlPullParser.END_TAG -> sb.append("</").append(p.name).append('>')
                XmlPullParser.END_DOCUMENT -> return sb.toString()
            }
            ev = p.next()
        }
        return sb.toString()
    }

    private fun build(m: Map<String, String>, feedUrl: String): ParsedItem? {
        val link = m["link"]?.trim()?.takeIf { it.isNotEmpty() }?.let { abs(feedUrl, it) }
            ?: m["guid"]?.takeIf { it.startsWith("http") }
            ?: return null
        val title = Jsoup.parse(m["title"] ?: "").text().ifBlank { "(Başlıksız)" }
        val summaryHtml = m["summary"] ?: ""
        val content = m["content"]?.takeIf { it.isNotBlank() } ?: summaryHtml.takeIf { it.length > 400 }
        val summaryText = Jsoup.parse(summaryHtml.ifBlank { content ?: "" }).text().take(320)
        val image = m["image"]?.let { abs(feedUrl, it) } ?: firstImage(content ?: summaryHtml, link)
        return ParsedItem(
            guid = m["guid"]?.takeIf { it.isNotBlank() } ?: link,
            title = title,
            link = link,
            summary = summaryText,
            contentHtml = content,
            imageUrl = image,
            author = m["author"]?.let { Jsoup.parse(it).text() }?.takeIf { it.isNotBlank() },
            publishedAt = parseDate(m["date"]) ?: System.currentTimeMillis(),
        )
    }

    private fun abs(base: String, href: String): String =
        runCatching { URL(URL(base), href).toString() }.getOrDefault(href)

    private fun firstImage(html: String, base: String): String? {
        if (html.isBlank()) return null
        val img = Jsoup.parse(html, base).selectFirst("img[src]") ?: return null
        val src = img.absUrl("src").ifBlank { img.attr("src") }
        // 1x1 takip pikselleri
        if (img.attr("width") == "1" || img.attr("height") == "1") return null
        return src.takeIf { it.startsWith("http") }
    }

    private val rfc = listOf(
        "EEE, dd MMM yyyy HH:mm:ss Z", "EEE, d MMM yyyy HH:mm:ss Z",
        "EEE, dd MMM yyyy HH:mm:ss zzz", "EEE, d MMM yyyy HH:mm:ss zzz",
        "EEE, dd MMM yyyy HH:mm Z", "dd MMM yyyy HH:mm:ss Z", "d MMM yyyy HH:mm:ss Z",
        "EEE, dd MMM yyyy HH:mm:ss", "yyyy-MM-dd HH:mm:ss",
    ).map { DateTimeFormatter.ofPattern(it, Locale.ENGLISH) }

    fun parseDate(s: String?): Long? {
        val t = s?.trim()?.replace(Regex("\\s+"), " ") ?: return null
        if (t.isEmpty()) return null
        runCatching { return OffsetDateTime.parse(t).toInstant().toEpochMilli() }
        runCatching { return Instant.parse(t).toEpochMilli() }
        runCatching { return ZonedDateTime.parse(t, DateTimeFormatter.RFC_1123_DATE_TIME).toInstant().toEpochMilli() }
        for (f in rfc) {
            runCatching { return ZonedDateTime.parse(t, f).toInstant().toEpochMilli() }
            runCatching {
                return java.time.LocalDateTime.parse(t, f).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
            }
        }
        runCatching { return LocalDate.parse(t.take(10)).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli() }
        return null
    }
}
