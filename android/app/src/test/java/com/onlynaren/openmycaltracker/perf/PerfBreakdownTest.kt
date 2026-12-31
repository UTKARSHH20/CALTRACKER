package com.onlynaren.openmycaltracker.perf

import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Dashboard
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import com.onlynaren.openmycaltracker.ui.CalBottomNav
import com.onlynaren.openmycaltracker.ui.CalNavDestination
import com.onlynaren.openmycaltracker.ui.DashBackdrop
import com.onlynaren.openmycaltracker.ui.DashCard
import com.onlynaren.openmycaltracker.ui.DashGauge
import com.onlynaren.openmycaltracker.ui.OpenMyCalTrackerTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Where the dashboard's frame time actually goes, one piece at a time. Same method as
 * PerfBenchTest: one draw pass of the window into a bitmap, median of seven.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class PerfBreakdownTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private fun medianFrameMs(runs: Int = 7): Long {
        val view = composeRule.activity.window.decorView
        val bitmap = android.graphics.Bitmap.createBitmap(
            view.width.coerceAtLeast(1),
            view.height.coerceAtLeast(1),
            android.graphics.Bitmap.Config.ARGB_8888
        )
        val canvas = android.graphics.Canvas(bitmap)
        val times = (1..runs).map {
            val start = System.nanoTime()
            view.draw(canvas)
            (System.nanoTime() - start) / 1_000_000
        }.sorted()
        bitmap.recycle()
        return times[times.size / 2]
    }

    private fun measure(name: String, content: @Composable () -> Unit) {
        composeRule.setContent {
            OpenMyCalTrackerTheme(themeMode = "dark", accentColor = "amber") { content() }
        }
        composeRule.waitForIdle()
        println("PERF-BREAK $name: frame=${medianFrameMs()}ms")
    }

    @Test
    fun plain() {
        measure("plain") { Box(Modifier.fillMaxSize()) { Text("x") } }
    }

    @Test
    fun gradientOnly() {
        measure("gradient-fullscreen") {
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF1A1512), Color(0xFF0B0B0A)))))
        }
    }

    @Test
    fun gradientPlusBloom() {
        measure("gradient+bloom") {
            Box(
                Modifier.fillMaxSize().background(
                    Brush.radialGradient(
                        colors = listOf(Color(0x1AD98B3A), Color.Transparent),
                        center = Offset(300f, 40f),
                        radius = 1600f
                    )
                )
            )
        }
    }

    @Test
    fun shadow22() {
        measure("shadow-22dp-card") {
            Box(Modifier.fillMaxSize().padding(16.dp)) {
                Box(
                    Modifier
                        .size(340.dp, 220.dp)
                        .shadow(22.dp, RoundedCornerShape(20.dp), clip = false)
                        .clip(RoundedCornerShape(20.dp))
                        .background(Color(0xFF1B1B18))
                ) { Text("card") }
            }
        }
    }

    @Test
    fun cardWithoutShadow() {
        measure("card-no-shadow") {
            Box(Modifier.fillMaxSize().padding(16.dp)) {
                Box(
                    Modifier
                        .size(340.dp, 220.dp)
                        .clip(RoundedCornerShape(20.dp))
                        .background(Color(0xFF1B1B18))
                ) { Text("card") }
            }
        }
    }

    @Test
    fun dashCardHero() {
        measure("dashcard-hero") {
            Box(Modifier.fillMaxSize().padding(16.dp)) {
                DashCard(hero = true) { Text("hero") }
            }
        }
    }

    @Test
    fun dashCardNormal() {
        measure("dashcard-normal") {
            Box(Modifier.fillMaxSize().padding(16.dp)) {
                DashCard { Text("card") }
            }
        }
    }

    @Test
    fun gaugeOnly() {
        measure("gauge") {
            Box(Modifier.fillMaxSize().padding(16.dp)) {
                DashGauge(
                    eaten = 546,
                    target = 1850,
                    protein = 17.0,
                    proteinTarget = 115.0,
                    fat = 14.0,
                    fatTarget = 55.0,
                    carbs = 87.0,
                    carbsTarget = 224.0,
                    remaining = 1304
                )
            }
        }
    }


    /**
     * Frames during the nav's two-beat animation, not a static draw of the bar: one draw per
     * simulated frame, timed, with the clock under our control.
     */
    @Test
    fun navTransitionFrames() {
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            OpenMyCalTrackerTheme(themeMode = "dark", accentColor = "amber") {
                var route by remember { mutableStateOf("dashboard") }
                Box(Modifier.fillMaxSize()) {
                    CalBottomNav(
                        currentRoute = route,
                        destinations = listOf(
                            CalNavDestination("dashboard", "Dashboard", Icons.Outlined.Dashboard),
                            CalNavDestination("log", "Log", Icons.Outlined.Dashboard),
                            CalNavDestination("mess", "Mess", Icons.Outlined.Dashboard),
                            CalNavDestination("plan", "Plan", Icons.Outlined.Dashboard),
                            CalNavDestination("settings", "Settings", Icons.Outlined.Dashboard)
                        ),
                        onSelect = { route = it }
                    )
                }
            }
        }
        composeRule.mainClock.advanceTimeByFrame()
        composeRule.waitForIdle()
        composeRule.onNodeWithContentDescription("Settings").performClick()

        val view = composeRule.activity.window.decorView
        val bitmap = android.graphics.Bitmap.createBitmap(
            view.width.coerceAtLeast(1),
            view.height.coerceAtLeast(1),
            android.graphics.Bitmap.Config.ARGB_8888
        )
        val canvas = android.graphics.Canvas(bitmap)
        val frames = mutableListOf<Long>()
        repeat(45) {
            composeRule.mainClock.advanceTimeByFrame()
            val start = System.nanoTime()
            view.draw(canvas)
            frames.add((System.nanoTime() - start) / 1_000_000)
        }
        bitmap.recycle()
        val sorted = frames.sorted()
        println(
            "PERF-BREAK nav-transition: frames=${frames.size} median=${sorted[sorted.size / 2]}ms " +
                "max=${sorted.last()}ms total=${frames.sum()}ms"
        )
    }

    @Test
    fun backdropOnly() {
        measure("backdrop") { Box(Modifier.fillMaxSize()) { DashBackdrop() } }
    }
}
