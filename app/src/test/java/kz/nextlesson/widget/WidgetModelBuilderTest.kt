package kz.nextlesson.widget

import kz.nextlesson.domain.Homework
import kz.nextlesson.domain.Lesson
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

class WidgetModelBuilderTest {
    private val mon = LocalDate.of(2026, 12, 7)
    private val tue = mon.plusDays(1)

    private fun at(h: Int, m: Int, d: LocalDate = mon) = LocalDateTime.of(d, LocalTime.of(h, m))
    private val okSnap = SyncSnapshot(LocalDateTime.of(mon, LocalTime.of(12, 30)), SyncStatus.OK, false)

    private fun math(hw: Homework? = Homework("§ 15, № 245–247")) =
        Lesson(mon, 1, "Математика", id = "m", subjectKey = "math", homework = hw)

    private fun card(m: WidgetModel) = m as WidgetModel.LessonCard
    private fun msg(m: WidgetModel) = m as WidgetModel.Message

    @Test fun `success shows subject time homework and update time`() {
        val c = card(WidgetModelBuilder.build(true, listOf(math()), okSnap, at(13, 30)))
        assertEquals("NEXT LESSON", c.label)
        assertEquals("Математика", c.subject)
        assertEquals("14:00–14:45", c.time)
        assertEquals("§ 15, № 245–247", c.homeworkShort)
        assertEquals("Обновлено 12:30", c.footer)
        assertNull(c.banner)
    }

    @Test fun `during a lesson the next lesson is shown, not the current one`() {
        val hist = Lesson(mon, 2, "История", id = "h", subjectKey = "hist", homework = null)
        val c = card(WidgetModelBuilder.build(true, listOf(math(), hist), okSnap, at(14, 20)))
        assertEquals("NEXT LESSON", c.label)
        assertEquals("История", c.subject)
        assertEquals(30 * 60_000L, c.countdownMs)
        assertTrue(!c.countdownToEnd)
    }

    @Test fun `during the last lesson of the day the next school day is shown`() {
        val next = Lesson(tue, 1, "Физика", id = "f", subjectKey = "phys")
        val c = card(WidgetModelBuilder.build(true, listOf(math(), next), okSnap, at(14, 20)))
        assertEquals("NEXT LESSON · вт 08.12", c.label)
        assertEquals("Физика", c.subject)
    }

    @Test fun `no homework says ДЗ не задано`() {
        val c = card(WidgetModelBuilder.build(true, listOf(math(hw = null)), okSnap, at(13, 30)))
        assertEquals("ДЗ не задано", c.homeworkShort)
        assertTrue(!c.hasHomework)
    }

    @Test fun `homework of another subject is never shown`() {
        val hist = Lesson(mon, 2, "История", id = "h", subjectKey = "hist", homework = null)
        val lessons = listOf(math(), hist)
        val c = card(WidgetModelBuilder.build(true, lessons, okSnap, at(14, 47)))
        assertEquals("История", c.subject)
        assertEquals("ДЗ не задано", c.homeworkShort)
    }

    @Test fun `after last lesson shows next school day with date`() {
        val next = Lesson(tue, 1, "Физика", id = "f", subjectKey = "phys")
        val c = card(WidgetModelBuilder.build(true, listOf(math(), next), okSnap, at(20, 0)))
        assertEquals("NEXT LESSON · вт 08.12", c.label)
        assertEquals("Физика", c.subject)
    }

    @Test fun `offline keeps data and shows banner`() {
        val snap = okSnap.copy(status = SyncStatus.NETWORK)
        val c = card(WidgetModelBuilder.build(true, listOf(math()), snap, at(13, 30)))
        assertEquals("Математика", c.subject)
        assertTrue(c.banner!!.contains("Нет интернета"))
        assertEquals("Обновлено 12:30", c.footer)
    }

    @Test fun `auth error shows banner but keeps data`() {
        val snap = okSnap.copy(status = SyncStatus.AUTH)
        val c = card(WidgetModelBuilder.build(true, listOf(math()), snap, at(13, 30)))
        assertTrue(c.banner!!.contains("вход"))
    }

    @Test fun `syncing banner wins`() {
        val snap = okSnap.copy(syncing = true, status = SyncStatus.NETWORK)
        val c = card(WidgetModelBuilder.build(true, listOf(math()), snap, at(13, 30)))
        assertEquals("Синхронизация…", c.banner)
    }

    @Test fun `stale schedule is flagged after six hours`() {
        val evening = Lesson(mon, 7, "Физика", id = "f", subjectKey = "phys")
        val c = card(WidgetModelBuilder.build(true, listOf(math(), evening), okSnap, at(19, 0)))
        assertEquals("Расписание устарело", c.banner)
        val fresh = card(WidgetModelBuilder.build(true, listOf(math(), evening), okSnap, at(15, 0)))
        assertNull(fresh.banner)
    }

    @Test fun `no session asks to connect`() {
        val m = msg(WidgetModelBuilder.build(false, emptyList(), SyncSnapshot(null, SyncStatus.NEVER, false), at(13, 0)))
        assertEquals("Подключите BilimClass", m.title)
    }

    @Test fun `empty cache states`() {
        val never = SyncSnapshot(null, SyncStatus.NEVER, false)
        assertEquals("Нет расписания", msg(WidgetModelBuilder.build(true, emptyList(), never, at(13, 0))).title)
        assertEquals("Синхронизация…", msg(WidgetModelBuilder.build(true, emptyList(), never.copy(syncing = true), at(13, 0))).title)
        assertEquals("Требуется вход", msg(WidgetModelBuilder.build(true, emptyList(), never.copy(status = SyncStatus.AUTH), at(13, 0))).title)
        assertEquals("Нет данных", msg(WidgetModelBuilder.build(true, emptyList(), never.copy(status = SyncStatus.NETWORK), at(13, 0))).title)
    }

    @Test fun `lessons far in the past give no lessons message`() {
        val old = Lesson(LocalDate.of(2026, 1, 12), 1, "Алгебра")
        val m = msg(WidgetModelBuilder.build(true, listOf(old), okSnap, at(13, 0)))
        assertEquals("Уроков нет", m.title)
    }

    @Test fun `long homework is shortened for the widget but kept in full`() {
        val long = "а".repeat(500)
        val c = card(WidgetModelBuilder.build(true, listOf(math(Homework(long))), okSnap, at(13, 30)))
        assertTrue(c.homeworkShort.length <= 200)
        assertTrue(c.homeworkShort.endsWith("…"))
        assertEquals(long, c.homeworkFull)
    }

    @Test fun `multiline homework is joined for the widget`() {
        val c = card(WidgetModelBuilder.build(true, listOf(math(Homework("§ 15\n№ 245"))), okSnap, at(13, 30)))
        assertEquals("§ 15; № 245", c.homeworkShort)
    }

    @Test fun `files only homework is explained`() {
        val c = card(WidgetModelBuilder.build(true, listOf(math(Homework("", hasFiles = true))), okSnap, at(13, 30)))
        assertTrue(c.homeworkShort.contains("вложени"))
    }
}
