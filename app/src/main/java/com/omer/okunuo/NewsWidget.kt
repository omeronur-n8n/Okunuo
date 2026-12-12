package com.omer.okunuo

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.view.View
import android.widget.RemoteViews
import com.omer.okunuo.data.Keywords
import com.omer.okunuo.data.Notifier
import com.omer.okunuo.data.OkunuoDb
import com.omer.okunuo.data.Prefs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/** Ana ekran widget'ı: son 5 başlık; dokununca yazı açılır. */
class NewsWidget : AppWidgetProvider() {
    override fun onUpdate(ctx: Context, manager: AppWidgetManager, ids: IntArray) = updateAll(ctx)

    companion object {
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        private val rows = listOf(
            Triple(R.id.row0, R.id.src0, R.id.title0), Triple(R.id.row1, R.id.src1, R.id.title1),
            Triple(R.id.row2, R.id.src2, R.id.title2), Triple(R.id.row3, R.id.src3, R.id.title3),
            Triple(R.id.row4, R.id.src4, R.id.title4),
        )

        fun updateAll(ctx: Context) {
            val app = ctx.applicationContext
            val m = AppWidgetManager.getInstance(app)
            val ids = m.getAppWidgetIds(ComponentName(app, NewsWidget::class.java))
            if (ids.isEmpty()) return
            scope.launch {
                val db = OkunuoDb.get(app)
                val muted = db.keywords().list().filter { it.mode == "mute" }
                val list = db.articles().latest(30).filter { Keywords.firstMatch(it, muted) == null }.take(5)
                val tr = Prefs.translateTitles(app)
                val v = RemoteViews(app.packageName, R.layout.widget_news)
                v.setViewVisibility(R.id.empty, if (list.isEmpty()) View.VISIBLE else View.GONE)
                rows.forEachIndexed { i, (row, src, title) ->
                    val a = list.getOrNull(i)
                    if (a == null) { v.setViewVisibility(row, View.GONE); return@forEachIndexed }
                    v.setViewVisibility(row, View.VISIBLE)
                    v.setTextViewText(src, a.feedTitle)
                    v.setTextViewText(title, if (tr) a.titleTr ?: a.title else a.title)
                    v.setOnClickPendingIntent(
                        row,
                        PendingIntent.getActivity(
                            app, a.id.hashCode(),
                            Intent(app, MainActivity::class.java).putExtra(Notifier.EXTRA_ARTICLE, a.id),
                            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                        )
                    )
                }
                v.setOnClickPendingIntent(
                    R.id.root,
                    PendingIntent.getActivity(app, 0, Intent(app, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
                )
                ids.forEach { m.updateAppWidget(it, v) }
            }
        }
    }
}
