package kz.nextlesson.domain

import java.time.LocalTime

/**
 * Резервное расписание звонков второй смены.
 * Используется только если BilimClass не отдал время урока.
 */
object SecondShiftBells {
    private val bells: Map<Int, Pair<LocalTime, LocalTime>> = mapOf(
        1 to (LocalTime.of(14, 0) to LocalTime.of(14, 45)),
        2 to (LocalTime.of(14, 50) to LocalTime.of(15, 35)),
        3 to (LocalTime.of(15, 50) to LocalTime.of(16, 35)),
        4 to (LocalTime.of(16, 50) to LocalTime.of(17, 35)),
        5 to (LocalTime.of(17, 40) to LocalTime.of(18, 25)),
        6 to (LocalTime.of(18, 30) to LocalTime.of(19, 15)),
        7 to (LocalTime.of(19, 20) to LocalTime.of(19, 55)),
    )

    fun forNumber(number: Int): Pair<LocalTime, LocalTime>? = bells[number]
}
