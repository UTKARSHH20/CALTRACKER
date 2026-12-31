package com.onlynaren.openmycaltracker.engine

import com.onlynaren.openmycaltracker.data.DayMeta
import com.onlynaren.openmycaltracker.data.LogEntry
import com.onlynaren.openmycaltracker.data.PlanConfig
import java.time.LocalDate

/**
 * Streaks and badges, computed from the logs the app already holds.
 *
 * Nothing here is stored. A badge is a fact about the log ("you logged seven days running"), so it
 * is derived every time it is shown; the only thing the app remembers is which badge it has already
 * celebrated, so a badge fires once rather than on every launch. That keeps the achievement and the
 * data from drifting apart: clear the logs and the badges go with them.
 */
data class Streaks(
    /** Consecutive days with at least one log, counting back from today (or yesterday if today is empty). */
    val current: Int,
    val longest: Int,
    val loggedDays: Int
)

enum class BadgeId(val title: String, val detail: String, val target: Int) {
    FIRST_LOG("First bite", "Log your first food", 1),
    STREAK_7("Seven in a row", "Log something 7 days running", 7),
    STREAK_30("A month of it", "Log something 30 days running", 30),
    STREAK_100("Hundred days", "Log something 100 days running", 100),
    PROTEIN_7("Protein habit", "Hit your protein target on 7 days", 7),
    FULL_WEEK("Full week", "All four meals logged on 7 days", 7),
    REST_TAKEN("Rest taken", "Log on 5 days you set as rest days", 5),
    FIRST_PHOTO("Photo scan", "Log a meal from a photo", 1),
    FIRST_BARCODE("Barcode scan", "Log a packaged food from its barcode", 1)
}

data class Badge(val id: BadgeId, val progress: Int) {
    val earned: Boolean get() = progress >= id.target
    /** 0f..1f, for the ring on the badge tile. */
    val fraction: Float get() = (progress.toFloat() / id.target).coerceIn(0f, 1f)
}

/** Days with at least one log, as ISO dates. */
fun loggedDates(logs: List<LogEntry>): Set<String> = logs.mapTo(mutableSetOf()) { it.date }

/**
 * The run of consecutive logged days ending today, or ending yesterday when today has not been
 * logged yet: a streak should not read zero at nine in the morning just because lunch is late.
 */
fun computeStreaks(dates: Collection<String>, today: LocalDate = LocalDate.now()): Streaks {
    val days = dates.mapNotNull { runCatching { LocalDate.parse(it) }.getOrNull() }.toSortedSet()
    if (days.isEmpty()) return Streaks(0, 0, 0)

    var longest = 1
    var run = 1
    var previous: LocalDate? = null
    for (day in days) {
        run = if (previous != null && previous.plusDays(1) == day) run + 1 else 1
        if (run > longest) longest = run
        previous = day
    }

    var current = 0
    var cursor = if (days.contains(today)) today else today.minusDays(1)
    while (days.contains(cursor)) {
        current++
        cursor = cursor.minusDays(1)
    }
    return Streaks(current, longest, days.size)
}

/**
 * The last seven days, oldest first, as logged or not.
 *
 * Kept next to [computeStreaks] on purpose: the strip and the streak come from the same set of days,
 * so a run of seven or more always fills the strip and the screen cannot contradict itself.
 */
fun lastSevenDays(dates: Collection<String>, today: LocalDate = LocalDate.now()): List<Boolean> =
    (6 downTo 0).map { back -> dates.contains(today.minusDays(back.toLong()).toString()) }

private fun mealOf(hour: Int): Int = when {
    hour < 11 -> 0 // breakfast
    hour < 16 -> 1 // lunch
    hour < 19 -> 2 // snacks
    else -> 3      // dinner
}

/** A day counts as fully logged when all four meals have something in them. */
fun fullyLoggedDays(logs: List<LogEntry>): Set<String> =
    logs.groupBy { it.date }
        .filterValues { entries -> entries.map { mealOf(it.hour) }.toSet().size == 4 }
        .keys

/** Days where the day's protein reached the plan's target. */
fun proteinTargetDays(logs: List<LogEntry>, targetProtein: Int): Set<String> =
    logs.groupBy { it.date }
        .filterValues { entries -> entries.sumOf { it.protein } >= targetProtein }
        .keys

/**
 * The badge set, with progress. [scans] carries the two events the log cannot show, because a scan
 * that found nothing is still a scan the person did.
 */
fun computeBadges(
    logs: List<LogEntry>,
    dayMeta: List<DayMeta>,
    plan: PlanConfig,
    scans: ScanEvents = ScanEvents(),
    today: LocalDate = LocalDate.now()
): List<Badge> {
    val streaks = computeStreaks(loggedDates(logs), today)
    val restDaysLogged = dayMeta.count { it.dayType == "rest" && loggedDates(logs).contains(it.date) }
    return listOf(
        Badge(BadgeId.FIRST_LOG, if (logs.isEmpty()) 0 else 1),
        Badge(BadgeId.STREAK_7, streaks.longest),
        Badge(BadgeId.STREAK_30, streaks.longest),
        Badge(BadgeId.STREAK_100, streaks.longest),
        Badge(BadgeId.PROTEIN_7, proteinTargetDays(logs, plan.targetProtein).size),
        Badge(BadgeId.FULL_WEEK, fullyLoggedDays(logs).size),
        Badge(BadgeId.REST_TAKEN, restDaysLogged),
        Badge(BadgeId.FIRST_PHOTO, if (scans.photoScan) 1 else 0),
        Badge(BadgeId.FIRST_BARCODE, if (scans.barcodeScan) 1 else 0)
    )
}

/** The two events a log cannot prove. Recorded when they happen, never inferred. */
data class ScanEvents(val photoScan: Boolean = false, val barcodeScan: Boolean = false)
