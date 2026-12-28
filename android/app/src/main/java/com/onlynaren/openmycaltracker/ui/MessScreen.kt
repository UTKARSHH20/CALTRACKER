package com.onlynaren.openmycaltracker.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.onlynaren.openmycaltracker.data.AppSettings
import com.onlynaren.openmycaltracker.data.FoodItem
import com.onlynaren.openmycaltracker.data.LogEntry
import com.onlynaren.openmycaltracker.engine.scaleMacros
import com.onlynaren.openmycaltracker.engine.searchFoods
import java.time.LocalDate
import java.time.LocalTime
import kotlin.math.roundToInt

private val WEEKDAY_LABELS = listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun")

@Composable
fun MessScreen(
    foods: List<FoodItem>,
    settings: AppSettings,
    onUpdateSettings: (AppSettings) -> Unit,
    onLogEntries: (List<LogEntry>) -> Unit,
    startOnToday: Boolean = false
) {
    val view = LocalView.current
    val today = remember { LocalDate.now() }
    val todayWeekday = today.dayOfWeek.value - 1 // Monday = 0 .. Sunday = 6
    val byId = remember(foods) { foods.associateBy { it.id } }

    var activeSection by remember(startOnToday) {
        mutableStateOf(if (startOnToday) "today" else "edit")
    }
    var selectedWeekday by remember { mutableIntStateOf(todayWeekday) }
    var searchQuery by remember { mutableStateOf("") }
    var checkedIds by remember { mutableStateOf(setOf<String>()) }
    var statusText by remember { mutableStateOf<String?>(null) }

    val menuForSelected = settings.messMenu[selectedWeekday].orEmpty()
    val todayMenu = settings.messMenu[todayWeekday].orEmpty()
    val searchResults = remember(foods, searchQuery) {
        searchFoods(foods, searchQuery, "all").take(25)
    }

    fun updateMenu(day: Int, nextIds: List<String>) {
        val nextMap = settings.messMenu.toMutableMap()
        if (nextIds.isEmpty()) nextMap.remove(day) else nextMap[day] = nextIds
        onUpdateSettings(settings.copy(messMenu = nextMap))
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Text(
                text = "Mess menu",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Medium
            )
        }

        if (statusText != null) {
            item {
                Text(
                    text = statusText!!,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary
                )
            }
        }

        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = activeSection == "today",
                    onClick = { activeSection = "today" },
                    label = { Text("Log today's mess") },
                    modifier = Modifier.minTouchTarget()
                )
                FilterChip(
                    selected = activeSection == "edit",
                    onClick = { activeSection = "edit" },
                    label = { Text("Edit weekday") },
                    modifier = Modifier.minTouchTarget()
                )
            }
        }

        if (activeSection == "today") {
            item {
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = "Today (${WEEKDAY_LABELS[todayWeekday]})",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Medium
                        )
                        if (todayMenu.isEmpty()) {
                            Text(
                                text = "No menu for today yet. Switch to Edit weekday to add dishes.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        } else {
                            todayMenu.forEach { id ->
                                val food = byId[id] ?: return@forEach
                                val checked = checkedIds.contains(id)
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            checkedIds = if (checked) checkedIds - id else checkedIds + id
                                        }
                                        .padding(vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Checkbox(
                                        checked = checked,
                                        onCheckedChange = { isChecked ->
                                            checkedIds = if (isChecked) checkedIds + id else checkedIds - id
                                        }
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            Text(
                                                text = food.name,
                                                style = MaterialTheme.typography.bodyMedium,
                                                fontWeight = FontWeight.Medium
                                            )
                                            if (food.estimated) {
                                                Text(
                                                    text = "est.",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                        }
                                        Text(
                                            text = "${food.unitLabel} · ${food.kcal} kcal · ${food.protein.roundToInt()}P",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                            Button(
                                onClick = {
                                    val now = System.currentTimeMillis()
                                    val hr = LocalTime.now().hour
                                    val entries = todayMenu.filter { checkedIds.contains(it) }.mapIndexedNotNull { idx, id ->
                                        val f = byId[id] ?: return@mapIndexedNotNull null
                                        val scaled = scaleMacros(f, 1.0, "standard")
                                        LogEntry(
                                            id = "log_${now}_$idx",
                                            date = today.toString(),
                                            hour = hr,
                                            foodId = f.id,
                                            name = f.name,
                                            unitLabel = f.unitLabel,
                                            quantity = 1.0,
                                            prepStyle = "standard",
                                            kcal = scaled.kcal,
                                            protein = scaled.protein,
                                            carbs = scaled.carbs,
                                            fat = scaled.fat,
                                            fiber = scaled.fiber,
                                            createdAt = now + idx
                                        )
                                    }
                                    if (entries.isNotEmpty()) {
                                        onLogEntries(entries)
                                        performActionHaptic(view)
                                        statusText = "Logged ${entries.size} dish(es)"
                                        checkedIds = emptySet()
                                    }
                                },
                                enabled = todayMenu.any { checkedIds.contains(it) },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .minTouchTarget()
                            ) {
                                Text("Log selected dishes")
                            }
                        }
                    }
                }
            }
        } else {
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    WEEKDAY_LABELS.forEachIndexed { idx, label ->
                        FilterChip(
                            selected = selectedWeekday == idx,
                            onClick = { selectedWeekday = idx },
                            label = { Text(label) },
                            modifier = Modifier.minTouchTarget()
                        )
                    }
                }
            }

            item {
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "${WEEKDAY_LABELS[selectedWeekday]} dishes (${menuForSelected.size})",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Medium
                        )
                        if (menuForSelected.isEmpty()) {
                            Text(
                                text = "No dishes added for ${WEEKDAY_LABELS[selectedWeekday]}.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        } else {
                            menuForSelected.forEach { id ->
                                val food = byId[id] ?: return@forEach
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = food.name,
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.Medium
                                        )
                                        Text(
                                            text = "${food.unitLabel} · ${food.kcal} kcal",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    IconButton(
                                        onClick = {
                                            updateMenu(selectedWeekday, menuForSelected.filterNot { it == id })
                                        },
                                        modifier = Modifier.minTouchTarget()
                                    ) {
                                        Icon(Icons.Outlined.Close, contentDescription = "Remove ${food.name}")
                                    }
                                }
                            }
                        }
                    }
                }
            }

            item {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text("Search foods to add to ${WEEKDAY_LABELS[selectedWeekday]}") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            items(searchResults.filterNot { menuForSelected.contains(it.id) }, key = { it.id }) { food ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .minTouchTarget()
                        .clickable {
                            updateMenu(selectedWeekday, menuForSelected + food.id)
                            performActionHaptic(view)
                        }
                        .padding(vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = food.name,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium
                            )
                            if (food.estimated) {
                                Text(
                                    text = "est.",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        Text(
                            text = "${food.unitLabel} · ${food.kcal} kcal",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Text(
                        text = "Add +",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outline)
            }
        }
    }
}
