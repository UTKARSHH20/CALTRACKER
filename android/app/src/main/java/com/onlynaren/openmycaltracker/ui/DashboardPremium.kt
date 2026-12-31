package com.onlynaren.openmycaltracker.ui

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ImageShader
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.random.Random

/**
 * Direction I, "Gauge Premium Colour", on Android.
 *
 * The web build carries the same design; this is the Compose reading of it. Three rules hold the
 * look together and are why the values live here instead of in each card:
 *
 *  - one surface: every panel is the same translucent glass over the same warm wash, one radius,
 *    one hairline, one shadow;
 *  - one accent: amber does the work, the three macro hues stay muted underneath it and exist
 *    only so the rings are readable by colour;
 *  - one entrance: the gauge draws, the number counts, nothing else moves.
 *
 * Blur-behind-glass is not available for arbitrary composables, so the panels sit on the wash at
 * low alpha with a light edge instead of sampling what is behind them. Over this wash the result
 * is the same thing the eye reads: a pane, not a plate.
 */
object Dash {
    // Dark: a warm near-black with the light coming from the top left.
    val washTop = Color(0xFF1B1815)
    val washBottom = Color(0xFF0A0A09)
    val glassTop = Color(0x14FFFFFF)
    val glassBottom = Color(0x08FFFFFF)
    val edge = Color(0x1FFFFFFF)
    val edgeSoft = Color(0x14FFFFFF)
    val sheen = Color(0x0FFFFFFF)
    val track = Color(0x0DFFFFFF)
    val grain = Color(0x0AFFFFFF)

    // Light: the same design on paper, so the app's light theme is not a fallback.
    val washTopLight = Color(0xFFF6F2EA)
    val washBottomLight = Color(0xFFEDE8DE)
    val glassTopLight = Color(0xCCFFFFFF)
    val glassBottomLight = Color(0x99FFFFFF)
    val edgeLight = Color(0x14181816)
    val edgeSoftLight = Color(0x10181816)
    val sheenLight = Color(0xE6FFFFFF)
    val trackLight = Color(0x0D181816)
    val grainLight = Color(0x0D000000)

    // Macro hues: muted enough to sit under amber, distinct enough to read without the labels.
    val mProtein = Color(0xFFC29595)
    val mFat = Color(0xFFC0A273)
    val mCarbs = Color(0xFF93A98F)
}

private val DashShape = RoundedCornerShape(20.dp)

@Composable
private fun dark(): Boolean = Cal.extras.isDark

/**
 * The wash behind the whole dashboard: a warm vertical gradient, an amber bloom in the top left,
 * and grain fine enough to read as material rather than dirt.
 *
 * The grain is a small tile repeated by a shader rather than a lattice of circles drawn every
 * frame. Drawing it dot by dot cost about 130,000 draw calls a frame on this window (one per 5px
 * cell), which measured at 143ms of every dashboard frame; as a tiled shader the whole backdrop is
 * three draw calls and the grain is built once, off the frame path.
 */
@Composable
fun DashBackdrop(modifier: Modifier = Modifier) {
    val isDark = dark()
    val top = if (isDark) Dash.washTop else Dash.washTopLight
    val bottom = if (isDark) Dash.washBottom else Dash.washBottomLight
    val bloom = Cal.accent.copy(alpha = if (isDark) 0.10f else 0.07f)
    val specks = if (isDark) Dash.grain else Dash.grainLight
    val grain = remember(specks) { grainTile(specks) }
    Box(
        modifier
            .fillMaxSize()
            .drawWithCache {
                // The whole backdrop is baked once per size into one image: gradients and grain
                // composited at layout time, so a frame is a single image draw rather than three
                // full-screen fills and a per-pixel shader. Measured on the render harness, the
                // shader alone was 32ms of every dashboard frame.
                val baked = bakeBackdrop(size) {
                    drawRect(Brush.verticalGradient(listOf(top, bottom)))
                    drawRect(
                        Brush.radialGradient(
                            colors = listOf(bloom, Color.Transparent),
                            center = Offset(size.width * 0.18f, size.height * 0.02f),
                            radius = size.width * 1.5f
                        )
                    )
                    drawRect(
                        ShaderBrush(ImageShader(grain, TileMode.Repeated, TileMode.Repeated))
                    )
                }
                onDrawBehind { drawImage(baked) }
            }
    )
}

/** Runs the same draw code once into an image, so the frame path is one blit. */
private fun bakeBackdrop(size: Size, draw: DrawScope.() -> Unit): ImageBitmap {
    val width = size.width.toInt().coerceAtLeast(1)
    val height = size.height.toInt().coerceAtLeast(1)
    val image = ImageBitmap(width, height)
    val canvas = androidx.compose.ui.graphics.Canvas(image)
    CanvasDrawScope().draw(
        density = Density(1f),
        layoutDirection = LayoutDirection.Ltr,
        canvas = canvas,
        size = Size(width.toFloat(), height.toFloat()),
        block = draw
    )
    return image
}

/**
 * One tile of grain: the same lattice and jitter the frame used to draw directly, small enough to
 * repeat without a seam. Random dots make the repeat invisible; it is built once per colour.
 */
private fun grainTile(specks: Color, tilePx: Int = 72, step: Float = 5f): ImageBitmap {
    val image = ImageBitmap(tilePx, tilePx)
    val canvas = androidx.compose.ui.graphics.Canvas(image)
    val paint = Paint().apply { color = specks }
    val rnd = Random(1917)
    var y = 0f
    while (y < tilePx) {
        var x = 0f
        while (x < tilePx) {
            val jx = x + rnd.nextFloat() * step
            val jy = y + rnd.nextFloat() * step
            canvas.drawCircle(Offset(jx, jy), 0.7f, paint)
            x += step
        }
        y += step
    }
    return image
}

/**
 * The one panel shape. `hero` adds the amber bloom and a slightly stronger edge, which is the only
 * elevation change in the design.
 */
@Composable
fun DashCard(
    modifier: Modifier = Modifier,
    hero: Boolean = false,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val isDark = dark()
    val accent = Cal.accent
    val edge = when {
        hero && isDark -> Dash.edge
        hero -> Dash.edgeLight
        isDark -> Dash.edgeSoft
        else -> Dash.edgeSoftLight
    }
    val fillTop = if (isDark) Dash.glassTop else Dash.glassTopLight
    val fillBottom = if (isDark) Dash.glassBottom else Dash.glassBottomLight
    val sheen = if (isDark) Dash.sheen else Dash.sheenLight
    val shape = DashShape

    val surface = Modifier
        .shadow(
            elevation = if (hero) 22.dp else 12.dp,
            shape = shape,
            clip = false,
            ambientColor = Color.Black.copy(alpha = if (isDark) 0.55f else 0.16f),
            spotColor = Color.Black.copy(alpha = if (isDark) 0.55f else 0.16f)
        )
        .clip(shape)
        .background(Brush.verticalGradient(listOf(fillTop, fillBottom)))
        .drawWithSheen(hero = hero, sheen = sheen, accent = accent)

    Column(
        modifier = modifier
            .then(surface)
            .border(1.dp, edge, shape)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
    ) {
        content()
    }
}

/** The hairline highlight along the top edge: the thing that makes a pane read as glass. */
private fun Modifier.drawWithSheen(hero: Boolean, sheen: Color, accent: Color): Modifier =
    this.then(
        Modifier.drawBehind {
            drawLine(
                color = sheen,
                start = Offset(0f, 0.5f),
                end = Offset(size.width, 0.5f),
                strokeWidth = 1f
            )
            if (hero) {
                drawRect(
                    Brush.radialGradient(
                        colors = listOf(accent.copy(alpha = 0.07f), Color.Transparent),
                        center = Offset(size.width * 0.10f, 0f),
                        radius = size.width * 1.2f
                    )
                )
            }
        }
    )

/**
 * The hero: a 240-degree gauge with the three macros nested inside it as thinner rings, the kcal
 * figure in the middle, and the scale at the two ends of the arc.
 */
@Composable
fun DashGauge(
    eaten: Int,
    target: Int,
    protein: Double,
    proteinTarget: Double,
    fat: Double,
    fatTarget: Double,
    carbs: Double,
    carbsTarget: Double,
    remaining: Int,
    modifier: Modifier = Modifier
) {
    val isDark = dark()
    val accent = Cal.accent
    val track = if (isDark) Dash.track else Dash.trackLight
    val reduce = rememberReduceMotion()

    fun fraction(value: Double, goal: Double): Float =
        if (goal > 0.0) (value / goal).toFloat().coerceIn(0f, 1f) else 0f

    val mainPct by animateFloatAsState(
        targetValue = if (target > 0) (eaten.toFloat() / target).coerceIn(0f, 1f) else 0f,
        animationSpec = if (reduce) snap() else tween(900, easing = FastOutSlowInEasing),
        label = "gauge"
    )
    val proteinPct by animateFloatAsState(
        targetValue = fraction(protein, proteinTarget),
        animationSpec = if (reduce) snap() else tween(900, easing = FastOutSlowInEasing),
        label = "protein"
    )
    val fatPct by animateFloatAsState(
        targetValue = fraction(fat, fatTarget),
        animationSpec = if (reduce) snap() else tween(900, easing = FastOutSlowInEasing),
        label = "fat"
    )
    val carbsPct by animateFloatAsState(
        targetValue = fraction(carbs, carbsTarget),
        animationSpec = if (reduce) snap() else tween(900, easing = FastOutSlowInEasing),
        label = "carbs"
    )

    val start = 150f
    val sweep = 240f

    Box(
        modifier = modifier.fillMaxWidth().height(220.dp),
        contentAlignment = Alignment.Center
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val mainStroke = 15.dp.toPx()
            // The arc spans 240 degrees, so it is 2r wide but only 1.5r tall: size it by height so
            // the ends of the arc land on the labels instead of floating above them.
            // Leave a band under the arc ends for the 0 / target labels.
            val labelBand = 22.dp.toPx()
            val radius = min(
                (size.width - mainStroke) / 2f,
                (size.height - mainStroke - labelBand) / 1.5f
            )
            val c = Offset(size.width / 2f, size.height / 2f + radius * 0.25f)

            fun ring(r: Float, stroke: Float, color: Color, pct: Float) {
                val topLeft = Offset(c.x - r, c.y - r)
                val box = Size(r * 2f, r * 2f)
                drawArc(
                    color = track,
                    startAngle = start,
                    sweepAngle = sweep,
                    useCenter = false,
                    topLeft = topLeft,
                    size = box,
                    style = Stroke(width = stroke, cap = StrokeCap.Round)
                )
                if (pct > 0f) {
                    drawArc(
                        color = color,
                        startAngle = start,
                        sweepAngle = sweep * pct,
                        useCenter = false,
                        topLeft = topLeft,
                        size = box,
                        style = Stroke(width = stroke, cap = StrokeCap.Round)
                    )
                }
            }

            ring(radius, mainStroke, accent, mainPct)
            ring(radius - 20.dp.toPx(), 6.dp.toPx(), Dash.mProtein, proteinPct)
            ring(radius - 31.dp.toPx(), 6.dp.toPx(), Dash.mFat, fatPct)
            ring(radius - 42.dp.toPx(), 6.dp.toPx(), Dash.mCarbs, carbsPct)
        }

        Column(
            modifier = Modifier.offset(y = 26.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = "${animatedCount(if (remaining >= 0) remaining else -remaining)}",
                style = CalType.display.copy(fontSize = 46.sp, lineHeight = 48.sp, letterSpacing = (-1.6).sp),
                color = Cal.text
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = if (remaining >= 0) "kcal left" else "kcal over",
                style = CalType.sub,
                color = Cal.secondaryText
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = "${animatedCount(eaten)} / $target eaten",
                style = CalType.caption,
                color = Cal.extras.textMuted
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth().align(Alignment.BottomCenter).padding(horizontal = 30.dp),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text("0", style = CalType.caption, color = Cal.extras.textMuted)
            Text("$target", style = CalType.caption, color = Cal.extras.textMuted)
        }
    }
}

/** Protein, fat and carbs under the gauge: a colour, a figure, and what is left of it. */
@Composable
fun DashMacroStrip(
    protein: Double,
    proteinTarget: Double,
    fat: Double,
    fatTarget: Double,
    carbs: Double,
    carbsTarget: Double,
    modifier: Modifier = Modifier
) {
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        DashMacro("Protein", protein, proteinTarget, Dash.mProtein, Modifier.weight(1f))
        DashMacro("Fat", fat, fatTarget, Dash.mFat, Modifier.weight(1f))
        DashMacro("Carbs", carbs, carbsTarget, Dash.mCarbs, Modifier.weight(1f))
    }
}

@Composable
private fun DashMacro(
    label: String,
    value: Double,
    target: Double,
    color: Color,
    modifier: Modifier = Modifier
) {
    Column(modifier) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(6.dp).clip(CircleShape).background(color))
            Spacer(Modifier.width(6.dp))
            Text(label, style = CalType.caption, color = Cal.secondaryText)
        }
        Spacer(Modifier.height(5.dp))
        Row(verticalAlignment = Alignment.Bottom) {
            Text(
                "${value.roundToInt()}",
                style = CalType.stat,
                color = Cal.text
            )
            Text(
                "/${target.roundToInt()} g",
                style = CalType.caption,
                color = Cal.extras.textMuted,
                modifier = Modifier.padding(start = 2.dp, bottom = 1.dp)
            )
        }
    }
}

/**
 * Daily burn, weight and balance in one pane, split by hairlines rather than three separate cards:
 * they are one thought (how the day is going), so they read as one object.
 */
@Composable
fun DashStatRow(
    burn: String,
    burnHint: String,
    weight: String,
    weightHint: String,
    balance: String,
    balanceHint: String,
    modifier: Modifier = Modifier,
    balanceColor: Color = Cal.text
) {
    DashCard(modifier = modifier) {
        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
            DashStatCell("Daily burn", burn, burnHint, Modifier.weight(1f))
            DashHairline()
            DashStatCell("Weight", weight, weightHint, Modifier.weight(1f))
            DashHairline()
            DashStatCell("Balance", balance, balanceHint, Modifier.weight(1f), valueColor = balanceColor)
        }
    }
}

@Composable
private fun DashHairline() {
    val color = if (dark()) Dash.edgeSoft else Dash.edgeSoftLight
    Box(Modifier.width(1.dp).fillMaxHeight().background(color))
}

@Composable
private fun DashStatCell(
    label: String,
    value: String,
    hint: String,
    modifier: Modifier = Modifier,
    valueColor: Color = Cal.text
) {
    Column(modifier.padding(horizontal = 14.dp, vertical = 13.dp)) {
        CalEyebrow(label)
        Spacer(Modifier.height(6.dp))
        Text(value, style = CalType.stat, color = valueColor, maxLines = 1)
        Spacer(Modifier.height(3.dp))
        Text(hint, style = CalType.caption, color = Cal.extras.textMuted, maxLines = 2)
    }
}

/**
 * The title row. On a 411dp phone the count carries its "Open log" hint; below 380dp the hint goes
 * and the count alone is the tap target, so the date never has to break across two lines. The date
 * itself is set to one line in both layouts: a title that wraps mid-word reads as a bug, not a
 * design.
 */
@Composable
fun DashHeader(
    eyebrow: String,
    title: String,
    entriesLabel: String,
    weighInLabel: String,
    onOpenLog: () -> Unit,
    onToggleWeighIn: () -> Unit,
    onAddFood: () -> Unit
) {
    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
        // maxWidth here is the content width: 379dp on a 411dp phone, 328dp on a 360dp one.
        val compact = maxWidth < 350.dp
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Bottom
        ) {
            Column(modifier = Modifier.weight(1f, fill = false)) {
                CalEyebrow(eyebrow)
                Spacer(Modifier.height(4.dp))
                Text(
                    text = title,
                    style = CalType.title,
                    color = Cal.text,
                    maxLines = 1,
                    softWrap = false
                )
            }
            Spacer(Modifier.width(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(CalTokens.radiusControl))
                        .clickable(onClickLabel = "Open today's log", onClick = onOpenLog)
                        .minTouchTarget()
                        .padding(horizontal = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = entriesLabel,
                        style = CalType.caption,
                        color = Cal.secondaryText,
                        maxLines = 1
                    )
                    if (!compact) {
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = "Open log ›",
                            style = CalType.caption.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold),
                            color = Cal.accent,
                            maxLines = 1
                        )
                    }
                }
                Spacer(Modifier.width(4.dp))
                CalButton(
                    label = weighInLabel,
                    onClick = onToggleWeighIn,
                    variant = CalButtonVariant.Secondary,
                    small = true
                )
                Spacer(Modifier.width(4.dp))
                Box(
                    modifier = Modifier
                        .minTouchTarget()
                        .clip(CircleShape)
                        .clickable(onClick = onAddFood),
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(CircleShape)
                            .background(Cal.extras.accentSoft),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Add,
                            contentDescription = "Add food",
                            tint = Cal.accent,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
        }
    }
}
