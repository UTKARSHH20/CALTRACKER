package com.onlynaren.openmycaltracker.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog

/** What the update prompt is doing right now. */
sealed interface UpdatePhase {
    /** The prompt is up and nothing has started yet. */
    data object Offer : UpdatePhase

    /** Downloading the APK. [fraction] is null until the size is known. */
    data class Downloading(val fraction: Float?) : UpdatePhase

    /** The APK is on disk and the installer can be opened. */
    data object Ready : UpdatePhase

    /** Android will not let this app install packages until he allows it. */
    data object NeedsPermission : UpdatePhase

    data class Failed(val reason: String) : UpdatePhase
}

/**
 * The update prompt.
 *
 * The old one had a single "Download" that left the app for a browser. This one stays in the app:
 * it shows the download moving, then hands the file to the system installer itself. The two steps
 * Android keeps for itself are the unknown-sources allowance and the installer sheet.
 *
 * [UpdateDialogContent] is the panel on its own so the screenshot tests can render it without a
 * dialog window, which is a second window and cannot be captured from the composition root.
 */
@Composable
fun UpdateDialog(
    phase: UpdatePhase,
    onDownload: () -> Unit,
    onInstall: () -> Unit,
    onGrantPermission: () -> Unit,
    onLater: () -> Unit
) {
    Dialog(onDismissRequest = onLater) {
        UpdateDialogContent(
            phase = phase,
            onDownload = onDownload,
            onInstall = onInstall,
            onGrantPermission = onGrantPermission,
            onLater = onLater
        )
    }
}

@Composable
fun UpdateDialogContent(
    phase: UpdatePhase,
    onDownload: () -> Unit,
    onInstall: () -> Unit,
    onGrantPermission: () -> Unit,
    onLater: () -> Unit,
    modifier: Modifier = Modifier
) {
    val title = when (phase) {
        UpdatePhase.Offer -> "Update available"
        is UpdatePhase.Downloading -> "Downloading update"
        UpdatePhase.Ready -> "Ready to install"
        UpdatePhase.NeedsPermission -> "Allow installs"
        is UpdatePhase.Failed -> "Update failed"
    }
    val body = when (phase) {
        UpdatePhase.Offer ->
            "A newer version of CALTRACKER is ready. It installs over this one and your data stays."
        is UpdatePhase.Downloading ->
            phase.fraction?.let { "${(it * 100).toInt()}% downloaded. Keep the app open." }
                ?: "Starting the download. Keep the app open."
        UpdatePhase.Ready ->
            "The new version is downloaded. The installer opens next; tap Install there and your data stays."
        UpdatePhase.NeedsPermission ->
            "Android needs your permission before this app can install the update. Allow it, come back, and tap Install."
        is UpdatePhase.Failed ->
            "${phase.reason} You can try again, or open the release page in a browser."
    }
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 6.dp
    ) {
        Column(Modifier.padding(horizontal = 22.dp, vertical = 20.dp)) {
            Text(title, style = CalType.title, color = Cal.text)
            Spacer(Modifier.height(10.dp))
            Text(body, style = CalType.body, color = Cal.extras.textMuted)
            if (phase is UpdatePhase.Downloading) {
                Spacer(Modifier.height(14.dp))
                val fraction = phase.fraction
                if (fraction == null) {
                    LinearProgressIndicator(
                        modifier = Modifier.fillMaxWidth(),
                        color = Cal.accent,
                        trackColor = Cal.extras.border
                    )
                } else {
                    LinearProgressIndicator(
                        progress = { fraction },
                        modifier = Modifier.fillMaxWidth(),
                        color = Cal.accent,
                        trackColor = Cal.extras.border,
                        strokeCap = StrokeCap.Round
                    )
                }
            }
            Spacer(Modifier.height(18.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (phase !is UpdatePhase.Downloading) {
                    CalButton(label = "Later", onClick = onLater, variant = CalButtonVariant.Ghost)
                    Spacer(Modifier.width(8.dp))
                }
                when (phase) {
                    UpdatePhase.Offer ->
                        CalButton(label = "Download", onClick = onDownload, variant = CalButtonVariant.Primary)
                    UpdatePhase.Ready ->
                        CalButton(label = "Install", onClick = onInstall, variant = CalButtonVariant.Primary)
                    UpdatePhase.NeedsPermission ->
                        CalButton(label = "Allow installs", onClick = onGrantPermission, variant = CalButtonVariant.Primary)
                    is UpdatePhase.Failed ->
                        CalButton(label = "Try again", onClick = onDownload, variant = CalButtonVariant.Primary)
                    is UpdatePhase.Downloading ->
                        CalButton(label = "Hide", onClick = onLater, variant = CalButtonVariant.Ghost)
                }
            }
        }
    }
}
