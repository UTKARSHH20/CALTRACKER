package com.onlynaren.openmycaltracker.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/* ============================================================================
   Shared presentation primitives, the Compose counterpart of
   src/components/ui.tsx plus the .card / .btn / .seg / .chip / .meter / .empty
   classes in src/index.css. Layout and styling only: no app state.
   ========================================================================== */

private val CardShape = RoundedCornerShape(CalTokens.radiusCard)
private val ControlShape = RoundedCornerShape(CalTokens.radiusControl)
private val PillShape = RoundedCornerShape(50)

@Composable
fun CalEyebrow(text: String, modifier: Modifier = Modifier, color: Color = Cal.extras.textMuted) {
    Text(
        text = text.uppercase(),
        style = CalType.eyebrow,
        color = color,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier
    )
}

/**
 * The standard surface. [hero] is the one card a screen leads with: a warm
 * radial wash over the raised surface, a stronger border and a deeper shadow.
 */
@Composable
fun CalCard(
    modifier: Modifier = Modifier,
    hero: Boolean = false,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val extras = Cal.extras
    val borderColor = if (hero) extras.borderStrong else extras.border
    val shape = CardShape
    val surfaceColor = MaterialTheme.colorScheme.surface
    val raisedColor = MaterialTheme.colorScheme.surfaceVariant

    val surfaceModifier = if (hero) {
        Modifier
            .clip(shape)
            .background(surfaceColor)
            .drawBehind {
                drawRect(Brush.verticalGradient(listOf(raisedColor, surfaceColor)))
                drawRect(
                    Brush.radialGradient(
                        colors = listOf(extras.accentSoft, Color.Transparent),
                        center = Offset(size.width * 0.12f, 0f),
                        radius = size.width * 1.25f
                    )
                )
                drawLine(
                    color = extras.highlight,
                    start = Offset(0f, 0.5f),
                    end = Offset(size.width, 0.5f),
                    strokeWidth = 1f
                )
            }
    } else {
        Modifier
            .clip(shape)
            .background(surfaceColor)
            .drawBehind {
                drawLine(
                    color = extras.highlight,
                    start = Offset(0f, 0.5f),
                    end = Offset(size.width, 0.5f),
                    strokeWidth = 1f
                )
            }
    }

    Column(
        modifier = modifier
            .then(surfaceModifier)
            .border(BorderStroke(1.dp, borderColor), shape)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
    ) {
        content()
    }
}

@Composable
fun CalSectionHeader(
    title: String,
    modifier: Modifier = Modifier,
    hint: String? = null,
    action: (@Composable () -> Unit)? = null
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.Bottom
    ) {
        Column(modifier = Modifier.weight(1f, fill = false)) {
            Text(title, style = CalType.headline, color = Cal.text)
            if (hint != null) {
                Spacer(Modifier.height(2.dp))
                Text(hint, style = CalType.sub, color = Cal.secondaryText)
            }
        }
        if (action != null) {
            Spacer(Modifier.width(12.dp))
            action()
        }
    }
}

@Composable
fun CalScreenTitle(
    title: String,
    modifier: Modifier = Modifier,
    eyebrow: String? = null,
    action: (@Composable () -> Unit)? = null
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.Bottom
    ) {
        Column(modifier = Modifier.weight(1f)) {
            if (eyebrow != null) {
                CalEyebrow(eyebrow)
                Spacer(Modifier.height(4.dp))
            }
            Text(title, style = CalType.title, color = Cal.text)
        }
        if (action != null) {
            Spacer(Modifier.width(12.dp))
            action()
        }
    }
}

@Composable
fun CalMeter(
    value: Double,
    max: Double,
    color: Color,
    modifier: Modifier = Modifier,
    height: Dp = 6.dp
) {
    val fraction = if (max > 0) (value / max).coerceIn(0.0, 1.0).toFloat() else 0f
    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
    ) {
        val radius = CornerRadius(size.height / 2f, size.height / 2f)
        drawRoundRect(color = CalTokens.surfaceSunken, cornerRadius = radius)
        if (fraction > 0f) {
            drawRoundRect(
                color = color,
                size = androidx.compose.ui.geometry.Size(size.width * fraction, size.height),
                cornerRadius = radius
            )
        }
    }
}

@Composable
fun CalEmptyState(
    title: String,
    body: String,
    modifier: Modifier = Modifier,
    action: (@Composable () -> Unit)? = null
) {
    val extras = Cal.extras
    val radius = CalTokens.radiusControl
    Column(
        modifier = modifier
            .fillMaxWidth()
            .drawBehind {
                drawRoundRect(
                    color = extras.borderStrong,
                    style = Stroke(
                        width = 1.5f,
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(9f, 7f), 0f)
                    ),
                    cornerRadius = CornerRadius(radius.toPx(), radius.toPx())
                )
            }
            .padding(horizontal = 16.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Text(title, style = CalType.headline.copy(fontSize = 15.sp, lineHeight = 20.sp), color = Cal.text)
        Text(body, style = CalType.sub, color = Cal.secondaryText)
        if (action != null) {
            Spacer(Modifier.height(4.dp))
            action()
        }
    }
}

enum class CalButtonVariant { Primary, Secondary, Ghost, Soft }

@Composable
fun CalButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    variant: CalButtonVariant = CalButtonVariant.Primary,
    enabled: Boolean = true,
    small: Boolean = false,
    leading: (@Composable () -> Unit)? = null
) {
    val extras = Cal.extras
    val minHeight = if (small) 36.dp else 44.dp
    val textStyle = if (small) CalType.caption.copy(fontSize = 13.sp) else CalType.caption.copy(fontSize = 14.sp)
    val padding = if (small) androidx.compose.foundation.layout.PaddingValues(horizontal = 12.dp) else
        androidx.compose.foundation.layout.PaddingValues(horizontal = 16.dp)

    when (variant) {
        CalButtonVariant.Ghost -> TextButton(
            onClick = onClick,
            enabled = enabled,
            modifier = modifier.heightIn(min = minHeight)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                leading?.invoke()
                Text(label, style = textStyle, color = if (enabled) Cal.secondaryText else extras.textMuted)
            }
        }

        else -> {
            val container = when (variant) {
                CalButtonVariant.Primary -> if (enabled) Cal.accent else MaterialTheme.colorScheme.surfaceVariant
                CalButtonVariant.Secondary -> MaterialTheme.colorScheme.surfaceVariant
                CalButtonVariant.Soft -> extras.accentSoft
                else -> Color.Transparent
            }
            val content = when (variant) {
                CalButtonVariant.Primary -> if (enabled) extras.accentInk else extras.textMuted
                CalButtonVariant.Soft -> Cal.accent
                else -> Cal.text
            }
            val border = when (variant) {
                CalButtonVariant.Secondary -> BorderStroke(1.dp, extras.border)
                CalButtonVariant.Soft -> BorderStroke(1.dp, extras.accentLine)
                else -> null
            }
            Button(
                onClick = onClick,
                enabled = enabled,
                shape = ControlShape,
                border = border,
                colors = ButtonDefaults.buttonColors(
                    containerColor = container,
                    contentColor = content,
                    disabledContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                    disabledContentColor = extras.textMuted
                ),
                contentPadding = padding,
                modifier = modifier.heightIn(min = minHeight)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    leading?.invoke()
                    Text(label, style = textStyle, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

/**
 * Segmented control: one sunken container, equal segments, the selected one is a
 * tinted pill. Solid accent stays reserved for the screen's primary action.
 */
@Composable
fun <T> CalSegmented(
    options: List<Pair<T, String>>,
    value: T,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    val extras = Cal.extras
    val containerShape = RoundedCornerShape(14.dp)
    Row(
        modifier = modifier
            .clip(containerShape)
            .background(extras.sunken)
            .border(BorderStroke(1.dp, extras.border), containerShape)
            .padding(3.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        options.forEach { (optionValue, label) ->
            val selected = optionValue == value
            val segmentShape = RoundedCornerShape(11.dp)
            Box(
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 38.dp)
                    .clip(segmentShape)
                    .then(
                        if (selected) {
                            Modifier
                                .background(extras.accentSoft)
                                .border(BorderStroke(1.dp, extras.accentLine), segmentShape)
                        } else {
                            Modifier
                        }
                    )
                    .then(if (enabled) Modifier.clickable { onSelect(optionValue) } else Modifier)
                    .padding(horizontal = 4.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = label,
                    style = CalType.caption.copy(fontWeight = if (selected) androidx.compose.ui.text.font.FontWeight.SemiBold else androidx.compose.ui.text.font.FontWeight.Medium),
                    color = when {
                        selected -> Cal.accent
                        enabled -> Cal.secondaryText
                        else -> extras.textMuted
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
fun CalChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val extras = Cal.extras
    Text(
        text = label,
        style = CalType.caption.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.Medium),
        color = if (selected) Cal.accent else Cal.secondaryText,
        maxLines = 1,
        modifier = modifier
            .heightIn(min = 34.dp)
            .clip(PillShape)
            .background(if (selected) extras.accentSoft else MaterialTheme.colorScheme.surface)
            .border(
                BorderStroke(1.dp, if (selected) extras.accentLine else extras.border),
                PillShape
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp)
    )
}

/** A quiet row: a label, an optional detail line and one action, no card chrome. */
@Composable
fun CalQuietRow(
    title: String,
    modifier: Modifier = Modifier,
    detail: String? = null,
    actionLabel: String? = null,
    actionVariant: CalButtonVariant = CalButtonVariant.Secondary,
    onAction: (() -> Unit)? = null,
    onClick: (() -> Unit)? = null
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = CalType.body.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.Medium), color = Cal.text)
            if (detail != null) {
                Spacer(Modifier.height(2.dp))
                Text(detail, style = CalType.caption, color = Cal.secondaryText)
            }
        }
        if (actionLabel != null && onAction != null) {
            CalButton(label = actionLabel, onClick = onAction, variant = actionVariant, small = true)
        }
    }
}

/** One of the three numbers under the hero: a label, a value and a hint. */
@Composable
fun CalStatTile(
    label: String,
    value: String,
    hint: String? = null,
    modifier: Modifier = Modifier,
    valueColor: Color = Cal.text,
    onClick: (() -> Unit)? = null
) {
    CalCard(modifier = modifier, onClick = onClick) {
        Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)) {
            CalEyebrow(label)
            Spacer(Modifier.height(4.dp))
            Text(value, style = CalType.stat, color = valueColor, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (hint != null) {
                Spacer(Modifier.height(2.dp))
                // A tile is a third of the width, so a hint like "3 of 10 days" has to be
                // allowed a second line instead of being cut to "3/10 logged da…".
                Text(hint, style = CalType.caption, color = Cal.extras.textMuted, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
fun CalDivider(modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(1.dp)
            .background(Cal.extras.border)
    )
}

/** Text field with the field tokens: sunken fill, 12dp radius, accent ring on focus. */
@Composable
fun CalTextField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    label: String? = null,
    placeholder: String? = null,
    singleLine: Boolean = true,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    supportingText: String? = null,
    visualTransformation: androidx.compose.ui.text.input.VisualTransformation =
        androidx.compose.ui.text.input.VisualTransformation.None,
    minLines: Int = 1,
    maxLines: Int = if (singleLine) 1 else Int.MAX_VALUE,
    textStyle: TextStyle = CalType.body,
    trailing: (@Composable () -> Unit)? = null
) {
    val extras = Cal.extras
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier.fillMaxWidth(),
        label = label?.let { { Text(it, style = CalType.caption) } },
        placeholder = placeholder?.let { { Text(it, style = CalType.body, color = extras.textMuted) } },
        supportingText = supportingText?.let { { Text(it, style = CalType.caption, color = Cal.secondaryText) } },
        singleLine = singleLine,
        minLines = minLines,
        maxLines = maxLines,
        keyboardOptions = keyboardOptions,
        visualTransformation = visualTransformation,
        trailingIcon = trailing,
        shape = ControlShape,
        textStyle = textStyle,
        colors = OutlinedTextFieldDefaults.colors(
            focusedContainerColor = extras.sunken,
            unfocusedContainerColor = extras.sunken,
            disabledContainerColor = extras.sunken,
            focusedBorderColor = Cal.accent,
            unfocusedBorderColor = extras.border,
            disabledBorderColor = extras.border,
            focusedTextColor = Cal.text,
            unfocusedTextColor = Cal.text,
            cursorColor = Cal.accent,
            focusedLabelColor = Cal.accent,
            unfocusedLabelColor = Cal.secondaryText
        )
    )
}

/** Row wrapper that keeps list rows on the same 16dp gutter as the cards. */
@Composable
fun CalRow(
    modifier: Modifier = Modifier,
    content: @Composable RowScope.() -> Unit
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        content = content
    )
}
