package com.finderapi.app.work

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
import androidx.core.content.ContextCompat
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.finderapi.app.MainActivity
import com.finderapi.app.R
import com.finderapi.app.data.AppSettings
import com.finderapi.app.data.FeedRepository
import com.finderapi.app.data.local.AppDatabase
import com.finderapi.app.data.local.WatchedDealEntity
import java.util.Locale

class SyncWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val dao = AppDatabase.get(applicationContext).watchedDealDao()
        val watched = dao.getAll()
        if (watched.isEmpty()) return Result.success()

        return try {
            val feed = FeedRepository().load()
            val byKey = feed.deals.associateBy { "${it.source}:${it.id}" }
            val now = System.currentTimeMillis()

            for (item in watched) {
                val deal = byKey[item.key] ?: continue
                val priceDropped = deal.price < item.lastPrice
                val lowest = minOf(item.lowestPrice ?: deal.price, deal.price)

                dao.upsert(
                    item.copy(
                        lastPrice = deal.price,
                        lowestPrice = lowest,
                        lastCheckedAt = now,
                    ),
                )

                if (priceDropped && AppSettings.notifications.value) {
                    notifyPriceDrop(applicationContext, item, deal.price)
                }
            }
            AppSettings.setLastSyncAt(now)
            Result.success()
        } catch (exc: Exception) {
            Result.retry()
        }
    }
}

const val PRICE_DROP_CHANNEL_ID = "price_drops"

fun ensureNotificationChannel(context: Context) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
    val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
    val channel = NotificationChannel(
        PRICE_DROP_CHANNEL_ID,
        "Fiyat düşüşleri",
        NotificationManager.IMPORTANCE_DEFAULT,
    ).apply {
        description = "Takip edilen ürünlerde fiyat düştüğünde bildirim"
    }
    manager.createNotificationChannel(channel)
}

private fun notifyPriceDrop(context: Context, item: WatchedDealEntity, newPrice: Double) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
    ) {
        return
    }
    ensureNotificationChannel(context)

    val intent = Intent(context, MainActivity::class.java).apply {
        flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
    }
    val pendingIntent = PendingIntent.getActivity(
        context,
        item.key.hashCode(),
        intent,
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    val price = String.format(Locale("tr", "TR"), "%.2f", newPrice)
    val notification = NotificationCompat.Builder(context, PRICE_DROP_CHANNEL_ID)
        .setSmallIcon(R.drawable.ic_notification)
        .setContentTitle("Fiyat düştü")
        .setContentText("${item.name.take(60)} → $price ₺")
        .setPriority(NotificationCompat.PRIORITY_DEFAULT)
        .setAutoCancel(true)
        .setContentIntent(pendingIntent)
        .build()

    NotificationManagerCompat.from(context).notify(item.key.hashCode(), notification)
}
