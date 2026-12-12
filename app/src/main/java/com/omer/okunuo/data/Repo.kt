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
    private val app = ctx.applicationContext
    private val db = OkunuoDb.get(ctx)
    val keywords = db.keywords()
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
            val fresh = coroutineScope {
                feeds.list().map { f -> async { gate.withPermit { f to refreshFeed(f) } } }.awaitAll()
            }
            articles.prune(System.currentTimeMillis() - KEEP_DAYS * 86_400_000L)
            // Yeni yazılar: başlık çevirisi → bildirimler → çevrimdışı indirme → widget
            if (Prefs.translateTitles(app)) runCatching {
                // Google Çeviri'ye geçişte eski cihaz çevirileri bir kez yenilenir
                if (Prefs.onlineTranslate(app) && Prefs.titleEngine(app) < 2) {
                    retranslateTitles(); Prefs.setTitleEngine(app, 2)
                } else translateTitles()
            }
            runCatching { notifyNew(fresh) }
            com.omer.okunuo.NewsWidget.updateAll(app)
            if (Prefs.prefetch(app)) runCatching { prefetchOnWifi() }
        } finally {
            _refreshing.value = false
        }
    }

    /** Yeni eklenen yazıları döndürür (ilk ekleme sırasında bildirim gönderilmez). */
    private suspend fun refreshFeed(f: Feed): List<Article> {
        return try {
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
            val ids = articles.insertAll(list)
            feeds.update(f.copy(lastFetched = System.currentTimeMillis(), error = null))
            if (f.lastFetched == 0L) emptyList() else list.filterIndexed { i, _ -> ids.getOrNull(i)?.let { it > 0 } == true }
        } catch (e: Exception) {
            feeds.update(f.copy(error = e.message ?: e.javaClass.simpleName))
            emptyList()
        }
    }

    // --- Yeni yazı sonrası işler ----------------------------------------------------------

    /**
     * Yabancı dildeki başlık ve özetleri Türkçeye çevirip saklar. Aynı dildeki başlıklar
     * tek istekte (satır satır), özetler ayrı ayrı çevrilir.
     */
    suspend fun translateTitles(limit: Int = 150) = withContext(Dispatchers.IO) {
        val pending = articles.untranslated(limit).map { a ->
            a to (runCatching { Translate.detect("${a.title}. ${a.summary}".take(600)) }.getOrNull() ?: "und")
        }
        pending.filter { (_, l) -> l == "und" || l.startsWith("tr") || !Translate.supported(l) }
            .forEach { (a, l) -> articles.setTranslation(a.id, l, null, null) }
        pending.filter { (_, l) -> l != "und" && !l.startsWith("tr") && Translate.supported(l) }
            .groupBy { it.second }
            .forEach { (lang, list) ->
                list.chunked(40).forEach { chunk ->
                    try {
                        Translate.prepare(lang)
                        val titles = Translate.translateLines(lang, chunk.map { it.first.title })
                        val sums = Translate.translateAll(lang, chunk.map { it.first.summary.take(320) })
                        chunk.forEachIndexed { i, (a, _) ->
                            articles.setTranslation(a.id, lang, titles[i], sums[i].takeIf { a.summary.isNotBlank() })
                        }
                    } catch (e: Exception) {
                        // İnternet yoksa ve cihaz paketi inemediyse sonra tekrar denenir
                    }
                }
            }
    }

    /** Eski (cihaz motoruyla yapılmış) başlık çevirilerini silip yeniden çevirir. */
    suspend fun retranslateTitles() = withContext(Dispatchers.IO) {
        articles.resetTranslations()
        translateTitles()
    }

    private suspend fun notifyNew(fresh: List<Pair<Feed, List<Article>>>) {
        val watch = keywords.list().filter { it.mode == "watch" }
        val notified = mutableSetOf<String>()
        fresh.forEach { (feed, list) ->
            if (list.isEmpty()) return@forEach
            // Çeviri yapıldıysa güncel hâlini al
            val current = list.mapNotNull { articles.get(it.id) }
            current.forEach { a ->
                val hit = Keywords.firstMatch(a, watch)
                if (hit != null) { Notifier.keyword(app, a, hit); notified += a.id }
            }
            if (feed.notify) Notifier.newArticles(app, feed, current.filter { it.id !in notified })
        }
    }

    /** Wi-Fi'deyken okunmamış yazıların tam metnini önceden indirir. */
    private suspend fun prefetchOnWifi() {
        val cm = app.getSystemService(android.net.ConnectivityManager::class.java)
        if (cm.isActiveNetworkMetered) return
        articles.needingContent(40).forEach { a -> runCatching { loadContent(a) } }
    }

    // --- Anahtar kelimeler, arama, OPML ------------------------------------------------------

    suspend fun addKeyword(word: String, mode: String) = withContext(Dispatchers.IO) {
        val w = word.trim()
        if (w.isNotEmpty()) keywords.insert(Keyword(word = w, mode = mode))
    }

    suspend fun deleteKeyword(id: Long) = withContext(Dispatchers.IO) { keywords.delete(id) }

    suspend fun setFeedNotify(id: Long, on: Boolean) = withContext(Dispatchers.IO) { feeds.setNotify(id, on) }

    fun search(q: String) = articles.searchRaw("%${q.trim()}%")

    suspend fun exportOpml(): String = withContext(Dispatchers.IO) {
        Opml.write(feeds.list(), categories.all().first())
    }

    /** OPML'deki kaynakları ve kategorileri ekler; eklenen kaynak sayısını döndürür. */
    suspend fun importOpml(bytes: ByteArray): Int = withContext(Dispatchers.IO) {
        val list = Opml.parse(bytes)
        val cats = categories.all().first().associateBy { it.name.lowercase() }.toMutableMap()
        var added = 0
        list.forEach { o ->
            val catId = o.category?.let { name ->
                cats[name.lowercase()]?.id ?: addCategory(name).also { id -> cats[name.lowercase()] = Category(id, name) }
            }
            if (feeds.byUrl(o.url) == null) {
                val site = o.siteUrl ?: o.url
                val id = feeds.insert(Feed(url = o.url, title = o.title, siteUrl = site, iconUrl = Net.favicon(site), categoryId = catId, kind = o.kind))
                if (id > 0) { added++; pushFeed(id) }
            }
        }
        if (added > 0) refreshAll()
        added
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
