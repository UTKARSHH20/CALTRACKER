package com.onlynaren.openmycaltracker.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.onlynaren.openmycaltracker.data.PlanConfig
import com.onlynaren.openmycaltracker.data.UserProfile
import com.onlynaren.openmycaltracker.engine.computeBaselineExpenditure
import com.onlynaren.openmycaltracker.engine.computeMacroTargets
import kotlin.math.roundToInt

/**
 * First run (and the edit-profile path). Three cards in the order a person can
 * answer them, one primary action pinned at the bottom, and no numbers until
 * there is enough to compute them.
 */
@Composable
fun ProfileSetupScreen(
    plan: PlanConfig,
    initialWeightKg: Double?,
    isEditing: Boolean = false,
    onSave: (profile: UserProfile, weightKg: Double, nextPlan: PlanConfig) -> Unit,
    onCancel: (() -> Unit)? = null
) {
    var sex by remember { mutableStateOf(if (isEditing) plan.profile.sex else "") }
    var ageText by remember { mutableStateOf(if (isEditing) plan.profile.age.toString() else "") }
    var heightText by remember { mutableStateOf(if (isEditing) plan.profile.heightCm.toString() else "") }
    var weightText by remember {
        mutableStateOf(if (isEditing && initialWeightKg != null) initialWeightKg.toString() else "")
    }
    var activityLevel by remember { mutableStateOf(if (isEditing) plan.profile.activityLevel else "") }
    var goalType by remember { mutableStateOf(if (isEditing) plan.goalType else "") }

    val ageVal = ageText.toIntOrNull()
    val heightVal = heightText.toIntOrNull()
    val weightVal = weightText.toDoubleOrNull()

    val valid = sex.isNotEmpty() &&
        activityLevel.isNotEmpty() &&
        goalType.isNotEmpty() &&
        ageVal != null && ageVal in 13..100 &&
        heightVal != null && heightVal in 100..250 &&
        weightVal != null && weightVal in 25.0..300.0

    val activityOptions = listOf(
        "sedentary" to "Sedentary" to "Desk most of the day",
        "light" to "Light" to "1–3 workouts a week",
        "moderate" to "Moderate" to "3–5 workouts a week",
        "active" to "Active" to "6–7 workouts a week",
        "athlete" to "Athlete" to "Training twice a day"
    )
    val goalOptions = listOf("lose" to "Lose", "maintain" to "Maintain", "gain" to "Gain")

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Spacer(Modifier.height(8.dp))
        CalEyebrow(if (isEditing) "Profile" else "Welcome")
        Text(
            text = if (isEditing) "Edit profile" else "Set up CALTRACKER",
            style = CalType.title,
            color = Cal.text
        )
        Text(
            text = "Four answers set your daily calorie and macro targets. Everything stays on this phone.",
            style = CalType.sub,
            color = Cal.secondaryText
        )

        CalCard {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text("About you", style = CalType.headline, color = Cal.text)
                CalSegmented(
                    options = listOf("male" to "Male", "female" to "Female"),
                    value = sex,
                    onSelect = { sex = it },
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    CalTextField(
                        value = ageText,
                        onValueChange = { ageText = it },
                        label = "Age",
                        placeholder = "13–100",
                        modifier = Modifier.weight(1f),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
                    )
                    CalTextField(
                        value = heightText,
                        onValueChange = { heightText = it },
                        label = "Height (cm)",
                        placeholder = "100–250",
                        modifier = Modifier.weight(1f),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
                    )
                }
                CalTextField(
                    value = weightText,
                    onValueChange = { weightText = it },
                    label = "Weight (kg)",
                    placeholder = "25–300",
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal)
                )
            }
        }

        CalCard {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text("Activity", style = CalType.headline, color = Cal.text)
                activityOptions.forEach { (pair, hint) ->
                    val (id, label) = pair
                    SelectRow(
                        label = label,
                        hint = hint,
                        selected = activityLevel == id,
                        onClick = { activityLevel = id }
                    )
                }
            }
        }

        CalCard {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text("Goal", style = CalType.headline, color = Cal.text)
                CalSegmented(
                    options = goalOptions,
                    value = goalType,
                    onSelect = { goalType = it },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (isEditing && onCancel != null) {
                CalButton(
                    label = "Cancel",
                    onClick = onCancel,
                    variant = CalButtonVariant.Secondary
                )
            }
            CalButton(
                label = if (isEditing) "Save profile" else "Continue",
                onClick = {
                    if (!valid) return@CalButton
                    val wRounded = ((weightVal!! * 10.0).roundToInt()) / 10.0
                    val profile = UserProfile(
                        sex = sex,
                        age = ageVal!!,
                        heightCm = heightVal!!,
                        activityLevel = activityLevel,
                        workoutType = plan.profile.workoutType
                    )
                    val rate = when (goalType) {
                        "lose" -> -0.35
                        "gain" -> 0.25
                        else -> 0.0
                    }
                    val exp = computeBaselineExpenditure(profile, wRounded)
                    val nextPlan = computeMacroTargets(
                        exp,
                        plan.copy(goalType = goalType, rateKgPerWeek = rate, profile = profile),
                        wRounded
                    )
                    onSave(profile, wRounded, nextPlan)
                },
                enabled = valid,
                modifier = Modifier.weight(1f)
            )
        }
        Text(
            if (valid) "You can change all of this later in Settings."
            else "Fill in every field to continue.",
            style = CalType.caption,
            color = Cal.extras.textMuted
        )
        Spacer(Modifier.height(16.dp))
    }
}

@Composable
private fun SelectRow(label: String, hint: String, selected: Boolean, onClick: () -> Unit) {
    val extras = Cal.extras
    val shape = RoundedCornerShape(CalTokens.radiusControl)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(if (selected) extras.accentSoft else MaterialTheme.colorScheme.surface, shape)
            .border(1.dp, if (selected) extras.accentLine else extras.border, shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                label,
                style = CalType.sub.copy(fontWeight = FontWeight.Medium),
                color = if (selected) Cal.accent else Cal.text
            )
            Text(hint, style = CalType.caption, color = Cal.secondaryText)
        }
        Spacer(Modifier.width(8.dp))
        if (selected) {
            Text(
                "✓",
                style = CalType.sub.copy(fontWeight = FontWeight.SemiBold),
                color = Cal.accent
            )
        }
    }
}
