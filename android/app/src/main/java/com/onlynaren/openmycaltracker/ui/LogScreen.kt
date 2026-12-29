package com.onlynaren.openmycaltracker.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.ChevronLeft
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.onlynaren.openmycaltracker.data.AppSettings
import com.onlynaren.openmycaltracker.data.DayMeta
import com.onlynaren.openmycaltracker.data.LogEntry
import com.onlynaren.openmycaltracker.data.PlanConfig
import java.time.LocalDate
import kotlin.math.roundToInt

@Composable
fun LogScreen(
    selectedDate: String,
    onSelectDate: (String) -> Unit,
    logs: List<LogEntry>,
    dayMeta: List<DayMeta>,
    plan: PlanConfig,
    settings: AppSettings,
    onDeleteLog: (LogEntry) -> Unit,
    onDeleteGroup: (List<LogEntry>) -> Unit,
    onAddWater: (String, Int) -> Unit,
    onSetDayStatus: (String, String) -> Unit,
    onToggleFast: () -> Unit,
    onOpenQuickLog: (Int) -> Unit,
    onSaveRecipe: (String, List<LogEntry>) -> Unit
) {
    val view = LocalView.current
    val today = remember { LocalDate.now().toString() }
    val dayLogs = remember(logs, selectedDate) { logs.filter { it.date == selectedDate } }
    val meta = remember(dayMeta, selectedDate) {
        dayMeta.find { it.date == selectedDate } ?: DayMeta(selectedDate)
    }

    val totalKcal = dayLogs.sumOf { it.kcal }
    val totalP = dayLogs.sumOf { it.protein }.roundToInt()
    val totalF = dayLogs.sumOf { it.fat }.roundToInt()
    val totalC = dayLogs.sumOf { it.carbs }.roundToInt()

    var showAllHours by remember { mutableStateOf(false) }
    var expandedGroups by remember { mutableStateOf(setOf<String>()) }
    val anchorHours = remember { setOf(8, 13, 17, 20) }
    val loggedHours = remember(dayLogs) { dayLogs.map { it.hour }.toSet() }
    val visibleHours = remember(showAllHours, loggedHours) {
        (6..23).filter { showAllHours || it in loggedHours || it in anchorHours }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (selectedDate == today) "Today" else selectedDate,
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Medium
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = {
                            onSelectDate(LocalDate.parse(selectedDate).minusDays(1).toString())
                        },
                        modifier = Modifier.minTouchTarget()
                    ) {
                        Icon(Icons.Outlined.ChevronLeft, contentDescription = "Previous day")
                    }
                    OutlinedButton(
                        onClick = { onSelectDate(today) },
                        modifier = Modifier.minTouchTarget()
                    ) {
                        Text("Today")
                    }
                    IconButton(
                        onClick = {
                            onSelectDate(LocalDate.parse(selectedDate).plusDays(1).toString())
                        },
                        modifier = Modifier.minTouchTarget()
                    ) {
                        Icon(Icons.Outlined.ChevronRight, contentDescription = "Next day")
                    }
                }
            }
        }

        item {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("$totalKcal / ${plan.targetCalories} kcal", fontWeight = FontWeight.Medium)
                        Text(
                            "${totalP}P · ${totalF}F · ${totalC}C",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    LinearProgressIndicator(
                        progress = {
                            if (plan.targetCalories > 0) (totalKcal.toFloat() / plan.targetCalories).coerceIn(0f, 1f)
                            else 0f
                        },
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedButton(
                            onClick = {
                                onAddWater(selectedDate, 250)
                                performActionHaptic(view)
                            },
                            modifier = Modifier.minTouchTarget()
                        ) {
                            Text("${meta.waterMl}ml +250")
                        }
                        OutlinedButton(
                            onClick = {
                                onToggleFast()
                                performActionHaptic(view)
                            },
                            modifier = Modifier.minTouchTarget()
                        ) {
                            val fastText = settings.fastingStartAt?.let { start ->
                                val hrs = ((System.currentTimeMillis() - start) / 3_600_000.0)
                                "${"%.1f".format(hrs)}/${settings.fastingGoalHours}h"
                            } ?: "Start fast"
                            Text(fastText)
                        }
                    }
                }
            }
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                listOf("normal" to "Normal", "partial" to "Partial", "fasted" to "Fasted").forEach { (id, label) ->
                    FilterChip(
                        selected = meta.status == id,
                        onClick = {
                            onSetDayStatus(selectedDate, id)
                            performActionHaptic(view)
                        },
                        label = { Text(label) },
                        modifier = Modifier.minTouchTarget()
                    )
                }
            }
        }

        items(visibleHours, key = { it }) { hour ->
            val hourLogs = dayLogs.filter { it.hour == hour }
            // Same rule as the web Log tab: a meal you logged as separate foods can be kept as a recipe.
            val ungrouped = hourLogs.filter { it.groupId.isNullOrBlank() }
            val hourLabel = when {
                hour == 0 -> "12 AM"
                hour < 12 -> "$hour AM"
                hour == 12 -> "12 PM"
                else -> "${hour - 12} PM"
            }

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = hourLabel,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        IconButton(
                            onClick = { onOpenQuickLog(hour) },
                            modifier = Modifier.minTouchTarget()
                        ) {
                            Icon(Icons.Outlined.Add, contentDescription = "Add food at $hourLabel")
                        }
                        if (ungrouped.size >= 2) {
                            TextButton(
                                onClick = { onSaveRecipe("$hourLabel Meal", ungrouped) },
                                modifier = Modifier.minTouchTarget()
                            ) {
                                Text("Save combo", style = MaterialTheme.typography.labelMedium)
                            }
                        }
                    }
                    if (hourLogs.isNotEmpty()) {
                        Text(
                            text = "${hourLogs.sumOf { it.kcal }} kcal · ${hourLogs.sumOf { it.protein }.roundToInt()}P",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                hourLogs.filter { !it.groupId.isNullOrBlank() }
                    .groupBy { it.groupId!! }
                    .forEach { (groupId, items) ->
                        val isOpen = groupId in expandedGroups
                        val sumKcal = items.sumOf { it.kcal }
                        val sumP = items.sumOf { it.protein }.roundToInt()
                        val sumF = items.sumOf { it.fat }.roundToInt()
                        val sumC = items.sumOf { it.carbs }.roundToInt()
                        val groupTitle = items.firstOrNull()?.groupName ?: "Meal"
                        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
                            Column(modifier = Modifier.padding(start = 14.dp, top = 8.dp, bottom = 8.dp, end = 4.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Column(
                                        modifier = Modifier
                                            .weight(1f)
                                            .clickable {
                                                expandedGroups = if (isOpen) expandedGroups - groupId else expandedGroups + groupId
                                            }
                                    ) {
                                        Text(groupTitle, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                                        Text(
                                            "${items.size} items · ${sumP}P ${sumF}F ${sumC}C",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    Text(
                                        "$sumKcal",
                                        style = MaterialTheme.typography.titleSmall,
                                        modifier = Modifier.padding(horizontal = 8.dp)
                                    )
                                    IconButton(
                                        onClick = {
                                            expandedGroups = if (isOpen) expandedGroups - groupId else expandedGroups + groupId
                                        },
                                        modifier = Modifier.minTouchTarget()
                                    ) {
                                        Icon(
                                            if (isOpen) Icons.Outlined.KeyboardArrowDown else Icons.Outlined.ChevronRight,
                                            contentDescription = if (isOpen) "Collapse $groupTitle" else "Expand $groupTitle"
                                        )
                                    }
                                    IconButton(
                                        onClick = {
                                            onDeleteGroup(items)
                                            performActionHaptic(view, isDestructive = true)
                                        },
                                        modifier = Modifier.minTouchTarget()
                                    ) {
                                        Icon(Icons.Outlined.Close, contentDescription = "Delete $groupTitle")
                                    }
                                }

                                if (isOpen) {
                                    items.forEach { entry ->
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(end = 4.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Text(
                                                "${entry.name} (${entry.quantity} × ${entry.unitLabel})",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.weight(1f)
                                            )
                                            Text(
                                                "${entry.kcal}",
                                                style = MaterialTheme.typography.bodySmall,
                                                modifier = Modifier.padding(horizontal = 8.dp)
                                            )
                                            IconButton(
                                                onClick = {
                                                    onDeleteLog(entry)
                                                    performActionHaptic(view, isDestructive = true)
                                                },
                                                modifier = Modifier.minTouchTarget()
                                            ) {
                                                Icon(Icons.Outlined.Close, contentDescription = "Delete ${entry.name}")
                                            }
                                        }
                                    }
                                    TextButton(
                                        onClick = { onSaveRecipe(groupTitle, items) },
                                        modifier = Modifier.minTouchTarget()
                                    ) {
                                        Text("Save as recipe", style = MaterialTheme.typography.labelMedium)
                                    }
                                }
                            }
                        }
                    }

                ungrouped.forEach { entry ->
                    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 14.dp, top = 8.dp, bottom = 8.dp, end = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(entry.name, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                                Text(
                                    "${entry.quantity} × ${entry.unitLabel} · ${entry.protein.roundToInt()}P ${entry.fat.roundToInt()}F ${entry.carbs.roundToInt()}C",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Text(
                                "${entry.kcal}",
                                style = MaterialTheme.typography.titleSmall,
                                modifier = Modifier.padding(horizontal = 8.dp)
                            )
                            IconButton(
                                onClick = {
                                    onDeleteLog(entry)
                                    performActionHaptic(view, isDestructive = true)
                                },
                                modifier = Modifier.minTouchTarget()
                            ) {
                                Icon(Icons.Outlined.Close, contentDescription = "Delete ${entry.name}")
                            }
                        }
                    }
                }
            }
        }

        item {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                OutlinedButton(
                    onClick = { showAllHours = !showAllHours },
                    modifier = Modifier.minTouchTarget()
                ) {
                    Text(if (showAllHours) "Compact empty hours" else "Show all 18 hours")
                }
            }
        }
    }
}
