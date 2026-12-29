package com.onlynaren.openmycaltracker.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.onlynaren.openmycaltracker.data.PlanConfig
import com.onlynaren.openmycaltracker.data.WeightEntry
import com.onlynaren.openmycaltracker.engine.computeBaselineExpenditure
import com.onlynaren.openmycaltracker.engine.computeMacroTargets
import com.onlynaren.openmycaltracker.engine.computeTrendWeights

/**
 * Plan: the daily target leads, then the goal, then the profile it is derived
 * from. Same order and same primitives as the web plan tab.
 */
@Composable
fun PlanScreen(
    plan: PlanConfig,
    weights: List<WeightEntry>,
    onUpdatePlan: (PlanConfig) -> Unit,
    onRunCheckIn: () -> Unit
) {
    val view = LocalView.current
    val trend = remember(weights) { computeTrendWeights(weights) }
    val refWeight = trend.lastOrNull()?.trendKg ?: (plan.goalWeightKg + 2.0)

    var ageText by remember(plan.profile.age) { mutableStateOf(plan.profile.age.toString()) }
    var heightText by remember(plan.profile.heightCm) { mutableStateOf(plan.profile.heightCm.toString()) }
    var goalWeightText by remember(plan.goalWeightKg) { mutableStateOf(plan.goalWeightKg.toString()) }

    fun recalc(updated: PlanConfig) {
        val exp = computeBaselineExpenditure(updated.profile, refWeight)
        onUpdatePlan(computeMacroTargets(exp, updated, refWeight))
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            CalScreenTitle(
                eyebrow = "Targets",
                title = "Plan",
                action = {
                    CalButton(
                        label = "Check in",
                        onClick = {
                            onRunCheckIn()
                            performActionHaptic(view)
                        },
                        variant = CalButtonVariant.Secondary,
                        small = true
                    )
                }
            )
        }

        item {
            CalCard(hero = true) {
                Column(
                    modifier = Modifier.padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    CalEyebrow("Daily target")
                    Row(verticalAlignment = Alignment.Bottom) {
                        Text("${plan.targetCalories}", style = CalType.display, color = Cal.text)
                        Spacer(Modifier.width(4.dp))
                        Text(
                            "kcal",
                            style = CalType.body,
                            color = Cal.secondaryText,
                            modifier = Modifier.padding(bottom = 4.dp)
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        MacroTarget("Protein", plan.targetProtein, CalTokens.macroProtein)
                        MacroTarget("Fat", plan.targetFat, CalTokens.macroFat)
                        MacroTarget("Carbs", plan.targetCarbs, CalTokens.macroCarbs)
                    }
                    Text(
                        "Recalculated from your trend weight whenever you change the goal or run a check-in.",
                        style = CalType.caption,
                        color = Cal.extras.textMuted
                    )
                }
            }
        }

        item {
            CalCard {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text("Goal", style = CalType.headline, color = Cal.text)
                    CalSegmented(
                        options = listOf("lose" to "Lose", "maintain" to "Maintain", "gain" to "Gain"),
                        value = plan.goalType,
                        onSelect = { goal ->
                            val rate = when (goal) {
                                "lose" -> -0.35
                                "gain" -> 0.25
                                else -> 0.0
                            }
                            recalc(plan.copy(goalType = goal, rateKgPerWeek = rate))
                            performActionHaptic(view)
                        },
                        modifier = Modifier.fillMaxWidth()
                    )

                    CalTextField(
                        value = goalWeightText,
                        onValueChange = { raw ->
                            goalWeightText = raw
                            val n = raw.toDoubleOrNull()
                            if (n != null && n in 35.0..300.0) {
                                recalc(plan.copy(goalWeightKg = n))
                            }
                        },
                        label = "Goal weight (kg)",
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal)
                    )

                    if (plan.goalType != "maintain") {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("Rate", style = CalType.caption, color = Cal.secondaryText)
                            Text(
                                "${"%.2f".format(plan.rateKgPerWeek)} kg / week",
                                style = CalType.caption.copy(fontWeight = FontWeight.SemiBold),
                                color = Cal.text
                            )
                        }
                        val rates = if (plan.goalType == "lose") {
                            listOf(-0.2, -0.35, -0.5, -0.75)
                        } else {
                            listOf(0.15, 0.25, 0.4, 0.5)
                        }
                        CalSegmented(
                            options = rates.map { rate ->
                                rate to "${if (rate > 0) "+" else ""}${"%.2f".format(rate)}"
                            },
                            value = rates.minByOrNull { kotlin.math.abs(it - plan.rateKgPerWeek) } ?: rates[1],
                            onSelect = { recalc(plan.copy(rateKgPerWeek = it)) },
                            modifier = Modifier.fillMaxWidth()
                        )
                        Text(
                            if (plan.goalType == "lose") "kg per week. Slower is easier to hold; 0.35 is a steady deficit."
                            else "kg per week. A smaller surplus keeps the gain mostly lean.",
                            style = CalType.caption,
                            color = Cal.extras.textMuted
                        )
                    }
                }
            }
        }

        item {
            CalCard {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text("Profile", style = CalType.headline, color = Cal.text)
                    CalSegmented(
                        options = listOf("male" to "Male", "female" to "Female"),
                        value = plan.profile.sex,
                        onSelect = { sex ->
                            recalc(plan.copy(profile = plan.profile.copy(sex = sex)))
                            performActionHaptic(view)
                        },
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        CalTextField(
                            value = ageText,
                            onValueChange = { raw ->
                                ageText = raw
                                val n = raw.toIntOrNull()
                                if (n != null && n in 13..95) {
                                    recalc(plan.copy(profile = plan.profile.copy(age = n)))
                                }
                            },
                            label = "Age",
                            modifier = Modifier.weight(1f),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
                        )
                        CalTextField(
                            value = heightText,
                            onValueChange = { raw ->
                                heightText = raw
                                val n = raw.toIntOrNull()
                                if (n != null && n in 110..230) {
                                    recalc(plan.copy(profile = plan.profile.copy(heightCm = n)))
                                }
                            },
                            label = "Height (cm)",
                            modifier = Modifier.weight(1f),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MacroTarget(label: String, grams: Int, color: androidx.compose.ui.graphics.Color) {
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            androidx.compose.foundation.layout.Box(
                modifier = Modifier
                    .size(8.dp)
                    .background(color, androidx.compose.foundation.shape.RoundedCornerShape(50))
            )
            Spacer(Modifier.width(6.dp))
            Text(label, style = CalType.caption, color = Cal.secondaryText)
        }
        Text(
            "${grams}g",
            style = CalType.sub.copy(fontWeight = FontWeight.SemiBold),
            color = Cal.text
        )
    }
}
