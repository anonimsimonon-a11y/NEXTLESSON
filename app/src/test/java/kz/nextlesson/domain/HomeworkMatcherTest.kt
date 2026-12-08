package kz.nextlesson.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate

class HomeworkMatcherTest {
    private val d1 = LocalDate.of(2026, 12, 7)
    private val d2 = LocalDate.of(2026, 12, 8)

    private val mathMon = Lesson(d1, 1, "Алгебра", id = "m1", subjectKey = "math", homework = Homework("№ 1"))
    private val histMon = Lesson(d1, 2, "История", id = "h1", subjectKey = "hist", homework = Homework("§ 3"))
    private val mathTue = Lesson(d2, 1, "Алгебра", id = "m2", prevId = "m1", subjectKey = "math", homework = null)
    private val all = listOf(mathMon, histMon, mathTue)

    @Test fun `on lesson mode returns lessons own homework`() {
        assertEquals(Homework("№ 1"), HomeworkMatcher.homeworkFor(mathMon, all, HomeworkMode.ON_LESSON))
        assertNull(HomeworkMatcher.homeworkFor(mathTue, all, HomeworkMode.ON_LESSON))
    }

    @Test fun `previous mode takes homework from previous lesson of same subject`() {
        assertEquals(Homework("№ 1"), HomeworkMatcher.homeworkFor(mathTue, all, HomeworkMode.FROM_PREVIOUS))
    }

    @Test fun `previous mode never mixes subjects`() {
        val wrong = mathTue.copy(prevId = "h1") // ссылка на историю, предмет другой
        assertNull(HomeworkMatcher.homeworkFor(wrong, all, HomeworkMode.FROM_PREVIOUS))
    }

    @Test fun `previous mode without link or unknown id gives null`() {
        assertNull(HomeworkMatcher.homeworkFor(mathMon, all, HomeworkMode.FROM_PREVIOUS))
        assertNull(HomeworkMatcher.homeworkFor(mathTue.copy(prevId = "zzz"), all, HomeworkMode.FROM_PREVIOUS))
    }
}
