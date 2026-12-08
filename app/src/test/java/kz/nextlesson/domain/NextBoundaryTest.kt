package kz.nextlesson.domain

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

class NextBoundaryTest {
    private val mon = LocalDate.of(2026, 12, 7)
    private val lessons = (1..3).map { Lesson(mon, it, "П$it") }
    private fun at(h: Int, m: Int) = LocalDateTime.of(mon, LocalTime.of(h, m))

    @Test fun `before first lesson the boundary is its start`() =
        assertEquals(at(14, 0), NextBoundary.after(lessons, at(13, 0)))

    @Test fun `during a lesson the boundary is its end`() =
        assertEquals(at(14, 45), NextBoundary.after(lessons, at(14, 20)))

    @Test fun `during a break the boundary is next start`() =
        assertEquals(at(14, 50), NextBoundary.after(lessons, at(14, 47)))

    @Test fun `after last lesson the boundary is midnight`() =
        assertEquals(mon.plusDays(1).atStartOfDay(), NextBoundary.after(lessons, at(20, 0)))

    @Test fun `no lessons gives midnight`() =
        assertEquals(mon.plusDays(1).atStartOfDay(), NextBoundary.after(emptyList(), at(10, 0)))
}
