package com.onlynaren.openmycaltracker.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.onlynaren.openmycaltracker.data.LogEntry
import com.onlynaren.openmycaltracker.data.MessDish
import com.onlynaren.openmycaltracker.data.MessMeal
import com.onlynaren.openmycaltracker.data.MessMenu
import java.time.LocalDate
import kotlin.math.roundToInt

/**
 * One day of mess meals, as four cards.
 *
 * The same composable draws the Mess tab and the dashboard's Today's mess card, so a meal looks and
 * logs the same in both places: tap a meal to open it, every dish comes ticked, Rice or Roti picks
 * the staple the poster lists as an alternative, and one button logs the whole meal as one group.
 *
 * With [editable] the open card also edits its own dishes (kcal, remove, add), which is what makes
 * the Mess tab the place the menu lives.
 */
@Composable
fun MessDayMeals(
    dayIndex: Int,
    meals: Map<String, MessMeal>,
    editable: Boolean,
    logDate: LocalDate,
    onLogEntries: (List<LogEntry>) -> Unit,
    onUpdateMeal: (mealKey: String, meal: MessMeal) -> Unit,
    modifier: Modifier = Modifier,
    showHint: Boolean = true
) {
    val view = LocalView.current
    var openMeal by remember(dayIndex) { mutableStateOf<String?>(null) }
    var editingMeal by remember(dayIndex) { mutableStateOf<String?>(null) }
    val riceByMeal = remember(dayIndex) { mutableStateMapOf<String, Boolean>() }
    val checkedByMeal = remember(dayIndex) { mutableStateMapOf<String, Set<String>>() }
    val loggedByMeal = remember(dayIndex) { mutableStateMapOf<String, Int>() }

    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        MessMenu.MEAL_KEYS.forEach { mealKey ->
            val meal = meals[mealKey]
            val rice = riceByMeal[mealKey] ?: true
            val open = openMeal == mealKey
            val editing = editable && editingMeal == mealKey
            val dishes = meal?.dishesFor(rice).orEmpty()
            val total = dishes.sumOf { it.kcal }
            val checked = checkedByMeal[mealKey] ?: dishes.map { it.id }.toSet()
            val checkedKcal = dishes.filter { checked.contains(it.id) }.sumOf { it.kcal }
            val loggedKcal = loggedByMeal[mealKey]

            fun toggleOpen() {
                if (open) {
                    openMeal = null
                    editingMeal = null
                } else {
                    openMeal = mealKey
                    checkedByMeal[mealKey] = dishes.map { it.id }.toSet()
                }
                performActionHaptic(view)
            }

            CalCard(onClick = if (open) null else ({ toggleOpen() })) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    MessMenu.label(mealKey),
                                    style = CalType.headline,
                                    color = Cal.text
                                )
                                if (meal != null && meal.hasStapleChoice) {
                                    Text(
                                        if (rice) "rice" else "roti",
                                        style = CalType.caption,
                                        color = Cal.extras.textMuted
                                    )
                                }
                            }
                            Spacer(Modifier.height(3.dp))
                            Text(
                                when {
                                    loggedKcal != null -> "Logged $loggedKcal kcal"
                                    dishes.isEmpty() -> "No dishes on the menu"
                                    else -> "${dishes.size} dishes · estimate"
                                },
                                style = CalType.caption,
                                color = if (loggedKcal != null) Cal.accent else Cal.secondaryText
                            )
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("$total kcal", style = CalType.title, color = Cal.text)
                            Spacer(Modifier.width(8.dp))
                            Text(
                                if (open) "Close" else "Open",
                                style = CalType.caption.copy(fontWeight = FontWeight.SemiBold),
                                color = Cal.accent
                            )
                        }
                    }

                    if (open) {
                        if (meal == null || (meal.dishes.isEmpty() && !meal.hasStapleChoice)) {
                            CalEmptyState(
                                title = "Nothing here yet",
                                body = if (editable) "Add the dishes the mess serves at ${MessMenu.label(mealKey).lowercase()}."
                                else "Open the Mess tab to fill in this meal."
                            )
                        }

                        if (meal != null && meal.hasStapleChoice && !editing) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Text("Rice or roti", style = CalType.caption, color = Cal.secondaryText)
                                CalSegmented(
                                    options = listOf(true to "Rice", false to "Roti"),
                                    value = rice,
                                    onSelect = { chooseRice ->
                                        if (chooseRice != rice) {
                                            val oldStaple = meal.staple(rice)?.id
                                            val newStaple = meal.staple(chooseRice)?.id
                                            val next = checked.toMutableSet()
                                            if (oldStaple != null && next.remove(oldStaple) && newStaple != null) {
                                                next.add(newStaple)
                                            }
                                            riceByMeal[mealKey] = chooseRice
                                            checkedByMeal[mealKey] = next
                                            performActionHaptic(view)
                                        }
                                    },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }

                        if (editing) {
                            MessMealEditor(
                                meal = meal ?: MessMeal(),
                                onChange = { next -> onUpdateMeal(mealKey, next) }
                            )
                        } else if (meal != null) {
                            dishes.forEach { dish ->
                                val isChecked = checked.contains(dish.id)
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            checkedByMeal[mealKey] =
                                                if (isChecked) checked - dish.id else checked + dish.id
                                            performActionHaptic(view)
                                        }
                                        .padding(vertical = 5.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    CheckMark(isChecked)
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            dish.name,
                                            style = CalType.sub.copy(fontWeight = FontWeight.Medium),
                                            color = Cal.text
                                        )
                                        Text(
                                            "${dish.unit} · ${dish.kcal} kcal · ${dish.protein.roundToInt()}P",
                                            style = CalType.caption,
                                            color = Cal.secondaryText
                                        )
                                    }
                                }
                            }
                        }

                        if (editable && meal != null && !editing) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.End
                            ) {
                                CalButton(
                                    label = "Edit dishes",
                                    onClick = { editingMeal = mealKey },
                                    variant = CalButtonVariant.Ghost,
                                    small = true
                                )
                            }
                        }

                        if (!editing) {
                            CalButton(
                                label = when {
                                    dishes.isEmpty() -> "Nothing to log"
                                    checked.isEmpty() -> "Select dishes to log"
                                    else -> "Log ${MessMenu.label(mealKey).lowercase()} · $checkedKcal kcal"
                                },
                                onClick = {
                                    val chosen = dishes.filter { checked.contains(it.id) }
                                    if (chosen.isNotEmpty()) {
                                        onLogEntries(
                                            messLogEntries(
                                                dishes = chosen,
                                                mealKey = mealKey,
                                                date = logDate,
                                                hour = MessMenu.MEAL_HOURS[mealKey] ?: 13
                                            )
                                        )
                                        loggedByMeal[mealKey] = chosen.sumOf { it.kcal }
                                        checkedByMeal[mealKey] = emptySet()
                                        openMeal = null
                                        performActionHaptic(view)
                                    }
                                },
                                enabled = checked.isNotEmpty(),
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                }
            }
        }

        if (showHint) {
            Text(
                "Calories are estimates: the mess publishes none. Tap a dish to leave it out of this meal.",
                style = CalType.caption,
                color = Cal.extras.textMuted
            )
        }
    }
}

/** Dish editing for one meal: change a kcal figure, remove a dish, add one. */
@Composable
private fun MessMealEditor(meal: MessMeal, onChange: (MessMeal) -> Unit) {
    val view = LocalView.current
    var newName by remember { mutableStateOf("") }
    var newKcal by remember { mutableStateOf("") }

    fun replaceDish(target: MessDish, next: MessDish) {
        onChange(
            meal.copy(
                dishes = meal.dishes.map { if (it.id == target.id) next else it },
                rice = if (meal.rice?.id == target.id) next else meal.rice,
                roti = if (meal.roti?.id == target.id) next else meal.roti
            )
        )
    }

    fun removeDish(target: MessDish) {
        onChange(
            meal.copy(
                dishes = meal.dishes.filterNot { it.id == target.id },
                rice = if (meal.rice?.id == target.id) null else meal.rice,
                roti = if (meal.roti?.id == target.id) null else meal.roti
            )
        )
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        meal.dishesFor(true).forEach { dish ->
            val tag = when (dish.id) {
                meal.rice?.id -> "rice"
                meal.roti?.id -> "roti"
                else -> null
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        dish.name,
                        style = CalType.sub.copy(fontWeight = FontWeight.Medium),
                        color = Cal.text
                    )
                    Text(
                        listOfNotNull(
                            tag,
                            dish.unit,
                            if (dish.estimated) "estimate" else null
                        ).joinToString(" · "),
                        style = CalType.caption,
                        color = Cal.extras.textMuted
                    )
                }
                CalTextField(
                    value = dish.kcal.toString(),
                    onValueChange = { raw ->
                        val cleaned = raw.filter { it.isDigit() }.take(4)
                        cleaned.toIntOrNull()?.let { kcal ->
                            replaceDish(dish, dish.copy(kcal = kcal))
                        }
                    },
                    modifier = Modifier.width(84.dp),
                    singleLine = true
                )
                IconButton(
                    onClick = {
                        removeDish(dish)
                        performActionHaptic(view, isDestructive = true)
                    },
                    modifier = Modifier.minTouchTarget()
                ) {
                    Icon(
                        Icons.Outlined.Close,
                        contentDescription = "Remove ${dish.name}",
                        tint = Cal.extras.textMuted
                    )
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            CalTextField(
                value = newName,
                onValueChange = { newName = it },
                modifier = Modifier.weight(1f),
                placeholder = "Add a dish"
            )
            CalTextField(
                value = newKcal,
                onValueChange = { newKcal = it.filter { ch -> ch.isDigit() }.take(4) },
                modifier = Modifier.width(84.dp),
                placeholder = "kcal",
                singleLine = true
            )
            CalButton(
                label = "Add",
                onClick = {
                    val kcal = newKcal.toIntOrNull()
                    if (newName.isNotBlank() && kcal != null) {
                        onChange(
                            meal.copy(
                                dishes = meal.dishes + MessMenu.customDish(
                                    name = newName.trim(),
                                    kcal = kcal,
                                    stamp = System.currentTimeMillis()
                                )
                            )
                        )
                        newName = ""
                        newKcal = ""
                        performActionHaptic(view)
                    }
                },
                variant = CalButtonVariant.Secondary,
                small = true,
                enabled = newName.isNotBlank() && newKcal.toIntOrNull() != null
            )
        }

        Text(
            "Change a figure by typing over it. The mess publishes no calories, so these are estimates you can correct.",
            style = CalType.caption,
            color = Cal.extras.textMuted,
            textAlign = TextAlign.Start
        )
    }
}

/** The dishes of one meal as log entries, grouped so the log shows them as one meal. */
fun messLogEntries(
    dishes: List<MessDish>,
    mealKey: String,
    date: LocalDate,
    hour: Int,
    now: Long = System.currentTimeMillis()
): List<LogEntry> {
    val groupId = "mess-${date}-$mealKey-$now"
    val groupName = "Mess ${MessMenu.label(mealKey)}"
    return dishes.mapIndexed { index, dish ->
        LogEntry(
            id = "log_${now}_$index",
            date = date.toString(),
            hour = hour,
            groupId = groupId,
            groupName = groupName,
            foodId = dish.id,
            name = dish.name,
            unitLabel = dish.unit,
            quantity = 1.0,
            prepStyle = "standard",
            kcal = dish.kcal,
            protein = dish.protein,
            carbs = dish.carbs,
            fat = dish.fat,
            fiber = 0.0,
            createdAt = now + index
        )
    }
}

/** A round check mark: reads as "selected" without the heavy Material checkbox. */
@Composable
fun CheckMark(checked: Boolean) {
    val accent = Cal.accent
    val borderColor = Cal.extras.borderStrong
    val soft = Cal.extras.accentSoft
    androidx.compose.foundation.Canvas(modifier = Modifier.size(22.dp)) {
        val radius = size.minDimension / 2f
        drawCircle(
            color = if (checked) soft else androidx.compose.ui.graphics.Color.Transparent,
            radius = radius
        )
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
