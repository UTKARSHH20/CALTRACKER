package com.onlynaren.openmycaltracker.ui

import android.animation.ValueAnimator
import android.database.ContentObserver
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.scale
import androidx.compose.ui.platform.LocalContext
import kotlin.math.roundToInt

/**
 * The interaction pass, in one place: the system's reduce-motion switch, numbers that travel
 * instead of jumping, and a press answer for surfaces that are not buttons.
 *
 * Everything here reads the platform's own animator-duration scale, which is what "Remove
 * animations" in Settings changes. When it is off, every value in this file snaps: the app
 * still answers every press, it just does not move.
 */

private fun animatorsEnabled(): Boolean =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) ValueAnimator.areAnimatorsEnabled() else true

/** Live: a change in the system setting applies without restarting the app. */
@Composable
fun rememberReduceMotion(): Boolean {
    val context = LocalContext.current
    var reduced by remember { mutableStateOf(!animatorsEnabled()) }
    DisposableEffect(context) {
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                reduced = !animatorsEnabled()
            }
        }
        context.contentResolver.registerContentObserver(
            Settings.Global.getUriFor(Settings.Global.ANIMATOR_DURATION_SCALE),
            false,
            observer
        )
        onDispose { context.contentResolver.unregisterContentObserver(observer) }
    }
    return reduced
}

/** A count that travels to its next value. Snaps when motion is reduced. */
@Composable
fun animatedCount(value: Int, durationMillis: Int = 420): Int {
    val reduce = rememberReduceMotion()
    val animated by animateFloatAsState(
        targetValue = value.toFloat(),
        animationSpec = if (reduce) snap() else tween(durationMillis, easing = FastOutSlowInEasing),
        label = "count"
    )
    return animated.roundToInt()
}

/** Same idea for a 0..1 progress: the ring and the meters travel rather than jump. */
@Composable
fun animatedFraction(value: Float, durationMillis: Int = 500): Float {
    val reduce = rememberReduceMotion()
    val animated by animateFloatAsState(
        targetValue = value.coerceIn(0f, 1f),
        animationSpec = if (reduce) snap() else tween(durationMillis, easing = FastOutSlowInEasing),
        label = "fraction"
    )
    return animated
}

/** Press-scale for cards and rows: the surface takes the press before the action runs. */
fun Modifier.pressScale(
    interactionSource: MutableInteractionSource,
    pressedScale: Float = 0.985f
): Modifier = composed {
    val pressed by interactionSource.collectIsPressedAsState()
    val reduce = rememberReduceMotion()
    val scale by animateFloatAsState(
        targetValue = if (pressed && !reduce) pressedScale else 1f,
        animationSpec = tween(120),
        label = "press"
    )
    scale(scale)
}
