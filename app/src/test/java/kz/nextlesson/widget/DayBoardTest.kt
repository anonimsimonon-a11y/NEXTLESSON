package kz.nextlesson.widget

import kz.nextlesson.domain.Lesson
import kz.nextlesson.domain.SubjectAbbr
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

class DayBoardTest {
    private val monday = LocalDate.of(2026, 12, 7)
    private val tuesday = monday.plusDays(1)

    private fun day(date: LocalDate, count: Int) =
        (1..count).map { Lesson(date = date, number = it, subject = "Предмет $it") }

    private fun at(h: Int, m: Int, date: LocalDate = monday) = LocalDateTime.of(date, LocalTime.of(h, m))

    @Test fun `during a lesson it is shown big with ring to its end`() {
        val b = DayBoardBuilder.compute(day(monday, 7), at(14, 20))!!
        assertEquals("УРОК 1", b.topLabel)
        assertEquals(SubjectAbbr.short("Предмет 1"), b.subject)
        assertEquals(RingKind.TO_END, b.ringKind)
        assertEquals(25 * 60_000L, b.ringMs)
        assertEquals(20f / 45f, b.ringFraction, 0.001f)
        assertEquals(SubjectAbbr.short("Предмет 2"), b.next)
        assertEquals(RowState.CURRENT, b.rows[0].state)
        assertTrue(b.rows.drop(1).all { it.state == RowState.FUTURE })
    }

    @Test fun `on a break the next lesson is shown with ring to its start and past lessons are dim`() {
        val b = DayBoardBuilder.compute(day(monday, 7), at(15, 40))!!
        assertEquals("СКОРО · УРОК 3", b.topLabel)
        assertEquals(RingKind.TO_START, b.ringKind)
        assertEquals(10 * 60_000L, b.ringMs)
        assertEquals(listOf(RowState.PAST, RowState.PAST), b.rows.take(2).map { it.state })
        assertEquals(RowState.FUTURE, b.rows[2].state)
        assertEquals(SubjectAbbr.short("Предмет 4"), b.next)
    }

    @Test fun `last lesson has no next one`() {
        val b = DayBoardBuilder.compute(day(monday, 7), at(19, 30))!!
        assertEquals("УРОК 7", b.topLabel)
        assertNull(b.next)
    }

    @Test fun `after the last lesson the next school day is shown`() {
        val b = DayBoardBuilder.compute(day(monday, 7) + day(tuesday, 7), at(20, 0))!!
        assertEquals("ЗАВТРА · УРОК 1", b.topLabel)
        assertEquals(RingKind.DAY_LABEL, b.ringKind)
        assertEquals("вт", b.dayLabel)
        assertEquals(7, b.rows.size)
        assertTrue(b.rows.all { it.state == RowState.FUTURE })
    }

    @Test fun `cancelled lessons are not listed`() {
        val l = day(monday, 3).toMutableList()
        l[1] = l[1].copy(cancelled = true)
        val b = DayBoardBuilder.compute(l, at(13, 0))!!
        assertEquals(listOf(1, 3), b.rows.map { it.number })
    }

    @Test fun `no lessons gives null`() {
        assertNull(DayBoardBuilder.compute(emptyList(), at(13, 0)))
        assertNotNull(DayBoardBuilder.compute(day(monday, 1), at(13, 0)))
    }

    @Test fun `abbreviations`() {
        assertEquals("Матем.", SubjectAbbr.short("Математика"))
        assertEquals("Рус.яз", SubjectAbbr.short("Русский язык"))
        assertEquals("Лит-ра", SubjectAbbr.short("Литература"))
        assertEquals("Гориз.", SubjectAbbr.short("Горизонты"))
        assertEquals("Физ-ра", SubjectAbbr.short("Физическая культура"))
        assertEquals("Химия", SubjectAbbr.short("Химия"))
        assertEquals("Рус.лит", SubjectAbbr.short("Русская литература"))
        assertEquals("Анг.яз", SubjectAbbr.short("Английский язык"))
    }
}

class FitSubjectTest {
    @Test fun `short subject stays on one line and large`() {
        val (fs, lines) = fitSubject("Химия", 130f, 30f)
        assertEquals(1, lines)
        assertEquals(30f, fs, 0.01f)
    }

    @Test fun `long subject wraps to two lines and every word fits`() {
        val (fs, lines) = fitSubject("Физическая культура", 130f, 30f)
        assertEquals(2, lines)
        assertTrue("longest word must fit the width", 0.62f * fs * "Физическая".length <= 130f + 0.5f)
        assertTrue("whole text must fit in two lines", 0.62f * fs * "Физическая культура".length <= 130f * 2f)
    }

    @Test fun `tiny width never gives a font below 12`() {
        val (fs, _) = fitSubject("Информатика и ИКТ", 40f, 30f)
        assertTrue(fs >= 12f)
    }
}
