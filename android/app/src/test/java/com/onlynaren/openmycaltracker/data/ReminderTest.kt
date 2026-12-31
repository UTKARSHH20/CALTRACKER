package com.onlynaren.openmycaltracker.data

import com.onlynaren.openmycaltracker.ui.formatReminderTime
import com.onlynaren.openmycaltracker.ui.shiftReminder
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.ZoneId
import java.time.ZonedDateTime

/**
 * When the daily reminder fires. The rule is simple enough to state and easy to get wrong at the
 * edges (the minute it is already that minute, and just before midnight), so it is tested rather
 * than trusted.
 */
class ReminderTest {

    private val zone = ZoneId.of("Asia/Kolkata")

    private fun at(y: Int, m: Int, d: Int, h: Int, min: Int): Long =
        ZonedDateTime.of(y, m, d, h, min, 0, 0, zone).toInstant().toEpochMilli()

    @Test
    fun firesLaterTheSameDayWhenTheTimeIsStillAhead() {
        val now = at(2026, 12, 31, 10, 0)
        assertEquals(at(2026, 12, 31, 20, 0), Reminders.nextTriggerMillis(20 * 60, now, zone))
    }

    @Test
    fun rollsToTomorrowWhenTheTimeHasPassed() {
        val now = at(2026, 12, 31, 21, 30)
        assertEquals(at(2027, 1, 1, 20, 0), Reminders.nextTriggerMillis(20 * 60, now, zone))
    }

    @Test
    fun theChosenMinuteItselfIsTomorrowNotToday() {
        val now = at(2026, 12, 31, 20, 0)
        assertEquals(at(2027, 1, 1, 20, 0), Reminders.nextTriggerMillis(20 * 60, now, zone))
    }

    @Test
    fun midnightWorksAcrossTheMonthBoundary() {
        val now = at(2026, 12, 31, 23, 45)
        assertEquals(at(2027, 1, 1, 0, 0), Reminders.nextTriggerMillis(0, now, zone))
    }

    @Test
    fun theTimeIsAChoiceAndTheClockStepsWrap() {
        assertEquals("20:00", formatReminderTime(20 * 60))
        assertEquals("00:00", formatReminderTime(0))
        assertEquals("23:45", formatReminderTime(23 * 60 + 45))
        assertEquals(0, shiftReminder(23 * 60 + 45, 15))
        assertEquals(23 * 60 + 45, shiftReminder(0, -15))
    }
}
