package com.omer.okunuo.data

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "categories")
data class Category(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val position: Int = 0,
)

@Entity(tableName = "feeds", indices = [Index(value = ["url"], unique = true)])
data class Feed(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    /** RSS/Atom adresi. */
    val url: String,
    val title: String,
    val siteUrl: String? = null,
    val iconUrl: String? = null,
    val categoryId: Long? = null,
    val addedAt: Long = System.currentTimeMillis(),
    val lastFetched: Long = 0,
    val error: String? = null,
    /** "rss": RSS/Atom akışı · "page": RSS'i olmayan sitede sayfa takibi. */
    @androidx.room.ColumnInfo(defaultValue = "rss") val kind: String = "rss",
    /** Bu kaynağa yeni yazı gelince bildirim. */
    @androidx.room.ColumnInfo(defaultValue = "0") val notify: Boolean = false,
)

@Entity(
    tableName = "articles",
    indices = [Index("feedId"), Index("publishedAt"), Index("saved")]
)
data class Article(
    /** feedId + guid/link özeti: aynı yazı iki kez eklenmez. */
    @PrimaryKey val id: String,
    val feedId: Long,
    val feedTitle: String,
    val feedIcon: String?,
    val title: String,
    val link: String,
    val summary: String,
    /** Akıştan gelen ya da sayfadan çıkarılmış okunabilir HTML. */
    val contentHtml: String? = null,
    /** contentHtml sayfadan (Readability) çıkarıldı mı. */
    val extracted: Boolean = false,
    val imageUrl: String? = null,
    val author: String? = null,
    val publishedAt: Long,
    val read: Boolean = false,
    val saved: Boolean = false,
    val savedAt: Long = 0,
    /** Başlığın dili (ör. "en"); null = henüz bakılmadı. */
    val titleLang: String? = null,
    /** Türkçeye çevrilmiş başlık ve özet (yabancı dildeyse). */
    val titleTr: String? = null,
    val summaryTr: String? = null,
)

@Entity(tableName = "keywords", indices = [Index(value = ["word", "mode"], unique = true)])
data class Keyword(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val word: String,
    /** "watch": geçince bildir ve vurgula · "mute": gizle. */
    val mode: String,
)

@Dao
interface KeywordDao {
    @Query("SELECT * FROM keywords ORDER BY word COLLATE NOCASE")
    fun all(): Flow<List<Keyword>>

    @Query("SELECT * FROM keywords")
    suspend fun list(): List<Keyword>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(k: Keyword): Long

    @Query("DELETE FROM keywords WHERE id = :id")
    suspend fun delete(id: Long)
}

@Dao
interface CategoryDao {
    @Query("SELECT * FROM categories ORDER BY position, name COLLATE NOCASE")
    fun all(): Flow<List<Category>>

    @Insert
    suspend fun insert(c: Category): Long

    @Update
    suspend fun update(c: Category)

    @Query("DELETE FROM categories WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("SELECT COALESCE(MAX(position), 0) FROM categories")
    suspend fun maxPosition(): Int
}

@Dao
interface FeedDao {
    @Query("SELECT * FROM feeds ORDER BY title COLLATE NOCASE")
    fun all(): Flow<List<Feed>>

    @Query("SELECT * FROM feeds")
    suspend fun list(): List<Feed>

    @Query("SELECT * FROM feeds WHERE id = :id")
    suspend fun get(id: Long): Feed?

    @Query("SELECT * FROM feeds WHERE url = :url LIMIT 1")
    suspend fun byUrl(url: String): Feed?

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(f: Feed): Long

    @Update
    suspend fun update(f: Feed)

    @Query("DELETE FROM feeds WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("UPDATE feeds SET categoryId = NULL WHERE categoryId = :categoryId")
    suspend fun clearCategory(categoryId: Long)

    @Query("UPDATE feeds SET notify = :on WHERE id = :feedId")
    suspend fun setNotify(feedId: Long, on: Boolean)

    @Query("UPDATE feeds SET categoryId = :categoryId WHERE id = :feedId")
    suspend fun setCategory(feedId: Long, categoryId: Long?)
}

@Dao
interface ArticleDao {
    @Query(
        """SELECT * FROM articles
           WHERE feedId IN (SELECT id FROM feeds) AND (:unreadOnly = 0 OR read = 0)
           ORDER BY publishedAt DESC LIMIT 600"""
    )
    fun all(unreadOnly: Boolean): Flow<List<Article>>

    @Query(
        """SELECT * FROM articles
           WHERE feedId IN (SELECT id FROM feeds WHERE categoryId = :categoryId) AND (:unreadOnly = 0 OR read = 0)
           ORDER BY publishedAt DESC LIMIT 600"""
    )
    fun byCategory(categoryId: Long, unreadOnly: Boolean): Flow<List<Article>>

    @Query(
        """SELECT * FROM articles
           WHERE feedId IN (SELECT id FROM feeds WHERE categoryId IS NULL) AND (:unreadOnly = 0 OR read = 0)
           ORDER BY publishedAt DESC LIMIT 600"""
    )
    fun uncategorized(unreadOnly: Boolean): Flow<List<Article>>

    @Query("SELECT * FROM articles WHERE feedId = :feedId AND (:unreadOnly = 0 OR read = 0) ORDER BY publishedAt DESC LIMIT 600")
    fun byFeed(feedId: Long, unreadOnly: Boolean): Flow<List<Article>>

    @Query("SELECT * FROM articles WHERE saved = 1 ORDER BY savedAt DESC")
    fun saved(): Flow<List<Article>>

    @Query("SELECT * FROM articles WHERE id = :id")
    fun observe(id: String): Flow<Article?>

    @Query("SELECT * FROM articles WHERE id = :id")
    suspend fun get(id: String): Article?

    /** Eklenenlerin satır numaraları; zaten varsa -1. */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAll(list: List<Article>): List<Long>

    @Query(
        """SELECT * FROM articles WHERE (feedId IN (SELECT id FROM feeds) OR saved = 1)
           AND (title LIKE :q OR summary LIKE :q OR titleTr LIKE :q OR summaryTr LIKE :q OR feedTitle LIKE :q)
           ORDER BY publishedAt DESC LIMIT 300"""
    )
    fun searchRaw(q: String): Flow<List<Article>>

    @Query("SELECT * FROM articles WHERE titleLang IS NULL ORDER BY publishedAt DESC LIMIT :limit")
    suspend fun untranslated(limit: Int): List<Article>

    @Query("UPDATE articles SET titleLang = NULL, titleTr = NULL, summaryTr = NULL")
    suspend fun resetTranslations()

    @Query("UPDATE articles SET titleLang = :lang, titleTr = :title, summaryTr = :summary WHERE id = :id")
    suspend fun setTranslation(id: String, lang: String, title: String?, summary: String?)

    @Query("SELECT * FROM articles WHERE read = 0 AND extracted = 0 AND feedId IN (SELECT id FROM feeds) ORDER BY publishedAt DESC LIMIT :limit")
    suspend fun needingContent(limit: Int): List<Article>

    @Query("SELECT * FROM articles WHERE feedId IN (SELECT id FROM feeds) ORDER BY publishedAt DESC LIMIT :limit")
    suspend fun latest(limit: Int): List<Article>

    @Query("UPDATE articles SET read = :read WHERE id = :id")
    suspend fun setRead(id: String, read: Boolean)

    @Query("UPDATE articles SET read = 1 WHERE id IN (:ids)")
    suspend fun markRead(ids: List<String>)

    @Query("UPDATE articles SET saved = :saved, savedAt = :at WHERE id = :id")
    suspend fun setSaved(id: String, saved: Boolean, at: Long)

    @Query("UPDATE articles SET saved = 1, savedAt = :at WHERE link = :link")
    suspend fun markSavedByLink(link: String, at: Long)

    @Query("UPDATE articles SET contentHtml = :html, extracted = 1 WHERE id = :id")
    suspend fun setContent(id: String, html: String)

    @Query("UPDATE articles SET feedTitle = :title, feedIcon = :icon WHERE feedId = :feedId")
    suspend fun renameFeed(feedId: Long, title: String, icon: String?)

    @Query("DELETE FROM articles WHERE feedId = :feedId AND saved = 0")
    suspend fun deleteUnsavedOfFeed(feedId: Long)

    /** Eski, kaydedilmemiş yazıları temizle. */
    @Query("DELETE FROM articles WHERE saved = 0 AND publishedAt < :before")
    suspend fun prune(before: Long)

    @Query("SELECT COUNT(*) FROM articles WHERE read = 0 AND feedId IN (SELECT id FROM feeds)")
    fun unreadCount(): Flow<Int>
}

@Database(entities = [Category::class, Feed::class, Article::class, Keyword::class], version = 3, exportSchema = false)
abstract class OkunuoDb : RoomDatabase() {
    abstract fun categories(): CategoryDao
    abstract fun feeds(): FeedDao
    abstract fun articles(): ArticleDao
    abstract fun keywords(): KeywordDao

    companion object {
        @Volatile private var instance: OkunuoDb? = null
        fun get(ctx: Context): OkunuoDb = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(ctx.applicationContext, OkunuoDb::class.java, "okunuo.db")
                .addMigrations(object : androidx.room.migration.Migration(1, 2) {
                    override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                        db.execSQL("ALTER TABLE feeds ADD COLUMN kind TEXT NOT NULL DEFAULT 'rss'")
                    }
                }, object : androidx.room.migration.Migration(2, 3) {
                    override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                        db.execSQL("ALTER TABLE feeds ADD COLUMN notify INTEGER NOT NULL DEFAULT 0")
                        db.execSQL("ALTER TABLE articles ADD COLUMN titleLang TEXT")
                        db.execSQL("ALTER TABLE articles ADD COLUMN titleTr TEXT")
                        db.execSQL("ALTER TABLE articles ADD COLUMN summaryTr TEXT")
                        db.execSQL("CREATE TABLE IF NOT EXISTS `keywords` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `word` TEXT NOT NULL, `mode` TEXT NOT NULL)")
                        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_keywords_word_mode` ON `keywords` (`word`, `mode`)")
                    }
                })
                .build().also { instance = it }
        }
    }
}
