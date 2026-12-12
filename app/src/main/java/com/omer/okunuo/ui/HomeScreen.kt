package com.omer.okunuo.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Search
import androidx.compose.foundation.border
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.omer.okunuo.data.Article
import com.omer.okunuo.data.Repo
import kotlinx.coroutines.launch

/** Ana akıştaki filtre: tümü, kaydedilenler, kategorisiz ya da bir kategori. */
private const val ALL = -1L
private const val SAVED = -2L
private const val UNCAT = -3L

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(repo: Repo, onOpen: (String) -> Unit, onSources: () -> Unit) {
    val scope = rememberCoroutineScope()
    var filter by rememberSaveable { mutableStateOf(ALL) }
    var unreadOnly by rememberSaveable { mutableStateOf(false) }
    var searchOpen by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val showTr = remember { com.omer.okunuo.data.Prefs.translateTitles(ctx) }
    val keywordList by repo.keywords.all().collectAsState(initial = emptyList())
    val watch = keywordList.filter { it.mode == "watch" }
    val mute = keywordList.filter { it.mode == "mute" }

    val categories by repo.categories.all().collectAsState(initial = emptyList())
    val feeds by repo.feeds.all().collectAsState(initial = null)
    val refreshing by repo.refreshing.collectAsState()
    val flow = remember(filter, unreadOnly, query, searchOpen) {
        if (searchOpen && query.trim().length >= 2) return@remember repo.search(query)
        when (filter) {
            ALL -> repo.articles.all(unreadOnly)
            SAVED -> repo.articles.saved()
            UNCAT -> repo.articles.uncategorized(unreadOnly)
            else -> repo.articles.byCategory(filter, unreadOnly)
        }
    }
    val raw by flow.collectAsState(initial = emptyList())
    // Sessize alınan kelimeleri içeren yazılar gizlenir (kaydedilenler hariç)
    val articles = remember(raw, mute) { raw.filter { it.saved || com.omer.okunuo.data.Keywords.firstMatch(it, mute) == null } }
    val hiddenCount = raw.size - articles.size
    val hasUncategorized = feeds?.any { it.categoryId == null } == true && categories.isNotEmpty()
    val listState = rememberLazyListState()
    LaunchedEffect(filter, unreadOnly) { listState.scrollToItem(0) }

    GlassBackground {
        PullToRefreshBox(
            isRefreshing = refreshing,
            onRefresh = { scope.launch { repo.refreshAll() } },
            modifier = Modifier.fillMaxSize()
        ) {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize().statusBarsPadding(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 40.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                item {
                    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        OkunuoLogo(34.dp)
                        Spacer(Modifier.width(10.dp))
                        GradientTitle("Okunuo", 28.sp)
                        Spacer(Modifier.weight(1f))
                        RoundIcon(Icons.Filled.Search, "Ara") { searchOpen = !searchOpen; if (!searchOpen) query = "" }
                        Spacer(Modifier.width(8.dp))
                        RoundIcon(Icons.Filled.Settings, "Kaynaklar", onSources)
                    }
                }
                if (searchOpen) {
                    item {
                        androidx.compose.material3.OutlinedTextField(
                            value = query, onValueChange = { query = it },
                            placeholder = { Text("Başlıklarda, özetlerde ve kaydedilenlerde ara") },
                            singleLine = true, colors = fieldColors(), shape = RoundedCornerShape(16.dp),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
                if (!searchOpen) item {
                    Row(
                        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Chip("Tümü", filter == ALL) { filter = ALL }
                        Chip("★ Kaydedilenler", filter == SAVED) { filter = SAVED }
                        categories.forEach { c -> Chip(c.name, filter == c.id) { filter = c.id } }
                        if (hasUncategorized) Chip("Kategorisiz", filter == UNCAT) { filter = UNCAT }
                    }
                }
                if (filter != SAVED && !searchOpen) {
                    item {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Chip(if (unreadOnly) "✓ Okunmamışlar" else "Okunmamışlar", unreadOnly) { unreadOnly = !unreadOnly }
                            Spacer(Modifier.weight(1f))
                            if (articles.any { !it.read }) {
                                Text(
                                    "Tümünü okundu say",
                                    color = InkSoft, fontSize = 13.sp,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(12.dp))
                                        .clickable { scope.launch { repo.markAllRead(articles.filter { !it.read }.map { it.id }) } }
                                        .padding(8.dp)
                                )
                            }
                        }
                    }
                }

                when {
                    feeds?.isEmpty() == true -> item { EmptyCard("Henüz kaynak yok", "Takip etmek istediğin siteyi ekle: adresini yazman yeterli, RSS akışını Okunuo bulur.", "Kaynak ekle", onSources) }
                    articles.isEmpty() && filter == SAVED -> item { EmptyCard("Kaydedilen yazı yok", "Okurken ☆ simgesine dokun; yazı tam metniyle saklanır, çevrimdışı da okunur.", null, null) }
                    articles.isEmpty() && feeds != null -> item {
                        EmptyCard(
                            if (refreshing) "Yazılar getiriliyor…" else "Burada yazı yok",
                            if (unreadOnly) "Hepsini okumuşsun." else "Yenilemek için aşağı çek.", null, null
                        )
                    }
                    searchOpen && query.trim().length >= 2 && articles.isEmpty() -> item {
                        EmptyCard("Sonuç yok", "“${query.trim()}” hiçbir yazıda geçmiyor.", null, null)
                    }
                    else -> {
                        items(articles, key = { it.id }) { a ->
                            ArticleCard(
                                a, showTr = showTr, watchHit = com.omer.okunuo.data.Keywords.firstMatch(a, watch),
                                onClick = { onOpen(a.id) }, onToggleSave = { scope.launch { repo.toggleSaved(a) } }
                            )
                        }
                        if (hiddenCount > 0) item {
                            Text(
                                "$hiddenCount yazı sessize alınan kelimeler yüzünden gizlendi",
                                color = InkFaint, fontSize = 12.sp, modifier = Modifier.fillMaxWidth().padding(8.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun RoundIcon(icon: ImageVector, desc: String, onClick: () -> Unit) {
    Box(
        Modifier.size(42.dp).glass(CircleShape).clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) { Icon(icon, desc, tint = Ink, modifier = Modifier.size(20.dp)) }
}

@Composable
private fun EmptyCard(title: String, body: String, action: String?, onAction: (() -> Unit)?) {
    GlassCard(Modifier.fillMaxWidth().padding(top = 20.dp)) {
        Text(title, color = Ink, fontSize = 18.sp, fontWeight = FontWeight.Bold)
        Text(body, color = InkSoft, fontSize = 14.sp, modifier = Modifier.padding(top = 6.dp))
        if (action != null && onAction != null) {
            Spacer(Modifier.height(14.dp))
            GradientButton(action, Modifier.fillMaxWidth(), onClick = onAction)
        }
    }
}

@Composable
fun ArticleCard(a: Article, showTr: Boolean = true, watchHit: String? = null, onClick: () -> Unit, onToggleSave: () -> Unit) {
    val title = if (showTr) a.titleTr ?: a.title else a.title
    val summary = if (showTr) a.summaryTr ?: a.summary else a.summary
    GlassCard(
        Modifier.fillMaxWidth().alpha(if (a.read && !a.saved) 0.6f else 1f)
            .then(if (watchHit != null) Modifier.border(1.5.dp, accent(), RoundedCornerShape(20.dp)) else Modifier),
        corner = 20.dp, onClick = onClick
    ) {
        if (watchHit != null) {
            Text(
                "🔔 $watchHit", color = Bg, fontSize = 11.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(bottom = 6.dp).clip(RoundedCornerShape(50)).background(accent()).padding(horizontal = 8.dp, vertical = 2.dp)
            )
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            AsyncImage(
                model = a.feedIcon, contentDescription = null,
                modifier = Modifier.size(16.dp).clip(RoundedCornerShape(4.dp)).background(Color.White.copy(alpha = 0.08f))
            )
            Text(
                a.feedTitle, color = InkSoft, fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f).padding(start = 8.dp)
            )
            Text(relativeTime(a.publishedAt), color = InkFaint, fontSize = 12.sp)
            Text(
                if (a.saved) "★" else "☆",
                color = if (a.saved) accent() else InkFaint, fontSize = 20.sp,
                modifier = Modifier.padding(start = 6.dp).clip(CircleShape).clickable(onClick = onToggleSave).padding(horizontal = 6.dp)
            )
        }
        Spacer(Modifier.height(8.dp))
        Row {
            Column(Modifier.weight(1f)) {
                Text(
                    title, color = Ink, fontSize = 16.sp, fontWeight = FontWeight.Bold, lineHeight = 21.sp,
                    maxLines = 3, overflow = TextOverflow.Ellipsis
                )
                if (summary.isNotBlank()) {
                    Text(
                        summary, color = InkSoft, fontSize = 13.sp, lineHeight = 18.sp,
                        maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp)
                    )
                }
            }
            if (a.imageUrl != null) {
                AsyncImage(
                    model = a.imageUrl, contentDescription = null, contentScale = ContentScale.Crop,
                    modifier = Modifier.padding(start = 12.dp).size(78.dp).clip(RoundedCornerShape(14.dp))
                        .background(Color.White.copy(alpha = 0.06f))
                )
            }
        }
        val translated = showTr && a.titleTr != null
        if ((a.read && !a.saved) || translated) {
            Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                if (a.read && !a.saved) {
                    Icon(Icons.Filled.Check, null, tint = InkFaint, modifier = Modifier.size(12.dp))
                    Text(" Okundu  ", color = InkFaint, fontSize = 11.sp)
                }
                if (translated) Text("文A ${a.titleLang?.uppercase() ?: ""} → TR", color = InkFaint, fontSize = 11.sp)
            }
        }
    }
}

fun relativeTime(ms: Long): String {
    val d = (System.currentTimeMillis() - ms) / 60_000
    return when {
        d < 1 -> "şimdi"
        d < 60 -> "$d dk"
        d < 60 * 24 -> "${d / 60} sa"
        d < 60 * 24 * 7 -> "${d / (60 * 24)} g"
        else -> java.time.Instant.ofEpochMilli(ms).atZone(java.time.ZoneId.systemDefault()).toLocalDate()
            .format(java.time.format.DateTimeFormatter.ofPattern("d MMM", java.util.Locale("tr")))
    }
}
