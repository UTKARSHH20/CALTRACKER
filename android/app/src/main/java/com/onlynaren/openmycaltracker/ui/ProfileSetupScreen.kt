package com.onlynaren.openmycaltracker.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.onlynaren.openmycaltracker.data.PlanConfig
import com.onlynaren.openmycaltracker.data.UserProfile
import com.onlynaren.openmycaltracker.engine.computeBaselineExpenditure
import com.onlynaren.openmycaltracker.engine.computeMacroTargets
import kotlin.math.roundToInt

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
        "sedentary" to "Sedentary",
        "light" to "Light (1–3x/wk)",
        "moderate" to "Moderate (3–5x/wk)",
        "active" to "Active (6–7x/wk)",
        "athlete" to "Athlete"
    )
    val goalOptions = listOf(
        "lose" to "Lose",
        "maintain" to "Maintain",
        "gain" to "Gain"
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Spacer(Modifier.height(8.dp))
        Text(
            text = if (isEditing) "Edit profile" else "Welcome to CALTRACKER",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Medium
        )
        Text(
            text = "Enter your details so we can calculate your daily calorie and macro targets.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text("Sex", style = MaterialTheme.typography.titleSmall)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("male" to "Male", "female" to "Female").forEach { (id, label) ->
                        FilterChip(
                            selected = sex == id,
                            onClick = { sex = id },
                            label = { Text(label) },
                            modifier = Modifier
                                .weight(1f)
                                .minTouchTarget()
                        )
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = ageText,
                        onValueChange = { ageText = it },
                        label = { Text("Age") },
                        placeholder = { Text("13–100") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = heightText,
                        onValueChange = { heightText = it },
                        label = { Text("Height (cm)") },
                        placeholder = { Text("100–250") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f)
                    )
                }

                OutlinedTextField(
                    value = weightText,
                    onValueChange = { weightText = it },
                    label = { Text("Weight (kg)") },
                    placeholder = { Text("25–300") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.fillMaxWidth()
                )

                Text("Activity level", style = MaterialTheme.typography.titleSmall)
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    activityOptions.forEach { (id, label) ->
                        FilterChip(
                            selected = activityLevel == id,
                            onClick = { activityLevel = id },
                            label = { Text(label) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .minTouchTarget()
                        )
                    }
                }

                Text("Goal", style = MaterialTheme.typography.titleSmall)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    goalOptions.forEach { (id, label) ->
                        FilterChip(
                            selected = goalType == id,
                            onClick = { goalType = id },
                            label = { Text(label) },
                            modifier = Modifier
                                .weight(1f)
                                .minTouchTarget()
                        )
                    }
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (isEditing && onCancel != null) {
                OutlinedButton(
                    onClick = onCancel,
                    modifier = Modifier.minTouchTarget()
                ) {
                    Text("Cancel")
                }
            }
            Button(
                onClick = {
                    if (!valid) return@Button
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
                        plan.copy(
                            goalType = goalType,
                            rateKgPerWeek = rate,
                            profile = profile
                        ),
                        wRounded
                    )
                    onSave(profile, wRounded, nextPlan)
                },
                enabled = valid,
                modifier = Modifier
                    .weight(1f)
                    .minTouchTarget()
            ) {
                Text(if (isEditing) "Save profile" else "Continue")
            }
        }
        Spacer(Modifier.height(16.dp))
    }
}
