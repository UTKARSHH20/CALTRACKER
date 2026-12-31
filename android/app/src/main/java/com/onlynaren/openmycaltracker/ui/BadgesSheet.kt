package com.onlynaren.openmycaltracker.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.onlynaren.openmycaltracker.engine.Badge

/**
 * Streak and badges, in the app's own language: quiet surfaces, one accent, no game skin.
 *
 * Everything on this sheet is derived from the log. Nothing is stored except which badge has already
 * been celebrated, so a badge cannot outlive the data that earned it.
 */
@Composable
fun BadgesSheet(
    streaks: com.onlynaren.openmycaltracker.engine.Streaks,
    badges: List<Badge>,
    lastSevenDays: List<DayMark>,
    todayLogged: Boolean,
    onDismiss: () -> Unit
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        BadgesContent(
            streaks = streaks,
            badges = badges,
            lastSevenDays = lastSevenDays,
            todayLogged = todayLogged,
            onDismiss = onDismiss
        )
    }
}

/**
 * The sheet's body, without the dialog window, so a render can show exactly what he will see: the
 * dialog itself draws in its own window, which the screenshot harness cannot capture.
 */
@Composable
internal fun BadgesContent(
    streaks: com.onlynaren.openmycaltracker.engine.Streaks,
    badges: List<Badge>,
    lastSevenDays: List<DayMark>,
    todayLogged: Boolean,
    onDismiss: () -> Unit
) {
    val inset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
        Column(
            Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .navigationBarsPadding()
                .imePadding()
                .padding(start = 20.dp, end = 20.dp, top = 18.dp)
                .padding(bottom = maxOf(inset, 24.dp))
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    CalEyebrow("Streak and badges")
                    Text("Your run", style = CalType.title, color = Cal.text)
                }
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Outlined.Close, contentDescription = "Close", tint = Cal.secondaryText)
                }
            }
            Spacer(Modifier.height(14.dp))

            CalCard(hero = true) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        CalEyebrow("Current streak")
                        Row(verticalAlignment = Alignment.Bottom) {
                            Text("${streaks.current}", style = CalType.display, color = Cal.text)
                            Spacer(Modifier.size(6.dp))
                            Text(
                                if (streaks.current == 1) "day" else "days",
                                style = CalType.body,
                                color = Cal.secondaryText,
                                modifier = Modifier.padding(bottom = 5.dp)
                            )
                        }
                        Text(
                            when {
                                streaks.current == 0 -> "Log anything today to start one"
                                !todayLogged -> "Today is still open · ${streaks.loggedDays} days logged"
                                else -> "Longest run ${streaks.longest} · ${streaks.loggedDays} days logged"
                            },
                            style = CalType.sub,
                            color = Cal.secondaryText
                        )
                    }
                    StreakRing(current = streaks.current, longest = streaks.longest)
                }
                Spacer(Modifier.height(12.dp))
                WeekStrip(lastSevenDays)
            }

            Spacer(Modifier.height(10.dp))
            Text(
                "One log a day keeps the run going; a missed day starts it again. The ring is how close this run is to your best.",
                style = CalType.sub,
                color = Cal.extras.textMuted
            )

            Spacer(Modifier.height(14.dp))
            val earned = badges.count { it.earned }
            CalEyebrow("Badges · $earned of ${badges.size}")
            Spacer(Modifier.height(8.dp))

            LazyVerticalGrid(
                columns = GridCells.Fixed(2),
                modifier = Modifier.fillMaxWidth().weight(1f),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(badges) { badge -> BadgeTile(badge) }
            }
        }
}

/** The last seven days, oldest first: a filled dot for a day with a log, a hollow one for a gap. */
@Composable
private fun WeekStrip(days: List<DayMark>) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        days.forEach { mark ->
            val logged = mark.logged
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                Box(
                    Modifier
                        .size(18.dp)
                        .clip(CircleShape)
                        .background(if (logged) Cal.extras.accentSoft else Cal.extras.sunken)
                        .border(1.dp, if (logged) Cal.accent else Cal.extras.border, CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    if (logged) {
                        Box(
                            Modifier
                                .size(6.dp)
                                .clip(CircleShape)
                                .background(Cal.accent)
                        )
                    }
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    mark.initial,
                    style = CalType.caption,
                    color = Cal.extras.textMuted
                )
            }
        }
    }
}

/** One day in the strip: the initial of its real weekday, and whether anything was logged. */
data class DayMark(val initial: String, val logged: Boolean)

/** A quiet progress ring: the accent fills by how far the current run is from the longest. */
@Composable
private fun StreakRing(current: Int, longest: Int) {
    val fraction = if (longest <= 0) 0f else (current.toFloat() / longest).coerceIn(0f, 1f)
    // Read the theme colours outside the draw scope: they are composable values, the canvas is not.
    val track = Cal.extras.borderStrong
    val accent = Cal.accent
    Box(Modifier.size(64.dp), contentAlignment = Alignment.Center) {
        androidx.compose.foundation.Canvas(Modifier.fillMaxSize()) {
            val stroke = 6.dp.toPx()
            drawCircle(color = track, radius = (size.minDimension - stroke) / 2, style = androidx.compose.ui.graphics.drawscope.Stroke(stroke))
            drawArc(
                color = accent,
                startAngle = -90f,
                sweepAngle = 360f * fraction,
                useCenter = false,
                style = androidx.compose.ui.graphics.drawscope.Stroke(stroke, cap = androidx.compose.ui.graphics.StrokeCap.Round)
            )
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text("best", style = CalType.caption, color = Cal.extras.textMuted)
            Text("$longest", style = CalType.stat, color = Cal.text)
        }
    }
}

@Composable
private fun BadgeTile(badge: Badge) {
    val earned = badge.earned
    Column(
        Modifier
            .clip(androidx.compose.foundation.shape.RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.surface)
            .border(
                1.dp,
                if (earned) Cal.extras.accentLine else Cal.extras.border,
                androidx.compose.foundation.shape.RoundedCornerShape(16.dp)
            )
            .padding(12.dp)
    ) {
        Box(
            Modifier
                .size(30.dp)
                .clip(CircleShape)
                .background(if (earned) Cal.extras.accentSoft else Cal.extras.sunken),
            contentAlignment = Alignment.Center
        ) {
            Text(
                if (earned) "✓" else "·",
                style = CalType.caption,
                color = if (earned) Cal.accent else Cal.extras.textMuted
            )
        }
        Spacer(Modifier.height(8.dp))
        Text(
            badge.id.title,
            style = CalType.headline,
            color = if (earned) Cal.text else Cal.secondaryText
        )
        Text(
            badge.id.detail,
            style = CalType.sub,
            color = Cal.extras.textMuted
        )
        if (!earned && badge.id.target > 1) {
            Spacer(Modifier.height(8.dp))
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(3.dp)
                    .clip(CircleShape)
                    .background(Cal.extras.sunken)
            ) {
                Box(
                    Modifier
                        .fillMaxWidth(badge.fraction)
                        .height(3.dp)
                        .clip(CircleShape)
                        .background(Cal.extras.accentLine)
                )
            }
            Spacer(Modifier.height(4.dp))
            Text(
                "${badge.progress} of ${badge.id.target}",
                style = CalType.caption,
                color = Cal.extras.textMuted,
                textAlign = TextAlign.Start
            )
        }
    }
}
