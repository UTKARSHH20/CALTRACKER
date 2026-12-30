package com.onlynaren.openmycaltracker.data

import android.content.Context
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.ActiveCaloriesBurnedRecord
import androidx.health.connect.client.records.Record
import androidx.health.connect.client.records.StepsRecord
import androidx.health.connect.client.records.TotalCaloriesBurnedRecord
import androidx.health.connect.client.records.metadata.DataOrigin
import androidx.health.connect.client.request.ChangesTokenRequest
import androidx.health.connect.client.request.ReadRecordsRequest
import androidx.health.connect.client.time.TimeRangeFilter
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.roundToInt
import kotlin.reflect.KClass

/** One writer's share of a day, for the Sources screen. Counts and sums, never a label alone. */
data class OriginCounts(
    val packageName: String,
    val label: String,
    val activeRecords: Int,
    val totalRecords: Int,
    val stepRecords: Int,
    val activeKcal: Int,
    val totalKcal: Int,
    val steps: Int,
    val usedFor: String?
)

data class HealthSummary(
    val activeBurnedKcal: Int,
    // Null when Health Connect has no total-burn record for the day. Null is not zero: the card
    // says "no total burn reported" and stops claiming its net is measured against a total.
    val totalBurnedKcal: Int?,
    val steps: Int,
    val activeSourceLabel: String? = null,
    val totalSourceLabel: String? = null
)

object HealthConnectManager {
    private const val PAGE_SIZE = 1000

    /**
     * Health Connect's own record of the phone's sensors. The package name is synthetic and its
     * suffix is a per-device id, so it is matched by prefix and never shown.
     * (Newer versions of the client expose this as getCurrentDeviceDataSource(); the version this
     * app pins, 1.1.0-alpha11, does not have that call, so the documented prefix stands in.)
     */
    private const val DEVICE_DATA_SOURCE_PREFIX = "com.android.healthconnect.phone."

    // Google Health is the Fitbit app renamed (May 2026) and still ships as this package; Google
    // Fit is the older app. Google Health is the one that writes total calories to Health Connect.
    private const val GOOGLE_HEALTH_PACKAGE = "com.fitbit.FitbitMobile"
    private const val GOOGLE_FIT_PACKAGE = "com.google.android.apps.fitness"

    val permissions: Set<String> = setOf(
        HealthPermission.getReadPermission(ActiveCaloriesBurnedRecord::class),
        HealthPermission.getReadPermission(TotalCaloriesBurnedRecord::class),
        HealthPermission.getReadPermission(StepsRecord::class)
    )

    fun isAvailable(context: Context): Boolean {
        return HealthConnectClient.getSdkStatus(context) == HealthConnectClient.SDK_AVAILABLE
    }

    suspend fun hasPermissions(context: Context): Boolean {
        if (!isAvailable(context)) return false
        val client = HealthConnectClient.getOrCreate(context)
        val granted = client.permissionController.getGrantedPermissions()
        return granted.containsAll(permissions)
    }

    /**
     * The name a screen may show for a writer: the known apps by name, anything else by the label
     * its own package declares, then the package name, and only "unknown source" when there is
     * nothing to name. A raw identifier must never reach a screen.
     */
    fun appLabel(context: Context, packageName: String): String {
        val pm = context.packageManager
        return sourceLabel(packageName) { pkg ->
            runCatching { pm.getApplicationInfo(pkg, 0).loadLabel(pm).toString() }.getOrNull()
        }
    }

    internal fun sourceLabel(packageName: String, resolve: (String) -> String?): String {
        val clean = packageName.trim()
        if (clean.isEmpty()) return "unknown source"
        if (clean == GOOGLE_HEALTH_PACKAGE) return "Google Health"
        if (clean == GOOGLE_FIT_PACKAGE) return "Google Fit"
        if (clean.startsWith(DEVICE_DATA_SOURCE_PREFIX)) return "Your phone"
        val resolved = runCatching { resolve(clean) }.getOrNull()?.trim()
        if (!resolved.isNullOrEmpty()) return resolved
        // A package name always has a dot. Anything without one is an identifier we cannot name,
        // and printing it would be worse than admitting we do not know.
        return if (clean.contains('.')) clean else "unknown source"
    }

    /**
     * Which writer the card uses when more than one has records. No record counting: a fixed
     * order, and the label is shown next to the number so the choice is visible.
     */
    private fun precedence(origins: List<DataOrigin>): DataOrigin? {
        val distinct = origins.distinct()
        if (distinct.isEmpty()) return null
        return distinct.firstOrNull { it.packageName == GOOGLE_HEALTH_PACKAGE }
            ?: distinct.firstOrNull { it.packageName == GOOGLE_FIT_PACKAGE }
            ?: distinct.firstOrNull { !it.packageName.startsWith(DEVICE_DATA_SOURCE_PREFIX) }
            ?: distinct.firstOrNull { it.packageName.startsWith(DEVICE_DATA_SOURCE_PREFIX) }
            ?: distinct.first()
    }

    private suspend fun <T : Record> readAll(
        client: HealthConnectClient,
        recordType: KClass<T>,
        range: TimeRangeFilter
    ): List<T> {
        val out = mutableListOf<T>()
        var token: String? = null
        do {
            val page = client.readRecords(
                ReadRecordsRequest(
                    recordType = recordType,
                    timeRangeFilter = range,
                    pageSize = PAGE_SIZE,
                    pageToken = token
                )
            )
            out += page.records
            token = page.pageToken
        } while (token != null)
        return out
    }

    private fun dayRange(date: LocalDate): TimeRangeFilter {
        val zone = ZoneId.systemDefault()
        return TimeRangeFilter.between(
            date.atStartOfDay(zone).toInstant(),
            date.plusDays(1).atStartOfDay(zone).toInstant()
        )
    }

    suspend fun readDailySummary(context: Context, date: LocalDate): HealthSummary? {
        if (!isAvailable(context)) return null
        val client = HealthConnectClient.getOrCreate(context)
        val range = dayRange(date)

        // Exceptions are not swallowed here: a permission failure used to look like an empty day
        // and let the screen fall back to whatever it liked. The caller reports the failure.
        val activeRecords = readAll(client, ActiveCaloriesBurnedRecord::class, range)
        val totalRecords = readAll(client, TotalCaloriesBurnedRecord::class, range)
        val stepRecords = readAll(client, StepsRecord::class, range)

        val activeOrigin = precedence(activeRecords.map { it.metadata.dataOrigin })
        val totalOrigin = precedence(totalRecords.map { it.metadata.dataOrigin })

        val active = activeOrigin?.let { origin ->
            activeRecords.filter { it.metadata.dataOrigin == origin }
                .sumOf { it.energy.inKilocalories.roundToInt() }
        } ?: 0
        val total = totalOrigin?.let { origin ->
            totalRecords.filter { it.metadata.dataOrigin == origin }
                .sumOf { it.energy.inKilocalories.roundToInt() }
        }
        // readRecords already dedupes overlapping records across apps by the user's own app
        // priority, so the step sum is not a sum of two apps' counts for the same walk.
        val steps = stepRecords.sumOf { it.count.toInt() }

        return HealthSummary(
            activeBurnedKcal = active,
            totalBurnedKcal = total,
            steps = steps,
            activeSourceLabel = activeOrigin?.let { appLabel(context, it.packageName) },
            totalSourceLabel = totalOrigin?.let { appLabel(context, it.packageName) }
        )
    }

    /** Every writer of today's calories and steps, with counts and sums, for the Sources screen. */
    suspend fun originBreakdown(context: Context, date: LocalDate): List<OriginCounts> {
        if (!isAvailable(context)) return emptyList()
        val client = HealthConnectClient.getOrCreate(context)
        val range = dayRange(date)
        val active = readAll(client, ActiveCaloriesBurnedRecord::class, range)
        val total = readAll(client, TotalCaloriesBurnedRecord::class, range)
        val steps = readAll(client, StepsRecord::class, range)
        val packages = (active.map { it.metadata.dataOrigin.packageName } +
            total.map { it.metadata.dataOrigin.packageName } +
            steps.map { it.metadata.dataOrigin.packageName }).distinct()
        val usedActive = precedence(active.map { it.metadata.dataOrigin })?.packageName
        val usedTotal = precedence(total.map { it.metadata.dataOrigin })?.packageName
        return packages.map { pkg ->
            OriginCounts(
                packageName = pkg,
                label = appLabel(context, pkg),
                activeRecords = active.count { it.metadata.dataOrigin.packageName == pkg },
                totalRecords = total.count { it.metadata.dataOrigin.packageName == pkg },
                stepRecords = steps.count { it.metadata.dataOrigin.packageName == pkg },
                activeKcal = active.filter { it.metadata.dataOrigin.packageName == pkg }
                    .sumOf { it.energy.inKilocalories.roundToInt() },
                totalKcal = total.filter { it.metadata.dataOrigin.packageName == pkg }
                    .sumOf { it.energy.inKilocalories.roundToInt() },
                steps = steps.filter { it.metadata.dataOrigin.packageName == pkg }
                    .sumOf { it.count.toInt() },
                usedFor = when (pkg) {
                    usedActive, usedTotal -> "used on the card"
                    else -> null
                }
            )
        }.sortedByDescending { it.activeRecords + it.totalRecords + it.stepRecords }
    }

    /**
     * The breakdown as plain text, short enough for one screenshot. Every writer is listed with
     * the package name exactly as Health Connect reports it, next to the name we would show, so a
     * writer we cannot attribute is visible rather than hidden behind a label.
     */
    suspend fun originReportText(context: Context, date: LocalDate): String {
        val rows = originBreakdown(context, date)
        if (rows.isEmpty()) {
            return "No Health Connect records for $date.\n\nNothing has written calories or steps " +
                "to Health Connect today."
        }
        val body = rows.mapIndexed { index, row ->
            buildString {
                appendLine("${index + 1}. ${row.label}${if (row.usedFor != null) "  [used]" else ""}")
                appendLine("   ${row.packageName}")
                appendLine("   active ${row.activeRecords} rec, ${row.activeKcal} kcal")
                appendLine("   total  ${row.totalRecords} rec, ${row.totalKcal} kcal")
                appendLine("   steps  ${row.stepRecords} rec, ${row.steps}")
            }
        }.joinToString("\n")
        return "Writers on $date\n\n$body"
    }

    /** A token for "what has changed since now", so a refresh can be skipped when nothing has. */
    suspend fun newChangesToken(context: Context): String? {
        if (!isAvailable(context)) return null
        val client = HealthConnectClient.getOrCreate(context)
        return runCatching {
            client.getChangesToken(
                ChangesTokenRequest(
                    recordTypes = setOf(
                        ActiveCaloriesBurnedRecord::class,
                        TotalCaloriesBurnedRecord::class,
                        StepsRecord::class
                    )
                )
            )
        }.getOrNull()
    }

    /**
     * Whether anything changed since [token], and the token to use next time. With no token yet it
     * hands one back and says yes, so the first pass reads. If the call fails it says yes as well:
     * an extra read costs a little battery, a missed one shows him stale numbers.
     */
    suspend fun hasChanges(context: Context, token: String?): Pair<Boolean, String?> {
        if (!isAvailable(context)) return false to token
        if (token == null) return true to newChangesToken(context)
        val client = HealthConnectClient.getOrCreate(context)
        return runCatching {
            val response = client.getChanges(token)
            if (response.changesTokenExpired) true to newChangesToken(context)
            else response.changes.isNotEmpty() to response.nextChangesToken
        }.getOrDefault(true to null)
    }
}
