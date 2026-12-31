package com.onlynaren.openmycaltracker.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.ChevronLeft
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.key
import androidx.compose.ui.graphics.Color
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.onlynaren.openmycaltracker.data.AppSettings
import com.onlynaren.openmycaltracker.data.DayMeta
import com.onlynaren.openmycaltracker.engine.cycledDayTargets
import com.onlynaren.openmycaltracker.data.LogEntry
import com.onlynaren.openmycaltracker.data.PlanConfig
import java.time.LocalDate
import kotlin.math.roundToInt

/**
 * The day, grouped into meals rather than eighteen equal hour rows: each meal
 * carries its own subtotal and one add action, which is what the web log does.
 * "Show all hours" restores the hour-by-hour view for anyone who wants it.
 */
private data class MealSlot(val id: String, val label: String, val hours: IntRange, val addHour: Int)

private val MEALS = listOf(
    MealSlot("breakfast", "Breakfast", 5..10, 8),
    MealSlot("lunch", "Lunch", 11..15, 13),
    MealSlot("snacks", "Snacks", 16..18, 17),
    MealSlot("dinner", "Dinner", 19..23, 20),
    MealSlot("late", "Late night", 0..4, 23)
)

// The width the gesture uncovers before the row is dismissed: the strip the Delete label
// sits in, so the label is revealed by the swipe instead of printed over the row.
private val SwipeActionWidth = 104.dp

private fun hourLabel(hour: Int): String = when {
    hour == 0 -> "12 AM"
    hour < 12 -> "$hour AM"
    hour == 12 -> "12 PM"
    else -> "${hour - 12} PM"
}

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

    val dayTargets = remember(plan, meta.dayType) { cycledDayTargets(plan, meta.dayType) }
    val totalKcal = dayLogs.sumOf { it.kcal }
    val totalP = dayLogs.sumOf { it.protein }.roundToInt()
    val totalF = dayLogs.sumOf { it.fat }.roundToInt()
    val totalC = dayLogs.sumOf { it.carbs }.roundToInt()

    var showAllHours by remember { mutableStateOf(false) }
    var expandedGroups by remember { mutableStateOf(setOf<String>()) }
    val selected = remember(selectedDate) { LocalDate.parse(selectedDate) }
    val loggedHours = remember(dayLogs) { dayLogs.map { it.hour }.toSet() }

    // Swipe an entry left to remove it. The row is keyed so a deleted row's dismiss state can
    // never be inherited by the row that slides up into its place, and the removal goes through
    // the same onDeleteLog the visible button uses, so the undo snackbar is the same one.
    @OptIn(ExperimentalMaterial3Api::class)
    @Composable
    fun entryRow(entry: LogEntry) {
        key(entry.id) {
        val dismissState = rememberSwipeToDismissBoxState(
            confirmValueChange = { value ->
                if (value == SwipeToDismissBoxValue.EndToStart) {
                    performActionHaptic(view, isDestructive = true)
                    onDeleteLog(entry)
                    true
                } else {
                    false
                }
            }
        )
        SwipeToDismissBox(
            state = dismissState,
            enableDismissFromStartToEnd = false,
            backgroundContent = {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(CalTokens.danger),
                    contentAlignment = Alignment.CenterEnd
                ) {
                    // The label keeps its own strip at the end of the row, the width the gesture
                    // reveals. Pinned to the row's edge it sat under the calorie figure and the
                    // close button, so the two read as one garbled string.
                    Box(
                        modifier = Modifier
                            .width(SwipeActionWidth)
                            .fillMaxHeight()
                            .padding(end = 16.dp),
                        contentAlignment = Alignment.CenterEnd
                    ) {
                        Text(
                            "Delete",
                            style = CalType.caption.copy(fontWeight = FontWeight.SemiBold),
                            color = Color.White
                        )
                    }
                }
            }
        ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                // Opaque, in the card's own surface colour. The row has to cover the action
                // behind it until the gesture moves it; a transparent row let the red and its
                // label show through at rest and under the calorie figure during a swipe.
                .background(MaterialTheme.colorScheme.surface)
                .padding(start = 16.dp, top = 2.dp, bottom = 2.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(entry.name, style = CalType.sub.copy(fontWeight = FontWeight.Medium), color = Cal.text)
                Text(
                    "${entry.quantity} × ${entry.unitLabel} · ${entry.protein.roundToInt()}P ${entry.fat.roundToInt()}F ${entry.carbs.roundToInt()}C",
                    style = CalType.caption,
                    color = Cal.secondaryText
                )
            }
            Text(
                "${entry.kcal}",
                style = CalType.caption.copy(fontWeight = FontWeight.SemiBold),
                color = Cal.text,
                textAlign = TextAlign.End,
                modifier = Modifier.width(52.dp)
            )
            IconButton(
                onClick = {
                    onDeleteLog(entry)
                    performActionHaptic(view, isDestructive = true)
                },
                modifier = Modifier.minTouchTarget()
            ) {
                Icon(
                    Icons.Outlined.Close,
                    contentDescription = "Delete ${entry.name}",
                    tint = Cal.extras.textMuted
                )
            }
        }
        }
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            CalScreenTitle(
                eyebrow = selected.dayOfWeek.name.lowercase().replaceFirstChar { it.uppercase() },
                title = if (selectedDate == today) "Today" else
                    "${selected.dayOfMonth} ${selected.month.name.lowercase().replaceFirstChar { it.uppercase() }}",
                action = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            onClick = { onSelectDate(selected.minusDays(1).toString()) },
                            modifier = Modifier.size(40.dp)
                        ) {
                            Icon(
                                Icons.Outlined.ChevronLeft,
                                contentDescription = "Previous day",
                                tint = Cal.secondaryText
                            )
                        }
                        if (selectedDate != today) {
                            CalButton(
                                label = "Today",
                                onClick = { onSelectDate(today) },
                                variant = CalButtonVariant.Secondary,
                                small = true
                            )
                        }
                        IconButton(
                            onClick = { onSelectDate(selected.plusDays(1).toString()) },
                            modifier = Modifier.size(40.dp)
                        ) {
                            Icon(
                                Icons.Outlined.ChevronRight,
                                contentDescription = "Next day",
                                tint = Cal.secondaryText
                            )
                        }
                    }
                }
            )
        }

        item {
            CalCard {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.Bottom
                    ) {
                        Row(verticalAlignment = Alignment.Bottom) {
                            Text("${animatedCount(totalKcal)}", style = CalType.title, color = Cal.text)
                            Spacer(Modifier.width(4.dp))
                            Text(
                                "/ ${dayTargets.kcal} kcal",
                                style = CalType.sub,
                                color = Cal.secondaryText,
                                modifier = Modifier.padding(bottom = 2.dp)
                            )
                        }
                        Text(
                            "${totalP}P · ${totalF}F · ${totalC}C",
                            style = CalType.caption,
                            color = Cal.secondaryText
                        )
                    }
                    CalMeter(
                        value = totalKcal.toDouble(),
                        max = dayTargets.kcal.toDouble(),
                        color = Cal.accent,
                        height = 6.dp
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        CalChip(
                            label = "Water ${meta.waterMl} ml · add 250",
                            selected = false,
                            onClick = {
                                onAddWater(selectedDate, 250)
                                performActionHaptic(view)
                            }
                        )
                        CalChip(
                            label = settings.fastingStartAt?.let { start ->
                                val hrs = (System.currentTimeMillis() - start) / 3_600_000.0
                                "Fast ${"%.1f".format(hrs)}/${settings.fastingGoalHours}h"
                            } ?: "Start fast",
                            selected = settings.fastingStartAt != null,
                            onClick = {
                                onToggleFast()
                                performActionHaptic(view)
                            }
                        )
                    }
                    CalSegmented(
                        options = listOf(
                            "normal" to "Normal",
                            "partial" to "Partial",
                            "fasted" to "Fasted"
                        ),
                        value = meta.status,
                        onSelect = {
                            onSetDayStatus(selectedDate, it)
                            performActionHaptic(view)
                        },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }

        if (dayLogs.isEmpty()) {
            item {
                CalEmptyState(
                    title = "Nothing logged yet",
                    body = "Add what you ate and the day builds itself: calories, macros and the meals you keep coming back to.",
                    action = {
                        CalButton(
                            label = "Log a meal",
                            onClick = { onOpenQuickLog(LocalDate.now().atStartOfDay().let { 8 }) },
                            variant = CalButtonVariant.Primary,
                            small = true
                        )
                    }
                )
            }
        }

        if (!showAllHours) {
            MEALS.forEach { meal ->
                val mealLogs = dayLogs.filter { it.hour in meal.hours }
                if (mealLogs.isEmpty()) {
                    item(key = "empty_${meal.id}") {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    onOpenQuickLog(meal.addHour)
                                    performActionHaptic(view)
                                }
                                .padding(horizontal = 4.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                meal.label,
                                style = CalType.caption.copy(fontWeight = FontWeight.SemiBold),
                                color = Cal.extras.textMuted,
                                modifier = Modifier.width(92.dp)
                            )
                            if (dayLogs.isEmpty()) {
                                // The empty state above already says the day is empty; four more
                                // copies of it read as noise, so the row just offers the Add.
                                Spacer(Modifier.weight(1f))
                            } else {
                                Text(
                                    "Nothing logged",
                                    style = CalType.caption,
                                    color = Cal.extras.textMuted,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            Text(
                                "Add",
                                style = CalType.caption.copy(fontWeight = FontWeight.SemiBold),
                                color = Cal.accent
                            )
                        }
                    }
                } else {
                    item(key = "meal_${meal.id}") {
                        val mealKcal = mealLogs.sumOf { it.kcal }
                        val mealP = mealLogs.sumOf { it.protein }.roundToInt()
                        val ungrouped = mealLogs.filter { it.groupId.isNullOrBlank() }
                        CalCard {
                            Column {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(start = 16.dp, end = 4.dp, top = 10.dp, bottom = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            meal.label,
                                            style = CalType.headline.copy(fontSize = 15.sp, lineHeight = 20.sp),
                                            color = Cal.text
                                        )
                                        Text(
                                            "$mealKcal kcal · ${mealP}P",
                                            style = CalType.caption,
                                            color = Cal.secondaryText
                                        )
                                    }
                                    IconButton(
                                        onClick = {
                                            onOpenQuickLog(meal.addHour)
                                            performActionHaptic(view)
                                        },
                                        modifier = Modifier.minTouchTarget()
                                    ) {
                                        Icon(
                                            Icons.Outlined.Add,
                                            contentDescription = "Add food to ${meal.label}",
                                            tint = Cal.accent
                                        )
                                    }
                                }

                                mealLogs.filter { !it.groupId.isNullOrBlank() }
                                    .groupBy { it.groupId!! }
                                    .forEach { (groupId, items) ->
                                        val isOpen = groupId in expandedGroups
                                        val sumKcal = items.sumOf { it.kcal }
                                        val sumP = items.sumOf { it.protein }.roundToInt()
                                        val sumF = items.sumOf { it.fat }.roundToInt()
                                        val sumC = items.sumOf { it.carbs }.roundToInt()
                                        val groupTitle = items.firstOrNull()?.groupName ?: "Meal"
                                        Column(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 12.dp, vertical = 4.dp)
                                        ) {
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .clickable {
                                                        expandedGroups = if (isOpen) expandedGroups - groupId
                                                        else expandedGroups + groupId
                                                    },
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Icon(
                                                    if (isOpen) Icons.Outlined.KeyboardArrowDown else Icons.Outlined.ChevronRight,
                                                    contentDescription = if (isOpen) "Collapse $groupTitle" else "Expand $groupTitle",
                                                    tint = Cal.extras.textMuted
                                                )
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Text(
                                                        groupTitle,
                                                        style = CalType.sub.copy(fontWeight = FontWeight.Medium),
                                                        color = Cal.text
                                                    )
                                                    Text(
                                                        "${items.size} ${if (items.size == 1) "item" else "items"} · ${sumP}P ${sumF}F ${sumC}C",
                                                        style = CalType.caption,
                                                        color = Cal.secondaryText
                                                    )
                                                }
                                                Text(
                                                    "$sumKcal",
                                                    style = CalType.caption.copy(fontWeight = FontWeight.SemiBold),
                                                    color = Cal.text
                                                )
                                                IconButton(
                                                    onClick = {
                                                        onDeleteGroup(items)
                                                        performActionHaptic(view, isDestructive = true)
                                                    },
                                                    modifier = Modifier.minTouchTarget()
                                                ) {
                                                    Icon(
                                                        Icons.Outlined.Close,
                                                        contentDescription = "Delete $groupTitle",
                                                        tint = Cal.extras.textMuted
                                                    )
                                                }
                                            }
                                            if (isOpen) {
                                                items.forEach { entry -> entryRow(entry) }
                                                CalButton(
                                                    label = "Save as recipe",
                                                    onClick = { onSaveRecipe(groupTitle, items) },
                                                    variant = CalButtonVariant.Ghost,
                                                    small = true
                                                )
                                            }
                                        }
                                    }

                                ungrouped.forEach { entry -> entryRow(entry) }

                                if (ungrouped.size >= 2) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(start = 16.dp, bottom = 6.dp)
                                    ) {
                                        CalButton(
                                            label = "Save ${meal.label.lowercase()} as a combo",
                                            onClick = { onSaveRecipe("${meal.label} Meal", ungrouped) },
                                            variant = CalButtonVariant.Ghost,
                                            small = true
                                        )
                                    }
                                }
                                Spacer(Modifier.height(4.dp))
                            }
                        }
                    }
                }
            }
        } else {
            items(count = 18) { index ->
                val hour = index + 6
                val hourLogs = dayLogs.filter { it.hour == hour }
                val label = hourLabel(hour)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        label,
                        style = CalType.caption,
                        color = if (hourLogs.isEmpty()) Cal.extras.textMuted else Cal.secondaryText,
                        modifier = Modifier.width(64.dp)
                    )
                    if (hourLogs.isEmpty()) {
                        Text(
                            "—",
                            style = CalType.caption,
                            color = Cal.extras.textMuted,
                            modifier = Modifier.weight(1f)
                        )
                    } else {
                        Column(modifier = Modifier.weight(1f)) {
                            hourLogs.forEach { entry -> entryRow(entry) }
                        }
                    }
                    IconButton(
                        onClick = {
                            onOpenQuickLog(hour)
                            performActionHaptic(view)
                        },
                        modifier = Modifier.minTouchTarget()
                    ) {
                        Icon(
                            Icons.Outlined.Add,
                            contentDescription = "Add food at $label",
                            tint = Cal.extras.textMuted
                        )
                    }
                }
                if (hour in loggedHours) CalDivider()
            }
        }

        item {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                CalButton(
                    label = if (showAllHours) "Group into meals" else "Show all hours",
                    onClick = { showAllHours = !showAllHours },
                    variant = CalButtonVariant.Ghost,
                    small = true
                )
            }
        }
    }
}
