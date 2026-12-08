package kz.nextlesson.data.bilim

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime

/**
 * Фикстуры СИНТЕТИЧЕСКИЕ: построены по структуре реального ответа BilimClass (диагностика 2026-12-08),
 * значения придуманы. Реальные данные пользователя в репозиторий не попадают.
 */
class ScheduleParserTest {

    private fun lesson(
        subject: String,
        start: String,
        end: String,
        uuid: String,
        prev: String = "",
        hwStatus: String = "empty",
        hwBody: String = "",
        status: String = "published",
        hasFiles: Boolean = false,
    ) = """
        {
          "scheduleId": "$uuid", "scheduleUuid": "$uuid", "prevScheduleUuid": "$prev",
          "type": "regular", "lessonFormat": "offline",
          "subject": {"subjectId": 1, "subjectType": "default", "label": "$subject", "additional": "x", "uuid": "subj-$subject"},
          "theme": {"label": "Тема урока"},
          "lesson": {"status": "created", "count": 1, "score": null},
          "homework": {"type": "simple", "body": "$hwBody", "status": "$hwStatus", "files": [], "books": [],
                       "hasBooks": false, "hasFiles": $hasFiles},
          "teacher": "Иванов И.", "isVisible": true, "status": "$status",
          "cabinet": {"id": null, "name": null, "number": null},
          "time": {"label": "$start - $end", "timeStart": "$start", "timeEnd": "$end"}
        }
    """.trimIndent()

    private fun week(vararg days: String) =
        """{"data":{"days":[${days.joinToString(",")}],"weeks":{"next":"15.12.2026","prev":"01.12.2026"}}}"""

    private fun day(date: String, holiday: Boolean, vararg lessons: String) =
        """{"date": 1, "dateFormat": "$date", "isHoliday": $holiday, "schedule": [${lessons.joinToString(",")}]}"""

    @Test fun `parses date, times and subject`() {
        val body = week(
            day("08.12.2026", false, lesson("Алгебра", "14:00", "14:45", "a1")),
        )
        val days = ScheduleParser.parse(body)
        assertEquals(1, days.size)
        assertEquals(LocalDate.of(2026, 12, 8), days[0].date)
        val l = days[0].lessons.single()
        assertEquals("Алгебра", l.subject)
        assertEquals(LocalTime.of(14, 0), l.start)
        assertEquals(LocalTime.of(14, 45), l.end)
        assertEquals(1, l.number)
        assertEquals("a1", l.id)
        assertEquals("subj-Алгебра", l.subjectKey)
    }

    @Test fun `lesson number follows bell times and unsorted input is sorted`() {
        val body = week(
            day(
                "08.12.2026", false,
                lesson("История", "15:50", "16:35", "h"),
                lesson("Алгебра", "14:00", "14:45", "a"),
                lesson("Физика", "19:20", "19:55", "f"),
            ),
        )
        val ls = ScheduleParser.parse(body)[0].lessons
        assertEquals(listOf("Алгебра", "История", "Физика"), ls.map { it.subject })
        assertEquals(listOf(1, 3, 7), ls.map { it.number })
    }

    @Test fun `empty schedule array and holiday are parsed`() {
        val body = week(
            """{"date": 1, "dateFormat": "29.12.2026", "isHoliday": false, "schedule": []}""",
            day("25.12.2026", true),
        )
        val days = ScheduleParser.parse(body)
        assertEquals(2, days.size)
        assertTrue(days[0].lessons.isEmpty())
        assertTrue(days[1].isHoliday)
    }

    @Test fun `empty homework status gives null`() {
        val days = ScheduleParser.parse(
            week(day("08.12.2026", false, lesson("Алгебра", "14:00", "14:45", "a", hwStatus = "empty"))),
        )
        assertNull(days[0].lessons[0].homework)
    }

    @Test fun `created homework text is cleaned from html`() {
        val days = ScheduleParser.parse(
            week(
                day(
                    "08.12.2026", false,
                    lesson("Алгебра", "14:00", "14:45", "a", hwStatus = "created", hwBody = "<p>§ 15</p><p>№ 245&nbsp;&amp; 247</p>"),
                ),
            ),
        )
        val hw = days[0].lessons[0].homework
        assertNotNull(hw)
        assertEquals("§ 15\n№ 245 & 247", hw!!.text)
    }

    @Test fun `homework with files only is kept`() {
        val days = ScheduleParser.parse(
            week(day("08.12.2026", false, lesson("Алгебра", "14:00", "14:45", "a", hwStatus = "created", hasFiles = true))),
        )
        val hw = days[0].lessons[0].homework
        assertNotNull(hw)
        assertTrue(hw!!.hasFiles)
    }

    @Test fun `room is null when cabinet fields are null`() {
        val days = ScheduleParser.parse(week(day("08.12.2026", false, lesson("Алгебра", "14:00", "14:45", "a"))))
        assertNull(days[0].lessons[0].room)
    }

    @Test fun `cancelled status is detected (assumption)`() {
        val days = ScheduleParser.parse(
            week(day("08.12.2026", false, lesson("Алгебра", "14:00", "14:45", "a", status = "cancelled"))),
        )
        assertTrue(days[0].lessons[0].cancelled)
        val normal = ScheduleParser.parse(
            week(day("08.12.2026", false, lesson("Алгебра", "14:00", "14:45", "a", status = "complete"))),
        )
        assertFalse(normal[0].lessons[0].cancelled)
    }

    @Test(expected = ScheduleParseException::class)
    fun `missing days fails loudly`() {
        ScheduleParser.parse("""{"data":{}}""")
    }

    @Test(expected = ScheduleParseException::class)
    fun `not json fails loudly`() {
        ScheduleParser.parse("<html>blocked</html>")
    }

    @Test fun `time without leading zero is parsed`() {
        assertEquals(LocalTime.of(9, 5), ScheduleParser.parseTime("9:05"))
        assertNull(ScheduleParser.parseTime("abc"))
    }
}
