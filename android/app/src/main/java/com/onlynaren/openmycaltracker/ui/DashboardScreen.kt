package com.onlynaren.openmycaltracker.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.onlynaren.openmycaltracker.data.AppSettings
import com.onlynaren.openmycaltracker.data.DayMeta
import com.onlynaren.openmycaltracker.data.FoodItem
import com.onlynaren.openmycaltracker.data.LogEntry
import com.onlynaren.openmycaltracker.data.PlanConfig
import com.onlynaren.openmycaltracker.data.WeightEntry
import com.onlynaren.openmycaltracker.engine.computeAdaptiveExpenditure
import com.onlynaren.openmycaltracker.engine.computeTrendWeights
import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Locale
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

@Composable
fun DashboardScreen(
    logs: List<LogEntry>,
    dayMeta: List<DayMeta>,
    weights: List<WeightEntry>,
    foods: List<FoodItem>,
    plan: PlanConfig,
    settings: AppSettings,
    onSaveWeight: (Double) -> Unit,
    onSaveActivity: (activeBurnedKcal: Int, totalBurnedKcal: Int, steps: Int) -> Unit,
    onSyncHealthConnect: () -> Unit,
    healthStatusText: String?,
    onRunCheckIn: () -> Unit,
    onOpenLog: () -> Unit,
    onOpenMess: (startOnToday: Boolean) -> Unit,
    onOpenSettings: () -> Unit
) {
    val view = LocalView.current
    val today = remember { LocalDate.now() }
    val todayKey = today.toString()

    val kcalByDate = remember(logs) {
        logs.groupBy { it.date }.mapValues { (_, list) -> list.sumOf { it.kcal } }
    }
    val todayKcal = kcalByDate[todayKey] ?: 0
    val remaining = plan.targetCalories - todayKcal
    val todayMacros = remember(logs, todayKey) {
        val todayLogs = logs.filter { it.date == todayKey }
        Triple(
            todayLogs.sumOf { it.protein }.toInt(),
            todayLogs.sumOf { it.fat }.toInt(),
            todayLogs.sumOf { it.carbs }.toInt()
        )
    }
    val todayProtein = todayMacros.first
    val todayFat = todayMacros.second
    val todayCarbs = todayMacros.third

    val weekDays = remember(today) {
        (6 downTo 0).map { offset -> today.minusDays(offset.toLong()) }
    }
    val trend = remember(weights) { computeTrendWeights(weights) }
    val latestTrend = trend.lastOrNull()
    val (estBurn, validDays, isCalibrated) = remember(logs, dayMeta, weights, plan, todayKey) {
        computeAdaptiveExpenditure(logs, dayMeta, weights, plan, todayKey)
    }

    val todayMeta = remember(dayMeta, todayKey) { dayMeta.find { it.date == todayKey } }
    val todayActiveBurn = todayMeta?.activeBurnedKcal ?: 0
    val todayTotalBurn = todayMeta?.totalBurnedKcal ?: 0
    val todaySteps = todayMeta?.steps ?: 0
    val effectiveBurn = if (todayTotalBurn > 0) todayTotalBurn else todayActiveBurn
    val netCalories = todayKcal - effectiveBurn
    val todayWeekday = today.dayOfWeek.value - 1
    val foodsById = remember(foods) { foods.associateBy { it.id } }
    val todayMessFoods = remember(settings.messMenu, foodsById, todayWeekday) {
        settings.messMenu[todayWeekday].orEmpty().mapNotNull { foodsById[it] }
    }
    val relativeSyncText = settings.lastHealthSyncAt?.let { syncedAt ->
        val diffMin = max(0L, (System.currentTimeMillis() - syncedAt) / 60_000L)
        when {
            diffMin < 1L -> "Synced just now"
            diffMin < 60L -> "Synced $diffMin min ago"
            else -> "Synced ${diffMin / 60L} h ago"
        }
    }

    var showWeighInDialog by remember { mutableStateOf(false) }
    var weightInput by remember { mutableStateOf("") }
    var showBurnDialog by remember { mutableStateOf(false) }
    var burnInput by remember { mutableStateOf("") }
    var stepsInput by remember { mutableStateOf("") }

    val daysSinceBackup = settings.lastBackupAt?.let {
        ((System.currentTimeMillis() - it) / 86_400_000L).toInt()
    }
    val backupWarning = when {
        logs.size >= 7 && daysSinceBackup == null -> "No backup saved yet — export weekly"
        daysSinceBackup != null && daysSinceBackup >= 30 -> "Last backup was $daysSinceBackup days ago — monthly export overdue"
        daysSinceBackup != null && daysSinceBackup >= 7 -> "Last backup was $daysSinceBackup days ago — weekly export due"
        else -> null
    }

    if (showBurnDialog) {
        AlertDialog(
            onDismissRequest = { showBurnDialog = false },
            title = { Text("Log calories burned") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = burnInput,
                        onValueChange = { burnInput = it },
                        label = { Text("Calories burned (kcal)") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = stepsInput,
                        onValueChange = { stepsInput = it },
                        label = { Text("Steps (optional)") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val b = burnInput.toIntOrNull()?.coerceAtLeast(0) ?: todayActiveBurn
                        val s = stepsInput.toIntOrNull()?.coerceAtLeast(0) ?: todaySteps
                        onSaveActivity(b, todayTotalBurn.takeIf { it > b } ?: b, s)
                        performActionHaptic(view)
                        showBurnDialog = false
                    }
                ) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { showBurnDialog = false }) { Text("Cancel") }
            }
        )
    }

    if (showWeighInDialog) {
        AlertDialog(
            onDismissRequest = { showWeighInDialog = false },
            title = { Text("Log today's weight") },
            text = {
                OutlinedTextField(
                    value = weightInput,
                    onValueChange = { weightInput = it },
                    label = { Text("Weight (kg)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        val w = weightInput.toDoubleOrNull()
                        if (w != null && w in 25.0..300.0) {
                            onSaveWeight((w * 100.0).roundToInt() / 100.0)
                            performActionHaptic(view)
                            weightInput = ""
                            showWeighInDialog = false
                        }
                    },
                    modifier = Modifier.minTouchTarget()
                ) {
                    Text("Save")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showWeighInDialog = false },
                    modifier = Modifier.minTouchTarget()
                ) {
                    Text("Cancel")
                }
            }
        )
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "${today.month.getDisplayName(TextStyle.SHORT, Locale.getDefault())} ${today.dayOfMonth}",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Medium
                )
                OutlinedButton(
                    onClick = { showWeighInDialog = true },
                    modifier = Modifier.minTouchTarget()
                ) {
                    Text("Log weight")
                }
            }
        }

        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (isCalibrated) "Weekly check-in ready" else "Building baseline",
                            style = MaterialTheme.typography.titleSmall
                        )
                        Text(
                            text = if (isCalibrated) "Update targets from your 21-day trend"
                            else "$validDays/10 logged days",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Button(
                        onClick = {
                            onRunCheckIn()
                            performActionHaptic(view)
                        },
                        modifier = Modifier.minTouchTarget()
                    ) {
                        Text("Check in")
                    }
                }
            }
        }

        item {
            Card(
                onClick = onOpenLog,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    val primary = MaterialTheme.colorScheme.primary
                    val track = MaterialTheme.colorScheme.outline
                    val pct = if (plan.targetCalories > 0) {
                        min(1f, max(0f, todayKcal.toFloat() / plan.targetCalories))
                    } else 0f

                    Canvas(modifier = Modifier.size(64.dp)) {
                        val stroke = 6.dp.toPx()
                        drawArc(
                            color = track,
                            startAngle = 0f,
                            sweepAngle = 360f,
                            useCenter = false,
                            style = Stroke(width = stroke)
                        )
                        drawArc(
                            color = primary,
                            startAngle = -90f,
                            sweepAngle = 360f * pct,
                            useCenter = false,
                            style = Stroke(width = stroke, cap = StrokeCap.Round)
                        )
                    }

                    Column {
                        Text(
                            text = "Today's intake",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = "$todayKcal / ${plan.targetCalories} kcal",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Medium
                        )
                        Text(
                            text = if (remaining >= 0) "$remaining kcal remaining"
                            else "${-remaining} kcal over target",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    horizontalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    listOf(
                        Triple("Protein", todayProtein, plan.targetProtein),
                        Triple("Fat", todayFat, plan.targetFat),
                        Triple("Carbs", todayCarbs, plan.targetCarbs)
                    ).forEach { (label, value, target) ->
                        val pct = if (target > 0) min(1f, max(0f, value.toFloat() / target)) else 0f
                        Column(modifier = Modifier.weight(1f)) {
                            val barColor = MaterialTheme.colorScheme.primary
                            val trackColor = MaterialTheme.colorScheme.outline
                            Text(
                                text = label,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = "$value / ${target}g",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Medium
                            )
                            Spacer(Modifier.height(6.dp))
                            Canvas(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(6.dp)
                            ) {
                                val radius = CornerRadius(size.height / 2f, size.height / 2f)
                                drawRoundRect(color = trackColor, cornerRadius = radius)
                                drawRoundRect(
                                    color = barColor,
                                    size = Size(size.width * pct, size.height),
                                    cornerRadius = radius
                                )
                            }
                        }
                    }
                }
            }
        }

        item {
            Card(
                onClick = { onOpenMess(todayMessFoods.isNotEmpty()) },
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text("Today's mess", style = MaterialTheme.typography.titleSmall)
                    if (todayMessFoods.isEmpty()) {
                        Text(
                            text = "No menu for today yet. Set it up",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    } else {
                        todayMessFoods.forEach { food ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = food.name,
                                    style = MaterialTheme.typography.bodySmall,
                                    modifier = Modifier.weight(1f)
                                )
                                Text(
                                    text = "${food.kcal} kcal · ${food.protein.roundToInt()}P",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        }

        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("This week", style = MaterialTheme.typography.titleSmall)
                        Text(
                            "Target ${plan.targetCalories}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Spacer(Modifier.height(12.dp))
                    val primary = MaterialTheme.colorScheme.primary
                    val muted = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f)
                    val empty = MaterialTheme.colorScheme.surfaceVariant
                    val values = weekDays.map { kcalByDate[it.toString()] ?: 0 }
                    val maxVal = max(plan.targetCalories * 1.15f, (values.maxOrNull() ?: 100).toFloat())

                    Canvas(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(100.dp)
                    ) {
                        val barCount = values.size
                        val slotW = size.width / barCount
                        val barW = min(20.dp.toPx(), slotW * 0.45f)
                        values.forEachIndexed { idx, kcal ->
                            val frac = if (kcal == 0) 0.04f else min(1f, kcal / maxVal)
                            val h = size.height * frac
                            val x = idx * slotW + (slotW - barW) / 2f
                            drawRoundRect(
                                color = when {
                                    kcal == 0 -> empty
                                    idx == barCount - 1 -> primary
                                    else -> muted
                                },
                                topLeft = Offset(x, size.height - h),
                                size = Size(barW, h),
                                cornerRadius = CornerRadius(4.dp.toPx(), 4.dp.toPx())
                            )
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    Row(modifier = Modifier.fillMaxWidth()) {
                        weekDays.forEach { d ->
                            Text(
                                text = d.dayOfWeek.getDisplayName(TextStyle.NARROW, Locale.getDefault()),
                                style = MaterialTheme.typography.labelSmall,
                                color = if (d == today) MaterialTheme.colorScheme.onSurface
                                else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.weight(1f),
                                textAlign = androidx.compose.ui.text.style.TextAlign.Center
                            )
                        }
                    }
                }
            }
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Card(
                    modifier = Modifier.weight(1f),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Text(
                            "Expenditure",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            "$estBurn kcal",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
                Card(
                    modifier = Modifier.weight(1f),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Text(
                            "Weight trend",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            latestTrend?.let { "${"%.1f".format(it.trendKg)} kg" } ?: "—",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
            }
        }

        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Health Connect",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Medium
                            )
                            Text(
                                text = if (effectiveBurn > 0 || todaySteps > 0) {
                                    "Active $todayActiveBurn kcal · Total $todayTotalBurn kcal · $todaySteps steps"
                                } else {
                                    "Sync active kcal & steps via Health Connect"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            if (relativeSyncText != null) {
                                Text(
                                    text = relativeSyncText,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        Text(
                            text = if (netCalories >= 0) "$netCalories kcal surplus" else "${-netCalories} kcal deficit",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    if (!healthStatusText.isNullOrBlank() && !healthStatusText.startsWith("Synced from Health Connect")) {
                        Text(
                            text = healthStatusText,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = {
                                onSyncHealthConnect()
                                performActionHaptic(view)
                            },
                            modifier = Modifier.minTouchTarget()
                        ) {
                            Text("Sync now")
                        }
                        OutlinedButton(
                            onClick = {
                                burnInput = if (todayActiveBurn > 0) todayActiveBurn.toString() else ""
                                stepsInput = if (todaySteps > 0) todaySteps.toString() else ""
                                showBurnDialog = true
                            },
                            modifier = Modifier.minTouchTarget()
                        ) {
                            Text("Enter manually")
                        }
                    }
                }
            }
        }

        if (backupWarning != null) {
            item {
                Card(
                    onClick = onOpenSettings,
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = backupWarning,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            text = "Export",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }
        }
    }
}
