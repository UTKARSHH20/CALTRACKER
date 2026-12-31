package com.onlynaren.openmycaltracker.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * The bottom bar, rebuilt from the nine steps in the navigation reel.
 *
 * The reel is a website: one floating pill that morphs into a frosted panel of very large links.
 * A phone bar cannot open a panel - five destinations get tapped dozens of times a day, so the
 * bar has to navigate on the first tap. What carries over is the *idea* of the morph: one object
 * that grows around the thing you chose instead of a static row with an indicator sliding under it.
 *
 * Step by step:
 *  1. Declutter - no indicator pill, no ripple, no labels on destinations you are not on.
 *  2. Icons stay (see below).
 *  3. Bar and panel are one object: the bar is the panel, and the chosen destination becomes a
 *     pill inside it rather than a separate highlight behind it.
 *  4. Type with character: the active label is 14sp semibold, up from Material's 12sp medium.
 *  5. Padding: the bar floats 16dp in from the sides and 10dp up, with real air inside.
 *  6. Corners: 30dp on the bar, a full pill on the active item.
 *  7. Frosted glass in the dashboard's own language - warm near-black, one hairline, one shadow.
 *  8. The opening is two beats, with the reel's own easings: the pill widens first, then grows in
 *     height 120ms later.
 *  9. The other destinations dim while one is chosen, the way the reel fades its other links.
 *
 * Why the icons stay: the reel can drop icons because four links get a whole panel and 44px type.
 * Five destinations in a 358dp bar cannot. Without icons the labels would have to shrink to fit,
 * which is the opposite of step 4, and a bar of five tiny words is slower to read at a glance than
 * five glyphs. So the icon is what stays legible when a destination is not the chosen one, and the
 * label appears, large, on the one that is.
 */
data class CalNavDestination(
    val route: String,
    val label: String,
    val icon: ImageVector
)

// The move is one physics gesture, not a sequence of timed steps.
//
// Every duration here used to be a tween: a fixed 340ms widen, a height that started 60ms later, a
// label that faded on its own schedule. Each of those stopped dead at its own moment, which is what
// reads as mechanical however short the timings get - three small animations that happen to overlap
// are still three animations.
//
// Now one spring opens the pill and the label's opacity is a function of the pill's own width, so
// there is no second timeline to fall out of step with the first. The collapse uses a stiffer,
// more damped spring than the open, so the destination you left gets out of the way instead of
// shrinking in lockstep with the one arriving.
private val ExpandSpring = spring<Dp>(dampingRatio = 0.66f, stiffness = 340f, visibilityThreshold = 0.1.dp)
private val CollapseSpring = spring<Dp>(dampingRatio = 0.92f, stiffness = 700f, visibilityThreshold = 0.1.dp)
private val HeightSpring = spring<Dp>(dampingRatio = 0.78f, stiffness = 380f, visibilityThreshold = 0.1.dp)
private val IconSpring = spring<Float>(dampingRatio = 0.50f, stiffness = 420f, visibilityThreshold = 0.01f)

private val ITEM_WIDTH = 48.dp
private val SELECTED_WIDTH = 146.dp
// The narrowest a pill may be: wide enough for "Dashboard" at 14sp plus its padding. Below this
// the destinations give up width instead, so the label always has room to arrive in.
private val MIN_PILL_WIDTH = 140.dp
private val ITEM_HEIGHT = 40.dp
private val SELECTED_HEIGHT = 46.dp
private val ICON_BOX = 22.dp
private val LABEL_LEADING = 12.dp
private val LABEL_GAP = 8.dp
private val LABEL_TRAILING = 12.dp
// How much wider than its own contents the pill has to be before the label is fully visible. The
// label fades in across this slack, so at the moment its first pixel appears the pill can already
// hold the whole word: it can never be cut by the pill on the way in.
private val LABEL_FADE_SLACK = 20.dp

@Composable
fun CalBottomNav(
    currentRoute: String?,
    destinations: List<CalNavDestination>,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val isDark = Cal.extras.isDark
    val shape = RoundedCornerShape(30.dp)
    val fillTop = if (isDark) Color(0xF5121110) else Color(0xF7FFFFFF)
    val fillBottom = if (isDark) Color(0xF20B0B0A) else Color(0xF2F7F4EE)
    val edge = if (isDark) Color(0x1FFFFFFF) else Color(0x14181816)
    val sheen = if (isDark) Color(0x14FFFFFF) else Color(0xF2FFFFFF)
    val reduce = rememberReduceMotion()
    val density = LocalDensity.current
    val measurer = rememberTextMeasurer()
    val labelStyle = remember {
        CalType.caption.copy(fontSize = 14.sp, lineHeight = 18.sp, fontWeight = FontWeight.SemiBold)
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 16.dp, vertical = 10.dp)
    ) {
        // The pill and the destinations have to add up to the width of the bar on every phone. On a
        // 360dp screen the fixed sizes did not: the row squeezed the last destination, and a pill
        // that is squeezed cannot hold its label. So the widths are solved for the space, and the
        // pill is sized from the widest label actually in the bar rather than from a constant -
        // a hard-coded 146dp was 1dp short of "Settings" on a 360dp screen, which is enough for the
        // label to stay hidden.
        BoxWithConstraints {
        val available = maxWidth - 14.dp
        val gaps = (destinations.size - 1).coerceAtLeast(1)
        val widestLabel = with(density) {
            destinations.maxOf { d ->
                measurer.measure(text = d.label, style = labelStyle, maxLines = 1).size.width.toDp()
            }
        }
        val pillNeeded = widestLabel + LABEL_LEADING + ICON_BOX + LABEL_GAP + LABEL_TRAILING + 10.dp
        val itemWidth = minOf(ITEM_WIDTH, (available - pillNeeded) / gaps).coerceAtLeast(38.dp)
        val roomForPill = available - itemWidth * gaps
        val selectedWidth = maxOf(pillNeeded, minOf(SELECTED_WIDTH, roomForPill))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(58.dp)
                .shadow(
                    elevation = 24.dp,
                    shape = shape,
                    clip = false,
                    ambientColor = Color.Black.copy(alpha = if (isDark) 0.60f else 0.18f),
                    spotColor = Color.Black.copy(alpha = if (isDark) 0.60f else 0.18f)
                )
                .clip(shape)
                .background(Brush.verticalGradient(listOf(fillTop, fillBottom)))
                .border(1.dp, edge, shape)
                .padding(horizontal = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            destinations.forEach { destination ->
                CalNavItem(
                    destination = destination,
                    selected = currentRoute == destination.route,
                    reduceMotion = reduce,
                    sheen = sheen,
                    itemWidth = itemWidth,
                    selectedWidth = selectedWidth,
                    onClick = { onSelect(destination.route) }
                )
            }
        }
        }
    }
}

@Composable
private fun CalNavItem(
    destination: CalNavDestination,
    selected: Boolean,
    reduceMotion: Boolean,
    sheen: Color,
    itemWidth: Dp,
    selectedWidth: Dp,
    onClick: () -> Unit
) {
    val accent = Cal.accent
    val muted = Cal.extras.textMuted
    val interaction = remember { MutableInteractionSource() }
    val density = LocalDensity.current

    val width by animateDpAsState(
        targetValue = if (selected) selectedWidth else itemWidth,
        animationSpec = if (reduceMotion) androidx.compose.animation.core.snap<Dp>()
        else if (selected) ExpandSpring else CollapseSpring,
        label = "navItemWidth"
    )
    val height by animateDpAsState(
        targetValue = if (selected) SELECTED_HEIGHT else ITEM_HEIGHT,
        animationSpec = if (reduceMotion) androidx.compose.animation.core.snap<Dp>() else HeightSpring,
        label = "navItemHeight"
    )
    // The icon is drawn at one layout size and scaled, so selecting a destination never triggers a
    // re-measure of the row - only a draw-time transform.
    val iconScale by animateFloatAsState(
        targetValue = if (selected) 1f else (ICON_BOX.value - 1f) / ICON_BOX.value,
        animationSpec = if (reduceMotion) androidx.compose.animation.core.snap<Float>() else IconSpring,
        label = "navIconScale"
    )

    val pressed by interaction.collectIsPressedAsState()
    val pressScale by animateFloatAsState(
        targetValue = if (pressed && !reduceMotion) 0.94f else 1f,
        animationSpec = spring(dampingRatio = 0.6f, stiffness = 900f),
        label = "navPressScale"
    )
    val view = LocalView.current

    // Built once: a fresh TextStyle instance every frame would re-key the measurement below and
    // re-measure the label on every animated frame.
    val labelStyle = remember {
        CalType.caption.copy(fontSize = 14.sp, lineHeight = 18.sp, fontWeight = FontWeight.SemiBold)
    }
    // The label's own width, measured without the pill's constraint, so the fade can start at the
    // exact point the pill is wide enough to hold it rather than at a guessed delay.
    val measurer = rememberTextMeasurer()
    val labelWidthPx = remember(destination.label) {
        measurer.measure(text = destination.label, style = labelStyle, maxLines = 1).size.width
    }
    val contentPx = with(density) {
        (LABEL_LEADING + ICON_BOX + LABEL_GAP + LABEL_TRAILING).roundToPx()
    } + labelWidthPx
    // The width the row actually gave this item, which on a narrow phone can be less than the
    // width it asked for: the label has to fit inside what is there, not inside the target.
    var laidOutPx by remember { mutableIntStateOf(0) }
    val pillPx = if (laidOutPx > 0) minOf(laidOutPx, with(density) { width.roundToPx() })
                 else with(density) { width.roundToPx() }
    val slackPx = pillPx - contentPx
    // Fade across the room this particular label has at rest, so a wide label and a narrow one both
    // reach full opacity exactly as the pill settles.
    val restSlackPx = with(density) { selectedWidth.roundToPx() } - contentPx
    val fadeSlackPx = minOf(
        with(density) { LABEL_FADE_SLACK.roundToPx() },
        maxOf(restSlackPx, 1)
    ).toFloat()
    val labelAlpha = navLabelAlpha(selected, slackPx, fadeSlackPx)

    val shape = CircleShape
    // The size is read before the padding, so it is the pill's own width: read after the padding it
    // reports the content box, which made every label look 24dp tighter than it was and left the
    // settled label at partial opacity on a narrow phone.
    val rowModifier = if (selected) {
        Modifier
            .height(height)
            .width(width)
            .onSizeChanged { laidOutPx = it.width }
            .clip(shape)
            .background(
                Brush.verticalGradient(
                    listOf(accent.copy(alpha = 0.22f), accent.copy(alpha = 0.13f))
                )
            )
            .border(1.dp, accent.copy(alpha = 0.35f), shape)
            .padding(start = LABEL_LEADING, end = LABEL_TRAILING)
    } else {
        Modifier
            .height(height)
            .width(width)
            .onSizeChanged { laidOutPx = it.width }
            .clip(shape)
    }

    Row(
        modifier = rowModifier
            .graphicsLayer {
                scaleX = pressScale
                scaleY = pressScale
            }
            .clickable(
                interactionSource = interaction,
                indication = null,
                onClick = {
                    performActionHaptic(view)
                    onClick()
                }
            ),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        Icon(
            imageVector = destination.icon,
            contentDescription = destination.label,
            tint = if (selected) accent else muted.copy(alpha = 0.62f),
            modifier = Modifier
                .size(ICON_BOX)
                .graphicsLayer {
                    scaleX = iconScale
                    scaleY = iconScale
                }
        )
        if (selected) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Spacer(Modifier.width(LABEL_GAP))
                Text(
                    text = destination.label,
                    style = labelStyle,
                    color = accent.copy(alpha = labelAlpha),
                    maxLines = 1
                )
            }
        }
    }
}

/**
 * The label's opacity for a pill of a given width.
 *
 * This is the whole safety property of the transition, so it is a function with a test rather than
 * an expression buried in the composable: a label is visible only once the pill is at least as wide
 * as its own contents, which is what stops a word being cut by the pill as it opens. A destination
 * that is not chosen has no label on any frame - the word leaves with the pill instead of lingering
 * inside it, which is the defect he reported as a stray "Pl".
 */
internal fun navLabelAlpha(selected: Boolean, slackPx: Int, fadeSlackPx: Float): Float {
    if (!selected || fadeSlackPx <= 0f) return if (selected) 1f else 0f
    return (slackPx / fadeSlackPx).coerceIn(0f, 1f)
}
