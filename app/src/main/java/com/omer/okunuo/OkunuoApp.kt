package com.omer.okunuo

import android.app.Application
import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.omer.okunuo.data.Repo
import java.util.concurrent.TimeUnit

class OkunuoApp : Application() {
    override fun onCreate() {
        super.onCreate()
        com.omer.okunuo.data.Cloud.init(this)
        com.omer.okunuo.data.Notifier.channels(this)
        com.omer.okunuo.data.Translate.init(this)
        val req = PeriodicWorkRequestBuilder<RefreshWorker>(2, TimeUnit.HOURS)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .build()
        WorkManager.getInstance(this)
            .enqueueUniquePeriodicWork("refresh", ExistingPeriodicWorkPolicy.KEEP, req)
    }
}

/** Arka planda 2 saatte bir akışları yeniler; uygulama açıldığında yazılar hazır olur. */
class RefreshWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        Repo.get(applicationContext).refreshAll()
        return Result.success()
    }
}
