package com.omer.okunuo.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.omer.okunuo.data.Block
import com.omer.okunuo.data.Reader
import com.omer.okunuo.data.Repo
import com.omer.okunuo.data.Translate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private enum class TrState { OFF, DETECTING, DOWNLOADING, TRANSLATING, ON }

@Composable
fun ReaderScreen(repo: Repo, articleId: String, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val article by repo.articles.observe(articleId).collectAsState(initial = null)

    var blocks by remember { mutableStateOf<List<Block>?>(null) }
    var loadError by remember { mutableStateOf<String?>(null) }
    var fontScale by remember { mutableStateOf(1f) }

    // Çeviri durumu
    var tr by remember { mutableStateOf(TrState.OFF) }
    var trError by remember { mutableStateOf<String?>(null) }
    var srcLang by remember { mutableStateOf<String?>(null) }
    var trTitle by remember { mutableStateOf<String?>(null) }
    val trBlocks = remember { mutableStateListOf<String?>() }
    var progress by remember { mutableIntStateOf(0) }
    var trJob by remember { mutableStateOf<Job?>(null) }

    LaunchedEffect(articleId) {
        val a = repo.articles.get(articleId) ?: return@LaunchedEffect
        if (!a.read) repo.setRead(a.id, true)
        try {
            val html = repo.loadContent(a)
            blocks = withContext(Dispatchers.Default) { Reader.blocks(html, a.link) }
                .filterNot { it is Block.Image && it.url == a.imageUrl }
        } catch (e: Exception) {
            loadError = e.message ?: "İçerik alınamadı"
            blocks = listOf(Block.Text(a.summary, Block.Kind.P))
        }
    }

    fun startTranslate() {
        val a = article ?: return
        val bs = blocks ?: return
        trError = null
        trJob = scope.launch {
            try {
                tr = TrState.DETECTING
                val sample = (listOf(a.title) + bs.filterIsInstance<Block.Text>().map { it.text }).joinToString(" ").take(1500)
                val lang = Translate.detect(sample)
                when {
                    lang == null -> { trError = "Dil tanınamadı."; tr = TrState.OFF; return@launch }
                    lang.startsWith("tr") -> { trError = "Yazı zaten Türkçe."; tr = TrState.OFF; return@launch }
                    !Translate.supported(lang) -> { trError = "${Translate.languageName(lang)} çevirisi desteklenmiyor."; tr = TrState.OFF; return@launch }
                }
                srcLang = lang
                tr = TrState.DOWNLOADING
                Translate.prepare(lang!!)
                tr = TrState.TRANSLATING
                if (trBlocks.size != bs.size) {
                    trBlocks.clear(); repeat(bs.size) { trBlocks.add(null) }
                    trTitle = Translate.translate(lang, a.title)
                    progress = 0
                    // Paragraflar paralel çevrilir; her biri bittikçe ekranda yerine oturur
                    val idx = bs.indices.filter { i -> (bs[i] as? Block.Text)?.kind?.let { it != Block.Kind.CODE } == true }
                    Translate.translateAll(lang, idx.map { (bs[it] as Block.Text).text }) { k, t ->
                        trBlocks[idx[k]] = t
                        progress++
                    }
                    progress = bs.size
                }
                tr = TrState.ON
            } catch (e: Exception) {
                trError = "Çeviri başarısız: ${e.message ?: e.javaClass.simpleName}"
                tr = if (trBlocks.any { it != null }) TrState.ON else TrState.OFF
            }
        }
    }

    val showTr = tr == TrState.ON || tr == TrState.TRANSLATING

    // --- Sesli okuma (Android metin okuma) ---
    var tts by remember { mutableStateOf<android.speech.tts.TextToSpeech?>(null) }
    var speaking by remember { mutableStateOf(false) }
    var speakIdx by remember { mutableIntStateOf(-1) }
    var ttsError by remember { mutableStateOf<String?>(null) }
    val listState = androidx.compose.foundation.lazy.rememberLazyListState()
    var headerCount by remember { mutableIntStateOf(0) }
    androidx.compose.runtime.DisposableEffect(Unit) {
        val t = android.speech.tts.TextToSpeech(ctx) { }
        t.setOnUtteranceProgressListener(object : android.speech.tts.UtteranceProgressListener() {
            override fun onStart(id: String) { speakIdx = id.toIntOrNull() ?: -1 }
            override fun onDone(id: String) { if (id == "end") { speaking = false; speakIdx = -1 } }
            @Deprecated("Deprecated in Java")
            override fun onError(id: String) { speaking = false; speakIdx = -1 }
        })
        tts = t
        onDispose { t.stop(); t.shutdown() }
    }
    LaunchedEffect(speakIdx) {
        if (speakIdx >= 0) runCatching { listState.animateScrollToItem(headerCount + speakIdx) }
    }

    fun stopSpeaking() { tts?.stop(); speaking = false; speakIdx = -1 }

    fun speak() {
        val t = tts ?: return
        val bs = blocks ?: return
        val a = article ?: return
        ttsError = null
        scope.launch {
            val code = if (showTr) "tr" else srcLang ?: runCatching {
                Translate.detect((listOf(a.title) + bs.filterIsInstance<Block.Text>().map { it.text }).joinToString(" ").take(1000))
            }.getOrNull() ?: "tr"
            val locale = java.util.Locale.forLanguageTag(code)
            val res = t.setLanguage(locale)
            if (res == android.speech.tts.TextToSpeech.LANG_MISSING_DATA || res == android.speech.tts.TextToSpeech.LANG_NOT_SUPPORTED) {
                ttsError = "Telefonda ${Translate.languageName(code)} sesi yok. Ayarlar → Metin okuma'dan ses paketi indirebilirsin."
                return@launch
            }
            t.stop()
            speaking = true
            val title = if (showTr && trTitle != null) trTitle!! else a.title
            t.speak(title, android.speech.tts.TextToSpeech.QUEUE_ADD, null, "title")
            bs.forEachIndexed { i, b ->
                if (b is Block.Text && b.kind != Block.Kind.CODE) {
                    val text = if (showTr) trBlocks.getOrNull(i) ?: b.text else b.text
                    // TTS tek seferde ~4000 karakter alır
                    text.chunked(3500).forEach { part ->
                        t.speak(part, android.speech.tts.TextToSpeech.QUEUE_ADD, null, "$i")
                    }
                }
            }
            t.speak(" ", android.speech.tts.TextToSpeech.QUEUE_ADD, null, "end")
        }
    }

    GlassBackground(calm = true) {
        Column(Modifier.fillMaxSize()) {
            // Üst çubuk
            Row(
                Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                RoundIcon(Icons.AutoMirrored.Filled.ArrowBack, "Geri", onBack)
                Spacer(Modifier.weight(1f))
                TextPill(if (speaking) "⏸ Durdur" else "🔊 Dinle", highlighted = speaking) {
                    if (speaking) stopSpeaking() else speak()
                }
                TextPill(
                    when (tr) {
                        TrState.OFF -> "文A Çevir"
                        TrState.DETECTING -> "Dil…"
                        TrState.DOWNLOADING -> "Paket…"
                        TrState.TRANSLATING -> "${progress}/${blocks?.size ?: 0}"
                        TrState.ON -> "Orijinal"
                    },
                    highlighted = showTr
                ) {
                    when (tr) {
                        TrState.OFF -> if (trBlocks.isNotEmpty() && trBlocks.size == (blocks?.size ?: -1)) tr = TrState.ON else startTranslate()
                        TrState.ON -> tr = TrState.OFF
                        else -> { trJob?.cancel(); tr = TrState.OFF }
                    }
                }
                article?.let { a ->
                    Box(
                        Modifier.size(42.dp).glass(CircleShape).clickable { scope.launch { repo.toggleSaved(a) } },
                        contentAlignment = Alignment.Center
                    ) { Text(if (a.saved) "★" else "☆", color = if (a.saved) accent() else Ink, fontSize = 20.sp) }
                    RoundIcon(Icons.Filled.Share, "Paylaş") {
                        ctx.startActivity(
                            Intent.createChooser(
                                Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, "${a.title}\n${a.link}"),
                                "Paylaş"
                            )
                        )
                    }
                }
            }

            Row(
                Modifier.fillMaxWidth().padding(horizontal = 20.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextPill("A−") { fontScale = (fontScale - 0.1f).coerceAtLeast(0.8f) }
                TextPill("A+") { fontScale = (fontScale + 0.1f).coerceAtMost(1.6f) }
                ttsError?.let { Text(it, color = Danger, fontSize = 11.sp, modifier = Modifier.weight(1f)) }
            }
            Spacer(Modifier.height(6.dp))

            val a = article
            headerCount = (if (a != null) 2 else 0) + (if (a != null && (showTr || trError != null)) 1 else 0) +
                (if (a?.imageUrl != null) 1 else 0) + (if (blocks == null) 1 else 0)
            LazyColumn(
                Modifier.fillMaxSize(),
                state = listState,
                contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 60.dp),
                verticalArrangement = Arrangement.spacedBy((12 * fontScale).dp)
            ) {
                if (a != null) {
                    item {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            AsyncImage(
                                model = a.feedIcon, contentDescription = null,
                                modifier = Modifier.size(18.dp).clip(RoundedCornerShape(4.dp)).background(Color.White.copy(alpha = 0.08f))
                            )
                            Text(
                                "  ${a.feedTitle} · ${relativeTime(a.publishedAt)}${a.author?.let { " · $it" } ?: ""}",
                                color = InkSoft, fontSize = 12.sp, maxLines = 1
                            )
                        }
                    }
                    item {
                        Text(
                            if (showTr && trTitle != null) trTitle!! else a.title,
                            color = Ink, fontSize = (26 * fontScale).sp, lineHeight = (32 * fontScale).sp, fontWeight = FontWeight.Black
                        )
                    }
                    if (showTr || trError != null) {
                        item {
                            val note = trError ?: srcLang?.let { "${Translate.languageName(it)} → Türkçe · ${Translate.lastEngine}" }
                            note?.let {
                                Text(it, color = if (trError != null) Danger else accent(), fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                            }
                            if (tr == TrState.DOWNLOADING) {
                                Text("Dil paketi ilk kullanımda iner (~30 MB), sonra çevrimdışı çalışır.", color = InkSoft, fontSize = 12.sp)
                            }
                        }
                    }
                    a.imageUrl?.let { img ->
                        item {
                            AsyncImage(
                                model = img, contentDescription = null, contentScale = ContentScale.FillWidth,
                                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Color.White.copy(alpha = 0.05f))
                            )
                        }
                    }
                }
                val bs = blocks
                if (bs == null) {
                    item {
                        Row(Modifier.padding(top = 30.dp), verticalAlignment = Alignment.CenterVertically) {
                            CircularProgressIndicator(Modifier.size(18.dp), color = accent(), strokeWidth = 2.dp)
                            Text("  Yazı hazırlanıyor…", color = InkSoft)
                        }
                    }
                } else {
                    itemsIndexed(bs) { i, b ->
                        when (b) {
                            is Block.Image -> AsyncImage(
                                model = b.url, contentDescription = null, contentScale = ContentScale.FillWidth,
                                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
                            )
                            is Block.Text -> Box(
                                Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp))
                                    .background(if (i == speakIdx) accent().copy(alpha = 0.14f) else Color.Transparent)
                            ) {
                                TextBlock(
                                    if (showTr) trBlocks.getOrNull(i) ?: b.text else b.text,
                                    b.kind, fontScale,
                                    pending = tr == TrState.TRANSLATING && trBlocks.getOrNull(i) == null && b.kind != Block.Kind.CODE
                                )
                            }
                        }
                    }
                    item {
                        if (loadError != null) Text("Tam metin alınamadı: $loadError", color = Danger, fontSize = 12.sp)
                        Spacer(Modifier.height(16.dp))
                        a?.let {
                            GradientButton("Sitede aç", Modifier.fillMaxWidth().navigationBarsPadding()) {
                                runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(it.link))) }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TextBlock(text: String, kind: Block.Kind, scale: Float, pending: Boolean) {
    val color = if (pending) InkSoft.copy(alpha = 0.6f) else Ink.copy(alpha = 0.92f)
    when (kind) {
        Block.Kind.H -> Text(text, color = Ink, fontSize = (20 * scale).sp, lineHeight = (26 * scale).sp, fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(top = 8.dp))
        Block.Kind.QUOTE -> Row {
            Box(Modifier.width(3.dp).height((24 * scale).dp).background(accent(), RoundedCornerShape(2.dp)))
            Text(text, color = color, fontSize = (17 * scale).sp, lineHeight = (26 * scale).sp, fontStyle = FontStyle.Italic,
                modifier = Modifier.padding(start = 12.dp))
        }
        Block.Kind.LI -> Row {
            Text("•  ", color = accent(), fontSize = (17 * scale).sp)
            Text(text, color = color, fontSize = (17 * scale).sp, lineHeight = (26 * scale).sp)
        }
        Block.Kind.CODE -> Text(
            text, color = Ink, fontFamily = FontFamily.Monospace, fontSize = (13 * scale).sp,
            modifier = Modifier.fillMaxWidth().glass(RoundedCornerShape(12.dp)).padding(12.dp)
        )
        Block.Kind.CAPTION -> Text(text, color = InkSoft, fontSize = (13 * scale).sp, fontStyle = FontStyle.Italic)
        Block.Kind.P -> Text(text, color = color, fontSize = (17 * scale).sp, lineHeight = (27 * scale).sp)
    }
}

@Composable
private fun TextPill(text: String, highlighted: Boolean = false, onClick: () -> Unit) {
    Text(
        text, color = if (highlighted) Bg else Ink, fontSize = 13.sp, fontWeight = FontWeight.Bold,
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .then(if (highlighted) Modifier.background(accent()) else Modifier.glass(RoundedCornerShape(50)))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp)
    )
}
