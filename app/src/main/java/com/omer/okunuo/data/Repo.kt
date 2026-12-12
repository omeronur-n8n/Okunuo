package com.omer.okunuo.data

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.security.MessageDigest

/** Uygulamanın tek veri kapısı. */
class Repo private constructor(ctx: Context) {
    private val db = OkunuoDb.get(ctx)
    val categories = db.categories()
    val feeds = db.feeds()
    val articles = db.articles()

    private val _refreshing = MutableStateFlow(false)
    val refreshing: StateFlow<Boolean> = _refreshing

    // --- Kaynaklar -------------------------------------------------------------------------

    suspend fun discover(input: String): List<FeedCandidate> = withContext(Dispatchers.IO) { Discovery.find(input) }

    /** Akışı ekler ve hemen yazılarını çeker. Zaten varsa mevcut kaydı döndürür. */
    suspend fun addFeed(c: FeedCandidate, categoryId: Long?): Feed = withContext(Dispatchers.IO) {
        feeds.byUrl(c.url)?.let { return@withContext it }
        val site = c.siteUrl ?: c.url
        val id = feeds.insert(Feed(url = c.url, title = c.title, siteUrl = site, iconUrl = Net.favicon(site), categoryId = categoryId, kind = c.kind))
        val feed = feeds.get(id)!!
        refreshFeed(feed)
        pushFeed(feed.id)
        feed
    }

    suspend fun deleteFeed(id: Long) = withContext(Dispatchers.IO) {
        val url = feeds.get(id)?.url
        articles.deleteUnsavedOfFeed(id)
        feeds.delete(id)
        url?.let(Cloud::deleteFeed)
    }

    /** Kaynağı kategori adıyla buluta yazar. */
    private suspend fun pushFeed(id: Long) {
        val f = feeds.get(id) ?: return
        val cat = f.categoryId?.let { cid -> categories.all().first().firstOrNull { it.id == cid }?.name }
        Cloud.putFeed(f, cat)
    }

    suspend fun renameFeed(f: Feed, title: String) = withContext(Dispatchers.IO) {
        feeds.update(f.copy(title = title))
        articles.renameFeed(f.id, title, f.iconUrl)
        pushFeed(f.id)
    }

    suspend fun setFeedCategory(feedId: Long, categoryId: Long?) = withContext(Dispatchers.IO) {
        feeds.setCategory(feedId, categoryId)
        pushFeed(feedId)
    }

    // --- Kategoriler (sınırsız) -------------------------------------------------------------

    suspend fun addCategory(name: String): Long = withContext(Dispatchers.IO) {
        val c = Category(name = name.trim(), position = categories.maxPosition() + 1)
        val id = categories.insert(c)
        Cloud.putCategory(c)
        id
    }

    suspend fun renameCategory(c: Category, name: String) = withContext(Dispatchers.IO) {
        categories.update(c.copy(name = name.trim()))
        Cloud.deleteCategory(c.name)
        Cloud.putCategory(c.copy(name = name.trim()))
        feeds.list().filter { it.categoryId == c.id }.forEach { pushFeed(it.id) }
    }

    /** Kategori silinince kaynakları silinmez, "Kategorisiz"e düşer. */
    suspend fun deleteCategory(id: Long) = withContext(Dispatchers.IO) {
        val name = categories.all().first().firstOrNull { it.id == id }?.name
        val affected = feeds.list().filter { it.categoryId == id }
        feeds.clearCategory(id)
        categories.delete(id)
        name?.let(Cloud::deleteCategory)
        affected.forEach { pushFeed(it.id) }
    }

    suspend fun moveCategory(list: List<Category>, index: Int, delta: Int) = withContext(Dispatchers.IO) {
        val to = index + delta
        if (to !in list.indices) return@withContext
        val m = list.toMutableList()
        val c = m.removeAt(index)
        m.add(to, c)
        m.forEachIndexed { i, cat ->
            if (cat.position != i) {
                categories.update(cat.copy(position = i))
                Cloud.putCategory(cat.copy(position = i))
            }
        }
    }

    // --- Yenileme ---------------------------------------------------------------------------

    suspend fun refreshAll() = withContext(Dispatchers.IO) {
        if (_refreshing.value) return@withContext
        _refreshing.value = true
        try {
            val gate = Semaphore(4)
            coroutineScope {
                feeds.list().map { f -> async { gate.withPermit { refreshFeed(f) } } }.awaitAll()
            }
            articles.prune(System.currentTimeMillis() - KEEP_DAYS * 86_400_000L)
        } finally {
            _refreshing.value = false
        }
    }

    private suspend fun refreshFeed(f: Feed) {
        try {
            val res = Net.get(f.url, "application/rss+xml, application/atom+xml, application/xml, text/xml, */*;q=0.8")
            val parsed = if (f.kind == "page") PageScraper.parse(res.bytes, res.finalUrl)
            else FeedParser.parse(res.bytes, res.finalUrl)
            val cutoff = System.currentTimeMillis() - KEEP_DAYS * 86_400_000L
            val list = parsed.items.filter { it.publishedAt >= cutoff }.map { it ->
                Article(
                    id = hash("${f.id}|${it.guid}"),
                    feedId = f.id,
                    feedTitle = f.title,
                    feedIcon = f.iconUrl,
                    title = it.title,
                    link = it.link,
                    summary = it.summary,
                    contentHtml = it.contentHtml,
                    imageUrl = it.imageUrl,
                    author = it.author,
                    publishedAt = it.publishedAt,
                )
            }
            articles.insertAll(list)
            feeds.update(f.copy(lastFetched = System.currentTimeMillis(), error = null))
        } catch (e: Exception) {
            feeds.update(f.copy(error = e.message ?: e.javaClass.simpleName))
        }
    }

    // --- Yazılar ----------------------------------------------------------------------------

    suspend fun setRead(id: String, read: Boolean) = withContext(Dispatchers.IO) { articles.setRead(id, read) }

    suspend fun markAllRead(ids: List<String>) = withContext(Dispatchers.IO) {
        ids.chunked(500).forEach { articles.markRead(it) }
    }

    /** Kaydederken tam metni de saklar; böylece çevrimdışı okunur ve kaynak silinse de kalır. */
    suspend fun toggleSaved(a: Article) = withContext(Dispatchers.IO) {
        val save = !a.saved
        articles.setSaved(a.id, save, if (save) System.currentTimeMillis() else 0)
        if (save && !a.extracted) runCatching { loadContent(a) }
        if (save) articles.get(a.id)?.let(Cloud::putSaved) else Cloud.deleteSaved(a.link)
    }

    /**
     * Okunabilir içerik: akış tam metin veriyorsa o, vermiyorsa sayfadan çıkarılır ve saklanır.
     */
    suspend fun loadContent(a: Article): String = withContext(Dispatchers.IO) {
        val feedHtml = a.contentHtml
        if (a.extracted && feedHtml != null) return@withContext feedHtml
        if (feedHtml != null && textLength(feedHtml) > 1500) return@withContext feedHtml
        val extracted = runCatching { Reader.extract(a.link) }.getOrNull()
        val best = when {
            extracted != null && textLength(extracted) > textLength(feedHtml ?: "") -> extracted
            feedHtml != null -> feedHtml
            else -> extracted ?: "<p>${a.summary}</p>"
        }
        articles.setContent(a.id, best)
        best
    }

    private fun textLength(html: String) = org.jsoup.Jsoup.parse(html).text().length

    companion object {
        const val KEEP_DAYS = 45L

        @Volatile private var instance: Repo? = null
        fun get(ctx: Context): Repo = instance ?: synchronized(this) {
            instance ?: Repo(ctx.applicationContext).also { instance = it }
        }

        fun hash(s: String): String =
            MessageDigest.getInstance("SHA-1").digest(s.toByteArray()).joinToString("") { "%02x".format(it) }.take(24)
    }
}
