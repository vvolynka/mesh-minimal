package ru.mesh.minimal.ui

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.temporal.TemporalAdjusters
import java.util.Locale

object DateText {
    private val ru = Locale("ru", "RU")
    private val dayShort = DateTimeFormatter.ofPattern("EE", ru)
    private val dayFull = DateTimeFormatter.ofPattern("EEEE", ru)
    private val dayMonth = DateTimeFormatter.ofPattern("d MMMM", ru)
    private val monthYear = DateTimeFormatter.ofPattern("LLLL yyyy", ru)
    private val dayNumber = DateTimeFormatter.ofPattern("d", ru)
    private val timeFormat = DateTimeFormatter.ofPattern("HH:mm", ru)

    fun dayShort(date: LocalDate): String =
        capitalize(date.format(dayShort).removeSuffix("."))

    fun dayFull(date: LocalDate): String = date.format(dayFull)

    fun dayNumber(date: LocalDate): String = date.format(dayNumber)

    fun dayMonth(date: LocalDate): String = date.format(dayMonth)

    fun monthYear(date: LocalDate): String = capitalize(date.format(monthYear))

    fun long(date: LocalDate): String = "${date.format(dayMonth)}, ${date.format(dayFull)}"

    fun relative(date: LocalDate): String {
        val today = LocalDate.now()
        val prefix = when (date) {
            today -> "Сегодня"
            today.plusDays(1) -> "Завтра"
            today.minusDays(1) -> "Вчера"
            else -> null
        }
        return if (prefix != null) "$prefix, ${date.format(dayMonth)}" else capitalize(long(date))
    }

    fun weekRange(monday: LocalDate): String {
        val sunday = monday.plusDays(6)
        return if (monday.month == sunday.month) {
            "${monday.dayOfMonth}–${sunday.dayOfMonth} ${sunday.format(DateTimeFormatter.ofPattern("MMMM", ru))}"
        } else {
            "${monday.format(dayMonth)} — ${sunday.format(dayMonth)}"
        }
    }

    fun time(time: LocalTime?): String = time?.format(timeFormat).orEmpty()

    fun mondayOf(date: LocalDate): LocalDate =
        date.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))

    fun isWeekend(date: LocalDate): Boolean =
        date.dayOfWeek == DayOfWeek.SATURDAY || date.dayOfWeek == DayOfWeek.SUNDAY

    fun capitalize(value: String): String =
        value.replaceFirstChar { if (it.isLowerCase()) it.titlecase(ru) else it.toString() }

    fun shortName(fullName: String): String {
        val parts = fullName.trim().split(" ").filter { it.isNotBlank() }
        if (parts.size < 2) return fullName
        val first = parts.getOrNull(1)?.firstOrNull()?.let { "$it." }.orEmpty()
        val middle = parts.getOrNull(2)?.firstOrNull()?.let { "$it." }.orEmpty()
        return listOf(parts[0], first, middle).filter { it.isNotBlank() }.joinToString(" ")
    }
}
