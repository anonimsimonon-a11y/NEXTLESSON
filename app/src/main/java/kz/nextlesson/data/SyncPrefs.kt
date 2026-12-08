package kz.nextlesson.data

import android.content.Context
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.first
import kz.nextlesson.domain.NextLessonResolver
import kz.nextlesson.widget.SyncSnapshot
import kz.nextlesson.widget.SyncStatus
import java.time.Instant

private val Context.stateStore by preferencesDataStore(name = "nl_state")

/** Состояние синхронизации (не секреты): время успеха, статус, признак «идёт синхронизация». */
object SyncPrefs {
    private val LAST_OK = longPreferencesKey("last_ok_ms")
    private val STATUS = stringPreferencesKey("status")
    private val SYNC_SINCE = longPreferencesKey("sync_since_ms")
    private val DETAIL = stringPreferencesKey("detail")

    /** Если синхронизация «висит» дольше этого времени, считаем, что она не идёт. */
    private const val SYNC_TIMEOUT_MS = 120_000L

    suspend fun snapshot(context: Context, nowMs: Long = System.currentTimeMillis()): SyncSnapshot {
        val p: Preferences = context.stateStore.data.first()
        val last = p[LAST_OK]?.let {
            Instant.ofEpochMilli(it).atZone(NextLessonResolver.ZONE).toLocalDateTime()
        }
        val status = p[STATUS]?.let { runCatching { SyncStatus.valueOf(it) }.getOrNull() } ?: SyncStatus.NEVER
        val since = p[SYNC_SINCE] ?: 0L
        return SyncSnapshot(last, status, syncing = since > 0 && nowMs - since < SYNC_TIMEOUT_MS)
    }

    suspend fun markSyncing(context: Context) {
        context.stateStore.edit { it[SYNC_SINCE] = System.currentTimeMillis() }
    }

    /** Короткая техническая строка о последней синхронизации (без токенов и личных данных). */
    suspend fun debugLine(context: Context): String {
        val p = context.stateStore.data.first()
        return "статус=${p[STATUS] ?: "NEVER"}; ${p[DETAIL] ?: "нет данных"}"
    }

    suspend fun recordResult(context: Context, status: SyncStatus, detail: String? = null) {
        context.stateStore.edit {
            if (detail != null) it[DETAIL] = detail
            it[STATUS] = status.name
            it[SYNC_SINCE] = 0L
            if (status == SyncStatus.OK) it[LAST_OK] = System.currentTimeMillis()
        }
    }

    suspend fun reset(context: Context) {
        context.stateStore.edit { it.clear() }
    }
}
