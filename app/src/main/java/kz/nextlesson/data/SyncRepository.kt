package kz.nextlesson.data

import android.content.Context
import kotlinx.coroutines.CancellationException
import kz.nextlesson.data.auth.TokenStore
import kz.nextlesson.data.bilim.BilimClassException
import kz.nextlesson.data.bilim.BilimClassService
import kz.nextlesson.data.bilim.Jwt
import kz.nextlesson.data.db.AppDatabase
import kz.nextlesson.data.db.toEntity
import kz.nextlesson.data.db.toLesson
import kz.nextlesson.domain.Lesson
import kz.nextlesson.domain.NextLessonResolver
import kz.nextlesson.sync.SyncScheduler
import kz.nextlesson.widget.SyncStatus
import java.time.LocalDate

/** Синхронизация BilimClass -> локальный кэш (Room). Приложение и виджет читают только кэш. */
class SyncRepository(
    context: Context,
    private val service: BilimClassService = BilimClassService(),
) {
    private val ctx = context.applicationContext
    private val store = TokenStore(ctx)
    private val dao = AppDatabase.get(ctx).lessonDao()
    private var detail: String? = null

    fun hasSession(): Boolean = store.load() != null

    suspend fun lessons(): List<Lesson> = dao.all().map { it.toLesson() }

    /** Загружает текущую и две следующие недели. Ошибка не стирает прежний кэш. */
    suspend fun sync(): SyncStatus {
        SyncPrefs.markSyncing(ctx)
        // Если синхронизация оборвётся (система убила задачу), виджет всё равно перерисуется.
        SyncScheduler.scheduleSyncingExpiry(ctx)
        detail = null
        val status = try {
            doSync()
        } catch (e: CancellationException) {
            SyncPrefs.recordResult(ctx, SyncStatus.NETWORK, "прервано")
            throw e
        } catch (e: Exception) {
            detail = "${e.javaClass.simpleName}: ${e.message?.take(100)}"
            SyncStatus.SERVER
        }
        SyncPrefs.recordResult(ctx, status, detail)
        return status
    }

    private suspend fun doSync(): SyncStatus {
        val session = store.load() ?: return SyncStatus.AUTH
        // TODO(refresh): токен живёт 3 часа. Адрес обновления по refresh_token пока не подтверждён,
        // поэтому после истечения требуется повторный вход.
        if (Jwt.isExpired(session.accessToken, System.currentTimeMillis() / 1000)) return SyncStatus.AUTH
        return try {
            val today = LocalDate.now(NextLessonResolver.ZONE)
            val days = (0L..2L).flatMap { service.fetchWeek(session, today.plusWeeks(it)) }
            val lessons = days.filterNot { it.isHoliday }.flatMap { it.lessons }
            dao.replaceAll(lessons.map { it.toEntity() })
            detail = "дней=${days.size}, выходных=${days.count { it.isHoliday }}, уроков=${lessons.size}"
            SyncStatus.OK
        } catch (e: BilimClassException) {
            detail = "${e.kind}: ${e.message}"
            when (e.kind) {
                BilimClassException.Kind.AUTH_EXPIRED,
                BilimClassException.Kind.FORBIDDEN,
                BilimClassException.Kind.UNSUPPORTED_ROLE -> SyncStatus.AUTH
                BilimClassException.Kind.NETWORK -> SyncStatus.NETWORK
                BilimClassException.Kind.SERVER -> SyncStatus.SERVER
                BilimClassException.Kind.PARSE -> SyncStatus.PARSE
            }
        }
    }

    suspend fun logout() {
        store.clear()
        dao.clear()
        SyncPrefs.reset(ctx)
    }
}
