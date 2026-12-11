package kz.nextlesson.widget

import kz.nextlesson.domain.Lesson
import kz.nextlesson.domain.NextLessonResolver
import kz.nextlesson.domain.SubjectAbbr
import kz.nextlesson.domain.TimedLesson
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

enum class RingKind { TO_END, TO_START, DAY_LABEL }
enum class RowState { PAST, CURRENT, FUTURE }

data class BoardRow(val number: Int, val subject: String, val room: String?, val state: RowState)

/** Данные виджета «День»: крупный урок слева, кольцо-таймер, «Далее» и список уроков дня справа. */
data class DayBoard(
    val room: String?,
    val topLabel: String,
    val subject: String,
    val ringKind: RingKind,
    val ringMs: Long,
    /** Доля прошедшего времени урока (0..1) для дуги кольца. */
    val ringFraction: Float,
    val dayLabel: String?,
    val next: String?,
    val rows: List<BoardRow>,
    val banner: String? = null,
)

sealed interface DayBoardModel {
    data class Board(val board: DayBoard) : DayBoardModel
    data class Msg(val message: WidgetModel.Message) : DayBoardModel
}

object DayBoardBuilder {
    private val WEEKDAYS = listOf("пн", "вт", "ср", "чт", "пт", "сб", "вс")
    private val DM = DateTimeFormatter.ofPattern("dd.MM")
    private fun wd(d: LocalDate) = WEEKDAYS[d.dayOfWeek.value - 1]
    private const val LOOKAHEAD_DAYS = 14L

    fun build(
        hasSession: Boolean,
        lessons: List<Lesson>,
        snap: SyncSnapshot,
        now: LocalDateTime,
    ): DayBoardModel {
        val base = WidgetModelBuilder.build(hasSession, lessons, snap, now)
        if (base is WidgetModel.Message) return DayBoardModel.Msg(base)
        val banner = (base as WidgetModel.LessonCard).banner
        val board = compute(lessons, now)
            ?: return DayBoardModel.Msg(WidgetModel.Message("Уроков нет", "В ближайшие недели занятий не найдено (каникулы?)", null, banner))
        return DayBoardModel.Board(board.copy(banner = banner))
    }

    /** Идёт урок — он крупно, кольцо до конца; перемена — следующий, кольцо до начала; день закончился — первый урок следующего дня. */
    fun compute(lessons: List<Lesson>, now: LocalDateTime): DayBoard? {
        val today = now.toLocalDate()
        val time = now.toLocalTime()
        val todays = NextLessonResolver.activeLessons(lessons, today)
        val current = todays.firstOrNull { !time.isBefore(it.start) && time.isBefore(it.end) }
        val upcoming = todays.firstOrNull { it.start.isAfter(time) }

        fun row(t: TimedLesson, state: RowState) =
            BoardRow(t.lesson.number, SubjectAbbr.short(t.lesson.subject), t.lesson.room, state)
        fun todayRows() = todays.map {
            row(it, when {
                it === current -> RowState.CURRENT
                !it.end.isAfter(time) -> RowState.PAST
                else -> RowState.FUTURE
            })
        }
        fun roomOf(t: TimedLesson) = t.lesson.room?.let { "каб. $it" }

        if (current != null) {
            val total = Duration.between(current.start, current.end).toMillis().coerceAtLeast(1)
            val left = Duration.between(time, current.end).toMillis().coerceIn(0, total)
            return DayBoard(
                room = roomOf(current),
                topLabel = "УРОК ${current.lesson.number}",
                subject = SubjectAbbr.short(current.lesson.subject),
                ringKind = RingKind.TO_END,
                ringMs = left,
                ringFraction = (1f - left.toFloat() / total).coerceIn(0f, 1f),
                dayLabel = null,
                next = upcoming?.let { SubjectAbbr.short(it.lesson.subject) },
                rows = todayRows(),
            )
        }
        if (upcoming != null) {
            return DayBoard(
                room = roomOf(upcoming),
                topLabel = "СКОРО · УРОК ${upcoming.lesson.number}",
                subject = SubjectAbbr.short(upcoming.lesson.subject),
                ringKind = RingKind.TO_START,
                ringMs = Duration.between(time, upcoming.start).toMillis().coerceAtLeast(0),
                ringFraction = 0f,
                dayLabel = null,
                next = todays.firstOrNull { it.start.isAfter(upcoming.start) }?.let { SubjectAbbr.short(it.lesson.subject) },
                rows = todayRows(),
            )
        }
        for (offset in 1..LOOKAHEAD_DAYS) {
            val date = today.plusDays(offset)
            val day = NextLessonResolver.activeLessons(lessons, date)
            val first = day.firstOrNull() ?: continue
            val label = if (offset == 1L) "ЗАВТРА" else wd(date).uppercase() + " " + date.format(DM)
            return DayBoard(
                room = roomOf(first),
                topLabel = "$label · УРОК ${first.lesson.number}",
                subject = SubjectAbbr.short(first.lesson.subject),
                ringKind = RingKind.DAY_LABEL,
                ringMs = 0,
                ringFraction = 0f,
                dayLabel = wd(date),
                next = day.getOrNull(1)?.let { SubjectAbbr.short(it.lesson.subject) },
                rows = day.map { row(it, RowState.FUTURE) },
            )
        }
        return null
    }
}
