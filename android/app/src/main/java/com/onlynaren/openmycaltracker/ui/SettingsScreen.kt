package com.onlynaren.openmycaltracker.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.TextButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.material3.AlertDialog
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.onlynaren.openmycaltracker.data.AppSettings
import com.onlynaren.openmycaltracker.data.FoodItem
import com.onlynaren.openmycaltracker.data.PlanConfig
import com.onlynaren.openmycaltracker.engine.parseNutritionText
import com.onlynaren.openmycaltracker.data.HealthConnectManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import kotlin.math.max
import kotlin.math.roundToInt

@Composable
fun SettingsScreen(
    settings: AppSettings,
    plan: PlanConfig,
    customFoods: List<FoodItem>,
    onAddCustomFood: (FoodItem) -> Unit,
    onDeleteCustomFood: (String) -> Unit,
    onUpdateSettings: (AppSettings) -> Unit,
    onUpdatePlan: (PlanConfig) -> Unit,
    onEditProfile: () -> Unit,
    onExportJson: (String?) -> String,
    onExportCsv: () -> String,
    onImportJson: (String, String?) -> String,
    // Photo scanning: the on switch and the model live in AppSettings; the API key is kept on its
    // own so it never travels inside a backup.
    photoScanKey: String = "",
    onSavePhotoScanKey: (String) -> Unit = {}
) {
    val context = LocalContext.current
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    var statusText by remember { mutableStateOf<String?>(null) }
    // The Health Connect writer breakdown, opened by a long press on the title: the only way to
    // see which app is actually writing the calories without holding the phone.
    var healthReport by remember { mutableStateOf<String?>(null) }
    var passphrase by remember { mutableStateOf("") }
    var pendingExport by remember { mutableStateOf<String?>(null) }
    var backupBusy by remember { mutableStateOf(false) }
    var startWeightText by remember(settings.startWeightKg) {
        mutableStateOf(settings.startWeightKg?.toString() ?: "")
    }

    // Custom food builder state
    var editingFoodId by remember { mutableStateOf<String?>(null) }
    var cfWords by remember { mutableStateOf("") }
    var cfName by remember { mutableStateOf("") }
    var cfNameManual by remember { mutableStateOf(false) }
    var cfUnit by remember { mutableStateOf("1 serving") }
    var cfGrams by remember { mutableStateOf("100") }
    var cfKcal by remember { mutableStateOf("") }
    var cfP by remember { mutableStateOf("") }
    var cfF by remember { mutableStateOf("") }
    var cfC by remember { mutableStateOf("") }

    fun resetCustomFoodForm() {
        editingFoodId = null
        cfWords = ""
        cfName = ""
        cfNameManual = false
        cfUnit = "1 serving"
        cfGrams = "100"
        cfKcal = ""
        cfP = ""
        cfF = ""
        cfC = ""
    }

    fun applyCfWords(input: String) {
        cfWords = input
        val parsed = parseNutritionText(input)
        parsed.kcal?.let { cfKcal = it.toString() }
        parsed.protein?.let { cfP = it.toString() }
        parsed.fat?.let { cfF = it.toString() }
        parsed.carbs?.let { cfC = it.toString() }
        if (parsed.name != null && !cfNameManual) cfName = parsed.name
        parsed.gramsPerUnit?.let { cfGrams = it.toString() }
        parsed.unitLabel?.let { cfUnit = it }
    }

    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        val text = pendingExport
        pendingExport = null
        if (uri != null && text != null) {
            runCatching {
                context.contentResolver.openOutputStream(uri)?.use { out ->
                    out.write(text.toByteArray(Charsets.UTF_8))
                }
                onUpdateSettings(settings.copy(lastBackupAt = System.currentTimeMillis()))
                performActionHaptic(view)
                statusText = if (passphrase.isBlank()) "Backup exported" else "Encrypted backup exported"
            }.onFailure {
                statusText = "Export failed"
            }
        }
    }

    val csvLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("text/csv")
    ) { uri ->
        if (uri != null) {
            runCatching {
                val csv = onExportCsv()
                context.contentResolver.openOutputStream(uri)?.use { out ->
                    out.write(csv.toByteArray(Charsets.UTF_8))
                }
                performActionHaptic(view)
                statusText = "Log CSV exported"
            }.onFailure {
                statusText = "CSV export failed"
            }
        }
    }

    fun startExport() {
        if (backupBusy) return
        backupBusy = true
        val pass = passphrase.trim().ifEmpty { null }
        val fileName = "caltracker-backup-${LocalDate.now()}${if (pass == null) "" else ".enc"}.json"
        scope.launch {
            // Encrypting at 600k PBKDF2 rounds takes a moment; keep it off the main thread.
            val result = withContext(Dispatchers.Default) { runCatching { onExportJson(pass) } }
            backupBusy = false
            result.onSuccess { text ->
                pendingExport = text
                exportLauncher.launch(fileName)
            }.onFailure { error ->
                statusText = error.message ?: "Export failed"
            }
        }
    }

    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            backupBusy = true
            val pass = passphrase.trim().ifEmpty { null }
            scope.launch {
                val result = withContext(Dispatchers.Default) {
                    runCatching {
                        val text = context.contentResolver.openInputStream(uri)
                            ?.bufferedReader()
                            ?.use { it.readText() }
                            ?: ""
                        onImportJson(text, pass)
                    }
                }
                backupBusy = false
                result.onSuccess { message ->
                    performActionHaptic(view)
                    statusText = message
                }.onFailure { error ->
                    statusText = error.message ?: "Import failed"
                }
            }
        }
    }

    // Long press the title for the Health Connect writer breakdown: which app wrote today's
    // calorie and step records, with the package name as Health Connect reports it, so a writer
    // we cannot name shows up plainly instead of behind a label.
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        healthReport?.let { report ->
            item {
                HealthSourcesCard(report = report, onDismiss = { healthReport = null })
            }
        }

        item {
            CalScreenTitle(
                eyebrow = "App",
                title = "Settings",
                modifier = Modifier.pointerInput(Unit) {
                    detectTapGestures(
                        onLongPress = {
                            performActionHaptic(view)
                            scope.launch {
                                healthReport = if (!HealthConnectManager.isAvailable(context)) {
                                    "Health Connect is not available on this device."
                                } else {
                                    HealthConnectManager.originReportText(context, LocalDate.now())
                                }
                            }
                        }
                    )
                }
            )
        }

        item {
            PhotoScanSettingsCard(
                settings = settings,
                apiKey = photoScanKey,
                onUpdateSettings = onUpdateSettings,
                onSaveKey = onSavePhotoScanKey
            )
        }

        if (statusText != null) {
            item {
                Text(statusText!!, style = CalType.caption, color = Cal.accent)
            }
        }

        item {
            CalCard {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Reminder", style = CalType.headline, color = Cal.text)
                            Spacer(Modifier.height(2.dp))
                            Text(
                                "One nudge a day to log what you ate.",
                                style = CalType.caption,
                                color = Cal.secondaryText
                            )
                        }
                        Switch(
                            checked = settings.reminderEnabled,
                            onCheckedChange = { on ->
                                onUpdateSettings(settings.copy(reminderEnabled = on))
                                performActionHaptic(view)
                            }
                        )
                    }
                    if (settings.reminderEnabled) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text("Time", style = CalType.caption, color = Cal.secondaryText)
                            Spacer(Modifier.weight(1f))
                            TextButton(onClick = { onUpdateSettings(settings.copy(reminderMinuteOfDay = shiftReminder(settings.reminderMinuteOfDay, -15))) }) {
                                Text("-15")
                            }
                            Text(
                                formatReminderTime(settings.reminderMinuteOfDay),
                                style = CalType.sub.copy(fontWeight = FontWeight.SemiBold),
                                color = Cal.text
                            )
                            TextButton(onClick = { onUpdateSettings(settings.copy(reminderMinuteOfDay = shiftReminder(settings.reminderMinuteOfDay, 15))) }) {
                                Text("+15")
                            }
                        }
                    }
                }
            }
        }

        item {
            CalCard {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Appearance", style = CalType.headline, color = Cal.text)
                    CalSegmented(
                        options = listOf("dark" to "Dark", "light" to "Light", "system" to "System"),
                        value = settings.themeMode,
                        onSelect = { onUpdateSettings(settings.copy(themeMode = it)) },
                        modifier = Modifier.fillMaxWidth()
                    )
                    CalSegmented(
                        options = listOf(
                            "amber" to "Amber",
                            "sage" to "Sage",
                            "copper" to "Copper",
                            "slate" to "Slate"
                        ),
                        value = settings.accentColor,
                        onSelect = { onUpdateSettings(settings.copy(accentColor = it)) },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }

        item {
            CalCard {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Starting state", style = CalType.headline, color = Cal.text)
                    OutlinedTextField(
                        value = startWeightText,
                        onValueChange = { startWeightText = it },
                        label = { Text("Start weight (kg)") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = {
                                val sw = startWeightText.toDoubleOrNull()
                                if (sw != null && sw in 25.0..300.0) {
                                    onUpdateSettings(
                                        settings.copy(
                                            startWeightKg = sw,
                                            startDate = settings.startDate ?: LocalDate.now().toString()
                                        )
                                    )
                                    performActionHaptic(view)
                                    statusText = "Saved starting weight"
                                }
                            },
                            modifier = Modifier.minTouchTarget()
                        ) {
                            Text("Save starting weight")
                        }
                        OutlinedButton(
                            onClick = onEditProfile,
                            modifier = Modifier.minTouchTarget()
                        ) {
                            Text("Edit profile")
                        }
                    }
                }
            }
        }

        item {
            CalCard {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Where data stores", style = CalType.headline, color = Cal.text)
                    Text(
                        "Stored 100% locally in app-private storage (0 permissions, 0 internet access).",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = passphrase,
                        onValueChange = { passphrase = it },
                        label = { Text("Backup passphrase (optional)") },
                        supportingText = {
                            Text(
                                "Encrypts the export. Leave it empty for a plain JSON file. " +
                                    "The same passphrase restores a backup made in the web app."
                            )
                        },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = { startExport() },
                            enabled = !backupBusy,
                            modifier = Modifier
                                .weight(1f)
                                .minTouchTarget()
                        ) {
                            Text(if (passphrase.isBlank()) "Export JSON" else "Export encrypted")
                        }
                        OutlinedButton(
                            onClick = { importLauncher.launch(arrayOf("application/json", "*/*")) },
                            enabled = !backupBusy,
                            modifier = Modifier
                                .weight(1f)
                                .minTouchTarget()
                        ) {
                            Text("Import JSON")
                        }
                    }
                    OutlinedButton(
                        onClick = { csvLauncher.launch("openmycaltracker-logs-${LocalDate.now()}.csv") },
                        modifier = Modifier
                            .fillMaxWidth()
                            .minTouchTarget()
                    ) {
                        Text("Export logs as CSV")
                    }
                }
            }
        }

        item {
            val pVal = cfP.toDoubleOrNull() ?: 0.0
            val fVal = cfF.toDoubleOrNull() ?: 0.0
            val cVal = cfC.toDoubleOrNull() ?: 0.0
            val kVal = cfKcal.toDoubleOrNull() ?: 0.0
            val hasAnyMacro = kVal > 0.0 || pVal > 0.0 || fVal > 0.0 || cVal > 0.0
            val computedKcal = if (kVal > 0.0) kVal.roundToInt() else (pVal * 4.0 + cVal * 4.0 + fVal * 9.0).roundToInt()
            val canSave = cfName.isNotBlank() && hasAnyMacro

            CalCard {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        "Add custom food (${customFoods.size} saved)",
                        style = CalType.headline,
                        color = Cal.text
                    )
                    OutlinedTextField(
                        value = cfWords,
                        onValueChange = { applyCfWords(it) },
                        label = { Text("Quick fill with words (auto-separates kcal, P, F, C)") },
                        placeholder = { Text("Chicken breast 100g: 165 calories, 31 g protein, 3.6–4 g fat, 0 g carbs") },
                        minLines = 2,
                        maxLines = 4,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = cfName,
                        onValueChange = {
                            cfName = it
                            cfNameManual = it.isNotBlank()
                        },
                        label = { Text("Food name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = cfUnit,
                            onValueChange = { cfUnit = it },
                            label = { Text("Serving label") },
                            singleLine = true,
                            modifier = Modifier.weight(2f)
                        )
                        OutlinedTextField(
                            value = cfGrams,
                            onValueChange = { cfGrams = it },
                            label = { Text("Grams") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = cfKcal,
                            onValueChange = { cfKcal = it },
                            label = { Text("kcal") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = cfP,
                            onValueChange = { cfP = it },
                            label = { Text("P (g)") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = cfF,
                            onValueChange = { cfF = it },
                            label = { Text("F (g)") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = cfC,
                            onValueChange = { cfC = it },
                            label = { Text("C (g)") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (editingFoodId != null) {
                            OutlinedButton(
                                onClick = { resetCustomFoodForm() },
                                modifier = Modifier.minTouchTarget()
                            ) {
                                Text("Cancel")
                            }
                        }
                        Button(
                            onClick = {
                                val gramsPerUnit = max(1.0, cfGrams.toDoubleOrNull() ?: 100.0)
                                val isEditing = editingFoodId != null
                                val item = FoodItem(
                                    id = editingFoodId ?: "custom_${System.currentTimeMillis()}",
                                    name = cfName.trim(),
                                    category = "pan_indian",
                                    unitLabel = cfUnit.trim().ifEmpty { "1 serving" },
                                    gramsPerUnit = gramsPerUnit,
                                    kcal = computedKcal,
                                    protein = pVal,
                                    carbs = cVal,
                                    fat = fVal,
                                    isCustom = true
                                )
                                onAddCustomFood(item)
                                performActionHaptic(view)
                                statusText = if (isEditing) "Updated ${item.name}" else "Saved ${item.name} to local library"
                                resetCustomFoodForm()
                            },
                            enabled = canSave,
                            modifier = Modifier
                                .weight(1f)
                                .minTouchTarget()
                        ) {
                            Text(if (editingFoodId != null) "Update custom food" else "Save to local library")
                        }
                    }

                    if (customFoods.isNotEmpty()) {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outline)
                        customFoods.forEach { food ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .minTouchTarget()
                                    .clickable {
                                        editingFoodId = food.id
                                        cfWords = ""
                                        cfName = food.name
                                        cfNameManual = true
                                        cfUnit = food.unitLabel
                                        cfGrams = food.gramsPerUnit.roundToInt().toString()
                                        cfKcal = food.kcal.toString()
                                        cfP = food.protein.toString()
                                        cfF = food.fat.toString()
                                        cfC = food.carbs.toString()
                                    }
                                    .padding(vertical = 4.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(food.name, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                                    Text(
                                        "${food.kcal} kcal · ${food.unitLabel} · ${food.protein}P ${food.fat}F ${food.carbs}C",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                IconButton(
                                    onClick = {
                                        onDeleteCustomFood(food.id)
                                        if (editingFoodId == food.id) resetCustomFoodForm()
                                        performActionHaptic(view, isDestructive = true)
                                        statusText = "Removed ${food.name}"
                                    },
                                    modifier = Modifier.minTouchTarget()
                                ) {
                                    Icon(Icons.Outlined.Close, contentDescription = "Delete ${food.name}")
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * The Health Connect writer breakdown, shown inline under the title so it renders in the app's own
 * window (a dialog draws in a separate window and cannot be captured by the render harness) and so
 * one screenshot holds the whole list.
 */
@Composable
fun HealthSourcesCard(report: String, onDismiss: () -> Unit) {
    CalCard {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Health Connect writers", style = CalType.headline, color = Cal.text)
                TextButton(onClick = onDismiss) { Text("Close") }
            }
            Text(
                report,
                style = CalType.caption,
                color = Cal.secondaryText,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 420.dp)
                    .verticalScroll(rememberScrollState())
            )
        }
    }
}

/** The reminder time as a 24-hour clock, which is how the rest of the app writes times. */
internal fun formatReminderTime(minuteOfDay: Int): String {
    val m = minuteOfDay.coerceIn(0, 24 * 60 - 1)
    return "%02d:%02d".format(m / 60, m % 60)
}

/** Step the reminder time by a quarter of an hour, wrapping around midnight. */
internal fun shiftReminder(minuteOfDay: Int, deltaMinutes: Int): Int {
    val next = (minuteOfDay + deltaMinutes) % (24 * 60)
    return if (next < 0) next + 24 * 60 else next
}
