package kz.nextlesson.domain

import java.time.LocalDateTime

/** Ближайший момент, когда содержимое виджета должно измениться без сети: начало/конец урока или полночь. */
object NextBoundary {
    fun after(lessons: List<Lesson>, now: LocalDateTime): LocalDateTime {
        val today = now.toLocalDate()
        val midnight = today.plusDays(1).atStartOfDay()
        val candidates = lessons.asSequence()
            .filter { it.date == today && !it.cancelled }
            .mapNotNull { NextLessonResolver.timed(it) }
            .flatMap { sequenceOf(today.atTime(it.start), today.atTime(it.end)) }
            .filter { it.isAfter(now) }
        return (candidates + midnight).min()
    }
}
