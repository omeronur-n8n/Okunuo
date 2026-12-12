package com.omer.okunuo.data

import net.dankito.readability4j.Readability4J
import org.jsoup.Jsoup
import org.jsoup.nodes.Element

/** Okuma ekranındaki bir parça. */
sealed interface Block {
    data class Text(val text: String, val kind: Kind) : Block
    data class Image(val url: String) : Block

    enum class Kind { P, H, QUOTE, LI, CODE, CAPTION }
}

object Reader {

    /** Sayfayı indirip reklam/menü gibi kısımları ayıklar, okunabilir HTML döndürür. */
    fun extract(url: String): String? {
        val res = Net.get(url, "text/html,application/xhtml+xml;q=0.9,*/*;q=0.8")
        val doc = Jsoup.parse(res.bytes.inputStream(), null, res.finalUrl)
        val article = Readability4J(res.finalUrl, doc).parse()
        val html = article.content ?: return null
        // Göreli resim/bağlantı adreslerini mutlak yap.
        val clean = Jsoup.parse(html, res.finalUrl)
        clean.select("img").forEach { img ->
            val src = listOf("data-src", "data-lazy-src", "data-original", "src")
                .map { img.absUrl(it) }.firstOrNull { it.startsWith("http") }
            if (src != null) img.attr("src", src) else img.remove()
        }
        return clean.body().html()
    }

    /** HTML'i ekranda çizilecek bloklara böler. */
    fun blocks(html: String, baseUrl: String): List<Block> {
        val body = Jsoup.parse(html, baseUrl).body()
        val out = mutableListOf<Block>()
        walk(body, out)
        // Art arda aynı resim / boş metinleri ayıkla
        return out.filterIndexed { i, b -> i == 0 || b != out[i - 1] }
    }

    private val textTags = mapOf(
        "p" to Block.Kind.P, "h1" to Block.Kind.H, "h2" to Block.Kind.H, "h3" to Block.Kind.H,
        "h4" to Block.Kind.H, "h5" to Block.Kind.H, "h6" to Block.Kind.H,
        "blockquote" to Block.Kind.QUOTE, "li" to Block.Kind.LI, "pre" to Block.Kind.CODE,
        "figcaption" to Block.Kind.CAPTION, "dt" to Block.Kind.P, "dd" to Block.Kind.P,
    )
    private val blockTags = textTags.keys + setOf("div", "section", "article", "figure", "ul", "ol", "table", "img", "picture", "main", "header", "footer")

    private fun walk(el: Element, out: MutableList<Block>) {
        for (child in el.children()) {
            val tag = child.tagName().lowercase()
            when {
                tag == "img" -> image(child)?.let(out::add)
                tag in listOf("script", "style", "noscript", "iframe", "svg", "form", "button", "nav") -> Unit
                tag in textTags -> {
                    // Paragraf içindeki resimler de gösterilsin
                    child.select("img").forEach { img -> image(img)?.let(out::add) }
                    val text = if (tag == "pre") child.wholeText().trimEnd() else child.text().trim()
                    if (text.isNotEmpty()) out += Block.Text(text, textTags.getValue(tag))
                }
                child.children().none { it.tagName().lowercase() in blockTags } && child.text().isNotBlank() -> {
                    child.select("img").forEach { img -> image(img)?.let(out::add) }
                    out += Block.Text(child.text().trim(), Block.Kind.P)
                }
                else -> walk(child, out)
            }
        }
    }

    private fun image(img: Element): Block.Image? {
        val src = img.absUrl("src").ifBlank { img.attr("src") }
        if (!src.startsWith("http")) return null
        if (img.attr("width") == "1" || img.attr("height") == "1") return null
        return Block.Image(src)
    }
}
