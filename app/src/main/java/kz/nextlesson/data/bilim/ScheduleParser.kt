package kz.nextlesson.data.bilim

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.longOrNull
import kz.nextlesson.domain.Homework
import kz.nextlesson.domain.Lesson
import kz.nextlesson.domain.SecondShiftBells
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter

data class DaySchedule(
    val date: LocalDate,
    val isHoliday: Boolean,
    val lessons: List<Lesson>,
)

class ScheduleParseException(message: String) : Exception(message)

internal fun JsonElement?.text(): String? {
    val p = this as? JsonPrimitive ?: return null
    return if (p is JsonNull) null else p.content
}

internal fun JsonElement?.bool(): Boolean? = (this as? JsonPrimitive)?.takeIf { it !is JsonNull }?.booleanOrNull
internal fun JsonElement?.long(): Long? = (this as? JsonPrimitive)?.takeIf { it !is JsonNull }?.longOrNull
internal fun JsonElement?.obj(): JsonObject? = this as? JsonObject
internal fun JsonElement?.arr(): JsonArray? = this as? JsonArray

/**
 * Разбор ответа GET /api/v4/os/clientoffice/schedule.
 * Поля и их формат подтверждены реальными ответами BilimClass (диагностика 2026-12-08):
 * data.days[] { dateFormat "дд.мм.гггг", isHoliday, schedule[] }, у урока: subject.label,
 * time.timeStart/timeEnd "ЧЧ:мм", cabinet, teacher, theme.label, status, homework, scheduleUuid, prevScheduleUuid.
 */
object ScheduleParser {
    private val DATE = DateTimeFormatter.ofPattern("dd.MM.yyyy")

    fun parse(body: String): List<DaySchedule> {
        val root = try {
            Json.parseToJsonElement(body).jsonObject
        } catch (e: Exception) {
            throw ScheduleParseException("Ответ расписания не является JSON-объектом")
        }
        val days = root["data"].obj()?.get("days").arr()
            ?: throw ScheduleParseException("В ответе нет data.days")

        return days.mapNotNull { dayEl ->
            val day = dayEl.obj() ?: return@mapNotNull null
            val date = parseDate(day["dateFormat"].text()) ?: return@mapNotNull null
            val holiday = day["isHoliday"].bool() ?: false
            // Пустой день приходит как "schedule": [] ; на случай иной формы берём только массив.
            val rawLessons = day["schedule"].arr()?.mapNotNull { parseLesson(date, it) } ?: emptyList()
            DaySchedule(date, holiday, numbered(rawLessons))
        }
    }

    private fun parseDate(s: String?): LocalDate? =
        try { if (s == null) null else LocalDate.parse(s, DATE) } catch (e: Exception) { null }

    internal fun parseTime(s: String?): LocalTime? {
        if (s == null) return null
        val parts = s.trim().split(":")
        if (parts.size < 2) return null
        val h = parts[0].toIntOrNull() ?: return null
        val m = parts[1].toIntOrNull() ?: return null
        return try { LocalTime.of(h, m) } catch (e: Exception) { null }
    }

    private fun parseLesson(date: LocalDate, el: JsonElement): Lesson? {
        val o = el.obj() ?: return null
        val subject = o["subject"].obj()
        val label = subject?.get("label").text()?.trim()
        if (label.isNullOrEmpty()) return null
        val time = o["time"].obj()
        val start = parseTime(time?.get("timeStart").text()) ?: return null
        val end = parseTime(time?.get("timeEnd").text()) ?: return null

        val status = o["status"].text()?.lowercase()
        // ПРЕДПОЛОЖЕНИЕ: признак отмены в реальных данных не встречался (видны только published/complete).
        // Считаем отменённым урок со статусом, содержащим "cancel".
        val cancelled = status != null && status.contains("cancel")

        val cabinet = o["cabinet"].obj()
        val room = cabinet?.get("name").text()?.takeIf { it.isNotBlank() }
            ?: cabinet?.get("number").text()?.takeIf { it.isNotBlank() }

        return Lesson(
            date = date,
            number = 0, // назначается позже по времени звонка
            subject = label,
            room = room,
            start = start,
            end = end,
            cancelled = cancelled,
            homework = parseHomework(o["homework"].obj()),
            id = o["scheduleUuid"].text() ?: o["scheduleId"].text(),
            prevId = o["prevScheduleUuid"].text(),
            subjectKey = subject?.get("uuid").text(),
            teacher = o["teacher"].text()?.takeIf { it.isNotBlank() },
            theme = o["theme"].obj()?.get("label").text()?.takeIf { it.isNotBlank() },
            type = o["type"].text(),
        )
    }

    private fun parseHomework(hw: JsonObject?): Homework? {
        if (hw == null) return null
        if (hw["status"].text() == "empty") return null
        val text = htmlToText(hw["body"].text().orEmpty())
        val hasFiles = hw["hasFiles"].bool() ?: false
        val hasBooks = hw["hasBooks"].bool() ?: false
        if (text.isBlank() && !hasFiles && !hasBooks) return null
        return Homework(text = text, hasFiles = hasFiles, hasBooks = hasBooks)
    }

    /** Номер урока берётся из звонка, если время совпало с шаблоном; иначе — порядковый номер в дне. */
    private fun numbered(lessons: List<Lesson>): List<Lesson> {
        val sorted = lessons.sortedBy { it.start }
        return sorted.mapIndexed { index, l ->
            val byBell = (1..7).firstOrNull { SecondShiftBells.forNumber(it)?.first == l.start }
            l.copy(number = byBell ?: (index + 1))
        }
    }

    internal fun htmlToText(html: String): String {
        var s = html
            .replace(Regex("(?i)<br\\s*/?>"), "\n")
            .replace(Regex("(?i)</p\\s*>"), "\n")
            .replace(Regex("(?i)</li\\s*>"), "\n")
            .replace(Regex("<[^>]+>"), "")
        s = s.replace("&nbsp;", " ")
            .replace("&lt;", "<").replace("&gt;", ">")
            .replace("&quot;", "\"").replace("&#39;", "'")
            .replace("&amp;", "&")
        return s.lines().map { it.trim() }.filter { it.isNotEmpty() }.joinToString("\n")
    }
}
