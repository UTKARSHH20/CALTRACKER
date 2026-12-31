package com.onlynaren.openmycaltracker.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Base64
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.PhotoCamera
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.FileProvider
import com.onlynaren.openmycaltracker.data.FoodItem
import com.onlynaren.openmycaltracker.data.LogEntry
import com.onlynaren.openmycaltracker.data.PhotoScanError
import com.onlynaren.openmycaltracker.data.ScanItem
import com.onlynaren.openmycaltracker.data.ScanSource
import com.onlynaren.openmycaltracker.data.VisionImage
import com.onlynaren.openmycaltracker.data.attachFood
import com.onlynaren.openmycaltracker.data.buildPhotoLogEntries
import com.onlynaren.openmycaltracker.data.matchRecognisedFoods
import com.onlynaren.openmycaltracker.data.recomputeItem
import com.onlynaren.openmycaltracker.data.estimateDishMacros
import com.onlynaren.openmycaltracker.data.recognisePhoto
import com.onlynaren.openmycaltracker.data.scanTotals
import com.onlynaren.openmycaltracker.engine.searchFoods
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Photo food scanning, the phone end of the web's `PhotoScanSheet.tsx`.
 *
 * The photo goes to the person's own vision model once, on the tap, and nothing else leaves the
 * device. What comes back is a list of names and portions; every row is matched against the app's
 * own food table, and only the rows nothing matched carry the model's own numbers, marked
 * "Estimate". Nothing is logged until "Log N items" is tapped on the review list, and that is the
 * only path from a photo to the log.
 */
@Composable
fun PhotoScanDialog(
    foods: List<FoodItem>,
    apiKey: String,
    model: String,
    date: String,
    hour: Int,
    onLogEntries: (List<LogEntry>) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var stage by remember { mutableStateOf("idle") } // idle | scanning | review | error
    var items by remember { mutableStateOf<List<ScanItem>>(emptyList()) }
    var errorText by remember { mutableStateOf<String?>(null) }
    var scanningItem by remember { mutableStateOf<ScanItem?>(null) }
    var pendingPhoto by remember { mutableStateOf<Uri?>(null) }

    fun runScan(uri: Uri) {
        stage = "scanning"
        errorText = null
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val image = readPhotoForScan(context, uri)
                        ?: throw PhotoScanError(
                            com.onlynaren.openmycaltracker.data.PhotoScanErrorCode.BAD_RESPONSE,
                            "That photo could not be read. Try another one."
                        )
                    val matched = matchRecognisedFoods(recognisePhoto(image, apiKey, model), foods)
                    // Anything nothing matched gets its figures from a second, narrower pass, so a
                    // dish never lands in the list as an "estimate" of 0 kcal.
                    val needsFigures = matched
                        .filter { it.source == com.onlynaren.openmycaltracker.data.ScanSource.ESTIMATE && it.macros.kcal <= 0 }
                        .map { it.displayName }
                    if (needsFigures.isEmpty()) {
                        matched
                    } else {
                        val estimates = estimateDishMacros(needsFigures, image, apiKey, model)
                        matched.map { item ->
                            val estimate = estimates[item.name.trim().lowercase()]
                            if (item.source == com.onlynaren.openmycaltracker.data.ScanSource.ESTIMATE &&
                                item.macros.kcal <= 0 && estimate != null
                            ) {
                                item.copy(
                                    macros = com.onlynaren.openmycaltracker.data.PhotoMacros(
                                        kcal = estimate.kcal,
                                        protein = estimate.protein,
                                        carbs = estimate.carbs,
                                        fat = estimate.fat,
                                        fiber = 0.0
                                    )
                                )
                            } else item
                        }
                    }
                }
            }
            result.fold(
                onSuccess = { list ->
                    items = list
                    stage = if (list.isEmpty()) "idle" else "review"
                },
                onFailure = { error ->
                    errorText = (error as? PhotoScanError)?.message
                        ?: "The photo could not be read. Try again."
                    stage = "error"
                }
            )
        }
    }

    val pickPhoto = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) runScan(uri)
    }
    val takePhoto = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        val uri = pendingPhoto
        if (ok && uri != null) runScan(uri)
    }

    fun openCamera() {
        val dir = File(context.cacheDir, "photo-scan").apply { mkdirs() }
        val file = File(dir, "scan-${UUID.randomUUID()}.jpg")
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        pendingPhoto = uri
        takePhoto.launch(uri)
    }

    // A dialog on Android 15 is drawn edge to edge whether or not the app asked for it, and the
    // navigation-bar inset does not always reach this composition, which left the confirm button
    // under the gesture bar on a real phone even with navigationBarsPadding() applied. So the
    // clearance is the larger of the inset the system reports and a floor that always clears a
    // gesture bar: the action is never the element that gets cut off.
    val reportedInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val actionClearance = maxOf(reportedInset, 40.dp)
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .navigationBarsPadding()
                .imePadding()
                .padding(start = 20.dp, end = 20.dp, top = 18.dp)
                .padding(bottom = actionClearance)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    CalEyebrow("Photo scan")
                    Text(
                        text = when (stage) {
                            "review" -> "Check the list"
                            "scanning" -> "Reading the photo"
                            else -> "Read a meal from a photo"
                        },
                        style = CalType.title,
                        color = Cal.text
                    )
                }
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Outlined.Close, contentDescription = "Close", tint = Cal.secondaryText)
                }
            }
            Spacer(Modifier.height(14.dp))

            when (stage) {
                "idle" -> IdleStage(
                    hasKey = apiKey.isNotBlank(),
                    onPick = {
                        pickPhoto.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                        )
                    },
                    onCamera = ::openCamera
                )

                "scanning" -> Box(Modifier.fillMaxWidth().height(180.dp), contentAlignment = Alignment.Center) {
                    Text("Sending the photo to your model once…", style = CalType.body, color = Cal.secondaryText)
                }

                "error" -> Column {
                    CalCard {
                        Text(
                            errorText ?: "Something went wrong.",
                            style = CalType.body,
                            color = Cal.text,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp)
                        )
                    }
                    Spacer(Modifier.height(12.dp))
                    CalButton(label = "Try another photo", onClick = {
                        stage = "idle"
                        errorText = null
                    })
                }

                "review" -> ReviewStage(
                    items = items,
                    onToggle = { item ->
                        items = items.map { if (it.key == item.key) it.copy(included = !it.included) else it }
                    },
                    onGrams = { item, grams ->
                        items = items.map { if (it.key == item.key) recomputeItem(it, foods, grams) else it }
                    },
                    onMatch = { item -> scanningItem = item },
                    onRescan = {
                        stage = "idle"
                        items = emptyList()
                    },
                    onConfirm = {
                        val entries = buildPhotoLogEntries(
                            items = items,
                            foods = foods,
                            date = date,
                            hour = hour,
                            now = System.currentTimeMillis(),
                            nextId = { UUID.randomUUID().toString() }
                        )
                        if (entries.isNotEmpty()) onLogEntries(entries)
                        onDismiss()
                    }
                )
            }

            if (stage != "review") {
                Spacer(Modifier.weight(1f))
                Text(
                    "A photo leaves the device once, to the model your own API key is tied to. " +
                        "Nothing is logged until you confirm the list.",
                    style = CalType.caption,
                    color = Cal.extras.textMuted
                )
            }
        }
    }

    scanningItem?.let { item ->
        MatchFoodDialog(
            foods = foods,
            item = item,
            onPick = { food ->
                items = items.map { if (it.key == item.key) attachFood(it, food) else it }
                scanningItem = null
            },
            onDismiss = { scanningItem = null }
        )
    }
}

/** Renders the idle stage on its own for the screenshot test; the dialog window is not capturable. */
@Composable
internal fun PhotoScanIdleStageForRender(hasKey: Boolean) {
    IdleStage(hasKey = hasKey, onPick = {}, onCamera = {})
}

@Composable
private fun IdleStage(hasKey: Boolean, onPick: () -> Unit, onCamera: () -> Unit) {
    Column {
        // CalCard draws the surface but no inset of its own, so the text needs one:
        // without it the first glyph of every line sits under the rounded corner.
        CalCard {
            Text(
                "Photograph the plate. The model names what it sees and estimates the portion; " +
                    "the macros come from your own food table wherever the name matches.",
                style = CalType.body,
                color = Cal.text,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp)
            )
        }
        Spacer(Modifier.height(14.dp))
        CalButton(
            label = "Take a photo",
            onClick = onCamera,
            enabled = hasKey,
            leading = { Icon(Icons.Outlined.PhotoCamera, contentDescription = null, modifier = Modifier.size(18.dp)) }
        )
        Spacer(Modifier.height(8.dp))
        CalButton(
            label = "Choose from gallery",
            onClick = onPick,
            enabled = hasKey,
            variant = CalButtonVariant.Secondary,
            leading = { Icon(Icons.Outlined.PhotoLibrary, contentDescription = null, modifier = Modifier.size(18.dp)) }
        )
        if (!hasKey) {
            Spacer(Modifier.height(12.dp))
            Text(
                "Add your own Google AI Studio key in Settings to turn photo scanning on.",
                style = CalType.caption,
                color = Cal.extras.textMuted
            )
        }
    }
}

@Composable
internal fun ColumnScope.ReviewStage(
    items: List<ScanItem>,
    onToggle: (ScanItem) -> Unit,
    onGrams: (ScanItem, Double) -> Unit,
    onMatch: (ScanItem) -> Unit,
    onRescan: () -> Unit,
    onConfirm: () -> Unit
) {
    val totals = scanTotals(items)
    val chosen = items.count { it.included }
    Column(Modifier.weight(1f)) {
        LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(items, key = { it.key }) { item ->
                ScanRow(item, onToggle = { onToggle(item) }, onGrams = { onGrams(item, it) }, onMatch = { onMatch(item) })
            }
        }
        Spacer(Modifier.height(10.dp))
        CalCard {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    CalEyebrow("Total for ${items.count { it.included }} items")
                    Text(
                        "${totals.kcal} kcal",
                        style = CalType.title,
                        color = Cal.text
                    )
                    Text(
                        "${totals.protein.roundToInt()}P · ${totals.carbs.roundToInt()}C · ${totals.fat.roundToInt()}F",
                        style = CalType.caption,
                        color = Cal.secondaryText
                    )
                }
                CalButton(label = "Rescan", onClick = onRescan, variant = CalButtonVariant.Ghost, small = true)
            }
        }
        Spacer(Modifier.height(10.dp))
        CalButton(
            label = if (chosen == 1) "Log 1 item" else "Log $chosen items",
            onClick = onConfirm,
            enabled = chosen > 0
        )
    }
}

@Composable
private fun ScanRow(
    item: ScanItem,
    onToggle: () -> Unit,
    onGrams: (Double) -> Unit,
    onMatch: () -> Unit
) {
    var gramsText by remember(item.key, item.grams) { mutableStateOf(item.grams.roundToInt().toString()) }
    CalCard {
        Column(
            modifier = Modifier.padding(start = 4.dp, end = 12.dp, top = 8.dp, bottom = 10.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(checked = item.included, onCheckedChange = { onToggle() })
                Column(Modifier.weight(1f)) {
                    Text(item.displayName, style = CalType.body, color = Cal.text, fontWeight = FontWeight.Medium)
                    Text(
                        when (item.source) {
                            ScanSource.LIBRARY -> "From your table"
                            ScanSource.CUSTOM -> "Your own food"
                            ScanSource.ESTIMATE -> "Estimate from the photo"
                        },
                        style = CalType.caption,
                        color = if (item.source == ScanSource.ESTIMATE) Cal.accent else Cal.secondaryText
                    )
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text("${item.macros.kcal} kcal", style = CalType.body, color = Cal.text)
                    Text(
                        "${item.macros.protein.roundToInt()}P · ${item.macros.carbs.roundToInt()}C · ${item.macros.fat.roundToInt()}F",
                        style = CalType.caption,
                        color = Cal.secondaryText
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                // No floating label on the field: the label sat on the field's own border.
                Column(Modifier.width(104.dp)) {
                    Text("Grams", style = CalType.caption, color = Cal.secondaryText)
                    Spacer(Modifier.height(4.dp))
                    CalTextField(
                        value = gramsText,
                        onValueChange = { text ->
                            gramsText = text.filter { it.isDigit() }
                            gramsText.toDoubleOrNull()?.let { if (it > 0) onGrams(it) }
                        },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
                    )
                }
                Spacer(Modifier.width(10.dp))
                CalButton(
                    label = if (item.source == ScanSource.ESTIMATE) "Match to a food" else "Change food",
                    onClick = onMatch,
                    variant = CalButtonVariant.Ghost,
                    small = true
                )
            }
        }
    }
}

@Composable
private fun MatchFoodDialog(
    foods: List<FoodItem>,
    item: ScanItem,
    onPick: (FoodItem) -> Unit,
    onDismiss: () -> Unit
) {
    var query by remember { mutableStateOf(item.name) }
    val results = remember(query) { searchFoods(foods, query).take(12) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Point this row at a food", style = CalType.title, color = Cal.text) },
        text = {
            Column {
                CalTextField(value = query, onValueChange = { query = it }, label = "Search your table")
                Spacer(Modifier.height(8.dp))
                LazyColumn(Modifier.heightIn(max = 260.dp)) {
                    items(results, key = { it.id }) { food ->
                        CalQuietRow(
                            title = food.name,
                            detail = "${food.kcal} kcal · ${food.unitLabel}",
                            onClick = { onPick(food) }
                        )
                    }
                }
            }
        },
        confirmButton = {
            CalButton(label = "Close", onClick = onDismiss, variant = CalButtonVariant.Ghost)
        },
        containerColor = MaterialTheme.colorScheme.surface
    )
}

/** Reads a picked photo, shrinks it and returns it as the base64 the vision request wants. */
internal fun readPhotoForScan(context: android.content.Context, uri: Uri): VisionImage? {
    val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: return null
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
    var sample = 1
    val longest = max(bounds.outWidth, bounds.outHeight)
    while (longest / sample > 1280) sample *= 2
    val bitmap: Bitmap = BitmapFactory.decodeByteArray(
        bytes, 0, bytes.size,
        BitmapFactory.Options().apply { inSampleSize = sample }
    ) ?: return null
    val out = java.io.ByteArrayOutputStream()
    bitmap.compress(Bitmap.CompressFormat.JPEG, 85, out)
    val base64 = Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
    return VisionImage(base64 = base64, mimeType = "image/jpeg")
}
