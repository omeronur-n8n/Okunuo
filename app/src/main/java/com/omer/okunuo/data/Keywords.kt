package com.omer.okunuo.data

import java.util.Locale

/** Anahtar kelime eşleşmesi: başlık, özet ve çevirilerinde, Türkçe küçük harfe göre. */
object Keywords {
    private val tr = Locale("tr")

    private fun haystack(a: Article) =
        listOfNotNull(a.title, a.summary, a.titleTr, a.summaryTr).joinToString(" ").lowercase(tr)

    fun firstMatch(a: Article, words: List<Keyword>): String? {
        if (words.isEmpty()) return null
        val h = haystack(a)
        return words.firstOrNull { h.contains(it.word.lowercase(tr)) }?.word
    }
}
