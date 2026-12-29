package com.onlynaren.openmycaltracker.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.onlynaren.openmycaltracker.data.AppSettings
import com.onlynaren.openmycaltracker.data.PHOTO_SCAN_KEY_URL
import com.onlynaren.openmycaltracker.data.PHOTO_SCAN_MODELS

/**
 * The Settings entry for photo scanning: the switch, the key, the model.
 *
 * Off until the person turns it on, because it is the only feature where something leaves the
 * device. The key is stored in its own preference, not in [AppSettings], so a JSON backup cannot
 * carry it off the phone.
 */
@Composable
fun PhotoScanSettingsCard(
    settings: AppSettings,
    apiKey: String,
    onUpdateSettings: (AppSettings) -> Unit,
    onSaveKey: (String) -> Unit
) {
    var keyText by remember(apiKey) { mutableStateOf(apiKey) }
    CalCard {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text("Photo scan", style = CalType.headline, color = Cal.text)
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text("Read a meal from a photo", style = CalType.body, color = Cal.text)
                    Text(
                        "The model names the food; the macros come from your table. Off by default.",
                        style = CalType.caption,
                        color = Cal.secondaryText
                    )
                }
                Switch(
                    checked = settings.photoScanEnabled,
                    onCheckedChange = { on -> onUpdateSettings(settings.copy(photoScanEnabled = on)) }
                )
            }
            if (settings.photoScanEnabled) {
                // No floating label on the field: the label sat on the field's own border.
                Text("API key", style = CalType.caption, color = Cal.secondaryText)
                CalTextField(
                    value = keyText,
                    onValueChange = { text ->
                        keyText = text
                        onSaveKey(text.trim())
                    },
                    placeholder = "Paste your Google AI Studio key",
                    visualTransformation = PasswordVisualTransformation()
                )
                Text(
                    "Your own key from $PHOTO_SCAN_KEY_URL. It stays on this device and is not " +
                        "included in a backup. Each scan sends one photo to Google and is billed " +
                        "against your own quota.",
                    style = CalType.caption,
                    color = Cal.extras.textMuted
                )
                CalSegmented(
                    options = PHOTO_SCAN_MODELS.map { it to it },
                    value = settings.photoScanModel,
                    onSelect = { model -> onUpdateSettings(settings.copy(photoScanModel = model)) }
                )
            }
        }
    }
}
