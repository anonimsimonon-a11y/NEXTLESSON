package kz.nextlesson.domain

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZonedDateTime

object NextLessonResolver {
    /**
     * Школьное время: GMT+5 (Казахстан, без перехода на летнее время).
     * Фиксированное смещение не зависит от базы часовых поясов телефона и от выбранного там пояса.
     */
    val ZONE: ZoneId = java.time.ZoneOffset.ofHours(5)

    /** Сколько дней вперёд искать ближайший учебный день. */
    private const val LOOKAHEAD_DAYS = 14L

    fun nowAlmaty(): LocalDateTime = ZonedDateTime.now(ZONE).toLocalDateTime()

    /**
     * Время урока: данные BilimClass имеют приоритет, иначе резервный шаблон.
     * Если времени нет нигде или оно некорректно — урок пропускается (null).
     */
    fun timed(lesson: Lesson): TimedLesson? {
        val fallback = SecondShiftBells.forNumber(lesson.number)
        val start = lesson.start ?: fallback?.first ?: return null
        val end = lesson.end ?: fallback?.second ?: return null
        if (!end.isAfter(start)) return null
        return TimedLesson(lesson, start, end)
    }

    /** Активные (не отменённые) уроки дня, по времени начала. */
    internal fun activeLessons(lessons: List<Lesson>, date: LocalDate): List<TimedLesson> =
        lessons.asSequence()
            .filter { it.date == date && !it.cancelled }
            .mapNotNull { timed(it) }
            .sortedBy { it.start }
            .toList()

    /**
     * Правила (для виджета): идущий урок НЕ показываем — всегда ближайший урок, который ещё не начался.
     * 1. Сегодня есть урок, который ещё не начался (в т.ч. на перемене и до начала занятий) — он.
     * 2. Иначе первый урок ближайшего учебного дня.
     * Отменённые и несуществующие уроки (например, 7-й при шести) не учитываются.
     */
    fun resolveNext(lessons: List<Lesson>, now: LocalDateTime): LessonState {
        val today = now.toLocalDate()
        val time = now.toLocalTime()

        activeLessons(lessons, today).firstOrNull { it.start.isAfter(time) }
            ?.let { return LessonState.Upcoming(it, today = true) }

        for (offset in 1..LOOKAHEAD_DAYS) {
            val first = activeLessons(lessons, today.plusDays(offset)).firstOrNull()
            if (first != null) return LessonState.Upcoming(first, today = false)
        }
        return LessonState.NoLessons
    }

    /**
     * Правила с показом идущего урока:
     * 1. Идёт урок — он. 2. Иначе как [resolveNext].
     */
    fun resolve(lessons: List<Lesson>, now: LocalDateTime): LessonState {
        val time = now.toLocalTime()
        activeLessons(lessons, now.toLocalDate())
            .firstOrNull { !time.isBefore(it.start) && time.isBefore(it.end) }
            ?.let { return LessonState.Current(it) }
        return resolveNext(lessons, now)
    }
}
