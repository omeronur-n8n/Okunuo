package com.omer.okunuo.data

import android.app.Activity
import android.content.Context
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.firestore.CollectionReference
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await

data class Account(val name: String, val email: String?, val photoUrl: String?)

/** Google ile giriş (Firebase Auth). google-services.json yoksa devre dışıdır. */
object Auth {
    fun available(ctx: Context) = FirebaseApp.getApps(ctx).isNotEmpty() && webClientId(ctx) != null

    fun user(ctx: Context): FirebaseUser? =
        if (FirebaseApp.getApps(ctx).isNotEmpty()) FirebaseAuth.getInstance().currentUser else null

    fun account(ctx: Context): Account? = user(ctx)?.let {
        Account(it.displayName ?: it.email?.substringBefore('@') ?: "Kullanıcı", it.email, it.photoUrl?.toString())
    }

    private fun webClientId(ctx: Context): String? {
        val id = ctx.resources.getIdentifier("default_web_client_id", "string", ctx.packageName)
        return if (id != 0) ctx.getString(id) else null
    }

    suspend fun signIn(activity: Activity): FirebaseUser {
        val clientId = webClientId(activity) ?: throw IllegalStateException("Firebase bağlı değil")
        val request = GetCredentialRequest.Builder()
            .addCredentialOption(GetSignInWithGoogleOption.Builder(clientId).build())
            .build()
        val cred = CredentialManager.create(activity).getCredential(activity, request).credential
        if (cred !is CustomCredential || cred.type != GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
            throw IllegalStateException("Google hesabı alınamadı")
        }
        val token = GoogleIdTokenCredential.createFrom(cred.data).idToken
        return FirebaseAuth.getInstance().signInWithCredential(GoogleAuthProvider.getCredential(token, null)).await().user
            ?: throw IllegalStateException("Giriş tamamlanamadı")
    }

    suspend fun signOut(ctx: Context) {
        if (FirebaseApp.getApps(ctx).isNotEmpty()) FirebaseAuth.getInstance().signOut()
        runCatching { CredentialManager.create(ctx).clearCredentialState(ClearCredentialStateRequest()) }
    }
}

/**
 * Bulut eşitleme (Firestore): kategoriler, kaynaklar ve kaydedilen yazılar.
 * users/{uid}/okunuo_categories · okunuo_feeds · okunuo_saved
 * Değişiklikler anında yazılır; açılışta ve girişte buluttakiler telefona birleştirilir.
 */
object Cloud {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private lateinit var app: Context

    fun init(ctx: Context) {
        app = ctx.applicationContext
    }

    private fun uid(): String? = if (::app.isInitialized) Auth.user(app)?.uid else null

    private fun col(uid: String, name: String): CollectionReference =
        FirebaseFirestore.getInstance().collection("users").document(uid).collection(name)

    private fun key(s: String) = Repo.hash(s.lowercase())

    private fun fire(block: suspend (String) -> Unit) {
        val u = uid() ?: return
        scope.launch { runCatching { block(u) } }
    }

    // --- Tek tek yazma ---------------------------------------------------------------------

    fun putCategory(c: Category) = fire { u ->
        col(u, "okunuo_categories").document(key(c.name)).set(mapOf("name" to c.name, "position" to c.position)).await()
    }

    fun deleteCategory(name: String) = fire { u -> col(u, "okunuo_categories").document(key(name)).delete().await() }

    fun putFeed(f: Feed, categoryName: String?) = fire { u ->
        col(u, "okunuo_feeds").document(key(f.url)).set(
            mapOf("url" to f.url, "title" to f.title, "siteUrl" to f.siteUrl, "category" to categoryName, "addedAt" to f.addedAt, "kind" to f.kind)
        ).await()
    }

    fun deleteFeed(url: String) = fire { u -> col(u, "okunuo_feeds").document(key(url)).delete().await() }

    fun putSaved(a: Article) = fire { u -> col(u, "okunuo_saved").document(key(a.link)).set(savedMap(a)).await() }

    fun deleteSaved(link: String) = fire { u -> col(u, "okunuo_saved").document(key(link)).delete().await() }

    private fun savedMap(a: Article) = mapOf(
        "link" to a.link, "title" to a.title, "summary" to a.summary, "feedTitle" to a.feedTitle,
        "feedIcon" to a.feedIcon, "imageUrl" to a.imageUrl, "author" to a.author,
        "publishedAt" to a.publishedAt, "savedAt" to a.savedAt,
        // Firestore belge sınırı 1 MB: çok uzun içerik kesilir, okurken sayfadan yeniden çıkarılır.
        "contentHtml" to a.contentHtml?.takeIf { it.length < 400_000 },
    )

    // --- Toplu eşitleme --------------------------------------------------------------------

    /** Buluttakileri telefona ekler, telefondakileri buluta yazar. Silme yapmaz. */
    suspend fun sync(repo: Repo) {
        val u = uid() ?: return
        val db = FirebaseFirestore.getInstance()

        // 1) Kategoriler
        val localCats = repo.categories.all().first().associateBy { it.name.lowercase() }.toMutableMap()
        col(u, "okunuo_categories").get().await().documents.forEach { d ->
            val name = d.getString("name") ?: return@forEach
            if (name.lowercase() !in localCats) {
                val id = repo.categories.insert(Category(name = name, position = (d.getLong("position") ?: 0).toInt()))
                localCats[name.lowercase()] = Category(id, name)
            }
        }
        val catById = repo.categories.all().first().associateBy { it.id }

        // 2) Kaynaklar
        val localFeeds = repo.feeds.list().associateBy { it.url }
        val newFeeds = mutableListOf<Feed>()
        col(u, "okunuo_feeds").get().await().documents.forEach { d ->
            val url = d.getString("url") ?: return@forEach
            if (url !in localFeeds) {
                val site = d.getString("siteUrl")
                val catId = d.getString("category")?.let { localCats[it.lowercase()]?.id }
                val f = Feed(
                    url = url, title = d.getString("title") ?: url, siteUrl = site,
                    iconUrl = Net.favicon(site ?: url), categoryId = catId,
                    addedAt = d.getLong("addedAt") ?: System.currentTimeMillis(),
                    kind = d.getString("kind") ?: "rss",
                )
                val id = repo.feeds.insert(f)
                if (id > 0) newFeeds += f.copy(id = id)
            }
        }

        // 3) Kaydedilenler
        val localSaved = repo.articles.saved().first().associateBy { it.link }
        val remoteSaved = col(u, "okunuo_saved").get().await().documents
        val toInsert = remoteSaved.mapNotNull { d ->
            val link = d.getString("link") ?: return@mapNotNull null
            if (link in localSaved) return@mapNotNull null
            val html = d.getString("contentHtml")
            Article(
                id = Repo.hash("saved|$link"), feedId = -1,
                feedTitle = d.getString("feedTitle") ?: "", feedIcon = d.getString("feedIcon"),
                title = d.getString("title") ?: link, link = link, summary = d.getString("summary") ?: "",
                contentHtml = html, extracted = html != null, imageUrl = d.getString("imageUrl"),
                author = d.getString("author"), publishedAt = d.getLong("publishedAt") ?: 0,
                read = true, saved = true, savedAt = d.getLong("savedAt") ?: System.currentTimeMillis(),
            )
        }
        repo.articles.insertAll(toInsert)
        // Aynı yazı akışta da varsa onu kaydedilmiş işaretle
        toInsert.forEach { repo.articles.markSavedByLink(it.link, it.savedAt) }

        // 4) Telefondakileri buluta yaz (toplu)
        val batch = db.batch()
        repo.categories.all().first().forEach { c ->
            batch.set(col(u, "okunuo_categories").document(key(c.name)), mapOf("name" to c.name, "position" to c.position))
        }
        repo.feeds.list().forEach { f ->
            batch.set(
                col(u, "okunuo_feeds").document(key(f.url)),
                mapOf("url" to f.url, "title" to f.title, "siteUrl" to f.siteUrl,
                    "category" to f.categoryId?.let { catById[it]?.name ?: localCats.values.firstOrNull { c -> c.id == it }?.name },
                    "addedAt" to f.addedAt, "kind" to f.kind)
            )
        }
        batch.commit().await()
        repo.articles.saved().first().filter { it.link !in remoteSaved.mapNotNull { d -> d.getString("link") } }
            .forEach { a -> col(u, "okunuo_saved").document(key(a.link)).set(savedMap(a)).await() }

        if (newFeeds.isNotEmpty()) repo.refreshAll()
    }
}
