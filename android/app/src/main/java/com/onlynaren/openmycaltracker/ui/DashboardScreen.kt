package com.onlynaren.openmycaltracker.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material3.Icon
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.onlynaren.openmycaltracker.data.AppSettings
import com.onlynaren.openmycaltracker.data.DayMeta
import com.onlynaren.openmycaltracker.data.FoodItem
import com.onlynaren.openmycaltracker.data.LogEntry
import com.onlynaren.openmycaltracker.data.MessMenu
import com.onlynaren.openmycaltracker.data.PlanConfig
import com.onlynaren.openmycaltracker.data.WeightEntry
import com.onlynaren.openmycaltracker.engine.computeAdaptiveExpenditure
import com.onlynaren.openmycaltracker.engine.computeTrendWeights
import com.onlynaren.openmycaltracker.engine.DayTargets
import com.onlynaren.openmycaltracker.engine.cycledDayTargets
import java.time.format.DateTimeFormatter
import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Locale
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Dashboard, restructured to the same order as the web build: one hero with the
 * single number that matters today, then the week, then the three supporting
 * numbers, then quiet rows for check-in, activity, mess and backup. A brand new
 * account sees one guided card instead of a wall of zeros.
 */
@Composable
fun DashboardScreen(
    logs: List<LogEntry>,
    dayMeta: List<DayMeta>,
    weights: List<WeightEntry>,
    foods: List<FoodItem>,
    plan: PlanConfig,
    settings: AppSettings,
    onSaveWeight: (Double) -> Unit,
    onSaveActivity: (activeBurnedKcal: Int, totalBurnedKcal: Int, steps: Int) -> Unit,
    onSyncHealthConnect: () -> Unit,
    healthStatusText: String?,
    onRunCheckIn: () -> Unit,
    onOpenLog: () -> Unit,
    onOpenMess: (startOnToday: Boolean) -> Unit,
    // Logging a mess meal from the dashboard card, so a meal is one tap from here.
    onLogMess: (List<LogEntry>) -> Unit = {},
    onOpenSettings: () -> Unit,
    // The add-food flow the floating button used to open, now the control in the title row.
    onAddFood: () -> Unit = {},
    // Which app the activity figures came from, once a sync has told us.
    healthSourceLabel: String? = null,
    // Flipping the day between a rest day and a workout day, the way the web build does.
    onSetDayType: (String) -> Unit = {},
    // The streak pill under the header, and the badge sheet it opens. Both derived from the log.
    streakDays: Int = 0,
    longestStreak: Int = 0,
    onOpenBadges: () -> Unit = {},
    // The day the screen shows. Injectable so a render can pin a date the calendar has not
    // reached yet; the app always passes nothing and gets today.
    today: LocalDate = LocalDate.now()
) {
    val view = LocalView.current
    val todayKey = today.toString()

    val kcalByDate = remember(logs) {
        logs.groupBy { it.date }.mapValues { (_, list) -> list.sumOf { it.kcal } }
    }
    val todayLogs = remember(logs, todayKey) { logs.filter { it.date == todayKey } }
    val todayKcal = todayLogs.sumOf { it.kcal }
    val dayType = remember(dayMeta, todayKey) {
        dayMeta.find { it.date == todayKey }?.dayType ?: "rest"
    }
    val targets = remember(plan, dayType) { cycledDayTargets(plan, dayType) }
    val remaining = targets.kcal - todayKcal
    val todayProtein = todayLogs.sumOf { it.protein }
    val todayFat = todayLogs.sumOf { it.fat }
    val todayCarbs = todayLogs.sumOf { it.carbs }

    val weekDays = remember(today) { (6 downTo 0).map { offset -> today.minusDays(offset.toLong()) } }
    val weekValues = remember(weekDays, kcalByDate) { weekDays.map { kcalByDate[it.toString()] ?: 0 } }
    // Which day of the week chart is open, if any. It lives in the chart card, not a sheet, so he
    // can tap across days and compare without leaving the dashboard.
    var weekSelection by remember { mutableStateOf<LocalDate?>(null) }
    val entriesByDate = remember(logs) { logs.groupBy { it.date }.mapValues { (_, list) -> list.size } }
    val burnByDate = remember(dayMeta) {
        dayMeta.associate { meta ->
            meta.date to (if (meta.totalBurnedKcal > 0) meta.totalBurnedKcal else meta.activeBurnedKcal)
        }
    }
    val trend = remember(weights) { computeTrendWeights(weights) }
    val latestTrend = trend.lastOrNull()
    val (estBurn, validDays, isCalibrated) = remember(logs, dayMeta, weights, plan, todayKey) {
        computeAdaptiveExpenditure(logs, dayMeta, weights, plan, todayKey)
    }

    val todayMeta = remember(dayMeta, todayKey) { dayMeta.find { it.date == todayKey } }
    val todayActiveBurn = todayMeta?.activeBurnedKcal ?: 0
    val todayTotalBurn = todayMeta?.totalBurnedKcal ?: 0
    val todaySteps = todayMeta?.steps ?: 0
    val effectiveBurn = if (todayTotalBurn > 0) todayTotalBurn else todayActiveBurn
    val netCalories = todayKcal - effectiveBurn
    val todayWeekday = today.dayOfWeek.value - 1
    val foodsById = remember(foods) { foods.associateBy { it.id } }
    // Today's meals come from the same week the Mess tab edits, so there is one menu, not two.
    val todayMess = remember(settings.messWeekJson, todayWeekday) {
        MessMenu.week(settings)[todayWeekday].orEmpty()
    }
    val relativeSyncText = settings.lastHealthSyncAt?.let { syncedAt ->
        val diffMin = max(0L, (System.currentTimeMillis() - syncedAt) / 60_000L)
        when {
            diffMin < 1L -> "Synced just now"
            diffMin < 60L -> "Synced $diffMin min ago"
            else -> "Synced ${diffMin / 60L} h ago"
        }
    }

    var showWeighIn by remember { mutableStateOf(false) }
    var weightInput by remember { mutableStateOf("") }
    var weightError by remember { mutableStateOf<String?>(null) }
    var showBurnDialog by remember { mutableStateOf(false) }
    var burnInput by remember { mutableStateOf("") }
    var stepsInput by remember { mutableStateOf("") }

    val daysSinceBackup = settings.lastBackupAt?.let {
        ((System.currentTimeMillis() - it) / 86_400_000L).toInt()
    }
    val backupWarning = when {
        logs.size >= 7 && daysSinceBackup == null -> "No backup saved yet — export weekly"
        daysSinceBackup != null && daysSinceBackup >= 30 -> "Last backup was $daysSinceBackup days ago — monthly export overdue"
        daysSinceBackup != null && daysSinceBackup >= 7 -> "Last backup was $daysSinceBackup days ago — weekly export due"
        else -> null
    }

    val isFreshAccount = logs.isEmpty()

    if (showBurnDialog) {
        AlertDialog(
            onDismissRequest = { showBurnDialog = false },
            shape = androidx.compose.foundation.shape.RoundedCornerShape(CalTokens.radiusCard),
            containerColor = MaterialTheme.colorScheme.surface,
            title = { Text("Log calories burned", style = CalType.headline) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    CalTextField(
                        value = burnInput,
                        onValueChange = { burnInput = it },
                        label = "Calories burned (kcal)",
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
                    )
                    CalTextField(
                        value = stepsInput,
                        onValueChange = { stepsInput = it },
                        label = "Steps (optional)",
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
                    )
                }
            },
            confirmButton = {
                CalButton(
                    label = "Save",
                    onClick = {
                        val b = burnInput.toIntOrNull()?.coerceAtLeast(0) ?: todayActiveBurn
                        // A manual day stores total = active, so the field means one thing: the
                        // burn the net is measured against is exactly what he typed. The old
                        // max(existing total, active) quietly made the same field mean two
                        // different things depending on whether a sync had run.
                        val s = stepsInput.toIntOrNull()?.coerceAtLeast(0) ?: todaySteps
                        onSaveActivity(b, b, s)
                        performActionHaptic(view)
                        showBurnDialog = false
                    }
                )
            },
            dismissButton = {
                CalButton(
                    label = "Cancel",
                    variant = CalButtonVariant.Ghost,
                    onClick = { showBurnDialog = false }
                )
            }
        )
    }

    Box(modifier = Modifier.fillMaxSize()) {
    DashBackdrop()
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            DashHeader(
                eyebrow = today.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.getDefault()),
                title = "${today.month.getDisplayName(TextStyle.SHORT, Locale.getDefault())} ${today.dayOfMonth}",
                entriesLabel = if (todayLogs.isEmpty()) "Nothing logged"
                else "${todayLogs.size} ${if (todayLogs.size == 1) "entry" else "entries"}",
                weighInLabel = if (showWeighIn) "Cancel" else "Log weight",
                onOpenLog = onOpenLog,
                onToggleWeighIn = {
                    weightError = null
                    showWeighIn = !showWeighIn
                },
                onAddFood = onAddFood
            )
        }

        item {
            StreakPill(current = streakDays, longest = longestStreak, onClick = onOpenBadges)
        }

        item {
            DayTypeToggle(dayType = dayType, targets = targets, onSet = onSetDayType)
        }

        if (showWeighIn) {
            item {
                DashCard {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        CalTextField(
                            value = weightInput,
                            onValueChange = {
                                weightInput = it
                                weightError = null
                            },
                            modifier = Modifier.weight(1f),
                            placeholder = latestTrend?.let { "Today's weight (last ${"%.1f".format(it.trendKg)} kg)" }
                                ?: "Today's weight (kg)",
                            supportingText = weightError,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal)
                        )
                        CalButton(
                            label = "Save",
                            onClick = {
                                val w = weightInput.toDoubleOrNull()
                                if (w != null && w in 25.0..300.0) {
                                    onSaveWeight((w * 100.0).roundToInt() / 100.0)
                                    performActionHaptic(view)
                                    weightInput = ""
                                    showWeighIn = false
                                } else {
                                    weightError = "Enter a weight between 25 and 300 kg"
                                }
                            },
                            modifier = Modifier.padding(top = 6.dp)
                        )
                    }
                }
            }
        }

        // Hero: the one number that matters today, drawn as the gauge.
        item {
            DashCard(hero = true) {
                if (isFreshAccount) {
                    Column(
                        modifier = Modifier.padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        CalEyebrow("Day one")
                        Text("Your log starts empty", style = CalType.title, color = Cal.text)
                        Text(
                            "Log what you eat and this screen becomes your daily target, weekly trend and " +
                                "adaptive burn. Your targets are already set to ${targets.kcal} kcal " +
                                "and ${targets.protein} g protein.",
                            style = CalType.sub,
                            color = Cal.secondaryText
                        )
                        Spacer(Modifier.height(4.dp))
                        CalButton(
                            label = "Log your first meal",
                            onClick = onOpenLog,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                } else {
                    Column(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            CalEyebrow("Today's intake")
                            // The header above already says "Nothing logged" on an empty day; the
                            // card only adds the count once there is one to add.
                            if (todayLogs.isNotEmpty()) {
                                Text(
                                    text = "${todayLogs.size} ${if (todayLogs.size == 1) "entry" else "entries"}",
                                    style = CalType.caption,
                                    color = Cal.extras.textMuted
                                )
                            }
                        }
                        DashGauge(
                            eaten = animatedCount(todayKcal),
                            target = targets.kcal,
                            protein = todayProtein,
                            proteinTarget = targets.protein.toDouble(),
                            fat = todayFat,
                            fatTarget = targets.fat.toDouble(),
                            carbs = todayCarbs,
                            carbsTarget = targets.carbs.toDouble(),
                            remaining = remaining
                        )
                        DashMacroStrip(
                            protein = todayProtein,
                            proteinTarget = targets.protein.toDouble(),
                            fat = todayFat,
                            fatTarget = targets.fat.toDouble(),
                            carbs = todayCarbs,
                            carbsTarget = targets.carbs.toDouble()
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(CalTokens.radiusControl))
                                .clickable(onClick = onOpenLog)
                                .padding(vertical = 4.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                if (todayLogs.isEmpty()) "Nothing logged today yet"
                                else "${todayLogs.size} ${if (todayLogs.size == 1) "entry" else "entries"} logged today",
                                style = CalType.caption,
                                color = Cal.extras.textMuted
                            )
                            Text(
                                "Open today's log ›",
                                style = CalType.caption.copy(fontWeight = FontWeight.SemiBold),
                                color = Cal.accent
                            )
                        }
                    }
                }
            }
        }

        // The week.
        item {
            DashCard {
                Column(
                    modifier = Modifier
                        .padding(16.dp)
                        // A tap on the card outside a bar or a button closes the open day. The bars
                        // and the Close button consume their own taps, so this only sees the rest.
                        .pointerInput(Unit) {
                            detectTapGestures { weekSelection = null }
                        }
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.Bottom
                    ) {
                        Text("This week", style = CalType.headline, color = Cal.text)
                        Text(
                            "Target ${targets.kcal} kcal",
                            style = CalType.caption,
                            color = Cal.secondaryText
                        )
                    }
                    Spacer(Modifier.height(14.dp))
                    if (weekValues.all { it == 0 }) {
                        CalEmptyState(
                            title = "No meals logged this week",
                            body = "Bars appear here as you log. Your daily target is ${targets.kcal} kcal.",
                            action = {
                                CalButton(
                                    label = "Log a meal",
                                    onClick = onOpenLog,
                                    variant = CalButtonVariant.Secondary,
                                    small = true
                                )
                            }
                        )
                    } else {
                        WeekBars(
                            values = weekValues,
                            days = weekDays,
                            today = today,
                            target = targets.kcal,
                            selected = weekSelection,
                            onSelect = { picked ->
                                weekSelection = if (picked == weekSelection) null else picked
                                if (picked != null) performActionHaptic(view)
                            }
                        )
                        Spacer(Modifier.height(8.dp))
                        Row(modifier = Modifier.fillMaxWidth()) {
                            weekDays.forEach { d ->
                                Text(
                                    text = d.dayOfWeek.getDisplayName(TextStyle.NARROW, Locale.getDefault()),
                                    style = CalType.caption,
                                    color = when {
                                        d == weekSelection -> Cal.accent
                                        d == today -> Cal.text
                                        else -> Cal.extras.textMuted
                                    },
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                        weekSelection?.let { day ->
                            Spacer(Modifier.height(10.dp))
                            WeekDayDetail(
                                day = day,
                                kcal = kcalByDate[day.toString()] ?: 0,
                                entries = entriesByDate[day.toString()] ?: 0,
                                target = targets.kcal,
                                burn = burnByDate[day.toString()] ?: 0,
                                onClose = { weekSelection = null }
                            )
                        }
                    }
                }
            }
        }

        // The three supporting numbers, in one pane split by hairlines.
        item {
            DashStatRow(
                burn = "$estBurn",
                burnHint = if (isCalibrated) "est. kcal/day" else "$validDays of 10 days",
                weight = latestTrend?.let { "${"%.1f".format(it.trendKg)} kg" } ?: "—",
                weightHint = if (latestTrend == null) "No weigh-ins yet" else "trend",
                balance = if (effectiveBurn > 0) "${if (netCalories >= 0) "+" else ""}$netCalories" else "—",
                balanceHint = if (effectiveBurn > 0) "kcal vs burn" else "No activity yet",
                balanceColor = if (effectiveBurn > 0) Cal.accent else Cal.text
            )
        }

        // Check-in: quiet until there is enough data to act on.
        item {
            DashCard {
                CalQuietRow(
                    title = if (isCalibrated) "Weekly check-in ready" else "Building your baseline",
                    detail = if (isCalibrated) "Review the week and update your targets"
                    else "$validDays/10 logged days",
                    actionLabel = "Review plan",
                    actionVariant = if (isCalibrated) CalButtonVariant.Primary else CalButtonVariant.Secondary,
                    onAction = {
                        onRunCheckIn()
                        performActionHaptic(view)
                    }
                )
            }
        }

        // Activity.
        item {
            DashCard {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.Top
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Activity", style = CalType.headline, color = Cal.text)
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = if (todayActiveBurn > 0 || todaySteps > 0) {
                                    "$todayActiveBurn kcal burned · $todaySteps steps"
                                } else {
                                    "Sync active kcal and steps from Health Connect, or enter them by hand."
                                },
                                style = CalType.caption,
                                color = Cal.secondaryText
                            )
                            if (relativeSyncText != null) {
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    text = if (healthSourceLabel.isNullOrBlank()) relativeSyncText
                                    else "$relativeSyncText · $healthSourceLabel",
                                    style = CalType.caption,
                                    color = Cal.extras.textMuted,
                                    // Two lines: a long source name ("Fitbit on your Pixel") was
                                    // being cut mid-word at 390dp on one.
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            // The total burn the net below is measured against, on the same card
                            // and under its own label: two numbers, no ambiguity about which is
                            // which, and -860 can be checked against both.
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = if (todayTotalBurn > 0) "Total burn $todayTotalBurn kcal"
                                else "No total burn reported",
                                style = CalType.caption,
                                color = Cal.secondaryText
                            )
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(horizontalAlignment = Alignment.End) {
                            Text(
                                text = if (netCalories >= 0) "+$netCalories" else "$netCalories",
                                style = CalType.stat,
                                color = Cal.accent
                            )
                            // The label follows what the number is actually measured against.
                            CalEyebrow(if (todayTotalBurn > 0) "net vs total burn" else "net vs active burn")
                        }
                    }
                    if (!healthStatusText.isNullOrBlank() && !healthStatusText.startsWith("Synced from Health Connect")) {
                        Text(healthStatusText, style = CalType.caption, color = Cal.secondaryText)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        CalButton(
                            label = "Sync now",
                            onClick = {
                                onSyncHealthConnect()
                                performActionHaptic(view)
                            },
                            small = true
                        )
                        CalButton(
                            label = "Enter manually",
                            onClick = {
                                burnInput = if (todayActiveBurn > 0) todayActiveBurn.toString() else ""
                                stepsInput = if (todaySteps > 0) todaySteps.toString() else ""
                                showBurnDialog = true
                            },
                            variant = CalButtonVariant.Secondary,
                            small = true
                        )
                    }
                }
            }
        }

        // Today's mess: the same four meal cards the Mess tab uses, read from that week.
        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        CalEyebrow("Mess · ${MessMenu.WEEKDAY_LABELS[todayWeekday]}")
                        Spacer(Modifier.height(4.dp))
                        Text("Today's mess", style = CalType.headline, color = Cal.text)
                    }
                    CalButton(
                        label = "Edit menu",
                        onClick = { onOpenMess(false) },
                        variant = CalButtonVariant.Ghost,
                        small = true
                    )
                }
                if (todayMess.isEmpty()) {
                    DashCard(onClick = { onOpenMess(false) }) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text("No mess menu for today", style = CalType.sub, color = Cal.text)
                            Text(
                                "The Mess tab holds the week. Fill today in once and logging a meal is one tap.",
                                style = CalType.caption,
                                color = Cal.secondaryText
                            )
                        }
                    }
                } else {
                    MessDayMeals(
                        dayIndex = todayWeekday,
                        meals = todayMess,
                        editable = false,
                        logDate = today,
                        onLogEntries = onLogMess,
                        onUpdateMeal = { _, _ -> }
                    )
                }
            }
        }

        if (backupWarning != null) {
            item {
                DashCard {
                    CalQuietRow(
                        title = backupWarning,
                        actionLabel = "Export",
                        actionVariant = CalButtonVariant.Soft,
                        onAction = onOpenSettings,
                        onClick = onOpenSettings
                    )
                }
            }
        }
    }
    }
}

@Composable
private fun MacroMeter(
    label: String,
    value: Double,
    target: Double,
    color: androidx.compose.ui.graphics.Color,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(label, style = CalType.caption, color = Cal.secondaryText)
            Text(
                "${value.roundToInt()}",
                style = CalType.caption.copy(fontWeight = FontWeight.SemiBold),
                color = Cal.text
            )
        }
        Spacer(Modifier.height(6.dp))
        CalMeter(value = value, max = target, color = color, height = 5.dp)
        Spacer(Modifier.height(3.dp))
        Text(
            "of ${target.roundToInt()} g",
            style = CalType.caption,
            color = Cal.extras.textMuted
        )
    }
}

@Composable
private fun CalorieRing(eaten: Int, target: Int, modifier: Modifier = Modifier) {
    val pct = if (target > 0) min(1f, max(0f, eaten.toFloat() / target)) else 0f
    val accent = Cal.accent
    Canvas(modifier = modifier) {
        val stroke = 7.dp.toPx()
        drawArc(
            color = CalTokens.surfaceSunken,
            startAngle = 0f,
            sweepAngle = 360f,
            useCenter = false,
            style = Stroke(width = stroke)
        )
        if (pct > 0f) {
            drawArc(
                color = accent,
                startAngle = -90f,
                sweepAngle = 360f * pct,
                useCenter = false,
                style = Stroke(width = stroke, cap = StrokeCap.Round)
            )
        }
    }
}

@Composable
private fun WeekBars(
    values: List<Int>,
    days: List<LocalDate>,
    today: LocalDate,
    target: Int,
    selected: LocalDate? = null,
    onSelect: (LocalDate?) -> Unit = {}
) {
    val extras = Cal.extras
    val accent = Cal.accent
    val mutedBar = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.38f)
    val maxValue = maxOf(target * 1.15f, (values.maxOrNull() ?: 100).toFloat())
    val selectedIndex = days.indexOf(selected)
    Box(modifier = Modifier.fillMaxWidth()) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(88.dp)
        ) {
            val slot = size.width / values.size
            val barWidth = min(22.dp.toPx(), slot * 0.5f)
            // Target line: the same reference on every bar, so a day reads against it.
            val targetY = size.height - (target / maxValue) * size.height
            drawLine(
                color = extras.borderStrong,
                start = Offset(0f, targetY),
                end = Offset(size.width, targetY),
                strokeWidth = 1f,
                pathEffect = androidx.compose.ui.graphics.PathEffect.dashPathEffect(
                    floatArrayOf(6f, 6f),
                    0f
                )
            )
            // Geometry first, so the open day's frame can hug its own bar.
            val barHeights = values.map { kcal ->
                size.height * (if (kcal == 0) 0.03f else min(1f, kcal / maxValue))
            }
            if (selectedIndex in values.indices) {
                // A frame around the chosen bar, not the whole slot: a day with nothing logged
                // keeps its small stub instead of looking like a tall bar.
                val pad = 4.dp.toPx()
                val frameHeight = if (barHeights[selectedIndex] + pad * 2 > 18.dp.toPx()) {
                    barHeights[selectedIndex] + pad * 2
                } else 18.dp.toPx()
                val frameTop = (size.height - frameHeight).coerceAtLeast(0f)
                val frameLeft = selectedIndex * slot + (slot - barWidth) / 2f - pad
                val frameSize = Size(barWidth + pad * 2, frameHeight)
                drawRoundRect(
                    color = extras.accentSoft.copy(alpha = 0.30f),
                    topLeft = Offset(frameLeft, frameTop),
                    size = frameSize,
                    cornerRadius = CornerRadius(8.dp.toPx(), 8.dp.toPx())
                )
                drawRoundRect(
                    color = accent.copy(alpha = 0.55f),
                    topLeft = Offset(frameLeft, frameTop),
                    size = frameSize,
                    cornerRadius = CornerRadius(8.dp.toPx(), 8.dp.toPx()),
                    style = Stroke(width = 1.dp.toPx())
                )
            }
            values.forEachIndexed { index, kcal ->
                val barHeight = barHeights[index]
                val x = index * slot + (slot - barWidth) / 2f
                drawRoundRect(
                    color = when {
                        kcal == 0 -> CalTokens.surfaceSunken
                        days[index] == today -> accent
                        else -> mutedBar
                    },
                    topLeft = Offset(x, size.height - barHeight),
                    size = Size(barWidth, barHeight),
                    cornerRadius = CornerRadius(5.dp.toPx(), 5.dp.toPx())
                )
            }
        }
        // A tap slot per day across the whole chart: at seven bars the slot is about 50dp wide, so
        // even the few-pixel stub of a day with nothing logged is easy to hit.
        Row(modifier = Modifier.fillMaxWidth().height(104.dp)) {
            days.forEachIndexed { index, day ->
                val label = day.format(DateTimeFormatter.ofPattern("EEE d MMM"))
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clickable { onSelect(day) }
                        .semantics {
                            contentDescription = "Calories for $label"
                            role = Role.Button
                        }
                )
            }
        }
    }
}

/**
 * The day behind one bar: what was eaten, the target it is measured against, and the balance
 * against that day's burn. A day with nothing logged says so instead of showing a zero.
 */
@Composable
private fun WeekDayDetail(
    day: LocalDate,
    kcal: Int,
    entries: Int,
    target: Int,
    burn: Int,
    onClose: () -> Unit
) {
    val extras = Cal.extras
    val net = kcal - burn
    val shape = RoundedCornerShape(14.dp)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(extras.sunken)
            .border(1.dp, extras.border, shape)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    day.format(DateTimeFormatter.ofPattern("EEEE d MMMM")),
                    style = CalType.sub.copy(fontWeight = FontWeight.SemiBold),
                    color = Cal.text
                )
                Text(
                    when {
                        entries == 0 -> "Nothing logged"
                        entries == 1 -> "1 entry"
                        else -> "$entries entries"
                    },
                    style = CalType.caption,
                    color = Cal.secondaryText
                )
            }
            CalButton(
                label = "Close",
                onClick = onClose,
                variant = CalButtonVariant.Ghost,
                small = true
            )
        }

        if (entries == 0) {
            Text(
                "Nothing logged this day. The bar is a placeholder, not a zero.",
                style = CalType.caption,
                color = Cal.secondaryText
            )
        } else {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                WeekDayStat(
                    label = "Eaten",
                    value = "$kcal",
                    hint = "kcal",
                    modifier = Modifier.weight(1f)
                )
                WeekDayStat(
                    label = "Target",
                    value = "$target",
                    hint = "kcal",
                    modifier = Modifier.weight(1f)
                )
                WeekDayStat(
                    label = "Balance",
                    value = if (burn > 0) "${if (net >= 0) "+" else ""}$net" else "—",
                    hint = if (burn > 0) "kcal vs burn" else "no burn recorded",
                    valueColor = if (burn > 0) Cal.accent else Cal.text,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
private fun WeekDayStat(
    label: String,
    value: String,
    hint: String,
    modifier: Modifier = Modifier,
    valueColor: androidx.compose.ui.graphics.Color = Cal.text
) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(label.uppercase(), style = CalType.caption, color = Cal.extras.textMuted)
        Text(value, style = CalType.title, color = valueColor)
        Text(hint, style = CalType.caption, color = Cal.secondaryText)
    }
}


/**
 * Rest day or workout day, and what that does to the number.
 *
 * The web build has carried this on the dashboard and the log since carb cycling; Android had the
 * field and never used it, so the app told him he had 2,279 kcal of room on a day the web called
 * 2,006. One tap flips the day, and the figure moves with it.
 */
@Composable
private fun DayTypeToggle(dayType: String, targets: DayTargets, onSet: (String) -> Unit) {
    val workout = dayType == "workout"
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.End,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(999.dp))
                .background(Cal.accent.copy(alpha = 0.12f))
                .clickable { onSet(if (workout) "rest" else "workout") }
                .padding(horizontal = 10.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                if (workout) "Workout day" else "Rest day",
                style = CalType.caption.copy(fontWeight = FontWeight.SemiBold),
                color = Cal.accent
            )
            Spacer(Modifier.width(6.dp))
            Text("${targets.kcal} kcal", style = CalType.caption, color = Cal.extras.textMuted)
        }
    }
}

/**
 * The one-line streak on the dashboard. Quiet on purpose: it reads as another line of the app, and
 * opens the badge sheet when tapped.
 */
@Composable
private fun StreakPill(current: Int, longest: Int, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(androidx.compose.foundation.shape.RoundedCornerShape(14.dp))
            .background(MaterialTheme.colorScheme.surface)
            .border(1.dp, Cal.extras.border, androidx.compose.foundation.shape.RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            Modifier
                .size(10.dp)
                .clip(androidx.compose.foundation.shape.CircleShape)
                .background(if (current > 0) Cal.accent else Cal.extras.border)
        )
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(
                if (current == 0) "No streak yet" else "$current day streak",
                style = CalType.headline,
                color = Cal.text
            )
            Text(
                if (longest <= 0) "Log something today to start one"
                else "Longest $longest · see your badges",
                style = CalType.sub,
                color = Cal.extras.textMuted
            )
        }
        Text("›", style = CalType.title, color = Cal.extras.textMuted)
    }
}
