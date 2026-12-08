package kz.nextlesson

import android.app.Application
import kz.nextlesson.sync.SyncScheduler

class NextLessonApp : Application() {
    override fun onCreate() {
        super.onCreate()
        // Периодическая синхронизация переживает перезагрузку телефона (WorkManager восстанавливает её сам).
        SyncScheduler.ensurePeriodic(this)
    }
}
