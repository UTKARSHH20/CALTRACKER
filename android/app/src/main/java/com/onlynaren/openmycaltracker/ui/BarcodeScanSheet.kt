package com.onlynaren.openmycaltracker.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.SystemClock
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.CameraState
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.mlkit.vision.MlKitAnalyzer
import androidx.camera.view.PreviewView
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.FlashOff
import androidx.compose.material.icons.outlined.FlashOn
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import androidx.lifecycle.Observer
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.google.mlkit.vision.barcode.BarcodeScannerOptions
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode
import com.onlynaren.openmycaltracker.data.BarcodeLookupResult
import com.onlynaren.openmycaltracker.data.BarcodeLookupService
import com.onlynaren.openmycaltracker.data.BarcodeScanGate
import com.onlynaren.openmycaltracker.data.FoodItem
import com.onlynaren.openmycaltracker.data.NotFoundReason
import com.onlynaren.openmycaltracker.data.ProductInfo
import com.onlynaren.openmycaltracker.data.RemoteFoods
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

private enum class ScanStage { Scanning, Manual, Looking, Product, Problem }

/**
 * Camera barcode scanning, full screen so the preview is not squeezed into a bottom sheet.
 *
 * The camera finds the barcode by itself: no shutter, no tap to capture. A hit is looked up on
 * Open Food Facts and shown as a product card with what the packet says it contains, and the
 * portion screen in the sheet still has the last word before anything is logged.
 *
 * Everything that decides what a frame means, and what a product record contains, is in
 * `data/BarcodeScan.kt` so it can be tested without a camera. This file is the camera and the
 * screen only.
 */
@Composable
fun BarcodeScanDialog(
    onDismiss: () -> Unit,
    onPicked: (FoodItem) -> Unit
) {
    val context = LocalContext.current
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    val service = remember { BarcodeLookupService() }

    var stage by remember { mutableStateOf(ScanStage.Scanning) }
    var product by remember { mutableStateOf<ProductInfo?>(null) }
    var problem by remember { mutableStateOf<String?>(null) }
    var lookingCode by remember { mutableStateOf("") }
    var manualText by remember { mutableStateOf("") }
    var torchOn by remember { mutableStateOf(false) }
    var hasFlash by remember { mutableStateOf(false) }
    var cameraProblem by remember { mutableStateOf<String?>(null) }
    var cameraAttempt by remember { mutableStateOf(0) }

    var cameraAllowed by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        cameraAllowed = granted
        if (!granted) {
            cameraProblem =
                "The camera is off for CALTRACKER. You can turn it on in Android settings, or type the number under the bars."
        }
    }
    LaunchedEffect(Unit) {
        if (!cameraAllowed) permissionLauncher.launch(Manifest.permission.CAMERA)
    }

    fun lookUp(raw: String) {
        val code = RemoteFoods.normalizeBarcode(raw)
        if (code == null) {
            problem = BarcodeLookupResult.NotFound(raw.trim(), NotFoundReason.NOT_A_RETAIL_CODE).message()
            stage = ScanStage.Problem
            return
        }
        lookingCode = code
        problem = null
        stage = ScanStage.Looking
        scope.launch {
            when (val result = service.lookup(code)) {
                is BarcodeLookupResult.Found -> {
                    product = result.product
                    stage = ScanStage.Product
                }
                else -> {
                    problem = result.message()
                    stage = ScanStage.Problem
                }
            }
        }
    }

    fun scanAgain() {
        product = null
        problem = null
        cameraProblem = null
        cameraAttempt++
        torchOn = false
        stage = ScanStage.Scanning
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.background
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .safeDrawingPadding()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(
                            start = CalTokens.space4,
                            end = CalTokens.space2,
                            top = CalTokens.space3,
                            bottom = CalTokens.space2
                        ),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            "Scan a barcode",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            when (stage) {
                                ScanStage.Scanning -> "Hold the packet's barcode in the frame"
                                ScanStage.Manual -> "Type the number under the bars"
                                ScanStage.Looking -> "Looking it up"
                                ScanStage.Product -> "Check it, then pick the portion"
                                ScanStage.Problem -> "That one did not work"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (stage == ScanStage.Scanning && cameraAllowed && hasFlash) {
                        IconButton(
                            onClick = { torchOn = !torchOn },
                            modifier = Modifier.minTouchTarget()
                        ) {
                            Icon(
                                if (torchOn) Icons.Outlined.FlashOff else Icons.Outlined.FlashOn,
                                contentDescription = if (torchOn) "Turn the torch off" else "Turn the torch on"
                            )
                        }
                    }
                    IconButton(onClick = onDismiss, modifier = Modifier.minTouchTarget()) {
                        Icon(Icons.Outlined.Close, contentDescription = "Close")
                    }
                }

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                ) {
                    when (stage) {
                        ScanStage.Scanning -> ScanStageCamera(
                            attempt = cameraAttempt,
                            torchOn = torchOn,
                            cameraAllowed = cameraAllowed,
                            cameraProblem = cameraProblem,
                            onCode = { code -> lookUp(code) },
                            onCameraError = { message -> cameraProblem = message },
                            onCameraReady = { flash -> hasFlash = flash },
                            onRetry = {
                                cameraProblem = null
                                cameraAttempt++
                            },
                            onManual = { stage = ScanStage.Manual }
                        )

                        ScanStage.Manual -> ManualEntryPanel(
                            text = manualText,
                            onTextChange = { manualText = it },
                            onFind = {
                                val typed = manualText
                                manualText = ""
                                lookUp(typed)
                            },
                            onUseCamera = { scanAgain() }
                        )

                        ScanStage.Looking -> LookingPanel(code = lookingCode)

                        ScanStage.Product -> {
                            val current = product
                            if (current == null) {
                                LookingPanel(code = lookingCode)
                            } else {
                                ProductPanel(
                                    product = current,
                                    onAdd = {
                                        performActionHaptic(view)
                                        onPicked(current.food)
                                    },
                                    onScanAnother = { scanAgain() }
                                )
                            }
                        }

                        ScanStage.Problem -> ProblemPanel(
                            message = problem.orEmpty(),
                            onScanAnother = { scanAgain() },
                            onManual = { stage = ScanStage.Manual },
                            onClose = onDismiss
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ScanStageCamera(
    attempt: Int,
    torchOn: Boolean,
    cameraAllowed: Boolean,
    cameraProblem: String?,
    onCode: (String) -> Unit,
    onCameraError: (String) -> Unit,
    onCameraReady: (Boolean) -> Unit,
    onRetry: () -> Unit,
    onManual: () -> Unit
) {
    Column(modifier = Modifier.fillMaxSize()) {
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = CalTokens.space4)
                .clip(MaterialTheme.shapes.large)
                .background(CalTokens.surfaceSunken)
        ) {
            if (cameraAllowed && cameraProblem == null) {
                key(attempt) {
                    CameraPreview(
                        modifier = Modifier.fillMaxSize(),
                        torchOn = torchOn,
                        onCode = onCode,
                        onCameraError = onCameraError,
                        onCameraReady = onCameraReady
                    )
                }
                Box(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .fillMaxWidth(0.82f)
                        .height(170.dp)
                        .border(
                            width = 2.dp,
                            color = Color.White.copy(alpha = 0.85f),
                            shape = RoundedCornerShape(18.dp)
                        )
                )
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(CalTokens.space5),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        cameraProblem ?: "The camera is not available.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color(0xFFF3F1EA),
                        textAlign = TextAlign.Center
                    )
                    if (cameraAllowed) {
                        Spacer(Modifier.height(CalTokens.space3))
                        OutlinedButton(onClick = onRetry, modifier = Modifier.minTouchTarget()) {
                            Text("Try the camera again")
                        }
                    }
                }
            }
        }

        Column(
            modifier = Modifier.padding(CalTokens.space4),
            verticalArrangement = Arrangement.spacedBy(CalTokens.space2)
        ) {
            Text(
                "It reads the barcode by itself. Only the number leaves the phone, and only once a code is read.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            OutlinedButton(
                onClick = onManual,
                modifier = Modifier
                    .fillMaxWidth()
                    .minTouchTarget()
            ) {
                Text("Enter the number instead")
            }
        }
    }
}

/**
 * The camera and the decoder. CameraX feeds frames to ML Kit's on-device barcode model; the model
 * is bundled in the APK, so scanning works with the network off. Only a retail barcode that
 * passes [BarcodeScanGate] is handed back.
 */
@Composable
private fun CameraPreview(
    modifier: Modifier,
    torchOn: Boolean,
    onCode: (String) -> Unit,
    onCameraError: (String) -> Unit,
    onCameraReady: (Boolean) -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val previewView = remember {
        PreviewView(context).apply {
            scaleType = PreviewView.ScaleType.FILL_CENTER
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
        }
    }
    val gate = remember { BarcodeScanGate() }
    var camera by remember { mutableStateOf<Camera?>(null) }
    val latestOnCode by rememberUpdatedState(onCode)
    val latestOnError by rememberUpdatedState(onCameraError)
    val latestOnReady by rememberUpdatedState(onCameraReady)

    AndroidView(factory = { previewView }, modifier = modifier)

    DisposableEffect(lifecycleOwner) {
        val executor = ContextCompat.getMainExecutor(context)
        val providerFuture = ProcessCameraProvider.getInstance(context)
        val scanner = BarcodeScanning.getClient(
            BarcodeScannerOptions.Builder()
                .setBarcodeFormats(
                    Barcode.FORMAT_EAN_13,
                    Barcode.FORMAT_EAN_8,
                    Barcode.FORMAT_UPC_A,
                    Barcode.FORMAT_UPC_E
                )
                .build()
        )
        val analysis = ImageAnalysis.Builder()
            .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
            .build()
        var observer: Observer<CameraState>? = null

        val listener = Runnable {
            try {
                val provider = providerFuture.get()
                val preview = Preview.Builder().build().also {
                    it.setSurfaceProvider(previewView.surfaceProvider)
                }
                val mlKit = MlKitAnalyzer(
                    listOf(scanner),
                    ImageAnalysis.COORDINATE_SYSTEM_ORIGINAL,
                    executor
                ) { result ->
                    val found = result?.getValue(scanner)
                    if (found != null) {
                        for (barcode in found) {
                            val code = gate.offer(
                                barcode.rawValue,
                                formatName(barcode.format),
                                SystemClock.elapsedRealtime()
                            )
                            if (code != null) {
                                latestOnCode(code)
                                break
                            }
                        }
                    }
                }
                analysis.setAnalyzer(executor, mlKit)
                provider.unbindAll()
                val bound = provider.bindToLifecycle(
                    lifecycleOwner,
                    CameraSelector.DEFAULT_BACK_CAMERA,
                    preview,
                    analysis
                )
                camera = bound
                latestOnReady(bound.cameraInfo.hasFlashUnit())

                // CameraX reports "another app has the camera" here rather than by throwing.
                val stateObserver = Observer<CameraState> { state ->
                    val code = state.error?.code
                    if (code != null) {
                        latestOnError(cameraStateMessage(code))
                    }
                }
                observer = stateObserver
                bound.cameraInfo.cameraState.observe(lifecycleOwner, stateObserver)
            } catch (e: Exception) {
                latestOnError(cameraFailureMessage(e))
            }
        }
        providerFuture.addListener(listener, executor)

        onDispose {
            observer?.let { camera?.cameraInfo?.cameraState?.removeObserver(it) }
            camera = null
            scanner.close()
            try {
                providerFuture.get().unbindAll()
            } catch (e: Exception) {
                // Nothing was bound, or the provider never came up. Nothing to release.
            }
        }
    }

    LaunchedEffect(torchOn, camera) {
        camera?.cameraControl?.enableTorch(torchOn)
    }
}

@Composable
private fun ManualEntryPanel(
    text: String,
    onTextChange: (String) -> Unit,
    onFind: () -> Unit,
    onUseCamera: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(CalTokens.space4),
        verticalArrangement = Arrangement.spacedBy(CalTokens.space3)
    ) {
        OutlinedTextField(
            value = text,
            onValueChange = onTextChange,
            label = { Text("Barcode number") },
            placeholder = { Text("3017620422003") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            supportingText = { Text("The 8, 12 or 13 digits printed under the bars.") },
            modifier = Modifier.fillMaxWidth()
        )
        Button(
            onClick = onFind,
            enabled = text.isNotBlank(),
            modifier = Modifier
                .fillMaxWidth()
                .minTouchTarget()
        ) {
            Text("Find product")
        }
        TextButton(onClick = onUseCamera, modifier = Modifier.minTouchTarget()) {
            Text("Use the camera instead")
        }
    }
}

@Composable
private fun LookingPanel(code: String) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(CalTokens.space5),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        CircularProgressIndicator()
        Spacer(Modifier.height(CalTokens.space3))
        Text(code, style = MaterialTheme.typography.titleMedium)
        Text(
            "Reading the label from Open Food Facts",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun ProblemPanel(
    message: String,
    onScanAnother: () -> Unit,
    onManual: () -> Unit,
    onClose: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(CalTokens.space5),
        verticalArrangement = Arrangement.spacedBy(CalTokens.space3)
    ) {
        Text(message, style = MaterialTheme.typography.bodyLarge)
        Button(
            onClick = onScanAnother,
            modifier = Modifier
                .fillMaxWidth()
                .minTouchTarget()
        ) {
            Text("Scan another")
        }
        OutlinedButton(
            onClick = onManual,
            modifier = Modifier
                .fillMaxWidth()
                .minTouchTarget()
        ) {
            Text("Enter the number instead")
        }
        TextButton(onClick = onClose, modifier = Modifier.minTouchTarget()) {
            Text("Close and quick add by hand")
        }
    }
}

/**
 * The product card: what the packet is, the macros one serving carries, and what it contains -
 * the ingredient list and the allergens, which is the part the manual barcode lookup never showed.
 */
@Composable
private fun ProductPanel(
    product: ProductInfo,
    onAdd: () -> Unit,
    onScanAnother: () -> Unit
) {
    val food = product.food
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = CalTokens.space4)
            .padding(bottom = CalTokens.space4),
        verticalArrangement = Arrangement.spacedBy(CalTokens.space3)
    ) {
        Text(
            food.name,
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.SemiBold
        )
        val subtitle = listOfNotNull(product.brand, product.packageSize).joinToString(" · ")
        if (subtitle.isNotEmpty()) {
            Text(
                subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Text(
            "One serving: ${food.unitLabel}",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        Card(
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surfaceVariant
            ),
            shape = MaterialTheme.shapes.large,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(CalTokens.space4),
                verticalArrangement = Arrangement.spacedBy(CalTokens.space3)
            ) {
                Row(modifier = Modifier.fillMaxWidth()) {
                    MacroCell("kcal", food.kcal.toString(), MaterialTheme.colorScheme.onSurface, Modifier.weight(1f))
                    MacroCell("Protein", "${grams(food.protein)}g", CalTokens.macroProtein, Modifier.weight(1f))
                    MacroCell("Fat", "${grams(food.fat)}g", CalTokens.macroFat, Modifier.weight(1f))
                    MacroCell("Carbs", "${grams(food.carbs)}g", CalTokens.macroCarbs, Modifier.weight(1f))
                }
                val extra = listOfNotNull(
                    product.sugarG?.let { "Sugar ${grams(it)}g" },
                    product.saturatedFatG?.let { "Saturated fat ${grams(it)}g" },
                    product.saltG?.let { "Salt ${grams(it)}g" },
                    if (food.fiber > 0) "Fibre ${grams(food.fiber)}g" else null
                )
                if (extra.isNotEmpty()) {
                    Text(
                        extra.joinToString(" · "),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (food.estimated) {
                    Text(
                        "Calories are estimated from the macros on the label.",
                        style = MaterialTheme.typography.bodySmall,
                        color = CalTokens.warning
                    )
                }
            }
        }

        Text(
            "What it contains",
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold
        )
        Text(
            product.ingredients
                ?: "Open Food Facts has no ingredient list for this product. Check the packet.",
            style = MaterialTheme.typography.bodyMedium,
            color = if (product.ingredients == null) MaterialTheme.colorScheme.onSurfaceVariant
            else MaterialTheme.colorScheme.onSurface
        )

        if (product.allergens.isNotEmpty()) {
            LabelRow("Allergens", product.allergens, CalTokens.warning)
        }
        if (product.traces.isNotEmpty()) {
            LabelRow("May contain", product.traces, MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Text(
            "From Open Food Facts, as the packet declares it. The packet wins if the two disagree.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        Button(
            onClick = onAdd,
            modifier = Modifier
                .fillMaxWidth()
                .minTouchTarget()
        ) {
            Text("Add to log")
        }
        OutlinedButton(
            onClick = onScanAnother,
            modifier = Modifier
                .fillMaxWidth()
                .minTouchTarget()
        ) {
            Text("Scan another")
        }
    }
}

@Composable
private fun MacroCell(label: String, value: String, color: Color, modifier: Modifier = Modifier) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(value, style = MaterialTheme.typography.titleMedium, color = color)
        Text(
            label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun LabelRow(title: String, values: List<String>, color: Color) {
    Column(verticalArrangement = Arrangement.spacedBy(CalTokens.space1)) {
        Text(
            title,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Row(horizontalArrangement = Arrangement.spacedBy(CalTokens.space2)) {
            values.forEach { value ->
                Surface(
                    color = color.copy(alpha = 0.14f),
                    shape = MaterialTheme.shapes.extraSmall
                ) {
                    Text(
                        value,
                        style = MaterialTheme.typography.labelMedium,
                        color = color,
                        modifier = Modifier.padding(horizontal = CalTokens.space2, vertical = 4.dp)
                    )
                }
            }
        }
    }
}

/** ML Kit reports the format as an int; the gate only knows the four retail names. */
private fun formatName(format: Int): String? = when (format) {
    Barcode.FORMAT_EAN_8 -> "EAN_8"
    Barcode.FORMAT_EAN_13 -> "EAN_13"
    Barcode.FORMAT_UPC_A -> "UPC_A"
    Barcode.FORMAT_UPC_E -> "UPC_E"
    else -> null
}

private fun cameraStateMessage(code: Int): String = when (code) {
    CameraState.ERROR_CAMERA_IN_USE, CameraState.ERROR_MAX_CAMERAS_IN_USE ->
        "Another app is using the camera. Close it, then try the camera again."
    CameraState.ERROR_CAMERA_DISABLED ->
        "The camera is turned off for this app. You can turn it on in Android settings, or type the number under the bars."
    CameraState.ERROR_DO_NOT_DISTURB_MODE_ENABLED ->
        "Do not disturb is holding the camera. Turn it off, then try the camera again."
    else -> "The camera stopped. Try the camera again, or type the number under the bars."
}

private fun cameraFailureMessage(error: Throwable): String {
    val name = error.javaClass.simpleName
    val text = error.message.orEmpty()
    return when {
        name.contains("Security") || text.contains("permission", ignoreCase = true) ->
            "The camera is off for CALTRACKER. You can turn it on in Android settings, or type the number under the bars."
        text.contains("in use", ignoreCase = true) ->
            "Another app is using the camera. Close it, then try the camera again."
        else -> "The camera could not start. Try the camera again, or type the number under the bars."
    }
}

/** One decimal at most, and no trailing ".0": 8.4 g, 2 g. */
private fun grams(value: Double): String {
    val rounded = (value * 10.0).roundToInt() / 10.0
    return if (rounded % 1.0 == 0.0) rounded.toInt().toString() else rounded.toString()
}
