package com.omer.okunuo.ui

import android.app.Activity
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.NoCredentialException
import coil.compose.AsyncImage
import com.omer.okunuo.data.Auth
import com.omer.okunuo.data.Category
import com.omer.okunuo.data.Cloud
import com.omer.okunuo.data.Feed
import com.omer.okunuo.data.FeedCandidate
import com.omer.okunuo.data.Repo
import kotlinx.coroutines.launch

private val suggestions = listOf(
    "webtekno.com", "shiftdelete.net", "donanimhaber.com", "theverge.com",
    "techcrunch.com", "arstechnica.com", "hnrss.org/frontpage", "wired.com", "r/Android", "youtube.com/@mkbhd",
)

@Composable
fun fieldColors() = OutlinedTextFieldDefaults.colors(
    focusedBorderColor = accent(),
    unfocusedBorderColor = Color.White.copy(alpha = 0.18f),
    focusedTextColor = Ink, unfocusedTextColor = Ink,
    cursorColor = accent(), focusedLabelColor = accent(), unfocusedLabelColor = InkSoft,
    focusedContainerColor = Color.White.copy(alpha = 0.06f), unfocusedContainerColor = Color.White.copy(alpha = 0.04f),
)

@Composable
fun SourcesScreen(repo: Repo, prefill: String?, onPrefillUsed: () -> Unit, onBack: () -> Unit) {
    val scope = rememberCoroutineScope()
    val categories by repo.categories.all().collectAsState(initial = emptyList())
    val feeds by repo.feeds.all().collectAsState(initial = emptyList())

    var input by remember { mutableStateOf("") }
    var searching by remember { mutableStateOf(false) }
    var candidates by remember { mutableStateOf<List<FeedCandidate>>(emptyList()) }
    var chosen by remember { mutableStateOf<FeedCandidate?>(null) }
    var targetCategory by remember { mutableStateOf<Long?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    var newCategory by remember { mutableStateOf("") }
    var renaming by remember { mutableStateOf<Category?>(null) }
    var renamingFeed by remember { mutableStateOf<Feed?>(null) }
    var confirmDelete by remember { mutableStateOf<Feed?>(null) }

    fun search(text: String = input) {
        if (text.isBlank()) return
        searching = true; message = null; candidates = emptyList(); chosen = null
        scope.launch {
            try {
                val found = repo.discover(text)
                candidates = found
                chosen = found.firstOrNull()
                if (found.isEmpty()) message = "Bu sayfada yazı bulunamadı. Site içeriği JavaScript ile yüklüyor olabilir; sitenin haber/blog sayfasının adresini dene."
            } catch (e: Exception) {
                message = "Siteye ulaşılamadı: ${e.message ?: e.javaClass.simpleName}"
            } finally {
                searching = false
            }
        }
    }

    LaunchedEffect(prefill) {
        if (prefill != null) {
            input = prefill
            onPrefillUsed()
            search(prefill)
        }
    }

    GlassBackground {
        LazyColumn(
            Modifier.fillMaxSize().statusBarsPadding().imePadding(),
            contentPadding = PaddingValues(16.dp, 8.dp, 16.dp, 48.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 6.dp)) {
                    RoundIcon(Icons.AutoMirrored.Filled.ArrowBack, "Geri", onBack)
                    Spacer(Modifier.width(12.dp))
                    GradientTitle("Kaynaklar", 24.sp)
                }
            }

            item { AccountCard(repo) }

            item {
                GlassCard(Modifier.fillMaxWidth()) {
                    Text("Tema", color = Ink, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                    Text("Renkler seçtiğin paletin içinde yavaşça değişir. Gece sabittir.", color = InkSoft, fontSize = 13.sp,
                        modifier = Modifier.padding(top = 2.dp, bottom = 10.dp))
                    ThemePicker()
                }
            }

            // --- Kaynak ekle ---
            item {
                GlassCard(Modifier.fillMaxWidth()) {
                    Text("Site ekle", color = Ink, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                    Text("Herhangi bir site adresi yaz. RSS varsa onu, yoksa sayfadaki yazıları takip ederim. YouTube kanalı (youtube.com/@kanal) ve subreddit (r/ad) da olur.", color = InkSoft, fontSize = 13.sp)
                    Spacer(Modifier.height(10.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(
                            value = input, onValueChange = { input = it },
                            placeholder = { Text("ör. webtekno.com") },
                            singleLine = true, colors = fieldColors(), shape = RoundedCornerShape(16.dp),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Search),
                            keyboardActions = KeyboardActions(onSearch = { search() }),
                            modifier = Modifier.weight(1f)
                        )
                        Spacer(Modifier.width(8.dp))
                        GradientButton(if (searching) "…" else "Bul", enabled = !searching && input.isNotBlank()) { search() }
                    }
                    if (searching) {
                        Row(Modifier.padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                            CircularProgressIndicator(Modifier.size(16.dp), color = accent(), strokeWidth = 2.dp)
                            Text("  Akış aranıyor…", color = InkSoft, fontSize = 13.sp)
                        }
                    }
                    message?.let { Text(it, color = Danger, fontSize = 13.sp, modifier = Modifier.padding(top = 8.dp)) }

                    if (candidates.isNotEmpty()) {
                        Spacer(Modifier.height(10.dp))
                        candidates.forEach { c ->
                            val sel = chosen == c
                            Row(
                                Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))
                                    .background(if (sel) Color.White.copy(alpha = 0.10f) else Color.Transparent)
                                    .clickable { chosen = c }.padding(10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(if (sel) "◉" else "○", color = accent(), fontSize = 16.sp)
                                Column(Modifier.weight(1f).padding(start = 10.dp)) {
                                    Text(c.title, color = Ink, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(
                                        if (c.kind == "page") "RSS yok · sayfa takibi · ${c.itemCount} yazı bulundu"
                                        else "RSS · ${c.itemCount} yazı · ${c.url}",
                                        color = InkFaint, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                        SectionTitle("KATEGORİ")
                        Spacer(Modifier.height(6.dp))
                        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Chip("Kategorisiz", targetCategory == null) { targetCategory = null }
                            categories.forEach { c -> Chip(c.name, targetCategory == c.id) { targetCategory = c.id } }
                        }
                        Spacer(Modifier.height(12.dp))
                        GradientButton("Ekle", Modifier.fillMaxWidth(), enabled = chosen != null) {
                            val c = chosen ?: return@GradientButton
                            scope.launch {
                                repo.addFeed(c, targetCategory)
                                message = null; candidates = emptyList(); chosen = null; input = ""
                            }
                        }
                    }

                    if (candidates.isEmpty() && !searching) {
                        Spacer(Modifier.height(10.dp))
                        Text("Öneriler", color = InkFaint, fontSize = 12.sp)
                        Spacer(Modifier.height(6.dp))
                        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            suggestions.forEach { s -> Chip(s, false) { input = s; search(s) } }
                        }
                    }
                }
            }

            item { KeywordsCard(repo) }

            item { SettingsCard(repo) }

            // --- Kategoriler ---
            item {
                GlassCard(Modifier.fillMaxWidth()) {
                    Text("Kategoriler", color = Ink, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                    Spacer(Modifier.height(8.dp))
                    categories.forEachIndexed { i, c ->
                        Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(c.name, color = Ink, fontSize = 15.sp, modifier = Modifier.weight(1f))
                            Text("${feeds.count { it.categoryId == c.id }}", color = InkFaint, fontSize = 13.sp)
                            SmallIcon(Icons.Filled.KeyboardArrowUp, "Yukarı") { scope.launch { repo.moveCategory(categories, i, -1) } }
                            SmallIcon(Icons.Filled.KeyboardArrowDown, "Aşağı") { scope.launch { repo.moveCategory(categories, i, 1) } }
                            SmallIcon(Icons.Filled.Edit, "Yeniden adlandır") { renaming = c }
                            SmallIcon(Icons.Filled.Delete, "Sil") { scope.launch { repo.deleteCategory(c.id) } }
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 6.dp)) {
                        OutlinedTextField(
                            value = newCategory, onValueChange = { newCategory = it },
                            placeholder = { Text("Yeni kategori") }, singleLine = true,
                            colors = fieldColors(), shape = RoundedCornerShape(16.dp), modifier = Modifier.weight(1f)
                        )
                        Spacer(Modifier.width(8.dp))
                        GradientButton("+", enabled = newCategory.isNotBlank()) {
                            val n = newCategory
                            newCategory = ""
                            scope.launch { repo.addCategory(n) }
                        }
                    }
                }
            }

            // --- Takip edilen kaynaklar ---
            if (feeds.isNotEmpty()) item { SectionTitle("TAKİP EDİLENLER (${feeds.size})", Modifier.padding(top = 6.dp)) }
            items(feeds, key = { it.id }) { f ->
                FeedRow(
                    f, categories,
                    onCategory = { cid -> scope.launch { repo.setFeedCategory(f.id, cid) } },
                    onRename = { renamingFeed = f },
                    onNotify = { on -> scope.launch { repo.setFeedNotify(f.id, on) } },
                    onDelete = { confirmDelete = f }
                )
            }
        }
    }

    renaming?.let { c ->
        TextDialog("Kategori adı", c.name, onDismiss = { renaming = null }) { n ->
            scope.launch { repo.renameCategory(c, n) }; renaming = null
        }
    }
    renamingFeed?.let { f ->
        TextDialog("Kaynak adı", f.title, onDismiss = { renamingFeed = null }) { n ->
            scope.launch { repo.renameFeed(f, n) }; renamingFeed = null
        }
    }
    confirmDelete?.let { f ->
        AlertDialog(
            onDismissRequest = { confirmDelete = null },
            title = { Text("${f.title} silinsin mi?") },
            text = { Text("Okunmamış yazıları da silinir. Kaydettiğin yazılar kalır.") },
            confirmButton = { TextButton(onClick = { scope.launch { repo.deleteFeed(f.id) }; confirmDelete = null }) { Text("Kaynağı sil", color = Danger) } },
            dismissButton = { TextButton(onClick = { confirmDelete = null }) { Text("Vazgeç") } },
            containerColor = Color(0xFF15161F), titleContentColor = Ink, textContentColor = InkSoft
        )
    }
}

@Composable
private fun SmallIcon(icon: androidx.compose.ui.graphics.vector.ImageVector, desc: String, onClick: () -> Unit) {
    Icon(icon, desc, tint = InkSoft, modifier = Modifier.padding(start = 2.dp).size(32.dp).clip(CircleShape).clickable(onClick = onClick).padding(6.dp))
}

@Composable
private fun FeedRow(
    f: Feed, categories: List<Category>,
    onCategory: (Long?) -> Unit, onRename: () -> Unit, onNotify: (Boolean) -> Unit, onDelete: () -> Unit,
) {
    var menu by remember { mutableStateOf(false) }
    GlassCard(Modifier.fillMaxWidth(), corner = 18.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            AsyncImage(
                model = f.iconUrl, contentDescription = null,
                modifier = Modifier.size(28.dp).clip(RoundedCornerShape(8.dp)).background(Color.White.copy(alpha = 0.08f))
            )
            Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
                Text(f.title, color = Ink, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    f.error?.let { "⚠ $it" } ?: ((if (f.kind == "page") "Sayfa takibi · " else "") + f.url),
                    color = if (f.error != null) Danger else InkFaint, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis
                )
            }
            Text(
                if (f.notify) "🔔" else "🔕", fontSize = 16.sp,
                modifier = Modifier.clip(CircleShape).clickable { onNotify(!f.notify) }.padding(6.dp)
            )
            SmallIcon(Icons.Filled.Edit, "Yeniden adlandır", onRename)
            SmallIcon(Icons.Filled.Delete, "Sil", onDelete)
        }
        Box(Modifier.padding(top = 8.dp)) {
            Text(
                "Kategori: ${categories.firstOrNull { it.id == f.categoryId }?.name ?: "Kategorisiz"}  ▾",
                color = Ink, fontSize = 13.sp,
                modifier = Modifier.clip(RoundedCornerShape(50)).glass(RoundedCornerShape(50))
                    .clickable { menu = true }.padding(horizontal = 12.dp, vertical = 6.dp)
            )
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }, modifier = Modifier.background(Color(0xFF15161F))) {
                DropdownMenuItem(text = { Text("Kategorisiz", color = Ink) }, onClick = { onCategory(null); menu = false })
                categories.forEach { c ->
                    DropdownMenuItem(text = { Text(c.name, color = Ink) }, onClick = { onCategory(c.id); menu = false })
                }
            }
        }
    }
}

@Composable
private fun TextDialog(title: String, initial: String, onDismiss: () -> Unit, onSave: (String) -> Unit) {
    var text by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { OutlinedTextField(value = text, onValueChange = { text = it }, singleLine = true, colors = fieldColors()) },
        confirmButton = { TextButton(onClick = { if (text.isNotBlank()) onSave(text) }) { Text("Kaydet") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Vazgeç") } },
        containerColor = Color(0xFF15161F), titleContentColor = Ink
    )
}

/** Google hesabı: giriş yapılınca kaynaklar, kategoriler ve kaydedilenler buluta eşitlenir. */
@Composable
private fun AccountCard(repo: Repo) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var account by remember { mutableStateOf(Auth.account(ctx)) }
    var busy by remember { mutableStateOf(false) }
    var msg by remember { mutableStateOf<String?>(null) }
    val available = remember { Auth.available(ctx) }

    GlassCard(Modifier.fillMaxWidth()) {
        val acc = account
        if (acc != null) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                AsyncImage(
                    model = acc.photoUrl, contentDescription = null,
                    modifier = Modifier.size(42.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.1f))
                )
                Column(Modifier.weight(1f).padding(start = 12.dp)) {
                    Text(acc.name, color = Ink, fontWeight = FontWeight.Bold)
                    Text(acc.email ?: "", color = InkSoft, fontSize = 12.sp)
                }
                Text(
                    "Çıkış", color = Danger, fontWeight = FontWeight.SemiBold, fontSize = 13.sp,
                    modifier = Modifier.clip(RoundedCornerShape(12.dp)).clickable {
                        scope.launch { Auth.signOut(ctx); account = null }
                    }.padding(8.dp)
                )
            }
            Text(
                if (busy) "Eşitleniyor…" else "Kaynaklar, kategoriler ve kaydedilenler hesabına eşitleniyor.",
                color = InkSoft, fontSize = 12.sp, modifier = Modifier.padding(top = 8.dp)
            )
        } else {
            Text("Google ile giriş", color = Ink, fontWeight = FontWeight.Bold, fontSize = 16.sp)
            Text(
                if (available) "Giriş yaparsan kaynakların, kategorilerin ve kaydettiğin yazılar hesabına yedeklenir; başka telefonda da gelir."
                else "Bu sürümde Firebase bağlı değil; giriş için google-services.json gerekli. Uygulama girişsiz tam çalışır.",
                color = InkSoft, fontSize = 13.sp, modifier = Modifier.padding(top = 4.dp, bottom = 12.dp)
            )
            GradientButton(if (busy) "Bağlanıyor…" else "Google ile giriş yap", Modifier.fillMaxWidth(), enabled = available && !busy) {
                val activity = ctx as? Activity ?: return@GradientButton
                busy = true; msg = null
                scope.launch {
                    try {
                        Auth.signIn(activity)
                        account = Auth.account(ctx)
                        Cloud.sync(repo)
                    } catch (e: GetCredentialCancellationException) {
                        // kullanıcı vazgeçti
                    } catch (e: NoCredentialException) {
                        msg = "Telefonda Google hesabı bulunamadı."
                    } catch (e: Exception) {
                        msg = "Giriş başarısız: ${e.message ?: e.javaClass.simpleName}"
                    } finally {
                        busy = false
                    }
                }
            }
        }
        msg?.let { Text(it, color = Danger, fontSize = 13.sp, modifier = Modifier.padding(top = 8.dp)) }
    }
}

/** Takip (bildir + vurgula) ve sessize alma kelimeleri. */
@Composable
private fun KeywordsCard(repo: Repo) {
    val scope = rememberCoroutineScope()
    val words by repo.keywords.all().collectAsState(initial = emptyList())
    var text by remember { mutableStateOf("") }
    var mode by remember { mutableStateOf("watch") }
    GlassCard(Modifier.fillMaxWidth()) {
        Text("Anahtar kelimeler", color = Ink, fontWeight = FontWeight.Bold, fontSize = 16.sp)
        Text(
            "Takip: kelime yeni bir yazıda geçince bildirim gelir, yazı vurgulanır. Sessiz: o kelimeyi içeren yazılar gizlenir. Çevrilmiş başlıklarda da aranır.",
            color = InkSoft, fontSize = 12.sp, modifier = Modifier.padding(top = 2.dp, bottom = 8.dp)
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Chip("🔔 Takip", mode == "watch") { mode = "watch" }
            Chip("🔇 Sessiz", mode == "mute") { mode = "mute" }
        }
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 8.dp)) {
            OutlinedTextField(
                value = text, onValueChange = { text = it },
                placeholder = { Text(if (mode == "watch") "ör. yapay zeka" else "ör. magazin") },
                singleLine = true, colors = fieldColors(), shape = RoundedCornerShape(16.dp), modifier = Modifier.weight(1f)
            )
            Spacer(Modifier.width(8.dp))
            GradientButton("+", enabled = text.isNotBlank()) {
                val w = text; text = ""
                scope.launch { repo.addKeyword(w, mode) }
            }
        }
        if (words.isNotEmpty()) {
            Spacer(Modifier.height(8.dp))
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                words.forEach { k ->
                    Text(
                        "${if (k.mode == "watch") "🔔" else "🔇"} ${k.word}  ✕",
                        color = Ink, fontSize = 13.sp,
                        modifier = Modifier.clip(RoundedCornerShape(50)).glass(RoundedCornerShape(50))
                            .clickable { scope.launch { repo.deleteKeyword(k.id) } }
                            .padding(horizontal = 12.dp, vertical = 7.dp)
                    )
                }
            }
        }
    }
}

/** Okuma ayarları ve OPML içe/dışa aktarma. */
@Composable
private fun SettingsCard(repo: Repo) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var titles by remember { mutableStateOf(com.omer.okunuo.data.Prefs.translateTitles(ctx)) }
    var prefetch by remember { mutableStateOf(com.omer.okunuo.data.Prefs.prefetch(ctx)) }
    var msg by remember { mutableStateOf<String?>(null) }

    val export = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.CreateDocument("text/x-opml")
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            msg = runCatching {
                val xml = repo.exportOpml()
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                    ctx.contentResolver.openOutputStream(uri)?.use { it.write(xml.toByteArray()) }
                }
                "Kaynak listesi kaydedildi."
            }.getOrElse { "Kaydedilemedi: ${it.message}" }
        }
    }
    val import = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        msg = "İçe aktarılıyor…"
        scope.launch {
            msg = runCatching {
                val bytes = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                    ctx.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: ByteArray(0)
                }
                val n = repo.importOpml(bytes)
                if (n == 0) "Yeni kaynak yok (hepsi zaten ekli ya da dosya boş)." else "$n kaynak eklendi."
            }.getOrElse { "Dosya okunamadı: ${it.message}" }
        }
    }

    GlassCard(Modifier.fillMaxWidth()) {
        Text("Okuma ayarları", color = Ink, fontWeight = FontWeight.Bold, fontSize = 16.sp)
        ToggleRow("Başlıkları Türkçe göster", "Yabancı dildeki başlık ve özetler listede çevrilmiş görünür (cihaz üzerinde).", titles) {
            titles = it; com.omer.okunuo.data.Prefs.setTranslateTitles(ctx, it)
            if (it) scope.launch { repo.translateTitles() }
        }
        var online by remember { mutableStateOf(com.omer.okunuo.data.Prefs.onlineTranslate(ctx)) }
        ToggleRow(
            "Google Çeviri kullan",
            if (online) "Doğal ve bağlamı koruyan çeviri. Metin Google'a gönderilir; internet yoksa cihaz çevirisine düşer."
            else "Cihaz üzerinde, internetsiz; kalitesi daha düşük.",
            online
        ) {
            online = it; com.omer.okunuo.data.Prefs.setOnlineTranslate(ctx, it)
            scope.launch { repo.retranslateTitles() }
        }
        ToggleRow("Wi-Fi'de tam metni indir", "Okunmamış yazılar önceden indirilir, internetsiz okursun.", prefetch) {
            prefetch = it; com.omer.okunuo.data.Prefs.setPrefetch(ctx, it)
        }
        Spacer(Modifier.height(10.dp))
        Text("Kaynak listesi (OPML)", color = Ink, fontWeight = FontWeight.SemiBold)
        Text("Feedly ve diğer okuyuculardan listeni getir ya da yedeğini al.", color = InkSoft, fontSize = 12.sp)
        Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            GradientButton("İçe aktar", Modifier.weight(1f)) { import.launch(arrayOf("*/*")) }
            GradientButton("Dışa aktar", Modifier.weight(1f)) { export.launch("okunuo-kaynaklar.opml") }
        }
        msg?.let { Text(it, color = InkSoft, fontSize = 12.sp, modifier = Modifier.padding(top = 8.dp)) }
    }
}

@Composable
private fun ToggleRow(title: String, sub: String, on: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, color = Ink, fontSize = 14.sp)
            Text(sub, color = InkFaint, fontSize = 12.sp)
        }
        androidx.compose.material3.Switch(
            checked = on, onCheckedChange = onChange,
            colors = androidx.compose.material3.SwitchDefaults.colors(checkedTrackColor = accent(), checkedThumbColor = Ink)
        )
    }
}
