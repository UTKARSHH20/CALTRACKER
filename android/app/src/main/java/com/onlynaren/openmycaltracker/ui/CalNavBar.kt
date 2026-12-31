package com.onlynaren.openmycaltracker.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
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

// The reel's easings, unchanged.
private val WidthEasing = CubicBezierEasing(0.2f, 0f, 0f, 1f)
private val HeightEasing = CubicBezierEasing(0.3f, 0.65f, 0.05f, 1f)
private val LinkEasing = CubicBezierEasing(0.19f, 1f, 0.22f, 1f)

// The move is still two beats - the pill widens, then it grows taller, then its label arrives -
// but the whole of it is over in about 400ms instead of 920ms. A bar tapped dozens of times a day
// has to be finished before the next tap; the content transition behind it is 220ms, and a pill
// still morphing after the screen has settled reads as lag, not as polish.
private const val WIDTH_MS = 340
private const val HEIGHT_MS = 240
private const val HEIGHT_DELAY_MS = 60
// The label waits for the pill to be wide enough to hold it: fading it in while the pill is still
// 60% wide clips the first and last letters off it, which is the same defect as the stray "Pl",
// only arriving instead of leaving.
private const val LINK_MS = 150
private const val LINK_DELAY_MS = 250
private const val ICON_MS = 200
private const val PRESS_MS = 90
private val ITEM_WIDTH = 48.dp
private val SELECTED_WIDTH = 138.dp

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

    Box(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 16.dp, vertical = 10.dp)
    ) {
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
                    onClick = { onSelect(destination.route) }
                )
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
    onClick: () -> Unit
) {
    val accent = Cal.accent
    val muted = Cal.extras.textMuted
    val interaction = remember { MutableInteractionSource() }

    // Beat one: width. Beat two: height, 120ms behind it. Under reduced motion both are snaps.
    val height by animateDpAsState(
        targetValue = if (selected) 46.dp else 40.dp,
        animationSpec = if (reduceMotion) androidx.compose.animation.core.snap()
        else tween(HEIGHT_MS, delayMillis = HEIGHT_DELAY_MS, easing = HeightEasing),
        label = "navItemHeight"
    )
    val labelAlpha by animateFloatAsState(
        targetValue = if (selected) 1f else 0f,
        animationSpec = if (reduceMotion) androidx.compose.animation.core.snap()
        else tween(LINK_MS, delayMillis = LINK_DELAY_MS, easing = LinkEasing),
        label = "navLabelAlpha"
    )
    val iconAlpha by animateFloatAsState(
        targetValue = if (selected) 1f else 0.62f,
        animationSpec = if (reduceMotion) androidx.compose.animation.core.snap()
        else tween(LINK_MS, easing = LinkEasing),
        label = "navIconAlpha"
    )

    // Beat one: width, animated as a value on this item only. animateContentSize used to
    // re-measure the whole bar on every frame of the move; a width target keeps the layout to the
    // two items that are actually changing.
    val width by animateDpAsState(
        targetValue = if (selected) SELECTED_WIDTH else ITEM_WIDTH,
        animationSpec = if (reduceMotion) androidx.compose.animation.core.snap()
        else tween(WIDTH_MS, easing = WidthEasing),
        label = "navItemWidth"
    )

    // The icon shrank by a dp the instant the pill started moving. On a 20dp glyph that reads as a
    // pop on the first frame of the tap; it is animated with the pill now.
    val iconSize by animateDpAsState(
        targetValue = if (selected) 21.dp else 22.dp,
        animationSpec = if (reduceMotion) androidx.compose.animation.core.snap()
        else tween(ICON_MS, easing = WidthEasing),
        label = "navIconSize"
    )

    // A tap has to be acknowledged on the frame it happens. The pill takes 340ms to arrive, so
    // without this the bar looks deaf until the animation starts.
    val pressed by interaction.collectIsPressedAsState()
    val pressScale by animateFloatAsState(
        targetValue = if (pressed && !reduceMotion) 0.94f else 1f,
        animationSpec = tween(PRESS_MS),
        label = "navPressScale"
    )
    val view = LocalView.current

    val shape = CircleShape
    val rowModifier = if (selected) {
        Modifier
            .height(height)
            .width(width)
            .clip(shape)
            .background(
                Brush.verticalGradient(
                    listOf(accent.copy(alpha = 0.22f), accent.copy(alpha = 0.13f))
                )
            )
            .border(1.dp, accent.copy(alpha = 0.35f), shape)
            .padding(start = 14.dp, end = 16.dp)
    } else {
        Modifier
            .height(height)
            .width(ITEM_WIDTH)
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
                    // The same tick the rest of the app uses for a confirmed action, so switching
                    // a tab feels like the other taps rather than a silent one.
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
            tint = if (selected) accent else muted.copy(alpha = iconAlpha),
            modifier = Modifier.size(iconSize)
        )
        // Only the chosen destination ever has a label. It fades in on arrival; on the way out it
        // goes at once, so a collapsing pill can never show a clipped fragment of the label it is
        // leaving behind ("Pl" sitting where Plan's icon should be).
        if (selected) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Spacer(Modifier.width(8.dp))
                Text(
                    text = destination.label,
                    style = CalType.caption.copy(
                        fontSize = 14.sp,
                        lineHeight = 18.sp,
                        fontWeight = FontWeight.SemiBold
                    ),
                    color = accent.copy(alpha = labelAlpha),
                    maxLines = 1
                )
            }
        }
    }
}
