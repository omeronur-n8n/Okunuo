package com.omer.okunuo.data

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.omer.okunuo.MainActivity
import com.omer.okunuo.R

/** Ayarlar (telefonda). */
object Prefs {
    private fun sp(ctx: Context) = ctx.getSharedPreferences("okunuo", Context.MODE_PRIVATE)
    fun translateTitles(ctx: Context) = sp(ctx).getBoolean("translate_titles", true)
    fun setTranslateTitles(ctx: Context, v: Boolean) = sp(ctx).edit().putBoolean("translate_titles", v).apply()
    fun prefetch(ctx: Context) = sp(ctx).getBoolean("prefetch_wifi", true)
    /** Google Çeviri (çevrimiçi); kapalıysa cihaz üzerinde çeviri. */
    fun onlineTranslate(ctx: Context) = sp(ctx).getBoolean("online_translate", true)
    fun setOnlineTranslate(ctx: Context, v: Boolean) = sp(ctx).edit().putBoolean("online_translate", v).apply()
    /** Başlık çevirileri hangi motor sürümüyle yapıldı (motor değişince bir kez yenilenir). */
    fun titleEngine(ctx: Context) = sp(ctx).getInt("title_engine", 1)
    fun setTitleEngine(ctx: Context, v: Int) = sp(ctx).edit().putInt("title_engine", v).apply()
    fun setPrefetch(ctx: Context, v: Boolean) = sp(ctx).edit().putBoolean("prefetch_wifi", v).apply()
}

/** Yeni yazı ve anahtar kelime bildirimleri. */
object Notifier {
    private const val CH_NEW = "new_articles"
    private const val CH_KEY = "keywords"
    const val EXTRA_ARTICLE = "article_id"

    fun channels(ctx: Context) {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        if (nm.getNotificationChannel(CH_NEW) == null) {
            nm.createNotificationChannel(NotificationChannel(CH_NEW, "Yeni yazılar", NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = "Bildirimini açtığın kaynaklara yeni yazı geldiğinde"
            })
        }
        if (nm.getNotificationChannel(CH_KEY) == null) {
            nm.createNotificationChannel(NotificationChannel(CH_KEY, "Takip edilen kelimeler", NotificationManager.IMPORTANCE_HIGH).apply {
                description = "Takip ettiğin kelime bir yazıda geçtiğinde"
            })
        }
    }

    private fun allowed(ctx: Context) = Build.VERSION.SDK_INT < 33 ||
        ctx.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    private fun open(ctx: Context, a: Article): PendingIntent = PendingIntent.getActivity(
        ctx, a.id.hashCode(),
        Intent(ctx, MainActivity::class.java).putExtra(EXTRA_ARTICLE, a.id).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )

    fun keyword(ctx: Context, a: Article, word: String) {
        if (!allowed(ctx)) return
        channels(ctx)
        val n = NotificationCompat.Builder(ctx, CH_KEY)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("“$word” · ${a.feedTitle}")
            .setContentText(a.titleTr ?: a.title)
            .setStyle(NotificationCompat.BigTextStyle().bigText(a.titleTr ?: a.title))
            .setContentIntent(open(ctx, a))
            .setAutoCancel(true)
            .build()
        runCatching { NotificationManagerCompat.from(ctx).notify(("k" + a.id).hashCode(), n) }
    }

    /** Kaynak başına tek bildirim: 1 yazıysa başlığı, fazlaysa sayısı. */
    fun newArticles(ctx: Context, feed: Feed, list: List<Article>) {
        if (!allowed(ctx) || list.isEmpty()) return
        channels(ctx)
        val first = list.maxBy { it.publishedAt }
        val b = NotificationCompat.Builder(ctx, CH_NEW)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(if (list.size == 1) feed.title else "${feed.title} · ${list.size} yeni yazı")
            .setContentText(first.titleTr ?: first.title)
            .setContentIntent(open(ctx, first))
            .setAutoCancel(true)
        if (list.size > 1) {
            val style = NotificationCompat.InboxStyle()
            list.sortedByDescending { it.publishedAt }.take(5).forEach { style.addLine(it.titleTr ?: it.title) }
            b.setStyle(style)
        }
        runCatching { NotificationManagerCompat.from(ctx).notify(("f" + feed.id).hashCode(), b.build()) }
    }
}
