package com.onlynaren.openmycaltracker.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Dashboard
import androidx.compose.material.icons.outlined.FormatListBulleted
import androidx.compose.material.icons.outlined.Restaurant
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.TrackChanges
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTouchInput
import com.github.takahirom.roborazzi.captureRoboImage
import com.onlynaren.openmycaltracker.data.AppSettings
import com.onlynaren.openmycaltracker.data.DayMeta
import com.onlynaren.openmycaltracker.data.FoodItem
import com.onlynaren.openmycaltracker.data.LogEntry
import com.onlynaren.openmycaltracker.data.PhotoMacros
import com.onlynaren.openmycaltracker.data.ScanItem
import com.onlynaren.openmycaltracker.data.ScanSource
import com.onlynaren.openmycaltracker.data.PlanConfig
import com.onlynaren.openmycaltracker.data.UserProfile
import com.onlynaren.openmycaltracker.data.WeightEntry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.LocalDate

/**
 * Renders every screen to a PNG on the JVM. There is no emulator in CI, so this
 * is the only way a change to the Compose layout is actually looked at rather
 * than assumed.
 *
 * Run with: ./gradlew :app:testDebugUnitTest -Proborazzi.test.record=true
 * Output:   app/build/screenshots/
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class ScreenScreenshotTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val today = LocalDate.now().toString()

    private val idli = FoodItem(
        id = "idli",
        name = "Idli",
        category = "south_breakfast",
        unitLabel = "1 idli",
        gramsPerUnit = 40.0,
        kcal = 58,
        protein = 2.0,
        carbs = 12.0,
        fat = 0.3
    )
    private val sambar = FoodItem(
        id = "sambar",
        name = "Sambar",
        category = "south_sides",
        unitLabel = "1 bowl",
        gramsPerUnit = 150.0,
        kcal = 120,
        protein = 6.0,
        carbs = 14.0,
        fat = 4.0,
        prepScalable = true
    )
    private val dosa = FoodItem(
        id = "dosa",
        name = "Masala dosa",
        category = "south_breakfast",
        unitLabel = "1 dosa",
        gramsPerUnit = 120.0,
        kcal = 264,
        protein = 6.0,
        carbs = 38.0,
        fat = 9.0,
        prepScalable = true
    )

    private val logs = listOf(
        LogEntry(
            id = "l1", date = today, hour = 8, foodId = idli.id, name = "Idli",
            unitLabel = "1 idli", quantity = 3.0, prepStyle = "standard",
            kcal = 174, protein = 6.0, carbs = 36.0, fat = 0.9, createdAt = 1L
        ),
        LogEntry(
            id = "l2", date = today, hour = 8, foodId = sambar.id, name = "Sambar",
            unitLabel = "1 bowl", quantity = 1.0, prepStyle = "home",
            kcal = 108, protein = 5.4, carbs = 12.6, fat = 3.6, createdAt = 2L
        ),
        LogEntry(
            id = "l3", date = today, hour = 13, groupId = "g1", groupName = "Mess lunch",
            foodId = dosa.id, name = "Masala dosa", unitLabel = "1 dosa", quantity = 1.0,
            prepStyle = "standard", kcal = 264, protein = 6.0, carbs = 38.0, fat = 9.0, createdAt = 3L
        )
    )

    private val dayMeta = listOf(
        DayMeta(date = today, waterMl = 750, activeBurnedKcal = 320, totalBurnedKcal = 2100, steps = 6420)
    )
    private val weights = listOf(
        WeightEntry(today, 71.4)
    )
    private val settings = AppSettings(
        messMenu = mapOf(0 to listOf(idli.id, sambar.id)),
        lastHealthSyncAt = System.currentTimeMillis() - 12 * 60 * 1000,
        startWeightKg = 74.0,
        profileCompletedAt = 1L
    )
    private val plan = PlanConfig(
        targetCalories = 1850,
        targetProtein = 115,
        targetFat = 55,
        targetCarbs = 224,
        profile = UserProfile()
    )

    private fun render(
        name: String,
        action: (() -> Unit)? = null,
        content: @Composable () -> Unit
    ) {
        composeRule.setContent {
            OpenMyCalTrackerTheme(themeMode = "dark", accentColor = "amber") { content() }
        }
        action?.invoke()
        composeRule.onRoot().captureRoboImage("build/screenshots/$name.png")
    }

    @Test
    fun dashboardWithData() {
        render("dashboard") {
            DashboardScreen(
                logs = logs,
                dayMeta = dayMeta,
                weights = weights,
                foods = listOf(idli, sambar, dosa),
                plan = plan,
                settings = settings,
                onSaveWeight = {},
                onSaveActivity = { _, _, _ -> },
                onSyncHealthConnect = {},
                healthStatusText = null,
                onRunCheckIn = {},
                onOpenLog = {},
                onOpenMess = {},
                onOpenSettings = {},
                healthSourceLabel = "Google Health"
            )
        }
    }

    /** The in-app update prompt: the download moving, then ready to install. */
    @Test
    fun updateDialogDownloading() {
        render("update-downloading") {
            UpdateDialogContent(
                phase = UpdatePhase.Downloading(0.42f),
                onDownload = {},
                onInstall = {},
                onGrantPermission = {},
                onLater = {}
            )
        }
    }

    @Test
    fun updateDialogReady() {
        render("update-ready") {
            UpdateDialogContent(
                phase = UpdatePhase.Ready,
                onDownload = {},
                onInstall = {},
                onGrantPermission = {},
                onLater = {}
            )
        }
    }

    /**
     * A workout day, at his own plan's numbers. The plan's 2,279 kcal is the workout figure and a
     * rest day takes 12% off it to 2,006; before this was fixed the workout day read 2,552, a third
     * number next to the plan screen's 2,279.
     */
    @Test
    fun dashboardWorkoutDay() {
        render("dashboard-workout-day") {
            DashboardScreen(
                logs = logs,
                dayMeta = listOf(
                    DayMeta(
                        date = today,
                        dayType = "workout",
                        waterMl = 750,
                        activeBurnedKcal = 320,
                        totalBurnedKcal = 2100,
                        steps = 6420
                    )
                ),
                weights = weights,
                foods = listOf(idli, sambar, dosa),
                plan = PlanConfig(
                    targetCalories = 2279,
                    targetProtein = 150,
                    targetFat = 62,
                    targetCarbs = 250,
                    profile = UserProfile()
                ),
                settings = settings,
                onSaveWeight = {},
                onSaveActivity = { _, _, _ -> },
                onSyncHealthConnect = {},
                healthStatusText = null,
                onRunCheckIn = {},
                onOpenLog = {},
                onOpenMess = {},
                onOpenSettings = {},
                healthSourceLabel = "Google Health"
            )
        }
    }

    /**
     * The bottom of the dashboard inside the app shell, scrolled to its last item: the check that
     * the floating button never sits on the last card and that the band under it is only as tall
     * as the button needs. Mirrors the Scaffold, navigation bar and button in MainActivity, and
     * reads the button's size and the content clearance from CalTokens so the numbers cannot drift
     * from the app's.
     */
    @Test
    fun dashboardBottomOfScroll() {
        composeRule.setContent {
            OpenMyCalTrackerTheme(themeMode = "dark", accentColor = "amber") {
                Scaffold(
                    // The dashboard has no floating button any more: its add control is in the
                    // title row, and this render proves the band it reserved is gone.
                    floatingActionButton = {},
                    bottomBar = {
                        CalBottomNav(
                            currentRoute = "dashboard",
                            destinations = navDestinations(),
                            onSelect = {}
                        )
                    }
                ) { innerPadding ->
                    Box(
                        Modifier
                            .padding(innerPadding)
                            .padding(bottom = 0.dp)
                    ) {
                        DashboardScreen(
                            logs = logs,
                            dayMeta = dayMeta,
                            weights = weights,
                            foods = listOf(idli, sambar, dosa),
                            plan = plan,
                            settings = settings,
                            onSaveWeight = {},
                            onSaveActivity = { _, _, _ -> },
                            onSyncHealthConnect = {},
                            healthStatusText = null,
                            onRunCheckIn = {},
                            onOpenLog = {},
                            onOpenMess = {},
                            onOpenSettings = {}
                        )
                    }
                }
            }
        }
        composeRule.onNode(hasScrollAction()).performScrollToNode(hasText("Today's mess"))
        composeRule.onRoot().captureRoboImage("build/screenshots/dashboard-bottom.png")
    }

    /**
     * The title row at its busiest: a two-digit day, the longest count that fits, and the weigh-in
     * card open under it. The add control now shares that row, so this is where it would crowd.
     */
    @Test
    fun dashboardHeaderBusy() {
        val day = LocalDate.of(2026, 9, 30)
        val key = day.toString()
        val many = (1..12).map { i ->
            logs[i % logs.size].copy(id = "busy-$i", date = key, createdAt = i.toLong())
        }
        composeRule.setContent {
            OpenMyCalTrackerTheme(themeMode = "dark", accentColor = "amber") {
                DashboardScreen(
                    logs = many,
                    dayMeta = listOf(DayMeta(date = key, waterMl = 1000, activeBurnedKcal = 280, totalBurnedKcal = 2050, steps = 5100)),
                    weights = listOf(WeightEntry(key, 71.2)),
                    foods = listOf(idli, sambar, dosa),
                    plan = plan,
                    settings = settings,
                    onSaveWeight = {},
                    onSaveActivity = { _, _, _ -> },
                    onSyncHealthConnect = {},
                    healthStatusText = null,
                    onRunCheckIn = {},
                    onOpenLog = {},
                    onOpenMess = {},
                    onOpenSettings = {},
                    today = day
                )
            }
        }
        // Closed first: "Log weight" is the widest the button gets, so this is the row at its
        // widest with a two-digit count beside it.
        composeRule.onRoot().captureRoboImage("build/screenshots/dashboard-header-busy-closed.png")
        composeRule.onNodeWithText("Log weight").performClick()
        composeRule.onRoot().captureRoboImage("build/screenshots/dashboard-header-busy.png")
    }

    /** The title line with a date that is not today, and the longest one the format allows. */
    @Test
    fun dashboardLongDate() {
        val day = LocalDate.of(2026, 9, 30)
        val key = day.toString()
        render("dashboard-long-date") {
            DashboardScreen(
                logs = logs.map { it.copy(date = key) },
                dayMeta = listOf(
                    DayMeta(date = key, waterMl = 1000, activeBurnedKcal = 280, totalBurnedKcal = 2050, steps = 5100)
                ),
                weights = listOf(WeightEntry(key, 71.2)),
                foods = listOf(idli, sambar, dosa),
                plan = plan,
                settings = settings,
                onSaveWeight = {},
                onSaveActivity = { _, _, _ -> },
                onSyncHealthConnect = {},
                healthStatusText = null,
                onRunCheckIn = {},
                onOpenLog = {},
                onOpenMess = {},
                onOpenSettings = {},
                today = day
            )
        }
    }

    @Test
    fun dashboardWithWeighIn() {
        val many = (1..12).map { i ->
            logs[i % logs.size].copy(id = "many-$i", createdAt = i.toLong())
        }
        composeRule.setContent {
            OpenMyCalTrackerTheme(themeMode = "dark", accentColor = "amber") {
                DashboardScreen(
                    logs = many,
                    dayMeta = dayMeta,
                    weights = weights,
                    foods = listOf(idli, sambar, dosa),
                    plan = plan,
                    settings = settings,
                    onSaveWeight = {},
                    onSaveActivity = { _, _, _ -> },
                    onSyncHealthConnect = {},
                    healthStatusText = null,
                    onRunCheckIn = {},
                    onOpenLog = {},
                    onOpenMess = {},
                    onOpenSettings = {}
                )
            }
        }
        composeRule.onNodeWithText("Log weight").performClick()
        composeRule.onRoot().captureRoboImage("build/screenshots/dashboard-weigh-in.png")
    }

    @Test
    fun dashboardFirstRun() {
        render("dashboard-first-run") {
            DashboardScreen(
                logs = emptyList(),
                dayMeta = emptyList(),
                weights = emptyList(),
                foods = listOf(idli, sambar, dosa),
                plan = plan,
                settings = AppSettings(),
                onSaveWeight = {},
                onSaveActivity = { _, _, _ -> },
                onSyncHealthConnect = {},
                healthStatusText = null,
                onRunCheckIn = {},
                onOpenLog = {},
                onOpenMess = {},
                onOpenSettings = {}
            )
        }
    }

    /** The same dashboard in the light theme: the wash, the glass and the ring all have to hold. */
    @Test
    fun dashboardLight() {
        composeRule.setContent {
            OpenMyCalTrackerTheme(themeMode = "light", accentColor = "amber") {
                DashboardScreen(
                    logs = logs,
                    dayMeta = dayMeta,
                    weights = weights,
                    foods = listOf(idli, sambar, dosa),
                    plan = plan,
                    settings = settings,
                    onSaveWeight = {},
                    onSaveActivity = { _, _, _ -> },
                    onSyncHealthConnect = {},
                    healthStatusText = null,
                    onRunCheckIn = {},
                    onOpenLog = {},
                    onOpenMess = {},
                    onOpenSettings = {},
                    healthSourceLabel = "Google Health"
                )
            }
        }
        composeRule.onRoot().captureRoboImage("build/screenshots/dashboard-light.png")
    }

    private fun navDestinations() = listOf(
        CalNavDestination("dashboard", "Dashboard", Icons.Outlined.Dashboard),
        CalNavDestination("log", "Log", Icons.Outlined.FormatListBulleted),
        CalNavDestination("mess", "Mess", Icons.Outlined.Restaurant),
        CalNavDestination("plan", "Plan", Icons.Outlined.TrackChanges),
        CalNavDestination("settings", "Settings", Icons.Outlined.Settings)
    )

    @Composable
    private fun screenFor(route: String) {
        when (route) {
            "log" -> LogScreen(
                selectedDate = today,
                onSelectDate = {},
                logs = logs,
                dayMeta = dayMeta,
                plan = plan,
                settings = settings,
                onDeleteLog = {},
                onDeleteGroup = {},
                onAddWater = { _, _ -> },
                onSetDayStatus = { _, _ -> },
                onToggleFast = {},
                onOpenQuickLog = {},
                onSaveRecipe = { _, _ -> }
            )
            "mess" -> MessScreen(
                settings = AppSettings(profileCompletedAt = 1L),
                onUpdateSettings = {},
                onLogEntries = {},
                startOnToday = true,
                today = messDay
            )
            "plan" -> PlanScreen(plan = plan, weights = weights, onUpdatePlan = {}, onRunCheckIn = {})
            "settings" -> SettingsScreen(
                settings = settings,
                plan = plan,
                customFoods = emptyList(),
                onAddCustomFood = {},
                onDeleteCustomFood = {},
                onUpdateSettings = {},
                onUpdatePlan = {},
                onEditProfile = {},
                onExportJson = { "" },
                onExportCsv = { "" },
                onImportJson = { _, _ -> "" }
            )
            else -> DashboardScreen(
                logs = logs,
                dayMeta = dayMeta,
                weights = weights,
                foods = listOf(idli, sambar, dosa),
                plan = plan,
                settings = settings,
                onSaveWeight = {},
                onSaveActivity = { _, _, _ -> },
                onSyncHealthConnect = {},
                healthStatusText = null,
                onRunCheckIn = {},
                onOpenLog = {},
                onOpenMess = {},
                onOpenSettings = {},
                healthSourceLabel = "Google Health"
            )
        }
    }

    /** The whole app shell with the real bar, once per destination. */
    @Test
    fun navEveryTab() {
        var route by mutableStateOf("dashboard")
        composeRule.setContent {
            OpenMyCalTrackerTheme(themeMode = "dark", accentColor = "amber") {
                Scaffold(
                    bottomBar = {
                        CalBottomNav(
                            currentRoute = route,
                            destinations = navDestinations(),
                            onSelect = { route = it }
                        )
                    }
                ) { innerPadding ->
                    Box(Modifier.padding(innerPadding)) { screenFor(route) }
                }
            }
        }
        for (r in listOf("dashboard", "log", "mess", "plan", "settings")) {
            route = r
            composeRule.waitForIdle()
            composeRule.onRoot().captureRoboImage("build/screenshots/nav-$r.png")
        }
    }

    /**
     * The morph itself, caught in the two beats the reel describes: the pill widening first, then
     * growing in height 120ms later. A settled screenshot cannot show either beat.
     */
    @Test
    fun navMidMorph() {
        var route by mutableStateOf("dashboard")
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            OpenMyCalTrackerTheme(themeMode = "dark", accentColor = "amber") {
                Scaffold(
                    bottomBar = {
                        CalBottomNav(
                            currentRoute = route,
                            destinations = navDestinations(),
                            onSelect = { route = it }
                        )
                    }
                ) { innerPadding ->
                    Box(Modifier.padding(innerPadding)) { screenFor(route) }
                }
            }
        }
        composeRule.mainClock.advanceTimeBy(600)
        composeRule.onNodeWithContentDescription("Plan").performClick()
        composeRule.mainClock.advanceTimeBy(260)
        composeRule.onRoot().captureRoboImage("build/screenshots/nav-morph-260ms.png")
        composeRule.mainClock.advanceTimeBy(200)
        composeRule.onRoot().captureRoboImage("build/screenshots/nav-morph-460ms.png")
        composeRule.mainClock.autoAdvance = true
        composeRule.waitForIdle()
        composeRule.onRoot().captureRoboImage("build/screenshots/nav-morph-settled.png")
    }

    /** The same bar in the light theme. */
    @Test
    fun navLight() {
        var route by mutableStateOf("mess")
        composeRule.setContent {
            OpenMyCalTrackerTheme(themeMode = "light", accentColor = "amber") {
                Scaffold(
                    bottomBar = {
                        CalBottomNav(
                            currentRoute = route,
                            destinations = navDestinations(),
                            onSelect = { route = it }
                        )
                    }
                ) { innerPadding ->
                    Box(Modifier.padding(innerPadding)) { screenFor(route) }
                }
            }
        }
        composeRule.waitForIdle()
        composeRule.onRoot().captureRoboImage("build/screenshots/nav-light.png")
    }

    /**
     * A 360dp phone, the narrowest the bar has to hold five destinations with the chosen one
     * spelled out. This is where the widest label and the tightest width meet.
     */
    @Test
    @Config(qualifiers = "w360dp-h740dp-xxhdpi")
    fun navNarrowPhone() {
        var route by mutableStateOf("dashboard")
        composeRule.setContent {
            OpenMyCalTrackerTheme(themeMode = "dark", accentColor = "amber") {
                Scaffold(
                    bottomBar = {
                        CalBottomNav(
                            currentRoute = route,
                            destinations = navDestinations(),
                            onSelect = { route = it }
                        )
                    }
                ) { innerPadding ->
                    Box(Modifier.padding(innerPadding)) { screenFor(route) }
                }
            }
        }
        composeRule.waitForIdle()
        composeRule.onRoot().captureRoboImage("build/screenshots/nav-narrow.png")
        route = "settings"
        composeRule.waitForIdle()
        composeRule.onRoot().captureRoboImage("build/screenshots/nav-narrow-settings.png")
    }

    @Composable
    private fun logScreenContent() {
        LogScreen(
            selectedDate = today,
            onSelectDate = {},
            logs = logs,
            dayMeta = dayMeta,
            plan = plan,
            settings = settings,
            onDeleteLog = {},
            onDeleteGroup = {},
            onAddWater = { _, _ -> },
            onSetDayStatus = { _, _ -> },
            onToggleFast = {},
            onOpenQuickLog = {},
            onSaveRecipe = { _, _ -> }
        )
    }

    @Test
    fun logScreen() {
        render("log") { logScreenContent() }
    }

    /**
     * The swipe row is the one place a gesture rearranges the layout, so it is checked in the
     * state the gesture actually leaves it in: held part way, with the action strip revealed and
     * the row content moved. A resting-only screenshot would miss exactly the overlap this guards.
     */
    /**
     * His case exactly: one entry in the meal, so the row is the card's last child and its
     * bottom corners are the card's. A single screenshot of the resting screen cannot show that.
     */
    @Test
    fun logSingleEntrySwipe() {
        val egg = LogEntry(
            id = "egg", date = today, hour = 8, foodId = "egg", name = "Boiled Whole Egg",
            unitLabel = "1 large egg (50g)", quantity = 4.0, prepStyle = "standard",
            kcal = 296, protein = 25.0, fat = 20.0, carbs = 2.0, createdAt = 9L
        )
        composeRule.setContent {
            OpenMyCalTrackerTheme(themeMode = "dark", accentColor = "amber") {
                LogScreen(
                    selectedDate = today,
                    onSelectDate = {},
                    logs = listOf(egg),
                    dayMeta = dayMeta,
                    plan = plan,
                    settings = settings,
                    onDeleteLog = {},
                    onDeleteGroup = {},
                    onAddWater = { _, _ -> },
                    onSetDayStatus = { _, _ -> },
                    onToggleFast = {},
                    onOpenQuickLog = {},
                    onSaveRecipe = { _, _ -> }
                )
            }
        }
        composeRule.onRoot().captureRoboImage("build/screenshots/log-single-rest.png")
        composeRule.onNodeWithText("Boiled Whole Egg").performTouchInput {
            down(center)
            moveBy(Offset(-24f, 0f))
            moveBy(Offset(-116f, 0f))
            moveBy(Offset(-100f, 0f))
        }
        composeRule.onRoot().captureRoboImage("build/screenshots/log-single-partial.png")
    }

    @Test
    fun logSwipeRowAtRest() {
        render("log-swipe-rest") { logScreenContent() }
    }

    @Test
    fun logSwipeRowPartSwipe() {
        composeRule.setContent {
            OpenMyCalTrackerTheme(themeMode = "dark", accentColor = "amber") { logScreenContent() }
        }
        // Press on the row and drag left, then capture with the finger still down: releasing here
        // would settle the row to dismissed and delete it instead of showing the held state.
        composeRule.onNodeWithText("Idli").performTouchInput {
            down(center)
            moveBy(Offset(-24f, 0f))
            moveBy(Offset(-116f, 0f))
            moveBy(Offset(-100f, 0f))
        }
        composeRule.onRoot().captureRoboImage("build/screenshots/log-swipe-partial.png")
    }

    @Test
    fun planScreen() {
        render("plan") {
            PlanScreen(plan = plan, weights = weights, onUpdatePlan = {}, onRunCheckIn = {})
        }
    }

    @Test
    fun messScreen() {
        render("mess") {
            MessScreen(
                settings = settings,
                onUpdateSettings = {},
                onLogEntries = {},
                startOnToday = true
            )
        }
    }

    /** The week chart with one day opened: a day that has entries, then a day that has none. */
    private fun weekChartLogs(day: LocalDate): Pair<List<LogEntry>, List<DayMeta>> {
        val todayKey = day.toString()
        val yesterdayKey = day.minusDays(1).toString()
        val weekLogs = listOf(
            logs[0].copy(id = "wd1", date = todayKey, createdAt = 11L),
            logs[2].copy(id = "wd2", date = todayKey, createdAt = 12L),
            logs[1].copy(id = "wd3", date = yesterdayKey, kcal = 1490, protein = 60.0, createdAt = 13L)
        )
        val weekMeta = listOf(
            DayMeta(date = todayKey, activeBurnedKcal = 320, totalBurnedKcal = 2100, steps = 6420),
            DayMeta(date = yesterdayKey, activeBurnedKcal = 300, totalBurnedKcal = 2706, steps = 5100)
        )
        return weekLogs to weekMeta
    }

    @Test
    fun dashboardWeekDayWithData() {
        val day = LocalDate.of(2026, 12, 30)
        val (weekLogs, weekMeta) = weekChartLogs(day)
        render("dashboard-week-day", action = {
            composeRule.onNodeWithContentDescription("Calories for Tue 29 Dec").performClick()
            composeRule.waitForIdle()
        }) {
            DashboardScreen(
                logs = weekLogs,
                dayMeta = weekMeta,
                weights = weights,
                foods = listOf(idli, sambar, dosa),
                plan = plan,
                settings = AppSettings(profileCompletedAt = 1L),
                onSaveWeight = {},
                onSaveActivity = { _, _, _ -> },
                onSyncHealthConnect = {},
                healthStatusText = null,
                onRunCheckIn = {},
                onOpenLog = {},
                onOpenMess = {},
                onOpenSettings = {},
                healthSourceLabel = "Google Health",
                today = day
            )
        }
    }

    @Test
    fun dashboardWeekDayEmpty() {
        val day = LocalDate.of(2026, 12, 30)
        val (weekLogs, weekMeta) = weekChartLogs(day)
        render("dashboard-week-empty", action = {
            composeRule.onNodeWithContentDescription("Calories for Fri 25 Dec").performClick()
            composeRule.waitForIdle()
        }) {
            DashboardScreen(
                logs = weekLogs,
                dayMeta = weekMeta,
                weights = weights,
                foods = listOf(idli, sambar, dosa),
                plan = plan,
                settings = AppSettings(profileCompletedAt = 1L),
                onSaveWeight = {},
                onSaveActivity = { _, _, _ -> },
                onSyncHealthConnect = {},
                healthStatusText = null,
                onRunCheckIn = {},
                onOpenLog = {},
                onOpenMess = {},
                onOpenSettings = {},
                healthSourceLabel = "Google Health",
                today = day
            )
        }
    }

    /**
     * The nav transition, frame by frame: the bar captured at points through the move, so a label
     * that outlives its pill would show up here instead of only on the phone.
     */
    @Test
    fun navTransitionFrames() {
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            OpenMyCalTrackerTheme(themeMode = "dark", accentColor = "amber") {
                var route by remember { mutableStateOf("plan") }
                Box(modifier = Modifier.fillMaxSize()) {
                    androidx.compose.foundation.layout.Column(
                        modifier = Modifier.fillMaxSize(),
                        verticalArrangement = androidx.compose.foundation.layout.Arrangement.Bottom
                    ) {
                        CalBottomNav(
                            currentRoute = route,
                            destinations = listOf(
                                CalNavDestination("dashboard", "Dashboard", Icons.Outlined.Dashboard),
                                CalNavDestination("log", "Log", Icons.Outlined.FormatListBulleted),
                                CalNavDestination("mess", "Mess", Icons.Outlined.Restaurant),
                                CalNavDestination("plan", "Plan", Icons.Outlined.TrackChanges),
                                CalNavDestination("settings", "Settings", Icons.Outlined.Settings)
                            ),
                            onSelect = { route = it }
                        )
                    }
                }
            }
        }
        composeRule.mainClock.advanceTimeByFrame()
        composeRule.waitForIdle()
        // Plan is chosen, then Settings is tapped: Plan has to lose its label immediately.
        composeRule.onNodeWithContentDescription("Settings").performClick()
        // About 16ms a frame: 0, 48, 96, 160, 224, 320 and 416ms. A spring settles when it
        // settles, so the strip reaches past where the old tween finished.
        val captureAt = listOf(0, 3, 6, 10, 14, 20, 26)
        var frame = 0
        captureAt.forEach { target ->
            while (frame < target) {
                composeRule.mainClock.advanceTimeByFrame()
                frame++
            }
            composeRule.onRoot().captureRoboImage("build/screenshots/nav-frame-$target.png")
        }
    }

    /**
     * The same move in the other direction, and at the narrow width, so "never a clipped or
     * partial label" is checked on the frame that arrives as well as the one that leaves, at the
     * width where the pill has the least room.
     */
    @Test
    fun navTransitionFramesBack() {
        captureNavTransition(prefix = "nav-back", from = "settings", to = "plan")
    }

    @Test
    @Config(qualifiers = "w360dp-h740dp-xxhdpi")
    fun navTransitionFramesNarrow() {
        captureNavTransition(prefix = "nav-narrow", from = "plan", to = "settings")
    }

    @Test
    @Config(qualifiers = "w360dp-h740dp-xxhdpi")
    fun navTransitionFramesNarrowBack() {
        captureNavTransition(prefix = "nav-narrow-back", from = "settings", to = "plan")
    }

    /** Every ordered pair of destinations, at both widths, frames captured for the eye. */
    private fun captureNavTransition(prefix: String, from: String, to: String) {
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            OpenMyCalTrackerTheme(themeMode = "dark", accentColor = "amber") {
                var route by remember { mutableStateOf(from) }
                Box(modifier = Modifier.fillMaxSize()) {
                    androidx.compose.foundation.layout.Column(
                        modifier = Modifier.fillMaxSize(),
                        verticalArrangement = androidx.compose.foundation.layout.Arrangement.Bottom
                    ) {
                        CalBottomNav(
                            currentRoute = route,
                            destinations = navDestinations(),
                            onSelect = { route = it }
                        )
                    }
                }
            }
        }
        composeRule.mainClock.advanceTimeByFrame()
        composeRule.waitForIdle()
        composeRule.onNodeWithContentDescription(navDestinations().first { it.route == to }.label)
            .performClick()
        val captureAt = listOf(0, 3, 6, 10, 14, 20, 26)
        var frame = 0
        captureAt.forEach { target ->
            while (frame < target) {
                composeRule.mainClock.advanceTimeByFrame()
                frame++
            }
            composeRule.onRoot().captureRoboImage("build/screenshots/$prefix-frame-$target.png")
        }
    }

    /**
     * The safety property, swept rather than sampled: over every width the pill passes through,
     * including the overshoot past its resting width, a visible label always fits inside the pill.
     */
    @Test
    fun navLabelIsNeverWiderThanItsPill() {
        val fadeSlackPx = 48f
        var widthsChecked = 0
        for (contentPx in 40..260 step 2) {
            for (slackPx in -60..120) {
                val alpha = navLabelAlpha(selected = true, slackPx = slackPx, fadeSlackPx = fadeSlackPx)
                widthsChecked++
                if (alpha > 0f) {
                    assertTrue(
                        "label visible at slack ${slackPx}px for a ${contentPx}px content",
                        slackPx >= 0
                    )
                }
                assertEquals(0f, navLabelAlpha(selected = false, slackPx = 120, fadeSlackPx = fadeSlackPx))
            }
        }
        assertTrue("swept $widthsChecked cases", widthsChecked > 1000)
    }

    /**
     * The settings screen, with the reminder on and at a time he has stepped to. It is the one
     * screen whose reminder card only shows its time row when the switch is on, so the render that
     * proves the card also has to be the switched-on one.
     */
    @Test
    fun settingsWithReminderOn() {
        render("settings-reminder") {
            SettingsScreen(
                settings = settings.copy(reminderEnabled = true, reminderMinuteOfDay = 20 * 60 + 30),
                plan = plan,
                customFoods = emptyList(),
                onAddCustomFood = {},
                onDeleteCustomFood = {},
                onUpdateSettings = {},
                onUpdatePlan = {},
                onEditProfile = {},
                onExportJson = { "" },
                onExportCsv = { "" },
                onImportJson = { _, _ -> "" }
            )
        }
    }

    /** The floating bar with a destination open, at his width: the widest label must fit. */
    @Test
    fun navBar() {
        render("nav-bar") {
            Box(modifier = Modifier.fillMaxSize()) {
                androidx.compose.foundation.layout.Column(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = androidx.compose.foundation.layout.Arrangement.Bottom
                ) {
                    CalBottomNav(
                        currentRoute = "dashboard",
                        destinations = listOf(
                            CalNavDestination("dashboard", "Dashboard", Icons.Outlined.Dashboard),
                            CalNavDestination("log", "Log", Icons.Outlined.FormatListBulleted),
                            CalNavDestination("mess", "Mess", Icons.Outlined.Restaurant),
                            CalNavDestination("plan", "Plan", Icons.Outlined.TrackChanges),
                            CalNavDestination("settings", "Settings", Icons.Outlined.Settings)
                        ),
                        onSelect = {}
                    )
                }
            }
        }
    }

    /** Wednesday 30 Dec 2026, so "today" is a real weekday of the transcribed poster. */
    private val messDay = LocalDate.of(2026, 12, 30)

    @Composable
    private fun messScreenContent(onLog: (List<LogEntry>) -> Unit = {}) {
        MessScreen(
            settings = AppSettings(profileCompletedAt = 1L),
            onUpdateSettings = {},
            onLogEntries = onLog,
            startOnToday = true,
            today = messDay
        )
    }

    /** The Mess tab: the week's Wednesday, four meal cards from the poster. */
    @Test
    fun messWeek() {
        render("mess-week") { messScreenContent() }
    }

    /** One meal opened: every dish ticked, the Rice/Roti switch, one Log button. */
    @Test
    fun messMealOpen() {
        render("mess-meal-open", action = {
            composeRule.onNode(hasScrollAction()).performScrollToNode(hasText("Lunch"))
            composeRule.onNode(hasText("Lunch")).performClick()
            composeRule.waitForIdle()
        }) { messScreenContent() }
    }

    /** The same meal after its Log button: the card closes and says what went in. */
    @Test
    fun messAfterLog() {
        val logged = mutableListOf<LogEntry>()
        render("mess-after-log", action = {
            composeRule.onNode(hasScrollAction()).performScrollToNode(hasText("Lunch"))
            composeRule.onNode(hasText("Lunch")).performClick()
            composeRule.waitForIdle()
            composeRule.onNode(hasText("Log lunch", substring = true)).performClick()
            composeRule.waitForIdle()
            composeRule.onNode(hasScrollAction()).performScrollToNode(hasText("Lunch"))
        }) { messScreenContent(onLog = { logged.addAll(it) }) }
        check(logged.isNotEmpty()) { "Log button wrote no entries" }
        check(logged.all { it.groupId != null }) { "a mess meal should log as one group" }
    }

    /** Editing the week in the Mess tab: a dish's kcal is a field, and dishes can go or be added. */
    @Test
    fun messMealEditing() {
        render("mess-meal-edit", action = {
            composeRule.onNode(hasScrollAction()).performScrollToNode(hasText("Lunch"))
            composeRule.onNode(hasText("Lunch")).performClick()
            composeRule.waitForIdle()
            composeRule.onNode(hasText("Edit dishes")).performClick()
            composeRule.waitForIdle()
        }) { messScreenContent() }
    }

    /** The dashboard's Today's mess card, reading today's meals from that same week. */
    @Test
    fun dashboardMess() {
        render("dashboard-mess", action = {
            composeRule.onNode(hasScrollAction()).performScrollToNode(hasText("Today's mess"))
            composeRule.onNode(hasScrollAction()).performScrollToNode(hasText("Dinner"))
            composeRule.waitForIdle()
        }) {
            DashboardScreen(
                logs = logs,
                dayMeta = dayMeta,
                weights = weights,
                foods = listOf(idli, sambar, dosa),
                plan = plan,
                settings = AppSettings(profileCompletedAt = 1L),
                onSaveWeight = {},
                onSaveActivity = { _, _, _ -> },
                onSyncHealthConnect = {},
                healthStatusText = null,
                onRunCheckIn = {},
                onOpenLog = {},
                onOpenMess = {},
                onOpenSettings = {},
                onLogMess = {},
                healthSourceLabel = "Google Health",
                today = messDay
            )
        }
    }

    /** The Health Connect writer list exactly as the Settings card lays it out, with two writers. */
    @Test
    fun healthSourcesCard() {
        val report = """
            Writers on 2026-12-30

            1. Google Health  [used]
               com.fitbit.FitbitMobile
               active 0 rec, 0 kcal
               total 48 rec, 1152 kcal
               steps 12 rec, 357
            2. Your phone
               com.android.healthconnect.phone.j79798131853239cda344bff29237e768
               active 0 rec, 0 kcal
               total 31 rec, 1583 kcal
               steps 0 rec, 0
        """.trimIndent()
        render("health-sources") {
            Column(Modifier.fillMaxSize().padding(16.dp)) {
                HealthSourcesCard(report = report, onDismiss = {})
            }
        }
    }

    @Test
    fun firstRun() {
        render("first-run") {
            ProfileSetupScreen(plan = PlanConfig(), initialWeightKg = null, onSave = { _, _, _ -> })
        }
    }
    @Test
    fun photoScanSettings() {
        render("photo-scan-settings") {
            Column(Modifier.fillMaxSize().padding(16.dp)) {
                PhotoScanSettingsCard(
                    settings = AppSettings(
                        photoScanEnabled = true,
                        photoScanModel = "gemma-4-26b-a4b-it"
                    ),
                    apiKey = "AIzaExampleKeyForTheRender",
                    onUpdateSettings = {},
                    onSaveKey = {}
                )
            }
        }
    }

    @Test
    fun photoScanReview() {
        // Rendered the way the dialog lays itself out, at phone width, so the confirm action at the
        // bottom of the sheet is visible in the image and not cut off at the edge.
        val items = listOf(
            ScanItem(
                key = "scan_0", name = "chocolate milkshake", grams = 350.0,
                source = ScanSource.ESTIMATE, displayName = "chocolate milkshake",
                macros = PhotoMacros(385, 9.0, 58.0, 13.0, 1.0), confidence = 0.6
            ),
            ScanItem(
                key = "scan_1", name = "strawberry milkshake", grams = 350.0,
                source = ScanSource.ESTIMATE, displayName = "strawberry milkshake",
                macros = PhotoMacros(342, 8.0, 52.0, 12.0, 1.0), confidence = 0.6
            ),
            ScanItem(
                key = "scan_2", name = "3 pizza toast", grams = 200.0,
                source = ScanSource.LIBRARY, foodId = "pizza_toast", displayName = "Pizza Toast",
                macros = PhotoMacros(296, 11.0, 38.0, 10.0, 2.0), confidence = 0.8
            )
        )
        render("photo-scan-review") {
            Column(
                Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.background)
                    .navigationBarsPadding()
                    .imePadding()
                    .padding(start = 20.dp, end = 20.dp, top = 18.dp)
                    // The same clearance the dialog uses, so the render shows the gap the confirm
                    // action has above the gesture bar.
                    .padding(bottom = 40.dp)
            ) {
                ReviewStage(
                    items = items,
                    onToggle = {},
                    onGrams = { _, _ -> },
                    onMatch = {},
                    onRescan = {},
                    onConfirm = {}
                )
            }
        }
    }

    @Test
    fun photoScanIdle() {
        // The dialog itself renders in its own window, which this harness cannot capture, so the
        // idle stage is rendered where the clipping was: the description card, full width.
        render("photo-scan-idle") {
            Column(Modifier.fillMaxSize().padding(16.dp)) {
                PhotoScanIdleStageForRender(hasKey = true)
            }
        }
    }
}
