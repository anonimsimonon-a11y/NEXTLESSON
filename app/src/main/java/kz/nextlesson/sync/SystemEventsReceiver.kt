package kz.nextlesson.sync

import kz.nextlesson.widget.updateAllWidgets
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.glance.appwidget.updateAll
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kz.nextlesson.widget.NextLessonWidget

/**
 * Перерисовывает виджет при смене даты/времени/часового пояса, загрузке телефона, обновлении приложения
 * и по запасному будильнику на смену урока. Рисует из кэша, без сети.
 */
class SystemEventsReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext
        val pending = goAsync()
        CoroutineScope(Dispatchers.Default).launch {
            try {
                SyncScheduler.ensurePeriodic(app)
                updateAllWidgets(app)
                SyncScheduler.scheduleBoundary(app)
            } catch (_: Exception) {
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        const val ACTION_RENDER = "kz.nextlesson.action.RENDER"
    }
}
