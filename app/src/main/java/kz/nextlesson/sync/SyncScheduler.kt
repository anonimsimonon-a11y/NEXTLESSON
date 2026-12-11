package kz.nextlesson.sync

import kz.nextlesson.widget.updateAllWidgets
import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.glance.appwidget.updateAll
import kz.nextlesson.data.SyncRepository
import kz.nextlesson.domain.NextBoundary
import kz.nextlesson.domain.NextLessonResolver
import kz.nextlesson.widget.NextLessonWidget
import java.time.Duration
import java.util.concurrent.TimeUnit

/**
 * Фоновая синхронизация. Android может откладывать задачи (Doze, ограничения HyperOS),
 * поэтому 15 минут - желаемая, а не гарантированная частота.
 */
object SyncScheduler {
    private const val PERIODIC = "nl_sync"
    private const val NOW = "nl_sync_now"
    private const val RENDER = "nl_render"

    fun ensurePeriodic(context: Context) {
        val request = PeriodicWorkRequestBuilder<SyncWorker>(15, TimeUnit.MINUTES)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(PERIODIC, ExistingPeriodicWorkPolicy.KEEP, request)
    }

    fun syncNow(context: Context) {
        val request = OneTimeWorkRequestBuilder<SyncWorker>().build()
        WorkManager.getInstance(context).enqueueUniqueWork(NOW, ExistingWorkPolicy.REPLACE, request)
    }

    /** Через 2 минуты после начала синхронизации перерисовывает виджет, даже если она не завершилась. */
    fun scheduleSyncingExpiry(context: Context) {
        val request = OneTimeWorkRequestBuilder<RenderWorker>()
            .setInitialDelay(125, TimeUnit.SECONDS)
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork("nl_render_expiry", ExistingWorkPolicy.REPLACE, request)
    }

    /** Планирует перерисовку виджета на ближайшую смену урока (без сети, из кэша). */
    suspend fun scheduleBoundary(context: Context) {
        val lessons = SyncRepository(context).lessons()
        val now = NextLessonResolver.nowAlmaty()
        val next = NextBoundary.after(lessons, now)
        var delayMs = (Duration.between(now, next).toMillis() + 5_000).coerceAtLeast(30_000)
        // Пока идёт урок, перерисовываем каждые ~5 минут: дуга кольца в виджете «День» остаётся актуальной.
        if (NextLessonResolver.resolve(lessons, now) is kz.nextlesson.domain.LessonState.Current) {
            delayMs = minOf(delayMs, 5 * 60_000L)
        }
        val request = OneTimeWorkRequestBuilder<RenderWorker>()
            .setInitialDelay(delayMs, TimeUnit.MILLISECONDS)
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork(RENDER, ExistingWorkPolicy.REPLACE, request)
        scheduleAlarm(context, delayMs)
    }

    /**
     * Запасной будильник на смену урока/полночь: WorkManager на HyperOS может откладываться,
     * а будильник приходит надёжнее. Не требует спецразрешений (допустимо неточное срабатывание).
     */
    private fun scheduleAlarm(context: Context, delayMs: Long) {
        try {
            val am = context.getSystemService(Context.ALARM_SERVICE) as android.app.AlarmManager
            val pi = android.app.PendingIntent.getBroadcast(
                context, 1,
                android.content.Intent(context, SystemEventsReceiver::class.java).setAction(SystemEventsReceiver.ACTION_RENDER),
                android.app.PendingIntent.FLAG_IMMUTABLE or android.app.PendingIntent.FLAG_UPDATE_CURRENT,
            )
            am.setAndAllowWhileIdle(android.app.AlarmManager.RTC_WAKEUP, System.currentTimeMillis() + delayMs, pi)
        } catch (_: Exception) {
        }
    }
}

class SyncWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        SyncRepository(applicationContext).sync()
        updateAllWidgets(applicationContext)
        SyncScheduler.scheduleBoundary(applicationContext)
        return Result.success()
    }
}

class RenderWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        updateAllWidgets(applicationContext)
        SyncScheduler.scheduleBoundary(applicationContext)
        return Result.success()
    }
}
