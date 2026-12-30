package com.onlynaren.openmycaltracker.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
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

    private fun render(name: String, content: @Composable () -> Unit) {
        composeRule.setContent {
            OpenMyCalTrackerTheme(themeMode = "dark", accentColor = "amber") { content() }
        }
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
                onOpenSettings = {}
            )
        }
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

    @Test
    fun logScreen() {
        render("log") {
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
                foods = listOf(idli, sambar, dosa),
                settings = settings,
                onUpdateSettings = {},
                onLogEntries = {},
                startOnToday = true
            )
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
        val items = listOf(
            ScanItem(
                key = "scan_0", name = "2 idli", grams = 100.0, source = ScanSource.LIBRARY,
                foodId = "si_idli", displayName = "Idli (Steamed)",
                macros = PhotoMacros(156, 4.0, 24.0, 0.6, 0.0), confidence = 0.9
            ),
            ScanItem(
                key = "scan_1", name = "sambar", grams = 150.0, source = ScanSource.LIBRARY,
                foodId = "ss_tiffin_sambar", displayName = "Tiffin Sambar",
                macros = PhotoMacros(96, 6.0, 14.0, 4.0, 2.0), confidence = 0.7
            ),
            ScanItem(
                key = "scan_2", name = "mithai", grams = 60.0, source = ScanSource.ESTIMATE,
                displayName = "mithai",
                macros = PhotoMacros(250, 4.0, 30.0, 12.0, 0.0), confidence = 0.4, included = false
            )
        )
        render("photo-scan-review") {
            Column(Modifier.fillMaxSize().padding(16.dp)) {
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
