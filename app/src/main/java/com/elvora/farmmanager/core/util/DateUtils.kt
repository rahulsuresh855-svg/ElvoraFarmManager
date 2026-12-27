package com.elvora.farmmanager.core.util

import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.temporal.WeekFields
import java.util.Locale

object DateUtils {
    private val displayFormatter = DateTimeFormatter.ofPattern("dd MMM yyyy", Locale.ENGLISH)
    private val shortFormatter = DateTimeFormatter.ofPattern("dd MMM", Locale.ENGLISH)
    private val monthFormatter = DateTimeFormatter.ofPattern("MMMM yyyy", Locale.ENGLISH)
    private val fileFormatter = DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss", Locale.ENGLISH)
    private val isoFormatter = DateTimeFormatter.ISO_LOCAL_DATE

    fun todayEpochDay(): Long = LocalDate.now().toEpochDay()

    fun nowMillis(): Long = System.currentTimeMillis()

    fun formatDate(epochDay: Long): String =
        LocalDate.ofEpochDay(epochDay).format(displayFormatter)

    fun formatShort(epochDay: Long): String =
        LocalDate.ofEpochDay(epochDay).format(shortFormatter)

    fun formatRelativeOrDate(epochDay: Long): String {
        val today = todayEpochDay()
        return when (epochDay) {
            today -> "Today"
            today - 1L -> "Yesterday"
            today + 1L -> "Tomorrow"
            else -> formatDate(epochDay)
        }
    }

    fun formatIso(epochDay: Long): String =
        LocalDate.ofEpochDay(epochDay).format(isoFormatter)

    fun formatMonth(yearMonth: YearMonth): String =
        yearMonth.format(monthFormatter)

    fun currentYearMonth(): YearMonth = YearMonth.now()

    fun startOfMonthEpochDay(yearMonth: YearMonth = YearMonth.now()): Long =
        yearMonth.atDay(1).toEpochDay()

    fun endOfMonthEpochDay(yearMonth: YearMonth = YearMonth.now()): Long =
        yearMonth.atEndOfMonth().toEpochDay()

    fun startOfWeekEpochDay(date: LocalDate = LocalDate.now()): Long =
        date.with(WeekFields.ISO.dayOfWeek(), 1).toEpochDay()

    fun daysAgoEpochDay(days: Long): Long = LocalDate.now().minusDays(days).toEpochDay()

    fun formatDayOfWeekShort(epochDay: Long): String =
        LocalDate.ofEpochDay(epochDay).dayOfWeek.name.take(3).lowercase()
            .replaceFirstChar { it.uppercase() }

    fun timestampForFile(): String =
        Instant.now().atZone(ZoneId.systemDefault()).format(fileFormatter)

    fun millisToDate(millis: Long, zoneId: ZoneId = ZoneId.systemDefault()): Long =
        Instant.ofEpochMilli(millis).atZone(zoneId).toLocalDate().toEpochDay()

    fun epochDayToMillis(epochDay: Long, zoneId: ZoneId = ZoneId.systemDefault()): Long =
        LocalDate.ofEpochDay(epochDay).atStartOfDay(zoneId).toInstant().toEpochMilli()

    /** UTC midnight millis for Material 3 DatePicker interoperability across all timezones. */
    fun utcEpochDayToMillis(epochDay: Long): Long =
        LocalDate.ofEpochDay(epochDay).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()

    /** Converts Material 3 DatePicker UTC midnight millis back to exact LocalDate epochDay. */
    fun utcMillisToEpochDay(millis: Long): Long =
        Instant.ofEpochMilli(millis).atZone(ZoneOffset.UTC).toLocalDate().toEpochDay()
}
