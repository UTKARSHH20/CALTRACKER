package com.onlynaren.openmycaltracker.ui

import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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

/**
 * Mess menu: two jobs, "log today's dishes" and "edit the week", separated by a
 * segmented control instead of two stacked chip rows. Dish rows are the same
 * shape in both modes so the screen does not jump when you switch.
 */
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

    val checkedKcal = todayMenu.filter { checkedIds.contains(it) }
        .mapNotNull { byId[it] }
        .sumOf { it.kcal }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            CalScreenTitle(eyebrow = "Kitchen", title = "Mess menu")
        }

        item {
            CalSegmented(
                options = listOf("today" to "Log today", "edit" to "Edit the week"),
                value = activeSection,
                onSelect = {
                    activeSection = it
                    statusText = null
                },
                modifier = Modifier.fillMaxWidth()
            )
        }

        if (statusText != null) {
            item {
                Text(
                    statusText!!,
                    style = CalType.caption,
                    color = Cal.accent,
                    modifier = Modifier.padding(horizontal = 4.dp)
                )
            }
        }

        if (activeSection == "today") {
            item {
                CalCard(hero = todayMenu.isNotEmpty()) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.Bottom
                        ) {
                            Column {
                                CalEyebrow("Today · ${WEEKDAY_LABELS[todayWeekday]}")
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    if (todayMenu.isEmpty()) "No dishes yet" else "$checkedKcal kcal selected",
                                    style = CalType.title,
                                    color = Cal.text
                                )
                            }
                            if (todayMenu.isNotEmpty()) {
                                Text(
                                    "${checkedIds.size}/${todayMenu.size}",
                                    style = CalType.caption,
                                    color = Cal.secondaryText
                                )
                            }
                        }

                        if (todayMenu.isEmpty()) {
                            CalEmptyState(
                                title = "Today's menu is empty",
                                body = "Switch to Edit the week and add today's dishes once. After that, logging lunch takes one tap.",
                                action = {
                                    CalButton(
                                        label = "Edit ${WEEKDAY_LABELS[todayWeekday]}",
                                        onClick = { activeSection = "edit" },
                                        variant = CalButtonVariant.Secondary,
                                        small = true
                                    )
                                }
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
                                            performActionHaptic(view)
                                        }
                                        .padding(vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    CheckMark(checked)
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            food.name,
                                            style = CalType.sub.copy(fontWeight = FontWeight.Medium),
                                            color = Cal.text
                                        )
                                        Text(
                                            "${food.unitLabel} · ${food.kcal} kcal · ${food.protein.roundToInt()}P",
                                            style = CalType.caption,
                                            color = Cal.secondaryText
                                        )
                                    }
                                    if (food.estimated) {
                                        Text("est.", style = CalType.caption, color = Cal.extras.textMuted)
                                    }
                                }
                            }
                            CalButton(
                                label = if (checkedIds.isEmpty()) "Select dishes to log"
                                else "Log ${checkedIds.size} dishes · $checkedKcal kcal",
                                onClick = {
                                    val now = System.currentTimeMillis()
                                    val hr = LocalTime.now().hour
                                    val entries = todayMenu.filter { checkedIds.contains(it) }
                                        .mapIndexedNotNull { idx, id ->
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
                                        statusText = "Logged ${entries.size} dishes"
                                        checkedIds = emptySet()
                                    }
                                },
                                enabled = checkedIds.isNotEmpty(),
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                }
            }
        } else {
            item {
                CalSegmented(
                    options = WEEKDAY_LABELS.mapIndexed { index, label -> index to label },
                    value = selectedWeekday,
                    onSelect = { selectedWeekday = it },
                    modifier = Modifier.fillMaxWidth()
                )
            }

            item {
                CalCard {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.Bottom
                        ) {
                            Text(
                                "${WEEKDAY_LABELS[selectedWeekday]}'s dishes",
                                style = CalType.headline,
                                color = Cal.text
                            )
                            Text(
                                "${menuForSelected.size}",
                                style = CalType.caption,
                                color = Cal.secondaryText
                            )
                        }
                        if (menuForSelected.isEmpty()) {
                            CalEmptyState(
                                title = "No dishes for ${WEEKDAY_LABELS[selectedWeekday]}",
                                body = "Search below and tap a dish to add it to this weekday's menu."
                            )
                        } else {
                            menuForSelected.forEach { id ->
                                val food = byId[id] ?: return@forEach
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            food.name,
                                            style = CalType.sub.copy(fontWeight = FontWeight.Medium),
                                            color = Cal.text
                                        )
                                        Text(
                                            "${food.unitLabel} · ${food.kcal} kcal",
                                            style = CalType.caption,
                                            color = Cal.secondaryText
                                        )
                                    }
                                    IconButton(
                                        onClick = {
                                            updateMenu(selectedWeekday, menuForSelected.filterNot { it == id })
                                            performActionHaptic(view, isDestructive = true)
                                        },
                                        modifier = Modifier.minTouchTarget()
                                    ) {
                                        Icon(
                                            Icons.Outlined.Close,
                                            contentDescription = "Remove ${food.name}",
                                            tint = Cal.extras.textMuted
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            item {
                CalTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = "Search foods to add",
                    label = "Add to ${WEEKDAY_LABELS[selectedWeekday]}"
                )
            }

            items(searchResults.filterNot { menuForSelected.contains(it.id) }, key = { it.id }) { food ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            updateMenu(selectedWeekday, menuForSelected + food.id)
                            performActionHaptic(view)
                        }
                        .padding(vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                food.name,
                                style = CalType.sub.copy(fontWeight = FontWeight.Medium),
                                color = Cal.text
                            )
                            if (food.estimated) {
                                Text("est.", style = CalType.caption, color = Cal.extras.textMuted)
                            }
                        }
                        Text(
                            "${food.unitLabel} · ${food.kcal} kcal",
                            style = CalType.caption,
                            color = Cal.secondaryText
                        )
                    }
                    Text(
                        "Add",
                        style = CalType.caption.copy(fontWeight = FontWeight.SemiBold),
                        color = Cal.accent
                    )
                }
                CalDivider()
            }
        }
    }
}

/** A round check mark: reads as "selected" without the heavy Material checkbox. */
@Composable
private fun CheckMark(checked: Boolean) {
    val accent = Cal.accent
    val borderColor = Cal.extras.borderStrong
    val soft = Cal.extras.accentSoft
    androidx.compose.foundation.Canvas(modifier = Modifier.size(22.dp)) {
        val radius = size.minDimension / 2f
        drawCircle(color = if (checked) soft else androidx.compose.ui.graphics.Color.Transparent, radius = radius)
        drawCircle(
            color = if (checked) accent else borderColor,
            radius = radius,
            style = androidx.compose.ui.graphics.drawscope.Stroke(width = 1.5.dp.toPx())
        )
        if (checked) {
            val path = androidx.compose.ui.graphics.Path().apply {
                moveTo(size.width * 0.28f, size.height * 0.52f)
                lineTo(size.width * 0.45f, size.height * 0.68f)
                lineTo(size.width * 0.73f, size.height * 0.34f)
            }
            drawPath(
                path = path,
                color = accent,
                style = androidx.compose.ui.graphics.drawscope.Stroke(
                    width = 2.dp.toPx(),
                    cap = androidx.compose.ui.graphics.StrokeCap.Round
                )
            )
        }
    }
}
