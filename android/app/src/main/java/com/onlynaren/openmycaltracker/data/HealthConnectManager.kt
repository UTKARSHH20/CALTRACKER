package com.onlynaren.openmycaltracker.data

import android.content.Context
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.ActiveCaloriesBurnedRecord
import androidx.health.connect.client.records.StepsRecord
import androidx.health.connect.client.records.TotalCaloriesBurnedRecord
import androidx.health.connect.client.records.metadata.DataOrigin
import androidx.health.connect.client.request.AggregateRequest
import androidx.health.connect.client.request.ChangesTokenRequest
import androidx.health.connect.client.request.ReadRecordsRequest
import androidx.health.connect.client.time.TimeRangeFilter
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.roundToInt

data class HealthSummary(
    val activeBurnedKcal: Int,
    val totalBurnedKcal: Int,
    val steps: Int,
    // Which app the calorie figures came from, so the card can say so and he can check it
    // against the screen he is comparing with.
    val sourceLabel: String? = null
)

object HealthConnectManager {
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

    suspend fun readDailySummary(context: Context, date: LocalDate): HealthSummary? {
        if (!isAvailable(context)) return null
        val client = HealthConnectClient.getOrCreate(context)
        val zone = ZoneId.systemDefault()
        val start = date.atStartOfDay(zone).toInstant()
        val end = date.plusDays(1).atStartOfDay(zone).toInstant()

        val range = TimeRangeFilter.between(start, end)

        // Health Connect sums the calorie records of every app that writes them, so a phone with
        // two writers reports a total that belongs to neither: on 30 Dec this app held 1569 kcal
        // at 12:27 while Google Health showed 1152 for the whole day. Read the day's records once,
        // pick a single origin (Google Health if it wrote any, otherwise the one with the most
        // records) and aggregate only that one. Steps stay unfiltered: the app that counts steps
        // is often not the app that counts calories.
        val totalRecords = runCatching {
            client.readRecords(ReadRecordsRequest(TotalCaloriesBurnedRecord::class, range)).records
        }.getOrDefault(emptyList())
        val activeRecords = runCatching {
            client.readRecords(ReadRecordsRequest(ActiveCaloriesBurnedRecord::class, range)).records
        }.getOrDefault(emptyList())
        val origin = pickOrigin(totalRecords.map { it.metadata.dataOrigin } + activeRecords.map { it.metadata.dataOrigin })

        val calories = client.aggregate(
            AggregateRequest(
                metrics = setOf(
                    ActiveCaloriesBurnedRecord.ACTIVE_CALORIES_TOTAL,
                    TotalCaloriesBurnedRecord.ENERGY_TOTAL
                ),
                timeRangeFilter = range,
                dataOriginFilter = origin?.let { setOf(it) } ?: emptySet()
            )
        )
        val stepsResponse = client.aggregate(
            AggregateRequest(metrics = setOf(StepsRecord.COUNT_TOTAL), timeRangeFilter = range)
        )

        val active = calories[ActiveCaloriesBurnedRecord.ACTIVE_CALORIES_TOTAL]?.inKilocalories?.roundToInt() ?: 0
        val total = calories[TotalCaloriesBurnedRecord.ENERGY_TOTAL]?.inKilocalories?.roundToInt() ?: 0
        val steps = stepsResponse[StepsRecord.COUNT_TOTAL]?.toInt() ?: 0
        return HealthSummary(
            activeBurnedKcal = active,
            totalBurnedKcal = total,
            steps = steps,
            sourceLabel = origin?.let { appLabel(it.packageName) }
        )
    }

    private fun pickOrigin(origins: List<DataOrigin>): DataOrigin? {
        if (origins.isEmpty()) return null
        val counts = origins.groupingBy { it }.eachCount()
        return counts.keys.firstOrNull { it.packageName.contains("google", ignoreCase = true) }
            ?: counts.maxByOrNull { it.value }?.key
    }

    private fun appLabel(packageName: String): String = when {
        packageName.contains("google", ignoreCase = true) -> "Google Health"
        packageName.contains("fitbit", ignoreCase = true) -> "Fitbit"
        else -> packageName.substringAfterLast('.').replaceFirstChar { it.uppercase() }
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
