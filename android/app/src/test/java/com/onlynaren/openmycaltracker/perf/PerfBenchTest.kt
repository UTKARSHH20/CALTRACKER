package com.onlynaren.openmycaltracker.perf

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.github.takahirom.roborazzi.captureRoboImage
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onRoot
import androidx.test.core.app.ApplicationProvider
import com.onlynaren.openmycaltracker.data.AppSettings
import com.onlynaren.openmycaltracker.data.DayMeta
import com.onlynaren.openmycaltracker.data.LocalStore
import com.onlynaren.openmycaltracker.data.LogEntry
import com.onlynaren.openmycaltracker.data.PlanConfig
import com.onlynaren.openmycaltracker.data.UserProfile
import com.onlynaren.openmycaltracker.data.WeightEntry
import androidx.compose.material3.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Dashboard
import com.onlynaren.openmycaltracker.ui.CalBottomNav
import com.onlynaren.openmycaltracker.ui.CalNavDestination
import com.onlynaren.openmycaltracker.ui.LogScreen
import com.onlynaren.openmycaltracker.ui.MessScreen
import com.onlynaren.openmycaltracker.ui.DashBackdrop
import com.onlynaren.openmycaltracker.ui.DashboardScreen
import com.onlynaren.openmycaltracker.ui.OpenMyCalTrackerTheme
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.LocalDate

/**
 * Frame and load cost measurements for the lag work. Not a correctness test: it prints how long
 * one rasterised frame takes and how long the startup loads take, so a change can be shown to help
 * rather than assumed to. Run with:
 *
 *   ./gradlew :app:testDebugUnitTest --tests '*PerfBenchTest*' -i
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class PerfBenchTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val today = LocalDate.of(2026, 12, 31)

    private val heavyLogs: List<LogEntry> = (0 until 900).map { i ->
        LogEntry(
            id = "bench-$i",
            date = today.minusDays((i % 90).toLong()).toString(),
            hour = 8 + (i % 12),
            groupId = if (i % 4 == 0) "g${i / 4}" else null,
            groupName = if (i % 4 == 0) "Meal ${i / 4}" else null,
            foodId = "f${i % 40}",
            name = "Dish ${i % 40}",
            unitLabel = "1 serving",
            quantity = 1.0,
            prepStyle = "standard",
            kcal = 120 + (i % 200),
            protein = 6.0,
            carbs = 20.0,
            fat = 5.0,
            createdAt = i.toLong()
        )
    }

    private val heavyMeta = (0 until 90).map { d ->
        DayMeta(
            date = today.minusDays(d.toLong()).toString(),
            totalBurnedKcal = 2400,
            activeBurnedKcal = 350,
            steps = 6000
        )
    }
    private val heavyWeights = (0 until 40).map { d ->
        WeightEntry(today.minusDays(d.toLong()).toString(), 72.0 + d * 0.05)
    }
    private val plan = PlanConfig(targetCalories = 1850, profile = UserProfile())
    private val settings = AppSettings(profileCompletedAt = 1L)

    /**
     * One draw pass of the whole window into a bitmap. No PNG encoding, so what is left is the
     * cost of executing the draw commands: the same work the phone's renderer repeats every frame.
     */
    private fun medianFrameMs(runs: Int): Long {
        val view = composeRule.activity.window.decorView
        val width = view.width.coerceAtLeast(1)
        val height = view.height.coerceAtLeast(1)
        val bitmap = android.graphics.Bitmap.createBitmap(width, height, android.graphics.Bitmap.Config.ARGB_8888)
        val canvas = android.graphics.Canvas(bitmap)
        val times = (1..runs).map {
            val start = System.nanoTime()
            view.draw(canvas)
            (System.nanoTime() - start) / 1_000_000
        }.sorted()
        bitmap.recycle()
        return times[times.size / 2]
    }

    private fun measure(name: String, runs: Int = 7, content: @Composable () -> Unit) {
        val start = System.nanoTime()
        composeRule.setContent {
            OpenMyCalTrackerTheme(themeMode = "dark", accentColor = "amber") { content() }
        }
        composeRule.waitForIdle()
        val composeMs = (System.nanoTime() - start) / 1_000_000
        val frameMs = medianFrameMs(runs)
        println("PERF $name: first-compose=${composeMs}ms frame=${frameMs}ms")
    }

    @Test
    fun backdropFrameCost() {
        measure("backdrop") { Box(Modifier.fillMaxSize()) { DashBackdrop() } }
    }

    @Test
    fun dashboardFrameCost() {
        measure("dashboard") {
            DashboardScreen(
                logs = heavyLogs,
                dayMeta = heavyMeta,
                weights = heavyWeights,
                foods = emptyList(),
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
                today = today
            )
        }
    }


    @Test
    fun plainScreenFloor() {
        measure("plain") { Box(Modifier.fillMaxSize()) { Text("plain") } }
    }

    @Test
    fun navBarFrameCost() {
        measure("navbar") {
            Box(Modifier.fillMaxSize()) {
                CalBottomNav(
                    currentRoute = "dashboard",
                    destinations = listOf(
                        CalNavDestination("dashboard", "Dashboard", Icons.Outlined.Dashboard),
                        CalNavDestination("log", "Log", Icons.Outlined.Dashboard),
                        CalNavDestination("mess", "Mess", Icons.Outlined.Dashboard),
                        CalNavDestination("plan", "Plan", Icons.Outlined.Dashboard),
                        CalNavDestination("settings", "Settings", Icons.Outlined.Dashboard)
                    ),
                    onSelect = {}
                )
            }
        }
    }

    @Test
    fun messScreenCost() {
        measure("mess") {
            MessScreen(
                settings = settings,
                onUpdateSettings = {},
                onLogEntries = {},
                startOnToday = true,
                today = today
            )
        }
    }

    @Test
    fun logScreenCost() {
        measure("log") {
            LogScreen(
                selectedDate = today.toString(),
                onSelectDate = {},
                logs = heavyLogs,
                dayMeta = heavyMeta,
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
    fun dataLoadCost() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val prefs = context.getSharedPreferences("openmycaltracker_store", android.content.Context.MODE_PRIVATE)
        val arr = JSONArray()
        heavyLogs.forEach { l ->
            arr.put(JSONObject().apply {
                put("id", l.id); put("date", l.date); put("hour", l.hour)
                put("foodId", l.foodId); put("name", l.name); put("unitLabel", l.unitLabel)
                put("quantity", l.quantity); put("prepStyle", l.prepStyle); put("kcal", l.kcal)
                put("protein", l.protein); put("carbs", l.carbs); put("fat", l.fat)
                put("fiber", l.fiber); put("createdAt", l.createdAt)
            })
        }
        prefs.edit().putString("logs", arr.toString()).apply()
        val store = LocalStore(context)

        // Cold: a fresh store each time, so the parse is paid. Warm: the cached list, which is what
        // every call after the first one costs.
        val coldFoodTimes = (1..5).map {
            val s = System.nanoTime()
            LocalStore(context).loadFoods()
            (System.nanoTime() - s) / 1_000_000
        }.sorted()
        val warmFoodTimes = (1..5).map {
            val s = System.nanoTime()
            store.loadFoods()
            (System.nanoTime() - s) / 1_000_000
        }.sorted()
        val foodTimes = coldFoodTimes
        val logTimes = (1..5).map {
            val s = System.nanoTime()
            store.loadLogs()
            (System.nanoTime() - s) / 1_000_000
        }.sorted()
        val bytes = arr.toString().toByteArray().size
        println(
            "PERF dataload: foods=${foodTimes[2]}ms warmFoods=${warmFoodTimes[2]}ms " +
                "logs900=${logTimes[2]}ms logsJson=${bytes / 1024}KB"
        )
    }

    /**
     * Where the single SharedPreferences JSON blob actually breaks, measured instead of guessed.
     *
     * Everything the app owns is one JSON string in one preference: every food, every log entry,
     * every weight, the mess menu. Each save rewrites all of it and each load parses all of it. At
     * 900 entries that is a few milliseconds, which is why it has been fine. This walks the size up
     * to 12,000 entries - roughly ten years of six entries a day - and prints the load and save
     * cost at each step, so the decision to move to a database rests on a number.
     *
     * Not a pass/fail test: it measures and prints.
     */
    @Test
    fun dataLoadGrowth() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val prefs = context.getSharedPreferences("openmycaltracker_store", android.content.Context.MODE_PRIVATE)

        for (count in listOf(900, 3_000, 6_000, 12_000)) {
            val arr = JSONArray()
            heavyLogs.take(count).forEach { l -> arr.put(logJson(l)) }
            // heavyLogs only holds 900, so the larger sizes repeat them on distinct dates.
            var i = heavyLogs.size
            while (i < count) {
                val base = heavyLogs[i % heavyLogs.size]
                val day = LocalDate.parse(base.date).plusDays((i / heavyLogs.size).toLong()).toString()
                arr.put(logJson(base.copy(id = "g$i", date = day)))
                i++
            }
            prefs.edit().putString("logs", arr.toString()).apply()
            val store = LocalStore(context)

            val loadTimes = (1..5).map {
                val s = System.nanoTime()
                store.loadLogs()
                (System.nanoTime() - s) / 1_000_000
            }.sorted()
            val saveTimes = (1..5).map {
                val s = System.nanoTime()
                store.saveLogs(store.loadLogs())
                (System.nanoTime() - s) / 1_000_000
            }.sorted()
            val kb = arr.toString().toByteArray().size / 1024
            println(
                "PERF growth: logs=$count json=${kb}KB load=${loadTimes[2]}ms save=${saveTimes[2]}ms"
            )
        }
    }

    private fun logJson(l: LogEntry): JSONObject = JSONObject().apply {
        put("id", l.id); put("date", l.date); put("hour", l.hour)
        put("foodId", l.foodId); put("name", l.name); put("unitLabel", l.unitLabel)
        put("quantity", l.quantity); put("prepStyle", l.prepStyle); put("kcal", l.kcal)
        put("protein", l.protein); put("carbs", l.carbs); put("fat", l.fat)
        put("fiber", l.fiber); put("createdAt", l.createdAt)
    }
}
