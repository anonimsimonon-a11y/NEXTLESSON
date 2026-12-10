package kz.nextlesson.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

class NextLessonResolverTest {

    // Понедельник
    private val monday = LocalDate.of(2026, 12, 7)
    private val tuesday = monday.plusDays(1)

    private fun day(date: LocalDate, count: Int) =
        (1..count).map { Lesson(date = date, number = it, subject = "Предмет $it") }

    private fun at(h: Int, m: Int, date: LocalDate = monday) =
        LocalDateTime.of(date, LocalTime.of(h, m))

    private fun numberOf(state: LessonState): Int = when (state) {
        is LessonState.Current -> state.lesson.lesson.number
        is LessonState.Upcoming -> state.lesson.lesson.number
        LessonState.NoLessons -> -1
    }

    // --- примеры из задания ---

    @Test fun `13_30 shows first lesson as upcoming`() {
        val s = NextLessonResolver.resolve(day(monday, 7), at(13, 30))
        assertTrue(s is LessonState.Upcoming)
        assertEquals(1, numberOf(s))
    }

    @Test fun `14_20 shows first lesson as current`() {
        val s = NextLessonResolver.resolve(day(monday, 7), at(14, 20))
        assertTrue(s is LessonState.Current)
        assertEquals(1, numberOf(s))
    }

    @Test fun `14_47 break shows second lesson`() {
        val s = NextLessonResolver.resolve(day(monday, 7), at(14, 47))
        assertTrue(s is LessonState.Upcoming)
        assertEquals(2, numberOf(s))
    }

    @Test fun `15_40 shows third lesson`() {
        val s = NextLessonResolver.resolve(day(monday, 7), at(15, 40))
        assertEquals(3, numberOf(s))
        assertTrue(s is LessonState.Upcoming)
    }

    @Test fun `16_40 shows fourth lesson`() {
        val s = NextLessonResolver.resolve(day(monday, 7), at(16, 40))
        assertEquals(4, numberOf(s))
        assertTrue(s is LessonState.Upcoming)
    }

    @Test fun `19_16 shows seventh lesson when it exists`() {
        val s = NextLessonResolver.resolve(day(monday, 7), at(19, 16))
        assertEquals(7, numberOf(s))
        assertTrue(s is LessonState.Upcoming)
    }

    @Test fun `19_16 with six lessons never shows seventh`() {
        val lessons = day(monday, 6) + day(tuesday, 7)
        val s = NextLessonResolver.resolve(lessons, at(19, 16))
        assertTrue(s is LessonState.Upcoming)
        s as LessonState.Upcoming
        assertEquals(false, s.today)
        assertEquals(tuesday, s.lesson.lesson.date)
        assertEquals(1, s.lesson.lesson.number)
    }

    @Test fun `01_55 after midnight shows first lesson of the new day not yesterday`() {
        val lessons = day(monday, 7) + day(tuesday, 7)
        val s = NextLessonResolver.resolve(lessons, at(1, 55, tuesday))
        assertTrue(s is LessonState.Upcoming)
        s as LessonState.Upcoming
        assertTrue(s.today)
        assertEquals(tuesday, s.lesson.lesson.date)
        assertEquals(1, numberOf(s))
    }

    @Test fun `school zone is GMT plus 5`() {
        assertEquals(5 * 3600, NextLessonResolver.ZONE.rules.getOffset(java.time.Instant.parse("2026-12-09T00:00:00Z")).totalSeconds)
        assertEquals(5 * 3600, NextLessonResolver.ZONE.rules.getOffset(java.time.Instant.parse("2026-07-09T00:00:00Z")).totalSeconds)
    }

    @Test fun `resolveNext skips the current lesson`() {
        val s = NextLessonResolver.resolveNext(day(monday, 7), at(14, 20))
        assertTrue(s is LessonState.Upcoming)
        assertEquals(2, numberOf(s))
        assertTrue((s as LessonState.Upcoming).today)
    }

    @Test fun `resolveNext at exact lesson start skips that lesson`() {
        assertEquals(3, numberOf(NextLessonResolver.resolveNext(day(monday, 7), at(14, 50))))
    }

    @Test fun `resolveNext during the last lesson gives next school day`() {
        val s = NextLessonResolver.resolveNext(day(monday, 7) + day(tuesday, 7), at(19, 30))
        assertTrue(s is LessonState.Upcoming)
        s as LessonState.Upcoming
        assertTrue(!s.today)
        assertEquals(tuesday, s.lesson.lesson.date)
        assertEquals(1, numberOf(s))
    }

    @Test fun `resolveNext on a break and before the day`() {
        assertEquals(2, numberOf(NextLessonResolver.resolveNext(day(monday, 7), at(14, 47))))
        assertEquals(1, numberOf(NextLessonResolver.resolveNext(day(monday, 7), at(13, 30))))
    }

    @Test fun `after 19_55 shows next school day`() {
        val lessons = day(monday, 7) + day(tuesday, 6)
        val s = NextLessonResolver.resolve(lessons, at(19, 56))
        s as LessonState.Upcoming
        assertEquals(false, s.today)
        assertEquals(tuesday, s.lesson.lesson.date)
    }

    // --- границы ---

    @Test fun `exact lesson start is current`() {
        val s = NextLessonResolver.resolve(day(monday, 7), at(14, 50))
        assertTrue(s is LessonState.Current)
        assertEquals(2, numberOf(s))
    }

    @Test fun `exact lesson end is not current`() {
        val s = NextLessonResolver.resolve(day(monday, 7), at(14, 45))
        assertTrue(s is LessonState.Upcoming)
        assertEquals(2, numberOf(s))
    }

    // --- выходные, отмена, пустое расписание ---

    @Test fun `weekend shows nearest day with lessons`() {
        val saturday = LocalDate.of(2026, 12, 12)
        val nextMonday = LocalDate.of(2026, 12, 14)
        val s = NextLessonResolver.resolve(day(nextMonday, 5), at(12, 0, saturday))
        s as LessonState.Upcoming
        assertEquals(false, s.today)
        assertEquals(nextMonday, s.lesson.lesson.date)
    }

    @Test fun `cancelled lesson is skipped`() {
        val lessons = day(monday, 4).map { if (it.number == 2) it.copy(cancelled = true) else it }
        val s = NextLessonResolver.resolve(lessons, at(14, 47))
        assertEquals(3, numberOf(s))
    }

    @Test fun `cancelled current lesson is not current`() {
        val lessons = day(monday, 3).map { if (it.number == 1) it.copy(cancelled = true) else it }
        val s = NextLessonResolver.resolve(lessons, at(14, 20))
        assertTrue(s is LessonState.Upcoming)
        assertEquals(2, numberOf(s))
    }

    @Test fun `empty schedule gives NoLessons`() {
        assertEquals(LessonState.NoLessons, NextLessonResolver.resolve(emptyList(), at(15, 0)))
    }

    @Test fun `lessons beyond lookahead are not found`() {
        val far = monday.plusDays(40)
        assertEquals(LessonState.NoLessons, NextLessonResolver.resolve(day(far, 3), at(15, 0)))
    }

    // --- приоритет данных BilimClass над шаблоном ---

    @Test fun `bilimclass times override fallback`() {
        val lesson = Lesson(
            date = monday, number = 1, subject = "Алгебра",
            start = LocalTime.of(14, 5), end = LocalTime.of(14, 50),
        )
        val timed = NextLessonResolver.timed(lesson)!!
        assertEquals(LocalTime.of(14, 5), timed.start)
        assertEquals(LocalTime.of(14, 50), timed.end)
    }

    @Test fun `fallback is used when times are missing`() {
        val timed = NextLessonResolver.timed(Lesson(monday, 6, "История"))!!
        assertEquals(LocalTime.of(18, 30), timed.start)
        assertEquals(LocalTime.of(19, 15), timed.end)
    }

    @Test fun `unknown lesson number without times is ignored`() {
        assertNull(NextLessonResolver.timed(Lesson(monday, 9, "Что-то")))
    }

    @Test fun `invalid time range is ignored`() {
        val bad = Lesson(
            monday, 1, "Ошибка",
            start = LocalTime.of(15, 0), end = LocalTime.of(14, 0),
        )
        assertNull(NextLessonResolver.timed(bad))
    }

    @Test fun `unsorted input is handled`() {
        val s = NextLessonResolver.resolve(day(monday, 5).reversed(), at(15, 40))
        assertEquals(3, numberOf(s))
    }

    // --- резервный шаблон ---

    @Test fun `fallback bells match the specified second shift`() {
        val expected = listOf(
            1 to ("14:00" to "14:45"), 2 to ("14:50" to "15:35"),
            3 to ("15:50" to "16:35"), 4 to ("16:50" to "17:35"),
            5 to ("17:40" to "18:25"), 6 to ("18:30" to "19:15"),
            7 to ("19:20" to "19:55"),
        )
        for ((n, times) in expected) {
            val b = SecondShiftBells.forNumber(n)!!
            assertEquals("start $n", LocalTime.parse(times.first), b.first)
            assertEquals("end $n", LocalTime.parse(times.second), b.second)
        }
        assertNull(SecondShiftBells.forNumber(8))
    }
}
