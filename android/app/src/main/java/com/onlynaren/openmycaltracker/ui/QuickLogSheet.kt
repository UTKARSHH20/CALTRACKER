package com.onlynaren.openmycaltracker.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.foundation.layout.size
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.onlynaren.openmycaltracker.data.COMBO_PRESETS
import com.onlynaren.openmycaltracker.data.ComboItem
import com.onlynaren.openmycaltracker.data.FoodItem
import com.onlynaren.openmycaltracker.data.LogEntry
import com.onlynaren.openmycaltracker.data.RemoteFoods
import com.onlynaren.openmycaltracker.data.SavedRecipe
import com.onlynaren.openmycaltracker.engine.parseNutritionText
import com.onlynaren.openmycaltracker.engine.scaleMacros
import com.onlynaren.openmycaltracker.engine.searchFoods
import kotlinx.coroutines.launch
import kotlin.math.max
import kotlin.math.roundToInt

private val DISCRETE_UNIT_RE = Regex(
    """\b(scoop|egg|eggs|piece|pieces|slice|slices|cup|glass|pack|biscuit|biscuits|sandwich|idli|dosa|roti|paratha|vada|samosa|chapati|banana|burger|pizza|pie|roll|wrap|nuggets|fries|wings|puff|bar|can)\b""",
    RegexOption.IGNORE_CASE
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QuickLogSheet(
    foods: List<FoodItem>,
    recipes: List<SavedRecipe>,
    selectedDate: String,
    initialHour: Int,
    onDismiss: () -> Unit,
    onLogEntries: (List<LogEntry>) -> Unit,
    onAddCustomFood: (FoodItem) -> Unit,
    onDeleteRecipe: (String) -> Unit
) {
    val view = LocalView.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()

    var mode by remember { mutableStateOf("search") }
    var query by remember { mutableStateOf("") }
    var category by remember { mutableStateOf("all") }
    var selectedFood by remember { mutableStateOf<FoodItem?>(null) }
    var portionMode by remember { mutableStateOf("grams") }
    var gramsText by remember { mutableStateOf("100") }
    var qtyText by remember { mutableStateOf("1") }
    var prepStyle by remember { mutableStateOf("standard") }
    var statusText by remember { mutableStateOf<String?>(null) }

    // Quick add & word-parser state
    var qaWords by remember { mutableStateOf("") }
    var qaName by remember { mutableStateOf("") }
    var qaNameManual by remember { mutableStateOf(false) }
    var qaUnit by remember { mutableStateOf("1 serving") }
    var qaGrams by remember { mutableStateOf("100") }
    var qaKcal by remember { mutableStateOf("") }
    var qaP by remember { mutableStateOf("") }
    var qaF by remember { mutableStateOf("") }
    var qaC by remember { mutableStateOf("") }
    var saveToLibrary by remember { mutableStateOf(true) }
    var qaError by remember { mutableStateOf<String?>(null) }

    // Worldwide search (Open Food Facts). Nothing leaves the device until the user taps
    // "Search online" or looks up a barcode, and a chosen food is cached into the local library.
    var remoteFoods by remember { mutableStateOf<List<FoodItem>>(emptyList()) }
    var remoteState by remember { mutableStateOf("idle") } // idle | loading | done | error
    var remoteError by remember { mutableStateOf<String?>(null) }
    var barcodeOpen by remember { mutableStateOf(false) }
    var barcodeText by remember { mutableStateOf("") }
    var barcodeBusy by remember { mutableStateOf(false) }
    var barcodeMsg by remember { mutableStateOf<String?>(null) }

    fun pick(item: FoodItem) {
        selectedFood = item
        val preferUnit = DISCRETE_UNIT_RE.containsMatchIn(item.unitLabel)
        portionMode = if (preferUnit) "unit" else "grams"
        gramsText = item.gramsPerUnit.roundToInt().toString()
        qtyText = "1"
        prepStyle = "standard"
    }

    fun resetQuickAdd() {
        qaWords = ""
        qaName = ""
        qaNameManual = false
        qaUnit = "1 serving"
        qaGrams = "100"
        qaKcal = ""
        qaP = ""
        qaF = ""
        qaC = ""
        qaError = null
    }

    fun applyWords(input: String) {
        qaWords = input
        qaError = null
        val parsed = parseNutritionText(input)
        parsed.kcal?.let { qaKcal = it.toString() }
        parsed.protein?.let { qaP = it.toString() }
        parsed.fat?.let { qaF = it.toString() }
        parsed.carbs?.let { qaC = it.toString() }
        if (parsed.name != null && !qaNameManual) qaName = parsed.name
        parsed.gramsPerUnit?.let { qaGrams = it.toString() }
        parsed.unitLabel?.let { qaUnit = it }
    }

    val results = remember(foods, query, category) { searchFoods(foods, query, category) }
    val foodsById = remember(foods) { foods.associateBy { it.id } }

    // Logs every food in a combo or a saved recipe at the sheet's hour, sharing one group id and
    // the meal name, so the day shows it as one meal the way the web app does.
    fun logItems(name: String, items: List<ComboItem>) {
        val now = System.currentTimeMillis()
        val groupId = "grp_${now}_${(1000..9999).random()}"
        val entries = items.mapIndexedNotNull { index, item ->
            val comboFood = foodsById[item.foodId] ?: return@mapIndexedNotNull null
            val comboMacros = scaleMacros(comboFood, item.quantity, item.prepStyle)
            LogEntry(
                id = "log_${now}_$index",
                date = selectedDate,
                hour = initialHour,
                groupId = groupId,
                groupName = name,
                foodId = comboFood.id,
                name = comboFood.name,
                unitLabel = comboFood.unitLabel,
                quantity = item.quantity,
                prepStyle = item.prepStyle,
                kcal = comboMacros.kcal,
                protein = comboMacros.protein,
                carbs = comboMacros.carbs,
                fat = comboMacros.fat,
                fiber = comboMacros.fiber,
                createdAt = now + index
            )
        }
        if (entries.isEmpty()) {
            statusText = "This meal's foods are not in the library"
            return
        }
        onLogEntries(entries)
        performActionHaptic(view)
        onDismiss()
    }
    val categories = remember {
        listOf(
            "all" to "All",
            "south_breakfast" to "Breakfast",
            "south_sides" to "Sides",
            "rice_meals" to "Rice/Meals",
            "pan_indian" to "Pan-Indian",
            "fast_food" to "Fast Food",
            "snacks_beverages" to "Snacks",
            "staples_protein" to "Protein"
        )
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        val food = selectedFood
        if (food != null) {
            val grams = max(1.0, gramsText.toDoubleOrNull() ?: food.gramsPerUnit)
            val unitQty = max(0.25, qtyText.toDoubleOrNull() ?: 1.0)
            val qty = if (portionMode == "grams") grams / max(1.0, food.gramsPerUnit) else unitQty
            val scaled = scaleMacros(food, qty, prepStyle)
            val displayUnit = if (portionMode == "grams") "${grams.roundToInt()}g" else food.unitLabel
            val displayQty = if (portionMode == "grams") 1.0 else unitQty

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                TextButton(
                    onClick = { selectedFood = null },
                    modifier = Modifier.minTouchTarget()
                ) {
                    Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = null)
                    Text(" Back to search")
                }

                Text(food.name, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Medium)
                Text(
                    "Base serving: ${food.unitLabel} (${food.gramsPerUnit.roundToInt()}g)",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                if (food.source != null) {
                    Text(
                        "Source: ${food.source}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = portionMode == "grams",
                        onClick = { portionMode = "grams" },
                        label = { Text("Grams (g)") },
                        modifier = Modifier.minTouchTarget()
                    )
                    FilterChip(
                        selected = portionMode == "unit",
                        onClick = { portionMode = "unit" },
                        label = { Text("Unit") },
                        modifier = Modifier.minTouchTarget()
                    )
                }

                if (portionMode == "grams") {
                    OutlinedTextField(
                        value = gramsText,
                        onValueChange = { gramsText = it },
                        label = { Text("Grams (g)") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        listOf(50, 100, 150, 200).forEach { g ->
                            FilterChip(
                                selected = gramsText == g.toString(),
                                onClick = { gramsText = g.toString() },
                                label = { Text("${g}g") },
                                modifier = Modifier.minTouchTarget()
                            )
                        }
                    }
                } else {
                    OutlinedTextField(
                        value = qtyText,
                        onValueChange = { qtyText = it },
                        label = { Text("Quantity (${food.unitLabel})") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        listOf("0.5", "1", "1.5", "2", "3").forEach { q ->
                            FilterChip(
                                selected = qtyText == q,
                                onClick = { qtyText = q },
                                label = { Text("${q}x") },
                                modifier = Modifier.minTouchTarget()
                            )
                        }
                    }
                }

                if (food.prepScalable) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        listOf("home" to "Home", "standard" to "Standard", "restaurant" to "Hotel").forEach { (id, label) ->
                            FilterChip(
                                selected = prepStyle == id,
                                onClick = { prepStyle = id },
                                label = { Text(label) },
                                modifier = Modifier.minTouchTarget()
                            )
                        }
                    }
                }

                Text(
                    "${scaled.kcal} kcal · ${scaled.protein.roundToInt()}P ${scaled.fat.roundToInt()}F ${scaled.carbs.roundToInt()}C",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Medium
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            // Keep an Open Food Facts food in the local library, so it works offline
                            // from now on and the log entry's foodId resolves in future searches.
                            if (food.source == RemoteFoods.SOURCE) onAddCustomFood(food)
                            onLogEntries(
                                listOf(
                                    LogEntry(
                                        id = "log_${System.currentTimeMillis()}",
                                        date = selectedDate,
                                        hour = initialHour,
                                        foodId = food.id,
                                        name = food.name,
                                        unitLabel = displayUnit,
                                        quantity = displayQty,
                                        prepStyle = prepStyle,
                                        kcal = scaled.kcal,
                                        protein = scaled.protein,
                                        carbs = scaled.carbs,
                                        fat = scaled.fat,
                                        fiber = scaled.fiber,
                                        createdAt = System.currentTimeMillis()
                                    )
                                )
                            )
                            performActionHaptic(view)
                            statusText = "Added ${food.name}"
                            selectedFood = null
                        },
                        modifier = Modifier.minTouchTarget()
                    ) {
                        Text("Add & more")
                    }

                    Button(
                        onClick = {
                            if (food.source == RemoteFoods.SOURCE) onAddCustomFood(food)
                            onLogEntries(
                                listOf(
                                    LogEntry(
                                        id = "log_${System.currentTimeMillis()}",
                                        date = selectedDate,
                                        hour = initialHour,
                                        foodId = food.id,
                                        name = food.name,
                                        unitLabel = displayUnit,
                                        quantity = displayQty,
                                        prepStyle = prepStyle,
                                        kcal = scaled.kcal,
                                        protein = scaled.protein,
                                        carbs = scaled.carbs,
                                        fat = scaled.fat,
                                        fiber = scaled.fiber,
                                        createdAt = System.currentTimeMillis()
                                    )
                                )
                            )
                            performActionHaptic(view)
                            onDismiss()
                        },
                        modifier = Modifier
                            .weight(1f)
                            .minTouchTarget()
                    ) {
                        Text("Log ${scaled.kcal} kcal")
                    }
                }
                Spacer(Modifier.height(16.dp))
            }
        } else {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 600.dp)
                    .padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (statusText != null) {
                    Text(
                        text = statusText!!,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(
                        selected = mode == "search",
                        onClick = { mode = "search" },
                        label = { Text("Search") },
                        modifier = Modifier.minTouchTarget()
                    )
                    FilterChip(
                        selected = mode == "quick",
                        onClick = { mode = "quick" },
                        label = { Text("Quick add") },
                        modifier = Modifier.minTouchTarget()
                    )
                    FilterChip(
                        selected = mode == "combos",
                        onClick = { mode = "combos" },
                        label = { Text("Combos") },
                        modifier = Modifier.minTouchTarget()
                    )
                }

                if (mode == "search") {
                    OutlinedTextField(
                        value = query,
                        onValueChange = { query = it },
                        placeholder = { Text("Search idli, dosa, kfc, pizza, burger, choco pie") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedButton(
                            onClick = {
                                val terms = query.trim()
                                if (terms.length < 2) {
                                    statusText = "Type at least two letters to search online"
                                } else {
                                    statusText = null
                                    remoteState = "loading"
                                    remoteError = null
                                    scope.launch {
                                        try {
                                            remoteFoods = RemoteFoods.search(terms)
                                            remoteState = "done"
                                        } catch (e: Exception) {
                                            remoteFoods = emptyList()
                                            remoteState = "error"
                                            remoteError =
                                                "No connection to Open Food Facts. Your local foods still work offline."
                                        }
                                    }
                                }
                            },
                            enabled = remoteState != "loading",
                            modifier = Modifier.minTouchTarget()
                        ) {
                            if (remoteState == "loading") {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp
                                )
                            } else {
                                Text("Search online")
                            }
                        }
                        OutlinedButton(
                            onClick = {
                                barcodeOpen = !barcodeOpen
                                barcodeMsg = null
                            },
                            modifier = Modifier.minTouchTarget()
                        ) {
                            Text("Barcode")
                        }
                    }

                    if (remoteError != null) {
                        Text(
                            remoteError!!,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    if (barcodeOpen) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            OutlinedTextField(
                                value = barcodeText,
                                onValueChange = { barcodeText = it },
                                label = { Text("Barcode number") },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                modifier = Modifier.weight(1f)
                            )
                            Button(
                                onClick = {
                                    val code = RemoteFoods.normalizeBarcode(barcodeText)
                                    if (code == null) {
                                        barcodeMsg = "Enter the 8 to 14 digits printed under the barcode."
                                    } else {
                                        barcodeBusy = true
                                        barcodeMsg = null
                                        scope.launch {
                                            try {
                                                val found = RemoteFoods.lookupBarcode(code)
                                                if (found != null) {
                                                    barcodeOpen = false
                                                    barcodeText = ""
                                                    pick(found)
                                                } else {
                                                    barcodeMsg =
                                                        "Open Food Facts has no product with that barcode. Quick add still works."
                                                }
                                            } catch (e: Exception) {
                                                barcodeMsg = "No connection to Open Food Facts."
                                            } finally {
                                                barcodeBusy = false
                                            }
                                        }
                                    }
                                },
                                enabled = !barcodeBusy && barcodeText.isNotBlank(),
                                modifier = Modifier.minTouchTarget()
                            ) {
                                Text(if (barcodeBusy) "Looking" else "Find")
                            }
                        }
                        if (barcodeMsg != null) {
                            Text(
                                barcodeMsg!!,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        categories.forEach { (id, label) ->
                            FilterChip(
                                selected = category == id,
                                onClick = { category = id },
                                label = { Text(label) },
                                modifier = Modifier.minTouchTarget()
                            )
                        }
                    }

                    if (results.isEmpty() && remoteFoods.isEmpty()) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 20.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                "No match found for \"${query.trim()}\".",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            if (query.isNotBlank()) {
                                Button(
                                    onClick = {
                                        qaName = query.trim()
                                        qaNameManual = true
                                        saveToLibrary = true
                                        mode = "quick"
                                    },
                                    modifier = Modifier.minTouchTarget()
                                ) {
                                    Text("Quick add \"${query.trim()}\"")
                                }
                            }
                        }
                    } else {
                        LazyColumn(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            if (remoteFoods.isNotEmpty()) {
                                item {
                                    Text(
                                        "From Open Food Facts (${remoteFoods.size})",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(vertical = 6.dp)
                                    )
                                }
                                items(remoteFoods, key = { "off_" + it.id }) { item ->
                                    FoodResultRow(item) { pick(item) }
                                    HorizontalDivider(color = MaterialTheme.colorScheme.outline)
                                }
                                item { Spacer(Modifier.height(6.dp)) }
                            }
                            items(results, key = { it.id }) { item ->
                                FoodResultRow(item) { pick(item) }
                                HorizontalDivider(color = MaterialTheme.colorScheme.outline)
                            }
                        }
                    }
                } else if (mode == "quick") {
                    val pVal = qaP.toDoubleOrNull() ?: 0.0
                    val fVal = qaF.toDoubleOrNull() ?: 0.0
                    val cVal = qaC.toDoubleOrNull() ?: 0.0
                    val kVal = qaKcal.toDoubleOrNull() ?: 0.0
                    val hasAnyMacro = kVal > 0.0 || pVal > 0.0 || fVal > 0.0 || cVal > 0.0
                    val computedKcal = if (kVal > 0.0) kVal.roundToInt() else (pVal * 4.0 + cVal * 4.0 + fVal * 9.0).roundToInt()
                    val gramsPerUnit = max(1.0, qaGrams.toDoubleOrNull() ?: 100.0)
                    val unitLabel = qaUnit.trim().ifEmpty { "1 serving" }
                    val canSaveLib = qaName.isNotBlank() && hasAnyMacro

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedTextField(
                            value = qaWords,
                            onValueChange = { applyWords(it) },
                            label = { Text("Add with words (auto-fills kcal, P, F, C)") },
                            placeholder = { Text("165 calories, 31 g of protein, 3.6–4 g of fat, and 0 g of carbs") },
                            minLines = 2,
                            maxLines = 4,
                            modifier = Modifier.fillMaxWidth()
                        )

                        OutlinedTextField(
                            value = qaName,
                            onValueChange = {
                                qaName = it
                                qaNameManual = it.isNotBlank()
                            },
                            label = { Text("Meal / food name") },
                            placeholder = { Text("e.g. Chicken Breast, KFC Zinger") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedTextField(
                                value = qaKcal,
                                onValueChange = { qaKcal = it },
                                label = { Text("Calories (kcal)") },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                modifier = Modifier.weight(1f)
                            )
                            OutlinedTextField(
                                value = qaP,
                                onValueChange = { qaP = it },
                                label = { Text("Protein (g)") },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                modifier = Modifier.weight(1f)
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedTextField(
                                value = qaF,
                                onValueChange = { qaF = it },
                                label = { Text("Fat (g)") },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                modifier = Modifier.weight(1f)
                            )
                            OutlinedTextField(
                                value = qaC,
                                onValueChange = { qaC = it },
                                label = { Text("Carbs (g)") },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                modifier = Modifier.weight(1f)
                            )
                        }

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { saveToLibrary = !saveToLibrary },
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(
                                checked = saveToLibrary,
                                onCheckedChange = { saveToLibrary = it }
                            )
                            Text(
                                "Also save to local food library",
                                style = MaterialTheme.typography.bodySmall
                            )
                        }

                        if (saveToLibrary) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedTextField(
                                    value = qaUnit,
                                    onValueChange = { qaUnit = it },
                                    label = { Text("Serving label") },
                                    singleLine = true,
                                    modifier = Modifier.weight(2f)
                                )
                                OutlinedTextField(
                                    value = qaGrams,
                                    onValueChange = { qaGrams = it },
                                    label = { Text("Grams") },
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }

                        if (qaError != null) {
                            Text(
                                qaError!!,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedButton(
                                onClick = {
                                    if (!hasAnyMacro) {
                                        qaError = "Enter calories or at least one macro"
                                        return@OutlinedButton
                                    }
                                    if (qaName.isBlank()) {
                                        qaError = "Enter a food name to save to local library"
                                        return@OutlinedButton
                                    }
                                    val custom = FoodItem(
                                        id = "custom_${System.currentTimeMillis()}",
                                        name = qaName.trim(),
                                        category = "pan_indian",
                                        unitLabel = unitLabel,
                                        gramsPerUnit = gramsPerUnit,
                                        kcal = computedKcal,
                                        protein = pVal,
                                        carbs = cVal,
                                        fat = fVal,
                                        isCustom = true
                                    )
                                    onAddCustomFood(custom)
                                    performActionHaptic(view)
                                    statusText = "Saved ${custom.name} ($computedKcal kcal) to local library"
                                    resetQuickAdd()
                                },
                                enabled = canSaveLib,
                                modifier = Modifier.minTouchTarget()
                            ) {
                                Text("Save to local")
                            }

                            Button(
                                onClick = {
                                    if (!hasAnyMacro) {
                                        qaError = "Enter calories or at least one macro"
                                        return@Button
                                    }
                                    val custom = if (saveToLibrary && qaName.isNotBlank()) {
                                        FoodItem(
                                            id = "custom_${System.currentTimeMillis()}",
                                            name = qaName.trim(),
                                            category = "pan_indian",
                                            unitLabel = unitLabel,
                                            gramsPerUnit = gramsPerUnit,
                                            kcal = computedKcal,
                                            protein = pVal,
                                            carbs = cVal,
                                            fat = fVal,
                                            isCustom = true
                                        ).also { onAddCustomFood(it) }
                                    } else null

                                    onLogEntries(
                                        listOf(
                                            LogEntry(
                                                id = "log_${System.currentTimeMillis()}",
                                                date = selectedDate,
                                                hour = initialHour,
                                                foodId = custom?.id ?: "quick_add",
                                                name = custom?.name ?: qaName.trim().ifEmpty { "Quick Add" },
                                                unitLabel = custom?.unitLabel ?: unitLabel,
                                                quantity = 1.0,
                                                prepStyle = "standard",
                                                kcal = computedKcal,
                                                protein = pVal,
                                                carbs = cVal,
                                                fat = fVal,
                                                createdAt = System.currentTimeMillis()
                                            )
                                        )
                                    )
                                    performActionHaptic(view)
                                    resetQuickAdd()
                                    onDismiss()
                                },
                                enabled = hasAnyMacro,
                                modifier = Modifier
                                    .weight(1f)
                                    .minTouchTarget()
                            ) {
                                Text(if (saveToLibrary && qaName.isNotBlank()) "Save & log" else "Log quick add")
                            }
                        }
                        Spacer(Modifier.height(16.dp))
                    }
                } else {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            "1-tap combos",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        COMBO_PRESETS.forEach { preset ->
                            val totals = preset.items.mapNotNull { item ->
                                foodsById[item.foodId]?.let { comboFood ->
                                    scaleMacros(comboFood, item.quantity, item.prepStyle)
                                }
                            }
                            val comboKcal = totals.sumOf { it.kcal }
                            val comboP = totals.sumOf { it.protein }.roundToInt()
                            val comboF = totals.sumOf { it.fat }.roundToInt()
                            val comboC = totals.sumOf { it.carbs }.roundToInt()
                            Card(
                                colors = CardDefaults.cardColors(
                                    containerColor = MaterialTheme.colorScheme.surfaceVariant
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { logItems(preset.name, preset.items) }
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(12.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            preset.name,
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.Medium
                                        )
                                        Text(
                                            preset.subtitle,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        Text(
                                            "${preset.items.size} items · ${comboP}P ${comboF}F ${comboC}C",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    Text("$comboKcal", style = MaterialTheme.typography.titleSmall)
                                }
                            }
                        }
                        if (recipes.isNotEmpty()) {
                            Text(
                                "Your saved recipes",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(top = 8.dp)
                            )
                            recipes.forEach { recipe ->
                                val recipeTotals = recipe.items.mapNotNull { item ->
                                    foodsById[item.foodId]?.let { recipeFood ->
                                        scaleMacros(recipeFood, item.quantity, item.prepStyle)
                                    }
                                }
                                val recipeKcal = recipeTotals.sumOf { it.kcal }
                                Card(
                                    colors = CardDefaults.cardColors(
                                        containerColor = MaterialTheme.colorScheme.surfaceVariant
                                    ),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable {
                                                logItems(
                                                    recipe.name,
                                                    recipe.items.map {
                                                        ComboItem(it.foodId, it.quantity, it.prepStyle)
                                                    }
                                                )
                                            }
                                            .padding(start = 12.dp, top = 12.dp, bottom = 12.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                recipe.name,
                                                style = MaterialTheme.typography.bodyMedium,
                                                fontWeight = FontWeight.Medium
                                            )
                                            Text(
                                                "${recipe.items.size} items",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        Text("$recipeKcal", style = MaterialTheme.typography.titleSmall)
                                        IconButton(
                                            onClick = { onDeleteRecipe(recipe.id) },
                                            modifier = Modifier.minTouchTarget()
                                        ) {
                                            Icon(
                                                Icons.Outlined.Close,
                                                contentDescription = "Delete recipe ${recipe.name}"
                                            )
                                        }
                                    }
                                }
                            }
                        }
                        Spacer(Modifier.height(16.dp))
                    }
                }
            }
        }
    }
}

/** One search result row, shared by the local library and the worldwide results. */
@Composable
private fun FoodResultRow(item: FoodItem, onPick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .minTouchTarget()
            .clickable(onClick = onPick)
            .padding(vertical = 10.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    item.name,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium
                )
                if (item.estimated) {
                    Text(
                        "est.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (item.isCustom) {
                    Text(
                        if (item.source == RemoteFoods.SOURCE) "OFF" else "Local",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
            Text(
                "${item.unitLabel} · ${item.protein}P ${item.fat}F ${item.carbs}C",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Text("${item.kcal}", style = MaterialTheme.typography.titleSmall)
    }
}
