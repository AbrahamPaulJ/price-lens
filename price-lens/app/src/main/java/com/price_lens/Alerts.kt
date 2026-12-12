package com.price_lens

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import java.util.concurrent.TimeUnit

/** Alerts for watched prices. Android runs the check about every 15 minutes at the soonest, and may wait longer to save
 *  battery, so an alert can come late; the app says "about every 15 minutes", never "live". */
object Alerts {
    private const val CHANNEL = "watched-prices"; private const val WORK = "watched-prices"
    const val AMOUNT = "watch-amount"; const val CURRENCY = "watch-currency"

    fun schedule(context: Context, on: Boolean) {
        val wm = WorkManager.getInstance(context)
        if (!on) { wm.cancelUniqueWork(WORK); return }
        wm.enqueueUniquePeriodicWork(WORK, ExistingPeriodicWorkPolicy.UPDATE,
            PeriodicWorkRequestBuilder<WatchWorker>(15, TimeUnit.MINUTES).setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()).build())
    }

    fun allowed(context: Context) = Build.VERSION.SDK_INT < 33 || ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    /** Looks at CoinGecko's SOL price now and tells the user about each watched price that moved enough ([Watches.shouldAlert]).
     *  Returns how many alerts were sent. */
    suspend fun check(context: Context): Int {
        val prefs = context.getSharedPreferences("price-lens", Context.MODE_PRIVATE)
        val watches = Watches.load(prefs.getString("watches", null)); if (watches.isEmpty()) return 0
        val sol = Net.rates(emptyList()).coins.firstOrNull { it.id == "solana" } ?: return 0
        var sent = 0
        val after = watches.map { w ->
            val pct = Watches.change(w, sol.price[w.currency]) ?: return@map w
            if (!Watches.shouldAlert(w, pct)) return@map w
            if (allowed(context)) { tell(context, w, pct, Watches.solNow(w, sol.price[w.currency])!!); sent++ }
            w.copy(alerted = pct)
        }
        if (after != watches) prefs.edit().putString("watches", Watches.save(after)).apply()
        return sent
    }

    private fun tell(context: Context, w: Watch, pct: Double, now: Double) {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= 26) nm.createNotificationChannel(NotificationChannel(CHANNEL, "Watched prices", NotificationManager.IMPORTANCE_DEFAULT))
        val open = PendingIntent.getActivity(context, w.at.toInt(), Intent(context, MainActivity::class.java).putExtra(AMOUNT, w.amount).putExtra(CURRENCY, w.currency).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val text = "${money(w.amount, w.currency)} costs ${coins(now)} SOL now. It was ${coins(w.solThen)} SOL when you saved it (CoinGecko's price)."
        nm.notify(w.at.toInt(), NotificationCompat.Builder(context, CHANNEL).setSmallIcon(R.drawable.ic_stat_tag).setContentTitle("${w.name}: ${Watches.words(pct)} for you")
            .setContentText(text).setStyle(NotificationCompat.BigTextStyle().bigText(text)).setContentIntent(open).setAutoCancel(true).build())
    }
}

class WatchWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result = runCatching { Alerts.check(applicationContext) }.fold({ Result.success() }, { Result.retry() })
}
