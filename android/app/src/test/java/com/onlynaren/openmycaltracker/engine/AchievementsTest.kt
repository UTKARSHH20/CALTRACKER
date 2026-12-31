package com.onlynaren.openmycaltracker.engine

import com.onlynaren.openmycaltracker.data.DayMeta
import com.onlynaren.openmycaltracker.data.LogEntry
import com.onlynaren.openmycaltracker.data.PlanConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class AchievementsTest {

    private val today = LocalDate.of(2026, 12, 31)

    private fun entry(date: String, hour: Int, protein: Double = 10.0) = LogEntry(
        id = "$date-$hour", date = date, hour = hour, foodId = "f", name = "Food",
        unitLabel = "1", quantity = 1.0, prepStyle = "standard", kcal = 200,
        protein = protein, carbs = 20.0, fat = 8.0, createdAt = 0L
    )

    @Test
    fun noLogsIsNoStreak() {
        val s = computeStreaks(emptyList(), today)
        assertEquals(0, s.current)
        assertEquals(0, s.longest)
    }

    @Test
    fun aStreakEndingTodayCounts() {
        val dates = listOf("2026-12-29", "2026-12-30", "2026-12-31")
        val s = computeStreaks(dates, today)
        assertEquals(3, s.current)
        assertEquals(3, s.longest)
    }

    @Test
    fun aStreakEndingYesterdayStillCounts() {
        // Nine in the morning with nothing logged yet is not a broken streak.
        val dates = listOf("2026-12-29", "2026-12-30")
        val s = computeStreaks(dates, today)
        assertEquals(2, s.current)
    }

    @Test
    fun aGapEndsTheStreakButTheLongestRemembersIt() {
        val dates = listOf("2026-12-20", "2026-12-21", "2026-12-22", "2026-12-23", "2026-12-29", "2026-12-30", "2026-12-31")
        val s = computeStreaks(dates, today)
        assertEquals(3, s.current)
        assertEquals(4, s.longest)
        assertEquals(7, s.loggedDays)
    }

    @Test
    fun aRunOfSevenFillsTheStripAndAShorterRunDoesNot() {
        // The strip and the streak come from the same days, so the screen cannot show a live streak
        // beside a blank day inside it.
        val twelve = (0..11).map { today.minusDays(it.toLong()).toString() }
        assertEquals(12, computeStreaks(twelve, today).current)
        assertTrue(lastSevenDays(twelve, today).all { it })

        val gap = listOf("2026-12-31", "2026-12-30", "2026-12-28")
        val strip = lastSevenDays(gap, today)
        assertEquals(7, strip.size)
        // 25-31 Dec: the 28th, 30th and 31st are logged, the rest are not.
        assertEquals(listOf(false, false, false, true, false, true, true), strip)
    }

    @Test
    fun theFirstLogBadgeArrivesWithTheFirstEntry() {
        val none = computeBadges(emptyList(), emptyList(), PlanConfig(), ScanEvents(), today)
        assertFalse(none.first { it.id == BadgeId.FIRST_LOG }.earned)
        val one = computeBadges(listOf(entry("2026-12-31", 13)), emptyList(), PlanConfig(), ScanEvents(), today)
        assertTrue(one.first { it.id == BadgeId.FIRST_LOG }.earned)
    }

    @Test
    fun sevenDaysRunningEarnsTheSevenDayBadgeButNotTheThirty() {
        val logs = (0..6).map { entry(today.minusDays(it.toLong()).toString(), 13) }
        val badges = computeBadges(logs, emptyList(), PlanConfig(), ScanEvents(), today)
        assertTrue(badges.first { it.id == BadgeId.STREAK_7 }.earned)
        assertFalse(badges.first { it.id == BadgeId.STREAK_30 }.earned)
    }

    @Test
    fun proteinHabitCountsDaysNotEntries() {
        val target = PlanConfig().targetProtein
        val logs = (0..6).flatMap { d ->
            val date = today.minusDays(d.toLong()).toString()
            listOf(entry(date, 9, target / 2.0), entry(date, 20, target / 2.0))
        }
        val badges = computeBadges(logs, emptyList(), PlanConfig(), ScanEvents(), today)
        assertTrue(badges.first { it.id == BadgeId.PROTEIN_7 }.earned)
    }

    @Test
    fun aFullWeekMeansAllFourMeals() {
        val threeMeals = (0..6).flatMap { d ->
            val date = today.minusDays(d.toLong()).toString()
            listOf(entry(date, 8), entry(date, 13), entry(date, 20))
        }
        val before = computeBadges(threeMeals, emptyList(), PlanConfig(), ScanEvents(), today)
        assertEquals(0, before.first { it.id == BadgeId.FULL_WEEK }.progress)

        val fourMeals = threeMeals + (0..6).map { d -> entry(today.minusDays(d.toLong()).toString(), 17) }
        val after = computeBadges(fourMeals, emptyList(), PlanConfig(), ScanEvents(), today)
        assertEquals(7, after.first { it.id == BadgeId.FULL_WEEK }.progress)
        assertTrue(after.first { it.id == BadgeId.FULL_WEEK }.earned)
    }

    @Test
    fun restDaysCountOnlyWhenSomethingWasLogged() {
        val meta = listOf(
            DayMeta(date = "2026-12-30", dayType = "rest"),
            DayMeta(date = "2026-12-31", dayType = "rest"),
            DayMeta(date = "2026-12-29", dayType = "workout")
        )
        val logs = listOf(entry("2026-12-31", 13))
        val badges = computeBadges(logs, meta, PlanConfig(), ScanEvents(), today)
        assertEquals(1, badges.first { it.id == BadgeId.REST_TAKEN }.progress)
    }

    @Test
    fun scanBadgesComeFromTheEventsNotFromTheLog() {
        val logs = listOf(entry("2026-12-31", 13))
        val without = computeBadges(logs, emptyList(), PlanConfig(), ScanEvents(), today)
        assertFalse(without.first { it.id == BadgeId.FIRST_PHOTO }.earned)
        val with = computeBadges(logs, emptyList(), PlanConfig(), ScanEvents(photoScan = true, barcodeScan = true), today)
        assertTrue(with.first { it.id == BadgeId.FIRST_PHOTO }.earned)
        assertTrue(with.first { it.id == BadgeId.FIRST_BARCODE }.earned)
    }
}
