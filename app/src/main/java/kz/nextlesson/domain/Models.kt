package kz.nextlesson.domain

import java.time.LocalDate
import java.time.LocalTime

/** Домашнее задание к конкретному уроку. */
data class Homework(
    val text: String,
    val links: List<String> = emptyList(),
    val hasFiles: Boolean = false,
    val hasBooks: Boolean = false,
)

/**
 * Урок из расписания.
 * [start]/[end] — время из BilimClass; если null, берётся резервный шаблон по [number].
 */
data class Lesson(
    val date: LocalDate,
    val number: Int,
    val subject: String,
    val room: String? = null,
    val start: LocalTime? = null,
    val end: LocalTime? = null,
    val cancelled: Boolean = false,
    val homework: Homework? = null,
    /** Идентификатор урока в BilimClass (scheduleUuid) и ссылка на предыдущий урок этого предмета. */
    val id: String? = null,
    val prevId: String? = null,
    val subjectKey: String? = null,
    val teacher: String? = null,
    val theme: String? = null,
    /** regular / sor / soch. */
    val type: String? = null,
)

/** Урок с окончательно определённым временем. */
data class TimedLesson(
    val lesson: Lesson,
    val start: LocalTime,
    val end: LocalTime,
)

sealed interface LessonState {
    /** Урок идёт прямо сейчас. */
    data class Current(val lesson: TimedLesson) : LessonState

    /** Ближайший будущий урок. [today] = false, если он в один из следующих дней. */
    data class Upcoming(val lesson: TimedLesson, val today: Boolean) : LessonState

    /** В доступном расписании больше нет уроков. */
    data object NoLessons : LessonState
}
