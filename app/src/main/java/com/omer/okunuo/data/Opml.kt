package com.omer.okunuo.data

import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.io.ByteArrayInputStream

data class OpmlFeed(val url: String, val title: String, val siteUrl: String?, val category: String?, val kind: String = "rss")

/** OPML: Feedly, Inoreader vb. tüm RSS okuyucuların kaynak listesi formatı. */
object Opml {
    fun parse(bytes: ByteArray): List<OpmlFeed> {
        val p = XmlPullParserFactory.newInstance().newPullParser()
        runCatching { p.setFeature("http://xmlpull.org/v1/doc/features.html#relaxed", true) }
        p.setInput(ByteArrayInputStream(bytes), null)
        val out = mutableListOf<OpmlFeed>()
        // Açık kategori outline'larının yığını
        val stack = ArrayDeque<String?>()
        var ev = p.eventType
        while (ev != XmlPullParser.END_DOCUMENT) {
            if (ev == XmlPullParser.START_TAG && p.name.equals("outline", true)) {
                val xml = p.getAttributeValue(null, "xmlUrl")
                val title = p.getAttributeValue(null, "title") ?: p.getAttributeValue(null, "text")
                if (xml != null) {
                    out += OpmlFeed(xml.trim(), title?.trim().orEmpty().ifBlank { xml }, p.getAttributeValue(null, "htmlUrl"),
                        stack.lastOrNull { it != null },
                        if (p.getAttributeValue(null, "type") == "okunuo-page") "page" else "rss")
                    stack.addLast(null)
                } else {
                    stack.addLast(title?.trim())
                }
            } else if (ev == XmlPullParser.END_TAG && p.name.equals("outline", true)) {
                stack.removeLastOrNull()
            }
            ev = p.next()
        }
        return out.distinctBy { it.url }
    }

    fun write(feeds: List<Feed>, categories: List<Category>): String {
        fun esc(s: String?) = (s ?: "").replace("&", "&amp;").replace("\"", "&quot;").replace("<", "&lt;").replace(">", "&gt;")
        fun line(f: Feed, indent: String) =
            "$indent<outline type=\"${if (f.kind == "page") "okunuo-page" else "rss"}\" text=\"${esc(f.title)}\" title=\"${esc(f.title)}\" xmlUrl=\"${esc(f.url)}\" htmlUrl=\"${esc(f.siteUrl)}\"/>\n"
        val sb = StringBuilder()
        sb.append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n<opml version=\"2.0\">\n<head><title>Okunuo kaynakları</title></head>\n<body>\n")
        categories.forEach { c ->
            val list = feeds.filter { it.categoryId == c.id }
            if (list.isEmpty()) return@forEach
            sb.append("  <outline text=\"${esc(c.name)}\" title=\"${esc(c.name)}\">\n")
            list.forEach { sb.append(line(it, "    ")) }
            sb.append("  </outline>\n")
        }
        feeds.filter { it.categoryId == null || categories.none { c -> c.id == it.categoryId } }
            .forEach { sb.append(line(it, "  ")) }
        sb.append("</body>\n</opml>\n")
        return sb.toString()
    }
}
