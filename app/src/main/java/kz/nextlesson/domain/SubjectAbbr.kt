package kz.nextlesson.domain

/** Сокращения названий предметов для тесных виджетов. Работает по правилам, без таблицы всех предметов. */
object SubjectAbbr {
    private val SPECIAL = mapOf(
        "литература" to "Лит-ра",
        "физическая культура" to "Физ-ра",
        "физкультура" to "Физ-ра",
        "иностранный язык" to "Ин.яз",
    )

    fun short(label: String): String {
        val s = label.trim().replace(Regex("\\s+"), " ")
        if (s.isEmpty()) return s
        SPECIAL[s.lowercase()]?.let { return it }
        if (s.length <= 7) return s
        val words = s.split(" ")
        if (words.size >= 2 && words.last().lowercase() == "литература") {
            return words.first().take(3).replaceFirstChar { it.uppercase() } + ".лит"
        }
        if (words.size >= 2 && words.last().lowercase() == "язык") {
            return words.first().take(3).replaceFirstChar { it.uppercase() } + ".яз"
        }
        return words.first().take(5) + "."
    }
}
