package kz.nextlesson.widget

import kz.nextlesson.domain.HomeworkMatcher
import kz.nextlesson.domain.HomeworkMode
import kz.nextlesson.domain.Lesson
import kz.nextlesson.domain.LessonState
import kz.nextlesson.domain.NextLessonResolver
import kz.nextlesson.domain.TimedLesson
import java.time.Duration
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

enum class SyncStatus { NEVER, OK, NETWORK, AUTH, SERVER, PARSE }

/** Состояние последней синхронизации. [lastSync] — время последней УСПЕШНОЙ синхронизации (Asia/Almaty). */
data class SyncSnapshot(
    val lastSync: LocalDateTime?,
    val status: SyncStatus,
    val syncing: Boolean,
)

/** Всё, что нужно показать на виджете и главном экране. Строится чистой функцией, без Android. */
sealed interface WidgetModel {
    data class LessonCard(
        val label: String,
        val subject: String,
        val time: String,
        val homeworkShort: String,
        val homeworkFull: String,
        val hasHomework: Boolean,
        val footer: String,
        val banner: String?,
        /** Время урока «16:50 – 17:35». */
        val timeRange: String = "",
        /** «Каб. 201»; null, если кабинет не указан. */
        val room: String? = null,
        /** Сколько миллисекунд до начала (или до конца, если урок идёт); null — урок не сегодня. */
        val countdownMs: Long? = null,
        val countdownToEnd: Boolean = false,
        /** Для урока не сегодня: «ср 09.12». */
        val dayChip: String? = null,
    ) : WidgetModel

    data class Message(
        val title: String,
        val text: String,
        val footer: String?,
        val banner: String? = null,
    ) : WidgetModel
}

object WidgetModelBuilder {
    private val HM = DateTimeFormatter.ofPattern("HH:mm")
    private val DM = DateTimeFormatter.ofPattern("dd.MM")
    private val WEEKDAYS = listOf("пн", "вт", "ср", "чт", "пт", "сб", "вс")
    private fun weekdayShort(d: java.time.LocalDate) = WEEKDAYS[d.dayOfWeek.value - 1]
    private val DMHM = DateTimeFormatter.ofPattern("dd.MM HH:mm")
    private val STALE_AFTER: Duration = Duration.ofHours(6)
    private const val SHORT_LIMIT = 200

    fun build(
        hasSession: Boolean,
        lessons: List<Lesson>,
        snap: SyncSnapshot,
        now: LocalDateTime,
        mode: HomeworkMode = HomeworkMode.ON_LESSON,
    ): WidgetModel {
        if (!hasSession) {
            return WidgetModel.Message("Подключите BilimClass", "Откройте NextLesson и войдите в аккаунт", null)
        }
        val footer = footer(snap, now)
        val banner = banner(snap, now)

        if (lessons.isEmpty()) {
            return when {
                snap.syncing -> WidgetModel.Message("Синхронизация…", "Получаю расписание из BilimClass", null)
                snap.status == SyncStatus.AUTH ->
                    WidgetModel.Message("Требуется вход", "Сессия истекла. Откройте NextLesson и войдите снова", footer)
                snap.status == SyncStatus.NETWORK ->
                    WidgetModel.Message("Нет данных", "Нет интернета, расписание ещё не загружено", footer)
                else -> WidgetModel.Message("Нет расписания", "Расписание не получено. Нажмите ↻ или откройте приложение", footer)
            }
        }

        var countdownMs: Long? = null
        var toEnd = false
        var dayChip: String? = null
        val target: Pair<String, TimedLesson> = when (val s = NextLessonResolver.resolveNext(lessons, now)) {
            is LessonState.Current -> {
                countdownMs = Duration.between(now, now.toLocalDate().atTime(s.lesson.end)).toMillis().coerceAtLeast(0)
                toEnd = true
                ("NOW · до " + s.lesson.end.format(HM)) to s.lesson
            }
            is LessonState.Upcoming -> {
                val d = s.lesson.lesson.date
                if (s.today) {
                    countdownMs = Duration.between(now, d.atTime(s.lesson.start)).toMillis().coerceAtLeast(0)
                } else {
                    dayChip = weekdayShort(d) + " " + d.format(DM)
                }
                (if (s.today) "NEXT LESSON" else "NEXT LESSON · " + weekdayShort(d) + " " + d.format(DM)) to s.lesson
            }
            LessonState.NoLessons ->
                return WidgetModel.Message("Уроков нет", "В ближайшие недели занятий не найдено (каникулы?)", footer, banner)
        }
        val (label, timed) = target
        val room = timed.lesson.room?.let { " · Кабинет $it" } ?: ""
        val hw = HomeworkMatcher.homeworkFor(timed.lesson, lessons, mode)
        val full = when {
            hw == null -> "ДЗ не задано"
            hw.text.isNotBlank() -> hw.text
            else -> "Задание во вложении (откройте BilimClass)"
        }
        val oneLine = full.replace(Regex("\\s*\\n\\s*"), "; ")
        val short = if (oneLine.length > SHORT_LIMIT) oneLine.take(SHORT_LIMIT - 1).trimEnd() + "…" else oneLine

        return WidgetModel.LessonCard(
            label = label,
            subject = timed.lesson.subject,
            time = "${timed.start.format(HM)}–${timed.end.format(HM)}$room",
            homeworkShort = short,
            homeworkFull = full,
            hasHomework = hw != null,
            footer = footer,
            banner = banner,
            timeRange = "${timed.start.format(HM)} – ${timed.end.format(HM)}",
            room = timed.lesson.room?.let { "Каб. $it" },
            countdownMs = countdownMs,
            countdownToEnd = toEnd,
            dayChip = dayChip,
        )
    }

    internal fun footer(snap: SyncSnapshot, now: LocalDateTime): String {
        val t = snap.lastSync ?: return "Ещё не обновлялось"
        return if (t.toLocalDate() == now.toLocalDate()) "Обновлено ${t.format(HM)}" else "Обновлено ${t.format(DMHM)}"
    }

    internal fun banner(snap: SyncSnapshot, now: LocalDateTime): String? {
        if (snap.syncing) return "Синхронизация…"
        return when (snap.status) {
            SyncStatus.NETWORK -> "Нет интернета, показаны сохранённые данные"
            SyncStatus.AUTH -> "Требуется вход: откройте NextLesson"
            SyncStatus.SERVER -> "Ошибка сервера, показаны сохранённые данные"
            SyncStatus.PARSE -> "Формат данных BilimClass изменился"
            SyncStatus.OK, SyncStatus.NEVER -> {
                val t = snap.lastSync
                if (t != null && Duration.between(t, now) > STALE_AFTER) "Расписание устарело" else null
            }
        }
    }
}
