package kz.nextlesson.domain

/** Откуда брать ДЗ для урока. */
enum class HomeworkMode {
    /** ДЗ, привязанное к самому уроку в BilimClass (поле homework этого урока). */
    ON_LESSON,

    /** ДЗ, заданное на предыдущем уроке этого предмета (по prevScheduleUuid). */
    FROM_PREVIOUS,
}

object HomeworkMatcher {
    /**
     * Домашнее задание для [lesson]. Всегда относится к тому же предмету:
     * для FROM_PREVIOUS предыдущий урок должен иметь тот же subjectKey.
     */
    fun homeworkFor(lesson: Lesson, all: List<Lesson>, mode: HomeworkMode): Homework? = when (mode) {
        HomeworkMode.ON_LESSON -> lesson.homework
        HomeworkMode.FROM_PREVIOUS -> {
            val prevId = lesson.prevId
            val prev = if (prevId == null) null else all.firstOrNull { it.id == prevId }
            if (prev != null && prev.subjectKey == lesson.subjectKey) prev.homework else null
        }
    }
}
