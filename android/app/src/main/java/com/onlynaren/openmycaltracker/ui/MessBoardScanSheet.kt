package com.onlynaren.openmycaltracker.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.onlynaren.openmycaltracker.data.BoardScanResult
import com.onlynaren.openmycaltracker.data.MessMeal
import com.onlynaren.openmycaltracker.data.PhotoScanError
import com.onlynaren.openmycaltracker.data.scanMessBoard
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

/**
 * Photograph the board, read the week.
 *
 * The model only transcribes. A dish it could read arrives with the name printed on the board and a
 * figure only if the board prints one; everything else is 0, and the screen says how many of those
 * there are before anything is applied, so a guess never becomes a number he trusts.
 */
@Composable
fun MessBoardScanDialog(
    apiKey: String,
    foods: List<com.onlynaren.openmycaltracker.data.FoodItem> = emptyList(),
    model: String?,
    onDismiss: () -> Unit,
    onApply: (Map<Int, Map<String, MessMeal>>) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var scanning by remember { mutableStateOf(false) }
    var errorText by remember { mutableStateOf<String?>(null) }
    var result by remember { mutableStateOf<BoardScanResult?>(null) }
    var pendingPhoto by remember { mutableStateOf<Uri?>(null) }

    fun run(uri: Uri) {
        scanning = true
        errorText = null
        scope.launch {
            val outcome = withContext(Dispatchers.IO) {
                runCatching {
                    val image = readPhotoForScan(context, uri)
                        ?: throw PhotoScanError(
                            com.onlynaren.openmycaltracker.data.PhotoScanErrorCode.BAD_RESPONSE,
                            "That photo could not be read. Try another one."
                        )
                    scanMessBoard(image = image, apiKey = apiKey, foods = foods, model = model)
                }
            }
            scanning = false
            outcome.fold(
                onSuccess = { result = it },
                onFailure = { error ->
                    errorText = (error as? PhotoScanError)?.message
                        ?: "The board could not be read. Try again with the whole board in frame."
                }
            )
        }
    }

    val pickPhoto = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) run(uri)
    }
    val takePhoto = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        val uri = pendingPhoto
        if (ok && uri != null) run(uri)
    }

    fun openCamera() {
        val dir = File(context.cacheDir, "board-scan").apply { mkdirs() }
        val file = File(dir, "board-${UUID.randomUUID()}.jpg")
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        pendingPhoto = uri
        takePhoto.launch(uri)
    }

    val read = result
    AlertDialog(
        onDismissRequest = { if (!scanning) onDismiss() },
        title = { Text("Scan the board") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                when {
                    scanning -> Row(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = androidx.compose.ui.Alignment.CenterVertically
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp))
                        Text("Reading the board…", style = CalType.caption, color = Cal.secondaryText)
                    }
                    read != null -> {
                        Text(
                            "Read ${read.dishCount} dishes across ${read.daysRead} " +
                                if (read.daysRead == 1) "day." else "days.",
                            style = CalType.sub,
                            color = Cal.text
                        )
                        Text(
                            "${read.matched} came from your food list with their own figures. " +
                                "${read.estimated} were estimated from the name and a mess portion, " +
                                "and say so wherever they show. Tap any dish to change its figure.",
                            style = CalType.caption,
                            color = Cal.secondaryText
                        )
                        if (read.unmatched.isNotEmpty()) {
                            Text(
                                "${read.unmatched.size} did not match anything and came in at 0: " +
                                    read.unmatched.take(6).joinToString(", ") +
                                    if (read.unmatched.size > 6) " and ${read.unmatched.size - 6} more." else ".",
                                style = CalType.caption,
                                color = Cal.extras.textMuted
                            )
                        }
                        Text(
                            "Applying replaces the whole week. The dishes and any figures the board printed are kept as read.",
                            style = CalType.caption,
                            color = Cal.extras.textMuted
                        )
                    }
                    errorText != null -> Text(
                        errorText!!,
                        style = CalType.caption,
                        color = CalTokens.danger
                    )
                    else -> {
                        Text(
                            "Get the whole board in one frame, as straight on as you can. Glare and angle are fine; a guessed figure is not, so anything without a printed number comes in at 0.",
                            style = CalType.caption,
                            color = Cal.secondaryText
                        )
                        Text(
                            if (apiKey.isBlank()) "Add your own API key in Settings first." else "",
                            style = CalType.caption,
                            color = Cal.extras.textMuted
                        )
                    }
                }
            }
        },
        confirmButton = {
            when {
                read != null -> CalButton(
                    label = "Use this week",
                    onClick = { onApply(read.week) },
                    small = true
                )
                scanning -> {}
                else -> CalButton(
                    label = "Take a photo",
                    onClick = { openCamera() },
                    small = true
                )
            }
        },
        dismissButton = {
            when {
                read != null -> CalButton(
                    label = "Scan again",
                    variant = CalButtonVariant.Ghost,
                    onClick = { result = null; errorText = null },
                    small = true
                )
                scanning -> CalButton(label = "Cancel", variant = CalButtonVariant.Ghost, onClick = onDismiss, small = true)
                else -> CalButton(
                    label = "Choose a photo",
                    variant = CalButtonVariant.Ghost,
                    onClick = {
                        pickPhoto.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                        )
                    },
                    small = true
                )
            }
        }
    )
}
