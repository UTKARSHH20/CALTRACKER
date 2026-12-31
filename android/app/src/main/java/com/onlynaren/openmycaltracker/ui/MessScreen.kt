package com.onlynaren.openmycaltracker.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.AlertDialog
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.onlynaren.openmycaltracker.data.AppSettings
import com.onlynaren.openmycaltracker.data.FoodItem
import com.onlynaren.openmycaltracker.data.LogEntry
import com.onlynaren.openmycaltracker.data.MessDish
import com.onlynaren.openmycaltracker.data.MessMeal
import com.onlynaren.openmycaltracker.data.MessMenu
import java.time.LocalDate

/**
 * The mess menu, as the week the app reads from: seven days by four meals, each meal a card that
 * opens into its dishes. This screen owns the menu (a dish or a calorie figure is changed here);
 * the dashboard shows today's meals from the same week.
 */
@Composable
fun MessScreen(
    settings: AppSettings,
    onUpdateSettings: (AppSettings) -> Unit,
    onLogEntries: (List<LogEntry>) -> Unit,
    startOnToday: Boolean = false,
    today: LocalDate = LocalDate.now(),
    // The food list, so a pasted dish can take its kcal from a food the app already knows.
    foods: List<FoodItem> = emptyList(),
    // The photo reader's key, for scanning the board. Empty until he adds one in Settings.
    photoScanKey: String = ""
) {
    val week = remember(settings.messWeekJson) { MessMenu.week(settings) }
    val todayWeekday = today.dayOfWeek.value - 1
    var selectedDay by remember(startOnToday) { mutableIntStateOf(todayWeekday) }
    var pasteOpen by remember { mutableStateOf(false) }
    var scanOpen by remember { mutableStateOf(false) }
    val meals = week[selectedDay].orEmpty()
    val dayKcal = meals.values.sumOf { it.kcalFor(true) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            CalScreenTitle(eyebrow = "Kitchen", title = "Mess menu")
        }

        item {
            Text(
                MessMenu.POSTER_NOTE,
                style = CalType.caption,
                color = Cal.secondaryText
            )
        }

        item {
            CalSegmented(
                options = MessMenu.WEEKDAY_LABELS.mapIndexed { index, label -> index to label },
                value = selectedDay,
                onSelect = { selectedDay = it },
                modifier = Modifier.fillMaxWidth()
            )
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "${MessMenu.WEEKDAY_LABELS[selectedDay]}${if (selectedDay == todayWeekday) " · today" else ""}",
                    style = CalType.headline,
                    color = Cal.text
                )
                Text(
                    "${meals.size} meals · about $dayKcal kcal",
                    style = CalType.caption.copy(fontWeight = FontWeight.Medium),
                    color = Cal.secondaryText
                )
            }
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                CalButton(
                    label = "Replace a meal",
                    onClick = { pasteOpen = true },
                    variant = CalButtonVariant.Ghost,
                    small = true
                )
                CalButton(
                    label = "Reset the week",
                    onClick = { onUpdateSettings(settings.copy(messWeekJson = "")) },
                    variant = CalButtonVariant.Ghost,
                    small = true
                )
                Spacer(Modifier.weight(1f))
                CalButton(
                    label = "Scan the board",
                    onClick = { scanOpen = true },
                    variant = CalButtonVariant.Ghost,
                    small = true
                )
            }
        }

        if (scanOpen) {
            item {
                MessBoardScanDialog(
                    apiKey = photoScanKey,
                    foods = foods,
                    model = settings.photoScanModel,
                    onDismiss = { scanOpen = false },
                    onApply = { week ->
                        onUpdateSettings(settings.copy(messWeekJson = MessMenu.encode(week)))
                        scanOpen = false
                    }
                )
            }
        }

        item {
            MessDayMeals(
                dayIndex = selectedDay,
                meals = meals,
                editable = true,
                logDate = if (selectedDay == todayWeekday) today else today,
                onLogEntries = onLogEntries,
                onUpdateMeal = { mealKey, meal ->
                    val nextWeek = MessMenu.copyMeal(week, selectedDay, mealKey, meal)
                    onUpdateSettings(settings.copy(messWeekJson = MessMenu.encode(nextWeek)))
                }
            )
        }

        if (pasteOpen) {
            item {
                PasteMealDialog(
                    foods = foods,
                    initialMeal = MessMenu.MEAL_KEYS.first(),
                    onDismiss = { pasteOpen = false },
                    onReplace = { mealKey, dishes ->
                        val nextWeek = MessMenu.copyMeal(
                            week, selectedDay, mealKey, MessMeal(dishes = dishes)
                        )
                        onUpdateSettings(settings.copy(messWeekJson = MessMenu.encode(nextWeek)))
                        pasteOpen = false
                    }
                )
            }
        }

        item {
            Spacer(Modifier.height(8.dp))
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    "Sweets are left out of this menu, and so is the Wednesday dinner line struck through on the poster.",
                    style = CalType.caption,
                    color = Cal.extras.textMuted
                )
                Text(
                    "Tap a dish to leave it out; Edit dishes changes a dish or its figure. A logged meal goes in as one group, and every entry stays editable in the log.",
                    style = CalType.caption,
                    color = Cal.extras.textMuted
                )
            }
        }
    }
}

/** Paste a meal as text: the way a new menu reaches him is a list, not a form. */
@Composable
private fun PasteMealDialog(
    foods: List<FoodItem>,
    initialMeal: String,
    onDismiss: () -> Unit,
    onReplace: (mealKey: String, dishes: List<MessDish>) -> Unit
) {
    var mealKey by remember { mutableStateOf(initialMeal) }
    var text by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Replace a meal") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                CalSegmented(
                    options = MessMenu.MEAL_KEYS.map { it to MessMenu.label(it) },
                    value = mealKey,
                    onSelect = { mealKey = it },
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    label = { Text("One dish a line") },
                    placeholder = { Text("Poha 180\nIdli 70\nSambar 90") },
                    minLines = 4,
                    modifier = Modifier.fillMaxWidth()
                )
                Text(
                    "A number on a line is its kcal. Without one, the dish takes the figure from the food list if the name matches, and 0 if it does not.",
                    style = CalType.caption,
                    color = Cal.extras.textMuted
                )
            }
        },
        confirmButton = {
            CalButton(
                label = "Replace",
                onClick = {
                    val dishes = MessMenu.parseDishLines(text, foods, System.currentTimeMillis())
                    if (dishes.isNotEmpty()) onReplace(mealKey, dishes)
                },
                small = true
            )
        },
        dismissButton = {
            CalButton(label = "Cancel", variant = CalButtonVariant.Ghost, onClick = onDismiss, small = true)
        }
    )
}
